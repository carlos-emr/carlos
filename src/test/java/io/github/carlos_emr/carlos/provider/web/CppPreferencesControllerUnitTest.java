/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class CppPreferencesControllerUnitTest extends CarlosUnitTestBase {
    private static final String OWNER = "999991";
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo login = new LoggedInInfo();
    private UserPropertyDAO properties;
    private SecurityInfoManager security;
    private CppPreferencesController action;

    @BeforeEach
    void openSession() {
        properties = createAndRegisterMock(UserPropertyDAO.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        login.setLoggedInProvider(new Provider(OWNER));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        action = newController(CppPreferencesController.class);
    }

    @Test
    void shouldRefusePreferenceAccess_whenTheProviderLacksWritePermission() {
        request.setParameter("method", "save");
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(properties);
    }

    @Test
    void shouldRefusePreferenceAccess_whenNobodyIsSignedIn() {
        when(security.hasPrivilege(null, "_pref", "w", null)).thenReturn(true);
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, new MockHttpServletRequest()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_pref");
        verifyNoInteractions(security, properties);
    }

    @Test
    void shouldRefusePreferenceAccess_whenTheSessionEndsAfterAuthorization() {
        when(security.hasPrivilege(login, "_pref", "w", null)).thenReturn(true);
        DeclaredRights.check(action, "execute", security, request);
        request.getSession().invalidate();

        assertThatThrownBy(() -> action.execute(request)).isInstanceOf(SecurityException.class);
        assertThat(request.getSession(false)).isNull();
        verifyNoInteractions(properties);
    }

    @Test
    void shouldReadCurrentPreferences_whenOpeningTheForm() throws Exception {
        when(security.hasPrivilege(login, "_pref", "w", null)).thenReturn(true);
        when(properties.getProviderPropertiesAsMap(OWNER)).thenReturn(Map.of(CppPreferencesUIBean.ENABLE, "on"));
        assertThat(action.execute(request)).isEqualTo("form");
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
        assertThat(action.execute(request)).isEqualTo("exit");
        verify(properties).saveProperties(eq(OWNER), argThat(values -> "on".equals(values.get(CppPreferencesUIBean.ENABLE))));
        verify(properties).getProviderPropertiesAsMap(OWNER);
        logActionMock.verify(() -> LogAction.addLogSynchronous(argThat((OscarLog item) ->
                OWNER.equals(item.getProviderNo()) && "SAVE_CUSTOM_CPP".equals(item.getAction()))));
        assertThat(((CppPreferencesUIBean) request.getAttribute("bean")).getEnable()).isEqualTo("on");
    }
}
