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

/**
 * Operator configuration update command for {@link HrmCredentialVaultService}.
 *
 * <p>Secret fields ({@code sshPrivateKeyPem}, {@code sshPassphrase}, {@code aesDecryptionKeyHex})
 * are optional on update: when {@code null} or blank, existing encrypted secrets in
 * {@code hrm_sftp_config} are preserved unless explicitly cleared via {@code clearSshPassphrase}.
 * {@link #toString()} redacts all secret fields.</p>
 *
 * @since 2026-12-20
 */
public final class HrmConfigUpdateRequest {

    private boolean enabled;
    private String sftpHost;
    private int sftpPort = 22;
    private String sftpUsername;
    private String remoteDirectory = "Test";
    private int pollIntervalMinutes = 30;
    private int maxFileSizeBytes = HrmPayloadDecryptor.DEFAULT_MAX_PAYLOAD_BYTES;
    private String knownHostsEntry;
    private boolean clearKnownHosts;
    private String hostKeyFingerprint;
    private String sshPrivateKeyPem;
    private String sshPassphrase;
    private boolean clearSshPassphrase;
    private String aesDecryptionKeyHex;
    private boolean deleteRemoteAfterCommit = true;
    private int outageAlertThreshold = 3;
    private String demoMatchingMode = "FOUR_WAY";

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

    public int getPollIntervalMinutes() {
        return pollIntervalMinutes;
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

    public boolean isClearKnownHosts() {
        return clearKnownHosts;
    }

    public void setClearKnownHosts(boolean clearKnownHosts) {
        this.clearKnownHosts = clearKnownHosts;
    }

    public String getHostKeyFingerprint() {
        return hostKeyFingerprint;
    }

    public void setHostKeyFingerprint(String hostKeyFingerprint) {
        this.hostKeyFingerprint = hostKeyFingerprint;
    }

    public String getSshPrivateKeyPem() {
        return sshPrivateKeyPem;
    }

    public void setSshPrivateKeyPem(String sshPrivateKeyPem) {
        this.sshPrivateKeyPem = sshPrivateKeyPem;
    }

    public String getSshPassphrase() {
        return sshPassphrase;
    }

    public void setSshPassphrase(String sshPassphrase) {
        this.sshPassphrase = sshPassphrase;
    }

    public boolean isClearSshPassphrase() {
        return clearSshPassphrase;
    }

    public void setClearSshPassphrase(boolean clearSshPassphrase) {
        this.clearSshPassphrase = clearSshPassphrase;
    }

    public String getAesDecryptionKeyHex() {
        return aesDecryptionKeyHex;
    }

    public void setAesDecryptionKeyHex(String aesDecryptionKeyHex) {
        this.aesDecryptionKeyHex = aesDecryptionKeyHex;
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

    public String getDemoMatchingMode() {
        return demoMatchingMode;
    }

    public void setDemoMatchingMode(String demoMatchingMode) {
        this.demoMatchingMode = demoMatchingMode;
    }

    @Override
    public String toString() {
        return "HrmConfigUpdateRequest{enabled=" + enabled
                + ", sftpHost='" + sftpHost + '\''
                + ", sftpPort=" + sftpPort
                + ", remoteDirectory='" + remoteDirectory + '\''
                + ", pollIntervalMinutes=" + pollIntervalMinutes
                + ", maxFileSizeBytes=" + maxFileSizeBytes
                + ", deleteRemoteAfterCommit=" + deleteRemoteAfterCommit
                + ", outageAlertThreshold=" + outageAlertThreshold
                + ", demoMatchingMode='" + demoMatchingMode + '\''
                + ", secrets=[REDACTED]}";
    }
}
