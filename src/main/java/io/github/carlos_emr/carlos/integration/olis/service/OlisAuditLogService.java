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
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Independent {@code REQUIRES_NEW} PHIPA audit persistence service for OLIS transaction logs,
 * consent-override decisions, and operational alerts so audit evidence always survives outer
 * clinical transaction rollbacks.
 *
 * @since 2026-12-20
 */
public class OlisAuditLogService {

    /** How long OLIS applies an override with express consent (OLIS Interface Specification R01.33, 7.1.4). */
    static final Duration HL7_OVERRIDE_LIFETIME = Duration.ofHours(8);

    /** How long OLIS applies an override in an emergency. */
    static final Duration HL7_EMERGENCY_LIFETIME = Duration.ofHours(4);

    private final OlisTransactionLogDao transactionLogDao;
    private final OlisConsentOverrideLogDao consentOverrideLogDao;
    private final OlisAlertEventDao alertEventDao;
    private final Clock clock;

    /**
     * Constructs the audit persistence service.
     *
     * @param transactionLogDao     OlisTransactionLogDao transaction audit DAO
     * @param consentOverrideLogDao OlisConsentOverrideLogDao consent override audit DAO
     * @param alertEventDao         OlisAlertEventDao operational alert DAO
     * @param clock                 Clock UTC clock
     */
    public OlisAuditLogService(
            OlisTransactionLogDao transactionLogDao,
            OlisConsentOverrideLogDao consentOverrideLogDao,
            OlisAlertEventDao alertEventDao,
            Clock clock) {
        this.transactionLogDao = Objects.requireNonNull(transactionLogDao, "transactionLogDao");
        this.consentOverrideLogDao = Objects.requireNonNull(consentOverrideLogDao, "consentOverrideLogDao");
        this.alertEventDao = Objects.requireNonNull(alertEventDao, "alertEventDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Records what a clinician did on their own behalf: the acting provider is also the one OLIS was asked for.
     *
     * @return OlisTransactionLog persisted audit entity
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OlisTransactionLog recordTransaction(
            String providerNo,
            Integer demographicNo,
            OlisTransactionLog.Transport transport,
            String queryProfile,
            OlisTransactionLog.Outcome outcome,
            Integer httpStatus,
            String xRequestId,
            String xCorrelationId,
            String xGtwyTxId,
            String xLobTxId,
            String consentBlockCode,
            boolean consentOverrideUsed,
            int resultCount,
            long durationMs,
            String errorCategory,
            String diagnosticCode) {
        return recordTransaction(providerNo, providerNo, demographicNo, transport, queryProfile, outcome, httpStatus, // NOSONAR java:S2229 - this call already runs in a new transaction of its own
                xRequestId, xCorrelationId, xGtwyTxId, xLobTxId, consentBlockCode, consentOverrideUsed, resultCount,
                durationMs, errorCategory, diagnosticCode);
    }

    /**
     * Persists a structured, PHI-free OLIS transaction log entry in a new independent transaction.
     *
     * @param providerNo          String acting provider number or {@code SYSTEM}
     * @param requestingPractitioner String provider number, licence or facility OLIS was asked for (nullable);
     *                            differs from {@code providerNo} for an automatic or manual download
     * @param demographicNo       Integer chart demographic ID (nullable for clinic polls)
     * @param transport           OlisTransactionLog.Transport FHIR_R4 or HL7_SOAP
     * @param queryProfile        String {@code FHIR_DIAGNOSTIC_REPORT} or {@code Z01}..{@code Z50}
     * @param outcome             OlisTransactionLog.Outcome normalized outcome
     * @param httpStatus          Integer HTTP status code (nullable)
     * @param xRequestId          String {@code X-Request-Id} or HIAL client tx ID
     * @param xCorrelationId      String {@code X-Correlation-Id} or HIAL server tx ID
     * @param xGtwyTxId           String {@code X-GtwyTxId} (nullable)
     * @param xLobTxId            String {@code X-LobTxId} (nullable)
     * @param consentBlockCode    String {@code 320}, {@code 920}, or {@code null}
     * @param consentOverrideUsed boolean whether a consent override was active
     * @param resultCount         int number of reports returned
     * @param durationMs          long elapsed duration in milliseconds
     * @param errorCategory       String fixed non-PHI error category (nullable)
     * @param diagnosticCode      String fixed non-PHI diagnostic code (nullable)
     * @return OlisTransactionLog persisted audit entity
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OlisTransactionLog recordTransaction(
            String providerNo,
            String requestingPractitioner,
            Integer demographicNo,
            OlisTransactionLog.Transport transport,
            String queryProfile,
            OlisTransactionLog.Outcome outcome,
            Integer httpStatus,
            String xRequestId,
            String xCorrelationId,
            String xGtwyTxId,
            String xLobTxId,
            String consentBlockCode,
            boolean consentOverrideUsed,
            int resultCount,
            long durationMs,
            String errorCategory,
            String diagnosticCode) {
        Instant now = clock.instant();
        String actor = truncate(defaultActor(providerNo), 16);

        OlisTransactionLog log = new OlisTransactionLog();
        log.setCreatedAt(now);
        log.setProviderNo(actor);
        log.setRequestingPractitioner(truncate(sanitizeToken(requestingPractitioner, null), 96));
        log.setDemographicNo(demographicNo);
        log.setTransport(Objects.requireNonNull(transport, "transport").name());
        log.setQueryProfile(truncate(sanitizeToken(queryProfile, "UNKNOWN"), 32));
        log.setOutcome(Objects.requireNonNull(outcome, "outcome").name());
        log.setHttpStatus(httpStatus);
        log.setXRequestId(truncate(sanitizeToken(xRequestId, null), 64));
        log.setXCorrelationId(truncate(sanitizeToken(xCorrelationId, null), 128));
        log.setXGtwyTxId(truncate(sanitizeToken(xGtwyTxId, null), 128));
        log.setXLobTxId(truncate(sanitizeToken(xLobTxId, null), 128));
        log.setConsentBlockCode(truncate(sanitizeToken(consentBlockCode, null), 16));
        log.setConsentOverrideUsed(consentOverrideUsed);
        log.setResultCount(Math.max(0, resultCount));
        log.setDurationMs(Math.max(0L, durationMs));
        log.setErrorCategory(truncate(sanitizeToken(errorCategory, null), 64));
        log.setDiagnosticCode(truncate(sanitizeToken(diagnosticCode, null), 64));
        log.setLastUpdateUser(actor);
        log.setLastUpdateDate(now);
        return transactionLogDao.save(log);
    }

    /**
     * Persists a PHIPA consent-override decision row in a new independent transaction.
     *
     * @param log OlisConsentOverrideLog populated consent override audit entry
     * @return OlisConsentOverrideLog persisted entity
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OlisConsentOverrideLog recordConsentOverride(OlisConsentOverrideLog log) {
        Objects.requireNonNull(log, "log");
        Instant now = clock.instant();
        if (log.getCreatedAt() == null) {
            log.setCreatedAt(now);
        }
        log.setLastUpdateDate(now);
        return consentOverrideLogDao.save(log);
    }

    /**
     * Stores how a recorded consent override went on, in a new independent transaction.
     *
     * @param log OlisConsentOverrideLog entry that {@link #recordConsentOverride} returned, with its new outcome
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateConsentOverride(OlisConsentOverrideLog log) {
        log.setLastUpdateDate(clock.instant());
        consentOverrideLogDao.merge(log);
    }

    /**
     * Persists a PHI-free operational alert event in a new independent transaction.
     *
     * @param alertType OlisAlertEvent.AlertType alert category
     * @param severity  OlisAlertEvent.Severity alert severity
     * @param message   String fixed PHI-free alert message (bounded to 255 chars)
     * @param actor     String operator or {@code SYSTEM}
     * @return OlisAlertEvent persisted alert entity
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OlisAlertEvent recordAlert(
            OlisAlertEvent.AlertType alertType,
            OlisAlertEvent.Severity severity,
            String message,
            String actor) {
        Instant now = clock.instant();
        String safeActor = truncate(defaultActor(actor), 16);
        OlisAlertEvent alert = new OlisAlertEvent();
        alert.setCreatedAt(now);
        alert.setAlertType(Objects.requireNonNull(alertType, "alertType").name());
        alert.setSeverity(Objects.requireNonNull(severity, "severity").name());
        alert.setMessage(alertText(alertType, message));
        alert.setAcknowledged(false);
        alert.setLastUpdateUser(safeActor);
        alert.setLastUpdateDate(now);
        return alertEventDao.save(alert);
    }

    /**
     * Persists an alert unless the same one was raised before, for a trouble that every poll meets again.
     *
     * @param alertType OlisAlertEvent.AlertType alert category
     * @param severity  OlisAlertEvent.Severity alert severity
     * @param message   String PHI-free alert message (bounded to 255 chars) that names what is in trouble
     * @param actor     String operator or {@code SYSTEM}
     * @return boolean {@code true} if this alert is new
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordAlertOnce(
            OlisAlertEvent.AlertType alertType,
            OlisAlertEvent.Severity severity,
            String message,
            String actor) {
        if (alertEventDao.exists(alertType.name(), alertText(alertType, message))) {
            return false;
        }
        recordAlert(alertType, severity, message, actor); // NOSONAR java:S2229 - this call already runs in a new transaction of its own
        return true;
    }

    private static String alertText(OlisAlertEvent.AlertType alertType, String message) {
        return truncate(stripControls(message == null ? alertType.name() : message), 255);
    }

    /**
     * Checks whether the acting clinician has a recent, server-recorded {@code CONTINUE} consent
     * override entry for the target patient in {@code olis_consent_override_log}. For FHIR R4
     * overrides, strictly requires {@code pcoiOutcomeCode = OVERRIDE_REPORTED} (merely launching
     * the viewlet does not satisfy verification). An HL7 override counts when OLIS accepted it, for as long
     * as it lasts in OLIS. A later {@code REFUSE} of the same clinician for the same patient ends the override.
     *
     * @param providerNo      String acting clinician provider number
     * @param demographicNo   Integer chart demographic ID
     * @param transport       OlisTransactionLog.Transport required transport, or {@code null} for either
     * @param freshnessWindow java.time.Duration maximum age of the record of a FHIR R4 override
     * @return boolean {@code true} only when a verified active server override exists
     */
    @Transactional(readOnly = true)
    public boolean hasActiveConsentOverride(
            String providerNo,
            Integer demographicNo,
            OlisTransactionLog.Transport transport,
            Duration freshnessWindow) {
        if (providerNo == null || providerNo.isBlank() || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        Duration window = (freshnessWindow == null || freshnessWindow.isNegative()
                || freshnessWindow.isZero())
                ? Duration.ofMinutes(60)
                : freshnessWindow;
        Instant now = clock.instant();
        String trimmedProvider = providerNo.trim();
        if (transport != OlisTransactionLog.Transport.FHIR_R4 && consentOverrideLogDao.findLatestActiveOverride(
                trimmedProvider,
                demographicNo,
                OlisTransactionLog.Transport.HL7_SOAP.name(),
                OlisConsentOverrideLog.Hl7Result.HL7_ACCEPTED.name(),
                now.minus(HL7_OVERRIDE_LIFETIME),
                now.minus(HL7_EMERGENCY_LIFETIME)).isPresent()) {
            return true;
        }
        Instant since = now.minus(window);
        return transport != OlisTransactionLog.Transport.HL7_SOAP && consentOverrideLogDao.findLatestActiveOverride(
                trimmedProvider,
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4.name(),
                "OVERRIDE_REPORTED",
                since,
                since).isPresent();
    }

    /**
     * Tells whether OLIS may still hold an HL7 override of the clinician for the patient. That is so for as long as
     * the override lasts, unless OLIS refused it, never got it or confirmed that it was withdrawn.
     *
     * @param providerNo    String acting clinician provider number
     * @param demographicNo int chart demographic ID
     * @return boolean {@code true} when a refusal has to be told to OLIS
     */
    @Transactional(readOnly = true)
    public boolean mayOlisHoldHl7Override(String providerNo, int demographicNo) {
        Instant now = clock.instant();
        return consentOverrideLogDao.existsHl7OverrideNotWithdrawn(providerNo.trim(), demographicNo,
                now.minus(HL7_OVERRIDE_LIFETIME), now.minus(HL7_EMERGENCY_LIFETIME));
    }

    private static String defaultActor(String actor) {
        return (actor == null || actor.isBlank()) ? "SYSTEM" : stripControls(actor.trim());
    }

    private static String sanitizeToken(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' || ch == '.' || ch == ':') {
                sb.append(ch);
            }
        }
        return sb.isEmpty() ? fallback : sb.toString();
    }

    private static String stripControls(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
