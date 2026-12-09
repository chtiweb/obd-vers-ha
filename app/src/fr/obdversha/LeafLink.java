package fr.obdversha;

import android.content.Context;

/**
 * Nissan Leaf ZE1 (2018+). Requêtes reprises de l'intégration HA « Nissan Leaf OBD BLE ».
 * VCM = 797, LBC (batterie) = 79B, compteur = 743 (KWP2000).
 */
public final class LeafLink extends CarLink {
    private long lastOdoOk = 0;
    private int odoFails = 0;
    private String odoSession = null;

    private static String hexAll(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length && i < 120; i++) sb.append(String.format("%02X", b[i] & 0xFF));
        return sb.toString();
    }

    private static String hexStr(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length && i < 16; i++) sb.append(String.format("%02X", b[i] & 0xFF));
        return sb.toString();
    }

    public LeafLink(Context ctx, Settings s) {
        super(ctx, s, "leaf", "Leaf", s.leafMac);
    }

    @Override
    protected boolean poll(Obd obd) throws InterruptedException {
        boolean any = false;

        // Batterie de traction (LBC)
        byte[] d = obd.query("79B", "022101", 3000);
        if (d != null && d.length >= 40 && Obd.u(d, 0) == 0x61) {
            any = true;
            double soc = Obd.be(d, 33, 36) / 10000.0;
            double hx = Obd.be(d, 30, 32) / 102.4;
            double ah = Obd.be(d, 37, 40) / 10000.0;
            double volt = Obd.be(d, 20, 22) / 100.0;
            post("charge", round(soc, 1), "charge batterie", "%", "battery", null);
            post("tension_hv", round(volt, 1), "tension batterie HT", "V", "voltage", null);
            post("capacite_ah", round(ah, 2), "capacité batterie", "Ah", null, "mdi:battery-heart");
            post("indice_sante", round(hx, 1), "indice de santé Hx", "%", null, "mdi:battery-heart-variant");
            double nominal = settings.leafNominalAh;
            // Une valeur saisie en kWh (40, 62...) au lieu d'Ah est convertie (40 kWh = 105,6 Ah).
            if (nominal > 0 && nominal < 80) nominal = nominal * 2.64;
            if (nominal > 0) {
                double soh = ah / nominal * 100.0;
                if (soh > 0 && soh <= 110) post("soh", round(soh, 1), "état de santé (SOH)", "%", null, "mdi:battery-heart-outline");
            }
        }

        // VCM
        d = obd.query("797", "03221304", 1500);
        if (d != null && d.length >= 4) {
            any = true;
            post("contact", (Obd.u(d, 3) & 0x80) != 0 ? "on" : "off", "contact", null, null, "mdi:car-key");
        }
        d = obd.query("797", "03221156", 1500);
        if (d != null && d.length >= 4) {
            String g;
            switch (Obd.u(d, 3)) {
                case 1: g = "P"; break;
                case 2: g = "R"; break;
                case 3: g = "N"; break;
                case 4: g = "D"; break;
                case 5: g = "B/Eco"; break;
                default: g = "?";
            }
            post("rapport", g, "position levier", null, null, "mdi:car-shift-pattern");
        }
        d = obd.query("797", "03221103", 1500);
        if (d != null && d.length >= 4) post("batterie_12v", round(Obd.u(d, 3) * 0.08, 2), "batterie 12 V", "V", "voltage", null);
        d = obd.query("797", "03221234", 1500);
        if (d != null && d.length >= 4) {
            int p = Obd.u(d, 3);
            post("prise", p == 0 ? "débranchée" : p == 1 ? "partiellement branchée" : p == 2 ? "branchée" : "inconnu", "prise de charge", null, null, "mdi:ev-plug-type2");
        }
        d = obd.query("797", "0322114e", 1500);
        if (d != null && d.length >= 4) {
            int m = Obd.u(d, 3);
            post("mode_charge", m == 0 ? "pas de charge" : m == 1 ? "charge L1" : m == 2 ? "charge L2" : m == 3 ? "charge rapide" : "inconnu", "mode de charge", null, null, "mdi:ev-station");
        }
        // Compteurs de charges (VCM, mêmes commandes que l'intégration HA) : 62 12 03 / 62 12 05 + 2 octets.
        d = obd.query("797", "03221203", 1500);
        if (d != null && d.length >= 5 && Obd.u(d, 0) == 0x62) post("charges_rapides", Obd.be(d, 3, 5), "charges rapides", null, null, "mdi:ev-plug-chademo");
        d = obd.query("797", "03221205", 1500);
        if (d != null && d.length >= 5 && Obd.u(d, 0) == 0x62) post("charges_normales", Obd.be(d, 3, 5), "charges normales (L1/L2)", null, null, "mdi:ev-plug-type2");
        d = obd.query("797", "0322121a", 1500);
        if (d != null && d.length >= 5) post("vitesse", round(((short) Obd.be(d, 3, 5)) / 10.0, 1), "vitesse", "km/h", "speed", null);

        // Compteur kilométrique (calculateur 743, KWP2000) : on réessaie à chaque lecture
        // tant qu'il n'a pas répondu, puis une fois par minute.
        if (System.currentTimeMillis() - lastOdoOk > 60 * 1000L) {
            // ZE1 : le compteur (calculateur 743) répond en UDS, DID 0E01, valeur sur 3 octets en km.
            // (Le service KWP 21 01 est refusé par ce calculateur : 7F 21 11.)
            StringBuilder raw = new StringBuilder();
            d = obd.query("743", "03220E01", 2000);
            raw.append(obd.lastRaw().replace("@743 -> ", "=").replace(" ", "")).append(" ");
            long km = -1;
            if (d != null && d.length >= 6 && Obd.u(d, 0) == 0x62 && Obd.u(d, 1) == 0x0E && Obd.u(d, 2) == 0x01)
                km = Obd.be(d, 3, 6);
            if (km > 0 && km < 10000000) {
                any = true;
                lastOdoOk = System.currentTimeMillis();
                post("kilometrage", km, "kilométrage", "km", "distance", null);
                if (odoFails >= 0) { post("compteur_diag", "OK " + raw.toString().trim(), "diagnostic compteur", null, null, "mdi:bug"); odoFails = -1000000; }
                // Pressions des pneus (même calculateur 743, UDS 22 0E25..0E28) : 1 octet x 1,7237 kPa.
                // 0 = capteur pas encore réveillé (roue immobile) : on n'envoie rien.
                String[][] pneus = {{"0E25", "pneu_avd", "pneu avant droit"}, {"0E26", "pneu_avg", "pneu avant gauche"},
                                    {"0E27", "pneu_ard", "pneu arrière droit"}, {"0E28", "pneu_arg", "pneu arrière gauche"}};
                StringBuilder pdiag = new StringBuilder();
                for (String[] p : pneus) {
                    d = obd.query("743", "0322" + p[0], 1500);
                    pdiag.append(p[0]).append('=').append(obd.lastRaw().replace("@743 -> ", "").replace(" ", "")).append(' ');
                    if (d != null && d.length >= 4 && Obd.u(d, 0) == 0x62 && Obd.u(d, 3) > 0)
                        post(p[1], round(Obd.u(d, 3) * 1.7236894 / 100.0, 2), p[2], "bar", "pressure", null);
                }
                String pd = pdiag.toString().trim();
                post("pneus_diag", pd.length() > 250 ? pd.substring(0, 250) : pd, "diagnostic pneus", null, null, "mdi:bug");
            } else if (odoFails++ % 10 == 0) {
                String diag = raw.toString();
                AppLog.i(label, "Compteur km non lu (" + diag + ")");
                post("compteur_diag", diag.length() > 250 ? diag.substring(0, 250) : diag, "diagnostic compteur", null, null, "mdi:bug");
            }
        }
        // Voyant / codes défaut (PID standard), si la Leaf les donne
        if (any && dtcCounter++ % 10 == 0) readFaults(obd);
        return any;
    }
}
