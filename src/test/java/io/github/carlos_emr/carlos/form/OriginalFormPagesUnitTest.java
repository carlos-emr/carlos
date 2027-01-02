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
package io.github.carlos_emr.carlos.form;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What every original form page must do, read from the pages themselves. They stay in use where a clinic has not
 * installed a package, and for the records that no package can open.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("form")
class OriginalFormPagesUnitTest {
    private static final Path PAGES = Path.of("src/main/webapp/WEB-INF/jsp/form");
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->|<%--.*?--%>", Pattern.DOTALL);
    private static final String CODE = "<%(?:[^%]|%(?!>))*+%>";
    /** What stands inside of a tag: code of the page, a tag that writes a value, and both can hold a ">". */
    private static final String INSIDE = "(?:" + CODE + "|<(?![%/])(?:" + CODE + "|[^<>])*+>|[^<>])*+";
    private static final Pattern CONTROL = Pattern.compile("<(input|textarea)\\b(" + INSIDE + ")>((?:" + CODE + "|<carlos:" + INSIDE + ">|[^<])*+)");
    private static final Pattern NAME = Pattern.compile("\\bname\\s*=\\s*\"([\\w.]+)\"");
    private static final Pattern ANSWER = Pattern.compile("props\\.getProperty\\(\\s*\"([\\w.]+)\"");

    private static String page(String name) throws IOException {
        return COMMENT.matcher(Files.readString(PAGES.resolve(name + ".jsp"), StandardCharsets.UTF_8)).replaceAll("");
    }

    private static TreeMap<String, String> pages() throws IOException {
        var pages = new TreeMap<String, String>();
        try (var files = Files.list(PAGES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".jsp")).toList()) {
                String name = file.getFileName().toString().replace(".jsp", "");
                pages.put(name, page(name));
            }
        }
        return pages;
    }

    private static List<String> all(Pattern pattern, String text) {
        return pattern.matcher(text).results().map(found -> found.group(1)).toList();
    }

    /** A box that shows another answer than the one it saves changes the record without a sign. */
    @Test
    void shouldShowTheAnswerWithItsOwnName_inEveryControl() throws IOException {
        var others = new ArrayList<String>();
        int controls = 0;
        for (var page : pages().entrySet()) {
            for (MatchResult control : CONTROL.matcher(page.getValue()).results().toList()) {
                var name = all(NAME, control.group(2));
                var answers = all(ANSWER, control.group(2) + ("textarea".equals(control.group(1)) ? control.group(3) : ""));
                // Hidden controls hand values to a script of the page, also under names that no record has.
                if (name.isEmpty() || answers.isEmpty() || control.group(2).contains("type=\"hidden\"")) continue;
                controls++;
                if (!answers.contains(name.getFirst())) others.add(page.getKey() + ": " + name.getFirst() + " shows " + answers);
            }
        }
        assertThat(controls).as("controls with an answer").isGreaterThan(100);
        assertThat(others).isEmpty();
    }

    /** A sweep over the page styles had put their names in the place of the word "well". */
    @Test
    void shouldHoldNoNameOfAStyle_inTheWordsOfAPage() throws IOException {
        var pages = pages();
        assertThat(pages).hasSizeGreaterThanOrEqualTo(8);
        for (var page : pages.entrySet()) {
            assertThat(page.getValue().replaceAll("(?s)<%.*?%>", "").replaceAll("(?s)<(script|style)\\b.*?</\\1>", "").replaceAll("<[^>]*>", " "))
                    .as(page.getKey()).doesNotContain("card-body", "bg-body-tertiary");
        }
    }

    /** A script tag inside of another one is not read, and the script of the other one is loaded without its attributes. */
    @Test
    void shouldCloseEveryScriptTag_beforeTheNextOne() throws IOException {
        for (var page : pages().entrySet()) {
            assertThat(page.getValue().replaceAll("(?s)<%.*?%>", "")).as(page.getKey()).doesNotContainPattern("<script[^>]*<script");
        }
    }

    /** Words that a clinician reads on the page, as they stand on the paper of the form. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "formcounsellorassessment | may not do well in | card",
            "formreceptionassessment | may not do well in | card",
    })
    void shouldPrintTheWordsOfThePaper_onThePage(String name, String words, String wrong) throws IOException {
        assertThat(page(name).replaceAll("\\s+", " ")).contains(words).doesNotContain(wrong);
    }
}
