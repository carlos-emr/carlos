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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Privilege;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A save that opens an entry elsewhere in the chart and keeps its number in the record. Both exist, or neither does. */
@Tag("unit")
class AssignedAnswerUnitTest {
    private static final String FORM = "fake-episode";
    private static final String RECEIPT = "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b11";
    private final FakeClinic site = new FakeClinic();
    private FakeOperation open;
    private FakeOperation advance;
    private FakeOperation tell;
    private FormPlan plan;

    /** The entry is opened last in the file, but what the others say about it has to be true. */
    @BeforeEach
    void install() {
        open = site.reads("fake.open@1", (_, _) -> one("id", null), Map.of()).gives(Map.of("id", ValueType.TEXT));
        site.reads("fake.hint@1", (_, _) -> one("text", "FAKE hint"), Map.of()).gives(Map.of("text", ValueType.TEXT));
        advance = site.writes("fake.advance@1", Map.of("due", port(ValueType.DATE, false)), new Privilege("_fakeEpisode", "w")).gives(Map.of("id", ValueType.TEXT));
        site.forms.grants.add("_fakeEpisode:w");
        advance.behaviour = (_, _) -> {
            site.chart().add(Map.of("episode", "17"));
            return one("id", "17");
        };
        tell = site.writes("fake.tell@1", Map.of("text", port(ValueType.TEXT, true), "hint", port(ValueType.TEXT, false)));
        install("");
    }

    private void install(String storage) {
        plan = site.install("""
                {"id": "fake-episode", "pages": [{"items": [{"id": "due", "type": "date", "text": "FAKE due"}, {"id": "note", "type": "string", "text": "FAKE note"},
                    {"id": "episode", "type": "decimal", "text": "FAKE episode", "readOnly": true}]}],
                 "behaviour": {
                   "operations": {"current": {"operation": "fake.open@1", "load": "open"}, "hint": {"operation": "fake.hint@1", "load": "open"},
                     "tellNow": {"operation": "fake.tell@1", "load": "demand", "input": {"text": {"item": "note"}, "hint": {"result": "hint", "field": "text"}}},
                     "tellOpen": {"operation": "fake.tell@1", "load": "demand", "input": {"text": {"derived": "openNow"}}}},
                   "derived": {"openNow": {"type": "text", "value": {"result": "current", "field": "id"}}},
                   "effects": [
                     {"id": "tell", "operation": "fake.tell@1", "on": ["save"], "when": {"answered": {"item": "episode"}}, "edited": ["episode"],
                      "input": {"text": {"text": {"item": "episode"}}, "hint": {"result": "hint", "field": "text"}}},
                     {"id": "openEpisode", "operation": "fake.advance@1", "on": ["save"], "when": {"missing": {"result": "current", "field": "id"}},
                      "input": {"due": {"item": "due"}}, "assign": {"episode": {"number": {"var": "row", "field": "id"}}}}],
                   "links": {"bill": {"to": "fakeOrders", "with": {"name": {"record": "id"}}}},
                   "lifecycle": {"submissions": {"sign": {"complete": true, "then": "stay", "readOnlyAfter": true}}}}%s}
                """.formatted(storage));
    }

    private Edit first() throws FormRefusal {
        return edit(site.open(FORM, "new").token()).set("due", "2026-05-01").receipt(RECEIPT);
    }

    @Test
    void shouldStoreWhatTheWriteGave_inTheSameRevision() throws FormRefusal {
        SaveOutcome saved = site.save(first());

        assertThat(saved.record().answers().values()).isEqualTo(values("due", "2026-05-01", "episode", "17"));
        assertThat(saved.assigned()).isEqualTo(values("episode", "17"));
        assertThat(site.records()).containsExactly(saved.record());
        assertThat(saved.effects()).containsExactlyInAnyOrder(new EffectState("openEpisode", "FAKE due", "done"), new EffectState("tell", "FAKE episode", "done"));
        // There is no revision yet that the first write could name. The other one names it, and says the new number.
        assertThat(advance.calls).extracting(OperationContext::record, OperationContext::receipt).containsExactly(tuple(null, RECEIPT));
        assertThat(tell.calls).extracting(OperationContext::record).containsExactly(saved.record().ref());
        assertThat(tell.inputs).containsExactly(Map.of("text", "17", "hint", "FAKE hint"));
    }

    /** The original table keeps the number a second time, in a column that belongs to no question. */
    @Test
    void shouldStoreWhatTheWriteGave_inAColumnOfTheRevision() throws FormRefusal {
        install("""
                , "storage": {"backend": "mapped", "source": "fakeEpisodes", "record": {"id": "ID", "patient": "demographic_no"},
                  "fields": {"due": {"column": "due"}, "note": {"column": "note"}, "episode": {"column": "episode"}},
                  "columns": {"episodeText": {"set": "revision", "value": {"slice": [{"text": {"item": "episode"}}, 0, 20]}}}}""");

        site.save(first());

        assertThat(site.revisions).singleElement().satisfies(revision -> assertThat(revision.values()).containsEntry("episodeText", "17"));
    }

    @Test
    void shouldGiveTheSameAnswer_whenTheRequestIsRepeated() throws FormRefusal {
        Edit edit = first();
        SaveOutcome saved = site.save(edit);

        SaveOutcome again = site.save(edit);

        assertThat(again.replayed()).isTrue();
        assertThat(again.assigned()).isEqualTo(saved.assigned());
        assertThat(again.effects()).isEqualTo(saved.effects());
        assertThat(again.links()).isEqualTo(saved.links());
        assertThat(advance.calls).hasSize(1);
        assertThat(tell.calls).hasSize(1);
    }

    @Test
    void shouldNameTheRecordOfNobody_whenAnExistingOneIsSaved() throws FormRefusal {
        site.existing(plan, values("due", "2026-05-01"), Map.of());

        SaveOutcome saved = site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE"));

        assertThat(advance.calls).extracting(OperationContext::record).containsOnlyNulls();
        assertThat(saved.assigned()).isEqualTo(values("episode", "17"));
        // The next save of the same window has nothing new to say about it.
        site.save(edit(saved.token()).set("note", "FAKE two"));
        assertThat(tell.calls).hasSize(1);
    }

    @Test
    void shouldLeaveTheAnswer_whenNothingIsWritten() throws FormRefusal {
        site.existing(plan, values("episode", "12"), Map.of());
        open.behaviour = (_, _) -> one("id", "12");

        SaveOutcome saved = site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE"));

        assertThat(advance.calls).isEmpty();
        assertThat(saved.assigned()).isEmpty();
        assertThat(saved.record().answers().values()).containsEntry("episode", Answer.of("12"));
    }

    @Test
    void shouldWriteNeither_whenEitherFails() throws FormRefusal {
        Edit edit = first();
        site.failAfterAppend = new IllegalStateException("FAKE");
        assertThat(site.refused(edit).code()).isEqualTo(Code.UNAVAILABLE);
        site.failAfterAppend = null;
        assertThat(site.chart()).isEmpty();

        var working = advance.behaviour;
        advance.behaviour = (_, _) -> {
            throw new OperationFailure("entry.closed");
        };
        assertThat(site.refused(edit).getMessage()).isEqualTo("This entry in the chart was closed in the meantime. Reload the form.");

        advance.behaviour = working;
        assertThat(site.save(edit).assigned()).isEqualTo(values("episode", "17"));
        assertThat(site.chart()).containsOnlyOnce(Map.of("episode", "17"));
    }

    /** Only with the new number the second entry is due, and then it cannot be made. That is asked like any other one, and nothing stays behind. */
    @Test
    void shouldAsk_whenAnEntryIsDueThroughTheNewAnswer() throws FormRefusal {
        site.operations.get("fake.hint@1").behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };
        Edit edit = first();

        FormRefusal refusal = site.refused(edit);
        assertThat(refusal.issues()).extracting(Issue::check, Issue::confirmable).containsExactly(tuple("effect:tell", true));
        assertThat(site.chart()).isEmpty();

        SaveOutcome saved = site.save(edit.accept("effect:tell"));
        assertThat(saved.effects()).containsExactlyInAnyOrder(new EffectState("openEpisode", "FAKE due", "done"), new EffectState("tell", "FAKE episode", "skipped"));
        assertThat(saved.assigned()).isEqualTo(values("episode", "17"));
        assertThat(site.deliveries()).anySatisfy(kept -> assertThat(kept.result()).contains("effect:tell"));
        assertThat(tell.calls).isEmpty();
        assertThat(site.save(edit).effects()).isEqualTo(saved.effects());
    }

    // What the page can do next

    @Test
    void shouldNameTheSavedRecord_inTheLinks() throws FormRefusal {
        assertThat(site.open(FORM, "new").links()).containsEntry("bill", "/fakeOrders?{name=null}");

        SaveOutcome saved = site.save(first());
        String expected = "/fakeOrders?{name=" + saved.record().ref().id() + "}";

        assertThat(saved.links()).containsExactly(Map.entry("bill", expected));
        assertThat(site.open(FORM, Integer.toString(saved.record().ref().id())).links()).isEqualTo(saved.links());
        // Also where the record cannot be edited any more.
        SaveOutcome signed = site.save(edit(saved.token()).submission("sign"));
        assertThat(signed.token()).isNull();
        assertThat(signed.links()).containsExactly(Map.entry("bill", "/fakeOrders?{name=" + signed.record().ref().id() + "}"));
    }

    /** The number of the open entry is not an answer of the page. The server knows it as soon as the page has read the list again. */
    @Test
    void shouldFindTheNewEntry_afterThePageHasReadAgain() throws FormRefusal {
        SaveOutcome saved = site.save(first());
        open.behaviour = (_, _) -> one("id", site.chart().isEmpty() ? null : "17");
        tell.inputs.clear();
        String next = "1c0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b22";
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, site.session, saved.token(), "tellOpen", Map.of(), next)).code())
                .isEqualTo(Code.CHECK);

        site.lifecycle.invoke(site.user, site.session, saved.token(), "current", Map.of(), null);
        site.lifecycle.invoke(site.user, site.session, saved.token(), "tellOpen", Map.of(), next);

        assertThat(tell.inputs).containsExactly(Map.of("text", "17"));
        // The next save knows it too, and opens no second entry.
        assertThat(site.save(edit(saved.token()).set("note", "FAKE")).assigned()).isEmpty();
        assertThat(advance.calls).hasSize(1);
    }

    @Test
    void shouldNameTheWrites_thatThisUserMayNotCarryOut() throws FormRefusal {
        site.operations.put("fake.tell@1", site.writes("fake.tell@1", Map.of("text", port(ValueType.TEXT, true), "hint", port(ValueType.TEXT, false)), new Privilege("_fakeTell", "w")));
        // A read that is refused says so with its own state.
        assertThat(site.open(FORM, "new").denied()).containsExactlyInAnyOrder("tellNow", "tellOpen");
        site.forms.grants.add("_fakeTell:w");
        assertThat(site.open(FORM, "new").denied()).isEmpty();
    }

    /** The package binds the hint to the chart. A request that replaces it would write something that the form never showed. */
    @Test
    void shouldRefuseAnInput_thatThePackageDecides() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class,
                () -> site.lifecycle.invoke(site.user, site.session, token, "tellNow", Map.of("text", "FAKE", "hint", "FAKE other"), RECEIPT));
        assertThat(refusal.code()).isEqualTo(Code.INVALID);
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, site.session, token, "hint", Map.of("other", "FAKE"), null)).code())
                .isEqualTo(Code.INVALID);
        assertThat(tell.calls).isEmpty();
        site.lifecycle.invoke(site.user, site.session, token, "tellNow", Map.of("text", "FAKE"), RECEIPT);
        assertThat(tell.inputs).isEqualTo(List.of(Map.of("text", "FAKE", "hint", "FAKE hint")));
    }
}
