package fr.obdversha;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

/** Journal en mémoire, affiché dans l'écran principal. */
public final class AppLog {
    private static final int MAX = 300;
    private static final LinkedList<String> LINES = new LinkedList<String>();
    private static final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm:ss", Locale.FRANCE);

    private AppLog() {}

    public static synchronized void i(String tag, String msg) {
        String line = FMT.format(new Date()) + " [" + tag + "] " + msg;
        Log.i("OBD2HA", line);
        LINES.addLast(line);
        while (LINES.size() > MAX) LINES.removeFirst();
    }

    public static synchronized List<String> snapshot() {
        return new ArrayList<String>(LINES);
    }
}
