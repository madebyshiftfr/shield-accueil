package com.shieldaccueil;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Écran d'accueil léger : bandeau (heure, météo, boutons), 4 grosses tuiles au centre,
 * 8 petites tuiles modifiables autour, et un pied de page avec stockage, RAM et raccourcis.
 * Aucune image, aucun service en arrière-plan, animations limitées au fondu et au zoom.
 */
public class MainActivity extends Activity {

    // Ville par défaut de la météo (modifiable dans l'appli en appuyant sur la météo)
    private static final String DEFAULT_CITY = "Le Mans";
    private static final String DEFAULT_LAT = "48.0061";
    private static final String DEFAULT_LON = "0.1996";
    private static final long WEATHER_EVERY_MS = 30 * 60 * 1000L;
    /** Identifiants TMDB des plateformes pour les 4 grosses tuiles (0 = pas de nouveautés). Netflix, SmartTube, Prime, Disney+. */
    private static final int[] NEWS_PROVIDER = {8, 0, 119, 337};
    private static final long NEWS_EVERY_MS = 6 * 60 * 60 * 1000L;
    private static final long UPDATE_CHECK_EVERY_MS = 15 * 60 * 1000L;
    private static final long IDLE_BEFORE_SAVER_MS = 5 * 60 * 1000L;

    // Modes anti-veille
    private static final int AWAKE_NORMAL = 0;   // la Shield suit ses propres réglages
    private static final int AWAKE_SAVER = 1;    // la télé reste allumée, horloge discrète après 5 min
    private static final int AWAKE_ALWAYS = 2;   // la télé reste allumée sur l'accueil

    private static final String PLAY_STORE = "com.android.vending";

    private static final String[] BIG_PKG = {
            "com.netflix.ninja",
            "com.teamsmart.videomanager.tv",
            "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus"};
    private static final String[] BIG_NAME = {"Netflix", "SmartTube", "Prime Video", "Disney+"};
    private static final int[] BIG_COLOR = {0xFFE50914, 0xFFD6336C, 0xFF0AA5D6, 0xFF2F6BFF};

    // Petites tuiles préréglées (slots 4 à 8) : package probable + nom pour retrouver l'appli si le package diffère.
    private static final String[] SMALL_PKG = {
            "com.plexapp.android", "", "tv.twitch.android.app", PLAY_STORE, "tv.molotov.app", "", "", ""};
    private static final String[] SMALL_NAME = {"Plex", "Free TV", "Twitch", "Play Store", "Molotov", "", "", ""};

    // Couleurs des petites tuiles (slots 4 à 11)
    private static final int[] SMALL_COLOR = {
            0xFFE5A00D, 0xFF22C55E, 0xFF9146FF, 0xFF3B82F6, 0xFF14B8A6, 0xFFEC4899, 0xFF6366F1, 0xFFF97316};

    // Mise à jour depuis le dépôt GitHub public
    private static final String UPDATE_BASE =
            "https://raw.githubusercontent.com/madebyshiftfr/shield-accueil/main/dist/";
    private static final String ACTION_INSTALL = "com.shieldaccueil.INSTALL_RESULT";

    private static final int SLOT_COUNT = 12; // 0..3 grosses, 4..7 gauche, 8..11 droite

    private static boolean introPlayed = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private PackageManager pm;
    private final Tile[] tiles = new Tile[SLOT_COUNT];
    private TextView clockView;
    private TextView dateView;
    private WeatherPill weatherView;
    private TextView updateBadge;
    private View sleepOverlay;
    private GradientDrawable glowDrawable;
    private int glowColor;
    private ValueAnimator glowAnim;
    private GradientDrawable auroraA;
    private GradientDrawable auroraB;
    private FrameLayout saverOverlay;
    private TextView saverClock;
    private TextView saverDate;
    private TextView saverWeather;
    private LinearLayout saverBox;
    private Bar storageBar;
    private Bar ramBar;
    private TextView storageText;
    private TextView ramText;
    private TextView netText;
    private long lastWeather = 0;
    private long lastUpdateCheck = 0;
    private long lastInteraction = System.currentTimeMillis();
    private int searchSeq = 0;

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.FRENCH);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE d MMMM", Locale.FRENCH);

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            clockView.setText(timeFmt.format(now));
            String d = dateFmt.format(now);
            dateView.setText(d.substring(0, 1).toUpperCase(Locale.FRENCH) + d.substring(1));
            if (System.currentTimeMillis() - lastWeather > WEATHER_EVERY_MS) {
                fetchWeather();
            }
            updateStats();
            checkIdle();
            if (saverOverlay.getVisibility() == View.VISIBLE) moveSaverClock(now);
            handler.postDelayed(this, 10000);
        }
    };

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("accueil", MODE_PRIVATE);
        pm = getPackageManager();
        setContentView(buildUi());
        showCachedWeather();
        registerReceiver(installReceiver, new IntentFilter(ACTION_INSTALL));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(installReceiver);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        lastInteraction = System.currentTimeMillis();
        applyAwakeMode();
        for (int i = 0; i < SLOT_COUNT; i++) tiles[i].bind(slotPackage(i));
        handler.removeCallbacks(tick);
        handler.post(tick);
        handler.removeCallbacks(auroraTick);
        handler.post(auroraTick);
        if (getCurrentFocus() == null) tiles[0].requestFocus();
        if (!introPlayed) {
            introPlayed = true;
            getWindow().getDecorView().post(this::playIntro);
        }
        if (!prefs.getString("tmdb_key", "").isEmpty()
                && (prefs.getInt("news_ver", 0) < 3
                || System.currentTimeMillis() - prefs.getLong("news_ts", 0) > NEWS_EVERY_MS)) {
            fetchNews();
        }
        if (System.currentTimeMillis() - lastUpdateCheck > UPDATE_CHECK_EVERY_MS) {
            lastUpdateCheck = System.currentTimeMillis();
            checkUpdate(true);
        }
        if (!prefs.getBoolean("hint_shown", false)) {
            prefs.edit().putBoolean("hint_shown", true).apply();
            Toast.makeText(this, "Astuce : OK maintenu sur une tuile pour la modifier", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(auroraTick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        hideSleep();
        hideSaver();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Appui sur la touche Accueil : on revient au début.
        hideSleep();
        hideSaver();
        tiles[0].requestFocus();
    }

    @Override
    public void onBackPressed() {
        if (saverOverlay.getVisibility() == View.VISIBLE) hideSaver();
        else if (sleepOverlay.getVisibility() == View.VISIBLE) hideSleep();
        // Sinon rien : un écran d'accueil ne se ferme pas.
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent ev) {
        lastInteraction = System.currentTimeMillis();
        if (saverOverlay != null && saverOverlay.getVisibility() == View.VISIBLE) {
            // La première touche réveille seulement l'écran de veille.
            if (ev.getAction() == KeyEvent.ACTION_UP) hideSaver();
            return true;
        }
        return super.dispatchKeyEvent(ev);
    }

    /** Résultat de l'installation d'une mise à jour. */
    private final BroadcastReceiver installReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(confirm);
                }
            } else if (status == PackageInstaller.STATUS_FAILURE_CONFLICT
                    || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
                new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("Mise à jour impossible")
                        .setMessage("La nouvelle version n'a pas la même signature. Désinstalle « Accueil » puis réinstalle-le avec Downloader (tes tuiles seront réinitialisées).")
                        .setPositiveButton("OK", null)
                        .show();
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                toast("Installation interrompue");
            }
        }
    };

    // ------------------------------------------------------------------ interface

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setClipChildren(false);

        // Fond « ambilight » : une lueur qui prend la couleur de la tuile sélectionnée.
        View glowView = new View(this);
        initGlow(glowView);
        root.addView(glowView, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(40), dp(22), dp(40), 0);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        content.addView(buildHeader(), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        bodyLp.topMargin = dp(8);
        content.addView(body, bodyLp);

        body.addView(buildColumn(4), new LinearLayout.LayoutParams(0, -1, 1f));
        body.addView(buildCenter(), new LinearLayout.LayoutParams(0, -1, 4f));
        body.addView(buildColumn(8), new LinearLayout.LayoutParams(0, -1, 1f));

        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(-1, -2);
        footLp.topMargin = dp(12);
        footLp.leftMargin = -dp(40);   // pleine largeur : on déborde du padding du contenu
        footLp.rightMargin = -dp(40);
        content.addView(buildFooter(), footLp);

        // Écran noir (bouton Veille)
        sleepOverlay = new View(this);
        sleepOverlay.setBackgroundColor(Color.BLACK);
        sleepOverlay.setVisibility(View.GONE);
        sleepOverlay.setFocusable(true);
        sleepOverlay.setClickable(true);
        sleepOverlay.setOnClickListener(v -> hideSleep());
        sleepOverlay.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_UP) hideSleep();
            return true;
        });
        root.addView(sleepOverlay, new FrameLayout.LayoutParams(-1, -1));

        // Écran de veille : horloge discrète qui change de place (la télé reste allumée)
        saverOverlay = new FrameLayout(this);
        saverOverlay.setBackgroundColor(Color.BLACK);
        saverOverlay.setVisibility(View.GONE);
        saverBox = new LinearLayout(this);
        saverBox.setOrientation(LinearLayout.VERTICAL);
        saverBox.setGravity(Gravity.CENTER_HORIZONTAL);
        saverClock = new TextView(this);
        saverClock.setTextColor(0xFF7B8798);
        saverClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 150);
        saverClock.setTypeface(font(R.font.nunito_light));
        saverClock.setIncludeFontPadding(false);
        saverClock.setGravity(Gravity.CENTER);
        saverBox.addView(saverClock, new LinearLayout.LayoutParams(-2, -2));
        saverDate = new TextView(this);
        saverDate.setTextColor(0xFF5B6678);
        saverDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        saverDate.setGravity(Gravity.CENTER);
        saverBox.addView(saverDate, new LinearLayout.LayoutParams(-2, -2));
        saverWeather = new TextView(this);
        saverWeather.setTextColor(0xFF4A5568);
        saverWeather.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        saverWeather.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, -2);
        swLp.topMargin = dp(10);
        saverBox.addView(saverWeather, swLp);
        saverOverlay.addView(saverBox, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(saverOverlay, new FrameLayout.LayoutParams(-1, -1));
        return root;
    }

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);

        LinearLayout clockCol = new LinearLayout(this);
        clockCol.setOrientation(LinearLayout.VERTICAL);

        clockView = new TextView(this);
        clockView.setTextColor(Color.parseColor("#EEF1F5"));
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        clockView.setTypeface(font(R.font.nunito_bold));
        clockView.setIncludeFontPadding(false);
        clockCol.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor(Color.parseColor("#9AA4B2"));
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        dateView.setSingleLine(true);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(-2, -2);
        dateLp.topMargin = dp(2);
        clockCol.addView(dateView, dateLp);
        bar.addView(clockCol);

        // La météo : un appui ouvre le choix de la ville.
        weatherView = new WeatherPill(this);
        weatherView.setTextColor(Color.WHITE);
        weatherView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        weatherView.setSingleLine(true);
        weatherView.setPadding(dp(16), dp(8), dp(18), dp(8));
        weatherView.setBackground(grad(Color.parseColor("#2B6CB0"), 100));
        weatherView.setForeground(ring(100));
        weatherView.setFocusable(true);
        weatherView.setClickable(true);
        weatherView.setOnClickListener(v -> forecastDialog());
        focusZoom(weatherView, 1.06f);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-2, -2);
        wLp.leftMargin = dp(18);
        bar.addView(weatherView, wLp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        addPill(bar, "Recherche", R.drawable.ic_lc_search, 0xFFDCE2EC, false, v -> openSearch());
        addPill(bar, "Réseau", R.drawable.ic_lc_wifi, 0xFFDCE2EC, false, v -> openSettings(Settings.ACTION_WIFI_SETTINGS));
        addPill(bar, "Réglages", R.drawable.ic_lc_settings, 0xFFDCE2EC, false, v -> openSettings(Settings.ACTION_SETTINGS));
        addPill(bar, "Mise à jour", R.drawable.ic_lc_refresh_cw, 0xFFDCE2EC, true, v -> checkUpdate(false));
        addPill(bar, "Veille", R.drawable.ic_lc_moon, 0xFFDCE2EC, false, v -> sleepDialog());
        return bar;
    }

    /** Pastille météo : un petit décor animé (soleil, nuages, pluie, neige, étoiles, éclairs) derrière le texte. */
    private class WeatherPill extends TextView {
        private int code = 2;
        private boolean day = true;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private Shader sunGlow;

        WeatherPill(Context c) {
            super(c);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        void setScene(int code, boolean day) {
            this.code = code;
            this.day = day;
            invalidate();
        }

        private float fract(float v) { return v - (float) Math.floor(v); }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            clip.reset();
            clip.addRoundRect(new RectF(0, 0, w, h), h / 2f, h / 2f, Path.Direction.CW);
            sunGlow = new RadialGradient(0, 0, dp(34), new int[]{0x99FFE9A0, 0x33FFC857, 0x00FFC857},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        }

        private void cloud(Canvas c, float x, float y, float s, int color) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            c.drawCircle(x, y, 7 * s, p);
            c.drawCircle(x + 9 * s, y - 4 * s, 9 * s, p);
            c.drawCircle(x + 20 * s, y, 7 * s, p);
            c.drawRoundRect(new RectF(x - 7 * s, y - 1 * s, x + 27 * s, y + 7 * s), 7 * s, 7 * s, p);
        }

        private void drift(Canvas c, int w, float t, float speed, float off, float y, float s, int color) {
            float cw = 34 * s * dp(1);
            float x = ((t * speed * dp(1) + off * w) % (w + cw * 2)) - cw;
            cloud(c, x, y, s * dp(1), color);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w > 0 && h > 0) {
                float t = (System.currentTimeMillis() % 1000000L) / 1000f;
                c.save();
                c.clipPath(clip);
                scene(c, w, h, t);
                c.restore();
                postInvalidateDelayed(60);
            }
            super.onDraw(c);
        }

        private void scene(Canvas c, int w, int h, float t) {
            boolean clear = code == 0 || code == 1;
            boolean partly = code == 1 || code == 2;
            boolean rain = code >= 51 && code <= 67 || code >= 80 && code <= 82 || code >= 95;
            boolean snow = code >= 71 && code <= 77 || code >= 85 && code <= 86;
            boolean fog = code == 45 || code == 48;
            boolean heavyCloud = code == 3 || rain || snow || fog;

            // Soleil : halo qui respire + rayons qui tournent très lentement.
            if (day && (clear || partly)) {
                float cx = w - dp(26), cy = h * 0.45f;
                float pulse = 1f + 0.06f * (float) Math.sin(t * 1.2f);
                c.save();
                c.translate(cx, cy);
                c.scale(pulse, pulse);
                p.setStyle(Paint.Style.FILL);
                p.setShader(sunGlow);
                c.drawCircle(0, 0, dp(34), p);
                p.setShader(null);
                c.restore();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1.6f));
                p.setColor(0x55FFF1B8);
                for (int i = 0; i < 10; i++) {
                    double a = t * 0.12 + i * Math.PI / 5;
                    float r0 = dp(11), r1 = dp(i % 2 == 0 ? 20 : 16);
                    c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                            cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, p);
                }
            }
            // Nuit dégagée : étoiles qui scintillent.
            if (!day && (clear || partly) ) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 12; i++) {
                    float x = fract(i * 0.6180339f + 0.13f) * w;
                    float y = fract(i * 0.3819660f + 0.29f) * h;
                    float a = 0.25f + 0.55f * (0.5f + 0.5f * (float) Math.sin(t * 1.6f + i * 1.7f));
                    p.setColor(Color.argb((int) (a * 255), 255, 255, 255));
                    c.drawCircle(x, y, dp(i % 3 == 0 ? 1.4f : 0.9f), p);
                }
            }
            // Nuages qui dérivent.
            if (partly) {
                drift(c, w, t, 4f, 0.15f, h * 0.35f, 0.8f, 0x30FFFFFF);
                drift(c, w, t, 2.5f, 0.65f, h * 0.7f, 0.6f, 0x24FFFFFF);
            }
            if (heavyCloud) {
                int col = rain || code >= 95 ? 0x40C8D2E0 : 0x33FFFFFF;
                drift(c, w, t, 3.5f, 0.0f, h * 0.30f, 0.9f, col);
                drift(c, w, t, 2.2f, 0.45f, h * 0.55f, 1.1f, col);
                drift(c, w, t, 3.0f, 0.8f, h * 0.35f, 0.8f, col);
            }
            // Brouillard : bandes translucides.
            if (fog) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) {
                    float x = (float) Math.sin(t * 0.25f + i * 2f) * dp(10);
                    p.setColor(0x22FFFFFF);
                    c.drawRoundRect(new RectF(x - dp(10), h * (0.15f + 0.28f * i), w + dp(10) + x, h * (0.15f + 0.28f * i) + dp(5)), dp(3), dp(3), p);
                }
            }
            // Pluie.
            if (rain) {
                int n = code >= 61 && code != 51 && code != 53 ? 20 : 11;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1.2f));
                p.setColor(0x80D6E8FF);
                for (int i = 0; i < n; i++) {
                    float ph = fract(t * 1.1f + i * 0.37f);
                    float x = fract(i * 0.7548776f + 0.1f) * w + ph * dp(4);
                    float y = ph * (h + dp(8)) - dp(4);
                    c.drawLine(x, y, x - dp(1.6f), y + dp(6), p);
                }
            }
            // Éclairs : un flash rapide de temps en temps.
            if (code >= 95) {
                float f = fract(t / 7f);
                if (f < 0.04f || (f > 0.07f && f < 0.095f)) {
                    c.drawColor(0x40FFFFFF);
                }
            }
            // Neige.
            if (snow) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xCCFFFFFF);
                for (int i = 0; i < 16; i++) {
                    float ph = fract(t * 0.22f + i * 0.31f);
                    float x = fract(i * 0.6180339f + 0.2f) * w + (float) Math.sin(t * 1.3f + i) * dp(4);
                    c.drawCircle(x, ph * (h + dp(6)) - dp(3), dp(i % 3 == 0 ? 1.8f : 1.2f), p);
                }
            }
        }
    }

    /** Bouton rond en verre : seule l'icône est visible, le nom se déplie quand il a le focus. */
    private void addPill(LinearLayout bar, String text, int iconRes, int accent, boolean withBadge,
                         View.OnClickListener click) {
        final LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(38));
        b.setMinimumWidth(dp(38));
        b.setPadding(dp(9), 0, dp(9), 0);
        b.setBackground(glassBg(false));

        final ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(accent);
        b.addView(ic, new LinearLayout.LayoutParams(dp(20), dp(20)));

        final TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFF0D0F12);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTypeface(font(R.font.nunito_semibold));
        t.setSingleLine(true);
        t.setVisibility(View.GONE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.leftMargin = dp(6);
        b.addView(t, tlp);

        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(click);
        b.setOutlineProvider(null);
        b.setOnFocusChangeListener((v, focused) -> {
            b.setBackground(glassBg(focused));
            ic.setColorFilter(focused ? 0xFF0D0F12 : accent);
            ic.animate().cancel();
            ic.animate().scaleX(focused ? 1.18f : 1f).scaleY(focused ? 1.18f : 1f).setDuration(240)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
            t.setVisibility(focused ? View.VISIBLE : View.GONE);
            b.setTranslationZ(focused ? dp(4) : 0);
            b.animate().setStartDelay(0).scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f)
                    .setDuration(110).start();
        });

        FrameLayout wrap = new FrameLayout(this);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        wrap.addView(b, new FrameLayout.LayoutParams(-2, -2));
        if (withBadge) {
            updateBadge = new TextView(this);
            updateBadge.setText("1");
            updateBadge.setTextColor(Color.WHITE);
            updateBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            updateBadge.setTypeface(font(R.font.nunito_bold));
            updateBadge.setGravity(Gravity.CENTER);
            GradientDrawable red = new GradientDrawable();
            red.setShape(GradientDrawable.OVAL);
            red.setColor(0xFFE53E3E);
            red.setStroke(dp(2), Color.BLACK);
            updateBadge.setBackground(red);
            updateBadge.setVisibility(View.GONE);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END);
            blp.setMargins(0, -dp(7), -dp(5), 0);
            wrap.addView(updateBadge, blp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(8);
        bar.addView(wrap, lp);
    }

    /** Fond en verre : translucide au repos, blanc quand le bouton est sélectionné. */
    private GradientDrawable glassBg(boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(100));
        if (focused) {
            g.setColor(Color.WHITE);
        } else {
            g.setColor(0x17FFFFFF);
            g.setStroke(dp(1), 0x29FFFFFF);
        }
        return g;
    }

    private View buildColumn(int firstSlot) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        for (int k = 0; k < 4; k++) {
            int slot = firstSlot + k;
            tiles[slot] = new Tile(slot, false, SMALL_COLOR[slot - 4]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            lp.setMargins(dp(10), dp(8), dp(10), dp(8));
            col.addView(tiles[slot], lp);
        }
        return col;
    }

    private View buildCenter() {
        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setClipChildren(false);
        center.setClipToPadding(false);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            for (int c = 0; c < 2; c++) {
                int slot = r * 2 + c;
                tiles[slot] = new Tile(slot, true, BIG_COLOR[slot]);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                lp.setMargins(dp(10), dp(8), dp(10), dp(8));
                row.addView(tiles[slot], lp);
            }
            center.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        return center;
    }

    // ------------------------------------------------------------------ pied de page

    /** Petite barre de remplissage dessinée à la main (aucune image). */
    private class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float frac = 0f;

        Bar(Context c) {
            super(c);
            track.setColor(0xFF262C35);
        }

        void set(float f, int color) {
            frac = Math.max(0f, Math.min(1f, f));
            fill.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float h = getHeight();
            rect.set(0, 0, getWidth(), h);
            canvas.drawRoundRect(rect, h / 2, h / 2, track);
            if (frac > 0f) {
                rect.set(0, 0, Math.max(h, getWidth() * frac), h);
                canvas.drawRoundRect(rect, h / 2, h / 2, fill);
            }
        }
    }

    private View buildFooter() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.HORIZONTAL);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setClipChildren(false);
        f.setPadding(dp(40), dp(12), dp(40), dp(12));
        f.setBackground(footerBg());

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        f.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));

        storageBar = new Bar(this);
        storageText = footText();
        left.addView(meter("Stockage", storageBar, storageText));

        ramBar = new Bar(this);
        ramText = footText();
        LinearLayout ram = meter("RAM", ramBar, ramText);
        ((LinearLayout.LayoutParams) ram.getLayoutParams()).leftMargin = dp(18);
        left.addView(ram);

        netText = footText();
        netText.setTextColor(Color.parseColor("#9AA4B2"));
        netText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, -2, 1f);
        nlp.leftMargin = dp(16);
        left.addView(netText, nlp);

        addFootPill(f, "Libérer la RAM", v -> freeRam());
        addFootPill(f, "Màj applis", v -> {
            toast("Dans le Play Store : profil, puis « Gérer les applis »");
            launch("com.android.vending", "Play Store");
        });
        addFootPill(f, "Applis", v -> openSettings(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS));
        return f;
    }

    private TextView footText() {
        TextView t = new TextView(this);
        t.setTextColor(Color.parseColor("#EEF1F5"));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setSingleLine(true);
        return t;
    }

    private LinearLayout meter(String label, Bar bar, TextView value) {
        LinearLayout m = new LinearLayout(this);
        m.setOrientation(LinearLayout.HORIZONTAL);
        m.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = footText();
        l.setTextColor(Color.parseColor("#9AA4B2"));
        l.setText(label);
        m.addView(l);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(38), dp(6));
        blp.leftMargin = dp(6);
        blp.rightMargin = dp(6);
        m.addView(bar, blp);
        m.addView(value);
        m.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        return m;
    }

    /** Bouton du pied de page : pilule gris sombre glossy avec son texte (toujours visible). */
    private void addFootPill(LinearLayout f, String text, View.OnClickListener click) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(0xFFE6EAF2);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(font(R.font.nunito_semibold));
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(footBtnBg(false));
        b.setPadding(dp(20), dp(10), dp(20), dp(10));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(click);
        b.setOutlineProvider(null);
        b.setOnFocusChangeListener((v, focused) -> {
            b.setBackground(footBtnBg(focused));
            b.setPadding(dp(20), dp(10), dp(20), dp(10));
                    });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(12);
        f.addView(b, lp);
    }

    private Drawable footBtnBg(boolean focused) {
        // Sélection : fond nettement plus clair, sans contour (rien ne peut être rogné).
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                focused ? new int[]{0xF07D879A, 0xF05B6478} : new int[]{0xCC3A404B, 0xCC262A33});
        base.setCornerRadius(dp(100));
        if (!focused) base.setStroke(dp(1), 0x26FFFFFF);
        android.graphics.drawable.InsetDrawable gl = new android.graphics.drawable.InsetDrawable(gloss(100, 0x30), dp(1));
        return new LayerDrawable(new Drawable[]{base, gl});
    }

    /** Pied de page classique : fond givré (verre dépoli sombre) et fine ligne de séparation en haut. */
    private Drawable footerBg() {
        GradientDrawable frost = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x2EA8B4C8, 0x1A8E9AB0});
        GradientDrawable line = new GradientDrawable();
        line.setColor(0x4DFFFFFF);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{frost, line});
        ld.setLayerHeight(1, dp(1));
        ld.setLayerGravity(1, Gravity.TOP);
        return ld;
    }

    private void updateStats() {
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            setMeter(storageBar, storageText, sf.getAvailableBytes(), sf.getTotalBytes(), "libres");
        } catch (Exception ignored) {
        }
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            setMeter(ramBar, ramText, mi.availMem, mi.totalMem, "libre");
        } catch (Exception ignored) {
        }
        netText.setText(networkText());
    }

    private void setMeter(Bar bar, TextView text, long free, long total, String suffix) {
        if (total <= 0) return;
        float used = 1f - (float) free / total;
        int color = used < 0.80f ? 0xFF22C55E : (used < 0.90f ? 0xFFF59E0B : 0xFFEF4444);
        bar.set(used, color);
        text.setText(formatBytes(free) + " " + suffix);
    }

    private static String formatBytes(long bytes) {
        double gb = bytes / 1073741824.0;
        if (gb < 1) return (bytes / 1048576) + " Mo";
        return String.format(Locale.FRENCH, "%.1f Go", gb);
    }

    private String networkText() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            if (n == null) return "Hors ligne";
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            String type = "Réseau";
            if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) type = "Ethernet";
            else if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) type = "Wi-Fi";
            String ip = "";
            LinkProperties lp = cm.getLinkProperties(n);
            if (lp != null) {
                for (LinkAddress la : lp.getLinkAddresses()) {
                    InetAddress a = la.getAddress();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) ip = a.getHostAddress();
                }
            }
            return ip.isEmpty() ? type : type + "  ·  " + ip;
        } catch (Exception e) {
            return "";
        }
    }

    /** Ferme les applis restées en arrière-plan pour libérer de la mémoire. */
    private void freeRam() {
        toast("Libération de la mémoire…");
        new Thread(() -> {
            try {
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long before = mi.availMem;
                for (String pkg : launchablePackages()) am.killBackgroundProcesses(pkg);
                Thread.sleep(900);
                am.getMemoryInfo(mi);
                long gained = mi.availMem - before;
                runOnUiThread(() -> {
                    updateStats();
                    if (gained > 20L * 1048576) toast("Mémoire libérée : " + (gained / 1048576) + " Mo");
                    else toast("Rien de plus à libérer pour le moment");
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Impossible de libérer la mémoire"));
            }
        }).start();
    }

    // ------------------------------------------------------------------ veille et écran de veille

    private int awakeMode() {
        return prefs.getInt("awake", AWAKE_NORMAL);
    }

    /** Tant que l'accueil est affiché, la télé ne se met pas en veille (modes 1 et 2). */
    private void applyAwakeMode() {
        if (awakeMode() == AWAKE_NORMAL) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void sleepDialog() {
        int mode = awakeMode();
        final String[] items = {
                "Écran noir maintenant",
                (mode == AWAKE_NORMAL ? "✓ " : "") + "Normal : la Shield suit ses réglages de veille",
                (mode == AWAKE_SAVER ? "✓ " : "") + "Écran de veille : horloge discrète après 5 min, la télé reste allumée",
                (mode == AWAKE_ALWAYS ? "✓ " : "") + "Toujours allumé : pas de veille tant que l'accueil est affiché"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Veille et écran")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        showSleep();
                        return;
                    }
                    prefs.edit().putInt("awake", which - 1).apply();
                    applyAwakeMode();
                    lastInteraction = System.currentTimeMillis();
                    toast(which == 1 ? "Veille normale" : (which == 2 ? "Écran de veille activé" : "Écran toujours allumé"));
                })
                .show();
    }

    /** Écran de veille maison : s'affiche après 5 minutes sans appui, seulement sur l'accueil. */
    private void checkIdle() {
        if (awakeMode() != AWAKE_SAVER) return;
        if (saverOverlay.getVisibility() == View.VISIBLE || sleepOverlay.getVisibility() == View.VISIBLE) return;
        if (!hasWindowFocus()) return; // une fenêtre de dialogue est ouverte
        if (System.currentTimeMillis() - lastInteraction > IDLE_BEFORE_SAVER_MS) showSaver();
    }

    private void showSaver() {
        moveSaverClock(new Date());
        saverOverlay.setVisibility(View.VISIBLE);
    }

    private void hideSaver() {
        if (saverOverlay != null && saverOverlay.getVisibility() == View.VISIBLE) {
            saverOverlay.setVisibility(View.GONE);
            lastInteraction = System.currentTimeMillis();
        }
    }

    /** L'horloge change de place chaque minute pour ne pas marquer l'écran. */
    private void moveSaverClock(Date now) {
        saverClock.setText(timeFmt.format(now));
        String d = dateFmt.format(now);
        saverDate.setText(d.substring(0, 1).toUpperCase(Locale.FRENCH) + d.substring(1));
        saverWeather.setText(weatherView.getText());
        int[] gravities = {Gravity.CENTER, Gravity.TOP | Gravity.START, Gravity.BOTTOM | Gravity.END,
                Gravity.TOP | Gravity.END, Gravity.BOTTOM | Gravity.START};
        int minute = (int) ((now.getTime() / 60000L) % gravities.length);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) saverBox.getLayoutParams();
        lp.gravity = gravities[minute];
        lp.setMargins(dp(80), dp(60), dp(80), dp(60));
        saverBox.setLayoutParams(lp);
    }

    // ------------------------------------------------------------------ tuiles

    /**
     * Carte sombre à dégradé de couleur : pastille ronde pour l'icône en haut à gauche,
     * nom de l'appli en bas à gauche.
     */
    private class Tile extends FrameLayout {
        final int slot;
        final boolean big;
        final int color;
        final int radius;
        final FrameLayout chip;
        final ImageView icon;
        final TextView letter;
        final TextView label;
        ImageView poster;
        View scrim;
        TextView sub;
        View shine;
        FrameLayout shineBox;

        Tile(int slot, boolean big, int color) {
            super(MainActivity.this);
            this.slot = slot;
            this.big = big;
            this.color = color;
            this.radius = big ? 22 : 16;
            setFocusable(true);
            setClickable(true);
            setLongClickable(true);
            setClipChildren(false);
            setBackground(card(color, radius, false));
            setForeground(ring(radius));
            focusZoom(this, big ? 1.04f : 1.07f, () -> { setGlow(color); playShine(); });

            int pad = dp(big ? 18 : 10);
            int chipSize = dp(big ? 52 : 34);

            chip = new FrameLayout(MainActivity.this);
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setShape(GradientDrawable.OVAL);
            chipBg.setColor(0x33FFFFFF);
            chipBg.setStroke(dp(1), 0x44FFFFFF);
            chip.setBackground(chipBg);
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(chipSize, chipSize, Gravity.TOP | Gravity.START);
            clp.setMargins(pad, pad, 0, 0);
            addView(chip, clp);

            int inner = dp(big ? 4 : 3);
            icon = new ImageView(MainActivity.this);
            icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            icon.setClipToOutline(true);
            icon.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(-1, -1);
            ilp.setMargins(inner, inner, inner, inner);
            chip.addView(icon, ilp);

            letter = new TextView(MainActivity.this);
            letter.setTextColor(Color.WHITE);
            letter.setTextSize(TypedValue.COMPLEX_UNIT_SP, big ? 22 : 15);
            letter.setTypeface(font(R.font.nunito_bold));
            letter.setGravity(Gravity.CENTER);
            chip.addView(letter, new FrameLayout.LayoutParams(-1, -1));

            label = new TextView(MainActivity.this);
            label.setTextColor(Color.WHITE);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, big ? 30 : 11);
            label.setTypeface(font(big ? R.font.nunito_bold : R.font.nunito_semibold));
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.START);
            llp.setMargins(pad, 0, pad, pad);
            addView(label, llp);

            if (big) {
                poster = new ImageView(MainActivity.this);
                poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
                poster.setAlpha(0.9f);
                poster.setClipToOutline(true);
                final float rad = dp(radius);
                poster.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
                    }
                });
                poster.setVisibility(GONE);
                addView(poster, 0, new FrameLayout.LayoutParams(-1, -1));
                scrim = new View(MainActivity.this);
                GradientDrawable sg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x22000000, 0x00000000, 0xCC000000});
                sg.setCornerRadius(rad);
                scrim.setBackground(sg);
                scrim.setVisibility(GONE);
                addView(scrim, 1, new FrameLayout.LayoutParams(-1, -1));
                sub = new TextView(MainActivity.this);
                sub.setTextColor(0xFFE6EAF2);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                sub.setTypeface(font(R.font.nunito_semibold));
                sub.setSingleLine(true);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sub.setVisibility(GONE);
                FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.START);
                slp.setMargins(pad, 0, pad, pad + dp(40));
                addView(sub, slp);
            }

            // Reflet de lumière : une bande diagonale qui balaye la tuile quand elle est sélectionnée (une seule fois).
            shineBox = new FrameLayout(MainActivity.this);
            shineBox.setClipToOutline(true);
            final float srad = dp(radius);
            shineBox.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), srad);
                }
            });
            shine = new View(MainActivity.this);
            shine.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF}));
            shine.setRotation(16f);
            shine.setVisibility(INVISIBLE);
            shineBox.addView(shine, new FrameLayout.LayoutParams(dp(90), dp(700), Gravity.START | Gravity.CENTER_VERTICAL));
            addView(shineBox, big ? 2 : 0, new FrameLayout.LayoutParams(-1, -1));

            setOnClickListener(v -> {
                String pkg = slotPackage(slot);
                if (pkg.isEmpty() && (prefs.contains("slot" + slot) || defaultName(slot).isEmpty())) {
                    chooseApp(slot);
                } else {
                    // Petit zoom-fondu avant de lancer l'appli.
                    final float base = big ? 1.04f : 1.07f;
                    animate().cancel();
                    animate().scaleX(base * 1.07f).scaleY(base * 1.07f).alpha(0.7f).setDuration(120)
                            .withEndAction(() -> {
                                launch(pkg, defaultName(slot));
                                setAlpha(1f);
                                setScaleX(base);
                                setScaleY(base);
                            }).start();
                }
            });
            setOnLongClickListener(v -> {
                editMenu(slot);
                return true;
            });
        }

        private void show(CharSequence text, Drawable ic, int bg) {
            setBackground(card(bg, radius, false));
            label.setTextColor(Color.WHITE);
            label.setText(text);
            chip.setVisibility(VISIBLE);
            icon.setImageDrawable(ic);
            if (ic == null) {
                letter.setVisibility(VISIBLE);
                String t = text.toString().trim();
                letter.setText(t.isEmpty() ? "" : t.substring(0, 1).toUpperCase(Locale.FRENCH));
            } else {
                letter.setVisibility(GONE);
            }
        }

        void playShine() {
            if (shine == null || getWidth() == 0) return;
            shine.animate().cancel();
            shine.setVisibility(VISIBLE);
            shine.setTranslationX(-dp(120));
            shine.animate().translationX(getWidth() + dp(40)).setDuration(520)
                    .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                    .withEndAction(() -> shine.setVisibility(INVISIBLE)).start();
        }

        /** Léger enfoncement quand on appuie sur OK. */
        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (getWidth() == 0) return;
            float base = isFocused() ? (big ? 1.04f : 1.07f) : 1f;
            animate().scaleX(pressed ? base * 0.96f : base).scaleY(pressed ? base * 0.96f : base)
                    .setDuration(90).start();
        }

        /** Affiche la nouveauté de la plateforme (affiche + titre) si on en a une et que la tuile est celle d'origine. */
        void applyNews() {
            if (!big || poster == null) return;
            boolean ok = false;
            boolean withSub = true;
            boolean hasKey = !prefs.getString("tmdb_key", "").isEmpty();
            if (hasKey && !prefs.contains("slot" + slot)) {
                if (NEWS_PROVIDER[slot] <= 0) {
                    // SmartTube : image fixe livrée dans l'appli (assets/smarttube.jpg), sans lien avec TMDB.
                    try (InputStream in = getAssets().open("smarttube.jpg")) {
                        Bitmap bmp = BitmapFactory.decodeStream(in);
                        if (bmp != null) {
                            poster.setImageBitmap(bmp);
                            ok = true;
                            withSub = false;
                        }
                    } catch (Exception ignored) {
                    }
                } else {
                    String title = prefs.getString("news_title_" + slot, "");
                    File f = new File(getFilesDir(), "news_" + slot + ".jpg");
                    if (!title.isEmpty() && f.exists()) {
                        Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                        if (bmp != null) {
                            poster.setImageBitmap(bmp);
                            sub.setText("Nouveau · " + title);
                            ok = true;
                        }
                    }
                }
            }
            poster.setVisibility(ok ? VISIBLE : GONE);
            scrim.setVisibility(ok ? VISIBLE : GONE);
            sub.setVisibility(ok && withSub ? VISIBLE : GONE);
            if (!ok) poster.setImageDrawable(null);
        }

        void bind(String pkg) {
            bindInner(pkg);
            applyNews();
        }

        private void bindInner(String pkg) {
            if (pkg.isEmpty() && !prefs.contains("slot" + slot) && !defaultName(slot).isEmpty()) {
                // Préréglage pas encore installé : on montre son nom.
                show(defaultName(slot), null, color);
                return;
            }
            if (pkg.isEmpty()) {
                setBackground(card(Color.parseColor("#1B2028"), radius, true));
                chip.setVisibility(GONE);
                label.setTextColor(Color.parseColor("#9AA4B2"));
                label.setText("+  Ajouter");
                return;
            }
            try {
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                show(pm.getApplicationLabel(ai), pm.getApplicationIcon(ai), color);
            } catch (PackageManager.NameNotFoundException e) {
                // Appli pas installée : on garde le nom prévu, un appui ouvre le Play Store.
                String dn = defaultName(slot);
                show(!dn.isEmpty() && !prefs.contains("slot" + slot) ? dn : pkg, null, color);
            }
        }
    }

    /** Apparition douce des tuiles au premier lancement : fondu et léger glissement. */
    private void playIntro() {
        float dy = dp(14);
        for (int i = 0; i < SLOT_COUNT; i++) {
            Tile t = tiles[i];
            t.setAlpha(0f);
            t.setTranslationY(dy);
            t.animate().alpha(1f).translationY(0f).setStartDelay(i * 40L).setDuration(300).start();
        }
        // Sécurité : si les animations sont coupées sur la Shield, tout reste visible.
        handler.postDelayed(() -> {
            for (Tile t : tiles) {
                t.setAlpha(1f);
                t.setTranslationY(0f);
            }
        }, 1600);
    }

    // ------------------------------------------------------------------ données des tuiles

    private String slotPackage(int slot) {
        if (prefs.contains("slot" + slot)) return prefs.getString("slot" + slot, "");
        if (slot < 4) {
            if (isInstalled(BIG_PKG[slot])) return BIG_PKG[slot];
            String found = findByLabel(BIG_NAME[slot]);
            if (found == null && slot == 2) found = findByLabel("Prime");
            return found != null ? found : BIG_PKG[slot];
        }
        String pkg = SMALL_PKG[slot - 4];
        String name = SMALL_NAME[slot - 4];
        if (name.isEmpty()) return "";
        if (isInstalled(pkg)) return pkg;
        String found = findByLabel(name);
        return found != null ? found : pkg;
    }

    private boolean isInstalled(String pkg) {
        if (pkg.isEmpty()) return false;
        try {
            pm.getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Cherche une appli installée dont le nom contient le texte donné. */
    private String findByLabel(String text) {
        String q = text.toLowerCase(Locale.FRENCH);
        for (Entry e : installedApps()) {
            if (e.label.toString().toLowerCase(Locale.FRENCH).contains(q)) return e.pkg;
        }
        return null;
    }

    /** Nom prévu pour une tuile préréglée qui n'est pas installée. */
    private String defaultName(int slot) {
        if (slot < 4) return BIG_NAME[slot];
        return SMALL_NAME[slot - 4];
    }

    private void setSlot(int slot, String pkg) {
        prefs.edit().putString("slot" + slot, pkg).apply();
        tiles[slot].bind(pkg);
    }

    private void editMenu(int slot) {
        final boolean big = slot < 4;
        final String[] items = big
                ? new String[]{"Changer d'appli", "Retirer", "Nouveautés (clé TMDB)"}
                : new String[]{"Changer d'appli", "Retirer"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Cette tuile")
                .setItems(items, (d, which) -> {
                    if (which == 0) chooseApp(slot);
                    else if (which == 1) setSlot(slot, "");
                    else newsDialog();
                })
                .show();
    }

    // ------------------------------------------------------------------ choix d'une appli

    private static class Entry {
        String pkg;
        CharSequence label;
        ResolveInfo info;
        Drawable icon;
    }

    private void chooseApp(int slot) {
        final List<Entry> entries = installedApps();
        ListView list = new ListView(this);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return entries.size() + 1; }
            @Override public Object getItem(int i) { return null; }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(8), dp(16), dp(8));
                ImageView ic = new ImageView(MainActivity.this);
                row.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));
                TextView tv = new TextView(MainActivity.this);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.leftMargin = dp(16);
                row.addView(tv, lp);
                if (i == 0) {
                    tv.setText("Installer une appli (Play Store)");
                    tv.setTextColor(Color.parseColor("#7CC4FF"));
                } else {
                    Entry e = entries.get(i - 1);
                    if (e.icon == null) e.icon = e.info.loadIcon(pm);
                    tv.setText(e.label);
                    ic.setImageDrawable(e.icon);
                }
                return row;
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Choisir une appli")
                .setView(list)
                .create();
        list.setOnItemClickListener((p, v, pos, id) -> {
            dialog.dismiss();
            if (pos == 0) launch(PLAY_STORE);
            else setSlot(slot, entries.get(pos - 1).pkg);
        });
        dialog.show();
    }

    /** Applis lançables (sans charger les icônes, pour rester rapide). */
    private List<Entry> installedApps() {
        Set<String> seen = new HashSet<>();
        List<Entry> out = new ArrayList<>();
        String[] cats = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : cats) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                Entry e = new Entry();
                e.pkg = pkg;
                e.label = ri.loadLabel(pm);
                e.info = ri;
                out.add(e);
            }
        }
        Collections.sort(out, (a, b) -> a.label.toString().compareToIgnoreCase(b.label.toString()));
        return out;
    }

    private List<String> launchablePackages() {
        Set<String> seen = new HashSet<>();
        String[] cats = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : cats) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (!pkg.equals(getPackageName())) seen.add(pkg);
            }
        }
        return new ArrayList<>(seen);
    }

    // ------------------------------------------------------------------ actions

    private void launch(String pkg) {
        launch(pkg, "");
    }

    private void launch(String pkg, String name) {
        Intent in = pkg.isEmpty() ? null : pm.getLeanbackLaunchIntentForPackage(pkg);
        if (in == null && !pkg.isEmpty()) in = pm.getLaunchIntentForPackage(pkg);
        if (in == null) {
            openStore(pkg, name);
            return;
        }
        in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(in);
        } catch (Exception e) {
            toast("Impossible d'ouvrir cette appli");
        }
    }

    private void openStore(String pkg, String name) {
        if (pkg.equals(BIG_PKG[1])) {
            // SmartTube n'est pas dans le Play Store : il s'installe avec Downloader.
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("SmartTube n'est pas installée")
                    .setMessage("SmartTube n'existe pas sur le Play Store. Ouvre Downloader et tape le code 28544, ou l'adresse github.com/yuliskov/SmartTube/releases, puis installe-la. La tuile fonctionnera ensuite toute seule.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        try {
            // Préréglage sans package sûr : on cherche par nom dans le Play Store.
            Uri uri = pkg.isEmpty() ? Uri.parse("market://search?q=" + Uri.encode(name))
                    : Uri.parse("market://details?id=" + pkg);
            Intent in = new Intent(Intent.ACTION_VIEW, uri);
            in.setPackage(PLAY_STORE);
            in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(in);
        } catch (Exception e) {
            toast("Appli non installée et Play Store introuvable");
        }
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                toast("Réglages introuvables");
            }
        }
    }

    private void openSearch() {
        try {
            startActivity(new Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                toast("Recherche indisponible");
            }
        }
    }

    /** Écran noir : n'importe quelle touche le ferme. */
    private void showSleep() {
        sleepOverlay.setVisibility(View.VISIBLE);
        sleepOverlay.requestFocus();
    }

    private void hideSleep() {
        if (sleepOverlay != null && sleepOverlay.getVisibility() == View.VISIBLE) {
            sleepOverlay.setVisibility(View.GONE);
            tiles[0].requestFocus();
        }
    }

    // ------------------------------------------------------------------ mise à jour

    /** Vérifie la version. En mode silencieux, ne fait qu'afficher ou cacher le badge « 1 ». */
    private void checkUpdate(boolean silent) {
        if (!silent) toast("Recherche de mise à jour…");
        new Thread(() -> {
            try {
                int remote = Integer.parseInt(httpGet(UPDATE_BASE + "version.txt").trim());
                int local = (int) pm.getPackageInfo(getPackageName(), 0).getLongVersionCode();
                runOnUiThread(() -> {
                    boolean newer = remote > local;
                    setBadge(newer);
                    if (silent) return;
                    if (newer) askInstall();
                    else toast("Déjà à jour");
                });
            } catch (Exception e) {
                if (!silent) runOnUiThread(() -> toast("Mise à jour impossible : vérifie la connexion"));
            }
        }).start();
    }

    private void setBadge(boolean show) {
        if (updateBadge == null) return;
        boolean wasHidden = updateBadge.getVisibility() != View.VISIBLE;
        updateBadge.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show && wasHidden) {
            // Deux petites pulsations, puis le badge reste fixe.
            android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder(updateBadge,
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.3f, 1f),
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.3f, 1f));
            a.setDuration(500);
            a.setRepeatCount(1);
            a.start();
        }
    }

    private void askInstall() {
        if (!pm.canRequestPackageInstalls()) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Autorisation nécessaire")
                    .setMessage("Une nouvelle version est disponible. Autorise « Accueil » à installer des applis, puis reviens et appuie de nouveau sur Mise à jour.")
                    .setPositiveButton("Ouvrir les réglages", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception e) {
                            toast("Réglages introuvables");
                        }
                    })
                    .setNegativeButton("Plus tard", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Mise à jour disponible")
                .setMessage("Télécharger et installer la nouvelle version ?")
                .setPositiveButton("Installer", (d, w) -> downloadAndInstall())
                .setNegativeButton("Plus tard", null)
                .show();
    }

    private void downloadAndInstall() {
        toast("Téléchargement…");
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(UPDATE_BASE + "Accueil-Shield.apk").openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(20000);
                PackageInstaller installer = pm.getPackageInstaller();
                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                int id = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    try (InputStream in = c.getInputStream();
                         OutputStream out = session.openWrite("update.apk", 0, -1)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        session.fsync(out);
                    }
                    Intent result = new Intent(ACTION_INSTALL).setPackage(getPackageName());
                    PendingIntent pi = PendingIntent.getBroadcast(this, id, result,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                    session.commit(pi.getIntentSender());
                }
            } catch (Exception e) {
                runOnUiThread(() -> toast("Téléchargement impossible"));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ nouveautés des plateformes (TMDB)

    private void newsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(8), dp(24), dp(4));
        TextView info = new TextView(this);
        info.setText("Affiche une nouveauté de la plateforme sur la tuile (Netflix, Prime Video, Disney+).\n\n"
                + "Il faut une clé gratuite : themoviedb.org, Paramètres, API.\n\n"
                + "Ce produit utilise l'API TMDB mais n'est ni approuvé ni certifié par TMDB.");
        info.setTextColor(0xFFB8C0CC);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        box.addView(info, new LinearLayout.LayoutParams(-1, -2));
        StringBuilder st = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (NEWS_PROVIDER[i] <= 0) continue;
            String v = prefs.getString("news_status_" + i, "");
            if (!v.isEmpty()) st.append(BIG_NAME[i]).append(" : ").append(v).append('\n');
        }
        if (st.length() > 0) {
            TextView stat = new TextView(this);
            stat.setText("Dernière recherche :\n" + st);
            stat.setTextColor(0xFF8FA0B8);
            stat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            stat.setPadding(0, dp(8), 0, dp(4));
            box.addView(stat, new LinearLayout.LayoutParams(-1, -2));
        }
        final EditText input = new EditText(this);
        input.setHint("Clé API TMDB");
        input.setSingleLine(true);
        input.setText(prefs.getString("tmdb_key", ""));
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Nouveautés")
                .setView(box)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    String k = input.getText().toString().trim();
                    prefs.edit().putString("tmdb_key", k).putLong("news_ts", 0).apply();
                    if (k.isEmpty()) {
                        for (Tile t : tiles) t.applyNews();
                    } else {
                        toast("Recherche des nouveautés…");
                        fetchNews();
                    }
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    /** Cherche des titres récents d'une plateforme : films en streaming, puis films sans filtre d'offre, puis séries. */
    private List<JSONObject> findNews(String key, int provider, String today) throws Exception {
        String base = "https://api.themoviedb.org/3/discover/%s?api_key=" + key
                + "&language=fr-FR&watch_region=FR&with_watch_providers=" + provider;
        String[] urls = {
                String.format(base, "movie") + "&with_watch_monetization_types=flatrate&sort_by=primary_release_date.desc"
                        + "&primary_release_date.lte=" + today + "&vote_count.gte=10",
                String.format(base, "movie") + "&sort_by=primary_release_date.desc"
                        + "&primary_release_date.lte=" + today + "&vote_count.gte=5",
                String.format(base, "tv") + "&sort_by=first_air_date.desc"
                        + "&first_air_date.lte=" + today + "&vote_count.gte=5",
                String.format(base, "movie") + "&sort_by=popularity.desc",
                String.format(base, "tv") + "&sort_by=popularity.desc",
                // Dernier recours : sans région (certains catalogues ne sont pas déclarés pour la France).
                "https://api.themoviedb.org/3/discover/movie?api_key=" + key + "&language=fr-FR&with_watch_providers="
                        + provider + "&sort_by=popularity.desc",
                "https://api.themoviedb.org/3/discover/tv?api_key=" + key + "&language=fr-FR&with_watch_providers="
                        + provider + "&sort_by=popularity.desc"
        };
        Exception last = null;
        for (String u : urls) {
            try {
                JSONArray res = new JSONObject(httpGet(u)).getJSONArray("results");
                List<JSONObject> ok = new ArrayList<>();
                for (int i = 0; i < res.length() && ok.size() < 6; i++) {
                    JSONObject m = res.getJSONObject(i);
                    if (!m.isNull("backdrop_path") && !m.optString("backdrop_path").isEmpty()) ok.add(m);
                }
                if (!ok.isEmpty()) return ok;
            } catch (Exception e) {
                last = e;
            }
        }
        if (last != null) throw last;
        return new ArrayList<>();
    }

    private void fetchNews() {
        final String key = prefs.getString("tmdb_key", "");
        if (key.isEmpty()) return;
        prefs.edit().putLong("news_ts", System.currentTimeMillis()).putInt("news_ver", 3).apply();
        new Thread(() -> {
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            int day = (int) (System.currentTimeMillis() / 86400000L);
            StringBuilder missing = new StringBuilder();
            boolean netFail = false;
            for (int slot = 0; slot < 4; slot++) {
                if (NEWS_PROVIDER[slot] <= 0) continue; // SmartTube : image fixe fournie avec l'appli
                try {
                    List<JSONObject> ok = findNews(key, NEWS_PROVIDER[slot], today);
                    if (ok.isEmpty()) {
                        prefs.edit().putString("news_status_" + slot, "aucun résultat").apply();
                        if (missing.length() > 0) missing.append(", ");
                        missing.append(BIG_NAME[slot]);
                        continue;
                    }
                    JSONObject pick = ok.get(day % ok.size());
                    byte[] img = httpGetBytes("https://image.tmdb.org/t/p/w780" + pick.getString("backdrop_path"));
                    File out = new File(getFilesDir(), "news_" + slot + ".jpg");
                    try (FileOutputStream fo = new FileOutputStream(out)) {
                        fo.write(img);
                    }
                    String ttl = pick.optString("title", pick.optString("name", ""));
                    prefs.edit().putString("news_title_" + slot, ttl).putString("news_kind_" + slot, "Nouveau")
                            .putString("news_status_" + slot, "OK : " + ttl).apply();
                    final int s2 = slot;
                    runOnUiThread(() -> tiles[s2].applyNews());
                } catch (Exception e) {
                    prefs.edit().putString("news_status_" + slot, "erreur : " + e.getClass().getSimpleName()
                            + " " + String.valueOf(e.getMessage())).apply();
                    netFail = true;
                    if (missing.length() > 0) missing.append(", ");
                    missing.append(BIG_NAME[slot]);
                }
            }
            if (missing.length() > 0) {
                prefs.edit().putLong("news_ts", System.currentTimeMillis() - NEWS_EVERY_MS + 15 * 60 * 1000L).apply();
                final String msg = (netFail ? "Nouveautés impossibles pour : " : "Aucune nouveauté trouvée pour : ") + missing
                        + (netFail ? " (vérifie la clé TMDB et la connexion)" : "");
                runOnUiThread(() -> toast(msg));
            }
        }).start();
    }

    private byte[] httpGetBytes(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ météo et choix de la ville

    private String cityName() {
        return prefs.getString("city_name", DEFAULT_CITY);
    }

    private void showCachedWeather() {
        String cached = prefs.getString("weather", "");
        weatherView.setText(cached.isEmpty() ? "--°  " + cityName() : cached);
        weatherView.setBackground(grad(prefs.getInt("weather_color", 0xFF2B6CB0), 100));
        setWeatherIcon(prefs.getInt("weather_icon", R.drawable.ic_lc_cloud_sun));
        weatherView.setScene(prefs.getInt("weather_code", 2), prefs.getBoolean("weather_day", true));
    }

    private void fetchWeather() {
        lastWeather = System.currentTimeMillis();
        final String lat = prefs.getString("city_lat", DEFAULT_LAT);
        final String lon = prefs.getString("city_lon", DEFAULT_LON);
        final String city = cityName();
        new Thread(() -> {
            try {
                String json = httpGet("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=4&timezone=auto");
                JSONObject cur = new JSONObject(json).getJSONObject("current");
                long t = Math.round(cur.getDouble("temperature_2m"));
                int code = cur.getInt("weather_code");
                boolean day = cur.optInt("is_day", 1) == 1;
                String text = t + "°  " + weatherText(code) + "  ·  " + city;
                final int wicon = weatherIcon(code, day);
                final int wcolor = weatherColor(code, day);
                StringBuilder fc = new StringBuilder();
                try {
                    JSONObject daily = new JSONObject(json).getJSONObject("daily");
                    JSONArray days = daily.getJSONArray("time");
                    JSONArray codes = daily.getJSONArray("weather_code");
                    JSONArray tmax = daily.getJSONArray("temperature_2m_max");
                    JSONArray tmin = daily.getJSONArray("temperature_2m_min");
                    SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.FRENCH);
                    SimpleDateFormat out = new SimpleDateFormat("EEEE", Locale.FRENCH);
                    for (int i = 0; i < days.length(); i++) {
                        String name;
                        if (i == 0) name = "Aujourd'hui";
                        else if (i == 1) name = "Demain";
                        else {
                            name = out.format(in.parse(days.getString(i)));
                            name = name.substring(0, 1).toUpperCase(Locale.FRENCH) + name.substring(1);
                        }
                        if (i > 0) fc.append('\n');
                        fc.append(name).append('|').append(weatherText(codes.getInt(i))).append('|')
                                .append(Math.round(tmin.getDouble(i))).append("° / ")
                                .append(Math.round(tmax.getDouble(i))).append('°');
                    }
                } catch (Exception ignored) {
                    fc.setLength(0);
                }
                prefs.edit().putString("weather", text).putInt("weather_color", wcolor).putInt("weather_icon", wicon).putInt("weather_code", code).putBoolean("weather_day", day).putString("forecast", fc.toString()).apply();
                runOnUiThread(() -> { weatherView.setText(text); weatherView.setBackground(grad(wcolor, 100)); setWeatherIcon(wicon); weatherView.setScene(code, day); });
            } catch (Exception e) {
                lastWeather = System.currentTimeMillis() - WEATHER_EVERY_MS + 5 * 60 * 1000L; // on réessaie dans 5 min
            }
        }).start();
    }

    /** Pictogramme Lucide du temps (lune la nuit quand le ciel est dégagé). */
    private static int weatherIcon(int code, boolean day) {
        if (code == 0) return day ? R.drawable.ic_lc_sun : R.drawable.ic_lc_moon;
        if (code <= 2) return day ? R.drawable.ic_lc_cloud_sun : R.drawable.ic_lc_cloud_moon;
        if (code == 3) return R.drawable.ic_lc_cloud;
        if (code == 45 || code == 48) return R.drawable.ic_lc_cloud_fog;
        if (code >= 51 && code <= 57) return R.drawable.ic_lc_cloud_drizzle;
        if (code >= 61 && code <= 67) return R.drawable.ic_lc_cloud_rain;
        if (code >= 71 && code <= 77) return R.drawable.ic_lc_snowflake;
        if (code >= 80 && code <= 82) return R.drawable.ic_lc_cloud_rain;
        if (code >= 85 && code <= 86) return R.drawable.ic_lc_cloud_snow;
        if (code >= 95) return R.drawable.ic_lc_cloud_lightning;
        return R.drawable.ic_lc_cloud;
    }

    private void setWeatherIcon(int res) {
        Drawable d = getDrawable(res).mutate();
        d.setTint(Color.WHITE);
        d.setBounds(0, 0, dp(18), dp(18));
        weatherView.setCompoundDrawables(d, null, null, null);
        weatherView.setCompoundDrawablePadding(dp(7));
    }

    /** Couleur de la pastille selon le temps. */
    private static int weatherColor(int code, boolean day) {
        if (code >= 95) return 0xFF5B3FA8;
        if (code >= 71 && code <= 77 || code >= 85 && code <= 86) return 0xFF5B8DB8;
        if (code >= 51 && code <= 67 || code >= 80 && code <= 82) return 0xFF3B5E8C;
        if (code == 45 || code == 48 || code == 3) return 0xFF5A6678;
        if (!day) return 0xFF2A2F7A;
        if (code == 0) return 0xFF2B7BD6;
        return 0xFF3F7FB5;
    }

    private static String weatherText(int code) {
        if (code == 0) return "Dégagé";
        if (code <= 2) return "Peu nuageux";
        if (code == 3) return "Couvert";
        if (code == 45 || code == 48) return "Brouillard";
        if (code >= 51 && code <= 57) return "Bruine";
        if (code >= 61 && code <= 67) return "Pluie";
        if (code >= 71 && code <= 77) return "Neige";
        if (code >= 80 && code <= 82) return "Averses";
        if (code >= 85 && code <= 86) return "Averses de neige";
        if (code >= 95) return "Orage";
        return "Variable";
    }

    /** Prévisions : aujourd'hui + 3 jours, avec un bouton pour changer de ville. */
    private void forecastDialog() {
        String fc = prefs.getString("forecast", "");
        if (fc.isEmpty()) {
            cityDialog();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(8), dp(24), dp(4));
        for (String line : fc.split("\n")) {
            String[] p = line.split("\\|");
            if (p.length < 3) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, dp(7));
            row.addView(forecastCell(p[0], 15, true), new LinearLayout.LayoutParams(dp(130), -2));
            row.addView(forecastCell(p[1], 15, false), new LinearLayout.LayoutParams(dp(150), -2));
            row.addView(forecastCell(p[2], 15, true), new LinearLayout.LayoutParams(-2, -2));
            box.addView(row);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Météo · " + cityName())
                .setView(box)
                .setPositiveButton("Changer de ville", (d, w) -> cityDialog())
                .setNegativeButton("Fermer", null)
                .show();
    }

    private TextView forecastCell(String text, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(bold ? Color.WHITE : 0xFFB8C0CC);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(font(R.font.nunito_semibold));
        return t;
    }

    /** Choix de la ville : on tape un nom, la liste vient d'Open-Meteo. */
    private void cityDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        EditText input = new EditText(this);
        input.setHint("Tape le nom d'une ville");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));

        final List<String> labels = new ArrayList<>();
        final List<String[]> found = new ArrayList<>(); // nom, latitude, longitude
        final ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        box.addView(list, new LinearLayout.LayoutParams(-1, dp(220)));

        final AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Ville de la météo")
                .setView(box)
                .setNegativeButton("Annuler", null)
                .create();

        final Runnable search = () -> {
            final String q = input.getText().toString().trim();
            if (q.length() < 2) return;
            final int seq = ++searchSeq;
            new Thread(() -> {
                try {
                    // France d'abord (avec tolérance sur la fin du nom : « Conneré » → « Conner »),
                    // puis le reste du monde.
                    JSONArray res = new JSONArray();
                    String fr = q;
                    JSONArray frRes = null;
                    while (fr.length() >= 3) {
                        JSONObject r = new JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?name="
                                + URLEncoder.encode(fr, "UTF-8") + "&count=6&language=fr&format=json&countryCode=FR"));
                        frRes = r.optJSONArray("results");
                        if (frRes != null && frRes.length() > 0) break;
                        fr = fr.substring(0, fr.length() - 1);
                    }
                    if (frRes != null) for (int i = 0; i < frRes.length(); i++) res.put(frRes.get(i));
                    JSONArray world = new JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?name="
                            + URLEncoder.encode(q, "UTF-8") + "&count=6&language=fr&format=json")).optJSONArray("results");
                    if (world != null) for (int i = 0; i < world.length(); i++) {
                        JSONObject w = world.getJSONObject(i);
                        if (!"FR".equals(w.optString("country_code"))) res.put(w);
                    }
                    final List<String> l = new ArrayList<>();
                    final List<String[]> f = new ArrayList<>();
                    if (res != null) {
                        for (int i = 0; i < res.length(); i++) {
                            JSONObject o = res.getJSONObject(i);
                            String name = o.getString("name");
                            String admin = o.optString("admin1", "");
                            String country = o.optString("country", "");
                            StringBuilder sb = new StringBuilder(name);
                            if (!admin.isEmpty()) sb.append(", ").append(admin);
                            if (!country.isEmpty()) sb.append(", ").append(country);
                            l.add(sb.toString());
                            f.add(new String[]{name, String.valueOf(o.getDouble("latitude")),
                                    String.valueOf(o.getDouble("longitude"))});
                        }
                    }
                    runOnUiThread(() -> {
                        if (seq != searchSeq) return;
                        labels.clear();
                        labels.addAll(l);
                        found.clear();
                        found.addAll(f);
                        if (l.isEmpty()) labels.add("Aucun résultat");
                        adapter.notifyDataSetChanged();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> toast("Recherche impossible : vérifie la connexion"));
                }
            }).start();
        };

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                handler.removeCallbacks(search);
                handler.postDelayed(search, 600);
            }
        });
        input.setOnEditorActionListener((v, actionId, ev) -> {
            handler.removeCallbacks(search);
            search.run();
            return false;
        });

        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= found.size()) return;
            String[] c = found.get(pos);
            prefs.edit().putString("city_name", c[0]).putString("city_lat", c[1])
                    .putString("city_lon", c[2]).remove("weather").remove("forecast").apply();
            dialog.dismiss();
            weatherView.setText("--°  " + c[0]);
            fetchWeather();
        });
        dialog.show();
    }

    // ------------------------------------------------------------------ petits utilitaires

    private Typeface font(int res) {
        try {
            Typeface t = getResources().getFont(res);
            if (t != null) return t;
        } catch (Exception ignored) {
        }
        return Typeface.DEFAULT;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static int blend(int a, int b, float t) {
        return Color.rgb(
                Math.round(Color.red(a) * (1 - t) + Color.red(b) * t),
                Math.round(Color.green(a) * (1 - t) + Color.green(b) * t),
                Math.round(Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }

    /** Carte de verre : dégradé de la couleur de l'appli, translucide (l'ambilight passe derrière), reflet glossy en haut. */
    private Drawable card(int color, int radiusDp, boolean dashed) {
        int dark = Color.parseColor("#0E1116");
        int[] colors = dashed
                ? new int[]{0x1AFFFFFF, 0x0DFFFFFF}
                : new int[]{withAlpha(blend(color, Color.WHITE, 0.10f), 0xB0),
                            withAlpha(blend(color, dark, 0.55f), 0x78),
                            withAlpha(dark, 0x50)};
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(dp(radiusDp));
        if (dashed) g.setStroke(dp(2), 0x40FFFFFF, dp(6), dp(4));
        else g.setStroke(dp(1), 0x33FFFFFF);
        if (dashed) return g;
        return new LayerDrawable(new Drawable[]{g, gloss(radiusDp, 0x38)});
    }

    /** Reflet glossy : blanc en haut, il s'estompe avant le milieu. Aucune hauteur imposée, donc aucun effet sur la taille de la vue. */
    private GradientDrawable gloss(int radiusDp, int topAlpha) {
        GradientDrawable gl = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(topAlpha << 24) | 0xFFFFFF, 0x00FFFFFF, 0x00FFFFFF});
        gl.setCornerRadius(dp(radiusDp));
        return gl;
    }

    private static int withAlpha(int c, int a) {
        return (a << 24) | (c & 0x00FFFFFF);
    }

    /** Fond en dégradé simple pour les boutons du bandeau et du pied de page. */
    private GradientDrawable grad(int color, int radiusDp) {
        int dark = blend(color, Color.BLACK, 0.40f);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{color, dark});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Contour blanc affiché seulement quand la vue a le focus. */
    private StateListDrawable ring(int radiusDp) {
        GradientDrawable on = new GradientDrawable();
        on.setColor(Color.TRANSPARENT);
        on.setCornerRadius(dp(radiusDp));
        on.setStroke(dp(3), Color.WHITE);
        GradientDrawable off = new GradientDrawable();
        off.setColor(Color.TRANSPARENT);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, on);
        sl.addState(new int[]{}, off);
        return sl;
    }

    /** Léger agrandissement quand la vue a le focus (animation très légère). */
    private void focusZoom(View v, float scale) {
        focusZoom(v, scale, null);
    }

    private void focusZoom(View v, float scale, Runnable onFocus) {
        v.setOutlineProvider(null);
        v.setOnFocusChangeListener((view, focused) -> {
            view.setTranslationZ(focused ? dp(4) : 0);
            view.animate().setStartDelay(0).scaleX(focused ? scale : 1f).scaleY(focused ? scale : 1f)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                    .setDuration(170).start();
            if (focused && onFocus != null) onFocus.run();
        });
    }

    // ------------------------------------------------------------------ fond ambilight

    /** Lueur douce derrière les tuiles : un seul dégradé dessiné par le système, sans image. */
    private void initGlow(View v) {
        glowDrawable = new GradientDrawable();
        glowDrawable.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowDrawable.setGradientCenter(0.5f, 0.58f);
        glowDrawable.setGradientRadius(getResources().getDisplayMetrics().widthPixels * 0.55f);
        applyGlow(BIG_COLOR[0]);
        float r = getResources().getDisplayMetrics().widthPixels * 0.42f;
        auroraA = aurora(0x2E22D3EE, r);
        auroraB = aurora(0x2EA78BFA, r);
        moveAurora(0);
        v.setBackground(new LayerDrawable(new Drawable[]{new ColorDrawable(0xFF000000), auroraA, auroraB, glowDrawable}));
    }

    private GradientDrawable aurora(int argb, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(radius);
        g.setColors(new int[]{argb, argb & 0x00FFFFFF});
        return g;
    }

    /** Fait onduler très lentement deux taches de lumière (cycle d'environ une minute). */
    private void moveAurora(long ms) {
        double t = ms / 9500.0;
        auroraA.setGradientCenter((float) (0.25 + 0.14 * Math.sin(t)), (float) (0.30 + 0.12 * Math.cos(t * 0.7)));
        auroraB.setGradientCenter((float) (0.75 + 0.14 * Math.cos(t * 0.8)), (float) (0.72 + 0.12 * Math.sin(t * 0.6)));
    }

    private final Runnable auroraTick = new Runnable() {
        @Override
        public void run() {
            if (auroraA != null && saverOverlay.getVisibility() != View.VISIBLE) {
                moveAurora(android.os.SystemClock.uptimeMillis());
            }
            handler.postDelayed(this, 100);
        }
    };

    private void applyGlow(int c) {
        glowColor = c;
        int rgb = c & 0x00FFFFFF;
        glowDrawable.setColors(new int[]{rgb | 0x66000000, rgb});
    }

    /** Fait glisser la lueur vers la couleur de la tuile sélectionnée (un quart de seconde). */
    private void setGlow(int target) {
        if (glowDrawable == null || target == glowColor) return;
        if (glowAnim != null) glowAnim.cancel();
        ValueAnimator a = ValueAnimator.ofArgb(glowColor, target);
        a.setDuration(350);
        a.addUpdateListener(an -> applyGlow((Integer) an.getAnimatedValue()));
        a.start();
        glowAnim = a;
    }
}
