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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class FormPageAssemblerUnitTest {
    private static final String ALL_HOSTILE = "</script><script>alert(1)</script><!--<script>\u2028\u2029&lt;]]>\"'\\\u0085\ud83e\ude7a";

    private final FactSource facts = mock(FactSource.class);
    private final OperationCatalogue operations = mock(OperationCatalogue.class);
    private final FormPageAssembler pages = new FormPageAssembler(facts, operations);
    private final FormPlan plan = WebFixture.plan();

    @BeforeEach
    void setUp() {
        when(facts.type(anyString())).thenAnswer(call -> WebFixture.factType(call.getArgument(0)));
        FormOperation recent = mock(FormOperation.class);
        when(recent.output()).thenReturn(Map.of("value", ValueType.DECIMAL, "taken", ValueType.DATE, "name", ValueType.TEXT));
        when(operations.find("fake.recent@1")).thenReturn(Optional.of(recent));
    }

    private static OpenedForm opened(FormPlan plan, StoredRecord record, String token, Map<String, String> links, OpenedForm.OfferedDraft draft, String language) {
        var values = new LinkedHashMap<String, Object>();
        values.put("fake.weight", new BigDecimal("70.50"));
        values.put("fake.birthDate", LocalDate.of(1980, 2, 29));
        values.put("fake.name", "FAKE-Patient");
        var results = Map.of("recent", new OperationResult(OperationResult.State.OK, List.of(Map.of("value", new BigDecimal("1E+3"), "taken", LocalDate.of(2026, 1, 2))), null));
        return new OpenedForm(plan, "visit", "second", WebFixture.PATIENT, record, Map.of("note", Answer.BLANK), Map.of("note", "second"),
                List.of(new OpenedForm.Outdated("size", null), new OpenedForm.Outdated("itemName", "2")), Set.of("size"), token, token == null ? "reading" : null, values, results, Set.of("task", "bill", "measure"), Map.of("reason", "a+b"), links,
                List.of(new OpenedForm.ChartChange("note", "Note", "old", "new", Answer.of("new code"))), List.of(new OpenedForm.Notice("info", "FAKE notice")), draft,
                LocalDate.of(2026, 1, 31), WebFixture.NOW, WebFixture.ZONE, language);
    }

    @Test
    void shouldOfferTheApprovedCorrection_onlyOnTheSavedOriginal() {
        var catalog = mock(FormCatalog.class);
        var assembler = new FormPageAssembler(facts, operations, catalog);
        var fixed = WebFixture.plan(plan.id(), "cd".repeat(32), null, Map.of());
        when(catalog.printCorrection(plan.manifest())).thenReturn(Optional.of(fixed));
        var record = WebFixture.record(plan, Answers.EMPTY);

        var data = assembler.data(opened(plan, record, null, Map.of(), null, "en"), "", "edit");
        assertThat(data.at("/printCorrection/manifest").asText()).isEqualTo(fixed.manifest());
        assertThat(data.at("/printCorrection/release").asText()).isEqualTo(fixed.release());
        assertThat(assembler.data(opened(plan, null, "tok", Map.of(), null, "en"), "", "edit").has("printCorrection")).isFalse();
        assertThat(assembler.data(opened(fixed, record, null, Map.of(), null, "en"), "", "edit").has("printCorrection")).isFalse();
    }

    @Test
    void shouldWriteTheDocumentedPageData_forANewRecord() {
        ObjectNode data = pages.data(opened(plan, null, "tok", Map.of("chart", "/casemgmt/forward?x=1"), null, "en"), "/carlos", "edit");

        assertThat(data.get("form")).isEqualTo(WebFixture.json("{'id':'fake-visit','edition':'2026','release':'1.2.0','title':'FAKE visit','language':'en','manifest':'"
                + WebFixture.MANIFEST + "','entry':'visit'}"));
        assertThat(data.get("record")).isEqualTo(WebFixture.json("{'id':null,'isNew':true,'isReadOnly':false,'isLatest':true,'created':null,'edited':null,'author':null,"
                + "'origin':'carlos','complete':null,'page':'second','firstRelease':'1.2.0'}"));
        assertThat(data.get("editor")).isEqualTo(WebFixture.json("{'token':'tok','readingToken':null}"));
        assertThat(data.get("urls")).isEqualTo(WebFixture.json("{'save':'/carlos/form/nativeSave?form=fake-visit&demographic_no=12',"
                + "'draft':'/carlos/form/nativeDraft?form=fake-visit&demographic_no=12','invoke':'/carlos/form/nativeInvoke?form=fake-visit&demographic_no=12',"
                + "'window':'/carlos/form/nativeWindow?form=fake-visit&demographic_no=12',"
                + "'report':'/carlos/form/nativeReport?form=fake-visit&demographic_no=12','asset':'/carlos/form/nativeAsset?manifest=" + WebFixture.MANIFEST + "&path=',"
                + "'history':'/carlos/form/nativeHistory?form=fake-visit&demographic_no=12','form':'/carlos/form/native?form=fake-visit&demographic_no=12',"
                + "'latest':'/carlos/form/native?form=fake-visit&demographic_no=12&formId=latest','export':null}"));
        assertThat(data.get("questions").get("size")).isEqualTo(WebFixture.json("{'type':'choice','text':'FAKE size','page':'first','group':null,"
                + "'options':[{'code':'s','display':'Small'},{'code':'l','display':'Large'}],'required':true,'readOnly':false,'maxLength':null}"));
        assertThat(data.get("questions").get("itemName").get("group").textValue()).isEqualTo("items");
        assertThat(data.get("questions").properties()).extracting(Map.Entry::getKey)
                .containsExactly("note", "seen", "visitDate", "score", "size", "itemName", "itemScore", "closing");
        assertThat(data.get("groups")).isEqualTo(WebFixture.json("{'items':{'text':'FAKE items','page':'second','items':['itemName','itemScore'],'min':0,'max':5}}"));
        assertThat(data.get("answers")).isEqualTo(WebFixture.json("{'values':{},'rows':{}}"));
        assertThat(data.get("initial")).isEqualTo(WebFixture.json("{'note':['BLANK','']}"));
        assertThat(data.get("facts")).isEqualTo(WebFixture.json("{'fake.weight':'70.50','fake.birthDate':'1980-02-29','fake.name':'FAKE-Patient'}"));
        assertThat(data.get("results")).isEqualTo(WebFixture.json("{'recent':{'state':'ok','rows':[{'value':'1000','taken':'2026-01-02'}],'message':null}}"));
        assertThat(data.get("types")).isEqualTo(WebFixture.json("{'facts':{'fake.weight':'decimal','fake.birthDate':'date'},"
                + "'results':{'recent':{'value':'decimal','taken':'date'}},'parameters':{'weeks':'decimal'}}"));
        assertThat(data.get("links")).isEqualTo(WebFixture.json("{'chart':{'url':'/carlos/casemgmt/forward?x=1','width':800,'height':600}}"));
        assertThat(data.get("denied")).isEqualTo(WebFixture.json("['bill','measure','task']"));
        assertThat(data.get("reports")).isEqualTo(WebFixture.json("{'sheet':{'title':{'text':'printTitle'},'shows':'current',"
                + "'selections':[{'id':'all','label':'All','when':{'isNew':true}},{'id':'one','label':{'text':'printOne'}}]}}"));
        assertThat(data.get("chartRefresh")).isEqualTo(WebFixture.json("[{'item':'note','label':'Note','stored':'old','chart':'new','answer':['VALUE','new code']}]"));
        assertThat(data.get("undisplayed")).isEqualTo(WebFixture.json("[]"));
        assertThat(data.get("notices")).isEqualTo(WebFixture.json("[{'severity':'info','text':'FAKE notice','url':null}]"));
        assertThat(data.get("draft").isNull()).isTrue();
        assertThat(data.get("clinic")).isEqualTo(WebFixture.json("{'today':'2026-01-31','now':'2026-01-31T14:30:00Z','timeZone':'America/Toronto'}"));
        assertThat(data.get("chart")).isEqualTo(WebFixture.json("{'demographicNo':'12'}"));
        assertThat(data.get("contract").intValue()).isEqualTo(1);
        assertThat(data.get("view").textValue()).isEqualTo("edit");
    }

    @Test
    void shouldShowASavedRecord_withItsOwnNumberAndEveryKeptValue() {
        var answers = new Answers(Map.of("note", Answer.of("FAKE")), Map.of("items", List.of(new Answers.Row("7", Map.of("itemName", Answer.NULL)))));
        var record = WebFixture.record(new RecordRef("fakeSource", 41), answers, List.of(new StoredRecord.Undisplayed("old_column", null, "kept"),
                new StoredRecord.Undisplayed("old_day", "Day", "2020-02-31", true, KeptGroup.DETAILS)), null);
        var draft = new OpenedForm.OfferedDraft(new AnswerPatch(Map.of("note", Answer.NULL), Map.of()), LocalDateTime.of(2026, 1, 30, 9, 5), "second", "FAKE older");

        ObjectNode data = pages.data(opened(plan, record, "tok", Map.of(), draft, "en"), "", "history");

        assertThat(data.get("record")).isEqualTo(WebFixture.json("{'id':'41','isNew':false,'isReadOnly':false,'isLatest':true,'created':'2026-01-30T09:05:00',"
                + "'edited':'2026-01-31T10:15:07','author':'101','origin':'carlos','complete':null,'page':'second','firstRelease':'1.0.0'}"));
        assertThat(data.get("answers")).isEqualTo(WebFixture.json("{'values':{'note':['VALUE','FAKE']},'rows':{'items':[{'key':'7','values':{'itemName':['NULL',null]}}]}}"));
        // A value without words of its own has the name of its column, as on the paper: "1" alone says nothing.
        assertThat(data.get("undisplayed")).isEqualTo(WebFixture.json("[{'label':'old_column','text':'kept','group':'answers'},"
                + "{'label':'Day','text':'2020-02-31 (no valid date)','group':'details'}]"));
        assertThat(data.get("urls").get("form").textValue()).isEqualTo("/form/native?form=fake-visit&source=fakeSource&demographic_no=12&formId=41");
        assertThat(data.get("urls").get("export").textValue()).isEqualTo("/form/nativeExport?form=fake-visit&source=fakeSource&demographic_no=12&formId=41");
        assertThat(data.get("urls").get("latest").textValue()).isEqualTo("/form/native?form=fake-visit&demographic_no=12&formId=latest");
        assertThat(data.get("draft")).isEqualTo(WebFixture.json("{'set':{'note':null},'rows':{},'saved':'2026-01-30T09:05:00','page':'second','isOlder':true,'notice':'FAKE older'}"));
        // It stands and goes with the offer, so it is not one of the general notices as well.
        assertThat(data.get("notices")).extracting(notice -> notice.get("text").textValue()).doesNotContain("FAKE older");
    }

    @Test
    void shouldKeepTheSource_whenTheSelectedReaderNumbersTheRecordItself() {
        FormPlan mapped = WebFixture.plan("fake-visit", WebFixture.MANIFEST, "fakeSource", Map.of());
        var record = WebFixture.record(new RecordRef("fakeSource", 41), Answers.EMPTY, List.of(), true);

        assertThat(FormPageAssembler.urls(mapped, record, 12, "").get("form").textValue()).isEqualTo("/form/native?form=fake-visit&source=fakeSource&demographic_no=12&formId=41");
    }

    @Test
    void shouldBeReadOnly_whenThereIsNoEditorToken() {
        JsonNode saved = pages.data(opened(plan, WebFixture.record(plan, Answers.EMPTY), null, Map.of(), null, "en"), "", "edit");
        JsonNode fresh = pages.data(opened(plan, null, null, Map.of(), null, "en"), "", "edit");

        assertThat(saved.get("record").get("isReadOnly").booleanValue()).isTrue();
        assertThat(fresh.get("record").get("isReadOnly").booleanValue()).isTrue();
        assertThat(saved.get("editor").get("token").isNull()).isTrue();
        assertThat(saved.get("editor").get("readingToken").textValue()).isEqualTo("reading");
    }

    @Test
    void shouldKeepAnyTextInsideTheScriptElement_andUnchangedForTheReader() throws Exception {
        var answers = new Answers(Map.of("note", Answer.of(ALL_HOSTILE)), Map.of("items", List.of(new Answers.Row("1", Map.of("itemName", Answer.of(ALL_HOSTILE))))));
        var record = WebFixture.record(new RecordRef("fake-visit", 41), answers, List.of(new StoredRecord.Undisplayed("c", ALL_HOSTILE, ALL_HOSTILE)), true);
        var page = new OpenedForm(plan, ALL_HOSTILE, null, 12, record, Map.of(), Map.of(), List.of(), Set.of(), "t", null, Map.of("fake.name", ALL_HOSTILE), Map.of(), Set.of(), Map.of("reason", ALL_HOSTILE), Map.of(),
                List.of(new OpenedForm.ChartChange("note", ALL_HOSTILE, ALL_HOSTILE, ALL_HOSTILE, Answer.of(ALL_HOSTILE))), List.of(new OpenedForm.Notice("info", ALL_HOSTILE)), null,
                LocalDate.of(2026, 1, 31), WebFixture.NOW, WebFixture.ZONE, "en");

        String script = pages.page(page, "/carlos", "edit").json();

        assertThat(script).doesNotContain("<", ">", "&", "\u2028", "\u2029");
        JsonNode read = WebFixture.JSON.readTree(script);
        assertThat(read.get("answers").get("values").get("note").get(1).textValue()).isEqualTo(ALL_HOSTILE);
        assertThat(read.get("answers").get("rows").get("items").get(0).get("values").get("itemName").get(1).textValue()).isEqualTo(ALL_HOSTILE);
        assertThat(read.get("undisplayed").get(0).get("label").textValue()).isEqualTo(ALL_HOSTILE);
        assertThat(read.get("facts").get("fake.name").textValue()).isEqualTo(ALL_HOSTILE);
        assertThat(read.get("notices").get(0).get("text").textValue()).isEqualTo(ALL_HOSTILE);
    }

    @Test
    void shouldEscapeNamesAsWellAsTexts_inTheScript() throws Exception {
        String script = FormPageAssembler.script(WebFixture.JSON.createObjectNode().put(ALL_HOSTILE, 1));

        assertThat(script).doesNotContain("<", ">", "&", "\u2028", "\u2029");
        assertThat(WebFixture.JSON.readTree(script).has(ALL_HOSTILE)).isTrue();
    }

    /** UTF-8 has no bytes for half of a surrogate pair. An offered draft can have one, and the page has to name its question. */
    @Test
    void shouldKeepHalfACharacter_inTheScript() throws Exception {
        String text = "\u0000 \ud83e FAKE \ude7a\ud83e \ud83e\ude7a";

        String script = FormPageAssembler.script(WebFixture.JSON.createObjectNode().put("note", text));

        assertThat(WebFixture.JSON.readTree(new String(script.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8)).get("note").textValue()).isEqualTo(text);
    }

    /** Page 1 stays open for typing while another page of the same record is shown beside it. The two windows have to be told apart. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "2026-01-31T10:15:07|This window only shows the record as it was saved on 2026-01-31 10:15. Nothing can be changed here.",
            "2009-05-04T00:00:00|This window only shows the record as it was saved on 2009-05-04. Nothing can be changed here.",
            "null|This window only shows the saved record. Nothing can be changed here."})
    void shouldSayWhichSaveIsShown_inAWindowOnlyForReading(LocalDateTime edited, String sentence) {
        StoredRecord record = savedAt(edited);

        assertThat(pages.data(opened(plan, record, null, Map.of(), null, "en"), "/carlos", "history").get("notices")).isEqualTo(WebFixture.JSON.createArrayNode()
                .add(WebFixture.JSON.createObjectNode().put("severity", "info").put("text", sentence).putNull("url"))
                .add(WebFixture.json("{'severity':'info','text':'FAKE notice','url':null}")));
        for (String view : List.of("edit", "print")) {
            assertThat(pages.data(opened(plan, record, null, Map.of(), null, "en"), "/carlos", view).get("notices")).hasSize(1);
        }
    }

    /** The earlier program wrote the first revision, and the open one was written here. */
    @Test
    void shouldNameTheOriginOfTheRecord_whenTheOpenRevisionWasWrittenHere() {
        StoredRecord first = WebFixture.record(WebFixture.plan(), new Answers(Map.of(), Map.of()));
        var edited = new StoredRecord(first.ref(), first.demographicNo(), first.author(), first.created(), first.edited(), first.manifest(), "oscar19", first.answers(),
                first.undisplayed(), first.fingerprint(), true, false, null, new StoredRecord.Beginning(null, null), null, Set.of(), "carlos");

        JsonNode record = pages.data(opened(plan, edited, "tok", Map.of(), null, "en"), "", "edit").get("record");

        assertThat(record.get("origin").textValue()).isEqualTo("oscar19");
        assertThat(record.get("firstRelease").isNull()).isTrue();
    }

    /** Without an answer it would look like a question that nobody has answered. */
    @Test
    void shouldNameAQuestion_whoseStoredTextIsDamaged() {
        StoredRecord first = WebFixture.record(WebFixture.plan(), new Answers(Map.of(), Map.of()));
        var damaged = new StoredRecord(first.ref(), first.demographicNo(), first.author(), first.created(), first.edited(), first.manifest(), "carlos", first.answers(),
                List.of(new StoredRecord.Undisplayed("fake_list", "FAKE list", "[\"one")), first.fingerprint(), true, true, null, first.beginning(), null, Set.of("second", "first"));

        ObjectNode data = pages.data(opened(plan, damaged, null, Map.of(), null, "en"), "", "edit");

        assertThat(data.get("unreadable")).isEqualTo(WebFixture.json("['first','second']"));
        assertThat(data.get("undisplayed")).isEqualTo(WebFixture.json("[{'label':'FAKE list','text':'[\\\"one','group':'answers'}]"));
        assertThat(pages.data(opened(plan, null, "t", Map.of(), null, "en"), "", "edit").get("unreadable")).isEmpty();
    }

    /** The page shows it beside the date, in the order of the names, so that the same record always makes the same page. */
    @Test
    void shouldGiveTheStoredText_ofEveryDateWithOneDigit() {
        StoredRecord first = WebFixture.record(WebFixture.plan(), new Answers(Map.of(), Map.of()));
        var record = new StoredRecord(first.ref(), first.demographicNo(), first.author(), first.created(), first.edited(), first.manifest(), "oscar19", first.answers(), List.of(), first.fingerprint(),
                true, false, null, first.beginning(), null, Set.of(), "oscar19", Map.of("second", "2026/6/01", "first", "1/6/2026"));

        ObjectNode data = pages.data(opened(plan, record, "t", Map.of(), null, "en"), "", "edit");

        assertThat(data.get("storedTexts")).hasToString("{\"first\":\"1/6/2026\",\"second\":\"2026/6/01\"}");
        assertThat(pages.data(opened(plan, first, "t", Map.of(), null, "en"), "", "edit").get("storedTexts")).isEqualTo(WebFixture.json("{}"));
        assertThat(pages.data(opened(plan, null, "t", Map.of(), null, "en"), "", "edit").get("storedTexts")).isEqualTo(WebFixture.json("{}"));
    }

    private static StoredRecord savedAt(LocalDateTime edited) {
        StoredRecord record = WebFixture.record(WebFixture.plan(), new Answers(Map.of(), Map.of()));
        return new StoredRecord(record.ref(), record.demographicNo(), record.author(), record.created(), edited, record.manifest(), record.origin(), record.answers(),
                record.undisplayed(), record.fingerprint(), record.latest(), record.readOnly(), record.complete(), record.beginning());
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "//evil.example/x", "/\\evil.example", "data:text/html,x", "ftp://example.org/", "", "chart", " https://example.org"})
    void shouldLeaveALinkOut_thatIsNotAnAddressOfCarlosOrTheSite(String url) {
        JsonNode links = pages.data(opened(plan, null, "t", Map.of("site", url), null, "en"), "/carlos", "edit").get("links");

        assertThat(links.isEmpty()).isTrue();
    }

    @Test
    void shouldGiveAFileOfThePackage_itsAddressInThisRelease() {
        FormPlan guided = WebFixture.withLink(plan, "notes", new Behaviour.Link("asset", Map.of(), "assets/notes a&b.pdf", 0, 0));

        JsonNode links = pages.data(opened(guided, null, "t", Map.of("site", "https://example.org/a"), null, "en"), "/carlos", "edit").get("links");

        assertThat(links).isEqualTo(WebFixture.json("{'site':{'url':'https://example.org/a'},"
                + "'notes':{'url':'/carlos/form/nativeAsset?manifest=" + plan.manifest() + "&path=assets%2Fnotes%20a%26b.pdf'}}"));
    }

    @Test
    void shouldKeepThePublishedReference_ofTheSite() {
        JsonNode links = pages.data(opened(plan, null, "t", Map.of("site", "https://example.org/a?b=1"), null, "en"), "/carlos", "edit").get("links");

        assertThat(links).isEqualTo(WebFixture.json("{'site':{'url':'https://example.org/a?b=1'}}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DENIED", "FAILED"})
    void shouldNotShowRows_ofAnOperationThatDidNotFinish(String state) {
        ObjectNode result = FormPageAssembler.result(WebFixture.result(OperationResult.State.valueOf(state), "FAKE message"));

        assertThat(result.get("rows")).isEmpty();
        assertThat(result.get("message").textValue()).isEqualTo("FAKE message");
        assertThat(result.get("state").textValue()).isEqualTo(state.toLowerCase(java.util.Locale.ROOT));
    }

    @Test
    void shouldFail_whenAnOperationReturnsAValueWithoutAWireForm() {
        var result = OperationResult.ok(List.of(Map.of("value", 1.5d)));

        assertThatThrownBy(() -> FormPageAssembler.result(result)).isInstanceOf(IllegalStateException.class).hasMessageContaining("Double");
    }

    @Test
    void shouldUseTheLanguageOfThePage_withoutReplacingTheWordingOfTheEngine() throws Exception {
        FormPage page = pages.page(opened(plan, null, "t", Map.of(), null, "fr"), "", "edit");
        JsonNode messages = WebFixture.JSON.readTree(page.json()).get("messages");
        var french = new Properties();
        try (var file = getClass().getResourceAsStream("/oscarResources_fr.properties")) {
            french.load(file);
        }

        assertThat(page.title()).isEqualTo("Visite FAKE");
        assertThat(page.language()).isEqualTo("fr");
        assertThat(page.noScript()).isEqualTo(french.getProperty("form.engine.page.noscript"));
        assertThat(messages.get("printTitle").textValue()).isEqualTo("Imprimer");
        assertThat(messages.get("form.engine.page.history").textValue()).isEqualTo(french.getProperty("form.engine.page.history")).isNotEqualTo("FAKE own wording");
        assertThat(messages.get("form.engine.page.forms").textValue()).isEqualTo(french.getProperty("form.engine.page.forms"));
    }

    @Test
    void shouldFallBackToEnglish_forALanguageThatCarlosDoesNotHave() throws Exception {
        FormPage page = pages.page(opened(plan, null, "t", Map.of(), null, "de"), "", "edit");

        assertThat(page.title()).isEqualTo("FAKE visit form");
        assertThat(WebFixture.JSON.readTree(page.json()).get("messages").get("printTitle").textValue()).isEqualTo("Print");
    }

    @Test
    void shouldNotShowThePatient_whenAPageIsLogged() {
        assertThat(pages.page(opened(plan, null, "t", Map.of(), null, "en"), "", "edit")).hasToString("FormPage[FAKE visit]");
    }

    @Test
    void shouldResolveNoticeUrlsWithContext_andDropUnsafeOnes() {
        var page = new OpenedForm(plan, "visit", "second", WebFixture.PATIENT, null, Map.of(), Map.of(), List.of(), Set.of(), "tok", null, Map.of(), Map.of(),
                Set.of(), Map.of(), Map.of(), List.of(),
                List.of(new OpenedForm.Notice("warning", "FAKE newer", "/form/native?form=fake-visit&formId=77"),
                        new OpenedForm.Notice("warning", "FAKE bad", "//evil.example/x"),
                        new OpenedForm.Notice("info", "FAKE plain")),
                null, LocalDate.of(2026, 1, 31), WebFixture.NOW, WebFixture.ZONE, "en");

        JsonNode notices = pages.data(page, "/carlos", "edit").get("notices");

        assertThat(notices).isEqualTo(WebFixture.json("["
                + "{'severity':'warning','text':'FAKE newer','url':'/carlos/form/native?form=fake-visit&formId=77'},"
                + "{'severity':'warning','text':'FAKE bad','url':null},"
                + "{'severity':'info','text':'FAKE plain','url':null}]"));
    }
}
