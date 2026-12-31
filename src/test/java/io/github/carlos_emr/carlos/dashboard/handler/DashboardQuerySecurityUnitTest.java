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
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.w3c.dom.Document;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.dashboard.admin.ExportResults2Action;
import io.github.carlos_emr.carlos.dashboard.display.DisplayDashboard2Action;
import io.github.carlos_emr.carlos.dashboard.display.DisplayDrilldown2Action;
import io.github.carlos_emr.carlos.dashboard.display.DisplayIndicator2Action;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.DashboardManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Security unit tests for dashboard indicator, drilldown, and export SQL execution:
 * {@link IndicatorTemplateXML#validateProviderNo}, {@link AbstractQueryHandler#buildBoundQuery},
 * {@link AbstractQueryHandler#validateIndicatorTemplateSql} against synthetic templates,
 * upload-time SQL validation in {@link DashboardManagerImpl#importIndicatorTemplate},
 * row-level patient lockout filtering on drilldown/export, and HTTP 400 error handling
 * across dashboard actions (source #6680, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("dashboard")
@Tag("security")
@DisplayName("Dashboard SQL parameterization, validation, and patient cohort filtering (#6680)")
class DashboardQuerySecurityUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should accept provider-scoped queries on a reportable table")
    void shouldValidateIndicatorQueries_forSyntheticTemplate() throws Exception {
        createAndRegisterMock(DashboardManager.class);
        createAndRegisterMock(DemographicExtDao.class);

        String fixture = """
                <?xml version="1.0" encoding="UTF-8"?>
                <indicatorTemplateXML>
                  <heading>
                    <category>Test</category><subCategory>Roster</subCategory><name>Assigned rows</name>
                    <definition>Count assigned rows</definition><framework>Test</framework>
                    <frameworkVersion>1</frameworkVersion><notes>Provider filter</notes>
                  </heading>
                  <indicatorQuery>
                    <version>1</version>
                    <params><parameter id="provider" name="Provider" value="loggedInProvider"/></params>
                    <query>SELECT COUNT(*) AS total FROM demographic WHERE provider_no = '${provider}'</query>
                  </indicatorQuery>
                  <drillDownQuery>
                    <version>1</version>
                    <params><parameter id="provider" name="Provider" value="loggedInProvider"/></params>
                    <displayColumns><column id="row" name="demographic_no" title="Row" primary="true"/></displayColumns>
                    <exportColumns><column id="row" name="demographic_no" title="Row" primary="true"/></exportColumns>
                    <query>SELECT demographic_no FROM demographic WHERE provider_no = '${provider}'</query>
                  </drillDownQuery>
                </indicatorTemplateXML>
                """;
        IndicatorTemplateHandler handler = new IndicatorTemplateHandler(fixture.getBytes(StandardCharsets.UTF_8));
        assertThat(handler.isValidXML()).isTrue();
        IndicatorTemplateXML xml = handler.getIndicatorTemplateXML();
        Properties props = new Properties();
        props.setProperty("db_name", "oscar_mcmaster");

        AbstractQueryHandler.validateIndicatorTemplateSql(xml, props);
        assertThat(xml.toString()).isEqualTo("IndicatorTemplateXML[protected]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "1234567", "' OR '1'='1", "1 UNION SELECT password FROM security", "999;DROP TABLE demographic", "%%"})
    @DisplayName("should reject invalid or SQL-injected providerNo in IndicatorTemplateXML.validateProviderNo")
    void shouldRejectInvalidProviderNo_inValidateProviderNo(String badProvider) {
        assertThatThrownBy(() -> IndicatorTemplateXML.validateProviderNo(badProvider, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IndicatorTemplateXML.validateProviderNo(badProvider, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAllowTheClinicWideWildcardOnlyForClinicWideQueries() {
        assertThat(IndicatorTemplateXML.validateProviderNo("%", true)).isEqualTo("%");
        assertThatThrownBy(() -> IndicatorTemplateXML.validateProviderNo("%", false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should bind provider, sharedMetricLabel, and excludedPatient as JDBC ? parameters without interpolation")
    void shouldBindDynamicPlaceholdersAsJdbcParameters_inBuildBoundQuery() {
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        Parameter provider = new Parameter();
        provider.setId("provider");
        provider.setValue(new String[]{"999998"});
        Parameter metricLabel = new Parameter();
        metricLabel.setId("sharedMetricLabel");
        metricLabel.setValue(new String[]{"' OR '1'='1"});
        Parameter excluded = new Parameter();
        excluded.setId("excludedPatient");
        excluded.setValue(new String[]{"(10, 20)"});
        handler.setParameters(List.of(provider, metricLabel, excluded));

        AbstractQueryHandler.BoundQuery bound = handler.buildBoundQuery(
                "SELECT demographic_no FROM demographic WHERE provider_no LIKE '${provider}' "
                        + "AND status = '${sharedMetricLabel}' AND demographic_no NOT IN ${excludedPatient}");

        assertThat(bound.sql()).isEqualTo(
                "SELECT demographic_no FROM demographic WHERE provider_no LIKE ? "
                        + "AND status = ? AND demographic_no NOT IN (?,?)");
        assertThat(bound.parameters()).containsExactly("999998", "' OR '1'='1", 10, 20);

        var clinicLiterals = handler.buildBoundQuery(
                "SELECT demographic_no FROM demographic WHERE provider_no LIKE \"${provider}\" "
                        + "AND status = 'O''Brien ${provider}-${sharedMetricLabel}'");
        assertThat(clinicLiterals.sql()).isEqualTo(
                "SELECT demographic_no FROM demographic WHERE provider_no LIKE ? AND status = ?");
        assertThat(clinicLiterals.parameters()).containsExactly("999998", "O'Brien 999998-' OR '1'='1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"(10,invalid)", "(2147483648)", "(10,)", "(10,,20)"})
    void shouldRejectExcludedPatientList_whenMalformed(String value) {
        Parameter excluded = new Parameter();
        excluded.setId("excludedPatient");
        excluded.setValue(new String[]{value});
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        handler.setParameters(List.of(excluded));

        assertThatThrownBy(() -> handler.buildBoundQuery(
                "SELECT demographic_no FROM demographic WHERE demographic_no NOT IN ${excludedPatient}"))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessage("Excluded patient IDs must be 32-bit integers");
    }

    @Test
    @DisplayName("should execute DrilldownQueryHandler via bounded JDBC and filter locked patients")
    void shouldFilterLockedPatients_inDrilldownQueryHandlerExecution() throws Exception {
        String url = "jdbc:h2:mem:drilldown_sec_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(false);
        when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "102")).thenReturn(true);
        when(security.readOnlySnapshot(eq(loggedInInfo), any())).thenReturn(snapshot);

        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY, provider_no VARCHAR(6), last_name VARCHAR(64))");
            stmt.execute("INSERT INTO demographic VALUES (101, '999998', 'Visible'), (102, '999998', 'Locked')");

            DrilldownQueryHandler handler = new DrilldownQueryHandler();
            Properties props = new Properties();
            props.setProperty("db_name", "testdb");
            handler.configureExecutionSeams(
                    (p, deadline) -> DriverManager.getConnection(url, "sa", ""),
                    QueryByExampleSqlValidator::validateTemplateStatement,
                    () -> props,
                    () -> ReportCohortAccessResolver.withSecurityManager(security));
            handler.setLoggedInInfo(loggedInInfo);

            Parameter provider = new Parameter();
            provider.setId("provider");
            provider.setValue(new String[]{"999998"});
            handler.setParameters(List.of(provider));
            handler.setQuery("SELECT demographic_no, last_name FROM demographic WHERE provider_no LIKE '${provider}' ORDER BY demographic_no");

            List<?> rows = handler.execute();
            assertThat(rows).hasSize(1);
            @SuppressWarnings("unchecked")
            Map<String, Object> onlyRow = (Map<String, Object>) rows.getFirst();
            assertThat(onlyRow.values()).contains("Visible").doesNotContain("Locked");
        }
    }

    @Test
    @DisplayName("should keep drilldown rows naming no patient for an unrestricted caller and leave them out for a restricted one")
    void shouldKeepRowsNamingNoPatient_inDrilldownOnlyForUnrestrictedCallers() throws Exception {
        String url = "jdbc:h2:mem:drilldown_unnamed_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        when(snapshot.hasPrivilege("_demographic", "r", "101")).thenReturn(true);
        when(security.readOnlySnapshot(eq(loggedInInfo), any())).thenReturn(snapshot);
        when(security.getSecurityObjects(loggedInInfo)).thenReturn(List.of());

        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE appointment (appointment_no INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6))");
            // An appointment for a patient, a "no patient" slot (0) and one with no patient at all.
            stmt.execute("INSERT INTO appointment VALUES (1, 101, '999998'), (2, 0, '999998'), (3, NULL, '999998')");
            String query = "SELECT appointment_no, demographic_no FROM appointment"
                    + " WHERE provider_no LIKE '${provider}' ORDER BY appointment_no";

            // Clinic-wide _demographic read, no site or team scope, no patient lockout: the rows that
            // name no patient are about no one the caller could be locked out of, as in Query by Example.
            when(security.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
            assertThat(firstColumn(drilldownHandler(url, security, loggedInInfo, query).execute()))
                    .containsExactly(1, 2, 3);

            // A restricted caller keeps only the rows naming a patient they may see.
            when(security.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(false);
            assertThat(firstColumn(drilldownHandler(url, security, loggedInInfo, query).execute()))
                    .containsExactly(1);
        }
    }

    /**
     * When no row names a patient there is no patient to look up, so the rows are kept or left out on the
     * caller's restriction alone, and each kind of restriction leaves them out: no clinic-wide
     * {@code _demographic} read, a team privacy scope, or a lockout from any one patient.
     */
    @ParameterizedTest
    @CsvSource({"clinicWide, 2;3", "noClinicWideRead, ''", "teamScoped, ''", "lockedOutOfAPatient, ''"})
    @DisplayName("should keep drilldown rows that name no patient only for a caller with no patient restriction")
    void shouldDecideRowsNamingNoPatient_byTheCallersRestrictionAlone(String caller, String expected) throws Exception {
        String url = "jdbc:h2:mem:drilldown_nobody_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(ProviderDataDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null))
                .thenReturn(!"noClinicWideRead".equals(caller));
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_team_access_privacy", SecurityInfoManager.READ, null))
                .thenReturn("teamScoped".equals(caller));
        // A per-patient row the caller is refused (the mock answers no for every patient record).
        Secobjprivilege lockout = new Secobjprivilege();
        lockout.setObjectname_code("_demographic$102");
        when(security.getSecurityObjects(loggedInInfo))
                .thenReturn("lockedOutOfAPatient".equals(caller) ? List.of(lockout) : List.of());

        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE appointment (appointment_no INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6))");
            stmt.execute("INSERT INTO appointment VALUES (2, 0, '999998'), (3, NULL, '999998')");
            String query = "SELECT appointment_no, demographic_no FROM appointment"
                    + " WHERE provider_no LIKE '${provider}' ORDER BY appointment_no";

            assertThat(firstColumn(drilldownHandler(url, security, loggedInInfo, query).execute()))
                    .containsExactlyElementsOf(expected.isEmpty() ? List.of()
                            : Stream.of(expected.split(";")).map(Integer::valueOf).toList());
        }
        verify(security, never()).readOnlySnapshot(any(), any());
    }

    @Test
    @DisplayName("should carry a drilldown with more rows than allowed as the configured_report.max_rows limit refusal")
    void shouldCarryRowLimitRefusal_whenTheDrilldownReturnsMoreRowsThanAllowed() throws Exception {
        String url = "jdbc:h2:mem:drilldown_rows_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        CarlosProperties.getInstance().setProperty("configured_report.max_rows", "1");
        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE appointment (appointment_no INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6))");
            stmt.execute("INSERT INTO appointment VALUES (2, 0, '999998'), (3, NULL, '999998')");
            DrilldownQueryHandler handler = drilldownHandler(url, security, loggedInInfo,
                    "SELECT appointment_no FROM appointment WHERE provider_no LIKE '${provider}'");

            Throwable failure = catchThrowable(handler::execute);

            assertThat(failure).isInstanceOf(RuntimeException.class)
                    .hasMessage("Dashboard query exceeded its configured_report.max_rows limit");
            ConfiguredReportQuery.LimitExceededException refusal = ReportLimitNotice.find(failure);
            assertThat((Throwable) refusal).isNotNull();
            assertThat(refusal.limit()).isEqualTo(ConfiguredReportQuery.Limit.ROWS);
            assertThat(refusal.value()).isEqualTo(1);
        } finally {
            CarlosProperties.getInstance().remove("configured_report.max_rows");
        }
    }

    @Test
    @DisplayName("should carry a drilldown timeout as the configured_report.timeout_seconds limit refusal")
    void shouldCarryTimeLimitRefusal_whenTheDrilldownQueryTimesOut() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        Properties props = new Properties();
        props.setProperty("db_name", "testdb");
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        handler.configureExecutionSeams(
                (p, deadline) -> { throw new SQLTimeoutException("FAKE-timeout"); },
                QueryByExampleSqlValidator::validateTemplateStatement,
                () -> props,
                () -> ReportCohortAccessResolver.withSecurityManager(security));
        handler.setLoggedInInfo(loggedInInfo);
        handler.setQuery("SELECT demographic_no FROM demographic");

        Throwable failure = catchThrowable(handler::execute);

        assertThat(failure).isInstanceOf(RuntimeException.class);
        ConfiguredReportQuery.LimitExceededException refusal = ReportLimitNotice.find(failure);
        assertThat((Throwable) refusal).isNotNull();
        assertThat(refusal.limit()).isEqualTo(ConfiguredReportQuery.Limit.TIME);
        assertThat(refusal.value()).isEqualTo(ConfiguredReportQuery.Limit.TIME.configured());
    }

    private static DrilldownQueryHandler drilldownHandler(String url, SecurityInfoManager security,
                                                          LoggedInInfo loggedInInfo, String query) {
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        Properties props = new Properties();
        props.setProperty("db_name", "testdb");
        handler.configureExecutionSeams(
                (p, deadline) -> DriverManager.getConnection(url, "sa", ""),
                QueryByExampleSqlValidator::validateTemplateStatement,
                () -> props,
                () -> ReportCohortAccessResolver.withSecurityManager(security));
        handler.setLoggedInInfo(loggedInInfo);
        Parameter provider = new Parameter();
        provider.setId("provider");
        provider.setValue(new String[]{"999998"});
        handler.setParameters(List.of(provider));
        handler.setQuery(query);
        return handler;
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> firstColumn(List<?> rows) {
        List<Integer> values = new ArrayList<>();
        for (Object row : rows) {
            values.add(((Number) ((Map<String, Object>) row).values().iterator().next()).intValue());
        }
        return values;
    }

    @Test
    @DisplayName("should reject indicator template upload containing non-SELECT or stacked SQL")
    void shouldRejectDangerousSql_whenImportingIndicatorTemplate() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(DashboardManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)).thenReturn(true);

        DashboardManagerImpl manager = new DashboardManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);

        String maliciousXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <indicatorTemplateXML>
                  <author>Test</author>
                  <uid></uid>
                  <heading>
                    <category>Test</category>
                    <subCategory>Test</subCategory>
                    <name>Bad</name>
                    <definition>Bad</definition>
                    <framework>Test</framework>
                    <frameworkVersion>2026</frameworkVersion>
                    <notes></notes>
                  </heading>
                  <indicatorQuery>
                    <version>1</version>
                    <params><parameter id="provider" name="provider_no" value="loggedInProvider" /></params>
                    <query>DELETE FROM demographic WHERE provider_no = '${provider}'</query>
                  </indicatorQuery>
                  <drillDownQuery>
                    <version>1</version>
                    <params><parameter id="provider" name="provider_no" value="loggedInProvider" /></params>
                    <displayColumns><column id="demographic_no" name="demographic_no" title="ID" primary="true" /></displayColumns>
                    <exportColumns><column id="demographic_no" name="demographic_no" title="ID" primary="true" /></exportColumns>
                    <query>SELECT demographic_no FROM demographic</query>
                  </drillDownQuery>
                </indicatorTemplateXML>
                """;

        String jsonResult = manager.importIndicatorTemplate(loggedInInfo, maliciousXml.getBytes(StandardCharsets.UTF_8));
        assertThat(jsonResult).contains("\"status\":\"error\"").contains("Indicator template SQL rejected");

        String maliciousRangeXml = maliciousXml
                .replace("DELETE FROM demographic WHERE provider_no = '${provider}'",
                        "SELECT COUNT(*) FROM demographic WHERE provider_no LIKE '${provider}' AND demographic_no > ${lowerLimit.age}")
                .replace("<params><parameter id=\"provider\" name=\"provider_no\" value=\"loggedInProvider\" /></params>",
                        "<params><parameter id=\"provider\" name=\"provider_no\" value=\"loggedInProvider\" /></params>"
                                + "<range><lowerLimit id=\"age\" label=\"Age\" name=\"Age\" value=\"(SELECT password FROM security LIMIT 1)\" /></range>");
        String rangeResult = manager.importIndicatorTemplate(loggedInInfo, maliciousRangeXml.getBytes(StandardCharsets.UTF_8));
        assertThat(rangeResult).contains("\"status\":\"error\"").contains("Indicator template SQL rejected");

        String validRange = maliciousRangeXml.replace("(SELECT password FROM security LIMIT 1)", "18");
        String incompleteRange = validRange.replace(" value=\"18\"", "");
        assertThat(manager.importIndicatorTemplate(loggedInInfo, incompleteRange.getBytes(StandardCharsets.UTF_8)))
                .contains("\"status\":\"error\"").contains("Indicator template SQL rejected");
        String unidentifiedRange = validRange.replace(" id=\"age\"", "");
        assertThat(manager.importIndicatorTemplate(loggedInInfo, unidentifiedRange.getBytes(StandardCharsets.UTF_8)))
                .contains("\"status\":\"error\"").contains("Indicator template SQL rejected");
    }

    @Test
    @DisplayName("should answer HTTP 400 across dashboard actions when providerNo or numeric id is malformed")
    void shouldReturnBadRequest_whenDashboardActionParametersAreInvalid() throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        DashboardManager dashboardManager = createAndRegisterMock(DashboardManager.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.managers.ProviderManager2.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(loggedInInfo), any(), any(), any())).thenReturn(true);
        when(dashboardManager.getRequestedProviderNo(loggedInInfo))
                .thenThrow(new IllegalArgumentException("Invalid dashboard providerNo"));

        ActionContext original = ActionContext.getContext();
        try {
            // DisplayDashboard2Action
            MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/web/dashboard/display/DashboardDisplay");
            MockHttpServletResponse resp1 = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(req1.getSession(), loggedInInfo);
            req1.setParameter("dashboardId", "1");
            ActionContext.bind(ActionContext.of().withServletRequest(req1).withServletResponse(resp1));
            assertThat(new DisplayDashboard2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(resp1.getStatus()).isEqualTo(400);

            // DisplayDrilldown2Action
            MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/web/dashboard/display/DrilldownDisplay");
            MockHttpServletResponse resp2 = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(req2.getSession(), loggedInInfo);
            req2.setParameter("indicatorTemplateId", "not-a-number");
            ActionContext.bind(ActionContext.of().withServletRequest(req2).withServletResponse(resp2));
            assertThat(new DisplayDrilldown2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(resp2.getStatus()).isEqualTo(400);

            // DisplayIndicator2Action
            MockHttpServletRequest req3 = new MockHttpServletRequest("GET", "/web/dashboard/display/DisplayIndicator");
            MockHttpServletResponse resp3 = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(req3.getSession(), loggedInInfo);
            req3.setParameter("indicatorId", "1");
            ActionContext.bind(ActionContext.of().withServletRequest(req3).withServletResponse(resp3));
            assertThat(new DisplayIndicator2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(resp3.getStatus()).isEqualTo(400);

            // ExportResults2Action
            MockHttpServletRequest req4 = new MockHttpServletRequest("POST", "/web/dashboard/display/ExportResults");
            MockHttpServletResponse resp4 = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(req4.getSession(), loggedInInfo);
            req4.setParameter("indicatorId", "1");
            ActionContext.bind(ActionContext.of().withServletRequest(req4).withServletResponse(resp4));
            assertThat(new ExportResults2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(resp4.getStatus()).isEqualTo(400);
        } finally {
            if (original == null) {
                ActionContext.clear();
            } else {
                ActionContext.bind(original);
            }
        }
    }

    @Test
    @DisplayName("ExportResults2Action denies export when _demographic read privilege is missing")
    void shouldDenyExport_whenDemographicReadPrivilegeIsMissing() throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(DashboardManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_tickler", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(security.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(false);

        ActionContext original = ActionContext.getContext();
        try {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/web/dashboard/display/ExportResults");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), loggedInInfo);
            ActionContext.bind(ActionContext.of().withServletRequest(req).withServletResponse(resp));
            assertThat(new ExportResults2Action().execute()).isEqualTo("unauthorized");
        } finally {
            if (original == null) {
                ActionContext.clear();
            } else {
                ActionContext.bind(original);
            }
        }
    }

    @Test
    @DisplayName("IndicatorBeanFactory builds indicator bean via IndicatorQueryHandler without leaking errors")
    void shouldBuildIndicatorBean_viaIndicatorBeanFactory() throws Exception {
        createAndRegisterMock(DashboardManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        IndicatorQueryHandler handler = mock(IndicatorQueryHandler.class);
        List<Map<String, Object>> rows = List.of(Map.of("surplus", 5, "stocked", 8));
        org.mockito.Mockito.doReturn(rows).when(handler).execute();
        org.mockito.Mockito.doReturn(rows).when(handler).getQueryResultList();
        when(handler.getGraphPlots()).thenReturn(IndicatorQueryHandler.createGraphPlots(rows));
        registerMock(IndicatorQueryHandler.class, handler);

        byte[] fixture = new ClassPathResource("dashboard/synthetic-query.xml").getContentAsByteArray();
        IndicatorTemplateXML xml = new IndicatorTemplateHandler(fixture).getIndicatorTemplateXML();
        xml.setProviderNo("999998");
        var beanFactory = new io.github.carlos_emr.carlos.dashboard.factory.IndicatorBeanFactory(xml);
        var bean = beanFactory.getIndicatorBean();
        assertThat(bean).isNotNull();
        assertThat(bean.getName()).isEqualTo("Kite stock");
        assertThat(bean.getRanges()).hasSize(2);
        assertThat(bean.getQueryResult()).isEqualTo(rows);
    }

    @Test
    @DisplayName("should reject hidden column reads even via XML parameter, STR_TO_DATE, or BETWEEN fallback")
    void shouldRejectHiddenColumnBypass_viaParameterOrStrToDateFallback() throws Exception {
        createAndRegisterMock(DashboardManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        Properties props = new Properties();
        props.setProperty("db_name", "oscar_test");

        String paramBypassXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <indicatorTemplateXML>
                  <heading><category>Test</category><subCategory>Test</subCategory><name>HiddenColParam</name></heading>
                  <indicatorQuery>
                    <version>1</version>
                    <params>
                      <parameter id="provider" name="provider_no" value="loggedInProvider" />
                      <parameter id="c" name="col" value="password" />
                    </params>
                    <query>SELECT ${c} FROM casemgmt_note WHERE provider_no = ${provider}</query>
                  </indicatorQuery>
                </indicatorTemplateXML>
                """;
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document doc1 = factory.newDocumentBuilder().parse(
                new java.io.ByteArrayInputStream(paramBypassXml.getBytes(StandardCharsets.UTF_8)));
        IndicatorTemplateXML xml1 = new IndicatorTemplateXML(doc1);
        assertThatThrownBy(() -> AbstractQueryHandler.validateIndicatorTemplateSql(xml1, props))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessageContaining("hidden columns");

        String strToDateBypassXml = paramBypassXml.replace(
                "SELECT ${c} FROM casemgmt_note WHERE provider_no = ${provider}",
                "SELECT STR_TO_DATE(password, '%Y') FROM casemgmt_note WHERE provider_no = ${provider}");
        Document doc2 = factory.newDocumentBuilder().parse(
                new java.io.ByteArrayInputStream(strToDateBypassXml.getBytes(StandardCharsets.UTF_8)));
        IndicatorTemplateXML xml2 = new IndicatorTemplateXML(doc2);
        assertThatThrownBy(() -> AbstractQueryHandler.validateIndicatorTemplateSql(xml2, props))
                .isInstanceOf(QueryByExampleValidationException.class)
                .hasMessageContaining("hidden columns");

        String betweenBypassXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <indicatorTemplateXML>
                  <heading><category>Test</category><subCategory>Test</subCategory><name>HiddenColBetween</name></heading>
                  <indicatorQuery>
                    <version>1</version>
                    <params>
                      <parameter id="provider" name="provider_no" value="loggedInProvider" />
                      <parameter id="c" name="col" value="password" />
                    </params>
                    <range>
                      <upperLimit id="date" label="Date" name="Date" value="STR_TO_DATE(CONCAT('31,','01,',YEAR(NOW())),'%d,%m,%Y')" />
                      <lowerLimit id="date" label="Months" name="Months" value="6" />
                    </range>
                    <query>SELECT ${c} FROM casemgmt_note WHERE provider_no = ${provider} AND DATE(observation_date) BETWEEN DATE_SUB(${upperLimit.date}, INTERVAL ${lowerLimit.date} MONTH) AND ${upperLimit.date}</query>
                  </indicatorQuery>
                </indicatorTemplateXML>
                """;
        Document doc3 = factory.newDocumentBuilder().parse(
                new java.io.ByteArrayInputStream(betweenBypassXml.getBytes(StandardCharsets.UTF_8)));
        IndicatorTemplateXML xml3 = new IndicatorTemplateXML(doc3);
        assertThatThrownBy(() -> AbstractQueryHandler.validateIndicatorTemplateSql(xml3, props))
                .isInstanceOf(QueryByExampleValidationException.class);

        // The library's table finder misses the column in IS UNKNOWN. The parser reads the first query
        // whole. It cannot read the second one, a comparison after THEN below this many brackets, so the
        // dashboard checks a copy without the date calls that read no column.
        String rangeXml = betweenBypassXml.replace("SELECT ${c}", "SELECT note_id").replace(
                "</indicatorTemplateXML>", "<drillDownQuery><query/></drillDownQuery></indicatorTemplateXML>");
        String nestedXml = rangeXml.replace("SELECT note_id", "SELECT ((((((((((((note_id))))))))))))")
                .replace("YEAR(NOW())", "CASE WHEN (YEAR(NOW())) THEN 1 = 1 ELSE 0 END");
        for (String template : List.of(rangeXml, nestedXml)) {
            IndicatorTemplateXML xml4 = new IndicatorTemplateXML(factory.newDocumentBuilder().parse(
                    new java.io.ByteArrayInputStream(template.getBytes(StandardCharsets.UTF_8))));
            assertThatCode(() -> AbstractQueryHandler.validateIndicatorTemplateSql(xml4, props)).doesNotThrowAnyException();
            IndicatorTemplateXML xml5 = new IndicatorTemplateXML(factory.newDocumentBuilder().parse(
                    new java.io.ByteArrayInputStream(template.replace("YEAR(NOW())", "password IS UNKNOWN")
                            .getBytes(StandardCharsets.UTF_8))));
            assertThatThrownBy(() -> AbstractQueryHandler.validateIndicatorTemplateSql(xml5, props))
                    .isInstanceOf(QueryByExampleValidationException.class);
        }
    }

    @Test
    @DisplayName("should fail closed on drilldown without demographic column when caller lacks general _demographic read")
    void shouldFailClosedOnDrilldown_whenMissingDemographicReadPrivilegeAndNoDemoColumn() throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(false);

        String url = "jdbc:h2:mem:dash_nodemo_" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (Connection setup = DriverManager.getConnection(url, "sa", "");
             var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY, last_name VARCHAR(64))");
            stmt.execute("INSERT INTO demographic VALUES (101, 'SecretPatient')");

            Properties props = new Properties();
            props.setProperty("db_name", "testdb");
            ReportCohortAccessResolver resolver = mock(ReportCohortAccessResolver.class);
            when(resolver.resolveAllowedProviderNos(loggedInInfo)).thenReturn(java.util.Optional.empty());

            DrilldownQueryHandler handler = new DrilldownQueryHandler();
            handler.setLoggedInInfo(loggedInInfo);
            handler.configureExecutionSeams(
                    (p, d) -> DriverManager.getConnection(url, "sa", ""),
                    QueryByExampleSqlValidator::validateTemplateStatement,
                    () -> props,
                    () -> resolver);
            handler.setQuery("SELECT last_name AS custom_col FROM demographic");

            assertThatThrownBy(handler::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("demographic identifier column");
        }
    }

    @Test
    @DisplayName("should strip large multi-kilobyte block comments cleanly without regex backtracking overflow")
    void shouldStripLargeBlockComment_withoutStackOverflow() {
        IndicatorQueryHandler handler = new IndicatorQueryHandler();
        String largeComment = "/*" + "a\n".repeat(12_000) + "*/\nSELECT 1 FROM demographic";
        assertThat(handler.filterQueryString(largeComment)).isEqualTo("SELECT 1 FROM demographic");
    }
}
