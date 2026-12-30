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

import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;

import java.util.List;
import java.util.Set;

/**
 * Facade over the three distinct parts of one direction scan: {@link SigReaders} (bound
 * sub-parsers), {@link PhraseBuffer} (indexed emitted phrases and unexplained words), and
 * {@link ScanState} (mode, clause scope, nested bracket stack, and cursor markers).
 *
 * <p>{@link SigPhraseParser} moves through the tokens once, from left to right. Its rules read a
 * phrase with the parsers exposed here, {@link #add} it, and advance the {@link Mode} for the text
 * that follows.
 *
 * @since 2026-12-22
 */
final class SigPhraseScan {

    /** What a rule answers when it does not know the text at a position. */
    static final int NOT_MINE = -1;

    /** A larger number after a name is the strength: {@code Metformin 500. 1 tab BID}. */
    private static final ExactAmount MOST_COUNTED = ExactAmount.of(20);

    /** After one of these the words before it belonged to a dose, so that they should have been understood. */
    private static final Set<Class<? extends SigPhrase>> PART_OF_A_DOSE = Set.of(Dose.class, Schedule.class,
            Course.class, SigPhrase.DoseCount.class, SigPhrase.Doubtful.class, SigPhrase.Maximum.class,
            SigPhrase.StartDay.class);

    private final SigReaders readers;
    private final PhraseBuffer buffer = new PhraseBuffer();
    private final ScanState state = new ScanState();
    private boolean rateRange;

    final SigTokens tokens;
    final ProductForm product;
    final AmountParser amounts;
    final ScheduleParser schedules;
    final SiteParser sites;
    final CycleParser cycles;
    final CourseParser courses;
    final EventLengthParser eventLengths;
    final EventDoseParser events;
    final DoseParser doses;
    final DoseSumParser sums;
    final AlternatingDoseParser alternatingDoses;
    final SupplyParser supplies;
    final AsideAmountParser asides;
    final NoteTimingParser timings;
    final NoteParser notes;
    /** Reads conditions, changes and days that are left out. */
    final ConditionParser conditions;

    /**
     * Starts reading a direction.
     *
     * @param tokens  SigTokens the direction
     * @param product ProductForm the product's form
     */
    SigPhraseScan(SigTokens tokens, ProductForm product) {
        this.readers = new SigReaders(tokens, product);
        this.tokens = readers.tokens;
        this.product = readers.product;
        this.amounts = readers.amounts;
        this.schedules = readers.schedules;
        this.sites = readers.sites;
        this.cycles = readers.cycles;
        this.courses = readers.courses;
        this.eventLengths = readers.eventLengths;
        this.events = readers.events;
        this.doses = readers.doses;
        this.sums = readers.sums;
        this.alternatingDoses = readers.alternatingDoses;
        this.supplies = readers.supplies;
        this.asides = readers.asides;
        this.timings = readers.timings;
        this.notes = readers.notes;
        this.conditions = readers.conditions;
    }

    // ---- phrases

    void add(SigPhrase phrase) {
        int numInName = state.numberInName();
        if (phrase instanceof Dose && numInName >= 0) {
            buffer.append(new SigPhrase.Doubtful(SigDoubt.UNREAD_NUMBER, tokens.originalWord(numInName)));
            state.clearNumberInName();
        }
        if (phrase instanceof SigPhrase.Joint joint) {
            buffer.clearUnexplained();
            if (joint.link() == SigPhrase.Link.STOP && !isCountInName()) {
                state.clearNumberInName();
            }
        } else if (PART_OF_A_DOSE.contains(phrase.getClass())) {
            buffer.settleUnexplained();
        }
        if (!(phrase instanceof SigPhrase.Joint && phrase.equals(buffer.last()))) {
            buffer.append(phrase);                                                 // "((((" is one joint
        }
        state.setAfterPreposition(phrase instanceof SigPhrase.AsNeeded || phrase instanceof SigPhrase.OnCondition);
        if (phrase instanceof Dose) {
            state.markStarted();
        }
    }

    void doubt(SigDoubt why, int i) {
        add(new SigPhrase.Doubtful(why, tokens.originalWord(i)));
    }

    /** Quote the whole unresolved phrase, including the verb, in the card's existing unread-text notice. */
    void doubt(SigDoubt why, int from, int next) {
        add(new SigPhrase.Doubtful(why, tokens.span(from, next).words()));
    }

    void recordWithheld(SigDoubt why, String text) {
        buffer.append(new SigPhrase.Doubtful(why, text));
    }

    void doubtChange(int i) {
        boolean other = conditions.namesFrequency(i, buffer.last(Schedule.class));
        doubt(other ? SigDoubt.FREQUENCY_CHANGE : SigDoubt.DOSE_CHANGE, i);
    }

    void doubtExtraDose(int i) {
        boolean other = conditions.namesFrequency(i, buffer.last(Schedule.class));
        doubt(other ? SigDoubt.EXTRA_DOSE_AT_A_TIME : SigDoubt.EXTRA_DOSE, i);
    }

    void join(SigPhrase.Link link) {
        int i = state.position();
        // Keep the source of a possible new course. Bound the quote even for long run-on directions.
        boolean candidate = link == SigPhrase.Link.AND && has(Course.class) && tokens.is(i, "and", "&");
        int end = Math.min(tokens.sentenceEnd(i), i + 12);
        add(new SigPhrase.Joint(link, candidate && end > i ? tokens.span(i, end) : null));
    }

    void leaveUnexplained(int i) {
        buffer.leaveUnexplained(tokens.originalWord(i));
    }

    void replaceLast(SigPhrase phrase) {
        buffer.replaceLast(phrase);
    }

    void replace(SigPhrase old, SigPhrase phrase) {
        buffer.replace(old, phrase);
    }

    Dose firstDose() {
        return readers.firstDose();
    }

    boolean isAfterComma() {
        return state.mode() == Mode.CONTINUING && buffer.last() instanceof SigPhrase.Joint joint
                && joint.link() == SigPhrase.Link.COMMA;
    }

    boolean hasUnexplained() {
        return buffer.hasUnexplained();
    }

    Dose untimedDose() {
        return buffer.untimedDose(isAfterComma());
    }

    boolean isAddedDose() {
        return buffer.isAddedDose();
    }

    boolean hasLength() {
        return buffer.hasLength();
    }

    Course courseBeforeDose() {
        return buffer.courseBeforeDose();
    }

    boolean isAwaitingSchedule() {
        return buffer.isAwaitingSchedule();
    }

    void dropLast() {
        buffer.dropLast();
    }

    void dropJoint() {
        buffer.dropJoint();
    }

    <T extends SigPhrase> T last(Class<T> kind) {
        return buffer.last(kind);
    }

    List<SigPhrase> phrases() {
        return buffer.phrases();
    }

    List<SigPhrase> phraseSnapshot() {
        return buffer.snapshot();
    }

    int phraseCount() {
        return buffer.size();
    }

    int countOf(Class<? extends SigPhrase> kind) {
        return buffer.countOf(kind);
    }

    boolean isAfter(Class<? extends SigPhrase> later, Class<? extends SigPhrase> earlier) {
        return buffer.isAfter(later, earlier);
    }

    List<SigPhrase> phrasesAfterLast(Class<? extends SigPhrase> kind) {
        return buffer.phrasesAfterLast(kind);
    }

    List<SigPhrase> phrasesFromLast(Class<? extends SigPhrase> kind) {
        return buffer.phrasesFromLast(kind);
    }

    SigPhrase last() {
        return buffer.last();
    }

    SigPhrase lastBeforeJoint() {
        return buffer.lastBeforeJoint();
    }

    boolean isBesideCount() {
        return buffer.isBesideCount();
    }

    boolean isScheduled() {
        return buffer.isScheduled();
    }

    int daysBetweenDoses() {
        return buffer.daysBetweenDoses();
    }

    boolean isAfterJoint() {
        return buffer.isAfterJoint();
    }

    boolean has(Class<? extends SigPhrase> kind) {
        return buffer.has(kind);
    }

    boolean hasOneDose() {
        return buffer.hasOneDose();
    }

    // ---- steps

    void openStep(int i) {
        buffer.openStep(i);
        state.markAfterThen();
    }

    void startNextStep(int i) {
        join(SigPhrase.Link.THEN);
        openStep(i);
        open();
    }

    List<PhraseBuffer.StepMark> steps() {
        return buffer.steps();
    }

    boolean hasSteps() {
        return buffer.hasSteps();
    }

    // ---- where the reader is

    void moveTo(int i) {
        state.moveTo(i);
    }

    Mode mode() {
        return state.mode();
    }

    boolean isIn(Mode first, Mode second) {
        return state.isIn(first, second);
    }

    void enter(Mode next) {
        state.enter(next);
    }

    void enterDosingUnlessNote() {
        state.enterDosingUnlessNote();
    }

    void enterOpenRemark() {
        state.enter(Mode.REMARK);
        state.setAfterPreposition(true);
    }

    void resumeDosingAfterThen() {
        state.endThen();
        state.enter(Mode.DOSING);
    }

    void open() {
        state.open();
    }

    void openNegatedNote() {
        state.openNegatedNote();
    }

    void openConditionalNote() {
        state.openConditionalNote();
    }

    void openAdvisoryNote() {
        state.openAdvisoryNote();
    }

    void openNegatedNotePreservingCondition() {
        state.openNegatedNotePreservingCondition();
    }

    void doubtAndOpenNegatedNote(SigDoubt why, int i) {
        doubt(why, i);
        state.openNegatedNote();
    }

    int noteStart() {
        return state.noteStart();
    }

    void leaveNumberInName(int i) {
        state.leaveNumberInName(i);
    }

    /** {@code Metformin 3. 1 tab BID}: a small number right before the full stop may be a count or part of the dose. */
    private boolean isCountInName() {
        int numInName = state.numberInName();
        return numInName >= 0 && numInName == state.position() - 1
                && !tokens.at(numInName).value().isAbove(MOST_COUNTED);
    }

    void nameLiquid() {
        state.nameLiquid();
    }

    boolean isOfLiquid() {
        return state.isOfLiquid();
    }

    void openNameNote() {
        state.openNameNote();
    }

    boolean isInNameNote() {
        return state.isInNameNote();
    }

    boolean isInName() {
        return state.isInName();
    }

    void beginPart(Mode next) {
        state.beginPart(next);
    }

    void endCondition() {
        state.endCondition();
    }

    boolean isConditional() {
        return state.isConditional();
    }

    boolean isNegated() {
        return state.isNegated();
    }

    boolean isPrescribed() {
        return state.isPrescribed();
    }

    void endNegation() {
        state.endNegation();
    }

    void openBracket() {
        state.openBracket(buffer.isScheduled());
    }

    void closeBracket() {
        state.closeBracket();
    }

    boolean isInBracket() {
        return state.isInBracket();
    }

    boolean isRestating() {
        return state.isRestating() && !buffer.hasUnexplained();
    }

    boolean hasStarted() {
        return state.hasStarted();
    }

    boolean isAfterThen() {
        return state.isAfterThen();
    }

    void endThen() {
        state.endThen();
    }

    boolean isAfterPreposition() {
        return state.isAfterPreposition();
    }

    void openRemark() {
        state.setAfterPreposition(true);
    }

    void expectDoseAt(int i) {
        state.expectDoseAt(i);
    }

    boolean isDoseExpectedAt(int i) {
        return state.isDoseExpectedAt(i);
    }

    boolean isAfterFrequencyOrLength() {
        SigPhrase last = buffer.last();
        return state.mode() == Mode.DOSING && (last instanceof Schedule || last instanceof Course
                || last instanceof SigPhrase.Dispensed || last instanceof SigPhrase.WithMeals);
    }

    boolean isUnknownWord(int i) {
        return readers.isUnknownWord(i);
    }

    // ---- what a rule does with what it read

    /**
     * A range is normally counted at its highest use. That loses the other end for comparison
     * with a prohibition, so ask for clarification when a range and a warning occur together.
     */
    void checkRateRange(int from, PhraseMatch<Schedule> match) {
        if (!match.phrase().isRate()) {
            return;
        }
        for (int at = from; at < match.next(); at++) {
            if (tokens.is(at, "-", "or", "to", "between")
                    || tokens.is(at, "/") && tokens.in(at + 1, SigVocabulary.SCHEDULE_CODES)) {
                rateRange = true;
                break;
            }
        }
        if (rateRange && has(SigPhrase.ExcludedFrequency.class)) {
            doubt(SigDoubt.CONFLICTING_FREQUENCIES, from);
        }
    }

    int dosing(PhraseMatch<? extends SigPhrase> match) {
        return match == null ? NOT_MINE : dosing(match.phrase(), match.next());
    }

    int dosing(SigPhrase phrase, int next) {
        if (next > 0) {
            add(phrase);
            state.enter(Mode.DOSING);
            state.markDosingEnd(next);
        }
        return next;
    }

    boolean isRightAfterDosing(int i) {
        return state.isRightAfterDosing(i);
    }

    int note(int i) {
        state.openNegatedNote();
        return i + 1;
    }
}
