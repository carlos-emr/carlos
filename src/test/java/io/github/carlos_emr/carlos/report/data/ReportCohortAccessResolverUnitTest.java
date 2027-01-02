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
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.Time;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.FixedDaySheetReportService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link ReportCohortAccessResolver}, day-sheet cohort filtering in
 * {@link FixedDaySheetReportService}, and row-level QBE cohort filtering in
 * {@link RptByExampleData} (source #6628, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("ReportCohortAccessResolver patient lockout and site/team privacy filtering")
class ReportCohortAccessResolverUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private ProviderDataDao providerDataDao;
    private DemographicDao demographicDao;
    private SiteDao siteDao;
    private LoggedInInfo loggedInInfo;
    private SecurityInfoManager.PrivilegeSnapshot snapshot;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        providerDataDao = createAndRegisterMock(ProviderDataDao.class);
        demographicDao = createAndRegisterMock(DemographicDao.class);
        siteDao = createAndRegisterMock(SiteDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), any())).thenReturn(snapshot);
    }

    @Test
    @DisplayName("should filter out locked patients and patients lacking security object privilege")
    void shouldExcludeLockedAndDeniedPatients_whenFilteringCohort() {
        when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(false);
        when(snapshot.isAllowedAccessToPatientRecord(103)).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "102")).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "103")).thenReturn(false);

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);

        Set<Integer> allowed = resolver.filterAllowedDemographics(loggedInInfo, List.of(101, 102, 103, -5));
        assertThat(allowed).containsExactly(101);
    }

    @Test
    @DisplayName("should fail closed when login context or privilege snapshot is null")
    void shouldReturnEmpty_whenLoginOrSnapshotIsNull() {
        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);

        assertThat(resolver.filterAllowedDemographics(null, List.of(101))).isEmpty();
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), any())).thenReturn(null);
        assertThat(resolver.filterAllowedDemographics(loggedInInfo, List.of(101))).isEmpty();
    }

    @Test
    @DisplayName("should enforce multisite _site_access_privacy using active sites only and exclude inactive sites")
    void shouldRestrictToSiteProviders_whenSiteAccessPrivacyIsActive() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);

        Demographic inSite = new Demographic();
        inSite.setDemographicNo(101);
        inSite.setProviderNo("999991");
        Demographic inactiveSiteOnly = new Demographic();
        inactiveSiteOnly.setDemographicNo(102);
        inactiveSiteOnly.setProviderNo("888888");
        when(demographicDao.getDemographics(List.of(101, 102))).thenReturn(List.of(inSite, inactiveSiteOnly));

        when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "102")).thenReturn(true);

        Site northSite = new Site();
        northSite.setName("North Clinic");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite));
        when(siteDao.getProviderNoBySiteLocation("North Clinic")).thenReturn(List.of("999998", "999991"));

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);

        assertThat(resolver.filterAllowedDemographics(loggedInInfo, List.of(101, 102))).containsExactly(101);
        assertThat(resolver.isProviderInScope(loggedInInfo, "999991")).isTrue();
        assertThat(resolver.isProviderInScope(loggedInInfo, "888888")).isFalse();
        assertThat(resolver.resolveAllowedSiteNames(loggedInInfo)).contains(Set.of("North Clinic"));
        org.mockito.Mockito.verifyNoInteractions(providerDataDao);
    }

    @Test
    @DisplayName("should intersect team and active site scopes when caller holds both _team_access_privacy and _site_access_privacy")
    void shouldIntersectTeamAndSiteProviders_whenBothPrivacyFlagsApply() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_team_access_privacy", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);

        ProviderData sameTeamSameSite = new ProviderData();
        sameTeamSameSite.set("999991");
        ProviderData sameTeamOtherSite = new ProviderData();
        sameTeamOtherSite.set("999992");
        when(providerDataDao.findByProviderTeam("999998")).thenReturn(List.of(sameTeamSameSite, sameTeamOtherSite));

        Site northSite = new Site();
        northSite.setName("North Clinic");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite));
        when(siteDao.getProviderNoBySiteLocation("North Clinic")).thenReturn(List.of("999998", "999991", "999993"));

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);

        assertThat(resolver.isProviderInScope(loggedInInfo, "999998")).isTrue();
        assertThat(resolver.isProviderInScope(loggedInInfo, "999991")).isTrue();
        assertThat(resolver.isProviderInScope(loggedInInfo, "999992")).isFalse();
        assertThat(resolver.isProviderInScope(loggedInInfo, "999993")).isFalse();
    }

    @Test
    @DisplayName("should enforce _team_access_privacy provider scope")
    void shouldRestrictToTeamProviders_whenTeamAccessPrivacyIsActive() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_team_access_privacy", "r", null)).thenReturn(true);
        ProviderData teammate = new ProviderData();
        teammate.set("999995");
        when(providerDataDao.findByProviderTeam("999998")).thenReturn(List.of(teammate));

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);

        assertThat(resolver.isProviderInScope(loggedInInfo, "999998")).isTrue();
        assertThat(resolver.isProviderInScope(loggedInInfo, "999995")).isTrue();
        assertThat(resolver.isProviderInScope(loggedInInfo, "777777")).isFalse();
    }

    @Test
    @DisplayName("should keep team-scoped patients with no MRP and leave out those whose MRP is outside the team")
    void shouldKeepUnassignedPatients_whenCallerIsTeamScoped() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_team_access_privacy", "r", null)).thenReturn(true);
        ProviderData teammate = new ProviderData();
        teammate.set("999995");
        when(providerDataDao.findByProviderTeam("999998")).thenReturn(List.of(teammate));
        List<Integer> ids = List.of(201, 202, 203, 204);
        when(demographicDao.getDemographics(ids)).thenReturn(List.of(
                patient(201, null), patient(202, "  "), patient(203, " 999995 "), patient(204, "777777")));
        allowEveryPatient(ids);

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);

        // A waiting list holds patients nobody has taken on yet; site and team privacy hide a
        // patient assigned elsewhere, not one assigned to no one.
        assertThat(resolver.filterAllowedDemographics(loggedInInfo, ids)).containsExactly(201, 202, 203);
        // Without the MRP scope only lockout and read access decide.
        assertThat(resolver.filterReadableDemographics(loggedInInfo, ids)).containsExactly(201, 202, 203, 204);
    }

    @Test
    @DisplayName("should keep site-scoped patients with no MRP and leave out those whose MRP works at another site")
    void shouldKeepUnassignedPatients_whenCallerIsSiteScoped() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        Site northSite = new Site();
        northSite.setName("North Clinic");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite));
        when(siteDao.getProviderNoBySiteLocation("North Clinic")).thenReturn(List.of("999998", "999991"));
        List<Integer> ids = List.of(301, 302, 303);
        when(demographicDao.getDemographics(ids)).thenReturn(List.of(
                patient(301, null), patient(302, "999991"), patient(303, "888888")));
        allowEveryPatient(ids);

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);

        assertThat(resolver.filterAllowedDemographics(loggedInInfo, ids)).containsExactly(301, 302);
    }

    @Test
    @DisplayName("should keep a patient booked with an in-scope provider at the caller's site on the day sheet whoever their MRP is")
    void shouldKeepBookedPatient_onTheDaySheetWhoseMrpIsOutsideTheScope() throws Exception {
        FixedJasperReportDao reports = mock(FixedJasperReportDao.class);
        FixedJasperReportDao.DaySheetRow bookedHere = new FixedJasperReportDao.DaySheetRow(
                1, "999998", Date.valueOf("2026-08-01"), Time.valueOf("09:00:00"), Time.valueOf("09:15:00"),
                "Visiting Patient", 401, "", "", "North Clinic", "", "", "", "", "t", null, null, "", "");
        FixedJasperReportDao.DaySheetRow unassigned = new FixedJasperReportDao.DaySheetRow(
                2, "999998", Date.valueOf("2026-08-01"), Time.valueOf("09:15:00"), Time.valueOf("09:30:00"),
                "New Patient", 402, "", "", "North Clinic", "", "", "", "", "t", null, null, "", "");
        FixedJasperReportDao.DaySheetRow otherProvider = new FixedJasperReportDao.DaySheetRow(
                3, "888888", Date.valueOf("2026-08-01"), Time.valueOf("09:30:00"), Time.valueOf("09:45:00"),
                "Other Provider Patient", 403, "", "", "North Clinic", "", "", "", "", "t", null, null, "", "");

        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        Site north = new Site();
        north.setName("North Clinic");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(north));
        when(siteDao.getProviderNoBySiteLocation("North Clinic")).thenReturn(List.of("999998"));
        when(demographicDao.getDemographics(any())).thenReturn(List.of(
                patient(401, "888888"), patient(402, null), patient(403, "999998")));
        allowEveryPatient(List.of(401, 402, 403));

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
        FixedDaySheetReportService service = createDaySheetService(reports, resolver);

        var filterMethod = FixedDaySheetReportService.class.getDeclaredMethod(
                "filterDaySheetRows", LoggedInInfo.class, List.class);
        filterMethod.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<FixedJasperReportDao.DaySheetRow> filtered = (List<FixedJasperReportDao.DaySheetRow>)
                filterMethod.invoke(service, loggedInInfo, List.of(bookedHere, unassigned, otherProvider));

        // The appointment's own provider and site scope the rows; the patient's MRP does not.
        assertThat(filtered).containsExactly(bookedHere, unassigned);
    }

    @Test
    @DisplayName("should leave out a patient number with no demographic row when the caller is team scoped")
    void shouldLeaveOutPatientNumbersWithNoDemographicRow_whenCallerIsTeamScoped() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_team_access_privacy", "r", null)).thenReturn(true);
        List<Integer> ids = List.of(501, 502);
        // 502 has no demographic row, so nothing says that it is unassigned.
        when(demographicDao.getDemographics(ids)).thenReturn(List.of(patient(501, null)));
        allowEveryPatient(ids);

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);

        assertThat(resolver.filterAllowedDemographics(loggedInInfo, ids)).containsExactly(501);
        // Without the MRP scope only lockout and read access decide.
        assertThat(resolver.filterReadableDemographics(loggedInInfo, ids)).containsExactly(501, 502);
    }

    @Test
    @DisplayName("should hold the patient of an appointment with no site to the MRP scope on a site-scoped day sheet")
    void shouldHoldSitelessAppointments_toTheMrpScopeOnASiteScopedDaySheet() throws Exception {
        FixedJasperReportDao.DaySheetRow mrpElsewhere = daySheetRow(1, "999998", 601, "");
        FixedJasperReportDao.DaySheetRow mrpHere = daySheetRow(2, "999998", 602, null);
        FixedJasperReportDao.DaySheetRow unassigned = daySheetRow(3, "999998", 603, "  ");
        FixedJasperReportDao.DaySheetRow noDemographicRow = daySheetRow(4, "999998", 604, "");
        FixedJasperReportDao.DaySheetRow noPatient = daySheetRow(5, "999998", 0, "");
        FixedJasperReportDao.DaySheetRow bookedHere = daySheetRow(6, "999998", 605, "North Clinic");

        scopeCallerToNorthClinic();
        when(demographicDao.getDemographics(any())).thenReturn(List.of(
                patient(601, "888888"), patient(602, "999998"), patient(603, null), patient(605, "888888")));
        allowEveryPatient(List.of(601, 602, 603, 604, 605));

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
        FixedDaySheetReportService service = createDaySheetService(mock(FixedJasperReportDao.class), resolver);

        // With no site to place it at the caller's clinic, an appointment's patient keeps the MRP
        // scope; a patient booked at the caller's site does not need it.
        assertThat(filterDaySheetRows(service,
                List.of(mrpElsewhere, mrpHere, unassigned, noDemographicRow, noPatient, bookedHere)))
                .containsExactly(mrpHere, unassigned, noPatient, bookedHere);
    }

    @Test
    @DisplayName("should keep every readable appointment when the caller has no site or team scope")
    void shouldKeepEveryReadableAppointment_whenCallerHasNoSiteOrTeamScope() throws Exception {
        FixedJasperReportDao.DaySheetRow elsewhere = daySheetRow(1, "888888", 701, "South Clinic");
        FixedJasperReportDao.DaySheetRow locked = daySheetRow(2, "999998", 702, "");
        FixedJasperReportDao.DaySheetRow noPatient = daySheetRow(3, null, null, null);
        allowEveryPatient(List.of(701));
        when(snapshot.isAllowedAccessToPatientRecord(702)).thenReturn(false);

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
        FixedDaySheetReportService service = createDaySheetService(mock(FixedJasperReportDao.class), resolver);

        assertThat(filterDaySheetRows(service, List.of())).isEmpty();
        assertThat(filterDaySheetRows(service, List.of(elsewhere, locked, noPatient)))
                .containsExactly(elsewhere, noPatient);
        // Without a site or team scope no patient's MRP is looked up.
        verifyNoInteractions(demographicDao);
    }

    @Test
    @DisplayName("should keep appointments that name no patient to the caller's providers and sites")
    void shouldScopeAppointmentsWithNoPatient_byTheirProviderAndSite() throws Exception {
        FixedJasperReportDao.DaySheetRow here = daySheetRow(1, "999998", 0, "North Clinic");
        FixedJasperReportDao.DaySheetRow otherSite = daySheetRow(2, "999998", null, "South Clinic");
        FixedJasperReportDao.DaySheetRow noProvider = daySheetRow(3, null, 0, "North Clinic");
        FixedJasperReportDao.DaySheetRow noSite = daySheetRow(4, "999998", null, "");

        scopeCallerToNorthClinic();

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
        FixedDaySheetReportService service = createDaySheetService(mock(FixedJasperReportDao.class), resolver);

        // No row names a patient, so no patient is checked; each row is held to the caller's
        // providers and, where it names one, the caller's sites.
        assertThat(filterDaySheetRows(service, List.of(here, otherSite, noProvider, noSite)))
                .containsExactly(here, noSite);
        verify(securityInfoManager, never()).readOnlySnapshot(any(), any());
        verifyNoInteractions(demographicDao);
    }

    @Test
    @ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
    @DisplayName("should print no page when the caller may see none of the day sheet's appointments")
    void shouldPrintNoPage_whenEveryAppointmentIsWithheldFromTheCaller(@TempDir Path tempHome) throws Exception {
        FixedJasperReportDao reports = mock(FixedJasperReportDao.class);
        // The caller is locked out of patient 801: the snapshot allows no patient record.
        when(reports.daySheet(java.time.LocalDate.parse("2026-08-01")))
                .thenReturn(List.of(daySheetRow(1, "999998", 801, "North Clinic")));
        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);
        FixedDaySheetReportService service = createDaySheetService(reports, resolver);

        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tempHome.toString());
            MockHttpServletResponse withheld = new MockHttpServletResponse();
            service.writePdf(loggedInInfo, withheld, "2026-08-01", FixedDaySheetReportService.Style.LAB);

            assertThat(withheld.getStatus()).isEqualTo(204);
            assertThat(withheld.getContentAsByteArray()).isEmpty();

            // The same appointment prints once the caller may read the patient.
            allowEveryPatient(List.of(801));
            MockHttpServletResponse printed = new MockHttpServletResponse();
            service.writePdf(loggedInInfo, printed, "2026-08-01", FixedDaySheetReportService.Style.LAB);

            assertThat(printed.getStatus()).isEqualTo(200);
            assertThat(printed.getContentAsByteArray())
                    .startsWith("%PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } finally {
            if (previous == null) {
                System.clearProperty("user.home");
            } else {
                System.setProperty("user.home", previous);
            }
        }
    }

    @Test
    @ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
    @DisplayName("should filter locked patients and out-of-site appointments in FixedDaySheetReportService")
    void shouldExcludeLockedAndOutOfSiteRows_inFixedDaySheetReportService(@TempDir Path tempHome) throws Exception {
        FixedJasperReportDao reports = mock(FixedJasperReportDao.class);
        FixedJasperReportDao.DaySheetRow allowedRow = new FixedJasperReportDao.DaySheetRow(
                1, "999998", Date.valueOf("2026-08-01"), Time.valueOf("09:00:00"), Time.valueOf("09:15:00"),
                "Allowed Patient", 101, "", "", "North Clinic", "", "", "", "", "t", null, null, "", "");
        FixedJasperReportDao.DaySheetRow lockedRow = new FixedJasperReportDao.DaySheetRow(
                2, "999998", Date.valueOf("2026-08-01"), Time.valueOf("09:15:00"), Time.valueOf("09:30:00"),
                "Locked Patient", 102, "", "", "North Clinic", "", "", "", "", "t", null, null, "", "");
        FixedJasperReportDao.DaySheetRow otherSiteRow = new FixedJasperReportDao.DaySheetRow(
                3, "999998", Date.valueOf("2026-08-01"), Time.valueOf("09:30:00"), Time.valueOf("09:45:00"),
                "Other Site Patient", 103, "", "", "South Clinic", "", "", "", "", "t", null, null, "", "");

        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("999998")).thenReturn(List.of());
        Demographic d101 = new Demographic(); d101.setDemographicNo(101); d101.setProviderNo("999998");
        Demographic d102 = new Demographic(); d102.setDemographicNo(102); d102.setProviderNo("999998");
        Demographic d103 = new Demographic(); d103.setDemographicNo(103); d103.setProviderNo("999998");
        when(demographicDao.getDemographics(any())).thenReturn(List.of(d101, d102, d103));
        Site north = new Site();
        north.setName("North Clinic");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(north));

        when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(false);
        when(snapshot.isAllowedAccessToPatientRecord(103)).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "102")).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "103")).thenReturn(true);

        ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
        FixedDaySheetReportService service = createDaySheetService(reports, resolver);

        var filterMethod = FixedDaySheetReportService.class.getDeclaredMethod(
                "filterDaySheetRows", LoggedInInfo.class, List.class);
        filterMethod.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<FixedJasperReportDao.DaySheetRow> filtered = (List<FixedJasperReportDao.DaySheetRow>)
                filterMethod.invoke(service, loggedInInfo, List.of(allowedRow, lockedRow, otherSiteRow));
        assertThat(filtered).containsExactly(allowedRow);
        assertThat(FixedDaySheetReportService.Style.find("labDaySheet.xml"))
                .isEqualTo(FixedDaySheetReportService.Style.LAB);
        assertThat(FixedDaySheetReportService.Style.find("billDaySheet.xml"))
                .isEqualTo(FixedDaySheetReportService.Style.BILLING);
        assertThat(FixedDaySheetReportService.Style.find("evil.xml")).isNull();
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tempHome.toString());
            assertThatThrownBy(() -> service.writePdf(new MockHttpServletResponse(), "bad-date",
                    FixedDaySheetReportService.Style.LAB))
                    .isInstanceOf(FixedDaySheetReportService.InvalidDateException.class);
        } finally {
            if (previous == null) {
                System.clearProperty("user.home");
            } else {
                System.setProperty("user.home", previous);
            }
        }
    }

    @Test
    @ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
    @DisplayName("should reject custom Addresslabel.xml day-sheet override for site-restricted callers")
    void shouldRejectCustomDaySheetOverride_whenCallerIsSiteRestricted(@TempDir Path tempHome) throws Exception {
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tempHome.toString());
            Files.writeString(tempHome.resolve("Addresslabel.xml"), "<jasperReport/>");
            when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(providerDataDao.findByProviderSite("999998")).thenReturn(List.of());

            ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                    securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
            FixedDaySheetReportService service = createDaySheetService(mock(FixedJasperReportDao.class), resolver);

            assertThatThrownBy(() -> service.writePdf(loggedInInfo, new MockHttpServletResponse(), "2026-08-01",
                    FixedDaySheetReportService.Style.LAB))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("override is not permitted");
        } finally {
            System.setProperty("user.home", previous);
        }
    }

    @Test
    @DisplayName("should instantiate FixedDaySheetReportService cleanly through Spring @Autowired constructor")
    void shouldAutowireFixedDaySheetReportService_inSpringContext() {
        try (var ctx = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            FixedJasperReportDao dao = mock(FixedJasperReportDao.class);
            ctx.getBeanFactory().registerSingleton("fixedJasperReportDao", dao);
            ctx.register(FixedDaySheetReportService.class);
            ctx.refresh();
            assertThat(ctx.getBean(FixedDaySheetReportService.class)).isNotNull();
        }
    }

    @Test
    @ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
    @DisplayName("should reject custom Addresslabel.xml day-sheet override when caller lacks general _demographic read")
    void shouldRejectCustomDaySheetOverride_whenCallerLacksDemographicRead(@TempDir Path tempHome) throws Exception {
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tempHome.toString());
            Files.writeString(tempHome.resolve("Addresslabel.xml"), "<jasperReport/>");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(false);

            ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                    securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);
            FixedDaySheetReportService service = createDaySheetService(mock(FixedJasperReportDao.class), resolver);

            assertThatThrownBy(() -> service.writePdf(loggedInInfo, new MockHttpServletResponse(), "2026-08-01",
                    FixedDaySheetReportService.Style.LAB))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("override is not permitted");
        } finally {
            System.setProperty("user.home", previous);
        }
    }

    @Test
    @DisplayName("should refuse Query by Example before execution for an account with patient lockouts")
    void shouldRefuseQueryByExample_whenPatientLockoutsApply() throws Exception {
        String url = "jdbc:h2:mem:qbe_cohort_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY, last_name VARCHAR(64))");
            stmt.execute("INSERT INTO demographic VALUES (101, 'AllowedPatient'), (102, 'LockedPatient')");
            stmt.execute("CREATE TABLE measurements (id INT PRIMARY KEY, demographic_no INT, dataField VARCHAR(64))");
            stmt.execute("INSERT INTO measurements VALUES (1, 102, 'LockedPatientReading')");

            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
            io.github.carlos_emr.carlos.model.security.Secobjprivilege deny102 =
                    new io.github.carlos_emr.carlos.model.security.Secobjprivilege();
            deny102.setObjectname_code("_demographic$102");
            when(securityInfoManager.getSecurityObjects(loggedInInfo)).thenReturn(List.of(deny102));
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 102)).thenReturn(false);

            when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
            when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(false);
            when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
            when(snapshot.hasPrivilege("_demographic", "r", "102")).thenReturn(true);

            ReportCohortAccessResolver resolver = org.mockito.Mockito.spy(new ReportCohortAccessResolver(
                    securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false));

            List<Connection> connections = new java.util.ArrayList<>();
            RptByExampleData data = new RptByExampleData(props -> {
                Connection connection = org.mockito.Mockito.spy(DriverManager.getConnection(url, "sa", ""));
                connections.add(connection);
                return connection;
            });
            data.setLoggedInInfo(loggedInInfo);
            data.setCohortAccessResolver(resolver);

            Properties props = new Properties();
            props.setProperty("db_name", "testdb");
            assertThatThrownBy(() -> data.execute(
                    "SELECT demographic_no, last_name FROM demographic ORDER BY demographic_no", props, "999998"))
                    .isInstanceOf(QueryByExampleScopeRefusedException.class)
                    .extracting("reason").isEqualTo(QueryByExampleScopeRefusedException.Reason.ACCOUNT_SCOPE);
            org.mockito.Mockito.verify(resolver, org.mockito.Mockito.never())
                    .filterAllowedDemographics(eq(loggedInInfo), any());

            assertThat(connections).hasSize(1);
            verify(connections.get(0), never()).prepareStatement(
                    org.mockito.ArgumentMatchers.anyString(), eq(java.sql.ResultSet.TYPE_FORWARD_ONLY),
                    eq(java.sql.ResultSet.CONCUR_READ_ONLY));

            // Synthetic literal alias bypass attempt must be rejected
            assertThatThrownBy(() -> data.execute(
                    "SELECT 101 AS demographic_no, last_name FROM demographic", props, "999998"))
                    .isInstanceOf(QueryByExampleScopeRefusedException.class)
                    .extracting("reason").isEqualTo(QueryByExampleScopeRefusedException.Reason.ACCOUNT_SCOPE);

            // Multi-demographic self-join bypass attempt must be rejected
            assertThatThrownBy(() -> data.execute(
                    "SELECT d1.demographic_no, d2.last_name FROM demographic d1 JOIN demographic d2 ON d1.demographic_no = 101",
                    props, "999998"))
                    .isInstanceOf(QueryByExampleScopeRefusedException.class);
            assertThatThrownBy(() -> data.execute("""
                    SELECT d.demographic_no, m.dataField FROM demographic d
                    JOIN measurements m ON m.demographic_no = 102 WHERE d.demographic_no = 101
                    """, props, "999998")).isInstanceOf(QueryByExampleScopeRefusedException.class);
            try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                         io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(RptByExampleData.class)) {
                assertThatThrownBy(() -> data.execute("SELECT last_name FROM demographic", props, "999998"))
                        .isInstanceOf(QueryByExampleScopeRefusedException.class)
                        .extracting("reason").isEqualTo(QueryByExampleScopeRefusedException.Reason.ACCOUNT_SCOPE);
                // The refusal is logged once, by reason; the query text never reaches the log.
                assertThat(log.messages()).filteredOn(message -> message.contains("refused by the user's access"))
                        .singleElement().asString()
                        .contains("reason=ACCOUNT_SCOPE", "provider=999998")
                        .doesNotContain("last_name", "SELECT");
            }
        }
    }

    @Test
    void shouldRecognizeOnlyTheAsciiDemographicIdentifier_forRestrictedQbe() {
        assertThat(DemographicReportScope.hasIndependentlyScopedDemographicRows(
                "SELECT demographic_no FROM `DEMOGRAPHIC`")).isTrue();
        assertThat(DemographicReportScope.hasIndependentlyScopedDemographicRows(
                "SELECT demographic_no FROM `demographıc`")).isFalse();
        assertThat(DemographicReportScope.hasIndependentlyScopedDemographicRows(
                "SELECT demographic_no FROM `demo``graphic`")).isFalse();
    }

    @Test
    void shouldKeepRowsThatNameNoPatient_whenTheCallerHasNoPatientLockouts() throws Exception {
        String url = "jdbc:h2:mem:qbe_invalid_id_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (Connection setup = DriverManager.getConnection(url, "sa", ""); var statement = setup.createStatement()) {
            statement.execute("CREATE TABLE measurements (patient_id VARCHAR(24), dataField VARCHAR(24))");
            statement.execute("INSERT INTO measurements VALUES ('101', 'visible'), (NULL, 'missing'), "
                    + "('   ', 'blank'), ('unknown', 'malformed'), ('0', 'nopatient'), ('102', 'mergedaway')");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
            when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
            when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
            // 102 is locked for everyone (a merged-away chart): not one of this caller's own
            // lockouts, so the caller is not patient-restricted, but its row is still withheld.
            when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(false);

            var resolver = new ReportCohortAccessResolver(securityInfoManager, providerDataDao, demographicDao, siteDao, () -> false);
            var data = new RptByExampleData(props -> DriverManager.getConnection(url, "sa", ""));
            data.setLoggedInInfo(loggedInInfo);
            data.setCohortAccessResolver(resolver);
            var properties = new Properties();
            properties.setProperty("db_name", "testdb");

            var result = data.execute("SELECT patient_id, dataField FROM measurements", properties, "999998");

            // A row that names no patient (an appointment booked for no one, an unmatched outer
            // join) is about no patient the caller could be locked out of: it stays (#6628).
            assertThat(result.rowCount()).isEqualTo(5);
            assertThat(result.html()).contains("visible", "missing", "blank", "malformed", "nopatient")
                    .doesNotContain("mergedaway");
            assertThat(result.withheldRows()).isEqualTo(1);
            assertThat(result.patientRestricted()).isFalse();

            assertThat(data.execute("SELECT patient_id, dataField FROM measurements WHERE patient_id IS NULL",
                    properties, "999998").rowCount()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("should deny site-restricted QBE query")
    void shouldDenyRestrictedQbeQuery_whenDemographicColumnOmitted() throws Exception {
        String url = "jdbc:h2:mem:qbe_nodemo_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY, last_name VARCHAR(64))");
            stmt.execute("INSERT INTO demographic VALUES (101, 'HiddenName')");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of());

            ReportCohortAccessResolver resolver = new ReportCohortAccessResolver(
                    securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
            RptByExampleData data = new RptByExampleData(props -> DriverManager.getConnection(url, "sa", ""));
            data.setLoggedInInfo(loggedInInfo);
            data.setCohortAccessResolver(resolver);

            Properties props = new Properties();
            props.setProperty("db_name", "testdb");
            assertThatThrownBy(() -> data.execute("SELECT demographic_no, last_name FROM demographic", props, "999998"))
                    .isInstanceOf(QueryByExampleScopeRefusedException.class)
                    .extracting("reason").isEqualTo(QueryByExampleScopeRefusedException.Reason.ACCOUNT_SCOPE);
        }
    }

    private void allowEveryPatient(List<Integer> ids) {
        for (Integer id : ids) {
            when(snapshot.isAllowedAccessToPatientRecord(id)).thenReturn(true);
            when(snapshot.hasPrivilege("_demographic", "r", String.valueOf(id))).thenReturn(true);
        }
    }

    @Test
    void shouldCheckBookingSiteAndProviderAndFallbackToMrpOnlyWithoutALocation() {
        record Booking(int patient, String provider, String location) {}
        var located = new Booking(601, "999998", "North Clinic");
        var elsewhere = new Booking(601, "999998", "South Clinic");
        var otherProvider = new Booking(602, "888888", "North Clinic");
        var siteless = new Booking(602, "999998", "");
        var sitelessElsewhere = new Booking(601, "999998", null);
        scopeCallerToNorthClinic();
        allowEveryPatient(List.of(601, 602));
        when(demographicDao.getDemographics(any())).thenReturn(List.of(
                patient(601, "888888"), patient(602, "999998")));
        var resolver = new ReportCohortAccessResolver(
                securityInfoManager, providerDataDao, demographicDao, siteDao, () -> true);
        assertThat(resolver.filterAppointments(loggedInInfo,
                List.of(located, elsewhere, otherProvider, siteless, sitelessElsewhere),
                Booking::patient, Booking::provider, Booking::location)).containsExactly(located, siteless);

        var export = new ReportRowAccess(java.util.Optional.of(java.util.Set.of("999998")),
                java.util.Optional.of(java.util.Set.of("North Clinic")), java.util.Set.of());
        assertThat(export.allowsAppointment(601, "999998", "", "888888")).isFalse();
        assertThat(export.allowsAppointment(601, "999998", "North Clinic", "888888")).isTrue();
        assertThat(export.allowsAppointment(602, "999998", null, "999998")).isTrue();
    }

    /** The caller (999998) works at North Clinic only, under multisite site privacy. */
    private void scopeCallerToNorthClinic() {
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        Site north = new Site();
        north.setName("North Clinic");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(north));
        when(siteDao.getProviderNoBySiteLocation("North Clinic")).thenReturn(List.of("999998"));
    }

    /** An appointment with {@code providerNo} for {@code demographicNo} at {@code location}. */
    private static FixedJasperReportDao.DaySheetRow daySheetRow(
            int appointmentNo, String providerNo, Integer demographicNo, String location) {
        return new FixedJasperReportDao.DaySheetRow(
                appointmentNo, providerNo, Date.valueOf("2026-08-01"), Time.valueOf("10:00:00"),
                Time.valueOf("10:15:00"), "Patient " + appointmentNo, demographicNo, "", "", location,
                "", "", "", "", "t", null, null, "", "");
    }

    @SuppressWarnings("unchecked")
    private List<FixedJasperReportDao.DaySheetRow> filterDaySheetRows(
            FixedDaySheetReportService service, List<FixedJasperReportDao.DaySheetRow> rows) throws Exception {
        var filterMethod = FixedDaySheetReportService.class.getDeclaredMethod(
                "filterDaySheetRows", LoggedInInfo.class, List.class);
        filterMethod.setAccessible(true);
        return (List<FixedJasperReportDao.DaySheetRow>) filterMethod.invoke(service, loggedInInfo, rows);
    }

    private static Demographic patient(int demographicNo, String mrp) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(demographicNo);
        demographic.setProviderNo(mrp);
        return demographic;
    }

    private static FixedDaySheetReportService createDaySheetService(
            FixedJasperReportDao dao, ReportCohortAccessResolver resolver) throws Exception {
        var ctor = FixedDaySheetReportService.class.getDeclaredConstructor(
                FixedJasperReportDao.class, ReportCohortAccessResolver.class);
        ctor.setAccessible(true);
        return ctor.newInstance(dao, resolver);
    }
}
