package com.musicupdater.app;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import java.io.*;
import java.util.*;
import org.json.*;

final class Backup {
  static void page(Clean a) {
    a.screen("גיבוי ושחזור");
    a.note(
        "הגיבוי כולל מיקומים שמורים, הגנות, העדפות, ניסויים והחלטות. קובצי השמע והרשאות הגישה"
            + " נשארים במכשיר.");
    a.button(
        "שמירת גיבוי",
        () ->
            a.startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "Music-Clean-backup.json"),
                50));
    a.button(
        "שחזור מגיבוי או מדוח JSON של 0.2",
        () ->
            a.confirm(
                "שחזור נתונים",
                "הגדרות קיימות יעודכנו. החלטות קיימות לא יידרסו. לא תופעל סריקה.",
                () ->
                    a.startActivityForResult(
                        new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json"), 51)));
  }

  static final String[] tables = {
    "decisions", "sets", "protected", "permanent", "experiments", "ignored"
  };

  static JSONObject backup(Library l) throws Exception {
    JSONObject o =
        new JSONObject()
            .put("format", "music-clean-1")
            .put("prefer", l.prefs.getString("prefer", ""));
    for (String table : tables)
      try (Cursor c = l.query("SELECT * FROM " + table)) {
        JSONArray rows = new JSONArray();
        while (c.moveToNext()) {
          JSONArray row = new JSONArray();
          for (int i = 0; i < c.getColumnCount(); i++) row.put(c.getString(i));
          rows.put(row);
        }
        o.put(table, rows);
      }
    return o;
  }

  // 0.2 exported one array of table rows. Never restore its file ids or actions.
  static JSONObject legacy(JSONArray data) throws Exception {
    JSONObject result = new JSONObject().put("format", "music-clean-1");
    for (String table : tables) result.put(table, new JSONArray());
    boolean scan = false;
    for (int i = 0; i < data.length(); i++) {
      JSONObject row = data.getJSONObject(i);
      switch (row.getString("table")) {
        case "runs":
          if (scan) throw new IOException();
          scan = true;
          Scope scope = new Scope();
          scope.load(new JSONObject(row.getString("config")).getJSONArray("roots"));
          result
              .getJSONArray("sets")
              .put(
                  new JSONArray()
                      .put("סריקה מיובאת " + row.getLong("id"))
                      .put(scope.list().toString()));
          for (Scope.Place p : scope.entries.values())
            if (p.role == 1) result.getJSONArray("protected").put(new JSONArray().put(p.uri));
          break;
        case "decisions":
          result
              .getJSONArray("decisions")
              .put(
                  new JSONArray()
                      .put(row.getString("a"))
                      .put(row.getString("b"))
                      .put(row.getString("value")));
          break;
        case "experiments":
          result
              .getJSONArray("experiments")
              .put(
                  new JSONArray()
                      .put(row.getString("name"))
                      .put(row.getLong("delta"))
                      .put(row.getInt("norm")));
          break;
      }
    }
    if (!scan) throw new IOException();
    return result;
  }

  static void restore(Clean a, JSONObject o) throws Exception {
    if (!o.getString("format").equals("music-clean-1")) throw new IOException();
    Library l = a.l;
    l.db.beginTransaction();
    try {
      for (String table : tables) {
        JSONArray rows = o.getJSONArray(table);
        for (int i = 0; i < rows.length(); i++) {
          JSONArray row = rows.getJSONArray(i);
          int cols =
              table.equals("sets")
                  ? 2
                  : table.equals("protected") || table.equals("ignored") ? 1 : 3;
          if (row.length() != cols) throw new IOException();
          String[] args = new String[cols];
          for (int j = 0; j < cols; j++) {
            args[j] = row.getString(j);
            if (args[j].isEmpty() || args[j].contains("\0")) throw new IOException();
          }
          if (table.equals("decisions")
              && (!Arrays.asList(a.verdicts).contains(args[2])
                  || args[0].compareTo(args[1]) >= 0
                  || !args[0].matches(".+#[a-f0-9]{64}")
                  || !args[1].matches(".+#[a-f0-9]{64}"))) throw new IOException();
          if (table.equals("sets")) new Scope().load(new JSONArray(args[1]));
          if (table.equals("permanent")) new Scope().load(new JSONArray().put(row));
          if (table.equals("protected") && !args[0].startsWith("content://"))
            throw new IOException();
          if (table.equals("experiments")
              && (row.getLong(1) < 0
                  || row.getLong(1) > 999999999
                  || row.getInt(2) < 0
                  || row.getInt(2) > 63)) throw new IOException();
          l.sql(
              "INSERT OR IGNORE INTO "
                  + table
                  + " VALUES("
                  + String.join(",", Collections.nCopies(cols, "?"))
                  + ")",
              (Object[]) args);
        }
      }
      l.db.setTransactionSuccessful();
    } finally {
      l.db.endTransaction();
    }
    l.prefs
        .edit()
        .putString("prefer", o.optString("prefer", l.prefs.getString("prefer", "")))
        .apply();
  }

  static void transfer(Clean a, Uri u, boolean save) {
    Library.worker.execute(
        () -> {
          try {
            if (save)
              try (Writer w =
                  new OutputStreamWriter(a.l.resolver.openOutputStream(u, "wt"), "UTF-8")) {
                w.write(backup(a.l).toString());
              }
            else
              try (Reader in = new InputStreamReader(a.l.resolver.openInputStream(u), "UTF-8")) {
                StringBuilder b = new StringBuilder();
                char[] buf = new char[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                  b.append(buf, 0, n);
                  if (b.length() > 8000000) throw new IOException();
                }
                Object input = new JSONTokener(b.toString()).nextValue();
                restore(
                    a, input instanceof JSONArray ? legacy((JSONArray) input) : (JSONObject) input);
              }
            a.ui.post(
                () -> a.toast(save ? "הגיבוי נשמר" : "הנתונים שוחזרו. בדקו את הרשאות המיקומים."));
          } catch (Exception e) {
            a.ui.post(() -> a.toast("בדקו שהקובץ נגיש ושהגיבוי תקין"));
          }
        });
  }
}
