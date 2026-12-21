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
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ContentDisposition;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ContentDispositionHeader}.
 *
 * @since 2026-12-06
 */
@DisplayName("ContentDispositionHeader RFC 6266 header building")
@Tag("unit")
@Tag("security")
class ContentDispositionHeaderUnitTest {

    @Test
    @DisplayName("should emit standard quoted filename for clean ASCII filenames")
    void shouldEmitQuotedAscii_whenFilenameIsCleanAscii() {
        String header = ContentDispositionHeader.attachment("report-1.csv", "report.csv");

        assertThat(header).isEqualTo("attachment; filename=\"report-1.csv\"");
        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getType()).isEqualTo("attachment");
        assertThat(parsed.getFilename()).isEqualTo("report-1.csv");
    }

    @Test
    @DisplayName("should preserve legitimate international Unicode filenames via RFC 5987")
    void shouldPreserveUnicode_whenFilenameHasInternationalCharacters() {
        String header = ContentDispositionHeader.attachment("Rapport_été_漢字.csv", "report.csv");

        assertThat(header).startsWith("attachment; filename=");
        assertThat(header).contains("filename*=UTF-8''");
        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getFilename()).isEqualTo("Rapport_été_漢字.csv");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
            "report\"; filename*=UTF-8''evil.exe | report filename*=UTF-8''evil.exe",
            "report\\\"; name=\"injected.bat     | report name=injected.bat",
            "a;b\"c\\d/e.pdf                     | abcde.pdf"
    })
    @DisplayName("should neutralize quotes, backslashes, semicolons, and slashes without injecting extra parameters")
    void shouldPreventHeaderInjection_whenFilenameContainsDelimiters(String hostileFilename, String expectedSanitized) {
        String header = ContentDispositionHeader.attachment(hostileFilename, "fallback.pdf");

        assertThat(header).doesNotContain("\r").doesNotContain("\n");
        assertThat(header).isEqualTo("attachment; filename=\"" + expectedSanitized + "\"");
        assertThat(header.indexOf("filename=")).isEqualTo(header.lastIndexOf("filename="));
        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getType()).isEqualTo("attachment");
        assertThat(parsed.getName()).isNull();
        assertThat(parsed.getFilename()).isEqualTo(expectedSanitized);
    }

    @Test
    @DisplayName("should strip control characters, BiDi overrides (U+202E), and Unicode line/paragraph separators")
    void shouldStripControlsBidiAndLineSeparators_whenBuildingHeader() {
        String crlfHeader = ContentDispositionHeader.attachment("chart\r\nX-Injected: evil.pdf", "fallback.pdf");
        assertThat(crlfHeader).isEqualTo("attachment; filename=\"chartX-Injected: evil.pdf\"");

        String ctrlHeader = ContentDispositionHeader.attachment("name\u0000\u001F\u007F.csv", "fallback.csv");
        assertThat(ctrlHeader).isEqualTo("attachment; filename=\"name.csv\"");

        String bidiHeader = ContentDispositionHeader.attachment("scan\u202Efdp.exe", "fallback.pdf");
        assertThat(bidiHeader).isEqualTo("attachment; filename=\"scanfdp.exe\"");
        assertThat(ContentDisposition.parse(bidiHeader).getFilename()).isEqualTo("scanfdp.exe");

        String sepHeader = ContentDispositionHeader.attachment("note\u2028line\u2029.pdf", "fallback.pdf");
        assertThat(sepHeader).isEqualTo("attachment; filename=\"noteline.pdf\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Doe\"; filename*=UTF-8''evil.exe-Jane-Lab.pdf",
            "O\\Neil;bad-Zoë-Consult.pdf",
            "Smith\r\nSet-Cookie: a=b-Alex-Note.pdf"
    })
    @DisplayName("should produce strictly sanitized filenames while preserving Unicode letters")
    void shouldSanitizeStrictly_whilePreservingUnicodeLetters(String hostileFilename) {
        String header = ContentDispositionHeader.buildStrict("attachment", hostileFilename, "hrm_report.pdf");

        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getType()).isEqualTo("attachment");
        assertThat(parsed.getName()).isNull();
        assertThat(parsed.getFilename())
                .doesNotContain("\"")
                .doesNotContain("\\")
                .doesNotContain(";")
                .doesNotContain("=")
                .doesNotContain("*")
                .doesNotContain("\r")
                .doesNotContain("\n");
    }

    @Test
    @DisplayName("should fall back safely when filename is blank, null, or dot-only")
    void shouldUseFallback_whenFilenameBecomesBlank() {
        assertThat(ContentDispositionHeader.attachment(null, "report.csv"))
                .isEqualTo("attachment; filename=\"report.csv\"");
        assertThat(ContentDispositionHeader.attachment("...\"\\;/", "report.csv"))
                .isEqualTo("attachment; filename=\"report.csv\"");
        assertThat(ContentDispositionHeader.attachment(". . .", "report.csv"))
                .isEqualTo("attachment; filename=\"report.csv\"");
        assertThat(ContentDispositionHeader.attachment(". .hidden.pdf", "report.pdf"))
                .isEqualTo("attachment; filename=\"hidden.pdf\"");
        assertThat(ContentDispositionHeader.inline("", null))
                .isEqualTo("inline; filename=\"download\"");
    }

    @Test
    @DisplayName("should default unknown disposition types to attachment")
    void shouldDefaultToAttachment_whenDispositionTypeIsUnknown() {
        String header = ContentDispositionHeader.build("inline; evil=1", "scan.pdf", "document.pdf");

        assertThat(header).isEqualTo("attachment; filename=\"scan.pdf\"");
    }
}
