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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the eChart identity banner ({@code newEncounterHeader.jsp}) to the patient its own chart
 * request names (issue #4556).
 *
 * <p>The banner used to read the login-wide {@code EctSessionBean}, which IncomingEncounter
 * rewrites for whichever chart was entered last in any window. Refreshing patient A's chart after
 * patient B's was opened therefore rendered B's name, DOB and health number above A's notes. The
 * live reproduction and its fix are covered by {@code echart-two-patient-isolation}; this test
 * keeps the JSP from falling back to the shared bean and exercises the patient resolution it
 * relies on against a session that still holds the other chart.</p>
 *
 * @since 2026-10-15
 */
@DisplayName("eChart identity banner patient isolation")
@Tag("unit")
@Tag("casemgmt")
class EncounterHeaderPatientIsolationUnitTest {

    private static final Path ROOT = Path.of(System.getProperty("basedir", "")).toAbsolutePath();
    private static final Path HEADER_JSP =
            ROOT.resolve("src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp");
    private static final Path CHART_HEADER_PATIENT =
            ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartHeaderPatient.java");
    private static final Path ENCOUNTER_LAYOUT_VM =
            ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/EncounterLayoutViewModel.java");
    private static final Path ENTRY_CONTROLLER =
            ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntryController.java");
    private static final Path VIEW_CONTROLLER =
            ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementViewController.java");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern JAVA_LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");

    /** The JSP's executable source: JSP and full-line Java comments explain intent, not behaviour. */
    private static String headerSource() throws IOException {
        String jsp = Files.readString(HEADER_JSP, StandardCharsets.UTF_8);
        return JAVA_LINE_COMMENT.matcher(JSP_COMMENT.matcher(jsp).replaceAll("")).replaceAll("");
    }

    @Test
    @DisplayName("should resolve the banner patient from the chart request that includes it")
    void shouldResolveBannerPatient_fromTheExplicitChartRequest() throws IOException {
        String header = headerSource();
        String prep = Files.readString(CHART_HEADER_PATIENT, StandardCharsets.UTF_8);
        String layoutVm = Files.readString(ENCOUNTER_LAYOUT_VM, StandardCharsets.UTF_8);
        String viewController = Files.readString(VIEW_CONTROLLER, StandardCharsets.UTF_8);
        String entryController = Files.readString(ENTRY_CONTROLLER, StandardCharsets.UTF_8);

        assertThat(prep)
                .contains("manager.getDemographicWithExt(login, patientNo);")
                .contains("request.setAttribute(\"chartHeaderPatient\", patient);");
        assertThat(viewController)
                .contains("EncounterPatientContext.requireDemographicNo(request)")
                .contains("ChartHeaderPatient.prepare(request, response, demographicManager, user, patientNo)");
        assertThat(entryController)
                .contains("support.getDemographicNo(request)")
                .contains("ChartHeaderPatient.prepare(request, response, demographicManager, login, patientNo)");
        assertThat(layoutVm)
                .contains("demographicManager.getDemographicWithExt(loggedInInfo, patientNo)")
                .contains("Objects.toString(demographicNo, \"\")");
        assertThat(header)
                .contains("page.header.demographicNo")
                .contains("page.header.view");
    }

    @Test
    @DisplayName("should not read the login-wide encounter bean anywhere in the banner")
    void shouldNotReadLoginWideEncounterBean_forTheBanner() throws IOException {
        String source = headerSource();
        String prep = Files.readString(CHART_HEADER_PATIENT, StandardCharsets.UTF_8);
        String layoutVm = Files.readString(ENCOUNTER_LAYOUT_VM, StandardCharsets.UTF_8);

        assertThat(source + prep + layoutVm)
                .doesNotContain("\"EctSessionBean\"")
                .doesNotContain("EctSessionBean ")
                .doesNotContain("bean.");
    }

    @Test
    @DisplayName("should take the calculator link's sex from the requested patient's record")
    void shouldDerivePatientSex_fromTheRequestedDemographic() throws IOException {
        String prep = Files.readString(CHART_HEADER_PATIENT, StandardCharsets.UTF_8);
        String layoutVm = Files.readString(ENCOUNTER_LAYOUT_VM, StandardCharsets.UTF_8);
        String header = headerSource();

        // An unknown or unreadable patient must stop the banner instead of dereferencing null.
        assertThat(prep)
                .containsPattern("if \\(patient == null\\) \\{\\s*response\\.sendRedirect\\(");
        assertThat(layoutVm)
                .contains("patient == null ? \"\" : Objects.toString(patient.getSex(), \"\")");
        assertThat(header)
                .contains("sex=${carlos:forUriComponent(page.header.patientSex)}");
    }

    @Test
    @DisplayName("should name the requested chart while the session still holds another window's chart")
    void shouldReturnRequestedPatient_whenSessionBeanBelongsToAnotherChart() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/CaseManagementEntrySetUpMainEncounter");
        request.setSession(new MockHttpSession());
        EctSessionBean otherWindow = new EctSessionBean();
        otherWindow.demographicNo = "202";
        request.getSession().setAttribute("EctSessionBean", otherWindow);
        EncounterPatientContext.rememberEncounter(request, otherWindow);
        request.setParameter("demographicNo", "101");

        assertThat(EncounterPatientContext.requireDemographicNo(request)).isEqualTo("101");
    }

    @Test
    @DisplayName("should refuse a banner request that names no patient instead of borrowing the session's")
    void shouldRejectBannerRequest_whenNoPatientIsNamed() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/CaseManagementEntrySetUpMainEncounter");
        request.setSession(new MockHttpSession());
        EctSessionBean otherWindow = new EctSessionBean();
        otherWindow.demographicNo = "202";
        request.getSession().setAttribute("EctSessionBean", otherWindow);

        assertThatThrownBy(() -> EncounterPatientContext.requireDemographicNo(request))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
