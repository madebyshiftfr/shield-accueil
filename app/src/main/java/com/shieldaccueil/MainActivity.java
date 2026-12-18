package com.shieldaccueil;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.graphics.Outline;
import android.view.ViewOutlineProvider;
import java.io.InputStream;
import java.io.OutputStream;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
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
 * 8 petites tuiles modifiables autour. Aucune image, aucun service en arrière-plan.
 */
public class MainActivity extends Activity {

    // Météo : Le Mans
    private static final String CITY = "Le Mans";
    private static final double LAT = 48.0061;
    private static final double LON = 0.1996;
    private static final long WEATHER_EVERY_MS = 30 * 60 * 1000L;

    private static final String PLAY_STORE = "com.android.vending";

    private static final String[] BIG_PKG = {
            "com.netflix.ninja",
            "com.teamsmart.videomanager.tv",
            "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus"};
    private static final String[] BIG_NAME = {"Netflix", "SmartTube", "Prime Video", "Disney+"};
    private static final int[] BIG_COLOR = {0xFFB3201F, 0xFFC9302C, 0xFF0B6F8A, 0xFF1D3F8F};

    // Petites tuiles préréglées (slots 4 à 8) : package probable + nom pour retrouver l'appli si le package diffère.
    private static final String[] SMALL_PKG = {
            "com.plexapp.android", "", "tv.twitch.android.app", PLAY_STORE, "tv.molotov.app", "", "", ""};
    private static final String[] SMALL_NAME = {"Plex", "Free TV", "Twitch", "Play Store", "Molotov", "", "", ""};

    // Couleurs des petites tuiles (slots 4 à 11)
    private static final int[] SMALL_COLOR = {
            0xFFB7791F, 0xFF2F855A, 0xFF6B4FBB, 0xFF2B6CB0, 0xFF0E7C7B, 0xFFB83280, 0xFF4C51BF, 0xFF8A5A2B};

    // Mise à jour depuis le dépôt GitHub public
    private static final String UPDATE_BASE =
            "https://raw.githubusercontent.com/madebyshiftfr/shield-accueil/main/dist/";
    private static final String ACTION_INSTALL = "com.shieldaccueil.INSTALL_RESULT";

    private static final int SLOT_COUNT = 12; // 0..3 grosses, 4..7 gauche, 8..11 droite

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private PackageManager pm;
    private final Tile[] tiles = new Tile[SLOT_COUNT];
    private TextView clockView;
    private TextView dateView;
    private TextView weatherView;
    private View sleepOverlay;
    private long lastWeather = 0;

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.FRENCH);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE'\\n'd MMMM", Locale.FRENCH);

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
            handler.postDelayed(this, 15000);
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

    @Override
    protected void onResume() {
        super.onResume();
        for (int i = 0; i < SLOT_COUNT; i++) tiles[i].bind(slotPackage(i));
        handler.removeCallbacks(tick);
        handler.post(tick);
        if (getCurrentFocus() == null) tiles[0].requestFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        hideSleep();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Appui sur la touche Accueil : on revient au début.
        hideSleep();
        tiles[0].requestFocus();
    }

    @Override
    public void onBackPressed() {
        if (sleepOverlay.getVisibility() == View.VISIBLE) hideSleep();
        // Sinon rien : un écran d'accueil ne se ferme pas.
    }

    // ------------------------------------------------------------------ interface

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0A0C0F"));
        root.setClipChildren(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(40), dp(24), dp(40), dp(14));
        content.setClipChildren(false);
        content.setClipToPadding(false);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        content.addView(buildHeader(), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        bodyLp.topMargin = dp(14);
        content.addView(body, bodyLp);

        body.addView(buildColumn(4), new LinearLayout.LayoutParams(0, -1, 1f));
        body.addView(buildCenter(), new LinearLayout.LayoutParams(0, -1, 4f));
        body.addView(buildColumn(8), new LinearLayout.LayoutParams(0, -1, 1f));

        TextView hint = new TextView(this);
        hint.setText("OK : lancer     OK maintenu : changer ou retirer une tuile");
        hint.setTextColor(Color.parseColor("#9AA4B2"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-1, -2);
        hintLp.topMargin = dp(8);
        content.addView(hint, hintLp);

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
        return root;
    }

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);

        clockView = new TextView(this);
        clockView.setTextColor(Color.parseColor("#EEF1F5"));
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        clockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        clockView.setIncludeFontPadding(false);
        bar.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor(Color.parseColor("#9AA4B2"));
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(-2, -2);
        dateLp.leftMargin = dp(14);
        bar.addView(dateView, dateLp);

        weatherView = new TextView(this);
        weatherView.setTextColor(Color.parseColor("#EEF1F5"));
        weatherView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        weatherView.setSingleLine(true);
        weatherView.setPadding(dp(14), dp(7), dp(14), dp(7));
        weatherView.setBackground(grad(Color.parseColor("#2B6CB0"), 100));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-2, -2);
        wLp.leftMargin = dp(18);
        bar.addView(weatherView, wLp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        addPill(bar, "Recherche", 0xFF2B6CB0, v -> openSearch());
        addPill(bar, "Réseau", 0xFF2F855A, v -> openSettings(Settings.ACTION_WIFI_SETTINGS));
        addPill(bar, "Réglages", 0xFF4A5568, v -> openSettings(Settings.ACTION_SETTINGS));
        addPill(bar, "Mise à jour", 0xFFB7791F, v -> checkUpdate());
        addPill(bar, "Veille", 0xFF6B4FBB, v -> showSleep());
        return bar;
    }

    private void addPill(LinearLayout bar, String text, int color, View.OnClickListener click) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setSingleLine(true);
        b.setPadding(dp(13), dp(8), dp(13), dp(8));
        b.setBackground(grad(color, 100));
        b.setForeground(ring(100));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(click);
        focusZoom(b, 1.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(8);
        bar.addView(b, lp);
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
            lp.setMargins(dp(8), dp(8), dp(8), dp(8));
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
                lp.setMargins(dp(8), dp(8), dp(8), dp(8));
                row.addView(tiles[slot], lp);
            }
            center.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        return center;
    }

    /**
     * Une tuile : fond en dégradé de couleur. Si l'appli fournit sa bannière Android TV,
     * elle remplit la tuile ; sinon on affiche son icône et son nom.
     */
    private class Tile extends FrameLayout {
        final int slot;
        final boolean big;
        final int color;
        final int radius;
        final ImageView banner;
        final ImageView icon;
        final TextView label;

        Tile(int slot, boolean big, int color) {
            super(MainActivity.this);
            this.slot = slot;
            this.big = big;
            this.color = color;
            this.radius = big ? 18 : 14;
            setFocusable(true);
            setClickable(true);
            setLongClickable(true);
            setClipChildren(false);
            setBackground(grad(color, radius));
            setForeground(ring(radius));
            focusZoom(this, big ? 1.04f : 1.07f);

            banner = new ImageView(MainActivity.this);
            banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
            banner.setVisibility(GONE);
            banner.setClipToOutline(true);
            final float r = dp(radius);
            banner.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                }
            });
            addView(banner, new FrameLayout.LayoutParams(-1, -1));

            int pad = dp(big ? 18 : 10);
            icon = new ImageView(MainActivity.this);
            int size = dp(big ? 64 : 40);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.START);
            ilp.setMargins(pad, pad, 0, 0);
            addView(icon, ilp);

            label = new TextView(MainActivity.this);
            label.setTextColor(Color.WHITE);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, big ? 28 : 15);
            label.setTypeface(Typeface.create("sans-serif-medium", big ? Typeface.BOLD : Typeface.NORMAL));
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.START);
            llp.setMargins(pad, 0, pad, pad);
            addView(label, llp);

            setOnClickListener(v -> {
                String pkg = slotPackage(slot);
                if (pkg.isEmpty() && (prefs.contains("slot" + slot) || defaultName(slot).isEmpty())) chooseApp(slot);
                else launch(pkg, defaultName(slot));
            });
            setOnLongClickListener(v -> {
                editMenu(slot);
                return true;
            });
        }

        private void showText(CharSequence text, boolean withIcon, Drawable ic, int bg) {
            banner.setVisibility(GONE);
            banner.setImageDrawable(null);
            setBackground(grad(bg, radius));
            icon.setVisibility(withIcon ? VISIBLE : GONE);
            icon.setImageDrawable(ic);
            label.setVisibility(VISIBLE);
            label.setText(text);
        }

        void bind(String pkg) {
            int empty = Color.parseColor("#1B2028");
            if (pkg.isEmpty() && !prefs.contains("slot" + slot) && !defaultName(slot).isEmpty()) {
                // Préréglage pas encore installé : on montre son nom.
                label.setTextColor(Color.WHITE);
                showText(defaultName(slot), false, null, color);
                return;
            }
            if (pkg.isEmpty()) {
                label.setTextColor(Color.parseColor("#9AA4B2"));
                showText("+  Ajouter", false, null, empty);
                return;
            }
            label.setTextColor(Color.WHITE);
            try {
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                Drawable b = loadBanner(pkg);
                if (b != null) {
                    setBackground(grad(color, radius));
                    banner.setImageDrawable(b);
                    banner.setVisibility(VISIBLE);
                    icon.setVisibility(GONE);
                    label.setVisibility(GONE);
                } else {
                    showText(pm.getApplicationLabel(ai), true, pm.getApplicationIcon(ai), color);
                }
            } catch (PackageManager.NameNotFoundException e) {
                // Appli pas installée : on garde le nom prévu, un appui ouvre le Play Store.
                String dn = defaultName(slot);
                showText(!dn.isEmpty() && !prefs.contains("slot" + slot) ? dn : pkg, false, null, color);
            }
        }
    }

    /** Bannière officielle de l'appli pour Android TV (celle de l'accueil d'origine), si elle en a une. */
    private Drawable loadBanner(String pkg) {
        try {
            Intent li = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (li != null && li.getComponent() != null) {
                Drawable d = pm.getActivityBanner(li.getComponent());
                if (d != null) return d;
            }
            return pm.getApplicationBanner(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ données des tuiles

    private String slotPackage(int slot) {
        if (prefs.contains("slot" + slot)) return prefs.getString("slot" + slot, "");
        if (slot < 4) return BIG_PKG[slot];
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
        for (Entry e : installedApps()) {
            if (e.label.toString().toLowerCase(Locale.FRENCH).contains(text.toLowerCase(Locale.FRENCH))) return e.pkg;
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
        final String[] items = {"Changer d'appli", "Retirer"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Cette tuile")
                .setItems(items, (d, which) -> {
                    if (which == 0) chooseApp(slot);
                    else setSlot(slot, "");
                })
                .show();
    }

    // ------------------------------------------------------------------ choix d'une appli

    private static class Entry {
        String pkg;
        CharSequence label;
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
                e.icon = ri.loadIcon(pm);
                out.add(e);
            }
        }
        Collections.sort(out, (a, b) -> a.label.toString().compareToIgnoreCase(b.label.toString()));
        return out;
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

    private void checkUpdate() {
        toast("Recherche de mise à jour…");
        new Thread(() -> {
            try {
                int remote = Integer.parseInt(httpGet(UPDATE_BASE + "version.txt").trim());
                int local = (int) pm.getPackageInfo(getPackageName(), 0).getLongVersionCode();
                runOnUiThread(() -> {
                    if (remote > local) askInstall();
                    else toast("Déjà à jour");
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Mise à jour impossible : vérifie la connexion"));
            }
        }).start();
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

    // ------------------------------------------------------------------ météo

    private void showCachedWeather() {
        String cached = prefs.getString("weather", "");
        weatherView.setText(cached.isEmpty() ? "--°  " + CITY : cached);
    }

    private void fetchWeather() {
        lastWeather = System.currentTimeMillis();
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                URL u = new URL("https://api.open-meteo.com/v1/forecast?latitude=" + LAT + "&longitude=" + LON
                        + "&current=temperature_2m,weather_code&timezone=auto");
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject cur = new JSONObject(sb.toString()).getJSONObject("current");
                long t = Math.round(cur.getDouble("temperature_2m"));
                String text = t + "°  " + weatherText(cur.getInt("weather_code")) + "  ·  " + CITY;
                prefs.edit().putString("weather", text).apply();
                runOnUiThread(() -> weatherView.setText(text));
            } catch (Exception e) {
                lastWeather = System.currentTimeMillis() - WEATHER_EVERY_MS + 5 * 60 * 1000L; // on réessaie dans 5 min
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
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

    // ------------------------------------------------------------------ petits utilitaires

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private GradientDrawable shape(int color, int radiusDp, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (focused) g.setStroke(dp(3), Color.WHITE);
        return g;
    }

    /** Fond plein, avec un contour blanc quand la tuile a le focus. */
    private StateListDrawable stateShape(int color, int focusColor, int radiusDp) {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, shape(focusColor, radiusDp, true));
        sl.addState(new int[]{}, shape(color, radiusDp, false));
        return sl;
    }

    /** Fond en dégradé de couleur (statique, très léger à dessiner). */
    private GradientDrawable grad(int color, int radiusDp) {
        int dark = Color.rgb((int) (Color.red(color) * 0.55f), (int) (Color.green(color) * 0.55f),
                (int) (Color.blue(color) * 0.55f));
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

    /** Léger agrandissement quand la vue a le focus (seule animation de l'appli). */
    private void focusZoom(View v, float scale) {
        v.setOutlineProvider(null);
        v.setOnFocusChangeListener((view, focused) -> {
            view.setTranslationZ(focused ? dp(4) : 0);
            view.animate().scaleX(focused ? scale : 1f).scaleY(focused ? scale : 1f).setDuration(110).start();
        });
    }
}
