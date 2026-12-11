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

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/**
 * Unit tests for {@link NoteMarkdown}: which marks are formatted, that every other character of a
 * note is kept exactly as typed (escaped for a page), and the plain-text form used for printing,
 * export and search.
 */
@Tag("unit")
@Tag("security")
@DisplayName("NoteMarkdown")
class NoteMarkdownUnitTest {

    /** What the notes list showed before #4349: the escaped text, each line break a <br>. */
    private static String legacyHtml(String note) {
        return io.github.carlos_emr.carlos.utility.SafeEncode.forHtml(note).replace("\n", "<br>");
    }

    @Nested
    @DisplayName("notes written before formatting")
    class LegacyNotes {

        @ParameterizedTest
        @ValueSource(strings = {
            "S: cough\nO: afebrile\n----------\nA: URTI",
            "Vitals\n=====\nBP 120/80",
            "C:\\x\\*file* saved",
            "dose &lt;5mg&gt; &amp; review",
            "Plan:\n1. bloodwork\n2. follow up in 2/52\n\n\n   indented line",
            "2026. year in review",
            "# 1 Diabetes\n# 2 HTN",
            "- walk daily\n* low salt\n+ fluids",
            "> quoted\n    code-like\n<b onclick=x>FAKE</b>",
            "dose 2*3*4 and snake_case_name",
            "*** allergy *** penicillin",
            "Line one\r\nLine two",
            "[10-Jun-2024 .: Tel-Progress Note]\nBP 120/80 - stable"})
        @DisplayName("should show, print and export a note without marks exactly as before")
        void shouldKeepNote_whenItHasNoMarks(String note) {
            assertThat(NoteMarkdown.hasFormatting(note)).as("no marks").isFalse();
            assertThat(NoteMarkdown.toPlainText(note)).as("printed and exported unchanged").isEqualTo(note);
            assertThat(NoteMarkdown.toHtml(note).replace("\r", "")).as("shown as before")
                    .isEqualTo(legacyHtml(note).replace("\r", ""));
        }

        @Test
        @DisplayName("should keep separators, backslashes, entities and spacing around a mark")
        void shouldKeepOtherText_whenNoteAlsoHasMarks() {
            String note = "S: **cough**\n----------\nC:\\x &lt;5mg&gt;\n\n\n  1. plan";

            assertThat(NoteMarkdown.toPlainText(note)).isEqualTo("S: cough\n----------\nC:\\x &lt;5mg&gt;\n\n\n  1. plan");
            assertThat(NoteMarkdown.toHtml(note)).isEqualTo(
                    "S: <strong>cough</strong><br>----------<br>C:\\x &amp;lt;5mg&amp;gt;<br><br><br>  1. plan");
        }
    }

    @Test
    @DisplayName("should format bold, italic, code and ## headings, keeping every line break")
    void shouldFormatAllowedMarks_keepingLineBreaks() {
        String html = NoteMarkdown.toHtml("[10-Jun-2024 .: Tel-Progress Note]\nFAKE **called** re *meds* and `code`\n\n## Plan\n- one\n1. first");

        assertThat(html).isEqualTo("[10-Jun-2024 .: Tel-Progress Note]<br>FAKE <strong>called</strong> re <em>meds</em>"
                + " and <code>code</code><br><br><h2>Plan</h2>- one<br>1. first");
    }

    @Test
    @DisplayName("should escape raw HTML around and inside marks")
    void shouldEscapeHtml_aroundAndInsideMarks() {
        String html = NoteMarkdown.toHtml("<script>alert(1)</script> **<b onclick=x>FAKE</b>**");

        assertThat(html).doesNotContain("<script").doesNotContain("<b ")
                .isEqualTo("&lt;script&gt;alert(1)&lt;/script&gt; <strong>&lt;b onclick=x&gt;FAKE&lt;/b&gt;</strong>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "JAVASCRIPT:alert(1)", "data:text/html,x", "vbscript:x", "/relative"})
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
                .isEqualTo("<a href=\"https://example.org/a?b=1&amp;c=2\" target=\"_blank\" rel=\"noopener noreferrer nofollow\">guide</a>");
    }

    @Test
    @DisplayName("should keep an image mark as text, never loading it")
    void shouldKeepImage_asText() {
        assertThat(NoteMarkdown.toHtml("![FAKE <x> rash](https://example.org/x.png)"))
                .doesNotContain("<img").isEqualTo("![FAKE &lt;x&gt; rash](https://example.org/x.png)");
    }

    @Test
    @DisplayName("should give plain text without the marks, with a link's address after its words")
    void shouldGivePlainText_withoutMarks() {
        String text = NoteMarkdown.toPlainText("FAKE **called** re *meds*\n## Plan\n- one\n- two\nSee [guide](https://example.org)");

        assertThat(text).isEqualTo("FAKE called re meds\nPlan\n- one\n- two\nSee guide (https://example.org)");
    }

    @Test
    @DisplayName("should answer empty for no note")
    void shouldAnswerEmpty_forNoNote() {
        assertThat(NoteMarkdown.toHtml(null)).isEmpty();
        assertThat(NoteMarkdown.toPlainText("")).isEmpty();
    }

    @Test
    @DisplayName("should say whether a note carries a mark")
    void shouldDetectFormatting_forEachMark() {
        for (String formatted : List.of("**b**", "*i*", "_i_", "## H", "`c`", "[a](https://x.org)")) {
            assertThat(NoteMarkdown.hasFormatting("FAKE\n" + formatted)).as(formatted).isTrue();
        }
        for (String plain : List.of("FAKE plain note", "- a", "1. a", "# 1 Diabetes", "![p](x)", "a_b_c", "")) {
            assertThat(NoteMarkdown.hasFormatting(plain)).as(plain).isFalse();
        }
        assertThat(NoteMarkdown.hasFormatting(null)).isFalse();
    }

    @Test
    @DisplayName("should print a note without its marks and every other character as stored")
    void shouldPrintNote_withoutMarks() {
        CaseManagementNote typed = Mockito.mock(CaseManagementNote.class);
        Mockito.when(typed.getNote()).thenReturn("FAKE **seen**\n----\nC:\\x");

        assertThat(NoteMarkdown.printText(typed)).isEqualTo("FAKE seen\n----\nC:\\x");
        assertThat(NoteMarkdown.printText(null)).isEmpty();
        Mockito.verify(typed, Mockito.never()).isDocumentNote();
    }
}
