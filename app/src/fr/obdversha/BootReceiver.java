package fr.obdversha;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Relance la surveillance au démarrage du téléphone (si l'option est cochée)
 * et après une mise à jour de l'appli (si la surveillance était active).
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (a == null) return;
        Settings s = Settings.load(c);
        boolean boot = a.equals(Intent.ACTION_BOOT_COMPLETED)
                || a.equals("android.intent.action.QUICKBOOT_POWERON")
                || a.equals("com.htc.intent.action.QUICKBOOT_POWERON");
        boolean update = a.equals(Intent.ACTION_MY_PACKAGE_REPLACED);
        if (!s.enabled) return;
        if (boot && !s.autoBoot) return;
        if (!boot && !update) return;
        AppLog.i("Démarrage", boot ? "Téléphone redémarré : relance de la surveillance" : "Appli mise à jour : relance de la surveillance");
        try {
            ObdService.start(c);
        } catch (Exception e) {
            AppLog.i("Démarrage", "Relance impossible : " + e.getMessage());
        }
        Watchdog.schedule(c);
    }
}
