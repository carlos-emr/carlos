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

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.HostKey;
import com.jcraft.jsch.HostKeyRepository;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpATTRS;
import com.jcraft.jsch.SftpException;
import com.jcraft.jsch.UserInfo;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException.Category;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Vector;

/**
 * Production {@link HrmSftpClient} backed by {@code com.github.mwiede:jsch} enforcing:
 * <ul>
 *   <li>Mandatory strict host-key verification ({@code StrictHostKeyChecking=yes}) against
 *       operator-pinned {@code known_hosts} entries and/or SHA-256 host-key fingerprints.</li>
 *   <li>In-memory SSH public-key authentication (never writing private keys to disk).</li>
 *   <li>Bounded connect/socket timeouts, per-file byte limits, and per-poll file count caps.</li>
 *   <li>Path-traversal validation on every directory and remote filename.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class JschHrmSftpClient implements HrmSftpClient {

    /** Default maximum files listed in a single poll cycle. */
    public static final int DEFAULT_MAX_FILES_PER_POLL = 500;

    private static final int READ_BUFFER_BYTES = 8192;

    private Session session;
    private ChannelSftp channel;

    @Override
    public void connect(HrmSftpConnectionSpec spec) throws HrmSftpException {
        if (spec == null) {
            throw new HrmSftpException(Category.CONNECTION_FAILED, "SFTP connection spec must not be null");
        }
        if (spec.getHost() == null || spec.getHost().isBlank()) {
            throw new HrmSftpException(Category.CONNECTION_FAILED, "SFTP host must not be blank");
        }
        if (spec.getUsername() == null || spec.getUsername().isBlank()) {
            throw new HrmSftpException(Category.AUTH_FAILED, "SFTP username must not be blank");
        }

        boolean hasKnownHosts = spec.getKnownHostsEntry() != null && !spec.getKnownHostsEntry().isBlank();
        boolean hasFingerprint = spec.getHostKeyFingerprint() != null && !spec.getHostKeyFingerprint().isBlank();
        if (!hasKnownHosts && !hasFingerprint) {
            throw new HrmSftpException(
                    Category.HOST_KEY_MISMATCH,
                    "SSH host-key pinning is required; neither known_hosts nor host-key fingerprint is configured");
        }

        byte[] keyBytes = spec.copyPrivateKeyBytes();
        byte[] passBytes = spec.copyPassphraseBytes();
        if (keyBytes == null || keyBytes.length == 0) {
            throw new HrmSftpException(Category.AUTH_FAILED, "SSH private key material is missing");
        }

        close();

        try {
            JSch jsch = new JSch();
            jsch.addIdentity("hrm-vault", keyBytes, null, passBytes);

            HostKeyRepository baseRepo = null;
            if (hasKnownHosts) {
                try (ByteArrayInputStream khStream = new ByteArrayInputStream(
                        spec.getKnownHostsEntry().getBytes(StandardCharsets.UTF_8))) {
                    jsch.setKnownHosts(khStream);
                } catch (IOException ignored) {
                    // ByteArrayInputStream.close() never throws IOException.
                }
                baseRepo = jsch.getHostKeyRepository();
            }
            if (hasFingerprint) {
                jsch.setHostKeyRepository(new PinnedFingerprintHostKeyRepository(
                        baseRepo, spec.getHostKeyFingerprint().trim()));
            }

            Session newSession = jsch.getSession(spec.getUsername().trim(), spec.getHost().trim(), spec.getPort());
            Properties config = new Properties();
            config.put("StrictHostKeyChecking", "yes");
            config.put("PreferredAuthentications", "publickey");
            config.put("HashKnownHosts", "no");
            newSession.setConfig(config);
            newSession.setTimeout(spec.getSocketTimeoutMs());
            newSession.connect(spec.getConnectTimeoutMs());

            ChannelSftp sftpChannel = (ChannelSftp) newSession.openChannel("sftp");
            sftpChannel.connect(spec.getConnectTimeoutMs());

            this.session = newSession;
            this.channel = sftpChannel;
        } catch (JSchException e) {
            close();
            throw classifyJschFailure(e);
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
            if (passBytes != null) {
                Arrays.fill(passBytes, (byte) 0);
            }
        }
    }

    @Override
    public List<HrmRemoteFile> listFiles(String remoteDirectory, int maxFiles) throws HrmSftpException {
        return listFiles(remoteDirectory, maxFiles, java.util.Collections.emptySet());
    }

    @Override
    public List<HrmRemoteFile> listFiles(
            String remoteDirectory, int maxFiles, java.util.Set<String> skipFilenameSha256s) throws HrmSftpException {
        ChannelSftp activeChannel = requireConnectedChannel();
        String safeDir;
        try {
            safeDir = HrmRemoteFilenameValidator.normalizeRemoteDirectory(remoteDirectory);
        } catch (IllegalArgumentException e) {
            throw new HrmSftpException(Category.DIRECTORY_ERROR, "Invalid remote directory", e);
        }

        int cap = maxFiles > 0 ? maxFiles : DEFAULT_MAX_FILES_PER_POLL;
        try {
            Vector<ChannelSftp.LsEntry> entries = activeChannel.ls(escapeJschGlob(safeDir));
            return collectListedFiles(entries, cap, skipFilenameSha256s);
        } catch (SftpException e) {
            throw new HrmSftpException(Category.DIRECTORY_ERROR, "Failed to list remote HRM directory", e);
        }
    }

    /**
     * Collects regular file entries from a raw SFTP directory listing without aborting the whole
     * poll when an individual entry carries an invalid filename; invalid filenames are isolated
     * and recorded as per-file failures by {@code HrmIngestionPipelineService} before any download
     * or remote deletion is attempted.
     *
     * @param entries Iterable raw JSch directory entries
     * @param cap     int positive maximum entry count
     * @return List deterministically sorted {@link HrmRemoteFile} descriptors
     */
    static List<HrmRemoteFile> collectListedFiles(Iterable<ChannelSftp.LsEntry> entries, int cap) {
        return collectListedFiles(entries, cap, java.util.Collections.emptySet());
    }

    /**
     * Collects regular file entries, advancing past retained filenames whose UTF-8 SHA-256 hex
     * digest is present in {@code skipFilenameSha256s} before applying the {@code cap} limit so
     * directories with more than {@code cap} retained files never starve newer reports.
     *
     * @param entries             Iterable raw JSch directory entries
     * @param cap                 int positive maximum entry count
     * @param skipFilenameSha256s Set of SHA-256 filename hashes to skip
     * @return List deterministically sorted {@link HrmRemoteFile} descriptors
     */
    static List<HrmRemoteFile> collectListedFiles(
            Iterable<ChannelSftp.LsEntry> entries, int cap, java.util.Set<String> skipFilenameSha256s) {
        List<HrmRemoteFile> files = new ArrayList<>();
        if (entries != null) {
            for (ChannelSftp.LsEntry entry : entries) {
                if (entry == null) {
                    continue;
                }
                String name = entry.getFilename();
                if (name == null || ".".equals(name) || "..".equals(name)) {
                    continue;
                }
                SftpATTRS attrs = entry.getAttrs();
                if (attrs == null || attrs.isDir() || attrs.isLink()) {
                    continue;
                }
                if (skipFilenameSha256s != null
                        && !skipFilenameSha256s.isEmpty()
                        && skipFilenameSha256s.contains(sha256FilenameHex(name))) {
                    continue;
                }
                files.add(new HrmRemoteFile(name, attrs.getSize(), attrs.getMTime()));
            }
        }
        files.sort(Comparator.comparing(HrmRemoteFile::filename));
        if (files.size() > cap) {
            return List.copyOf(files.subList(0, cap));
        }
        return List.copyOf(files);
    }

    private static String sha256FilenameHex(String filename) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(md.digest(filename.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    /**
     * Escapes JSch {@link ChannelSftp} glob metacharacters ({@code \}, {@code *}, {@code ?}) so
     * {@code ls}, {@code lstat}, {@code get}, and {@code rm} operate strictly on literal paths.
     */
    static String escapeJschGlob(String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        StringBuilder escaped = new StringBuilder(path.length() + 4);
        for (int i = 0; i < path.length(); i++) {
            char ch = path.charAt(i);
            if (ch == '\\' || ch == '*' || ch == '?') {
                escaped.append('\\');
            }
            escaped.append(ch);
        }
        return escaped.toString();
    }

    @Override
    public byte[] downloadFile(String remoteDirectory, String filename, int maxFileSizeBytes) throws HrmSftpException {
        ChannelSftp activeChannel = requireConnectedChannel();
        String remotePath = escapeJschGlob(HrmRemoteFilenameValidator.buildRemoteFilePath(remoteDirectory, filename));
        int limit = maxFileSizeBytes > 0 ? maxFileSizeBytes : 25 * 1024 * 1024;

        try {
            SftpATTRS attrs = activeChannel.lstat(remotePath);
            if (attrs == null || attrs.isDir() || attrs.isLink()) {
                throw new HrmSftpException(Category.DOWNLOAD_FAILED, "Remote target is not a regular file");
            }
            if (attrs.getSize() > limit) {
                throw new HrmSftpException(
                        Category.FILE_TOO_LARGE,
                        "Remote HRM file exceeds configured maximum byte size");
            }
            try (InputStream in = activeChannel.get(remotePath);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[READ_BUFFER_BYTES];
                int total = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > limit) {
                        throw new HrmSftpException(
                                Category.FILE_TOO_LARGE,
                                "Remote HRM stream exceeded configured maximum byte size");
                    }
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        } catch (HrmSftpException e) {
            throw e;
        } catch (SftpException | IOException e) {
            throw new HrmSftpException(Category.DOWNLOAD_FAILED, "Failed to download remote HRM file", e);
        }
    }

    @Override
    public void deleteFile(String remoteDirectory, String filename) throws HrmSftpException {
        ChannelSftp activeChannel = requireConnectedChannel();
        String remotePath = escapeJschGlob(HrmRemoteFilenameValidator.buildRemoteFilePath(remoteDirectory, filename));
        try {
            activeChannel.rm(remotePath);
        } catch (SftpException e) {
            throw new HrmSftpException(Category.DELETE_FAILED, "Failed to delete committed remote HRM file", e);
        }
    }

    @Override
    public void close() {
        if (channel != null) {
            try {
                channel.disconnect();
            } catch (RuntimeException ignored) {
                // Ensure session disconnect still proceeds cleanly.
            } finally {
                channel = null;
            }
        }
        if (session != null) {
            try {
                session.disconnect();
            } catch (RuntimeException ignored) {
                // Best-effort disconnect on teardown.
            } finally {
                session = null;
            }
        }
    }

    private ChannelSftp requireConnectedChannel() throws HrmSftpException {
        if (channel == null || !channel.isConnected() || session == null || !session.isConnected()) {
            throw new HrmSftpException(Category.CONNECTION_FAILED, "SFTP channel is not connected");
        }
        return channel;
    }

    static HrmSftpException classifyJschFailure(JSchException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        if (msg.contains("hostkey")
                || msg.contains("host key")
                || msg.contains("unknownhostkey")
                || msg.contains("reject hostkey")) {
            return new HrmSftpException(
                    Category.HOST_KEY_MISMATCH,
                    "SSH server host key failed strict host-key pin verification",
                    e);
        }
        if (msg.contains("auth fail") || msg.contains("auth cancel") || msg.contains("userauth")) {
            return new HrmSftpException(
                    Category.AUTH_FAILED,
                    "SSH public-key authentication failed",
                    e);
        }
        return new HrmSftpException(Category.CONNECTION_FAILED, "Failed to establish HRM SFTP connection", e);
    }

    /**
     * Computes the canonical OpenSSH SHA-256 host-key fingerprint ({@code SHA256:<base64>})
     * for a raw SSH public key wire blob.
     *
     * @param hostKeyBlob byte[] raw SSH wire-format host public key
     * @return String OpenSSH SHA-256 fingerprint string
     */
    public static String computeSha256Fingerprint(byte[] hostKeyBlob) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(hostKeyBlob);
            return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    /**
     * Immutable, fail-closed {@link HostKeyRepository} verifying the server's raw SSH host key
     * against an operator-pinned SHA-256 fingerprint (and optional {@code known_hosts} repository).
     */
    static final class PinnedFingerprintHostKeyRepository implements HostKeyRepository {

        private final HostKeyRepository delegate;
        private final String expectedFingerprint;

        PinnedFingerprintHostKeyRepository(HostKeyRepository delegate, String expectedFingerprint) {
            this.delegate = delegate;
            this.expectedFingerprint = expectedFingerprint;
        }

        @Override
        public int check(String host, byte[] key) {
            if (key == null || key.length == 0) {
                return NOT_INCLUDED;
            }
            if (delegate != null && delegate.check(host, key) != OK) {
                return CHANGED;
            }
            if (matchesFingerprint(key, expectedFingerprint)) {
                return OK;
            }
            return CHANGED;
        }

        static boolean matchesFingerprint(byte[] key, String configuredFingerprint) {
            if (key == null || configuredFingerprint == null || configuredFingerprint.isBlank()) {
                return false;
            }
            String trimmed = configuredFingerprint.trim();
            String openSshSha256 = computeSha256Fingerprint(key);
            if (constantTimeEquals(openSshSha256, trimmed)) {
                return true;
            }
            // Also support lowercase/uppercase hex SHA-256 (with or without colons or SHA256: prefix).
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(key);
                String hex = HexFormat.of().formatHex(digest);
                String normalizedInput = trimmed;
                if (normalizedInput.regionMatches(true, 0, "SHA256:", 0, 7)) {
                    normalizedInput = normalizedInput.substring(7);
                }
                normalizedInput = normalizedInput.replace(":", "").toLowerCase(Locale.ROOT);
                return normalizedInput.length() == 64 && constantTimeEquals(hex, normalizedInput);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 algorithm unavailable", e);
            }
        }

        private static boolean constantTimeEquals(String a, String b) {
            return MessageDigest.isEqual(
                    a.getBytes(StandardCharsets.UTF_8),
                    b.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void add(HostKey hostkey, UserInfo ui) {
            // Intentionally immutable: pinned host keys cannot be added dynamically.
        }

        @Override
        public void remove(String host, String type) {
            // Intentionally immutable.
        }

        @Override
        public void remove(String host, String type, byte[] key) {
            // Intentionally immutable.
        }

        @Override
        public String getKnownHostsRepositoryID() {
            return "carlos-hrm-pinned-host-key";
        }

        @Override
        public HostKey[] getHostKey() {
            return delegate == null ? new HostKey[0] : delegate.getHostKey();
        }

        @Override
        public HostKey[] getHostKey(String host, String type) {
            return delegate == null ? new HostKey[0] : delegate.getHostKey(host, type);
        }
    }
}
