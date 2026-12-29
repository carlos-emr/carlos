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
package io.github.carlos_emr.carlos.casemgmt.common;

import static org.assertj.core.api.Assertions.assertThat;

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
    void shouldRetainClinicalSigns_beforeHeadingsAndNestedLists() {
        for (String item : java.util.List.of("# L femur", "1) dyspnea")) {
            assertThat(NoteMarkdown.toHtml("- " + item)).contains("<li>- ");
            assertThat(NoteMarkdown.toHtml("+ " + item)).contains("<li>+ ");
        }
    }

    @Test
    @DisplayName("should format bold, italic, headings and lists, keeping every line break")
    void shouldFormatAllowedMarks_keepingLineBreaks() {
        String html = NoteMarkdown.toHtml("[10-Jun-2024 .: Tel-Progress Note]\nFAKE **called** re *meds*\n\n## Plan\n- one\n1. first");

        assertThat(html).contains("[10-Jun-2024 .: Tel-Progress Note]<br>")
                .contains("<strong>called</strong>").contains("<em>meds</em>")
                .contains("<h2>Plan</h2>").contains("<ul class=\"note-signed-list\">\n<li>- one</li>").contains("<ol>\n<li>first</li>");
    }

    @Test
    @DisplayName("should escape raw HTML and never treat quotes, code blocks or rules as formatting")
    void shouldEscapeHtml_andIgnoreOtherBlocks() {
        String html = NoteMarkdown.toHtml("<script>alert(1)</script>\n<b onclick=x>FAKE</b>\n> quoted\n    indented\n---");

        assertThat(html).doesNotContain("<script").doesNotContain("<b ").doesNotContain("<blockquote")
                .doesNotContain("<pre").doesNotContain("<hr").doesNotContain("<h2")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;").contains("&gt; quoted").contains("---");
    }

    @Test
    @DisplayName("should preserve clinical negative signs and dividers instead of turning prior lines into headings")
    void shouldPreserveNegativeSignsAndDividers_insteadOfSetextHeadings() {
        String negativeFinding = NoteMarkdown.toHtml("Urine ketones\n-\nProtein\n---");
        assertThat(negativeFinding).doesNotContain("<h1").doesNotContain("<h2")
                .contains("Urine ketones<br>\n-<br>\nProtein<br>\n---");

        String equalsDivider = NoteMarkdown.toHtml("FAKE Assessment\n===\nFollow up");
        assertThat(equalsDivider).doesNotContain("<h1").doesNotContain("<h2")
                .contains("FAKE Assessment<br>\n===<br>\nFollow up");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "1. Fever\n    -", "1. Chest pain\n      ---", "- cough\n     ===", "- cough\n    -\t",
            "9. Rash\n10. Fever\n    -", "10. Rash\n       =", "100. Rash\n        --",
            "- Chest\n  - pain\n    -", "- Chest\n  - pain\n       ---", "1. Chest\n   - pain\n     =",
            "1. Exam\n\n    Neck stiffness\n    -", "1. Fever\r\n    -\r\n2. Cough"})
    @DisplayName("should keep a sign or divider under a list item however far it is indented")
    void shouldKeepSignAndDivider_whenIndentedUnderListItem(String note) {
        String[] lines = note.split("\n");
        String mark = java.util.Arrays.stream(lines).map(String::strip)
                .filter(line -> line.matches("-+|=+")).findFirst().orElseThrow();

        assertThat(NoteMarkdown.toHtml(note)).doesNotContain("<h1", "<h2").containsPattern("<br>\\s*" + mark + "\\s*<");
        assertThat(NoteMarkdown.toPlainText(note).lines().map(String::strip)).contains(mark);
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
        assertThat(NoteMarkdown.toHtml("")).isEmpty();
        assertThat(NoteMarkdown.toPlainText(null)).isEmpty();
        assertThat(NoteMarkdown.toPlainText("")).isEmpty();
    }

    @Test
    @DisplayName("should end a list at the next unindented line, such as the signature line")
    void shouldEndList_atNextPlainLine() {
        String html = NoteMarkdown.toHtml("## Plan\n- rest\n- fluids\n[Signed on 07-Dec-2026 12:32 by FAKE]");

        assertThat(html).contains("<li>- fluids</li>\n</ul>").contains("<p>[Signed on 07-Dec-2026 12:32 by FAKE]</p>");
        assertThat(NoteMarkdown.toHtml("- one\n  more of one\n- two")).as("an indented line stays in its item")
                .contains("<li>- one<br>\nmore of one</li>");
    }

    @Test
    @DisplayName("should show a line that looks like a link reference definition as typed")
    void shouldShowLine_whenItLooksLikeReferenceDefinition() {
        String note = "[dose]: 5mg bid\nPlan unchanged\n- [INR]: 2.4";

        assertThat(NoteMarkdown.toPlainText(note)).isEqualTo("[dose]: 5mg bid\nPlan unchanged\n\n- [INR]: 2.4");
        assertThat(NoteMarkdown.toHtml(note)).contains("[dose]: 5mg bid").contains("[INR]: 2.4");
        assertThat(NoteMarkdown.toHtml("[guide](https://example.org)")).as("a link still links")
                .contains("href=\"https://example.org\"");
    }

    @Test
    @DisplayName("should keep only http, https and mailto addresses, trimmed, and nothing for none")
    void shouldKeepOnlySafeAddresses_forLinks() {
        assertThat(NoteMarkdown.safeUrl(null)).isEmpty();
        assertThat(NoteMarkdown.safeUrl("  HTTPS://example.org/a  ")).isEqualTo("HTTPS://example.org/a");
        assertThat(NoteMarkdown.safeUrl("mailto:FAKE@example.org")).isEqualTo("mailto:FAKE@example.org");
        assertThat(NoteMarkdown.safeUrl(" javascript:alert(1)")).isEmpty();
        assertThat(NoteMarkdown.safeUrl("")).isEmpty();
    }

    @Test
    @DisplayName("should show a reference definition as typed in a nested item, with escapes or over two lines")
    void shouldShowLine_whenReferenceDefinitionIsNestedEscapedOrWrapped() {
        assertThat(NoteMarkdown.toHtml("- - [dose]: 5mg")).as("nested bullet").contains("[dose]: 5mg");
        assertThat(NoteMarkdown.toPlainText("- - [dose]: 5mg")).contains("[dose]: 5mg");
        assertThat(NoteMarkdown.toHtml("1. - [INR]: 2.4")).as("bullet in a numbered item").contains("[INR]: 2.4");
        assertThat(NoteMarkdown.toPlainText("1. - [INR]: 2.4")).contains("[INR]: 2.4");
        assertThat(NoteMarkdown.toHtml("[dose \\] today]: 5mg")).as("escaped bracket in the label")
                .contains("[dose ] today]: 5mg");
        assertThat(NoteMarkdown.toPlainText("[dose \\] today]: 5mg")).isEqualTo("[dose ] today]: 5mg");
        assertThat(NoteMarkdown.toPlainText("[dose\nam]: 5mg")).as("label over two lines")
                .isEqualTo("[dose\nam]: 5mg");
        assertThat(NoteMarkdown.toHtml("[dose\nam]: 5mg")).contains("[dose").contains("am]: 5mg");
        assertThat(NoteMarkdown.toHtml("[a[b]: c")).as("a bare bracket is no label, and is left alone")
                .contains("[a[b]: c");
    }

    @Test
    @DisplayName("should keep inline code in a link's words and an image's description")
    void shouldKeepInlineCode_inLinkAndImageText() {
        assertThat(NoteMarkdown.toPlainText("[take `5 mg`](https://example.org)")).isEqualTo("take 5 mg (https://example.org)");
        assertThat(NoteMarkdown.toHtml("![dose `5 mg`](https://example.org/x.png)")).contains("dose 5 mg").doesNotContain("<img");
    }

    @Test
    void shouldDistinguishFindings_whenSignsAreParsedAsBullets() {
        assertThat(NoteMarkdown.toHtml("+ fever\n- cough")).contains("<li>+ fever</li>", "<li>- cough</li>");
        assertThat(NoteMarkdown.toHtml("- fever\n+ cough")).contains("<li>- fever</li>", "<li>+ cough</li>");
        assertThat(NoteMarkdown.toHtml("* one\n* two")).contains("<ul>\n<li>one</li>");
        assertThat(NoteMarkdown.toPlainText("- fever\n+ cough")).contains("- fever", "+ cough");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Lump 2*5*7 mm", "2*5mg*bid", "[INR](2.4)", "[K](+3.2)", "[change](-1)", "[value](12)"})
    void shouldPreserveNumbers_whenClinicalTextResemblesMarkdown(String input) {
        assertThat(NoteMarkdown.toHtml(input)).contains(input).doesNotContain("<a ", "<em>");
        assertThat(NoteMarkdown.toPlainText(input)).isEqualTo(input);
    }

    @Test
    @DisplayName("should keep a doubled number mark, or one closing emphasis, as typed in the page and the plain text")
    void shouldKeepNumberMarks_whenDoubledOrClosingEmphasis() {
        String lab = "WBC 7 x 10**9/L, Plt 250 x 10**9/L";
        assertThat(NoteMarkdown.toHtml(lab)).contains(lab).doesNotContain("<strong>");
        assertThat(NoteMarkdown.toPlainText(lab)).isEqualTo(lab);

        assertThat(NoteMarkdown.toHtml("*Lump 2*5*7 mm*")).as("the mark between 2 and 5 closed the emphasis")
                .contains("*Lump 2*5*7 mm*").doesNotContain("<em>");
        assertThat(NoteMarkdown.toPlainText("*Lump 2*5*7 mm*")).isEqualTo("*Lump 2*5*7 mm*");
        assertThat(NoteMarkdown.toPlainText("*2*5*")).isEqualTo("*2*5*");

        assertThat(NoteMarkdown.toHtml("Lump 2*5\n7* mm")).as("a line break inside the marks stays a break")
                .contains("Lump 2*5<br>\n7* mm");
        assertThat(NoteMarkdown.toPlainText("Lump 2*5\n7* mm")).isEqualTo("Lump 2*5\n7* mm");
    }

    @Test
    @DisplayName("should show a bracketed value that is no address as typed, as it shows a reference definition")
    void shouldShowBracketedValue_whenItIsNoAddress() {
        String note = "[INR]: 2.4\n[INR](2.4)\n[K](>5)\n[INR](.9)\n[temp](~38)\n[Tylenol](q4h)\n[BP](120/80 \"sitting\")";

        assertThat(NoteMarkdown.toPlainText(note)).isEqualTo(note);
        assertThat(NoteMarkdown.toHtml(note)).doesNotContain("<a ")
                .contains("[INR]: 2.4", "[INR](2.4)", "[K](&gt;5)", "[INR](.9)", "[temp](~38)", "[Tylenol](q4h)",
                        "[BP](120/80 &quot;sitting&quot;)");
        assertThat(NoteMarkdown.toHtml("[guide](www.example.org) [**INR**](2.4)")).as("marks inside the label are kept")
                .contains("[guide](www.example.org)", "[<strong>INR</strong>](2.4)").doesNotContain("<a ");
        assertThat(NoteMarkdown.toHtml("[guide](https://example.org) [top](#plan)")).as("an address still links")
                .contains("href=\"https://example.org\"", "href=\"\"");

        String schemeLike = "[ratio](PT:INR) ![x](2.4) ![scan](https://example.org/x.png)";
        assertThat(NoteMarkdown.toHtml(schemeLike)).as("a value that looks like a scheme, and an image's value")
                .contains("[ratio](PT:INR)", "![x](2.4)", "scan").doesNotContain("<a ", "<img", "![scan]");
        assertThat(NoteMarkdown.toPlainText(schemeLike)).isEqualTo("[ratio](PT:INR) ![x](2.4) scan");
    }

    @Test
    void shouldRetainOrdinaryFormatting_whenEmphasisIsNotNumeric() {
        assertThat(NoteMarkdown.toHtml("x*5*y 2*word* *dose* [text]()"))
                .contains("x<em>5</em>y", "2<em>word</em>", "<em>dose</em>");
    }
}
