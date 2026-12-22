package com.musicupdater.app;

import android.database.Cursor;
import android.net.Uri;
import android.os.storage.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class ScanWizard {
  final Clean a;
  final Library l;
  final Scope scope;
  final boolean editing;

  ScanWizard(Clean a, Scope scope, boolean editing) {
    this.a = a;
    l = a.l;
    this.scope = scope;
    this.editing = editing;
  }

  void add(String u) {
    scope.add(u);
    l.sql("INSERT OR IGNORE INTO known VALUES(?)", u);
    if (l.count("protected WHERE uri=" + android.database.DatabaseUtils.sqlEscapeString(u)) != 0)
      scope.entries.get(u).role = 1;
  }

  void show() throws Exception {
    a.wizard = this;
    a.screen(editing ? "מיקומי הספרייה" : "היכן לסרוק?");
    if (!editing && l.count("permanent WHERE role<>2") > 0)
      a.button(
          "כל ספריית המוזיקה שלי",
          () -> {
            scope.load(Scope.library(l).list());
            a.refresh();
          });
    a.note(
        editing
            ? "רק מיקומים שתשמרו כאן יופיעו בספרייה."
            : "אפשר לבחור כמה תיקיות וכוננים. הבחירה תקפה לסריקה הזו בלבד.");
    a.button("＋  הוספת תיקייה", () -> a.pick(1));
    a.button("בחירת כוננים או כל המוזיקה במכשיר", a::volumes);
    a.button("בחירת קבצים", () -> a.pick(2));
    if (!scope.entries.isEmpty()) {
      long n = scope.entries.values().stream().filter(p -> p.role != 2).count();
      a.h("מיקומים שנבחרו · " + n);
      for (Scope.Place p : scope.entries.values()) {
        Button b =
            a.button(
                p.label()
                    + "\n"
                    + (p.role == 1
                        ? "מוגנת"
                        : p.role == 2
                            ? "מחוץ לסריקה"
                            : p.deep ? "כולל תיקיות משנה" : "ללא תיקיות משנה"),
                () -> edit(p));
        String label = b.getText().toString();
        Library.worker.execute(
            () -> {
              String status;
              try {
                if (p.uri.startsWith("media:"))
                  status =
                      android.provider.MediaStore.getExternalVolumeNames(a)
                                  .contains(p.uri.substring(6))
                              && a.checkSelfPermission(a.permission()) == 0
                          ? "קריאה"
                          : "אין גישה";
                else {
                  Uri u = Uri.parse(p.uri);
                  androidx.documentfile.provider.DocumentFile d =
                      android.provider.DocumentsContract.isTreeUri(u)
                              && u.getPathSegments().size() == 2
                          ? androidx.documentfile.provider.DocumentFile.fromTreeUri(a, u)
                          : androidx.documentfile.provider.DocumentFile.fromSingleUri(a, u);
                  status =
                      d == null || !d.canRead()
                          ? "לא זמין"
                          : d.canWrite() ? "קריאה וכתיבה" : "קריאה בלבד";
                }
              } catch (Exception e) {
                status = "לא זמין";
              }
              String info = status;
              a.ui.post(() -> b.setText(label + " · " + info));
            });
      }
      if (n > 0) a.primary(editing ? "שמירה ורענון הספרייה" : "התחל סריקה", this::start);
      a.button(
          "ניקוי כל הבחירות",
          () -> {
            scope.entries.clear();
            a.refresh();
          });
    } else a.note("עדיין לא בחרת מיקומים");
    if (editing) {
      if (scope.entries.isEmpty())
        a.button(
            "הסרת כל המיקומים מהספרייה",
            () ->
                a.confirm(
                    "ניקוי הספרייה",
                    "הקבצים עצמם יישארו במכשיר",
                    () -> {
                      scope.saveLibrary(l);
                      l.sql("DELETE FROM collection");
                      a.home();
                    }));
      return;
    }
    if (!scope.entries.isEmpty())
      a.button(
          "שמירת הבחירה לפעם הבאה",
          () -> {
            EditText input = new EditText(a);
            input.setHint("שם לבחירה");
            new android.app.AlertDialog.Builder(a)
                .setView(input)
                .setPositiveButton(
                    "שמירה",
                    (d, i) -> {
                      String name = input.getText().toString().trim();
                      if (!name.isEmpty()) {
                        l.sql(
                            "INSERT OR REPLACE INTO sets VALUES(?,?)",
                            name,
                            scope.list().toString());
                        a.refresh();
                      }
                    })
                .setNegativeButton("ביטול", null)
                .show();
          });
    if (l.count("sets") > 0) a.button("טעינת מיקומים שמורים", this::saved);
    if (l.count("known") > 0) a.button("הוספה ממיקומים קודמים", this::recent);
    a.button(
        scope.mode == 2 ? "סריקה חכמה · אפשרויות נוספות" : "אפשרויות סריקה מותאמות",
        () -> a.go(this::options));
  }

  void edit(Scope.Place p) {
    boolean media = p.uri.startsWith("media:");
    a.choose(
        p.label(),
        media
            ? new String[] {"הסרה מהבחירה"}
            : new String[] {
              "הסרה מהבחירה",
              "תיקייה רגילה",
              "הגנה מפני מחיקה",
              "החרגה מהסריקה",
              p.deep ? "ללא תיקיות משנה" : "כולל תיקיות משנה"
            },
        i -> {
          if (i == 0) scope.entries.remove(p.uri);
          else if (i == 4) p.deep = !p.deep;
          else if (i == 1 && p.role == 1) {
            a.confirm(
                "הסרת הגנה",
                "ההגנה הקבועה של התיקייה תוסר. עותקים בסריקות קודמות ישמרו על ההגנה שלהם.",
                () -> {
                  l.sql("DELETE FROM protected WHERE uri=?", p.uri);
                  p.role = 0;
                  a.refresh();
                });
            return;
          } else {
            p.role = i - 1;
            if (i == 2) {
              l.sql("INSERT OR IGNORE INTO protected VALUES(?)", p.uri);
              a.toast("הקבצים ייבדקו אך לא יימחקו");
            }
          }
          a.refresh();
        });
  }

  void saved() {
    ArrayList<String> names = new ArrayList<>();
    try (Cursor c = l.query("SELECT name FROM sets ORDER BY name")) {
      while (c.moveToNext()) names.add(c.getString(0));
    }
    a.choose(
        "החלפת הבחירה במיקומים שמורים",
        names.toArray(new String[0]),
        i ->
            a.safely(
                () -> {
                  scope.load(
                      new JSONArray(l.one("SELECT data FROM sets WHERE name=?", names.get(i))));
                  a.refresh();
                }));
  }

  void recent() {
    List<String> paths = new ArrayList<>();
    try (Cursor c = l.query("SELECT uri FROM known ORDER BY rowid DESC")) {
      while (c.moveToNext()) paths.add(c.getString(0));
    }
    a.choose(
        "הוספת מיקום",
        paths.stream().map(p -> new Scope.Place(p, 0, true).label()).toArray(String[]::new),
        i -> {
          add(paths.get(i));
          a.refresh();
        });
  }

  void options() {
    a.screen("אפשרויות סריקה");
    a.button(
        "סריקה חכמה",
        () -> {
          scope.mode = 2;
          a.onBackPressed();
        });
    a.note("משווה את תוכן הקבצים ואת פרטי השירים. התאמות שדורשות האזנה יוצגו בנפרד.");
    a.button(
        "בדיקת תוכן בלבד",
        () -> {
          scope.mode = 4;
          a.onBackPressed();
        });
    a.note("חיפוש קבצים זהים ושמע זהה בקובצי MP3 גם כשהתגיות שונות.");
    a.button(
        "השוואה · " + a.policies[scope.policy],
        () ->
            a.choose(
                "אילו מיקומים להשוות?",
                a.policies,
                i -> {
                  scope.policy = i;
                  a.refresh();
                }));
    a.button(
        "בחירת מנגנון מתקדם · " + a.modes[scope.mode],
        () ->
            a.choose(
                "מנגנון זיהוי",
                a.modes,
                i -> {
                  scope.mode = i;
                  a.refresh();
                }));
    a.option("קריאה מחדש של כל הקבצים", scope.strict)
        .setOnCheckedChangeListener((v, on) -> scope.strict = on);
    a.primary("חזרה למיקומים", a::onBackPressed);
  }

  void start() throws Exception {
    if (Library.busy) {
      a.toast("יש להמתין לסיום הפעולה");
      return;
    }
    if (editing) {
      scope.mode = 5;
      scope.policy = 0;
    }
    String config = scope.snapshot();
    if (editing) scope.saveLibrary(l);
    a.start(config);
  }
}
