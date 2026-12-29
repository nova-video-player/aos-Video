package com.archos.mediacenter.video.utils;

import com.archos.filecorelibrary.ProfileStorage;

import java.io.File;
import java.io.IOException;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class LibraryBackup {
    private LibraryBackup() {}

    public static File file(File root) {
        File directory = ProfileStorage.current() == 0 ? root
                : new File(root, ProfileStorage.name("library"));
        return new File(directory, "backup.zip");
    }

    // Verify the archive before clearing the current library.
    public static void validate(File archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry database = zip.getEntry("media.db");
            if (database == null || database.getSize() <= 0) {
                throw new IOException("Missing media database");
            }
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                checkPath(entries.nextElement().getName());
            }
        }
    }

    public static void checkPath(String path) throws IOException {
        if (path.startsWith("/") || path.contains("\\") || ("/" + path + "/").contains("/../")) {
            throw new IOException("Invalid backup entry");
        }
    }
}
