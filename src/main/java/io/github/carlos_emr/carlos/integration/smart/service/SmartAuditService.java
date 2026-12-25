/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import java.time.Clock;
import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * PHIPA structured non-PHI audit writer for SMART-on-FHIR, Contextual Launch, and eReferral events.
 *
 * <p>Persists strictly bounded code tokens, internal identifiers, and correlation IDs—never patient
 * names, health card numbers, dates of birth, bearer tokens, or raw FHIR payloads.</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII-only audit event token normalization using Locale.ROOT")
public class SmartAuditService {

    private final SmartAuditLogDao auditLogDao;
    private final Clock clock;

    /**
     * Constructs the structured audit service.
     *
     * @param auditLogDao SmartAuditLogDao persistence DAO
     * @param clock       Clock UTC clock
     */
    public SmartAuditService(SmartAuditLogDao auditLogDao, Clock clock) {
        this.auditLogDao = Objects.requireNonNull(auditLogDao, "auditLogDao");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Writes one PHIPA audit event in an independent transaction so failed/denied requests remain audited.
     *
     * @param providerNo    String optional clinician provider_no
     * @param demographicNo Integer optional internal demographic_no
     * @param operation     String fixed operation token
     * @param actorRole     String optional actor role token
     * @param clientId      String optional OAuth client_id
     * @param outcome       String fixed outcome token ({@code SUCCESS}, {@code DENIED}, {@code ERROR})
     * @param correlationId String request correlation id (generated if blank)
     * @param errorCategory String optional fixed error code token
     * @return String correlation id recorded
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String record(
            String providerNo,
            Integer demographicNo,
            String operation,
            String actorRole,
            String clientId,
            String outcome,
            String correlationId,
            String errorCategory) {
        String corr = (correlationId == null || correlationId.isBlank())
                ? UUID.randomUUID().toString()
                : truncate(correlationId.trim(), 64);
        SmartAuditLog row = new SmartAuditLog();
        row.setCreatedAt(clock.instant());
        row.setProviderNo(truncate(providerNo, 16));
        row.setDemographicNo(demographicNo);
        row.setOperation(normalizeToken(operation, "UNKNOWN_OP", 64));
        row.setActorRole(actorRole == null ? null : normalizeToken(actorRole, "UNKNOWN", 32));
        row.setClientId(truncate(clientId, 128));
        row.setOutcome(normalizeToken(outcome, "ERROR", 32));
        row.setCorrelationId(corr);
        row.setErrorCategory(errorCategory == null ? null : normalizeToken(errorCategory, "ERROR", 64));
        auditLogDao.persist(row);
        return corr;
    }

    /**
     * Writes what {@link #record} writes, once for each patient of the event and in one transaction, so that the
     * record of every patient tells of it.
     *
     * @param demographicNos Collection the patients; one row without a patient is written when there is none
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordForEachPatient(
            String providerNo,
            Collection<Integer> demographicNos,
            String operation,
            String actorRole,
            String clientId,
            String outcome,
            String correlationId,
            String errorCategory) {
        String shared = correlationId;
        Collection<Integer> patients = demographicNos.isEmpty() ? Collections.singleton(null) : demographicNos;
        for (Integer demographicNo : patients) {
            shared = record(providerNo, demographicNo, operation, actorRole, clientId, outcome, shared, errorCategory);
        }
    }

    private static String normalizeToken(String raw, String fallback, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String candidate = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_.-]", "_");
        if (candidate.isEmpty()) {
            return fallback;
        }
        return candidate.length() > maxLen ? candidate.substring(0, maxLen) : candidate;
    }

    private static String truncate(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
