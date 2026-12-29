package salah.alhabib;

import android.app.*;
import android.content.*;

/** Wakes at each start time, at sunrise and at midnight: redraws the widgets and gives the alert. */
public class Clock extends BroadcastReceiver {
  static final String CHANNEL = "salah";

  @Override public void onReceive(Context c, Intent i) {
    alert(c);
    Widget.updateAll(c);
    schedule(c);
    Fetch.schedule(c);
  }

  static void schedule(Context c) {
    Times t = new Times(c);
    long now = System.currentTimeMillis(), when = Times.at(Times.today().plusDays(1), 0) + 1000;
    for (Times.Prayer p : t.prayers(Times.today())) if (p.at > now) when = Math.min(when, p.at);
    long sun = t.sunrise(Times.today());
    if (sun > now) when = Math.min(when, sun);
    PendingIntent pi = PendingIntent.getBroadcast(c, 3, new Intent(c, Clock.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    AlarmManager a = c.getSystemService(AlarmManager.class);
    try { a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi); }
    catch (SecurityException e) { a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi); } // exact alarms were switched off
  }

  private static void alert(Context c) {
    SharedPreferences s = Times.prefs(c);
    Times.Prayer p = new Times(c).current();
    long late = p == null ? -1 : System.currentTimeMillis() - p.at;
    if (late < 0 || late > 10 * 60000 || s.getLong("alerted", 0) == p.at) return; // once, and never long after
    s.edit().putLong("alerted", p.at).commit();
    if (s.getBoolean("alerts", true)) notify(c, p.name + " has begun", "Began " + Times.show(p.begins) + (p.speech > 0 ? " · Speech " + Times.show(p.speech) : "") + " · Jamaat " + Times.show(p.jamaat));
  }

  static void channel(Context c) {
    c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL, "Prayer start times", NotificationManager.IMPORTANCE_HIGH)); // with the phone's notification sound
  }

  static void notify(Context c, String title, String text) {
    channel(c);
    c.getSystemService(NotificationManager.class).notify(1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setColor(0xFF1F5A3D).setContentTitle(title).setContentText(text).setShowWhen(true).setAutoCancel(true)
      .setContentIntent(PendingIntent.getActivity(c, 1, new Intent(c, Main.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
  }
}
