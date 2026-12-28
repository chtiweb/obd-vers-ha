package fr.obdversha;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;

/** Service de premier plan : scan BLE permanent des deux adaptateurs + un fil par voiture. */
@SuppressWarnings("MissingPermission")
public final class ObdService extends Service {
    public static volatile boolean running;
    /** Voitures suivies, lues par l'écran principal. */
    public static volatile List<CarLink> current = new ArrayList<CarLink>();
    public static volatile long startedAt;
    /** Vrai quand le téléphone est sur le wifi de la maison depuis 3 min : plus aucune requête OBD. */
    public static volatile boolean homeSleep;
    /** Début de la veille maison (ms). */
    public static volatile long homeSleepSince;
    private volatile long homeSince;
    private Thread homeThread;
    private static final String CHANNEL = "obd2ha";
    private static final int NOTIF_ID = 1;

    private final List<CarLink> links = new ArrayList<CarLink>();
    private BluetoothLeScanner scanner;
    private Handler handler;
    private PowerManager.WakeLock wakeLock;

    private final ScanCallback scanCb = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            String addr = result.getDevice().getAddress().toUpperCase();
            for (CarLink l : links) {
                if (l.mac.equals(addr)) l.onSeen(result.getDevice());
            }
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult r : results) onScanResult(0, r);
        }

        @Override
        public void onScanFailed(int errorCode) {
            AppLog.i("Scan", "Échec du scan BLE (code " + errorCode + ")");
        }
    };

    // Android coupe un scan qui dure plus de 30 min : on le relance toutes les 10 min.
    private final Runnable restartScan = new Runnable() {
        @Override
        public void run() {
            stopScan();
            startScan();
            handler.postDelayed(this, 10 * 60 * 1000L);
        }
    };

    public static void start(Context c) {
        Intent i = new Intent(c, ObdService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, ObdService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Surveillance OBD", NotificationManager.IMPORTANCE_LOW));
    }

    private Notification buildNotif(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(homeSleep ? R.drawable.ic_sleep : R.drawable.ic_notif)
                .setColor(0xFF1E88E5)
                .setContentTitle("OBD vers HA")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = buildNotif("Surveillance des adaptateurs OBD");
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(NOTIF_ID, n);
        }
        if (running) return START_STICKY;
        if (!Settings.load(this).enabled) { // relance programmée alors que l'utilisateur a arrêté
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "obd2ha:service");
        wakeLock.acquire();

        Settings s = Settings.load(this);
        if (s.leafMac != null && s.leafMac.trim().length() >= 17) links.add(new LeafLink(this, s));
        if (s.pandaMac != null && s.pandaMac.trim().length() >= 17) links.add(new PandaLink(this, s));
        for (CarLink l : links) l.start();
        current = new ArrayList<CarLink>(links);
        startedAt = System.currentTimeMillis();
        Watchdog.schedule(this);
        final String homeUrl = s.homeUrl == null ? "" : s.homeUrl.trim();
        if (homeUrl.length() > 0) {
            homeThread = new Thread(new Runnable() {
                @Override public void run() {
                    while (running) {
                        boolean home = HaClient.isHome(homeUrl);
                        long now = System.currentTimeMillis();
                        if (!home) homeSince = 0;
                        else if (homeSince == 0) homeSince = now;
                        boolean sleep = home && now - homeSince >= 3 * 60 * 1000L;
                        if (sleep != homeSleep) AppLog.i("Maison", sleep ? "Wifi de la maison depuis 3 min : mise en veille OBD" : "Hors de la maison : reprise des lectures");
                        if (sleep && !homeSleep) homeSleepSince = now;
                        homeSleep = sleep;
                        try { Thread.sleep(30000); } catch (InterruptedException e) { return; }
                    }
                }
            }, "maison");
            homeThread.start();
        }

        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter ad = bm.getAdapter();
        if (ad == null || !ad.isEnabled()) {
            AppLog.i("Scan", "Bluetooth désactivé sur le téléphone");
        } else {
            scanner = ad.getBluetoothLeScanner();
        }
        handler.post(restartScan);
        AppLog.i("Service", "Démarré (" + links.size() + " voiture(s), lecture toutes les " + s.intervalSec + " s)");

        // mise à jour de la notification
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!running) return;
                StringBuilder sb = new StringBuilder();
                for (CarLink l : links) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(l.label).append(" : ").append(l.status);
                }
                if (homeSleep) sb.insert(0, "En veille (maison) · ");
                if (HaClient.refused) sb.insert(0, "⚠ Jeton refusé par Home Assistant : données non envoyées · ");
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, buildNotif(sb.toString()));
                handler.postDelayed(this, 5000);
            }
        }, 2000);
        return START_STICKY;
    }

    private void startScan() {
        if (scanner == null) {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm.getAdapter();
            if (ad == null || !ad.isEnabled()) return;
            scanner = ad.getBluetoothLeScanner();
            if (scanner == null) return;
        }
        List<ScanFilter> filters = new ArrayList<ScanFilter>();
        for (CarLink l : links) filters.add(new ScanFilter.Builder().setDeviceAddress(l.mac).build());
        ScanSettings st = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .build();
        try {
            scanner.startScan(filters, st, scanCb);
        } catch (Exception e) {
            AppLog.i("Scan", "Impossible de lancer le scan : " + e.getMessage());
        }
    }

    private void stopScan() {
        try {
            if (scanner != null) scanner.stopScan(scanCb);
        } catch (Exception ignored) { }
    }

    /** Appli fermée par glissement : le service continue ; par sécurité on programme une relance. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (Settings.load(this).enabled) {
            AppLog.i("Service", "Fenêtre fermée : la surveillance continue en arrière-plan");
            Watchdog.restartSoon(this);
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        running = false;
        homeSleep = false;
        if (homeThread != null) homeThread.interrupt();
        current = new ArrayList<CarLink>();
        // arrêté par le téléphone et non par l'utilisateur : relance
        if (Settings.load(this).enabled) Watchdog.restartSoon(this);
        handler.removeCallbacksAndMessages(null);
        stopScan();
        for (CarLink l : links) l.stop();
        links.clear();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        AppLog.i("Service", "Arrêté");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
