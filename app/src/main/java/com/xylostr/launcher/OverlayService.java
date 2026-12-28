package com.xylostr.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class OverlayService extends Service {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private WebView web;
    private SharedPreferences prefs;
    private boolean mini;
    private int bubbleX = 20;
    private int bubbleY = 120;
    private volatile boolean busy;
    private volatile boolean stopRequested;

    private final Runnable clearCache = new Runnable() {
        @Override
        public void run() {
            if (!flag("autoCache")) return;
            new Thread(() -> {
                for (JSONObject c : clones()) Root.run("rm -rf /data/data/" + c.optString("pkg") + "/cache/*");
                log("[CACHE] Cache dibersihkan");
            }).start();
            ui.postDelayed(this, 10 * 60 * 1000);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("xy", "XyLostr", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "xy")
                .setContentTitle("XyLostr Launcher")
                .setContentText("Panel berjalan...")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build());

        prefs = getSharedPreferences("xylostr", MODE_PRIVATE);
        windows = getSystemService(WindowManager.class);
        params = new WindowManager.LayoutParams(0, 0,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        resize(false);

        web = new WebView(this);
        web.setBackgroundColor(0);
        web.getSettings().setJavaScriptEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true; // the panel never leaves its own page
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
        windows.addView(web, params);
        ui.post(clearCache);
    }

    @Override
    public void onDestroy() {
        stopRequested = true;
        ui.removeCallbacksAndMessages(null);
        if (web != null) {
            windows.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private Point screen() {
        Point p = new Point();
        windows.getDefaultDisplay().getRealSize(p);
        return p;
    }

    /** Like the original: docked on the left, full height, half the width in portrait and a fifth in landscape. */
    private void resize(boolean toBubble) {
        if (mini && !toBubble) {
            bubbleX = params.x;
            bubbleY = params.y;
        }
        mini = toBubble;
        Point s = screen();
        int panel = Math.max(dp(180), Math.round(s.x * (s.y > s.x ? 0.5f : 0.2f)));
        params.width = toBubble ? dp(58) : panel;
        params.height = toBubble ? dp(58) : WindowManager.LayoutParams.MATCH_PARENT;
        params.x = toBubble ? bubbleX : 0;
        params.y = toBubble ? bubbleY : 0;
        if ("Portrait".equals(prefs.getString("orientation", "Landscape"))) {
            params.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        } else {
            params.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        resize(mini); // the panel width follows the screen after a rotation
        update();
    }

    private void update() {
        if (web != null) windows.updateViewLayout(web, params);
    }

    private boolean flag(String key) {
        return prefs.getBoolean(key, false);
    }

    private void log(String message) {
        ui.post(() -> {
            if (web != null) web.evaluateJavascript("addLog(" + JSONObject.quote(message) + ")", null);
        });
    }

    private List<JSONObject> clones() {
        List<JSONObject> list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("clones", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.getJSONObject(i);
                if (Root.isPackage(c.optString("pkg"))) list.add(c);
            }
        } catch (Exception ignored) {
            // damaged data reads as an empty list
        }
        return list;
    }

    private void openOne(JSONObject clone, String lowServer) {
        String pkg = clone.optString("pkg");
        String url = lowServer != null ? lowServer : clone.optString("url").trim();
        boolean join = lowServer != null || "url".equals(prefs.getString("mode", "open"));
        String command = join && !url.isEmpty()
                ? "am start -a android.intent.action.VIEW -d " + Root.quote(url) + " " + pkg
                : "monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1";
        log("[OPEN] " + clone.optString("name"));
        if (Root.run(command) == null) log("[ERROR] Gagal membuka. Cek izin root.");
    }

    /** Writes the window position that App Cloner clones read when they start. */
    private void split(List<JSONObject> list) {
        Point s = screen();
        int cols = (int) Math.ceil(Math.sqrt(list.size()));
        int rows = (int) Math.ceil(list.size() / (double) cols);
        for (int i = 0; i < list.size(); i++) {
            String pkg = list.get(i).optString("pkg");
            int left = (i % cols) * s.x / cols;
            int top = (i / cols) * s.y / rows;
            String[] keys = {"left", "top", "right", "bottom"};
            int[] values = {left, top, left + s.x / cols, top + s.y / rows};
            for (String file : new String[]{pkg + "_preferences.xml", "com.applisto.appcloner.classes.xml"}) {
                String path = "/data/data/" + pkg + "/shared_prefs/" + file;
                StringBuilder command = new StringBuilder("if [ -f " + path + " ]; then ");
                for (int k = 0; k < 4; k++) {
                    String key = "app_cloner_current_window_" + keys[k];
                    command.append("sed -i 's/<int name=\"").append(key).append("\" value=\"[^\"]*\"/<int name=\"")
                            .append(key).append("\" value=\"").append(values[k]).append("\"/g' ").append(path).append("; ");
                }
                command.append("fi");
                Root.run(command.toString());
            }
        }
    }

    private void launch(List<JSONObject> list) {
        if (busy) {
            log("[WAIT] Masih memproses");
            return;
        }
        busy = true;
        stopRequested = false;
        new Thread(() -> {
            try {
                if (Root.run("id") == null) {
                    log("[ROOT ERROR] Akses root belum diberikan!");
                    return;
                }
                List<String> servers = new ArrayList<>();
                if (flag("lowServer")) {
                    log("[SAE] Mencari server sepi...");
                    servers = Servers.quiet();
                    log("[SAE] Ditemukan " + servers.size() + " server");
                }
                ui.post(() -> {
                    if (web != null) web.evaluateJavascript("setRunning(true)", null);
                });
                if (flag("autoSplit") && list.size() > 1) split(list);
                int delay = Math.max(0, Math.min(600, prefs.getInt("delay", 10)));
                for (int i = 0; i < list.size() && !stopRequested; i++) {
                    openOne(list.get(i), i < servers.size() ? servers.get(i) : null);
                    for (int t = 0; t < delay && i < list.size() - 1 && !stopRequested; t++) Thread.sleep(1000);
                }
                log("[SELESAI]");
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                busy = false;
            }
        }).start();
    }

    /** Methods the page calls. They arrive on a background thread. */
    private class Bridge {
        @JavascriptInterface
        public String state() {
            try {
                JSONObject o = new JSONObject();
                o.put("clones", new JSONArray(prefs.getString("clones", "[]")));
                for (String key : new String[]{"autoCache", "hideBar", "autoSplit", "lowServer"}) o.put(key, flag(key));
                o.put("rain", prefs.getBoolean("rain", true));
                o.put("sfx", prefs.getBoolean("sfx", true));
                o.put("glow", prefs.getString("glow", "ultra"));
                o.put("theme", prefs.getString("theme", "blue"));
                o.put("orientation", prefs.getString("orientation", "Landscape"));
                o.put("mode", prefs.getString("mode", "open"));
                o.put("delay", prefs.getInt("delay", 10));
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public String apps() {
            JSONArray a = new JSONArray();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo r : getPackageManager().queryIntentActivities(main, 0)) {
                try {
                    a.put(new JSONObject()
                            .put("pkg", r.activityInfo.packageName)
                            .put("name", r.loadLabel(getPackageManager()).toString()));
                } catch (Exception ignored) {
                    // skip an app that cannot be read
                }
            }
            return a.toString();
        }

        @JavascriptInterface
        public void saveClones(String json) {
            prefs.edit().putString("clones", json).apply();
        }

        @JavascriptInterface
        public void setFlag(String key, boolean on) {
            prefs.edit().putBoolean(key, on).apply();
            if ("hideBar".equals(key)) {
                new Thread(() -> Root.run("settings put global policy_control " + (on ? "'immersive.status=*'" : "null"))).start();
            }
            if ("autoCache".equals(key)) {
                ui.removeCallbacks(clearCache);
                ui.post(clearCache);
            }
        }

        @JavascriptInterface
        public void setText(String key, String value) {
            if ("delay".equals(key)) {
                try {
                    prefs.edit().putInt(key, Integer.parseInt(value.trim())).apply();
                } catch (NumberFormatException ignored) {
                    // keep the old delay
                }
                return;
            }
            prefs.edit().putString(key, value).apply();
            if ("orientation".equals(key)) {
                ui.post(() -> {
                    resize(mini);
                    update();
                });
            }
        }

        @JavascriptInterface
        public void open(int index) {
            List<JSONObject> list = clones();
            if (index >= 0 && index < list.size()) launch(list.subList(index, index + 1));
        }

        @JavascriptInterface
        public void openAll() {
            List<JSONObject> list = clones();
            list.removeIf(c -> !c.optBoolean("on", true));
            if (list.isEmpty()) log("[ERROR] Tidak ada clone aktif");
            else launch(list);
        }

        @JavascriptInterface
        public void stopAll() {
            stopRequested = true;
            new Thread(() -> {
                for (JSONObject c : clones()) Root.run("am force-stop " + c.optString("pkg"));
                log("[STOP] Semua target dihentikan");
                ui.post(() -> {
                    if (web != null) web.evaluateJavascript("setRunning(false)", null);
                });
            }).start();
        }

        @JavascriptInterface
        public void focus(boolean on) {
            ui.post(() -> {
                params.flags = on ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                update();
            });
        }

        @JavascriptInterface
        public void move(int dx, int dy) {
            ui.post(() -> {
                if (!mini) return;
                params.x = Math.max(0, params.x + dp(dx));
                params.y = Math.max(0, params.y + dp(dy));
                update();
            });
        }

        @JavascriptInterface
        public void minimize(boolean toBubble) {
            ui.post(() -> {
                resize(toBubble);
                update();
            });
        }

        @JavascriptInterface
        public void close() {
            ui.post(OverlayService.this::stopSelf);
        }
    }
}
