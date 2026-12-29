package com.fileman.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class RulesTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void sameProjectSameKey() {
        for (String n : new String[]{"FileManager-main.zip", "FileManager-main_1.zip", "FileManager-main (2).zip",
                "FileManager-main (1) (2)", "slman14422003-create-FileManager-080a49f", "File-Manager-v2.0.255.apk"}) {
            assertEquals(n, "filemanager", ProjectKey.of(n));
        }
        assertNull(ProjectKey.of("IMG_2024.zip"));
    }

    @Test
    public void newestWinsByVersionThenTime() {
        assertTrue(Rules.newestFirst(2, 0, 1, 100) < 0);
        assertTrue(Rules.newestFirst(1, 100, 1, 50) < 0);
    }

    @Test
    public void copyNames() {
        assertTrue(Rules.copyName("a (1).jpg"));
        assertTrue(Rules.copyName("a - Copy.pdf"));
        assertFalse(Rules.copyName("photo_2.jpg"));
        assertFalse(Rules.VERSIONED.matcher("chapter 2.pdf").find());
        assertTrue(Rules.VERSIONED.matcher("report_v2.pdf").find());
    }

    @Test
    public void onlyLowRiskCopiesArePreselected() {
        File camera = new File("/s/DCIM/Camera/a.jpg");
        assertTrue(Rules.preselectCopy(new File("/s/Download/a.jpg"), camera));
        assertTrue(Rules.preselectCopy(new File("/s/DCIM/Camera/a (1).jpg"), camera));
        assertFalse(Rules.preselectCopy(new File("/s/Pictures/a.jpg"), camera));
    }

    @Test
    public void unrelatedArchivesAreNotSure() {
        double same = Rules.similarity(new HashSet<>(Arrays.asList("a", "b")), new HashSet<>(Arrays.asList("c", "d")));
        assertTrue(same < Rules.RELATED);
        assertTrue(Rules.similarity(new HashSet<String>(), new HashSet<String>()) < 0);
    }

    @Test
    public void extractedOnlyWhenEveryFileMatches() throws Exception {
        File zip = tmp.newFile("p.zip");
        try (ZipOutputStream o = new ZipOutputStream(new FileOutputStream(zip))) {
            o.putNextEntry(new ZipEntry("p/a.txt"));
            o.write(1);
        }
        File dir = tmp.newFolder("p");
        assertFalse(Rules.extracted(zip, dir));
        try (FileOutputStream o = new FileOutputStream(new File(dir, "a.txt"))) {
            o.write(1);
        }
        assertTrue(Rules.extracted(zip, dir));
    }
}
