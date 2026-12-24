/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dashboard.display;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.admin.ExportResults2Action;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.DashboardManagerImpl;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.xml.sax.InputSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class DashboardTemplateProviderDefaultUnitTest extends CarlosUnitTestBase {
    private static final String ACTOR = "991101";
    private static final String SELECTED = "991102";
    private static final String OTHER_PROVIDER = "991103";

    private DashboardManager dashboard;
    private ProviderManager2 providers;
    private SecurityInfoManager security;
    private LoggedInInfo actor;
    private Provider heading;
    private MockHttpServletRequest request;
    private ActionContext originalContext;

    @BeforeEach void prepare() {
        originalContext = ActionContext.getContext();
        dashboard = mock(DashboardManager.class);
        providers = mock(ProviderManager2.class);
        security = mock(SecurityInfoManager.class);
        actor = mock(LoggedInInfo.class);
        heading = mock(Provider.class);
        when(actor.getLoggedInProvider()).thenReturn(heading);
        when(actor.getLoggedInProviderNo()).thenReturn(ACTOR);
        when(heading.getProviderNo()).thenReturn(ACTOR);
        when(security.hasPrivilege(eq(actor), anyString(), anyString(), isNull())).thenReturn(true);
        registerMock(DashboardManager.class, dashboard);
        registerMock(ProviderManager2.class, providers);
        registerMock(SecurityInfoManager.class, security);
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));
        request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
    }

    @AfterEach void restoreContext() {
        if (originalContext == null) ActionContext.clear();
        else ActionContext.bind(originalContext);
    }
    static Stream<Arguments> scopes() {
        return Stream.of("all", "%", "loggedInProvider").flatMap(alias ->
            Stream.of(Arguments.of(alias, null), Arguments.of(alias, SELECTED)));
    }
    private void assertTemplateScope(String alias, String selection) throws Exception {
        assertSame(selection, request.getAttribute("dashboardProviderNo"));
        assertNotNull(request.getAttribute("preferredProvider"));
        String xml = "<indicatorTemplateXML><heading/><indicatorQuery><params>"
            + "<parameter id='provider' name='Provider' value='" + alias + "'/></params></indicatorQuery>"
            + "<drillDownQuery><params><parameter id='provider' name='Provider' value='" + alias
            + "'/></params></drillDownQuery></indicatorTemplateXML>";
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var template = new IndicatorTemplateXML(actor,
            factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml))));
        template.setProviderNo((String) request.getAttribute("dashboardProviderNo"));
        String expected = selection != null ? selection : "loggedInProvider".equals(alias) ? ACTOR : "%";
        assertArrayEquals(new String[]{expected}, template.getIndicatorParameters().get(0).getValue());
        assertArrayEquals(new String[]{expected}, template.getDrilldownParameters(null).get(0).getValue());
    }
    @ParameterizedTest @MethodSource("scopes")
    void shouldKeepTemplateDefaultUnlessExplicitlySelected_onDashboard(String alias, String selection) throws Exception {
        when(dashboard.getRequestedProviderNo(actor)).thenReturn(selection);
        when(providers.getProvider(actor, selection)).thenReturn(heading);
        DisplayDashboard2Action action;
        try (var servlet = mockStatic(ServletActionContext.class)) { action = new DisplayDashboard2Action(); }
        action.request = request;
        assertEquals("success", action.execute());
        assertTemplateScope(alias, selection);
    }
    @ParameterizedTest @MethodSource("scopes")
    void shouldKeepTemplateDefaultUnlessExplicitlySelected_onDrilldown(String alias, String selection) throws Exception {
        when(dashboard.getRequestedProviderNo(actor)).thenReturn(selection);
        when(providers.getProvider(actor, selection)).thenReturn(heading);
        when(dashboard.getDrilldownData(actor, 0, "null")).thenReturn(new DrilldownBean());
        when(dashboard.getDrilldownData(actor, 0, selection, "null")).thenReturn(new DrilldownBean());
        DisplayDrilldown2Action action;
        try (var servlet = mockStatic(ServletActionContext.class)) { action = new DisplayDrilldown2Action(); }
        action.request = request;
        assertEquals("success", action.execute());
        assertTemplateScope(alias, selection);
        if (selection == null) verify(dashboard).getDrilldownData(actor, 0, "null");
        else verify(dashboard).getDrilldownData(actor, 0, selection, "null");
    }

    @Test
    void shouldNameTheReportLimit_whenTheDrilldownQueryIsStoppedByIt() throws Exception {
        when(dashboard.getRequestedProviderNo(actor)).thenReturn(null);
        when(dashboard.getDrilldownData(actor, 0, "null")).thenThrow(new RuntimeException(
                "Dashboard query exceeded its configured_report.max_rows limit",
                new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.ROWS, 10_000)));
        var response = new MockHttpServletResponse();
        DisplayDrilldown2Action action;
        try (var servlet = mockStatic(ServletActionContext.class)) { action = new DisplayDrilldown2Action(); }
        action.request = request;
        action.response = response;

        // A clinic with more charts than the row limit used to get a bare error page from the
        // clinic-wide drilldowns; the error page now names the limit and the setting to raise.
        assertEquals("none", action.execute());
        assertEquals(500, response.getStatus());
        assertEquals(ConfiguredReportQuery.Limit.ROWS.messageKey(), request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE));
        assertEquals(10_000, request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE));
        assertEquals("configured_report.max_rows", request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE));
        assertNull(request.getAttribute("drilldown"));
    }

    @Test
    void shouldPropagateOtherDrilldownFailures_toTheErrorMapping() {
        when(dashboard.getRequestedProviderNo(actor)).thenReturn(null);
        when(dashboard.getDrilldownData(actor, 0, "null")).thenThrow(new IllegalStateException("FAKE-broken"));
        var response = new MockHttpServletResponse();
        DisplayDrilldown2Action action;
        try (var servlet = mockStatic(ServletActionContext.class)) { action = new DisplayDrilldown2Action(); }
        action.request = request;
        action.response = response;

        assertThrows(IllegalStateException.class, action::execute);
        assertNull(request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE));
    }

    @Test
    void shouldPropagateTheErrorPagesFailure_whenTheLimitNoticeCannotBeSent() throws Exception {
        when(dashboard.getRequestedProviderNo(actor)).thenReturn(null);
        when(dashboard.getDrilldownData(actor, 0, "null")).thenThrow(new RuntimeException(
                "Dashboard query exceeded its time limit",
                new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30)));
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        doThrow(new java.io.IOException("FAKE-connection-closed")).when(response).sendError(anyInt(), anyString());
        DisplayDrilldown2Action action;
        try (var servlet = mockStatic(ServletActionContext.class)) { action = new DisplayDrilldown2Action(); }
        action.request = request;
        action.response = response;

        // The notice is published before the error page is asked for; a client that has gone
        // away fails the request instead of answering with a page that never reached anyone.
        var failure = assertThrows(java.io.UncheckedIOException.class, action::execute);
        assertEquals("FAKE-connection-closed", failure.getCause().getMessage());
        assertEquals(ConfiguredReportQuery.Limit.TIME.messageKey(), request.getAttribute(ReportLimitNotice.KEY_ATTRIBUTE));
        assertNull(request.getAttribute("drilldown"));
    }

    @Test
    void shouldNameTheReportLimit_whenASharedDrilldownQueryIsStoppedByIt() throws Exception {
        var manager = prepareSharedDrilldown(SELECTED, true);
        var response = new MockHttpServletResponse();
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        var template = mock(IndicatorTemplate.class);
        when(template.getId()).thenReturn(19);
        try (var fixture = getClass().getResourceAsStream("/indicatorXMLTemplates/influenza_test.xml")) {
            assertNotNull(fixture);
            when(template.getTemplate()).thenReturn(new String(fixture.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("</heading>", "<shared>true</shared><sharedMetricSetName>FAKE-shared</sharedMetricSetName></heading>"));
        }
        doReturn(List.of(template)).when(manager).getIndicatorLibrary(actor, true);
        doThrow(new RuntimeException("Dashboard query exceeded its configured_report.max_rows limit",
                new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.ROWS, 10_000)))
                .when(manager).getDrilldownData(actor, 19, SELECTED, "null");

        assertEquals("none", new DisplayDrilldown2Action().execute());
        assertEquals(500, response.getStatus());
        assertEquals("configured_report.max_rows", request.getAttribute(ReportLimitNotice.SETTING_ATTRIBUTE));
        assertEquals(10_000, request.getAttribute(ReportLimitNotice.VALUE_ATTRIBUTE));
        assertNull(request.getAttribute("drilldown"));
    }

    private DashboardManagerImpl prepareSharedDrilldown(String provider, boolean exists) {
        var manager = spy(new DashboardManagerImpl());
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        registerMock(DashboardManager.class, manager);
        var providerDao = mock(ProviderDao.class);
        when(providerDao.providerExists(provider)).thenReturn(exists);
        registerMock(ProviderDao.class, providerDao);
        request.setParameter("method", "getDrilldownBySharedMetricSetName");
        request.setParameter("sharedMetricSetName", "FAKE-shared");
        if (provider != null) request.setParameter("providerNo", provider);
        ActionContext.of().withServletRequest(request).bind();
        return manager;
    }

    @Test
    void shouldKeepSharedProvider_whenDrilldownIsExported() throws Exception {
        String selectedProvider = SELECTED;
        var manager = prepareSharedDrilldown(selectedProvider, true);
        request.setParameter("dashboardProviderNo", OTHER_PROVIDER);
        var template = mock(IndicatorTemplate.class);
        when(template.getId()).thenReturn(19);
        try (var fixture = getClass().getResourceAsStream("/indicatorXMLTemplates/influenza_test.xml")) {
            assertNotNull(fixture);
            String xml = new String(fixture.readAllBytes(), StandardCharsets.UTF_8).replace("</heading>",
                    "<shared>true</shared><sharedMetricSetName>FAKE-shared</sharedMetricSetName></heading>");
            when(template.getTemplate()).thenReturn(xml);
        }
        doReturn(List.of(template)).when(manager).getIndicatorLibrary(actor, true);
        doReturn(new DrilldownBean()).when(manager).getDrilldownData(actor, 19, selectedProvider, "null");
        String csv = "Patient Id\n123\n";
        doReturn(csv).when(manager).exportDrilldownQueryResultsToCSV(actor, selectedProvider, 19);

        assertEquals("success", new DisplayDrilldown2Action().execute());
        assertEquals(selectedProvider, request.getAttribute("dashboardProviderNo"));
        verify(manager).getDrilldownData(actor, 19, selectedProvider, "null");

        var export = new MockHttpServletRequest("POST", "/web/dashboard/display/ExportResults");
        export.setSession(request.getSession());
        export.setParameter("indicatorId", "19");
        export.setParameter("dashboardProviderNo", (String) request.getAttribute("dashboardProviderNo"));
        var response = new MockHttpServletResponse();
        ActionContext.of().withServletRequest(export).withServletResponse(response).bind();
        assertEquals("none", new ExportResults2Action().execute());
        assertEquals(csv, response.getContentAsString());
        verify(manager).exportDrilldownQueryResultsToCSV(actor, selectedProvider, 19);
        verify(manager, never()).exportDrilldownQueryResultsToCSV(actor, 19);
    }

    @Test
    void shouldRefuseSharedProvider_beforeFetchingRowsWithoutSwitchPermission() {
        var manager = prepareSharedDrilldown(OTHER_PROVIDER, true);
        when(security.hasPrivilege(actor, "_dashboardChgUser", SecurityInfoManager.READ, null)).thenReturn(false);

        assertThrows(SecurityException.class, () -> new DisplayDrilldown2Action().execute());
        verify(manager, never()).getIndicatorLibrary(any(), anyBoolean());
        assertNull(request.getAttribute("dashboardProviderNo"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "991104")
    void shouldRejectSharedDrilldown_whenProviderIsMissingOrUnknown(String provider) {
        var manager = prepareSharedDrilldown(provider, false);

        assertEquals("error", new DisplayDrilldown2Action().execute());
        verify(manager, never()).getIndicatorLibrary(any(), anyBoolean());
        assertNull(request.getAttribute("dashboardProviderNo"));
    }
}
