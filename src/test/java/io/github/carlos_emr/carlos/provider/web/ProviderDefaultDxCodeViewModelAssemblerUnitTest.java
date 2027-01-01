/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderPreferenceViewModelAssembler#assembleDefaultDxCode(String, String)}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("provider")
@DisplayName("Standalone default dx code view model assembler")
class ProviderDefaultDxCodeViewModelAssemblerUnitTest {

    private final ProviderPreferenceDao preferenceDao = mock(ProviderPreferenceDao.class);
    private final ProviderPreferenceViewModelAssembler assembler = new ProviderPreferenceViewModelAssembler(
            preferenceDao,
            mock(EncounterFormDao.class),
            mock(EFormDao.class),
            mock(UserPropertyDAO.class),
            mock(CtlBillingServiceDao.class),
            mock(ProviderDao.class),
            mock(EFormGroupDao.class),
            mock(EchartDisplayPreferenceResolver.class),
            mock(ChartSpaceLayoutService.class),
            mock(ScheduleWorkspacePreferenceResolver.class),
            mock(SecurityInfoManager.class));

    @Test
    void shouldReturnStoredDxCodeAndMetadata_forSignedInProvider() {
        ProviderPreference pref = new ProviderPreference();
        pref.setDefaultDxCode("401");
        when(preferenceDao.find("999998")).thenReturn(pref);

        ProviderDefaultDxCodeViewModel model = assembler.assembleDefaultDxCode("999998", "enabled");

        assertThat(model).isEqualTo(new ProviderDefaultDxCodeViewModel(
                "999998", "enabled", "401", ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH));
        verify(preferenceDao).find("999998");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"null", "NULL"})
    void shouldNormalizeNullOrLiteralNullDxCode_toEmptyString(String storedCode) {
        ProviderPreference pref = new ProviderPreference();
        pref.setDefaultDxCode(storedCode);
        when(preferenceDao.find("999998")).thenReturn(pref);

        ProviderDefaultDxCodeViewModel model = assembler.assembleDefaultDxCode("999998", null);

        assertThat(model.defaultDxCode()).isEmpty();
        assertThat(model.ticklerWarningWindow()).isEmpty();
    }

    @Test
    void shouldReturnEmptyDxCode_whenPreferenceRowDoesNotExist() {
        when(preferenceDao.find("999998")).thenReturn(null);

        ProviderDefaultDxCodeViewModel model = assembler.assembleDefaultDxCode("999998", null);

        assertThat(model).isEqualTo(new ProviderDefaultDxCodeViewModel(
                "999998", "", "", ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH));
    }
}
