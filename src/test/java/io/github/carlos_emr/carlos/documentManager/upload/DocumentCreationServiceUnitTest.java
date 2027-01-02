/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DocumentStorageDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.DocumentStorage;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * Unit tests for {@link DocumentCreationService} transaction boundaries, DEF-078 missing
 * {@code doctor} role handling, and rollback confirmation reporting.
 */
@Tag("unit")
@Tag("documentManager")
@DisplayName("DocumentCreationService Unit Tests")
class DocumentCreationServiceUnitTest extends CarlosUnitTestBase {

    private DocumentStorageDao storageDao;
    private SecRoleDao secRoleDao;
    private CaseManagementManager caseManagementManager;
    private RecordingTransactions transactions;
    private DocumentCreationService service;

    private static final class RecordingTransactions extends AbstractPlatformTransactionManager {
        private static final long serialVersionUID = 1L;
        private int begun;
        private boolean committed;
        private boolean rolledBack;
        private boolean failCommit;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begun++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            committed = true;
            if (failCommit) {
                throw new TransactionSystemException("synthetic unconfirmed commit");
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rolledBack = true;
        }
    }

    @BeforeEach
    void setUp() {
        storageDao = mock(DocumentStorageDao.class);
        secRoleDao = mock(SecRoleDao.class);
        caseManagementManager = mock(CaseManagementManager.class);
        transactions = new RecordingTransactions();
        service = new DocumentCreationService(storageDao, secRoleDao, caseManagementManager, transactions);
    }

    @Test
    void shouldCreateDocumentTypeDocumentNoteAndLink_inOneTransaction() {
        SecRole doctor = mock(SecRole.class);
        when(doctor.getId()).thenReturn(7);
        when(secRoleDao.findByName("doctor")).thenReturn(doctor);
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(88L);
        EDoc doc = sampleDoc();
        Date now = new Date(1_760_000_000_000L);
        DocumentCreationService.ChartNoteRequest noteRequest = new DocumentCreationService.ChartNoteRequest(
                "42", "3", "999998", now, "2026-05-01", "FAKE Letter");

        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtil.when(() -> EDocUtil.getDoctypes("demographic")).thenReturn(new ArrayList<>(List.of("Lab")));
            eDocUtil.when(() -> EDocUtil.addDocTypeSQL("Consult", "demographic")).thenAnswer(call -> null);
            eDocUtil.when(() -> EDocUtil.addDocumentSQL(doc)).thenReturn("501");
            eDocUtil.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);
            eDocUtil.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);

            assertThat(service.createDocument(doc, "demographic", "Consult", noteRequest)).isEqualTo("501");

            eDocUtil.verify(() -> EDocUtil.addDocTypeSQL("Consult", "demographic"));
            eDocUtil.verify(() -> EDocUtil.addDocumentSQL(doc));
            ArgumentCaptor<CaseManagementNote> noteCaptor = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(caseManagementManager).saveNoteSimpleReturnID(noteCaptor.capture());
            assertThat(noteCaptor.getValue().getReporter_caisi_role()).isEqualTo("7");
            ArgumentCaptor<CaseManagementNoteLink> linkCaptor = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
            eDocUtil.verify(() -> EDocUtil.addCaseMgmtNoteLink(linkCaptor.capture()));
            assertThat(linkCaptor.getValue().getTableId()).isEqualTo(501L);
            assertThat(linkCaptor.getValue().getNoteId()).isEqualTo(88L);
        }

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.committed).isTrue();
        assertThat(transactions.rolledBack).isFalse();
    }

    @Test
    @DisplayName("should save chart note with role 0 when doctor role is missing (DEF-078)")
    void shouldSaveChartNoteWithFallbackRole_whenDoctorRoleIsMissing() {
        when(secRoleDao.findByName("doctor")).thenReturn(null);
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(91L);
        EDoc doc = sampleDoc();
        DocumentCreationService.ChartNoteRequest noteRequest = new DocumentCreationService.ChartNoteRequest(
                "42", "0", "999998", new Date(1_760_000_000_000L), "2026-05-01", "FAKE Letter");

        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtil.when(() -> EDocUtil.getDoctypes("demographic")).thenReturn(new ArrayList<>(List.of("Consult")));
            eDocUtil.when(() -> EDocUtil.addDocumentSQL(doc)).thenReturn("502");
            eDocUtil.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);
            eDocUtil.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);

            assertThat(service.createDocument(doc, "demographic", "Consult", noteRequest)).isEqualTo("502");
        }

        ArgumentCaptor<CaseManagementNote> noteCaptor = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(caseManagementManager).saveNoteSimpleReturnID(noteCaptor.capture());
        assertThat(noteCaptor.getValue().getReporter_caisi_role()).isEqualTo("0");
        assertThat(transactions.committed).isTrue();
    }

    @Test
    void shouldReportConfirmedRollback_whenNoteLinkPersistenceFails() {
        when(secRoleDao.findByName("doctor")).thenReturn(new SecRole());
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(92L);
        EDoc doc = sampleDoc();
        DocumentCreationService.ChartNoteRequest noteRequest = new DocumentCreationService.ChartNoteRequest(
                "42", "0", "999998", new Date(1_760_000_000_000L), "2026-05-01", "FAKE Letter");

        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtil.when(() -> EDocUtil.getDoctypes("demographic")).thenReturn(new ArrayList<>(List.of("Consult")));
            eDocUtil.when(() -> EDocUtil.addDocumentSQL(doc)).thenReturn("503");
            eDocUtil.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);
            eDocUtil.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenThrow(new IllegalStateException("synthetic link failure"));

            assertThatThrownBy(() -> service.createDocument(doc, "demographic", "Consult", noteRequest))
                    .isInstanceOf(DocumentCreationService.CreationFailure.class)
                    .satisfies(error -> assertThat(((DocumentCreationService.CreationFailure) error).rollbackConfirmed())
                            .isTrue());
        }

        assertThat(transactions.rolledBack).isTrue();
        assertThat(transactions.committed).isFalse();
    }

    @Test
    void shouldReportUnconfirmedRollback_whenCommitFails() {
        transactions.failCommit = true;
        EDoc doc = sampleDoc();

        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtil.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Consult")));
            eDocUtil.when(() -> EDocUtil.addDocumentSQL(doc)).thenReturn("504");

            assertThatThrownBy(() -> service.createDocument(doc, "provider", "Consult", null))
                    .isInstanceOf(DocumentCreationService.CreationFailure.class)
                    .satisfies(error -> assertThat(((DocumentCreationService.CreationFailure) error).rollbackConfirmed())
                            .isFalse());
        }
    }

    @Test
    void shouldPersistDocumentBytesInTransaction_andReturnGeneratedId() {
        byte[] content = {1, 2, 3, 4};
        doAnswer(call -> {
            DocumentStorage entity = call.getArgument(0);
            ReflectionTestUtils.setField(entity, "id", 73);
            return null;
        }).when(storageDao).persist(any(DocumentStorage.class));

        assertThat(service.storeDocumentInDatabase(content, 19)).isEqualTo(73);
        ArgumentCaptor<DocumentStorage> captor = ArgumentCaptor.forClass(DocumentStorage.class);
        verify(storageDao).persist(captor.capture());
        assertThat(captor.getValue().getFileContents()).containsExactly(content);
        assertThat(captor.getValue().getDocumentNo()).isEqualTo(19);
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.committed).isTrue();
    }

    private static EDoc sampleDoc() {
        return new EDoc("FAKE Letter", "Consult", "fake-letter.pdf", "", "999998", "999998",
                "local", 'A', "2026-05-01", "", "", "demographic", "42");
    }
}
