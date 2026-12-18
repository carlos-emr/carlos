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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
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
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link StoredDocumentPageMutation2Action}, covering split,
 * rotate90, rotate180, removeFirstPage, triple authorization, optimistic revision guards,
 * cache invalidation ordering, rollback restoration, and uncertain-commit recovery records.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("StoredDocumentPageMutation2Action unit tests")
class StoredDocumentPageMutationUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path documentDir;

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private CtlDocumentDao ctlDocumentDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private ProgramManager2 programManager2;
    private TestSyncTransactionManager transactionManager;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    private String originalDocDir;
    private String originalAllowUpdate;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        providerLabRoutingDao = mock(ProviderLabRoutingDao.class);
        programManager2 = mock(ProgramManager2.class);
        transactionManager = new TestSyncTransactionManager();

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DocumentDao.class, documentDao);
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        registerMock(ProviderInboxRoutingDao.class, providerInboxRoutingDao);
        registerMock(ProviderLabRoutingDao.class, providerLabRoutingDao);
        registerMock(ProgramManager2.class, programManager2);

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        ProgramProvider providerProgram = new ProgramProvider();
        providerProgram.setProgramId(10016L);
        when(programManager2.getProgramDomain(loggedInInfo, "999998")).thenReturn(List.of(providerProgram));

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(anyInt(), eq("demographic"))).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(anyInt())).thenReturn(List.of());
        when(patientLabRoutingDao.findByLabNoAndLabType(anyInt(), eq("DOC"))).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(anyInt())).thenReturn(List.of());

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        CarlosProperties props = CarlosProperties.getInstance();
        originalDocDir = props.getProperty("DOCUMENT_DIR");
        originalAllowUpdate = props.getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        props.setProperty("DOCUMENT_DIR", documentDir.toString());
        props.setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        CarlosProperties props = CarlosProperties.getInstance();
        restoreProp(props, "DOCUMENT_DIR", originalDocDir);
        restoreProp(props, "ALLOW_UPDATE_DOCUMENT_CONTENT", originalAllowUpdate);
    }

    private StoredDocumentPageMutation2Action newAction() {
        return new StoredDocumentPageMutation2Action(
                securityInfoManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                queueDocumentLinkDao,
                providerInboxRoutingDao,
                providerLabRoutingDao,
                transactionManager);
    }

    private Path createSamplePdf(String fileName, int... pageRotations) throws IOException {
        Path pdfPath = documentDir.resolve(fileName);
        try (PDDocument doc = new PDDocument()) {
            for (int rot : pageRotations) {
                PDPage page = new PDPage(PDRectangle.LETTER);
                page.setRotation(rot);
                page.setResources(new PDResources());
                doc.addPage(page);
            }
            doc.save(pdfPath.toFile());
        }
        return pdfPath;
    }

    private Document sampleDocument(int docNo, String filename, int pages) {
        Document doc = new Document();
        doc.setDocfilename(filename);
        doc.setDocdesc("Lab Report");
        doc.setDoctype("lab");
        doc.setSource("Clinic");
        doc.setResponsible("999998");
        doc.setStatus('A');
        doc.setNumberofpages(pages);
        doc.setObservationdate(new Date());
        doc.setProgramId(10016);
        doc.setRestrictToProgram(true);
        return doc;
    }

    private static void restoreProp(CarlosProperties props, String key, String value) {
        if (value == null) {
            props.remove(key);
        } else {
            props.setProperty(key, value);
        }
    }

    @Test
    void shouldReturn403_whenAssignedDocumentAndAllowUpdateDisabled() throws Exception {
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        Path pdf = createSamplePdf("assigned.pdf", 0, 0);
        String rev = StoredDocumentRevision.sha256(pdf);
        when(documentDao.find(42)).thenReturn(sampleDocument(42, "assigned.pdf", 2));

        CtlDocument link = new CtlDocument();
        CtlDocumentPK pk = new CtlDocumentPK();
        pk.setModule("demographic");
        pk.setModuleId(501);
        pk.setDocumentNo(42);
        link.setId(pk);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 501)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", "501")).thenReturn(true);

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("accepted").asBoolean()).isFalse();
    }

    @Test
    void shouldReturn404_whenDocumentMissingOrDeleted() throws Exception {
        Path pdf = createSamplePdf("deleted.pdf", 0);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document deleted = sampleDocument(42, "deleted.pdf", 1);
        deleted.setStatus('D');
        when(documentDao.find(42)).thenReturn(deleted);

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(404);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("error").asText()).isEqualTo("Document is no longer available");
    }

    @Test
    void shouldReturn409SourceChanged_whenRevisionMismatchesPreMutation() throws Exception {
        createSamplePdf("changed.pdf", 0, 0);
        Document doc = sampleDocument(42, "changed.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", "0".repeat(64));

        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(409);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("sourceChanged").asBoolean()).isTrue();
        assertThat(body.get("accepted").asBoolean()).isFalse();
    }

    @Test
    void shouldReturn503WithRetryAfter_whenPdfWorkerBusy() throws Exception {
        Path pdf = createSamplePdf("busy.pdf", 0, 0);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "busy.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        try (MockedStatic<BoundedPdfTask> boundedMock = mockStatic(BoundedPdfTask.class)) {
            boundedMock.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any()))
                    .thenThrow(new BoundedPdfTask.BusyException());

            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("1");
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("retryable").asBoolean()).isTrue();
            assertThat(body.get("accepted").asBoolean()).isFalse();
        }
    }

    @Test
    void shouldReturn400_whenRemoveFirstPageOnSinglePagePdf() throws Exception {
        Path pdf = createSamplePdf("onepage.pdf", 0);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "onepage.pdf", 1);
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("method", "removeFirstPage");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("accepted").asBoolean()).isFalse();
    }

    @Test
    void shouldRotate90InvalidateCachesAndUpdatePageCount_whenInPlaceMutationSucceeds() throws Exception {
        Path pdf = createSamplePdf("rot90.pdf", 0, 90);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "rot90.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.findForPageMutation(42)).thenReturn(doc);

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        try (MockedStatic<ManageDocument2Action> cacheMock = mockStatic(ManageDocument2Action.class)) {
            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("success").asBoolean()).isTrue();
            assertThat(body.get("accepted").asBoolean()).isTrue();
            assertThat(body.get("pageCount").asInt()).isEqualTo(2);
            assertThat(body.get("document").asInt()).isEqualTo(42);
            assertThat(body.get("sourceRevision").asText()).isNotEqualTo(rev);

            cacheMock.verify(() -> ManageDocument2Action.deleteCacheVersionChecked(doc, 1));
            cacheMock.verify(() -> ManageDocument2Action.deleteCacheVersionChecked(doc, 2));
            verify(documentDao).updatePageCount(42, 2);
            // Triple authorization: checked pre-lease, under lease, and inside tx
            verify(patientLabRoutingDao, times(3)).findDocByDemographic(42);
            verify(ctlDocumentDao, times(6)).findByDocumentNoAndModule(42, "demographic");

            try (PDDocument updated = Loader.loadPDF(pdf.toFile())) {
                assertThat(updated.getNumberOfPages()).isEqualTo(2);
                assertThat(updated.getPage(0).getRotation()).isEqualTo(90);
                assertThat(updated.getPage(1).getRotation()).isEqualTo(180);
            }
            // Staging directory must have been cleaned before HTTP 200
            try (Stream<Path> entries = Files.list(documentDir)) {
                assertThat(entries.filter(Files::isDirectory)).isEmpty();
            }
        }
    }

    @Test
    void shouldRemoveFirstPageInPlace_whenTwoPagePdfProvided() throws Exception {
        Path pdf = createSamplePdf("two.pdf", 0, 180);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "two.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.findForPageMutation(42)).thenReturn(doc);

        request.setParameter("method", "removeFirstPage");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        try (MockedStatic<ManageDocument2Action> cacheMock = mockStatic(ManageDocument2Action.class)) {
            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("pageCount").asInt()).isEqualTo(1);
            verify(documentDao).updatePageCount(42, 1);

            try (PDDocument updated = Loader.loadPDF(pdf.toFile())) {
                assertThat(updated.getNumberOfPages()).isEqualTo(1);
                assertThat(updated.getPage(0).getRotation()).isEqualTo(180);
            }
        }
    }

    @Test
    void shouldSplitWithVisualRotationDeltasRepeatedPagesAndCopyAllLinks_whenSplitSucceeds() throws Exception {
        Path pdf = createSamplePdf("source.pdf", 90, 0);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "source.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.findForPageMutation(42)).thenReturn(doc);

        ProviderInboxItem inbox1 = new ProviderInboxItem();
        inbox1.setProviderNo("101");
        when(providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", 42)).thenReturn(List.of(inbox1));

        ProviderLabRoutingModel provLab = new ProviderLabRoutingModel();
        provLab.setProviderNo("202");
        when(providerLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(provLab);

        PatientLabRouting plr1 = new PatientLabRouting();
        plr1.setDemographicNo(501);
        PatientLabRouting plrDup = new PatientLabRouting();
        plrDup.setDemographicNo(501);
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of(plr1, plrDup));

        CtlDocument primaryCtl = new CtlDocument();
        CtlDocumentPK primaryPk = new CtlDocumentPK("demographic", 501, 42);
        primaryCtl.setId(primaryPk);
        primaryCtl.setStatus("A");
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(primaryCtl);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(primaryCtl));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 501)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", "501")).thenReturn(true);

        request.setParameter("method", "split");
        request.setParameter("document", "42");
        request.setParameter("queueID", "3");
        request.setParameter("sourceRevision", rev);
        // Page 1 (base 90°) + delta 90° => 180°, repeated Page 1 (base 90°) + delta 270° => 0°
        request.setParameter("page", new String[]{"1,90", "1,270"});

        try (MockedStatic<EDocUtil> edocUtilMock = mockStatic(EDocUtil.class);
             MockedConstruction<ProviderLabRouting> provLabCtor = mockConstruction(ProviderLabRouting.class)) {
            ArgumentCaptor<EDoc> edocCaptor = ArgumentCaptor.forClass(EDoc.class);
            edocUtilMock.when(() -> EDocUtil.addDocumentSQL(edocCaptor.capture())).thenReturn("901");

            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("success").asBoolean()).isTrue();
            assertThat(body.get("accepted").asBoolean()).isTrue();
            assertThat(body.get("newDocNum").asInt()).isEqualTo(901);
            assertThat(body.get("sourceRevision").asText()).isEqualTo(rev);

            EDoc saved = edocCaptor.getValue();
            assertThat(saved.getFileName()).startsWith("split-").endsWith(".pdf");
            assertThat(saved.getProgramId()).isEqualTo(10016);
            assertThat(saved.isRestrictToProgram()).isTrue();
            assertThat(saved.getContentType()).isEqualTo("application/pdf");

            Path splitPdf = documentDir.resolve(saved.getFileName());
            assertThat(splitPdf).exists();
            try (PDDocument splitDoc = Loader.loadPDF(splitPdf.toFile())) {
                assertThat(splitDoc.getNumberOfPages()).isEqualTo(2);
                assertThat(splitDoc.getPage(0).getRotation()).isEqualTo(180);
                assertThat(splitDoc.getPage(1).getRotation()).isEqualTo(0);
            }

            verify(providerInboxRoutingDao).addToProviderInboxStrict("101", 901, "DOC");
            verify(providerInboxRoutingDao).addToProviderInboxStrict("999998", 901, "DOC");
            verify(queueDocumentLinkDao).addActiveQueueDocumentLink(3, 901);
            verify(provLabCtor.constructed().get(0)).routeMagic(901, "202", "DOC");
            verify(patientLabRoutingDao, times(1)).persist(any(PatientLabRouting.class));
            verify(ctlDocumentDao, times(1)).persist(any(CtlDocument.class));
        }
    }

    @Test
    void shouldRestoreOriginalBytesAtomically_whenPreCommitRollbackOccurs() throws Exception {
        Path pdf = createSamplePdf("rollback.pdf", 0, 0);
        byte[] originalBytes = Files.readAllBytes(pdf);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "rollback.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.findForPageMutation(42)).thenReturn(doc);
        doThrow(new IllegalStateException("DB write failed")).when(documentDao).updatePageCount(42, 2);

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        try (MockedStatic<ManageDocument2Action> cacheMock = mockStatic(ManageDocument2Action.class)) {
            newAction().execute();

            assertThat(Files.readAllBytes(pdf)).isEqualTo(originalBytes);
            // Staging directory should be cleaned on confirmed rollback
            try (Stream<Path> entries = Files.list(documentDir)) {
                assertThat(entries.filter(Files::isDirectory)).isEmpty();
            }
        }
    }

    @Test
    void shouldWriteRecoveryTxtAndReturn500AcceptedTrue_whenCommitOutcomeIsUncertain() throws Exception {
        Path pdf = createSamplePdf("uncertain.pdf", 0, 0);
        String rev = StoredDocumentRevision.sha256(pdf);
        Document doc = sampleDocument(42, "uncertain.pdf", 2);
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.findForPageMutation(42)).thenReturn(doc);
        transactionManager.failCommitWithUncertainOutcome = true;

        request.setParameter("method", "rotate180");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", rev);

        try (MockedStatic<ManageDocument2Action> cacheMock = mockStatic(ManageDocument2Action.class)) {
            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(500);
            JsonNode body = JSON.readTree(response.getContentAsString());
            assertThat(body.get("success").asBoolean()).isFalse();
            assertThat(body.get("accepted").asBoolean()).isTrue();
            assertThat(body.get("retryable").asBoolean()).isFalse();
            assertThat(body.get("error").asText()).isEqualTo("Document outcome is unconfirmed; do not submit again");

            List<Path> stagingDirs;
            try (Stream<Path> entries = Files.list(documentDir)) {
                stagingDirs = entries.filter(Files::isDirectory).toList();
            }
            assertThat(stagingDirs).hasSize(1);
            Path recoveryFile = stagingDirs.get(0).resolve("recovery.txt");
            assertThat(recoveryFile).exists();
            assertThat(Files.readString(recoveryFile)).contains("target=uncertain.pdf").contains("replacement=true");
        }
    }

    /**
     * Minimal {@link AbstractPlatformTransactionManager} that triggers real Spring
     * {@code TransactionSynchronization} callbacks for commit, rollback, and uncertain commit paths.
     */
    private static final class TestSyncTransactionManager extends AbstractPlatformTransactionManager {

        private static final long serialVersionUID = 1L;
        boolean failCommitWithUncertainOutcome;

        TestSyncTransactionManager() {
            setTransactionSynchronization(SYNCHRONIZATION_ALWAYS);
        }

        @Override
        protected Object doGetTransaction() throws TransactionException {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) throws TransactionException {
            // No-op in-memory transaction begin
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) throws TransactionException {
            if (failCommitWithUncertainOutcome) {
                throw new TransactionSystemException("Simulated connection drop during commit");
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) throws TransactionException {
            // No-op in-memory transaction rollback
        }
    }
}
