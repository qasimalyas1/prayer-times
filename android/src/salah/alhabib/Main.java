package salah.alhabib;

import android.Manifest;
import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;

/** The timetable for today, the week and the month, and the settings. */
public class Main extends Activity {
  private WebView web;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    web = new WebView(this);
    web.getSettings().setJavaScriptEnabled(true); // for the tabs of the built-in page; nothing is loaded from the web
    web.getSettings().setAllowFileAccess(false);
    web.setBackgroundColor(0xFFF4F7F5);
    web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { browse(r.getUrl().toString()); return true; }
    });
    setContentView(web);
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
  }

  @Override protected void onResume() {
    super.onResume();
    show();
    refresh();
    new Thread(() -> { if (Times.fetch(this, 15 * 60000)) runOnUiThread(() -> { if (!isDestroyed()) { show(); refresh(); } }); }).start();
  }
  private String shown = "";
  private void show() {
    try {
      String times = new Times(this).json(), key = times + Times.today();
      if (key.equals(shown)) return; // keeps the open tab
      shown = key;
      web.loadDataWithBaseURL(null, Times.read(getAssets().open("page.html")).replace("__TIMES__", times).replace("__NOW__", "" + Times.millis()), "text/html", "utf-8", null);
    } catch (Exception e) { toast("The timetable could not be shown"); }
  }
  private void refresh() { Widget.updateAll(this); Clock.schedule(this); Fetch.schedule(this); }
  private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
  private void browse(String url) { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (ActivityNotFoundException e) { toast("No browser found"); } }

  @Override public boolean onPrepareOptionsMenu(Menu m) {
    m.clear();
    boolean on = Times.prefs(this).getBoolean("alerts", true), own = Clock.sound(this).exists();
    m.add(0, 1, 0, "Add widget").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
    m.add(0, 2, 0, on ? "Turn alerts off" : "Turn alerts on");
    m.add(0, 3, 0, own ? "Change the adhaan recording" : "Choose an adhaan recording");
    if (own) m.add(0, 4, 0, "Use the normal sound");
    m.add(0, 5, 0, "Test the alert");
    m.add(0, 6, 0, "Masjid's timetable");
    m.add(0, 7, 0, "About");
    return true;
  }

  @Override public boolean onOptionsItemSelected(MenuItem i) {
    switch (i.getItemId()) {
      case 1:
        new AlertDialog.Builder(this).setTitle("Which size?").setItems(new String[]{"Small: now and next", "Medium: the salahs still to come", "Large: the full day and a hadith"}, (d, n) -> {
          AppWidgetManager w = getSystemService(AppWidgetManager.class);
          Bundle look = new Bundle();
          look.putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, Widget.build(this, new Times(this), new String[]{"small", "medium", "large"}[n]));
          if (!w.isRequestPinAppWidgetSupported() || !w.requestPinAppWidget(new ComponentName(this, Widget.ALL[n]), look, null))
            toast("Hold an empty part of the Home Screen, then choose Widgets and Al-Habib Times");
        }).show();
        return true;
      case 2:
        boolean on = !Times.prefs(this).getBoolean("alerts", true);
        Times.prefs(this).edit().putBoolean("alerts", on).apply();
        toast(on ? "Alerts are on" : "Alerts are off");
        return true;
      case 3:
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 2); } catch (ActivityNotFoundException e) { toast("No file picker found"); }
        return true;
      case 4:
        toast(Clock.sound(this).delete() ? "Alerts use the normal sound" : "Nothing was changed");
        return true;
      case 5:
        if (!getSystemService(NotificationManager.class).areNotificationsEnabled()) toast("Allow notifications for Al-Habib Times in the phone's settings first");
        else Clock.notify(this, "Test alert", "This is how a prayer's start time sounds");
        return true;
      case 6: browse(Times.SITE); return true;
      case 7:
        new AlertDialog.Builder(this).setTitle("Al-Habib Times").setMessage("Unofficial. Times are read from the masjid's own timetable, which always comes first.\n\nThe hadiths are short meanings in plain English, not a published translation.").setPositiveButton("OK", null).show();
        return true;
    }
    return false;
  }

  @Override protected void onActivityResult(int request, int result, Intent data) {
    if (request != 2 || result != RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    new Thread(() -> {
      String say = "The adhaan plays when each prayer begins";
      File tmp = new File(getFilesDir(), "adhaan.tmp");
      try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
        byte[] b = new byte[65536];
        long size = 0;
        for (int n; (n = in.read(b)) > 0; out.write(b, 0, n)) if ((size += n) > 30000000) throw new IOException("large");
        out.flush();
        MediaPlayer p = new MediaPlayer();
        try { p.setDataSource(tmp.getPath()); p.prepare(); } finally { p.release(); }
        if (!tmp.renameTo(Clock.sound(this))) throw new IOException("not saved");
      } catch (Exception e) { tmp.delete(); say = "large".equals(e.getMessage()) ? "That file is too large (30 MB at most)" : "That file can't be played"; }
      String s = say;
      runOnUiThread(() -> toast(s));
    }).start();
  }
}
