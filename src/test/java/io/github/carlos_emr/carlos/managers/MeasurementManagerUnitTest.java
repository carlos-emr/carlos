/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link MeasurementManagerImpl} business logic.
 *
 * <p>This test class provides comprehensive coverage of the MeasurementManagerImpl
 * service layer, testing DAO delegation, patient access checks, audit logging
 * interactions, measurement group/property management, and edge cases without
 * requiring a database or Spring context.</p>
 *
 * <p><b>Key Patterns Demonstrated:</b></p>
 * <ul>
 *   <li>DAO delegation verification</li>
 *   <li>Audit logging conditional behavior</li>
 *   <li>SpringUtils.getBean() lookups for PropertyDao and MeasurementGroupStyleDao</li>
 *   <li>Measurement group flowsheet HTML template management</li>
 *   <li>Edge cases: null results, empty lists, missing groups</li>
 * </ul>
 *
 * @since 2026-02-09
 * @see MeasurementManagerImpl
 * @see MeasurementUnitTestBase
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("MeasurementManager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("measurement")
public class MeasurementManagerUnitTest extends MeasurementUnitTestBase {

    @Test
    void shouldReturnOnlyReadableRecords_fromAnOrderedSyncBatch() {
        measurementManager.setTransactionManager(mock(org.springframework.transaction.PlatformTransactionManager.class));
        Date after = new Date(1000);
        Measurement first = mock(Measurement.class);
        Measurement second = mock(Measurement.class);
        when(first.getId()).thenReturn(1);
        when(second.getId()).thenReturn(2);
        when(first.getCreateDate()).thenReturn(new Date(2000));
        when(second.getCreateDate()).thenReturn(new Date(2000));
        when(mockMeasurementDao.findByCreateDateAndId(after, Integer.MAX_VALUE, 3)).thenReturn(List.of(first, second));

        List<Measurement> visible = measurementManager.getCreatedAfterDateForSync(mockLoggedInInfo, after, 2,
                rows -> rows.stream().filter(row -> row == second).toList());

        assertThat(visible).containsExactly(second);
    }

    @Test
    void shouldRestoreTheObservationWithoutChangingTheCursor_whenSyncingAcrossFallBack() {
        measurementManager.setTransactionManager(mock(org.springframework.transaction.PlatformTransactionManager.class));
        when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(TimeZone.getTimeZone("America/Toronto"));
        measurementManager.setCurrentTimeMillis(
                () -> java.time.Instant.parse("2026-11-03T00:00:00Z").toEpochMilli());
        var row = new Measurement(61);
        Date later = Date.from(java.time.Instant.parse("2026-11-01T06:30:00Z"));
        Date created = Date.from(java.time.Instant.parse("2026-11-02T16:00:00Z"));
        row.setDateObserved(later);
        row.setCreateDate(created);
        var offset = new MeasurementsExt(61);
        offset.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
        offset.setVal("-04:00");
        when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(61), MeasurementManagerImpl.OBSERVED_OFFSET))
                .thenReturn(List.of(offset));
        Date after = new Date(1000);
        when(mockMeasurementDao.findByCreateDateAndId(after, Integer.MAX_VALUE, 3)).thenReturn(List.of(row));
        when(mockMeasurementDao.find(Integer.valueOf(61))).thenReturn(row);
        when(mockMeasurementDao.findByDemographicLastUpdateAfterDate(TEST_DEMO_NO, after)).thenReturn(List.of(row));
        when(mockMeasurementDao.findByProviderDemographicLastUpdateDate("99", TEST_DEMO_NO, after, 2))
                .thenReturn(List.of(row));
        Calendar cutoff = Calendar.getInstance();
        cutoff.setTime(after);
        var pages = List.of(
                List.of(measurementManager.getMeasurement(mockLoggedInInfo, 61)),
                measurementManager.getCreatedAfterDateForSync(mockLoggedInInfo, after, 2, rows -> rows),
                measurementManager.getMeasurementByDemographicIdAfter(mockLoggedInInfo, TEST_DEMO_NO, after),
                measurementManager.getMeasurementsByProgramProviderDemographicDate(
                        mockLoggedInInfo, 11, "99", TEST_DEMO_NO, cutoff, 2));
        assertThat(pages).hasSize(4).allSatisfy(page -> assertThat(page).singleElement().satisfies(reading -> {
            assertThat(reading.getDateObserved().toInstant()).isEqualTo(java.time.Instant.parse("2026-11-01T05:30:00Z"));
            assertThat(reading.getCreateDate()).isEqualTo(created);
        }));
        assertThat(row.getDateObserved()).isEqualTo(later);
    }

    @Mock
    private MeasurementDao mockMeasurementDao;

    @Mock
    private MeasurementMapDao mockMeasurementMapDao;


    @Mock
    private PropertyDao mockPropertyDao;

    @Mock
    private MeasurementGroupStyleDao mockMeasurementGroupStyleDao;

    @Mock
    private io.github.carlos_emr.carlos.commn.dao.DemographicDao mockDemographicDao;

    @Mock
    private MeasurementsExtDao mockMeasurementsExtDao;

    @Nested
    class CorrectMeasurement {
        @Test
        void shouldRefuseCorrection_whenAnExtensionCannotArchiveAndReplace() {
            var manager = mock(MeasurementManager.class, CALLS_REAL_METHODS);
            var dao = mock(MeasurementDao.class, CALLS_REAL_METHODS);
            assertThatThrownBy(() -> manager.correctMeasurement(mockLoggedInInfo, 123, 61, reading -> reading))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> dao.findHistoryPage(123, "ECGT", 0, 1))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> dao.findForCorrection(123, 61)).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> dao.isArchived(123, 61)).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> dao.findArchivedForRetry(new Measurement())).isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        void shouldStopBeforeReading_whenPatientNoLongerExists() {
            assertThat(measurementManager.correctMeasurement(mockLoggedInInfo, 123, 61,
                    original -> { throw new AssertionError("Unexpected replacement"); })).isNull();
            verifyNoInteractions(mockMeasurementDao);
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {"id", "type", "patient", "provider"})
        void shouldRejectInvalidReplacementBeforeArchiving(String changed) {
            var deleted = mock(MeasurementsDeletedDao.class);
            injectDependency(measurementManager, "measurementsDeletedDao", deleted);
            injectDependency(measurementManager, "measurementsExtDao", mock(MeasurementsExtDao.class));
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            when(mockDemographicDao.lockForMerge(123)).thenReturn(true);
            var original = new Measurement(61);
            original.setDemographicId(123);
            original.setType("BP");
            when(mockMeasurementDao.findForCorrection(123, 61)).thenReturn(original);
            var replacement = changed.equals("id") ? new Measurement(62) : new Measurement();
            replacement.setDemographicId(changed.equals("patient") ? 124 : 123);
            replacement.setType(changed.equals("type") ? "WT" : "BP");
            replacement.setProviderNo(changed.equals("provider") ? "987654" : "999998");
            assertThatIllegalArgumentException().isThrownBy(() ->
                    measurementManager.correctMeasurement(mockLoggedInInfo, 123, 61, reading -> replacement));
            verifyNoInteractions(deleted);
            verify(mockMeasurementDao, never()).persist(any(Measurement.class));
            verify(mockMeasurementDao, never()).remove(original);
        }

        @Test
        @DisplayName("should allow correcting a reading whose only extensions are internal DST overlap offsets")
        void shouldAllowCorrection_whenOnlyInternalOverlapOffsetExtensionsExist() {
            var deleted = mock(MeasurementsDeletedDao.class);
            injectDependency(measurementManager, "measurementsDeletedDao", deleted);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            when(mockDemographicDao.lockForMerge(123)).thenReturn(true);
            when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(TimeZone.getTimeZone("America/Toronto"));

            long edtOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long estOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withLaterOffsetAtOverlap().toInstant().toEpochMilli();

            var original = new Measurement(61);
            original.setDemographicId(123);
            original.setType("BP");
            original.setImportedSourceProviderNo("");
            original.setDataField("120/80");
            original.setDateObserved(new Date(estOverlap));
            when(mockMeasurementDao.findForCorrection(123, 61)).thenReturn(original);

            MeasurementsExt obsOffset = new MeasurementsExt(61);
            org.springframework.test.util.ReflectionTestUtils.setField(obsOffset, "id", 501);
            obsOffset.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
            obsOffset.setVal("-04:00");
            when(mockMeasurementsExtDao.getMeasurementsExtByMeasurementId(61)).thenReturn(List.of(obsOffset));
            when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(61), MeasurementManagerImpl.OBSERVED_OFFSET))
                    .thenReturn(List.of(obsOffset));

            doAnswer(invocation -> {
                org.springframework.test.util.ReflectionTestUtils.setField(
                        invocation.getArgument(0, Measurement.class), "id", 62);
                return null;
            }).when(mockMeasurementDao).persist(any(Measurement.class));

            Measurement saved = measurementManager.correctMeasurement(mockLoggedInInfo, 123, 61, prior -> {
                assertThat(prior.getDateObserved().getTime()).isEqualTo(edtOverlap);
                assertThat(prior.getProviderNo()).isEmpty();
                Measurement replacement = new Measurement();
                replacement.setDemographicId(123);
                replacement.setType("BP");
                replacement.setProviderNo("999998");
                replacement.setDataField("122/80");
                replacement.setDateObserved(prior.getDateObserved());
                return replacement;
            });

            assertThat(saved).isNotNull();
            assertThat(saved.getDateObserved().getTime()).isEqualTo(edtOverlap);
            verify(deleted).persist(argThat((io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted archive) ->
                    archive != null
                            && Integer.valueOf(61).equals(archive.getOriginalId())
                            && "".equals(archive.getProviderNo())
                            && archive.getDateObserved() != null
                            && archive.getDateObserved().getTime() == edtOverlap));
            verify(mockMeasurementsExtDao, never()).remove(any());
            verify(mockMeasurementsExtDao).persist(argThat((MeasurementsExt ext) ->
                    ext != null
                            && Integer.valueOf(62).equals(ext.getMeasurementId())
                            && MeasurementManagerImpl.OBSERVED_OFFSET.equals(ext.getKeyVal())
                            && "-04:00".equals(ext.getVal())));
        }

        @Test
        @DisplayName("should distinguish archived DST overlap retries from the other occurrence of the repeated hour")
        void shouldDisambiguateArchivedRetry_whenOverlapOffsetDiffers() {
            when(mockDemographicDao.lockForMerge(123)).thenReturn(true);
            when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(TimeZone.getTimeZone("America/Toronto"));
            when(mockMeasurementDao.findForDeduplication(any(Measurement.class))).thenReturn(List.of());

            long edtOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long estOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withLaterOffsetAtOverlap().toInstant().toEpochMilli();

            Measurement archivedSource = new Measurement(61);
            archivedSource.setDemographicId(123);
            archivedSource.setProviderNo("999998");
            archivedSource.setType("BP");
            archivedSource.setDataField("120/80");
            archivedSource.setMeasuringInstruction("sitting position");
            archivedSource.setComments("overlap");
            // Simulate JDBC hydrating the DATETIME wall clock at the later EST offset.
            archivedSource.setDateObserved(new Date(estOverlap));
            var archived = new io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted(archivedSource);

            MeasurementsExt archivedObsOffset = new MeasurementsExt(61);
            archivedObsOffset.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
            archivedObsOffset.setVal("-04:00");
            when(mockMeasurementDao.findArchivedForRetry(any(Measurement.class))).thenReturn(List.of(archived));
            when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(61), MeasurementManagerImpl.OBSERVED_OFFSET))
                    .thenReturn(List.of(archivedObsOffset));

            // 1. Retrying the archived EDT (-04:00) reading must still fail with ArchivedReadingConflict.
            Measurement edtRetry = new Measurement();
            edtRetry.setDemographicId(123);
            edtRetry.setProviderNo("999998");
            edtRetry.setType("BP");
            edtRetry.setDataField("120/80");
            edtRetry.setMeasuringInstruction("sitting position");
            edtRetry.setComments("overlap");
            edtRetry.setDateObserved(new Date(edtOverlap));
            assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, edtRetry))
                    .isInstanceOf(MeasurementManager.ArchivedReadingConflict.class);
            verify(mockMeasurementDao, never()).persist(any(Measurement.class));

            // 2. A distinct reading taken an hour later at EST (-05:00) must succeed and store its -05:00 offset.
            doAnswer(invocation -> {
                org.springframework.test.util.ReflectionTestUtils.setField(
                        invocation.getArgument(0, Measurement.class), "id", 63);
                return null;
            }).when(mockMeasurementDao).persist(any(Measurement.class));

            Measurement estReading = new Measurement();
            estReading.setDemographicId(123);
            estReading.setProviderNo("999998");
            estReading.setType("BP");
            estReading.setDataField("120/80");
            estReading.setMeasuringInstruction("sitting position");
            estReading.setComments("overlap");
            estReading.setDateObserved(new Date(estOverlap));

            Measurement saved = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, estReading);
            assertThat(saved.getId()).isEqualTo(63);
            assertThat(saved.getDateObserved().getTime()).isEqualTo(estOverlap);
            verify(mockMeasurementsExtDao).persist(argThat((MeasurementsExt ext) ->
                    ext != null
                            && Integer.valueOf(63).equals(ext.getMeasurementId())
                            && MeasurementManagerImpl.OBSERVED_OFFSET.equals(ext.getKeyVal())
                            && "-05:00".equals(ext.getVal())));
        }

        @Test
        @DisplayName("should still block correction when any non-offset extension exists")
        void shouldRefuseCorrection_whenExternalExtensionExistsAlongsideOffset() {
            when(mockDemographicDao.lockForMerge(123)).thenReturn(true);
            var original = new Measurement(61);
            original.setDemographicId(123);
            original.setType("BP");
            when(mockMeasurementDao.findForCorrection(123, 61)).thenReturn(original);

            MeasurementsExt obsOffset = new MeasurementsExt(61);
            obsOffset.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
            obsOffset.setVal("-04:00");
            MeasurementsExt labExt = new MeasurementsExt(61);
            labExt.setKeyVal("lab_no");
            labExt.setVal("999");
            when(mockMeasurementsExtDao.getMeasurementsExtByMeasurementId(61)).thenReturn(List.of(obsOffset, labExt));

            assertThatThrownBy(() -> measurementManager.correctMeasurement(mockLoggedInInfo, 123, 61, reading -> reading))
                    .isInstanceOf(MeasurementManager.CorrectionConflict.class);
        }

        @Test
        @DisplayName("should tolerate duplicate measurementsExt offset rows without failing reads")
        void shouldTolerateDuplicateOffsetRows_whenReadingOverlapMeasurement() {
            when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(TimeZone.getTimeZone("America/Toronto"));
            long edtOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long estOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withLaterOffsetAtOverlap().toInstant().toEpochMilli();

            Measurement stored = createTestMeasurementWithId(88);
            stored.setProviderNo(null);
            stored.setDateObserved(new Date(estOverlap));
            when(mockMeasurementDao.find(Integer.valueOf(88))).thenReturn(stored);

            MeasurementsExt first = new MeasurementsExt(88);
            first.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
            first.setVal("-04:00");
            MeasurementsExt duplicate = new MeasurementsExt(88);
            duplicate.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
            duplicate.setVal("-04:00");
            when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(88), MeasurementManagerImpl.OBSERVED_OFFSET))
                    .thenReturn(List.of(first, duplicate));

            Measurement result = measurementManager.getMeasurement(mockLoggedInInfo, 88);
            assertThat(result.getProviderNo()).isNull();
            assertThat(result.getDateObserved().getTime()).isEqualTo(edtOverlap);
        }

        @Test
        @DisplayName("should cover defensive branches across correction, archived retry, and overlap offset reads")
        void shouldHandleDefensivePaths_whenOptionalExtensionOrArchiveFieldsVary() {
            var deleted = mock(MeasurementsDeletedDao.class);
            injectDependency(measurementManager, "measurementsDeletedDao", deleted);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            TimeZone toronto = TimeZone.getTimeZone("America/Toronto");
            when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(toronto);
            long edtOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long estOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withLaterOffsetAtOverlap().toInstant().toEpochMilli();

            // 1. restoreOverlapOffsets with a null element alongside an overlap row, and null extension list for ENTERED_OFFSET
            Measurement overlapRow = createTestMeasurementWithId(89);
            overlapRow.setDemographicId(123);
            overlapRow.setProviderNo("999998");
            overlapRow.setType("BP");
            overlapRow.setDataField("120/80");
            overlapRow.setMeasuringInstruction("sitting position");
            overlapRow.setComments("overlap");
            overlapRow.setDateObserved(new Date(estOverlap));
            overlapRow.setCreateDate(new Date(estOverlap));
            when(mockDemographicDao.lockForMerge(123)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(any(Measurement.class)))
                    .thenReturn(java.util.Arrays.asList(null, overlapRow));
            MeasurementsExt obs = new MeasurementsExt(89);
            obs.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
            obs.setVal("-04:00");
            when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(89), MeasurementManagerImpl.OBSERVED_OFFSET))
                    .thenReturn(List.of(obs));
            when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(89), MeasurementManagerImpl.ENTERED_OFFSET))
                    .thenReturn(null);
            Measurement overlapCandidate = new Measurement();
            overlapCandidate.setDemographicId(123);
            overlapCandidate.setProviderNo("999998");
            overlapCandidate.setType("BP");
            overlapCandidate.setDataField("120/80");
            overlapCandidate.setMeasuringInstruction("sitting position");
            overlapCandidate.setComments("overlap");
            overlapCandidate.setDateObserved(new Date(edtOverlap));
            Measurement matched = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, overlapCandidate);
            assertThat(matched.getId()).isEqualTo(89);
            assertThat(matched.getDateObserved().getTime()).isEqualTo(edtOverlap);

            // 2. addMeasurementUnlessStored with null archivedRows and non-matching archived identity variants
            when(mockMeasurementDao.findForDeduplication(any(Measurement.class))).thenReturn(List.of());
            Measurement candidate = new Measurement();
            candidate.setDemographicId(123);
            candidate.setProviderNo("999998");
            candidate.setType("BP");
            candidate.setDataField("120/80");
            candidate.setMeasuringInstruction("sitting position");
            candidate.setComments("note");
            candidate.setDateObserved(new Date(1770000000000L));
            when(mockMeasurementDao.findArchivedForRetry(any(Measurement.class))).thenReturn(null);
            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, candidate)).isSameAs(candidate);

            var diffDemo = archivedCopy(999, 124, "999998", "BP", "120/80", "sitting position", "note", 1770000000000L);
            var diffProv = archivedCopy(999, 123, "888888", "BP", "120/80", "sitting position", "note", 1770000000000L);
            var diffType = archivedCopy(999, 123, "999998", "WT", "120/80", "sitting position", "note", 1770000000000L);
            var diffData = archivedCopy(999, 123, "999998", "BP", "130/85", "sitting position", "note", 1770000000000L);
            var diffInst = archivedCopy(999, 123, "999998", "BP", "120/80", "standing", "note", 1770000000000L);
            var diffComm = archivedCopy(999, 123, "999998", "BP", "120/80", "sitting position", "other", 1770000000000L);
            var diffDate = archivedCopy(999, 123, "999998", "BP", "120/80", "sitting position", "note", 1770000005000L);
            var noOriginalId = archivedCopy(null, 123, "999998", "BP", "120/80", "sitting position", "note", 1770000005000L);
            when(mockMeasurementDao.findArchivedForRetry(any(Measurement.class))).thenReturn(
                    java.util.Arrays.asList(null, diffDemo, diffProv, diffType, diffData, diffInst, diffComm, diffDate, noOriginalId));
            Measurement candidate2 = new Measurement();
            candidate2.setDemographicId(123);
            candidate2.setProviderNo("999998");
            candidate2.setType("BP");
            candidate2.setDataField("120/80");
            candidate2.setMeasuringInstruction("sitting position");
            candidate2.setComments("note");
            candidate2.setDateObserved(new Date(1770000000000L));
            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, candidate2)).isSameAs(candidate2);

            // 3. correctMeasurement with ENTERED_OFFSET, null extensions list, null replacement dates, null caller providerNo, and null measurementsExtDao
            Measurement orig = new Measurement(70);
            orig.setDemographicId(123);
            orig.setType("BP");
            orig.setProviderNo("999998");
            orig.setDataField("120/80");
            when(mockMeasurementDao.findForCorrection(123, 70)).thenReturn(orig);

            MeasurementsExt entryExtWithoutId = new MeasurementsExt(70);
            entryExtWithoutId.setKeyVal(MeasurementManagerImpl.ENTERED_OFFSET);
            entryExtWithoutId.setVal("-04:00");
            when(mockMeasurementsExtDao.getMeasurementsExtByMeasurementId(70)).thenReturn(List.of(entryExtWithoutId));
            Measurement savedNoDates = measurementManager.correctMeasurement(mockLoggedInInfo, 123, 70, prior -> {
                Measurement r = new Measurement();
                r.setDemographicId(123);
                r.setType("BP");
                r.setProviderNo("999998");
                r.setDataField("118/78");
                r.setDateObserved(null);
                r.setCreateDate(null);
                return r;
            });
            assertThat(savedNoDates).isNotNull();

            // Null extension element blocks correction as non-offset extension
            when(mockMeasurementsExtDao.getMeasurementsExtByMeasurementId(70))
                    .thenReturn(java.util.Collections.singletonList(null));
            assertThatThrownBy(() -> measurementManager.correctMeasurement(mockLoggedInInfo, 123, 70, prior -> prior))
                    .isInstanceOf(MeasurementManager.CorrectionConflict.class);

            // Null extensions list from DAO succeeds cleanly and null caller providerNo triggers replacement validation refusal
            when(mockMeasurementsExtDao.getMeasurementsExtByMeasurementId(70)).thenReturn(null);
            Measurement savedWithNullExtensions = measurementManager.correctMeasurement(mockLoggedInInfo, 123, 70, prior -> {
                Measurement r = new Measurement();
                r.setDemographicId(123);
                r.setType("BP");
                r.setProviderNo("999998");
                r.setDataField("117/77");
                return r;
            });
            assertThat(savedWithNullExtensions).isNotNull();

            var noProviderCaller = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
            when(noProviderCaller.getLoggedInProviderNo()).thenReturn(null);
            assertThatThrownBy(() -> measurementManager.correctMeasurement(noProviderCaller, 123, 70, prior -> {
                Measurement r = new Measurement();
                r.setDemographicId(123);
                r.setType("BP");
                r.setProviderNo("999998");
                r.setDataField("118/78");
                return r;
            })).isInstanceOf(IllegalArgumentException.class);

            // Null measurementsExtDao on manager still allows correction
            org.springframework.test.util.ReflectionTestUtils.setField(measurementManager, "measurementsExtDao", null);
            Measurement savedWithoutExtDao = measurementManager.correctMeasurement(mockLoggedInInfo, 123, 70, prior -> {
                Measurement r = new Measurement();
                r.setDemographicId(123);
                r.setType("BP");
                r.setProviderNo("999998");
                r.setDataField("116/76");
                r.setCreateDate(new Date(1770000000000L));
                return r;
            });
            assertThat(savedWithoutExtDao).isNotNull();
        }

        private io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted archivedCopy(
                Integer originalId, Integer demo, String prov, String type, String data, String inst,
                String comments, long observedMillis) {
            Measurement m = originalId == null ? new Measurement() : new Measurement(originalId);
            m.setDemographicId(demo);
            m.setProviderNo(prov);
            m.setType(type);
            m.setDataField(data);
            m.setMeasuringInstruction(inst);
            m.setComments(comments);
            m.setDateObserved(new Date(observedMillis));
            return new io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted(m);
        }
    }

    /** The MeasurementManagerImpl instance under test. */
    private MeasurementManagerImpl measurementManager;

    /**
     * Sets up the test environment before each test method.
     *
     * <p>This method performs the following setup:</p>
     * <ol>
     *   <li>Registers mocks with SpringUtils for static bean lookups (PropertyDao, MeasurementGroupStyleDao)</li>
     *   <li>Creates the manager instance and injects all dependencies via reflection</li>
     * </ol>
     *
     * <p><b>Note:</b> SecurityInfoManager is already registered by MeasurementUnitTestBase.
     * LogAction and SpringUtils mocking is handled by CarlosUnitTestBase.</p>
     */
    @BeforeEach
    void setUp() {
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("r"), anyString())).thenReturn(true);
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        // Register mocks for SpringUtils.getBean() lookups used in getDShtml, isProperty, findGroupId, etc.
        registerMock(PropertyDao.class, mockPropertyDao);
        registerMock(MeasurementGroupStyleDao.class, mockMeasurementGroupStyleDao);

        // Create manager instance
        measurementManager = new MeasurementManagerImpl();

        // Inject @Autowired dependencies via reflection
        injectDependency(measurementManager, "measurementDao", mockMeasurementDao);
        injectDependency(measurementManager, "measurementMapDao", mockMeasurementMapDao);
        injectDependency(measurementManager, "measurementsExtDao", mockMeasurementsExtDao);
        injectDependency(measurementManager, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(measurementManager, "propertyDao", mockPropertyDao);
        injectDependency(measurementManager, "measurementGroupStyleDao", mockMeasurementGroupStyleDao);
        measurementManager.setDemographicDao(mockDemographicDao);
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getMeasurement(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer)}.
     *
     * <p>Verifies single-measurement retrieval by ID with conditional audit logging.</p>
     */
    @Nested
    @DisplayName("getMeasurement")
    @Tag("read")
    class GetMeasurement {

        @Test
        @DisplayName("should return measurement when valid ID is provided")
        void shouldReturnMeasurement_whenValidIdProvided() {
            // Given
            Measurement expected = createTestMeasurementWithId(TEST_MEASUREMENT_ID);
            when(mockMeasurementDao.find(TEST_MEASUREMENT_ID)).thenReturn(expected);

            // When
            Measurement result = measurementManager.getMeasurement(mockLoggedInInfo, TEST_MEASUREMENT_ID);

            // Then
            assertThat(result).isNotNull();
            assertThat(result).isSameAs(expected);
        }

        @Test
        @DisplayName("should return null when measurement not found")
        void shouldReturnNull_whenMeasurementNotFound() {
            // Given
            when(mockMeasurementDao.find(999)).thenReturn(null);

            // When
            Measurement result = measurementManager.getMeasurement(mockLoggedInInfo, 999);

            // Then
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("should delegate to DAO find method with correct ID")
        void shouldDelegateToDao_withCorrectId() {
            // Given
            when(mockMeasurementDao.find(TEST_MEASUREMENT_ID)).thenReturn(createTestMeasurementWithId(TEST_MEASUREMENT_ID));

            // When
            measurementManager.getMeasurement(mockLoggedInInfo, TEST_MEASUREMENT_ID);

            // Then
            verify(mockMeasurementDao).find(TEST_MEASUREMENT_ID);
        }

        @Test
        @DisplayName("should handle null ID gracefully")
        void shouldReturnNull_whenIdIsNull() {
            // Given
            when(mockMeasurementDao.find((Object) null)).thenReturn(null);

            // When
            Measurement result = measurementManager.getMeasurement(mockLoggedInInfo, null);

            // Then
            assertThat(result).isNull();
            verify(mockMeasurementDao).find((Object) null);
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getCreatedAfterDate(io.github.carlos_emr.carlos.utility.LoggedInInfo, Date, int)}.
     *
     * <p>Verifies paginated retrieval of measurements created after a given date.</p>
     */
    @Nested
    @DisplayName("getCreatedAfterDate")
    @Tag("read")
    class GetCreatedAfterDate {

        @Test
        @DisplayName("should return measurements created after the specified date")
        void shouldReturnMeasurements_whenCreatedAfterDate() {
            // Given
            Date cutoffDate = new Date();
            int itemsToReturn = 10;
            List<Measurement> expected = List.of(
                    createTestMeasurementWithId(1),
                    createTestMeasurementWithId(2)
            );
            when(mockMeasurementDao.findByCreateDate(cutoffDate, itemsToReturn)).thenReturn(expected);

            // When
            List<Measurement> results = measurementManager.getCreatedAfterDate(mockLoggedInInfo, cutoffDate, itemsToReturn);

            // Then
            assertThat(results).hasSize(2);
            assertThat(results).isSameAs(expected);
        }

        @Test
        @DisplayName("should return empty list when no measurements created after date")
        void shouldReturnEmptyList_whenNoneCreatedAfterDate() {
            // Given
            Date futureDate = new Date(System.currentTimeMillis() + 86400000L);
            when(mockMeasurementDao.findByCreateDate(futureDate, 10)).thenReturn(Collections.emptyList());

            // When
            List<Measurement> results = measurementManager.getCreatedAfterDate(mockLoggedInInfo, futureDate, 10);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("should delegate to DAO with correct parameters")
        void shouldDelegateToDao_withCorrectParameters() {
            // Given
            Date cutoffDate = new Date();
            int itemsToReturn = 25;
            when(mockMeasurementDao.findByCreateDate(cutoffDate, itemsToReturn)).thenReturn(Collections.emptyList());

            // When
            measurementManager.getCreatedAfterDate(mockLoggedInInfo, cutoffDate, itemsToReturn);

            // Then
            verify(mockMeasurementDao).findByCreateDate(cutoffDate, itemsToReturn);
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getMeasurementByType(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer, List)}.
     *
     * <p>Verifies retrieval of measurements filtered by type codes for a given patient.</p>
     */
    @Nested
    @DisplayName("getMeasurementByType")
    @Tag("read")
    class GetMeasurementByType {



        @Test
        @DisplayName("should return measurements matching the requested types")
        void shouldReturnMeasurements_whenValidTypesProvided() {
            // Given
            List<String> types = List.of(TEST_TYPE_BP, TEST_TYPE_WT);
            List<Measurement> expected = List.of(
                    createTestMeasurement(TEST_TYPE_BP, "120/80"),
                    createTestMeasurement(TEST_TYPE_WT, "75.0")
            );
            when(mockMeasurementDao.findByType(TEST_DEMO_NO, types)).thenReturn(expected);

            // When
            List<Measurement> results = measurementManager.getMeasurementByType(mockLoggedInInfo, TEST_DEMO_NO, types);

            // Then
            assertThat(results).hasSize(2);
            assertThat(results).isSameAs(expected);
        }

        @Test
        @DisplayName("should return empty list when no measurements of requested type exist")
        void shouldReturnEmptyList_whenNoMeasurementsOfType() {
            // Given
            List<String> types = List.of("NONEXISTENT");
            when(mockMeasurementDao.findByType(TEST_DEMO_NO, types)).thenReturn(Collections.emptyList());

            // When
            List<Measurement> results = measurementManager.getMeasurementByType(mockLoggedInInfo, TEST_DEMO_NO, types);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("should delegate to DAO with correct demographic ID and types")
        void shouldDelegateToDao_withCorrectParameters() {
            // Given
            List<String> types = List.of(TEST_TYPE_HT);
            when(mockMeasurementDao.findByType(TEST_DEMO_NO, types)).thenReturn(Collections.emptyList());

            // When
            measurementManager.getMeasurementByType(mockLoggedInInfo, TEST_DEMO_NO, types);

            // Then
            verify(mockMeasurementDao).findByType(TEST_DEMO_NO, types);
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getMeasurementByDemographicIdAfter(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer, Date)}.
     *
     * Checks retrieval for the requested patient and date.
     */
    @Nested
    @DisplayName("getMeasurementByDemographicIdAfter (patient-scoped)")
    @Tag("read")
    class GetMeasurementByDemographicIdAfter {

        @Test
        @DisplayName("should return measurements when the chart is readable")
        void shouldReturnMeasurements_whenChartIsReadable() {
            // Given
            Date updateAfter = new Date();

            List<Measurement> expected = List.of(createTestMeasurementWithId(1));


            when(mockMeasurementDao.findByDemographicLastUpdateAfterDate(TEST_DEMO_NO, updateAfter)).thenReturn(expected);

            // When
            List<Measurement> results = measurementManager.getMeasurementByDemographicIdAfter(
                    mockLoggedInInfo, TEST_DEMO_NO, updateAfter);

            // Then
            assertThat(results).hasSize(1);
            assertThat(results).isSameAs(expected);
        }

    }

    /**
     * Tests for {@link MeasurementManagerImpl#getLatestMeasurementsByDemographicIdObservedAfter(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer, Date)}.
     *
     */
    @Nested
    @DisplayName("Patient-specific measurement access")
    @Tag("read")
    class PatientMeasurementAccess {
        @Test
        void shouldReturnLatestMeasurements_whenChartIsReadable() {
            Date observed = new Date(1000);
            Measurement first = createTestMeasurementWithId(1);
            first.setType("HT");
            first.setDateObserved(new Date(2000));
            Measurement second = createTestMeasurementWithId(2);
            second.setType("WT");
            second.setDateObserved(new Date(3000));
            Measurement tie = createTestMeasurementWithId(3);
            tie.setType("HT");
            tie.setDateObserved(new Date(2000));
            when(mockMeasurementDao.findObservedSince(TEST_DEMO_NO, observed)).thenReturn(List.of(first, second, tie));

            assertThat(measurementManager.getLatestMeasurementsByDemographicIdObservedAfter(
                    mockLoggedInInfo, TEST_DEMO_NO, observed)).containsExactly(second, tie);
            assertThat(measurementManager.getLatestMeasurementsByDemographicIdObservedAfter(
                    mockLoggedInInfo, TEST_DEMO_NO, new Date(4000))).isEmpty();
        }

        @Test
        void shouldWithholdLatestAndHistoricalVitals_whenChartIsRestricted() {
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, TEST_DEMO_NO)).thenReturn(false);
            assertThatThrownBy(() -> measurementManager.getLatestMeasurementsByDemographicIdObservedAfter(
                    mockLoggedInInfo, TEST_DEMO_NO, new Date())).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> measurementManager.getMeasurementByType(mockLoggedInInfo, TEST_DEMO_NO,
                    List.of(TEST_TYPE_HT, TEST_TYPE_WT))).isInstanceOf(SecurityException.class);

            verifyNoInteractions(mockMeasurementDao);
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getMeasurementMaps()}.
     *
     * <p>Verifies retrieval of all measurement map configurations (no security context required).</p>
     */
    @Nested
    @DisplayName("getMeasurementMaps")
    @Tag("read")
    class GetMeasurementMaps {

        @Test
        @DisplayName("should return all measurement maps")
        void shouldReturnAllMaps_whenQueried() {
            // Given
            List<MeasurementMap> expected = List.of(
                    createTestMeasurementMap("BP", "8462-4", "Blood Pressure"),
                    createTestMeasurementMap("WT", "3141-9", "Weight")
            );
            when(mockMeasurementMapDao.getAllMaps()).thenReturn(expected);

            // When
            List<MeasurementMap> results = measurementManager.getMeasurementMaps();

            // Then
            assertThat(results).hasSize(2);
            assertThat(results).isSameAs(expected);
        }

        @Test
        @DisplayName("should return empty list when no maps exist")
        void shouldReturnEmptyList_whenNoMapsExist() {
            // Given
            when(mockMeasurementMapDao.getAllMaps()).thenReturn(Collections.emptyList());

            // When
            List<MeasurementMap> results = measurementManager.getMeasurementMaps();

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("should delegate to MeasurementMapDao")
        void shouldDelegateToMeasurementMapDao() {
            // Given
            when(mockMeasurementMapDao.getAllMaps()).thenReturn(Collections.emptyList());

            // When
            measurementManager.getMeasurementMaps();

            // Then
            verify(mockMeasurementMapDao).getAllMaps();
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#addMeasurementUnlessStored}: the REST retry path.
     */
    @Nested
    @DisplayName("addMeasurementUnlessStored")
    @Tag("create")
    class AddMeasurementUnlessStored {

        @Test
        @DisplayName("should lock the scalar patient PK before deduplication lookup, then insert and audit")
        void shouldLockPatientBeforeLookup_whenNoIdenticalReadingStored() {
            Measurement measurement = createTestMeasurement();
            measurement.setDemographicId(4321);
            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(measurement)).thenReturn(List.of());
            doAnswer(invocation -> {
                org.springframework.test.util.ReflectionTestUtils.setField(
                        invocation.getArgument(0, Measurement.class), "id", 77);
                return null;
            }).when(mockMeasurementDao).persist(measurement);

            Measurement result = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, measurement);

            // The scalar PK lock serializes overlapping identical requests without locking eager joins.
            var order = inOrder(mockDemographicDao, mockMeasurementDao);
            order.verify(mockDemographicDao).lockForMerge(4321);
            order.verify(mockMeasurementDao).findForDeduplication(measurement);
            order.verify(mockMeasurementDao).findArchivedForRetry(measurement);
            order.verify(mockMeasurementDao).persist(measurement);
            verify(mockDemographicDao, never()).findForUpdate(any());
            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                    org.mockito.ArgumentMatchers.eq(mockLoggedInInfo),
                    org.mockito.ArgumentMatchers.eq("MeasurementManager.addMeasurement"),
                    org.mockito.ArgumentMatchers.eq(io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT),
                    org.mockito.ArgumentMatchers.eq("77"),
                    org.mockito.ArgumentMatchers.eq("4321"),
                    org.mockito.ArgumentMatchers.eq("id=77")));
            assertThat(result).isSameAs(measurement);
        }

        @Test
        void shouldResolveStaticPropertyLookup_forMissingAndConfiguredValues() {
            when(mockPropertyDao.checkByName("clinical.default")).thenReturn(null);
            assertThat(MeasurementManager.getPropertyValue("clinical.default")).isNull();
            Property configured = new Property();
            configured.setValue("mmHg");
            when(mockPropertyDao.checkByName("clinical.default")).thenReturn(configured);
            assertThat(MeasurementManager.getPropertyValue("clinical.default")).isEqualTo("mmHg");
        }

        @Test
        @DisplayName("should return the identical stored reading, audit the retry access, and insert nothing")
        void shouldReturnStoredReading_whenIdenticalReadingStored() {
            Date observed = new Date(1_770_000_000_000L);
            Measurement measurement = createTestMeasurement();
            measurement.setDemographicId(4321);
            measurement.setMeasuringInstruction("sitting position");
            measurement.setComments("dose 1 mg");
            measurement.setDateObserved(observed);

            Measurement stored = createTestMeasurementWithId(TEST_MEASUREMENT_ID);
            stored.setDemographicId(4321);
            stored.setMeasuringInstruction("sitting position");
            stored.setComments("dose 1 mg");
            stored.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(measurement)).thenReturn(List.of(stored));

            Measurement result = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, measurement);

            assertThat(result).isSameAs(stored);
            verify(mockMeasurementDao, never()).findArchivedForRetry(any());
            verify(mockMeasurementDao, never()).persist(any());
            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                    org.mockito.ArgumentMatchers.eq(mockLoggedInInfo),
                    org.mockito.ArgumentMatchers.eq("MeasurementManager.addMeasurementUnlessStored.existing"),
                    org.mockito.ArgumentMatchers.eq(io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT),
                    org.mockito.ArgumentMatchers.eq(String.valueOf(TEST_MEASUREMENT_ID)),
                    org.mockito.ArgumentMatchers.eq("4321"),
                    org.mockito.ArgumentMatchers.eq("id=" + TEST_MEASUREMENT_ID)));
            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                    any(), org.mockito.ArgumentMatchers.eq("MeasurementManager.addMeasurement"),
                    any(), any(), any(), any()), never());
        }

        @Test
        @DisplayName("should insert a new reading when DAO candidates differ by case, trailing spaces, patient, type, or timestamp")
        void shouldInsertNewReading_whenStoredCandidateDiffersByCaseOrSpaceOrTimestamp() {
            Date observed = new Date(1_770_000_000_000L);
            Measurement candidate = createTestMeasurement("NOTES", "Pos");
            candidate.setDemographicId(4321);
            candidate.setMeasuringInstruction("Standing");
            candidate.setComments("dose 1 Mg");
            candidate.setDateObserved(observed);

            Measurement differentPatient = createTestMeasurementWithId(9);
            differentPatient.setDemographicId(9999);
            differentPatient.setType("NOTES");
            differentPatient.setDataField("Pos");
            differentPatient.setMeasuringInstruction("Standing");
            differentPatient.setComments("dose 1 Mg");
            differentPatient.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement differentTypeCase = createTestMeasurementWithId(10);
            differentTypeCase.setDemographicId(4321);
            differentTypeCase.setType("notes");
            differentTypeCase.setDataField("Pos");
            differentTypeCase.setMeasuringInstruction("Standing");
            differentTypeCase.setComments("dose 1 Mg");
            differentTypeCase.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement differentCommentCase = createTestMeasurementWithId(11);
            differentCommentCase.setDemographicId(4321);
            differentCommentCase.setType("NOTES");
            differentCommentCase.setDataField("Pos");
            differentCommentCase.setMeasuringInstruction("Standing");
            differentCommentCase.setComments("dose 1 mg");
            differentCommentCase.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement trailingSpaceComment = createTestMeasurementWithId(12);
            trailingSpaceComment.setDemographicId(4321);
            trailingSpaceComment.setType("NOTES");
            trailingSpaceComment.setDataField("Pos");
            trailingSpaceComment.setMeasuringInstruction("Standing");
            trailingSpaceComment.setComments("dose 1 Mg ");
            trailingSpaceComment.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement differentValue = createTestMeasurementWithId(13);
            differentValue.setDemographicId(4321);
            differentValue.setType("NOTES");
            differentValue.setDataField("pos");
            differentValue.setMeasuringInstruction("Standing");
            differentValue.setComments("dose 1 Mg");
            differentValue.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement differentInstruction = createTestMeasurementWithId(14);
            differentInstruction.setDemographicId(4321);
            differentInstruction.setType("NOTES");
            differentInstruction.setDataField("Pos");
            differentInstruction.setMeasuringInstruction("standing");
            differentInstruction.setComments("dose 1 Mg");
            differentInstruction.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement differentTimestamp = createTestMeasurementWithId(15);
            differentTimestamp.setDemographicId(4321);
            differentTimestamp.setType("NOTES");
            differentTimestamp.setDataField("Pos");
            differentTimestamp.setMeasuringInstruction("Standing");
            differentTimestamp.setComments("dose 1 Mg");
            differentTimestamp.setDateObserved(new java.sql.Timestamp(observed.getTime() + 1_000L));

            Measurement nullTimestamp = createTestMeasurementWithId(16);
            nullTimestamp.setDemographicId(4321);
            nullTimestamp.setType("NOTES");
            nullTimestamp.setDataField("Pos");
            nullTimestamp.setMeasuringInstruction("Standing");
            nullTimestamp.setComments("dose 1 Mg");
            nullTimestamp.setDateObserved(null);

            java.util.List<Measurement> candidates = new java.util.ArrayList<>(List.of(
                    differentPatient,
                    differentTypeCase,
                    differentCommentCase,
                    trailingSpaceComment,
                    differentValue,
                    differentInstruction,
                    differentTimestamp,
                    nullTimestamp));
            candidates.add(0, null);

            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(candidate)).thenReturn(candidates);

            Measurement result = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, candidate);

            assertThat(result).isSameAs(candidate);
            verify(mockMeasurementDao).persist(candidate);
        }

        @Test
        void shouldRecordDistinctAuthors_whenTwoProvidersSubmitTheSameDatedReading() {
            Date observed = new Date(1_770_000_000_000L);
            Measurement submitted = createTestMeasurement();
            Measurement previous = createTestMeasurementWithId(TEST_MEASUREMENT_ID);
            submitted.setDemographicId(4321);
            previous.setDemographicId(4321);
            submitted.setProviderNo("111");
            previous.setProviderNo("222");
            submitted.setDateObserved(observed);
            previous.setDateObserved(new java.sql.Timestamp(observed.getTime()));
            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(submitted)).thenReturn(List.of(previous));
            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, submitted)).isSameAs(submitted);
            verify(mockMeasurementDao).persist(submitted);
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {"type", "instruction", "comments", "no-results"})
        void shouldKeepDistinctReadings_whenRetryMetadataDiffers(String difference) {
            Measurement submitted = createTestMeasurement();
            Measurement prior = createTestMeasurementWithId(TEST_MEASUREMENT_ID);
            submitted.setDemographicId(4321);
            prior.setDemographicId(4321);
            switch (difference) {
                case "type" -> prior.setType("ALT");
                case "instruction" -> prior.setMeasuringInstruction("FAKE alternate position");
                case "comments" -> prior.setComments("FAKE different comment");
            }
            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(submitted))
                    .thenReturn(difference.equals("no-results") ? null : List.of(prior));
            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, submitted)).isSameAs(submitted);
            verify(mockMeasurementDao).persist(submitted);
        }

        @Test
        @DisplayName("should handle null DAO candidate list and null dateObserved pairs cleanly")
        void shouldHandleNullStoredListAndNullTimestamps_whenDeduplicating() {
            Measurement first = createTestMeasurement();
            first.setDemographicId(4321);
            first.setDateObserved(null);
            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(same(first))).thenReturn(null);

            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, first)).isSameAs(first);
            verify(mockMeasurementDao).persist(first);

            Measurement undatedCandidate = createTestMeasurement();
            undatedCandidate.setDemographicId(4321);
            undatedCandidate.setDateObserved(null);
            Measurement undatedStored = createTestMeasurementWithId(88);
            undatedStored.setDemographicId(4321);
            undatedStored.setDateObserved(null);
            when(mockMeasurementDao.findForDeduplication(same(undatedCandidate)))
                    .thenReturn(List.of(undatedStored));

            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, undatedCandidate))
                    .isSameAs(undatedStored);
        }

        @Test
        @DisplayName("should reject non-transient or malformed inputs without mutating caller Measurement or locking patient")
        void shouldRejectNonTransientOrMalformedInputsWithoutMutatingEntity_whenDeduplicating() {
            Measurement firstCandidate = createTestMeasurement();
            assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(null, firstCandidate))
                    .isInstanceOf(NullPointerException.class);
            Measurement secondCandidate = createTestMeasurement();
            assertThatThrownBy(() -> measurementManager.addMeasurement(null, secondCandidate))
                    .isInstanceOf(NullPointerException.class);

            Measurement alreadyPersisted = createTestMeasurementWithId(99);
            alreadyPersisted.setProviderNo(null);
            assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, alreadyPersisted))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("transient");
            assertThat(alreadyPersisted.getProviderNo()).isNull();

            Measurement badProviderWithDate = createTestMeasurement();
            Date rawObserved = new Date(1_770_000_000_789L);
            badProviderWithDate.setDateObserved(rawObserved);
            badProviderWithDate.setMeasuringInstruction(null);
            org.springframework.test.util.ReflectionTestUtils.setField(badProviderWithDate, "providerNo", "12\uD800");
            assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, badProviderWithDate))
                    .isInstanceOf(IllegalArgumentException.class);
            // Caller entity must remain completely unmutated when validation rejects the call.
            assertThat(badProviderWithDate.getDateObserved()).isSameAs(rawObserved);
            assertThat(badProviderWithDate.getMeasuringInstruction()).isNull();

            java.util.Calendar julianLeap = java.util.Calendar.getInstance(java.util.TimeZone.getDefault(), java.util.Locale.US);
            julianLeap.clear();
            julianLeap.set(1500, java.util.Calendar.FEBRUARY, 29, 12, 0, 0);
            long julianLeapMillis = julianLeap.getTimeInMillis();

            for (java.util.function.Consumer<Measurement> corruptor : java.util.List.<java.util.function.Consumer<Measurement>>of(
                    m -> m.setDemographicId(0),
                    m -> m.setType(" "),
                    m -> m.setType("B\u0000P"),
                    m -> m.setDataField(""),
                    m -> m.setDataField("120\uDFFF"),
                    m -> m.setDateObserved(new Date(Long.MIN_VALUE)),
                    m -> m.setDateObserved(new Date(-30_610_224_000_000L)),
                    m -> m.setDateObserved(new Date(julianLeapMillis)),
                    m -> org.springframework.test.util.ReflectionTestUtils.setField(m, "measuringInstruction", "sit\nstand"),
                    m -> org.springframework.test.util.ReflectionTestUtils.setField(m, "comments", "bad\u0007comment"))) {
                Measurement invalid = createTestMeasurement();
                corruptor.accept(invalid);
                assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, invalid))
                        .isInstanceOf(IllegalArgumentException.class);
            }
            verify(mockDemographicDao, never()).lockForMerge(any());
        }

        @Test
        @DisplayName("should normalize null providerNo to empty string and use persistence database TimeZone")
        void shouldUseDatabaseTimeZone_whenNormalizingAndDeduplicatingTimestamps() {
            java.util.TimeZone persistenceZone = java.util.TimeZone.getTimeZone("America/Toronto");
            when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(persistenceZone);

            // 2026-11-01 01:30:00 EDT (-04:00) vs EST (-05:00) autumn fall-back overlap in America/Toronto:
            long summerOverlap = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long winterHydrated = java.time.ZonedDateTime.of(
                    2026, 11, 1, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withLaterOffsetAtOverlap().toInstant().toEpochMilli();
            assertThat(summerOverlap).isNotEqualTo(winterHydrated);

            java.util.TimeZone savedDefault = java.util.TimeZone.getDefault();
            try {
                // Run JVM in UTC while persistence layer uses America/Toronto:
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));

                Measurement stored = createTestMeasurementWithId(71);
                stored.setDemographicId(4321);
                stored.setProviderNo("");
                stored.setMeasuringInstruction("");
                stored.setDateObserved(new Date(winterHydrated));

                org.mockito.Mockito.doAnswer(invocation -> {
                    org.springframework.test.util.ReflectionTestUtils.setField(invocation.getArgument(0, Measurement.class), "id", 72);
                    return null;
                }).when(mockMeasurementDao).persist(any(Measurement.class));

                Measurement candidate = createTestMeasurement();
                candidate.setDemographicId(4321);
                candidate.setProviderNo(null);
                candidate.setMeasuringInstruction(null);
                candidate.setDateObserved(new Date(summerOverlap + 450L));

                when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
                when(mockMeasurementDao.findForDeduplication(same(candidate)))
                        .thenReturn(List.of(stored));

                Measurement result = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, candidate);
                assertThat(result).isSameAs(candidate);
                assertThat(candidate.getProviderNo()).isEmpty();
                assertThat(candidate.getMeasuringInstruction()).isEmpty();
                assertThat(candidate.getDateObserved().getTime()).isEqualTo(summerOverlap);

                stored.setImportedSourceProviderNo("");
                MeasurementsExt offset = new MeasurementsExt(71);
                offset.setKeyVal(MeasurementManagerImpl.OBSERVED_OFFSET);
                offset.setVal("-04:00");
                when(mockMeasurementsExtDao.findByMeasurementIdsAndKey(List.of(71), MeasurementManagerImpl.OBSERVED_OFFSET))
                        .thenReturn(List.of(offset));
                Measurement retry = createTestMeasurement();
                retry.setDemographicId(4321);
                retry.setProviderNo(null);
                retry.setMeasuringInstruction(null);
                retry.setDateObserved(new Date(summerOverlap));
                when(mockMeasurementDao.findForDeduplication(same(retry))).thenReturn(List.of(stored));
                Measurement match = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, retry);
                assertThat(match.getId()).isEqualTo(71);
                assertThat(match.getProviderNo()).isEmpty();
                verify(mockMeasurementDao, never()).persist(same(retry));

                // Non-deduplicating addMeasurement truncates milliseconds without shifting earlier-offset overlap hours:
                Measurement direct = createTestMeasurement();
                direct.setDateObserved(new Date(summerOverlap + 750L));
                direct.setCreateDate(new Date(summerOverlap + 750L));
                Measurement persistedDirect = measurementManager.addMeasurement(mockLoggedInInfo, direct);
                assertThat(persistedDirect.getDateObserved().getTime()).isEqualTo(summerOverlap);
                assertThat(persistedDirect.getCreateDate().getTime()).isEqualTo(summerOverlap);
            } finally {
                java.util.TimeZone.setDefault(savedDefault);
            }
        }

        @Test
        @DisplayName("should canonicalize DATETIME bounds, Julian cutover, leap days, and autumn DST overlap across zones")
        void shouldCanonicalizeAndValidateDatabaseDateTime_acrossTimeZones() {
            java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
            java.util.TimeZone toronto = java.util.TimeZone.getTimeZone("America/Toronto");
            java.util.TimeZone tokyo = java.util.TimeZone.getTimeZone("Asia/Tokyo");

            // -30610224000000L (ISO 1000-01-01T00:00:00Z) formats to year 0999 in Julian GregorianCalendar
            for (java.util.TimeZone zone : List.of(utc, toronto, tokyo)) {
                assertThatThrownBy(() -> MeasurementManagerImpl.toDatabaseDateTime(-30_610_224_000_000L, zone))
                        .isInstanceOf(IllegalArgumentException.class);
                long minValid = MeasurementManagerImpl.minDatabaseDateTimeMillis(zone);
                assertThat(MeasurementManagerImpl.toDatabaseDateTime(minValid, zone).getTime()).isEqualTo(minValid);
                assertThatThrownBy(() -> MeasurementManagerImpl.toDatabaseDateTime(minValid - 1L, zone))
                        .isInstanceOf(IllegalArgumentException.class);
                long maxValid = MeasurementManagerImpl.maxDatabaseDateTimeMillis(zone);
                assertThat(MeasurementManagerImpl.toDatabaseDateTime(maxValid + 999L, zone).getTime()).isEqualTo(maxValid);
                assertThatThrownBy(() -> MeasurementManagerImpl.toDatabaseDateTime(maxValid + 1_000L, zone))
                        .isInstanceOf(IllegalArgumentException.class);
            }

            // Negative sub-second epoch floors toward -Infinity (-1500 ms -> -2000 ms, not -1000 ms)
            assertThat(MeasurementManagerImpl.toDatabaseDateTime(-1_500L, utc).getTime()).isEqualTo(-2_000L);

            // 1500-02-29 exists in Julian GregorianCalendar but fails ISO LocalDateTime read-back
            java.util.Calendar julianLeap = java.util.Calendar.getInstance(utc, java.util.Locale.US);
            julianLeap.clear();
            julianLeap.set(1500, java.util.Calendar.FEBRUARY, 29, 12, 0, 0);
            long julianLeapMillis = julianLeap.getTimeInMillis();
            assertThatThrownBy(() -> MeasurementManagerImpl.toDatabaseDateTime(julianLeapMillis, utc))
                    .isInstanceOf(IllegalArgumentException.class);

            // 2026-11-01 01:30 EDT (1793511000000L) and 01:30 EST (1793514600000L) both map to
            // '2026-11-01 01:30:00' in America/Toronto DATETIME and hydrate as 1793514600000L
            Date edt = MeasurementManagerImpl.toDatabaseDateTime(1_793_511_000_000L, toronto);
            Date est = MeasurementManagerImpl.toDatabaseDateTime(1_793_514_600_000L, toronto);
            assertThat(edt.getTime()).isEqualTo(1_793_514_600_000L).isEqualTo(est.getTime());
            assertThat(MeasurementManagerImpl.truncateToDatabaseSecond(1_793_511_000_456L, toronto).getTime())
                    .isEqualTo(1_793_511_000_000L);
            assertThat(MeasurementManagerImpl.canonicalDatabaseEpochMillis(1_770_000_000_999L, null))
                    .isEqualTo(1_770_000_000_000L);
            Measurement undatedTarget = new Measurement();
            MeasurementManagerImpl.populateWriteTimestamps(undatedTarget, null, 1_770_000_000_500L, null);
            assertThat(undatedTarget.getCreateDate().getTime()).isEqualTo(1_770_000_000_000L);
            assertThat(undatedTarget.getDateObserved().getTime()).isEqualTo(1_770_000_000_000L);
        }

        @Test
        @DisplayName("should return the exact match when a case-variant row precedes it")
        void shouldReturnExactMatch_whenCaseVariantPrecedesExactMatch() {
            Date observed = new Date(1_770_000_000_000L);
            Measurement candidate = createTestMeasurement();
            candidate.setDemographicId(4321);
            candidate.setMeasuringInstruction("sitting position");
            candidate.setComments("dose 1 Mg");
            candidate.setDateObserved(observed);

            Measurement caseVariant = createTestMeasurementWithId(10);
            caseVariant.setDemographicId(4321);
            caseVariant.setMeasuringInstruction("sitting position");
            caseVariant.setComments("dose 1 mg");
            caseVariant.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            Measurement exactMatch = createTestMeasurementWithId(11);
            exactMatch.setDemographicId(4321);
            exactMatch.setMeasuringInstruction("sitting position");
            exactMatch.setComments("dose 1 Mg");
            exactMatch.setDateObserved(new java.sql.Timestamp(observed.getTime()));

            when(mockDemographicDao.lockForMerge(4321)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(candidate)).thenReturn(List.of(caseVariant, exactMatch));

            Measurement result = measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, candidate);

            assertThat(result).isSameAs(exactMatch);
            verify(mockMeasurementDao, never()).persist(any());
        }

        @Test
        @DisplayName("should refuse without a lookup or insert when the patient does not exist")
        void shouldRefuse_whenPatientMissing() {
            Measurement measurement = createTestMeasurement();
            measurement.setDemographicId(4321);

            assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, measurement))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(MeasurementManagerImpl.PATIENT_NOT_FOUND_MESSAGE);
            verify(mockMeasurementDao, never()).findForDeduplication(any());
            verify(mockMeasurementDao, never()).persist(any());
        }

        @Test
        @DisplayName("should reject a null measurement before locking or looking up")
        void shouldThrowNullPointerException_whenMeasurementIsNull() {
            assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, null))
                    .isInstanceOf(NullPointerException.class);
            verifyNoInteractions(mockDemographicDao, mockMeasurementDao);
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#addMeasurement(io.github.carlos_emr.carlos.utility.LoggedInInfo, Measurement)}.
     *
     * <p>Verifies measurement persistence and atomic patient audit logging on add.</p>
     */
    @Nested
    @DisplayName("addMeasurement")
    @Tag("create")
    class AddMeasurement {

        @Test
        @DisplayName("should persist measurement via DAO")
        void shouldPersistMeasurement_whenAdding() {
            // Given
            Measurement measurement = createTestMeasurement();

            // When
            measurementManager.addMeasurement(mockLoggedInInfo, measurement);

            // Then
            verify(mockMeasurementDao).persist(measurement);
        }

        @Test
        @DisplayName("should file the audit entry for a new measurement under its patient via addLogStrict")
        void shouldAuditUnderPatient_whenAdding() {
            Measurement measurement = createTestMeasurementWithId(55);
            measurement.setDemographicId(4321);

            measurementManager.addMeasurement(mockLoggedInInfo, measurement);

            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                    org.mockito.ArgumentMatchers.eq(mockLoggedInInfo),
                    org.mockito.ArgumentMatchers.eq("MeasurementManager.addMeasurement"),
                    org.mockito.ArgumentMatchers.eq(io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT),
                    org.mockito.ArgumentMatchers.eq("55"),
                    org.mockito.ArgumentMatchers.eq("4321"),
                    org.mockito.ArgumentMatchers.eq("id=55")));
        }

        @Test
        @DisplayName("should propagate audit persistence failure so transactional callers roll back")
        void shouldPropagateAuditFailure_whenAuditLogPersistenceThrows() {
            Measurement measurement = createTestMeasurementWithId(56);
            measurement.setDemographicId(4321);
            logActionMock.when(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                    any(), any(), any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException("audit failure"));

            assertThatThrownBy(() -> measurementManager.addMeasurement(mockLoggedInInfo, measurement))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("audit failure");
        }

        @Test
        @DisplayName("should return the persisted measurement")
        void shouldReturnPersistedMeasurement() {
            // Given
            Measurement measurement = createTestMeasurement();

            // When
            Measurement result = measurementManager.addMeasurement(mockLoggedInInfo, measurement);

            // Then
            assertThat(result).isSameAs(measurement);
        }

        @Test
        @DisplayName("should persist measurement with blood pressure data")
        void shouldPersistMeasurement_withBloodPressureData() {
            // Given
            Measurement bpMeasurement = createTestMeasurement(TEST_TYPE_BP, "140/90");

            // When
            Measurement result = measurementManager.addMeasurement(mockLoggedInInfo, bpMeasurement);

            // Then
            assertThat(result.getType()).isEqualTo(TEST_TYPE_BP);
            assertThat(result.getDataField()).isEqualTo("140/90");
            verify(mockMeasurementDao).persist(bpMeasurement);
        }

        @Test
        @DisplayName("should persist measurement with weight data")
        void shouldPersistMeasurement_withWeightData() {
            // Given
            Measurement wtMeasurement = createTestMeasurement(TEST_TYPE_WT, "82.5");

            // When
            Measurement result = measurementManager.addMeasurement(mockLoggedInInfo, wtMeasurement);

            // Then
            assertThat(result.getType()).isEqualTo(TEST_TYPE_WT);
            assertThat(result.getDataField()).isEqualTo("82.5");
            verify(mockMeasurementDao).persist(wtMeasurement);
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getMeasurementsByProgramProviderDemographicDate(
     * io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer, String, Integer, Calendar, int)}.
     *
     * <p>Verifies retrieval of measurements filtered by program, provider, demographic, and date.</p>
     */
    @Nested
    @DisplayName("getMeasurementsByProgramProviderDemographicDate")
    @Tag("read")
    class GetMeasurementsByProgramProviderDemographicDate {

        @Test
        @DisplayName("should return measurements for given provider and demographic")
        void shouldReturnMeasurements_whenValidParameters() {
            // Given
            Integer programId = 1;
            Calendar cutoff = Calendar.getInstance();
            int itemsToReturn = 50;
            List<Measurement> expected = List.of(createTestMeasurementWithId(1));

            when(mockMeasurementDao.findByProviderDemographicLastUpdateDate(
                    TEST_PROVIDER, TEST_DEMO_NO, cutoff.getTime(), itemsToReturn))
                    .thenReturn(expected);

            // When
            List<Measurement> results = measurementManager.getMeasurementsByProgramProviderDemographicDate(
                    mockLoggedInInfo, programId, TEST_PROVIDER, TEST_DEMO_NO, cutoff, itemsToReturn);

            // Then
            assertThat(results).hasSize(1);
            assertThat(results).isSameAs(expected);
        }

        @Test
        @DisplayName("should convert Calendar to Date when delegating to DAO")
        void shouldConvertCalendarToDate_whenDelegatingToDao() {
            // Given
            Integer programId = 2;
            Calendar cutoff = Calendar.getInstance();
            cutoff.set(2025, Calendar.JUNE, 15, 10, 30, 0);
            int itemsToReturn = 20;
            Date expectedDate = cutoff.getTime();

            when(mockMeasurementDao.findByProviderDemographicLastUpdateDate(
                    TEST_PROVIDER, TEST_DEMO_NO, expectedDate, itemsToReturn))
                    .thenReturn(Collections.emptyList());

            // When
            measurementManager.getMeasurementsByProgramProviderDemographicDate(
                    mockLoggedInInfo, programId, TEST_PROVIDER, TEST_DEMO_NO, cutoff, itemsToReturn);

            // Then
            verify(mockMeasurementDao).findByProviderDemographicLastUpdateDate(
                    eq(TEST_PROVIDER), eq(TEST_DEMO_NO), eq(expectedDate), eq(itemsToReturn));
        }

        @Test
        @DisplayName("should return empty list when no measurements match")
        void shouldReturnEmptyList_whenNoMeasurementsMatch() {
            // Given
            Integer programId = 1;
            Calendar cutoff = Calendar.getInstance();

            when(mockMeasurementDao.findByProviderDemographicLastUpdateDate(
                    anyString(), anyInt(), any(Date.class), anyInt()))
                    .thenReturn(Collections.emptyList());

            // When
            List<Measurement> results = measurementManager.getMeasurementsByProgramProviderDemographicDate(
                    mockLoggedInInfo, programId, TEST_PROVIDER, TEST_DEMO_NO, cutoff, 10);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#findGroupId(String)}.
     *
     * <p>Verifies group ID lookup by name via MeasurementGroupStyleDao (accessed through SpringUtils).</p>
     */
    @Nested
    @DisplayName("findGroupId")
    @Tag("read")
    class FindGroupId {

        @Test
        @DisplayName("should return group ID when group exists")
        void shouldReturnGroupId_whenGroupExists() {
            // Given
            String groupName = "Vitals";
            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(42);
            style.setGroupName(groupName);

            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));

            // When
            String result = measurementManager.findGroupId(groupName);

            // Then
            assertThat(result).isEqualTo("42");
        }

        @Test
        @DisplayName("should return null when group not found")
        void shouldReturnNull_whenGroupNotFound() {
            // Given
            when(mockMeasurementGroupStyleDao.findByGroupName("NonExistent")).thenReturn(Collections.emptyList());

            // When
            String result = measurementManager.findGroupId("NonExistent");

            // Then
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("should return last ID when multiple groups exist with same name")
        void shouldReturnLastId_whenMultipleGroupsExist() {
            // Given - the implementation iterates over all results, keeping the last ID
            String groupName = "Duplicated";
            MeasurementGroupStyle style1 = new MeasurementGroupStyle();
            style1.setId(10);
            style1.setGroupName(groupName);

            MeasurementGroupStyle style2 = new MeasurementGroupStyle();
            style2.setId(20);
            style2.setGroupName(groupName);

            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style1, style2));

            // When
            String result = measurementManager.findGroupId(groupName);

            // Then - last element's ID wins due to iteration
            assertThat(result).isEqualTo("20");
        }

        @Test
        @DisplayName("should delegate to MeasurementGroupStyleDao via SpringUtils")
        void shouldDelegateToDao() {
            // Given
            when(mockMeasurementGroupStyleDao.findByGroupName("TestGroup")).thenReturn(Collections.emptyList());

            // When
            measurementManager.findGroupId("TestGroup");

            // Then
            verify(mockMeasurementGroupStyleDao).findByGroupName("TestGroup");
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#isProperty(String)}.
     *
     * <p>Verifies property existence check via PropertyDao (accessed through SpringUtils).</p>
     */
    @Nested
    @DisplayName("isProperty")
    @Tag("read")
    class IsProperty {

        @Test
        @DisplayName("should return true when property exists")
        void shouldReturnTrue_whenPropertyExists() {
            // Given
            Property property = new Property();
            property.setName("some.property");
            property.setValue("someValue");
            when(mockPropertyDao.checkByName("some.property")).thenReturn(property);

            // When
            boolean result = measurementManager.isProperty("some.property");

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when property does not exist")
        void shouldReturnFalse_whenPropertyNotExists() {
            // Given
            when(mockPropertyDao.checkByName("nonexistent.property")).thenReturn(null);

            // When
            boolean result = measurementManager.isProperty("nonexistent.property");

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should delegate to PropertyDao via SpringUtils")
        void shouldDelegateToPropertyDao() {
            // Given
            when(mockPropertyDao.checkByName("test.prop")).thenReturn(null);

            // When
            measurementManager.isProperty("test.prop");

            // Then
            verify(mockPropertyDao).checkByName("test.prop");
        }
    }

    /**
     * Tests for the {@link MeasurementManager} interface defaults that implementations may inherit.
     */
    @Nested
    @DisplayName("interface defaults")
    class InterfaceDefaults {

        @Test
        @DisplayName("should default the database time zone to the JVM default")
        void shouldReturnJvmDefaultTimeZone_forInheritedDefault() {
            MeasurementManager defaults = mock(MeasurementManager.class, CALLS_REAL_METHODS);

            assertThat(defaults.getDatabaseTimeZone()).isEqualTo(java.util.TimeZone.getDefault());
        }
    }

    /**
     * Input validation and timestamp edges of the write paths that the scenario tests above do not reach.
     */
    @Nested
    @DisplayName("write validation and timestamp edges")
    @Tag("create")
    class WriteValidationAndTimestampEdges {

        @Test
        @DisplayName("should fall back to the JVM time zone when no DAO is wired or the DAO resolves none")
        void shouldReturnJvmDefaultTimeZone_whenDaoMissingOrUnresolved() {
            assertThat(new MeasurementManagerImpl().getDatabaseTimeZone()).isEqualTo(TimeZone.getDefault());
            when(mockMeasurementDao.getDatabaseTimeZone()).thenReturn(null);
            assertThat(measurementManager.getDatabaseTimeZone()).isEqualTo(TimeZone.getDefault());
        }

        @Test
        @DisplayName("should leave undated readings undated and keep the author when adding")
        void shouldKeepNullDatesAndAuthor_whenAddingUndatedReading() {
            Measurement measurement = createTestMeasurement();
            measurement.setDateObserved(null);
            measurement.setCreateDate(null);

            measurementManager.addMeasurement(mockLoggedInInfo, measurement);

            verify(mockMeasurementDao).persist(measurement);
            assertThat(measurement.getDateObserved()).isNull();
            assertThat(measurement.getCreateDate()).isNull();
            assertThat(measurement.getProviderNo()).isEqualTo(TEST_PROVIDER);
        }

        @Test
        @DisplayName("should count provider characters in the shared write path using the six-character database limit")
        void shouldAcceptSixUnicodeCharacters_whenRecordingAProviderIdentifier() {
            Measurement reading = createTestMeasurement();
            String provider = "\uD801\uDC00".repeat(6);
            reading.setProviderNo(provider);
            measurementManager.addMeasurement(mockLoggedInInfo, reading);
            verify(mockMeasurementDao).persist(reading);
            assertThat(reading.getProviderNo()).isEqualTo(provider);
            Measurement oversized = createTestMeasurement();
            oversized.setProviderNo(provider + "7");
            assertThatThrownBy(() -> measurementManager.addMeasurement(mockLoggedInInfo, oversized))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("should record an empty source author and whole-second dates when adding an anonymous reading")
        void shouldRecordEmptySourceAuthor_whenAddingReadingWithoutProvider() {
            Measurement measurement = createTestMeasurement();
            measurement.setProviderNo(null);
            measurement.setDateObserved(new Date(1_770_000_000_789L));
            measurement.setCreateDate(new Date(1_770_000_001_999L));

            measurementManager.addMeasurement(mockLoggedInInfo, measurement);

            assertThat(measurement.getProviderNo()).isEmpty();
            assertThat(measurement.getDateObserved().getTime()).isEqualTo(1_770_000_000_000L);
            assertThat(measurement.getCreateDate().getTime()).isEqualTo(1_770_000_001_000L);
        }

        @Test
        @DisplayName("should stamp the entry time to the whole second when deduplicating a reading without one")
        void shouldStampWholeSecondEntryTime_whenDeduplicatingReadingWithoutCreateDate() {
            Measurement measurement = createTestMeasurement();
            measurement.setCreateDate(null);
            when(mockDemographicDao.lockForMerge(TEST_DEMO_NO)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(measurement)).thenReturn(List.of());
            long before = System.currentTimeMillis() / 1000L * 1000L;

            measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, measurement);

            assertThat(measurement.getCreateDate()).isNotNull();
            assertThat(measurement.getCreateDate().getTime() % 1000L).isZero();
            assertThat(measurement.getCreateDate().getTime()).isBetween(before, System.currentTimeMillis());
        }

        @Test
        @DisplayName("should store a new reading when only one of the stored and new readings is dated")
        void shouldInsertNewReading_whenOnlyOneSideIsDated() {
            Measurement undated = createTestMeasurement();
            undated.setDateObserved(null);
            Measurement storedDated = createTestMeasurementWithId(90);
            storedDated.setMeasuringInstruction("");
            Measurement dated = createTestMeasurement();
            Measurement storedUndated = createTestMeasurementWithId(91);
            storedUndated.setMeasuringInstruction("");
            storedUndated.setDateObserved(null);
            when(mockDemographicDao.lockForMerge(TEST_DEMO_NO)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(same(undated))).thenReturn(List.of(storedDated));
            when(mockMeasurementDao.findForDeduplication(same(dated))).thenReturn(List.of(storedUndated));

            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, undated)).isSameAs(undated);
            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, dated)).isSameAs(dated);
            verify(mockMeasurementDao).persist(undated);
            verify(mockMeasurementDao).persist(dated);
        }

        @Test
        @DisplayName("should refuse each malformed field before locking the patient")
        void shouldRefuseMalformedField_beforeLockingPatient() {
            String tooLongShortColumn = "x".repeat(256);
            String tooLongDataField = "x".repeat(4_001);
            for (java.util.function.Consumer<Measurement> corruptor :
                    List.<java.util.function.Consumer<Measurement>>of(
                            m -> m.setDemographicId(null),
                            m -> m.setDemographicId(-1),
                            m -> org.springframework.test.util.ReflectionTestUtils.setField(m, "type", null),
                            m -> org.springframework.test.util.ReflectionTestUtils.setField(m, "dataField", null),
                            m -> m.setType("x".repeat(51)),
                            m -> m.setDataField("\u0001"),
                            m -> m.setDataField(tooLongDataField),
                            m -> m.setMeasuringInstruction(tooLongShortColumn),
                            m -> m.setComments(tooLongShortColumn),
                            m -> m.setComments("dose\u00011 mg"),
                            m -> org.springframework.test.util.ReflectionTestUtils.setField(m, "providerNo", "1234567"),
                            m -> org.springframework.test.util.ReflectionTestUtils.setField(m, "providerNo", "1\u00072"))) {
                Measurement invalid = createTestMeasurement();
                corruptor.accept(invalid);
                assertThatThrownBy(() -> measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, invalid))
                        .isInstanceOf(IllegalArgumentException.class);
            }
            verify(mockDemographicDao, never()).lockForMerge(any());
            verify(mockMeasurementDao, never()).persist(any());
        }

        @Test
        @DisplayName("should accept multi-line comments, a 4,000-code-point dataField, and an instruction at the length limit")
        void shouldAcceptLineWhitespaceComments_atFieldLimits() {
            Measurement measurement = createTestMeasurement();
            measurement.setDataField("\uD83D\uDC93".repeat(4_000));
            measurement.setComments("first line\r\nsecond\tline");
            measurement.setMeasuringInstruction("i".repeat(255));
            Measurement withoutComments = createTestMeasurement();
            org.springframework.test.util.ReflectionTestUtils.setField(withoutComments, "comments", null);
            when(mockDemographicDao.lockForMerge(TEST_DEMO_NO)).thenReturn(true);
            when(mockMeasurementDao.findForDeduplication(any())).thenReturn(List.of());

            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, measurement))
                    .isSameAs(measurement);
            assertThat(measurementManager.addMeasurementUnlessStored(mockLoggedInInfo, withoutComments))
                    .isSameAs(withoutComments);
        }

        @ParameterizedTest(name = "[{index}] allowLineWhitespace={1} -> {2}")
        @MethodSource("io.github.carlos_emr.carlos.managers.MeasurementManagerUnitTest#textCharacterCases")
        @DisplayName("should refuse unpaired surrogates and control characters, allowing line whitespace on request")
        void shouldClassifyTextCharacters_forSurrogatesAndControls(String text, boolean allowLineWhitespace,
                                                                   boolean disallowed) {
            assertThat(MeasurementManager.containsDisallowedTextCharacters(text, allowLineWhitespace))
                    .isEqualTo(disallowed);
        }

        @Test
        @DisplayName("should refuse timestamps beyond either end of the epoch envelope")
        void shouldRefuseTimestamp_outsideEpochEnvelope() {
            TimeZone utc = TimeZone.getTimeZone("UTC");
            assertThatThrownBy(() -> MeasurementManagerImpl.truncateToDatabaseSecond(Long.MAX_VALUE, utc))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Timestamp is outside the supported database DATETIME range");
            assertThatThrownBy(() -> MeasurementManagerImpl.truncateToDatabaseSecond(Long.MIN_VALUE, utc))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Timestamp is outside the supported database DATETIME range");
        }

        @Test
        @DisplayName("should refuse a wall clock before AD 1 or after year 9999")
        void shouldRefuseWallClock_outsideSupportedYears() {
            TimeZone utc = TimeZone.getTimeZone("UTC");
            // About 250 BC: GregorianCalendar reports a positive year in era BC.
            assertThatThrownBy(() -> MeasurementManagerImpl.validateDatabaseWallClock(-70_000_000_000_000L, utc))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Timestamp is outside the supported database DATETIME range");
            // About AD 10050.
            assertThatThrownBy(() -> MeasurementManagerImpl.validateDatabaseWallClock(255_000_000_000_000L, utc))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Timestamp is outside the supported database DATETIME range");
            assertThat(MeasurementManagerImpl.validateDatabaseWallClock(0L, utc))
                    .isEqualTo(java.time.LocalDateTime.of(1970, 1, 1, 0, 0, 0));
        }

        @Test
        @DisplayName("should refuse to hydrate a wall clock that falls in a spring-forward gap")
        void shouldRefuseHydration_whenWallClockFallsInDstGap() {
            TimeZone toronto = TimeZone.getTimeZone("America/Toronto");
            // 2026-03-08 02:30 does not exist in America/Toronto: clocks jump from 02:00 to 03:00.
            assertThatThrownBy(() -> MeasurementManagerImpl.hydrateDatabaseWallClock(
                    java.time.LocalDateTime.of(2026, 3, 8, 2, 30, 0), toronto))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Timestamp cannot be represented as a database DATETIME");
            assertThat(MeasurementManagerImpl.hydrateDatabaseWallClock(
                    java.time.LocalDateTime.of(2026, 3, 8, 3, 30, 0), toronto).getTime())
                    .isEqualTo(java.time.ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0,
                            java.time.ZoneId.of("America/Toronto")).toInstant().toEpochMilli());
        }
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> textCharacterCases() {
        return java.util.stream.Stream.of(
                org.junit.jupiter.params.provider.Arguments.of("plain text", false, false),
                org.junit.jupiter.params.provider.Arguments.of("emoji \uD83D\uDE00 ok", false, false),
                org.junit.jupiter.params.provider.Arguments.of("ends high \uD83D", false, true),
                org.junit.jupiter.params.provider.Arguments.of("\uD83Dx high then letter", false, true),
                org.junit.jupiter.params.provider.Arguments.of("lone low \uDE00", false, true),
                org.junit.jupiter.params.provider.Arguments.of("tab\there", true, false),
                org.junit.jupiter.params.provider.Arguments.of("line\nfeed", true, false),
                org.junit.jupiter.params.provider.Arguments.of("carriage\rreturn", true, false),
                org.junit.jupiter.params.provider.Arguments.of("tab\there", false, true),
                org.junit.jupiter.params.provider.Arguments.of("bell\u0007", true, true),
                org.junit.jupiter.params.provider.Arguments.of("delete\u007F", true, true));
    }

    /**
     * Tests for {@link MeasurementManagerImpl#removeMeasurementGroupDS(String)}.
     *
     * <p>Every row of the group's key is removed: {@code property.name} is not unique, and two overlapping
     * first saves can leave two rows. Two Remove posts for the same group can overlap: the later one finds
     * nothing left and is a no-op.</p>
     */
    @Nested
    @DisplayName("removeMeasurementGroupDS")
    @Tag("delete")
    class RemoveMeasurementGroupDs {

        @Test
        @DisplayName("should remove every row of the group's decision support key")
        void shouldRemoveEveryRow_ofTheKey() {
            measurementManager.removeMeasurementGroupDS("mgroup.ds.html.14");

            verify(mockPropertyDao).removeByName("mgroup.ds.html.14");
            verify(mockPropertyDao, never()).remove(any(Object.class));
        }

        @Test
        @DisplayName("should not fail when an overlapping remove already deleted the rows")
        void shouldNotFail_whenTheRowsAreAlreadyGone() {
            assertThatCode(() -> measurementManager.removeMeasurementGroupDS("mgroup.ds.html.14"))
                    .doesNotThrowAnyException();
            verify(mockPropertyDao).removeByName("mgroup.ds.html.14");
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#getDShtml(String)}.
     *
     * <p>Verifies flowsheet decision support HTML retrieval. This method chains findGroupId,
     * PropertyDao lookup, and MeasurementFlowSheet.getDSHTMLStream (static).</p>
     */
    @Nested
    @DisplayName("getDShtml")
    @Tag("read")
    class GetDShtml {

        @Test
        @DisplayName("should return flowsheet HTML when property exists")
        void shouldReturnFlowsheetHtml_whenPropertyExists() {
            // Given
            String groupName = "Vitals";
            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(42);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));

            Property property = new Property();
            property.setName("mgroup.ds.html.42");
            property.setValue("vital_signs.html");
            when(mockPropertyDao.checkByName("mgroup.ds.html.42")).thenReturn(property);

            // Need to mock the static MeasurementFlowSheet.getDSHTMLStream call
            try (MockedStatic<MeasurementFlowSheet> flowSheetMock = mockStatic(MeasurementFlowSheet.class)) {
                flowSheetMock.when(() -> MeasurementFlowSheet.getDSHTMLStream("vital_signs.html"))
                        .thenReturn("<html>Vital Signs DS</html>");

                // When
                String result = measurementManager.getDShtml(groupName);

                // Then
                assertThat(result).isEqualTo("<html>Vital Signs DS</html>");
            }
        }

        @Test
        @DisplayName("should return empty string when property does not exist")
        void shouldReturnEmptyString_whenPropertyNotExists() {
            // Given
            String groupName = "Vitals";
            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(42);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));

            when(mockPropertyDao.checkByName("mgroup.ds.html.42")).thenReturn(null);

            // When
            String result = measurementManager.getDShtml(groupName);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return empty string when group not found")
        void shouldReturnEmptyString_whenGroupNotFound() {
            // Given - findGroupId returns null, so propKey becomes "mgroup.ds.html.null"
            when(mockMeasurementGroupStyleDao.findByGroupName("Unknown")).thenReturn(Collections.emptyList());
            when(mockPropertyDao.checkByName("mgroup.ds.html.null")).thenReturn(null);

            // When
            String result = measurementManager.getDShtml("Unknown");

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should construct property key from group ID")
        void shouldConstructPropertyKey_fromGroupId() {
            // Given
            String groupName = "Diabetes";
            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(99);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));
            when(mockPropertyDao.checkByName("mgroup.ds.html.99")).thenReturn(null);

            // When
            measurementManager.getDShtml(groupName);

            // Then - verifies the property key was constructed as "mgroup.ds.html." + groupId
            verify(mockPropertyDao).checkByName("mgroup.ds.html.99");
        }
    }

    /**
     * Tests for {@link MeasurementManagerImpl#addMeasurementGroupDS(String, String)}.
     *
     * <p>Verifies adding or updating decision support HTML for a measurement group.
     * Updates an existing property if one exists, otherwise creates a new one.</p>
     */
    @Nested
    @DisplayName("addMeasurementGroupDS")
    @Tag("create")
    @Tag("update")
    class AddMeasurementGroupDS {

        @Test
        @DisplayName("should update existing property when property already exists")
        void shouldUpdateExistingProperty_whenPropertyAlreadyExists() {
            // Given
            String groupName = "Vitals";
            String dsHTML = "<html>Updated DS</html>";

            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(42);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));

            Property existingProperty = new Property();
            existingProperty.setName("mgroup.ds.html.42");
            existingProperty.setValue("old_content.html");

            // isProperty check and the subsequent checkByName in addMeasurementGroupDS
            when(mockPropertyDao.checkByName("mgroup.ds.html.42")).thenReturn(existingProperty);

            // When
            measurementManager.addMeasurementGroupDS(groupName, dsHTML);

            // Then
            verify(mockPropertyDao).merge(existingProperty);
            assertThat(existingProperty.getValue()).isEqualTo(dsHTML);
        }

        @Test
        @DisplayName("should create new property when property does not exist")
        void shouldCreateNewProperty_whenPropertyNotExists() {
            // Given
            String groupName = "Vitals";
            String dsHTML = "<html>New DS</html>";

            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(42);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));

            // isProperty returns null (property doesn't exist)
            when(mockPropertyDao.checkByName("mgroup.ds.html.42")).thenReturn(null);

            // When
            measurementManager.addMeasurementGroupDS(groupName, dsHTML);

            // Then
            verify(mockPropertyDao).persist(argThat(p ->
                    p instanceof Property &&
                    "mgroup.ds.html.42".equals(((Property) p).getName()) &&
                    dsHTML.equals(((Property) p).getValue())
            ));
        }

        @Test
        @DisplayName("should not merge when creating a new property")
        void shouldNotMerge_whenCreatingNewProperty() {
            // Given
            String groupName = "NewGroup";
            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(77);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));
            when(mockPropertyDao.checkByName("mgroup.ds.html.77")).thenReturn(null);

            // When
            measurementManager.addMeasurementGroupDS(groupName, "<html>content</html>");

            // Then
            verify(mockPropertyDao, never()).merge(any(Property.class));
            verify(mockPropertyDao).persist(any(Property.class));
        }

        @Test
        @DisplayName("should not persist when updating existing property")
        void shouldNotPersist_whenUpdatingExistingProperty() {
            // Given
            String groupName = "ExistingGroup";
            MeasurementGroupStyle style = new MeasurementGroupStyle();
            style.setId(55);
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(List.of(style));

            Property existingProperty = new Property();
            existingProperty.setName("mgroup.ds.html.55");
            when(mockPropertyDao.checkByName("mgroup.ds.html.55")).thenReturn(existingProperty);

            // When
            measurementManager.addMeasurementGroupDS(groupName, "<html>updated</html>");

            // Then
            verify(mockPropertyDao).merge(existingProperty);
            // persist is called in other code paths through findGroupId/isProperty chain;
            // here we verify merge was the final write operation
            verify(mockPropertyDao, never()).persist(argThat(p ->
                    p instanceof Property && "mgroup.ds.html.55".equals(((Property) p).getName())));
        }
    }

    /**
     * Tests for edge cases and boundary conditions across multiple methods.
     */
    @Nested
    @DisplayName("Edge Cases")
    @Tag("read")
    class EdgeCases {

        @Test
        @DisplayName("getMeasurementByType should handle empty types list")
        void shouldReturnEmptyList_whenTypesListIsEmpty() {
            // Given
            List<String> emptyTypes = Collections.emptyList();

            when(mockMeasurementDao.findByType(TEST_DEMO_NO, emptyTypes)).thenReturn(Collections.emptyList());

            // When
            List<Measurement> results = measurementManager.getMeasurementByType(
                    mockLoggedInInfo, TEST_DEMO_NO, emptyTypes);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("getCreatedAfterDate should handle zero items to return")
        void shouldReturnEmptyList_whenItemsToReturnIsZero() {
            // Given
            Date cutoffDate = new Date();
            when(mockMeasurementDao.findByCreateDate(cutoffDate, 0)).thenReturn(Collections.emptyList());

            // When
            List<Measurement> results = measurementManager.getCreatedAfterDate(mockLoggedInInfo, cutoffDate, 0);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("getMeasurementsByProgramProviderDemographicDate should handle null programId")
        void shouldReturnEmptyList_whenProgramIdIsNull() {
            // Given - programId is not actually used by the DAO call, only for logging
            Calendar cutoff = Calendar.getInstance();
            when(mockMeasurementDao.findByProviderDemographicLastUpdateDate(
                    TEST_PROVIDER, TEST_DEMO_NO, cutoff.getTime(), 10))
                    .thenReturn(Collections.emptyList());

            // When - should not throw even with null programId
            List<Measurement> results = measurementManager.getMeasurementsByProgramProviderDemographicDate(
                    mockLoggedInInfo, null, TEST_PROVIDER, TEST_DEMO_NO, cutoff, 10);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("getMeasurementByDemographicIdAfter should handle readable patient with empty results")
        void shouldReturnEmptyList_whenReadableButNoMeasurements() {
            // Given
            Date updateAfter = new Date();



            when(mockMeasurementDao.findByDemographicLastUpdateAfterDate(TEST_DEMO_NO, updateAfter))
                    .thenReturn(new ArrayList<>());

            // When
            List<Measurement> results = measurementManager.getMeasurementByDemographicIdAfter(
                    mockLoggedInInfo, TEST_DEMO_NO, updateAfter);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("addMeasurementGroupDS should handle group with null ID from findGroupId")
        void shouldHandleNullGroupId_whenAddingGroupDS() {
            // Given - no group found so findGroupId returns null
            String groupName = "MissingGroup";
            when(mockMeasurementGroupStyleDao.findByGroupName(groupName)).thenReturn(Collections.emptyList());

            // isProperty check for "mgroup.ds.html.null"
            when(mockPropertyDao.checkByName("mgroup.ds.html.null")).thenReturn(null);

            // When
            measurementManager.addMeasurementGroupDS(groupName, "<html>test</html>");

            // Then - should still create property with null in key
            verify(mockPropertyDao).persist(argThat(p ->
                    p instanceof Property &&
                    "mgroup.ds.html.null".equals(((Property) p).getName())
            ));
        }
    }
}
