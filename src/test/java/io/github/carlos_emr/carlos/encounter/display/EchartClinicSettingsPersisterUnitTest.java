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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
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

    @Test
    @DisplayName("should save Ocean, then the ChartSpace default layout's id")
    void shouldSaveOceanThenLayout_inOrder() {
        OceanSettingDao ocean = mock(OceanSettingDao.class);
        SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);

        new EchartClinicSettingsPersister(ocean, preferences).save(false, ChartSpacePreset.EYE_CARE, "999998");

        var order = inOrder(ocean, preferences);
        order.verify(ocean).saveDisplayPreference(false, "999998");
        order.verify(preferences).upsertPreference(
                SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout, "eyeCare");
    }
}
