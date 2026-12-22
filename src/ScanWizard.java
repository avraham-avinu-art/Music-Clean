package com.musicupdater.app;

import android.database.Cursor;
import android.net.Uri;
import android.os.storage.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class ScanWizard {
  static final ExecutorService access = Executors.newSingleThreadExecutor();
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
        : "בחרו איפה לחפש כפילויות. הבחירה חלה רק על הסריקה הזו.");
    boolean selected = !scope.entries.isEmpty();
    if (!selected) locationChoices();
    if (!scope.entries.isEmpty()) {
      long n = scope.entries.values().stream().filter(p -> p.role != 2).count();
      a.h((editing ? "מיקומי הספרייה · " : "המיקומים שייסרקו · ") + n);
      if (wholeDevice) a.note("נבחרו כל הקבצים שמערכת Android מזהה. אם כונן חיצוני אינו מופיע, אפשר לבחור אותו בנפרד.");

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
        access.execute(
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
      if (n > 0 && editing) a.primary("שמירה ורענון הספרייה", this::start);
      if (!editing && n > 0) {
        a.actionRow(a.modes[scope.mode], "שיטת הזיהוי שנבחרה · לחצו לשינוי", () -> a.go(this::options));
        a.primary("התחלת סריקה", this::start);
      }
      a.compactActions("הוספת תיקייה", () -> a.pick(1), "מיקומים נוספים", this::additionalLocations);
      a.button(
          "ניקוי הבחירה",
          () -> {
            wholeDevice = false;
            scope.entries.clear();
            a.refresh();
          });
    } else a.note("לא נבחרו מיקומים עדיין");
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
    if (!scope.entries.values().stream().anyMatch(p -> p.role != 2)) {
      a.h("שיטת הזיהוי");
      a.actionRow(a.modes[scope.mode], scope.mode == 2 ? "בדיקה לפי תוכן הקבצים ופרטי השירים" : a.modeHelp[scope.mode], () -> a.go(this::options));
      Button disabled=a.button("התחלת סריקה", () -> {});
      disabled.setEnabled(false);disabled.setAlpha(.55f);
    }
    a.actionRow("אפשרויות נוספות", "מיקומים שמורים והגדרות מיוחדות", () -> a.go(this::more));
  }

  void additionalLocations() {
    List<String> items = new ArrayList<>(Arrays.asList("כל המוזיקה הזמינה במכשיר (החלפת הבחירה)", "כונן מסוים", "קבצים מסוימים"));
    if (!editing && l.count("permanent WHERE role<>2")>0) items.add("כל מיקומי הספרייה (החלפת הבחירה)");
    a.choose("בחירת מיקומים", items.toArray(new String[0]), i -> {
      if(i==0)a.allVolumes(this);
      else if(i==1)a.volumes();
      else if(i==2)a.pick(2);
      else a.safely(()->{wholeDevice=false;scope.load(Scope.library(l).list());a.refresh();});
    });
  }

  void locationChoices() {
    a.h(editing ? "הוספת מוזיקה לספרייה" : "מיקומים לסריקה");
    a.actionRow("כל המוזיקה הזמינה במכשיר", "כולל מוזיקה בכרטיסי זיכרון וכוננים שמופיעה במערכת", () -> a.allVolumes(this));
    if (!editing) {
      if (l.count("permanent WHERE role<>2") > 0)
        a.actionRow("כל המיקומים בספרייה שלי", "החלפת הבחירה הנוכחית", () -> {
          wholeDevice = false;
          scope.load(Scope.library(l).list());
          a.refresh();
        });
    }
    a.actionRow("בחירת תיקיות", "אפשר להוסיף כמה תיקיות, גם מכרטיס זיכרון או USB", () -> a.pick(1));
    a.compactActions("כונן מסוים", a::volumes, "קבצים מסוימים", () -> a.pick(2));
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
        "הגדרות זיהוי מתקדמות",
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

  void choice(String title, String description, boolean selected, Runnable choose) {
    android.widget.LinearLayout line = a.row();
    line.setPadding(a.dp(12),a.dp(12),a.dp(12),a.dp(12));
    android.graphics.drawable.GradientDrawable bg = a.bg(selected ? 0xff24413e : 0xff17262c);
    bg.setStroke(a.dp(1), selected ? Clean.MINT : 0xff25373d);
    line.setBackground(bg);
    TextView radio = a.text(selected ? "●" : "○", 22, selected ? Clean.MINT : Clean.SOFT, a.medium);
    line.addView(radio, a.dp(30), -2);
    LinearLayout copy = new LinearLayout(a);
    copy.setOrientation(LinearLayout.VERTICAL);
    TextView t = a.text(title, 17, Clean.INK, a.medium);
    TextView d = a.text(description, 14, Clean.SOFT, a.regular);
    for (TextView v : new TextView[] {t,d}) {
      v.setGravity(android.view.Gravity.START);
      v.setTextAlignment(android.view.View.TEXT_ALIGNMENT_VIEW_START);
      copy.addView(v, -1, -2);
    }
    a.equal(line, copy);
    line.setSelected(selected);
    line.setFocusable(true);
    line.setContentDescription(title + (selected ? ", נבחר" : "") + ". " + description);
    line.setOnClickListener(v -> choose.run());
    a.add(line);
  }

  void options() {
    a.screen("אפשרויות סריקה");
    a.h("איך לזהות כפילויות?");
    for (int m : new int[] {2,4}) {
      final int i = m;
      choice(a.modes[i], i == 2 ? "בדיקה רחבה לפי שמות, פרטי שירים ותוכן. מתאימה לרוב המשתמשים."
          : "רק קבצים זהים או MP3 עם תוכן זהה. לא מחפשת שירים דומים.", scope.mode == i,
          () -> { scope.mode = i; a.refresh(); });
    }
    a.actionRow("כלי בדיקה של האפליקציה המקורית", scope.mode == 0 || scope.mode == 1 || scope.mode == 3 ? a.modes[scope.mode] : "לבחירת מנגנון מקורי או להשוואת תוצאות", () -> a.go(this::methods));
    a.h("האם להשוות גם בין תיקיות שונות?");
    a.actionRow(a.policies[scope.policy], policyHelp(scope.policy), () -> a.choose("היכן להשוות בין קבצים",
        new String[] {
          a.policies[0] + "\n" + policyHelp(0),
          a.policies[1] + "\n" + policyHelp(1),
          a.policies[2] + "\n" + policyHelp(2),
          a.policies[3] + "\n" + policyHelp(3)
        }, i -> { scope.policy = i; a.refresh(); }));
    a.option("קריאה מחדש של כל הקבצים", scope.strict)
        .setOnCheckedChangeListener((v, on) -> scope.strict = on);
    a.note("סימון אפשרות זו יאריך את הסריקה. ללא סימון, המידע על קבצים שלא השתנו עשוי להיקרא מבדיקה קודמת.");
    a.primary("סיום וחזרה לבחירת המיקומים", a::onBackPressed);
  }

  String policyHelp(int i) {
    return new String[] {
      "שיר בתיקייה אחת יכול להימצא כפול לשיר בתיקייה אחרת, גם בכונן אחר.",
      "קבצים בתיקיות שונות לא יושוו זה לזה, גם אם בחרתם את שתיהן.",
      "אפשר להשוות תיקיות באותו אמצעי אחסון, אך לא בין כוננים שונים.",
      "השוו קבצים רגילים לעותקים מוגנים ממחיקה. יש לסמן לפחות מיקום אחד מכל סוג."
    }[i];
  }

  void methods() {
    a.screen("שיטות זיהוי");
    a.note("שיטות אלה מאפשרות לבדוק את מנגנוני Music Schmil על הקבצים שבחרתם. אין צורך לבחור כאן בסריקה רגילה.");
    for (int m : new int[] {0,1,2,3,4}) {
      final int i=m;
      choice(a.modes[i], a.modeHelp[i], scope.mode==i, () -> {scope.mode=i; a.refresh();});
    }
    a.primary("שמירת הבחירה", a::onBackPressed);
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
    if (!editing && scope.policy == 3 &&
        (!scope.entries.values().stream().anyMatch(p -> p.role == 0) ||
         !scope.entries.values().stream().anyMatch(p -> p.role == 1))) {
      a.toast("כדי להשוות לעותקים מוגנים, בחרו לפחות מיקום רגיל אחד ומיקום מוגן אחד. אפשר לשנות זאת בלחיצה על המיקום.");
      return;
    }
    String config = scope.snapshot();
    a.confirm(editing ? "רענון הספרייה" : "התחלת סריקה",
        Scope.places(config) + "\n\n" + (editing ? "המיקומים יישמרו בספרייה." : "שיטת הזיהוי: " + a.modes[scope.mode] +  "\nהשוואה: " + a.policies[scope.policy] + "\nלא יימחקו קבצים."),
        () -> {
          if (Library.busy) { a.toast("יש להמתין לסיום הפעולה"); return; }
          if (editing) scope.saveLibrary(l);
          a.start(config);
        });
  }
}

