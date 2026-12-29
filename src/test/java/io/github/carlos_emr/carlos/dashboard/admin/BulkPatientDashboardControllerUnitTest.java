/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.dashboard.admin;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.dashboard.handler.DiseaseRegistryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExcludeDemographicHandler;
import io.github.carlos_emr.carlos.dashboard.handler.DemographicPatientStatusRosterStatusHandler;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import java.util.List;
import io.github.carlos_emr.carlos.dashboard.handler.MessageHandler;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Exercises request dispatch and the real method guards without constructing unrelated handlers.
 * @since 2026-10-05
 */
@Tag("unit")
class BulkPatientDashboardControllerUnitTest extends CarlosUnitTestBase {
    private BulkPatientDashboardController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo user;
    private DiseaseRegistryHandler registry;
    private MessageHandler messages;
    private ExcludeDemographicHandler exclusions;
    private DemographicPatientStatusRosterStatusHandler statuses;
    private DashboardManager dashboards;

    @BeforeEach
    void prepare() {
        // Mockito initializes both handlers' static DAOs even when their constructors are bypassed.
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(DemographicExtDao.class);
        // CALLS_REAL_METHODS runs the real action while avoiding handler constructors with static DAOs.
        action = mock(BulkPatientDashboardController.class, CALLS_REAL_METHODS);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4245");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), anyString(), anyString(), isNull())).thenReturn(true);
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(anyInt())).thenReturn(true);
        when(snapshot.hasPrivilege(anyString(), anyString(), anyString())).thenReturn(true);
        when(security.readOnlySnapshot(eq(user), any())).thenReturn(snapshot);
        registry = mock(DiseaseRegistryHandler.class);
        // Mockito defaults boxed Integer returns to zero; the real skip result is null.
        when(registry.addToDiseaseRegistry(anyInt(), anyString(), anyString())).thenReturn(null);
        messages = mock(MessageHandler.class);
        exclusions = mock(ExcludeDemographicHandler.class);
        statuses = mock(DemographicPatientStatusRosterStatusHandler.class);
        Provider provider = mock(Provider.class);
        when(provider.getFormattedName()).thenReturn("Fixture provider");
        when(provider.getProviderNo()).thenReturn("4245");
        when(user.getLoggedInProvider()).thenReturn(provider);
        ReflectionTestUtils.setField(action, "excludeDemographicHandler", exclusions);
        ReflectionTestUtils.setField(action, "demographicPatientStatusRosterStatusHandler", statuses);
        ReflectionTestUtils.setField(action, "securityInfoManager", security);
        dashboards = mock(DashboardManager.class);
        ReflectionTestUtils.setField(action, "dashboardManager", dashboards);
        ReflectionTestUtils.setField(action, "diseaseRegistryHandler", registry);
        ReflectionTestUtils.setField(action, "messageHandler", messages);
        request.setParameter("patientIds", "101,102");
        request.setParameter("dxUpdateICD9Code", "250");
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldRejectGet_beforeDispatchCanMutatePatients(String method) {
        request.setMethod("GET");
        request.setParameter("method", method);
        assertThat(action.execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(registry, messages);
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldRejectGet_onDirectMutationEntryPoints(String method) throws Exception {
        request.setMethod("GET");
        assertThat(PageRequests.call(action, method, request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(registry, messages);
    }

    @ParameterizedTest
    @ValueSource(strings = {"post", "PoSt", "PO\u017fT", "PUT", "DELETE"})
    void shouldRejectOtherMethodTokens_withoutMutatingPatients(String httpMethod) {
        request.setMethod(httpMethod);
        request.setParameter("method", "addToDiseaseRegistry");
        assertThat(action.execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(registry, messages);
    }

    @Test
    void shouldPreserveGet_forTheReadOnlyCodeDescription() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "getICD9Description");
        when(registry.getDescription("250")).thenReturn("Diabetes");
        assertThat(action.execute(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"icd9code\":\"250\"", "\"description\":\"Diabetes\"");
        verify(registry).getDescription("250");
        verifyNoInteractions(messages);
    }

    @Test
    void shouldRegisterOnlySelectedPatients_whenPostIsAuthorized() {
        request.setMethod("POST");
        request.setParameter("method", "addToDiseaseRegistry");
        assertThat(action.execute(request, response)).isNull();
        verify(registry).addToDiseaseRegistry(101, "250", "4245");
        verify(registry).addToDiseaseRegistry(102, "250", "4245");
        verifyNoMoreInteractions(registry);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldRetainWritePermissionChecks_forPost(String method) {
        request.setMethod("POST");
        request.setParameter("method", method);
        when(security.hasPrivilege(eq(user), anyString(), anyString(), isNull())).thenReturn(false);
        assertThat(action.execute(request, response)).isEqualTo("unauthorized");
        verifyNoInteractions(registry, messages);
    }
    @Test
    void shouldAuditAndNotifyOnlyInsertedPatients_whenAnActiveDiagnosisIsSkipped() {
        request.setMethod("POST");
        when(registry.addToDiseaseRegistry(101, "250", "4245")).thenReturn(501);
        assertThat(action.addToDiseaseRegistry(request, response)).isNull();
        logActionMock.verify(() -> LogAction.addLog("4245", LogConst.ADD, "DX", "501", request.getRemoteAddr(), "101"));
        logActionMock.verifyNoMoreInteractions();
        verify(messages).notifyProvider(anyString(), argThat(text -> text.contains("[101]") && !text.contains("102")), eq("4245"), isNull());
    }

    @Test
    void shouldNotAuditOrNotify_whenAllDiagnosesAlreadyExist() {
        request.setMethod("POST");
        assertThat(action.addToDiseaseRegistry(request, response)).isNull();
        logActionMock.verifyNoInteractions();
        verifyNoInteractions(messages);
    }

    @Test
    void shouldNotifyOnlyNewExclusions_whenSomePatientsAreAlreadyExcluded() {
        request.setMethod("POST");
        request.setParameter("indicatorId", "42");
        when(exclusions.getDrilldownIdentifier(42)).thenReturn("owned-indicator");
        when(exclusions.excludeDemoIds(List.of(101, 102), "owned-indicator")).thenReturn(List.of(101));
        assertThat(action.excludePatients(request, response)).isNull();
        verify(messages).notifyProvider(anyString(), argThat(text -> text.contains("[101]") && !text.contains("102")), eq("4245"), isNull());
    }

    @Test
    void shouldNotNotify_whenNoNewExclusionWasInserted() {
        request.setMethod("POST");
        request.setParameter("indicatorId", "42");
        when(exclusions.getDrilldownIdentifier(42)).thenReturn("owned-indicator");
        when(exclusions.excludeDemoIds(List.of(101, 102), "owned-indicator")).thenReturn(List.of());
        assertThat(action.excludePatients(request, response)).isNull();
        verify(exclusions).excludeDemoIds(List.of(101, 102), "owned-indicator");
        verifyNoInteractions(messages);
    }

    @Test
    void shouldReportPartialInactiveFailure_andAuditOnlySuccessfulUpdates() {
        request.setMethod("POST");
        when(statuses.setPatientStatusInactive("101")).thenReturn(true);
        when(statuses.setPatientStatusInactive("102")).thenReturn(false);
        assertThat(action.setPatientsInactive(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        logActionMock.verify(() -> LogAction.addLog("4245", LogConst.UPDATE, LogConst.CON_DEMOGRAPHIC,
                "101", request.getRemoteAddr(), "101", "patient_status: IN"));
        logActionMock.verifyNoMoreInteractions();
        verify(messages).notifyProvider(anyString(), argThat(text -> text.contains("[101]") && !text.contains("102")), eq("4245"), isNull());
    }

    @Test
    void shouldNotClaimInactiveUpdates_whenEveryUpdateFailed() {
        request.setMethod("POST");
        assertThat(action.setPatientsInactive(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        logActionMock.verifyNoInteractions();
        verifyNoInteractions(messages);
    }

    /**
     * A provider who is no longer active receives no report (#6934). The log counts the providers
     * the report reached; it used to say a notification was sent because one had been asked for.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "excludePatients|Bulk exclusion notification for indicator owned-indicator reached 1 of 2 provider(s)",
            "addToDiseaseRegistry|Bulk disease registry addition notification for ICD9 code 250 reached 1 of 2 provider(s)",
            "setPatientsInactive|Bulk patient status change notification for 1 patient(s) reached 1 of 2 provider(s)"
    })
    void shouldLogOnlyTheProvidersReached_whenTheDashboardsProviderCannotReceiveTheReport(String method, String expected) {
        postBulkChangeOfPatient101(method);
        when(dashboards.getRequestedProviderNo(user)).thenReturn("5000");
        when(messages.notifyProvider(anyString(), anyString(), eq("4245"), isNull())).thenReturn(true);
        when(messages.notifyProvider(anyString(), anyString(), eq("5000"), isNull())).thenReturn(false);

        try (LogCapture logs = LogCapture.forLogger(BulkPatientDashboardController.class)) {
            action.execute(request, response);

            assertThat(logs.messages()).containsExactly(expected);
        }
        verify(messages).notifyProvider(anyString(), anyString(), eq("4245"), isNull());
        verify(messages).notifyProvider(anyString(), anyString(), eq("5000"), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldLogBothProvidersReached_whenTheDashboardsProviderAlsoReceivesTheReport(String method) {
        postBulkChangeOfPatient101(method);
        when(dashboards.getRequestedProviderNo(user)).thenReturn("5000");
        when(messages.notifyProvider(anyString(), anyString(), anyString(), isNull())).thenReturn(true);

        try (LogCapture logs = LogCapture.forLogger(BulkPatientDashboardController.class)) {
            action.execute(request, response);

            assertThat(logs.messages()).singleElement().asString().endsWith(" reached 2 of 2 provider(s)");
        }
        verify(messages).notifyProvider(anyString(), anyString(), eq("4245"), isNull());
        verify(messages).notifyProvider(anyString(), anyString(), eq("5000"), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldReportToTheOperatorOnce_whenTheDashboardIsTheirOwn(String method) {
        postBulkChangeOfPatient101(method);
        when(dashboards.getRequestedProviderNo(user)).thenReturn("4245");
        when(messages.notifyProvider(anyString(), anyString(), eq("4245"), isNull())).thenReturn(true);

        try (LogCapture logs = LogCapture.forLogger(BulkPatientDashboardController.class)) {
            action.execute(request, response);

            assertThat(logs.messages()).singleElement().asString().endsWith(" reached 1 of 1 provider(s)");
        }
        verify(messages, times(1)).notifyProvider(anyString(), anyString(), anyString(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldLogThatNoProviderWasReached_whenNeitherCanReceiveTheReport(String method) {
        postBulkChangeOfPatient101(method);
        when(dashboards.getRequestedProviderNo(user)).thenReturn("5000");

        try (LogCapture logs = LogCapture.forLogger(BulkPatientDashboardController.class)) {
            action.execute(request, response);

            assertThat(logs.messages()).singleElement().asString().endsWith(" reached 0 of 2 provider(s)");
        }
    }

    /** A POST of {@code method} under which only patient 101 is changed: 102 is already done or fails. */
    private void postBulkChangeOfPatient101(String method) {
        request.setMethod("POST");
        request.setParameter("method", method);
        request.setParameter("indicatorId", "42");
        when(exclusions.getDrilldownIdentifier(42)).thenReturn("owned-indicator");
        when(exclusions.excludeDemoIds(List.of(101, 102), "owned-indicator")).thenReturn(List.of(101));
        when(registry.addToDiseaseRegistry(101, "250", "4245")).thenReturn(501);
        when(statuses.setPatientStatusInactive("101")).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"addToDiseaseRegistry", "excludePatients", "setPatientsInactive"})
    void shouldRefuseBulkMutationWithForbidden_whenAnyPatientIsLockedOut(String method) {
        request.setMethod("POST");
        request.setParameter("method", method);
        request.setParameter("indicatorId", "42");
        SecurityInfoManager.PrivilegeSnapshot lockedSnapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(lockedSnapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        when(lockedSnapshot.isAllowedAccessToPatientRecord(102)).thenReturn(false);
        when(lockedSnapshot.hasPrivilege(anyString(), anyString(), anyString())).thenReturn(true);
        when(security.readOnlySnapshot(eq(user), any())).thenReturn(lockedSnapshot);

        assertThat(action.execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(registry, exclusions, statuses, messages);
    }

}
