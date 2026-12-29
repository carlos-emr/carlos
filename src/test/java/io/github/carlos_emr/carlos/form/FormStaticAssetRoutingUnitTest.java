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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the image extensions the form pages serve out of the webapp against
 * {@code struts.action.excludePattern}.
 *
 * <p>An extension missing from that alternation is not a 404 from the container: Struts claims
 * the request, finds no action of that name and answers 404 itself, even though the file is
 * packaged and deployed. {@code bmp} was absent once, so the only bmp of the forms had never
 * loaded — a failure indistinguishable from the broken relative paths #3727 is about, and one that
 * only shows up against a running server. The pictures of the forms now travel with their packages;
 * the rule is about the extensions, so the names here are examples.
 */
@DisplayName("Form static asset routing Tests")
@Tag("unit")
@Tag("form")
class FormStaticAssetRoutingUnitTest {

    private static final Path STRUTS_XML = Path.of("src/main/webapp/WEB-INF/classes/struts.xml");
    private static final Path WEBAPP = Path.of("src/main/webapp");
    private static final Pattern EXCLUDE_CONSTANT = Pattern.compile(
            "<constant name=\"struts\\.action\\.excludePattern\" value=\"([^\"]+)\"\\s*/>");

    private static Pattern excludePattern() throws IOException {
        Matcher matcher = EXCLUDE_CONSTANT.matcher(Files.readString(STRUTS_XML, StandardCharsets.UTF_8));
        assertThat(matcher.find()).as("struts.xml declares struts.action.excludePattern").isTrue();
        return Pattern.compile(matcher.group(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/form/pictures/example.bmp",
            "/carlos/form/pictures/example.bmp",
            "/form/pictures/example.gif",
            "/form/pictures/nested/example.png",
            "/form/pictures/nested/example.jpg",
            // bmp and jpeg are the two extensions this change adds; without a case each,
            // dropping one back out of the alternation would leave the suite green.
            "/form/pictures/nested/example.jpeg",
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

    /**
     * Struts 7.5 compares the pattern with the path the container decoded, so these are the names a request can have
     * there. The last ones are raw addresses: should Struts ever compare those again, the new part still refuses them.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "/form/Rourke2006_Notes.pdf",
            "/form/Rourke2020_Ontario_English_Notes.pdf",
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
    @DisplayName("should keep every PDF address under the forms with Struts")
    void shouldRouteThroughStruts_forAnyOtherPdfAddress(String path) throws IOException {
        assertThat(excludePattern().matcher(path).matches())
                .as("%s must stay with Struts", path)
                .isFalse();
    }
}
