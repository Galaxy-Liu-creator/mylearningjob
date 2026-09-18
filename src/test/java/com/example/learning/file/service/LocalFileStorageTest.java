package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalFileStorageTest {
    @TempDir Path root;

    @Test
    void rejectsTraversalDriveUncNulBackslashAndEncodedTraversal() {
        LocalFileStorage storage = storage(root);
        String[] invalid = {
                "../outside.txt",
                "nested/../../outside.txt",
                "C:/Windows/system.ini",
                "C:\\Windows\\system.ini",
                "\\\\server\\share\\file.txt",
                ".",
                "nested/..",
                "nested/./file.txt",
                "safe/evil\0.txt",
                "%2e%2e/outside.txt",
                "..%2foutside.txt",
                "%5c%5cserver%5cshare"
        };

        for (String key : invalid) {
            BusinessException exception = assertThrows(BusinessException.class, () -> storage.delete(key), key);
            assertEquals(ErrorCode.PARAM_ERROR, exception.getErrorCode(), key);
        }
    }

    @Test
    void storeAsAndPathStayInsideTheConfiguredRoot() throws IOException {
        LocalFileStorage storage = storage(root);
        MockMultipartFile upload = new MockMultipartFile("file", "note.txt", "text/plain", "safe".getBytes());

        storage.storeAs(upload, "imports/one.txt");
        Path resolved = storage.path("imports/one.txt");

        assertTrue(resolved.startsWith(root.toRealPath()));
        assertEquals("safe", Files.readString(resolved));
    }

    @Test
    void rejectsAnInsidePathThatTraversesAnOutsideSymbolicLink() throws IOException {
        Path configuredRoot = Files.createDirectories(root.resolve("configured"));
        Path outside = Files.createDirectories(root.resolve("outside"));
        Path link = configuredRoot.resolve("linked");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException exception) {
            return; // Filesystem cannot create symlinks; CI/Linux executes this branch fully.
        }
        LocalFileStorage storage = storage(configuredRoot);
        MockMultipartFile upload = new MockMultipartFile("file", "note.txt", "text/plain", "safe".getBytes());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> storage.storeAs(upload, "linked/escape.txt"));

        assertEquals(ErrorCode.PARAM_ERROR, exception.getErrorCode());
        assertTrue(Files.notExists(outside.resolve("escape.txt")));
    }

    @Test
    void missingInRootFileIsNotReportedAsTraversal() {
        LocalFileStorage storage = storage(root);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> storage.path("imports/missing.txt"));

        assertEquals(ErrorCode.NOT_FOUND, exception.getErrorCode());
    }

    @Test
    void deleteIsIdempotentForAMissingValidFileButRejectsDirectories() throws IOException {
        LocalFileStorage storage = storage(root);

        storage.delete("imports/missing.txt");
        Files.createDirectories(root.resolve("imports/empty-directory"));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> storage.delete("imports/empty-directory"));
        assertEquals(ErrorCode.PARAM_ERROR, exception.getErrorCode());
        assertTrue(Files.isDirectory(root.resolve("imports/empty-directory")));
    }

    private LocalFileStorage storage(Path directory) {
        return new LocalFileStorage(new AppProperties(null,
                new AppProperties.Upload(directory.toString(), "/upload"), null));
    }
}
