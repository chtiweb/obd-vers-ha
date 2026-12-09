package fr.obdversha;

import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Couche OBD au-dessus de l'ELM327 : en-têtes CAN 11 bits, trames brutes (ATCAF0),
 * réassemblage ISO-TP fait ici.
 */
public final class Obd {
    private final BleElm elm;
    private final String tag;
    private String lastHeader = "";
    private String lastRaw = "";

    /** Dernière réponse brute de l'adaptateur (pour le diagnostic). */
    public String lastRaw() {
        return lastRaw.length() > 160 ? lastRaw.substring(0, 160) : lastRaw;
    }

    public Obd(BleElm elm, String tag) {
        this.elm = elm;
        this.tag = tag;
    }

    /** Initialisation de l'ELM327. Renvoie la tension lue par l'adaptateur (ex. "12.4V") ou null si échec. */
    public boolean init() throws InterruptedException {
        String r = elm.send("ATZ", 4000);
        Thread.sleep(800);
        String[] cmds = {"ATE0", "ATL0", "ATS0", "ATH1", "ATSP6", "ATCAF0", "ATAT1", "ATST96"};
        for (String c : cmds) {
            r = elm.send(c, 2000);
            if (r == null) {
                AppLog.i(tag, "Pas de réponse de l'adaptateur à " + c);
                return false;
            }
        }
        lastHeader = "";
        return true;
    }

    public Double batteryVoltage() throws InterruptedException {
        String r = elm.send("ATRV", 2000);
        if (r == null) return null;
        r = r.replace("V", "").replace("v", "").trim();
        try {
            return Double.parseDouble(r);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean setHeader(String h) throws InterruptedException {
        if (h.equals(lastHeader)) return true;
        String[] cmds = {"ATSH" + h, "ATFCSH" + h, "ATFCSD300000", "ATFCSM1"};
        for (String c : cmds) {
            String r = elm.send(c, 2000);
            if (r == null || !r.contains("OK")) {
                AppLog.i(tag, c + " -> " + r);
                lastRaw = c + " -> " + r;
                lastHeader = "";
                return false;
            }
        }
        lastHeader = h;
        return true;
    }

    /**
     * Envoie une trame brute (PCI compris, ex. "03221304") à l'en-tête donné et renvoie
     * la charge utile réassemblée de la première ECU qui répond (commence par l'octet de service, ex. 0x62),
     * ou null (pas de réponse, NO DATA, réponse négative 7F).
     */
    public byte[] query(String header, String frame, long timeoutMs) throws InterruptedException {
        java.util.List<byte[]> all = queryAll(header, frame, timeoutMs);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Comme query(), mais renvoie la réponse de chaque ECU (utile en diffusion 7DF). */
    public java.util.List<byte[]> queryAll(String header, String frame, long timeoutMs) throws InterruptedException {
        java.util.List<byte[]> result = new java.util.ArrayList<byte[]>();
        if (!setHeader(header)) return result;
        String r = elm.send(frame, timeoutMs);
        lastRaw = frame + "@" + header + " -> " + (r == null ? "null" : r.replace("\n", " ").replace("\r", " ").trim());
        if (r == null) return result;
        Map<String, ByteArrayOutputStream> byEcu = new LinkedHashMap<String, ByteArrayOutputStream>();
        Map<String, Integer> expected = new LinkedHashMap<String, Integer>();
        for (String raw : r.split("\n")) {
            String line = raw.replace(" ", "").trim().toUpperCase();
            if (line.length() < 5 || !line.matches("[0-9A-F]+") || ((line.length() - 3) % 2) != 0) continue;
            String h = line.substring(0, 3);
            if (h.equals(header)) continue;
            byte[] b = hex(line.substring(3));
            if (b.length == 0) continue;
            int type = (b[0] & 0xF0) >> 4;
            ByteArrayOutputStream out = byEcu.get(h);
            if (type == 0) { // trame unique
                int len = b[0] & 0x0F;
                out = new ByteArrayOutputStream();
                out.write(b, 1, Math.min(len, b.length - 1));
                byEcu.put(h, out);
                expected.put(h, len);
            } else if (type == 1 && b.length >= 2) { // première trame
                int len = ((b[0] & 0x0F) << 8) | (b[1] & 0xFF);
                out = new ByteArrayOutputStream();
                out.write(b, 2, b.length - 2);
                byEcu.put(h, out);
                expected.put(h, len);
            } else if (type == 2 && out != null) { // trame consécutive
                out.write(b, 1, b.length - 1);
            }
        }
        for (Map.Entry<String, ByteArrayOutputStream> e : byEcu.entrySet()) {
            byte[] all = e.getValue().toByteArray();
            Integer len = expected.get(e.getKey());
            if (len != null && all.length > len) {
                byte[] t = new byte[len];
                System.arraycopy(all, 0, t, 0, len);
                all = t;
            }
            if (all.length == 0) continue;
            if ((all[0] & 0xFF) == 0x7F) continue; // réponse négative
            result.add(all);
        }
        return result;
    }

    public static byte[] hex(String s) {
        int n = s.length() / 2;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    public static int u(byte[] d, int i) {
        return d[i] & 0xFF;
    }

    public static long be(byte[] d, int from, int to) {
        long v = 0;
        for (int i = from; i < to; i++) v = (v << 8) | (d[i] & 0xFF);
        return v;
    }
}
