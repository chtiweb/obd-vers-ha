package fr.obdversha;

import android.content.Context;

/**
 * Fiat Grande Panda : PID standards OBD-II (diffusion 7DF) + kilométrage via
 * la requête 22 D802 sur l'en-tête 6A9.
 */
public final class PandaLink extends CarLink {

    public PandaLink(Context ctx, Settings s) {
        super(ctx, s, "panda", "Grande Panda", s.pandaMac);
    }

    private boolean fuelScanned = false;

    /** Balaye les DID 22 D400..D5FF des calculateurs candidats et publie les réponses positives brutes
     *  (sensor.obd_panda_carburant_scan_N) pour retrouver le niveau carburant en le comparant à la jauge.
     *  shortcut: diagnostic temporaire, à retirer une fois la bonne DID trouvée. */
    private void scanFuel(Obd obd) throws InterruptedException {
        StringBuilder all = new StringBuilder();
        for (String pid : new String[]{"020100", "020120", "020140"}) {
            obd.query("7DF", pid, 1500);
            all.append(obd.lastRaw().replace(" ", "")).append(' ');
        }
        for (String h : new String[]{"6A8", "752", "75F", "6A9"}) {
            byte[] v = obd.query(h, "0322F190", 1000);
            String pr = obd.lastRaw();
            if (v == null && !pr.contains("7F")) { all.append(h).append(":muet "); continue; }
            all.append(h).append(':');
            for (int did = 0xD400; did <= 0xD5FF; did++) {
                String id = String.format("%04X", did);
                byte[] d = obd.query(h, "0322" + id, 400);
                if (d != null && d.length > 3 && Obd.u(d, 0) == 0x62) {
                    StringBuilder hx = new StringBuilder();
                    for (int i = 3; i < d.length && i < 7; i++) hx.append(String.format("%02X", d[i] & 0xFF));
                    all.append(id).append('=').append(hx).append(' ');
                }
            }
        }
        String s = all.toString().trim();
        AppLog.i(label, "Scan carburant : " + s);
        int n = 1;
        for (int i = 0; i < s.length() && n <= 12; i += 250, n++)
            post("carburant_scan_" + n, s.substring(i, Math.min(s.length(), i + 250)), "scan carburant " + n, null, null, "mdi:bug");
        post("carburant_scan_n", n - 1, "scan carburant (nb)", null, null, "mdi:bug");
    }

    @Override
    protected boolean poll(Obd obd) throws InterruptedException {
        boolean any = false;

        byte[] d = obd.query("7DF", "02010D", 1500); // vitesse
        if (d != null && d.length >= 3 && Obd.u(d, 0) == 0x41) {
            any = true;
            // 255 = valeur invalide renvoyée par la Panda (vu à l'arrêt le 06/12) : ignorée
            if (Obd.u(d, 2) < 250) post("vitesse", Obd.u(d, 2), "vitesse", "km/h", "speed", null);
        }
        d = obd.query("7DF", "020142", 1500); // tension module de contrôle
        if (d != null && d.length >= 4 && Obd.u(d, 0) == 0x41) {
            any = true;
            post("tension_ecu", round(Obd.be(d, 2, 4) / 1000.0, 2), "tension calculateur", "V", "voltage", null);
        }
        d = obd.query("7DF", "02012F", 1500); // niveau carburant
        if (d != null && d.length >= 3 && Obd.u(d, 0) == 0x41) {
            any = true;
            post("carburant", round(Obd.u(d, 2) * 100.0 / 255.0, 0), "niveau carburant", "%", null, "mdi:gas-station");
        }
        d = obd.query("7DF", "02015B", 1500); // batterie hybride / électrique
        if (d != null && d.length >= 3 && Obd.u(d, 0) == 0x41) {
            any = true;
            post("batterie_traction", round(Obd.u(d, 2) * 100.0 / 255.0, 0), "batterie de traction", "%", "battery", null);
        }
        d = obd.query("7DF", "020105", 1500); // température liquide de refroidissement
        if (d != null && d.length >= 3 && Obd.u(d, 0) == 0x41) {
            any = true;
            post("temp_moteur", Obd.u(d, 2) - 40, "température moteur", "°C", "temperature", null);
        }
        d = obd.query("7DF", "0201A6", 1500); // compteur kilométrique standard
        if (d != null && d.length >= 6 && Obd.u(d, 0) == 0x41) {
            any = true;
            post("kilometrage_std", Obd.be(d, 2, 6) / 10, "kilométrage (PID standard)", "km", "distance", null);
        }
        d = obd.query("6A9", "0322D802", 2000); // kilométrage constructeur
        // 0 = calculateur pas encore réveillé (vu le 06/12 juste après l'arrêt) : ignoré
        if (d != null && d.length >= 6 && Obd.u(d, 0) == 0x62 && Obd.be(d, 3, 6) > 0) {
            any = true;
            post("kilometrage", Obd.be(d, 3, 6), "kilométrage", "km", "distance", null);
        }
        // Valeurs CANDIDATES trouvées par le scan du 06/12/2026 (jauge un peu sous 1/2, autonomie tableau 310 km) :
        //  - autonomie : calculateur moteur 6A8, 22 D43B, 2 octets / 10 = km (lu 0C16 = 309,4 km)
        //  - essence   : calculateur moteur 6A8, 22 D435, 2 octets = litres supposés (lu 0012 = 18 L)
        // A confirmer avec un 2e relevé à un autre niveau.
        d = obd.query("6A8", "0322D43B", 1500);
        if (d != null && d.length >= 5 && Obd.u(d, 0) == 0x62) post("autonomie", round(Obd.be(d, 3, 5) / 10.0, 0), "autonomie (6A8 D43B, à confirmer)", "km", "distance", null);
        d = obd.query("6A8", "0322D435", 1500);
        if (d != null && d.length >= 5 && Obd.u(d, 0) == 0x62) post("carburant_l", Obd.be(d, 3, 5), "essence (6A8 D435, à confirmer)", "L", null, "mdi:gas-station");
        // Recherche de la jauge carburant (le PID standard 01 2F n'est pas fourni) : une fois par démarrage de l'appli.
        if (any && !fuelScanned) { fuelScanned = true; scanFuel(obd); }
        // Voyant moteur + codes défaut : au premier relevé puis toutes les 10 lectures
        if (any && dtcCounter++ % 10 == 0) readFaults(obd);
        return any;
    }

}
