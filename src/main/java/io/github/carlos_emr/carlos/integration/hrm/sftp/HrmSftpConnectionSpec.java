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

import java.util.Arrays;

/**
 * Connection parameters passed to {@link HrmSftpClient#connect(HrmSftpConnectionSpec)}.
 *
 * <p>Takes defensive copies of key material arrays, supports explicit clearing via
 * {@link #clearSecrets()}, and redacts all sensitive material from {@link #toString()}.</p>
 *
 * @since 2026-12-20
 */
public final class HrmSftpConnectionSpec {

    /** Default TCP connect timeout (15 seconds). */
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = 15_000;

    /** Default socket read/channel timeout (30 seconds). */
    public static final int DEFAULT_SOCKET_TIMEOUT_MS = 30_000;

    private final String host;
    private final int port;
    private final String username;
    private final String knownHostsEntry;
    private final String hostKeyFingerprint;
    private final byte[] privateKeyBytes;
    private final byte[] passphraseBytes;
    private final int connectTimeoutMs;
    private final int socketTimeoutMs;

    /**
     * Constructs an SFTP connection specification.
     *
     * @param host               String remote SFTP hostname
     * @param port               int remote SFTP port (1..65535)
     * @param username           String SSH username
     * @param knownHostsEntry    String OpenSSH {@code known_hosts} pin (optional if fingerprint set)
     * @param hostKeyFingerprint String pinned host-key fingerprint (optional if known_hosts set)
     * @param privateKeyBytes    byte[] decrypted SSH private key PEM bytes
     * @param passphraseBytes    byte[] optional decrypted SSH passphrase bytes
     * @param connectTimeoutMs   int bounded connect timeout in milliseconds
     * @param socketTimeoutMs    int bounded socket/channel timeout in milliseconds
     */
    public HrmSftpConnectionSpec(
            String host,
            int port,
            String username,
            String knownHostsEntry,
            String hostKeyFingerprint,
            byte[] privateKeyBytes,
            byte[] passphraseBytes,
            int connectTimeoutMs,
            int socketTimeoutMs) {
        this.host = host;
        this.port = port;
        this.username = username;
        this.knownHostsEntry = knownHostsEntry;
        this.hostKeyFingerprint = hostKeyFingerprint;
        this.privateKeyBytes = privateKeyBytes == null ? null : privateKeyBytes.clone();
        this.passphraseBytes = passphraseBytes == null ? null : passphraseBytes.clone();
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
        this.socketTimeoutMs = socketTimeoutMs > 0 ? socketTimeoutMs : DEFAULT_SOCKET_TIMEOUT_MS;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getUsername() {
        return username;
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
     * @return byte[] key copy or {@code null}
     */
    public byte[] copyPrivateKeyBytes() {
        return privateKeyBytes == null ? null : privateKeyBytes.clone();
    }

    /**
     * Returns a defensive copy of the optional SSH passphrase bytes.
     *
     * @return byte[] passphrase copy or {@code null}
     */
    public byte[] copyPassphraseBytes() {
        return passphraseBytes == null ? null : passphraseBytes.clone();
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public int getSocketTimeoutMs() {
        return socketTimeoutMs;
    }

    /**
     * Wipes in-memory private key and passphrase byte arrays.
     */
    public void clearSecrets() {
        if (privateKeyBytes != null) {
            Arrays.fill(privateKeyBytes, (byte) 0);
        }
        if (passphraseBytes != null) {
            Arrays.fill(passphraseBytes, (byte) 0);
        }
    }

    @Override
    public String toString() {
        return "HrmSftpConnectionSpec{host='" + host + "', port=" + port + ", secrets=[REDACTED]}";
    }
}
