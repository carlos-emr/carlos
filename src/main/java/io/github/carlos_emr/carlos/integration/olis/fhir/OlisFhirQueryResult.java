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
package io.github.carlos_emr.carlos.integration.olis.fhir;

import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import java.util.List;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DiagnosticReport;

/**
 * Immutable result of an OLIS FHIR R4 Provider Query containing deduplicated
 * {@link DiagnosticReport} resources, source {@link Bundle} pages, consent-block detection
 * flags/notices, and ONE Access Gateway correlation headers.
 *
 * <p>{@link #toString()} strictly omits clinical bundle contents and patient identifiers.</p>
 *
 * @param outcome             OlisTransactionLog.Outcome normalized transaction outcome
 * @param httpStatus          Integer last HTTP status code returned by the gateway (nullable)
 * @param diagnosticReports   List&lt;DiagnosticReport&gt; deduplicated DiagnosticReport resources
 * @param bundles             List&lt;Bundle&gt; parsed FHIR R4 bundles retained for Batch 10b normalization
 * @param consentDetection    OlisFhirConsentDetector.ConsentDetectionResult detected {@code 320}/{@code 920} state
 * @param xRequestId          String {@code X-Request-Id} correlation ID
 * @param xCorrelationId      String {@code X-Correlation-Id} correlation ID
 * @param xGtwyTxId           String {@code X-GtwyTxId} correlation ID
 * @param xLobTxId            String {@code X-LobTxId} correlation ID
 * @param supportRef          String opaque support reference for error diagnosis
 * @param reauthRequired      boolean whether ONE ID re-authentication/step-up is required
 * @param errorCategory       String fixed non-PHI error category (nullable)
 * @param diagnosticCode      String fixed non-PHI diagnostic code (nullable)
 * @param pagesFetched        int number of FHIR bundle pages fetched
 * @param windowBisections    int number of 4 MiB date-window bisections performed
 * @param durationMs          long total wall-clock elapsed milliseconds
 * @param transactionLogId    Long persisted {@code olis_transaction_log.id} (nullable)
 * @since 2026-12-20
 */
public record OlisFhirQueryResult(
        OlisTransactionLog.Outcome outcome,
        Integer httpStatus,
        List<DiagnosticReport> diagnosticReports,
        List<Bundle> bundles,
        OlisFhirConsentDetector.ConsentDetectionResult consentDetection,
        String xRequestId,
        String xCorrelationId,
        String xGtwyTxId,
        String xLobTxId,
        String supportRef,
        boolean reauthRequired,
        String errorCategory,
        String diagnosticCode,
        int pagesFetched,
        int windowBisections,
        long durationMs,
        Long transactionLogId) {

    /**
     * Backwards-compatible constructor omitting {@code transactionLogId}.
     *
     * @param outcome           OlisTransactionLog.Outcome normalized transaction outcome
     * @param httpStatus        Integer last HTTP status code
     * @param diagnosticReports List&lt;DiagnosticReport&gt; deduplicated DiagnosticReport resources
     * @param bundles           List&lt;Bundle&gt; parsed FHIR R4 bundles
     * @param consentDetection  OlisFhirConsentDetector.ConsentDetectionResult consent flags
     * @param xRequestId        String {@code X-Request-Id}
     * @param xCorrelationId    String {@code X-Correlation-Id}
     * @param xGtwyTxId         String {@code X-GtwyTxId}
     * @param xLobTxId          String {@code X-LobTxId}
     * @param supportRef        String support reference
     * @param reauthRequired    boolean whether re-authentication is required
     * @param errorCategory     String fixed error category
     * @param diagnosticCode    String fixed diagnostic code
     * @param pagesFetched      int pages fetched
     * @param windowBisections  int window bisections
     * @param durationMs        long elapsed milliseconds
     */
    public OlisFhirQueryResult(
            OlisTransactionLog.Outcome outcome,
            Integer httpStatus,
            List<DiagnosticReport> diagnosticReports,
            List<Bundle> bundles,
            OlisFhirConsentDetector.ConsentDetectionResult consentDetection,
            String xRequestId,
            String xCorrelationId,
            String xGtwyTxId,
            String xLobTxId,
            String supportRef,
            boolean reauthRequired,
            String errorCategory,
            String diagnosticCode,
            int pagesFetched,
            int windowBisections,
            long durationMs) {
        this(outcome, httpStatus, diagnosticReports, bundles, consentDetection, xRequestId,
                xCorrelationId, xGtwyTxId, xLobTxId, supportRef, reauthRequired, errorCategory,
                diagnosticCode, pagesFetched, windowBisections, durationMs, null);
    }

    /** Defensive copies. */
    public OlisFhirQueryResult {
        diagnosticReports = diagnosticReports == null ? List.of() : List.copyOf(diagnosticReports);
        bundles = bundles == null ? List.of() : List.copyOf(bundles);
        consentDetection = consentDetection == null
                ? OlisFhirConsentDetector.ConsentDetectionResult.NONE
                : consentDetection;
    }

    /**
     * Returns a copy of this result tagged with the persisted {@code olis_transaction_log.id}.
     *
     * @param txLogId Long transaction audit log ID (nullable)
     * @return OlisFhirQueryResult tagged copy
     */
    public OlisFhirQueryResult withTransactionLogId(Long txLogId) {
        return new OlisFhirQueryResult(
                outcome, httpStatus, diagnosticReports, bundles, consentDetection, xRequestId,
                xCorrelationId, xGtwyTxId, xLobTxId, supportRef, reauthRequired, errorCategory,
                diagnosticCode, pagesFetched, windowBisections, durationMs, txLogId);
    }

    /**
     * Returns {@code true} if the query completed with {@code SUCCESS}, {@code BLOCKED_320}, or
     * {@code BLOCKED_920} (all of which represent completed provincial answers).
     *
     * @return boolean {@code true} if provincial response was obtained
     */
    public boolean isCompleted() {
        return outcome == OlisTransactionLog.Outcome.SUCCESS
                || outcome == OlisTransactionLog.Outcome.BLOCKED_320
                || outcome == OlisTransactionLog.Outcome.BLOCKED_920;
    }

    /**
     * Returns {@code true} when pagination or record limits cut off remaining OLIS results.
     *
     * @return boolean {@code true} if the query result was truncated
     */
    public boolean isTruncated() {
        return outcome == OlisTransactionLog.Outcome.TRUNCATED
                || "RESULT_TRUNCATED".equals(errorCategory);
    }

    @Override
    public String toString() {
        return "OlisFhirQueryResult{"
                + "outcome=" + outcome
                + ", httpStatus=" + httpStatus
                + ", reportCount=" + diagnosticReports.size()
                + ", blocked320=" + consentDetection.blocked320()
                + ", blocked920=" + consentDetection.blocked920()
                + ", pagesFetched=" + pagesFetched
                + ", windowBisections=" + windowBisections
                + ", reauthRequired=" + reauthRequired
                + ", supportRef='" + supportRef + '\''
                + ", transactionLogId=" + transactionLogId
                + '}';
    }
}
