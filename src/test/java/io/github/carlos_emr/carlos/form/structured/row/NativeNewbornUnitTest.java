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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.pdfservlet.FrmPDFServlet;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeNewbornUnitTest {
    private static final String DEFERRED_LABEL = "DEFERRED";
    private static final String DEFERRED_TEST = "ar2_9Test1a";
    private static final NativeRowForm ORIGINAL = NativeRowForm.NEWBORN;
    private static final NativeRowForm REVISED = NativeRowForm.NEWBORN_2008;

    private static Map<String, String> fresh(NativeRowForm form) {
        var chart = new Demographic(12, "Ada", "Example");
        chart.setYearOfBirth("1998");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("12");
        chart.setCity("Ottawa");
        return NativeRowPrefill.fresh(form, chart, null, LocalDate.of(2024, Month.FEBRUARY, 29));
    }

    private static NativeRowSnapshot open(NativeRowForm form, Map<String, String> raw, int page) {
        return new NativeRowSnapshot(form, 12, 0, 0, raw, Map.of(), false, false, Map.of(), page);
    }

    @Test
    void originalSharedFindingsAreOneAnswerButPageThreeProgressNotesAreIndependent() {
        var row = fresh(ORIGINAL);
        assertEquals("Ada Example", row.get("c_motherName"));
        assertEquals("2024-02-29", row.get("pg3_formDate"));
        var fields = bindings(ORIGINAL);
        var second = open(ORIGINAL, row, 2);
        var otherPage = Map.of("pg3_11List1", "wrong");
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, otherPage, "24"));
        var next = second.apply(fields, Map.of("pg2_11List1", "second", "ar2_13Abnormal1", "on",
                "ar2_13Comment1", "observed", "ar2_9Test1Time", "9:02:31"), "24");
        assertEquals("pg2", next.get("c_lastVisited"));
        var third = open(ORIGINAL, next, 3);
        assertNotEquals(third.fingerprint(), open(ORIGINAL, next, 2).fingerprint());
        assertEquals("09:02:31", third.opening().values().columns().get("ar2_9Test1Time_2"));
        assertTrue(third.opening().values().flags().get("ar2_13Abnormal1_2"));
        assertEquals("observed", third.opening().values().columns().get("ar2_13Comment1_2"));
        var result = third.apply(fields, Map.of("pg3_11List1", "third", "ar2_13Comment1_2", "followup"), "25");
        assertEquals("pg3", result.get("c_lastVisited"));
        assertEquals("second", result.get("pg2_11List1"));
        assertEquals("third", result.get("pg3_11List1"));
        assertEquals("followup", result.get("ar2_13Comment1"));
        assertEquals("observed", next.get("ar2_13Comment1"));
        assertEquals("09:02:31", result.get("ar2_9Test1Time"));
    }

    @Test
    void revisedScreeningAndExaminationSignaturesRemainDistinctAndHiddenDataSurvives() {
        var raw = fresh(REVISED);
        assertEquals("Example, Ada", raw.get("MothersName"));
        assertEquals("29/02/2024", raw.get("pg1_formDate"));
        raw.put("SIGNATUREPg2", "legacy");
        raw.put("AutopsyConsentedPg2", "2");
        var fields = bindings(REVISED);
        var first = open(REVISED, raw, 1).apply(fields, Map.of("Section8Date", "29/02/2024",
                "Section8Signature", "first"), "31");
        var second = open(REVISED, first, 2).apply(fields,
                Map.of("Section9Signature", "screening", "SIGNATURE", "exam"), "32");
        var third = open(REVISED, second, 3).apply(fields,
                Map.of("Section9SignaturePg3", "another", "SIGNATUREPg3", "final"), "33");
        assertEquals("first", third.get("Section8SIGNATURE"));
        assertEquals("29/02/2024", third.get("Section8DATE"));
        assertEquals("screening", third.get("Section9Signature"));
        assertEquals("exam", third.get("SIGNATURE"));
        assertEquals("another", third.get("Section9SignaturePg3"));
        assertEquals("final", third.get("SIGNATUREPg3"));
        assertEquals("legacy", third.get("SIGNATUREPg2"));
        assertEquals("2", third.get("AutopsyConsentedPg2"));
        var revision = open(REVISED, third, 2);
        var otherPage = Map.of("SIGNATUREPg2", "wrong");
        assertThrows(IllegalArgumentException.class, () -> revision.apply(fields, otherPage, "32"));
    }

    @Test
    void timeEditsAreNormalizedButUnknownImportedValuesAreVisibleAndCarriedForward() {
        var raw = fresh(ORIGINAL);
        var fields = bindings(ORIGINAL);
        raw.put("pg1_Time", "26:00:00");
        var page = open(ORIGINAL, raw, 1);
        assertTrue(page.opening().issues().containsKey("pg1_Time"));
        assertEquals("26:00:00", page.apply(fields, Map.of("pg1_bloodGrpRh", "O"), "91").get("pg1_Time"));
        assertEquals("07:13:00", page.apply(fields, Map.of("pg1_Time", "0713"), "91").get("pg1_Time"));
        assertNull(page.apply(fields, Map.of("pg1_Time", ""), "91").get("pg1_Time"));
        var invalidTime = Map.of("pg1_Time", "23:59:60");
        assertThrows(IllegalArgumentException.class, () -> page.apply(fields, invalidTime, "91"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"NEWBORN", "NEWBORN_2008"})
    void synchronizationUsesOnlyTheSevenApprovedValuesPerPage(NativeRowForm form) {
        var raw = fresh(form);
        var chart = new Demographic(12, "Other", "Name");
        chart.setHin("unrelated");
        var offered = NativeBirthWorkflow.offer(chart, raw);
        var snapshot = new NativeRowSnapshot(form, 12, 0, 0, raw, Map.of(), false, false, offered, 3);
        var sync = assertInstanceOf(Map.class, snapshot.opening().context().get("demographicSync"));
        assertEquals(21, sync.size());
        assertFalse(sync.containsValue("unrelated"));
        assertEquals("Other", sync.get("c_givenName_3"));
        assertEquals("Ada", snapshot.raw().get("c_givenName"));
        assertEquals("Other", snapshot.apply(bindings(form), Map.of("c_givenName_3", "Other"), "9").get("c_givenName"));
        var bindings = bindings(form);
        var editedName = Map.of("c_givenName_2", "wrong");
        assertThrows(IllegalArgumentException.class, () -> snapshot.apply(bindings, editedName, "9"));
    }

    private record Mark(int x, int y) implements Comparable<Mark> {
        @Override
        public int compareTo(Mark other) {
            int byRow = Integer.compare(y, other.y);
            return byRow == 0 ? Integer.compare(x, other.x) : byRow;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void deferredTestPrintsOneMarkOnlyWhenCheckedOnEitherContinuation(int page) throws IOException {
        var row = fresh(ORIGINAL);
        var key = page == 2 ? DEFERRED_TEST : "ar2_9Test1a_2";
        var fields = bindings(ORIGINAL);
        row.put(DEFERRED_TEST, null);
        assertDeferredMark(NativeRowPdf.render(open(ORIGINAL, row, page)), 43, false);
        var checked = open(ORIGINAL, row, page).apply(fields, Map.of(key, "on"), "24");
        var cleared = open(ORIGINAL, checked, page).apply(fields, Map.of(key, ""), "24");
        assertNull(row.get(DEFERRED_TEST));
        assertEquals("1", checked.get(DEFERRED_TEST));
        assertEquals("0", cleared.get(DEFERRED_TEST));
        assertDeferredMark(NativeRowPdf.render(open(ORIGINAL, checked, page)), 43, true);
        assertDeferredMark(NativeRowPdf.render(open(ORIGINAL, cleared, page)), 43, false);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void legacyPageImportKeepsTheDeferredLabelAndPrintsOnlySelectedMarks(int page) throws Exception {
        var servlet = new FrmPDFServlet() {
            byte[] print(boolean checked) throws Exception {
                var request = new MockHttpServletRequest();
                var actor = new LoggedInInfo();
                var provider = new Provider();
                provider.setFirstName("Ada");
                provider.setLastName("Example");
                actor.setLoggedInProvider(provider);
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
                request.setParameter("demographic_no", "12");
                request.setParameter("__template", "bcnewborn2");
                request.setParameter("__cfgfile", "bcnb2PrintCfgPg" + (page - 1));
                if (checked) request.setParameter(DEFERRED_TEST, "on");
                return generatePDFDocumentBytes(request, getServletContext(), new ByteArrayOutputStream(), 0).toByteArray();
            }
        };
        servlet.init(new MockServletConfig(new MockServletContext() {
            @Override
            public InputStream getResourceAsStream(String path) {
                return getClass().getResourceAsStream(path.substring("/WEB-INF/classes".length()));
            }
        }));
        // The legacy servlet imports the original scan into a slightly taller Letter page.
        assertDeferredMark(servlet.print(false), 45, false);
        assertDeferredMark(servlet.print(true), 45, true);
    }

    private static void assertDeferredMark(byte[] bytes, int baseline, boolean checked) throws IOException {
        var marks = new ArrayList<Mark>();
        try (var pdf = Loader.loadPDF(bytes)) {
            // The template labels the box even when it is empty. A second caption is not a mark.
            assertTrue(pdf.getPage(0).getAnnotations().isEmpty());
            String content = new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition glyph) {
                    int x = Math.round(glyph.getXDirAdj());
                    int y = Math.round(glyph.getYDirAdj());
                    if (x >= 107 && x <= 116 && y >= 34 && y <= 47 && "X".equals(glyph.getUnicode())) {
                        marks.add(new Mark(x, y));
                    }
                    super.processTextPosition(glyph);
                }
            }.getText(pdf);
            assertTrue(content.contains(DEFERRED_LABEL));
            assertEquals(content.indexOf(DEFERRED_LABEL), content.lastIndexOf(DEFERRED_LABEL));
        }
        assertEquals(checked ? List.of(new Mark(109, baseline)) : List.of(), marks);
    }

    // The 2008 scan prints No on the left and Yes on the right. Exercise
    // independent true, false, blank and conflicting history for every row.
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void stillbirthAnswersPrintInTheLabelledBoxesWithoutChangingHistory(int phase) throws IOException {
        var raw = fresh(REVISED);
        var rows = List.of("Macerated", "IUGR", "RetroplacentalClot", "EvidenceofAnemia",
                "AutopsyConsented", "ObviousAnomaly");
        var baselines = List.of(657, 666, 676, 685, 694, 704);
        var expected = new ArrayList<Mark>();
        for (int i = 0; i < rows.size(); i++) {
            var prefix = "Section7" + rows.get(i);
            int pair = (phase + i) % 4;
            boolean no = pair == 1 || pair == 3;
            boolean yes = pair == 2 || pair == 3;
            raw.put(prefix + "No", no ? "1" : "0");
            raw.put(prefix + "Yes", yes ? "1" : "0");
            if (no) expected.add(new Mark(197, baselines.get(i)));
            if (yes) expected.add(new Mark(214, baselines.get(i)));
        }
        var original = new HashMap<>(raw);
        var actual = new ArrayList<Mark>();
        try (var pdf = Loader.loadPDF(NativeRowPdf.render(open(REVISED, raw, 1)))) {
            assertEquals(1, pdf.getNumberOfPages());
            new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition glyph) {
                    int x = Math.round(glyph.getXDirAdj());
                    int y = Math.round(glyph.getYDirAdj());
                    if (x >= 190 && x <= 225 && y >= 651 && y <= 709 && "X".equals(glyph.getUnicode())) {
                        actual.add(new Mark(x, y));
                    }
                    super.processTextPosition(glyph);
                }
            }.getText(pdf);
        }
        assertEquals(expected, actual.stream().sorted().toList());
        assertEquals(original, raw);
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"NEWBORN", "NEWBORN_2008"})
    void everyReportContainsItsOwnPageEvenWhenThePrintedTemplateIsShared(NativeRowForm form) throws IOException {
        var row = fresh(form);
        for (var field : form.controls.values()) row.put(field.name(), field.flag() ? "1" : "AB");
        row.put("c_city", "Ottawa");
        if (form == ORIGINAL) {
            row.put("pg1_Signature", "PageOne");
            row.put("pg2_11List1", "PageTwo");
            row.put("pg3_11List1", "PageThree");
        } else {
            row.put("Section8SIGNATURE", "PageOne");
            row.put("SIGNATURE", "PageTwo");
            row.put("SIGNATUREPg3", "PageThree");
            row.put("Section16Text", "LineOne\nLineTwo");
            row.put("ProblemsrequiringFollowupPg3", "NoteOne\nNoteTwo");
        }
        for (int page = 1; page <= 3; page++) {
            byte[] pdf = NativeRowPdf.render(open(form, row, page));
            try (var document = Loader.loadPDF(pdf)) {
                assertEquals(1, document.getNumberOfPages());
                if (form == ORIGINAL && page > 1) {
                    var catalogue = document.getDocumentCatalog().getCOSObject();
                    var acroForm = catalogue.getCOSDictionary(org.apache.pdfbox.cos.COSName.ACRO_FORM);
                    assertNotNull(acroForm);
                    assertNotNull(acroForm.getCOSArray(org.apache.pdfbox.cos.COSName.FIELDS));
                }
                String content = new PDFTextStripper().getText(document);
                assertTrue(content.contains("Ottawa"));
                assertEquals(page == 1, content.contains("PageOne"));
                assertEquals(page == 2, content.contains("PageTwo"));
                assertEquals(page == 3, content.contains("PageThree"));
                if (form == REVISED && page == 2) assertTrue(content.contains("LineTwo"));
                if (form == REVISED && page == 3) assertTrue(content.contains("NoteTwo"));
                if (form == ORIGINAL && page > 1) assertTrue(content.contains(DEFERRED_LABEL));
            }
        }
    }
}
