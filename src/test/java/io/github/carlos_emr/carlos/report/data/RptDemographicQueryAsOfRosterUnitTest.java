/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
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

import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportUtil;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/**
 * An "as of" demographic query asks who was rostered to the selected provider on a past date. Both
 * builders filtered SQL candidates on the patient's <em>current</em> {@code d.provider_no} before
 * the per-row history check ran, so a patient rostered to Dr A on that date who has since moved to
 * Dr B never reached the check and was dropped from Dr A's report (#5877). The candidate filter
 * must also admit patients whose archived periods name the provider, and the history check alone
 * decides who stays.
 */
@Tag("unit")
@Tag("report")
@DisplayName("Demographic report queries as of a roster date")
class RptDemographicQueryAsOfRosterUnitTest extends CarlosUnitTestBase {

    private static final String DR_A = "101";
    private static final String DR_B = "102";
    private static final String AS_OF = "2025-06-30";
    private static final String CURRENT_ONLY = " d.provider_no = :provider0 )";
    private static final String ARCHIVE_ADMISSION =
            "d.demographic_no in (select da.demographic_no from demographicArchive da where da.provider_no = :provider0"
                    + " and da.roster_date <= :rosterHistoryDate"
                    + " and (da.roster_termination_date is null or da.roster_termination_date >= :rosterHistoryDate))";

    private FormsDao formsDao;
    private MockedStatic<PreventionReportUtil> history;
    private MockedStatic<ReportCohortAccessResolver> cohort;

    @BeforeEach
    void setUp() {
        formsDao = mock(FormsDao.class);
        registerMock(FormsDao.class, formsDao);
        history = mockStatic(PreventionReportUtil.class);
        cohort = mockStatic(ReportCohortAccessResolver.class);
        var unrestricted = mock(ReportCohortAccessResolver.class);
        cohort.when(ReportCohortAccessResolver::fromSpring).thenReturn(unrestricted);
        when(unrestricted.filterAllowedDemographics(any(), any()))
                .thenAnswer(call -> java.util.Set.copyOf(call.<java.util.List<Integer>>getArgument(1)));
    }

    @AfterEach
    void closeHistory() {
        if (cohort != null) cohort.close();
        if (history != null) {
            history.close();
        }
    }

    /** Each builder's three-argument {@code buildQuery}, so both get the same contract. */
    static Stream<Arguments> builders() {
        BiFunction<RptDemographicReport2Form, String, List<?>> first =
                (frm, asOf) -> new RptDemographicQueryBuilder().buildQuery(mock(LoggedInInfo.class), frm, asOf);
        BiFunction<RptDemographicReport2Form, String, List<?>> second =
                (frm, asOf) -> new RptDemographicQuery2Builder().buildQuery(mock(LoggedInInfo.class), frm, asOf);
        return Stream.of(Arguments.of("RptDemographicQueryBuilder", first),
                Arguments.of("RptDemographicQuery2Builder", second));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    void shouldUseFixedProjectionAndWholeMonths_forKnownReportCriteria(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form criteria = form();
        criteria.setSelect(new String[]{"demographic_no", "ver", "provider_name", "last_name"});
        criteria.setAge("4");
        criteria.setAgeStyle("1");
        criteria.setStartYear("18m");
        criteria.setEndYear("24M");

        build.apply(criteria, null);

        assertThat(capturedSql())
                .contains("select d.demographic_no, CAST(d.ver as CHAR), concat(p.last_name,', ',p.first_name) provider_name, d.last_name")
                .contains("inner join provider p on d.provider_no = p.provider_no")
                .contains("interval 18 month)", "interval 24 month)");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    void shouldRefuseBeforeQuerying_whenSavedCriteriaAreInvalid(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        RptDemographicReport2Form criteria = form();
        criteria.setSelect(new String[]{"demographic_no", "unlisted_column"});
        assertThatThrownBy(() -> build.apply(criteria, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown demographic report column");

        criteria.setSelect(new String[]{"demographic_no"});
        criteria.setAge("4");
        criteria.setAgeStyle("1");
        criteria.setStartYear("18.5m");
        criteria.setEndYear("24m");
        assertThatThrownBy(() -> build.apply(criteria, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid age criterion");
        verifyNoInteractions(formsDao);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should keep the current-provider filter alone when no as-of date is asked for")
    void shouldFilterOnCurrentProviderOnly_whenNoAsOfDate(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());

        build.apply(form(), null);

        String sql = capturedSql();
        assertThat(sql).contains(CURRENT_ONLY).doesNotContain("demographicArchive");
        history.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should admit patients an archived period assigns to the provider when asked as of a date")
    void shouldAdmitArchivedProviderPatients_whenAsOfDateIsSet(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());

        build.apply(form(), AS_OF);

        String sql = capturedSql();
        assertThat(sql).contains("( d.provider_no = :provider0 or " + ARCHIVE_ADMISSION + " )");
        assertThat(capturedParams())
                .containsEntry("provider0", DR_A)
                .containsEntry("rosterHistoryDate", java.sql.Date.valueOf(AS_OF));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should admit every archived period when the as-of date cannot be read")
    void shouldAdmitAllArchivedPeriods_whenAsOfDateIsUnreadable(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());

        build.apply(form(), "not-a-date");

        assertThat(capturedSql()).contains(
                "d.demographic_no in (select da.demographic_no from demographicArchive da where da.provider_no = :provider0) )");
        assertThat(capturedParams()).doesNotContainKey("rosterHistoryDate");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should keep exactly the patients the roster history places with the provider on that date")
    void shouldKeepOnlyHistoricallyRosteredPatients_whenAsOfDateIsSet(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        // 11: Dr A's on the as-of date, now with Dr B (admitted by the archive predicate).
        // 12: Dr A's now, but with someone else on the as-of date.
        // Each row ends with the hidden demographic_no the history check reads.
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"12", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);

        List<?> result = build.apply(form(), AS_OF);

        assertThat(result).hasSize(1);
        assertThat(new ArrayList<Object>((List<?>) result.get(0))).containsExactly("11");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should keep patients rostered to a later selected provider on the as-of date")
    void shouldKeepPatientsForAllSelectedProviders_whenUsingArchivedHistory(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"12", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        history.when(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                        any(), eq(11), any(Date.class), eq(Set.of(DR_A, DR_B))))
                .thenReturn(true);
        RptDemographicReport2Form frm = form();
        frm.setProviderNo(new String[] {DR_A, DR_B});

        List<?> result = build.apply(frm, AS_OF);

        assertThat(result).singleElement().isEqualTo(List.of("11"));
        assertThat(capturedParams()).containsEntry("provider0", DR_A).containsEntry("provider1", DR_B);
        history.verify(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                any(), eq(11), any(Date.class), eq(Set.of(DR_A, DR_B))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should check roster history even when the patient number is not a selected column")
    void shouldCheckHistoryWithHiddenPatientNumber_whenDemographicNoIsNotSelected(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"FAKE-KEPT", 11});
        rows.add(new Object[] {"FAKE-DROPPED", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);
        RptDemographicReport2Form frm = form();
        frm.setSelect(new String[] {"last_name"});

        List<?> result = build.apply(frm, AS_OF);

        assertThat(capturedSql()).containsPattern("d\\.last_name\\s*,\\s*d\\.demographic_no\\s+from demographic d\\b");
        assertThat(result).hasSize(1);
        assertThat(new ArrayList<Object>((List<?>) result.get(0)))
                .as("the hidden patient number is not part of the returned row")
                .containsExactly("FAKE-KEPT");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should retain a historically rostered patient when the displayed current provider is absent")
    void shouldRetainHistoricallyRosteredPatient_whenTheDisplayedProviderIsAbsent(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {11, null, 11});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        rosteredToDrA(11);
        RptDemographicReport2Form frm = form();
        frm.setSelect(new String[] {"demographic_no", "provider_name"});

        List<?> result = build.apply(frm, AS_OF);

        assertThat(capturedSql())
                .contains("left join provider p on d.provider_no = p.provider_no", ARCHIVE_ADMISSION)
                .doesNotContain("( d.provider_no = p.provider_no )");
        assertThat(result).singleElement().isEqualTo(Arrays.asList("11", null));
        history.verify(() -> PreventionReportUtil.wasRosteredToAnyProvider(
                any(), eq(11), any(Date.class), eq(Set.of(DR_A))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should require a current provider for a provider-name report without a historical date")
    void shouldKeepTheCurrentProviderJoin_whenNoAsOfDateIsSet(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form frm = form();
        frm.setSelect(new String[] {"demographic_no", "provider_name"});

        build.apply(frm, null);

        assertThat(capturedSql()).contains("inner join provider p on d.provider_no = p.provider_no", CURRENT_ONLY);
        history.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should count only kept rows against the row limit of an as-of query")
    void shouldLimitKeptRowsOnly_whenAsOfDateIsSet(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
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

        List<?> result = build.apply(frm, AS_OF);

        assertThat(capturedSql()).doesNotContain("limit :limitValue");
        assertThat(capturedParams()).doesNotContainKey("limitValue");
        assertThat(result).hasSize(1);
        assertThat(new ArrayList<Object>((List<?>) result.get(0))).containsExactly("11");
    }

    @org.junit.jupiter.api.Test
    void shouldBindAStablePatientOrderingForRandomSamples() {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form frm = form();
        frm.setOrderBy("Random");
        frm.setResultNum("5");
        new RptDemographicQuery2Builder().buildQuery(mock(LoggedInInfo.class), frm, null);

        assertThat(capturedSql()).contains("crc32(concat(:sampleSeed, '-', d.demographic_no))")
                .contains("limit :pageSize offset :pageOffset").doesNotContain("rand()");
        assertThat(capturedParams()).containsKey("sampleSeed");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should bound database reads when the report has a result limit")
    void shouldKeepSqlLimit_whenNoAsOfDate(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        RptDemographicReport2Form frm = form();
        frm.setResultNum("5");

        build.apply(frm, null);

        if ("RptDemographicQuery2Builder".equals(name)) {
            assertThat(capturedSql()).contains("limit :pageSize offset :pageOffset");
            assertThat(capturedParams()).containsEntry("pageSize", 500).containsEntry("pageOffset", 0);
        } else {
            assertThat(capturedSql()).contains("limit :limitValue");
            assertThat(capturedParams()).containsEntry("limitValue", 5);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builders")
    @DisplayName("should leave out rows whose history cannot be checked, so they never use up the limit")
    void shouldLeaveOutUncheckedRows_whenAsOfDateIsUnreadable(
            String name, BiFunction<RptDemographicReport2Form, String, List<?>> build) {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"11", 11});
        rows.add(new Object[] {"12", 12});
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);
        RptDemographicReport2Form frm = form();
        frm.setResultNum("1");

        List<?> result = build.apply(frm, "not-a-date");

        assertThat(result).as("no row can be confirmed for an unreadable as-of date").isEmpty();
        history.verifyNoInteractions();
    }

    private void rosteredToDrA(int demographicNo) {
        history.when(() -> PreventionReportUtil.wasRosteredToAnyProvider(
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
