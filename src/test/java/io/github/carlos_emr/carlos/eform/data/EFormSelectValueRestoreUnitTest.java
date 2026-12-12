/**
 * Copyright (c) 2026 CARLOS Contributors
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * CARLOS EMR
 */
package io.github.carlos_emr.carlos.eform.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Pins which {@code <option>} a saved eForm marks as selected.
 *
 * <p>An option's value is its {@code value} attribute when it has one and its text otherwise.
 * The save used to compare the submitted value with the attribute alone, which reads as an empty
 * string when the attribute is missing: a select submitted blank then marked every value-less
 * option, and the reopened, printed and faxed form showed the last of them.
 *
 * @since 2026-11-12
 */
@Tag("unit")
@Tag("fast")
@DisplayName("eForm select restore")
class EFormSelectValueRestoreUnitTest extends CarlosUnitTestBase {

    private static final String VALUELESS =
            "<select name=\"s\"><option></option><option>Yes</option><option>No</option></select>";

    @BeforeEach
    void registerDependencies() {
        registerMock(NioFileManager.class, mock(NioFileManager.class));
    }

    @Test
    @DisplayName("should select only the empty option when a select of value-less options is submitted blank")
    void shouldSelectOnlyEmptyOption_whenValuelessSelectSubmittedBlank() {
        Document saved = save(VALUELESS, "s", "");

        assertThat(selectedTexts(saved, "s")).containsExactly("");
        assertThat(saved.select("select[name=s] option")).hasSize(3);
    }

    @Test
    @DisplayName("should select the option whose text was submitted when it has no value attribute")
    void shouldSelectOptionByText_whenOptionHasNoValueAttribute() {
        assertThat(selectedTexts(save(VALUELESS, "s", "Yes"), "s")).containsExactly("Yes");
        assertThat(selectedTexts(save(VALUELESS, "s", "No"), "s")).containsExactly("No");
    }

    @Test
    @DisplayName("should compare the collapsed option text the browser submits")
    void shouldMatchCollapsedText_whenOptionTextHasSurroundingWhitespace() {
        String html = "<select name=\"s\"><option></option><option>\n   Not   sure \n</option></select>";

        assertThat(selectedTexts(save(html, "s", "Not sure"), "s")).containsExactly("Not sure");
    }

    @Test
    void shouldRestoreAnOptionFromItsSubmittedNoscriptText() {
        String html = "<select name=\"s\"><option>Other</option>"
                + "<option>Follow up <noscript>by phone</noscript> tomorrow</option></select>";

        Document saved = save(html, "s", "Follow up by phone tomorrow");

        assertThat(saved.select("select[name=s] option").get(1).hasAttr("selected")).isTrue();
        assertThat(saved.select("select[name=s] option").getFirst().hasAttr("selected")).isFalse();
    }

    @Test
    @DisplayName("should prefer the value attribute over the text in a select that mixes both")
    void shouldUseValueAttributeFirst_whenOptionsMixAttributeAndText() {
        String html = "<select name=\"s\"><option value=\"\">Choose</option><option value=\"y\">Yes</option>"
                + "<option>No</option><option value=\"No\">Other</option></select>";

        assertThat(selectedTexts(save(html, "s", "y"), "s")).containsExactly("Yes");
        // "Yes" is the label of an option whose value is "y": the browser never submits it.
        assertThat(selectedTexts(save(html, "s", "Yes"), "s")).isEmpty();
        // Two options carry the value "No"; a single select submits the first.
        assertThat(selectedTexts(save(html, "s", "No"), "s")).containsExactly("No");
        assertThat(selectedTexts(save(html, "s", ""), "s")).containsExactly("Choose");
    }

    @Test
    @DisplayName("should clear a template default when the select is submitted blank")
    void shouldClearTemplateDefault_whenSelectSubmittedBlank() {
        String html = "<select name=\"s\"><option value=\"\">--</option><option value=\"a\" selected=\"selected\">A</option>"
                + "<option selected>B</option></select>";

        assertThat(selectedTexts(save(html, "s", ""), "s")).containsExactly("--");
    }

    @Test
    @DisplayName("should select nothing when a blank submission matches no option")
    void shouldSelectNothing_whenBlankSubmissionMatchesNoOption() {
        String html = "<select name=\"s\"><option value=\"a\" selected>A</option><option>B</option></select>";

        assertThat(selectedTexts(save(html, "s", ""), "s")).isEmpty();
    }

    @Test
    @DisplayName("should select only the first of two options that share a value")
    void shouldSelectFirstMatchOnly_whenOptionsShareValue() {
        String html = "<select name=\"s\"><option value=\"x\">One</option><option value=\"x\">Two</option></select>";

        assertThat(selectedTexts(save(html, "s", "x"), "s")).containsExactly("One");
    }

    @Test
    @DisplayName("should skip a disabled option that shares the submitted value")
    void shouldSkipDisabledOption_whenEnabledOptionSharesValue() {
        String html = "<select name=\"s\"><option value=\"\" disabled selected>Choose one</option>"
                + "<option value=\"\">None</option><option>Yes</option></select>";

        assertThat(selectedTexts(save(html, "s", ""), "s")).containsExactly("None");
    }

    @Test
    void shouldRestoreTheEnabledChoiceForAnOptionInADisabledGroupWithTheSameValue() {
        String html = "<select name=\"s\"><optgroup disabled label=\"Archive\">"
                + "<option id=\"archive\">A&nbsp;B</option></optgroup>"
                + "<option id=\"active\" selected>A&nbsp;B</option></select>";

        Document reopened = save(html, "s", "A\u00a0B");
        assertThat(reopened.select("option[selected]").eachAttr("id")).containsExactly("active");
    }

    @Test
    @DisplayName("should select every submitted option of a multiple select")
    void shouldSelectEverySubmittedOption_forMultipleSelect() {
        String html = "<select name=\"m\" multiple><option>a</option><option value=\"b\">B</option>"
                + "<option selected>c</option><option></option></select>";
        EForm form = formOf(html);

        form.setValues(list("m"), list("a"), Map.of("m", List.of("a", "b")));

        assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "m")).containsExactly("a", "B");
    }

    @Test
    @DisplayName("should select the blank option of a multiple select only when it was submitted")
    void shouldSelectBlankOption_forMultipleSelectSubmittedBlank() {
        String html = "<select name=\"m\" multiple><option></option><option>a</option><option>b</option></select>";
        EForm form = formOf(html);

        form.setValues(list("m"), list(""), Map.of("m", List.of("", "b")));

        assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "m")).containsExactly("", "b");
    }

    @Test
    @DisplayName("should select one option per submitted value when a multiple select repeats a value")
    void shouldSelectOneOptionPerValue_forMultipleSelectWithRepeatedValue() {
        String html = "<select name=\"m\" multiple><option value=\"x\">One</option><option value=\"x\">Two</option>"
                + "<option value=\"x\">Three</option></select>";
        EForm form = formOf(html);

        form.setValues(list("m"), list("x"), Map.of("m", List.of("x", "x")));

        assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "m")).containsExactly("One", "Two");
    }

    @Test
    @DisplayName("should use the single value when no full submission is supplied for a multiple select")
    void shouldUseSingleValue_forMultipleSelectWithoutSubmittedValues() {
        String html = "<select name=\"m\" multiple><option selected>a</option><option>b</option></select>";

        assertThat(selectedTexts(save(html, "m", "b"), "m")).containsExactly("b");
    }

    @Test
    void shouldUseTheScalarValue_whenNoRepeatedValuesAreSupplied() {
        EForm form = formOf("<input name=untouched value=keep>"
                + "<select name=m multiple><option selected>a</option><option>b</option></select>");

        form.setValues(list("m"), list("b"), null);

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(selectedTexts(saved, "m")).containsExactly("b");
        assertThat(saved.selectFirst("input[name=untouched]").val()).isEqualTo("keep");
    }

    @Test
    void shouldClearAMultipleSelect_whenItsRepeatedValuesAreEmpty() {
        // An empty list is how the instance API clears every choice (#6284), so it is not read as
        // "nothing sent" and the scalar value is not restored.
        EForm form = formOf("<input name=untouched value=keep>"
                + "<select name=m multiple><option selected>a</option><option>b</option></select>");

        form.setValues(list("m"), list("b"), Map.of("m", List.of()));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(selectedTexts(saved, "m")).isEmpty();
        assertThat(saved.selectFirst("input[name=untouched]").val()).isEqualTo("keep");
    }

    @Test
    void shouldLeaveTheFormUntouched_whenSubmittedNamesAndValuesHaveDifferentLengths() {
        EForm form = formOf(VALUELESS);
        String before = form.getFormHtml();

        form.setValues(list("s"), list());

        assertThat(form.getFormHtml()).isEqualTo(before);
    }

    @Test
    void shouldSaveAllSelectedValues_forLoadedTemplatesAndReopenedRevisions() {
        String html = formOf("<select name=\"m\" multiple><option selected>a</option>"
                + "<option>b</option><option>c</option></select>").getFormHtml();
        var template = mock(io.github.carlos_emr.carlos.commn.model.EForm.class);
        when(template.getId()).thenReturn(51);
        when(template.getFormDate()).thenReturn(new Date(0));
        when(template.getFormTime()).thenReturn(new Date(0));
        when(template.getFormHtml()).thenReturn(html);
        var templates = mock(EFormDao.class);
        when(templates.find(Integer.valueOf(51))).thenReturn(template);
        registerMock(EFormDao.class, templates);

        var revision = new EFormData();
        revision.setFormId(51);
        revision.setDemographicId(661);
        revision.setFormDate(new Date(0));
        revision.setFormData(html);
        var revisions = mock(EFormDataDao.class);
        when(revisions.find(Integer.valueOf(83))).thenReturn(revision);
        registerMock(EFormDataDao.class, revisions);

        for (EForm form : List.of(new EForm("51", "661"), new EForm("51", "661", "995"), new EForm("83"))) {
            assertThat(form.getFormHtml()).isEqualTo(html);
            form.setValues(list("m"), list("b"), Map.of("m", List.of("b", "c")));

            assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "m"))
                    .as("template %s, revision %s, provider %s", form.getFid(), form.getFdid(), form.getProviderNo())
                    .containsExactly("b", "c");
        }
    }

    @Test
    @DisplayName("should use only the first submitted value for a single select")
    void shouldUseFirstValueOnly_forSingleSelectWithSeveralSubmittedValues() {
        EForm form = formOf(VALUELESS);

        form.setValues(list("s"), list("Yes"), Map.of("s", List.of("Yes", "No")));

        assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "s")).containsExactly("Yes");
    }

    @Test
    @DisplayName("should change nothing when the submitted names and values do not pair up")
    void shouldLeaveTheFormAsItIs_whenNamesAndValuesDiffInNumber() {
        EForm form = formOf(VALUELESS);
        String before = form.getFormHtml();

        form.setValues(list("s", "t"), list("Yes"), Map.of());

        assertThat(form.getFormHtml()).isEqualTo(before);
    }

    @Test
    @DisplayName("should use the single value when no per-name submission map is passed at all")
    void shouldUseSingleValue_whenSubmittedValuesIsNull() {
        EForm form = formOf(VALUELESS);

        form.setValues(list("s"), list("No"), null);

        assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "s")).containsExactly("No");
    }

    @Test
    @DisplayName("should use the single value when the submission map holds an empty list for the select")
    void shouldUseSingleValue_whenSubmittedListForTheSelectIsEmpty() {
        EForm form = formOf(VALUELESS);

        form.setValues(list("s"), list("Yes"), Map.of("s", List.of()));

        assertThat(selectedTexts(Jsoup.parse(form.getFormHtml()), "s")).containsExactly("Yes");
    }

    @Test
    @DisplayName("should restore a text-only option whose text holds a no-break space, as the browser submitted it")
    void shouldRestoreTextOnlyOption_whenItsTextHoldsANoBreakSpace() {
        // A browser submits an option's text with only HTML white space collapsed: a no-break space stays.
        String html = "<select name=\"s\"><option>Not done</option><option>Not&nbsp;done</option>"
                + "<option value=\"Pending\">Later</option></select>";

        assertThat(selectedPositions(save(html, "s", "Not\u00a0done"), "s")).containsExactly(1);
        assertThat(selectedPositions(save(html, "s", "Not done"), "s")).containsExactly(0);
        // An explicit value attribute still restores, and so does collapsed text.
        assertThat(selectedPositions(save(html, "s", "Pending"), "s")).containsExactly(2);
        assertThat(selectedPositions(save("<select name=\"s\"><option>\n  Not   sure </option></select>", "s", "Not sure"), "s"))
                .containsExactly(0);
    }

    @Test
    @DisplayName("should still clear a text, textarea and radio default that was submitted empty")
    void shouldClearOtherDefaults_whenSubmittedEmpty() {
        String html = "<input type=\"text\" name=\"t\" value=\"default\">"
                + "<textarea name=\"a\">default</textarea>"
                + "<input type=\"radio\" name=\"r\" value=\"\"><input type=\"radio\" name=\"r\" value=\"x\" checked>";
        EForm form = formOf(html);

        form.setValues(list("t", "a", "r"), list("", "", ""));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.selectFirst("input[name=t]").attr("value")).isEmpty();
        assertThat(saved.selectFirst("textarea[name=a]").text()).isEmpty();
        assertThat(saved.select("input[name=r][checked]")).hasSize(1);
        assertThat(saved.selectFirst("input[name=r][checked]").attr("value")).isEmpty();
    }

    private static Document save(String controls, String name, String value) {
        EForm form = formOf(controls);
        form.setValues(list(name), list(value));
        return Jsoup.parse(form.getFormHtml());
    }

    private static EForm formOf(String controls) {
        EForm form = new EForm();
        form.setFormHtml("<html><head><title>FAKE form</title></head><body><form method=\"post\">"
                + controls + "</form></body></html>");
        return form;
    }

    private static List<String> selectedTexts(Document saved, String name) {
        return saved.select("select[name=" + name + "] option[selected]").stream().map(Element::text).toList();
    }

    /** The positions, in document order, of the selected options of the select named {@code name}. */
    private static List<Integer> selectedPositions(Document saved, String name) {
        List<Element> options = saved.select("select[name=" + name + "] option");
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).hasAttr("selected")) positions.add(i);
        }
        return positions;
    }

    private static ArrayList<String> list(String... values) {
        return new ArrayList<>(List.of(values));
    }
}
