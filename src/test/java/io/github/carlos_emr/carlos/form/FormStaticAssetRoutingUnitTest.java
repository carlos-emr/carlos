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
package io.github.carlos_emr.carlos.form;

import org.apache.struts2.RequestUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the image extensions the form pages serve out of the webapp against
 * {@code struts.action.excludePattern}.
 *
 * <p>An extension missing from that alternation is not a 404 from the container: Struts claims
 * the request, finds no action of that name and answers 404 itself, even though the file is
 * packaged and deployed. {@code formmmse.jsp} references {@code MMSEpentagons.bmp} and
 * {@code bmp} was absent, so that image had never loaded — a failure indistinguishable from the
 * broken relative paths #3727 is about, and one that only shows up against a running server.
 */
@DisplayName("Form static asset routing Tests")
@Tag("unit")
@Tag("form")
class FormStaticAssetRoutingUnitTest {

    private static final Path STRUTS_XML = Path.of("src/main/webapp/WEB-INF/classes/struts.xml");
    private static final Path WEBAPP = Path.of("src/main/webapp");
    /** The address that showNotes() of a Rourke page opens, as the action of a form or in a window of its own. */
    private static final Pattern NOTES_ADDRESS = Pattern.compile(
            "function showNotes\\(\\) \\{[^}]*?(?:frm\\.action = \"|popPage\\(')([^\"']+\\.pdf)[\"']");
    private static final Pattern EXCLUDE_CONSTANT = Pattern.compile(
            "<constant name=\"struts\\.action\\.excludePattern\" value=\"([^\"]+)\"\\s*/>");

    private static Pattern excludePattern() throws IOException {
        Matcher matcher = EXCLUDE_CONSTANT.matcher(Files.readString(STRUTS_XML, StandardCharsets.UTF_8));
        assertThat(matcher.find()).as("struts.xml declares struts.action.excludePattern").isTrue();
        return Pattern.compile(matcher.group(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/form/graphics/MMSEpentagons.bmp",
            "/carlos/form/graphics/MMSEpentagons.bmp",
            "/form/graphics/checkmark.gif",
            "/form/graphics/caregiver/scale.png",
            "/form/graphics/functionVisualAid/some.jpg",
            // bmp and jpeg are the two extensions this change adds; without a case each,
            // dropping one back out of the alternation would leave the suite green.
            "/form/graphics/functionVisualAid/some.jpeg",
            "/form/print.css",
            "/form/formScripts.js",
    })
    @DisplayName("should let a form asset bypass Struts and reach the container")
    void shouldBypassStruts_forFormAssetRequest(String path) throws IOException {
        assertThat(excludePattern().matcher(path).matches())
                .as("%s must be served as a static resource, not resolved as an action", path)
                .isTrue();
    }

    @Test
    @DisplayName("should still route an extensionless form action through Struts")
    void shouldRouteThroughStruts_forExtensionlessFormAction() throws IOException {
        // The guard on the guard: widening the alternation must not start excluding the
        // routes the forms are actually reached by.
        assertThat(excludePattern().matcher("/form/formmmse").matches()).isFalse();
        assertThat(excludePattern().matcher("/form/formlabreq07").matches()).isFalse();
    }

    @Test
    @DisplayName("should let every PDF packaged beside the forms reach the container")
    void shouldBypassStruts_forEveryPackagedNotesFile() throws IOException {
        Pattern excluded = excludePattern();
        try (Stream<Path> files = Files.list(WEBAPP.resolve("form"))) {
            assertThat(files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".pdf")))
                    .containsExactlyInAnyOrder("Rourke2006_Notes.pdf", "Rourke2009_Notes.pdf",
                            "Rourke2017_Ontario_English_Notes.pdf", "Rourke2020_Ontario_English_Notes.pdf")
                    .allMatch(name -> excluded.matcher("/form/" + name).matches());
        }
    }

    @Test
    @DisplayName("should let the notes reach the container when the address carries a session id")
    void shouldBypassStruts_whenTheNotesAddressCarriesASessionId() throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/form/Rourke2006_Notes.pdf;jsessionid=FAKE");
        request.setContextPath("/carlos");
        request.setServletPath("/form/Rourke2006_Notes.pdf");
        assertThat(excludePattern().matcher(RequestUtils.getUri(request)).matches()).isTrue();
    }

    /**
     * Struts 7.5 compares the pattern with the path the container decoded, so these are the names a request can have
     * there. The last ones are raw addresses: should Struts ever compare those again, the new part still refuses them.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "/form/Rourke2006_Notes",
            "/form/Rourke2006_NotesXpdf",
            "/form/Rourke2006_Notes.pdf/",
            "/form/Rourke2006_Notes.pdf.bak",
            "/form/Rourke2014_Notes.pdf",
            "/form/createpdf.pdf",
            "/form/other.pdf",
            "/form/formrourke2006p1",
            "/form/pharmaForms/Rourke2006_Notes.pdf",
            "/Rourke2006_Notes.pdf",
            "/documentManager/x.pdf",
            "/documentManager/Rourke2006_Notes.pdf",
            "/documentManager/form/Rourke2006_Notes.pdf",
            "/form/other.pdf/../x",
            "/form/Rourke2006_Notes.pdf/../formrourke2006p1",
            "/form/Rourke2006_Notes.pdf;jsessionid=FAKE",
            "/form/..;/WEB-INF/Rourke2006_Notes.pdf",
            "/form/%2e%2e/WEB-INF/Rourke2006_Notes.pdf",
    })
    @DisplayName("should keep every other PDF address with Struts")
    void shouldRouteThroughStruts_forAnyOtherPdfAddress(String path) throws IOException {
        assertThat(excludePattern().matcher(path).matches())
                .as("%s must stay with Struts", path)
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "formrourke2006p1, formrourke2006p1, Rourke2006_Notes.pdf",
            "formrourke2006p2, formrourke2006p2, Rourke2006_Notes.pdf",
            "formrourke2006p3, formrourke2006p3, Rourke2006_Notes.pdf",
            "formrourke2006p4, formrourke2006p4, Rourke2006_Notes.pdf",
            "formrourke2009complete, formrourke2009complete, Rourke2009_Notes.pdf",
            "formrourke2017complete, formrourke2017complete, Rourke2017_Ontario_English_Notes.pdf",
            "formrourke2020complete, formrourke2020complete, Rourke2020_Ontario_English_Notes.pdf",
            // After a save the same pages stand at this address.
            "formrourke2006p1, forwardname, Rourke2006_Notes.pdf",
            "formrourke2009complete, forwardname, Rourke2009_Notes.pdf",
            "formrourke2017complete, forwardname, Rourke2017_Ontario_English_Notes.pdf",
            "formrourke2020complete, forwardname, Rourke2020_Ontario_English_Notes.pdf",
    })
    @DisplayName("should open the packaged notes of the edition from its page")
    void shouldOpenThePackagedNotes_fromTheAddressOfThePage(String page, String route, String notes) throws IOException {
        String source = Files.readString(WEBAPP.resolve("WEB-INF/jsp/form/" + page + ".jsp"), StandardCharsets.UTF_8);
        Matcher address = NOTES_ADDRESS.matcher(source);
        assertThat(address.find()).as("%s opens its notes", page).isTrue();

        // A page with a <base> writes the context root there; without one the address starts at the page itself.
        URI base = URI.create("https://fixture.invalid/carlos/" + (source.contains("<base href=") ? "" : "form/" + route));
        String path = base.resolve(address.group(1)).getPath();
        assertThat(path).isEqualTo("/carlos/form/" + notes);
        assertThat(WEBAPP.resolve("form").resolve(notes)).isRegularFile();
        assertThat(excludePattern().matcher(path.substring("/carlos".length())).matches()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"formrourke2006p1", "formrourke2006p2", "formrourke2006p3", "formrourke2006p4", "formrourke2009complete"})
    @DisplayName("should ask for the notes with GET and without an answer of the form")
    void shouldSendNoAnswer_withTheRequestForTheNotes(String page) throws IOException {
        assertThat(Files.readString(WEBAPP.resolve("WEB-INF/jsp/form/" + page + ".jsp"), StandardCharsets.UTF_8))
                .contains("var frm = document.getElementById(\"frmPopUp\");")
                .containsOnlyOnce("id=\"frmPopUp\"")
                .contains("<form id=\"frmPopUp\" method=\"get\" action=\"\" target=\"_blank\"></form>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"formrourke2006p1", "formrourke2006p2", "formrourke2006p3", "formrourke2006p4", "formrourke2009complete",
            "formrourke2017complete", "formrourke2020complete"})
    @DisplayName("should open the notes beside the guide, whose answers may not be saved yet")
    void shouldLeaveTheGuideOpen_whenTheNotesOpen(String page) throws IOException {
        String source = Files.readString(WEBAPP.resolve("WEB-INF/jsp/form/" + page + ".jsp"), StandardCharsets.UTF_8);
        String notes = source.substring(source.indexOf("function showNotes()"));
        notes = notes.substring(0, notes.indexOf('}'));
        if (notes.contains("popPage(")) {
            assertThat(source).containsPattern("function popPage\\([^}]*window\\.open\\(");
        } else {
            assertThat(notes).contains("frm.submit();");
            assertThat(source).containsPattern("<form id=\"frmPopUp\"[^>]* target=\"_blank\"");
        }
    }
}
