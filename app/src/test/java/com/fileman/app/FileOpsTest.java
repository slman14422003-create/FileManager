package com.fileman.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class FileOpsTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private static class TestHost implements FileOps.Host {
        boolean renameWorks = true;
        int cancelAfterNames = -1;
        int names;
        final List<File> erased = new ArrayList<>();
        File truncate;

        @Override
        public boolean cancelled() {
            return cancelAfterNames >= 0 && names >= cancelAfterNames;
        }

        @Override
        public void begin(long total) {
        }

        @Override
        public synchronized void name(String name) {
            names++;
        }

        @Override
        public void bytes(long n) {
            if (truncate != null) {
                try (RandomAccessFile r = new RandomAccessFile(truncate, "rw")) {
                    r.setLength(1);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        }

        @Override
        public boolean rename(File from, File to) {
            return renameWorks && from.renameTo(to);
        }

        @Override
        public void erase(File f) {
            erased.add(f);
            FileOps.deleteTree(f);
        }
    }

    private static class Seen implements FileOps.Listener {
        final List<File> targets = new ArrayList<>();
        final List<File> moved = new ArrayList<>();
        final List<File> copied = new ArrayList<>();
        TestHost hostToArm;

        @Override
        public void target(File target) {
            targets.add(target);
            if (hostToArm != null) hostToArm.truncate = target;
        }

        @Override
        public void moved(File from, File to) {
            moved.add(to);
        }

        @Override
        public void copied(File to) {
            copied.add(to);
        }
    }

    private int paste(List<File> src, File dest, boolean cut, TestHost h, Seen s) throws IOException {
        return FileOps.paste(src, dest, cut, h, s);
    }

    @Test
    public void copyNeverOverwritesExistingFile() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File a = FsKit.write(src, "a.txt", "new");
        FsKit.write(dest, "a.txt", "old");
        assertEquals(1, paste(Collections.singletonList(a), dest, false, new TestHost(), new Seen()));
        assertEquals("old", FsKit.read(new File(dest, "a.txt")));
        assertEquals("new", FsKit.read(new File(dest, "a (1).txt")));
        assertEquals("new", FsKit.read(a));
    }

    @Test
    public void copyingTwiceKeepsEveryCopy() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File a = FsKit.write(src, "a.txt", "x");
        paste(Collections.singletonList(a), dest, false, new TestHost(), new Seen());
        paste(Collections.singletonList(a), dest, false, new TestHost(), new Seen());
        assertEquals(Arrays.asList("a (1).txt", "a.txt"), Arrays.asList(FsKit.names(dest)));
    }

    @Test
    public void copyKeepsFolderTreeAndTimes() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File d = tmp.newFolder("src", "d");
        for (int i = 0; i < 6; i++) FsKit.write(d, "sub/f" + i + ".bin", FsKit.bytes(1000 + i, i));
        FsKit.write(d, "big.bin", FsKit.bytes((int) FileOps.BIG_FILE + 1234, 9));
        assertTrue(tmp.newFolder("src", "d", "empty").isDirectory());
        File f0 = new File(d, "sub/f0.bin");
        assertTrue(f0.setLastModified(1500000000000L));
        paste(Collections.singletonList(d), dest, false, new TestHost(), new Seen());
        File copy = new File(dest, "d");
        assertTrue(FileOps.sameTree(d, copy));
        assertTrue(new File(copy, "empty").isDirectory());
        for (int i = 0; i < 6; i++) {
            assertArrayEquals(Files.readAllBytes(new File(d, "sub/f" + i + ".bin").toPath()),
                    Files.readAllBytes(new File(copy, "sub/f" + i + ".bin").toPath()));
        }
        assertArrayEquals(Files.readAllBytes(new File(d, "big.bin").toPath()), Files.readAllBytes(new File(copy, "big.bin").toPath()));
        assertEquals(f0.lastModified(), new File(copy, "sub/f0.bin").lastModified());
    }

    @Test
    public void folderCannotGoIntoItselfOrItsChildren() throws Exception {
        File d = tmp.newFolder("d");
        FsKit.write(d, "f.txt", "keep");
        File sub = tmp.newFolder("d", "sub");
        for (boolean cut : new boolean[]{false, true}) {
            for (File dest : new File[]{d, sub}) {
                try {
                    paste(Collections.singletonList(d), dest, cut, new TestHost(), new Seen());
                    fail();
                } catch (FileOps.Failed e) {
                    assertEquals(FileOps.Failed.INTO_SELF, e.code);
                }
            }
        }
        assertEquals("keep", FsKit.read(new File(d, "f.txt")));
        assertEquals(0, sub.list().length);
        assertEquals(Arrays.asList("f.txt", "sub"), Arrays.asList(FsKit.names(d)));
    }

    @Test
    public void linkIntoOwnChildIsStillRejected() throws Exception {
        File d = tmp.newFolder("d");
        File sub = tmp.newFolder("d", "sub");
        FsKit.write(d, "f.txt", "keep");
        File link = new File(tmp.getRoot(), "link");
        if (!FsKit.symlink(link, sub)) return;
        try {
            paste(Collections.singletonList(d), link, true, new TestHost(), new Seen());
            fail();
        } catch (FileOps.Failed e) {
            assertEquals(FileOps.Failed.INTO_SELF, e.code);
        }
        assertEquals("keep", FsKit.read(new File(d, "f.txt")));
    }

    @Test
    public void cancelledCopyRemovesPartialTargetAndKeepsSource() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File d = tmp.newFolder("src", "d");
        for (int i = 0; i < 5; i++) FsKit.write(d, "f" + i + ".txt", "data" + i);
        TestHost h = new TestHost();
        h.cancelAfterNames = 2;
        try {
            paste(Collections.singletonList(d), dest, false, h, new Seen());
            fail();
        } catch (FileOps.Cancelled expected) {
        }
        assertEquals(0, dest.list().length);
        for (int i = 0; i < 5; i++) assertEquals("data" + i, FsKit.read(new File(d, "f" + i + ".txt")));
    }

    @Test
    public void copyNewRefusesExistingDestinationAndLeavesItAlone() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File a = FsKit.write(src, "a.txt", "new");
        File existing = FsKit.write(dest, "a.txt", "precious");
        TestHost h = new TestHost();
        try {
            FileOps.copyNew(a, existing, h);
            fail();
        } catch (FileOps.Failed e) {
            assertEquals(FileOps.Failed.EXISTS, e.code);
        }
        assertEquals("precious", FsKit.read(existing));
        assertTrue(h.erased.isEmpty());
        File dir = tmp.newFolder("dest", "dd");
        FsKit.write(dir, "inner.txt", "inner");
        try {
            FileOps.copyNew(src, dir, h);
            fail();
        } catch (FileOps.Failed e) {
            assertEquals(FileOps.Failed.EXISTS, e.code);
        }
        assertEquals("inner", FsKit.read(new File(dir, "inner.txt")));
    }

    @Test
    public void moveRenamesAndNeverOverwrites() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File a = FsKit.write(src, "a.txt", "new");
        FsKit.write(dest, "a.txt", "old");
        Seen s = new Seen();
        assertEquals(1, paste(Collections.singletonList(a), dest, true, new TestHost(), s));
        assertFalse(a.exists());
        assertEquals("old", FsKit.read(new File(dest, "a.txt")));
        assertEquals("new", FsKit.read(new File(dest, "a (1).txt")));
        assertEquals(1, s.moved.size());
    }

    @Test
    public void movingWithinTheSameFolderChangesNothing() throws Exception {
        File d = tmp.newFolder("d");
        File a = FsKit.write(d, "a.txt", "x");
        assertEquals(0, paste(Collections.singletonList(a), d, true, new TestHost(), new Seen()));
        assertEquals(Collections.singletonList("a.txt"), Arrays.asList(FsKit.names(d)));
    }

    @Test
    public void moveAcrossVolumesCopiesVerifiesThenRemovesSource() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File d = tmp.newFolder("src", "d");
        FsKit.write(d, "x/one.txt", "1");
        FsKit.write(d, "two.txt", "22");
        TestHost h = new TestHost();
        h.renameWorks = false;
        assertEquals(1, paste(Collections.singletonList(d), dest, true, h, new Seen()));
        assertFalse(d.exists());
        assertEquals("1", FsKit.read(new File(dest, "d/x/one.txt")));
        assertEquals("22", FsKit.read(new File(dest, "d/two.txt")));
        assertEquals(Collections.singletonList(d), h.erased);
    }

    @Test
    public void failedCrossVolumeMoveKeepsOriginalAndLeavesNoTarget() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        File d = tmp.newFolder("src", "d");
        for (int i = 0; i < 4; i++) FsKit.write(d, "f" + i + ".txt", "data" + i);
        TestHost h = new TestHost();
        h.renameWorks = false;
        h.cancelAfterNames = 2;
        try {
            paste(Collections.singletonList(d), dest, true, h, new Seen());
            fail();
        } catch (FileOps.Cancelled expected) {
        }
        assertEquals(0, dest.list().length);
        for (int i = 0; i < 4; i++) assertEquals("data" + i, FsKit.read(new File(d, "f" + i + ".txt")));
        assertFalse(h.erased.contains(d));
    }

    @Test
    public void truncatedCopyIsDetectedAndOriginalIsNeverRemoved() throws Exception {
        File src = tmp.newFolder("src");
        File dest = tmp.newFolder("dest");
        byte[] data = FsKit.bytes(3 * 1024 * 1024, 4);
        File a = FsKit.write(src, "a.bin", data);
        TestHost h = new TestHost();
        h.renameWorks = false;
        Seen s = new Seen();
        s.hostToArm = h;
        try {
            paste(Collections.singletonList(a), dest, true, h, s);
            fail();
        } catch (FileOps.Failed e) {
            assertEquals(FileOps.Failed.VERIFY, e.code);
        }
        assertArrayEquals(data, Files.readAllBytes(a.toPath()));
        assertEquals(0, dest.list().length);
        assertFalse(h.erased.contains(a));
    }

    @Test
    public void sameTreeNoticesMissingAndShortFiles() throws Exception {
        File a = tmp.newFolder("a");
        File b = tmp.newFolder("b");
        FsKit.write(a, "x/f.txt", "12345");
        FsKit.write(a, "g.txt", "g");
        assertFalse(FileOps.sameTree(a, b));
        FsKit.write(b, "x/f.txt", "12345");
        assertFalse(FileOps.sameTree(a, b));
        FsKit.write(b, "g.txt", "g");
        assertTrue(FileOps.sameTree(a, b));
        FsKit.write(b, "x/f.txt", "123");
        assertFalse(FileOps.sameTree(a, b));
    }

    @Test
    public void missingSourcesAreSkipped() throws Exception {
        File dest = tmp.newFolder("dest");
        File ghost = new File(tmp.getRoot(), "ghost.txt");
        assertEquals(0, paste(Collections.singletonList(ghost), dest, false, new TestHost(), new Seen()));
        assertEquals(0, dest.list().length);
    }

    @Test
    public void importNeverOverwritesAndKeepsExisting() throws Exception {
        File dest = tmp.newFolder("dest");
        File existing = FsKit.write(dest, "x.txt", "mine");
        File made = FileOps.importStream(new java.io.ByteArrayInputStream("theirs".getBytes("UTF-8")), dest, "x.txt", new TestHost());
        assertEquals("x (1).txt", made.getName());
        assertEquals("mine", FsKit.read(existing));
        assertEquals("theirs", FsKit.read(made));
    }

    @Test
    public void failedImportLeavesNothingBehind() throws Exception {
        File dest = tmp.newFolder("dest");
        InputStream broken = new InputStream() {
            int n;

            @Override
            public int read() throws IOException {
                throw new IOException("boom");
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (n++ == 0) {
                    b[off] = 1;
                    return 1;
                }
                throw new IOException("boom");
            }
        };
        try {
            FileOps.importStream(broken, dest, "x.txt", new TestHost());
            fail();
        } catch (IOException expected) {
        }
        assertEquals(0, dest.list().length);
        TestHost h = new TestHost();
        h.cancelAfterNames = 1;
        try {
            FileOps.importStream(new java.io.ByteArrayInputStream(new byte[10]), dest, "y.txt", h);
            fail();
        } catch (FileOps.Cancelled expected) {
        }
        assertEquals(0, dest.list().length);
    }

    @Test
    public void uniqueNumbersNamesLikeTheTrash() throws Exception {
        File d = tmp.newFolder("d");
        assertEquals("a.txt", FileOps.unique(d, "a.txt").getName());
        FsKit.write(d, "a.txt", "");
        assertEquals("a (1).txt", FileOps.unique(d, "a.txt").getName());
        FsKit.write(d, "a (1).txt", "");
        assertEquals("a (2).txt", FileOps.unique(d, "a.txt").getName());
        FsKit.write(d, ".hidden", "");
        assertEquals(".hidden (1)", FileOps.unique(d, ".hidden").getName());
        tmp.newFolder("d", "dir");
        assertEquals("dir (1)", FileOps.unique(d, "dir").getName());
    }

    @Test
    public void reserveSkipsTakenNamesIncludingDanglingLinks() throws Exception {
        File d = tmp.newFolder("d");
        File link = new File(d, "a.txt");
        if (!FsKit.symlink(link, new File(tmp.getRoot(), "nowhere"))) return;
        File got = FileOps.reserve(d, "a.txt");
        assertEquals("a (1).txt", got.getName());
        assertTrue(got.isFile());
        assertEquals("a (2).txt", FileOps.unique(d, "a.txt").getName());
        assertNotNull(got);
    }

    @Test
    public void archiveBaseStripsCompoundExtensions() {
        assertEquals("a", FileOps.archiveBase("a.tar.gz"));
        assertEquals("A", FileOps.archiveBase("A.TGZ"));
        assertEquals("a.b", FileOps.archiveBase("a.b.zip"));
        assertEquals(".tgz", FileOps.archiveBase(".tgz"));
        assertEquals("noext", FileOps.archiveBase("noext"));
    }

    @Test
    public void insideMeansRealDescendantNotNamePrefix() throws Exception {
        File a = tmp.newFolder("a");
        File ab = tmp.newFolder("ab");
        File sub = tmp.newFolder("a", "s");
        assertTrue(FileOps.isInside(sub, a));
        assertTrue(FileOps.isInside(a, a));
        assertFalse(FileOps.isInside(ab, a));
        assertTrue(FileOps.isInside(new File(sub, "../s"), a));
    }

    @Test
    public void deleteTreeNeverFollowsLinks() throws Exception {
        File outside = tmp.newFolder("outside");
        File keep = FsKit.write(outside, "keep.txt", "k");
        File d = tmp.newFolder("d");
        if (!FsKit.symlink(new File(d, "link"), outside)) return;
        assertTrue(FileOps.deleteTree(d));
        assertTrue(keep.exists());
        assertFalse(d.exists());
    }
}
