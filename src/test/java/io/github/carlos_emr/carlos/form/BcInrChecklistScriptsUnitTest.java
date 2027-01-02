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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BC-INR and Chart Checklist carried the Labour and Birth Summary's date and time checks, which name fields these forms
 * do not have: every Save threw a TypeError and the form posted with none of its own dates checked (finding 429).
 * BC-INR's Print also ended in {@code return false()}, which throws after printing (finding 428).
 *
 * @since 2026-10-18
 */
@DisplayName("BC-INR and Chart Checklist Save and Print scripts")
@Tag("unit")
@Tag("form")
class BcInrChecklistScriptsUnitTest {

    private static final Path FORM_DIR = Path.of("src/main/webapp/WEB-INF/jsp/form");
    private static final Path SCRIPT = Path.of("src/main/webapp/js/form/carlosBcPerinatalOther.js");
    private static final Path ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/form/web/BcPerinatalOtherFormPageAssembler.java");

    private static String page(String name) throws IOException {
        return Files.readString(FORM_DIR.resolve(name), StandardCharsets.UTF_8);
    }

    private static String script() throws IOException {
        return Files.readString(SCRIPT, StandardCharsets.UTF_8);
    }

    /** The body of a {@code function name(form) { ... }} block, up to its closing brace at the same indent. */
    private static String function(String source, String name) {
        Matcher matcher = Pattern.compile("\\n(\\s*)function " + name + "\\([^)]*\\) \\{\\n(.*?)\\n\\1\\}", Pattern.DOTALL).matcher(source);
        assertThat(matcher.find()).as("function %s()", name).isTrue();
        return matcher.group(2);
    }

    /** The body of a {@code if (mode === '<mode>') { ... }} branch inside {@code checkAllDates()}. */
    private static String modeBranch(String body, String mode) {
        Matcher matcher = Pattern.compile(
                "(^|\\n)([ \\t]*)if \\(mode === '" + Pattern.quote(mode) + "'\\) \\{\\n(.*?)\\n\\2\\}",
                Pattern.DOTALL).matcher(body);
        assertThat(matcher.find()).as("checkAllDates() branch for mode %s", mode).isTrue();
        return matcher.group(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"formbcinr.jsp", "formbcclientchartchecklist.jsp"})
    void shouldCheckOnlyTheFormsOwnFields_inTheSaveChecks(String name) throws IOException {
        String jsp = page(name);
        String js = script();
        String mode = "formbcinr.jsp".equals(name) ? "inr" : "checklist";
        assertThat(jsp).contains("<carlos:script src=\"/js/form/carlosBcPerinatalOther.js\" defer=\"defer\"/>",
                "data-date-mode=\"${carlos:forHtmlAttribute(page.dateMode)}\"");
        assertThat(Files.readString(ASSEMBLER, StandardCharsets.UTF_8)).contains("\"" + mode + "\"");

        String dateBranch = modeBranch(function(js, "checkAllDates"), mode);
        assertThat(dateBranch).as("%s checkAllDates()", mode).doesNotContain("birFHR", "birTimeDate", "birTimeHour");

        String timeBody = function(js, "checkAllTimes");
        assertThat(timeBody).as("%s checkAllTimes()", mode)
                .contains("if (mode !== 'birthsummo' && mode !== 'birthsummo2008') {\n            return true;\n        }");
    }

    @ParameterizedTest
    @ValueSource(strings = {"formbcinr.jsp", "formbcclientchartchecklist.jsp"})
    void shouldCheckTheDateBoxes_byTheFormsOwnNames(String name) throws IOException {
        String mode = "formbcinr.jsp".equals(name) ? "inr" : "checklist";
        String expectedPattern = "inr".equals(mode) ? "/^(date|repeat)/.test(" : "/^(date|pg1_formDate$)/.test(";
        String dateBranch = modeBranch(function(script(), "checkAllDates"), mode);
        assertThat(dateBranch).contains("valDate(element, invalidPrefix)")
                .contains("form.elements")
                .contains(expectedPattern);
    }

    @Test
    void shouldEndTheInrPrintButtons_withoutCallingFalse() throws IOException {
        String jsp = page("formbcinr.jsp").replaceAll("(?s)<!--.*?-->", "");
        assertThat(jsp).doesNotContain("return false()").contains("data-on-click=\"bcPerinatal.print\"");
        assertThat(script().replaceAll("\\s+", " "))
                .contains("'bcPerinatal.print': (_control, event) => { event.preventDefault(); window.print(); }");
    }
}
