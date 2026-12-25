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

import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient;
import org.springframework.transaction.annotation.Transactional;

import javax.net.ssl.SSLContext;
import java.security.interfaces.RSAPrivateKey;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Quarantines {@code {ONEID1}}-encrypted upstream tokens in {@code oneid_token_cleanup_queue} and
 * drives deterministic RFC 7009 revocation and OIDC §5.4.2 {@code id_token_hint} retention.
 *
 * <p>Key guarantees:</p>
 * <ul>
 *   <li>When {@code gatewayEnabled == false}, newly issued {@code access_token}s enter
 *       {@link #STATUS_PENDING_REVOKE} immediately (never retained for active API use).</li>
 *   <li>When {@code gatewayEnabled == true}, {@code access_token} enters
 *       {@link #STATUS_HELD_BY_ACTIVE_GRANT} and transitions atomically to
 *       {@link #STATUS_PENDING_REVOKE} on disconnect, unlink, logout, disablement, or 401; the
 *       clean-up cycle does the same for a grant that ran out.</li>
 *   <li>The clean-up cycle does not ask the broker about an {@code access_token} that has expired in
 *       the meantime: it erases it and sets {@link #STATUS_NONE}. A logout always asks, because the
 *       ONE ID specification wants the revocation call before the end-session call (section 4.5).</li>
 *   <li>Any unsolicited {@code refresh_token} ever returned by the broker is kept unusable,
 *       persisted encrypted, and immediately scheduled as {@link #STATUS_PENDING_REVOKE} per {@code DC_GR_14}.</li>
 *   <li>Exact outer wire {@code id_token} (JWE when encrypted, signed JWS otherwise) is retained
 *       encrypted through {@code grant.absolute_expires_at} for RP-initiated end-session logout.</li>
 *   <li>No database transaction is open while the broker is asked to revoke a token. Each answer is
 *       stored on its own, so a slow or unreachable broker holds no row lock that a password
 *       change, a login edit or a logout would have to wait for.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdTokenCleanupService {

    public static final String STATUS_HELD_BY_ACTIVE_GRANT = "HELD_BY_ACTIVE_GRANT";
    public static final String STATUS_PENDING_REVOKE = "PENDING_REVOKE";
    public static final String STATUS_ACKNOWLEDGED = "ACKNOWLEDGED";
    public static final String STATUS_NONE = "NONE";
    public static final String STATUS_EXHAUSTED = "EXHAUSTED";

    /** Maximum background revocation retry attempts. */
    public static final int MAX_REVOKE_ATTEMPTS = 8;

    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdEnvelopeCipher cipher;
    private final OneIdRevocationClient revocationClient;
    private final Clock clock;

    /**
     * Constructs the token cleanup quarantine service.
     *
     * @param cleanupQueueDao  OneIdTokenCleanupQueueDao cleanup queue DAO
     * @param cipher           OneIdEnvelopeCipher {@code {ONEID1}} contextual cipher
     * @param revocationClient OneIdRevocationClient RFC 7009 client
     * @param clock            Clock injectable UTC clock
     */
    public OneIdTokenCleanupService(
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdEnvelopeCipher cipher,
            OneIdRevocationClient revocationClient,
            Clock clock) {
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.revocationClient = Objects.requireNonNull(revocationClient, "revocationClient");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Persists a quarantine record for verified upstream tokens bound to the issuing profile's
     * pinned endpoints and signing key alias.
     *
     * @param deploymentId      String server-owned deployment id
     * @param grantId           Long optional associated {@code oneid_browser_grant.id} (null if rejected flow)
     * @param securityNo        Integer optional associated {@code security_no}
     * @param profileGeneration long issuing profile generation
     * @param profile           OneIdRegistrationProfile issuing registration profile
     * @param tokens            OneIdVerifiedTokens verified upstream tokens
     * @param holdForGateway    boolean true only when {@code gatewayEnabled == true} and grant is active
     * @param retainUntil       Instant retention ceiling (typically {@code grant.absolute_expires_at})
     * @return OneIdTokenCleanupQueue persisted cleanup row
     */
    @Transactional
    public OneIdTokenCleanupQueue quarantineTokens(
            String deploymentId,
            Long grantId,
            Integer securityNo,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            OneIdVerifiedTokens tokens,
            boolean holdForGateway,
            Instant retainUntil) {
        return quarantineInternal(
                deploymentId,
                grantId,
                securityNo,
                profileGeneration,
                profile,
                tokens.rawAccessToken(),
                tokens.unsolicitedRefreshToken(),
                tokens.exactOuterWireIdToken(),
                holdForGateway,
                retainUntil);
    }

    /**
     * Quarantines raw access and/or unsolicited refresh tokens returned by a rejected broker token
     * response (never bound to a grant and always immediately scheduled as {@link #STATUS_PENDING_REVOKE}
     * per {@code DC_GR_14}).
     *
     * @param deploymentId      String server-owned deployment id
     * @param securityNo        Integer optional associated {@code security_no}
     * @param profileGeneration long issuing profile generation
     * @param profile           OneIdRegistrationProfile issuing registration profile
     * @param rawAccessToken    String optional raw access token to revoke
     * @param rawRefreshToken   String optional unsolicited refresh token to revoke
     * @param retainUntil       Instant retention ceiling
     * @return OneIdTokenCleanupQueue persisted cleanup row
     */
    @Transactional
    public OneIdTokenCleanupQueue quarantineRejectedRawTokens(
            String deploymentId,
            Integer securityNo,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            String rawAccessToken,
            String rawRefreshToken,
            Instant retainUntil) {
        return quarantineInternal(
                deploymentId,
                null,
                securityNo,
                profileGeneration,
                profile,
                rawAccessToken,
                rawRefreshToken,
                null,
                false,
                retainUntil);
    }

    private OneIdTokenCleanupQueue quarantineInternal(
            String deploymentId,
            Long grantId,
            Integer securityNo,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            String rawAccessToken,
            String unsolicitedRefreshToken,
            String exactOuterWireIdToken,
            boolean holdForGateway,
            Instant retainUntil) {
        Instant now = clock.instant();
        OneIdTokenCleanupQueue row = new OneIdTokenCleanupQueue();
        row.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
        row.setGrantId(grantId);
        row.setSecurityNo(securityNo);
        row.setProfileGeneration(profileGeneration);
        row.setRevocationUrl(profile.getRevocationUrl());
        row.setEndSessionUrl(profile.getEndSessionUrl());
        row.setClientId(profile.getClientId());
        row.setRevocationAssertionAudience(profile.getRevocationAssertionAudience());
        row.setSigningKeyAlias(profile.getActiveSigningKeyAlias());

        boolean hasAccess = rawAccessToken != null && !rawAccessToken.isBlank();
        boolean hasRefresh = unsolicitedRefreshToken != null && !unsolicitedRefreshToken.isBlank();
        boolean hasIdHint = exactOuterWireIdToken != null && !exactOuterWireIdToken.isBlank();

        row.setAccessTokenStatus(hasAccess
                ? (holdForGateway ? STATUS_HELD_BY_ACTIVE_GRANT : STATUS_PENDING_REVOKE)
                : STATUS_NONE);
        row.setRefreshTokenStatus(hasRefresh ? STATUS_PENDING_REVOKE : STATUS_NONE);
        row.setAttemptCount(0);
        row.setNextRetryAt(
                STATUS_PENDING_REVOKE.equals(row.getAccessTokenStatus())
                        || STATUS_PENDING_REVOKE.equals(row.getRefreshTokenStatus())
                        ? now : null);
        row.setRetainUntil(retainUntil != null ? retainUntil : now.plus(Duration.ofHours(1)));
        row.setCreatedAt(now);
        row.setUpdatedAt(now);

        // Orphan rows (grantId == null) must obtain their database-assigned row ID before sealing
        // so that seal() and open() derive the exact same authenticated context ("orphan:" + row.getId()).
        if (grantId == null) {
            cleanupQueueDao.persist(row);
            cleanupQueueDao.flush();
        }
        String scopeKey = scopeKeyFor(row);

        if (hasAccess) {
            row.setEncryptedAccessToken(cipher.seal(
                    tokenContext(deploymentId, scopeKey, "encrypted_access_token", "cleanup_access_token"),
                    rawAccessToken));
        }
        // Unsolicited refresh_token is ALWAYS persisted encrypted and scheduled immediately for revocation (DC_GR_14).
        if (hasRefresh) {
            row.setEncryptedRefreshToken(cipher.seal(
                    tokenContext(deploymentId, scopeKey, "encrypted_refresh_token", "cleanup_refresh_token"),
                    unsolicitedRefreshToken));
        }
        if (hasIdHint) {
            row.setEncryptedIdTokenHint(cipher.seal(
                    tokenContext(deploymentId, scopeKey, "encrypted_id_token_hint", "cleanup_id_token_hint"),
                    exactOuterWireIdToken));
        }

        if (grantId == null) {
            cleanupQueueDao.merge(row);
        } else {
            cleanupQueueDao.persist(row);
        }
        return row;
    }

    /**
     * Decrypts the exact outer wire {@code id_token_hint} for RP-initiated logout when retained.
     *
     * @param row OneIdTokenCleanupQueue cleanup row associated with a grant
     * @return Optional&lt;String&gt; exact outer wire {@code id_token}
     */
    public Optional<String> decryptIdTokenHint(OneIdTokenCleanupQueue row) {
        if (row == null || row.getEncryptedIdTokenHint() == null || row.getEncryptedIdTokenHint().isBlank()) {
            return Optional.empty();
        }
        String deploymentId = OneIdExactBytes.fromUtf8Bytes(row.getDeploymentId());
        String scopeKey = scopeKeyFor(row);
        return Optional.of(cipher.open(
                tokenContext(deploymentId, scopeKey, "encrypted_id_token_hint", "cleanup_id_token_hint"),
                row.getEncryptedIdTokenHint()));
    }

    /**
     * Releases a held grant's access token for immediate revocation and attempts bounded synchronous
     * RFC 7009 revocation (typically 3s during interactive logout). Not transactional on purpose
     * (see the class comment); call it outside a transaction.
     *
     * @param grantId            Long grant id being disconnected/logged out
     * @param signingKeyResolver Function&lt;String, RSAPrivateKey&gt; lookup for the row's signing key alias
     * @param timeout            Duration bounded revocation timeout
     * @param overrideSsl        SSLContext optional OIDC mTLS SSL context
     * @return OneIdRevocationClient.RevocationOutcome outcome for logout status display
     */
    public OneIdRevocationClient.RevocationOutcome revokeGrantTokensNow(
            Long grantId,
            Function<String, RSAPrivateKey> signingKeyResolver,
            Duration timeout,
            SSLContext overrideSsl) {
        Instant now = clock.instant();
        cleanupQueueDao.transitionHeldToPendingByGrantId(grantId, now);
        Optional<OneIdTokenCleanupQueue> maybeRow = cleanupQueueDao.findByGrantId(grantId);
        if (maybeRow.isEmpty()) {
            return OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED;
        }
        return attemptRowRevocation(maybeRow.get(), signingKeyResolver, timeout, overrideSsl, now);
    }

    /**
     * Drains up to {@code batchLimit} pending revocations in background cleanup cycles. An access
     * token that has expired is erased instead of revoked. Not transactional on purpose (see the
     * class comment); call it outside a transaction.
     *
     * @param signingKeyResolver Function&lt;String, RSAPrivateKey&gt; alias-to-key lookup
     * @param batchLimit         int maximum rows to process
     * @param overrideSsl        SSLContext optional OIDC mTLS SSL context
     * @return int number of rows that need no more revocation after this cycle
     */
    public int processDueRevocations(
            Function<String, RSAPrivateKey> signingKeyResolver,
            int batchLimit,
            SSLContext overrideSsl) {
        Instant now = clock.instant();
        List<OneIdTokenCleanupQueue> due = cleanupQueueDao.findDueForRevocation(now, Math.max(1, batchLimit));
        int acknowledged = 0;
        for (OneIdTokenCleanupQueue row : due) {
            finishExpiredAccessToken(row, now);
            OneIdRevocationClient.RevocationOutcome outcome = attemptRowRevocation(
                    row, signingKeyResolver, OneIdRevocationClient.BACKGROUND_RETRY_TIMEOUT, overrideSsl, now);
            if (outcome == OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED) {
                acknowledged++;
            }
        }
        return acknowledged;
    }

    private void finishExpiredAccessToken(OneIdTokenCleanupQueue row, Instant now) {
        if (!STATUS_PENDING_REVOKE.equals(row.getAccessTokenStatus())
                || row.getEncryptedAccessToken() == null
                || !accessTokenHasExpired(row, now)) {
            return;
        }
        // The retry time belongs to both tokens of the row: a refresh token may still wait for it.
        Instant nextRetry = STATUS_PENDING_REVOKE.equals(row.getRefreshTokenStatus()) ? row.getNextRetryAt() : null;
        row.setAccessTokenStatus(STATUS_NONE);
        row.setEncryptedAccessToken(null);
        row.setNextRetryAt(nextRetry);
        row.setUpdatedAt(now);
        cleanupQueueDao.updateAccessTokenOutcomeConditionally(
                row.getId(), STATUS_PENDING_REVOKE, STATUS_NONE, row.getAttemptCount(), nextRetry, now);
    }

    /**
     * Reads the end of the stored access token from the token itself, the only place that has it
     * once the grant is gone. A token that cannot be read counts as valid, so ONE ID is asked.
     */
    private boolean accessTokenHasExpired(OneIdTokenCleanupQueue row, Instant now) {
        try {
            Date expiry = SignedJWT.parse(openAccessToken(row)).getJWTClaimsSet().getExpirationTime();
            return expiry != null && expiry.toInstant()
                    .plusSeconds(OneIdRegistrationProfile.MAX_CLOCK_SKEW_SECONDS).isBefore(now);
        } catch (ParseException | RuntimeException unreadable) {
            return false;
        }
    }

    private String openAccessToken(OneIdTokenCleanupQueue row) {
        return cipher.open(
                tokenContext(OneIdExactBytes.fromUtf8Bytes(row.getDeploymentId()), scopeKeyFor(row),
                        "encrypted_access_token", "cleanup_access_token"),
                row.getEncryptedAccessToken());
    }

    private OneIdRevocationClient.RevocationOutcome attemptRowRevocation(
            OneIdTokenCleanupQueue row,
            Function<String, RSAPrivateKey> signingKeyResolver,
            Duration timeout,
            SSLContext overrideSsl,
            Instant now) {
        boolean accessPending = STATUS_PENDING_REVOKE.equals(row.getAccessTokenStatus())
                && row.getEncryptedAccessToken() != null;
        boolean refreshPending = STATUS_PENDING_REVOKE.equals(row.getRefreshTokenStatus())
                && row.getEncryptedRefreshToken() != null;

        if (!accessPending && !refreshPending) {
            if (STATUS_EXHAUSTED.equals(row.getAccessTokenStatus())
                    || STATUS_EXHAUSTED.equals(row.getRefreshTokenStatus())) {
                return OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE;
            }
            return OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED;
        }

        RSAPrivateKey signingKey;
        try {
            signingKey = signingKeyResolver.apply(row.getSigningKeyAlias());
        } catch (RuntimeException ex) {
            recordFailureOutcome(row, accessPending, refreshPending, false, now);
            return OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED;
        }
        if (signingKey == null) {
            recordFailureOutcome(row, accessPending, refreshPending, false, now);
            return OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED;
        }

        String deploymentId = OneIdExactBytes.fromUtf8Bytes(row.getDeploymentId());
        String scopeKey = scopeKeyFor(row);

        OneIdRevocationClient.RevocationOutcome accessOutcome = null;
        if (accessPending) {
            try {
                String rawAccess = openAccessToken(row);
                accessOutcome = revocationClient.revokeToken(
                        row.getRevocationUrl(),
                        row.getClientId(),
                        row.getRevocationAssertionAudience(),
                        row.getSigningKeyAlias(),
                        signingKey,
                        rawAccess,
                        "access_token",
                        timeout,
                        overrideSsl);
            } catch (RuntimeException ex) {
                accessOutcome = OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED;
            }
        }

        OneIdRevocationClient.RevocationOutcome refreshOutcome = null;
        if (refreshPending) {
            try {
                String rawRefresh = cipher.open(
                        tokenContext(deploymentId, scopeKey, "encrypted_refresh_token", "cleanup_refresh_token"),
                        row.getEncryptedRefreshToken());
                refreshOutcome = revocationClient.revokeToken(
                        row.getRevocationUrl(),
                        row.getClientId(),
                        row.getRevocationAssertionAudience(),
                        row.getSigningKeyAlias(),
                        signingKey,
                        rawRefresh,
                        "refresh_token",
                        timeout,
                        overrideSsl);
            } catch (RuntimeException ex) {
                refreshOutcome = OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED;
            }
        }

        boolean anyTransientRetry = accessOutcome == OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED
                || refreshOutcome == OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED;
        boolean anyPermanentFailure = accessOutcome == OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE
                || refreshOutcome == OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE;

        int nextAttempts = (anyTransientRetry || anyPermanentFailure)
                ? row.getAttemptCount() + 1 : row.getAttemptCount();
        Instant nextRetry = (anyTransientRetry && nextAttempts < MAX_REVOKE_ATTEMPTS)
                ? now.plusSeconds(30L * (1L << Math.min(nextAttempts - 1, 6)))
                : null;

        // Apply column-scoped conditional updates so background runs NEVER clobber a concurrent
        // HELD_BY_ACTIVE_GRANT -> PENDING_REVOKE transition on the untouched token column.
        if (accessOutcome != null) {
            String newAccessStatus = resolveNewStatus(accessOutcome, nextAttempts);
            Instant accessRetryAt = STATUS_PENDING_REVOKE.equals(newAccessStatus) ? nextRetry : null;
            row.setAccessTokenStatus(newAccessStatus);
            if (STATUS_ACKNOWLEDGED.equals(newAccessStatus)) {
                row.setEncryptedAccessToken(null);
            }
            row.setAttemptCount(nextAttempts);
            row.setNextRetryAt(nextRetry);
            row.setUpdatedAt(now);
            cleanupQueueDao.updateAccessTokenOutcomeConditionally(
                    row.getId(), STATUS_PENDING_REVOKE, newAccessStatus, nextAttempts, accessRetryAt, now);
        }

        if (refreshOutcome != null) {
            String newRefreshStatus = resolveNewStatus(refreshOutcome, nextAttempts);
            Instant refreshRetryAt = STATUS_PENDING_REVOKE.equals(newRefreshStatus) ? nextRetry : null;
            row.setRefreshTokenStatus(newRefreshStatus);
            if (STATUS_ACKNOWLEDGED.equals(newRefreshStatus)) {
                row.setEncryptedRefreshToken(null);
            }
            row.setAttemptCount(nextAttempts);
            row.setNextRetryAt(nextRetry);
            row.setUpdatedAt(now);
            cleanupQueueDao.updateRefreshTokenOutcomeConditionally(
                    row.getId(), STATUS_PENDING_REVOKE, newRefreshStatus, nextAttempts, refreshRetryAt, now);
        }

        if (anyTransientRetry) {
            return nextAttempts >= MAX_REVOKE_ATTEMPTS
                    ? OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE
                    : OneIdRevocationClient.RevocationOutcome.RETRY_SCHEDULED;
        }
        if (anyPermanentFailure
                || STATUS_EXHAUSTED.equals(row.getAccessTokenStatus())
                || STATUS_EXHAUSTED.equals(row.getRefreshTokenStatus())) {
            return OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE;
        }
        return OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED;
    }

    private void recordFailureOutcome(
            OneIdTokenCleanupQueue row,
            boolean accessPending,
            boolean refreshPending,
            boolean permanent,
            Instant now) {
        int attempts = row.getAttemptCount() + 1;
        boolean exhausted = permanent || attempts >= MAX_REVOKE_ATTEMPTS;
        String newStatus = exhausted ? STATUS_EXHAUSTED : STATUS_PENDING_REVOKE;
        Instant nextRetry = exhausted ? null : now.plusSeconds(30L * (1L << Math.min(attempts - 1, 6)));
        row.setAttemptCount(attempts);
        row.setNextRetryAt(nextRetry);
        row.setUpdatedAt(now);
        if (accessPending) {
            row.setAccessTokenStatus(newStatus);
            cleanupQueueDao.updateAccessTokenOutcomeConditionally(
                    row.getId(), STATUS_PENDING_REVOKE, newStatus, attempts, nextRetry, now);
        }
        if (refreshPending) {
            row.setRefreshTokenStatus(newStatus);
            cleanupQueueDao.updateRefreshTokenOutcomeConditionally(
                    row.getId(), STATUS_PENDING_REVOKE, newStatus, attempts, nextRetry, now);
        }
    }

    private static String resolveNewStatus(OneIdRevocationClient.RevocationOutcome outcome, int nextAttempts) {
        if (outcome == OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED) {
            return STATUS_ACKNOWLEDGED;
        }
        if (outcome == OneIdRevocationClient.RevocationOutcome.PERMANENT_FAILURE
                || nextAttempts >= MAX_REVOKE_ATTEMPTS) {
            return STATUS_EXHAUSTED;
        }
        return STATUS_PENDING_REVOKE;
    }

    private static String scopeKeyFor(OneIdTokenCleanupQueue row) {
        return row.getGrantId() != null ? "grant:" + row.getGrantId() : "orphan:" + row.getId();
    }

    private static OneIdCryptoContext tokenContext(
            String deploymentId, String scopeKey, String fieldName, String purpose) {
        return new OneIdCryptoContext(deploymentId, "oneid_token_cleanup_queue", scopeKey, fieldName, purpose);
    }
}
