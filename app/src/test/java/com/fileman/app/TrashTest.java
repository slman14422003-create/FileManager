package com.fileman.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

public class TrashTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private File file(File dir, String name) throws Exception {
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(1);
        }
        return f;
    }

    @Test
    public void movesAndRestores() throws Exception {
        File vol = tmp.newFolder("vol");
        File f = file(vol, "a.txt");
        assertTrue(Trash.put(vol, f, 1000));
        assertFalse(f.exists());
        assertEquals(1, Trash.list(vol).size());
        assertNotNull(Trash.restore(Trash.list(vol).get(0)));
        assertTrue(f.exists());
        assertTrue(Trash.list(vol).isEmpty());
    }

    @Test
    public void moveReturnsEntryForUndo() throws Exception {
        File vol = tmp.newFolder("vol");
        File f = file(vol, "a.txt");
        Trash.Entry e = Trash.move(vol, f, 1000);
        assertNotNull(e);
        assertEquals(f, Trash.restore(e));
        assertTrue(f.exists());
    }

    @Test
    public void restoreNeverOverwrites() throws Exception {
        File vol = tmp.newFolder("vol");
        Trash.put(vol, file(vol, "a.txt"), 1000);
        File newer = file(vol, "a.txt");
        File back = Trash.restore(Trash.list(vol).get(0));
        assertEquals("a (2).txt", back.getName());
        assertTrue(newer.exists());
    }

    @Test
    public void refusesRootOutsideAndItself() throws Exception {
        File vol = tmp.newFolder("vol");
        assertFalse(Trash.put(vol, vol, 1));
        assertFalse(Trash.put(vol, file(tmp.getRoot(), "out.txt"), 1));
        Trash.put(vol, file(vol, "a.txt"), 1);
        assertFalse(Trash.put(vol, new File(vol, Trash.DIR), 2));
    }

    @Test
    public void purgesOnlyExpired() throws Exception {
        File vol = tmp.newFolder("vol");
        Trash.put(vol, file(vol, "old.txt"), 0);
        Trash.put(vol, file(vol, "new.txt"), Trash.KEEP);
        assertEquals(1, Trash.purge(vol, Trash.KEEP + 1));
        assertEquals("new.txt", Trash.list(vol).get(0).from.getName());
    }

    @Test
    public void erasingNeverFollowsLinks() throws Exception {
        File vol = tmp.newFolder("vol");
        File outside = tmp.newFolder("outside");
        File precious = file(outside, "keep.txt");
        File dir = new File(vol, "d");
        assertTrue(dir.mkdir());
        Files.createSymbolicLink(new File(dir, "link").toPath(), outside.toPath());
        Trash.put(vol, dir, 0);
        Trash.purge(vol, Trash.KEEP + 1);
        assertTrue(precious.exists());
        assertTrue(Trash.list(vol).isEmpty());
    }
}
