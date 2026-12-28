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

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Scanner mode, clause scope, explicit nested bracket stack, and cursor markers for
 * {@link SigPhraseScan}.
 *
 * <p>Replaces flat single-level bracket backup fields with a stack of {@link BracketFrame} values so
 * nested parentheticals restore outer clause state cleanly.
 *
 * @since 2026-12-25
 */
final class ScanState {

    /** What kind of text the reader is in, which decides what an unexpected word or number means. */
    enum Mode {
        /** A sentence or a step begins: a dose may follow, or advice. */
        OPENING,
        /** A new part begins after a comma, a bracket or {@code and}. */
        CONTINUING,
        /** Inside a dosing clause. Every number has to belong to something here. */
        DOSING,
        /** Inside a remark on the dose, such as {@code for pain}. */
        REMARK,
        /**
         * Inside a note, such as {@code see your doctor in 7 days}: nothing is a dose until
         * something clearly opens one.
         */
        NOTE
    }

    /** Saved scanner context interrupted by an opening bracket. */
    private record BracketFrame(Mode mode, boolean conditional, boolean negated, boolean started, boolean restating) {
    }

    private final Deque<BracketFrame> brackets = new ArrayDeque<>();

    private int position;
    private int noteStart;
    private Mode mode = Mode.OPENING;
    private boolean conditional;
    private boolean negated;
    private boolean inName;
    private boolean started;
    private boolean afterThen;
    private boolean afterPreposition;
    private int doseExpectedAt = -1;
    private int dosingEnd = -1;
    /** A number among unknown words at the start of a sentence; it counts against the direction when a dose follows. */
    private int numberInName = -1;
    private boolean ofLiquid;

    void moveTo(int i) {
        position = i;
    }

    int position() {
        return position;
    }

    Mode mode() {
        return mode;
    }

    boolean isIn(Mode first, Mode second) {
        return mode == first || mode == second;
    }

    void enter(Mode next) {
        mode = next;
    }

    void enterDosingUnlessNote() {
        mode = mode == Mode.NOTE ? Mode.NOTE : Mode.DOSING;
    }

    void open() {
        mode = Mode.OPENING;
        conditional = false;
        negated = false;
    }

    private void openNote(boolean isConditional, boolean isNegated) {
        noteStart = position;
        mode = Mode.NOTE;
        conditional = isConditional;
        negated = isNegated;
        inName = false;
    }

    void openNegatedNote() {
        openNote(false, true);
    }

    void openConditionalNote() {
        openNote(true, false);
    }

    void openAdvisoryNote() {
        openNote(false, false);
    }

    void openNegatedNotePreservingCondition() {
        openNote(conditional, true);
    }

    void openNameNote() {
        openNote(false, false);
        inName = true;
    }

    int noteStart() {
        return noteStart;
    }

    boolean isInNameNote() {
        return mode == Mode.NOTE && inName;
    }

    boolean isInName() {
        return mode == Mode.NOTE && inName && !started;
    }

    void beginPart(Mode next) {
        conditional = mode == Mode.NOTE && conditional;
        negated = false;
        mode = next;
    }

    void endCondition() {
        conditional = false;
        mode = Mode.DOSING;
    }

    boolean isConditional() {
        return conditional;
    }

    boolean isNegated() {
        return negated;
    }

    boolean isPrescribed() {
        return !negated && !conditional;
    }

    void endNegation() {
        negated = false;
        mode = Mode.DOSING;
    }

    void openBracket(boolean scheduled) {
        brackets.push(new BracketFrame(mode, conditional, negated, started, scheduled));
    }

    void closeBracket() {
        if (brackets.isEmpty()) {
            mode = Mode.DOSING;
            conditional = false;
            negated = false;
            return;
        }
        BracketFrame frame = brackets.pop();
        boolean opened = started && !frame.started();                          // "2 fingertip units (1 g) BID"
        mode = frame.mode() == Mode.NOTE && !opened ? Mode.NOTE : Mode.DOSING;
        conditional = frame.conditional();
        negated = frame.negated();
    }

    boolean isInBracket() {
        return !brackets.isEmpty();
    }

    boolean isRestating() {
        return !brackets.isEmpty() && brackets.peek().restating();
    }

    boolean hasStarted() {
        return started;
    }

    void markStarted() {
        started = true;
    }

    boolean isAfterThen() {
        return afterThen;
    }

    void markAfterThen() {
        afterThen = true;
    }

    void endThen() {
        afterThen = false;
    }

    boolean isAfterPreposition() {
        return afterPreposition;
    }

    void setAfterPreposition(boolean value) {
        afterPreposition = value;
    }

    void expectDoseAt(int i) {
        doseExpectedAt = i;
    }

    boolean isDoseExpectedAt(int i) {
        return doseExpectedAt == i;
    }

    void markDosingEnd(int next) {
        dosingEnd = next;
    }

    boolean isRightAfterDosing(int i) {
        return dosingEnd == i;
    }

    void leaveNumberInName(int i) {
        numberInName = numberInName < 0 ? i : numberInName;
    }

    int numberInName() {
        return numberInName;
    }

    void clearNumberInName() {
        numberInName = -1;
    }

    void nameLiquid() {
        ofLiquid = true;
    }

    boolean isOfLiquid() {
        return ofLiquid;
    }
}
