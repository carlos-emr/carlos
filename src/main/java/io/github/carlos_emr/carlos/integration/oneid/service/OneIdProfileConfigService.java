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
package io.github.carlos_emr.carlos.integration.oneid.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeException;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdDiscoveryClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdStrictJsonReader;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.KeyStore;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Versioned Draft -> Validate -> Activate administration service for Ontario ONE ID and ONE Access
 * Provider Gateway configuration (§8.1).
 *
 * <p>Enforces:</p>
 * <ul>
 *   <li>Optimistic {@code configVersion} locking on every draft mutation.</li>
 *   <li>Masked secret preservation on unrelated edits (never echoing secrets back to views/errors).</li>
 *   <li>{@link PathValidationUtils}-validated {@code 0600} keystore storage outside the web root
 *       with RSA {@code >= 2048}-bit and X.509 expiry validation.</li>
 *   <li>{@link OneIdSchemaReadinessVerifier} + {@link OneIdRegistrationProfileValidator} gating
 *       (refusing {@code VALIDATED} while any required field remains in {@code provisionalFields}).</li>
 *   <li>Single-transaction activation advancing {@code profile_generation}, invalidating grants
 *       if {@code issuer} or {@code clientId} changes, and writing {@link LogAction#addLogStrict}.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdProfileConfigService {

    /** Sentinel displayed in masked secret form inputs; submitting it preserves the existing secret. */
    public static final String MASKED_SECRET_SENTINEL = "********";

    /** Submitted in place of a secret, deletes the stored one. No one can type it into a field. */
    public static final String REMOVE_SECRET = "\u0000";

    /**
     * Result of a configuration save, validation, activation, or mode-switch update. After a
     * successful save, {@code errors} holds what the administrator still has to do, if anything.
     */
    public record ConfigActionOutcome(boolean success, List<String> errors, OneIdProfileConfig config, String supportRef) {
    }

    /**
     * One key of the profile, as the settings page lists it.
     *
     * @param useLabel String message key of what the key is used for
     * @param earlier  boolean {@code true} for a key kept from before a key change
     * @param alias    String key alias
     * @param daysLeft Long full days until its certificate expires, negative once expired; {@code null} when the
     *                 key cannot be read
     */
    public record KeyStatus(String useLabel, boolean earlier, String alias, Long daysLeft) {
    }

    /** Injectable strict audit writer defaulting to {@link LogAction#addLogStrict}. */
    @FunctionalInterface
    public interface StrictAuditWriter {
        void writeStrict(String providerNo, String action, String content, String contentId, String ip, String data);
    }

    /** Message key: the broker publishes another issuer than the draft holds. */
    static final String ERROR_ISSUER_MISMATCH = "oneid.admin.settings.error.issuerMismatch";

    /** Message key: the broker's published metadata could not be read, so nothing was compared. */
    static final String ERROR_ISSUER_UNCHECKED = "oneid.admin.settings.error.issuerUnchecked";

    /** Message key: the key file that signs CARLOS's requests to ONE ID cannot be used. */
    static final String ERROR_SIGNING_KEY_FILE = "oneid.admin.settings.error.signingKeyFile";

    /** Message key: the key file that decrypts ONE ID's answers cannot be used. */
    static final String ERROR_DECRYPTION_KEY_FILE = "oneid.admin.settings.error.decryptionKeyFile";

    /** Message key: the client certificate file for connections to ONE ID cannot be used. */
    static final String ERROR_OIDC_MTLS_KEY_FILE = "oneid.admin.settings.error.oidcMtlsKeyFile";

    /** Message key: the client certificate file for connections to the gateway cannot be used. */
    static final String ERROR_GATEWAY_MTLS_KEY_FILE = "oneid.admin.settings.error.gatewayMtlsKeyFile";

    /** Message key: the saved passphrases and gateway credential cannot be decrypted. */
    static final String ERROR_SAVED_SECRETS = "oneid.admin.settings.error.savedSecrets";

    /** Message key: the secrets entered now replaced those that could not be read. */
    static final String NOTICE_SAVED_SECRETS_REPLACED = "oneid.admin.settings.error.savedSecretsReplaced";

    /** Message key: some of the unreadable secrets were not entered again; their labels follow it. */
    static final String NOTICE_SAVED_SECRETS_MISSING = "oneid.admin.settings.error.savedSecretsMissing";

    /** Message key: the key to withdraw was not confirmed. */
    static final String ERROR_WITHDRAW_UNCONFIRMED = "oneid.admin.settings.error.withdrawUnconfirmed";

    /** Message key: neither profile holds the key to withdraw. */
    static final String ERROR_WITHDRAW_UNKNOWN_KEY = "oneid.admin.settings.error.withdrawUnknownKey";

    /** Message key: the withdrawn key was in use, so another has to take its place. */
    static final String NOTICE_ACTIVE_KEY_WITHDRAWN = "oneid.admin.settings.error.activeKeyWithdrawn";

    /** The secrets of a profile, by the name of their field on the settings page. */
    private static final Map<String, Function<OneIdProfileRuntimeLoader.ProfileSecrets, String>> SECRET_FIELDS = Map.of(
            "signingKeystorePassword", OneIdProfileRuntimeLoader.ProfileSecrets::signingKeystorePassword,
            "signingKeyPassword", OneIdProfileRuntimeLoader.ProfileSecrets::signingKeyPassword,
            "decryptionKeystorePassword", OneIdProfileRuntimeLoader.ProfileSecrets::decryptionKeystorePassword,
            "decryptionKeyPassword", OneIdProfileRuntimeLoader.ProfileSecrets::decryptionKeyPassword,
            "oidcMtlsKeystorePassword", OneIdProfileRuntimeLoader.ProfileSecrets::oidcMtlsKeystorePassword,
            "gatewayMtlsKeystorePassword", OneIdProfileRuntimeLoader.ProfileSecrets::gatewayMtlsKeystorePassword,
            "gatewayClientSecret", OneIdProfileRuntimeLoader.ProfileSecrets::gatewayClientSecret);

    /** The label of every secret the settings page has a field for, in the order of the page. */
    private static final Map<String, String> SECRET_LABELS = new LinkedHashMap<>();

    static {
        SECRET_LABELS.put("signingKeystorePassword", "oneid.admin.settings.signingStoreUnlockLabel");
        SECRET_LABELS.put("gatewayClientSecret", "oneid.admin.settings.gatewayClientCredential");
        SECRET_LABELS.put("gatewayMtlsKeystorePassword", "oneid.admin.settings.gatewayMtlsStoreUnlockLabel");
        SECRET_LABELS.put("decryptionKeystorePassword", "oneid.admin.settings.decryptionStoreUnlockLabel");
    }

    private static final Logger logger = MiscUtils.getLogger();

    private final OneIdProfileConfigDao configDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdProfileRuntimeLoader runtimeLoader;
    private final OneIdRegistrationProfileValidator validator;
    private final OneIdSchemaReadinessVerifier schemaVerifier;
    private final OneIdKeystoreAccess keystoreAccess;
    private final OneIdSecurityAuditService auditService;
    private final StrictAuditWriter strictAuditWriter;
    private final Clock clock;

    /**
     * Constructs the profile configuration service with production {@link LogAction#addLogStrict}.
     */
    public OneIdProfileConfigService(
            OneIdProfileConfigDao configDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdRegistrationProfileValidator validator,
            OneIdSchemaReadinessVerifier schemaVerifier,
            OneIdKeystoreAccess keystoreAccess,
            OneIdSecurityAuditService auditService,
            Clock clock) {
        this(configDao, browserGrantDao, cleanupQueueDao, accountLinkDao, runtimeLoader,
                validator, schemaVerifier, keystoreAccess, auditService,
                (p, a, c, cid, ip, d) -> LogAction.addLogStrict(p, a, c, cid, ip, null, d),
                clock);
    }

    /**
     * Constructs the profile configuration service with an injectable strict audit writer for tests.
     */
    public OneIdProfileConfigService(
            OneIdProfileConfigDao configDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdRegistrationProfileValidator validator,
            OneIdSchemaReadinessVerifier schemaVerifier,
            OneIdKeystoreAccess keystoreAccess,
            OneIdSecurityAuditService auditService,
            StrictAuditWriter strictAuditWriter,
            Clock clock) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.accountLinkDao = Objects.requireNonNull(accountLinkDao, "accountLinkDao");
        this.runtimeLoader = Objects.requireNonNull(runtimeLoader, "runtimeLoader");
        this.validator = Objects.requireNonNull(validator, "validator");
        this.schemaVerifier = Objects.requireNonNull(schemaVerifier, "schemaVerifier");
        this.keystoreAccess = Objects.requireNonNull(keystoreAccess, "keystoreAccess");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.strictAuditWriter = Objects.requireNonNull(strictAuditWriter, "strictAuditWriter");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartRevocationProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSmartGrantRevocation(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> provider) {
        this.smartRevocationProvider = provider;
    }

    private OneIdDiscoveryClient discoveryClient;

    /**
     * Sets the client {@link #validateDraft} compares the draft's issuer with. Optional: without it
     * only the draft itself is checked.
     *
     * @param discoveryClient OneIdDiscoveryClient reader of the broker's published metadata
     */
    public void setDiscoveryClient(OneIdDiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private PlatformTransactionManager resolveTransactionManager() {
        if (transactionManager != null) {
            return transactionManager;
        }
        try {
            return SpringUtils.getBean(PlatformTransactionManager.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private <T> T runInTransactionIfAvailable(Supplier<T> work) {
        PlatformTransactionManager txManager = resolveTransactionManager();
        if (txManager == null) {
            return work.get();
        }
        TransactionTemplate template = new TransactionTemplate(txManager);
        return template.execute(status -> work.get());
    }

    private void revokeAllOneIdSmartGrants(String reason) {
        if (smartRevocationProvider == null
                || !new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability().isOntarioBillingRegion()) {
            return;
        }
        var smart = smartRevocationProvider.getIfAvailable();
        if (smart != null) {
            smart.revokeAllOneIdBacked(reason);
        }
    }

    /**
     * Loads the current deployment's configuration row, or returns an unsaved default draft shell.
     *
     * @return OneIdProfileConfig existing or default unsaved row
     */
    @Transactional(readOnly = true)
    public OneIdProfileConfig loadOrDefaultConfig() {
        String deploymentId = runtimeLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        return configDao.findByDeploymentId(deployBytes).orElseGet(() -> {
            OneIdProfileConfig fresh = new OneIdProfileConfig();
            fresh.setDeploymentId(deployBytes);
            fresh.setProfileStatus(OneIdProfileStatus.DRAFT.name());
            fresh.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(
                    OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST)));
            return fresh;
        });
    }

    /**
     * Tells whether the draft has a gateway client secret. One that cannot be read counts as stored.
     *
     * @param cfg OneIdProfileConfig configuration row
     * @return boolean {@code true} when a gateway client secret is stored
     */
    public boolean isGatewayClientSecretStored(OneIdProfileConfig cfg) {
        OneIdProfileRuntimeLoader.ProfileSecrets secrets = readSecrets(runtimeLoader::decryptDraftSecrets, cfg);
        return secrets == null || secrets.gatewayClientSecret() != null;
    }

    /**
     * Lists the keys of the active profile, or of the draft while none is active, with the days left on each
     * certificate: once it expires, CARLOS refuses to use the key.
     *
     * @param cfg OneIdProfileConfig configuration row
     * @return List&lt;KeyStatus&gt; the keys, in the order of the settings page
     */
    public List<KeyStatus> listKeys(OneIdProfileConfig cfg) {
        boolean active = cfg.getActiveProfileJson() != null && !cfg.getActiveProfileJson().isBlank();
        OneIdRegistrationProfile profile = readProfile(active ? cfg.getActiveProfileJson() : cfg.getDraftProfileJson());
        if (profile == null || profile.keyAliases().isEmpty()) {
            return List.of();
        }
        OneIdProfileRuntimeLoader.ProfileSecrets readable =
                readSecrets(active ? runtimeLoader::decryptSecrets : runtimeLoader::decryptDraftSecrets, cfg);
        OneIdProfileRuntimeLoader.ProfileSecrets secrets =
                readable != null ? readable : OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY;
        List<KeyStatus> keys = new ArrayList<>();
        addKeys(keys, "oneid.admin.settings.keyUseSigning", profile.getSigningKeystorePath(),
                secrets.signingKeystorePassword(), profile.getActiveSigningKeyAlias(), profile.getPreviousPublicKeyAliases());
        if (profile.getJweMode() == OneIdJweMode.REQUIRED) {
            addKeys(keys, "oneid.admin.settings.keyUseDecryption", profile.getDecryptionKeystorePath(),
                    secrets.decryptionKeystorePassword(), profile.getActiveDecryptionKeyAlias(),
                    profile.getPreviousDecryptionKeyAliases());
        }
        if (profile.isOidcMtlsEnabled()) {
            addKeys(keys, "oneid.admin.settings.keyUseOidcMtls", profile.getOidcMtlsKeystorePath(),
                    secrets.oidcMtlsKeystorePassword(), profile.getOidcMtlsKeyAlias(), List.of());
        }
        addKeys(keys, "oneid.admin.settings.keyUseGatewayMtls", profile.getGatewayMtlsKeystorePath(),
                secrets.gatewayMtlsKeystorePassword(), profile.getGatewayMtlsKeyAlias(), List.of());
        return keys;
    }

    private void addKeys(
            List<KeyStatus> keys, String useLabel, String path, String password, String active, List<String> earlier) {
        Set<String> aliases = new LinkedHashSet<>();
        aliases.add(active);
        aliases.addAll(earlier);
        aliases.removeIf(alias -> alias == null || alias.isBlank());
        KeyStore keyStore = null;
        if (!aliases.isEmpty()) {
            try {
                keyStore = keystoreAccess.loadPkcs12(path, toChars(password));
            } catch (RuntimeException e) {
                logger.warn("A ONE ID key file could not be read for the settings page: {}", e.getClass().getSimpleName());
            }
        }
        for (String alias : aliases) {
            keys.add(new KeyStatus(useLabel, !alias.equals(active), alias, daysLeft(keyStore, alias)));
        }
    }

    private Long daysLeft(KeyStore keyStore, String alias) {
        try {
            return keyStore == null ? null : keystoreAccess.daysToExpiry(keyStore, alias);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The aliases {@link #withdrawKey} accepts: those of the active profile and of the draft.
     *
     * @param cfg OneIdProfileConfig configuration row
     * @return Set&lt;String&gt; key aliases
     */
    public Set<String> withdrawableKeys(OneIdProfileConfig cfg) {
        Set<String> aliases = new LinkedHashSet<>();
        for (String json : new String[] {cfg.getActiveProfileJson(), cfg.getDraftProfileJson()}) {
            OneIdRegistrationProfile profile = readProfile(json);
            if (profile != null) {
                aliases.addAll(profile.keyAliases());
            }
        }
        return aliases;
    }

    /** A stored profile, or {@code null} when there is none or this release cannot read it. */
    private static OneIdRegistrationProfile readProfile(String json) {
        try {
            return json == null || json.isBlank() ? null : OneIdProfileRuntimeLoader.parseProfileJson(json);
        } catch (RuntimeException e) {
            logger.warn("A stored ONE ID profile could not be read: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Withdraws a stolen key at once: its alias leaves the active profile and the draft. When the active profile
     * held it, {@code profile_generation} advances and every ONE ID connection ends in the same transaction. The
     * key file is not touched.
     *
     * @param alias           String alias of the key
     * @param confirmed       boolean whether the administrator confirmed it
     * @param actorSecurityNo Integer admin security_no
     * @param actorProviderNo String admin provider_no
     * @param remoteIp        String admin client IP
     * @return ConfigActionOutcome success, with a notice when the active profile needs another key now
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConfigActionOutcome withdrawKey(
            String alias, boolean confirmed, Integer actorSecurityNo, String actorProviderNo, String remoteIp) {
        String deploymentId = runtimeLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        OneIdProfileConfig cfg = configDao.findByDeploymentIdForUpdate(deployBytes).orElse(null);
        if (cfg == null || alias == null || !withdrawableKeys(cfg).contains(alias)) {
            return new ConfigActionOutcome(false, List.of(ERROR_WITHDRAW_UNKNOWN_KEY), cfg, null);
        }
        if (!confirmed) {
            return new ConfigActionOutcome(false, List.of(ERROR_WITHDRAW_UNCONFIRMED), cfg, null);
        }

        Instant now = clock.instant();
        List<String> notices = new ArrayList<>();
        OneIdRegistrationProfile active = readProfile(cfg.getActiveProfileJson());
        if (active != null && active.withdrawCompromisedKeyAlias(alias)) {
            String before = cfg.getActiveProfileJson();
            cfg.setActiveProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(active));
            cfg.setProfileGeneration(cfg.getProfileGeneration() + 1L);
            endAllConnections(deployBytes, now, "ONEID_KEY_WITHDRAWN");
            auditChanges("ONEID_KEY_WITHDRAW", draftChanges(before, cfg.getActiveProfileJson(),
                    OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY, OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY),
                    actorProviderNo, remoteIp);
            if (lacksKey(active, cfg.isGatewayEnabled())) {
                notices.add(NOTICE_ACTIVE_KEY_WITHDRAWN);
            }
        }
        OneIdRegistrationProfile draft = readProfile(cfg.getDraftProfileJson());
        if (draft != null && draft.withdrawCompromisedKeyAlias(alias)) {
            String before = cfg.getDraftProfileJson();
            cfg.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
            if (!OneIdProfileStatus.ACTIVE.name().equals(cfg.getProfileStatus())) {
                cfg.setProfileStatus(OneIdProfileStatus.DRAFT.name());
            }
            auditChanges("ONEID_CONFIG_DRAFT_CHANGED", draftChanges(before, cfg.getDraftProfileJson(),
                    OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY, OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY),
                    actorProviderNo, remoteIp);
        }
        cfg.setConfigVersion(cfg.getConfigVersion() + 1L);
        cfg.setUpdatedBySecurityNo(actorSecurityNo);
        cfg.setUpdatedAt(now);
        configDao.merge(cfg);
        invalidateLocalCachesAfterCommit();

        String ref = auditService.recordInTransaction(
                deploymentId, "ONEID_KEY_WITHDRAWN", "SUCCESS", "KEY_WITHDRAWN",
                actorSecurityNo, null, null, remoteIp, null, "profileGeneration=" + cfg.getProfileGeneration());
        return new ConfigActionOutcome(true, notices, cfg, ref);
    }

    /** Tells whether a key that sign-ins or, while it is on, the gateway use has no alias. */
    private static boolean lacksKey(OneIdRegistrationProfile active, boolean gatewayEnabled) {
        return active.getActiveSigningKeyAlias() == null
                || active.getJweMode() == OneIdJweMode.REQUIRED && active.getActiveDecryptionKeyAlias() == null
                || active.isOidcMtlsEnabled() && active.getOidcMtlsKeyAlias() == null
                || gatewayEnabled && active.getGatewayMtlsKeyAlias() == null;
    }

    /** Ends every ONE ID connection and queues its tokens for revocation, in the caller's transaction. */
    private void endAllConnections(byte[] deploymentId, Instant now, String reason) {
        browserGrantDao.clearAccessTokensByDeployment(deploymentId, now);
        browserGrantDao.revokeAllNonRevokedByDeployment(deploymentId, now);
        cleanupQueueDao.transitionHeldToPendingByDeployment(deploymentId, now);
        revokeAllOneIdSmartGrants(reason);
    }

    private void auditChanges(String action, Map<String, String> changes, String actorProviderNo, String remoteIp) {
        changes.forEach((field, change) -> strictAuditWriter.writeStrict(
                actorProviderNo != null ? actorProviderNo : "", action, "oneid_profile_config", field, remoteIp, change));
    }

    /**
     * Saves a draft registration profile atomically with optimistic {@code configVersion} locking
     * and masked secret preservation. The same transaction audits the old and the new value of every
     * changed field; a change that cannot be audited is not made.
     *
     * @param expectedVersion long expected {@code config_version} from the admin form
     * @param draftProfile    OneIdRegistrationProfile submitted draft fields
     * @param secretUpdates   OneIdProfileRuntimeLoader.ProfileSecrets submitted secret fields (blank/masked preserves
     *                        existing, {@link #REMOVE_SECRET} deletes it). When the saved ones cannot be read, those submitted replace them all, and the
     *                        outcome names the ones that are not stored any more; submitting none changes nothing
     * @param actorSecurityNo Integer admin security_no
     * @param actorProviderNo String admin provider_no
     * @param remoteIp        String admin client IP
     * @return ConfigActionOutcome saved config or optimistic-lock/validation errors
     */
    @Transactional
    public ConfigActionOutcome saveDraft(
            long expectedVersion,
            OneIdRegistrationProfile draftProfile,
            OneIdProfileRuntimeLoader.ProfileSecrets secretUpdates,
            Integer actorSecurityNo,
            String actorProviderNo,
            String remoteIp) {
        String deploymentId = runtimeLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        Instant now = clock.instant();

        Optional<OneIdProfileConfig> existingOpt = configDao.findByDeploymentIdForUpdate(deployBytes);
        OneIdProfileConfig cfg;
        boolean isNew = existingOpt.isEmpty();
        if (isNew) {
            if (expectedVersion != 0L) {
                return new ConfigActionOutcome(false, List.of("Configuration version mismatch; reload and retry."), null, null);
            }
            cfg = new OneIdProfileConfig();
            cfg.setDeploymentId(deployBytes);
            cfg.setProfileStatus(OneIdProfileStatus.DRAFT.name());
            cfg.setConfigVersion(0L);
        } else {
            cfg = existingOpt.get();
            long currentVer = cfg.getConfigVersion() != null ? cfg.getConfigVersion() : 0L;
            if (currentVer != expectedVersion) {
                return new ConfigActionOutcome(false, List.of("Configuration was modified by another administrator; reload and retry."), cfg, null);
            }
        }

        // Preserve existing encrypted draft secrets whenever a secret field is blank or masked ("********").
        // When ACTIVE, keep the active runtime secrets untouched at the top level and stage draft
        // secrets in the isolated nested "draft" bundle until activateDraft() promotes them atomically.
        OneIdProfileRuntimeLoader.ProfileSecrets currentDraftSecrets = isNew
                ? OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY
                : readSecrets(runtimeLoader::decryptDraftSecrets, cfg);
        boolean unreadable = currentDraftSecrets == null;
        if (unreadable) {
            currentDraftSecrets = OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY;
        }
        OneIdProfileRuntimeLoader.ProfileSecrets mergedDraftSecrets = mergeMaskedSecrets(currentDraftSecrets, secretUpdates);
        if (unreadable && OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY.equals(mergedDraftSecrets)) {
            // Saving would replace what the server can read again once it has its key back. Only an
            // administrator who types the secrets again has decided that the key is gone.
            return new ConfigActionOutcome(false, List.of(ERROR_SAVED_SECRETS), cfg, null);
        }

        // Without a saved draft the page starts from the defaults.
        String previousDraftJson = cfg.getDraftProfileJson() != null && !cfg.getDraftProfileJson().isBlank()
                ? cfg.getDraftProfileJson()
                : OneIdProfileRuntimeLoader.serializeProfileJson(
                        OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST));
        draftProfile.setDeploymentId(deploymentId);
        cfg.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draftProfile));
        if (OneIdProfileStatus.ACTIVE.name().equals(cfg.getProfileStatus())) {
            // Sign-ins have not been able to read theirs either. The new ones reach them by an activation.
            OneIdProfileRuntimeLoader.ProfileSecrets activeSecrets = unreadable
                    ? OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY : runtimeLoader.decryptSecrets(cfg);
            cfg.setEncryptedSecretsJson(
                    runtimeLoader.encryptSecretsWithDraft(deploymentId, activeSecrets, mergedDraftSecrets));
        } else {
            cfg.setEncryptedSecretsJson(runtimeLoader.encryptSecrets(deploymentId, mergedDraftSecrets));
            cfg.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        }
        long baseVer = cfg.getConfigVersion() != null ? cfg.getConfigVersion() : 0L;
        cfg.setConfigVersion(baseVer + 1L);
        cfg.setUpdatedBySecurityNo(actorSecurityNo);
        cfg.setUpdatedAt(now);

        if (isNew) {
            configDao.persist(cfg);
        } else {
            configDao.merge(cfg);
        }
        invalidateLocalCachesAfterCommit();

        Map<String, String> changes = draftChanges(
                previousDraftJson, cfg.getDraftProfileJson(), currentDraftSecrets, mergedDraftSecrets);
        if (unreadable) {
            changes.put("encryptedSecrets", "could not be read, replaced by the secrets entered now");
        }
        auditChanges("ONEID_CONFIG_DRAFT_CHANGED", changes, actorProviderNo, remoteIp);
        String ref = auditService.recordInTransaction(
                deploymentId, "ONEID_CONFIG_DRAFT_SAVED", "SUCCESS", "DRAFT_SAVED",
                actorSecurityNo, null, null, remoteIp, null, "configVersion=" + cfg.getConfigVersion());
        List<String> notices = new ArrayList<>();
        if (unreadable) {
            notices.add(NOTICE_SAVED_SECRETS_REPLACED);
            List<String> missing = labelsOfMissingSecrets(mergedDraftSecrets);
            if (!missing.isEmpty()) {
                notices.add(NOTICE_SAVED_SECRETS_MISSING);
                notices.addAll(missing);
            }
        }
        return new ConfigActionOutcome(true, notices, cfg, ref);
    }

    /** The label keys of the secrets on the settings page that are not stored. */
    private static List<String> labelsOfMissingSecrets(OneIdProfileRuntimeLoader.ProfileSecrets stored) {
        List<String> labels = new ArrayList<>();
        SECRET_LABELS.forEach((field, label) -> {
            if (SECRET_FIELDS.get(field).apply(stored) == null) {
                labels.add(label);
            }
        });
        return labels;
    }

    /**
     * Validates the saved draft against {@link OneIdSchemaReadinessVerifier},
     * {@link OneIdRegistrationProfileValidator} (refusing {@code VALIDATED} while any required field
     * remains in {@code provisionalFields}), and by opening every key file the profile uses as a
     * sign-in opens it.
     *
     * @param validateGateway boolean {@code true} to also enforce Gateway activation fields
     * @param actorSecurityNo Integer admin security_no
     * @param remoteIp        String admin client IP
     * @return ConfigActionOutcome validated status or detailed field errors (never echoing secrets)
     */
    public ConfigActionOutcome validateDraft(
            boolean validateGateway, Integer actorSecurityNo, String remoteIp) {
        String deploymentId = runtimeLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        // Read unlocked snapshot and perform key checks + outbound HTTPS discovery outside any
        // database transaction or row lock so remote latency never holds a PESSIMISTIC_WRITE lock.
        Optional<OneIdProfileConfig> cfgOpt = configDao.findByDeploymentId(deployBytes);
        if (cfgOpt.isEmpty() || cfgOpt.get().getDraftProfileJson() == null) {
            return new ConfigActionOutcome(false, List.of("No saved draft profile found."), null, null);
        }
        OneIdProfileConfig snapshot = cfgOpt.get();
        Long expectedVersion = snapshot.getConfigVersion();
        String expectedDraftJson = snapshot.getDraftProfileJson();
        String expectedSecretsJson = snapshot.getEncryptedSecretsJson();
        List<String> errors = new ArrayList<>();

        OneIdSchemaReadinessVerifier.ReadinessReport schemaReport = schemaVerifier.verify();
        if (!schemaReport.ready()) {
            errors.add("Database schema is not ready; missing: " + String.join(", ", schemaReport.missingArtifacts()));
        }

        OneIdRegistrationProfile draft = OneIdProfileRuntimeLoader.parseDraftProfileJson(expectedDraftJson);
        OneIdDeploymentTrustRoots trustRoots = runtimeLoader.getTrustRoots();
        OneIdProfileRuntimeLoader.ProfileSecrets secrets = readSecrets(runtimeLoader::decryptDraftSecrets, snapshot);
        if (secrets == null) {
            errors.add(ERROR_SAVED_SECRETS);
        }
        OneIdRegistrationProfileValidator.ValidationResult result = validateGateway
                ? validator.validateForGatewayActivation(draft, trustRoots)
                : validator.validateForIdentityActivation(draft, trustRoots);
        errors.addAll(result.errors());
        if (errors.isEmpty()) {
            openKeyFiles(draft, secrets, errors);
            if (validateGateway) {
                openGatewayKeyFile(draft, secrets, errors);
            }
            compareWithPublishedIssuer(draft, errors);
        }

        if (!errors.isEmpty()) {
            String ref = auditService.record(
                    deploymentId, "ONEID_CONFIG_VALIDATE_FAILED", "DENIED", "VALIDATION_FAILED",
                    actorSecurityNo, null, null, remoteIp, null, "errorCount=" + errors.size());
            return new ConfigActionOutcome(false, errors, snapshot, ref);
        }

        return runInTransactionIfAvailable(() -> {
            Optional<OneIdProfileConfig> lockedOpt = configDao.findByDeploymentIdForUpdate(deployBytes);
            if (lockedOpt.isEmpty() || lockedOpt.get().getDraftProfileJson() == null) {
                return new ConfigActionOutcome(false, List.of("No saved draft profile found."), null, null);
            }
            OneIdProfileConfig locked = lockedOpt.get();
            if (!Objects.equals(expectedVersion, locked.getConfigVersion())
                    || !Objects.equals(expectedDraftJson, locked.getDraftProfileJson())
                    || !Objects.equals(expectedSecretsJson, locked.getEncryptedSecretsJson())) {
                return new ConfigActionOutcome(false,
                        List.of("Configuration was modified by another administrator; reload and retry."),
                        locked, null);
            }
            if (!OneIdProfileStatus.ACTIVE.name().equals(locked.getProfileStatus())) {
                locked.setProfileStatus(OneIdProfileStatus.VALIDATED.name());
            }
            long currentVer = locked.getConfigVersion() != null ? locked.getConfigVersion() : 0L;
            locked.setConfigVersion(currentVer + 1L);
            locked.setUpdatedBySecurityNo(actorSecurityNo);
            locked.setUpdatedAt(clock.instant());
            configDao.merge(locked);

            String ref = auditService.recordInTransaction(
                    deploymentId, "ONEID_CONFIG_VALIDATED", "SUCCESS", "VALIDATED",
                    actorSecurityNo, null, null, remoteIp, null, "configVersion=" + locked.getConfigVersion());
            return new ConfigActionOutcome(true, List.of(), locked, ref);
        });
    }

    /**
     * Compares the draft's issuer with the one the broker publishes. The draft keeps its own value
     * either way: the issuer comes from the clinic's registration, and what is read over the network
     * only shows that the two disagree.
     */
    private void compareWithPublishedIssuer(OneIdRegistrationProfile draft, List<String> errors) {
        if (discoveryClient == null) {
            return;
        }
        try {
            discoveryClient.fetchAndValidate(draft, null);
        } catch (OneIdDiscoveryClient.IssuerMismatchException e) {
            errors.add(ERROR_ISSUER_MISMATCH);
        } catch (RuntimeException e) {
            logger.warn("ONE ID published metadata could not be read or used while validating a draft: {}",
                    e.getClass().getSimpleName());
            errors.add(ERROR_ISSUER_UNCHECKED);
        }
    }

    /**
     * Opens the key files a sign-in needs, in the way the callback opens them. A path, key alias or
     * passphrase that is wrong and a certificate that has expired would otherwise show only when the
     * first user comes back from ONE ID.
     */
    private void openKeyFiles(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets, List<String> errors) {
        tryKeyFile(ERROR_SIGNING_KEY_FILE, errors, () -> {
            KeyStore keyStore = keystoreAccess.loadPkcs12(
                    profile.getSigningKeystorePath(), toChars(secrets.signingKeystorePassword()));
            keystoreAccess.extractValidatedRsaKey(keyStore, profile.getActiveSigningKeyAlias(),
                    keyPassword(secrets.signingKeyPassword(), secrets.signingKeystorePassword()));
            if (profile.isPublishClientJwks()) {
                // ONE ID reads the public keys from CARLOS, and one unknown alias empties that answer.
                keystoreAccess.buildPublicSigningJwkSet(
                        keyStore, profile.getActiveSigningKeyAlias(), profile.getPreviousPublicKeyAliases());
            }
        });
        if (profile.getJweMode() == OneIdJweMode.REQUIRED) {
            tryKeyFile(ERROR_DECRYPTION_KEY_FILE, errors, () -> keystoreAccess.loadDecryptionKeys(
                    profile, toChars(secrets.decryptionKeystorePassword()),
                    keyPassword(secrets.decryptionKeyPassword(), secrets.decryptionKeystorePassword())));
        }
        if (profile.isOidcMtlsEnabled()) {
            tryKeyFile(ERROR_OIDC_MTLS_KEY_FILE, errors, () -> keystoreAccess.buildMtlsSslContext(
                    profile.getOidcMtlsKeystorePath(), toChars(secrets.oidcMtlsKeystorePassword()),
                    profile.getOidcMtlsKeyAlias(), null));
        }
    }

    private void openGatewayKeyFile(
            OneIdRegistrationProfile profile, OneIdProfileRuntimeLoader.ProfileSecrets secrets, List<String> errors) {
        tryKeyFile(ERROR_GATEWAY_MTLS_KEY_FILE, errors, () -> keystoreAccess.buildMtlsSslContext(
                profile.getGatewayMtlsKeystorePath(), toChars(secrets.gatewayMtlsKeystorePassword()),
                profile.getGatewayMtlsKeyAlias(), null));
    }

    /** The saved secrets, or {@code null} when the server cannot decrypt them. */
    private static OneIdProfileRuntimeLoader.ProfileSecrets readSecrets(
            Function<OneIdProfileConfig, OneIdProfileRuntimeLoader.ProfileSecrets> reader, OneIdProfileConfig cfg) {
        try {
            return reader.apply(cfg);
        } catch (RuntimeException e) {
            logger.warn("The saved ONE ID secrets could not be read: {}{}", e.getClass().getSimpleName(),
                    e instanceof OneIdEnvelopeException envelope ? " " + envelope.getReason() : "");
            return null;
        }
    }

    private static void tryKeyFile(String errorKey, List<String> errors, Runnable open) {
        try {
            open.run();
        } catch (RuntimeException e) {
            // The cause's text can hold the path and the alias, so only its kind is logged.
            logger.warn("ONE ID key file check failed ({}): {}", errorKey, e.getClass().getSimpleName());
            errors.add(errorKey);
        }
    }

    private static char[] keyPassword(String keyPassword, String keystorePassword) {
        return toChars(keyPassword != null ? keyPassword : keystorePassword);
    }

    private static char[] toChars(String secret) {
        return secret != null ? secret.toCharArray() : new char[0];
    }

    /**
     * Activates a validated draft in a single transaction, checking schema readiness, opening the
     * key files the profile uses, promoting any isolated draft secrets atomically, incrementing
     * {@code profile_generation}, revoking active grants and queuing held tokens for revocation, and
     * writing {@link LogAction#addLogStrict}.
     *
     * @param confirmIssuerMigration boolean explicit confirmation required if issuer or clientId changes
     * @param actorSecurityNo        Integer admin security_no
     * @param actorProviderNo        String admin provider_no
     * @param remoteIp               String admin client IP
     * @return ConfigActionOutcome active config or errors
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConfigActionOutcome activateDraft(
            boolean confirmIssuerMigration,
            Integer actorSecurityNo,
            String actorProviderNo,
            String remoteIp) {
        String deploymentId = runtimeLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        Optional<OneIdProfileConfig> cfgOpt = configDao.findByDeploymentIdForUpdate(deployBytes);
        if (cfgOpt.isEmpty() || cfgOpt.get().getDraftProfileJson() == null) {
            return new ConfigActionOutcome(false, List.of("No draft profile available to activate."), null, null);
        }
        OneIdProfileConfig cfg = cfgOpt.get();

        // Mandatory schema-readiness check before activating any profile.
        OneIdSchemaReadinessVerifier.ReadinessReport schemaReport = schemaVerifier.verify();
        if (!schemaReport.ready()) {
            return new ConfigActionOutcome(
                    false,
                    List.of("Database schema is not ready; missing: " + String.join(", ", schemaReport.missingArtifacts())),
                    cfg,
                    null);
        }

        OneIdRegistrationProfile draft = OneIdProfileRuntimeLoader.parseDraftProfileJson(cfg.getDraftProfileJson());
        OneIdProfileRuntimeLoader.ProfileSecrets draftSecrets = readSecrets(runtimeLoader::decryptDraftSecrets, cfg);
        if (draftSecrets == null) {
            return new ConfigActionOutcome(false, List.of(ERROR_SAVED_SECRETS), cfg, null);
        }
        OneIdRegistrationProfileValidator.ValidationResult vr;
        if (cfg.isGatewayEnabled()) {
            // The gateway is on, so this draft becomes the profile every gateway call is built
            // from. It must pass the checks that switching the gateway on applies, or one bad
            // gateway field would close the gateway for everyone at the moment of activation.
            vr = validator.validateForGatewayActivation(draft, runtimeLoader.getTrustRoots());
        } else {
            vr = validator.validateForIdentityActivation(draft, runtimeLoader.getTrustRoots());
        }
        if (!vr.isValid()) {
            return new ConfigActionOutcome(false, vr.errors(), cfg, null);
        }
        // Checked again here: a file can have been replaced, or have expired, since Validate.
        List<String> keyFileErrors = new ArrayList<>();
        openKeyFiles(draft, draftSecrets, keyFileErrors);
        if (cfg.isGatewayEnabled()) {
            openGatewayKeyFile(draft, draftSecrets, keyFileErrors);
        }
        if (!keyFileErrors.isEmpty()) {
            return new ConfigActionOutcome(false, keyFileErrors, cfg, null);
        }

        Instant now = clock.instant();
        boolean hadActiveProfile = cfg.getActiveProfileJson() != null && !cfg.getActiveProfileJson().isBlank();

        // Issuer / client_id migration guard: require explicit confirmation before changing identity namespace.
        if (hadActiveProfile) {
            OneIdRegistrationProfile prev = OneIdProfileRuntimeLoader.parseProfileJson(cfg.getActiveProfileJson());
            boolean namespaceChanged = !Objects.equals(prev.getIssuer(), draft.getIssuer())
                    || !Objects.equals(prev.getClientId(), draft.getClientId());
            if (namespaceChanged && !confirmIssuerMigration) {
                return new ConfigActionOutcome(false,
                        List.of("Changing issuer or client_id invalidates existing grants and requires explicit migration confirmation."),
                        cfg, null);
            }
            // Advancing profile_generation invalidates all prior grants: revoke them and release held cleanup rows atomically.
            endAllConnections(deployBytes, now, "ONEID_PROFILE_ACTIVATED");
        }

        // Promote isolated draft secrets to active top-level secrets atomically with activation.
        if (cfg.getEncryptedSecretsJson() != null && !cfg.getEncryptedSecretsJson().isBlank()) {
            OneIdProfileRuntimeLoader.ProfileSecrets promotedSecrets = runtimeLoader.decryptDraftSecrets(cfg);
            cfg.setEncryptedSecretsJson(runtimeLoader.encryptSecrets(deploymentId, promotedSecrets));
        }

        cfg.setActiveProfileJson(cfg.getDraftProfileJson());
        cfg.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        cfg.setProfileGeneration(cfg.getProfileGeneration() + 1L);
        cfg.setConfigVersion(cfg.getConfigVersion() + 1L);
        cfg.setUpdatedBySecurityNo(actorSecurityNo);
        cfg.setUpdatedAt(now);
        configDao.merge(cfg);
        invalidateLocalCachesAfterCommit();

        strictAuditWriter.writeStrict(
                actorProviderNo != null ? actorProviderNo : "",
                "ONEID_PROFILE_ACTIVATE",
                "oneid_profile_config",
                String.valueOf(cfg.getProfileGeneration()),
                remoteIp,
                "activated ONE ID profile generation " + cfg.getProfileGeneration());

        String ref = auditService.recordInTransaction(
                deploymentId, "ONEID_CONFIG_ACTIVATED", "SUCCESS", "ACTIVATED",
                actorSecurityNo, null, null, remoteIp, null,
                "profileGeneration=" + cfg.getProfileGeneration());
        return new ConfigActionOutcome(true, List.of(), cfg, ref);
    }

    /**
     * Updates the three independent mode switches ({@code directLoginEnabled}, {@code stepUpEnabled},
     * {@code gatewayEnabled}), advancing their respective monotonic generations on every toggle and
     * revoking/clearing affected grants and transitioning held cleanup rows whenever a mode is disabled.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConfigActionOutcome updateModeSwitches(
            boolean directLoginEnabled,
            boolean stepUpEnabled,
            boolean gatewayEnabled,
            Integer actorSecurityNo,
            String actorProviderNo,
            String remoteIp) {
        String deploymentId = runtimeLoader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        Optional<OneIdProfileConfig> cfgOpt = configDao.findByDeploymentIdForUpdate(deployBytes);
        if (cfgOpt.isEmpty() || !OneIdProfileStatus.ACTIVE.name().equals(cfgOpt.get().getProfileStatus())) {
            return new ConfigActionOutcome(false, List.of("Activate a validated profile before enabling ONE ID modes."), null, null);
        }
        OneIdProfileConfig cfg = cfgOpt.get();
        if (gatewayEnabled) {
            OneIdRegistrationProfile active = OneIdProfileRuntimeLoader.parseProfileJson(cfg.getActiveProfileJson());
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = readSecrets(runtimeLoader::decryptSecrets, cfg);
            if (secrets == null) {
                return new ConfigActionOutcome(false, List.of(ERROR_SAVED_SECRETS), cfg, null);
            }
            OneIdRegistrationProfileValidator.ValidationResult gwValid =
                    validator.validateForGatewayActivation(active, runtimeLoader.getTrustRoots());
            if (!gwValid.isValid()) {
                return new ConfigActionOutcome(false, gwValid.errors(), cfg, null);
            }
            if (!cfg.isGatewayEnabled()) {
                // Only when it is being switched on: an expired file must not keep the other two
                // switches as they are.
                List<String> keyFileErrors = new ArrayList<>();
                openGatewayKeyFile(active, secrets, keyFileErrors);
                if (!keyFileErrors.isEmpty()) {
                    return new ConfigActionOutcome(false, keyFileErrors, cfg, null);
                }
            }
        }

        Instant now = clock.instant();
        boolean directDisabled = false;
        boolean stepUpDisabled = false;
        boolean gatewayDisabled = false;
        if (cfg.isDirectLoginEnabled() != directLoginEnabled) {
            cfg.setDirectLoginEnabled(directLoginEnabled);
            cfg.setDirectModeGeneration(cfg.getDirectModeGeneration() + 1L);
            if (!directLoginEnabled) {
                directDisabled = true;
            }
        }
        if (cfg.isStepUpEnabled() != stepUpEnabled) {
            cfg.setStepUpEnabled(stepUpEnabled);
            cfg.setStepUpModeGeneration(cfg.getStepUpModeGeneration() + 1L);
            if (!stepUpEnabled) {
                stepUpDisabled = true;
            }
        }
        if (cfg.isGatewayEnabled() != gatewayEnabled) {
            cfg.setGatewayEnabled(gatewayEnabled);
            cfg.setGatewayModeGeneration(cfg.getGatewayModeGeneration() + 1L);
            if (!gatewayEnabled) {
                gatewayDisabled = true;
                browserGrantDao.clearAccessTokensByDeployment(deployBytes, now);
            }
        }
        if (directDisabled && stepUpDisabled) {
            browserGrantDao.revokeAllNonRevokedByDeployment(deployBytes, now);
            revokeAllOneIdSmartGrants("ONEID_MODE_DISABLED");
        } else if (directDisabled) {
            browserGrantDao.revokeAllNonRevokedByDeploymentAndFlowMode(
                    deployBytes, OneIdDirectLoginService.FLOW_MODE_DIRECT, now);
            revokeAllOneIdSmartGrants("ONEID_MODE_DISABLED");
        } else if (stepUpDisabled) {
            browserGrantDao.revokeAllNonRevokedByDeploymentAndFlowMode(
                    deployBytes, OneIdStepUpService.FLOW_MODE_STEP_UP, now);
        }
        if (gatewayDisabled || (directDisabled && stepUpDisabled)) {
            cleanupQueueDao.transitionHeldToPendingByDeployment(deployBytes, now);
        } else if (directDisabled) {
            cleanupQueueDao.transitionHeldToPendingByDeploymentAndFlowMode(
                    deployBytes, OneIdDirectLoginService.FLOW_MODE_DIRECT, now);
        } else if (stepUpDisabled) {
            cleanupQueueDao.transitionHeldToPendingByDeploymentAndFlowMode(
                    deployBytes, OneIdStepUpService.FLOW_MODE_STEP_UP, now);
        }
        long ver = cfg.getConfigVersion() != null ? cfg.getConfigVersion() : 0L;
        cfg.setConfigVersion(ver + 1L);
        cfg.setUpdatedBySecurityNo(actorSecurityNo);
        cfg.setUpdatedAt(now);
        configDao.merge(cfg);
        invalidateLocalCachesAfterCommit();

        strictAuditWriter.writeStrict(
                actorProviderNo != null ? actorProviderNo : "",
                "ONEID_MODES_UPDATE",
                "oneid_profile_config",
                String.valueOf(cfg.getConfigVersion()),
                remoteIp,
                "direct=" + directLoginEnabled + " stepUp=" + stepUpEnabled + " gateway=" + gatewayEnabled);

        String ref = auditService.recordInTransaction(
                deploymentId, "ONEID_MODES_UPDATED", "SUCCESS", "UPDATED",
                actorSecurityNo, null, null, remoteIp, null,
                "direct=" + directLoginEnabled + " stepUp=" + stepUpEnabled + " gateway=" + gatewayEnabled);
        return new ConfigActionOutcome(true, List.of(), cfg, ref);
    }

    /**
     * The old and the new value of every field a save changes, by the name of the field. The draft is overwritten, so
     * the audit log is what keeps the old value. Of a secret it says only that it was changed.
     */
    private static Map<String, String> draftChanges(
            String oldJson,
            String newJson,
            OneIdProfileRuntimeLoader.ProfileSecrets oldSecrets,
            OneIdProfileRuntimeLoader.ProfileSecrets newSecrets) {
        JsonNode oldDraft = OneIdStrictJsonReader.parseStrictObject(oldJson);
        JsonNode newDraft = OneIdStrictJsonReader.parseStrictObject(newJson);
        Set<String> fields = new LinkedHashSet<>();
        newDraft.fieldNames().forEachRemaining(fields::add);
        oldDraft.fieldNames().forEachRemaining(fields::add);
        Map<String, String> changes = new LinkedHashMap<>();
        for (String field : fields) {
            String oldValue = valueText(oldDraft.get(field));
            String newValue = valueText(newDraft.get(field));
            if (!oldValue.equals(newValue)) {
                changes.put(field, oldValue + " -> " + newValue);
            }
        }
        SECRET_FIELDS.forEach((field, secret) -> {
            String oldSecret = secret.apply(oldSecrets);
            String newSecret = secret.apply(newSecrets);
            if (newSecret == null && oldSecret != null) {
                changes.put(field, "removed, the value is not recorded");
            } else if (!Objects.equals(oldSecret, newSecret)) {
                changes.put(field, oldSecret != null
                        ? "replaced, the values are not recorded" : "entered, the value is not recorded");
            }
        });
        return changes;
    }

    // Evict only once readers on other connections can see the new profile.
    private void invalidateLocalCachesAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidateLocalCaches();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidateLocalCaches();
            }
        });
    }

    private void invalidateLocalCaches() {
        keystoreAccess.invalidateCachedMaterials();
        io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap.invalidateCache();
    }

    private static String valueText(JsonNode value) {
        if (value == null) {
            return "null";
        }
        return value.isValueNode() ? value.asText() : value.toString();
    }

    private static OneIdProfileRuntimeLoader.ProfileSecrets mergeMaskedSecrets(
            OneIdProfileRuntimeLoader.ProfileSecrets existing,
            OneIdProfileRuntimeLoader.ProfileSecrets submitted) {
        if (submitted == null) {
            return existing;
        }
        return new OneIdProfileRuntimeLoader.ProfileSecrets(
                pickSecret(existing.signingKeystorePassword(), submitted.signingKeystorePassword()), // NOSONAR javabugs:S2259 - the caller replaces null by ProfileSecrets.EMPTY
                pickSecret(existing.signingKeyPassword(), submitted.signingKeyPassword()),
                pickSecret(existing.decryptionKeystorePassword(), submitted.decryptionKeystorePassword()),
                pickSecret(existing.decryptionKeyPassword(), submitted.decryptionKeyPassword()),
                pickSecret(existing.oidcMtlsKeystorePassword(), submitted.oidcMtlsKeystorePassword()),
                pickSecret(existing.gatewayMtlsKeystorePassword(), submitted.gatewayMtlsKeystorePassword()),
                pickSecret(existing.gatewayClientSecret(), submitted.gatewayClientSecret()));
    }

    private static String pickSecret(String existing, String submitted) {
        if (submitted == null || submitted.isBlank() || MASKED_SECRET_SENTINEL.equals(submitted.trim())) {
            return existing;
        }
        return REMOVE_SECRET.equals(submitted) ? null : submitted;
    }
}
