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

package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * ChartSpace reads a provider's CPP preferences as the legacy boxes do: in effect only when the
 * provider switched them on (#4349).
 *
 * @since 2026-12-15
 */
@DisplayName("ChartSpaceCppPreferences legacy read")
@Tag("unit")
@Tag("chartspace")
class ChartSpaceCppPreferencesUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should return the preferences only when the provider switched them on")
    void shouldReturnPreferences_onlyWhenEnabled() {
        UserPropertyDAO properties = createAndRegisterMock(UserPropertyDAO.class);
        when(properties.getProviderPropertiesAsMap("999998"))
                .thenReturn(Map.of(CppPreferencesUIBean.ENABLE, "on"));
        when(properties.getProviderPropertiesAsMap("999997"))
                .thenReturn(Map.of(CppPreferencesUIBean.ENABLE, "off"));

        CppPreferencesUIBean on = ChartSpaceCppPreferences.LEGACY.enabledFor("999998");

        assertThat(on).isNotNull();
        assertThat(on.getEnable()).isEqualTo("on");
        assertThat(ChartSpaceCppPreferences.LEGACY.enabledFor("999997")).isNull();
    }
}
