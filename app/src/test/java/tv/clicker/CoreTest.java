package tv.clicker;

import static org.junit.Assert.*;
import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.util.Collections;

public class CoreTest {
    private static Http.Request read(String s) throws Exception { return Http.read(new ByteArrayInputStream(s.getBytes("UTF-8"))); }
    private static void refused(String s) throws Exception {
        try { read(s); fail("accepted: " + s); } catch (IllegalArgumentException expected) { }
    }

    @Test public void readsRequest() throws Exception {
        Http.Request r = read("POST /key HTTP/1.1\r\nX-Clicker: 1\r\nContent-Length: 5\r\n\r\nhello");
        assertEquals("/key", r.path); assertEquals("1", r.headers.get("x-clicker")); assertEquals("hello", r.body);
        assertNull(read(""));
    }
    @Test public void refusesBadRequests() throws Exception {
        refused("GET /\r\n\r\n");
        refused("POST / HTTP/1.1\r\nContent-Length: 999999\r\n\r\n");
        refused("POST / HTTP/1.1\r\nContent-Length: -1\r\n\r\n");
        refused("POST / HTTP/1.1\r\nContent-Length: 9\r\n\r\nshort");
        refused("POST / HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n");
    }
    @Test public void onlyHomeNetwork() throws Exception {
        assertTrue(Http.isLocal(InetAddress.getByName("192.168.0.5")));
        assertFalse(Http.isLocal(InetAddress.getByName("8.8.8.8")));
        assertFalse(Http.isLocal(InetAddress.getByName("2001:db8::1")));
    }
    @Test public void pairs() {
        Pairing p = new Pairing(Collections.emptySet());
        String t = p.redeem(p.newCode(0), 1);
        assertTrue(p.allows(t)); assertFalse(p.allows("x")); assertFalse(p.allows(null));
        assertFalse(p.saved().contains(t));
        assertTrue(new Pairing(p.saved()).allows(t));
        p.forgetAll(); assertFalse(p.allows(t));
    }
    @Test public void codeWorksOnceAndExpires() {
        Pairing p = new Pairing(Collections.emptySet());
        String c = p.newCode(0);
        assertNull(p.redeem(c, Pairing.CODE_LIFE_MS));
        c = p.newCode(Pairing.CODE_LIFE_MS);
        assertNotNull(p.redeem(c, Pairing.CODE_LIFE_MS + 1));
        assertNull(p.redeem(c, Pairing.CODE_LIFE_MS + 2));
    }
    @Test public void limitsGuessesEvenIfAskedAgain() {
        Pairing p = new Pairing(Collections.emptySet());
        String c = p.newCode(0);
        for (int i = 0; i < Pairing.MAX_TRIES; i++) assertNull(p.redeem("nope", 1));
        assertEquals(c, p.newCode(2));
        assertNull(p.redeem(c, 3));
    }
    @Test public void readsCookie() {
        assertEquals("ab", Http.cookieToken("x=1; clicker=ab; y=2"));
        assertNull(Http.cookieToken("notclicker=ab")); assertNull(Http.cookieToken(null));
    }
    @Test public void volumeCurve() {
        assertEquals(0f, Volume.decibels(Volume.MAX, false), 0);
        assertEquals(-100f, Volume.decibels(Volume.MAX, true), 0);
        for (int i = 1; i <= Volume.MAX; i++) assertTrue(Volume.decibels(i, false) > Volume.decibels(i - 1, false));
    }
    @Test public void holdEndsOnStopOrSilence() {
        Repeater r = new Repeater(k -> { });
        r.stop("late"); r.hold("up", "late", 0); assertNull(r.due("late", 1));
        r.hold("up", "a", 0); assertEquals("up", r.due("a", 1));
        r.hold("up", "a", 800); assertEquals("up", r.due("a", 1000));
        assertNull(r.due("a", 800 + Repeater.LEASE_MS));
        r.hold("left", "b", 0); r.stop("b"); assertNull(r.due("b", 1));
        r.hold("left", "c", 0); r.stop("other"); assertEquals("left", r.due("c", 1)); r.stopAll();
    }
    @Test public void forgetsOnePhone() {
        Pairing p = new Pairing(new java.util.HashSet<>());
        String a = p.redeem(p.newCode(0), 1), b = p.redeem(p.newCode(2), 3);
        p.forget(a); assertFalse(p.allows(a)); assertTrue(p.allows(b));
    }
}
