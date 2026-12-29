/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Verifies key-creation HTTP method guards across both {@link ViewKeygenCreateKeyController}
 * and {@code createKey.jsp} (#5216).
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class CreateKeyJspGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);

        request = new MockHttpServletRequest("GET", "/carlos/admin/ViewKeygenCreateKey");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(CurrentRequest.class);
        servletContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPostGateRequests_whenServiceNameParamIsPresent(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.setParameter("name", "FAKE-service");

        String result = newController(ViewKeygenCreateKeyController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldEnforcePostBeforeKeyCreationAndDeferHtmlOutput_inCreateKeyJsp() throws Exception {
        Path jspPath = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "admin", "keygen", "createKey.jsp");
        assertThat(jspPath).exists();
        String jsp = Files.readString(jspPath);

        int methodGuardPos = jsp.indexOf("if (name != null && !\"POST\".equals(request.getMethod()))");
        int createKeysPos = jsp.indexOf("KeyPairGen.createKeys");
        int doctypePos = jsp.indexOf("<!DOCTYPE HTML");
        int htmlPos = jsp.indexOf("<html>");

        assertThat(jsp).contains("jakarta.servlet.http.HttpServletResponse");
        assertThat(methodGuardPos).isPositive().isLessThan(createKeysPos);
        int guardEndPos = jsp.indexOf("}", methodGuardPos);
        assertThat(guardEndPos).isGreaterThan(methodGuardPos).isLessThan(createKeysPos);
        String guardBlock = jsp.substring(methodGuardPos, guardEndPos + 1);
        assertThat(guardBlock)
                .contains("response.setHeader(\"Allow\", \"POST\");")
                .contains("response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);");
        assertThat(guardBlock.indexOf("return;"))
                .isGreaterThan(guardBlock.indexOf("sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED)"))
                .isLessThan(guardBlock.length() - 1);
        assertThat(doctypePos).isGreaterThan(jsp.indexOf("output.close()")).isLessThan(htmlPos);
        assertThat(jsp).contains("if (!\"true\".equals(error)) {");
    }
}
