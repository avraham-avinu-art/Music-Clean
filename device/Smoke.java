package com.musicupdater.app;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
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

  private static volatile String stage = "הפעלת בדיקות";
  private volatile long lastStep = android.os.SystemClock.elapsedRealtime();

  private void checkpoint(String message) {
    stage = message;
    lastStep = android.os.SystemClock.elapsedRealtime();
    Bundle b = new Bundle();
    b.putString("step", message);
    sendStatus(1, b);
  }

  private Thread watchdog(Thread test) {
    Thread diagnostic =
        new Thread(
            () -> {
              try {
                while (android.os.SystemClock.elapsedRealtime() - lastStep < 150000)
                  Thread.sleep(2000);
              } catch (InterruptedException complete) {
                return;
              }
              Bundle report = new Bundle();
              StringBuilder traces = new StringBuilder(stage + " " + Library.progress);
              for (var entry : Thread.getAllStackTraces().entrySet()) {
                Thread t = entry.getKey();
                if (t == test
                    || t.getName().startsWith("pool-")
                    || t == android.os.Looper.getMainLooper().getThread()) {
                  traces.append("\n").append(t.getName()).append(" ").append(t.getState());
                  for (StackTraceElement frame : entry.getValue())
                    traces.append("\n").append(frame);
                }
              }
              report.putString("timeout", traces.toString());
              finish(Activity.RESULT_CANCELED, report);
            },
            "watchdog");
    diagnostic.setDaemon(true);
    diagnostic.start();
    return diagnostic;
  }

  void capture(Clean a, String name) throws Exception {
    waitForIdleSync();
    android.os.SystemClock.sleep(450);
    runOnMainSync(
        () -> {
          for (int i = 0; i < a.page.getChildCount(); i++) {
            android.view.View v = a.page.getChildAt(i);
            if (v instanceof android.widget.Button)
              require(
                  v.getTextAlignment() == android.view.View.TEXT_ALIGNMENT_CENTER,
                  "button alignment " + name);
          }
        });
    android.graphics.Bitmap bitmap = getUiAutomation().takeScreenshot();
    ContentResolver resolver = getTargetContext().getContentResolver();
    ContentValues image = new ContentValues();
    image.put("_display_name", name + ".png");
    image.put("relative_path", "Pictures/MusicCleanSmoke");
    image.put("mime_type", "image/png");
    image.put("is_pending", 1);
    Uri uri = resolver.insert(MediaStore.Images.Media.getContentUri("external_primary"), image);
    try (OutputStream out = resolver.openOutputStream(uri)) {
      require(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out), "screenshot");
    } finally {
      bitmap.recycle();
    }
    image.clear();
    image.put("is_pending", 0);
    require(resolver.update(uri, image, null, null) == 1, "publish test screenshot");
    try (android.database.Cursor row =
        resolver.query(uri, new String[] {"_display_name"}, null, null, null)) {
      require(row != null && row.moveToFirst(), "test screenshot path");
      Bundle data = new Bundle();
      data.putString("capture_" + name, row.getString(0));
      sendStatus(1, data);
    }
  }

  String root(String name) {
    return "content://org.musicclean.fixtures/tree/" + name;
  }

  long scan(Library l, String cfg, int n) throws Exception {
    long id = l.nextScanId();
    l.start(id, cfg);
    while (Library.busy) Thread.sleep(30);
    require(
        l.count("files WHERE r=" + id) == n
            && "הסתיימה".equals(l.one("SELECT state FROM runs WHERE id=" + id)),
        "scope "
            + cfg
            + " "
            + l.one("SELECT group_concat(detail) FROM events WHERE r=" + id + " AND kind='תקלה'"));
    require(
        l.count("groupset g JOIN files f ON f.id=g.f WHERE g.r=" + id + " AND f.r<>g.r") == 0,
        "foreign membership");
    return id;
  }

  void scopes(Library l, Bundle report) throws Exception {
    require(
        l.count("roots") == 0
            && l.count("known") == 1
            && l.count("permanent") == 0
            && l.count("decisions WHERE a='prior-a'") == 1
            && l.count("runs WHERE id=1704067200000") == 1
            && l.prefs.getString("prefer", "").equals("primary"),
        "upgrade data");
    l.sql("DELETE FROM decisions WHERE a='prior-a'");
    report.putString(
        "upgrade",
        "0.2.0 to 0.3.0 preserved history, preference and decision, migrated old roots without"
            + " selection");
    Scope first = new Scope();
    first.mode = 4;
    first.add(root("A"));
    String snapshot = first.snapshot();
    long a = scan(l, snapshot, 3);
    // A-B and B-C alone must not turn into a three-way match.
    l.db.beginTransactionNonExclusive();
    try {
      l.sql("DELETE FROM groupset WHERE r=?", a);
      long x = Long.parseLong(l.one("SELECT min(id) FROM files WHERE r=" + a));
      long z = Long.parseLong(l.one("SELECT max(id) FROM files WHERE r=" + a));
      long y =
          Long.parseLong(
              l.one("SELECT id FROM files WHERE r=" + a + " AND id>" + x + " AND id<" + z));
      for (long[] edge : new long[][] {{x, y}, {y, z}})
        l.sql("INSERT INTO evidence VALUES(?,?,?,'פרטים','fixture')", a, edge[0], edge[1]);
      Unified.build(l, a);
      require(
          l.count("bundles WHERE r=" + a) == 2
              && l.count("summary WHERE r=" + a + " AND level=2 AND free=0") == 1,
          "chain merged");
    } finally {
      l.db.endTransaction();
    }
    require(l.count("summary WHERE r=" + a + " AND n=3") == 1, "test rollback");
    Scope second = new Scope();
    require(second.entries.isEmpty(), "stale draft");
    second.mode = 4;
    second.add(root("B"));
    String bcfg = second.snapshot();
    long b = scan(l, bcfg, 5);
    require(l.count("files WHERE r=" + b + " AND name LIKE 'A-%'") == 0, "stale A");
    require(l.count("summary WHERE r=" + b + " AND n=5 AND extra=4") == 1, "unified copies");
    blocked(
        () ->
            new Removal(
                    l,
                    b,
                    Collections.singletonList(
                        Long.parseLong(l.one("SELECT min(id) FROM files WHERE r=" + a))),
                    null)
                .dryRun(),
        "wrong run");
    second.add(root("A"));
    second.add(root("A"));
    second.saveLibrary(l);
    second.mode = 5;
    long lib = scan(l, second.snapshot(), 8);
    require(
        l.count("collection") == 8 && l.count("groupset WHERE r=" + lib) == 0,
        "independent library");
    second.mode = 4;
    l.sql("INSERT OR REPLACE INTO sets VALUES('AB',?)", second.list().toString());
    second.entries.clear();
    require(second.list().length() == 0, "clear");
    second.load(new org.json.JSONArray(l.one("SELECT data FROM sets WHERE name='AB'")));
    require(second.list().length() == 2, "explicit set");
    long ab = l.nextScanId();
    l.start(ab, second.snapshot());
    second.entries.clear();
    while (Library.busy) Thread.sleep(40);
    require(
        l.count("files WHERE r=" + ab) == 8 && l.count("summary WHERE r=" + ab + " AND n=8") == 1,
        "live mutation");
    scan(l, l.one("SELECT config FROM runs WHERE id=" + a), 3);
    require(l.count("collection") == 8, "partial erased library");
    second.add(root("C"));
    long c = scan(l, second.snapshot(), 10);
    require(l.count("summary WHERE r=" + c + " AND n=10") == 1, "10 copies");
    second.entries.clear();
    second.add(root("D"));
    long interrupted = l.nextScanId();
    l.start(interrupted, second.snapshot());
    Library.paused = true;
    Thread.sleep(200);
    require(Library.busy, "pause ignored");
    Library.stop = true;
    Library.paused = false;
    while (Library.busy) Thread.sleep(20);
    require(
        "בוטלה".equals(l.one("SELECT state FROM runs WHERE id=" + interrupted)), "cancel ignored");
    long d = scan(l, l.one("SELECT config FROM runs WHERE id=" + interrupted), 100);
    require(l.count("summary WHERE r=" + d + " AND free>0") == 0, "unknown storage estimate");

    require(l.count("summary WHERE r=" + d + " AND n=100 AND extra=99") == 1, "100 copies");
    report.putString(
        "scope",
        "A=3 B=5 AB=8 library=8 repeat=3 C=10 dense=100; no foreign results; stages_ms="
            + l.one("SELECT group_concat(stage||'='||elapsed) FROM timing WHERE r=" + d));
  }

  String signatures(Library l, long id) {
    return l.one(
        "SELECT group_concat(v) FROM (SELECT engine||':'||name||':'||full||':'||audio AS v FROM"
            + " groupset JOIN files ON f=id WHERE groupset.r="
            + id
            + " ORDER BY engine,name)");
  }

  interface Attempt {
    void run() throws Exception;
  }

  void blocked(Attempt action, String scenario) throws Exception {
    try {
      action.run();
    } catch (IOException denied) {
      return;
    }
    throw new AssertionError("not blocked: " + scenario);
  }

  void removalChecks(Library l, long id, List<Long> ids, List<Uri> generated, Bundle report)
      throws Exception {
    for (int i = 0; i < generated.size(); i++) {
      require(
          generated.get(i).toString().equals(l.one("SELECT uri FROM files WHERE id=" + ids.get(i))),
          "test must own each fixture");
    }
    long first = ids.get(0), second = ids.get(1);
    Removal remove = new Removal(l, id, Collections.singletonList(second), null);
    blocked(() -> remove.commit(true), "manual split");
    l.sql(
        "DELETE FROM decisions WHERE a=? AND b=?",
        l.one("SELECT k||'#'||full FROM files WHERE id=" + first),
        l.one("SELECT k||'#'||full FROM files WHERE id=" + second));
    require(remove.dryRun() > 0, "dry run");
    require(
        new Removal(l, id, Collections.singletonList(second), null).request(false) != null,
        "system request");
    require(l.digest(generated.get(1)).size > 0, "dry run changed file");
    blocked(() -> remove.commit(false), "cancelled");
    l.sql("UPDATE files SET role=1 WHERE id=?", second);
    blocked(() -> remove.commit(true), "reference");
    l.sql("UPDATE files SET role=0 WHERE id=?", second);
    blocked(() -> new Removal(l, id, ids.subList(0, 2), null).commit(true), "entire binary group");
    l.sql("UPDATE files SET removed=1 WHERE id=?", first);
    blocked(() -> remove.commit(true), "no remaining file");
    l.sql("UPDATE files SET removed=0 WHERE id=?", first);
    require(remove.dryRun() > 0, "survivor reconnected");
    try (OutputStream out = l.resolver.openOutputStream(generated.get(4), "wt")) {
      out.write("changed!".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    blocked(
        () -> new Removal(l, id, Arrays.asList(second, ids.get(4)), null).commit(true),
        "changed selection");
    require(l.digest(generated.get(1)).size > 0, "batch preflight must precede writes");
    remove.commit(true);
    require(remove.completed == 1 && remove.errors.isEmpty(), "real deletion " + remove.errors);
    try (android.database.Cursor deleted =
        l.resolver.query(generated.get(1), new String[] {"_id"}, null, null, null)) {
      require(deleted != null && !deleted.moveToFirst(), "provider still returns deleted entry");
    }
    require(
        l.digest(generated.get(0))
            .fullSha256
            .equals(l.one("SELECT full FROM files WHERE id=" + first)),
        "survivor changed");
    require(
        l.count("events WHERE r=" + id + " AND kind='מחיקה'") == 1, "incorrect deletion journal");
    blocked(() -> remove.commit(true), "replay");
    report.putString(
        "removal",
        "dry run, denial, reference, split, last copy, changed batch, confirmed delete, survivor"
            + " and replay passed");
  }

  @Override
  public void onStart() {
    Bundle report = new Bundle();
    Context context = getTargetContext();
    List<Uri> generated = new ArrayList<>();
    int status = Activity.RESULT_CANCELED;
    Thread monitor = watchdog(Thread.currentThread());
    try {
      checkpoint("oracle");
      String oracle = org.musicclean.oracle.Reference.run(this);
      checkpoint("integrated");
      String actual = Reference.run(this);
      require(oracle.equals(actual), "upstream Android trace diverged");
      report.putString(
          "parity", "9 + 9 device tests and exact trace equality, length " + actual.length());
      Library l = Library.get(context);
      checkpoint("scopes");
      scopes(l, report);
      checkpoint("fixtures");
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
      checkpoint("scan");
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
      // Source parity mode must not inject independent content audit groups.
      for (String e : new String[] {"מכשיר", "קטלוג"}) {
        long n = l.count("groupset WHERE r=" + id + " AND engine='" + e + "'");
        require(n >= 2, "missing original source engine " + e);
        report.putLong(e, n);
      }
      require(
          l.count("groupset WHERE r=" + id + " AND engine IN ('קובץ','שמע')") == 0,
          "content audit leaked into source engines");
      require(Library.sameBytes(l.resolver, generated.get(0), generated.get(1)), "same bytes");
      require(!Library.sameBytes(l.resolver, generated.get(0), generated.get(2)), "tag change");
      require(!Library.sameBytes(l.resolver, generated.get(0), generated.get(3)), "same size only");
      List<Long> ids = new ArrayList<>();
      try (android.database.Cursor files =
          l.query("SELECT id FROM files WHERE " + where + " ORDER BY name")) {
        while (files.moveToNext()) ids.add(files.getLong(0));
      }
      long links = l.count("evidence WHERE r=" + id + " AND kind IN ('פרטים','צליל')");
      require(
          l.count(
                  "evidence e LEFT JOIN files a ON e.a=a.id LEFT JOIN files b ON e.b=b.id WHERE"
                      + " e.r="
                      + id
                      + " AND (a.r<>e.r OR b.r<>e.r OR a.id IS NULL OR b.id IS NULL OR e.a>=e.b)")
              == 0,
          "foreign candidates");
      // Independent descriptor expansion is intentionally disabled in source
      // parity mode. Its evidence must not alter original engine results.
      require(links == 0, "experimental evidence leaked into source scan");
      report.putLong("extendedLinks", links);
      checkpoint("descriptors");
      int direct = l.direct.get();
      require(direct >= 4, "direct file descriptors " + direct);
      for (int i = 0; i < 4; i++) {
        Uri uri = generated.get(i);
        File tmp = File.createTempFile("original", ".mp3", context.getCacheDir());
        try {
          try (InputStream in = l.resolver.openInputStream(uri);
              FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
          }
          AudioContent.validate(tmp);
          AudioHasher.Hashes h = AudioHasher.hash(tmp, () -> false);
          AudioMetadata.Value tags = AudioMetadata.read(tmp, () -> false);
          require(
              l.one("SELECT full||audio||title||artist||duration FROM files WHERE id=" + ids.get(i))
                  .equals(
                      h.fullSha256 + h.audioSha256 + tags.title + tags.artist + tags.durationMs),
              "descriptor mismatch " + i);
        } finally {
          tmp.delete();
        }
      }
      checkpoint("trials");
      String before = signatures(l, id);
      l.sql("INSERT OR REPLACE INTO experiments VALUES('strict',0,0)");
      l.sql("INSERT OR REPLACE INTO experiments VALUES('relaxed',3000,47)");
      long trial = Trials.run(l, id, "strict", null);
      require(Trials.run(l, id, "relaxed", "strict") > trial, "trial id collision");
      require(signatures(l, id).equals(before), "trial mutated source");
      checkpoint("replay");
      long again = l.nextScanId();
      l.start(again, l.one("SELECT config FROM runs WHERE id=" + id));
      while (Library.busy) Thread.sleep(50);
      report.putString(
          "scan",
          "direct="
              + direct
              + " cached="
              + l.cached
              + " cold_read_ms="
              + l.one("SELECT readms FROM runs WHERE id=" + id)
              + " warm_read_ms="
              + l.one("SELECT readms FROM runs WHERE id=" + again)
              + " stages="
              + l.one("SELECT group_concat(stage||'='||elapsed) FROM timing WHERE r=" + again));
      require(
          l.cached.get() >= 3 && signatures(l, again).equals(before),
          "repeat scan "
              + report.getString("scan")
              + " "
              + l.one("SELECT group_concat(detail) FROM events WHERE r=" + again));
      checkpoint("activity");
      Intent launch = new Intent(context, Clean.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      Clean a = (Clean) startActivitySync(launch);
      checkpoint("home");
      capture(a, "home");
      runOnMainSync(a::fresh);
      checkpoint("locations");
      capture(a, "scan");
      runOnMainSync(
          () -> {
            a.wizard.scope.add(root("B"));
            a.go(a.wizard::options);
            a.onBackPressed();
            require(a.wizard.scope.entries.size() == 1, "lost selection");
          });
      runOnMainSync(() -> a.go(a::groupsPage));
      checkpoint("groups");
      capture(a, "results");
      runOnMainSync(() -> a.go(a::libraryPage));
      capture(a, "library");
      for (String q : new String[] {"B-", ""}) {
        runOnMainSync(() -> a.browser.input.setText(q));
        int expected = q.isEmpty() ? 8 : 5;
        for (int i = 0; i < 80; i++) {
          SystemClock.sleep(100);
          waitForIdleSync();
          if (a.browser.count == expected) break;
        }
        require(a.browser.count == expected, "search " + q + " got " + a.browser.count);
      }
      require(
          Cases.analyze(Cases.create(l, ids.subList(0, 2)).toString()).contains("סך השירים · 2"),
          "case import");
      runOnMainSync(
          () -> {
            a.sort = 4;
            a.browser.st.down = true;
            a.format = "mp3";
            a.browser.query(false);
          });
      for (int i = 0; i < 60 && a.browser.count == 0; i++) Thread.sleep(100);
      require(
          a.browser.count == 8 && a.browser.sql.contains("modified DESC"), "date sort and format");
      runOnMainSync(
          () -> {
            a.format = "";
            a.sort = 0;
            a.browser.st.down = false;
            a.browser.list.setSelection(8);
          });
      waitForIdleSync();
      sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_UP);
      waitForIdleSync();
      report.putString("search", "B=5 clear=8 cases=2");

      runOnMainSync(() -> a.go(() -> a.file(ids.get(0))));
      capture(a, "details");
      runOnMainSync(() -> a.go(a::settings));
      capture(a, "settings");
      runOnMainSync(() -> a.go(a::lab));
      capture(a, "lab");
      runOnMainSync(() -> a.go(a::reports));
      capture(a, "reports");
      runOnMainSync(() -> a.go(a::filters));
      capture(a, "filters");
      runOnMainSync(() -> a.go(a::history));
      capture(a, "history");
      runOnMainSync(
          () -> {
            a.fresh();
            require(a.wizard.scope.entries.isEmpty(), "inherited selection");
            a.wizard.add(generated.get(0).toString());
            a.refresh();
          });
      Library.worker.submit(() -> {}).get();
      capture(a, "wizard");
      runOnMainSync(
          () -> {
            boolean shown = false;
            for (int i = 0; i < a.page.getChildCount(); i++) {
              if (a.page.getChildAt(i) instanceof android.widget.Button b) {
                String text = b.getText().toString();
                if (text.contains("mc-" + seed + "-0.mp3")
                    && text.contains("ניתן לקריאה")
                    && !text.contains("תיקיות משנה")) shown = true;
              }
            }
            require(shown, "selected filename or status missing");
          });
      runOnMainSync(
          () -> {
            a.fresh();
            require(a.wizard.scope.entries.isEmpty(), "wizard contamination");
            a.go(
                () ->
                    a.groupPage(
                        "מאוחד",
                        l.one(
                            "SELECT g FROM summary WHERE r=" + again + " ORDER BY level LIMIT 1")));
          });
      capture(a, "group");
      runOnMainSync(() -> a.go(() -> a.compare(ids.subList(0, 2))));
      capture(a, "compare");
      runOnMainSync(
          () -> {
            a.r = id;
            a.selectScope(id);
            a.picks.add(ids.get(1));
            a.go(a::management);
          });
      capture(a, "manage");
      runOnMainSync(
          () -> {
            a.picks.clear();
            a.r = again;
          });

      runOnMainSync(
          () -> {
            a.go(() -> a.play(ids.subList(0, 2)));
            a.deck.start(ids, 0, false);
          });
      capture(a, "player");
      for (int i = 0; i < 60 && !a.deck.ready; i++) {
        SystemClock.sleep(100);
        waitForIdleSync();
      }
      runOnMainSync(
          () -> {
            require(a.deck.ready, "audio did not prepare");
            a.deck.close();
            a.home();
          });
      Backup.restore(a, Backup.backup(l));
      require(new Scope().entries.isEmpty(), "restore contaminated selection");

      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.r = id;
            require(
                a.getWindow().getDecorView().getLayoutDirection()
                    == android.view.View.LAYOUT_DIRECTION_RTL,
                "RTL");
            a.files();
            a.term = "mc-" + seed;
            a.files();
            a.term = "";
            a.file(ids.get(0));
            a.groupPage(
                "קטלוג",
                l.one("SELECT g FROM groupset WHERE r=" + id + " AND engine='קטלוג' LIMIT 1"));
            List<Long> pair = ids.subList(0, 2);
            a.compare(pair);
            a.play(pair);
            a.review(pair, 3);
            a.review(pair, 0);
            require(a.decision(ids.get(0), ids.get(1)).equals(a.verdicts[3]), "manual split lost");
            a.picks.addAll(pair);
            try {
              a.management();
              for (int i = 0; i < a.page.getChildCount(); i++) {
                android.view.View view = a.page.getChildAt(i);
                if (view instanceof android.widget.Button)
                  require(
                      !((android.widget.Button) view)
                          .getText()
                          .toString()
                          .contains("מחיקה לצמיתות"),
                      "unsafe bulk action");
              }
              a.quality();
              a.locations();
            } catch (Exception e) {
              throw new AssertionError(e);
            }
            a.picks.clear();
            a.filters();
            a.groupsPage();
            a.reports();
            a.experiments();
            a.compareEngines();
            a.history();
            a.settings();
            a.home();
          });
      checkpoint("export");
      for (boolean json : new boolean[] {true, false}) {
        File result = File.createTempFile("report", json ? ".json" : ".csv", context.getCacheDir());
        try {
          a.export(Uri.fromFile(result), json);
          Library.worker.submit(() -> {}).get();
          String data =
              new String(
                  java.nio.file.Files.readAllBytes(result.toPath()),
                  java.nio.charset.StandardCharsets.UTF_8);
          require(
              data.contains("groupset")
                  && data.contains("trials")
                  && data.contains("timing")
                  && data.contains("mc-" + seed),
              "export incomplete");
          if (json) {
            require(new org.json.JSONArray(data).length() > 5, "JSON invalid");
            require(
                Backup.legacy(new org.json.JSONArray(data)).getJSONArray("sets").length() == 1,
                "legacy parser");
          } else require(data.startsWith("\uFEFFtable,row,column,value"), "CSV header");
        } finally {
          result.delete();
        }
      }
      report.putString("export", "CSV and JSON parsed on device");
      checkpoint("strict");
      long strict = l.nextScanId();
      l.start(
          strict,
          new org.json.JSONObject(l.one("SELECT config FROM runs WHERE id=" + id))
              .put("mode", 4)
              .put("strict", true)
              .toString());
      while (Library.busy) Thread.sleep(50);
      require(
          l.cached.get() == 0
              && l.count("groupset WHERE r=" + strict + " AND engine='קובץ'") == 2
              && l.count("groupset WHERE r=" + strict + " AND engine='שמע'") == 3
              && l.count("groupset WHERE r=" + strict + " AND engine IN ('מכשיר','קטלוג')") == 0,
          "strict content path");
      report.putString(
          "strict",
          l.one("SELECT group_concat(stage||'='||elapsed) FROM timing WHERE r=" + strict));
      checkpoint("audio content option");
      long withoutAudio = l.nextScanId();
      l.start(
          withoutAudio,
          new org.json.JSONObject(l.one("SELECT config FROM runs WHERE id=" + id))
              .put("mode", 4)
              .put("strict", true)
              .put("audioContent", false)
              .toString());
      while (Library.busy) Thread.sleep(50);
      require(
          l.one("SELECT state FROM runs WHERE id=" + withoutAudio).equals("הסתיימה")
              && l.count("groupset WHERE r=" + withoutAudio + " AND engine='קובץ'") == 2
              && l.count("groupset WHERE r=" + withoutAudio + " AND engine='שמע'") == 0,
          "audio content opt-out");
      report.putString("audioContent", "opt-out preserves full-file groups");
      // The fast path must be observable, and the opt-out must not
      // accidentally suppress the full-file duplicate engine.
      require(
          l.count("events WHERE r=" + withoutAudio
              + " AND kind='סינון קבצים ללא מועמד'") == 1,
          "missing full-only prefilter accounting");

      // Compare every exact-file group member across runs, not only the
      // number of memberships. Run-local row IDs differ, so compare file keys.
      String fullMembers =
          "SELECT g.g, f.k FROM groupset g JOIN files f ON f.id=g.f "
              + "WHERE g.r=? AND g.engine='קובץ'";
      String diff =
          "SELECT count(*) FROM ("
              + "SELECT g,k FROM (" + fullMembers + ") WHERE 1=1"
              + " EXCEPT SELECT g,k FROM (" + fullMembers + ") WHERE 1=1)";
      // Parameter order: enabled run, disabled run.
      require(
          Long.parseLong(l.one(diff, "" + strict, "" + withoutAudio)) == 0
              && Long.parseLong(l.one(diff, "" + withoutAudio, "" + strict)) == 0,
          "audio opt-out changed exact-file group membership");

      // A full-file digest is still calculated even when audio matching is
      // disabled, and the optional audio group must not leak into results.
      require(
          l.count("files WHERE r=" + withoutAudio + " AND length(full)=64") > 0,
          "audio opt-out skipped full-file hashing");
      require(
          l.count("groupset WHERE r=" + withoutAudio + " AND engine='שמע'") == 0,
          "audio opt-out emitted audio group");

      checkpoint("fuzzy evidence diagnostics");
      require(Trials.textSimilarity("שלום", "שלום", 1) == 100,
          "identical normalized titles must score 100");
      require(Trials.textSimilarity("שלום", "שלומי", 1) < 100,
          "different titles must not score exact");
      require(Trials.textSimilarity("", "שלום", 1) == -1,
          "missing title must remain unknown");
      org.json.JSONObject fuzzy = new org.json.JSONObject()
          .put("artist", 0).put("title", 100).put("filename", 0)
          .put("album", 0).put("duration", 0).put("date", 0)
          .put("size", 0).put("threshold", 60).put("similarity", 70);
      org.json.JSONObject breakdown = Trials.evidenceDetail(fuzzy,
          new String[]{"", "שלום", "", ""}, new String[]{"", "שלומי", "", ""},
          1, 0, 0, 0, 0, 0, 0, 0, 10);
      require(breakdown.getInt("score") == 100
              && breakdown.getJSONObject("title").getInt("similarity") >= 70,
          "fuzzy evidence breakdown incorrect");
      checkpoint("weighted evidence scoring");
      org.json.JSONObject weights = new org.json.JSONObject()
          .put("artist", 30).put("title", 30).put("filename", 10)
          .put("album", 10).put("duration", 10).put("date", 5)
          .put("size", 5).put("threshold", 65);
      String[] evidenceLeft = {"אמן אחד", "כותרת", "track.mp3", "אלבום"};
      String[] evidenceRight = {"אמן אחד", "כותרת", "other.mp3", "אלבום"};
      int strong = Trials.weightedScore(weights, evidenceLeft, evidenceRight, 1,
          180000, 180500, 4000000, 4010000, 0, 0, 5000, 10);
      require(strong >= 65, "strong weighted evidence rejected");
      weights.put("threshold", 95);
      require(strong < weights.getInt("threshold"), "weighted threshold ignored");
      weights.put("artist", 0);
      int withoutArtist = Trials.weightedScore(weights, evidenceLeft, evidenceRight, 1,
          180000, 180500, 4000000, 4010000, 0, 0, 5000, 10);
      require(withoutArtist >= 0 && withoutArtist <= 100, "weighted score out of range");
      checkpoint("custom scan configuration");
      Scope customScope = new Scope();
      customScope.add("media:external_primary");
      customScope.mode = 6;
      customScope.customRule = "custom-qa";
      org.json.JSONObject customSnapshot = new org.json.JSONObject(customScope.snapshot());
      require(customSnapshot.getInt("mode") == 6
              && "custom-qa".equals(customSnapshot.getString("customRule")),
          "custom scan selection lost");
      // Execute the custom scan end-to-end, not just serialize its settings.
      l.sql("INSERT OR REPLACE INTO experiments(name,delta,norm) VALUES(?,?,?)",
          "custom-qa", 5000, 1);
      l.sql("INSERT OR REPLACE INTO experiment_weights(name,config) VALUES(?,?)",
          "custom-qa", new org.json.JSONObject()
              .put("artist", 0).put("title", 100).put("filename", 0)
              .put("album", 0).put("duration", 0).put("date", 0)
              .put("size", 0).put("threshold", 100)
              .put("similarity", 100).toString());
      Scope actualCustom = new Scope();
      actualCustom.add(root("A"));
      actualCustom.mode = 6;
      actualCustom.customRule = "custom-qa";
      long customRun = scan(l, actualCustom.snapshot(), 3);
      require(l.count("files WHERE r=" + customRun) == 3,
          "custom scan failed to discover files");
      require(l.count("groupset WHERE r=" + customRun
              + " AND engine NOT IN ('מותאם אישית')") == 0,
          "source engine leaked into custom scan");
      l.sql("DELETE FROM experiment_weights WHERE name=?", "custom-qa");
      l.sql("DELETE FROM experiments WHERE name=?", "custom-qa");
      checkpoint("experiment evidence controls");
      l.sql("INSERT OR REPLACE INTO experiments(name,delta,norm) VALUES(?,?,?)",
          "qa-evidence", 5000, 64 | 128 | 16);
      l.sql("INSERT OR REPLACE INTO experiment_limits(name,size_percent) VALUES(?,?)",
          "qa-evidence", 7);
      org.json.JSONObject evidenceConfig = new org.json.JSONObject(Trials.summary(l, "qa-evidence"));
      require(evidenceConfig.getInt("delta") == 5000
              && evidenceConfig.getInt("sizePercent") == 7
              && evidenceConfig.getInt("flags") == (64 | 128 | 16),
          "experimental evidence settings not persisted");
      l.sql("DELETE FROM experiment_limits WHERE name=?", "qa-evidence");
      l.sql("DELETE FROM experiments WHERE name=?", "qa-evidence");
      checkpoint("audio preference persistence");
      l.prefs.edit().putBoolean("scan_audio_content", false).commit();
      ScanWizard restoredOff = new ScanWizard(a, new Scope(), false);
      require(!restoredOff.scope.audioContent, "audio preference off not restored");
      l.prefs.edit().putBoolean("scan_audio_content", true).commit();
      ScanWizard restoredOn = new ScanWizard(a, new Scope(), false);
      require(restoredOn.scope.audioContent, "audio preference on not restored");
      l.prefs.edit().remove("scan_audio_content").commit();
      ScanWizard defaultOn = new ScanWizard(a, new Scope(), false);
      require(defaultOn.scope.audioContent, "audio preference default changed");
      // Verify the serialized scan configuration actually carries the
      // user's choice; restoring the wizard alone does not prove this.
      Scope audioDisabled = new Scope();
      audioDisabled.add(root("B"));
      audioDisabled.audioContent = false;
      require(
          !new org.json.JSONObject(audioDisabled.snapshot()).getBoolean("audioContent"),
          "audio preference lost in scan snapshot");
      Scope audioEnabled = new Scope();
      audioEnabled.add(root("B"));
      require(
          new org.json.JSONObject(audioEnabled.snapshot()).getBoolean("audioContent"),
          "audio preference default missing from scan snapshot");
      checkpoint("media to folder");
      Scope folder = new Scope();
      folder.mode = 4;
      folder.add(root("B"));
      long after = scan(l, folder.snapshot(), 5);
      require(l.count("files WHERE r=" + after + " AND name LIKE 'B-%'") == 5, "media leak");
      checkpoint("delete");
      removalChecks(l, id, ids, generated, report);
      checkpoint("foreground");
      Thread.sleep(2800);
      Scope foreground = new Scope();
      foreground.add(root("D"));
      foreground.mode = 4;
      String chosen = foreground.snapshot();
      runOnMainSync(
          () -> {
            a.start(chosen);
            Library.paused = true;
          });
      capture(a, "progress");
      require(Library.busy && Library.paused, "service pause");
      Library.paused = false;
      while (Library.busy) Thread.sleep(40);
      require(
          l.count("files WHERE r=" + l.run) == 100
              && "הסתיימה".equals(l.one("SELECT state FROM runs WHERE id=" + l.run)),
          "foreground completion");
      Thread.sleep(800);
      runOnMainSync(a::home);
      consent(a, l, report);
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
      monitor.interrupt();
      finish(status, report);
    }
  }

  void consent(Clean a, Library l, Bundle report) throws Exception {
    checkpoint("external media");
    String item =
        l.resolver
            .call(Uri.parse("content://org.musicclean.fixtures"), "tone", null, null)
            .getString("uri");
    Scope only = new Scope();
    only.mode = 4;
    only.add(item);
    long run = scan(l, only.snapshot(), 1);
    long id = Long.parseLong(l.one("SELECT id FROM files WHERE r=" + run));
    require(
        item.equals(l.one("SELECT uri FROM files WHERE id=" + id))
            && l.one("SELECT name FROM files WHERE id=" + id).startsWith("mc-test-"),
        "isolated test URI");
    // Toasts and transitions can briefly own the active accessibility root.
    // Require the focused MediaProvider window and this exact pending request.
    UiAutomation automation = getUiAutomation();
    android.accessibilityservice.AccessibilityServiceInfo info = automation.getServiceInfo();
    info.flags |=
        android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            | android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
    automation.setServiceInfo(info);
    for (boolean accept : new boolean[] {false, true}) {
      Removal op = new Removal(l, run, Collections.singletonList(id), null);
      runOnMainSync(
          () -> {
            a.r = run;
            a.picks.clear();
            a.picks.add(id);
            a.requestSystem(op, false);
          });
      boolean clicked = false;
      Set<String> windows = new LinkedHashSet<>();
      for (int retry = 0; retry < 120 && !clicked; retry++) {
        Thread.sleep(180);
        boolean[] expected = {false};
        runOnMainSync(() -> expected[0] = a.awaiting == op);
        if (!expected[0]) continue;
        if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache();
        for (var window : automation.getWindows()) {
          if (!window.isFocused()) continue;
          var root = window.getRoot();
          if (root == null) continue;
          String pkg = String.valueOf(root.getPackageName());
          windows.add(pkg);
          if (!pkg.contains("providers.media")) continue;
          for (var b :
              root.findAccessibilityNodeInfosByViewId("android:id/button" + (accept ? "1" : "2"))) {
            if (b.isEnabled() && b.isVisibleToUser() && b.isClickable()) {
              clicked =
                  b.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
              break;
            }
          }
          if (clicked) break;
        }
      }
      require(clicked, "system dialog " + accept + " focused=" + windows + " errors=" + op.errors);
      for (int retry = 0; retry < 100; retry++) {
        Thread.sleep(100);
        waitForIdleSync();
        if (a.awaiting == null && !Library.busy) break;
      }
      require(
          a.awaiting == null
              && op.completed == (accept ? 1 : 0)
              && l.count("files WHERE id=" + id + " AND removed=1") == op.completed,
          "consent " + accept + " " + op.errors);
      if (!accept) require(l.digest(Uri.parse(item)).size > 0, "cancel lost data");
    }
    report.putString(
        "consent", "other app media: system cancel preserved, confirm removed, reconciled");
  }
}
