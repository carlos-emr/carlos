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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.one;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.report.PrintedPdf;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.web.FormPageAssembler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.web.util.UriComponentsBuilder;

/** Which record opens, what is said when a newer one exists, and what a page may do that only shows a record. */
@Tag("unit")
class RecordChoiceUnitTest {
    private static final String FORM = "fake-choice";
    private static final String TEMPLATE = """
            {"id": "fake-choice", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}, {"id": "edition", "type": "string", "text": "FAKE edition"}]}],
             "registration": {"capture": "CAPTURE", "entries": [{"id": "one"}, {"id": "two"}],
                "parameters": {"seen": {"type": "boolean"}, "since": {"type": "date"}, "count": {"type": "integer"}, "kind": {"type": "text", "maxLength": 8}}},
             "behaviour": {
               "operations": {"rate": {"operation": "fake.rate@1", "load": "demand"}, "tell": {"operation": "fake.tell@1", "load": "demand", "input": {}}},
               "lifecycle": {"autosave": {"mode": "draft"}}}}
            """;
    /** The old program saved its records in a table of its own. The form goes on with it. */
    private static final String TABLE = """
            , "storage": {"backend": "mapped", "source": "fakeChoices", "record": {"id": "ID", "patient": "demographic_no"}, "fields": {FIELDS}}}
            """;
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    private static String inTheOldTable(String form, String... questions) {
        String fields = Stream.of(questions).map(name -> "\"%1$s\": {\"column\": \"%1$s\"}".formatted(name)).collect(Collectors.joining(", "));
        return form.strip().replaceFirst("}$", "") + TABLE.replace("FIELDS", fields);
    }

    private void install(String capture) {
        plan = site.install(TEMPLATE.replace("CAPTURE", capture));
    }

    @BeforeEach
    void prepare() {
        site.reads("fake.rate@1", (_, _) -> one("value", new BigDecimal("2")), Map.of()).gives(Map.of("value", ValueType.DECIMAL));
        site.writes("fake.tell@1", Map.of());
        install("snapshot");
    }

    private static FormRefusal refusal(org.assertj.core.api.ThrowableAssert.ThrowingCallable request) {
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, request);
        assertThat(refusal).as("refusal").isNotNull();
        return refusal;
    }

    private static List<String> texts(OpenedForm opened) {
        return opened.notices().stream().map(Notice::text).toList();
    }

    // The newest record or a new one

    @ParameterizedTest
    @CsvSource({"snapshot", "longitudinal"})
    void shouldOpenTheNewestRecordOrANewOne_forALinkToTheForm(String capture) throws FormRefusal {
        install(capture);
        assertThat(site.open(FORM, "latestOrNew").record()).isNull();
        assertThat(refusal(() -> site.open(FORM, "latest")).code()).isEqualTo(Code.NOT_FOUND);

        site.existing(plan, values("note", "FAKE one"), Map.of());
        site.existing(plan, values("note", "FAKE two"), Map.of());

        assertThat(site.open(FORM, "latestOrNew").record().ref().id()).isEqualTo(2);
        assertThat(site.open(FORM, "latest").record().ref().id()).isEqualTo(2);
        assertThat(site.open(FORM, "new").record()).isNull();
    }

    /** A record of the same patient under another chart number. */
    private void merged(String edited) {
        site.forms.merged.put(FakeClinic.PATIENT, List.of(FakeClinic.OTHER_PATIENT));
        site.forms.engine.put(FakeClinic.OTHER_PATIENT, List.of(new RecordSummary(new RecordRef(FORM, 77), FORM, LocalDateTime.parse(edited), LocalDateTime.parse(edited),
                "101", plan.manifest(), "carlos", true, false)));
    }

    @Test
    void shouldOpenTheRecordOfThisChart_andNameTheNewerOneOfAMergedChart() throws FormRefusal {
        install("longitudinal");
        site.existing(plan, values("note", "FAKE own"), Map.of());
        merged("2026-03-12T09:00:00");

        OpenedForm opened = site.open(FORM, null);

        assertThat(opened.record().answers().values()).containsEntry("note", Answer.of("FAKE own"));
        assertThat(opened.notices()).singleElement().satisfies(notice -> {
            assertThat(notice.text()).isEqualTo("A newer record of this form from 2026-03-12 is in a chart that was merged with this one. It is not contained in this record.");
            assertThat(notice.url()).contains("77");
        });
        // An older one there needs no notice.
        merged("2020-01-01T09:00:00");
        assertThat(texts(site.open(FORM, null))).isEmpty();
    }

    @Test
    void shouldSaveTheRecordOfThisChart_besideANewerOneOfAMergedChart() throws FormRefusal {
        site.existing(plan, values("note", "FAKE own"), Map.of());
        merged("2026-03-12T09:00:00");
        assertThat(site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE next")).record().demographicNo()).isEqualTo(FakeClinic.PATIENT);
    }

    @Test
    void shouldExplain_whenOnlyAMergedChartHasTheRecord() throws FormRefusal {
        merged("2026-03-12T09:00:00");
        FormRefusal refusal = refusal(() -> site.open(FORM, "latest"));
        assertThat(refusal.code()).isEqualTo(Code.NOT_FOUND);
        assertThat(refusal.getMessage()).contains("merged with this one");

        OpenedForm fresh = site.open(FORM, "latestOrNew");
        assertThat(fresh.record()).isNull();
        assertThat(fresh.notices()).singleElement().satisfies(notice -> assertThat(notice.url()).contains("77"));
    }

    // An older revision

    @Test
    void shouldOnlyShowAnOlderRevision_withALinkToTheNewest() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));

        OpenedForm old = site.open(FORM, "1");

        assertThat(old.token()).isNull();
        assertThat(old.record().answers().values()).containsEntry("note", Answer.of("FAKE one"));
        assertThat(old.notices()).singleElement().satisfies(notice -> {
            assertThat(notice.text()).isEqualTo("This is an earlier version of the record and can only be read. The newest version is from 2026-03-10 by FAKE Dr 101.");
            assertThat(notice.url()).isNotBlank();
        });
        assertThat(site.open(FORM, "2").token()).isNotNull();
    }

    /** Records of the previous forms may name nobody, or an account that is gone. */
    @Test
    void shouldSayThatThePersonIsNotKnown_whenTheNewestVersionNamesNobody() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        when(site.providers.getProviderName(anyString())).thenReturn("");

        assertThat(texts(site.open(FORM, "1"))).containsExactly("This is an earlier version of the record and can only be read. The newest version is from 2026-03-10 by an unknown person.");

        var newest = new RecordLoader.Newer(new RecordRef(FORM, 2), LocalDate.of(2026, 3, 10), null, null);
        var words = Map.of("en", "by an unknown person", "fr", "par une personne inconnue", "es", "por una persona desconocida", "pl", "autor: nieznany", "pt-BR", "por uma pessoa desconhecida");
        words.forEach((language, expected) -> assertThat(List.of("notice.older", "notice.newer", "rule.newer"))
                .allSatisfy(key -> assertThat(newest.sentence(new MessageComposer(), language, key)).contains("2026-03-10", expected)));
    }

    // Numbers of records

    /** The form has its own numbers although its first records continue those of another source. */
    @Test
    void shouldFindARecordByItsNumber_whenTheFormContinuesASource() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "storage": {"backend": "continued", "source": "fakeEarlier", "record": {"id": "ID", "patient": "demographic_no"}, "fields": {"note": {"column": "note"}}}}
                """);
        SaveOutcome saved = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE"));
        assertThat(site.open(FORM, Integer.toString(saved.record().ref().id())).record().answers()).isEqualTo(saved.record().answers());
        assertThat(site.open(FORM, "latest").record()).isNotNull();
    }

    private void installAlternateReader() {
        FormPlan earlier = site.compile("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "old", "type": "text", "text": "FAKE old question"}]}],
                 "reports": {"reports": {"print": {"sheets": [{"id": "a", "marks": [
                     {"kind": "text", "value": {"item": "old"}, "x": 50, "y": 700}]}]}}},
                 "storage": {"backend": "mapped", "source": "fakeEarlier", "record": {"id": "ID", "patient": "demographic_no"}, "fields": {"old": {"column": "old"}}}}
                """);
        plan = site.install(EditorAccessUnitTest.with(plan, earlier, "unknown"));
        site.forms.granted.put(plan.manifest(), Set.of("fakeEarlier"));
        site.forms.describe("fakeEarlier");
    }

    /** One form shows the records of two sources, each with the questions that belong to it. */
    @Test
    void shouldReadARecord_withThePresentationOfItsSource() throws FormRefusal {
        installAlternateReader();
        site.forms.row("fakeEarlier", 5, "2020-01-02");
        site.inSource("fakeEarlier", 5, values("old", "FAKE"));

        OpenedForm opened = site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.PATIENT, "5", "fakeEarlier", null, null, null, Map.of(), false));

        assertThat(opened.plan().questions()).containsOnlyKeys("old");
        assertThat(opened.record().answers().values()).containsEntry("old", Answer.of("FAKE"));
    }

    /** A stored marker tells which questions an old record was asked. Without one, or with another one, the present questions stand. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"2,old", "' ',note", "p1,note", "none,note"})
    void shouldChooseTheQuestions_byWhatTheRecordSays(String marker, String question) throws FormRefusal {
        FormPlan earlier = site.compile(inTheOldTable("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "old", "type": "text", "text": "FAKE old question"}, {"id": "marker", "type": "string", "text": "FAKE marker"}]}]}
                """, "old", "marker"));
        plan = site.compile(inTheOldTable("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}, {"id": "marker", "type": "string", "text": "FAKE marker"}]}],
                 "behaviour": {"derived": {"numbered": {"type": "boolean", "value": {"in": [{"item": "marker"}, ["1", "2", "3"]]}}}}}
                """, "note", "marker"));
        plan = site.install(EditorAccessUnitTest.with(plan, earlier, "oscar19", plan.behaviour().derived().get("numbered")));
        site.inSource("fakeChoices", 1, marker == null ? Map.of() : values("marker", marker));
        site.forms.row("fakeChoices", 1, "2020-01-02");

        assertThat(site.open(FORM, "1").plan().questions()).containsOnlyKeys(question, "marker");
        assertThat(site.open(FORM, "new").plan().questions()).containsOnlyKeys("note", "marker");
    }

    // The page of the last save

    @Test
    void shouldOpenOnThePageOfTheLastSave_unlessTheAddressNamesOne() throws FormRefusal {
        site.install("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}, {"items": [{"id": "edition", "type": "string", "text": "FAKE edition"}]}],
                 "registration": {"entries": [{"id": "one"}, {"id": "last", "page": "page-1"}]}}
                """);
        site.save(edit(site.open(FORM, "new").token()).set("edition", "FAKE").page("page-2"));

        assertThat(site.open(FORM, "1").page()).isEqualTo("page-2");
        assertThat(site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.PATIENT, "1", null, "last", null, null, Map.of(), false)).page()).isEqualTo("page-1");
        assertThat(site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.PATIENT, "1", null, "last", "page-2", null, Map.of(), false)).page())
                .isEqualTo("page-2");
        assertThat(site.refused(edit(site.open(FORM, "1").token()).set("note", "FAKE").page("page-9")).code()).isEqualTo(Code.INVALID);
    }

    // A stored text that is damaged

    /** The text itself stands with the other recorded values. An empty list would say that there are no medicines. */
    @Test
    void shouldSayThatAListCannotBeRead_onThePageAndOnPaper() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "drugs", "type": "group", "text": "FAKE drugs", "max": 5, "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}]},
                   {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "reports": {"reports": {"print": {}}}}
                """);
        site.damaged(plan, values("note", "FAKE"), Set.of("drug"));

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.token()).isNull();
        assertThat(opened.unavailable()).containsExactly("drug");
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, "print", null));
        assertThat(site.printed.getLast().remarks().values()).containsOnly("The stored text cannot be read. It is listed with the other recorded values.");
        // Under the name of the list, so that a condition of the paper does not take it for an empty one.
        assertThat(site.printed.getLast().unavailable()).isEqualTo(Map.of(ReportRequest.stored("drugs"), "FAKE drugs: The stored text cannot be read. It is listed with the other recorded values."));
    }

    // The words of the program that a record comes from

    /** An edit makes a new revision here, and it is still a record of the earlier program, with its questions and words. */
    @Test
    void shouldKeepTheOldWords_afterARecordWasEdited() throws FormRefusal {
        FormPlan earlier = site.compile(inTheOldTable("{\"id\": \"fake-choice\", \"pages\": [{\"items\": [{\"id\": \"note\", \"type\": \"text\", \"text\": \"FAKE earlier note\"}]}]}", "note"));
        plan = site.compile(inTheOldTable(TEMPLATE.replace("CAPTURE", "snapshot"), "note", "edition"));
        plan = site.install(EditorAccessUnitTest.with(plan, earlier, "oscar19"));
        site.inSource("fakeChoices", 1, values("note", "FAKE"));
        site.forms.row("fakeChoices", 1, "2020-01-02");

        OpenedForm old = site.open(FORM, "1");
        assertThat(old.plan().questions()).containsOnlyKeys("note");
        site.save(edit(old.token()).set("note", "FAKE corrected"));

        OpenedForm edited = site.open(FORM, "2");
        assertThat(edited.plan().questions()).containsOnlyKeys("note");
        assertThat(FormContext.record(edited.plan(), edited.record(), false, null)).containsEntry("origin", "oscar19");
        assertThat(edited.record().revisionOrigin()).isEqualTo("carlos");
        assertThat(site.open(FORM, "1").plan().questions()).containsOnlyKeys("note");
        assertThat(site.open(FORM, "new").plan().questions()).containsKey("edition");
    }

    // A presentation with which nothing can be saved

    /** The record of an earlier program with a presentation of its own, which the page of today does not show. */
    private void earlierRecord() {
        FormPlan earlier = site.compile(inTheOldTable("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE earlier note"}]}], "reports": {"reports": {"print": {}}}}
                """, "note"));
        plan = site.compile(inTheOldTable(TEMPLATE.replace("CAPTURE", "snapshot"), "note", "edition"));
        plan = site.install(EditorAccessUnitTest.with(plan, earlier, "oscar19"));
        site.inSource("fakeChoices", 1, values("note", "FAKE"));
        site.forms.row("fakeChoices", 1, "2020-01-02");
    }

    /** Whoever corrected such a record would type for nothing, because every save would be refused. */
    @ParameterizedTest
    @EnumSource(value = StorageMismatch.Reason.class, names = "UNAVAILABLE", mode = EnumSource.Mode.EXCLUDE)
    void shouldOnlyShowARecord_whenItsPresentationCannotBeSaved(StorageMismatch.Reason reason) throws FormRefusal {
        earlierRecord();
        site.unwritable.put(plan.alternates().get("earlier"), new StorageMismatch(reason, "FAKE reason"));

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.token()).isNull();
        assertThat(texts(opened)).containsExactly("This record can only be read here. CARLOS cannot save changes to it, because the place where it is stored does not allow that."
                + " If it has to be corrected, please ask your administrator.");
        assertThat(opened.plan().questions()).containsOnlyKeys("note");
        assertThat(opened.record().answers().values()).containsEntry("note", Answer.of("FAKE"));
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, "print", null));
        assertThat(site.printed.getLast().answers().values()).containsEntry("note", Answer.of("FAKE"));
        // A new record has the questions of today, and the database takes it.
        OpenedForm fresh = site.open(FORM, "new");
        assertThat(texts(fresh)).isEmpty();
        int saved = site.save(edit(fresh.token()).set("edition", "FAKE new")).record().ref().id();
        assertThat(site.open(FORM, Integer.toString(saved)).token()).isNotNull();
    }

    @Test
    void shouldStayEditable_whenThePresentationOfARecordCanBeSaved() throws FormRefusal {
        earlierRecord();

        assertThat(site.open(FORM, "1").token()).isNotNull();
        assertThat(texts(site.open(FORM, "1"))).isEmpty();
    }

    /** As for the first presentation: it is not known what the database would do, and it may be over in a minute. */
    @Test
    void shouldRefuseARecord_whenItsPresentationCannotBeCompared() throws FormRefusal {
        earlierRecord();
        site.unwritable.put(plan.alternates().get("earlier"), new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "FAKE reason"));

        FormRefusal refusal = refusal(() -> site.open(FORM, "1"));

        assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(refusal).hasMessage("Saved records could not be read just now. There may be records that are not listed. Please try again, and tell your administrator if this continues.");
        assertThat(site.open(FORM, "new").token()).isNotNull();
    }

    // The entry of a saved record

    @Test
    void shouldNotInventAnEntry_ofASavedRecord() throws FormRefusal {
        assertThat(site.open(FORM, "new").entry()).isEqualTo("one");
        site.existing(plan, values("note", "FAKE"), Map.of());
        assertThat(site.open(FORM, "1").entry()).isNull();
        assertThat(site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.PATIENT, "1", null, "two", null, null, Map.of(), false)).entry())
                .isEqualTo("two");
    }

    @Test
    void shouldGiveEachParameterOneSpelling_forTheBrowser() throws FormRefusal {
        var sent = Map.of("seen", "1", "since", "2026-1-5", "count", "7", "kind", "FAKE");
        OpenedForm opened = site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.PATIENT, "new", null, null, null, null, sent, false));
        assertThat(opened.parameters()).isEqualTo(Map.of("seen", "true", "since", "2026-01-05", "count", "7", "kind", "FAKE"));
    }

    // Pages that only show a record

    @Test
    void shouldLetAReadingPageLookThingsUp_butNotWrite() throws FormRefusal {
        site.existing(plan, values("note", "FAKE"), Map.of());
        site.forms.grants.remove("_form:w");
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.token()).isNull();
        String token = opened.readingToken();
        site.forms.grants.add("_form:w");

        assertThat(site.lifecycle.invoke(site.user, site.session, token, "rate", Map.of(), null).result().rows()).hasSize(1);
        assertThat(refusal(() -> site.lifecycle.invoke(site.user, site.session, token, "tell", Map.of(), "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b11")).code()).isEqualTo(Code.DENIED);
        assertThat(site.refused(edit(token).set("note", "FAKE two")).code()).isEqualTo(Code.DENIED);
        assertThat(refusal(() -> site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values("note", "FAKE"), Map.of()))).code()).isEqualTo(Code.DENIED);
        assertThat(site.chart()).isEmpty();
        assertThat(site.drafts()).isEmpty();
    }

    @Test
    void shouldRefuseUnsavedReport_whenEditorIsReadOnly() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-choice", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "behaviour": {"operations": {"rate": {"operation": "fake.rate@1", "load": "demand"}}},
                 "reports": {"reports": {"print": {"shows": "current"}}}}
                """);
        site.existing(plan, values("note", "FAKE saved"), Map.of());
        site.forms.grants.remove("_form:w");
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.token()).isNull();
        String readingToken = opened.readingToken();
        assertThat(readingToken).isNotNull();
        site.forms.grants.add("_form:w");

        FormRefusal denied = refusal(() -> site.lifecycle.report(site.user, site.session,
                new ReportCommand(FORM, FakeClinic.PATIENT, null, null, readingToken, new AnswerPatch(values("note", "FAKE forged"), Map.of()), "print", null)));

        assertThat(denied.code()).isEqualTo(Code.DENIED);
        assertThat(site.printed).isEmpty();
    }

    // Open windows

    @Test
    void shouldCloseTheWindowsFirst_whosePagesWereLeft() throws FormRefusal {
        String morning = site.open(FORM, "new").token();
        for (int i = 0; i < 3 * Editors.WINDOWS; i++) site.lifecycle.window(site.user, site.session, site.open(FORM, "new").token(), false);

        assertThat(site.save(edit(morning).set("note", "FAKE typed in the morning")).record()).isNotNull();
    }

    @Test
    void shouldKeepAPage_thatTellsThatItIsOpen() throws FormRefusal {
        String morning = site.open(FORM, "new").token();
        String forgotten = site.open(FORM, "new").token();
        for (int i = 0; i < 2 * Editors.WINDOWS; i++) {
            site.open(FORM, "new");
            site.lifecycle.window(site.user, site.session, morning, true);
        }
        assertThat(site.save(edit(morning).set("note", "FAKE")).record()).isNotNull();
        assertThat(refusal(() -> site.lifecycle.window(site.user, site.session, forgotten, true)).getMessage()).contains("since it was last used");
    }

    @Test
    void shouldStillSave_whenAPageThatWasLeftComesBack() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        site.lifecycle.window(site.user, site.session, token, false);
        SaveOutcome saved = site.save(edit(token).set("note", "FAKE"));
        for (int i = 0; i < Editors.WINDOWS - 1; i++) site.open(FORM, "new");
        assertThat(site.save(edit(saved.token()).set("note", "FAKE two")).record()).isNotNull();
    }

    // Releases

    @Test
    void shouldFinishASave_whenTheCatalogueWasUpdatedMeanwhile() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        FormPlan next = site.install(TEMPLATE.replace("CAPTURE", "snapshot").replace("FAKE edition", "FAKE next edition"));
        assertThat(next.manifest()).isNotEqualTo(plan.manifest());

        SaveOutcome saved = site.save(edit(token).set("note", "FAKE"));

        assertThat(saved.record().manifest()).isEqualTo(plan.manifest());
        assertThat(site.save(edit(saved.token()).set("note", "FAKE two")).record().manifest()).isEqualTo(plan.manifest());
    }

    @Test
    void shouldPreserveRecordSource_whenAlternateAndPrimaryShareAnId() throws Exception {
        installAlternateReader();
        int id = site.existing(plan, values("note", "primary"), Map.of()).id();
        site.forms.row("fakeEarlier", id, "2020-01-02");
        site.inSource("fakeEarlier", id, values("old", "alternate"));
        String number = Integer.toString(id);
        OpenedForm opened = site.lifecycle.open(site.user, site.session,
                new OpenRequest(FORM, FakeClinic.PATIENT, number, "fakeEarlier", null, null, null, Map.of(), true));
        var assembler = new FormPageAssembler(DeclaredOperations.facts(), site.catalogue());
        var urls = new ObjectMapper().readTree(assembler.page(opened, "/carlos", "history").json()).get("urls");
        var report = UriComponentsBuilder.fromUriString(urls.get("report").asText()).build().getQueryParams();
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, number,
                report.getFirst("source"), null, null, "print", null));
        var renderer = new PdfReportRenderer(HtmlPdfTestServices.newService());
        assertThat(PrintedPdf.pages(renderer.render(site.printed.getLast()))).singleElement().asString()
                .contains("alternate").doesNotContain("primary");

        var export = UriComponentsBuilder.fromUriString(urls.get("export").asText()).build().getQueryParams();
        var exported = site.lifecycle.export(site.user, FORM, FakeClinic.PATIENT, Integer.parseInt(export.getFirst("formId")), export.getFirst("source"));
        assertThat(exported.record().ref()).isEqualTo(opened.record().ref());
        assertThat(exported.record().answers().values()).isEqualTo(values("old", "alternate"));
        assertThat(urls.get("form").asText()).contains("&source=fakeEarlier&");
    }
}
