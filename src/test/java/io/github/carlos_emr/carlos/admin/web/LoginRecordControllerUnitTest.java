/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.Date;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.admin.service.LoginRecordAddService;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The real {@link SecurityRecordUpdateService} does the saving, over a mocked DAO. */
@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("The login records of the users")
class LoginRecordControllerUnitTest extends CarlosUnitTestBase {

    private static final String UNCHANGED = SecurityUpdatePasswordValidator.UNCHANGED_PASSWORD;

    private final SecurityDao logins = mock(SecurityDao.class);
    private final SecurityManager passwords = mock(SecurityManager.class);
    private final UserAdminTargetValidator scope = mock(UserAdminTargetValidator.class);
    private final AccountAccessRevocationService revocations = mock(AccountAccessRevocationService.class);
    private final LoginRecordAddService creator = mock(LoginRecordAddService.class);
    private final SecurityAddFormViewModelAssembler addForms = mock(SecurityAddFormViewModelAssembler.class);
    private final SecurityEditFormViewModelAssembler editForms = mock(SecurityEditFormViewModelAssembler.class);
    private final LoginRecordController controller = new LoginRecordController(logins, scope,
            new SecurityRecordUpdateService(logins, mock(SecurityArchiveDao.class), passwords, scope, revocations),
            revocations, new LoginSearchViewModelAssembler(logins, scope), creator, addForms, editForms);
    private final Security login = new Security();
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        login.setSecurityNo(41);
        login.setUserName("pwlogin");
        login.setProviderNo("700123");
        login.setBExpireset(0);
        login.setDateExpiredate(java.sql.Date.valueOf("2100-01-01"));
        login.setBLocallockset(1);
        login.setBRemotelockset(1);
        login.setForcePasswordReset(false);
        login.setUsingMfa(false);
        login.setLastUpdateDate(new Date(1_700_000_000_000L));
        login.setPassword("stored-password-hash");
        login.setPin("stored-pin");
        when(logins.findForUpdate(41)).thenReturn(login);
        when(scope.mayAdministerLogin(any(), any())).thenReturn(true);
        when(scope.mayAdministerProvider(any(), any())).thenReturn(true);
        when(scope.isSuperAdmin(any())).thenReturn(true);
        nextRequest();
    }

    /** Another request of the administrator, 999998, with a response of its own. */
    private void nextRequest() {
        request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.10");
        PageServletFixture.signIn(request.getSession());
        response = new MockHttpServletResponse();
    }

    private String call(String handler) throws Exception {
        return PageRequests.call(controller, handler, request, response);
    }

    private void assertOutOfScope(String handler) {
        assertThatThrownBy(() -> call(handler)).isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
    }

    @ParameterizedTest
    @CsvSource({"showSearch,r", "search,r", "showAddForm,r", "add,w", "showEditForm,r", "update,w", "delete,w"})
    void shouldNeedTheRightToAdministerUsers_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_admin", "_admin.userAdmin");
    }

    @ParameterizedTest
    @ValueSource(strings = {"add", "update", "delete"})
    void shouldTakeOnlyPost_whenThePageChangesALogin(String handler) {
        assertThat(DeclaredMethods.of(LoginRecordController.class, handler)).containsExactly("POST");
    }

    @Nested
    @DisplayName("Opening one")
    class Opening {

        @ParameterizedTest
        @ValueSource(strings = {"2147483647", " 2147483647 "})
        void shouldShowTheLogin_whoseNumberIsAsked(String keyword) throws Exception {
            SecurityEditFormViewModel view = mock(SecurityEditFormViewModel.class);
            when(editForms.assemble(Integer.MAX_VALUE, request)).thenReturn(view);
            request.setParameter("keyword", keyword);

            assertThat(call("showEditForm")).isEqualTo("admin/securityupdatesecurity");

            assertThat(request.getAttribute("securityEditId")).isEqualTo(Integer.MAX_VALUE);
            assertThat(request.getAttribute("page")).isSameAs(view);
        }

        @Test
        void shouldAssembleAddForm_whenShowAddFormRequested() throws Exception {
            SecurityAddFormViewModel view = mock(SecurityAddFormViewModel.class);
            when(addForms.assemble(any(), eq(request))).thenReturn(view);

            assertThat(call("showAddForm")).isEqualTo("admin/securityaddarecord");
            assertThat(request.getAttribute("page")).isSameAs(view);
        }

        @Test
        void shouldExposeAddOutcome_whenLoginIsCreated() throws Exception {
            when(creator.addLogin(any(), any())).thenReturn(
                    new LoginRecordAddService.AddResult("admin.securityaddsecurity.msgAdditionSuccess", "doctor"));

            assertThat(call("add")).isEqualTo("admin/securityaddsecurity");
            assertThat(request.getAttribute("message")).isEqualTo("admin.securityaddsecurity.msgAdditionSuccess");
            assertThat(request.getAttribute("assignedRole")).isEqualTo("doctor");
            assertThat(request.getAttribute("page"))
                    .isEqualTo(new SecurityAddResultViewModel("admin.securityaddsecurity.msgAdditionSuccess", "doctor"));
        }

        @Test
        void shouldRefuse_whenTheLoginIsOutOfScope() {
            when(scope.mayAdministerLogin(any(), eq(41))).thenReturn(false);
            request.setParameter("keyword", "41");

            assertOutOfScope("showEditForm");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"  ", "not-numeric", "-5", "0", "99999999999"})
        void shouldAnswerBadRequest_whenNoLoginCanHaveTheNumber(String keyword) throws Exception {
            request.setParameter("keyword", keyword);

            assertThat(call("showEditForm")).isNull();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Nested
    @DisplayName("Changing one")
    class Changing {

        @BeforeEach
        void setUp() {
            sendForm(SecurityEditVersion.of(login));
        }

        /** Login 41 as the edit form sends it, with the expiry ticked. */
        private void sendForm(String version) {
            nextRequest();
            request.setParameter("security_no", "41");
            request.setParameter("user_name", "pwlogin");
            request.setParameter("password", UNCHANGED);
            request.setParameter("conPassword", UNCHANGED);
            request.setParameter("provider_no", "700123");
            request.setParameter("b_ExpireSet", "1");
            request.setParameter("date_ExpireDate", "2100-01-01");
            request.setParameter("lockFlagsEditable", "1");
            request.setParameter("b_LocalLockSet", "1");
            request.setParameter("b_RemoteLockSet", "1");
            request.setParameter("pin", "****");
            request.setParameter("conPin", "****");
            request.setParameter("forcePasswordReset", "0");
            request.setParameter(SecurityEditVersion.PARAMETER, version);
        }

        private SecurityUpdateOutcome update() throws Exception {
            assertThat(call("update")).isEqualTo("admin/securityupdate");
            assertThat(request.getAttribute("page")).isInstanceOf(SecurityUpdateResultViewModel.class);
            return (SecurityUpdateOutcome) request.getAttribute(LoginRecordController.OUTCOME_ATTRIBUTE);
        }

        @Test
        void shouldSaveAndWriteAnAuditRow_whenNobodySavedAfterTheFormWasOpened() throws Exception {
            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(login.getBExpireset()).isEqualTo(1);
            verify(logins).saveEntity(login);
            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, LogConst.CON_SECURITY,
                    "41->pwlogin", "192.0.2.10"));
        }

        @Test
        void shouldSave_whenTheFormCarriesNoVersion() throws Exception {
            login.setForcePasswordReset(true);
            sendForm(null);

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            assertThat(login.isForcePasswordReset()).isFalse();
            verify(logins).saveEntity(login);
        }

        @Test
        void shouldRefuseTheWholeForm_whenAnotherAdministratorSavedAfterItWasOpened() throws Exception {
            String opened = SecurityEditVersion.of(login);
            login.setForcePasswordReset(true);
            login.setLastUpdateDate(new Date(1_700_000_007_000L));
            sendForm(opened);
            request.setParameter("pin", "4321");
            request.setParameter("conPin", "4321");

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.EDIT_CONFLICT);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(request.getAttribute(LoginRecordController.CONFLICT_NO_ATTRIBUTE)).isEqualTo("41");
            assertThat(login.isForcePasswordReset()).as("what the other one saved").isTrue();
            assertThat(login.getBExpireset()).isZero();
            assertThat(login.getPin()).isEqualTo("stored-pin");
            verify(logins, never()).saveEntity(any());
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldReportTheFirstSave_whenTheSameFormIsSentTwice() throws Exception {
            String opened = SecurityEditVersion.of(login);
            update();
            sendForm(opened);

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            verify(logins, times(1)).saveEntity(login);
            logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()),
                    times(1));
        }

        @ParameterizedTest
        @ValueSource(strings = {" 41 ", "+41"})
        void shouldFindTheLogin_whenItsNumberHasSpacesOrASign(String securityNo) throws Exception {
            request.setParameter("security_no", securityNo);
            request.setParameter("user_name", " pwlogin ");

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, LogConst.CON_SECURITY,
                    "41->pwlogin", "192.0.2.10"));
        }

        /** The boxes send 1 or nothing. Anything else is not the form of CARLOS, and it must not count as "no expiry". */
        @ParameterizedTest
        @CsvSource({"b_ExpireSet,on", "b_ExpireSet,abc", "b_LocalLockSet,on", "b_RemoteLockSet,1.5"})
        void shouldStoreNothing_whenABoxHasAnUnreadableValue(String box, String value) throws Exception {
            SecurityInfoManager rights = mock(SecurityInfoManager.class);
            when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
            request.setParameter(box, value);

            try (PageServletFixture pages = PageServletFixture.with(rights, LoginRecordController.class, () -> controller)) {
                MockHttpServletRequest sent = pages.signedIn("POST", "/admin/SecurityUpdate");
                sent.setParameters(request.getParameterMap());

                assertThat(pages.send(sent).getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            }

            verifyNoInteractions(logins, passwords);
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldClearTheExpiry_whenItsBoxIsNotTicked(boolean isSentEmpty) throws Exception {
            login.setBExpireset(1);
            sendForm(SecurityEditVersion.of(login));
            request.removeParameter("b_ExpireSet");
            if (isSentEmpty) {
                request.setParameter("b_ExpireSet", "");
            }

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            assertThat(login.getBExpireset()).isZero();
        }

        @Test
        void shouldStoreNothing_whenTheUserNameIsInvalid() throws Exception {
            request.setParameter("user_name", "not valid!");

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.USER_NAME_INVALID);

            verifyNoInteractions(logins, passwords);
        }

        @Test
        void shouldStoreNothing_whenThePasswordIsNotConfirmed() throws Exception {
            request.setParameter("password", "FAKE-password");
            request.setParameter("conPassword", "different");

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.PASSWORD_INVALID);

            assertThat(request.getAttribute(LoginRecordController.PASSWORD_ERROR_ATTRIBUTE))
                    .isEqualTo("admin.securityrecord.msgPasswordNotConfirmed");
            verifyNoInteractions(logins, passwords);
        }

        @ParameterizedTest
        @ValueSource(strings = {"123", "1234567", "12ab"})
        void shouldStoreNothing_whenThePinIsInvalid(String pin) throws Exception {
            request.setParameter("pin", pin);

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.PIN_INVALID);

            verifyNoInteractions(logins, passwords);
        }

        @Test
        void shouldKeepPasswordAndPinToItself_whenTheFormIsWrittenToALog() {
            LoginRecordForm form = Forms.of(LoginRecordForm.class, Map.of("password", "FAKE-password", "pin", "4321"));

            assertThat(form.toString()).doesNotContain("FAKE-password", "4321");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {" ", "abc", "0", "99999999999", "77"})
        void shouldReportAFailure_whenNoLoginHasTheNumber(String securityNo) throws Exception {
            request.setParameter("security_no", securityNo);

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.FAILED);

            verify(logins, never()).saveEntity(any());
            verifyNoInteractions(revocations);
        }

        @Test
        void shouldRefuse_whenTheLoginIsOutOfScope() {
            when(scope.mayAdministerLogin(any(), eq(41))).thenReturn(false);

            assertOutOfScope("update");

            verifyNoInteractions(logins);
        }

        @Test
        void shouldRefuse_whenTheProviderOfTheFormIsOutOfScope() {
            when(scope.mayAdministerProvider(any(), eq("999998"))).thenReturn(false);
            request.setParameter("provider_no", "999998");

            assertOutOfScope("update");

            verifyNoInteractions(logins);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "   ")
        void shouldRefuse_whenTheFormNamesNoProvider(String providerNo) {
            request.setParameter("provider_no", providerNo);

            assertOutOfScope("update");

            verifyNoInteractions(logins);
        }

        @Test
        void shouldRefuseToGiveTheLoginToAnotherProvider_forADelegatedAdministrator() {
            when(scope.isSuperAdmin(any())).thenReturn(false);
            request.setParameter("provider_no", "700999");

            assertOutOfScope("update");

            assertThat(login.getProviderNo()).isEqualTo("700123");
            verify(logins, never()).saveEntity(any());
            verifyNoInteractions(revocations);
        }

        @Test
        void shouldEndTheAccessUnderBothProviders_whenTheLoginGoesToAnother() throws Exception {
            request.setParameter("provider_no", "700999");

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            verify(revocations).revokeAfterAdminEdit(any(), eq(41), eq("700123"), eq("700999"));
        }

        @Test
        void shouldEndTheAccess_whenMfaChanges() throws Exception {
            request.setParameter("enableMfa", "1");

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            verify(revocations).revokeAfterAdminEdit(any(), eq(41), eq("700123"), eq("700123"));
        }

        @Test
        void shouldLeaveTheAccess_whenOnlyAnExpiryInTheFutureIsSet() throws Exception {
            assertThat(update()).isEqualTo(SecurityUpdateOutcome.SAVED);

            verifyNoInteractions(revocations);
        }

        @Test
        void shouldReportAFailureWithoutAnAuditRow_whenTheAccessCannotBeEnded() throws Exception {
            request.setParameter("enableMfa", "1");
            doThrow(new RuntimeException("FAKE failure")).when(revocations).revokeAfterAdminEdit(any(), any(), any(), any());

            assertThat(update()).isEqualTo(SecurityUpdateOutcome.FAILED);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            logActionMock.verifyNoInteractions();
        }

        /** The text of an exception can hold anything, a name included. */
        @Test
        void shouldLogTheTraceWithoutTheText_whenTheAccessCannotBeEnded() throws Exception {
            request.setParameter("enableMfa", "1");
            doThrow(new IllegalStateException("FAKE failure")).when(revocations)
                    .revokeAfterAdminEdit(any(), any(), any(), any());
            try (LogCapture logs = LogCapture.forLogger(LoginRecordController.class)) {
                update();

                assertThat(logs.messages()).singleElement().asString().doesNotContain("FAKE failure")
                        .startsWith("Security record update failed for securityNo=41: ")
                        .contains("java.lang.IllegalStateException");
                assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
            }
        }
    }

    @Nested
    @DisplayName("Deleting one")
    class Deleting {

        @BeforeEach
        void setUp() {
            when(scope.changeStaffLogin(any(), any())).thenAnswer(call -> call.<Supplier<?>>getArgument(1).get());
            request.setParameter("keyword", "41");
        }

        /** @return the message of the result page */
        private Object delete() throws Exception {
            assertThat(call("delete")).isEqualTo("admin/securitydelete");
            return request.getAttribute("msg");
        }

        @Test
        void shouldDeleteTheLoginWithItsGrantsAndWriteAnAuditRow_whenItIsInScope() throws Exception {
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            MockHttpSession session = (MockHttpSession) request.getSession();
            when(revocations.deleteLoginAndRevoke(user, 41, session)).thenReturn(login);

            assertThat(delete()).isEqualTo("Security entry deleted for user: pwlogin");

            // The service deletes the login and its grants in one transaction; a delete here would leave the grants.
            verify(logins, never()).remove(any());
            assertThat(session.isInvalid()).isFalse();
            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.DELETE, LogConst.CON_SECURITY, "41",
                    "192.0.2.10"));
        }

        @Test
        void shouldRefuse_whenTheProviderOfTheLoginIsOutOfScope() {
            when(scope.mayAdministerProvider(any(), eq("700123"))).thenReturn(false);

            assertOutOfScope("delete");

            verifyNoInteractions(revocations);
        }

        @ParameterizedTest
        @CsvSource({", No security identifier was provided.", "abc, Invalid security identifier.",
                "0, Invalid security identifier.", "999, Security entry not found."})
        void shouldDeleteNothing_whenNoLoginHasTheNumber(String keyword, String message) throws Exception {
            request.setParameter("keyword", keyword);

            assertThat(delete()).isEqualTo(message);

            verifyNoInteractions(revocations);
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldAllowAnotherTry_whenTheTransactionFails() throws Exception {
            when(revocations.deleteLoginAndRevoke(any(), eq(41), any())).thenThrow(new RuntimeException("FAKE failure"))
                    .thenReturn(login);

            assertThat(delete()).isEqualTo("Failed to delete security entry. Nothing was changed; try again.");
            logActionMock.verifyNoInteractions();

            assertThat(delete()).isEqualTo("Security entry deleted for user: pwlogin");
        }

        @Test
        void shouldReportTheMissingAuditRow_whenTheLoginIsDeletedAlready() throws Exception {
            when(revocations.deleteLoginAndRevoke(any(), eq(41), any())).thenReturn(login);
            logActionMock.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()))
                    .thenThrow(new RuntimeException("FAKE failure"));

            assertThat(delete()).isEqualTo("Security entry was deleted, but audit logging failed. Escalate for review.");
        }

        /** First the transaction fails, then the audit entry of the second try. */
        @Test
        void shouldLogTheTraceWithoutTheText_whenAStepFails() throws Exception {
            when(revocations.deleteLoginAndRevoke(any(), eq(41), any())).thenThrow(new IllegalStateException("FAKE failure"))
                    .thenReturn(login);
            logActionMock.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()))
                    .thenThrow(new IllegalArgumentException("FAKE failure"));
            try (LogCapture logs = LogCapture.forLogger(LoginRecordController.class)) {
                delete();
                delete();

                assertThat(logs.messages()).noneMatch(line -> line.contains("FAKE failure")).satisfiesExactly(
                        line -> assertThat(line).startsWith("Failed to delete security entry and revoke its access: ")
                                .contains("java.lang.IllegalStateException"),
                        line -> assertThat(line).startsWith("Audit log failed after security entry deletion: ")
                                .contains("java.lang.IllegalArgumentException"));
                assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
            }
        }

        @Test
        void shouldLeaveTheEncodingToThePage_forAUserNameWithMarkup() throws Exception {
            login.setUserName("O'Brien & <Co>");
            when(revocations.deleteLoginAndRevoke(any(), eq(41), any())).thenReturn(login);

            assertThat(delete()).isEqualTo("Security entry deleted for user: O'Brien & <Co>");
        }
    }
}
