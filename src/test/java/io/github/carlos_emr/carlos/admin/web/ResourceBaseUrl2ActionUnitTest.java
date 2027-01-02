/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class ResourceBaseUrl2ActionUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldAcceptOnlyHttpLinksOrAnExplicitClear_whenValidatingWebsite() {
        assertThat(ResourceBaseUrl2Action.validWebsite("https://clinic.example/info")).isTrue();
        assertThat(ResourceBaseUrl2Action.validWebsite("http://clinic.example")).isTrue();
        assertThat(ResourceBaseUrl2Action.validWebsite("")).isTrue();
        assertThat(ResourceBaseUrl2Action.validWebsite(null)).isFalse();
        assertThat(ResourceBaseUrl2Action.validWebsite("https://user@clinic.example")).isFalse();
        assertThat(ResourceBaseUrl2Action.validWebsite("file:///example")).isFalse();
        assertThat(ResourceBaseUrl2Action.validWebsite("https://bad host")).isFalse();
        assertThat(ResourceBaseUrl2Action.validWebsite("https://clinic.example/" + "x".repeat(2000))).isFalse();
    }

    @Test
    void shouldRequireUnrestrictedAdminAndPost_whenSavingWebsite() throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var scope = createAndRegisterMock(UserAdminTargetValidator.class);
        var login = new LoggedInInfo();
        var request = new MockHttpServletRequest("GET", "/admin/ResourceBaseUrl");
        var response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        var action = new ResourceBaseUrl2Action(security);
        try (var servlet = mockStatic(ServletActionContext.class); var properties = mockStatic(IsPropertiesOn.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
            assertThat(action.execute()).isEqualTo("success");
            request.setParameter("websiteSave", "Save");
            assertThat(action.execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(405);
            request.setMethod("POST");
            when(scope.isSiteScoped(login)).thenReturn(true);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(scope.isSiteScoped(login)).thenReturn(false);
            request.setParameter("resource_baseurl", "https://clinic.example");
            assertThat(action.execute()).isEqualTo("success");
        }
    }
}
