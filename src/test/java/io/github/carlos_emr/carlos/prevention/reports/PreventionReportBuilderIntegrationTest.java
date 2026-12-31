/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prevention.reports;

import java.sql.Date;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.prev.reports.Report;
import io.github.carlos_emr.carlos.prev.reports.ReportBuilder;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchTo1;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Integration tests for {@link ReportBuilder}, verifying that prevention reports
 * can be generated with demographic and roster criteria.
 *
 * <p>Migrated from legacy JUnit 4 {@code PreventionReportBuilderTest}.</p>
 *
 * @see ReportBuilder
 * @see Report
 * @see PreventionSearchTo1
 * @since 2015-01-01
 */
@Tag("integration")
@Tag("prevention")
@Tag("read")
@DisplayName("PreventionReportBuilder Integration Tests")
class PreventionReportBuilderIntegrationTest extends CarlosTestBase {

    @Autowired private DemographicDao demographicDao;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private int born(String year, String month, String day) {
        Demographic patient = new Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("AgeFilter");
        patient.setPrefName("");
        patient.setPatientStatus("AC");
        patient.setSex("F");
        patient.setYearOfBirth(year);
        patient.setMonthOfBirth(month);
        patient.setDateOfBirth(day);
        patient.setProviderNo("999998");
        demographicDao.save(patient);
        return patient.getDemographicNo();
    }

    private Set<Integer> candidates(String asOf, String mode, String start, String end, Set<Integer> seeded) {
        PreventionSearchTo1 criteria = new PreventionSearchTo1();
        if (asOf != null) {
            criteria.setAgeAsOf(Date.valueOf(asOf));
            criteria.setAgeCalc("1");
        }
        criteria.setAgeStyle(mode);
        criteria.setAge1(start);
        criteria.setAge2(end);
        criteria.setSex("1");
        LoggedInInfo user = AuthUtils.initLoginContext();
        SecurityInfoManager permissions = mock(SecurityInfoManager.class);
        Set<Integer> candidates = new HashSet<>();
        when(permissions.getReadableDemographicIds(eq(user), anyCollection())).thenAnswer(call -> {
            Collection<Integer> rows = call.getArgument(1);
            candidates.addAll(rows);
            return Set.of();
        });
        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(permissions);
            assertThat(new ReportBuilder().runReport(user, "-1", criteria).getItems()).isEmpty();
        }
        candidates.retainAll(seeded);
        return candidates;
    }

    /** A CDS import window installs a guard that must understand every statement of the report. */
    @Test
    void shouldSendSqlTheMaintenanceGuardUnderstands_forEveryAgeCriterion() {
        for (String mode : new String[] {"1", "2", "3", "4"}) {
            for (String asOf : new String[] {null, "2026-01-15"}) {
                PreventionSearchTo1 criteria = new PreventionSearchTo1();
                if (asOf != null) {
                    criteria.setAgeAsOf(Date.valueOf(asOf));
                    criteria.setAgeCalc("1");
                }
                criteria.setAgeStyle(mode);
                criteria.setAge1("2");
                criteria.setAge2("18m");
                criteria.setSex("1");
                LoggedInInfo user = AuthUtils.initLoginContext();
                FormsDao forms = mock(FormsDao.class);
                try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
                    beans.when(() -> SpringUtils.getBean(FormsDao.class)).thenReturn(forms);
                    new ReportBuilder().runReport(user, "-1", criteria);
                }
                var sql = org.mockito.ArgumentCaptor.forClass(String.class);
                verify(forms).runParameterizedNativeQuery(sql.capture(), anyMap());
                Boolean clinical = ReflectionTestUtils.invokeMethod(CdsJdbcAdmissionGuard.class, "clinical",
                        sql.getValue().replaceAll(":[A-Za-z]+", "?"));
                assertThat(clinical).as(sql.getValue()).isTrue();
            }
        }
    }

    @Test
    void shouldSelectCompletedAgesAndMonthBoundaries_beforeReadingAuthorizedCharts() {
        int leap = born("2000", "02", "29");
        int shortDate = born("00", "2", "9");
        int partial = born("2000", "02", "00");
        int allZero = born("00", "00", "00");
        int paddedYear = born(" 99", "2", "9");
        int signedYear = born("+ 02", "2", "9");
        // A delimiter inside the year must not turn the stored month into the day of birth.
        int malformedYear = born("1.2", "2", "9");
        int impossible = born("2000", "02", "30");
        int missing = born("2000", "", "01");
        int lower = born("2024", "02", "29");
        int younger = born("2024", "03", "01");
        int upper = born("2024", "01", "31");
        int aboveUpper = born("2024", "02", "01");
        entityManager.flush();
        Set<Integer> seeded = Set.of(leap, shortDate, partial, allZero, paddedYear, signedYear, malformedYear, impossible, missing, lower, younger, upper, aboveUpper);

        assertThat(candidates("2023-02-28", "2", "22", null, seeded)).containsExactlyInAnyOrder(shortDate, partial, allZero, paddedYear);
        assertThat(candidates("2023-03-01", "2", "22", null, seeded)).containsExactlyInAnyOrder(leap, shortDate, partial, allZero, paddedYear);
        assertThat(candidates("2024-02-29", "4", "24", "24", seeded)).containsExactlyInAnyOrder(leap, shortDate, partial);
        assertThat(candidates("2024-02-09", "4", "22", "22", seeded)).containsExactly(signedYear);
        // Calendar-year equality is independent of the stored month and day.
        assertThat(candidates("2024-01-01", "3", "24", null, seeded)).containsExactlyInAnyOrder(leap, partial, impossible, missing);
        assertThat(candidates("2024-03-31", "4", "1m", "2M", seeded)).containsExactlyInAnyOrder(lower, aboveUpper);
    }

    @Test
    void shouldMatchClinicalAge_whenSelectingCompletedMonthsAndYearsOnEitherSideOfAnniversaries() {
        int january = born("2026", "01", "31");
        int may = born("2026", "05", "01");
        int leap = born("2020", "02", "29");
        int december = born("2023", "12", "31");
        entityManager.flush();
        Set<Integer> seeded = Set.of(january, may, leap, december);

        // Month ranges include the lower bound and exclude the upper bound.
        assertThat(candidates("2026-03-28", "4", "1m", "2m", seeded)).containsExactly(january);
        assertThat(candidates("2026-03-31", "4", "1m", "2m", seeded)).isEmpty();
        assertThat(candidates("2026-07-30", "4", "2m", "3m", seeded)).containsExactly(may);
        assertThat(candidates("2026-03-01", "4", "2", "2", seeded)).containsExactly(december);
        assertThat(candidates("2024-02-28", "4", "3", "3", seeded)).containsExactly(leap);
        assertThat(candidates("2024-02-29", "4", "4", "4", seeded)).containsExactly(leap);
        assertThat(candidates("2024-03-01", "4", "4", "4", seeded)).containsExactly(leap);
    }

    @Test
    void shouldUseStrictCalendarYearBounds_forYoungerAndUnspecifiedRangeModes() {
        int older = born("1999", "12", "31");
        int middle = born("2000", "02", "30");
        int younger = born("2001", "12", "31");
        entityManager.flush();
        Set<Integer> seeded = Set.of(older, middle, younger);
        assertThat(candidates("2024-01-01", "1", "24", null, seeded)).containsExactly(younger);
        int currentYear = ((Number) entityManager.createNativeQuery("SELECT YEAR(CURRENT_DATE)").getSingleResult()).intValue();
        assertThat(candidates(null, "4", Integer.toString(currentYear - 2001), Integer.toString(currentYear - 1999), seeded))
                .containsExactly(middle);
    }

    @Nested
    @DisplayName("Report generation with search criteria")
    class ReportGeneration {

        @Test
        @DisplayName("should generate report with empty items list when no matching demographics")
        void shouldGenerateReport_withEmptyItemsList_whenNoMatchingDemographics() {
            String providerNo = "-1";
            PreventionSearchTo1 preventionSearchTo1 = new PreventionSearchTo1();
            preventionSearchTo1.setAge1("2");
            preventionSearchTo1.setAgeStyle("2");
            preventionSearchTo1.setAgeCalc("0");
            preventionSearchTo1.setRosterStat("RO");
            preventionSearchTo1.setSex("1");

            LoggedInInfo loggedInInfo = AuthUtils.initLoginContext();
            ReportBuilder reportBuilder = new ReportBuilder();
            Report report = reportBuilder.runReport(loggedInInfo, providerNo, preventionSearchTo1);

            assertThat(report).isNotNull();
            assertThat(report.getItems()).isNotNull();
            // With no demographics in test database matching the roster criteria,
            // the items list should be empty
            assertThat(report.getItems()).isEmpty();
            assertThat(report.getTotalPatients()).isEqualTo(0);
            assertThat(report.getIneligiblePatients()).isEqualTo(0);
            assertThat(report.getUp2date()).isEqualTo(0);
        }

        @Test
        @DisplayName("should preserve search configuration in report")
        void shouldPreserveSearchConfiguration_inReport() {
            String providerNo = "-1";
            PreventionSearchTo1 searchConfig = new PreventionSearchTo1();
            searchConfig.setAge1("50");
            searchConfig.setAgeStyle("2");
            searchConfig.setAgeCalc("0");
            searchConfig.setSex("2");

            LoggedInInfo loggedInInfo = AuthUtils.initLoginContext();
            ReportBuilder reportBuilder = new ReportBuilder();
            Report report = reportBuilder.runReport(loggedInInfo, providerNo, searchConfig);

            assertThat(report.getSearchConfig()).isNotNull();
            assertThat(report.getSearchConfig().getAge1()).isEqualTo("50");
            assertThat(report.getSearchConfig().getSex()).isEqualTo("2");
            assertThat(report.getSearchConfig().getProviderNo()).isEqualTo("-1");
            assertThat(report.getSearchConfig().getAgeAsOf()).isNotNull();
        }

        @Test
        @DisplayName("should generate report for male patients filter")
        void shouldGenerateReport_forMalePatientFilter() {
            String providerNo = "-1";
            PreventionSearchTo1 preventionSearchTo1 = new PreventionSearchTo1();
            preventionSearchTo1.setAge1("18");
            preventionSearchTo1.setAgeStyle("2");
            preventionSearchTo1.setAgeCalc("0");
            preventionSearchTo1.setSex("2");

            LoggedInInfo loggedInInfo = AuthUtils.initLoginContext();
            ReportBuilder reportBuilder = new ReportBuilder();
            Report report = reportBuilder.runReport(loggedInInfo, providerNo, preventionSearchTo1);

            assertThat(report).isNotNull();
            assertThat(report.getItems()).isNotNull();
            assertThat(report.isActive()).isTrue();
        }

        @Test
        @DisplayName("should generate report without roster status filter")
        void shouldGenerateReport_withoutRosterStatusFilter() {
            String providerNo = "-1";
            PreventionSearchTo1 preventionSearchTo1 = new PreventionSearchTo1();
            preventionSearchTo1.setAge1("65");
            preventionSearchTo1.setAgeStyle("2");
            preventionSearchTo1.setAgeCalc("0");
            // No roster status set - should not filter by roster
            preventionSearchTo1.setSex("1");

            LoggedInInfo loggedInInfo = AuthUtils.initLoginContext();
            ReportBuilder reportBuilder = new ReportBuilder();
            Report report = reportBuilder.runReport(loggedInInfo, providerNo, preventionSearchTo1);

            assertThat(report).isNotNull();
            assertThat(report.getItems()).isNotNull();
            // Items may be non-empty since no roster filter restricts the result
            assertThat(report.getSearchConfig().getRosterStat()).isNull();
        }
    }
}
