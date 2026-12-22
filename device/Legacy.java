package com.musicupdater.app;

import android.app.*;
import android.os.*;

public class Legacy extends Instrumentation {
  public void onCreate(Bundle b) {
    super.onCreate(b);
    start();
  }

  public void onStart() {
    Library l = Library.get(getTargetContext());
    l.sql("INSERT INTO roots VALUES('content://org.musicclean.fixtures/tree/A',0,1)");
    l.sql("INSERT INTO decisions VALUES('prior-a','prior-b','הזיהוי נכון')");
    l.sql(
        "INSERT INTO runs"
            + " VALUES(1704067200000,'הסתיימה','{\"roots\":[],\"policy\":0,\"mode\":2}','legacy',0,0,0)");
    l.prefs.edit().putString("prefer", "primary").commit();
    Bundle b = new Bundle();
    b.putString("result", "LEGACY_READY");
    finish(Activity.RESULT_OK, b);
  }
}
