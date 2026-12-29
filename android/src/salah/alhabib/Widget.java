package salah.alhabib;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import java.time.LocalDate;
import java.util.*;

/** Three entries in the widget picker. Each can be resized, and then shows the design that fits. */
public class Widget extends AppWidgetProvider {
  public static final class Small extends Widget {}
  public static final class Medium extends Widget {}
  public static final class Large extends Widget {}
  static final Class<?>[] ALL = {Small.class, Medium.class, Large.class};

  @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
    Times t = new Times(c);
    for (int id : ids) draw(c, t, m, id);
    Clock.schedule(c);
    Fetch.schedule(c);
  }
  @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { draw(c, new Times(c), m, id); }

  static void updateAll(Context c) {
    Times t = new Times(c);
    AppWidgetManager m = AppWidgetManager.getInstance(c);
    for (Class<?> k : ALL) for (int id : m.getAppWidgetIds(new ComponentName(c, k))) draw(c, t, m, id);
  }

  static void draw(Context c, Times t, AppWidgetManager m, int id) {
    RemoteViews v;
    if (Build.VERSION.SDK_INT >= 31) {
      Map<SizeF, RemoteViews> sizes = new HashMap<>();
      sizes.put(new SizeF(90, 70), build(c, t, "tiny"));
      sizes.put(new SizeF(130, 130), build(c, t, "small"));
      sizes.put(new SizeF(290, 125), build(c, t, "medium"));
      sizes.put(new SizeF(290, 260), build(c, t, "plain"));
      sizes.put(new SizeF(290, 325), build(c, t, "large"));
      v = new RemoteViews(sizes);
    } else {
      Bundle o = m.getAppWidgetOptions(id); // upright: the smallest width and the largest height
      v = build(c, t, kind(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 130)));
    }
    m.updateAppWidget(id, v);
  }
  static String kind(int w, int h) { return w >= 290 && h >= 325 ? "large" : w >= 290 && h >= 260 ? "plain" : w >= 290 && h >= 125 ? "medium" : w >= 130 && h >= 130 ? "small" : "tiny"; }

  static RemoteViews build(Context c, Times t, String kind) {
    LocalDate today = Times.today();
    String pkg = c.getPackageName();
    PendingIntent open = PendingIntent.getActivity(c, 1, new Intent(c, Main.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    List<Times.Prayer> list = t.prayers(today);
    if (list.isEmpty()) {
      RemoteViews v = new RemoteViews(pkg, R.layout.empty);
      v.setTextViewText(R.id.name, Times.MONTHS[today.getMonthValue() - 1]);
      v.setOnClickPendingIntent(android.R.id.background, open);
      return v;
    }
    boolean tiny = kind.equals("tiny"), plain = kind.equals("plain"), large = plain || kind.equals("large");
    RemoteViews v = new RemoteViews(pkg, tiny ? R.layout.tiny : large ? R.layout.large : kind.equals("small") ? R.layout.small : R.layout.medium);
    v.setOnClickPendingIntent(android.R.id.background, open);
    Times.Prayer now = t.current(), next = t.next(), main = now != null ? now : next;
    v.setTextViewText(R.id.name, main.name);
    v.setTextViewText(R.id.tag, now != null ? "Now" : "Next");
    v.setTextViewText(R.id.begins, Times.show(main.begins));
    v.setTextViewText(R.id.jamaat, Times.show(main.jamaat));
    if (!tiny) { // cream only while it is that salah's time
      int dark = c.getColor(R.color.dark), ink = c.getColor(R.color.ink), soft = c.getColor(R.color.soft);
      v.setInt(R.id.tile, "setBackgroundResource", now != null ? R.drawable.pane_now : R.drawable.pane_next);
      for (int id : new int[]{R.id.name, R.id.begins, R.id.jamaat}) v.setTextColor(id, now != null ? dark : ink);
      for (int id : new int[]{R.id.tag, R.id.l1, R.id.l2}) v.setTextColor(id, now != null ? dark : soft);
    }
    if (next != null) {
      v.setTextViewText(R.id.next, next.name + (tiny ? " in" : " begins in"));
      v.setChronometerCountDown(R.id.count, true);
      v.setChronometer(R.id.count, SystemClock.elapsedRealtime() + next.at - Times.millis(), null, true);
      if (large) v.setTextViewText(R.id.at, "at " + Times.show(next.begins));
    } else {
      v.setTextViewText(R.id.next, "Next: not in yet");
      v.setViewVisibility(R.id.count, View.GONE);
      if (large) v.setViewVisibility(R.id.at, View.GONE);
    }
    if (kind.equals("medium")) {
      List<Times.Prayer> later = new ArrayList<>(), tomorrow = t.prayers(today.plusDays(1));
      for (Times.Prayer p : list) if (p.at > Times.millis() && p.at > main.at) later.add(p);
      int room = later.size() > 2 ? 0 : later.isEmpty() ? 5 : 3 - later.size(); // near the end of the day, tomorrow's first salahs
      List<Times.Prayer> extra = tomorrow.subList(0, Math.min(room, tomorrow.size()));
      v.removeAllViews(R.id.list);
      if (!later.isEmpty()) { head(v, pkg, R.layout.head, "Today", true); for (Times.Prayer p : later) row(c, v, p, R.layout.row, false); }
      if (!extra.isEmpty()) { head(v, pkg, R.layout.head, "Tomorrow", later.isEmpty()); for (Times.Prayer p : extra) row(c, v, p, R.layout.row, false); }
      if (later.isEmpty() && extra.isEmpty()) head(v, pkg, R.layout.head, "Tomorrow's times not in yet", false);
    }
    if (large) {
      v.setTextViewText(R.id.date, Times.DAYS[today.getDayOfWeek().getValue() - 1] + " " + today.getDayOfMonth() + " " + Times.MONTHS[today.getMonthValue() - 1].substring(0, 3));
      v.removeAllViews(R.id.list);
      head(v, pkg, R.layout.head_big, "Sunrise " + Times.show(t.days.get(today.toString())[3]), true);
      for (Times.Prayer p : list) row(c, v, p, R.layout.row_big, now != null && p.at == now.at);
      if (plain) v.setViewVisibility(R.id.card, View.GONE); // no room for the hadith
      else try { // short meanings in plain English, not a published translation
        JSONArray all = new JSONArray(Times.read(c.getAssets().open("hadiths.json"))), h = all.getJSONArray((int) (today.toEpochDay() * 17 % all.length()));
        String[] ref = h.getString(0).split(":");
        v.setTextViewText(R.id.hadith, h.getString(1));
        v.setTextViewText(R.id.source, "Sahih " + (ref[0].equals("bukhari") ? "al-Bukhari " : "Muslim ") + ref[1]);
        v.setOnClickPendingIntent(R.id.card, PendingIntent.getActivity(c, 2, new Intent(Intent.ACTION_VIEW, Uri.parse("https://sunnah.com/" + h.getString(0))), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
      } catch (Exception e) { v.setViewVisibility(R.id.card, View.GONE); }
    }
    return v;
  }
  private static void head(RemoteViews v, String pkg, int layout, String text, boolean labels) {
    RemoteViews r = new RemoteViews(pkg, layout);
    r.setTextViewText(R.id.rn, text);
    r.setTextViewText(R.id.rb, "Begins");
    r.setTextViewText(R.id.rj, "Jamaat");
    for (int id : new int[]{R.id.rb, R.id.rj}) r.setViewVisibility(id, labels ? View.VISIBLE : View.GONE);
    v.addView(R.id.list, r);
  }
  private static void row(Context c, RemoteViews v, Times.Prayer p, int layout, boolean lit) {
    RemoteViews r = new RemoteViews(c.getPackageName(), layout);
    r.setTextViewText(R.id.rn, p.name);
    r.setTextViewText(R.id.rb, Times.show(p.begins));
    r.setTextViewText(R.id.rj, Times.show(p.jamaat));
    r.setInt(R.id.row, "setBackgroundResource", lit ? R.drawable.row_now : R.drawable.row);
    for (int id : new int[]{R.id.rn, R.id.rb, R.id.rj}) r.setTextColor(id, c.getColor(lit ? R.color.dark : R.color.ink));
    v.addView(R.id.list, r);
  }
}
