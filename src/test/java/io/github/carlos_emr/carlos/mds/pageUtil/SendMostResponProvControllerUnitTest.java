/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Send to MRP ({@code oscarMDS/SendMRP}) routes a document or lab into the patient's most responsible
 * provider's inbox. It is a write, so only POST reaches it; every caller posts.
 *
 * @since 2026-10-17
 */
@Tag("unit")
@Tag("lab")
@DisplayName("Send to MRP accepts only POST")
class SendMostResponProvControllerUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    /** The signed-in user every lookup of the session answers with. */
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private DemographicManager demographics;
    private SecurityInfoManager security;
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao reportLinks;
    private ProviderDao providers;
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> loggedIn;
    private MockedStatic<CommonLabResultData> routing;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        reportLinks = createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        // Report 77 is filed to patient 42, whose chart the user may read.
        when(reportLinks.findByHrmDocumentId(77)).thenReturn(List.of(reportLink(42)));
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("42"))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("r"), eq("42"))).thenReturn(true);
        demographics = createAndRegisterMock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setProviderNo("999001");
        when(demographics.getDemographic(any(LoggedInInfo.class), anyInt())).thenReturn(patient);
        providers = createAndRegisterMock(ProviderDao.class);
        when(providers.providerExists("999001")).thenReturn(true);
        // CommonLabResultData looks these up when its class initializes.
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(info);
        routing = mockStatic(CommonLabResultData.class);
        routing.when(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), anyString(), anyInt(), any())).thenReturn(true);
        request.setParameter("demoId", "42");
        request.setParameter("docLabId", "77");
        request.setParameter("docLabType", "DOC");
    }

    @AfterEach
    void tearDown() {
        if (routing != null) routing.close();
        if (loggedIn != null) loggedIn.close();
        if (servlet != null) servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    @DisplayName("should answer 405 and route nothing for a method other than POST")
    void shouldRouteNothing_whenNotPost(String method) throws Exception {
        request.setMethod(method);

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
        verify(demographics, never()).getDemographic(any(LoggedInInfo.class), anyInt());
    }

    @Test
    @DisplayName("should route the document to the patient's MRP on POST")
    @SuppressWarnings("unchecked")
    void shouldRouteToMrp_onPost() throws Exception {
        request.setMethod("POST");

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        routing.verify(() -> CommonLabResultData.sendToPatientMrp(
                argThat((ArrayList<String[]> labs) -> labs.size() == 1 && "77".equals(labs.get(0)[0]) && "DOC".equals(labs.get(0)[1])),
                eq("999001"), eq(42), eq(info)));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @CsvSource(value = {"DOC,NULL", "DOC,''", "DOC,'  '", "HL7,''", "HRM,NULL", "HRM,''"}, nullValues = "NULL")
    @DisplayName("should answer 409 and route nothing when the patient has no MRP")
    void shouldAnswerConflictAndRouteNothing_whenThePatientHasNoMrp(String type, String mrp) throws Exception {
        // Routing to a blank provider writes a row nobody's inbox reads and takes the item out of
        // the unclaimed inbox. The page shows its "could not send" marker for any non-success.
        request.setMethod("POST");
        request.setParameter("docLabType", type);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setProviderNo(mrp);
        when(demographics.getDemographic(any(LoggedInInfo.class), anyInt())).thenReturn(patient);

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
        routing.verify(() -> CommonLabResultData.updateLabRouting(any(ArrayList.class), any(String.class), any()), never());
        routing.verify(() -> CommonLabResultData.updateLabRouting(any(ArrayList.class), any(String[].class), any()), never());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DOC", "HL7", "HRM"})
    @DisplayName("should answer 409 and route nothing when the patient's MRP number names no provider")
    void shouldAnswerConflictAndRouteNothing_whenTheMrpIsNotAProvider(String type) throws Exception {
        // An imported or typed provider number on the patient record. Routing to it would take
        // the item out of the unclaimed inbox and put it in an inbox nobody signs in to.
        request.setMethod("POST");
        request.setParameter("docLabType", type);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setProviderNo("880404");
        when(demographics.getDemographic(any(LoggedInInfo.class), anyInt())).thenReturn(patient);

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(providers).providerExists("880404");
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
        routing.verify(() -> CommonLabResultData.updateLabRouting(any(ArrayList.class), any(String.class), any()), never());
        routing.verify(() -> CommonLabResultData.updateLabRouting(any(ArrayList.class), any(String[].class), any()), never());
    }

    @Test
    @DisplayName("should still check HRM write access before saying the patient's MRP is no provider")
    void shouldRefuseHospitalReportFirst_whenHrmWriteIsMissingAndTheMrpIsNotAProvider() {
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setProviderNo("880404");
        when(demographics.getDemographic(any(LoggedInInfo.class), anyInt())).thenReturn(patient);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(SendMostResponProvController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm)");
        verify(providers, never()).providerExists(anyString());
    }

    @Test
    @DisplayName("should still check HRM write access before saying the patient has no MRP")
    void shouldRefuseHospitalReportFirst_whenHrmWriteIsMissingAndThePatientHasNoMrp() {
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        Demographic patient = new Demographic();
        when(demographics.getDemographic(any(LoggedInInfo.class), anyInt())).thenReturn(patient);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(SendMostResponProvController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DOC", "HRM"})
    @DisplayName("should answer 500 when nothing could be routed, not success")
    void shouldAnswerServerError_whenRoutingFails(String type) throws Exception {
        request.setMethod("POST");
        request.setParameter("docLabType", type);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);
        routing.when(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), anyString(), anyInt(), any())).thenReturn(false);

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "404"})
    @DisplayName("should answer 400 and route nothing for a patient id that names no patient")
    void shouldAnswerBadRequest_whenPatientUnknown(String demoId) throws Exception {
        request.setMethod("POST");
        request.setParameter("demoId", demoId);
        when(demographics.getDemographic(any(LoggedInInfo.class), eq(404))).thenReturn(null);

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
    }

    @Test
    @DisplayName("should answer 400 and route nothing when a parameter is missing")
    void shouldAnswerBadRequest_whenParameterMissing() throws Exception {
        request.setMethod("POST");
        request.removeParameter("docLabId");

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
    }
    // A hospital report is routed under the HRM viewer's rules (issue #6990).

    @Test
    @DisplayName("should refuse a hospital report for a user without HRM write access and route nothing")
    void shouldRefuseHospitalReport_whenHrmWriteIsMissing() {
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(SendMostResponProvController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm)");

        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
    }

    @Test
    @DisplayName("should route a hospital report to the patient's MRP for a user with HRM write access")
    @SuppressWarnings("unchecked")
    void shouldRouteHospitalReportToMrp_whenUserHoldsHrmWrite() throws Exception {
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        routing.verify(() -> CommonLabResultData.sendToPatientMrp(
                argThat((ArrayList<String[]> labs) -> labs.size() == 1 && "77".equals(labs.get(0)[0]) && "HRM".equals(labs.get(0)[1])),
                eq("999001"), eq(42), eq(info)));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"another-patient", "no-patient"})
    @DisplayName("should answer 409 and route nothing when the hospital report is not filed to the named patient")
    void shouldAnswerConflictAndRouteNothing_whenTheHospitalReportIsNotFiledToTheNamedPatient(String filedTo) throws Exception {
        // The request names report and patient separately; the provider is the patient's MRP.
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(43))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("43"))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("r"), eq("43"))).thenReturn(true);
        when(reportLinks.findByHrmDocumentId(77)).thenReturn(
                "no-patient".equals(filedTo) ? List.of() : List.of(reportLink(43)));

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
        routing.verify(() -> CommonLabResultData.updateLabRouting(any(ArrayList.class), any(String.class), any()), never());
        routing.verify(() -> CommonLabResultData.updateLabRouting(any(ArrayList.class), any(String[].class), any()), never());
    }

    @Test
    @DisplayName("should send a document to the MRP of the patient typed on its page, whatever it is filed to")
    void shouldRouteADocumentToTheNamedPatientsMrp_withoutAskingWhereAHospitalReportIsFiled() throws Exception {
        request.setMethod("POST");
        request.setParameter("docLabType", "DOC");

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        org.mockito.Mockito.verifyNoInteractions(reportLinks);
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), eq("999001"), eq(42), eq(info)));
    }

    @Test
    @DisplayName("should refuse, not report a routing failure, when the report is refused once its row is held")
    void shouldRefuse_whenRoutingRefusesTheUserUnderTheReportLock() {
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);
        routing.when(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), anyString(), anyInt(), any()))
                .thenThrow(new SecurityException("missing required patient read access"));

        // The action's own refusals are SecurityExceptions the application answers with 403.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(SendMostResponProvController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required patient read access");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.isCommitted()).isFalse();
    }

    @Test
    @DisplayName("should answer 500, not an error page, when the routing commit is not confirmed")
    void shouldAnswerServerError_whenTheRoutingCommitIsNotConfirmed() throws Exception {
        // An exception reaching Struts would be answered with its error page, which the page's
        // fetch could take for success. The page shows "could not send"; sending again is safe.
        request.setMethod("POST");
        request.setParameter("docLabType", "DOC");
        routing.when(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), anyString(), anyInt(), any()))
                .thenThrow(new CommonLabResultData.RoutingNotConfirmedException(new RuntimeException("commit lost")));

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(500);
    }

    @Test
    @DisplayName("should answer 409 when the report is linked to another patient while the request waits for it")
    void shouldAnswerConflict_whenRoutingFindsTheReportFiledToAnotherPatientUnderTheReportLock() throws Exception {
        // The report was filed to patient 42 when the action checked, and to another patient by
        // the time its row was held. Routing refuses and rolls back; the page shows "could not send".
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("w"), isNull())).thenReturn(true);
        routing.when(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), anyString(), anyInt(), any()))
                .thenThrow(new io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.NotFiledToPatientException());

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        // The patient the MRP was looked up for went with the selection.
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), eq("999001"), eq(42), eq(info)));
    }

    @Test
    @DisplayName("should answer 400 and route nothing for a hospital report id that is not a number")
    void shouldAnswerBadRequest_whenHospitalReportIdIsNotANumber() throws Exception {
        request.setMethod("POST");
        request.setParameter("docLabType", "HRM");
        request.setParameter("docLabId", "seventy-seven");

        assertThat(newController(SendMostResponProvController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        routing.verify(() -> CommonLabResultData.sendToPatientMrp(any(ArrayList.class), any(), anyInt(), any()), never());
    }

    private static io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic reportLink(int patient) {
        var link = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic();
        link.setDemographicNo(patient);
        link.setHrmDocumentId(77);
        return link;
    }
}
