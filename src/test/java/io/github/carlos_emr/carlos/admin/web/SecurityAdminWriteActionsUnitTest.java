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
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletResponse;

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Regression tests for security-admin mutator actions that must require
 * admin write privilege.
 *
 * @since 2026-05-31
 */
@DisplayName("Security admin write 2Actions")
@Tag("unit")
@Tag("admin")
@Tag("security")
class SecurityAdminWriteActionsUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CarlosMethodSecurity methodSecurity;
    private SecurityDao securityDao;

    /**
     * Outcome of a POST that passed the admin write gate. SecurityUpdate2Action performs the edit
     * itself (#4225), so in this fixture it reaches the locked lookup of record 42, finds nothing
     * and refuses with its "conflict" view; SecurityAddSecurity2Action still only gates its JSP.
     */
    private static final String UPDATE_RECORD_MISSING = "conflict";

    @BeforeEach
    void setUpServletActionContext() {
        request = new MockHttpServletRequest();
        // SecurityUpdate2Action requires a parseable record id and the login's owner; the add
        // action ignores both.
        request.setParameter("security_no", "42");
        request.setParameter("provider_no", "999998");
        // The update is checked against the signed-in administrator, not admin write alone.
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        response = new MockHttpServletResponse();
        methodSecurity = mock(CarlosMethodSecurity.class);
        registerMock(CarlosMethodSecurity.class, methodSecurity);
        securityDao = createAndRegisterMock(SecurityDao.class);
        // An in-scope target, so the update reaches its locked lookup of record 42.
        UserAdminTargetValidator targetValidator = createAndRegisterMock(UserAdminTargetValidator.class);
        when(targetValidator.mayAdministerLogin(any(), anyInt())).thenReturn(true);
        when(targetValidator.mayAdministerProvider(any(), any())).thenReturn(true);
        createAndRegisterMock(AccountAccessRevocationService.class);
        registerMock(PlatformTransactionManager.class, new AbstractPlatformTransactionManager() {
            @Override protected Object doGetTransaction() { return new Object(); }
            @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
            @Override protected void doCommit(DefaultTransactionStatus status) { }
            @Override protected void doRollback(DefaultTransactionStatus status) { }
        });
        servletActionContextMock = org.mockito.Mockito.mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDownServletActionContext() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    static Stream<Arguments> writeActions() {
        return Stream.of(
            Arguments.of("SecurityAddSecurity2Action",
                    (Function<CarlosMethodSecurity, ActionSupport>) SecurityAddSecurity2Action::new,
                    ActionSupport.SUCCESS),
            Arguments.of("SecurityUpdate2Action",
                    (Function<CarlosMethodSecurity, ActionSupport>) SecurityAdminWriteActionsUnitTest::updateAction,
                    UPDATE_RECORD_MISSING)
        );
    }

    /** The injection constructor, given the registered scope validator and revocation service. */
    private static SecurityUpdate2Action updateAction(CarlosMethodSecurity methodSecurity) {
        return new SecurityUpdate2Action(methodSecurity, SpringUtils.getBean(UserAdminTargetValidator.class),
                SpringUtils.getBean(AccountAccessRevocationService.class));
    }

    static Stream<Arguments> springWiredActions() {
        return Stream.of(
            Arguments.of("SecurityAddSecurity2Action",
                    (Supplier<ActionSupport>) SecurityAddSecurity2Action::new, ActionSupport.SUCCESS),
            Arguments.of("SecurityUpdate2Action",
                    (Supplier<ActionSupport>) SecurityUpdate2Action::new, UPDATE_RECORD_MISSING)
        );
    }

    @ParameterizedTest(name = "{0} denies POST without admin write privilege")
    @MethodSource("writeActions")
    @DisplayName("should require admin write privilege for POST")
    void shouldRequireAdminWritePrivilege_forPost(
            String actionName, Function<CarlosMethodSecurity, ActionSupport> actionFactory, String ignored) {
        when(methodSecurity.hasAdminWrite()).thenReturn(false);
        request.setMethod("POST");
        ActionSupport action = actionFactory.apply(methodSecurity);

        assertThatThrownBy(action::execute)
                .as("%s should reject POST without admin write privilege", actionName)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("(_admin or _admin.userAdmin)");
        verify(methodSecurity).hasAdminWrite();
        verifyNoInteractions(securityDao);
    }

    @ParameterizedTest(name = "{0} allows POST with admin write privilege")
    @MethodSource("writeActions")
    @DisplayName("should proceed past the gate for POST after passing admin write privilege")
    void shouldProceedPastGate_forPostWithAdminWritePrivilege(
            String actionName, Function<CarlosMethodSecurity, ActionSupport> actionFactory,
            String expected) throws Exception {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        request.setMethod("POST");

        String result = actionFactory.apply(methodSecurity).execute();

        assertThat(result)
                .as("%s should allow POST after admin write privilege is granted", actionName)
                .isEqualTo(expected);
        verify(methodSecurity).hasAdminWrite();
    }

    @Test
    @DisplayName("SecurityUpdate2Action should look up the locked record after admin write privilege is granted")
    void shouldLookUpLockedRecord_forUpdatePostWithAdminWritePrivilege() throws Exception {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        request.setMethod("POST");

        String result = updateAction(methodSecurity).execute();

        assertThat(result).isEqualTo(UPDATE_RECORD_MISSING);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(securityDao).findForUpdate(42);
    }

    @ParameterizedTest(name = "{0} resolves CarlosMethodSecurity from SpringUtils")
    @MethodSource("springWiredActions")
    @DisplayName("should use default constructor Spring wiring")
    void shouldUseSpringWiring_forDefaultConstructor(
            String actionName, Supplier<ActionSupport> actionFactory, String expected) throws Exception {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        request.setMethod("POST");

        String result = actionFactory.get().execute();

        assertThat(result)
                .as("%s should use the registered CarlosMethodSecurity bean", actionName)
                .isEqualTo(expected);
        verify(methodSecurity).hasAdminWrite();
    }

    @ParameterizedTest(name = "SecurityUpdate2Action rejects security_no \"{0}\"")
    @ValueSource(strings = {"", "   ", "abc", "0", "-1", "12a", "99999999999"})
    @DisplayName("should reject update POST with 400 when security_no is not a positive integer")
    void shouldRejectUpdatePost_whenSecurityNoIsNotAPositiveInteger(String securityNo) throws Exception {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("security_no", securityNo);

        String result = updateAction(methodSecurity).execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage())
                .isEqualTo("security_no is required and must be a positive integer");
        verifyNoInteractions(securityDao);
    }

    @Test
    @DisplayName("should reject update POST with 400 when security_no is absent")
    void shouldRejectUpdatePost_whenSecurityNoIsAbsent() throws Exception {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        request.setMethod("POST");
        request.removeParameter("security_no");

        String result = updateAction(methodSecurity).execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @ParameterizedTest(name = "{0} rejects GET with 405 when admin write is granted")
    @MethodSource("writeActions")
    @DisplayName("should reject GET after passing admin write privilege")
    void shouldRejectGet_whenAdminWritePrivilegeGranted(
            String actionName, Function<CarlosMethodSecurity, ActionSupport> actionFactory, String ignored) throws Exception {
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        request.setMethod("GET");

        String result = actionFactory.apply(methodSecurity).execute();

        assertThat(result)
                .as("%s should not render a result view for rejected GET", actionName)
                .isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus())
                .as("%s should send 405 for GET", actionName)
                .isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(methodSecurity).hasAdminWrite();
        verifyNoInteractions(securityDao);
    }
}
