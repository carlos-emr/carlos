/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService.SchedulePageConfig;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SchedulePageScriptService}.
 */
@Tag("unit")
@Tag("provider")
@DisplayName("SchedulePageScriptService")
class SchedulePageScriptServiceUnitTest {

    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final SchedulePageScriptService service = new SchedulePageScriptService(userPropertyDao);

    @Test
    void shouldResolveNavigationModeAndExpiryMessage_fromUserPropertiesAndSession() {
        UserProperty tabProp = new UserProperty();
        tabProp.setValue("yes");
        when(userPropertyDao.getProp("999998", UserProperty.ENCOUNTER_OPEN_IN_TAB)).thenReturn(tabProp);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/ViewSchedulePageJs");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute("expired_days", " 5 ");

        SchedulePageConfig config = service.buildConfig(request, signedIn("999998"), Locale.ENGLISH);

        assertThat(config.contextPath()).isEqualTo("/carlos");
        assertThat(config.scheduleNavigationMode()).isEqualTo(UserProperty.SCHEDULE_NAVIGATION_MODE_TAB);
        assertThat(config.openEncounterInTab()).isTrue();
        assertThat(config.expiredDays()).isEqualTo("5");
        assertThat(config.accountExpiringWithDaysMsg()).contains("5");
        assertThat(config.onUnbilledConfirmMessage()).isNotBlank();
        assertThat(config.statusUpdateErrorMessage()).isNotBlank();
    }

    @Test
    void shouldEscapeAngleBracketsAndPrependConfig_whenRenderingScriptPayload() throws Exception {
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getResourceAsStream(SchedulePageScriptService.SCRIPT_RESOURCE_PATH))
                .thenReturn(new ByteArrayInputStream("function refresh() {}\n".getBytes(StandardCharsets.UTF_8)));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/provider/ViewSchedulePageJs");
        request.setContextPath("/<fake>");

        String payload = new String(
                service.render(servletContext, request, signedIn("999998"), Locale.ENGLISH),
                StandardCharsets.UTF_8);

        assertThat(payload)
                .startsWith("window.carlosSchedulePageConfig = ")
                .contains("\\u003cfake>")
                .doesNotContain("<fake>")
                .endsWith("function refresh() {}\n");
    }

    private static LoggedInInfo signedIn(String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }
}
