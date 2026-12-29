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

import io.github.carlos_emr.carlos.app.mvc.PageDispatcherServlet;
import io.github.carlos_emr.carlos.app.mvc.ShippedServlets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the files the form pages load out of the webapp against the servlet mappings of
 * {@code web.xml}.
 *
 * <p>A file extension missing there is a 404: the page servlet gets the request and knows no page
 * of that name, even though the file is packaged and deployed. {@code formmmse.jsp} references
 * {@code MMSEpentagons.bmp} and {@code bmp} was absent once, so that image had never loaded — a
 * failure indistinguishable from the broken relative paths #3727 is about, and one that only shows
 * up against a running server.
 */
@DisplayName("Form static asset routing Tests")
@Tag("unit")
@Tag("form")
class FormStaticAssetRoutingUnitTest {

    private static final Path WEBAPP = Path.of("src/main/webapp");
    /** The address that showNotes() of a Rourke page opens, as the action of a form or in a window of its own. */
    private static final Pattern NOTES_ADDRESS = Pattern.compile(
            "function showNotes\\(\\) \\{[^}]*?(?:frm\\.action = \"|popPage\\(')([^\"']+\\.pdf)[\"']");

    @TempDir
    private static Path directory;
    private static ShippedServlets servlets;

    @BeforeAll
    static void start() throws Exception {
        servlets = ShippedServlets.start(directory);
    }

    @AfterAll
    static void stop() throws Exception {
        servlets.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/form/graphics/MMSEpentagons.bmp",
            "/form/graphics/checkmark.gif",
            "/form/graphics/caregiver/scale.png",
            "/form/graphics/functionVisualAid/some.jpg",
            // bmp and jpeg were the two missing extensions; without a case each, dropping one
            // again would leave the suite green.
            "/form/graphics/functionVisualAid/some.jpeg",
            "/form/print.css",
            "/form/formScripts.js",
    })
    @DisplayName("should let the file servlet answer for a form asset")
    void shouldServeFile_forFormAssetRequest(String path) throws Exception {
        assertThat(servlets.answering(path))
                .as("%s must be served as a static resource, not resolved as a page", path)
                .isEqualTo(ShippedServlets.FILES);
    }

    @Test
    @DisplayName("should still let the page servlet answer for an extensionless form address")
    void shouldAnswerWithPage_forExtensionlessFormAddress() throws Exception {
        // The guard on the guard: more file mappings must not take over the addresses the forms
        // are actually reached by.
        assertThat(servlets.answering("/form/formmmse")).isEqualTo(PageDispatcherServlet.NAME);
        assertThat(servlets.answering("/form/formlabreq07")).isEqualTo(PageDispatcherServlet.NAME);
    }

    @Test
    @DisplayName("should let the file servlet answer for every PDF packaged beside the forms")
    void shouldServeFile_forEveryPackagedNotesFile() throws Exception {
        List<String> notes;
        try (Stream<Path> files = Files.list(WEBAPP.resolve("form"))) {
            notes = files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".pdf")).toList();
        }
        assertThat(notes).containsExactlyInAnyOrder("Rourke2006_Notes.pdf", "Rourke2009_Notes.pdf",
                "Rourke2017_Ontario_English_Notes.pdf", "Rourke2020_Ontario_English_Notes.pdf");
        for (String name : notes) {
            assertThat(servlets.answering("/form/" + name)).as(name).isEqualTo(ShippedServlets.FILES);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/form/Rourke2006_Notes.pdf;jsessionid=FAKE",
            // Other spellings of the same address: the container undoes them before it chooses the servlet.
            "/form/Rourke2006_Notes%2Epdf",
            "/form/graphics/../Rourke2006_Notes.pdf",
    })
    @DisplayName("should let the file servlet answer for the notes however their address is written")
    void shouldServeFile_forOtherSpellingsOfTheNotesAddress(String address) throws Exception {
        assertThat(servlets.answering(address)).isEqualTo(ShippedServlets.FILES);
    }

    /** The notes ask nobody for a login, so no other address may be served like them. */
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
    })
    @DisplayName("should let the page servlet answer for every other PDF address")
    void shouldNotServeFile_forAnyOtherPdfAddress(String path) throws Exception {
        assertThat(servlets.answering(path))
                .as("%s must stay with the pages", path)
                .isEqualTo(PageDispatcherServlet.NAME);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/WEB-INF/Rourke2006_Notes.pdf",
            "/form/..;/WEB-INF/Rourke2006_Notes.pdf",
            "/form/%2e%2e/WEB-INF/Rourke2006_Notes.pdf",
    })
    @DisplayName("should let the container refuse an address that leads into WEB-INF")
    void shouldRefuseAddress_whenItLeadsIntoWebInf(String address) throws Exception {
        assertThat(servlets.answering(address)).isEqualTo("404");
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
    void shouldOpenThePackagedNotes_fromTheAddressOfThePage(String page, String route, String notes) throws Exception {
        String source = Files.readString(WEBAPP.resolve("WEB-INF/jsp/form/" + page + ".jsp"), StandardCharsets.UTF_8);
        Matcher address = NOTES_ADDRESS.matcher(source);
        assertThat(address.find()).as("%s opens its notes", page).isTrue();

        // A page with a <base> writes the context root there; without one the address starts at the page itself.
        URI base = URI.create("https://fixture.invalid/carlos/" + (source.contains("<base href=") ? "" : "form/" + route));
        String path = base.resolve(address.group(1)).getPath();
        assertThat(path).isEqualTo("/carlos/form/" + notes);
        assertThat(WEBAPP.resolve("form").resolve(notes)).isRegularFile();
        assertThat(servlets.answering(path.substring("/carlos".length()))).isEqualTo(ShippedServlets.FILES);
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
