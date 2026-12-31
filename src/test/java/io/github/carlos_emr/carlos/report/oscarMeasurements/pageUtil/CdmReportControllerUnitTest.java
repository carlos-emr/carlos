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

package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportCalculator;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportDefinitionLoader;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportShare;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmTestFrequency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The chronic disease reports, asked through the page servlet: which rows of a form are taken, what is refused, and
 * the sentences of a report. A row's type and instructions must be those that the server put on the form.
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("Chronic disease reports")
class CdmReportControllerUnitTest {

    private static final String ADDRESS = "/oscarReport/oscarMeasurements/";
    private static final String GROUP = "FAKE-OMD-CDM";
    private static final String CURRENT = "Provided/Revised/Reviewed";
    private static final String FORMER = "Yes/No";
    private static final String INVALID_DATE = "The date of AACP is invalid";
    private static final String INVALID_VALUE = "AACP is invalid";
    private static final String INVALID_SELECTION =
            "CDM report selection is invalid; reopen the report form.";

    private final CdmReportDefinitionLoader definitions = mock(CdmReportDefinitionLoader.class);
    private final CdmReportCalculator reports = mock(CdmReportCalculator.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        MeasurementType plan = new MeasurementType();
        plan.setType("AACP");
        plan.setMeasuringInstruction(CURRENT);
        when(definitions.load(any())).thenReturn(new RptMeasurementTypesBeanHandler(
                List.of(new RptMeasurementTypesBean(6, "AACP", "Asthma Action Plan", "Asthma Action Plan", CURRENT, "18")),
                List.of(new RptMeasuringInstructionBeanHandler(List.of(plan), Map.of("AACP", List.of(FORMER))))));
        when(definitions.rule(anyString(), anyString())).thenReturn(Optional.empty());
        pages = PageServletFixture.with(security, CdmReportController.class, () -> new CdmReportController(definitions,
                new CdmReportFormParser(definitions), reports));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SetupSelectCDMReport", "PatientsMetGuidelineCDMReport", "PatientsInAbnormalRangeCDMReport",
            "FrequencyOfRelevantTestsCDMReport", "InitializePatientsMetGuidelineCDMReport",
            "InitializePatientsInAbnormalRangeCDMReport", "InitializeFrequencyOfRelevantTestsCDMReport"})
    void shouldRefuseTheRequest_whenTheUserMayNotReadReports(String page) throws Exception {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);

        assertThat(pages.send(pages.signedIn("POST", ADDRESS + page)).getStatus()).isEqualTo(403);

        verifyNoInteractions(definitions, reports);
    }

    @Test
    void shouldOfferTheGroups_whenAReportIsChosen() throws Exception {
        when(definitions.groupNames()).thenReturn(List.of(GROUP, "FAKE other"));
        MockHttpServletRequest request = pages.signedIn("GET", ADDRESS + "SetupSelectCDMReport");

        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarReport/oscarMeasurements/SelectCDMReport.jsp");

        assertThat(request.getAttribute("CDMGroups")).isEqualTo(List.of(GROUP, "FAKE other"));
    }

    @ParameterizedTest
    @CsvSource({"GET, PatientsMetGuidelineCDMReport", "POST, PatientsMetGuidelineCDMReport",
            "POST, PatientsInAbnormalRangeCDMReport", "POST, FrequencyOfRelevantTestsCDMReport"})
    void shouldOpenTheFormOfTheGroup_whenAReportIsChosen(String method, String page) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, ADDRESS + page);
        request.setParameter("value(CDMgroup)", GROUP);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(form(page));

        verify(definitions).load(GROUP);
        assertThat(request.getAttribute("CDMGroup")).isEqualTo(GROUP);
        assertThat(((RptMeasurementTypesBeanHandler) request.getAttribute("measurementTypes"))
                .getMeasurementTypeVector()).extracting(RptMeasurementTypesBean::getType).containsExactly("AACP");
        LocalDate today = LocalDate.now();
        assertThat(request.getAttribute("today"))
                .isEqualTo(today.getYear() + "-" + today.getMonthValue() + "-" + today.getDayOfMonth());
        assertThat(request.getAttribute("lastYear")).isEqualTo(CdmReportController.aYearBefore(today));
        assertThat(request.getAttribute(CdmReportContexts.PARAMETER)).asString().hasSize(36);
        // Another window may have a form of another group.
        assertThat(request.getSession().getAttribute("CDMGroup")).isNull();
        assertThat(request.getSession().getAttribute("measurementTypes")).isNull();
    }

    /** The form refuses a day that is not in the calendar. */
    @ParameterizedTest
    @CsvSource({"2027-03-05, 2026-3-5", "2028-02-29, 2027-2-28", "2028-12-31, 2027-12-31"})
    void shouldBeginAYearBefore_withADayOfTheCalendar(LocalDate today, String expected) {
        assertThat(CdmReportController.aYearBefore(today)).isEqualTo(expected);
    }

    @Test
    void shouldOpenAFormWithoutAName_whenNoGroupIsSent() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", ADDRESS + "PatientsMetGuidelineCDMReport");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("CDMGroup")).isEqualTo("");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE\nline", "FAKE \u0000"})
    void shouldRefuseTheGroup_whenItIsNoName(String group) throws Exception {
        assertThat(open("PatientsMetGuidelineCDMReport", group).getStatus()).isEqualTo(400);
        verifyNoInteractions(definitions);
    }

    @Test
    void shouldRefuseTheGroup_whenItIsLongerThanItsColumn() throws Exception {
        assertThat(open("PatientsMetGuidelineCDMReport", "x".repeat(101)).getStatus()).isEqualTo(400);
        verifyNoInteractions(definitions);
        assertThat(open("PatientsMetGuidelineCDMReport", "x".repeat(100)).getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse open(String page, String group) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", ADDRESS + page);
        request.setParameter("value(CDMgroup)", group);
        return pages.send(request);
    }

    private static String form(String page) {
        return "/WEB-INF/jsp" + ADDRESS + "Initialize" + page + ".jsp";
    }

    /** The first row of each form is ticked, with the former instruction. */
    @Nested
    @DisplayName("sent form")
    class SentForm {

        private static final String GUIDELINE = "PatientsMetGuidelineCDMReport";
        private static final String RANGE = "PatientsInAbnormalRangeCDMReport";
        private static final String FREQUENCY = "FrequencyOfRelevantTestsCDMReport";

        private String page;
        private MockHttpServletRequest request;

        private void fill(String report) throws Exception {
            page = report;
            MockHttpServletRequest opened = pages.signedIn("POST", ADDRESS + report);
            opened.setParameter("value(CDMgroup)", GROUP);
            pages.send(opened);
            clearInvocations(definitions);
            request = pages.signedIn("POST", ADDRESS + "Initialize" + report);
            request.setSession(opened.getSession());
            request.setParameter(CdmReportContexts.PARAMETER,
                    (String) opened.getAttribute(CdmReportContexts.PARAMETER));
            String group = switch (report) {
                case GUIDELINE -> {
                    request.setParameter("guidelineCheckbox", "0");
                    request.setParameter("startDateB", "2025-01-01");
                    request.setParameter("endDateB", "2026-01-01");
                    request.setParameter("guidelineB", "Provided");
                    request.setParameter("value(aboveBelow0)", ">");
                    yield "";
                }
                case RANGE -> {
                    request.setParameter("abnormalCheckbox", "0");
                    request.setParameter("startDateC", "2025-01-01");
                    request.setParameter("endDateC", "2026-01-01");
                    request.setParameter("lowerBound", "3");
                    request.setParameter("upperBound", "5");
                    yield "C";
                }
                default -> {
                    request.setParameter("frequencyCheckbox", "0");
                    request.setParameter("startDateD", "2025-01-01");
                    request.setParameter("endDateD", "2026-01-01");
                    request.setParameter("exactly", "1");
                    request.setParameter("moreThan", "0");
                    request.setParameter("lessThan", "2");
                    yield "D";
                }
            };
            request.setParameter("value(measurementType" + group + "0)", "AACP");
            request.setParameter("value(mNbInstrcs" + group + "0)", "1");
            request.setParameter("value(mInstrcsCheckbox" + group + "00)", FORMER);
        }

        private void assertRefused(String... errors) throws Exception {
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo(form(page));
            assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of(errors));
            assertThat(request.getAttribute("messages")).isNull();
            assertThat(request.getAttribute("CDMGroup")).isEqualTo(GROUP);
            verifyNoInteractions(reports);
        }

        private void assertConflict() throws Exception {
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getErrorMessage())
                    .isEqualTo("CDM report form expired or is invalid; reopen the report selection.");
            verifyNoInteractions(definitions, reports);
        }

        private List<?> lines(String title) throws Exception {
            MockHttpServletResponse response = pages.send(request);

            assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of());
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + ADDRESS + "CDMReport.jsp");
            assertThat(request.getAttribute("title")).isEqualTo(title);
            return (List<?>) request.getAttribute("messages");
        }

        @ParameterizedTest
        @ValueSource(strings = {GUIDELINE, RANGE, FREQUENCY})
        void shouldRefuseTheForm_whenItIsNotKnown(String report) throws Exception {
            fill(report);
            request.setParameter(CdmReportContexts.PARAMETER, "00000000-0000-0000-0000-000000000000");
            assertConflict();
        }

        @ParameterizedTest
        @ValueSource(strings = {GUIDELINE, RANGE, FREQUENCY})
        void shouldRefuseTheForm_whenItsTokenIsMissing(String report) throws Exception {
            fill(report);
            request.removeParameter(CdmReportContexts.PARAMETER);
            // A number that cannot be read must not lead to the page before the form is known.
            request.setParameter("exactly", "two");
            assertConflict();
        }

        @ParameterizedTest
        @CsvSource({GUIDELINE + ", ''", RANGE + ", C", FREQUENCY + ", D"})
        void shouldRefuseTheForm_whenTheTypeIsNotThatOfTheRow(String report, String group) throws Exception {
            fill(report);
            request.setParameter("value(measurementType" + group + "0)", "HIV");
            assertConflict();
        }

        @ParameterizedTest
        @CsvSource({GUIDELINE + ", ''", RANGE + ", C", FREQUENCY + ", D"})
        void shouldRefuseTheForm_whenTheInstructionIsNotOneOfTheRow(String report, String group) throws Exception {
            fill(report);
            request.setParameter("value(mInstrcsCheckbox" + group + "00)", "FAKE-Patient Smith asked about inhaler");
            assertConflict();
        }

        @ParameterizedTest
        @CsvSource({GUIDELINE + ", guidelineCheckbox", RANGE + ", abnormalCheckbox", FREQUENCY + ", frequencyCheckbox"})
        void shouldRefuseTheRow_whenItsNumberIsNotOnTheForm(String report, String row) throws Exception {
            for (String number : List.of("abc", "", "9", "-1", "99999999999")) {
                fill(report);
                request.setParameter(row, number);
                assertRefused(INVALID_SELECTION);
            }
        }

        @ParameterizedTest
        @CsvSource({GUIDELINE + ", startDateB", GUIDELINE + ", endDateB", GUIDELINE + ", guidelineB",
                RANGE + ", startDateC", RANGE + ", upperBound", RANGE + ", lowerBound", FREQUENCY + ", endDateD"})
        void shouldRefuseTheRow_whenOneOfItsFieldsWasNotSent(String report, String field) throws Exception {
            fill(report);
            request.removeParameter(field);
            assertRefused(INVALID_SELECTION);
        }

        @ParameterizedTest
        @CsvSource({GUIDELINE + ", startDateB", GUIDELINE + ", endDateB", RANGE + ", startDateC", RANGE + ", endDateC",
                FREQUENCY + ", startDateD", FREQUENCY + ", endDateD"})
        void shouldRefuseTheDate_whenItIsNone(String report, String field) throws Exception {
            fill(report);
            request.setParameter(field, "not-a-date");
            assertRefused(INVALID_DATE);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "NaN", "Infinity", "not a number"})
        void shouldRefuseTheGuideline_whenItIsNoNumber(String guideline) throws Exception {
            when(definitions.isNumeric("AACP")).thenReturn(true);
            fill(GUIDELINE);
            // The line for all instructions needs the number too.
            request.removeParameter("value(mInstrcsCheckbox00)");
            request.setParameter("guidelineB", guideline);
            assertRefused(INVALID_VALUE);
        }

        @Test
        void shouldNameDatesAndGuideline_whenAllAreWrong() throws Exception {
            when(definitions.isNumeric("AACP")).thenReturn(true);
            fill(GUIDELINE);
            request.setParameter("guidelineB", "not a number");
            request.setParameter("startDateB", "invalid");
            request.setParameter("endDateB", "invalid");
            assertRefused(INVALID_DATE, INVALID_DATE, INVALID_VALUE);
        }

        @ParameterizedTest
        @ValueSource(strings = {"lowerBound", "upperBound"})
        void shouldRefuseTheBound_whenItIsNoNumber(String bound) throws Exception {
            when(definitions.isNumeric("AACP")).thenReturn(true);
            fill(RANGE);
            request.setParameter(bound, "not a number");
            assertRefused(INVALID_VALUE);
        }

        @Test
        void shouldApplyTheRuleOfTheInstruction_toTheGuideline() throws Exception {
            when(definitions.rule("AACP", FORMER)).thenReturn(Optional.of(rule("\\d+", 2.0, 8.0)));
            fill(GUIDELINE);
            request.setParameter("guidelineB", "9");
            assertRefused("AACP is not in the range 2.0 through 8.0");

            when(definitions.rule("AACP", FORMER)).thenReturn(Optional.of(rule("\\d+", null, null)));
            fill(GUIDELINE);
            request.setParameter("guidelineB", "Provided");
            assertRefused(INVALID_VALUE);

            when(definitions.rule("AACP", FORMER)).thenReturn(Optional.of(rule("\\d{1,3}/\\d{1,3}", null, null)));
            fill(GUIDELINE);
            request.setParameter("guidelineB", "80/120");
            assertRefused("Blood Pressure must be in ###/### format");
        }

        @Test
        void shouldApplyTheRuleOfTheInstruction_toBothBounds() throws Exception {
            when(definitions.rule("AACP", FORMER)).thenReturn(Optional.of(rule("\\d+", 2.0, 8.0)));
            fill(RANGE);
            request.setParameter("upperBound", "9");
            request.setParameter("lowerBound", "1");
            assertRefused("The upper bound value of AACP is not in the range 2.0 through 8.0");

            fill(RANGE);
            request.setParameter("lowerBound", "1");
            assertRefused("The lower bound value of AACP is not in the range 2.0 through 8.0");

            when(definitions.rule("AACP", FORMER)).thenReturn(Optional.of(rule("\\d+", null, null)));
            fill(RANGE);
            request.setParameter("lowerBound", "low");
            assertRefused("The lower bound value of AACP is invalid");
        }

        private static Validations rule(String expression, Double min, Double max) {
            Validations rule = new Validations();
            rule.setRegularExp(expression);
            rule.setMinValue(min);
            rule.setMaxValue(max);
            return rule;
        }

        @ParameterizedTest
        @ValueSource(strings = {"exactly", "moreThan", "lessThan"})
        void shouldRefuseTheNumberOfTimes_whenItIsMissingOrNegative(String field) throws Exception {
            fill(FREQUENCY);
            request.setParameter(field, "-1");
            assertRefused(INVALID_VALUE);

            fill(FREQUENCY);
            request.setParameter(field, "");
            assertRefused(INVALID_VALUE);

            fill(FREQUENCY);
            request.removeParameter(field);
            assertRefused(INVALID_VALUE);
        }

        @Test
        void shouldRefuseTheNumberOfTimes_whenItCannotBeRead() throws Exception {
            fill(FREQUENCY);
            request.setParameter("moreThan", "two");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(form(FREQUENCY));

            assertThat(request.getAttribute("fieldErrors")).asString().contains("moreThan");
            verifyNoInteractions(reports);
        }

        @Test
        void shouldReportWithoutLines_whenNoRowIsTicked() throws Exception {
            fill(GUIDELINE);
            request.removeParameter("guidelineCheckbox");
            assertThat(lines("Percentage of patient who met guideline")).isEmpty();
            verifyNoInteractions(reports);
        }

        @Test
        void shouldBeginWithThePatientsSeen_whenTheyAreAskedFor() throws Exception {
            when(reports.patientsSeen("2025-02-03", "2025-03-04")).thenReturn(1234);
            for (String report : List.of(GUIDELINE, RANGE, FREQUENCY)) {
                fill(report);
                request.setParameter("patientSeenCheckbox", "patientSeen");
                request.setParameter("startDateA", "2025-02-03");
                request.setParameter("endDateA", "2025-03-04");
                pages.send(request);
                assertThat(request.getAttribute("messages")).asInstanceOf(
                        org.assertj.core.api.InstanceOfAssertFactories.LIST)
                        .startsWith("There are 1234 patients seen from 2025-02-03 to 2025-03-04", "");
            }
        }

        @Test
        void shouldTellHowManyMetTheGuideline_forEachInstruction() throws Exception {
            fill(GUIDELINE);
            request.setParameter("value(aboveBelow0)", "<");
            request.setParameter("guidelineB", "7");
            when(reports.metGuideline(new CdmReportRow<>("AACP", List.of(FORMER), "2025-01-01", "2026-01-01",
                    new Guideline("<", "7")))).thenReturn(List.of(new CdmReportShare(FORMER, 1, 2, false),
                    new CdmReportShare("", 1, 3, false)));

            assertThat(lines("Percentage of patient who met guideline")).asList().containsExactly(
                    "From 2025-01-01 to 2026-01-01: AACP Yes/No -> (1.0/2.0) 50.0% of patients is < 7",
                    "From 2025-01-01 to 2026-01-01: AACP  -> (1.0/3.0) 33.0% of patients is < 7");
        }

        @Test
        void shouldNameTheAnswer_whenTheReadingsAreNoNumbers() throws Exception {
            fill(GUIDELINE);
            when(reports.metGuideline(any())).thenReturn(List.of(new CdmReportShare(FORMER, 1, 2, true)));
            assertThat(lines("Percentage of patient who met guideline")).asList().containsExactly(
                    "From 2025-01-01 to 2026-01-01: AACP Yes/No -> Provided (1.0/2.0) 50.0% of patients");

            fill(RANGE);
            when(reports.inRange(any())).thenReturn(List.of(new CdmReportShare(FORMER, 1, 2, true)));
            assertThat(lines("Percentage of Patient in Abnormal Range")).asList().containsExactly(
                    "From 2025-01-01 to 2026-01-01: AACP Yes/No -> 5 (1.0/2.0)50.0% of patients");
        }

        @Test
        void shouldTellHowManyAreInTheRange_forEachInstruction() throws Exception {
            fill(RANGE);
            when(reports.inRange(new CdmReportRow<>("AACP", List.of(FORMER), "2025-01-01", "2026-01-01",
                    new Range("3", "5")))).thenReturn(List.of(new CdmReportShare(FORMER, 1, 2, false),
                    new CdmReportShare("", 0, 0, false)));

            assertThat(lines("Percentage of Patient in Abnormal Range")).asList().containsExactly(
                    "From 2025-01-01 to 2026-01-01: AACP Yes/No -> From 3 to 5: (1.0/2.0)50.0 % of patients",
                    "From 2025-01-01 to 2026-01-01: AACP  -> From 3 to 5: (0.0/0.0)0.0 % of patients");
        }

        @Test
        void shouldTellHowOftenTheTestWasDone_forEachInstruction() throws Exception {
            fill(FREQUENCY);
            when(reports.frequency(new CdmReportRow<>("AACP", List.of(FORMER), "2025-01-01", "2026-01-01",
                    new Frequency(1, 0, 2)))).thenReturn(List.of(new CdmTestFrequency(FORMER, 4, 1, 3, 2)));

            String start = "From 2025-01-01 to 2026-01-01: AACP Yes/No -> ";
            assertThat(lines("Frequency of Relevant Test Being Performed")).asList().containsExactly(
                    start + "1.0/4.0 (25.0%) of patients has done the test for exactly 1 times",
                    start + "3.0/4.0 (75.0%) of patients has done the test for more than 0 times",
                    start + "2.0/4.0 (50.0%) of patients has done the test for less than 2 times", "");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "=", ">=", "<=", " >", "> ", "<>", "> 0 OR 1=1 OR dataField >"})
        void shouldLeaveTheRowOut_whenTheComparisonIsNotOfferedByThePage(String comparator) throws Exception {
            fill(GUIDELINE);
            request.setParameter("value(aboveBelow0)", comparator);
            assertThat(lines("Percentage of patient who met guideline")).isEmpty();
            verifyNoInteractions(reports);
        }

        @Test
        void shouldTakeTheInstructionsOfTheForm_whenAnotherNumberOfThemIsSent() throws Exception {
            fill(GUIDELINE);
            request.setParameter("value(mNbInstrcs0)", Integer.toString(Integer.MAX_VALUE));
            request.setParameter("value(mInstrcsCheckbox01)", CURRENT);

            pages.send(request);

            verify(reports).metGuideline(new CdmReportRow<>("AACP", List.of(FORMER, CURRENT), "2025-01-01",
                    "2026-01-01", new Guideline(">", "Provided")));
        }

        @Test
        void shouldShowNoReport_whenTheDatabaseFails() throws Exception {
            when(reports.metGuideline(any())).thenThrow(new IllegalStateException("FAKE database fault"));
            when(reports.inRange(any())).thenThrow(new IllegalStateException("FAKE database fault"));
            when(reports.frequency(any())).thenThrow(new IllegalStateException("FAKE database fault"));
            for (String report : List.of(GUIDELINE, RANGE, FREQUENCY)) {
                fill(report);
                assertThat(pages.send(request).getStatus()).isEqualTo(500);
                assertThat(request.getAttribute("messages")).isNull();
            }
        }
    }
}
