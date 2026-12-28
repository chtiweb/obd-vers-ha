package fr.obdversha;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    // Couleurs
    private static final int BG = 0xFF0D1117;
    private static final int CARD = 0xFF161C25;
    private static final int LINE = 0xFF2A3442;
    private static final int ACCENT = 0xFF2FD3A0;
    private static final int SKY = 0xFF4AA8FF;
    private static final int BLUE = 0xFF1E88E5;
    private static final int BLUE_DARK = 0xFF0D3B8C;
    private static final int GREEN = 0xFF3DDC84;
    private static final int RED = 0xFFFF5A5A;
    private static final int ORANGE = 0xFFFF8A4C;
    private static final int AMBER = 0xFFFFC83D;
    private static final int TEAL = 0xFF2FD3C8;
    private static final int PURPLE = 0xFFB18CFF;
    private static final int SLATE = 0xFF9AA6B3;
    private static final int GREY = 0xFF8B98A8;
    private static final int TEXT = 0xFFE8EDF3;
    private static final int TEXT2 = 0xFF9AA6B3;

    private EditText homeUrl, url, token, leaf, panda, interval, leafAh, driver, leafRange;
    private TextView logView, headerState, tokenAlert;
    private Button toggle;
    private LinearLayout settingsPanel, logPanel, carsBox, checksBox, dots;
    private LinearLayout[] pages;
    private int currentPage, downScroll;
    private Switch autoBootSwitch;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Valeurs lues dans HA (partagées entre les téléphones) : "leaf.kilometrage" -> JSON de l'état. */
    private final java.util.Map<String, org.json.JSONObject> ha = new java.util.concurrent.ConcurrentHashMap<String, org.json.JSONObject>();
    private volatile boolean visible;
    private volatile int pollGen;
    private static final String[] HA_KEYS = {"statut", "derniere_lecture", "kilometrage", "vitesse", "charge",
            "temp_moteur", "voyant_moteur", "codes_defaut", "conducteur", "soh", "batterie_12v", "prise", "tension_ecu", "nb_defauts"};
    /** Entités HA calculées (templates) affichées sur les pages. */
    private static final String[] HA_EXTRA = {"sensor.leaf_autonomie", "sensor.leaf_soc_tableau", "sensor.leaf_dernier_trajet",
            "sensor.grande_panda_dernier_trajet", "sensor.grande_panda_trajets_jour", "sensor.grande_panda_vitesse_max_jour"};

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------- petits outils de mise en page ----------

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private Drawable icon(int res, int tint, int sizeDp) {
        Drawable d = getDrawable(res).mutate();
        d.setTint(tint);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    private Button bigButton(String text, int iconRes, int color) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(TEXT);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setCompoundDrawablePadding(dp(12));
        b.setCompoundDrawables(icon(iconRes, color, 26), null, null, null);
        b.setStateListAnimator(null);
        setButtonColor(b, CARD);
        return b;
    }

    private void setButtonColor(Button b, int color) {
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), round(color, 14), null));
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 18));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private TextView sectionTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(TEXT2);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(4), dp(18), 0, dp(4));
        return t;
    }

    private LinearLayout.LayoutParams full(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(topDp), 0, 0);
        return lp;
    }

    private LinearLayout.LayoutParams half(int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        lp.setMargins(dp(leftDp), 0, 0, 0);
        return lp;
    }

    private EditText field(LinearLayout root, String label, String value, int inputType) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(TEXT2);
        t.setTextSize(13);
        t.setPadding(0, dp(10), 0, 0);
        root.addView(t);
        EditText e = new EditText(this);
        e.setText(value);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setTextColor(TEXT);
        root.addView(e);
        return e;
    }

    // ---------- écran ----------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Settings s = Settings.load(this);
        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        sv.addView(page);

        // En-tête : titre, état du service, roue dentée (réglages)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(20), dp(14), dp(8));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        android.text.SpannableString ts = new android.text.SpannableString("OBD vers HA");
        ts.setSpan(new android.text.style.ForegroundColorSpan(SKY), 4, 11, 0);
        title.setText(ts);
        title.setTextColor(TEXT);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        ht.addView(title);
        headerState = new TextView(this);
        headerState.setTextSize(11);
        headerState.setLetterSpacing(0.06f);
        headerState.setTextColor(TEXT2);
        ht.addView(headerState);
        header.addView(ht, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView gear = new ImageView(this);
        gear.setImageDrawable(icon(R.drawable.ic_cog, 0xFFCFD6DF, 28));
        gear.setScaleType(ImageView.ScaleType.CENTER);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePanel(settingsPanel); }
        });
        header.addView(gear, new LinearLayout.LayoutParams(dp(48), dp(48)));
        page.addView(header);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(10), dp(14), dp(24));
        page.addView(root);

        // Une page par voiture, on glisse de l'une à l'autre
        final android.widget.HorizontalScrollView pager = new android.widget.HorizontalScrollView(this);
        pager.setHorizontalScrollBarEnabled(false);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        carsBox = new LinearLayout(this);
        carsBox.setOrientation(LinearLayout.HORIZONTAL);
        pager.addView(carsBox);
        final int pageW = getResources().getDisplayMetrics().widthPixels - dp(28);
        pages = new LinearLayout[2];
        for (int i = 0; i < 2; i++) {
            pages[i] = new LinearLayout(this);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            carsBox.addView(pages[i], new LinearLayout.LayoutParams(pageW, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        pager.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) downScroll = pager.getScrollX();
                if (e.getAction() == android.view.MotionEvent.ACTION_UP || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    pager.post(new Runnable() { @Override public void run() {
                        int dx = pager.getScrollX() - downScroll;
                        if (dx > pageW / 6) currentPage = 1;
                        else if (dx < -pageW / 6) currentPage = 0;
                        pager.smoothScrollTo(currentPage * pageW, 0);
                        updateDots();
                    } });
                }
                return false;
            }
        });
        tokenAlert = new TextView(this);
        tokenAlert.setText("Jeton refusé par Home Assistant : les données ne sont pas envoyées. Touchez ici, collez un nouveau jeton (HA › Profil › Sécurité) puis Enregistrer.");
        tokenAlert.setTextColor(Color.WHITE);
        tokenAlert.setTextSize(14);
        tokenAlert.setTypeface(Typeface.DEFAULT_BOLD);
        tokenAlert.setPadding(dp(14), dp(12), dp(14), dp(12));
        tokenAlert.setCompoundDrawablePadding(dp(10));
        tokenAlert.setCompoundDrawables(icon(R.drawable.ic_key, Color.WHITE, 22), null, null, null);
        tokenAlert.setBackground(round(0xFFC62828, 14));
        tokenAlert.setVisibility(View.GONE);
        tokenAlert.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { settingsPanel.setVisibility(View.VISIBLE); }
        });
        root.addView(tokenAlert, full(6));
        root.addView(pager, full(4));
        dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        root.addView(dots, full(10));

        // Bouton principal
        toggle = bigButton("", R.drawable.ic_play, BG);
        toggle.setTextSize(16);
        toggle.setGravity(Gravity.CENTER);
        toggle.setMinHeight(dp(56));
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleService(); }
        });
        root.addView(toggle, full(14));

        // Fonctionnement permanent
        root.addView(sectionTitle("FONCTIONNEMENT PERMANENT"));
        LinearLayout checksCard = card();
        checksBox = new LinearLayout(this);
        checksBox.setOrientation(LinearLayout.VERTICAL);
        checksCard.addView(checksBox);
        autoBootSwitch = new Switch(this);
        autoBootSwitch.setText("Démarrer automatiquement avec le téléphone");
        autoBootSwitch.setTextColor(TEXT);
        autoBootSwitch.setTextSize(15);
        autoBootSwitch.setCompoundDrawablePadding(dp(12));
        autoBootSwitch.setCompoundDrawables(icon(R.drawable.ic_power, BLUE, 24), null, null, null);
        autoBootSwitch.setPadding(0, dp(10), 0, dp(4));
        autoBootSwitch.setChecked(s.autoBoot);
        autoBootSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton bt, boolean on) {
                Settings st = Settings.load(MainActivity.this);
                st.autoBoot = on;
                st.save(MainActivity.this);
                Toast.makeText(MainActivity.this, on ? "La surveillance redémarrera avec le téléphone"
                        : "La surveillance ne redémarrera plus avec le téléphone", Toast.LENGTH_SHORT).show();
            }
        });
        checksCard.addView(autoBootSwitch);
        root.addView(checksCard);

        // Actions
        root.addView(sectionTitle("ACTIONS"));
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        Button test = bigButton("Tester HA", R.drawable.ic_cloud, BLUE);
        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { testHa(); }
        });
        Button set = bigButton("Réglages", R.drawable.ic_cog, SLATE);
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePanel(settingsPanel); }
        });
        row1.addView(test, half(0));
        row1.addView(set, half(10));
        root.addView(row1, full(4));
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button logB = bigButton("Journal", R.drawable.ic_log, PURPLE);
        logB.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePanel(logPanel); }
        });
        Button appB = bigButton("Batterie", R.drawable.ic_battery, ORANGE);
        appB.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAppSettings(); }
        });
        row2.addView(logB, half(0));
        row2.addView(appB, half(10));
        root.addView(row2, full(10));

        // Réglages (repliés)
        settingsPanel = card();
        TextView st = new TextView(this);
        st.setText("Réglages");
        st.setTextSize(17);
        st.setTypeface(Typeface.DEFAULT_BOLD);
        st.setTextColor(TEXT);
        settingsPanel.addView(st);
        driver = field(settingsPanel, "Votre prénom (affiché comme conducteur quand ce téléphone lit la voiture)", s.driver,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        url = field(settingsPanel, "Adresse de Home Assistant (ex. https://mon-ha.duckdns.org ou http://192.168.x.x:8123)", s.haUrl, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        token = field(settingsPanel, "Jeton d'accès longue durée (Profil > Sécurité dans HA)", s.token,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        leaf = field(settingsPanel, "Adresse Bluetooth du boîtier de la Leaf, ex. AA:BB:CC:DD:EE:FF (vide = ignorée)", s.leafMac, InputType.TYPE_CLASS_TEXT);
        leafAh = field(settingsPanel, "Batterie Leaf : capacité en Ah (105.6) ou en kWh (40 ou 62)", String.valueOf(s.leafNominalAh),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        panda = field(settingsPanel, "Adresse Bluetooth du boîtier de la Grande Panda (vide = ignorée)", s.pandaMac, InputType.TYPE_CLASS_TEXT);
        homeUrl = field(settingsPanel, "Adresse locale de HA, ex. http://192.168.1.10:8123 : sur ce réseau, veille OBD après 3 min (vide = jamais)", s.homeUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        interval = field(settingsPanel, "Intervalle de lecture (secondes)", String.valueOf(s.intervalSec), InputType.TYPE_CLASS_NUMBER);
        // Réglage du calcul d'autonomie de la Leaf à partir de la valeur du tableau de bord
        leafRange = field(settingsPanel, "Autonomie affichée par la Leaf en ce moment (km) : règle le calcul de la carte", "",
                InputType.TYPE_CLASS_NUMBER);
        Button calib = bigButton("Régler l'autonomie", R.drawable.ic_speed, TEAL);
        calib.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { calibrateRange(); }
        });
        settingsPanel.addView(calib, full(8));

        Button save = bigButton("Enregistrer", R.drawable.ic_ok, GREEN);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                saveSettings();
                // L'autonomie saisie est aussi envoyée à HA en enregistrant (avant : seulement avec « Régler l'autonomie »)
                if (leafRange.getText().toString().trim().length() > 0) calibrateRange();
                togglePanel(settingsPanel);
            }
        });
        settingsPanel.addView(save, full(14));
        settingsPanel.setVisibility(s.token.isEmpty() || s.haUrl.isEmpty() || s.driver.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(settingsPanel);

        // Journal (replié)
        logPanel = card();
        logView = new TextView(this);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextSize(11);
        logView.setTextColor(TEXT);
        logView.setTextIsSelectable(true);
        logPanel.addView(logView);
        logPanel.setVisibility(View.GONE);
        root.addView(logPanel);

        setContentView(sv);
        askPermissions();
        refresh();
    }

    private void togglePanel(View p) {
        p.setVisibility(p.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        refresh();
    }

    // ---------- état des voitures ----------

    private int statusColor(String st) {
        if (st == null) return GREY;
        if (st.startsWith("voiture allumée")) return GREEN;
        if (st.startsWith("connecté") || st.startsWith("connexion")) return BLUE;
        if (st.startsWith("adaptateur")) return AMBER;
        return GREY;
    }

    private static String ago(long t) {
        if (t <= 0) return "pas encore de lecture";
        long s = (System.currentTimeMillis() - t) / 1000;
        if (s < 60) return "dernière lecture il y a " + s + " s";
        if (s < 3600) return "dernière lecture il y a " + (s / 60) + " min";
        return "dernière lecture il y a " + (s / 3600) + " h " + ((s % 3600) / 60) + " min";
    }

    private String haVal(String car, String key) {
        org.json.JSONObject o = ha.get(car + "." + key);
        if (o == null) return null;
        String st = o.optString("state", null);
        if (st == null || st.equals("unknown") || st.equals("unavailable")) return null;
        org.json.JSONObject a = o.optJSONObject("attributes");
        String unit = a == null ? null : a.optString("unit_of_measurement", null);
        return unit == null || unit.isEmpty() ? st : st + " " + unit;
    }

    private static long parseIso(String v) {
        if (v == null) return 0;
        try {
            return new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).parse(v).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Valeur la plus récente : celle de ce téléphone s'il lit la voiture, sinon celle de HA. */
    private String val(CarLink l, boolean local, String car, String key) {
        if (local && l != null && l.values.get(key) != null) return l.values.get(key);
        String h = haVal(car, key);
        if (h != null) return h;
        return l == null ? null : l.values.get(key);
    }

    private void updateDots() {
        dots.removeAllViews();
        for (int i = 0; i < 2; i++) {
            View d = new View(this);
            d.setBackground(round(i == currentPage ? SKY : 0xFF3A4350, 4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(i == currentPage ? 20 : 7), dp(7));
            lp.setMargins(dp(3), 0, dp(3), 0);
            dots.addView(d, lp);
        }
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Nombre seul d'une valeur "78134 km" -> "78 134". */
    private static String num(String v) {
        if (v == null) return "—";
        String n = v.split(" ")[0];
        try {
            double d = Double.parseDouble(n);
            if (d == Math.rint(d)) return String.format(java.util.Locale.FRANCE, "%,d", (long) d).replace(' ', ' ').replace(' ', ' ');
            return String.format(java.util.Locale.FRANCE, "%.1f", d);
        } catch (Exception e) {
            return n;
        }
    }

    private String nice(String v) {
        if (v == null) return "—";
        String[] p = v.split(" ", 2);
        return p.length == 2 ? num(p[0]) + " " + p[1] : num(v);
    }

    private String attr(String entity, String key) {
        org.json.JSONObject o = ha.get(entity);
        if (o == null || o.optJSONObject("attributes") == null || o.optJSONObject("attributes").isNull(key)) return null;
        return o.optJSONObject("attributes").optString(key, null);
    }

    private String state(String entity) {
        org.json.JSONObject o = ha.get(entity);
        if (o == null) return null;
        String st = o.optString("state", null);
        return st == null || st.equals("unknown") || st.equals("unavailable") ? null : st;
    }

    private View tile(int iconRes, int color, String label, String value) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(11), dp(12), dp(8), dp(12));
        v.setBackground(round(CARD, 16));
        ImageView i = new ImageView(this);
        i.setImageDrawable(icon(iconRes, color, 22));
        v.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView l = text(label, 11, TEXT2, false);
        l.setPadding(0, dp(8), 0, 0);
        l.setSingleLine(true);
        v.addView(l);
        TextView a = text(value == null ? "—" : value, 15, TEXT, true);
        a.setSingleLine(true);
        a.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.addView(a);
        return v;
    }

    private void addCar(LinearLayout pg, String name, String car, String mac, CarLink l, boolean isLeaf) {
        pg.removeAllViews();
        long haRead = parseIso(haVal(car, "derniere_lecture"));
        long localRead = l == null ? 0 : l.lastReadAt;
        boolean local = localRead > 0 && localRead >= haRead - 5000;
        long lastRead = Math.max(haRead, localRead);
        boolean fresh = lastRead > 0 && System.currentTimeMillis() - lastRead < 3 * 60 * 1000L;
        String haStatus = haVal(car, "statut");
        String driverName = haVal(car, "conducteur");
        if (local) driverName = Settings.load(this).driver;

        // État de la voiture
        String st;
        int stColor;
        if (l != null && (l.status.startsWith("connecté") || l.status.startsWith("voiture") || l.status.startsWith("adaptateur") || l.status.startsWith("connexion"))) {
            st = l.status + " (ce téléphone)";
            stColor = statusColor(l.status);
        } else if (fresh && haStatus != null && haStatus.startsWith("voiture")) {
            st = "en route";
            stColor = GREEN;
        } else if (l != null) {
            st = l.status;
            stColor = statusColor(l.status);
        } else {
            st = mac == null || mac.length() < 17 ? "désactivée sur ce téléphone" : "surveillance arrêtée";
            stColor = GREY;
        }

        // Grande carte : nom, conducteur, compteur, dessin de la voiture
        android.widget.FrameLayout hero = new android.widget.FrameLayout(this);
        GradientDrawable hb = new GradientDrawable();
        hb.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        hb.setColors(new int[]{0xFF3A1F2A, 0xFF1A1F29});
        hb.setGradientCenter(0.75f, 0.45f);
        hb.setGradientRadius(dp(220));
        hb.setCornerRadius(dp(22));
        hero.setBackground(hb);
        hero.setMinimumHeight(dp(200));
        ImageView carImg = new ImageView(this);
        carImg.setImageResource(isLeaf ? R.drawable.car_leaf : R.drawable.car_panda);
        carImg.setAdjustViewBounds(true);
        android.widget.FrameLayout.LayoutParams il = new android.widget.FrameLayout.LayoutParams(dp(isLeaf ? 160 : 136), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        il.setMargins(0, 0, dp(isLeaf ? 10 : 14), dp(14));
        hero.addView(carImg, il);
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.setPadding(dp(18), dp(16), dp(18), dp(16));
        ht.addView(text(name, 17, TEXT, true));
        android.text.SpannableString ss = new android.text.SpannableString("● " + st);
        ss.setSpan(new android.text.style.ForegroundColorSpan(stColor), 0, 1, 0);
        TextView stv = text("", 11, TEXT2, false);
        stv.setText(ss);
        ht.addView(stv);
        if (driverName != null && !driverName.isEmpty()) {
            TextView dv = text((fresh ? "Au volant : " : "Dernier conducteur : ") + driverName, 12, 0xFFCFD6DF, true);
            dv.setPadding(0, dp(3), 0, 0);
            ht.addView(dv);
        }
        LinearLayout big = new LinearLayout(this);
        big.setOrientation(LinearLayout.HORIZONTAL);
        big.setGravity(Gravity.BOTTOM);
        big.setPadding(0, dp(10), 0, 0);
        TextView km = text(num(val(l, local, car, "kilometrage")), 38, TEXT, true);
        km.setIncludeFontPadding(false);
        big.addView(km);
        TextView unit = text(" km", 17, 0xFFCFD6DF, true);
        unit.setPadding(0, 0, 0, dp(4));
        big.addView(unit);
        ht.addView(big);
        TextView lab = text("Compteur total  ·  " + ago(lastRead).replace("dernière lecture ", "lu "), 11.5f, TEXT2, false);
        lab.setPadding(0, dp(4), 0, 0);
        ht.addView(lab);
        hero.addView(ht);
        pg.addView(hero);

        // Alerte défaut moteur
        String mil = val(l, local, car, "voyant_moteur");
        String codes = val(l, local, car, "codes_defaut");
        boolean alert = "allumé".equals(mil) || (codes != null && !"aucun".equals(codes));
        if (alert) {
            TextView a = text("Défaut moteur : " + (codes == null || "aucun".equals(codes) ? "voyant allumé" : codes), 14, Color.WHITE, true);
            a.setPadding(dp(12), dp(10), dp(12), dp(10));
            a.setCompoundDrawablePadding(dp(8));
            a.setCompoundDrawables(icon(R.drawable.ic_warn, Color.WHITE, 20), null, null, null);
            a.setBackground(round(0xFFC62828, 14));
            pg.addView(a, full(10));
        }

        TextView h2 = text("Données en direct", 16, TEXT, true);
        h2.setPadding(dp(4), dp(16), 0, dp(8));
        pg.addView(h2);

        String speed = fresh ? nice(val(l, local, car, "vitesse")) : "—";
        View[] t;
        if (isLeaf) {
            String auto = state("sensor.leaf_autonomie");
            // Même % que le tableau de bord (HA : sensor.leaf_soc_tableau), la charge brute du calculateur est plus haute.
            String dash = state("sensor.leaf_soc_tableau");
            t = new View[]{
                    tile(R.drawable.ic_charge, GREEN, "Charge", dash != null ? num(dash) + " %" : nice(val(l, local, car, "charge"))),
                    tile(R.drawable.ic_speed, AMBER, "Vitesse", speed),
                    tile(R.drawable.ic_car, GREEN, "Autonomie", auto == null ? "—" : num(auto) + " km"),
                    tile(R.drawable.ic_battery, PURPLE, "Santé SOH", nice(val(l, local, car, "soh"))),
                    tile(R.drawable.ic_power, ORANGE, "Batterie 12 V", nice(val(l, local, car, "batterie_12v"))),
                    tile(R.drawable.ic_charge, TEAL, "Prise", val(l, local, car, "prise")),
            };
        } else {
            String nb = val(l, local, car, "nb_defauts");
            String trips = state("sensor.grande_panda_trajets_jour");
            t = new View[]{
                    tile(alert ? R.drawable.ic_warn : R.drawable.ic_ok, alert ? RED : GREEN, "Voyant moteur",
                            mil == null ? null : (alert ? "Allumé" : "Éteint")),
                    tile(R.drawable.ic_speed, AMBER, "Vitesse", speed),
                    tile(R.drawable.ic_engine, ORANGE, "Temp. moteur", nice(val(l, local, car, "temp_moteur"))),
                    tile(R.drawable.ic_power, PURPLE, "Tension", nice(val(l, local, car, "tension_ecu"))),
                    tile(R.drawable.ic_warn, RED, "Défauts", nb == null ? null : num(nb)),
                    tile(R.drawable.ic_person, SKY, "Trajets du jour", trips == null ? null : num(trips)),
            };
        }
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < 3; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(i == 0 ? 0 : dp(9), 0, 0, 0);
                row.addView(t[r * 3 + i], lp);
            }
            pg.addView(row, full(r == 0 ? 0 : 9));
        }

        // Dernier trajet (calculé par HA)
        String te = isLeaf ? "sensor.leaf_dernier_trajet" : "sensor.grande_panda_dernier_trajet";
        LinearLayout trip = new LinearLayout(this);
        trip.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable tb = round(0xFF121821, 18);
        tb.setStroke(dp(1), LINE);
        trip.setBackground(tb);
        trip.setPadding(dp(15), dp(13), dp(15), dp(13));
        TextView tt = text("Dernier trajet" + ("true".equals(attr(te, "en_cours")) ? " (en cours)" : ""), 14, TEXT, true);
        tt.setCompoundDrawablePadding(dp(8));
        tt.setCompoundDrawables(icon(R.drawable.ic_car_connected, SKY, 20), null, null, null);
        tt.setGravity(Gravity.CENTER_VERTICAL);
        trip.addView(tt);
        String dur = attr(te, "duree_min");
        String dist = state(te);
        String third, thirdLab;
        if (isLeaf) {
            String a = attr(te, "soc_depart"), b = attr(te, "soc_arrivee");
            third = a == null || b == null ? "—" : num(a).replace(",0", "") + "→" + num(b).replace(",0", "") + " %";
            thirdLab = "batterie";
        } else {
            String vm = state("sensor.grande_panda_vitesse_max_jour");
            third = vm == null ? "—" : num(vm) + " km/h";
            thirdLab = "vitesse max (jour)";
        }
        String[][] cols = {{dur == null ? "—" : num(dur) + " min", "durée"}, {dist == null ? "—" : num(dist) + " km", "distance"}, {third, thirdLab}};
        LinearLayout tr = new LinearLayout(this);
        tr.setOrientation(LinearLayout.HORIZONTAL);
        tr.setPadding(0, dp(10), 0, 0);
        for (int i = 0; i < 3; i++) {
            LinearLayout cc = new LinearLayout(this);
            cc.setOrientation(LinearLayout.VERTICAL);
            cc.setGravity(i == 0 ? Gravity.START : i == 1 ? Gravity.CENTER_HORIZONTAL : Gravity.END);
            cc.addView(text(cols[i][0], 15, TEXT, true));
            cc.addView(text(cols[i][1], 10.5f, TEXT2, false));
            tr.addView(cc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        trip.addView(tr);
        pg.addView(trip, full(12));
    }

    /** Lecture périodique des valeurs dans HA tant que l'écran est affiché. */
    private void startHaPolling() {
        final int gen = ++pollGen;
        new Thread(new Runnable() {
            @Override public void run() {
                while (visible && gen == pollGen) {
                    Settings s = Settings.load(MainActivity.this);
                    if (!s.token.isEmpty()) {
                        HaClient c = new HaClient(s.haUrl, s.token);
                        for (String car : new String[]{"leaf", "panda"}) {
                            for (String k : HA_KEYS) {
                                if (!visible) return;
                                org.json.JSONObject o = c.getState("sensor.obd_" + car + "_" + k);
                                if (o == null && k.equals("kilometrage"))
                                    o = c.getState(car.equals("leaf") ? "sensor.leaf_kilometrage_total" : "sensor.grande_panda_kilometrage_total");
                                if (o != null) ha.put(car + "." + k, o);
                            }
                        }
                        for (String e : HA_EXTRA) {
                            if (!visible) return;
                            org.json.JSONObject o = c.getState(e);
                            if (o != null) ha.put(e, o);
                        }
                        handler.post(new Runnable() { @Override public void run() { refresh(); } });
                    }
                    try { Thread.sleep(15000); } catch (InterruptedException e) { return; }
                }
            }
        }, "ha-poll").start();
    }

    private CarLink link(String key) {
        for (CarLink l : ObdService.current) if (l.key.equals(key)) return l;
        return null;
    }

    // ---------- vérifications ----------

    private void addCheck(boolean ok, int iconRes, String text, String fix, View.OnClickListener onFix) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(8), 0, dp(8));
        ImageView i = new ImageView(this);
        i.setImageDrawable(icon(iconRes, ok ? GREEN : ORANGE, 24));
        r.addView(i, new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        TextView a = new TextView(this);
        a.setText(text);
        a.setTextColor(TEXT);
        a.setTextSize(15);
        t.addView(a);
        if (!ok && fix != null) {
            TextView f = new TextView(this);
            f.setText(fix);
            f.setTextColor(ORANGE);
            f.setTextSize(12);
            f.setTypeface(Typeface.DEFAULT_BOLD);
            t.addView(f);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView st = new ImageView(this);
        st.setImageDrawable(icon(ok ? R.drawable.ic_ok : R.drawable.ic_warn, ok ? GREEN : ORANGE, 22));
        r.addView(st, new LinearLayout.LayoutParams(dp(22), dp(22)));
        if (!ok && onFix != null) r.setOnClickListener(onFix);
        checksBox.addView(r);
    }

    private boolean batteryOk() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean notifOk() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    // ---------- actions ----------

    private void saveSettings() {
        Settings s = Settings.load(this);
        s.haUrl = url.getText().toString().trim();
        s.driver = driver.getText().toString().trim();
        s.homeUrl = homeUrl.getText().toString().trim();
        s.token = token.getText().toString().trim();
        s.leafMac = Settings.normMac(leaf.getText().toString());
        s.pandaMac = Settings.normMac(panda.getText().toString());
        try { s.intervalSec = Math.max(10, Integer.parseInt(interval.getText().toString().trim())); } catch (Exception e) { s.intervalSec = 30; }
        try { s.leafNominalAh = Double.parseDouble(leafAh.getText().toString().trim().replace(',', '.')); } catch (Exception e) { s.leafNominalAh = 105.6; }
        s.save(this);
        Toast.makeText(this, "Réglages enregistrés", Toast.LENGTH_SHORT).show();
        if (ObdService.running) {
            ObdService.stop(this);
            handler.postDelayed(new Runnable() {
                @Override public void run() { ObdService.start(MainActivity.this); }
            }, 1500);
        }
    }

    /**
     * Calcule la consommation (kWh/100 km) qui donne la même autonomie que le tableau de bord
     * et l'envoie à HA (input_number.leaf_consommation), utilisée par sensor.leaf_autonomie.
     */
    private void calibrateRange() {
        final Settings s = Settings.load(this);
        final double km;
        try { km = Double.parseDouble(leafRange.getText().toString().trim().replace(',', '.')); } catch (Exception e) {
            Toast.makeText(this, "Saisissez l'autonomie affichée par la Leaf, en km", Toast.LENGTH_LONG).show();
            return;
        }
        if (km < 5 || km > 600 || s.token.isEmpty()) {
            Toast.makeText(this, "Autonomie invalide ou jeton HA manquant", Toast.LENGTH_LONG).show();
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                HaClient c = new HaClient(s.haUrl, s.token);
                String msg;
                try {
                    double soc = Double.parseDouble(c.getState("sensor.leaf_soc_tableau").getString("state"));
                    double soh = 100;
                    try { soh = Math.min(100, Double.parseDouble(c.getState("sensor.leaf_soh").getString("state"))); } catch (Exception ignored) { }
                    double conso = soc / 100.0 * 40.0 * soh / 100.0 / km * 100.0;
                    conso = Math.round(conso * 10.0) / 10.0;
                    if (conso < 8 || conso > 35) {
                        msg = "Calcul impossible (" + conso + " kWh/100 km) : vérifiez la charge et l'autonomie";
                    } else {
                        org.json.JSONObject d = new org.json.JSONObject();
                        d.put("entity_id", "input_number.leaf_consommation");
                        d.put("value", conso);
                        int code = c.callService("input_number", "set_value", d);
                        msg = code == 200 ? "Autonomie réglée : consommation " + conso + " kWh/100 km (charge " + soc + " %)"
                                : "HA a répondu " + code;
                    }
                } catch (Exception e) {
                    msg = "Charge de la Leaf inconnue dans HA : connectez-vous d'abord à la voiture";
                }
                AppLog.i("Autonomie", msg);
                final String m = msg;
                final boolean ok = msg.startsWith("Autonomie réglée");
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (ok) leafRange.setText("");
                        Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void testHa() {
        final Settings s = Settings.load(this);
        if (s.token.isEmpty()) {
            Toast.makeText(this, "Renseignez d'abord le jeton dans Réglages", Toast.LENGTH_LONG).show();
            settingsPanel.setVisibility(View.VISIBLE);
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                int code = new HaClient(s.haUrl, s.token).setState("sensor.obd_app_test",
                        new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.FRANCE).format(new java.util.Date()),
                        "OBD vers HA - test", null, null, "mdi:check");
                final String msg = (code == 200 || code == 201) ? "Connexion à Home Assistant OK"
                        : code == 401 ? "HA refuse le jeton (401) : vérifiez le jeton"
                        : code == -1 ? "HA injoignable : vérifiez l'adresse et la connexion Internet"
                        : "HA a répondu " + code;
                AppLog.i("Test", msg);
                handler.post(new Runnable() {
                    @Override public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show(); }
                });
            }
        }).start();
    }

    private void toggleService() {
        Settings s = Settings.load(this);
        if (ObdService.running) {
            s.enabled = false;
            s.save(this);
            Watchdog.cancel(this);
            ObdService.stop(this);
        } else {
            if (!hasPermissions()) {
                askPermissions();
                Toast.makeText(this, "Autorisez d'abord le Bluetooth (appareils à proximité)", Toast.LENGTH_LONG).show();
                return;
            }
            if (s.token.isEmpty()) {
                Toast.makeText(this, "Renseignez d'abord le jeton Home Assistant dans Réglages", Toast.LENGTH_LONG).show();
                settingsPanel.setVisibility(View.VISIBLE);
                return;
            }
            s.enabled = true;
            s.save(this);
            ObdService.start(this);
            if (!batteryOk()) askBatteryExemption();
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() { refresh(); }
        }, 500);
    }

    private String[] neededPermissions() {
        List<String> p = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            p.add(Manifest.permission.BLUETOOTH_SCAN);
            p.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            p.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS);
        return p.toArray(new String[0]);
    }

    private boolean hasPermissions() {
        for (String p : neededPermissions()) {
            if (p.equals(Manifest.permission.POST_NOTIFICATIONS)) continue;
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private void askPermissions() {
        List<String> missing = new ArrayList<String>();
        for (String p : neededPermissions()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        }
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 1);
    }

    private void askBatteryExemption() {
        if (batteryOk()) {
            Toast.makeText(this, "Déjà autorisé", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    /** Page Android de l'appli : Batterie > « Sans restriction », démarrage auto (Xiaomi, Huawei...). */
    private void openAppSettings() {
        Toast.makeText(this, "Batterie : choisissez « Sans restriction » (ou « Non optimisée »)", Toast.LENGTH_LONG).show();
        Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        i.setData(Uri.parse("package:" + getPackageName()));
        startActivity(i);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        refresh();
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 2000);
        }
    };

    private String appVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    private void refresh() {
        boolean on = ObdService.running;
        toggle.setText(on ? "Arrêter la lecture" : "Démarrer la lecture");
        toggle.setTextColor(on ? 0xFF2A0A0A : 0xFF06231F);
        toggle.setCompoundDrawables(icon(on ? R.drawable.ic_stop : R.drawable.ic_play, on ? 0xFF2A0A0A : 0xFF06231F, 24), null, null, null);
        setButtonColor(toggle, on ? RED : ACCENT);
        // Icône d'état : voiture (lecture active), lune (veille maison), stop (arrêtée)
        int stCol = !on ? GREY : ObdService.homeSleep ? SKY : GREEN;
        headerState.setCompoundDrawablePadding(dp(6));
        headerState.setCompoundDrawables(icon(!on ? R.drawable.ic_stop : ObdService.homeSleep ? R.drawable.ic_sleep : R.drawable.ic_car_connected, stCol, 16), null, null, null);
        headerState.setGravity(Gravity.CENTER_VERTICAL);
        android.text.SpannableString hs = new android.text.SpannableString((!on ? "LECTURE ARRÊTÉE" : ObdService.homeSleep ? "EN VEILLE (MAISON)" : "LECTURE ACTIVE") + "   ·   v" + appVersion());
        hs.setSpan(new android.text.style.ForegroundColorSpan(stCol), 0, hs.toString().indexOf("   ·"), 0);
        headerState.setText(hs);
        tokenAlert.setVisibility(HaClient.refused ? View.VISIBLE : View.GONE);

        Settings s = Settings.load(this);
        addCar(pages[0], "Nissan Leaf", "leaf", s.leafMac, link("leaf"), true);
        addCar(pages[1], "Fiat Grande Panda", "panda", s.pandaMac, link("panda"), false);
        updateDots();

        checksBox.removeAllViews();
        View.OnClickListener perm = new View.OnClickListener() { @Override public void onClick(View v) { askPermissions(); } };
        addCheck(hasPermissions(), R.drawable.ic_bluetooth, "Bluetooth autorisé", "Toucher pour autoriser", perm);
        addCheck(notifOk(), R.drawable.ic_bell, "Notification permanente", "Toucher pour autoriser", perm);
        addCheck(batteryOk(), R.drawable.ic_battery, "Arrière-plan sans restriction", "Toucher pour autoriser",
                new View.OnClickListener() { @Override public void onClick(View v) { askBatteryExemption(); } });
        View.OnClickListener openSet = new View.OnClickListener() { @Override public void onClick(View v) { settingsPanel.setVisibility(View.VISIBLE); } };
        addCheck(!s.token.isEmpty() && !HaClient.refused, R.drawable.ic_key, HaClient.refused ? "Jeton refusé par Home Assistant" : "Jeton Home Assistant", "Toucher pour en coller un nouveau", openSet);
        addCheck(!s.driver.isEmpty(), R.drawable.ic_person, s.driver.isEmpty() ? "Votre prénom (conducteur)" : "Conducteur : " + s.driver,
                "Toucher pour le saisir", openSet);

        if (logPanel.getVisibility() == View.VISIBLE) {
            List<String> lines = AppLog.snapshot();
            StringBuilder sb = new StringBuilder();
            for (int i = lines.size() - 1; i >= 0 && i >= lines.size() - 80; i--) sb.append(lines.get(i)).append('\n');
            logView.setText(sb.length() == 0 ? "(journal vide)" : sb.toString());
        }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        startHaPolling();
        handler.post(ticker);
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        handler.removeCallbacks(ticker);
    }
}
