/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Verify the original native JSPs used when no replacement package is installed. */
@Tag("unit")
@Tag("form")
class NativeQuestionnaireJspRegressionUnitTest {
    private static final Path FORMS = Path.of("src/main/webapp/WEB-INF/jsp/form");
    private static final Path JS_FORMS = Path.of("src/main/webapp/js/form");
    private static final Pattern CHOICES = Pattern.compile("var choiceFormat = new Array\\(([^)]+)\\)");
    /** The same on a page that uses js/form/questionnaire.js: names of the first and the last box of each question. */
    private static final Pattern PARTS = Pattern.compile("data-parts='([^']+)'");
    /** The same on a page that uses js/form/carlosRehabPartA.js. */
    private static final Pattern CONFIG = Pattern.compile("data-config='([^']+)'");
    private static final Pattern CONFIG_CHOICE_FORMAT = Pattern.compile("\"choiceFormat\"\\s*:\\s*\\[((\\[[^]]*],?\\s*)+)]");
    /** The form key on a page that uses js/form/carlosRehabPartB.js. */
    private static final Pattern REHAB_FORM = Pattern.compile("data-rehab-form=\"([^\"]+)\"");
    private static final Pattern ANSWERS = Pattern.compile("[\"\'](\\w+)[\"\']\\s*,\\s*[\"\'](\\w+)[\"\']");

    private static String page(String stem) throws IOException {
        return Files.readString(FORMS.resolve(stem + ".jsp"));
    }

    private static String script(String name) throws IOException {
        return Files.readString(JS_FORMS.resolve(name));
    }

    /** Keep browser control order, including hidden inputs used by formScripts.js. */
    private static List<Element> controls(String jsp) {
        String body = jsp.substring(jsp.indexOf("<body"))
                .replaceAll("(?s)<%.*?%>", "")
                .replaceAll("(?s)<(?:fmt:message|carlos:encode)\\s++.*?/>", "")
                .replaceAll("\\$\\{[^}]*}", "");
        return Jsoup.parse(body).select("form input, form textarea, form select, form button");
    }

    /** The first and the last box of each question, as places among the fields of the form. */
    private static int[] places(String jsp, List<String> names) throws IOException {
        var parts = PARTS.matcher(jsp);
        if (parts.find()) {
            return ANSWERS.matcher(parts.group(1)).results()
                    .flatMapToInt(answer -> IntStream.of(names.indexOf(answer.group(1)), names.indexOf(answer.group(2)))).toArray();
        }
        var config = CONFIG.matcher(jsp);
        if (config.find()) {
            var choices = CONFIG_CHOICE_FORMAT.matcher(config.group(1));
            assertThat(choices.find()).as("choiceFormat in data-config").isTrue();
            return ANSWERS.matcher(choices.group(1)).results()
                    .flatMapToInt(answer -> IntStream.of(names.indexOf(answer.group(1)), names.indexOf(answer.group(2)))).toArray();
        }
        var rehab = REHAB_FORM.matcher(jsp);
        if (rehab.find()) {
            String key = rehab.group(1);
            String js = script("carlosRehabPartB.js");
            var section = Pattern.compile("\\b" + Pattern.quote(key) + "\\s*:\\s*\\{.*?choiceGroups\\s*:\\s*\\[((\\[[^]]*],?\\s*)+)]", Pattern.DOTALL).matcher(js);
            assertThat(section.find()).as("choiceGroups for %s in carlosRehabPartB.js", key).isTrue();
            return ANSWERS.matcher(section.group(1)).results()
                    .flatMapToInt(answer -> IntStream.of(names.indexOf(answer.group(1)), names.indexOf(answer.group(2)))).toArray();
        }
        var matcher = CHOICES.matcher(jsp);
        assertThat(matcher.find()).isTrue();
        return Arrays.stream(matcher.group(1).split(",")).map(String::strip).mapToInt(Integer::parseInt).toArray();
    }

    private static List<List<String>> groups(String jsp) throws IOException {
        var fields = controls(jsp);
        int[] pairs = places(jsp, fields.stream().map(field -> field.attr("name")).toList());
        assertThat(pairs.length % 2).isZero();
        List<List<String>> result = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            var group = fields.subList(pairs[i], pairs[i + 1] + 1);
            assertThat(group).allMatch(e -> e.attr("type").equals("checkbox"));
            result.add(group.stream().map(e -> e.attr("name")).toList());
        }
        return result;
    }

    @ParameterizedTest
    @ValueSource(strings = {"formSF36", "formSF36caregiver"})
    void shouldPostTheDisplayedSfAnswer_andKeepCommentOutsideTheGroup(String stem) throws IOException {
        String jsp = page(stem);
        assertThat(jsp).doesNotContain("Q3jesLot")
                .containsPattern("name=\"Q3jYesLot\"\\s*(?:<%= props.getProperty\\(\"|\\$\\{page.checked\\(')Q3jYesLot[\"']");
        var groups = groups(jsp);
        assertThat(groups).hasSize(37);
        assertThat(groups.get(15)).startsWith("Q4dAll").endsWith("Q4dNone").doesNotContain("Q4dCmt");
        assertThat(groups.getLast()).startsWith("Q12aNotAns").endsWith("Q12aMuch");
    }

    @Test
    void shouldGroupActualCheckboxes_withoutIncludingTextOrSaveButtons() throws IOException {
        assertThat(groups(page("formtreatmentpref")))
                .containsExactly(List.of("treatmentGr", "controlGr", "eitherGr"));
        assertThat(groups(page("formInternetAccess")).getLast()).containsExactly("infoY", "infoN");
        assertThat(groups(page("formSatisfactionScale"))).containsExactly(
                List.of("believe1Y", "believe1N"), List.of("receive2Y", "receive2N"),
                List.of("receiveOT3Y", "receiveP3Y", "receiveB3Y"));
    }

    @ParameterizedTest
    @CsvSource({
            "formcostquestionnaire,31,51,4,plannedHospN,itemCost3",
            "formlatelifeFDIfunction,177,216,8,FD7None,FD32Cannot",
            "formintakeinfo,65,88,7,smkY,heartFailureDoNotKnow",
            "formSatisfactionScale,6,9,2,believe1Y,receive2N"
    })
    void shouldUseTheSameAnswerRangeForBothChecks(String stem, int start, int end, int minimum,
                                                 String first, String last) throws IOException {
        String jsp = page(stem);
        var fields = controls(jsp);
        assertThat(fields.get(start).attr("name")).isEqualTo(first);
        assertThat(fields.get(end).attr("name")).isEqualTo(last);
        var config = CONFIG.matcher(jsp);
        if (config.find()) {
            String check = "{\"start\":\"%s\",\"end\":\"%s\",\"minCheck\":%d,\"minText\":0}".formatted(first, last, minimum);
            assertThat(config.group(1)).contains(check);
            assertThat(script("carlosRehabPartA.js"))
                    .contains("checkBeforeNext(page)", "checkBeforeSave(state, form)", "runChecks(page.checks)");
            return;
        }
        var rehab = REHAB_FORM.matcher(jsp);
        assertThat(rehab.find()).as("data-rehab-form on %s", stem).isTrue();
        String expected = "['%s', '%s', %d, 0]".formatted(first, last, minimum);
        String js = script("carlosRehabPartB.js");
        assertThat(js).contains("last: [" + expected + "]")
                .containsPattern("(?s)all:\\s*\\[\\s*(?:\\[[^\\]]*],\\s*)*" + Pattern.quote(expected));
    }

    @Test
    void shouldDefineTheHomeFallsBackLink() throws IOException {
        assertThat(page("formhomefalls"))
                .contains("<carlos:script src=\"/js/form/questionnaire.js\" defer=\"defer\"/>",
                        "data-start=\"questionnaire\"", "data-on-click=\"questionnaire.previous\"")
                .doesNotContain("bTackoPage2");
        assertThat(script("questionnaire.js"))
                .contains("'questionnaire.previous': (link) => show(numberOf(link) - 1)");
    }

    @Test
    void shouldRoundTripQuotedWalkText_withoutEncodingCheckboxMarkup() throws IOException {
        String jsp = page("form2minwalk");
        String text = "SYNTHETIC 18\" chair & <step> 'left' à";
        Properties values = new Properties();
        for (String key : List.of("Q1Cmt", "Q2Cmt", "Q3Cmt", "Q2time1", "Q2time2", "distance")) {
            String expression = "<carlos:encode value=\"${page.values." + key + "}\" context=\"htmlAttribute\"/>";
            assertThat(jsp).contains("value=\"" + expression + "\"");
            values.setProperty(key, text);
            jsp = jsp.replace(expression, FormPropertyEncoder.propAttr(values, key));
        }
        assertThat(jsp).contains("<c:if test=\"${!page.viewOnly}\">",
                "<carlos:encode value=\"${page.values.getOrDefault('studyID', 'N/A')}\" context=\"html\"/>");
        var fields = controls(jsp);
        assertThat(fields.stream().filter(e -> values.containsKey(e.attr("name"))).toList())
                .hasSize(6).allMatch(e -> e.val().equals(text));
        for (var field : fields) {
            if (field.attr("type").equals("checkbox")) {
                assertThat(jsp).contains("${page.checked('" + field.attr("name") + "')} />");
            }
        }
        assertThat(groups(jsp)).hasSize(2).allMatch(group -> group.size() == 5);
    }

    @Test
    void shouldRoundTripApostrophesInInternetAccess() throws IOException {
        String jsp = page("formInternetAccess");
        var values = new Properties();
        String text = "O'Brien & <synthetic>";
        values.setProperty("internetOtherTx", text);
        String expression = "<carlos:encode value=\"${page.values.internetOtherTx}\" context=\"htmlAttribute\"/>";
        assertThat(jsp).contains("value=\"" + expression + "\"");
        var rendered = jsp.replace(expression, FormPropertyEncoder.propAttr(values, "internetOtherTx"));
        assertThat(controls(rendered).stream().filter(e -> e.attr("name").equals("internetOtherTx")).toList())
                .singleElement().matches(input -> text.equals(input.val()));
    }

    @Test
    void shouldReadAndPostTheExactLegacyChfColumnNames() throws IOException {
        String jsp = page("formchf");
        String ddl = Files.readString(Path.of("database/mysql/migration/common/V1__baseline_schema.sql"));
        String table = ddl.substring(ddl.indexOf("CREATE TABLE `formchf` (")).split("\\) ENGINE=", 2)[0];
        var fields = controls(jsp);
        for (String key : List.of("ervisits2", "ervisits3", "challange1", "challange2", "challange3")) {
            assertThat(table).contains("`" + key + "` varchar");
            assertThat(fields).filteredOn(e -> key.equals(e.attr("name"))).hasSize(1);
            assertThat(jsp).containsPattern("name=\"" + key + "\"[^>]*value=\"\\$\\{carlos:forHtmlAttribute\\(page\\.valueOrDefault\\('"
                    + key + "', ''\\)\\)\\}\"");
        }
    }
}
