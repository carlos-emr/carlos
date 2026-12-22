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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Print of the original newborn page, which clinics without the installed form still use. */
@Tag("form")
class FrmPDFServletNewbornUnitTest {
    private static final String DEFERRED_LABEL = "DEFERRED";
    private static final String DEFERRED_TEST = "ar2_9Test1a";

    private record Mark(int x, int y) { }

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
}
