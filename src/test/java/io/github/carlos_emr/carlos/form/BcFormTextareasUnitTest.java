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
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The BC form pages (BC-AR, BC-AR 2007 and 2012, the Labour and Birth Summary and the Birth Summary 2008, BC-NewBorn
 * and BC-NewBorn 2008) show a saved form's notes in textareas. They printed the stored text with a space before and
 * after it, so every reopen and save added two spaces (#4968). Each textarea that shows a stored value must now
 * show exactly that value: encoded, and with nothing between the tags and the value.
 *
 * @since 2026-10-18
 */
@DisplayName("BC form textareas show their stored text exactly")
@Tag("unit")
@Tag("form")
class BcFormTextareasUnitTest {

    private static final Path FORM_DIR = Path.of("src/main/webapp/WEB-INF/jsp/form");

    /** A textarea element; the start tag may hold scriptlets and tags inside its attribute values. */
    private static final Pattern TEXTAREA = Pattern.compile("<textarea\\b.*?</textarea>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    /** How a textarea shows a stored value: encoded, directly between the start tag and the end tag. */
    private static final Pattern EXACT = Pattern.compile(
            ">(?:<carlos:encode value='<%= props\\.getProperty\\(\"[^\"]+\", \"[^\"]*\"\\) %>'/>"
                    + "|<%= UtilMisc\\.htmlEscape\\(props\\.getProperty\\(\"[^\"]+\", \"[^\"]*\"\\)\\) %>"
                    + "|<carlos:encode value=\"\\$\\{page\\.(?:val\\('[^']+'\\)|values\\['[^']+'\\]|values\\.[A-Za-z0-9_]+)\\}\"(?:\\s+context=\"html(?:Content)?\")?/>"
                    + "|\\$\\{carlos:forHtmlContent\\(page\\.(?:val\\('[^']+'\\)|values\\['[^']+'\\]|values\\.[A-Za-z0-9_]+)\\)\\})</textarea>$");

    private static final Pattern STORED_VALUE_REF = Pattern.compile(
            "props\\.getProperty\\(|page\\.(?:val\\(|values[\\[.])");

    static Stream<String> bcFormPages() throws IOException {
        try (Stream<Path> files = Files.list(FORM_DIR)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.toLowerCase().matches("formbc.*\\.jsp"))
                    .sorted().toList().stream();
        }
    }

    /** The textareas of a page that show a stored form value. */
    private static List<String> storedValueTextareas(String page) throws IOException {
        Matcher matcher = TEXTAREA.matcher(Files.readString(FORM_DIR.resolve(page), StandardCharsets.UTF_8));
        List<String> textareas = new ArrayList<>();
        while (matcher.find()) {
            if (STORED_VALUE_REF.matcher(matcher.group()).find()) {
                textareas.add(matcher.group());
            }
        }
        return textareas;
    }

    @ParameterizedTest
    @MethodSource("bcFormPages")
    void shouldShowTheStoredTextExactly_inEveryTextareaOfThePage(String page) throws IOException {
        for (String textarea : storedValueTextareas(page)) {
            assertThat(EXACT.matcher(textarea).find())
                    .as("%s: %s", page, textarea.substring(Math.max(0, textarea.length() - 120)).replaceAll("\\s+", " "))
                    .isTrue();
        }
    }

    @Test
    void shouldFindTheFiftyNineTextareasItWasWrittenFor_onTheBcFormPages() throws IOException {
        int encoded = 0;
        for (String page : bcFormPages().toList()) {
            for (String textarea : storedValueTextareas(page)) {
                if (EXACT.matcher(textarea).find()) {
                    encoded++;
                }
            }
        }
        assertThat(encoded).as("textareas that show their stored text through <carlos:encode> or carlos:forHtml*").isGreaterThanOrEqualTo(59);
    }
}
