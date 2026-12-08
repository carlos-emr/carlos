/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.IntPredicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.PendingLabMeasurementFiling;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The paths on which {@link LabMeasurementFilingService} files nothing: a queued filing another run already
 * completed, a chain that reaches past the reports it locked, a current Ontario version it cannot read back,
 * an interrupted recovery sweep and a recovered filing that has no patient. Each one must leave the chart
 * untouched; the one routing case shows the legacy unlink rule that keeps a report in its patient's chain.
 */
@Tag("unit")
@Tag("service")
@DisplayName("LabMeasurementFilingService refusals")
class LabMeasurementFilingServiceRefusalUnitTest extends CarlosUnitTestBase {

    private PlatformTransactionManager transactions;
    private Hl7TextInfoChainLockDao locks;
    private ProviderLabRoutingDao routingLocks;
    private PatientLabRoutingDao patientRoutings;
    private MeasurementDao measurementDao;
    private MeasurementsExtDao measurementsExtDao;
    private MeasurementsDeletedDao measurementsDeletedDao;
    private LabMeasurementFilingQueueDao filingQueue;
    private Hl7TextMessageDao messageDao;

    @BeforeEach
    void setUp() {
        // Hl7textResultsData binds its display DAOs in static fields when it first loads; they must be
        // registered before any test in this JVM loads it.
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class);
        messageDao = createAndRegisterMock(Hl7TextMessageDao.class);
        patientRoutings = createAndRegisterMock(PatientLabRoutingDao.class);
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        locks = mock(Hl7TextInfoChainLockDao.class);
        routingLocks = mock(ProviderLabRoutingDao.class);
        measurementDao = mock(MeasurementDao.class);
        measurementsExtDao = mock(MeasurementsExtDao.class);
        measurementsDeletedDao = mock(MeasurementsDeletedDao.class);
        filingQueue = mock(LabMeasurementFilingQueueDao.class);
        lenient().when(patientRoutings.findByLabNoAndLabTypeForUpdate(anyInt(), eq("HL7"))).thenReturn(List.of(routeTo(7)));
        lenient().when(filingQueue.complete(anyInt(), nullable(Integer.class))).thenReturn(true);
        lenient().when(filingQueue.deferAfterFailure(anyInt(), nullable(Integer.class), any(), any())).thenReturn(true);
        lenient().when(locks.lockByLabNumber(anyInt())).thenReturn(new Hl7TextInfo());
        // A stored measurement gets its own id, which its extensions name.
        var ids = new java.util.concurrent.atomic.AtomicInteger(1000);
        lenient().doAnswer(invocation -> {
            Measurement stored = invocation.getArgument(0);
            ReflectionTestUtils.setField(stored, "id", ids.incrementAndGet());
            return null;
        }).when(measurementDao).persist(any(Measurement.class));
    }

    private LabMeasurementFilingService service(String lockedChain, BiFunction<String, IntPredicate, String> matchingLabs,
            BiFunction<String, String, LabMeasurementFilingDto> reader) {
        var rows = java.util.Arrays.stream(lockedChain.split(",")).map(id -> {
            var row = new Hl7TextInfo();
            row.setLabNumber(Integer.parseInt(id));
            return row;
        }).toList();
        when(locks.lockByFillerOrderNumber("FILL-1")).thenReturn(rows);
        return new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao,
                measurementsExtDao, measurementsDeletedDao, filingQueue, matchingLabs, reader);
    }

    private LabMeasurementFilingService service(String chain) {
        return service(chain, (lab, include) -> Hl7textResultsData.filterMatchingLabs(chain, include),
                (lab, patient) -> {
                    throw new AssertionError("No other version should be read");
                });
    }

    private static PatientLabRouting routeTo(Integer patient) {
        var routing = new PatientLabRouting();
        routing.setDemographicNo(patient);
        return routing;
    }

    private static LabMeasurementFilingDto filing(String lab, Integer patient, boolean ontario) {
        Measurement m = new Measurement();
        m.setDataField("5.2");
        return new LabMeasurementFilingDto(lab, patient, false, ontario, "ACC-1", "FILL-1",
                List.of(new FiledMeasurementDto(m, Map.of("lab_no", lab))));
    }

    private static Measurement onChart(Integer patient) {
        Measurement m = new Measurement();
        m.setDemographicId(patient);
        m.setType("A1C");
        m.setDataField("7");
        return m;
    }

    /** Reports 1 and 3 are the same original; 2 is the correction, so 2 is current. */
    private void ontarioChain() {
        var reports = new java.util.ArrayList<Hl7TextMessage>();
        for (var entry : Map.of(1, "T1JJR0lOQUw=", 2, "Q09SUkVDVElPTg==", 3, "T1JJR0lOQUw=").entrySet()) {
            var report = new Hl7TextMessage();
            ReflectionTestUtils.setField(report, "id", entry.getKey());
            report.setType("ExcellerisON");
            report.setBase64EncodedeMessage(entry.getValue());
            reports.add(report);
        }
        when(messageDao.findByIds(anyList())).thenAnswer(call -> {
            List<Integer> ids = call.getArgument(0);
            return reports.stream().filter(report -> ids.contains(report.getId())).toList();
        });
    }

    private void assertChartUntouched() {
        verify(measurementDao, never()).persist(any(Measurement.class));
        verify(measurementDao, never()).batchRemoveAtomically(anyList());
        verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldFileNothing_whenAnotherRunAlreadyCompletedTheQueuedFiling() {
        when(filingQueue.complete(101, 7)).thenReturn(false);

        service("101").filedAfterCommit(filing("101", 7, false));

        assertChartUntouched();
        // Retired before the chart is even looked at: the run that completed it filed it.
        verify(patientRoutings, never()).findByLabNoAndLabTypeForUpdate(anyInt(), anyString());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseBeforeAnyWrite_whenTheResolvedChainReachesAReportThatWasNotLocked() {
        // 102 shares the accession but appeared after the locks were taken: ranking it unlocked could
        // file a version another upload is still writing.
        var filingService = service("101", (lab, include) -> include.test(102) ? "101,102" : "101",
                (lab, patient) -> null);

        assertThatThrownBy(() -> filingService.file(filing("101", 7, false)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("beyond the locked reports");
        assertChartUntouched();
    }

    @Test
    void shouldRefuseBeforeAnyWrite_whenTheCurrentOntarioVersionCannotBeRead() {
        ontarioChain();
        var filingService = service("1,2,3", (lab, include) -> Hl7textResultsData.filterMatchingLabs("1,2,3", include),
                (lab, patient) -> null);

        assertThatThrownBy(() -> filingService.file(filing("3", 7, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("could not be read for filing");
        assertChartUntouched();
    }

    @Test
    void shouldRefuseBeforeAnyWrite_whenTheReadBackNamesAnotherVersion() {
        ontarioChain();
        var filingService = service("1,2,3", (lab, include) -> Hl7textResultsData.filterMatchingLabs("1,2,3", include),
                (lab, patient) -> filing("3", 7, true));

        assertThatThrownBy(() -> filingService.file(filing("3", 7, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("could not be read for filing");
        assertChartUntouched();
    }

    @Test
    void shouldRefuseBeforeAnyWrite_whenTheReadBackIsForAnotherPatient() {
        ontarioChain();
        var filingService = service("1,2,3", (lab, include) -> Hl7textResultsData.filterMatchingLabs("1,2,3", include),
                (lab, patient) -> filing("2", 8, true));

        assertThatThrownBy(() -> filingService.file(filing("3", 7, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("could not be read for filing");
        assertChartUntouched();
    }

    @Test
    void shouldReplaceAnUnlinkedVersionsReadings_whenTheyAreOnThisPatientsChart() {
        // A legacy unlink cleared version 100's route (no patient on its row) but left its readings on
        // chart 7: it is still this chart's history, so refiling 101 archives them instead of stacking.
        var unlinked = onChart(7);
        // A stored reading has an id; the archived copy records it.
        ReflectionTestUtils.setField(unlinked, "id", 55);
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(100, "HL7")).thenReturn(List.of(routeTo(null)));
        when(measurementDao.findByValue("lab_no", "100")).thenReturn(List.of(unlinked));

        var result = service("100,101").file(filing("101", 7, false));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.FILED);
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<Measurement>> removed = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(measurementDao).batchRemoveAtomically(removed.capture());
        assertThat(removed.getValue()).contains(unlinked);
    }

    @Test
    void shouldStopTheSweepAndKeepTheInterrupt_whenTheRecoveryThreadIsInterrupted() {
        var pending = new PendingLabMeasurementFiling();
        ReflectionTestUtils.setField(pending, "labNo", 101);
        ReflectionTestUtils.setField(pending, "patientNo", 7);
        when(filingQueue.pendingAfter(eq(0), any(), anyInt())).thenReturn(List.of(pending));
        var filingService = service("101");

        Thread.currentThread().interrupt();
        try {
            filingService.recoverPendingFilings();
        } finally {
            // Clears the flag for the next test; it must still be set.
            assertThat(Thread.interrupted()).isTrue();
        }
        verify(filingQueue, never()).complete(anyInt(), nullable(Integer.class));
        verify(locks, never()).lockByLabNumber(anyInt());
        assertChartUntouched();
    }

    @Test
    void shouldAuditWithoutAPatient_whenARecoveredFilingWithNoPatientCannotBeRead() {
        // Zero in the queue records an upload that matched no patient; its report is not readable here.
        var pending = new PendingLabMeasurementFiling();
        ReflectionTestUtils.setField(pending, "labNo", 101);
        ReflectionTestUtils.setField(pending, "patientNo", 0);
        when(filingQueue.pendingAfter(eq(0), any(), anyInt())).thenReturn(List.of(pending));

        service("101").recoverPendingFilings();

        verify(filingQueue).deferAfterFailure(eq(101), isNull(), any(), any());
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), eq("101"), isNull(),
                isNull(), eq("lab measurement filing failed")));
        assertChartUntouched();
    }
}
