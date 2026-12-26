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
package io.github.carlos_emr.carlos.integration.hrm.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Singleton OntarioMD HRM SFTP transport configuration and encrypted credential vault row
 * mapped to {@code hrm_sftp_config} (primary key {@link #SINGLETON_ID}).
 *
 * <p>All cryptographic secrets ({@code encryptedSshPrivateKey}, {@code encryptedSshPassphrase},
 * {@code encryptedAesDecryptionKey}) are stored exclusively as authenticated
 * {@link io.github.carlos_emr.carlos.utility.EncryptionUtils} ciphertexts and are omitted from
 * {@link #toString()}.</p>
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "hrm_sftp_config")
public class HrmSftpConfig extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    /** Primary key of the singleton configuration row. */
    public static final Integer SINGLETON_ID = Integer.valueOf(1);

    /** Default SFTP port per OntarioMD HRM transport specification. */
    public static final int DEFAULT_SFTP_PORT = 22;

    /** Default remote inbox directory when none is specified. */
    public static final String DEFAULT_REMOTE_DIRECTORY = "Test";

    /** Shortest time between two automatic polls, from the OntarioMD HRM connectivity guide. */
    public static final int MIN_POLL_INTERVAL_MINUTES = 30;

    /** Default polling cadence in minutes. */
    public static final int DEFAULT_POLL_INTERVAL_MINUTES = 30;

    /** Default maximum single encrypted/decrypted HRM report payload size (25 MiB). */
    public static final int DEFAULT_MAX_FILE_SIZE_BYTES = 26214400;

    /** Default consecutive poll failures before raising an {@code SFTP_OUTAGE} alert. */
    public static final int DEFAULT_OUTAGE_ALERT_THRESHOLD = 3;

    /** Default strict 4-way demographic matching mode (HIN + gender + DOB + legal last name). */
    public static final String DEFAULT_DEMO_MATCHING_MODE = "FOUR_WAY";

    /** Relaxed 2-way demographic matching mode (HIN + DOB). */
    public static final String DEMO_MATCHING_MODE_TWO_WAY = "TWO_WAY";

    @Id
    private Integer id = SINGLETON_ID;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "sftp_host", length = 255)
    private String sftpHost;

    @Column(name = "sftp_port", nullable = false)
    private int sftpPort = DEFAULT_SFTP_PORT;

    @Column(name = "sftp_username", length = 128)
    private String sftpUsername;

    @Column(name = "remote_directory", nullable = false, length = 255)
    private String remoteDirectory = DEFAULT_REMOTE_DIRECTORY;

    @Column(name = "poll_interval_minutes", nullable = false)
    private int pollIntervalMinutes = DEFAULT_POLL_INTERVAL_MINUTES;

    @Column(name = "max_file_size_bytes", nullable = false)
    private int maxFileSizeBytes = DEFAULT_MAX_FILE_SIZE_BYTES;

    @Column(name = "known_hosts_entry", columnDefinition = "TEXT")
    private String knownHostsEntry;

    @Column(name = "host_key_fingerprint", length = 128)
    private String hostKeyFingerprint;

    @Column(name = "encrypted_ssh_private_key", columnDefinition = "MEDIUMTEXT")
    private String encryptedSshPrivateKey;

    @Column(name = "encrypted_ssh_passphrase", columnDefinition = "TEXT")
    private String encryptedSshPassphrase;

    @Column(name = "encrypted_aes_decryption_key", columnDefinition = "TEXT")
    private String encryptedAesDecryptionKey;

    @Column(name = "delete_remote_after_commit", nullable = false)
    private boolean deleteRemoteAfterCommit = true;

    @Column(name = "outage_alert_threshold", nullable = false)
    private int outageAlertThreshold = DEFAULT_OUTAGE_ALERT_THRESHOLD;

    @Column(name = "consecutive_failure_count", nullable = false)
    private int consecutiveFailureCount;

    @Column(name = "last_success_at")
    private Instant lastSuccessAt;

    @Column(name = "last_failure_at")
    private Instant lastFailureAt;

    @Column(name = "last_failure_category", length = 64)
    private String lastFailureCategory;

    @Column(name = "demo_matching_mode", nullable = false, length = 16)
    private String demoMatchingMode = DEFAULT_DEMO_MATCHING_MODE;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /**
     * Default JPA constructor initializing defaults matching the Flyway seed row.
     */
    public HrmSftpConfig() {
        // Required by JPA
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSftpHost() {
        return sftpHost;
    }

    public void setSftpHost(String sftpHost) {
        this.sftpHost = sftpHost;
    }

    public int getSftpPort() {
        return sftpPort;
    }

    public void setSftpPort(int sftpPort) {
        this.sftpPort = sftpPort;
    }

    public String getSftpUsername() {
        return sftpUsername;
    }

    public void setSftpUsername(String sftpUsername) {
        this.sftpUsername = sftpUsername;
    }

    public String getRemoteDirectory() {
        return remoteDirectory;
    }

    public void setRemoteDirectory(String remoteDirectory) {
        this.remoteDirectory = remoteDirectory;
    }

    /**
     * @return minutes between two automatic polls; a shorter stored value counts as
     *         {@value #MIN_POLL_INTERVAL_MINUTES}
     */
    public int getPollIntervalMinutes() {
        return Math.max(pollIntervalMinutes, MIN_POLL_INTERVAL_MINUTES);
    }

    public void setPollIntervalMinutes(int pollIntervalMinutes) {
        this.pollIntervalMinutes = pollIntervalMinutes;
    }

    public int getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public void setMaxFileSizeBytes(int maxFileSizeBytes) {
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public String getKnownHostsEntry() {
        return knownHostsEntry;
    }

    public void setKnownHostsEntry(String knownHostsEntry) {
        this.knownHostsEntry = knownHostsEntry;
    }

    public String getHostKeyFingerprint() {
        return hostKeyFingerprint;
    }

    public void setHostKeyFingerprint(String hostKeyFingerprint) {
        this.hostKeyFingerprint = hostKeyFingerprint;
    }

    public String getEncryptedSshPrivateKey() {
        return encryptedSshPrivateKey;
    }

    public void setEncryptedSshPrivateKey(String encryptedSshPrivateKey) {
        this.encryptedSshPrivateKey = encryptedSshPrivateKey;
    }

    public String getEncryptedSshPassphrase() {
        return encryptedSshPassphrase;
    }

    public void setEncryptedSshPassphrase(String encryptedSshPassphrase) {
        this.encryptedSshPassphrase = encryptedSshPassphrase;
    }

    public String getEncryptedAesDecryptionKey() {
        return encryptedAesDecryptionKey;
    }

    public void setEncryptedAesDecryptionKey(String encryptedAesDecryptionKey) {
        this.encryptedAesDecryptionKey = encryptedAesDecryptionKey;
    }

    public boolean isDeleteRemoteAfterCommit() {
        return deleteRemoteAfterCommit;
    }

    public void setDeleteRemoteAfterCommit(boolean deleteRemoteAfterCommit) {
        this.deleteRemoteAfterCommit = deleteRemoteAfterCommit;
    }

    public int getOutageAlertThreshold() {
        return outageAlertThreshold;
    }

    public void setOutageAlertThreshold(int outageAlertThreshold) {
        this.outageAlertThreshold = outageAlertThreshold;
    }

    public int getConsecutiveFailureCount() {
        return consecutiveFailureCount;
    }

    public void setConsecutiveFailureCount(int consecutiveFailureCount) {
        this.consecutiveFailureCount = consecutiveFailureCount;
    }

    public Instant getLastSuccessAt() {
        return lastSuccessAt;
    }

    public void setLastSuccessAt(Instant lastSuccessAt) {
        this.lastSuccessAt = lastSuccessAt;
    }

    public Instant getLastFailureAt() {
        return lastFailureAt;
    }

    public void setLastFailureAt(Instant lastFailureAt) {
        this.lastFailureAt = lastFailureAt;
    }

    public String getLastFailureCategory() {
        return lastFailureCategory;
    }

    public void setLastFailureCategory(String lastFailureCategory) {
        this.lastFailureCategory = lastFailureCategory;
    }

    public String getDemoMatchingMode() {
        return demoMatchingMode;
    }

    public void setDemoMatchingMode(String demoMatchingMode) {
        this.demoMatchingMode = demoMatchingMode;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public Instant getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Instant lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    @Override
    public String toString() {
        return "HrmSftpConfig{id=" + id
                + ", enabled=" + enabled
                + ", sftpHost='" + sftpHost + '\''
                + ", sftpPort=" + sftpPort
                + ", remoteDirectory='" + remoteDirectory + '\''
                + ", pollIntervalMinutes=" + pollIntervalMinutes
                + ", demoMatchingMode='" + demoMatchingMode + '\''
                + ", secrets=[REDACTED]}";
    }
}
