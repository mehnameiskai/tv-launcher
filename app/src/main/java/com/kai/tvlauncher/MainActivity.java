package com.kai.tvlauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private static final String DEFAULT_CODE = "UUDDLRLR";
    private static final long RELOCK_MS = 2 * 60 * 1000;
    private static final int COLUMNS = 5;
    // name, background top, background bottom, tile, accent
    private static final String[][] THEMES = {
            {"Midnight", "#101426", "#05060C", "#1C2340", "#6C8CFF"},
            {"Synthwave", "#2A0B4A", "#0B0620", "#3A1466", "#FF4FD8"},
            {"Terminal", "#04140A", "#000000", "#0C2A17", "#39FF88"},
    };

    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder typed = new StringBuilder();
    private boolean unlocked = false;
    private GridLayout grid;
    private View root;
    private TextView hint;
    private String focusKey;

    private final Runnable relock = () -> setUnlocked(false);

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            render();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(40), dp(27), dp(40), dp(27));
        page.setClipChildren(false);
        page.setClipToPadding(false);
        root = page;

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setTextSize(34);
        clock.setTextColor(Color.WHITE);
        page.addView(clock);

        hint = new TextView(this);
        hint.setTextColor(0xB3FFFFFF);
        hint.setTextSize(14);
        hint.setPadding(0, 0, 0, dp(12));
        page.addView(hint);

        grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        grid.setPadding(0, dp(8), 0, dp(24));

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(grid);
        page.addView(scroll);
        setContentView(page);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        registerReceiver(packages, filter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Leaving the launcher (or the TV sleeping) hides everything again.
        handler.removeCallbacks(relock);
        unlocked = false;
        typed.setLength(0);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packages);
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Home screen: Back locks hidden apps and otherwise does nothing.
        if (unlocked) setUnlocked(false);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (unlocked) {
                restartRelockTimer();
            } else {
                char c = arrow(event.getKeyCode());
                if (c == 0) {
                    typed.setLength(0);
                } else {
                    typed.append(c);
                    if (typed.length() > 32) typed.delete(0, typed.length() - 32);
                    if (typed.toString().endsWith(prefs.getString("code", DEFAULT_CODE))) {
                        typed.setLength(0);
                        setUnlocked(true);
                        return true;
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private static char arrow(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: return 'U';
            case KeyEvent.KEYCODE_DPAD_DOWN: return 'D';
            case KeyEvent.KEYCODE_DPAD_LEFT: return 'L';
            case KeyEvent.KEYCODE_DPAD_RIGHT: return 'R';
            default: return 0;
        }
    }

    private void setUnlocked(boolean value) {
        unlocked = value;
        handler.removeCallbacks(relock);
        if (value) restartRelockTimer();
        render();
    }

    private void restartRelockTimer() {
        handler.removeCallbacks(relock);
        handler.postDelayed(relock, RELOCK_MS);
    }

    private Set<String> hidden() {
        return new HashSet<>(prefs.getStringSet("hidden", new HashSet<>()));
    }

    private String[] theme() {
        return THEMES[prefs.getInt("theme", 0) % THEMES.length];
    }

    private Map<String, ResolveInfo> installedApps() {
        PackageManager pm = getPackageManager();
        Map<String, ResolveInfo> apps = new LinkedHashMap<>();
        // TV apps first, then sideloaded apps that only have a phone-style entry.
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
            List<ResolveInfo> found = pm.queryIntentActivities(intent, 0);
            found.sort((a, b) -> a.loadLabel(pm).toString()
                    .compareToIgnoreCase(b.loadLabel(pm).toString()));
            for (ResolveInfo info : found) {
                String name = info.activityInfo.packageName;
                if (!name.equals(getPackageName()) && !apps.containsKey(name)) apps.put(name, info);
            }
        }
        return apps;
    }

    private void render() {
        String[] theme = theme();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor(theme[1]), Color.parseColor(theme[2])}));
        hint.setText(unlocked
                ? "Unlocked. Hold OK on an app to hide or unhide it. Back locks."
                : "");

        View focused = getCurrentFocus();
        if (focused != null && focused.getTag() != null) focusKey = (String) focused.getTag();
        grid.removeAllViews();

        PackageManager pm = getPackageManager();
        Set<String> hidden = hidden();
        for (Map.Entry<String, ResolveInfo> entry : installedApps().entrySet()) {
            String name = entry.getKey();
            boolean isHidden = hidden.contains(name);
            if (isHidden && !unlocked) continue;

            ResolveInfo info = entry.getValue();
            Drawable art = info.activityInfo.loadBanner(pm);
            if (art == null) art = info.loadIcon(pm);
            String label = info.loadLabel(pm).toString();
            View tile = addTile(name, isHidden ? label + " (hidden)" : label, art,
                    () -> open(new Intent(Intent.ACTION_MAIN).setClassName(name, info.activityInfo.name)));
            if (isHidden) tile.setAlpha(0.55f);
            tile.setOnLongClickListener(v -> {
                if (unlocked) toggleHidden(name);
                return true;
            });
        }

        addTile("tv-settings", "TV settings", null,
                () -> open(new Intent(Settings.ACTION_SETTINGS)));
        if (unlocked) {
            addTile("theme", "Theme: " + theme[0], null, () -> {
                prefs.edit().putInt("theme", (prefs.getInt("theme", 0) + 1) % THEMES.length).apply();
                render();
            });
            addTile("code", "Change code", null, this::changeCode);
            addTile("home", "Use as Home button", null,
                    () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        }

        View restore = grid.findViewWithTag(focusKey);
        if (restore == null && grid.getChildCount() > 0) restore = grid.getChildAt(0);
        if (restore != null) restore.requestFocus();
    }

    private View addTile(String key, String label, Drawable art, Runnable action) {
        String[] theme = theme();
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setTag(key);
        tile.setFocusable(true);
        tile.setClickable(true);

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setImageDrawable(art);
        image.setBackground(card(theme, false));
        image.setPadding(dp(4), dp(4), dp(4), dp(4));
        tile.addView(image, new LinearLayout.LayoutParams(dp(160), dp(90)));

        TextView text = new TextView(this);
        text.setText(label);
        text.setTextColor(Color.WHITE);
        text.setTextSize(13);
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(true);
        tile.addView(text, new LinearLayout.LayoutParams(dp(160), LinearLayout.LayoutParams.WRAP_CONTENT));

        tile.setOnClickListener(v -> action.run());
        tile.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.1f : 1f).scaleY(has ? 1.1f : 1f).setDuration(120).start();
            image.setBackground(card(theme(), has));
            image.setPadding(dp(4), dp(4), dp(4), dp(4));
            text.setTypeface(has ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        });

        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.setMargins(dp(8), dp(8), dp(8), dp(8));
        grid.addView(tile, params);
        return tile;
    }

    private GradientDrawable card(String[] theme, boolean focused) {
        GradientDrawable card = new GradientDrawable();
        card.setColor(Color.parseColor(theme[3]));
        card.setCornerRadius(dp(10));
        if (focused) card.setStroke(dp(3), Color.parseColor(theme[4]));
        return card;
    }

    private void toggleHidden(String name) {
        Set<String> hidden = hidden();
        if (!hidden.remove(name)) hidden.add(name);
        prefs.edit().putStringSet("hidden", hidden).apply();
        render();
    }

    private void changeCode() {
        StringBuilder code = new StringBuilder();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("New code")
                .setMessage("Press at least 4 arrows, then OK. Back cancels.")
                .create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0) return true;
            char c = arrow(keyCode);
            if (c != 0 && code.length() < 16) {
                code.append(c);
                dialog.setMessage("Entered: " + code.length() + " presses. OK saves.");
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                if (code.length() >= 4) {
                    prefs.edit().putString("code", code.toString()).apply();
                    Toast.makeText(this, "Code saved", Toast.LENGTH_SHORT).show();
                    d.dismiss();
                }
            }
            return true;
        });
        dialog.show();
    }

    private void open(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "Can't open that on this TV", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
