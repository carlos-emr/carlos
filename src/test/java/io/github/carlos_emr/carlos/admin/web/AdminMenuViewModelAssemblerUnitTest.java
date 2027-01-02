/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AdminMenuViewModelAssembler}.
 */
@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("AdminMenuViewModelAssembler")
@ResourceLock("io.github.carlos_emr.CarlosProperties")
class AdminMenuViewModelAssemblerUnitTest {

    private static final CarlosProperties PROPS = CarlosProperties.getInstance();
    private final Map<String, String> previous = new HashMap<>();
    private SecurityInfoManager rights;
    private ServletContext servletContext;
    private LoggedInInfo user;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        rights = mock(SecurityInfoManager.class);
        servletContext = mock(ServletContext.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        session = new MockHttpSession();
        session.setAttribute("userrole", "admin");
        session.setAttribute("user", "999998");
    }

    @AfterEach
    void tearDown() {
        previous.forEach((key, value) -> {
            if (value == null) {
                PROPS.remove(key);
            } else {
                PROPS.setProperty(key, value);
            }
        });
    }

    private void setProp(String key, String value) {
        previous.putIfAbsent(key, PROPS.getProperty(key));
        if (value == null) {
            PROPS.remove(key);
        } else {
            PROPS.setProperty(key, value);
        }
    }

    @Test
    void shouldExposeLogoutAndRegionFlags_forAdminSession() {
        setProp("billregion", "BC");
        setProp("BC_BILLING_CODE_MANAGEMENT", "yes");
        setProp("OLD_LAB_UPLOAD", "yes");
        setProp("PATHNET_LABS", "no");
        setProp("SERVERLOGGING", "yes");
        setProp("LOGINTEST", "yes");
        when(rights.hasPrivilege(user, "_admin", "r", null)).thenReturn(true);
        when(rights.hasPrivilege(user, "_admin.billing", "w", null)).thenReturn(true);
        when(rights.hasPrivilege(user, "_admin.schedule.curprovider_only", "r", null)).thenReturn(false);

        AdminMenuViewModel model = AdminMenuViewModelAssembler.assemble(rights, user, session, servletContext);

        assertThat(model.showLogout()).isTrue();
        assertThat(model.currentProviderNo()).isEqualTo("999998");
        assertThat(model.bcBilling()).isTrue();
        assertThat(model.onBilling()).isFalse();
        assertThat(model.bcBillingCodeManagement()).isTrue();
        assertThat(model.oldLabUpload()).isTrue();
        assertThat(model.pathnetLabs()).isFalse();
        assertThat(model.serverLogging()).isTrue();
        assertThat(model.loginTest()).isTrue();
        assertThat(model.showFullScheduleManagement()).isTrue();
        assertThat(model.showSecurityLogReport()).isTrue();
        assertThat(model.customAdminScript()).isEmpty();
    }

    @Test
    void shouldHideFullScheduleManagement_whenCurProviderOnlyRightIsHeld() {
        session.setAttribute("userrole", "doctor");
        when(rights.hasPrivilege(user, "_admin.schedule.curprovider_only", "r", null)).thenReturn(true);

        AdminMenuViewModel model = AdminMenuViewModelAssembler.assemble(rights, user, session, servletContext);

        assertThat(model.showLogout()).isFalse();
        assertThat(model.showScheduleManagement()).isTrue();
        assertThat(model.showFullScheduleManagement()).isFalse();
    }

    @Test
    void shouldResolveCustomAdminScript_onlyWhenThemeNameIsSafeAndResourceExists() throws Exception {
        setProp("cme_js", "clinic_theme");
        when(servletContext.getResource("/js/custom/clinic_theme/admin.js"))
                .thenReturn(URI.create("file:///fake/admin.js").toURL());

        assertThat(AdminMenuViewModelAssembler.assemble(rights, user, session, servletContext).customAdminScript())
                .isEqualTo("/js/custom/clinic_theme/admin.js");

        setProp("cme_js", "../escape");
        assertThat(AdminMenuViewModelAssembler.assemble(rights, user, session, servletContext).customAdminScript())
                .isEmpty();
    }

    @Test
    void shouldPreserveSecurityLogReportGate_forOwnerDeferredPolicy() {
        when(rights.hasPrivilege(user, "_admin", "r", null)).thenReturn(false);
        when(rights.hasPrivilege(user, "_admin.securityLogReport", "r", null)).thenReturn(true);

        AdminMenuViewModel model = AdminMenuViewModelAssembler.assemble(rights, user, session, servletContext);

        assertThat(model.showSystemReports()).isFalse();
        assertThat(model.showSecurityLogReport()).isTrue();
    }
}
