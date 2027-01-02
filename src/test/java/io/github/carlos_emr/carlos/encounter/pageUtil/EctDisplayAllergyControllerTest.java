/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for allergy navbar description construction in
 * {@link EctDisplayAllergyController}.
 *
 * @since 2026-06-09
 */
@DisplayName("EctDisplayAllergyController - Description Building")
@Tag("unit")
@Tag("fast")
@Tag("encounter")
class EctDisplayAllergyControllerTest {

    @Test
    @DisplayName("Null description should not render literal null when start date is enabled")
    void shouldCoalesceNullDescription_whenStartDatePreferenceIsEnabled() {
        CppPreferencesUIBean prefsBean = mock(CppPreferencesUIBean.class);
        when(prefsBean.getAllergyStartDate()).thenReturn("on");

        String description = EctDisplayAllergyController.buildCustomDescription(
                null,
                Locale.CANADA,
                prefsBean,
                new Date(0L),
                null
        );

        assertThat(description)
                .startsWith(" Start Date:")
                .doesNotContain("null");
    }

    @Test
    @DisplayName("Null description should not render literal null when severity is enabled")
    void shouldCoalesceNullDescription_whenSeverityPreferenceIsEnabled() {
        CppPreferencesUIBean prefsBean = mock(CppPreferencesUIBean.class);
        when(prefsBean.getAllergySeverity()).thenReturn("on");

        String description = EctDisplayAllergyController.buildCustomDescription(
                null,
                Locale.CANADA,
                prefsBean,
                new Date(0L),
                "Critical"
        );

        assertThat(description)
                .isEqualTo(" Severity:Critical")
                .doesNotContain("null");
    }

    @Test
    @DisplayName("Null severity should not render literal null when severity is enabled")
    void shouldCoalesceNullSeverityDescription_whenSeverityPreferenceIsEnabled() {
        CppPreferencesUIBean prefsBean = mock(CppPreferencesUIBean.class);
        when(prefsBean.getAllergySeverity()).thenReturn("on");

        String description = EctDisplayAllergyController.buildCustomDescription(
                "Peanuts",
                Locale.CANADA,
                prefsBean,
                new Date(0L),
                null
        );

        assertThat(description)
                .isEqualTo("Peanuts Severity:")
                .doesNotContain("null");
    }
}
