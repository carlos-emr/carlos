/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.documentManager.UnavailableHrmAttachmentService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.springframework.mock.web.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class RemoveUnavailableHrmControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private UnavailableHrmAttachmentService service;
    private SecurityInfoManager security;
    private LoggedInInfo actor;
    private MockedStatic<LoggedInInfo> login;

    @BeforeEach void setup() {
        request = new MockHttpServletRequest(); request.setMethod("POST"); request.setParameter("selection", "opaque");
        response = new MockHttpServletResponse(); service = mock(UnavailableHrmAttachmentService.class);
        registerMock(UnavailableHrmAttachmentService.class, service);
        actor = mock(LoggedInInfo.class);
        security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(actor, "_con", "w", (String) null)).thenReturn(true);
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
    }
    @AfterEach void close() { login.close(); }
    @Test void shouldRefuseUnauthorizedRequest_beforeHandlingTheMethod() throws Exception {
        request.setMethod("GET");
        when(security.hasPrivilege(actor, "_con", "w", (String) null)).thenReturn(false);
        PageRequests.answer(newController(RemoveUnavailableHrmController.class), "execute", security, request, response);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(service);
    }
    @Test void shouldRejectGetAndHead_beforeCallingTheService() throws Exception {
        for (String method : new String[]{"GET", "HEAD"}) {
            request.setMethod(method); response = new MockHttpServletResponse();
            DeclaredMethods.refuse(newController(RemoveUnavailableHrmController.class), "execute", request, response);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(service);
    }
    @Test void shouldReturnSuccess_onlyAfterTheServiceCompletes() throws Exception {
        newController(RemoveUnavailableHrmController.class).execute(request, response);
        verify(service).remove(actor, "opaque", null, null);
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }
    @Test void returnsTheRefreshedVersionOnlyWhenTheServiceVerifiedTheForm() throws Exception {
        request.setParameter("consultationVersion", "before");
        when(service.remove(actor, "opaque", null, "before")).thenReturn("after");
        newController(RemoveUnavailableHrmController.class).execute(request, response);
        assertThat(response.getHeader("X-Consultation-Version")).isEqualTo("after");
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }
    @Test void shouldReturnConflict_whenTheSelectionIsExpired() throws Exception {
        doThrow(new IllegalArgumentException()).when(service).remove(actor, "opaque", null, null);
        newController(RemoveUnavailableHrmController.class).execute(request, response);
        assertThat(response.getStatus()).isEqualTo(409);
    }
    @Test void shouldReturnForbidden_whenThePatientIsInaccessible() throws Exception {
        doThrow(new SecurityException()).when(service).remove(actor, "opaque", null, null);
        newController(RemoveUnavailableHrmController.class).execute(request, response);
        assertThat(response.getStatus()).isEqualTo(403);
    }
    @Test void shouldReturnServerError_withoutASuccessBody_whenTheTransactionFails() throws Exception {
        doThrow(new IllegalStateException("synthetic failure")).when(service).remove(actor, "opaque", null, null);
        newController(RemoveUnavailableHrmController.class).execute(request, response);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).doesNotContain("success");
    }
}
