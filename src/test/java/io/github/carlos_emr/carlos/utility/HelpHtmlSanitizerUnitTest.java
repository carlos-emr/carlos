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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link HelpHtmlSanitizer}.
 *
 * @since 2026-12-04
 */
@DisplayName("HelpHtmlSanitizer unit tests")
@Tag("unit")
@Tag("security")
class HelpHtmlSanitizerUnitTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldReturnEmptyString_whenInputIsNullOrBlank(String input) {
        assertThat(HelpHtmlSanitizer.sanitize(input)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/help", "https://clinic.example.invalid/help", "mailto:clinic@example.invalid"})
    void shouldKeepValidEditorContentStorable_whenDisplayAttributesWouldExceedTheLimit(String href) {
        String prefix = "<p><a href=\"" + href + "\">Clinic guide</a> ";
        String suffix = "</p>";
        int fillLength = HelpHtmlSanitizer.MAX_STORED_CHARACTERS - prefix.length() - suffix.length();
        String input = prefix + "x".repeat(fillLength) + suffix;

        String stored = HelpHtmlSanitizer.sanitizeForStorage(input);

        assertThat(stored).isEqualTo(input);
        assertThat(HelpHtmlSanitizer.fitsInStorage(stored)).isTrue();
        assertThat(HelpHtmlSanitizer.fitsInStorage(HelpHtmlSanitizer.sanitizeForStorage(input + "x"))).isFalse();
        String displayed = HelpHtmlSanitizer.sanitize(stored);
        assertThat(displayed).contains("href=\"" + href + "\" rel=\"noopener noreferrer\"");
        assertThat(HelpHtmlSanitizer.fitsInStorage(displayed)).isFalse();
    }

    @Test
    void shouldPreserveAllowedRichFormattingAndSafeLinks_whenSanitizingHelpHtml() {
        String raw = "<h2>Clinic Guide</h2><p><strong>Bold</strong> <em>Italic</em> "
                + "<del>Old</del> <s>Strike</s></p><ul><li>Item 1</li></ul><ol><li>Step 1</li></ol>"
                + "<hr><div><a href=\"https://example.org/help\">Docs</a> "
                + "<a href=\"/help/clinic\">Clinic guide</a> "
                + "<a href=\"mailto:help@example.org\">Email</a></div>";

        String sanitized = HelpHtmlSanitizer.sanitize(raw);

        assertThat(sanitized)
                .contains("<h2>Clinic Guide</h2>")
                .contains("<strong>Bold</strong>")
                .contains("<em>Italic</em>")
                .contains("<del>Old</del>")
                .contains("<s>Strike</s>")
                .contains("<ul><li>Item 1</li></ul>")
                .contains("<ol><li>Step 1</li></ol>")
                .contains("<hr>")
                .contains("href=\"https://example.org/help\"")
                .contains("href=\"/help/clinic\"")
                .contains("href=\"mailto:help@example.org\"")
                .contains("rel=\"noopener noreferrer\"");
    }

    @Test
    void shouldStripScriptsImagesFramesHandlersStylesAndUnsafeSchemes_whenSanitizingUntrustedMarkup() {
        String raw = "<p onclick=\"alert(1)\" style=\"color:red\">Help text</p>"
                + "<script>window.__xss=1</script>"
                + "<img src=\"x\" onerror=\"alert(2)\">"
                + "<img src=\"https://tracker.example/pixel.gif\" alt=\"track\">"
                + "<svg onload=\"alert(3)\"></svg>"
                + "<iframe src=\"https://evil.example\"></iframe>"
                + "<style>body{display:none}</style>"
                + "<a href=\"javascript:alert(4)\" target=\"_blank\">BadJs</a>"
                + "<a href=\"data:text/html,<script>alert(5)</script>\">BadData</a>"
                + "<a href=\"ftp://files.example.org/help\">BadFtp</a>";

        String sanitized = HelpHtmlSanitizer.sanitize(raw);

        assertThat(sanitized)
                .contains("<p>Help text</p>")
                .doesNotContain("<script")
                .doesNotContain("<img")
                .doesNotContain("tracker.example")
                .doesNotContain("<svg")
                .doesNotContain("<iframe")
                .doesNotContain("<style")
                .doesNotContain("onclick")
                .doesNotContain("onerror")
                .doesNotContain("onload")
                .doesNotContain("style=")
                .doesNotContain("javascript:")
                .doesNotContain("data:")
                .doesNotContain("ftp:");
    }
}
