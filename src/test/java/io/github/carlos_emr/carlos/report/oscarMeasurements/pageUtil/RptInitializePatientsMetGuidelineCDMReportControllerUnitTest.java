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

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Unit tests for the request guards on the CDM "patients who met guideline" report: the
 * submitted above/below operator selects a constant statement and is never concatenated, and a
 * row's hidden type/instruction fields must match what the server rendered for that row.
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("RptInitializePatientsMetGuidelineCDMReportController request guards")
class RptInitializePatientsMetGuidelineCDMReportControllerUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should accept the two operators the met-guideline form offers")
    void shouldAcceptFormOperators_forAboveAndBelow() {
        assertThat(RptInitializePatientsMetGuidelineCDMReportController.guidelineComparator(">")).isEqualTo(">");
        assertThat(RptInitializePatientsMetGuidelineCDMReportController.guidelineComparator("<")).isEqualTo("<");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "=", ">=", "<=", " >", "> ", "<>", "> 0 OR 1=1 OR dataField >", "<' OR '1'='1", ";DROP TABLE measurements;--"})
    @DisplayName("should reject any other comparator, including injection payloads")
    void shouldReturnNull_forUnsupportedComparator(String raw) {
        assertThat(RptInitializePatientsMetGuidelineCDMReportController.guidelineComparator(raw)).isNull();
    }

    @Test
    @DisplayName("should bind the guideline and use only a fixed operator in every statement")
    void shouldUseFixedOperatorAndBoundGuideline_inEveryStatement() {
        List<String> statements = List.of(
                RptInitializePatientsMetGuidelineCDMReportController.SQL_MET_ABOVE_WITH_INSTRUCTION,
                RptInitializePatientsMetGuidelineCDMReportController.SQL_MET_BELOW_WITH_INSTRUCTION,
                RptInitializePatientsMetGuidelineCDMReportController.SQL_MET_ABOVE,
                RptInitializePatientsMetGuidelineCDMReportController.SQL_MET_BELOW);
        assertThat(statements).isNotEmpty().allSatisfy(sql -> assertThat(sql).matches(".* AND dataField [<>] :guideline"));
        assertThat(RptInitializePatientsMetGuidelineCDMReportController.SQL_MET_ABOVE_WITH_INSTRUCTION)
                .contains("measuringInstruction = :measuringInstruction").endsWith("> :guideline");
        assertThat(RptInitializePatientsMetGuidelineCDMReportController.SQL_MET_BELOW).endsWith("< :guideline")
                .doesNotContain("measuringInstruction");
    }

    /**
     * Drives {@code execute()} with the raw {@code value(...)} request parameters, as Tomcat
     * delivers them, against a session whose {@code measurementTypes} lists one AACP row.
     */
    @Nested
    @DisplayName("tampered row selectors")
    class TamperedSelectors {

        private static final String GROUP = "FAKE-OMD-CDM";
        private static final String CURRENT = "Provided/Revised/Reviewed";

        private MockedStatic<LoggedInInfo> loggedInInfo;
        private org.springframework.mock.web.MockHttpServletRequest request;
        private HttpServletResponse response;
        private MeasurementDao measurementDao;
        private FormsDao formsDao;
        private MeasurementTypeDao typeDao;
        private ValidationsDao validationsDao;
        /** The form of the controller that was made last. */
        private RptInitializeFrequencyOfRelevantTestsCDMReportForm lastForm;
        /** The form of the controller that was made last. */
        private RptInitializePatientsMetGuidelineCDMReportForm form;

        @BeforeEach
        void setUp() {
            SecurityInfoManager securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
            MeasurementGroupDao groupDao = createAndRegisterMock(MeasurementGroupDao.class);
            typeDao = createAndRegisterMock(MeasurementTypeDao.class);
            validationsDao = createAndRegisterMock(ValidationsDao.class);
            measurementDao = createAndRegisterMock(MeasurementDao.class);
            formsDao = createAndRegisterMock(FormsDao.class);

            request = org.mockito.Mockito.spy(new org.springframework.mock.web.MockHttpServletRequest());
            response = mock(HttpServletResponse.class);
            HttpSession session = request.getSession();
            LoggedInInfo loggedIn = mock(LoggedInInfo.class);
            loggedInInfo = mockStatic(LoggedInInfo.class);
            loggedInInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedIn);
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_report"), eq("r"), isNull()))
                    .thenReturn(true);

            MeasurementGroup groupRow = new MeasurementGroup();
            groupRow.setName(GROUP);
            groupRow.setTypeDisplayName("Asthma Action Plan");
            when(groupDao.findByName(GROUP)).thenReturn(new ArrayList<>(List.of(groupRow)));
            MeasurementType aacp = mock(MeasurementType.class);
            when(aacp.getId()).thenReturn(6);
            when(aacp.getType()).thenReturn("AACP");
            when(aacp.getTypeDisplayName()).thenReturn("Asthma Action Plan");
            when(aacp.getTypeDescription()).thenReturn("Asthma Action Plan");
            when(aacp.getMeasuringInstruction()).thenReturn(CURRENT);
            when(aacp.getValidation()).thenReturn("18");
            when(typeDao.findByTypeDisplayName("Asthma Action Plan")).thenReturn(List.of(aacp));
            when(measurementDao.findDistinctMeasuringInstructionsByTypes(anyCollection()))
                    .thenReturn(Map.of("AACP", List.of("Yes/No")));
            // The same definitions the CDM setup page stores for the report forms, built before the
            // session stub so its DAO calls are not caught inside an in-progress when().
            RptMeasurementTypesBeanHandler definitions = new RptMeasurementTypesBeanHandler(GROUP);
            session.setAttribute("measurementTypes", definitions);
            String context = CdmReportContexts.issue(request, Map.of(CdmReportContexts.MEASUREMENT_TYPES, definitions));
            request.setParameter(CdmReportContexts.PARAMETER, context);
            clearInvocations(measurementDao);
        }

        @AfterEach
        void tearDown() {
            loggedInInfo.close();
        }

        private RptInitializePatientsMetGuidelineCDMReportController actionForRow0(String type, String instruction) {
            return actionForRow(0, type, instruction);
        }

        private RptInitializePatientsMetGuidelineCDMReportController actionForRow(int row, String type, String instruction) {
            request.setParameter("value(measurementType" + row + ")", type);
            request.setParameter("value(mNbInstrcs" + row + ")", "1");
            if (instruction != null) request.setParameter("value(mInstrcsCheckbox" + row + "0)", instruction);
            else request.removeParameter("value(mInstrcsCheckbox" + row + "0)");
            request.setParameter("value(aboveBelow" + row + ")", ">");
            RptInitializePatientsMetGuidelineCDMReportController action = newController(RptInitializePatientsMetGuidelineCDMReportController.class);
            form = new RptInitializePatientsMetGuidelineCDMReportForm();
            form.setGuidelineCheckbox(new String[] {Integer.toString(row)});
            form.setStartDateB(new String[] {"2025-01-01"});
            form.setEndDateB(new String[] {"2026-01-01"});
            form.setGuidelineB(new String[] {"Provided"});
            return action;
        }

        private RptInitializePatientsMetGuidelineCDMReportController actionForRawIndex(String rawIndex) {
            request.setParameter("value(measurementType0)", "AACP");
            request.setParameter("value(mNbInstrcs0)", "1");
            request.setParameter("value(mInstrcsCheckbox00)", "Yes/No");
            request.setParameter("value(aboveBelow0)", ">");
            RptInitializePatientsMetGuidelineCDMReportController action = newController(RptInitializePatientsMetGuidelineCDMReportController.class);
            form = new RptInitializePatientsMetGuidelineCDMReportForm();
            form.setGuidelineCheckbox(new String[] {rawIndex});
            form.setStartDateB(new String[] {"2025-01-01"});
            form.setEndDateB(new String[] {"2026-01-01"});
            form.setGuidelineB(new String[] {"Provided"});
            return action;
        }

        private void useNumericValidation() {
            MeasurementType type = mock(MeasurementType.class);
            when(type.getValidation()).thenReturn("18");
            when(typeDao.findByType("AACP")).thenReturn(List.of(type));
            Validations numeric = new Validations();
            numeric.setNumeric(true);
            when(validationsDao.find((Object) Integer.valueOf(18))).thenReturn(numeric);
        }

        @ParameterizedTest
        @ValueSource(strings = {"PatientsMetGuideline", "PatientsInAbnormalRange", "FrequencyOfRelevantTests"})
        void shouldRenderDateErrorsOnTheSameForm_withoutRunningReports(String kind) throws Exception {
            PageSupport action;
            Object rows;
            PageMessages messages = PageRequests.messageKeys();
            String suffix;
            String checkbox;
            String typePrefix;
            switch (kind) {
                case "PatientsMetGuideline" -> {
                    action = newController(RptInitializePatientsMetGuidelineCDMReportController.class);
                    suffix = "B";
                    checkbox = "GuidelineCheckbox";
                    typePrefix = "measurementType";
                    RptInitializePatientsMetGuidelineCDMReportForm filled = new RptInitializePatientsMetGuidelineCDMReportForm();
                    filled.setGuidelineB(new String[]{"6"});
                    rows = filled;
                }
                case "PatientsInAbnormalRange" -> {
                    action = new RptInitializePatientsInAbnormalRangeCDMReportController(registered(MeasurementDao.class));
                    suffix = "C";
                    checkbox = "AbnormalCheckbox";
                    typePrefix = "measurementTypeC";
                    RptInitializePatientsInAbnormalRangeCDMReportForm filled = new RptInitializePatientsInAbnormalRangeCDMReportForm();
                    filled.setLowerBound(new String[]{"3"});
                    filled.setUpperBound(new String[]{"5"});
                    rows = filled;
                }
                default -> {
                    action = new RptInitializeFrequencyOfRelevantTestsCDMReportController(registered(MeasurementDao.class));
                    suffix = "D";
                    checkbox = "FrequencyCheckbox";
                    typePrefix = "measurementTypeD";
                    RptInitializeFrequencyOfRelevantTestsCDMReportForm filled = new RptInitializeFrequencyOfRelevantTestsCDMReportForm();
                    filled.setExactly(new int[]{1});
                    filled.setMoreThan(new int[]{0});
                    filled.setLessThan(new int[]{2});
                    rows = filled;
                }
            }
            request.setParameter("value(" + typePrefix + "0)", "AACP");
            Class<?> type = rows.getClass();
            type.getMethod("set" + checkbox, String[].class).invoke(rows, (Object) new String[]{"0"});
            type.getMethod("setStartDate" + suffix, String[].class).invoke(rows, (Object) new String[]{"not-a-date"});
            type.getMethod("setEndDate" + suffix, String[].class).invoke(rows, (Object) new String[]{"2026-10-05"});

            assertThat(PageRequests.call(action, "execute", request, response, messages, rows)).isEqualTo("input");
            assertThat(messages.errors()).containsExactly("oscarReport.CDMReport.msgInvalidDate:AACP");
            verify(response, never()).sendRedirect(anyString());
            verifyNoInteractions(measurementDao, formsDao);
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        private RptInitializeFrequencyOfRelevantTestsCDMReportController frequencyAction() {
            request.setParameter("value(measurementTypeD0)", "AACP");
            request.setParameter("value(mInstrcsCheckboxD00)", "Yes/No");
            var action = new RptInitializeFrequencyOfRelevantTestsCDMReportController(registered(MeasurementDao.class));
            lastForm = frequencyForm(null);
            return action;
        }

        /** One selected row; the count that {@code missing} names was not sent. */
        private static RptInitializeFrequencyOfRelevantTestsCDMReportForm frequencyForm(String missing) {
            var form = new RptInitializeFrequencyOfRelevantTestsCDMReportForm();
            form.setFrequencyCheckbox(new String[]{"0"});
            form.setStartDateD(new String[]{"2025-01-01"});
            form.setEndDateD(new String[]{"2026-01-01"});
            if (!"Exactly".equals(missing)) form.setExactly(new int[]{1});
            if (!"MoreThan".equals(missing)) form.setMoreThan(new int[]{0});
            if (!"LessThan".equals(missing)) form.setLessThan(new int[]{2});
            return form;
        }

        @ParameterizedTest
        @ValueSource(strings = {"Exactly", "MoreThan", "LessThan"})
        void shouldRefuseSelectedFrequencyRow_whenCountArrayIsMissing(String field) throws Exception {
            var action = frequencyAction();
            PageMessages messages = PageRequests.messageKeys();
            assertThat(action.execute(request, response, frequencyForm(field), PageRequests.noProblems(), messages)).isEqualTo("input");
            assertThat(messages.errors()).containsExactly("oscarReport.CDMReport.msgInvalidValue:AACP");
            verifyNoInteractions(measurementDao, formsDao);
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"Exactly", "MoreThan", "LessThan"})
        void shouldRefuseNegativeCounts_whenFrequencyRowIsSelected(String field) throws Exception {
            var action = frequencyAction();
            PageMessages messages = PageRequests.messageKeys();
            lastForm.getClass().getMethod("set" + field, int[].class).invoke(lastForm, (Object) new int[]{-1});
            assertThat(action.execute(request, response, lastForm, PageRequests.noProblems(), messages)).isEqualTo("input");
            assertThat(messages.errors()).containsExactly("oscarReport.CDMReport.msgInvalidValue:AACP");
            verifyNoInteractions(measurementDao, formsDao);
        }

        @Test
        void shouldRefuseExpiredFrequencyForm_beforeAnyReportQueries() throws Exception {
            var action = frequencyAction();
            request.setParameter(CdmReportContexts.PARAMETER, "00000000-0000-0000-0000-000000000000");
            assertThat(action.execute(request, response, lastForm, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("none");
            verify(response).sendError(eq(409), eq("oscarReport.CDMReport.msgStaleForm"));
            verifyNoInteractions(measurementDao, formsDao);
        }

        @Test
        void shouldRefuseUnknownFrequencyRow_withoutProducingAPartialReport() throws Exception {
            var action = frequencyAction();
            PageMessages messages = PageRequests.messageKeys();
            lastForm.setFrequencyCheckbox(new String[]{"9"});
            assertThat(action.execute(request, response, lastForm, PageRequests.noProblems(), messages)).isEqualTo("input");
            assertThat(messages.errors()).containsExactly("oscarReport.CDMReport.msgInvalidSelection");
            verifyNoInteractions(measurementDao, formsDao);
        }

        @Test
        void shouldFailReport_whenFrequencyQueryFailsAfterValidation() {
            var action = frequencyAction();
            when(measurementDao.findByCreateDate(any(Date.class), any(Date.class)))
                    .thenThrow(new IllegalStateException("synthetic database fault"));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, lastForm, PageRequests.noProblems(), PageRequests.messageKeys()))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Unable to complete CDM frequency report");
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        @Test
        void shouldFailReport_whenRangeQueryFailsAfterValidation() {
            request.setParameter("value(measurementTypeC0)", "AACP");
            request.setParameter("value(mInstrcsCheckboxC00)", "Yes/No");
            var action = new RptInitializePatientsInAbnormalRangeCDMReportController(registered(MeasurementDao.class));
            RptInitializePatientsInAbnormalRangeCDMReportForm actionForm = new RptInitializePatientsInAbnormalRangeCDMReportForm();
            actionForm.setAbnormalCheckbox(new String[]{"0"});
            actionForm.setStartDateC(new String[]{"2025-01-01"});
            actionForm.setEndDateC(new String[]{"2026-01-01"});
            actionForm.setLowerBound(new String[]{"No"});
            actionForm.setUpperBound(new String[]{"Yes"});
            when(measurementDao.findLastEntered(any(Date.class), any(Date.class), eq("AACP"), eq("Yes/No")))
                    .thenThrow(new IllegalStateException("synthetic database fault"));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, actionForm, PageRequests.noProblems(), PageRequests.messageKeys()))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Unable to complete CDM range report");
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        @Test
        void shouldBindNumbersAndFullTimestamps_whenReportingNumericReadings() throws Exception {
            useNumericValidation();
            Timestamp entered = Timestamp.valueOf("2025-06-01 14:30:12");
            List<Object[]> latest = java.util.Collections.singletonList(new Object[] {123, entered});
            when(measurementDao.findLastEntered(any(Date.class), any(Date.class), eq("AACP"), eq("Yes/No")))
                    .thenReturn(latest);
            when(measurementDao.findLastEntered(any(Date.class), any(Date.class), eq("AACP")))
                    .thenReturn(latest);
            when(formsDao.runParameterizedNativeQuery(anyString(), any(Object[].class))).thenAnswer(call -> {
                Object[] parameters = (Object[]) call.getRawArguments()[1];
                assertThat(parameters).containsSubsequence("dateEntered", entered)
                        .containsSubsequence("guideline", new BigDecimal("9"));
                return java.util.Collections.singletonList(new Object[] {"10"});
            });
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRow0("AACP", "Yes/No");
            form.setGuidelineB(new String[] {"9"});

            assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("success");
            verify(formsDao, times(2)).runParameterizedNativeQuery(anyString(), any(Object[].class));
        }

        /** One patient whose first value fits, one of whom only the second fits, and one without a value. */
        @Test
        @DisplayName("should let only the first of several values entered at the same time count")
        void shouldCountOnlyTheFirstValue_whenSeveralWereEnteredAtTheSameTime() throws Exception {
            threePatients("AACP", "Provided", "Reviewed");
            var action = actionForRow0("AACP", "Yes/No");
            assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("success");
            assertThat(reportLines()).hasSize(2).allMatch(line -> line.contains("(1.0/3.0)"));

            request.setParameter("value(measurementTypeC0)", "AACP");
            request.setParameter("value(mInstrcsCheckboxC00)", "Yes/No");
            var range = newController(RptInitializePatientsInAbnormalRangeCDMReportController.class);
            var rangeForm = new RptInitializePatientsInAbnormalRangeCDMReportForm();
            rangeForm.setAbnormalCheckbox(new String[]{"0"});
            rangeForm.setStartDateC(new String[]{"2025-01-01"});
            rangeForm.setEndDateC(new String[]{"2026-01-01"});
            rangeForm.setLowerBound(new String[]{"Provided"});
            rangeForm.setUpperBound(new String[]{"Provided"});
            assertThat(range.execute(request, response, rangeForm, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("success");
            assertThat(reportLines()).first().asString().contains("Yes/No", "(1.0/3.0)");
        }

        @Test
        @DisplayName("should let only the first blood pressure count when the instruction does not matter")
        void shouldCountOnlyTheFirstBloodPressure_whenSeveralWereEnteredAtTheSameTime() throws Exception {
            MeasurementType bloodPressure = mock(MeasurementType.class);
            when(bloodPressure.getType()).thenReturn("BP");
            when(bloodPressure.getTypeDisplayName()).thenReturn("Asthma Action Plan");
            when(typeDao.findByTypeDisplayName("Asthma Action Plan")).thenReturn(List.of(bloodPressure));
            var definitions = new RptMeasurementTypesBeanHandler(GROUP);
            request.setParameter(CdmReportContexts.PARAMETER,
                    CdmReportContexts.issue(request, Map.of(CdmReportContexts.MEASUREMENT_TYPES, definitions)));
            threePatients("BP", "150/95", "120/80");
            var action = actionForRow0("BP", null);
            form.setGuidelineB(new String[] {"140/90"});

            assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("success");

            assertThat(reportLines()).singleElement().asString().contains("(1.0/3.0)");
        }

        private void threePatients(String type, String fits, String doesNotFit) {
            Timestamp entered = Timestamp.valueOf("2025-06-01 14:30:12");
            List<Object[]> latest = List.of(new Object[] {123, entered}, new Object[] {124, entered}, new Object[] {125, entered});
            when(measurementDao.findLastEntered(any(Date.class), any(Date.class), eq(type), anyString())).thenReturn(latest);
            when(measurementDao.findLastEntered(any(Date.class), any(Date.class), eq(type))).thenReturn(latest);
            var values = Map.of(123, List.of(measurement(fits), measurement(fits)),
                    124, List.of(measurement(doesNotFit), measurement(fits)), 125, List.<Measurement>of());
            when(measurementDao.findByDemographicNoTypeAndDate(any(), eq(entered), eq(type), anyString()))
                    .thenAnswer(call -> values.get(call.<Integer>getArgument(0)));
            when(measurementDao.findByDemoNoDateAndType(any(), eq(entered), eq(type)))
                    .thenAnswer(call -> values.get(call.<Integer>getArgument(0)));
        }

        private static Measurement measurement(String value) {
            Measurement measurement = new Measurement();
            measurement.setDataField(value);
            return measurement;
        }

        @SuppressWarnings("unchecked")
        private List<String> reportLines() {
            return (List<String>) request.getAttribute("messages");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "NaN", "Infinity", "not a number"})
        void shouldRejectInvalidNumericGuideline_whenNoInstructionIsSelected(String guideline) throws Exception {
            useNumericValidation();
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRow0("AACP", null);
            PageMessages messages = PageRequests.messageKeys();
            form.setGuidelineB(new String[] {guideline});

            assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo("input");
            assertThat(messages.errors()).containsExactly("oscarReport.CDMReport.msgInvalidValue:AACP");
            verifyNoInteractions(formsDao);
            verify(measurementDao, never()).findLastEntered(any(Date.class), any(Date.class), anyString());
        }

        @Test
        void shouldReportInvalidDatesAndGuidelineTogether() throws Exception {
            useNumericValidation();
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRow0("AACP", null);
            PageMessages messages = PageRequests.messageKeys();
            form.setGuidelineB(new String[] {"not a number"});
            form.setStartDateB(new String[] {"invalid"});
            form.setEndDateB(new String[] {"invalid"});

            assertThat(action.execute(request, response, form, PageRequests.noProblems(), messages)).isEqualTo("input");
            assertThat(messages.errors()).containsExactly(
                    "oscarReport.CDMReport.msgInvalidDate:AACP", "oscarReport.CDMReport.msgInvalidDate:AACP",
                    "oscarReport.CDMReport.msgInvalidValue:AACP");
            verifyNoInteractions(formsDao);
            verify(measurementDao, never()).findLastEntered(any(Date.class), any(Date.class), anyString());
        }

        @Test
        @DisplayName("should bound the instruction loop by the rendered list when a huge count is posted")
        void shouldIgnorePostedCount_whenInstructionCountIsHuge() throws Exception {
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRow0("AACP", "Yes/No");
            request.setParameter("value(mNbInstrcs0)", Integer.toString(Integer.MAX_VALUE));
            request.setParameter("value(mInstrcsCheckbox01)", CURRENT);

            String result = action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys());

            assertThat(result).isEqualTo("success");
            // Two instructions were rendered. Validation and reporting each read
            // both fields, never a third; binding reads the parameter map directly.
            verify(request, times(2)).getParameter("value(mInstrcsCheckbox00)");
            verify(request, times(2)).getParameter("value(mInstrcsCheckbox01)");
            verify(request, never()).getParameter(startsWith("value(mInstrcsCheckbox02"));
            verify(measurementDao, times(2)).findLastEntered(any(Date.class), any(Date.class), eq("AACP"), anyString());
        }

        @Test
        @DisplayName("should skip a row whose index is not numeric instead of failing with a 500")
        void shouldSkipRow_whenIndexIsNotNumeric() throws Exception {
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRawIndex("abc");

            String result = action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys());

            assertThat(result).isEqualTo("input");
            verifyNoInteractions(measurementDao);
            verifyNoInteractions(formsDao);
            verify(response, never()).sendRedirect(anyString());
        }

        @Test
        @DisplayName("should skip a row whose index is past the rendered rows or the posted arrays")
        void shouldSkipRow_whenIndexIsOutOfRange() throws Exception {
            RptInitializePatientsMetGuidelineCDMReportController past = actionForRawIndex("7");
            RptInitializePatientsMetGuidelineCDMReportForm pastForm = form;
            assertThat(past.execute(request, response, pastForm, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("input");

            RptInitializePatientsMetGuidelineCDMReportController negative = actionForRawIndex("-1");
            RptInitializePatientsMetGuidelineCDMReportForm negativeForm = form;
            assertThat(negative.execute(request, response, negativeForm, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("input");

            // Row 0 is rendered, but the posted arrays are empty: no array may be indexed.
            RptInitializePatientsMetGuidelineCDMReportController shortArrays = actionForRawIndex("0");
            RptInitializePatientsMetGuidelineCDMReportForm shortArraysForm = form;
            shortArraysForm.setStartDateB(new String[0]);
            assertThat(shortArrays.execute(request, response, shortArraysForm, PageRequests.noProblems(), PageRequests.messageKeys())).isEqualTo("input");

            verifyNoInteractions(measurementDao);
            verifyNoInteractions(formsDao);
            verify(response, never()).sendRedirect(anyString());
        }

        @Test
        @DisplayName("should not query any patient data for a row whose type is not the rendered one")
        void shouldSkipRow_whenMeasurementTypeIsTampered() throws Exception {
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRow0("HIV", CURRENT);

            String result = action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys());

            assertThat(result).isEqualTo("none");
            verifyNoInteractions(measurementDao);
            verifyNoInteractions(formsDao);
            verify(response).sendError(eq(409), any());
        }

        @Test
        @DisplayName("should not query with an instruction that is not one rendered for the row")
        void shouldSkipInstruction_whenMeasuringInstructionIsTampered() throws Exception {
            RptInitializePatientsMetGuidelineCDMReportController action =
                    actionForRow0("AACP", "FAKE-Patient Smith asked about inhaler");

            String result = action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys());

            assertThat(result).isEqualTo("none");
            verify(measurementDao, never()).findLastEntered(any(Date.class), any(Date.class), anyString(), anyString());
            verifyNoInteractions(formsDao);
        }

        @Test
        @DisplayName("should still report a row whose type and instruction match the rendered ones")
        void shouldQueryRow_whenSelectorsMatchRenderedRow() throws Exception {
            RptInitializePatientsMetGuidelineCDMReportController action = actionForRow0("AACP", "Yes/No");

            String result = action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messageKeys());

            assertThat(result).isEqualTo("success");
            verify(measurementDao).findLastEntered(any(Date.class), any(Date.class), eq("AACP"), eq("Yes/No"));
            verify(measurementDao).findLastEntered(any(Date.class), any(Date.class), eq("AACP"));
        }
    }
}
