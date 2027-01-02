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
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import org.junit.jupiter.api.parallel.Isolated;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import java.util.TimeZone;
import java.util.Date;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.io.IOException;
import java.util.List;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.core.LogEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/**
 * Unit tests for {@link DmsInboxManage2Action} logout redirect short-circuiting.
 */
@Isolated("Exercises the legacy inbox in a daylight-saving time zone")
@ExtendWith(MockitoExtension.class)
@DisplayName("DmsInboxManage2Action logout redirect")
@Tag("unit")
@Tag("documentManager")
class DmsInboxManage2ActionUnitTest extends CarlosUnitTestBase {
    private void registerDateSearchService() {
        registerMock(io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService.class,
                new io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService(
                    mock(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class)));
    }


    private MockedStatic<ServletActionContext> servletActionContextMock;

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
        registerDateSearchService();
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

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
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, transactions);
        registerMock(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class, new io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService(
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class), mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class), securityInfoManager));
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should reject non-POST addNewQueue with 405 before any privilege check or write")
    void shouldReturn405_whenAddNewQueueIsNotPost(String httpMethod) {
        request.setMethod(httpMethod);
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "Reject Probe");

        String result = new DmsInboxManage2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should deny addNewQueue to a read-only _edoc user and write nothing")
    void shouldThrowSecurityException_whenAddNewQueueWithoutEdocWrite() {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "Read Only Probe");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new DmsInboxManage2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("should answer 400 rather than throw when addNewQueue has a blank or missing name")
    void shouldReturn400_whenAddNewQueueNameBlank(String name) {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", name);
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);

        String result = new DmsInboxManage2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should answer 400 when addNewQueue has no newQueueName parameter")
    void shouldReturn400_whenAddNewQueueNameMissing() {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);

        String result = new DmsInboxManage2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(queueDao, secObjectNameDao);
    }

    @Test
    @DisplayName("should create the queue and its security object on an authorised POST")
    void shouldCreateQueueAndSecObject_whenAddNewQueuePostedWithWrite() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "  Lab Queue  ");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenAnswer(call -> {
            // A second request inserts a later row before the first associates its security object.
            assertThat(queueDao.addNewQueueAndGetId("Other Queue")).isEqualTo(99);
            return 42;
        });
        when(queueDao.addNewQueueAndGetId("Other Queue")).thenReturn(99);

        String result = new DmsInboxManage2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":true}");
        org.mockito.Mockito.verify(secObjectNameDao).saveOrUpdate(org.mockito.ArgumentMatchers.argThat(
                sbn -> "_queue.42".equals(sbn.getObjectname()) && "Lab Queue".equals(sbn.getDescription())));
        verify(queueDao, never()).getLastId();
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should not create a security object when the queue insert fails")
    void shouldNotCreateSecObject_whenQueueInsertFails() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "Dup");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        when(queueDao.addNewQueueAndGetId("Dup")).thenThrow(new jakarta.persistence.PersistenceException("insert failed"));

        new DmsInboxManage2Action().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(secObjectNameDao);
        verify(queueDao, never()).getLastId();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldReportFailure_whenSecurityObjectCannotBeSaved() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "Lab Queue");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenReturn(42);
        doThrow(new IllegalStateException("security insert failed")).when(secObjectNameDao).saveOrUpdate(any());

        new DmsInboxManage2Action().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldNotCreateSecObject_whenQueueHasNoAssignedId() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "Lab Queue");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenReturn(null);

        new DmsInboxManage2Action().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
        verifyNoInteractions(secObjectNameDao);
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldReportFailure_whenQueueTransactionCannotCommit() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "addNewQueue");
        request.setParameter("newQueueName", "Lab Queue");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        when(queueDao.addNewQueueAndGetId("Lab Queue")).thenReturn(42);
        transactions.failCommit = true;

        new DmsInboxManage2Action().execute();

        assertThat(response.getContentAsString()).isEqualTo("{\"addNewQueue\":false}");
    }

    @Test
    @DisplayName("should return NONE when index session is unauthenticated")
    void shouldReturnNone_whenIndexSessionUnauthenticated() {
        DmsInboxManage2Action action = new DmsInboxManage2Action();

        String result = action.prepareForIndexPage();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, queueDao);
    }

    @Test
    @DisplayName("should give the sidebar counts the locked-patient filter before they are counted")
    void shouldFilterSidebarHrmCounts_whenIndexPageIsPrepared() throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo user = mock(LoggedInInfo.class);
        try (MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class);
             org.mockito.MockedConstruction<io.github.carlos_emr.carlos.mds.data.CategoryData> built =
                     mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class)) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);

            String result = new DmsInboxManage2Action().prepareForIndexPage();

            assertThat(result).isEqualTo("dms_index");
            assertThat(built.constructed()).hasSize(1);
            io.github.carlos_emr.carlos.mds.data.CategoryData counts = built.constructed().get(0);
            // The hospital-report rows of the list leave out a patient the user may not open. The
            // sidebar's counts must be given the same rule, and before they are counted.
            org.mockito.InOrder order = inOrder(counts);
            org.mockito.ArgumentCaptor<java.util.function.IntPredicate> filter =
                    org.mockito.ArgumentCaptor.forClass(java.util.function.IntPredicate.class);
            order.verify(counts).setHrmPatientReadable(filter.capture());
            // The list leaves out superseded versions as well, so the counts are told which those are.
            order.verify(counts).setHrmVersions(notNull());
            order.verify(counts).populateCountsAndPatients();
            when(securityInfoManager.isAllowedAccessToPatientRecord(user, 7)).thenReturn(true);
            when(securityInfoManager.hasPrivilegeReadOnly(user, "_demographic", "r", "7")).thenReturn(true);
            when(securityInfoManager.hasPrivilegeReadOnly(user, "_hrm", "r", "7")).thenReturn(false);
            assertThat(filter.getValue().test(7)).isFalse();
            verify(securityInfoManager).hasPrivilegeReadOnly(user, "_hrm", "r", "7");
        }
    }

    @Test
    @DisplayName("should keep no patient's hospital reports in the sidebar when the session has no signed-in user")
    void shouldKeepNoPatientReports_whenSessionHasNoLoggedInInfo() throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        try (MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class);
             org.mockito.MockedConstruction<io.github.carlos_emr.carlos.mds.data.CategoryData> built =
                     mockConstruction(io.github.carlos_emr.carlos.mds.data.CategoryData.class)) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(null);

            String result = new DmsInboxManage2Action().prepareForIndexPage();

            assertThat(result).isEqualTo("dms_index");
            io.github.carlos_emr.carlos.mds.data.CategoryData counts = built.constructed().get(0);
            org.mockito.ArgumentCaptor<java.util.function.IntPredicate> rule =
                    org.mockito.ArgumentCaptor.forClass(java.util.function.IntPredicate.class);
            verify(counts).setHrmPatientReadable(rule.capture());
            verify(counts).populateCountsAndPatients();
            // The rule is set even then, and it denies: the default would have counted every patient.
            assertThat(rule.getValue().test(7)).isFalse();
            verifyNoInteractions(securityInfoManager);
        }
    }

    @Test
    @DisplayName("should return NONE when execute dispatches index with missing user role")
    void shouldReturnNone_whenExecuteDispatchesIndexWithMissingUserRole() {
        request.setParameter("method", "prepareForIndexPage");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(true);
        DmsInboxManage2Action action = new DmsInboxManage2Action();

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, queueDao);
    }

    @Test
    @DisplayName("should return NONE when content session is unauthenticated")
    void shouldReturnNone_whenContentSessionUnauthenticated() {
        DmsInboxManage2Action action = new DmsInboxManage2Action();

        String result = action.prepareForContentPage();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao);
    }

    @Test
    @DisplayName("should return NONE when queue session is unauthenticated")
    void shouldReturnNone_whenQueueSessionUnauthenticated() {
        DmsInboxManage2Action action = new DmsInboxManage2Action();

        String result = action.getDocumentsInQueues();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, queueDao);
    }

    @Test
    @DisplayName("should return NONE when redirect fails")
    void shouldReturnNone_whenRedirectFails() throws Exception {
        HttpServletResponse failingResponse = mock(HttpServletResponse.class);
        doThrow(new IOException("already committed")).when(failingResponse).sendRedirect("/carlos/logoutPage");
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(failingResponse);
        DmsInboxManage2Action action = new DmsInboxManage2Action();

        String result = action.prepareForIndexPage();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verifyNoInteractions(secUserRoleDao, queueDocumentLinkDao, queueDao);
    }

    @ParameterizedTest
    @CsvSource({"startDate,garbage", "endDate,garbage", "startDate,2026-02-30", "endDate,2026-02-30",
            "startDate,2026-01-05abc", "endDate,2026-01-05abc"})
    void shouldReturnErrorForBothFrames_whenDateBoundIsInvalid(String bound, String value) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        request.setParameter(bound, value);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        // An invalid bound is refused before the inbox date preference is read or any count runs.
        var dateSearchTypes = mock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class);
        registerMock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class, dateSearchTypes);
        var counts = mock(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.class, counts);
        var inbox = mock(InboxResultsDao.class);
        registerMock(InboxResultsDao.class, inbox);
        var action = new DmsInboxManage2Action();
        assertThat(action.prepareForIndexPage()).isEqualTo("error");
        assertThat(action.prepareForContentPage()).isEqualTo("error");
        verifyNoInteractions(dateSearchTypes, counts, inbox);
    }

    @ParameterizedTest
    @CsvSource({"2026-03-08,2026-03-09T03:59:59.999Z", "2026-3-8,2026-03-09T03:59:59.999Z",
            "2026-11-01,2026-11-02T04:59:59.999Z",
            "2026-03-10,2026-03-11T03:59:59.999Z"})
    void shouldPassCompleteLocalEndDate_whenDaylightSavingChanges(String selectedDate, String expectedInstant) {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "991820");
            request.setParameter("view", "documents");
            request.setParameter("endDate", selectedDate);
            var inbox = mock(InboxResultsDao.class);
            registerMock(InboxResultsDao.class, inbox);
            registerMock(ProviderLabRoutingDao.class,
                    mock(ProviderLabRoutingDao.class));
            AtomicReference<Date> capturedEnd = new AtomicReference<>();
            RuntimeException queryReached = new RuntimeException("Stop after inspecting the query boundary");
            doAnswer(invocation -> {
                capturedEnd.set(invocation.getArgument(12));
                throw queryReached;
            }).when(inbox).readDocumentResults(anyString(), nullable(String.class),
                    nullable(String.class), nullable(String.class), nullable(String.class), anyString(),
                    eq(true), eq(0), eq(20), eq(false), isNull(), isNull(), any(Date.class), isNull());
            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> new DmsInboxManage2Action().prepareForContentPage()).isSameAs(queryReached);
            assertThat(capturedEnd.get().toInstant()).isEqualTo(Instant.parse(expectedInstant));
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"checked", "data-access", "incomplete"})
    void shouldReturn500WithoutPublishingTotals_whenCountPopulationFails(String kind) throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        var counts = mock(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.class, counts);
        var dateSearchTypes = mock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class);
        registerMock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class, dateSearchTypes);
        when(dateSearchTypes.resolve()).thenReturn(io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType.SERVICE_OBSERVATION);
        Exception failure = switch (kind) {
            case "checked" -> new java.sql.SQLException("synthetic count failure");
            case "data-access" -> new org.springframework.dao.DataAccessResourceFailureException("synthetic count failure");
            default -> new IllegalStateException("synthetic incomplete counts");
        };
        when(counts.count(any(), any(), isNull(), any())).thenThrow(failure);

        try (LogCapture log = LogCapture.forLogger(DmsInboxManage2Action.class)) {
            assertThat(new DmsInboxManage2Action().prepareForIndexPage()).isEqualTo("error");
            assertThat(log.messages()).singleElement().asString()
                    .contains(failure.getClass().getName()).doesNotContain("synthetic");
            assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("categoryData")).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void shouldRenderSeparateCompletenessNotice_whenDocumentRowsAreOmitted(int omitted) throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        request.setParameter("view", "documents");
        if (omitted != 0) request.setParameter("startDate", "2026-01-01");
        var inbox = mock(InboxResultsDao.class);
        registerMock(InboxResultsDao.class, inbox);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        when(inbox.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults(List.of(), omitted));
        try (var hrm = mockConstruction(io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData.class)) {
            assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
            assertThat(request.getAttribute("inboxDocumentsIncomplete")).isEqualTo(omitted != 0);
            assertThat((List<?>) request.getAttribute("labdocs")).isEmpty();
            // An omitted row held a place on this page; a truly empty page ends the inbox.
            assertThat(request.getAttribute("inboxPageFiltered")).isEqualTo(omitted != 0 ? Boolean.TRUE : null);
        }
    }

    /**
     * Hospital reports are paged by offset. A date bound that moved with the page would shrink the set
     * the offset counts in, and the reports in between would never be shown.
     */
    @ParameterizedTest
    @CsvSource(value = {"NONE,NONE", "2026-03-10,2026-03-10 23:59:59.999"}, nullValues = "NONE")
    void shouldReadHospitalReportsWithinTheDatesAskedFor_onLaterPages(String endDate, String expected) throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        request.setParameter("view", "hrms");
        request.setParameter("page", "2");
        request.setParameter("newestDate", "2026-03-01 09:00:00");
        if (endDate != null) request.setParameter("endDate", endDate);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));

        try (var hrm = mockConstruction(io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData.class)) {
            assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");

            var newest = org.mockito.ArgumentCaptor.forClass(Date.class);
            verify(hrm.constructed().get(0)).populateHRMdocumentsResultsData(any(), any(), any(), any(), any(), any(),
                    any(), newest.capture(), isNull(), eq(true), eq(1), eq(20));
            assertThat(newest.getValue())
                    .isEqualTo(expected == null ? null : java.sql.Timestamp.valueOf(expected));
        }
    }

    /** Page.jsp must not report the end of the inbox when this page's rows were only hidden. */
    @Test
    void shouldKeepPaging_whenEveryDocumentOnThePageIsHidden() throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        request.setParameter("view", "documents");
        var inbox = mock(InboxResultsDao.class);
        registerMock(InboxResultsDao.class, inbox);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        var hidden = new io.github.carlos_emr.carlos.lab.ca.on.LabResultData(
                io.github.carlos_emr.carlos.lab.ca.on.LabResultData.DOCUMENT);
        hidden.setSegmentID("77");
        when(inbox.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults(List.of(hidden), 0));
        try (var hrm = mockConstruction(io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData.class);
             var access = mockStatic(io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.class,
                     CALLS_REAL_METHODS)) {
            access.when(() -> io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                            .requireStoredDocumentListReadAccess(any(), any(), eq(77)))
                    .thenThrow(new SecurityException("synthetic"));
            assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
            assertThat((List<?>) request.getAttribute("labdocs")).isEmpty();
            assertThat(request.getAttribute("inboxPageFiltered")).isEqualTo(Boolean.TRUE);
        }
    }

    /** Reports of a patient this user may not open take places on the database page too. */
    @Test
    void shouldKeepPaging_whenEveryHospitalReportOnThePageIsHidden() throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("991820"));
        when(securityInfoManager.hasPrivilegeReadOnly(user, "_hrm", "r", null)).thenReturn(true);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("view", "hrms");
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(HRMDocumentDao.class, mock(HRMDocumentDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class,
                mock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class));
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(77);
        HRMDocumentToDemographic patient = new HRMDocumentToDemographic();
        patient.setHrmDocumentId(77);
        patient.setDemographicNo(500);
        var routes = mock(HRMDocumentToProviderDao.class);
        var patientLinks = mock(HRMDocumentToDemographicDao.class);
        registerMock(HRMDocumentToProviderDao.class, routes);
        registerMock(HRMDocumentToDemographicDao.class, patientLinks);
        when(patientLinks.findByHrmDocumentIds(java.util.Set.of(77))).thenReturn(List.of(patient));
        when(routes.findForInbox(any(), any(), any(), any(), any(), any(), any(), eq(true), eq(0), eq(20), any(), any(), any()))
                .thenReturn(List.of(route));

        assertThat(contentPage()).satisfies(page -> {
            assertThat(page.rows()).isEmpty();
            assertThat(page.pageFiltered()).isTrue();
            assertThat(page.endOfResults()).isFalse();
        });

        request.removeAttribute("inboxPageFiltered");
        request.setParameter("page", "2");
        assertThat(contentPage()).as("the page beyond the last report").satisfies(page -> {
            assertThat(page.pageFiltered()).isFalse();
            assertThat(page.endOfResults()).isTrue();
        });
    }

    /** "-1" asks for the inboxes of all providers, but is also stored as the provider of an unclaimed report. */
    @ParameterizedTest
    @CsvSource({"-1,1", "991821,1", "991822,0"})
    void shouldListAReportRoutedToANamedProvider_whenAllProvidersAreSearched(String searched, int listed) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("991820"));
        when(securityInfoManager.hasPrivilegeReadOnly(user, "_hrm", "r", null)).thenReturn(true);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("view", "hrms");
        request.setParameter("searchProviderNo", searched);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(HRMDocumentToDemographicDao.class, mock(HRMDocumentToDemographicDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class,
                mock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class));
        HRMDocument report = new HRMDocument();
        report.setId(77);
        var reports = mock(HRMDocumentDao.class);
        lenient().when(reports.findByIds(List.of(77))).thenReturn(List.of(report));
        registerMock(HRMDocumentDao.class, reports);
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(77);
        route.setProviderNo("991821");
        var routes = mock(HRMDocumentToProviderDao.class);
        when(routes.findForInbox(any(), any(), any(), any(), any(), any(), any(), eq(true), eq(0), eq(20), any(), any(), any()))
                .thenAnswer(call -> List.of("%", route.getProviderNo()).contains(call.<String>getArgument(0))
                        ? List.of(route) : List.of());
        registerMock(HRMDocumentToProviderDao.class, routes);

        assertThat(contentPage().rows()).hasSize(listed);
    }

    private InboxPageViewModel contentPage() {
        assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
        return (InboxPageViewModel) request.getAttribute("inboxPageViewModel");
    }

    private Document prepareQueueFiling() {
        Provider provider = new Provider(); provider.setProviderNo("991820");
        LoggedInInfo info = new LoggedInInfo(); info.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        request.setMethod("POST"); request.setParameter("docid", "42"); request.setParameter("method", "updateDocStatusInQueue");
        Document document = new Document(42); document.setRestrictToProgram(false); document.setStatus('A');
        lenient().when(documents.find(42)).thenReturn(document);
        lenient().when(documents.findForPageMutation(42)).thenReturn(document);
        lenient().when(securityInfoManager.hasPrivilege(eq(info), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(eq(info), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(eq(info), eq("_edoc"), eq("w"), eq("10"))).thenReturn(true);
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(eq(info), eq(10))).thenReturn(true);
        return document;
    }

    private QueueDocumentLink queue(int key, int queue, String status) {
        QueueDocumentLink link = new QueueDocumentLink(); link.setId(key); link.setDocId(42); link.setQueueId(queue); link.setStatus(status); return link;
    }

    private void fileQueue(boolean dispatch) {
        DmsInboxManage2Action action = new DmsInboxManage2Action();
        if (dispatch) action.execute(); else action.updateDocStatusInQueue();
    }

    private com.fasterxml.jackson.databind.JsonNode json() throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
    }

    private void noQueueMutation() {
        verify(queueDocumentLinkDao, never()).merge(any(QueueDocumentLink.class));
        verify(queueDocumentLinkDao, never()).setStatusInactive(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest @CsvSource({"GET,false", "HEAD,false", "GET,true", "HEAD,true"})
    void queueFilingRequiresPostForDirectAndDispatchedCalls(String verb, boolean dispatch) {
        prepareQueueFiling(); request.setMethod(verb); fileQueue(dispatch);
        assertThat(response.getStatus()).isEqualTo(405); assertThat(response.getHeader("Allow")).isEqualTo("POST");
        noQueueMutation(); verify(documents, never()).findForPageMutation(anyInt());
    }

    @ParameterizedTest @ValueSource(strings = {"", "0", "-1", " 42", "42 ", "2147483648", "x", "42,43"})
    void invalidDocumentIdentityIsRejectedBeforeMutation(String id) throws Exception {
        prepareQueueFiling(); request.setParameter("docid", id); fileQueue(false);
        assertThat(response.getStatus()).isEqualTo(400); assertThat(json().path("accepted").asBoolean()).isFalse(); noQueueMutation();
    }

    @Test void missingOrDuplicateDocumentIdentityIsRejected() {
        prepareQueueFiling(); request.removeParameter("docid"); fileQueue(false);
        assertThat(response.getStatus()).isEqualTo(400); noQueueMutation();
        response.reset(); request.setParameter("docid", new String[]{"42", "43"}); fileQueue(false);
        assertThat(response.getStatus()).isEqualTo(400); noQueueMutation();
    }

    @ParameterizedTest @ValueSource(strings = {"global", "ctl", "routing", "patientWrite", "program"})
    void actualStoredSourceGatesProtectQueueFiling(String denial) throws Exception {
        Document document = prepareQueueFiling();
        switch (denial) {
            case "global" -> when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(false);
            case "ctl", "patientWrite" -> {
                CtlDocument link = new CtlDocument(); link.setId(new CtlDocumentPK("demographic", 10, 42));
                CtlDocument second = new CtlDocument(); second.setId(new CtlDocumentPK("demographic", 20, 42));
                when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(denial.equals("ctl") ? List.of(link, second) : List.of(link));
                if (denial.equals("patientWrite")) when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("10"))).thenReturn(false);
            }
            case "routing" -> {
                PatientLabRouting link = new PatientLabRouting(); link.setDemographicNo(20); link.setLabType("DOC");
                when(patients.findByLabNoAndLabType(42, "DOC")).thenReturn(List.of(link));
            }
            case "program" -> { document.setRestrictToProgram(true); document.setProgramId(17); }
            default -> throw new AssertionError();
        }
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(403); assertThat(json().path("accepted").asBoolean()).isFalse(); noQueueMutation();
    }

    @ParameterizedTest @ValueSource(strings = {"A", "N", ""})
    void visibleSharedQueueDoesNotAuthorizeAnotherAffectedNamedQueue(String hiddenStatus) throws Exception {
        prepareQueueFiling(); QueueDocumentLink shared = queue(1, 1, "A"), denied = queue(2, 7, hiddenStatus);
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared, denied));
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(403); noQueueMutation();
        assertThat(shared.getStatus()).isEqualTo("A"); assertThat(denied.getStatus()).isEqualTo(hiddenStatus);
        assertThat(json().path("accepted").asBoolean()).isFalse();
    }

    @Test void queueFilingReauthorizesAfterWaitingForDocumentLock() {
        Document document = prepareQueueFiling();
        when(documents.findForPageMutation(42)).thenAnswer(call -> { document.setRestrictToProgram(true); document.setProgramId(99); return document; });
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(403); noQueueMutation(); assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test void queueAddedWhileWaitingMustBeAuthorizedBeforeAnyFetchedLinkChanges() {
        prepareQueueFiling(); QueueDocumentLink shared = queue(1, 1, "A"), hidden = queue(2, 9, "N");
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared));
        when(documents.findForPageMutation(42)).thenAnswer(call -> {
            when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared, hidden));
            return documents.find(42);
        });
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(403); noQueueMutation(); assertThat(shared.getStatus()).isEqualTo("A");
    }

    @Test void successMergesOnlyExactFetchedAuthorizedNonInactiveLinks() throws Exception {
        prepareQueueFiling(); QueueDocumentLink shared = queue(1, 1, "A"), named = queue(2, 7, "N"), inactive = queue(3, 9, "I"), unspecified = queue(4, 10, null);
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared, named, inactive, unspecified));
        when(securityInfoManager.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json().path("success").asBoolean()).isTrue(); assertThat(json().path("accepted").asBoolean()).isTrue();
        assertThat(json().path("document").asInt()).isEqualTo(42);
        verify(queueDocumentLinkDao).merge(same(shared)); verify(queueDocumentLinkDao).merge(same(named));
        verify(queueDocumentLinkDao, never()).merge(same(inactive)); verify(queueDocumentLinkDao, never()).merge(same(unspecified));
        verify(queueDocumentLinkDao, never()).setStatusInactive(anyInt());
        assertThat(shared.getStatus()).isEqualTo("I"); assertThat(named.getStatus()).isEqualTo("I");
        assertThat(unspecified.getStatus()).isNull(); assertThat(transactions.commits).isEqualTo(1);
    }

    @Test void alreadyFiledDocumentIsIdempotentButStillNeedsSourceAuthorization() throws Exception {
        prepareQueueFiling(); when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(queue(1, 7, "I")));
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(200); assertThat(json().path("accepted").asBoolean()).isTrue(); noQueueMutation();
        response.reset(); when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(false);
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(403); noQueueMutation();
    }

    @Test void mergeFailureIsVisibleAndConfirmedRollbackIsUnaccepted() throws Exception {
        prepareQueueFiling(); QueueDocumentLink shared = queue(1, 1, "A");
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(shared));
        doThrow(new IllegalStateException("injected merge failure")).when(queueDocumentLinkDao).merge(shared);
        fileQueue(false); assertThat(response.getStatus()).isEqualTo(500); assertThat(json().path("accepted").asBoolean()).isFalse();
        assertThat(transactions.rollbacks).isEqualTo(1); verify(queueDocumentLinkDao, never()).setStatusInactive(anyInt());
    }

    @Test void unknownCommitMustForbidReplay() throws Exception {
        prepareQueueFiling(); when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of(queue(1, 1, "A")));
        transactions.failCommit = true; fileQueue(false);
        assertThat(response.getStatus()).isEqualTo(500); assertThat(json().path("success").asBoolean()).isFalse();
        assertThat(json().path("accepted").asBoolean()).isTrue();
    }

    @Test void failedTransactionAdmissionBeforeCallbackIsKnownUnaccepted() throws Exception {
        prepareQueueFiling(); transactions.failBegin = true; fileQueue(false);
        assertThat(response.getStatus()).isEqualTo(500); assertThat(json().path("accepted").asBoolean()).isFalse(); noQueueMutation();
        verify(documents, never()).findForPageMutation(anyInt());
    }

    @Test
    void shouldUseAuthenticatedQueuePrivileges_whenSearchingAnotherProvidersInbox() throws Exception {
        var privilegeDao = mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class, privilegeDao);
        when(documents.find(10)).thenReturn(new Document());
        when(documents.find(12)).thenReturn(new Document());
        when(documents.find(13)).thenReturn(new Document());
        when(patients.findDocByDemographic(13)).thenReturn(List.of(new PatientLabRouting(13, "DOC", 17)));
        registerMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class, mock(CtlDocumentDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));

        var defaultQueueLink = new QueueDocumentLink();
        defaultQueueLink.setDocId(10);
        defaultQueueLink.setQueueId(io.github.carlos_emr.carlos.commn.model.Queue.DEFAULT_QUEUE_ID);
        var deniedQueueLink = new QueueDocumentLink();
        deniedQueueLink.setDocId(11);
        deniedQueueLink.setQueueId(7);
        var allowedQueueLink = new QueueDocumentLink();
        allowedQueueLink.setDocId(12);
        allowedQueueLink.setQueueId(8);
        var restrictedLink = new QueueDocumentLink();
        restrictedLink.setDocId(13);
        restrictedLink.setQueueId(io.github.carlos_emr.carlos.commn.model.Queue.DEFAULT_QUEUE_ID);
        when(queueDocumentLinkDao.getActiveQueueDocLink())
                .thenReturn(List.of(defaultQueueLink, deniedQueueLink, allowedQueueLink, restrictedLink));
        when(queueDao.getHashMapOfQueues()).thenReturn(new java.util.HashMap<>());

        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        var provider = new Provider();
        provider.setProviderNo("999998");
        var login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        request.setParameter("searchProviderNo", "777777");
        when(securityInfoManager.hasPrivilege(login, "_edoc", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(login, 17)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnly(login, "_edoc", "r", "17")).thenReturn(false);
        when(securityInfoManager.hasPrivilege(login, "_queue.8", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(login, "_queue.7", "r", (String) null)).thenReturn(false);
        DmsInboxManage2Action action = new DmsInboxManage2Action();
        assertThat(action.getDocumentsInQueues()).isEqualTo("document_in_queues");
        verify(securityInfoManager).hasPrivilege(login, "_queue.7", "r", (String) null);
        verify(securityInfoManager).hasPrivilege(login, "_queue.8", "r", (String) null);

        @SuppressWarnings("unchecked")
        var typeDocLab = (java.util.Map<String, List<Integer>>) request.getAttribute("typeDocLab");
        @SuppressWarnings("unchecked")
        var queueDocNos = (java.util.Map<Integer, List<Integer>>) request.getAttribute("queueDocNos");
        assertThat(typeDocLab.get("DOC")).containsExactly(10, 12);
        assertThat(queueDocNos).containsKey(io.github.carlos_emr.carlos.commn.model.Queue.DEFAULT_QUEUE_ID)
                .containsKey(8)
                .doesNotContainKey(7);
    }

    @Test
    void shouldSetInboxPageFiltered_whenLabPageOccupiedYieldsNoRetainedRows() {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "991820");
        request.setParameter("view", "labs");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));

        java.util.ArrayList<io.github.carlos_emr.carlos.lab.ca.on.LabResultData> occupiedButSkipped = new java.util.ArrayList<>();
        occupiedButSkipped.add(null);
        try (var commonLabs = mockConstruction(io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.class,
                (mockLabs, ctx) -> when(mockLabs.populateLabResultsData(any(), any(), any(), any(), any(), any(),
                        any(), eq(true), eq(0), eq(20), eq(false), isNull(), isNull(), isNull()))
                        .thenReturn(occupiedButSkipped))) {
            assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
            assertThat((List<?>) request.getAttribute("labdocs")).isEmpty();
            assertThat(request.getAttribute("inboxPageFiltered")).isEqualTo(Boolean.TRUE);
        }
    }

    /** Documents ask for {@code _edoc} and laboratory reports for {@code _lab}, so each keeps its own rows. */
    @ParameterizedTest
    @CsvSource({"all,true,DOC HL7", "all,false,DOC", "labs,true,HL7", "labs,false,''"})
    void shouldListLaboratoryReports_onlyWithTheLabRight(String view, boolean labRead, String listed) {
        request.getSession().setAttribute("userrole", "receptionist");
        request.getSession().setAttribute("user", "991820");
        request.setParameter("view", view);
        lenient().when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_lab"), eq("r"), isNull()))
                .thenReturn(labRead);
        var document = inboxRow("DOC", "77");
        var report = inboxRow("HL7", "78");
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(InboxResultsDao.class, mock(InboxResultsDao.class, call ->
                "readDocumentResults".equals(call.getMethod().getName())
                        ? new io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults(List.of(document), 0)
                        : RETURNS_DEFAULTS.answer(call)));
        try (var hrm = mockConstruction(io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData.class);
             var labs = mockConstruction(io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.class,
                     withSettings().defaultAnswer(call -> "populateLabResultsData".equals(call.getMethod().getName())
                             ? new java.util.ArrayList<>(List.of(report)) : RETURNS_DEFAULTS.answer(call)));
             var access = mockStatic(io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.class,
                     CALLS_REAL_METHODS)) {
            access.when(() -> io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                    .requireStoredDocumentListReadAccess(any(), any(), eq(77))).thenAnswer(call -> null);

            assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");

            assertThat((List<?>) request.getAttribute("labdocs"))
                    .extracting(row -> ((io.github.carlos_emr.carlos.lab.ca.on.LabResultData) row).labType)
                    .containsExactlyInAnyOrder(listed.isEmpty() ? new String[0] : listed.split(" "));
            assertThat(request.getAttribute("inboxPageFiltered")).isNull();
            assertThat(labs.constructed()).hasSize(labRead ? 1 : 0);
        }
    }

    private static io.github.carlos_emr.carlos.lab.ca.on.LabResultData inboxRow(String type, String segmentId) {
        var row = mock(io.github.carlos_emr.carlos.lab.ca.on.LabResultData.class);
        row.labType = type;
        lenient().when(row.getSegmentID()).thenReturn(segmentId);
        return row;
    }

    private static final class QueueTransactions extends org.springframework.transaction.support.AbstractPlatformTransactionManager {
        int commits, rollbacks; boolean failCommit, failBegin;
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {
            if (failBegin) throw new org.springframework.transaction.CannotCreateTransactionException("Unavailable connection");
        }
        @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
            if (failCommit) throw new org.springframework.transaction.TransactionSystemException("Unconfirmed commit"); commits++;
        }
        @Override protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) { rollbacks++; }
    }
}
