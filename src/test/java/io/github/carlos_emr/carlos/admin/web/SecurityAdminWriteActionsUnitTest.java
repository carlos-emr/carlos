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

import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import jakarta.servlet.http.HttpServletResponse;

import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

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

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager rights;

    @BeforeEach
    void setUpCurrentRequest() {
        request = new MockHttpServletRequest();
        io.github.carlos_emr.carlos.utility.LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),
                mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class));
        response = new MockHttpServletResponse();
        rights = createAndRegisterMock(SecurityInfoManager.class);
        registerMock(SecurityRecordUpdateService.class, mock(SecurityRecordUpdateService.class));
        registerMock(UserAdminTargetValidator.class, mock(UserAdminTargetValidator.class));
    }

    static Stream<Arguments> writeActions() {
        return Stream.of(
            Arguments.of("SecurityAddSecurityController",
                    (Supplier<PageSupport>) SecurityAddSecurityController::new),
            Arguments.of("SecurityUpdateController",
                    (Supplier<PageSupport>) () -> new SecurityUpdateController(mock(SecurityRecordUpdateService.class),
                                    mock(UserAdminTargetValidator.class)))
        );
    }

    static Stream<Arguments> springWiredActions() {
        return Stream.of(
            Arguments.of("SecurityAddSecurityController",
                    (Supplier<PageSupport>) () -> newController(SecurityAddSecurityController.class)),
            Arguments.of("SecurityUpdateController",
                    (Supplier<PageSupport>) () -> newController(SecurityUpdateController.class))
        );
    }

    @ParameterizedTest(name = "{0} denies POST without admin write privilege")
    @MethodSource("writeActions")
    @DisplayName("should require admin write privilege for POST")
    void shouldRequireAdminWritePrivilege_forPost(
            String actionName, Supplier<PageSupport> actionFactory) {
        request.setMethod("POST");
        PageSupport action = actionFactory.get();

        assertThatThrownBy(() -> PageRequests.answer(action, "execute", rights, request, response))
                .as("%s should reject POST without admin write privilege", actionName)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verify(rights).hasPrivilege(any(), eq("_admin"), eq("w"), isNull());
        verify(rights).hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull());
    }

    @ParameterizedTest(name = "{0} allows POST with admin write privilege")
    @MethodSource("writeActions")
    @DisplayName("should return success for POST after passing admin write privilege")
    void shouldReturnSuccess_forPostWithAdminWritePrivilege(
            String actionName, Supplier<PageSupport> actionFactory) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull())).thenReturn(true);
        request.setMethod("POST");

        String result = PageRequests.answer(actionFactory.get(), "execute", rights, request, response);

        assertThat(result)
                .as("%s should allow POST after admin write privilege is granted", actionName)
                .isEqualTo(PageSupport.SUCCESS);
        verify(rights).hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull());
    }

    @ParameterizedTest(name = "{0} finds its services through SpringUtils")
    @MethodSource("springWiredActions")
    @DisplayName("should use default constructor Spring wiring")
    void shouldUseSpringWiring_forDefaultConstructor(
            String actionName, Supplier<PageSupport> actionFactory) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull())).thenReturn(true);
        request.setMethod("POST");

        String result = PageRequests.answer(actionFactory.get(), "execute", rights, request, response);

        assertThat(result)
                .as("%s should find its services among the registered beans", actionName)
                .isEqualTo(PageSupport.SUCCESS);
        verify(rights).hasPrivilege(any(), eq("_admin.userAdmin"), eq("w"), isNull());
    }

    @ParameterizedTest(name = "{0} rejects GET with 405 when admin write is granted")
    @MethodSource("writeActions")
    @DisplayName("should reject GET whatever rights the user has")
    void shouldRejectGet_whenAdminWritePrivilegeGranted(
            String actionName, Supplier<PageSupport> actionFactory) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        request.setMethod("GET");

        String result = PageRequests.answer(actionFactory.get(), "execute", rights, request, response);

        assertThat(result)
                .as("%s should not render a result view for rejected GET", actionName)
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus())
                .as("%s should send 405 for GET", actionName)
                .isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        // The method is refused before the right is asked: the answer is the same for everyone.
        verifyNoInteractions(rights);
    }
}
