/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService.Outcome;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.SecurityArchive;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

/**
 * The Security Records save: a form rendered before another administrator's save is refused
 * whole, under the row lock, instead of silently undoing that save (ledger finding 355).
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@DisplayName("SecurityRecordUpdateService")
class SecurityRecordUpdateServiceUnitTest extends CarlosUnitTestBase {

    /** A new password as an administrator would type it; built at run time so no credential-like literal is committed. */
    private static final String TYPED_PASSWORD = "FAKE-" + java.util.UUID.randomUUID();

    private static final int SECURITY_NO = 41;
    private static final String UNCHANGED = SecurityUpdatePasswordValidator.UNCHANGED_PASSWORD;
    private static final Date LAST_UPDATE = new Date(1_700_000_000_000L);

    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final SecurityArchiveDao securityArchiveDao = mock(SecurityArchiveDao.class);
    private final SecurityManager securityManager = mock(SecurityManager.class);
    private final UserAdminTargetValidator targetValidator = mock(UserAdminTargetValidator.class);
    private final io.github.carlos_emr.carlos.utility.LoggedInInfo clinicAdmin =
            mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
    private SecurityRecordUpdateService service;
    private Security login;

    @BeforeEach
    void setUp() {
        service = new SecurityRecordUpdateService(securityDao, securityArchiveDao, securityManager, targetValidator);
        when(targetValidator.mayAdministerProvider(clinicAdmin, "700123")).thenReturn(true);
        login = new Security();
        login.setSecurityNo(SECURITY_NO);
        login.setUserName("pwlogin");
        login.setProviderNo("700123");
        login.setBExpireset(0);
        login.setDateExpiredate(java.sql.Date.valueOf("2100-01-01"));
        login.setBLocallockset(1);
        login.setBRemotelockset(1);
        login.setForcePasswordReset(Boolean.FALSE);
        login.setUsingMfa(false);
        login.setLastUpdateDate(LAST_UPDATE);
        login.setPasswordUpdateDate(new Date(1_690_000_000_000L));
        login.setPinUpdateDate(new Date(1_680_000_000_000L));
        login.setPassword("stored-password-hash");
        login.setPin("stored-pin");
        when(securityDao.findForUpdate(SECURITY_NO)).thenReturn(login);
    }

    @Test
    void shouldRequireAnAuthenticatedAdministratorBeforeLoadingTheLogin() {
        assertThatThrownBy(() -> service.update(null, form(null, 0, false, UNCHANGED, "****")))
                .isInstanceOf(SecurityException.class);
        verify(securityDao, never()).findForUpdate(SECURITY_NO);
    }

    /** The form as the edit page renders it for {@link #login}, with the given changes. */
    private static SecurityRecordUpdateCommand form(String version, int expireSet, boolean forceReset,
                                                    String password, String pin) {
        return new SecurityRecordUpdateCommand(SECURITY_NO, "pwlogin", "700123", expireSet, "2100-01-01",
                true, "1", "1", password, pin, forceReset, false, version);
    }

    /** Another administrator's save between rendering and posting: Force password reset turned on. */
    private void anotherAdministratorForcesAReset() {
        login.setForcePasswordReset(Boolean.TRUE);
        login.setLastUpdateDate(new Date(LAST_UPDATE.getTime() + 5_000L));
    }

    @Test
    void shouldRefuseWithoutWriting_whenAnotherSaveChangedTheLoginAfterTheFormWasRendered() {
        String rendered = SecurityEditVersion.of(login);
        anotherAdministratorForcesAReset();

        // Administrator A, still on the older page, ticks the expiry flag and saves.
        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(rendered, 1, false, UNCHANGED, "****"));

        assertThat(result.outcome()).isEqualTo(Outcome.STALE);
        assertThat(result.revokesAccess()).isFalse();
        assertThat(login.isForcePasswordReset()).as("B's Force password reset survives").isTrue();
        assertThat(login.getBExpireset()).as("none of A's stale form is applied").isZero();
        verify(securityDao, never()).saveEntity(any());
        verify(securityDao, never()).merge(any());
    }

    @Test
    void shouldStoreNoCredential_whenAStaleFormCarriesANewPasswordAndPin() {
        String rendered = SecurityEditVersion.of(login);
        anotherAdministratorForcesAReset();

        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(rendered, 0, false, TYPED_PASSWORD, "4321"));

        assertThat(result.outcome()).isEqualTo(Outcome.STALE);
        assertThat(result.revokesAccess()).isFalse();
        assertThat(login.getPassword()).isEqualTo("stored-password-hash");
        assertThat(login.getPin()).isEqualTo("stored-pin");
        assertThat(login.getPasswordUpdateDate()).isEqualTo(new Date(1_690_000_000_000L));
        assertThat(login.getPinUpdateDate()).isEqualTo(new Date(1_680_000_000_000L));
        verifyNoInteractions(securityManager);
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldSaveUnderTheLock_whenTheFormVersionIsCurrent() {
        String rendered = SecurityEditVersion.of(login);

        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(rendered, 1, true, UNCHANGED, "****"));

        assertThat(result.outcome()).isEqualTo(Outcome.SAVED);
        assertThat(result.revokesAccess()).isTrue();
        assertThat(result.providerNoBefore()).isEqualTo("700123");
        assertThat(login.getBExpireset()).isEqualTo(1);
        assertThat(login.isForcePasswordReset()).isTrue();
        assertThat(login.getLastUpdateDate()).isAfter(LAST_UPDATE);
        assertThat(login.getPassword()).as("the unchanged marker keeps the stored hash").isEqualTo("stored-password-hash");
        assertThat(login.getPin()).as("the unchanged marker keeps the stored PIN").isEqualTo("stored-pin");
        verify(securityDao).findForUpdate(SECURITY_NO);
        verify(securityDao).saveEntity(login);
        verifyNoInteractions(securityManager);
    }

    @Test
    void shouldHashANewPassword_whenTheFormVersionIsCurrent() {
        when(securityManager.encodePassword(TYPED_PASSWORD)).thenReturn("new-hash");
        String rendered = SecurityEditVersion.of(login);

        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(rendered, 0, false, TYPED_PASSWORD, "****"));

        assertThat(result.outcome()).isEqualTo(Outcome.SAVED);
        assertThat(result.revokesAccess()).isTrue();
        assertThat(login.getPassword()).isEqualTo("new-hash");
        assertThat(login.getPasswordUpdateDate()).isAfter(new Date(1_690_000_000_000L));
        verify(securityDao).saveEntity(login);
    }

    @Test
    void shouldArchiveTheReplacedPassword_whenTheAdministratorSetsANewOne() {
        when(securityManager.encodePassword(TYPED_PASSWORD)).thenReturn("new-hash");
        java.util.List<SecurityArchive> archived = new java.util.ArrayList<>();
        when(securityArchiveDao.archiveRecord(login)).thenAnswer(call -> {
            archived.add(new SecurityArchive(call.<Security>getArgument(0)));
            return 1;
        });

        service.update(clinicAdmin, form(SecurityEditVersion.of(login), 1, true, TYPED_PASSWORD, "****"));

        // The row as it was before the edit, so that the password history holds the replaced password.
        assertThat(archived).singleElement().satisfies(row -> {
            assertThat(row.getPassword()).isEqualTo("stored-password-hash");
            assertThat(row.getProviderNo()).isEqualTo("700123");
            assertThat(row.getBExpireset()).isZero();
            assertThat(row.getForcePasswordReset()).isFalse();
            assertThat(row.getPasswordUpdateDate()).isEqualTo(new Date(1_690_000_000_000L));
        });
    }

    @Test
    void shouldArchiveNothing_whenTheStoredPasswordIsKept() {
        String rendered = SecurityEditVersion.of(login);
        service.update(clinicAdmin, form(rendered, 1, true, UNCHANGED, "****"));
        // The version is older now, so this new password is refused.
        service.update(clinicAdmin, form(rendered, 1, true, TYPED_PASSWORD, "****"));

        verifyNoInteractions(securityArchiveDao);
    }

    @Test
    void shouldSaveAsBefore_whenThePostCarriesNoVersion() {
        anotherAdministratorForcesAReset();

        // An older page or a hand-built request: last writer wins, as it always did.
        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(null, 1, false, UNCHANGED, "****"));

        assertThat(result.outcome()).isEqualTo(Outcome.SAVED);
        // Clearing forcePasswordReset reactivates the account and must evict stale liveness/session state.
        assertThat(result.revokesAccess()).isTrue();
        assertThat(login.getBExpireset()).isEqualTo(1);
        assertThat(login.isForcePasswordReset()).isFalse();
        verify(securityDao).saveEntity(login);
    }

    @Test
    void shouldAnswerAlreadyStored_whenTheSameFormIsPostedAgainAfterItsOwnSave() {
        SecurityRecordUpdateCommand form = form(SecurityEditVersion.of(login), 1, true, UNCHANGED, "****");
        assertThat(service.update(clinicAdmin, form).outcome()).isEqualTo(Outcome.SAVED);
        // The first save stamped lastUpdateDate, so the second click's version no longer matches.

        SecurityRecordUpdateService.UpdateResult repeat = service.update(clinicAdmin, form);

        assertThat(repeat.outcome()).isEqualTo(Outcome.ALREADY_STORED);
        assertThat(repeat.revokesAccess()).isFalse();
        verify(securityDao, times(1)).saveEntity(login);
    }

    @Test
    void shouldRefuseTheRepeat_whenItCarriesANewPasswordThatCannotBeCompared() {
        when(securityManager.encodePassword(TYPED_PASSWORD)).thenReturn("new-hash");
        SecurityRecordUpdateCommand form = form(SecurityEditVersion.of(login), 0, false, TYPED_PASSWORD, "****");
        assertThat(service.update(clinicAdmin, form).outcome()).isEqualTo(Outcome.SAVED);

        // Telling whether the stored hash is this password would mean testing it, which the save
        // never does; the repeat is refused and the first click's password stays.
        SecurityRecordUpdateService.UpdateResult repeat = service.update(clinicAdmin, form);

        assertThat(repeat.outcome()).isEqualTo(Outcome.STALE);
        assertThat(repeat.revokesAccess()).isFalse();
        assertThat(login.getPassword()).isEqualTo("new-hash");
        verify(securityManager, times(1)).encodePassword(any());
        verify(securityManager, never()).matchesPassword(any(), any());
        verify(securityDao, times(1)).saveEntity(login);
    }

    @Test
    void shouldAnswerAlreadyStored_whenAnotherSaveMadeTheSameChange() {
        String rendered = SecurityEditVersion.of(login);
        anotherAdministratorForcesAReset();

        // A's stale form asks for exactly what the login now holds: there is nothing to undo.
        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(rendered, 0, true, UNCHANGED, null));

        assertThat(result.outcome()).isEqualTo(Outcome.ALREADY_STORED);
        assertThat(result.revokesAccess()).isFalse();
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldReportNotFound_whenNoLoginHasTheNumber() {
        when(securityDao.findForUpdate(SECURITY_NO)).thenReturn(null);

        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, form(null, 0, false, UNCHANGED, "****"));
        assertThat(result.outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(result.revokesAccess()).isFalse();
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldNotNameTheCredentials_whenTheCommandIsPrinted() {
        assertThat(form(null, 0, false, TYPED_PASSWORD, "4321").toString())
                .doesNotContain(TYPED_PASSWORD, "4321").contains("41");
    }

    @Test
    void shouldFlagRevocation_whenAccessAffectingFieldsChange() {
        // Re-pointing a login to another provider is a super-admin change; later edits act on 700999.
        when(targetValidator.isSuperAdmin(clinicAdmin)).thenReturn(true);
        when(targetValidator.mayAdministerProvider(clinicAdmin, "700999")).thenReturn(true);
        // PIN replacement revokes
        assertThat(service.update(clinicAdmin, form(null, 0, false, UNCHANGED, "4321")).revokesAccess()).isTrue();
        // Username rename revokes
        SecurityRecordUpdateCommand rename = new SecurityRecordUpdateCommand(
                SECURITY_NO, "renamedlogin", "700123", 0, "2100-01-01",
                true, "1", "1", UNCHANGED, "****", false, false, null);
        assertThat(service.update(clinicAdmin, rename).revokesAccess()).isTrue();
        // Provider re-pointing revokes and reports previous providerNo
        SecurityRecordUpdateCommand repoint = new SecurityRecordUpdateCommand(
                SECURITY_NO, "renamedlogin", "700999", 0, "2100-01-01",
                true, "1", "1", UNCHANGED, "****", false, false, null);
        SecurityRecordUpdateService.UpdateResult repointResult = service.update(clinicAdmin, repoint);
        assertThat(repointResult.revokesAccess()).isTrue();
        assertThat(repointResult.providerNoBefore()).isEqualTo("700123");
        assertThat(repointResult.providerNoAfter()).isEqualTo("700999");
        // MFA toggle revokes
        SecurityRecordUpdateCommand enableMfa = new SecurityRecordUpdateCommand(
                SECURITY_NO, "renamedlogin", "700999", 0, "2100-01-01",
                false, null, null, UNCHANGED, null, false, true, null);
        assertThat(service.update(clinicAdmin, enableMfa).revokesAccess()).isTrue();
        // Expiring the account revokes, and un-expiring also flags revocation/cache eviction
        SecurityRecordUpdateCommand expire = new SecurityRecordUpdateCommand(
                SECURITY_NO, "renamedlogin", "700999", 1, "2000-01-01",
                false, null, null, UNCHANGED, null, false, true, null);
        assertThat(service.update(clinicAdmin, expire).revokesAccess()).isTrue();
        SecurityRecordUpdateCommand unexpire = new SecurityRecordUpdateCommand(
                SECURITY_NO, "renamedlogin", "700999", 0, "2100-01-01",
                false, null, null, UNCHANGED, null, false, true, null);
        assertThat(service.update(clinicAdmin, unexpire).revokesAccess()).isTrue();
    }

    @Test
    void shouldNotFlagRevocation_whenOnlyFutureExpiryOrLockFlagsChange() {
        SecurityRecordUpdateCommand nonRevoking = new SecurityRecordUpdateCommand(
                SECURITY_NO, "pwlogin", "700123", 1, "2100-06-01",
                true, "0", "0", UNCHANGED, "****", false, false, null);

        SecurityRecordUpdateService.UpdateResult result = service.update(clinicAdmin, nonRevoking);

        assertThat(result.outcome()).isEqualTo(Outcome.SAVED);
        assertThat(result.revokesAccess()).isFalse();
    }

    @Test
    void shouldRejectProviderNoChange_whenActorIsNotSuperAdmin() {
        io.github.carlos_emr.carlos.utility.LoggedInInfo delegatedAdmin =
                mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(targetValidator.mayAdministerProvider(delegatedAdmin, "700123")).thenReturn(true);
        when(targetValidator.isSuperAdmin(delegatedAdmin)).thenReturn(false);
        SecurityRecordUpdateCommand rebind = new SecurityRecordUpdateCommand(
                SECURITY_NO, "pwlogin", "999998", 0, "2100-01-01",
                true, "1", "1", UNCHANGED, "****", false, false, SecurityEditVersion.of(login));

        assertThatThrownBy(() -> service.update(delegatedAdmin, rebind))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        assertThat(login.getProviderNo()).isEqualTo("700123");
        verify(securityDao, never()).saveEntity(any());
    }

    @Test
    void shouldAllowProviderNoChange_whenActorIsSuperAdmin() {
        io.github.carlos_emr.carlos.utility.LoggedInInfo superAdmin =
                mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(targetValidator.mayAdministerProvider(superAdmin, "700123")).thenReturn(true);
        when(targetValidator.isSuperAdmin(superAdmin)).thenReturn(true);
        SecurityRecordUpdateCommand rebind = new SecurityRecordUpdateCommand(
                SECURITY_NO, "pwlogin", "700999", 0, "2100-01-01",
                true, "1", "1", UNCHANGED, "****", false, false, SecurityEditVersion.of(login));

        Outcome outcome = service.update(superAdmin, rebind).outcome();

        assertThat(outcome).isEqualTo(Outcome.SAVED);
        assertThat(login.getProviderNo()).isEqualTo("700999");
        verify(securityDao).saveEntity(login);
    }

    @Test
    void shouldRejectUpdate_whenStoredLoginOwnerIsOutsideActorScope() {
        io.github.carlos_emr.carlos.utility.LoggedInInfo delegatedAdmin =
                mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(targetValidator.mayAdministerProvider(delegatedAdmin, "700123")).thenReturn(false);

        assertThatThrownBy(() -> service.update(delegatedAdmin, form(SecurityEditVersion.of(login), 1, false, UNCHANGED, "****")))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        // Null actor cannot rebind providerNo
        SecurityRecordUpdateCommand rebind = new SecurityRecordUpdateCommand(
                SECURITY_NO, "pwlogin", "700999", 0, "2100-01-01",
                true, "1", "1", UNCHANGED, "****", false, false, SecurityEditVersion.of(login));
        assertThatThrownBy(() -> service.update(null, rebind))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verify(securityDao, never()).saveEntity(any());
    }
}
