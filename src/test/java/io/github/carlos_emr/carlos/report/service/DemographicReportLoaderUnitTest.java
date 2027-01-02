/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportUtil;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/**
 * Which patients the demographic report asks for. The part with a day of the roster asks who was with the chosen
 * provider on a past day (#5877): a patient who has moved to another provider since must be found as well, so the query
 * admits patients whom an archived period gives to the provider, and the check of the history alone decides who stays.
 */
@Tag("unit")
@Tag("report")
@DisplayName("Patients of the demographic report")
class DemographicReportLoaderUnitTest extends CarlosUnitTestBase {

    private static final String DR_A = "101";
    private static final String DR_B = "102";
    private static final String AS_OF = "2025-06-30";
    private static final String CURRENT_ONLY = " d.provider_no = :provider0 )";
    private static final String ARCHIVE_ADMISSION =
            "d.demographic_no in (select da.demographic_no from demographicArchive da where da.provider_no = :provider0"
                    + " and da.roster_date <= :rosterHistoryDate"
                    + " and (da.roster_termination_date is null or da.roster_termination_date >= :rosterHistoryDate))";

    private final FormsDao formsDao = mock(FormsDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final DemographicArchiveDao demographicArchiveDao = mock(DemographicArchiveDao.class);
    private final DemographicReportLoader reports = new DemographicReportLoader(
            formsDao, patients, demographicManager, demographicArchiveDao);
    private MockedStatic<PreventionReportUtil> history;

    @BeforeEach
    void setUp() {
        history = mockStatic(PreventionReportUtil.class);
    }

    @AfterEach
    void closeHistory() {
        if (history != null) {
            history.close();
        }
    }

    @Test
    void shouldUseFixedProjectionAndWholeMonths_forKnownReportCriteria() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form criteria = form();
        criteria.setSelect(new String[]{"demographic_no", "ver", "provider_name", "last_name"});
        criteria.setAge("4");
        criteria.setAgeStyle("1");
        criteria.setStartYear("18m");
        criteria.setEndYear("24M");

        load(criteria, null);

        assertThat(capturedSql())
                .contains("select d.demographic_no, CAST(d.ver as CHAR), concat(p.last_name,', ',p.first_name) provider_name, d.last_name")
                .contains("inner join provider p on d.provider_no = p.provider_no")
                .contains("interval 18 month)", "interval 24 month)");
    }

    @Test
    void shouldRefuseBeforeQuerying_whenSavedCriteriaAreInvalid() {
        RptDemographicReport2Form criteria = form();
        criteria.setSelect(new String[]{"demographic_no", "unlisted_column"});
        assertThatThrownBy(() -> load(criteria, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown demographic report column");

        criteria.setSelect(new String[]{"demographic_no"});
        criteria.setAge("4");
        criteria.setAgeStyle("1");
        criteria.setStartYear("18.5m");
        criteria.setEndYear("24m");
        assertThatThrownBy(() -> load(criteria, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid age criterion");
        criteria.setStartYear("");
        assertThatThrownBy(() -> load(criteria, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid age criterion");
        verifyNoInteractions(formsDao);
    }

    @Test
    @DisplayName("should keep the current-provider filter alone when no as-of date is asked for")
    void shouldFilterOnCurrentProviderOnly_whenNoAsOfDate() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());

        load(form(), null);

        String sql = capturedSql();
        assertThat(sql).contains(CURRENT_ONLY).doesNotContain("demographicArchive");
        history.verifyNoInteractions();
    }

    @Test
    @DisplayName("should admit patients an archived period assigns to the provider when asked as of a date")
    void shouldAdmitArchivedProviderPatients_whenAsOfDateIsSet() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());

        load(form(), AS_OF);

        String sql = capturedSql();
        assertThat(sql).contains("( d.provider_no = :provider0 or " + ARCHIVE_ADMISSION + " )");
        assertThat(capturedParams())
                .containsEntry("provider0", DR_A)
                .containsEntry("rosterHistoryDate", java.sql.Date.valueOf(AS_OF));
    }

    @Test
    @DisplayName("should admit every archived period when the as-of date cannot be read")
    void shouldAdmitAllArchivedPeriods_whenAsOfDateIsUnreadable() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());

        load(form(), "not-a-date");

        assertThat(capturedSql()).contains(
                "d.demographic_no in (select da.demographic_no from demographicArchive da where da.provider_no = :provider0) )");
        assertThat(capturedParams()).doesNotContainKey("rosterHistoryDate");
    }

    @Test
    @DisplayName("should keep exactly the patients the roster history places with the provider on that date")
    void shouldKeepOnlyHistoricallyRosteredPatients_whenAsOfDateIsSet() {
        // 11: Dr A's on the as-of date, now with Dr B (admitted by the archive predicate).
        // 12: Dr A's now, but with someone else on the as-of date.
        // Each row ends with the hidden demographic_no the history check reads.
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"12", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);

        List<List<String>> result = load(form(), AS_OF);

        assertThat(result).hasSize(1);
        assertThat(result.get(0)).containsExactly("11");
    }

    @Test
    @DisplayName("should keep patients rostered to a later selected provider on the as-of date")
    void shouldKeepPatientsForAllSelectedProviders_whenUsingArchivedHistory() {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"12", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        history.when(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                        eq(demographicManager), eq(demographicArchiveDao),
                        any(), eq(11), any(Date.class), eq(Set.of(DR_A, DR_B))))
                .thenReturn(true);
        RptDemographicReport2Form frm = form();
        frm.setProviderNo(new String[] {DR_A, DR_B});

        List<List<String>> result = load(frm, AS_OF);

        assertThat(result).singleElement().isEqualTo(List.of("11"));
        assertThat(capturedParams()).containsEntry("provider0", DR_A).containsEntry("provider1", DR_B);
        history.verify(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                eq(demographicManager), eq(demographicArchiveDao),
                any(), eq(11), any(Date.class), eq(Set.of(DR_A, DR_B))));
    }

    @Test
    @DisplayName("should check roster history even when the patient number is not a selected column")
    void shouldCheckHistoryWithHiddenPatientNumber_whenDemographicNoIsNotSelected() {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"FAKE-KEPT", 11});
        rows.add(new Object[] {"FAKE-DROPPED", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);
        RptDemographicReport2Form frm = form();
        frm.setSelect(new String[] {"last_name"});

        List<List<String>> result = load(frm, AS_OF);

        assertThat(capturedSql()).containsPattern("d\\.last_name\\s*,\\s*d\\.demographic_no\\s+from demographic d\\b");
        assertThat(result).hasSize(1);
        assertThat(result.get(0))
                .as("the hidden patient number is not part of the returned row")
                .containsExactly("FAKE-KEPT");
    }

    @Test
    @DisplayName("should retain a historically rostered patient when the displayed current provider is absent")
    void shouldRetainHistoricallyRosteredPatient_whenTheDisplayedProviderIsAbsent() {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {11, null, 11});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);
        RptDemographicReport2Form frm = form();
        frm.setSelect(new String[] {"demographic_no", "provider_name"});

        List<List<String>> result = load(frm, AS_OF);

        assertThat(capturedSql())
                .contains("left join provider p on d.provider_no = p.provider_no", ARCHIVE_ADMISSION)
                .doesNotContain("( d.provider_no = p.provider_no )");
        assertThat(result).singleElement().isEqualTo(Arrays.asList("11", null));
        history.verify(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                eq(demographicManager), eq(demographicArchiveDao),
                any(), eq(11), any(Date.class), eq(Set.of(DR_A))));
    }

    @Test
    @DisplayName("should require a current provider for a provider-name report without a historical date")
    void shouldKeepTheCurrentProviderJoin_whenNoAsOfDateIsSet() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form frm = form();
        frm.setSelect(new String[] {"demographic_no", "provider_name"});

        load(frm, null);

        assertThat(capturedSql()).contains("inner join provider p on d.provider_no = p.provider_no", CURRENT_ONLY);
        history.verifyNoInteractions();
    }

    @Test
    @DisplayName("should count only kept rows against the row limit of an as-of query")
    void shouldLimitKeptRowsOnly_whenAsOfDateIsSet() {
        // 12 is rejected by the history check; a SQL LIMIT 1 would have returned nothing.
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"12", 12});
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"13", 13});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);
        rosteredToDrA(13);
        RptDemographicReport2Form frm = form();
        frm.setResultNum("1");

        List<List<String>> result = load(frm, AS_OF);

        assertThat(capturedSql()).doesNotContain("limit :limitValue");
        assertThat(capturedParams()).doesNotContainKey("limitValue");
        assertThat(result).hasSize(1);
        assertThat(result.get(0)).containsExactly("11");
    }

    @Test
    @DisplayName("should keep the SQL limit and the selected columns alone without an as-of date")
    void shouldKeepSqlLimit_whenNoAsOfDate() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form frm = form();
        frm.setResultNum("5");

        load(frm, null);

        assertThat(capturedSql()).contains("limit :limitValue").doesNotContain(", d.demographic_no ");
        assertThat(capturedParams()).containsEntry("limitValue", 5);
    }

    @Test
    @DisplayName("should leave out rows whose history cannot be checked, so they never use up the limit")
    void shouldLeaveOutUncheckedRows_whenAsOfDateIsUnreadable() {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"12", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        RptDemographicReport2Form frm = form();
        frm.setResultNum("1");

        List<List<String>> result = load(frm, "not-a-date");

        assertThat(result).as("no row can be confirmed for an unreadable as-of date").isEmpty();
        history.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            1 | 1 | ( (EXACT) < :startYear )
            1 | 2 | ( (YEARS) < :startYear )
            1 |   | ( (YEARS) < :startYear )
            2 | 1 | ( (EXACT) > :startYear )
            2 | 2 | ( (EXACT) > :startYear )
            3 | 1 | ( (EXACT) = :startYear )
            3 | 2 | ( (YEARS) = :startYear )
            4 | 1 | ( (EXACT) > :startYear ) and ( (EXACT) < :endYear )
            4 | 2 | ( (YEARS) > :startYear ) and ( (YEARS) < :endYear )
            """)
    void shouldCompareTheAge_onTheDayOfTheForm(String age, String style, String expected) {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"last_name"});
        criteria.setAge(age);
        criteria.setAgeStyle(style);
        criteria.setStartYear("5");
        criteria.setEndYear("9");
        criteria.setAsofDate("2026-03-04");

        load(criteria, null);

        String birth = "DATE_FORMAT(CONCAT(d.year_of_birth,'-',d.month_of_birth,'-',d.date_of_birth),'%Y-%m-%d')";
        assertThat(capturedSql()).isEqualTo("select d.last_name from demographic d where " + expected
                .replace("EXACT", "(YEAR(:asofDate) - YEAR(" + birth + ")) - (RIGHT(:asofDate,5) < RIGHT(" + birth + ",5))")
                .replace("YEARS", "YEAR(:asofDate) - d.year_of_birth"));
        assertThat(capturedParams()).containsEntry("startYear", "5").containsEntry("asofDate", "2026-03-04");
    }

    /** A limit in months counts the completed months, whichever style is ticked, because a calendar year has no months. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            1 | 1 | ( LESS 18 )
            1 | 2 | ( LESS 18 )
            2 | 1 | ( LEAST 19 )
            3 | 1 | ( LEAST 18 ) and ( LESS 19 )
            3 | 2 | ( LEAST 18 ) and ( LESS 19 )
            4 | 1 | ( LEAST 18 ) and ( LESS 24 )
            4 | 2 | ( LEAST 18 ) and ( LESS 24 )
            """)
    void shouldCountCompletedMonths_forALimitInMonths(String age, String style, String expected) {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"last_name"});
        criteria.setAge(age);
        criteria.setAgeStyle(style);
        criteria.setStartYear("18m");
        criteria.setEndYear("24M");
        criteria.setAsofDate("2026-03-04");

        load(criteria, null);

        String birth = "DATE_FORMAT(CONCAT(d.year_of_birth,'-',d.month_of_birth,'-',d.date_of_birth),'%Y-%m-%d')";
        assertThat(capturedSql()).isEqualTo("select d.last_name from demographic d where " + expected
                .replaceAll("LESS (\\d+)", "date_sub(:asofDate,interval $1 month) < " + birth)
                .replaceAll("LEAST (\\d+)", "date_sub(:asofDate,interval $1 month) >= " + birth));
        assertThat(capturedParams()).containsOnlyKeys("asofDate");
    }

    /** The provider table has columns of the same names, so a name alone is ambiguous beside "Provider Name". */
    @ParameterizedTest
    @CsvSource({"Last Name,d.last_name", "Demographic #,d.demographic_no", "Phone 2,d.phone2", "Random,rand()"})
    void shouldOrderByAColumnOfThePatient_besideTheNameOfTheProvider(String chosen, String column) {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"provider_name"});
        criteria.setOrderBy(chosen);

        load(criteria, null);

        assertThat(capturedSql()).endsWith(" order by " + column);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "last_name", "Last Name desc"})
    void shouldKeepTheOrderOfTheDatabase_withoutAKnownOrder(String chosen) {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"last_name"});
        criteria.setOrderBy(chosen);

        load(criteria, null);

        assertThat(capturedSql()).isEqualTo("select d.last_name from demographic d");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "soon"})
    void shouldTakeToday_withoutADay(String day) {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"last_name"});
        criteria.setAge("2");
        criteria.setStartYear("5");
        criteria.setAsofDate(day);

        load(criteria, null);

        assertThat(capturedSql()).contains("YEAR(CURRENT_DATE)").doesNotContain(":asofDate");
        assertThat(capturedParams()).containsOnlyKeys("startYear");
    }

    @Test
    void shouldBindEveryValue_ofTheForm() {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"demographic_no", "sex"});
        criteria.setRosterStatus(new String[] {"RO", "NR"});
        criteria.setPatientStatus(new String[] {"AC"});
        criteria.setProviderNo(new String[] {DR_A, DR_B});
        criteria.setLastName(" FAKE-O'Neil ");
        criteria.setFirstName("P");
        criteria.setSex("1");
        criteria.setDemoIds("41, 43");
        criteria.setOrderBy("Last Name");
        criteria.setResultNum("50");

        load(criteria, null);

        assertThat(capturedSql()).isEqualTo("select d.demographic_no, d.sex from demographic d"
                + " where ( d.roster_status = :rosterStatus0 or d.roster_status = :rosterStatus1 )"
                + " and ( d.patient_status = :patientStatus0 )"
                + " and ( d.provider_no = :provider0 or d.provider_no = :provider1 )"
                + " and ( d.last_name like :lastName ) and ( d.first_name like :firstName ) and ( d.sex = 'F' )"
                + " and ( d.demographic_no = :demoId0 or d.demographic_no = :demoId1 or d.demographic_no = :demoId2 )"
                + " order by d.last_name limit :limitValue");
        assertThat(capturedParams()).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(Map.entry("rosterStatus0", "RO"),
                Map.entry("rosterStatus1", "NR"), Map.entry("patientStatus0", "AC"), Map.entry("provider0", DR_A),
                Map.entry("provider1", DR_B), Map.entry("lastName", "FAKE-O'Neil%"), Map.entry("firstName", "P%"),
                Map.entry("demoId0", 41), Map.entry("demoId1", 0), Map.entry("demoId2", 43), Map.entry("limitValue", 50)));
    }

    @Test
    void shouldAskForEveryPatient_withoutAnyCondition() {
        RptDemographicReport2Form criteria = new RptDemographicReport2Form();
        criteria.setSelect(new String[] {"phone"});
        criteria.setOrderBy("0");
        criteria.setResultNum("0");
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap()))
                .thenReturn(List.of(new Object[] {"+14165550123"}, new Object[] {null}));

        assertThat(load(criteria, null)).containsExactly(List.of("416-555-0123"), Collections.<String>singletonList(null));

        assertThat(capturedSql()).isEqualTo("select d.phone from demographic d");
    }

    @Test
    void shouldAskForNothing_whenNoColumnIsTicked() {
        assertThat(load(new RptDemographicReport2Form(), null)).isEmpty();
        assertThat(load(new RptDemographicReport2Form(), AS_OF)).isEmpty();

        verifyNoInteractions(formsDao);
    }

    /** An empty list would say that no patient meets the conditions. */
    @Test
    void shouldFail_whenTheDatabaseFails() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenThrow(new IllegalStateException("FAKE fault"));

        assertThatThrownBy(() -> load(form(), null)).hasMessage("FAKE fault");
        assertThatThrownBy(() -> load(form(), AS_OF)).hasMessage("FAKE fault");
    }

    @Test
    void shouldOfferTheValues_thatTheRecordsHave() {
        when(patients.getAllRosterStatuses()).thenReturn(List.of("RO"));
        when(patients.getAllPatientStatuses()).thenReturn(List.of("AC", "IN"));
        when(patients.getAllProviderNumbers()).thenReturn(List.of(DR_A));

        assertThat(reports.choices()).isEqualTo(new DemographicReportLoader.Choices(List.of("RO"), List.of("AC", "IN"),
                List.of(DR_A)));
    }

    private List<List<String>> load(RptDemographicReport2Form criteria, String day) {
        return reports.rowsRosteredOn(mock(LoggedInInfo.class), criteria, day);
    }

    private void rosteredToDrA(int demographicNo) {
        history.when(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                        eq(demographicManager), eq(demographicArchiveDao),
                        any(), eq(demographicNo), any(Date.class), eq(Set.of(DR_A))))
                .thenReturn(true);
    }

    private RptDemographicReport2Form form() {
        RptDemographicReport2Form frm = new RptDemographicReport2Form();
        frm.setSelect(new String[] {"demographic_no"});
        frm.setProviderNo(new String[] {DR_A});
        return frm;
    }

    private String capturedSql() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(formsDao).runParameterizedNativeQuery(sql.capture(), anyMap());
        return sql.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> capturedParams() {
        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(formsDao).runParameterizedNativeQuery(anyString(), params.capture());
        return params.getValue();
    }
}
