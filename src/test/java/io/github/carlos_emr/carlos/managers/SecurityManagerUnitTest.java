/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.security.PinCredentials;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link SecurityManager} authentication and provider security logic.
 *
 * <p>Tests validation of security objects, password checking against history,
 * password encoding/verification, provider lookup, and record CRUD operations.</p>
 *
 * @since 2026-03-31
 * @see SecurityManager
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecurityManager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("security")
class SecurityManagerUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityDao mockSecurityDao;
    @Mock private SecurityArchiveDao mockSecurityArchiveDao;

    private SecurityManager manager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        registerMock(SecurityDao.class, mockSecurityDao);
        registerMock(SecurityArchiveDao.class, mockSecurityArchiveDao);

        manager = new SecurityManager();
        injectDependency(manager, "securityDao", mockSecurityDao);
        injectDependency(manager, "securityArchiveDao", mockSecurityArchiveDao);

        loggedInInfo = mock(LoggedInInfo.class);

    }

    private Security createValidSecurity(Integer id, String providerNo, String userName, String password) {
        Security sec = new Security();
        sec.setId(id);
        sec.setProviderNo(providerNo);
        sec.setUserName(userName);
        sec.setPassword(password);
        return sec;
    }


    @Test
    void shouldKeepCxfBlankContract_forSecurityFields() {
        for (String value : Arrays.asList(null, "", " ", "\u0000\t\u001f")) {
            assertThat(manager.isSecurityObjectValid(createValidSecurity(null, "111", "user", value))).isFalse();
            assertThat(manager.isSecurityObjectValid(createValidSecurity(null, value, "user", "pass"))).isFalse();
            assertThat(manager.isSecurityObjectValid(createValidSecurity(null, "111", value, "pass"))).isFalse();
        }
        for (String value : List.of("null", " NULL ", "\u2003", "\u00a0")) {
            assertThat(manager.isSecurityObjectValid(createValidSecurity(null, value, value, value))).isTrue();
        }
    }

    // -----------------------------------------------------------------------
    // isSecurityObjectValid
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("isSecurityObjectValid")
    class IsSecurityObjectValid {

        @Test
        @DisplayName("should reject null security object")
        void shouldRejectNull_whenSecurityIsNull() {
            assertThatThrownBy(() -> manager.saveNewSecurityRecord(loggedInInfo, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid Security object");
        }

        @Test
        @DisplayName("should reject security with empty password")
        void shouldReject_whenPasswordEmpty() {
            Security sec = createValidSecurity(null, "111", "user1", "");

            assertThatThrownBy(() -> manager.saveNewSecurityRecord(loggedInInfo, sec))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("should reject security with empty providerNo")
        void shouldReject_whenProviderNoEmpty() {
            Security sec = createValidSecurity(null, "", "user1", "pass123");

            assertThatThrownBy(() -> manager.saveNewSecurityRecord(loggedInInfo, sec))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("should reject security with empty userName")
        void shouldReject_whenUserNameEmpty() {
            Security sec = createValidSecurity(null, "111", "", "pass123");

            assertThatThrownBy(() -> manager.saveNewSecurityRecord(loggedInInfo, sec))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    // -----------------------------------------------------------------------
    // saveNewSecurityRecord
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("saveNewSecurityRecord")
    class SaveNewSecurityRecord {

        @Test
        @DisplayName("should persist valid security record with audit fields")
        void shouldPersistRecord_whenSecurityValid() {
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            Security sec = createValidSecurity(null, "111", "user1", "pass123");

            manager.saveNewSecurityRecord(loggedInInfo, sec);

            verify(mockSecurityDao).persist(sec);
            assertThat(sec.getLastUpdateUser()).isEqualTo("999998");
            assertThat(sec.getLastUpdateDate()).isNotNull();
        }
    }

    // -----------------------------------------------------------------------
    // updateSecurityRecord
    // -----------------------------------------------------------------------

    /** Synthetic credential digests: obviously not hashes, so no scanner reads them as secrets. */
    private static final String FIXTURE_DIGEST = fixtureDigest("current");
    private static final String ROTATED_DIGEST = fixtureDigest("rotated");

    private static String fixtureDigest(String tag) {
        return "{test-fixture-" + tag + "}";
    }

    @Test
    void shouldPreserveTheNewerPassword_whenMfaEnrollmentHasAStaleCredentialSnapshot() {
        Security original = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        when(mockSecurityDao.findForUpdate(1)).thenAnswer(invocation -> {
            // A refresh under the lock may update the same managed object the caller supplied.
            original.setPassword(ROTATED_DIGEST);
            return original;
        });

        assertThatThrownBy(() -> manager.enrollMfaSecretIfUnregistered(loggedInInfo, original, "FAKE-secret"))
                .isInstanceOf(SecurityManager.MfaEnrollmentRefusedException.class);
        verifyNoInteractions(mockSecurityArchiveDao);
        assertThat(original.getPassword()).isEqualTo(ROTATED_DIGEST);
        assertThat(original.getMfaSecret()).isNull();
    }

    @Test
    void shouldRefuseEnrollment_whenTheLoginDisappeared() {
        Security verified = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        when(mockSecurityDao.findForUpdate(1)).thenReturn(null);

        assertThatThrownBy(() -> manager.enrollMfaSecretIfUnregistered(loggedInInfo, verified, "FAKE-secret"))
                .isInstanceOf(SecurityManager.MfaEnrollmentRefusedException.class);
        verifyNoInteractions(mockSecurityArchiveDao);
    }

    @Test
    void shouldKeepTheFirstAuthenticator_whenASecondPendingSetupReadItsCommittedSecret() {
        // The second setup window loaded the login after the first window committed its secret, so
        // its copy carries that secret and its credential version still matches the locked row.
        Security secondWindowCopy = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        secondWindowCopy.setMfaSecret("FAKE-first-enrolment");
        Security locked = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        locked.setMfaSecret("FAKE-first-enrolment");
        when(mockSecurityDao.findForUpdate(1)).thenReturn(locked);

        assertThatThrownBy(() -> manager.enrollMfaSecretIfUnregistered(
                loggedInInfo, secondWindowCopy, "FAKE-second-enrolment"))
                .isInstanceOf(SecurityManager.MfaEnrollmentRefusedException.class)
                .hasMessageContaining("already completed MFA enrollment");
        assertThat(locked.getMfaSecret()).isEqualTo("FAKE-first-enrolment");
        verifyNoInteractions(mockSecurityArchiveDao);
    }

    @Test
    void shouldEnrollExactlyOnce_whenTwoPendingFirstTimeSetupsComplete() {
        Security firstWindowCopy = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        Security secondWindowCopy = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        Security locked = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        when(mockSecurityDao.findForUpdate(1)).thenReturn(locked);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("111");

        manager.enrollMfaSecretIfUnregistered(loggedInInfo, firstWindowCopy, "FAKE-first-enrolment");
        assertThatThrownBy(() -> manager.enrollMfaSecretIfUnregistered(
                loggedInInfo, secondWindowCopy, "FAKE-second-enrolment"))
                .isInstanceOf(SecurityManager.MfaEnrollmentRefusedException.class);

        assertThat(locked.getMfaSecret()).isEqualTo("FAKE-first-enrolment");
        verify(mockSecurityArchiveDao, times(1)).archiveRecord(same(locked));
    }

    @Test
    void shouldLeaveTheCallersTransactionCommittable_whenEnrollmentIsRefused() throws Exception {
        // A refusal writes nothing. Rolling back on it would mark a joined transaction rollback-only,
        // and a Direct ONE ID sign-in's denial and audit row would then fail at commit.
        java.lang.reflect.Method enroll = SecurityManager.class.getMethod("enrollMfaSecretIfUnregistered",
                LoggedInInfo.class, Security.class, String.class);
        org.springframework.transaction.interceptor.TransactionAttribute attribute =
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()
                        .getTransactionAttribute(enroll, SecurityManager.class);

        assertThat(attribute).isNotNull();
        assertThat(attribute.rollbackOn(new SecurityManager.MfaEnrollmentRefusedException("refused"))).isFalse();
        // Any other failure, which may come after a write, still rolls back.
        assertThat(attribute.rollbackOn(new IllegalStateException("store failed"))).isTrue();
        assertThat(attribute.rollbackOn(new IllegalArgumentException("no secret"))).isTrue();
    }

    @Test
    void shouldRefuseEnrollment_withoutASecret() {
        Security verified = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);

        assertThatThrownBy(() -> manager.enrollMfaSecretIfUnregistered(loggedInInfo, verified, ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> manager.enrollMfaSecretIfUnregistered(loggedInInfo, verified, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(mockSecurityDao, mockSecurityArchiveDao);
    }

    @Test
    void shouldUpdateOnlyTheSecretAndAuditFields_whenCredentialsAreCurrent() {
        Security source = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        Security current = createValidSecurity(1, "111", "user1", FIXTURE_DIGEST);
        when(mockSecurityDao.findForUpdate(1)).thenReturn(current);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("111");

        manager.enrollMfaSecretIfUnregistered(loggedInInfo, source, "FAKE-secret");

        verify(mockSecurityArchiveDao).archiveRecord(same(current));
        verify(mockSecurityDao, never()).merge(any(Security.class));
        assertThat(current.getMfaSecret()).isEqualTo("FAKE-secret");
        assertThat(current.getPassword()).isEqualTo(FIXTURE_DIGEST);
        assertThat(current.getLastUpdateUser()).isEqualTo("111");
        assertThat(source.getMfaSecret()).isNull();
    }

    @Nested
    @DisplayName("updateSecurityRecord")
    class UpdateSecurityRecord {

        @Test
        @DisplayName("should archive old record and merge updated record")
        void shouldArchiveAndMerge_whenUpdating() {
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            Security existing = createValidSecurity(1, "111", "user1", "oldpass");
            Security updated = createValidSecurity(1, "111", "user1", "newpass");
            when(mockSecurityDao.find((Object) 1)).thenReturn(existing);

            manager.updateSecurityRecord(loggedInInfo, updated);

            InOrder inOrder = inOrder(mockSecurityArchiveDao, mockSecurityDao);
            inOrder.verify(mockSecurityArchiveDao).archiveRecord(existing);
            inOrder.verify(mockSecurityDao).merge(updated);
            assertThat(updated.getLastUpdateUser()).isEqualTo("999998");
            assertThat(updated.getLastUpdateDate()).isNotNull();
        }

        @Test
        @DisplayName("should archive the stored MFA setting, not the one being saved")
        void shouldArchiveStoredMfaSetting_whenTheUpdateTurnsMfaOn() {
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            Security existing = createValidSecurity(1, "111", "user1", "pass");
            existing.setUsingMfa(false);
            Security updated = createValidSecurity(1, "111", "user1", "pass");
            updated.setUsingMfa(true);
            when(mockSecurityDao.find((Object) 1)).thenReturn(existing);

            manager.updateSecurityRecord(loggedInInfo, updated);

            // Identity, not equals(): AbstractModel compares ids, and both records carry id 1.
            verify(mockSecurityArchiveDao).archiveRecord(same(existing));
            verify(mockSecurityArchiveDao, never()).archiveRecord(same(updated));
            assertThat(existing.isUsingMfa()).isFalse();
        }

        @Test
        @DisplayName("should not merge when archive fails")
        void shouldNotMerge_whenArchiveFails() {
            Security existing = createValidSecurity(1, "111", "user1", "oldpass");
            Security updated = createValidSecurity(1, "111", "user1", "newpass");
            when(mockSecurityDao.find((Object) 1)).thenReturn(existing);
            doThrow(new RuntimeException("archive failed")).when(mockSecurityArchiveDao).archiveRecord(existing);

            assertThatThrownBy(() -> manager.updateSecurityRecord(loggedInInfo, updated))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("archive failed");

            verify(mockSecurityDao, never()).merge(any(Security.class));
        }

        @Test
        @DisplayName("should throw for invalid security object on update")
        void shouldThrow_whenInvalidSecurityOnUpdate() {
            Security sec = createValidSecurity(1, "", "user1", "pass");

            assertThatThrownBy(() -> manager.updateSecurityRecord(loggedInInfo, sec))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("should note in the log line when an update turns MFA on")
        void shouldLogMfaOffToOn_whenUpdateTurnsMfaOn() {
            assertThat(logDataFor(false, true)).isEqualTo("id=1, mfa off->on");
        }

        @Test
        @DisplayName("should note in the log line when an update turns MFA off")
        void shouldLogMfaOnToOff_whenUpdateTurnsMfaOff() {
            assertThat(logDataFor(true, false)).isEqualTo("id=1, mfa on->off");
        }

        @Test
        @DisplayName("should log only the id when MFA does not change")
        void shouldLogIdOnly_whenMfaIsUnchanged() {
            assertThat(logDataFor(true, true)).isEqualTo("id=1");
            assertThat(logDataFor(false, false)).isEqualTo("id=1");
        }

        /** The data of the one log row written for an update from {@code mfaBefore} to {@code mfaAfter}. */
        private String logDataFor(boolean mfaBefore, boolean mfaAfter) {
            Security existing = createValidSecurity(1, "111", "user1", "oldpass");
            existing.setUsingMfa(mfaBefore);
            Security updated = createValidSecurity(1, "111", "user1", "oldpass");
            updated.setUsingMfa(mfaAfter);
            when(mockSecurityDao.find((Object) 1)).thenReturn(existing);
            logActionMock.clearInvocations();
            manager.updateSecurityRecord(loggedInInfo, updated);
            // CarlosUnitTestBase's static LogAction mock records the audit row.
            ArgumentCaptor<String> data = ArgumentCaptor.forClass(String.class);
            logActionMock.verify(() -> LogAction.addLogSynchronous(same(loggedInInfo),
                    eq("SecurityManager.updateSecurityRecord"), data.capture()));
            // No secret, no PHI: the id and the MFA switch only.
            assertThat(data.getValue()).doesNotContain("oldpass", "user1", "111");
            return data.getValue();
        }
    }

    // -----------------------------------------------------------------------
    // checkPasswordAgainstPrevious
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("checkPasswordAgainstPrevious")
    class CheckPasswordAgainstPrevious {

        @Test
        @DisplayName("should return false when policy is 0 (disabled)")
        void shouldReturnFalse_whenPolicyDisabled() {
            CarlosProperties mockProperties = mock(CarlosProperties.class);
            when(mockProperties.getProperty("password.pastPasswordsToNotUse", "0")).thenReturn("0");
            Security sec = createValidSecurity(1, "111", "user1", "currentHash");
            when(mockSecurityDao.getByProviderNo("111")).thenReturn(sec);

            try (MockedStatic<CarlosProperties> carlosPropertiesMock = mockStatic(CarlosProperties.class)) {
                carlosPropertiesMock.when(CarlosProperties::getInstance).thenReturn(mockProperties);

                boolean result = manager.checkPasswordAgainstPrevious("newPassword", "111");

                assertThat(result).isFalse();
            }
        }
    }

    // -----------------------------------------------------------------------
    // findByProviderNo
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findByProviderNo")
    class FindByProviderNo {

        @Test
        @DisplayName("should return first security record for provider")
        void shouldReturnFirstRecord_whenProviderFound() {
            Security sec = createValidSecurity(1, "111", "user1", "pass");
            when(mockSecurityDao.findByProviderNo("111")).thenReturn(List.of(sec));

            Security result = manager.findByProviderNo(loggedInInfo, "111");

            assertThat(result).isSameAs(sec);
        }

        @Test
        @DisplayName("should return null when no security records found")
        void shouldReturnNull_whenNoRecordsFound() {
            when(mockSecurityDao.findByProviderNo("999")).thenReturn(Collections.emptyList());

            Security result = manager.findByProviderNo(loggedInInfo, "999");

            assertThat(result).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // find
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("find")
    class Find {

        @Test
        @DisplayName("should return security record by ID")
        void shouldReturnRecord_whenIdValid() {
            Security sec = createValidSecurity(1, "111", "user1", "pass");
            when(mockSecurityDao.find((Object) 1)).thenReturn(sec);

            Security result = manager.find(loggedInInfo, 1);

            assertThat(result).isSameAs(sec);
        }
    }

    // -----------------------------------------------------------------------
    // findByUserName
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findByUserName")
    class FindByUserName {

        @Test
        @DisplayName("should return list of security records matching username")
        void shouldReturnList_whenUsernameMatches() {
            List<Security> expected = List.of(createValidSecurity(1, "111", "admin", "pass"));
            when(mockSecurityDao.findByUserName("admin")).thenReturn(expected);

            List<Security> result = manager.findByUserName(loggedInInfo, "admin");

            assertThat(result).hasSize(1);
        }
    }

    // -----------------------------------------------------------------------
    // getPasswordResetFlag
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getPasswordResetFlag")
    class GetPasswordResetFlag {

        @Test
        @DisplayName("should return true when force reset is true")
        void shouldReturnTrue_whenForceResetEnabled() {
            Security sec = createValidSecurity(1, "111", "user1", "pass");
            sec.setForcePasswordReset(true);
            when(mockSecurityDao.findByUserName("user1")).thenReturn(List.of(sec));

            boolean result = manager.getPasswordResetFlag("user1");

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when force reset is null")
        void shouldReturnFalse_whenForceResetIsNull() {
            Security sec = createValidSecurity(1, "111", "user1", "pass");
            sec.setForcePasswordReset(null);
            when(mockSecurityDao.findByUserName("user1")).thenReturn(List.of(sec));

            boolean result = manager.getPasswordResetFlag("user1");

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return false when no user found")
        void shouldReturnFalse_whenNoUserFound() {
            when(mockSecurityDao.findByUserName("unknown")).thenReturn(Collections.emptyList());

            boolean result = manager.getPasswordResetFlag("unknown");

            assertThat(result).isFalse();
        }
    }

    // -----------------------------------------------------------------------
    // findByProviderSite
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findByProviderSite")
    class FindByProviderSite {

        @Test
        @DisplayName("should return security records for provider site")
        void shouldReturnRecords_forProviderSite() {
            List<Security> expected = List.of(createValidSecurity(1, "111", "user1", "pass"));
            when(mockSecurityDao.findByProviderSite("111")).thenReturn(expected);

            List<Security> result = manager.findByProviderSite(loggedInInfo, "111");

            assertThat(result).hasSize(1);
        }
    }

    // -----------------------------------------------------------------------
    // findAllOrderByUserName
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findAllOrderByUserName")
    class FindAllOrderByUserName {

        @Test
        @DisplayName("should return all security records ordered by userName")
        void shouldReturnAllRecords_orderedByUserName() {
            List<Security> expected = List.of(
                    createValidSecurity(1, "111", "admin", "pass"),
                    createValidSecurity(2, "222", "zuser", "pass")
            );
            when(mockSecurityDao.findAllOrderBy("userName")).thenReturn(expected);

            List<Security> result = manager.findAllOrderByUserName(loggedInInfo);

            assertThat(result).hasSize(2);
        }
    }

    // -----------------------------------------------------------------------
    // findByLikeProviderNo
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findByLikeProviderNo")
    class FindByLikeProviderNo {

        @Test
        @DisplayName("should return records matching provider number pattern")
        void shouldReturnMatching_forProviderNoPattern() {
            List<Security> expected = List.of(createValidSecurity(1, "111", "user1", "pass"));
            when(mockSecurityDao.findByLikeProviderNo("11")).thenReturn(expected);

            List<Security> result = manager.findByLikeProviderNo(loggedInInfo, "11");

            assertThat(result).hasSize(1);
        }
    }

    // -----------------------------------------------------------------------
    // findByLikeUserName
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findByLikeUserName")
    class FindByLikeUserName {

        @Test
        @DisplayName("should return records matching username pattern")
        void shouldReturnMatching_forUsernamePattern() {
            List<Security> expected = List.of(createValidSecurity(1, "111", "admin", "pass"));
            when(mockSecurityDao.findByLikeUserName("adm")).thenReturn(expected);

            List<Security> result = manager.findByLikeUserName(loggedInInfo, "adm");

            assertThat(result).hasSize(1);
        }
    }

    // -----------------------------------------------------------------------
    // remove
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("remove")
    class Remove {

        @Test
        @DisplayName("should delegate removal to DAO")
        void shouldDelegateRemoval_toDao() {
            manager.remove(loggedInInfo, 42);

            verify(mockSecurityDao).remove(42);
        }
    }

    // -----------------------------------------------------------------------
    // findProviders
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("findProviders")
    class FindProviders {

        @Test
        @DisplayName("should return provider data from DAO")
        void shouldReturnProviders_fromDao() {
            List<Object[]> expected = Collections.singletonList(new Object[]{"111", "Dr. Smith"});
            when(mockSecurityDao.findProviders()).thenReturn(expected);

            List<Object[]> result = manager.findProviders(loggedInInfo);

            assertThat(result).hasSize(1);
        }
    }

    @Nested
    @DisplayName("upgradeSavePasswordHash")
    class UpgradeSavePasswordHash {

        @Test
        @DisplayName("should apply conditional update without full-entity merge when stored hash matches")
        void shouldApplyConditionalUpdateWithoutMerge_whenStoredHashMatches() {
            Security sec = createValidSecurity(41, "111", "user1", "LEGACY-SHA-VALUE");
            when(mockSecurityDao.upgradePasswordHashIfUnchanged(
                    eq(41), eq("LEGACY-SHA-VALUE"), anyString(), any(Date.class))).thenReturn(1);

            boolean upgraded = manager.upgradeSavePasswordHash("ValidPass123!", sec);

            assertThat(upgraded).isTrue();
            assertThat(sec.getPassword()).startsWith("{bcrypt}");
            assertThat(sec.getPasswordUpdateDate()).isNotNull();
            ArgumentCaptor<Date> upgradedAt = ArgumentCaptor.forClass(Date.class);
            verify(mockSecurityDao).upgradePasswordHashIfUnchanged(
                    eq(41), eq("LEGACY-SHA-VALUE"), eq(sec.getPassword()), upgradedAt.capture());
            verify(mockSecurityDao, never()).merge(any(Security.class));
            // Whole seconds, mirrored in both change-time columns, as the row stores them.
            assertThat(upgradedAt.getValue().getTime() % 1000).isZero();
            assertThat(sec.getPasswordUpdateDate()).isEqualTo(upgradedAt.getValue());
            assertThat(sec.getLastUpdateDate()).isEqualTo(upgradedAt.getValue());
        }

        @Test
        @DisplayName("should skip mutation and return false when password changed concurrently")
        void shouldSkipMutationAndReturnFalse_whenConditionalUpdateMatchesZeroRows() {
            Security sec = createValidSecurity(41, "111", "user1", "LEGACY-SHA-VALUE");
            when(mockSecurityDao.upgradePasswordHashIfUnchanged(
                    eq(41), eq("LEGACY-SHA-VALUE"), anyString(), any(Date.class))).thenReturn(0);

            boolean upgraded = manager.upgradeSavePasswordHash("ValidPass123!", sec);

            assertThat(upgraded).isFalse();
            assertThat(sec.getPassword()).isEqualTo("LEGACY-SHA-VALUE");
            assertThat(sec.getPasswordUpdateDate()).isNull();
            verify(mockSecurityDao, never()).merge(any(Security.class));
        }

        @Test
        @DisplayName("should return false without touching DAO when security, id, or stored password is missing")
        void shouldReturnFalseWithoutDaoCall_whenSecurityOrIdIsNull() {
            assertThat(manager.upgradeSavePasswordHash("ValidPass123!", null)).isFalse();
            assertThat(manager.upgradeSavePasswordHash("ValidPass123!", createValidSecurity(null, "111", "user1", "old"))).isFalse();
            assertThat(manager.upgradeSavePasswordHash("ValidPass123!", createValidSecurity(41, "111", "user1", null))).isFalse();
            verifyNoInteractions(mockSecurityDao);
        }

        @Test
        @DisplayName("should return false without updating DAO when encoded hash self-check fails")
        void shouldReturnFalseWithoutDaoUpdate_whenEncodedHashSelfCheckFails() {
            SecurityManager spied = org.mockito.Mockito.spy(manager);
            Security sec = createValidSecurity(41, "111", "user1", "LEGACY-SHA-VALUE");
            org.mockito.Mockito.doReturn(false).when(spied).matchesPassword(eq("ValidPass123!"), anyString());

            assertThat(spied.upgradeSavePasswordHash("ValidPass123!", sec)).isFalse();
            verifyNoInteractions(mockSecurityDao);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @SuppressWarnings("deprecation")
    void shouldUpgradeVerifiedPin_andReadItAfterSwitchingLegacySettings(boolean encoded) {
        Security account = new Security();
        account.setId(144);
        account.setProviderNo("999998");
        account.setPassword("unchanged");
        account.setPin(encoded ? io.github.carlos_emr.Misc.encryptPIN("527640") : "527640");
        when(mockSecurityDao.findForUpdate(144)).thenReturn(account);
        try (var config = mockStatic(CarlosProperties.class)) {
            var properties = mock(CarlosProperties.class);
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.isPINEncripted()).thenReturn(encoded, !encoded);
            assertThat(manager.upgradeVerifiedPin(account, "527640")).isTrue();
            assertThat(account.getPin()).startsWith("{bcrypt}");
            assertThat(account.getPassword()).isEqualTo("unchanged");
            assertThat(account.getPinUpdateDate()).isNull();
            assertThat(PinCredentials.matches(manager, "527640", account.getPin())).isTrue();
            assertThat(PinCredentials.matches(manager, "427640", account.getPin())).isFalse();
            assertThat(manager.upgradeVerifiedPin(account, "527640")).isTrue();
            verify(properties, times(1)).isPINEncripted();
        }
    }

    @Test
    void shouldPreserveRotatedPin_whenLoginHoldsAStaleAccount() {
        Security account = new Security();
        account.setId(144);
        account.setPin("615437");
        Security rotated = new Security();
        rotated.setPin("administrative-update");
        when(mockSecurityDao.findForUpdate(144)).thenReturn(rotated);
        assertThat(manager.upgradeVerifiedPin(account, "615437")).isFalse();
        assertThat(rotated.getPin()).isEqualTo("administrative-update");
    }

    @Test
    void shouldPreserveAllMultibyteCharacters_whenMigratingOverTheBcryptInputLimit() {
        String shared = "八".repeat(24);
        Security account = new Security();
        account.setId(145);
        account.setPin(shared + "五");
        when(mockSecurityDao.findForUpdate(145)).thenReturn(account);
        assertThat(manager.upgradeVerifiedPin(account, shared + "五")).isTrue();
        assertThat(PinCredentials.isHashed(account.getPin())).isTrue();
        assertThat(PinCredentials.matches(manager, shared + "五", account.getPin())).isTrue();
        assertThat(PinCredentials.matches(manager, shared + "六", account.getPin())).isFalse();
        assertThat(PinCredentials.matches(manager, shared, account.getPin())).isFalse();
    }
}
