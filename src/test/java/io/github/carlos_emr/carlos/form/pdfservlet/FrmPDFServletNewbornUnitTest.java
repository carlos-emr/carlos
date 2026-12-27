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
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Print of the original newborn page, which clinics without the installed form still use. */
@Tag("form")
class FrmPDFServletNewbornUnitTest {
    private static final String DEFERRED_LABEL = "DEFERRED";
    private static final String DEFERRED_TEST = "ar2_9Test1a";

    private static final int NO = 197;
    private static final int YES = 214;

    private record Mark(int x, int y) { }

    /** The rows of section 7 of the 2008 page, from the top, with the height of their line on the paper. */
    private static final List<String> STILLBIRTH_ROWS = List.of("Macerated", "IUGR", "RetroplacentalClot", "EvidenceofAnemia",
            "AutopsyConsented", "ObviousAnomaly");
    private static final List<Integer> STILLBIRTH_LINES = List.of(657, 666, 676, 685, 694, 704);

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void legacyPageImportKeepsTheDeferredLabelAndPrintsOnlySelectedMarks(int page) throws Exception {
        String config = "bcnb2PrintCfgPg" + (page - 1);
        // The legacy servlet imports the original scan into a slightly taller Letter page.
        assertDeferredMark(print("bcnewborn2", config, Set.of()), 45, false);
        assertDeferredMark(print("bcnewborn2", config, Set.of(DEFERRED_TEST)), 45, true);
    }

    /**
     * The 2008 scan has No on the left and Yes on the right. Each phase gives the six rows another mix of blank, No, Yes and both ticked, as
     * an old record can have them.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void shouldPrintStillbirthAnswers_inTheBoxOfTheirWord(int phase) throws Exception {
        var ticked = new TreeSet<String>();
        var expected = new ArrayList<Mark>();
        for (int row = 0; row < STILLBIRTH_ROWS.size(); row++) {
            String name = "Section7" + STILLBIRTH_ROWS.get(row);
            int mix = (phase + row) % 4;
            if (mix == 1 || mix == 3) {
                ticked.add(name + "No");
                expected.add(new Mark(NO, STILLBIRTH_LINES.get(row)));
            }
            if (mix == 2 || mix == 3) {
                ticked.add(name + "Yes");
                expected.add(new Mark(YES, STILLBIRTH_LINES.get(row)));
            }
        }
        var printed = new ArrayList<Mark>();
        try (var pdf = Loader.loadPDF(print("bcNewBorn2008pg1", "bcNB2008PrintCfgPg1", ticked))) {
            assertEquals(1, pdf.getNumberOfPages());
            new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition glyph) {
                    int x = Math.round(glyph.getXDirAdj());
                    int y = Math.round(glyph.getYDirAdj());
                    if (x >= 185 && x <= 230 && y >= 645 && y <= 712 && "X".equals(glyph.getUnicode())) printed.add(new Mark(x, y));
                    super.processTextPosition(glyph);
                }
            }.getText(pdf);
        }
        printed.sort(Comparator.comparingInt(Mark::y).thenComparingInt(Mark::x));
        assertEquals(expected, printed);
    }

    /** Prints one page as the button of the original page does: the names of the ticked boxes arrive with the value "on". */
    private static byte[] print(String template, String config, Set<String> ticked) throws Exception {
        var servlet = new FrmPDFServlet() {
            byte[] print() throws Exception {
                var request = new MockHttpServletRequest();
                var actor = new LoggedInInfo();
                var provider = new Provider();
                provider.setFirstName("Ada");
                provider.setLastName("Example");
                actor.setLoggedInProvider(provider);
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
                request.setParameter("demographic_no", "12");
                request.setParameter("__template", template);
                request.setParameter("__cfgfile", config);
                ticked.forEach(name -> request.setParameter(name, "on"));
                return generatePDFDocumentBytes(request, getServletContext(), new ByteArrayOutputStream(), 0).toByteArray();
            }
        };
        servlet.init(new MockServletConfig(new MockServletContext() {
            @Override
            public InputStream getResourceAsStream(String path) {
                return getClass().getResourceAsStream(path.substring("/WEB-INF/classes".length()));
            }
        }));
        return servlet.print();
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
}
