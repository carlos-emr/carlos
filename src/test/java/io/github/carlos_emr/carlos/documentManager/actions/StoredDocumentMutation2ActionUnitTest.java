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
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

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
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPdfStagingService.InvalidPageMutationException;
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPdfStagingService.MutationKind;
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPdfStagingService.StagedPdf;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.gate.SplitDocumentViewModel;
import io.github.carlos_emr.carlos.mds.gate.ViewSplit2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link StoredDocumentMutation2Action},
 * {@link StoredDocumentPdfStagingService}, {@link StoredDocumentPageSelection},
 * and {@link ViewSplit2Action}'s {@link SplitDocumentViewModel} wiring.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("StoredDocumentMutation2Action unit tests")
class StoredDocumentMutation2ActionUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String VALID_SHA = "a".repeat(64);

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private CtlDocumentDao ctlDocumentDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private PlatformTransactionManager transactionManager;
    private StoredDocumentPdfStagingService stagingService;
    private StoredDocumentMutationPersister persister;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletCtx;
    private LoggedInInfo loggedInInfo;
    private StoredDocumentMutation2Action action;

    @TempDir
    Path docDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        providerLabRoutingDao = mock(ProviderLabRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        transactionManager = mock(PlatformTransactionManager.class);

        stagingService = new StoredDocumentPdfStagingService();
        persister = new StoredDocumentMutationPersister(
                securityInfoManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                providerInboxRoutingDao,
                providerLabRoutingDao,
                queueDocumentLinkDao,
                transactionManager);

        request = new MockHttpServletRequest("POST", "/documentManager/SplitDocument");
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        servletCtx = mockStatic(ServletActionContext.class);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(request);
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null))
                .thenReturn(true);

        action = new StoredDocumentMutation2Action(securityInfoManager, documentDao, stagingService, persister);
    }

    @AfterEach
    void tearDown() {
        servletCtx.close();
    }

    @Test
    void shouldReturn405WithAllowPost_whenMutationRequestedViaGet() throws Exception {
        request.setMethod("GET");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void shouldReturn403Json_whenEdocWritePrivilegeMissing() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null))
                .thenReturn(false);
        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", VALID_SHA);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("accepted").asBoolean()).isFalse();
    }

    @Test
    void shouldReturn409SourceChanged_whenSourceRevisionInvalid() throws Exception {
        request.setParameter("method", "split");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", "not-a-sha");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("sourceChanged").asBoolean()).isTrue();
    }

    @Test
    void shouldParsePageSelections_whenValidTokensProvided() {
        List<StoredDocumentPageSelection> parsed = StoredDocumentPageSelection.parseAll(
                new String[]{"1,-90", "3,270", "2,0"});

        assertThat(parsed).containsExactly(
                new StoredDocumentPageSelection(1, -90),
                new StoredDocumentPageSelection(3, 270),
                new StoredDocumentPageSelection(2, 0));
    }

    @Test
    void shouldRejectMalformedPageSelections_withIllegalArgument() {
        assertThatThrownBy(() -> StoredDocumentPageSelection.parseAll(new String[]{"1,45"}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StoredDocumentPageSelection.parseAll(new String[]{"0,90"}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StoredDocumentPageSelection.parseAll(new String[]{"2"}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StoredDocumentPageSelection.parseAll(new String[]{}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectRemoveFirstPage_whenPdfHasSinglePage() throws Exception {
        Path pdf = createSamplePdf(docDir.resolve("single.pdf"), 1, false);

        assertThatThrownBy(() -> stagingService.prepareStagedMutation(
                pdf.toFile(), docDir.toFile(), MutationKind.REMOVE_FIRST_PAGE, List.of()))
                .isInstanceOf(InvalidPageMutationException.class);
    }

    @Test
    void shouldStageRotate90AndSplit_onOwnerEncryptedPdf() throws Exception {
        Path encrypted = createSamplePdf(docDir.resolve("owner-encrypted.pdf"), 2, true);

        try (StagedPdf rotated = stagingService.prepareStagedMutation(
                encrypted.toFile(), docDir.toFile(), MutationKind.ROTATE_90, List.of())) {
            assertThat(rotated.originalPageCount()).isEqualTo(2);
            assertThat(rotated.resultingPageCount()).isEqualTo(2);
            assertThat(StoredDocumentRevision.valid(rotated.newSha256())).isTrue();
            try (PDDocument loaded = Loader.loadPDF(rotated.outputFile().toFile())) {
                assertThat(loaded.getPage(0).getRotation()).isEqualTo(90);
                assertThat(loaded.getPage(1).getRotation()).isEqualTo(90);
            }
        }

        try (StagedPdf split = stagingService.prepareStagedMutation(
                encrypted.toFile(),
                docDir.toFile(),
                MutationKind.SPLIT,
                List.of(new StoredDocumentPageSelection(2, -90)))) {
            assertThat(split.resultingPageCount()).isEqualTo(1);
            try (PDDocument loaded = Loader.loadPDF(split.outputFile().toFile())) {
                assertThat(loaded.getNumberOfPages()).isEqualTo(1);
                assertThat(loaded.getPage(0).getRotation()).isEqualTo(270);
            }
        }
    }

    @Test
    void shouldReturn403_whenAllowUpdateDocumentContentDisabledForLinkedPatient() throws Exception {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 55, 42));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link));
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());

        request.setParameter("method", "rotate90");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", VALID_SHA);

        String prev = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        try (MockedStatic<IncomingDocumentCapacityResponse> capacity =
                     mockStatic(IncomingDocumentCapacityResponse.class)) {
            capacity.when(() -> IncomingDocumentCapacityResponse.positiveId("42")).thenReturn(true);
            capacity.when(() -> IncomingDocumentCapacityResponse.requireRefileSourceAccess(
                    securityInfoManager, loggedInInfo, 42)).thenAnswer(inv -> null);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
        } finally {
            if (prev == null) {
                CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            } else {
                CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", prev);
            }
        }
    }

    @Test
    void shouldReturn503WithRetryAfter_whenPdfTaskBusy() throws Exception {
        Path pdf = createSamplePdf(docDir.resolve("busy.pdf"), 2, false);
        String sha = StoredDocumentRevision.sha256(pdf);

        Document doc = new Document();
        doc.setDocfilename("busy.pdf");
        doc.setStatus('A');
        when(documentDao.find(42)).thenReturn(doc);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());

        StoredDocumentPdfStagingService busyStaging = mock(StoredDocumentPdfStagingService.class);
        when(busyStaging.prepareStagedMutation(any(), any(), any(), any()))
                .thenThrow(new BoundedPdfTask.BusyException());
        StoredDocumentMutation2Action busyAction =
                new StoredDocumentMutation2Action(securityInfoManager, documentDao, busyStaging, persister);

        request.setParameter("method", "rotate180");
        request.setParameter("document", "42");
        request.setParameter("sourceRevision", sha);

        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<IncomingDocumentCapacityResponse> capacity =
                     mockStatic(IncomingDocumentCapacityResponse.class)) {
            capacity.when(() -> IncomingDocumentCapacityResponse.positiveId("42")).thenReturn(true);
            capacity.when(() -> IncomingDocumentCapacityResponse.requireRefileSourceAccess(
                    securityInfoManager, loggedInInfo, 42)).thenAnswer(inv -> null);

            assertThat(busyAction.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getHeader("Retry-After"))
                    .isEqualTo(Integer.toString(BoundedPdfTask.RETRY_AFTER_SECONDS));
            JsonNode json = MAPPER.readTree(response.getContentAsString());
            assertThat(json.get("retryable").asBoolean()).isTrue();
            assertThat(json.get("accepted").asBoolean()).isFalse();
        } finally {
            if (prevDocDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", prevDocDir);
            }
        }
    }

    @Test
    void shouldPopulateSplitViewModel_whenViewSplitGateSucceeds() throws Exception {
        Path pdf = createSamplePdf(docDir.resolve("viewsplit.pdf"), 3, false);
        String expectedSha = StoredDocumentRevision.sha256(pdf);

        Document doc = new Document();
        doc.setDocfilename("viewsplit.pdf");
        doc.setNumberofpages(3);
        doc.setStatus('A');

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DocumentDao.class, documentDao);
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(documentDao.find(42)).thenReturn(doc);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());

        request.setParameter("document", "42");
        request.setParameter("queueID", "5");
        request.setParameter("demoName", "Test, Patient");

        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ViewSplit2Action viewSplitAction = new ViewSplit2Action();
            assertThat(viewSplitAction.execute()).isEqualTo(ActionSupport.SUCCESS);
            Object attr = request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTR);
            assertThat(attr).isInstanceOf(SplitDocumentViewModel.class);
            SplitDocumentViewModel vm = (SplitDocumentViewModel) attr;
            assertThat(vm.getDocumentId()).isEqualTo("42");
            assertThat(vm.getPageCount()).isEqualTo(3);
            assertThat(vm.getSplitSourceRevision()).isEqualTo(expectedSha);
            assertThat(vm.getQueueID()).isEqualTo("5");
            assertThat(vm.getDemoName()).isEqualTo("Test, Patient");
        } finally {
            if (prevDocDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", prevDocDir);
            }
        }
    }

    private static Path createSamplePdf(Path path, int pages, boolean ownerEncrypted) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                doc.addPage(new PDPage());
            }
            if (ownerEncrypted) {
                AccessPermission perms = new AccessPermission();
                StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-secret", "", perms);
                policy.setEncryptionKeyLength(128);
                doc.protect(policy);
            }
            doc.save(path.toFile());
        }
        return path;
    }
}
