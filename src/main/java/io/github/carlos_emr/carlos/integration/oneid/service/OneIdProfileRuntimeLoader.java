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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdStrictJsonReader;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Loads the persisted {@link OneIdProfileConfig}, deserializes its active or draft
 * {@link OneIdRegistrationProfile}, and decrypts {@code {ONEID1}}-sealed profile secrets strictly
 * on demand inside narrow call scopes.
 *
 * @since 2026-12-05
 */
public class OneIdProfileRuntimeLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Loaded active profile snapshot combining database switch/generation metadata with the
     * deserialized registration profile.
     *
     * @param config  OneIdProfileConfig persisted configuration row
     * @param profile OneIdRegistrationProfile deserialized active profile JSON
     */
    public record LoadedProfile(OneIdProfileConfig config, OneIdRegistrationProfile profile) {
    }

    /**
     * Decrypted ephemeral secret bundle extracted from {@code oneid_profile_config.encrypted_secrets_json}.
     * Callers must never log, serialize, or retain instances beyond the immediate request.
     *
     * @param signingKeystorePassword    String password for signing PKCS#12 keystore (nullable)
     * @param signingKeyPassword         String password for signing key alias (nullable)
     * @param decryptionKeystorePassword String password for JWE decryption keystore (nullable)
     * @param decryptionKeyPassword      String password for JWE decryption key alias (nullable)
     * @param oidcMtlsKeystorePassword   String password for OIDC mTLS keystore (nullable)
     * @param gatewayMtlsKeystorePassword String password for Provider Gateway mTLS keystore (nullable)
     * @param gatewayClientSecret        String {@code X-Gtwy-Client-Secret} value (nullable)
     */
    public record ProfileSecrets(
            String signingKeystorePassword,
            String signingKeyPassword,
            String decryptionKeystorePassword,
            String decryptionKeyPassword,
            String oidcMtlsKeystorePassword,
            String gatewayMtlsKeystorePassword,
            String gatewayClientSecret) {
        /** Empty secret bundle when no encrypted secrets have been stored yet. */
        public static final ProfileSecrets EMPTY = new ProfileSecrets(null, null, null, null, null, null, null);
    }

    private final OneIdProfileConfigDao profileConfigDao;
    private final OneIdDeploymentTrustRoots trustRoots;
    private final OneIdFeatureAvailability availability;
    private final OneIdEnvelopeCipher cipher;
    private final CdsImportMaintenanceService cdsMaintenanceService;

    /**
     * Constructs the runtime profile loader.
     *
     * @param profileConfigDao      OneIdProfileConfigDao singleton profile DAO
     * @param trustRoots            OneIdDeploymentTrustRoots server-owned trust roots
     * @param availability          OneIdFeatureAvailability jurisdictional/mode gate
     * @param cipher                OneIdEnvelopeCipher {@code {ONEID1}} cipher (nullable for read-only non-secret ops)
     * @param cdsMaintenanceService CdsImportMaintenanceService optional CDS maintenance gate
     */
    public OneIdProfileRuntimeLoader(
            OneIdProfileConfigDao profileConfigDao,
            OneIdDeploymentTrustRoots trustRoots,
            OneIdFeatureAvailability availability,
            OneIdEnvelopeCipher cipher,
            CdsImportMaintenanceService cdsMaintenanceService) {
        this.profileConfigDao = Objects.requireNonNull(profileConfigDao, "profileConfigDao");
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.cipher = cipher;
        this.cdsMaintenanceService = cdsMaintenanceService;
    }

    /**
     * Returns whether this deployment is Ontario and not currently blocked by CDS maintenance.
     *
     * @return boolean {@code true} when Ontario ONE ID database access is permitted
     */
    public boolean isOntarioRuntimeUnblocked() {
        if (!availability.isOntarioBillingRegion()) {
            return false;
        }
        return cdsMaintenanceService == null || !cdsMaintenanceService.isClinicalAccessBlocked();
    }

    /**
     * Returns the availability evaluator for off-state HTTP response handling.
     *
     * @return OneIdFeatureAvailability availability evaluator
     */
    public OneIdFeatureAvailability getAvailability() {
        return availability;
    }

    /**
     * Returns the server-owned deployment trust roots.
     *
     * @return OneIdDeploymentTrustRoots trust roots
     */
    public OneIdDeploymentTrustRoots getTrustRoots() {
        return trustRoots;
    }

    /**
     * Loads the active registration profile if Ontario, unblocked by CDS maintenance, and
     * {@code profile_status == ACTIVE}.
     *
     * @return Optional&lt;LoadedProfile&gt; active profile snapshot, or empty if inactive/unavailable
     */
    public Optional<LoadedProfile> loadActiveProfile() {
        if (!isOntarioRuntimeUnblocked()) {
            return Optional.empty();
        }
        Optional<OneIdProfileConfig> configOpt = profileConfigDao.findByDeploymentId(
                OneIdExactBytes.toUtf8Bytes(trustRoots.getDeploymentId()));
        if (configOpt.isEmpty() || !availability.isProfileActive(configOpt.get())) {
            return Optional.empty();
        }
        OneIdProfileConfig config = configOpt.get();
        OneIdRegistrationProfile profile = parseProfileJson(config.getActiveProfileJson());
        return Optional.of(new LoadedProfile(config, profile));
    }

    /**
     * Parses a serialized {@link OneIdRegistrationProfile} JSON document using strict duplicate-key
     * rejection.
     *
     * @param json String serialized JSON profile
     * @return OneIdRegistrationProfile deserialized profile
     */
    public static OneIdRegistrationProfile parseProfileJson(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalStateException("Profile JSON is blank");
        }
        try {
            JsonNode root = OneIdStrictJsonReader.parseStrictObject(json);
            return MAPPER.treeToValue(root, OneIdRegistrationProfile.class);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to parse ONE ID registration profile JSON", e);
        }
    }

    /**
     * Parses a stored draft for the settings page and the draft checks.
     *
     * <p>A draft saved while the broker's bare origin was the default issuer gets the issuer its
     * environment publishes. No ONE ID token carries the bare origin, so such a draft could never
     * sign anyone in. The new value was not on the page when the draft was confirmed, so it has to
     * be confirmed again before activation.</p>
     *
     * @param json String serialized draft profile
     * @return OneIdRegistrationProfile deserialized draft
     */
    public static OneIdRegistrationProfile parseDraftProfileJson(String json) {
        OneIdRegistrationProfile draft = parseProfileJson(json);
        if (draft.getEnvironment() != null && OneIdEnvironment.isBareBrokerOrigin(draft.getIssuer())) {
            draft.setIssuer(draft.getEnvironment().getPublishedIssuer());
            Set<String> provisional = new LinkedHashSet<>(draft.getProvisionalFields());
            provisional.add("issuer");
            draft.setProvisionalFields(provisional);
        }
        return draft;
    }

    /**
     * Serializes a {@link OneIdRegistrationProfile} to canonical JSON.
     *
     * @param profile OneIdRegistrationProfile profile to serialize
     * @return String JSON text
     */
    public static String serializeProfileJson(OneIdRegistrationProfile profile) {
        Objects.requireNonNull(profile, "profile");
        try {
            return MAPPER.writeValueAsString(profile);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize ONE ID registration profile JSON", e);
        }
    }

    /**
     * Decrypts {@code config.encrypted_secrets_json} using its contextual {@code {ONEID1}} AAD
     * binding, returning the active (top-level) secrets. Never logs or caches returned secret material.
     *
     * @param config OneIdProfileConfig persisted profile config row
     * @return ProfileSecrets decrypted active secrets or {@link ProfileSecrets#EMPTY}
     */
    public ProfileSecrets decryptSecrets(OneIdProfileConfig config) {
        JsonNode root = decryptSecretsRoot(config);
        return root == null ? ProfileSecrets.EMPTY : readSecretsNode(root);
    }

    /**
     * Decrypts the staged draft secret bundle from {@code config.encrypted_secrets_json}. When a
     * profile is {@code ACTIVE} and draft secret edits were staged without touching active runtime
     * secrets, reads from the nested {@code "draft"} object; otherwise falls back to the top-level
     * secrets bundle.
     *
     * @param config OneIdProfileConfig persisted profile config row
     * @return ProfileSecrets decrypted draft secrets or {@link ProfileSecrets#EMPTY}
     */
    public ProfileSecrets decryptDraftSecrets(OneIdProfileConfig config) {
        JsonNode root = decryptSecretsRoot(config);
        if (root == null) {
            return ProfileSecrets.EMPTY;
        }
        JsonNode draftNode = root.get("draft");
        if (draftNode != null && draftNode.isObject()) {
            return readSecretsNode(draftNode);
        }
        return readSecretsNode(root);
    }

    /**
     * Seals a {@link ProfileSecrets} bundle into a {@code {ONEID1}} envelope bound to
     * {@code oneid_profile_config.encrypted_secrets_json}.
     *
     * @param deploymentId String server-owned deployment id
     * @param secrets      ProfileSecrets secrets to encrypt
     * @return String {@code {ONEID1}} ciphertext envelope
     */
    public String encryptSecrets(String deploymentId, ProfileSecrets secrets) {
        if (cipher == null) {
            throw new IllegalStateException("OneIdEnvelopeCipher is required to encrypt profile secrets");
        }
        try {
            ObjectNode root = toObjectNode(secrets != null ? secrets : ProfileSecrets.EMPTY);
            return sealSecretsRoot(deploymentId, root);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to encrypt ONE ID profile secrets", e);
        }
    }

    /**
     * Seals active top-level secrets alongside an isolated nested {@code "draft"} secret bundle so
     * saving draft secret changes never alters an already-active profile until activation promotes them.
     *
     * @param deploymentId  String server-owned deployment id
     * @param activeSecrets ProfileSecrets currently active secrets preserved at top level
     * @param draftSecrets  ProfileSecrets staged draft secrets isolated under {@code "draft"}
     * @return String {@code {ONEID1}} ciphertext envelope
     */
    public String encryptSecretsWithDraft(
            String deploymentId, ProfileSecrets activeSecrets, ProfileSecrets draftSecrets) {
        if (cipher == null) {
            throw new IllegalStateException("OneIdEnvelopeCipher is required to encrypt profile secrets");
        }
        try {
            ObjectNode root = toObjectNode(activeSecrets != null ? activeSecrets : ProfileSecrets.EMPTY);
            root.set("draft", toObjectNode(draftSecrets != null ? draftSecrets : ProfileSecrets.EMPTY));
            return sealSecretsRoot(deploymentId, root);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to encrypt ONE ID profile secrets with draft", e);
        }
    }

    private JsonNode decryptSecretsRoot(OneIdProfileConfig config) {
        if (config == null || config.getEncryptedSecretsJson() == null
                || config.getEncryptedSecretsJson().isBlank()) {
            return null;
        }
        if (cipher == null) {
            throw new IllegalStateException("OneIdEnvelopeCipher is required to decrypt profile secrets");
        }
        String deploymentId = config.getDeploymentIdAsString();
        OneIdCryptoContext ctx = new OneIdCryptoContext(
                deploymentId,
                "oneid_profile_config",
                "encrypted_secrets_json",
                deploymentId,
                "profile_secrets");
        String plaintext = cipher.open(ctx, config.getEncryptedSecretsJson());
        try {
            return OneIdStrictJsonReader.parseStrictObject(plaintext);
        } catch (Exception e) {
            throw new IllegalStateException("Decrypted ONE ID profile secrets payload is malformed", e);
        }
    }

    private String sealSecretsRoot(String deploymentId, ObjectNode root) throws Exception {
        String json = MAPPER.writeValueAsString(root);
        OneIdCryptoContext ctx = new OneIdCryptoContext(
                deploymentId,
                "oneid_profile_config",
                "encrypted_secrets_json",
                deploymentId,
                "profile_secrets");
        return cipher.seal(ctx, json);
    }

    private static ProfileSecrets readSecretsNode(JsonNode node) {
        return new ProfileSecrets(
                textOrNull(node, "signingKeystorePassword"),
                textOrNull(node, "signingKeyPassword"),
                textOrNull(node, "decryptionKeystorePassword"),
                textOrNull(node, "decryptionKeyPassword"),
                textOrNull(node, "oidcMtlsKeystorePassword"),
                textOrNull(node, "gatewayMtlsKeystorePassword"),
                textOrNull(node, "gatewayClientSecret"));
    }

    private static ObjectNode toObjectNode(ProfileSecrets secrets) {
        ObjectNode node = MAPPER.createObjectNode();
        putNullable(node, "signingKeystorePassword", secrets.signingKeystorePassword());
        putNullable(node, "signingKeyPassword", secrets.signingKeyPassword());
        putNullable(node, "decryptionKeystorePassword", secrets.decryptionKeystorePassword());
        putNullable(node, "decryptionKeyPassword", secrets.decryptionKeyPassword());
        putNullable(node, "oidcMtlsKeystorePassword", secrets.oidcMtlsKeystorePassword());
        putNullable(node, "gatewayMtlsKeystorePassword", secrets.gatewayMtlsKeystorePassword());
        putNullable(node, "gatewayClientSecret", secrets.gatewayClientSecret());
        return node;
    }

    private static void putNullable(ObjectNode node, String field, String value) {
        if (value == null) {
            node.putNull(field);
        } else {
            node.put(field, value);
        }
    }

    private static String textOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return (node != null && node.isTextual() && !node.asText().isEmpty()) ? node.asText() : null;
    }
}
