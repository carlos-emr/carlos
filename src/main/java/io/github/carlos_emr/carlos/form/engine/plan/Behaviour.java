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
package io.github.carlos_emr.carlos.form.engine.plan;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server view of the behaviour file. The browser receives {@link #browser()}.
 *
 * @param order link ids of calculations and {@code derived:name} entries in evaluation order
 * @param browser the parts of the file that the browser interprets
 * @param lookups what commands take from the rows of an operation for answers that nobody can type
 * @param commandTargets questions that a reachable, non-read-only command can change directly
 */
public record Behaviour(List<Prefill> prefill, Map<String, Expression> live, ChartRefresh chartRefresh,
                        Map<String, Expression> derived, Map<String, Calculation> calculations, List<Choice> choices,
                        List<Dependency> dependencies, List<Copy> copies, List<Check> checks,
                        Map<String, OperationUse> operations, List<Effect> effects, Map<String, Submission> submissions,
                        Lifecycle lifecycle, Map<String, Link> links, List<String> order, JsonNode browser, List<Lookup> lookups,
                        Set<String> commandTargets) {
    public Behaviour {
        commandTargets = commandTargets == null ? Set.of() : Set.copyOf(commandTargets);
    }

    /** Behaviour without compiled command targets (defaults to empty). */
    public Behaviour(List<Prefill> prefill, Map<String, Expression> live, ChartRefresh chartRefresh,
                     Map<String, Expression> derived, Map<String, Calculation> calculations, List<Choice> choices,
                     List<Dependency> dependencies, List<Copy> copies, List<Check> checks,
                     Map<String, OperationUse> operations, List<Effect> effects, Map<String, Submission> submissions,
                     Lifecycle lifecycle, Map<String, Link> links, List<String> order, JsonNode browser, List<Lookup> lookups) {
        this(prefill, live, chartRefresh, derived, calculations, choices, dependencies, copies, checks, operations, effects, submissions,
                lifecycle, links, order, browser, lookups, Set.of());
    }

    public Behaviour with(List<Lookup> lookups) {
        return with(lookups, commandTargets);
    }

    public Behaviour with(List<Lookup> lookups, Set<String> commandTargets) {
        return new Behaviour(prefill, live, chartRefresh, derived, calculations, choices, dependencies, copies, checks, operations, effects, submissions,
                lifecycle, links, order, browser, lookups, commandTargets);
    }

    public record Prefill(String item, Expression value, Expression when, String record, String overflow, Message missing) { }

    public record ChartRefresh(String mode, Message message, List<RefreshItem> items) { }

    public record RefreshItem(String item, Expression value, Message label) { }

    /** {@code locked}: the server recomputes and refuses another value. */
    public record Calculation(String item, Expression value, boolean automatic, boolean locked, String missing) { }

    public record Choice(List<String> members, boolean mirror, boolean required, Message label) { }

    /**
     * Answers that nobody can type and that one step of a command takes together from one row, for example the name and the address of a
     * practice that is chosen from a list. The rows are loaded with the page, so the server knows every combination that is possible. A
     * step is only here when nothing else changes these answers after the opening, except a chart refresh or another step for exactly the
     * same answers.
     *
     * @param operation name of the operation use whose rows can be chosen
     * @param variable name of the row in the expressions, which read nothing else
     * @param values value of each answer
     */
    public record Lookup(String operation, String variable, Map<String, Expression> values) { }

    public record Dependency(List<String> items, Expression when, Effects effect, boolean clear, Set<String> on, Message message) {
        /** What the condition controls. */
        public enum Effects { ENABLE, SHOW, REQUIRE, LOCK }
    }

    public record Copy(String from, String to, Expression when) { }

    public record Check(String id, Expression valid, List<String> items, Severity severity, Set<String> on, boolean editedOnly, Message message) {
        /** Whether a failed check refuses, asks or informs. */
        public enum Severity { ERROR, CONFIRM, WARNING }
    }

    /**
     * {@code input} values are an {@link Expression} or fixed JSON where the operation documents it.
     *
     * @param arguments inputs that a request of the page may carry: those that a command of the package gives, and those that read
     *                  unsaved answers. Any other name in a request is refused
     */
    public record OperationUse(String name, String operation, Map<String, Object> input, boolean onOpen, Expression when, Message unavailable, Set<String> arguments) {
        /** Operation for which the page gives nothing. */
        public OperationUse(String name, String operation, Map<String, Object> input, boolean onOpen, Expression when, Message unavailable) {
            this(name, operation, input, onOpen, when, unavailable, Set.of());
        }
    }

    /**
     * A clinical write of a save.
     *
     * @param assign answers that take what the write gave, with {@code row} as the variable for its result. An effect that has any
     *               is carried out before the revision is written, so that the revision holds them
     * @param label what the entry is called in a message, null when the questions that it is made of are named
     */
    public record Effect(String id, String operation, Set<String> submissions, Expression when, Set<String> edited, Map<String, Object> input,
                         Map<String, Expression> assign, Message label) {
        /** Write whose result stays outside the record. */
        public Effect(String id, String operation, Set<String> submissions, Expression when, Set<String> edited, Map<String, Object> input) {
            this(id, operation, submissions, when, edited, input, Map.of(), null);
        }
    }

    public record Submission(String name, boolean complete, String then, boolean readOnlyAfter) { }

    public record Lifecycle(String autosave, int autosaveSeconds, boolean saveAlways, boolean readOnlyAfterSave, Message encounterText) { }

    public record Link(String to, Map<String, Expression> with, String asset, int width, int height) { }
}
