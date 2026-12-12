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
package io.github.carlos_emr.carlos.PMmodule.web.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ClientReferralDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue;
import io.github.carlos_emr.carlos.PMmodule.model.Vacancy;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramQueueManager;
import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * The program view refuses its write (a queue rejection) unless the request is a POST, before any
 * manager is touched, and still opens the page and its client picker on GET. With Programs
 * switched off the view answers 503 whatever the method. FAKE ids only.
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("pmmodule")
@Tag("security")
@DisplayName("PMM program view: writes need POST")
class ProgramManagerView2ActionGetRejectionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ClientManager clientManager;
    private ProgramManager programManager;
    private ProgramQueueManager programQueueManager;
    private CarlosProperties configuration;
    private MockedStatic<CarlosProperties> programProperties;

    @BeforeEach
    void setUp() {
        // The action resolves its collaborators in field initializers; a plain mock of each is
        // enough, and the write-side managers are kept to prove nothing reached them.
        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(invocation -> mockedBeans.computeIfAbsent(invocation.getArgument(0),
                        type -> mock((Class<?>) type)));
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_pmm_management"), anyString(), any()))
                .thenReturn(true);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        clientManager = createAndRegisterMock(ClientManager.class);
        programManager = createAndRegisterMock(ProgramManager.class);
        programQueueManager = createAndRegisterMock(ProgramQueueManager.class);

        request = new MockHttpServletRequest("GET", "/carlos/PMmodule/ProgramManagerView");
        request.setContextPath("/carlos");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        request.getSession().setAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY, loggedInInfo);
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        // The program view answers only while Programs are switched on.
        configuration = spy(CarlosProperties.getInstance());
        doReturn(true).when(configuration).isProgramsEnabled();
        programProperties = mockStatic(CarlosProperties.class);
        programProperties.when(CarlosProperties::getInstance).thenReturn(configuration);
    }

    @AfterEach
    void tearDown() {
        programProperties.close();
        servletActionContextMock.close();
    }

    static Stream<String> writeMethods() {
        return ProgramManagerView2Action.POST_ONLY_METHODS.stream().sorted();
    }

    @Test
    void shouldListTheSameWritesInTheFilter_forTheProgramViewRoute() {
        // The contract test proves the filter's values are refused here; this proves none is missing.
        assertThat(HttpMethodGuardFilter.MUTATOR_METHOD_VALUES_BY_ROUTE.get("/PMmodule/ProgramManagerView"))
                .containsExactlyInAnyOrderElementsOf(ProgramManagerView2Action.POST_ONLY_METHODS);
    }

    @ParameterizedTest(name = "method={0} on GET, HEAD and PUT")
    @MethodSource("writeMethods")
    void shouldRefuseAWrite_whenTheRequestIsNotAPost(String method) {
        for (String verb : List.of("GET", "HEAD", "PUT")) {
            request.setMethod(verb);
            request.setParameter("method", method);
            // Everything each write would need, so only the request method can stop it.
            request.setParameter("id", "10");
            request.setParameter("clientId", "20");
            request.setParameter("queueId", "30");
            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ProgramManagerView2Action().execute();

            assertThat(result).as("%s method=%s", verb, method).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).as("%s method=%s", verb, method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(clientManager, programManager, programQueueManager);
    }

    @Test
    void shouldRefuseAGetWrite_whenProgramsAreSwitchedOff() {
        doReturn(false).when(configuration).isProgramsEnabled();
        request.setParameter("method", "reject_from_queue");
        request.setParameter("id", "10");
        request.setParameter("clientId", "20");

        assertThat(new ProgramManagerView2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(clientManager, programManager, programQueueManager);
    }

    @Test
    void shouldAnswerUnavailable_whenProgramsAreSwitchedOffForAPostedRejection() {
        doReturn(false).when(configuration).isProgramsEnabled();
        request.setMethod("POST");
        request.setParameter("method", "reject_from_queue");
        request.setParameter("id", "10");
        request.setParameter("clientId", "20");

        assertThat(new ProgramManagerView2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Allow")).isNull();
        verifyNoInteractions(clientManager, programManager, programQueueManager);
    }

    @Test
    void shouldRefuseTheWrite_whenTheErrorResponseCannotBeSent() throws IOException {
        request.setMethod("PUT");
        request.setParameter("method", "reject_from_queue");
        request.setParameter("id", "10");
        request.setParameter("clientId", "20");
        MockHttpServletResponse disconnectedResponse = spy(response);
        doThrow(new IOException("Synthetic response write failure"))
                .when(disconnectedResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(disconnectedResponse);

        assertThat(new ProgramManagerView2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(disconnectedResponse.getHeader("Allow")).isEqualTo("POST");
        verify(disconnectedResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(clientManager, programManager, programQueueManager);
    }

    @Test
    void shouldNotifyTheWaitlistAssignee_whenTheRejectedClientHasARecord() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "reject_from_queue");
        request.setParameter("id", "10");
        request.setParameter("clientId", "20");
        Facility facility = new Facility();
        facility.setAssignRejectedVacancyApplicant("999997");
        LoggedInInfo loggedInInfo =
                (LoggedInInfo) request.getSession().getAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
        when(loggedInInfo.getCurrentFacility()).thenReturn(facility);
        ProgramQueue queue = new ProgramQueue();
        queue.setReferralId(70L);
        when(programQueueManager.getActiveProgramQueue("10", "20")).thenReturn(queue);
        ClientReferral referral = new ClientReferral();
        referral.setVacancyId(80);
        ClientReferralDAO clientReferralDao = createAndRegisterMock(ClientReferralDAO.class);
        when(clientReferralDao.getClientReferral(70L)).thenReturn(referral);
        Vacancy vacancy = new Vacancy();
        vacancy.setName("FAKE vacancy");
        VacancyDao vacancyDao = createAndRegisterMock(VacancyDao.class);
        when(vacancyDao.find(Integer.valueOf(80))).thenReturn(vacancy);
        Demographic client = new Demographic();
        client.setLastName("FAKE-Client");
        client.setFirstName("FAKE-Test");
        DemographicDao demographicDao = createAndRegisterMock(DemographicDao.class);
        when(demographicDao.getDemographic("20")).thenReturn(client);
        TicklerManager ticklerManager = createAndRegisterMock(TicklerManager.class);
        ProgramManagerView2Action action = spy(new ProgramManagerView2Action());
        doReturn("").when(action).getText(anyString(), anyString());
        doReturn("view").when(action).view();

        assertThat(action.execute()).isEqualTo("view");

        var tickler = org.mockito.ArgumentCaptor.forClass(Tickler.class);
        verify(ticklerManager).addTickler(eq(loggedInInfo), tickler.capture());
        assertThat(tickler.getValue().getMessage())
                .isEqualTo("Client=[" + client.getFormattedName() + "] rejected from vacancy=[FAKE vacancy]");
        assertThat(tickler.getValue().getTaskAssignedTo()).isEqualTo("999997");
        assertThat(tickler.getValue().getDemographicNo()).isEqualTo(20);
        verify(programQueueManager).rejectQueue("10", "20", null, null);
    }

    @Test
    void shouldStillRejectTheDependents_whenTheRejectedClientHasNoRecord() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "reject_from_queue");
        request.setParameter("id", "10");
        request.setParameter("clientId", "20");
        Facility facility = new Facility();
        facility.setAssignRejectedVacancyApplicant("999998");
        LoggedInInfo loggedInInfo =
                (LoggedInInfo) request.getSession().getAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
        when(loggedInInfo.getCurrentFacility()).thenReturn(facility);
        ProgramQueue queue = new ProgramQueue();
        queue.setReferralId(70L);
        when(programQueueManager.getActiveProgramQueue("10", "20")).thenReturn(queue);
        ClientReferral referral = new ClientReferral();
        referral.setVacancyId(80);
        ClientReferralDAO clientReferralDao = createAndRegisterMock(ClientReferralDAO.class);
        when(clientReferralDao.getClientReferral(70L)).thenReturn(referral);
        VacancyDao vacancyDao = createAndRegisterMock(VacancyDao.class);
        when(vacancyDao.find(Integer.valueOf(80))).thenReturn(new Vacancy());
        // No demographic record for the client: the DAO mock answers null.
        createAndRegisterMock(DemographicDao.class);
        TicklerManager ticklerManager = createAndRegisterMock(TicklerManager.class);
        when(clientManager.getDependentsList(20)).thenReturn(List.of(21));
        ProgramManagerView2Action action = spy(new ProgramManagerView2Action());
        doReturn("").when(action).getText(anyString(), anyString());
        // The program page shown afterwards is not under test.
        doReturn("view").when(action).view();

        assertThat(action.execute()).isEqualTo("view");

        verify(programQueueManager).rejectQueue("10", "20", null, null);
        verify(programQueueManager).rejectQueue("10", "21", null, null);
        verifyNoInteractions(ticklerManager);
    }

    @ParameterizedTest(name = "method={0} opens on GET")
    @CsvSource({"view,", "select_client_for_reject,do_reject"})
    void shouldRenderTheProgramView_whenAReadIsAGet(String method, String pickerFlag) {
        request.setParameter("method", method);
        request.setParameter("id", "10");
        request.setParameter("clientId", "20");
        request.setParameter("queueId", "30");
        Program program = new Program();
        program.setFacilityId(1);
        when(programManager.getProgram("10")).thenReturn(program);
        when(programQueueManager.getActiveProgramQueuesByProgramId(10L)).thenReturn(List.of());

        assertThat(new ProgramManagerView2Action().execute()).isEqualTo("view");

        assertThat(request.getAttribute("program")).isSameAs(program);
        for (String flag : List.of("do_reject")) {
            assertThat(request.getAttribute(flag)).as(flag).isEqualTo(flag.equals(pickerFlag) ? Boolean.TRUE : null);
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Allow")).isNull();
    }
}
