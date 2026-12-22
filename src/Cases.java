package com.musicupdater.app;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import java.io.*;
import java.util.*;
import org.json.*;

/** Data only. An imported URI, path, decision or ID can never select a physical file. */
final class Cases {
  static void menu(Clean a) {
    a.button(
        "בדיקת נתוני קטלוג מקובץ JSON",
        () ->
            a.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json"), 52));
    a.note("ייבוא שירים לבדיקה מבודדת. אין צורך בקובצי שמע. תאריכים והחלטות חסרים לא יושלמו.");
  }

  static void export(Clean a, List<Long> ids) {
    a.caseIds = new ArrayList<>(ids);
    a.startActivityForResult(
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "recording-case.json"),
        53);
  }

  static JSONObject create(Library l, List<Long> ids) throws Exception {
    JSONArray songs = new JSONArray(), expected = new JSONArray();
    long run = 0;
    for (long id : ids)
      try (Cursor c = l.query("SELECT * FROM files WHERE id=" + id)) {
        if (!c.moveToFirst() || run != 0 && run != Library.num(c, "r"))
          throw new IOException("קלט לא אחיד");
        run = Library.num(c, "r");
        Song song = Library.song(c);
        songs.put(song.toJson());
        JSONArray membership = new JSONArray();
        try (Cursor g = l.query("SELECT engine,g,reason FROM groupset WHERE f=" + id)) {
          while (g.moveToNext())
            membership.put(
                new JSONArray().put(g.getString(0)).put(g.getString(1)).put(g.getString(2)));
        }
        expected.put(
            new JSONObject()
                .put("id", song.id)
                .put("full", Library.s(c, "full"))
                .put("memberships", membership));
      }
    JSONArray reviews = new JSONArray();
    for (int i = 0; i < ids.size(); i++)
      for (int j = 0; j < i; j++) {
        JSONObject x = expected.getJSONObject(i), y = expected.getJSONObject(j);
        String left = x.getString("id") + "#" + x.getString("full"),
            right = y.getString("id") + "#" + y.getString("full");
        String value =
            l.one(
                "SELECT value FROM decisions WHERE a=min(?,?) AND b=max(?,?)",
                left,
                right,
                left,
                right);
        if (!value.isEmpty()) reviews.put(new JSONArray().put(j).put(i).put(value));
      }
    return new JSONObject()
        .put("songs", songs)
        .put("expected", expected)
        .put("reviews", reviews)
        .put("source", l.one("SELECT version FROM runs WHERE id=" + run))
        .put("config", new JSONObject(l.one("SELECT config FROM runs WHERE id=" + run)));
  }

  static String analyze(String raw) throws Exception {
    Object input = new JSONTokener(raw).nextValue();
    JSONArray array =
        input instanceof JSONArray ? (JSONArray) input : ((JSONObject) input).getJSONArray("songs");
    if (array.length() == 0 || array.length() > 1000) throw new IOException();
    List<Song> songs = new ArrayList<>();
    Set<String> ids = new HashSet<>();
    int unknown = 0;
    for (int i = 0; i < array.length(); i++) {
      JSONObject j = array.getJSONObject(i);
      if (j.has("catalogAnalysis")) j.remove("catalogAnalysis");
      Song s = Song.fromJson(j);
      if (s.id.isEmpty()
          || s.source.isEmpty()
          || !ids.add(s.source + "/" + s.id)
          || s.title.length() > 1000
          || s.artist.length() > 1000
          || s.fileName.length() > 1000) throw new IOException();
      if (s.date <= 0) unknown++;
      songs.add(s);
    }
    StringBuilder b =
        new StringBuilder(
            "סך השירים · "
                + songs.size()
                + "\nללא תאריך מקור · "
                + unknown
                + "\nאין גישה להיסטוריית הקטלוג או לשמע. הקבוצות חושבו לפי הנתונים בקובץ.\n");
    for (var m : BuildDuplicateIndex.compile(songs))
      b.append("\n")
          .append(m.song.title)
          .append(" · ")
          .append(m.song.artist)
          .append("\nקבוצה חכמה ")
          .append(m.smart)
          .append(" · זהות מדויקת ")
          .append(m.exact)
          .append("\n");
    return b.toString();
  }

  static void transfer(Clean a, Uri u, boolean save) {
    List<Long> ids = a.caseIds;
    Library.worker.execute(
        () -> {
          try {
            if (save) {
              String json = create(a.l, ids).toString();
              try (Writer w =
                  new OutputStreamWriter(a.l.resolver.openOutputStream(u, "wt"), "UTF-8")) {
                w.write(json);
              }
              a.ui.post(() -> a.toast("מקרה הבדיקה נשמר"));
            } else {
              StringBuilder b = new StringBuilder();
              try (Reader in = new InputStreamReader(a.l.resolver.openInputStream(u), "UTF-8")) {
                char[] buf = new char[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                  b.append(buf, 0, n);
                  if (b.length() > 2000000) throw new IOException();
                }
              }
              String text = analyze(b.toString());
              a.ui.post(
                  () -> {
                    if (!a.isDestroyed())
                      a.go(
                          () -> {
                            a.screen("בדיקת קטלוג מקומית");
                            a.note(text);
                          });
                  });
            }
          } catch (Exception e) {
            a.ui.post(
                () -> a.toast("בדקו את הגישה לקובץ ואת מבנה הנתונים. ניתן לייבא עד אלף שירים."));
          }
        });
  }
}
