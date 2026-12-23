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
    l.sql("CREATE TABLE IF NOT EXISTS experiment_weights(name TEXT PRIMARY KEY,config TEXT NOT NULL)");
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

  // Experimental scoring is deliberately separate from upstream predicates.
  // Missing values contribute no points; they never count as contradictions.
  static final String[] WEIGHT_KEYS =
      {"artist", "title", "filename", "album", "duration", "date", "size"};
  static final int[] DEFAULT_WEIGHTS = {25, 30, 10, 5, 20, 5, 5};

  static JSONObject weights(Library l, String name) throws Exception {
    JSONObject result = new JSONObject();
    String saved = l.one("SELECT config FROM experiment_weights WHERE name=?", name);
    JSONObject source = saved.isEmpty() ? new JSONObject() : new JSONObject(saved);
    for (int i = 0; i < WEIGHT_KEYS.length; i++) {
      int weight = source.optInt(WEIGHT_KEYS[i], DEFAULT_WEIGHTS[i]);
      if (weight < 0 || weight > 100) throw new IllegalArgumentException("משקל ראיה לא תקין");
      result.put(WEIGHT_KEYS[i], weight);
    }
    int threshold = source.optInt("threshold", 65);
    if (threshold < 0 || threshold > 100) throw new IllegalArgumentException("סף לא תקין");
    result.put("threshold", threshold);
    int similarity = source.optInt("similarity", 100);
    if (similarity < 0 || similarity > 100) throw new IllegalArgumentException("סף דמיון לא תקין");
    result.put("similarity", similarity);
    return result;
  }

  static boolean sameText(String a, String b, int flags) {
    return a != null && b != null && !a.trim().isEmpty() && !b.trim().isEmpty()
        && text(a, flags).equals(text(b, flags));
  }

  static int textSimilarity(String a, String b, int flags) {
    if (a == null || b == null || a.trim().isEmpty() || b.trim().isEmpty()) return -1;
    a = text(a, flags);
    b = text(b, flags);
    if (a.equals(b)) return 100;
    if (a.isEmpty() || b.isEmpty()) return -1;
    // Bounded edit-distance computation. This is experimental evidence only.
    if (a.length() > 256 || b.length() > 256) return 0;
    int[] prev = new int[b.length() + 1], next = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) prev[j] = j;
    for (int i = 1; i <= a.length(); i++) {
      next[0] = i;
      for (int j = 1; j <= b.length(); j++)
        next[j] = Math.min(Math.min(next[j - 1] + 1, prev[j] + 1),
            prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
      int[] tmp = prev; prev = next; next = tmp;
    }
    return Math.max(0, 100 - 100 * prev[b.length()] / Math.max(a.length(), b.length()));
  }

  static JSONObject evidenceDetail(JSONObject w, String[] a, String[] b, int flags,
      long durationA, long durationB, long bytesA, long bytesB,
      long dateA, long dateB, long durationLimit, long sizePercent) throws Exception {
    JSONObject detail = new JSONObject();
    int matched = 0, available = 0;
    int similarityFloor = w.optInt("similarity", 100);
    for (int i = 0; i < WEIGHT_KEYS.length; i++) {
      int weight = w.optInt(WEIGHT_KEYS[i], DEFAULT_WEIGHTS[i]);
      boolean known, match;
      int similarity = -1;
      if (i < 4) {
        similarity = textSimilarity(a[i], b[i], flags);
        known = similarity >= 0;
        if (i == 0 && known && (flags & 4) != 0
            && SingerCredits.equivalent(a[i], b[i])) similarity = 100;
        match = known && similarity >= similarityFloor;
      } else if (i == 4) {
        known = durationA > 0 && durationB > 0;
        match = known && Math.abs(durationA - durationB) <= durationLimit;
      } else if (i == 5) {
        known = dateA > 0 && dateB > 0;
        match = known && Math.abs(dateA - dateB) <= 10L * 86400000L;
      } else {
        known = bytesA > 0 && bytesB > 0;
        match = known && Math.abs(bytesA - bytesB)
            <= Math.max(bytesA, bytesB) * sizePercent / 100;
      }
      if (known && weight > 0) {
        available += weight;
        if (match) matched += weight;
      }
      detail.put(WEIGHT_KEYS[i], new JSONObject()
          .put("weight", weight).put("known", known)
          .put("match", match).put("similarity", similarity));
    }
    detail.put("score", available == 0 ? -1 : (int) (100L * matched / available));
    detail.put("matchedWeight", matched).put("availableWeight", available);
    return detail;
  }

  static int weightedScore(JSONObject w, String[] a, String[] b, int flags,
      long durationA, long durationB, long bytesA, long bytesB,
      long dateA, long dateB, long durationLimit, long sizePercent) {
    try {
      return evidenceDetail(w, a, b, flags, durationA, durationB,
          bytesA, bytesB, dateA, dateB, durationLimit, sizePercent).getInt("score");
    } catch (Exception invalid) {
      throw new IllegalArgumentException(invalid);
    }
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
    JSONObject weightConfig = weights(l, name);
    boolean weighted = !l.one("SELECT config FROM experiment_weights WHERE name=?", name).isEmpty();
    l.sql("DELETE FROM trial_keys");
    try (Cursor c =
        l.query(
            "SELECT id,title,scope,duration,name FROM files WHERE r="
                + r
                + (weighted ? " AND full<>''" : " AND duration>0 AND artist<>'' AND full<>''"))) {
      while (c.moveToNext()) {
        check();
        String title = c.getString(1);
        if ((flags & 64) != 0 && (title == null || title.trim().isEmpty()))
          title = RecordingText.filename(c.getString(4));
        String t = text(title == null ? "" : title, flags);
        if (weighted || !t.isEmpty())
          l.sql(
              "INSERT INTO trial_keys VALUES(?,?,?,?)",
              c.getLong(0),
              c.getString(2),
              t,
              c.getLong(3));
      }
    }
    String q =
        "SELECT a.id,b.id,a.title,b.title,a.artist,b.artist,a.bytes,b.bytes,a.album,b.album,"
            + "a.name,b.name,a.duration,b.duration,a.modified,b.modified FROM trial_keys x"
            + " JOIN trial_keys y ON x.scope=y.scope AND x.f<y.f"
            + " JOIN files a ON a.id=x.f JOIN files b ON b.id=y.f"
            + (weighted
                ? " WHERE ((x.title<>'' AND x.title=y.title)"
                    + " OR (a.artist<>'' AND a.artist=b.artist)"
                    + " OR (a.name<>'' AND a.name=b.name)"
                    + " OR (a.duration>0 AND b.duration>0"
                    + " AND abs(a.duration-b.duration)<=? AND a.bytes>0 AND b.bytes>0"
                    + " AND a.bytes=b.bytes))"
                    + (cross ? " AND a.role<>b.role" : "")
                : " WHERE x.title=y.title AND y.d BETWEEN x.d-? AND x.d+?"
                    + (cross ? " AND a.role<>b.role" : ""));

    try (Cursor c = weighted
        ? l.query(q, "" + delta)
        : l.query(q, "" + delta, "" + delta)) {
      while (c.moveToNext()) {
        check();
        String a = c.getString(4), b = c.getString(5);
        if (!weighted && (flags & 128) != 0) {
          String albumA = c.getString(8), albumB = c.getString(9);
          if (albumA != null && albumB != null && !albumA.trim().isEmpty()
              && !albumB.trim().isEmpty()
              && !MusicIdentity.normalize(albumA).equals(MusicIdentity.normalize(albumB)))
            continue;
        }
        // Unknown file sizes are missing evidence, not a contradiction.
        // Apply the optional 10% limit only when both sizes are known.
        long sizeA = c.getLong(6), sizeB = c.getLong(7);
        if (!weighted && (flags & 16) != 0 && sizeA > 0 && sizeB > 0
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
        if (weighted) {
          String[] left = {a, c.getString(2), c.getString(10), c.getString(8)};
          String[] right = {b, c.getString(3), c.getString(11), c.getString(9)};
          int score = weightedScore(weightConfig, left, right, flags,
              c.getLong(12), c.getLong(13), sizeA, sizeB,
              c.getLong(14), c.getLong(15), delta, sizePercent);
          same = score >= weightConfig.getInt("threshold");
        }
        if (same) l.sql("INSERT INTO trial_hits VALUES(?,?,?)", side, c.getLong(0), c.getLong(1));
      }
    }
  }

  static String pairExplanation(Library l, long trialId, long first, long second)
      throws Exception {
    String saved = l.one("SELECT config FROM trials WHERE id=" + trialId);
    if (saved.isEmpty()) return "נתוני הניסוי אינם זמינים";
    JSONObject config = new JSONObject(saved);
    String name = config.getString("name");
    JSONObject weights = config.optJSONObject("weights");
    if (weights == null) weights = weights(l, name);
    int flags = config.optInt("flags");
    long delta = config.optLong("delta", 2000);
    long percent = config.optLong("sizePercent", 10);
    try (Cursor c = l.query("SELECT a.artist,b.artist,a.title,b.title,"
        + "a.name,b.name,a.album,b.album,a.duration,b.duration,"
        + "a.bytes,b.bytes,a.modified,b.modified FROM files a JOIN files b ON b.id=?"
        + " WHERE a.id=?", "" + second, "" + first)) {
      if (!c.moveToFirst()) return "הקבצים אינם זמינים";
      String[] left = {c.getString(0), c.getString(2), c.getString(4), c.getString(6)};
      String[] right = {c.getString(1), c.getString(3), c.getString(5), c.getString(7)};
      JSONObject detail = evidenceDetail(weights, left, right, flags,
          c.getLong(8), c.getLong(9), c.getLong(10), c.getLong(11),
          c.getLong(12), c.getLong(13), delta, percent);
      String[] labels = {"אמן וקרדיטים", "כותרת", "שם קובץ", "אלבום",
          "משך", "תאריך שינוי", "נפח"};
      StringBuilder out = new StringBuilder();
      out.append("ציון ניסיוני: ").append(detail.getInt("score"))
          .append(" / 100 · סף: ").append(weights.getInt("threshold"))
          .append("\\nמשקל תואם: ").append(detail.getInt("matchedWeight"))
          .append(" מתוך ").append(detail.getInt("availableWeight"));
      for (int i = 0; i < WEIGHT_KEYS.length; i++) {
        JSONObject field = detail.getJSONObject(WEIGHT_KEYS[i]);
        out.append("\\n").append(labels[i]).append(": ")
            .append(!field.getBoolean("known") ? "חסר מידע"
                : field.getBoolean("match") ? "תואם" : "אינו תואם")
            .append(" · משקל ").append(field.getInt("weight"));
        if (field.getInt("similarity") >= 0)
          out.append(" · דמיון ").append(field.getInt("similarity")).append("%");
      }
      return out.toString();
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
          .put("weights", weights(l, name))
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
