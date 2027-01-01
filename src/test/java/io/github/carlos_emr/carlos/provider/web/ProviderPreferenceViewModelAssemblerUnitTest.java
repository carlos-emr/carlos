/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderPreferenceViewModelAssembler#assemble(LoggedInInfo, ScheduleShownForm)}.
 */
@Tag("unit")
@Tag("provider")
@DisplayName("ProviderPreferenceViewModelAssembler")
class ProviderPreferenceViewModelAssemblerUnitTest {

    private final ProviderPreferenceDao preferenceDao = mock(ProviderPreferenceDao.class);
    private final EncounterFormDao encounterFormDao = mock(EncounterFormDao.class);
    private final EFormDao eFormDao = mock(EFormDao.class);
    private final UserPropertyDAO propertyDao = mock(UserPropertyDAO.class);
    private final CtlBillingServiceDao billingServiceDao = mock(CtlBillingServiceDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final EFormGroupDao eFormGroupDao = mock(EFormGroupDao.class);
    private final EchartDisplayPreferenceResolver echartResolver = mock(EchartDisplayPreferenceResolver.class);
    private final ChartSpaceLayoutService chartSpaceLayouts = mock(ChartSpaceLayoutService.class);
    private final ScheduleWorkspacePreferenceResolver workspaceResolver =
            mock(ScheduleWorkspacePreferenceResolver.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);

    private final ProviderPreferenceViewModelAssembler assembler = new ProviderPreferenceViewModelAssembler(
            preferenceDao, encounterFormDao, eFormDao, propertyDao, billingServiceDao, providerDao,
            eFormGroupDao, echartResolver, chartSpaceLayouts, workspaceResolver, rights);

    @Test
    void shouldApplyDefaultsAndFallbacks_whenPropertiesAreUnsetOrLegacy() {
        ProviderPreference pref = new ProviderPreference();
        pref.setProviderNo("999998");
        when(preferenceDao.find("999998")).thenReturn(pref);
        when(encounterFormDao.findAll()).thenReturn(List.of());
        when(eFormDao.findAll(true)).thenReturn(List.of());
        when(propertyDao.getProviderPropertiesAsMap("999998")).thenReturn(Map.of(
                "rxDefaultQuantityProperty", "30",
                UserProperty.STALE_NOTEDATE, "   ",
                UserProperty.ENCOUNTER_OPEN_IN_TAB, "yes"));
        when(billingServiceDao.getUniqueServiceTypes("A"))
                .thenReturn(List.of(new UniqueServiceTypeRow("MFP", "FAKE Family")));
        when(providerDao.getActiveTeams()).thenReturn(List.of("FAKE Team"));
        when(eFormGroupDao.findActiveGroupCounts(null))
                .thenReturn(List.of(new EFormGroupDao.GroupCount("FAKE Group", 2L)));
        when(echartResolver.resolve("999998")).thenReturn(EchartDisplayPreferences.defaults());
        when(chartSpaceLayouts.providerChoice("999998")).thenReturn(Optional.empty());
        when(chartSpaceLayouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        when(workspaceResolver.resolve("999998"))
                .thenReturn(new ScheduleWorkspacePreferences(false, true, false));
        when(workspaceResolver.clinicDefaultOpensWorkspace()).thenReturn(false);

        ProviderPreferenceViewModel model = assembler.assemble(signedIn("999998"), new ScheduleShownForm(null, null, null, null));

        assertThat(model.providerNo()).isEqualTo("999998");
        assertThat(model.settings().rxDefaultQty()).isEqualTo("30");
        assertThat(model.settings().staleNoteDate()).isEqualTo("-12");
        assertThat(model.settings().staleFormat()).isEqualTo("no");
        assertThat(model.settings().scheduleNavigationMode()).isEqualTo(UserProperty.SCHEDULE_NAVIGATION_MODE_TAB);
        assertThat(model.settings().weekendsEnabled()).isTrue();
        assertThat(model.options().billingFormCodes()).containsExactly("MFP");
        assertThat(model.options().teams()).containsExactly("FAKE Team");
        assertThat(model.options().eformGroups()).containsExactly("FAKE Group");
        assertThat(model.options().scheduleWorkspaceChoice()).isEqualTo(ProviderPreferencesForm.CLINIC_DEFAULT);
        assertThat(model.options().echartToggles()).isNotEmpty();
    }

    @Test
    void shouldHandleEformGroupLookupFailure_withoutBreakingPreferencesPage() {
        when(preferenceDao.find("999998")).thenReturn(new ProviderPreference());
        when(encounterFormDao.findAll()).thenReturn(List.of());
        when(eFormDao.findAll(true)).thenReturn(List.of());
        when(propertyDao.getProviderPropertiesAsMap("999998")).thenReturn(Map.of());
        when(billingServiceDao.getUniqueServiceTypes("A")).thenReturn(List.of());
        when(providerDao.getActiveTeams()).thenReturn(List.of());
        when(eFormGroupDao.findActiveGroupCounts(null)).thenThrow(new IllegalStateException("FAKE db error"));
        when(echartResolver.resolve("999998")).thenReturn(EchartDisplayPreferences.defaults());
        when(chartSpaceLayouts.providerChoice("999998")).thenReturn(Optional.of(ChartSpacePreset.EYE_CARE));
        when(chartSpaceLayouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        when(workspaceResolver.resolve("999998"))
                .thenReturn(new ScheduleWorkspacePreferences(true, false, true));

        ProviderPreferenceViewModel model = assembler.assemble(signedIn("999998"), new ScheduleShownForm(null, null, null, null));

        assertThat(model.options().eformGroups()).isEmpty();
        assertThat(model.options().csLayoutChoice()).isEqualTo(ChartSpacePreset.EYE_CARE.id());
        assertThat(model.options().scheduleWorkspaceChoice()).isEqualTo("true");
        assertThat(model.options().scheduleConfirmRiskyDrag()).isFalse();
    }

    private static LoggedInInfo signedIn(String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }
}
