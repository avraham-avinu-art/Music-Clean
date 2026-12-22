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
  boolean wholeDevice;

  ScanWizard(Clean a, Scope scope, boolean editing) {
    this.a = a;
    l = a.l;
    this.scope = scope;
    this.editing = editing;
  }

  void add(String u) {
    if (wholeDevice) {
      scope.entries.clear();
      wholeDevice = false;
    }
    scope.add(u);
    l.sql("INSERT OR IGNORE INTO known VALUES(?)", u);
    if (l.count("protected WHERE uri=" + android.database.DatabaseUtils.sqlEscapeString(u)) != 0)
      scope.entries.get(u).role = 1;
  }

  void show() throws Exception {
    a.wizard = this;
    a.screen(editing ? "מיקומי הספרייה" : "היכן לסרוק?");
    a.note(editing
        ? "המיקומים האלה יישמרו לצורך הצגת המוזיקה בספרייה בלבד."
        : "בחרו את הקבצים שייבדקו בסריקה זו. סריקה חדשה תמיד מתחילה ללא בחירות קודמות.");
    a.actionRow("כל המוזיקה במכשיר", "כולל כוננים ש-Android מזהה כספריית מדיה", () -> a.allVolumes(this));
    if (!editing) {
      if (l.count("permanent WHERE role<>2") > 0)
        a.actionRow("כל המיקומים בספרייה שלי", "החלפת הבחירה הנוכחית", () -> {
          wholeDevice = false;
          scope.load(Scope.library(l).list());
          a.refresh();
        });
    }
    a.actionRow("בחירת תיקיות", "אפשר להוסיף כמה תיקיות, גם מכרטיס זיכרון או USB", () -> a.pick(1));
    a.compactActions("בחירת כונן", a::volumes, "בחירת קבצים", () -> a.pick(2));
    if (!scope.entries.isEmpty()) {
      long n = scope.entries.values().stream().filter(p -> p.role != 2).count();
      a.h("המיקומים שייסרקו · " + n);
      if (wholeDevice) a.note("כל ספריית המדיה הזמינה במכשיר נבחרה. כונן שאינו מופיע ניתן לבחור כתיקייה.");

      for (Scope.Place p : scope.entries.values()) {
        boolean tree = p.tree();
        String role =
            p.role == 1
                ? "מוגן ממחיקה"
                : p.role == 2
                    ? "מחוץ לסריקה"
                    : tree
                        ? (p.deep ? "כולל תיקיות משנה" : "ללא תיקיות משנה")
                        : p.uri.startsWith("media:") ? "כונן" : "קובץ";
        LinearLayout line = a.row();
        TextView b = a.text(p.label() + "\n" + role + " · בודקים גישה", 15, Clean.INK, a.regular);
        b.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        b.setTextAlignment(android.view.View.TEXT_ALIGNMENT_VIEW_START);
        b.setPadding(a.dp(12), a.dp(10), a.dp(6), a.dp(10));
        b.setMinimumHeight(a.dp(52));
        b.setBackground(a.surface(Clean.PANEL));
        b.setOnClickListener(v -> edit(p));
        a.equal(line, b);
        TextView remove = a.text("×", 24, Clean.SOFT, a.medium);
        remove.setContentDescription("הסרת " + p.label() + " מהבחירה");
        remove.setBackground(a.surface(Clean.PANEL));
        remove.setOnClickListener(v -> {
          wholeDevice = false;
          scope.entries.remove(p.uri);
          a.refresh();
        });
        line.addView(remove, a.dp(48), a.dp(48));
        a.add(line);
        Library.worker.execute(
            () -> {
              String access;
              try {
                if (p.uri.startsWith("media:")) {
                  p.display = a.volumeName(p.uri.substring(6));
                  access =
                      android.provider.MediaStore.getExternalVolumeNames(a)
                                  .contains(p.uri.substring(6))
                              && a.checkSelfPermission(a.permission()) == 0
                          ? "קריאה"
                          : "אין גישה";
                } else {
                  Uri uri = Uri.parse(p.uri);
                  if (tree) {
                    var d = androidx.documentfile.provider.DocumentFile.fromTreeUri(a, uri);
                    access =
                        d == null || !d.canRead()
                            ? "לא זמין"
                            : d.canWrite() ? "קריאה וכתיבה" : "קריאה בלבד";
                  } else {
                    try (Cursor c =
                        l.resolver.query(
                            uri,
                            new String[] {android.provider.OpenableColumns.DISPLAY_NAME},
                            null,
                            null,
                            null)) {
                      if (c != null && c.moveToFirst() && !c.isNull(0) && !c.getString(0).isEmpty())
                        p.display = c.getString(0);
                    }
                    try (android.content.res.AssetFileDescriptor fd =
                        l.resolver.openAssetFileDescriptor(uri, "r")) {
                      access = fd == null ? "לא זמין" : "ניתן לקריאה";
                    }
                  }
                }
              } catch (Exception unavailable) {
                access = "לא זמין";
              }
              String caption = p.label() + "\n" + role + " · " + access;
              a.ui.post(() -> b.setText(caption));
            });
      }
      if (n > 0) a.primary(editing ? "שמירה ורענון הספרייה" : "התחל סריקה", this::start);
      a.button(
          "ניקוי כל הבחירות",
          () -> {
            wholeDevice = false;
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
    a.actionRow("אפשרויות נוספות", "מיקומים שמורים, סינון והגדרות מתקדמות", () -> a.go(this::more));
  }

  void more() {
    a.screen("אפשרויות נוספות");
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
                        a.onBackPressed();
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
            : !p.tree()
                ? new String[] {"הסרה מהבחירה", "קובץ רגיל", "הגנה מפני מחיקה", "החרגה מהסריקה"}
                : new String[] {
                  "הסרה מהבחירה",
                  "תיקייה רגילה",
                  "הגנה מפני מחיקה",
                  "החרגה מהסריקה",
                  p.deep ? "ללא תיקיות משנה" : "כולל תיקיות משנה"
                },
        i -> {
          if (i == 0) {
            wholeDevice = false;
            scope.entries.remove(p.uri);
          }
          else if (i == 4) p.deep = !p.deep;
          else if (i == 1 && p.role == 1) {
            a.confirm(
                "הסרת הגנה",
                "ההגנה הקבועה של המיקום תוסר. עותקים בסריקות קודמות ישמרו על ההגנה שלהם.",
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
                  wholeDevice = false;
                  scope.load(
                      new JSONArray(l.one("SELECT data FROM sets WHERE name=?", names.get(i))));
                  a.onBackPressed();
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
          a.onBackPressed();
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
    if (scope.entries.values().stream().noneMatch(p -> p.role != 2)) {
      a.toast("יש לבחור לפחות מיקום אחד לסריקה");
      return;
    }
    String config = scope.snapshot();
    a.confirm(editing ? "רענון הספרייה" : "התחלת סריקה",
        Scope.places(config) + "\n\n" + (editing ? "המיקומים יישמרו בספרייה." : "רק המיקומים האלה ייסרקו. לא יימחקו קבצים."),
        () -> {
          if (Library.busy) { a.toast("יש להמתין לסיום הפעולה"); return; }
          if (editing) scope.saveLibrary(l);
          a.start(config);
        });
  }
}

