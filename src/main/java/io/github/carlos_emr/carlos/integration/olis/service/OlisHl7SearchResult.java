/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser.ReportedError;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import java.util.List;

/**
 * What a clinician's search over HL7 brought, put together from all parts of the answer.
 *
 * @param completion       Completion whether the reports are all that OLIS has for the query
 * @param reports          List&lt;OlisNormalizedReport&gt; reports, each once
 * @param consentWarnings  List&lt;ConsentWarning&gt; consent notices of OLIS, each once
 * @param overrideAccepted boolean whether the query had a consent override that OLIS accepted
 * @param errorCategory    String fixed category of what stopped the search, or {@code null}
 * @param errors           List&lt;ReportedError&gt; what OLIS says about it, for the clinician only
 * @param transactionLogId Long {@code olis_transaction_log.id} of the first part (nullable)
 * @since 2026-12-25
 */
public record OlisHl7SearchResult(
        Completion completion,
        List<OlisNormalizedReport> reports,
        List<ConsentWarning> consentWarnings,
        boolean overrideAccepted,
        String errorCategory,
        List<ReportedError> errors,
        Long transactionLogId) {

    /** Whether the reports are all that OLIS has for the query. */
    public enum Completion {
        COMPLETE,
        /** CARLOS did not ask for the rest. */
        SHORTENED,
        /** OLIS did not carry out the query, or a part of the answer is missing. */
        STOPPED
    }

    /** Defensive copies. */
    public OlisHl7SearchResult {
        reports = List.copyOf(reports);
        consentWarnings = List.copyOf(consentWarnings);
        errors = List.copyOf(errors);
    }

    /**
     * Tells whether OLIS itself said that it did not carry out the query.
     *
     * @return boolean {@code true} for a refusal, {@code false} for every other failure and for success
     */
    public boolean refused() {
        return OlisHl7Answer.REJECTED.equals(errorCategory) || OlisHl7Answer.ERROR.equals(errorCategory);
    }

    @Override
    public String toString() {
        return "OlisHl7SearchResult[completion=" + completion + ", reports=" + reports.size()
                + ", errorCategory=" + errorCategory + ", transactionLogId=" + transactionLogId + "]";
    }
}
