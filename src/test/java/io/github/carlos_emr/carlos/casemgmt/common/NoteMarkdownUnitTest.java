/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for {@link NoteMarkdown}: which marks are formatted, that everything else stays
 * escaped text, and the plain-text form.
 */
@Tag("unit")
@Tag("security")
@DisplayName("NoteMarkdown")
class NoteMarkdownUnitTest {

    @Test
    @DisplayName("should format bold, italic, headings and lists, keeping every line break")
    void shouldFormatAllowedMarks_keepingLineBreaks() {
        String html = NoteMarkdown.toHtml("[10-Jun-2024 .: Tel-Progress Note]\nFAKE **called** re *meds*\n\n## Plan\n- one\n1. first");

        assertThat(html).contains("[10-Jun-2024 .: Tel-Progress Note]<br>")
                .contains("<strong>called</strong>").contains("<em>meds</em>")
                .contains("<h2>Plan</h2>").contains("<ul>\n<li>one</li>").contains("<ol>\n<li>first</li>");
    }

    @Test
    @DisplayName("should escape raw HTML and never treat quotes, code blocks or rules as formatting")
    void shouldEscapeHtml_andIgnoreOtherBlocks() {
        String html = NoteMarkdown.toHtml("<script>alert(1)</script>\n<b onclick=x>FAKE</b>\n> quoted\n    indented\n---");

        assertThat(html).doesNotContain("<script").doesNotContain("<b ").doesNotContain("<blockquote")
                .doesNotContain("<pre").doesNotContain("<hr")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;").contains("&gt; quoted");
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "JAVASCRIPT:alert(1)", " javascript:alert(1)", "data:text/html,x", "vbscript:x", "/relative"})
    @DisplayName("should drop a link address that is not http, https or mailto")
    void shouldDropUnsafeLinkAddress_forOtherSchemes(String address) {
        String html = NoteMarkdown.toHtml("[FAKE](" + address + ")");

        assertThat(html).contains("href=\"\"").doesNotContainIgnoringCase("javascript").doesNotContain("data:")
                .doesNotContain("vbscript");
    }

    @Test
    @DisplayName("should open a safe link in a new window, without the opener")
    void shouldOpenSafeLink_inNewWindow() {
        assertThat(NoteMarkdown.toHtml("[guide](https://example.org/a?b=1&c=2)"))
                .contains("href=\"https://example.org/a?b=1&amp;c=2\"").contains("target=\"_blank\"")
                .contains("rel=\"noopener noreferrer nofollow\"");
    }

    @Test
    @DisplayName("should show an image as its description, never loading it")
    void shouldShowImage_asItsDescription() {
        String html = NoteMarkdown.toHtml("![FAKE <x> rash](https://example.org/x.png)");

        assertThat(html).doesNotContain("<img").contains("FAKE &lt;x&gt; rash");
    }

    @Test
    @DisplayName("should give plain text without the marks, with a link's address after its words")
    void shouldGivePlainText_withoutMarks() {
        String text = NoteMarkdown.toPlainText("FAKE **called** re *meds*\n## Plan\n- one\n- two\nSee [guide](https://example.org) ![pic](javascript:x)");

        assertThat(text).isEqualTo("FAKE called re meds\n\nPlan\n\n- one\n- two\n\nSee guide (https://example.org) pic");
    }

    @Test
    @DisplayName("should answer empty for no note")
    void shouldAnswerEmpty_forNoNote() {
        assertThat(NoteMarkdown.toHtml(null)).isEmpty();
        assertThat(NoteMarkdown.toPlainText("")).isEmpty();
    }

    @Test
    @DisplayName("should end a list at the next unindented line, such as the signature line")
    void shouldEndList_atNextPlainLine() {
        String html = NoteMarkdown.toHtml("## Plan\n- rest\n- fluids\n[Signed on 07-Dec-2026 12:32 by FAKE]");

        assertThat(html).contains("<li>fluids</li>\n</ul>").contains("<p>[Signed on 07-Dec-2026 12:32 by FAKE]</p>");
        assertThat(NoteMarkdown.toHtml("- one\n  more of one\n- two")).as("an indented line stays in its item")
                .contains("<li>one<br>\nmore of one</li>");
    }

    @Test
    @DisplayName("should say whether a note uses any formatting")
    void shouldDetectFormatting_forEachMark() {
        for (String formatted : List.of("**b**", "*i*", "## H", "- a", "1. a", "`c`", "[a](https://x.org)", "![p](x)")) {
            assertThat(NoteMarkdown.hasFormatting("FAKE\n" + formatted)).as(formatted).isTrue();
        }
        for (String plain : List.of("FAKE plain note", "[10-Jun-2024 .: Tel-Progress Note]\nBP 120/80 - stable", "a_b_c", "")) {
            assertThat(NoteMarkdown.hasFormatting(plain)).as(plain).isFalse();
        }
        assertThat(NoteMarkdown.hasFormatting(null)).isFalse();
    }
}
