/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.admin.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Verifies method refusal before forwarding the key-matching update to its mutating JSP. */
@Tag("unit")
@Tag("security")
class KeygenUpdateMethodUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo user;
    private MockedStatic<CurrentRequest> servlet;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        user = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(user, "_admin", "w", null)).thenReturn(true);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void closeServlet() {
        if (servlet != null) servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS", "post", "PoSt"})
    void shouldRefuseUpdate_whenMethodIsNotPost(String method) throws Exception {
        request.setMethod(method);
        assertThat(newController(ViewKeygenUpdateMatchingProfessionalSpecialistController.class).execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(security).hasPrivilege(user, "_admin", "w", null);
    }

    @Test
    void shouldForwardAuthorizedPost_toUpdateView() throws Exception {
        request.setMethod("POST");
        assertThat(newController(ViewKeygenUpdateMatchingProfessionalSpecialistController.class).execute()).isEqualTo("success");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldKeepAdminWriteRequirement_forUpdate(String method) throws Exception {
        request.setMethod(method);
        when(security.hasPrivilege(user, "_admin", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> newController(ViewKeygenUpdateMatchingProfessionalSpecialistController.class).execute()).isInstanceOf(SecurityException.class);
    }
}
