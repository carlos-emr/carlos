/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ResourceDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * {@code /schedule/workspace/events} and {@code /poll} (#7452) validate the read first, then write
 * the composed range as uncached, unsniffed JSON (no body for HEAD) and always end Struts processing
 * with {@code NONE}.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceEvents2Action")
class ScheduleWorkspaceEvents2ActionUnitTest {

    private ScheduleWorkspaceRequestValidator validator;
    private ScheduleRangeComposer rangeComposer;
    private ScheduleWorkspaceEvents2Action action;
    private ClinicMessageManager clinicMessages;
    private LoggedInInfo info;
    private ScheduleWorkspaceRequest validated;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> context;

    @BeforeEach
    void setUp() throws Exception {
        validator = mock(ScheduleWorkspaceRequestValidator.class);
        rangeComposer = mock(ScheduleRangeComposer.class);
        ScheduleWorkspaceSettingsLoader settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        when(settingsLoader.savedGroup(SELF)).thenReturn("FAKE Saved");
        clinicMessages = mock(ClinicMessageManager.class);
        action = new ScheduleWorkspaceEvents2Action(validator, rangeComposer, new ScheduleViewContextLoader(settingsLoader),
                new ScheduleClinicMessageLoader(clinicMessages));
        info = loggedIn(SELF);
        validated = ScheduleWorkspaceFixtures.range(info, ScheduleWorkspaceMode.DAY, TODAY, 1);
        response = new MockHttpServletResponse();
        use(ScheduleWorkspaceFixtures.request("GET", info));
        when(validator.validateRange(any(), any())).thenReturn(Optional.of(validated));
        when(rangeComposer.compose(any(), any())).thenReturn(range());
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

    private static ScheduleRangeDto range() {
        return range("none");
    }

    private static ScheduleRangeDto range(String site) {
        return new ScheduleRangeDto("day", "2026-12-21", "2026-12-22", "2026-12-21", "2026-12-21T14:06:00", 15, "08:00:00", "19:00:00",
                true, List.of(new ResourceDto(SELF, "FAKE-First FAKE-Doctor", 0, true, List.of(), List.of())),
                List.of(), List.of(), List.of(), List.of(), new ScheduleRangeDto.SelectionDto(".default", site, null), null,
                List.of("ticklers"));
    }

    @Test
    @DisplayName("a refused read writes nothing more and composes nothing")
    void shouldStop_whenValidatorRefuses() throws Exception {
        when(validator.validateRange(any(), any())).thenReturn(Optional.empty());

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verifyNoInteractions(rangeComposer);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Cache-Control")).isNull();
    }

    @Test
    @DisplayName("a security failure of the validator propagates to the scheduling package's 403")
    void shouldPropagate_whenValidatorThrowsSecurity() throws Exception {
        when(validator.validateRange(any(), any())).thenThrow(new SecurityException("missing session"));

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(rangeComposer);
    }

    @Test
    @DisplayName("a GET writes the range as JSON, never cached or sniffed")
    void shouldWriteRangeJson_forGet() throws Exception {
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        Map<String, Object> body = ScheduleWorkspaceFixtures.json(response);
        assertThat(body).containsEntry("mode", "day").containsEntry("slotMinutes", 15)
                .containsEntry("canEdit", true).containsEntry("warnings", List.of("ticklers"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> resources = (List<Map<String, Object>>) body.get("resources");
        assertThat(resources).singleElement().satisfies(column -> assertThat(column).containsEntry("id", SELF));
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(rangeComposer).compose(validated,
                new ScheduleRangeComposer.ViewContext("/carlos", null, false, null, "FAKE Saved"));
    }

    @Test
    @DisplayName("a HEAD gets the headers and no body")
    void shouldWriteNoBody_forHead() throws Exception {
        use(ScheduleWorkspaceFixtures.request("HEAD", info));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    @DisplayName("every range brings the clinic messages of its site, with the page's dismissal keys")
    void shouldAddClinicMessages_forSiteOfRange() throws Exception {
        SystemMessage message = new SystemMessage();
        message.setMessage("FAKE clinic notice");
        when(rangeComposer.compose(any(), any())).thenReturn(range("FAKE Clinic"));
        when(clinicMessages.getActiveMessagesForSchedule(info, "FAKE Clinic")).thenReturn(List.of(message));

        action.execute();

        assertThat(ScheduleWorkspaceFixtures.json(response).get("clinicMessages")).isEqualTo(Map.of("failed", false,
                "messages", List.of(Map.of("text", "FAKE clinic notice", "dismissKey", ScheduleClinicMessageLoader.dismissKey(
                        SELF, request.getSession().getCreationTime(), message)))));
    }

    @Test
    @DisplayName("a session that ended meanwhile gets the range without messages, and none is started")
    void shouldLeaveOutMessages_whenSessionEnded() throws Exception {
        use(new MockHttpServletRequest("GET", "/carlos/schedule/workspace/events"));

        action.execute();

        assertThat(ScheduleWorkspaceFixtures.json(response)).containsEntry("mode", "day");
        assertThat(request.getSession(false)).isNull();
        verifyNoInteractions(clinicMessages);
    }

    @Test
    @DisplayName("a range without a site asks for every clinic's messages, and one that cannot read them says so")
    void shouldSayMessagesFailed_whenTheyCannotBeRead() throws Exception {
        when(clinicMessages.getActiveMessagesForSchedule(info, null)).thenThrow(new IllegalStateException("FAKE database down"));

        action.execute();

        assertThat(ScheduleWorkspaceFixtures.json(response)).containsEntry("mode", "day")
                .containsEntry("clinicMessages", Map.of("failed", true, "messages", List.of()));
    }

    @Test
    @DisplayName("the range is composed with the session's site, mobile flag and session-only group, not the saved one")
    void shouldComposeWithSessionState_forViewContext() throws Exception {
        request.getSession().setAttribute("site_selected", "FAKE Clinic");
        request.getSession().setAttribute("mobileOptimized", Boolean.TRUE);
        request.getSession().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, "FAKE Group");

        action.execute();

        verify(rangeComposer).compose(validated,
                new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", true, "FAKE Group"));
    }
}
