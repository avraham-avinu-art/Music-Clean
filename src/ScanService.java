package com.musicupdater.app;

import android.app.*;
import android.content.*;
import android.os.*;

/** Only started by the visible activity. A killed process never silently starts a fresh scan. */
public final class ScanService extends Service {
  private static final String CHANNEL = "scan";
  private final Handler ui = new Handler(Looper.getMainLooper());

  private Notification notice() {
    PendingIntent open =
        PendingIntent.getActivity(
            this,
            0,
            new Intent(this, Clean.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE);
    return new Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setContentTitle(Library.paused ? "הסריקה מושהית" : "Music Clean")
        .setContentText(Library.progress)
        .setContentIntent(open)
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .build();
  }

  public int onStartCommand(Intent i, int flags, int id) {
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel(CHANNEL, "סריקות מוזיקה", NotificationManager.IMPORTANCE_LOW));
    startForeground(20, notice());
    ui.removeCallbacksAndMessages(null);
    ui.post(
        new Runnable() {
          public void run() {
            if (!Library.busy) {
              stopSelf(id);
              return;
            }
            manager.notify(20, notice());
            ui.postDelayed(this, 1800);
          }
        });
    return START_NOT_STICKY;
  }

  public void onTimeout(int id, int type) {
    Library.stop = true;
    Library.paused = false;
    stopSelf(id);
  }

  public void onDestroy() {
    ui.removeCallbacksAndMessages(null);
    super.onDestroy();
  }

  public IBinder onBind(Intent i) {
    return null;
  }
}
