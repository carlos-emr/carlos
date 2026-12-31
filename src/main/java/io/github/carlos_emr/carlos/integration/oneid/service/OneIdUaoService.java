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
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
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
 *   <li>With the gateway enabled, the organisation the tokens name is the grant's organisation
 *       ({@link #tokenOrganisation}). The gateway acts under the organisation in the access
 *       token it is sent, whatever CARLOS has recorded, so a locally chosen organisation that
 *       differs from the token's would put one organisation in a provincial message and audit
 *       row while the call ran under another. A token organisation the user is not authorised
 *       for locally is refused, never adopted.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdUaoService {

    /** Literal Ontario Health placeholder returned when federation entitlements are not enrolled ({@code DC_GR_16}). */
    public static final String NOT_AUTHORIZED_PLACEHOLDER = "Not Authorized";

    /**
     * Denial reason: the ID token and the access token of one sign-in name different
     * organisations. No message key is mapped to it, so the status page shows its general message
     * and the audit row keeps the reason.
     */
    public static final String REASON_TOKEN_CLAIMS_DISAGREE = "UAO_TOKEN_CLAIMS_DISAGREE";

    /**
     * Denial reason: the request named an organisation and the tokens that came back name none.
     * It is the reason a switch whose token does not carry the organisation asked for already gives.
     */
    public static final String REASON_TOKEN_NAMES_NO_ORGANISATION = "UAO_SWITCH_MISMATCH";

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

    /**
     * The organisation a verified token pair was issued for, as the tokens themselves name it.
     *
     * @param uaoUpi         String the organisation, or {@code null} when neither token names
     *                       one, the two disagree, or the access token's claim cannot be read
     * @param claimsDisagree boolean {@code true} when both tokens name an organisation and the
     *                       names differ
     */
    public record TokenOrganisation(String uaoUpi, boolean claimsDisagree) {
    }

    /**
     * How the organisation of a newly verified token pair is settled.
     *
     * <p>OntarioMD's Federation ID and SSO requirements (SSO03.01, SSO03.03) make the choice of
     * organisation the EMR's own: where a user has several, CARLOS asks, from the organisations
     * CARLOS holds for that user, and Ontario Health's picker is not an acceptable substitute.
     * ONE ID shows its picker only to a request that asks for a health service without naming the
     * organisation, so with the gateway on CARLOS settles the organisation first and then asks for
     * the gateway's token naming it. The tokens that come back confirm the choice; they never make
     * it.</p>
     */
    public enum OrganisationChoice {
        /** Gateway off: as the registered {@link OneIdUaoSelectionSource} says. */
        REGISTERED_SOURCE,
        /**
         * Gateway on, and the authorisation request named no organisation (a sign-in, or a connect
         * that could not name one yet): CARLOS chooses from the user's eligible organisations,
         * asking when there are several. The tokens' own organisation claims are not looked at.
         */
        CARLOS_CHOOSES,
        /**
         * Gateway on, and the authorisation request named the organisation CARLOS had settled:
         * the tokens must name an eligible organisation, and the grant is created for it.
         */
        TOKEN_CONFIRMS
    }

    /** What CARLOS could settle about the organisation before sending the user to ONE ID. */
    public enum LaunchOrganisationStatus {
        /** The organisation is settled; the authorisation request names it. */
        NAMED,
        /** The user has no organisation in CARLOS; ONE ID is not contacted (SSO03.04). */
        NONE_ASSIGNED,
        /** The organisation asked for is not one of the user's in CARLOS; ONE ID is not contacted. */
        NOT_ASSIGNED,
        /** It cannot be settled yet: the user signs in first and is then asked, or the list comes from ONE ID. */
        ASK_AFTER_SIGN_IN
    }

    /**
     * The organisation an authorisation request is to name, or why it names none.
     *
     * @param status LaunchOrganisationStatus what could be settled
     * @param uaoUpi String the organisation, as CARLOS stores it, when {@link LaunchOrganisationStatus#NAMED}
     */
    public record LaunchOrganisation(LaunchOrganisationStatus status, String uaoUpi) {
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
        return resolveInitialUao(profile, tokens, providerNo, OrganisationChoice.REGISTERED_SOURCE);
    }

    /**
     * Resolves initial UAO context for a newly verified token pair.
     *
     * <ul>
     *   <li>{@link OrganisationChoice#REGISTERED_SOURCE}: {@link #resolveInitialUao(OneIdRegistrationProfile,
     *       OneIdVerifiedTokens, String)} unchanged.</li>
     *   <li>{@link OrganisationChoice#CARLOS_CHOOSES}: the user's eligible organisations decide,
     *       whatever the registered selection source and whatever the tokens say: none is a
     *       denial, one is taken, several mean the CARLOS picker.</li>
     *   <li>{@link OrganisationChoice#TOKEN_CONFIRMS}: the organisation the tokens name
     *       ({@link #tokenOrganisation}) must be one of the user's eligible organisations. It is
     *       denied when it is not, when the two tokens name different organisations
     *       ({@link #REASON_TOKEN_CLAIMS_DISAGREE}), and when neither names one
     *       ({@link #REASON_TOKEN_NAMES_NO_ORGANISATION}). The picker is never asked for.</li>
     * </ul>
     *
     * @param profile    OneIdRegistrationProfile active registration profile
     * @param tokens     OneIdVerifiedTokens verified OIDC tokens
     * @param providerNo String CARLOS {@code provider_no}
     * @param choice     OrganisationChoice how the organisation is settled for this token pair
     * @return ResolutionResult resolved UAO, picker requirement, or denial
     */
    public ResolutionResult resolveInitialUao(
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens,
            String providerNo,
            OrganisationChoice choice) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(tokens, "tokens");
        Objects.requireNonNull(choice, "choice");

        String tokenUao;
        boolean tokenDecides;
        switch (choice) {
            case TOKEN_CONFIRMS -> {
                TokenOrganisation organisation = tokenOrganisation(tokens);
                if (organisation.claimsDisagree()) {
                    return new ResolutionResult(
                            ResolutionStatus.DENIED, null, Collections.emptyList(), REASON_TOKEN_CLAIMS_DISAGREE);
                }
                if (organisation.uaoUpi() == null) {
                    return new ResolutionResult(
                            ResolutionStatus.DENIED, null, Collections.emptyList(),
                            REASON_TOKEN_NAMES_NO_ORGANISATION);
                }
                tokenUao = organisation.uaoUpi();
                tokenDecides = true;
            }
            case CARLOS_CHOOSES -> {
                tokenUao = null;
                tokenDecides = false;
            }
            default -> {
                tokenUao = sanitizeBrokerUao(tokens.brokerSelectedUaoUpi());
                tokenDecides = profile.getUaoSelectionSource() == OneIdUaoSelectionSource.BROKER;
            }
        }

        if (profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT) {
            return resolveFederationEntitlementUao(tokens, tokenUao);
        }
        return resolveLocalAuthorizationUao(providerNo, tokenUao, tokenDecides);
    }

    /**
     * Settles, before the user is sent to ONE ID, which organisation an authorisation request
     * for the gateway's token is to name.
     *
     * <p>Under {@link OneIdAuthorityMode#LOCAL_AUTHORIZATION} CARLOS holds the user's
     * organisations. An organisation that was asked for must be one of them; it is returned as
     * CARLOS stores it, so the request carries the administrator's notation. When none was asked
     * for, the only one is taken, none at all is a refusal, and several mean the user is asked
     * after signing in. Under {@link OneIdAuthorityMode#FEDERATION_ENTITLEMENT} the list comes
     * with the tokens, so an organisation that was asked for is passed on for the tokens to
     * confirm, and otherwise the user is asked after signing in.</p>
     *
     * @param profile         OneIdRegistrationProfile active registration profile
     * @param providerNo      String CARLOS {@code provider_no} of the signed-in user
     * @param requestedUaoUpi String the organisation asked for, in either notation, or {@code null}
     * @return LaunchOrganisation the organisation to name, or why none is named
     */
    public LaunchOrganisation settleLaunchOrganisation(
            OneIdRegistrationProfile profile, String providerNo, String requestedUaoUpi) {
        Objects.requireNonNull(profile, "profile");
        String requested = requestedUaoUpi != null && !requestedUaoUpi.isBlank() ? requestedUaoUpi.trim() : null;
        if (profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT) {
            return requested != null
                    ? new LaunchOrganisation(LaunchOrganisationStatus.NAMED, requested)
                    : new LaunchOrganisation(LaunchOrganisationStatus.ASK_AFTER_SIGN_IN, null);
        }
        List<OneIdUaoAuthority> activeRows = providerNo == null
                ? null : uaoAuthorityDao.findActiveByProviderNo(providerNo);
        List<String> assigned = activeRows == null
                ? Collections.emptyList()
                : activeRows.stream().map(OneIdUaoAuthority::getUaoUpiAsString).toList();
        if (requested != null) {
            return assigned.stream()
                    .filter(upi -> OneIdUaoIdentifier.same(upi, requested))
                    .findFirst()
                    .map(upi -> new LaunchOrganisation(LaunchOrganisationStatus.NAMED, upi))
                    .orElseGet(() -> new LaunchOrganisation(LaunchOrganisationStatus.NOT_ASSIGNED, null));
        }
        if (assigned.isEmpty()) {
            return new LaunchOrganisation(LaunchOrganisationStatus.NONE_ASSIGNED, null);
        }
        if (assigned.size() == 1) {
            return new LaunchOrganisation(LaunchOrganisationStatus.NAMED, assigned.get(0));
        }
        return new LaunchOrganisation(LaunchOrganisationStatus.ASK_AFTER_SIGN_IN, null);
    }

    /**
     * Returns the organisation a verified token pair was issued for.
     *
     * <p>The access token's {@code uao} claim comes first: the ONE ID specification makes it
     * mandatory, and the access token is what the gateway receives. The ID token's claim, which
     * the specification makes optional, is used when the access token has none. Ontario Health's
     * literal {@code "Not Authorized"} placeholder counts as no organisation. When both name one
     * and the names differ there is no organisation to rely on, and the result says so.</p>
     *
     * <p>An access token whose {@code uao} claim is present in a form that cannot be read
     * ({@link OneIdVerifiedTokens#accessTokenUaoUnreadable()}) names no organisation, whatever
     * the ID token says: the grant's organisation must be the one stated by the token the
     * gateway receives.</p>
     *
     * @param tokens OneIdVerifiedTokens verified OIDC tokens
     * @return TokenOrganisation the organisation, or none, or the fact that the tokens disagree
     */
    public static TokenOrganisation tokenOrganisation(OneIdVerifiedTokens tokens) {
        Objects.requireNonNull(tokens, "tokens");
        if (tokens.accessTokenUaoUnreadable()) {
            return new TokenOrganisation(null, false);
        }
        String fromAccessToken = sanitizeBrokerUao(tokens.accessTokenUaoUpi());
        String fromIdToken = sanitizeBrokerUao(tokens.brokerSelectedUaoUpi());
        // The same organisation written two ways (with and without the UPI namespace) is not a
        // disagreement; the access token's notation is the one kept.
        if (fromAccessToken != null && fromIdToken != null
                && !OneIdUaoIdentifier.same(fromAccessToken, fromIdToken)) {
            return new TokenOrganisation(null, true);
        }
        return new TokenOrganisation(fromAccessToken != null ? fromAccessToken : fromIdToken, false);
    }

    private ResolutionResult resolveLocalAuthorizationUao(
            String providerNo,
            String tokenUao,
            boolean tokenDecides) {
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

        // The tokens decide when the registered selection source is BROKER with the gateway off,
        // and when they confirm an organisation CARLOS named with the gateway on. Otherwise a
        // token organisation is not looked at.
        if (tokenDecides && tokenUao != null) {
            Optional<UaoOption> matched = options.stream()
                    .filter(opt -> OneIdUaoIdentifier.same(opt.uaoUpi(), tokenUao))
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

        // No token organisation to go by: MUST deny grant when 0 active UAOs exist (never fall
        // through with null UAO), take the only one, or ask.
        if (options.isEmpty()) {
            return new ResolutionResult(ResolutionStatus.DENIED, null, Collections.emptyList(), "NO_ACTIVE_UAO");
        }
        if (options.size() == 1) {
            return new ResolutionResult(ResolutionStatus.RESOLVED, options.get(0), options, null);
        }
        return new ResolutionResult(ResolutionStatus.PICKER_REQUIRED, null, options, null);
    }

    private ResolutionResult resolveFederationEntitlementUao(
            OneIdVerifiedTokens tokens,
            String brokerUao) {
        List<UaoOption> federationOptions;
        try {
            federationOptions = parseFederationEntitlements(tokens.rawServiceEntitlementsClaim());
        } catch (IllegalArgumentException rejected) {
            return new ResolutionResult(
                    ResolutionStatus.DENIED, null, Collections.emptyList(), "FEDERATION_ENTITLEMENT_DENIED");
        }

        if (brokerUao != null) {
            Optional<UaoOption> matched = federationOptions.stream()
                    .filter(opt -> OneIdUaoIdentifier.same(opt.uaoUpi(), brokerUao))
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
     * @throws IllegalStateException    if mid-session switch requires fresh OIDC re-authorization, or
     *                                  the grant has ended or does not wait for an organisation
     * @throws IllegalArgumentException if {@code selectedUaoUpi} is not actively authorized, or is
     *                                  not the organisation the grant's token was issued for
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
        String status = midSession
                ? PrimarySessionCompletionService.GRANT_STATUS_ACTIVE
                : OneIdStepUpService.GRANT_STATUS_PENDING_UAO;
        return bind(grant, profile, config, selectedUaoUpi, providerNo, status, status, remoteIp);
    }

    /**
     * Binds the chosen organisation onto a step-up grant that waits at the picker, and puts the grant into use:
     * both or neither.
     *
     * @return the organisation, as {@link #bindSelectedUao} answers it
     * @throws IllegalStateException    if the grant has ended or no longer waits for an organisation
     * @throws IllegalArgumentException as {@link #bindSelectedUao}
     */
    @Transactional
    public UaoOption bindAndActivate(
            OneIdBrowserGrant grant,
            OneIdRegistrationProfile profile,
            OneIdProfileConfig config,
            String selectedUaoUpi,
            String providerNo,
            String remoteIp) {
        return bind(grant, profile, config, selectedUaoUpi, providerNo, OneIdStepUpService.GRANT_STATUS_PENDING_UAO,
                PrimarySessionCompletionService.GRANT_STATUS_ACTIVE, remoteIp);
    }

    private UaoOption bind(
            OneIdBrowserGrant grant,
            OneIdRegistrationProfile profile,
            OneIdProfileConfig config,
            String selectedUaoUpi,
            String providerNo,
            String expectedStatus,
            String newStatus,
            String remoteIp) {
        Objects.requireNonNull(grant, "grant");
        Objects.requireNonNull(profile, "profile");
        boolean midSession = PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(expectedStatus);
        if (!expectedStatus.equals(grant.getStatus())) {
            throw new IllegalStateException("Grant is not in a bindable state for UAO selection");
        }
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

        // A grant whose token names an organisation is never bound to another one: the gateway
        // would run every call under the token's. Such a grant was created for the organisation
        // its token confirmed and never waits at the picker, so this refuses only a request that
        // should not have been possible.
        if (grant.getTokenUaoUpi() != null
                && !OneIdUaoIdentifier.same(grant.getTokenUaoUpi(), verifiedOption.uaoUpi())) {
            throw new IllegalArgumentException("Selected UAO is not the organisation the ONE ID token was issued for");
        }

        // The grant was read before this transaction, and saving it writes back every column. The
        // update takes the row and tells whether the grant still stands as it was read, so that a
        // grant ended meanwhile is neither revived nor reported as given an organisation.
        Instant now = clock.instant();
        if (browserGrantDao.transitionStatusConditionally(
                grant.getId(), expectedStatus, newStatus, now) != 1) {
            throw new IllegalStateException("The ONE ID grant no longer waits for an organisation");
        }

        grant.setStatus(newStatus);
        grant.setSelectedUaoUpi(verifiedOption.uaoUpi());
        grant.setSelectedUaoName(verifiedOption.friendlyName());
        grant.setUpdatedAt(now);
        browserGrantDao.merge(grant);

        if (auditService != null) {
            auditService.recordInTransaction(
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
     * The organisations the user of a grant may choose from, as CARLOS's picker offers them:
     * under {@link OneIdAuthorityMode#LOCAL_AUTHORIZATION} the active rows CARLOS holds for the
     * grant's user, under {@link OneIdAuthorityMode#FEDERATION_ENTITLEMENT} the entitlements
     * kept with the grant.
     *
     * <p>The picker and every page that offers a way to it read this one list, so that a switch
     * is offered exactly when there is more than one organisation to switch among
     * (OntarioMD SSO03.05).</p>
     *
     * @param profile OneIdRegistrationProfile active registration profile
     * @param grant   OneIdBrowserGrant the grant whose user is asked
     * @return List&lt;UaoOption&gt; the organisations, never {@code null}
     */
    public List<UaoOption> eligibleOptions(OneIdRegistrationProfile profile, OneIdBrowserGrant grant) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(grant, "grant");
        if (profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT) {
            return decryptGrantEntitlements(grant);
        }
        List<OneIdUaoAuthority> rows = uaoAuthorityDao.findActiveByProviderNo(grant.getExpectedProviderNo());
        return rows == null ? Collections.emptyList() : rows.stream()
                .map(row -> new UaoOption(
                        row.getUaoUpiAsString(), row.getFriendlyName(), "LOCAL", row.isDefaultAuthority()))
                .toList();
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
