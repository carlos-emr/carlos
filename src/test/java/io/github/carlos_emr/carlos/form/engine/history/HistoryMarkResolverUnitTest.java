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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver.Mark;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("form")
class HistoryMarkResolverUnitTest {
    private static final HistoryEntry ORDER = entry("order", null);
    private final FakeForms site = new FakeForms();
    private final OperationCatalogue operations = mock(OperationCatalogue.class);
    private final FormOperation reports = mock(FormOperation.class);
    private final HistoryMarkResolver marks = new HistoryMarkResolver(site, operations, site.security);

    @BeforeEach
    void setUp() {
        site.active.put("order", plan("report"));
        when(operations.find("fake.reports@1")).thenReturn(Optional.of(reports));
        when(reports.privileges()).thenReturn(List.of(new FormOperation.Privilege("_fakeReports", "r")));
        when(site.security.hasPrivilege(site.user, "_fakeReports", "r", "7")).thenReturn(true);
    }

    @Test
    void shouldWait_untilOneRowIsLinked() throws Exception {
        answer(OperationResult.ok(List.of()));
        assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.WAITING);
        answer(OperationResult.ok(List.of(Map.of("linked", false))));
        assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.WAITING);
        answer(OperationResult.ok(List.of(Map.of("linked", false), Map.of("linked", true))));
        assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.NONE);
    }

    @Test
    void shouldAskAboutThisRecord_withTheFixedInput() throws Exception {
        answer(OperationResult.ok(List.of()));
        marks.mark(site.user, ORDER);
        verify(reports).execute(argThat(call -> call.record().equals(new RecordRef("order", 5)) && call.demographicNo() == 7 && call.user() == site.user),
                eq(Map.of("kind", "FAKE kind")));
    }

    /** The list does not open the record, so the operation hears that nothing is there. */
    @Test
    void shouldGiveNoValue_forAnInputThatNamesAnAnswer() throws Exception {
        for (Function<EvaluationContext, Object> read : List.<Function<EvaluationContext, Object>>of(at -> at.item("q"), at -> at.written("q"), at -> at.stored("q"))) {
            Expression answer = mock(Expression.class);
            when(answer.evaluate(any())).thenAnswer(call -> read.apply(call.getArgument(0)));
            site.active.put("order", plan("report", answer));
            answer(OperationResult.ok(List.of()));

            assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.WAITING);
        }
        verify(reports, times(3)).execute(any(), eq(Collections.singletonMap("kind", null)));
    }

    /** Without a mark the clinician would think that the report has come. */
    @Test
    void shouldTellThatNobodyKnows_whenTheOperationHasNoAnswer() throws Exception {
        for (OperationResult.State state : List.of(OperationResult.State.FAILED, OperationResult.State.DENIED)) {
            answer(new OperationResult(state, List.of(), null));
            assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.UNKNOWN);
        }
        when(reports.execute(any(), any())).thenThrow(new OperationFailure("failed"));
        assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.UNKNOWN);
    }

    @Test
    void shouldNotAsk_withoutPrivilegeOfOperation() throws Exception {
        when(site.security.hasPrivilege(site.user, "_fakeReports", "r", "7")).thenReturn(false);
        assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.UNKNOWN);
        verify(reports, never()).execute(any(), any());
    }

    @Test
    void shouldNotAsk_forFormsWithoutMarkOrHandler() throws Exception {
        site.active.put("plain", plan(null));
        assertThat(marks.mark(site.user, entry("plain", null))).isEqualTo(Mark.NONE);
        assertThat(marks.mark(site.user, entry(null, null))).isEqualTo(Mark.NONE);
        assertThat(marks.mark(site.user, entry("order", HandlerProblem.of(HandlerState.INVALID, "order", null, "x")))).isEqualTo(Mark.NONE);
        when(operations.find("fake.reports@1")).thenReturn(Optional.empty());
        assertThat(marks.mark(site.user, ORDER)).isEqualTo(Mark.UNKNOWN);
        verify(reports, never()).execute(any(), any());
    }

    private void answer(OperationResult result) throws Exception {
        when(reports.execute(any(), any())).thenReturn(result);
    }

    private static HistoryEntry entry(String form, HandlerProblem problem) {
        return new HistoryEntry(new RecordRef("order", 5), 7, form, "FAKE", null, null, null, true, null, problem, "");
    }

    private static FormPlan plan(String badge) {
        return plan(badge, "FAKE kind");
    }

    private static FormPlan plan(String badge, Object kind) {
        FormPlan plan = mock(FormPlan.class);
        Registration registration = mock(Registration.class);
        Behaviour behaviour = mock(Behaviour.class);
        when(plan.registration()).thenReturn(registration);
        when(plan.behaviour()).thenReturn(behaviour);
        when(registration.badgeOperation()).thenReturn(badge);
        when(behaviour.operations()).thenReturn(Map.of("report",
                new Behaviour.OperationUse("report", "fake.reports@1", Map.of("kind", kind), true, null, null)));
        return plan;
    }
}
