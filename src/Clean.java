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
  final String[] modes = {"זיהוי לפי כללי ההורדה המקוריים", "זיהוי לפי פרטי השיר", "בדיקה מקיפה (מומלץ)", "בדיקה מקיפה עם דוח השוואה", "עותקים זהים בלבד"};
  final String[] modeHelp = {
    "משחזרת את בדיקת הכפילויות של Music Schmil בזמן הורדה: תוכן, פרטי שיר ודמיון שמע. ההתאמה הראשונה משמשת בכל שלב.",
    "מקבצת את הקבצים שבחרתם לפי שמות, אמנים, משכים וכללי הקטלוג של Music Schmil. אין חיפוש באינטרנט.",
    "מפעילה את שתי השיטות, השוואת קבצים מלאה, חתימות MP3 ובדיקת מועמדים נוספים. ייתכנו התאמות הדורשות האזנה.",
    "מבצעת אותה סריקה מקיפה. לאחר הסריקה אפשר לראות מה כל שיטה מצאה בנפרד בכלי הבדיקה.",
    "מחפשת קבצים זהים בכל הבתים וחתימות MP3 זהות גם אם התגיות שונות. אינה מחפשת לפי שמות או דמיון בין הקלטות."};
  final String[] policies = {"בכל התיקיות שנבחרו", "רק בתוך אותה תיקייה", "רק בתוך אותו כונן", "השוואה לעותקים שאסור למחוק"};
  final String[] roles = {"קבצים רגילים", "קבצים מוגנים ממחיקה", "לא לסרוק"};
  final String[] verdicts = {
    "הזיהוי נכון",
    "הזיהוי שגוי",
    "לבדיקה",
    "גרסאות שונות",
    "קבצים זהים לפי בדיקת המשתמש",
    "אותה הקלטה",
    "לפי פרטי השיר בלבד"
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
    if (b != null && b.containsKey("wizardDraft")) {
      try {
        Scope draft = new Scope();
        draft.load(new JSONArray(b.getString("wizardDraft")));
        draft.mode = b.getInt("wizardMode", 2);
        draft.policy = b.getInt("wizardPolicy", 0);
        draft.strict = b.getBoolean("wizardStrict");
        ScanWizard restored = new ScanWizard(this, draft, b.getBoolean("wizardEditing"));
        restored.wholeDevice = b.getBoolean("wizardWhole");
        go(restored::show);
        if (b.getBoolean("wizardPicker")) pickerWizard = restored;
        if (b.getBoolean("wizardPermission")) {
          permissionWizard = restored;
          permissionAll = b.getBoolean("wizardPermissionAll");
        }
      } catch (Exception ignored) {
        home();
      }
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    // Only the same in-progress wizard is restored by Android. History, saved
    // permissions, and previous runs never populate a new scan.
    if (wizard != null && wizardVisible) {
      out.putString("wizardDraft", wizard.scope.list().toString());
      out.putInt("wizardMode", wizard.scope.mode);
      out.putInt("wizardPolicy", wizard.scope.policy);
      out.putBoolean("wizardStrict", wizard.scope.strict);
      out.putBoolean("wizardEditing", wizard.editing);
      out.putBoolean("wizardWhole", wizard.wholeDevice);
      out.putBoolean("wizardPicker", pickerWizard == wizard);
      out.putBoolean("wizardPermission", permissionWizard == wizard);
      out.putBoolean("wizardPermissionAll", permissionAll);
    }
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
    b.setMinHeight(dp(56));
    b.setBackground(surface(MINT));
    b.setOnFocusChangeListener((v, f) -> v.setBackground(surface(f ? INK : MINT)));
  }

  void actionRow(String title, String detail, Action action) {
    LinearLayout item = row();
    item.setPadding(dp(14), dp(11), dp(12), dp(11));
    item.setBackground(surface(0xff17262c));
    item.setMinimumHeight(dp(58));
    LinearLayout labels = row();
    labels.setOrientation(LinearLayout.VERTICAL);
    TextView name = text(title, 16, INK, medium);
    name.setGravity(Gravity.START);
    name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    labels.addView(name, -1, -2);
    if (!detail.isEmpty()) {
      TextView sub = text(detail, 13, SOFT, regular);
      sub.setGravity(Gravity.START);
      sub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
      labels.addView(sub, -1, -2);
    }
    equal(item, labels);
    TextView arrow = text("‹", 27, MINT, regular);
    item.addView(arrow, dp(24), -2);
    item.setFocusable(true);
    item.setOnClickListener(v -> safely(action));
    add(item);
  }

  void compactActions(String first, Action a, String second, Action b) {
    LinearLayout line = row();
    for (int i = 0; i < 2; i++) {
      TextView control = text(i == 0 ? first : second, 15, MINT, medium);
      Action action = i == 0 ? a : b;
      control.setBackground(surface(PANEL));
      control.setMinHeight(dp(48));
      control.setPadding(dp(6), dp(6), dp(6), dp(6));
      control.setFocusable(true);
      control.setOnClickListener(v -> safely(action));
      equal(line, control);
    }
    add(line);
  }

  EditText field(String hint, String value) {
    EditText e = new EditText(this);
    e.setTypeface(regular);
    e.setTextColor(INK);
    e.setHintTextColor(SOFT);
    e.setBackground(bg(0xff142328));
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
    if (color == PANEL) g.setStroke(dp(1), 0xff25373d);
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
    wizardVisible = title.equals("מיקומי הספרייה") || title.equals("היכן לסרוק?")
        || title.equals("אפשרויות נוספות") || title.equals("אפשרויות סריקה") || title.equals("שיטות זיהוי");
    boolean home = title.equals("Music Clean");
    int active = home ? 0 : title.equals("ספריית המוזיקה") ? 1
        : title.equals("כפילויות") ? 2 : title.equals("הגדרות") ? 3 : -1;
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
    int pad = Math.max(dp(20), (getResources().getDisplayMetrics().widthPixels - dp(720)) / 2);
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
      back.setBackground(surface(0x00000000));
      back.setOnClickListener(v -> onBackPressed());
      if (active < 0) head.addView(back, dp(48), dp(48));
      TextView heading = text(title, 25, INK, bold);
      heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      heading.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
      heading.setPadding(dp(10), dp(8), dp(4), dp(8));
      heading.setAccessibilityHeading(true);
      equal(head, heading);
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
    if (!title.equals("נגן מוזיקה") && !title.equals("השוואת שמע")) deck.attach(root); else deck.mini = null;
    String[] tabs = {"בית", "ספרייה", "כפילויות", "הגדרות"};
    Action[] dest = {this::dashboard, this::libraryPage, this::groupsPage, this::settings};
    for (int i = 0; i < tabs.length; i++) {
      int index = i, col = i == active ? MINT : SOFT;
      TextView tab = text(tabs[i], 13, col, medium);
      tab.setSelected(i == active);
      tab.setPadding(0, dp(6), 0, dp(4));
      tab.setCompoundDrawables(
          null, new Symbol(new int[] {0, 2, 3, 5}[i], col, dp(23)), null, null);
      tab.setCompoundDrawablePadding(dp(3));
      tab.setBackground(surface(i == active ? 0xff25443f : 0x00000000));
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
    nav.setVisibility(active < 0 ? View.GONE : View.VISIBLE);
    setContentView(root);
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
        p.setColor(0xff101b20);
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
    if (v.equals("external_primary") || v.equals("primary")) return "אחסון פנימי";
    for (android.os.storage.StorageVolume volume :
        getSystemService(android.os.storage.StorageManager.class).getStorageVolumes()) {
      if (v.equalsIgnoreCase(volume.getUuid())) return volume.getDescription(this);
    }
    return v;
  }

  String location(String path) {
    return path.replace("com.android.externalstorage.documents/", "")
        .replace("primary:", "אחסון פנימי / ")
        .replace("external_primary/", "אחסון פנימי / ");
  }

  String method(String en) {
    switch (en) {
      case "שמע":
        return "תוכן MP3 זהה לפי חתימה";
      case "קובץ":
        return "חתימת קובץ זהה";
      case "קטלוג":
        return "כללי קיבוץ לקטלוג";
      case "מכשיר":
        return "זיהוי לפי כללי ההורדה המקוריים";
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
  boolean wizardVisible;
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
    TextView subtitle = label("ניהול מוזיקה ואיתור כפילויות", 17, SOFT);
    subtitle.setGravity(Gravity.CENTER);
    subtitle.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);

    LinearLayout hero = row();
    hero.setPadding(dp(16), dp(18), dp(12), dp(18));
    GradientDrawable g = new GradientDrawable(
        GradientDrawable.Orientation.TL_BR, new int[] {0xff21463e, 0xff1c3335});
    g.setCornerRadius(dp(20));
    hero.setBackground(g);
    LinearLayout copy = row();
    copy.setOrientation(LinearLayout.VERTICAL);
    TextView title = text("מציאת כפילויות", 23, INK, bold);
    TextView intro = text("בדקו אילו שירים מופיעים יותר מפעם אחת ובחרו מה לשמור.", 15, SOFT, regular);
    for (TextView v : new TextView[] {title, intro}) {
      v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
      v.setGravity(Gravity.START);
      copy.addView(v, -1, -2);
    }
    equal(hero, copy);
    hero.addView(vinyl(), dp(86), dp(86));
    add(hero);
    primary(busy ? "מעקב אחר ההתקדמות" : "סריקת כפילויות חדשה", this::fresh);
    if (r != 0) {
      h("הסריקה האחרונה");
      note(date(r) + " · " + run("state"));
      totals();
      actionRow("לכל הכפילויות", "השוואת העותקים ובחירה מה לשמור", () -> go(this::groupsPage));
      if (!busy) actionRow("סריקה חוזרת", "בדיוק באותם מיקומים", () -> repeat(run("config")));
    }
    TextView count = label("המוזיקה שלי · טוען…", 15, SOFT);
    Browser.io.execute(() -> {
      try (Cursor c = l.query("SELECT count(*),sum(bytes) FROM collection JOIN files ON id=f WHERE removed=0")) {
        c.moveToFirst();
        String value = c.getLong(0) == 0 ? "עדיין לא נוספו שירים"
            : c.getLong(0) + " שירים · " + size(c.getLong(1));
        ui.post(() -> count.setText("המוזיקה שלי · " + value));
      } catch (Exception e) {
        ui.post(() -> count.setText("לא ניתן לטעון את הספרייה"));
      }
    });
    compactActions("עיון בשירים", () -> go(this::libraryPage), "מיקומי המוזיקה", this::editLibrary);
    if (r != 0) actionRow("היסטוריית סריקות", "", () -> go(this::history));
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
    confirm("סריקה חוזרת באותם מיקומים", Scope.places(config), () -> start(config));
  }

  void lab() {
    screen("כלי בדיקה מתקדמים");
    Cases.menu(this);
    button(
        "סריקה חדשה ובחירת מנגנון",
        () -> {
          fresh();
          if (!busy) go(wizard::options);
        });
    technical("גרסת המנוע והמילון", VERSION);
    if (r == 0) {
      note("לאחר סריקה יופיעו כאן כלי ההשוואה והדוחות.");
      return;
    }
    actionRow(
        "השוואת תוצאות שיטות הזיהוי", "לראות אילו זוגות נמצאו רק בשיטה אחת או בשתיהן",
        () -> {
          offset = 0;
          go(this::compareEngines);
        });
    actionRow(
        "תוצאות לפי שיטת זיהוי", "הקבוצות המקוריות לפני איחוד והצגה",
        () -> {
          offset = 0;
          go(this::rawGroups);
        });
    actionRow("בדיקת כללים חלופיים", "ניסוי בלבד; אינו משנה את מנגנוני הזיהוי הרגילים", () -> go(this::experiments));
    actionRow("דוחות והורדת נתוני בדיקה", "נתוני הסריקה, זמנים וקובצי CSV או JSON", () -> go(this::reports));
    button(
        "איפוס תצורות ניסוי",
        () ->
            confirm(
                "איפוס ניסויים", "הדוחות הקודמים יישמרו.", () -> l.sql("DELETE FROM experiments")));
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
    h("הספרייה והקבצים");
    actionRow("ניהול מיקומי הספרייה", "בחירת מקורות לשירים שמוצגים בספרייה", this::editLibrary);
    actionRow("היסטוריית סריקות", "בדיקות קודמות וסריקה חוזרת", () -> go(this::history));
    actionRow("גיבוי ושחזור", "גיבוי הגדרות והחלטות", () -> go(() -> Backup.page(this)));
    h("כלים למפתחים ולבדיקת הזיהוי");
    actionRow("כלי בדיקה מתקדמים", "לבדיקת הדיוק של השיטות המקוריות בלבד", () -> go(this::lab));
    note("Music Clean 0.4.0 · תצוגת ניסיון");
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
    long ignored = l.count("ignored");
    if (ignored > 0) actionRow("קבצים מוחרגים", ignored + " קבצים לא ייכללו בסריקות", () -> go(this::ignoredPage));
  }

  void ignoredPage() {
    screen("קבצים מוחרגים");
    note("לחצו על קובץ להחזרתו לסריקות עתידיות.");
    try (Cursor c = l.query("SELECT k FROM ignored ORDER BY k")) {
      if (c.getCount() == 0) note("אין קבצים מוחרגים");
      while (c.moveToNext()) {
        String k = c.getString(0);
        actionRow(location(k), "החזרה לסריקות", () -> confirm("החזרה לסריקות", location(k), () -> {
          l.sql("DELETE FROM ignored WHERE k=?", k);
          refresh();
        }));
      }
    }
  }

  String permission() {
    return Build.VERSION.SDK_INT >= 33
        ? "android.permission.READ_MEDIA_AUDIO"
        : "android.permission.READ_EXTERNAL_STORAGE";
  }

  ScanWizard permissionWizard;
  boolean permissionAll;
  ScanWizard pickerWizard;
  void allVolumes(ScanWizard target) {
    requestVolumes(target, true);
  }

  void volumes() {
    requestVolumes(wizard, false);
  }

  void requestVolumes(ScanWizard target, boolean all) {
    if (target == null) return;
    if (checkSelfPermission(permission()) != 0) {
      permissionWizard = target;
      permissionAll = all;
      requestPermissions(new String[] {permission()}, 8);
      return;
    }
    List<String> v = new ArrayList<>(MediaStore.getExternalVolumeNames(this));
    Collections.sort(v);
    if (v.isEmpty()) {
      toast("לא נמצא כונן זמין. אפשר לבחור תיקייה דרך בורר המערכת.");
      return;
    }
    if (all) {
      target.scope.entries.clear();
      target.wholeDevice = false;
      for (String name : v) target.add("media:" + name);
      target.wholeDevice = true;
      refresh();
      return;
    }
    choose("בחירת כונן", v.stream().map(this::volumeName).toArray(String[]::new), i -> {
      target.add("media:" + v.get(i));
      refresh();
    });
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] g) {
    super.onRequestPermissionsResult(code, p, g);
    if (code != 8) return;
    ScanWizard target = permissionWizard;
    permissionWizard = null;
    if (checkSelfPermission(permission()) == 0 && target == wizard && wizardVisible)
      requestVolumes(target, permissionAll);
    else if (checkSelfPermission(permission()) != 0) toast("לא ניתנה הרשאת קריאה. ניתן לבחור תיקיות באופן ידני.");
  }

  void pick(int code) {
    if (code == 1 || code == 2) pickerWizard = wizard;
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
    if (result != RESULT_OK || data == null) {
      if (code == 1 || code == 2) pickerWizard = null;
      return;
    }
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
          if (code != 1 && code != 2) return;
          ScanWizard target = pickerWizard;
          pickerWizard = null;
          if (target == null || target != wizard || !wizardVisible) return;
          ClipData clip = data.getClipData();
          for (int i = 0; i < (clip == null ? 1 : clip.getItemCount()); i++) {
            Uri u = clip == null ? data.getData() : clip.getItemAt(i).getUri();
            if (u == null) continue;
            try {
              getContentResolver().takePersistableUriPermission(u, data.getFlags() & 3);
            } catch (SecurityException e) {
              toast("הרשאה זמנית בלבד");
            }
            if (u != null) target.add(u.toString());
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
    TextView t = label(progress, 19, INK);
    ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    bar.setIndeterminate(true);
    add(bar);
    Button pause = button(paused ? "המשך סריקה" : "השהיית הסריקה", () -> paused = !paused);
    actionRow("חזרה למסך הבית", "הסריקה תמשיך ברקע", this::home);
    h("מיקומים שנבדקים");
    if (l.runningConfig != null) note(Scope.places(l.runningConfig));
    button(
        "ביטול",
        () -> {
          confirm("ביטול הסריקה", "הסריקה תיעצר. לא יימחקו קבצים.", () -> {
            stop = true;
            paused = false;
          });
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
        actionRow(
            date(id), c.getString(1) + " · " + l.count("files WHERE r=" + id) + " קבצים",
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
    "שם השיר",
    "שם האמן",
    "אלבום",
    "תאריך שינוי",
    "משך",
    "נפח",
    "איכות שמע (קצב סיביות)",
    "פורמט",
    "תיקייה",
    "אחסון",
    "שיטת זיהוי",
    "תקלות",
    "תאריך יצירה"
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
    screen("סינון נוסף");
    note("השאירו שדות ריקים אם אין צורך להגביל את התוצאות.");
    h("פרטי הקבצים");
    EditText f = field("סוג קובץ (למשל MP3)", format),
        d = field("שם תיקייה", folder),
        v = field("שם כונן", volume),
        m = field("שיטת זיהוי מקורית (מתקדם)", engine);
    String[] fields = {"bytes", "duration", "bitrate", "modified"},
        names = {"גודל הקובץ (MB)", "משך השיר (שניות)", "קצב סיביות (kbps)", "תאריך שינוי (YYYY-MM-DD)"};
    EditText[] inputs = new EditText[8];
    h("טווחים");
    for (int i = 0; i < 4; i++) {
      label(names[i], 15, INK);
      LinearLayout line=row();
      for(int j=0;j<2;j++) {
        EditText e=inputs[i*2+j]=field(j==0?"מ־":"עד","");
        page.removeView(e);
        if(i<3) e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        equal(line,e);
      }
      add(line);
    }
    primary(
        "הצגת השירים לפי הסינון",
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
                    : Math.multiplyExact(Long.parseLong(value), i < 2 ? 1_000_000L : 1000L);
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
    button("פעולות עבור " + picks.size() + " קבצים שנבחרו", () -> go(this::management));
    if (picks.size() >= 2) button("השוואת הקבצים שנבחרו", () -> go(() -> compare(new ArrayList<>(picks))));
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
      note(s(c, "name") + "\n" + time(num(c, "duration")) + " · " + size(num(c, "bytes"))
          + " · " + s(c, "format") + "\n" + location(s(c, "folder")));
      if (num(c, "role") == 1) label("קובץ מוגן ממחיקה", 17, MINT);
      String metadata = describe(c);
      String hashes = u + "\nSHA-256\n" + s(c, "full") + "\nחתימת שמע\n" + s(c, "audio");
      String matches = s(c, "matches");
      String k = s(c, "k");
      if (num(c, "removed") == 1) {
        note("הוסר");
        return;
      }
      primary("▶   נגן", () -> deck.start(Collections.singletonList(id), 0, false));
      if (num(c, "role") == 0) actionRow("מחיקת קובץ", "בדיקת הרשאות ואישור לפני המחיקה", () -> {
        picks.clear();
        picks.add(id);
        go(this::management);
      });
      button(
          picks.contains(id) ? "ביטול בחירה" : "בחירה להשוואה או לניהול",
          () -> {
            if (!picks.add(id)) picks.remove(id);
            refresh();
          });
      selection();
      actionRow("כל פרטי הקובץ", "תגיות, תאריכים ואיכות", () -> go(() -> {
        screen("מידע נוסף על הקובץ");
        note(metadata);
        technical("שיטות זיהוי שמצאו את הקובץ", matches);
        technical("כתובת הקובץ וחתימות התוכן", hashes);
      }));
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
            toast("הקובץ לא ייכלל בסריקות עתידיות");
          });
    }
  }

  void rawGroups() {
    screen("תוצאות לפי שיטת זיהוי");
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
    String extendedLinks = "";
    if (ids.size() < 2) {
      note("הקבוצה כבר אינה זמינה");
      return;
    }
    if (unified) {
      int level = Integer.parseInt(l.one("SELECT level FROM summary WHERE r=" + r + " AND g=?", g));
      label(Browser.reason(level), 21, level == 0 ? MINT : 0xffffcf91).setTypeface(bold);
      note(
          level == 0
              ? "כל הקבצים הושוו במלואם ונמצאו זהים."
              : level == 1
                  ? "חתימות השמע זהות. פרטי הקובץ עשויים להיות שונים."
                  : "יש דמיון בין פרטי השירים. האזינו לפני שמחליטים אם זו אותה הקלטה.");
      why =
          l.one(
              "WITH members AS (SELECT f FROM bundles WHERE r="
                  + r
                  + " AND g=?) SELECT group_concat(DISTINCT engine||' · '||reason) FROM groupset"
                  + " WHERE r="
                  + r
                  + " AND f IN members AND (engine,g) IN (SELECT engine,g FROM groupset WHERE r="
                  + r
                  + " AND f IN members GROUP BY engine,g HAVING count(*)>=2)",
              g);
      extendedLinks =
          l.one(
              "WITH members AS (SELECT f FROM bundles WHERE r="
                  + r
                  + " AND g=?) SELECT group_concat(DISTINCT kind||' · '||reason) FROM evidence"
                  + " WHERE r="
                  + r
                  + " AND a IN members AND b IN members AND kind IN ('פרטים','צליל')",
              g);

    } else if (en.equals("קטלוג"))
      note("כללי הקטלוג קיבצו את השירים לפי פרטיהם. האזינו כדי לבדוק אם זו באמת אותה הקלטה.");
    else if (en.equals("מכשיר"))
      note(
          why.startsWith("תוכן")
              ? "האפליקציה מצאה התאמה לפי חתימות התוכן."
              : why.startsWith("אקוסטי")
                  ? "האפליקציה זיהתה דמיון בצליל."
                  : "האפליקציה מצאה התאמה לפי פרטי השירים.");
    else note(why.contains("כל הבתים") ? "הקבצים הושוו במלואם וכל הבתים זהים." : "הקבצים נמצאו לפי חתימות התוכן. ראו פרטים נוספים בתחתית המסך.");

    
    compactActions("השוואת פרטים", () -> go(() -> compare(ids)), "השוואת שמע", () -> go(() -> play(ids)));
    h(ids.size() + " עותקים להשוואה");
    note("ההמלצה לשמירה מבוססת על פורמט, איכות, פרטי שיר והעדפת אחסון. אפשר לבחור כל עותק אחר.");
    selection();
    for (long id : ids) {
      try (Cursor c = l.query(listQuery() + " AND id=" + id)) {
        if (!c.moveToFirst()) continue;
        actionRow((id == keep ? "מומלץ לשמור · " : "") + s(c, "name"),
            time(num(c, "duration")) + " · " + size(num(c, "bytes")) + " · " + s(c, "format")
                + "\n" + location(s(c, "folder")), () -> go(() -> file(id)));
        final boolean removable = num(c, "role") == 0 && num(c, "removed") == 0;
        compactActions("▶ האזנה", () -> deck.start(ids, ids.indexOf(id), true),
            removable ? "מחיקה…" : "פרטי הקובץ", () -> {
              if (!removable) { go(() -> file(id)); return; }
              picks.clear();
              picks.add(id);
              go(this::management);
            });
        actionRow(
            "לשמור את העותק הזה", "בדקו את העותקים האחרים לפני מחיקה",
            () -> {
              picks.clear();
              for (long x : ids)
                if (x != id && l.count("files WHERE id=" + x + " AND role=0 AND removed=0") == 1)
                  picks.add(x);
              go(this::management);
            });
      }
    }
    h("בדיקה נוספת");
    actionRow("הזיהוי אינו נכון", "סימון הקבצים כגרסאות שונות",
        () -> confirm("הפרדת קבצים", "כל הזוגות בקבוצה יסומנו כשונים.", () -> review(ids, 1)));
    if (!why.isEmpty()) technical("פרטי הזיהוי המקוריים", why);
    if (!extendedLinks.isEmpty()) technical("התאמות בבדיקה המורחבת", extendedLinks);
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

  void comparisonField(String label, String left, String right) {
    TextView caption = label(label, 13, SOFT);
    caption.setPadding(dp(4), dp(4), dp(4), 0);
    LinearLayout line = row();
    for (String v : new String[] {left, right}) {
      TextView t = text(v == null || v.isEmpty() ? "לא ידוע" : v, 14, INK, medium);
      t.setPadding(dp(9), dp(9), dp(9), dp(9));
      t.setBackground(bg(0xff192a30));
      equal(line, t);
    }
    add(line);
  }

  void compare(List<Long> ids) {
    screen("השוואת עותקים");
    primary("האזנה והשוואה בין העותקים", () -> go(() -> play(ids)));
    actionRow("האם זו אותה הקלטה?", "שמירת החלטה לאחר האזנה", () -> choose("החלטה לגבי הקבצים", new String[]{"הזיהוי נכון – כפילות","הזיהוי שגוי – לא כפילות","עדיין לא החלטתי","גרסאות שונות של השיר","הקבצים זהים לחלוטין","אותה הקלטה","רק פרטי השיר דומים"}, i -> review(ids, i)));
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
    button(
        "ייצוא מקרה בדיקה",
        () ->
            confirm(
                "ייצוא פרטים",
                "הקובץ כולל שמות, מיקומים והחלטות אישיות.",
                () -> Cases.export(this, ids)));

      return;
    }
    for (int i = 0; i < ids.size(); i++)
      for (int j = 0; j < i; j++) {
        long a = ids.get(i), b = ids.get(j);
        try (Cursor x = l.query("SELECT * FROM files WHERE id=" + a);
            Cursor y = l.query("SELECT * FROM files WHERE id=" + b)) {
          if (!x.moveToFirst() || !y.moveToFirst()) continue;
          Song u = song(x), v = song(y);
          var p = CatalogAnalysis.profile(u);
          var q = CatalogAnalysis.profile(v);
          h("פרטי שני העותקים");
          comparisonField("שם קובץ", u.fileName, v.fileName);
          comparisonField("שם שיר", u.title, v.title);
          comparisonField("אמן", u.artist, v.artist);
          comparisonField("משך", time(u.durationMs), time(v.durationMs));
          comparisonField("גודל", size(u.size), size(v.size));
          comparisonField("תיקייה", location(s(x,"folder")), location(s(y,"folder")));
          technical("תוצאות מקור והחלטות שמורות", common(a,b) + "\n" + decision(a,b));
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
          
          var result = MusicIdentity.compare(p, q);
          h("מה משותף לשני הקבצים?");
          Set<String> titles = new LinkedHashSet<>(CatalogDuplicateMatch.titleKeys(u, p)),
              artists = new LinkedHashSet<>(CatalogDuplicateMatch.artistKeys(u, p));
          titles.retainAll(CatalogDuplicateMatch.titleKeys(v, q));
          artists.retainAll(CatalogDuplicateMatch.artistKeys(v, q));
          note("שם השיר: " + (titles.isEmpty() ? "לא נמצאה התאמה בפרטים" : "נמצאה התאמה בפרטים")
              + "\nשם האמן: " + (artists.isEmpty() ? "לא נמצאה התאמה בפרטים" : "נמצאה התאמה בפרטים"));
          technical("מפתחות השוואה", "כותרת · " + titles + "\nאמן · " + artists);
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
            label("חתימת הקובץ המלא זהה", 17, MINT);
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
    h("כלי בדיקה נוספים");
    button(
        "ייצוא מקרה בדיקה",
        () ->
            confirm(
                "ייצוא פרטים",
                "הקובץ כולל שמות, מיקומים והחלטות אישיות.",
                () -> Cases.export(this, ids)));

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
    screen("השוואת שיטות זיהוי");
    String cfg = run("config");
    if (!cfg.contains("\"mode\":2") && !cfg.contains("\"mode\":3")) {
      note("כדי להשוות בין השיטות יש לבצע קודם בדיקה מקיפה.");
      return;
    }
    note("כללי מניעת ההורדות מחפשים התאמה ראשונה. כללי הקטלוג מקבצים שירים דומים. כאן אפשר לראות היכן התוצאות שונות.");
    try (Cursor c = l.query(pairs())) {
      while (c.moveToNext() && c.getPosition() < 35) {
        long a = c.getLong(0), b = c.getLong(1);
        String e = c.getString(2);
        boolean d = e.contains("מכשיר"), k = e.contains("קטלוג");
        if (!d && !k) continue;
        button(
            (d && k
                    ? "שתי השיטות מצאו התאמה"
                    : d ? "נמצא רק לפי כללי ההורדות" : "נמצא רק לפי כללי הקטלוג")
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
    screen("בדיקה לפני מחיקה");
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
        button(
            s(c, "name")
                + " · "
                + (valid ? "הסרה מהבחירה" : "מוגן או חסרה הרשאה · הסרה מהבחירה")
                + "\n"
                + location(s(c, "k")),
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
      note("אחד הקבצים סומן בעבר כגרסה שונה. לא ניתן למחוק אותו ככפילות ללא שינוי ההחלטה.");
      ok = false;
    }
    if (l.count(
            "(SELECT engine,g FROM groupset JOIN files ON f=id WHERE groupset.r="
                + managementRun
                + " GROUP BY engine,g HAVING sum(f IN "
                + ids
                + ")>0 AND sum(f NOT IN "
                + ids
                + " AND removed=0)=0)")
        > 0) {
      note("לא ניתן למחוק את כל העותקים. יש להשאיר לפחות אחד בכל קבוצת כפילויות.");
      ok = false;
    }
    note(
        "נבחרו "
            + picks.size()
            + " קבצים. אפשר לפנות עד "
            + size(sum)
            + ". בשלב זה לא בוצעה מחיקה.");
    if (!ok) {
      note("לא ניתן לבצע מחיקה כרגע. בדקו שהסריקה הסתיימה, שיש גישה לקבצים ושאינם מוגנים.");
      return;
    }
    button("בדיקת בטיחות ללא מחיקה", () -> preflight(null, true));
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
      note("הסריקה הזו בדקה זהות קבצים ותוכן MP3 בלבד, ולכן אין בה תוצאות לזיהוי לפי פרטי השירים.");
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
      h(method(en));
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
    screen("דוחות הסריקה");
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
        actionRow(method(c.getString(0)), c.getLong(1) + " קבוצות · " + c.getLong(2) + " עותקים נוספים", () -> {offset=0;go(this::rawGroups);});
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

