/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.function.Predicate;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
class PhoneReview2ActionUnitTest {
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PhoneReviewDao dao = mock(PhoneReviewDao.class);
    private final ClinicDAO clinics = mock(ClinicDAO.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/phoneReview");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final PhoneReview2Action action = new PhoneReview2Action(security, dao, clinics);
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LogAction> audit;

    @BeforeEach void open() {
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        audit = mockStatic(LogAction.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        when(security.hasPrivilege(login, "_admin", "r", null)).thenReturn(true);
        when(dao.page(any(), anyBoolean(), anyBoolean(), any(), nullable(String.class))).thenAnswer(call ->
                PhoneReviewViewModel.page(call.getArgument(0), List.of(), false, 42, call.getArgument(1), null));
    }

    @AfterEach void close() {
        audit.close();
        servlet.close();
    }

    @Test void shouldRefuse_withoutAdministratorReadAccess() {
        when(security.hasPrivilege(login, "_admin", "r", null)).thenReturn(false);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(dao, clinics);
        audit.verifyNoInteractions();
    }

    @ParameterizedTest @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldRejectWrongVerb_forMarkSeen(String verb) throws Exception {
        request.setMethod(verb);
        request.setParameter("method", "markSeen");
        request.setParameter("list", "notesMoved");
        action.execute();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
    }

    @Test void shouldRefuseMarkSeen_withoutWriteAccess() {
        request.setMethod("POST");
        request.setParameter("method", "markSeen");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao);
    }

    @Test void shouldLogOnlyThePage_andForbidCaching() throws Exception {
        request.setParameter("list", "notesMoved");
        assertThat(action.execute()).isEqualTo("success");
        audit.verify(() -> LogAction.log("read", "phone review", null, request));
        audit.verifyNoMoreInteractions();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("seenToken")).isNull();
        verify(dao).page(any(), eq(false), eq(false), any(), isNull());
    }

    @Test void shouldEnforcePerChartPermissions() throws Exception {
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "23")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 23)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(login, "_demographic", "r", "25")).thenReturn(true);
        when(dao.page(any(), anyBoolean(), eq(true), any(), isNull())).thenAnswer(call -> {
            Predicate<String> check = call.getArgument(3);
            assertThat(check.test("23")).isTrue();
            assertThat(check.test("24")).isFalse();
            assertThat(check.test("25")).as("chart lock independent of demographic read").isFalse();
            return PhoneReviewViewModel.page(call.getArgument(0), List.of(), false, 0, false, null);
        });
        action.execute();
        verify(security).hasPrivilegeReadOnly(login, "_demographic", "r", "24");
    }

    @Test void shouldUseOnlyTheRenderedListAndServerSideMarker() throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        request.setParameter("list", "notesMoved");
        action.execute();
        String token = (String) request.getAttribute("seenToken");
        assertThat(token).isNotBlank();
        request.setMethod("POST");
        request.setParameter("method", "markSeen");
        request.setParameter("through", "500");
        request.setParameter("seenToken", token);
        action.execute();
        verify(dao).markSeen(ListName.notesMoved, 42);
        assertThat(response.getRedirectedUrl()).endsWith("method=view&list=notesMoved");
    }

    @Test
    void shouldRejectTheMarkerWithoutCreatingASession_whenTheSessionExpires() throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenAnswer(call -> {
            request.getSession().invalidate();
            return true;
        });
        request.setMethod("POST");
        request.setParameter("method", "markSeen");
        request.setParameter("list", "notesMoved");

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getSession(false)).isNull();
        verifyNoInteractions(dao);
    }

    @ParameterizedTest @ValueSource(strings = {"notesMoved", "notesNotKept", "conversion"})
    void shouldRejectUnseenMarkers(String list) throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("method", "markSeen");
        request.setParameter("list", list);
        request.setParameter("through", "99");
        action.execute();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest @ValueSource(strings = {"", "+1", "01", "2.0", "4x", " 8", "2147483648", "-0"})
    void shouldRejectMalformedClinicKeys(String raw) throws Exception {
        request.setParameter("table", "clinic");
        request.setParameter("record", raw);
        action.execute();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(dao, clinics);
    }

    @ParameterizedTest @ValueSource(strings = {"-1", "0", "9", "10"})
    void shouldReturn404ForMissingClinics(String raw) throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        Clinic clinic = new Clinic();
        clinic.setId(9);
        when(clinics.getClinic()).thenReturn(clinic);
        request.setParameter("table", "clinic");
        request.setParameter("record", raw);
        action.execute();
        assertThat(response.getStatus()).isEqualTo(404);
        if (Integer.parseInt(raw) <= 0) verifyNoInteractions(clinics);
    }
}
