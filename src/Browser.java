package com.musicupdater.app;

import static com.musicupdater.app.Clean.*;
import static com.musicupdater.app.Library.*;

import android.database.Cursor;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

final class Browser extends BaseAdapter {
  static final ExecutorService io = Executors.newFixedThreadPool(2);

  static class State {
    String term = "", field = "", value = "";
    int top, y, order, level = -1;
    boolean down;
    long run;

    void reset() {
      top = y = 0;
    }
  }

  final Clean a;
  final Library l;
  final State st;
  final long run;
  final boolean library, groups;
  final ListView list;
  int serial, count;
  String sql;
  String[] args;
  TextView counter;
  EditText input;
  Runnable search;
  static final int PAGE = 48;

  static String reason(int level) {
    return new String[] {"קבצים זהים", "תוכן MP3 זהה", "שירים דומים · כדאי לבדוק"}
        [level];
  }

  static final class Item {
    long id, r;
    String top, bottom, extra;
    boolean unavailable;
  }

  final android.util.LruCache<Integer, List<Item>> cache = new android.util.LruCache<>(6);
  final Set<Integer> pending = new HashSet<>();

  Browser(Clean a, State st, boolean library, boolean groups) {
    this.a = a;
    this.l = a.l;
    this.st = st;
    this.library = library;
    this.groups = groups;
    this.run = a.r;
    list = new ListView(a);
  }

  void remember() {
    if (list.getChildCount() > 0) {
      st.top = list.getFirstVisiblePosition();
      st.y = list.getChildAt(0).getTop();
    }
  }

  TextView chip(String text, Runnable action) {
    TextView b = a.text(text, 15, MINT, a.medium);
    b.setBackground(a.surface(PANEL));
    b.setMinHeight(a.dp(48));
    b.setOnClickListener(v -> action.run());
    return b;
  }

  void show() {
    a.screen(groups ? "כפילויות" : library ? "ספריית המוזיקה" : "קובצי הסריקה");
    a.browser = this;
    if (!library && st.run != run) {
      st.run = run;
      st.reset();
    }
    a.selectScope(library ? -1 : run);
    if (groups) {
      a.totals();
      a.compactActions("סריקה חדשה", a::fresh, "מידע על הסריקה", () -> a.go(() -> {
        a.screen("מידע על הסריקה");
        a.note(a.date(run));
        a.h("המיקומים שנבדקו");
        a.note(Scope.places(a.run("config")));
        a.actionRow("התאמות נוספות לבדיקה", "קבצים דומים שלא נכנסו לקבוצות הראשיות", () -> {
          a.offset=0; a.go(a::related);
        });
      }));
    }
    LinearLayout line = a.row();
    input = a.field("חיפוש לפי שיר, אמן או שם קובץ", st.term);
    a.page.removeView(input);
    a.equal(line, input);
    TextView clear = a.text("×", 24, SOFT, a.regular);
    clear.setContentDescription("ניקוי החיפוש");
    clear.setOnClickListener(v -> input.setText(""));
    clear.setVisibility(st.term.isEmpty() ? View.GONE : View.VISIBLE);
    line.addView(clear, a.dp(44), a.dp(48));
    a.add(line);
    LinearLayout bar = a.row();
    TextView sort = chip("מיון: " + sortName(), this::sortMenu);
    a.equal(bar, sort);
    TextView direction = chip(st.down ? "↓" : "↑", () -> { st.down = !st.down; st.reset(); a.refresh(); });
    direction.setContentDescription(st.down ? "סדר יורד; לחצו למעבר לסדר עולה" : "סדר עולה; לחצו למעבר לסדר יורד");
    bar.addView(direction, a.dp(48), a.dp(48));
    TextView filters = chip("סינון" + (hasFilters() ? " ✓" : ""), this::filter);
    a.equal(bar, filters);
    if (library) {
      TextView more = a.text("⋮", 25, SOFT, a.medium);
      more.setContentDescription("אפשרויות הספרייה");
      more.setOnClickListener(v -> a.choose("אפשרויות הספרייה",
          new String[]{"מיקומי הספרייה", "רענון רשימת השירים", a.detail ? "תצוגה מקוצרת" : "תצוגה מפורטת"},
          i -> {
            if (i == 0) a.safely(a::editLibrary);
            else if (i == 1) a.safely(() -> {
              Scope scope = Scope.library(l);
              if (scope.entries.isEmpty()) a.editLibrary();
              else { scope.mode=5; a.start(scope.snapshot()); }
            });
            else { a.detail=!a.detail; a.refresh(); }
          }));
      bar.addView(more,a.dp(48),a.dp(48));
    }
    a.add(bar);
    if (library && l.count("permanent WHERE role<>2")==0)
      a.actionRow("בחירת מיקומי הספרייה","הוספת תיקיות וכוננים לרשימת השירים",a::editLibrary);
    if (!groups) a.selection();
    counter = a.label("טוען…", 14, SOFT);
    a.scroll.removeView(a.page);
    a.rootBox.removeView(a.scroll);
    a.page.setPadding(a.page.getPaddingLeft(), 0, a.page.getPaddingRight(), a.dp(4));
    list.setDividerHeight(1);
    list.addHeaderView(a.page, null, false);
    list.setAdapter(this);
    list.setItemsCanFocus(true);
    list.setOnItemClickListener(
        (parent, view, index, id) -> {
          if (index > 0) open(index - 1);
        });
    list.setOnItemLongClickListener(
        (parent, v, i, id) -> {
          if (i > 0 && !groups) menu(getItem(i - 1));
          return true;
        });
    a.rootBox.addView(list, 1, new LinearLayout.LayoutParams(-1, 0, 1));
    input.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int before, int after) {}

          public void afterTextChanged(Editable e) {}

          public void onTextChanged(CharSequence s, int start, int before, int after) {
            st.term = s.toString();
            clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
            if (search != null) a.ui.removeCallbacks(search);
            serial++;
            search =
                () -> {
                  if (a.browser == Browser.this) query(false);
                };
            a.ui.postDelayed(search, 180);
          }
        });
    query(true);
  }

  String sortName() {
    return (groups ? new String[]{"שם השיר","שם האמן","מספר עותקים","מקום שניתן לפנות","סיבת הזיהוי","נפח הקבוצה"}[st.order] : labels[a.sort])
        + (st.down ? " ↓" : " ↑");
  }

  boolean hasFilters() {
    return !st.field.isEmpty() || st.level >= 0 || !a.filter.isEmpty() || !a.format.isEmpty()
        || !a.folder.isEmpty() || !a.volume.isEmpty() || !a.engine.isEmpty();
  }

  void sortMenu() {
    String[] values = groups ? new String[]{"שם השיר","שם האמן","מספר עותקים","מקום שניתן לפנות","סיבת הזיהוי","נפח הקבוצה"} : labels;
    a.choose("מיון לפי", values, i -> {
      if (groups) st.order=i; else a.sort=i;
      st.reset();
      a.refresh();
    });
  }

  void filter() {
    if (groups) {
      a.choose(
          "סיבת הזיהוי",
          new String[] {"כל הקבוצות", "קבצים זהים", "תוכן שמע זהה", "לבדיקה"},
          i -> {
            st.level = i - 1;
            a.refresh();
          });
      return;
    }
    a.choose(
        "סינון הרשימה",
        new String[] {
          "אמן",
          "אלבום",
          "תיקייה",
          "אחסון",
          "פורמט",
          "רק כפילויות",
          "אפשרויות סינון נוספות",
          a.detail ? "תצוגה קומפקטית" : "תצוגה מפורטת",
          "איפוס מסננים"
        },
        i -> {
          if (i == 6) {
            a.go(a::filters);
            return;
          }
          if (i == 7) {
            a.detail = !a.detail;
            query(true);
            return;
          }
          if (i == 8) {
            st.field = st.value = a.format = a.folder = a.volume = a.engine = a.filter = "";
            a.refresh();
            return;
          }
          if (i == 5) {
            st.field = "matches";
            a.refresh();
            return;
          }
          String field = new String[] {"artist", "album", "folder", "volume", "format"}[i];
          io.execute(
              () -> {
                ArrayList<String> values = new ArrayList<>();
                try (Cursor c =
                    l.query(
                        "SELECT DISTINCT "
                            + field
                            + " FROM files WHERE "
                            + base()
                            + " AND "
                            + field
                            + "<>'' ORDER BY 1")) {
                  while (c.moveToNext()) values.add(c.getString(0));
                }
                a.ui.post(
                    () -> {
                      if (a.browser != this) return;
                      if (values.isEmpty()) {
                        a.toast("אין ערכים זמינים");
                        return;
                      }
                      a.choose(
                          "בחירת ערך",
                          values.stream().map(a::location).toArray(String[]::new),
                          k -> {
                            st.field = field;
                            st.value = values.get(k);
                            a.refresh();
                          });
                    });
              });
        });
  }

  String base() {
    return library ? "removed=0 AND id IN(SELECT f FROM collection)" : "r=" + run;
  }

  void query(boolean restore) {
    int token = ++serial;
    String term = st.term.trim();
    if (!restore) {
      st.reset();
      list.setSelection(0);
    }
    pending.clear();
    cache.evictAll();
    count = 0;
    notifyDataSetChanged();
    String order =
        groups
            ? new String[] {"title", "artist", "n", "free", "level", "total"}[st.order]
            : orders[a.sort];
    String direction = st.down ? " DESC" : " ASC";
    // Omit unused filters. LIKE '%%' on the computed matches column would
    // query group membership for every row even on an unfiltered count.
    List<String> bind = new ArrayList<>();
    String search;
    if (groups) {
      search =
          "SELECT *,g id,r AS scan FROM summary WHERE r="
              + run
              + (st.level >= 0 ? " AND level=" + st.level : "");
      if (!term.isEmpty())
        search +=
            " AND EXISTS(SELECT 1 FROM bundles b JOIN files x ON x.id=b.f WHERE b.r=summary.r AND"
                + " b.g=summary.g AND (x.search LIKE ? OR x.search LIKE ? OR x.name LIKE ?))";
    } else {
      String membership =
          library
              ? "f IN (SELECT other.id FROM files other WHERE other.r="
                  + run
                  + " AND other.k=files.k AND other.full=files.full AND other.removed=0)"
              : "f=files.id";
      search =
          "SELECT * FROM (SELECT *,coalesce((SELECT group_concat(DISTINCT engine) FROM groupset"
              + " WHERE "
              + membership
              + "),'') matches,coalesce((SELECT available FROM collection WHERE f=files.id),1)"
              + " online FROM files WHERE "
              + base()
              + ") WHERE 1";
      if (!term.isEmpty()) search += " AND (search LIKE ? OR search LIKE ? OR name LIKE ?)";
    }
    if (!term.isEmpty()) for (int i = 0; i < 3; i++) bind.add("%" + term + "%");
    if (!groups) {
      String[] fields = {"format", "folder", "volume", "matches"},
          values = {a.format, a.folder, a.volume, a.engine};
      for (int i = 0; i < fields.length; i++)
        if (!values[i].isEmpty()) {
          search += " AND " + fields[i] + " LIKE ?";
          bind.add("%" + values[i] + "%");
        }
      search += a.filter;
      if (st.field.equals("matches")) search += " AND matches<>''";
      else if (!st.field.isEmpty()) {
        search += " AND " + st.field + "=?";
        bind.add(st.value);
      }
    }
    String querySql = search;
    io.execute(
        () -> {
          String normalized = MusicIdentity.normalize(term);
          if (!term.isEmpty() && !normalized.isEmpty()) bind.set(1, "%" + normalized + "%");
          String[] params = bind.toArray(new String[0]);
          try {
            int n = Integer.parseInt(l.one("SELECT count(*) FROM (" + querySql + ")", params));
            a.ui.post(
                () -> {
                  if (a.browser != this || token != serial) return;
                  count = n;
                  sql = querySql + " ORDER BY " + order + direction + ",id";
                  args = params;
                  counter.setText(
                      n == 0
                          ? (groups ? "לא נמצאו כפילויות מתאימות" :
                              library && term.isEmpty() && st.field.isEmpty() ?
                                  "אין שירים להצגה. הוסיפו מיקומים לספרייה או רעננו אותה." : "לא נמצאו שירים")
                          : (n + (groups ? " קבוצות" : " שירים"))
                              + (st.field.isEmpty()
                                  ? ""
                                  : st.field.equals("matches")
                                      ? " · כפילויות"
                                      : " · " + a.location(st.value)));
                  notifyDataSetChanged();
                  if (restore && st.top > 0) list.setSelectionFromTop(Math.min(st.top, n), st.y);
                });
          } catch (Exception e) {
            a.ui.post(() -> {
              if (a.browser == this && token == serial)
                counter.setText("החיפוש נכשל. נסו לאפס את המסננים.");
            });
          }
        });
  }

  public int getCount() {
    return count;
  }

  public long getItemId(int pos) {
    return pos;
  }

  public Item getItem(int pos) {
    int page = pos / PAGE;
    List<Item> data = cache.get(page);
    if (data != null) return pos % PAGE < data.size() ? data.get(pos % PAGE) : null;
    if (pending.add(page)) {
      int token = serial;
      String q = sql;
      String[] params = args;
      io.execute(
          () -> {
            List<Item> items = new ArrayList<>();
            try (Cursor c = l.query(q + " LIMIT " + PAGE + " OFFSET " + page * PAGE, params)) {
              while (c.moveToNext()) {
                Item t = new Item();
                t.id = num(c, "id");
                t.r = num(c, "r");
                if (groups) {
                  t.top =
                      s(c, "title")
                          + (s(c, "artist").isEmpty() || s(c, "title").contains(s(c, "artist"))
                              ? ""
                              : " · " + s(c, "artist"));
                  t.bottom =
                      reason(c.getInt(c.getColumnIndexOrThrow("level")))
                          + " · "
                          + s(c, "n")
                          + " קבצים";
                  t.extra = num(c, "free") > 0 ? "עד " + a.size(num(c, "free")) : "";
                } else {
                  String title=s(c,"title");
                  t.top=title.isEmpty()?s(c,"name"):title;
                  t.unavailable = num(c, "online") == 0 || num(c, "removed") != 0;
                  t.bottom =
                      (t.unavailable ? "לא זמין · " : "")
                          + (num(c, "role") == 1 ? "מוגן · " : "")
                          + (s(c,"artist").isEmpty() || t.top.contains(s(c,"artist")) ? "" : s(c,"artist")+" · ")
                          + a.time(num(c, "duration"))
                          + " · "
                          + a.size(num(c, "bytes"))
                          + (s(c, "matches").isEmpty() ? "" : " · כפילות");
                  t.extra =
                      a.detail
                          ? a.describe(c)
                          : a.sort == 4 || a.sort == 13
                              ? a.date(num(c, orders[a.sort]))
                              : a.sort == 9
                                  ? a.location(s(c, "folder"))
                                  : a.sort == 10
                                      ? a.volumeName(s(c, "volume"))
                                      : a.sort == 3 ? s(c, "album") :
                                          s(c, "name").equals(s(c, "title")) ? "" : s(c, "name");
                }
                items.add(t);
              }
            }
            a.ui.post(
                () -> {
                  if (a.browser != this || token != serial) return;
                  cache.put(page, items);
                  pending.remove(page);
                  notifyDataSetChanged();
                });
          });
    }
    return null;
  }

  void open(int pos) {
    Item t = getItem(pos);
    if (t == null) return;
    if (groups) a.go(() -> a.groupPage("מאוחד", "" + t.id));
    else a.go(() -> a.file(t.id));
  }

  void menu(Item t) {
    if (t == null) return;
    a.choose(
        t.top,
        new String[] {
          "פרטי הקובץ",
          a.picks.contains(t.id) ? "ביטול הבחירה" : "בחירה להשוואה או לניהול",
          "מחיקה או העברה…",
          "הצגת עותקים",
          "פתיחת מיקום"
        },
        i -> {
          if (i == 0) a.go(() -> a.file(t.id));
          if (i == 1) {
            if (!a.picks.add(t.id)) a.picks.remove(t.id);
            a.refresh();
          }
          if (i == 2) {
            a.picks.clear();
            a.picks.add(t.id);
            a.go(a::management);
          }
          if (i == 3) {
            String g =
                l.one(
                    "SELECT g FROM bundles b JOIN files x ON b.f=x.id JOIN files y ON x.k=y.k AND"
                        + " x.full=y.full WHERE y.id="
                        + t.id
                        + " AND b.r="
                        + run);
            if (g.isEmpty()) a.toast("אין עותקים בסריקה שנבחרה");
            else {
              a.selectScope(run);
              a.go(() -> a.groupPage("מאוחד", g));
            }
          }
          if (i == 4)
            a.safely(
                () ->
                    a.startActivity(
                        new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                            .setType("audio/*")
                            .putExtra(
                                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                                android.net.Uri.parse(
                                    l.one("SELECT uri FROM files WHERE id=" + t.id)))));
        });
  }

  void playFrom(long id) {
    final String query = sql;
    final String[] params = args;
    final int token = serial;
    if (query == null) return;
    io.execute(() -> {
      List<Long> ids = new ArrayList<>();
      try (Cursor c = l.query("SELECT id FROM (" + query + ")", params)) {
        while (c.moveToNext()) ids.add(c.getLong(0));
      } catch (Exception e) {
        a.ui.post(() -> {
          if (a.browser == this && token == serial)
            a.deck.start(Collections.singletonList(id), 0, false);
        });
        return;
      }
      a.ui.post(() -> {
        if (a.browser != this || token != serial) return;
        int index = ids.indexOf(id);
        if (index >= 0) a.deck.start(ids, index, false);
      });
    });
  }

  public View getView(int pos, View old, ViewGroup parent) {
    LinearLayout row = (LinearLayout) old;
    if (row == null) {
      row = a.row();
      int pad =
          Math.max(a.dp(12), (a.getResources().getDisplayMetrics().widthPixels - a.dp(720)) / 2);
      row.setPadding(pad, a.dp(9), pad, a.dp(9));
      TextView play = chip(groups ? "♫" : "▶", () -> {});
      play.setBackground(a.surface(0xff243e3b));
      row.addView(play, a.dp(48), a.dp(48));
      LinearLayout body = a.row();
      body.setOrientation(LinearLayout.VERTICAL);
      body.setPadding(a.dp(10), 0, a.dp(10), 0);
      for (int i = 0; i < 3; i++) {
        TextView t =
            a.text(
                "",
                i == 0 ? 17 : 14,
                i == 0 ? INK : i == 1 ? SOFT : MINT,
                i == 0 ? a.medium : a.regular);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setGravity(Gravity.START);
        if (i == 0) {
          t.setMaxLines(2);
          t.setEllipsize(TextUtils.TruncateAt.END);
        }
        if (i == 2 && !a.detail) {
          t.setMaxLines(1);
          t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        }
        body.addView(t, -1, -2);
      }
      a.equal(row, body);
      row.addView(a.text(groups ? "‹" : "⋮", 25, SOFT, a.medium), a.dp(44), a.dp(48));
    }
    Item t = getItem(pos);
    LinearLayout body = (LinearLayout) row.getChildAt(1);
    ((TextView) body.getChildAt(0))
        .setText(t == null ? "…" : (!groups && a.picks.contains(t.id) ? "✓ " : "") + t.top);
    ((TextView) body.getChildAt(1)).setText(t == null ? "" : t.bottom);
    ((TextView) body.getChildAt(2)).setText(t == null ? "" : t.extra);
    body.getChildAt(2).setVisibility(t == null || t.extra.isEmpty() ? View.GONE : View.VISIBLE);
    row.setOnClickListener(v -> open(pos));
    row.setOnLongClickListener(
        v -> {
          if (!groups) menu(t);
          return true;
        });
    View play = row.getChildAt(0);
    play.setContentDescription(groups ? "פתיחת קבוצה" : "השמעה");
    play.setEnabled(t != null && !t.unavailable);
    play.setOnClickListener(
        v -> {
          if (groups) open(pos);
          else if (t != null) {
            playFrom(t.id);
          }
        });
    row.getChildAt(2).setContentDescription(groups ? "פרטי הקבוצה" : "פעולות");
    row.getChildAt(2)
        .setOnClickListener(
            v -> {
              if (groups) open(pos);
              else menu(t);
            });
    return row;
  }
}

