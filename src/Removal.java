package com.musicupdater.app;

import static com.musicupdater.app.Library.*;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;
import org.json.JSONArray;

/** One immutable selection. Dry run and commit use the same preflight checks. */
final class Removal {
  final Library l;
  final long scan;
  final List<Long> ids;
  final Uri destination;
  final String selected;
  final List<String> errors = new ArrayList<>();
  private boolean consumed;
  int completed;

  Removal(Library l, long scan, Collection<Long> selection, Uri destination) {
    this.l = l;
    this.scan = scan;
    this.destination = destination;
    ids = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(selection)));
    StringJoiner j = new StringJoiner(",", "(", ")");
    for (long id : ids) j.add(Long.toString(id));
    selected = j.toString();
  }

  static boolean matchesRoot(String k, String root) {
    String parent = key(Uri.parse(root));
    return under(k.toLowerCase(Locale.ROOT), parent.toLowerCase(Locale.ROOT));
  }

  static boolean protectedPath(Library l, String k) throws Exception {
    try (Cursor roots = l.query("SELECT uri FROM protected")) {
      while (roots.moveToNext()) if (matchesRoot(k, roots.getString(0))) return true;
    }
    try (Cursor sets = l.query("SELECT data FROM sets")) {
      while (sets.moveToNext()) {
        JSONArray a = new JSONArray(sets.getString(0));
        for (int i = 0; i < a.length(); i++) {
          JSONArray entry = a.getJSONArray(i);
          if (entry.getInt(1) == 1 && matchesRoot(k, entry.getString(0))) return true;
        }
      }
    }
    return false;
  }

  static boolean media(Uri u) {
    return "media".equals(u.getAuthority());
  }

  static boolean allowed(Library l, Cursor c) throws Exception {
    Uri u = Uri.parse(s(c, "uri"));
    String k = s(c, "k");
    if (!"content".equals(u.getScheme())
        || num(c, "role") != 0
        || num(c, "removed") != 0
        || s(c, "full").length() != 64
        || k.contains("/../")
        || k.contains("/./")
        || k.contains(":../")
        || protectedPath(l, k)) return false;
    if (protectedPath(l, u.toString())) return false;
    if (media(u)) {
      // A general media read permission never authorizes deletion.
      try (Cursor a =
          l.resolver.query(
              u,
              new String[] {
                "owner_package_name",
                "_display_name",
                "_size",
                "date_modified",
                "relative_path",
                "volume_name",
                "is_trashed"
              },
              null,
              null,
              null)) {
        if (a == null || !a.moveToFirst() || a.getInt(6) != 0) return false;

        String volume = a.getString(5);
        String path =
            "com.android.externalstorage.documents/"
                + ("external_primary".equals(volume) ? "primary" : volume.toUpperCase(Locale.ROOT))
                + ":"
                + a.getString(4)
                + a.getString(1);
        return k.equals(path)
            && s(c, "name").equals(a.getString(1))
            && a.getLong(2) == num(c, "bytes")
            && a.getLong(3) * 1000 == num(c, "modified");
      }
    }
    if (!"com.android.externalstorage.documents".equals(u.getAuthority())
        || !key(u).equals(k)
        || l.ctx.checkUriPermission(u, android.os.Process.myPid(), android.os.Process.myUid(), 3)
            != 0) return false;
    try (Cursor a =
        l.resolver.query(
            u,
            new String[] {"flags", "_display_name", "_size", "last_modified"},
            null,
            null,
            null)) {
      return a != null
          && a.moveToFirst()
          && (a.getInt(0) & DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
          && s(c, "name").equals(a.getString(1))
          && a.getLong(2) == num(c, "bytes")
          && a.getLong(3) == num(c, "modified");
    }
  }

  private void validate(Cursor c) throws Exception {
    check();
    if (!allowed(l, c)) throw new IOException("הרשאה חסרה, נתונים השתנו או שהמיקום מוגן");
    String identity = s(c, "k") + "#" + s(c, "full");
    if (!l.one(
            "SELECT value FROM decisions WHERE (a=? OR b=?) AND value IN ('הזיהוי שגוי','גרסאות"
                + " שונות')",
            identity,
            identity)
        .isEmpty()) throw new IOException("הפרדה ידנית");
    if (!l.digest(Uri.parse(s(c, "uri"))).fullSha256.equals(s(c, "full")))
      throw new IOException("התוכן השתנה");
  }

  private void keepers(long id) throws Exception {
    try (Cursor groups =
        l.query(
            "SELECT engine,g FROM groupset WHERE r="
                + scan
                + " AND f="
                + id
                + " UNION ALL SELECT 'מאוחד',g FROM bundles WHERE r="
                + scan
                + " AND f="
                + id
                + " UNION ALL SELECT 'תוכן',id FROM files WHERE id="
                + id
                + " AND EXISTS(SELECT 1 FROM files x WHERE x.r=files.r AND x.full=files.full AND"
                + " x.id<>files.id)")) {
      while (groups.moveToNext()) {
        boolean ok = false;
        try (Cursor others =
            l.query(
                "SELECT uri,full FROM files WHERE r="
                    + scan
                    + " AND removed=0 AND id NOT IN "
                    + selected
                    + " AND k LIKE 'com.android.externalstorage.documents/%' AND "
                    + (groups.getString(0).equals("מאוחד")
                        ? "?='מאוחד' AND id IN (SELECT f FROM bundles WHERE r=" + scan + " AND g=?)"
                        : groups.getString(0).equals("תוכן")
                            ? "?='תוכן' AND full=(SELECT full FROM files WHERE id=?)"
                            : "id IN (SELECT f FROM groupset WHERE r="
                                + scan
                                + " AND engine=? AND g=?)"),
                groups.getString(0),
                groups.getString(1))) {
          while (others.moveToNext()) {
            try {
              if (l.digest(Uri.parse(others.getString(0))).fullSha256.equals(others.getString(1))) {
                ok = true;
                break;
              }
            } catch (IOException | SecurityException unavailable) {
              /* try the next independent survivor */
            }
          }
        }
        if (!ok) throw new IOException("אין עותק מאומת מחוץ לבחירה בקבוצת " + groups.getString(0));
      }
    }
  }

  private Cursor row(long id) throws IOException {
    Cursor c = l.query("SELECT * FROM files WHERE id=" + id + " AND r=" + scan);
    if (!c.moveToFirst()) {
      c.close();
      throw new IOException("קובץ חסר בתצלום הסריקה");
    }
    return c;
  }

  long dryRun() throws Exception {
    if (consumed
        || ids.isEmpty()
        || !"הסתיימה".equals(l.one("SELECT state FROM runs WHERE id=" + scan)))
      throw new IOException("נדרשת סריקה מלאה ללא תקלות");
    if (destination != null
        && (!"com.android.externalstorage.documents".equals(destination.getAuthority())
            || protectedPath(l, key(destination)))) throw new IOException("יעד לא מקומי או מוגן");
    long bytes = 0;
    for (long id : ids)
      try (Cursor c = row(id)) {
        validate(c);
        keepers(id);
        bytes += num(c, "bytes");
      }
    return bytes;
  }

  private Uri copy(Cursor c, Uri src) throws Exception {
    DocumentFile folder = DocumentFile.fromTreeUri(l.ctx, destination);
    if (folder == null
        || !folder.canWrite()
        || folder.findFile(s(c, "name")) != null
        || protectedPath(l, key(destination))) throw new IOException("יעד לא פנוי או מוגן");
    DocumentFile created = folder.createFile(l.resolver.getType(src), s(c, "name"));
    if (created == null) throw new IOException("יצירת עותק נכשלה");
    Uri result = created.getUri();
    l.sql("INSERT INTO events VALUES(?,?,?)", scan, "יעד העתקה", result.toString());
    try (InputStream in = l.resolver.openInputStream(src);
        OutputStream out = l.resolver.openOutputStream(result)) {
      byte[] buffer = new byte[65536];
      for (int n; (n = in.read(buffer)) != -1; ) {
        check();
        out.write(buffer, 0, n);
      }
    }
    if (!s(c, "full").equals(l.digest(result).fullSha256) || !sameBytes(l.resolver, src, result))
      throw new IOException("העותק לא אומת");
    return result;
  }

  boolean trash;

  android.app.PendingIntent request(boolean trash) throws Exception {
    dryRun();
    List<Uri> uris = new ArrayList<>();
    for (long id : ids)
      try (Cursor c = row(id)) {
        Uri u = Uri.parse(s(c, "uri"));
        if (!media(u)) throw new IOException("בחרו קובצי מדיה בלבד");
        uris.add(u);
      }
    this.trash = trash;
    android.app.PendingIntent request =
        trash
            ? android.provider.MediaStore.createTrashRequest(l.resolver, uris, true)
            : android.provider.MediaStore.createDeleteRequest(l.resolver, uris);
    consumed = true;
    return request;
  }

  void reconcile() {
    for (long id : ids) {
      try (Cursor c = row(id)) {
        Uri u = Uri.parse(s(c, "uri"));
        android.os.Bundle options = new android.os.Bundle();
        options.putInt(
            android.provider.MediaStore.QUERY_ARG_MATCH_TRASHED,
            android.provider.MediaStore.MATCH_INCLUDE);
        try (Cursor status = l.resolver.query(u, new String[] {"is_trashed"}, options, null)) {
          if (status == null
              || !android.provider.MediaStore.getExternalVolumeNames(l.ctx)
                  .contains(u.getPathSegments().get(0))) throw new IOException("אין חיבור");
          boolean exists = status.moveToFirst();
          if (trash ? (!exists || status.getInt(0) != 1) : exists)
            throw new IOException("לא ניתן לאמת את הפעולה");
        }
        l.db.beginTransaction();
        try {
          l.sql("UPDATE files SET removed=1 WHERE k=? AND full=?", s(c, "k"), s(c, "full"));
          l.sql(
              "INSERT INTO events VALUES(?,?,?)", scan, trash ? "סל מחזור" : "מחיקה", u.toString());
          l.db.setTransactionSuccessful();
          completed++;
        } finally {
          l.db.endTransaction();
        }
      } catch (Exception e) {
        errors.add(id + " " + e);
        l.sql("INSERT INTO events VALUES(?,?,?)", scan, "תקלה", id + " " + e);
      }
    }
    try {
      Unified.build(l, scan);
    } catch (Exception e) {
      l.sql("INSERT INTO events VALUES(?,?,?)", scan, "תקלה", "יש לרענן את התוצאות");
    }
  }

  synchronized void commit(boolean confirmed) throws Exception {
    if (!confirmed) throw new IOException("אין אישור");
    dryRun(); // validate the entire selection before any write
    consumed = true;
    for (long id : ids) {
      if (stop) break;
      try (Cursor c = row(id)) {
        Uri src = Uri.parse(s(c, "uri"));
        validate(c);
        Uri copy = destination == null ? null : copy(c, src);
        keepers(id);
        if (copy != null && !l.digest(copy).fullSha256.equals(s(c, "full")))
          throw new IOException("היעד השתנה");
        validate(c);
        check();
        boolean deleted =
            media(src)
                ? l.resolver.delete(
                        src,
                        "owner_package_name=? AND _size=? AND date_modified=?",
                        new String[] {
                          l.ctx.getPackageName(),
                          s(c, "bytes"),
                          Long.toString(num(c, "modified") / 1000)
                        })
                    == 1
                : DocumentsContract.deleteDocument(l.resolver, src);
        if (!deleted) throw new IOException("לא התקבל אישור מחיקה");
        l.db.beginTransaction();
        try {
          l.sql("UPDATE files SET removed=1 WHERE k=? AND full=?", s(c, "k"), s(c, "full"));
          l.sql(
              "INSERT INTO events VALUES(?,?,?)",
              scan,
              copy == null ? "מחיקה" : "העברה",
              src + " " + s(c, "full") + (copy == null ? "" : " → " + copy));
          l.db.setTransactionSuccessful();
          completed++;
        } finally {
          l.db.endTransaction();
        }
      } catch (Exception e) {
        errors.add(id + " · " + e);
        l.sql("INSERT INTO events VALUES(?,?,?)", scan, "תקלה", id + " " + e);
        break; // stop on the first failure. Never retry a destructive request automatically.
      }
    }
  }
}
