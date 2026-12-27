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

import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Records structured, PHI-free, secret-free Ontario ONE ID security audit events in
 * {@code oneid_security_audit} with random support correlation references and SHA-256 hashed
 * client IP addresses.
 *
 * @since 2026-12-05
 */
@Service
@Lazy
public class OneIdSecurityAuditService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat UPPER_HEX = HexFormat.of().withUpperCase();

    private final OneIdSecurityAuditDao auditDao;
    private final Clock clock;

    /**
     * Constructs the audit service with its single-entity DAO and UTC clock.
     *
     * <p>The clock is explicitly qualified because this class is component-scanned and autowired by
     * type while the context defines one {@code Clock} per integration ({@code oneIdClock},
     * {@code hrmClock}, {@code olisClock}, {@code smartClock}). Even though {@code oneIdClock} is
     * marked {@code primary="true"} in the WAR context, keeping {@code @Qualifier("oneIdClock")}
     * guarantees unambiguous resolution in standalone Spring test contexts as well.
     *
     * @param auditDao OneIdSecurityAuditDao audit table DAO
     * @param clock    Clock injectable UTC clock (the {@code oneIdClock} bean)
     */
    public OneIdSecurityAuditService(OneIdSecurityAuditDao auditDao, @Qualifier("oneIdClock") Clock clock) {
        this.auditDao = Objects.requireNonNull(auditDao, "auditDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Generates a random, non-identifying support reference token ({@code ONEID-<16 hex chars>}).
     *
     * @return String support reference suitable for UI display and log correlation
     */
    public static String newSupportRef() {
        byte[] bytes = new byte[8];
        RANDOM.nextBytes(bytes);
        return "ONEID-" + UPPER_HEX.formatHex(bytes);
    }

    /**
     * Hashes a client IP string with SHA-256 (returning {@code null} for blank inputs).
     *
     * @param clientIp String client IP address
     * @return String 64-character lowercase hex SHA-256 digest, or {@code null}
     */
    public static String hashClientIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return null;
        }
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(clientIp.trim()));
    }

    /**
     * Persists a structured security audit record in a transaction of its own, so that it stays when
     * the caller's work is refused or rolled back.
     *
     * @param deploymentId    String server-owned deployment id
     * @param eventType       String canonical ONE ID audit event name
     * @param outcome         String outcome classification ({@code SUCCESS}, {@code DENIED}, {@code FAILURE})
     * @param reasonCode      String optional internal reason enum or allowlisted Ontario catalog code
     * @param securityNo      Integer optional subject CARLOS {@code security_no}
     * @param actorSecurityNo Integer optional acting operator {@code security_no}
     * @param grantId         Long optional {@code oneid_browser_grant.id}
     * @param clientIp        String optional client IP (hashed with SHA-256 before persistence)
     * @param supportRef      String optional pre-minted support reference (auto-generated when null/blank)
     * @param detailSummary   String optional sanitized, PHI-free, secret-free summary (&lt;= 512 chars)
     * @return String support reference persisted on the audit row
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String record(
            String deploymentId,
            String eventType,
            String outcome,
            String reasonCode,
            Integer securityNo,
            Integer actorSecurityNo,
            Long grantId,
            String clientIp,
            String supportRef,
            String detailSummary) {
        return persist(deploymentId, eventType, outcome, reasonCode, securityNo, actorSecurityNo, grantId, clientIp,
                supportRef, detailSummary);
    }

    /**
     * Persists the record of a change in the transaction of that change: both are stored or neither
     * is. Takes the arguments of {@link #record}, and refuses to run without a transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String recordInTransaction(
            String deploymentId,
            String eventType,
            String outcome,
            String reasonCode,
            Integer securityNo,
            Integer actorSecurityNo,
            Long grantId,
            String clientIp,
            String supportRef,
            String detailSummary) {
        return persist(deploymentId, eventType, outcome, reasonCode, securityNo, actorSecurityNo, grantId, clientIp,
                supportRef, detailSummary);
    }

    private String persist(
            String deploymentId,
            String eventType,
            String outcome,
            String reasonCode,
            Integer securityNo,
            Integer actorSecurityNo,
            Long grantId,
            String clientIp,
            String supportRef,
            String detailSummary) {
        String ref = (supportRef != null && !supportRef.isBlank()) ? supportRef.trim() : newSupportRef();
        OneIdSecurityAudit row = new OneIdSecurityAudit();
        row.setEventTime(clock.instant());
        row.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
        row.setEventType(truncate(eventType, 64));
        row.setOutcome(truncate(outcome, 32));
        row.setReasonCode(truncate(reasonCode, 64));
        row.setSecurityNo(securityNo);
        row.setActorSecurityNo(actorSecurityNo);
        row.setGrantId(grantId);
        row.setClientIpSha256(hashClientIp(clientIp));
        row.setSupportRef(truncate(ref, 64));
        row.setDetailSummary(truncate(detailSummary, 512));
        auditDao.persist(row);
        return ref;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String sanitized = value.replace('\r', ' ').replace('\n', ' ').trim();
        return sanitized.length() <= maxLen ? sanitized : sanitized.substring(0, maxLen);
    }
}
