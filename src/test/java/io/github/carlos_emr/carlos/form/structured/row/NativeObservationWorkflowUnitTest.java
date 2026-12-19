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
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeObservationWorkflowUnitTest {
    private static final NativeRowForm FORM = NativeRowForm.CHF;

    @Test
    void freshAssessmentRetainsChartIdentityAndOpensTheRightLinkedActions() {
        var chart = new Demographic(22, "Ada", "Example");
        chart.setSex("F");
        chart.setYearOfBirth("1966");
        chart.setMonthOfBirth("1");
        chart.setDateOfBirth("2");
        var raw = NativeRowPrefill.fresh(FORM, chart, null, LocalDate.of(2026, Month.JANUARY, 1));
        var details = NativeRowPrefill.details(FORM, raw);
        assertEquals(Map.of("clientName", "Example, Ada", "clientDOB", "1966/01/02", "clientSex", "F"), details);
        var opening = new NativeRowSnapshot(FORM, 22, 0, 0, raw, details).opening();
        assertEquals(181, FORM.controls.size());
        assertEquals(189, raw.size());
        assertEquals(8, FORM.dates.size());
        assertEquals("browser", opening.context().get("reportAction"));
        assertEquals(details, opening.context().get("rowDetails"));
        assertEquals("/form/chf?demographic_no=22", opening.context().get("referenceUrl"));
        assertEquals("/form/formlabreq07?demographic_no=22&formId=0&labType=CHF", opening.context().get("orderUrl"));
        assertNotNull(opening.context().get("today"));
        assertEquals("", opening.values().columns().get("eGFR1"));
    }

    @Test
    void unrelatedEditPreservesUnrecognizedFlagsDosesAndHistoricalClinicalOverrides() {
        var raw = new HashMap<String, String>();
        FORM.columns.keySet().forEach(key -> raw.put(key, null));
        raw.putAll(Map.of("ID", "7", "demographic_no", "22", "bb1", " Carvedilol 6.125mg bid ",
                "bbtargetY1", "1", "bbtargetN1", "1", "NYHAII2", "1", "NYHAIV2", "1",
                "eGFR3", "79", "edemayes1", "2", "K1", ""));
        var snapshot = new NativeRowSnapshot(FORM, 22, 7, 7, raw, NativeRowPrefill.details(FORM, raw));
        var opening = snapshot.opening();
        assertTrue(opening.issues().containsKey("edemayes1"));
        assertEquals(raw.get("bb1"), opening.values().columns().get("bb1"));
        var edits = Map.of("ervisits2", "2", "ervisits3", "0", "challange1", "A",
                "challange2", "B", "challange3", "C", "date1", "2024/02/29");
        var fields = bindings(FORM);
        var result = snapshot.apply(fields, edits, "123");
        var expected = new HashMap<>(raw);
        expected.putAll(edits);
        expected.put("provider_no", "123");
        expected.put("date1", "2024-02-29");
        assertEquals(expected, result);
        assertEquals(raw, snapshot.raw());
        for (var key : new String[]{"challenge1", "ervisits12", "ervisits13", "sex", "pName"}) {
            var invalidField = Map.of(key, "X");
            assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, invalidField, "123"));
        }
        var invalidDate = Map.of("date2", "2025/02/29");
        assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, invalidDate, "123"));
        var manualTarget = Map.of("bbtargetY1", "on");
        assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, manualTarget, "123"));
        var unsupportedClass = Map.of("NYHAI2", "on");
        assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, unsupportedClass, "123"));
        var conflictingAnswers = Map.of("JVPyes3", "on", "JVPno3", "on");
        assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, conflictingAnswers, "123"));
        var reconciled = snapshot.apply(fields, Map.of("bbtargetY1", "", "NYHAII2", "", "date3", ""), "123");
        assertEquals("0", reconciled.get("bbtargetY1"));
        assertEquals("1", reconciled.get("bbtargetN1"));
        assertNull(reconciled.get("date3"));
        assertEquals("1", reconciled.get("NYHAIV2"));
        assertEquals("79", reconciled.get("eGFR3"));
    }

    @Test
    void editedCreatinineMustBePositiveAndCannotInheritAnUnreviewedEstimate() {
        var raw = new HashMap<String, String>();
        FORM.columns.keySet().forEach(key -> raw.put(key, null));
        raw.putAll(Map.of("ID", "7", "demographic_no", "22", "creat1", "150", "eGFR1", "44",
                "creat2", "old", "eGFR2", "31", "eGFR3", ""));
        var snapshot = new NativeRowSnapshot(FORM, 22, 7, 7, raw, NativeRowPrefill.details(FORM, raw));
        var fields = bindings(FORM);
        for (String input : new String[]{"10X", "2x", "00", "000", "7", "1.2", " 10", "1234"}) {
            for (int visit = 1; visit <= 3; visit++) {
                var edit = Map.of("creat" + visit, input, "eGFR" + visit, "36");
                assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, edit, "123"));
            }
        }
        for (String input : new String[]{"", "180"}) {
            var stale = Map.of("creat1", input, "eGFR3", "36");
            assertThrows(IllegalArgumentException.class, () -> snapshot.apply(fields, stale, "123"));
        }
        var cleared = snapshot.apply(fields, Map.of("creat1", "", "eGFR1", ""), "123");
        assertEquals("", cleared.get("creat1"));
        assertEquals("", cleared.get("eGFR1"));
        var manual = snapshot.apply(fields, Map.of("creat1", "", "eGFR1", "29"), "123");
        assertEquals("29", manual.get("eGFR1"));
        var fresh = snapshot.apply(fields, Map.of("creat1", "180", "eGFR1", "37", "creat3", "50"), "123");
        assertEquals("180", fresh.get("creat1"));
        assertEquals("37", fresh.get("eGFR1"));
        assertEquals("old", fresh.get("creat2"));
        assertEquals("31", fresh.get("eGFR2"));
        assertEquals("50", fresh.get("creat3"));
        assertEquals("", fresh.get("eGFR3"));
        raw.put("eGFR3", null);
        var unrecorded = new NativeRowSnapshot(FORM, 22, 7, 7, raw, NativeRowPrefill.details(FORM, raw));
        assertNull(unrecorded.apply(fields, Map.of("creat3", "50"), "123").get("eGFR3"));
    }

    @Test
    void requiredWorkflowRejectsCrossVisitMappingsUnknownUnitsAndAmbiguousDosePolicies() throws IOException {
        var workflow = new ObjectMapper().createObjectNode();
        NativeObservationWorkflow.verify(NativeRowForm.LAB, workflow);
        assertThrows(IOException.class, () -> NativeObservationWorkflow.verify(FORM, workflow));
        var spec = workflow.putObject("observations");
        var links = spec.putArray("links");
        links.addObject().put("action", "reference").put("label", "Reference");
        links.addObject().put("action", "order").put("label", "Order");
        var menus = spec.putObject("menus");
        var pickers = spec.putArray("pickers");
        for (String key : new String[]{"ACE", "bb", "ARB"}) {
            var choices = menus.putObject(key).put("heading", key).putArray("choices");
            choices.addObject().put("label", "Reviewed").put("target", true);
            choices.addObject().put("label", "Disputed").put("conflict", "Different");
            for (int v = 1; v <= 3; v++) {
                pickers.addObject().put("key", key + v).put("menu", key)
                        .put("yes", key + "targetY" + v).put("no", key + "targetN" + v);
            }
        }
        var conversions = spec.putArray("conversions");
        var priorities = spec.putArray("priorities");
        var findings = spec.putArray("opposites");
        var estimates = spec.putArray("estimates");
        for (int v = 1; v <= 3; v++) {
            conversions.addObject().put("key", "weight" + v).put("unit", "lb").put("width", 3)
                    .put("maxLength", v == 1 ? 5 : 4).put("tabIndex", 20 + 100 * (v - 1));
            var rank = priorities.addObject();
            rank.putArray("outputs").add("NYHAI" + v).add("NYHAII" + v).add("NYHAIII" + v).add("NYHAIV" + v);
            var levels = rank.putArray("levels");
            levels.addArray();
            levels.addArray().add("fatigue" + v).add("dizzy" + v);
            levels.addArray().add("SOBOE" + v);
            levels.addArray().add("SOBresting" + v).add("orthopnea" + v).add("PND" + v);
            for (String name : new String[]{"JVP", "edema", "crackles"}) {
                findings.addArray().add(name + "yes" + v).add(name + "no" + v);
            }
            estimates.addObject().put("input", "creat" + v).put("output", "eGFR" + v)
                    .put("method", "mdrd-186").put("unit", "umol/L");
        }
        var formats = spec.putArray("formats");
        Map.of("weight", "decimal", "BP", "blood-pressure", "Na", "decimal", "K", "single-decimal",
                "creat", "whole", "eGFR", "whole", "spironolactone", "decimal", "digoxin", "fraction",
                "ASA", "integer").forEach((key, format) -> formats.addObject().put("format", format)
                .putArray("keys").add(key + "1").add(key + "2").add(key + "3"));
        NativeObservationWorkflow.verify(FORM, workflow);
        assertThrows(IOException.class, () -> NativeObservationWorkflow.verify(NativeRowForm.LAB, workflow));
        for (var change : Map.of("/pickers/0/no", "ACEtargetN3", "/estimates/1/unit", "mmol/L",
                "/estimates/2/output", "eGFR1", "/menus/bb/choices/1/conflict", "Disputed",
                "/conversions/0/unit", "kg", "/links/0/action", "other", "/formats/2/format", "unknown").entrySet()) {
            var invalid = workflow.deepCopy();
            var pointer = change.getKey();
            int end = pointer.lastIndexOf('/');
            ((ObjectNode) invalid.path("observations").at(pointer.substring(0, end)))
                    .put(pointer.substring(end + 1), change.getValue());
            assertThrows(IOException.class, () -> NativeObservationWorkflow.verify(FORM, invalid), pointer);
        }
        ((ObjectNode) menus.at("/bb/choices/1")).put("target", true);
        assertThrows(IOException.class, () -> NativeObservationWorkflow.verify(FORM, workflow));
    }
}
