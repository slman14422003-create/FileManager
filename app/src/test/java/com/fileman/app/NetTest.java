package com.fileman.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NetTest {
    @Test
    public void allowsGithubHostsOverHttps() {
        assertTrue(Net.allowed("https://api.github.com/repos/a/b/releases/latest"));
        assertTrue(Net.allowed("https://github.com/a/b/releases/download/v1/x.apk"));
        assertTrue(Net.allowed("https://objects.githubusercontent.com/x"));
    }

    @Test
    public void blocksEverythingElse() {
        assertFalse(Net.allowed("http://api.github.com/x"));
        assertFalse(Net.allowed("https://evil.example/x"));
        assertFalse(Net.allowed("https://github.com.evil.example/x"));
        assertFalse(Net.allowed("https://user@github.com/x"));
        assertFalse(Net.allowed("https://github.com:8443/x"));
        assertFalse(Net.allowed("ftp://github.com/x"));
        assertFalse(Net.allowed("not a url"));
        assertFalse(Net.allowed((String) null));
    }
}
