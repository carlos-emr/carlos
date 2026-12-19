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
package io.github.carlos_emr.carlos.form.structured.row;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** EPDS has four controls per nullable integer, not four independent checkbox columns. */
final class NativeAntenatalScreening {
    private NativeAntenatalScreening() {}

    private static final String EPDS = "ar2_EPDSscore";
    private static final String TWEAK = "pg1_tweakScore_2";
    private static final String DRINKS = "ar2_tweakT";
    private static final List<String> QUESTIONS = List.of("ar2_tweakW", "ar2_tweakE", "ar2_tweakA", "ar2_tweakK");
    static final Set<String> OUTPUTS = Set.of(EPDS, TWEAK);
    static final List<Set<String>> GROUPS;
    static final Map<String, String> CODES;
    static final List<Map<String, Object>> SCORES;

    static {
        var groups = new ArrayList<Set<String>>();
        var codes = new HashMap<String, String>();
        var terms = new ArrayList<Map<String, Object>>();
        for (int number = 1; number <= 10; number++) {
            var name = epds(number);
            groups.add(Set.of(name, name + "_2", name + "_3", name + "_4"));
            for (int index = 0; index < 4; index++) {
                String key = index == 0 ? name : name + "_" + (index + 1);
                int score = number == 3 || number >= 5 ? 3 - index : index;
                codes.put(key, Integer.toString(score));
                terms.add(Map.of("key", key, "weight", score));
            }
        }
        GROUPS = List.copyOf(groups);
        CODES = Map.copyOf(codes);
        var tweak = new ArrayList<Map<String, Object>>();
        tweak.add(Map.of("key", DRINKS, "above", 2, "weight", 2));
        for (var question : QUESTIONS) {
            tweak.add(Map.of("key", question, "equals", "Yes", "weight", weight(question)));
        }
        SCORES = List.of(Map.of("output", EPDS, "terms", List.copyOf(terms)),
                Map.of("output", TWEAK, "terms", List.copyOf(tweak)));
    }

    private static int weight(String key) { return QUESTIONS.getFirst().equals(key) ? 2 : 1; }

    private static String epds(int number) { return "ar2_EPDS" + number; }

    static boolean valid(String key, String value) {
        if (value == null || value.isEmpty()) return true;
        if (EPDS.equals(key)) return value.matches("[0-9]|[12][0-9]|30");
        if (TWEAK.equals(key)) return value.matches("[0-7]");
        if (!DRINKS.equals(key)) return true;
        if (!value.matches("[0-9]+")) return false;
        try {
            return Integer.parseInt(value) >= 0;
        } catch (NumberFormatException overflow) {
            return false;
        }
    }

    /** Only an edit to the source questions can change an imported score. Verify any browser total independently. */
    static void apply(Map<String, String> edits, Map<String, String> candidate) {
        boolean epdsChanged = false;
        for (int i = 0; i < GROUPS.size(); i++) {
            var keys = GROUPS.get(i);
            if (keys.stream().noneMatch(edits::containsKey)) continue;
            epdsChanged = true;
            String answer = null;
            String name = epds(i + 1);
            for (var key : keys) {
                if (!edits.containsKey(key)) continue;
                String value = edits.get(key);
                if ("on".equals(value) && answer == null) answer = CODES.get(key);
                else if (!"".equals(value)) throw new IllegalArgumentException("Conflicting screening choices");
            }
            // A sparse unchecked post for an already-unchecked answer must not erase a different stored choice.
            String old = candidate.get(name);
            if (answer != null || keys.stream().anyMatch(k -> edits.containsKey(k) && CODES.get(k).equals(old))) {
                candidate.put(name, answer);
            } else if (old != null && !old.matches("[0-3]")) {
                throw new IllegalArgumentException("Choose a replacement for the unrecognized EPDS answer");
            }
        }
        if (epdsChanged) {
            int total = 0;
            for (int i = 1; i <= GROUPS.size(); i++) {
                String value = candidate.get(epds(i));
                if (value == null) continue;
                if (!value.matches("[0-3]")) throw new IllegalArgumentException("Unrecognized EPDS answer");
                total += Integer.parseInt(value);
            }
            score(edits, candidate, EPDS, EPDS, total);
        } else if (edits.containsKey(EPDS)) throw new IllegalArgumentException("EPDS answers unchanged");

        if (edits.containsKey(DRINKS) || QUESTIONS.stream().anyMatch(edits::containsKey)) {
            var drinks = candidate.get(DRINKS);
            if (!valid(DRINKS, drinks)) throw new IllegalArgumentException("Invalid drink count");
            int total = 0;
            if (drinks != null && !drinks.isEmpty()) {
                int count = Integer.parseInt(drinks);
                if (count > 2) total = 2;
                if (edits.containsKey(DRINKS)) candidate.put(DRINKS, Integer.toString(count));
            } else if (edits.containsKey(DRINKS)) candidate.put(DRINKS, null);
            for (var key : QUESTIONS) {
                var value = candidate.get(key);
                if ("Yes".equalsIgnoreCase(value)) total += weight(key);
                else if (value != null && !value.isEmpty() && !"No".equalsIgnoreCase(value)) {
                    throw new IllegalArgumentException("Unrecognized TWEAK answer");
                }
            }
            score(edits, candidate, TWEAK, "pg1_tweakScore", total);
        } else if (edits.containsKey(TWEAK)) throw new IllegalArgumentException("TWEAK answers unchanged");
    }

    private static void score(Map<String, String> edits, Map<String, String> candidate,
                              String key, String column, int total) {
        var score = Integer.toString(total);
        if (edits.containsKey(key) && !score.equals(edits.get(key))) {
            throw new IllegalArgumentException("Screening total differs from recorded answers");
        }
        candidate.put(column, score);
    }
}
