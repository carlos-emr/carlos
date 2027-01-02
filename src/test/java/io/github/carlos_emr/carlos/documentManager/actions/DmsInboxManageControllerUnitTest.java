/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.documentManager.actions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.DocumentQueueService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.inbox.QueuedDocumentsLoader;
import io.github.carlos_emr.carlos.documentManager.inbox.QueuedDocumentsViewModel;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the queued document, queue management, and patient-link controllers replacing
 * {@code DmsInboxManageController}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Queued document and patient-link controllers")
@Tag("unit")
@Tag("documentManager")
class DmsInboxManageControllerUnitTest extends CarlosUnitTestBase {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private ProviderInboxRoutingDao providerInboxRoutingDao;

    @Mock
    private QueueDocumentLinkDao queueDocumentLinkDao;

    @Mock
    private SecObjectNameDao secObjectNameDao;

    @Mock
    private SecUserRoleDao secUserRoleDao;

    @Mock
    private QueueDao queueDao;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final DocumentDao documents = mock(DocumentDao.class);
    private final CtlDocumentDao links = mock(CtlDocumentDao.class);
    private final PatientLabRoutingDao patients = mock(PatientLabRoutingDao.class);
    private final ProgramManager2 programs = mock(ProgramManager2.class);
    private final QueueTransactions transactions = new QueueTransactions();

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, providerInboxRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        registerMock(SecObjectNameDao.class, secObjectNameDao);
        registerMock(SecUserRoleDao.class, secUserRoleDao);
        registerMock(QueueDao.class, queueDao);
        registerMock(DocumentDao.class, documents);
        registerMock(CtlDocumentDao.class, links);
        registerMock(PatientLabRoutingDao.class, patients);
        registerMock(ProgramManager2.class, programs);
        registerMock(PlatformTransactionManager.class, transactions);
    }

    private DocumentQueueService queueService() {
        return new DocumentQueueService(
                queueDao,
                queueDocumentLinkDao,
                secObjectNameDao,
                documents,
                securityInfoManager,
                new ConfirmedTransaction(transactions),
                transactions);
    }

    private DocumentQueueController queueController() {
        return new DocumentQueueController(queueDao, queueService());
    }

    private QueuedDocumentsController queuedDocumentsController() {
        return new QueuedDocumentsController(
                new QueuedDocumentsLoader(queueDao, queueDocumentLinkDao, documents, providerInboxRoutingDao, securityInfoManager),
                queueService());
    }

    private InboxPatientLinkController patientLinkController() {
        return new InboxPatientLinkController(securityInfoManager, patients);
    }

    private static LoggedInInfo signedInUser(String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);
        return info;
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should reject non-POST addQueue with 405 before any privilege check or write")
    void shouldReturn405_whenAddNewQueueIsNotPost(String httpMethod) throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentQueueController.class, this::queueController)) {
            MockHttpServletRequest req = servlet.signedIn(httpMethod, "/documentManager/InboxManageAddQueue");
            req.setParameter("newQueueName", "Reject Probe");

            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).contains("POST");
        }
        verifyNoInteractions(securityInfoManager, queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should deny addQueue to a read-only _edoc user and write nothing")
    void shouldReturn403_whenAddNewQueueWithoutEdocWrite() throws Exception {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(false);

        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentQueueController.class, this::queueController)) {
            MockHttpServletRequest req = servlet.signedIn("POST", "/documentManager/InboxManageAddQueue");
            req.setParameter("newQueueName", "Read Only Probe");

            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(403);
        }
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("should answer 400 rather than throw when addQueue has a blank name")
    void shouldReturn400_whenAddNewQueueNameBlank(String name) throws Exception {
        request.setMethod("POST");
        request.setParameter("newQueueName", name);

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should answer 400 when addQueue has no newQueueName parameter")
    void shouldReturn400_whenAddNewQueueNameMissing() throws Exception {
        request.setMethod("POST");

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should answer 400 when addQueue receives duplicate newQueueName values")
    void shouldReturn400_whenAddNewQueueNameDuplicated() throws Exception {
        request.setMethod("POST");
        request.setParameter("newQueueName", new String[]{"FAKE-One", "FAKE-Two"});

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should answer 400 when addQueue receives an unexpected method parameter")
    void shouldReturn400_whenAddNewQueueHasMethodParameter() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "FAKE-Queue");

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should create the queue and its security object on an authorised POST")
    void shouldCreateQueueAndSecObject_whenAddNewQueuePostedWithWrite() throws Exception {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenAnswer(call -> {
            // A second request inserts a later row before the first associates its security object.
            assertThat(queueDao.addNewQueueAndGetId("Other Queue")).isEqualTo(99);
            return 42;
        });
        when(queueDao.addNewQueueAndGetId("Other Queue")).thenReturn(99);

        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentQueueController.class, this::queueController)) {
            MockHttpServletRequest req = servlet.signedIn("POST", "/documentManager/InboxManageAddQueue");
            req.setParameter("newQueueName", "  Lab Queue  ");

            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getContentAsString()).isEqualTo("{\"addNewQueue\":true}");
        }
        verify(secObjectNameDao).saveOrUpdate(argThat(
                sbn -> "_queue.42".equals(sbn.getObjectname()) && "Lab Queue".equals(sbn.getDescription())));
        verify(queueDao, never()).getLastId();
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should not create a security object when the queue insert fails")
    void shouldNotCreateSecObject_whenQueueInsertFails() throws Exception {
        request.setMethod("POST");
        request.setParameter("newQueueName", "Dup");
        when(queueDao.addNewQueueAndGetId("Dup")).thenThrow(new PersistenceException("insert failed"));

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(secObjectNameDao);
        verify(queueDao, never()).getLastId();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldReportFailure_whenSecurityObjectCannotBeSaved() throws Exception {
        request.setMethod("POST");
        request.setParameter("newQueueName", "Lab Queue");
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenReturn(42);
        doThrow(new IllegalStateException("security insert failed")).when(secObjectNameDao).saveOrUpdate(any());

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldNotCreateSecObject_whenQueueHasNoAssignedId() throws Exception {
        request.setMethod("POST");
        request.setParameter("newQueueName", "Lab Queue");
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenReturn(null);

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(secObjectNameDao);
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldReportFailure_whenQueueTransactionCannotCommit() throws Exception {
        request.setMethod("POST");
        request.setParameter("newQueueName", "Lab Queue");
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenReturn(42);
        transactions.failCommit = true;

        queueController().addQueue(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
    }

    @Test
    @DisplayName("should refuse unauthenticated queue request with 403 before touching DAOs")
    void shouldReturn403_whenQueueSessionUnauthenticated() throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, QueuedDocumentsController.class, this::queuedDocumentsController)) {
            assertThat(servlet.send(servlet.request("GET", "/documentManager/InboxManageDocumentsInQueues")).getStatus())
                    .isEqualTo(403);
        }
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, queueDao);
    }

    @Test
    @DisplayName("should reject legacy method parameter on queue read endpoint")
    void shouldRejectMethodParameter_onQueueReadEndpoint() throws Exception {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(true);
        try (PageServletFixture queueServlet = PageServletFixture.with(
                securityInfoManager, QueuedDocumentsController.class, this::queuedDocumentsController)) {
            MockHttpServletRequest queueReq = queueServlet.signedIn("GET", "/documentManager/InboxManageDocumentsInQueues");
            queueReq.setParameter("method", "getDocumentsInQueues");
            assertThat(queueServlet.send(queueReq).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(queueDocumentLinkDao, queueDao);
    }

    private LoggedInInfo prepareQueueFiling() {
        LoggedInInfo info = signedInUser("991820");
        request.setMethod("POST");
        request.setParameter("docid", "42");
        Document document = new Document(42);
        document.setRestrictToProgram(false);
        document.setStatus('A');
        lenient().when(documents.find(42)).thenReturn(document);
        lenient().when(documents.findForPageMutation(42)).thenReturn(document);
        lenient().when(securityInfoManager.hasPrivilege(eq(info), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(eq(info), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(eq(info), eq("_edoc"), eq("w"), eq("10"))).thenReturn(true);
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(eq(info), eq(10))).thenReturn(true);
        return info;
    }

    private QueueDocumentLink queue(int key, int queue, String status) {
        QueueDocumentLink link = new QueueDocumentLink();
        link.setId(key);
        link.setDocId(42);
        link.setQueueId(queue);
        link.setStatus(status);
        return link;
    }

    private void fileQueue(LoggedInInfo info) {
        try {
            queuedDocumentsController().removeFromQueues(request, info, response);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private JsonNode json() throws Exception {
        return MAPPER.readTree(response.getContentAsString());
    }

    private void noQueueMutation() {
        verify(queueDocumentLinkDao, never()).merge(any(QueueDocumentLink.class));
        verify(queueDocumentLinkDao, never()).setStatusInactive(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldReturn405_whenQueueFilingIsNotPost(String verb) throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, QueuedDocumentsController.class, this::queuedDocumentsController)) {
            MockHttpServletRequest req = servlet.signedIn(verb, "/documentManager/InboxManageRemoveDocumentFromQueues");
            req.setParameter("docid", "42");

            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(405);
            assertThat(res.getHeader("Allow")).isEqualTo("POST");
        }
        noQueueMutation();
        verify(documents, never()).findForPageMutation(anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", " 42", "42 ", "2147483648", "x", "42,43"})
    void invalidDocumentIdentityIsRejectedBeforeMutation(String id) throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        request.setParameter("docid", id);
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        noQueueMutation();
    }

    @Test
    void shouldRejectMissingMethodOrDuplicateDocumentIdentity_forDirectAndDispatchedCalls() throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        request.removeParameter("docid");
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        noQueueMutation();

        response.reset();
        request.setParameter("docid", "42");
        request.setParameter("method", "updateDocStatusInQueue");
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        noQueueMutation();

        response.reset();
        request.removeParameter("method");
        request.setParameter("docid", new String[]{"42", "43"});
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        noQueueMutation();

        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, QueuedDocumentsController.class, this::queuedDocumentsController)) {
            MockHttpServletRequest req = servlet.signedIn("POST", "/documentManager/InboxManageRemoveDocumentFromQueues");
            req.setParameter("docid", new String[]{"42", "43"});

            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(400);
            assertThat(MAPPER.readTree(res.getContentAsString()).path("accepted").asBoolean()).isFalse();
        }
        noQueueMutation();
    }

    @ParameterizedTest
    @ValueSource(strings = {"global", "ctl", "routing", "patientWrite", "program"})
    void actualStoredSourceGatesProtectQueueFiling(String denial) throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        Document document = documents.find(42);
        switch (denial) {
            case "global" -> when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(false);
            case "ctl", "patientWrite" -> {
                CtlDocument link = new CtlDocument();
                link.setId(new CtlDocumentPK("demographic", 10, 42));
                CtlDocument second = new CtlDocument();
                second.setId(new CtlDocumentPK("demographic", 20, 42));
                when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(denial.equals("ctl") ? List.of(link, second) : List.of(link));
                if (denial.equals("patientWrite")) {
                    when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("10"))).thenReturn(false);
                }
            }
            case "routing" -> {
                PatientLabRouting link = new PatientLabRouting();
                link.setDemographicNo(20);
                link.setLabType("DOC");
                when(patients.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of(link));
            }
            case "program" -> {
                document.setRestrictToProgram(true);
                document.setProgramId(17);
            }
            default -> throw new AssertionError();
        }
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        noQueueMutation();
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "N", ""})
    void visibleSharedQueueDoesNotAuthorizeAnotherAffectedNamedQueue(String hiddenStatus) throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        QueueDocumentLink shared = queue(1, 1, "A");
        QueueDocumentLink denied = queue(2, 7, hiddenStatus);
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared, denied));
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(403);
        noQueueMutation();
        assertThat(shared.getStatus()).isEqualTo("A");
        assertThat(denied.getStatus()).isEqualTo(hiddenStatus);
        assertThat(json().path("accepted").asBoolean()).isFalse();
    }

    @Test
    void queueFilingReauthorizesAfterWaitingForDocumentLock() {
        LoggedInInfo info = prepareQueueFiling();
        Document document = documents.find(42);
        when(documents.findForPageMutation(42)).thenAnswer(call -> {
            document.setRestrictToProgram(true);
            document.setProgramId(99);
            return document;
        });
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(403);
        noQueueMutation();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void queueAddedWhileWaitingMustBeAuthorizedBeforeAnyFetchedLinkChanges() {
        LoggedInInfo info = prepareQueueFiling();
        QueueDocumentLink shared = queue(1, 1, "A");
        QueueDocumentLink hidden = queue(2, 9, "N");
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared));
        when(documents.findForPageMutation(42)).thenAnswer(call -> {
            when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared, hidden));
            return documents.find(42);
        });
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(403);
        noQueueMutation();
        assertThat(shared.getStatus()).isEqualTo("A");
    }

    @Test
    void successMergesOnlyExactFetchedAuthorizedNonInactiveLinks() throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        QueueDocumentLink shared = queue(1, 1, "A");
        QueueDocumentLink named = queue(2, 7, "N");
        QueueDocumentLink inactive = queue(3, 9, "I");
        QueueDocumentLink unspecified = queue(4, 10, null);
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared, named, inactive, unspecified));
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json().path("success").asBoolean()).isTrue();
        assertThat(json().path("accepted").asBoolean()).isTrue();
        assertThat(json().path("document").asInt()).isEqualTo(42);
        verify(queueDocumentLinkDao).merge(same(shared));
        verify(queueDocumentLinkDao).merge(same(named));
        verify(queueDocumentLinkDao, never()).merge(same(inactive));
        verify(queueDocumentLinkDao, never()).merge(same(unspecified));
        verify(queueDocumentLinkDao, never()).setStatusInactive(anyInt());
        assertThat(shared.getStatus()).isEqualTo("I");
        assertThat(named.getStatus()).isEqualTo("I");
        assertThat(unspecified.getStatus()).isNull();
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void alreadyFiledDocumentIsIdempotentButStillNeedsSourceAuthorization() throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(queue(1, 7, "I")));
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json().path("accepted").asBoolean()).isTrue();
        noQueueMutation();
        response.reset();
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(false);
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(403);
        noQueueMutation();
    }

    @Test
    void mergeFailureIsVisibleAndConfirmedRollbackIsUnaccepted() throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        QueueDocumentLink shared = queue(1, 1, "A");
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared));
        doThrow(new IllegalStateException("injected merge failure")).when(queueDocumentLinkDao).merge(shared);
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(queueDocumentLinkDao, never()).setStatusInactive(anyInt());
    }

    @Test
    void unknownCommitMustForbidReplay() throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(queue(1, 1, "A")));
        transactions.failCommit = true;
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(json().path("success").asBoolean()).isFalse();
        assertThat(json().path("accepted").asBoolean()).isTrue();
    }

    @Test
    void failedTransactionAdmissionBeforeCallbackIsKnownUnaccepted() throws Exception {
        LoggedInInfo info = prepareQueueFiling();
        transactions.failBegin = true;
        fileQueue(info);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(json().path("accepted").asBoolean()).isFalse();
        noQueueMutation();
        verify(documents, never()).findForPageMutation(anyInt());
    }

    @Test
    void shouldUseAuthenticatedQueuePrivileges_whenSearchingAnotherProvidersInbox() {
        var privilegeDao = mock(SecObjPrivilegeDao.class);
        registerMock(SecObjPrivilegeDao.class, privilegeDao);
        when(documents.find(10)).thenReturn(new Document());
        when(documents.find(12)).thenReturn(new Document());
        when(documents.find(13)).thenReturn(new Document());
        when(patients.findDocByDemographic(13)).thenReturn(List.of(new PatientLabRouting(13, "DOC", 17)));
        registerMock(CtlDocumentDao.class, mock(CtlDocumentDao.class));
        registerMock(DemographicDao.class, mock(DemographicDao.class));

        var defaultQueueLink = new QueueDocumentLink();
        defaultQueueLink.setDocId(10);
        defaultQueueLink.setQueueId(Queue.DEFAULT_QUEUE_ID);
        var deniedQueueLink = new QueueDocumentLink();
        deniedQueueLink.setDocId(11);
        deniedQueueLink.setQueueId(7);
        var allowedQueueLink = new QueueDocumentLink();
        allowedQueueLink.setDocId(12);
        allowedQueueLink.setQueueId(8);
        var restrictedLink = new QueueDocumentLink();
        restrictedLink.setDocId(13);
        restrictedLink.setQueueId(Queue.DEFAULT_QUEUE_ID);
        when(queueDocumentLinkDao.getActiveQueueDocLink())
                .thenReturn(List.of(defaultQueueLink, deniedQueueLink, allowedQueueLink, restrictedLink));
        when(queueDao.getHashMapOfQueues()).thenReturn(new HashMap<>());

        LoggedInInfo login = signedInUser("999998");
        when(securityInfoManager.hasPrivilege(login, "_edoc", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(login, 17)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnly(login, "_edoc", "r", "17")).thenReturn(false);
        when(securityInfoManager.hasPrivilege(login, "_queue.8", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(login, "_queue.7", "r", (String) null)).thenReturn(false);

        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(queuedDocumentsController().showDocuments("777777", login, model))
                .isEqualTo("oscarMDS/documentsInQueues");
        verify(securityInfoManager).hasPrivilege(login, "_queue.7", "r", (String) null);
        verify(securityInfoManager).hasPrivilege(login, "_queue.8", "r", (String) null);

        QueuedDocumentsViewModel page = (QueuedDocumentsViewModel) model.getAttribute("page");
        assertThat(page).isNotNull();
        assertThat(page.typeDocLab().get("DOC")).containsExactly(10, 12);
        assertThat(page.documentsOfQueues()).containsKey(Queue.DEFAULT_QUEUE_ID)
                .containsKey(8)
                .doesNotContainKey(7);
    }

    @Test
    void shouldReturnDocumentPatientLink_whenAuthorizedAndMethodAbsent() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        Document doc = new Document(42);
        when(documents.find(42)).thenReturn(doc);
        EDoc edoc = mock(EDoc.class);
        when(edoc.getModuleId()).thenReturn("10");

        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, InboxPatientLinkController.class, this::patientLinkController);
             MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            edocUtil.when(() -> EDocUtil.getDoc("42")).thenReturn(edoc);

            MockHttpServletRequest req = servlet.signedIn("POST", "/documentManager/InboxManageDocumentPatient");
            req.setParameter("docId", "42");
            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            JsonNode body = MAPPER.readTree(res.getContentAsString());
            assertThat(body.path("isLinkedToDemographic").asBoolean()).isTrue();
            assertThat(body.path("demoId").asText()).isEqualTo("10");

            MockHttpServletRequest bad = servlet.signedIn("POST", "/documentManager/InboxManageDocumentPatient");
            bad.setParameter("method", "isDocumentLinkedToDemographic");
            assertThat(servlet.send(bad).getStatus()).isEqualTo(400);
        }
    }

    @Test
    void shouldRequireEdocAndLabRead_forPatientLinkEndpoints() throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, InboxPatientLinkController.class, this::patientLinkController)) {
            when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(false);
            assertThat(servlet.send(servlet.signedIn("GET", "/documentManager/InboxManageDocumentPatient")).getStatus())
                    .isEqualTo(403);

            when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
            assertThat(servlet.send(servlet.signedIn("GET", "/documentManager/InboxManageLabPatient")).getStatus())
                    .isEqualTo(403);

            when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(false);
            assertThat(servlet.send(servlet.signedIn("GET", "/documentManager/InboxManageLabPatient")).getStatus())
                    .isEqualTo(403);

            when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
            MockHttpServletRequest bad = servlet.signedIn("POST", "/documentManager/InboxManageLabPatient");
            bad.setParameter("method", "isLabLinkedToDemographic");
            assertThat(servlet.send(bad).getStatus()).isEqualTo(400);
        }
    }

    @Test
    void shouldReturnLabPatientLink_whenBothRightsGranted() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
        PatientLabRouting routing = new PatientLabRouting();
        routing.setDemographicNo(10);
        routing.setLabType("HL7");
        when(patients.findByLabNoAndLabType(78, "HL7")).thenReturn(List.of(routing));

        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, InboxPatientLinkController.class, this::patientLinkController);
             MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class,
                     (mockLabs, ctx) -> when(mockLabs.getDemographicNo("78", "HL7")).thenReturn("10"))) {
            MockHttpServletRequest req = servlet.signedIn("POST", "/documentManager/InboxManageLabPatient");
            req.setParameter("labid", "78");
            MockHttpServletResponse res = servlet.send(req);

            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            JsonNode body = MAPPER.readTree(res.getContentAsString());
            assertThat(body.path("isLinkedToDemographic").asBoolean()).isTrue();
            assertThat(body.path("demoId").asText()).isEqualTo("10");
        }
    }

    private static final class QueueTransactions extends AbstractPlatformTransactionManager {
        int commits, rollbacks;
        boolean failCommit, failBegin;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            if (failBegin) {
                throw new CannotCreateTransactionException("Unavailable connection");
            }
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
