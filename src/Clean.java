package com.musicupdater.app;

import static com.musicupdater.app.Library.*;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;
import org.json.*;

public final class Clean extends Activity {
  Library l;
  long r;
  LinearLayout page;
  final Handler ui = new Handler(Looper.getMainLooper());
  int generation, offset, sort, mode, policy;
  boolean desc, detail;
  String term = "", filter = "", format = "", folder = "", volume = "", engine = "";
  Set<Long> picks = new LinkedHashSet<>();
  MediaPlayer player;
  int position;

  interface Action {
    void go() throws Exception;
  }

  Action current;
  final Deque<Action> stack = new ArrayDeque<>();
  static final int INK = 0xffedf4ff, SOFT = 0xffadc1da, MINT = 0xff5ce3c4, PANEL = 0xff18273c;
  final String[] modes = {"מכשיר", "קטלוג", "משולב", "השוואת מנגנונים", "תוכן בלבד"};
  final String[] policies = {"כל המיקומים יחד", "לפי תיקייה", "לפי אמצעי אחסון", "ניהול מול ייחוס"};
  final String[] roles = {"לניהול", "ייחוס מוגן", "החרגה"};
  final String[] verdicts = {
    "הזיהוי נכון",
    "הזיהוי שגוי",
    "לבדיקה",
    "גרסאות שונות",
    "זהות בינארית לפי המשתמש",
    "אותה הקלטה",
    "מטא־דאטה בלבד"
  };

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    regular = face(420);
    medium = face(580);
    bold = face(740);
    l = Library.get(this);
    r = Long.parseLong(l.one("SELECT coalesce(max(id),0) FROM runs"));
    mode = l.prefs.getInt("mode", 2);
    policy = l.prefs.getInt("policy", 0);
    getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    home();
  }

  void safely(Action a) {
    try {
      a.go();
    } catch (Exception e) {
      toast("לא ניתן להשלים · " + e.getMessage());
    }
  }

  void go(Action a) {
    if (current != null) stack.push(current);
    current = a;
    safely(a);
  }

  void refresh() {
    safely(current);
  }

  void home() {
    stack.clear();
    current = this::dashboard;
    refresh();
  }

  @Override
  public void onBackPressed() {
    if (stack.isEmpty()) finish();
    else {
      current = stack.pop();
      refresh();
    }
  }

  @Override
  protected void onDestroy() {
    generation++;
    ui.removeCallbacksAndMessages(null);
    release();
    super.onDestroy();
  }

  void release() {
    if (player != null) {
      player.release();
      player = null;
    }
  }

  int dp(int v) {
    return Math.round(getResources().getDisplayMetrics().density * v);
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  GradientDrawable bg(int color) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(16));
    return g;
  }

  void add(View v) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.setMargins(0, dp(4), 0, dp(4));
    page.addView(v, p);
  }

  TextView label(String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTypeface(regular);
    t.setTextColor(color);
    t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
    t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    t.setPadding(dp(8), dp(5), dp(8), dp(5));
    t.setLineSpacing(0, 1.12f);
    add(t);
    return t;
  }

  void note(String s) {
    label(s, 15, SOFT);
  }

  void h(String s) {
    label(s, 21, INK).setTypeface(bold);
  }

  Button button(String s, Action a) {
    Button b = new Button(this);
    android.text.SpannableString caption = new android.text.SpannableString(s);
    int sub = s.indexOf('\n') + 1;
    if (sub > 0 && sub < s.length()) {
      caption.setSpan(new android.text.style.RelativeSizeSpan(.90f), sub, s.length(), 33);
      caption.setSpan(new android.text.style.ForegroundColorSpan(SOFT), sub, s.length(), 33);
    }
    b.setText(caption);
    b.setTextSize(16);
    b.setAllCaps(false);
    b.setTextColor(INK);
    b.setGravity(Gravity.CENTER);
    b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
    b.setTypeface(medium);
    b.setStateListAnimator(null);
    b.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
    b.setBackground(surface(PANEL));
    b.setPadding(dp(16), dp(13), dp(16), dp(13));
    b.setMinHeight(dp(50));
    b.setOnFocusChangeListener((v, f) -> v.setBackground(surface(f ? 0xff31566c : PANEL)));
    b.setOnClickListener(v -> safely(a));
    add(b);
    return b;
  }

  void primary(String s, Action a) {
    Button b = button(s, a);
    b.setTextColor(0xff092529);
    b.setTypeface(bold);
    b.setBackground(surface(MINT));
    b.setOnFocusChangeListener((v, f) -> v.setBackground(surface(f ? INK : MINT)));
  }

  EditText field(String hint, String value) {
    EditText e = new EditText(this);
    e.setTypeface(regular);
    e.setTextColor(INK);
    e.setHintTextColor(SOFT);
    e.setBackground(bg(0xff101e31));
    e.setPadding(dp(16), dp(9), dp(16), dp(9));
    e.setHint(hint);
    e.setText(value);
    e.setSingleLine();
    e.setMinHeight(dp(52));
    e.setContentDescription(hint);
    add(e);
    return e;
  }

  Typeface regular, medium, bold;

  Typeface face(int w) {
    return new Typeface.Builder(getAssets(), "Heebo.ttf")
        .setFontVariationSettings("'wght' " + w)
        .build();
  }

  android.graphics.drawable.Drawable surface(int color) {
    GradientDrawable g = bg(color);
    if (color == PANEL) g.setStroke(dp(1), 0xff283447);
    return new android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x336eebdc), g, null);
  }

  LinearLayout row() {
    LinearLayout box = new LinearLayout(this);
    box.setGravity(Gravity.CENTER_VERTICAL);
    box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    return box;
  }

  void equal(LinearLayout row, View v) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
    p.setMargins(dp(2), 0, dp(2), 0);
    row.addView(v, p);
  }

  TextView text(String s, int size, int color, Typeface font) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextColor(color);
    v.setTextSize(size);
    v.setTypeface(font);
    v.setGravity(Gravity.CENTER);
    v.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
    return v;
  }

  void screen(String title) {
    release();
    generation++;
    boolean home = title.equals("Music Clean");
    LinearLayout root = row();
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0xff0c1421);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          Insets x =
              i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(x.left, x.top, x.right, x.bottom);
          return i;
        });
    int pad = Math.max(dp(18), (getResources().getDisplayMetrics().widthPixels - dp(720)) / 2);
    LinearLayout head = row();
    head.setPadding(pad, dp(6), pad, dp(3));
    root.addView(head, -1, -2);
    if (home) {
      TextView brand = text(title, 23, INK, bold);
      DrawableLogo.attach(
          brand,
          getDrawable(getResources().getIdentifier("logo", "drawable", getPackageName())),
          dp(41));
      head.addView(brand);
    } else {
      TextView back = text("→", 26, MINT, medium);
      back.setContentDescription("חזרה");
      back.setBackground(surface(PANEL));
      back.setOnClickListener(v -> onBackPressed());
      head.addView(back, dp(48), dp(48));
    }
    head.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1));
    TextView settings = text("הגדרות", 15, SOFT, medium);
    settings.setOnClickListener(v -> go(this::settings));
    head.addView(settings, dp(74), dp(48));
    ScrollView scroll = new ScrollView(this);
    page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    page.setPadding(pad, dp(6), pad, dp(32));
    scroll.addView(page);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout nav = row();
    nav.setBackgroundColor(0xff121e30);
    nav.setPadding(dp(4), dp(7), dp(4), dp(7));
    root.addView(nav, -1, -2);
    String[] tabs = {"בית", "סריקה", "קבצים", "כפילויות", "היסטוריה"};
    Action[] dest = {
      this::dashboard,
      () -> {
        if (busy) status();
        else locations();
      },
      this::files,
      this::groupsPage,
      this::history
    };
    int active =
        home
            ? 0
            : title.contains("היסטוריית")
                ? 4
                : title.contains("סריקה")
                    ? 1
                    : title.contains("קובץ") || title.contains("קבצים")
                        ? 2
                        : title.contains("קבוצ") ? 3 : -1;
    for (int i = 0; i < tabs.length; i++) {
      int index = i, col = i == active ? MINT : SOFT;
      TextView tab = text(tabs[i], 13, col, medium);
      tab.setSelected(i == active);
      tab.setPadding(0, dp(6), 0, dp(4));
      tab.setCompoundDrawables(null, new Symbol(i, col, dp(23)), null, null);
      tab.setCompoundDrawablePadding(dp(3));
      tab.setBackground(surface(i == active ? 0xff193839 : 0x00000000));
      tab.setOnClickListener(
          v -> {
            if (index == 0) {
              home();
              return;
            }
            if ((index == 2 || index == 3) && r == 0) {
              toast("תחילה בחרו תיקייה והפעילו סריקה");
              return;
            }
            offset = 0;
            stack.clear();
            current = this::dashboard;
            go(dest[index]);
          });
      equal(nav, tab);
    }
    setContentView(root);
    if (!home) {
      TextView t = label(title, 27, INK);
      t.setTypeface(bold);
      t.setAccessibilityHeading(true);
    }
  }

  static class Symbol extends android.graphics.drawable.Drawable {
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    int i;

    Symbol(int i, int color, int size) {
      this.i = i;
      setBounds(0, 0, size, size);
      p.setColor(color);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(1.85f);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
    }

    public void draw(Canvas c) {
      c.save();
      float scale = getBounds().width() / 24f;
      c.scale(scale, scale);
      Path path = new Path();
      switch (i) {
        case 0:
          path.moveTo(3, 10);
          for (int[] a :
              new int[][] {
                {12, 3}, {21, 10}, {21, 21}, {15, 21}, {15, 14}, {9, 14}, {9, 21}, {3, 21}
              }) path.lineTo(a[0], a[1]);
          path.close();
          break;
        case 1:
          for (int j = 0; j < 4; j++) {
            c.drawLines(new float[] {3, 8, 3, 3, 3, 3, 8, 3}, p);
            c.rotate(90, 12, 12);
          }
          c.drawLine(6, 12, 18, 12, p);
          break;
        case 2:
          path.moveTo(2, 5);
          path.lineTo(10, 5);
          path.lineTo(13, 8);
          path.lineTo(22, 8);
          path.lineTo(22, 20);
          path.lineTo(2, 20);
          path.close();
          c.drawLine(2, 11, 22, 11, p);
          break;
        case 3:
          c.drawRoundRect(8, 3, 21, 16, 2, 2, p);
          path.moveTo(3, 8);
          path.lineTo(3, 21);
          path.lineTo(16, 21);
          break;
        default:
          c.drawArc(3, 3, 21, 21, 195, 315, false, p);
          c.drawLines(new float[] {3, 4, 3, 10, 3, 10, 9, 10, 12, 7, 12, 12, 12, 12, 16, 14}, p);
      }
      c.drawPath(path, p);
      c.restore();
    }

    public int getOpacity() {
      return PixelFormat.TRANSLUCENT;
    }

    public void setAlpha(int a) {
      p.setAlpha(a);
    }

    public void setColorFilter(ColorFilter f) {
      p.setColorFilter(f);
    }
  }

  View vinyl() {
    return new View(this) {
      protected void onDraw(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.scale(getWidth() / 112f, getHeight() / 112f);
        p.setShader(
            new SweepGradient(
                56,
                56,
                new int[] {0xff101628, 0xff566499, 0xff0a1629, 0xff276064, 0xff101628},
                null));
        c.drawCircle(56, 56, 45, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0x3368e7d4);
        p.setStrokeWidth(.8f);
        for (int i = 22; i <= 45; i += 4) c.drawCircle(56, 56, i, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(MINT);
        c.drawCircle(56, 56, 18, p);
        p.setColor(0xff0c1421);
        c.drawCircle(56, 56, 5, p);
        p.setColor(0xffc4bdff);
        for (int[] a : new int[][] {{91, 19, 12}, {17, 84, 8}, {76, 8, 5}}) {
          c.save();
          c.translate(a[0], a[1]);
          c.scale(a[2], a[2]);
          Path path = new Path();
          path.moveTo(0, -1);
          path.quadTo(.1f, -.1f, 1, 0);
          path.quadTo(.1f, .1f, 0, 1);
          path.quadTo(-.1f, .1f, -1, 0);
          path.quadTo(-.1f, -.1f, 0, -1);
          c.drawPath(path, p);
          c.restore();
        }
      }
    };
  }

  static class DrawableLogo {
    static void attach(TextView t, android.graphics.drawable.Drawable d, int px) {
      d.setBounds(0, 0, px, px);
      t.setCompoundDrawablesRelative(d, null, null, null);
      t.setCompoundDrawablePadding(px / 4);
    }
  }

  void choose(String title, String[] values, java.util.function.IntConsumer cb) {
    ArrayAdapter<String> menu =
        new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, values) {
          @Override
          public View getView(int i, View old, ViewGroup parent) {
            TextView t = text(values[i], 17, INK, medium);
            t.setPadding(dp(12), dp(12), dp(12), dp(12));
            t.setMinHeight(dp(52));
            return t;
          }
        };
    new AlertDialog.Builder(this).setTitle(title).setAdapter(menu, (d, i) -> cb.accept(i)).show();
  }

  void confirm(String title, String msg, Action a) {
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setNegativeButton("ביטול", null)
            .setPositiveButton(
                title.equals("מחיקה לצמיתות") ? "אישור מחיקה לצמיתות" : "אישור",
                (d, i) -> safely(a))
            .show();
    for (int key : new int[] {-1, -2}) {
      Button b = dialog.getButton(key);
      b.setGravity(Gravity.CENTER);
      b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
      b.setTypeface(medium);
    }
  }

  String volumeName(String v) {
    return v.equals("external_primary") || v.equals("primary") ? "אחסון פנימי" : v;
  }

  String location(String path) {
    return path.replace("com.android.externalstorage.documents/", "")
        .replace("primary:", "אחסון פנימי / ")
        .replace("external_primary/", "אחסון פנימי / ");
  }

  String method(String en) {
    switch (en) {
      case "שמע":
        return "תוכן שמע זהה לפי חתימה";
      case "קובץ":
        return "חתימת קובץ זהה";
      case "קטלוג":
        return "זיהוי לפי הקטלוג";
      case "מכשיר":
        return "זיהוי לפי האפליקציה";
      default:
        return en;
    }
  }

  String size(long n) {
    return n <= 0 ? "לא ידוע" : Formatter.formatFileSize(this, n);
  }

  String date(long n) {
    return n <= 0
        ? "לא ידוע"
        : android.text.format.DateFormat.format("dd/MM/yyyy HH:mm", n).toString();
  }

  String time(long ms) {
    return ms <= 0 ? "—" : String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60);
  }

  String stats(String q) {
    return l.one("SELECT " + q + " FROM files WHERE r=" + r);
  }

  String run(String q) {
    return l.one("SELECT " + q + " FROM runs WHERE id=" + r);
  }

  String groups() {
    return "SELECT engine,g,count(*) n,sum(bytes) total,max(reason)"
        + " why,min(coalesce(nullif(title,''),name)) song,min(artist) artist FROM groupset"
        + " JOIN files ON f=id WHERE groupset.r="
        + r
        + " GROUP BY engine,g HAVING count(*)>1";
  }

  void tile(LinearLayout row, String value, String name, int color, Action a) {
    LinearLayout item = row();
    item.setOrientation(LinearLayout.VERTICAL);
    item.setPadding(dp(4), dp(11), dp(4), dp(11));
    item.setBackground(surface(PANEL));
    item.addView(text(value, 25, color, bold), -1, -2);
    item.addView(text(name, 15, SOFT, medium), -1, -2);
    item.setOnClickListener(
        v -> {
          offset = 0;
          go(a);
        });
    equal(row, item);
  }

  void dashboard() {
    screen("Music Clean");
    LinearLayout hero = row();
    hero.setPadding(dp(12), dp(12), dp(8), dp(12));
    GradientDrawable g =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[] {0xff154346, 0xff1f2849});
    g.setCornerRadius(dp(24));
    hero.setBackground(g);
    LinearLayout copy = row();
    copy.setOrientation(LinearLayout.VERTICAL);
    TextView title = text(r == 0 ? "עושים סדר במוזיקה" : "הסריקה האחרונה", 21, INK, bold);
    TextView desc =
        text(
            r == 0 ? "ניהול קבצים מוזיקה וזיהוי כפילויות חכם" : date(r) + "\n" + run("state"),
            15,
            0xffc1e7e1,
            regular);
    for (TextView v : new TextView[] {title, desc}) {
      v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
      v.setGravity(Gravity.START);
      copy.addView(v, -1, -2);
    }
    equal(hero, copy);
    hero.addView(vinyl(), dp(106), dp(106));
    add(hero);
    if (busy) primary("מעקב אחר הסריקה", () -> go(this::status));
    else primary("סריקה חדשה", () -> go(this::locations));
    if (r == 0) {
      h("איך מתחילים?");
      note(
          "1   בוחרים תיקיות או קובצי מוזיקה.\n\n"
              + "2   בודקים אילו שירים מופיעים יותר מפעם אחת ומשווים ביניהם בהאזנה.\n\n"
              + "3   בוחרים מה לשמור. מחיקה דורשת אישור נפרד.");
      label("הקבצים נשארים במכשיר שלך", 15, MINT);
      return;
    }
    LinearLayout first = row(), second = row();
    tile(first, stats("count(*)"), "קבצים בסריקה", INK, this::files);
    tile(first, "" + l.count("(" + groups() + ")"), "קבוצות לבדיקה", MINT, this::groupsPage);
    add(first);
    tile(
        second,
        size(Long.parseLong(stats("coalesce(sum(bytes),0)"))),
        "נפח כולל",
        0xffc7bbff,
        this::reports);
    tile(second, stats("count(distinct folder)"), "תיקיות", INK, this::locations);
    add(second);
    note(
        "אמצעי אחסון בסריקה · "
            + stats("count(distinct volume)")
            + "\nאותו שיר יכול להופיע בכמה קבוצות. אומדן הפינוי יופיע אחרי בחירת הקבצים.");
    if (!busy) button("סריקה חוזרת באותם מיקומים", () -> start(run("config")));
    h("ניתוח התוצאות");
    button("דוח סריקה וייצוא נתונים", () -> go(this::reports));
    button(
        "השוואה בין שיטות הזיהוי",
        () -> {
          offset = 0;
          go(this::compareEngines);
        });
    button("בדיקת כללים חדשים", () -> go(this::experiments));
  }

  void technical(String name, String detail) {
    button(
        name,
        () ->
            go(
                () -> {
                  screen(name);
                  label(detail, 15, SOFT).setTextIsSelectable(true);
                }));
  }

  void settings() {
    screen("הגדרות");
    note("Music Clean 0.2.0 · גרסת אימות");
    technical("גרסת מנגנון הזיהוי והמילון", VERSION);
    h("המלצות לשמירה");
    note("אם יש כמה עותקים, מאיזה כונן כדאי לשמור את הקובץ? אפשר להשאיר את השדה ריק.");
    EditText vol = field("אמצעי אחסון מועדף להמלצות", l.prefs.getString("prefer", ""));
    button(
        "שמירת העדפה",
        () -> {
          l.prefs.edit().putString("prefer", vol.getText().toString()).apply();
          toast("נשמר");
        });
    h("קבצים מוחרגים · לחיצה להחזרה");
    try (Cursor c = l.query("SELECT k FROM ignored")) {
      while (c.moveToNext()) {
        String k = c.getString(0);
        button(
            k,
            () -> {
              l.sql("DELETE FROM ignored WHERE k=?", k);
              refresh();
            });
      }
    }
  }

  String permission() {
    return Build.VERSION.SDK_INT >= 33
        ? "android.permission.READ_MEDIA_AUDIO"
        : "android.permission.READ_EXTERNAL_STORAGE";
  }

  void volumes() {
    if (checkSelfPermission(permission()) != 0) {
      requestPermissions(new String[] {permission()}, 8);
      return;
    }
    List<String> v = new ArrayList<>(MediaStore.getExternalVolumeNames(this));
    v.add(0, "כל אמצעי האחסון הזמינים");
    choose(
        "אחסון משותף · לקריאה",
        v.stream().map(this::volumeName).toArray(String[]::new),
        i -> {
          for (int j = 1; j < v.size(); j++)
            if (i == 0 || i == j)
              l.sql("INSERT OR IGNORE INTO roots VALUES(?,0,1)", "media:" + v.get(j));
          refresh();
        });
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] g) {
    if (code == 8 && checkSelfPermission(permission()) == 0) volumes();
    else toast("אין הרשאת קריאה");
  }

  void locations() throws Exception {
    screen("מיקומי סריקה");
    note("בחרו מה לסרוק. אפשר להוסיף כמה תיקיות, גם מכרטיס זיכרון או מכונן USB.");
    primary("הוספת תיקייה", () -> pick(1));
    button("בחירת קובצי מוזיקה", () -> pick(2));
    button("סריקת כונן או כל ספריית המוזיקה", this::volumes);
    if (l.count("roots") > 0) {
      h("המיקומים שבחרת");
      note("לחיצה על מיקום מאפשרת להסיר אותו מהסריקה או להגן על התיקייה מפני מחיקה.");
    }
    try (Cursor c = l.query("SELECT * FROM roots")) {
      while (c.moveToNext()) {
        String uri = c.getString(0);
        int role = c.getInt(1), deep = c.getInt(2);
        boolean media = uri.startsWith("media:");
        Uri u = Uri.parse(uri);
        String state;
        if (media)
          state =
              checkSelfPermission(permission()) == 0
                      && MediaStore.getExternalVolumeNames(this).contains(uri.substring(6))
                  ? "קריאה"
                  : "אין גישה";
        else {
          DocumentFile f =
              DocumentsContract.isTreeUri(u) && u.getPathSegments().size() == 2
                  ? DocumentFile.fromTreeUri(this, u)
                  : DocumentFile.fromSingleUri(this, u);
          state =
              f == null || !f.canRead()
                  ? "מנותק או חסרה הרשאה"
                  : f.canWrite() ? "קריאה וכתיבה" : "קריאה בלבד";
        }
        button(
            roles[role]
                + "  ·  "
                + state
                + (deep == 1 ? "  ·  כולל תיקיות משנה" : "")
                + "\n"
                + (media
                    ? volumeName(uri.substring(6))
                    : location(String.valueOf(u.getLastPathSegment()))),
            () ->
                choose(
                    "עריכת מיקום",
                    media
                        ? new String[] {"הסרה"}
                        : new String[] {
                          "הסרה", "ניהול", "ייחוס מוגן", "החרגה", "שינוי הכללת תיקיות משנה"
                        },
                    i -> {
                      if (i == 0) l.sql("DELETE FROM roots WHERE uri=?", uri);
                      else if (i == 4) l.sql("UPDATE roots SET deep=1-deep WHERE uri=?", uri);
                      else l.sql("UPDATE roots SET role=? WHERE uri=?", i - 1, uri);
                      refresh();
                    }));
      }
    }
    button(
        "שיטת זיהוי · " + modes[mode],
        () ->
            choose(
                "מנגנון",
                modes,
                i -> {
                  mode = i;
                  refresh();
                }));
    button(
        "אילו קבצים להשוות · " + policies[policy],
        () ->
            choose(
                "היקף",
                policies,
                i -> {
                  policy = i;
                  refresh();
                }));
    note(
        new String[] {
              "חיפוש ההתאמה הראשונה לכל שיר לפי סדר הסריקה, כמו באפליקציית המקור.",
              "קיבוץ שירים לפי כללי הקטלוג. תאריכי פרסום והחלטות של עורכי הקטלוג אינם זמינים בקבצים"
                  + " מקומיים.",
              "שתי שיטות הזיהוי פועלות יחד. לכל קבוצה מוצג מקור הזיהוי.",
              "לאחר הסריקה יוצגו גם המקרים שבהם רק שיטה אחת זיהתה כפילות.",
              "בדיקה מהירה לפי תוכן הקובץ והשמע. שמות דומים לבדם לא ייצרו התאמה."
            }
            [mode]);
    CheckBox strict = option("קריאה מחדש של כל הקבצים", l.prefs.getBoolean("strict", false));
    note(
        "כדי לחסוך זמן, בסריקת ספריית המוזיקה נשתמש בנתונים קודמים אם Android לא דיווח על שינוי."
            + " לפני מחיקה נבדוק שוב את הקובץ עצמו.");
    primary(
        "התחלת סריקה",
        () -> {
          if (l.count("roots WHERE role<>2") == 0) throw new IOException("בחרו מיקום");
          if (l.count("roots WHERE uri LIKE 'media:%'") > 0
              && l.count(
                      "roots WHERE uri NOT LIKE 'media:%' AND uri NOT LIKE"
                          + " 'content://com.android.externalstorage.documents/%'")
                  > 0) throw new IOException("יש להפריד בין מדיה לספק מסמכים ללא נתיב מקומי מזוהה");
          if (policy == 3
              && (l.count("roots WHERE role=1") == 0 || l.count("roots WHERE role=0") == 0))
            throw new IOException("נדרשות תיקיית ייחוס ותיקייה לניהול");
          l.prefs
              .edit()
              .putBoolean("strict", strict.isChecked())
              .putInt("mode", mode)
              .putInt("policy", policy)
              .apply();
          start(
              new JSONObject()
                  .put("roots", l.roots())
                  .put("strict", strict.isChecked())
                  .put("mode", mode)
                  .put("policy", policy)
                  .toString());
        });
    h("שמירת המיקומים לפעם הבאה");
    EditText e = field("שם קבוצת מיקומים", "");
    button(
        "שמירת קבוצה",
        () -> {
          String name = e.getText().toString().trim();
          if (name.isEmpty()) return;
          l.sql("INSERT OR REPLACE INTO sets VALUES(?,?)", name, l.roots().toString());
          refresh();
        });
    try (Cursor c = l.query("SELECT * FROM sets")) {
      while (c.moveToNext()) {
        String data = c.getString(1);
        button(
            "טעינה · " + c.getString(0),
            () -> {
              l.restore(new JSONArray(data));
              refresh();
            });
      }
    }
  }

  void pick(int code) {
    Intent i =
        new Intent(code == 2 ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT_TREE);
    if (code == 2)
      i.setType("audio/*")
          .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
          .addCategory(Intent.CATEGORY_OPENABLE);
    startActivityForResult(i.addFlags(67), code);
  }

  @Override
  public void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (result != RESULT_OK || data == null) return;
    safely(
        () -> {
          if (code == 7 || code == 8) {
            export(data.getData(), code == 7);
            return;
          }
          if (code == 9) {
            manage(data.getData());
            return;
          }
          ClipData clip = data.getClipData();
          for (int i = 0; i < (clip == null ? 1 : clip.getItemCount()); i++) {
            Uri u = clip == null ? data.getData() : clip.getItemAt(i).getUri();
            try {
              getContentResolver().takePersistableUriPermission(u, data.getFlags() & 3);
            } catch (SecurityException e) {
              toast("הרשאה זמנית בלבד");
            }
            l.sql("INSERT OR IGNORE INTO roots VALUES(?,0,1)", u.toString());
          }
          refresh();
        });
  }

  void start(String config) {
    if (busy) {
      toast("סריקה פעילה");
      return;
    }
    picks.clear();
    r = l.nextScanId();
    l.start(r, config);
    go(this::status);
  }

  void status() {
    screen("התקדמות הסריקה");
    int token = generation;
    TextView t = label(progress, 19, MINT);
    ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    bar.setIndeterminate(true);
    add(bar);
    Button pause = button(paused ? "המשך סריקה" : "השהיית הסריקה", () -> paused = !paused);
    note("אפשר לחזור למסך הבית בזמן הבדיקה. אין צורך להשאיר את המסך דולק.");
    button(
        "ביטול",
        () -> {
          stop = true;
          paused = false;
        });
    ui.post(
        new Runnable() {
          public void run() {
            if (token != generation) return;
            if (!busy) {
              home();
              return;
            }
            pause.setText(paused ? "המשך סריקה" : "השהיית הסריקה");
            bar.setVisibility(paused ? View.INVISIBLE : View.VISIBLE);
            String stage = progress;
            java.util.regex.Matcher fraction =
                java.util.regex.Pattern.compile("(\\d+) / (\\d+)$").matcher(stage);
            if (fraction.find()) {
              bar.setIndeterminate(false);
              bar.setMax(Integer.parseInt(fraction.group(2)));
              bar.setProgress(Integer.parseInt(fraction.group(1)));
              stage =
                  stage.substring(0, fraction.start())
                      + fraction.group(1)
                      + " מתוך "
                      + fraction.group(2);
            } else bar.setIndeterminate(true);
            t.setText((paused ? "מושהה · " : "") + stage);
            ui.postDelayed(this, 450);
          }
        });
  }

  void history() {
    screen("היסטוריית סריקות");
    try (Cursor c = l.query("SELECT id,state,config FROM runs ORDER BY id DESC")) {
      while (c.moveToNext()) {
        long id = c.getLong(0);
        String config = c.getString(2);
        button(
            date(id) + " · " + c.getString(1) + " · " + l.count("files WHERE r=" + id) + " קבצים",
            () ->
                choose(
                    "סריקה שמורה",
                    new String[] {"פתיחה", "סריקה חוזרת באותה תצורה", "השוואה לנוכחית"},
                    i -> {
                      if (i == 0) {
                        r = id;
                        picks.clear();
                        home();
                      }
                      if (i == 1) start(config);
                      if (i == 2)
                        go(
                            () -> {
                              screen("שינויים מול " + date(id));
                              note(
                                  "חדשים או השתנו · "
                                      + l.count(
                                          "files a WHERE a.r="
                                              + r
                                              + " AND NOT EXISTS(SELECT 1 FROM files b WHERE b.r="
                                              + id
                                              + " AND a.k=b.k AND a.full=b.full)"));
                              note(
                                  "חסרים או השתנו · "
                                      + l.count(
                                          "files a WHERE a.r="
                                              + id
                                              + " AND NOT EXISTS(SELECT 1 FROM files b WHERE b.r="
                                              + r
                                              + " AND a.k=b.k AND a.full=b.full)"));
                            });
                    }));
      }
    }
  }

  static final String[] orders = {
    "name",
    "title",
    "artist",
    "album",
    "modified",
    "duration",
    "bytes",
    "bitrate",
    "format",
    "folder",
    "volume",
    "matches",
    "issue",
    "created"
  };
  static final String[] labels = {
    "שם קובץ",
    "כותרת",
    "אמן",
    "אלבום",
    "שינוי",
    "משך",
    "נפח",
    "קצב סיביות",
    "פורמט",
    "תיקייה",
    "אחסון",
    "מנגנון",
    "תקלות",
    "יצירה"
  };

  String listQuery() {
    return "SELECT *,coalesce((SELECT group_concat(engine) FROM groupset WHERE f=files.id),'')"
        + " matches FROM files WHERE r="
        + r;
  }

  String caption(Cursor c) {
    String t = s(c, "title"), a = s(c, "artist");
    if (t.isEmpty()) t = s(c, "name");
    return t
        + (a.isEmpty() || t.toLowerCase(Locale.ROOT).contains(a.toLowerCase(Locale.ROOT))
            ? ""
            : " · " + a);
  }

  String describe(Cursor c) {
    return s(c, "name")
        + "\n"
        + s(c, "artist")
        + "  /  "
        + s(c, "album")
        + "\n"
        + s(c, "format")
        + "   "
        + time(num(c, "duration"))
        + "   "
        + size(num(c, "bytes"))
        + "   "
        + (num(c, "bitrate") > 0 ? num(c, "bitrate") / 1000 + " kbps" : "—")
        + "\n"
        + location(s(c, "folder"))
        + "\nשינוי "
        + date(num(c, "modified"))
        + " · יצירה "
        + date(num(c, "created"))
        + "\n"
        + s(c, "issue");
  }

  void row(Cursor c, boolean expanded) {
    long id = num(c, "id");
    String marks =
        (num(c, "role") == 1 ? "🔒 " : "")
            + (num(c, "removed") == 1 ? "הוסר · " : "")
            + (picks.contains(id) ? "✓ " : "");
    button(
        marks
            + caption(c)
            + "\n"
            + (expanded ? describe(c) : time(num(c, "duration")) + "  ·  " + size(num(c, "bytes")))
            + "  "
            + s(c, "matches"),
        () -> go(() -> file(id)));
  }

  void pages(int n) {
    if (offset >= 35)
      button(
          "הקודם",
          () -> {
            offset -= 35;
            refresh();
          });
    if (n > 35)
      button(
          "הבא",
          () -> {
            offset += 35;
            refresh();
          });
  }

  void files() {
    screen("ספריית הקבצים");
    EditText e = field("חיפוש בשם, אמן, אלבום או מיקום", term);
    button(
        "חיפוש בכל הספרייה",
        () -> {
          term = e.getText().toString();
          offset = 0;
          refresh();
        });
    button("סינון ומיון · " + labels[sort] + (desc ? " ↓" : " ↑"), () -> go(this::filters));
    selection();
    String q =
        "SELECT * FROM ("
            + listQuery()
            + ") WHERE (search LIKE ? OR search LIKE ? OR name LIKE ?) AND format LIKE ? AND folder"
            + " LIKE ? AND volume LIKE ? AND matches LIKE ? "
            + filter;
    String normalized = MusicIdentity.normalize(term);
    String[] args = {
      "%" + term + "%",
      "%" + (normalized.isEmpty() ? term : normalized) + "%",
      "%" + term + "%",
      "%" + format + "%",
      "%" + folder + "%",
      "%" + volume + "%",
      "%" + engine + "%"
    };
    note(l.one("SELECT count(*) FROM (" + q + ")", args) + " תוצאות");
    try (Cursor c =
        l.query(
            q
                + " ORDER BY "
                + orders[sort]
                + (desc ? " DESC" : "")
                + ",id LIMIT 36 OFFSET "
                + offset,
            args)) {
      String last = null;
      while (c.moveToNext() && c.getPosition() < 35) {
        if (Arrays.asList(2, 3, 9, 10, 11).contains(sort) && !s(c, orders[sort]).equals(last)) {
          last = s(c, orders[sort]);
          h(last.isEmpty() ? "ללא נתונים" : last);
        }
        row(c, detail);
      }
      pages(c.getCount());
    }
  }

  void filters() {
    screen("חיפוש וסינון");
    button(
        "מיון וקיבוץ · " + labels[sort],
        () ->
            choose(
                "מיון",
                labels,
                i -> {
                  sort = i;
                  offset = 0;
                  onBackPressed();
                }));
    button(
        desc ? "סדר יורד" : "סדר עולה",
        () -> {
          desc = !desc;
          offset = 0;
          onBackPressed();
        });
    button(
        detail ? "תצוגה מפורטת" : "תצוגה רגילה",
        () -> {
          detail = !detail;
          onBackPressed();
        });
    EditText f = field("פורמט", format),
        d = field("מיקום", folder),
        v = field("אחסון", volume),
        m = field("סוג התאמה", engine);
    String[] fields = {"bytes", "duration", "bitrate", "modified"},
        names = {"נפח בבתים", "משך בשניות", "קצב בקילוביט לשנייה", "שינוי בתאריך YYYY-MM-DD"};
    EditText[] inputs = new EditText[8];
    for (int i = 0; i < 8; i++) inputs[i] = field(names[i / 2] + (i % 2 == 0 ? " מ־" : " עד"), "");
    primary(
        "החלה",
        () -> {
          String where = "";
          for (int i = 0; i < 8; i++) {
            String value = inputs[i].getText().toString().trim();
            if (value.isEmpty()) continue;
            long x =
                i >= 6
                    ? java.time.LocalDate.parse(value)
                            .atStartOfDay(java.time.ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                        + (i == 7 ? 86399999 : 0)
                    : Long.parseLong(value) * (i < 2 ? 1 : 1000);
            where += " AND " + fields[i / 2] + (i % 2 == 0 ? ">=" : "<=") + x;
          }
          filter = where;
          format = f.getText().toString();
          folder = d.getText().toString();
          volume = v.getText().toString();
          engine = m.getText().toString();
          offset = 0;
          onBackPressed();
        });
    button(
        "איפוס",
        () -> {
          filter = format = folder = volume = engine = term = "";
          offset = 0;
          onBackPressed();
        });
  }

  void selection() {
    if (picks.isEmpty()) return;
    button("ניהול בחירה · " + picks.size(), () -> go(this::management));
    if (picks.size() >= 2) button("השוואה ידנית", () -> go(() -> compare(new ArrayList<>(picks))));
  }

  void file(long id) {
    screen("פרטי קובץ");
    try (Cursor c = l.query(listQuery() + " AND id=" + id)) {
      if (!c.moveToFirst()) return;
      Uri u = Uri.parse(s(c, "uri"));
      h(caption(c));
      TextView available = label("בדיקת זמינות…", 15, SOFT);
      worker.execute(
          () -> {
            boolean ok = false;
            try (ParcelFileDescriptor fd = l.resolver.openFileDescriptor(u, "r")) {
              ok = fd != null;
            } catch (Exception ignored) {
            }
            String state = ok ? "זמין לקריאה" : "אינו זמין או שההרשאה פגה";
            ui.post(() -> available.setText(state));
          });
      note(describe(c) + "\n" + s(c, "matches"));
      if (num(c, "role") == 1) label("תיקיית ייחוס מוגנת", 17, MINT);
      technical(
          "כתובת הקובץ וחתימות התוכן",
          u + "\nSHA-256\n" + s(c, "full") + "\nחתימת שמע\n" + s(c, "audio"));
      String k = s(c, "k");
      if (num(c, "removed") == 1) {
        note("הוסר");
        return;
      }
      primary("▶   נגן", () -> go(() -> play(Collections.singletonList(id))));
      button(
          picks.contains(id) ? "ביטול בחירה" : "בחירה להשוואה או לניהול",
          () -> {
            if (!picks.add(id)) picks.remove(id);
            refresh();
          });
      selection();
      button(
          "פתיחה בנגן חיצוני",
          () ->
              startActivity(
                  new Intent(Intent.ACTION_VIEW).setDataAndType(u, "audio/*").addFlags(1)));
      button(
          "פתיחת מיקום בבורר המערכת",
          () ->
              startActivity(
                  new Intent(Intent.ACTION_OPEN_DOCUMENT)
                      .setType("audio/*")
                      .putExtra(DocumentsContract.EXTRA_INITIAL_URI, u)));
      button(
          "החרגה מסריקות עתידיות",
          () -> {
            l.sql("INSERT OR IGNORE INTO ignored VALUES(?)", k);
            toast("הוחרג");
          });
    }
  }

  void groupsPage() {
    screen("קבוצות לבדיקה");
    note(
        "כל שורה מציגה קבוצה שמצאה אחת משיטות הזיהוי. פתחו קבוצה כדי להאזין לשירים ולבחור איזה"
            + " עותק לשמור.");
    selection();
    try (Cursor c = l.query(groups() + " ORDER BY n DESC,song LIMIT 36 OFFSET " + offset)) {
      while (c.moveToNext() && c.getPosition() < 35) {
        String en = s(c, "engine"), g = s(c, "g");
        button(
            s(c, "song")
                + " · "
                + s(c, "artist")
                + "\n"
                + method(en)
                + "   ·   "
                + s(c, "n")
                + " קבצים   ·   "
                + size(num(c, "total")),
            () -> go(() -> groupPage(en, g)));
      }
      if (c.getCount() == 0) note("אין קבוצות בעמוד זה");
      pages(c.getCount());
    }
  }

  void groupPage(String en, String g) {
    screen("קבוצה · " + method(en));
    List<Long> ids = new ArrayList<>();
    long best = 0;
    double score = -1;
    String pref = l.prefs.getString("prefer", "");
    try (Cursor c =
        l.query(
            listQuery()
                + " AND id IN(SELECT f FROM groupset WHERE r="
                + r
                + " AND engine=? AND g=?)",
            en,
            g)) {
      while (c.moveToNext()) {
        long id = num(c, "id");
        ids.add(id);
        double rank =
            (s(c, "issue").isEmpty() ? 20 : 0)
                + (num(c, "duration") > 0 ? 5 : 0)
                + (s(c, "format").equals("flac") ? 3 : 0)
                + Math.min(4, num(c, "bitrate") / 96000.0)
                + (s(c, "artist").isEmpty() ? 0 : 1)
                + (s(c, "album").isEmpty() ? 0 : 1)
                + (s(c, "volume").equals(pref) ? 4 : 0);
        if (rank > score) {
          score = rank;
          best = id;
        }
      }
    }
    long keep = best;
    String why = l.one("SELECT reason FROM groupset WHERE r=" + r + " AND engine=? AND g=?", en, g);
    if (en.equals("קטלוג"))
      note(
          "הקטלוג שייך את השירים לאותה הקלטה. כדי לבדוק את ההתאמה, השוו את השמות, משך הנגינה"
              + " והצליל.");
    else if (en.equals("מכשיר"))
      note(
          why.startsWith("תוכן")
              ? "האפליקציה מצאה התאמה לפי חתימות התוכן."
              : why.startsWith("אקוסטי")
                  ? "האפליקציה זיהתה דמיון בצליל."
                  : "האפליקציה מצאה התאמה לפי פרטי השירים.");
    else note(why.contains("כל הבתים") ? "הקבצים הושוו במלואם וכל הבתים זהים." : why);
    technical("פרטי הזיהוי המקוריים", why);
    note(
        "המלצה לשמירה · "
            + l.one("SELECT name FROM files WHERE id=" + keep)
            + "\nלפי תקלות, משך זמין, פורמט, קצב סיביות, תגיות והעדפת אחסון. אין בכך הוכחת זהות.");
    primary("השוואה ואימות", () -> go(() -> compare(ids)));
    button("השמעה והשוואה", () -> go(() -> play(ids)));
    selection();
    for (long id : ids) {
      try (Cursor c = l.query(listQuery() + " AND id=" + id)) {
        if (!c.moveToFirst()) continue;
        row(c, true);
        button(
            "שמירת עותק זה ובחירת השאר",
            () -> {
              picks.clear();
              for (long x : ids)
                if (x != id && l.count("files WHERE id=" + x + " AND role=0 AND removed=0") == 1)
                  picks.add(x);
              go(this::management);
            });
      }
    }
  }

  void play(List<Long> ids) {
    screen("השוואת שמע");
    position = 0;
    TextView now = label("בחרו קובץ", 18, MINT);
    SeekBar bar = new SeekBar(this);
    bar.setContentDescription("מיקום השמעה");
    add(bar);
    TextView clock = label("—", 16, SOFT);
    int token = generation;
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}

          public void onProgressChanged(SeekBar b, int p, boolean user) {
            if (user && player != null && b.isEnabled()) player.seekTo(p);
          }
        });
    bar.setEnabled(false);
    button(
        "השהיה / המשך",
        () -> {
          if (player == null || !bar.isEnabled()) return;
          if (player.isPlaying()) player.pause();
          else player.start();
        });
    for (int sec : new int[] {-10, 10})
      button(
          sec < 0 ? "10 שניות אחורה" : "10 שניות קדימה",
          () -> {
            if (player != null && bar.isEnabled())
              player.seekTo(Math.max(0, player.getCurrentPosition() + sec * 1000));
          });
    for (long id : ids) {
      String name = l.one("SELECT name FROM files WHERE id=" + id);
      button(
          "▶  " + name,
          () -> {
            if (player != null && bar.isEnabled()) position = player.getCurrentPosition();
            release();
            bar.setEnabled(false);
            player = new MediaPlayer();
            player.setOnPreparedListener(
                p -> {
                  if (p != player) return;
                  now.setText(name);
                  bar.setMax(p.getDuration());
                  bar.setEnabled(true);
                  p.seekTo(Math.min(position, Math.max(0, p.getDuration() - 1)));
                  p.start();
                });
            player.setOnErrorListener(
                (p, a, b) -> {
                  bar.setEnabled(false);
                  now.setText("אין אפשרות להשמיע");
                  return true;
                });
            player.setDataSource(this, Uri.parse(l.one("SELECT uri FROM files WHERE id=" + id)));
            player.prepareAsync();
          });
    }
    ui.post(
        new Runnable() {
          public void run() {
            if (generation != token) return;
            if (player != null && bar.isEnabled()) {
              bar.setProgress(player.getCurrentPosition());
              clock.setText(time(bar.getProgress()) + " / " + time(bar.getMax()));
            }
            ui.postDelayed(this, 350);
          }
        });
  }

  String identity(long id) {
    return l.one("SELECT k||'#'||full FROM files WHERE id=" + id);
  }

  String decision(long a, long b) {
    String x = identity(a), y = identity(b);
    return l.one("SELECT value FROM decisions WHERE a=min(?,?) AND b=max(?,?)", x, y, x, y);
  }

  void review(List<Long> ids, int choice) {
    if (choice != 1 && choice != 3) {
      for (int i = 0; i < ids.size(); i++)
        for (int j = 0; j < i; j++) {
          String v = decision(ids.get(i), ids.get(j));
          if (v.equals(verdicts[1]) || v.equals(verdicts[3])) {
            toast("קיימת הפרדה שמורה. יש להסיר אותה במפורש בהשוואה זוגית.");
            return;
          }
        }
    }
    l.db.beginTransaction();
    try {
      for (int i = 0; i < ids.size(); i++)
        for (int j = 0; j < i; j++) {
          String a = identity(ids.get(i)), b = identity(ids.get(j));
          if (a.isEmpty() || b.isEmpty()) continue;
          l.sql(
              "INSERT OR REPLACE INTO decisions VALUES(min(?,?),max(?,?),?)",
              a,
              b,
              a,
              b,
              verdicts[choice]);
        }
      l.db.setTransactionSuccessful();
    } finally {
      l.db.endTransaction();
    }
    refresh();
  }

  void compare(List<Long> ids) {
    screen("החלטות והשוואה");
    button("השוואת שמע", () -> go(() -> play(ids)));
    button(
        "הוספת החלטה ידנית לכל הזוגות", () -> choose("אימות ידני", verdicts, i -> review(ids, i)));
    if (ids.size() == 2)
      button(
          "הסרת החלטה ידנית",
          () ->
              confirm(
                  "הסרת ההחלטה",
                  "גם הפרדה קודמת תוסר",
                  () -> {
                    String a = identity(ids.get(0)), b = identity(ids.get(1));
                    l.sql("DELETE FROM decisions WHERE a=min(?,?) AND b=max(?,?)", a, b, a, b);
                    refresh();
                  }));
    note(
        "כאן משווים כל שני קבצים ישירות. בסריקה רגילה, סדר הקבצים והקבוצות שכבר נוצרו יכולים להשפיע"
            + " על התוצאה.");
    for (int i = 0; i < ids.size(); i++)
      for (int j = 0; j < i; j++) {
        long a = ids.get(i), b = ids.get(j);
        try (Cursor x = l.query("SELECT * FROM files WHERE id=" + a);
            Cursor y = l.query("SELECT * FROM files WHERE id=" + b)) {
          if (!x.moveToFirst() || !y.moveToFirst()) continue;
          Song u = song(x), v = song(y);
          var p = CatalogAnalysis.profile(u);
          var q = CatalogAnalysis.profile(v);
          h(u.fileName + "  /  " + v.fileName);
          note("קבוצות משותפות · " + common(a, b) + "\nאימות · " + decision(a, b));
          technical(
              "השמות לפני ואחרי עיבוד",
              u.title
                  + " · "
                  + u.artist
                  + " ← "
                  + p
                  + " "
                  + p.versions
                  + "\n"
                  + v.title
                  + " · "
                  + v.artist
                  + " ← "
                  + q
                  + " "
                  + q.versions);
          note(
              "משך "
                  + time(u.durationMs)
                  + " / "
                  + time(v.durationMs)
                  + "   נפח "
                  + size(u.size)
                  + " / "
                  + size(v.size));
          var result = MusicIdentity.compare(p, q);
          h("מה משותף לשני הקבצים?");
          Set<String> titles = new LinkedHashSet<>(CatalogDuplicateMatch.titleKeys(u, p)),
              artists = new LinkedHashSet<>(CatalogDuplicateMatch.artistKeys(u, p));
          titles.retainAll(CatalogDuplicateMatch.titleKeys(v, q));
          artists.retainAll(CatalogDuplicateMatch.artistKeys(v, q));
          note("כותרת · " + titles + "\nאמן · " + artists);
          note(
              result.automaticMatch()
                  ? "השוואת השמות והקרדיטים מצאה התאמה."
                  : "השוואת השמות והקרדיטים לא הספיקה לאישור התאמה.");
          note(
              CatalogDuplicateMatch.compatible(u, p, v, q)
                  ? "כללי הקטלוג מאפשרים לחבר את הזוג."
                  : "כללי הקטלוג מונעים חיבור של הזוג.");
          technical(
              "פרטי ההכרעה בקוד",
              "MusicIdentity · "
                  + result
                  + "\nCatalogDuplicateMatch.compatible · "
                  + CatalogDuplicateMatch.compatible(u, p, v, q)
                  + "\nעדיפות · "
                  + CatalogDuplicateMatch.priority(u, v));
          if (!s(x, "full").isEmpty() && s(x, "full").equals(s(y, "full")))
            label("SHA-256 מלא זהה", 17, MINT);
          if (!s(x, "audio").isEmpty() && s(x, "audio").equals(s(y, "audio")))
            label("חתימת תוכן זהה", 17, MINT);
          if (ids.size() > 2) button("החלטה לזוג זה", () -> go(() -> compare(Arrays.asList(a, b))));
          Uri left = Uri.parse(s(x, "uri")), right = Uri.parse(s(y, "uri"));
          button(
              "בדיקת זהות הקבצים ודמיון הצליל",
              () -> {
                TextView t = label("בודק…", 16, MINT);
                worker.execute(
                    () -> {
                      try {
                        boolean equal = Library.sameBytes(l.resolver, left, right);
                        var f = AcousticFingerprint.read(l.ctx, left, () -> false);
                        var g = AcousticFingerprint.read(l.ctx, right, () -> false);
                        var m = AcousticSignature.compare(f.signature, g.signature);
                        ui.post(
                            () ->
                                t.setText(
                                    "בתים · "
                                        + (equal ? "זהים" : "שונים")
                                        + "\nאקוסטיקה · "
                                        + m.reason
                                        + " "
                                        + m.similarity
                                        + "\n"
                                        + f.reason
                                        + " "
                                        + g.reason));
                      } catch (Exception e) {
                        ui.post(() -> t.setText("בדיקה נכשלה · " + e));
                      }
                    });
              });
        }
      }
  }

  String common(long a, long b) {
    return l.one(
        "SELECT group_concat(engine) FROM groupset x WHERE f="
            + a
            + " AND EXISTS(SELECT 1 FROM groupset y WHERE y.r=x.r AND y.g=x.g AND y.engine=x.engine"
            + " AND y.f="
            + b
            + ")");
  }

  String pairs() {
    return "SELECT x.f a,y.f b,group_concat(x.engine) engines FROM groupset x JOIN groupset y ON"
        + " x.r=y.r AND x.engine=y.engine AND x.g=y.g AND x.f<y.f WHERE x.r="
        + r
        + " AND x.engine IN ('קטלוג','מכשיר') GROUP BY x.f,y.f ORDER BY x.f,y.f LIMIT 36 OFFSET "
        + offset;
  }

  void compareEngines() {
    screen("השוואת מנגנונים");
    String cfg = run("config");
    if (!cfg.contains("\"mode\":2") && !cfg.contains("\"mode\":3")) {
      note("נדרשת סריקה משולבת או השוואת מנגנונים");
      return;
    }
    note("האפליקציה עוצרת בהתאמה הראשונה לכל שיר. הקטלוג עשוי להציג עוד התאמות לאותו שיר.");
    try (Cursor c = l.query(pairs())) {
      while (c.moveToNext() && c.getPosition() < 35) {
        long a = c.getLong(0), b = c.getLong(1);
        String e = c.getString(2);
        boolean d = e.contains("מכשיר"), k = e.contains("קטלוג");
        if (!d && !k) continue;
        button(
            (d && k
                    ? "שתי השיטות מצאו התאמה"
                    : d ? "רק האפליקציה מצאה התאמה" : "רק הקטלוג מצא התאמה")
                + "\n"
                + l.one("SELECT name FROM files WHERE id=" + a)
                + " / "
                + l.one("SELECT name FROM files WHERE id=" + b),
            () -> go(() -> compare(Arrays.asList(a, b))));
      }
      if (c.getCount() == 0) note("שתי השיטות לא מצאו זוגות להשוואה בעמוד זה.");
      pages(c.getCount());
    }
  }

  String selected(List<Long> ids) {
    StringJoiner j = new StringJoiner(",", "(", ")");
    for (long id : ids) j.add("" + id);
    return j.toString();
  }

  void management() throws Exception {
    screen("ניהול בחירה");
    if (picks.isEmpty()) {
      note("לא נבחרו קבצים");
      return;
    }
    button(
        "ביטול כל הבחירה",
        () -> {
          picks.clear();
          refresh();
        });
    boolean ok = !busy && run("state").equals("הסתיימה");
    long sum = 0;
    for (long id : picks) {
      try (Cursor c = l.query("SELECT * FROM files WHERE id=" + id)) {
        if (!c.moveToFirst()) {
          ok = false;
          continue;
        }
        boolean valid = Removal.allowed(l, c);
        ok &= valid;
        sum += num(c, "bytes");
        button(
            s(c, "name")
                + " · "
                + (valid ? "הסרה מהבחירה" : "מוגן או חסרה הרשאה · הסרה מהבחירה")
                + "\n"
                + Uri.decode(s(c, "uri")),
            () -> {
              picks.remove(id);
              refresh();
            });
      }
    }
    String ids = selected(new ArrayList<>(picks));
    if (l.count(
            "files x JOIN decisions d ON (x.k||'#'||x.full=d.a OR x.k||'#'||x.full=d.b) WHERE x.id"
                + " IN "
                + ids
                + " AND d.value IN ('הזיהוי שגוי','גרסאות שונות')")
        > 0) {
      note("הבחירה כוללת קובץ עם הפרדה ידנית. ניהול חסום עד בירור ההחלטה.");
      ok = false;
    }
    if (l.count(
            "(SELECT engine,g FROM groupset JOIN files ON f=id WHERE groupset.r="
                + r
                + " GROUP BY engine,g HAVING sum(f IN "
                + ids
                + ")>0 AND sum(f NOT IN "
                + ids
                + " AND removed=0)=0)")
        > 0) {
      note("יש להשאיר עותק בכל קבוצה");
      ok = false;
    }
    note(
        "נבחרו "
            + picks.size()
            + " קבצים. אפשר לפנות עד "
            + size(sum)
            + ". בשלב זה לא בוצעה מחיקה.");
    if (!ok) {
      note(
          "ניהול דורש סריקה מלאה והרשאת מחיקה תקפה. במדיה משותפת ניתן לנהל רק קבצים שנוצרו על ידי"
              + " היישום.");
      return;
    }
    button("בדיקה מקדימה ללא מחיקה", () -> preflight(null, true));
    button("העברה לתיקייה אחרת", () -> pick(9));
    button("מחיקה לצמיתות", () -> manage(null)).setTextColor(0xffff9999);
  }

  void manage(Uri destination) {
    preflight(destination, false);
  }

  void preflight(Uri destination, boolean simulation) {
    if (busy || picks.isEmpty()) return;
    final int screenId = generation;
    final Removal operation = new Removal(l, r, picks, destination);
    busy = true;
    paused = stop = false;
    progress = "בדיקת הקבצים והעותקים";
    toast(progress);
    worker.execute(
        () -> {
          try {
            long bytes = operation.dryRun();
            StringBuilder details =
                new StringBuilder(operation.ids.size() + " קבצים · " + size(bytes) + "\n");
            for (long id : operation.ids) {
              try (Cursor c = l.query("SELECT * FROM files WHERE id=" + id)) {
                if (!c.moveToFirst()) throw new IOException("קובץ חסר");
                details
                    .append("\n")
                    .append(s(c, "name"))
                    .append(" · ")
                    .append(size(num(c, "bytes")))
                    .append("\n")
                    .append(s(c, "k"))
                    .append("\n")
                    .append(s(c, "uri"))
                    .append("\n");
              }
            }
            ui.post(
                () -> {
                  if (screenId != generation
                      || r != operation.scan
                      || !operation.ids.equals(new ArrayList<>(picks))) return;
                  if (simulation) {
                    new AlertDialog.Builder(this)
                        .setTitle("ההדמיה עברה · הקבצים לא שונו")
                        .setMessage(details)
                        .setPositiveButton("סגירה", null)
                        .show();
                    return;
                  }
                  confirm(
                      destination == null
                          ? "מחיקה לצמיתות"
                          : "העברה אל " + Uri.decode(destination.toString()),
                      "אין אפשרות ביטול. האישור מתייחס לכל הקבצים הבאים בלבד.\n" + details,
                      () -> {
                        if (busy
                            || screenId != generation
                            || r != operation.scan
                            || !operation.ids.equals(new ArrayList<>(picks))) return;
                        busy = true;
                        stop = paused = false;
                        progress = "אימות חוזר וביצוע";
                        worker.execute(
                            () -> {
                              try {
                                operation.commit(true);
                              } catch (Exception e) {
                                operation.errors.add(e.toString());
                                l.sql(
                                    "INSERT INTO events VALUES(?,?,?)",
                                    operation.scan,
                                    "תקלה",
                                    e.toString());
                              } finally {
                                busy = false;
                                ui.post(
                                    () -> {
                                      if (isDestroyed()) return;
                                      picks.clear();
                                      home();
                                      new AlertDialog.Builder(this)
                                          .setTitle(
                                              "בוצעו "
                                                  + operation.completed
                                                  + " מתוך "
                                                  + operation.ids.size())
                                          .setMessage(
                                              operation.errors.isEmpty()
                                                  ? "פרטים ביומן הפעולות"
                                                  : String.join("\n", operation.errors))
                                          .setPositiveButton("סגירה", null)
                                          .show();
                                    });
                              }
                            });
                      });
                });
          } catch (Exception e) {
            ui.post(() -> toast("הפעולה נחסמה · " + e.getMessage()));
          } finally {
            busy = false;
          }
        });
  }

  CheckBox option(String name, boolean checked) {
    CheckBox v = new CheckBox(this);
    v.setGravity(Gravity.CENTER);
    v.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
    v.setPaddingRelative(0, dp(6), dp(32), dp(6));
    v.setBackground(surface(PANEL));
    v.setText(name);
    v.setTextSize(16);
    v.setTextColor(INK);
    v.setTypeface(regular);
    v.setMinHeight(dp(48));
    v.setChecked(checked);
    add(v);
    return v;
  }

  void experiments() {
    screen("בדיקת כללים חדשים");
    note(
        "כאן אפשר לשנות את כללי ההשוואה בלי להשפיע על תוצאות הסריקה. הניסוי כולל רק שירים שיש להם"
            + " כותרת, אמן ומשך ידוע.");
    EditText name = field("שם הניסוי", ""), delta = field("הפרש משך מרבי באלפיות שנייה", "2000");
    delta.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    note("הפרש משך מרבי באלפיות שנייה. 2,000 הן שתי שניות.");
    List<CheckBox> flags = new ArrayList<>();
    for (String s : Trials.options) flags.add(option(s, flags.isEmpty()));
    primary(
        "שמירת כללי הניסוי",
        () -> {
          String n = name.getText().toString().trim();
          if (n.isEmpty() || delta.length() == 0 || delta.length() > 9) {
            toast("הזינו שם והפרש משך תקין");
            return;
          }
          int mask = 0;
          for (int i = 0; i < flags.size(); i++) if (flags.get(i).isChecked()) mask |= 1 << i;
          l.sql(
              "INSERT OR REPLACE INTO experiments VALUES(?,?,?)",
              n,
              Long.parseLong(delta.getText().toString()),
              mask);
          refresh();
        });
    List<String> names = new ArrayList<>();
    try (Cursor c = l.query("SELECT name FROM experiments ORDER BY name")) {
      while (c.moveToNext()) names.add(c.getString(0));
    }
    if (!names.isEmpty()) h("בחירת ניסוי להפעלה");
    for (String n : names)
      button(
          n,
          () -> {
            List<String> options = new ArrayList<>(names);
            options.remove(n);
            options.add(0, "תוצאות הקטלוג בסריקה");
            choose(
                "למה להשוות את הניסוי?",
                options.toArray(new String[0]),
                i -> {
                  if (busy) {
                    toast("המתינו לסיום הסריקה");
                    return;
                  }
                  long scan = r;
                  int token = generation;
                  stop = paused = false;
                  toast("ההשוואה התחילה");
                  worker.execute(
                      () -> {
                        try {
                          long id = Trials.run(l, scan, n, i == 0 ? null : options.get(i));
                          ui.post(
                              () -> {
                                if (token == generation) {
                                  offset = 0;
                                  go(() -> trial(id));
                                }
                              });
                        } catch (Exception e) {
                          ui.post(() -> toast("לא ניתן לבצע השוואה. " + e.getMessage()));
                        }
                      });
                });
          });
    h("השוואות שמורות");
    try (Cursor c =
        l.query("SELECT id,config,added,lost FROM trials WHERE r=" + r + " ORDER BY id DESC")) {
      while (c.moveToNext()) {
        long id = c.getLong(0);
        button(
            date(id) + " · " + c.getString(2) + " נוספו, " + c.getString(3) + " הוסרו",
            () -> {
              offset = 0;
              go(() -> trial(id));
            });
      }
    }
  }

  void trial(long id) throws Exception {
    screen("תוצאות הניסוי");
    try (Cursor c = l.query("SELECT * FROM trials WHERE id=" + id)) {
      if (!c.moveToFirst()) return;
      h(
          new JSONObject(s(c, "config")).getString("name")
              + " מול "
              + (s(c, "baseline").equals("קטלוג")
                  ? "הקטלוג"
                  : new JSONObject(s(c, "baseline")).getString("name")));
      note(
          "זוגות שנוספו · "
              + s(c, "added")
              + "\nזוגות שהופרדו · "
              + s(c, "lost")
              + "\nלפי הבדיקות הידניות, "
              + s(c, "fixed")
              + " טעויות תוקנו ונוספו "
              + s(c, "introduced")
              + " טעויות.");
      technical("פרטי הכללים שנבדקו", s(c, "config") + "\n" + s(c, "baseline"));
    }
    try (Cursor c =
        l.query(
            "SELECT a,b,change,x.name,y.name FROM differences JOIN files x ON x.id=a JOIN files y"
                + " ON y.id=b WHERE trial="
                + id
                + " ORDER BY a,b LIMIT 36 OFFSET "
                + offset)) {
      while (c.moveToNext() && c.getPosition() < 35) {
        long a = c.getLong(0), b = c.getLong(1);
        button(
            (c.getInt(2) > 0 ? "נוספה התאמה" : "הזוג הופרד")
                + "\n"
                + c.getString(3)
                + " · "
                + c.getString(4),
            () -> go(() -> compare(Arrays.asList(a, b))));
      }
      pages(c.getCount());
    }
  }

  void quality() throws Exception {
    screen("אימות מדגם ידני");
    note(
        "נספרו רק זוגות שבדקת בסריקה זו או בסריקה קודמת של אותם קבצים, כל עוד התוכן לא השתנה."
            + " החלטות על זהות הקובץ עצמו אינן נכללות במדד לזיהוי הקלטות.");
    JSONObject config = new JSONObject(run("config"));
    int mode = config.getInt("mode");
    if (mode == 4) {
      note("במצב תוכן אין הכרעת הקלטות");
      return;
    }
    int scope = config.getInt("policy");
    for (String en : new String[] {"מכשיר", "קטלוג"}) {
      if (mode == 0 && en.equals("קטלוג") || mode == 1 && en.equals("מכשיר")) continue;
      String q =
          "SELECT x.id,y.id,d.value,exists(SELECT 1 FROM groupset g JOIN groupset h"
              + " USING(r,engine,g) WHERE g.f=x.id AND h.f=y.id AND g.engine=?) FROM files x JOIN"
              + " decisions d ON d.a=x.k||'#'||x.full JOIN files y ON d.b=y.k||'#'||y.full WHERE"
              + " x.r="
              + r
              + " AND y.r=x.r AND x.scope=y.scope AND x.full<>'' AND y.full<>''"
              + (scope == 3 ? " AND x.role<>y.role" : "");
      int tp = 0, fp = 0, fn = 0, tn = 0;
      h(en);
      try (Cursor c = l.query(q, en)) {
        while (c.moveToNext()) {
          String v = c.getString(2);
          boolean hit = c.getInt(3) > 0;
          boolean yes = v.equals(verdicts[0]) || v.equals(verdicts[5]);
          if (!yes && !v.equals(verdicts[1]) && !v.equals(verdicts[3])) continue;
          if (yes) {
            if (hit) tp++;
            else fn++;
          } else if (hit) fp++;
          else tn++;
          if (hit != yes) {
            long a = c.getLong(0), b = c.getLong(1);
            button(
                (hit ? "זיהוי שגוי" : "החמצה") + " · " + a + " / " + b,
                () -> go(() -> compare(Arrays.asList(a, b))));
          }
        }
      }
      note(
          "התאמות נכונות " + tp + " · שגויות " + fp + " · החמצות " + fn + " · הפרדות נכונות " + tn);
      if (tp + fp > 0) note("דיוק במדגם החיובי בלבד · " + Math.round(100.0 * tp / (tp + fp)) + "%");
    }
  }

  void reports() {
    screen("דוחות וסטטיסטיקות");
    h(stats("count(*)") + " קבצים · " + l.count("(" + groups() + ")") + " קבוצות");
    note(
        "קריאה וגילוי "
            + run("readms")
            + " ms   /   זיהוי "
            + run("matchms")
            + " ms\nזיכרון Java בסיום "
            + size(Long.parseLong("0" + run("heap")))
            + "\nנפח רשום "
            + size(Long.parseLong(stats("coalesce(sum(bytes),0)"))));
    try (Cursor c =
        l.query("SELECT engine,count(*),sum(n-1) FROM (" + groups() + ") GROUP BY engine")) {
      while (c.moveToNext())
        note(
            c.getString(0) + " · " + c.getLong(1) + " קבוצות · " + c.getLong(2) + " עותקים נוספים");
    }
    button("איכות הזיהוי במדגם הידני", () -> go(this::quality));
    h("החלטות ידניות בכל הסריקות");
    try (Cursor c = l.query("SELECT value,count(*) FROM decisions GROUP BY value")) {
      while (c.moveToNext()) note(c.getString(0) + " · " + c.getLong(1));
    }
    note(
        "כדי למדוד כמה כפילויות הוחמצו צריך לבדוק גם זוגות שלא זוהו. הדוח כולל מיקומי קבצים והחלטות"
            + " אישיות.");
    for (int code : new int[] {7, 8}) {
      String type = code == 7 ? "json" : "csv";
      button(
          "ייצוא " + type.toUpperCase(Locale.ROOT),
          () ->
              startActivityForResult(
                  new Intent(Intent.ACTION_CREATE_DOCUMENT)
                      .setType(code == 7 ? "application/json" : "text/csv")
                      .putExtra(Intent.EXTRA_TITLE, "music-clean-" + r + "." + type),
                  code));
    }
    technical("גרסת הזיהוי בסריקה", run("version"));
    h("מה קרה בסריקה?");
    try (Cursor stages = l.query("SELECT stage,elapsed FROM timing WHERE r=" + r)) {
      while (stages.moveToNext())
        note(stages.getString(0) + " · " + stages.getLong(1) + " אלפיות שנייה");
    }
    StringBuilder log = new StringBuilder();
    try (Cursor c =
        l.query(
            "SELECT kind,detail FROM events WHERE r="
                + r
                + " AND kind<>'מכשיר' ORDER BY rowid DESC LIMIT 50")) {
      while (c.moveToNext()) {
        if (c.getString(0).equals("אופן הקריאה")) note(c.getString(1));
        log.append(c.getString(0)).append(" · ").append(c.getString(1)).append("\n\n");
      }
    }
    long errors = l.count("events WHERE kind='תקלה' AND r=" + r);
    if (errors > 0)
      label("נרשמו " + errors + " תקלות. בדקו את הרשאות הקבצים ואת החיבור לכונן.", 16, 0xffffbe94);
    technical("יומן טכני · 50 האירועים האחרונים", log.toString());
  }

  static String csv(String text) {
    return "\"" + (text.matches("^[=+@-].*") ? "'" : "") + text.replace("\"", "\"\"") + "\"";
  }

  void export(Uri u, boolean json) {
    long scan = r;
    worker.execute(
        () -> {
          try (Writer out =
              new BufferedWriter(
                  new OutputStreamWriter(l.resolver.openOutputStream(u, "wt"), "UTF-8"))) {
            out.write(json ? "[" : "\uFEFFtable,row,column,value\r\n");
            boolean first = true;
            for (String table :
                new String[] {
                  "runs",
                  "files",
                  "groupset",
                  "events",
                  "decisions",
                  "experiments",
                  "timing",
                  "trials",
                  "differences"
                }) {
              String where =
                  table.equals("runs")
                      ? " WHERE id=" + scan
                      : table.equals("decisions") || table.equals("experiments")
                          ? ""
                          : " WHERE r=" + scan;
              try (Cursor c = l.query("SELECT * FROM " + table + where)) {
                while (c.moveToNext()) {
                  JSONObject o = new JSONObject().put("table", table);
                  for (int i = 0; i < c.getColumnCount(); i++) {
                    String value = c.isNull(i) ? "" : c.getString(i);
                    if (json)
                      o.put(
                          c.getColumnName(i),
                          c.isNull(i)
                              ? JSONObject.NULL
                              : c.getType(i) == Cursor.FIELD_TYPE_INTEGER ? c.getLong(i) : value);
                    else
                      out.write(
                          table
                              + ","
                              + c.getPosition()
                              + ","
                              + csv(c.getColumnName(i))
                              + ","
                              + csv(value)
                              + "\r\n");
                  }
                  if (json) out.write((first ? "" : ",\n") + o);
                  first = false;
                }
              }
            }
            if (json) out.write("]");
            out.flush();
            ui.post(() -> toast("הדוח נשמר"));
          } catch (Exception e) {
            ui.post(() -> toast("ייצוא נכשל · " + e));
          }
        });
  }
}
