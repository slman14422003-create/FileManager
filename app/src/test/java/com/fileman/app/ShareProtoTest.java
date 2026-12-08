package com.fileman.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ShareProtoTest {
    @Test
    public void cleanRelRejectsTraversal() {
        assertNull(ShareProto.cleanRel("../x"));
        assertNull(ShareProto.cleanRel("a/../b"));
        assertNull(ShareProto.cleanRel("a\\..\\b"));
        assertNull(ShareProto.cleanRel(""));
        assertNull(ShareProto.cleanRel(null));
        assertNull(ShareProto.cleanRel("///"));
    }

    @Test
    public void cleanRelNormalisesNames() {
        assertEquals("a/b_c", ShareProto.cleanRel("a\\b:c"));
        assertEquals("a/b", ShareProto.cleanRel("/a/./b/"));
        assertEquals("x_y", ShareProto.cleanRel("x*y"));
    }

    @Test
    public void tokenRoundTrip() {
        String t = ShareProto.newToken();
        assertEquals(32, t.length());
        assertEquals(t, ShareProto.hex(ShareProto.unhex(t)));
        assertArrayEquals(new byte[]{0, 1, (byte) 0xff, 16, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                ShareProto.unhex("0001ff10000000000000000000000000"));
    }

    @Test
    public void unhexRejectsBadInput() {
        assertNull(ShareProto.unhex(null));
        assertNull(ShareProto.unhex("abc"));
        assertNull(ShareProto.unhex("zz01ff10000000000000000000000000"));
    }
}
