/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import org.apache.commons.lang3.StringUtils;

/**
 * The settings of the HRM connection as the administrator sends them.
 *
 * @since 2026-12-29
 */
public record HrmConfigForm(
        boolean enabled,
        String sftpHost,
        Integer sftpPort,
        String sftpUsername,
        String remoteDirectory,
        Integer pollIntervalMinutes,
        Integer maxFileSizeBytes,
        String knownHostsEntry,
        boolean clearKnownHosts,
        String hostKeyFingerprint,
        boolean deleteRemoteAfterCommit,
        Integer outageAlertThreshold,
        String demoMatchingMode,
        String sshPrivateKeyPem,
        String sshPassphrase,
        boolean clearSshPassphrase,
        String aesDecryptionKeyHex) {

    /** An empty number stands for the usual value, and an empty secret keeps the stored one. */
    HrmConfigUpdateRequest toUpdateRequest() {
        HrmConfigUpdateRequest update = new HrmConfigUpdateRequest();
        update.setEnabled(enabled);
        update.setSftpHost(sftpHost);
        if (sftpPort != null) {
            update.setSftpPort(sftpPort);
        }
        update.setSftpUsername(sftpUsername);
        update.setRemoteDirectory(remoteDirectory);
        if (pollIntervalMinutes != null) {
            update.setPollIntervalMinutes(pollIntervalMinutes);
        }
        if (maxFileSizeBytes != null) {
            update.setMaxFileSizeBytes(maxFileSizeBytes);
        }
        update.setKnownHostsEntry(knownHostsEntry);
        update.setClearKnownHosts(clearKnownHosts);
        update.setHostKeyFingerprint(hostKeyFingerprint);
        update.setDeleteRemoteAfterCommit(deleteRemoteAfterCommit);
        if (outageAlertThreshold != null) {
            update.setOutageAlertThreshold(outageAlertThreshold);
        }
        update.setDemoMatchingMode(demoMatchingMode);
        update.setSshPrivateKeyPem(sshPrivateKeyPem);
        update.setSshPassphrase(StringUtils.trimToNull(sshPassphrase));
        update.setClearSshPassphrase(clearSshPassphrase);
        update.setAesDecryptionKeyHex(aesDecryptionKeyHex);
        return update;
    }

    /** Names no value: three of them are secrets. */
    @Override
    public String toString() {
        return "HrmConfigForm";
    }
}
