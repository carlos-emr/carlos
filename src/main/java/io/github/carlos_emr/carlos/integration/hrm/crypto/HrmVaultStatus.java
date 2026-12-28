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

import java.time.Instant;

/**
 * Strictly non-secret operational status view of the HRM SFTP credential vault and
 * transport configuration for display on administrative UIs and diagnostics.
 *
 * <p>Never carries plaintext or encrypted private keys, passphrases, or AES keys; exposes
 * only boolean configuration flags and non-reversible SHA-256 fingerprint prefixes.</p>
 *
 * @param enabled                   boolean whether automated polling is enabled
 * @param sftpHost                  String configured SFTP hostname (may be {@code null})
 * @param sftpPort                  int configured SFTP port
 * @param sftpUsername              String configured SFTP username (may be {@code null})
 * @param remoteDirectory           String configured remote inbox directory
 * @param pollIntervalMinutes       int configured poll interval in minutes
 * @param maxFileSizeBytes          int maximum single file size in bytes
 * @param deleteRemoteAfterCommit   boolean whether committed files are deleted remotely
 * @param outageAlertThreshold      int consecutive failures before raising an outage alert
 * @param consecutiveFailureCount   int current consecutive failure counter
 * @param lastSuccessAt             Instant timestamp of last successful poll (nullable)
 * @param lastFailureAt             Instant timestamp of last failed poll (nullable)
 * @param lastFailureCategory       String category of last failure (nullable)
 * @param demoMatchingMode          String demographic matching mode ({@code FOUR_WAY} or {@code TWO_WAY})
 * @param hostKeyFingerprint        String pinned SSH host-key fingerprint (nullable)
 * @param knownHostsConfigured      boolean whether a {@code known_hosts} entry is stored
 * @param sshPrivateKeyConfigured   boolean whether an encrypted SSH private key is stored
 * @param sshPrivateKeyFingerprint  String non-secret SHA-256 prefix of the stored SSH key (nullable)
 * @param sshPassphraseConfigured   boolean whether an encrypted SSH key passphrase is stored
 * @param aesDecryptionKeyConfigured boolean whether an encrypted AES-128 decryption key is stored
 * @param aesKeyChecksumPrefix      String non-secret SHA-256 prefix identifying the stored AES key (nullable)
 * @param skippedFileCount          int remote files later polls pass over because processing them failed
 * @param sshPrivateKeyUnreadable    boolean whether the stored SSH private key cannot be decrypted any more
 * @param sshPassphraseUnreadable    boolean whether the stored SSH passphrase cannot be decrypted any more
 * @param aesDecryptionKeyUnreadable boolean whether the stored AES key cannot be decrypted or is no AES-128 key
 *
 * @since 2026-12-20
 */
public record HrmVaultStatus(
        boolean enabled,
        String sftpHost,
        int sftpPort,
        String sftpUsername,
        String remoteDirectory,
        int pollIntervalMinutes,
        int maxFileSizeBytes,
        boolean deleteRemoteAfterCommit,
        int outageAlertThreshold,
        int consecutiveFailureCount,
        Instant lastSuccessAt,
        Instant lastFailureAt,
        String lastFailureCategory,
        String demoMatchingMode,
        String hostKeyFingerprint,
        boolean knownHostsConfigured,
        boolean sshPrivateKeyConfigured,
        String sshPrivateKeyFingerprint,
        boolean sshPassphraseConfigured,
        boolean aesDecryptionKeyConfigured,
        String aesKeyChecksumPrefix,
        int skippedFileCount,
        boolean sshPrivateKeyUnreadable,
        boolean sshPassphraseUnreadable,
        boolean aesDecryptionKeyUnreadable) {
}
