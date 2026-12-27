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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Answers that nobody can type and that a button takes from a directory, such as the address to which a laboratory sends its
 * results. The page sends them like any other answer, so the server compares them with the entries that it has read itself.
 */
@Tag("unit")
class LookupAnswerUnitTest {
    private static final String FORM = "fake-order";
    private static final String NOT_LISTED = " does not come from an entry of the list that CARLOS read. Choose the entry again.";
    private final FakeClinic site = new FakeClinic();
    private FakeClinic.FakeOperation directory;
    private FormPlan plan;

    private static Map<String, Object> entry(String code, String name, String street) {
        return Map.of("code", code, "name", name, "street", street);
    }

    @BeforeEach
    void install() {
        directory = site.reads("fake.sites@1", (_, _) -> OperationResult.ok(List.of(entry("a", "FAKE Clinic A", "1 FAKE Street, with a long second part"),
                entry("b", "FAKE Clinic B", "2 FAKE Street"), entry("c", "FAKE Clinic C", "3 FAKE Street\r\nFAKE Town"))), Map.of(), new FormOperation.Privilege("_fakeSites", "r"));
        directory.lists(Map.of("code", ValueType.TEXT, "name", ValueType.TEXT, "street", ValueType.TEXT));
        site.forms.grants.add("_fakeSites:r");
        site.facts.put("clinic.name", "FAKE Clinic");
        plan = site.install("""
                {"id": "fake-order", "pages": [{"items": [{"id": "code", "type": "string", "text": "FAKE code"},
                   {"id": "name", "type": "string", "text": "FAKE name", "readOnly": true}, {"id": "street", "type": "text", "text": "FAKE street", "readOnly": true, "maxLength": 20},
                   {"id": "note", "type": "string", "text": "FAKE note"}]}],
                 "controls": {"code": {"control": "hidden"}},
                 "behaviour": {"prefill": [{"item": "name", "value": {"fact": "clinic.name"}}],
                   "chartRefresh": {"mode": "offer", "items": [{"item": "name", "value": {"fact": "clinic.name"}}]},
                   "operations": {"sites": {"operation": "fake.sites@1", "load": "open"}},
                   "events": [{"on": "change", "items": ["note"], "command": "pick"}],
                   "commands": {"pick": {"steps": [{"do": "choose", "title": "FAKE site", "from": {"result": "sites"}, "label": {"var": "row", "field": "name"}, "as": "site"},
                     {"do": "assign", "assign": [{"item": "code", "value": {"var": "site", "field": "code"}}, {"item": "name", "value": {"var": "site", "field": "name"}},
                       {"item": "street", "value": {"slice": [{"var": "site", "field": "street"}, 0, 20]}}]}]}}}}
                """);
        assertThat(plan.behaviour().lookups()).singleElement().satisfies(lookup -> assertThat(lookup.values()).containsOnlyKeys("code", "name", "street"));
    }

    private Edit picked(String code, String name, String street) throws FormRefusal {
        return edit(site.open(FORM, "new").token()).set("code", code).set("name", name).set("street", street);
    }

    @ParameterizedTest
    @CsvSource({"a,FAKE Clinic A,'1 FAKE Street, with '", "b,FAKE Clinic B,2 FAKE Street", "c,FAKE Clinic C,'3 FAKE Street\nFAKE '"})
    void shouldStoreAnEntry_asTheDirectoryHasIt(String code, String name, String street) throws FormRefusal {
        assertThat(site.save(picked(code, name, street)).record().answers().values()).containsAllEntriesOf(values("code", code, "name", name));
    }

    /** The second and the third are parts of two entries. In the last one only an answer is changed that the clinician cannot see. */
    @ParameterizedTest
    @CsvSource({"b,FAKE Clinic B,9 FAKE Street", "b,FAKE Clinic A,2 FAKE Street", "a,FAKE Clinic B,2 FAKE Street", "b,FAKE Clinic B,", "z,FAKE Clinic,"})
    void shouldRefuseWhatNoEntryGives_together(String code, String name, String street) throws FormRefusal {
        FormRefusal refusal = site.refused(picked(code, name, street));

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).isNotEmpty().allMatch(issue -> !issue.confirmable() && issue.message().endsWith(NOT_LISTED));
        assertThat(refusal.issues()).extracting(Issue::item).contains("code");
        assertThat(refusal.issues()).extracting(Issue::message).noneMatch(message -> message.contains("9 FAKE"));
    }

    @Test
    void shouldAskNothing_whenNothingWasPicked() throws FormRefusal {
        String token = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).token();
        assertThat(site.save(edit(token).set("note", "FAKE more")).record().answers().values()).containsAllEntriesOf(values("name", "FAKE Clinic", "note", "FAKE more"));
        // What was recorded with an entry that the directory does not have any more stays as it is.
        site.existing(plan, values("code", "old", "name", "FAKE Clinic Old", "street", "0 FAKE Street"), Map.of());
        assertThat(site.save(edit(site.open(FORM, "3").token()).set("note", "FAKE")).record().answers().values()).containsAllEntriesOf(values("name", "FAKE Clinic Old"));
    }

    /** The draft of an earlier window was written by a page too, and the directory can have changed since. */
    @Test
    void shouldCompareADraft_withTheDirectoryOfToday() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values("code", "b", "name", "FAKE Clinic B", "street", "2 FAKE Street"), Map.of()));
        assertThat(site.save(picked("b", "FAKE Clinic B", "2 FAKE Street")).record().ref().id()).isEqualTo(1);

        directory.behaviour = (_, _) -> OperationResult.ok(List.of(entry("b", "FAKE Clinic B", "20 FAKE Street")));

        assertThat(site.refused(picked("b", "FAKE Clinic B", "2 FAKE Street")).code()).isEqualTo(Code.CHECK);
        assertThat(site.save(picked("b", "FAKE Clinic B", "20 FAKE Street").accept("newer:1")).record().ref().id()).isEqualTo(2);
    }

    /** Otherwise a clinician could not save the draft of an order while the directory cannot be read. */
    @Test
    void shouldNotJudge_whenTheDirectoryCouldNotBeRead() throws FormRefusal {
        directory.behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };
        assertThat(site.save(picked("b", "FAKE Clinic B", "2 FAKE Street")).record().answers().values()).containsAllEntriesOf(values("code", "b"));
    }

    @Test
    void shouldAcceptAnEntry_ofEitherDirectory() throws FormRefusal {
        site.reads("fake.units@1", (_, _) -> OperationResult.ok(List.of(entry("u", "FAKE Unit", "5 FAKE Street"))), Map.of())
                .lists(Map.of("code", ValueType.TEXT, "name", ValueType.TEXT, "street", ValueType.TEXT));
        String pick = """
                "%s": {"steps": [{"do": "choose", "title": "FAKE", "from": {"result": "%s"}, "label": {"var": "row", "field": "name"}, "as": "site"},
                  {"do": "assign", "assign": [{"item": "code", "value": {"var": "site", "field": "code"}}, {"item": "name", "value": {"var": "site", "field": "name"}}]}]}""";
        FormPlan both = site.install("""
                {"id": "fake-order", "pages": [{"items": [{"id": "code", "type": "string", "text": "FAKE code"}, {"id": "name", "type": "string", "text": "FAKE name"}, {"id": "note", "type": "string", "text": "FAKE note"}]}],
                 "controls": {"code": {"control": "hidden"}, "name": {"control": "hidden"}},
                 "behaviour": {"operations": {"sites": {"operation": "fake.sites@1", "load": "open"}, "units": {"operation": "fake.units@1", "load": "open"}},
                   "events": [{"on": "change", "items": ["note"], "command": "site"}, {"on": "change", "items": ["note"], "command": "unit"}],
                   "commands": {%s, %s}}}
                """.formatted(pick.formatted("site", "sites"), pick.formatted("unit", "units")));
        assertThat(both.behaviour().lookups()).hasSize(2);

        assertThat(site.save(edit(site.open(FORM, "new").token()).set("code", "u").set("name", "FAKE Unit")).record().ref().id()).isEqualTo(1);
        assertThat(site.save(edit(site.open(FORM, "1").token()).set("code", "a").set("name", "FAKE Clinic A")).record().ref().id()).isEqualTo(2);
        assertThat(site.refused(edit(site.open(FORM, "2").token()).set("code", "u")).code()).isEqualTo(Code.CHECK);
    }

    /** The page has a button to read the directory again. What it gives then is what the clinician chooses from. */
    @Test
    void shouldCompareWithTheRows_ofASecondTry() throws FormRefusal {
        FakeClinic.Behaviour works = directory.behaviour;
        directory.behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };
        String token = site.open(FORM, "new").token();
        directory.behaviour = works;
        assertThat(site.lifecycle.invoke(site.user, site.session, token, "sites", Map.of(), null).result().rows()).hasSize(3);

        assertThat(site.refused(edit(token).set("code", "b").set("name", "FAKE Clinic A").set("street", "2 FAKE Street")).code()).isEqualTo(Code.CHECK);
        assertThat(site.save(edit(token).set("code", "b").set("name", "FAKE Clinic B").set("street", "2 FAKE Street")).record().ref().id()).isEqualTo(1);
    }

    @Test
    void shouldRefuseAnyEntry_whenTheUserMayNotReadTheDirectory() throws FormRefusal {
        site.forms.grants.remove("_fakeSites:r");
        assertThat(site.refused(picked("b", "FAKE Clinic B", "2 FAKE Street")).code()).isEqualTo(Code.CHECK);
        assertThat(site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).record().ref().id()).isEqualTo(1);
    }

    /** The clinician picked an entry and then took the name of the chart that the form offered. */
    @Test
    void shouldLeaveOutAnAcceptedChartValue_whenTheOthersAreFromOneEntry() throws FormRefusal {
        site.existing(plan, values("name", "FAKE Clinic Old"), Map.of());
        var saved = site.save(edit(site.open(FORM, "1").token()).set("code", "b").set("street", "2 FAKE Street").refresh("name")).record();
        assertThat(saved.answers().values()).containsAllEntriesOf(values("code", "b", "name", "FAKE Clinic", "street", "2 FAKE Street"));
    }
}
