package com.musicupdater.app;

import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.database.*;
import android.database.sqlite.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

final class Library {
  static final String VERSION =
      "aed7bb06a4e52234ab20d396cc19e645536141d6 / 26e430dca8c2 / c9df101c0219 / search2";
  static final ExecutorService worker = Executors.newSingleThreadExecutor();
  static volatile boolean busy, paused, stop;
  static volatile String progress = "";
  final Context ctx;
  final SQLiteDatabase db;
  final ContentResolver resolver;
  final SharedPreferences prefs;
  static Library instance;

  static synchronized Library get(Context c) {
    if (instance == null) instance = new Library(c.getApplicationContext());
    return instance;
  }

  Library(Context c) {
    ctx = c;
    resolver = c.getContentResolver();
    prefs = c.getSharedPreferences("clean", 0);
    db = c.openOrCreateDatabase("library.db", 0, null);
    db.enableWriteAheadLogging();
    Trials.schema(this);
    sql("CREATE TABLE IF NOT EXISTS revisions(f INTEGER PRIMARY KEY,stamp TEXT)");
    sql("CREATE INDEX IF NOT EXISTS rev_stamp ON revisions(stamp)");
    sql("CREATE TABLE IF NOT EXISTS timing(r INTEGER,stage TEXT,elapsed INTEGER,total INTEGER)");
    sql("CREATE TABLE IF NOT EXISTS roots(uri TEXT PRIMARY KEY,role INTEGER,deep INTEGER)");
    sql("CREATE TABLE IF NOT EXISTS sets(name TEXT PRIMARY KEY,data TEXT)");
    sql(
        "CREATE TABLE IF NOT EXISTS runs(id INTEGER PRIMARY KEY,state TEXT,config TEXT,version"
            + " TEXT,readms INTEGER,matchms INTEGER,heap INTEGER)");
    sql(
        "CREATE TABLE IF NOT EXISTS files(id INTEGER PRIMARY KEY,r INTEGER,k TEXT,uri TEXT,name"
            + " TEXT,folder TEXT,volume TEXT,role INTEGER,bytes INTEGER,modified INTEGER,created"
            + " INTEGER,format TEXT,title TEXT,artist TEXT,album TEXT,duration INTEGER,bitrate"
            + " INTEGER,full TEXT,audio TEXT,md5 TEXT,tags TEXT,search TEXT,issue TEXT,removed"
            + " INTEGER DEFAULT 0,scope TEXT,UNIQUE(r,k))");
    sql("CREATE INDEX IF NOT EXISTS scope_order ON files(r,scope,role DESC,id)");
    sql("CREATE INDEX IF NOT EXISTS scan_size_candidates ON files(r,scope,bytes)");
    sql("CREATE INDEX IF NOT EXISTS digest ON files(r,scope,full)");
    sql("CREATE INDEX IF NOT EXISTS payload ON files(r,scope,audio)");
    sql("CREATE INDEX IF NOT EXISTS cache ON files(k,full)");
    sql("CREATE INDEX IF NOT EXISTS scan_reuse_lookup ON files(k,uri,bytes,modified,id)");
    sql("CREATE INDEX IF NOT EXISTS addresses ON files(r,uri)");
    sql("CREATE INDEX IF NOT EXISTS listing ON files(r,name)");
    sql(
        "CREATE TABLE IF NOT EXISTS groupset(r INTEGER,engine TEXT,g TEXT,f INTEGER,reason"
            + " TEXT,PRIMARY KEY(r,engine,g,f))");
    sql("CREATE INDEX IF NOT EXISTS membership ON groupset(f,engine)");
    sql("CREATE TABLE IF NOT EXISTS events(r INTEGER,kind TEXT,detail TEXT)");
    sql("CREATE INDEX IF NOT EXISTS events_scan ON events(r,kind)");
    sql("CREATE INDEX IF NOT EXISTS version_cache ON files(full,bytes)");
    sql("CREATE TABLE IF NOT EXISTS decisions(a TEXT,b TEXT,value TEXT,PRIMARY KEY(a,b))");
    sql("CREATE TABLE IF NOT EXISTS ignored(k TEXT PRIMARY KEY)");
    sql("CREATE TABLE IF NOT EXISTS experiments(name TEXT PRIMARY KEY,delta INTEGER,norm INTEGER)");
    Scope.schema(this);
    Unified.schema(this);
    sql("UPDATE runs SET state='הופסקה' WHERE state='פעילה'");
  }

  void sql(String q, Object... args) {
    db.execSQL(q, args);
  }

  Cursor query(String q, String... args) {
    return db.rawQuery(q, args);
  }

  String one(String q, String... args) {
    try (Cursor c = query(q, args)) {
      return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : "";
    }
  }

  long count(String q) {
    return Long.parseLong(one("SELECT count(*) FROM " + q));
  }

  static String s(Cursor c, String col) {
    int n = c.getColumnIndexOrThrow(col);
    return c.isNull(n) ? "" : c.getString(n);
  }

  static long num(Cursor c, String col) {
    return c.getLong(c.getColumnIndexOrThrow(col));
  }

  static String key(Uri u) {
    try {
      String id =
          DocumentsContract.isTreeUri(u) && u.getPathSegments().size() == 2
              ? DocumentsContract.getTreeDocumentId(u)
              : DocumentsContract.getDocumentId(u);
      return u.getAuthority() + "/" + id;
    } catch (Exception e) {
      return u.toString();
    }
  }

  static boolean under(String child, String parent) {
    return child.equals(parent) || child.startsWith(parent + (parent.endsWith(":") ? "" : "/"));
  }

  static boolean audio(String name, String mime) {
    return mime != null && mime.startsWith("audio/")
        || name.toLowerCase(Locale.ROOT)
            .matches(".*[.](mp3|wav|aac|m4a|flac|ogg|opus|wma|aiff|amr|mka)");
  }

  AudioHasher.Hashes digest(Uri uri) throws Exception {
    try (InputStream in = resolver.openInputStream(uri)) {
      return AudioHasher.hashStream(in, () -> stop);
    }
  }

  static void check() throws InterruptedException {
    while (paused && !stop) Thread.sleep(200);
    if (stop) throw new InterruptedException();
  }

  long run;
  volatile String runningConfig;
  int policy, mode, seen;
  final Set<String> exclusions = new HashSet<>(), protectedRoots = new HashSet<>();
  final Set<String> ignoredKeys = new HashSet<>();

  void event(String type, String detail) {
    sql("INSERT INTO events VALUES(?,?,?)", run, type, detail);
  }

  void discover(
      Uri u, String name, String folder, String vol, int role, long size, long mod, long creation)
      throws Exception {
    check();
    String k = key(u);
    // ExternalStorageProvider and MediaStore share the volume-relative path.
    if ("media".equals(u.getAuthority())
        && folder.startsWith(vol + "/")
        && !folder.endsWith("/null")) {
      String volume = vol.equals("external_primary") ? "primary" : vol.toUpperCase(Locale.ROOT);
      k =
          "com.android.externalstorage.documents/"
              + volume
              + ":"
              + folder.substring(vol.length() + 1)
              + name;
    }
    if (k.startsWith("com.android.externalstorage.documents/") && k.contains(":")) {
      int colon = k.indexOf(':');
      vol = k.substring(k.indexOf('/') + 1, colon);
      folder = k.substring(0, Math.max(colon + 1, k.lastIndexOf('/')));
    }
    for (String x : exclusions)
      if (under(k.toLowerCase(Locale.ROOT), x.toLowerCase(Locale.ROOT)) || u.toString().equals(x))
        return;
    for (String x : protectedRoots)
      if (under(k.toLowerCase(Locale.ROOT), x) || u.toString().toLowerCase(Locale.ROOT).equals(x))
        role = 1;
    if (ignoredKeys.contains(k)) return;
    String scope = policy == 1 ? folder : policy == 2 ? vol : "*";
    String fmt = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    // A path may be discovered through multiple roots. Keep the first
    // discovered metadata, but promote its role if a protected root also
    // contains it. One UPSERT replaces INSERT plus a second UPDATE.
    sql(
        "INSERT INTO"
            + " files(r,k,uri,name,folder,volume,role,bytes,modified,created,format,scope)"
            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?)"
            + " ON CONFLICT(r,k) DO UPDATE SET role=max(files.role,excluded.role)",
        run,
        k,
        u.toString(),
        name,
        folder,
        vol,
        role,
        size,
        mod,
        creation,
        fmt,
        scope);
    progress = "מחפשים מוזיקה במיקומים שבחרת · נמצאו " + (++seen) + " פריטים";
  }

  void tree(Uri root, int role, boolean deep) throws Exception {
    if ("media".equals(root.getAuthority())
        && root.getPathSegments().size() == 4
        && root.getPathSegments().get(1).equals("audio")) {
      media(root.getPathSegments().get(0), root, role);
      return;
    }
    boolean folder = DocumentsContract.isTreeUri(root) && root.getPathSegments().size() == 2;
    if (!folder) {
      DocumentFile d = DocumentFile.fromSingleUri(ctx, root);
      if (d == null || !d.canRead()) throw new IOException("אין הרשאה לקרוא את הקובץ");
      String id = key(root), n = d.getName();
      if (n == null) throw new IOException("שם הקובץ אינו זמין");
      if (audio(n, d.getType()))
        discover(
            root,
            n,
            id.substring(0, Math.max(0, id.lastIndexOf('/'))),
            root.getAuthority(),
            role,
            d.length(),
            d.lastModified(),
            0);
      return;
    }
    Deque<String> stack = new ArrayDeque<>();
    Set<String> visited = new HashSet<>();
    stack.push(DocumentsContract.getTreeDocumentId(root));
    while (!stack.isEmpty()) {
      String dir = stack.pop();
      if (!visited.add(dir)) continue;
      check();
      Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(root, dir);
      String[] fields = {"document_id", "_display_name", "mime_type", "_size", "last_modified"};
      try (Cursor rows = resolver.query(children, fields, null, null, null)) {
        if (rows == null) throw new IOException("לא ניתן לקרוא את התיקייה");
        while (rows.moveToNext()) {
          check();
          String child = rows.getString(0), name = rows.getString(1), mime = rows.getString(2);
          if (child == null || name == null) continue;
          Uri uri = DocumentsContract.buildDocumentUriUsingTree(root, child);
          String id = key(uri);
          if (exclusions.contains(id)) continue;
          if ("com.android.externalstorage.documents".equals(root.getAuthority())
              && (!under(id, key(root)) || id.contains("/../"))) continue;
          if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
            if (deep) stack.push(child);
          } else if (audio(name, mime))
            discover(
                uri,
                name,
                root.getAuthority() + "/" + dir,
                root.getAuthority(),
                role,
                rows.getLong(3),
                rows.getLong(4),
                0);
        }
        if (rows.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING, false))
          throw new IOException("הספק עדיין טוען קבצים. יש לסרוק שוב");
      }
    }
  }

  void media(String volume) throws Exception {
    media(volume, null, 0);
  }

  void media(String volume, Uri item, int role) throws Exception {
    Uri base = item == null ? MediaStore.Audio.Media.getContentUri(volume) : item;
    String version = null;
    try {
      version = MediaStore.getVersion(ctx, volume);
    } catch (Exception ignored) {
    }
    if (!MediaStore.getExternalVolumeNames(ctx).contains(volume))
      throw new IOException("הכונן אינו מחובר. חברו אותו ובחרו בסריקה חוזרת.");
    try (Cursor c =
        resolver.query(
            base,
            new String[] {
              "_id",
              "_display_name",
              "relative_path",
              "_size",
              "date_modified",
              "generation_modified"
            },
            null,
            null,
            null)) {
      while (c.moveToNext()) {
        check();
        Uri u = item != null ? item : ContentUris.withAppendedId(base, c.getLong(0));

        discover(
            u,
            c.getString(1),
            volume + "/" + c.getString(2),
            volume,
            role,
            c.getLong(3),
            c.getLong(4) * 1000,
            0);
        if (version != null && c.getLong(5) > 0)
          sql(
              "INSERT OR REPLACE INTO revisions SELECT id,? FROM files WHERE r=? AND uri=?",
              volume + "|" + version + "|" + c.getLong(0) + "|" + c.getLong(5),
              run,
              u.toString());
      }
    }
  }

  final AtomicInteger cached = new AtomicInteger(),
      direct = new AtomicInteger(),
      staged = new AtomicInteger();
  boolean strict, audioContent = true;
  // A positive metadata lookup can serve multiple identical-content files
  // during one scan. Negative lookups are not cached: another worker may
  // publish the missing metadata later in the same run.
  // Bound the shared metadata cache so a very large first scan cannot retain
  // one tags JSON object per distinct file indefinitely.
  static final int MAX_SHARED_METADATA = 2048;
  final ConcurrentHashMap<String, String> metadataByDigest = new ConcurrentHashMap<>();
  // Serialize admission only, not lookups. A concurrent size check alone
  // could admit more than the configured limit when several workers finish
  // hashing at the same time.
  synchronized void rememberMetadata(String key, String value) {
    if (value == null || value.isEmpty()) return;
    if (metadataByDigest.containsKey(key)) return;
    if (metadataByDigest.size() < MAX_SHARED_METADATA)
      metadataByDigest.putIfAbsent(key, value);
  }
  final AtomicInteger sharedMetadataHits = new AtomicInteger();
  final AtomicInteger sharedMetadataMisses = new AtomicInteger();
  // Acoustic decoding is expensive. Identical full SHA-256 payloads can
  // share a successful result within one run; failures are never cached.
  final Map<String, AcousticFingerprint.Result> acousticByDigest =
      new LinkedHashMap<String, AcousticFingerprint.Result>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(
            Map.Entry<String, AcousticFingerprint.Result> entry) {
          return size() > 128;
        }
      };
  final AtomicInteger acousticReuseHits = new AtomicInteger();

  boolean reuse(Cursor c) {
    if (strict || !s(c, "uri").startsWith("content://media/")) return false;
    String q =
        "SELECT a.* FROM files a JOIN revisions prev ON prev.f=a.id"
            + " JOIN revisions now ON now.stamp=prev.stamp AND now.f=?"
            + " JOIN runs z ON z.id=a.r WHERE a.k=? AND a.uri=? AND a.bytes=?"
            + " AND a.modified=? AND a.id<>now.f AND a.removed=0 AND a.issue=''"
            + " AND length(a.full)=64 AND z.version=? ORDER BY a.id DESC LIMIT 1";
    try (Cursor old =
        query(q, s(c, "id"), s(c, "k"), s(c, "uri"), s(c, "bytes"), s(c, "modified"), VERSION)) {
      if (!old.moveToFirst()) return false;
      sql(
          "UPDATE files SET"
              + " title=?,artist=?,album=?,duration=?,bitrate=?,full=?,audio=?,md5=?,tags=?,search=?,issue=''"
              + " WHERE id=?",
          s(old, "title"),
          s(old, "artist"),
          s(old, "album"),
          num(old, "duration"),
          num(old, "bitrate"),
          s(old, "full"),
          s(old, "audio"),
          s(old, "md5"),
          s(old, "tags"),
          s(old, "search"),
          num(c, "id"));
      cached.incrementAndGet();
      return true;
    }
  }

  void inspect(Cursor c) throws Exception {
    Uri u = Uri.parse(s(c, "uri"));
    try (AssetFileDescriptor afd = resolver.openAssetFileDescriptor(u, "r")) {
      if (afd != null
          && afd.getStartOffset() == 0
          && afd.getParcelFileDescriptor().getStatSize() > 0
          && (afd.getDeclaredLength() < 0
              || afd.getDeclaredLength() == afd.getParcelFileDescriptor().getStatSize())) {
        try (FileInputStream in = afd.createInputStream()) {
          analyze(c, in);
          direct.incrementAndGet();
          return;
        } catch (InterruptedException e) {
          throw e;
        } catch (IOException | IllegalArgumentException unsupported) {
          /* Seekless or unsupported provider: stage one local copy. */
        }
      }
    }
    File tmp = File.createTempFile("scan", ".audio", ctx.getCacheDir());
    try {
      try (InputStream in = resolver.openInputStream(u);
          OutputStream out = new FileOutputStream(tmp)) {
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) != -1; ) {
          check();
          out.write(buf, 0, n);
        }
      }
      try (FileInputStream in = new FileInputStream(tmp)) {
        analyze(c, in);
      }
      staged.incrementAndGet();
    } finally {
      tmp.delete();
    }
  }

  void analyze(Cursor c, FileInputStream in) throws Exception {
    Uri u = Uri.parse(s(c, "uri"));
    long id = num(c, "id");
    if (num(c, "bytes") > 0 && in.getChannel().size() != num(c, "bytes"))
      throw new IOException("גודל הקובץ השתנה");
    AudioHasher.Hashes h;
    String issue = "";
    try {
      h = AudioHasher.hash(in.getChannel(), () -> stop);
    } catch (InterruptedException e) {
      throw e;
    } catch (DownloadFailurePolicy.TechnicalException invalid) {
      in.getChannel().position(0);
      h = AudioHasher.hashStream(in, () -> stop);
      issue = "לא זוהה פורמט שמע תקין. אפשר להשוות את הקובץ המלא בלבד.";
    }
    String digestKey = h.fullSha256 + ":" + h.size;
    String cache = "";
    if (!strict) {
      cache = metadataByDigest.get(digestKey);
      if (cache == null) {
        sharedMetadataMisses.incrementAndGet();
        cache =
            one(
                "SELECT tags FROM files JOIN runs ON runs.id=r WHERE full=? AND bytes=? AND"
                    + " version=? AND issue='' AND tags IS NOT NULL AND tags<>'' LIMIT 1",
                h.fullSha256,
                "" + h.size,
                VERSION);
        if (!cache.isEmpty()) rememberMetadata(digestKey, cache);
      } else {
        sharedMetadataHits.incrementAndGet();
      }
    }
    AudioMetadata.Value t;
    long rate = 0;
    if (cache.isEmpty()) {
      try {
        in.getChannel().position(0);
        DescriptorContent.validate(in.getFD());
      } catch (Exception e) {
        issue += " לא ניתן לאמת את רצועת השמע.";
      }
      MediaMetadataRetriever m = new MediaMetadataRetriever();
      try {
        in.getChannel().position(0);
        m.setDataSource(in.getFD());
        t = DescriptorTags.extract(m, () -> stop);
        try {
          rate = Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE));
        } catch (NumberFormatException unknown) {
        }
      } catch (InterruptedException e) {
        throw e;
      } catch (Exception e) {
        t = AudioMetadata.empty();
        issue += " אין גישה לתגיות.";
      } finally {
        try {
          m.release();
        } catch (Exception ignored) {
        }
      }
    } else {
      t = AudioMetadata.fromJson(cache);
      rate = new JSONObject(cache).optLong("rate");
    }
    if ("media".equals(u.getAuthority())) {
      try (Cursor current =
          resolver.query(
              u,
              new String[] {"_size", "date_modified", "generation_modified"},
              null,
              null,
              null)) {
        if (current == null
            || !current.moveToFirst()
            || current.getLong(0) != h.size
            || current.getLong(1) * 1000 != num(c, "modified"))
          throw new IOException("הקובץ השתנה במהלך הסריקה");
        String stamp = one("SELECT stamp FROM revisions WHERE f=" + id);
        if (!stamp.isEmpty() && !stamp.endsWith("|" + current.getLong(2)))
          throw new IOException("גרסת הקובץ השתנתה");
      }
    } else if (DocumentsContract.isDocumentUri(ctx, u)) {
      try (Cursor now =
          resolver.query(u, new String[] {"_size", "last_modified"}, null, null, null)) {
        if (now == null
            || !now.moveToFirst()
            || (num(c, "modified") > 0 && now.getLong(1) != num(c, "modified"))
            || (now.getLong(0) > 0 && now.getLong(0) != h.size))
          throw new IOException("הקובץ השתנה בזמן הקריאה");
      }
    }
    Song searchSong = song(c);
    searchSong.title = t.title;
    searchSong.artist = t.artist;
    searchSong.album = t.album;
    String text =
        s(c, "name")
            + " "
            + t.title
            + " "
            + t.artist
            + " "
            + t.album
            + " "
            + s(c, "folder")
            + " "
            + s(c, "volume");
    sql(
        "UPDATE files SET"
            + " title=?,artist=?,album=?,duration=?,bitrate=?,bytes=?,full=?,audio=?,md5=?,tags=?,search=?,issue=?"
            + " WHERE id=?",
        t.title,
        t.artist,
        t.album,
        t.durationMs,
        rate,
        h.size,
        h.fullSha256,
        h.audioSha256,
        h.md5,
        t.toJson().put("rate", rate).toString(),
        text
            + " "
            + MusicIdentity.normalize(text)
            + " "
            + SongSearch.document(searchSong)
            + " "
            + MusicIdentity.candidateArtistKeys(
                MusicIdentity.profile(t.title, t.artist, t.album, s(c, "name"))),
        issue,
        id);
    // Publish after persistence succeeds. This avoids sharing data from an
    // analysis that failed before its database update was committed.
    if (!strict && issue.isEmpty()) {
      rememberMetadata(digestKey, t.toJson().put("rate", rate).toString());
    }
  }

  static Song song(Cursor c) {
    Song x = new Song();
    x.id = s(c, "k");
    x.source = "local";
    x.fileName = s(c, "name");
    x.size = num(c, "bytes");
    x.title = s(c, "title");
    x.artist = s(c, "artist");
    x.album = s(c, "album");
    x.durationMs = num(c, "duration");
    x.md5 = s(c, "md5");
    x.mime = "audio/" + s(c, "format");
    return x;
  }

  void group(String engine, String group, long id, String reason) {
    sql("INSERT OR IGNORE INTO groupset VALUES(?,?,?,?,?)", run, engine, group, id, reason);
  }

  void device(Cursor c, Store store, DuplicateDetector detector) throws Exception {
    long id = num(c, "id");
    String u = MediaDocument.wrap(s(c, "uri"));
    Song x = song(c);
    AudioMetadata.Value tags = AudioMetadata.fromJson(s(c, "tags"));
    AudioHasher.Hashes h = new AudioHasher.Hashes();
    h.fullSha256 = s(c, "full");
    h.audioSha256 = s(c, "audio");
    h.size = x.size;
    h.md5 = x.md5;
    if (policy != 3 || num(c, "role") == 0) {
      DuplicateDetector.Match pre = detector.beforeDownload(x);
      String ref = store.duplicateUri(h);
      String kind = "תוכן", why = "Store.duplicateUri";
      if (ref.isEmpty()) {
        DuplicateDetector.Match m = detector.metadataMatch(x, tags);
        // Source parity: the device detector decides whether acoustic evidence
        // is needed. The optional content-audit switch must not alter it.
        if (!m.found()) {
          List<String> refs = detector.acousticCandidates(x, tags);
          if (!refs.isEmpty()) {
            String acousticKey = h.fullSha256 + ":" + h.size;
            AcousticFingerprint.Result fp;
            synchronized (acousticByDigest) {
              fp = strict ? null : acousticByDigest.get(acousticKey);
            }
            if (fp != null) {
              acousticReuseHits.incrementAndGet();
            } else {
              fp = AcousticFingerprint.read(ctx, Uri.parse(u), () -> stop);
              if (!strict && fp != null && fp.usable) {
                synchronized (acousticByDigest) {
                  acousticByDigest.put(acousticKey, fp);
                }
              }
            }
            m = detector.acousticMatch(refs, fp);
            event("מועמדי שמע", id + " " + refs + " " + fp.reason);
          }
        }
        ref = m.uri;
        kind = m.kind.equals("acoustic") ? "אקוסטי" : "מטא־דאטה";
        why = m.reason;
      }
      event("מכשיר", id + " · לפני " + pre.uri + " " + pre.reason + " · אחרי " + ref + " " + why);
      if (!ref.isEmpty()) {
        String other =
            one("SELECT id FROM files WHERE r=" + run + " AND uri=?", MediaDocument.unwrap(ref));
        if (!other.isEmpty() && !ref.equals(u)) {
          String reason =
              kind + " · " + why + " · לפני הורדה " + (pre.found() ? pre.reason : "אין התאמה");
          group("מכשיר", "d" + id, id, reason);
          group("מכשיר", "d" + id, Long.parseLong(other), reason);
        }
      }
    }
    if (policy != 3 || num(c, "role") == 1) {
      store.recordFile(u, s(c, "scope"), x.fileName, x.size, num(c, "modified"), h);
      store.recordMetadata(u, tags);
    }
  }

  // Emit only repeated indexed keys. Preserve scope and original group identifiers.
  void contentGroups(String column, String engine, String reason) throws Exception {
    check();
    sql(
        "INSERT INTO groupset SELECT x.r,?,x.scope||'#'||x."
            + column
            + ",x.id,? FROM files x JOIN "
            + "(SELECT scope,"
            + column
            + " AS digest FROM files WHERE r=? AND "
            + column
            + "<>'' GROUP BY scope,"
            + column
            + " HAVING count(*)>1"
            + (policy == 3 ? " AND min(role)<>max(role)" : "")
            + ") y ON y.scope=x.scope AND y.digest=x."
            + column
            + " WHERE x.r=?",
        engine,
        reason,
        run,
        run);
  }

  void identify() throws Exception {
    if (mode == 6) {
      String rule = new JSONObject(one("SELECT config FROM runs WHERE id=" + run))
          .optString("customRule", "");
      if (rule.isEmpty() || one("SELECT count(*) FROM experiments WHERE name=?", rule).equals("0"))
        throw new IllegalArgumentException("לא נבחרו כללי סריקה מותאמים");
      sql("DELETE FROM trial_hits");
      Trials.calculate(this, run, rule, 1, policy == 3);
      sql("INSERT OR IGNORE INTO groupset SELECT ?,?,('custom-'||a||'-'||b),a,?"
          + " FROM trial_hits WHERE side=1",
          run, "מותאם אישית", "התאמה לפי כללי הסריקה המותאמים");
      sql("INSERT OR IGNORE INTO groupset SELECT ?,?,('custom-'||a||'-'||b),b,?"
          + " FROM trial_hits WHERE side=1",
          run, "מותאם אישית", "התאמה לפי כללי הסריקה המותאמים");
      return;
    }
    // Content auditing is independent from the original device/catalog engines.
    // Only the explicitly selected content-only mode emits content groups.
    if (mode == 4) {
      progress = "חיפוש קבצים עם חתימות תוכן זהות";
      contentGroups("full", "קובץ", "חתימות הקבצים זהות. ממתינים לאימות מלא.");
      if (audioContent) {
        progress = "חיפוש כפילויות לפי תוכן שמע";
        contentGroups("audio", "שמע", "חתימות השמע בקובצי MP3 זהות לאחר הסרת התגיות.");
      }
    }
    if (mode == 4) return;
    Store store = Store.get(ctx);
    try (Cursor scopes = query("SELECT DISTINCT scope FROM files WHERE r=" + run)) {
      while (scopes.moveToNext()) {
        String scope = scopes.getString(0);
        store.getWritableDatabase().delete("files", null, null);
        AppSettings settings = new AppSettings();
        DuplicateDetector detector =
            new DuplicateDetector(
                store,
                new Storage(MediaDocument.forStorage(ctx), store, settings),
                settings,
                () -> stop);
        boolean catalog = mode != 0 && mode != 4;
        Partitions plan;
        long[] ids;
        try (Cursor c =
            query(
                "SELECT * FROM files WHERE r="
                    + run
                    + " AND scope=? AND full<>'' ORDER BY role DESC,id",
                scope)) {
          plan = new Partitions(catalog ? c.getCount() : 0);
          ids = new long[catalog ? c.getCount() : 0];
          SQLiteDatabase index = store.getWritableDatabase();
          try {
            while (c.moveToNext()) {
              check();
              if (mode != 1 && c.getPosition() % 32 == 0) index.beginTransactionNonExclusive();
              progress = "זיהוי · " + (c.getPosition() + 1) + " / " + c.getCount();
              long id = num(c, "id");
              if (mode != 1 && mode != 4) device(c, store, detector);
              if (mode != 0 && mode != 4) {
                plan.add(song(c));
                ids[c.getPosition()] = id;
              }
              if (mode != 1 && (c.isLast() || c.getPosition() % 32 == 31)) {
                index.setTransactionSuccessful();
                index.endTransaction();
              }
            }
          } finally {
            if (index.inTransaction()) index.endTransaction();
          }
        }
        // Do not add a second, independent acoustic/evidence pass to source
        // parity scans. Device and catalog groups remain separately inspectable.
        if (catalog) {
          progress = "קיבוץ הקטלוג · " + ids.length;
          PageRead.begin(() -> stop);
          try {
            int[] done = {0};
            plan.compile(
                i -> {
                  if (stop) throw new CancellationException();
                  try (Cursor row = query("SELECT * FROM files WHERE id=" + ids[i])) {
                    if (!row.moveToFirst()) throw new IllegalStateException("קלט חסר");
                    return song(row);
                  }
                },
                (i, smart, exact) -> {
                  progress = "קיבוץ הקטלוג · " + (++done[0]) + " / " + ids.length;
                  group(
                      "קטלוג",
                      scope + "#" + smart,
                      ids[i],
                      "RecordingGroups.compile · smart " + smart + " · exact " + exact);
                });
            event("ביצועי קטלוג", "קבצים " + ids.length + " · רכיב מרבי " + plan.largest);
          } finally {
            PageRead.end();
          }
        }
      }
    }
    sql(
        "DELETE FROM groupset WHERE r=? AND (engine,g) IN (SELECT engine,g FROM groupset JOIN files"
            + " ON f=id WHERE groupset.r=? GROUP BY engine,g HAVING count(*)<2 "
            + (policy == 3 ? "OR min(role)=max(role)" : "")
            + ")",
        run,
        run);
  }

  static boolean sameBytes(ContentResolver resolver, Uri a, Uri b) throws Exception {
    try (InputStream x = resolver.openInputStream(a);
        InputStream y = resolver.openInputStream(b)) {
      byte[] left = new byte[65536], right = new byte[65536];
      for (; ; ) {
        check();
        int n = x.read(left);
        if (n < 0) return y.read() < 0;
        int got = 0;
        while (got < n) {
          int read = y.read(right, got, n - got);
          if (read < 0) return false;
          got += read;
        }
        for (int i = 0; i < n; i++) if (left[i] != right[i]) return false;
      }
    }
  }

  void verifyBinary() throws Exception {
    progress = "אימות מלא של קבצים בעלי חתימה זהה";
    try (Cursor groups =
        query("SELECT DISTINCT g FROM groupset WHERE r=" + run + " AND engine='קובץ'")) {
      while (groups.moveToNext()) {
        progress =
            "משווים את הקבצים במלואם · קבוצה "
                + (groups.getPosition() + 1)
                + " מתוך "
                + groups.getCount();
        String group = groups.getString(0);
        boolean equal = true;
        try (Cursor files =
            query(
                "SELECT uri FROM files JOIN groupset ON f=id WHERE groupset.r="
                    + run
                    + " AND engine='קובץ' AND g=?",
                group)) {
          if (!files.moveToFirst()) continue;
          Uri first = Uri.parse(files.getString(0));
          while (files.moveToNext()) {
            check();
            if (!sameBytes(resolver, first, Uri.parse(files.getString(0)))) {
              equal = false;
              break;
            }
          }
        } catch (InterruptedException e) {
          throw e;
        } catch (Exception e) {
          event("תקלה", group + " " + e);
          equal = false;
        }
        sql(
            "UPDATE groupset SET reason=? WHERE r=? AND engine='קובץ' AND g=?",
            equal
                ? "SHA-256 מלא והשוואת כל הבתים מול קובץ הקבוצה הראשון"
                : "חתימה תואמת · זהות בתים לא אומתה",
            run,
            group);
      }
    }
  }

  void recordTime(String stage, long start, int n) {
    sql("INSERT OR REPLACE INTO checkpoints VALUES(?,?,?)", run, stage, n);
    sql("INSERT INTO timing VALUES(?,?,?,?)", run, stage, SystemClock.elapsedRealtime() - start, n);
  }

  /**
   * Cheap candidate census, not an exclusion rule. Different byte lengths can
   * still contain identical audio or represent the same recording. Unknown
   * lengths are also always retained for later inspection.
   */
  void candidateCensus() throws Exception {
    check();
    // Aggregate in SQLite instead of transferring one row for every
    // distinct (scope, size) pair to Java. This is advisory only.
    String candidates =
        "SELECT coalesce(sum(n),0) FROM "
            + "(SELECT count(*) AS n FROM files WHERE r=? AND bytes>0 "
            + "GROUP BY scope,bytes HAVING count(*)>1)";
    long potential;
    long unknown;
    try (Cursor c = query(candidates, "" + run)) {
      potential = c.moveToFirst() ? c.getLong(0) : 0;
    }
    check();
    try (Cursor c = query("SELECT count(*) FROM files WHERE r=? AND bytes<=0", "" + run)) {
      unknown = c.moveToFirst() ? c.getLong(0) : 0;
    }
    event("מועמדים לפי גודל",
        "מועמדים אפשריים לזהות קובץ: " + potential
            + " · גודל לא ידוע: " + unknown
            + " · יתר הקבצים עדיין נבדקים לזיהוי שמע והקלטה");
  }

  /**
   * Only the full-file-only configuration can discard known-size singletons.
   * Unknown-size files remain candidates, as do all peers in their scope.
   * Never use this optimization when audio content matching is enabled.
   */
  Set<Long> fullOnlyCandidates() throws Exception {
    Set<Long> ids = new HashSet<>();
    String sql =
        "WITH unknown AS (SELECT scope FROM files WHERE r=? AND bytes<=0 "
            + "GROUP BY scope), repeated AS (SELECT scope,bytes FROM files "
            + "WHERE r=? AND bytes>0 GROUP BY scope,bytes HAVING count(*)>1) "
            + "SELECT f.id FROM files f LEFT JOIN unknown u ON u.scope=f.scope "
            + "LEFT JOIN repeated p ON p.scope=f.scope AND p.bytes=f.bytes "
            + "WHERE f.r=? AND (f.bytes<=0 OR u.scope IS NOT NULL OR p.bytes IS NOT NULL)";
    try (Cursor rows = query(sql, "" + run, "" + run, "" + run)) {
      while (rows.moveToNext()) {
        check();
        ids.add(rows.getLong(0));
      }
    }
    return ids;
  }

  void readFiles() throws Exception {
    int threads = Math.min(3, Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    AtomicInteger finished = new AtomicInteger();
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CompletionService<Void> results = new ExecutorCompletionService<>(pool);
    // Limit simultaneous reads per storage volume, rather than forcing every
    // provider through the same global concurrency. A volume's provider may
    // serialize reads internally; one active reader avoids competing seeks.
    ConcurrentHashMap<String, Semaphore> volumeGates = new ConcurrentHashMap<>();
    ConcurrentHashMap<String, AtomicInteger> readsByStorage = new ConcurrentHashMap<>();
    AtomicInteger reused = new AtomicInteger();
    java.util.concurrent.atomic.AtomicLong avoidedBytes = new java.util.concurrent.atomic.AtomicLong();
    java.util.concurrent.atomic.AtomicLong cacheLookupNanos =
        new java.util.concurrent.atomic.AtomicLong();
    int pending = 0;
    // Mode 4 with audio content disabled performs full-file matching only.
    // In every other configuration the complete discovery set is analyzed.
    Set<Long> eligible = mode == 4 && !audioContent ? fullOnlyCandidates() : null;
    AtomicInteger skipped = new AtomicInteger();
    // Process obvious exact-byte-size candidate groups first, so their
    // results can become available earlier. This is ordering only: every
    // remaining file is still read for audio and recording comparisons.
    String order =
        "SELECT f.id,f.volume,f.uri FROM files f LEFT JOIN "
            + "(SELECT scope,bytes FROM files WHERE r=? AND bytes>0 "
            + "GROUP BY scope,bytes HAVING count(*)>1) peers "
            + "ON peers.scope=f.scope AND peers.bytes=f.bytes "
            + "WHERE f.r=? ORDER BY CASE WHEN peers.bytes IS NULL THEN 1 ELSE 0 END,f.id";
    try (Cursor rows = query(order, "" + run, "" + run)) {
      int total = rows.getCount();
      while (rows.moveToNext()) {
        check();
        long id = rows.getLong(0);
        if (eligible != null && !eligible.contains(id)) {
          skipped.incrementAndGet();
          progress = "קריאת קובצי המוזיקה · " + finished.incrementAndGet() + " / " + total;
          continue;
        }
        String volume = rows.getString(1);
        // SAF providers may expose multiple logical volumes through one
        // serial backend. Gate by provider authority for those URIs.
        Uri fileUri = Uri.parse(rows.getString(2));
        String authority = fileUri.getAuthority();
        String storageKey = "media".equals(authority)
            ? "media:" + (volume == null ? "" : volume)
            : "provider:" + (authority == null ? "" : authority);
        Semaphore gate = volumeGates.computeIfAbsent(storageKey, key -> new Semaphore(1));
        results.submit(
            () -> {
              check();
              try (Cursor c = query("SELECT * FROM files WHERE id=" + id)) {
                if (!c.moveToFirst()) throw new IOException("אין רשומה");
                try {
                  // Reuse verified previous results before waiting for a
                  // storage reader. A cache hit performs no content I/O.
                  long cacheStart = System.nanoTime();
                  boolean cacheHit = reuse(c);
                  cacheLookupNanos.addAndGet(System.nanoTime() - cacheStart);
                  if (cacheHit) {
                    reused.incrementAndGet();
                    long knownSize = num(c, "bytes");
                    if (knownSize > 0) avoidedBytes.addAndGet(knownSize);
                  } else {
                    while (!gate.tryAcquire(200, TimeUnit.MILLISECONDS)) check();
                    try {
                      inspect(c);
                    } finally {
                      gate.release();
                    }
                    readsByStorage.computeIfAbsent(storageKey, key -> new AtomicInteger())
                        .incrementAndGet();
                  }
                } catch (InterruptedException e) {
                  throw e;
                } catch (Exception e) {
                  event("תקלה", s(c, "uri") + " " + e);
                  sql(
                      "UPDATE files SET issue=? WHERE id=?",
                      "לא ניתן לקרוא את הקובץ. בדקו את החיבור וההרשאה.",
                      id);
                }
              }
              progress = "קריאת קובצי המוזיקה · " + finished.incrementAndGet() + " / " + total;
              return null;
            });
        if (++pending >= threads * 2) {
          results.take().get();
          pending--;
        }
      }
      while (pending-- > 0) results.take().get();
      // Count only validated cache hits: no estimate is treated as a saved
      // read unless the unchanged-file revision check actually succeeded.
      event("סינון קבצים ללא מועמד",
          "קבצים שלא נקראו במצב קובץ בלבד: " + skipped.get());
      event("חיסכון בקריאה",
          "קבצים מהמטמון: " + reused.get()
              + " · בתים שלא נקראו מחדש: " + avoidedBytes.get()
              + " · זמן חיפוש מטמון מצטבר במילישניות: "
              + TimeUnit.NANOSECONDS.toMillis(cacheLookupNanos.get()));
      // Per-backend counts help compare future concurrency policies without
      // exposing individual filenames or requiring another pass over files.
      for (Map.Entry<String, AtomicInteger> entry : readsByStorage.entrySet())
        event("קריאות לפי אחסון", entry.getKey() + " · " + entry.getValue().get());
    } finally {
      pool.shutdownNow();
      while (!pool.awaitTermination(1, TimeUnit.SECONDS)) progress = "ממתינים לסיום הקריאה מהכונן";
    }
  }

  long nextScanId() {
    return Math.max(
        System.currentTimeMillis(), Long.parseLong(one("SELECT coalesce(max(id),0)+1 FROM runs")));
  }

  void start(long id, String config) {
    if (busy) return;
    busy = true;
    stop = paused = false;
    run = id;
    runningConfig = config;
    progress = "הכנה";
    worker.execute(
        () -> {
          PowerManager.WakeLock lock =
              ctx.getSystemService(PowerManager.class)
                  .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MusicClean:scan");
          long begin = SystemClock.elapsedRealtime();
          try {
            lock.acquire(3600000);
            JSONObject o = new JSONObject(config);
            strict = o.optBoolean("strict", false);
            audioContent = o.optBoolean("audioContent", true);
            cached.set(0);
            metadataByDigest.clear();
            synchronized (acousticByDigest) {
              acousticByDigest.clear();
            }
            acousticReuseHits.set(0);
            sharedMetadataHits.set(0);
            sharedMetadataMisses.set(0);
            staged.set(0);
            direct.set(0);
            policy = o.getInt("policy");
            mode = o.getInt("mode");
            JSONArray roots = o.getJSONArray("roots");
            exclusions.clear();
            protectedRoots.clear();
            ignoredKeys.clear();
            try (Cursor ignored = query("SELECT k FROM ignored")) {
              while (ignored.moveToNext()) {
                check();
                ignoredKeys.add(ignored.getString(0));
              }
            }
            seen = 0;
            sql("INSERT INTO runs VALUES(?,?,?,?,0,0,0)", id, "פעילה", config, VERSION);
            if (mode == 5) sql("INSERT INTO refreshes VALUES(?)", run);
            try (Cursor protections = query("SELECT uri FROM protected")) {
              while (protections.moveToNext())
                protectedRoots.add(
                    key(Uri.parse(protections.getString(0))).toLowerCase(Locale.ROOT));
            }
            for (int i = 0; i < roots.length(); i++) {
              JSONArray a = roots.getJSONArray(i);
              if (a.getInt(1) == 2) exclusions.add(key(Uri.parse(a.getString(0))));
              if (a.getInt(1) == 1) {
                protectedRoots.add(key(Uri.parse(a.getString(0))).toLowerCase(Locale.ROOT));
                sql("INSERT OR IGNORE INTO protected VALUES(?)", a.getString(0));
              }
              sql(
                  "INSERT INTO visits VALUES(?,?,?)",
                  run,
                  a.getString(0),
                  a.getInt(1) == 2 ? "הוחרג" : "ממתין");
            }
            for (int i = 0; i < roots.length(); i++) {
              JSONArray a = roots.getJSONArray(i);
              String root = a.getString(0);
              try {
                if (a.getInt(1) == 2) continue;
                progress = "מחפשים קבצים · " + (i + 1) + " מתוך " + roots.length();
                if (root.startsWith("media:")) media(root.substring(6));
                else tree(Uri.parse(root), a.getInt(1), a.getInt(2) == 1);
                sql("UPDATE visits SET status='נסרק' WHERE r=? AND uri=?", run, root);
              } catch (InterruptedException e) {
                throw e;
              } catch (Exception e) {
                sql("UPDATE visits SET status='נכשל' WHERE r=? AND uri=?", run, root);
                event("תקלה", root + " " + e);
              }
            }
            long discovery = SystemClock.elapsedRealtime();
            recordTime("גילוי", begin, seen);
            candidateCensus();
            readFiles();
            recordTime("קריאה", discovery, direct.get() + staged.get() + cached.get());
            event("שימוש חוזר בניתוח אקוסטי",
                "תוצאות שחסכו ניתוח חוזר: " + acousticReuseHits.get());
            event("מטמון מטא־דאטה",
                "פגיעות בזיכרון: " + sharedMetadataHits.get()
                    + " · חיפושי מטמון במסד: " + sharedMetadataMisses.get());
            event(
                "אופן הקריאה",
                "קריאה ישירה: "
                    + direct
                    + " · נדרש עותק זמני: "
                    + staged
                    + " · ללא שינוי: "
                    + cached);
            long t = SystemClock.elapsedRealtime();
            if (mode != 5) identify();
            recordTime("זיהוי", t, seen);
            long verifyStart = SystemClock.elapsedRealtime();
            if (mode != 5) {
              verifyBinary();
              check();
              progress = "מסכמים את התוצאות";
              Unified.build(this, run);
            } else {
              check();
              Scope.publish(this, run);
            }
            recordTime("אימות בתים", verifyStart, seen);
            check();
            Runtime rt = Runtime.getRuntime();
            sql(
                "UPDATE runs SET state=?,readms=?,matchms=?,heap=? WHERE id=?",
                count("events WHERE kind='תקלה' AND r=" + id) > 0 ? "הסתיימה עם תקלות" : "הסתיימה",
                t - begin,
                SystemClock.elapsedRealtime() - t,
                rt.totalMemory() - rt.freeMemory(),
                id);
          } catch (Exception | OutOfMemoryError e) {
            event("תקלה", e.toString());
            sql("UPDATE runs SET state=? WHERE id=?", stop ? "בוטלה" : "נכשלה", id);
          } finally {
            if (lock.isHeld()) lock.release();
            busy = false;
          }
        });
  }
}
