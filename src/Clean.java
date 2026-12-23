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
    r = lastScan();
    deck = new AudioDeck(this);
    mode = l.prefs.getInt("mode", 2);
    policy = l.prefs.getInt("policy", 0);
    getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    home();
  }

  @Override
  public void onConfigurationChanged(android.content.res.Configuration c) {
    super.onConfigurationChanged(c);
    if (current != null) refresh();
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
    if (deck != null) deck.close();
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

  EditText labeledNumber(String title, String value) {
    LinearLayout line = row();
    TextView caption = text(title, 14, INK, medium);
    equal(line, caption);
    EditText input = new EditText(this);
    input.setSingleLine(true);
    input.setText(value);
    input.setTextColor(INK);
    input.setTextSize(16);
    input.setBackground(bg(0xff101e31));
    input.setPadding(dp(10), dp(5), dp(10), dp(5));
    input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    input.setContentDescription(title);
    line.addView(input, dp(90), dp(42));
    add(line);
    return input;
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
    if (browser != null) {
      browser.remember();
      browser = null;
    }
    generation++;
    boolean home = title.equals("Music Clean");
    LinearLayout root = rootBox = row();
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
      head.setGravity(Gravity.CENTER);
      head.addView(brand);
    } else {
      TextView back = text("→", 26, MINT, medium);
      back.setContentDescription("חזרה");
      back.setBackground(surface(PANEL));
      back.setOnClickListener(v -> onBackPressed());
      head.addView(back, dp(48), dp(48));
    }
    scroll = new ScrollView(this);
    page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    page.setPadding(pad, dp(6), pad, dp(32));
    scroll.addView(page);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout nav = row();
    nav.setBackgroundColor(0xff121e30);
    nav.setPadding(dp(4), dp(7), dp(4), dp(7));
    root.addView(nav, -1, -2);
    if (!title.equals("השוואת שמע")) deck.attach(root);
    String[] tabs = {"בית", "ספרייה", "כפילויות", "הגדרות"};
    Action[] dest = {this::dashboard, this::libraryPage, this::groupsPage, this::settings};
    int active =
        home
            ? 0
            : title.contains("ספריי") || title.contains("קובץ")
                ? 1
                : title.contains("כפילו") || title.contains("קבוצ")
                    ? 2
                    : title.contains("הגדרות") ? 3 : -1;
    for (int i = 0; i < tabs.length; i++) {
      int index = i, col = i == active ? MINT : SOFT;
      TextView tab = text(tabs[i], 13, col, medium);
      tab.setSelected(i == active);
      tab.setPadding(0, dp(6), 0, dp(4));
      tab.setCompoundDrawables(
          null, new Symbol(new int[] {0, 2, 3, 5}[i], col, dp(23)), null, null);
      tab.setCompoundDrawablePadding(dp(3));
      tab.setBackground(surface(i == active ? 0xff193839 : 0x00000000));
      tab.setOnClickListener(
          v -> {
            if (index == 0) {
              home();
              return;
            }
            picks.clear();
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
        case 5:
          c.drawCircle(12, 12, 3, p);
          c.drawCircle(12, 12, 8, p);
          for (int j = 0; j < 8; j++) {
            c.drawLine(12, 1, 12, 4, p);
            c.rotate(45, 12, 12);
          }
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
    return n <= 0 ? "לא ידוע" : "\u2066" + Formatter.formatFileSize(this, n) + "\u2069";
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

  ScanWizard wizard;
  List<Long> caseIds;
  Browser browser;
  LinearLayout rootBox;
  ScrollView scroll;
  AudioDeck deck;

  long lastScan() {
    return Long.parseLong(
        l.one("SELECT coalesce(max(id),0) FROM runs WHERE id NOT IN (SELECT r FROM refreshes)"));
  }

  void fresh() {
    if (busy) {
      go(this::status);
      return;
    }
    picks.clear();
    ScanWizard w = new ScanWizard(this, new Scope(), false);
    go(w::show);
  }

  void locations() throws Exception {
    new ScanWizard(this, new Scope(), false).show();
  }

  void editLibrary() throws Exception {
    ScanWizard w = new ScanWizard(this, Scope.library(l), true);
    go(w::show);
  }

  void dashboard() {
    selectScope(r);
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
    TextView title = text("Music Clean", 20, INK, bold),
        desc = text("ניהול מוזיקה ואיתור כפילויות", 16, 0xffc1e7e1, regular);
    for (TextView v : new TextView[] {title, desc}) {
      v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
      v.setGravity(Gravity.START);
      copy.addView(v, -1, -2);
    }
    equal(hero, copy);
    hero.addView(vinyl(), dp(104), dp(104));
    hero.setOnClickListener(v -> go(this::libraryPage));
    add(hero);
    primary(busy ? "מעקב אחר ההתקדמות" : "סריקת כפילויות חדשה", this::fresh);
    // Always expose the diagnostic workbench, including on first launch.

    String condition = " FROM collection JOIN files ON id=f WHERE removed=0";
    Browser.io.execute(
        () -> {
          try (Cursor c = l.query("SELECT count(*),sum(bytes)" + condition)) {
            c.moveToFirst();
            String s =
                c.getLong(0) == 0
                    ? "מוכנים לסריקת כפילויות"
                    : c.getLong(0) + " שירים · " + size(c.getLong(1));
            ui.post(() -> desc.setText(s));
          }
        });
    if (r != 0) {
      h(r == lastScan() ? "הסריקה האחרונה" : "סריקה מההיסטוריה");
      note(date(r) + " · " + run("state"));
      totals();
      if (!busy) {
        button("סריקה חוזרת באותם מיקומים", () -> repeat(run("config")));
        button("כל קובצי הסריקה", () -> go(this::files));
      }
      button("היסטוריית סריקות", () -> go(this::history));
    } else {
      h("איך מתחילים?");
      note("בחרו היכן לחפש מוזיקה. בסוף הסריקה תוכלו להאזין לעותקים ולבחור מה לשמור.");
      button("הוספת מיקומים לספרייה", this::editLibrary);
    }
    h("אחסון זמין");
    for (android.os.storage.StorageVolume v :
        getSystemService(android.os.storage.StorageManager.class).getStorageVolumes())
      if (v.getState().startsWith("mounted"))
        note(v.isPrimary() ? "אחסון פנימי" : v.getDescription(this));
    note("הקבצים נשארים במכשיר. מחיקה דורשת אישור.");
  }

  void totals() {
    LinearLayout tiles = row();
    TextView groups = text("…", 20, MINT, bold), free = text("…", 20, INK, bold);
    for (TextView t : new TextView[] {groups, free}) {
      t.setBackground(surface(PANEL));
      t.setPadding(dp(4), dp(12), dp(4), dp(12));
      t.setOnClickListener(v -> go(this::groupsPage));
      equal(tiles, t);
    }
    add(tiles);
    TextView detail = label("", 14, SOFT);
    long scan = r;
    Browser.io.execute(
        () -> {
          try (Cursor c =
              l.query(
                  "SELECT count(*),sum(extra),sum(free),sum(level>0) FROM summary WHERE r="
                      + scan)) {
            c.moveToFirst();
            long n = c.getLong(0), e = c.getLong(1), f = c.getLong(2), m = c.getLong(3);
            ui.post(
                () -> {
                  groups.setText(n + " קבוצות");
                  free.setText(f > 0 ? "עד " + size(f) : "אין אומדן");
                  detail.setText(
                      e
                          + " עותקים זהים נוספים · "
                          + (m == 1 ? "קבוצה אחת לבדיקה" : m + " קבוצות לבדיקה"));
                });
          }
        });
  }

  void repeat(String config) {
    confirm("סריקה חוזרת", Scope.places(config), () -> start(config));
  }

  void lab() {
    screen("בדיקות והשוואות");
    note("כאן בודקים תוצאות סריקות קיימות. כדי לבחור סריקה מותאמת אישית, פתחו סריקה חדשה.");
    button("סריקה חדשה ובחירת סוג הסריקה", this::fresh);
    if (r == 0) {
      note("לאחר ביצוע סריקה תוכלו להשוות את מנגנוני הזיהוי ולצפות בדוחות.");
      return;
    }
    h("בדיקת התוצאות");
    LinearLayout first = row();
    TextView compare = text("השוואת מנגנונים", 15, INK, medium);
    compare.setBackground(surface(PANEL));
    compare.setPadding(dp(10), dp(12), dp(10), dp(12));
    compare.setOnClickListener(v -> { offset = 0; go(this::compareEngines); });
    equal(first, compare);
    TextView source = text("תוצאות לפי מנגנון", 15, INK, medium);
    source.setBackground(surface(PANEL));
    source.setPadding(dp(10), dp(12), dp(10), dp(12));
    source.setOnClickListener(v -> { offset = 0; go(this::rawGroups); });
    equal(first, source);
    add(first);
    button("דוחות ומדדי סריקה", () -> go(this::reports));
    technical("גרסת המנוע", VERSION);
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
    note("Music Clean 0.3.0");
    button("ניהול מיקומי הספרייה", this::editLibrary);
    button("היסטוריית סריקות", () -> go(this::history));
    button("כלי בדיקה מתקדמים", () -> go(this::lab));
    button("גיבוי ושחזור", () -> go(() -> Backup.page(this)));
    button(
        "אחסון מועדף לשמירת עותק",
        () -> {
          ArrayList<String> vols = new ArrayList<>();
          vols.add("");
          try (Cursor c = l.query("SELECT DISTINCT volume FROM files ORDER BY volume")) {
            while (c.moveToNext()) vols.add(c.getString(0));
          }
          choose(
              "העדפה להמלצות בלבד",
              vols.stream()
                  .map(v -> v.isEmpty() ? "ללא העדפה" : volumeName(v))
                  .toArray(String[]::new),
              i -> {
                l.prefs.edit().putString("prefer", vols.get(i)).apply();
                toast("ההעדפה נשמרה");
              });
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
          for (int j = 1; j < v.size(); j++) if (i == 0 || i == j) wizard.add("media:" + v.get(j));
          refresh();
        });
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] g) {
    if (code == 8 && checkSelfPermission(permission()) == 0) volumes();
    else toast("אין הרשאת קריאה");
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
    if (code == 44) {
      systemResult(result);
      return;
    }
    if (result != RESULT_OK || data == null) return;
    safely(
        () -> {
          if (code == 52 || code == 53) {
            Cases.transfer(this, data.getData(), code == 53);
            return;
          }
          if (code == 50 || code == 51) {
            Backup.transfer(this, data.getData(), code == 50);
            return;
          }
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
            if (wizard != null) wizard.add(u.toString());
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
    long id = l.nextScanId();
    try {
      if (new JSONObject(config).getInt("mode") != 5) r = id;
    } catch (Exception e) {
      toast("הגדרות הסריקה אינן תקינות");
      return;
    }
    l.start(id, config);
    try {
      startForegroundService(new Intent(this, ScanService.class));
    } catch (RuntimeException unavailable) {
      toast("המכשיר הגביל עבודה ברקע. השאירו את האפליקציה פתוחה.");
    }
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
    note("אפשר לחזור למסך הבית בזמן הבדיקה.");
    if (l.runningConfig != null) note(Scope.places(l.runningConfig));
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
              if (l.run == r && Clean.this.run("state").startsWith("הסתיימה"))
                go(Clean.this::groupsPage);
              else if (l.mode == 5) go(Clean.this::libraryPage);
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
    try (Cursor c =
        l.query(
            "SELECT id,state,config FROM runs WHERE id NOT IN (SELECT r FROM refreshes) ORDER BY id"
                + " DESC")) {
      while (c.moveToNext()) {
        long id = c.getLong(0);
        String config = c.getString(2);
        boolean interrupted = c.getString(1).equals("הופסקה");
        button(
            date(id) + " · " + c.getString(1) + " · " + l.count("files WHERE r=" + id) + " קבצים",
            () ->
                choose(
                    "סריקה שמורה",
                    new String[] {
                      "פתיחה",
                      interrupted ? "המשך סריקה מהבדיקה השמורה" : "סריקה חוזרת",
                      "השוואה לנוכחית"
                    },
                    i -> {
                      if (i == 0) {
                        r = id;
                        if (l.count("summary WHERE r=" + id) == 0
                            && l.count("groupset WHERE r=" + id) > 0) rebuild(id);
                        picks.clear();
                        home();
                      }
                      if (i == 1) {
                        if (interrupted)
                          confirm(
                              "המשך סריקה",
                              "נבדוק שוב את המיקומים ונשתמש בקבצים שכבר נבדקו אם גרסתם לא השתנתה.\n"
                                  + Scope.places(config),
                              () -> start(config));
                        else repeat(config);
                      }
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

  final Browser.State songs = new Browser.State(),
      scanned = new Browser.State(),
      dups = new Browser.State();

  void files() {
    new Browser(this, scanned, false, false).show();
  }

  void libraryPage() {
    new Browser(this, songs, true, false).show();
  }

  void groupsPage() {
    if (r == 0) {
      screen("כפילויות");
      note("כאן יופיעו תוצאות הסריקה.");
      primary("סריקת כפילויות חדשה", this::fresh);
      return;
    }
    new Browser(this, dups, false, true).show();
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
    try (Cursor c =
        l.query(
            "SELECT *,coalesce((SELECT group_concat(DISTINCT engine) FROM groupset WHERE"
                + " f=files.id),'') matches FROM files WHERE id="
                + id)) {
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

  void rawGroups() {
    screen("תוצאות מקור לפי מנגנון");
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
    selectScope(r);
    screen(en.equals("מאוחד") ? "פרטי הקבוצה" : "קבוצה · " + method(en));
    List<Long> ids = new ArrayList<>();
    long best = 0;
    double score = -1;
    String pref = l.prefs.getString("prefer", "");
    try (Cursor c =
        l.query(
            listQuery()
                + (en.equals("מאוחד")
                    ? " AND id IN(SELECT f FROM bundles WHERE r="
                        + r
                        + " AND g=? AND ? IS NOT NULL)"
                    : " AND id IN(SELECT f FROM groupset WHERE r=" + r + " AND engine=? AND g=?)"),
            en.equals("מאוחד") ? g : en,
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
    boolean unified = en.equals("מאוחד");
    if (ids.size() < 2) {
      note("הקבוצה כבר אינה זמינה");
      return;
    }
    note(ids.size() + " קבצים בקבוצה · " + (unified
        ? "בדקו אם מדובר באותה הקלטה" : "זיהוי לפי " + method(en)));
    for (int copyIndex = 0; copyIndex < ids.size(); copyIndex++) {
      long id = ids.get(copyIndex);
      try (Cursor c = l.query(listQuery() + " AND id=" + id)) {
        if (!c.moveToFirst()) continue;
        LinearLayout card = row();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(surface(PANEL));
        card.addView(text("עותק " + (copyIndex + 1) + " מתוך " + ids.size(), 14, MINT, medium));
        card.addView(text(caption(c), 16, INK, medium));
        card.addView(text(time(num(c, "duration")) + " · " + size(num(c, "bytes"))
            + (s(c, "artist").isEmpty() ? "" : " · " + s(c, "artist")),
            13, SOFT, regular));
        String key = location(s(c, "k"));
        int lastSlash = key.lastIndexOf('/');
        String parent = lastSlash > 0 ? key.substring(0, lastSlash) : key;
        int previousSlash = parent.lastIndexOf('/');
        String folderLabel = previousSlash >= 0 ? parent.substring(previousSlash + 1) : parent;
        TextView where = text("תיקייה: " + folderLabel, 12, SOFT, regular);
        where.setSingleLine(true);
        where.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        where.setContentDescription("מיקום מלא: " + key);
        card.addView(where);
        LinearLayout actions = row();
        TextView listen = text("▶", 23, MINT, medium);
        listen.setGravity(Gravity.CENTER);
        listen.setBackground(surface(PANEL));
        listen.setMinHeight(dp(48));
        listen.setContentDescription("השמעת קובץ " + s(c, "name"));
        listen.setOnClickListener(v -> deck.start(ids, ids.indexOf(id), true));
        equal(actions, listen);
        TextView mark = text(picks.contains(id) ? "☑" : "☐", 25, MINT, medium);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(surface(PANEL));
        mark.setMinHeight(dp(48));
        mark.setContentDescription("סימון קובץ " + s(c, "name"));
        mark.setOnClickListener(v -> {
          if (!picks.add(id)) picks.remove(id);
          mark.setText(picks.contains(id) ? "☑" : "☐");
        });
        equal(actions, mark);
        if (num(c, "role") == 0 && num(c, "removed") == 0) {
          TextView remove = text("✕", 25, 0xffff9999, medium);
          remove.setGravity(Gravity.CENTER);
          remove.setBackground(surface(PANEL));
          remove.setMinHeight(dp(48));
          remove.setContentDescription("בדיקת מחיקת קובץ " + s(c, "name"));
          remove.setOnClickListener(v -> {
            if (!picks.isEmpty() && !(picks.size() == 1 && picks.contains(id))) {
              new AlertDialog.Builder(this)
                  .setTitle("בחירת קובץ למחיקה")
                  .setMessage("כבר סומנו " + picks.size()
                      + " קבצים לפעולה מרוכזת. כדי לבדוק מחיקה של העותק הזה בלבד, "
                      + "יש לבטל את הבחירה הקודמת. לא תבוצע מחיקה ללא אישור נוסף.")
                  .setNegativeButton("השארת הסימונים", null)
                  .setPositiveButton("בדיקת העותק הזה", (dialog, which) -> {
                    picks.clear();
                    picks.add(id);
                    go(this::management);
                  })
                  .show();
              return;
            }
            picks.clear();
            picks.add(id);
            go(this::management);
          });
          equal(actions, remove);
        }
        card.addView(actions);
        add(card);
      }
    }

    // Detailed diagnostic evidence is secondary to choosing the right file.
    button("מדוע זוהו ככפולים?", () -> go(() -> {
      screen("הסבר הזיהוי");
      if (unified) note("הקבוצה נוצרה משילוב ראיות של מנגנוני הסריקה.");
      else if (en.equals("קטלוג")) note("מנגנון הקטלוג קיבץ את הרשומות לפי כללי ההתאמה המקוריים.");
      else if (en.equals("מכשיר")) note("מנגנון האפליקציה מצא התאמה לפי נתוני הקבצים וראיות נוספות.");
      else if (en.equals("מותאם אישית")) note("ההתאמה נקבעה לפי כללי הסריקה המותאמת אישית.");
      else note("ההתאמה נקבעה לפי חתימות התוכן.");
      if (!why.isEmpty()) technical("הראיה המקורית (למתקדמים)", why);
    }));
    button("השוואת שמע", () -> go(() -> play(ids)));
    button("השוואת פרטים", () -> go(() -> compare(ids)));
    button("דיווח על זיהוי שגוי", () ->
        confirm("הפרדת קבצים", "כל הזוגות בקבוצה יסומנו כשונים.", () -> review(ids, 1)));

  }

  void play(List<Long> ids) {
    deck.open(ids);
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
    long scan = r;
    if (choice == 1 || choice == 3) rebuild(scan);
    refresh();
  }

  void rebuild(long scan) {
    worker.execute(
        () -> {
          try {
            Unified.build(l, scan);
            ui.post(
                () -> {
                  if (!isDestroyed() && scan == r) refresh();
                });
          } catch (Exception e) {
            ui.post(() -> toast("יש לרענן את התוצאות"));
          }
        });
  }

  void compare(List<Long> ids) {
    screen("החלטות והשוואה");
    button(
        "ייצוא מקרה בדיקה",
        () ->
            confirm(
                "ייצוא פרטים",
                "הקובץ כולל שמות, מיקומים והחלטות אישיות.",
                () -> Cases.export(this, ids)));
    button("השוואת שמע", () -> go(() -> play(ids)));
    button(
        "הוספת החלטה ידנית לכל הזוגות", () -> choose("אימות ידני", verdicts, i -> review(ids, i)));
    if (ids.size() > 2) {
      note("בחרו שני עותקים כדי להשוות את פרטיהם ולבדוק מדוע זוהו יחד.");
      button(
          "בחירת שני עותקים להשוואה",
          () -> {
            String[] names = new String[ids.size()];
            for (int i = 0; i < ids.size(); i++)
              names[i] =
                  (i + 1) + " · " + location(l.one("SELECT k FROM files WHERE id=" + ids.get(i)));
            choose(
                "עותק ראשון",
                names,
                i ->
                    choose(
                        "עותק שני",
                        names,
                        j -> {
                          if (i == j) {
                            toast("בחרו שני עותקים שונים");
                            return;
                          }
                          go(() -> compare(Arrays.asList(ids.get(i), ids.get(j))));
                        }));
          });
      return;
    }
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
                    rebuild(r);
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
          String extended =
              l.one(
                  "SELECT group_concat(kind||' · '||reason,char(10)) FROM evidence WHERE a="
                      + Math.min(a, b)
                      + " AND b="
                      + Math.max(a, b));
          if (!extended.isEmpty()) technical("הבדיקה המורחבת", extended);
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

  long selectionScope;

  void selectScope(long value) {
    if (selectionScope != value) {
      picks.clear();
      selectionScope = value;
    }
  }

  long selectedRun() {
    if (selectionScope != -1) return r;
    if (picks.isEmpty()) return 0;
    return Long.parseLong(
        l.one(
            "SELECT coalesce(max(r),0) FROM files JOIN collection ON f=id WHERE available=1 AND"
                + " removed=0 AND id IN "
                + selected(new ArrayList<>(picks))));
  }

  Removal awaiting;

  void requestSystem(Removal op, boolean trash) {
    if (busy || awaiting != null) return;
    busy = true;
    stop = paused = false;
    int token = generation;
    worker.execute(
        () -> {
          try {
            PendingIntent request = op.request(trash);
            ui.post(
                () -> {
                  busy = false;
                  if (token != generation
                      || isDestroyed()
                      || !op.ids.equals(new ArrayList<>(picks))) return;
                  try {
                    awaiting = op;
                    startIntentSenderForResult(request.getIntentSender(), 44, null, 0, 0, 0);
                  } catch (Exception ex) {
                    awaiting = null;
                    toast("לא ניתן לפתוח את חלון האישור");
                  }
                });
          } catch (Exception ex) {
            busy = false;
            ui.post(() -> toast("הפעולה נעצרה. בדקו שהעותקים זמינים ושההרשאות בתוקף."));
          }
        });
  }

  void systemResult(int result) {
    Removal op = awaiting;
    awaiting = null;
    if (op == null) {
      toast("יש לרענן את הסריקה כדי לבדוק את מצב הקבצים");
      return;
    }
    if (result != RESULT_OK) {
      toast("לא התקבל אישור פעולה");
      return;
    }
    busy = true;
    worker.execute(
        () -> {
          try {
            op.reconcile();
          } finally {
            busy = false;
            ui.post(
                () -> {
                  picks.clear();
                  home();
                  toast(
                      "המערכת אישרה והבדיקה אימתה "
                          + op.completed
                          + " מתוך "
                          + op.ids.size()
                          + " קבצים");
                });
          }
        });
  }

  void related() {
    screen("התאמות נוספות");
    note("כל שורה היא הצעה נפרדת. אם אותו שיר מקשר בין שתי התאמות, אין בכך הוכחה שכל השירים זהים.");
    long scan = r;
    int token = generation;
    int at = offset;
    Browser.io.execute(
        () -> {
          List<Runnable> lines = new ArrayList<>();
          String q =
              "SELECT DISTINCT x.id,y.id,x.name,y.name FROM (SELECT a,b FROM evidence WHERE r="
                  + scan
                  + " AND kind IN ('פרטים','צליל') UNION SELECT p.f,q.f FROM groupset p JOIN"
                  + " groupset q USING(r,g,engine) WHERE p.r="
                  + scan
                  + " AND p.f<q.f) e JOIN files x ON x.id=e.a JOIN files y ON y.id=e.b LEFT JOIN"
                  + " bundles h ON h.f=x.id LEFT JOIN bundles k ON k.f=y.id WHERE (h.g IS NULL OR"
                  + " k.g IS NULL OR h.g<>k.g) AND x.removed=0 AND y.removed=0 AND NOT"
                  + " EXISTS(SELECT 1 FROM decisions WHERE a=min(x.k||'#'||x.full,y.k||'#'||y.full)"
                  + " AND b=max(x.k||'#'||x.full,y.k||'#'||y.full) AND value IN ('הזיהוי"
                  + " שגוי','גרסאות שונות')) ORDER BY x.id,y.id LIMIT 36 OFFSET "
                  + at;
          try (Cursor c = l.query(q)) {
            while (c.moveToNext()) {
              long x = c.getLong(0), y = c.getLong(1);
              String label = c.getString(2) + "\n" + c.getString(3);
              lines.add(() -> button(label, () -> go(() -> compare(Arrays.asList(x, y)))));
            }
          }
          ui.post(
              () -> {
                if (token == generation) {
                  if (lines.isEmpty()) note("אין התאמות נוספות");
                  for (int i = 0; i < Math.min(35, lines.size()); i++) lines.get(i).run();
                  pages(lines.size());
                }
              });
        });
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
    long managementRun = selectedRun();
    boolean ok =
        !busy && l.one("SELECT state FROM runs WHERE id=" + managementRun).equals("הסתיימה");
    boolean allMedia = true, anyMedia = false;
    long sum = 0;
    for (long id : picks) {
      try (Cursor c = l.query("SELECT * FROM files WHERE id=" + id)) {
        if (!c.moveToFirst()) {
          ok = false;
          continue;
        }
        boolean media = Removal.media(Uri.parse(s(c, "uri")));
        allMedia &= media;
        anyMedia |= media;
        boolean valid = num(c, "r") == managementRun && Removal.allowed(l, c);
        ok &= valid;
        sum += num(c, "bytes");
        LinearLayout selectedCard = row();
        selectedCard.setPadding(dp(10), dp(8), dp(10), dp(8));
        selectedCard.setBackground(surface(PANEL));
        LinearLayout info = row();
        info.setOrientation(LinearLayout.VERTICAL);
        TextView filename = text(s(c, "name"), 15, INK, medium);
        filename.setSingleLine(true);
        filename.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        info.addView(filename);
        String fullLocation = location(s(c, "k"));
        int slash = fullLocation.lastIndexOf('/');
        String directory = slash < 0 ? fullLocation : fullLocation.substring(0, slash);
        int parent = directory.lastIndexOf('/');
        TextView path = text("תיקייה: " + (parent < 0 ? directory : directory.substring(parent + 1))
            + (valid ? "" : " · מוגן או חסרה הרשאה"), 12, SOFT, regular);
        path.setSingleLine(true);
        path.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        path.setContentDescription("מיקום מלא: " + fullLocation);
        info.addView(path);
        equal(selectedCard, info);
        TextView removeSelection = text("✕", 22, MINT, medium);
        removeSelection.setGravity(Gravity.CENTER);
        removeSelection.setBackground(surface(PANEL));
        removeSelection.setContentDescription("הסרת " + s(c, "name") + " מהבחירה בלבד");
        removeSelection.setOnClickListener(v -> {
          picks.remove(id);
          refresh();
        });
        selectedCard.addView(removeSelection, dp(48), dp(48));
        add(selectedCard);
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
      note("בדקו שהסריקה הסתיימה, שהקבצים זמינים ושכל הקבצים בבחירה ניתנים לניהול.");
      return;
    }
    button("בדיקה מקדימה ללא מחיקה", () -> preflight(null, true));
    if (!anyMedia) button("העברה לתיקייה אחרת", () -> pick(9));
    if (allMedia) button("העברה לסל המחזור", () -> preflight(null, false, true));
    if (anyMedia && !allMedia) {
      note("נהלו קבצים מתיקיות ומספריית המכשיר בנפרד.");
      return;
    }
    button("מחיקה לצמיתות", () -> manage(null)).setTextColor(0xffff9999);
  }

  void manage(Uri destination) {
    preflight(destination, false);
  }

  void preflight(Uri destination, boolean simulation) {
    preflight(destination, simulation, false);
  }

  void preflight(Uri destination, boolean simulation, boolean trash) {
    if (busy || picks.isEmpty()) return;
    final int screenId = generation;
    final Removal operation = new Removal(l, selectedRun(), picks, destination);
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
            boolean media =
                Removal.media(
                    Uri.parse(l.one("SELECT uri FROM files WHERE id=" + operation.ids.get(0))));
            for (long id : operation.ids) {
              try (Cursor c = l.query("SELECT * FROM files WHERE id=" + id)) {
                if (!c.moveToFirst()) throw new IOException("קובץ חסר");
                details
                    .append("\n")
                    .append(s(c, "name"))
                    .append(" · ")
                    .append(size(num(c, "bytes")))
                    .append("\n")
                    .append(location(s(c, "k")))
                    .append("\n");
              }
            }
            ui.post(
                () -> {
                  if (screenId != generation
                      || selectedRun() != operation.scan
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
                      trash
                          ? "העברה לסל המחזור"
                          : destination == null
                              ? "מחיקה לצמיתות"
                              : "העברה אל " + Uri.decode(destination.toString()),
                      (trash
                              ? "השחזור תלוי בסל המחזור של המכשיר.\n"
                              : "אין אפשרות ביטול. האישור מתייחס לקבצים הבאים בלבד.\n")
                          + details,
                      () -> {
                        if (busy
                            || screenId != generation
                            || selectedRun() != operation.scan
                            || !operation.ids.equals(new ArrayList<>(picks))) return;
                        if (media) {
                          requestSystem(operation, trash);
                          return;
                        }
                        busy = true;
                        stop = paused = false;
                        progress = "אימות חוזר וביצוע";
                        worker.execute(
                            () -> {
                              try {
                                operation.commit(true);
                                Unified.build(l, operation.scan);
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
    screen("הגדרת סריקה מותאמת אישית");
    note(
        "מעבדת ניסויים נפרדת: תוצאות מנגנוני המקור אינן משתנות. כל ניסוי משווה זוגות"
            + " באותו תחום סריקה, עם אמן ומשך ידועים. ניתן לבחור שימוש בשם הקובץ"
            + " כאשר הכותרת חסרה. כל אפשרות משפיעה רק על הניסוי ולא על Music-Updater.");
    button("הצגת כללי מנגנוני המקור לעומת הניסוי", () -> {
      screen("מנגנון מקורי לעומת ניסוי");
      h("מנגנון מכשיר — מקורי, ללא משקלים");
      note("מפעיל DuplicateDetector המקורי: אינדקס מועמדים, התאמת פרטים וקרדיטים, חתימות קובץ זמינות, ובדיקה אקוסטית רק למועמדים שלא הוכרעו. אין בו משקלי 0–100 או סף ציון כללי כמו במעבדת הניסויים.");
      h("מנגנון קטלוג — מקורי, ללא משקלים");
      note("מפעיל את כללי CatalogDuplicateMatch/RecordingGroups באמצעות Partitions. שם, אמן, קרדיטים, משך, תאריך, נפח וראיות נוספות משמשים לפי תנאי המקור; מספרי המשקל של הניסוי אינם משנים את כללי הקטלוג.");
      h("מעבדת הניסויים — כללים נפרדים");
      note("המשקלים, סף הציון, סף הדמיון והסבילויות המוגדרים כאן חלים רק על תוצאות הניסוי. הציון הוא שיעור המשקל התואם מתוך המשקל הזמין; נתון חסר ניטרלי. תאריך הניסוי הוא תאריך שינוי הקובץ, לא תאריך פרסום.");
      note("התאמות במנגנוני המקור אינן מוכרעות באמצעות ציון ניסיוני. כדי לראות שינוי, משווים את קבוצות הזוגות שנוספו והוסרו, ואת ההחלטות הידניות.");
      button("חזרה למעבדת הניסויים", () -> go(this::experiments));
    });
    EditText name = field("שם הניסוי", ""), delta = labeledNumber("הפרש משך מרבי (אלפיות שנייה)", "2000");
    delta.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    EditText sizePercent = labeledNumber("הפרש נפח מרבי (%)", "10");
    sizePercent.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    note("משך: הפרש מרבי באלפיות שנייה (5,000 = חמש שניות). נפח: סמנו את אפשרות הגבלת הנפח ובחרו אחוז מ־0 עד 100. חוסר נתון אינו סתירה. ניתן לכוון שמות, כינויים, גרסה ואלבום בנפרד.");
    note("שקלול ניסיוני: לכל סוג ראיה אפשר לקבוע משקל 0–100. ציון ההתאמה הוא אחוז המשקל של הראיות התואמות מתוך הראיות הזמינות. נתון חסר אינו מוסיף ואינו מפחית. תאריך מתייחס כרגע לתאריך שינוי הקובץ; זה אינו בהכרח תאריך פרסום.");
    String[] weightLabels = {"אמן וקרדיטים", "כותרת ושם השיר", "שם הקובץ",
        "אלבום", "משך", "תאריך שינוי", "נפח"};
    List<EditText> weightInputs = new ArrayList<>();
    for (int i = 0; i < Trials.WEIGHT_KEYS.length; i++) {
      EditText input = labeledNumber("משקל: " + weightLabels[i], "" + Trials.DEFAULT_WEIGHTS[i]);
      input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
      weightInputs.add(input);
    }
    EditText similarity = labeledNumber("סף דמיון לשמות ולכותרות", "100");
    similarity.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    EditText threshold = labeledNumber("ציון מינימלי לקבלת התאמה", "65");
    threshold.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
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
          int percent;
          try {
            percent = Integer.parseInt(sizePercent.getText().toString().trim());
          } catch (NumberFormatException invalid) {
            toast("הזינו אחוז נפח תקין");
            return;
          }
          if (percent < 0 || percent > 100) {
            toast("אחוז הנפח חייב להיות בין 0 ל־100");
            return;
          }
          org.json.JSONObject weightConfig = new org.json.JSONObject();
          try {
            for (int i = 0; i < weightInputs.size(); i++) {
              int weight = Integer.parseInt(weightInputs.get(i).getText().toString().trim());
              if (weight < 0 || weight > 100) throw new NumberFormatException();
              weightConfig.put(Trials.WEIGHT_KEYS[i], weight);
            }
            int score = Integer.parseInt(threshold.getText().toString().trim());
            if (score < 0 || score > 100) throw new NumberFormatException();
            weightConfig.put("threshold", score);
            int similarityValue = Integer.parseInt(similarity.getText().toString().trim());
            if (similarityValue < 0 || similarityValue > 100) throw new NumberFormatException();
            weightConfig.put("similarity", similarityValue);
          } catch (Exception invalid) {
            toast("כל המשקלים וציון הסף חייבים להיות בין 0 ל־100");
            return;
          }
          int mask = 0;
          for (int i = 0; i < flags.size(); i++) if (flags.get(i).isChecked()) mask |= 1 << i;
          l.sql(
              "INSERT OR REPLACE INTO experiments VALUES(?,?,?)",
              n,
              Long.parseLong(delta.getText().toString()),
              mask);
          l.sql("INSERT OR REPLACE INTO experiment_limits(name,size_percent) VALUES(?,?)",
              n, percent);
          l.sql("INSERT OR REPLACE INTO experiment_weights(name,config) VALUES(?,?)",
              n, weightConfig.toString());
          refresh();
        });
    List<String> names = new ArrayList<>();
    try (Cursor c = l.query("SELECT name FROM experiments ORDER BY name")) {
      while (c.moveToNext()) names.add(c.getString(0));
    }
    if (!names.isEmpty())
      button("טעינת ניסוי שמור לעריכה", () ->
          choose("בחרו ניסוי לעריכה", names.toArray(new String[0]), i -> {
            String selected = names.get(i);
            try (Cursor saved = l.query("SELECT delta,norm FROM experiments WHERE name=?", selected)) {
              if (!saved.moveToFirst()) return;
              name.setText(selected);
              delta.setText("" + saved.getLong(0));
              int bits = saved.getInt(1);
              for (int k = 0; k < flags.size(); k++)
                flags.get(k).setChecked((bits & (1 << k)) != 0);
              String percent = l.one("SELECT size_percent FROM experiment_limits WHERE name=?", selected);
              sizePercent.setText(percent.isEmpty() ? "10" : percent);
              org.json.JSONObject config = Trials.weights(l, selected);
              for (int k = 0; k < weightInputs.size(); k++)
                weightInputs.get(k).setText("" + config.getInt(Trials.WEIGHT_KEYS[k]));
              threshold.setText("" + config.getInt("threshold"));
              similarity.setText("" + config.getInt("similarity"));
              toast("הגדרות הניסוי נטענו. ניתן לשנות ולשמור.");
            } catch (Exception invalid) {
              toast("לא ניתן לטעון את הגדרות הניסוי");
            }
          }));
    note("לאחר שמירת ההגדרות, חזרו לאפשרויות הסריקה ובחרו 'סריקה מותאמת אישית' ואת שם ההגדרה ששמרתם. אין צורך להפעיל השוואה לקטלוג.");
    if (!names.isEmpty()) h("כללים שמורים");
    for (String savedName : names)
      button(savedName + " · עריכת הגדרות", () -> {
        try (Cursor saved = l.query("SELECT delta,norm FROM experiments WHERE name=?", savedName)) {
          if (!saved.moveToFirst()) return;
          name.setText(savedName);
          delta.setText("" + saved.getLong(0));
          int bits = saved.getInt(1);
          for (int k = 0; k < flags.size(); k++)
            flags.get(k).setChecked((bits & (1 << k)) != 0);
          String percent = l.one("SELECT size_percent FROM experiment_limits WHERE name=?", savedName);
          sizePercent.setText(percent.isEmpty() ? "10" : percent);
          org.json.JSONObject config = Trials.weights(l, savedName);
          for (int k = 0; k < weightInputs.size(); k++)
            weightInputs.get(k).setText("" + config.getInt(Trials.WEIGHT_KEYS[k]));
          threshold.setText("" + config.getInt("threshold"));
          similarity.setText("" + config.getInt("similarity"));
        } catch (Exception invalid) {
          toast("לא ניתן לטעון את ההגדרות");
        }
      });
    h("השוואות קודמות לצורכי אבחון");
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
            () -> go(() -> {
              screen("פירוט ראיות");
              note(Trials.pairExplanation(l, id, a, b));
              button("השוואת הקבצים", () -> go(() -> compare(Arrays.asList(a, b))));
            }));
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
    h(stats("count(*)") + " קבצים · " + l.count("summary WHERE r=" + r) + " קבוצות ייחודיות");
    note(
        "קריאה וגילוי "
            + run("readms")
            + " ms   /   זיהוי "
            + run("matchms")
            + " ms\nזיכרון Java בסיום "
            + size(Long.parseLong("0" + run("heap")))
            + "\nנפח רשום "
            + size(Long.parseLong(stats("coalesce(sum(bytes),0)"))));
    h("פירוט לפי שיטת זיהוי");
    note("אותו קובץ יכול להופיע בכמה שיטות. הסיכום למעלה סופר כל קובץ פעם אחת.");
    try (Cursor c =
        l.query("SELECT engine,count(*),sum(n-1) FROM (" + groups() + ") GROUP BY engine")) {
      while (c.moveToNext())
        note(c.getString(0) + " · " + c.getLong(1) + " קבוצות · " + c.getLong(2) + " קבצים נוספים");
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
                  "differences",
                  "visits",
                  "checkpoints",
                  "evidence",
                  "bundles",
                  "summary"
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
