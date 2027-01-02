/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.json;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionException;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService.TransitionResult;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * {@code POST /schedule/workspace/status} (#7452) refuses every other method before any work, needs
 * a session and {@code _appointment w}, checks its fields, holds the change to the provider columns
 * and sites the caller's workspace draws, maps each refusal of the transition service to a fixed
 * status and token, and answers only with Jackson-written, uncached JSON.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceStatusController")
class ScheduleWorkspaceStatusControllerUnitTest {

    /** The version the page drew the appointment at. */
    private static final String VERSION = "1766300000000";

    private SecurityInfoManager security;
    private AppointmentStatusTransitionService transitions;
    private ScheduleWorkspaceSettingsLoader settingsLoader;
    private ScheduleResourceResolver resourceResolver;
    private ScheduleWorkspaceStatusController action;
    private LoggedInInfo info;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        transitions = mock(AppointmentStatusTransitionService.class);
        settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        resourceResolver = mock(ScheduleResourceResolver.class);
        when(settingsLoader.load(SELF)).thenReturn(settings().build());
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(ScheduleSiteScope.SINGLE_SITE);
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), anyString())).thenReturn(true);
        action = new ScheduleWorkspaceStatusController(security, transitions, settingsLoader, resourceResolver,
                new ScheduleViewContextLoader(settingsLoader));
        info = loggedIn(SELF);
        response = new MockHttpServletResponse();
        use(post());
    }

    /** Lets the controller answer the request, as after the check of the right. */
    private void answer() throws Exception {
        PageRequests.call(action, "changeStatus", request, response);
    }

    private void use(MockHttpServletRequest next) {
        request = next;
    }

    private MockHttpServletRequest post() {
        MockHttpServletRequest post = ScheduleWorkspaceFixtures.request("POST", info);
        post.setParameter("appointmentNo", "42");
        post.setParameter("editVersion", VERSION);
        post.setParameter("providerNo", SELF);
        post.setParameter("currentStatus", "t");
        post.setParameter("nextStatus", "T");
        return post;
    }

    private void refuseWith(RuntimeException failure) {
        grant(security, "_appointment", "w");
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenThrow(failure);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("any method but POST is 405 with Allow: POST before any collaborator is touched")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        MockHttpServletRequest other = post();
        other.setMethod(method);
        use(other);

        DeclaredMethods.refuse(action, "changeStatus", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, transitions);
    }

    @Test
    @DisplayName("a POST without a session is a security failure")
    void shouldThrow_whenNoSession() {
        MockHttpServletRequest anonymous = ScheduleWorkspaceFixtures.request("POST", null);
        use(anonymous);

        assertThatThrownBy(() -> DeclaredRights.check(action, "changeStatus", security, request)).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(security, transitions);
    }

    @Test
    @DisplayName("an ER clerk, who has no schedule view, changes no status here whatever the role may write")
    void shouldRefuse_forErClerk() {
        grant(security, "_appointment", "w");
        ScheduleWorkspaceFixtures.erClerk(security);

        assertThatThrownBy(this::answer).isInstanceOf(SecurityException.class).hasMessageContaining("er_clerk");
        verifyNoInteractions(transitions);
    }

    @Test
    @DisplayName("a POST without _appointment write names the object in the paren form")
    void shouldThrow_whenAppointmentWriteMissing() {
        grant(security, "_appointment", "r");

        assertThatThrownBy(() -> DeclaredRights.check(action, "changeStatus", security, request)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(transitions);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource(nullValues = "null", value = {
            "appointmentNo,null", "appointmentNo,0", "appointmentNo,FAKE", "appointmentNo,12345678901",
            "appointmentNo,9999999999", "providerNo,null", "providerNo,'999998 '", "providerNo,'<b>'",
            "currentStatus,null", "currentStatus,''", "currentStatus,1", "currentStatus,FAKE",
            "editVersion,null", "editVersion,''", "editVersion,'<b>'",
            "nextStatus,null", "nextStatus,1", "nextStatus,TTT", "nextStatus,''"})
    @DisplayName("a malformed field is 400 badRequest and the transition is never tried")
    void shouldAnswerBadRequest_forMalformedField(String name, String value) throws Exception {
        grant(security, "_appointment", "w");
        if (value == null) {
            request.removeParameter(name);
        } else {
            request.setParameter(name, value);
        }

        answer();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json(response)).isEqualTo(Map.of("error", "badRequest"));
        verifyNoInteractions(transitions);
    }

    @Test
    @DisplayName("the number of the visit is read like every number of a form")
    void shouldReadTheAppointmentNumber_withLeadingZeros() throws Exception {
        grant(security, "_appointment", "w");
        request.setParameter("appointmentNo", "0042");
        when(transitions.transition(eq(42), eq(SELF), eq("t"), eq("T"), eq(SELF), eq(info), eq(VERSION), any()))
                .thenReturn(new TransitionResult(SELF, "T"));

        answer();

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("a transition answers 200 with the stored provider and status, never cached or sniffed")
    void shouldAnswerStoredStatus_whenTransitionSucceeds() throws Exception {
        grant(security, "_appointment", "w");
        when(transitions.transition(eq(42), eq(SELF), eq("t"), eq("T"), eq(SELF), eq(info), eq(VERSION), any()))
                .thenReturn(new TransitionResult(SELF, "T"));

        answer();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("providerNo", SELF, "status", "T"));
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(transitions).transition(eq(42), eq(SELF), eq("t"), eq("T"), eq(SELF), eq(info), eq(VERSION), any());
    }

    @Test
    @DisplayName("a change the database ended for a colleague's save stored nothing, so it is stored again, once")
    void shouldStoreAgain_whenDatabaseEndsTransaction() throws Exception {
        grant(security, "_appointment", "w");
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenThrow(new CannotAcquireLockException("FAKE record has changed since last read"))
                .thenReturn(new TransitionResult(SELF, "T"));

        answer();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("providerNo", SELF, "status", "T"));
        verify(transitions, times(2)).transition(eq(42), eq(SELF), eq("t"), eq("T"), eq(SELF), eq(info),
                eq(VERSION), any());
    }

    @Test
    @DisplayName("the second try answers what it finds: a status a colleague's save changed is stale")
    void shouldAnswerStale_whenTheOtherSaveChangedTheStatus() throws Exception {
        grant(security, "_appointment", "w");
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenThrow(new CannotAcquireLockException("FAKE record has changed since last read"))
                .thenThrow(new AppointmentStatusTransitionException(
                        AppointmentStatusTransitionException.Reason.STALE_STATUS, "FAKE stale"));

        answer();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(json(response)).isEqualTo(Map.of("error", "stale"));
    }

    @ParameterizedTest(name = "{0} is tried {1} times")
    @CsvSource({"conflict,2", "other,1"})
    @DisplayName("a second conflict in a row, or any other failure, is left to the error page")
    void shouldThrow_whenConflictRepeatsOrFailureIsAnother(String kind, int tries) {
        RuntimeException failure = "conflict".equals(kind) ? new CannotAcquireLockException("FAKE deadlock")
                : new IllegalStateException("FAKE failure");
        refuseWith(failure);

        assertThatThrownBy(this::answer).isSameAs(failure);
        verify(transitions, times(tries)).transition(anyInt(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    @DisplayName("a column the caller may not open is 403 forbidden before the transition is tried")
    void shouldAnswerForbidden_whenColumnIsOutsideTheCallersSchedule() throws Exception {
        grant(security, "_appointment", "w");
        request.setParameter("providerNo", "FAKE-OTHER");
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq("FAKE-OTHER"))).thenReturn(false);

        answer();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
        verifyNoInteractions(transitions);
    }

    @Test
    @DisplayName("the column check uses the session's group, site and mobile flag, as a move's does")
    void shouldCheckColumn_withSessionViewContext() throws Exception {
        grant(security, "_appointment", "w");
        request.getSession().setAttribute("site_selected", "FAKE North");
        request.getSession().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, "FAKE Group");
        request.getSession().setAttribute("mobileOptimized", "true");
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new TransitionResult(SELF, "T"));

        answer();

        assertThat(response.getStatus()).isEqualTo(200);
        verify(resourceResolver).siteScope(info, "FAKE North", false);
        verify(resourceResolver).mayView(eq(info), org.mockito.ArgumentMatchers.argThat(
                chosen -> "FAKE Group".equals(chosen.myGroupNo())), eq(ScheduleSiteScope.SINGLE_SITE),
                eq(true), eq(SELF));
    }

    @Test
    @DisplayName("the locked appointment must be at a site and in a program the view draws")
    @SuppressWarnings("unchecked")
    void shouldHoldLockedAppointment_toSitesTheViewDraws() throws Exception {
        grant(security, "_appointment", "w");
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(new ScheduleSiteScope(true,
                List.of("FAKE North"), null, Map.of(), Map.of(), List.of(), List.of()));
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new TransitionResult(SELF, "T"));

        answer();

        ArgumentCaptor<Predicate<Appointment>> inScope = ArgumentCaptor.forClass(Predicate.class);
        verify(transitions).transition(eq(42), eq(SELF), eq("t"), eq("T"), eq(SELF), eq(info), eq(VERSION),
                inScope.capture());
        assertThat(inScope.getValue().test(at("FAKE North"))).isTrue();
        assertThat(inScope.getValue().test(at("FAKE South"))).isFalse();
        assertThat(inScope.getValue().test(at(null))).isFalse();

        Appointment otherProgram = at("FAKE North");
        otherProgram.setProgramId(7);
        CarlosProperties clinic = mock(CarlosProperties.class);
        when(clinic.isProgramsEnabled()).thenReturn(true);
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(clinic);
            assertThat(inScope.getValue().test(otherProgram)).as("a program the schedule does not draw").isFalse();
            assertThat(inScope.getValue().test(at("FAKE North"))).isTrue();
        }
    }

    @Test
    @DisplayName("the locked appointment's authoritative provider must be viewable, closing cross-provider status probes")
    @SuppressWarnings("unchecked")
    void shouldHoldLockedAppointment_toViewableAuthoritativeProvider() throws Exception {
        grant(security, "_appointment", "w");
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq("FAKE-RESTRICTED"))).thenReturn(false);
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq("FAKE-VIEWABLE"))).thenReturn(true);
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new TransitionResult(SELF, "T"));

        answer();

        ArgumentCaptor<Predicate<Appointment>> inScope = ArgumentCaptor.forClass(Predicate.class);
        verify(transitions).transition(eq(42), eq(SELF), eq("t"), eq("T"), eq(SELF), eq(info), eq(VERSION),
                inScope.capture());
        assertThat(inScope.getValue().test(at(null))).isTrue();
        // Matching the already-checked submitted column performs no second mayView lookup under the row lock.
        verify(resourceResolver, times(1)).mayView(any(), any(), any(), anyBoolean(), eq(SELF));

        Appointment viewable = at(null);
        viewable.setProviderNo("FAKE-VIEWABLE");
        assertThat(inScope.getValue().test(viewable)).isTrue();

        Appointment restricted = at(null);
        restricted.setProviderNo("FAKE-RESTRICTED");
        assertThat(inScope.getValue().test(restricted)).isFalse();

        Appointment providerless = at(null);
        providerless.setProviderNo(null);
        assertThat(inScope.getValue().test(providerless)).isFalse();
    }

    private static Appointment at(String location) {
        Appointment appointment = new Appointment();
        appointment.setId(42);
        appointment.setProviderNo(SELF);
        appointment.setLocation(location);
        return appointment;
    }

    @Test
    @DisplayName("a refusal of the caller's access to the patient is 403 forbidden")
    void shouldAnswerForbidden_whenSecurityException() throws Exception {
        refuseWith(new SecurityException("FAKE internal detail"));

        answer();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
        assertThat(response.getContentAsString()).doesNotContain("FAKE internal detail");
    }

    @Test
    @DisplayName("a JAX-RS forbidden from the patient access check is 403 forbidden too")
    void shouldAnswerForbidden_whenForbiddenException() throws Exception {
        refuseWith(new io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException());

        answer();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
    }

    @ParameterizedTest(name = "{0} -> {1} {2}")
    @CsvSource({"APPOINTMENT_NOT_FOUND,404,notFound", "STALE_STATUS,409,stale", "STALE_VERSION,409,stale",
            "PROVIDER_MISMATCH,409,stale",
            "INVALID_TRANSITION,422,invalidTransition"})
    @DisplayName("each refusal of the transition maps to its status and token, without the service's message")
    void shouldMapRefusal_toStatusAndToken(AppointmentStatusTransitionException.Reason reason, int status,
                                           String token) throws Exception {
        refuseWith(new AppointmentStatusTransitionException(reason, "FAKE message for appointment 42"));

        answer();
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(json(response)).isEqualTo(Map.of("error", token));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }
}
