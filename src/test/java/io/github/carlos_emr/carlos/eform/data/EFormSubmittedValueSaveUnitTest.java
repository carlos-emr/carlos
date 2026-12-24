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
package io.github.carlos_emr.carlos.eform.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Pins that every value a browser submits for an eForm reaches the stored form (issue #6988).
 *
 * <p>{@link EForm#setValues} found the fields by scanning the form's text and wrote each value
 * through the parsed document, which handed back the whole form re-serialised. The scan carried
 * its character offset from the old text into the new one. Wherever the re-serialised text was
 * shorter before that offset (a {@code <br />} written as {@code <br>}, a long default replaced
 * by a short value), the scan resumed past the next fields and their values were never written:
 * the saved form reopened and printed with those fields blank or unticked, with no error.</p>
 *
 * <p>The forms here are small models of real templates: self-closing markup ahead of the fields,
 * fields that sit side by side, defaults that are longer than what the user typed. The fields are
 * now found in the parsed form, which the later cases pin: a name holding {@code &}, an element
 * that only shares a field's name, tags in capitals, names that differ in letter case.
 * {@link EFormShippedTemplateRoundTripUnitTest} runs the same check over the shipped templates.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("fast")
@DisplayName("eForm submitted value save")
class EFormSubmittedValueSaveUnitTest extends CarlosUnitTestBase {

    @BeforeEach
    void registerDependencies() {
        registerMock(NioFileManager.class, mock(NioFileManager.class));
    }

    @Test
    @DisplayName("should write every field that follows self-closing markup")
    void shouldWriteEveryField_whenSelfClosingMarkupPrecedesThem() {
        // XHTML-style templates are common: every "/>" and "<br />" is rewritten shorter.
        EForm form = formOf("<meta http-equiv=\"Content-Type\" content=\"text/html; charset=utf-8\" />"
                        + "<link rel=\"stylesheet\" href=\"a.css\" />",
                "<br />".repeat(30)
                        + "<input type=\"checkbox\" name=\"c1\" /><input type=\"checkbox\" name=\"c2\" />"
                        + "<input type=\"text\" name=\"t1\" /><input type=\"text\" name=\"t2\" />"
                        + "<input type=\"text\" name=\"t3\" /><textarea name=\"note\"></textarea>");

        form.setValues(list("c1", "c2", "t1", "t2", "t3", "note"), list("on", "on", "one", "two", "three", "typed"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.selectFirst("input[name=c1]").hasAttr("checked")).isTrue();
        assertThat(saved.selectFirst("input[name=c2]").hasAttr("checked")).isTrue();
        assertThat(saved.selectFirst("input[name=t1]").attr("value")).isEqualTo("one");
        assertThat(saved.selectFirst("input[name=t2]").attr("value")).isEqualTo("two");
        assertThat(saved.selectFirst("input[name=t3]").attr("value")).isEqualTo("three");
        assertThat(saved.selectFirst("textarea[name=note]").text()).isEqualTo("typed");
    }

    @Test
    @DisplayName("should write the field after one whose long default was replaced by a short value")
    void shouldWriteNextField_whenLongDefaultIsReplacedByShortValue() {
        // Nothing here is rewritten by the parser, so only the value write changes the text.
        EForm form = normalizedFormOf("<input value=\"a default that is much longer than the typed value\" name=\"a\" type=\"text\">"
                + "<input name=\"b\" type=\"text\"><input name=\"c\" type=\"text\">");

        form.setValues(list("a", "b", "c"), list("", "bee", "sea"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.selectFirst("input[name=a]").attr("value")).isEmpty();
        assertThat(saved.selectFirst("input[name=b]").attr("value")).isEqualTo("bee");
        assertThat(saved.selectFirst("input[name=c]").attr("value")).isEqualTo("sea");
    }

    @Test
    @DisplayName("should write every field of a long form of adjacent fields")
    void shouldWriteEveryField_whenManyFieldsAreAdjacent() {
        StringBuilder controls = new StringBuilder("<img src=\"a.png\" /><hr />".repeat(12));
        ArrayList<String> names = new ArrayList<>();
        ArrayList<String> values = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            controls.append("<input type=\"text\" name=\"f").append(i).append("\" value=\"default ").append(i).append("\" />");
            names.add("f" + i);
            values.add(i % 3 == 0 ? "" : "v" + i);
        }
        EForm form = formOf("", controls.toString());

        form.setValues(names, values);

        Document saved = Jsoup.parse(form.getFormHtml());
        Map<String, String> stored = new LinkedHashMap<>();
        for (Element input : saved.select("input[name]")) {
            stored.put(input.attr("name"), input.attr("value"));
        }
        Map<String, String> submitted = new LinkedHashMap<>();
        for (int i = 0; i < names.size(); i++) {
            submitted.put(names.get(i), values.get(i));
        }
        assertThat(stored).isEqualTo(submitted);
    }

    @Test
    @DisplayName("should tick the chosen radio and write the fields after the group")
    void shouldCheckChosenRadioAndWriteLaterFields_whenAnEarlierRadioWasTheDefault() {
        EForm form = formOf("", "<br />".repeat(20)
                + "<input type=\"radio\" name=\"r\" value=\"a\" checked=\"checked\" />"
                + "<input type=\"radio\" name=\"r\" value=\"b\" /><input type=\"radio\" name=\"r\" value=\"c\" />"
                + "<input type=\"text\" name=\"after\" /><select name=\"s\"><option value=\"1\">1</option>"
                + "<option value=\"2\">2</option></select><input type=\"hidden\" name=\"last\" value=\"\" />");

        form.setValues(list("r", "after", "s", "last"), list("c", "text", "2", "end"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.select("input[name=r][checked]").eachAttr("value")).containsExactly("c");
        assertThat(saved.selectFirst("input[name=after]").attr("value")).isEqualTo("text");
        assertThat(saved.select("select[name=s] option[selected]").eachAttr("value")).containsExactly("2");
        assertThat(saved.selectFirst("input[name=last]").attr("value")).isEqualTo("end");
    }

    @Test
    @DisplayName("should leave another radio group alone when one group's choice is written")
    void shouldLeaveOtherRadioGroupAlone_whenOneGroupIsSubmitted() {
        // The second group has a radio of the submitted value; it is not part of the first group.
        EForm form = formOf("", "<br /><input type=\"radio\" name=\"side\" value=\"left\" checked=\"checked\" />"
                + "<input type=\"radio\" name=\"side\" value=\"right\" />"
                + "<input type=\"radio\" name=\"hand\" value=\"right\" />"
                + "<input type=\"radio\" name=\"hand\" value=\"left\" checked=\"checked\" />");

        form.setValues(list("side"), list("right"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.select("input[name=side][checked]").eachAttr("value")).containsExactly("right");
        assertThat(saved.select("input[name=hand][checked]").eachAttr("value")).containsExactly("left");
    }

    @Test
    @DisplayName("should leave the form text as it was when no submitted name is a field of the form")
    void shouldLeaveFormUntouched_whenNoSubmittedNameIsAField() {
        EForm form = formOf("", "<br /><input type=\"text\" name=\"t\" value=\"kept\" />");
        String authored = form.getFormHtml();

        form.setValues(list("other"), list("x"));

        assertThat(form.getFormHtml()).isEqualTo(authored);
    }

    @Test
    @DisplayName("should write a field whose name the parser writes differently from the template")
    void shouldWriteField_whenItsNameContainsAnAmpersand() {
        // Stored text has "&amp;" where the template and the browser have "&".
        EForm form = formOf("", "<input type=\"text\" name=\"first\" /><input type=\"checkbox\" name=\"UrineC&S\" />"
                + "<input type=\"text\" name=\"R&D\" />");

        form.setValues(list("first", "UrineC&S", "R&D"), list("one", "on", "typed"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "first").attr("value")).isEqualTo("one");
        assertThat(field(saved, "UrineC&S").hasAttr("checked")).isTrue();
        assertThat(field(saved, "R&D").attr("value")).isEqualTo("typed");
    }

    @Test
    @DisplayName("should write the field, not an earlier element that only shares its name")
    void shouldWriteField_whenAnotherElementSharesItsName() {
        EForm form = formOf("<meta name=\"author\" content=\"FAKE author\" />",
                "<a name=\"notes\"></a><input type=\"text\" name=\"author\" /><textarea name=\"notes\"></textarea>");

        form.setValues(list("author", "notes"), list("typed author", "typed notes"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.selectFirst("input[name=author]").attr("value")).isEqualTo("typed author");
        assertThat(saved.selectFirst("textarea[name=notes]").text()).isEqualTo("typed notes");
        assertThat(saved.selectFirst("meta[name=author]").hasAttr("value")).isFalse();
        assertThat(saved.selectFirst("a[name=notes]").text()).isEmpty();
    }

    @Test
    @DisplayName("should write fields whose tags are written in capitals")
    void shouldWriteFields_whenTheirTagsAreInCapitals() {
        EForm form = formOf("", "<INPUT TYPE=\"text\" NAME=\"x\"><TEXTAREA NAME=\"y\"></TEXTAREA>"
                + "<SELECT NAME=\"z\"><OPTION VALUE=\"1\">1</OPTION><OPTION VALUE=\"2\">2</OPTION></SELECT>");

        form.setValues(list("x", "y", "z"), list("typed", "note", "2"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.selectFirst("input[name=x]").attr("value")).isEqualTo("typed");
        assertThat(saved.selectFirst("textarea[name=y]").text()).isEqualTo("note");
        assertThat(saved.select("select[name=z] option[selected]").eachAttr("value")).containsExactly("2");
    }

    @Test
    @DisplayName("should write fields whose type is written in capitals, padded or empty")
    void shouldWriteFields_whenTheirTypeIsInCapitalsPaddedOrEmpty() {
        // A browser reads the type attribute without regard to letter case and treats an empty
        // one as text. Older eForms often write TYPE="TEXT"; those values used to be dropped.
        EForm form = formOf("", "<input type=\"TEXT\" name=\"a\" /><input type=\"Hidden\" name=\"b\" value=\"old\" />"
                + "<input type=\"Checkbox\" name=\"c\" /><input type=\" text \" name=\"d\" /><input type=\"\" name=\"e\" />"
                + "<input type=\"RADIO\" name=\"r\" value=\"x\" checked=\"checked\" /><input type=\"Radio\" name=\"r\" value=\"y\" />"
                + "<input type=\"DATE\" name=\"f\" />");

        form.setValues(list("a", "b", "c", "d", "e", "r", "f"),
                list("typed", "new", "on", "padded", "untyped", "y", "2026-12-07"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "a").attr("value")).isEqualTo("typed");
        assertThat(field(saved, "b").attr("value")).isEqualTo("new");
        assertThat(field(saved, "c").hasAttr("checked")).isTrue();
        assertThat(field(saved, "d").attr("value")).isEqualTo("padded");
        assertThat(field(saved, "e").attr("value")).isEqualTo("untyped");
        assertThat(field(saved, "f").attr("value")).isEqualTo("2026-12-07");
        assertThat(saved.select("input[name=r][checked]").eachAttr("value")).containsExactly("y");
    }

    @Test
    @DisplayName("should fold only ASCII letters of a type, as the browser does")
    void shouldFoldOnlyAsciiLetters_whenReadingTheType() {
        // U+212A KELVIN SIGN lowercases to "k" under a full Unicode fold, which would read this
        // control as a checkbox. The browser compares types ASCII case-insensitively, so for it
        // this is no checkbox, and the save must not tick it.
        EForm form = formOf("", "<input type=\"CHECKBOX\" name=\"c\" /><input type=\"CheckBox\" name=\"d\" />");

        form.setValues(list("c", "d"), list("on", "on"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "c").hasAttr("checked")).isFalse();
        assertThat(field(saved, "d").hasAttr("checked")).isTrue();
    }

    @Test
    @DisplayName("should leave a control alone when its type is one the save does not write")
    void shouldLeaveControlAlone_whenItsTypeIsNotWritten() {
        EForm form = formOf("", "<input type=\"BUTTON\" name=\"go\" value=\"Print\" /><input type=\"text\" name=\"after\" />");

        form.setValues(list("go", "after"), list("clicked", "typed"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "go").attr("value")).isEqualTo("Print");
        assertThat(field(saved, "after").attr("value")).isEqualTo("typed");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"number,120.5", "range,70", "time,14:30", "datetime-local,2026-12-07T14:30", "week,2026-W50",
            "month,2026-12", "email,fake@example.org", "tel,416-555-0100", "url,https://example.org/a?b=c&d=e",
            "search,FAKE term", "Number,7", "text4,misspelled type"})
    @DisplayName("should show what was entered in every kind of text box")
    void shouldWriteValue_forEveryKindOfTextBox(String type, String entered) {
        // Without the write the saved form shows the template's own value, or nothing.
        EForm form = formOf("", "<input type=\"" + type + "\" name=\"withDefault\" value=\"1\" />"
                + "<input type=\"" + type + "\" name=\"empty\" /><input type=\"text\" name=\"after\" />");

        form.setValues(list("withDefault", "empty", "after"), list(entered, entered, "typed"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "withDefault").attr("value")).isEqualTo(entered);
        assertThat(field(saved, "empty").attr("value")).isEqualTo(entered);
        assertThat(field(saved, "after").attr("value")).isEqualTo("typed");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"number", "time", "datetime-local", "week", "month", "email", "tel", "url", "search"})
    @DisplayName("should keep every kind of text box empty when its default was cleared")
    void shouldClearDefault_whenAnyKindOfTextBoxIsSubmittedBlank(String type) {
        EForm form = formOf("", "<input type=\"" + type + "\" name=\"cleared\" value=\"1\" />"
                + "<input type=\"" + type + "\" name=\"notSubmitted\" value=\"1\" />"
                + "<input type=\"" + type + "\" name=\"link\" value=\"x?fdid=${fdid}\" />");

        form.setValues(list("cleared", "link"), list("", ""));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "cleared").attr("value")).isEmpty();
        assertThat(field(saved, "notSubmitted").attr("value")).isEqualTo("1");
        // The instance-id marker is not a default the user cleared: a new form has no id to show yet.
        assertThat(field(saved, "link").attr("value")).isEqualTo("x?fdid=${fdid}");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"button", "submit", "reset", "image", "file", "password"})
    @DisplayName("should leave buttons, file pickers and password boxes as the template has them")
    void shouldLeaveControlAlone_forTypesThatShowNoSavedValue(String type) {
        EForm form = formOf("", "<input type=\"" + type + "\" name=\"x\" value=\"authored\" /><input name=\"after\" />");

        form.setValues(list("x", "after"), list("posted", "typed"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "x").attr("value")).isEqualTo("authored");
        assertThat(field(saved, "after").attr("value")).isEqualTo("typed");
    }

    @Test
    @DisplayName("should write each field its own value when two names differ only in letter case")
    void shouldWriteEachField_whenNamesDifferOnlyInLetterCase() {
        EForm form = formOf("", "<input type=\"text\" name=\"Weight\" /><input type=\"text\" name=\"weight\" />");

        form.setValues(list("Weight", "weight"), list("70", "71"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(field(saved, "Weight").attr("value")).isEqualTo("70");
        assertThat(field(saved, "weight").attr("value")).isEqualTo("71");
    }

    @Test
    @DisplayName("should check the submitted radio when a hidden field of the same name precedes the group")
    void shouldCheckSubmittedRadio_whenHiddenFieldOfSameNamePrecedesGroup() {
        EForm form = formOf("", "<br /><input type=\"hidden\" name=\"r\" value=\"none\" />"
                + "<input type=\"radio\" name=\"r\" value=\"a\" checked=\"checked\" /><input type=\"radio\" name=\"r\" value=\"b\" />");

        form.setValues(list("r"), list("b"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.select("input[type=radio][checked]").eachAttr("value")).containsExactly("b");
    }

    @Test
    @DisplayName("should check the submitted radio when an earlier write removed the group's first radio")
    void shouldCheckSubmittedRadio_whenEarlierWriteDetachedTheGroupsFirstRadio() {
        // The textarea's text is written into the first field named "x", the div, which drops the
        // radio inside it. The group is then found in the form, not through that detached radio.
        EForm form = formOf("", "<div name=\"x\"><input type=\"radio\" name=\"r\" value=\"a\" /></div>"
                + "<textarea name=\"x\"></textarea><input type=\"radio\" name=\"r\" value=\"b\" />");

        form.setValues(list("x", "r"), list("hello", "b"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.select("input[type=radio][checked]").eachAttr("value")).containsExactly("b");
    }

    @Test
    @DisplayName("should keep an edit already made to the parsed form when there is nothing to write")
    void shouldKeepEarlierDocumentEdit_whenNoSubmittedNameIsAField() {
        EForm form = formOf("", "<input type=\"text\" name=\"t\" value=\"kept\" />");
        form.setSubmissionToken("token-1");

        form.setValues(list("other"), list("x"));

        Document saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.select("input[type=hidden][value=token-1]")).hasSize(1);
        assertThat(saved.selectFirst("input[name=t]").attr("value")).isEqualTo("kept");
    }

    @Test
    @DisplayName("should leave a blank form blank")
    void shouldLeaveBlankFormBlank_whenValuesAreSubmitted() {
        EForm form = new EForm();
        form.setFormHtml("  ");

        form.setValues(list("t"), list("x"));

        assertThat(form.getFormHtml()).isEqualTo("  ");
    }

    @Test
    @DisplayName("should refuse to write values into an eForm that has no HTML")
    void shouldRefuse_whenFormHasNoHtml() {
        EForm form = new EForm();

        assertThatNullPointerException().isThrownBy(() -> form.setValues(list("t"), list("x")));
    }

    /** The first field with exactly this name; a CSS selector would compare names without letter case. */
    private static Element field(Document saved, String name) {
        return saved.select("input, textarea, select").stream()
                .filter(control -> name.equals(control.attr("name"))).findFirst().orElseThrow();
    }

    private static EForm formOf(String head, String controls) {
        EForm form = new EForm();
        form.setFormHtml("<html><head><title>FAKE form</title>" + head + "</head><body><form method=\"post\">"
                + controls + "</form></body></html>");
        return form;
    }

    /** A form already in the shape the parser writes, so that parsing and writing it changes nothing. */
    private static EForm normalizedFormOf(String controls) {
        EForm form = new EForm();
        form.setFormHtml("<!doctype html><html><head><title>FAKE form</title></head><body><form method=\"post\">"
                + controls + "</form></body></html>");
        return form;
    }

    private static ArrayList<String> list(String... values) {
        return new ArrayList<>(List.of(values));
    }
}
