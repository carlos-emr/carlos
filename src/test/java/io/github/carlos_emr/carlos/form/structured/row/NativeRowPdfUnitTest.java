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

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NativeRowPdfUnitTest {
    private static NativeRowSnapshot data(NativeRowForm form, Map<String, String> changed) {
        var row = new HashMap<String, String>();
        form.columns.keySet().forEach(key -> row.put(key, null));
        row.put(form.primary, "7");
        row.put("demographic_no", "19");
        row.put("formCreated", "2026-08-29");
        row.putAll(changed);
        return new NativeRowSnapshot(form, 19, 7, 8, row, NativeRowPrefill.details(form, row));
    }

    @Test
    void longCounselingNotesContinueWithoutLosingOrRepeatingLines() throws IOException {
        StringBuilder note = new StringBuilder();
        for (int i = 0; i < 900; i++) {
            note.append("Segment").append(1000 + i).append(" complete counseling record line.\n");
        }
        var snapshot = data(NativeRowForm.COUNSELING, Map.of("comments", note.toString()));
        try (var pdf = Loader.loadPDF(NativeRowPdf.render(snapshot))) {
            assertTrue(pdf.getNumberOfPages() > 2);
            String output = new PDFTextStripper().getText(pdf);
            assertTrue(output.contains("Continued on page 2"));
            assertTrue(output.contains("Chart 19"));
            int previous = -1;
            for (int i = 0; i < 900; i++) {
                String token = "Segment" + (1000 + i);
                int position = output.indexOf(token);
                assertTrue(position > previous, token);
                assertEquals(position, output.lastIndexOf(token));
                previous = position;
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class,
            names = {"MENTAL_1", "MENTAL_14", "MENTAL_42", "COUNSELING", "POSITION_HAZARD", "BIRTH", "BIRTH_2008"})
    void rendersEveryPageUsingTheMatchingClinicalTemplate(NativeRowForm form) throws IOException {
        var row = new HashMap<String, String>();
        for (var column : form.controls.values()) {
            if (!"formCreated".equals(column.name())) {
                row.put(column.name(), column.flag() ? "1" : column.type().equals("varchar(1)") ? "Y" : "Demo");
            }
        }
        var expected = switch (form) {
            case BIRTH, BIRTH_2008 -> {
                row.put("c_newBornID", "InfantDemo");
                row.put("birTimeHour2", "18:05");
                row.put("pg1_formDate", "2026-08-29");
                row.put("labOther2", "Other");
                row.put("labIndication2", "Indication");
                row.put("birNurPres", "Nursing");
                yield new String[]{"InfantDemo"};
            }
            case COUNSELING -> {
                row.put("cl_name", "Clinic");
                row.put("comments", "CounselingTest");
                yield new String[]{"CounselingTest"};
            }
            case MENTAL_1 -> {
                row.put("physicianName", "Examiner");
                row.put("observation2", "Observed");
                row.put("signature2", "Witness");
                yield new String[]{"Examiner", "Observed", "Witness"};
            }
            case MENTAL_14 -> {
                row.put("clientName", "Client");
                yield new String[]{"Client"};
            }
            case MENTAL_42 -> {
                row.put("physician", "Examiner");
                row.put("signPhysician2", "FinalSigner");
                yield new String[]{"Examiner", "FinalSigner"};
            }
            case POSITION_HAZARD -> {
                row.put("staffName", "StaffName");
                row.put("AdditionalNotes", "First line\nFurtherNotes");
                yield new String[]{"StaffName", "FurtherNotes"};
            }
            default -> throw new AssertionError();
        };
        var snapshot = data(form, row);
        byte[] pdf = NativeRowPdf.render(snapshot);
        try (var document = Loader.loadPDF(pdf)) {
            assertEquals(expected.length, document.getNumberOfPages());
            var strip = new PDFTextStripper();
            for (int i = 0; i < expected.length; i++) {
                strip.setStartPage(i + 1);
                strip.setEndPage(i + 1);
                String text = strip.getText(document);
                assertTrue(text.contains(expected[i]), form.id + " page " + (i + 1));
                if (form.birth()) {
                    assertTrue(text.contains("Nursing"));
                    assertTrue(text.contains("18:05"));
                    assertTrue(text.contains("29/08/2026"));
                    assertTrue(text.contains("Indication"));
                    assertTrue(text.contains("Other"));
                }
                if (form == NativeRowForm.COUNSELING) {
                    assertTrue(text.contains("Clinic"));
                    assertTrue(text.contains("29/08/2026"));
                }
            }
        }
    }

    @Test
    void uncheckedAndNullDoNotProduceAClinicalMark() throws IOException {
        int checked = ticks("1");
        assertTrue(checked > 0);
        assertEquals(0, ticks("0"));
        assertEquals(0, ticks(null));
        assertThrows(IOException.class, () -> ticks("2"));
    }

    private static int ticks(String value) throws IOException {
        var row = new HashMap<String, String>();
        row.put("threatened", value);
        try (var doc = Loader.loadPDF(NativeRowPdf.render(data(NativeRowForm.MENTAL_1, row)))) {
            String text = new PDFTextStripper().getText(doc);
            return (int) text.codePoints().filter(c -> c == 0x2715).count();
        }
    }

    @Test
    void oversizedNarrativeFailsRatherThanPrintingOnlyTheFirstPart() {
        var snapshot = data(NativeRowForm.MENTAL_1, Map.of("facts", "clinical narrative\n".repeat(100)));
        assertThrows(IOException.class, () -> NativeRowPdf.render(snapshot));
    }

    @Test
    void longInvoiceValuesKeepTheirLabelsAndCompleteTextOnTheContinuation() throws IOException {
        var labels = Map.of("invoiceTo", "Invoice recipient", "invoiceRef", "Reference",
                "serviceType", "Service", "signature", "Signature", "c_address", "Patient address",
                "c_address2", "City, province and postal code", "c_phone", "Patient telephone",
                "c_phn", "Patient health number");
        var row = new HashMap<String, String>();
        labels.forEach((key, label) -> row.put(key, "W".repeat(120) + " END" + key));
        try (var pdf = Loader.loadPDF(NativeRowPdf.render(data(NativeRowForm.INVOICE, row)))) {
            assertTrue(pdf.getNumberOfPages() >= 2);
            var strip = new PDFTextStripper();
            strip.setEndPage(1);
            String original = strip.getText(pdf);
            strip.setStartPage(2);
            strip.setEndPage(pdf.getNumberOfPages());
            String continuation = strip.getText(pdf).replaceAll("\\s+", "");
            labels.forEach((key, label) -> {
                assertTrue(original.contains(label + " - see attached continuation"), key);
                String expected = (label + row.get(key)).replace(" ", "");
                assertTrue(continuation.contains(expected), key);
                assertEquals(continuation.indexOf(expected), continuation.lastIndexOf(expected), key);
            });
        }
    }

    @Test
    void invoiceSingleLineFieldsRejectLineBreaksAndOutOfBoundsValues() {
        for (var invalid : List.of("Line\rbreak", "Line\nbreak", "W".repeat(1025))) {
            var snapshot = data(NativeRowForm.INVOICE, Map.of("invoiceTo", invalid));
            assertThrows(IOException.class, () -> NativeRowPdf.render(snapshot));
        }
    }

    @Test
    void newbornReportsRejectPagesOutsideTheThreeSheetGuide() {
        var saved = data(NativeRowForm.NEWBORN, Map.of());
        var snapshot = new NativeRowSnapshot(saved.form(), 19, 7, 8, saved.raw(), saved.details(),
                false, false, Map.of(), 0);
        assertThrows(IllegalArgumentException.class, () -> NativeRowPdf.render(snapshot));
    }


    @Test
    void selfAssessmentHasNoPrintCommandOrTemplate() {
        var snapshot = data(NativeRowForm.SELF_ASSESSMENT, Map.of());
        assertThrows(IllegalArgumentException.class, () -> NativeRowPdf.render(snapshot));
        assertFalse(snapshot.opening().context().containsKey("reportAction"));
    }
}
