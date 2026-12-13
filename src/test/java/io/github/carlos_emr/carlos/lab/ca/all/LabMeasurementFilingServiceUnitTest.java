/**
 * Copyright (c) 2026. CARLOS EMR Project Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * CARLOS EMR Project: https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.PendingLabMeasurementFiling;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.EpsilonHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.temporal.ClinicZone;
import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope;
import io.github.carlos_emr.carlos.temporal.TemporalPilotDao;
import io.github.carlos_emr.carlos.temporal.TemporalRehearsal;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Filing one report's measurements (#6391): the locks come before every read and write, a report
 * that is not the current version files nothing, the replaced values are only this patient's, and
 * after the upload commits a failure is logged and audited, never thrown.
 */
@Tag("unit")
@Tag("service")
@DisplayName("LabMeasurementFilingService")
class LabMeasurementFilingServiceUnitTest extends CarlosUnitTestBase {

    private PlatformTransactionManager transactions;
    private Hl7TextInfoChainLockDao locks;
    private ProviderLabRoutingDao routingLocks;
    private PatientLabRoutingDao patientRoutings;
    private MeasurementDao measurementDao;
    private MeasurementsExtDao measurementsExtDao;
    private MeasurementsDeletedDao measurementsDeletedDao;
    private LabMeasurementFilingQueueDao filingQueue;
    private io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao messageDao;

    @BeforeEach
    void setUp() {
        // Hl7textResultsData binds its display DAOs in static fields when it first loads; whichever test
        // loads it first in a JVM must have them registered, or the class fails for every later user.
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class);
        createAndRegisterMock(Hl7TextInfoDao.class);
        messageDao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        patientRoutings = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class);
        transactions = mock(PlatformTransactionManager.class);
        var txStatus = mock(org.springframework.transaction.TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(txStatus);
        locks = mock(Hl7TextInfoChainLockDao.class);
        routingLocks = mock(ProviderLabRoutingDao.class);
        org.mockito.Mockito.lenient().when(patientRoutings.findByLabNoAndLabTypeForUpdate(anyInt(), eq("HL7")))
                .thenReturn(List.of(routeTo(7)));
        measurementDao = mock(MeasurementDao.class);
        measurementsExtDao = mock(MeasurementsExtDao.class);
        measurementsDeletedDao = mock(MeasurementsDeletedDao.class);
        filingQueue = mock(LabMeasurementFilingQueueDao.class);
        when(filingQueue.complete(anyInt(), org.mockito.ArgumentMatchers.nullable(Integer.class))).thenReturn(true);
        when(filingQueue.deferAfterFailure(anyInt(), org.mockito.ArgumentMatchers.nullable(Integer.class), any(), any()))
                .thenReturn(true);
        when(locks.lockByLabNumber(anyInt())).thenReturn(new Hl7TextInfo());
        // A stored measurement has its own id: the extensions name it, and one attached to the wrong
        // measurement would show.
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.doAnswer(invocation -> {
            Object stored = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(stored, "id", ids.incrementAndGet());
            return null;
        }).when(measurementDao).persist(any(Measurement.class));
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clear();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    private LabMeasurementFilingService service(String chain) {
        var reports = java.util.Arrays.stream(chain.split(",")).map(id -> {
            var row = new Hl7TextInfo();
            row.setLabNumber(Integer.parseInt(id.trim()));
            return row;
        }).toList();
        when(locks.lockByFillerOrderNumber("FILL-1")).thenReturn(reports);
        return new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao, measurementsExtDao,
                measurementsDeletedDao, filingQueue, (lab, include) -> Hl7textResultsData.filterMatchingLabs(chain, include));
    }

    private static PatientLabRouting routeTo(int patient) {
        var routing = new PatientLabRouting();
        routing.setDemographicNo(patient);
        return routing;
    }

    private static LabMeasurementFilingDto filing(String lab, Integer patient, boolean revisionOrdered) {
        Measurement m = new Measurement();
        m.setDataField("5.2");
        return new LabMeasurementFilingDto(lab, patient, revisionOrdered, "ACC-1", "FILL-1",
                List.of(new FiledMeasurementDto(m, Map.of("lab_no", lab))));
    }

    private static Measurement stored(Integer demographic) {
        Measurement m = new Measurement();
        m.setDemographicId(demographic);
        m.setType("A1C");
        m.setDataField("7");
        return m;
    }

    private void inTransactionWithSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    private static void commit() {
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
        }
    }

    @Test
    void shouldRefuseAnUploadThatWouldJoinAnExistingTransaction() {
        var upload = new org.springframework.transaction.support.TransactionTemplate(transactions);
        assertThatThrownBy(() -> LabMeasurementFilingService.executeWithFiling(upload, status -> {
            throw new AssertionError("Joined transaction ran the upload");
        })).isInstanceOf(IllegalStateException.class).hasMessage("Lab filing dispatch requires an owned transaction");
    }

    @Test
    void shouldTakeEveryLockBeforeAnyReadOrWrite_whenFilingTheCurrentVersion() {
        service("101,100").file(filing("101", 7, false));

        InOrder order = inOrder(locks, routingLocks, patientRoutings, measurementDao, measurementsDeletedDao, measurementsExtDao);
        order.verify(locks).lockByAccession("ACC-1");
        order.verify(locks).lockByFillerOrderNumber("FILL-1");
        order.verify(locks).lockByLabNumber(101);
        order.verify(routingLocks).lockRoutingReport(100);
        order.verify(routingLocks).lockRoutingReport(101);
        order.verify(patientRoutings).findByLabNoAndLabTypeForUpdate(101, "HL7");
        order.verify(measurementDao).findByValue("lab_no", "101");
        order.verify(measurementsDeletedDao).batchPersistAtomically(anyList());
        order.verify(measurementDao).batchRemoveAtomically(anyList());
        order.verify(measurementDao).persist(any(Measurement.class));
        order.verify(measurementsExtDao).batchPersistAtomically(anyList(), eq(50));
    }

    @Test
    void shouldFileNothingAndArchiveNothing_whenALaterVersionExists() {
        var result = service("100,101").file(filing("100", 7, false));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
        verify(measurementDao, never()).persist(any(Measurement.class));
        verify(measurementDao, never()).batchRemoveAtomically(anyList());
        verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldFileBothReportsFromAnUploadThatSharesAnAccessionAcrossPatients() {
        var second = filing("101", 8, false);
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(101, "HL7")).thenReturn(List.of(routeTo(8)));
        var filing = service("100,101");
        var first = filing("100", 7, false);

        filing.filedAfterCommit(first);
        filing.filedAfterCommit(second);

        verify(filingQueue).complete(100, 7);
        verify(filingQueue).complete(101, 8);
        verify(measurementDao, times(2)).persist(any(Measurement.class));
        verify(measurementDao).findByValue("lab_no", "100");
        verify(measurementDao).findByValue("lab_no", "101");
    }

    @Test
    void shouldFileInTheCallersTransactionWithoutOpeningOne_whenOneIsActive() {
        inTransactionWithSynchronization();

        var result = service("101").file(filing("101", 7, false));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.FILED);
        // The caller owns the transaction (and its retry and its failure): none of its own is opened.
        verify(transactions, never()).getTransaction(any());
    }

    @Test
    void shouldFileAtOnce_whenSynchronizationIsActiveButNoTransactionIs() {
        TransactionSynchronizationManager.initSynchronization();

        service("101").fileAfterCommit(filing("101", 7, false));

        verify(measurementDao).persist(any(Measurement.class));
    }

    @Test
    void shouldAuditAFailedFilingWithNoPatient_whenTheLabIsNotMatchedYet() {
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(101, "HL7")).thenReturn(List.of());
        doThrow(new IllegalStateException("broken")).when(measurementDao).persist(any(Measurement.class));
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", null, false));

        commit();

        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), any(), org.mockito.ArgumentMatchers.isNull(),
                anyString()));
    }

    @Test
    void shouldReplaceAnUnownedRowOfTheReportItself_whenAPatientIsKnown() {
        Measurement own = stored(null);
        when(measurementDao.findByValue("lab_no", "101")).thenReturn(List.of(own));

        service("101").file(filing("101", 7, false));

        verify(measurementDao).batchRemoveAtomically(List.of(own));
    }

    /** Stores ExcellerisON reports 1, 2 and 3: 3 re-envelopes 1's report, and 2 corrects it. */
    private void ontarioChain() {
        var reports = new java.util.ArrayList<io.github.carlos_emr.carlos.commn.model.Hl7TextMessage>();
        for (var entry : Map.of(1, "T1JJR0lOQUw=", 2, "Q09SUkVDVElPTg==", 3, "T1JJR0lOQUw=").entrySet()) {
            var report = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
            org.springframework.test.util.ReflectionTestUtils.setField(report, "id", entry.getKey());
            report.setType("ExcellerisON");
            report.setBase64EncodedeMessage(entry.getValue());
            reports.add(report);
        }
        when(messageDao.findByIds(anyList())).thenAnswer(call -> {
            List<Integer> ids = call.getArgument(0);
            return reports.stream().filter(report -> ids.contains(report.getId())).toList();
        });
    }

    private LabMeasurementFilingService ontarioService(java.util.function.BiFunction<String, String, LabMeasurementFilingDto> reader) {
        var rows = List.of(1, 2, 3).stream().map(id -> {
            var row = new Hl7TextInfo();
            row.setLabNumber(id);
            return row;
        }).toList();
        when(locks.lockByFillerOrderNumber("FILL-1")).thenReturn(rows);
        return new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao,
                measurementsExtDao, measurementsDeletedDao, filingQueue,
                (lab, include) -> Hl7textResultsData.filterMatchingLabs("1,2,3", include), reader);
    }

    private static LabMeasurementFilingDto ontarioFiling(String lab, String value) {
        Measurement m = new Measurement();
        m.setDataField(value);
        return new LabMeasurementFilingDto(lab, 7, false, true, "ACC-1", "FILL-1",
                List.of(new FiledMeasurementDto(m, Map.of("lab_no", lab))));
    }

    @Test
    void shouldFileTheCurrentOntarioVersion_whenAnOverlappingFilingSpentItsObligationOnAnIncompleteChain() {
        // The correction (2) was filed while its chain looked like {2,3}: 3 seemed newest, so 2 was
        // NOT_CURRENT. Report 3 (a copy of 1) now sees {1,2,3}, in which 2 is current and has no
        // readings on the chart: it files 2's results, not its own, and retires 2's pending filing.
        ontarioChain();
        var reads = new java.util.ArrayList<String>();
        var service = ontarioService((lab, patient) -> {
            reads.add(lab + "/" + patient);
            return ontarioFiling(lab, "8.1");
        });

        var result = service.file(ontarioFiling("3", "7.4"));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.FILED_CURRENT_VERSION);
        assertThat(reads).containsExactly("2/7");
        var stored = org.mockito.ArgumentCaptor.forClass(Measurement.class);
        verify(measurementDao).persist(stored.capture());
        assertThat(stored.getValue().getDataField()).isEqualTo("8.1");
        verify(filingQueue).complete(2, 7);
        verify(measurementDao).findByValue("lab_no", "1");
        verify(measurementDao, org.mockito.Mockito.atLeastOnce()).findByValue("lab_no", "2");
        verify(measurementDao).findByValue("lab_no", "3");
    }

    @Test
    void shouldLeaveTheChartAlone_whenTheCurrentOntarioVersionIsAlreadyFiled() {
        ontarioChain();
        when(measurementDao.findByValue("lab_no", "2")).thenReturn(List.of(stored(7)));
        var service = ontarioService((lab, patient) -> {
            throw new AssertionError("The filed current version was read again");
        });

        var result = service.file(ontarioFiling("3", "7.4"));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
        verify(measurementDao, never()).persist(any(Measurement.class));
        verify(measurementDao, never()).batchRemoveAtomically(anyList());
        verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldNotFileAnotherVersion_whenTheChainIsNotOntario() {
        // The highest-number rule cannot strand a filing: the newest report always sees itself current.
        when(measurementDao.findByValue(eq("lab_no"), anyString())).thenReturn(List.of());

        var result = service("100,101").file(filing("100", 7, false));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
        verify(measurementDao, never()).persist(any(Measurement.class));
    }

    @Test
    void shouldFileTheLastVersionOfTheLabsOwnOrder_whenTheChainIsRevisionOrdered() {
        // A CML chain is ordered by the lab's revision evidence: its last version is current even though
        // it does not have the highest lab number, and the highest one is then history.
        var higherNumber = service("101,100").file(filing("101", 7, true));
        var lastRevision = service("101,100").file(filing("100", 7, true));

        assertThat(higherNumber).isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
        assertThat(lastRevision).isEqualTo(LabMeasurementFilingService.Result.FILED);
        verify(measurementDao, times(1)).persist(any(Measurement.class));
    }

    @Test
    void shouldFileNothing_whenTheReportWasRemovedBeforeItRan() {
        when(locks.lockByLabNumber(101)).thenReturn(null);

        var result = service("101").file(filing("101", 7, false));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.LAB_REMOVED);
        verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldRefuseADynacareMoveWithoutTheFullLockedHistory() {
        var filing = service("100,101");
        var report = new Hl7TextInfo();
        report.setLabNumber(101);
        assertThatThrownBy(() -> filing.lockDynacareMove(report)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> filing.rebuildDynacareMove(Map.of(101, report), 101, List.of(101), Set.of(), 7))
                .isInstanceOf(IllegalStateException.class);

        inTransactionWithSynchronization();
        assertThatThrownBy(() -> filing.lockDynacareMove(null)).isInstanceOf(IllegalStateException.class);
        when(locks.lockByLabNumber(101)).thenReturn(null, report);
        assertThatThrownBy(() -> filing.lockDynacareMove(report)).hasMessageContaining("no longer available");
        var locked = filing.lockDynacareMove(report);
        assertThat(locked).containsOnlyKeys(101);
        assertThatThrownBy(() -> filing.rebuildDynacareMove(locked, 101, List.of(100, 101), Set.of(), 7))
                .hasMessageContaining("full locked history");
        assertThatThrownBy(() -> filing.rebuildDynacareMove(locked, 101, List.of(101), Set.of(), 7))
                .hasMessageContaining("beyond the locked reports");
        verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao, filingQueue);
    }

    @Test
    void shouldSkipProjectionForAnUnmatchedDynacareReport() {
        var filing = service("101");
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(101, "HL7")).thenReturn(List.of());
        var unassigned = new LabMeasurementFilingDto("101", null, false, false, true, false,
                "ACC-1", "FILL-1", List.of());
        assertThat(filing.file(unassigned)).isEqualTo(LabMeasurementFilingService.Result.FILED);
        verify(measurementDao).findByValue("lab_no", "101");
        verify(measurementDao, never()).persist(any(Measurement.class));
        verify(measurementDao).batchRemoveAtomically(List.of());
        verify(measurementsDeletedDao).batchPersistAtomically(List.of());
        verify(measurementsExtDao).batchPersistAtomically(List.of(), 50);
        verifyNoInteractions(filingQueue);
    }

    @Test
    void shouldThrowBeforeAnyWrite_whenTheReportIsAbsentFromItsChain() {
        var filingService = service("100,102");
        var dto = filing("101", 7, false);
        assertThatThrownBy(() -> filingService.file(dto))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldLockOnlyTheReportsOwnRow_whenItHasNoAccessionAndNoFillerNumber() {
        Measurement m = new Measurement();
        var dto = new LabMeasurementFilingDto("101", 7, false, null, "  ", List.of(new FiledMeasurementDto(m, Map.of())));

        service("101").file(dto);

        verify(locks).lockByAccession(null);
        verify(locks).lockByFillerOrderNumber("  ");
        verify(locks).lockByLabNumber(101);
    }

    @Test
    void shouldReplaceThisPatientsValuesIncludingTheReportsOwn_whenRefiling() {
        Measurement ownEarlier = stored(7);
        Measurement previousVersion = stored(7);
        Measurement otherPatient = stored(8);
        Measurement noPatientOfAnotherVersion = stored(null);
        when(measurementDao.findByValue("lab_no", "101")).thenReturn(List.of(ownEarlier));
        when(measurementDao.findByValue("lab_no", "100"))
                .thenReturn(List.of(previousVersion, otherPatient, noPatientOfAnotherVersion));

        service("100,101").file(filing("101", 7, false));

        // In chain order: version 100's value, then the report's own earlier value.
        verify(measurementDao).batchRemoveAtomically(List.of(previousVersion, ownEarlier));
    }

    @Test
    void shouldReplaceOnlyTheReportsOwnValues_whenNoPatientIsKnown() {
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(101, "HL7")).thenReturn(List.of());
        Measurement own = stored(null);
        Measurement ownOfAPatient = stored(7);
        Measurement otherVersion = stored(7);
        when(measurementDao.findByValue("lab_no", "101")).thenReturn(List.of(own, ownOfAPatient));
        when(measurementDao.findByValue("lab_no", "100")).thenReturn(List.of(otherVersion));

        service("100,101").file(filing("101", null, false));

        verify(measurementDao).batchRemoveAtomically(List.of(own, ownOfAPatient));
    }

    @Test
    void shouldLeaveBothChartsIntact_whenTheQueuedFilingNamesTheFormerPatient() {
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(101, "HL7")).thenReturn(List.of(routeTo(8)));

        assertThat(service("101").file(filing("101", 7, false)))
                .isEqualTo(LabMeasurementFilingService.Result.PATIENT_CHANGED);

        verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldRetryTheWholeTransactionUpToThreeTimes_whenTheDatabaseRefusesALockAsJpaReportsIt() {
        // Nothing here translates JPA exceptions to Spring's: a real deadlock arrives as Jakarta's own.
        when(locks.lockByAccession("ACC-1")).thenThrow(new jakarta.persistence.PersistenceException(
                new jakarta.persistence.PessimisticLockException("deadlock")));
        var filingService = service("101");
        var dto = filing("101", 7, false);

        assertThatThrownBy(() -> filingService.file(dto))
                .isInstanceOf(jakarta.persistence.PersistenceException.class);

        verify(transactions, times(LabMeasurementFilingService.MAX_ATTEMPTS)).getTransaction(any());
    }

    @Test
    void shouldRetryTheWholeTransactionUpToThreeTimes_whenSpringTranslatedTheLockFailure() {
        when(locks.lockByAccession("ACC-1")).thenThrow(new CannotAcquireLockException("deadlock"));
        var filingService = service("101");
        var dto = filing("101", 7, false);

        assertThatThrownBy(() -> filingService.file(dto))
                .isInstanceOf(CannotAcquireLockException.class);

        verify(transactions, times(LabMeasurementFilingService.MAX_ATTEMPTS)).getTransaction(any());
    }

    @Test
    void shouldNotRetry_whenTheFailureIsNotALockFailure() {
        when(locks.lockByAccession("ACC-1")).thenThrow(new IllegalStateException("not a lock"));
        var filingService = service("101");
        var dto = filing("101", 7, false);

        assertThatThrownBy(() -> filingService.file(dto))
                .isInstanceOf(IllegalStateException.class);

        verify(transactions, times(1)).getTransaction(any());
    }

    @Test
    void shouldRetryWithFreshTransientMeasurements_whenLockFailureOccursAfterPersist() {
        // Attempt 1 persists the measurement (assigning id=1) and then hits a lock failure when storing
        // extensions; attempt 2 must persist a brand-new transient Measurement with id == null.
        var persistedIdsBeforeInsert = new java.util.ArrayList<Integer>();
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.doAnswer(invocation -> {
            Measurement stored = invocation.getArgument(0);
            persistedIdsBeforeInsert.add(stored.getId());
            org.springframework.test.util.ReflectionTestUtils.setField(stored, "id", ids.incrementAndGet());
            return null;
        }).when(measurementDao).persist(any(Measurement.class));
        doThrow(new CannotAcquireLockException("lock wait on extensions"))
                .doNothing()
                .when(measurementsExtDao).batchPersistAtomically(anyList(), eq(50));

        var result = service("101").file(filing(" 101 ", 7, false));

        assertThat(result).isEqualTo(LabMeasurementFilingService.Result.FILED);
        assertThat(persistedIdsBeforeInsert).containsExactly(null, null);
        verify(transactions, times(2)).getTransaction(any());
    }

    @Test
    void shouldCopyAllMeasurementFieldsDefensively_whenCreatingFiledMeasurementDto() {
        Measurement source = new Measurement();
        org.springframework.test.util.ReflectionTestUtils.setField(source, "id", 99);
        source.setType("A1C");
        source.setDemographicId(7);
        source.setProviderNo("0");
        source.setDataField("6.4");
        source.setMeasuringInstruction("Lab");
        source.setComments("comment");
        source.setDateObserved(new java.util.Date(1_700_000_000_000L));
        source.setAppointmentNo(12);
        source.setCreateDate(new java.util.Date(1_700_000_010_000L));

        FiledMeasurementDto dto = new FiledMeasurementDto(source, Map.of("lab_no", "101"));
        source.setDataField("mutated");
        source.getDateObserved().setTime(0L);
        source.getCreateDate().setTime(0L);

        Measurement copy = dto.newTransientMeasurement();
        assertThat(copy.getId()).isNull();
        assertThat(copy.getType()).isEqualTo("A1C");
        assertThat(copy.getDemographicId()).isEqualTo(7);
        assertThat(copy.getProviderNo()).isEqualTo("0");
        assertThat(copy.getDataField()).isEqualTo("6.4");
        assertThat(copy.getMeasuringInstruction()).isEqualTo("Lab");
        assertThat(copy.getComments()).isEqualTo("comment");
        assertThat(copy.getDateObserved()).isEqualTo(new java.util.Date(1_700_000_000_000L));
        assertThat(copy.getAppointmentNo()).isEqualTo(12);
        assertThat(copy.getCreateDate()).isEqualTo(new java.util.Date(1_700_000_010_000L));

        // Null dates must also copy cleanly without NPE.
        Measurement withNullDates = new Measurement();
        withNullDates.setDateObserved(null);
        withNullDates.setCreateDate(null);
        Measurement nullDatesCopy = new FiledMeasurementDto(withNullDates, Map.of()).newTransientMeasurement();
        assertThat(nullDatesCopy.getDateObserved()).isNull();
        assertThat(nullDatesCopy.getCreateDate()).isNull();
    }

    @Test
    void shouldRecogniseEveryWayTheDatabaseRefusesALock_inTheCauseChain() {
        var driver = new java.sql.SQLTransactionRollbackException("deadlock", "40001", 1213);
        assertThat(LabMeasurementFilingService.isLockFailure(new RuntimeException(new RuntimeException(driver))))
                .isTrue();
        assertThat(LabMeasurementFilingService.isLockFailure(
                new RuntimeException(new java.sql.SQLException("lock wait timeout", "HY000", 1205)))).isTrue();
        assertThat(LabMeasurementFilingService.isLockFailure(
                new jakarta.persistence.LockTimeoutException("timeout"))).isTrue();
        assertThat(LabMeasurementFilingService.isLockFailure(
                new org.hibernate.PessimisticLockException("lock", new java.sql.SQLException(), "select"))).isTrue();
        assertThat(LabMeasurementFilingService.isLockFailure(
                new org.hibernate.exception.LockAcquisitionException("deadlock", new java.sql.SQLException())))
                .isTrue();
        assertThat(LabMeasurementFilingService.isLockFailure(
                new org.hibernate.exception.LockTimeoutException("timeout", new java.sql.SQLException()))).isTrue();
        // Either vendor code alone is enough, whatever the state.
        assertThat(LabMeasurementFilingService.isLockFailure(new java.sql.SQLException("deadlock", "HY000", 1213)))
                .isTrue();
        // Neither another SQL error, nor a failure with no lock anywhere in its chain, nor a cause cycle.
        assertThat(LabMeasurementFilingService.isLockFailure(
                new RuntimeException(new java.sql.SQLException("duplicate", "23000", 1062)))).isFalse();
        assertThat(LabMeasurementFilingService.isLockFailure(new IllegalStateException("x"))).isFalse();
        assertThat(LabMeasurementFilingService.isLockFailure(null)).isFalse();
        var a = new RuntimeException("a");
        var b = new RuntimeException("b", a);
        a.initCause(b);
        assertThat(LabMeasurementFilingService.isLockFailure(a)).isFalse();
    }

    @Test
    void shouldStopRetryingAndKeepTheInterrupt_whenTheBackoffIsInterrupted() {
        when(locks.lockByAccession("ACC-1")).thenThrow(new jakarta.persistence.PersistenceException(
                new jakarta.persistence.PessimisticLockException("deadlock")));
        var filingService = service("101");
        var dto = filing("101", 7, false);
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> filingService.file(dto))
                    .isInstanceOf(jakarta.persistence.PersistenceException.class);

            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            verify(transactions, times(1)).getTransaction(any());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldNotFileUntilTheUploadCommits_whenATransactionIsActive() {
        inTransactionWithSynchronization();
        var service = service("101");

        service.fileAfterCommit(filing("101", 7, false));

        verify(filingQueue).enqueue(101, 7);
        verifyNoInteractions(locks, measurementDao, measurementsExtDao);
        commit();
        verify(filingQueue).complete(101, 7);
        verify(measurementDao).persist(any(Measurement.class));
    }

    @Test
    void shouldFileNothing_whenTheUploadRollsBack() {
        inTransactionWithSynchronization();

        service("101").fileAfterCommit(filing("101", 7, false));
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }

        verifyNoInteractions(locks, measurementDao, measurementsExtDao);
    }

    @Test
    void shouldFileAtOnceAndThrow_whenNoTransactionIsActive() {
        doThrow(new IllegalStateException("broken")).when(measurementDao).persist(any(Measurement.class));
        var filingService = service("101");
        var dto = filing("101", 7, false);

        assertThatThrownBy(() -> filingService.fileAfterCommit(dto))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldLogAuditAndContinueWithTheNextLab_whenAFilingAfterCommitFails() {
        doThrow(new IllegalStateException("Result 7.2 mmol/L for John Doe")).when(measurementDao)
                .persist(org.mockito.ArgumentMatchers.argThat((io.github.carlos_emr.carlos.commn.model.AbstractModel<?> m) ->
                        m instanceof Measurement x && "first".equals(x.getDataField())));
        inTransactionWithSynchronization();
        var service = service("101");
        Measurement first = new Measurement();
        first.setDataField("first");
        service.fileAfterCommit(new LabMeasurementFilingDto("101", 7, false, "ACC-1", null,
                List.of(new FiledMeasurementDto(first, Map.of()))));
        service.fileAfterCommit(filing("101", 7, false));

        try (LogCapture log = LogCapture.forLogger(LabMeasurementFilingService.class)) {
            commit();

            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("101").contains("re-match the lab").doesNotContain("mmol").doesNotContain("John Doe"));
        }
        // The second lab's callback still ran and filed.
        verify(measurementDao, times(2)).persist(any(Measurement.class));
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), any(), anyString(),
                anyString()));
    }

    @Test
    void shouldLogTheQueueFailureSeparately_whenDeferringAFailedFilingThrows() {
        doThrow(new IllegalStateException("private result text")).when(measurementDao).persist(any(Measurement.class));
        when(filingQueue.deferAfterFailure(eq(101), eq(7), any(), any()))
                .thenThrow(new IllegalArgumentException("private retry parameters"));
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", 7, false));

        try (LogCapture log = LogCapture.forLogger(LabMeasurementFilingService.class)) {
            commit();

            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("measurements were not filed", "IllegalStateException"));
            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("Could not update the pending measurement filing for lab 101", "IllegalArgumentException"));
            assertThat(log.messages()).noneMatch(message -> message.contains("private"));
        }
    }

    @Test
    void shouldNotThrow_whenTheAuditRowItselfFails() {
        doThrow(new IllegalStateException("broken")).when(measurementDao).persist(any(Measurement.class));
        logActionMock.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), any(), anyString(),
                anyString())).thenThrow(new IllegalStateException("audit down"));
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", 7, false));

        try (LogCapture log = LogCapture.forLogger(LabMeasurementFilingService.class)) {
            org.assertj.core.api.Assertions.assertThatCode(LabMeasurementFilingServiceUnitTest::commit)
                    .doesNotThrowAnyException();

            assertThat(log.messages()).anySatisfy(message -> assertThat(message).contains("101"));
        }
    }

    @Test
    void shouldRethrowAVirtualMachineError_whenFilingAfterCommit() {
        doThrow(new OutOfMemoryError("heap")).when(measurementDao).persist(any(Measurement.class));
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", 7, false));

        assertThatThrownBy(LabMeasurementFilingServiceUnitTest::commit).isInstanceOf(OutOfMemoryError.class);
    }

    @Test
    void shouldSwallowAnyOtherError_whenFilingAfterCommit() {
        doThrow(new AssertionError("boom")).when(measurementDao).persist(any(Measurement.class));
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", 7, false));

        try (LogCapture log = LogCapture.forLogger(LabMeasurementFilingService.class)) {
            org.assertj.core.api.Assertions.assertThatCode(LabMeasurementFilingServiceUnitTest::commit)
                    .doesNotThrowAnyException();

            assertThat(log.messages()).anySatisfy(message -> assertThat(message).contains("AssertionError"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSayInfoNotError_whenTheReportWasRemovedBeforeTheCallbackRan(boolean queueEntryPresent) {
        when(locks.lockByLabNumber(101)).thenReturn(null);
        when(filingQueue.complete(101, 7)).thenReturn(queueEntryPresent);
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", 7, false));

        try (LogCapture log = LogCapture.forLogger(LabMeasurementFilingService.class)) {
            commit();

            assertThat(log.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.ERROR));
            assertThat(log.messages()).anySatisfy(message -> assertThat(message).contains("removed"));
        }
        verify(filingQueue).complete(101, 7);
        verifyNoInteractions(measurementDao, measurementsExtDao);
    }

    @Test
    void shouldTerminateLogging_whenAfterCommitFailureHasACyclicCauseChain() {
        var first = new IllegalStateException("outer");
        var second = new IllegalArgumentException("inner", first);
        first.initCause(second);
        doThrow(first).when(measurementDao).persist(any(Measurement.class));
        inTransactionWithSynchronization();
        service("101").fileAfterCommit(filing("101", 7, false));

        try (LogCapture log = LogCapture.forLogger(LabMeasurementFilingService.class)) {
            org.assertj.core.api.Assertions.assertThatCode(LabMeasurementFilingServiceUnitTest::commit)
                    .doesNotThrowAnyException();

            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("101").contains("IllegalStateException").contains("IllegalArgumentException"));
        }
    }

    @Test
    void shouldLeaveTheChartUntouchedForAnAlreadySpentQueueItemOrAnInterruptedSweep() {
        var worker = service("101");
        when(filingQueue.complete(101, 7)).thenReturn(false);
        inTransactionWithSynchronization();
        worker.fileAfterCommit(filing("101", 7, false));
        commit();
        verify(filingQueue).complete(101, 7);
        var item = mock(PendingLabMeasurementFiling.class);
        when(filingQueue.pendingAfter(anyInt(), any(), anyInt())).thenReturn(List.of(item));
        Thread.currentThread().interrupt();
        try {
            worker.recoverPendingFilings();
        } finally {
            Thread.interrupted();
        }
        verifyNoInteractions(item, measurementDao, measurementsDeletedDao);
    }

    @Test
    void shouldRefuseAnUnlockedVersionBeforeReadingItsPatientOrWritingMeasurements() {
        var worker = service("100,101");
        when(locks.lockByFillerOrderNumber("FILL-1")).thenReturn(List.of());
        assertThatThrownBy(() -> worker.file(filing("101", 7, false))).hasMessageContaining("locked reports");
        verifyNoInteractions(measurementDao, measurementsDeletedDao);
    }

    @Test
    void shouldRefuseAnUnreadableOrChangedOntarioReplacement() {
        ontarioChain();
        for (var other : java.util.Arrays.asList(null, filing("3", 7, false), filing("2", 8, false))) {
            var worker = ontarioService((lab, patient) -> other);
            assertThatThrownBy(() -> worker.file(ontarioFiling("3", "7.4"))).hasMessageContaining("could not be read");
        }
        verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
    }

    @Test
    void shouldRespectAnUnmatchedRoutingAndNeverReplaceAPatientsReadingWithoutARoute() {
        var worker = service("101");
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(101, "HL7")).thenReturn(List.of());
        assertThat(worker.file(filing("101", 7, false))).isEqualTo(LabMeasurementFilingService.Result.PATIENT_CHANGED);
        var noPatient = new PatientLabRouting();
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(anyInt(), eq("HL7")))
                .thenReturn(List.of(noPatient, routeTo(0)));
        ontarioChain();
        var unmatched = new LabMeasurementFilingDto("3", null, false, true, "ACC-1", "FILL-1", List.of());
        assertThat(ontarioService((lab, patient) -> null).file(unmatched))
                .isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
        verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
    }

    @Nested
    class EpsilonRehearsal {
        private final TemporalPilotDao dao = mock(TemporalPilotDao.class);
        private final ZoneId clinic = ZoneId.of("America/Toronto");
        private MockedStatic<TemporalRehearsal> switchboard;
        private TemporalPilotDao.Evidence evidence;

        @BeforeEach
        void enableRehearsal() throws Exception {
            switchboard = Mockito.mockStatic(TemporalRehearsal.class);
            var config = mock(TemporalRehearsal.class);
            switchboard.when(TemporalRehearsal::enabled).thenReturn(true);
            switchboard.when(TemporalRehearsal::configured).thenReturn(config);
            when(config.clinic()).thenReturn(new ClinicZone(clinic));
            when(filingQueue.rehearsal(any())).thenAnswer(call ->
                    call.<LabMeasurementFilingQueueDao.RehearsalWork<?>>getArgument(0).execute(dao));
            var body = "MSH|^~\\&|SYNTHETIC||||20240701120000||ORU^R01|ABC|P|2.3\rPID|1||7\r"
                    + "OBR|1|||||20240701110000|20240701090000\r"
                    + "OBX|1|NM|A^Test||7|mg|||||F|||20240701100000-0400\r";
            prepareEvidence(body);
        }

        private void prepareEvidence(String body) throws Exception {
            var original = body.replace("||7|mg", "||6|mg");
            var reports = List.of(delivery(100, original), delivery(101, body),
                    delivery(102, original.replace("20240701120000", "20240702120000").replace("|ABC|", "|RESEND|")));
            when(messageDao.findByIds(anyList())).thenAnswer(call -> {
                List<Integer> ids = call.getArgument(0);
                return reports.stream().filter(report -> ids.contains(report.getId())).toList();
            });
            when(messageDao.find(102)).thenReturn(reports.getLast());
            evidence = dao.verify(dao.source(101));
        }

        private Hl7TextMessage delivery(int report, String body) throws Exception {
            var file = EpsilonEnvelope.parse(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var source = new TemporalPilotDao.Source(report, report, 7, 1, file.bytes());
            when(dao.tracked(report)).thenReturn(true);
            when(dao.capturedFor(report, 7)).thenReturn(true);
            when(dao.immediate(report, 7)).thenReturn(42L);
            when(dao.source(report)).thenReturn(source);
            when(dao.verify(source)).thenReturn(new TemporalPilotDao.Evidence(
                    file.fragments().getFirst(), "CANDIDATE", Optional.of(clinic)));
            var message = new Hl7TextMessage();
            org.springframework.test.util.ReflectionTestUtils.setField(message, "id", report);
            message.setType("EPSILON");
            message.setBase64EncodedeMessage(java.util.Base64.getEncoder().encodeToString(file.bytes()));
            return message;
        }

        @AfterEach
        void restoreConfiguration() {
            switchboard.close();
        }

        private LabMeasurementFilingDto epsilon(String lab) {
            var measurement = stored(7);
            if (!"101".equals(lab)) measurement.setDataField("6");
            var row = new FiledMeasurementDto(measurement, Map.of("lab_no", lab, "identifier", "A", "other_id", "0-0"));
            return new LabMeasurementFilingDto(lab, 7, false, "ACC-1", "FILL-1", List.of(row)).withAttempt(0);
        }

        @Test
        void shouldKeepTheCorrection_whenTheOriginalIsResentBeforeEitherCallback() throws Exception {
            var filing = service("102,100,101");
            when(dao.pending(102, 7)).thenReturn(12L);
            when(dao.pending(101, 7)).thenReturn(11L);
            filing.filedAfterCommit(epsilon("102").withAttempt(12));
            verify(dao).finish(12, "NOT_CURRENT");
            verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao);

            filing.filedAfterCommit(epsilon("101").withAttempt(11));
            verify(dao).finish(11, "FILED");
            var filed = org.mockito.ArgumentCaptor.forClass(Measurement.class);
            verify(measurementDao).persist(filed.capture());
            assertThat(filed.getValue().getDataField()).isEqualTo("7");
        }

        @Test
        void shouldRankEpsilonByFirstDeliveryOnlyDuringRehearsal_whenRematchingThePatient() {
            String[] chain = {"102", "100", "101"};
            assertThat(Hl7textResultsData.currentMeasurementVersion(chain)).isEqualTo("101");
            switchboard.when(TemporalRehearsal::enabled).thenReturn(false);
            assertThat(Hl7textResultsData.currentMeasurementVersion(chain)).isEqualTo("102");
        }

        private Measurement linkedPriorReading() throws Exception {
            var prior = stored(7);
            org.springframework.test.util.ReflectionTestUtils.setField(prior, "id", 68);
            when(measurementDao.findByValue("lab_no", "100")).thenReturn(List.of(prior));
            when(dao.linked(68, 100, 7)).thenReturn(true);
            Mockito.doAnswer(call -> {
                var rows = call.<List<MeasurementsDeleted>>getArgument(0);
                org.springframework.test.util.ReflectionTestUtils.setField(rows.getFirst(), "id", 91);
                return null;
            }).when(measurementsDeletedDao).batchPersistAtomically(anyList());
            return prior;
        }

        @Test
        void shouldArchiveOnlyTheLinkedPriorReadingAndBindItsReplacement() throws Exception {
            var prior = linkedPriorReading();
            assertThat(service("100,101").file(epsilon("101"))).isEqualTo(LabMeasurementFilingService.Result.FILED);
            var order = inOrder(dao, measurementDao);
            order.verify(dao).archive(68, 7, 91);
            order.verify(measurementDao).batchRemoveAtomically(List.of(prior));
            order.verify(dao).link(42, 101, 7, 1, 1, 1, 1);
            order.verify(dao).finish(42, "FILED");
        }

        private static Object[] destination(String code, String instruction) {
            var mapping = new MeasurementMap();
            mapping.setIdentCode(code);
            var type = new MeasurementType();
            type.setMeasuringInstruction(instruction);
            return new Object[]{null, mapping, type};
        }

        private LabMeasurementFilingDto readTwoResults(List<Object[]> secondMappings) throws Exception {
            prepareEvidence(evidence.group().body() + "OBX|2|NM|B^Other||8|mg|||||F|||20240701110000-0400\r");
            var handler = new EpsilonHandler();
            handler.init(evidence.group().body());
            var report = new Hl7TextInfo();
            report.setAccessionNumber("ACC-1");
            report.setFillerOrderNum("FILL-1");
            when(((Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class)).findLabId(101)).thenReturn(report);
            var message = new Hl7TextMessage();
            message.setType("EPSILON");
            when(messageDao.find(101)).thenReturn(message);
            var maps = createAndRegisterMock(MeasurementMapDao.class);
            when(maps.findMeasurements("FLOWSHEET", "A", "%")).thenReturn(List.<Object[]>of(destination("A1C", "Lab")));
            when(maps.findMeasurements("FLOWSHEET", "B", "%")).thenReturn(secondMappings);
            var properties = mock(CarlosProperties.class);
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", ".*")).thenReturn(".*");
            try (var factory = Mockito.mockStatic(Factory.class); var config = Mockito.mockStatic(CarlosProperties.class)) {
                factory.when(() -> Factory.getHandler("101")).thenReturn(handler);
                config.when(CarlosProperties::getInstance).thenReturn(properties);
                var filing = Hl7textResultsData.readMeasurementFiling("101", "7");
                verify(maps).findMeasurements("FLOWSHEET", "B", "%");
                return filing;
            }
        }

        static List<Arguments> invalidMappings() {
            return List.of(
                    Arguments.of("no match", List.of()),
                    Arguments.of("blank type", List.<Object[]>of(destination(" ", "Lab"))),
                    Arguments.of("different types", List.of(destination("GLU", "Lab"), destination("A1C", "Lab"))),
                    Arguments.of("different instructions", List.of(destination("GLU", "Lab"), destination("GLU", "Home"))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidMappings")
        void shouldHoldBothResultsAndKeepThePriorReading(String reason, List<Object[]> mappings) throws Exception {
            linkedPriorReading();
            var filing = readTwoResults(mappings);

            assertThat(service("100,101").file(filing)).isEqualTo(LabMeasurementFilingService.Result.HELD);
            verify(dao).finish(42, "HELD");
            verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao);
        }

        @Test
        void shouldFileBothResultsWhenAliasesResolveToOneDestination() throws Exception {
            var filing = readTwoResults(List.of(destination("GLU", ""), destination("GLU", "")));

            assertThat(service("100,101").file(filing)).isEqualTo(LabMeasurementFilingService.Result.FILED);
            verify(measurementDao, times(2)).persist(any(Measurement.class));
            verify(dao).finish(42, "FILED");
        }

        @Test
        void shouldPreserveLegacyEpsilonMappingWhenRehearsalIsDisabled() throws Exception {
            switchboard.when(TemporalRehearsal::enabled).thenReturn(false);
            var filing = readTwoResults(List.of(destination("GLU", "Lab"), destination("A1C", "Lab")));

            assertThat(filing.temporalAttempt()).isNull();
            assertThat(filing.measurements()).extracting(row -> row.measurement().getType()).containsExactly("A1C", "A1C");
        }

        @Test
        void shouldHoldBeforeArchivingForAnUntrustedSourceOwnerOrLink() throws Exception {
            var filing = service("100,101");
            var input = epsilon("101");
            var held = LabMeasurementFilingService.Result.HELD;
            when(dao.capturedFor(101, 7)).thenReturn(false, true);
            assertThat(filing.file(input)).isEqualTo(held);
            assertThat(filing.file(filing("101", 7, false).withAttempt(0))).isEqualTo(held);
            when(dao.tracked(100)).thenReturn(false, true);
            assertThat(filing.file(input)).isEqualTo(held);
            var original = dao.source(100);
            when(dao.source(100)).thenReturn(new TemporalPilotDao.Source(100, 100, 8, 1, new byte[0]), original);
            assertThat(filing.file(input)).isEqualTo(held);
            when(dao.verify(original)).thenReturn(new TemporalPilotDao.Evidence(evidence.group(), "HELD", Optional.empty()), evidence);
            assertThat(filing.file(input)).isEqualTo(held);
            var unlinked = stored(7);
            org.springframework.test.util.ReflectionTestUtils.setField(unlinked, "id", 2);
            when(measurementDao.findByValue("lab_no", "100")).thenReturn(List.of(stored(8))).thenReturn(List.of(unlinked));
            assertThat(filing.file(input)).isEqualTo(held);
            assertThat(filing.file(input)).isEqualTo(held);
            verify(dao, times(7)).finish(42, "HELD");
            verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldRejectChangedSourcesAndPreserveAnUnrelatedLegacyChain() throws Exception {
            var filing = service("100,101");
            assertThat(filing.file(epsilon("100"))).isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
            assertThatThrownBy(() -> filing.file(filing("101", 7, false))).hasMessageContaining("source");
            when(dao.tracked(101)).thenReturn(false);
            assertThatThrownBy(() -> filing.file(epsilon("101"))).hasMessageContaining("source");
            assertThatThrownBy(() -> filing.file(filing("101", 7, false))).hasMessageContaining("Mixed");
            when(dao.tracked(100)).thenReturn(false);
            assertThat(filing.file(filing("101", 7, false))).isEqualTo(LabMeasurementFilingService.Result.FILED);
        }

        @Test
        void shouldRejectAMalformedLegacyVersionBeforeCrossingARehearsalBoundary() throws Exception {
            when(dao.tracked(101)).thenReturn(false);
            var worker = new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao,
                    measurementsExtDao, measurementsDeletedDao, filingQueue, (lab, include) -> "invalid,101");
            assertThatThrownBy(() -> worker.file(filing("101", 7, true)))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("Malformed lab number");
            verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao);
        }

        @Test
        void shouldRetireOnlyTheMatchingAttemptWhenARemovedReportHasCallbacksInFlight() throws Exception {
            var filing = service("101");
            when(locks.lockByLabNumber(101)).thenReturn(null);
            when(dao.pending(101, 7)).thenReturn(10L, 10L, 11L);
            when(filingQueue.complete(101, 7)).thenReturn(false, true);

            filing.filedAfterCommit(epsilon("101").withAttempt(9)); // Superseded before callback
            verify(filingQueue, never()).complete(101, 7);
            filing.filedAfterCommit(epsilon("101").withAttempt(10)); // Already consumed
            verify(dao, never()).finish(10, "LAB_REMOVED");
            filing.filedAfterCommit(epsilon("101").withAttempt(11));

            verify(filingQueue, times(2)).complete(101, 7);
            verify(dao, never()).finish(9, "LAB_REMOVED");
            verify(dao).finish(11, "LAB_REMOVED");
            verifyNoInteractions(measurementDao, measurementsDeletedDao, measurementsExtDao, patientRoutings);
        }

        @Test
        void shouldSpendOnlyThePendingAttemptCommittedByThisUpload() throws Exception {
            var filing = service("101");
            when(dao.enqueue(101, 7)).thenReturn(9L, 10L, 11L);
            when(dao.pending(101, 7)).thenReturn(0L, 11L, 11L);
            inTransactionWithSynchronization();
            for (int index = 0; index < 3; index++) filing.fileAfterCommit(epsilon("101"));
            verify(filingQueue, never()).complete(101, 7);
            commit();
            verify(filingQueue).complete(101, 7);
            verify(dao).finish(11, "FILED");
            verify(measurementDao).persist(any(Measurement.class));
        }

        private LabMeasurementFilingService recovery(Integer patient) {
            var entry = mock(PendingLabMeasurementFiling.class);
            when(entry.getId()).thenReturn(101);
            when(entry.getPatient()).thenReturn(patient);
            when(filingQueue.pendingAfter(anyInt(), any(), anyInt())).thenReturn(List.of(entry));
            return service("101");
        }

        @Test
        void shouldRecoverOnlyTheCurrentAttemptAndRetireRemovedReports() throws Exception {
            var filing = recovery(7);
            var source = epsilon("101");
            when(dao.pending(101, 7)).thenReturn(12L);
            try (var data = Mockito.mockStatic(Hl7textResultsData.class)) {
                data.when(() -> Hl7textResultsData.readMeasurementFiling("101", "7")).thenReturn(source)
                        .thenThrow(new IllegalStateException("no source"));
                data.when(() -> Hl7textResultsData.filterMatchingLabs(eq("101"), any())).thenReturn("101");
                data.when(() -> Hl7textResultsData.currentVersion(any(), eq(false), eq(true))).thenReturn("101");
                filing.recoverPendingFilings();
                verify(dao).finish(12, "FILED");
                when(filingQueue.discardIfReportInfoMissing(101, 7)).thenReturn(true);
                filing.recoverPendingFilings();
                verify(dao).finish(12, "LAB_REMOVED");
            }
        }

        @Test
        void shouldNeverDeferANewerAttemptOrAnUnversionedRehearsal() throws Exception {
            var filing = recovery(null);
            when(dao.pending(101, 0)).thenReturn(0L, 3L, 4L, 5L);
            try (var data = Mockito.mockStatic(Hl7textResultsData.class)) {
                data.when(() -> Hl7textResultsData.readMeasurementFiling("101", "0"))
                        .thenReturn(filing("101", null, false));
                filing.recoverPendingFilings(); // Missing revision
                filing.recoverPendingFilings(); // Another attempt has already replaced it
                when(dao.tracked(101)).thenReturn(true, false, false, true);
                filing.recoverPendingFilings(); // Removed between read and deferral
                data.when(() -> Hl7textResultsData.readMeasurementFiling("101", "0")).thenReturn(epsilon("101"));
                filing.recoverPendingFilings(); // A legacy queue item became tracked
            }
            verify(filingQueue, never()).deferAfterFailure(anyInt(), any(), any(), any());
            verifyNoInteractions(measurementsDeletedDao, measurementsExtDao);
        }

        @Test
        void shouldDeferOnlyAnUnchangedFailureAndDiscardMissingLegacyReports() throws Exception {
            var filing = recovery(7);
            when(dao.pending(101, 7)).thenReturn(14L);
            try (var data = Mockito.mockStatic(Hl7textResultsData.class)) {
                data.when(() -> Hl7textResultsData.readMeasurementFiling("101", "7"))
                        .thenThrow(new IllegalStateException("unreadable"));
                filing.recoverPendingFilings();
                verify(filingQueue).deferAfterFailure(eq(101), eq(7), any(), any());
                when(dao.tracked(101)).thenReturn(false);
                when(filingQueue.discardIfReportInfoMissing(101, 7)).thenReturn(true);
                filing.recoverPendingFilings();
                verify(dao, never()).finish(anyInt(), any());
            }
        }
    }
}
