/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The Mental Health Referral and Assessment pages, their print views, the Mental Health Act forms,
 * and their backing assembler/script files.
 *
 * <ul>
 *   <li>#4683: Every stored and posted value is written through {@code <carlos:encode>} for its context,
 *   never as raw EL output.</li>
 *   <li>#4595: Hidden {@code c_lastVisited} is double-quoted, and {@link LastVisitedPageResolver} resolves
 *   saved values before picking the target view.</li>
 *   <li>#4596: Print submits through {@code HTMLFormElement.prototype.submit.call(form)} because the
 *   hidden {@code submit} input shadows {@code form.submit()}.</li>
 *   <li>#4597: Forms 14 and 42 validate their own date fields and carry their own titles.</li>
 *   <li>#4600: Assessment Save never reloads {@code opener}.</li>
 * </ul>
 *
 * @since 2026-10-22
 */
@Tag("unit")
@Tag("form")
@DisplayName("Mental Health form pages")
class MentalHealthFormPagesJspRegressionTest {

    private static final Path FORM_DIR = Path.of("src/main/webapp/WEB-INF/jsp/form");
    private static final Path JS_DIR = Path.of("src/main/webapp/js/form");
    private static final Path ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/form/web/MentalHealthFormPageAssembler.java");

    /** Any EL expression output on the page; group 1 is the expression. */
    private static final Pattern EL_EXPRESSION = Pattern.compile("\\$\\{(.*?)}", Pattern.DOTALL);
    /** Any input value attribute reading a stored form value or lastVisited (encoded or raw). */
    private static final Pattern STORED_VALUE_ATTRIBUTE = Pattern.compile(
            "(?<!<carlos:encode\\s)value=(?:(\")<carlos:encode\\s+value=\"\\$\\{(?:page\\.values\\.|page\\.lastVisited)[^\"]*}\"\\s+context=\"([^\"]+)\"/>\"|([^\\s>]*\\$\\{(?:page\\.values\\.|page\\.lastVisited)[^\\s>]*))");
    /** An attribute value written by a JSP expression or tag with no quote around it. */
    private static final Pattern UNQUOTED_ATTRIBUTE = Pattern.compile("\\bvalue=<");
    /** Any carlos:encode tag wrapping page.values. or page.selectedLabels. */
    private static final Pattern ENCODED_PRINT_VALUE = Pattern.compile(
            "<carlos:encode\\s+value=\"\\$\\{page\\.(?:values|selectedLabels)\\.[^\"]+}\"/>");

    private static String jsp(String name) throws IOException {
        return Files.readString(FORM_DIR.resolve(name), StandardCharsets.UTF_8);
    }

    private static String js(String name) throws IOException {
        return Files.readString(JS_DIR.resolve(name), StandardCharsets.UTF_8);
    }

    /** EL expressions reading page.values / page.selectedLabels that are not wrapped in carlos:encode. */
    private static List<String> rawStoredValues(String page) {
        String withoutEncoded = page.replaceAll("<carlos:encode\\b[^>]*/>", "");
        List<String> raw = new ArrayList<>();
        Matcher expression = EL_EXPRESSION.matcher(withoutEncoded);
        while (expression.find()) {
            String code = expression.group(1).trim();
            if (code.contains("page.values") || code.contains("page.selectedLabels")) {
                raw.add(code);
            }
        }
        return raw;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formmhreferral.jsp", "formmhassessment.jsp", "formmhreferralprint.jsp",
            "formmhassessmentprint.jsp"})
    @DisplayName("should write every stored value through an encoder")
    void shouldEncodeEveryStoredValue_onPage(String name) throws IOException {
        assertThat(rawStoredValues(jsp(name))).as("stored values %s writes without an encoder", name).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"formmhreferral.jsp,31", "formmhassessment.jsp,29", "formmhoutcome.jsp,30"})
    @DisplayName("should quote and attribute-encode every stored value written into an input")
    void shouldAttributeEncodeStoredValues_inValueAttributes(String name, int expected) throws IOException {
        Matcher attribute = STORED_VALUE_ATTRIBUTE.matcher(jsp(name));
        int count = 0;
        while (attribute.find()) {
            count++;
            assertThat(attribute.group(1)).as("quoted value attribute at %d of %s", attribute.start(), name)
                    .isEqualTo("\"");
            assertThat(attribute.group(2)).as("encoder context at %d of %s", attribute.start(), name)
                    .isEqualTo("htmlAttribute");
        }

        // The readonly patient details, the page's own fields, the catalogue numbers and their "Other" boxes,
        // and the hidden record fields, c_lastVisited among them.
        assertThat(count).as("stored values written into a value attribute of %s", name).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"formmhreferral.jsp,r_refComments", "formmhassessment.jsp,a_assComments",
            "formmhoutcome.jsp,o_outComments"})
    @DisplayName("should write the comments box's saved text as encoded content, flush against the tags")
    void shouldContentEncodeComments_inTextarea(String name, String comments) throws IOException {
        assertThat(jsp(name)).contains("name=\"" + comments + "\"><carlos:encode value=\"${page.values."
                + comments + "}\"/></textarea>");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"formmhreferralprint.jsp,23,r_refComments,mhRefComments",
            "formmhassessmentprint.jsp,20,a_assComments,mhAssComments"})
    @DisplayName("should print every posted value encoded, and the comments with their line breaks")
    void shouldContentEncodePostedValues_inPrintView(String name, int expected, String comments, String styleClass)
            throws IOException {
        String page = jsp(name);
        Matcher encoded = ENCODED_PRINT_VALUE.matcher(page);
        int count = 0;
        while (encoded.find()) {
            count++;
        }

        // The patient details, the three catalogue entries of each list, and the comments.
        assertThat(count).isEqualTo(expected);
        assertThat(page)
                .contains("<span class=\"" + styleClass + "\"><carlos:encode value=\"${page.values."
                        + comments + "}\"/></span>")
                .containsPattern("\\." + styleClass + "\\s*\\{\\s*white-space:\\s*pre-wrap;\\s*}");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formmhreferral.jsp", "formmhassessment.jsp", "formmhoutcome.jsp"})
    @DisplayName("should encode the catalogue entries listed beside the numbers")
    void shouldContentEncodeCatalogueEntries_onPage(String name) throws IOException {
        assertThat(rawStoredValues(jsp(name))).isEmpty();
        assertThat(jsp(name)).contains("<carlos:encode value=\"${item.label}\"/>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formmhreferral.jsp", "formmhassessment.jsp", "formmhoutcome.jsp"})
    @DisplayName("should quote the hidden c_lastVisited so the page posts its name without a slash")
    void shouldQuoteLastVisited_onEveryPage(String name) throws IOException {
        String page = jsp(name);
        Matcher lastVisited = Pattern.compile("name=\"c_lastVisited\"\\s+value=(\\S)").matcher(page);

        assertThat(lastVisited.find()).as("hidden c_lastVisited on %s", name).isTrue();
        assertThat(lastVisited.group(1)).isEqualTo("\"");
        assertThat(UNQUOTED_ATTRIBUTE.matcher(page).find()).as("an unquoted value attribute on %s", name).isFalse();
    }

    @Test
    @DisplayName("should reopen a saved record on a page the form has")
    void shouldResolveStoredPage_beforeDispatchingToIt() throws IOException {
        String assembler = Files.readString(ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler.replaceAll("\\s+", " "))
                .contains("LastVisitedPageResolver.resolve( props.getProperty(\"c_lastVisited\"), \"referral\", \"assessment\", \"outcome\")");
        assertThat(assembler).doesNotContainPattern("ofView\\(\"form/formmh\"\\s*\\+\\s*props\\.getProperty");
    }

    @Test
    @DisplayName("should keep formmentalhealth.jsp as a clean scriptPolicy access-denied view")
    void shouldRenderAccessDeniedView_forFormMentalHealth() throws IOException {
        String page = jsp("formmentalhealth.jsp");

        assertThat(page).contains("<carlos:scriptPolicy/>")
                .contains("You have no rights to view the page.")
                .doesNotContain("<%=")
                .doesNotContain("<security:");
    }

    @Test
    @DisplayName("should leave the E-Chart that opened the Assessment page alone on Save")
    void shouldNotReloadOpener_whenAssessmentIsSaved() throws IOException {
        assertThat(jsp("formmhassessment.jsp")).doesNotContain("opener.location.reload");
        assertThat(js("carlosMentalHealthForm.js")).doesNotContain("opener.location.reload");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "formmhreferral.jsp,carlosMhReferralPrint.js",
            "formmhassessment.jsp,carlosMhAssessmentPrint.js",
            "formmhoutcome.jsp,carlosMhOutcomePrint.js"
    })
    @DisplayName("should submit Print through the form prototype, which the hidden submit input cannot shadow")
    void shouldSubmitPrint_throughFormPrototype(String name, String printScriptName) throws IOException {
        String page = jsp(name);
        String sharedScript = js("carlosMentalHealthForm.js");
        String printScript = js(printScriptName);

        assertThat(page).contains("<input type=\"hidden\" name=\"submit\"")
                .contains("/js/form/carlosMentalHealthForm.js")
                .contains("/js/form/" + printScriptName)
                .doesNotContain("document.forms[0].submit()");
        assertThat(sharedScript).doesNotContain("form.submit()")
                .doesNotContain("document.forms[0].submit()");
        assertThat(printScript).doesNotContain("form.submit()")
                .doesNotContain("document.forms[0].submit()")
                .contains("HTMLFormElement.prototype.submit.call(form);");
    }

    @ParameterizedTest(name = "Form {0}")
    @CsvSource({"1,formMentalHealthForm1.jsp", "14,formMentalHealthForm14.jsp", "42,formMentalHealthForm42.jsp"})
    @DisplayName("should title each Mental Health Act form after itself, not the lab requisition")
    void shouldTitleForm_afterItself(String number, String name) throws IOException {
        assertThat(jsp(name)).doesNotContain("Laboratory Requisition")
                .contains("<title><fmt:message key=\"form.mentalHealthForm" + number + ".title\"/></title>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formMentalHealthForm1.jsp", "formMentalHealthForm14.jsp", "formMentalHealthForm42.jsp"})
    @DisplayName("should post the version opened by the Mental Health Act form")
    void shouldPostSourceVersion_whenSavingMentalHealthActForm(String name) throws IOException {
        // These tables expose lowercase id. Reading ID from the record used to post zero on every edit.
        String page = jsp(name).replaceAll("\\s+", " ");
        assertThat(page).contains("<input type=\"hidden\" name=\"formId\" "
                + "value=\"${carlos:forHtmlAttribute(page.formId)}\"/>")
                .doesNotContain("name=\"ID\"");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formMentalHealthForm14.jsp", "formMentalHealthForm42.jsp"})
    @DisplayName("should validate the form's own dates, not the lab requisition's")
    void shouldNotCheckLabRequisitionDates_onSave(String name) throws IOException {
        assertThat(jsp(name)).doesNotContain("b_dateSigned").doesNotContain("o_specimenCollectionDate")
                .contains("/js/form/carlosMentalHealthActForm.js");
        assertThat(js("carlosMentalHealthActForm.js"))
                .doesNotContain("b_dateSigned")
                .doesNotContain("o_specimenCollectionDate");
        assertThat(Files.readString(ASSEMBLER, StandardCharsets.UTF_8))
                .contains("\"form.mentalHealthAct.invalidDate\"");
    }
}
