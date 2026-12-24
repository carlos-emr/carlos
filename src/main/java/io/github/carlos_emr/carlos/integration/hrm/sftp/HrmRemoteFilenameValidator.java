/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.sftp;

import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Path-traversal-safe validation and PHI-free hashing helper for remote HRM SFTP
 * directories and filenames.
 *
 * @since 2026-12-20
 */
public final class HrmRemoteFilenameValidator {

    private static final int MAX_FILENAME_LENGTH = 255;
    private static final int MAX_DIRECTORY_LENGTH = 255;

    private HrmRemoteFilenameValidator() {
    }

    /**
     * Validates a single-segment remote filename from the HRM SFTP inbox, rejecting
     * blanks, directory traversal ({@code .}, {@code ..}), path separators ({@code /},
     * {@code \}), NUL/control characters, and excessive lengths.
     *
     * @param filename String candidate remote filename
     * @return String validated filename
     * @throws HrmSftpException with {@link HrmSftpException.Category#INVALID_FILENAME} if rejected
     */
    public static String validateRemoteFilename(String filename) throws HrmSftpException {
        if (filename == null || filename.isBlank()) {
            throw new HrmSftpException(HrmSftpException.Category.INVALID_FILENAME, "Remote filename must not be blank");
        }
        if (filename.length() > MAX_FILENAME_LENGTH) {
            throw new HrmSftpException(
                    HrmSftpException.Category.INVALID_FILENAME, "Remote filename exceeds maximum length");
        }
        if (".".equals(filename) || "..".equals(filename)) {
            throw new HrmSftpException(
                    HrmSftpException.Category.INVALID_FILENAME, "Remote filename must not be a dot directory");
        }
        for (int i = 0; i < filename.length(); i++) {
            char ch = filename.charAt(i);
            if (ch == '/' || ch == '\\' || ch == '*' || ch == '?' || ch < 0x20 || ch == 0x7F) {
                throw new HrmSftpException(
                        HrmSftpException.Category.INVALID_FILENAME,
                        "Remote filename contains forbidden path, glob, or control characters");
            }
        }
        if (filename.contains("..")) {
            throw new HrmSftpException(
                    HrmSftpException.Category.INVALID_FILENAME,
                    "Remote filename must not contain traversal sequence");
        }
        return filename;
    }

    /**
     * Normalizes and validates the operator-configured SFTP remote directory.
     *
     * <p>Defaults to {@value HrmSftpConfig#DEFAULT_REMOTE_DIRECTORY} when null or blank.
     * Supports relative entries (e.g. {@code Test}, {@code ./Test}, {@code inbox/out}) and
     * absolute paths (e.g. {@code /outbound/hrm}) while rejecting {@code ..} traversal
     * segments, backslashes, glob wildcards, and control characters.</p>
     *
     * @param rawDirectory String configured remote directory (may be null or blank)
     * @return String safely normalized directory path
     * @throws IllegalArgumentException if the directory contains traversal, glob, or control characters
     */
    public static String normalizeRemoteDirectory(String rawDirectory) {
        if (rawDirectory == null || rawDirectory.isBlank()) {
            return HrmSftpConfig.DEFAULT_REMOTE_DIRECTORY;
        }
        String trimmed = rawDirectory.trim();
        if (trimmed.length() > MAX_DIRECTORY_LENGTH) {
            throw new IllegalArgumentException("Remote directory exceeds maximum length");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '\\' || ch == '*' || ch == '?' || ch < 0x20 || ch == 0x7F) {
                throw new IllegalArgumentException("Remote directory contains forbidden characters");
            }
        }
        boolean absolute = trimmed.startsWith("/");
        StringBuilder normalized = new StringBuilder();
        if (absolute) {
            normalized.append('/');
        }
        String[] segments = trimmed.split("/");
        boolean first = true;
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                throw new IllegalArgumentException("Remote directory must not contain '..' traversal segments");
            }
            if (!first) {
                normalized.append('/');
            }
            normalized.append(segment);
            first = false;
        }
        if (normalized.isEmpty()) {
            return HrmSftpConfig.DEFAULT_REMOTE_DIRECTORY;
        }
        return normalized.toString();
    }

    /**
     * Joins a validated remote directory and validated remote filename into a safe POSIX path.
     *
     * @param remoteDirectory String remote directory
     * @param filename        String single-segment remote filename
     * @return String joined remote path
     * @throws HrmSftpException if directory or filename is invalid
     */
    public static String buildRemoteFilePath(String remoteDirectory, String filename) throws HrmSftpException {
        String safeFile = validateRemoteFilename(filename);
        String safeDir;
        try {
            safeDir = normalizeRemoteDirectory(remoteDirectory);
        } catch (IllegalArgumentException e) {
            throw new HrmSftpException(HrmSftpException.Category.DIRECTORY_ERROR, "Invalid remote directory", e);
        }
        if ("/".equals(safeDir)) {
            return "/" + safeFile;
        }
        return safeDir + "/" + safeFile;
    }

    /**
     * Computes a 64-character lowercase SHA-256 hex digest of a remote filename for
     * PHI-free logging and {@code hrm_poll_item.remote_filename_sha256} auditing.
     *
     * @param filename String remote filename
     * @return String 64-char lowercase hexadecimal SHA-256 digest
     */
    public static String sha256Hex(String filename) {
        String safe = filename == null ? "" : filename;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(safe.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
