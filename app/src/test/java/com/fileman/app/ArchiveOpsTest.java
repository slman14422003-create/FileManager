package com.fileman.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class ArchiveOpsTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private static class TestHost implements ArchiveOps.Host {
        int cancelAfterNames = -1;
        int names;
        int lastPercent = -1;

        @Override
        public boolean cancelled() {
            return cancelAfterNames >= 0 && names >= cancelAfterNames;
        }

        @Override
        public synchronized void name(String name) {
            names++;
        }

        @Override
        public void percent(int pct) {
            lastPercent = pct;
        }
    }

    private Set<String> entries(File zip) throws IOException {
        Set<String> out = new HashSet<>();
        try (ZipFile z = new ZipFile(zip)) {
            java.util.Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements()) out.add(e.nextElement().getName());
        }
        return out;
    }

    private String entryText(File zip, String name) throws IOException {
        try (ZipFile z = new ZipFile(zip)) {
            try (InputStream in = z.getInputStream(z.getEntry(name))) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) != -1) bo.write(b, 0, n);
                return new String(bo.toByteArray(), "UTF-8");
            }
        }
    }

    private void assertUnsafe(File zip, File dest) throws Exception {
        try {
            ArchiveOps.extract(zip, dest, new TestHost());
            fail();
        } catch (FileOps.Failed e) {
            assertEquals(FileOps.Failed.UNSAFE, e.code);
        }
    }

    @Test
    public void compressRoundTrip() throws Exception {
        File src = tmp.newFolder("src");
        File d = tmp.newFolder("src", "d");
        FsKit.write(d, "a.txt", "alpha");
        FsKit.write(d, "sub/b.txt", "beta");
        File lone = FsKit.write(src, "c.txt", "gamma");
        tmp.newFolder("src", "d", "empty");
        File out = new File(src, "out.zip");
        TestHost h = new TestHost();
        ArchiveOps.compress(Arrays.asList(d, lone), out, false, h);
        assertEquals(new HashSet<>(Arrays.asList("d/", "d/a.txt", "d/sub/", "d/sub/b.txt", "d/empty/", "c.txt")), entries(out));
        assertEquals("beta", entryText(out, "d/sub/b.txt"));
        assertEquals("gamma", entryText(out, "c.txt"));
        assertEquals("alpha", FsKit.read(new File(d, "a.txt")));
    }

    @Test
    public void compressNeverOverwritesAnExistingArchive() throws Exception {
        File src = tmp.newFolder("src");
        File a = FsKit.write(src, "a.txt", "alpha");
        File existing = FsKit.write(src, "out.zip", "precious");
        try {
            ArchiveOps.compress(Collections.singletonList(a), existing, false, new TestHost());
            fail();
        } catch (FileOps.Failed e) {
            assertEquals(FileOps.Failed.EXISTS, e.code);
        }
        assertEquals("precious", FsKit.read(existing));
        assertEquals("alpha", FsKit.read(a));
    }

    @Test
    public void compressLeavesItsOwnOutputOutOfTheArchive() throws Exception {
        File d = tmp.newFolder("d");
        FsKit.write(d, "a.txt", "alpha");
        File out = new File(d, "d.zip");
        ArchiveOps.compress(Collections.singletonList(d), out, true, new TestHost());
        assertEquals(new HashSet<>(Arrays.asList("d/", "d/a.txt")), entries(out));
    }

    @Test
    public void cancelledCompressRemovesPartialArchiveAndKeepsSources() throws Exception {
        File src = tmp.newFolder("src");
        List<File> files = new ArrayList<>();
        for (int i = 0; i < 4; i++) files.add(FsKit.write(src, "f" + i + ".txt", "data" + i));
        File out = new File(tmp.newFolder("dest"), "out.zip");
        TestHost h = new TestHost();
        h.cancelAfterNames = 2;
        try {
            ArchiveOps.compress(files, out, false, h);
            fail();
        } catch (FileOps.Cancelled expected) {
        }
        assertFalse(out.exists());
        for (int i = 0; i < 4; i++) assertEquals("data" + i, FsKit.read(new File(src, "f" + i + ".txt")));
    }

    @Test
    public void compressSkipsLinks() throws Exception {
        File outside = tmp.newFolder("outside");
        FsKit.write(outside, "secret.txt", "s");
        File d = tmp.newFolder("d");
        FsKit.write(d, "a.txt", "alpha");
        if (!FsKit.symlink(new File(d, "link"), outside)) return;
        File out = new File(tmp.getRoot(), "o.zip");
        ArchiveOps.compress(Collections.singletonList(d), out, false, new TestHost());
        assertEquals(new HashSet<>(Arrays.asList("d/", "d/a.txt")), entries(out));
    }

    @Test
    public void extractRoundTripOnBothPaths() throws Exception {
        File many = FsKit.zip(new File(tmp.getRoot(), "many.zip"), "d/", "", "d/a.txt", "alpha", "d/sub/b.txt", "beta", "c.txt", "gamma");
        File destMany = tmp.newFolder("destMany");
        assertEquals(3, ArchiveOps.extract(many, destMany, new TestHost()));
        assertEquals("beta", FsKit.read(new File(destMany, "d/sub/b.txt")));
        assertEquals("gamma", FsKit.read(new File(destMany, "c.txt")));
        File one = FsKit.zip(new File(tmp.getRoot(), "one.zip"), "x/y.txt", "solo");
        File destOne = tmp.newFolder("destOne");
        assertEquals(1, ArchiveOps.extract(one, destOne, new TestHost()));
        assertEquals("solo", FsKit.read(new File(destOne, "x/y.txt")));
    }

    @Test
    public void extractNeverOverwritesExistingFilesOnBothPaths() throws Exception {
        File many = FsKit.zip(new File(tmp.getRoot(), "many.zip"), "a.txt", "new-a", "d/b.txt", "new-b", "c.txt", "new-c");
        File dest = tmp.newFolder("dest");
        FsKit.write(dest, "a.txt", "old-a");
        FsKit.write(dest, "d/b.txt", "old-b");
        assertEquals(3, ArchiveOps.extract(many, dest, new TestHost()));
        assertEquals("old-a", FsKit.read(new File(dest, "a.txt")));
        assertEquals("new-a", FsKit.read(new File(dest, "a (1).txt")));
        assertEquals("old-b", FsKit.read(new File(dest, "d/b.txt")));
        assertEquals("new-b", FsKit.read(new File(dest, "d/b (1).txt")));
        assertEquals("new-c", FsKit.read(new File(dest, "c.txt")));
        File one = FsKit.zip(new File(tmp.getRoot(), "one.zip"), "a.txt", "newer-a");
        assertEquals(1, ArchiveOps.extract(one, dest, new TestHost()));
        assertEquals("old-a", FsKit.read(new File(dest, "a.txt")));
        assertEquals("new-a", FsKit.read(new File(dest, "a (1).txt")));
        assertEquals("newer-a", FsKit.read(new File(dest, "a (2).txt")));
    }

    @Test
    public void duplicateNamesInsideOneArchiveDoNotClobberEachOther() throws Exception {
        File zip = new File(tmp.getRoot(), "dup.zip");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
            for (String body : new String[]{"one", "two", "three", "four"}) {
                z.putNextEntry(new ZipEntry("a.txt"));
                z.write(body.getBytes("UTF-8"));
                z.closeEntry();
            }
        } catch (java.util.zip.ZipException e) {
            return;
        }
        File dest = tmp.newFolder("dest");
        ArchiveOps.extract(zip, dest, new TestHost());
        assertEquals(4, dest.list().length);
    }

    @Test
    public void cancelledExtractNeverTouchesExistingFilesOnBothPaths() throws Exception {
        byte[] big = FsKit.bytes(2 * 1024 * 1024, 3);
        String bigText = new String(big, "ISO-8859-1");
        for (int variant = 0; variant < 2; variant++) {
            File dir = tmp.newFolder("v" + variant);
            File zip = variant == 0
                    ? FsKit.zip(new File(dir, "z.zip"), "a.txt", bigText, "b.txt", bigText)
                    : FsKit.zip(new File(dir, "z.zip"), "a.txt", bigText);
            File dest = tmp.newFolder("dest" + variant);
            FsKit.write(dest, "a.txt", "precious");
            FsKit.write(dest, "b.txt", "precious-b");
            TestHost h = new TestHost();
            h.cancelAfterNames = 1;
            try {
                ArchiveOps.extract(zip, dest, h);
                fail();
            } catch (FileOps.Cancelled expected) {
            }
            assertEquals("precious", FsKit.read(new File(dest, "a.txt")));
            assertEquals("precious-b", FsKit.read(new File(dest, "b.txt")));
            assertEquals(Arrays.asList("a.txt", "b.txt"), Arrays.asList(FsKit.names(dest)));
            assertTrue(zip.exists());
        }
    }

    @Test
    public void extractRejectsEntriesThatEscapeTheFolderOnBothPaths() throws Exception {
        String[][] bad = {
                {"../evil.txt"},
                {"a/../../evil.txt"},
                {"..\\evil.txt"},
                {"a\\..\\..\\evil.txt"},
        };
        int n = 0;
        for (String[] b : bad) {
            for (int variant = 0; variant < 2; variant++) {
                File root = tmp.newFolder("t" + (n++));
                File dest = new File(root, "dest");
                assertTrue(dest.mkdir());
                File zip = variant == 0
                        ? FsKit.zip(new File(root, "z.zip"), "ok.txt", "fine", b[0], "evil", "more.txt", "m")
                        : FsKit.zip(new File(root, "z.zip"), b[0], "evil");
                try {
                    ArchiveOps.extract(zip, dest, new TestHost());
                } catch (FileOps.Failed e) {
                    assertEquals(FileOps.Failed.UNSAFE, e.code);
                }
                assertEquals(Arrays.asList("dest", "z.zip"), Arrays.asList(FsKit.names(root)));
                assertFalse(new File(dest, "evil.txt").exists());
                for (String kid : FsKit.names(dest)) assertTrue(kid.equals("ok.txt") || kid.equals("more.txt"));
            }
        }
    }

    @Test
    public void absoluteEntryNamesStayInsideTheFolder() throws Exception {
        for (int variant = 0; variant < 2; variant++) {
            File root = tmp.newFolder("r" + variant);
            File dest = new File(root, "dest");
            assertTrue(dest.mkdir());
            File zip = variant == 0
                    ? FsKit.zip(new File(root, "z.zip"), "/abs.txt", "x", "other.txt", "y")
                    : FsKit.zip(new File(root, "z.zip"), "/abs.txt", "x");
            try {
                ArchiveOps.extract(zip, dest, new TestHost());
            } catch (FileOps.Failed e) {
                assertEquals(FileOps.Failed.UNSAFE, e.code);
            }
            assertEquals(Arrays.asList("dest", "z.zip"), Arrays.asList(FsKit.names(root)));
        }
    }

    @Test
    public void extractNeverWritesThroughALinkInsideTheFolder() throws Exception {
        for (int variant = 0; variant < 2; variant++) {
            File root = tmp.newFolder("l" + variant);
            File outside = new File(root, "outside");
            File dest = new File(root, "dest");
            assertTrue(outside.mkdir());
            assertTrue(dest.mkdir());
            if (!FsKit.symlink(new File(dest, "out"), outside)) return;
            File zip = variant == 0
                    ? FsKit.zip(new File(root, "z.zip"), "out/sub/x.txt", "x", "out/y.txt", "y", "z.txt", "z")
                    : FsKit.zip(new File(root, "z.zip"), "out/sub/x.txt", "x");
            assertUnsafe(zip, dest);
            assertEquals(0, outside.list().length);
        }
    }

    @Test
    public void extractIntoExistingFolderMergesDirectories() throws Exception {
        File dest = tmp.newFolder("dest");
        FsKit.write(dest, "d/keep.txt", "keep");
        File zip = FsKit.zip(new File(tmp.getRoot(), "z.zip"), "d/", "", "d/new.txt", "new", "e.txt", "e");
        assertEquals(2, ArchiveOps.extract(zip, dest, new TestHost()));
        assertEquals("keep", FsKit.read(new File(dest, "d/keep.txt")));
        assertEquals("new", FsKit.read(new File(dest, "d/new.txt")));
    }

    @Test
    public void fileInTheWayOfAFolderFailsWithoutTouchingIt() throws Exception {
        File dest = tmp.newFolder("dest");
        File blocker = FsKit.write(dest, "d", "i am a file");
        File zip = FsKit.zip(new File(tmp.getRoot(), "z.zip"), "d/a.txt", "a", "d/b.txt", "b");
        try {
            ArchiveOps.extract(zip, dest, new TestHost());
            fail();
        } catch (IOException expected) {
        }
        assertEquals("i am a file", FsKit.read(blocker));
        assertEquals(1, dest.list().length);
    }

    @Test
    public void brokenArchiveFailsAndCreatesNothing() throws Exception {
        File zip = FsKit.write(tmp.getRoot(), "bad.zip", "this is not a zip file at all");
        File dest = tmp.newFolder("dest");
        try {
            ArchiveOps.extract(zip, dest, new TestHost());
            fail();
        } catch (IOException expected) {
        }
        assertEquals(0, dest.list().length);
        assertEquals("this is not a zip file at all", FsKit.read(zip));
    }

    @Test
    public void percentReachesOnlyBelowHundredUntilDone() throws Exception {
        File zip = FsKit.zip(new File(tmp.getRoot(), "z.zip"), "a.txt", "aaaa", "b.txt", "bbbb");
        TestHost h = new TestHost();
        ArchiveOps.extract(zip, tmp.newFolder("dest"), h);
        assertTrue(h.lastPercent <= 99);
    }
}
