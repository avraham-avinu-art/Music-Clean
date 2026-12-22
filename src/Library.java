package com.musicupdater.app;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class Library {
  static final String VERSION =
      "b452aef85b022317f2082258eaa88ed3f61d177e / 26e430dca8c2 / c9df101c0219";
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
    sql("CREATE INDEX IF NOT EXISTS digest ON files(r,scope,full)");
    sql("CREATE INDEX IF NOT EXISTS payload ON files(r,scope,audio)");
    sql("CREATE INDEX IF NOT EXISTS cache ON files(k,full)");
    sql("CREATE INDEX IF NOT EXISTS addresses ON files(r,uri)");
    sql("CREATE INDEX IF NOT EXISTS listing ON files(r,name)");
    sql(
        "CREATE TABLE IF NOT EXISTS groupset(r INTEGER,engine TEXT,g TEXT,f INTEGER,reason"
            + " TEXT,PRIMARY KEY(r,engine,g,f))");
    sql("CREATE INDEX IF NOT EXISTS membership ON groupset(f,engine)");
    sql("CREATE TABLE IF NOT EXISTS events(r INTEGER,kind TEXT,detail TEXT)");
    sql("CREATE TABLE IF NOT EXISTS decisions(a TEXT,b TEXT,value TEXT,PRIMARY KEY(a,b))");
    sql("CREATE TABLE IF NOT EXISTS ignored(k TEXT PRIMARY KEY)");
    sql("CREATE TABLE IF NOT EXISTS experiments(name TEXT PRIMARY KEY,delta INTEGER,norm INTEGER)");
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

  JSONArray roots() throws JSONException {
    JSONArray a = new JSONArray();
    try (Cursor c = query("SELECT * FROM roots ORDER BY role DESC,uri LIKE 'media:%',uri")) {
      while (c.moveToNext())
        a.put(new JSONArray().put(c.getString(0)).put(c.getInt(1)).put(c.getInt(2)));
    }
    return a;
  }

  void restore(JSONArray a) throws JSONException {
    db.beginTransaction();
    try {
      sql("DELETE FROM roots");
      for (int i = 0; i < a.length(); i++) {
        JSONArray p = a.getJSONArray(i);
        sql("INSERT INTO roots VALUES(?,?,?)", p.getString(0), p.getInt(1), p.getInt(2));
      }
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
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
  int policy, mode, seen;
  final Set<String> exclusions = new HashSet<>(), protectedRoots = new HashSet<>();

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
    for (String x : exclusions) if (under(k, x)) return;
    for (String x : protectedRoots) if (under(k, x)) role = 1;
    if (!one("SELECT k FROM ignored WHERE k=?", k).isEmpty()) return;
    String scope = policy == 1 ? folder : policy == 2 ? vol : "*";
    String fmt = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    sql(
        "INSERT OR IGNORE INTO"
            + " files(r,k,uri,name,folder,volume,role,bytes,modified,created,format,scope)"
            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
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
    if (role == 1) sql("UPDATE files SET role=1 WHERE r=? AND k=?", run, k);
    progress = "גילוי · " + (++seen) + " רשומות מקור";
  }

  void tree(Uri root, int role, boolean deep) throws Exception {
    boolean folder = DocumentsContract.isTreeUri(root) && root.getPathSegments().size() == 2;
    DocumentFile d =
        folder ? DocumentFile.fromTreeUri(ctx, root) : DocumentFile.fromSingleUri(ctx, root);
    if (d == null || !d.canRead()) throw new IOException("אין גישה");
    Deque<DocumentFile> work = new ArrayDeque<>();
    Set<String> visited = new HashSet<>();
    work.add(d);
    while (!work.isEmpty()) {
      check();
      DocumentFile f = work.removeFirst();
      Uri uri = f.getUri();
      String id = key(uri);
      if (!visited.add(id) || exclusions.contains(id)) continue;
      if (folder
          && "com.android.externalstorage.documents".equals(root.getAuthority())
          && !under(id, key(root))) continue;
      if (f.isDirectory()) {
        if (deep || f == d) Collections.addAll(work, f.listFiles());
      } else {
        String n = f.getName();
        if (n == null || !audio(n, f.getType())) continue;
        String vol = id.contains(":") ? id.substring(0, id.indexOf(':')) : uri.getAuthority();
        String parent =
            f.getParentFile() == null
                ? id.substring(0, Math.max(0, id.lastIndexOf('/')))
                : key(f.getParentFile().getUri());
        discover(uri, n, parent, vol, role, f.length(), f.lastModified(), 0);
      }
    }
  }

  void media(String volume) throws Exception {
    Uri base = MediaStore.Audio.Media.getContentUri(volume);
    try (Cursor c =
        resolver.query(
            base,
            new String[] {
              "_id", "_display_name", "relative_path", "_size", "date_modified", "date_added"
            },
            null,
            null,
            null)) {
      while (c.moveToNext()) {
        Uri u = ContentUris.withAppendedId(base, c.getLong(0));

        discover(
            u,
            c.getString(1),
            volume + "/" + c.getString(2),
            volume,
            0,
            c.getLong(3),
            c.getLong(4) * 1000,
            0);
      }
    }
  }

  void inspect(Cursor c) throws Exception {
    Uri u = Uri.parse(s(c, "uri"));
    long id = num(c, "id");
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
      if (num(c, "bytes") > 0 && tmp.length() != num(c, "bytes"))
        throw new IOException("הגודל השתנה");
      AudioHasher.Hashes h;
      String issue = "";
      try {
        h = AudioHasher.hash(tmp, () -> stop);
      } catch (InterruptedException e) {
        throw e;
      } catch (Exception e) {
        try (InputStream in = new FileInputStream(tmp)) {
          h = AudioHasher.hashStream(in, () -> stop);
        }
        issue = "חתימת שמע אינה זמינה · " + e.getMessage();
      }
      String cache =
          one(
              "SELECT tags FROM files JOIN runs ON runs.id=r WHERE k=? AND full=? AND version=? AND"
                  + " issue='' ORDER BY files.id DESC LIMIT 1",
              s(c, "k"),
              h.fullSha256,
              VERSION);
      AudioMetadata.Value t;
      long rate = 0;
      if (cache.isEmpty()) {
        try {
          AudioContent.validate(tmp);
        } catch (Exception e) {
          issue += " · שמע לא אומת " + e.getMessage();
        }
        t = AudioMetadata.read(tmp, () -> stop);
        android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
        try {
          m.setDataSource(tmp.getPath());
          rate = Long.parseLong(m.extractMetadata(20));
        } catch (Exception ignored) {
        } finally {
          m.release();
        }
      } else {
        t = AudioMetadata.fromJson(cache);
        rate = new JSONObject(cache).optLong("rate");
      }
      if (DocumentsContract.isDocumentUri(ctx, u)) {
        DocumentFile now = DocumentFile.fromSingleUri(ctx, u);
        if (now == null
            || !now.canRead()
            || (num(c, "modified") > 0 && now.lastModified() != num(c, "modified"))
            || (now.length() > 0 && now.length() != h.size))
          throw new IOException("הקובץ השתנה בזמן הסריקה");
      }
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
              + MusicIdentity.candidateArtistKeys(
                  MusicIdentity.profile(t.title, t.artist, t.album, s(c, "name"))),
          issue,
          id);
    } finally {
      tmp.delete();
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
        if (!m.found()) {
          List<String> refs = detector.acousticCandidates(x, tags);
          if (!refs.isEmpty()) {
            AcousticFingerprint.Result fp = AcousticFingerprint.read(ctx, Uri.parse(u), () -> stop);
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

  void identify() throws Exception {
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
        List<Song> input = new ArrayList<>();
        Map<String, Long> ids = new HashMap<>();
        try (Cursor c =
            query(
                "SELECT * FROM files WHERE r="
                    + run
                    + " AND scope=? AND full<>'' ORDER BY role DESC,id",
                scope)) {
          while (c.moveToNext()) {
            check();
            progress = "זיהוי · " + (c.getPosition() + 1) + " / " + c.getCount();
            long id = num(c, "id");
            if (mode != 1 && mode != 4) device(c, store, detector);
            if (mode != 0 && mode != 4) {
              Song x = song(c);
              input.add(x);
              ids.put(x.id, id);
            }
            if (mode == 4 || mode == 2 || mode == 3) {
              group("קובץ", scope + "#" + s(c, "full"), id, "SHA-256 מלא · אימות בתים נדרש");
              if (!s(c, "audio").isEmpty())
                group("שמע", scope + "#" + s(c, "audio"), id, "AudioHasher.audioSha256");
            }
          }
        }
        if (!input.isEmpty()) {
          progress = "קיבוץ הקטלוג · " + input.size();
          PageRead.begin(() -> stop);
          try {
            for (var m : BuildDuplicateIndex.compile(input)) {
              check();
              group(
                  "קטלוג",
                  scope + "#" + m.smart,
                  ids.get(m.song.id),
                  "RecordingGroups.compile · smart " + m.smart + " · exact " + m.exact);
            }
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
    progress = "השוואת בתים · קבוצות עם SHA-256 משותף";
    try (Cursor groups =
        query("SELECT DISTINCT g FROM groupset WHERE r=" + run + " AND engine='קובץ'")) {
      while (groups.moveToNext()) {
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

  void start(long id, String config) {
    if (busy) return;
    busy = true;
    stop = paused = false;
    run = id;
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
            policy = o.getInt("policy");
            mode = o.getInt("mode");
            JSONArray roots = o.getJSONArray("roots");
            exclusions.clear();
            protectedRoots.clear();
            seen = 0;
            sql("INSERT INTO runs VALUES(?,?,?,?,0,0,0)", id, "פעילה", config, VERSION);
            for (int i = 0; i < roots.length(); i++) {
              JSONArray a = roots.getJSONArray(i);
              if (a.getInt(1) == 2) exclusions.add(key(Uri.parse(a.getString(0))));
              if (a.getInt(1) == 1) protectedRoots.add(key(Uri.parse(a.getString(0))));
            }
            for (int i = 0; i < roots.length(); i++) {
              JSONArray a = roots.getJSONArray(i);
              String root = a.getString(0);
              try {
                if (a.getInt(1) == 2) continue;
                if (root.startsWith("media:")) media(root.substring(6));
                else tree(Uri.parse(root), a.getInt(1), a.getInt(2) == 1);
              } catch (InterruptedException e) {
                throw e;
              } catch (Exception e) {
                event("תקלה", root + " " + e);
              }
            }
            try (Cursor c = query("SELECT * FROM files WHERE r=" + run)) {
              while (c.moveToNext()) {
                check();
                progress = "קריאת שמע · " + (c.getPosition() + 1) + " / " + c.getCount();
                try {
                  inspect(c);
                } catch (InterruptedException e) {
                  throw e;
                } catch (Exception e) {
                  event("תקלה", s(c, "uri") + " " + e);
                  sql("UPDATE files SET issue=? WHERE id=?", e.toString(), num(c, "id"));
                }
              }
            }
            long t = SystemClock.elapsedRealtime();
            identify();
            verifyBinary();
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
