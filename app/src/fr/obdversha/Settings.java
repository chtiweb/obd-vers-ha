package fr.obdversha;

import android.content.Context;
import android.content.SharedPreferences;

/** Réglages de l'appli. */
public final class Settings {
    public String haUrl;
    public String token;
    public String leafMac;
    public String pandaMac;
    public int intervalSec;
    public double leafNominalAh;
    public boolean enabled;
    public boolean autoBoot;
    public String driver;
    /** Adresse locale de HA : si elle répond, le téléphone est à la maison (vide = jamais de veille). */
    public String homeUrl;

    public static Settings load(Context c) {
        SharedPreferences p = c.getSharedPreferences("obd2ha", Context.MODE_PRIVATE);
        Settings s = new Settings();
        s.haUrl = p.getString("haUrl", "");
        s.token = p.getString("token", "");
        s.leafMac = p.getString("leafMac", "");
        s.pandaMac = p.getString("pandaMac", "");
        s.intervalSec = p.getInt("interval", 30);
        s.leafNominalAh = Double.longBitsToDouble(p.getLong("leafAh", Double.doubleToLongBits(105.6)));
        s.enabled = p.getBoolean("enabled", false);
        s.autoBoot = p.getBoolean("autoBoot", true);
        s.driver = p.getString("driver", "");
        s.homeUrl = p.getString("homeUrl", "");
        return s;
    }

    public void save(Context c) {
        c.getSharedPreferences("obd2ha", Context.MODE_PRIVATE).edit()
                .putString("haUrl", haUrl)
                .putString("token", token)
                .putString("leafMac", leafMac)
                .putString("pandaMac", pandaMac)
                .putInt("interval", intervalSec)
                .putLong("leafAh", Double.doubleToLongBits(leafNominalAh))
                .putBoolean("enabled", enabled)
                .putBoolean("autoBoot", autoBoot)
                .putString("driver", driver == null ? "" : driver.trim())
                .putString("homeUrl", homeUrl == null ? "" : homeUrl.trim())
                .apply();
    }

    public static String normMac(String m) {
        return m == null ? "" : m.trim().toUpperCase();
    }
}
