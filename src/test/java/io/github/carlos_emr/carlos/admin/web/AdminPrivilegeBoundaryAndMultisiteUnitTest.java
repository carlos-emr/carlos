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

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.MfaController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Security boundary unit tests across admin role/provider/group/MFA/preference actions
 * covering #6546, #6603, #6612, #6726, and #6811.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("web")
@Tag("security")
@Tag("admin")
@DisplayName("Admin privilege ceiling, multisite scope, and preference security")
@Isolated("Temporarily sets multisites property")
class AdminPrivilegeBoundaryAndMultisiteUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private UserAdminTargetValidator targetValidator;
    private SecuserroleDao secuserroleDao;
    private LoggedInInfo actor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    private String previousMultisites;

    @BeforeEach
    void setUp() {
        previousMultisites = CarlosProperties.getInstance().getProperty("multisites");
        CarlosProperties.getInstance().setProperty("multisites", "on");

        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        targetValidator = createAndRegisterMock(UserAdminTargetValidator.class);
        when(targetValidator.changeStaffLogin(any(), any()))
                .thenAnswer(call -> call.<java.util.function.Supplier<?>>getArgument(1).get());
        secuserroleDao = createAndRegisterMock(SecuserroleDao.class);
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("100");

        request = new MockHttpServletRequest("POST", "/admin/test");
        response = new MockHttpServletResponse();
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(actor);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        if (previousMultisites == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", previousMultisites);
        }
    }

    @Nested
    @DisplayName("Provider, site, group, view-gate, and MFA scope checks")
    class TargetAndSiteBoundaries {

        /** The two forms of a provider record with their real checks. Nothing is stored. */
        private ProviderRecordController forms(ProviderRecordService records) {
            ProviderNumberValidator numbers = createAndRegisterMock(ProviderNumberValidator.class);
            when(numbers.isValid("200")).thenReturn(true);
            when(numbers.isValidExisting("200")).thenReturn(true);
            when(createAndRegisterMock(ProviderDao.class).getProvider("200")).thenAnswer(call -> new Provider("200"));
            when(targetValidator.mayAdministerProvider(actor, "200")).thenReturn(true);
            request.setParameter("provider_no", "200");
            return newController(ProviderRecordController.class, records);
        }

        @ParameterizedTest
        @ValueSource(strings = {"add", "update"})
        void shouldRefuseCrossSiteSites_inProviderAddAndProviderUpdate(String handler) {
            ProviderRecordService records = mock(ProviderRecordService.class);
            ProviderRecordController controller = forms(records);
            when(targetValidator.mayAssignSites(actor, List.of(1, 2))).thenReturn(false);
            request.setParameter("sites", "1", "2");

            assertThatThrownBy(() -> PageRequests.call(controller, handler, request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verifyNoInteractions(records);
        }

        @Test
        void shouldRefuseOutOfScopeProvider_inViewGatesAndMfaReset() {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            when(targetValidator.mayAdministerProvider(actor, "999998")).thenReturn(false);

            request.setMethod("GET");
            request.setParameter("keyword", "999998");
            assertThatThrownBy(() -> PageRequests.call(newController(ProviderRecordController.class,
                    mock(ProviderRecordService.class)), "showEditForm", request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

            SecurityManager securityManager = mock(SecurityManager.class);
            io.github.carlos_emr.carlos.security.AccountAccessRevocationService revocations =
                    mock(io.github.carlos_emr.carlos.security.AccountAccessRevocationService.class);
            Security adminSec = new Security();
            adminSec.setProviderNo("999998");
            when(securityManager.find(actor, 42)).thenReturn(adminSec);

            request.setMethod("POST");
            request.setParameter("method", MfaController.METHOD_RESET_MFA);
            request.setParameter("securityId", "42");
            MfaController mfaAction = new MfaController(
                    securityManager, securityInfoManager, revocations, targetValidator);

            assertThatThrownBy(() -> mfaAction.execute(request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verifyNoInteractions(revocations);
        }

        @Test
        void shouldRefuseOutOfScopeProvider_inProviderUpdate() {
            ProviderRecordService records = mock(ProviderRecordService.class);
            ProviderRecordController controller = forms(records);
            when(targetValidator.mayAdministerProvider(actor, "999")).thenReturn(false);
            request.setParameter("provider_no", "999");

            assertThatThrownBy(() -> PageRequests.call(controller, "update", request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verifyNoInteractions(records);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/admin/ProviderAddARecord", "/admin/ProviderUpdate"})
        void shouldAnswerBadRequest_forASiteThatIsNoNumber(String address) throws Exception {
            when(securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", "w", null)).thenReturn(true);
            ProviderRecordService records = mock(ProviderRecordService.class);
            ProviderRecordController controller = forms(records);
            try (PageServletFixture servlet =
                         PageServletFixture.with(securityInfoManager, ProviderRecordController.class, () -> controller)) {
                MockHttpServletRequest sent = servlet.signedIn("POST", address);
                sent.setParameter("provider_no", "200");
                sent.setParameter("sites", "not-a-number");

                assertThat(servlet.send(sent).getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            }
            verifyNoInteractions(records);
        }

        @Test
        void shouldAcceptTheOwnSites_inProviderAddAndProviderUpdate() throws Exception {
            ProviderRecordService records = mock(ProviderRecordService.class);
            ProviderRecordController controller = forms(records);
            when(targetValidator.mayAssignSites(actor, List.of(1))).thenReturn(true);
            request.setParameter("sites", "", "1");

            assertThat(PageRequests.call(controller, "add", request, response)).isEqualTo("admin/providerAddRecordSaved");
            assertThat(PageRequests.call(controller, "update", request, response)).isEqualTo("admin/providerupdate");

            // No box is ticked.
            when(targetValidator.mayAssignSites(actor, List.of())).thenReturn(true);
            request.setParameter("sites", "");
            assertThat(PageRequests.call(controller, "add", request, response)).isEqualTo("admin/providerAddRecordSaved");
            assertThat(PageRequests.call(controller, "update", request, response)).isEqualTo("admin/providerupdate");
        }
    }
}
