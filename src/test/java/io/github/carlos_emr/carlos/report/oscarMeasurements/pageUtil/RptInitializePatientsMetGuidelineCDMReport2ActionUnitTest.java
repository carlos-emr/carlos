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

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ServletActionContext;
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

import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

/**
 * Unit tests for the request guards on the CDM "patients who met guideline" report: the
 * submitted above/below operator stays out of SQL, and a
 * row's hidden type/instruction fields must match what the server rendered for that row.
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("RptInitializePatientsMetGuidelineCDMReport2Action request guards")
class RptInitializePatientsMetGuidelineCDMReport2ActionUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should accept the two operators the met-guideline form offers")
    void shouldAcceptFormOperators_forAboveAndBelow() {
        assertThat(RptInitializePatientsMetGuidelineCDMReport2Action.guidelineComparator(">")).isEqualTo(">");
        assertThat(RptInitializePatientsMetGuidelineCDMReport2Action.guidelineComparator("<")).isEqualTo("<");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "=", ">=", "<=", " >", "> ", "<>", "> 0 OR 1=1 OR dataField >", "<' OR '1'='1", ";DROP TABLE measurements;--"})
    @DisplayName("should reject any other comparator, including injection payloads")
    void shouldReturnNull_forUnsupportedComparator(String raw) {
        assertThat(RptInitializePatientsMetGuidelineCDMReport2Action.guidelineComparator(raw)).isNull();
    }

    /**
     * Drives {@code execute()} with the raw {@code value(...)} request parameters, as Tomcat
     * delivers them, against a session whose {@code measurementTypes} lists one measurement row.
     */
    @Nested
    @DisplayName("CDM report results and row selectors")
    class ReportRows {

        private static final String GROUP = "FAKE-OMD-CDM";
        private static final String CURRENT = "Provided/Revised/Reviewed";

        private MockedStatic<ServletActionContext> servletActionContext;
        private MockedStatic<LoggedInInfo> loggedInInfo;
        private org.springframework.mock.web.MockHttpServletRequest request;
        private HttpServletResponse response;
        private MeasurementDao measurementDao;
        private FormsDao formsDao;
        private MeasurementTypeDao typeDao;
        private ValidationsDao validationsDao;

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
            servletActionContext = mockStatic(ServletActionContext.class);
            servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletActionContext.when(ServletActionContext::getResponse).thenReturn(response);
            LoggedInInfo loggedIn = mock(LoggedInInfo.class);
            loggedInInfo = mockStatic(LoggedInInfo.class);
            loggedInInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedIn);
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_report"), eq("r"), isNull()))
                    .thenReturn(true);

            MeasurementGroup groupRow = new MeasurementGroup();
            groupRow.setName(GROUP);
            groupRow.setTypeDisplayName("Fixture measurement");
            when(groupDao.findByName(GROUP)).thenReturn(new ArrayList<>(List.of(groupRow)));
            when(measurementDao.findDistinctMeasuringInstructionsByTypes(anyCollection()))
                    .thenReturn(Map.of("AACP", List.of("Yes/No")));
            renderRow("AACP", CURRENT);
        }

        private void renderRow(String code, String instruction) {
            MeasurementType row = mock(MeasurementType.class);
            when(row.getId()).thenReturn(6);
            when(row.getType()).thenReturn(code);
            when(row.getTypeDisplayName()).thenReturn("Fixture measurement");
            when(row.getTypeDescription()).thenReturn("Fixture measurement");
            when(row.getMeasuringInstruction()).thenReturn(instruction);
            when(row.getValidation()).thenReturn("18");
            when(typeDao.findByTypeDisplayName("Fixture measurement")).thenReturn(List.of(row));
            // The same definitions the CDM setup page stores for the report forms, built before the
            // session stub so its DAO calls are not caught inside an in-progress when().
            RptMeasurementTypesBeanHandler definitions = new RptMeasurementTypesBeanHandler(GROUP);
            request.getSession().setAttribute("measurementTypes", definitions);
            String context = CdmReportContexts.issue(request, Map.of(CdmReportContexts.MEASUREMENT_TYPES, definitions));
            request.setParameter(CdmReportContexts.PARAMETER, context);
            clearInvocations(measurementDao);
        }

        @AfterEach
        void tearDown() {
            loggedInInfo.close();
            servletActionContext.close();
        }

        private RptInitializePatientsMetGuidelineCDMReport2Action actionForRow0(String type, String instruction) {
            return actionForRow(0, type, instruction);
        }

        private RptInitializePatientsMetGuidelineCDMReport2Action actionForRow(int row, String type, String instruction) {
            request.setParameter("value(measurementType" + row + ")", type);
            request.setParameter("value(mNbInstrcs" + row + ")", "1");
            if (instruction != null) request.setParameter("value(mInstrcsCheckbox" + row + "0)", instruction);
            else request.removeParameter("value(mInstrcsCheckbox" + row + "0)");
            request.setParameter("value(aboveBelow" + row + ")", ">");
            RptInitializePatientsMetGuidelineCDMReport2Action action = new TestableAction();
            action.setGuidelineCheckbox(new String[] {Integer.toString(row)});
            action.setStartDateB(new String[] {"2025-01-01"});
            action.setEndDateB(new String[] {"2026-01-01"});
            action.setGuidelineB(new String[] {"Provided"});
            return action;
        }

        private RptInitializePatientsMetGuidelineCDMReport2Action actionForRawIndex(String rawIndex) {
            request.setParameter("value(measurementType0)", "AACP");
            request.setParameter("value(mNbInstrcs0)", "1");
            request.setParameter("value(mInstrcsCheckbox00)", "Yes/No");
            request.setParameter("value(aboveBelow0)", ">");
            RptInitializePatientsMetGuidelineCDMReport2Action action = new TestableAction();
            action.setGuidelineCheckbox(new String[] {rawIndex});
            action.setStartDateB(new String[] {"2025-01-01"});
            action.setEndDateB(new String[] {"2026-01-01"});
            action.setGuidelineB(new String[] {"Provided"});
            return action;
        }

        private void useNumericValidation(String code) {
            MeasurementType type = mock(MeasurementType.class);
            when(type.getValidation()).thenReturn("18");
            when(typeDao.findByType(code)).thenReturn(List.of(type));
            Validations numeric = new Validations();
            numeric.setNumeric(true);
            when(validationsDao.find((Object) Integer.valueOf(18))).thenReturn(numeric);
        }

        @ParameterizedTest
        @ValueSource(strings = {"PatientsMetGuideline", "PatientsInAbnormalRange", "FrequencyOfRelevantTests"})
        void shouldRenderDateErrorsOnTheSameForm_withoutRunningReports(String kind) throws Exception {
            org.apache.struts2.ActionSupport action;
            String suffix;
            String checkbox;
            String typePrefix;
            switch (kind) {
                case "PatientsMetGuideline" -> {
                    action = new TestableAction();
                    suffix = "B";
                    checkbox = "GuidelineCheckbox";
                    typePrefix = "measurementType";
                    ((RptInitializePatientsMetGuidelineCDMReport2Action) action).setGuidelineB(new String[]{"6"});
                }
                case "PatientsInAbnormalRange" -> {
                    action = new RptInitializePatientsInAbnormalRangeCDMReport2Action() {
                        @Override public String getText(String key, String[] args) { return key; }
                    };
                    suffix = "C";
                    checkbox = "AbnormalCheckbox";
                    typePrefix = "measurementTypeC";
                    ((RptInitializePatientsInAbnormalRangeCDMReport2Action) action).setLowerBound(new String[]{"3"});
                    ((RptInitializePatientsInAbnormalRangeCDMReport2Action) action).setUpperBound(new String[]{"5"});
                }
                default -> {
                    action = new RptInitializeFrequencyOfRelevantTestsCDMReport2Action() {
                        @Override public String getText(String key, String[] args) { return key; }
                    };
                    suffix = "D";
                    checkbox = "FrequencyCheckbox";
                    typePrefix = "measurementTypeD";
                    ((RptInitializeFrequencyOfRelevantTestsCDMReport2Action) action).setExactly(new int[]{1});
                    ((RptInitializeFrequencyOfRelevantTestsCDMReport2Action) action).setMoreThan(new int[]{0});
                    ((RptInitializeFrequencyOfRelevantTestsCDMReport2Action) action).setLessThan(new int[]{2});
                }
            }
            request.setParameter("value(" + typePrefix + "0)", "AACP");
            Class<?> type = action.getClass();
            type.getMethod("set" + checkbox, String[].class).invoke(action, (Object) new String[]{"0"});
            type.getMethod("setStartDate" + suffix, String[].class).invoke(action, (Object) new String[]{"not-a-date"});
            type.getMethod("setEndDate" + suffix, String[].class).invoke(action, (Object) new String[]{"2026-10-05"});

            assertThat(action.execute()).isEqualTo("input");
            assertThat(action.getActionErrors()).containsExactly("oscarReport.CDMReport.msgInvalidDate");
            verify(request).setAttribute("actionErrors", new ArrayList<>(action.getActionErrors()));
            verify(response, never()).sendRedirect(anyString());
            verifyNoInteractions(measurementDao, formsDao);
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        private RptInitializeFrequencyOfRelevantTestsCDMReport2Action frequencyAction() {
            request.setParameter("value(measurementTypeD0)", "AACP");
            request.setParameter("value(mInstrcsCheckboxD00)", "Yes/No");
            var action = new RptInitializeFrequencyOfRelevantTestsCDMReport2Action() {
                @Override public String getText(String key) { return key; }
                @Override public String getText(String key, String[] args) { return key; }
            };
            action.setFrequencyCheckbox(new String[]{"0"});
            action.setStartDateD(new String[]{"2025-01-01"});
            action.setEndDateD(new String[]{"2026-01-01"});
            action.setExactly(new int[]{1});
            action.setMoreThan(new int[]{0});
            action.setLessThan(new int[]{2});
            return action;
        }

        @ParameterizedTest
        @ValueSource(strings = {"Exactly", "MoreThan", "LessThan"})
        void shouldRefuseSelectedFrequencyRow_whenCountArrayIsMissing(String field) throws Exception {
            var action = frequencyAction();
            action.getClass().getMethod("set" + field, int[].class).invoke(action, (Object) null);
            assertThat(action.execute()).isEqualTo("input");
            assertThat(action.getActionErrors()).containsExactly("oscarReport.CDMReport.msgInvalidValue");
            verifyNoInteractions(measurementDao, formsDao);
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"Exactly", "MoreThan", "LessThan"})
        void shouldRefuseNegativeCounts_whenFrequencyRowIsSelected(String field) throws Exception {
            var action = frequencyAction();
            action.getClass().getMethod("set" + field, int[].class).invoke(action, (Object) new int[]{-1});
            assertThat(action.execute()).isEqualTo("input");
            assertThat(action.getActionErrors()).containsExactly("oscarReport.CDMReport.msgInvalidValue");
            verifyNoInteractions(measurementDao, formsDao);
        }

        @Test
        void shouldRefuseExpiredFrequencyForm_beforeAnyReportQueries() throws Exception {
            var action = frequencyAction();
            request.setParameter(CdmReportContexts.PARAMETER, "00000000-0000-0000-0000-000000000000");
            assertThat(action.execute()).isEqualTo("none");
            verify(response).sendError(eq(409), eq("oscarReport.CDMReport.msgStaleForm"));
            verifyNoInteractions(measurementDao, formsDao);
        }

        @Test
        void shouldRefuseUnknownFrequencyRow_withoutProducingAPartialReport() throws Exception {
            var action = frequencyAction();
            action.setFrequencyCheckbox(new String[]{"9"});
            assertThat(action.execute()).isEqualTo("input");
            assertThat(action.getActionErrors()).containsExactly("oscarReport.CDMReport.msgInvalidSelection");
            verifyNoInteractions(measurementDao, formsDao);
        }

        @Test
        void shouldFailReport_whenFrequencyQueryFailsAfterValidation() {
            var action = frequencyAction();
            when(measurementDao.findByCreateDate(any(Date.class), any(Date.class)))
                    .thenThrow(new IllegalStateException("synthetic database fault"));
            org.assertj.core.api.Assertions.assertThatThrownBy(action::execute)
                    .isInstanceOf(IllegalStateException.class).hasMessage("Unable to complete CDM frequency report");
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        @Test
        void shouldFailReport_whenRangeQueryFailsAfterValidation() {
            request.setParameter("value(measurementTypeC0)", "AACP");
            request.setParameter("value(mInstrcsCheckboxC00)", "Yes/No");
            var action = new RptInitializePatientsInAbnormalRangeCDMReport2Action() {
                @Override public String getText(String key) { return key; }
                @Override public String getText(String key, String[] args) { return key; }
            };
            action.setAbnormalCheckbox(new String[]{"0"});
            action.setStartDateC(new String[]{"2025-01-01"});
            action.setEndDateC(new String[]{"2026-01-01"});
            action.setLowerBound(new String[]{"No"});
            action.setUpperBound(new String[]{"Yes"});
            when(measurementDao.findLatestObservedValues(any(Date.class), any(Date.class), eq("AACP"), eq("Yes/No")))
                    .thenThrow(new IllegalStateException("synthetic database fault"));
            org.assertj.core.api.Assertions.assertThatThrownBy(action::execute)
                    .isInstanceOf(IllegalStateException.class).hasMessage("Unable to complete CDM range report");
            verify(request, never()).setAttribute(eq("messages"), any());
        }

        private static final Date START = java.sql.Date.valueOf("2025-01-01");
        private static final Date EXCLUSIVE_END = java.sql.Date.valueOf("2026-01-02");

        @Test
        void shouldIncludeLastDayAndCountAllPatients_whenGuidelineResultsAreQualified() throws Exception {
            renderRow("EGFR", "");
            useNumericValidation("EGFR");
            when(measurementDao.findLatestObservedValues(START, EXCLUSIVE_END, "EGFR", ""))
                    .thenReturn(List.of(">90", "negative", "<0.05", "60"));
            when(measurementDao.findLatestObservedValues(START, EXCLUSIVE_END, "EGFR", null))
                    .thenReturn(List.of("60.01", ">90", "negative", "<0.05"));
            var action = actionForRow0("EGFR", "");
            action.setGuidelineB(new String[]{"60"});

            assertThat(action.execute()).isEqualTo("success");
            assertThat(request.getAttribute("messages")).isEqualTo(List.of("(1.0/4.0) 25.0", "(2.0/4.0) 50.0"));
            verifyNoInteractions(formsDao);
        }

        @Test
        void shouldIncludeLastDayAndRequireExactNumbers_whenReportingAbnormalRange() throws Exception {
            renderRow("EGFR", "");
            useNumericValidation("EGFR");
            request.setParameter("value(measurementTypeC0)", "EGFR");
            request.setParameter("value(mInstrcsCheckboxC00)", "");
            var action = new RptInitializePatientsInAbnormalRangeCDMReport2Action() {
                @Override public String getText(String key) { return key; }
                @Override public String getText(String key, String[] args) {
                    return key.endsWith("msgNbOfPatientsInAbnormalRange") ? args[6] : key;
                }
            };
            action.setAbnormalCheckbox(new String[]{"0"});
            action.setStartDateC(new String[]{"2025-01-01"});
            action.setEndDateC(new String[]{"2026-01-01"});
            action.setLowerBound(new String[]{"9"});
            action.setUpperBound(new String[]{"11"});
            when(measurementDao.findLatestObservedValues(START, EXCLUSIVE_END, "EGFR", ""))
                    .thenReturn(List.of("10", ">10", "negative", "9"));
            when(measurementDao.findLatestObservedValues(START, EXCLUSIVE_END, "EGFR", null))
                    .thenReturn(List.of("11", "10"));

            assertThat(action.execute()).isEqualTo("success");
            assertThat(request.getAttribute("messages")).isEqualTo(List.of("(1.0/4.0) 25.0", "(1.0/2.0) 50.0"));
        }

        @Test
        void shouldCountLatestBloodPressureOnce_whenReportingInstructionsAndTotal() throws Exception {
            renderRow("BP", "Sitting");
            var action = actionForRow0("BP", "Sitting");
            action.setGuidelineB(new String[]{"120/80"});
            when(measurementDao.findLatestObservedValues(START, EXCLUSIVE_END, "BP", "Sitting"))
                    .thenReturn(List.of("125/85", "N/A"));
            when(measurementDao.findLatestObservedValues(START, EXCLUSIVE_END, "BP", null))
                    .thenReturn(List.of("120/80", "119/82", "140/90", "N/A"));

            assertThat(action.execute()).isEqualTo("success");
            assertThat(request.getAttribute("messages")).isEqualTo(List.of("(1.0/2.0) 50.0", "(2.0/4.0) 50.0"));
        }

        @Test
        void shouldUseNextMidnightForBothWindows_whenReportingFrequency() throws Exception {
            when(measurementDao.findByCreateDate(START, EXCLUSIVE_END)).thenReturn(List.of(123));
            assertThat(frequencyAction().execute()).isEqualTo("success");
            verify(measurementDao).findByDemoNoTypeDateAndMeasuringInstruction(123, START, EXCLUSIVE_END, "AACP", "Yes/No");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "NaN", "Infinity", "not a number"})
        void shouldRejectInvalidNumericGuideline_whenNoInstructionIsSelected(String guideline) throws Exception {
            useNumericValidation("AACP");
            RptInitializePatientsMetGuidelineCDMReport2Action action = actionForRow0("AACP", null);
            action.setGuidelineB(new String[] {guideline});

            assertThat(action.execute()).isEqualTo("input");
            assertThat(action.getActionErrors()).containsExactly("oscarReport.CDMReport.msgInvalidValue");
            verifyNoInteractions(formsDao);
            verify(measurementDao, never()).findLatestObservedValues(any(Date.class), any(Date.class), anyString(), any());
        }

        @Test
        void shouldReportInvalidDatesAndGuidelineTogether() throws Exception {
            useNumericValidation("AACP");
            RptInitializePatientsMetGuidelineCDMReport2Action action = actionForRow0("AACP", null);
            action.setGuidelineB(new String[] {"not a number"});
            action.setStartDateB(new String[] {"invalid"});
            action.setEndDateB(new String[] {"invalid"});

            assertThat(action.execute()).isEqualTo("input");
            assertThat(action.getActionErrors()).containsExactly(
                    "oscarReport.CDMReport.msgInvalidDate", "oscarReport.CDMReport.msgInvalidDate",
                    "oscarReport.CDMReport.msgInvalidValue");
            verifyNoInteractions(formsDao);
            verify(measurementDao, never()).findLatestObservedValues(any(Date.class), any(Date.class), anyString(), any());
        }

        @Test
        @DisplayName("should bound the instruction loop by the rendered list when a huge count is posted")
        void shouldIgnorePostedCount_whenInstructionCountIsHuge() throws Exception {
            RptInitializePatientsMetGuidelineCDMReport2Action action = actionForRow0("AACP", "Yes/No");
            request.setParameter("value(mNbInstrcs0)", Integer.toString(Integer.MAX_VALUE));
            request.setParameter("value(mInstrcsCheckbox01)", CURRENT);

            String result = action.execute();

            assertThat(result).isEqualTo("success");
            // Two instructions were rendered. Validation and reporting each read
            // both fields, never a third; binding reads the parameter map directly.
            verify(request, times(2)).getParameter("value(mInstrcsCheckbox00)");
            verify(request, times(2)).getParameter("value(mInstrcsCheckbox01)");
            verify(request, never()).getParameter(startsWith("value(mInstrcsCheckbox02"));
            verify(measurementDao, times(2)).findLatestObservedValues(any(Date.class), any(Date.class), eq("AACP"), anyString());
        }

        @Test
        @DisplayName("should skip a row whose index is not numeric instead of failing with a 500")
        void shouldSkipRow_whenIndexIsNotNumeric() throws Exception {
            RptInitializePatientsMetGuidelineCDMReport2Action action = actionForRawIndex("abc");

            String result = action.execute();

            assertThat(result).isEqualTo("input");
            verifyNoInteractions(measurementDao);
            verifyNoInteractions(formsDao);
            verify(response, never()).sendRedirect(anyString());
        }

        @Test
        @DisplayName("should skip a row whose index is past the rendered rows or the posted arrays")
        void shouldSkipRow_whenIndexIsOutOfRange() throws Exception {
            RptInitializePatientsMetGuidelineCDMReport2Action past = actionForRawIndex("7");
            assertThat(past.execute()).isEqualTo("input");

            RptInitializePatientsMetGuidelineCDMReport2Action negative = actionForRawIndex("-1");
            assertThat(negative.execute()).isEqualTo("input");

            // Row 0 is rendered, but the posted arrays are empty: no array may be indexed.
            RptInitializePatientsMetGuidelineCDMReport2Action shortArrays = actionForRawIndex("0");
            shortArrays.setStartDateB(new String[0]);
            assertThat(shortArrays.execute()).isEqualTo("input");

            verifyNoInteractions(measurementDao);
            verifyNoInteractions(formsDao);
            verify(response, never()).sendRedirect(anyString());
        }

        @Test
        @DisplayName("should not query any patient data for a row whose type is not the rendered one")
        void shouldSkipRow_whenMeasurementTypeIsTampered() throws Exception {
            RptInitializePatientsMetGuidelineCDMReport2Action action = actionForRow0("HIV", CURRENT);

            String result = action.execute();

            assertThat(result).isEqualTo("none");
            verifyNoInteractions(measurementDao);
            verifyNoInteractions(formsDao);
            verify(response).sendError(eq(409), any());
        }

        @Test
        @DisplayName("should not query with an instruction that is not one rendered for the row")
        void shouldSkipInstruction_whenMeasuringInstructionIsTampered() throws Exception {
            RptInitializePatientsMetGuidelineCDMReport2Action action =
                    actionForRow0("AACP", "FAKE-Patient Smith asked about inhaler");

            String result = action.execute();

            assertThat(result).isEqualTo("none");
            verify(measurementDao, never()).findLatestObservedValues(any(Date.class), any(Date.class), anyString(), anyString());
            verifyNoInteractions(formsDao);
        }

        @Test
        @DisplayName("should still report a row whose type and instruction match the rendered ones")
        void shouldQueryRow_whenSelectorsMatchRenderedRow() throws Exception {
            RptInitializePatientsMetGuidelineCDMReport2Action action = actionForRow0("AACP", "Yes/No");

            String result = action.execute();

            assertThat(result).isEqualTo("success");
            verify(measurementDao).findLatestObservedValues(any(Date.class), any(Date.class), eq("AACP"), eq("Yes/No"));
            verify(measurementDao).findLatestObservedValues(any(Date.class), any(Date.class), eq("AACP"), isNull());
        }
    }

    /** Resolves message keys without a Struts container. */
    private static final class TestableAction extends RptInitializePatientsMetGuidelineCDMReport2Action {

        @Override
        public String getText(String key) {
            return key;
        }

        @Override
        public String getText(String key, String defaultValue) {
            return key;
        }

        @Override
        public String getText(String key, String[] args) {
            return key.endsWith("msgNbOfPatientsMetGuideline") ? args[4] : key;
        }
    }
}
