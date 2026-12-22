package com.musicupdater.app;

import static com.musicupdater.app.Clean.*;

import android.media.MediaPlayer;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;

final class AudioDeck {
  final Clean a;
  MediaPlayer player;
  List<Long> queue = Collections.emptyList();
  boolean ready, comparison;
  int current;
  String name = "";
  LinearLayout mini;
  TextView title, toggle;

  AudioDeck(Clean a) {
    this.a = a;
  }

  void attach(LinearLayout root) {
    mini = a.row();
    mini.setBackgroundColor(0xff173341);
    toggle = a.text("▶", 20, MINT, a.medium);
    toggle.setContentDescription("השהיה או המשך");
    toggle.setOnClickListener(v -> pause());
    mini.addView(toggle, a.dp(54), a.dp(52));
    title = a.text(name, 16, INK, a.medium);
    title.setSingleLine();
    title.setOnClickListener(v -> a.go(() -> show(queue, comparison)));
    a.equal(mini, title);
    TextView stop = a.text("×", 23, INK, a.medium);
    stop.setOnClickListener(v -> close());
    stop.setContentDescription("סגירת הנגן");
    mini.addView(stop, a.dp(54), a.dp(52));
    root.addView(mini, root.getChildCount() - 1, new LinearLayout.LayoutParams(-1, -2));
    update();
  }

  void update() {
    if (mini != null) {
      mini.setVisibility(player == null ? View.GONE : View.VISIBLE);
      title.setText(name);
      toggle.setText(ready && player.isPlaying() ? "Ⅱ" : "▶");
    }
  }

  void close() {
    ready = false;
    if (player != null) player.release();
    player = null;
    update();
  }

  void pause() {
    if (ready) {
      if (player.isPlaying()) player.pause();
      else player.start();
      update();
    }
  }

  void start(List<Long> ids, int index, boolean align) {
    if (ids.isEmpty()) return;
    int seek = align && ready && queue.equals(ids) ? player.getCurrentPosition() : 0;
    close();
    queue = new ArrayList<>(ids);
    comparison = align;
    current = Math.floorMod(index, ids.size());
    long id = queue.get(current);
    name = a.l.one("SELECT name FROM files WHERE id=" + id);
    MediaPlayer p = player = new MediaPlayer();
    update();
    p.setOnErrorListener(
        (mp, x, y) -> {
          if (player == mp) {
            close();
            a.toast("לא ניתן להשמיע. בדקו את החיבור לאחסון.");
          }
          return true;
        });
    p.setOnCompletionListener(mp -> {
      if (player != mp) return;
      if (!comparison && current + 1 < queue.size()) start(queue, current + 1, false);
      else update();
    });
    p.setOnPreparedListener(
        mp -> {
          if (mp != player) return;
          ready = true;
          if (seek > 0 && seek < mp.getDuration()) mp.seekTo(seek);
          mp.start();
          update();
        });
    try {
      p.setDataSource(a, Uri.parse(a.l.one("SELECT uri FROM files WHERE removed=0 AND id=" + id)));
      p.prepareAsync();
    } catch (Exception e) {
      close();
      a.toast("הקובץ אינו זמין");
    }
  }

  void open(List<Long> ids) {
    show(ids, ids.size() > 1);
  }

  void show(List<Long> ids, boolean compare) {
    a.screen(compare ? "השוואת שמע" : "נגן מוזיקה");
    int token = a.generation;
    TextView now = a.label("", 17, MINT);
    SeekBar seek = new SeekBar(a);
    seek.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
    seek.setContentDescription("מיקום השמעה");
    a.add(seek);
    seek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar bar, int progress, boolean user) {
            if (user && ready) player.seekTo(progress);
          }

          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}
        });
    a.primary("▶  השמעה / השהיה", () -> {
      if (ready && queue.equals(ids)) pause();
      else start(ids, 0, compare);
    });
    if (ids.size() > 1) {
      a.compactActions("הקודם", () -> start(ids,
          ids.indexOf(queue.isEmpty() ? -1L : queue.get(current)) - 1, compare),
          "הבא", () -> start(ids,
          ids.indexOf(queue.isEmpty() ? -1L : queue.get(current)) + 1, compare));
    }
    a.compactActions("10− שניות", () -> {
      if (ready) player.seekTo(Math.max(0, player.getCurrentPosition() - 10000));
    }, "10+ שניות", () -> {
      if (ready) player.seekTo(Math.min(player.getDuration(), player.getCurrentPosition() + 10000));
    });
    if (compare) a.note("בחירת עותק אחר תשמור על נקודת ההשמעה במידת האפשר.");
    for (int i = 0; compare && i < ids.size(); i++) {
      int at = i;
      if (ids.size() > 1) a.actionRow(
          a.l.one("SELECT name FROM files WHERE id=" + ids.get(i)), "השמעת העותק", () -> start(ids, at, true));
    }
    a.ui.post(
        new Runnable() {
          public void run() {
            if (token != a.generation) return;
            if (ready) {
              seek.setMax(player.getDuration());
              seek.setProgress(player.getCurrentPosition());
              now.setText(
                  name
                      + "\n"
                      + "\u2066"
                      + a.time(seek.getProgress())
                      + " / "
                      + a.time(seek.getMax())
                      + "\u2069");
            } else now.setText("בחרו קובץ להשמעה");
            a.ui.postDelayed(this, 350);
          }
        });
  }
}

