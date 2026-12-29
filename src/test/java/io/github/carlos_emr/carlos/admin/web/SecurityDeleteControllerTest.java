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

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.config.MethodSecurityConfig;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SecurityDeleteController} covering privilege checks,
 * POST enforcement, successful delete, not-found, invalid ID, and DAO exception handling.
 *
 * @since 2026-04-11
 */
@DisplayName("SecurityDeleteController")
@Tag("unit")
@Tag("admin")
@Tag("security")
class SecurityDeleteControllerTest extends CarlosUnitTestBase {

    private AutoCloseable mocks;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private SecurityDao mockSecurityDao;
    @Mock private AccountAccessRevocationService mockRevocationService;
    @Mock private UserAdminTargetValidator mockTargetValidator;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(SecurityDao.class, mockSecurityDao);
        registerMock(AccountAccessRevocationService.class, mockRevocationService);
        registerMock(UserAdminTargetValidator.class, mockTargetValidator);
        when(mockTargetValidator.changeStaffLogin(any(), any()))
                .thenAnswer(call -> call.<java.util.function.Supplier<?>>getArgument(1).get());
        when(mockTargetValidator.mayAdministerProvider(any(), any())).thenReturn(true);

        // The real method security asks for the current page request.
        PageRequests.open(mockRequest, mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        PageRequests.clear();
        if (mocks != null) {
            mocks.close();
        }
    }

    private SecurityDeleteController createActionWithPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
            .thenReturn(true);
        mockRequest.setMethod("POST");
        return createAction();
    }

    private SecurityDeleteController createAction() {
        return new SecurityDeleteController(
                mockSecurityDao, mockTargetValidator,
                mockRevocationService);
    }

    @Nested
    @DisplayName("Privilege checks")
    class PrivilegeChecks {

        @Test
        @DisplayName("should throw SecurityException when both privileges are denied")
        void shouldThrowSecurityException_whenBothPrivilegesDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(false);

            mockRequest.setMethod("POST");

            SecurityDeleteController action = createAction();
            assertThatThrownBy(() -> action.execute(/*response:mockResponse*/ mockRequest)).isInstanceOf(SecurityException.class);
        }

        @Test
        @DisplayName("should pass when _admin w privilege is granted")
        void shouldPass_whenAdminPrivilegeGranted() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(false);
            mockRequest.setMethod("POST");

            SecurityDeleteController action = createAction();
            String result = action.execute(/*response:mockResponse*/ mockRequest);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should pass when _admin.userAdmin w privilege is granted")
        void shouldPass_whenUserAdminPrivilegeGranted() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");

            SecurityDeleteController action = createAction();
            String result = action.execute(/*response:mockResponse*/ mockRequest);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("Page servlet wiring")
    class PageServletWiring {

        @Test
        @DisplayName("should deny POST when Spring-built action lacks admin privilege")
        void shouldDenyPost_whenSpringBuiltActionLacksAdminPrivilege() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(false);

            MockHttpServletResponse answer = post();

            assertThat(answer.getStatus()).isEqualTo(403);
            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "w", null);
            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin.userAdmin", "w", null);
            verifyNoInteractions(mockSecurityDao, mockRevocationService);
        }

        @Test
        @DisplayName("should allow POST when Spring-built action has admin privilege")
        void shouldAllowPost_whenSpringBuiltActionHasAdminPrivilege() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);

            MockHttpServletResponse answer = post();

            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/securitydelete.jsp");
            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("No security identifier was provided.");
        }

        /** Lets the page servlet answer; Spring builds the controller with the beans of the application. */
        private MockHttpServletResponse post() throws Exception {
            // The servlet makes the request the current one itself.
            PageRequests.clear();
            try (AnnotationConfigApplicationContext application = methodSecurityContext();
                 PageServletFixture pages = new PageServletFixture(application, SecurityDeleteController.class)) {
                mockRequest = pages.request("POST", "/admin/SecurityDelete");
                return pages.send(mockRequest);
            }
        }
    }

    @Nested
    @DisplayName("Targeted method-security context")
    class TargetedMethodSecurityContext {

        @Test
        @DisplayName("should expose method-security beans and prototype action")
        void shouldExposeMethodSecurityBeans_andPrototypeAction() {
            try (AnnotationConfigApplicationContext context = methodSecurityContext(SecurityDeleteController.class)) {
                assertThat(context.getBeansOfType(MethodSecurityConfig.class)).isNotEmpty();
                assertThat(context.containsBean("carlosMethodSecurity")).isTrue();

                SecurityDeleteController firstAction = context.getBean(SecurityDeleteController.class);
                SecurityDeleteController secondAction = context.getBean(SecurityDeleteController.class);

                assertThat(firstAction).isNotSameAs(secondAction);

                mockRequest.setMethod("POST");
                assertThatThrownBy(() -> firstAction.execute(/*response:mockResponse*/ mockRequest))
                    .as("explicit admin guard must deny unauthenticated POST calls")
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin or _admin.userAdmin)");
            }
        }
    }

    private AnnotationConfigApplicationContext methodSecurityContext(Class<?>... controllers) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getBeanFactory().registerSingleton("securityInfoManager", mockSecurityInfoManager);
        context.getBeanFactory().registerSingleton("securityDao", mockSecurityDao);
        context.getBeanFactory().registerSingleton("accountAccessRevocationService", mockRevocationService);
        context.getBeanFactory().registerSingleton("userAdminTargetValidator", mockTargetValidator);
        context.register(MethodSecurityConfig.class, CarlosMethodSecurity.class);
        for (Class<?> controller : controllers) {
            context.register(controller);
        }
        context.refresh();
        return context;
    }

    @Nested
    @DisplayName("POST enforcement")
    class PostEnforcement {

        @Test
        @DisplayName("should return NONE with 405 error on GET request")
        void shouldReturnNone_whenGetRequest() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("GET");

            SecurityDeleteController action = createAction();
            String result = action.execute(/*response:mockResponse*/ mockRequest);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            assertThat(mockResponse.isCommitted()).isTrue();
            verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), any());
            verifyNoInteractions(mockSecurityDao, mockRevocationService);
        }
    }

    @Nested
    @DisplayName("Delete operations")
    class DeleteOperations {

        @Test
        @DisplayName("should delete entity and set success message when valid ID provided")
        void shouldDeleteEntity_whenValidIdProvided() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");
            MockHttpSession currentSession = (MockHttpSession) mockRequest.getSession(true);

            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockRevocationService.deleteLoginAndRevoke(mockLoggedInInfo, 42, currentSession))
                    .thenReturn(entity);

            String result = action.execute(/*response:mockResponse*/ mockRequest);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(currentSession.isInvalid()).isFalse();
            verify(mockRevocationService).deleteLoginAndRevoke(mockLoggedInInfo, 42, currentSession);
            verify(mockRevocationService, never()).revokeLogin(any(), any(), any(), any(), any());
            // The action only locks the row for the scope check; the delete itself goes through the
            // revocation service, so the row and its grants leave in one transaction.
            verify(mockSecurityDao).findForUpdate(42);
            verify(mockSecurityDao, never()).remove(any());
            logActionMock.verify(() -> LogAction.addLog(eq("doc1"), eq(LogConst.DELETE),
                    eq(LogConst.CON_SECURITY), eq("42"), anyString()));
            assertThat((String) mockRequest.getAttribute("msg"))
                .contains("Security entry deleted for user: testuser");
        }

        @Test
        @DisplayName("should set not-found message when entity does not exist")
        void shouldSetNotFoundMessage_whenEntityDoesNotExist() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "999");
            when(mockSecurityDao.findForUpdate(999)).thenReturn(null);

            action.execute(/*response:mockResponse*/ mockRequest);

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Security entry not found.");
            logActionMock.verifyNoInteractions();
            verifyNoInteractions(mockRevocationService);
        }

        @Test
        @DisplayName("should set error message when keyword is invalid integer")
        void shouldSetErrorMessage_whenKeywordIsInvalidInteger() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "abc");

            action.execute(/*response:mockResponse*/ mockRequest);

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Invalid security identifier.");
            verifyNoInteractions(mockRevocationService);
        }

        @Test
        @DisplayName("should set message when no keyword is provided")
        void shouldSetMessage_whenNoKeywordProvided() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();

            action.execute(/*response:mockResponse*/ mockRequest);

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("No security identifier was provided.");
        }

        @Test
        @DisplayName("should report a retryable failure and skip the delete audit when the transaction fails")
        void shouldReportRetryableFailure_whenDeleteTransactionThrows() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");
            Security deleted = mock(Security.class);
            when(deleted.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(deleted);
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any()))
                    .thenThrow(new RuntimeException("grant cleanup failed"))
                    .thenReturn(deleted);

            action.execute(/*response:mockResponse*/ mockRequest);

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Failed to delete security entry. Nothing was changed; try again.");
            logActionMock.verifyNoInteractions();

            // The row is still there after a rolled-back attempt, so the same request can be retried.
            mockRequest.removeAttribute("msg");
            action.execute(/*response:mockResponse*/ mockRequest);
            assertThat((String) mockRequest.getAttribute("msg")).isEqualTo("Security entry deleted for user: testuser");
            verify(mockRevocationService, org.mockito.Mockito.times(2)).deleteLoginAndRevoke(any(), eq(42), any());
        }

        @Test
        @DisplayName("should surface audit failure after successful delete")
        void shouldSurfaceAuditFailure_whenLogActionThrows() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");

            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any())).thenReturn(entity);

            logActionMock.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("audit failed"));

            action.execute(/*response:mockResponse*/ mockRequest);

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Security entry was deleted, but audit logging failed. Escalate for review.");
        }

        @Test
        @DisplayName("should not include HTML encoding in msg attribute (JSP handles encoding)")
        void shouldNotIncludeHtmlEncoding_inMsgAttribute() throws Exception {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");

            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("O'Brien & <Co>");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any())).thenReturn(entity);

            action.execute(/*response:mockResponse*/ mockRequest);

            String msg = (String) mockRequest.getAttribute("msg");
            assertThat(msg)
                .as("msg should contain raw username — the JSP is responsible for OWASP encoding")
                .contains("O'Brien & <Co>")
                .doesNotContain("&amp;")
                .doesNotContain("&lt;");
        }

        @Test
        @DisplayName("should throw SecurityException without removing when target provider is outside scope")
        void shouldThrowSecurityException_whenTargetProviderIsOutsideScope() {
            SecurityDeleteController action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");

            Security entity = mock(Security.class);
            when(entity.getProviderNo()).thenReturn("999998");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockTargetValidator.mayAdministerProvider(mockLoggedInInfo, "999998")).thenReturn(false);

            assertThatThrownBy(() -> action.execute(/*response:mockResponse*/ mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verify(mockSecurityDao, never()).remove(any());
            verifyNoInteractions(mockRevocationService);
        }
    }
}
