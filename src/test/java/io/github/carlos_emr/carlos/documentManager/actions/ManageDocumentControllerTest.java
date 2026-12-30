/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

@Tag("unit")
@Tag("action")
class ManageDocumentControllerTest extends CarlosUnitTestBase {

    @Mock
    private DocumentDao documentDao;

    @Mock
    private io.github.carlos_emr.carlos.commn.dao.DemographicDao incomingDemographicDao;

    @Mock
    private QueueDao queueDao;

    @Mock
    private CtlDocumentDao ctlDocumentDao;

    @Mock
    private ProviderInboxRoutingDao providerInboxRoutingDao;

    @Mock
    private PatientLabRoutingDao patientLabRoutingDao;

    @Mock
    private ProgramManager2 programManager;

    @Mock
    private ProgramManager legacyProgramManager;

    @Mock
    private CaseManagementNoteLinkDAO caseManagementNoteLinkDao;

    @Mock
    private CaseManagementNoteDAO caseManagementNoteDao;

    @Mock
    private TicklerLinkDao ticklerLinkDao;

    @Mock
    private TicklerManager ticklerManager;

    @Mock
    private ProviderDao providerDao;

    @Mock
    private CtlDocTypeDao ctlDocTypeDao;

    @Mock
    private DemographicManager demographicManager;

    @Mock
    private SecurityInfoManager securityInfoManager;

    private AutoCloseable mocks;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private TestManageDocumentController action;
    private PageMessages messages = PageRequests.messages();
    private String previousIncomingDocumentDir;
    private String previousDocumentDir;
    private final MetadataTransactions metadataTransactions = new MetadataTransactions();

    @TempDir
    private Path tempDir;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        previousIncomingDocumentDir = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        registerMock(DocumentDao.class, documentDao);
        Mockito.lenient().when(documentDao.find(42)).thenReturn(new Document());
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class, incomingDemographicDao);
        registerMock(QueueDao.class, queueDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class,
                Mockito.mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(ProviderInboxRoutingDao.class, providerInboxRoutingDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(ProgramManager2.class, programManager);
        registerMock(ProgramManager.class, legacyProgramManager);
        registerMock(CaseManagementNoteLinkDAO.class, caseManagementNoteLinkDao);
        registerMock(CaseManagementNoteDAO.class, caseManagementNoteDao);
        registerMock(TicklerLinkDao.class, ticklerLinkDao);
        registerMock(TicklerManager.class, ticklerManager);
        registerMock(ProviderDao.class, providerDao);
        registerMock(CtlDocTypeDao.class, ctlDocTypeDao);
        registerMock(DemographicManager.class, demographicManager);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        request = new MockHttpServletRequest();
        response = spy(new MockHttpServletResponse());
        action = new TestManageDocumentController();
    }

    @AfterEach
    void tearDown() throws Exception {
        restoreProperty("INCOMINGDOCUMENT_DIR", previousIncomingDocumentDir);
        restoreProperty("DOCUMENT_DIR", previousDocumentDir);
        if (mocks != null) {
            mocks.close();
        }
    }

    private Document prepareMetadata() {
        authorizeEdocWrite();
        when(incomingDemographicDao.lockForMerge(anyInt())).thenReturn(true);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class);
        request.setMethod("POST"); request.setParameter("documentId", "42"); request.setParameter("demog", "10");
        request.setParameter("documentDescription", "Updated description"); request.setParameter("docType", "Lab");
        request.setParameter("observationDate", "2026-09-28");
        Document document = new Document(42); document.setRestrictToProgram(false); document.setStatus('A');
        when(documentDao.find(42)).thenReturn(document); when(documentDao.findForPageMutation(42)).thenReturn(document);
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(patientLink(10));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10)));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("10"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("20"))).thenReturn(true);
        when(providerInboxRoutingDao.removeLinkFromDocument(eq("DOC"), eq(42), anyString())).thenReturn(true);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, metadataTransactions);
        return document;
    }

    private void metadata(String route) {
        try (MockedStatic<EDocUtil> edoc = mockStatic(EDocUtil.class)) {
            if ("ajax".equals(route)) action.documentUpdateAjax(request, response);
            else if ("legacy".equals(route)) action.documentUpdate(request, response);
            else {request.removeParameter("method"); action.execute(request, response, messages);}
        }
    }

    private void assertNoMetadataWrites() {
        verify(documentDao, Mockito.never()).merge(any(Document.class));
        verify(patientLabRoutingDao, Mockito.never()).persist(any());
        verify(ctlDocumentDao, Mockito.never()).persist(any());
        verify(ctlDocumentDao, Mockito.never()).remove(any(CtlDocumentPK.class));
        verifyNoInteractions(providerInboxRoutingDao);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest @CsvSource({"ajax,GET", "ajax,HEAD", "legacy,GET", "legacy,HEAD", "fallback,GET", "fallback,HEAD"})
    void metadataRequiresPostEvenThroughNoMethodFallback(String route, String verb) {
        prepareMetadata(); request.setMethod(verb); metadata(route);
        assertThat(response.getStatus()).isEqualTo(405); assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertNoMetadataWrites(); verify(documentDao, Mockito.never()).findForPageMutation(anyInt());
    }

    @ParameterizedTest @CsvSource({"ajax,ctl", "legacy,ctl", "ajax,routing", "legacy,routing", "ajax,program", "legacy,program", "ajax,queue", "legacy,queue", "ajax,target", "legacy,target", "ajax,targetPrivilege", "legacy,targetPrivilege"})
    void metadataDeniesEverySourceScopeAndDestinationBeforeAnyWrite(String route, String denial) throws Exception {
        Document document = prepareMetadata();
        switch (denial) {
            case "ctl" -> {
                when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10), patientLink(20)));
                when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(20))).thenReturn(false);
            }
            case "routing" -> {
                var linked = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(); linked.setDemographicNo(20);
                when(patientLabRoutingDao.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of(linked));
                when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(20))).thenReturn(false);
            }
            case "program" -> {document.setRestrictToProgram(true); document.setProgramId(17);}
            case "queue" -> {
                var queues = Mockito.mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
                var link = new io.github.carlos_emr.carlos.commn.model.QueueDocumentLink(); link.setQueueId(7); link.setStatus("A");
                when(queues.getQueueFromDocument(42)).thenReturn(List.of(link));
                registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class, queues);
            }
            case "target" -> {request.setParameter("demog", "20"); when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(20))).thenReturn(false);}
            case "targetPrivilege" -> {request.setParameter("demog", "20"); when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("20"))).thenReturn(false);}
            default -> throw new AssertionError();
        }
        metadata(route); assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("accepted").asBoolean()).isFalse(); assertThat(json.path("document").asInt()).isEqualTo(42);
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void metadataRechecksProgramAfterWaitingForDocumentLock(String route) {
        Document document = prepareMetadata();
        when(documentDao.findForPageMutation(42)).thenAnswer(invocation -> {document.setRestrictToProgram(true); document.setProgramId(99); return document;});
        metadata(route); assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
        assertThat(metadataTransactions.rollbacks).isEqualTo(1);
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void metadataRejectsDuplicateTargetsAndMalformedProviderLists(String route) {
        prepareMetadata(); request.setParameter("demog", new String[]{"10", "20"}); metadata(route);
        assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
        response.reset(); request.setParameter("demog", "10"); request.setParameter("flagproviders", new String[]{"999998", "bad provider"}); metadata(route);
        assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void repeatedMetadataClassificationSaveDoesNotDuplicateDocRouting(String route) throws Exception {
        Document document = prepareMetadata();
        var routes = new java.util.ArrayList<io.github.carlos_emr.carlos.commn.model.PatientLabRouting>();
        when(patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(42, "DOC")).thenReturn(routes);
        Mockito.doAnswer(invocation -> {routes.add(invocation.getArgument(0)); return null;}).when(patientLabRoutingDao).persist(any());
        metadata(route); response.reset(); request.setParameter("docType", "Consult"); metadata(route);
        assertThat(response.getStatus()).isEqualTo(200); assertThat(document.getDoctype()).isEqualTo("Consult");
        assertThat(routes).hasSize(1); assertThat(routes.get(0).getLabType()).isEqualTo("DOC");
        assertThat(routes.get(0).getDemographicNo()).isEqualTo(10);
        verify(patientLabRoutingDao, Mockito.never()).findByLabNoAndLabType(42, "Lab");
        verify(patientLabRoutingDao, Mockito.never()).findByLabNoAndLabType(42, "Consult");
        assertThat(metadataTransactions.commits).isEqualTo(2);
        if ("ajax".equals(route)) {
            var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
            assertThat(data.path("success").asBoolean()).isTrue(); assertThat(data.path("accepted").asBoolean()).isTrue();
            assertThat(data.path("document").asInt()).isEqualTo(42); assertThat(data.path("patientId").asText()).isEqualTo("10");
        }
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void movesOnlyTheSelectedDocumentAndReplaysWithoutDuplicatingItsHistory(String entry) {
        Document document = prepareMetadata();
        var history = createAndRegisterMock(io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory.class);
        action = new TestManageDocumentController();
        var old = patientLink(10);
        var ownership = new java.util.ArrayList<>(List.of(old));
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setLabNo(42); route.setLabType("DOC"); route.setDemographicNo(10);
        var routes = new java.util.ArrayList<>(List.of(route));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenAnswer(call -> List.copyOf(ownership));
        when(ctlDocumentDao.getCtrlDocument(42)).thenAnswer(call -> ownership.getFirst());
        Mockito.doAnswer(call -> { ownership.add(call.getArgument(0)); return null; }).when(ctlDocumentDao).persist(any());
        when(ctlDocumentDao.remove(old.getId())).thenAnswer(call -> ownership.remove(old));
        when(patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(42, "DOC")).thenAnswer(call -> List.copyOf(routes));
        Mockito.doAnswer(call -> { routes.remove(route); return null; }).when(patientLabRoutingDao).remove(route);
        Mockito.doAnswer(call -> { routes.add(call.getArgument(0)); return null; }).when(patientLabRoutingDao).persist(any());

        request.setParameter("demog", "20");
        request.setParameter("filedPatient", "10");
        metadata(entry);
        assertThat(response.getStatus()).isEqualTo(200);
        response.reset();
        metadata(entry);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(20));
        assertThat(routes).singleElement().satisfies(link -> assertThat(link.getDemographicNo()).isEqualTo(20));
        verify(history).record(any(), eq(document), eq(java.util.Set.of(10)), eq(20), eq(true));
        Mockito.verifyNoMoreInteractions(history);
        assertThat(metadataTransactions.commits).isEqualTo(2);
    }

    @ParameterizedTest @CsvSource({"ajax,30", "legacy,30", "ajax,0", "legacy,0"})
    void staleFiledPatientDoesNotMoveTheDocumentAgain(String entry, String originalPatient) {
        prepareMetadata();
        request.setParameter("filedPatient", originalPatient);
        request.setParameter("demog", "20");
        metadata(entry);
        assertThat(response.getStatus()).isEqualTo(409);
        assertNoMetadataWrites();
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void originalUnassignedViewerCanRetryTheSameDestination(String entry) {
        prepareMetadata();
        request.setParameter("filedPatient", "0");
        request.setParameter("demog", "10");
        metadata(entry);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    /** Uploads and received faxes are stored with patient -1; the viewer posts "no patient yet" as 0. */
    @ParameterizedTest @CsvSource({"ajax,-1", "legacy,-1", "ajax,0", "legacy,0"})
    void shouldAssignTheChosenPatient_whenDocumentHasNoPatientYet(String entry, int storedOwner) {
        Document document = prepareMetadata();
        var history = createAndRegisterMock(io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory.class);
        action = new TestManageDocumentController();
        var ownership = storedOwnership(storedOwner);

        request.setParameter("filedPatient", "0");
        request.setParameter("demog", "20");
        metadata(entry);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(20));
        verify(history).record(any(), eq(document), eq(java.util.Set.of()), eq(20), eq(true));
        assertThat(metadataTransactions.commits).isOne();
    }

    @ParameterizedTest @CsvSource({"ajax,-1", "legacy,-1", "ajax,0", "legacy,0"})
    void shouldSaveMetadataOnly_whenNoPatientIsChosenForAnUnassignedDocument(String entry, String chosen) {
        prepareMetadata();
        var ownership = storedOwnership(-1);

        request.setParameter("filedPatient", "0");
        request.setParameter("demog", chosen);
        metadata(entry);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(-1));
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void shouldRefuseTheAssignment_whenAnotherUserAssignedTheDocumentFirst(String entry) {
        prepareMetadata();
        var ownership = storedOwnership(-1);
        // The other user's save commits while this one waits for the document row.
        Document document = documentDao.find(42);
        when(documentDao.findForPageMutation(42)).thenAnswer(call -> {
            ownership.set(0, patientLink(10));
            return document;
        });

        request.setParameter("filedPatient", "0");
        request.setParameter("demog", "20");
        metadata(entry);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(10));
        assertThat(metadataTransactions.rollbacks).isOne();
        assertNoMetadataWrites();
    }

    /** Keeps the document's one patient link in a list that persist and remove really change. */
    private List<CtlDocument> storedOwnership(int owner) {
        var ownership = new java.util.ArrayList<>(List.of(patientLink(owner)));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenAnswer(call -> List.copyOf(ownership));
        when(ctlDocumentDao.getCtrlDocument(42)).thenAnswer(call -> ownership.getFirst());
        Mockito.doAnswer(call -> { ownership.add(call.getArgument(0)); return null; }).when(ctlDocumentDao).persist(any());
        when(ctlDocumentDao.remove(any(CtlDocumentPK.class))).thenAnswer(call ->
                ownership.removeIf(link -> link.getId().equals(call.getArgument(0))));
        return ownership;
    }

    @ParameterizedTest @CsvSource({"ajax,missing", "legacy,missing", "ajax,merged", "legacy,merged"})
    void unavailableDestinationPreservesTheFormerChartRoutingAndHistory(String entry, String reason) {
        Document document = prepareMetadata();
        document.setDocdesc("Original description");
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(10);
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of(route));
        var history = createAndRegisterMock(io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory.class);
        action = new TestManageDocumentController();
        if ("missing".equals(reason)) {
            when(incomingDemographicDao.lockForMerge(20)).thenReturn(false);
        } else {
            var retired = new io.github.carlos_emr.carlos.commn.model.DemographicMerged();
            when(SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class)
                    .findCurrentByDemographicNo(20)).thenReturn(List.of(retired));
        }
        request.setParameter("filedPatient", "10");
        request.setParameter("demog", "20");
        metadata(entry);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(document.getDocdesc()).isEqualTo("Original description");
        assertThat(route.getDemographicNo()).isEqualTo(10);
        assertThat(metadataTransactions.rollbacks).isOne();
        assertNoMetadataWrites();
        verify(patientLabRoutingDao, Mockito.never()).remove(any());
        verifyNoInteractions(history);
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void chartHistoryFailureRollsBackTheDocumentMove(String entry) throws Exception {
        Document document = prepareMetadata();
        var history = createAndRegisterMock(io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory.class);
        action = new TestManageDocumentController();
        when(ctlDocumentDao.remove(any(CtlDocumentPK.class))).thenReturn(true);
        doThrow(new IllegalStateException("failed note")).when(history).record(any(), eq(document),
                eq(java.util.Set.of(10)), eq(20), eq(true));
        request.setParameter("demog", "20");
        metadata(entry);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(metadataTransactions.rollbacks).isEqualTo(1);
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString())
                .path("accepted").booleanValue()).isFalse();
    }

    @ParameterizedTest @CsvSource({"ajax,0", "legacy,0", "ajax,-1", "legacy,-1", "ajax,provider", "legacy,provider"})
    void metadataOnlyUnfiledAndProviderCasesNeverCreateOrRewritePatientLinks(String route, String target) {
        prepareMetadata();
        if ("provider".equals(target)) {
            CtlDocument link = new CtlDocument(); link.setId(new CtlDocumentPK("provider", 999998, 42));
            when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(link); request.setParameter("demog", "999998");
        } else request.setParameter("demog", target);
        metadata(route); assertThat(response.getStatus()).isEqualTo(200);
        verify(patientLabRoutingDao, Mockito.never()).persist(any()); verify(ctlDocumentDao, Mockito.never()).persist(any());
        verify(ctlDocumentDao, Mockito.never()).remove(any(CtlDocumentPK.class));
    }

    @ParameterizedTest @ValueSource(strings = {"ajax", "legacy"})
    void routingFailureRollsBackAndUnknownCommitNeverClaimsUnaccepted(String route) throws Exception {
        prepareMetadata(); request.setParameter("flagproviders", "999998");
        doThrow(new IllegalStateException("routing failed")).when(providerInboxRoutingDao).addToProviderInboxStrict("999998", 42, "DOC");
        metadata(route); assertThat(response.getStatus()).isEqualTo(500); assertThat(metadataTransactions.rollbacks).isEqualTo(1);
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        assertThat(mapper.readTree(response.getContentAsString()).path("accepted").asBoolean()).isFalse();
        response.reset(); request.removeParameter("flagproviders"); metadataTransactions.failCommit = true;
        metadata(route); assertThat(response.getStatus()).isEqualTo(500);
        assertThat(mapper.readTree(response.getContentAsString()).path("accepted").asBoolean()).isTrue();
    }

    /**
     * document.docdesc is a utf8mb4 VARCHAR(255): the packaged database cut a longer description
     * typed in the document viewer or inbox to 255 characters without a word. The save is refused
     * before the transaction, routing or audit row. "😀" is one character, two Java chars.
     */
    @ParameterizedTest
    @CsvSource({"ajax,d", "legacy,d", "fallback,d", "ajax,😀", "legacy,😀"})
    void shouldRefuseTheWholeMetadataSave_whenTheDescriptionIsOneCharacterLongerThanTheColumn(String route, String character)
            throws Exception {
        prepareMetadata();
        request.setParameter("documentDescription", character.repeat(Document.DESCRIPTION_MAX_LENGTH + 1));
        request.setParameter("flagproviders", "999998");

        metadata(route);

        assertThat(response.getStatus()).isEqualTo(400);
        assertNoMetadataWrites();
        verify(documentDao, Mockito.never()).findForPageMutation(anyInt());
        assertThat(metadataTransactions.commits + metadataTransactions.rollbacks).isZero();
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("success").asBoolean(true)).isFalse();
        assertThat(json.path("accepted").asBoolean(true)).isFalse();
        assertThat(json.path("descriptionTooLong").asBoolean()).isTrue();
        assertThat(json.path("document").asInt()).isEqualTo(42);
        assertThat(json.path("error").asText()).isEqualTo(java.util.ResourceBundle
                .getBundle("oscarResources", request.getLocale()).getString("dms.error.descriptionTooLong"));
    }

    @ParameterizedTest
    @CsvSource({"ajax,d", "legacy,d", "ajax,😀", "legacy,😀"})
    void shouldStoreTheWholeTrimmedDescription_whenItFillsTheColumnExactly(String route, String character) {
        Document document = prepareMetadata();
        String description = character.repeat(Document.DESCRIPTION_MAX_LENGTH);
        // The surrounding blanks are not stored, as every other description writer (EDoc) trims.
        request.setParameter("documentDescription", "  " + description + " ");

        metadata(route);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getDocdesc()).isEqualTo(description);
        assertThat(metadataTransactions.commits).isEqualTo(1);
    }

    /**
     * The viewer's date box is free text. The save is refused before the transaction, so a day that
     * does not exist is never stored as a day of the next month, and a date nobody can read is never
     * answered as saved.
     */
    @ParameterizedTest
    @CsvSource({"ajax,2026-02-30", "legacy,2026-02-30", "fallback,2026-02-30", "ajax,2026-06-31", "ajax,2025/02/29",
            "ajax,2026-13-45", "ajax,02-15-2026", "ajax,26-2-1", "ajax,Jan 5 2026", "ajax,''", "legacy,'  '", "ajax,"})
    void shouldRefuseTheWholeMetadataSave_whenTheObservationDateIsNotARealDay(String route, String typed) throws Exception {
        Document document = prepareMetadata();
        var stored = java.sql.Date.valueOf("2026-01-09");
        document.setObservationdate(stored);
        if (typed == null) request.removeParameter("observationDate");
        else request.setParameter("observationDate", typed);
        request.setParameter("flagproviders", "999998");

        metadata(route);

        assertThat(response.getStatus()).isEqualTo(400);
        assertNoMetadataWrites();
        verify(documentDao, Mockito.never()).findForPageMutation(anyInt());
        assertThat(metadataTransactions.commits + metadataTransactions.rollbacks).isZero();
        assertThat(document.getObservationdate()).isEqualTo(stored);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("success").asBoolean(true)).isFalse();
        assertThat(json.path("accepted").asBoolean(true)).isFalse();
        assertThat(json.path("observationDateInvalid").asBoolean()).isTrue();
        assertThat(json.path("document").asInt()).isEqualTo(42);
        assertThat(json.path("error").asText()).isEqualTo(java.util.ResourceBundle
                .getBundle("oscarResources", request.getLocale()).getString("dms.error.observationDateInvalid"));
    }

    @ParameterizedTest
    @CsvSource({"ajax,2026-02-03", "ajax,2026/02/03", "legacy,2026/02/03", "ajax,2026/2/3", "ajax,' 2026-2-3 '"})
    void shouldStoreTheTypedObservationDate_withDashesOrSlashes(String route, String typed) {
        Document document = prepareMetadata();
        request.setParameter("observationDate", typed);

        metadata(route);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getObservationdate()).hasSameTimeAs(java.sql.Date.valueOf("2026-02-03"));
        assertThat(metadataTransactions.commits).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"ajax,''", "ajax,'  '", "ajax,", "legacy,''"})
    void shouldKeepTheStoredType_whenNoTypeIsPosted(String route, String posted) {
        Document document = prepareMetadata();
        document.setDoctype("Received Fax");
        if (posted == null) request.removeParameter("docType");
        else request.setParameter("docType", posted);

        metadata(route);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getDoctype()).isEqualTo("Received Fax");
        assertThat(document.getDocdesc()).isEqualTo("Updated description");
        assertThat(metadataTransactions.commits).isEqualTo(1);
    }

    @Test
    void shouldSaveMetadata_whenTheOptionalDescriptionIsOmitted() {
        Document document = prepareMetadata();
        request.removeParameter("documentDescription");

        metadata("ajax");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getDocdesc()).isNull();
        assertThat(metadataTransactions.commits).isEqualTo(1);
    }

    @ParameterizedTest @ValueSource(strings = {"GET", "HEAD"})
    void providerUnlinkRequiresPost(String verb) {
        prepareMetadata(); request.setMethod(verb); action.removeLinkFromDocument(request, response);
        assertThat(response.getStatus()).isEqualTo(405); assertNoMetadataWrites();
    }

    @Test void providerUnlinkChecksTypeAndActualSourceBeforeRemovingAnything() throws Exception {
        Document document = prepareMetadata(); request.setParameter("docId", "42"); request.setParameter("providerNo", "999998");
        request.setParameter("docType", "HL7"); action.removeLinkFromDocument(request, response);
        assertThat(response.getStatus()).isEqualTo(403); verifyNoInteractions(providerInboxRoutingDao);
        response.reset(); request.setParameter("docType", "DOC"); document.setRestrictToProgram(true); document.setProgramId(99);
        action.removeLinkFromDocument(request, response); assertThat(response.getStatus()).isEqualTo(403); verifyNoInteractions(providerInboxRoutingDao);
        response.reset(); document.setRestrictToProgram(false); action.removeLinkFromDocument(request, response);
        assertThat(response.getStatus()).isEqualTo(200); verify(providerInboxRoutingDao).removeLinkFromDocument("DOC", 42, "999998");
        var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(data.path("success").asBoolean()).isTrue(); assertThat(data.path("document").asInt()).isEqualTo(42);
        assertThat(data.path("linkedProviders").isArray()).isTrue();
    }

    @Test void providerUnlinkFailureCannotClaimSuccess() throws Exception {
        prepareMetadata(); request.setParameter("docId", "42"); request.setParameter("providerNo", "999998"); request.setParameter("docType", "DOC");
        when(providerInboxRoutingDao.removeLinkFromDocument("DOC", 42, "999998")).thenReturn(false);
        action.removeLinkFromDocument(request, response);
        assertThat(response.getStatus()).isEqualTo(500); assertThat(metadataTransactions.rollbacks).isEqualTo(1);
        var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(data.path("success").asBoolean()).isFalse(); assertThat(data.path("accepted").asBoolean()).isFalse();
    }

    @Test void providerUnlinkResponseExcludesRetainedAuditRows() throws Exception {
        prepareMetadata(); request.setParameter("docId", "42"); request.setParameter("providerNo", "999998"); request.setParameter("docType", "DOC");
        var removed = new io.github.carlos_emr.carlos.commn.model.ProviderInboxItem();
        removed.setProviderNo("999998"); removed.setStatus("X");
        var remaining = new io.github.carlos_emr.carlos.commn.model.ProviderInboxItem();
        remaining.setProviderNo("999997"); remaining.setStatus("N");
        when(providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", 42)).thenReturn(List.of(removed, remaining));
        action.removeLinkFromDocument(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(data.path("linkedProviders")).hasSize(1);
        assertThat(data.path("linkedProviders").get(0).path("providerNo").asText()).isEqualTo("999997");
        assertThat(removed.getStatus()).isEqualTo("X");
    }

    private static final class MetadataTransactions extends org.springframework.transaction.support.AbstractPlatformTransactionManager {
        int commits, rollbacks; boolean failCommit;
        @Override protected Object doGetTransaction() {return new Object();}
        @Override protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {
            // Only commit and rollback are observed by this in-memory transaction fixture.
        }
        @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
            if (failCommit) throw new org.springframework.transaction.TransactionSystemException("Unconfirmed commit"); commits++;
        }
        @Override protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) {rollbacks++;}
    }

    @Test
    void shouldReturnNoneAndSendError_whenDirectResponseHandlerFailsBeforeCommit() throws Exception {
        request.setParameter("method", "viewDocumentInfo");
        doThrow(new IllegalStateException("writer failed")).when(response).getWriter();

        String result = action.execute(request, response, messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }

    @Test
    void shouldReturnNone_whenDirectResponseHandlerFailsAfterCommit() {
        request.setParameter("method", "viewDocumentInfo");
        CommittedFailingResponse committedResponse = new CommittedFailingResponse();
        action = new TestManageDocumentController();

        String result = action.execute(request, committedResponse, messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldReturnNoneAndSendForbidden_whenDirectResponseHandlerDeniesAuthorization() {
        request.setParameter("method", "display");

        String result = action.execute(request, response, messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(messages.errors()).isEmpty();
    }


    @Test
    void shouldReturnNoneAndSendForbidden_whenNonDirectHandlerDeniesAuthorization() {
        request.setParameter("method", "refileDocumentAjax");

        String result = action.execute(request, response, messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldSendServerErrorAndKeepAjaxFailed_whenRefileCopyFails() throws Exception {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        Document document = new Document();
        document.setDocfilename("stored.pdf");
        when(documentDao.find(42)).thenReturn(document);
        when(queueDao.find(7)).thenReturn(new Queue());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.refileDocument("42", "7"))
                    .thenThrow(new IOException("destination exists"));

            String result = action.execute(request, response, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            edocUtil.verify(() -> EDocUtil.refileDocument("42", "7"));
        }
    }

    @Test
    void shouldDenyRefileDestinationBeforeReadingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "2");
        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            edocUtil.verifyNoInteractions();
        }
        verifyNoInteractions(documentDao, ctlDocumentDao, queueDao);
    }

    @Test
    void shouldDenyRefileSourcePatientBeforeReadingDocumentBytes() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "1");
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(100)));
        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            edocUtil.verifyNoInteractions();
        }
        verifyNoInteractions(documentDao, queueDao);
    }

    @Test
    void shouldRejectInvalidIdentifiers_whenRefilingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "../other");

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            String result = action.execute(request, response, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            edocUtil.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPostMethod_whenRefilingDocument(String method) {
        authorizeEdocWrite();
        request.setMethod(method);
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            String result = action.execute(request, response, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectMissingQueue_whenRefilingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        Document document = new Document();
        document.setDocfilename("stored.pdf");
        when(documentDao.find(42)).thenReturn(document);
        when(queueDao.find(7)).thenReturn(null);

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            String result = action.execute(request, response, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should still end the request when the missing-queue 404 cannot be sent")
    void shouldEndRequest_whenMissingQueueResponseCannotBeSent() throws Exception {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        Document document = new Document();
        document.setDocfilename("stored.pdf");
        when(documentDao.find(42)).thenReturn(document);
        when(queueDao.find(7)).thenReturn(null);
        doThrow(new IOException("client went away")).when(response).sendError(anyInt(), anyString());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);

            verify(response).sendError(HttpServletResponse.SC_NOT_FOUND, "document or queue not found");
            edocUtil.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @CsvSource({"GET, 42, 7, 405", "POST, 0, 7, 400", "POST, 42, x, 400"})
    @DisplayName("should end a refused refile even when the refusal cannot be sent")
    void shouldEndRequest_whenRefileRefusalCannotBeSent(String method, String documentId, String queueId, int status)
            throws Exception {
        authorizeEdocWrite();
        request.setMethod(method);
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", documentId);
        request.setParameter("queueId", queueId);
        doThrow(new IOException("client went away")).when(response).sendError(anyInt(), anyString());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);

            verify(response).sendError(eq(status), anyString());
            verifyNoInteractions(documentDao, queueDao);
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectDocumentWithoutStoredFile_whenRefilingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("method", "refileDocumentAjax");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        when(documentDao.find(42)).thenReturn(new Document());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            String result = action.execute(request, response, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    void shouldReturnNoneAndSendForbidden_whenShowPageDeniesAuthorization() {
        request.setParameter("method", "showPage");
        request.setParameter("page", "1");

        String result = action.execute(request, response, messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(messages.errors()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "showPage", "view", "viewDocPage", "display", "viewDocumentInfo",
            "viewDocumentDescription", "viewAnnotationAcknowledgementTickler" })
    void shouldDenyEveryDocumentReadBeforeMetadata_whenLinkedPatientIsRestricted(String method) throws Exception {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("method", method);
        request.setParameter("page", "1");
        request.setParameter("doc_no", "42");
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(patientLink(10)));

        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            Mockito.verifyNoInteractions(documentDao);
            metadata.verifyNoInteractions();
            paths.verifyNoInteractions();
            verify(ctlDocumentDao, Mockito.never()).getCtrlDocument(anyInt());
            verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(10));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "showPage", "view", "viewDocPage", "display", "viewDocumentInfo",
            "viewDocumentDescription", "viewAnnotationAcknowledgementTickler" })
    void shouldDenyEveryDirectRead_whenOnlyDocRoutingLinksAnInaccessiblePatient(String method) throws Exception {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(20); route.setLabType("DOC");
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of(route));
        request.setParameter("method", method); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
        request.setParameter("demoNo", "10"); // A caller's different patient cannot authorize this routing.
        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsByteArray()).isEmpty();
            metadata.verifyNoInteractions(); paths.verifyNoInteractions(); logActionMock.verifyNoInteractions();
            verify(documentDao, Mockito.never()).getDocument(anyString());
            verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(20));
        }
    }

    @Test
    void allowedCtlPatientCannotOverrideADifferentDeniedDocRoutingPatient() {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10)));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(20); route.setLabType("DOC");
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of(route));
        request.setParameter("method", "showPage"); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
        action.execute(request, response, messages);
        assertThat(response.getStatus()).isEqualTo(403);
        verify(documentDao, Mockito.never()).getDocument(anyString());
        verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(20));
    }

    @Test
    void routedChartAccessWithoutPatientEdocReadCannotExposeCachedBytes() {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(20))).thenReturn(true);
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(20); route.setLabType("DOC");
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of(route));
        request.setParameter("method", "showPage"); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
        action.execute(request, response, messages);
        assertThat(response.getStatus()).isEqualTo(403);
        verify(securityInfoManager).hasPrivilege(any(), eq("_edoc"), eq("r"), eq("20"));
        verify(documentDao, Mockito.never()).getDocument(anyString());
    }

    @Test
    void directImageCannotBypassTheViewersPersistedNamedQueueGate() {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        var queues = Mockito.mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class, queues);
        var queue = new io.github.carlos_emr.carlos.commn.model.QueueDocumentLink(); queue.setQueueId(17); queue.setStatus("A");
        when(queues.getQueueFromDocument(42)).thenReturn(List.of(queue));
        request.setParameter("method", "showPage"); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
        request.setParameter("queueId", "1");
        action.execute(request, response, messages);
        assertThat(response.getStatus()).isEqualTo(403);
        verify(documentDao, Mockito.never()).getDocument(anyString());
    }

    @Test
    void authorizedDocRoutingServesCacheButAnIndependentSessionCannotReuseIt() throws Exception {
        byte[] cached = new byte[] {3, 7, 11};
        Files.write(tempDir.resolve("fixture.pdf_1.png"), cached);
        Document document = new Document(); document.setDocfilename("fixture.pdf");
        when(documentDao.getDocument("42")).thenReturn(document);
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(20); route.setLabType("DOC");
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of(route));
        authorizeEdocWrite();
        LoggedInInfo allowed = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(allowed, "_edoc", "r", "20")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(allowed, 20)).thenReturn(true);
        request.setParameter("method", "showPage"); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            action.execute(request, response, messages);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEqualTo(cached);
            request = new MockHttpServletRequest(); response = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
            request.setParameter("method", "showPage"); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
            action = new TestManageDocumentController();
            messages = PageRequests.messages(); action.execute(request, response, messages);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            verify(documentDao, Mockito.times(1)).getDocument("42");
        }
    }

    @Test
    void shouldCheckEveryPatientLink_whenOneLinkedPatientIsAllowedAndAnotherIsRestricted() {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(patientLink(10), patientLink(20)));
        request.setParameter("method", "showPage");
        request.setParameter("page", "1");
        request.setParameter("doc_no", "42");
        request.setParameter("demoNo", "10");

        assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        Mockito.verifyNoInteractions(documentDao);
        verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(20));
    }

    @ParameterizedTest
    @ValueSource(strings = { "showPage", "view", "viewDocPage", "display", "viewDocumentInfo",
            "viewDocumentDescription", "viewAnnotationAcknowledgementTickler" })
    void shouldDenyEveryDocumentReadBeforeCacheOrMetadata_whenPersistedProgramIsRestricted(String method) throws Exception {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10)));
        Document restricted = new Document(); restricted.setRestrictToProgram(true); restricted.setProgramId(17);
        when(documentDao.find(42)).thenReturn(restricted);
        request.setParameter("method", method); request.setParameter("page", "1"); request.setParameter("doc_no", "42");
        request.setParameter("programId", "18");
        try (MockedStatic<EDocUtil> metadata = mockStatic(EDocUtil.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsByteArray()).isEmpty();
            metadata.verifyNoInteractions(); paths.verifyNoInteractions();
            verify(documentDao, Mockito.never()).getDocument(anyString());
        }
    }

    @Test
    void shouldRejectSecondSessionBeforeSharedCacheLookup_whenFirstSessionMayReadPatient() throws Exception {
        byte[] cached = new byte[] { 1, 2, 3, 4 };
        Files.write(tempDir.resolve("fixture.pdf_1.png"), cached);
        Document document = new Document();
        document.setDocfilename("fixture.pdf");
        when(documentDao.getDocument("42")).thenReturn(document);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(patientLink(10)));
        authorizeEdocWrite();
        LoggedInInfo first = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(first, "_edoc", "r", "10")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(first, 10)).thenReturn(true);
        request.setParameter("method", "showPage");
        request.setParameter("page", "1");
        request.setParameter("doc_no", "42");
        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEqualTo(cached);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");

            request = new MockHttpServletRequest();
            response = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
            request.setParameter("method", "showPage");
            request.setParameter("page", "1");
            request.setParameter("doc_no", "42");
            action = new TestManageDocumentController();
            messages = PageRequests.messages();
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsByteArray()).isEmpty();
            verify(documentDao, Mockito.times(1)).getDocument("42");
        }
    }

    @Test
    void shouldKeepProviderAndUnfiledDocumentsReadable_whenNoPositivePatientLinksExist() throws Exception {
        Files.write(tempDir.resolve("fixture.pdf_1.png"), new byte[] { 9 });
        Document document = new Document();
        document.setDocfilename("fixture.pdf");
        when(documentDao.getDocument("42")).thenReturn(document);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(patientLink(0), patientLink(-1)));
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("method", "showPage");
        request.setParameter("page", "1");
        request.setParameter("doc_no", "42");
        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            action.execute(request, response, messages);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).containsExactly((byte) 9);
            verify(securityInfoManager, Mockito.never()).isAllowedAccessToPatientRecord(any(), anyInt());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "showPage", "viewDocPage" })
    void shouldReturnRetryableBusyStatus_whenUncachedImageCannotAcquireGlobalWorker(String method) throws Exception {
        Document document = new Document();
        document.setDocfilename("fixture.pdf");
        document.setContenttype("application/pdf");
        when(documentDao.getDocument("42")).thenReturn(document);
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("method", method);
        request.setParameter("page", "1");
        request.setParameter("doc_no", "42");
        try (MockedStatic<PathValidationUtils> paths = cachePaths();
             MockedStatic<BoundedPdfTask> workers = mockStatic(BoundedPdfTask.class)) {
            workers.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any()))
                    .thenThrow(new BoundedPdfTask.BusyException());
            action.execute(request, response, messages);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("1");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "showPage", "view", "viewDocPage", "display" })
    void shouldReturnNotFoundWithoutInspectingFiles_whenRequestedDocumentWasDeleted(String method) throws Exception {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("10"))).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(patientLink(10)));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        request.setParameter("method", method);
        request.setParameter("page", "1");
        request.setParameter("doc_no", "42");

        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            verify(documentDao).getDocument("42");
            verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(10));
            paths.verifyNoInteractions();
        }
    }

    /** A stored PDF of patient 10 the signed-in provider may read, served by {@code method=display}. */
    private void prepareDisplayOfPatientDocument() throws Exception {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("10"))).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10)));
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(patientLink(10));
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        Document stored = new Document(42);
        stored.setDocfilename("stored.pdf");
        stored.setContenttype("application/pdf");
        stored.setDocdesc("FAKE-DESCRIPTION consult letter");
        when(documentDao.getDocument("42")).thenReturn(stored);
        Files.write(tempDir.resolve("stored.pdf"), "%PDF-1.4 synthetic".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        request.setParameter("method", "display");
        request.setParameter("doc_no", "42");
    }

    @Test
    void shouldRefuseTheChartDownload_whenTheStoredPdfIsMissing() throws Exception {
        prepareDisplayOfPatientDocument();
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
        Files.delete(tempDir.resolve("stored.pdf"));

        assertThatThrownBy(() -> action.display(request, response)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Local document file is missing");
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldServeTheStoredPdf_whenTheDocumentIsAnImportedEconsult() throws Exception {
        prepareDisplayOfPatientDocument();
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
        var econsult = new io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult();
        econsult.setContents(new byte[] {1});
        Document imported = new io.github.carlos_emr.carlos.webserv.rest.conversion.OtnEconsultConverter()
                .getAsDomainObject(null, econsult);
        assertThat(imported.getDocxml()).isNotBlank();
        documentDao.getDocument("42").setDocxml(imported.getDocxml());

        action.display(request, response);

        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsString()).isEqualTo("%PDF-1.4 synthetic");
        assertThat(response.getHeader("Content-Disposition")).startsWith("inline");
    }

    @Test
    void shouldShowTheStoredHtml_whenItOnlyBeginsLikeAnImportedEconsult() throws Exception {
        prepareDisplayOfPatientDocument();
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
        documentDao.getDocument("42").setDocxml("<otn-import sha256=\"" + "0".repeat(64) + "\"/><p>FAKE note</p>");

        action.display(request, response);

        assertThat(response.getContentType()).startsWith("text/html");
        assertThat(response.getContentAsString()).contains("FAKE note");
    }

    @Test
    void shouldWriteOneReadRowNamingThePatient_whenADocumentIsDisplayed() throws Exception {
        prepareDisplayOfPatientDocument();

        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            paths.when(() -> PathValidationUtils.validateExistingPath(any(File.class), any(File.class)))
                    .thenReturn(tempDir.resolve("stored.pdf").toFile());
            action.execute(request, response, messages);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).startsWith("%PDF".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        // One view is one audit event, under the one content spelling ("document") that the inbox's
        // "has this provider read it" lookup uses, filed under the patient the document belongs to.
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42",
                request.getRemoteAddr(), "10"));
        logActionMock.verifyNoMoreInteractions();
    }

    /** The split page and the multi-page viewer write no row of their own: only these images record who looked. */
    @ParameterizedTest
    @ValueSource(strings = {"showPage", "view", "viewDocPage"})
    void shouldWriteOneReadRowNamingThePatient_whenAPageImageIsServed(String method) throws Exception {
        prepareDisplayOfPatientDocument();
        Files.write(tempDir.resolve("stored.pdf_1.png"), new byte[] {9});
        request.setParameter("method", method);
        request.setParameter("page", "1");
        request.setParameter("curPage", "1");

        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            action.execute(request, response, messages);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).containsExactly((byte) 9);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42",
                request.getRemoteAddr(), "10"));
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"showPage", "viewDocPage"})
    void shouldWriteOneReadRowWithoutAPatient_whenThePageImageBelongsToAProviderDocument(String method) throws Exception {
        prepareDisplayOfPatientDocument();
        CtlDocument providerLink = new CtlDocument();
        providerLink.setId(new CtlDocumentPK("provider", 999998, 42));
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(providerLink);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        Files.write(tempDir.resolve("stored.pdf_1.png"), new byte[] {9});
        request.setParameter("method", method);
        request.setParameter("page", "1");
        request.setParameter("curPage", "1");

        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            action.execute(request, response, messages);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42",
                request.getRemoteAddr()));
        logActionMock.verifyNoMoreInteractions();
    }

    /** A scan that is not a PDF is handed to {@code display()}, which writes the row. */
    @Test
    void shouldWriteOneReadRowNamingThePatient_whenThePageOfAnImageDocumentIsServed() throws Exception {
        prepareDisplayOfPatientDocument();
        Document picture = documentDao.getDocument("42");
        picture.setDocfilename("stored.png");
        picture.setContenttype("image/png");
        Files.write(tempDir.resolve("stored.png"), new byte[] {9});
        request.setParameter("method", "viewDocPage");
        request.setParameter("curPage", "1");

        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            paths.when(() -> PathValidationUtils.validateExistingPath(any(File.class), any(File.class)))
                    .thenReturn(tempDir.resolve("stored.png").toFile());
            action.execute(request, response, messages);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).containsExactly((byte) 9);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42",
                request.getRemoteAddr(), "10"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldWriteOneReadRowNamingThePatient_whenTheRequestAlsoNamesAPatient() throws Exception {
        prepareDisplayOfPatientDocument();
        // The inbox viewer adds demoNo to the URL; the row is still the one keyed by the stored link.
        request.setParameter("demoNo", "10");

        try (MockedStatic<PathValidationUtils> paths = cachePaths()) {
            paths.when(() -> PathValidationUtils.validateExistingPath(any(File.class), any(File.class)))
                    .thenReturn(tempDir.resolve("stored.pdf").toFile());
            action.execute(request, response, messages);
        }

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42",
                request.getRemoteAddr(), "10"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldStreamIncomingRasterFromConfiguredRoot_withoutDependingOnFiledDocumentDirectory() throws Exception {
        Path incoming = Files.createDirectory(tempDir.resolve("incoming"));
        Path queue = Files.createDirectories(incoming.resolve("1/Fax"));
        byte[] bytes = new byte[] { 7, 8, 9 };
        Files.write(queue.resolve("scan.png"), bytes);
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incoming.toString());
        authorizeIncomingPreview("scan.png");

        action.execute(request, response, messages);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("image/png");
        assertThat(response.getContentAsByteArray()).isEqualTo(bytes);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void shouldReadOnlyIncomingCacheFiles_whenRendererReturnsAPath(boolean insideIncomingRoot) throws Exception {
        Path incoming = Files.createDirectory(tempDir.resolve("incoming"));
        Path cache = Files.createDirectories(incoming.resolve("1/Fax_cache"));
        Path supplied = insideIncomingRoot ? cache.resolve("scan_1.png") : tempDir.resolve("other-patient.png");
        byte[] bytes = new byte[] { 4, 5, 6 };
        Files.write(supplied, bytes);
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incoming.toString());
        authorizeIncomingPreview("scan.pdf");
        TestManageDocumentController preview = spy(action);
        Mockito.doReturn(supplied.toFile()).when(preview).createIncomingCacheVersion("1", "Fax", "scan.pdf", 1);

        preview.execute(request, response, PageRequests.messages());

        assertThat(response.getStatus()).isEqualTo(insideIncomingRoot ? 200 : 500);
        assertThat(response.getContentAsByteArray()).isEqualTo(insideIncomingRoot ? bytes : new byte[0]);
    }

    @Test
    void shouldRejectIncomingSymlinkOutsideConfiguredRoot_beforeReturningPatientBytes() throws Exception {
        Path incoming = Files.createDirectory(tempDir.resolve("incoming"));
        Path queue = Files.createDirectories(incoming.resolve("1/Fax"));
        Path outside = tempDir.resolve("other-patient.png");
        Files.write(outside, new byte[] { 1, 2, 3 });
        Files.createSymbolicLink(queue.resolve("scan.png"), outside);
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incoming.toString());
        authorizeIncomingPreview("scan.png");

        action.execute(request, response, messages);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({ "viewIncomingDocPageAsPdf,GET", "viewIncomingDocPageAsImage,GET",
            "viewIncomingDocPageAsPdf,POST", "viewIncomingDocPageAsImage,POST",
            "viewIncomingDocPageAsPdf,get", "viewIncomingDocPageAsImage,GeT" })
    void shouldWaitOnlyForUnacceptedIncomingGet_whenParserCapacityIsFull(String method, String httpMethod) throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        authorizeIncomingPreview("scan.pdf");
        request.setParameter("method", method);
        request.setMethod(httpMethod);
        try (MockedStatic<BoundedPdfTask> workers = mockStatic(BoundedPdfTask.class)) {
            workers.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any()))
                    .thenThrow(new BoundedPdfTask.BusyException());
            action.execute(request, response, messages);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("1");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            if ("GET".equals(httpMethod)) {
                assertThat(response.getContentAsString()).contains("incomingDocumentCapacityWait", "incomingDocumentCapacityWait.js");
            } else {
                assertThat(response.getContentAsString()).doesNotContain("<script", "incomingDocumentCapacityWait");
            }
        }
    }

    @Test
    void shouldEncodeIncomingCapacityScriptAttribute_whenContextContainsMarkup() throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        authorizeIncomingPreview("scan.pdf");
        request.setMethod("GET");
        request.setParameter("method", "viewIncomingDocPageAsPdf");
        request.setContextPath("/carlos\"><script>alert(1)</script><img onerror=\"alert(2)");
        try (MockedStatic<BoundedPdfTask> workers = mockStatic(BoundedPdfTask.class)) {
            workers.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any()))
                    .thenThrow(new BoundedPdfTask.BusyException());
            action.execute(request, response, messages);
            assertThat(response.getStatus()).isEqualTo(503);
            org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(response.getContentAsString());
            assertThat(html.select("script")).hasSize(1);
            assertThat(html.selectFirst("script").attr("src"))
                    .isEqualTo(request.getContextPath() + "/js/incomingDocumentCapacityWait.js");
            assertThat(html.selectFirst("script").data()).isEmpty();
            assertThat(html.select("img, [onerror]")).isEmpty();
        }
    }

    /**
     * Issue #3057 (#2656): the document-description fragment the Document Browser and Browse Notes
     * load into the page prints every stored metadata value HTML-encoded, and a value that is not
     * there as nothing, never as the word {@code null}. The action already did this when the issue
     * was closed; this pins it. The annotation, tickler and acknowledgement fragments it also prints
     * are built, and tested, in {@code EDocUtil} ({@code EDocUtilDocumentInfoHtmlUnitTest},
     * {@code EDocUtilTicklerHtmlUnitTest}).
     */
    @ParameterizedTest
    @ValueSource(strings = { "viewDocumentDescription", "viewDocumentInfo" })
    void shouldHtmlEncodeStoredMetadata_whenRenderingDocumentDescription(String method) throws Exception {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("method", method);
        request.setParameter("doc_no", "42");
        String markup = "<i data-xp=\"1\">q</i> \"dq\" 'sq' &amp; </script>";
        EDoc doc = new EDoc();
        doc.setDescription("description " + markup);
        doc.setType("type " + markup);
        doc.setDocClass("class " + markup);
        doc.setDocSubClass("subclass " + markup);
        doc.setSource("source " + markup);
        doc.setCreatorId("999998");
        // Responsible and reviewer stay unset: their names resolve to null.

        try (MockedStatic<EDocUtil> edoc = mockStatic(EDocUtil.class)) {
            edoc.when(() -> EDocUtil.getDoc("42")).thenReturn(doc);
            edoc.when(() -> EDocUtil.getProviderName("999998")).thenReturn("creator " + markup);
            edoc.when(() -> EDocUtil.getHtmlAnnotation("42")).thenReturn("");
            edoc.when(() -> EDocUtil.getHtmlTicklers(any(), eq("42"))).thenReturn("");
            edoc.when(() -> EDocUtil.getHtmlAcknowledgement(any(), eq("42"))).thenReturn(null);

            assertThat(action.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(response.getContentAsString());
        assertThat(html.select("i, [data-xp], script")).isEmpty();
        String text = html.body().text();
        for (String field : List.of("description", "type", "class", "subclass", "source", "creator")) {
            assertThat(text).contains(field + " <i data-xp=\"1\">q</i> \"dq\" 'sq' &amp; </script>");
        }
        assertThat(text).doesNotContainIgnoringCase("null");
    }

    @ParameterizedTest
    @ValueSource(strings = { "viewIncomingDocPageAsPdf", "viewIncomingDocPageAsImage" })
    void shouldReturnNotFound_whenIncomingPdfHasAlreadyBeenFiled(String method) throws Exception {
        Path incoming = Files.createDirectories(tempDir.resolve("incoming"));
        Files.createDirectories(incoming.resolve("1/Fax"));
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incoming.toString());
        authorizeIncomingPreview("FAKE-filed.pdf");
        request.setMethod("GET");
        request.setParameter("method", method);

        action.execute(request, response, messages);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("Retry-After")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "viewIncomingDocPageAsPdf", "viewIncomingDocPageAsImage" })
    void shouldReportCorruptIncomingPdfAsFailureWithoutCapacityRetry(String method) throws Exception {
        Path file = createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        Files.writeString(file, "not a PDF");
        authorizeIncomingPreview("scan.pdf");
        request.setMethod("GET");
        request.setParameter("method", method);
        action.execute(request, response, messages);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader("Retry-After")).isNull();
        assertThat(response.getContentAsString()).doesNotContain("incomingDocumentCapacityWait");
    }

    @Test
    void shouldExtractRequestedIncomingPdfPage_beforeWritingServletResponse() throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        authorizeIncomingPreview("scan.pdf");
        request.setParameter("method", "viewIncomingDocPageAsPdf");
        request.setParameter("curPage", "2");
        action.execute(request, response, messages);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        try (org.apache.pdfbox.pdmodel.PDDocument extracted = org.apache.pdfbox.Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(extracted.getNumberOfPages()).isEqualTo(1);
            assertThat(extracted.getPage(0).getMediaBox().getWidth()).isEqualTo(240f);
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(extracted)).contains("Second page");
        }
    }

    @Test
    void shouldResetBinaryChannelBeforeErrorHtml_whenIncomingPdfStreamingFailsBeforeCommit() throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        authorizeIncomingPreview("scan.pdf");
        request.setParameter("method", "viewIncomingDocPageAsPdf");
        response = new FailingBinaryResponse();
        action = new TestManageDocumentController();

        action.execute(request, response, messages);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getContentAsString()).isNotEmpty().doesNotContain("%PDF-");
    }

    @Test
    void shouldNeverWriteLatePdfBytes_whenExtractionFinishesAfterCallerTimeout() throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        authorizeIncomingPreview("scan.pdf");
        request.setParameter("method", "viewIncomingDocPageAsPdf");
        java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Callable<?>> delayed = new java.util.concurrent.atomic.AtomicReference<>();
        try (MockedStatic<BoundedPdfTask> workers = mockStatic(BoundedPdfTask.class)) {
            workers.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any())).thenAnswer(invocation -> {
                delayed.set(invocation.getArgument(2));
                throw new IOException("simulated execution timeout");
            });
            action.execute(request, response, messages);
        }
        assertThat(response.getStatus()).isEqualTo(500);
        byte[] failure = response.getContentAsByteArray();
        assertThat(delayed.get()).isNotNull();
        assertThatThrownBy(() -> delayed.get().call()).isInstanceOf(IOException.class);
        assertThat(response.getContentAsByteArray()).isEqualTo(failure);
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
    }

    @ParameterizedTest
    @CsvSource({ "14400,14400", "36000000,0.001" })
    void shouldRejectOversizedIncomingRasterBeforeAllocatingPixels(float width, float height) throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(width, height));
        authorizeIncomingPreview("scan.pdf");
        action.execute(request, response, messages);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(Files.exists(tempDir.resolve("incoming/1/Fax_cache/scan_1.png"))).isFalse();
    }

    @ParameterizedTest
    @CsvSource({ "612,792,96,true", "612,792,192,true", "14400,14400,96,false",
            "36000000,0.001,96,false", "0.001,36000000,96,false", "0,792,96,false",
            "NaN,792,96,false", "Infinity,792,96,false", "612,792,0,false", "0.001,0.001,96,true" })
    void shouldBoundActualRasterAllocation_whenPageDimensionsAreExtreme(float width, float height, int dpi, boolean allowed) {
        org.apache.pdfbox.pdmodel.common.PDRectangle box = Mockito.mock(org.apache.pdfbox.pdmodel.common.PDRectangle.class);
        when(box.getWidth()).thenReturn(width);
        when(box.getHeight()).thenReturn(height);
        assertThat(ManageDocumentController.isRenderWithinPixelLimit(box, dpi)).isEqualTo(allowed);
    }

    @Test
    void shouldDiscardLateExtraction_whenTimedOutCallerAlreadyClosedItsResult() throws Exception {
        ManageDocumentController.IncomingPdfPage result = new ManageDocumentController.IncomingPdfPage();
        result.close();
        Path late = Files.writeString(tempDir.resolve("late.pdf"), "completed after timeout");
        assertThatThrownBy(() -> result.publish(late)).isInstanceOf(IOException.class);
        assertThat(Files.exists(late)).isFalse();
        assertThat(result.path()).isNull();
        result.close();
    }

    @Test
    void shouldDeleteCompletedExtraction_whenResponseStreamingFinishes() throws Exception {
        Path completed = Files.writeString(tempDir.resolve("completed.pdf"), "completed");
        try (ManageDocumentController.IncomingPdfPage result = new ManageDocumentController.IncomingPdfPage()) {
            result.publish(completed);
            assertThat(result.path()).isEqualTo(completed);
            assertThat(Files.exists(completed)).isTrue();
        }
        assertThat(Files.exists(completed)).isFalse();
    }

    @Test
    @Tag("integration")
    void shouldPublishOnlyCompleteIncomingImages_whenConcurrentUsersRenderSamePage() throws Exception {
        createIncomingPdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(120, 160));
        File cache = action.createIncomingCacheVersion("1", "Fax", "scan.pdf", 1);
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(3);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.List<java.util.concurrent.Future<?>> tasks = new java.util.ArrayList<>();
            for (int i = 0; i < 2; i++) {
                tasks.add(executor.submit(() -> {
                    start.await();
                    for (int j = 0; j < 8; j++) action.createIncomingCacheVersion("1", "Fax", "scan.pdf", 1);
                    return null;
                }));
            }
            tasks.add(executor.submit(() -> {
                start.await();
                for (int i = 0; i < 80; i++) {
                    java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(cache);
                    assertThat(image).as("the shared cache must never expose a partial PNG").isNotNull();
                    assertThat(image.getWidth()).isEqualTo(160);
                    image.flush();
                }
                return null;
            }));
            start.countDown();
            for (java.util.concurrent.Future<?> task : tasks) task.get(30, java.util.concurrent.TimeUnit.SECONDS);
            try (Stream<Path> files = Files.list(cache.toPath().getParent())) {
                assertThat(files.map(path -> path.getFileName().toString()).toList()).containsExactly("scan_1.png");
            }
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        }
    }

    private Path createIncomingPdf(org.apache.pdfbox.pdmodel.common.PDRectangle firstSize) throws Exception {
        Path incoming = Files.createDirectories(tempDir.resolve("incoming"));
        Path directory = Files.createDirectories(incoming.resolve("1/Fax"));
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incoming.toString());
        Path file = directory.resolve("scan.pdf");
        try (org.apache.pdfbox.pdmodel.PDDocument pdf = new org.apache.pdfbox.pdmodel.PDDocument()) {
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage(firstSize));
            org.apache.pdfbox.pdmodel.PDPage second = new org.apache.pdfbox.pdmodel.PDPage(
                    new org.apache.pdfbox.pdmodel.common.PDRectangle(240, 320));
            pdf.addPage(second);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream content = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, second)) {
                content.beginText();
                content.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                        org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(20, 200);
                content.showText("Second page");
                content.endText();
            }
            // Exercise resources inherited from the page tree in the extraction path.
            pdf.getPages().getCOSObject().setItem(org.apache.pdfbox.cos.COSName.RESOURCES, second.getResources());
            second.getCOSObject().removeItem(org.apache.pdfbox.cos.COSName.RESOURCES);
            pdf.save(file.toFile());
        }
        return file;
    }

    @ParameterizedTest
    @ValueSource(strings = {"viewIncomingDocPageAsPdf", "viewIncomingDocPageAsImage", "displayIncomingDocs"})
    void shouldDenyNamedIncomingQueueBeforeAnyFileOrCacheAccess(String method) throws Exception {
        authorizeIncomingPreview("private.pdf");
        request.setParameter("method", method);
        request.setParameter("queueId", "2");
        try (MockedStatic<io.github.carlos_emr.carlos.documentManager.IncomingDocUtil> incoming = Mockito.mockStatic(io.github.carlos_emr.carlos.documentManager.IncomingDocUtil.class)) {
            assertThat(action.execute(request, response, messages)).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsByteArray()).isEmpty();
            incoming.verifyNoInteractions();
        }
        verify(securityInfoManager).hasPrivilege(any(), eq("_queue.2"), eq("r"), isNull());
        verifyNoInteractions(documentDao);
    }

    private void authorizeIncomingPreview(String filename) {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("method", "viewIncomingDocPageAsImage");
        request.setParameter("queueId", "1");
        request.setParameter("pdfDir", "Fax");
        request.setParameter("pdfName", filename);
        request.setParameter("curPage", "1");
    }

    private CtlDocument patientLink(int patient) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", patient, 42));
        return link;
    }

    @Test
    @DisplayName("should render an existing page and return no image for a missing or out-of-range page without caching it")
    void shouldReturnNoImage_whenThePageIsMissingOrOutsideTheDocument() throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument pdf = new org.apache.pdfbox.pdmodel.PDDocument()) {
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200)));
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200)));
            pdf.save(tempDir.resolve("two-pages.pdf").toFile());
        }
        Document document = new Document();
        document.setDocfilename("two-pages.pdf");
        // Only the unconfigured directories are supplied; every path check below is the real validator.
        // A static mock is thread-local, so the bounded render task runs on this thread.
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, Mockito.CALLS_REAL_METHODS);
             MockedStatic<io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask> bounded =
                     mockStatic(io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask.class)) {
            bounded.when(() -> io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask.runWithin(
                    anyInt(), anyString(), any(java.util.concurrent.Callable.class)))
                    .thenAnswer(invocation -> ((java.util.concurrent.Callable<?>) invocation.getArgument(2)).call());
            paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(nullable(String.class), eq("DOCUMENT_DIR")))
                    .thenReturn(tempDir.toFile());
            paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(nullable(String.class), eq("DOCUMENT_CACHE_DIR")))
                    .thenReturn(tempDir.toFile());

            byte[] rendered = action.createCacheVersion2(document, 2);
            assertThat(rendered).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
            assertThat(tempDir.resolve("two-pages.pdf_2.png")).hasBinaryContent(rendered);

            assertThat(action.createCacheVersion2(document, 3)).isEmpty();
            assertThat(action.createCacheVersion2(document, 0)).isEmpty();
            assertThat(action.createCacheVersion2(document, null)).isEmpty();
        }
        assertThat(tempDir.resolve("two-pages.pdf_3.png")).doesNotExist();
        assertThat(tempDir.resolve("two-pages.pdf_0.png")).doesNotExist();
        assertThat(tempDir.resolve("two-pages.pdf_null.png")).doesNotExist();
    }

    private MockedStatic<PathValidationUtils> cachePaths() {
        MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class);
        // This unit fixture has no startup properties; the action may already have
        // captured a null static DOCUMENT_DIR. Resolve that test-only configuration
        // to the isolated directory without weakening the production validator.
        paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(nullable(String.class), eq("DOCUMENT_DIR")))
                .thenReturn(tempDir.toFile());
        paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(anyString(), eq("DOCUMENT_CACHE_DIR")))
                .thenReturn(tempDir.toFile());
        paths.when(() -> PathValidationUtils.validateUserFilePath(anyString(), any(File.class)))
                .thenReturn(tempDir.toFile());
        paths.when(() -> PathValidationUtils.validateGeneratedFileName(anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        paths.when(() -> PathValidationUtils.validateGeneratedChildPath(anyString(), any(File.class)))
                .thenAnswer(invocation -> tempDir.resolve((String) invocation.getArgument(0)).toFile());
        return paths;
    }

    @Test
    void shouldSanitizeFilename_whenBuildingContentDispositionHeader() {
        String sanitized = io.github.carlos_emr.carlos.utility.ContentDispositionHeader
                .sanitizeFilename("chart\r\nContent-Length: 0.pdf", "document");
        assertThat(sanitized).isEqualTo("chartContent-Length: 0.pdf");

        String injected = io.github.carlos_emr.carlos.utility.ContentDispositionHeader
                .sanitizeFilename("scan\"; filename*=UTF-8''evil\\path/name.pdf", "document");
        assertThat(injected).doesNotContain("\"").doesNotContain(";").doesNotContain("\\").doesNotContain("/");

        String unicode = io.github.carlos_emr.carlos.utility.ContentDispositionHeader
                .sanitizeFilename("Fax (A+B) R\u00e9sum\u00e9.pdf", "document");
        assertThat(unicode).isEqualTo("Fax (A+B) R\u00e9sum\u00e9.pdf");
    }

    @Test
    void shouldEmitSafeInlineContentDisposition_whenDisplayingIncomingPdfWithHostileFilename() throws Exception {
        String hostileName = "scan\"; evil=1.pdf";
        authorizeIncomingPreview(hostileName);
        Path incomingRoot = tempDir.resolve("incoming-display");
        Path pdfFolder = Files.createDirectories(incomingRoot.resolve("1").resolve("Fax"));
        Files.write(pdfFolder.resolve(hostileName), "%PDF-1.4\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incomingRoot.toString());
        try (MockedStatic<io.github.carlos_emr.carlos.documentManager.IncomingDocUtil> incomingUtil =
                     Mockito.mockStatic(io.github.carlos_emr.carlos.documentManager.IncomingDocUtil.class)) {
            incomingUtil.when(() -> io.github.carlos_emr.carlos.documentManager.IncomingDocUtil
                    .getIncomingDocumentFilePathName("1", "Fax", hostileName))
                    .thenReturn(pdfFolder.resolve(hostileName).toString());

            action.displayIncomingDocs(request, response);
        }

        String header = response.getHeader("Content-Disposition");
        assertThat(header).isNotNull().startsWith("inline; filename=");
        org.springframework.http.ContentDisposition parsed = org.springframework.http.ContentDisposition.parse(header);
        assertThat(parsed.getType()).isEqualTo("inline");
        assertThat(parsed.getFilename()).doesNotContain("\"").doesNotContain(";");
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsString()).isEqualTo("%PDF-1.4\n");
    }

    @Test
    void shouldPropagateFailure_whenProviderRoutingDenied() throws Exception {
        doThrow(new SecurityException("missing _edoc")).when(providerInboxRoutingDao)
                .addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
        Method route = ManageDocumentController.class.getDeclaredMethod(
                "routeDocumentToProviders", String[].class, String.class);
        route.setAccessible(true);

        assertThatThrownBy(() -> route.invoke(action, new String[] { "999998" }, "42"))
                .isInstanceOf(java.lang.reflect.InvocationTargetException.class)
                .hasCauseInstanceOf(SecurityException.class);

        verify(providerInboxRoutingDao).addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
    }

    @Test
    void shouldPreserveTheUnicodeNameOfAnIncomingPdfThroughChartDownload() throws Exception {
        String filename = "紹介状.pdf";
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, filename, "original-content");
        setupSuccessfulAddIncomingRequest(filename);
        request.removeParameter("documentDescription");
        var filedDocument = org.mockito.ArgumentCaptor.forClass(EDoc.class);
        try (MockedStatic<EDocUtil> edocs = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocs.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("nextIncomingDoc");
            edocs.verify(() -> EDocUtil.addDocumentSQL(filedDocument.capture()));
        }
        // Stored under a unique name that still carries the display name for the chart download.
        assertThat(filedDocument.getValue().getFileName()).matches("\\d{17}~" + java.util.regex.Pattern.quote(filename));

        var document = new Document();
        document.setDocfilename(filedDocument.getValue().getFileName());
        document.setContenttype("application/pdf");
        when(documentDao.getDocument("42")).thenReturn(document);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(100)));
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("100"))).thenReturn(true);
        request = new MockHttpServletRequest("GET", "/documentManager/ManageDocument");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.setParameter("doc_no", "42");
        response = new MockHttpServletResponse();

        new TestManageDocumentController().display(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Content-Disposition")).contains("filename*=UTF-8''%E7%B4%B9%E4%BB%8B%E7%8A%B6.pdf");
        assertThat(response.getContentAsString()).isEqualTo("original-content");
    }

    @Test
    @DisplayName("Moves the exact incoming source file when the queue filename has safe special characters")
    void shouldMoveIncomingDocumentUsingExactSourceFilename_whenFilenameContainsQueueSafeSpecialCharacters() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        String sourceName = "Fax (A+B) R\u00e9sum\u00e9.pdf";
        Path sourceFile = createIncomingSource(incomingDir, sourceName, "original-content");
        Path sanitizedSibling = createIncomingSource(incomingDir, "FaxABRsum.pdf", "wrong-content");
        setupSuccessfulAddIncomingRequest(sourceName);

        String result = runAddIncomingDocumentWithEdocMock();

        assertThat(result).isEqualTo("nextIncomingDoc");
        assertThat(sourceFile).doesNotExist();
        assertThat(sanitizedSibling).exists();
        List<Path> storedFiles = listStoredDocuments();
        assertThat(storedFiles).hasSize(1);
        assertThat(Files.readString(storedFiles.get(0))).isEqualTo("original-content");
    }

    @Test
    void shouldFileACommonIncomingName_whenTheLegacyCollisionRangeIsAlreadyOccupied() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path documents = tempDir.resolve("documents");
        // The previous display-name storage gave every scan.pdf the same 1,000 names.
        Files.writeString(documents.resolve("scan.pdf"), "earlier filing");
        for (int counter = 1; counter < 1000; counter++) {
            Files.writeString(documents.resolve("scan_" + counter + ".pdf"), "earlier filing");
        }
        Path sourceFile = createIncomingSource(incomingDir, "scan.pdf", "new-content");
        setupSuccessfulAddIncomingRequest("scan.pdf");
        var filed = org.mockito.ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> edocs = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocs.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("nextIncomingDoc");
            edocs.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
        }

        String stored = filed.getValue().getFileName();
        assertThat(stored).matches("\\d{17}~scan\\.pdf");
        assertThat(sourceFile).doesNotExist();
        assertThat(Files.readString(documents.resolve(stored))).isEqualTo("new-content");
        assertThat(Files.readString(documents.resolve("scan.pdf"))).isEqualTo("earlier filing");
        assertThat(io.github.carlos_emr.carlos.documentManager.IncomingDocumentStorageName.displayName(stored))
                .isEqualTo("scan.pdf");
    }

    @Test
    void shouldGiveRepeatedFilingsOfOneNameDistinctStoredNames_whenFiledInSequence() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        var storedNames = new java.util.LinkedHashSet<String>();
        for (int filing = 0; filing < 3; filing++) {
            createIncomingSource(incomingDir, "scan.pdf", "content-" + filing);
            setupSuccessfulAddIncomingRequest("scan.pdf");
            var filed = org.mockito.ArgumentCaptor.forClass(EDoc.class);
            try (MockedStatic<EDocUtil> edocs = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
                // The shared CtlDocumentDao stub links document 42; each filing is a separate request.
                edocs.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
                assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("nextIncomingDoc");
                edocs.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            }
            storedNames.add(filed.getValue().getFileName());
        }
        assertThat(storedNames).hasSize(3);
        assertThat(listStoredDocuments()).hasSize(3);
    }

    /**
     * Filing an incoming document stored the typed description cut to document.docdesc (255
     * characters) without a word. The filing is refused before the queued file is read, moved or
     * filed, through the filing contract the Incoming Docs page shows ("😀": one character).
     */
    @ParameterizedTest
    @ValueSource(strings = {"d", "😀"})
    void shouldRefuseIncomingFilingBeforeMovingAnything_whenTheDescriptionIsOneCharacterTooLong(String character) throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "long.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("long.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        request.setParameter("documentDescription", character.repeat(Document.DESCRIPTION_MAX_LENGTH + 1));
        request.setParameter("flagproviders", "999998");

        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo(PageSupport.NONE);
            edocUtil.verify(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class)), Mockito.never());
        }

        assertThat(response.getStatus()).isEqualTo(422);
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.path("success").asBoolean(true)).isFalse();
        assertThat(payload.path("accepted").asBoolean(true)).isFalse();
        assertThat(payload.path("retryable").asBoolean(true)).isFalse();
        assertThat(payload.path("descriptionTooLong").asBoolean()).isTrue();
        assertThat(payload.path("error").asText()).isEqualTo(java.util.ResourceBundle
                .getBundle("oscarResources", request.getLocale()).getString("dms.error.descriptionTooLong"));
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
        assertThat(action.pageCountRequests).isZero();
        verifyNoInteractions(providerInboxRoutingDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldNameThePatientInTheAuditRow_whenAnIncomingDocumentIsFiled() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, "scan.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("scan.pdf");

        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("nextIncomingDoc");
        }

        String provider = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
        logActionMock.verify(() -> LogAction.addLog(provider, LogConst.ADD, LogConst.CON_DOCUMENT, "42",
                request.getRemoteAddr(), "100"));
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Normal", "Fast"})
    void shouldLeaveTheSourceQueued_whenTheSelectedTypeHasBeenRetired(String mode) throws Exception {
        Path source = createIncomingSource(configureIncomingDocumentDirectories(), "scan.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("scan.pdf");
        request.setParameter("entryMode", mode);
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");

        request.setParameter("docType", "Retired");
        assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(422);
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.path("documentTypeInvalid").asBoolean()).isTrue();
        assertThat(payload.path("accepted").asBoolean(true)).isFalse();
        assertThat(Files.readString(source)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"Normal,DOC", "Normal,Other", "Fast,DOC", "Fast,Other"})
    void shouldFileActiveAndHTypes_whenSelectedForIncomingDocuments(String mode, String selectedType) throws Exception {
        Path source = createIncomingSource(configureIncomingDocumentDirectories(), "scan.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("scan.pdf");
        request.setParameter("entryMode", mode);
        request.setParameter("docType", selectedType);

        assertThat(runAddIncomingDocumentWithEdocMock()).isEqualTo("nextIncomingDoc");
        assertThat(source).doesNotExist();
    }

    /** The date box of Incoming Documents accepts both separators, so filing must read both. */
    @ParameterizedTest
    @ValueSource(strings = {"2026-02-03", "2026/02/03", "2026/2/3"})
    void shouldFileTheIncomingDocumentUnderTheTypedDate_withDashesOrSlashes(String typed) throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, "dated.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("dated.pdf");
        request.setParameter("observationDate", typed);
        org.mockito.ArgumentCaptor<EDoc> filed = org.mockito.ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("nextIncomingDoc");
            edocUtil.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
        }

        assertThat(filed.getValue().getObservationDate()).isEqualTo("2026/02/03");
    }

    /** A document filed without a date sinks to the end of the chart's list, so it is not filed at all. */
    @ParameterizedTest
    @CsvSource({"true,2026-02-30", "true,03-02-2026", "true,yesterday", "true,''", "true,", "false,2026-02-30"})
    void shouldRefuseIncomingFilingBeforeMovingAnything_whenTheObservationDateIsNotARealDay(boolean contract, String typed)
            throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "undated.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("undated.pdf");
        if (contract) request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        if (typed == null) request.removeParameter("observationDate");
        else request.setParameter("observationDate", typed);
        request.setParameter("flagproviders", "999998");

        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo(PageSupport.NONE);
            edocUtil.verify(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class)), Mockito.never());
        }

        assertThat(response.getStatus()).isEqualTo(422);
        String message = java.util.ResourceBundle.getBundle("oscarResources", request.getLocale())
                .getString("dms.error.observationDateInvalid");
        if (contract) {
            var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
            assertThat(payload.path("success").asBoolean(true)).isFalse();
            assertThat(payload.path("accepted").asBoolean(true)).isFalse();
            assertThat(payload.path("retryable").asBoolean(true)).isFalse();
            assertThat(payload.path("observationDateInvalid").asBoolean()).isTrue();
            assertThat(payload.path("error").asText()).isEqualTo(message);
        } else {
            var html = org.jsoup.Jsoup.parse(response.getContentAsString());
            assertThat(html.select("p[role=alert]").text()).isEqualTo(message);
            assertThat(html.select("form,input,script")).isEmpty();
            assertThat(html.select("a").attr("href")).contains("/documentManager/ViewIncomingDocs?queueId=1&pdfDir=Fax");
        }
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
        assertThat(action.pageCountRequests).isZero();
        verifyNoInteractions(providerInboxRoutingDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAnswerANativeFilingWithTheDescriptionMessage_whenTheDescriptionIsTooLong() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "long.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("long.pdf");
        request.setParameter("documentDescription", "d".repeat(Document.DESCRIPTION_MAX_LENGTH + 1));

        assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(422);
        var html = org.jsoup.Jsoup.parse(response.getContentAsString());
        assertThat(html.select("p[role=alert]").text()).isEqualTo(java.util.ResourceBundle
                .getBundle("oscarResources", request.getLocale()).getString("dms.error.descriptionTooLong"));
        // No resubmission of the same over-long text is offered; the link reopens the queued document.
        assertThat(html.select("form,input,script")).isEmpty();
        assertThat(html.select("a").attr("href")).contains("/documentManager/ViewIncomingDocs?queueId=1&pdfDir=Fax");
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "😀"})
    void shouldFileTheWholeDescription_whenAnIncomingDescriptionFillsTheColumnExactly(String character) throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, "full.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("full.pdf");
        String description = character.repeat(Document.DESCRIPTION_MAX_LENGTH);
        request.setParameter("documentDescription", " " + description + " ");
        org.mockito.ArgumentCaptor<EDoc> filed = org.mockito.ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("nextIncomingDoc");
            edocUtil.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
        }

        assertThat(filed.getValue().getDescription()).isEqualTo(description);
    }

    @Test
    @DisplayName("Rejects non-PDF incoming documents before moving them")
    void shouldRejectIncomingDocument_whenSourceIsNotPdf() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "note.txt", "plain-text-content");
        setupSuccessfulAddIncomingRequest("note.txt");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("must be a PDF");
        assertThat(sourceFile).exists();
        assertThat(action.pageCountRequests).isZero();
        assertThat(listStoredDocuments()).isEmpty();
    }

    @Test
    @DisplayName("Rejects GET before adding an incoming document")
    void shouldRejectGet_whenAddingIncomingDocument() throws Exception {
        request.setMethod("GET");

        String result = action.addIncomingDocument(request, response, messages);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    @DisplayName("Does not overwrite an existing destination when moving an incoming document")
    void shouldNotOverwriteExistingDestination_whenMovingIncomingDocument() throws Exception {
        Path source = Files.writeString(tempDir.resolve("source.pdf"), "source-content");
        Path destination = Files.writeString(tempDir.resolve("destination.pdf"), "existing-content");

        assertThatThrownBy(() -> action.moveIncomingDocument(source.toFile(), destination.toFile()))
                .isInstanceOf(FileAlreadyExistsException.class);

        assertThat(Files.readString(destination)).isEqualTo("existing-content");
        assertThat(source).exists();
    }

    @ParameterizedTest
    @ValueSource(strings = {"nested/report.pdf", "nested\\report.pdf", "C:foo.pdf"})
    @DisplayName("Rejects incoming source filenames with path components")
    void shouldRejectIncomingDocumentSourceFilenameWithPathComponents(String pdfName) throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest(pdfName);

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid filename");
    }

    @Test
    @DisplayName("Rejects missing incoming source filename parameters")
    void shouldThrowIllegalArgumentException_whenIncomingDocumentSourceFilenameMissing() throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest("plain.pdf");
        request.removeParameter("pdfName");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid parameters");
    }

    @ParameterizedTest
    @CsvSource({
            "queue1/evil,Fax",
            "1,Fax/evil",
            "../queue1,Fax",
            "1,..\\Fax"
    })
    @DisplayName("Rejects incoming document directory parameters with path components")
    void shouldRejectIncomingDocumentDirectoryParameters_whenPathComponentsProvided(String queueId, String pdfDir) throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest("plain.pdf");
        request.setParameter("queueId", queueId);
        request.setParameter("pdfDir", pdfDir);

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid directory parameters");
    }

    @Test
    @DisplayName("Rejects empty incoming source filenames")
    void shouldRejectIncomingDocumentSourceFilenameEmpty() throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest(" ");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid filename");
    }

    @Test
    @DisplayName("Rejects missing incoming source files")
    void shouldReturnKnownUnaccepted_whenIncomingDocumentSourceFileIsMissing() throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest("missing.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getContentAsString()).contains("\"accepted\":false", "\"retryable\":false");
        assertThat(action.pageCountRequests).isZero();
    }

    @Test
    @DisplayName("Rejects incoming source directories")
    void shouldThrowSecurityException_whenIncomingDocumentSourceIsDirectory() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Files.createDirectories(incomingDir.resolve("directory.pdf"));
        setupSuccessfulAddIncomingRequest("directory.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("regular file");
    }

    @Test
    @DisplayName("Rejects incoming destination filenames that sanitize to hidden files")
    void shouldRejectIncomingDestinationFilename_whenSanitizedNameIsHidden() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, ".hidden.pdf", "source-content");
        setupSuccessfulAddIncomingRequest(".hidden.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid filename");
    }

    @Test
    @DisplayName("Rejects incoming destination filenames that sanitize to empty")
    void shouldRejectIncomingDestinationFilename_whenSanitizedNameIsEmpty() {
        assertThatThrownBy(() -> sanitizeIncomingDocumentDestinationFileName("!!!"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid filename");
    }

    @Test
    @DisplayName("Rejects incoming source symlinks that escape the incoming directory")
    void shouldThrowSecurityException_whenIncomingDocumentSourceEscapesIncomingDirectoryViaSymlink() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path outsideDir = Files.createTempDirectory(tempDir, "incoming-outside-");
        Path outsideFile = Files.writeString(outsideDir.resolve("victim.pdf"), "victim-content");
        Path symlink = incomingDir.resolve("link.pdf");
        try {
            Files.createSymbolicLink(symlink, outsideFile);
        } catch (UnsupportedOperationException | IOException e) {
            assumeTrue(false, "symbolic links are not available in this test environment: " + e.getMessage());
        }
        setupSuccessfulAddIncomingRequest("link.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class);
        assertThat(outsideFile).exists();
        Files.deleteIfExists(symlink);
        Files.deleteIfExists(outsideFile);
        Files.deleteIfExists(outsideDir);
    }

    @Test
    @DisplayName("Returns an action error and preserves the exact source when the incoming move fails")
    void shouldReturnErrorAndPreserveSource_whenIncomingDocumentMoveFails() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "move-fails.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("move-fails.pdf");
        action.failMove = true;

        String result = runAddIncomingDocumentWithEdocMock();

        assertThat(result).isEqualTo("error");
        assertThat(messages.errors()).contains("Failed to save document file. Please try again or contact your system administrator.");
        assertThat(sourceFile).exists();
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
    }

    @Test
    @DisplayName("Rejects missing incoming document directory configuration")
    void shouldThrowIllegalStateException_whenIncomingDocumentDirectoryIsMissing() throws Exception {
        Path documentDir = tempDir.resolve("documents");
        Files.createDirectories(documentDir);
        CarlosProperties.getInstance().remove("INCOMINGDOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        setupSuccessfulAddIncomingRequest("plain.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INCOMINGDOCUMENT_DIR");
    }

    @Test
    @DisplayName("Rejects empty document directory configuration")
    void shouldThrowIllegalStateException_whenDocumentDirectoryIsEmpty() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", " ");
        createIncomingSource(incomingDir, "plain.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("plain.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DOCUMENT_DIR not configured");
    }

    @Test
    @DisplayName("Rejects document directory configuration that points to a regular file")
    void shouldThrowIllegalStateException_whenConfiguredDocumentDirectoryIsARegularFile() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path regularFile = Files.writeString(tempDir.resolve("document-dir-file"), "not-a-directory");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", regularFile.toString());
        createIncomingSource(incomingDir, "plain.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("plain.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DOCUMENT_DIR is not a directory");
    }

    @Test
    @DisplayName("Capacity refusal occurs before moving source or filing any document")
    void shouldPreserveSourceAndRefuseBeforeAcceptance_whenCapacityBusy() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "busy.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("busy.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        action.capacityBusy = true;
        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("none");
            edocUtil.verify(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class)), Mockito.never());
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.path("accepted").asBoolean(true)).isFalse();
        assertThat(payload.path("retryable").asBoolean()).isTrue();
        assertThat(payload.path("success").asBoolean(true)).isFalse();
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
        assertThat(action.pageCountRequests).isEqualTo(1);
        Mockito.verifyNoInteractions(providerInboxRoutingDao);
    }

    @Test
    @DisplayName("Contract callers receive a confirmed document ID and read-only next URL after filing")
    void shouldConfirmContractSuccessAfterFiling() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "accepted.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("accepted.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        assertThat(runAddIncomingDocumentWithEdocMock()).isEqualTo("none");
        assertThat(sourceFile).doesNotExist();
        assertThat(listStoredDocuments()).hasSize(1);
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.path("success").asBoolean()).isTrue();
        assertThat(payload.path("accepted").asBoolean()).isTrue();
        assertThat(payload.path("documentNo").asInt()).isEqualTo(42);
        assertThat(payload.path("nextUrl").asText()).contains("/documentManager/ViewIncomingDocs?")
                .doesNotContain("addIncomingDocument", "pdfAction", "accepted.pdf");
    }

    @Test
    @DisplayName("Page-count execution failure refuses filing before moving source and is not auto-retryable")
    void shouldPreserveSourceOnPageCountExecutionFailure() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "timeout.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("timeout.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        action.pageCountFailure = true;
        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("none");
            edocUtil.verify(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class)), Mockito.never());
        }
        assertThat(response.getStatus()).isEqualTo(422);
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(payload.path("accepted").asBoolean(true)).isFalse();
        assertThat(payload.path("retryable").asBoolean(true)).isFalse();
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
    }

    @Test
    @DisplayName("Post-filing routing/link failure is visible and never invites automatic resubmission")
    void shouldReportUnconfirmedFollowupAfterFiling() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "followup.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("followup.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        when(ctlDocumentDao.getCtrlDocument(42)).thenThrow(new IllegalStateException("private failure"));
        assertThat(runAddIncomingDocumentWithEdocMock()).isEqualTo("none");
        assertThat(sourceFile).doesNotExist();
        assertThat(listStoredDocuments()).hasSize(1);
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(payload.path("accepted").asBoolean()).isTrue();
        assertThat(payload.path("success").asBoolean(true)).isFalse();
        assertThat(payload.path("retryable").asBoolean(true)).isFalse();
        assertThat(response.getContentAsString()).doesNotContain("private failure");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,false", "false,false", "true,true", "false,true"})
    void shouldReportUnconfirmedWhenPersistenceThrowsAfterMove(boolean contract, boolean revisionFailure) throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "persistence.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("persistence.pdf");
        if (contract) request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class)))
                    .thenThrow(revisionFailure
                            ? new io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.ConflictException()
                            : new IllegalStateException("private persistence failure"));
            assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("none");
        }
        assertThat(sourceFile).doesNotExist();
        assertThat(listStoredDocuments()).hasSize(1);
        assertThat(Files.readString(listStoredDocuments().get(0))).isEqualTo("source-content");
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).doesNotContain("private persistence failure", "<form", "Retry saving");
        if (contract) assertThat(response.getContentAsString()).contains("\"accepted\":true", "\"success\":false", "\"retryable\":false");
        else assertThat(response.getContentAsString()).contains("could not be confirmed");
        verifyNoInteractions(patientLabRoutingDao, ctlDocumentDao);
    }

    @Test
    void shouldReportUnconfirmedWhenSelectedProviderRoutingFails() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "routing.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("routing.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        request.setParameter("flagproviders", "999998");
        doThrow(new SecurityException("private denial")).when(providerInboxRoutingDao)
                .addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
        assertThat(runAddIncomingDocumentWithEdocMock()).isEqualTo("none");
        assertThat(sourceFile).doesNotExist();
        assertThat(listStoredDocuments()).hasSize(1);
        assertThat(response.getContentAsString()).contains("\"accepted\":true", "\"success\":false", "\"retryable\":false")
                .doesNotContain("private denial");
        verifyNoInteractions(patientLabRoutingDao, ctlDocumentDao);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    @DisplayName("Real DAO routing failure reports accepted but unconfirmed filing, never successful delivery")
    void shouldReportUnconfirmedWhenRealDaoStrictRoutingFails(boolean contract, boolean denied) throws Exception {
        // Keep the real legacy wrapper: it catches this strict failure. Mocking that
        // wrapper to throw cannot reproduce the delivery failure seen by this action.
        var realRouting = spy(new io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDaoImpl());
        RuntimeException failure = denied ? new SecurityException("private routing denial")
                : new IllegalStateException("private routing persistence failure");
        doThrow(failure).when(realRouting).addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
        registerMock(ProviderInboxRoutingDao.class, realRouting);
        action = new TestManageDocumentController();
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "real-routing.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("real-routing.pdf");
        if (contract) request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        request.setParameter("flagproviders", "999998");

        assertThat(runAddIncomingDocumentWithEdocMock()).isEqualTo("none");
        assertThat(sourceFile).doesNotExist();
        assertThat(listStoredDocuments()).hasSize(1);
        assertThat(Files.readString(listStoredDocuments().get(0))).isEqualTo("source-content");
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).doesNotContain("private routing");
        if (contract) {
            assertThat(response.getContentAsString()).contains("\"accepted\":true", "\"success\":false", "\"retryable\":false");
        } else {
            assertThat(response.getContentAsString()).contains("could not be confirmed").doesNotContain("Retry saving");
        }
        verify(realRouting).addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
        Mockito.verify(realRouting, Mockito.never()).addToProviderInbox(anyString(), anyInt(), anyString());
        verifyNoInteractions(patientLabRoutingDao, ctlDocumentDao);
    }

    @Test
    @DisplayName("Invalid, missing or denied patient stops before page parsing or a source move")
    void shouldRefuseInvalidOrInaccessibleIncomingPatients() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "patient-gate.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("patient-gate.pdf");
        for (String invalid : new String[] {"0", "-1", "2147483648", "100 OR 1=1"}) {
            request.setParameter("demog", invalid);
            assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages)).isInstanceOf(IllegalArgumentException.class);
        }
        request.setParameter("demog", "100");
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(100))).thenReturn(false);
        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages)).isInstanceOf(SecurityException.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("100"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(100))).thenReturn(true);
        when(incomingDemographicDao.getDemographic("100")).thenReturn(null);
        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages)).isInstanceOf(IllegalArgumentException.class);
        assertThat(action.pageCountRequests).isZero();
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
        Mockito.verifyNoInteractions(providerInboxRoutingDao);
    }

    @Test
    @DisplayName("Patient access revoked during admission refuses the later move")
    void shouldRevalidatePatientAccessAfterCounting() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        Path sourceFile = createIncomingSource(incomingDir, "revoked.pdf", "source-content");
        setupSuccessfulAddIncomingRequest("revoked.pdf");
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(100))).thenReturn(true, false);
        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages)).isInstanceOf(SecurityException.class);
        assertThat(action.pageCountRequests).isEqualTo(1);
        assertThat(Files.readString(sourceFile)).isEqualTo("source-content");
        assertThat(listStoredDocuments()).isEmpty();
    }

    private Path configureIncomingDocumentDirectories() throws IOException {
        Path incomingRoot = tempDir.resolve("incoming");
        Path documentRoot = tempDir.resolve("documents");
        Files.createDirectories(incomingRoot);
        Files.createDirectories(documentRoot);
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incomingRoot.toString());
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentRoot.toString());
        return Files.createDirectories(incomingRoot.resolve("1").resolve("Fax"));
    }

    @Test
    void shouldDenyPatientSpecificWriteBeforeInspectingQueueOrSource() throws Exception {
        setupSuccessfulAddIncomingRequest("missing.pdf");
        request.setParameter("queueId", "../../invalid");
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("100"))).thenReturn(false);
        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("patient's records");
        assertThat(action.pageCountRequests).isZero();
        verifyNoInteractions(incomingDemographicDao, patientLabRoutingDao, ctlDocumentDao);
    }

    @Test
    void shouldDenyRestrictedQueueBeforeParsingOrMovingSource() throws Exception {
        setupSuccessfulAddIncomingRequest("missing.pdf");
        request.setParameter("queueId", "2");
        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("document queue");
        assertThat(action.pageCountRequests).isZero();
        verifyNoInteractions(patientLabRoutingDao, ctlDocumentDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "duplicate", "changed", "malformed"})
    void shouldRefuseUnobservedIncomingVersionBeforeParsingOrFiling(String reason) throws Exception {
        Path directory = configureIncomingDocumentDirectories();
        Path source = createIncomingSource(directory, "revision.pdf", "original-content");
        setupSuccessfulAddIncomingRequest("revision.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        if ("missing".equals(reason)) request.removeParameter("sourceRevision");
        if ("duplicate".equals(reason)) request.addParameter("sourceRevision", request.getParameter("sourceRevision"));
        if ("malformed".equals(reason)) request.setParameter("sourceRevision", "A".repeat(64));
        if ("changed".equals(reason)) Files.writeString(source, "changed-content");
        byte[] before = Files.readAllBytes(source);
        assertThat(action.addIncomingDocument(request, response, messages)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"accepted\":false", "\"sourceChanged\":true", "\"retryable\":false");
        assertThat(action.pageCountRequests).isZero();
        assertThat(Files.readAllBytes(source)).isEqualTo(before);
        assertThat(listStoredDocuments()).isEmpty();
        verifyNoInteractions(patientLabRoutingDao, ctlDocumentDao);
    }

    private Path createIncomingSource(Path incomingDir, String fileName, String content) throws IOException {
        return Files.writeString(incomingDir.resolve(fileName), content);
    }

    private void setupSuccessfulAddIncomingRequest(String pdfName) throws IOException {
        CtlDocType active = new CtlDocType();
        active.setDocType("DOC");
        CtlDocType other = new CtlDocType();
        other.setDocType("Other");
        when(ctlDocTypeDao.findByStatusAndModule(new String[]{"A", "H"}, "demographic"))
                .thenReturn(List.of(active, other));
        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.setParameter("queueId", "1");
        request.setParameter("pdfDir", "Fax");
        request.setParameter("pdfName", pdfName);
        String configuredIncoming = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        if (configuredIncoming != null && !pdfName.contains("/") && !pdfName.contains("\\")) {
            Path observedSource = Path.of(configuredIncoming).resolve("1/Fax").resolve(pdfName);
            if (Files.isSymbolicLink(observedSource)) {
                // The negative path-containment case must reach the production security gate;
                // never read an external target merely to prepare its submitted revision.
                request.setParameter("sourceRevision", "0".repeat(64));
            } else if (Files.isRegularFile(observedSource, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                request.setParameter("sourceRevision",
                        io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.sha256(observedSource));
            }
        }
        request.setParameter("demog", "100");
        request.setParameter("observationDate", "2026-05-26");
        request.setParameter("documentDescription", "Incoming document");
        request.setParameter("docType", "DOC");
        request.setParameter("docClass", "class");
        request.setParameter("docSubClass", "subclass");
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("100"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(100))).thenReturn(true);
        when(incomingDemographicDao.getDemographic("100")).thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());
        when(programManager.getCurrentProgramInDomain(any(), anyString())).thenReturn(null);
        when(patientLabRoutingDao.findByLabNoAndLabType(anyInt(), anyString())).thenReturn(Collections.emptyList());
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(nonDemographicCtlDocument());
    }

    private void authorizeEdocWrite() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
    }

    private String runAddIncomingDocumentWithEdocMock() throws Exception {
        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            return action.addIncomingDocument(request, response, messages);
        }
    }

    private CtlDocument nonDemographicCtlDocument() {
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setId(new CtlDocumentPK("lab", 100, 42));
        return ctlDocument;
    }

    private List<Path> listStoredDocuments() throws IOException {
        try (Stream<Path> stream = Files.list(Path.of(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR")))) {
            return stream.toList();
        }
    }

    private String sanitizeIncomingDocumentDestinationFileName(String fileName) throws Exception {
        Method sanitize = ManageDocumentController.class.getDeclaredMethod("sanitizeIncomingDocumentDestinationFileName", String.class);
        sanitize.setAccessible(true);
        try {
            return (String) sanitize.invoke(action, fileName);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception exception) {
                throw exception;
            }
            throw e;
        }
    }

    private void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }

    private static final class TestManageDocumentController extends ManageDocumentController {
        TestManageDocumentController() {
            super(registered(DocumentDao.class), registered(QueueDao.class), registered(CtlDocumentDao.class), registered(ProviderInboxRoutingDao.class), registered(SecurityInfoManager.class), registered(DemographicDao.class), registered(DemographicMergedDao.class), registered(DocumentAssignmentHistory.class), registered(PatientLabRoutingDao.class), registered(PlatformTransactionManager.class), registered(SecRoleDao.class), registered(ProgramManager2.class), registered(CaseManagementManager.class));
        }

        private boolean failMove;
        private boolean capacityBusy;
        private boolean pageCountFailure;
        private int pageCountRequests;

        @Override
        protected int countIncomingDocumentPages(File source) throws IOException {
            pageCountRequests++;
            assertThat(source).exists();
            if (capacityBusy) throw new io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask.BusyException();
            if (pageCountFailure) throw new IOException("synthetic execution deadline");
            return 1;
        }

        @Override
        protected boolean moveIncomingDocument(File sourceFile, File destFile) throws FileAlreadyExistsException {
            return !failMove && super.moveIncomingDocument(sourceFile, destFile);
        }
    }

    private static final class FailingBinaryResponse extends MockHttpServletResponse {
        private boolean binarySelected;

        @Override
        public jakarta.servlet.ServletOutputStream getOutputStream() {
            binarySelected = true;
            return new jakarta.servlet.ServletOutputStream() {
                @Override
                public void write(int value) throws IOException {
                    throw new IOException("simulated stream failure before commit");
                }

                @Override
                public boolean isReady() { return true; }

                @Override
                public void setWriteListener(jakarta.servlet.WriteListener listener) { }
            };
        }

        @Override
        public PrintWriter getWriter() throws java.io.UnsupportedEncodingException {
            if (binarySelected) throw new IllegalStateException("binary channel already selected");
            return super.getWriter();
        }

        @Override
        public void reset() {
            super.reset();
            binarySelected = false;
        }
    }

    private static final class CommittedFailingResponse extends MockHttpServletResponse {
        @Override
        public boolean isCommitted() {
            return true;
        }

        @Override
        public PrintWriter getWriter() {
            throw new IllegalStateException("writer failed after commit");
        }

        @Override
        public void sendError(int status) {
            throw new AssertionError("sendError must not be called for committed responses");
        }

        @Override
        public void sendError(int status, String errorMessage) {
            throw new AssertionError("sendError must not be called for committed responses");
        }
    }

    private Document descriptionCandidate(int number, String description) {
        Document document = new Document(number); document.setDocdesc(description);
        document.setRestrictToProgram(false); document.setStatus('A');
        return document;
    }

    private void authorizeDescriptionSearch(java.util.Map<Integer, Integer> owners) {
        authorizeEdocWrite();
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq("_edoc"), eq("r"), nullable(String.class))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt()))
                .thenAnswer(call -> ((Integer) call.getArgument(1)) == 10);
        when(ctlDocumentDao.findByDocumentNoAndModule(anyInt(), eq("demographic")))
                .thenAnswer(call -> List.of(patientLink(owners.getOrDefault((Integer) call.getArgument(0), 11))));
        when(documentDao.find(anyInt())).thenAnswer(call -> descriptionCandidate(call.getArgument(0), "stored"));
    }

    @Test
    void descriptionSearchFiltersLockedRowsBeforeDistinctAndAuthorizedOrdering() throws Exception {
        authorizeDescriptionSearch(java.util.Map.of(200, 11, 199, 10, 198, 10));
        when(documentDao.findDocumentDescriptionCandidates("%needle%", null, 100)).thenReturn(List.of(
                descriptionCandidate(200, "Shared"), descriptionCandidate(199, "Open other"),
                descriptionCandidate(198, "Shared")));
        when(documentDao.findDocumentDescriptions("%needle%")).thenReturn(List.of("Shared", "Open other"));
        request.setParameter("term", " needle ");
        action.searchDocumentDescriptions(request, response);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.size()).isEqualTo(2);
        assertThat(json.get(0).get("label").asText()).isEqualTo("Open other");
        assertThat(json.get(1).get("label").asText()).isEqualTo("Shared");
        verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(11));
    }

    @Test
    void descriptionSearchContinuesPastOneHundredInaccessibleNewestRows() throws Exception {
        java.util.Map<Integer, Integer> owners = new java.util.HashMap<>();
        java.util.List<Document> first = new java.util.ArrayList<>();
        java.util.List<Document> second = new java.util.ArrayList<>();
        for (int id = 300; id >= 201; id--) { owners.put(id, 11); first.add(descriptionCandidate(id, "LOCKED-"+id)); }
        for (int id = 200; id >= 176; id--) { owners.put(id, 10); second.add(descriptionCandidate(id, "Open-"+id)); }
        authorizeDescriptionSearch(owners);
        when(documentDao.findDocumentDescriptionCandidates("%", null, 100)).thenReturn(first);
        when(documentDao.findDocumentDescriptionCandidates("%", 201, 100)).thenReturn(second);
        when(documentDao.findDocumentDescriptions("%")).thenReturn(first.stream().limit(20).map(Document::getDocdesc).toList());
        action.searchDocumentDescriptions(request, response);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.size()).isEqualTo(20);
        assertThat(json.get(0).get("label").asText()).isEqualTo("Open-200");
        assertThat(json.get(19).get("label").asText()).isEqualTo("Open-181");
        assertThat(response.getContentAsString()).doesNotContain("LOCKED");
        verify(documentDao).findDocumentDescriptionCandidates("%", 201, 100);
    }

    @Test
    void shouldStopScanning_afterTheDescriptionPageLimit() throws Exception {
        authorizeDescriptionSearch(java.util.Map.of());
        int pages = ManageDocumentController.DESCRIPTION_SCAN_PAGES + 3;
        for (int page = 0; page < pages; page++) {
            java.util.List<Document> rows = new java.util.ArrayList<>();
            int newest = 100_000 - page * 100;
            for (int id = newest; id > newest - 100; id--) rows.add(descriptionCandidate(id, "LOCKED-" + id));
            when(documentDao.findDocumentDescriptionCandidates("%", page == 0 ? null : newest + 1, 100)).thenReturn(rows);
        }
        action.searchDocumentDescriptions(request, response);
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString()).size()).isZero();
        verify(documentDao, Mockito.times(ManageDocumentController.DESCRIPTION_SCAN_PAGES))
                .findDocumentDescriptionCandidates(anyString(), any(), anyInt());
    }

    @Test
    void shouldAuthorizeEachOfferedDescriptionOnce_whenNewerDocumentsRepeatIt() throws Exception {
        java.util.Map<Integer, Integer> owners = new java.util.HashMap<>();
        java.util.List<Document> rows = new java.util.ArrayList<>();
        for (int id = 200; id > 150; id--) { owners.put(id, 10); rows.add(descriptionCandidate(id, "Repeated")); }
        authorizeDescriptionSearch(owners);
        when(documentDao.findDocumentDescriptionCandidates("%", null, 100)).thenReturn(rows);
        action.searchDocumentDescriptions(request, response);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.size()).isEqualTo(1);
        assertThat(json.get(0).get("label").asText()).isEqualTo("Repeated");
        // Only the newest document carrying the description is authorized; older repeats are skipped.
        verify(ctlDocumentDao, Mockito.atLeastOnce()).findByDocumentNoAndModule(eq(200), eq("demographic"));
        verify(ctlDocumentDao, Mockito.never()).findByDocumentNoAndModule(
                ArgumentMatchers.intThat(number -> number < 200), eq("demographic"));
    }

    @Test
    void descriptionSearchRequiresAccessToEveryActualOwner() throws Exception {
        authorizeDescriptionSearch(java.util.Map.of(200, 10, 199, 10));
        when(ctlDocumentDao.findByDocumentNoAndModule(200, "demographic"))
                .thenReturn(List.of(patientLink(10), patientLink(11)));
        when(documentDao.findDocumentDescriptionCandidates("%", null, 100)).thenReturn(List.of(
                descriptionCandidate(200, "Mixed-owner private"), descriptionCandidate(199, "Open")));
        when(documentDao.findDocumentDescriptions("%")).thenReturn(List.of("Mixed-owner private", "Open"));
        action.searchDocumentDescriptions(request, response);
        assertThat(response.getContentAsString()).contains("Open").doesNotContain("Mixed-owner private");
    }

    @Test
    void descriptionSearchDoesNotTreatReadFailureAsAnEmptyAuthorizedResult() throws Exception {
        authorizeDescriptionSearch(java.util.Map.of(200, 10));
        when(documentDao.findDocumentDescriptionCandidates("%", null, 100))
                .thenReturn(List.of(descriptionCandidate(200, "Private")));
        when(ctlDocumentDao.findByDocumentNoAndModule(200, "demographic"))
                .thenThrow(new IllegalStateException("unavailable"));
        assertThatThrownBy(() -> action.searchDocumentDescriptions(request, response)).isInstanceOf(IllegalStateException.class);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void descriptionSearchRejectsUnexpectedCandidateOrderBeforeOutput() throws Exception {
        authorizeDescriptionSearch(java.util.Map.of(200, 10, 201, 10));
        when(documentDao.findDocumentDescriptionCandidates("%", null, 100)).thenReturn(List.of(
                descriptionCandidate(200, "First"), descriptionCandidate(201, "Out of order")));
        assertThatThrownBy(() -> action.searchDocumentDescriptions(request, response)).isInstanceOf(IllegalStateException.class);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void descriptionSearchRequiresReadAsWellAsWriteWithoutQueryingAnyPatient() throws Exception {
        authorizeEdocWrite();
        assertThatThrownBy(() -> action.searchDocumentDescriptions(request, response)).isInstanceOf(SecurityException.class);
        verify(documentDao, Mockito.never()).findDocumentDescriptionCandidates(anyString(), any(), anyInt());
        assertThat(response.getContentAsString()).isEmpty();
    }

    private Document prepareDisplayDocument(String filename, String contentType, String docxml) {
        authorizeDescriptionSearch(java.util.Map.of(42, 10));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
        request.setMethod("GET");
        request.setParameter("doc_no", "42");
        Document doc = new Document(42);
        doc.setDocfilename(filename);
        doc.setContenttype(contentType);
        doc.setDocxml(docxml);
        doc.setRestrictToProgram(false);
        doc.setStatus('A');
        when(documentDao.find(42)).thenReturn(doc);
        when(documentDao.getDocument("42")).thenReturn(doc);
        when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(patientLink(10));
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(10)));
        return doc;
    }

    @ParameterizedTest
    @ValueSource(strings = {"link", "legacy.html"})
    @DisplayName("should isolate stored docxml in a viewer eligible for logout injection")
    void shouldSandboxDocxmlResponse_whenDisplayingStoredHtmlDocument(String filename) throws Exception {
        prepareDisplayDocument(filename, "text/html",
                "<!DOCTYPE html><html><body><script>alert(1)</script><p>Body</p></body></html>");

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsString()).contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .doesNotContain("<script>alert(1)</script>", "allow-scripts", "allow-forms", "allow-popups",
                        "allow-top-navigation", "allow-modals");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(request.getAttribute(
                io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                .isNull();
        assertThat(response.getContentType()).startsWith("text/html");
    }

    /**
     * Add Link saves its page as {@code link}, and {@code EDoc} prefixes every stored file name
     * with the save's {@code yyyyMMddHHmmss}, so a real link row is named like
     * {@code 20261207161206link}. The display must recognise that name: a bare {@code link}
     * fixture once hid that no saved link redirected at all.
     */
    @ParameterizedTest
    @CsvSource({"true, 20261207161206link", "false, 20261207161206link", "false, link"})
    @DisplayName("should display recognised links with a script-free redirect and strict CSP")
    void shouldEmitStrictNoScriptCsp_whenDisplayingVerifiedDocumentLink(boolean legacy, String filename) throws Exception {
        String url = "http://example.org/report?id=1&ready=1";
        String redirect = legacy
                ? "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='" + url + "'\n</script>"
                : io.github.carlos_emr.carlos.documentManager.DocumentLink.toRedirectHtml(url);
        prepareDisplayDocument(filename, "text/html", redirect);

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy"))
                .isEqualTo(io.github.carlos_emr.carlos.documentManager.DocumentLink.LINK_REDIRECT_CSP);
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentAsString())
                .isEqualTo(io.github.carlos_emr.carlos.documentManager.DocumentLink.toRedirectHtml(url));
        assertThat(request.getAttribute(
                io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                .isEqualTo(Boolean.TRUE);
    }


    @Test
    @DisplayName("should open the https address of a former link the old action prefixed with http://")
    void shouldRedirectToTheHttpsAddress_whenAFormerLinkCarriesTheAddedHttpPrefix() throws Exception {
        prepareDisplayDocument("20261207161206link", "text/html",
                "<script type=\"text/javascript\" language=\"Javascript\">\n"
                        + "window.location='http://https://example.org/Shared Documents/a.pdf'\n</script>");

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy"))
                .isEqualTo(io.github.carlos_emr.carlos.documentManager.DocumentLink.LINK_REDIRECT_CSP);
        assertThat(response.getContentAsString()).isEqualTo(io.github.carlos_emr.carlos.documentManager.DocumentLink
                .toRedirectHtml("https://example.org/Shared%20Documents/a.pdf"));
    }

    @Test
    @DisplayName("should name the saved address of a former link that cannot be opened instead of a blank page")
    void shouldShowTheSavedAddress_whenAFormerLinkCannotBeOpened() throws Exception {
        prepareDisplayDocument("20261207161206link", "text/html",
                "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='http://exa mple.org/x'\n</script>");

        action.display(request, response);

        String notice = java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH)
                .getString("dms.link.legacyUnopenable");
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getContentAsString())
                .contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .contains(io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(
                        "<p>" + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(notice) + "</p>"))
                .contains(io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute("<code>http://exa mple.org/x</code>"))
                .doesNotContain("window.location");
        assertThat(request.getAttribute(
                io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                .isNull();
    }

    @ParameterizedTest
    @CsvSource({"fr-CA, fr", "'de-DE,fr;q=0.8', fr", "de-DE, en"})
    @DisplayName("should explain an unopenable former link in the browser's language, else English")
    void shouldExplainAnUnopenableFormerLink_inTheFirstLanguageTheBrowserAsksForThatHasABundle(
            String acceptLanguage, String expectedLanguage) throws Exception {
        prepareDisplayDocument("20261207161206link", "text/html",
                "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='http://exa mple.org/x'\n</script>");
        request.addHeader("Accept-Language", acceptLanguage);

        action.display(request, response);

        // Never the server's locale: an unsupported first preference tries the next one, then English.
        String notice = java.util.ResourceBundle.getBundle("oscarResources",
                java.util.Locale.forLanguageTag(expectedLanguage)).getString("dms.link.legacyUnopenable");
        assertThat(response.getContentAsString()).contains(io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(
                "<p>" + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(notice) + "</p>"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"20261207161206html", "html", "20261207161206link.html", "x20261207161206link", "2026120716link"})
    @DisplayName("should keep a redirect page in the sandboxed viewer when Add Link did not store it")
    void shouldSandboxRedirectPage_whenStoredFileNameIsNotAnAddLinkName(String filename) throws Exception {
        String redirect = io.github.carlos_emr.carlos.documentManager.DocumentLink.toRedirectHtml("https://example.org/report");
        prepareDisplayDocument(filename, "text/html", redirect);

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getContentAsString()).contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .doesNotContain("allow-top-navigation");
        assertThat(request.getAttribute(
                io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                .isNull();
    }

    @Test
    @DisplayName("should isolate a file-backed HTML document in a logout-aware viewer")
    void shouldSandboxHtmlFileResponse_whenDisplayingUploadedHtmlDocument() throws Exception {
        Files.writeString(tempDir.resolve("note.html"), "<html><body><script>alert(1)</script></body></html>");
        prepareDisplayDocument("note.html", "text/html; charset=UTF-8", "");

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsString()).contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .doesNotContain("<script>alert(1)</script>", "allow-scripts", "allow-forms", "allow-popups",
                        "allow-top-navigation", "allow-modals");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).startsWith("inline;");
        assertThat(request.getAttribute(
                io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                .isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<html><head><meta charset=\"iso-8859-1\"></head><body>Ren\u00e9e 37\u00b0C 5\u00b5g</body></html>",
            "<html><body>Ren\u00e9e 37\u00b0C 5\u00b5g</body></html>"})
    @DisplayName("should show a Latin-1 HTML document stored without a charset as its own characters")
    void shouldDecodeLegacyLatin1Html_whenStoredContentTypeHasNoCharset(String document) throws Exception {
        Files.write(tempDir.resolve("legacy.html"), document.getBytes(StandardCharsets.ISO_8859_1));
        prepareDisplayDocument("legacy.html", "text/html", "");

        action.display(request, response);

        assertThat(response.getContentAsString())
                .contains("Ren\u00e9e 37\u00b0C 5\u00b5g")
                .doesNotContain("\uFFFD");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "image/svg+xml",
            "image/svg+xml; charset=UTF-8",
            "application/xhtml+xml",
            "application/mathml+xml",
            "application/rdf+xml",
            "application/atom+xml",
            "text/xml",
            "application/xml",
            "text/xsl",
            "multipart/related",
            "message/rfc822",
            "application/html",
            "text/javascript",
            "application/javascript",
            "application/ecmascript",
            "application/x-javascript",
            "application/x-ecmascript",
            "text/x-javascript",
            "text/x-ecmascript",
            "text/ecmascript",
            "text/jscript",
            "text/livescript",
            "text/javascript1.0",
            "TEXT/JavaScript1.5; charset=UTF-8"
    })
    @DisplayName("should emit sandbox CSP, nosniff, and attachment disposition for SVG/XML and active markup eDocs")
    void shouldSandboxAndAttachActiveMarkup_whenDisplayingSvgOrXmlDocument(String contentType) throws Exception {
        Files.writeString(tempDir.resolve("payload.svg"), "<svg xmlns='http://www.w3.org/2000/svg'/>");
        prepareDisplayDocument("payload.svg", contentType, "");

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment;");
    }

    @Test
    @DisplayName("should isolate HTML even when the stored media type has leading whitespace")
    void shouldSandboxHtmlFileResponse_whenContentTypeHasLeadingWhitespace() throws Exception {
        Files.writeString(tempDir.resolve("padded.html"), "<html><body><script>alert(1)</script></body></html>");
        prepareDisplayDocument("padded.html", "  text/html; charset=UTF-8  ", "");

        action.display(request, response);

        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsString()).contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .doesNotContain("<script>alert(1)</script>", "allow-scripts", "allow-forms", "allow-popups",
                        "allow-top-navigation", "allow-modals");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(request.getAttribute(
                io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE))
                .isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", ""})
    @DisplayName("should normalize blank contentType to application/octet-stream")
    void shouldDefaultToOctetStream_whenContentTypeIsBlank(String blankType) throws Exception {
        Files.write(tempDir.resolve("blob.bin"), new byte[]{1, 2, 3});
        prepareDisplayDocument("blob.bin", blankType, "");

        action.display(request, response);

        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
    }

    @Test
    @DisplayName("should normalize null contentType cleanly for both binary and docxml documents")
    void shouldHandleNullContentType_whenDisplayingBinaryOrDocxml() throws Exception {
        Files.write(tempDir.resolve("nulltype.bin"), new byte[]{4, 5});
        prepareDisplayDocument("nulltype.bin", null, "");
        action.display(request, response);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");

        response = spy(new MockHttpServletResponse());
        action = new TestManageDocumentController();
        prepareDisplayDocument("legacy.html", null, "<html><body>Passive</body></html>");
        action.display(request, response);
        assertThat(response.getContentAsString()).contains("sandbox=\"allow-same-origin\"", "Passive");
        assertThat(response.getContentType()).startsWith("text/html");
    }

    @Test
    @DisplayName("should serve PDF inline with nosniff and without sandbox CSP")
    void shouldServePdfInlineWithoutSandbox_whenDisplayingPdfDocument() throws Exception {
        Files.write(tempDir.resolve("report.pdf"), "%PDF-1.4\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        prepareDisplayDocument("report.pdf", "application/pdf", "");

        action.display(request, response);

        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("Content-Disposition")).startsWith("inline;");
    }

    @Test
    @DisplayName("should allow metadata save when documentDescription parameter is omitted")
    void shouldAllowMetadataSave_whenDocumentDescriptionIsOmitted() {
        Document document = prepareMetadata();
        request.removeParameter("documentDescription");

        metadata("legacy");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getDocdesc()).isNull();
    }

    @Test
    @DisplayName("should bypass description length rejection and enforce PDF check when documentDescription is omitted")
    void shouldRejectNonPdfWithoutLengthError_whenDocumentDescriptionIsOmitted() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, "nodesc.txt", "plain-text-content");
        setupSuccessfulAddIncomingRequest("nodesc.txt");
        request.removeParameter("documentDescription");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response, messages))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("must be a PDF");
    }

    @Test
    @DisplayName("should throw IllegalStateException when local eDoc file is missing and docxml is empty")
    void shouldThrowIllegalStateException_whenLocalFileIsMissingAndDocxmlEmpty() {
        prepareDisplayDocument("missing.pdf", "application/pdf", "");

        assertThatThrownBy(() -> action.display(request, response))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Local document file is missing");
    }

    @Test
    @DisplayName("should handle missing local non-PDF file cleanly when delegated from viewDocPage")
    void shouldHandleMissingNonPdfFile_whenDelegatedFromViewDocPage() throws Exception {
        prepareDisplayDocument("missing.png", "image/png", "");
        request.setParameter("curPage", "1");

        action.viewDocPage(request, response);

        assertThat(response.getContentAsByteArray()).isEmpty();
    }

}
