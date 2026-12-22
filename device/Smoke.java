package com.musicupdater.app;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;

public class Smoke extends Instrumentation {
  @Override
  public void onCreate(Bundle args) {
    super.onCreate(args);
    start();
  }

  void require(boolean ok, String why) {
    if (!ok) throw new AssertionError(why);
  }

  @Override
  public void onStart() {
    Bundle report = new Bundle();
    Context context = getTargetContext();
    List<Uri> generated = new ArrayList<>();
    int status = Activity.RESULT_CANCELED;
    try {
      Library l = Library.get(context);
      long seed = System.currentTimeMillis();
      for (String sample : new String[] {"one", "one", "retag", "other", "broken"}) {
        ContentValues v = new ContentValues();
        v.put("_display_name", "mc-" + seed + "-" + generated.size() + ".mp3");
        v.put("relative_path", "Music/MusicCleanSmoke" + seed);
        v.put("mime_type", "audio/mpeg");
        v.put("is_pending", 1);
        Uri u = l.resolver.insert(MediaStore.Audio.Media.getContentUri("external_primary"), v);
        generated.add(u);
        try (InputStream in = getContext().getAssets().open(sample + ".mp3");
            OutputStream out = l.resolver.openOutputStream(u)) {
          byte[] buf = new byte[16384];
          for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
        }
        v.clear();
        v.put("is_pending", 0);
        l.resolver.update(u, v, null, null);
      }
      long id = System.currentTimeMillis();
      l.start(id, "{\"policy\":0,\"mode\":2,\"roots\":[[\"media:external_primary\",0,1]]}");
      while (Library.busy) Thread.sleep(100);
      String errors =
          l.one("SELECT group_concat(detail) FROM events WHERE kind='תקלה' AND r=" + id);
      require(
          l.one("SELECT state FROM runs WHERE id=" + id).startsWith("הסתיימה"), "scan " + errors);
      String where = "r=" + id + " AND name LIKE 'mc-" + seed + "-%'";
      require(l.count("files WHERE " + where) == 5, "fixture discovery " + errors);
      try (android.database.Cursor rows = l.query("SELECT * FROM files WHERE " + where)) {
        Storage storage =
            new Storage(MediaDocument.forStorage(context), Store.get(context), new AppSettings());
        while (rows.moveToNext()) {
          String original = Library.s(rows, "uri");
          String wrapped = MediaDocument.wrap(original);
          require(original.equals(MediaDocument.unwrap(wrapped)), "URI roundtrip");
          Store.AudioFile indexed = Store.get(context).audioFile(wrapped);
          require(indexed != null && storage.unchanged(indexed), "document projection " + original);
        }
      }
      require(l.count("files WHERE " + where + " AND full<>''") == 5, "hashing " + errors);
      require(l.count("files WHERE " + where + " AND issue<>''") >= 1, "malformed input");
      for (String e : new String[] {"מכשיר", "קטלוג", "קובץ", "שמע"}) {
        long n =
            l.count(
                "groupset WHERE engine='"
                    + e
                    + "' AND f IN (SELECT id FROM files WHERE "
                    + where
                    + ")");
        require(
            n >= 2,
            "missing "
                + e
                + " "
                + errors
                + " "
                + l.one("SELECT group_concat(detail) FROM events WHERE r=" + id));
        if (e.equals("שמע")) require(n == 3, "payload count=" + n);
        if (e.equals("קובץ")) require(n == 2, "full hash count=" + n);
        report.putLong(e, n);
      }
      Intent launch = new Intent(context, Clean.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      Clean a = (Clean) startActivitySync(launch);
      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.r = id;
            a.files();
            a.filters();
            a.groupsPage();
            a.reports();
            a.experiments();
            a.compareEngines();
            a.history();
            a.settings();
            a.home();
          });
      report.putString("result", "MUSIC_CLEAN_PASS");
      status = Activity.RESULT_OK;
    } catch (Throwable e) {
      report.putString("failure", android.util.Log.getStackTraceString(e));
    } finally {
      for (Uri u : generated)
        try {
          context.getContentResolver().delete(u, null, null);
        } catch (Exception ignored) {
        }
      finish(status, report);
    }
  }
}
