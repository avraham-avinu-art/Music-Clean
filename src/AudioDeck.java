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
  String name = "", song = "", artist = "";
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
      title.setText(song.isEmpty() ? name : song);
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
    try (android.database.Cursor c = a.l.query("SELECT name,title,artist FROM files WHERE id="+id)) {
      if (c.moveToFirst()) {
        name=Library.s(c,"name");
        song=Library.s(c,"title");
        if(song.isEmpty()) song=name;
        artist=Library.s(c,"artist");
      }
    }
    MediaPlayer p = player = new MediaPlayer();
    update();
    p.setOnErrorListener(
        (mp, x, y) -> {
          if (player == mp) {
            close();
            a.toast("לא ניתן לפתוח את הקובץ. בדקו שהכונן מחובר ושהקובץ עדיין קיים.");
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

  TextView control(String symbol, String description, boolean main, Runnable action) {
    TextView t = a.text(symbol, main ? 33 : 23, main ? 0xff092529 : INK, a.medium);
    t.setContentDescription(description);
    t.setBackground(a.surface(main ? MINT : 0xff1b2d33));
    t.setOnClickListener(v -> action.run());
    t.setFocusable(true);
    return t;
  }

  int index(List<Long> ids) {
    return queue.isEmpty() ? -1 : ids.indexOf(queue.get(current));
  }

  void jump(List<Long> ids, int delta, boolean compare) {
    if (queue.equals(ids) && ready)
      player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition()+delta)));
  }

  void queuePage(List<Long> ids, int from) {
    a.screen("תור השמעה");
    int end=Math.min(ids.size(),from+50);
    a.note((from+1)+"–"+end+" מתוך "+ids.size()+" שירים");
    for (int i=from; i<end; i++) {
      final int at=i;
      long id=ids.get(i);
      String t=a.l.one("SELECT coalesce(nullif(title,''),name) FROM files WHERE id="+id);
      String artist=a.l.one("SELECT artist FROM files WHERE id="+id);
      a.actionRow((index(ids)==i ? "▶  " : "")+t,artist,()-> {start(ids,at,false);a.onBackPressed();});
    }
    if(from>0) a.button("השירים הקודמים",()->a.go(()->queuePage(ids,Math.max(0,from-50))));
    if(end<ids.size()) a.button("השירים הבאים",()->a.go(()->queuePage(ids,end)));
  }

  void show(List<Long> ids, boolean compare) {
    a.screen(compare ? "השוואת שמע" : "נגן מוזיקה");
    int token = a.generation;
    if(compare) a.note("האזינו לאותו קטע בשני עותקים. מעבר לעותק אחר שומר את נקודת ההשמעה במידת האפשר.");
    else {
      FrameLayout art = new FrameLayout(a);
      art.setBackground(a.bg(0xff18273c));
      int side=Math.min(a.dp(200),Math.max(a.dp(96),a.getResources().getDisplayMetrics().widthPixels-a.dp(60)));
      FrameLayout.LayoutParams f=new FrameLayout.LayoutParams(side,side,Gravity.CENTER);
      art.addView(a.vinyl(),f);
      a.add(art);
    }
    TextView now = a.label("", 23, INK);
    now.setGravity(Gravity.CENTER);now.setTypeface(a.bold);
    TextView subtitle=a.label("", 15, SOFT);
    subtitle.setGravity(Gravity.CENTER);
    SeekBar seek = new SeekBar(a);
    seek.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    seek.setContentDescription("מיקום השמעה");
    a.add(seek);
    LinearLayout clock=a.row();clock.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    TextView elapsed=a.text("0:00",13,SOFT,a.regular), duration=a.text("—",13,SOFT,a.regular);
    elapsed.setGravity(Gravity.LEFT);duration.setGravity(Gravity.RIGHT);
    a.equal(clock,elapsed);a.equal(clock,duration);a.add(clock);
    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar bar,int progress,boolean user) {
        if(user && ready && queue.equals(ids)) player.seekTo(progress);
      }
      public void onStartTrackingTouch(SeekBar b) {}
      public void onStopTrackingTouch(SeekBar b) {}
    });
    LinearLayout controls=a.row();controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    controls.setGravity(Gravity.CENTER);
    TextView previous=control("⏮","הקודם",false,()->start(ids,index(ids)<0?0:index(ids)-1,compare));
    TextView next=control("⏭","הבא",false,()->start(ids,index(ids)<0?0:index(ids)+1,compare));
    TextView play=control("▶","השמעה",true,()->{
      if(ready && queue.equals(ids)) pause();
      else start(ids,Math.max(0,index(ids)),compare);
    });
    for(TextView t:new TextView[]{previous,play,next}) {
      boolean main=t==play;
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(main?72:52),a.dp(main?72:52));
      lp.setMargins(a.dp(9),a.dp(4),a.dp(9),a.dp(4));controls.addView(t,lp);
    }
    a.add(controls);
    a.compactActions("אחורה 10 שניות",()->jump(ids,-10000,compare),"קדימה 10 שניות",()->jump(ids,10000,compare));
    if(compare) {
      a.h("בחירת עותק להאזנה");
      for(int i=0;i<ids.size();i++){
        final int at=i; long id=ids.get(i);
        String filename=a.l.one("SELECT name FROM files WHERE id="+id);
        String folder=a.location(a.l.one("SELECT folder FROM files WHERE id="+id));
        a.actionRow("עותק "+(i+1)+" · "+filename,folder,()->start(ids,at,true));
      }
    } else if(!ids.isEmpty())
      a.actionRow("תור השמעה",ids.size()+" שירים",()->a.go(()->queuePage(ids,Math.max(0,index(ids)/50*50))));
    a.ui.post(new Runnable(){
      public void run(){
        if(token!=a.generation)return;
        boolean active=queue.equals(ids)&&ready&&player!=null;
        int at=index(ids);
        seek.setEnabled(active);
        now.setText(active ? (compare ? "עותק "+(at+1) : song) : compare ? "בחרו עותק להשמעה" : "מוכן להשמעה");
        subtitle.setText(active ? (compare ? name : artist) : "");
        if(active){
          seek.setMax(player.getDuration());seek.setProgress(player.getCurrentPosition());
          elapsed.setText(a.time(seek.getProgress()));duration.setText(a.time(seek.getMax()));
        } else {seek.setProgress(0);elapsed.setText("0:00");duration.setText("—");}
        boolean playing=active&&player.isPlaying();
        play.setText(playing?"Ⅱ":"▶");play.setContentDescription(playing?"השהיה":"השמעה");
        a.ui.postDelayed(this,350);
      }
    });
  }
}
