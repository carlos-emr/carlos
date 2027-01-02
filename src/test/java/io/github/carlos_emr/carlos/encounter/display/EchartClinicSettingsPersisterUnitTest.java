/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.display;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.OceanSettingDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.ECHART_CALCULATOR_KEYS;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;

/**
 * Unit test for {@link EchartClinicSettingsPersister}: the Ocean switch is saved first (its upsert
 * takes the row lock that serializes concurrent saves), then the ChartSpace default layout.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("EchartClinicSettingsPersister")
class EchartClinicSettingsPersisterUnitTest {

    private OceanSettingDao ocean;
    private SystemPreferencesDao preferences;
    private ChartSpaceStoredLayoutDao storedLayouts;
    private EchartClinicSettingsPersister persister;

    @BeforeEach
    void setUp() {
        ocean = mock(OceanSettingDao.class);
        preferences = mock(SystemPreferencesDao.class);
        storedLayouts = mock(ChartSpaceStoredLayoutDao.class);
        persister = new EchartClinicSettingsPersister(ocean, preferences, storedLayouts);
    }

    private void clinicHad(String value) {
        when(preferences.findPreferenceByName(SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout))
                .thenReturn(value == null ? null : new SystemPreferences("chartspace_default_layout", value));
    }

    @Test
    @DisplayName("should save Ocean, then the ChartSpace default layout's id, then a switch for each calculator")
    void shouldSaveOceanThenLayoutThenCalculators_inOrder() {
        persister.save(false, ChartSpacePreset.EYE_CARE,
                List.of(EchartCalculator.BODY_MASS_INDEX, EchartCalculator.SIMPLE), "999998");

        var order = inOrder(ocean, preferences);
        order.verify(ocean).saveDisplayPreference(false, "999998");
        order.verify(preferences).upsertPreference(
                SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout, "eyeCare");
        ArgumentCaptor<Map<ECHART_CALCULATOR_KEYS, String>> switches = ArgumentCaptor.captor();
        order.verify(preferences).upsertPreferences(switches.capture());
        assertThat(switches.getValue()).containsOnlyKeys(ECHART_CALCULATOR_KEYS.values());
        assertThat(switches.getValue().entrySet()).filteredOn(entry -> entry.getValue().equals("true"))
                .extracting(Map.Entry::getKey).containsExactlyInAnyOrder(
                        ECHART_CALCULATOR_KEYS.echart_calculator_bmi, ECHART_CALCULATOR_KEYS.echart_calculator_simple);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"familyPractice", "unknown"})
    @DisplayName("should remove the clinic's customised layout when a layout other than the one in effect is chosen")
    void shouldRemoveCustomisedLayout_whenChoiceChanges(String previous) {
        clinicHad(previous);

        persister.save(true, ChartSpacePreset.EYE_CARE, List.of(), "999998");

        verify(storedLayouts).deleteClinic();
    }

    @Test
    @DisplayName("should keep the clinic's customised layout when the page is saved with the same choice")
    void shouldKeepCustomisedLayout_whenChoiceUnchanged() {
        clinicHad("eyeCare");

        persister.save(true, ChartSpacePreset.EYE_CARE, List.of(), "999998");

        verify(storedLayouts, never()).deleteClinic();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"unknown"})
    @DisplayName("should keep the customised layout when a clinic that never chose saves the default it already had")
    void shouldKeepCustomisedLayout_whenUnsetChoiceSavedAsDefault(String previous) {
        // Family practice is in effect when nothing (or nothing known) is stored: saving the page as
        // first shown, for example to change only the Ocean switch, changes no layout.
        clinicHad(previous);

        persister.save(false, ChartSpacePreset.DEFAULT, List.of(), "999998");

        verify(storedLayouts, never()).deleteClinic();
    }
}
