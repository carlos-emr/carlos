/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Fixed operator messages and PHI-free diagnostics shared by both export endpoints.
 * JDBC and formatter exception messages can contain patient values, so only exact,
 * audited messages cross the response/log boundary. Stack locations and cause types remain.
 * @since 2026-11-09
 */
public final class TeleplanExportErrors {
    public record Failure(int status, String message) { }
    private static final String GENERIC = "Teleplan export failed. Review the activity list before retrying.";
    public static final String INCOMPLETE_WCB_REPORT =
            "Incomplete WCB report. Check the report type, prior problems and clinical information.";
    public static final String WCB_CLINICAL_LIMIT =
            "WCB clinical information exceeds 800 characters. Review the report before transmission.";
    public static final String INVALID_ICBC_NUMBER = "Invalid ICBC claim number (P62). Check the number and check digit.";
    public static final String INVOICE_LIMIT = "One invoice exceeds the Teleplan limit of 9,000 records. Review the invoice before generating a batch.";
    public static final String BATCH_LIMIT = "Teleplan batch exceeds 9,000 records. Select one provider to generate separate batches.";
    static final String SEQUENCE_REQUIRED = "Previous claims exist. Use Get Teleplan Sequence # in Manage Teleplan before generating a batch.";
    private static final Map<String, Failure> MESSAGES = Map.ofEntries(
            entry(SEQUENCE_REQUIRED, 409),
            entry(INCOMPLETE_WCB_REPORT, 400),
            entry(WCB_CLINICAL_LIMIT, 400),
            entry("No eligible claims in the selected Teleplan batch", 400),
            entry("A valid Teleplan claim amount is required", 400),
            entry("A valid Teleplan billing unit is required", 400),
            entry("Teleplan billing units must be between 1 and 999", 400),
            entry("Teleplan claim amount exceeds the wire capacity", 400),
            entry("Teleplan claim amount must use whole cents", 400),
            entry("Teleplan claim record length is invalid", 400),
            entry("Teleplan records require printable ASCII characters", 400),
            entry("Teleplan office folio must fit seven digits", 400),
            entry("Teleplan P102 requires a valid ten-digit BC PHN", 400),
            entry("Teleplan P102 has an invalid dependent code", 400),
            entry("Teleplan P102 conflicts with the dependent code", 400),
            entry("Teleplan P102 conflicts with the claim PHN", 400),
            entry("Use either a Teleplan short comment or a note", 400),
            entry("A WCB invoice must have one open form and one eligible claim", 400),
            entry("WCB form and claim fee codes do not match", 400),
            entry("WCB form and claim belong to different patients", 400),
            entry("WCB form PHN conflicts with the patient chart", 400),
            entry(INVALID_ICBC_NUMBER, 400),
            entry(INVOICE_LIMIT, 400),
            entry(BATCH_LIMIT, 400),
            entry("Another Teleplan export is running; retry when it finishes", 409),
            entry("Claim changed during Teleplan generation", 409),
            entry("Invoice changed during Teleplan generation", 409),
            entry("Teleplan output filename is already in use", 409),
            entry("Teleplan output directory is unavailable", 503),
            entry("Invalid Teleplan staging directory", 503),
            entry("Unexpected Teleplan staging entry; operator review is required", 503),
            entry("Inconsistent Teleplan batch; operator review is required", 503),
            entry("Teleplan artifact changed; operator review is required", 503),
            entry("Invalid Teleplan journal", 503),
            entry("Unsupported Teleplan journal", 503),
            entry("Invalid Teleplan journal witness", 503),
            entry("Invalid Teleplan journal activity identity", 503),
            entry("Empty Teleplan journal", 503),
            entry("Unexpected Teleplan journal content", 503));

    private TeleplanExportErrors() { }

    private static Map.Entry<String, Failure> entry(String message, int status) {
        return Map.entry(message, new Failure(status, message));
    }

    public static Failure describe(Throwable failure) {
        var seen = new IdentityHashMap<Throwable, Boolean>();
        for (Throwable cause = failure; cause != null && seen.put(cause, true) == null; cause = cause.getCause()) {
            Failure known = cause.getMessage() == null ? null : MESSAGES.get(cause.getMessage());
            if (known != null) return known;
        }
        return new Failure(500, GENERIC);
    }

    /** The fixed message for the operator, with the invoice to correct when one claim stopped the batch. */
    public static String operatorMessage(Throwable failure) {
        String message = describe(failure).message();
        var seen = new IdentityHashMap<Throwable, Boolean>();
        for (Throwable cause = failure; cause != null && seen.put(cause, true) == null; cause = cause.getCause()) {
            if (cause instanceof InvoiceFailure invoice) return forInvoice(invoice.invoiceNo, message);
        }
        return message;
    }

    /** The text the simulation and the generation page show for a claim that cannot be written. */
    public static String forInvoice(String invoiceNo, String message) {
        return "Invoice " + invoiceNo + " — " + message;
    }

    /** A claim that stops the batch. Its number stays out of the exception text, which has to match a fixed message. */
    public static final class InvoiceFailure extends IllegalArgumentException {
        private final String invoiceNo;

        public InvoiceFailure(String invoiceNo, IllegalArgumentException cause) {
            super(cause.getMessage(), cause);
            this.invoiceNo = invoiceNo;
        }
    }

    /** Keep cause/suppression topology and stack locations without copying untrusted exception text. */
    public static Throwable diagnostic(Throwable failure) {
        return diagnostic(failure, new IdentityHashMap<>());
    }

    private static Throwable diagnostic(Throwable failure, IdentityHashMap<Throwable, Throwable> seen) {
        String message = failure.getMessage();
        var safe = new IllegalStateException(failure.getClass().getName() + ": "
                + (message != null && MESSAGES.containsKey(message) ? MESSAGES.get(message).message() : GENERIC));
        seen.put(failure, safe);
        safe.setStackTrace(failure.getStackTrace());
        if (failure.getCause() != null && !seen.containsKey(failure.getCause())) {
            safe.initCause(diagnostic(failure.getCause(), seen));
        }
        for (Throwable suppressed : failure.getSuppressed()) {
            if (!seen.containsKey(suppressed)) safe.addSuppressed(diagnostic(suppressed, seen));
        }
        return safe;
    }
}
