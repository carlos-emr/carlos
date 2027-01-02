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
package io.github.carlos_emr.carlos.prescript;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins how {@code rx/Preview2.jsp} turns the clinic header's {@code <br>} joins into the line
 * breaks the PDF servlet renders.
 *
 * <p>The header is composed as {@code name<br>address<br>city   postal} and handed to the servlet
 * through the hidden {@code clinicName} input. That input's value is a tag ATTRIBUTE, and the JSP
 * specification unescapes {@code \\} to {@code \} inside attribute values before the scriptlet is
 * compiled — so the former {@code replaceAll("(<br>)", "\\\n")} reached Java as {@code "\\n"}, a
 * replacement string of backslash + n, which regex replacement reads as an escaped literal
 * {@code n}. Every faxed prescription rendered its clinic header as one glued line
 * ({@code ClinicnAddressnCity}). A literal {@link String#replace(CharSequence, CharSequence)} with
 * a plain {@code "\n"} has no second escaping layer to fall through.</p>
 *
 * <p>The browser check {@code scripts/rx-fax-record-binding-playwright-checks.js} asserts the
 * rendered result on a packaged install; this test keeps the source from regressing between runs.</p>
 *
 * @since 2026-09-05
 */
@DisplayName("Rx preview clinic header asset regressions")
@Tag("unit")
@Tag("prescription")
class RxPreviewClinicHeaderAssetRegressionTest {

    private static final Path PREVIEW2_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "rx", "Preview2.jsp");
    private static final Path CARLOSRX_PREVIEW2_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "carlosrx", "Preview2.jsp");
    private static final Path VIEW_SCRIPT2_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "rx", "ViewScript2.jsp");
    private static final Path CARLOSRX_VIEW_SCRIPT2_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "carlosrx", "ViewScript2.jsp");
    private static final Path RX_VIEW_SCRIPT_JS =
            Path.of("src", "main", "webapp", "js", "rx", "viewScript.js");
    private static final Path CARLOSRX_VIEW_SCRIPT_JS =
            Path.of("src", "main", "webapp", "js", "carlosrx", "viewScript.js");
    private static final Path PREVIEW_ASSEMBLER = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "prescript", "web",
            "RxPreviewViewModelAssembler.java");
    private static final Path VIEW_SCRIPT_ASSEMBLER = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "prescript", "web",
            "RxViewScriptViewModelAssembler.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The page without its JSP comments, so a fix explained in a comment cannot satisfy or fail an assertion. */
    private static String executableJsp(String page) {
        return page.replaceAll("(?s)<%--.*?--%>", "");
    }

    @Test
    @DisplayName("should resolve both satellite address label bundles from the supported browser language")
    void shouldResolveSatelliteLabels_whenPrimaryBrowserLanguageIsUnsupported() throws IOException {
        String assembler = read(VIEW_SCRIPT_ASSEMBLER);
        String rxPage = executableJsp(read(VIEW_SCRIPT2_JSP));
        String carlosRxPage = executableJsp(read(CARLOSRX_VIEW_SCRIPT2_JSP));

        assertThat(assembler)
                .doesNotContain("getBundle(\"oscarResources\", request.getLocale())")
                .contains("LocaleUtils.getBundle(LocaleUtils.resolveBundleLocale(request))")
                .contains("if (multisites)")
                .contains("clinicSatelliteName");
        assertThat(rxPage).doesNotContain("getBundle(\"oscarResources\", request.getLocale())");
        assertThat(carlosRxPage).doesNotContain("getBundle(\"oscarResources\", request.getLocale())");
    }

    @Test
    void shouldRenderReadOnlyNotesFromTheSameSnapshot_whenThePreviewIsVoided() throws IOException {
        String assembler = read(PREVIEW_ASSEMBLER);
        String preview = executableJsp(read(CARLOSRX_PREVIEW2_JSP));
        String controlsJsp = executableJsp(read(CARLOSRX_VIEW_SCRIPT2_JSP));
        String controlsJs = read(CARLOSRX_VIEW_SCRIPT_JS);

        assertThat(assembler).contains("previewSnapshot.comment()", "reprintEntry.comment()");
        assertThat(preview).contains("<c:when test=\"${preview.hasVoidedOrder}\">",
                "<carlos:encode value=\"${preview.historyComment}\" context=\"html\"/>");
        assertThat(controlsJsp).contains("/js/carlosrx/viewScript.js");
        assertThat(controlsJs)
                .contains("if (notes) {\n                notes.readOnly = true;\n            }")
                .contains("function addNotes() {\n        if (!window.hasPreview) {\n            return false;\n        }");
    }

    @Test
    void shouldLeaveLineEndingsToFormSubmission_whenReprintingSavedNotes() throws IOException {
        String controlsJsp = executableJsp(read(CARLOSRX_VIEW_SCRIPT2_JSP));
        String controlsJs = read(CARLOSRX_VIEW_SCRIPT_JS);

        assertThat(controlsJsp).contains("/js/carlosrx/viewScript.js");
        assertThat(controlsJs)
                .contains("notesInput.value = initialComment;")
                .doesNotContain("initialComment.replace(", "additNotesInput.value =");
    }

    @Test
    void shouldPreserveEncodedSatelliteFields_onPrintAndFaxWire() throws IOException {
        String assembler = read(VIEW_SCRIPT_ASSEMBLER);
        String rxPage = executableJsp(read(VIEW_SCRIPT2_JSP));
        String rxJs = read(RX_VIEW_SCRIPT_JS);
        String carlosRxJs = read(CARLOSRX_VIEW_SCRIPT_JS);

        assertThat(assembler)
                .contains("RxSatelliteClinicAddress.html(", "config.put(\"satelliteAddresses\", vecAddressHtml);")
                .doesNotContain("unescapeHtml4");
        assertThat(rxPage)
                .contains("data-config=\"${carlos:forHtmlAttribute(viewScript.configJson)}\"", "/js/rx/viewScript.js")
                .doesNotContain("unescapeHtml4");
        assertThat(rxJs).contains("scAddress = encodeURIComponent(satelliteAddresses[idx]);");
        assertThat(carlosRxJs).contains("scAddress = encodeURIComponent(satelliteAddresses[idx]);");
    }

    @Test
    @DisplayName("should convert the clinic header's <br> joins with a literal newline, not a regex replacement")
    void shouldConvertHeaderBreaks_withLiteralNewline() throws IOException {
        String assembler = read(PREVIEW_ASSEMBLER);
        String rxPreview = executableJsp(read(PREVIEW2_JSP));
        String carlosRxPreview = executableJsp(read(CARLOSRX_PREVIEW2_JSP));

        assertThat(assembler)
                .as("clinicTitleHidden is assembled with literal newlines for the PDF servlet")
                .contains("String clinicTitleHidden = (clinicDisplayName + \"\\n\"")
                .contains("provider.getClinicAddress(), \"\") + \"\\n\"");
        assertThat(assembler.replaceAll("\\s+", ""))
                .doesNotContain("replaceAll(\"(<br>)\"");
        assertThat(rxPreview)
                .as("clinicName hidden input is bound directly from clinicTitleHidden")
                .contains("<input type=\"hidden\" name=\"clinicName\" value=\"${carlos:forHtmlAttribute(preview.clinicTitleHidden)}\"/>");
        assertThat(carlosRxPreview)
                .contains("<input type=\"hidden\" name=\"clinicName\" value=\"${carlos:forHtmlAttribute(preview.clinicTitleHidden)}\"/>");
        // Whitespace-insensitive: the regex form must not come back in any layout. Inside a JSP
        // attribute, \\\n compiles to a replacement of backslash + n, i.e. the letter n.
        assertThat(rxPreview.replaceAll("\\s+", ""))
                .doesNotContain("clinicTitle.replaceAll(\"(<br>)\"");
        assertThat(carlosRxPreview.replaceAll("\\s+", ""))
                .doesNotContain("clinicTitle.replaceAll(\"(<br>)\"");
    }
}
