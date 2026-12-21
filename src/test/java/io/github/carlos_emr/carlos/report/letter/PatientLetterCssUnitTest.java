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
package io.github.carlos_emr.carlos.report.letter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link PatientLetterCss}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterCss")
@Tag("unit")
@Tag("report")
class PatientLetterCssUnitTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "color: red; MARGIN : 0|color:red;margin:0",
            "background-color: #abc|background-color:#abc",
            "color: #1A2B3C|color:#1a2b3c",
            "color: rgb(10, 20, 30)|color:rgb(10,20,30)",
            "font-family: \"Times New Roman\", serif|font-family:'Times New Roman',serif",
            "font: bold 12pt/1.4 'DejaVu Sans', sans-serif|font:bold 12pt/1.4 'DejaVu Sans',sans-serif",
            "margin: -5px 1.5em 2ex 3%|margin:-5px 1.5em 2ex 3%",
            "padding: 1cm 2mm 1in 4pc|padding:1cm 2mm 1in 4pc",
            "border-bottom: 1px solid #444444|border-bottom:1px solid #444444",
            "position: relative; display: inline-block|position:relative;display:inline-block",
            "page-break-before: always; page-break-inside: avoid|page-break-before:always;page-break-inside:avoid",
            "/* ignored */ color: navy; orphans: 2; widows: 3;|color:navy;orphans:2;widows:3"
    })
    void shouldCanonicaliseDeclarations_forSupportedProperties(String input, String canonical) {
        assertThat(PatientLetterCss.canonicalDeclarations(input)).isEqualTo(canonical);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "background-color: url(file:///etc/hostname)",
            "background-image: none",
            "width: expression(alert(1))",
            "color: \\75 rl(x)",
            "-fs-table-cell-rowspan: 2",
            "position: fixed",
            "display: flex",
            "color: red !important",
            "color: red; </style><script>",
            "color: red; behavior: x",
            "width: calc(1px + 2px)",
            "width: var(--x)",
            "color: attr(title)",
            "color: ${x}",
            "color: red /* unclosed"
    })
    void shouldRefuseDeclarations_whenTheyLeaveTheGrammar(String input) {
        assertThatThrownBy(() -> PatientLetterCss.canonicalDeclarations(input))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldCanonicaliseStyleSheet_forSupportedSelectors() {
        String css = """
                /* header */
                p.note, td#cell_1 { color: red; margin: 0 4px; }
                div.outer > p.inner { line-height: 1.5; }
                * { orphans: 2; }
                """;
        assertThat(PatientLetterCss.canonicalStyleSheet(css)).isEqualTo("""
                p.note,td#cell_1{color:red;margin:0 4px}
                div.outer>p.inner{line-height:1.5}
                *{orphans:2}""");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "@import url('evil.css');",
            "@page { size: A4; }",
            "@font-face { font-family: X; }",
            "a:hover { color: red; }",
            "p:first-child { color: red; }",
            "p[class=x] { color: red; }",
            "p + p { color: red; }",
            ".carlos-secret { color: red; }",
            "div div div div div div div { color: red; }"
    })
    void shouldRefuseStyleSheet_whenItHasAnAtRule(String css) {
        assertThatThrownBy(() -> PatientLetterCss.canonicalStyleSheet(css))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
