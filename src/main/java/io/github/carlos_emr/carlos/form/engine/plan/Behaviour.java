/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
 */
public record Behaviour(List<Prefill> prefill, Map<String, Expression> live, ChartRefresh chartRefresh,
                        Map<String, Expression> derived, Map<String, Calculation> calculations, List<Choice> choices,
                        List<Dependency> dependencies, List<Copy> copies, List<Check> checks,
                        Map<String, OperationUse> operations, List<Effect> effects, Map<String, Submission> submissions,
                        Lifecycle lifecycle, Map<String, Link> links, List<String> order, JsonNode browser) {

    public record Prefill(String item, Expression value, Expression when, String record, String overflow, Message missing) { }

    public record ChartRefresh(String mode, Message message, List<RefreshItem> items) { }

    public record RefreshItem(String item, Expression value, Message label, boolean keepEdited) { }

    /** {@code locked}: the server recomputes and refuses another value. */
    public record Calculation(String item, Expression value, boolean automatic, boolean locked, String missing) { }

    public record Choice(List<String> members, boolean mirror, boolean required, Message label) { }

    public record Dependency(List<String> items, Expression when, Effects effect, boolean clear, Set<String> on, Message message) {
        /** What the condition controls. */
        public enum Effects { ENABLE, SHOW, REQUIRE, LOCK }
    }

    public record Copy(String from, String to, Expression when) { }

    public record Check(String id, Expression valid, List<String> items, Severity severity, Set<String> on, boolean editedOnly, Message message) {
        /** Whether a failed check refuses, asks or informs. */
        public enum Severity { ERROR, CONFIRM, WARNING }
    }

    /** {@code input} values are an {@link Expression} or fixed JSON where the operation documents it. */
    public record OperationUse(String name, String operation, Map<String, Object> input, boolean onOpen, Expression when, Message unavailable) { }

    public record Effect(String id, String operation, Set<String> submissions, Expression when, Set<String> edited, Map<String, Object> input) { }

    public record Submission(String name, boolean complete, String then, boolean readOnlyAfter) { }

    public record Lifecycle(String autosave, int autosaveSeconds, boolean saveAlways, boolean readOnlyAfterSave, Message encounterText) { }

    public record Link(String to, Map<String, Expression> with, String asset, int width, int height) { }
}
