/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingDiagnosisService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit tests for {@link DxReferenceViewModelAssembler}. */
@Tag("unit")
@Tag("billing-bc")
@DisplayName("DxReferenceViewModelAssembler")
class DxReferenceViewModelAssemblerUnitTest {

    @Test
    void shouldOrderNullAndInvalidDatesFirstThenNewest_whenAssemblingDiagnoses() {
        BillingDiagnosisService service = mock(BillingDiagnosisService.class);
        when(service.findRecentDiagnoses("42")).thenReturn(List.of(
                new BillingDiagnosisService.DiagnosisDto("20261001", "old", "Older"),
                new BillingDiagnosisService.DiagnosisDto("20261102", "new", "Newer"),
                new BillingDiagnosisService.DiagnosisDto(null, "null", null),
                new BillingDiagnosisService.DiagnosisDto("invalid", "invalid", null)));

        DxReferenceViewModel model = new DxReferenceViewModelAssembler(service).assemble("42");

        assertThat(model.dxList()).extracting(DxReferenceViewModel.DxEntry::dx)
                .containsExactly("null", "invalid", "new", "old");
        assertThat(model.dxList().get(2).desc()).isEqualTo("Newer");
        assertThat(model.dxList().get(0).desc()).isNull();
        assertThat(model.dxList().get(0).numMonthSinceDate()).isZero();
    }

    @Test
    void shouldReturnEmptyList_whenPersistenceOrTransactionFails() {
        BillingDiagnosisService service = mock(BillingDiagnosisService.class);
        DxReferenceViewModelAssembler assembler = new DxReferenceViewModelAssembler(service);

        for (RuntimeException failure : List.of(
                new DataAccessResourceFailureException("synthetic"),
                new CannotCreateTransactionException("synthetic"),
                new TransactionSystemException("synthetic"))) {
            doThrow(failure).when(service).findRecentDiagnoses("42");
            assertThat(assembler.assemble("42").dxList()).isEmpty();
        }
    }

    @Test
    void shouldLogCauseTypeWithoutSensitiveMessages_whenPersistenceReadFails() {
        BillingDiagnosisService service = mock(BillingDiagnosisService.class);
        when(service.findRecentDiagnoses("42")).thenThrow(new DataAccessResourceFailureException(
                "synthetic patient payload", new IllegalStateException("synthetic query payload")));

        try (LogCapture logs = LogCapture.forLogger(DxReferenceViewModelAssembler.class)) {
            assertThat(new DxReferenceViewModelAssembler(service).assemble("42").dxList()).isEmpty();
            assertThat(logs.messages()).anySatisfy(message -> assertThat(message)
                    .contains("DataAccessResourceFailureException", "cause=IllegalStateException"));
            assertThat(logs.messages()).allSatisfy(message -> assertThat(message)
                    .doesNotContain("synthetic patient payload", "synthetic query payload"));
        }
    }
}
