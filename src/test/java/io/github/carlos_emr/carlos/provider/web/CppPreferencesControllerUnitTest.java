/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

/** Who may change the summary of the chart, and whose. */
@Tag("unit")
@Tag("provider")
@DisplayName("Preferences for the summary of the chart")
class CppPreferencesControllerUnitTest {
    private final StoredPreferences stored = new StoredPreferences();
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private MockedStatic<LogAction> audit;
    private PageServletFixture pages;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_pref"), anyString(), any())).thenReturn(true);
        audit = mockStatic(LogAction.class);
        pages = PageServletFixture.with(rights, CppPreferencesController.class, 
                () -> new CppPreferencesController(stored.dao, new ProviderSettingsPersister(stored.dao)));
    }

    @AfterEach
    void stopServlet() {
        pages.close();
        audit.close();
    }

    /** The form as the page sends it before anything is changed. */
    private MockHttpServletRequest form(String method, String address) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        new CppPreferencesUIBean(StoredPreferences.PROVIDER, stored.dao).serialize().forEach(request::setParameter);
        return request;
    }

    @ParameterizedTest
    @CsvSource({"GET, /provider/CppPreferences", "POST, /provider/CppPreferencesSave"})
    void shouldRefuse_whenTheUserMayOnlyReadPreferences(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_pref"), eq(SecurityInfoManager.WRITE), any())).thenReturn(false);

        assertThat(pages.send(form(method, address)).getStatus()).isEqualTo(403);

        assertThat(stored.values).isEmpty();
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"GET, /provider/CppPreferences", "POST, /provider/CppPreferencesSave"})
    void shouldRefuse_whenNobodyIsSignedIn(String method, String address) throws Exception {
        MockHttpServletRequest request = pages.request(method, address);
        request.setParameter("cpp.pref.enable", "on");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        assertThat(stored.values).isEmpty();
        audit.verifyNoInteractions();
    }

    @Test
    void shouldRefuseTheOperation_atTheAddressOfThePage() throws Exception {
        MockHttpServletRequest request = form("GET", "/provider/CppPreferences");
        request.setParameter("method", "save");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertThat(stored.values).isEmpty();
        audit.verifyNoInteractions();
    }

    @Test
    void shouldStoreAndRecordTheChoice_ofTheUserAlone() throws Exception {
        MockHttpServletRequest request = form("POST", "/provider/CppPreferencesSave");
        request.setParameter("providerNo", "101");
        request.setParameter("cpp.pref.enable", "on");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/encounter/close.jsp");

        assertThat(stored.values).containsEntry("cpp.pref.enable", "on").containsEntry("cpp.social_hx.position", "R1I1");
        audit.verify(() -> LogAction.addLogSynchronous(
                argThat(user -> user.getLoggedInProviderNo().equals(StoredPreferences.PROVIDER)), eq("SAVE_CUSTOM_CPP"),
                eq(""), isNull(), isNull(), contains("cpp.pref.enable=on")));
    }
}
