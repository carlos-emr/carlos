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

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/**
 * Resolves and initializes the dedicated temporary directory used by Apache CXF for
 * {@code attachment-directory} spills on the CARLOS web-service bus (issues #6676 / #6854).
 *
 * <p>CXF's {@code FileUtils.createTempFile} requires the configured {@code attachment-directory}
 * to exist before any temporary spill file can be created. Creating an owner-only subdirectory
 * under {@code java.io.tmpdir} isolates any CXF spill artifacts from shared temporary files
 * while refusing symbolic links.</p>
 *
 * @since 2026-12-06
 */
public final class SoapAttachmentSpillDirectory {

    static final String SUBDIRECTORY_NAME = "carlos-cxf-attachments";
    private static final Set<PosixFilePermission> OWNER_ONLY_DIR_PERMS =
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
    // FindSecBugs PATH_TRAVERSAL_IN: path derived exclusively from JVM java.io.tmpdir and a constant directory name
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived exclusively from JVM java.io.tmpdir and a constant directory name")
    public static File resolveOrCreate() {
        String tmpDir = System.getProperty("java.io.tmpdir");
        if (tmpDir == null || tmpDir.isBlank()) {
            throw new IllegalStateException("System property java.io.tmpdir is not configured");
        }
        return resolveOrCreate(Path.of(tmpDir));
    }

    /**
     * Resolves or creates the dedicated CXF attachment spill subdirectory under the given base
     * directory.
     *
     * @param baseDir Path the parent temporary directory
     * @return File the verified spill directory
     * @throws UncheckedIOException if the directory cannot be created or resolves to a symlink
     */
    static File resolveOrCreate(Path baseDir) {
        Path normalizedBase = baseDir.toAbsolutePath().normalize();
        Path target = normalizedBase.resolve(SUBDIRECTORY_NAME).normalize();
        if (!target.startsWith(normalizedBase)) {
            throw new SecurityException("Resolved CXF attachment directory escaped base directory");
        }
        try {
            if (Files.isSymbolicLink(target)) {
                throw new IOException("Refusing to use symbolic link as CXF attachment directory");
            }
            if (!Files.exists(target)) {
                try {
                    Files.createDirectories(target, PosixFilePermissions.asFileAttribute(OWNER_ONLY_DIR_PERMS));
                } catch (UnsupportedOperationException nonPosix) {
                    Files.createDirectories(target);
                }
            }
            if (!Files.isDirectory(target) || Files.isSymbolicLink(target)) {
                throw new IOException("CXF attachment spill path is not a regular directory");
            }
            return target.toFile();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to initialize CXF attachment spill directory", e);
        }
    }
}
