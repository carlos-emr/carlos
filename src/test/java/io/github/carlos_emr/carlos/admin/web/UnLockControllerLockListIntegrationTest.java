/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.AccountLockService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.login.LoginList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Integrates the administrative action with the real application-wide login registry (#5208). */
@Isolated
@Tag("integration")
class UnLockControllerLockListIntegrationTest extends CarlosUnitTestBase {
    private static final String ADDRESS = "192.0.2.208";
    private static final String OTHER_ADDRESS = "192.0.2.209";
    private final Map<String, String> previousProperties = new HashMap<>();

    @BeforeEach
    void configureAddressLocking() {
        CarlosProperties properties = CarlosProperties.getInstance();
        for (String key : new String[]{"login_lock", "login_max_failed_times", "login_max_duration", "login_local_ip"}) {
            previousProperties.put(key, properties.getProperty(key));
        }
        properties.setProperty("login_max_failed_times", "3");
        properties.setProperty("login_max_duration", "10");
        properties.setProperty("login_local_ip", "10.255.");
        removeOwnedEntries();
    }

    @AfterEach
    void restoreState() {
        previousProperties.forEach((key, value) -> {
            if (value == null) CarlosProperties.getInstance().remove(key);
            else CarlosProperties.getInstance().setProperty(key, value);
        });
        removeOwnedEntries();
    }

    private static void removeOwnedEntries() {
        LoginList.getLoginListInstance().remove(ADDRESS);
        LoginList.getLoginListInstance().remove(OTHER_ADDRESS);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"false", " false "})
    void shouldListAndUnlockAnAddress_whenItIsTrackedBeforeLockout(String mode) throws Exception {
        if (mode == null) CarlosProperties.getInstance().remove("login_lock");
        else CarlosProperties.getInstance().setProperty("login_lock", mode);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        SecurityDao accounts = mock(SecurityDao.class);
        when(rights.hasPrivilege(any(), eq("_admin.unlockAccount"), anyString(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_site_access_privacy"), eq("r"), isNull())).thenReturn(true);

        try (PageServletFixture servlet = PageServletFixture.with(rights, UnLockController.class,
                () -> new UnLockController(new AccountLockService(rights, accounts)))) {
            LoginCheckLogin check = new LoginCheckLogin();
            check.updateLoginList(ADDRESS, "issue5208");
            assertThat(check.isBlock(ADDRESS, "issue5208")).isFalse();
            // findLockList includes failed attempts BEFORE the address becomes blocked.
            assertThat(listed(servlet, "GET", "/admin/UnLock")).contains(ADDRESS);

            check.updateLoginList(ADDRESS, "issue5208");
            check.updateLoginList(ADDRESS, "issue5208");
            check.updateLoginList(OTHER_ADDRESS, "issue5208other");
            assertThat(new LoginCheckLogin().isBlock(ADDRESS, "issue5208")).isTrue();
            assertThat(listed(servlet, "GET", "/admin/UnLock")).contains(ADDRESS, OTHER_ADDRESS);

            assertThat(listed(servlet, "POST", "/admin/UnLockAccount")).contains(OTHER_ADDRESS).doesNotContain(ADDRESS);
            assertThat(new LoginCheckLogin().isBlock(ADDRESS, "issue5208")).isFalse();
            assertThat(listed(servlet, "POST", "/admin/UnLockAccount")).contains(OTHER_ADDRESS).doesNotContain(ADDRESS);
            logActionMock.verify(() -> LogAction.addLog("999998", "unlock", "adminUnlock", ADDRESS, ADDRESS));
            logActionMock.verifyNoMoreInteractions();
            verifyNoInteractions(accounts);
        }
    }

    private static List<Object> listed(PageServletFixture servlet, String method, String address) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setRemoteAddr(ADDRESS);
        request.setParameter("userName", ADDRESS);
        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/unLock.jsp");
        return List.copyOf((List<?>) request.getAttribute("lockList"));
    }
}
