/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Indexed append/replace ledger of {@link SigPhrase}s emitted during phrase scanning, together with
 * pending unexplained words and {@code then}-step markers.
 *
 * <p>Maintains per-type and non-joint index lists so backward lookups stay O(1)/bounded even on
 * very long directions.
 *
 * @since 2026-12-25
 */
final class PhraseBuffer {

    /**
     * Position of a {@code then} separator and the number of phrases read before it.
     *
     * @param tokenIndex  int position of the {@code then} token
     * @param phraseCount int size of the phrase ledger when the step opened
     */
    record StepMark(int tokenIndex, int phraseCount) {
    }

    private final List<SigPhrase> phrases = new ArrayList<>();
    private final List<SigPhrase> phrasesView = Collections.unmodifiableList(phrases);
    /** Positions of phrases of each kind, in order, so lookups never walk back across a long text (P19). */
    private final Map<Class<?>, List<Integer>> indices = new HashMap<>();
    /** Positions of phrases other than joints, in order. */
    private final List<Integer> nonJointIndices = new ArrayList<>();
    /**
     * Words without a meaning since the last joint; they count against the direction only when a dosing phrase follows.
     */
    private final List<String> unexplained = new ArrayList<>();
    /** Position and number of phrases read at each {@code then}. */
    private final List<StepMark> steps = new ArrayList<>();
    private final List<StepMark> stepsView = Collections.unmodifiableList(steps);

    void append(SigPhrase phrase) {
        int index = phrases.size();
        phrases.add(phrase);
        indices.computeIfAbsent(phrase.getClass(), ignored -> new ArrayList<>()).add(index);
        if (!(phrase instanceof SigPhrase.Joint)) {
            nonJointIndices.add(index);
        }
    }

    void replaceLast(SigPhrase phrase) {
        replaceAt(phrases.size() - 1, phrase);
    }

    void replace(SigPhrase old, SigPhrase phrase) {
        replaceAt(phrases.lastIndexOf(old), phrase);
    }

    void dropLast() {
        while (last() instanceof SigPhrase.Joint) {
            removeLast();
        }
        removeLast();
    }

    void dropJoint() {
        if (last() instanceof SigPhrase.Joint) {
            removeLast();
        }
    }

    void leaveUnexplained(String text) {
        unexplained.add(text);
    }

    void clearUnexplained() {
        unexplained.clear();
    }

    void settleUnexplained() {
        for (String word : unexplained) {
            append(new SigPhrase.Doubtful(SigDoubt.UNKNOWN_WORD, word));
        }
        unexplained.clear();
    }

    boolean hasUnexplained() {
        return !unexplained.isEmpty();
    }

    void openStep(int tokenIndex) {
        steps.add(new StepMark(tokenIndex, phrases.size()));
    }

    List<StepMark> steps() {
        return stepsView;
    }

    boolean hasSteps() {
        return !steps.isEmpty();
    }

    List<SigPhrase> phrases() {
        return phrasesView;
    }

    List<SigPhrase> snapshot() {
        return List.copyOf(phrases);
    }

    int size() {
        return phrases.size();
    }

    SigPhrase last() {
        return phrases.isEmpty() ? null : phrases.getLast();
    }

    <T extends SigPhrase> T last(Class<T> kind) {
        int k = lastIndex(kind);
        return k < 0 ? null : kind.cast(phrases.get(k));
    }

    SigPhrase lastBeforeJoint() {
        return nonJointIndices.isEmpty() ? null : phrases.get(nonJointIndices.getLast());
    }

    boolean has(Class<? extends SigPhrase> kind) {
        List<Integer> list = indices.get(kind);
        return list != null && !list.isEmpty();
    }

    int countOf(Class<? extends SigPhrase> kind) {
        List<Integer> list = indices.get(kind);
        return list == null ? 0 : list.size();
    }

    boolean isAfter(Class<? extends SigPhrase> later, Class<? extends SigPhrase> earlier) {
        int laterIdx = lastIndex(later);
        int earlierIdx = lastIndex(earlier);
        return laterIdx >= 0 && earlierIdx >= 0 && laterIdx > earlierIdx;
    }

    List<SigPhrase> phrasesAfterLast(Class<? extends SigPhrase> kind) {
        int k = lastIndex(kind);
        return k < 0 ? List.of() : Collections.unmodifiableList(phrases.subList(k + 1, phrases.size()));
    }

    List<SigPhrase> phrasesFromLast(Class<? extends SigPhrase> kind) {
        int k = lastIndex(kind);
        return k < 0 ? List.of() : Collections.unmodifiableList(phrases.subList(k, phrases.size()));
    }

    boolean hasOneDose() {
        return countOf(Dose.class) == 1;
    }

    boolean isAfterJoint() {
        return phrases.isEmpty() || last() instanceof SigPhrase.Joint;
    }

    Dose untimedDose(boolean afterComma) {
        int k = afterComma ? phrases.size() - 2 : phrases.size() - 1;
        while (k >= 0 && (phrases.get(k) instanceof SigPhrase.Route || phrases.get(k) instanceof Site)) {
            k--;
        }
        return k >= 0 && phrases.get(k) instanceof Dose dose ? dose : null;
    }

    boolean isAddedDose() {
        int k = lastIndex(Dose.class) - 1;
        return k >= 0 && phrases.get(k) instanceof SigPhrase.Joint joint
                && (joint.link() == SigPhrase.Link.AND || joint.link() == SigPhrase.Link.THEN);
    }

    boolean hasLength() {
        int course = lastIndex(Course.class);
        return course >= 0 && course > lastIndex(Dose.class);
    }

    Course courseBeforeDose() {
        int from = has(Course.class) ? lastIndex(Dose.class) - 1 : -1;
        for (int k = from; k >= 0; k--) {
            if (phrases.get(k) instanceof SigPhrase.Joint joint && joint.link() == SigPhrase.Link.THEN) {
                return null;
            }
            if (phrases.get(k) instanceof Course course) {
                return course.eachDay() ? null : course;
            }
        }
        return null;
    }

    boolean isAwaitingSchedule() {
        int dose = lastIndex(Dose.class);
        return dose >= 0 && lastIndex(Schedule.class) < dose;
    }

    boolean isBesideCount() {
        for (int k = phrases.size() - 1; k >= 0; k--) {
            if (phrases.get(k) instanceof Dose dose) {
                return dose.unit().isCounted();
            }
            if (!(phrases.get(k) instanceof SigPhrase.Joint || phrases.get(k) instanceof Site)) {
                return false;
            }
        }
        return false;
    }

    boolean isScheduled() {
        List<Integer> list = indices.get(Schedule.class);
        if (list == null || list.isEmpty()) {
            return false;
        }
        int lastDose = lastIndex(Dose.class);
        int lastCourse = lastIndex(Course.class);
        for (int idx = list.size() - 1; idx >= 0; idx--) {
            int k = list.get(idx);
            if (k < lastDose && lastCourse < lastDose) {
                return false;
            }
            boolean length = lastCourse > k;
            Schedule schedule = (Schedule) phrases.get(k);
            boolean timeOfDay = schedule.isMoments() && !length;                   // "weekly in the morning"
            if (schedule.isOnce() || !timeOfDay) {
                return !schedule.isOnce();
            }
        }
        return false;
    }

    int daysBetweenDoses() {
        List<Integer> list = indices.get(Schedule.class);
        if (list == null || list.isEmpty()) {
            return 0;
        }
        int lastDose = lastIndex(Dose.class);
        int days = 0;
        for (int idx = list.size() - 1; idx >= 0; idx--) {
            int k = list.get(idx);
            if (k <= lastDose) {
                break;
            }
            days = Math.max(days, ((Schedule) phrases.get(k)).days());
        }
        return days;
    }

    private void replaceAt(int k, SigPhrase phrase) {
        SigPhrase old = phrases.set(k, phrase);
        if (old.getClass() != phrase.getClass()) {
            removeIndex(indices.get(old.getClass()), k);
            insertIndex(indices.computeIfAbsent(phrase.getClass(), ignored -> new ArrayList<>()), k);
            boolean wasJoint = old instanceof SigPhrase.Joint;
            boolean isJoint = phrase instanceof SigPhrase.Joint;
            if (wasJoint && !isJoint) {
                insertIndex(nonJointIndices, k);
            } else if (!wasJoint && isJoint) {
                removeIndex(nonJointIndices, k);
            }
        }
    }

    private void removeLast() {
        SigPhrase removed = phrases.removeLast();
        indices.get(removed.getClass()).removeLast();
        if (!(removed instanceof SigPhrase.Joint)) {
            nonJointIndices.removeLast();
        }
    }

    private int lastIndex(Class<? extends SigPhrase> kind) {
        List<Integer> list = indices.get(kind);
        return list == null || list.isEmpty() ? -1 : list.getLast();
    }

    private static void removeIndex(List<Integer> list, int k) {
        for (int at = list.size() - 1; at >= 0; at--) {
            if (list.get(at) == k) {
                list.remove(at);
                return;
            }
        }
    }

    private static void insertIndex(List<Integer> list, int k) {
        int at = list.size();
        while (at > 0 && list.get(at - 1) > k) {
            at--;
        }
        list.add(at, k);
    }
}
