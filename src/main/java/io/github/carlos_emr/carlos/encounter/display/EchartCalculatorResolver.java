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

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves which {@link EchartCalculator}s the clinic has switched on.
 *
 * <p>The switches are clinic-wide, not per provider: an administrator chooses which calculators the
 * menu offers, and every provider sees the same list. A calculator with no stored preference is on,
 * so the full menu is unchanged until an administrator saves the settings page. Stored values are
 * read in one query.</p>
 *
 * @since 2026-11-29
 */
@Service
public class EchartCalculatorResolver {

    private final SystemPreferencesDao systemPreferencesDao;

    public EchartCalculatorResolver(SystemPreferencesDao systemPreferencesDao) {
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * @return every calculator, in menu order, mapped to whether the clinic has it switched on
     */
    public Map<EchartCalculator, Boolean> availability() {
        Map<String, Boolean> stored = systemPreferencesDao.findByKeysAsMap(SystemPreferences.ECHART_CALCULATOR_KEYS.class);
        Map<EchartCalculator, Boolean> availability = new EnumMap<>(EchartCalculator.class);
        for (EchartCalculator calculator : EchartCalculator.values()) {
            Boolean value = stored == null ? null : stored.get(calculator.getPreferenceKey().name());
            availability.put(calculator, value == null || value);
        }
        return availability;
    }

    /**
     * @return the switched-on calculators, in menu order; empty when the clinic has turned all off
     */
    public List<EchartCalculator> enabledCalculators() {
        Map<EchartCalculator, Boolean> availability = availability();
        return Arrays.stream(EchartCalculator.values()).filter(availability::get).toList();
    }
}
