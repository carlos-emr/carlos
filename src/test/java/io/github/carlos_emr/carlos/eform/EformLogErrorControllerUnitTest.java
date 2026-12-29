/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class EformLogErrorControllerUnitTest extends CarlosUnitTestBase {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRejectNonPost_withoutChangingStability(String method) throws Exception {
        var security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        var request = new MockHttpServletRequest(method, "/eform/logEformError");
        request.setParameter("formId", "42");
        var response = new MockHttpServletResponse();
        try (var utility = mockStatic(EFormUtil.class)) {
            DeclaredMethods.refuse(newController(EformLogErrorController.class), "execute", request, response);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            utility.verifyNoInteractions();
        }
    }

    @Test
    void shouldKeepErrorReportingFunctional_whenPostIsAuthorized() throws Exception {
        var security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(any(), eq("_eform"), eq("r"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/eform/logEformError");
        request.setParameter("formId", "42");
        request.setParameter("error", "Synthetic error");
        try (var utility = mockStatic(EFormUtil.class)) {
            newController(EformLogErrorController.class).execute(/*response:new MockHttpServletResponse()*/ request);
            utility.verify(() -> EFormUtil.logError(42, "Synthetic error"));
        }
    }
}
