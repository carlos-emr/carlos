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
package io.github.carlos_emr.carlos.lab.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientUnlinkService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.web.OpenEChartViewModel;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The way from a report to the chart of its patient, and the filing of a report under a patient. The search is in
 * {@code LabPatientSearchUnitTest}, the way out of the chart in {@code LabPatientUnlinkUnitTest}.
 */
@Tag("unit")
@Tag("lab")
@DisplayName("LabPatientController")
class LabPatientControllerUnitTest {

    private static final String SEARCH = "redirect:/oscarMDS/ViewPatientSearch?search_mode=search_name&limit1=0&limit2=500";
    private static final String[] MATCH = {"labNo", "555", "labType", "HL7", "assignmentRevision", "visible-revision",
            "demographicNo", "42"};

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PatientLabRoutingDao routings = mock(PatientLabRoutingDao.class);
    private final MrpRoutingService mrpRouting = mock(MrpRoutingService.class);
    private final LabPatientController controller = new LabPatientController(routings,
            mock(LabAssignmentReviewService.class), mrpRouting, mock(LabPatientUnlinkService.class),
            mock(PatientSearchViewModelAssembler.class));
    private final LoggedInInfo user = new LoggedInInfo();
    private final IntegrationPages pages = IntegrationPages.around(controller, security).as(user);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oscarMDS/PatientMatch");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        user.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        for (int i = 0; i < MATCH.length; i += 2) {
            request.setParameter(MATCH[i], MATCH[i + 1]);
        }
    }

    private String match() throws Exception {
        return PageRequests.answer(controller, "match", security, request, response);
    }

    private void allowWriting() {
        when(security.hasPrivilege(user, "_lab", "w", null)).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({"openPatient, r", "showChart, r", "showSearch, r", "match, w", "unlink, u"})
    void shouldNeedTheRightForLabs_forEachOperation(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_lab");
    }

    @Test
    void shouldLeadToTheChart_whenTheReportHasAPatient() {
        when(routings.findByLabNoAndLabType(555, "HL7")).thenReturn(List.of(new PatientLabRouting(555, "HL7", 42)));

        assertThat(controller.openPatient(555, "HL7", "FAKE-O'Test, A & B")).isEqualTo("redirect:/oscarMDS/ViewOpenEChart"
                + "?demographicNo=42&labNo=555&labType=HL7&keyword=FAKE-O%27Test%2C+A+%26+B");
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.showChart("42", "555", "HL7", null, model)).isEqualTo("oscarMDS/OpenEChart");
        assertThat(((OpenEChartViewModel) model.getAttribute("page")).chartUrl())
                .startsWith("/encounter/IncomingEncounter?demographicNo=42&reason=Lab+Results-Notes");
    }

    @Test
    void shouldLeadToTheSearch_whenTheReportHasNoPatient() {
        String search = SEARCH + "&labNo=555&labType=HL7&keyword=";
        when(routings.findByLabNoAndLabType(555, "HL7")).thenReturn(List.of());
        assertThat(controller.openPatient(555, "HL7", null)).isEqualTo(search);

        when(routings.findByLabNoAndLabType(555, "HL7")).thenReturn(List.of(new PatientLabRouting(555, "HL7", 0)));
        assertThat(controller.openPatient(555, "HL7", null)).isEqualTo(search);
    }

    @Test
    void shouldLeadToTheSearch_whenTheLinkNamesNoReport() {
        assertThat(controller.openPatient(null, "HL7", "FAKE")).isEqualTo(SEARCH);
        assertThat(controller.openPatient(555, null, "FAKE")).isEqualTo(SEARCH);
        verifyNoInteractions(routings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should answer 405 to a read method before any routing change")
    void shouldRejectReadMethod_beforeAnyRoutingChange(String method) throws Exception {
        request.setMethod(method);

        DeclaredMethods.refuse(controller, "match", request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, mrpRouting);
    }

    @Test
    @DisplayName("should require _lab write")
    void shouldThrowSecurityException_whenLabWriteMissing() {
        assertThatThrownBy(this::match)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
        verifyNoInteractions(mrpRouting);
    }

    @Test
    @DisplayName("should apply provider linking rules after a saved match")
    void shouldRouteToMrp_afterSavedMatch() throws Exception {
        allowWriting();

        assertThat(match()).isEqualTo("redirect:/oscarMDS/ViewOpenEChart?demographicNo=42");

        verify(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "Application/JSON", "application/json, */*",
            "text/html, application/json;q=0.8", "application/json; charset=UTF-8"})
    @DisplayName("should complete a fetch match without redirecting to the chart")
    void shouldReturnJsonSuccess_whenFetchMatchesPatient(String accept) throws Exception {
        allowWriting();
        request.addHeader("Accept", accept);

        assertThat(match()).isNull();

        verify(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/html", "*/*", "application/json;q=0", "not-a-media-type"})
    void shouldRetainFormRedirect_whenJsonIsNotExplicitlyAccepted(String accept) throws Exception {
        allowWriting();
        request.addHeader("Accept", accept);

        assertThat(match()).isEqualTo("redirect:/oscarMDS/ViewOpenEChart?demographicNo=42");

        verify(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);
    }

    @ParameterizedTest
    @CsvSource({"demographicNo, not-a-patient", "demographicNo, ''", "labNo, not-a-report", "labNo, ''"})
    @DisplayName("should reject malformed numbers before calling the matching service")
    void shouldRejectMalformedNumber_whenNoMatchCanBeMade(String name, String value) throws Exception {
        allowWriting();

        assertThat(pages.post("/oscarMDS/PatientMatch", with(name, value)).getStatus()).isEqualTo(400);

        verifyNoInteractions(mrpRouting);
    }

    private static String[] with(String name, String value) {
        String[] form = MATCH.clone();
        for (int i = 0; i < form.length; i += 2) {
            form[i + 1] = form[i].equals(name) ? value : form[i + 1];
        }
        return form;
    }

    @Test
    void shouldAnswer409_whenAnotherSessionChangedTheAssignment() throws Exception {
        doThrow(new LabAssignmentReviewService.Changed())
                .when(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);

        assertThat(postMatch().getStatus()).isEqualTo(409);
        assertThat(pages.response().getErrorMessage()).isEqualTo(new LabAssignmentReviewService.Changed().getMessage());
        assertThat(pages.response().getRedirectedUrl()).isNull();
    }

    @Test
    void shouldAnswer400_whenTheServiceKnowsNoSuchReportOrPatient() throws Exception {
        doThrow(new IllegalArgumentException("Patient does not exist"))
                .when(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);

        assertThat(postMatch().getStatus()).isEqualTo(400);
    }

    @Test
    void shouldAnswer403_whenTheChartIsClosedToTheUser() throws Exception {
        doThrow(new SecurityException("access to patient record is restricted"))
                .when(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);

        assertThat(postMatch().getStatus()).isEqualTo(403);
        assertThat(pages.refusal()).isEqualTo("access to patient record is restricted");
    }

    @Test
    @DisplayName("should show failure when the atomic patient and MRP match fails")
    void shouldShowError_whenMrpRoutingThrows() throws Exception {
        doThrow(new IllegalStateException("database down"))
                .when(mrpRouting).matchSelectedPatientLab("555", "HL7", 42, "visible-revision", user);

        assertThat(postMatch().getStatus()).isEqualTo(500);
        assertThat(pages.response().getRedirectedUrl()).isNull();
        assertThat(pages.response().getContentAsString()).doesNotContain("success");
    }

    private MockHttpServletResponse postMatch() throws Exception {
        allowWriting();
        MockHttpServletResponse answer = pages.post("/oscarMDS/PatientMatch", MATCH);
        verify(mrpRouting).matchSelectedPatientLab(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any());
        return answer;
    }
}
