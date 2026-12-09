package fr.obdversha;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * Chien de garde : toutes les 15 min, relance le service s'il a été tué
 * (fermeture par glissement sur certains téléphones, manque de mémoire...).
 */
public final class Watchdog extends JobService {
    private static final int JOB_ID = 4242;

    public static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == JOB_ID) return;
        JobInfo info = new JobInfo.Builder(JOB_ID, new ComponentName(c, Watchdog.class))
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build();
        js.schedule(info);
    }

    public static void cancel(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.cancel(JOB_ID);
    }

    /** Relance différée de quelques secondes (après fermeture de l'appli). */
    public static void restartSoon(Context c) {
        try {
            Intent i = new Intent(c, ObdService.class);
            PendingIntent pi = PendingIntent.getForegroundService(c, 7, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 3000, pi);
        } catch (Exception e) {
            AppLog.i("Garde", "Relance programmée impossible : " + e.getMessage());
        }
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        Settings s = Settings.load(this);
        if (s.enabled && !ObdService.running) {
            AppLog.i("Garde", "Service arrêté par le téléphone : relance");
            try { ObdService.start(this); } catch (Exception e) { AppLog.i("Garde", "Relance impossible : " + e.getMessage()); }
        }
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        return false;
    }
}
