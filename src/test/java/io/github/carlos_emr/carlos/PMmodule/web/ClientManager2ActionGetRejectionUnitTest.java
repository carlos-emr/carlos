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
package io.github.carlos_emr.carlos.PMmodule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.Stream;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientRestrictionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Client management refuses each of its writes (admissions, discharges, referrals, service
 * restrictions and joint admissions) unless the request is a POST, before any manager is touched,
 * and still opens the client page and its program pickers on GET. FAKE ids only.
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("pmmodule")
@Tag("security")
@DisplayName("PMM client management: writes need POST")
class ClientManager2ActionGetRejectionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private AdmissionManager admissionManager;
    private ClientManager clientManager;
    private ClientRestrictionManager clientRestrictionManager;
    private ProgramManager programManager;

    @BeforeEach
    void setUp() {
        // The action resolves its collaborators in field initializers; a plain mock of each is
        // enough, and the write-side managers are kept to prove nothing reached them.
        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(invocation -> mockedBeans.computeIfAbsent(invocation.getArgument(0),
                        type -> mock((Class<?>) type)));
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_pmm_management"), eq("w"), any()))
                .thenReturn(true);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        admissionManager = createAndRegisterMock(AdmissionManager.class);
        clientManager = createAndRegisterMock(ClientManager.class);
        clientRestrictionManager = createAndRegisterMock(ClientRestrictionManager.class);
        programManager = createAndRegisterMock(ProgramManager.class);

        request = new MockHttpServletRequest("GET", "/carlos/PMmodule/ClientManager");
        request.setContextPath("/carlos");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        request.getSession().setAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY, loggedInInfo);
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        servletActionContextMock.close();
    }

    /**
     * The write methods, spelled out here rather than read from
     * {@code ClientManager2Action.POST_ONLY_METHODS}: a method source runs before
     * {@code @BeforeEach} mocks SpringUtils, and reading the action's static field there would
     * initialize the class, whose static DAO fields then call the real SpringUtils with no bean
     * factory and leave the class unusable for every later test in the JVM.
     * {@link #shouldListEveryWriteHere_forTheActionsOwnSet()} keeps the two lists equal.
     */
    private static final List<String> WRITE_METHODS = List.of(
            "admit", "discharge", "discharge_community", "override_restriction", "refer",
            "remove_joint_admission", "save_joint_admission", "service_restrict", "terminate_early");

    static Stream<String> writeMethods() {
        return WRITE_METHODS.stream();
    }

    @Test
    void shouldListEveryWriteHere_forTheActionsOwnSet() {
        // SpringUtils is mocked by now, so the action's class may be initialized here.
        assertThat(WRITE_METHODS).containsExactlyInAnyOrderElementsOf(ClientManager2Action.POST_ONLY_METHODS);
    }

    @Test
    void shouldListTheSameWritesInTheFilter_forTheClientManagerRoute() {
        // The filter keeps its own copy of the list: referencing this action from the filter would
        // initialize its static SpringUtils fields when the filter loads, before Spring is up. The
        // contract test proves the filter's values are refused here; this proves none is missing.
        assertThat(HttpMethodGuardFilter.MUTATOR_METHOD_VALUES_BY_ROUTE.get("/PMmodule/ClientManager"))
                .containsExactlyInAnyOrderElementsOf(ClientManager2Action.POST_ONLY_METHODS);
    }

    @ParameterizedTest(name = "method={0} on GET and HEAD")
    @MethodSource("writeMethods")
    void shouldRefuseAWrite_whenTheRequestIsNotAPost(String method) {
        for (String verb : List.of("GET", "HEAD")) {
            request.setMethod(verb);
            request.setParameter("method", method);
            // Everything each write would need, so only the request method can stop it.
            request.setParameter("id", "20");
            request.setParameter("clientId", "20");
            request.setParameter("restrictionId", "70");
            request.setParameter("admissionId", "40");
            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ClientManager2Action().execute();

            assertThat(result).as("%s method=%s", verb, method).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).as("%s method=%s", verb, method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(admissionManager, clientManager, clientRestrictionManager, programManager);
    }

    @Test
    void shouldEndTheRestriction_whenTerminateEarlyIsAPost() {
        request.setMethod("POST");
        request.setParameter("method", "terminate_early");
        request.setParameter("restrictionId", "70");
        ClientManager2Action action = spy(new ClientManager2Action());
        doReturn("edit").when(action).edit();

        String result = action.execute();

        verify(clientRestrictionManager).terminateEarly(70, "999998");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(result).isEqualTo("edit");
    }

    @ParameterizedTest(name = "method={0} opens on GET")
    @ValueSource(strings = {"edit", "admit_select_program", "discharge_select_program", "refer_select_program",
            "restrict_select_program", "view_admission"})
    void shouldNotRefuse_whenAReadIsAGet(String method) {
        request.setParameter("method", method);
        request.setParameter("id", "20");

        // The read itself may stop on the bare mocks; only the method guard is under test here.
        try {
            new ClientManager2Action().execute();
        } catch (RuntimeException ignored) {
            // past the guard
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Allow")).isNull();
    }
}
