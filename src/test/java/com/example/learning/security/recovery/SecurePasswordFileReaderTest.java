package com.example.learning.security.recovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SecurePasswordFileReaderTest {
    @TempDir Path tempDir;
    private final SecurePasswordFileReader reader = new SecurePasswordFileReader();

    @Test
    void readsOneLineFromOwnerOnlyFile() throws Exception {
        Path file = secureFile("password.txt", "Stronger#Password_2026\n");

        assertEquals("Stronger#Password_2026", reader.read(file));
    }

    @Test
    void rejectsMultipleLinesAndOversizedFiles() throws Exception {
        Path multiple = secureFile("multiple.txt", "first\nsecond\n");
        Path oversized = secureFile("oversized.txt", "A".repeat(1025));

        assertThrows(IllegalArgumentException.class, () -> reader.read(multiple));
        assertThrows(IllegalArgumentException.class, () -> reader.read(oversized));
    }

    @Test
    void rejectsOwnerExecutablePosixFiles() throws Exception {
        assumeTrue(tempDir.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Path file = secureFile("executable.txt", "Stronger#Password_2026");
        Files.setPosixFilePermissions(file, Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE));

        assertThrows(IllegalArgumentException.class, () -> reader.read(file));
    }

    private Path secureFile(String name, String content) throws Exception {
        Path file = tempDir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } else {
            AclFileAttributeView view = Files.getFileAttributeView(file, AclFileAttributeView.class);
            var owner = Files.getOwner(file);
            AclEntry ownerOnly = AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(owner)
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .build();
            view.setAcl(List.of(ownerOnly));
        }
        return file;
    }
}
