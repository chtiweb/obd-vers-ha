package fr.obdversha;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Liaison BLE vers un adaptateur ELM327 (Vgate iCar Pro 2S "IOS-Vlink").
 * Toutes les méthodes publiques sont bloquantes : à appeler depuis un thread de travail.
 */
@SuppressWarnings({"MissingPermission", "deprecation"})
public final class BleElm {
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    // Services ELM327 BLE courants (Vgate = 18F0, autres = FFF0 / FFE0)
    private static final String[] PREFERRED_SERVICES = {
            "000018f0-0000-1000-8000-00805f9b34fb",
            "0000fff0-0000-1000-8000-00805f9b34fb",
            "0000ffe0-0000-1000-8000-00805f9b34fb",
    };

    private final Context ctx;
    private final String tag;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;
    private BluetoothGattCharacteristic notifyChar;
    private volatile boolean connected;
    private volatile CountDownLatch connectLatch;
    private volatile CountDownLatch servicesLatch;
    private volatile CountDownLatch opLatch;
    private volatile int lastStatus;
    private final StringBuilder rx = new StringBuilder();

    public BleElm(Context ctx, String tag) {
        this.ctx = ctx;
        this.tag = tag;
    }

    public boolean isConnected() {
        return connected;
    }

    private final BluetoothGattCallback cb = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            lastStatus = status;
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connected = true;
            } else {
                connected = false;
                synchronized (rx) { rx.notifyAll(); }
                CountDownLatch o = opLatch;
                if (o != null) o.countDown();
                CountDownLatch s = servicesLatch;
                if (s != null) s.countDown();
            }
            CountDownLatch l = connectLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            lastStatus = status;
            CountDownLatch l = servicesLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            lastStatus = status;
            CountDownLatch l = opLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            lastStatus = status;
            CountDownLatch l = opLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            CountDownLatch l = opLatch;
            if (l != null) l.countDown();
        }

        // Android 13+
        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            onData(value);
        }

        // Android 12 et avant
        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (Build.VERSION.SDK_INT < 33) onData(c.getValue());
        }
    };

    private void onData(byte[] v) {
        if (v == null) return;
        synchronized (rx) {
            rx.append(new String(v, StandardCharsets.ISO_8859_1));
            rx.notifyAll();
        }
    }

    /** Connexion + découverte des services + activation des notifications. */
    public boolean open(BluetoothDevice dev, long timeoutMs) throws InterruptedException {
        close();
        connectLatch = new CountDownLatch(1);
        gatt = dev.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) return false;
        if (!connectLatch.await(timeoutMs, TimeUnit.MILLISECONDS) || !connected) {
            AppLog.i(tag, "Connexion BLE échouée (statut " + lastStatus + ")");
            close();
            return false;
        }
        Thread.sleep(600);
        servicesLatch = new CountDownLatch(1);
        if (!gatt.discoverServices() || !servicesLatch.await(15000, TimeUnit.MILLISECONDS) || !connected) {
            AppLog.i(tag, "Découverte des services échouée");
            close();
            return false;
        }
        if (!pickCharacteristics()) {
            AppLog.i(tag, "Caractéristiques ELM327 introuvables");
            close();
            return false;
        }
        // Notifications
        gatt.setCharacteristicNotification(notifyChar, true);
        BluetoothGattDescriptor d = notifyChar.getDescriptor(CCCD);
        if (d != null) {
            byte[] val = (notifyChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                    ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
            opLatch = new CountDownLatch(1);
            boolean ok;
            if (Build.VERSION.SDK_INT >= 33) {
                ok = gatt.writeDescriptor(d, val) == BluetoothGatt.GATT_SUCCESS;
            } else {
                d.setValue(val);
                ok = gatt.writeDescriptor(d);
            }
            if (!ok || !opLatch.await(5000, TimeUnit.MILLISECONDS)) {
                AppLog.i(tag, "Activation des notifications échouée");
                close();
                return false;
            }
        }
        AppLog.i(tag, "Connecté en BLE (service " + notifyChar.getService().getUuid().toString().substring(4, 8) + ")");
        return connected;
    }

    private boolean pickCharacteristics() {
        List<BluetoothGattService> services = new ArrayList<BluetoothGattService>();
        for (String u : PREFERRED_SERVICES) {
            BluetoothGattService s = gatt.getService(UUID.fromString(u));
            if (s != null) services.add(s);
        }
        services.addAll(gatt.getServices());
        for (BluetoothGattService s : services) {
            BluetoothGattCharacteristic w = null, n = null;
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                int p = c.getProperties();
                if (n == null && (p & (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0)
                    n = c;
                if (w == null && (p & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0)
                    w = c;
            }
            String su = s.getUuid().toString();
            // ignorer les services génériques (1800/1801/180A)
            if (su.startsWith("00001800") || su.startsWith("00001801") || su.startsWith("0000180a")) continue;
            if (w != null && n != null) {
                writeChar = w;
                notifyChar = n;
                return true;
            }
        }
        return false;
    }

    private boolean writeRaw(byte[] data) throws InterruptedException {
        if (!connected || gatt == null) return false;
        boolean noResp = (writeChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0;
        int type = noResp ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        for (int off = 0; off < data.length; off += 20) {
            int len = Math.min(20, data.length - off);
            byte[] chunk = new byte[len];
            System.arraycopy(data, off, chunk, 0, len);
            opLatch = new CountDownLatch(1);
            boolean ok;
            if (Build.VERSION.SDK_INT >= 33) {
                ok = gatt.writeCharacteristic(writeChar, chunk, type) == BluetoothGatt.GATT_SUCCESS;
            } else {
                writeChar.setWriteType(type);
                writeChar.setValue(chunk);
                ok = gatt.writeCharacteristic(writeChar);
            }
            if (!ok) return false;
            if (!opLatch.await(3000, TimeUnit.MILLISECONDS)) return false;
        }
        return true;
    }

    /** Envoie une commande ELM327 et renvoie la réponse (sans le prompt '>'), ou null. */
    public String send(String cmd, long timeoutMs) throws InterruptedException {
        synchronized (rx) { rx.setLength(0); }
        if (!writeRaw((cmd + "\r").getBytes(StandardCharsets.US_ASCII))) return null;
        long end = System.currentTimeMillis() + timeoutMs;
        synchronized (rx) {
            while (rx.indexOf(">") < 0) {
                long left = end - System.currentTimeMillis();
                if (left <= 0 || !connected) return null;
                rx.wait(left);
            }
            String r = rx.substring(0, rx.indexOf(">"));
            rx.setLength(0);
            return r.replace("\r", "\n").trim();
        }
    }

    public void close() {
        connected = false;
        BluetoothGatt g = gatt;
        gatt = null;
        if (g != null) {
            try { g.disconnect(); } catch (Exception ignored) { }
            try { g.close(); } catch (Exception ignored) { }
        }
    }
}
