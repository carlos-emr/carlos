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
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the output encoding of the "all versions of this eForm" list,
 * {@code efmpatientformlistsingle.jsp} (issue #3057, leaf #2231).
 *
 * @since 2026-11-26
 */
@DisplayName("eForm single-form version list output encoding")
@Tag("unit")
@Tag("eform")
@Tag("security")
class EFormPatientFormListSingleJspRegressionTest {

    private static final Path JSP = Path.of("src/main/webapp/WEB-INF/jsp/eform/efmpatientformlistsingle.jsp");

    private static final Pattern RAW_EL_FIELD = Pattern.compile(
            "(?<!carlos:encode value=[\"'])\\$\\{\\s*curform\\s*(?:\\.\\s*\\w+|\\[\\s*['\"][^'\"]+['\"]\\s*\\])\\s*\\}");

    private static final Pattern ENCODED_TAG_FIELD = Pattern.compile(
            "<carlos:encode\\s+value=[\"']\\$\\{\\s*curform\\s*(?:\\.\\s*(\\w+)|\\[\\s*['\"]([^'\"]+)['\"]\\s*\\])\\s*\\}[\"']"
                    + "(?:\\s+context=[\"'](\\w+)[\"'])?\\s*/?>");

    private static final Pattern ENCODED_FN_FIELD = Pattern.compile(
            "\\$\\{\\s*carlos:for(\\w+)\\(\\s*curform\\s*(?:\\.\\s*(\\w+)|\\[\\s*['\"]([^'\"]+)['\"]\\s*\\])\\s*\\)\\s*\\}");

    private static String page;

    @BeforeAll
    static void readPage() throws IOException {
        page = Files.readString(JSP, StandardCharsets.UTF_8);
    }

    private static java.util.List<String> encodedContexts(String field) {
        java.util.List<String> contexts = new java.util.ArrayList<>();
        ENCODED_TAG_FIELD.matcher(page).results().forEach(match -> {
            String matchedField = match.group(1) != null ? match.group(1) : match.group(2);
            if (field.equals(matchedField)) {
                contexts.add(match.group(3) != null ? match.group(3) : "html");
            }
        });
        ENCODED_FN_FIELD.matcher(page).results().forEach(match -> {
            String matchedField = match.group(2) != null ? match.group(2) : match.group(3);
            if (field.equals(matchedField)) {
                String fn = match.group(1);
                contexts.add(Character.toLowerCase(fn.charAt(0)) + fn.substring(1));
            }
        });
        return contexts;
    }

    @Test
    @DisplayName("should declare the CARLOS encoder taglib the encoded fields need")
    void shouldDeclareCarlosTaglib_forEncodedFields() {
        assertThat(page).contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>");
    }

    @Test
    @DisplayName("should print no eForm instance value through a raw scriptlet or unencoded EL expression")
    void shouldPrintNoRawInstanceValue_forAnyField() {
        assertThat(page).doesNotContain("<%=");
        assertThat(RAW_EL_FIELD.matcher(page).find())
                .as("efmpatientformlistsingle.jsp prints a curform value without encoding")
                .isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<td>${curform.formSubject}</td>",
            "<td>${ curform.formSubject }</td>",
            "<td>${curform['formSubject']}</td>",
            "<td>${curform[\"formName\"]}</td>",
            "<input value='${curform.formName}'>"
    })
    @DisplayName("should detect an unencoded EL print")
    void shouldDetectRawPrint_forUnencodedFixture(String fixture) {
        assertThat(RAW_EL_FIELD.matcher(fixture).find()).isTrue();
    }

    @Test
    @DisplayName("should encode each listed instance value for the context it is printed in")
    void shouldEncodeInstanceValues_forTheirOutputContexts() {
        assertThat(page)
                .contains("<carlos:encode value=\"${curform.formName}\"/>")
                .contains("<carlos:encode value=\"${curform.formSubject}\"/>")
                .contains("<carlos:encode value=\"${curform.formDate}\"/>")
                .contains("fdid=${carlos:forUriComponent(curform.fdid)}")
                .contains("name=\"fdid\" value=\"${carlos:forHtmlAttribute(curform.fdid)}\"");
    }

    @Test
    @DisplayName("should keep the stored name and subject in HTML body cells, never in a script context")
    void shouldEncodeNameAndSubject_onlyAsHtmlBodyText() {
        assertThat(encodedContexts("formName")).containsOnly("html");
        assertThat(encodedContexts("formSubject")).containsOnly("html");
    }
}
