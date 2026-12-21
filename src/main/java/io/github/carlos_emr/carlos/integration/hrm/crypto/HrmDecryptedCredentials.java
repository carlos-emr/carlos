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
package io.github.carlos_emr.carlos.integration.hrm.crypto;

import java.util.Arrays;

/**
 * Short-lived, in-memory decrypted transport credential bundle intended solely for the
 * HRM SFTP transport and payload decryption pipeline.
 *
 * <p>Implements {@link AutoCloseable} to wipe in-memory key byte buffers upon completion.
 * {@link #toString()} never includes secret material.</p>
 *
 * @since 2026-12-20
 */
public final class HrmDecryptedCredentials implements AutoCloseable {

    private final String sftpHost;
    private final int sftpPort;
    private final String sftpUsername;
    private final String remoteDirectory;
    private final int maxFileSizeBytes;
    private final String knownHostsEntry;
    private final String hostKeyFingerprint;
    private final byte[] sshPrivateKeyBytes;
    private final byte[] sshPassphraseBytes;
    private final String aesDecryptionKeyHex;
    private final boolean deleteRemoteAfterCommit;
    private final String demoMatchingMode;

    /**
     * Constructs an in-memory credential bundle taking defensive copies of byte arrays.
     *
     * @param sftpHost                String SFTP hostname
     * @param sftpPort                int SFTP port
     * @param sftpUsername            String SFTP username
     * @param remoteDirectory         String remote inbox directory
     * @param maxFileSizeBytes        int maximum permitted file size in bytes
     * @param knownHostsEntry         String pinned OpenSSH {@code known_hosts} text (optional if fingerprint set)
     * @param hostKeyFingerprint      String pinned host-key fingerprint (optional if known_hosts set)
     * @param sshPrivateKeyBytes      byte[] decrypted SSH private key PEM bytes
     * @param sshPassphraseBytes      byte[] optional decrypted SSH passphrase bytes (may be {@code null})
     * @param aesDecryptionKeyHex     String decrypted 32-char hexadecimal AES-128 key
     * @param deleteRemoteAfterCommit boolean whether committed files are deleted on SFTP server
     * @param demoMatchingMode        String demographic matching mode ({@code FOUR_WAY} or {@code TWO_WAY})
     */
    public HrmDecryptedCredentials(
            String sftpHost,
            int sftpPort,
            String sftpUsername,
            String remoteDirectory,
            int maxFileSizeBytes,
            String knownHostsEntry,
            String hostKeyFingerprint,
            byte[] sshPrivateKeyBytes,
            byte[] sshPassphraseBytes,
            String aesDecryptionKeyHex,
            boolean deleteRemoteAfterCommit,
            String demoMatchingMode) {
        this.sftpHost = sftpHost;
        this.sftpPort = sftpPort;
        this.sftpUsername = sftpUsername;
        this.remoteDirectory = remoteDirectory;
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.knownHostsEntry = knownHostsEntry;
        this.hostKeyFingerprint = hostKeyFingerprint;
        this.sshPrivateKeyBytes = sshPrivateKeyBytes == null ? null : sshPrivateKeyBytes.clone();
        this.sshPassphraseBytes = sshPassphraseBytes == null ? null : sshPassphraseBytes.clone();
        this.aesDecryptionKeyHex = aesDecryptionKeyHex;
        this.deleteRemoteAfterCommit = deleteRemoteAfterCommit;
        this.demoMatchingMode = demoMatchingMode;
    }

    public String getSftpHost() {
        return sftpHost;
    }

    public int getSftpPort() {
        return sftpPort;
    }

    public String getSftpUsername() {
        return sftpUsername;
    }

    public String getRemoteDirectory() {
        return remoteDirectory;
    }

    public int getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public String getKnownHostsEntry() {
        return knownHostsEntry;
    }

    public String getHostKeyFingerprint() {
        return hostKeyFingerprint;
    }

    /**
     * Returns a defensive copy of the SSH private key bytes.
     *
     * @return byte[] private key copy or {@code null}
     */
    public byte[] copySshPrivateKeyBytes() {
        return sshPrivateKeyBytes == null ? null : sshPrivateKeyBytes.clone();
    }

    /**
     * Returns a defensive copy of the optional SSH passphrase bytes.
     *
     * @return byte[] passphrase copy or {@code null}
     */
    public byte[] copySshPassphraseBytes() {
        return sshPassphraseBytes == null ? null : sshPassphraseBytes.clone();
    }

    public String getAesDecryptionKeyHex() {
        return aesDecryptionKeyHex;
    }

    public boolean isDeleteRemoteAfterCommit() {
        return deleteRemoteAfterCommit;
    }

    public String getDemoMatchingMode() {
        return demoMatchingMode;
    }

    @Override
    public void close() {
        if (sshPrivateKeyBytes != null) {
            Arrays.fill(sshPrivateKeyBytes, (byte) 0);
        }
        if (sshPassphraseBytes != null) {
            Arrays.fill(sshPassphraseBytes, (byte) 0);
        }
    }

    @Override
    public String toString() {
        return "HrmDecryptedCredentials[REDACTED]";
    }
}
