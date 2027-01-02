/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.service;

import java.sql.Date;
import java.util.List;
import java.util.Set;

import jakarta.persistence.OptimisticLockException;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for transactional metadata updates and provider unlinks in {@link DocumentMetadataService}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
class DocumentMetadataServiceUnitTest extends CarlosUnitTestBase {

    private DocumentDao documentDao;
    private CtlDocumentDao ctlDocumentDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private DemographicDao demographicDao;
    private DemographicMergedDao demographicMergedDao;
    private DocumentAssignmentHistory documentAssignmentHistory;
    private SecurityInfoManager securityInfoManager;
    private RecordingTransactionManager transactions;
    private DocumentMetadataService service;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        documentDao = mock(DocumentDao.class);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        demographicDao = mock(DemographicDao.class);
        demographicMergedDao = mock(DemographicMergedDao.class);
        documentAssignmentHistory = mock(DocumentAssignmentHistory.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        QueueDocumentLinkDao queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);

        registerMock(DocumentDao.class, documentDao);
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);

        transactions = new RecordingTransactionManager();
        service = new DocumentMetadataService(
                documentDao,
                ctlDocumentDao,
                providerInboxRoutingDao,
                patientLabRoutingDao,
                demographicDao,
                demographicMergedDao,
                documentAssignmentHistory,
                securityInfoManager,
                new ConfirmedTransaction(transactions));

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);

        Document document = new Document(42);
        document.setRestrictToProgram(false);
        document.setStatus('A');
        when(documentDao.find(42)).thenReturn(document);
        when(documentDao.findForPageMutation(42)).thenReturn(document);
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(patientLink(10));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10)));
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());
        when(patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(42, LabResultData.DOCUMENT)).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of());
        when(demographicDao.lockForMerge(anyInt())).thenReturn(true);
        when(demographicMergedDao.findCurrentByDemographicNo(anyInt())).thenReturn(List.of());
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("10"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("20"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(providerInboxRoutingDao.removeLinkFromDocument(LabResultData.DOCUMENT, 42, "0")).thenReturn(true);
    }

    @Test
    void shouldRollbackAndRethrow_whenProviderRoutingFailsDuringMetadataUpdate() {
        DocumentMetadataService.MetadataUpdateCommand command =
                new DocumentMetadataService.MetadataUpdateCommand(
                        42, "10", "10", "FAKE description", "Lab", Date.valueOf("2026-09-28"),
                        new String[]{"999998"});
        doThrow(new IllegalStateException("routing failure"))
                .when(providerInboxRoutingDao)
                .addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);

        assertThatThrownBy(() -> service.updateMetadata(loggedInInfo, command))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("routing failure");

        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
        verify(documentDao, never()).merge(any(Document.class));
        verify(patientLabRoutingDao, never()).persist(any());
        verifyNoInteractions(documentAssignmentHistory);
    }

    @Test
    void shouldWrapInUnconfirmedException_whenMetadataCommitFails() {
        transactions.failCommit = true;
        DocumentMetadataService.MetadataUpdateCommand command =
                new DocumentMetadataService.MetadataUpdateCommand(
                        42, "10", "10", "FAKE description", "Lab", Date.valueOf("2026-09-28"), null);

        assertThatThrownBy(() -> service.updateMetadata(loggedInInfo, command))
                .isInstanceOf(ConfirmedTransaction.UnconfirmedException.class)
                .hasCauseInstanceOf(TransactionSystemException.class);
    }

    @Test
    void shouldReplaceOwnershipAndRecordHistory_whenMovingDocumentToNewPatient() {
        CtlDocument oldLink = patientLink(10);
        when(ctlDocumentDao.remove(oldLink.getId())).thenReturn(true);
        DocumentMetadataService.MetadataUpdateCommand command =
                new DocumentMetadataService.MetadataUpdateCommand(
                        42, "20", "10", "FAKE moved", "Consult", Date.valueOf("2026-09-28"), null);

        DocumentMetadataService.MetadataUpdateResult result = service.updateMetadata(loggedInInfo, command);

        assertThat(result.documentId()).isEqualTo("42");
        assertThat(result.patient()).isEqualTo("20");
        assertThat(transactions.commits).isOne();
        verify(ctlDocumentDao).persist(any(CtlDocument.class));
        verify(ctlDocumentDao).remove(oldLink.getId());
        verify(patientLabRoutingDao).persist(any());
        verify(documentAssignmentHistory).record(eq(loggedInInfo), any(Document.class), eq(Set.of(10)), eq(20), eq(true));
    }

    @Test
    void shouldRollbackWithOptimisticLockException_whenFiledPatientIsStale() {
        DocumentMetadataService.MetadataUpdateCommand command =
                new DocumentMetadataService.MetadataUpdateCommand(
                        42, "20", "30", "FAKE stale", "Lab", Date.valueOf("2026-09-28"), null);

        assertThatThrownBy(() -> service.updateMetadata(loggedInInfo, command))
                .isInstanceOf(OptimisticLockException.class);

        assertThat(transactions.rollbacks).isOne();
        verify(documentDao, never()).merge(any(Document.class));
    }

    @Test
    void shouldRejectInvalidSelectionBeforeTransaction_whenRemovingProviderLink() {
        assertThatThrownBy(() -> service.removeProviderLink(loggedInInfo, 0, "999998"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.removeProviderLink(loggedInInfo, 42, "bad provider"))
                .isInstanceOf(SecurityException.class);

        assertThat(transactions.commits + transactions.rollbacks).isZero();
        verifyNoInteractions(providerInboxRoutingDao);
    }

    @Test
    void shouldRollbackAndExcludeRetainedRows_whenUnlinkingProviders() {
        when(providerInboxRoutingDao.removeLinkFromDocument(LabResultData.DOCUMENT, 42, "999998")).thenReturn(false);
        assertThatThrownBy(() -> service.removeProviderLink(loggedInInfo, 42, "999998"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Provider unlink was not confirmed");
        assertThat(transactions.rollbacks).isOne();

        when(providerInboxRoutingDao.removeLinkFromDocument(LabResultData.DOCUMENT, 42, "999998")).thenReturn(true);
        ProviderInboxItem removed = new ProviderInboxItem();
        removed.setProviderNo("999998");
        removed.setStatus("X");
        ProviderInboxItem active = new ProviderInboxItem();
        active.setProviderNo("999997");
        active.setStatus("N");
        when(providerInboxRoutingDao.getProvidersWithRoutingForDocument(LabResultData.DOCUMENT, 42))
                .thenReturn(List.of(removed, active));

        DocumentMetadataService.ProviderUnlinkResult result = service.removeProviderLink(loggedInInfo, 42, "999998");

        assertThat(transactions.commits).isOne();
        assertThat(result.documentId()).isEqualTo(42);
        assertThat(result.linkedProviders()).singleElement()
                .satisfies(item -> assertThat(item.getProviderNo()).isEqualTo("999997"));
    }

    private static CtlDocument patientLink(int patientId) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", patientId, 42));
        link.setStatus("A");
        return link;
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
