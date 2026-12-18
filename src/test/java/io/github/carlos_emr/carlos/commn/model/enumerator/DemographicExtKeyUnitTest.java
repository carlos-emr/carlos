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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model.enumerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Clean-room unit tests for {@link DemographicExtKey}.
 *
 * @since 2026-12-18
 */
@DisplayName("DemographicExtKey Unit Tests")
@Tag("unit")
class DemographicExtKeyUnitTest {

    @Test
    void shouldExpose64ConstantsWithOnlyNotesHavingXml() {
        assertThat(DemographicExtKey.values()).hasSize(64);
        for (DemographicExtKey entry : DemographicExtKey.values()) {
            assertThat(entry.getKey()).isNotBlank();
            assertThat(entry.hasXml()).isEqualTo(entry == DemographicExtKey.NOTES);
        }
    }

    @Test
    void shouldReturnUnmodifiableLookupMapWithLastWinsReferralSource() {
        Map<String, DemographicExtKey> map = DemographicExtKey.demographicExtKeyMap();

        assertThat(map).hasSize(63);
        assertThat(map.get("referral_source")).isEqualTo(DemographicExtKey.REFERRAL_SOURCE_CUSTOM);
        assertThat(map.get("notes")).isEqualTo(DemographicExtKey.NOTES);
        assertThat(map.get("midwife")).isEqualTo(DemographicExtKey.MIDWIFE);
        assertThat(map.get("nurse")).isEqualTo(DemographicExtKey.NURSE);
        assertThat(map.get("resident")).isEqualTo(DemographicExtKey.RESIDENT);
        assertThatThrownBy(() -> map.put("x", DemographicExtKey.AREA))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
