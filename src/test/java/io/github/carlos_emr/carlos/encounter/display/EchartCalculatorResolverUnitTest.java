/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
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

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Covers how the clinic-wide calculator switches are read: unsaved means on, a stored
 * {@code false} hides the calculator, and the menu keeps its order.
 */
@Tag("unit")
@Tag("fast")
@Tag("encounter")
@DisplayName("EchartCalculatorResolver")
class EchartCalculatorResolverUnitTest {

    private SystemPreferencesDao systemPreferencesDao;
    private EchartCalculatorResolver resolver;

    @BeforeEach
    void setUp() {
        systemPreferencesDao = mock(SystemPreferencesDao.class);
        resolver = new EchartCalculatorResolver(systemPreferencesDao);
    }

    @Test
    @DisplayName("should offer every calculator when the clinic has never saved the switches")
    void shouldEnableEveryCalculator_whenNothingStored() {
        when(systemPreferencesDao.findByKeysAsMap(SystemPreferences.ECHART_CALCULATOR_KEYS.class)).thenReturn(Map.of());

        assertThat(resolver.enabledCalculators()).containsExactly(EchartCalculator.values());
        assertThat(resolver.availability()).containsOnlyKeys(EchartCalculator.values()).doesNotContainValue(false);
    }

    @Test
    @DisplayName("should offer every calculator when the preference lookup returns no map")
    void shouldEnableEveryCalculator_whenLookupReturnsNull() {
        when(systemPreferencesDao.findByKeysAsMap(SystemPreferences.ECHART_CALCULATOR_KEYS.class)).thenReturn(null);

        assertThat(resolver.enabledCalculators()).containsExactly(EchartCalculator.values());
        assertThat(resolver.availability()).containsOnlyKeys(EchartCalculator.values()).doesNotContainValue(false);
    }

    @Test
    @DisplayName("should hide only the calculators stored as off, keeping menu order")
    void shouldHideCalculator_whenStoredOff() {
        Map<String, Boolean> stored = new HashMap<>();
        stored.put("echart_calculator_bmi", false);
        stored.put("echart_calculator_cv_risk", false);
        stored.put("echart_calculator_simple", true);
        when(systemPreferencesDao.findByKeysAsMap(SystemPreferences.ECHART_CALCULATOR_KEYS.class)).thenReturn(stored);

        assertThat(resolver.enabledCalculators())
                .doesNotContain(EchartCalculator.BODY_MASS_INDEX, EchartCalculator.CV_RISK)
                .startsWith(EchartCalculator.CORONARY_ARTERY_DISEASE, EchartCalculator.OSTEOPOROTIC_FRACTURE)
                .hasSize(EchartCalculator.values().length - 2);
    }

    @Test
    @DisplayName("should return an empty menu when every calculator is off")
    void shouldReturnEmptyList_whenAllStoredOff() {
        Map<String, Boolean> stored = new HashMap<>();
        for (SystemPreferences.ECHART_CALCULATOR_KEYS key : SystemPreferences.ECHART_CALCULATOR_KEYS.values()) {
            stored.put(key.name(), false);
        }
        when(systemPreferencesDao.findByKeysAsMap(SystemPreferences.ECHART_CALCULATOR_KEYS.class)).thenReturn(stored);

        assertThat(resolver.enabledCalculators()).isEmpty();
    }
}
