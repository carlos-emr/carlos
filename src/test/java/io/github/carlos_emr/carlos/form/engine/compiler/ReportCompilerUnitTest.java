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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OutsideFormExport;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Rules for the reports of a package")
class ReportCompilerUnitTest {
    private static final String PLOT = "{'chart': {'x': {'type': '%s', 'min': %s, 'max': %s, 'from': 100, 'to': 300}, 'y': {'min': 0, 'max': 50, 'from': 400, 'to': 200},"
            + " 'outside': [{'area': [[%s, 0], [%s, 50], [%s, 50]]}], 'series': [{'points': [{'x': %s, 'y': 5}]}]}}";
    @TempDir
    private Path folder;

    private void compile(SamplePackage form) throws SpecException {
        form.write(folder);
        SamplePackage.compiler().compile(folder);
    }

    private SpecException refused(SamplePackage form) {
        return catchThrowableOfType(SpecException.class, () -> compile(form));
    }

    private SamplePackage outside() {
        return SamplePackage.of("first-form").attachment(SamplePackage.QUESTIONNAIRE, file ->
                ((com.fasterxml.jackson.databind.node.ObjectNode) file.get("companions")).putObject("exports")
                        .put("path", "assets/exports.json").put("sha256", "0".repeat(64)))
                .file("assets/exports.json", """
                        {"format":1,"exports":{"trail":{"title":"Fictional walk","type":"xml","element":"trip",
                        "records":"latestOfEach","fields":[{"name":"who","patient":"name"},
                        {"name":"distance","answer":"weight","number":"whole"},
                        {"name":"date","answer":"visitDate","date":"iso"},
                        {"name":"rest","firstTicked":[{"answer":"hasPain","code":"Y"}],"ifUnticked":"unknown"}]}}}
                        """.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void shouldExportAFictionalFormat_withEscapedTextAndExplicitOmissions() throws Exception {
        outside().write(folder);
        var plan = SamplePackage.compiler().compile(folder);
        var answers = new io.github.carlos_emr.carlos.form.engine.store.Answers(java.util.Map.of(
                "weight", io.github.carlos_emr.carlos.form.engine.store.Answer.of("5.5"),
                "hasPain", io.github.carlos_emr.carlos.form.engine.store.Answer.YES,
                "visitDate", io.github.carlos_emr.carlos.form.engine.store.Answer.of("2026-05-01"),
                "remarks", io.github.carlos_emr.carlos.form.engine.store.Answer.of("Not mapped")), java.util.Map.of());
        var record = new io.github.carlos_emr.carlos.form.engine.store.StoredRecord(
                new io.github.carlos_emr.carlos.form.engine.store.RecordRef(plan.numbering(), 1), 7, "5", null, null,
                plan.manifest(), "unknown", answers, java.util.List.of(), "fake", true, true, true);
        var exported = new io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm(plan, record, java.time.ZoneOffset.UTC);
        var file = io.github.carlos_emr.carlos.form.engine.lifecycle.OutsideFormExport.write(exported, "trail", java.util.Map.of("name", "A & B"));
        assertThat(new String(file.content(), java.nio.charset.StandardCharsets.UTF_8))
                .contains("<trip><who>A &amp; B</who><distance>6</distance><date>2026-05-01</date><rest>Y</rest></trip>");
        assertThat(file.omitted()).containsExactly("remarks");
        var unanswered = new io.github.carlos_emr.carlos.form.engine.store.StoredRecord(record.ref(), 7, "5", null, null,
                plan.manifest(), "unknown", new io.github.carlos_emr.carlos.form.engine.store.Answers(java.util.Map.of(), java.util.Map.of()),
                java.util.List.of(), "fake", true, true, true);
        var empty = new io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm(plan, unanswered, java.time.ZoneOffset.UTC);
        var defaulted = io.github.carlos_emr.carlos.form.engine.lifecycle.OutsideFormExport.write(empty, "trail", java.util.Map.of());
        assertThat(new String(defaulted.content(), java.nio.charset.StandardCharsets.UTF_8)).contains("<rest>unknown</rest>");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"unknown", "hasPain", "walkDay"})
    void shouldRejectOutsideReferences_toMissingRepeatedOrWronglyTypedQuestions(String id) {
        var form = outside().set("exports", "/exports/trail/fields/1/answer", "'" + id + "'");
        assertThat(refused(form)).extracting(SpecException::pointer).asString().startsWith("/exports/trail/fields/1");
    }

    private static final String EXTRA_FIELD = "/exports/trail/fields/-";

    private OutsideFormExport.Document writeTrip(SamplePackage sample, Map<String, Answer> values) throws Exception {
        sample.write(folder);
        var plan = SamplePackage.compiler().compile(folder);
        var record = new StoredRecord(new RecordRef(plan.numbering(), 1), 7, "5", null, null,
                plan.manifest(), "unknown", new Answers(values, Map.of()), List.of(), "fake", true, true, true);
        return OutsideFormExport.write(new ExportedForm(plan, record, ZoneOffset.UTC), "trail", Map.of());
    }

    private SamplePackage numberedStops() {
        return outside().set("exports", EXTRA_FIELD, """
                {"name":"start","answer":"remarks","integerList":{"following":["middle","end"],"minimum":1,"maximum":20}}
                """);
    }

    @Test
    void shouldPreserveDeclaredOrderAndMeasurements_whenTextContainsExplicitStops() throws Exception {
        var sample = numberedStops()
                .set("exports", EXTRA_FIELD, "{'name':'conditions','unassessed':'U'}")
                .set("exports", EXTRA_FIELD, "{'name':'length','answer':'painWhere','number':'wholeText','scale':{'factor':1000,'below':100}}")
                .set("exports", EXTRA_FIELD, "{'name':'departure','answer':'visitDate','date':'isoUtc'}");
        var file = writeTrip(sample, Map.of("remarks", Answer.of("20, 1; 3"),
                "painWhere", Answer.of("3.6255"), "visitDate", Answer.of("2026-01-15")));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).contains(
                "<start>20</start><middle>1</middle><end>3</end><conditions>U</conditions>",
                "<length>3626</length><departure>2026-01-15Z</departure>");
        assertThat(file.omitted()).isEmpty();
        var copy = new OutsideFormExport.Document(file.content(), file.omitted());
        file.content()[0] = 0;
        assertThat(file).isEqualTo(copy).hasSameHashCodeAs(copy);
        assertThat(file.toString()).doesNotContain("3626");
    }

    @Test
    void shouldWriteOnlyExplicitItems_whenThereAreMoreSlotsThanAnswers() throws Exception {
        var file = writeTrip(numberedStops(), Map.of("remarks", Answer.of("  4  2 ")));
        assertThat(new String(file.content(), StandardCharsets.UTF_8))
                .contains("<start>4</start><middle>2</middle>").doesNotContain("<end>");
        assertThat(file.omitted()).isEmpty();
        assertThat(file.missing()).isEmpty();
    }

    @Test
    void shouldListOnlyMissingRequiredElements_inDestinationOrder() throws Exception {
        var sample = numberedStops().set("exports", "/exports/trail/allFieldsRequired", "true")
                .set("exports", EXTRA_FIELD, "{'name':'description','textLines':['painWhere']}")
                .set("exports", EXTRA_FIELD, "{'name':'assessment','unassessed':'U'}")
                .set("exports", EXTRA_FIELD, "{'name':'return','firstTicked':[{'answer':'hasPain','code':'yes'}]}");
        var file = writeTrip(sample, Map.of("remarks", Answer.of("4 2")));
        assertThat(file.missing()).containsExactly("who", "distance", "date", "end", "return");
        assertThat(file.omitted()).isEmpty();
        assertThat(new String(file.content(), StandardCharsets.UTF_8))
                .contains("<rest>unknown</rest>", "<description>", "<assessment>U</assessment>")
                .doesNotContain("<distance>", "<end>", "<return>");
        assertThat(file).isNotEqualTo(new OutsideFormExport.Document(file.content(), file.omitted()));
        assertThat(file.toString()).doesNotContain("return");
    }

    @Test
    void shouldReportBothUnusableAnswersAndMissingElements_whenTheListIsAmbiguous() throws Exception {
        var sample = numberedStops().set("exports", "/exports/trail/allFieldsRequired", "true");
        var file = writeTrip(sample, Map.of("remarks", Answer.of("4-7"), "weight", Answer.of("6.5")));
        assertThat(file.missing()).containsExactly("who", "date", "start", "middle", "end");
        assertThat(file.omitted()).containsExactly("remarks");
    }

    @Test
    void shouldRejectRequiredFlag_whenItIsNotABoolean() {
        var sample = outside().set("exports", "/exports/trail/allFieldsRequired", "'yes'");
        assertThat(refused(sample)).isNotNull();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1-3", "3,3", "2,,3", "2, ,3", "1,2,", "1 2 3 4", "1 0", "21", "1 and 2", "01", "99999999999"})
    void shouldReconcileTheEntireList_withoutEmittingAPartialGuess(String input) throws Exception {
        var file = writeTrip(numberedStops(), Map.of("remarks", Answer.of(input)));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("<start>", "<middle>", "<end>");
        assertThat(file.omitted()).containsExactly("remarks");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"100", "3500", "3 kg", "-1", "0", "3e2"})
    void shouldReconcileAmbiguousMeasurements_withoutUnitGuessing(String input) throws Exception {
        var sample = outside().set("exports", EXTRA_FIELD,
                "{'name':'length','answer':'painWhere','number':'wholeText','scale':{'factor':1000,'below':100}}");
        var file = writeTrip(sample, Map.of("painWhere", Answer.of(input)));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("<length>");
        assertThat(file.omitted()).containsExactly("painWhere");
    }

    @Test
    void shouldCombineTextInPackageOrder_withoutLosingEitherSource() throws Exception {
        var sample = outside().set("exports", EXTRA_FIELD, "{'name':'notes','textLines':['remarks','painWhere']}");
        var file = writeTrip(sample, Map.of("remarks", Answer.of("First & second"), "painWhere", Answer.of("<third>")));
        assertThat(new String(file.content(), StandardCharsets.UTF_8))
                .contains("<notes>First &amp; second\n&lt;third></notes>");
        assertThat(file.omitted()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldWriteAnEmptyString_whenNoTextLineIsRecorded(boolean required) throws Exception {
        var sample = outside().set("exports", "/exports/trail/allFieldsRequired", Boolean.toString(required))
                .set("exports", EXTRA_FIELD, "{'name':'notes','textLines':['remarks','painWhere']}")
                .set("exports", EXTRA_FIELD, "{'name':'location','answer':'painWhere'}");
        var file = writeTrip(sample, Map.of("remarks", Answer.BLANK));
        assertThat(new String(file.content(), StandardCharsets.UTF_8))
                .contains("<notes></notes>").doesNotContain("<location>");
        assertThat(file.omitted()).isEmpty();
        if (required) assertThat(file.missing()).containsExactly("who", "distance", "date", "location");
        else assertThat(file.missing()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "{'name':'new','answer':'remarks','integerList':{'following':['start'],'minimum':1,'maximum':5}}",
            "{'name':'new','answer':'remarks','integerList':{'following':['next'],'minimum':5,'maximum':1}}",
            "{'name':'new','answer':'weight','integerList':{'following':['next'],'minimum':1,'maximum':5}}",
            "{'name':'new','textLines':['remarks','walkDay']}", "{'name':'new','textLines':['remarks','weight']}",
            "{'name':'new','answer':'weight','omitCode':'1'}", "{'name':'new','unassessed':'0','answer':'weight'}",
            "{'name':'new','unassessed':'0','date':'iso'}", "{'name':'new','patient':'name','ifUnticked':'0'}",
            "{'name':'new','answer':'weight','scale':{'factor':1,'below':10}}"})
    void shouldRejectInvalidDestinationsAndConversions_beforeInstallation(String rule) {
        var sample = numberedStops().set("exports", EXTRA_FIELD, rule);
        assertThat(refused(sample)).extracting(SpecException::pointer).asString().startsWith("/exports/trail/fields");
    }

    private SamplePackage shapes() {
        return SamplePackage.of("shape-map").attachment(SamplePackage.QUESTIONNAIRE, file ->
                ((com.fasterxml.jackson.databind.node.ObjectNode) file.get("companions")).putObject("exports")
                        .put("path", "assets/exports.json").put("sha256", "0".repeat(64)))
                .file("assets/exports.json", """
                        {"format":1,"exports":{"trail":{"title":"Fake route","type":"xml","element":"trip",
                        "records":"latestOfEach","fields":[{"name":"size","answer":"shapeSize","omitCode":"3"},
                        {"name":"shape","firstTicked":[{"answer":"circleSeen","code":"C"},
                        {"answer":"squareSeen","code":"S"}],"ifUnticked":"unknown"}]}}}
                        """.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldReconcileBothMarks_whenAnExclusiveChoiceHasTwoAnswers() throws Exception {
        var sample = shapes().set("behaviour", "/choices", "[{'members':['circleSeen','squareSeen'],'relation':'exclusive'}]");
        var file = writeTrip(sample, Map.of("circleSeen", Answer.YES, "squareSeen", Answer.YES));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("<shape>");
        assertThat(file.omitted()).containsExactlyInAnyOrder("circleSeen", "squareSeen");
    }

    @Test
    void shouldReconcileAdditionalMarks_whenMultipleSelectionsAreAllowed() throws Exception {
        var file = writeTrip(shapes(), Map.of("circleSeen", Answer.YES, "squareSeen", Answer.YES));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).contains("<shape>C</shape>");
        assertThat(file.omitted()).containsExactly("squareSeen");
    }

    @Test
    void shouldConsumeNegativeMarksAfterTheSelectedOption_andKeepAValidChoice() throws Exception {
        var file = writeTrip(shapes(), Map.of("circleSeen", Answer.YES, "squareSeen", Answer.NO, "shapeSize", Answer.of("1")));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).contains("<size>1</size><shape>C</shape>");
        assertThat(file.omitted()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"3", "11"})
    void shouldReconcileChoiceCodes_whenUnsetOrUnrepresentable(String input) throws Exception {
        var value = input.equals("3") ? Answer.of(input) : new Answer(Answer.State.UNREPRESENTED, input);
        var file = writeTrip(shapes(), Map.of("shapeSize", value));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("<size>");
        assertThat(file.omitted()).containsExactly("shapeSize");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 128, 129, 255})
    void shouldReconcileAnOmittedChoice_forSupportedCodeLengths(int length) throws Exception {
        String code = "x".repeat(length);
        var sample = outside().set("questionnaire", "/item/0/item/3", """
                {"linkId":"painWhere","type":"choice","answerOption":[
                {"valueCoding":{"system":"urn:example:locations","code":"%s","display":"Unset"}}]}
                """.formatted(code))
                .set("exports", EXTRA_FIELD, "{'name':'location','answer':'painWhere','omitCode':'%s'}".formatted(code));
        var file = writeTrip(sample, Map.of("painWhere", Answer.of(code)));
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).doesNotContain("<location>");
        assertThat(file.omitted()).containsExactly("painWhere");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 256})
    void shouldRejectOmitCode_whenOutsideTheChoiceCodeLengthLimits(int length) {
        var sample = shapes().set("exports", "/exports/trail/fields/0/omitCode", "'" + "x".repeat(length) + "'");
        var failure = refused(sample);
        assertThat(failure.code()).isEqualTo(SpecException.Code.SCHEMA);
        assertThat(failure.pointer()).isEqualTo("/exports/trail/fields/0/omitCode");
    }

    private static SamplePackage plot(String type, String min, String max, String corner) {
        String x = type.equals("date") ? "{'item': 'measuredOn'}" : "5";
        return SamplePackage.of("shape-map").set("reports", "/plots", PLOT.formatted(type, min, max, corner, corner, corner, x))
                .set("reports", "/reports/map/sheets/0/marks/-", "{'kind': 'plot', 'plot': 'chart'}");
    }

    /** The chart goes from 100 to 300 and from 200 to 400 on a paper of 612 by 792. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {
        "72 | 4 | 468 | 26 | |", "72 | 174 | 468 | 26 | |", "0 | 0 | 100 | 792 | |", "300 | 300 | 312 | 26 | |",
        "72 | 4 | 541 | 26 | /width | goes from 0 to 612",
        "72 | 770 | 468 | 23 | /height | goes from 0 to 792",
        "72 | 175 | 468 | 26 | '' | lies on the chart"})
    void shouldRefuseBoxForSentences_offThePaperOrOnTheChart(String x, String y, String width, String height, String part, String message) throws Exception {
        var form = plot("decimal", "0", "10", "1").set("reports", "/plots/chart/notices", "{'x': %s, 'y': %s, 'width': %s, 'height': %s}".formatted(x, y, width, height));
        if (part == null) compile(form);
        else assertThat(refused(form)).hasMessageContaining(message).extracting(SpecException::pointer).isEqualTo("/plots/chart/notices" + part.replace("'", ""));
    }

    @ParameterizedTest
    @CsvSource({"report, missing", "selection, missing"})
    void shouldRefuseUnknownChartReferences_inRegistration(String field, String value) {
        var form = SamplePackage.of("first-form").set("registration", "/chartExport", "{'report':'diary'}")
                .set("registration", "/chartExport/" + field, "'" + value + "'");
        assertThat(refused(form)).extracting(SpecException::pointer).isEqualTo("/chartExport/" + field);
    }

    @Test
    void shouldRequireAChartChoice_onlyWhenThePackageHasMultipleReports() throws Exception {
        var sample = SamplePackage.of("first-form").edit("assets/reports.json", file -> {
            var definitions = (com.fasterxml.jackson.databind.node.ObjectNode) file.get("reports");
            var other = definitions.get("diary").deepCopy();
            ((com.fasterxml.jackson.databind.node.ObjectNode) other).put("file", "record");
            definitions.set("record", other);
        });
        sample.write(folder);
        assertThat(SamplePackage.compiler().compile(folder).chartExport()).isEmpty();
        sample.set("registration", "/chartExport", "{'report':'record'}").write(folder);
        var paper = SamplePackage.compiler().compile(folder).chartExport().orElseThrow();
        assertThat(paper.report()).isEqualTo("record");
        assertThat(paper.selection()).isNull();
    }

    @Test
    void shouldAcceptListedAnswer_withSheetsOfTheReport() {
        assertThatNoException().isThrownBy(() -> compile(SamplePackage.of("shape-map").set("reports", "/reports/map/unplaced/0/sheets", "['front']")));
    }

    @Test
    void shouldRefuseListedAnswer_whenItsSheetIsUnknown() {
        // A misspelt sheet would hide the answer from every report.
        assertThat(refused(SamplePackage.of("shape-map").set("reports", "/reports/map/unplaced/0/sheets", "['frnt']"))).hasMessageContaining("frnt")
                .extracting(SpecException::pointer).isEqualTo("/reports/map/unplaced/0/sheets/0");
    }

    @Test
    void shouldRefuseDefaultSelection_thatTheReportDoesNotHave() {
        assertThat(refused(SamplePackage.of("shape-map").set("reports", "/reports/map/defaultSelection", "'frnt'"))).hasMessageContaining("frnt")
                .extracting(SpecException::pointer).isEqualTo("/reports/map/defaultSelection");
    }

    /** Three ticks of one question had one label, so a tick at "no" was printed as the topic with a Yes behind it. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Shape: circle | Shape: square | | ",
        " | | | ",
        "Shape | Shape: square | circle | 1",
        "Shape: circle | Shape | square | 2",
        "Circle or square | circle  or SQUARE | circleSeen | 2",
        "Circle, area | | | ",
        "Area: circle | area | area | 2",
    })
    void shouldRefuseLabel_thatDoesNotTellAnswersApart(String circle, String square, String named, String entry) throws Exception {
        var form = SamplePackage.of("shape-map").set("behaviour", "/choices", "[{'members': ['circleSeen', 'squareSeen', 'outline']}]");
        for (String[] tick : new String[][] {{"circleSeen", circle}, {"squareSeen", square}}) {
            form = form.set("reports", "/reports/map/unplaced/-", "{'item': '%s'%s}".formatted(tick[0], tick[1] == null ? "" : ", 'label': '" + tick[1] + "'"));
        }
        if (named == null) compile(form);
        else assertThat(refused(form)).hasMessageContainingAll("\"" + named + "\"", "1".equals(entry) ? "circleSeen" : "squareSeen").extracting(SpecException::pointer).isEqualTo("/reports/map/unplaced/" + entry + "/label");
    }

    /** A name that never stands on paper cannot be mistaken for another one. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {"true | ", "false | , 'when': {'not': {'answered': {'item': 'remark'}}}"})
    void shouldCompareOnlyNames_thatCanBePrinted(boolean accepted, String when) throws Exception {
        var form = SamplePackage.of("shape-map").set("reports", "/reports/map/unplaced/-", "{'item': 'circleSeen', 'label': 'Shape'}")
                .set("reports", "/reports/map/unplaced/-", "{'item': 'squareSeen', 'label': 'Shape', 'print': 'omit', 'reason': 'FAKE'" + Objects.requireNonNullElse(when, "") + "}");
        if (accepted) compile(form);
        else assertThat(refused(form)).hasMessageContaining("same name as \"circleSeen\"");
    }

    /** A landscape sheet with a body came out upright. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {"'size': [842, 595], | size", "'size': [595, 842], | size", "'background': {'asset': 'assets/grid.png'}, | background", "'foot': {'x': 300, 'y': 20}, | foot",
        "'size': [612, 792], | ", " | "})
    void shouldRefuseASheetWithABody_thatIsNoLetterPaper(String more, String pointer) throws Exception {
        String fields = Stream.of("measuredOn", "circleSeen", "squareSeen", "outline", "shapeSize", "edgeTop", "edgeLeft", "edgeSum", "remark").map("{'kind': 'field', 'item': '%s'}"::formatted).collect(Collectors.joining(", "));
        String sheet = "{'id': 'front', %s'body': [%s]}".formatted(Objects.requireNonNullElse(more, ""), fields);
        var form = SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0", sheet);
        if (pointer == null) compile(form);
        else assertThat(refused(form)).hasMessageContaining("marks").extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/" + pointer);
    }

    /** A row of the chart is no answer of the form, so nobody would miss its tick behind the form. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {
        "{'kind': 'mark', 'when': {'eq': [{'var': 'row', 'field': 'value'}, '1']}, 'x': 60, 'y': 50} | ",
        "{'kind': 'box', 'when': {'eq': [{'var': 'row', 'field': 'value'}, '1']}, 'x': 60, 'y': 50, 'width': 9, 'height': 9} | ",
        "{'kind': 'caption', 'text': 'high', 'when': {'eq': [{'var': 'row', 'field': 'value'}, '1']}, 'x': 60, 'y': 50} | accepted",
        "{'kind': 'line', 'x': 60, 'y': 50, 'x2': 69, 'y2': 50} | accepted",
    })
    void shouldRefuseTickOfARow_thatCanGoOnBehindTheForm(String mark, String accepted) throws Exception {
        String rows = "{'kind': 'rows', 'from': {'result': 'earlierLengths'}, 'step': 9, %s'marks': [{'kind': 'text', 'value': {'var': 'row', 'field': 'value'}, 'x': 9, 'y': 50}, " + mark + "]}";
        var goesOn = SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/0", rows.formatted(""));
        if (accepted == null) assertThat(refused(goesOn)).hasMessageContaining("overflow").extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/0/marks/1");
        else compile(goesOn);
        compile(SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/0", rows.formatted("'overflow': 'refuse', ")));
    }

    /** The marks of a sheet can be measured in pixels of its art, a chart without art never is. Its points were drawn beside the paper without a word. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {"/x/to | 612 | ", "/x/to | 1027 | goes from 0 to 612", "/x/from | -1 | goes from 0 to 612", "/y/from | 793 | goes from 0 to 792",
        "/background | {'asset': 'assets/grid.png'} | goes from 0 to 16"})
    void shouldRefuseChart_thatGoesBesideThePaper(String part, String value, String message) throws Exception {
        var form = plot("decimal", "0", "10", "1").set("reports", "/plots/chart" + part, value);
        if (message == null) compile(form);
        else assertThat(refused(form)).hasMessageContaining(message).extracting(SpecException::pointer).isEqualTo("/plots/chart" + ("/background".equals(part) ? "/x/from" : part));
    }

    @Test
    void shouldAcceptDates_onADateAxis() {
        assertThatNoException().isThrownBy(() -> compile(plot("date", "'2026-01-01'", "'2026-12-31'", "'2026-02-28'")));
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '|', value = {
        "decimal | '2026-01-01' | 10 | 1 | /plots/chart/x/min",
        "decimal | 0 | 10 | '2026-01-01' | /plots/chart/outside/0/area/0/0",
        "date | '2026-01-01' | '2026-02-30' | 1 | /plots/chart/x/max",
        "date | '2026-01-01' | '2026-01-01' | 1 | /plots/chart/x",
    })
    void shouldRefuseAxis_withAnEndThatHasNoPlace(String type, String min, String max, String corner, String pointer) {
        assertThat(refused(plot(type, min, max, corner))).extracting(SpecException::pointer).isEqualTo(pointer);
    }

    @Test
    void shouldRefuseTextMark_whenScaledFontMinSizeOrLeadingFallsBelowLegibilityFloor() throws Exception {
        var tinyFont = SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/9/font", "{'size': 3.5}");
        assertThat(refused(tinyFont)).hasMessageContaining("4.0 pt").extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/9/font/size");

        var tinyMin = SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/9/minSize", "3.0");
        assertThat(refused(tinyMin)).hasMessageContaining("4.0 pt").extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/9/minSize");

        var tightLeading = SamplePackage.of("shape-map").set("reports", "/reports/map/sheets/0/marks/9/leading", "2.5");
        assertThat(refused(tightLeading)).hasMessageContaining("too tight").extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/9/leading");

        // At 4.0 pt with 3.2 pt leading (0.8x), the mark meets the floor and compiles cleanly.
        var atFloor = SamplePackage.of("shape-map")
                .set("reports", "/reports/map/sheets/0/marks/9/minSize", "4.0")
                .set("reports", "/reports/map/sheets/0/marks/9/leading", "3.2");
        assertThatNoException().isThrownBy(() -> compile(atFloor));
    }

    @Test
    void shouldAllowZeroWeightFilledBox_whileRefusingZeroLineWeightAndZeroTextWidth() throws Exception {
        var borderlessFill = SamplePackage.of("shape-map")
                .set("reports", "/reports/map/sheets/0/marks/-", "{'kind': 'box', 'x': 10, 'y': 10, 'width': 20, 'height': 12, 'fill': '#ffffff', 'weight': 0}");
        assertThatNoException().isThrownBy(() -> compile(borderlessFill));

        var zeroLine = SamplePackage.of("shape-map")
                .set("reports", "/reports/map/sheets/0/marks/-", "{'kind': 'line', 'x': 10, 'y': 10, 'x2': 30, 'y2': 10, 'weight': 0}");
        assertThat(refused(zeroLine)).extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/10/weight");

        var zeroTextWidth = SamplePackage.of("shape-map")
                .set("reports", "/reports/map/sheets/0/marks/9/width", "0");
        assertThat(refused(zeroTextWidth)).extracting(SpecException::pointer).isEqualTo("/reports/map/sheets/0/marks/9/width");
    }
}
