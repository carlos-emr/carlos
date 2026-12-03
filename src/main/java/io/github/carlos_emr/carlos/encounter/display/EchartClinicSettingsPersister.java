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
package io.github.carlos_emr.carlos.encounter.display;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.OceanSettingDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;

/**
 * Saves the clinic-wide eChart settings of Administration &gt; eChart display settings in one
 * transaction: the Ocean switch and the ChartSpace default layout (#4349). Either both are saved or
 * neither, so a failed layout save cannot leave the Ocean change committed behind an error.
 *
 * <p>The Ocean upsert locks the singleton {@code OceanSetting} row first, so two administrators
 * saving at once wait for each other and the last save wins for both settings.</p>
 *
 * <p>Choosing a different default layout also removes the clinic's customised layout (saved from
 * the ChartSpace page), which would otherwise go on hiding the new choice. Saving the page with the
 * same choice, for example to change only the Ocean switch, keeps it.</p>
 *
 * @since 2026-11-30
 */
@Service
public class EchartClinicSettingsPersister {

    private final OceanSettingDao oceanSettingDao;
    private final SystemPreferencesDao systemPreferencesDao;
    private final ChartSpaceStoredLayoutDao storedLayouts;

    @Autowired
    public EchartClinicSettingsPersister(OceanSettingDao oceanSettingDao, SystemPreferencesDao systemPreferencesDao,
                                         ChartSpaceStoredLayoutDao storedLayouts) {
        this.oceanSettingDao = oceanSettingDao;
        this.systemPreferencesDao = systemPreferencesDao;
        this.storedLayouts = storedLayouts;
    }

    /**
     * @param displayOcean   whether the clinic allows the Ocean toolbar
     * @param defaultLayout  the clinic's default ChartSpace layout, already validated
     * @param providerNo     the administrator saving, for the Ocean audit columns
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void save(boolean displayOcean, ChartSpacePreset defaultLayout, String providerNo) {
        oceanSettingDao.saveDisplayPreference(displayOcean, providerNo);
        SystemPreferences previous = systemPreferencesDao.findPreferenceByName(
                SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout);
        String previousId = previous == null || previous.getValue() == null ? "" : previous.getValue().trim();
        systemPreferencesDao.upsertPreference(SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout,
                defaultLayout.id());
        if (!previousId.equals(defaultLayout.id())) {
            storedLayouts.deleteClinic();
        }
    }
}
