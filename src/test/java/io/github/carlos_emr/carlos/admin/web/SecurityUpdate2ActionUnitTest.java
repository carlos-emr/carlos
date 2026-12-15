/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.MfaManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

/**
 * Administration, Security Records, Update Record: the transactional save route over a mocked DAO. Administrator A's form, opened before
 * administrator B forced a password reset, must not put the reset back (ledger finding 355).
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@DisplayName("SecurityUpdate2Action")
class SecurityUpdate2ActionUnitTest extends CarlosUnitTestBase {

    /** A new password as an administrator would type it; built at run time so no credential-like literal is committed. */
    private static final String TYPED_PASSWORD = "FAKE-" + java.util.UUID.randomUUID();

    private static final String UNCHANGED = SecurityUpdatePasswordValidator.UNCHANGED_PASSWORD;

    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final SecurityManager securityManager = mock(SecurityManager.class);
    private final CarlosMethodSecurity methodSecurity = mock(CarlosMethodSecurity.class);
    private final AccountAccessRevocationService revocationService = mock(AccountAccessRevocationService.class);
    private final UserAdminTargetValidator targetValidator = mock(UserAdminTargetValidator.class);
    private final LoggedInInfo administrator = mock(LoggedInInfo.class);
    private MockedStatic<ServletActionContext> servletActionContext;
    private MockedStatic<MfaManager> mfa;
    private MockedStatic<CarlosProperties> configuration;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private Security login;

    @BeforeEach
    void setUp() {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        when(targetValidator.mayAdministerLogin(any(), any())).thenReturn(true);
        when(targetValidator.mayAdministerProvider(any(), any())).thenReturn(true);
        when(targetValidator.isSuperAdmin(any())).thenReturn(true);
        registerMock(SecurityDao.class, securityDao);
        registerMock(SecurityManager.class, securityManager);
        registerMock(PlatformTransactionManager.class, new AbstractPlatformTransactionManager() {
            @Override protected Object doGetTransaction() { return new Object(); }
            @Override protected void doBegin(Object value, TransactionDefinition definition) { }
            @Override protected void doCommit(DefaultTransactionStatus status) { }
            @Override protected void doRollback(DefaultTransactionStatus status) { }
        });
        mfa = mockStatic(MfaManager.class);
        mfa.when(MfaManager::isOscarLegacyPinEnabled).thenReturn(true);
        configuration = mockStatic(CarlosProperties.class);
        configuration.when(CarlosProperties::getInstance).thenReturn(mock(CarlosProperties.class));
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
        servletActionContext = mockStatic(ServletActionContext.class);
        servletActionContext.when(ServletActionContext::getRequest).thenAnswer(invocation -> request);
        servletActionContext.when(ServletActionContext::getResponse).thenAnswer(invocation -> response);
        renderAndPost(SecurityEditVersion.of(login));
    }

    @AfterEach
    void tearDown() {
        servletActionContext.closeOnDemand();
        configuration.closeOnDemand();
        mfa.closeOnDemand();
    }

    /** A fresh POST of the edit form as rendered with {@code version}; the expiry flag is ticked. */
    private void renderAndPost(String version) {
        request = new MockHttpServletRequest("POST", "/carlos/admin/SecurityUpdate");
        request.setRemoteAddr("192.0.2.10");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), administrator);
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
        return new SecurityUpdate2Action(methodSecurity, targetValidator, revocationService).execute();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"123", "1234567", "12ab"})
    void shouldRefuseInvalidPinBeforeUpdatingTheLogin(String pin) throws Exception {
        request.setParameter("pin", pin);
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute(SecurityUpdate2Action.OUTCOME_ATTRIBUTE)).isEqualTo(SecurityUpdate2Action.OUTCOME_PIN_INVALID);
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

        assertThat(result).isEqualTo("conflict");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("securityEditErrorKey")).isEqualTo("admin.securityupdate.msgStale");
        assertThat(((Security) request.getAttribute("securityEditDraft")).getId()).isEqualTo(41);
        assertThat(login.isForcePasswordReset()).as("B's Force password reset survives").isTrue();
        assertThat(login.getBExpireset()).as("A's expiry flag is not stored").isZero();
        assertThat(login.getPin()).as("A's PIN is not stored").isEqualTo("stored-pin");
        verify(securityDao, never()).saveEntity(any());
        logActionMock.verify(() -> LogAction.addLogSynchronous(anyString(), anyString(), anyString(), anyString(), anyString()), never());
    }

    @Test
    void shouldSaveAndAudit_whenTheFormVersionIsCurrent() throws Exception {
        String result = execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute("securityUpdateCommitted")).isEqualTo(true);
        assertThat(login.getBExpireset()).isEqualTo(1);
        verify(securityManager).updateSecurityRecord(any(), org.mockito.ArgumentMatchers.eq(login));
        logActionMock.verify(() -> LogAction.addLogSynchronous("999998", LogConst.UPDATE, LogConst.CON_SECURITY, "41->pwlogin", "192.0.2.10"));
    }

    @Test
    void shouldRefuseWithoutWrites_whenThePostCarriesNoVersion() throws Exception {
        login.setForcePasswordReset(Boolean.TRUE);
        renderAndPost(null);
        assertThat(execute()).isEqualTo("conflict");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(login.getBExpireset()).isZero();
        assertThat(login.isForcePasswordReset()).isTrue();
        verifyNoInteractions(securityManager);
    }

    @Test
    void shouldRefuseTheRepeatedForm_afterItsFirstSave() throws Exception {
        String rendered = SecurityEditVersion.of(login);
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        renderAndPost(rendered);
        assertThat(execute()).isEqualTo("conflict");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(securityManager, times(1)).updateSecurityRecord(any(), org.mockito.ArgumentMatchers.eq(login));
        logActionMock.verify(() -> LogAction.addLogSynchronous(anyString(), anyString(), anyString(), anyString(), anyString()), times(1));
    }

    @Test
    void shouldRefuseBeforeTouchingTheLogin_whenThePasswordIsNotConfirmed() throws Exception {
        request.setParameter("password", TYPED_PASSWORD);
        request.setParameter("conPassword", "different");

        String result = execute();

        assertThat(result).isEqualTo("conflict");
        assertThat(request.getAttribute("securityEditErrorKey")).isEqualTo("admin.securityrecord.msgPasswordNotConfirmed");
        verifyNoInteractions(securityManager);
        verify(securityDao, never()).detach(any());
    }

    @Test
    void shouldRefuseBeforeTouchingTheLogin_whenTheUserNameIsInvalid() throws Exception {
        request.setParameter("user_name", "not valid!");

        execute();

        assertThat(request.getAttribute("securityEditErrorKey")).isEqualTo("admin.securityupdate.msgUserNameInvalid");
        verifyNoInteractions(securityManager);
        verify(securityDao, never()).detach(any());
    }

    @Test
    void shouldReportFailure_whenTheLoginNumberIsMissingOrUnknown() throws Exception {
        request.removeParameter("security_no");
        execute();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        renderAndPost(null);
        request.setParameter("security_no", "77");
        execute();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldRevokeUnderPreviousProvider_whenLoginIsRepointed() throws Exception {
        request.setParameter("provider_no", "700999");

        String result = execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("securityUpdateCommitted")).isEqualTo(true);
        verify(revocationService).revokeAfterAdminEdit(administrator, 41, "700123", "700999");
    }

    @Test
    void shouldRevokeAccess_whenAdminChangesMfa() throws Exception {
        mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
        request.setParameter("enableMfa", "1");

        String result = execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(revocationService).revokeAfterAdminEdit(administrator, 41, "700123", "700123");
    }

    @Test
    void shouldReportFailureWithoutSaveAudit_whenGrantDeletionFails() throws Exception {
        mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
        request.setParameter("enableMfa", "1");
        doThrow(new RuntimeException("FAKE-revocation-failure"))
                .when(revocationService).revokeAfterAdminEdit(any(), any(), any(), any());

        String result = execute();

        assertThat(result).isEqualTo("conflict");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(request.getAttribute("securityEditErrorKey")).isEqualTo("admin.securityupdate.msgUnconfirmed");
        assertThat(request.getAttribute("securityUpdateCommitted")).isNull();
        logActionMock.verify(() -> LogAction.addLogSynchronous(anyString(), anyString(), anyString(), anyString(), anyString()), never());
    }

    @Test
    void shouldNotRevokeAccess_whenSavedEditDoesNotChangeAccessAffectingFields() throws Exception {
        // The default form only ticks the expiry flag with a far-future date; the login stays live.
        String result = execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(revocationService);
    }

    @Test
    void shouldRejectUpdateWithSecurityException_whenTargetLoginIsOutsideScope() {
        when(targetValidator.mayAdministerLogin(any(), any())).thenReturn(false);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(securityDao, never()).findForUpdate(any());
        verifyNoInteractions(securityManager);
    }

    @Test
    void shouldRejectUpdateWithSecurityException_whenSubmittedProviderNoIsOutsideScope() {
        when(targetValidator.mayAdministerProvider(any(), anyString())).thenReturn(false);
        request.setParameter("provider_no", "999998");

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(securityDao, never()).findForUpdate(any());
        verifyNoInteractions(securityManager);
    }

    @Test
    void shouldRefuseUnderTheLock_whenTheStoredOwnerIsOutsideScope() {
        // The login was re-pointed after the unlocked pre-check read it.
        login.setProviderNo("700555");
        when(targetValidator.mayAdministerProvider(administrator, "700555")).thenReturn(false);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(targetValidator).lockForStaffAdministration(administrator);
        verifyNoInteractions(securityManager, revocationService);
    }

    @Test
    @DisplayName("should propagate the locked scope refusal instead of reporting a failed save")
    void shouldPropagateScopeRefusal_whenNonSuperAdminRepointsLogin() {
        // Both providers pass the pre-check; only super admins may re-point a login.
        when(targetValidator.isSuperAdmin(any())).thenReturn(false);
        request.setParameter("provider_no", "700999");

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute("securityEditDraft")).isNull();
        assertThat(login.getProviderNo()).isEqualTo("700123");
        verifyNoInteractions(securityManager, revocationService);
    }

    @Test
    void shouldRefuseBeforeReadingTheLogin_whenNoAdministratorIsSignedIn() {
        // Admin write is held through the method check, but there is no signed-in actor whose
        // scope the target could be checked against, so nothing is read or written.
        MockHttpSession anonymous = new MockHttpSession();
        anonymous.setAttribute("user", "999998");
        request.setSession(anonymous);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verifyNoInteractions(securityDao, targetValidator);
    }

    @Test
    void shouldRefuseTheEdit_whenTheSubmittedProviderNoIsBlank() {
        request.setParameter("provider_no", "   ");

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(targetValidator, never()).mayAdministerProvider(any(), anyString());
        verify(securityDao, never()).findForUpdate(any());
    }

    @Test
    void shouldReadNoLogin_whenSecurityNoIsMissing() throws Exception {
        request.removeParameter("security_no");

        execute();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(targetValidator, never()).mayAdministerLogin(any(), any());
        verifyNoInteractions(securityDao);
    }
}
