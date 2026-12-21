/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.json;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionException;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService.TransitionResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * {@code POST /schedule/workspace/status} (#7452) refuses every other method before any work, needs
 * a session and {@code _appointment w}, checks its fields, maps each refusal of the transition
 * service to a fixed status and token, and answers only with Jackson-written, uncached JSON.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceStatusAction")
class ScheduleWorkspaceStatusActionUnitTest {

    private SecurityInfoManager security;
    private AppointmentStatusTransitionService transitions;
    private ScheduleWorkspaceStatusAction action;
    private LoggedInInfo info;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> context;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        transitions = mock(AppointmentStatusTransitionService.class);
        action = new ScheduleWorkspaceStatusAction(security, transitions);
        info = loggedIn(SELF);
        response = new MockHttpServletResponse();
        use(post());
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

    private MockHttpServletRequest post() {
        MockHttpServletRequest post = ScheduleWorkspaceFixtures.request("POST", info);
        post.setParameter("appointmentNo", "42");
        post.setParameter("providerNo", SELF);
        post.setParameter("currentStatus", "t");
        post.setParameter("nextStatus", "T");
        return post;
    }

    private void refuseWith(RuntimeException failure) {
        grant(security, "_appointment", "w");
        when(transitions.transition(anyInt(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(failure);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("any method but POST is 405 with Allow: POST before any collaborator is touched")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        MockHttpServletRequest other = post();
        other.setMethod(method);
        use(other);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, transitions);
    }

    @Test
    @DisplayName("a POST without a session is a security failure")
    void shouldThrow_whenNoSession() {
        MockHttpServletRequest anonymous = ScheduleWorkspaceFixtures.request("POST", null);
        use(anonymous);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class).hasMessage("missing session");
        verifyNoInteractions(security, transitions);
    }

    @Test
    @DisplayName("a POST without _appointment write names the object in the paren form")
    void shouldThrow_whenAppointmentWriteMissing() {
        grant(security, "_appointment", "r");

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(transitions);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource(nullValues = "null", value = {
            "appointmentNo,null", "appointmentNo,0", "appointmentNo,FAKE", "appointmentNo,12345678901",
            "appointmentNo,9999999999", "providerNo,null", "providerNo,'999998 '", "providerNo,'<b>'",
            "currentStatus,null", "nextStatus,null", "nextStatus,1", "nextStatus,TTT", "nextStatus,''"})
    @DisplayName("a malformed field is 400 badRequest and the transition is never tried")
    void shouldAnswerBadRequest_forMalformedField(String name, String value) throws Exception {
        grant(security, "_appointment", "w");
        if (value == null) {
            request.removeParameter(name);
        } else {
            request.setParameter(name, value);
        }

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json(response)).isEqualTo(Map.of("error", "badRequest"));
        verifyNoInteractions(transitions);
    }

    @Test
    @DisplayName("a transition answers 200 with the stored provider and status, never cached or sniffed")
    void shouldAnswerStoredStatus_whenTransitionSucceeds() throws Exception {
        grant(security, "_appointment", "w");
        when(transitions.transition(42, SELF, "t", "T", SELF, info)).thenReturn(new TransitionResult(SELF, "T"));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("providerNo", SELF, "status", "T"));
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(transitions).transition(42, SELF, "t", "T", SELF, info);
    }

    @Test
    @DisplayName("a refusal of the caller's access to the patient is 403 forbidden")
    void shouldAnswerForbidden_whenSecurityException() throws Exception {
        refuseWith(new SecurityException("FAKE internal detail"));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
        assertThat(response.getContentAsString()).doesNotContain("FAKE internal detail");
    }

    @Test
    @DisplayName("a JAX-RS forbidden from the patient access check is 403 forbidden too")
    void shouldAnswerForbidden_whenForbiddenException() throws Exception {
        refuseWith(new jakarta.ws.rs.ForbiddenException());

        action.execute();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(json(response)).isEqualTo(Map.of("error", "forbidden"));
    }

    @ParameterizedTest(name = "{0} -> {1} {2}")
    @CsvSource({"APPOINTMENT_NOT_FOUND,404,notFound", "STALE_STATUS,409,stale", "PROVIDER_MISMATCH,409,stale",
            "INVALID_TRANSITION,422,invalidTransition"})
    @DisplayName("each refusal of the transition maps to its status and token, without the service's message")
    void shouldMapRefusal_toStatusAndToken(AppointmentStatusTransitionException.Reason reason, int status,
                                           String token) throws Exception {
        refuseWith(new AppointmentStatusTransitionException(reason, "FAKE message for appointment 42"));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(json(response)).isEqualTo(Map.of("error", token));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }
}
