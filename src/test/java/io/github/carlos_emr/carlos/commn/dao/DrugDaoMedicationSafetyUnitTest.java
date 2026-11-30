/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto;
import io.github.carlos_emr.carlos.commn.model.Drug;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Tag("unit")
class DrugDaoMedicationSafetyUnitTest {
    private final EntityManager entityManager = mock(EntityManager.class);
    private final DrugDaoImpl dao = new DrugDaoImpl();

    DrugDaoMedicationSafetyUnitTest() {
        dao.entityManager = entityManager;
    }

    @Test
    @Tag("cds-export")
    void shouldRejectAnUnscopedDrugReferenceRead_beforeQueryingTheDatabase() {
        assertThatThrownBy(() -> dao.readCdsExportDrugReferenceInputs(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_DRUG_REFERENCE_SCOPE_INVALID");
        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @Tag("cds-export")
    @MethodSource("invalidReferenceRows")
    void shouldRejectUnusableReferenceRows_beforeReturningAPartialList(List<Object[]> rows) {
        supplyQueryRows(rows);
        assertThatThrownBy(() -> dao.readCdsExportDrugReferenceInputs(27))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("CDS_EXPORT_DRUG_REFERENCE_INPUT_INVALID");
    }

    private static Stream<Arguments> invalidReferenceRows() {
        Object[] first = {30L, 5L, "00001234"};
        return Stream.of(
                Arguments.of(List.of(first, new Object[] {"31", 6, null})),
                Arguments.of(List.of(first, new Object[] {31L, null, null})),
                Arguments.of(List.of(first, new Object[] {31L, 6, 1234})),
                Arguments.of(List.of(first, new Object[] {30L, 6, null})),
                Arguments.of(List.of(first, new Object[] {29L, 6, null})));
    }

    @Test
    @Tag("cds-export")
    void shouldRetainLeadingZeroesAndMissingIdentifiers_whenReadingOrderedReferenceRows() {
        supplyQueryRows(List.of(new Object[] {30L, 5L, "00001234"}, new Object[] {31L, 0, null}));
        assertThat(dao.readCdsExportDrugReferenceInputs(27)).containsExactly(
                new CdsExportDrugReferenceInputDto(30L, BigInteger.valueOf(5), "00001234"),
                new CdsExportDrugReferenceInputDto(31L, BigInteger.ZERO, null));
    }

    @ParameterizedTest
    @Tag("cds-export")
    @CsvSource({
            "1.5,CDS_EXPORT_NATIVE_SCALAR_INVALID", "9223372036854775808,CDS_EXPORT_NATIVE_SCALAR_INVALID",
            "-1,CDS_EXPORT_NATIVE_SOURCE_INVALID"
    })
    void shouldRefuseInexactOrInvalidCounts_beforeCompletingAChartMedicationCapture(String count, String reason) {
        supplyQueryRows(List.<Object[]>of(new Object[] {new BigDecimal(count), 1}));
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try {
            assertThatThrownBy(() -> dao.countCdsExportRows(27))
                    .isInstanceOf(IllegalStateException.class).hasMessage(reason);
        } finally {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    private void supplyQueryRows(List<Object[]> rows) {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(query);
        when(query.setParameter("patient", 27)).thenReturn(query);
        when(query.setFlushMode(FlushModeType.COMMIT)).thenReturn(query);
        when(query.getResultList()).thenReturn(rows);
    }

    @Test
    void shouldLeaveIndicationsAndDatePrecisionUntouched_whenTheOriginalHasNoPatient() {
        Drug original = new Drug();
        Drug replacement = new Drug();
        replacement.setDemographicId(27);
        when(entityManager.find(Drug.class, 70)).thenReturn(original);
        when(entityManager.find(Drug.class, 71)).thenReturn(replacement);

        dao.copyVersionDetails(70, 71, true, true);

        verify(entityManager).find(Drug.class, 70);
        verify(entityManager).find(Drug.class, 71);
        verifyNoMoreInteractions(entityManager);
    }
}
