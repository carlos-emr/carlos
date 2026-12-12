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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.exception.ServiceRestrictionException;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientRestriction;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientRestrictionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.web.formbean.ClientManagerFormBean;
import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Client management refuses each of its writes (referrals and service restrictions) unless the
 * request is a POST, before any manager is touched, answers the retired admission names with 410
 * whatever the method, and still opens the client page and its program pickers on GET. FAKE ids
 * only.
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
    private ClientManager clientManager;
    private ClientRestrictionManager clientRestrictionManager;
    private ProgramManager programManager;
    private SecurityInfoManager securityInfoManager;

    @BeforeEach
    void setUp() {
        // The action resolves its collaborators in field initializers; a plain mock of each is
        // enough, and the write-side managers are kept to prove nothing reached them.
        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(invocation -> mockedBeans.computeIfAbsent(invocation.getArgument(0),
                        type -> mock((Class<?>) type)));
        securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_pmm_management"), eq("w"), any()))
                .thenReturn(true);
        registerMock(SecurityInfoManager.class, securityInfoManager);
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
            "override_restriction", "refer", "service_restrict", "terminate_early");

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

    @ParameterizedTest(name = "method={0} on GET, HEAD and PUT")
    @MethodSource("writeMethods")
    void shouldRefuseAWrite_whenTheRequestIsNotAPost(String method) {
        for (String verb : List.of("GET", "HEAD", "PUT")) {
            request.setMethod(verb);
            request.setParameter("method", method);
            // Everything each write would need, so only the request method can stop it.
            request.setParameter("id", "20");
            request.setParameter("clientId", "20");
            request.setParameter("restrictionId", "70");
            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ClientManager2Action().execute();

            assertThat(result).as("%s method=%s", verb, method).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).as("%s method=%s", verb, method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(clientManager, clientRestrictionManager, programManager);
    }

    @Test
    void shouldRefuseTheWrite_whenTheErrorResponseCannotBeSent() throws IOException {
        request.setMethod("PUT");
        request.setParameter("method", "terminate_early");
        request.setParameter("restrictionId", "70");
        MockHttpServletResponse disconnectedResponse = spy(response);
        doThrow(new IOException("Synthetic response write failure"))
                .when(disconnectedResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(disconnectedResponse);

        assertThat(new ClientManager2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(disconnectedResponse.getHeader("Allow")).isEqualTo("POST");
        verify(disconnectedResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(clientManager, clientRestrictionManager, programManager);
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

    @ParameterizedTest(name = "retired method={0} on {1}")
    @CsvSource({"admit,GET", "admit,POST", "discharge,GET", "discharge,POST", "view_admission,GET",
            "save_joint_admission,POST", "admit_select_program,GET"})
    void shouldAnswerGone_whenARetiredAdmissionMethodIsRequested(String method, String verb) {
        // Retired before the POST check: the client is told the feature is gone, not to repost.
        request.setMethod(verb);
        request.setParameter("method", method);
        request.setParameter("id", "20");

        assertThat(new ClientManager2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_GONE);
        assertThat(response.getHeader("Allow")).isNull();
        verifyNoInteractions(clientManager, clientRestrictionManager, programManager);
    }

    @Test
    void shouldAttributeTheReferralToTheSignedInProvider_whenAnAuthenticatedUserPosts() throws Exception {
        ClientManager2Action action = prepareAuthenticatedPost("refer");
        ClientReferral referral = new ClientReferral();
        action.setReferral(referral);
        Program program = action.getProgram();
        when(programManager.getProgram(10)).thenReturn(program);

        assertThat(action.execute()).isEqualTo("edit");

        verify(clientManager).processReferral(referral);
        assertThat(referral.getProviderNo()).isEqualTo("999998");
        assertThat(referral.getClientId()).isEqualTo(20L);
        assertThat(referral.getProgramId()).isEqualTo(10L);
    }

    @Test
    void shouldSaveTheRestrictionForTheSelectedClientAndProgram_whenAnAuthenticatedUserPosts() throws Exception {
        ClientManager2Action action = prepareAuthenticatedPost("service_restrict");
        ProgramClientRestriction restriction = new ProgramClientRestriction();
        action.setServiceRestriction(restriction);
        action.setServiceRestrictionLength(2);

        assertThat(action.execute()).isEqualTo("edit");

        verify(clientRestrictionManager).saveClientRestriction(restriction);
        assertThat(restriction.getProviderNo()).isEqualTo("999998");
        assertThat(restriction.getDemographicNo()).isEqualTo(20);
        assertThat(restriction.getProgramId()).isEqualTo(10);
    }

    @Test
    void shouldOfferTheOverride_whenAPostedReferralMeetsAServiceRestriction() throws Exception {
        CaseManagementManager caseManager = createAndRegisterMock(CaseManagementManager.class);
        when(caseManager.hasAccessRight("Service restriction override on referral", "access", "999998", "20", "10"))
                .thenReturn(true);
        ClientManager2Action action = prepareAuthenticatedPost("refer");
        doReturn("Client restricted").when(action).getText(eq("refer.service_restricted"), any(String[].class));
        ClientReferral referral = new ClientReferral();
        action.setReferral(referral);
        Program program = action.getProgram();
        when(programManager.getProgram(10)).thenReturn(program);
        ProgramClientRestriction restriction = new ProgramClientRestriction();
        restriction.setComments("FAKE restriction");
        restriction.setProvider(new Provider());
        doThrow(new ServiceRestrictionException(restriction)).when(clientManager).processReferral(referral);

        assertThat(action.execute()).isEqualTo("edit");

        assertThat(action.getServiceRestriction()).isSameAs(restriction);
        assertThat(request.getAttribute("hasOverridePermission")).isEqualTo(Boolean.TRUE);
        assertThat(action.getActionMessages()).containsExactly("Client restricted");
    }

    @Test
    void shouldOverrideTheRestriction_whenTheSignedInProviderHasThatPermission() throws Exception {
        CaseManagementManager caseManager = createAndRegisterMock(CaseManagementManager.class);
        when(caseManager.hasAccessRight("Service restriction override on referral", "access", "999998", "20", "10"))
                .thenReturn(true);
        ClientManager2Action action = prepareAuthenticatedPost("override_restriction");
        ProgramClientRestriction restriction = new ProgramClientRestriction();
        restriction.setDemographicNo(20);
        restriction.setProgramId(10);
        action.setServiceRestriction(restriction);
        ClientReferral referral = new ClientReferral();
        referral.setClientId(20L);
        action.setReferral(referral);

        assertThat(action.execute()).isEqualTo("edit");

        verify(clientManager).processReferral(referral, true);
    }

    @Test
    void shouldRejectAPostBeforeDispatch_whenTheSessionHasNoLoggedInUser() {
        request.setMethod("POST");
        request.setParameter("method", "terminate_early");
        request.setParameter("restrictionId", "70");
        request.getSession(false).removeAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);

        assertThatThrownBy(() -> new ClientManager2Action().execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(securityInfoManager, clientManager, clientRestrictionManager, programManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"refer", "service_restrict", "terminate_early", "override_restriction"})
    void shouldRefuseBeforeTheWrite_whenTheSessionEndsAfterThePermissionCheck(String method) {
        request.setMethod("POST");
        request.setParameter("method", method);
        request.setParameter("id", "20");
        request.setParameter("restrictionId", "70");
        when(securityInfoManager.hasPrivilege(any(), eq("_pmm_management"), eq("w"), any())).thenAnswer(invocation -> {
            request.getSession(false).removeAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
            return true;
        });

        assertThatThrownBy(() -> new ClientManager2Action().execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(clientManager, clientRestrictionManager, programManager);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @ParameterizedTest(name = "method={0} opens on GET")
    @CsvSource({"edit,", "refer_select_program,do_refer", "restrict_select_program,do_restrict"})
    void shouldRenderTheClientView_whenAReadIsAGet(String method, String pickerFlag) {
        request.setParameter("method", method);
        Demographic client = prepareClientForEdit();
        Program program = new Program();
        program.setId(10);
        when(programManager.getProgram(10)).thenReturn(program);
        when(programManager.getProgram(10L)).thenReturn(program);
        ClientManagerFormBean view = new ClientManagerFormBean();
        view.setTab("Forms");
        ClientManager2Action action = new ClientManager2Action();
        action.setProgram(program);
        action.setView(view);

        assertThat(action.execute()).isEqualTo("edit");

        assertThat(request.getAttribute("client")).isSameAs(client);
        for (String flag : List.of("do_refer", "do_restrict")) {
            assertThat(request.getAttribute(flag)).as(flag).isEqualTo(flag.equals(pickerFlag) ? Boolean.TRUE : null);
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @Test
    void shouldRenderTheClientSummary_whenGetOmitsTheMethod() {
        Demographic client = prepareClientForEdit();
        ClientManager2Action action = new ClientManager2Action();

        assertThat(action.execute()).isEqualTo("edit");

        assertThat(action.getView().getTab()).isEqualTo("Summary");
        assertThat(request.getAttribute("client")).isSameAs(client);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @Test
    void shouldUseTheSignedInProvider_whenRestrictingTheSummaryToTheProgramDomain() {
        Demographic client = prepareClientForEdit();
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("caisi.cds.restrict_by_program_domain", "false")).thenReturn("true");
        try (var settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);

            assertThat(new ClientManager2Action().execute()).isEqualTo("edit");
        }
        verify(programManager).getProgramDomain("999998");
        assertThat(request.getAttribute("client")).isSameAs(client);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    private Demographic prepareClientForEdit() {
        request.setParameter("id", "20");
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        Facility facility = new Facility();
        facility.setId(1);
        when(user.getCurrentFacility()).thenReturn(facility);
        Demographic client = new Demographic();
        when(clientManager.getClientByDemographicNo("20")).thenReturn(client);
        return client;
    }

    private ClientManager2Action prepareAuthenticatedPost(String method) {
        prepareClientForEdit();
        request.setMethod("POST");
        request.setParameter("method", method);
        Program program = new Program();
        program.setId(10);
        program.setType(Program.SERVICE_TYPE);
        ClientManagerFormBean view = new ClientManagerFormBean();
        view.setTab("Forms");
        ClientManager2Action action = spy(new ClientManager2Action());
        doReturn("Referral saved").when(action).getText("refer.success");
        doReturn("Restriction saved").when(action).getText("restrict.success");
        action.setProgram(program);
        action.setView(view);
        return action;
    }
}
