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

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.KeyPair;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollItemDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmHostKeyFingerprint;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFilenameValidator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

/**
 * Encrypted credential vault service for OntarioMD HRM SFTP transport configuration.
 *
 * <p>Validates operator-supplied SSH private keys (in-memory via JSch), optional SSH
 * passphrases, and OntarioMD 32-character hexadecimal AES-128 keys before encrypting them
 * with {@link EncryptionUtils#encrypt(String)} (AES-GCM) and storing them in
 * {@code hrm_sftp_config}. Plaintext secrets are never returned outside the transport
 * decryption boundary and never written to disk or logs.</p>
 *
 * @since 2026-12-20
 */
public class HrmCredentialVaultService {

    private static final String ENCRYPTED_PREFIX = "{ENC}";
    private static final int MIN_PORT = 1;
    private static final int MAX_PORT = 65535;
    private static final int MAX_POLL_INTERVAL_MINUTES = 1440;
    private static final int MIN_OUTAGE_THRESHOLD = 1;
    private static final int MAX_OUTAGE_THRESHOLD = 100;

    private final HrmSftpConfigDao configDao;
    private final HrmPollItemDao pollItemDao;
    private final SecurityInfoManager securityInfoManager;
    private final Clock clock;

    /**
     * Constructs the credential vault service with its persistence, authorization, and clock collaborators.
     *
     * @param configDao           HrmSftpConfigDao singleton config DAO
     * @param pollItemDao         HrmPollItemDao poll item audit DAO, which knows the skipped files
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param clock               Clock UTC clock
     */
    public HrmCredentialVaultService(
            HrmSftpConfigDao configDao,
            HrmPollItemDao pollItemDao,
            SecurityInfoManager securityInfoManager,
            Clock clock) {
        this.configDao = Objects.requireNonNull(configDao, "configDao must not be null");
        this.pollItemDao = Objects.requireNonNull(pollItemDao, "pollItemDao must not be null");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Returns a non-secret operational status snapshot of the HRM SFTP configuration.
     *
     * @return HrmVaultStatus status view containing zero plaintext or encrypted secrets
     */
    @Transactional(readOnly = true)
    public HrmVaultStatus getStatus() {
        return loadStatusInternal();
    }

    /**
     * Returns a non-secret operational status snapshot after enforcing HRM administrator read privilege.
     *
     * @param loggedInInfo LoggedInInfo authenticated caller context
     * @return HrmVaultStatus non-secret status view
     * @throws SecurityException if the caller lacks {@code _hrm.administrator} or {@code _admin.hrm} read privilege
     */
    @Transactional(readOnly = true)
    public HrmVaultStatus getStatus(LoggedInInfo loggedInInfo) {
        requireHrmAdminPrivilege(loggedInInfo, "r");
        return loadStatusInternal();
    }

    private HrmVaultStatus loadStatusInternal() {
        HrmSftpConfig config = configDao.findSingleton().orElseGet(HrmSftpConfig::new);
        return toVaultStatus(config);
    }

    /**
     * Validates, encrypts, and persists updated HRM SFTP configuration and vault secrets
     * after enforcing {@code _hrm.administrator} or {@code _admin.hrm} write privilege.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator context
     * @param request      HrmConfigUpdateRequest update payload
     * @return HrmVaultStatus updated non-secret status view
     * @throws SecurityException           if caller lacks required administrative privilege
     * @throws HrmCredentialVaultException if validation or authenticated encryption fails
     */
    @Transactional
    public HrmVaultStatus saveConfig(LoggedInInfo loggedInInfo, HrmConfigUpdateRequest request) {
        requireHrmAdminPrivilege(loggedInInfo, "w");
        String actor = loggedInInfo.getLoggedInProviderNo();
        HrmVaultStatus saved = persistConfigInternal(request, actor);
        LogAction.addLogSynchronous(
                loggedInInfo,
                "hrm.config.save",
                "enabled=" + saved.enabled()
                        + ",port=" + saved.sftpPort()
                        + ",demoMatchingMode=" + saved.demoMatchingMode());
        return saved;
    }

    /**
     * Persists validated, encrypted HRM SFTP configuration (for authorized internal services and tests).
     *
     * @param request HrmConfigUpdateRequest update payload
     * @param actor   String audit provider number or operator tag
     * @return HrmVaultStatus updated non-secret status view
     * @throws HrmCredentialVaultException if any validation or encryption requirement fails
     */
    @Transactional
    public HrmVaultStatus saveConfigInternal(HrmConfigUpdateRequest request, String actor) {
        return persistConfigInternal(request, actor);
    }

    private HrmVaultStatus persistConfigInternal(HrmConfigUpdateRequest request, String actor) {
        if (request == null) {
            throw new HrmCredentialVaultException("HRM configuration update request must not be null");
        }
        validateNumericAndTextSettings(request);

        Instant now = clock.instant();
        HrmSftpConfig config = configDao.findSingletonForUpdate().orElseGet(HrmSftpConfig::new);
        config.setId(HrmSftpConfig.SINGLETON_ID);

        config.setSftpHost(trimToNull(request.getSftpHost()));
        config.setSftpPort(request.getSftpPort());
        config.setSftpUsername(trimToNull(request.getSftpUsername()));
        config.setRemoteDirectory(HrmRemoteFilenameValidator.normalizeRemoteDirectory(request.getRemoteDirectory()));
        config.setPollIntervalMinutes(request.getPollIntervalMinutes());
        boolean largerFilesAllowed = request.getMaxFileSizeBytes() > config.getMaxFileSizeBytes();
        config.setMaxFileSizeBytes(request.getMaxFileSizeBytes());
        if (request.isClearKnownHosts()) {
            config.setKnownHostsEntry(null);
        } else if (hasText(request.getKnownHostsEntry())) {
            config.setKnownHostsEntry(request.getKnownHostsEntry().trim());
        }
        config.setHostKeyFingerprint(canonicalFingerprint(request.getHostKeyFingerprint()));
        config.setDeleteRemoteAfterCommit(request.isDeleteRemoteAfterCommit());
        config.setOutageAlertThreshold(request.getOutageAlertThreshold());
        config.setDemoMatchingMode(normalizeDemoMatchingMode(request.getDemoMatchingMode()));

        // Resolve passphrase update first so SSH private key decryption check can use the effective passphrase.
        boolean passphraseChangedOrCleared = request.isClearSshPassphrase() || hasText(request.getSshPassphrase());
        String effectivePlainPassphrase = null;
        if (request.isClearSshPassphrase()) {
            config.setEncryptedSshPassphrase(null);
        } else if (hasText(request.getSshPassphrase())) {
            effectivePlainPassphrase = request.getSshPassphrase();
            config.setEncryptedSshPassphrase(encryptSecret(effectivePlainPassphrase, "SSH passphrase"));
        } else if (hasText(config.getEncryptedSshPassphrase()) && hasText(request.getSshPrivateKeyPem())) {
            effectivePlainPassphrase = decryptRequiredEncryptedSecret(
                    config.getEncryptedSshPassphrase(), "SSH passphrase");
        }

        if (hasText(request.getSshPrivateKeyPem())) {
            String trimmedPem = request.getSshPrivateKeyPem().trim();
            validateSshPrivateKeyInMemory(trimmedPem, effectivePlainPassphrase);
            config.setEncryptedSshPrivateKey(encryptSecret(trimmedPem, "SSH private key"));
        } else if (passphraseChangedOrCleared && hasText(config.getEncryptedSshPrivateKey())) {
            // Re-validate the stored SSH private key against the updated/cleared passphrase so
            // mismatched passphrase updates fail closed before persisting.
            String storedPem = decryptRequiredEncryptedSecret(
                    config.getEncryptedSshPrivateKey(), "SSH private key");
            validateSshPrivateKeyInMemory(storedPem, effectivePlainPassphrase);
        }

        if (hasText(request.getAesDecryptionKeyHex())) {
            String trimmedHex = request.getAesDecryptionKeyHex().trim();
            if (!HrmPayloadDecryptor.isValidHexKey(trimmedHex)) {
                throw new HrmCredentialVaultException(
                        "HRM AES decryption key must be a 32-character hexadecimal string");
            }
            config.setEncryptedAesDecryptionKey(
                    encryptSecret(trimmedHex.toLowerCase(Locale.ROOT), "AES decryption key"));
        }

        if (request.isEnabled()) {
            validateReadyToEnable(config);
            validateStoredSecretsReadable(config);
        }
        config.setEnabled(request.isEnabled());
        config.setLastUpdateUser(trimToNull(actor));
        config.setLastUpdateDate(now);

        HrmSftpConfig persisted = configDao.saveOrUpdate(config);
        if (hasText(request.getAesDecryptionKeyHex())) {
            // The skipped files may have failed only because of the key. All are released, not just those that
            // failed to decrypt: a wrong key now and then yields garbage that fails validation instead.
            pollItemDao.releaseQuarantinedFiles(trimToNull(actor), now);
        } else if (largerFilesAllowed) {
            pollItemDao.releaseFilesRefusedForSize(trimToNull(actor), now);
        }
        return toVaultStatus(persisted);
    }

    /**
     * Loads and decrypts the active HRM SFTP credential bundle strictly for transport and
     * decryption execution. Fails closed if configuration is missing, disabled, incomplete,
     * or contains unencrypted secret columns.
     *
     * @return HrmDecryptedCredentials short-lived auto-closeable credential bundle
     * @throws HrmCredentialVaultException if credentials are absent, unencrypted at rest, or undecryptable
     */
    @Transactional(readOnly = true)
    public HrmDecryptedCredentials loadDecryptedCredentials() {
        HrmSftpConfig config = configDao.findSingleton()
                .orElseThrow(() -> new HrmCredentialVaultException("HRM SFTP configuration row is missing"));
        validateReadyToEnable(config);

        String plainPrivateKey = decryptRequiredEncryptedSecret(
                config.getEncryptedSshPrivateKey(), "SSH private key");
        String plainPassphrase = hasText(config.getEncryptedSshPassphrase())
                ? decryptRequiredEncryptedSecret(config.getEncryptedSshPassphrase(), "SSH passphrase")
                : null;
        String plainAesKey = decryptRequiredEncryptedSecret(
                config.getEncryptedAesDecryptionKey(), "AES decryption key");

        if (!HrmPayloadDecryptor.isValidHexKey(plainAesKey)) {
            throw new HrmCredentialVaultException("Stored HRM AES decryption key has invalid format");
        }

        byte[] keyBytes = plainPrivateKey.getBytes(StandardCharsets.UTF_8);
        byte[] passBytes = plainPassphrase == null ? null : plainPassphrase.getBytes(StandardCharsets.UTF_8);
        try {
            return new HrmDecryptedCredentials( // NOSONAR java:S2093 Caller owns returned AutoCloseable credentials
                    config.getSftpHost(),
                    config.getSftpPort(),
                    config.getSftpUsername(),
                    HrmRemoteFilenameValidator.normalizeRemoteDirectory(config.getRemoteDirectory()),
                    config.getMaxFileSizeBytes(),
                    config.getKnownHostsEntry(),
                    config.getHostKeyFingerprint(),
                    keyBytes,
                    passBytes,
                    plainAesKey.trim(),
                    config.isDeleteRemoteAfterCommit(),
                    config.getDemoMatchingMode());
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
            if (passBytes != null) {
                Arrays.fill(passBytes, (byte) 0);
            }
        }
    }

    private void requireHrmAdminPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_hrm.administrator)");
        }
        boolean allowed = securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", privilege, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", privilege, null);
        if (!allowed) {
            throw new SecurityException("missing required sec object (_hrm.administrator)");
        }
    }

    private static void validateNumericAndTextSettings(HrmConfigUpdateRequest request) {
        if (request.getSftpPort() < MIN_PORT || request.getSftpPort() > MAX_PORT) {
            throw new HrmCredentialVaultException("SFTP port must be between 1 and 65535");
        }
        if (request.getPollIntervalMinutes() < HrmSftpConfig.MIN_POLL_INTERVAL_MINUTES
                || request.getPollIntervalMinutes() > MAX_POLL_INTERVAL_MINUTES) {
            throw new HrmCredentialVaultException("Poll interval must be between 30 and 1440 minutes");
        }
        if (request.getMaxFileSizeBytes() < HrmPayloadDecryptor.MIN_MAX_PAYLOAD_BYTES
                || request.getMaxFileSizeBytes() > HrmPayloadDecryptor.MAX_MAX_PAYLOAD_BYTES) {
            throw new HrmCredentialVaultException("Max file size must be between 1 MiB and 25 MiB");
        }
        if (request.getOutageAlertThreshold() < MIN_OUTAGE_THRESHOLD
                || request.getOutageAlertThreshold() > MAX_OUTAGE_THRESHOLD) {
            throw new HrmCredentialVaultException("Outage alert threshold must be between 1 and 100");
        }
        String host = trimToNull(request.getSftpHost());
        if (host != null && (host.length() > 255 || containsControlOrWhitespace(host))) {
            throw new HrmCredentialVaultException("SFTP host contains invalid characters");
        }
        String user = trimToNull(request.getSftpUsername());
        if (user != null && (user.length() > 128 || containsControlOrWhitespace(user))) {
            throw new HrmCredentialVaultException("SFTP username contains invalid characters");
        }
        canonicalFingerprint(request.getHostKeyFingerprint());
        try {
            HrmRemoteFilenameValidator.normalizeRemoteDirectory(request.getRemoteDirectory());
        } catch (IllegalArgumentException e) {
            throw new HrmCredentialVaultException("Invalid SFTP remote directory", e);
        }
        normalizeDemoMatchingMode(request.getDemoMatchingMode());
    }

    private static String canonicalFingerprint(String entered) {
        if (!hasText(entered)) {
            return null;
        }
        return HrmHostKeyFingerprint.canonical(entered).orElseThrow(() -> new HrmCredentialVaultException(
                "The host key fingerprint must be a complete SHA-256 fingerprint: SHA256: followed by 43 characters, "
                        + "or 64 hexadecimal digits. MD5 fingerprints are not accepted"));
    }

    private static void validateReadyToEnable(HrmSftpConfig config) {
        if (!hasText(config.getSftpHost())) {
            throw new HrmCredentialVaultException("SFTP host is required before enabling HRM polling");
        }
        if (!hasText(config.getSftpUsername())) {
            throw new HrmCredentialVaultException("SFTP username is required before enabling HRM polling");
        }
        if (!hasText(config.getKnownHostsEntry()) && !hasText(config.getHostKeyFingerprint())) {
            throw new HrmCredentialVaultException(
                    "SSH host-key pin (known_hosts entry or fingerprint) is required before enabling HRM polling");
        }
        if (!hasText(config.getEncryptedSshPrivateKey())) {
            throw new HrmCredentialVaultException("SSH private key is required before enabling HRM polling");
        }
        if (!hasText(config.getEncryptedAesDecryptionKey())) {
            throw new HrmCredentialVaultException("AES-128 decryption key is required before enabling HRM polling");
        }
    }

    /** A secret sealed with an application key that has since been replaced is there, but opens no connection. */
    private static void validateStoredSecretsReadable(HrmSftpConfig config) {
        List<String> unreadable = new ArrayList<>();
        if (isUnreadable(config.getEncryptedSshPrivateKey(), "SSH private key")) {
            unreadable.add("SSH private key");
        }
        if (isUnreadable(config.getEncryptedSshPassphrase(), "SSH passphrase")) {
            unreadable.add("SSH passphrase");
        }
        if (isAesKeyUnreadable(config.getEncryptedAesDecryptionKey())) {
            unreadable.add("AES decryption key");
        }
        if (!unreadable.isEmpty()) {
            throw new HrmCredentialVaultException("CARLOS can no longer read these stored secrets: "
                    + String.join(", ", unreadable) + ". Enter them again before enabling HRM polling");
        }
    }

    private static boolean isUnreadable(String ciphertext, String label) {
        if (!hasText(ciphertext)) {
            return false;
        }
        try {
            decryptRequiredEncryptedSecret(ciphertext, label);
            return false;
        } catch (HrmCredentialVaultException e) {
            return true;
        }
    }

    private static boolean isAesKeyUnreadable(String ciphertext) {
        if (!hasText(ciphertext)) {
            return false;
        }
        try {
            return !HrmPayloadDecryptor.isValidHexKey(decryptRequiredEncryptedSecret(ciphertext, "AES decryption key"));
        } catch (HrmCredentialVaultException e) {
            return true;
        }
    }

    private static void validateSshPrivateKeyInMemory(String pem, String passphrase) {
        byte[] keyBytes = pem.getBytes(StandardCharsets.UTF_8);
        byte[] passBytes = passphrase == null ? null : passphrase.getBytes(StandardCharsets.UTF_8);
        KeyPair keyPair = null;
        try {
            keyPair = KeyPair.load(new JSch(), keyBytes, null);
            if (keyPair.isEncrypted()) {
                if (passBytes == null || passBytes.length == 0) {
                    throw new HrmCredentialVaultException(
                            "SSH private key is passphrase-protected; a matching passphrase is required");
                }
                if (!keyPair.decrypt(passBytes)) {
                    throw new HrmCredentialVaultException("SSH private key passphrase does not match");
                }
            }
        } catch (JSchException e) {
            throw new HrmCredentialVaultException("SSH private key could not be parsed by JSch", e);
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
            if (passBytes != null) {
                Arrays.fill(passBytes, (byte) 0);
            }
            if (keyPair != null) {
                keyPair.dispose();
            }
        }
    }

    private static String encryptSecret(String plaintext, String label) {
        try {
            String encrypted = EncryptionUtils.encrypt(plaintext);
            if (encrypted == null || !encrypted.startsWith(ENCRYPTED_PREFIX)) {
                throw new HrmCredentialVaultException("Failed to encrypt HRM " + label);
            }
            return encrypted;
        } catch (HrmCredentialVaultException e) {
            throw e;
        } catch (Exception e) {
            throw new HrmCredentialVaultException("Failed to encrypt HRM " + label + " at rest", e);
        }
    }

    private static String decryptRequiredEncryptedSecret(String ciphertext, String label) {
        if (!hasText(ciphertext)) {
            throw new HrmCredentialVaultException("HRM " + label + " is not configured");
        }
        if (!ciphertext.startsWith(ENCRYPTED_PREFIX)) {
            throw new HrmCredentialVaultException("HRM " + label + " is not stored in encrypted form");
        }
        try {
            String decrypted = EncryptionUtils.decrypt(ciphertext);
            if (!hasText(decrypted)) {
                throw new HrmCredentialVaultException("HRM " + label + " decrypted to empty value");
            }
            return decrypted;
        } catch (HrmCredentialVaultException e) {
            throw e;
        } catch (Exception e) {
            throw new HrmCredentialVaultException("Failed to decrypt HRM " + label + " from vault", e);
        }
    }

    private HrmVaultStatus toVaultStatus(HrmSftpConfig config) {
        boolean sshKeyConfigured = hasText(config.getEncryptedSshPrivateKey());
        boolean sshPassConfigured = hasText(config.getEncryptedSshPassphrase());
        boolean aesKeyConfigured = hasText(config.getEncryptedAesDecryptionKey());
        return new HrmVaultStatus(
                config.isEnabled(),
                config.getSftpHost(),
                config.getSftpPort(),
                config.getSftpUsername(),
                config.getRemoteDirectory(),
                config.getPollIntervalMinutes(),
                config.getMaxFileSizeBytes(),
                config.isDeleteRemoteAfterCommit(),
                config.getOutageAlertThreshold(),
                config.getConsecutiveFailureCount(),
                config.getLastSuccessAt(),
                config.getLastFailureAt(),
                config.getLastFailureCategory(),
                config.getDemoMatchingMode(),
                config.getHostKeyFingerprint(),
                hasText(config.getKnownHostsEntry()),
                sshKeyConfigured,
                sshKeyConfigured ? computeNonSecretSshKeyFingerprint(config) : null,
                sshPassConfigured,
                aesKeyConfigured,
                aesKeyConfigured ? computeNonSecretAesKeyPrefix(config.getEncryptedAesDecryptionKey()) : null,
                pollItemDao.findQuarantinedFiles().size(),
                isUnreadable(config.getEncryptedSshPrivateKey(), "SSH private key"),
                isUnreadable(config.getEncryptedSshPassphrase(), "SSH passphrase"),
                isAesKeyUnreadable(config.getEncryptedAesDecryptionKey()));
    }

    private static String computeNonSecretSshKeyFingerprint(HrmSftpConfig config) {
        try {
            String pem = decryptRequiredEncryptedSecret(config.getEncryptedSshPrivateKey(), "SSH private key");
            byte[] keyBytes = pem.getBytes(StandardCharsets.UTF_8);
            KeyPair keyPair = null;
            try {
                keyPair = KeyPair.load(new JSch(), keyBytes, null);
                String fp = keyPair.getFingerPrint();
                if (hasText(fp)) {
                    return fp;
                }
            } finally {
                Arrays.fill(keyBytes, (byte) 0);
                if (keyPair != null) {
                    keyPair.dispose();
                }
            }
            return "SHA256:" + sha256Hex("hrm-ssh-key-v1:" + pem).substring(0, 16);
        } catch (Exception ignored) {
            return "CONFIGURED";
        }
    }

    private static String computeNonSecretAesKeyPrefix(String encryptedAesKey) {
        try {
            String plainHex = decryptRequiredEncryptedSecret(encryptedAesKey, "AES decryption key");
            return "sha256:" + sha256Hex("hrm-aes-key-v1:" + plainHex.trim().toLowerCase(Locale.ROOT)).substring(0, 12);
        } catch (Exception ignored) {
            return "CONFIGURED";
        }
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private static String normalizeDemoMatchingMode(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return HrmSftpConfig.DEFAULT_DEMO_MATCHING_MODE;
        }
        String upper = rawMode.trim().toUpperCase(Locale.ROOT);
        if (HrmSftpConfig.DEFAULT_DEMO_MATCHING_MODE.equals(upper)
                || HrmSftpConfig.DEMO_MATCHING_MODE_TWO_WAY.equals(upper)) {
            return upper;
        }
        throw new HrmCredentialVaultException("Demographic matching mode must be FOUR_WAY or TWO_WAY");
    }

    private static boolean containsControlOrWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch <= 0x20 || ch == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
