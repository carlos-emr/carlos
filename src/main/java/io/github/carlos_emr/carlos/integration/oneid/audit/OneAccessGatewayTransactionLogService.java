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
package io.github.carlos_emr.carlos.integration.oneid.audit;

import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdGatewayTransactionLogDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Independent-transaction ({@link Propagation#REQUIRES_NEW}) audit persistence and {@code 401}
 * grant-token invalidation collaborator for {@link io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient}.
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li>Every gateway call start and completion commits in its own {@code REQUIRES_NEW} transaction
 *       so failed, {@code 401}, {@code 500}, or timed-out calls retain their Ontario Health
 *       diagnostic trail ({@code X-Request-Id}, {@code X-Correlation-Id}, {@code X-GtwyTxId},
 *       {@code X-LobTxId}) even when the calling clinical transaction rolls back (§9.3).</li>
 *   <li>All URL query strings and fragments are unconditionally stripped from {@code endpoint_path}
 *       before persistence so FHIR search parameters (such as patient HINs or birthdates) never
 *       enter {@code oneid_gateway_transaction_log}.</li>
 *   <li>Request/response bodies, FHIR {@code OperationOutcome.issue.diagnostics}, bearer tokens,
 *       and {@code X-Gtwy-Client-Secret} are never persisted.</li>
 *   <li>On HTTP {@code 401}, clears {@code oneid_browser_grant.encrypted_access_token} and
 *       transitions {@code oneid_token_cleanup_queue} from {@code HELD_BY_ACTIVE_GRANT} to
 *       {@code PENDING_REVOKE} in an independent committed transaction ({@code DC_GR_10}).</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneAccessGatewayTransactionLogService {

    /** Initial outcome category persisted prior to opening the outbound HTTPS connection. */
    public static final String OUTCOME_IN_FLIGHT = "IN_FLIGHT";

    private static final Pattern SAFE_FHIR_CODE = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    private static final Pattern SAFE_OPERATION_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9._-]{0,63}$");
    private static final Pattern EMBEDDED_ID_DIGITS = Pattern.compile(".*\\d{4,}.*");
    private static final Pattern API_VERSION_SEGMENT = Pattern.compile("^(?:v\\d+(?:\\.\\d+)*|r\\d+)$");
    private static final Pattern IDENTIFIER_SEGMENT = Pattern.compile(
            "^(?:\\d+|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|(?=.*\\d)[A-Za-z0-9._:-]{6,})$");

    private final OneIdGatewayTransactionLogDao transactionLogDao;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;

    /**
     * Constructs the independent-transaction gateway audit &amp; 401 invalidation service.
     *
     * @param transactionLogDao OneIdGatewayTransactionLogDao gateway transaction log DAO
     * @param browserGrantDao   OneIdBrowserGrantDao browser grant DAO for 401 token invalidation
     * @param cleanupQueueDao   OneIdTokenCleanupQueueDao token cleanup queue DAO for 401 revocation transition
     */
    public OneAccessGatewayTransactionLogService(
            OneIdGatewayTransactionLogDao transactionLogDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao) {
        this.transactionLogDao = Objects.requireNonNull(transactionLogDao, "transactionLogDao");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.cleanupQueueDao = Objects.requireNonNull(cleanupQueueDao, "cleanupQueueDao");
    }

    /**
     * Strips query strings, fragments, and control characters from a candidate path and enforces
     * the 512-character database column bound.
     *
     * @param rawPath String candidate endpoint path (possibly containing {@code ?query} or {@code #frag})
     * @return String query-free, fragment-free, control-char-free path (&lt;= 512 chars)
     */
    public static String stripQueryAndFragment(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return "/";
        }
        String clean = rawPath.trim();
        int qIdx = clean.indexOf('?');
        if (qIdx >= 0) {
            clean = clean.substring(0, qIdx);
        }
        int fIdx = clean.indexOf('#');
        if (fIdx >= 0) {
            clean = clean.substring(0, fIdx);
        }
        clean = clean.replace("\r", "").replace("\n", "");
        if (clean.isEmpty()) {
            return "/";
        }
        return clean.length() <= 512 ? clean : clean.substring(0, 512);
    }

    /**
     * Sanitizes a gateway endpoint path for durable audit storage by stripping query strings,
     * fragments, and control characters AND replacing embedded patient/resource identifier path
     * segments (numeric IDs, UUIDs, or digit-bearing identifier tokens other than API versions like
     * {@code v1}/{@code r4}) with {@code {id}}.
     *
     * @param rawPath String candidate endpoint path
     * @return String PHI-free structural audit path (&lt;= 512 chars)
     */
    public static String sanitizeAuditEndpointPath(String rawPath) {
        String stripped = stripQueryAndFragment(rawPath);
        if ("/".equals(stripped)) {
            return "/";
        }
        String[] segments = stripped.split("/", -1);
        StringBuilder out = new StringBuilder(stripped.length());
        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i];
            if (i > 0) {
                out.append('/');
            }
            if (seg.isEmpty()) {
                continue;
            }
            String lower = seg.toLowerCase(java.util.Locale.ROOT);
            if (!API_VERSION_SEGMENT.matcher(lower).matches() && IDENTIFIER_SEGMENT.matcher(seg).matches()) {
                out.append("{id}");
            } else {
                out.append(seg);
            }
        }
        String result = out.length() == 0 ? "/" : out.toString();
        return result.length() <= 512 ? result : result.substring(0, 512);
    }

    /**
     * Validates a structural logical operation name so caller-supplied free text or patient
     * identifiers cannot enter {@code oneid_gateway_transaction_log.operation_name}.
     *
     * @param rawOp String candidate operation name
     * @return String validated structural operation name or {@code "UNKNOWN_OPERATION"}
     */
    public static String sanitizeOperationName(String rawOp) {
        if (rawOp == null) {
            return "UNKNOWN_OPERATION";
        }
        String trimmed = rawOp.trim();
        if (!SAFE_OPERATION_NAME.matcher(trimmed).matches() || EMBEDDED_ID_DIGITS.matcher(trimmed).matches()) {
            return "UNKNOWN_OPERATION";
        }
        return trimmed;
    }

    /**
     * Sanitizes a structural FHIR {@code OperationOutcome.issue.code} value (never free text).
     *
     * @param rawCode String candidate FHIR issue code
     * @return String validated issue code or {@code null} if invalid/blank
     */
    public static String sanitizeFhirIssueCode(String rawCode) {
        if (rawCode == null) {
            return null;
        }
        String trimmed = rawCode.trim();
        return SAFE_FHIR_CODE.matcher(trimmed).matches() ? trimmed : null;
    }

    /**
     * Persists a new {@code IN_FLIGHT} transaction row in an independent {@code REQUIRES_NEW}
     * transaction immediately before opening the outbound gateway HTTPS connection.
     *
     * @param deploymentId          String server-owned deployment id
     * @param profileGeneration     long active profile generation
     * @param securityNo            Integer initiating CARLOS security number
     * @param initiatingProviderNo  String initiating CARLOS provider number
     * @param grantId               Long active ONE ID browser grant id
     * @param selectedUaoUpi        String bound UAO UPI (nullable)
     * @param demographicNo         Integer optional positive numeric demographic surrogate key (never HIN/name/DOB)
     * @param serviceCode           String gateway service code (e.g., {@code DHIR})
     * @param operationName         String structural logical operation name
     * @param httpMethod            String HTTP method
     * @param endpointOrigin        String pinned canonical gateway HTTPS origin
     * @param rawEndpointPath       String relative path (query/fragment stripped and ID segments redacted)
     * @param tokenSecondsRemaining Long remaining lifetime on bearer token (nullable)
     * @param clientXRequestId      String client-generated UUID v4 {@code X-Request-Id}
     * @param supportRef            String operator support reference
     * @param startedAt             Instant UTC call start timestamp
     * @return OneIdGatewayTransactionLog persisted row
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OneIdGatewayTransactionLog recordStart(
            String deploymentId,
            long profileGeneration,
            Integer securityNo,
            String initiatingProviderNo,
            Long grantId,
            String selectedUaoUpi,
            Integer demographicNo,
            String serviceCode,
            String operationName,
            String httpMethod,
            String endpointOrigin,
            String rawEndpointPath,
            Long tokenSecondsRemaining,
            String clientXRequestId,
            String supportRef,
            Instant startedAt) {
        OneIdGatewayTransactionLog row = new OneIdGatewayTransactionLog();
        row.setStartedAt(startedAt);
        row.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
        row.setProfileGeneration(profileGeneration);
        row.setSecurityNo(securityNo);
        row.setInitiatingProviderNo(truncate(initiatingProviderNo, 6));
        row.setGrantId(grantId);
        row.setSelectedUaoUpi(truncateNullable(selectedUaoUpi, 128));
        row.setDemographicNo(demographicNo != null && demographicNo > 0 ? demographicNo : null);
        row.setServiceCode(truncate(serviceCode, 32));
        row.setOperationName(sanitizeOperationName(operationName));
        row.setHttpMethod(truncate(httpMethod, 16));
        row.setEndpointOrigin(truncate(endpointOrigin, 255));
        row.setEndpointPath(sanitizeAuditEndpointPath(rawEndpointPath));
        row.setOutcomeCategory(OUTCOME_IN_FLIGHT);
        row.setTokenSecondsRemaining(tokenSecondsRemaining);
        row.setXRequestId(truncate(clientXRequestId, 64));
        row.setSupportRef(truncate(supportRef, 64));
        transactionLogDao.persist(row);
        return row;
    }

    /**
     * Completes an existing gateway transaction audit row in an independent {@code REQUIRES_NEW}
     * transaction with HTTP status, categorized outcome, and Ontario Health correlation headers,
     * preserving the client-generated {@code X-Request-Id} originally stored by {@link #recordStart}.
     *
     * @param row               OneIdGatewayTransactionLog row returned by {@link #recordStart}
     * @param completedAt       Instant UTC completion timestamp
     * @param durationMs        long elapsed milliseconds
     * @param httpStatus        Integer HTTP response status (nullable on timeout/transport error)
     * @param outcomeCategory   String categorized outcome name
     * @param gatewayXRequestId String optional inbound {@code X-Request-Id} from gateway
     * @param xCorrelationId    String optional inbound {@code X-Correlation-Id} echoed by gateway
     * @param xGtwyTxId         String optional inbound {@code X-GtwyTxId}
     * @param xLobTxId          String optional inbound {@code X-LobTxId}
     * @param fhirIssueCode     String optional validated structural {@code OperationOutcome.issue.code}
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordCompletion(
            OneIdGatewayTransactionLog row,
            Instant completedAt,
            long durationMs,
            Integer httpStatus,
            String outcomeCategory,
            String gatewayXRequestId,
            String xCorrelationId,
            String xGtwyTxId,
            String xLobTxId,
            String fhirIssueCode) {
        if (row == null) {
            return;
        }
        OneIdGatewayTransactionLog target = row.getId() != null
                ? transactionLogDao.find(row.getId())
                : null;
        if (target == null) {
            target = row;
        }
        target.setCompletedAt(completedAt);
        target.setDurationMs(Math.max(0L, durationMs));
        target.setHttpStatus(httpStatus);
        target.setOutcomeCategory(truncate(outcomeCategory, 32));
        // Preserve the client-generated X-Request-Id stored by recordStart; capture gateway correlation separately.
        if (xCorrelationId != null && !xCorrelationId.isBlank()) {
            target.setXCorrelationId(truncate(sanitizeHeaderId(xCorrelationId), 64));
        } else if (gatewayXRequestId != null && !gatewayXRequestId.isBlank()) {
            target.setXCorrelationId(truncate(sanitizeHeaderId(gatewayXRequestId), 64));
        }
        if (xGtwyTxId != null && !xGtwyTxId.isBlank()) {
            target.setXGtwyTxId(truncate(sanitizeHeaderId(xGtwyTxId), 128));
        }
        if (xLobTxId != null && !xLobTxId.isBlank()) {
            target.setXLobTxId(truncate(sanitizeHeaderId(xLobTxId), 128));
        }
        target.setFhirIssueCode(sanitizeFhirIssueCode(fhirIssueCode));
        transactionLogDao.merge(target);
    }

    /**
     * Immediately invalidates a grant's stored gateway access token upon HTTP {@code 401} from
     * Ontario Health using a conditional token-only atomic update (never overwriting concurrent
     * logout revocation status) and transitions {@code oneid_token_cleanup_queue} from
     * {@code HELD_BY_ACTIVE_GRANT} to {@code PENDING_REVOKE} ({@code DC_GR_10}, §9.2) inside an
     * independent {@code REQUIRES_NEW} transaction.
     *
     * @param grantId Long {@code oneid_browser_grant.id} whose bearer token returned {@code 401}
     * @param now     Instant current UTC instant
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void invalidateGrantAccessTokenOn401(Long grantId, Instant now) {
        if (grantId == null) {
            return;
        }
        browserGrantDao.clearGatewayAccessTokenOn401(grantId, now);
        cleanupQueueDao.transitionHeldToPendingByGrantId(grantId, now);
    }

    private static String sanitizeHeaderId(String raw) {
        return raw.trim().replace("\r", "").replace("\n", "");
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private static String truncateNullable(String s, int maxLen) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen);
    }
}
