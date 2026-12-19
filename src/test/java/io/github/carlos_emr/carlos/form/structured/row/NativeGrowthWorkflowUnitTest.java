/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeGrowthWorkflowUnitTest {
    private static final NativeRowForm INFANT = NativeRowForm.GROWTH_INFANT;
    private static final NativeRowForm SCHOOL = NativeRowForm.GROWTH;

    static NativeRowSnapshot sample(NativeRowForm form, String sex, Map<String, String> extra) {
        var chart = new Demographic(22, "Ada", "Example");
        chart.setSex(sex);
        chart.setYearOfBirth("2017");
        chart.setMonthOfBirth("2");
        chart.setDateOfBirth("3");
        var row = NativeRowPrefill.fresh(form, chart, null, LocalDate.of(2024, Month.FEBRUARY, 29));
        row.putAll(extra);
        return new NativeRowSnapshot(form, 22, 0, 0, row, NativeGrowthWorkflow.details(chart));
    }

    @ParameterizedTest
    @ValueSource(strings = {"M", "F"})
    void allThirtySixTemplateAndReportCombinationsContainOnlySelectedTableRows(String sex) throws IOException {
        for (var form : List.of(INFANT, SCHOOL)) {
            var choices = NativeGrowthWorkflow.selections(form);
            assertEquals(form == INFANT ? 6 : 12, choices.size());
            for (String choice : choices) {
                var section = NativeGrowthPdf.report(form, sex, choice);
                int end = section.start() + section.count() - 1;
                var row = sample(form, sex, Map.of("comment_" + section.start(), "First", "comment_" + end,
                        "Last", "comment_" + (section.start() == 1 ? end + 1 : 1), "Hidden"));
                try (var pdf = Loader.loadPDF(NativeGrowthPdf.render(row, choice))) {
                    String text = new PDFTextStripper().getText(pdf);
                    assertTrue(text.contains("First"), choice + sex);
                    assertTrue(text.contains("Last"), choice + sex);
                    assertFalse(text.contains("Hidden"), choice);
                    assertTrue(text.contains("Example"), choice);
                    assertTrue(text.contains("2017/02/03"), choice);
                    assertEquals(choice.startsWith("length") ? 2 : 1, pdf.getNumberOfPages(), choice);
                }
            }
        }
    }

    @Test
    void importedValuesAndMultipleFindingsAtTheSameAgeAreNotSilentlyLost() throws IOException {
        var row = sample(SCHOOL, "F", Map.of("age_1", "6.5", "stature_1", "125", "age_2", "6.5",
                "stature_2", "128", "age_3", "13", "weight_3", "52", "stature_4", "unknown",
                "comment_1", "A first line\nA second line too long for the comments box"));
        var other = sample(SCHOOL, "F", Map.of("age_1", "6.5", "stature_1", "125"));
        var rendered = NativeGrowthPdf.render(row, "stature1");
        try (var pdf = Loader.loadPDF(rendered)) {
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Row 3 not plotted"));
            assertTrue(text.contains("Row 4 not plotted"));
            assertTrue(text.contains("A second line too long"));
            assertEquals(2, pdf.getNumberOfPages());
        }
        // The two different ordinates at the same age both contribute four Bezier arcs to the first page.
        assertEquals(4, curves(rendered) - curves(NativeGrowthPdf.render(other, "stature1")));
    }

    private static long curves(byte[] pdf) throws IOException {
        try (var file = Loader.loadPDF(pdf); var source = file.getPage(0).getContents()) {
            return new String(source.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1)
                    .lines().filter(line -> line.endsWith(" c")).count();
        }
    }

    @Test
    void growthAxesPreserveTemplateCoordinatesAndRejectOutOfScaleValues() {
        var axes = new NativeGrowthPdf.Axes(112, 609, 422, 508, 2, 19, 71, 202);
        assertEquals(new NativeGrowthPdf.Point(112, 609), axes.map(2, 71));
        assertEquals(new NativeGrowthPdf.Point(534, 101), axes.map(19, 202));
        assertEquals(new NativeGrowthPdf.Point(323, 355), axes.map(10.5, 136.5));
        assertNull(axes.map(20, 160));
        assertNull(axes.map(12, Double.NaN));
        assertNull(axes.map(0, 190));
    }

    @Test
    void unknownSexOrChangedDateOfBirthDoesNotReuseAReference() {
        var row = sample(INFANT, "X", Map.of());
        assertThrows(IOException.class, () -> NativeGrowthPdf.render(row, "head1"));
        assertThrows(IllegalArgumentException.class, () -> NativeGrowthPdf.render(row, "head5"));
        assertThrows(IllegalArgumentException.class, () -> NativeGrowthPdf.render(row, "stature1"));
        var female = sample(INFANT, "F", Map.of());
        assertNotEquals(row.fingerprint(), female.fingerprint());
        var changed = new NativeRowSnapshot(INFANT, 22, 0, 0, female.raw(), Map.of("sex", "F", "birthDate", "2016/01/01"));
        assertNotEquals(changed.fingerprint(), female.fingerprint());
        assertEquals("Ada Example", row.raw().get("patientName"));
        assertEquals("2017/02/03", ((Map<?, ?>) row.opening().context().get("growth")).get("birthDate"));
    }

    @Test
    void sparseNumericEditsPreserveUnknownOriginalMeasurementsAndNeverCalculateOverThem() {
        var row = sample(INFANT, "F", Map.of("weight_1", "old", "age_2", "0.5", "length_20", "83"));
        assertTrue(row.opening().issues().containsKey("weight_1"));
        var fields = bindings(INFANT);
        var edited = row.apply(fields, Map.of("date_20", "2024/02/29", "age_20", "0", "weight_20", ".5"), "44");
        assertEquals("2024-02-29", edited.get("date_20"));
        assertEquals("old", edited.get("weight_1"));
        assertEquals("83", edited.get("length_20"));
        for (String value : List.of("0", "-1", "1.2.3", "NaN", "1E4", "6 lb")) {
            var invalidWeight = Map.of("weight_20", value);
            assertThrows(IllegalArgumentException.class, () -> row.apply(fields, invalidWeight, "44"));
        }
        var invalidDate = Map.of("date_20", "2025/02/29");
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, invalidDate, "44"));
        var unknownRow = Map.of("weight_21", "4");
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, unknownRow, "44"));
        assertEquals("42", sample(SCHOOL, "M", Map.of()).apply(bindings(SCHOOL), Map.of("weight_42", "42"), "9").get("weight_42"));
    }

    @Test
    void packagesCannotSwapClinicalUnitsSlotsOrReports() throws IOException {
        var mapper = new ObjectMapper();
        var workflow = mapper.createObjectNode();
        workflow.set("growth", mapper.valueToTree(NativeGrowthWorkflow.specification(true)));
        NativeGrowthWorkflow.verify(INFANT, workflow);
        assertThrows(IOException.class, () -> NativeGrowthWorkflow.verify(SCHOOL, workflow));
        assertThrows(IOException.class, () -> NativeGrowthWorkflow.verify(NativeRowForm.ALPHA, workflow));
        ((com.fasterxml.jackson.databind.node.ObjectNode) workflow.get("growth")).put("agePeriodDays", 365);
        assertThrows(IOException.class, () -> NativeGrowthWorkflow.verify(INFANT, workflow));
    }
}
