package tv.clicker;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;

/** Serves the remote page and turns its button presses into real ones. */
public final class RemoteService extends AccessibilityService {
    static final int PORT = 8765;
    private static final String TAG = "Clicker";
    static volatile RemoteService live;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable hide = this::hideCode;
    private Pairing pairing;
    private Http http;
    private TextView codeView;
    private Volume volume;
    private final Repeater repeater = new Repeater(this::key);
    private android.widget.LinearLayout volumeView;
    private final Runnable hideVolume = this::hideVolume;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("clicker", MODE_PRIVATE); }

    @Override protected void onServiceConnected() {
        if (http != null) return;
        pairing = new Pairing(prefs(this).getStringSet("tokens", Collections.emptySet()));
        volume = new Volume(prefs(this));
        http = new Http(this::handle);
        try {
            http.start(PORT);
            live = this;
        } catch (IOException e) {
            Log.e(TAG, "port " + PORT, e);
            http = null;
        }
    }

    @Override public void onDestroy() {
        live = null;
        repeater.stopAll();
        if (http != null) http.stop();
        http = null;
        hideCode();
        hideVolume();
        if (volume != null) volume.release();
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    int phones() { return pairing.saved().size(); }
    void forgetPhones() { pairing.forgetAll(); save(); }
    private void save() { prefs(this).edit().putStringSet("tokens", pairing.saved()).commit(); }

    private Http.Response handle(Http.Request r) throws Exception {
        if (r.method.equals("GET")) {
            if (r.path.equals("/")) return new Http.Response(200, "text/html; charset=utf-8", asset("index.html"));
            if (r.path.equals("/icon.png")) return new Http.Response(200, "image/png", png(getDrawable(R.drawable.icon), 180, 180));
        }
        // Another website can't send this header here without the browser asking first, and we never say yes.
        if (!"1".equals(r.headers.get("x-clicker"))) return Http.Response.json(403, "{}");
        long now = SystemClock.elapsedRealtime();
        if (r.method.equals("POST") && r.path.equals("/pair/start")) {
            String code = pairing.newCode(now);
            main.post(() -> showCode(code));
            return ok();
        }
        if (r.method.equals("POST") && r.path.equals("/pair/finish")) {
            String token = pairing.redeem(new JSONObject(r.body).optString("code"), now);
            if (token == null) return Http.Response.json(403, "{\"error\":\"code\"}");
            save();
            main.post(hide);
            return remember(Http.Response.json(200, new JSONObject().put("token", token).toString()), token);
        }
        String auth = r.headers.get("authorization");
        String token = auth != null && auth.startsWith("Bearer ") ? auth.substring(7) : null;
        if (!pairing.allows(token)) token = Http.cookieToken(r.headers.get("cookie"));
        if (!pairing.allows(token)) return Http.Response.json(401, "{}");

        if (r.method.equals("GET")) {
            if (r.path.equals("/ping")) return remember(ok(), token);
            if (r.path.equals("/apps")) return Http.Response.json(200, apps().toString());
            if (r.path.startsWith("/banner/")) return banner(r.path.substring(8));
        } else if (r.method.equals("POST")) {
            JSONObject b = new JSONObject(r.body);
            boolean done;
            switch (r.path) {
                case "/hold":
                    String id = b.optString("id"), held = b.optString("key");
                    done = true;
                    if (!b.optBoolean("on")) repeater.stop(id);
                    else if (held.matches("up|down|left|right|volup|voldown")) repeater.hold(held, id, System.nanoTime() / 1_000_000);
                    else done = false;
                    break;
                case "/pair/forget": pairing.forget(token); save(); done = true; break;
                case "/key": done = key(b.optString("key")); break;
                case "/open": done = open(b.optString("pkg")); break;
                case "/text": done = type(b.optString("text"), b.optBoolean("enter")); break;
                default: return Http.Response.json(404, "{}");
            }
            return Http.Response.json(200, "{\"ok\":" + done + ",\"volume\":" + volume.shown() + "}");
        }
        return Http.Response.json(404, "{}");
    }

    /** Browsers clear page storage sooner than cookies, so the phone keeps its token in both. */
    private static Http.Response remember(Http.Response r, String token) {
        r.cookie = "clicker=" + token + "; Max-Age=34560000; Path=/; HttpOnly; SameSite=Strict";
        return r;
    }

    private static Http.Response ok() { return Http.Response.json(200, "{\"ok\":true}"); }

    private boolean key(String k) {
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isInteractive()) {
            wake(); // the first press on a sleeping TV only wakes it
            return true;
        }
        AudioManager am = getSystemService(AudioManager.class);
        switch (k) {
            case "up": return performGlobalAction(GLOBAL_ACTION_DPAD_UP);
            case "down": return performGlobalAction(GLOBAL_ACTION_DPAD_DOWN);
            case "left": return performGlobalAction(GLOBAL_ACTION_DPAD_LEFT);
            case "right": return performGlobalAction(GLOBAL_ACTION_DPAD_RIGHT);
            case "ok": return performGlobalAction(GLOBAL_ACTION_DPAD_CENTER);
            case "hold": return hold();
            case "back": return performGlobalAction(GLOBAL_ACTION_BACK);
            case "home": return performGlobalAction(GLOBAL_ACTION_HOME);
            case "power": return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
            case "powermenu": return performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
            case "volup": return changed(volume.change(1));
            case "voldown": return changed(volume.change(-1));
            case "mute": return changed(volume.toggleMute());
            case "previous": return media(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            case "next": return media(am, KeyEvent.KEYCODE_MEDIA_NEXT);
            case "play": return media(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            case "rewind": return media(am, KeyEvent.KEYCODE_MEDIA_REWIND);
            case "forward": return media(am, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);
            case "settings":
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            default: return false;
        }
    }

    private static boolean media(AudioManager am, int code) {
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        return true;
    }

    private void wake() {
        startActivity(new Intent(this, WakeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    /**
     * Android gives services no "hold OK" key, so long-click what has focus. Some apps report only their outer
     * frame as focused, so look inside it for the focused item too.
     */
    private boolean hold() {
        if (longClick(findFocus(AccessibilityNodeInfo.FOCUS_INPUT))) return true;
        List<AccessibilityNodeInfo> focused = new java.util.ArrayList<>();
        collectFocused(getRootInActiveWindow(), 0, new int[]{2000}, focused);
        for (int i = focused.size() - 1; i >= 0; i--) if (longClick(focused.get(i))) return true; // deepest first
        return false;
    }

    private static boolean longClick(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 12; i++, n = n.getParent())
            if (n.isLongClickable() && n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true;
        return false;
    }

    private static void collectFocused(AccessibilityNodeInfo n, int depth, int[] left, List<AccessibilityNodeInfo> out) {
        if (n == null || depth > 60 || left[0]-- <= 0) return;
        if (n.isFocused()) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collectFocused(n.getChild(i), depth + 1, left, out);
    }

    private boolean type(String text, boolean enter) {
        AccessibilityNodeInfo n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (n == null || !n.isEditable()) return false;
        Bundle a = new Bundle();
        a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)) return false;
        if (enter) n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
        return true;
    }

    private JSONArray apps() throws Exception {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0);
        found.sort((a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));
        JSONArray out = new JSONArray();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ResolveInfo i : found) {
            String pkg = i.activityInfo.packageName;
            if (!pkg.equals(getPackageName()) && seen.add(pkg))
                out.put(new JSONObject().put("pkg", pkg).put("name", i.loadLabel(pm).toString()));
        }
        return out;
    }

    private boolean open(String pkg) {
        Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) return false;
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isInteractive()) wake();
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }

    private Http.Response banner(String pkg) throws IOException {
        PackageManager pm = getPackageManager();
        try {
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) return Http.Response.json(404, "{}");
            Drawable d = pm.getActivityBanner(i);
            if (d == null) d = pm.getApplicationBanner(pkg);
            if (d != null) return new Http.Response(200, "image/png", png(d, 320, 180));
            return new Http.Response(200, "image/png", png(pm.getApplicationIcon(pkg), 180, 180));
        } catch (PackageManager.NameNotFoundException e) { return Http.Response.json(404, "{}"); }
    }

    private static byte[] png(Drawable d, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d = d.mutate();
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(b));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        b.recycle();
        return o.toByteArray();
    }

    private byte[] asset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) { return in.readAllBytes(); }
    }

    private void showCode(String code) {
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isInteractive()) wake();
        WindowManager wm = getSystemService(WindowManager.class);
        if (codeView == null) {
            TextView v = new TextView(this);
            v.setBackgroundColor(Color.rgb(58, 64, 77));
            v.setTextColor(Color.rgb(242, 239, 233));
            v.setTextSize(26);
            v.setGravity(Gravity.CENTER);
            v.setPadding(80, 48, 80, 48);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.CENTER;
            wm.addView(v, p);
            codeView = v;
        }
        codeView.setText("Type this code on your phone\n\n" + code.substring(0, 3) + " " + code.substring(3));
        main.removeCallbacks(hide);
        main.postDelayed(hide, 60_000);
    }

    private boolean changed(boolean ok) {
        if (ok) main.post(this::showVolume);
        return ok;
    }

    private void showVolume() {
        int now = volume.shown();
        if (volumeView == null) {
            float d = getResources().getDisplayMetrics().density;
            android.widget.LinearLayout l = new android.widget.LinearLayout(this);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding((int) (20 * d), (int) (12 * d), (int) (20 * d), (int) (12 * d));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.argb(235, 23, 25, 31));
            bg.setCornerRadius(24 * d);
            l.setBackground(bg);
            android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(Volume.MAX);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.rgb(255, 122, 69)));
            l.addView(bar, new android.widget.LinearLayout.LayoutParams((int) (220 * d), (int) (12 * d)));
            TextView t = new TextView(this);
            t.setTextColor(Color.rgb(242, 239, 233));
            t.setTextSize(18);
            t.setGravity(Gravity.END);
            l.addView(t, new android.widget.LinearLayout.LayoutParams((int) (70 * d), -2));
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            p.y = (int) (32 * d);
            getSystemService(WindowManager.class).addView(l, p);
            volumeView = l;
        }
        ((android.widget.ProgressBar) volumeView.getChildAt(0)).setProgress(now);
        ((TextView) volumeView.getChildAt(1)).setText(now == 0 ? "Mute" : String.valueOf(now));
        main.removeCallbacks(hideVolume);
        main.postDelayed(hideVolume, 2000);
    }

    private void hideVolume() {
        main.removeCallbacks(hideVolume);
        if (volumeView != null) getSystemService(WindowManager.class).removeView(volumeView);
        volumeView = null;
    }

    private void hideCode() {
        main.removeCallbacks(hide);
        if (codeView != null) getSystemService(WindowManager.class).removeView(codeView);
        codeView = null;
    }
}
