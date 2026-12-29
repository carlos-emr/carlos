/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto;
import io.github.carlos_emr.carlos.commn.model.Drug;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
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

    @Nested
    @Tag("cds-export")
    class MedicationExportReads {
        @BeforeEach
        void beginRead() {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        }

        @AfterEach
        void endRead() {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        @ParameterizedTest
        @MethodSource("inconsistentMedicationPages")
        void shouldRefuseAChangedMedicationPage_beforeReturningAnyRows(List<Object[]> medicationRows) {
            Query keys = mock(Query.class, RETURNS_SELF);
            Query cells = mock(Query.class, RETURNS_SELF);
            when(entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(keys, cells);
            when(keys.getResultList()).thenReturn(List.<Object[]>of(new Object[] {42L, 1}));
            when(cells.getResultList()).thenReturn(medicationRows);

            assertThatThrownBy(() -> dao.findCdsExportRowsAfter(27, 41L, 1))
                    .isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");

            verify(keys).setParameter("patient", 27);
            verify(cells).setParameter("patient", 27);
            verify(cells).setParameter("keys", List.of(42L));
        }

        @ParameterizedTest
        @CsvSource({"0,1,1", "2,1,1", "1,0,1", "1,4097,1", "1,1,17"})
        void shouldRefuseAnIncompleteOrAmbiguousMedicationSchema_beforeReadingAChart(
                int tableCount, int columnCount, int keyCount) {
            Query query = mock(Query.class, RETURNS_SELF);
            when(entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(query);
            Object[] table = {"InnoDB", "drugs"};
            Object[] column = {"drugid", "int(11)", "NO", null, null, null};
            Object[] key = {"drugid", 1};
            when(query.getResultList()).thenReturn(List.of(), java.util.Collections.nCopies(tableCount, table),
                    java.util.Collections.nCopies(columnCount, column), java.util.Collections.nCopies(keyCount, key));

            assertThatThrownBy(dao::readCdsExportSourceSchema)
                    .isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
        }

        @Test
        void shouldReturnIndependentBytes_whenReadingPartOfTheSelectedPatientsDirections() {
            byte[] stored = {10, 20};
            Query query = supplyQueryRows(List.<Object[]>of(new Object[] {42L, stored}));

            byte[] actual = dao.readCdsExportValueChunk(27, 42, "special", 3, 2);

            assertThat(actual).containsExactly(10, 20);
            actual[0] = 0;
            assertThat(stored).containsExactly(10, 20);
            verify(query).setParameter("patient", 27);
            verify(query).setParameter("row", 42L);
            verify(query).setParameter("position", 4L);
            verify(query).setParameter("length", 2);
        }

        @ParameterizedTest
        @MethodSource("invalidMedicationChunks")
        void shouldRefuseAmbiguousOrInconsistentRows_whenReadingChartMedicationDirections(List<Object[]> rows) {
            supplyQueryRows(rows);

            assertThatThrownBy(() -> dao.readCdsExportValueChunk(27, 42, "special", 0, 2))
                    .isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
        }

        @ParameterizedTest
        @CsvSource({"-1,1", "9223372036854775807,1", "0,0", "0,65537"})
        void shouldRefuseAnInvalidTextRange_beforeReadingTheDatabase(long offset, int length) {
            assertThatThrownBy(() -> dao.readCdsExportValueChunk(27, 42, "special", offset, length))
                    .isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
            verifyNoInteractions(entityManager);
        }

        static Stream<Arguments> inconsistentMedicationPages() {
            var columns = CdsExportPatientTableReadSupport.Plan.DRUGS.columns();
            Object[] differentDrug = new Object[1 + 4 * columns.size()];
            differentDrug[0] = 43L;
            for (int i = 1; i < differentDrug.length; i += 4) differentDrug[i] = true;

            Object[] missingText = differentDrug.clone();
            missingText[0] = 42L;
            int directions = 1 + 4 * columns.indexOf("special");
            missingText[directions] = false;
            missingText[directions + 1] = 3L;
            missingText[directions + 2] = org.apache.commons.codec.digest.DigestUtils.sha256Hex("BID");

            return Stream.of(Arguments.of(List.of()), Arguments.of(List.<Object[]>of(differentDrug)),
                    Arguments.of(List.<Object[]>of(missingText)));
        }

        static Stream<Arguments> invalidMedicationChunks() {
            Object[] correct = {42L, new byte[] {1, 2}};
            return Stream.of(
                    Arguments.of(List.of()),
                    Arguments.of(List.of(correct, correct)),
                    Arguments.of(List.<Object[]>of(new Object[] {43L, new byte[] {1, 2}})),
                    Arguments.of(List.<Object[]>of(new Object[] {42L, "text"})),
                    Arguments.of(List.<Object[]>of(new Object[] {42L, new byte[] {1, 2, 3}})));
        }
    }

    private Query supplyQueryRows(List<Object[]> rows) {
        Query query = mock(Query.class, RETURNS_SELF);
        when(entityManager.createNativeQuery(anyString(), eq(Object[].class))).thenReturn(query);
        when(query.getResultList()).thenReturn(rows);
        return query;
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
