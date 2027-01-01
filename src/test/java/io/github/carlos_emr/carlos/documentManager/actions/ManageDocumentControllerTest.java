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
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.service.DocumentMetadataService;
import io.github.carlos_emr.carlos.documentManager.service.IncomingDocumentFilingService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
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
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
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
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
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
    private static final String NEXT = "/documentManager/ViewIncomingDocs?";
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
        registerMock(PlatformTransactionManager.class, metadataTransactions);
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

    private void metadata() {
        try (MockedStatic<EDocUtil> _ = mockStatic(EDocUtil.class)) {
            action.documentUpdateAjax(request, response);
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

    @ParameterizedTest @CsvSource({"ctl", "routing", "program", "queue", "target", "targetPrivilege"})
    void metadataDeniesEverySourceScopeAndDestinationBeforeAnyWrite(String denial) throws Exception {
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
        metadata(); assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("accepted").asBoolean()).isFalse(); assertThat(json.path("document").asInt()).isEqualTo(42);
    }

    @Test
    void metadataRechecksProgramAfterWaitingForDocumentLock() {
        Document document = prepareMetadata();
        when(documentDao.findForPageMutation(42)).thenAnswer(invocation -> {document.setRestrictToProgram(true); document.setProgramId(99); return document;});
        metadata(); assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
        assertThat(metadataTransactions.rollbacks).isEqualTo(1);
    }

    @Test
    void metadataRejectsDuplicateTargetsAndMalformedProviderLists() {
        prepareMetadata(); request.setParameter("demog", new String[]{"10", "20"}); metadata();
        assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
        response.reset(); request.setParameter("demog", "10"); request.setParameter("flagproviders", new String[]{"999998", "bad provider"}); metadata();
        assertThat(response.getStatus()).isEqualTo(403); assertNoMetadataWrites();
    }

    @Test
    void repeatedMetadataClassificationSaveDoesNotDuplicateDocRouting() throws Exception {
        Document document = prepareMetadata();
        var routes = new java.util.ArrayList<io.github.carlos_emr.carlos.commn.model.PatientLabRouting>();
        when(patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(42, "DOC")).thenReturn(routes);
        Mockito.doAnswer(invocation -> {routes.add(invocation.getArgument(0)); return null;}).when(patientLabRoutingDao).persist(any());
        metadata(); response.reset(); request.setParameter("docType", "Consult"); metadata();
        assertThat(response.getStatus()).isEqualTo(200); assertThat(document.getDoctype()).isEqualTo("Consult");
        assertThat(routes).hasSize(1); assertThat(routes.get(0).getLabType()).isEqualTo("DOC");
        assertThat(routes.get(0).getDemographicNo()).isEqualTo(10);
        verify(patientLabRoutingDao, Mockito.never()).findByLabNoAndLabType(42, "Lab");
        verify(patientLabRoutingDao, Mockito.never()).findByLabNoAndLabType(42, "Consult");
        assertThat(metadataTransactions.commits).isEqualTo(2);
        var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(data.path("success").asBoolean()).isTrue(); assertThat(data.path("accepted").asBoolean()).isTrue();
        assertThat(data.path("document").asInt()).isEqualTo(42); assertThat(data.path("patientId").asText()).isEqualTo("10");
    }

    @Test
    void movesOnlyTheSelectedDocumentAndReplaysWithoutDuplicatingItsHistory() {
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
        metadata();
        assertThat(response.getStatus()).isEqualTo(200);
        response.reset();
        metadata();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(20));
        assertThat(routes).singleElement().satisfies(link -> assertThat(link.getDemographicNo()).isEqualTo(20));
        verify(history).record(any(), eq(document), eq(java.util.Set.of(10)), eq(20), eq(true));
        Mockito.verifyNoMoreInteractions(history);
        assertThat(metadataTransactions.commits).isEqualTo(2);
    }

    @ParameterizedTest @CsvSource({"30", "0"})
    void staleFiledPatientDoesNotMoveTheDocumentAgain(String originalPatient) {
        prepareMetadata();
        request.setParameter("filedPatient", originalPatient);
        request.setParameter("demog", "20");
        metadata();
        assertThat(response.getStatus()).isEqualTo(409);
        assertNoMetadataWrites();
    }

    @Test
    void originalUnassignedViewerCanRetryTheSameDestination() {
        prepareMetadata();
        request.setParameter("filedPatient", "0");
        request.setParameter("demog", "10");
        metadata();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    /** Uploads and received faxes are stored with patient -1; the viewer posts "no patient yet" as 0. */
    @ParameterizedTest @CsvSource({"-1", "0"})
    void shouldAssignTheChosenPatient_whenDocumentHasNoPatientYet(int storedOwner) {
        Document document = prepareMetadata();
        var history = createAndRegisterMock(io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory.class);
        action = new TestManageDocumentController();
        var ownership = storedOwnership(storedOwner);

        request.setParameter("filedPatient", "0");
        request.setParameter("demog", "20");
        metadata();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(20));
        verify(history).record(any(), eq(document), eq(java.util.Set.of()), eq(20), eq(true));
        assertThat(metadataTransactions.commits).isOne();
    }

    @ParameterizedTest @CsvSource({"-1", "0"})
    void shouldSaveMetadataOnly_whenNoPatientIsChosenForAnUnassignedDocument(String chosen) {
        prepareMetadata();
        var ownership = storedOwnership(-1);

        request.setParameter("filedPatient", "0");
        request.setParameter("demog", chosen);
        metadata();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ownership).singleElement().satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(-1));
    }

    @Test
    void shouldRefuseTheAssignment_whenAnotherUserAssignedTheDocumentFirst() {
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
        metadata();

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

    @ParameterizedTest @CsvSource({"missing", "merged"})
    void unavailableDestinationPreservesTheFormerChartRoutingAndHistory(String reason) {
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
        metadata();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(document.getDocdesc()).isEqualTo("Original description");
        assertThat(route.getDemographicNo()).isEqualTo(10);
        assertThat(metadataTransactions.rollbacks).isOne();
        assertNoMetadataWrites();
        verify(patientLabRoutingDao, Mockito.never()).remove(any());
        verifyNoInteractions(history);
    }

    @Test
    void chartHistoryFailureRollsBackTheDocumentMove() throws Exception {
        Document document = prepareMetadata();
        var history = createAndRegisterMock(io.github.carlos_emr.carlos.documentManager.DocumentAssignmentHistory.class);
        action = new TestManageDocumentController();
        when(ctlDocumentDao.remove(any(CtlDocumentPK.class))).thenReturn(true);
        doThrow(new IllegalStateException("failed note")).when(history).record(any(), eq(document),
                eq(java.util.Set.of(10)), eq(20), eq(true));
        request.setParameter("demog", "20");
        metadata();
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(metadataTransactions.rollbacks).isEqualTo(1);
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString())
                .path("accepted").booleanValue()).isFalse();
    }

    @ParameterizedTest @CsvSource({"0", "-1", "provider"})
    void metadataOnlyUnfiledAndProviderCasesNeverCreateOrRewritePatientLinks(String target) {
        prepareMetadata();
        if ("provider".equals(target)) {
            CtlDocument link = new CtlDocument(); link.setId(new CtlDocumentPK("provider", 999998, 42));
            when(ctlDocumentDao.getCtrlDocument(42)).thenReturn(link); request.setParameter("demog", "999998");
        } else request.setParameter("demog", target);
        metadata(); assertThat(response.getStatus()).isEqualTo(200);
        verify(patientLabRoutingDao, Mockito.never()).persist(any()); verify(ctlDocumentDao, Mockito.never()).persist(any());
        verify(ctlDocumentDao, Mockito.never()).remove(any(CtlDocumentPK.class));
    }

    @Test
    void routingFailureRollsBackAndUnknownCommitNeverClaimsUnaccepted() throws Exception {
        prepareMetadata(); request.setParameter("flagproviders", "999998");
        doThrow(new IllegalStateException("routing failed")).when(providerInboxRoutingDao).addToProviderInboxStrict("999998", 42, "DOC");
        metadata(); assertThat(response.getStatus()).isEqualTo(500); assertThat(metadataTransactions.rollbacks).isEqualTo(1);
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        assertThat(mapper.readTree(response.getContentAsString()).path("accepted").asBoolean()).isFalse();
        response.reset(); request.removeParameter("flagproviders"); metadataTransactions.failCommit = true;
        metadata(); assertThat(response.getStatus()).isEqualTo(500);
        assertThat(mapper.readTree(response.getContentAsString()).path("accepted").asBoolean()).isTrue();
    }

    /**
     * document.docdesc is a utf8mb4 VARCHAR(255): the packaged database cut a longer description
     * typed in the document viewer or inbox to 255 characters without a word. The save is refused
     * before the transaction, routing or audit row. "😀" is one character, two Java chars.
     */
    @ParameterizedTest
    @CsvSource({"d", "😀"})
    void shouldRefuseTheWholeMetadataSave_whenTheDescriptionIsOneCharacterLongerThanTheColumn(String character)
            throws Exception {
        prepareMetadata();
        request.setParameter("documentDescription", character.repeat(Document.DESCRIPTION_MAX_LENGTH + 1));
        request.setParameter("flagproviders", "999998");

        metadata();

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
    @CsvSource({"d", "😀"})
    void shouldStoreTheWholeTrimmedDescription_whenItFillsTheColumnExactly(String character) {
        Document document = prepareMetadata();
        String description = character.repeat(Document.DESCRIPTION_MAX_LENGTH);
        // The surrounding blanks are not stored, as every other description writer (EDoc) trims.
        request.setParameter("documentDescription", "  " + description + " ");

        metadata();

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
    @NullSource
    @ValueSource(strings = {"2026-02-30", "2026-06-31", "2025/02/29", "2026-13-45", "02-15-2026", "26-2-1", "Jan 5 2026", "", "  "})
    void shouldRefuseTheWholeMetadataSave_whenTheObservationDateIsNotARealDay(String typed) throws Exception {
        Document document = prepareMetadata();
        var stored = java.sql.Date.valueOf("2026-01-09");
        document.setObservationdate(stored);
        if (typed == null) request.removeParameter("observationDate");
        else request.setParameter("observationDate", typed);
        request.setParameter("flagproviders", "999998");

        metadata();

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
    @CsvSource({"2026-02-03", "2026/02/03", "2026/2/3", "' 2026-2-3 '"})
    void shouldStoreTheTypedObservationDate_withDashesOrSlashes(String typed) {
        Document document = prepareMetadata();
        request.setParameter("observationDate", typed);

        metadata();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getObservationdate()).hasSameTimeAs(java.sql.Date.valueOf("2026-02-03"));
        assertThat(metadataTransactions.commits).isEqualTo(1);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void shouldKeepTheStoredType_whenNoTypeIsPosted(String posted) {
        Document document = prepareMetadata();
        document.setDoctype("Received Fax");
        if (posted == null) request.removeParameter("docType");
        else request.setParameter("docType", posted);

        metadata();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getDoctype()).isEqualTo("Received Fax");
        assertThat(document.getDocdesc()).isEqualTo("Updated description");
        assertThat(metadataTransactions.commits).isEqualTo(1);
    }

    @Test
    void shouldSaveMetadata_whenTheOptionalDescriptionIsOmitted() {
        Document document = prepareMetadata();
        request.removeParameter("documentDescription");

        metadata();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(document.getDocdesc()).isNull();
        assertThat(metadataTransactions.commits).isEqualTo(1);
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
    void shouldSendServerErrorAndKeepAjaxFailed_whenRefileCopyFails() throws Exception {
        authorizeEdocWrite();
        request.setMethod("POST");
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

            action.refileDocumentAjax(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            edocUtil.verify(() -> EDocUtil.refileDocument("42", "7"));
        }
    }

    @Test
    void shouldDenyRefileDestinationBeforeReadingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "2");
        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> action.refileDocumentAjax(request, response)).isInstanceOf(SecurityException.class);
            edocUtil.verifyNoInteractions();
        }
        verifyNoInteractions(documentDao, ctlDocumentDao, queueDao);
    }

    @Test
    void shouldDenyRefileSourcePatientBeforeReadingDocumentBytes() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "1");
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(patientLink(100)));
        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> action.refileDocumentAjax(request, response)).isInstanceOf(SecurityException.class);
            edocUtil.verifyNoInteractions();
        }
        verifyNoInteractions(documentDao, queueDao);
    }

    @Test
    void shouldRejectInvalidIdentifiers_whenRefilingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "../other");

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            action.refileDocumentAjax(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectMissingQueue_whenRefilingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        Document document = new Document();
        document.setDocfilename("stored.pdf");
        when(documentDao.find(42)).thenReturn(document);
        when(queueDao.find(7)).thenReturn(null);

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            action.refileDocumentAjax(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should still end the request when the missing-queue 404 cannot be sent")
    void shouldEndRequest_whenMissingQueueResponseCannotBeSent() throws Exception {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        Document document = new Document();
        document.setDocfilename("stored.pdf");
        when(documentDao.find(42)).thenReturn(document);
        when(queueDao.find(7)).thenReturn(null);
        doThrow(new IOException("client went away")).when(response).sendError(anyInt(), anyString());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            action.refileDocumentAjax(request, response);

            verify(response).sendError(HttpServletResponse.SC_NOT_FOUND, "document or queue not found");
            edocUtil.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 7, 400", "42, x, 400"})
    @DisplayName("should end a refused refile even when the refusal cannot be sent")
    void shouldEndRequest_whenRefileRefusalCannotBeSent(String documentId, String queueId, int status)
            throws Exception {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", documentId);
        request.setParameter("queueId", queueId);
        doThrow(new IOException("client went away")).when(response).sendError(anyInt(), anyString());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            action.refileDocumentAjax(request, response);

            verify(response).sendError(eq(status), anyString());
            verifyNoInteractions(documentDao, queueDao);
            edocUtil.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectDocumentWithoutStoredFile_whenRefilingDocument() {
        authorizeEdocWrite();
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        request.setParameter("queueId", "7");
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        when(documentDao.find(42)).thenReturn(new Document());

        try (MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            action.refileDocumentAjax(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            edocUtil.verifyNoInteractions();
        }
    }

    private CtlDocument patientLink(int patient) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", patient, 42));
        return link;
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
    void shouldPropagateFailure_whenProviderRoutingDenied() throws Exception {
        doThrow(new SecurityException("missing _edoc")).when(providerInboxRoutingDao)
                .addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
        IncomingDocumentFilingService filingService = new IncomingDocumentFilingService(
                registered(CtlDocumentDao.class),
                registered(ProviderInboxRoutingDao.class),
                registered(PatientLabRoutingDao.class),
                registered(SecRoleDao.class),
                registered(CaseManagementManager.class),
                new ConfirmedTransaction(registered(PlatformTransactionManager.class)));
        Method route = IncomingDocumentFilingService.class.getDeclaredMethod(
                "routeDocumentToProviders", String[].class, String.class);
        route.setAccessible(true);

        assertThatThrownBy(() -> route.invoke(filingService, new String[] { "999998" }, "42"))
                .isInstanceOf(java.lang.reflect.InvocationTargetException.class)
                .hasCauseInstanceOf(SecurityException.class);

        verify(providerInboxRoutingDao).addToProviderInboxStrict("999998", 42, LabResultData.DOCUMENT);
    }

    @Test
    void shouldKeepTheUnicodeName_whenAnIncomingPdfIsFiled() throws Exception {
        String filename = "紹介状.pdf";
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, filename, "original-content");
        setupSuccessfulAddIncomingRequest(filename);
        request.removeParameter("documentDescription");
        var filedDocument = org.mockito.ArgumentCaptor.forClass(EDoc.class);
        try (MockedStatic<EDocUtil> edocs = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocs.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            action.addIncomingDocument(request, response);
            assertThat(response.getRedirectedUrl()).startsWith(NEXT);
            edocs.verify(() -> EDocUtil.addDocumentSQL(filedDocument.capture()));
        }
        // DocumentDisplayControllerUnitTest shows that the download has the name behind the "~".
        assertThat(filedDocument.getValue().getFileName()).matches("\\d{17}~" + java.util.regex.Pattern.quote(filename));
    }

    @Test
    @DisplayName("Moves the exact incoming source file when the queue filename has safe special characters")
    void shouldMoveIncomingDocumentUsingExactSourceFilename_whenFilenameContainsQueueSafeSpecialCharacters() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        String sourceName = "Fax (A+B) R\u00e9sum\u00e9.pdf";
        Path sourceFile = createIncomingSource(incomingDir, sourceName, "original-content");
        Path sanitizedSibling = createIncomingSource(incomingDir, "FaxABRsum.pdf", "wrong-content");
        setupSuccessfulAddIncomingRequest(sourceName);

        runAddIncomingDocumentWithEdocMock();

        assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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
            action.addIncomingDocument(request, response);
            assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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
                action.addIncomingDocument(request, response);
            assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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
            action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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
            action.addIncomingDocument(request, response);
            assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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
        action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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

        runAddIncomingDocumentWithEdocMock();
        assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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
            action.addIncomingDocument(request, response);
            assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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
            action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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

        action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();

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
            action.addIncomingDocument(request, response);
            assertThat(response.getRedirectedUrl()).startsWith(NEXT);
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("must be a PDF");
        assertThat(sourceFile).exists();
        assertThat(action.pageCountRequests).isZero();
        assertThat(listStoredDocuments()).isEmpty();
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid filename");
    }

    @Test
    @DisplayName("Rejects missing incoming source filename parameters")
    void shouldThrowIllegalArgumentException_whenIncomingDocumentSourceFilenameMissing() throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest("plain.pdf");
        request.removeParameter("pdfName");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid directory parameters");
    }

    @Test
    @DisplayName("Rejects empty incoming source filenames")
    void shouldRejectIncomingDocumentSourceFilenameEmpty() throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest(" ");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid filename");
    }

    @Test
    @DisplayName("Rejects missing incoming source files")
    void shouldReturnKnownUnaccepted_whenIncomingDocumentSourceFileIsMissing() throws Exception {
        configureIncomingDocumentDirectories();
        setupSuccessfulAddIncomingRequest("missing.pdf");
        request.addHeader("X-Carlos-Incoming-Filing", "bounded-v1");
        action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("regular file");
    }

    @Test
    @DisplayName("Rejects incoming destination filenames that sanitize to hidden files")
    void shouldRejectIncomingDestinationFilename_whenSanitizedNameIsHidden() throws Exception {
        Path incomingDir = configureIncomingDocumentDirectories();
        createIncomingSource(incomingDir, ".hidden.pdf", "source-content");
        setupSuccessfulAddIncomingRequest(".hidden.pdf");

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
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

        assertThatThrownBy(this::runAddIncomingDocumentWithEdocMock).isInstanceOf(IOException.class);

        assertThat(response.isCommitted()).isFalse();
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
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
            action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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
        runAddIncomingDocumentWithEdocMock();
        assertThat(response.getRedirectedUrl()).isNull();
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
            action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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
        runAddIncomingDocumentWithEdocMock();
        assertThat(response.getRedirectedUrl()).isNull();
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
            action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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
        runAddIncomingDocumentWithEdocMock();
        assertThat(response.getRedirectedUrl()).isNull();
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

        runAddIncomingDocumentWithEdocMock();
        assertThat(response.getRedirectedUrl()).isNull();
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
            assertThatThrownBy(() -> action.addIncomingDocument(request, response)).isInstanceOf(IllegalArgumentException.class);
        }
        request.setParameter("demog", "100");
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(100))).thenReturn(false);
        assertThatThrownBy(() -> action.addIncomingDocument(request, response)).isInstanceOf(SecurityException.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("100"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(100))).thenReturn(true);
        when(incomingDemographicDao.getDemographic("100")).thenReturn(null);
        assertThatThrownBy(() -> action.addIncomingDocument(request, response)).isInstanceOf(IllegalArgumentException.class);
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
        assertThatThrownBy(() -> action.addIncomingDocument(request, response)).isInstanceOf(SecurityException.class);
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
        assertThatThrownBy(() -> action.addIncomingDocument(request, response)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("patient's records");
        assertThat(action.pageCountRequests).isZero();
        verifyNoInteractions(incomingDemographicDao, patientLabRoutingDao, ctlDocumentDao);
    }

    @Test
    void shouldDenyRestrictedQueueBeforeParsingOrMovingSource() throws Exception {
        setupSuccessfulAddIncomingRequest("missing.pdf");
        request.setParameter("queueId", "2");
        assertThatThrownBy(() -> action.addIncomingDocument(request, response)).isInstanceOf(SecurityException.class)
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
        action.addIncomingDocument(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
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

    private void runAddIncomingDocumentWithEdocMock() throws Exception {
        try (MockedStatic<EDocUtil> edocUtil = Mockito.mockStatic(EDocUtil.class, Mockito.CALLS_REAL_METHODS)) {
            edocUtil.when(() -> EDocUtil.addDocumentSQL(Mockito.any(EDoc.class))).thenReturn("42");
            action.addIncomingDocument(request, response);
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
            super(
                    registered(DocumentDao.class),
                    registered(QueueDao.class),
                    registered(SecurityInfoManager.class),
                    registered(DemographicDao.class),
                    registered(ProgramManager2.class),
                    new DocumentMetadataService(
                            registered(DocumentDao.class),
                            registered(CtlDocumentDao.class),
                            registered(ProviderInboxRoutingDao.class),
                            registered(PatientLabRoutingDao.class),
                            registered(DemographicDao.class),
                            registered(DemographicMergedDao.class),
                            registered(DocumentAssignmentHistory.class),
                            registered(SecurityInfoManager.class),
                            new ConfirmedTransaction(registered(PlatformTransactionManager.class))),
                    new IncomingDocumentFilingService(
                            registered(CtlDocumentDao.class),
                            registered(ProviderInboxRoutingDao.class),
                            registered(PatientLabRoutingDao.class),
                            registered(SecRoleDao.class),
                            registered(CaseManagementManager.class),
                            new ConfirmedTransaction(registered(PlatformTransactionManager.class))));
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


    @Test
    @DisplayName("should allow metadata save when documentDescription parameter is omitted")
    void shouldAllowMetadataSave_whenDocumentDescriptionIsOmitted() {
        Document document = prepareMetadata();
        request.removeParameter("documentDescription");

        metadata();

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

        assertThatThrownBy(() -> action.addIncomingDocument(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("must be a PDF");
    }

}
