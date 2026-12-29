// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.OceanSettingDao;
import io.github.carlos_emr.carlos.encounter.display.EchartClinicSettingsPersister;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.ECHART_CALCULATOR_KEYS;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class EchartDisplaySettingsControllerUnitTest {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private OceanSettingDao ocean;
    private SystemPreferencesDao preferences;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<SpringUtils> spring;
    private MockedStatic<LoggedInInfo> login;
    private ChartSpaceLayoutService layouts;
    private EchartClinicSettingsPersister persister;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setMethod("GET");
        response = new MockHttpServletResponse();
        security = mock(SecurityInfoManager.class);
        ocean = mock(OceanSettingDao.class);
        preferences = mock(SystemPreferencesDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        spring = mockStatic(SpringUtils.class);
        login = mockStatic(LoggedInInfo.class);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        spring.when(() -> SpringUtils.getBean(OceanSettingDao.class)).thenReturn(ocean);
        spring.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(preferences);
        layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        persister = mock(EchartClinicSettingsPersister.class);
        spring.when(() -> SpringUtils.getBean(ChartSpaceLayoutService.class)).thenReturn(layouts);
        spring.when(() -> SpringUtils.getBean(EchartClinicSettingsPersister.class)).thenReturn(persister);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        login.close();
        spring.close();
    }

    @ParameterizedTest
    @CsvSource({"GET,r", "HEAD,r", "POST,w"})
    void shouldCheckRequiredPrivilege_beforeRenderingSettings(String method, String privilege) {
        request.setMethod(method);
        var action = newController(EchartDisplaySettingsController.class);
        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(ocean, preferences, layouts, persister);
        when(security.hasPrivilege(loggedInInfo, "_admin", privilege, null)).thenReturn(true);
        assertThat(action.execute(request, response)).isEqualTo("success");
        verify(security, times(2)).hasPrivilege(loggedInInfo, "_admin", privilege, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "DELETE", "PATCH", "OPTIONS"})
    void shouldRejectUnsupportedMethods_withoutAccessingSettings(String method) throws Exception {
        request.setMethod(method);
        DeclaredMethods.refuse(newController(EchartDisplaySettingsController.class), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
        verifyNoInteractions(security, ocean, preferences, persister);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPersistCheckbox_whenAuthorizedPostSaves(boolean enabled) {
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        if (enabled) request.setParameter("echart_show_ocean", "true");
        request.setParameter("chartspace_default_layout", "eyeCare");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("1001");
        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("success");
        // Ocean and the ChartSpace default layout are saved together, in one transaction.
        verify(persister).save(enabled, ChartSpacePreset.EYE_CARE, "1001");
        assertThat(request.getAttribute("csDefaultLayout")).isEqualTo("eyeCare");
        assertThat(request.getAttribute("displayOceanUI")).isEqualTo(enabled);
        assertThat(request.getAttribute("saved")).isEqualTo(true);
    }

    @Test
    void shouldDefaultVisible_whenViewingWithoutSaveIntent() {
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        newController(EchartDisplaySettingsController.class).execute(request, response);
        assertThat(request.getAttribute("displayOceanUI")).isEqualTo(true);
        assertThat(request.getAttribute("saved")).isEqualTo(false);
        verifyNoInteractions(ocean);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectSaveIntent_onReadMethodsWithoutDaoAccess(String method) {
        request.setMethod(method);
        request.setParameter("dboperation", "Save");
        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(ocean, preferences, security, persister);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "notALayout", "<b>x</b>"})
    void shouldSaveNothing_whenTheSubmittedLayoutIsUnknown(String submitted) {
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        request.setParameter("echart_show_ocean", "true");
        request.setParameter("chartspace_default_layout", submitted);
        request.setParameter("calculatorSwitches", "shown");
        request.setParameter("calculator", "SIMPLE");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);

        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("success");

        verifyNoInteractions(persister, ocean);
        verify(preferences, never()).upsertPreferences(any());
        assertThat(request.getAttribute("csLayoutInvalid")).isEqualTo(true);
        assertThat(request.getAttribute("saved")).isEqualTo(false);
        assertThat(request.getAttribute("csDefaultLayout")).as("the submitted value is not echoed")
                .isEqualTo(ChartSpacePreset.DEFAULT.id());
    }

    @Test
    void shouldShowTheStoredOceanSetting_whenTheSaveIsRefusedForAnUnknownLayout() {
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        request.setParameter("echart_show_ocean", "false");
        request.setParameter("chartspace_default_layout", "notALayout");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(preferences.findPreferenceByName(SystemPreferences.ECHART_PREFERENCE_KEYS.echart_show_ocean))
                .thenReturn(new SystemPreferences("echart_show_ocean", "true"));

        newController(EchartDisplaySettingsController.class).execute(request, response);

        verifyNoInteractions(persister);
        assertThat(request.getAttribute("csLayoutInvalid")).isEqualTo(true);
        assertThat(request.getAttribute("displayOceanUI")).as("what is stored, not the refused form's value")
                .isEqualTo(true);
    }

    @Test
    void shouldSaveOceanAndKeepTheLayout_whenTheFormPredatesTheLayoutChoice() {
        // A tab left open across the upgrade: no layout field, so the clinic's choice stays as it is.
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        request.setParameter("echart_show_ocean", "true");
        request.setParameter("calculatorSwitches", "shown");
        request.setParameter("calculator", "SIMPLE");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("1001");
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.EYE_CARE, true, false));

        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("success");

        verify(persister).save(true, null, "1001");
        verify(preferences).upsertPreferences(any());
        assertThat(request.getAttribute("saved")).isEqualTo(true);
        assertThat(request.getAttribute("csLayoutInvalid")).isEqualTo(false);
        assertThat(request.getAttribute("csDefaultLayout")).isEqualTo(ChartSpacePreset.EYE_CARE.id());
    }

    @Test
    void shouldShowTheClinicDefault_andFlagAnUnrecognizedStoredOne() {
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, true));

        newController(EchartDisplaySettingsController.class).execute(request, response);

        assertThat(request.getAttribute("csDefaultLayout")).isEqualTo("familyPractice");
        assertThat(request.getAttribute("csDefaultLayoutStoredInvalid")).isEqualTo(true);
        assertThat((ChartSpacePreset[]) request.getAttribute("csLayoutPresets")).containsExactly(ChartSpacePreset.values());
        verifyNoInteractions(persister);
    }

    @Test
    void shouldDisplayPersistedPreference_whenDisabled() {
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        when(preferences.findPreferenceByName(SystemPreferences.ECHART_PREFERENCE_KEYS.echart_show_ocean))
                .thenReturn(new SystemPreferences("echart_show_ocean", "false"));
        newController(EchartDisplaySettingsController.class).execute(request, response);
        assertThat(request.getAttribute("displayOceanUI")).isEqualTo(false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSaveEveryCalculatorSwitch_whenAuthorizedPostSaves() {
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        request.setParameter("chartspace_default_layout", "eyeCare");
        request.setParameter("calculatorSwitches", "shown");
        // A tampered value names no calculator and must neither be stored nor switch one on.
        request.setParameter("calculator", "BODY_MASS_INDEX", "SIMPLE", "echart_show_ocean");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("1001");

        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("success");

        ArgumentCaptor<Map<ECHART_CALCULATOR_KEYS, String>> saved = ArgumentCaptor.forClass(Map.class);
        verify(preferences).upsertPreferences(saved.capture());
        assertThat(saved.getValue()).hasSize(ECHART_CALCULATOR_KEYS.values().length)
                .containsEntry(ECHART_CALCULATOR_KEYS.echart_calculator_bmi, "true")
                .containsEntry(ECHART_CALCULATOR_KEYS.echart_calculator_simple, "true")
                .containsEntry(ECHART_CALCULATOR_KEYS.echart_calculator_cv_risk, "false");
        Map<EchartCalculator, Boolean> shown = (Map<EchartCalculator, Boolean>) request.getAttribute("calculatorAvailability");
        assertThat(shown).containsEntry(EchartCalculator.BODY_MASS_INDEX, true)
                .containsEntry(EchartCalculator.PREGNANCY, false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSwitchEveryCalculatorOff_whenSavedFormHadNoBoxTicked() {
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        request.setParameter("chartspace_default_layout", "eyeCare");
        request.setParameter("calculatorSwitches", "shown");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("1001");

        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("success");

        ArgumentCaptor<Map<ECHART_CALCULATOR_KEYS, String>> saved = ArgumentCaptor.forClass(Map.class);
        verify(preferences).upsertPreferences(saved.capture());
        assertThat(saved.getValue()).containsOnlyKeys(ECHART_CALCULATOR_KEYS.values());
        assertThat(saved.getValue().values()).containsOnly("false");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldLeaveCalculatorSwitchesAsStored_whenSavedFormShowedNone() {
        // The form as it was before the switches existed: no marker and no calculator boxes.
        request.setMethod("POST");
        request.setParameter("dboperation", "Save");
        request.setParameter("echart_show_ocean", "true");
        request.setParameter("chartspace_default_layout", "eyeCare");
        when(security.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("1001");
        when(preferences.findByKeysAsMap(ECHART_CALCULATOR_KEYS.class))
                .thenReturn(Map.of("echart_calculator_simple", false));

        assertThat(newController(EchartDisplaySettingsController.class).execute(request, response)).isEqualTo("success");

        verify(persister).save(true, ChartSpacePreset.EYE_CARE, "1001");
        verify(preferences, never()).upsertPreferences(any());
        Map<EchartCalculator, Boolean> shown = (Map<EchartCalculator, Boolean>) request.getAttribute("calculatorAvailability");
        assertThat(shown).containsEntry(EchartCalculator.SIMPLE, false)
                .containsEntry(EchartCalculator.BODY_MASS_INDEX, true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldShowEveryCalculatorOn_whenViewingUnsavedSettings() {
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        when(preferences.findByKeysAsMap(ECHART_CALCULATOR_KEYS.class)).thenReturn(Map.of());

        newController(EchartDisplaySettingsController.class).execute(request, response);

        Map<EchartCalculator, Boolean> shown = (Map<EchartCalculator, Boolean>) request.getAttribute("calculatorAvailability");
        assertThat(shown).containsOnlyKeys(EchartCalculator.values()).doesNotContainValue(false);
        verify(preferences, never()).upsertPreferences(any());
    }

    @Test
    void shouldSaveNothingForCalculators_whenViewingWithGet() {
        request.setParameter("calculator", "BODY_MASS_INDEX");
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);

        newController(EchartDisplaySettingsController.class).execute(request, response);

        verify(preferences, never()).upsertPreferences(any());
    }
}
