/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.gate;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.service.PatientContactService;
import io.github.carlos_emr.carlos.commn.web.PatientContactsController;
import io.github.carlos_emr.carlos.demographic.pageUtil.MasterRecordWindowController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.gate.SaveDemographicAccessoryController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The pages that ask for the right to the one patient whom the request names. */
@Tag("unit")
class DemographicPatientGateUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private PageServletFixture pages;

    @BeforeEach
    void openPages() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.managers.LookupListManager.class);
        createAndRegisterMock(PatientContactService.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.demographic.pageUtil.DemographicAuditViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.demographic.pageUtil.HealthCareTeamDisplayViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.demographic.pageUtil.ManageHealthCareTeamViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.demographic.pageUtil.DemographicApptHistoryViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.providers.service.DemographicAccessoryService.class);
        pages = PageServletFixture.withRegisteredMocks(MasterRecordWindowController.class, PatientContactsController.class,
                SaveDemographicAccessoryController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String name, String patient) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter(name, patient);
        for (String text : new String[] {"xml_Problem_List", "xml_Medication", "xml_Alert", "xml_Family_Social_History"}) {
            if ("POST".equals(method)) request.setParameter(text, "FAKE");
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /demographic/ViewDemographicAudit, demographic_no, r, demographic/demographicAudit",
            "GET, /demographic/ViewDisplayHealthCareTeam, demographicNo, r, demographic/displayHealthCareTeam",
            "GET, /demographic/ViewManageHealthCareTeam, demographicNo, w, demographic/manageHealthCareTeam",
            "GET, /demographic/ViewDisplayFirstNationsModule, demo, r, demographic/displayFirstNationsModule",
            "GET, /demographic/ViewManageFirstNationsModule, demo, w, demographic/manageFirstNationsModule",
            "POST, /provider/SaveDemographicAccessory, demographic_no, w, provider/providersavedemographicaccessory"
    })
    void shouldAuthorizeOnlyTheSelectedPatient_whenRenderingOrSaving(String method, String address, String name, String right,
            String page) throws Exception {
        when(security.hasPrivilege(any(), eq("_demographic"), eq(right), eq(null))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_demographic"), eq(right), eq("42"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true, false);

        assertThat(send(method, address, name, "42").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + page + ".jsp");
        assertThat(send(method, address, name, "42").getStatus()).isEqualTo(403);
        assertThat(send(method, address, name, "43").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({
            "/demographic/ViewDemographicAudit, demographic_no", "/demographic/ViewDisplayHealthCareTeam, demographicNo",
            "/demographic/ViewManageHealthCareTeam, demographicNo", "/demographic/ViewDisplayFirstNationsModule, demo",
            "/demographic/ViewManageFirstNationsModule, demo", "/demographic/ViewEnrollmentHistory, demographicNo"
    })
    void shouldAnswerBadRequest_whenTheRequestNamesNoPatient(String address, String name) throws Exception {
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);

        for (String none : new String[] {"", "x", "0", "-1", "42,_demographic", "2147483648"}) {
            assertThat(send("GET", address, name, none).getStatus()).as("[%s]", none).isEqualTo(400);
        }
        assertThat(pages.send(pages.signedIn("GET", address)).getStatus()).isEqualTo(400);

        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }
}
