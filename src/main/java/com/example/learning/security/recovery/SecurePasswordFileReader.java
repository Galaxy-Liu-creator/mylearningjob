package com.example.learning.security.recovery;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

@Component
public class SecurePasswordFileReader {
    private static final long MAX_BYTES = 1024;
    private static final Set<PosixFilePermission> DISALLOWED_POSIX = EnumSet.of(
            PosixFilePermission.OWNER_EXECUTE,
            PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE);
    private static final Set<AclEntryPermission> SENSITIVE_ACL = EnumSet.of(
            AclEntryPermission.READ_DATA, AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA,
            AclEntryPermission.DELETE, AclEntryPermission.WRITE_ACL, AclEntryPermission.WRITE_OWNER);

    public String read(Path input) {
        if (input == null) throw new IllegalArgumentException("密码文件路径不能为空");
        Path path = input.toAbsolutePath().normalize();
        try {
            if (Files.isSymbolicLink(path)
                    || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(path) <= 0
                    || Files.size(path) > MAX_BYTES) {
                throw new IllegalArgumentException("密码文件必须是大小不超过 1KB 的非空普通文件");
            }
            validatePermissions(path);
            String content = Files.readString(path, StandardCharsets.UTF_8);
            if (content.endsWith("\r\n")) content = content.substring(0, content.length() - 2);
            else if (content.endsWith("\n")) content = content.substring(0, content.length() - 1);
            if (content.isBlank() || content.indexOf('\r') >= 0 || content.indexOf('\n') >= 0
                    || content.indexOf('\0') >= 0) {
                throw new IllegalArgumentException("密码文件必须只包含一行非空密码");
            }
            return content;
        } catch (IOException exception) {
            throw new IllegalStateException("无法安全读取密码文件", exception);
        }
    }

    private void validatePermissions(Path path) throws IOException {
        if (path.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS);
            if (!permissions.contains(PosixFilePermission.OWNER_READ)
                    || permissions.stream().anyMatch(DISALLOWED_POSIX::contains)) {
                throw new IllegalArgumentException("密码文件权限必须限制为文件所有者可读（建议 0400 或 0600），当前为 "
                        + PosixFilePermissions.toString(permissions));
            }
            return;
        }

        AclFileAttributeView view = Files.getFileAttributeView(
                path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) throw new IllegalArgumentException("当前文件系统无法证明密码文件权限受控");
        UserPrincipal owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS);
        for (AclEntry entry : view.getAcl()) {
            if (entry.type() == AclEntryType.ALLOW
                    && entry.permissions().stream().anyMatch(SENSITIVE_ACL::contains)
                    && !trustedPrincipal(entry.principal(), owner)) {
                throw new IllegalArgumentException("密码文件 ACL 向非受控主体授予了访问权限");
            }
        }
    }

    private boolean trustedPrincipal(UserPrincipal principal, UserPrincipal owner) {
        String name = principal.getName().toLowerCase(Locale.ROOT);
        String ownerName = owner.getName().toLowerCase(Locale.ROOT);
        return name.equals(ownerName)
                || name.endsWith("\\system")
                || name.endsWith("\\administrators")
                || name.equals("system")
                || name.equals("administrators");
    }
}
