package com.musicupdater.app;

import android.database.Cursor;
import android.net.Uri;
import java.io.IOException;
import java.util.*;
import org.json.*;

/** One wizard owns one draft. No database query can add a root to a new draft. */
final class Scope {
  static final class Place {
    final String uri;
    int role;
    boolean deep;

    Place(String uri, int role, boolean deep) {
      this.uri = uri;
      this.role = role;
      this.deep = deep;
    }

    volatile String display;

    boolean tree() {
      Uri u = Uri.parse(uri);
      return android.provider.DocumentsContract.isTreeUri(u) && u.getPathSegments().size() == 2;
    }

    String label() {
      if (display != null) return display;
      if (uri.startsWith("media:"))
        return uri.equals("media:external_primary") ? "אחסון פנימי" : uri.substring(6);
      String path = Uri.parse(uri).getLastPathSegment();
      return path == null ? "קובץ שנבחר" : path.replace("primary:", "אחסון פנימי / ");
    }
  }

  final Map<String, Place> entries = new LinkedHashMap<>();
  boolean strict, audioContent = true;
  int mode = 2, policy;
  String customRule = "";

  void add(String uri) {
    entries.putIfAbsent(uri, new Place(uri, 0, true));
  }

  JSONArray list() {
    List<Place> sorted = new ArrayList<>(entries.values());
    sorted.sort(
        Comparator.comparingInt((Place p) -> -p.role)
            .thenComparing(p -> p.uri.startsWith("media:"))
            .thenComparing(p -> p.uri));
    JSONArray rows = new JSONArray();
    for (Place p : sorted) rows.put(new JSONArray().put(p.uri).put(p.role).put(p.deep ? 1 : 0));
    return rows;
  }

  void load(JSONArray rows) throws Exception {
    Map<String, Place> next = new LinkedHashMap<>();
    for (int i = 0; i < rows.length(); i++) {
      JSONArray item = rows.getJSONArray(i);
      String u = item.getString(0);
      int role = item.getInt(1), deep = item.getInt(2);
      if (!(u.startsWith("content://") || u.startsWith("media:"))
          || role < 0
          || role > 2
          || deep < 0
          || deep > 1) throw new IOException("מיקום לא תקין");
      next.put(u, new Place(u, role, deep == 1));
    }
    entries.clear();
    entries.putAll(next);
  }

  String snapshot() throws Exception {
    boolean media = false, opaque = false, manage = false, ref = false;
    for (Place p : entries.values()) {
      if (p.role == 0) manage = true;
      if (p.role == 1) ref = true;
      if (p.uri.startsWith("media:")) media = true;
      else if (!p.uri.startsWith("content://com.android.externalstorage.documents/")
          && !p.uri.startsWith("content://media/")) opaque = true;
    }
    if (!manage && !ref) throw new IOException("בחרו לפחות מיקום אחד");
    if (opaque && media)
      throw new IOException("אי אפשר לוודא שאין חפיפה עם הכונן. בחרו את התיקיות בנפרד.");
    if (policy == 3 && !(manage && ref)) throw new IOException("בחרו תיקייה רגילה ותיקייה מוגנת");
    JSONObject labels = new JSONObject();
    for (Place p : entries.values()) if (p.display != null) labels.put(p.uri, p.display);
    return new JSONObject()
        .put("labels", labels)
        .put("roots", list())
        .put("mode", mode)
        .put("policy", policy)
        .put("strict", strict)
        .put("audioContent", audioContent)
        .put("customRule", customRule)
        .toString();
  }

  static void schema(Library l) {
    l.sql("CREATE TABLE IF NOT EXISTS known(uri TEXT PRIMARY KEY)");
    l.sql("CREATE TABLE IF NOT EXISTS protected(uri TEXT PRIMARY KEY)");
    l.sql("CREATE TABLE IF NOT EXISTS permanent(uri TEXT PRIMARY KEY,role INTEGER,deep INTEGER)");
    l.sql(
        "CREATE TABLE IF NOT EXISTS collection(k TEXT PRIMARY KEY,f INTEGER UNIQUE,available"
            + " INTEGER)");
    l.sql("CREATE TABLE IF NOT EXISTS checkpoints(r INTEGER PRIMARY KEY,stage TEXT,n INTEGER)");
    l.sql("CREATE TABLE IF NOT EXISTS visits(r INTEGER,uri TEXT,status TEXT,PRIMARY KEY(r,uri))");
    l.sql("CREATE TABLE IF NOT EXISTS refreshes(r INTEGER PRIMARY KEY)");
    l.sql("CREATE INDEX IF NOT EXISTS previous ON files(k,r)");
    l.db.beginTransaction();
    try {
      l.sql("INSERT OR IGNORE INTO known SELECT uri FROM roots");
      l.sql("INSERT OR IGNORE INTO protected SELECT uri FROM roots WHERE role<>0");
      l.sql("DELETE FROM roots");
      l.db.setTransactionSuccessful();
    } finally {
      l.db.endTransaction();
    }
  }

  static Scope library(Library l) throws Exception {
    Scope scope = new Scope();
    try (Cursor c = l.query("SELECT uri,role,deep FROM permanent")) {
      while (c.moveToNext()) {
        String u = c.getString(0);
        scope.entries.put(u, new Place(u, c.getInt(1), c.getInt(2) != 0));
      }
    }
    return scope;
  }

  void saveLibrary(Library l) {
    l.db.beginTransaction();
    try {
      l.sql("DELETE FROM permanent");
      for (Place p : entries.values())
        l.sql("INSERT INTO permanent VALUES(?,?,?)", p.uri, p.role, p.deep ? 1 : 0);
      l.db.setTransactionSuccessful();
    } finally {
      l.db.endTransaction();
    }
  }

  static void publish(Library l, long r) {
    l.db.beginTransaction();
    try {
      if (l.count("visits WHERE r=" + r + " AND status='נכשל'") > 0)
        l.sql("UPDATE collection SET available=0");
      else l.sql("DELETE FROM collection");
      l.sql(
          "INSERT OR REPLACE INTO collection SELECT k,id,CASE WHEN full IS NULL THEN 0 ELSE 1 END"
              + " FROM files WHERE r=?",
          r);
      l.db.setTransactionSuccessful();
    } finally {
      l.db.endTransaction();
    }
  }

  static String places(String config) {
    try {
      Scope s = new Scope();
      JSONObject source = new JSONObject(config);
      s.load(source.getJSONArray("roots"));
      JSONObject labels = source.optJSONObject("labels");
      if (labels != null)
        for (Place p : s.entries.values()) p.display = labels.optString(p.uri, null);
      StringJoiner j = new StringJoiner("\n");
      for (Place p : s.entries.values())
        j.add(p.label() + (p.role == 2 ? " · הוחרגה" : p.role == 1 ? " · מוגנת" : ""));
      return j.toString();
    } catch (Exception e) {
      return "פרטי המיקומים חסרים";
    }
  }
}
