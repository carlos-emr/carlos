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
package io.github.carlos_emr.carlos.webserv;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.Set;

/**
 * Resolves and initializes the dedicated temporary directory used by Apache CXF for
 * {@code attachment-directory} spills on the CARLOS web-service bus (issues #6676 / #6854).
 *
 * <p>CXF's {@code FileUtils.createTempFile} requires the configured {@code attachment-directory}
 * to exist before any temporary spill file can be created. Creating an owner-only subdirectory
 * under {@code java.io.tmpdir} isolates any CXF spill artifacts from shared temporary files,
 * refuses symbolic links or non-directory targets without following symlinks, verifies ownership
 * against the running service account on POSIX filesystems, and enforces {@code 0700} permissions
 * even when the directory already exists. If the fixed name is held by something unusable (another
 * account's directory, a file or a link), that entry is left untouched and a fresh, owner-only
 * directory with an unpredictable name is used instead, so a squatted name cannot stop startup.</p>
 *
 * @since 2026-12-06
 */
public final class SoapAttachmentSpillDirectory {

    private static final Logger LOGGER = MiscUtils.getLogger();

    static final String SUBDIRECTORY_NAME = "carlos-cxf-attachments";
    static final Set<PosixFilePermission> OWNER_ONLY_DIR_PERMS =
            PosixFilePermissions.fromString("rwx------");

    private SoapAttachmentSpillDirectory() {
        // Static utility class
    }

    /**
     * Resolves or creates the dedicated CXF attachment spill directory inside
     * {@code java.io.tmpdir}.
     *
     * @return File the verified, owner-restricted spill directory
     * @throws UncheckedIOException if the directory cannot be created or is unsafe
     */
    public static File resolveOrCreate() {
        return resolveOrCreateIn(System.getProperty("java.io.tmpdir"));
    }

    /**
     * Resolves the spill directory under the given {@code java.io.tmpdir} value, refusing a
     * missing or blank one rather than falling back to the working directory.
     *
     * @param tmpDir String the {@code java.io.tmpdir} value
     * @return File the verified, owner-restricted spill directory
     * @throws IllegalStateException if {@code tmpDir} is null or blank
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived exclusively from JVM java.io.tmpdir and a constant directory name
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived exclusively from JVM java.io.tmpdir and a constant directory name")
    static File resolveOrCreateIn(String tmpDir) {
        if (tmpDir == null || tmpDir.isBlank()) {
            throw new IllegalStateException("System property java.io.tmpdir is not configured");
        }
        return resolveOrCreate(Path.of(tmpDir));
    }

    /**
     * Resolves or creates the dedicated CXF attachment spill subdirectory under the given base
     * directory, verifying ownership against the current JVM user on POSIX filesystems.
     *
     * @param baseDir Path the parent temporary directory
     * @return File the verified spill directory
     @throws UncheckedIOException if no directory owned by the current account can be created
     *                              and verified (the fixed name, or a private fallback beside it)
     */
    static File resolveOrCreate(Path baseDir) {
        return resolveOrCreate(baseDir, System.getProperty("user.name"));
    }

    /**
     * Package-private overload allowing unit tests to verify ownership checks deterministically.
     *
     * @param baseDir Path the parent temporary directory
     * @param expectedOwnerName String the expected POSIX owner username
     * @return File the verified, owner-restricted spill directory
     * @throws UncheckedIOException if the directory is unsafe or cannot be secured
     */
    static File resolveOrCreate(Path baseDir, String expectedOwnerName) {
        Path normalizedBase = baseDir.toAbsolutePath().normalize();
        Path target = normalizedBase.resolve(SUBDIRECTORY_NAME).normalize();
        if (!target.startsWith(normalizedBase)) {
            throw new SecurityException("Resolved CXF attachment directory escaped base directory");
        }
        try {
            Files.createDirectories(normalizedBase);
            try {
                Files.createDirectory(target, PosixFilePermissions.asFileAttribute(OWNER_ONLY_DIR_PERMS));
            } catch (FileAlreadyExistsException alreadyExists) {
                // Existing entry will be validated atomically without following symlinks below.
            } catch (UnsupportedOperationException nonPosix) {
                try {
                    Files.createDirectory(target);
                } catch (FileAlreadyExistsException alreadyExists) {
                    // Existing entry will be validated below.
                }
            }
            try {
                verifyAndSecureDirectory(target, expectedOwnerName);
                return target.toFile();
            } catch (IOException unusable) {
                return privateFallback(normalizedBase, expectedOwnerName, unusable);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to initialize CXF attachment spill directory", e);
        }
    }

    /**
     * Another account, or a stale entry of the wrong type, holds the fixed name (possible only
     * where {@code java.io.tmpdir} is shared and writable by others; Tomcat's own {@code temp}
     * directory and the packaged service's PrivateTmp are not). The entry is neither used nor
     * changed. Startup continues with a fresh owner-only directory that the JVM creates atomically
     * under an unpredictable name, so a squatter can neither pre-create nor redirect it. If even
     * that directory cannot be confirmed as this account's, startup still fails closed.
     */
    private static File privateFallback(Path base, String expectedOwnerName, IOException unusable)
            throws IOException {
        Path fresh;
        try {
            fresh = Files.createTempDirectory(base, SUBDIRECTORY_NAME + "-",
                    PosixFilePermissions.asFileAttribute(OWNER_ONLY_DIR_PERMS));
        } catch (UnsupportedOperationException nonPosix) {
            fresh = Files.createTempDirectory(base, SUBDIRECTORY_NAME + "-");
        }
        try {
            verifyAndSecureDirectory(fresh, expectedOwnerName);
        } catch (IOException freshUnusable) {
            freshUnusable.addSuppressed(unusable);
            throw freshUnusable;
        }
        // Spill files inside are deleted by CXF; only the empty directory would otherwise remain.
        fresh.toFile().deleteOnExit();
        LOGGER.warn("CXF attachment spill path {} is unusable ({}); using private directory {}",
                base.resolve(SUBDIRECTORY_NAME), unusable.getMessage(), fresh);
        return fresh.toFile();
    }

    private static void verifyAndSecureDirectory(Path target, String expectedOwnerName) throws IOException {
        try {
            PosixFileAttributes attrs =
                    Files.readAttributes(target, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attrs.isSymbolicLink() || !attrs.isDirectory()) {
                throw new IOException("CXF attachment spill path is not a regular directory");
            }
            verifyOwner(target, attrs.owner(), expectedOwnerName);
            if (!OWNER_ONLY_DIR_PERMS.equals(attrs.permissions())) {
                Files.setPosixFilePermissions(target, OWNER_ONLY_DIR_PERMS);
                PosixFileAttributes rechecked =
                        Files.readAttributes(target, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (rechecked.isSymbolicLink() || !rechecked.isDirectory()
                        || !OWNER_ONLY_DIR_PERMS.equals(rechecked.permissions())) {
                    throw new IOException("CXF attachment spill directory failed 0700 permission verification");
                }
            }
        } catch (UnsupportedOperationException nonPosix) {
            BasicFileAttributes basic =
                    Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (basic.isSymbolicLink() || !basic.isDirectory()) {
                throw new IOException("CXF attachment spill path is not a regular directory");
            }
        }
    }

    private static void verifyOwner(Path target, UserPrincipal actualOwner, String expectedOwnerName)
            throws IOException {
        if (actualOwner == null || expectedOwnerName == null || expectedOwnerName.isBlank()) {
            throw new IOException("Cannot verify owner of CXF attachment spill directory");
        }
        try {
            UserPrincipal expected = target.getFileSystem()
                    .getUserPrincipalLookupService()
                    .lookupPrincipalByName(expectedOwnerName);
            if (!expected.equals(actualOwner)) {
                throw new IOException("CXF attachment spill directory is not owned by the current service account");
            }
        } catch (UserPrincipalNotFoundException e) {
            throw new IOException("CXF attachment spill directory owner does not match expected service account", e);
        }
    }
}
