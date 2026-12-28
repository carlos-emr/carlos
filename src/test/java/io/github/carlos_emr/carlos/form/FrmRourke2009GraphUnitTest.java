/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicRourke;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeParseException;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

@Tag("unit")
@Tag("report")
class FrmRourke2009GraphUnitTest {
    @Test
    void missingVisitsStayAbsentAndInvalidDatesCannotCreateFabricatedPoints() {
        var birth = LocalDate.of(2020, Month.FEBRUARY, 29);
        var plotted = FrmRourke2009Record.growthProperties(Map.of("p4_date48m", ""), birth);
        assertThat(plotted).doesNotContainKeys("p4_date48m", "p4_ht48m", "p4_wt48m")
                .containsEntry("c_birthDate", "29/02/2020").containsEntry("__startDate", "28/02/2022");
        var invalidVisit = Map.of("p4_date48m", "2023-02-29");
        assertThatThrownBy(() -> FrmRourke2009Record.growthProperties(invalidVisit, birth))
                .isInstanceOf(DateTimeParseException.class);
    }

    @ParameterizedTest
    @CsvSource({"Boy,5,p4_wt48m,69.8242", "Girl,5,p4_wt48m,69.6264",
            "Boy,6,p4_ht48m,124.0916", "Girl,6,p4_ht48m,143.4809"})
    void plotsBothFourYearMeasurementsOnTheSecondPage(String sex, int section, String key, double y)
            throws Exception {
        var saved = Map.of("p4_date24m", "2022-01-15", "p4_date48m", "2024-01-15",
                "p4_wt48m", "20", "p4_ht48m", "108");
        var plotted = FrmRourke2009Record.growthProperties(saved, LocalDate.of(2020, Month.JANUARY, 15));
        assertThat(plotted).containsEntry("p4_date24m", "15/01/2022")
                .containsEntry("p4_date48m", "15/01/2024").containsEntry("__startDate", "15/01/2022");
        var config = new Properties();
        String resource = "/oscar/form/prop/GrowthChartRourke2009" + sex + "Graphic" + section + ".txt";
        try (var input = getClass().getResourceAsStream(resource)) {
            assertThat(input).isNotNull();
            config.load(input);
        }
        assertThat(config.getProperty("p4_date48m").trim()).isEqualTo(key);
        config.setProperty("__finalEDB", plotted.getProperty(config.getProperty("__finalEDB").trim()));
        config.setProperty("__xDateScale", String.valueOf(Calendar.YEAR));
        var graph = new FrmPdfGraphicRourke();
        graph.init(config);
        var points = graph.getGraphicXYProp(List.of(plotted.getProperty("p4_date48m")),
                List.of(plotted.getProperty(key)));
        assertThat(points).hasSize(1);
        var x = points.stringPropertyNames().iterator().next();
        assertThat(Double.parseDouble(x)).isCloseTo(49.6471, within(0.001));
        assertThat(Double.parseDouble(points.getProperty(x))).isCloseTo(y, within(0.001));
    }
}
