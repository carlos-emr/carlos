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

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link ReportCohortAccessResolver} and row-level QBE cohort filtering in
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

        assertThat(resolver.resolveAllowedProviderNos(null)).contains(Set.of());
        assertThat(resolver.resolveAllowedProviderNos(mock(LoggedInInfo.class))).contains(Set.of());
        assertThat(resolver.filterAllowedDemographics(null, List.of(101))).isEmpty();
        assertThat(resolver.filterAllowedDemographics(loggedInInfo, List.of())).isEmpty();
        assertThat(resolver.filterAllowedDemographics(loggedInInfo, java.util.Arrays.asList(null, 0, -1))).isEmpty();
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

    private static Demographic patient(int demographicNo, String mrp) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(demographicNo);
        demographic.setProviderNo(mrp);
        return demographic;
    }
}
