package com.archos.filecorelibrary;

import com.archos.mediacenter.video.utils.LibraryBackup;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.io.FileOutputStream;
import org.junit.After;
import org.junit.Test;

import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import static org.junit.Assert.*;

public class ProfileStorageTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void switchingCannotOverwriteAnotherBackup() {
        File root = temp.getRoot();
        reset();
        File main = LibraryBackup.file(root);
        assertEquals(new File(root, "backup.zip"), main);
        ProfileStorage.initialize(1, "first");
        File first = LibraryBackup.file(root);
        assertNotEquals(main, first);
        ProfileStorage.initialize(2, "second");
        assertNotEquals(first, LibraryBackup.file(root));
        ProfileStorage.initialize(1, "first");
        assertEquals(first, LibraryBackup.file(root));
    }

    private File archive(String... entries) throws IOException {
        File file = temp.newFile();
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(file))) {
            for (String entry : entries) {
                out.putNextEntry(new ZipEntry(entry));
                out.write(1);
                out.closeEntry();
            }
        }
        return file;
    }

    @Test public void backupRequiresDatabaseAndContainedPaths() throws IOException {
        LibraryBackup.validate(archive("media.db", "scraper_posters/example.jpg"));
        File missing = archive("credentials_db");
        File invalid = archive("media.db", "scraper_posters/../other/image.jpg");
        assertThrows(IOException.class, () -> LibraryBackup.validate(missing));
        assertThrows(IOException.class, () -> LibraryBackup.validate(invalid));
    }

    @After public void reset() {
        ProfileStorage.initialize(0, "local_0");
    }

    @Test public void mainKeepsExistingData() {
        reset();
        assertEquals("media.db", ProfileStorage.name("media.db"));
        assertEquals(".archos.resume.xml", ProfileStorage.resumeSuffix());
        assertTrue(ProfileStorage.ownsDatabase("credentials_db"));
        assertFalse(ProfileStorage.ownsDatabase("profile_1_credentials_db"));
    }

    @Test public void resetOnlyTouchesCurrentLibrary() {
        ProfileStorage.initialize(1, "first");
        assertTrue(ProfileStorage.ownsDatabase("profile_1_media.db-wal"));
        assertFalse(ProfileStorage.ownsDatabase("profile_10_media.db"));
        assertFalse(ProfileStorage.ownsDatabase("media.db"));
        assertEquals("profile_1_NET_LATEST_ADDRESS", ProfileStorage.name("NET_LATEST_ADDRESS"));
    }

    @Test public void installationsSharingAFolderUseDistinctResumeFiles() {
        ProfileStorage.initialize(1, "first");
        String suffix = ProfileStorage.resumeSuffix();
        ProfileStorage.initialize(1, "second");
        assertNotEquals(suffix, ProfileStorage.resumeSuffix());
        assertEquals(".archos.resume.second.xml", ProfileStorage.resumeSuffix());
    }

    @Test public void traktSwitchesScopeKeysBeforeDefaultValuesAreSaved() throws Exception {
        NodeList nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("res/xml/preferences_video.xml")).getElementsByTagName("*");
        for (String key : new String[]{"trakt_sync_resume", "trakt_live_scrobbling"}) {
            int matches = 0;
            for (int i = 0; i < nodes.getLength(); i++) {
                Element element = (Element) nodes.item(i);
                if (key.equals(element.getAttribute("android:key"))) {
                    assertEquals("com.archos.mediacenter.video.utils.ProfileCheckBoxPreference",
                            element.getTagName());
                    matches++;
                }
            }
            assertEquals(key, 1, matches);
        }
    }
}
