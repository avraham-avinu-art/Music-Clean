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
    label(s, 21, INK).setTypeface(Typeface.DEFAULT_BOLD);
  }

  Button button(String s, Action a) {
    Button b = new Button(this);
    b.setText(s);
    b.setTextSize(16);
    b.setAllCaps(false);
    b.setTextColor(INK);
    b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    b.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
    b.setBackground(bg(PANEL));
    b.setPadding(dp(16), dp(13), dp(16), dp(13));
    b.setMinHeight(dp(50));
    b.setOnFocusChangeListener((v, f) -> v.setBackground(bg(f ? 0xff31566c : PANEL)));
    b.setOnClickListener(v -> safely(a));
    add(b);
    return b;
  }

  void primary(String s, Action a) {
    Button b = button(s, a);
    b.setTextColor(0xff092529);
    b.setTypeface(Typeface.DEFAULT_BOLD);
    b.setBackground(bg(MINT));
    b.setOnFocusChangeListener((v, f) -> v.setBackground(bg(f ? INK : MINT)));
  }

  EditText field(String hint, String value) {
    EditText e = new EditText(this);
    e.setHint(hint);
    e.setText(value);
    e.setSingleLine();
    e.setMinHeight(dp(52));
    e.setContentDescription(hint);
    add(e);
    return e;
  }

  void screen(String title) {
    release();
    generation++;
    ScrollView scroll = new ScrollView(this);
    scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    int pad = Math.max(dp(16), (getResources().getDisplayMetrics().widthPixels - dp(740)) / 2);
    page.setPadding(pad, dp(14), pad, dp(36));
    scroll.addView(page);
    scroll.setOnApplyWindowInsetsListener(
        (v, i) -> {
          Insets x =
              i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(x.left, x.top, x.right, x.bottom);
          return i;
        });
    setContentView(scroll);
    if (!stack.isEmpty()) button("→   חזרה     /     Music Clean", this::onBackPressed);
    TextView t = label(title, 29, INK);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setAccessibilityHeading(true);
    if (stack.isEmpty()) {
      DrawableLogo.attach(
          t,
          getDrawable(getResources().getIdentifier("logo", "drawable", getPackageName())),
          dp(58));
    }
  }

  static class DrawableLogo {
    static void attach(TextView t, android.graphics.drawable.Drawable d, int px) {
      d.setBounds(0, 0, px, px);
      t.setCompoundDrawablesRelative(d, null, null, null);
      t.setCompoundDrawablePadding(px / 4);
    }
  }

  void choose(String title, String[] values, java.util.function.IntConsumer cb) {
    new AlertDialog.Builder(this).setTitle(title).setItems(values, (d, i) -> cb.accept(i)).show();
  }

  void confirm(String title, String msg, Action a) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(msg)
        .setNegativeButton("ביטול", null)
        .setPositiveButton("אישור", (d, i) -> safely(a))
        .show();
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

  void dashboard() {
    screen("Music Clean");
    note("ניהול קבצים מוזיקה וזיהוי כפילויות חכם");
    if (busy) primary("למעקב · " + progress, () -> go(this::status));
    else primary("＋   סריקה חדשה", () -> go(this::locations));
    if (r != 0) {
      note(date(r) + "   ·   " + run("state"));
      label(
          stats("count(*)")
              + " קבצים   ·   "
              + size(Long.parseLong(stats("coalesce(sum(bytes),0)"))),
          24,
          MINT);
      note(
          stats("count(distinct folder)")
              + " תיקיות   /   "
              + stats("count(distinct volume)")
              + " אמצעי אחסון");
      long n = l.count("(" + groups() + ")");
      button(
          "קבוצות לבדיקה   ·   " + n,
          () -> {
            offset = 0;
            go(this::groupsPage);
          });
      note("קבוצות ממנועים שונים עשויות לחפוף. אומדן פינוי יוצג לאחר בחירה.");
      if (!busy) button("רענון זמינות וסריקה חוזרת", () -> start(run("config")));
      button(
          "ספריית הקבצים",
          () -> {
            offset = 0;
            go(this::files);
          });
      button("השוואת מנגנונים", () -> go(this::compareEngines));
      button("דוחות וסטטיסטיקות", () -> go(this::reports));
      button("מעבדת ניסויים", () -> go(this::experiments));
    } else note("בחרו תיקיות או קובצי שמע. כל הבדיקות מתבצעות במכשיר. אין מחיקה אוטומטית.");
    button("היסטוריית סריקות", () -> go(this::history));
    button("הגדרות וגרסת מנוע", () -> go(this::settings));
  }

  void settings() {
    screen("הגדרות");
    note("גרסת בדיקה 0.1.0 · Android 11 ומעלה\nמקור ומילון\n" + VERSION);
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
        v.toArray(new String[0]),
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
    note(
        "לגישה לכרטיס SD או לכונן USB בחרו תיקייה בחלון המערכת. ניתן לשלב מדיה עם תיקיות מקומיות של"
            + " ספק האחסון המובנה.");
    button("＋   תיקייה", () -> pick(1));
    button("＋   קובצי שמע", () -> pick(2));
    button("＋   כל המדיה או כונן", this::volumes);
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
                + (deep == 1 ? "  ·  כולל משנה" : "")
                + "\n"
                + Uri.decode(uri),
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
        "זיהוי · " + modes[mode],
        () ->
            choose(
                "מנגנון",
                modes,
                i -> {
                  mode = i;
                  refresh();
                }));
    button(
        "השוואה · " + policies[policy],
        () ->
            choose(
                "היקף",
                policies,
                i -> {
                  policy = i;
                  refresh();
                }));
    note(
        "ללא מזהי ספק, תאריכי פרסום, החלטות קטלוג ועוגנים. המכשיר מחזיר התאמה ראשונה לפי סדר"
            + " הסריקה. במצב תוכן נבדקות חתימות בלבד. ניסויים זמינים אחרי סריקה.");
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
          l.prefs.edit().putInt("mode", mode).putInt("policy", policy).apply();
          start(
              new JSONObject()
                  .put("roots", l.roots())
                  .put("mode", mode)
                  .put("policy", policy)
                  .toString());
        });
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
    r = System.currentTimeMillis();
    l.start(r, config);
    go(this::status);
  }

  void status() {
    screen("התקדמות הסריקה");
    int token = generation;
    TextView t = label(progress, 19, MINT);
    ProgressBar bar = new ProgressBar(this);
    add(bar);
    button("השהיה או המשך", () -> paused = !paused);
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
            t.setText((paused ? "מושהה · " : "") + progress);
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
        + s(c, "volume")
        + " · "
        + s(c, "folder")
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
      note(describe(c) + "\n" + u + "\n" + s(c, "matches"));
      if (num(c, "role") == 1) label("תיקיית ייחוס מוגנת", 17, MINT);
      note("SHA-256\n" + s(c, "full") + "\nחתימת שמע\n" + s(c, "audio"));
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
        "מכשיר · ההתאמה הראשונה לכל קובץ. קטלוג · קבוצות מקור. תוצאת אימות הבתים מוצגת בפרטי קבוצת"
            + " קובץ.");
    selection();
    try (Cursor c = l.query(groups() + " ORDER BY n DESC,song LIMIT 36 OFFSET " + offset)) {
      while (c.moveToNext() && c.getPosition() < 35) {
        String en = s(c, "engine"), g = s(c, "g");
        button(
            s(c, "song")
                + " · "
                + s(c, "artist")
                + "\n"
                + en
                + "    "
                + s(c, "n")
                + " קבצים    "
                + size(num(c, "total")),
            () -> go(() -> groupPage(en, g)));
      }
      if (c.getCount() == 0) note("אין קבוצות בעמוד זה");
      pages(c.getCount());
    }
  }

  void groupPage(String en, String g) {
    screen("קבוצה · " + en);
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
    note(l.one("SELECT reason FROM groupset WHERE r=" + r + " AND engine=? AND g=?", en, g));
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
    button("תיעוד החלטה לכל הזוגות", () -> choose("אימות ידני", verdicts, i -> review(ids, i)));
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
    note("אבחון זוגי ישיר מוצג בנפרד מתוצאת הסריקה. אין נתוני פרסום או מקור ציבורי.");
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
          note(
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
          note("מועמדים משותפים לפי מפתחות הקטלוג");
          Set<String> titles = new LinkedHashSet<>(CatalogDuplicateMatch.titleKeys(u, p)),
              artists = new LinkedHashSet<>(CatalogDuplicateMatch.artistKeys(u, p));
          titles.retainAll(CatalogDuplicateMatch.titleKeys(v, q));
          artists.retainAll(CatalogDuplicateMatch.artistKeys(v, q));
          note("כותרת · " + titles + "\nאמן · " + artists);
          note(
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
              "בדיקת בתים וחתימה אקוסטית",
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
        + " GROUP BY x.f,y.f";
  }

  void compareEngines() {
    screen("השוואת מנגנונים");
    String cfg = run("config");
    if (!cfg.contains("\"mode\":2") && !cfg.contains("\"mode\":3")) {
      note("נדרשת סריקה משולבת או השוואת מנגנונים");
      return;
    }
    note("פער בשיוך אינו בהכרח פסילה. המכשיר עוצר בהתאמה הראשונה.");
    try (Cursor c = l.query(pairs())) {
      while (c.moveToNext()) {
        long a = c.getLong(0), b = c.getLong(1);
        String e = c.getString(2);
        boolean d = e.contains("מכשיר"), k = e.contains("קטלוג");
        if (!d && !k) continue;
        button(
            (d && k ? "הסכמה" : "מחלוקת")
                + " · "
                + e
                + "\n"
                + l.one("SELECT name FROM files WHERE id=" + a)
                + " / "
                + l.one("SELECT name FROM files WHERE id=" + b),
            () -> go(() -> compare(Arrays.asList(a, b))));
      }
    }
  }

  String selected(List<Long> ids) {
    StringJoiner j = new StringJoiner(",", "(", ")");
    for (long id : ids) j.add("" + id);
    return j.toString();
  }

  boolean allowed(Cursor c) throws Exception {
    Uri u = Uri.parse(s(c, "uri"));
    String k = key(u);
    if (!"com.android.externalstorage.documents".equals(u.getAuthority())
        || num(c, "role") != 0
        || num(c, "removed") != 0
        || s(c, "full").isEmpty()) return false;
    if (!k.equals(s(c, "k"))
        || k.contains("/../")
        || checkUriPermission(u, android.os.Process.myPid(), android.os.Process.myUid(), 3) != 0)
      return false;
    try (Cursor roots = l.query("SELECT uri FROM roots WHERE role<>0")) {
      while (roots.moveToNext()) if (under(k, key(Uri.parse(roots.getString(0))))) return false;
    }
    try (Cursor a =
        getContentResolver()
            .query(
                u,
                new String[] {"flags", "_display_name", "_size", "last_modified"},
                null,
                null,
                null)) {
      return a != null
          && a.moveToFirst()
          && (a.getInt(0) & DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
          && s(c, "name").equals(a.getString(1))
          && a.getLong(2) == num(c, "bytes")
          && a.getLong(3) == num(c, "modified");
    }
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
    boolean ok = !busy && run("state").startsWith("הסתיימה");
    long sum = 0;
    for (long id : picks) {
      try (Cursor c = l.query("SELECT * FROM files WHERE id=" + id)) {
        if (!c.moveToFirst()) {
          ok = false;
          continue;
        }
        boolean valid = allowed(c);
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
    note("הדמיה בלבד · " + picks.size() + " קבצים · עד " + size(sum) + " ללא שינוי");
    if (!ok) {
      note(
          "ניהול דורש סריקה שהסתיימה ומסמכים מקומיים עם הרשאת מחיקה תקפה. מדיה משותפת לקריאה"
              + " בלבד.");
      return;
    }
    button("העברה לתיקייה אחרת", () -> pick(9));
    button("מחיקה לצמיתות", () -> manage(null)).setTextColor(0xffff9999);
  }

  void manage(Uri destination) {
    List<Long> ids = new ArrayList<>(picks);
    StringBuilder message = new StringBuilder("אין אפשרות ביטול. כל קובץ ייבדק מחדש.\n");
    for (long id : ids) message.append(l.one("SELECT uri FROM files WHERE id=" + id)).append("\n");
    long scan = r;
    confirm(
        destination == null ? "מחיקה לצמיתות" : "העברה אל " + Uri.decode(destination.toString()),
        message.toString(),
        () -> {
          if (busy || scan != r || ids.isEmpty()) return;
          busy = true;
          stop = false;
          progress = "אימות קבצים";
          worker.execute(
              () -> {
                int done = 0;
                try {
                  for (long id : ids) {
                    try (Cursor c =
                        l.query("SELECT * FROM files WHERE id=" + id + " AND r=" + scan)) {
                      if (!c.moveToFirst() || !allowed(c))
                        throw new IOException("אין הרשאה או שהקובץ השתנה");
                      Uri u = Uri.parse(s(c, "uri"));
                      String hash = s(c, "full");
                      if (!hash.equals(l.digest(u).fullSha256))
                        throw new IOException("התוכן השתנה");
                      String selection = selected(ids);
                      try (Cursor groups = l.query("SELECT engine,g FROM groupset WHERE f=" + id)) {
                        while (groups.moveToNext()) {
                          boolean keep = false;
                          try (Cursor other =
                              l.query(
                                  "SELECT * FROM files WHERE removed=0 AND id NOT IN "
                                      + selection
                                      + " AND id IN (SELECT f FROM groupset WHERE r="
                                      + scan
                                      + " AND engine=? AND g=?)",
                                  groups.getString(0),
                                  groups.getString(1))) {
                            while (other.moveToNext()) {
                              if (l.digest(Uri.parse(s(other, "uri")))
                                  .fullSha256
                                  .equals(s(other, "full"))) {
                                keep = true;
                                break;
                              }
                            }
                          }
                          if (!keep) throw new IOException("אין עותק זמין לשמירה");
                        }
                      }
                      if (destination != null) {
                        DocumentFile target = DocumentFile.fromTreeUri(this, destination);
                        if (target == null
                            || !target.canWrite()
                            || target.findFile(s(c, "name")) != null)
                          throw new IOException("יעד לא פנוי");
                        DocumentFile created =
                            target.createFile(getContentResolver().getType(u), s(c, "name"));
                        if (created == null) throw new IOException("יצירת עותק נכשלה");
                        try (InputStream in = getContentResolver().openInputStream(u);
                            OutputStream out =
                                getContentResolver().openOutputStream(created.getUri())) {
                          byte[] buffer = new byte[65536];
                          for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
                        }
                        if (!hash.equals(l.digest(created.getUri()).fullSha256))
                          throw new IOException("העותק לא אומת");
                      }
                      if (stop
                          || !allowed(c)
                          || !hash.equals(l.digest(u).fullSha256)
                          || !DocumentsContract.deleteDocument(getContentResolver(), u))
                        throw new IOException("המחיקה לא אושרה");
                      l.sql("UPDATE files SET removed=1 WHERE k=? AND full=?", s(c, "k"), hash);
                      l.sql(
                          "INSERT INTO events VALUES(?,?,?)",
                          scan,
                          destination == null ? "מחיקה" : "העברה",
                          u.toString());
                      done++;
                    } catch (Exception e) {
                      l.sql("INSERT INTO events VALUES(?,?,?)", scan, "תקלה", id + " " + e);
                    }
                  }
                } finally {
                  busy = false;
                  int n = done;
                  ui.post(
                      () -> {
                        picks.clear();
                        toast("בוצעו " + n + " מתוך " + ids.size() + " · פרטים בדוח");
                        home();
                      });
                }
              });
        });
  }

  void experiments() {
    screen("מעבדת ניסויים");
    note("כלל ניסיוני עצמאי לבדיקת כותרת ואמן זהים בטווח משך. לא משנה את תוצאות המקור.");
    EditText name = field("שם תצורה", ""), delta = field("פער מרבי במילישניות", "5000");
    CheckBox norm = new CheckBox(this);
    norm.setText("נרמול MusicIdentity");
    norm.setChecked(true);
    add(norm);
    button(
        "שמירת תצורה",
        () -> {
          String n = name.getText().toString().trim();
          long d = Long.parseLong(delta.getText().toString());
          if (n.isEmpty() || d < 0) throw new IOException("בדקו את השם והטווח");
          l.sql("INSERT OR REPLACE INTO experiments VALUES(?,?,?)", n, d, norm.isChecked() ? 1 : 0);
          refresh();
        });
    try (Cursor c = l.query("SELECT * FROM experiments")) {
      while (c.moveToNext()) {
        String n = c.getString(0);
        long d = c.getLong(1);
        boolean normalized = c.getInt(2) == 1;
        button(
            n + " · " + d + " ms · " + (normalized ? "מנורמל" : "גולמי"),
            () -> go(() -> experiment(n, d, normalized)));
      }
    }
  }

  void experiment(String name, long delta, boolean norm) {
    screen("ניסוי · " + name);
    note("שינויים מול הקטלוג · רק זוגות בעלי משך ידוע באותו תחום השוואה");
    if (!run("config").matches(".*\"mode\":[123].*")) {
      note("נדרשת סריקת קטלוג");
      return;
    }
    long scan = r;
    int token = generation;
    TextView result = label("חישוב…", 17, MINT);
    worker.execute(
        () -> {
          int add = 0, lost = 0;
          StringBuilder lines = new StringBuilder();
          try (Cursor c =
              l.query(
                  "SELECT id,title,artist,duration,scope FROM files WHERE r="
                      + scan
                      + " AND duration>0 AND title<>'' AND artist<>'' ORDER BY id")) {
            Map<String, List<long[]>> buckets = new HashMap<>();
            Set<String> hits = new HashSet<>();
            while (c.moveToNext()) {
              long id = c.getLong(0), dur = c.getLong(3);
              String t = c.getString(1), a = c.getString(2);
              String key =
                  c.getString(4)
                      + "|"
                      + (norm
                          ? MusicIdentity.normalize(t) + "|" + MusicIdentity.normalize(a)
                          : t + "|" + a);
              List<long[]> bucket = buckets.computeIfAbsent(key, k -> new ArrayList<>());
              for (long[] x : bucket)
                if (Math.abs(dur - x[1]) <= delta) {
                  String pair = x[0] + " / " + id;
                  hits.add(pair);
                  if (!common(id, x[0]).contains("קטלוג")) {
                    add++;
                    lines.append("+ ").append(pair).append(" ").append(t).append("\n");
                  }
                }
              bucket.add(new long[] {id, dur});
            }
            try (Cursor p =
                l.query(
                    "SELECT x.f,y.f FROM groupset x JOIN groupset y USING(r,engine,g) JOIN files a"
                        + " ON a.id=x.f JOIN files b ON b.id=y.f WHERE x.r="
                        + scan
                        + " AND x.engine='קטלוג' AND x.f<y.f AND min(a.duration,b.duration)>0 AND"
                        + " a.title<>'' AND b.title<>'' AND a.artist<>'' AND b.artist<>''")) {
              while (p.moveToNext()) {
                String pair = p.getLong(0) + " / " + p.getLong(1);
                if (!hits.contains(pair)) {
                  lost++;
                  lines.append("− ").append(pair).append("\n");
                }
              }
            }
            String text = "נוספו " + add + " · הוסרו " + lost + "\n" + lines;
            l.sql(
                "INSERT INTO events VALUES(?,?,?)",
                scan,
                "ניסוי",
                name + " " + delta + " " + norm + " " + text);
            ui.post(
                () -> {
                  if (token == generation) result.setText(text);
                });
          } catch (Exception e) {
            ui.post(() -> result.setText(e.toString()));
          }
        });
  }

  void quality() throws Exception {
    screen("אימות מדגם ידני");
    note(
        "הספירה כוללת רק זוגות עם הכרעה מפורשת על כפילות או הפרדה, באותו תחום ובאותם בתים. החלטות"
            + " בינאריות והערות אינן מדגם להערכת זיהוי הקלטות.");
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
    h("אימותים בכל הסריקות");
    try (Cursor c = l.query("SELECT value,count(*) FROM decisions GROUP BY value")) {
      while (c.moveToNext()) note(c.getString(0) + " · " + c.getLong(1));
    }
    note("אין בסיס אמת מלא לחישוב Recall. נתוני הייצוא כוללים כתובות קבצים והחלטות ידניות.");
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
    note("גרסת מקור · " + run("version"));
    try (Cursor c =
        l.query(
            "SELECT kind,detail FROM events WHERE r="
                + r
                + " AND kind<>'מכשיר' ORDER BY rowid DESC LIMIT 50")) {
      while (c.moveToNext()) note(c.getString(0) + " · " + c.getString(1));
    }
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
                new String[] {"runs", "files", "groupset", "events", "decisions", "experiments"}) {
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
