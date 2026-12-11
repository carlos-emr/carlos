/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.encounter.display;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.OceanSettingDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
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
    @DisplayName("should save Ocean, then the ChartSpace default layout's id")
    void shouldSaveOceanThenLayout_inOrder() {
        persister.save(false, ChartSpacePreset.EYE_CARE, "999998");

        var order = inOrder(ocean, preferences);
        order.verify(ocean).saveDisplayPreference(false, "999998");
        order.verify(preferences).upsertPreference(
                SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout, "eyeCare");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"familyPractice", "unknown"})
    @DisplayName("should remove the clinic's customised layout when a different default layout is chosen")
    void shouldRemoveCustomisedLayout_whenChoiceChanges(String previous) {
        clinicHad(previous);

        persister.save(true, ChartSpacePreset.EYE_CARE, "999998");

        verify(storedLayouts).deleteClinic();
    }

    @Test
    @DisplayName("should keep the clinic's customised layout when the page is saved with the same choice")
    void shouldKeepCustomisedLayout_whenChoiceUnchanged() {
        clinicHad("eyeCare");

        persister.save(true, ChartSpacePreset.EYE_CARE, "999998");

        verify(storedLayouts, never()).deleteClinic();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"unknown"})
    @DisplayName("should keep the customised layout when no valid choice was stored and the page's preselected default is saved")
    void shouldKeepCustomisedLayout_whenShownDefaultSaved(String previous) {
        clinicHad(previous);

        // With no valid choice stored the page preselects the built-in default: an administrator
        // changing only the Ocean switch saves that, and must not lose the clinic's layout.
        persister.save(false, ChartSpacePreset.DEFAULT, "999998");

        verify(storedLayouts, never()).deleteClinic();
    }

    @Test
    @DisplayName("should save only Ocean when no default layout is given, keeping the layout and the customised one")
    void shouldSaveOnlyOcean_whenNoLayoutGiven() {
        persister.save(true, null, "999998");

        verify(ocean).saveDisplayPreference(true, "999998");
        verifyNoInteractions(preferences);
        verify(storedLayouts, never()).deleteClinic();
    }
}
