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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ChartSpaceWidgetKey}: the name of a widget definition a widget box was
 * built from (#6446 review).
 *
 * @since 2026-12-11
 */
@Tag("unit")
@DisplayName("ChartSpaceWidgetKey")
class ChartSpaceWidgetKeyUnitTest {

    @Test
    @DisplayName("should give a key of 64 lowercase hexadecimal digits")
    void shouldGiveSixtyFourHexDigits_forAnyWidget() {
        String key = ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", "BP")));

        assertThat(key).matches("[0-9a-f]{64}");
        assertThat(ChartSpaceWidgetKey.isWellFormed(key)).isTrue();
    }

    @Test
    @DisplayName("should give equal definitions equal keys, whatever the order of their settings")
    void shouldGiveEqualKeys_forSettingsInAnotherOrder() {
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("b", 2);
        inner.put("a", 1);
        Map<String, Object> one = new LinkedHashMap<>();
        one.put("types", List.of("BP", "WT"));
        one.put("nested", inner);
        Map<String, Object> other = new LinkedHashMap<>();
        other.put("nested", Map.of("a", 1, "b", 2));
        other.put("types", List.of("BP", "WT"));

        assertThat(ChartSpaceWidgetKey.of(new ChartSpaceWidget("findings", "FAKE", one)))
                .isEqualTo(ChartSpaceWidgetKey.of(new ChartSpaceWidget("findings", "FAKE", other)));
    }

    @Test
    @DisplayName("should leave the title out: it is only the box's heading")
    void shouldGiveEqualKeys_forAnotherTitle() {
        assertThat(ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "Blood pressure", Map.of("mtype", "BP"))))
                .isEqualTo(ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "BP", Map.of("mtype", "BP"))));
    }

    @Test
    @DisplayName("should give another widget under the same id another key")
    void shouldGiveDifferentKeys_forAnotherTypeOrSettings() {
        String bloodPressure = ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", "BP")));

        assertThat(ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", "WT"))))
                .isNotEqualTo(bloodPressure);
        assertThat(ChartSpaceWidgetKey.of(new ChartSpaceWidget("findings", "FAKE", Map.of("mtype", "BP"))))
                .isNotEqualTo(bloodPressure);
        assertThat(ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", 1))))
                .as("a number is not the text of the same digits").isNotEqualTo(
                        ChartSpaceWidgetKey.of(new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", "1"))));
    }

    @Test
    @DisplayName("should key each widget of a layout, in layout order")
    void shouldKeyEveryWidget_inLayoutOrder() {
        Map<String, ChartSpaceWidget> widgets = new LinkedHashMap<>();
        widgets.put("w2", new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", "WT")));
        widgets.put("w1", new ChartSpaceWidget("latestResult", "FAKE", Map.of("mtype", "BP")));
        ChartSpaceLayout layout = new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, "default", List.of(),
                List.of("w2", "w1"), List.of(), Map.of(), widgets);

        assertThat(ChartSpaceWidgetKey.of(layout)).containsExactly(
                Map.entry("w2", ChartSpaceWidgetKey.of(widgets.get("w2"))),
                Map.entry("w1", ChartSpaceWidgetKey.of(widgets.get("w1"))));
    }

    @Test
    @DisplayName("should refuse anything that is not a key's form")
    void shouldRefuse_forMalformedKeys() {
        assertThat(ChartSpaceWidgetKey.isWellFormed(null)).isFalse();
        assertThat(ChartSpaceWidgetKey.isWellFormed("")).isFalse();
        assertThat(ChartSpaceWidgetKey.isWellFormed("A".repeat(64))).isFalse();
        assertThat(ChartSpaceWidgetKey.isWellFormed("a".repeat(63))).isFalse();
        assertThat(ChartSpaceWidgetKey.isWellFormed("a".repeat(65))).isFalse();
        assertThat(ChartSpaceWidgetKey.isWellFormed("a".repeat(63) + "\n")).isFalse();
    }
}
