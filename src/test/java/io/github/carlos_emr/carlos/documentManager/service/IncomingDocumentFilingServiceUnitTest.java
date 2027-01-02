/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.service;

import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for transactional incoming document filing, strict provider routing, and chart note
 * creation in {@link IncomingDocumentFilingService}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
class IncomingDocumentFilingServiceUnitTest extends CarlosUnitTestBase {

    private CtlDocumentDao ctlDocumentDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private SecRoleDao secRoleDao;
    private CaseManagementManager caseManagementManager;
    private RecordingTransactionManager transactions;
    private IncomingDocumentFilingService service;

    @BeforeEach
    void setUp() {
        ctlDocumentDao = mock(CtlDocumentDao.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        secRoleDao = mock(SecRoleDao.class);
        caseManagementManager = mock(CaseManagementManager.class);
        transactions = new RecordingTransactionManager();
        service = new IncomingDocumentFilingService(
                ctlDocumentDao,
                providerInboxRoutingDao,
                patientLabRoutingDao,
                secRoleDao,
                caseManagementManager,
                new ConfirmedTransaction(transactions));
    }

    @Test
    void shouldCommitDocumentRoutingAndChartNote_whenFilingDemographicDocument() {
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setId(new CtlDocumentPK("demographic", 100, 42));
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of());
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(ctlDocument);
        SecRole doctorRole = mock(SecRole.class);
        when(doctorRole.getId()).thenReturn(7);
        when(secRoleDao.findByName("doctor")).thenReturn(doctorRole);
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(99L);

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        Date now = new Date(1700000000000L);
        AtomicBoolean programResolved = new AtomicBoolean();

        IncomingDocumentFilingService.IncomingFilingCommand command =
                new IncomingDocumentFilingService.IncomingFilingCommand(
                        sampleDocument(), 100, "DOC", "FAKE intake",
                        new String[]{"999998"}, "999998", "127.0.0.1", "999998", 3,
                        () -> {
                            programResolved.set(true);
                            return "12";
                        });

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            edocUtil.when(EDocUtil::getDmsDateTimeAsDate).thenReturn(now);
            edocUtil.when(() -> EDocUtil.getProvider("999998")).thenReturn(provider);

            int filedId = service.fileIncomingDocument(command);

            assertThat(filedId).isEqualTo(42);
            assertThat(programResolved).isTrue();
            assertThat(transactions.commits).isOne();
            assertThat(transactions.rollbacks).isZero();
            assertThat(command.document().getContentType()).isEqualTo("application/pdf");
            assertThat(command.document().getNumberOfPages()).isEqualTo(3);

            verify(providerInboxRoutingDao).addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
            verify(patientLabRoutingDao).persist(any(PatientLabRouting.class));
            verify(ctlDocumentDao).merge(ctlDocument);
            logActionMock.verify(() -> LogAction.addLog(
                    "999998", LogConst.ADD, LogConst.CON_DOCUMENT, "42", "127.0.0.1", "100"));

            ArgumentCaptor<CaseManagementNote> noteCaptor = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(caseManagementManager).saveNoteSimpleReturnID(noteCaptor.capture());
            assertThat(noteCaptor.getValue().getProgram_no()).isEqualTo("12");
            assertThat(noteCaptor.getValue().getReporter_caisi_role()).isEqualTo("7");
            assertThat(noteCaptor.getValue().getNote()).contains("FAKE intake", "FAKE Clinician");

            ArgumentCaptor<CaseManagementNoteLink> linkCaptor = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
            edocUtil.verify(() -> EDocUtil.addCaseMgmtNoteLink(linkCaptor.capture()));
            assertThat(linkCaptor.getValue().getTableName()).isEqualTo(CaseManagementNoteLink.DOCUMENT);
            assertThat(linkCaptor.getValue().getTableId()).isEqualTo(42L);
            assertThat(linkCaptor.getValue().getNoteId()).isEqualTo(99L);
        }
    }

    @Test
    void shouldUseFallbackRoleAndDocLabType_whenDoctorRoleIsMissing() {
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setId(new CtlDocumentPK("demographic", 100, 42));
        when(patientLabRoutingDao.findByLabNoAndLabType(42, LabResultData.DOCUMENT)).thenReturn(List.of());
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(ctlDocument);
        when(secRoleDao.findByName("doctor")).thenReturn(null);
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(99L);

        IncomingDocumentFilingService.IncomingFilingCommand command =
                new IncomingDocumentFilingService.IncomingFilingCommand(
                        sampleDocument(), 100, "Consult", "FAKE consult",
                        null, "999998", "127.0.0.1", "999998", 1, () -> "12");

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            edocUtil.when(EDocUtil::getDmsDateTimeAsDate).thenReturn(new Date(1700000000000L));
            edocUtil.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);

            assertThat(service.fileIncomingDocument(command)).isEqualTo(42);
            verify(patientLabRoutingDao).findByLabNoAndLabType(42, LabResultData.DOCUMENT);
            verify(patientLabRoutingDao, never()).findByLabNoAndLabType(42, "Consult");
            ArgumentCaptor<CaseManagementNote> noteCaptor = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(caseManagementManager).saveNoteSimpleReturnID(noteCaptor.capture());
            assertThat(noteCaptor.getValue().getReporter_caisi_role()).isEqualTo("0");
            assertThat(transactions.commits).isOne();
            assertThat(transactions.rollbacks).isZero();
        }
    }

    @Test
    void shouldSkipChartNoteAndProgramLookup_whenCtlDocumentIsNotDemographic() {
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setId(new CtlDocumentPK("lab", 100, 42));
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of());
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(ctlDocument);
        AtomicBoolean programResolved = new AtomicBoolean();

        IncomingDocumentFilingService.IncomingFilingCommand command =
                new IncomingDocumentFilingService.IncomingFilingCommand(
                        sampleDocument(), 100, "DOC", "FAKE lab",
                        null, "999998", "127.0.0.1", "999998", 1,
                        () -> {
                            programResolved.set(true);
                            return "12";
                        });

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");

            assertThat(service.fileIncomingDocument(command)).isEqualTo(42);
            assertThat(programResolved).isFalse();
            assertThat(transactions.commits).isOne();
            verifyNoInteractions(caseManagementManager, secRoleDao);
            edocUtil.verify(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)), never());
        }
    }

    @Test
    void shouldRollbackWholeFiling_whenStrictProviderRoutingFails() {
        doThrow(new SecurityException("denied"))
                .when(providerInboxRoutingDao)
                .addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);

        IncomingDocumentFilingService.IncomingFilingCommand command =
                new IncomingDocumentFilingService.IncomingFilingCommand(
                        sampleDocument(), 100, "DOC", "FAKE intake",
                        new String[]{"999998"}, "999998", "127.0.0.1", "999998", 2, () -> "0");

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");

            assertThatThrownBy(() -> service.fileIncomingDocument(command))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("denied");
        }

        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
        verifyNoInteractions(patientLabRoutingDao, ctlDocumentDao, caseManagementManager);
    }

    @Test
    void shouldRollbackWholeFiling_whenNoteLinkSaveFails() {
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setId(new CtlDocumentPK("demographic", 100, 42));
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of());
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(ctlDocument);
        SecRole doctorRole = mock(SecRole.class);
        when(doctorRole.getId()).thenReturn(7);
        when(secRoleDao.findByName("doctor")).thenReturn(doctorRole);
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(99L);

        IncomingDocumentFilingService.IncomingFilingCommand command =
                new IncomingDocumentFilingService.IncomingFilingCommand(
                        sampleDocument(), 100, "DOC", "FAKE intake",
                        null, "999998", "127.0.0.1", "999998", 2, () -> "0");

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            edocUtil.when(EDocUtil::getDmsDateTimeAsDate).thenReturn(new Date(1700000000000L));
            edocUtil.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenThrow(new IllegalStateException("note link failed"));

            assertThatThrownBy(() -> service.fileIncomingDocument(command))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("note link failed");
        }

        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldWrapInUnconfirmedException_whenFilingCommitFails() {
        transactions.failCommit = true;
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setId(new CtlDocumentPK("lab", 100, 42));
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of());
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(ctlDocument);

        IncomingDocumentFilingService.IncomingFilingCommand command =
                new IncomingDocumentFilingService.IncomingFilingCommand(
                        sampleDocument(), 100, "DOC", "FAKE intake",
                        null, "999998", "127.0.0.1", "999998", 1, () -> "0");

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");

            assertThatThrownBy(() -> service.fileIncomingDocument(command))
                    .isInstanceOf(ConfirmedTransaction.UnconfirmedException.class)
                    .hasCauseInstanceOf(TransactionSystemException.class);
        }
    }

    @Test
    void shouldRejectAllProvidersBeforeRouting_whenAnyProviderIdIsInvalid() {
        assertThatThrownBy(() -> service.routeDocumentToProviders(new String[]{"999998", "bad provider"}, "42"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid selected provider");

        verifyNoInteractions(providerInboxRoutingDao);
    }

    private static EDoc sampleDocument() {
        return new EDoc("FAKE intake", "DOC", "20260526120000000~FAKE.pdf", "",
                "999998", "999998", "", 'A', "2026/05/26", "", "", "demographic", "100", false);
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private static final long serialVersionUID = 1L;
        private int commits;
        private int rollbacks;
        private boolean failCommit;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // Only commit and rollback counts are observed by this in-memory fixture.
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (failCommit) {
                throw new TransactionSystemException("Unconfirmed commit");
            }
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
