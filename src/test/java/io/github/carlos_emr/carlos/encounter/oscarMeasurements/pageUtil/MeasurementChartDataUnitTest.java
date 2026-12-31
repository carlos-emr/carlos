/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("measurement")
class MeasurementChartDataUnitTest {

    @Test
    @SuppressWarnings("unchecked")
    void shouldReplaceDailyReadings_andKeepSecondaryAxisUnits() {
        var series = new MeasurementChart.Series("Weight");
        var day = new MeasurementChart.Day(Instant.ofEpochMilli(1_700_000_000_000L));
        series.addOrUpdate(day, 61);
        series.addOrUpdate(day, 63);
        var collection = new MeasurementChart.SeriesCollection();
        collection.addSeries(series);
        var chart = MeasurementChart.lines("Synthetic", "Days", "kg", collection)
                .withSecondAxis("Secondary units", collection)
                .withReferenceRanges("Normal Reference Range", List.of(new MeasurementChart.ReferenceRange(day.getStart(), 55, 70)));
        var datasets = (List<Map<String, Object>>) chart.toConfig().get("datasets");
        var primary = (List<Map<String, Object>>) datasets.get(0).get("data");
        assertThat(primary).hasSize(1);
        assertThat(primary.getFirst()).containsEntry("y", 63.0);
        assertThat(datasets.get(1)).containsEntry("yAxisID", "y2");
        assertThat(chart.toConfig()).containsEntry("secondAxis", "Secondary units");
        var bounds = (List<Map<String, Object>>) datasets.get(2).get("data");
        assertThat(bounds).singleElement().satisfies(range -> assertThat(range).containsEntry("low", 55.0).containsEntry("high", 70.0));
    }

    /** A medication chart stays a combined plot with an empty "Meds" panel when nothing matched. */
    @Test
    void shouldKeepTheMedicationPanel_whenNoPrescriptionMatched() {
        var chart = MeasurementChart.lines("Synthetic", "Days", "MEDS", new MeasurementChart.SeriesCollection())
                .withMedications(List.of());
        assertThat(chart.toConfig()).containsEntry("medicationPanel", true);
        assertThat(MeasurementChart.lines("Synthetic", "Days", "kg", collection("Weight", 61)).toConfig())
                .doesNotContainKey("medicationPanel");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldUseHalfEvenPointLabels_withoutRoundingTheObservation() {
        for (String pattern : List.of("0.00", "0.###")) {
            var chart = MeasurementChart.lines("Synthetic", "Days", "kg", collection("Weight", 0.125))
                    .withItemLabels(Map.of("format", "{2}", "decimals", pattern, "fontSize", 12));
            var datasets = (List<Map<String, Object>>) chart.toConfig().get("datasets");
            var point = ((List<Map<String, Object>>) datasets.getFirst().get("data")).getFirst();
            assertThat(point.get("y")).isEqualTo(0.125);
            assertThat(point.get("labelValue")).isEqualTo(new java.text.DecimalFormat(pattern).format(0.125));
        }
    }

    /** V8's Intl accepts IANA regions and "+HH:MM" offsets, not Java's "GMT+03:00" or "Z". */
    @Test
    void shouldPassBrowserTimeZone_asIanaRegionOrOffset() {
        assertThat(MeasurementChart.browserTimeZone(java.time.ZoneId.of("America/Toronto"))).isEqualTo("America/Toronto");
        assertThat(MeasurementChart.browserTimeZone(java.time.ZoneId.of("GMT+03:00"))).isEqualTo("+03:00");
        assertThat(MeasurementChart.browserTimeZone(java.time.ZoneId.of("GMT-5"))).isEqualTo("-05:00");
        assertThat(MeasurementChart.browserTimeZone(java.time.ZoneId.of("GMT"))).isEqualTo("UTC");
        assertThat(MeasurementChart.browserTimeZone(java.time.ZoneId.of("Etc/UTC"))).isEqualTo("UTC");
    }

    /** ChartFactory's time series chart: gray plot, white dashed grid, 2% date margins, no forced zero. */
    @Test
    @SuppressWarnings("unchecked")
    void shouldDescribeTheTimeSeriesChartLook_byDefault() {
        var chart = MeasurementChart.lines("Synthetic", "Days", "kg", collection("Weight", 61));
        var style = (Map<String, Object>) chart.toConfig().get("style");
        assertThat(style).containsEntry("theme", "jfree").containsEntry("plotBackground", "#c0c0c0").containsEntry("gridlines", "#ffffff")
                .containsEntry("domainMargins", List.of(0.02, 0.02)).containsEntry("rangeMargins", List.of(0.05, 0.05))
                .containsEntry("rangeIncludesZero", false).containsEntry("domainIncludesZero", false);
        assertThat(style.get("itemLabels")).isNull();
        var dataset = ((List<Map<String, Object>>) chart.toConfig().get("datasets")).getFirst();
        assertThat(dataset).containsEntry("kind", "line").containsEntry("lines", true).containsEntry("shapes", false).containsEntry("yAxisID", "y");
        assertThat(dataset.get("paint")).as("the renderer applies JFreeChart's series palette by index").isNull();
        assertThat(chart.toConfig()).doesNotContainKeys("pointLabels", "fixedDecimals");
    }

    /** The paint sequence of the plot colours the ranges after the series, and their bounds widen the axis. */
    @Test
    @SuppressWarnings("unchecked")
    void shouldLeaveTheColourToTheRenderer_forReferenceRanges() {
        var day = new MeasurementChart.Day(Instant.ofEpochMilli(1_700_000_000_000L));
        var ranges = List.of(new MeasurementChart.ReferenceRange(day.getStart(), 120, 160));
        var sequence = MeasurementChart.lines("Synthetic", "Days", "g/L", collection("Hemoglobin", 132)).withReferenceRanges("Normal Reference Range", ranges);
        var sequenceDatasets = (List<Map<String, Object>>) sequence.toConfig().get("datasets");
        assertThat(sequenceDatasets.get(1)).containsEntry("label", "Normal Reference Range").containsEntry("kind", "range").containsEntry("widensAxis", true);
        assertThat(sequenceDatasets.get(1).get("paint")).as("the next paint of the sequence, after the series").isNull();

        var none = MeasurementChart.lines("Synthetic", "Days", "g/L", collection("Hemoglobin", 132)).withReferenceRanges("Normal Reference Range", List.of());
        assertThat((List<?>) none.toConfig().get("datasets")).hasSize(1);
    }

    /** The lab charts chose their item labels by bands of points (tens, or sixes with medications): date and value, value, value in 8pt, none. */
    @Test
    @SuppressWarnings("unchecked")
    void shouldChooseLabItemLabels_byBandsOfPoints() {
        assertThat(MeasurementChart.labItemLabels(5, 10)).containsEntry("format", "{1} \n {2}").containsEntry("decimals", "0.###").containsEntry("fontSize", 12);
        assertThat(MeasurementChart.labItemLabels(15, 10)).containsEntry("format", "{2}").containsEntry("decimals", "0.###").containsEntry("fontSize", 12);
        assertThat(MeasurementChart.labItemLabels(25, 10)).containsEntry("format", "{2}").containsEntry("fontSize", 8);
        assertThat(MeasurementChart.labItemLabels(35, 10)).isEmpty();
        // The lab-plus-medication chart counted the same bands in sixes.
        assertThat(MeasurementChart.labItemLabels(5, 6)).containsEntry("format", "{1} \n {2}").containsEntry("fontSize", 12);
        assertThat(MeasurementChart.labItemLabels(8, 6)).containsEntry("format", "{2}").containsEntry("fontSize", 12);
        assertThat(MeasurementChart.labItemLabels(14, 6)).containsEntry("format", "{2}").containsEntry("fontSize", 8);
        assertThat(MeasurementChart.labItemLabels(18, 6)).isEmpty();
        var chart = MeasurementChart.lines("Synthetic", "Days", "kg", collection("Weight", 61))
                .withItemLabels(MeasurementChart.labItemLabels(35, 10));
        assertThat((Map<String, Object>) chart.toConfig().get("style")).containsEntry("itemLabels", null);
    }

    /** The other lab charts overrode the factory look: wide date margins, a taller range, white plot, shapes, labels. */
    @Test
    @SuppressWarnings("unchecked")
    void shouldOverrideTheLook_forLabCharts() {
        var chart = MeasurementChart.lines("Synthetic", "Days", "kg", collection("Weight", 61))
                .withDomainMargins(0.9, 0.9).withRangeUpperMargin(0.34).withPlotBackground("#ffffff").withGridlines("#c0c0c0")
                .withShapes().withItemLabels(Map.of("format", "{1} \n {2}", "decimals", "0.00", "fontSize", 8));
        var style = (Map<String, Object>) chart.toConfig().get("style");
        assertThat(style).containsEntry("domainMargins", List.of(0.9, 0.9)).containsEntry("rangeMargins", List.of(0.05, 0.34))
                .containsEntry("plotBackground", "#ffffff").containsEntry("gridlines", "#c0c0c0");
        assertThat((Map<String, Object>) style.get("itemLabels")).containsEntry("format", "{1} \n {2}").containsEntry("decimals", "0.00").containsEntry("fontSize", 8);
        assertThat(((List<Map<String, Object>>) chart.toConfig().get("datasets")).getFirst()).containsEntry("shapes", true);
    }

    /** The scatter servlet: themed scatter in pure red squares; blood pressure as red and blue lines with squares, zero on the axis. */
    @Test
    @SuppressWarnings("unchecked")
    void shouldDescribeTheScatterLook_withTheServletsSeriesColours() {
        var series = new MeasurementChart.Series("ALT-in U/L"); series.add(0, 23); series.add(549, 37);
        var scatter = MeasurementChart.scatter("ALT-in U/L", "Day", "Test Results", List.of(series), false);
        var style = (Map<String, Object>) scatter.toConfig().get("style");
        assertThat(style).containsEntry("plotBackground", "#c0c0c0").containsEntry("domainMargins", List.of(0.05, 0.05))
                .containsEntry("rangeMargins", List.of(0.05, 0.05)).containsEntry("rangeIncludesZero", false).containsEntry("domainIncludesZero", false);
        var dataset = ((List<Map<String, Object>>) scatter.toConfig().get("datasets")).getFirst();
        assertThat(dataset).containsEntry("paint", "#ff0000").containsEntry("lines", false).containsEntry("shapes", true);

        var systolic = new MeasurementChart.Series("Systolic"); systolic.add(1, 120);
        var diastolic = new MeasurementChart.Series("Diastolic"); diastolic.add(1, 80);
        var pressure = MeasurementChart.scatter("BP", "Tests", "Hgmm", List.of(systolic, diastolic), true);
        assertThat((Map<String, Object>) pressure.toConfig().get("style")).containsEntry("rangeIncludesZero", true);
        var datasets = (List<Map<String, Object>>) pressure.toConfig().get("datasets");
        assertThat(datasets.get(0)).containsEntry("paint", "#ff0000").containsEntry("lines", true).containsEntry("shapes", true);
        assertThat(datasets.get(1)).containsEntry("paint", "#0000ff");
    }

    /** A second measurement type was drawn by a plain renderer in black, without shapes, on its own axis. */
    @Test
    @SuppressWarnings("unchecked")
    void shouldDrawTheSecondType_inBlackWithoutShapes() {
        var chart = MeasurementChart.lines("Synthetic", "Days", "kg", collection("Weight", 61)).withSecondAxis("cm", collection("Height", 170));
        var second = ((List<Map<String, Object>>) chart.toConfig().get("datasets")).get(1);
        assertThat(second).containsEntry("yAxisID", "y2").containsEntry("paint", "#000000").containsEntry("lines", true).containsEntry("shapes", false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldPreserveScatterObservations_whenCoordinatesShareTheSameDay() {
        var series = new MeasurementChart.Series("Synthetic observations");
        series.add(2, 41);
        series.add(0, 23);
        series.add(0, 37);
        var chart = MeasurementChart.scatter("Synthetic", "Day", "Results", List.of(series), false);
        var datasets = (List<Map<String, Object>>) chart.toConfig().get("datasets");
        assertThat((List<Map<String, Object>>) datasets.getFirst().get("data")).containsExactly(
                Map.of("x", 0L, "y", 23.0), Map.of("x", 0L, "y", 37.0), Map.of("x", 2L, "y", 41.0));
        assertThat(series.getItemCount()).isEqualTo(3);
    }

    private static MeasurementChart.SeriesCollection collection(String name, double value) {
        var series = new MeasurementChart.Series(name);
        series.addOrUpdate(new MeasurementChart.Day(Instant.ofEpochMilli(1_700_000_000_000L)), value);
        var collection = new MeasurementChart.SeriesCollection();
        collection.addSeries(series);
        return collection;
    }
}
