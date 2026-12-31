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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.StaticWebApplicationContext;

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
 * Privilege, method and route contract for the {@link ViewChartSpaceController} gate.
 *
 * <p>The mapping assertion also guards that the {@code encounter/chartspace} view stays
 * behind {@code /WEB-INF/} so it cannot be reached as a public JSP.</p>
 *
 * @since 2026-10-08
 */
@DisplayName("ViewChartSpaceController gate tests")
@Tag("integration")
@Tag("chartspace")
class ViewChartSpaceControllerIntegrationTest extends CarlosWebTestBase {

    private final AnnotationConfigApplicationContext beans = new AnnotationConfigApplicationContext();

    @AfterEach
    void closeBeans() {
        beans.close();
    }

    private ViewChartSpaceController chartAction() {
        return beans.getBean(ViewChartSpaceController.class);
    }

    @Test
    void shouldAnswerEachChartSpaceRoute_withAControllerOfItsOwn() {
        var routes = java.util.Map.of(
                "", ViewChartSpaceController.class,
                "/template", ViewChartSpaceTemplateController.class,
                "/block", ChartSpaceBlockController.class,
                "/layoutSave", ChartSpaceLayoutController.class,
                "/photo", ChartSpacePhotoController.class,
                "/noteSearch", ChartSpaceNoteSearchController.class,
                "/widgetOptions", ChartSpaceWidgetOptionsController.class);
        routes.forEach((suffix, type) -> {
            assertThat(PageRoutes.of("/encounter/chartspace" + suffix).controllerType())
                    .as("controller of %s", suffix).isEqualTo(type);
            if (type != ChartSpaceLayoutController.class) {
                // These hold the values of their request, so every request needs a new one.
                assertThat(beans.getBean(type)).as("bean of %s", suffix).isNotSameAs(beans.getBean(type));
            }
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
        // One controller per request and constructor injection, as in the application.
        beans.registerBean(ChartSpaceRequestValidator.class, () -> new ChartSpaceRequestValidator(mockSecurityInfoManager, caseManagementManager));
        beans.registerBean(SecurityInfoManager.class, () -> mockSecurityInfoManager);
        demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographicWithExt(any(LoggedInInfo.class), anyInt()))
                .thenReturn(new Demographic(2, "FAKE-Given", "FAKE-Family"));
        beans.registerBean(DemographicManager.class, () -> demographicManager);
        ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.resolve(anyString())).thenReturn(new ChartSpaceLayoutService.Resolved(
                ChartSpacePreset.DEFAULT.layout(), ChartSpaceLayoutService.Source.BUILT_IN, false));
        beans.registerBean(ChartSpaceLayoutService.class, () -> layouts);
        EchartDisplayPreferenceResolver displayPreferences = mock(EchartDisplayPreferenceResolver.class);
        when(displayPreferences.resolve(anyString())).thenReturn(EchartDisplayPreferences.fromStoredValues(java.util.Map.of()));
        beans.registerBean(EchartDisplayPreferenceResolver.class, () -> displayPreferences);
        ChartSpaceHeaderViewModelAssembler headerValues = mock(ChartSpaceHeaderViewModelAssembler.class);
        when(headerValues.assemble(any(), any(), any(), any(), any())).thenReturn(java.util.Map.of());
        beans.registerBean(ChartSpaceHeaderViewModelAssembler.class, () -> headerValues);
        beans.registerBean(ChartSpaceLayoutValidator.class, ChartSpaceTestBlocks::validator);
        beans.register(ChartSpaceViewModelAssembler.class, ViewChartSpaceController.class,
                ViewChartSpaceTemplateController.class, ChartSpaceLayoutController.class);
        beans.registerBean(ChartSpaceBlockResolver.class, () -> mock(ChartSpaceBlockResolver.class));
        beans.registerBean(ChartSpaceAddActions.class, () -> mock(ChartSpaceAddActions.class));
        beans.registerBean(ChartSpaceWidgetResolver.class, () -> mock(ChartSpaceWidgetResolver.class));
        beans.registerBean(ChartSpaceRoleChecks.class, () -> ChartSpaceRoleChecks.legacy(mockSecurityInfoManager));
        beans.registerBean(ChartSpacePhotoPersister.class, () -> mock(ChartSpacePhotoPersister.class));
        beans.registerBean(ChartSpaceNoteSearchLoader.class, () -> mock(ChartSpaceNoteSearchLoader.class));
        beans.registerBean(MeasurementReadingLoader.class, () -> mock(MeasurementReadingLoader.class));
        beans.registerBean(LinksWidgetType.class, () -> mock(LinksWidgetType.class));
        beans.register(ChartSpaceBlockController.class, ChartSpacePhotoController.class,
                ChartSpaceNoteSearchController.class, ChartSpaceWidgetOptionsController.class);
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

        assertThat(executeAction(chartAction())).isEqualTo(PageSupport.SUCCESS);
        verifySecurityCheck("_eChart", "r");
        assertThat(page().patientName()).isEqualTo("FAKE-Family, FAKE-Given");
    }

    @Test
    @DisplayName("should issue the window's chart context, which the notes frame and the legacy link carry")
    void shouldIssueChartContext_forThisWindow() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");

        assertThat(executeAction(chartAction())).isEqualTo(PageSupport.SUCCESS);

        Object context = page().chart().context();
        assertThat(context).isInstanceOf(String.class);
        assertThat((String) context).matches("[0-9]+_[0-9]*_[0-9a-f]{32}_[0-9a-f]{64}");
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

        assertThat(executeWithPrograms(false)).isEqualTo(PageSupport.SUCCESS);
        assertThat(ChartProgramContext.resolve(mockRequest)).isEqualTo("0");
        verifyNoInteractions(programs);
    }

    @Test
    @DisplayName("should keep the schedule provider's default program for a chart opened from their schedule")
    void shouldUseScheduleProvidersDefault_whenOpenedFromTheirSchedule() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("providerNo", "999997");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(true)).isEqualTo(PageSupport.SUCCESS);
        assertThat(page().chart().context()).isNotNull();
        org.mockito.Mockito.verify(programs).getDefaultProgramId("999997");
    }

    @Test
    @DisplayName("should fall back to the caller's default program when the schedule provider is malformed")
    void shouldUseCallersDefault_whenScheduleProviderIsMalformed() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("providerNo", "FAKE provider");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(true)).isEqualTo(PageSupport.SUCCESS);
        org.mockito.Mockito.verify(programs).getDefaultProgramId("999998");
        org.mockito.Mockito.verify(programs, org.mockito.Mockito.never()).getDefaultProgramId("FAKE provider");
    }

    @Test
    @DisplayName("should refuse the page when the program asked for is not one of the provider's")
    void shouldRefuse_whenProgramIsNotTheProviders() throws Exception {
        addRequestParameter("demographicNo", "2");
        addRequestParameter("programId", "99");
        allowPrivilege("_eChart", "r");

        assertThat(executeWithPrograms(true)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(page()).isNull();
    }

    @Test
    @DisplayName("should return 404 when the patient does not exist")
    void shouldReturn404_whenPatientMissing() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");
        when(demographicManager.getDemographicWithExt(any(LoggedInInfo.class), anyInt())).thenReturn(null);

        assertThat(executeAction(chartAction())).isEqualTo(PageSupport.NONE);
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
                .hasMessage("this address needs a signed-in user");
    }

    @Test
    @DisplayName("should return 405 on POST")
    void shouldReturn405_onPost() throws Exception {
        addRequestParameter("demographicNo", "2");
        allowPrivilege("_eChart", "r");
        mockRequest.setMethod("POST");

        assertThat(executeAction(chartAction())).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    @DisplayName("should map encounter/chartspace to the WEB-INF JSP")
    void shouldMapRoute_toWebInfJsp() {
        PageRoutes.Route route = PageRoutes.of("/encounter/chartspace");

        assertThat(route.controllerType()).isEqualTo(ViewChartSpaceController.class);
        assertThat(route.page(PageSupport.SUCCESS)).isEqualTo("/WEB-INF/jsp/chartspace/chartSpace.jsp");
    }

    private ChartSpaceViewModel page() {
        return (ChartSpaceViewModel) mockRequest.getAttribute(ChartSpaceViewModel.ATTRIBUTE);
    }
}
