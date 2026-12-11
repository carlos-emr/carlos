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

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewChartSpace2Action}; no Spring context.
 *
 * @since 2026-10-08
 */
@Tag("unit")
class ViewChartSpace2ActionUnitTest {

    /** A well-formed chart context, as the gate's issuer returns one (the seam stands in for it). */
    private static final String CHART_CONTEXT = "FAKE_ctx-1." + "c".repeat(43);

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private LoggedInInfo info;
    private SecurityInfoManager securityInfoManager;
    private CaseManagementManager caseManagementManager;
    private DemographicManager demographicManager;
    private ViewChartSpace2Action action;
    private ChartSpaceLayoutService layoutService;
    private EchartDisplayPreferenceResolver displayPreferences;
    private ChartSpaceHeaderViewModelAssembler headerValues;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("GET");
        info = mock(LoggedInInfo.class);
        session.setAttribute(SESSION_KEY, info);
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        securityInfoManager = mock(SecurityInfoManager.class);
        caseManagementManager = mock(CaseManagementManager.class);
        // Everything the validator checks after _eChart r is granted here; each test still grants _eChart itself.
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(2))).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(true);
        demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographicWithExt(any(), eq(2))).thenReturn(fakePatient());
        layoutService = mock(ChartSpaceLayoutService.class);
        when(layoutService.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(
                ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.PROVIDER, true));
        headerValues = mock(ChartSpaceHeaderViewModelAssembler.class);
        when(headerValues.assemble(any(), any(), any(), any(), any())).thenReturn(java.util.Map.of(
                "name", new ChartSpaceHeaderViewModelAssembler.Value("FAKE-Given FAKE-Family", "")));
        displayPreferences = mock(EchartDisplayPreferenceResolver.class);
        when(displayPreferences.resolve("999998")).thenReturn(EchartDisplayPreferences.fromStoredValues(java.util.Map.of()));
        action = new ViewChartSpace2Action(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                demographicManager, layoutService, displayPreferences, securityInfoManager, headerValues,
                (req, login) -> CHART_CONTEXT);
    }

    private static Demographic fakePatient() {
        Demographic d = new Demographic(2, "FAKE-Given", "FAKE-Family");
        d.setYearOfBirth("1980");
        d.setMonthOfBirth("01");
        d.setDateOfBirth("01");
        return d;
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    @Test
    void shouldReturnSuccess_whenEChartReadGrantedForPatient() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("demographicNo")).isEqualTo(2);
    }

    @Test
    void shouldThrowSecurityException_whenEChartReadMissing() {
        request.setParameter("demographicNo", "2");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
    }

    @Test
    void shouldThrowSecurityException_whenNoLoggedInInfo() {
        session.removeAttribute(SESSION_KEY);
        request.setParameter("demographicNo", "2");

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldReturn400_whenDemographicNoInvalid() throws Exception {
        request.setParameter("demographicNo", "abc");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(securityInfoManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH"})
    void shouldReturn405_forNonGetMethods(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("demographicNo", "2");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldReturnSuccess_forHead() throws Exception {
        request.setMethod("HEAD");
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    void shouldSetPatientNameAndAge_whenPatientExists() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("csPatientName")).isEqualTo("FAKE-Family, FAKE-Given");
        assertThat((String) request.getAttribute("csPatientAge")).isNotBlank();
    }

    @Test
    void shouldSendTheProvidersResolvedLayout_asJsonWithItsName() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        var layout = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree((String) request.getAttribute("csLayoutJson"));
        assertThat(layout.get("version").asInt()).isEqualTo(ChartSpaceLayout.CURRENT_VERSION);
        assertThat(layout.get("left")).isEmpty();
        assertThat(layout.get("right").get(0).asText()).isEqualTo("allergies");
        assertThat(layout.get("boxes").get("preventions").get("mode").asText()).isEqualTo("tuck");
        assertThat(request.getAttribute("csLayoutLabelKey")).isEqualTo("chartspace.layout.eyeCare");
        assertThat(request.getAttribute("csLayoutPresetId")).isEqualTo("eyeCare");
        assertThat(request.getAttribute("csCanAddPhoto")).as("no _edoc w for the patient in this test").isEqualTo(false);
        assertThat((ChartSpacePreset[]) request.getAttribute("csLayoutPresets")).containsExactly(ChartSpacePreset.values());
        assertThat(request.getAttribute("csLayoutSource")).isEqualTo("PROVIDER");
        assertThat(request.getAttribute("csLayoutCustomised")).isEqualTo(true);
    }

    @Test
    void shouldGiveEachWidgetItsKey_andIssueThemToTheSession() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        ChartSpaceLayout cardiology = ChartSpacePreset.CARDIOLOGY.layout();
        when(layoutService.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(
                cardiology, ChartSpaceLayoutService.Source.PROVIDER, false));

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        // The page sends these back with each widget's reads, so a box built from one of them keeps
        // reading it after another window saves a different widget under its id.
        var keys = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree((String) request.getAttribute("csWidgetKeysJson"));
        assertThat(cardiology.widgets()).isNotEmpty();
        assertThat(keys.size()).isEqualTo(cardiology.widgets().size());
        ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(session).orElseThrow();
        cardiology.widgets().forEach((id, widget) -> {
            assertThat(keys.get(id).asText()).isEqualTo(ChartSpaceWidgetKey.of(widget));
            assertThat(issued.definition(keys.get(id).asText())).as(id).isPresent();
        });
    }

    @Test
    void shouldOfferLayoutEditing_onlyWithTheMatchingPrivileges() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("csCanEditLayout")).isEqualTo(true);
        assertThat(request.getAttribute("csCanSaveClinicLayout")).isEqualTo(false);
    }

    @Test
    void shouldExpandBoxesOnHover_byDefault() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("csExpandOnHover")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void shouldNotExpandBoxesOnHover_whenTheProviderTurnedItOff() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(displayPreferences.resolve("999998")).thenReturn(EchartDisplayPreferences.fromStoredValues(
                java.util.Map.of("chartspace_expand_on_hover", "false")));

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("csExpandOnHover")).isEqualTo(Boolean.FALSE);
    }

    /** Runs the page with cme_js set as given (null for unset), restoring the clinic's value after. */
    private void executeWithCmeJs(String cmeJs) throws Exception {
        io.github.carlos_emr.CarlosProperties properties = io.github.carlos_emr.CarlosProperties.getInstance();
        String original = properties.getProperty("cme_js");
        try {
            if (cmeJs == null) {
                properties.remove("cme_js");
            } else {
                properties.setProperty("cme_js", cmeJs);
            }
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        } finally {
            if (original == null) {
                properties.remove("cme_js");
            } else {
                properties.setProperty("cme_js", original);
            }
        }
    }

    private void givenOceanWidgetLayout() {
        ChartSpaceLayout preset = ChartSpacePreset.EYE_CARE.layout();
        java.util.List<String> right = new java.util.ArrayList<>(preset.right());
        right.add(0, "w1");
        ChartSpaceLayout withOcean = new ChartSpaceLayout(preset.version(), preset.preset(), preset.top(), preset.left(),
                right, preset.boxes(), java.util.Map.of("w1", new ChartSpaceWidget(OceanWidgetType.TYPE_ID, "Ocean", java.util.Map.of())));
        when(layoutService.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(
                withOcean, ChartSpaceLayoutService.Source.PROVIDER, true));
    }

    @Test
    void shouldLoadTheOceanToolbar_whenConfiguredShownAndTheLayoutHasAnOceanWidget() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(displayPreferences.isOceanShown(any())).thenReturn(true);
        givenOceanWidgetLayout();

        executeWithCmeJs("ocean");

        assertThat(request.getAttribute("csOceanConfigured")).isEqualTo(true);
        assertThat(request.getAttribute("csOceanShown")).isEqualTo(true);
        assertThat(request.getAttribute("csOceanScript")).isEqualTo(true);
    }

    @Test
    void shouldNotLoadTheOceanToolbar_whenTheLayoutHasNoOceanWidget() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(displayPreferences.isOceanShown(any())).thenReturn(true);

        executeWithCmeJs("ocean");

        assertThat(request.getAttribute("csOceanShown")).isEqualTo(true);
        assertThat(request.getAttribute("csOceanScript")).isEqualTo(false);
    }

    @Test
    void shouldNotLoadTheOceanToolbar_whenTheProviderOrClinicTurnedItOff() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(displayPreferences.isOceanShown(any())).thenReturn(false);
        givenOceanWidgetLayout();

        executeWithCmeJs("ocean");

        assertThat(request.getAttribute("csOceanConfigured")).isEqualTo(true);
        assertThat(request.getAttribute("csOceanShown")).isEqualTo(false);
        assertThat(request.getAttribute("csOceanScript")).isEqualTo(false);
    }

    @Test
    void shouldNotOfferOcean_whenTheClinicHasNotConfiguredIt() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(displayPreferences.isOceanShown(any())).thenReturn(true);
        givenOceanWidgetLayout();

        executeWithCmeJs(null);

        assertThat(request.getAttribute("csOceanConfigured")).isEqualTo(false);
        assertThat(request.getAttribute("csOceanShown")).isEqualTo(false);
        assertThat(request.getAttribute("csOceanScript")).isEqualTo(false);
    }

    @Test
    void shouldResolveNoLayout_whenThePatientCheckFails() {
        request.setParameter("demographicNo", "2");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(layoutService, displayPreferences);
    }

    @Test
    void shouldLinkBackToLegacyEchart_withTheEncounterContext() throws Exception {
        request.setContextPath("/carlos");
        request.setParameter("demographicNo", "2");
        request.setParameter("appointmentNo", "9001");
        request.setParameter("reason", "FAKE <b>visit</b>");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("csLegacyChartUrl")).isEqualTo(
                "/carlos/encounter/IncomingEncounter?demographicNo=2&chartView=legacy"
                        + "&appointmentNo=9001&reason=FAKE+%3Cb%3Evisit%3C%2Fb%3E&chartContext=" + CHART_CONTEXT);
        assertThat(request.getAttribute("csNotesUrl")).isEqualTo(
                "/carlos/encounter/IncomingEncounter?demographicNo=2&chartView=legacy"
                        + "&appointmentNo=9001&reason=FAKE+%3Cb%3Evisit%3C%2Fb%3E&chartContext=" + CHART_CONTEXT
                        + "&chartspaceNotes=true");
    }

    @Test
    void shouldGiveThePageItsWindowChartContext_forBoxesAndNoteSearch() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("csChartContext")).isEqualTo(CHART_CONTEXT);
    }

    @Test
    void shouldRefuseThePage_whenTheChartProgramIsNotTheProvidersOwn() throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("programId", "10016");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        action = new ViewChartSpace2Action(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                demographicManager, layoutService, displayPreferences, securityInfoManager, headerValues,
                (req, login) -> {
                    throw new SecurityException("Unavailable chart program selection");
                });

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("csNotesUrl")).isNull();
        org.mockito.Mockito.verifyNoInteractions(layoutService);
    }

    @Test
    void shouldPublishLegacyBoxCommands_forBoxRefresh() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        com.fasterxml.jackson.databind.JsonNode boxes = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree((String) request.getAttribute("csLegacyBoxesJson"));
        assertThat(boxes.path("Rx").asText()).isEqualTo("medications");
        assertThat(boxes.path("tickler").asText()).isEqualTo("ticklers");
        assertThat(boxes.path("measurements").asText()).isEqualTo("measurements");
        assertThat(boxes.size()).isEqualTo(18);
    }

    @Test
    void shouldPublishAssetVersion_forCacheBusting() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat((String) request.getAttribute("csAssetVersion")).matches("[0-9a-f]{10}");
    }

    @Test
    void shouldOmitPatientAge_whenAgeUnavailable() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        Demographic noAge = spy(fakePatient());
        when(noAge.getAgeAsOf(any(java.util.Date.class), any(java.util.Locale.class))).thenReturn(null);
        when(demographicManager.getDemographicWithExt(any(), eq(2))).thenReturn(noAge);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("csPatientName")).isEqualTo("FAKE-Family, FAKE-Given");
        assertThat(request.getAttribute("csPatientAge")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void shouldOmitPatientAge_whenYearOfBirthBlank(String yearOfBirth) throws Exception {
        assertAgeOmittedForYearOfBirth(yearOfBirth);
    }

    @Test
    void shouldOmitPatientAge_whenYearOfBirthNull() throws Exception {
        assertAgeOmittedForYearOfBirth(null);
    }

    // Demographic.getAgeAsOf substitutes 1900 for an empty year, which would show a fabricated age.
    private void assertAgeOmittedForYearOfBirth(String yearOfBirth) throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        Demographic noYear = fakePatient();
        noYear.setYearOfBirth(yearOfBirth);
        when(demographicManager.getDemographicWithExt(any(), eq(2))).thenReturn(noYear);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("csPatientName")).isEqualTo("FAKE-Family, FAKE-Given");
        assertThat(request.getAttribute("csPatientAge")).isNull();
    }

    @Test
    void shouldReturn404_whenPatientDoesNotExist() throws Exception {
        request.setParameter("demographicNo", "2");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(demographicManager.getDemographicWithExt(any(), eq(2))).thenReturn(null);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("csPatientName")).isNull();
    }

    @Test
    void shouldNotLookUpPatient_whenValidatorDenies() {
        request.setParameter("demographicNo", "2");

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(demographicManager);
    }

    @Test
    void shouldNotLookUpPatient_whenMethodRejected() throws Exception {
        request.setMethod("POST");
        request.setParameter("demographicNo", "2");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verifyNoInteractions(demographicManager);
    }

    @Test
    void shouldLoadOnlySelectedPatientFields_whenTheLayoutEditorAddsDetails() throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("headerItems", "name,name,editLayout,unknown");
        String value = "FAKE-Givén \"Test\" & Family";
        when(headerValues.assemble(any(), any(), any(), any(), any())).thenReturn(java.util.Map.of(
                "name", new ChartSpaceHeaderViewModelAssembler.Value(value, "")));
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        // A layout with widgets, which a page render would issue to the session.
        when(layoutService.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(
                ChartSpacePreset.CARDIOLOGY.layout(), ChartSpaceLayoutService.Source.PROVIDER, false));
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(headerValues).assemble(eq("999998"), any(), any(), any(), eq(java.util.List.of(java.util.List.of("name"))));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        // It builds no boxes, so no widget definition is issued to the session for it.
        assertThat(request.getSession().getAttribute(ChartSpaceIssuedWidgets.SESSION_ATTRIBUTE)).isNull();
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        var body = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(body.size()).isEqualTo(1);
        assertThat(body.path("name").path("text").asText()).isEqualTo(value);
    }

    @Test
    void shouldDeclineAdditionalHeaderFields_whenEditingIsUnavailable() throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("headerItems", "cellPhone");
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(headerValues);
    }
}
