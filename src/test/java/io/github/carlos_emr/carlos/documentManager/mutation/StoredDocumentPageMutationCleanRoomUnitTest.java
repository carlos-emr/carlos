/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.mutation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPageMutationController;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.PageSelection;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentPdfStagingService.StagedPdfResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Clean-room unit tests for stored-document page split, rotation, first-page removal,
 * PDFBox 3.x staging, lock-scoped REQUIRES_NEW/READ_COMMITTED transactional publication,
 * rollback compensation, and uncertain-commit recovery markers.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Batch 6a stored-document page mutation tests")
class StoredDocumentPageMutationCleanRoomUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private CtlDocumentDao ctlDocumentDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private StoredDocumentMutationPersistenceService.ProviderLabRouter providerLabRouter;
    private StoredDocumentPageMutationService.PageCacheInvalidator cacheInvalidator;

    private LoggedInInfo loggedInInfo;
    private String prevDocDir;
    private String prevAllowUpdate;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        providerLabRoutingDao = mock(ProviderLabRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        providerLabRouter = mock(StoredDocumentMutationPersistenceService.ProviderLabRouter.class);
        cacheInvalidator = mock(StoredDocumentPageMutationService.PageCacheInvalidator.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DocumentDao.class, documentDao);
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(ProviderInboxRoutingDao.class, providerInboxRoutingDao);
        registerMock(ProviderLabRoutingDao.class, providerLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("w"), anyString())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(eq(loggedInInfo), anyInt())).thenReturn(true);

        when(ctlDocumentDao.findByDocumentNoAndModule(anyInt(), eq("demographic"))).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(anyInt())).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(anyInt())).thenReturn(List.of());

        prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        prevAllowUpdate = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clear();
        }
        restoreProperty("DOCUMENT_DIR", prevDocDir);
        restoreProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", prevAllowUpdate);
    }

    @Test
    void shouldRejectInvalidAndOverflowPageSelections_whileAcceptingSignedMultiplesOf90() {
        assertThat(StoredDocumentPageMutationController.parsePageSelections(null)).isNull();
        assertThat(StoredDocumentPageMutationController.parsePageSelections(new String[0])).isNull();
        assertThat(StoredDocumentPageMutationController.parsePageSelections(new String[] {"0,90"})).isNull();
        assertThat(StoredDocumentPageMutationController.parsePageSelections(new String[] {"01,90"})).isNull();
        assertThat(StoredDocumentPageMutationController.parsePageSelections(new String[] {"1,45"})).isNull();
        assertThat(StoredDocumentPageMutationController.parsePageSelections(new String[] {"9999999999,90"})).isNull();
        assertThat(StoredDocumentPageMutationController.parsePageSelections(new String[] {"1, 90"})).isNull();

        List<PageSelection> valid = StoredDocumentPageMutationController.parsePageSelections(
                new String[] {"2,-90", "1,0", "2,180"});
        assertThat(valid).containsExactly(
                new PageSelection(2, -90),
                new PageSelection(1, 0),
                new PageSelection(2, 180));
    }

    @Test
    void shouldRejectDuplicateSourceRevisionWith409() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/documentManager/SplitDocument");
        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.addParameter("sourceRevision", "a".repeat(64));
        request.addParameter("sourceRevision", "a".repeat(64));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> ctx = mockStatic(CurrentRequest.class)) {
            ctx.when(CurrentRequest::getRequest).thenReturn(request);
            ctx.when(CurrentRequest::getResponse).thenReturn(response);

            StoredDocumentPageMutationController action = newController(StoredDocumentPageMutationController.class);
            action.execute();

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("sourceChanged").asBoolean()).isTrue();
            assertThat(body.get("accepted").asBoolean()).isFalse();
        }
    }

    @Test
    void shouldRotateOwnerProtectedPdfAndPreserveVisualDeltas_inPrivateStagingDir(@TempDir Path docDir)
            throws Exception {
        Path pdf = createSamplePdf(docDir.resolve("protected.pdf"), new int[] {90, 180}, true);
        StoredDocumentPdfStagingService stagingService = new StoredDocumentPdfStagingService();

        StagedPdfResult splitStage = stagingService.prepare(
                pdf.toFile(),
                docDir.toFile(),
                Operation.SPLIT,
                List.of(new PageSelection(1, 90), new PageSelection(1, -180), new PageSelection(2, 270)));
        try {
            Set<PosixFilePermission> dirPerms = Files.getPosixFilePermissions(splitStage.stagingDir());
            Set<PosixFilePermission> filePerms = Files.getPosixFilePermissions(splitStage.stagedFile());
            assertThat(dirPerms).containsExactlyInAnyOrder(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE);
            assertThat(filePerms).containsExactlyInAnyOrder(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE);
            assertThat(splitStage.resultPageCount()).isEqualTo(3);

            try (PDDocument out = Loader.loadPDF(splitStage.stagedFile().toFile())) {
                assertThat(out.getNumberOfPages()).isEqualTo(3);
                assertThat(out.getPage(0).getRotation()).isEqualTo(180);
                assertThat(out.getPage(1).getRotation()).isEqualTo(270);
                assertThat(out.getPage(2).getRotation()).isEqualTo(90);
            }
        } finally {
            stagingService.deleteStagingChecked(splitStage.stagingDir());
            assertThat(Files.exists(splitStage.stagingDir())).isFalse();
        }
    }

    @Test
    void shouldRefuseAssignedDocumentWith403_whenAllowUpdatePropertyDisabled(@TempDir Path docDir) throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        Path pdf = createSamplePdf(docDir.resolve("assigned.pdf"), new int[] {0, 0}, false);
        String rev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(42, "assigned.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 55, 42));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link));

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.ROTATE_90, 42, rev, "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(403);
        assertThat(result.payload().get("accepted")).isEqualTo(false);
        assertThat(txManager.observedDefinitions).isEmpty();
    }

    @Test
    void shouldCommitRotate90UnderRequiresNewReadCommitted_andInvalidateCacheBeforeDiskWrite(@TempDir Path docDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        Path pdf = createSamplePdf(docDir.resolve("doc42.pdf"), new int[] {0, 90}, false);
        String beforeRev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(42, "doc42.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.findForPageMutation(42)).thenReturn(doc);

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.ROTATE_90, 42, beforeRev, "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.payload().get("success")).isEqualTo(true);
        assertThat(result.payload().get("accepted")).isEqualTo(true);
        assertThat(result.payload().get("pageCount")).isEqualTo(2);
        assertThat(result.payload().get("document")).isEqualTo(42);
        String afterRev = StoredDocumentRevision.sha256(pdf);
        assertThat(result.payload().get("sourceRevision")).isEqualTo(afterRev);
        assertThat(afterRev).isNotEqualTo(beforeRev);

        verify(cacheInvalidator).invalidatePage(doc, 1);
        verify(cacheInvalidator).invalidatePage(doc, 2);
        verify(documentDao).updatePageCount(42, 2);
        verify(documentDao).merge(doc);

        assertThat(txManager.observedDefinitions).hasSize(1);
        assertThat(txManager.observedDefinitions.get(0).getPropagationBehavior())
                .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(txManager.observedDefinitions.get(0).getIsolationLevel())
                .isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);

        try (PDDocument rotated = Loader.loadPDF(pdf.toFile())) {
            assertThat(rotated.getPage(0).getRotation()).isEqualTo(90);
            assertThat(rotated.getPage(1).getRotation()).isEqualTo(180);
        }
        assertThat(countStagingDirs(docDir)).isZero();
    }

    @Test
    void shouldRefuseMutationWithoutTouchingDisk_whenPrePublicationCacheInvalidationFails(@TempDir Path docDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Path pdf = createSamplePdf(docDir.resolve("doc43.pdf"), new int[] {0, 0}, false);
        byte[] originalBytes = Files.readAllBytes(pdf);
        String rev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(43, "doc43.pdf", 2);
        when(documentDao.find(43)).thenReturn(doc);
        doThrow(new IOException("Cache unlink failed")).when(cacheInvalidator).invalidatePage(doc, 1);

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.REMOVE_FIRST_PAGE, 43, rev, "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(422);
        assertThat(result.payload().get("accepted")).isEqualTo(false);
        assertThat(Files.readAllBytes(pdf)).isEqualTo(originalBytes);
        assertThat(txManager.observedDefinitions).isEmpty();
        assertThat(countStagingDirs(docDir)).isZero();
    }

    @Test
    void shouldCompensateInPlaceDiskReplacement_whenPreCommitRollbackOccurs(@TempDir Path docDir) throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Path pdf = createSamplePdf(docDir.resolve("doc44.pdf"), new int[] {0, 0}, false);
        byte[] originalBytes = Files.readAllBytes(pdf);
        String rev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(44, "doc44.pdf", 2);
        when(documentDao.find(44)).thenReturn(doc);
        when(documentDao.findForPageMutation(44)).thenReturn(doc);
        doThrow(new IllegalStateException("DB failure after disk replacement"))
                .when(documentDao).updatePageCount(44, 1);

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.REMOVE_FIRST_PAGE, 44, rev, "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(422);
        assertThat(result.payload().get("accepted")).isEqualTo(false);
        assertThat(Files.readAllBytes(pdf)).isEqualTo(originalBytes);
        assertThat(countStagingDirs(docDir)).isZero();
    }

    @Test
    void shouldReturn500AcceptedTrueAndWriteRecoveryMarker_whenCommitOutcomeUncertain(@TempDir Path docDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Path pdf = createSamplePdf(docDir.resolve("doc45.pdf"), new int[] {0, 0}, false);
        String rev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(45, "doc45.pdf", 2);
        when(documentDao.find(45)).thenReturn(doc);
        when(documentDao.findForPageMutation(45)).thenReturn(doc);

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.UNKNOWN_AFTER_COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.ROTATE_180, 45, rev, "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(500);
        assertThat(result.retryAfterHeader()).isNull();
        assertThat(result.payload().get("success")).isEqualTo(false);
        assertThat(result.payload().get("accepted")).isEqualTo(true);
        assertThat(result.payload().get("retryable")).isEqualTo(false);

        List<Path> stagingDirs = listStagingDirs(docDir);
        assertThat(stagingDirs).hasSize(1);
        Path marker = stagingDirs.get(0).resolve("RECOVERY-REQUIRED.txt");
        assertThat(Files.exists(marker)).isTrue();
        assertThat(Files.readString(marker)).contains("status=UNCERTAIN").contains("documentId=45");
    }

    @Test
    void shouldCommitSplitPreservingOriginalAndCopyingAllRoutesAndLinks(@TempDir Path docDir) throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        Path pdf = createSamplePdf(docDir.resolve("doc46.pdf"), new int[] {0, 90, 0}, false);
        byte[] originalBytes = Files.readAllBytes(pdf);
        String rev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(46, "doc46.pdf", 3);
        doc.setDocdesc("Original Source Description");
        doc.setDoccreator("900001");
        doc.setResponsible("900002");
        doc.setDoctype("consult");
        doc.setSource("fax-line");
        doc.setProgramId(17);
        doc.setRestrictToProgram(true);
        when(documentDao.find(46)).thenReturn(doc);
        when(documentDao.findForPageMutation(46)).thenReturn(doc);

        var programManager2 = mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class);
        var programProvider = new io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider();
        programProvider.setProgramId(17L);
        when(programManager2.getProgramDomain(loggedInInfo, "999998")).thenReturn(List.of(programProvider));
        registerMock(io.github.carlos_emr.carlos.managers.ProgramManager2.class, programManager2);

        CtlDocument primary = new CtlDocument();
        primary.setId(new CtlDocumentPK("demographic", 501, 46));
        primary.setStatus("A");
        when(ctlDocumentDao.getCtrlDocument(46)).thenReturn(primary);
        when(ctlDocumentDao.findByDocumentNoAndModule(46, "demographic")).thenReturn(List.of(primary));

        ProviderInboxItem inboxItem = new ProviderInboxItem();
        inboxItem.setProviderNo("111111");
        when(providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", 46)).thenReturn(List.of(inboxItem));

        ProviderLabRoutingModel labRoute = new ProviderLabRoutingModel();
        labRoute.setProviderNo("222222");
        when(providerLabRoutingDao.findAllLabRoutingByIdandType(46, "DOC")).thenReturn(List.of(labRoute));

        PatientLabRouting p1 = new PatientLabRouting();
        p1.setDemographicNo(501);
        PatientLabRouting p1Dup = new PatientLabRouting();
        p1Dup.setDemographicNo(501);
        when(patientLabRoutingDao.findDocByDemographic(46)).thenReturn(List.of(p1, p1Dup));

        AtomicReference<EDoc> createdDocRef = new AtomicReference<>();
        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, edoc -> {
            createdDocRef.set(edoc);
            return "888";
        });

        DocumentPageMutationResult result = service.execute(new DocumentPageMutationCommand(
                Operation.SPLIT,
                46,
                rev,
                "1",
                List.of(new PageSelection(2, 90), new PageSelection(1, 0)),
                loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.payload().get("newDocNum")).isEqualTo(888);
        assertThat(result.payload().get("sourceRevision")).isEqualTo(rev);
        assertThat(Files.readAllBytes(pdf)).isEqualTo(originalBytes);

        EDoc created = createdDocRef.get();
        assertThat(created).isNotNull();
        assertThat(created.getFileName()).matches("^split-[0-9a-f-]{36}\\.pdf$");
        assertThat(created.getDescription()).isEqualTo(created.getFileName());
        assertThat(created.getDescription()).doesNotContain("Original Source Description");
        assertThat(created.getType()).isEmpty();
        assertThat(created.getSource()).isEmpty();
        assertThat(created.getCreatorId()).isEqualTo("999998");
        assertThat(created.getResponsibleId()).as("the creator of the source document (FR-SPL-6)").isEqualTo("900001");
        assertThat(created.getDocPublic()).isEqualTo("0");
        assertThat(created.getContentType()).isEqualTo("application/pdf");
        assertThat(created.getProgramId()).isEqualTo(17);
        assertThat(created.isRestrictToProgram()).isTrue();
        assertThat(created.getNumberOfPages()).isEqualTo(2);

        Path splitFile = docDir.resolve(created.getFileName());
        assertThat(Files.exists(splitFile)).isTrue();
        try (PDDocument splitPdf = Loader.loadPDF(splitFile.toFile())) {
            assertThat(splitPdf.getNumberOfPages()).isEqualTo(2);
            assertThat(splitPdf.getPage(0).getRotation()).isEqualTo(180);
            assertThat(splitPdf.getPage(1).getRotation()).isEqualTo(0);
        }

        verify(providerInboxRoutingDao).addToProviderInboxStrict("111111", 888, "DOC");
        verify(providerInboxRoutingDao).addToProviderInboxStrict("999998", 888, "DOC");
        verify(queueDocumentLinkDao).addActiveQueueDocumentLink(1, 888);
        verify(providerLabRouter).route(888, "222222", "DOC");
        verify(patientLabRoutingDao, times(1)).persist(any(PatientLabRouting.class));

        ArgumentCaptor<CtlDocument> ctlCaptor = ArgumentCaptor.forClass(CtlDocument.class);
        verify(ctlDocumentDao).merge(ctlCaptor.capture());
        assertThat(ctlCaptor.getValue().getId()).isEqualTo(new CtlDocumentPK("demographic", 501, 888));
        assertThat(ctlCaptor.getValue().getStatus()).isEqualTo("A");
        assertThat(countStagingDirs(docDir)).isZero();
    }

    @Test
    void shouldReturn400_whenRemovingFirstPageFromSinglePageDocument(@TempDir Path docDir) throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Path pdf = createSamplePdf(docDir.resolve("single.pdf"), new int[] {0}, false);
        String rev = StoredDocumentRevision.sha256(pdf);

        Document doc = activeDocument(47, "single.pdf", 1);
        when(documentDao.find(47)).thenReturn(doc);

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.REMOVE_FIRST_PAGE, 47, rev, "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(400);
        assertThat(result.payload().get("accepted")).isEqualTo(false);
        verify(cacheInvalidator, never()).invalidatePage(any(), anyInt());
    }

    @Test
    void shouldReturn404_whenDocumentDeleted(@TempDir Path docDir) {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Document deleted = activeDocument(48, "gone.pdf", 1);
        deleted.setStatus('D');
        when(documentDao.find(48)).thenReturn(deleted);

        RecordingTxManager txManager = new RecordingTxManager(RecordingTxManager.Mode.COMMIT);
        StoredDocumentPageMutationService service = buildService(txManager, d -> "100");
        DocumentPageMutationResult result = service.execute(
                new DocumentPageMutationCommand(Operation.ROTATE_90, 48, "a".repeat(64), "1", List.of(), loggedInInfo));

        assertThat(result.httpStatus()).isEqualTo(404);
        assertThat(result.payload().get("accepted")).isEqualTo(false);
    }

    private StoredDocumentPageMutationService buildService(
            PlatformTransactionManager txManager,
            StoredDocumentMutationPersistenceService.SplitDocumentCreator creator) {
        StoredDocumentPdfStagingService staging = new StoredDocumentPdfStagingService();
        StoredDocumentMutationPersistenceService persistence = new StoredDocumentMutationPersistenceService(
                txManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                providerInboxRoutingDao,
                providerLabRoutingDao,
                queueDocumentLinkDao,
                providerLabRouter,
                creator);
        return new StoredDocumentPageMutationService(
                securityInfoManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                staging,
                persistence,
                cacheInvalidator);
    }

    private Document activeDocument(int id, String filename, int pages) {
        Document doc = new Document();
        doc.setDocumentNo(id);
        doc.setDocfilename(filename);
        doc.setStatus('A');
        doc.setNumberofpages(pages);
        return doc;
    }

    private Path createSamplePdf(Path path, int[] rotations, boolean ownerProtected) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int rot : rotations) {
                PDPage page = new PDPage();
                page.setRotation(rot);
                doc.addPage(page);
            }
            if (ownerProtected) {
                AccessPermission ap = new AccessPermission();
                ap.setCanModify(false);
                StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-secret", "", ap);
                doc.protect(policy);
            }
            doc.save(path.toFile());
        }
        return path;
    }

    private long countStagingDirs(Path docDir) throws IOException {
        return listStagingDirs(docDir).size();
    }

    private List<Path> listStagingDirs(Path docDir) throws IOException {
        try (var stream = Files.list(docDir)) {
            return stream.filter(p -> p.getFileName().toString().startsWith(".carlos-doc-stage-")).toList();
        }
    }

    private void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }

    /**
     * Deterministic TransactionManager activating Spring TransactionSynchronizationManager
     * for commit, rollback, and uncertain post-commit completion scenarios.
     */
    private static final class RecordingTxManager implements PlatformTransactionManager {

        enum Mode {
            COMMIT,
            UNKNOWN_AFTER_COMMIT
        }

        private final Mode mode;
        private final List<TransactionDefinition> observedDefinitions = new ArrayList<>();

        private RecordingTxManager(Mode mode) {
            this.mode = mode;
        }

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            observedDefinitions.add(definition);
            TransactionSynchronizationManager.initSynchronization();
            return new SimpleTransactionStatus(true);
        }

        @Override
        public void commit(TransactionStatus status) {
            List<TransactionSynchronization> syncs = List.copyOf(TransactionSynchronizationManager.getSynchronizations());
            for (TransactionSynchronization sync : syncs) {
                sync.beforeCommit(false);
            }
            int completion = mode == Mode.COMMIT
                    ? TransactionSynchronization.STATUS_COMMITTED
                    : TransactionSynchronization.STATUS_UNKNOWN;
            for (TransactionSynchronization sync : syncs) {
                sync.afterCompletion(completion);
            }
            TransactionSynchronizationManager.clear();
            if (mode == Mode.UNKNOWN_AFTER_COMMIT) {
                throw new RuntimeException("Simulated uncertain commit completion");
            }
        }

        @Override
        public void rollback(TransactionStatus status) {
            List<TransactionSynchronization> syncs = List.copyOf(TransactionSynchronizationManager.getSynchronizations());
            for (TransactionSynchronization sync : syncs) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            TransactionSynchronizationManager.clear();
        }
    }
}
