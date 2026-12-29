package tv.clicker;

import android.content.SharedPreferences;
import android.media.audiofx.DynamicsProcessing;
import android.util.Log;

/**
 * Turns down everything the Chromecast plays. Over HDMI it always sends full volume and asks the TV set to
 * do the rest over CEC, and the system's own volume stays locked even with CEC off, so this lowers the sound itself.
 */
final class Volume {
    static final int MAX = 20;
    private final SharedPreferences prefs;
    private DynamicsProcessing fx;
    private int level;
    private boolean muted;

    Volume(SharedPreferences prefs) {
        this.prefs = prefs;
        int saved = prefs.getInt("volume", MAX);
        if (prefs.contains("level")) saved = Math.round(prefs.getInt("level", 25) * MAX / 25f); // briefly had 25 steps
        level = Math.max(0, Math.min(MAX, saved));
        muted = prefs.getBoolean("muted", false);
        apply();
    }

    static float decibels(int level, boolean muted) {
        return muted || level <= 0 ? -100f : -2.5f * (MAX - level);
    }

    synchronized boolean change(int by) {
        muted = false;
        level = Math.max(0, Math.min(MAX, level + by));
        return apply();
    }

    synchronized boolean toggleMute() { muted = !muted; return apply(); }
    synchronized int shown() { return muted ? 0 : level; }

    synchronized void release() { if (fx != null) fx.release(); fx = null; }

    private boolean apply() {
        prefs.edit().putInt("volume", level).remove("level").putBoolean("muted", muted).apply();
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (fx == null) {
                    fx = new DynamicsProcessing(Integer.MAX_VALUE, 0, new DynamicsProcessing.Config.Builder(
                            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, false, 0, false, 0, false, 0, false).build());
                }
                fx.setInputGainAllChannelsTo(decibels(level, muted));
                fx.setEnabled(muted || level < MAX); // untouched sound at full volume
                return true;
            } catch (RuntimeException e) { // the audio server restarted, or refused
                Log.w("Clicker", "volume: " + e);
                release();
            }
        }
        return false;
    }
}
