/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class BillingSettingsControllerUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private MockedStatic<CurrentRequest> context;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        security = authorizeEndpoint("r", "_admin");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        context = mockStatic(CurrentRequest.class);
        context.when(CurrentRequest::getRequest).thenReturn(request);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldShowSettings_whenReadAccessIsUsedWithoutWriteIntent(String operation) {
        request.setMethod("GET");
        if (operation != null) {
            request.addParameter("dboperation", operation);
        }
        assertThat(newController(BillingSettingsController.class).execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "save", "Delete", "Enregistrer"})
    void shouldRefuseBillingSettingsWrite_whenOnlyReadAccessIsGranted(String operation) {
        request.setMethod("POST");
        request.addParameter("dboperation", operation);

        assertThatThrownBy(newController(BillingSettingsController.class)::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
    }

    @Test
    void shouldAllowBillingSettingsWrite_whenAdminWriteIsGranted() {
        grantEndpointPrivileges(security, "w", "_admin");
        request.setMethod("POST");
        request.addParameter("dboperation", "Save");

        assertThat(newController(BillingSettingsController.class).execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldGuardTheSaveBlockAndButton_inTheBillingSettingsJsp() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/billingSettings.jsp"));
        assertThat(jsp).containsPattern("(?s)objectName=\"_admin\" rights=\"w\">\\s*<% canSaveBillingSettings = true;");
        assertThat(jsp).contains("if (canSaveBillingSettings && \"Save\".equals(request.getParameter(\"dboperation\"))");
        assertThat(jsp).containsPattern("(?s)objectName=\"_admin\" rights=\"w\">\\s*<input[^>]+name=\"saveBillingSettings\"");
        assertThat(jsp).contains("<fieldset <%= canSaveBillingSettings ? \"\" : \"disabled\" %>>");
    }
}
