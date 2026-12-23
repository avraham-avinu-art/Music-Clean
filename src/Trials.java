package com.musicupdater.app;

import static com.musicupdater.app.Library.*;

import android.database.Cursor;
import java.util.*;
import org.json.*;

/** Independent experimental decisions over the immutable scan. No writes to source membership. */
final class Trials {
  static final String[] options = {
    "אחידות בכתיבת שם השיר והאמן",
    "התעלמות מסדר המילים",
    "זיהוי כינויים לפי מילון האמנים",
    "דרישת גרסה תואמת",
    "הגבלת הפרש נפח (אחוז ניתן לכיוון)",
    "קבלת התאמה חכמה של שמות האמנים",
    "שימוש בשם הקובץ כאשר הכותרת חסרה",
    "דרישת שם אלבום תואם כששני הצדדים מציינים אלבום"
  };

  static void schema(Library l) {
    l.sql("CREATE TABLE IF NOT EXISTS experiment_limits(name TEXT PRIMARY KEY,size_percent INTEGER NOT NULL DEFAULT 10)");
    l.sql(
        "CREATE TABLE IF NOT EXISTS trial_keys(f INTEGER PRIMARY KEY,scope TEXT,title TEXT,d"
            + " INTEGER)");
    l.sql("CREATE INDEX IF NOT EXISTS trial_scope ON trial_keys(scope,title,d)");
    l.sql(
        "CREATE TABLE IF NOT EXISTS trial_hits(side INTEGER,a INTEGER,b INTEGER,PRIMARY"
            + " KEY(side,a,b))");
    l.sql(
        "CREATE TABLE IF NOT EXISTS trials(id INTEGER PRIMARY KEY,r INTEGER,config TEXT,baseline"
            + " TEXT,added INTEGER,lost INTEGER,fixed INTEGER,introduced INTEGER)");
    l.sql(
        "CREATE TABLE IF NOT EXISTS differences(r INTEGER,trial INTEGER,a INTEGER,b INTEGER,change"
            + " INTEGER,quality INTEGER,PRIMARY KEY(trial,a,b))");
  }

  static String text(String t, int flags) {
    if ((flags & 1) != 0) t = MusicIdentity.normalize(t);
    if ((flags & 2) != 0) {
      String[] words = t.split(" +");
      Arrays.sort(words);
      t = String.join(" ", words);
    }
    return t;
  }

  static void calculate(Library l, long r, String name, int side, boolean cross) throws Exception {
    if (name == null) {
      l.sql(
          "INSERT INTO trial_hits SELECT ?,x.f,y.f FROM groupset x JOIN groupset y"
              + " USING(r,engine,g) JOIN files a ON a.id=x.f JOIN files b ON b.id=y.f WHERE x.r=?"
              + " AND x.engine='קטלוג' AND x.f<y.f AND min(a.duration,b.duration)>0 AND a.title<>''"
              + " AND b.title<>'' AND a.artist<>'' AND b.artist<>''"
              + (cross ? " AND a.role<>b.role" : ""),
          side,
          r);
      return;
    }
    int flags;
    long delta;
    try (Cursor config = l.query("SELECT norm,delta FROM experiments WHERE name=?", name)) {
      if (!config.moveToFirst()) throw new IllegalArgumentException("תצורה חסרה");
      flags = config.getInt(0);
      delta = config.getLong(1);
    }
    long sizePercent = 10;
    if (name != null) {
      String saved = l.one("SELECT size_percent FROM experiment_limits WHERE name=?", name);
      if (!saved.isEmpty()) sizePercent = Long.parseLong(saved);
    }
    if (sizePercent < 0 || sizePercent > 100) throw new IllegalArgumentException("הגבלת נפח לא תקינה");
    l.sql("DELETE FROM trial_keys");
    try (Cursor c =
        l.query(
            "SELECT id,title,scope,duration,name FROM files WHERE r="
                + r
                + " AND duration>0 AND artist<>'' AND full<>''")) {
      while (c.moveToNext()) {
        check();
        String title = c.getString(1);
        if ((flags & 64) != 0 && (title == null || title.trim().isEmpty()))
          title = RecordingText.filename(c.getString(4));
        String t = text(title == null ? "" : title, flags);
        if (!t.isEmpty())
          l.sql(
              "INSERT INTO trial_keys VALUES(?,?,?,?)",
              c.getLong(0),
              c.getString(2),
              t,
              c.getLong(3));
      }
    }
    String q =
        "SELECT a.id,b.id,a.title,b.title,a.artist,b.artist,a.bytes,b.bytes,a.album,b.album FROM trial_keys x JOIN"
            + " trial_keys y ON x.scope=y.scope AND x.title=y.title AND x.f<y.f AND y.d BETWEEN"
            + " x.d-? AND x.d+? JOIN files a ON a.id=x.f JOIN files b ON b.id=y.f"
            + (cross ? " WHERE a.role<>b.role" : "");
    try (Cursor c = l.query(q, "" + delta, "" + delta)) {
      while (c.moveToNext()) {
        check();
        String a = c.getString(4), b = c.getString(5);
        if ((flags & 128) != 0) {
          String albumA = c.getString(8), albumB = c.getString(9);
          if (albumA != null && albumB != null && !albumA.trim().isEmpty()
              && !albumB.trim().isEmpty()
              && !MusicIdentity.normalize(albumA).equals(MusicIdentity.normalize(albumB)))
            continue;
        }
        // Unknown file sizes are missing evidence, not a contradiction.
        // Apply the optional 10% limit only when both sizes are known.
        long sizeA = c.getLong(6), sizeB = c.getLong(7);
        if ((flags & 16) != 0 && sizeA > 0 && sizeB > 0
            && Math.abs(sizeA - sizeB) > Math.max(sizeA, sizeB) * sizePercent / 100)
          continue;
        boolean same =
            text(a, flags).equals(text(b, flags))
                || ((flags & 4) != 0 && SingerCredits.equivalent(a, b));
        if ((flags & 40) != 0) {
          var x = MusicIdentity.profile(c.getString(2), a, "", "");
          var y = MusicIdentity.profile(c.getString(3), b, "", "");
          if ((flags & 8) != 0 && !x.versions.equals(y.versions)) continue;
          same |= (flags & 32) != 0 && MusicIdentity.compare(x, y).automaticMatch();
        }
        if (same) l.sql("INSERT INTO trial_hits VALUES(?,?,?)", side, c.getLong(0), c.getLong(1));
      }
    }
  }

  static String summary(Library l, String name) throws Exception {
    if (name == null) return "קטלוג";
    try (Cursor c = l.query("SELECT * FROM experiments WHERE name=?", name)) {
      if (!c.moveToFirst()) throw new IllegalArgumentException();
      String limit = l.one("SELECT size_percent FROM experiment_limits WHERE name=?", name);
      return new JSONObject()
          .put("name", name)
          .put("delta", c.getLong(1))
          .put("flags", c.getInt(2))
          .put("sizePercent", limit.isEmpty() ? 10 : Integer.parseInt(limit))
          .toString();
    }
  }

  static long run(Library l, long r, String name, String baseline) throws Exception {
    JSONObject cfg = new JSONObject(l.one("SELECT config FROM runs WHERE id=" + r));
    boolean cross = cfg.getInt("policy") == 3;
    if (baseline == null && (cfg.getInt("mode") == 0 || cfg.getInt("mode") == 4))
      throw new IllegalStateException("לא הופעל קטלוג");
    l.db.beginTransactionNonExclusive();
    try {
      // Two trials may begin in the same clock tick. Reserve the next id inside the write
      // transaction.
      long id =
          Math.max(
              System.currentTimeMillis(),
              Long.parseLong(l.one("SELECT coalesce(max(id),0)+1 FROM trials")));
      l.sql("DELETE FROM trial_hits");
      calculate(l, r, baseline, 0, cross);
      calculate(l, r, name, 1, cross);
      // A split or join can change many pairs. Persist each once, without building a quadratic
      // string.
      l.sql(
          "INSERT INTO differences SELECT ?,?,a,b,direction,CASE WHEN value IN ('הזיהוי נכון','אותה"
              + " הקלטה') THEN direction WHEN value IN ('הזיהוי שגוי','גרסאות שונות') THEN"
              + " -direction ELSE 0 END FROM (SELECT x.a AS a,x.b AS b,(2*x.side-1)"
              + " direction,d.value AS value FROM trial_hits x JOIN files f ON f.id=x.a JOIN files"
              + " g ON g.id=x.b LEFT JOIN decisions d ON d.a=min(f.k||'#'||f.full,g.k||'#'||g.full)"
              + " AND d.b=max(f.k||'#'||f.full,g.k||'#'||g.full) WHERE NOT EXISTS(SELECT 1 FROM"
              + " trial_hits y WHERE y.side=1-x.side AND y.a=x.a AND y.b=x.b))",
          r,
          id);
      l.sql(
          "INSERT INTO trials SELECT ?,?,?,?,count(CASE WHEN change=1 THEN 1 END),count(CASE WHEN"
              + " change=-1 THEN 1 END),count(CASE WHEN quality=1 THEN 1 END),count(CASE WHEN"
              + " quality=-1 THEN 1 END) FROM differences WHERE trial=?",
          id,
          r,
          summary(l, name),
          summary(l, baseline),
          id);
      l.sql("DELETE FROM trial_keys");
      l.sql("DELETE FROM trial_hits");
      l.db.setTransactionSuccessful();
      return id;
    } finally {
      l.db.endTransaction();
    }
  }
}
