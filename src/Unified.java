package com.musicupdater.app;

import static com.musicupdater.app.Library.*;

import android.database.Cursor;
import android.net.Uri;
import java.util.*;

/** Raw engine memberships never double as the deletion plan. */
final class Unified {
  static void schema(Library l) {
    l.sql(
        "CREATE TABLE IF NOT EXISTS evidence(r INTEGER,a INTEGER,b INTEGER,kind TEXT,reason"
            + " TEXT,PRIMARY KEY(r,a,b,kind))");
    l.sql(
        "CREATE TABLE IF NOT EXISTS bundles(r INTEGER,g INTEGER,f INTEGER PRIMARY KEY,level"
            + " INTEGER)");
    l.sql("CREATE INDEX IF NOT EXISTS by_bundle ON bundles(r,g)");
    l.sql(
        "CREATE TABLE IF NOT EXISTS summary(r INTEGER,g INTEGER,n INTEGER,total INTEGER,extra"
            + " INTEGER,free INTEGER,level INTEGER,title TEXT,artist TEXT,PRIMARY KEY(r,g))");
  }

  static void expand(Library l, Store store, AppSettings settings, String scope) throws Exception {
    EvidenceWriter evidence = new EvidenceWriter(l);
    DescriptorMatches all =
        new DescriptorMatches(
            store,
            new Storage(MediaDocument.forStorage(l.ctx), store, settings),
            settings,
            () -> stop);
    try (Cursor rows =
        l.query(
            "SELECT * FROM files WHERE r="
                + l.run
                + " AND scope=? AND full<>'' "
                + (l.policy == 3 ? " AND role=0" : "")
                + " ORDER BY id",
            scope)) {
      while (rows.moveToNext()) {
        check();
        long id = num(rows, "id");
        String uri = s(rows, "uri");
        l.progress = "משווים הקלטות · " + (rows.getPosition() + 1) + " / " + rows.getCount();
        Song song = song(rows);
        AudioMetadata.Value tags = AudioMetadata.fromJson(s(rows, "tags"));
        Set<String> positives = new HashSet<>();
        all.examinedRef =
            ref -> {
              if (!MediaDocument.unwrap(ref).equals(uri))
                evidence.add(id, ref, "נבדק", "מועמד לפי פרטי השיר");
            };
        all.emit =
            m -> {
              if (!MediaDocument.unwrap(m.uri).equals(uri)) {
                positives.add(m.uri);
                evidence.add(id, m.uri, m.kind.equals("metadata") ? "פרטים" : "צליל", m.reason);
              }
            };
        all.metadataMatch(song, tags);
        List<String> refs = all.acousticCandidates(song, tags);
        List<String> pending = new ArrayList<>();
        for (String ref : refs)
          if (!positives.contains(ref) && !MediaDocument.unwrap(ref).equals(uri)) pending.add(ref);
        if (!pending.isEmpty()) {
          var fp = AcousticFingerprint.read(l.ctx, Uri.parse(uri), () -> stop);
          for (String ref : pending) evidence.add(id, ref, "מועמד שמע", fp.reason);
          all.acousticMatch(pending, fp);
        }
      }
    }
    evidence.flush();
  }

  private static final class EvidenceWriter {
    final Library l;
    final List<Object[]> rows = new ArrayList<>(128);

    EvidenceWriter(Library library) {
      l = library;
    }

    void add(long id, String ref, String kind, String reason) {
      rows.add(new Object[] {id, id, kind, reason, l.run, MediaDocument.unwrap(ref), id});
      if (rows.size() == 128) flush();
    }

    void flush() {
      if (rows.isEmpty()) return;
      l.db.beginTransactionNonExclusive();
      try {
        for (Object[] row : rows)
          l.sql(
              "INSERT OR IGNORE INTO evidence SELECT r,min(id,?),max(id,?),?,? FROM files WHERE r=?"
                  + " AND uri=? AND id<>?",
              row);
        l.db.setTransactionSuccessful();
      } finally {
        l.db.endTransaction();
      }
      rows.clear();
    }
  }

  // Consume whole source groups, never connected components. Disjoint groups
  // get one summary each. Overlapping links remain visible for review only.
  static void build(Library l, long r) throws Exception {
    boolean cross =
        new org.json.JSONObject(l.one("SELECT config FROM runs WHERE id=" + r)).getInt("policy")
            == 3;
    l.db.beginTransactionNonExclusive();
    try {
      l.sql("DELETE FROM summary WHERE r=?", r);
      l.sql("DELETE FROM bundles WHERE r=?", r);
      l.sql("CREATE TEMP TABLE IF NOT EXISTS blocked(f INTEGER PRIMARY KEY)");
      l.sql("DELETE FROM blocked");
      for (String key : new String[] {"a", "b"})
        l.sql(
            "INSERT OR IGNORE INTO blocked SELECT id FROM files JOIN decisions ON "
                + key
                + "=k||'#'||full WHERE r=? AND value IN ('הזיהוי שגוי','גרסאות שונות')",
            r);
      String keys =
          "SELECT engine,g,CASE WHEN engine='קובץ' AND min(reason LIKE '%כל הבתים%') THEN 0 WHEN"
              + " engine='שמע' THEN 1 ELSE 2 END rank,count(*) n FROM groupset WHERE r="
              + r
              + " GROUP BY engine,g HAVING count(*)>1 ORDER BY rank,n DESC,engine,g";
      try (Cursor c = l.query(keys)) {
        while (c.moveToNext()) {
          check();
          accept(
              l,
              r,
              cross,
              "SELECT f FROM groupset WHERE r=? AND engine=? AND g=?",
              c.getInt(2),
              "" + r,
              c.getString(0),
              c.getString(1));
        }
      }
      try (Cursor c =
          l.query(
              "SELECT a,b FROM evidence WHERE r="
                  + r
                  + " AND kind IN ('פרטים','צליל') ORDER BY a,b")) {
        while (c.moveToNext()) {
          check();
          accept(l, r, cross, "SELECT " + c.getLong(0) + " f UNION ALL SELECT " + c.getLong(1), 2);
        }
      }
      l.sql(
          "INSERT INTO summary SELECT b.r,g,count(*),sum(bytes),CASE WHEN level=0 THEN"
              + " min(count(*)-1,sum(role=0)) ELSE 0 END,CASE WHEN level=0 AND min(k LIKE"
              + " 'com.android.externalstorage.documents/%') THEN sum(CASE WHEN role=0 THEN bytes"
              + " ELSE 0 END)-CASE WHEN max(role)=0 THEN max(bytes) ELSE 0 END ELSE 0"
              + " END,level,min(coalesce(nullif(title,''),name)),min(artist) FROM bundles b JOIN"
              + " files ON f=id WHERE b.r=? GROUP BY b.r,g HAVING count(*)>1",
          r);
      l.db.setTransactionSuccessful();
    } finally {
      l.db.endTransaction();
    }
  }

  static void accept(Library l, long r, boolean cross, String set, int level, String... args) {
    String eligible =
        " FROM files WHERE r="
            + r
            + " AND removed=0 AND id IN ("
            + set
            + ") AND id NOT IN (SELECT f FROM blocked) AND NOT EXISTS(SELECT 1 FROM bundles WHERE"
            + " f=id)";
    long group;
    try (Cursor c = l.query("SELECT min(id),count(*),min(role),max(role)" + eligible, args)) {
      if (!c.moveToFirst() || c.getLong(1) < 2 || cross && c.getInt(2) == c.getInt(3)) return;
      group = c.getLong(0);
    }
    l.sql("INSERT INTO bundles SELECT r," + group + ",id," + level + eligible, (Object[]) args);
  }
}
