/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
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

import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.spring.StrutsSpringObjectFactory;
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
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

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
 * Unit tests for {@link SecurityDelete2Action} covering privilege checks,
 * POST enforcement, successful delete, not-found, invalid ID, and DAO exception handling.
 *
 * @since 2026-04-11
 */
@DisplayName("SecurityDelete2Action")
@Tag("unit")
@Tag("admin")
@Tag("security")
class SecurityDelete2ActionUnitTest extends CarlosUnitTestBase {

    private static final Path STRUTS_CONFIG = Path.of("src", "main", "webapp", "WEB-INF", "classes", "struts.xml");
    private static final int MAX_PARENT_SEARCH_DEPTH = 8;

    private AutoCloseable mocks;
    private MockedStatic<ServletActionContext> servletActionContextMock;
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

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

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
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    private SecurityDelete2Action createActionWithPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
            .thenReturn(true);
        mockRequest.setMethod("POST");
        return createAction();
    }

    private SecurityDelete2Action createAction() {
        return new SecurityDelete2Action(
                mockSecurityDao, new CarlosMethodSecurity(mockSecurityInfoManager), mockTargetValidator,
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

            SecurityDelete2Action action = createAction();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }

        @Test
        @DisplayName("should pass when _admin w privilege is granted")
        void shouldPass_whenAdminPrivilegeGranted() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(false);
            mockRequest.setMethod("POST");

            SecurityDelete2Action action = createAction();
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }

        @Test
        @DisplayName("should pass when _admin.userAdmin w privilege is granted")
        void shouldPass_whenUserAdminPrivilegeGranted() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");

            SecurityDelete2Action action = createAction();
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("Spring object factory wiring")
    class SpringObjectFactoryWiring {

        @Test
        @DisplayName("should deny POST when Spring-built action lacks admin privilege")
        void shouldDenyPost_whenSpringBuiltActionLacksAdminPrivilege() throws Exception {
            mockRequest.setMethod("POST");
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(false);

            try (AnnotationConfigApplicationContext context = methodSecurityComponentScanContext()) {
                StrutsSpringObjectFactory objectFactory = new StrutsSpringObjectFactory();
                objectFactory.setApplicationContext(context);
                Object action = objectFactory.buildBean(
                    SecurityDelete2Action.SPRING_BEAN_NAME, Map.of(), false);

                assertThat(action).isInstanceOf(SecurityDelete2Action.class);
                assertThatThrownBy(((SecurityDelete2Action) action)::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin or _admin.userAdmin)");
                verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "w", null);
                verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin.userAdmin", "w", null);
                verifyNoInteractions(mockSecurityDao, mockRevocationService);
            }
        }

        @Test
        @DisplayName("should allow POST when Spring-built action has admin privilege")
        void shouldAllowPost_whenSpringBuiltActionHasAdminPrivilege() throws Exception {
            mockRequest.setMethod("POST");
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);

            try (AnnotationConfigApplicationContext context = methodSecurityComponentScanContext()) {
                SecurityDelete2Action action = context.getBean(
                    SecurityDelete2Action.SPRING_BEAN_NAME, SecurityDelete2Action.class);

                String result = action.execute();

                assertThat(result).isEqualTo(ActionSupport.SUCCESS);
                assertThat((String) mockRequest.getAttribute("msg"))
                    .isEqualTo("No security identifier was provided.");
            }
            assertThat(hasStrutsConstant("struts.objectFactory", "spring"))
                .as("SecurityDelete2Action depends on Struts obtaining actions from Spring")
                .isTrue();
        }

        @Test
        @DisplayName("should build Struts action class through Spring object factory")
        void shouldBuildStrutsActionClass_throughSpringObjectFactory() throws Exception {
            mockRequest.setMethod("POST");
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull()))
                .thenReturn(false);

            try (AnnotationConfigApplicationContext context = methodSecurityComponentScanContext()) {
                StrutsSpringObjectFactory objectFactory = new StrutsSpringObjectFactory();
                objectFactory.setApplicationContext(context);
                Object action = objectFactory.buildBean(
                    SecurityDelete2Action.SPRING_BEAN_NAME, Map.of(), false);

                assertThat(action).isInstanceOf(SecurityDelete2Action.class);
                assertThatThrownBy(((SecurityDelete2Action) action)::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin or _admin.userAdmin)");
                verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "w", null);
                verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin.userAdmin", "w", null);
                verifyNoInteractions(mockSecurityDao, mockRevocationService);
            }
        }

        private boolean hasStrutsConstant(String name, String value) throws Exception {
            NodeList constants = parseStrutsConfig().getElementsByTagName("constant");
            for (int i = 0; i < constants.getLength(); i++) {
                Element constant = (Element) constants.item(i);
                if (name.equals(constant.getAttribute("name"))
                        && value.equals(constant.getAttribute("value"))) {
                    return true;
                }
            }
            return false;
        }

        private Document parseStrutsConfig() throws Exception {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setValidating(false);
            dbf.setNamespaceAware(false);
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            // Struts config files declare a DOCTYPE; external DTD loading and all
            // external entities stay disabled above, and the resolver below returns
            // an empty local source so the parser never performs network access.
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);
            DocumentBuilder db = dbf.newDocumentBuilder();
            db.setEntityResolver((_publicId, _systemId) -> new InputSource(new StringReader("")));

            try (InputStream in = Files.newInputStream(resolveProjectPath(STRUTS_CONFIG))) {
                return db.parse(in);
            }
        }

        private static Path resolveProjectPath(Path relativePath) {
            Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
            int checked = 0;
            while (current != null && checked < MAX_PARENT_SEARCH_DEPTH) {
                Path candidate = current.resolve(relativePath);
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
                current = current.getParent();
                checked++;
            }
            throw new IllegalStateException(
                "Unable to locate " + relativePath + " in " + MAX_PARENT_SEARCH_DEPTH
                + " ancestor directories of " + System.getProperty("user.dir"));
        }
    }

    @Nested
    @DisplayName("Targeted method-security context")
    class TargetedMethodSecurityContext {

        @Test
        @DisplayName("should expose method-security beans and proxied prototype action")
        void shouldExposeMethodSecurityBeans_andProxiedPrototypeAction() {
            try (AnnotationConfigApplicationContext context = methodSecurityComponentScanContext()) {
                assertThat(context.getBeansOfType(MethodSecurityConfig.class)).isNotEmpty();
                assertThat(context.containsBean("carlosMethodSecurity")).isTrue();
                assertThat(context.containsBean(SecurityDelete2Action.SPRING_BEAN_NAME)).isTrue();

                Object firstAction = context.getBean(SecurityDelete2Action.SPRING_BEAN_NAME);
                Object secondAction = context.getBean(SecurityDelete2Action.SPRING_BEAN_NAME);

                assertThat(firstAction).isInstanceOf(SecurityDelete2Action.class);
                assertThat(secondAction).isInstanceOf(SecurityDelete2Action.class);
                assertThat(firstAction).isNotSameAs(secondAction);

                mockRequest.setMethod("POST");
                assertThatThrownBy(((SecurityDelete2Action) firstAction)::execute)
                    .as("explicit admin guard must deny unauthenticated POST calls")
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin or _admin.userAdmin)");
            }
        }
    }

    private AnnotationConfigApplicationContext methodSecurityComponentScanContext() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getBeanFactory().registerSingleton("securityInfoManager", mockSecurityInfoManager);
        context.getBeanFactory().registerSingleton("securityDao", mockSecurityDao);
        context.getBeanFactory().registerSingleton("accountAccessRevocationService", mockRevocationService);
        context.getBeanFactory().registerSingleton("userAdminTargetValidator", mockTargetValidator);
        context.register(MethodSecurityConfig.class, CarlosMethodSecurity.class, SecurityDelete2Action.class);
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

            SecurityDelete2Action action = createAction();
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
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
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");
            MockHttpSession currentSession = (MockHttpSession) mockRequest.getSession(true);

            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockRevocationService.deleteLoginAndRevoke(mockLoggedInInfo, 42, currentSession))
                    .thenReturn(entity);

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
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
        @DisplayName("should not report or audit deletion when another request already removed the row")
        void shouldNotReportSuccess_whenRowDisappearsBeforeRemoval() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");
            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            // The revocation service's own locked read finds nothing left to delete.
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any())).thenReturn(null);

            action.execute();

            assertThat(mockRequest.getAttribute("msg")).isEqualTo("Security entry not found.");
            verify(mockSecurityDao, never()).remove(any());
            verify(mockSecurityDao, never()).remove((Object) 42);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should set not-found message when entity does not exist")
        void shouldSetNotFoundMessage_whenEntityDoesNotExist() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "999");
            when(mockSecurityDao.findForUpdate(999)).thenReturn(null);

            action.execute();

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Security entry not found.");
            logActionMock.verifyNoInteractions();
            verifyNoInteractions(mockRevocationService);
        }

        @Test
        @DisplayName("should set error message when keyword is invalid integer")
        void shouldSetErrorMessage_whenKeywordIsInvalidInteger() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "abc");

            action.execute();

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Invalid security identifier.");
            verifyNoInteractions(mockRevocationService);
        }

        @Test
        @DisplayName("should set message when no keyword is provided")
        void shouldSetMessage_whenNoKeywordProvided() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();

            action.execute();

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("No security identifier was provided.");
        }

        @Test
        @DisplayName("should report a retryable failure and skip the delete audit when the transaction fails")
        void shouldReportRetryableFailure_whenDeleteTransactionThrows() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");
            Security deleted = mock(Security.class);
            when(deleted.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(deleted);
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any()))
                    .thenThrow(new RuntimeException("grant cleanup failed"))
                    .thenReturn(deleted);

            action.execute();

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Failed to delete security entry. Nothing was changed; try again.");
            logActionMock.verifyNoInteractions();

            // The row is still there after a rolled-back attempt, so the same request can be retried.
            mockRequest.removeAttribute("msg");
            action.execute();
            assertThat((String) mockRequest.getAttribute("msg")).isEqualTo("Security entry deleted for user: testuser");
            verify(mockRevocationService, org.mockito.Mockito.times(2)).deleteLoginAndRevoke(any(), eq(42), any());
        }

        @Test
        @DisplayName("should surface audit failure after successful delete")
        void shouldSurfaceAuditFailure_whenLogActionThrows() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");

            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("testuser");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any())).thenReturn(entity);

            logActionMock.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("audit failed"));

            action.execute();

            assertThat((String) mockRequest.getAttribute("msg"))
                .isEqualTo("Security entry was deleted, but audit logging failed. Escalate for review.");
        }

        @Test
        @DisplayName("should not include HTML encoding in msg attribute (JSP handles encoding)")
        void shouldNotIncludeHtmlEncoding_inMsgAttribute() throws Exception {
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");

            Security entity = mock(Security.class);
            when(entity.getUserName()).thenReturn("O'Brien & <Co>");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockRevocationService.deleteLoginAndRevoke(any(), eq(42), any())).thenReturn(entity);

            action.execute();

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
            SecurityDelete2Action action = createActionWithPrivilege();
            mockRequest.setParameter("keyword", "42");

            Security entity = mock(Security.class);
            when(entity.getProviderNo()).thenReturn("999998");
            when(mockSecurityDao.findForUpdate(42)).thenReturn(entity);
            when(mockTargetValidator.mayAdministerProvider(mockLoggedInInfo, "999998")).thenReturn(false);

            assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verify(mockSecurityDao, never()).remove(any());
            verifyNoInteractions(mockRevocationService);
        }
    }
}
