/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * The Schedule Workspace opens only for a provider who chose it, or whose clinic turned it on for
 * providers who never chose (#7452).
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspacePreferenceResolver")
class ScheduleWorkspacePreferenceResolverUnitTest {

    private UserPropertyDAO properties;
    private SystemPreferencesDao system;
    private ScheduleWorkspacePreferenceResolver resolver;

    @BeforeEach
    void setUp() {
        properties = mock(UserPropertyDAO.class);
        system = mock(SystemPreferencesDao.class);
        resolver = new ScheduleWorkspacePreferenceResolver(properties, system);
    }

    @Test
    @DisplayName("nothing saved and no clinic default: the legacy schedule, with risky moves confirmed")
    void shouldKeepLegacy_whenNothingChosen() {
        when(properties.getProviderPropertiesByNames(anyString(), any())).thenReturn(Map.of());

        var prefs = resolver.resolve("999998");

        assertThat(prefs.openWorkspace()).isFalse();
        assertThat(prefs.confirmRiskyDrag()).isTrue();
        assertThat(prefs.providerChose()).isFalse();
    }

    @Test
    @DisplayName("the clinic default opens the workspace for a provider who never chose")
    void shouldOpenWorkspace_whenClinicDefaultOn() {
        when(properties.getProviderPropertiesByNames(anyString(), any())).thenReturn(Map.of());
        when(system.isReadBooleanPreference(
                SystemPreferences.SCHEDULE_PREFERENCE_KEYS.schedule_workspace_default_enabled)).thenReturn(true);

        assertThat(resolver.resolve("999998").openWorkspace()).isTrue();
    }

    @Test
    @DisplayName("a provider's own No wins over a clinic default of Yes")
    void shouldKeepLegacy_whenProviderChoseNo() {
        when(properties.getProviderPropertiesByNames(anyString(), any()))
                .thenReturn(Map.of(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "false"));
        when(system.isReadBooleanPreference(
                SystemPreferences.SCHEDULE_PREFERENCE_KEYS.schedule_workspace_default_enabled)).thenReturn(true);

        var prefs = resolver.resolve("999998");

        assertThat(prefs.openWorkspace()).isFalse();
        assertThat(prefs.providerChose()).isTrue();
        verify(system, never()).isReadBooleanPreference(any());
    }

    @Test
    @DisplayName("a provider's own Yes opens the workspace and Confirm No turns confirmation off")
    void shouldOpenWorkspace_whenProviderChoseYes() {
        when(properties.getProviderPropertiesByNames(anyString(), any())).thenReturn(Map.of(
                UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true",
                UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false"));

        var prefs = resolver.resolve("999998");

        assertThat(prefs.openWorkspace()).isTrue();
        assertThat(prefs.confirmRiskyDrag()).isFalse();
    }

    @ParameterizedTest(name = "clinic default {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a malformed stored value counts as no choice: the clinic default decides and confirmation stays on")
    void shouldFallBackToClinicDefault_whenStoredValueMalformed(boolean clinicDefault) {
        when(properties.getProviderPropertiesByNames(anyString(), any())).thenReturn(Map.of(
                UserProperty.SCHEDULE_WORKSPACE_ENABLED, "yes",
                UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "no"));
        when(system.isReadBooleanPreference(
                SystemPreferences.SCHEDULE_PREFERENCE_KEYS.schedule_workspace_default_enabled)).thenReturn(clinicDefault);

        var prefs = resolver.resolve("999998");

        assertThat(prefs.openWorkspace()).isEqualTo(clinicDefault);
        assertThat(prefs.providerChose()).isFalse();
        assertThat(prefs.confirmRiskyDrag()).isTrue();
    }

    @ParameterizedTest(name = "clinic default {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a blank stored value, left by choosing the clinic default again, is no choice")
    void shouldFollowClinicDefault_whenProviderWentBackToIt(boolean clinicDefault) {
        when(properties.getProviderPropertiesByNames(anyString(), any()))
                .thenReturn(Map.of(UserProperty.SCHEDULE_WORKSPACE_ENABLED, ""));
        when(system.isReadBooleanPreference(
                SystemPreferences.SCHEDULE_PREFERENCE_KEYS.schedule_workspace_default_enabled)).thenReturn(clinicDefault);

        assertThat(resolver.resolve("999998").openWorkspace()).isEqualTo(clinicDefault);
        assertThat(resolver.resolve("999998").providerChose()).isFalse();
        assertThat(resolver.clinicDefaultOpensWorkspace()).isEqualTo(clinicDefault);
    }

    @Test
    @DisplayName("no provider reads no provider properties")
    void shouldReadNoProperties_whenProviderBlank() {
        assertThat(resolver.resolve(null).openWorkspace()).isFalse();
        assertThat(resolver.resolve(" ").confirmRiskyDrag()).isTrue();
        verify(properties, never()).getProviderPropertiesByNames(any(), any());
    }
}
