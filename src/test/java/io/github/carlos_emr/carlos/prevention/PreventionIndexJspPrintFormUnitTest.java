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
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the Preventions page's print form contract. The behaviour itself is driven in a browser by
 * {@code scripts/prevention-print-playwright-checks.js}; these source checks fail fast in CI when
 * an edit brings back one of the shapes behind the alpha report that Enable Print did not work.
 */
@Tag("unit")
@Tag("fast")
@Tag("prevention")
@DisplayName("prevention/index.jsp print form")
class PreventionIndexJspPrintFormUnitTest {

    private static final Path INDEX_JSP = Path.of("src/main/webapp/WEB-INF/jsp/prevention/index.jsp");
    private static final Path INDEX_JS = Path.of("src/main/webapp/js/prevention/index.js");
    private static final Path INDEX_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prevention/web/PreventionIndexViewModelAssembler.java");
    private static String jsp;
    private static String js;
    private static String assembler;

    @BeforeAll
    static void readPage() throws Exception {
        jsp = Files.readString(INDEX_JSP);
        js = Files.readString(INDEX_JS);
        assembler = Files.readString(INDEX_ASSEMBLER);
    }

    @Test
    @DisplayName("should post only the selection, never the chart's comments, reasons, vaccines or lots")
    void shouldPostSelectionOnly_withoutChartFields() {
        assertThat(jsp)
                .doesNotContain("preventProcedure")
                .doesNotContain("name=\"preventionHeader")
                .doesNotContain("name=\"hin\"")
                .doesNotContain("name=\"mrp\"")
                .doesNotContain("name=\"lotNumberToAdd2\"")
                .contains("name=\"demographicNo\"")
                .contains("name=\"immunizationOnly\"");
    }

    @Test
    @DisplayName("should value every print box by its prevention type name")
    void shouldValuePrintBoxes_byTypeName() {
        Matcher boxes = Pattern.compile("name=\"printHP\"\\s+value=\"(.*?)\" checked=\"checked\"").matcher(jsp);
        int count = 0;
        while (boxes.find()) {
            count++;
            assertThat(boxes.group(1)).isEqualTo("${carlos:forHtmlAttribute(section.prevName)}");
        }
        assertThat(count).isEqualTo(3);
        assertThat(jsp).contains("data-on-change=\"prevention.syncPrintSelection\"");
        assertThat(js).contains("box.value === source.value", "box.checked = source.checked");
    }

    @Test
    @DisplayName("should flag uncertain history in the visible, hidden and classic lists and skip empty review sets")
    void shouldFlagUncertainHistoryInAllLists() {
        assertThat(jsp).contains("prevention.cvc.reviewHeading");
        assertThat(assembler).contains("pageData.getPreventionData(key).isEmpty()");
        String[] sections = jsp.split("class=\"preventionSection\"");
        assertThat(sections).hasSize(4);
        for (int i = 1; i < sections.length; i++) {
            String section = sections[i];
            assertThat(section.substring(0, section.indexOf("class=\"headPrevention\"")))
                    .contains("section.catalogueUncertain", "<fmt:message key=\"prevention.cvc.catalogueUncertain\"/>");
        }
    }

    @Test
    @DisplayName("should refuse implicit submission so Enter in a vaccine box cannot print")
    void shouldRefuseImplicitSubmission_ofPrintForm() {
        // Each search box is labelled, so its Enter handling is reachable by assistive technology too.
        assertThat(jsp).contains("<label for=\"lotNumberToAdd2\" class=\"visually-hidden\">",
                "<label for=\"immunization\" class=\"visually-hidden\">");
        assertThat(jsp).contains("<form name=\"printFrm\" method=\"post\" data-on-submit=\"prevention.preventSubmit\"");
        assertThat(js.split("if \\(e\\.key === 'Enter'\\) \\{", -1)).hasSize(3);
        // An IME's Enter confirms composition and must not pick a suggestion either.
        assertThat(js.split("if \\(e\\.isComposing \\|\\| e\\.keyCode === 229\\) return;", -1)).hasSize(3);
        assertThat(js).doesNotContain("e.key === 'Enter' && activeIdx >= 0");
    }

    @Test
    @DisplayName("should check the selection before either print button sends the form")
    void shouldCheckSelection_beforeEitherPrint() {
        assertThat(js)
                .contains("function printImmOnly() {\n        submitPrint(true);\n    }")
                .contains("submitPrint(false);")
                .containsOnlyOnce("form.submit();")
                .doesNotContain("document.printFrm.submit()");
        int guard = js.indexOf("function submitPrint(immunizationsOnly) {");
        assertThat(js.indexOf("if (!onPrint()) {", guard)).isBetween(guard, js.indexOf("form.submit();"));
    }

    @Test
    @DisplayName("should show the print error banner whether or not there are recommendations")
    void shouldShowPrintError_outsideRecommendations() {
        int banner = jsp.indexOf("<c:if test=\"${page.printError}\">");
        assertThat(banner).isPositive()
                .isLessThan(jsp.indexOf("<c:if test=\"${page.hasRecommendations}\">"));
        assertThat(jsp).containsOnlyOnce("An error occurred while trying to print");
    }

    @Test
    @DisplayName("should say that nothing was printed because preventions could not be read")
    void shouldShowUnreadablePrintReason_insideThePrintErrorBanner() {
        int banner = jsp.indexOf("<c:if test=\"${page.printError}\">");
        int reason = jsp.indexOf("<fmt:message key=\"prevention.unreadable.print\"/>");
        assertThat(reason).isGreaterThan(banner)
                .isLessThan(jsp.indexOf("An error occurred while trying to print"));
        assertThat(jsp).contains("<c:when test=\"${page.printUnreadable}\">");
    }

    @Test
    @DisplayName("should read every listed type before writing any and show one message in place of the lists")
    void shouldShowOneUnreadableMessageInPlaceOfTheLists_whenATypeCannotBeRead() {
        int check = assembler.indexOf("boolean preventionsUnreadable = !pageData.canReadAll(listedPreventionTypes);");
        assertThat(check).isPositive().isLessThan(assembler.indexOf("if (!preventionsUnreadable && !classicPreventionView)"));
        assertThat(assembler.indexOf("pageData.getPreventionData(prevName)"))
                .isGreaterThan(assembler.indexOf("if (!preventionsUnreadable && !classicPreventionView)"));
        assertThat(assembler.indexOf("pageData.getPreventionData(prevType)"))
                .isGreaterThan(assembler.indexOf("else if (!preventionsUnreadable && configSets != null)"));
        int branch = jsp.indexOf("<c:when test=\"${page.preventionsUnreadable}\">");
        int message = jsp.indexOf("<fmt:message key=\"prevention.unreadable.message\"/>");
        assertThat(branch).isPositive().isLessThan(message);
        assertThat(message).isLessThan(jsp.indexOf("<c:when test=\"${not page.classicView}\">"));
    }
}
