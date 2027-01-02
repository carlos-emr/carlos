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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EChart;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;

/**
 * The legacy encounter prints show the patient their own request names (issue #4673).
 *
 * <p>{@code encounterPrint.jsp} (the legacy editor's Print button) printed the login-wide
 * {@code EctSessionBean}, which follows whichever chart was entered last in any window, so A's
 * window printed B's name, family doctor, history and encounter. {@code echarthistoryprint.jsp}
 * (a revision from the split chart, the eChart history report and the messenger's encounter
 * attachment) loaded the requested revision into that shared bean, overwriting another window's
 * entry, and failed when the login had not entered any chart. Both now load a request-owned bean
 * through {@link EctSessionBean#setUpEncounterPage(LoggedInInfo, String, String)}. The mandatory
 * modern policy retires legacy writes while keeping explicit historical revisions readable and printable. Permanent migration/removal is tracked in #5599.</p>
 *
 * @since 2026-10-16
 */
@DisplayName("Legacy encounter print patient isolation")
@Tag("unit")
@Tag("encounter")
class EncounterPrintPatientIsolationUnitTest extends CarlosUnitTestBase {
    private static final String A = "900001";
    private static final int B = 900002;

    private EChartDao charts;
    private DemographicManager demographics;
    private LoggedInInfo login;
    private SecurityInfoManager security;

    @BeforeEach
    void registerPatientRecords() {
        charts = createAndRegisterMock(EChartDao.class);
        demographics = createAndRegisterMock(DemographicManager.class);
        login = mock(LoggedInInfo.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.isAllowedAccessToPatientRecord(login, Integer.valueOf(A))).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(Integer.valueOf(A));
        patient.setLastName("FAKE-Alpha");
        patient.setFirstName("Ann");
        patient.setSex("F");
        patient.setProviderNo("111111");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        when(demographics.getDemographic(login, A)).thenReturn(patient);
    }

    @Nested
    @DisplayName("print bean")
    class PrintBean {

        @Test
        void shouldClearPriorTextAndRefuseBeforeClinicalReads_whenPrintedRecordIsExcluded() {
            when(security.isAllowedAccessToPatientRecord(login, Integer.valueOf(A))).thenReturn(false);
            EctSessionBean printed = new EctSessionBean();
            printed.encounter = "FAKE stale chart text";
            printed.oscarMsg = "FAKE stale message";

            assertThatThrownBy(() -> printed.setUpEncounterPage(login, "41", A))
                    .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");

            assertThat(printed.encounter).isEmpty();
            assertThat(printed.oscarMsg).isEmpty();
            verifyNoInteractions(charts, demographics);
        }

        @Test
        @DisplayName("should print the requested historical revision while the modern chart is mandatory")
        void shouldPrintHistoricalRevision_whenModernChartIsMandatory() {
            when(charts.find(41)).thenReturn(revision(41, Integer.parseInt(A), "Alpha history"));

            EctSessionBean printed = new EctSessionBean();
            printed.setUpEncounterPage(login, "41", A);

            assertThat(io.github.carlos_emr.CarlosProperties.getInstance().isPropertyActive("AbandonOldChart")).isTrue();
            assertThat(printed.eChartId).isEqualTo("41");
            assertThat(printed.socialHistory).isEqualTo("Alpha history");
            assertThat(printed.familyHistory).isEqualTo("Alpha history family");
            assertThat(printed.medicalHistory).isEqualTo("Alpha history medical");
            assertThat(printed.ongoingConcerns).isEqualTo("Alpha history concerns");
            assertThat(printed.reminders).isEqualTo("Alpha history reminders");
            assertThat(printed.encounter).isEqualTo("Alpha history encounter");
            assertThat(printed.patientLastName).isEqualTo("FAKE-Alpha");
            assertThat(printed.familyDoctorNo).isEqualTo("111111");
            verify(charts).find(41);
        }

        @Test
        @DisplayName("should not print another patient's revision under this patient's name")
        void shouldIgnoreRevision_whenItBelongsToAnotherPatient() {
            when(charts.find(42)).thenReturn(revision(42, B, "Beta history"));

            EctSessionBean printed = new EctSessionBean();
            printed.setUpEncounterPage(login, "42", A);

            assertThat(printed.eChartId).isEmpty();
            assertThat(printed.socialHistory).isEmpty();
            assertThat(printed.encounter).isEmpty();
            assertThat(printed.patientLastName).isEqualTo("FAKE-Alpha");
            verify(charts).find(42);
        }

        @ParameterizedTest(name = "[{0}]")
        @NullSource
        @ValueSource(strings = {"", "not-a-revision", "43", "9999999999", "-1", "0"})
        @DisplayName("should print only the patient's header when the revision is missing or unknown")
        void shouldPrintHeaderOnly_whenRevisionIsMissingOrUnknown(String echartId) {
            EctSessionBean printed = new EctSessionBean();

            assertThatCode(() -> printed.setUpEncounterPage(login, echartId, A)).doesNotThrowAnyException();
            assertThat(printed.encounter).isEmpty();
            assertThat(printed.patientLastName).isEqualTo("FAKE-Alpha");
        }

        @Test
        @DisplayName("should print a patient whose birth date is not recorded")
        void shouldPrintPatient_whenBirthDateIsMissing() {
            Demographic undated = new Demographic();
            undated.setDemographicNo(Integer.valueOf(A));
            undated.setLastName("FAKE-Alpha");
            when(demographics.getDemographic(login, A)).thenReturn(undated);

            EctSessionBean printed = new EctSessionBean();

            assertThatCode(() -> printed.setUpEncounterPage(login, null, A)).doesNotThrowAnyException();
            assertThat(printed.patientLastName).isEqualTo("FAKE-Alpha");
        }

        private EChart revision(int id, int patient, String history) {
            EChart chart = new EChart();
            chart.setId(id);
            chart.setDemographicNo(patient);
            chart.setSocialHistory(history);
            chart.setFamilyHistory(history + " family");
            chart.setMedicalHistory(history + " medical");
            chart.setOngoingConcerns(history + " concerns");
            chart.setReminders(history + " reminders");
            chart.setEncounter(history + " encounter");
            chart.setSubject("");
            return chart;
        }
    }

    @Nested
    @DisplayName("print pages")
    class PrintPages {
        private static final Path ENCOUNTER = Path.of(System.getProperty("basedir", ""))
                .toAbsolutePath().resolve("src/main/webapp/WEB-INF/jsp/encounter");
        private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
        private static final Pattern JSP_DIRECTIVE = Pattern.compile("<%@.*?%>", Pattern.DOTALL);
        private static final Pattern JAVA_LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");

        private String source(String page) throws IOException {
            String jsp = Files.readString(ENCOUNTER.resolve(page), StandardCharsets.UTF_8);
            return JAVA_LINE_COMMENT.matcher(JSP_COMMENT.matcher(jsp).replaceAll("")).replaceAll("");
        }

        @Test
        @DisplayName("should not link the historical legacy chart from the modern chart header")
        void shouldNotLinkHistoricalRecords_fromModernChartHeader() throws IOException {
            // The header once carried a "Historical legacy chart (read only)" link. It was removed on
            // request: the report route and its own authorization are unchanged, but the chart no
            // longer advertises it.
            assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp")))
                    .doesNotContain("chartHistoricalRecordsLink")
                    .doesNotContain("ViewReportecharthistory")
                    .doesNotContain("encounter.historicalChart.title");
        }

        @Test
        @DisplayName("should load a request-owned model for the request's own, authorized patient")
        void shouldLoadRequestOwnedModel_forTheRequestPatient() throws IOException {
            String controller = Files.readString(Path.of(
                    "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EncounterWindowController.java"),
                    StandardCharsets.UTF_8);
            String historyAssembler = Files.readString(Path.of(
                    "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/CarlosEchartHistoryPrintViewModelAssembler.java"),
                    StandardCharsets.UTF_8);
            String encounterAssembler = Files.readString(Path.of(
                    "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/CarlosEncounterPrintViewModelAssembler.java"),
                    StandardCharsets.UTF_8);

            assertThat(controller)
                    .doesNotContain("getAttribute(\"EctSessionBean\")")
                    .doesNotContain("setAttribute(\"EctSessionBean\"")
                    .contains("EncounterPatientContext.requireDemographicNo(request)")
                    .contains("HttpStatus.BAD_REQUEST")
                    .contains("securityInfoManager.hasPrivilege(user, \"_eChart\", SecurityInfoManager.READ, printedPatient)")
                    .contains("securityInfoManager.isAllowedAccessToPatientRecord(user, Integer.valueOf(printedPatient))")
                    .contains("echartHistoryPrintAssembler.assemble(user, printedPatient, echartid)")
                    .contains("encounterPrintAssembler.assemble(user, printedPatient, echartid)");
            assertThat(historyAssembler)
                    .doesNotContain("getAttribute(\"EctSessionBean\")")
                    .doesNotContain("setAttribute(\"EctSessionBean\"")
                    .contains("securityInfoManager.isAllowedAccessToPatientRecord(user, patientId)")
                    .contains("ec.getDemographicNo() == patientId");
            assertThat(historyAssembler.indexOf("isAllowedAccessToPatientRecord("))
                    .isLessThan(historyAssembler.indexOf("eChartDao.find("));
            assertThat(encounterAssembler).contains("historyPrintAssembler.assemble(user, printedPatient, echartid)");

            // Behavioral verification of the assembler itself: record exclusions, own revision, cross-patient revision.
            io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao providers =
                    mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
            CarlosEchartHistoryPrintViewModelAssembler assembler =
                    new CarlosEchartHistoryPrintViewModelAssembler(charts, demographics, providers, security);
            when(security.isAllowedAccessToPatientRecord(login, Integer.valueOf(A))).thenReturn(false);
            assertThatThrownBy(() -> assembler.assemble(login, A, "41"))
                    .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
            verifyNoInteractions(charts, demographics, providers);

            when(security.isAllowedAccessToPatientRecord(login, Integer.valueOf(A))).thenReturn(true);
            EChart otherPatient = new EChart();
            otherPatient.setId(42);
            otherPatient.setDemographicNo(B);
            otherPatient.setEncounter("Beta encounter");
            when(charts.find(42)).thenReturn(otherPatient);
            CarlosEchartHistoryPrintViewModel crossPatient = assembler.assemble(login, A, "42");
            assertThat(crossPatient.encounterText()).isEmpty();
            assertThat(crossPatient.patientLastName()).isEqualTo("FAKE-Alpha");

            EChart own = new EChart();
            own.setId(41);
            own.setDemographicNo(Integer.parseInt(A));
            own.setSocialHistory("Alpha history");
            own.setEncounter("Alpha encounter");
            when(charts.find(41)).thenReturn(own);
            CarlosEchartHistoryPrintViewModel printed = assembler.assemble(login, A, "41");
            assertThat(printed.socialHistory()).isEqualTo("Alpha history");
            assertThat(printed.encounterText()).isEqualTo("Alpha encounter");
            assertThat(printed.patientLastName()).isEqualTo("FAKE-Alpha");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"encounterPrint.jsp", "echarthistoryprint.jsp"})
        @DisplayName("should encode every printed patient and chart field")
        void shouldEncodePrintedFields_forEachPrintPage(String page) throws IOException {
            String source = source(page);

            assertThat(source)
                    .doesNotContain("getAttribute(\"EctSessionBean\")")
                    .doesNotContain("setAttribute(\"EctSessionBean\"")
                    .doesNotContain("<c:out");
            assertThat(JSP_DIRECTIVE.matcher(source).replaceAll("")).doesNotContain("<%");
            for (String field : new String[]{"patientLastName", "patientFirstName", "socialHistory", "familyHistory",
                    "medicalHistory", "ongoingConcerns", "reminders", "encounterText"}) {
                assertThat(source).as(field).contains("<carlos:encode value=\"${page." + field + "}\"");
            }
        }

        @Test
        @DisplayName("should print the revision the legacy editor window shows")
        void shouldPassWindowRevision_fromLegacyPrintButton() throws IOException {
            assertThat(source("includes/encounter-row-three.jspf"))
                    .contains("data-print-url=\"${carlos:forHtmlAttribute(ctx)}/encounter/ViewEncounterPrint?demographicNo=${carlos:forUriComponent(bean.demographicNo)}"
                            + "&amp;echartid=${carlos:forUriComponent(bean.EChartId)}\"");
        }

        @Test
        @DisplayName("should retain the historical revision bean contract while retiring the editor")
        void shouldRetainResolvableRevisionProperty_whenLegacyEditorIsRetired() throws Exception {
            // getEChartId() is the bean property "EChartId": JavaBeans keeps a leading pair of
            // capitals, so ${bean.eChartId} would not resolve and the editor page would fail.
            Set<String> properties = Arrays.stream(Introspector.getBeanInfo(EctSessionBean.class).getPropertyDescriptors())
                    .map(PropertyDescriptor::getName).collect(Collectors.toSet());
            assertThat(properties).contains("EChartId").doesNotContain("eChartId");

            assertThat(source("Index2.jsp"))
                    .doesNotContain("response.sendRedirect(")
                    .doesNotContain("name=\"eChartId\"")
                    .doesNotContain("bean.eChartId");
            assertThat(source("includes/encounter-row-three.jspf")).doesNotContain("bean.eChartId");
        }

        @Test
        @DisplayName("should render the legacy editor's appointment encoded")
        void shouldEncodeAppointment_inLegacyEditorForm() throws IOException {
            assertThat(source("includes/encounter-row-three.jspf"))
                    .contains("<input type=\"hidden\" name=\"appointment_no\" value=\"<carlos:encode value='${bean.appointmentNo}' context=\"htmlAttribute\"/>\"/>")
                    .doesNotContain("value=\"${bean.appointmentNo}\"");
        }

        @Test
        @DisplayName("should redirect the retired editor to the modern chart without a legacy save form")
        void shouldRedirectToModernChart_whenLegacyEditorIsRetired() throws IOException {
            // The retained print route still handles historical revisions; entry redirects in the controller (DEF-260).
            String controller = Files.readString(Path.of(
                    "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctIncomingEncounterController.java"),
                    StandardCharsets.UTF_8);
            assertThat(controller)
                    .contains("LocalAddress.of(\"/casemgmt/ViewForward\")")
                    .contains(".with(\"action\", \"view\")")
                    .contains(".with(\"demographicNo\",")
                    .contains("return \"redirect:\" + target;");
            assertThat(source("Index2.jsp"))
                    .doesNotContain("<form name=\"encForm\"")
                    .doesNotContain("action=\"SaveEncounter2\"")
                    .doesNotContain("response.sendRedirect(");
        }
    }
}
