package tv.clicker;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

/** One short-lived code on the TV screen buys a phone a long random token. Only token hashes are kept. */
final class Pairing {
    static final long CODE_LIFE_MS = 120_000;
    static final int MAX_TRIES = 5;

    private final SecureRandom random = new SecureRandom();
    private final Set<String> hashes;
    private String code;
    private long expires;
    private int tries;

    Pairing(Set<String> saved) { hashes = new HashSet<>(saved); }

    synchronized String newCode(long now) {
        // Asking again must not hand out fresh guesses while a code is live.
        if (code != null && now < expires) return code;
        code = String.format(java.util.Locale.ROOT, "%06d", random.nextInt(1_000_000));
        expires = now + CODE_LIFE_MS;
        tries = 0;
        return code;
    }

    /** The new token, or null if the code is wrong, expired or guessed too often. */
    synchronized String redeem(String guess, long now) {
        if (code == null || now >= expires || tries >= MAX_TRIES) return null;
        tries++;
        if (!same(code, guess)) return null;
        code = null;
        byte[] b = new byte[24];
        random.nextBytes(b);
        String token = hex(b);
        hashes.add(hash(token));
        return token;
    }

    synchronized boolean allows(String token) { return token != null && hashes.contains(hash(token)); }
    synchronized Set<String> saved() { return new HashSet<>(hashes); }
    synchronized void forget(String token) { hashes.remove(hash(token)); }
    synchronized void forgetAll() { hashes.clear(); code = null; }

    private static boolean same(String a, String b) {
        return b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static String hash(String s) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }
}
