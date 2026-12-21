/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.json;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * {@code POST /schedule/workspace/move} (#7452) refuses every other method before any work, needs a
 * session and {@code _appointment w}, answers the move validator's refusal as it stands, stores an
 * accepted move only through the versioned appointment edit, and maps its refusals to fixed tokens.
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceMoveAction")
class ScheduleWorkspaceMoveActionUnitTest {

    private static final ScheduleMoveValidator.Move MOVE = new ScheduleMoveValidator.Move(42, "1766300000000", OTHER,
            new ScheduleWallClock.Stored(LocalDate.of(2026, 12, 22), LocalTime.of(10, 30), LocalTime.of(10, 59)));

    private SecurityInfoManager security;
    private ScheduleMoveValidator validator;
    private ScheduleManager scheduleManager;
    private ScheduleWorkspaceMoveAction action;
    private LoggedInInfo info;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> context;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        validator = mock(ScheduleMoveValidator.class);
        scheduleManager = mock(ScheduleManager.class);
        action = new ScheduleWorkspaceMoveAction(security, validator, scheduleManager);
        info = loggedIn(SELF);
        response = new MockHttpServletResponse();
        use(ScheduleWorkspaceFixtures.request("POST", info));
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private void use(MockHttpServletRequest next) {
        if (context != null) {
            context.close();
        }
        request = next;
        context = mockStatic(ServletActionContext.class);
        context.when(ServletActionContext::getRequest).thenReturn(request);
        context.when(ServletActionContext::getResponse).thenReturn(response);
    }

    private void accept() {
        grant(security, "_appointment", "w");
        when(validator.validate(any(), any(), any())).thenReturn(new ScheduleMoveValidator.Result(MOVE, 200, null,
                null));
    }

    @SuppressWarnings("unchecked")
    private void failWith(RuntimeException failure) {
        accept();
        when(scheduleManager.updateAppointment(any(), anyInt(), anyString(), any(AppointmentUpdateAction.class),
                any(Consumer.class))).thenThrow(failure);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("any method but POST is 405 with Allow: POST before any collaborator is touched")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        use(ScheduleWorkspaceFixtures.request(method, info));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, validator, scheduleManager);
    }

    @Test
    @DisplayName("a POST without a session is a security failure")
    void shouldThrow_whenNoSession() {
        use(ScheduleWorkspaceFixtures.request("POST", null));

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class).hasMessage("missing session");
        verifyNoInteractions(security, validator, scheduleManager);
    }

    @Test
    @DisplayName("a POST without _appointment write names the object in the paren form")
    void shouldThrow_whenAppointmentWriteMissing() {
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(validator, scheduleManager);
    }

    @Test
    @DisplayName("a confirmation refusal is answered with its status, token and the list to confirm")
    void shouldAnswerConfirmList_whenValidatorNeedsConfirmation() throws Exception {
        grant(security, "_appointment", "w");
        when(validator.validate(any(), any(), any())).thenReturn(new ScheduleMoveValidator.Result(null, 428,
                "confirm", List.of("confirmBooking", "overlap")));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(428);
        assertThat(json(response)).isEqualTo(Map.of("error", "confirm",
                "confirm", List.of("confirmBooking", "overlap")));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("a field refusal is answered with only its token")
    void shouldAnswerTokenOnly_whenValidatorRefuses() throws Exception {
        grant(security, "_appointment", "w");
        when(validator.validate(any(), any(), any())).thenReturn(new ScheduleMoveValidator.Result(null, 400,
                "badRequest", null));

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json(response)).isEqualTo(Map.of("error", "badRequest"));
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("the validator sees the session's site, mobile flag and session-only group")
    void shouldPassSessionViewContext_toValidator() throws Exception {
        accept();
        request.getSession().setAttribute("site_selected", "FAKE Clinic");
        request.getSession().setAttribute("mobileOptimized", "true");
        request.getSession().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, "FAKE Group");
        Appointment saved = stored("v2");
        when(scheduleManager.updateAppointment(any(), anyInt(), anyString(), any(AppointmentUpdateAction.class),
                any())).thenReturn(saved);

        action.execute();

        verify(validator).validate(request, info,
                new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", true, "FAKE Group"));
    }

    @Test
    @DisplayName("an accepted move is stored through the versioned edit and answered with the new version")
    @SuppressWarnings("unchecked")
    void shouldStoreMove_throughVersionedEdit() throws Exception {
        accept();
        ArgumentCaptor<Consumer<Appointment>> edit = ArgumentCaptor.forClass(Consumer.class);
        Appointment saved = stored("1766300099000");
        when(scheduleManager.updateAppointment(eq(info), eq(42), eq("1766300000000"),
                eq(AppointmentUpdateAction.UPDATE), edit.capture())).thenReturn(saved);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("appointmentNo", 42, "editVersion", "1766300099000"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        Appointment appointment = new Appointment();
        appointment.setProviderNo(SELF);
        edit.getValue().accept(appointment);
        assertThat(appointment.getProviderNo()).isEqualTo(OTHER);
        assertThat(ScheduleWallClock.localDate(appointment.getAppointmentDate())).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(ScheduleWallClock.localTime(appointment.getStartTime())).isEqualTo(LocalTime.of(10, 30));
        assertThat(ScheduleWallClock.localTime(appointment.getEndTime())).isEqualTo(LocalTime.of(10, 59));
    }

    @Test
    @DisplayName("a refusal of the caller's access to the patient is 403 forbidden")
    void shouldAnswerForbidden_whenSecurityException() throws Exception {
        failWith(new SecurityException("FAKE detail"));

        action.execute();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
    }

    @Test
    @DisplayName("a JAX-RS forbidden is 403 forbidden too")
    void shouldAnswerForbidden_whenForbiddenException() throws Exception {
        failWith(new jakarta.ws.rs.ForbiddenException());

        action.execute();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
    }

    @ParameterizedTest(name = "{0} -> {1} {2}")
    @CsvSource({"NOT_FOUND,404,notFound", "STALE_VERSION,409,stale", "MISSING_VERSION,400,badRequest"})
    @DisplayName("each refusal of the versioned edit maps to its status and token")
    void shouldMapRefusal_toStatusAndToken(AppointmentUpdateException.Reason reason, int status, String token)
            throws Exception {
        failWith(new AppointmentUpdateException(reason));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(json(response)).isEqualTo(Map.of("error", token));
    }

    private static Appointment stored(String version) {
        Appointment appointment = mock(Appointment.class);
        when(appointment.getId()).thenReturn(42);
        when(appointment.getEditVersion()).thenReturn(version);
        return appointment;
    }
}
