/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Privilege, method and route contract for the {@link ViewChartSpaceAction} gate.
 *
 * <p>The mapping assertion also guards that the {@code encounter/chartspace} view stays
 * behind {@code /WEB-INF/} so it cannot be reached as a public JSP.</p>
 *
 * @since 2026-10-08
 */
@DisplayName("ViewChartSpaceAction gate tests")
@Tag("integration")
@Tag("chartspace")
class ViewChartSpaceActionIntegrationTest extends CarlosWebTestBase {

    /**
     * Resolved against Maven's {@code basedir} (set by Surefire) so the test does not depend on
     * the JVM working directory. The Struts XML lives under webapp resources, not on the test
     * classpath, so a classpath lookup is not available.
     */
    static final String ENCOUNTER_CONFIG = java.nio.file.Path.of(System.getProperty("basedir", "."),
            "src", "main", "webapp", "WEB-INF", "classes", "struts-encounter.xml").toString();

    private final AnnotationConfigApplicationContext beans = new AnnotationConfigApplicationContext();

    @AfterEach
    void closeBeans() {
        beans.close();
    }

    private ViewChartSpaceAction chartAction() {
        return beans.getBean(ViewChartSpaceAction.SPRING_BEAN_NAME, ViewChartSpaceAction.class);
    }

    @Test
    void shouldResolveAllChartSpaceRoutes_byTheirSpringBeanName() throws Exception {
        Document config = parseStrutsConfig(ENCOUNTER_CONFIG);
        var routes = java.util.Map.of(
                "", ViewChartSpaceAction.class,
                "/template", ViewChartSpaceTemplateAction.class,
                "/block", ChartSpaceBlockAction.class,
                "/layout", ChartSpaceLayoutAction.class,
                "/photo", ChartSpacePhotoAction.class,
                "/noteSearch", ChartSpaceNoteSearchAction.class,
                "/widgetOptions", ChartSpaceWidgetOptionsAction.class);
        routes.forEach((suffix, type) -> {
            Element action = findAction(config, "encounter/chartspace" + suffix);
            assertThat(action).as("mapped route %s", suffix).isNotNull();
            String name = action.getAttribute("class");
            assertThat(beans.getBean(name)).isInstanceOf(type).isNotSameAs(beans.getBean(name));
        });
    }

    private CaseManagementManager caseManagementManager;
    private DemographicManager demographicManager;

    /** The provider's programs, as EctProgram finds them through the web application context. */
    private EctProgramManager programs;

    @BeforeEach
    void setUpGate() {
        // Deny-all default so each allow-test must grant the specific privilege it relies on.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
        mockRequest.setMethod("GET");
        // Record access and program domain are allowed by default; _eChart r stays per-test.
        caseManagementManager = mock(CaseManagementManager.class);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        allowPrivilege("_demographic", "r");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), any())).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        // Use the same named prototype actions and constructor injection as struts-encounter.xml.
        beans.registerBean(ChartSpaceRequestValidator.class, () -> new ChartSpaceRequestValidator(mockSecurityInfoManager, caseManagementManager));
        beans.registerBean(SecurityInfoManager.class, () -> mockSecurityInfoManager);
        demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographicWithExt(any(LoggedInInfo.class), anyInt()))
                .thenReturn(new Demographic(2, "FAKE-Given", "FAKE-Family"));
        beans.registerBean(DemographicManager.class, () -> demographicManager);
        ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.resolve(anyString())).thenReturn(new ChartSpaceLayoutService.Resolved(
                ChartSpacePreset.DEFAULT.layout(), ChartSpaceLayoutService.Source.BUILT_IN, false));
        when(layouts.versions(anyString())).thenReturn(new ChartSpaceLayoutService.Versions("", ""));
        beans.registerBean(ChartSpaceLayoutService.class, () -> layouts);
        EchartDisplayPreferenceResolver displayPreferences = mock(EchartDisplayPreferenceResolver.class);
        when(displayPreferences.resolve(anyString())).thenReturn(EchartDisplayPreferences.fromStoredValues(java.util.Map.of()));
        beans.registerBean(EchartDisplayPreferenceResolver.class, () -> displayPreferences);
        ChartSpaceHeaderViewModelAssembler headerValues = mock(ChartSpaceHeaderViewModelAssembler.class);
        when(headerValues.assemble(any(), any(), any(), any(), any())).thenReturn(java.util.Map.of());
        beans.registerBean(ChartSpaceHeaderViewModelAssembler.class, () -> headerValues);
        beans.registerBean(ChartSpaceLayoutValidator.class, ChartSpaceTestBlocks::validator);
        beans.register(ChartSpaceViewModelAssembler.class, ViewChartSpaceAction.class,
                ViewChartSpaceTemplateAction.class, ChartSpaceLayoutAction.class);
        beans.registerBean(ChartSpaceBlockResolver.class, () -> mock(ChartSpaceBlockResolver.class));
        beans.registerBean(ChartSpaceWidgetResolver.class, () -> mock(ChartSpaceWidgetResolver.class));
        beans.registerBean(ChartSpacePhotoPersister.class, () -> mock(ChartSpacePhotoPersister.class));
        beans.registerBean(ChartSpaceNoteSearchLoader.class, () -> mock(ChartSpaceNoteSearchLoader.class));
        beans.registerBean(MeasurementReadingLoader.class, () -> mock(MeasurementReadingLoader.class));
        beans.registerBean(LinksWidgetType.class, () -> mock(LinksWidgetType.class));
        beans.register(ChartSpaceBlockAction.class, ChartSpacePhotoAction.class,
                ChartSpaceNoteSearchAction.class, ChartSpaceWidgetOptionsAction.class);
        beans.refresh();
        // The window's chart program is chosen as the legacy chart chooses it (EctProgram reads the
        // program manager from the web application context): this provider has one program, 7.
        programs = mock(EctProgramManager.class);
        when(programs.getProgramBeans(anyString(), any())).thenReturn(List.of(new LabelValueBean("FAKE program", "7")));
        when(programs.getDefaultProgramId(anyString())).thenReturn(7);
        StaticWebApplicationContext web = new StaticWebApplicationContext();
        web.getBeanFactory().registerSingleton("ectProgramManager", programs);
        web.refresh();
        mockRequest.getSession().getServletContext()
                .setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);
    }

    @Test
    @DisplayName("should return success when _eChart r is granted")
    void shouldAllow_whenEChartReadGranted() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");

        assertThat(executeAction(chartAction())).isEqualTo(ActionSupport.SUCCESS);
        verifySecurityCheck("_eChart", "r");
        assertThat(page().patientName()).isEqualTo("FAKE-Family, FAKE-Given");
    }

    @Test
    @DisplayName("should issue the window's chart context, which the notes frame and the legacy link carry")
    void shouldIssueChartContext_forThisWindow() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");

        assertThat(executeAction(chartAction())).isEqualTo(ActionSupport.SUCCESS);

        Object context = page().chart().context();
        assertThat(context).isInstanceOf(String.class);
        assertThat((String) context).matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]{43}");
        assertThat(page().chart().notesUrl()).contains("&chartContext=" + context);
        assertThat(page().chart().legacyUrl()).contains("&chartContext=" + context);
    }

    private String executeWithPrograms(boolean enabled) throws Exception {
        CarlosProperties settings = spy(CarlosProperties.getInstance());
        doReturn(enabled).when(settings).isProgramsEnabled();
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            return executeAction(chartAction());
        }
    }

    @Test
    @DisplayName("should use program zero without consulting the provider when Programs is disabled")
    void shouldIgnoreProgramSelection_whenProgramsDisabled() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("programId", "99");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(false)).isEqualTo(ActionSupport.SUCCESS);
        assertThat(ChartProgramContext.resolve(mockRequest)).isEqualTo("0");
        verifyNoInteractions(programs);
    }

    @Test
    @DisplayName("should keep the schedule provider's default program for a chart opened from their schedule")
    void shouldUseScheduleProvidersDefault_whenOpenedFromTheirSchedule() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("providerNo", "999997");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(true)).isEqualTo(ActionSupport.SUCCESS);
        assertThat(page().chart().context()).isNotNull();
        org.mockito.Mockito.verify(programs).getDefaultProgramId("999997");
    }

    @Test
    @DisplayName("should fall back to the caller's default program when the schedule provider is malformed")
    void shouldUseCallersDefault_whenScheduleProviderIsMalformed() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("providerNo", "FAKE provider");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(true)).isEqualTo(ActionSupport.SUCCESS);
        org.mockito.Mockito.verify(programs).getDefaultProgramId("999998");
        org.mockito.Mockito.verify(programs, org.mockito.Mockito.never()).getDefaultProgramId("FAKE provider");
    }

    @Test
    @DisplayName("should refuse the page when the program asked for is not one of the provider's")
    void shouldRefuse_whenProgramIsNotTheProviders() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("programId", "99");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(true)).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(page()).isNull();
    }

    @Test
    @DisplayName("should return 404 when the patient does not exist")
    void shouldReturn404_whenPatientMissing() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");
        when(demographicManager.getDemographicWithExt(any(LoggedInInfo.class), anyInt())).thenReturn(null);

        assertThat(executeAction(chartAction())).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    @DisplayName("should deny when _eChart r is missing")
    void shouldDeny_whenEChartReadMissing() {
        addRequestParameter("demographicNo", "2");

        assertThatThrownBy(() -> executeAction(chartAction()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eChart");
    }

    @Test
    @DisplayName("should deny when only an unrelated privilege is granted")
    void shouldDeny_whenOnlyUnrelatedPrivilegeGranted() {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_allergy", "r");

        assertThatThrownBy(() -> executeAction(chartAction()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eChart");
    }

    @Test
    @DisplayName("should throw SecurityException when session has no LoggedInInfo")
    void shouldDeny_whenSessionEmpty() {
        addRequestParameter("demographicNo", "2");
        setSessionAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", null);

        assertThatThrownBy(() -> executeAction(chartAction()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing session");
    }

    @Test
    @DisplayName("should return 405 on POST")
    void shouldReturn405_onPost() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");
        mockRequest.setMethod("POST");

        assertThat(executeAction(chartAction())).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    @DisplayName("should map encounter/chartspace to the WEB-INF JSP")
    void shouldMapRoute_toWebInfJsp() throws Exception {
        Element action = findAction(parseStrutsConfig(ENCOUNTER_CONFIG), "encounter/chartspace");

        assertThat(action).as("encounter/chartspace action mapping").isNotNull();
        assertThat(action.getAttribute("class")).isEqualTo(ViewChartSpaceAction.SPRING_BEAN_NAME);
        NodeList results = action.getElementsByTagName("result");
        String success = null;
        for (int i = 0; i < results.getLength(); i++) {
            Element result = (Element) results.item(i);
            if (ActionSupport.SUCCESS.equals(result.getAttribute("name"))) {
                success = result.getTextContent().trim();
            }
        }
        assertThat(success).isEqualTo("/WEB-INF/jsp/chartspace/chartSpace.jsp");
    }

    /**
     * Parses a Struts config without resolving the DTD or external entities.
     * Package-private so other chartspace config tests can reuse it.
     */
    static Document parseStrutsConfig(String configPath) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setValidating(false);
        dbf.setNamespaceAware(false);
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        dbf.setXIncludeAware(false);
        dbf.setExpandEntityReferences(false);
        DocumentBuilder db = dbf.newDocumentBuilder();
        db.setEntityResolver((publicId, systemId) -> new InputSource(new java.io.StringReader("")));
        try (InputStream in = new FileInputStream(configPath)) {
            return db.parse(in);
        }
    }

    /** Returns the {@code <action>} element with the given name, or null. */
    static Element findAction(Document doc, String name) {
        NodeList actions = doc.getElementsByTagName("action");
        for (int i = 0; i < actions.getLength(); i++) {
            Element e = (Element) actions.item(i);
            if (name.equals(e.getAttribute("name"))) {
                return e;
            }
        }
        return null;
    }

    private ChartSpaceViewModel page() {
        return (ChartSpaceViewModel) mockRequest.getAttribute(ChartSpaceViewModel.ATTRIBUTE);
    }
}
