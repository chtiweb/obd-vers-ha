package fr.obdversha;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Envoie des états à Home Assistant par l'API REST (POST /api/states/<entity_id>). */
public final class HaClient {
    private final String base;
    private final String token;

    /** Vrai quand HA a refusé le jeton (401/403) à la dernière requête. */
    public static volatile boolean refused;

    private static int note(int code) {
        if (code == 401 || code == 403) refused = true;
        else if (code >= 200 && code < 300) refused = false;
        return code;
    }

    /** Vrai si la page de HA répond à l'adresse locale (donc téléphone sur le réseau de la maison). */
    public static boolean isHome(String localUrl) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(localUrl.replaceAll("/+$", "") + "/manifest.json").openConnection();
            c.setConnectTimeout(2000);
            c.setReadTimeout(2000);
            if (c.getResponseCode() != 200) return false;
            InputStream is = c.getInputStream();
            // "Home Assistant" sits ~1.3 KB into manifest.json: read it all (capped 8 KB)
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while (out.size() < 8192 && (n = is.read(buf)) > 0) out.write(buf, 0, n);
            is.close();
            return out.toString("UTF-8").contains("Home Assistant");
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public HaClient(String base, String token) {
        String b = base == null ? "" : base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        this.base = b;
        this.token = token == null ? "" : token.trim();
    }

    /** Renvoie le code HTTP (200/201 = OK), ou -1 en cas d'erreur réseau. */
    public int setState(String entityId, Object state, String friendlyName, String unit,
                        String deviceClass, String icon) {
        HttpURLConnection c = null;
        try {
            JSONObject attrs = new JSONObject();
            if (friendlyName != null) attrs.put("friendly_name", friendlyName);
            if (unit != null) attrs.put("unit_of_measurement", unit);
            if (deviceClass != null) attrs.put("device_class", deviceClass);
            if (icon != null) attrs.put("icon", icon);
            if (unit != null) attrs.put("state_class", "measurement");
            attrs.put("source", "OBD vers HA (téléphone)");
            JSONObject body = new JSONObject();
            body.put("state", String.valueOf(state));
            body.put("attributes", attrs);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);

            c = (HttpURLConnection) new URL(base + "/api/states/" + entityId).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = note(c.getResponseCode());
            InputStream is = code < 400 ? c.getInputStream() : c.getErrorStream();
            if (is != null) {
                byte[] buf = new byte[512];
                while (is.read(buf) > 0) { /* vider */ }
                is.close();
            }
            return code;
        } catch (Exception e) {
            AppLog.i("HA", "Erreur d'envoi " + entityId + " : " + e.getMessage());
            return -1;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Lit un état (GET /api/states/<entity_id>). Renvoie null si absent ou erreur. */
    public JSONObject getState(String entityId) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + "/api/states/" + entityId).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (note(c.getResponseCode()) != 200) return null;
            InputStream is = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
            return new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Appelle un service HA (POST /api/services/<domaine>/<service>). Renvoie le code HTTP ou -1. */
    public int callService(String domain, String service, JSONObject data) {
        HttpURLConnection c = null;
        try {
            byte[] body = data.toString().getBytes(StandardCharsets.UTF_8);
            c = (HttpURLConnection) new URL(base + "/api/services/" + domain + "/" + service).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream os = c.getOutputStream();
            os.write(body);
            os.close();
            int code = note(c.getResponseCode());
            InputStream is = code < 400 ? c.getInputStream() : c.getErrorStream();
            if (is != null) { byte[] buf = new byte[512]; while (is.read(buf) > 0) { } is.close(); }
            return code;
        } catch (Exception e) {
            return -1;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
