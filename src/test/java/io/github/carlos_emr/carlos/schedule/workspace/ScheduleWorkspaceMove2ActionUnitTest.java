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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
import org.mockito.MockedStatic;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * {@code POST /schedule/workspace/move} (#7452) refuses every other method before any work, needs a
 * session and {@code _appointment w}, answers the move validator's refusal as it stands, stores an
 * accepted move only through the locked persister, and maps its refusals to fixed tokens.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceMove2Action")
class ScheduleWorkspaceMove2ActionUnitTest {

    private static final ScheduleMoveValidator.Move MOVE = new ScheduleMoveValidator.Move(42, "1766300000000",
            SELF, null, OTHER,
            new ScheduleWallClock.Stored(LocalDate.of(2026, 12, 22), LocalTime.of(10, 30), LocalTime.of(10, 59)),
            Set.of(), Set.of());

    private SecurityInfoManager security;
    private ScheduleMoveValidator validator;
    private ScheduleMovePersister persister;
    private ScheduleWorkspaceMove2Action action;
    private LoggedInInfo info;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> context;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        validator = mock(ScheduleMoveValidator.class);
        persister = mock(ScheduleMovePersister.class);
        action = new ScheduleWorkspaceMove2Action(security, validator, persister,
                new ScheduleViewContextLoader(mock(ScheduleWorkspaceSettingsLoader.class)));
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

    private void failWith(RuntimeException failure) {
        accept();
        when(persister.store(any(), any())).thenThrow(failure);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("any method but POST is 405 with Allow: POST before any collaborator is touched")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        use(ScheduleWorkspaceFixtures.request(method, info));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, validator, persister);
    }

    @Test
    @DisplayName("a POST without a session is a security failure")
    void shouldThrow_whenNoSession() {
        use(ScheduleWorkspaceFixtures.request("POST", null));

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class).hasMessage("missing session");
        verifyNoInteractions(security, validator, persister);
    }

    @Test
    @DisplayName("an ER clerk, who has no schedule view, moves nothing here whatever the role may write")
    void shouldRefuse_forErClerk() {
        grant(security, "_appointment", "w");
        ScheduleWorkspaceFixtures.erClerk(security);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class).hasMessageContaining("er_clerk");
        verifyNoInteractions(validator, persister);
    }

    @Test
    @DisplayName("a POST without _appointment write names the object in the paren form")
    void shouldThrow_whenAppointmentWriteMissing() {
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(validator, persister);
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
        verifyNoInteractions(persister);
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
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("the validator sees the session's site, mobile flag and session-only group")
    void shouldPassSessionViewContext_toValidator() throws Exception {
        accept();
        request.getSession().setAttribute("site_selected", "FAKE Clinic");
        request.getSession().setAttribute("mobileOptimized", "true");
        request.getSession().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, "FAKE Group");
        Appointment saved = stored("v2");
        when(persister.store(any(), any())).thenReturn(new ScheduleMovePersister.Outcome(saved, null, false, null));

        action.execute();

        verify(validator).validate(request, info,
                new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", true, "FAKE Group"));
    }

    @Test
    @DisplayName("an accepted move is stored through the locked persister and answered with the new version")
    void shouldStoreMove_throughPersister() throws Exception {
        accept();
        Appointment saved = stored("1766300099000");
        when(persister.store(info, MOVE)).thenReturn(new ScheduleMovePersister.Outcome(saved, null, false, null));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("appointmentNo", 42, "editVersion", "1766300099000"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(persister).store(info, MOVE);
    }

    @Test
    @DisplayName("a move the database ended as a deadlock victim stored nothing, so it is stored again, once")
    void shouldStoreAgain_whenDatabaseEndsTransaction() throws Exception {
        accept();
        Appointment saved = stored("1766300099000");
        when(persister.store(info, MOVE)).thenThrow(new CannotAcquireLockException("FAKE deadlock"))
                .thenReturn(new ScheduleMovePersister.Outcome(saved, null, false, null));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("appointmentNo", 42, "editVersion", "1766300099000"));
        verify(persister, times(2)).store(info, MOVE);
    }

    @Test
    @DisplayName("a second conflict in a row is not retried and is not answered as a stored move")
    void shouldThrow_whenConflictRepeats() {
        failWith(new CannotAcquireLockException("FAKE deadlock"));

        assertThatThrownBy(() -> action.execute()).isInstanceOf(CannotAcquireLockException.class);
        verify(persister, times(2)).store(info, MOVE);
    }

    @Test
    @DisplayName("any other failure is not retried")
    void shouldNotStoreAgain_forOtherFailures() {
        failWith(new IllegalStateException("FAKE failure"));

        assertThatThrownBy(() -> action.execute()).isInstanceOf(IllegalStateException.class);
        verify(persister).store(info, MOVE);
    }

    @Test
    @DisplayName("an overlap that appeared under the lock is answered 428 with the list to confirm")
    void shouldAnswerConfirmList_whenPersisterAsksAgain() throws Exception {
        accept();
        when(persister.store(info, MOVE)).thenReturn(new ScheduleMovePersister.Outcome(null,
                List.of("confirmBooking", "overlap"), false, null));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(428);
        assertThat(json(response)).isEqualTo(Map.of("error", "confirm",
                "confirm", List.of("confirmBooking", "overlap")));
    }

    @Test
    @DisplayName("a target column no longer on file is answered 403 forbidden")
    void shouldAnswerForbidden_whenPersisterRefusesTarget() throws Exception {
        accept();
        when(persister.store(info, MOVE)).thenReturn(new ScheduleMovePersister.Outcome(null, null, true, null));

        action.execute();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
    }

    @Test
    @DisplayName("a slot whose template rule changed to refuse the date under the lock is answered 422")
    void shouldAnswerRule_whenPersisterRefusesTemplate() throws Exception {
        accept();
        when(persister.store(info, MOVE)).thenReturn(new ScheduleMovePersister.Outcome(null, null, false,
                "templateSameDay"));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(json(response)).isEqualTo(Map.of("error", "templateSameDay"));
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
        failWith(new io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException());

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
