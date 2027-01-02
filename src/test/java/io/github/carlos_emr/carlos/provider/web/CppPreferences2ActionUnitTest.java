/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Map;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
class CppPreferences2ActionUnitTest extends CarlosUnitTestBase {
    private static final String OWNER = "999991";
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo login = new LoggedInInfo();
    private MockedStatic<ServletActionContext> servlet;
    private UserPropertyDAO properties;
    private SecurityInfoManager security;
    private CppPreferences2Action action;

    @BeforeEach
    void openSession() {
        properties = createAndRegisterMock(UserPropertyDAO.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        login.setLoggedInProvider(new Provider(OWNER));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
        action = new CppPreferences2Action();
    }

    @AfterEach
    void closeSession() {
        servlet.close();
    }

    @Test
    void shouldRefusePreferenceAccess_whenTheProviderLacksWritePermission() {
        request.setParameter("method", "save");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(properties);
    }

    @Test
    void shouldLeavePreferencesUnchanged_whenSaveIsRequestedByGet() {
        when(security.hasPrivilege(login, "_pref", "w", null)).thenReturn(true);
        request.setMethod("GET");
        request.setParameter("method", "save");
        assertThat(action.execute()).isEqualTo("none");
        assertThat(ServletActionContext.getResponse().getStatus()).isEqualTo(405);
        assertThat(ServletActionContext.getResponse().getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(properties);
    }

    @Test
    void shouldReadCurrentPreferences_whenOpeningTheForm() throws Exception {
        when(security.hasPrivilege(login, "_pref", "w", null)).thenReturn(true);
        when(properties.getProviderPropertiesAsMap(OWNER)).thenReturn(Map.of(CppPreferencesUIBean.ENABLE, "on"));
        assertThat(action.execute()).isEqualTo("form");
        assertThat(((CppPreferencesUIBean) request.getAttribute("bean")).getEnable()).isEqualTo("on");
        verify(properties).getProviderPropertiesAsMap(OWNER);
    }

    @Test
    void shouldSaveReloadAndAuditTheAuthenticatedProvider_whenSubmittingTheForm() throws Exception {
        when(security.hasPrivilege(login, "_pref", "w", null)).thenReturn(true);
        request.setMethod("POST");
        new CppPreferencesUIBean(OWNER).serialize().forEach((key, value) -> request.setParameter(key, value == null ? "" : value));
        request.setParameter("method", "save");
        request.setParameter("providerNo", "999992");
        request.setParameter(CppPreferencesUIBean.ENABLE, "on");
        when(properties.getProviderPropertiesAsMap(OWNER)).thenReturn(Map.of(CppPreferencesUIBean.ENABLE, "on"));
        assertThat(action.execute()).isEqualTo("exit");
        verify(properties).saveProperties(eq(OWNER), argThat(values -> "on".equals(values.get(CppPreferencesUIBean.ENABLE))));
        verify(properties).getProviderPropertiesAsMap(OWNER);
        logActionMock.verify(() -> LogAction.addLogSynchronous(argThat((OscarLog item) ->
                OWNER.equals(item.getProviderNo()) && "SAVE_CUSTOM_CPP".equals(item.getAction()))));
        assertThat(((CppPreferencesUIBean) request.getAttribute("bean")).getEnable()).isEqualTo("on");
    }
}
