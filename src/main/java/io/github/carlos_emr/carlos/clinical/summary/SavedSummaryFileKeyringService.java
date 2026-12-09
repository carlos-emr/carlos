/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads the saved-summary keyring from the file named by {@value #FILE_PROPERTY} (same format as the outbound email
 * archive keyring: {@code format=1}, {@code current=N}, {@code key.N=<Base64 of 32 bytes>}). The file must be a regular
 * file, not a link, readable by its owner only; it is re-read when its size or modification time changes, so a rotation
 * needs no restart.
 *
 * <p>Errors name the problem and the property, never the path's contents or a key. A missing or invalid keyring stops
 * saving and showing saved summaries; the on-demand summary does not need it.</p>
 *
 * @since 2026-12-03
 */
@org.springframework.stereotype.Component
public final class SavedSummaryFileKeyringService implements SavedSummaryKeyringService {
    public static final String FILE_PROPERTY = "clinical_summary.saved.keyring.file";
    private static final Set<PosixFilePermission> GROUP_OR_OTHER = EnumSet.of(
            PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE);

    private final Function<String, String> properties;
    private record Loaded(String path, long size, long modified, SavedSummaryKeyring keyring) { }
    private volatile Loaded loaded;

    public SavedSummaryFileKeyringService() {
        this(key -> CarlosProperties.getInstance().getProperty(key));
    }

    SavedSummaryFileKeyringService(Function<String, String> properties) {
        this.properties = properties;
    }

    /** @return {@code true} when a keyring file is configured (it may still be unusable) */
    public boolean configured() {
        String path = properties.apply(FILE_PROPERTY);
        return path != null && !path.isBlank();
    }

    @Override
    public SavedSummaryKeyring keyring() {
        String configured = properties.apply(FILE_PROPERTY);
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException("No saved-summary keyring is configured (" + FILE_PROPERTY + ")");
        }
        Path file;
        try {
            file = PathValidationUtils.resolveConfiguredFile(configured.strip(), "saved-summary keyring file").toPath();
        } catch (SecurityException unusable) {
            throw new IllegalStateException("The saved-summary keyring path is not usable (" + FILE_PROPERTY + ")");
        }
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The saved-summary keyring file cannot be read (" + FILE_PROPERTY + ")");
        }
        if (!attributes.isRegularFile()) {
            throw new IllegalStateException("The saved-summary keyring is not a regular file (" + FILE_PROPERTY + ")");
        }
        var cached = loaded;
        long modified = attributes.lastModifiedTime().toMillis();
        if (cached != null && cached.path().equals(file.toString()) && cached.size() == attributes.size()
                && cached.modified() == modified) {
            return cached.keyring();
        }
        requireOwnerOnly(file);
        byte[] content = null;
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            content = input.readNBytes(SavedSummaryKeyringParser.MAX_FILE_BYTES + 1);
            var keyring = SavedSummaryKeyringParser.parse(content);
            loaded = new Loaded(file.toString(), attributes.size(), modified, keyring);
            return keyring;
        } catch (IOException unreadable) {
            throw new IllegalStateException("The saved-summary keyring file cannot be read (" + FILE_PROPERTY + ")");
        } catch (IllegalArgumentException invalid) {
            // The parser names a line and a field, never a value.
            throw new IllegalStateException("The saved-summary keyring is not valid: " + invalid.getMessage());
        } finally {
            if (content != null) Arrays.fill(content, (byte) 0);
        }
    }

    private static void requireOwnerOnly(Path file) {
        try {
            var permissions = Files.readAttributes(file, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS).permissions();
            if (permissions.stream().anyMatch(GROUP_OR_OTHER::contains)) {
                throw new IllegalStateException("The saved-summary keyring file must be readable by its owner only (mode 0600)");
            }
        } catch (UnsupportedOperationException notPosix) {
            // A file system without POSIX permissions (not a supported production host) cannot be checked here.
        } catch (IOException unreadable) {
            throw new IllegalStateException("The saved-summary keyring file cannot be read (" + FILE_PROPERTY + ")");
        }
    }
}
