/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdUaoSelectionSource;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdStrictJsonReader;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Resolves Under Authority Of (UAO) context and Ontario Health {@code serviceEntitlements}
 * according to {@code DC_GR_3}, {@code DC_GR_16}, OIDC Spec §3.3.1 / §4.3.5, and Gateway Spec §4.0.
 *
 * <p>Enforces three critical security invariants:</p>
 * <ul>
 *   <li>Under {@link OneIdAuthorityMode#LOCAL_AUTHORIZATION}, ignores Ontario Health's literal
 *       {@code "Not Authorized"} placeholder ({@code DC_GR_16}) and enforces active local
 *       {@code oneid_uao_authority} records; under {@link OneIdUaoSelectionSource#RP_PICKER},
 *       explicitly <strong>denies</strong> the grant if zero active UAOs exist (never falling
 *       through with a null UAO).</li>
 *   <li>Under {@link OneIdAuthorityMode#FEDERATION_ENTITLEMENT}, Base64-decodes and strictly
 *       parses {@code serviceEntitlements}, rejecting {@code "Not Authorized"}, empty, duplicate,
 *       or malformed payloads, and never synthesizes entitlements from CARLOS {@code Facility}
 *       names or free text.</li>
 *   <li>Whenever UAO is cryptographically carried in broker-issued tokens
 *       ({@code uaoSelectionSource == BROKER}, {@code authorityMode == FEDERATION_ENTITLEMENT}, or
 *       {@code gatewayEnabled == true}), mid-session UAO switching MUST launch a fresh OIDC
 *       authorization transaction carrying {@code uao=<OID:UPI>} rather than mutating
 *       {@code selected_uao_upi} in place onto an existing bearer token.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdUaoService {

    /** Literal Ontario Health placeholder returned when federation entitlements are not enrolled ({@code DC_GR_16}). */
    public static final String NOT_AUTHORIZED_PLACEHOLDER = "Not Authorized";

    private static final int MAX_ENTITLEMENT_JSON_BYTES = 32 * 1024;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Immutable representation of one authorized UAO option.
     *
     * @param uaoUpi       String UAO UPI / OID:UPI identifier
     * @param friendlyName String human-readable organization/authority name
     * @param type         String optional Ontario entitlement type (e.g., {@code "UAO"})
     * @param defaultOption boolean {@code true} if marked default in local authority table
     */
    public record UaoOption(String uaoUpi, String friendlyName, String type, boolean defaultOption) {
    }

    /**
     * Outcome of initial UAO resolution for a newly verified OIDC token pair.
     */
    public enum ResolutionStatus {
        /** One unambiguous UAO was resolved and may be bound immediately. */
        RESOLVED,
        /** Multiple eligible UAOs exist; clinician must submit {@code POST /oneId/uaoSelect}. */
        PICKER_REQUIRED,
        /** Zero eligible UAOs exist or federation entitlement payload was rejected; grant MUST be denied. */
        DENIED
    }

    /**
     * Structured outcome of UAO resolution.
     *
     * @param status              ResolutionStatus outcome
     * @param selectedUao         UaoOption resolved UAO when {@link ResolutionStatus#RESOLVED}
     * @param availableOptions    List&lt;UaoOption&gt; eligible UAO options
     * @param reasonCode          String denial reason code when {@link ResolutionStatus#DENIED}
     */
    public record ResolutionResult(
            ResolutionStatus status,
            UaoOption selectedUao,
            List<UaoOption> availableOptions,
            String reasonCode) {
    }

    private final OneIdUaoAuthorityDao uaoAuthorityDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdEnvelopeCipher cipher;
    private final OneIdSecurityAuditService auditService;
    private final Clock clock;

    /**
     * Constructs the UAO and entitlement resolution service.
     *
     * @param uaoAuthorityDao OneIdUaoAuthorityDao local UAO authority DAO
     * @param browserGrantDao OneIdBrowserGrantDao browser grant DAO
     * @param cipher          OneIdEnvelopeCipher {@code {ONEID1}} cipher for encrypted entitlements
     * @param auditService    OneIdSecurityAuditService audit service
     * @param clock           Clock injectable UTC clock
     */
    public OneIdUaoService(
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdEnvelopeCipher cipher,
            OneIdSecurityAuditService auditService,
            Clock clock) {
        this.uaoAuthorityDao = Objects.requireNonNull(uaoAuthorityDao, "uaoAuthorityDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cipher = cipher;
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Returns whether switching UAO mid-session requires launching a fresh OIDC authorization
     * transaction carrying {@code uao=<OID:UPI>} rather than mutating {@code selected_uao_upi}
     * in place on an existing grant (OIDC Spec §3.3.1 &amp; Gateway Spec §4.0).
     *
     * @param profile OneIdRegistrationProfile active profile
     * @param config  OneIdProfileConfig active config row
     * @return boolean {@code true} when fresh OIDC re-authorization with {@code uao=<OID:UPI>} is mandatory
     */
    public boolean requiresReauthForMidSessionUaoSwitch(
            OneIdRegistrationProfile profile, OneIdProfileConfig config) {
        if (profile == null) {
            return true;
        }
        return profile.getUaoSelectionSource() == OneIdUaoSelectionSource.BROKER
                || profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT
                || (config != null && config.isGatewayEnabled());
    }

    /**
     * Strictly Base64-decodes and parses Ontario Health's {@code serviceEntitlements} claim
     * ({@code {"UAO": [{"type": ..., "id": ..., "friendName": ...}]}} or top-level array per
     * OIDC Spec §4.3.5). Rejects {@code "Not Authorized"}, blank, invalid UTF-8, duplicate JSON
     * keys, or empty/duplicate UAO IDs.
     *
     * @param rawBase64 String raw {@code serviceEntitlements} claim value
     * @return List&lt;UaoOption&gt; non-empty validated list of federation UAO options
     * @throws IllegalArgumentException if payload is missing, {@code "Not Authorized"}, empty, or malformed
     */
    public List<UaoOption> parseFederationEntitlements(String rawBase64) {
        if (rawBase64 == null || rawBase64.isBlank()) {
            throw new IllegalArgumentException("Missing serviceEntitlements claim");
        }
        String trimmed = rawBase64.trim();
        if (NOT_AUTHORIZED_PLACEHOLDER.equalsIgnoreCase(trimmed)) {
            throw new IllegalArgumentException("serviceEntitlements indicates Not Authorized");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(trimmed);
        } catch (IllegalArgumentException badBase64) {
            throw new IllegalArgumentException("serviceEntitlements is not valid Base64", badBase64);
        }
        if (decoded.length == 0 || decoded.length > MAX_ENTITLEMENT_JSON_BYTES) {
            throw new IllegalArgumentException("serviceEntitlements decoded payload size out of bounds");
        }
        String json;
        try {
            json = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(decoded))
                    .toString();
        } catch (CharacterCodingException badUtf8) {
            throw new IllegalArgumentException("serviceEntitlements contains malformed UTF-8", badUtf8);
        }
        if (NOT_AUTHORIZED_PLACEHOLDER.equalsIgnoreCase(json.trim())) {
            throw new IllegalArgumentException("Decoded serviceEntitlements indicates Not Authorized");
        }

        JsonNode root;
        try {
            root = OneIdStrictJsonReader.parseStrict(json);
        } catch (IllegalArgumentException badJson) {
            throw new IllegalArgumentException("serviceEntitlements is not valid strict JSON", badJson);
        }

        JsonNode entriesNode;
        if (root.isObject() && root.has("UAO") && root.get("UAO").isArray()) {
            entriesNode = root.get("UAO");
        } else if (root.isArray()) {
            entriesNode = root;
        } else {
            throw new IllegalArgumentException("serviceEntitlements missing UAO entitlement array");
        }

        Map<String, UaoOption> deduped = new LinkedHashMap<>();
        for (JsonNode entry : entriesNode) {
            if (!entry.isObject()) {
                throw new IllegalArgumentException("serviceEntitlements entry must be a JSON object");
            }
            String id = requiredNonBlankText(entry, "id");
            String friendName = requiredNonBlankText(entry, "friendName");
            String type = entry.has("type") && entry.get("type").isTextual()
                    ? entry.get("type").asText().trim() : "UAO";
            if (NOT_AUTHORIZED_PLACEHOLDER.equalsIgnoreCase(id)
                    || NOT_AUTHORIZED_PLACEHOLDER.equalsIgnoreCase(friendName)) {
                throw new IllegalArgumentException("serviceEntitlements entry contains Not Authorized placeholder");
            }
            if (deduped.containsKey(id)) {
                throw new IllegalArgumentException("Duplicate UAO id in serviceEntitlements");
            }
            deduped.put(id, new UaoOption(id, friendName, type, false));
        }
        if (deduped.isEmpty()) {
            throw new IllegalArgumentException("serviceEntitlements contains zero UAO entries");
        }
        return List.copyOf(deduped.values());
    }

    /**
     * Resolves initial UAO context for a newly verified token pair according to the registered
     * {@link OneIdAuthorityMode} and {@link OneIdUaoSelectionSource}.
     *
     * @param profile    OneIdRegistrationProfile active registration profile
     * @param tokens     OneIdVerifiedTokens verified OIDC tokens
     * @param providerNo String CARLOS {@code provider_no}
     * @return ResolutionResult resolved UAO, picker requirement, or denial
     */
    public ResolutionResult resolveInitialUao(
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens,
            String providerNo) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(tokens, "tokens");

        if (profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT) {
            return resolveFederationEntitlementUao(profile, tokens);
        }
        return resolveLocalAuthorizationUao(profile, tokens, providerNo);
    }

    private ResolutionResult resolveLocalAuthorizationUao(
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens,
            String providerNo) {
        // Under LOCAL_AUTHORIZATION, ignore Ontario's literal "Not Authorized" placeholder (DC_GR_16).
        List<OneIdUaoAuthority> activeRows = uaoAuthorityDao.findActiveByProviderNo(providerNo);
        List<UaoOption> options = activeRows == null
                ? Collections.emptyList()
                : activeRows.stream()
                        .map(row -> new OneIdUaoService.UaoOption(
                                row.getUaoUpiAsString(),
                                row.getFriendlyName(),
                                "LOCAL",
                                row.isDefaultAuthority()))
                        .toList();

        String brokerUao = sanitizeBrokerUao(tokens.brokerSelectedUaoUpi());

        if (profile.getUaoSelectionSource() == OneIdUaoSelectionSource.BROKER) {
            if (brokerUao != null) {
                Optional<UaoOption> matched = options.stream()
                        .filter(opt -> opt.uaoUpi().equals(brokerUao))
                        .findFirst();
                if (matched.isPresent()) {
                    return new ResolutionResult(ResolutionStatus.RESOLVED, matched.get(), options, null);
                }
                // Under LOCAL_AUTHORIZATION, never synthesize an unapproved broker UAO when 0 local rows match.
                return new ResolutionResult(
                        ResolutionStatus.DENIED,
                        null,
                        options,
                        options.isEmpty() ? "NO_ACTIVE_UAO" : "UAO_NOT_AUTHORIZED");
            }
            if (options.size() == 1) {
                return new ResolutionResult(ResolutionStatus.RESOLVED, options.get(0), options, null);
            }
            if (options.isEmpty()) {
                return new ResolutionResult(ResolutionStatus.DENIED, null, Collections.emptyList(), "NO_ACTIVE_UAO");
            }
            return new ResolutionResult(ResolutionStatus.PICKER_REQUIRED, null, options, null);
        }

        // RP_PICKER mode: MUST deny grant when 0 active UAOs exist (never fall through with null UAO).
        if (options.isEmpty()) {
            return new ResolutionResult(ResolutionStatus.DENIED, null, Collections.emptyList(), "NO_ACTIVE_UAO");
        }
        if (options.size() == 1) {
            return new ResolutionResult(ResolutionStatus.RESOLVED, options.get(0), options, null);
        }
        return new ResolutionResult(ResolutionStatus.PICKER_REQUIRED, null, options, null);
    }

    private ResolutionResult resolveFederationEntitlementUao(
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens) {
        List<UaoOption> federationOptions;
        try {
            federationOptions = parseFederationEntitlements(tokens.rawServiceEntitlementsClaim());
        } catch (IllegalArgumentException rejected) {
            return new ResolutionResult(
                    ResolutionStatus.DENIED, null, Collections.emptyList(), "FEDERATION_ENTITLEMENT_DENIED");
        }

        String brokerUao = sanitizeBrokerUao(tokens.brokerSelectedUaoUpi());
        if (brokerUao != null) {
            Optional<UaoOption> matched = federationOptions.stream()
                    .filter(opt -> opt.uaoUpi().equals(brokerUao))
                    .findFirst();
            if (matched.isPresent()) {
                return new ResolutionResult(ResolutionStatus.RESOLVED, matched.get(), federationOptions, null);
            }
            // Broker UAO outside verified federation entitlements is strictly rejected.
            return new ResolutionResult(
                    ResolutionStatus.DENIED, null, federationOptions, "UAO_OUTSIDE_FEDERATION_ENTITLEMENTS");
        }

        if (federationOptions.size() == 1) {
            return new ResolutionResult(
                    ResolutionStatus.RESOLVED, federationOptions.get(0), federationOptions, null);
        }
        return new ResolutionResult(ResolutionStatus.PICKER_REQUIRED, null, federationOptions, null);
    }

    /**
     * Re-verifies active eligibility and binds the clinician's selected UAO onto a pending grant
     * (used during initial {@code POST /oneId/uaoSelect} or in-place local-only RP_PICKER switch
     * when {@link #requiresReauthForMidSessionUaoSwitch} is {@code false}).
     *
     * @param grant           OneIdBrowserGrant target browser grant
     * @param profile         OneIdRegistrationProfile active profile
     * @param config          OneIdProfileConfig active config
     * @param selectedUaoUpi  String submitted UAO UPI
     * @param providerNo      String authenticated provider number
     * @param midSession      boolean {@code true} if the grant is already {@code ACTIVE}
     * @param remoteIp        String client IP for audit hashing
     * @return UaoOption bound UAO option
     * @throws IllegalStateException    if mid-session switch requires fresh OIDC re-authorization
     * @throws IllegalArgumentException if {@code selectedUaoUpi} is not actively authorized
     */
    @Transactional
    public UaoOption bindSelectedUao(
            OneIdBrowserGrant grant,
            OneIdRegistrationProfile profile,
            OneIdProfileConfig config,
            String selectedUaoUpi,
            String providerNo,
            boolean midSession,
            String remoteIp) {
        Objects.requireNonNull(grant, "grant");
        Objects.requireNonNull(profile, "profile");
        if (selectedUaoUpi == null || selectedUaoUpi.isBlank()) {
            throw new IllegalArgumentException("UAO selection must not be blank");
        }
        if (midSession && requiresReauthForMidSessionUaoSwitch(profile, config)) {
            throw new IllegalStateException("Mid-session UAO switch requires fresh OIDC authorization with uao parameter");
        }

        String trimmedUpi = selectedUaoUpi.trim();
        UaoOption verifiedOption;
        if (profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT) {
            List<UaoOption> entitled = decryptGrantEntitlements(grant);
            verifiedOption = entitled.stream()
                    .filter(opt -> opt.uaoUpi().equals(trimmedUpi))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Selected UAO is not in verified federation entitlements"));
        } else {
            OneIdUaoAuthority authority = uaoAuthorityDao.findByProviderNoAndUaoUpi(
                            providerNo, OneIdExactBytes.toUtf8Bytes(trimmedUpi))
                    .filter(OneIdUaoAuthority::isActive)
                    .orElseThrow(() -> new IllegalArgumentException("Selected UAO is not actively authorized for provider"));
            verifiedOption = new UaoOption(
                    authority.getUaoUpiAsString(), authority.getFriendlyName(), "LOCAL", authority.isDefaultAuthority());
        }

        grant.setSelectedUaoUpi(verifiedOption.uaoUpi());
        grant.setSelectedUaoName(verifiedOption.friendlyName());
        grant.setUpdatedAt(clock.instant());
        browserGrantDao.merge(grant);

        if (auditService != null) {
            auditService.record(
                    OneIdExactBytes.fromUtf8Bytes(grant.getDeploymentId()),
                    midSession ? "ONEID_UAO_SWITCHED" : "ONEID_UAO_SELECTED",
                    "SUCCESS",
                    null,
                    grant.getSecurityNo(),
                    grant.getSecurityNo(),
                    grant.getId(),
                    remoteIp,
                    null,
                    "uao=" + verifiedOption.uaoUpi());
        }
        return verifiedOption;
    }

    /**
     * Encrypts verified UAO entitlement options onto {@code oneid_browser_grant.encrypted_entitlements}.
     *
     * @param deploymentId String deployment id
     * @param grantScope   String grant handle SHA-256 scope key
     * @param options      List&lt;UaoOption&gt; options to seal
     * @return String {@code {ONEID1}} ciphertext envelope
     */
    public String encryptGrantEntitlements(String deploymentId, String grantScope, List<UaoOption> options) {
        if (cipher == null || options == null || options.isEmpty()) {
            return null;
        }
        try {
            String json = MAPPER.writeValueAsString(options);
            OneIdCryptoContext ctx = new OneIdCryptoContext(
                    deploymentId,
                    "oneid_browser_grant",
                    "encrypted_entitlements",
                    grantScope,
                    "grant_entitlements");
            return cipher.seal(ctx, json);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to encrypt grant UAO entitlements", e);
        }
    }

    /**
     * Decrypts previously persisted federation UAO entitlement options from a browser grant.
     *
     * @param grant OneIdBrowserGrant browser grant carrying {@code encrypted_entitlements}
     * @return List&lt;UaoOption&gt; decrypted UAO options
     */
    public List<UaoOption> decryptGrantEntitlements(OneIdBrowserGrant grant) {
        if (grant == null || grant.getEncryptedEntitlements() == null
                || grant.getEncryptedEntitlements().isBlank() || cipher == null) {
            return Collections.emptyList();
        }
        String deploymentId = OneIdExactBytes.fromUtf8Bytes(grant.getDeploymentId());
        OneIdCryptoContext ctx = new OneIdCryptoContext(
                deploymentId,
                "oneid_browser_grant",
                "encrypted_entitlements",
                grant.getGrantHandleSha256(),
                "grant_entitlements");
        String json = cipher.open(ctx, grant.getEncryptedEntitlements());
        try {
            JsonNode arr = OneIdStrictJsonReader.parseStrict(json);
            if (!arr.isArray()) {
                return Collections.emptyList();
            }
            List<UaoOption> list = new ArrayList<>();
            for (JsonNode n : arr) {
                list.add(new UaoOption(
                        requiredNonBlankText(n, "uaoUpi"),
                        requiredNonBlankText(n, "friendlyName"),
                        n.has("type") && n.get("type").isTextual() ? n.get("type").asText() : "UAO",
                        n.has("defaultOption") && n.get("defaultOption").asBoolean(false)));
            }
            return List.copyOf(list);
        } catch (Exception e) {
            throw new IllegalStateException("Decrypted grant UAO entitlements are malformed", e);
        }
    }

    private static String sanitizeBrokerUao(String rawUao) {
        if (rawUao == null || rawUao.isBlank()) {
            return null;
        }
        String trimmed = rawUao.trim();
        return NOT_AUTHORIZED_PLACEHOLDER.equalsIgnoreCase(trimmed) ? null : trimmed;
    }

    private static String requiredNonBlankText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("Missing required text field: " + field);
        }
        return value.asText().trim();
    }
}
