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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Several saves in one window that change the same entry in the chart. The second one knows what the first one has written, also
 * when no command of the package reads it again, for example after a save that was made for printing.
 */
@Tag("unit")
class OwnEntriesUnitTest {
    private static final String FORM = "fake-loan";
    private final FakeClinic site = new FakeClinic();
    private FakeOperation loans;
    private FakeOperation visits;
    private FakeOperation weather;
    /** State of the one loan of a walking aid in the chart, null for none. */
    private String state;

    @BeforeEach
    void install() {
        loans = site.reads("fake.loans@1", (_, _) -> state == null ? OperationResult.ok(List.of()) : one("id", "17", "state", state), Map.of(), new FormOperation.Privilege("_fakeLoan", "r"))
                .gives(Map.of("id", ValueType.TEXT, "state", ValueType.TEXT));
        visits = site.reads("fake.visits@1", (_, input) -> one("place", "FAKE place of " + input.get("loan")), Map.of("loan", port(ValueType.TEXT, true))).gives(Map.of("place", ValueType.TEXT));
        weather = site.reads("fake.weather@1", (_, _) -> one("sky", "FAKE grey"), Map.of()).gives(Map.of("sky", ValueType.TEXT));
        site.forms.grants.add("_fakeLoan:r");
        site.writes("fake.lend@1", Map.of("state", port(ValueType.TEXT, true))).changing("fake.loans@1").behaviour = (_, input) -> {
            if (state != null) throw new OperationFailure("entry.exists");
            return put(input.get("state"));
        };
        site.writes("fake.change@1", Map.of("read", port(ValueType.TEXT, true), "state", port(ValueType.TEXT, true))).changing("fake.loans@1").behaviour = (_, input) -> {
            if (!input.get("read").equals(state)) throw new OperationFailure("entry.changed");
            return put(input.get("state"));
        };
        site.install("""
                {"id": "fake-loan", "pages": [{"items": [{"id": "state", "type": "string", "text": "FAKE state"}, {"id": "note", "type": "string", "text": "FAKE note"},
                    {"id": "sky", "type": "string", "text": "FAKE sky"}]}],
                 "behaviour": {
                   "operations": {
                     "visits": {"operation": "fake.visits@1", "load": "open", "when": {"derived": "isLent"}, "input": {"loan": {"result": "loans", "field": "id"}}},
                     "loans": {"operation": "fake.loans@1", "load": "open"},
                     "weather": {"operation": "fake.weather@1", "load": "open"}},
                   "derived": {"isLent": {"type": "boolean", "value": {"gt": [{"countRows": {"result": "loans"}}, 0]}}},
                   "prefill": [{"item": "sky", "value": {"result": "weather", "field": "sky"}}],
                   "effects": [
                     {"id": "lend", "operation": "fake.lend@1", "on": ["save", "sign"], "when": {"not": {"derived": "isLent"}}, "input": {"state": {"item": "state"}}},
                     {"id": "change", "operation": "fake.change@1", "on": ["save", "sign"], "edited": ["state"], "when": {"derived": "isLent"},
                      "input": {"read": {"result": "loans", "field": "state"}, "state": {"item": "state"}}}],
                   "lifecycle": {"submissions": {"sign": {"complete": true, "then": "stay", "readOnlyAfter": true}}}}}
                """);
    }

    private OperationResult put(Object now) {
        state = now.toString();
        site.chart().add(Map.of("state", state));
        return OperationResult.ok(List.of());
    }

    private Edit first() throws FormRefusal {
        return edit(site.open(FORM, "new").token()).set("state", "FAKE lent");
    }

    @Test
    void shouldGoOnWithItsOwnEntry_whenTheWindowSavesAgain() throws FormRefusal {
        SaveOutcome saved = site.save(first());
        assertThat(saved.results()).containsOnlyKeys("loans", "visits").hasEntrySatisfying("loans", result -> assertThat(result.rows()).containsExactly(Map.of("id", "17", "state", "FAKE lent")))
                // This was not loaded with the record, because there was no loan yet.
                .hasEntrySatisfying("visits", result -> assertThat(result.rows()).containsExactly(Map.of("place", "FAKE place of 17")));

        SaveOutcome changed = site.save(edit(saved.token()).set("state", "FAKE extended"));
        assertThat(changed.results().get("loans").rows()).containsExactly(Map.of("id", "17", "state", "FAKE extended"));
        SaveOutcome note = site.save(edit(changed.token()).set("note", "FAKE"));
        assertThat(site.save(edit(note.token()).set("state", "FAKE returned")).effects()).extracting(SaveOutcome.EffectState::id).containsExactly("change");

        assertThat(site.chart()).extracting(row -> row.get("state")).containsExactly("FAKE lent", "FAKE extended", "FAKE returned");
        // A save without an entry reads nothing, and what no entry has changed is never read again.
        assertThat(note.results()).isEmpty();
        assertThat(loans.calls).hasSize(4);
        assertThat(visits.calls).hasSize(3);
        assertThat(weather.calls).hasSize(1);
    }

    /** The page asks while the save is under way and is told what was there before the entry. */
    @Test
    void shouldGoOnWithItsOwnEntry_whenALookupHasEndedDuringTheSave() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        FakeOperation lend = site.operations.get("fake.lend@1");
        var works = lend.behaviour;
        lend.behaviour = (context, input) -> {
            for (String name : List.of("loans", "weather")) {
                assertThatCode(() -> site.lifecycle.invoke(site.user, site.session, token, name, Map.of(), null)).doesNotThrowAnyException();
            }
            return works.run(context, input);
        };

        SaveOutcome saved = site.save(edit(token).set("state", "FAKE lent"));
        site.save(edit(saved.token()).set("state", "FAKE extended"));

        assertThat(state).isEqualTo("FAKE extended");
        assertThat(weather.calls).hasSize(2);
    }

    @Test
    void shouldStillRefuse_whenSomebodyElseHasChangedTheEntry() throws FormRefusal {
        SaveOutcome saved = site.save(first());
        state = "FAKE lost";
        assertThat(site.refused(edit(saved.token()).set("state", "FAKE extended")).getMessage()).isEqualTo("This entry in the chart was changed by somebody else after the form was opened. Reload the form.");
    }

    /** The save is right. But what the window has read before must not decide about the next one. */
    @ParameterizedTest
    @CsvSource({"true, DENIED", "false, FAILED"})
    void shouldAskAtTheNextSave_whenItsEntryCannotBeReadAgain(boolean isForbidden, State expected) throws FormRefusal {
        Edit first = first();
        var works = loans.behaviour;
        if (isForbidden) site.forms.grants.remove("_fakeLoan:r");
        else loans.behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };

        SaveOutcome saved = site.save(first);

        assertThat(state).isEqualTo("FAKE lent");
        assertThat(saved.results().get("loans")).returns(expected, OperationResult::state).returns(List.of(), OperationResult::rows);
        FormRefusal refusal = site.refused(edit(saved.token()).set("state", "FAKE extended"));
        assertThat(refusal.issues()).allMatch(Issue::confirmable).extracting(Issue::check).containsExactly("effect:lend", "effect:change");

        site.forms.grants.add("_fakeLoan:r");
        loans.behaviour = works;
        site.lifecycle.invoke(site.user, site.session, saved.token(), "loans", Map.of(), null);
        site.save(edit(saved.token()).set("state", "FAKE extended"));
        assertThat(state).isEqualTo("FAKE extended");
    }

    /** The database can have ended the transaction with its error. Then nobody may say that this is saved, or that it may be. */
    @ParameterizedTest
    @CsvSource({"true", "false"})
    void shouldSaveNothing_whenTheDatabaseFailsWhileTheEntryIsRead(boolean isHidden) throws FormRefusal {
        Edit first = first();
        loans.behaviour = (_, _) -> {
            if (!isHidden) throw new IllegalStateException("FAKE database error");
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            throw new OperationFailure("failed");
        };

        FormRefusal refusal = site.refused(first);

        assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(refusal.getMessage()).startsWith("CARLOS could not finish this request. Nothing was saved now.");
    }

    @Test
    void shouldReadTheChartAsItIsNow_whenARequestIsRepeated() throws FormRefusal {
        Edit first = first();
        site.save(first);
        state = "FAKE lost";

        SaveOutcome repeated = site.save(first);

        assertThat(repeated.replayed()).isTrue();
        assertThat(site.chart()).hasSize(1);
        assertThat(repeated.results().get("loans").rows()).containsExactly(Map.of("id", "17", "state", "FAKE lost"));
        site.save(edit(repeated.token()).set("state", "FAKE found"));
        assertThat(state).isEqualTo("FAKE found");
    }

    @Test
    void shouldReadNothing_whenTheRecordCannotBeEditedAnyMore() throws FormRefusal {
        SaveOutcome saved = site.save(first().submission("sign"));
        assertThat(saved.token()).isNull();
        assertThat(saved.results()).isEmpty();
        assertThat(loans.calls).hasSize(1);
    }
}
