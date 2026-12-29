/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog.Hl7Result;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser.OlisHl7ParseResult;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser.ReportedError;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import java.util.List;

/**
 * What an HL7 answer says about the query itself, in the words of the transaction log.
 *
 * <p>Only {@code AA} in {@code MSA-1} means that OLIS accepted a query, and {@code QAK-2} separates "nothing found"
 * ({@code NF}) from an error ({@code AE}, {@code AR}). Warnings may come with any of them (OLIS Interface
 * Specification R01.33, 10.2.5.12.2.2 and 10.2.5.18.2.3).</p>
 *
 * @param accepted         boolean whether OLIS answered the query and did not refuse it
 * @param outcome          OlisTransactionLog.Outcome normalized outcome
 * @param errorCategory    String fixed category of a refusal, or {@code null}
 * @param diagnosticCode   String OLIS error code or fixed code of a refusal, or {@code null}
 * @param consentBlockCode String {@code 920} or {@code 320} when OLIS held results back, or {@code null}
 * @param overrideResult   Hl7Result what became of a consent override in the query
 * @since 2026-12-25
 */
record OlisHl7Answer(
        boolean accepted,
        OlisTransactionLog.Outcome outcome,
        String errorCategory,
        String diagnosticCode,
        String consentBlockCode,
        Hl7Result overrideResult) {

    static final String REJECTED = "HL7_APP_REJECT";
    static final String ERROR = "HL7_APP_ERROR";

    /** OLIS had a fault of its own while it handled the query. */
    private static final String HOST_PROCESSING_ERROR = "999";

    /** OLIS answered the query, but did not apply the consent override, or its withdrawal, that came with it. */
    private static final String DIRECTIVE_NOT_APPLIED = "925";

    private static final List<String> CONSENT_CODES = List.of(
            PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE, PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE);

    /** Lists what OLIS reports besides a consent block, which has a notice of its own. */
    static List<ReportedError> errorsOf(OlisHl7ParseResult reply) {
        return reply.errors().stream().filter(error -> !CONSENT_CODES.contains(error.code())).toList();
    }

    /**
     * Reads what OLIS made of a query.
     *
     * @param reply      OlisHl7ParseResult the answer
     * @param withdrawal boolean whether the query ended an override and did not give one
     */
    static OlisHl7Answer of(OlisHl7ParseResult reply, boolean withdrawal) {
        List<String> codes = reply.errorCodes();
        List<String> errors = codes.stream().filter(code -> !CONSENT_CODES.contains(code)).toList();
        String block = CONSENT_CODES.stream().filter(codes::contains).findFirst().orElse(null);
        String refusal = refusalOf(reply.acknowledgementCode(), reply.queryResponseStatus());
        if (refusal != null && (block == null || !errors.isEmpty())) {
            // Codes from 900 to 928 are warnings; they may stand beside the error that is the reason.
            String code = errors.stream().filter(each -> !each.startsWith("9") || HOST_PROCESSING_ERROR.equals(each))
                    .findFirst().orElse(errors.isEmpty() ? null : errors.get(0));
            return new OlisHl7Answer(false,
                    code == null || HOST_PROCESSING_ERROR.equals(code)
                            ? OlisTransactionLog.Outcome.SERVER_ERROR : OlisTransactionLog.Outcome.CLIENT_ERROR,
                    "AR".equals(refusal) ? REJECTED : ERROR, code == null ? refusal : code, block,
                    Hl7Result.HL7_REJECTED);
        }
        if (refusal == null && !isAnswered(reply.acknowledgementCode(), reply.queryResponseStatus())) {
            return new OlisHl7Answer(false, OlisTransactionLog.Outcome.SERVER_ERROR,
                    "HL7_NOT_ACKNOWLEDGED", "NO_ACKNOWLEDGEMENT", block, Hl7Result.HL7_FAULT);
        }
        // An answer that refuses only for a consent block still shows the notice of OLIS, but accepted nothing.
        Hl7Result override = Hl7Result.HL7_REJECTED;
        if (refusal == null) {
            override = isApplied(codes, withdrawal) ? Hl7Result.HL7_ACCEPTED : Hl7Result.HL7_NOT_APPLIED;
        }
        if (block == null) {
            return new OlisHl7Answer(true, OlisTransactionLog.Outcome.SUCCESS, null, null, null, override);
        }
        return new OlisHl7Answer(true, PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(block)
                ? OlisTransactionLog.Outcome.BLOCKED_920 : OlisTransactionLog.Outcome.BLOCKED_320, null, null, block,
                override);
    }

    /** An answer that arrived but cannot be used. */
    static OlisHl7Answer unusable(String category, String code) {
        return new OlisHl7Answer(
                false, OlisTransactionLog.Outcome.SERVER_ERROR, category, code, null, Hl7Result.HL7_FAULT);
    }

    private static String refusalOf(String acknowledgement, String queryStatus) {
        if ("AR".equals(acknowledgement) || "AR".equals(queryStatus)) {
            return "AR";
        }
        return "AE".equals(acknowledgement) || "AE".equals(queryStatus) ? "AE" : null;
    }

    /**
     * An override opens all that OLIS has on the patient (R01.33, 7.1.4), so none was applied when OLIS still holds
     * results back. The patient-level warning does not count: it tells how it was when the query came. After a
     * withdrawal OLIS is right to hold results back.
     */
    private static boolean isApplied(List<String> codes, boolean withdrawal) {
        return !codes.contains(DIRECTIVE_NOT_APPLIED)
                && (withdrawal || !codes.contains(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE));
    }

    private static boolean isAnswered(String acknowledgement, String queryStatus) {
        return "AA".equals(acknowledgement) && ("OK".equals(queryStatus) || "NF".equals(queryStatus));
    }
}
