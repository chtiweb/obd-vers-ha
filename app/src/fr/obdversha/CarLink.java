package fr.obdversha;

import android.bluetooth.BluetoothDevice;
import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Un fil de travail par voiture : attend que l'adaptateur soit vu (scan BLE du service),
 * s'y connecte, interroge la voiture à intervalle régulier et envoie les valeurs à HA.
 */
public abstract class CarLink implements Runnable {
    protected final Context ctx;
    public final String key;      // "leaf" / "panda"
    public final String label;    // "Leaf" / "Grande Panda"
    public final String mac;
    protected final Settings settings;
    protected final HaClient ha;
    private volatile boolean running = true;
    private volatile BluetoothDevice seenDevice;
    private volatile long seenAt;
    private final Object seenLock = new Object();
    private Thread thread;
    private BleElm elm;
    public volatile String status = "en attente";
    /** Heure (ms) de la dernière réponse de la voiture, 0 si aucune. */
    public volatile long lastReadAt;
    /** Dernières valeurs envoyées, pour l'écran principal (capteur -> texte avec unité). */
    public final java.util.Map<String, String> values = new java.util.concurrent.ConcurrentHashMap<String, String>();
    private String lastPostedStatus = "";

    protected CarLink(Context ctx, Settings s, String key, String label, String mac) {
        this.ctx = ctx;
        this.settings = s;
        this.key = key;
        this.label = label;
        this.mac = Settings.normMac(mac);
        this.ha = new HaClient(s.haUrl, s.token);
    }

    public void start() {
        thread = new Thread(this, "car-" + key);
        thread.start();
    }

    public void stop() {
        running = false;
        BleElm e = elm;
        if (e != null) e.close();
        if (thread != null) thread.interrupt();
    }

    /** Appelé par le scan BLE quand l'adaptateur émet. */
    public void onSeen(BluetoothDevice d) {
        synchronized (seenLock) {
            seenDevice = d;
            seenAt = System.currentTimeMillis();
            seenLock.notifyAll();
        }
    }

    protected void post(String sensor, Object value, String name, String unit, String devClass, String icon) {
        if (value == null) return;
        values.put(sensor, unit == null ? String.valueOf(value) : value + " " + unit);
        int code = ha.setState("sensor.obd_" + key + "_" + sensor, value, label + " " + name, unit, devClass, icon);
        if (code != 200 && code != 201) AppLog.i(label, "HA a répondu " + code + " pour " + sensor);
    }

    /** Vrai quand CE téléphone est connecté au boîtier (seul cas où il publie le statut dans HA). */
    private volatile boolean owner;

    private void setStatus(String s) {
        status = s;
        boolean connectedNow = s.startsWith("connecté") || s.startsWith("voiture") || s.startsWith("adaptateur");
        // Un autre téléphone peut être celui qui lit la voiture : on ne publie « hors de portée »
        // que si c'est nous qui étions connectés, pour ne pas écraser son statut.
        boolean publish = connectedNow || owner;
        owner = connectedNow;
        if (!s.equals(lastPostedStatus)) {
            lastPostedStatus = s;
            AppLog.i(label, "Statut : " + s);
            if (publish) {
                new Thread(new Runnable() {
                    @Override public void run() {
                        post("statut", status, "statut OBD", null, null, "mdi:car-connected");
                    }
                }).start();
            }
        }
    }

    @Override
    public void run() {
        setStatus("hors de portée");
        while (running) {
            try {
                if (ObdService.homeSleep) {
                    if (owner) setStatus("en veille (maison)");
                    // Une seule mesure de la batterie 12 V au repos, 30 min après l'arrivée, puis plus rien
                    if (!restDone && System.currentTimeMillis() - ObdService.homeSleepSince > 27 * 60 * 1000L
                            && seenDevice != null && System.currentTimeMillis() - seenAt < 20000) {
                        restDone = true;
                        readRestVoltage(seenDevice);
                    }
                    Thread.sleep(10000);
                    continue;
                }
                restDone = false;
                BluetoothDevice dev;
                synchronized (seenLock) {
                    // attendre une annonce récente (< 20 s)
                    while (running && !ObdService.homeSleep && (seenDevice == null || System.currentTimeMillis() - seenAt > 20000)) {
                        seenLock.wait(5000);
                    }
                    dev = seenDevice;
                }
                if (!running) break;
                if (ObdService.homeSleep) continue;
                setStatus("connexion");
                elm = new BleElm(ctx, label);
                if (!elm.open(dev, 20000)) {
                    setStatus("hors de portée");
                    Thread.sleep(5000);
                    continue;
                }
                Obd obd = new Obd(elm, label);
                if (!obd.init()) {
                    elm.close();
                    setStatus("hors de portée");
                    Thread.sleep(5000);
                    continue;
                }
                setStatus("connecté");
                int failures = 0;
                int silent = 0;
                while (running && elm.isConnected()) {
                    if (ObdService.homeSleep) break; // on lâche l'adaptateur pour qu'il se mette en veille
                    long t0 = System.currentTimeMillis();
                    Double v = obd.batteryVoltage();
                    if (v != null) post("tension_12v_adaptateur", round(v, 1), "tension 12 V (adaptateur)", "V", "voltage", null);
                    boolean carAnswered = poll(obd);
                    if (carAnswered) {
                        failures = 0;
                        silent = 0;
                        setStatus("voiture allumée / répond");
                        lastReadAt = System.currentTimeMillis();
                        post("derniere_lecture", isoNow(), "dernière lecture OBD", null, "timestamp", null);
                        post("statut", status, "statut OBD", null, null, "mdi:car-connected");
                        if (settings.driver != null && settings.driver.trim().length() > 0)
                            post("conducteur", settings.driver.trim(), "conducteur", null, null, "mdi:account");
                    } else {
                        setStatus("adaptateur connecté, voiture ne répond pas");
                        if (v == null && ++failures >= 3) break;
                        silent++;
                    }
                    // voiture éteinte depuis un moment : on espace les lectures (5 min) pour ménager la batterie 12 V
                    long period = silent >= 5 ? Math.max(300, settings.intervalSec) * 1000L : settings.intervalSec * 1000L;
                    long wait = period - (System.currentTimeMillis() - t0);
                    if (wait > 0) Thread.sleep(wait);
                }
                elm.close();
                setStatus(ObdService.homeSleep ? "en veille (maison)" : "hors de portée");
            } catch (InterruptedException ie) {
                break;
            } catch (Exception e) {
                AppLog.i(label, "Erreur : " + e);
                if (elm != null) elm.close();
                try { Thread.sleep(5000); } catch (InterruptedException ie) { break; }
            }
        }
        if (elm != null) elm.close();
    }

    private boolean restDone;

    /** Tension 12 V lue par l'adaptateur, voiture éteinte (seule mesure fiable de l'état de la batterie). */
    private void readRestVoltage(BluetoothDevice dev) throws InterruptedException {
        BleElm e = new BleElm(ctx, label);
        elm = e;
        try {
            if (!e.open(dev, 20000)) { AppLog.i(label, "Mesure 12 V au repos : adaptateur injoignable"); return; }
            Obd obd = new Obd(e, label);
            if (!obd.init()) return;
            Double v = obd.batteryVoltage();
            if (v != null && v > 8 && v < 16) {
                AppLog.i(label, "Batterie 12 V au repos : " + v + " V");
                post("tension_12v_repos", round(v, 2), "batterie 12 V au repos", "V", "voltage", "mdi:car-battery");
            }
        } finally {
            e.close();
        }
    }

    /** Interroge la voiture et envoie les valeurs. Renvoie true si la voiture a répondu. */
    protected abstract boolean poll(Obd obd) throws InterruptedException;

    protected static double round(double v, int digits) {
        double p = Math.pow(10, digits);
        return Math.round(v * p) / p;
    }

    private static String isoNow() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        f.setTimeZone(TimeZone.getDefault());
        return f.format(new Date());
    }

    protected int dtcCounter = 0;

    private static final String[] LETTERS = {"P", "C", "B", "U"};

    static String decodeDtc(int b1, int b2) {
        return LETTERS[(b1 >> 6) & 3] + ((b1 >> 4) & 3) + Integer.toHexString(b1 & 0x0F).toUpperCase()
                + String.format("%02X", b2);
    }

    protected void readFaults(Obd obd) throws InterruptedException {
        Boolean mil = null;
        int count = 0;
        for (byte[] d : obd.queryAll("7DF", "020101", 1500)) {
            if (d.length >= 3 && Obd.u(d, 0) == 0x41 && Obd.u(d, 1) == 0x01) {
                int a = Obd.u(d, 2);
                mil = (mil != null && mil) || (a & 0x80) != 0;
                count += a & 0x7F;
            }
        }
        if (mil == null) return; // la voiture ne gère pas ce PID
        java.util.LinkedHashSet<String> codes = new java.util.LinkedHashSet<String>();
        for (byte[] d : obd.queryAll("7DF", "0103", 2500)) {
            if (d.length < 2 || Obd.u(d, 0) != 0x43) continue;
            // CAN : 43 NN puis paires d'octets
            int start = 2;
            for (int i = start; i + 1 < d.length; i += 2) {
                int b1 = Obd.u(d, i), b2 = Obd.u(d, i + 1);
                if (b1 == 0 && b2 == 0) continue;
                codes.add(decodeDtc(b1, b2));
            }
        }
        post("voyant_moteur", mil ? "allumé" : "éteint", "voyant moteur", null, null,
                mil ? "mdi:engine-off" : "mdi:engine");
        post("nb_defauts", Math.max(count, codes.size()), "nombre de défauts", null, null, "mdi:alert-circle-outline");
        StringBuilder sb = new StringBuilder();
        for (String c : codes) { if (sb.length() > 0) sb.append(", "); sb.append(c); }
        post("codes_defaut", sb.length() == 0 ? "aucun" : sb.toString(), "codes défaut", null, null, "mdi:car-wrench");
        if (mil || !codes.isEmpty()) AppLog.i(label, "Défauts : voyant " + (mil ? "allumé" : "éteint") + ", codes " + sb);
    }
}
