/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.AccountLockService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("Accounts that are locked after wrong passwords")
class UnLockControllerUnitTest extends CarlosUnitTestBase {
    private static final String PAGE = "/WEB-INF/jsp/admin/unLock.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SecurityDao accounts = mock(SecurityDao.class);
    private final List<String> locks = new ArrayList<>(List.of("denied-one", "denied-two", "permitted", "192.0.2.2"));
    private MockedStatic<IsPropertiesOn> features;
    private MockedConstruction<LoginCheckLogin> loginChecks;
    private PageServletFixture servlet;
    private String previousLoginLock;

    @BeforeEach
    void startServlet() {
        previousLoginLock = CarlosProperties.getInstance().getProperty("login_lock");
        CarlosProperties.getInstance().setProperty("login_lock", "true");
        features = mockStatic(IsPropertiesOn.class);
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        loginChecks = mockConstruction(LoginCheckLogin.class, (check, context) -> {
            when(check.findLockList()).thenAnswer(_ -> new Vector<>(locks));
            when(check.unlock(anyString())).thenAnswer(call -> locks.remove(call.<String>getArgument(0)));
        });
        Security permitted = new Security();
        permitted.setUserName("permitted");
        when(accounts.findByProviderSite("999998")).thenReturn(List.of(permitted));
        servlet = PageServletFixture.with(rights, UnLockController.class,
                () -> new UnLockController(new AccountLockService(rights, accounts)));
    }

    @AfterEach
    void stopServlet() {
        if (previousLoginLock == null) {
            CarlosProperties.getInstance().remove("login_lock");
        } else {
            CarlosProperties.getInstance().setProperty("login_lock", previousLoginLock);
        }
        servlet.close();
        loginChecks.close();
        features.close();
    }

    private void grant(String object, String... levels) {
        for (String level : levels) {
            when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
        }
    }

    private void siteAdministrator() {
        grant("_admin.unlockAccount", "r", "w");
        grant("_site_access_privacy", "r");
    }

    private MockHttpServletRequest show() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/UnLock");
        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);
        return request;
    }

    private MockHttpServletRequest form(String entry) {
        MockHttpServletRequest request = servlet.signedIn("POST", "/admin/UnLockAccount");
        request.setRemoteAddr("192.0.2.1");
        request.setParameter("userName", entry);
        return request;
    }

    private MockHttpServletRequest unlock(String entry) throws Exception {
        MockHttpServletRequest request = form(entry);
        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);
        return request;
    }

    private void refused(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = servlet.send(request);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(loginChecks.constructed()).isEmpty();
        assertThat(locks).containsExactly("denied-one", "denied-two", "permitted", "192.0.2.2");
        logActionMock.verifyNoInteractions();
    }

    private static List<?> listed(MockHttpServletRequest page) {
        return (List<?>) page.getAttribute("lockList");
    }

    private void verifyAudit(String entry) {
        logActionMock.verify(() -> LogAction.addLog("999998", "unlock", "adminUnlock", entry, "192.0.2.1"), times(1));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldListAndUnlockUsernames_withoutSiteAssignmentsAtASingleSiteClinic() throws Exception {
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
        siteAdministrator();
        assertThat(listed(show())).isEqualTo(locks);

        unlock("denied-one");

        assertThat(locks).doesNotContain("denied-one");
        verifyNoInteractions(accounts);
        verifyAudit("denied-one");
    }

    /** The list has the spelling typed at the login form; the security table compares names without letter case. */
    @Test
    void shouldListAndUnlockASiteAccount_whenItsLockNameDiffersInLetterCase() throws Exception {
        siteAdministrator();
        locks.set(locks.indexOf("permitted"), "PERMITTED");
        assertThat(listed(show())).isEqualTo(List.of("PERMITTED"));

        unlock("PERMITTED");

        assertThat(locks).containsExactly("denied-one", "denied-two", "192.0.2.2");
        verifyAudit("PERMITTED");
    }

    @ParameterizedTest
    @CsvSource({"GET,/admin/UnLock", "POST,/admin/UnLockAccount"})
    void shouldRefuseBeforeReadingOrUnlocking_whenAdminPrivilegesAreMissing(String method, String address) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("userName", "permitted");

        refused(request);
        verifyNoInteractions(accounts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.userAdmin", "_admin.unlockAccount"})
    void shouldListAccounts_whenAnExistingAdministrationPrivilegeIsGranted(String privilege) throws Exception {
        grant(privilege, "r");

        MockHttpServletRequest page = show();
        assertThat(listed(page)).isEqualTo(locks);
        assertThat(page.getAttribute("canUnlock")).isEqualTo(false);
        verifyNoInteractions(accounts);
        verify(loginChecks.constructed().get(0), never()).unlock(anyString());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.userAdmin", "_admin.unlockAccount"})
    void shouldAllowUnlockButton_whenCallerHasWritePrivilege(String privilege) throws Exception {
        grant(privilege, "r", "w");

        assertThat(show().getAttribute("canUnlock")).isEqualTo(true);
    }

    @Test
    void shouldFilterEveryDeniedEntry_whenAdjacentAccountsAndAnAddressAreTracked() throws Exception {
        siteAdministrator();

        assertThat(listed(show())).isEqualTo(List.of("permitted"));
        assertThat(locks).containsExactly("denied-one", "denied-two", "permitted", "192.0.2.2");
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"denied-one", "denied-two", "192.0.2.2", "unknown", " "})
    void shouldRejectBeforeUnlockingOrAuditing_whenPostedAccountIsOutsideTheSites(String entry) throws Exception {
        siteAdministrator();

        refused(form(entry));
    }

    @Test
    void shouldUnlockAndAuditOnce_whenAnAllowedRequestIsReplayed() throws Exception {
        siteAdministrator();

        MockHttpServletRequest first = unlock("permitted");
        assertThat(first.getAttribute("result")).isEqualTo("admin.unLock.msgUnlocked");
        assertThat(first.getAttribute("entry")).isEqualTo("permitted");
        assertThat(listed(first)).isEmpty();
        assertThat(locks).containsExactly("denied-one", "denied-two", "192.0.2.2");
        assertThat(unlock("permitted").getAttribute("result")).isEqualTo("admin.unLock.msgNotLocked");
        verifyAudit("permitted");
    }

    @Test
    void shouldPreserveAddressUnlock_whenSitePrivacyIsAbsent() throws Exception {
        grant("_admin", "r", "w");

        unlock("192.0.2.2");

        assertThat(locks).containsExactly("denied-one", "denied-two", "permitted");
        verifyNoInteractions(accounts);
        verifyAudit("192.0.2.2");
    }

    @Test
    void shouldRefusePostUnlock_whenCallerHasReadOnlyPrivilege() throws Exception {
        grant("_admin.unlockAccount", "r");

        refused(form("permitted"));
    }

    @Test
    void shouldAllowPostUnlock_whenCallerHasUserAdminWritePrivilege() throws Exception {
        grant("_admin.userAdmin", "r", "w");

        unlock("permitted");

        assertThat(locks).doesNotContain("permitted");
    }

    @Test
    void shouldLeaveLocksUntouched_whenSiteLookupFails() throws Exception {
        siteAdministrator();
        when(accounts.findByProviderSite("999998")).thenThrow(new IllegalStateException("Owned lookup failure"));

        assertThat(servlet.send(form("permitted")).getStatus()).isEqualTo(500);
        assertThat(loginChecks.constructed()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAvoidUnlocking_whenNothingIsChosen() throws Exception {
        siteAdministrator();

        assertThat(unlock("").getAttribute("result")).isEqualTo("admin.unLock.msgNothingChosen");
        verify(loginChecks.constructed().get(0), never()).unlock(anyString());
        logActionMock.verifyNoInteractions();
    }

    /** Without login_lock=true the entries are client addresses, which no site owns. */
    @Test
    void shouldListEveryAddress_whenSitePrivacyAppliesButLocksAreKeyedByAddress() throws Exception {
        CarlosProperties.getInstance().remove("login_lock");
        siteAdministrator();

        assertThat(listed(show())).isEqualTo(locks);
        verifyNoInteractions(accounts);
    }

    @Test
    void shouldUnlockAndAuditAddress_whenSitePrivacyAppliesButLocksAreKeyedByAddress() throws Exception {
        CarlosProperties.getInstance().remove("login_lock");
        siteAdministrator();

        assertThat(unlock("192.0.2.2").getAttribute("result")).isEqualTo("admin.unLock.msgUnlocked");
        assertThat(locks).containsExactly("denied-one", "denied-two", "permitted");
        verifyNoInteractions(accounts);
        verifyAudit("192.0.2.2");
    }

    @Test
    void shouldKeepFilteringByUsername_whenLoginLockHasSurroundingWhitespace() throws Exception {
        CarlosProperties.getInstance().setProperty("login_lock", " true ");
        siteAdministrator();

        assertThat(listed(show())).isEqualTo(List.of("permitted"));
    }

    @ParameterizedTest
    @CsvSource({"GET,/admin/UnLockAccount", "HEAD,/admin/UnLockAccount", "PUT,/admin/UnLockAccount", "POST,/admin/UnLock"})
    void shouldUnlockNothing_byAnotherMethod(String method, String address) throws Exception {
        siteAdministrator();
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("userName", "permitted");

        assertThat(servlet.send(request).getStatus()).isEqualTo(405);
        assertThat(locks).contains("permitted");
    }
}
