/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dashboard.display;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.admin.ExportResultsController;
import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.handler.AbstractQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExportQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.*;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.StringReader;
import java.sql.DriverManager;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;
import org.xml.sax.InputSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The drill-down behind the shared outcomes dashboard, and the export that is started from it. */
@Tag("unit")
class SharedDashboardProviderContextUnitTest extends CarlosUnitTestBase {
    private static final String LOGIN_PROVIDER = "999998";
    private static final String SELECTED_PROVIDER = "999991";
    private static final String DRILLDOWN_PAGE = "web/dashboard/display/DrilldownDisplay";

    private DashboardManagerImpl manager;
    private SecurityInfoManager security;
    private ProviderDao providerDao;
    private ProviderManager2 providers;
    private Provider heading;
    private LoggedInInfo actor;
    private final ExtendedModelMap model = new ExtendedModelMap();
    @BeforeEach void prepare() {
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn(LOGIN_PROVIDER);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(actor), anyString(), anyString(), isNull())).thenReturn(true);
        manager = spy(new DashboardManagerImpl());
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "cohortAccessResolver",
                new ReportCohortAccessResolver(
                        security,
                        mock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.SiteDao.class),
                        () -> false));
        providerDao = mock(ProviderDao.class);
        when(providerDao.providerExists(SELECTED_PROVIDER)).thenReturn(true);
        when(providerDao.providerExists(LOGIN_PROVIDER)).thenReturn(true);
        ReflectionTestUtils.setField(manager, "providerDao", providerDao);
        providers = mock(ProviderManager2.class);
        heading = mock(Provider.class);
        when(providers.getProvider(eq(actor), anyString())).thenReturn(heading);
        var indicator = new IndicatorTemplate();
        indicator.setId(17);
        doReturn(indicator).when(manager).findIndicatorOfMetricSet(eq(actor), eq("FAKE-metric"), anyString());
        doReturn(new DrilldownBean()).when(manager).getDrilldownData(eq(actor), eq(17), anyString(), anyString());
        registerMock(DashboardManager.class, manager);
        registerMock(SecurityInfoManager.class, security);
        registerMock(ProviderDao.class, providerDao);
        registerMock(ProviderManager2.class, providers);
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));
    }
    @AfterEach void leaveThePageRequest() { PageRequests.clear(); }
    private MockHttpServletRequest openRequest() {
        var request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        PageRequests.open(request, new MockHttpServletResponse());
        return request;
    }
    private String showShared(String provider, String label) {
        return newController(DashboardController.class).showDrilldownBySharedMetricSet("FAKE-metric", label, provider, actor, model);
    }

    private IndicatorTemplateXML template(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return new IndicatorTemplateXML(actor,
                factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml))));
    }

    private MockHttpServletRequest exportRequest(MockHttpServletRequest drilldown) {
        var request = new MockHttpServletRequest("POST", "/web/dashboard/display/ExportResults");
        request.setSession(drilldown.getSession());
        request.setParameter("indicatorId", "17");
        request.setParameter("dashboardProviderNo", (String) model.get("dashboardProviderNo"));
        request.setParameter("sharedMetricLabel", (String) model.get("sharedMetricLabel"));
        return request;
    }

    private MockHttpServletResponse export(MockHttpServletRequest request) throws Exception {
        var response = new MockHttpServletResponse();
        PageRequests.open(request, response);
        PageRequests.answer(newController(ExportResultsController.class), "export", security, request, response);
        return response;
    }

    static Stream<Arguments> scopes() {
        return Stream.of("all", "%", "loggedInProvider").flatMap(alias -> Stream.of(Arguments.of(alias, false), Arguments.of(alias, true)));
    }
    @ParameterizedTest @MethodSource("scopes")
    void shouldExportDisplayedProvider_fromSharedWholeMetricAndSlice(String alias, boolean slice) throws Exception {
        var request = openRequest();
        assertEquals(DRILLDOWN_PAGE, showShared(SELECTED_PROVIDER, slice ? "FAKE-slice" : null));
        var selected = (String) model.get("dashboardProviderNo");
        String xml = "<indicatorTemplateXML><heading/><indicatorQuery><params><parameter id='provider' name='Provider' value='" + alias + "'/></params></indicatorQuery><drillDownQuery><params><parameter id='provider' name='Provider' value='" + alias + "'/></params></drillDownQuery></indicatorTemplateXML>";
        var template = template(xml);
        template.setProviderNo(selected);
        if (slice) {
            doReturn("FAKE-selected-only\n").when(manager)
                    .exportDrilldownQueryResultsToCSV(actor, SELECTED_PROVIDER, 17, "FAKE-slice");
        } else {
            doReturn("FAKE-selected-only\n").when(manager)
                    .exportDrilldownQueryResultsToCSV(actor, SELECTED_PROVIDER, 17);
        }
        var response = export(exportRequest(request));
        assertAll(() -> assertEquals(SELECTED_PROVIDER, selected), () -> assertSame(heading, model.get("preferredProvider")), () -> assertArrayEquals(new String[]{SELECTED_PROVIDER}, template.getDrilldownParameters(null).get(0).getValue()), () -> assertEquals("FAKE-selected-only\n", response.getContentAsString()));
        verify(manager).getDrilldownData(actor, 17, SELECTED_PROVIDER, slice ? "FAKE-slice" : "null");
        verify(manager, never()).exportDrilldownQueryResultsToCSV(actor, 17);
    }

    @Test
    void shouldExportOnlyRowsForTheSelectedProviderAndMetricSlice() throws Exception {
        var drilldown = openRequest();
        assertEquals(DRILLDOWN_PAGE, showShared(SELECTED_PROVIDER, "FAKE-group-a"));

        var template = template("""
                <indicatorTemplateXML>
                  <heading><metricLabel>FAKE-group-a</metricLabel></heading>
                  <indicatorQuery/>
                  <drillDownQuery>
                    <params>
                      <parameter id="provider" name="Provider" value="all"/>
                      <parameter id="sharedMetricLabel" name="Metric label" value="unused"/>
                    </params>
                    <exportColumns><column id="fixture_row" name="fixture_row" title="Row"/></exportColumns>
                    <query>
                      SELECT fixture_row
                      FROM (
                        SELECT 'included' AS fixture_row, '999991' AS provider, 'FAKE-group-a' AS metric_label
                        UNION ALL SELECT 'wrong-slice', '999991', 'FAKE-group-b'
                        UNION ALL SELECT 'wrong-provider', '999992', 'FAKE-group-a'
                      ) AS fixtures
                      WHERE provider LIKE '${provider}' AND metric_label = '${sharedMetricLabel}'
                    </query>
                  </drillDownQuery>
                </indicatorTemplateXML>
                """);
        doReturn(template).when(manager).getIndicatorTemplateXML(actor, 17);

        String url = "jdbc:h2:mem:shared_dashboard_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        var handler = new ExportQueryHandler();
        // Wire H2 JDBC connection and standard SQL validator via package-private seam helper in handler
        Properties props = new Properties();
        props.setProperty("db_name", "testdb");
        try (var keepAlive = DriverManager.getConnection(url, "sa", "")) {
            Class<?> connProviderType = Class.forName(AbstractQueryHandler.class.getName() + "$ConnectionProvider");
            Class<?> validatorType = Class.forName(AbstractQueryHandler.class.getName() + "$StatementValidator");
            Object connProvider = java.lang.reflect.Proxy.newProxyInstance(
                    connProviderType.getClassLoader(), new Class<?>[]{connProviderType},
                    (proxy, method, args) -> DriverManager.getConnection(url, "sa", ""));
            Object stmtValidator = java.lang.reflect.Proxy.newProxyInstance(
                    validatorType.getClassLoader(), new Class<?>[]{validatorType},
                    (proxy, method, args) -> {
                        String rawSql = (String) args[0];
                        LegacyJdbcQuery.TrustedSql validated = QueryByExampleSqlValidator.validateTemplateStatement(rawSql, (Properties) args[1]);
                        return QueryByExampleSqlValidator.validateTemplateStatement(
                                validated.sql().replace(" AS 'Row'", " AS \"Row\""), (Properties) args[1]);
                    });
            var m = AbstractQueryHandler.class.getDeclaredMethod("configureExecutionSeams",
                    connProviderType, validatorType, java.util.function.Supplier.class, java.util.function.Supplier.class);
            m.setAccessible(true);
            m.invoke(handler, connProvider, stmtValidator,
                    (java.util.function.Supplier<Properties>) () -> props,
                    (java.util.function.Supplier<ReportCohortAccessResolver>) () -> new ReportCohortAccessResolver(
                            security,
                            mock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class),
                            mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                            mock(io.github.carlos_emr.carlos.commn.dao.SiteDao.class),
                            () -> false));
            handler.setSecurityInfoManager(security);
            registerMock(ExportQueryHandler.class, handler);
            @SuppressWarnings("unchecked")
            org.springframework.beans.factory.ObjectProvider<ExportQueryHandler> exportProvider =
                    mock(org.springframework.beans.factory.ObjectProvider.class);
            when(exportProvider.getObject()).thenReturn(handler);
            ReflectionTestUtils.setField(manager, "exportQueryHandlerProvider", exportProvider);

            var request = exportRequest(drilldown);
            assertEquals("Row\nincluded\n", export(request).getContentAsString());
            logActionMock.verify(() -> LogAction.addLogSynchronous(
                    eq(actor), eq(LogConst.EXPORT), eq("DashboardDrilldownCSV"), eq("17"), isNull(),
                    eq("indicatorId=17; providerScope=" + SELECTED_PROVIDER + "; rows=1")));

            request.setParameter("sharedMetricLabel", "FAKE-group-b");
            assertEquals(HttpStatus.FORBIDDEN,
                    assertThrows(ResponseStatusException.class, () -> export(request)).getStatusCode());
            assertEquals("Row\n", manager.exportDrilldownQueryResultsToCSV(actor, SELECTED_PROVIDER, 17));
            assertEquals("Row\n", manager.exportDrilldownQueryResultsToCSV(actor, 17));
        }
    }

    @Test
    void shouldRefuseTheSliceExportWithoutATemplateOrMetricLabel() {
        doReturn(null).when(manager).getIndicatorTemplateXML(actor, 17);
        assertNull(manager.exportDrilldownQueryResultsToCSV(actor, SELECTED_PROVIDER, 17, "FAKE-group-a"));
        doReturn(mock(IndicatorTemplateXML.class)).when(manager).getIndicatorTemplateXML(actor, 17);
        assertNull(manager.exportDrilldownQueryResultsToCSV(actor, SELECTED_PROVIDER, 17, null));
    }

    @Test void shouldRefuseSharedSelection_beforeQueryWhenSwitchPermissionIsMissing() {
        when(security.hasPrivilege(actor, "_dashboardChgUser", SecurityInfoManager.READ, null)).thenReturn(false);
        openRequest();
        assertThrows(SecurityException.class, () -> showShared(SELECTED_PROVIDER, null));
        verify(manager, never()).findIndicatorOfMetricSet(any(), any(), any());
    }
    @Test
    void shouldKeepOwnSharedSelectionOnReturnToDashboard_withoutSwitchPermission() throws Exception {
        when(security.hasPrivilege(actor, "_dashboardChgUser", SecurityInfoManager.READ, null)).thenReturn(false);
        when(actor.getLoggedInProvider()).thenReturn(heading);
        openRequest();
        assertEquals(DRILLDOWN_PAGE, showShared(LOGIN_PROVIDER, null));
        assertEquals(LOGIN_PROVIDER, model.get("dashboardProviderNo"));

        openRequest();
        doAnswer(invocation -> {
            assertEquals(LOGIN_PROVIDER, manager.getRequestedProviderNo(actor));
            return new DashboardBean();
        }).when(manager).getDashboard(actor, 0);

        var dashboard = new ExtendedModelMap();
        assertEquals("web/dashboard/display/DashboardDisplay", newController(DashboardController.class)
                .show(0, (String) model.get("dashboardProviderNo"), actor, dashboard));
        assertEquals(LOGIN_PROVIDER, dashboard.get("dashboardProviderNo"));
        assertSame(heading, dashboard.get("preferredProvider"));
        verify(providers, never()).getProviders(any(), anyBoolean());
    }
    @Test
    void shouldAnswer404_forAMetricSetThatNoIndicatorHas() {
        doReturn(null).when(manager).findIndicatorOfMetricSet(actor, "FAKE-metric", "null");
        openRequest();
        var refusal = assertThrows(ResponseStatusException.class, () -> showShared(SELECTED_PROVIDER, null));
        assertEquals(HttpStatus.NOT_FOUND, refusal.getStatusCode());
        verify(manager, never()).getDrilldownData(any(), anyInt(), anyString(), anyString());
    }
    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {" ", "777777", "999991' OR 1=1", "%"})
    void shouldRefuseMissingSharedProvider_withoutAnExportModel(String selected) {
        when(security.hasPrivilege(actor, "_site_access_privacy", SecurityInfoManager.READ, null)).thenReturn(false);
        when(providers.getProvider(actor, "%")).thenReturn(null);
        openRequest();
        var refusal = assertThrows(ResponseStatusException.class, () -> showShared(selected, null));
        assertEquals(HttpStatus.BAD_REQUEST, refusal.getStatusCode());
        assertNull(model.get("dashboardProviderNo"));
        verify(manager, never()).getDrilldownData(any(), anyInt(), anyString(), anyString());
    }
}
