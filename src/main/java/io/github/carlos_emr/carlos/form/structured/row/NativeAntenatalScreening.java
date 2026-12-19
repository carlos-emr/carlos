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
import java.util.Objects;
import java.util.Set;

/** EPDS has four controls per nullable integer, not four independent checkbox columns. */
final class NativeAntenatalScreening {
    private static final String SCORE_WEIGHT = "weight";
    private static final String ANSWER_PATTERN = "[0-3]";

    private NativeAntenatalScreening() {}

    private static final String EPDS = "ar2_EPDSscore";
    private static final String TWEAK_COLUMN = "pg1_tweakScore";
    private static final String TWEAK = TWEAK_COLUMN + "_2";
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
                terms.add(Map.of("key", key, SCORE_WEIGHT, score));
            }
        }
        GROUPS = List.copyOf(groups);
        CODES = Map.copyOf(codes);
        var tweak = new ArrayList<Map<String, Object>>();
        tweak.add(Map.of("key", DRINKS, "above", 2, SCORE_WEIGHT, 2));
        for (var question : QUESTIONS) {
            tweak.add(Map.of("key", question, "equals", "Yes", SCORE_WEIGHT, weight(question)));
        }
        SCORES = List.of(Map.of("output", EPDS, "terms", List.copyOf(terms)),
                Map.of("output", TWEAK, "terms", List.copyOf(tweak)));
    }

    private static int weight(String key) { return QUESTIONS.getFirst().equals(key) ? 2 : 1; }

    private static String epds(int number) { return "ar2_EPDS" + number; }

    private record Total(int points, int answered) {
        String text(String blank) {
            return answered == 0 ? blank : Integer.toString(points);
        }

        boolean consistent(String stored, int size) {
            // Older charts may contain a summary without the individual answers.
            return answered < size || Integer.toString(points).equals(stored);
        }
    }

    static boolean validStored(String key, String value, Map<String, String> raw) {
        if (value == null || value.isEmpty()) return true;
        if (CODES.containsKey(key)) return value.matches(ANSWER_PATTERN);
        if (QUESTIONS.contains(key)) return "Yes".equalsIgnoreCase(value) || "No".equalsIgnoreCase(value);
        if (DRINKS.equals(key)) return validDrinks(value);
        try {
            if (EPDS.equals(key)) {
                return value.matches("\\d|[12]\\d|30") && epdsTotal(raw).consistent(value, GROUPS.size());
            }
            if (TWEAK_COLUMN.equals(key) || TWEAK.equals(key)) {
                return value.matches("[0-7]") && tweakTotal(raw).consistent(value, QUESTIONS.size() + 1);
            }
            return true;
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    private static boolean validDrinks(String value) {
        if (value == null || value.isEmpty()) return true;
        if (!value.matches("\\d+")) return false;
        try {
            return Integer.parseInt(value) >= 0;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    /** Only an edit to the source questions can change an imported score. Verify any browser total independently. */
    static void apply(Map<String, String> edits, Map<String, String> original, Map<String, String> candidate) {
        if (edits.containsKey(TWEAK_COLUMN) && !validStored(TWEAK_COLUMN, candidate.get(TWEAK_COLUMN), candidate)) {
            throw new IllegalArgumentException("Review the TWEAK total against the recorded answers");
        }
        applyEpds(edits, candidate);
        applyTweak(edits, original, candidate);
    }

    private static void applyEpds(Map<String, String> edits, Map<String, String> candidate) {
        boolean touched = false;
        boolean changed = false;
        for (int i = 0; i < GROUPS.size(); i++) {
            var keys = GROUPS.get(i);
            if (keys.stream().noneMatch(edits::containsKey)) continue;
            touched = true;
            String name = epds(i + 1);
            String old = candidate.get(name);
            String answer = answer(edits, keys, old);
            if (!Objects.equals(answer, old)) {
                candidate.put(name, answer);
                changed = true;
            }
        }
        if (!changed) {
            verifyUnchanged(edits, EPDS, candidate.get(EPDS), touched);
            return;
        }
        score(edits, candidate, EPDS, EPDS, epdsTotal(candidate).text(null));
    }

    private static Total epdsTotal(Map<String, String> candidate) {
        int total = 0;
        int answered = 0;
        for (int i = 1; i <= GROUPS.size(); i++) {
            String value = candidate.get(epds(i));
            if (value == null) continue;
            if (!value.matches(ANSWER_PATTERN)) throw new IllegalArgumentException("Unrecognized EPDS answer");
            answered++;
            total += Integer.parseInt(value);
        }
        // A zero-valued choice is an answer. An empty set of choices has no score.
        return new Total(total, answered);
    }

    private static String answer(Map<String, String> edits, Set<String> keys, String old) {
        String selected = null;
        for (var key : keys) {
            if (!edits.containsKey(key)) continue;
            String value = edits.get(key);
            if ("on".equals(value) && selected == null) selected = CODES.get(key);
            else if (!"".equals(value)) throw new IllegalArgumentException("Conflicting screening choices");
        }
        if (selected != null) return selected;
        if (old != null && !old.matches(ANSWER_PATTERN)) {
            throw new IllegalArgumentException("Choose a replacement for the unrecognized EPDS answer");
        }
        // A sparse unchecked post for a different radio must not erase the stored choice.
        return keys.stream().anyMatch(k -> edits.containsKey(k) && CODES.get(k).equals(old)) ? null : old;
    }

    private static void applyTweak(Map<String, String> edits, Map<String, String> original,
                                   Map<String, String> candidate) {
        boolean touched = edits.containsKey(DRINKS) || QUESTIONS.stream().anyMatch(edits::containsKey);
        var drinks = candidate.get(DRINKS);
        if (edits.containsKey(DRINKS)) {
            if (!validDrinks(drinks)) throw new IllegalArgumentException("Invalid drink count");
            drinks = drinks == null || drinks.isEmpty() ? null : Integer.toString(Integer.parseInt(drinks));
            candidate.put(DRINKS, drinks);
        }
        boolean changed = !Objects.equals(drinks, original.get(DRINKS));
        for (var key : QUESTIONS) {
            if (!edits.containsKey(key)) continue;
            var old = original.get(key);
            if (Objects.toString(old, "").equalsIgnoreCase(Objects.toString(candidate.get(key), ""))) {
                candidate.put(key, old);
            } else {
                changed = true;
            }
        }
        if (!changed) {
            verifyUnchanged(edits, TWEAK, candidate.get(TWEAK_COLUMN), touched);
            return;
        }
        // The legacy TWEAK output is a text column, unlike the nullable EPDS integer.
        score(edits, candidate, TWEAK, TWEAK_COLUMN, tweakTotal(candidate).text(""));
    }

    private static Total tweakTotal(Map<String, String> candidate) {
        String drinks = candidate.get(DRINKS);
        if (!validDrinks(drinks)) throw new IllegalArgumentException("Invalid drink count");
        int answered = drinks != null && !drinks.isEmpty() ? 1 : 0;
        int total = answered > 0 && Integer.parseInt(drinks) > 2 ? 2 : 0;
        for (var key : QUESTIONS) {
            var value = candidate.get(key);
            if (value == null || value.isEmpty()) continue;
            answered++;
            if ("Yes".equalsIgnoreCase(value)) total += weight(key);
            else if (!"No".equalsIgnoreCase(value)) throw new IllegalArgumentException("Unrecognized TWEAK answer");
        }
        return new Total(total, answered);
    }

    private static void verifyUnchanged(Map<String, String> edits, String key, String stored, boolean touched) {
        if (edits.containsKey(key) && (!touched || !Objects.toString(stored, "").equals(edits.get(key)))) {
            throw new IllegalArgumentException("Screening answers unchanged");
        }
    }

    private static void score(Map<String, String> edits, Map<String, String> candidate,
                              String key, String column, String value) {
        if (edits.containsKey(key) && !Objects.toString(value, "").equals(edits.get(key))) {
            throw new IllegalArgumentException("Screening total differs from recorded answers");
        }
        candidate.put(column, value);
    }
}
