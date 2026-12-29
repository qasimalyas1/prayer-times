package salah.alhabib;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;

/** Plays the recording the person chose, with a Stop button. */
public class Adhaan extends Service {
  private MediaPlayer player;
  private String title = "", text = "";

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent i, int flags, int id) {
    if (i == null || "stop".equals(i.getAction())) { end(); return START_NOT_STICKY; }
    title = i.getStringExtra("title");
    text = i.getStringExtra("text");
    PendingIntent stop = PendingIntent.getService(this, 4, new Intent(this, Adhaan.class).setAction("stop"), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    Notification n = Clock.build(this, Clock.QUIET, title, text).setDeleteIntent(stop).addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
    if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(2, n);
    try {
      if (player != null) player.release();
      player = new MediaPlayer();
      player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
      player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
      player.setDataSource(Clock.sound(this).getPath());
      player.setOnCompletionListener(p -> { android.util.Log.i("alhabib", "adhaan finished"); end(); });
      player.setOnErrorListener((p, a, b) -> { fallback(); return true; });
      player.prepare();
      player.start();
      android.util.Log.i("alhabib", "adhaan playing");
    } catch (Exception e) { android.util.Log.w("alhabib", "adhaan not played: " + e); fallback(); }
    return START_NOT_STICKY;
  }
  private void fallback() { // the file cannot be played: give the ordinary alert
    getSystemService(NotificationManager.class).notify(1, Clock.build(this, Clock.CHANNEL, title, text).setAutoCancel(true).build());
    end();
  }
  private void end() { stopForeground(true); stopSelf(); }
  @Override public void onDestroy() { if (player != null) player.release(); player = null; }
}
