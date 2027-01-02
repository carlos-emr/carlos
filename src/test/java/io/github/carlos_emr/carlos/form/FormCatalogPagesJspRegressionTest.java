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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source checks for the form-catalog defects fixed together: the CESD return link (issue #4591), the Rourke 2006
 * reopen (the Rourke 2006 part of issue #4595) and the ALPHA page (issue #4590).
 *
 * @since 2026-10-22
 */
@DisplayName("Form catalog page regressions")
@Tag("unit")
@Tag("form")
class FormCatalogPagesJspRegressionTest {

    private static final Path FORM_JSPS = Path.of("src/main/webapp/WEB-INF/jsp/form");
    private static final Path FORM_WEB = Path.of("src/main/java/io/github/carlos_emr/carlos/form/web");
    /** The page a form's Save redirects back to, posted as the hidden {@code form_link}. */
    private static final Pattern FORM_LINK = Pattern.compile(
            "<input\\s+type=\"hidden\"\\s+name=\"form_link\"\\s+value=\"(?:<carlos:encode\\s+value=\"([^\"]+)\"[^>]*/>|([^\"]+))\"|String formLink = \"([^\"]+)\"");
    private static final Pattern ASSEMBLER_JSP_LINK = Pattern.compile("\"(form[A-Za-z0-9_]+\\.jsp)\"");

    private static String read(String page) throws IOException {
        return Files.readString(FORM_JSPS.resolve(page), StandardCharsets.UTF_8);
    }

    private static String readAssembler(String name) throws IOException {
        return Files.readString(FORM_WEB.resolve(name), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should name an existing page in every form's return link")
    void shouldNameExistingPage_inEveryFormLink() throws IOException {
        // CESD posted formCDSD.jsp, so every Save ended on a 404 after storing the row (issue #4591).
        List<String> missing = new ArrayList<>();
        int links = 0;
        try (Stream<Path> pages = Files.walk(FORM_JSPS)) {
            for (Path page : (Iterable<Path>) pages.filter(path -> path.toString().endsWith(".jsp"))::iterator) {
                Matcher link = FORM_LINK.matcher(Files.readString(page, StandardCharsets.UTF_8));
                while (link.find()) {
                    links++;
                    String target = link.group(1) != null ? link.group(1)
                            : (link.group(2) != null ? link.group(2) : link.group(3));
                    if (target.contains("page.link")) {
                        if (!Files.isRegularFile(page)) {
                            missing.add(FORM_JSPS.relativize(page) + " -> " + target);
                        }
                    } else if (!Files.isRegularFile(FORM_JSPS.resolve(target))) {
                        missing.add(FORM_JSPS.relativize(page) + " -> " + target);
                    }
                }
            }
        }
        try (Stream<Path> assemblers = Files.list(FORM_WEB)) {
            for (Path assembler : (Iterable<Path>) assemblers.filter(path -> path.toString().endsWith(".java"))::iterator) {
                Matcher target = ASSEMBLER_JSP_LINK.matcher(Files.readString(assembler, StandardCharsets.UTF_8));
                while (target.find()) {
                    if (!Files.isRegularFile(FORM_JSPS.resolve(target.group(1)))) {
                        missing.add(FORM_WEB.relativize(assembler) + " -> " + target.group(1));
                    }
                }
            }
        }
        assertThat(links).as("form pages declaring a return link").isGreaterThan(20);
        assertThat(missing).as("return links naming no page").isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formConsultant.jsp", "formmhreferral.jsp", "formmhassessment.jsp", "formmhoutcome.jsp",
            "formDischargeSummary.jsp", "formDischargeSummaryPrint.jsp"})
    @DisplayName("should keep the session provider's leading zeros for clinical form lookups")
    void shouldRetainProviderIdentifier_whenReadingSessionUser(String page) throws IOException {
        assertThat(read(page)).doesNotContain("Integer.parseInt(provNo)", "<%=provNo%>");
        String assembler = switch (page) {
            case "formConsultant.jsp" -> readAssembler("ClinicalPartAFormPageAssembler.java");
            case "formmhreferral.jsp", "formmhassessment.jsp", "formmhoutcome.jsp" ->
                    readAssembler("MentalHealthFormPageAssembler.java");
            default -> readAssembler("RhAndGrowthFormPageAssembler.java");
        };
        assertThat(assembler).contains("getLoggedInProviderNo()").doesNotContain("Integer.parseInt(provNo)");
    }

    @Test
    @DisplayName("should return CESD to its own page after Save")
    void shouldReturnToCesdPage_afterSave() throws IOException {
        assertThat(read("formCESD.jsp"))
                .contains("<input type=\"hidden\" name=\"form_link\" value=\"${carlos:forHtmlAttribute(page.link)}\"/>")
                .doesNotContain("formCDSD");
        assertThat(readAssembler("RehabStudyPartAFormPageAssembler.java"))
                .contains("\"formCESD\"", "new FormPageViewModel(view + \".jsp\"")
                .doesNotContain("formCDSD");
    }

    @Test
    @DisplayName("should encode every saved ALPHA text value")
    void shouldEncodeSavedText_onAlphaPage() throws IOException {
        // The page never opened before FrmAlphaRecord existed (issue #4590); once it does, a stored value with a quote,
        // < or </textarea> must come back as typed rather than end the attribute or the box.
        String source = read("formalpha.jsp");
        assertThat(source).doesNotContain("props.getProperty");
        assertThat(source).contains(
                "><carlos:encode value=\"${page.valueOrDefault('socialSupport', '')}\"/></textarea>",
                "value=\"<carlos:encode value=\"${page.valueOrDefault('other1Name', '')}\" context=\"htmlAttribute\"/>\"");
    }

    @Test
    @DisplayName("should not link the ALPHA stylesheet that was never shipped")
    void shouldNotLinkMissingStylesheet_onAlphaPage() throws IOException {
        assertThat(read("formalpha.jsp")).doesNotContain("alphaStyle.css");
        assertThat(Path.of("src/main/webapp/form/alphaStyle.css")).doesNotExist();
    }
}
