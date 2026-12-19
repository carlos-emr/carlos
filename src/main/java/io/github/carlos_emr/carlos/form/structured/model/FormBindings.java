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

/**
 * Immutable screen bindings in layout order. The projection contains no patient answers.
 * @param id package identifier
 * @param edition exact storage-compatible edition
 * @param fields canonical controls, once per submitted key
 * @param groups mutually exclusive choices
 * @param visits dated measurement sets
 * @param schema binding version, 1 for historical display or 2 for action declarations
 * @param actions operations the screen offers, subject to authorization
 * @param completion form-wide thresholds
 * @param mirrors extra appearances of canonical controls
 * @param resets group reset commands
 * @param imageKeys required package image paths
 * @param pageCompletion additional thresholds keyed by one-based page number
 * @since 2026-12-19
 */
public record FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups,
                           List<Visit> visits, int schema, List<Action> actions, Completion completion,
                           List<Mirror> mirrors, List<Reset> resets, Set<String> imageKeys,
                           Map<Integer, Completion> pageCompletion) {
    /** A layout without mirrors, resets, images or page-specific completion rules. */
    public FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups,
                        List<Visit> visits, int schema, List<Action> actions, Completion completion) {
        this(id, edition, fields, groups, visits, schema, actions, completion,
                List.of(), List.of(), Set.of(), Map.of());
    }

    /** A schema 1 display with no visits, actions or completion requirements. */
    public FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups) {
        this(id, edition, fields, groups, List.of());
    }

    /** A schema 1 display with dated visits, no actions and zero completion thresholds. */
    public FormBindings(String id, String edition, List<Field> fields, List<Set<String>> groups,
                        List<Visit> visits) {
        this(id, edition, fields, groups, visits, 1, List.of(), new Completion(0, 0));
    }

    /** Snapshot collections, including the individual choice groups, to protect the verified mapping. */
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

    /**
     * A second display on a one-based page, sharing the original answer. Rows count lines,
     * cols and size count characters. A zero dimension inherits the original setting.
     */
    public record Mirror(int page, String key, int rows, int cols, int size) {}

    /** A reset can only clear complete radio groups. It is not a grant to edit these fields. */
    public record Reset(int page, List<String> keys, String label) {
        public Reset { keys = List.copyOf(keys); }
    }

    /** An action describes an existing UI request. It never confers an operation grant. */
    public enum Action { SAVE, SAVE_EXIT, EXIT, BROWSER_PRINT }

    /**
     * Minimum selected answers and nonblank text controls in the applicable scope, zero for no minimum.
     * A complete choice group counts once. Each expected text key must also have a nonblank value.
     */
    public record Completion(int minimumChecks, int minimumTexts, Set<String> expectedTextKeys) {
        /** Apply counts alone, without requiring particular text keys. */
        public Completion(int minimumChecks, int minimumTexts) {
            this(minimumChecks, minimumTexts, Set.of());
        }

        public Completion { expectedTextKeys = Set.copyOf(expectedTextKeys); }
    }

    /** Field keys for one visit date and the measurements requiring that date. */
    public record Visit(String date, List<String> measurements) {
        public Visit { measurements = List.copyOf(measurements); }
    }

    /** Storage shape of an answer, independent of its visual styling. */
    public enum Kind {
        TEXT, TEXTAREA, SELECT, CHECKBOX, RADIO;

        /** @return true for a nullable Boolean selection, false for a scalar answer */
        public boolean flag() {
            return this == CHECKBOX || this == RADIO;
        }
    }

    /** Validation applied to a scalar answer. */
    public enum ValueType { PLAIN, DATE, DECIMAL }
    /** Legacy accepts day-first or ISO dates. Year-first uses a slash separator. */
    public enum DateOrder { LEGACY, YEAR_FIRST }
    /** SHIFT_NEWLINE permits a line break only with Shift and Enter. */
    public enum Enter { DEFAULT, SHIFT_NEWLINE }
    /** TOGGLE_TODAY clears a populated field. SET_TODAY always assigns the clinic date. */
    public enum DoubleClick { DEFAULT, TOGGLE_TODAY, SET_TODAY }

    /**
     * @param valueType scalar validation mode
     * @param integerDigits maximum digits before the point, zero for an unconstrained decimal
     * @param scale exact fractional digits, zero with unconstrained decimals
     * @param maxLength maximum UTF-16 code units, zero for no declared limit
     * @param required whether a response is mandatory
     * @param emptyHint whether an unanswered choice should show a visual hint
     * @param enter keyboard behavior
     * @param doubleClick mouse shortcut
     * @param invalidMessage custom validation text, empty for the host message
     * @param dateOrder input date format
     * @param minYear inclusive earliest calendar year
     * @param maxYear inclusive latest calendar year
     */
    public record Semantics(ValueType valueType, int integerDigits, int scale, int maxLength,
                            boolean required, boolean emptyHint, Enter enter, DoubleClick doubleClick,
                            String invalidMessage, DateOrder dateOrder, int minYear, int maxYear) {
        /** Default to legacy dates and the full year range 1 through 9999. */
        public Semantics(ValueType valueType, int integerDigits, int scale, int maxLength, boolean required,
                         boolean emptyHint, Enter enter, DoubleClick doubleClick, String invalidMessage) {
            this(valueType, integerDigits, scale, maxLength, required, emptyHint, enter, doubleClick,
                    invalidMessage, DateOrder.LEGACY, 1, 9999);
        }

        /** Optional plain text with no declared length limit, hints or special shortcuts. */
        public static final Semantics PLAIN = new Semantics(ValueType.PLAIN, 0, 0, 0, false, false,
                Enter.DEFAULT, DoubleClick.DEFAULT, "");
    }

    /**
     * @param key canonical answer key
     * @param kind answer storage shape
     * @param page one-based page of the original control
     * @param readOnly whether the clinician can only view this control
     * @param group exclusive choice identifier, null for an independent answer
     * @param optionValues ordered stored codes for a select, otherwise empty
     * @param semantics constraints and interaction rules
     */
    public record Field(String key, Kind kind, int page, boolean readOnly, String group,
                        List<String> optionValues, Semantics semantics) {
        /** Use {@link Semantics#PLAIN} when no scalar constraints are declared. */
        public Field(String key, Kind kind, int page, boolean readOnly, String group, List<String> optionValues) {
            this(key, kind, page, readOnly, group, optionValues, Semantics.PLAIN);
        }
        public Field { optionValues = List.copyOf(optionValues); }
    }
}
