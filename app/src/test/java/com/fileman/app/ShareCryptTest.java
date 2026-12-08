package com.fileman.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class ShareCryptTest {
    private static byte[] token(int seed) {
        byte[] t = new byte[16];
        new Random(seed).nextBytes(t);
        return t;
    }

    private static byte[] encrypt(byte[] key, byte[] data) throws Exception {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        ShareCrypt.Out out = new ShareCrypt.Out(raw, key);
        out.write(data, 0, data.length);
        out.flush();
        return raw.toByteArray();
    }

    private static byte[] readAll(ShareCrypt.In in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[7000];
        int r;
        while ((r = in.read(b, 0, b.length)) >= 0) o.write(b, 0, r);
        return o.toByteArray();
    }

    @Test
    public void roundTripLargePayload() throws Exception {
        ShareCrypt.Keys k = ShareCrypt.derive(token(1), ShareCrypt.nonce(), ShareCrypt.nonce());
        byte[] data = new byte[ShareCrypt.CHUNK * 3 + 123];
        new Random(7).nextBytes(data);
        byte[] wire = encrypt(k.c2s, data);
        assertFalse(Arrays.equals(data, Arrays.copyOf(wire, data.length)));
        assertArrayEquals(data, readAll(new ShareCrypt.In(new ByteArrayInputStream(wire), k.c2s)));
    }

    @Test
    public void flippedByteIsRejected() throws Exception {
        ShareCrypt.Keys k = ShareCrypt.derive(token(2), ShareCrypt.nonce(), ShareCrypt.nonce());
        byte[] wire = encrypt(k.c2s, "hello share".getBytes("UTF-8"));
        wire[wire.length - 1] ^= 1;
        try {
            readAll(new ShareCrypt.In(new ByteArrayInputStream(wire), k.c2s));
            fail();
        } catch (IOException expected) {
            assertEquals("auth", expected.getMessage());
        }
    }

    @Test
    public void wrongTokenIsRejected() throws Exception {
        byte[] cn = ShareCrypt.nonce();
        byte[] sn = ShareCrypt.nonce();
        ShareCrypt.Keys good = ShareCrypt.derive(token(3), cn, sn);
        ShareCrypt.Keys bad = ShareCrypt.derive(token(4), cn, sn);
        byte[] wire = encrypt(good.c2s, new byte[]{1, 2, 3});
        try {
            readAll(new ShareCrypt.In(new ByteArrayInputStream(wire), bad.c2s));
            fail();
        } catch (IOException expected) {
        }
    }

    @Test
    public void directionKeysDifferAndDependOnNonces() throws Exception {
        byte[] t = token(5);
        byte[] cn = ShareCrypt.nonce();
        byte[] sn = ShareCrypt.nonce();
        ShareCrypt.Keys a = ShareCrypt.derive(t, cn, sn);
        ShareCrypt.Keys b = ShareCrypt.derive(t, cn, ShareCrypt.nonce());
        assertFalse(Arrays.equals(a.c2s, a.s2c));
        assertFalse(Arrays.equals(a.c2s, b.c2s));
    }

    @Test
    public void replayedFrameOutOfOrderIsRejected() throws Exception {
        ShareCrypt.Keys k = ShareCrypt.derive(token(6), ShareCrypt.nonce(), ShareCrypt.nonce());
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        ShareCrypt.Out out = new ShareCrypt.Out(raw, k.c2s);
        out.write(new byte[]{1});
        out.flush();
        int firstLen = raw.size();
        out.write(new byte[]{2});
        out.flush();
        byte[] wire = raw.toByteArray();
        byte[] swapped = new byte[wire.length];
        System.arraycopy(wire, firstLen, swapped, 0, wire.length - firstLen);
        System.arraycopy(wire, 0, swapped, wire.length - firstLen, firstLen);
        try {
            readAll(new ShareCrypt.In(new ByteArrayInputStream(swapped), k.c2s));
            fail();
        } catch (IOException expected) {
        }
    }
}
