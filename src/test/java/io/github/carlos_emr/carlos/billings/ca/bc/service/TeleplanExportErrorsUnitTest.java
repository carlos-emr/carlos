/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

/** Operator diagnostics must explain fixed refusals without exposing exception row data. @since 2026-11-09 */
@Tag("unit")
class TeleplanExportErrorsUnitTest {
    @Test
    void shouldRecognizeBusinessRefusals_whenWrappedByATransaction() {
        var failure = new IllegalStateException("transaction wrapper", new IllegalArgumentException("WCB form and claim fee codes do not match"));
        assertThat(TeleplanExportErrors.describe(failure)).isEqualTo(
                new TeleplanExportErrors.Failure(400,"WCB form and claim fee codes do not match"));
        assertThat(TeleplanExportErrors.describe(new IllegalStateException("Another Teleplan export is running; retry when it finishes")).status()).isEqualTo(409);
        assertThat(TeleplanExportErrors.describe(new java.io.IOException("Teleplan artifact changed; operator review is required")).status()).isEqualTo(503);
    }

    @Test
    void shouldNameTheInvoiceForTheOperatorOnly_whenOneClaimStopsTheBatch() {
        var claim = new IllegalArgumentException("Teleplan records require printable ASCII characters");
        var failure = new IllegalStateException("transaction wrapper",
                new TeleplanExportErrors.InvoiceFailure("4711", claim));
        assertThat(TeleplanExportErrors.operatorMessage(failure))
                .isEqualTo("Invoice 4711 \u2014 Teleplan records require printable ASCII characters");
        assertThat(TeleplanExportErrors.describe(failure).message()).isEqualTo(claim.getMessage());
        assertThat(TeleplanExportErrors.diagnostic(failure)).hasStackTraceContaining("printable ASCII")
                .satisfies(safe -> assertThat(org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(safe))
                        .doesNotContain("4711"));
        assertThat(TeleplanExportErrors.operatorMessage(new IllegalStateException(TeleplanExportErrors.SEQUENCE_REQUIRED)))
                .isEqualTo(TeleplanExportErrors.SEQUENCE_REQUIRED);
    }

    @Test
    void shouldPreserveDiagnosticLocationsAndCauseTypes_withoutPatientOrSqlText() {
        var failure = new IllegalStateException("FAKE-PATIENT",new java.sql.SQLException("SELECT FAKE-PATIENT"));
        failure.addSuppressed(new java.io.IOException("FAKE-PATIENT cleanup"));
        var safe = TeleplanExportErrors.diagnostic(failure);
        assertThat(TeleplanExportErrors.describe(failure).status()).isEqualTo(500);
        assertThat(TeleplanExportErrors.describe(failure).message()).doesNotContain("FAKE-PATIENT");
        assertThat(safe.getStackTrace()).containsExactly(failure.getStackTrace());
        assertThat(safe.getCause().getMessage()).contains("java.sql.SQLException").doesNotContain("SELECT","FAKE-PATIENT");
        assertThat(safe.getSuppressed()).hasSize(1);
        assertThat(safe.getSuppressed()[0].getMessage()).contains("java.io.IOException").doesNotContain("FAKE-PATIENT");
    }

    @Test
    void shouldTerminateWithoutLeakingDetails_whenCausesAndSuppressedErrorsFormCycles() {
        var first = new IllegalStateException();
        var second = new IllegalArgumentException("FAKE-CLAIM", first);
        first.initCause(second);
        first.addSuppressed(second);
        second.addSuppressed(first);

        assertThat(TeleplanExportErrors.describe(first).status()).isEqualTo(500);
        var safe = TeleplanExportErrors.diagnostic(first);
        assertThat(safe.getMessage()).doesNotContain("FAKE-CLAIM");
        assertThat(safe.getCause().getMessage()).doesNotContain("FAKE-CLAIM");
        assertThat(safe.getCause().getCause()).isNull();
        assertThat(safe.getSuppressed()).isEmpty();
        assertThat(safe.getCause().getSuppressed()).isEmpty();
    }
}
