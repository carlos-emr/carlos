/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Verifies method refusal before forwarding the repair request to its mutating JSP. */
@Tag("unit")
@Tag("security")
class FixRolesOnNotesControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo user;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        user = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(user, "_admin", "w", null)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS", "post", "PoSt"})
    void shouldRefuseRepair_whenMethodIsNotPost(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("action", "run");
        assertThat(PageRequests.answer(newController(FixRolesOnNotesController.class), "execute", security,
                request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        // GET and HEAD reach the handler, which answers them itself; any other method is refused before it.
        boolean reachesHandler = "GET".equals(method) || "HEAD".equals(method);
        assertThat(response.getHeader("Allow")).isEqualTo(reachesHandler ? "POST" : "GET, HEAD, POST");
        verify(security, times(reachesHandler ? 1 : 0)).hasPrivilege(user, "_admin", "w", null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRenderForm_whenNoRepairRequested(String method) {
        request.setMethod(method);
        assertThat(newController(FixRolesOnNotesController.class).execute(request, response)).isEqualTo("success");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldForwardAuthorizedPost_toRepairView() {
        request.setMethod("POST");
        request.setParameter("action", "run");
        assertThat(newController(FixRolesOnNotesController.class).execute(request, response)).isEqualTo("success");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldKeepAdminWriteRequirement_forRepair(String method) {
        request.setMethod(method);
        request.setParameter("action", "run");
        when(security.hasPrivilege(user, "_admin", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> DeclaredRights.check(newController(FixRolesOnNotesController.class), "execute", security, request)).isInstanceOf(SecurityException.class);
    }
}
