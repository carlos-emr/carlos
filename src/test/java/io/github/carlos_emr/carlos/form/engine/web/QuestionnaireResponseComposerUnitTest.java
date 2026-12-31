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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.validation.SchemaBaseValidator;
import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class QuestionnaireResponseComposerUnitTest {
    private static final String BASE = "https://carlos-emr.github.io/native-forms/";

    private final FormPlan plan = WebFixture.plan();

    private JsonNode export(StoredRecord record) throws Exception {
        return export(plan, null, record);
    }

    private static JsonNode export(FormPlan plan, String alternate, StoredRecord record) throws Exception {
        return WebFixture.JSON.readTree(QuestionnaireResponseComposer.json(plan, alternate, record, WebFixture.ZONE));
    }

    /** Values given in another order than the definition. */
    private static StoredRecord full() {
        var values = new LinkedHashMap<String, Answer>();
        values.put("closing", Answer.of("FAKE end"));
        values.put("size", Answer.of("l"));
        values.put("score", Answer.of("7.0"));
        values.put("visitDate", Answer.of("2026-01-31"));
        values.put("seen", Answer.NO);
        values.put("note", Answer.of("line 1\n  line 2 \u00e9 \ud83e\ude7a <b>&\""));
        var rows = List.of(new Answers.Row("9", Map.of("itemName", Answer.of("second key first"), "itemScore", Answer.of("-0.50"))), new Answers.Row("2", Map.of()),
                new Answers.Row("3", Map.of("itemName", Answer.NULL, "itemScore", new Answer(Answer.State.UNREPRESENTED, "about 5"))));
        return WebFixture.record(new RecordRef("fake-visit", 41), new Answers(values, Map.of("items", rows)),
                List.of(new StoredRecord.Undisplayed("old_column", "Old question", "FAKE kept")), true);
    }

    @Test
    void shouldFollowTheQuestionnaire_withPagesRowsAndExactValues() throws Exception {
        JsonNode response = export(full());

        assertThat(response).isEqualTo(WebFixture.JSON.readTree("""
                {"resourceType":"QuestionnaireResponse",
                 "extension":[{"url":"%1$sStructureDefinition/undisplayed-value","extension":[{"url":"field","valueString":"old_column"},
                   {"url":"label","valueString":"Old question"},{"url":"value","valueString":"FAKE kept"}]}],
                 "identifier":{"system":"%1$srecord/fake-visit","value":"41"},
                 "questionnaire":"%1$sQuestionnaire/fake-visit|1.2.0","status":"completed","subject":{"reference":"Patient/12"},
                 "authored":"2026-01-31T10:15:07-05:00","author":{"reference":"Practitioner/101"},
                 "item":[
                  {"linkId":"page-1","item":[
                   {"linkId":"note","text":"FAKE note","answer":[{"valueString":"line 1\\n  line 2 \u00e9 \ud83e\ude7a <b>&\\""}]},
                   {"linkId":"seen","text":"FAKE seen","answer":[{"valueBoolean":false}]},
                   {"linkId":"visitDate","text":"FAKE visitDate","answer":[{"valueDate":"2026-01-31"}]},
                   {"linkId":"score","text":"FAKE score","answer":[{"valueDecimal":7.0}]},
                   {"linkId":"size","text":"FAKE size","answer":[{"valueCoding":{"system":"urn:fake:size","code":"l","display":"Large"}}]}]},
                  {"linkId":"page-2","item":[
                   {"linkId":"items","text":"FAKE items","item":[
                    {"linkId":"itemName","text":"FAKE itemName","answer":[{"valueString":"second key first"}]},
                    {"linkId":"itemScore","text":"FAKE itemScore","answer":[{"valueDecimal":-0.50}]}]},
                   {"linkId":"items","text":"FAKE items"},
                   {"linkId":"items","text":"FAKE items","item":[
                    {"extension":[{"url":"%1$sStructureDefinition/stored-value","valueString":"about 5"}],"linkId":"itemScore","text":"FAKE itemScore"}]},
                   {"linkId":"closing","text":"FAKE closing","answer":[{"valueString":"FAKE end"}]}]}]}
                """.formatted(BASE)));
    }

    /** A receiver would show the stored zero of a box that nobody ticked as an answer "No". */
    @Test
    void shouldNotAnswerNo_forABoxWithoutItsTick() throws Exception {
        FormPlan box = WebFixture.withTick(plan);

        JsonNode empty = export(box, null, WebFixture.record(box, new Answers(Map.of("seen", Answer.NO), Map.of())));
        JsonNode ticked = export(box, null, WebFixture.record(box, new Answers(Map.of("seen", Answer.YES), Map.of())));

        assertThat(empty.at("/item/0/item")).isEqualTo(WebFixture.json("[{'extension':[{'url':'" + BASE + "StructureDefinition/stored-value','valueString':'false'}],'linkId':'seen','text':'FAKE seen'}]"));
        assertThat(ticked.at("/item/0/item")).isEqualTo(WebFixture.json("[{'linkId':'seen','text':'FAKE seen','answer':[{'valueBoolean':true}]}]"));
    }

    @Test
    void shouldKeepTheMeasuredPrecision_inTheTextOfTheDocument() {
        assertThat(QuestionnaireResponseComposer.json(plan, null, full(), WebFixture.ZONE)).contains("\"valueDecimal\": 7.0\n", "\"valueDecimal\": -0.50\n");
    }

    @Test
    void shouldBeAValidR4Resource_forTheOfficialSchema() {
        FhirContext context = FhirContext.forR4Cached();
        var checker = context.newValidator().registerValidatorModule(new SchemaBaseValidator(context));

        var result = checker.validateWithResult(QuestionnaireResponseComposer.json(plan, null, full(), WebFixture.ZONE));
        var wrong = checker.validateWithResult("{\"resourceType\":\"QuestionnaireResponse\",\"item\":[{\"text\":\"no link id\"}]}");

        assertThat(result.isSuccessful()).as("%s", result.getMessages()).isTrue();
        assertThat(wrong.isSuccessful()).as("the schema is really applied").isFalse();
    }

    @Test
    void shouldKeepTheSameAnswersAndReleaseMetadata_inCapturedFhirXmlAndJson() {
        var context = FhirContext.forR4Cached();
        var saved = new ExportedForm(plan, full(), WebFixture.ZONE, true);
        var xml = new String(QuestionnaireResponseComposer.capturedXml(saved), StandardCharsets.UTF_8);
        var json = new String(QuestionnaireResponseComposer.captured(saved), StandardCharsets.UTF_8);
        var checker = context.newValidator().registerValidatorModule(new SchemaBaseValidator(context));
        var result = checker.validateWithResult(xml);
        assertThat(result.isSuccessful()).as("%s", result.getMessages()).isTrue();
        var actual = context.newXmlParser().parseResource(QuestionnaireResponse.class, xml);
        var expected = context.newJsonParser().parseResource(QuestionnaireResponse.class, json);
        assertThat(actual.equalsDeep(expected)).isTrue();
        assertThat(actual.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.AMENDED);
        assertThat(xml).contains("manifestSha256", "savedManifestSha256", plan.manifest(),
                "undisplayed-value", "stored-value", "value=\"-0.50\"");
    }

    @Test
    void shouldPreserveHistoricalTextOutsideXml10_inBothFhirEncodings() throws Exception {
        String text = "synthetic\tline\nnext\rline\0note \u00e9";
        String unrepresented = "old\u000bscore";
        String hidden = "retained\uffff";
        var answers = new Answers(Map.of("note", Answer.of(text),
                "score", new Answer(Answer.State.UNREPRESENTED, unrepresented)), Map.of());
        var record = WebFixture.record(new RecordRef("fake-visit", 1), answers,
                List.of(new StoredRecord.Undisplayed("old", null, hidden)), true);
        var saved = new ExportedForm(plan, record, WebFixture.ZONE);
        var json = new String(QuestionnaireResponseComposer.captured(saved), StandardCharsets.UTF_8);
        var xml = new String(QuestionnaireResponseComposer.capturedXml(saved), StandardCharsets.UTF_8);
        var context = FhirContext.forR4Cached();
        var decoded = context.newXmlParser().parseResource(QuestionnaireResponse.class, xml);
        assertThat(decoded.equalsDeep(context.newJsonParser().parseResource(QuestionnaireResponse.class, json))).isTrue();
        assertThat(WebFixture.JSON.readTree(json).findValuesAsText("valueBase64Binary"))
                .extracting(value -> new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8))
                .containsExactlyInAnyOrder(text, unrepresented, hidden);
    }

    @Test
    void shouldLeaveOutUnansweredQuestions_andPagesWithoutAnswers() throws Exception {
        var answers = new Answers(Map.of("note", Answer.NULL, "seen", Answer.BLANK, "closing", Answer.of("x")), Map.of("items", List.of()));

        JsonNode items = export(WebFixture.record(plan, answers)).get("item");

        assertThat(items).isEqualTo(WebFixture.json("[{'linkId':'page-2','item':[{'linkId':'closing','text':'FAKE closing','answer':[{'valueString':'x'}]}]}]"));
    }

    @Test
    void shouldDiscloseAValue_thatTheQuestionTypeCannotExpress() throws Exception {
        var answers = new Answers(Map.of("visitDate", Answer.of("2026-02-30"), "score", Answer.of("07"), "size", Answer.of("xl"), "seen", Answer.of("yes")), Map.of());

        JsonNode items = export(WebFixture.record(plan, answers)).get("item").get(0).get("item");

        assertThat(items).hasSize(4).allSatisfy(item -> {
            assertThat(item.has("answer")).isFalse();
            assertThat(item.get("extension").get(0).get("url").textValue()).isEqualTo(BASE + "StructureDefinition/stored-value");
        });
        assertThat(items.findValuesAsText("valueString")).containsExactly("yes", "2026-02-30", "07", "xl");
    }

    @Test
    void shouldNameTheAlternateDefinition_andTheSourceOfTheNumber() throws Exception {
        JsonNode response = export(plan, "2020", WebFixture.record(new RecordRef("fakeSource", 5), Answers.EMPTY, List.of(), true));

        assertThat(response.get("questionnaire").textValue()).isEqualTo(BASE + "Questionnaire/fake-visit-2020|1.2.0");
        assertThat(response.get("identifier").get("system").textValue()).isEqualTo(BASE + "record/fakeSource");
        assertThat(response.has("item")).isFalse();
    }

    @Test
    void shouldMarkOnlyChangedCompletionsAsAmended_andKeepTheRecordedQuestionnaire() throws Exception {
        var record = full();
        JsonNode amended = WebFixture.JSON.readTree(QuestionnaireResponseComposer.json(new ExportedForm(plan, record, WebFixture.ZONE, true)));
        assertThat(amended.get("status").textValue()).isEqualTo("amended");
        assertThat(amended.get("questionnaire")).isEqualTo(export(record).get("questionnaire"));
        assertThat(amended.get("item")).isEqualTo(export(record).get("item"));

        var open = WebFixture.record(record.ref(), Answers.EMPTY, List.of(), false);
        var unknown = WebFixture.record(record.ref(), Answers.EMPTY, List.of(), null);
        for (StoredRecord other : List.of(open, unknown)) {
            String json = QuestionnaireResponseComposer.json(new ExportedForm(plan, other, WebFixture.ZONE, true));
            assertThat(WebFixture.JSON.readTree(json)).isEqualTo(export(other));
        }
    }

    @Test
    void shouldTellAnOpenAnUnknownAndACompletedRecordApart_withTheStatus() throws Exception {
        var ref = new RecordRef("fake-visit", 1);

        JsonNode open = export(WebFixture.record(ref, Answers.EMPTY, List.of(), false));
        JsonNode unknown = export(WebFixture.record(ref, Answers.EMPTY, List.of(), null));

        assertThat(open.get("status").textValue()).isEqualTo("in-progress");
        assertThat(open.has("extension")).isFalse();
        assertThat(unknown.get("status").textValue()).isEqualTo("completed");
        assertThat(unknown.get("extension")).isEqualTo(WebFixture.json("[{'url':'" + BASE + "StructureDefinition/completion-unknown','valueBoolean':true}]"));
    }

    @Test
    void shouldUseTheOffsetOfTheClinic_onTheDayOfTheRecord() throws Exception {
        var summer = new StoredRecord(new RecordRef("fake-visit", 1), 12, "a b/../c", LocalDateTime.of(2026, 7, 1, 23, 59, 59, 999_000_000), null, null, "oscar19",
                Answers.EMPTY, List.of(), "f", true, false, true);

        JsonNode response = export(summer);

        assertThat(response.get("authored").textValue()).isEqualTo("2026-07-01T23:59:59-04:00");
        assertThat(response.has("author")).isFalse();
    }

    /** The encoder drops a text of spaces without a word, so it is disclosed as its bytes. A label of spaces says nothing. */
    @Test
    void shouldDiscloseATextOfSpaces_insteadOfLosingIt() throws Exception {
        var answers = new Answers(Map.of("score", new Answer(Answer.State.UNREPRESENTED, "   "), "note", Answer.of(" \n"), "closing", Answer.of(" x ")), Map.of());
        var record = WebFixture.record(new RecordRef("fake-visit", 1), answers, List.of(new StoredRecord.Undisplayed("old", null, " "), new StoredRecord.Undisplayed("other", " ", "FAKE")), true);

        JsonNode response = export(record);

        JsonNode first = response.get("item").get(0).get("item");
        assertThat(first.get(0).get("extension").get(0).get("valueBase64Binary").textValue()).isEqualTo("IAo=");
        assertThat(first.get(1).get("extension").get(0).get("valueBase64Binary").textValue()).isEqualTo("ICAg");
        assertThat(response.get("item").get(1).get("item").get(0).get("answer").get(0).get("valueString").textValue()).isEqualTo(" x ");
        assertThat(response.get("extension").get(0).get("extension").get(1).get("valueBase64Binary").textValue()).isEqualTo("IA==");
        assertThat(response.get("extension").get(1).get("extension").findValuesAsText("url")).containsExactly("field", "value");
    }
}
