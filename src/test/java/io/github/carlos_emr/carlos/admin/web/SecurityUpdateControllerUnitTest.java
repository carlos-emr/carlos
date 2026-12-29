/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

/**
 * Administration, Security Records, Update Record: the save route with the real
 * {@link SecurityRecordUpdateService} over a mocked DAO. Administrator A's form, opened before
 * administrator B forced a password reset, must not put the reset back (ledger finding 355).
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@DisplayName("SecurityUpdateController")
class SecurityUpdateControllerUnitTest extends CarlosUnitTestBase {

    /** A new password as an administrator would type it; built at run time so no credential-like literal is committed. */
    private static final String TYPED_PASSWORD = "FAKE-" + java.util.UUID.randomUUID();

    private static final String UNCHANGED = SecurityUpdatePasswordValidator.UNCHANGED_PASSWORD;

    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final SecurityManager securityManager = mock(SecurityManager.class);
    private final CarlosMethodSecurity methodSecurity = mock(CarlosMethodSecurity.class);
    private final AccountAccessRevocationService revocationService = mock(AccountAccessRevocationService.class);
    private final UserAdminTargetValidator targetValidator = mock(UserAdminTargetValidator.class);
    private MockedStatic<CurrentRequest> servletActionContext;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private Security login;

    @BeforeEach
    void setUp() {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        when(targetValidator.mayAdministerLogin(any(), any())).thenReturn(true);
        when(targetValidator.mayAdministerProvider(any(), any())).thenReturn(true);
        when(targetValidator.isSuperAdmin(any())).thenReturn(true);
        login = new Security();
        login.setSecurityNo(41);
        login.setUserName("pwlogin");
        login.setProviderNo("700123");
        login.setBExpireset(0);
        login.setDateExpiredate(java.sql.Date.valueOf("2100-01-01"));
        login.setBLocallockset(1);
        login.setBRemotelockset(1);
        login.setForcePasswordReset(Boolean.FALSE);
        login.setUsingMfa(false);
        login.setLastUpdateDate(new Date(1_700_000_000_000L));
        login.setPassword("stored-password-hash");
        login.setPin("stored-pin");
        when(securityDao.findForUpdate(41)).thenReturn(login);
        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenAnswer(invocation -> request);
        servletActionContext.when(CurrentRequest::getResponse).thenAnswer(invocation -> response);
        renderAndPost(SecurityEditVersion.of(login));
    }

    @AfterEach
    void tearDown() {
        servletActionContext.close();
    }

    /** A fresh POST of the edit form as rendered with {@code version}; the expiry flag is ticked. */
    private void renderAndPost(String version) {
        request = new MockHttpServletRequest("POST", "/carlos/admin/SecurityUpdate");
        request.setRemoteAddr("192.0.2.10");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        request.addParameter("security_no", "41");
        request.addParameter("user_name", "pwlogin");
        request.addParameter("password", UNCHANGED);
        request.addParameter("conPassword", UNCHANGED);
        request.addParameter("provider_no", "700123");
        request.addParameter("b_ExpireSet", "1");
        request.addParameter("date_ExpireDate", "2100-01-01");
        request.addParameter("lockFlagsEditable", "1");
        request.addParameter("b_LocalLockSet", "1");
        request.addParameter("b_RemoteLockSet", "1");
        request.addParameter("pin", "****");
        request.addParameter("conPin", "****");
        request.addParameter("forcePasswordReset", "0");
        if (version != null) {
            request.addParameter(SecurityEditVersion.PARAMETER, version);
        }
        response = new MockHttpServletResponse();
    }

    private String execute() throws Exception {
        return new SecurityUpdateController(
                methodSecurity,
                new SecurityRecordUpdateService(securityDao, mock(SecurityArchiveDao.class), securityManager,
                        targetValidator, revocationService),
                targetValidator).execute();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"123", "1234567", "12ab"})
    void shouldRefuseInvalidPinBeforeUpdatingTheLogin(String pin) throws Exception {
        request.setParameter("pin", pin);
        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_PIN_INVALID);
        verifyNoInteractions(securityDao, securityManager);
    }

    @Test
    void shouldRefuseWith409AndWriteNothing_whenAnotherAdministratorSavedAfterTheFormWasOpened() throws Exception {
        String rendered = SecurityEditVersion.of(login);
        // Administrator B forces a password reset and saves (the row lastUpdateDate moves).
        login.setForcePasswordReset(Boolean.TRUE);
        login.setLastUpdateDate(new Date(1_700_000_007_000L));
        // Administrator A, on the page opened before, posts its own change with the old version,
        // a new PIN included.
        renderAndPost(rendered);
        request.setParameter("pin", "4321");
        request.setParameter("conPin", "4321");

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_EDIT_CONFLICT);
        assertThat(request.getAttribute(SecurityUpdateController.CONFLICT_NO_ATTRIBUTE)).isEqualTo("41");
        assertThat(login.isForcePasswordReset()).as("B's Force password reset survives").isTrue();
        assertThat(login.getBExpireset()).as("A's expiry flag is not stored").isZero();
        assertThat(login.getPin()).as("A's PIN is not stored").isEqualTo("stored-pin");
        verify(securityDao, never()).saveEntity(any());
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()), never());
    }

    @Test
    void shouldSaveAndAudit_whenTheFormVersionIsCurrent() throws Exception {
        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_SAVED);
        assertThat(login.getBExpireset()).isEqualTo(1);
        verify(securityDao).saveEntity(login);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, LogConst.CON_SECURITY, "41->pwlogin", "192.0.2.10"));
    }

    @Test
    void shouldSaveAsBefore_whenThePostCarriesNoVersion() throws Exception {
        login.setForcePasswordReset(Boolean.TRUE);
        renderAndPost(null);

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_SAVED);
        assertThat(login.getBExpireset()).isEqualTo(1);
        assertThat(login.isForcePasswordReset()).isFalse();
        verify(securityDao).saveEntity(login);
    }

    @Test
    void shouldReportTheFirstSave_whenTheSameFormIsPostedTwice() throws Exception {
        String rendered = SecurityEditVersion.of(login);
        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        // The second click of the same form: its version predates its own first save.
        renderAndPost(rendered);
        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_SAVED);
        verify(securityDao, times(1)).saveEntity(login);
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()), times(1));
    }

    @Test
    void shouldRefuseBeforeTouchingTheLogin_whenThePasswordIsNotConfirmed() throws Exception {
        request.setParameter("password", TYPED_PASSWORD);
        request.setParameter("conPassword", "different");

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_PASSWORD_INVALID);
        assertThat(request.getAttribute(SecurityUpdateController.PASSWORD_ERROR_ATTRIBUTE)).isEqualTo("admin.securityrecord.msgPasswordNotConfirmed");
        verifyNoInteractions(securityDao, securityManager);
    }

    @Test
    void shouldRefuseBeforeTouchingTheLogin_whenTheUserNameIsInvalid() throws Exception {
        request.setParameter("user_name", "not valid!");

        execute();

        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_USER_NAME_INVALID);
        verifyNoInteractions(securityDao, securityManager);
    }

    @Test
    void shouldReportFailure_whenTheLoginNumberIsMissingOrUnknown() throws Exception {
        request.removeParameter("security_no");
        execute();
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_FAILED);

        renderAndPost(null);
        request.setParameter("security_no", "77");
        execute();
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_FAILED);
        verify(securityDao, never()).saveEntity(any());
        verifyNoInteractions(revocationService);
    }

    @Test
    void shouldRevokeUnderPreviousProvider_whenLoginIsRepointed() throws Exception {
        request.setParameter("provider_no", "700999");

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_SAVED);
        verify(revocationService).revokeAfterAdminEdit(
                any(),
                org.mockito.ArgumentMatchers.eq(41),
                org.mockito.ArgumentMatchers.eq("700123"), org.mockito.ArgumentMatchers.eq("700999"));
    }

    @Test
    void shouldRevokeAccess_whenAdminChangesMfa() throws Exception {
        request.setParameter("enableMfa", "1");

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(revocationService).revokeAfterAdminEdit(
                any(),
                org.mockito.ArgumentMatchers.eq(41),
                org.mockito.ArgumentMatchers.eq("700123"), org.mockito.ArgumentMatchers.eq("700123"));
    }

    @Test
    void shouldReportFailureWithoutSaveAudit_whenGrantDeletionFails() throws Exception {
        request.setParameter("enableMfa", "1");
        org.mockito.Mockito.doThrow(new RuntimeException("FAKE-revocation-failure"))
                .when(revocationService).revokeAfterAdminEdit(any(), any(), any(), any());

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_FAILED);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(any(), any(), any(), any(), any()), never());
    }

    @Test
    void shouldHandleNullExpireSetAndInvalidSecurityNo_whenSaving() throws Exception {
        // A missing provider_no is refused as out of scope before the save (see the
        // target-scope tests below), so only the expiry flag is left absent here.
        request.setParameter("security_no", "not-a-number");
        execute();
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE))
                .isEqualTo(SecurityUpdateController.OUTCOME_FAILED);

        request.setParameter("security_no", "41");
        request.removeParameter("b_ExpireSet");
        request.setParameter("enableMfa", "1");

        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(revocationService).revokeAfterAdminEdit(
                any(),
                org.mockito.ArgumentMatchers.eq(41),
                org.mockito.ArgumentMatchers.eq("700123"), org.mockito.ArgumentMatchers.eq("700123"));
    }

    @Test
    void shouldNotRevokeAccess_whenSavedEditDoesNotChangeAccessAffectingFields() throws Exception {
        // Default fixture only sets future expiry (2100-01-01) with b_ExpireSet=1; login remains live.
        String result = execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verifyNoInteractions(revocationService);
    }

    @Test
    void shouldRejectUpdateWithSecurityException_whenTargetLoginIsOutsideScope() {
        when(targetValidator.mayAdministerLogin(any(), any())).thenReturn(false);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(securityDao, never()).findForUpdate(any());
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldRejectUpdateWithSecurityException_whenSubmittedProviderNoIsOutsideScope() {
        when(targetValidator.mayAdministerLogin(any(), any())).thenReturn(true);
        when(targetValidator.mayAdministerProvider(any(), anyString())).thenReturn(false);
        request.setParameter("provider_no", "999998");

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(securityDao, never()).findForUpdate(any());
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    @DisplayName("should propagate the service's locked scope refusal instead of reporting a failed save")
    void shouldPropagateServiceScopeRefusal_whenNonSuperAdminRepointsLogin() {
        // Both providers pass the action's pre-check; only super admins may re-point a login,
        // which the service decides under the staff-administration lock.
        when(targetValidator.isSuperAdmin(any())).thenReturn(false);
        request.setParameter("provider_no", "700999");

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isNull();
        assertThat(login.getProviderNo()).isEqualTo("700123");
        verify(securityDao, never()).saveEntity(any());
        verifyNoInteractions(revocationService);
    }

    @Test
    void shouldRefuseBeforeReadingTheLogin_whenNoAdministratorIsSignedIn() {
        // Admin write is held through the method check, but there is no signed-in actor whose
        // scope the target could be checked against, so nothing is read or written.
        org.springframework.mock.web.MockHttpSession anonymous = new org.springframework.mock.web.MockHttpSession();
        anonymous.setAttribute("user", "999998");
        request.setSession(anonymous);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verifyNoInteractions(securityDao);
    }

    @Test
    void shouldRefuseTheEdit_whenTheSubmittedProviderNoIsBlank() {
        request.setParameter("provider_no", "   ");

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(targetValidator, never()).mayAdministerProvider(any(), anyString());
        verify(securityDao, never()).findForUpdate(any());
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldClearTheExpiryFlag_whenTheCheckboxIsNotPosted() throws Exception {
        login.setBExpireset(1);
        renderAndPost(SecurityEditVersion.of(login));
        request.removeParameter("b_ExpireSet");

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_SAVED);
        assertThat(login.getBExpireset()).isZero();
        verify(securityDao).saveEntity(login);
    }

    @Test
    void shouldReportFailureWithoutReadingAnyLogin_whenSecurityNoIsMissing() throws Exception {
        request.removeParameter("security_no");

        assertThat(execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdateController.OUTCOME_FAILED);
        verify(targetValidator, never()).mayAdministerLogin(any(), any());
        verifyNoInteractions(securityDao);
    }

    @Test
    void shouldAcceptExpireFlagAndRejectNullProviderNo_whenUpdatingLogin() throws Exception {
        io.github.carlos_emr.carlos.utility.LoggedInInfo authenticatedNonSuper =
                mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        request.getSession().setAttribute(
                io.github.carlos_emr.carlos.utility.LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY",
                authenticatedNonSuper);
        when(targetValidator.isSuperAdmin(authenticatedNonSuper)).thenReturn(false);
        when(targetValidator.mayAdministerLogin(authenticatedNonSuper, 41)).thenReturn(true);
        when(targetValidator.mayAdministerProvider(authenticatedNonSuper, "700123")).thenReturn(true);

        request.setParameter("b_ExpireSet", "1");
        request.setParameter("date_ExpireDate", "2027-01-01");
        when(securityDao.findForUpdate(41)).thenReturn(login);

        assertThat(execute()).isEqualTo("success");
        assertThat(login.getBExpireset()).isEqualTo(1);

        // Authenticated non-super-admin omitting provider_no must be refused because Security.providerNo is immutable
        request.removeParameter("provider_no");
        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        // Valid 10-digit security_no is parsed and checked; overflowing / non-digit values report failure
        request.setParameter("provider_no", "700123");
        request.setParameter("security_no", "1234567890");
        when(targetValidator.mayAdministerLogin(authenticatedNonSuper, 1234567890)).thenReturn(false);
        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        for (String badSecurityNo : java.util.List.of(" ", "abc", "0", "99999999999")) {
            request.setParameter("security_no", badSecurityNo);
            execute();
            assertThat(request.getAttribute(SecurityUpdateController.OUTCOME_ATTRIBUTE))
                    .isEqualTo(SecurityUpdateController.OUTCOME_FAILED);
        }
    }
}
