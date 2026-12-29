package salah.alhabib;

import android.app.job.*;
import android.content.*;

/** Looks for new times every few hours. */
public class Fetch extends JobService {
  static void schedule(Context c) {
    JobScheduler s = c.getSystemService(JobScheduler.class);
    if (s.getPendingJob(1) == null) s.schedule(new JobInfo.Builder(1, new ComponentName(c, Fetch.class)).setPeriodic(3 * 3600000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
  }
  @Override public boolean onStartJob(JobParameters p) {
    new Thread(() -> {
      boolean ok = Times.fetch(this, 3600000);
      Widget.updateAll(this);
      Clock.schedule(this);
      jobFinished(p, !ok);
    }).start();
    return true;
  }
  @Override public boolean onStopJob(JobParameters p) { return true; }
}
