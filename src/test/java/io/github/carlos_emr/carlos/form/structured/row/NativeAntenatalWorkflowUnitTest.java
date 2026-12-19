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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeAntenatalWorkflowUnitTest {
    private static final NativeRowForm LATEST = NativeRowForm.BCAR2012;
    private static final LocalDate DUE = LocalDate.of(2024, 5, 31);

    static NativeRowSnapshot sample(NativeRowForm form, int page, Map<String, String> extra) {
        var chart = new Demographic(22, "Ada", "Example");
        chart.setYearOfBirth("1992");
        chart.setMonthOfBirth("2");
        chart.setDateOfBirth("29");
        var row = NativeRowPrefill.fresh(form, chart, null, DUE);
        row.putAll(extra);
        return new NativeRowSnapshot(form, 22, 0, 0, row, Map.of(), false, false, Map.of(), page);
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void aPageEditPreservesOtherPagesAndUsesTheCorrectPhysicalColumn(NativeRowForm form) {
        var original = sample(form, 1, Map.of("pg3_comment1", "Prior"));
        var context = original.opening().context();
        assertTrue(original.opening().issues().isEmpty());
        if (form.screening()) {
            for (int i = 1; i <= 5; i++) assertEquals("kg", original.raw().get("pg1_birthWeitUnits" + i));
        } else {
            assertEquals("nothing", original.raw().get("pg1_contrMethod"));
        }
        String select = form.screening() ? "pg1_birthWeitUnits1" : "pg1_contrMethod";
        var imported = new HashMap<>(original.raw());
        imported.put("ID", "10");
        imported.put(select, "");
        var prior = new NativeRowSnapshot(form, 22, 10, 10, imported, Map.of());
        assertEquals("", prior.apply(bindings(form), Map.of("pg1_priCare", "New provider"), "123").get(select));
        assertEquals("29/02/1992", original.opening().values().columns().get("pg1_dateOfBirth"));
        assertEquals("Example", original.opening().values().columns().get("c_surname_3"));
        assertTrue(context.get("providerLookupUrl").toString().contains("fieldname=pg1_priCare"));
        assertEquals(!form.screening(), context.containsKey("secondaryProviderUrl"));
        assertEquals(form.screening(), context.containsKey("scores"));
        assertEquals(form != LATEST, context.containsKey("syncTargetsByPage"));
        var fields = bindings(form);
        var second = sample(form, 2, original.raw());
        var posted = new HashMap<>(Map.of("pg2_date1", "29/02/2024", "pg2_ht1", "26.5"));
        if (form.screening()) posted.put("ar2_topVbac", "on");
        if (form == NativeRowForm.BCAR2007) posted.put("pg2_fm1", "on");
        var changed = second.apply(fields, posted, "00244");
        assertEquals("2024-02-29", changed.get("pg2_date1"));
        assertEquals("26.5", changed.get("pg2_ht1"));
        assertEquals("Prior", changed.get("pg3_comment1"));
        assertEquals("pg2", changed.get("c_lastVisited"));
        if (form.screening()) assertEquals("1", changed.get("ar2_topVBAC"));
        if (form == NativeRowForm.BCAR2007) assertEquals("1", changed.get("pg2_FM1"));
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, Map.of("pg2_ht1", "-2"), "244"));
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, Map.of("pg2_date1", "31/04/2024"), "244"));
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, Map.of("pg3_comment1", "Other"), "244"));
        if (form == LATEST) {
            assertThrows(IllegalArgumentException.class, () -> second.apply(fields, Map.of("c_postal_2", "A1"), "244"));
        } else {
            assertEquals("A1", second.apply(fields, Map.of("c_postal_2", "A1"), "244").get("c_postal"));
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR2007", "BCAR2012"})
    void screeningAnswersAreNullableSingleIntegersWithIndependentTotals(NativeRowForm form) {
        var fields = bindings(form);
        var empty = sample(form, 2, Map.of());
        for (int i = 1; i <= 10; i++) assertNull(empty.raw().get("ar2_EPDS" + i));
        assertNull(empty.raw().get("ar2_EPDSscore"));
        var edits = new HashMap<String, String>();
        for (int i = 1; i <= 10; i++) edits.put("ar2_EPDS" + i, "on");
        edits.put("ar2_EPDSscore", "21");
        edits.put("ar2_tweakT", "003");
        edits.put("ar2_tweakW", "Yes");
        edits.put("ar2_tweakE", "No");
        edits.put("ar2_tweakA", "Yes");
        edits.put("ar2_tweakK", "Yes");
        edits.put("pg1_tweakScore_2", "6");
        var changed = empty.apply(fields, edits, "1");
        assertEquals("21", changed.get("ar2_EPDSscore"));
        assertEquals("6", changed.get("pg1_tweakScore"));
        assertEquals("3", changed.get("ar2_tweakT"));
        assertEquals("0", changed.get("ar2_EPDS1"));
        assertEquals("3", changed.get("ar2_EPDS3"));
        assertEquals("0", changed.get("ar2_EPDS4"));
        var prior = sample(form, 2, changed);
        var flags = prior.opening().values().flags();
        assertEquals(Boolean.TRUE, flags.get("ar2_EPDS3"));
        assertEquals(Boolean.FALSE, flags.get("ar2_EPDS3_4"));
        var revised = prior.apply(fields, Map.of("ar2_EPDS3_4", "on", "ar2_EPDS3", "", "ar2_tweakT", ""), "1");
        assertEquals("0", revised.get("ar2_EPDS3"));
        assertEquals("18", revised.get("ar2_EPDSscore"));
        assertEquals("4", revised.get("pg1_tweakScore"));
        assertNull(revised.get("ar2_tweakT"));
        assertNull(prior.apply(fields, Map.of("ar2_EPDS3", ""), "1").get("ar2_EPDS3"));
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, Map.of("ar2_EPDSscore", "0"), "1"));
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, Map.of("pg1_tweakScore_2", "1"), "1"));
        edits.put("ar2_EPDSscore", "0");
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, edits, "1"));
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields,
                Map.of("ar2_EPDS3_4", "on", "ar2_EPDS3", "on"), "1"));
        for (var value : List.of("-1", "2.4", "2147483648", "two")) {
            assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, Map.of("ar2_tweakT", value), "1"));
        }
        var malformed = sample(form, 2, Map.of("ar2_EPDS3", "7", "ar2_EPDSscore", "99"));
        assertTrue(malformed.opening().issues().containsKey("ar2_EPDS3"));
        var unchanged = malformed.apply(fields, Map.of("pg2_ht1", "22"), "1");
        assertEquals("7", unchanged.get("ar2_EPDS3"));
        assertEquals("99", unchanged.get("ar2_EPDSscore"));
        assertThrows(IllegalArgumentException.class, () -> malformed.apply(fields, Map.of("ar2_EPDS1", "on"), "1"));
        assertThrows(IOException.class, () -> NativeAntenatalPdf.render(malformed, "scores"));
    }

    @Test
    void chartCoordinatesPreserveCivilDayFractionsAndBothBoundaries() {
        var axes = new NativeAntenatalGraph.Axes(63, 745, 129, 139);
        assertEquals(new NativeAntenatalGraph.Point(63, 47), axes.position(DUE, DUE.minusWeeks(24), "11"));
        assertEquals(new NativeAntenatalGraph.Point(192, 186), axes.position(DUE, DUE, "40"));
        assertEquals(192 - 129f / 168, axes.position(DUE, DUE.minusDays(1), "34").x(), 0.001f);
        assertNull(axes.position(DUE, DUE.plusDays(1), "20"));
        assertNull(axes.position(DUE, DUE, "10.5"));
        assertNull(axes.position(null, DUE, "24"));
        assertNull(axes.position(DUE, DUE, "unknown"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void everyApprovedTemplateAndPageIncludingUndatedContinuationIsRenderable(NativeRowForm form) throws Exception {
        var adapter = new NativeRowAdapter(form.navigation());
        for (int page = 1; page <= 3; page++) {
            var view = form.pages().get(page - 1);
            for (var selector : adapter.reportSelections(view)) {
                var row = sample(form, page, Map.of("c_EDD", DUE.toString(), "pg2_date1", "2024-03-01", "pg2_ht1", "26"));
                int expected = switch (selector) { case "pair" -> 2; case "all" -> 4; default -> 1; };
                assertEquals(expected, NativeAntenatalPdf.report(row, selector).sheets().size());
                try (var pdf = Loader.loadPDF(NativeAntenatalPdf.render(row, selector))) {
                    assertTrue(pdf.getNumberOfPages() >= expected, view + " " + selector);
                }
            }
        }
        var row = sample(form, 1, Map.of("pg3_comment1", "Additional visit"));
        assertThrows(IOException.class, () -> NativeAntenatalPdf.render(row, "scores"));
        if (form.screening()) {
            for (var selector : List.of("pair", "all")) {
                try (var pdf = Loader.loadPDF(NativeAntenatalPdf.render(row, selector))) {
                    assertTrue(pdf.getNumberOfPages() >= ("all".equals(selector) ? 5 : 3));
                    assertTrue(new PDFTextStripper().getText(pdf).contains("Additional visit"));
                }
            }
        }
    }

    @Test
    void overflowAndMissingLegacyCoordinatesProduceVisibleContinuation() throws Exception {
        var row = sample(LATEST, 2, Map.of("pg2_ht1", "18", "pg2_bmi1", "22.4",
                "pg2_followUpCmnt", "Review notes", "pg2_investigation", "Long note ".repeat(160) + "ENDMARK"));
        try (var pdf = Loader.loadPDF(NativeAntenatalPdf.render(row, "page"))) {
            var text = new PDFTextStripper().getText(pdf);
            assertTrue(pdf.getNumberOfPages() >= 2);
            for (var present : List.of("See continuation", "ENDMARK", "Review notes", "22.4", "missing or invalid EDD")) {
                assertTrue(text.contains(present), present);
            }
        }
    }
}
