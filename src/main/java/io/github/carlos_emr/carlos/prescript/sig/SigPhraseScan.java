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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where the reader of one direction stands: the phrases read so far and the kind of text it is in.
 *
 * <p>{@link SigPhraseParser} moves through the tokens once, from left to right. Its rules read a
 * phrase with one of the parsers held here, {@link #add} it and set the {@link Mode} for the text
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
    final NoteParser notes;
    /** Reads conditions, changes and days that are left out. */
    final ConditionParser conditions;

    private final List<SigPhrase> phrases = new ArrayList<>();
    /** Positions of phrases of each kind, in order, so lookups never walk back across a long text (P19). */
    private final Map<Class<?>, List<Integer>> indices = new HashMap<>();
    /** Positions of phrases other than joints, in order. */
    private final List<Integer> nonJointIndices = new ArrayList<>();
    /**
     * Words without a meaning since the last joint; they count against the direction only when a dosing phrase follows.
     */
    private final List<String> unexplained = new ArrayList<>();
    /** Position and number of phrases read at each {@code then}. */
    private final List<int[]> steps = new ArrayList<>();

    private int position;
    private int noteStart;
    private Mode mode = Mode.OPENING;
    private boolean conditional;
    private boolean negated;
    private boolean inName;
    private Mode modeBeforeBracket = Mode.DOSING;
    private boolean conditionalBeforeBracket;
    private boolean negatedBeforeBracket;
    private boolean startedBeforeBracket;
    private boolean inBracket;
    /** A bracket is open that follows a dose with its schedule. */
    private boolean restating;
    private boolean started;
    private boolean afterThen;
    private boolean afterPreposition;
    private int doseExpectedAt = -1;
    private int dosingEnd = -1;
    private Dose firstDose;
    /** Up to here there is no dose, so that a long text is searched once only. */
    private int firstDoseSearched;
    /** A number among unknown words at the start of a sentence; it counts against the direction when a dose follows. */
    private int numberInName = -1;
    private boolean ofLiquid;

    /**
     * Starts reading a direction.
     *
     * @param tokens  SigTokens the direction
     * @param product ProductForm the product's form
     */
    SigPhraseScan(SigTokens tokens, ProductForm product) {
        this.tokens = tokens;
        this.product = product;
        amounts = new AmountParser(tokens, product);
        schedules = new ScheduleParser(tokens, amounts);
        cycles = new CycleParser(tokens, amounts, schedules);
        courses = new CourseParser(tokens, amounts, schedules, cycles);
        eventLengths = new EventLengthParser(tokens, amounts);
        events = new EventDoseParser(tokens, amounts);
        sites = new SiteParser(tokens, product, schedules, courses);
        sums = new DoseSumParser(tokens, amounts);
        doses = new DoseParser(tokens, product, amounts, sums, schedules, sites, courses);
        alternatingDoses = new AlternatingDoseParser(tokens, amounts, schedules, sites, doses);
        supplies = new SupplyParser(tokens, amounts, schedules);
        notes = new NoteParser(tokens, amounts, schedules, doses);
        conditions = new ConditionParser(tokens, amounts, schedules, doses);
    }

    // ---- phrases

    /**
     * Records a phrase.
     *
     * @param phrase SigPhrase what was read
     */
    void add(SigPhrase phrase) {
        if (phrase instanceof Dose && numberInName >= 0) {
            append(new SigPhrase.Doubtful(SigDoubt.UNREAD_NUMBER, tokens.at(numberInName).text()));
            numberInName = -1;
        }
        if (phrase instanceof SigPhrase.Joint joint) {
            unexplained.clear();
            numberInName = joint.link() != SigPhrase.Link.STOP || isCountInName() ? numberInName : -1;
        } else if (PART_OF_A_DOSE.contains(phrase.getClass())) {
            settleUnexplained();
        }
        if (!(phrase instanceof SigPhrase.Joint && phrase.equals(last()))) {
            append(phrase);                                                        // "((((" is one joint
        }
        afterPreposition = phrase instanceof SigPhrase.AsNeeded || phrase instanceof SigPhrase.OnCondition;
        started |= phrase instanceof Dose;
    }

    private void settleUnexplained() {
        for (String word : unexplained) {
            append(new SigPhrase.Doubtful(SigDoubt.UNKNOWN_WORD, word));
        }
        unexplained.clear();
    }

    private void append(SigPhrase phrase) {
        int index = phrases.size();
        phrases.add(phrase);
        indices.computeIfAbsent(phrase.getClass(), ignored -> new ArrayList<>()).add(index);
        if (!(phrase instanceof SigPhrase.Joint)) {
            nonJointIndices.add(index);
        }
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

    private int lastIndex(Class<? extends SigPhrase> kind) {
        List<Integer> list = indices.get(kind);
        return list == null || list.isEmpty() ? -1 : list.getLast();
    }

    /**
     * Records text that may change how much is taken and was not understood.
     *
     * @param why SigDoubt the reason
     * @param i   int position of the word in question
     */
    void doubt(SigDoubt why, int i) {
        add(new SigPhrase.Doubtful(why, tokens.at(i).text()));
    }

    /**
     * Records that the dose may change, or the frequency if the words name another one.
     *
     * @param i int position of the change
     */
    void doubtChange(int i) {
        boolean other = conditions.namesFrequency(i, last(Schedule.class));
        doubt(other ? SigDoubt.FREQUENCY_CHANGE : SigDoubt.DOSE_CHANGE, i);
    }

    /**
     * Records that an extra dose may be taken, at a time of its own if the words name one.
     *
     * @param i int position of the dose
     */
    void doubtExtraDose(int i) {
        boolean other = conditions.namesFrequency(i, last(Schedule.class));
        doubt(other ? SigDoubt.EXTRA_DOSE_AT_A_TIME : SigDoubt.EXTRA_DOSE, i);
    }

    /**
     * Records what stands between two parts.
     *
     * @param link Link the connection
     */
    void join(SigPhrase.Link link) {
        add(new SigPhrase.Joint(link));
    }

    /**
     * Remembers a word without a meaning. It is a remark when the clause ends after it, and counts against the
     * direction when a dose, schedule or length follows.
     *
     * @param i int position of the word
     */
    void leaveUnexplained(int i) {
        unexplained.add(tokens.at(i).text());
    }

    /**
     * Replaces the last phrase, when what follows completes it.
     *
     * @param phrase SigPhrase the completed phrase
     */
    void replaceLast(SigPhrase phrase) {
        replaceAt(phrases.size() - 1, phrase);
    }

    /**
     * Replaces an earlier phrase.
     *
     * @param old    SigPhrase the phrase, found from the end
     * @param phrase SigPhrase what stands in its place
     */
    void replace(SigPhrase old, SigPhrase phrase) {
        replaceAt(phrases.lastIndexOf(old), phrase);
    }

    /**
     * The first dose of the whole direction, wherever the reader is: {@code For ear infection. 5 mL TID}. What the
     * pharmacy hands out is none: {@code Mitte 30 g}, and {@code , 30 g} at the end of the direction for a cream.
     *
     * @return Dose the dose, or {@code null} when none has a unit
     */
    Dose firstDose() {
        while (firstDose == null && !tokens.isEnd(firstDoseSearched)) {
            int i = firstDoseSearched;
            PhraseMatch<SigPhrase.Dispensed> supply = supplies.dispensed(i);
            PhraseMatch<Dose> dose = supply == null ? doses.dose(i) : null;
            firstDose = dose == null || isWeightAtTheEnd(i, dose) ? null : dose.phrase();
            firstDoseSearched = supply == null ? i + 1 : Math.max(i + 1, supply.next());
        }
        return firstDose;
    }

    private boolean isWeightAtTheEnd(int i, PhraseMatch<Dose> dose) {
        return product.is(ProductForm.Trait.TOPICAL) && dose.phrase().unit() == DoseUnit.GRAM
                && tokens.isEnd(dose.next()) && (tokens.is(i - 1, ",") || i > 0 && tokens.endsSentence(i - 1));
    }

    /**
     * Whether a comma stands right before this position.
     *
     * @return boolean {@code true} after a comma that did not end a note
     */
    boolean isAfterComma() {
        return mode == Mode.CONTINUING && last() instanceof SigPhrase.Joint joint
                && joint.link() == SigPhrase.Link.COMMA;
    }

    /**
     * Whether this part of the direction has words that no rule knows.
     *
     * @return boolean {@code true} when it has
     */
    boolean hasUnexplained() {
        return !unexplained.isEmpty();
    }

    /**
     * The dose that is being read, as long as nothing but a route, a place or a comma follows it.
     *
     * @return Dose the dose, or {@code null}
     */
    Dose untimedDose() {
        int k = isAfterComma() ? phrases.size() - 2 : phrases.size() - 1;
        while (k >= 0 && (phrases.get(k) instanceof SigPhrase.Route || phrases.get(k) instanceof Site)) {
            k--;
        }
        return k >= 0 && phrases.get(k) instanceof Dose dose ? dose : null;
    }

    /**
     * Whether {@code and}, {@code plus} or {@code then} stands right before the last dose, which then comes on top of
     * the others.
     *
     * @return boolean {@code true} after {@code 1 tab BID x 5 days and 1 tab}
     */
    boolean isAddedDose() {
        int k = lastIndex(Dose.class) - 1;
        return k >= 0 && phrases.get(k) instanceof SigPhrase.Joint joint
                && (joint.link() == SigPhrase.Link.AND || joint.link() == SigPhrase.Link.THEN);
    }

    /**
     * Whether a length was read since the last dose.
     *
     * @return boolean {@code true} after {@code 1 tab BID x 7 days}
     */
    boolean hasLength() {
        int course = lastIndex(Course.class);
        return course >= 0 && course > lastIndex(Dose.class);
    }

    /**
     * The length of the doses before the one that is being read, unless {@code then} stands between them.
     *
     * @return Course {@code x 7 days} in {@code 1 tab daily x 7 days, 2 tabs}, or {@code null}
     */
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

    /**
     * Whether the dose read last has no schedule yet, whatever else was read since.
     *
     * @return boolean {@code true} after {@code 1 patch to the chest}, but not after {@code 1 patch at 8 am}
     */
    boolean isAwaitingSchedule() {
        int dose = lastIndex(Dose.class);
        return dose >= 0 && lastIndex(Schedule.class) < dose;
    }

    /**
     * Takes back the last phrase and the joints after it, when what follows says it more exactly.
     */
    void dropLast() {
        while (last() instanceof SigPhrase.Joint) {
            removeLast();
        }
        removeLast();
    }

    /** Takes back the last joint, when it only led to a remark: {@code 1 g and rub in BID}. */
    void dropJoint() {
        if (last() instanceof SigPhrase.Joint) {
            removeLast();
        }
    }

    /**
     * The phrase of one kind that was read last.
     *
     * @param kind Class of T the kind
     * @param <T>  kind of phrase
     * @return T the phrase, or {@code null} when there is none
     */
    <T extends SigPhrase> T last(Class<T> kind) {
        int k = lastIndex(kind);
        return k < 0 ? null : kind.cast(phrases.get(k));
    }

    /**
     * The phrases read so far.
     *
     * @return List of SigPhrase in written order
     */
    List<SigPhrase> phrases() {
        return phrases;
    }

    /**
     * The phrase read last.
     *
     * @return SigPhrase the phrase, or {@code null} at the start
     */
    SigPhrase last() {
        return phrases.isEmpty() ? null : phrases.getLast();
    }

    /**
     * The phrase read last, apart from joints.
     *
     * @return SigPhrase the phrase, or {@code null} when there is none
     */
    SigPhrase lastBeforeJoint() {
        return nonJointIndices.isEmpty() ? null : phrases.get(nonJointIndices.getLast());
    }

    /**
     * Whether a number of tablets, drops or puffs was read last, apart from its place and joints.
     *
     * @return boolean {@code true} after {@code 2 drops} and {@code 2 drops in both eyes (}
     */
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

    /**
     * Whether the dose read last has a regular schedule, so that {@code now} or {@code today} after it says when it
     * begins. A time of day alone, as in {@code at bedtime tonight}, may still be one dose.
     *
     * @return boolean {@code true} after {@code 1 tab BID} and {@code 1 tab at bedtime x 7 days}
     */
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

    /**
     * How far apart the doses are, for the dose read last.
     *
     * @return int the longest period that its schedule names, in days: 7 after {@code weekly in the morning}, 0 when
     *         nothing is known
     */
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

    /**
     * Whether nothing but a joint was read since the last part.
     *
     * @return boolean {@code true} at the start of a part
     */
    boolean isAfterJoint() {
        return phrases.isEmpty() || last() instanceof SigPhrase.Joint;
    }

    /**
     * Whether a phrase of one kind was read.
     *
     * @param kind Class of a SigPhrase the kind
     * @return boolean {@code true} when one was
     */
    boolean has(Class<? extends SigPhrase> kind) {
        List<Integer> list = indices.get(kind);
        return list != null && !list.isEmpty();
    }

    /**
     * Whether one dose was read and no more.
     *
     * @return boolean {@code true} after {@code 3 mg BID}, not after {@code 5 mg AM and 4 mg PM}
     */
    boolean hasOneDose() {
        List<Integer> list = indices.get(Dose.class);
        return list != null && list.size() == 1;
    }

    // ---- steps

    /**
     * Records that a step opens with {@code then}.
     *
     * @param i int position of the word
     */
    void openStep(int i) {
        steps.add(new int[] {i, phrases.size()});
        afterThen = true;
    }

    /**
     * The steps opened with {@code then}.
     *
     * @return List of int[] position of the word, and number of phrases read before the step
     */
    List<int[]> steps() {
        return steps;
    }

    // ---- where the reader is

    /**
     * Goes to the next position.
     *
     * @param i int position
     */
    void moveTo(int i) {
        position = i;
    }

    /**
     * What kind of text the reader is in.
     *
     * @return Mode the mode
     */
    Mode mode() {
        return mode;
    }

    /**
     * Whether the reader is in one of some kinds of text.
     *
     * @param first  Mode one kind
     * @param second Mode another kind
     * @return boolean {@code true} when it is
     */
    boolean isIn(Mode first, Mode second) {
        return mode == first || mode == second;
    }

    /**
     * Goes on in another kind of text.
     *
     * @param next Mode the kind
     */
    void enter(Mode next) {
        mode = next;
    }

    /** Goes on in a dosing clause, unless the reader is in a note. */
    void enterDosingUnlessNote() {
        mode = mode == Mode.NOTE ? Mode.NOTE : Mode.DOSING;
    }

    /** A sentence or a step begins: conditions and negations end here. */
    void open() {
        mode = Mode.OPENING;
        conditional = false;
        negated = false;
    }

    /**
     * Opens a note.
     *
     * @param isConditional boolean whether the note is a condition, after which a dose depends on it
     * @param isNegated     boolean whether nothing in the note is prescribed: advice, or something forbidden
     */
    void openNote(boolean isConditional, boolean isNegated) {
        noteStart = position;
        mode = Mode.NOTE;
        conditional = isConditional;
        negated = isNegated;
        inName = false;
    }

    /**
     * Where the note opened.
     *
     * @return int position of its first word
     */
    int noteStart() {
        return noteStart;
    }

    /**
     * Remembers a number among unknown words before the first dose: {@code 3} in {@code Metformin 3 xyz 1 tab BID}. It
     * says nothing when the sentence ends before a dose, as in {@code Bloodwork in 2 weeks. Take 1 tab BID}.
     *
     * @param i int position of the number
     */
    void leaveNumberInName(int i) {
        numberInName = numberInName < 0 ? i : numberInName;
    }

    /** {@code Metformin 3. 1 tab BID}: a small number right before the full stop may be a count or part of the dose. */
    private boolean isCountInName() {
        return numberInName >= 0 && numberInName == position - 1
                && !tokens.at(numberInName).value().isAbove(MOST_COUNTED);
    }

    /** Remembers that a strength per volume was named: {@code 250 mg/5 mL}. */
    void nameLiquid() {
        ofLiquid = true;
    }

    /**
     * Whether the direction says that the product is a liquid.
     *
     * @return boolean {@code true} after {@code 250 mg/5 mL}
     */
    boolean isOfLiquid() {
        return ofLiquid;
    }

    /**
     * Opens a note with a word that has no meaning in a direction, which is most likely a
     * name: {@code Lasix 40 mg daily}.
     */
    void openNameNote() {
        openNote(false, false);
        inName = true;
    }

    /**
     * Whether the scanner is currently inside a note opened by an unknown word, including after
     * dosing phrases have already started.
     *
     * @return boolean {@code true} when currently inside a name-style unknown-word note
     */
    boolean isInNameNote() {
        return mode == Mode.NOTE && inName;
    }

    /**
     * Whether nothing but unknown words has been read since the sentence began (before any dosing
     * phrase has started), so that a following number may open the dose.
     *
     * @return boolean {@code true} for {@code 3} in {@code Metformin 3 xyz 1 tab BID}
     */
    boolean isInName() {
        return mode == Mode.NOTE && inName && !started;
    }

    /**
     * A new part begins in the same sentence. A dose in it stays conditional when it follows a condition,
     * as in {@code if in pain, take 2 tabs}.
     *
     * @param next Mode the kind of text the part is in
     */
    void beginPart(Mode next) {
        conditional = mode == Mode.NOTE && conditional;
        negated = false;
        mode = next;
    }

    /** A dose that a condition leads to opens a dosing clause. */
    void endCondition() {
        conditional = false;
        mode = Mode.DOSING;
    }

    /**
     * Whether the note is a condition.
     *
     * @return boolean {@code true} after {@code if}, {@code when} or {@code unless}
     */
    boolean isConditional() {
        return conditional;
    }

    /**
     * Whether nothing in the note is prescribed.
     *
     * @return boolean {@code true} after {@code do not}, or in advice
     */
    boolean isNegated() {
        return negated;
    }

    /**
     * Whether the text is prescribed as it stands: neither a condition nor forbidden.
     *
     * @return boolean {@code true} outside advice, conditions and prohibitions
     */
    boolean isPrescribed() {
        return !negated && !conditional;
    }

    /** A new instruction ends a negation: {@code do not chew, take with food}. */
    void endNegation() {
        negated = false;
        mode = Mode.DOSING;
    }

    /** Remembers the kind of text a bracket interrupts. */
    void openBracket() {
        startedBeforeBracket = started;
        modeBeforeBracket = mode;
        conditionalBeforeBracket = conditional;
        negatedBeforeBracket = negated;
        inBracket = true;
        restating = isScheduled();
    }

    /** Returns to the kind of text a bracket interrupted. */
    void closeBracket() {
        boolean opened = started && !startedBeforeBracket;                      // "2 fingertip units (1 g) BID"
        mode = modeBeforeBracket == Mode.NOTE && !opened ? Mode.NOTE : Mode.DOSING;
        conditional = conditionalBeforeBracket;
        negated = negatedBeforeBracket;
        inBracket = false;
        restating = false;
    }

    /**
     * Whether a bracket is open.
     *
     * @return boolean {@code true} up to the closing bracket
     */
    boolean isInBracket() {
        return inBracket;
    }

    /**
     * Whether the reader is in a bracket after a dose with its schedule, where another dose says the same again.
     *
     * @return boolean {@code true} in {@code BID (3-day course 1 tab twice daily)}
     */
    boolean isRestating() {
        return restating && unexplained.isEmpty();
    }

    /**
     * Whether a dose was read.
     *
     * @return boolean {@code true} after the first dose
     */
    boolean hasStarted() {
        return started;
    }

    /**
     * Whether the step that {@code then} opened has no dose yet.
     *
     * @return boolean {@code true} until its first dose
     */
    boolean isAfterThen() {
        return afterThen;
    }

    /** The step that {@code then} opened has its dose. */
    void endThen() {
        afterThen = false;
    }

    /**
     * Whether a word such as {@code for} or {@code to} opened a remark that is not finished.
     *
     * @return boolean {@code true} after a preposition
     */
    boolean isAfterPreposition() {
        return afterPreposition;
    }

    /** A word such as {@code for} opens a remark. */
    void openRemark() {
        afterPreposition = true;
    }

    /**
     * Expects a dose at a position, so that a number without a unit is read as one there.
     *
     * @param i int position after a verb such as {@code take}
     */
    void expectDoseAt(int i) {
        doseExpectedAt = i;
    }

    /**
     * Whether a verb such as {@code take} stands right before a position.
     *
     * @param i int position
     * @return boolean {@code true} when a dose is expected there
     */
    boolean isDoseExpectedAt(int i) {
        return doseExpectedAt == i;
    }

    /**
     * Whether the dosing clause just said how often, for how long, with meals or how much to dispense.
     *
     * @return boolean {@code true} after such a phrase
     */
    boolean isAfterFrequencyOrLength() {
        return mode() == Mode.DOSING && (last() instanceof Schedule || last() instanceof Course
                || last() instanceof SigPhrase.Dispensed || last() instanceof SigPhrase.WithMeals);
    }

    /**
     * Whether a word has no meaning in a direction, alone or with the words after it.
     *
     * @param i int position
     * @return boolean {@code true} for a name or a misspelling
     */
    boolean isUnknownWord(int i) {
        String word = tokens.at(i).word();
        return !word.isEmpty() && Character.isLetter(word.charAt(0)) && !SigVocabulary.hasMeaning(word)
                && schedules.schedule(i) == null && sites.route(i) == null && sites.site(i) == null;
    }

    // ---- what a rule does with what it read

    /**
     * Records a phrase of the dose and goes on in a dosing clause.
     *
     * @param match PhraseMatch what was read, or {@code null}
     * @return int the position after it, or {@link #NOT_MINE}
     */
    int dosing(PhraseMatch<? extends SigPhrase> match) {
        return match == null ? NOT_MINE : dosing(match.phrase(), match.next());
    }

    /**
     * Records a phrase of the dose and goes on in a dosing clause.
     *
     * @param phrase SigPhrase the phrase
     * @param next   int position after it, or {@link #NOT_MINE}
     * @return int the same position
     */
    int dosing(SigPhrase phrase, int next) {
        if (next > 0) {
            add(phrase);
            enter(Mode.DOSING);
            dosingEnd = next;
        }
        return next;
    }

    /**
     * Whether the last phrase of the dose ends right before a position.
     *
     * @param i int position
     * @return boolean {@code true} for the {@code and} in {@code BID and PRN}, not in {@code BID with food and PRN}
     */
    boolean isRightAfterDosing(int i) {
        return dosingEnd == i;
    }

    /**
     * Opens a note in which nothing is prescribed.
     *
     * @param i int position of its first word
     * @return int the position after that word
     */
    int note(int i) {
        openNote(false, true);
        return i + 1;
    }
}
