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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.crypto.RSADecrypter;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAccessTokenReplayMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdUpstreamIdpPolicy;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;

import javax.net.ssl.SSLContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Cryptographic and claim-level validator for Ontario ONE ID {@code id_token} (JWE/JWS),
 * {@code access_token} ({@code DC_GR_10} atomic {@code jti} replay + Gateway audience), and
 * optional OIDC Back-Channel Logout 1.0 {@code logout_token}.
 *
 * <p>Enforces duplicate-key JSON rejection prior to JOSE parsing, JWE downgrade prevention,
 * forbidden embedded/remote key header rejection ({@code jwk}/{@code jku}/{@code x5u}/{@code x5c}/
 * {@code crit}), mutual token-type exclusion, byte-exact {@code iss}/{@code sub}/{@code sid}
 * preservation, constant-time {@code nonce}/{@code at_hash}/{@code c_hash} verification, and
 * cross-node atomic {@code jti} replay registration.</p>
 *
 * @since 2026-12-05
 */
public class OneIdTokenValidator {

    /** OIDC Back-Channel Logout 1.0 event URI key inside {@code events}. */
    public static final String BACKCHANNEL_LOGOUT_EVENT_URI =
            "http://schemas.openid.net/event/backchannel-logout";

    /** Maximum byte length for {@code sub} and {@code sid} columns ({@code VARBINARY(512)}). */
    public static final int MAX_EXACT_IDENTIFIER_BYTES = 512;

    /** Maximum byte length for {@code jti} column ({@code VARBINARY(255)}). */
    public static final int MAX_JTI_BYTES = 255;

    /** Most {@code rid} values kept for a grant's launch context. */
    static final int MAX_LAUNCH_RID_VALUES = 32;

    /** Longest {@code rid} value kept for a grant's launch context. */
    static final int MAX_LAUNCH_RID_CHARS = 512;

    /** Maximum accepted token lifetime window (24 hours defensive bound). */
    public static final long MAX_TOKEN_LIFETIME_SECONDS = 86_400L;

    private static final Set<String> FORBIDDEN_JOSE_HEADERS = Set.of("jwk", "jku", "x5u", "x5c", "crit");
    private static final HexFormat LOWER_HEX = HexFormat.of();

    private final OneIdJwksCacheService jwksCacheService;
    private final OneIdConsumedTokenJtiDao consumedTokenJtiDao;
    private final Clock clock;

    /**
     * Constructs the token validator with its JWKS cache, atomic JTI replay DAO, and UTC clock.
     *
     * @param jwksCacheService    OneIdJwksCacheService single-flight broker JWKS cache
     * @param consumedTokenJtiDao OneIdConsumedTokenJtiDao cross-node atomic JTI replay registry
     * @param clock               Clock injectable UTC clock
     */
    /** What the access token of a token pair may say about the gateway as an audience. */
    public enum GatewayAudience {
        /**
         * The request asked for identity only: the access token may name the gateway and need
         * not, whether or not this clinic uses the gateway.
         */
        PERMITTED,
        /** The request asked for the gateway's token: the access token must name the gateway. */
        REQUIRED
    }

    public OneIdTokenValidator(
            OneIdJwksCacheService jwksCacheService,
            OneIdConsumedTokenJtiDao consumedTokenJtiDao,
            Clock clock) {
        this.jwksCacheService = Objects.requireNonNull(jwksCacheService, "jwksCacheService");
        this.consumedTokenJtiDao = Objects.requireNonNull(consumedTokenJtiDao, "consumedTokenJtiDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Validates an exchanged {@code id_token} and {@code access_token} pair against the active
     * registration profile, attempt-bound {@code nonce} and {@code authorizationCode}, and
     * {@code DC_GR_10} replay store.
     *
     * @param profile             OneIdRegistrationProfile active registration profile
     * @param profileGeneration   long active profile generation (keys JWKS cache)
     * @param exchangeResult      OneIdTokenExchangeClient.TokenExchangeResult broker token response
     * @param expectedNonce       String single-use attempt nonce
     * @param authorizationCode   String authorization code used in exchange (for optional {@code c_hash})
     * @param gatewayToken        boolean {@code true} when the request asked for the gateway's
     *                            token ({@link GatewayAudience#REQUIRED}); {@code false} when it
     *                            asked for identity only ({@link GatewayAudience#PERMITTED})
     * @param decryptionKeysByKid Map&lt;String, RSAPrivateKey&gt; decryption keys when {@code jweMode == REQUIRED}
     * @param overrideSsl         SSLContext optional OIDC mTLS SSL context for JWKS fetch
     * @return OneIdVerifiedTokens verified immutable token claims
     */
    public OneIdVerifiedTokens validateTokenPair(
            OneIdRegistrationProfile profile,
            long profileGeneration,
            OneIdTokenExchangeClient.TokenExchangeResult exchangeResult,
            String expectedNonce,
            String authorizationCode,
            boolean gatewayToken,
            Map<String, RSAPrivateKey> decryptionKeysByKid,
            SSLContext overrideSsl) {
        GatewayAudience gatewayAudience = gatewayToken ? GatewayAudience.REQUIRED : GatewayAudience.PERMITTED;
        return validateTokenPair(profile, profileGeneration, exchangeResult, expectedNonce, authorizationCode,
                gatewayAudience, decryptionKeysByKid, overrideSsl);
    }

    /**
     * Validates an exchanged token pair, as {@link #validateTokenPair(OneIdRegistrationProfile, long,
     * OneIdTokenExchangeClient.TokenExchangeResult, String, String, boolean, Map, SSLContext)} does,
     * with the rule for the gateway as an audience of the access token stated by the caller.
     *
     * @param profile             OneIdRegistrationProfile active registration profile
     * @param profileGeneration   long active profile generation (keys JWKS cache)
     * @param exchangeResult      OneIdTokenExchangeClient.TokenExchangeResult broker token response
     * @param expectedNonce       String single-use attempt nonce
     * @param authorizationCode   String authorization code used in exchange (for optional {@code c_hash})
     * @param gatewayAudience     GatewayAudience whether the access token may, or must, name the gateway
     * @param decryptionKeysByKid Map&lt;String, RSAPrivateKey&gt; decryption keys when {@code jweMode == REQUIRED}
     * @param overrideSsl         SSLContext optional OIDC mTLS SSL context for JWKS fetch
     * @return OneIdVerifiedTokens verified immutable token claims
     */
    public OneIdVerifiedTokens validateTokenPair(
            OneIdRegistrationProfile profile,
            long profileGeneration,
            OneIdTokenExchangeClient.TokenExchangeResult exchangeResult,
            String expectedNonce,
            String authorizationCode,
            GatewayAudience gatewayAudience,
            Map<String, RSAPrivateKey> decryptionKeysByKid,
            SSLContext overrideSsl) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(exchangeResult, "exchangeResult");
        Objects.requireNonNull(gatewayAudience, "gatewayAudience");
        if (expectedNonce == null || expectedNonce.isBlank()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_NONCE_MISMATCH, "Expected nonce is missing");
        }

        Instant now = clock.instant();
        long skew = Math.min(profile.getClockSkewSeconds(), OneIdRegistrationProfile.MAX_CLOCK_SKEW_SECONDS);
        OneIdJwksCacheService.CacheKey jwksKey = new OneIdJwksCacheService.CacheKey(
                profileGeneration, profile.getIssuer(), profile.getJwksUrl());

        // 1. Enforce JWE envelope policy on id_token (no silent downgrade!) and preserve exact outer wire token.
        String outerWireIdToken = exchangeResult.rawIdToken();
        String innerIdTokenJws = unwrapIdTokenAccordingToJwePolicy(profile, outerWireIdToken, decryptionKeysByKid);

        // 2. Verify ID token JWS signature and strict JSON headers/payload.
        VerifiedJws idJws = verifyStrictRs256Jws(innerIdTokenJws, jwksKey, overrideSsl);
        JsonNode idHeader = idJws.header();
        JsonNode idClaims = idJws.claims();

        // Mutual token-type confusion guard: logout_token / access_token must never pass as id_token.
        String idTyp = optionalText(idHeader, "typ");
        if (idTyp != null) {
            String normalizedTyp = idTyp.toLowerCase(Locale.ROOT);
            if ("at+jwt".equals(normalizedTyp)
                    || "application/at+jwt".equals(normalizedTyp)
                    || "logout+jwt".equals(normalizedTyp)
                    || "application/logout+jwt".equals(normalizedTyp)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                        "Unexpected JOSE typ header on id_token");
            }
        }
        if (idClaims.has("events")) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "id_token must not contain backchannel logout 'events' claim");
        }

        // 3. Validate Ontario ID token claims.
        byte[] issuerBytes = validateExactIssuer(idClaims, profile.getIssuer());
        byte[] subjectBytes = validateExactSubject(idClaims);
        String subjectFingerprint = sha256Hex(subjectBytes);
        validateIdTokenAudience(idClaims, profile);
        validateMandatoryAzp(idClaims, profile.getClientId());
        String upstreamIdp = validateUpstreamIdp(idClaims, profile);
        TokenTimes idTimes = validateTokenTimes(idClaims, now, skew);

        String actualNonce = requireNonEmptyText(idClaims, "nonce",
                OneIdTokenValidationException.Reason.CLAIM_NONCE_MISMATCH);
        if (!OneIdExactBytes.constantTimeEquals(OneIdExactBytes.toUtf8Bytes(actualNonce), expectedNonce)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_NONCE_MISMATCH,
                    "ID token nonce did not match expected launch attempt nonce");
        }

        if (idClaims.has("at_hash") && !idClaims.get("at_hash").isNull()) {
            String atHash = requireNonEmptyText(idClaims, "at_hash",
                    OneIdTokenValidationException.Reason.CLAIM_HASH_MISMATCH);
            if (exchangeResult.rawAccessToken() == null || exchangeResult.rawAccessToken().isBlank()) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_HASH_MISMATCH,
                        "ID token carries at_hash but access_token is unavailable");
            }
            verifyLeftHalfSha256Hash(exchangeResult.rawAccessToken(), atHash, "at_hash");
        }
        if (idClaims.has("c_hash") && !idClaims.get("c_hash").isNull()) {
            String cHash = requireNonEmptyText(idClaims, "c_hash",
                    OneIdTokenValidationException.Reason.CLAIM_HASH_MISMATCH);
            if (authorizationCode == null || authorizationCode.isBlank()) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_HASH_MISMATCH,
                        "ID token carries c_hash but authorization code is unavailable");
            }
            verifyLeftHalfSha256Hash(authorizationCode, cHash, "c_hash");
        }

        byte[] sidBytes = optionalExactBytes(idClaims, "sid", MAX_EXACT_IDENTIFIER_BYTES);
        Instant brokerAuthTime = optionalEpochSeconds(idClaims, "auth_time");
        String acrValue = optionalText(idClaims, "acr");
        List<String> amrValues = extractStringList(idClaims, "amr");
        String rawServiceEntitlements = optionalText(idClaims, "serviceEntitlements");
        String brokerSelectedUao = optionalText(idClaims, "uao");
        // The token response's toolbar and authzid, plus the ID token's rid. Ontario Health's
        // documents put authzid in the token response; a claim of that name is accepted as well,
        // and only when the response had none.
        OneIdLaunchParameters launchParameters = exchangeResult.launchParameters()
                .withAuthzidIfAbsent(OneIdToolbarParser.cleanValue(optionalText(idClaims, "authzid")))
                .withRid(launchRid(idClaims));

        // 4. Validate access_token & DC_GR_10 atomic jti replay prevention.
        if (profile.getAccessTokenReplayMode() != OneIdAccessTokenReplayMode.JWT_JTI) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "Unsupported accessTokenReplayMode; JWT_JTI is mandatory");
        }

        VerifiedJws accessJws = verifyStrictRs256Jws(exchangeResult.rawAccessToken(), jwksKey, overrideSsl);
        JsonNode accessClaims = accessJws.claims();
        if (accessClaims.has("nonce") || accessClaims.has("events")) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "access_token must not carry id_token 'nonce' or logout_token 'events' claims");
        }

        byte[] accessIssuer = validateExactIssuer(accessClaims, profile.getIssuer());
        byte[] accessSub = validateExactSubject(accessClaims);
        if (!OneIdExactBytes.constantTimeEquals(accessIssuer, issuerBytes)
                || !OneIdExactBytes.constantTimeEquals(accessSub, subjectBytes)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_SUBJECT_INVALID,
                    "access_token iss/sub must match id_token iss/sub byte-for-byte");
        }
        validateAccessTokenAudience(accessClaims, profile, gatewayAudience);
        validateMandatoryAzp(accessClaims, profile.getClientId());
        TokenTimes accessTimes = validateTokenTimes(accessClaims, now, skew);
        // The organisation this access token was issued for. Read, never required here: a token
        // that names none still signs the user in, and the gateway is what refuses it (see
        // OneIdGrantEnforcementService#resolveGatewayGrant).
        String accessTokenUao = optionalText(accessClaims, "uao");
        // A claim that is there but is not a non-blank text (a list, a number, an empty string)
        // is kept apart from "no claim": the token states an organisation in a form that cannot
        // be relied on, so the ID token's claim must not stand in for it.
        JsonNode accessTokenUaoNode = accessClaims.get("uao");
        boolean accessTokenUaoUnreadable = accessTokenUao == null
                && accessTokenUaoNode != null && !accessTokenUaoNode.isNull();

        String accessJti = requireNonEmptyText(accessClaims, "jti",
                OneIdTokenValidationException.Reason.MALFORMED_TOKEN);
        byte[] jtiBytes = OneIdExactBytes.toUtf8Bytes(accessJti);
        if (jtiBytes.length > MAX_JTI_BYTES) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "access_token jti exceeds 255 UTF-8 byte limit");
        }
        boolean recorded = consumedTokenJtiDao.tryRecordConsumed(
                issuerBytes, "ACCESS", jtiBytes, now, accessTimes.exp().plusSeconds(skew));
        if (!recorded) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.ACCESS_TOKEN_REPLAY_DETECTED,
                    "DC_GR_10 replay violation: access_token jti was already consumed");
        }

        // 5. Dynamic Appendix E expiry calculation.
        Instant expiresInBound = now.plusSeconds(exchangeResult.expiresInSeconds());
        Instant maxLifetimeBound = now.plusSeconds(profile.getMaxGrantLifetimeSeconds());
        Instant brokerExpiresAt = minInstant(minInstant(idTimes.exp(), expiresInBound), maxLifetimeBound);
        Instant accessTokenExpiresAt = minInstant(accessTimes.exp(), expiresInBound);

        return new OneIdVerifiedTokens(
                issuerBytes,
                subjectBytes,
                subjectFingerprint,
                sidBytes,
                upstreamIdp,
                acrValue,
                amrValues,
                idTimes.iat(),
                brokerAuthTime,
                idTimes.exp(),
                accessTokenExpiresAt,
                brokerExpiresAt,
                accessJti,
                rawServiceEntitlements,
                brokerSelectedUao,
                outerWireIdToken,
                exchangeResult.rawAccessToken(),
                exchangeResult.rawRefreshToken(),
                exchangeResult.grantedScopes(),
                accessTokenUao,
                launchParameters,
                accessTokenUaoUnreadable);
    }

    /**
     * Performs inexpensive structural and JOSE header validation of a raw {@code logout_token}
     * before decrypting profile secrets or loading keystores from disk, rejecting malformed,
     * downgraded, or non-logout tokens without PKCS#12 or outbound JWKS work.
     *
     * @param profile        OneIdRegistrationProfile active registration profile
     * @param rawLogoutToken String raw {@code logout_token} parameter
     * @throws OneIdTokenValidationException if structure, JOSE headers, algorithm, or type fail
     */
    public static void preValidateLogoutTokenStructure(
            OneIdRegistrationProfile profile, String rawLogoutToken) {
        Objects.requireNonNull(profile, "profile");
        if (rawLogoutToken == null || rawLogoutToken.isBlank()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.LOGOUT_TOKEN_INVALID, "logout_token is blank");
        }
        String[] parts = rawLogoutToken.split("\\.", -1);
        if (profile.getJweMode() == OneIdJweMode.REQUIRED) {
            if (parts.length != 5) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWE_POLICY_VIOLATION,
                        "Profile requires encrypted 5-part JWE logout_token; plaintext JWS downgrade refused");
            }
            if (parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()
                    || parts[3].isEmpty() || parts[4].isEmpty()) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                        "Invalid 5-part JWE compact structure");
            }
            JsonNode headerJson = parseBase64UrlStrictJson(parts[0], "JWE header");
            rejectForbiddenJoseHeaders(headerJson);
            String alg = optionalText(headerJson, "alg");
            String enc = optionalText(headerJson, "enc");
            if (alg == null || !OneIdRegistrationProfile.APPROVED_JWE_ALGS.contains(alg)
                    || !profile.getAllowedJweAlgs().contains(alg)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.UNSUPPORTED_ALGORITHM,
                        "JWE alg is not permitted by registration profile");
            }
            if (enc == null || !OneIdRegistrationProfile.APPROVED_JWE_ENCS.contains(enc)
                    || !profile.getAllowedJweEncs().contains(enc)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.UNSUPPORTED_ALGORITHM,
                        "JWE enc is not permitted by registration profile");
            }
            String cty = optionalText(headerJson, "cty");
            if (cty == null || !"jwt".equals(cty.toLowerCase(Locale.ROOT))) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                        "Encrypted JWE header must declare cty=JWT for nested signed JWT");
            }
            return;
        }
        if (parts.length != 3) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWE_POLICY_VIOLATION,
                    "Profile specifies jweMode=NONE; unexpected non-3-part logout_token rejected");
        }
        if (parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "Invalid 3-part JWS compact structure");
        }
        JsonNode headerJson = parseBase64UrlStrictJson(parts[0], "JWS header");
        rejectForbiddenJoseHeaders(headerJson);
        String alg = optionalText(headerJson, "alg");
        if (!"RS256".equals(alg)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.UNSUPPORTED_ALGORITHM,
                    "Only RS256 JWS signatures are permitted");
        }
        String kid = optionalText(headerJson, "kid");
        if (kid == null || kid.isBlank()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "JWS header must contain non-empty kid");
        }
        String typ = optionalText(headerJson, "typ");
        if (typ == null) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "logout_token JOSE header must specify typ=logout+jwt");
        }
        String normalizedTyp = typ.toLowerCase(Locale.ROOT);
        if (!"logout+jwt".equals(normalizedTyp) && !"application/logout+jwt".equals(normalizedTyp)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "logout_token JOSE header typ must be logout+jwt");
        }
    }

    /**
     * Validates an inbound OIDC Back-Channel Logout 1.0 {@code logout_token} (JWE or JWS per profile),
     * enforcing JWE mode policy, mandatory {@code typ=logout+jwt}, forbidden {@code nonce},
     * and mandatory {@code events} backchannel-logout URI. Call {@link #consumeLogoutToken}
     * inside the revocation transaction before acting on the verified claims.
     *
     * @param profile             OneIdRegistrationProfile active registration profile
     * @param profileGeneration   long active profile generation
     * @param rawLogoutToken      String compact JWE or JWS {@code logout_token}
     * @param decryptionKeysByKid Map&lt;String, RSAPrivateKey&gt; optional decryption keys if JWE
     * @param overrideSsl         SSLContext optional OIDC mTLS SSL context
     * @return OneIdVerifiedLogoutToken validated logout token claims
     */
    public OneIdVerifiedLogoutToken verifyLogoutTokenClaims(
            OneIdRegistrationProfile profile,
            long profileGeneration,
            String rawLogoutToken,
            Map<String, RSAPrivateKey> decryptionKeysByKid,
            SSLContext overrideSsl) {
        Objects.requireNonNull(profile, "profile");
        if (rawLogoutToken == null || rawLogoutToken.isBlank()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.LOGOUT_TOKEN_INVALID, "logout_token is blank");
        }

        Instant now = clock.instant();
        long skew = Math.min(profile.getClockSkewSeconds(), OneIdRegistrationProfile.MAX_CLOCK_SKEW_SECONDS);
        OneIdJwksCacheService.CacheKey jwksKey = new OneIdJwksCacheService.CacheKey(
                profileGeneration, profile.getIssuer(), profile.getJwksUrl());

        String jwsCompact = unwrapTokenAccordingToJwePolicy(profile, rawLogoutToken, decryptionKeysByKid, "logout_token");

        VerifiedJws verified = verifyStrictRs256Jws(jwsCompact, jwksKey, overrideSsl);
        JsonNode logoutHeader = verified.header();
        String logoutTyp = optionalText(logoutHeader, "typ");
        if (logoutTyp == null) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "logout_token JOSE header must specify typ=logout+jwt");
        }
        String normalizedLogoutTyp = logoutTyp.toLowerCase(Locale.ROOT);
        if (!"logout+jwt".equals(normalizedLogoutTyp) && !"application/logout+jwt".equals(normalizedLogoutTyp)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "logout_token JOSE header typ must be logout+jwt");
        }

        JsonNode claims = verified.claims();

        if (claims.has("nonce")) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION,
                    "OIDC Back-Channel Logout token must not contain 'nonce'");
        }
        JsonNode events = claims.get("events");
        if (events == null || !events.isObject()
                || !events.has(BACKCHANNEL_LOGOUT_EVENT_URI)
                || !events.get(BACKCHANNEL_LOGOUT_EVENT_URI).isObject()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.LOGOUT_TOKEN_INVALID,
                    "logout_token missing mandatory backchannel-logout events object");
        }

        byte[] issuerBytes = validateExactIssuer(claims, profile.getIssuer());
        validateIdTokenAudience(claims, profile);
        TokenTimes times = validateTokenTimes(claims, now, skew);

        byte[] subjectBytes = optionalExactBytes(claims, "sub", MAX_EXACT_IDENTIFIER_BYTES);
        byte[] sidBytes = optionalExactBytes(claims, "sid", MAX_EXACT_IDENTIFIER_BYTES);
        if (subjectBytes == null && sidBytes == null) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.LOGOUT_TOKEN_INVALID,
                    "logout_token must contain at least one of 'sub' or 'sid'");
        }

        String jti = requireNonEmptyText(claims, "jti",
                OneIdTokenValidationException.Reason.LOGOUT_TOKEN_INVALID);
        byte[] jtiBytes = OneIdExactBytes.toUtf8Bytes(jti);
        if (jtiBytes.length > MAX_JTI_BYTES) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.LOGOUT_TOKEN_INVALID,
                    "logout_token jti exceeds 255 UTF-8 byte limit");
        }
        return new OneIdVerifiedLogoutToken(issuerBytes, subjectBytes, sidBytes, jti, times.iat(), times.exp());
    }

    /**
     * Claims the verified notice once, in the same transaction as the logout it records.
     * The receipt lasts through the same clock skew window used to verify the claims.
     */
    public void consumeLogoutToken(OneIdRegistrationProfile profile, OneIdVerifiedLogoutToken verified) {
        long skew = Math.min(profile.getClockSkewSeconds(), OneIdRegistrationProfile.MAX_CLOCK_SKEW_SECONDS);
        if (!consumedTokenJtiDao.tryRecordLogoutInTransaction(
                verified.issuerExact(), OneIdExactBytes.toUtf8Bytes(verified.jti()),
                clock.instant(), verified.expiresAt().plusSeconds(skew))) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.LOGOUT_TOKEN_REPLAY_DETECTED,
                    "logout_token jti replay detected");
        }
    }

    private String unwrapIdTokenAccordingToJwePolicy(
            OneIdRegistrationProfile profile,
            String rawIdToken,
            Map<String, RSAPrivateKey> decryptionKeysByKid) {
        return unwrapTokenAccordingToJwePolicy(profile, rawIdToken, decryptionKeysByKid, "id_token");
    }

    private String unwrapTokenAccordingToJwePolicy(
            OneIdRegistrationProfile profile,
            String rawToken,
            Map<String, RSAPrivateKey> decryptionKeysByKid,
            String tokenLabel) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN, tokenLabel + " is blank");
        }
        long dots = rawToken.chars().filter(ch -> ch == '.').count();
        if (profile.getJweMode() == OneIdJweMode.REQUIRED) {
            if (dots != 4) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWE_POLICY_VIOLATION,
                        "Profile requires encrypted 5-part JWE " + tokenLabel + "; plaintext JWS downgrade refused");
            }
            return decryptJweEnvelope(profile, rawToken, decryptionKeysByKid);
        }
        if (dots != 2) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWE_POLICY_VIOLATION,
                    "Profile specifies jweMode=NONE; unexpected non-3-part " + tokenLabel + " rejected");
        }
        return rawToken;
    }

    private String decryptJweEnvelope(
            OneIdRegistrationProfile profile,
            String jweCompact,
            Map<String, RSAPrivateKey> decryptionKeysByKid) {
        String[] parts = jweCompact.split("\\.", -1);
        if (parts.length != 5) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN, "Invalid 5-part JWE compact structure");
        }
        JsonNode headerJson = parseBase64UrlStrictJson(parts[0], "JWE header");
        rejectForbiddenJoseHeaders(headerJson);

        String alg = optionalText(headerJson, "alg");
        String enc = optionalText(headerJson, "enc");
        if (alg == null || !OneIdRegistrationProfile.APPROVED_JWE_ALGS.contains(alg)
                || !profile.getAllowedJweAlgs().contains(alg)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.UNSUPPORTED_ALGORITHM,
                    "JWE alg is not permitted by registration profile");
        }
        if (enc == null || !OneIdRegistrationProfile.APPROVED_JWE_ENCS.contains(enc)
                || !profile.getAllowedJweEncs().contains(enc)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.UNSUPPORTED_ALGORITHM,
                    "JWE enc is not permitted by registration profile");
        }
        String cty = optionalText(headerJson, "cty");
        if (cty == null || !"jwt".equals(cty.toLowerCase(Locale.ROOT))) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "Encrypted JWE header must declare cty=JWT for nested signed JWT");
        }
        if (decryptionKeysByKid == null || decryptionKeysByKid.isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWE_DECRYPTION_FAILED,
                    "No RSA decryption keys configured to open JWE envelope");
        }

        List<RSAPrivateKey> candidates = selectCandidateDecryptionKeys(
                profile, optionalText(headerJson, "kid"), decryptionKeysByKid);
        if (candidates.isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.JWE_DECRYPTION_FAILED,
                    "No registered active or overlap decryption key matches JWE kid");
        }

        JWEObject jweObject;
        try {
            jweObject = JWEObject.parse(jweCompact);
        } catch (ParseException e) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN, "Failed to parse JWE object", e);
        }

        for (RSAPrivateKey candidate : candidates) {
            try {
                jweObject.decrypt(new RSADecrypter(candidate));
                String inner = jweObject.getPayload().toString();
                if (inner == null || inner.chars().filter(ch -> ch == '.').count() != 2) {
                    throw new OneIdTokenValidationException(
                            OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                            "Decrypted JWE payload is not a compact 3-part signed JWS");
                }
                return inner;
            } catch (JOSEException ignored) {
                // Try next bounded overlap key if rotation overlap is active.
            }
        }
        throw new OneIdTokenValidationException(
                OneIdTokenValidationException.Reason.JWE_DECRYPTION_FAILED,
                "JWE decryption failed with all registered decryption keys");
    }

    private static List<RSAPrivateKey> selectCandidateDecryptionKeys(
            OneIdRegistrationProfile profile,
            String kid,
            Map<String, RSAPrivateKey> decryptionKeysByKid) {
        Set<String> allowedAliases = new LinkedHashSet<>();
        if (profile.getActiveDecryptionKeyAlias() != null && !profile.getActiveDecryptionKeyAlias().isBlank()) {
            allowedAliases.add(profile.getActiveDecryptionKeyAlias());
        }
        allowedAliases.addAll(profile.getPreviousDecryptionKeyAliases());

        List<RSAPrivateKey> candidates = new ArrayList<>();
        if (kid != null && allowedAliases.contains(kid) && decryptionKeysByKid.containsKey(kid)) {
            candidates.add(decryptionKeysByKid.get(kid));
            return candidates;
        }
        for (String alias : allowedAliases) {
            RSAPrivateKey key = decryptionKeysByKid.get(alias);
            if (key != null && !candidates.contains(key)) {
                candidates.add(key);
            }
        }
        return candidates;
    }

    private record VerifiedJws(JsonNode header, JsonNode claims) {
    }

    private VerifiedJws verifyStrictRs256Jws(
            String compactJws, OneIdJwksCacheService.CacheKey jwksKey, SSLContext overrideSsl) {
        if (compactJws == null || compactJws.isBlank()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN, "Compact JWS is blank");
        }
        String[] parts = compactJws.split("\\.", -1);
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "JWS must have exactly 3 non-empty Base64URL segments");
        }

        // Strict duplicate-key JSON parse BEFORE Nimbus parses header or payload!
        JsonNode headerJson = parseBase64UrlStrictJson(parts[0], "JWS header");
        JsonNode payloadJson = parseBase64UrlStrictJson(parts[1], "JWS payload");

        rejectForbiddenJoseHeaders(headerJson);

        String alg = optionalText(headerJson, "alg");
        if (!"RS256".equals(alg)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.UNSUPPORTED_ALGORITHM,
                    "Only RS256 JWS signatures are permitted");
        }
        String kid = optionalText(headerJson, "kid");
        if (kid == null) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.FORBIDDEN_JOSE_HEADER,
                    "JWS header is missing required 'kid'");
        }

        RSAPublicKey publicKey = jwksCacheService.resolveSigningKey(jwksKey, kid, overrideSsl)
                .orElseThrow(() -> new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE,
                        "No trusted RS256 broker JWK found for kid"));

        try {
            SignedJWT signedJwt = SignedJWT.parse(compactJws);
            if (!signedJwt.verify(new RSASSAVerifier(publicKey))) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.SIGNATURE_INVALID,
                        "RS256 JWS signature verification failed");
            }
        } catch (ParseException | JOSEException e) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.SIGNATURE_INVALID,
                    "JWS signature verification failed", e);
        }

        return new VerifiedJws(headerJson, payloadJson);
    }

    private static JsonNode parseBase64UrlStrictJson(String base64UrlSegment, String label) {
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(base64UrlSegment);
        } catch (IllegalArgumentException e) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    label + " is not valid Base64URL", e);
        }
        try {
            return OneIdStrictJsonReader.parseStrictObject(decoded, OneIdStrictJsonReader.MAX_OIDC_PAYLOAD_BYTES);
        } catch (IllegalArgumentException e) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.DUPLICATE_JSON_KEY,
                    label + " failed strict duplicate-key/UTF-8 JSON validation", e);
        }
    }

    private static void rejectForbiddenJoseHeaders(JsonNode header) {
        for (String forbidden : FORBIDDEN_JOSE_HEADERS) {
            if (header.has(forbidden)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.FORBIDDEN_JOSE_HEADER,
                        "Forbidden JOSE header parameter present: " + forbidden);
            }
        }
    }

    private static byte[] validateExactIssuer(JsonNode claims, String expectedIssuer) {
        String actual = requireNonEmptyText(claims, "iss",
                OneIdTokenValidationException.Reason.CLAIM_ISSUER_MISMATCH);
        byte[] actualBytes = OneIdExactBytes.toUtf8Bytes(actual);
        if (!OneIdExactBytes.constantTimeEquals(actualBytes, expectedIssuer)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_ISSUER_MISMATCH,
                    "Token iss claim does not match registered profile.issuer byte-for-byte");
        }
        return actualBytes;
    }

    private static byte[] validateExactSubject(JsonNode claims) {
        JsonNode subNode = claims.get("sub");
        if (subNode == null || !subNode.isTextual() || subNode.asText().isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_SUBJECT_INVALID,
                    "Token sub claim must be a non-empty string");
        }
        // Preserve exact case and trailing spaces (never trim or fold!).
        byte[] bytes = OneIdExactBytes.toUtf8Bytes(subNode.asText());
        if (bytes.length > MAX_EXACT_IDENTIFIER_BYTES) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_SUBJECT_INVALID,
                    "Token sub exceeds 512 UTF-8 bytes");
        }
        return bytes;
    }

    private static void validateIdTokenAudience(JsonNode claims, OneIdRegistrationProfile profile) {
        List<String> audiences = extractAudiences(claims);
        if (!audiences.contains(profile.getClientId())) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID,
                    "Token aud claim does not include registered clientId");
        }
        Set<String> allowed = trustedAudiences(profile);
        for (String aud : audiences) {
            if (!allowed.contains(aud)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID,
                        "Token aud claim contains untrusted audience outside clientId and allowedCoAudiences");
            }
        }
    }

    /**
     * Checks the audiences of an access token.
     *
     * <p>Every audience must be the client or a registered co-audience. The gateway is treated
     * by {@code gatewayAudience}: required on a token that was asked for as the gateway's, and
     * permitted, but not required, on the token of a request that asked for identity only.
     * CARLOS sends no {@code aud} parameter and Ontario Health's specification names the gateway
     * as the default audience, so an identity-only token may well name it, also at a clinic that
     * does not use the gateway. That token is never kept for use at the gateway.</p>
     */
    private static void validateAccessTokenAudience(
            JsonNode claims, OneIdRegistrationProfile profile, GatewayAudience gatewayAudience) {
        List<String> audiences = extractAudiences(claims);
        Set<String> allowed = trustedAudiences(profile);
        for (String aud : audiences) {
            if (!allowed.contains(aud)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID,
                        "access_token aud contains an audience outside clientId and allowedCoAudiences");
            }
        }
        if (gatewayAudience == GatewayAudience.REQUIRED
                && Collections.disjoint(audiences, OneIdEnvironment.gatewayNames(profile.getGatewayBaseOrigin()))) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID,
                    "a gateway token requires access_token aud to contain registered gatewayBaseOrigin");
        }
    }

    /**
     * The client, the registered co-audiences and the gateway of the profile. The gateway's names are
     * taken from its address, not from the co-audiences: an address changed or written differently
     * there would otherwise make every token of that gateway look like a stranger's.
     */
    private static Set<String> trustedAudiences(OneIdRegistrationProfile profile) {
        Set<String> trusted = new LinkedHashSet<>(profile.getAllowedCoAudiences());
        trusted.add(profile.getClientId());
        trusted.addAll(OneIdEnvironment.gatewayNames(profile.getGatewayBaseOrigin()));
        return trusted;
    }

    private static List<String> extractAudiences(JsonNode claims) {
        JsonNode audNode = claims.get("aud");
        if (audNode == null || audNode.isNull()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID, "Token missing aud claim");
        }
        List<String> audiences = new ArrayList<>();
        if (audNode.isTextual()) {
            if (!audNode.asText().isEmpty()) {
                audiences.add(audNode.asText());
            }
        } else if (audNode.isArray()) {
            for (JsonNode entry : audNode) {
                if (!entry.isTextual() || entry.asText().isEmpty()) {
                    throw new OneIdTokenValidationException(
                            OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID,
                            "Token aud array contains non-string or empty entry");
                }
                audiences.add(entry.asText());
            }
        } else {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID,
                    "Token aud claim must be string or string array");
        }
        if (audiences.isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID, "Token aud claim is empty");
        }
        return audiences;
    }

    private static void validateMandatoryAzp(JsonNode claims, String expectedClientId) {
        String azp = requireNonEmptyText(claims, "azp",
                OneIdTokenValidationException.Reason.CLAIM_AZP_MISMATCH);
        if (!OneIdExactBytes.constantTimeEquals(OneIdExactBytes.toUtf8Bytes(azp), expectedClientId)) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_AZP_MISMATCH,
                    "Token azp does not match registered clientId");
        }
    }

    private static final Set<String> CANONICAL_ONE_ID_IDP_VALUES = Set.of(
            "oneid", "one_id", "oneid_direct", "ontario_oneid", "urn:ontariohealth:oneid");

    private static String validateUpstreamIdp(JsonNode claims, OneIdRegistrationProfile profile) {
        String idp = requireNonEmptyText(claims, "idp",
                OneIdTokenValidationException.Reason.CLAIM_IDP_REJECTED);
        OneIdUpstreamIdpPolicy policy = profile.getUpstreamIdpPolicy();
        if (policy == OneIdUpstreamIdpPolicy.ONE_ID_ONLY) {
            String normalized = idp.trim().toLowerCase(Locale.ROOT);
            boolean allowedDirectOneId = CANONICAL_ONE_ID_IDP_VALUES.contains(normalized)
                    || idp.equals(profile.getIssuer());
            if (!allowedDirectOneId) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_IDP_REJECTED,
                        "Upstream IdP rejected by ONE_ID_ONLY policy");
            }
        } else if (policy == OneIdUpstreamIdpPolicy.ALLOWLISTED_IDPS) {
            if (!profile.getAllowedUpstreamIdps().contains(idp)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_IDP_REJECTED,
                        "Upstream IdP is not in profile allowedUpstreamIdps");
            }
        }
        return idp;
    }

    private record TokenTimes(Instant iat, Instant exp) {
    }

    private static TokenTimes validateTokenTimes(JsonNode claims, Instant now, long skewSeconds) {
        long iatSec = requireIntegralClaim(claims, "iat");
        long expSec = requireIntegralClaim(claims, "exp");
        if (expSec <= iatSec) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID, "Token exp must be after iat");
        }
        if (expSec - iatSec > MAX_TOKEN_LIFETIME_SECONDS) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID,
                    "Token lifetime exceeds maximum defensive bound");
        }
        Instant iat = Instant.ofEpochSecond(iatSec);
        Instant exp = Instant.ofEpochSecond(expSec);
        if (now.isAfter(exp.plusSeconds(skewSeconds))) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID, "Token is expired");
        }
        if (iat.isAfter(now.plusSeconds(skewSeconds))) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID, "Token iat is too far in the future");
        }
        Instant nbf = optionalEpochSeconds(claims, "nbf");
        if (nbf != null && nbf.isAfter(now.plusSeconds(skewSeconds))) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID, "Token is not yet valid (nbf)");
        }
        return new TokenTimes(iat, exp);
    }

    private static void verifyLeftHalfSha256Hash(String rawValue, String expectedHash, String claimName) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] fullDigest = md.digest(rawValue.getBytes(StandardCharsets.US_ASCII));
            byte[] leftHalf = Arrays.copyOf(fullDigest, fullDigest.length / 2);
            String computed = Base64.getUrlEncoder().withoutPadding().encodeToString(leftHalf);
            if (!OneIdExactBytes.constantTimeEquals(OneIdExactBytes.toUtf8Bytes(computed), expectedHash)) {
                throw new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.CLAIM_HASH_MISMATCH,
                        "Token " + claimName + " verification failed");
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static long requireIntegralClaim(JsonNode claims, String field) {
        JsonNode node = claims.get(field);
        if (node == null || !node.isIntegralNumber()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID,
                    "Token claim '" + field + "' must be an integer Unix timestamp");
        }
        return node.asLong();
    }

    private static Instant optionalEpochSeconds(JsonNode claims, String field) {
        JsonNode node = claims.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.CLAIM_TIME_INVALID,
                    "Token claim '" + field + "' must be an integer Unix timestamp");
        }
        return Instant.ofEpochSecond(node.asLong());
    }

    private static String requireNonEmptyText(
            JsonNode claims, String field, OneIdTokenValidationException.Reason reason) {
        JsonNode node = claims.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            throw new OneIdTokenValidationException(reason, "Token missing required non-blank claim: " + field);
        }
        return node.asText();
    }

    private static String optionalText(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child != null && child.isTextual() && !child.asText().isBlank() ? child.asText() : null;
    }

    private static byte[] optionalExactBytes(JsonNode claims, String field, int maxBytes) {
        JsonNode node = claims.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual() || node.asText().isEmpty()) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "Claim '" + field + "' must be a non-empty string when present");
        }
        byte[] bytes = OneIdExactBytes.toUtf8Bytes(node.asText());
        if (bytes.length > maxBytes) {
            throw new OneIdTokenValidationException(
                    OneIdTokenValidationException.Reason.MALFORMED_TOKEN,
                    "Claim '" + field + "' exceeds maximum byte limit");
        }
        return bytes;
    }

    private static List<String> extractStringList(JsonNode claims, String field) {
        JsonNode node = claims.get(field);
        if (node == null || node.isNull()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (node.isTextual() && !node.asText().isBlank()) {
            out.add(node.asText());
        } else if (node.isArray()) {
            for (JsonNode entry : node) {
                if (entry.isTextual() && !entry.asText().isBlank()) {
                    out.add(entry.asText());
                }
            }
        }
        return out;
    }

    /**
     * The ID token's {@code rid} values worth keeping for a provincial message: text without
     * control characters, each within {@link #MAX_LAUNCH_RID_CHARS}, and no more than
     * {@link #MAX_LAUNCH_RID_VALUES} of them, so the sealed launch context stays small.
     */
    private static List<String> launchRid(JsonNode idClaims) {
        List<String> kept = new ArrayList<>();
        for (String value : extractStringList(idClaims, "rid")) {
            String clean = OneIdToolbarParser.cleanValue(value);
            if (clean != null && clean.length() <= MAX_LAUNCH_RID_CHARS && kept.size() < MAX_LAUNCH_RID_VALUES) {
                kept.add(clean);
            }
        }
        return kept;
    }

    private static Instant minInstant(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    /**
     * Computes lowercase hex SHA-256 fingerprint of exact UTF-8 identifier bytes.
     *
     * @param input byte[] exact bytes
     * @return String 64-char lowercase hex SHA-256 digest
     */
    public static String sha256Hex(byte[] input) {
        try {
            return LOWER_HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
