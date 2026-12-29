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
package io.github.carlos_emr.carlos.mds.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

@Tag("unit")
@Tag("lab")
@DisplayName("PatientMatchController")
class PatientMatchControllerUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private MrpRoutingService mrpRouting;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<CommonLabResultData> labResults;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        mrpRouting = mock(MrpRoutingService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        request = new MockHttpServletRequest("POST", "/oscarMDS/PatientMatch");
        request.setContextPath("/carlos");
        request.setParameter("labNo", "555");
        request.setParameter("labType", "HL7");
        request.setParameter("assignmentRevision", "visible-revision");
        request.setParameter("demographicNo", "42");
        response = new MockHttpServletResponse();

        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);
        labResults = mockStatic(CommonLabResultData.class);
    }

    @AfterEach
    void tearDown() {
        labResults.close();
        login.close();
        servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should answer 405 to a read method before any routing change")
    void shouldRejectReadMethod_beforeAnyRoutingChange(String method) throws Exception {
        request.setMethod(method);

        assertThat(new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, mrpRouting);
        labResults.verifyNoInteractions();
    }

    @Test
    @DisplayName("should require _lab write")
    void shouldThrowSecurityException_whenLabWriteMissing() {
        assertThatThrownBy(() -> new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
        labResults.verifyNoInteractions();
        verifyNoInteractions(mrpRouting);
    }

    @Test
    @DisplayName("should apply provider linking rules after a saved match")
    void shouldRouteToMrp_afterSavedMatch() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);

        assertThat(new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute()).isEqualTo(PageSupport.NONE);

        verify(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", loggedInInfo);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/oscarMDS/ViewOpenEChart?demographicNo=42");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "Application/JSON", "application/json, */*",
            "text/html, application/json;q=0.8", "application/json; charset=UTF-8"})
    @DisplayName("should complete a fetch match without redirecting to the chart")
    void shouldReturnJsonSuccess_whenFetchMatchesPatient(String accept) throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        request.addHeader("Accept", accept);

        assertThat(new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute()).isEqualTo(PageSupport.NONE);

        verify(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", loggedInInfo);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/json");
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/html", "*/*", "application/json;q=0", "not-a-media-type"})
    void shouldRetainFormRedirect_whenJsonIsNotExplicitlyAccepted(String accept) throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        request.addHeader("Accept", accept);
        new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute();
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/oscarMDS/ViewOpenEChart?demographicNo=42");
        verify(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", loggedInInfo);
    }

    @Test
    @DisplayName("should reject malformed patient IDs before calling the matching service")
    void shouldRejectMalformedPatient_whenNoMatchCanBeMade() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        request.setParameter("demographicNo", "not-a-patient");
        assertThat(new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getRedirectedUrl()).isNull();
        verifyNoInteractions(mrpRouting);
    }

    @Test
    void shouldReturnConflictWhenAnotherSessionChangedTheAssignment() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        doThrow(new io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService.Changed())
                .when(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", loggedInInfo);
        new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should show failure when the atomic patient and MRP match fails")
    void shouldShowError_whenMrpRoutingThrows() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        doThrow(new IllegalStateException("database down"))
                .when(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", loggedInInfo);

        assertThat(new PatientMatchController(mrpRouting, registered(SecurityInfoManager.class)).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
    }
}
