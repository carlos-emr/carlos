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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Conditions, copies, equal answers and results, also in the rows of a group and on records that break today's rules. */
@Tag("unit")
class FormRulesUnitTest {
    private static final String FORM = "fake-rules";
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    @BeforeEach
    void install() {
        plan = site.install("""
                {"id": "fake-rules", "pages": [{"items": [
                   {"id": "first", "type": "decimal", "text": "FAKE first"}, {"id": "second", "type": "decimal", "text": "FAKE second"},
                   {"id": "sum", "type": "decimal", "text": "FAKE sum", "readOnly": true}, {"id": "reason", "type": "text", "text": "FAKE reason"},
                   {"id": "smoker", "type": "boolean", "text": "FAKE smoker"}, {"id": "packs", "type": "decimal", "text": "FAKE packs"},
                   {"id": "signed", "type": "boolean", "text": "FAKE signed"}, {"id": "advice", "type": "text", "text": "FAKE advice"},
                   {"id": "leftTop", "type": "boolean", "text": "FAKE box top"}, {"id": "leftBottom", "type": "boolean", "text": "FAKE box bottom"},
                   {"id": "home", "type": "string", "text": "FAKE home"}, {"id": "mail", "type": "string", "text": "FAKE mail"},
                   {"id": "same", "type": "boolean", "text": "FAKE same address"}, {"id": "seen", "type": "string", "text": "FAKE seen"},
                   {"id": "fixed", "type": "string", "text": "FAKE fixed", "readOnly": true}]},
                  {"items": [{"id": "tests", "type": "group", "text": "FAKE tests", "max": 3, "items": [
                     {"id": "count", "type": "decimal", "text": "FAKE count"}, {"id": "price", "type": "decimal", "text": "FAKE price"},
                     {"id": "cost", "type": "decimal", "text": "FAKE cost"}, {"id": "urgent", "type": "boolean", "text": "FAKE urgent"},
                     {"id": "why", "type": "string", "text": "FAKE why"}]},
                   {"id": "total", "type": "decimal", "text": "FAKE total"}]}],
                 "controls": {"seen": {"date": {"order": "day-first", "accept": "partial"}}, "packs": {"number": {"min": 0, "max": 5}}},
                 "behaviour": {
                   "calculations": [
                     {"item": "sum", "value": {"add": [{"item": "first"}, {"item": "second"}]}},
                     {"item": "cost", "value": {"mul": [{"item": "count"}, {"item": "price"}]}},
                     {"item": "total", "value": {"sumOf": [{"column": "cost"}]}, "missing": "blank"}],
                   "choices": [{"members": ["leftTop", "leftBottom"], "relation": "mirror"}],
                   "copies": [{"from": "home", "to": "mail", "when": {"item": "same"}}],
                   "dependencies": [
                     {"items": ["reason"], "when": {"ge": [{"item": "sum"}, 10]}, "effect": "require", "on": ["complete"]},
                     {"items": ["packs"], "when": {"item": "smoker"}, "effect": "show", "otherwise": "clear"},
                     {"items": ["advice"], "when": {"item": "signed"}, "effect": "lock"},
                     {"items": ["why"], "when": {"item": "urgent"}, "effect": "require", "on": ["save", "complete"]}],
                   "checks": [{"id": "price-limit", "items": ["price"], "valid": {"or": [{"missing": {"item": "price"}}, {"le": [{"item": "price"}, 100]}]},
                               "severity": "warning", "message": "FAKE price above 100"}]}}
                """);
    }

    private Edit start() throws FormRefusal {
        return edit(site.open(FORM, "new").token());
    }

    private Edit saved(Map<String, Answer> values, Answers.Row... rows) throws FormRefusal {
        var ref = site.existing(plan, values, rows.length == 0 ? Map.of() : Map.of("tests", List.of(rows)));
        return edit(site.open(FORM, Integer.toString(ref.id())).token());
    }

    private Map<String, Answer> save(Edit edit) throws FormRefusal {
        return site.save(edit).record().answers().values();
    }

    /** At least ten needs a reason: worked out by hand as 12, 10 and 9. */
    @ParameterizedTest
    @CsvSource({"7,5,true", "5,5,true", "4,5,false", "0,0,false", "5,,false"})
    void shouldNeedAReason_fromTenUp(String first, String second, boolean needed) throws FormRefusal {
        Edit edit = start().set("first", first).set("second", second).complete();

        if (needed) {
            assertThat(site.refused(edit).issues()).containsExactly(new Issue("reason", null, "FAKE reason has to be answered.", false));
            edit.set("reason", "FAKE because");
        }
        assertThat(AnswerValues.isRecorded(save(edit).get("reason"))).isEqualTo(needed);
    }

    @Test
    void shouldClearAnAnswer_whenTheClinicianEndsItsCondition() throws FormRefusal {
        assertThat(save(saved(values("smoker", "true", "packs", "2")).set("smoker", "false"))).containsEntry("packs", Answer.NULL).containsEntry("smoker", Answer.NO);
    }

    @Test
    void shouldKeepHistory_thatDidNotApplyWhenItWasOpened() throws FormRefusal {
        var ref = site.existing(plan, values("smoker", "false", "packs", "2"), Map.of());
        OpenedForm opened = site.open(FORM, Integer.toString(ref.id()));

        assertThat(opened.notices()).extracting(OpenedForm.Notice::text)
                .containsExactly("This record has answers to questions that the form does not show now: FAKE packs.");
        assertThat(save(edit(opened.token()).set("reason", "FAKE"))).containsEntry("packs", Answer.of("2"));
    }

    /** An old table holds 0 for every box that nobody ticked. Only a ticked one is worth a notice. */
    @ParameterizedTest
    @CsvSource({"false,0", "true,1"})
    void shouldNameAHiddenAnswer_unlessItSaysNothing(String stored, int notices) throws FormRefusal {
        FormPlan old = site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "first", "type": "string", "text": "FAKE first"}, {"id": "old", "type": "boolean", "text": "FAKE old"}]}],
                 "controls": {"old": {"control": "hidden", "default": false}},
                 "behaviour": {"dependencies": [{"items": ["old"], "when": {"answered": {"item": "first"}}, "effect": "show"}]}}
                """);
        var ref = site.existing(old, values("old", stored), Map.of());

        assertThat(site.open(FORM, Integer.toString(ref.id())).notices()).hasSize(notices);
    }

    @Test
    void shouldRefuseAnAnswer_thatDoesNotApply() throws FormRefusal {
        assertThat(site.refused(saved(values("smoker", "false")).set("packs", "2")).issues()).extracting(Issue::item).containsExactly("packs");
        assertThat(site.refused(saved(values("smoker", "true", "packs", "1")).set("smoker", "false").set("packs", "2")).issues())
                .extracting(Issue::item).containsExactly("packs");
    }

    @Test
    void shouldRefuseAnEdit_ofALockedOrReadOnlyAnswer() throws FormRefusal {
        assertThat(site.refused(saved(values("signed", "true", "advice", "FAKE old")).set("advice", "FAKE new")).issues())
                .containsExactly(new Issue("advice", null, "FAKE advice is locked by another answer and cannot be changed.", false));
        assertThat(site.refused(saved(values("fixed", "FAKE")).set("fixed", "FAKE new")).issues())
                .containsExactly(new Issue("fixed", null, "FAKE fixed cannot be changed.", false));
        // Unlocking and locking belong to the same save as the edit.
        assertThat(save(saved(values("signed", "true", "advice", "FAKE old")).set("signed", "false").set("advice", "FAKE new"))).containsEntry("advice", Answer.of("FAKE new"));
        assertThat(save(start().set("signed", "true").set("advice", "FAKE new"))).containsEntry("advice", Answer.of("FAKE new"));
    }

    @Test
    void shouldGiveBothPlacesTheSameAnswer_whenOneIsChanged() throws FormRefusal {
        assertThat(save(start().set("leftTop", "true"))).containsEntry("leftTop", Answer.YES).containsEntry("leftBottom", Answer.YES);
        // An old record in which they differ is not touched by an unrelated edit.
        assertThat(save(saved(values("leftTop", "true", "leftBottom", "false")).set("reason", "FAKE"))).containsEntry("leftBottom", Answer.NO);
        assertThat(site.refused(start().set("leftTop", "true").set("leftBottom", "false")).issues()).extracting(Issue::item).containsExactly("leftBottom");
    }

    @Test
    void shouldCopyTheAnswer_whileItsConditionHolds() throws FormRefusal {
        assertThat(save(start().set("home", "FAKE street").set("same", "true"))).containsEntry("mail", Answer.of("FAKE street"));
        assertThat(save(saved(values("home", "FAKE street", "mail", "FAKE box", "same", "true")).set("reason", "FAKE"))).containsEntry("mail", Answer.of("FAKE box"));
        assertThat(save(saved(values("home", "FAKE street", "mail", "FAKE box", "same", "true")).set("home", "FAKE road"))).containsEntry("mail", Answer.of("FAKE road"));
        assertThat(site.refused(start().set("home", "FAKE street").set("same", "true").set("mail", "FAKE other")).issues()).extracting(Issue::item).containsExactly("mail");
    }

    /** The author of a package cannot know which row it will be, so the engine adds it to his sentence. */
    @Test
    void shouldNameTheRow_besideTheWordsOfThePackage() throws FormRefusal {
        site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "tests", "type": "group", "text": "FAKE tests", "max": 3, "items": [{"id": "urgent", "type": "boolean", "text": "FAKE urgent"},
                   {"id": "why", "type": "string", "text": "FAKE why"}, {"id": "left", "type": "boolean", "text": "FAKE left"}, {"id": "right", "type": "boolean", "text": "FAKE right"}]}]}],
                 "behaviour": {"dependencies": [{"items": ["why"], "when": {"item": "urgent"}, "effect": "require", "on": ["save"], "message": "FAKE Say why it is urgent."}],
                   "choices": [{"members": ["left", "right"], "relation": "exclusive", "required": true, "label": "FAKE side"}]}}
                """);
        Edit edit = start().rows("tests", row("new-1", "left", "true"), row("new-2", "urgent", "true")).complete();

        assertThat(site.refused(edit).issues()).containsExactly(new Issue("why", "new-2", null, "FAKE Say why it is urgent. (row 2)", false),
                new Issue("left", "new-2", null, "FAKE side (row 2): choose one of the answers.", false));
    }

    /** A translation can lack a label. The id of the question would say nothing to a clinician. */
    @Test
    void shouldNameAQuestion_withTheWordsOfThePackage() {
        FormPlan labels = site.install("""
                {"id": "fake-rules", "messages": {"size": "FAKE size", "note": "FAKE note"}, "french": {"note": "FAKE remarque"},
                 "pages": [{"items": [{"id": "size", "type": "decimal"}, {"id": "note", "type": "string"}]}],
                 "controls": {"size": {"label": {"text": "size"}}, "note": {"label": {"text": "note"}}}}
                """);
        assertThat(new MessageComposer().questions(labels, "fr", List.of("size", "note"))).isEqualTo("FAKE size, FAKE remarque");
    }

    /** A year alone and a year with a month have the limits of a whole date. */
    @ParameterizedTest
    @CsvSource({"born,1950,year", "born,1950/06,year", "born,2031,year", "born,01/01/1950,year", "born,1990,", "born,2030/12,", "born,31/12/2030,", "born,FAKE,date",
            "seen,0000,year", "seen,0999,year", "seen,0999/12,year", "seen,1000,", "seen,9999/01,",
            "seen,1950/13,date"})
    void shouldAcceptANewAnswer_withinTheLimitsOfItsQuestion(String item, String text, String broken) throws FormRefusal {
        FormPlan limits = site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "born", "type": "string", "text": "FAKE born"}, {"id": "seen", "type": "string", "text": "FAKE seen"},
                   {"id": "note", "type": "string", "text": "FAKE note"}]}],
                 "controls": {"born": {"date": {"order": "day-first", "accept": "partial", "minYear": 1990, "maxYear": 2030}}, "seen": {"date": {"accept": "partial"}}}}
                """);
        AnswerValues.Broken found = AnswerValues.broken(limits.questions().get(item), Answer.of(text));
        assertThat(found == null ? null : found.key()).isEqualTo(broken);
        if (broken == null) assertThat(save(start().set(item, text))).containsEntry(item, Answer.of(text));
        else assertThat(site.refused(start().set(item, text)).issues()).extracting(Issue::item).containsExactly(item);
        // What an earlier program stored stays as it is and never prevents a save.
        assertThat(save(edit(site.open(FORM, Integer.toString(site.existing(limits, values(item, text), Map.of()).id())).token()).set("note", "FAKE"))).containsEntry(item, Answer.of(text));
    }

    /** The answers of the rows do not decide this check, so it does not wait for a row. */
    @Test
    void shouldCheckOnce_whenARuleNamesAnAnswerInsideAndOneOutsideOfTheRows() throws FormRefusal {
        site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "home", "type": "string", "text": "FAKE home"},
                   {"id": "tests", "type": "group", "text": "FAKE tests", "items": [{"id": "count", "type": "decimal", "text": "FAKE count"}]}]}],
                 "behaviour": {"checks": [{"id": "home-or-count", "items": ["home", "count"], "valid": {"ne": [{"item": "home"}, "FAKE nowhere"]},
                   "message": "FAKE nobody lives there"}]}}
                """);
        assertThat(site.refused(start().set("home", "FAKE nowhere")).issues()).extracting(Issue::item).containsExactly("home", "count");
        assertThat(site.refused(start().set("home", "FAKE nowhere").rows("tests", row("new-1", "count", "2"), row("new-2", "count", "3"))).issues()).hasSize(2);
    }

    @Test
    void shouldCalculateEachRow_andTheirTotal() throws FormRefusal {
        // 2 of 3.50 are 7, 3 of 10 are 30, together 37.
        var saved = site.save(start().rows("tests", row("new-1", "count", "2", "price", "3.50"), row("new-2", "count", "3", "price", "10"))).record();

        assertThat(saved.answers().rows().get("tests")).extracting(each -> each.values().get("cost").text()).containsExactly("7", "30");
        assertThat(saved.answers().values()).containsEntry("total", Answer.of("37"));
        var less = site.save(edit(site.open(FORM, "1").token()).rows("tests", row("2"))).record();
        assertThat(less.answers().values()).containsEntry("total", Answer.of("30"));
        // A row whose cost is unknown makes the total unknown, and nothing to add gives 0.
        assertThat(site.save(edit(site.open(FORM, "2").token()).rows("tests", row("2"), row("new-1", "count", "4"))).record().answers().values())
                .containsEntry("total", Answer.BLANK);
        assertThat(site.save(edit(site.open(FORM, "3").token()).rows("tests")).record().answers().values()).containsEntry("total", Answer.of("0"));
    }

    /**
     * The clinician types the recorded answer once more to have its old result corrected. No answer differs from the record
     * then, so the page sends the result alone (decision G56).
     */
    @ParameterizedTest
    @ValueSource(strings = {"allowed", "locked"})
    void shouldStoreTheNewResult_whenItsAnswerWasTypedAgain(String override) throws FormRefusal {
        plan = site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "count", "type": "decimal", "text": "FAKE count"}, {"id": "cost", "type": "decimal", "text": "FAKE cost"},
                     {"id": "twice", "type": "decimal", "text": "FAKE double cost"}, {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "behaviour": {"calculations": [{"item": "cost", "value": {"mul": [{"item": "count"}, 2]}, "override": "OVERRIDE"},
                     {"item": "twice", "value": {"mul": [{"item": "cost"}, 2]}}]}}
                """.replace("OVERRIDE", override));
        site.existing(plan, values("count", "80", "cost", "75", "twice", "150", "note", "FAKE"), Map.of());
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.initial()).isEmpty();

        // Without that, the recorded result stays, whatever else is changed.
        StoredRecord other = site.save(edit(opened.token()).set("note", "FAKE other")).record();
        assertThat(other.answers().values()).containsAllEntriesOf(values("count", "80", "cost", "75", "twice", "150"));

        StoredRecord saved = site.save(edit(site.open(FORM, "2").token()).set("cost", "160")).record();
        assertThat(saved.answers().values()).containsAllEntriesOf(values("count", "80", "cost", "160", "twice", "320"));
    }

    @Test
    void shouldReviewCorrectedScore_andBindConfirmationToTheProposedRevision() throws FormRefusal {
        String form = """
                {"id": "fake-rules", "release": "1.0.0", "pages": [{"items": [
                    {"id": "count", "type": "decimal", "text": "FAKE count"}, {"id": "score", "type": "decimal", "text": "FAKE score"}]}],
                 "behaviour": {"calculations": [{"item": "score", "value": {"mul": [{"item": "count"}, 2]}, "override": "locked"}]}}
                """;
        var original = site.install(form);
        site.existing(original, values("count", "3", "score", "6"), Map.of());
        site.existing(original, values("score", "6"), Map.of());
        var fixed = site.install(form.replace("1.0.0", "1.0.1").replace(", 2]", ", 4]"));
        site.forms.presenters.put(original.manifest(), fixed);

        var opened = site.open(FORM, "1");
        assertThat(opened.record().answers().values()).containsEntry("score", Answer.of("6"));
        assertThat(opened.initial()).containsEntry("score", Answer.of("12"));
        assertThat(opened.waiting()).containsEntry("score", "");
        assertThat(opened.notices()).anyMatch(n -> n.text().contains("recorded as 6") && n.text().contains("gives 12"));
        assertThat(site.refused(edit(opened.token()).set("score", "12").timed()).code()).isEqualTo(FormRefusal.Code.INVALID);
        var correction = edit(opened.token()).set("score", "12");
        var check = site.refused(correction).issues().getFirst();
        assertThat(check.check()).startsWith("release:");
        assertThat(site.refused(edit(opened.token()).set("count", "5").accept(check.check())).issues().getFirst().check())
                .startsWith("release:").isNotEqualTo(check.check());
        var saved = site.save(correction.accept(check.check())).record();
        assertThat(saved.manifest()).isEqualTo(fixed.manifest());
        assertThat(saved.answers().values()).containsEntry("score", Answer.of("12"));
        assertThat(site.open(FORM, "1").record().answers().values()).containsEntry("score", Answer.of("6"));

        var uncertain = site.open(FORM, "2");
        assertThat(uncertain.waiting()).isEmpty();
        assertThat(uncertain.notices()).anyMatch(n -> n.text().contains("could not be verified"));
    }

    /** A result without its answer can be old. It goes when the clinician typed an answer and took it away again. */
    @ParameterizedTest
    @ValueSource(strings = {"allowed", "locked"})
    void shouldRemoveAnOldResult_whenItsAnswerWasTypedAndRemoved(String override) throws FormRefusal {
        plan = site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "count", "type": "decimal", "text": "FAKE count"}, {"id": "cost", "type": "decimal", "text": "FAKE cost"}]}],
                 "behaviour": {"calculations": [{"item": "cost", "value": {"mul": [{"item": "count"}, 2]}, "override": "OVERRIDE"}]}}
                """.replace("OVERRIDE", override));
        site.existing(plan, values("cost", "90"), Map.of());

        assertThat(site.save(edit(site.open(FORM, "1").token()).set("cost", null)).record().answers().values().getOrDefault("cost", Answer.NULL).isRecorded()).isFalse();
    }

    /** The clinician corrects a price and types the recorded cost again, because that is on the bill. The page sends it, and it is stored as it is shown. */
    @Test
    void shouldStoreTheTypedResultOfARow_whenItIsTheRecordedOne() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-rules", "pages": [{"items": [{"id": "tests", "type": "group", "text": "FAKE tests", "max": 3, "items": [
                     {"id": "count", "type": "decimal", "text": "FAKE count"}, {"id": "price", "type": "decimal", "text": "FAKE price"},
                     {"id": "cost", "type": "decimal", "text": "FAKE cost"}]}, {"id": "total", "type": "decimal", "text": "FAKE total"}]}],
                 "reports": {"reports": {"current": {"shows": "current"}}},
                 "behaviour": {"calculations": [{"item": "cost", "value": {"mul": [{"item": "count"}, {"item": "price"}]}, "override": "allowed"},
                     {"item": "total", "value": {"sumOf": [{"column": "cost"}]}}]}}
                """);
        OpenedForm opened = site.open(FORM, "new");
        SaveOutcome first = site.save(edit(opened.token()).rows("tests", row("new-1", "count", "2", "price", "3")));
        String key = first.rowKeys().get("tests").getFirst();
        var patch = new AnswerPatch(Map.of(), Map.of("tests", List.of(row(key, "price", "4", "cost", "6"))));

        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, first.token(), patch, "current", null));
        assertThat(site.printed.getLast().answers().rows().get("tests").getFirst().values()).containsEntry("cost", Answer.of("6"));

        StoredRecord saved = site.save(edit(first.token()).rows("tests", row(key, "price", "4", "cost", "6"))).record();
        assertThat(saved.answers().rows().get("tests").getFirst().values()).containsAllEntriesOf(values("price", "4", "cost", "6"));
        assertThat(saved.answers().values()).containsEntry("total", Answer.of("6"));
        // What the page does not send is calculated: 2 of 5 are 10.
        StoredRecord next = site.save(edit(site.open(FORM, "2").token()).rows("tests", row(saved.answers().rows().get("tests").getFirst().key(), "price", "5"))).record();
        assertThat(next.answers().values()).containsEntry("total", Answer.of("10"));
    }

    @Test
    void shouldJudgeEachRow_onItsOwn() throws FormRefusal {
        Edit edit = start().rows("tests", row("new-1", "urgent", "true", "why", "FAKE"), row("new-2", "urgent", "true"), row("new-3", "price", "200"));

        assertThat(site.refused(edit).issues()).containsExactly(new Issue("why", "new-2", null, "FAKE why (row 2) has to be answered.", false));
        assertThat(site.save(start().rows("tests", row("new-1", "price", "100"), row("new-2", "price", "200"))).notices())
                .containsExactly(new OpenedForm.Notice("warning", "FAKE price above 100 (row 2)"));
    }

    @Test
    void shouldRefuseMoreRows_thanTheGroupAllows() throws FormRefusal {
        assertThat(site.refused(start().rows("tests", row("new-1"), row("new-2"), row("new-3"), row("new-4"))).issues())
                .containsExactly(new Issue("tests", null, "FAKE tests: too many rows. The limit is 3.", false));
        // An old record with more rows can still be edited.
        assertThat(site.save(saved(Map.of(), row("1"), row("2"), row("3"), row("4"), row("5")).rows("tests", row("1", "count", "1"), row("2"), row("3"), row("4")))
                .record().answers().rows().get("tests")).hasSize(4);
    }

    @Test
    void shouldNotTouchStoredResults_thatDisagreeWithTheirInputs() throws FormRefusal {
        Map<String, Answer> old = values("first", "7", "second", "5", "sum", "11");

        assertThat(save(saved(old).set("reason", "FAKE"))).containsEntry("sum", Answer.of("11"));
        assertThat(save(saved(old).set("first", "7.0"))).containsEntry("sum", Answer.of("11"));
        assertThat(save(saved(old).set("first", "8"))).containsEntry("sum", Answer.of("13"));
    }

    @Test
    void shouldKeepAnUnreadableAnswer_untilItIsReplaced() throws FormRefusal {
        Map<String, Answer> old = Map.of("smoker", new Answer(Answer.State.UNREPRESENTED, "maybe"), "packs", new Answer(Answer.State.UNREPRESENTED, "2-3"));

        assertThat(save(saved(old).set("reason", "FAKE"))).containsEntry("smoker", new Answer(Answer.State.UNREPRESENTED, "maybe"));
        assertThat(save(saved(old).set("smoker", "true"))).containsEntry("smoker", Answer.YES).containsEntry("packs", new Answer(Answer.State.UNREPRESENTED, "2-3"));
        assertThat(save(saved(old).set("smoker", null))).containsEntry("smoker", Answer.NULL);
    }

    @ParameterizedTest
    @CsvSource({"31/12/2025,true", "2025,true", "12/2025,false", "2025-12,true", "31/13/2025,false", "FAKE,false"})
    void shouldAcceptWhatADateText_allows(String text, boolean accepted) throws FormRefusal {
        Edit edit = start().set("seen", text);

        if (accepted) assertThat(save(edit)).containsEntry("seen", Answer.of(text));
        else assertThat(site.refused(edit).issues()).containsExactly(new Issue("seen", null, "FAKE seen is not a valid date.", false));
    }

    @Test
    void shouldRefuseCharacters_thatCannotBeStored() throws FormRefusal {
        for (String text : List.of("FAKE \u0000", "FAKE \ud83e", "\ude7a\ud83e", "\u0001", "\uffff")) {
            assertThat(site.refused(start().set("reason", text)).issues()).containsExactly(new Issue("reason", null, "FAKE reason contains a character that cannot be saved.", false));
        }
        assertThat(save(start().set("reason", "FAKE line\r\nnext \uD83D\uDE00"))).containsEntry("reason", Answer.of("FAKE line\r\nnext \uD83D\uDE00"));
    }

    @Test
    void shouldRefuseReadOnlyAnswer_whenOnlyNonMutatingOrUnusedCommandNamesIt() throws FormRefusal {
        site.install("""
                {"id": "fake-rules", "pages": [{"items": [
                   {"id": "trigger", "type": "string", "text": "FAKE trigger"},
                   {"id": "fixed", "type": "string", "text": "FAKE fixed", "readOnly": true},
                   {"id": "unusedTarget", "type": "string", "text": "FAKE unused", "readOnly": true}]}],
                 "behaviour": {
                   "commands": {
                     "focusOnly": {"readOnly": true, "arguments": {"target": "item"}, "steps": [{"do": "focus", "item": {"var": "target"}}]},
                     "deadWrite": {"steps": [{"do": "assign", "assign": [{"item": "unusedTarget", "value": "FAKE"}]}]}},
                   "events": [{"on": "change", "items": ["trigger"], "command": {"name": "focusOnly", "with": {"target": "fixed"}}}]}}
                """);

        assertThat(site.refused(start().set("fixed", "FAKE forged")).issues())
                .containsExactly(new Issue("fixed", null, "FAKE fixed cannot be changed.", false));
        assertThat(site.refused(start().set("unusedTarget", "FAKE forged")).issues())
                .containsExactly(new Issue("unusedTarget", null, "FAKE unused cannot be changed.", false));
    }

    @Test
    void shouldAllowReadOnlyAnswer_whenReachableCommandTargetsItViaItemBinding() throws FormRefusal {
        site.install("""
                {"id": "fake-rules", "pages": [{"items": [
                   {"id": "firstReadOnly", "type": "string", "text": "FAKE first", "readOnly": true},
                   {"id": "secondReadOnly", "type": "string", "text": "FAKE second", "readOnly": true},
                   {"id": "untouchedReadOnly", "type": "string", "text": "FAKE untouched", "readOnly": true}]}],
                 "behaviour": {
                   "commands": {
                     "fillOne": {"arguments": {"target": "item"}, "steps": [{"do": "assign", "assign": [{"item": {"var": "target"}, "value": "FAKE filled"}]}]}},
                   "events": [{"on": "change", "items": ["firstReadOnly", "secondReadOnly"], "command": {"name": "fillOne", "with": {"target": {"var": "item"}}}}]}}
                """);

        assertThat(save(start().set("firstReadOnly", "FAKE one").set("secondReadOnly", "FAKE two")))
                .containsEntry("firstReadOnly", Answer.of("FAKE one"))
                .containsEntry("secondReadOnly", Answer.of("FAKE two"));
        assertThat(site.refused(start().set("untouchedReadOnly", "FAKE forged")).issues())
                .containsExactly(new Issue("untouchedReadOnly", null, "FAKE untouched cannot be changed.", false));
    }
}
