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
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction;
import io.github.carlos_emr.carlos.documentManager.DocumentQueueService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.inbox.DocumentInboxLoader;
import io.github.carlos_emr.carlos.documentManager.inbox.DocumentInboxSearchForm;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxIndexViewModel;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageViewModel;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.inbox.QueuedDocumentsLoader;
import io.github.carlos_emr.carlos.documentManager.inbox.QueuedDocumentsViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntPredicate;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Unit tests for the classic document inbox controllers and services replacing {@code DmsInboxManageController}.
 */
@Isolated("Exercises the legacy inbox in a daylight-saving time zone")
@ExtendWith(MockitoExtension.class)
@DisplayName("Classic document inbox controllers")
@Tag("unit")
@Tag("documentManager")
class DmsInboxManageControllerUnitTest extends CarlosUnitTestBase {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private void registerDateSearchService() {
        registerMock(InboxDateSearchService.class,
                new InboxDateSearchService(mock(SystemPreferencesDao.class)));
    }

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
    private HrmVersionService hrmVersionService;
    private OlisFeatureAvailability olisFeatureAvailability;
    private InboxResultsDao inboxResultsDao;

    @BeforeEach
    void setUp() {
        olisFeatureAvailability = new OlisFeatureAvailability();
        inboxResultsDao = mock(InboxResultsDao.class);
        registerMock(OlisFeatureAvailability.class, olisFeatureAvailability);
        registerDateSearchService();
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
        registerMock(InboxResultsDao.class, inboxResultsDao);
        registerMock(PlatformTransactionManager.class, transactions);
        hrmVersionService = new HrmVersionService(
                mock(HRMDocumentDao.class),
                mock(HRMDocumentToDemographicDao.class),
                securityInfoManager);
        registerMock(HrmVersionService.class, hrmVersionService);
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

    @SuppressWarnings("unchecked")
    private static <T> T registeredOrMock(Class<T> type) {
        try {
            return io.github.carlos_emr.carlos.utility.SpringUtils.getBean(type);
        } catch (IllegalStateException _) {
            return mock(type);
        }
    }

    @SuppressWarnings("unchecked")
    private DocumentInboxLoader documentInboxLoader() {
        return new DocumentInboxLoader(
                securityInfoManager,
                hrmVersionService,
                inboxResultsDao,
                new InboxViewModelAssembler(),
                olisFeatureAvailability,
                mock(ObjectProvider.class),
                registeredOrMock(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                registeredOrMock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class),
                registeredOrMock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                registeredOrMock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class),
                registeredOrMock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class));
    }

    private DocumentInboxController documentInboxController() {
        return new DocumentInboxController(documentInboxLoader());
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
    @DisplayName("should refuse unauthenticated index request with 403 before touching DAOs")
    void shouldReturn403_whenIndexSessionUnauthenticated() throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentInboxController.class, this::documentInboxController)) {
            assertThat(servlet.send(servlet.request("GET", "/documentManager/InboxManageIndex")).getStatus())
                    .isEqualTo(403);
        }
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, queueDao, inboxResultsDao);
    }

    @Test
    @DisplayName("should refuse unauthenticated content request with 403 before touching DAOs")
    void shouldReturn403_whenContentSessionUnauthenticated() throws Exception {
        try (PageServletFixture servlet = PageServletFixture.with(
                securityInfoManager, DocumentInboxController.class, this::documentInboxController)) {
            assertThat(servlet.send(servlet.request("GET", "/documentManager/InboxManageContent")).getStatus())
                    .isEqualTo(403);
        }
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, inboxResultsDao);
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
    @DisplayName("should treat whitespace-only patient fields as empty in DocumentInboxSearchForm")
    void shouldTreatWhitespacePatientFieldsAsEmpty_whenBuildingSearchForm() {
        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                null, null, null, null, null, null, "  ", "\t", " ");

        assertThat(form.fname()).isEmpty();
        assertThat(form.lname()).isEmpty();
        assertThat(form.hnum()).isEmpty();
        assertThat(form.isForPatients()).isFalse();
    }

    @Test
    @DisplayName("should reject legacy method parameter on index, content, and queue read endpoints")
    void shouldRejectMethodParameter_onInboxReadEndpoints() throws Exception {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(true);
        try (PageServletFixture inboxServlet = PageServletFixture.with(
                securityInfoManager, DocumentInboxController.class, this::documentInboxController);
             PageServletFixture queueServlet = PageServletFixture.with(
                securityInfoManager, QueuedDocumentsController.class, this::queuedDocumentsController)) {
            MockHttpServletRequest indexReq = inboxServlet.signedIn("GET", "/documentManager/InboxManageIndex");
            indexReq.setParameter("method", "prepareForIndexPage");
            assertThat(inboxServlet.send(indexReq).getStatus()).isEqualTo(400);

            MockHttpServletRequest contentReq = inboxServlet.signedIn("GET", "/documentManager/InboxManageContent");
            contentReq.setParameter("method", "prepareForContentPage");
            assertThat(inboxServlet.send(contentReq).getStatus()).isEqualTo(400);

            MockHttpServletRequest queueReq = queueServlet.signedIn("GET", "/documentManager/InboxManageDocumentsInQueues");
            queueReq.setParameter("method", "getDocumentsInQueues");
            assertThat(queueServlet.send(queueReq).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(inboxResultsDao, queueDocumentLinkDao, queueDao);
    }

    @Test
    @DisplayName("should give the sidebar counts the locked-patient filter before they are counted")
    void shouldFilterSidebarHrmCounts_whenIndexPageIsPrepared() throws Exception {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                null, null, null, null, null, null, null, null, null);
        ExtendedModelMap model = new ExtendedModelMap();
        try (MockedConstruction<CategoryData> built = mockConstruction(CategoryData.class)) {
            String result = documentInboxController().showIndex(form, user, request, response, model);

            assertThat(result).isEqualTo("oscarMDS/Index");
            assertThat(built.constructed()).hasSize(1);
            CategoryData counts = built.constructed().get(0);
            // The hospital-report rows of the list leave out a patient the user may not open. The
            // sidebar's counts must be given the same rule, and before they are counted.
            InOrder order = inOrder(counts);
            order.verify(counts).setHrmPatientReadable(notNull());
            // The list leaves out superseded versions as well, so the counts are told which those are.
            order.verify(counts).setHrmVersions(notNull());
            order.verify(counts).populateCountsAndPatients();
        }
    }

    @Test
    @DisplayName("should keep no patient's hospital reports in the sidebar when the session has no signed-in user")
    void shouldKeepNoPatientReports_whenSessionHasNoLoggedInInfo() throws Exception {
        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                null, null, null, null, null, null, null, null, null);
        try (MockedConstruction<CategoryData> built = mockConstruction(CategoryData.class)) {
            DocumentInboxLoader.IndexResult result = documentInboxLoader().loadIndex(request, null, "999998", form);

            assertThat(result.viewModel()).isNotNull();
            CategoryData counts = built.constructed().get(0);
            ArgumentCaptor<IntPredicate> rule = ArgumentCaptor.forClass(IntPredicate.class);
            verify(counts).setHrmPatientReadable(rule.capture());
            verify(counts).populateCountsAndPatients();
            // The rule is set even then, and it denies: the default would have counted every patient.
            assertThat(rule.getValue().test(7)).isFalse();
            verifyNoInteractions(securityInfoManager);
        }
    }

    @ParameterizedTest
    @CsvSource({"startDate,garbage", "endDate,garbage", "startDate,2026-02-30", "endDate,2026-02-30",
            "startDate,2026-01-05abc", "endDate,2026-01-05abc"})
    void shouldReturnErrorForBothFrames_whenDateBoundIsInvalid(String bound, String value) {
        String startDate = "startDate".equals(bound) ? value : null;
        String endDate = "endDate".equals(bound) ? value : null;
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        // An invalid bound is refused before the inbox date preference is read or any count runs.
        var dateSearchTypes = mock(InboxDateSearchTypeResolver.class);
        registerMock(InboxDateSearchTypeResolver.class, dateSearchTypes);
        var counts = mock(InboxCategoryDao.class);
        registerMock(InboxCategoryDao.class, counts);

        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                null, null, null, null, startDate, endDate, null, null, null);
        ExtendedModelMap indexModel = new ExtendedModelMap();
        ExtendedModelMap contentModel = new ExtendedModelMap();
        LoggedInInfo user = signedInUser("991820");
        DocumentInboxController controller = documentInboxController();

        assertThat(controller.showIndex(form, user, request, response, indexModel)).isEqualTo("error/errorpage");
        assertThat(response.getStatus()).isEqualTo(400);
        response = new MockHttpServletResponse();
        assertThat(controller.showContent(
                null, null, null, null, null, null, null, null, null, startDate, endDate,
                user, request, response, contentModel)).isEqualTo("error/errorpage");
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(dateSearchTypes, counts, inboxResultsDao);
    }

    @ParameterizedTest
    @CsvSource({"2026-03-08,2026-03-09T03:59:59.999Z", "2026-3-8,2026-03-09T03:59:59.999Z",
            "2026-11-01,2026-11-02T04:59:59.999Z",
            "2026-03-10,2026-03-11T03:59:59.999Z"})
    void shouldPassCompleteLocalEndDate_whenDaylightSavingChanges(String selectedDate, String expectedInstant) {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
            AtomicReference<Date> capturedEnd = new AtomicReference<>();
            RuntimeException queryReached = new RuntimeException("Stop after inspecting the query boundary");
            doAnswer(invocation -> {
                capturedEnd.set(invocation.getArgument(12));
                throw queryReached;
            }).when(inboxResultsDao).readDocumentResults(anyString(), nullable(String.class),
                    nullable(String.class), nullable(String.class), nullable(String.class), anyString(),
                    eq(true), eq(0), eq(20), eq(false), isNull(), isNull(), any(Date.class), isNull());

            ExtendedModelMap model = new ExtendedModelMap();
            assertThatThrownBy(() -> documentInboxController().showContent(
                    null, null, null, null, null, null, null, null, "documents", null, selectedDate,
                    signedInUser("991820"), request, response, model)).isSameAs(queryReached);
            assertThat(capturedEnd.get().toInstant()).isEqualTo(Instant.parse(expectedInstant));
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"checked", "data-access", "incomplete"})
    void shouldReturn500WithoutPublishingTotals_whenCountPopulationFails(String kind) throws Exception {
        var counts = mock(InboxCategoryDao.class);
        registerMock(InboxCategoryDao.class, counts);
        var dateSearchTypes = mock(InboxDateSearchTypeResolver.class);
        registerMock(InboxDateSearchTypeResolver.class, dateSearchTypes);
        when(dateSearchTypes.resolve()).thenReturn(InboxCategoryDao.DateSearchType.SERVICE_OBSERVATION);
        Exception failure = switch (kind) {
            case "checked" -> new SQLException("synthetic count failure");
            case "data-access" -> new DataAccessResourceFailureException("synthetic count failure");
            default -> new IllegalStateException("synthetic incomplete counts");
        };
        when(counts.count(any(), any(), isNull(), any())).thenThrow(failure);

        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                null, null, null, null, null, null, null, null, null);
        ExtendedModelMap model = new ExtendedModelMap();
        try (LogCapture log = LogCapture.forLogger(DocumentInboxController.class)) {
            assertThat(documentInboxController().showIndex(form, signedInUser("991820"), request, response, model))
                    .isEqualTo("error/errorpage");
            assertThat(log.messages()).singleElement().asString()
                    .contains(failure.getClass().getName()).doesNotContain("synthetic");
            assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(model.getAttribute("inboxIndexViewModel")).isNull();
        assertThat(model.getAttribute("categoryData")).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void shouldRenderSeparateCompletenessNotice_whenDocumentRowsAreOmitted(int omitted) {
        String startDate = omitted != 0 ? "2026-01-01" : null;
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(), omitted));

        ExtendedModelMap model = new ExtendedModelMap();
        try (var hrm = mockConstruction(HRMResultsData.class)) {
            assertThat(documentInboxController().showContent(
                    null, null, null, null, null, null, null, null, "documents", startDate, null,
                    signedInUser("991820"), request, response, model)).isEqualTo("oscarMDS/Page");
            InboxPageViewModel page = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(page).isNotNull();
            assertThat(page.inboxDocumentsIncomplete()).isEqualTo(omitted != 0);
            assertThat(page.rows()).isEmpty();
            // An omitted row held a place on this page; a truly empty page ends the inbox.
            assertThat(page.pageFiltered()).isEqualTo(omitted != 0);
            assertThat(page.endOfResults()).isEqualTo(omitted == 0);
        }
    }

    /**
     * Hospital reports are paged by offset. A date bound that moved with the page would shrink the set
     * the offset counts in, and the reports in between would never be shown.
     */
    @ParameterizedTest
    @CsvSource(value = {"NONE,NONE", "2026-03-10,2026-03-10 23:59:59.999"}, nullValues = "NONE")
    void shouldReadHospitalReportsWithinTheDatesAskedFor_onLaterPages(String endDate, String expected) {
        request.setParameter("newestDate", "2026-03-01 09:00:00");
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));

        ExtendedModelMap model = new ExtendedModelMap();
        try (var hrm = mockConstruction(HRMResultsData.class)) {
            assertThat(documentInboxController().showContent(
                    null, null, null, null, null, null, "2", null, "hrms", null, endDate,
                    signedInUser("991820"), request, response, model)).isEqualTo("oscarMDS/Page");

            var newest = ArgumentCaptor.forClass(Date.class);
            verify(hrm.constructed().get(0)).populateHRMdocumentsResultsData(any(), any(), any(), any(), any(), any(),
                    any(), newest.capture(), isNull(), eq(true), eq(1), eq(20));
            assertThat(newest.getValue())
                    .isEqualTo(expected == null ? null : Timestamp.valueOf(expected));
        }
    }

    /** Page.jsp must not report the end of the inbox when this page's rows were only hidden. */
    @Test
    void shouldKeepPaging_whenEveryDocumentOnThePageIsHidden() {
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        var hidden = new LabResultData(LabResultData.DOCUMENT);
        hidden.setSegmentID("77");
        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(hidden), 0));

        ExtendedModelMap model = new ExtendedModelMap();
        try (var hrm = mockConstruction(HRMResultsData.class);
             var access = mockStatic(IncomingDocumentCapacityResponse.class, CALLS_REAL_METHODS)) {
            access.when(() -> IncomingDocumentCapacityResponse
                            .requireStoredDocumentListReadAccess(any(), any(), eq(77)))
                    .thenThrow(new SecurityException("synthetic"));
            assertThat(documentInboxController().showContent(
                    null, null, null, null, null, null, null, null, "documents", null, null,
                    signedInUser("991820"), request, response, model)).isEqualTo("oscarMDS/Page");
            InboxPageViewModel page = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(page).isNotNull();
            assertThat(page.rows()).isEmpty();
            assertThat(page.pageFiltered()).isTrue();
            assertThat(page.endOfResults()).isFalse();
        }
    }

    /** Reports of a patient this user may not open take places on the database page too. */
    @Test
    void shouldKeepPaging_whenEveryHospitalReportOnThePageIsHidden() {
        LoggedInInfo user = signedInUser("991820");
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(HRMDocumentDao.class, mock(HRMDocumentDao.class));
        registerMock(InboxDateSearchTypeResolver.class, mock(InboxDateSearchTypeResolver.class));
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(77);
        HRMDocumentToDemographic patient = new HRMDocumentToDemographic();
        patient.setHrmDocumentId(77);
        patient.setDemographicNo(500);
        var routes = mock(HRMDocumentToProviderDao.class);
        var patientLinks = mock(HRMDocumentToDemographicDao.class);
        registerMock(HRMDocumentToProviderDao.class, routes);
        registerMock(HRMDocumentToDemographicDao.class, patientLinks);
        when(patientLinks.findByHrmDocumentIds(Set.of(77))).thenReturn(List.of(patient));
        when(routes.findForInbox(any(), any(), any(), any(), any(), any(), any(), eq(true), eq(0), eq(20), any(), any()))
                .thenReturn(List.of(route));

        assertThat(contentPage(user, null, null, "hrms")).satisfies(page -> {
            assertThat(page.rows()).isEmpty();
            assertThat(page.pageFiltered()).isTrue();
            assertThat(page.endOfResults()).isFalse();
        });

        assertThat(contentPage(user, null, "2", "hrms")).as("the page beyond the last report").satisfies(page -> {
            assertThat(page.pageFiltered()).isFalse();
            assertThat(page.endOfResults()).isTrue();
        });
    }

    /** "-1" asks for the inboxes of all providers, but is also stored as the provider of an unclaimed report. */
    @ParameterizedTest
    @CsvSource({"-1,1", "991821,1", "991822,0"})
    void shouldListAReportRoutedToANamedProvider_whenAllProvidersAreSearched(String searched, int listed) {
        LoggedInInfo user = signedInUser("991820");
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(HRMDocumentToDemographicDao.class, mock(HRMDocumentToDemographicDao.class));
        registerMock(InboxDateSearchTypeResolver.class, mock(InboxDateSearchTypeResolver.class));
        HRMDocument report = new HRMDocument();
        report.setId(77);
        var reports = mock(HRMDocumentDao.class);
        lenient().when(reports.findByIds(List.of(77))).thenReturn(List.of(report));
        registerMock(HRMDocumentDao.class, reports);
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(77);
        route.setProviderNo("991821");
        var routes = mock(HRMDocumentToProviderDao.class);
        when(routes.findForInbox(any(), any(), any(), any(), any(), any(), any(), eq(true), eq(0), eq(20), any(), any()))
                .thenAnswer(call -> List.of("%", route.getProviderNo()).contains(call.<String>getArgument(0))
                        ? List.of(route) : List.of());
        registerMock(HRMDocumentToProviderDao.class, routes);

        assertThat(contentPage(user, searched, null, "hrms").rows()).hasSize(listed);
    }

    private InboxPageViewModel contentPage(LoggedInInfo user, String searchProviderNo, String page, String view) {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(documentInboxController().showContent(
                searchProviderNo, null, null, null, null, null, page, null, view, null, null,
                user, request, response, model)).isEqualTo("oscarMDS/Page");
        return (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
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
    void shouldSetInboxPageFiltered_whenLabPageOccupiedYieldsNoRetainedRows() {
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));

        ArrayList<LabResultData> occupiedButSkipped = new ArrayList<>();
        occupiedButSkipped.add(null);
        ExtendedModelMap model = new ExtendedModelMap();
        try (var commonLabs = mockConstruction(CommonLabResultData.class,
                (mockLabs, ctx) -> when(mockLabs.populateLabResultsData(any(), any(), any(), any(), any(), any(),
                        any(), eq(true), eq(0), eq(20), eq(false), isNull(), isNull(), isNull()))
                        .thenReturn(occupiedButSkipped))) {
            assertThat(documentInboxController().showContent(
                    null, null, null, null, null, null, null, null, "labs", null, null,
                    signedInUser("991820"), request, response, model)).isEqualTo("oscarMDS/Page");
            InboxPageViewModel page = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(page).isNotNull();
            assertThat(page.rows()).isEmpty();
            assertThat(page.pageFiltered()).isTrue();
            assertThat(page.endOfResults()).isFalse();
        }
    }

    /** Documents ask for {@code _edoc} and laboratory reports for {@code _lab}, so each keeps its own rows. */
    @ParameterizedTest
    @CsvSource({"all,true,DOC HL7", "all,false,DOC", "labs,true,HL7", "labs,false,''"})
    void shouldListLaboratoryReports_onlyWithTheLabRight(String view, boolean labRead, String listed) {
        lenient().when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_lab"), eq("r"), isNull()))
                .thenReturn(labRead);
        var document = inboxRow("DOC", "77");
        var report = inboxRow("HL7", "78");
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        lenient().when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                anyBoolean(), isNull(), nullable(Date.class), nullable(Date.class), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(document), 0));
        ExtendedModelMap model = new ExtendedModelMap();
        try (var hrm = mockConstruction(HRMResultsData.class);
             var labs = mockConstruction(CommonLabResultData.class,
                     withSettings().defaultAnswer(call -> "populateLabResultsData".equals(call.getMethod().getName())
                             ? new ArrayList<>(List.of(report)) : RETURNS_DEFAULTS.answer(call)));
             var access = mockStatic(IncomingDocumentCapacityResponse.class, CALLS_REAL_METHODS)) {
            access.when(() -> IncomingDocumentCapacityResponse
                    .requireStoredDocumentListReadAccess(any(), any(), eq(77))).thenAnswer(call -> null);

            assertThat(documentInboxController().showContent(
                    null, null, null, null, null, null, null, null, view, null, null,
                    signedInUser("991820"), request, response, model)).isEqualTo("oscarMDS/Page");

            InboxPageViewModel page = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(page).isNotNull();
            assertThat(page.rows())
                    .extracting(row -> row.labType())
                    .containsExactlyInAnyOrder(listed.isEmpty() ? new String[0] : listed.split(" "));
            assertThat(page.pageFiltered()).isFalse();
            assertThat(labs.constructed()).hasSize(labRead ? 1 : 0);
        }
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

    private static LabResultData inboxRow(String type, String segmentId) {
        var row = mock(LabResultData.class);
        row.labType = type;
        lenient().when(row.getLabType()).thenReturn(type);
        lenient().when(row.getSegmentID()).thenReturn(segmentId);
        lenient().when(row.hasPreloadedAckCount()).thenReturn(true);
        lenient().when(row.hasPreloadedMultipleAckCount()).thenReturn(true);
        return row;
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
