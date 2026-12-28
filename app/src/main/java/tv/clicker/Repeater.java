package tv.clicker;

import java.util.function.Consumer;

/**
 * Repeats a held key on the TV itself, so Wi-Fi hiccups can't make scrolling stutter. The phone renews the hold
 * while the finger is down; if it goes quiet the repeat ends by itself.
 */
final class Repeater {
    static final long LEASE_MS = 900;
    private final Consumer<String> press;
    private String key, id, stopped;
    private long until;

    Repeater(Consumer<String> press) { this.press = press; }

    /** Starts or renews a hold. A start that arrives after its own stop is ignored. */
    synchronized void hold(String key, String id, long now) {
        if (id.equals(stopped)) return;
        until = now + LEASE_MS;
        if (id.equals(this.id)) return;
        this.key = key;
        this.id = id;
        Thread t = new Thread(() -> run(id), "clicker-repeat");
        t.setDaemon(true);
        t.start();
    }

    synchronized void stop(String id) {
        stopped = id;
        if (id.equals(this.id)) this.id = null;
    }

    synchronized void stopAll() { id = null; }

    /** The key to press now, or null once this hold is over. */
    synchronized String due(String id, long now) {
        if (!id.equals(this.id)) return null;
        if (now >= until) { this.id = null; return null; }
        return key;
    }

    /** Starts gently, then speeds up. */
    static long gap(int n) { return Math.max(90, 210 - 15L * n); }

    private void run(String id) {
        for (int n = 0; ; n++) {
            long began = System.nanoTime() / 1_000_000;
            String k = due(id, began);
            if (k == null) return;
            press.accept(k);
            try { Thread.sleep(Math.max(20, gap(n) - (System.nanoTime() / 1_000_000 - began))); }
            catch (InterruptedException e) { return; }
        }
    }
}
