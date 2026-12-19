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
package io.github.carlos_emr.carlos.form.structured.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable screen binding projection in layout order. Contains no patient state. */
public record FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups,
                           List<Visit> visits, int schema, List<Action> actions, Completion completion,
                           List<Mirror> mirrors, List<Reset> resets, Set<String> imageKeys,
                           Map<Integer, Completion> pageCompletion) {
    public FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups,
                        List<Visit> visits, int schema, List<Action> actions, Completion completion) {
        this(id, edition, fields, groups, visits, schema, actions, completion,
                List.of(), List.of(), Set.of(), Map.of());
    }

    /** Legacy callers construct read-only definitions with no action declarations. */
    public FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups) {
        this(id, edition, fields, groups, List.of());
    }

    public FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups,
                        List<Visit> visits) {
        this(id, edition, fields, groups, visits, 1, List.of(), new Completion(0, 0));
    }

    public FormBindings {
        fields = List.copyOf(fields);
        groups = groups.stream().map(Set::copyOf).toList();
        visits = List.copyOf(visits);
        actions = List.copyOf(actions);
        mirrors = List.copyOf(mirrors);
        resets = List.copyOf(resets);
        imageKeys = Set.copyOf(imageKeys);
        pageCompletion = Map.copyOf(pageCompletion);
    }

    /** Secondary controls reference the original field. Zero dimensions inherit the original layout. */
    public record Mirror(int page, String key, int rows, int cols, int size) {}

    /** A reset can only clear complete radio groups. It is not a grant to edit these fields. */
    public record Reset(int page, List<String> keys, String label) {
        public Reset { keys = List.copyOf(keys); }
    }

    /** An action describes an existing UI request. It never confers an operation grant. */
    public enum Action { SAVE, SAVE_EXIT, EXIT, BROWSER_PRINT }

    public record Completion(int minimumChecks, int minimumTexts, Set<String> expectedTextKeys) {
        public Completion(int minimumChecks, int minimumTexts) {
            this(minimumChecks, minimumTexts, Set.of());
        }

        public Completion { expectedTextKeys = Set.copyOf(expectedTextKeys); }
    }

    public record Visit(String date, List<String> measurements) {
        public Visit { measurements = List.copyOf(measurements); }
    }

    public enum Kind {
        TEXT, TEXTAREA, SELECT, CHECKBOX, RADIO;

        public boolean flag() {
            return this == CHECKBOX || this == RADIO;
        }
    }

    public enum ValueType { PLAIN, DATE, DECIMAL }
    public enum DateOrder { LEGACY, YEAR_FIRST }
    public enum Enter { DEFAULT, SHIFT_NEWLINE }
    public enum DoubleClick { DEFAULT, TOGGLE_TODAY }

    /** Scale and integer digit limits are both zero for unconstrained decimal input. */
    public record Semantics(ValueType valueType, int integerDigits, int scale, int maxLength,
                            boolean required, boolean emptyHint, Enter enter, DoubleClick doubleClick,
                            String invalidMessage, DateOrder dateOrder, int minYear, int maxYear) {
        public Semantics(ValueType valueType, int integerDigits, int scale, int maxLength, boolean required,
                         boolean emptyHint, Enter enter, DoubleClick doubleClick, String invalidMessage) {
            this(valueType, integerDigits, scale, maxLength, required, emptyHint, enter, doubleClick,
                    invalidMessage, DateOrder.LEGACY, 1, 9999);
        }

        public static final Semantics PLAIN = new Semantics(ValueType.PLAIN, 0, 0, 0, false, false,
                Enter.DEFAULT, DoubleClick.DEFAULT, "");
    }

    public record Field(String key, Kind kind, int page, boolean readOnly, String group,
                        List<String> optionValues, Semantics semantics) {
        public Field(String key, Kind kind, int page, boolean readOnly, String group, List<String> optionValues) {
            this(key, kind, page, readOnly, group, optionValues, Semantics.PLAIN);
        }
        public Field { optionValues = List.copyOf(optionValues); }
    }
}
