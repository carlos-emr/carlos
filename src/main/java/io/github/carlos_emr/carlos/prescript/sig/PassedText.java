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

import java.util.BitSet;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The text that no rule read. What it says must not be lost in silence: an amount, a frequency, a day, a length or a
 * change in it withholds the quantity, unless the words belong to a kind of note that is known to speak of something
 * else than the dose, such as {@code check BP twice weekly}.
 */
final class PassedText {

    /** What passed text can say about dosing. */
    private enum Said { AMOUNT, OFTEN, MOMENT, DAY, LENGTH, CHANGE }

    /** The kinds of note that may say so of something else, and the words that name them. */
    private enum Note {
        PAUSE(EnumSet.of(Said.LENGTH, Said.MOMENT, Said.OFTEN), words("miss missed forget forgot"), NoteParser.HOLDS),
        LESS(EnumSet.of(Said.AMOUNT, Said.OFTEN, Said.CHANGE), words("reduce decrease halve lower less")),
        SUPPLY(EnumSet.of(Said.AMOUNT, Said.OFTEN, Said.DAY, Said.LENGTH, Said.CHANGE), words("refill refills renew renewal"
                + " repeat repeats supply carry carries part strip strips lancets"), SigVocabulary.PACKING_WORDS),
        MEASUREMENT(EnumSet.of(Said.AMOUNT, Said.OFTEN, Said.MOMENT, Said.DAY, Said.LENGTH, Said.CHANGE), words("bloodwork bloods bw labs"
                + " lab level levels k k+ sodium potassium lytes cr weight weights weigh iop pressure readings results monitoring"
                + " checks checked rechecked checking monitored cuff urine culture swab ecg ekg u/s"
                + " ultrasound trough sugar symptoms"), SigVocabulary.MEASUREMENTS, NoteParser.CHECKS),
        VISIT(EnumSet.of(Said.OFTEN, Said.MOMENT, Said.DAY, Said.LENGTH, Said.CHANGE), words("come er follow followup"
                + " follow-up fu f/u rtc rv appt appointment return review reassess re-assess reevaluate re-evaluate see seen"
                + " call book report contact visit referral refer consult")),
        CARE(EnumSet.of(Said.OFTEN, Said.MOMENT, Said.DAY, Said.LENGTH), words("sun contraception remove throw store keep off"
                + " replace discard"),
                NoteParser.LASTING, NoteParser.ABSTAINED_FROM),
        DRINK(EnumSet.of(Said.AMOUNT, Said.OFTEN, Said.CHANGE), words("flush water"), SigVocabulary.DRINKS,
                SigVocabulary.OTHER_MEASURES),
        TOTAL(EnumSet.of(Said.AMOUNT, Said.OFTEN, Said.LENGTH), words("acetaminophen tylenol apap sources")),   // "3 g a day from all sources"
        PERMISSION(EnumSet.of(Said.MOMENT), words("may can when")),
        ONE_OF_THEM(EnumSet.of(Said.MOMENT, Said.DAY, Said.LENGTH), words("first second third 2nd 3rd last including"
                + " starting"));

        private final Set<Said> may;
        private final Set<String> names;

        @SafeVarargs
        Note(Set<Said> may, Set<String>... names) {
            this.may = Set.copyOf(may);
            Set<String> collected = new HashSet<>();
            for (Set<String> group : names) {
                collected.addAll(group);
            }
            this.names = Set.copyOf(collected);
        }

        private static Set<String> words(String spaced) {
            return Set.of(spaced.split(" "));
        }
    }

    /** Words of change beside those the parser reads. */
    private static final String[] CHANGED = {"extra", "another", "additional", "more", "also", "again", "tolerated", "loading", "raise",
            "bump", "escalate", "restart", "tapering", "tapered", "titrating", "titration", "increasing", "increased",
            "doubled", "doubling", "escalating", "sliding", "triple", "add", "adding", "added"};

    /** With {@code up}, {@code down}, {@code to} or {@code off} these change the dose: {@code step up if no effect}. */
    private static final String[] MOVES = {"go", "going", "move", "moving", "step", "stepping", "work", "build", "drop",
            "come", "back"};

    /** Right before the first amount these make it a change of an earlier dose: {@code go up by 1 tab}. */
    private static final String[] BY_SO_MUCH = {"by", "up", "down", "minus", "subtract", "raise", "lower", "drop"};

    /** Before the first dose these say that it is not prescribed now: {@code completed 1 tab BID x 7 days}. */
    private static final String[] HISTORY = {"completed", "finished", "cancel", "cancelled", "void", "refused", "declined",
            "missed"};

    /** {@code reduce to 1/2 tab if drowsy}: advice that can only lower the use changes nothing. */
    private static final String[] CONDITIONS = {"if", "when", "may", "can", "prn"};

    /** After these a change is denied: {@code no taper needed}. */
    private static final String[] DENIED = {"no", "not", "never", "don't", "dont", "without"};

    /** With a time or a day these leave out a dose: {@code skip the noon dose}. */
    private static final String[] LEAVES_OUT = {"skip", "hold", "omit", "miss", "withhold"};

    /** With a word of change these speak of a later change; {@code Dose increased.} speaks of an earlier one. */
    private static final String[] LATER = {"may", "can", "if", "when", "after", "every", "until", "as", "then"};

    private final SigPhraseScan scan;
    private final SigTokens tokens;
    private final BitSet passed = new BitSet();
    private final BitSet narrowed = new BitSet();
    private final BitSet early = new BitSet();
    private final BitSet opened = new BitSet();
    private final BitSet doubted = new BitSet();
    private int[] partStarts;
    private int[] partEnds;
    private int cachedNotePart = -1;
    private Note cachedNote;
    private int cachedDeniedPart = -1;
    private int cachedFirstDenied = -1;

    PassedText(SigPhraseScan scan) {
        this.scan = scan;
        tokens = scan.tokens;
    }

    /** Remembers words that a rule passed over. Before the first dose most of them name the drug. */
    void pass(int from, int to) {
        passed.set(from, to, scan.hasStarted());
        for (int i = from; i < to && !scan.hasStarted(); i++) {
            boolean change = tokens.is(i, BY_SO_MUCH) && scan.doses.dose(i + 1) != null;
            if (change || tokens.is(i, HISTORY)) {
                early.set(i);                                                      // "go up by 1 tab every week"
            }
        }
    }

    /** Remembers the words with which a rule opened a note: only a change or a bare dose in them is news. */
    void open(int from, int to) {
        pass(from, to);
        opened.set(from, to, scan.hasStarted());
    }

    /** Remembers a position where a rule already recorded a doubt for this part. */
    void doubted(int i) {
        doubted.set(i);
    }

    /** Remembers days that narrow a schedule which was read before. */
    void narrow(int i) {
        narrowed.set(i);
    }

    /**
     * Withholds the quantity when a finished sentence in front of the first dose says that doses are added, left out or
     * changed: {@code Hold the bedtime dose. 1 tab BID x 7 days}. A heading such as {@code Taper:} is no sentence.
     *
     * @param started int where the first dose begins, the end of the text when there is none
     */
    void settleFront(int started) {
        int from = 0;
        for (int i = 0; i < started && !tokens.isEnd(started); i++) {
            if (tokens.endsSentence(i)) {
                int known = doubted.nextSetBit(from);
                if ((known < 0 || known >= i) && changesDoses(from, i)) {
                    withhold(from, i);
                    return;
                }
                from = i + 1;
            }
        }
    }

    private boolean changesDoses(int from, int to) {
        if (from >= to) {
            return false;
        }
        boolean later = hasWord(from, to, LATER);
        boolean denied = hasWord(from, to, DENIED);
        boolean leftOut = hasWord(from, to, LEAVES_OUT);
        boolean permitted = hasWord(from, to, CONDITIONS);
        boolean eventHold = HoldClauseDetector.isEventHoldSentence(tokens, from, to);
        boolean sentenceCondition = false;
        for (int i = from; i < to; i++) {
            sentenceCondition |= tokens.at(i).kind() == SigToken.Kind.COMPARISON
                    || tokens.is(i, "if", "when", "unless");
        }
        boolean condition = false;
        boolean verb = false;
        boolean course = false;
        for (int i = from; i < to; i++) {
            condition |= tokens.at(i).kind() == SigToken.Kind.COMPARISON
                    || tokens.is(i, "if", "when", "unless");
            verb |= tokens.in(i, SigVocabulary.METHODS) || tokens.is(i, "add");
            course |= scan.courses.course(i, false) != null
                    || tokens.is(i, "days", "day", "weeks", "week") && tokens.is(i + 1, "on", "off");
            boolean changed = tokens.in(i, SigVocabulary.CHANGES)
                    || tokens.is(i, CHANGED) && !tokens.is(i + 1, "than")                  // "lasts more than 3 days"
                    || tokens.is(i, MOVES) && tokens.is(i + 1, "up", "down", "to", "off");
            boolean toAmount = changed && tokens.is(i + 1, "to", "by")
                    && (tokens.isNumber(i + 2) || scan.schedules.schedule(i + 2) != null);
            PhraseMatch<Schedule> often = scan.schedules.schedule(i);
            boolean time = often != null && !often.phrase().isOnce()
                    || tokens.in(i, SigVocabulary.EVENT_DAYS) && tokens.is(i + 1, "day", "days")
                    || SigVocabulary.WEEKDAYS.containsKey(tokens.at(i).word());
            boolean omittedTarget = leftOut && !denied && !sentenceCondition && !permitted && !eventHold
                    && tokens.is(i, "dose", "doses", "tomorrow", "today", "tonight", "first", "1st", "next");
            if (changed && (later || toAmount) && !denied
                    || time && (leftOut || condition || verb && (denied || later))
                    || omittedTarget
                    || denied && verb && course) {
                return true;
            }
        }
        return tokens.is(from, "then", "or", "and", "again");
    }

    /** Withholds the quantity when the passed text says something about the dose. */
    void settle() {
        indexParts();
        for (int i = narrowed.nextSetBit(0); i >= 0; i = narrowed.nextSetBit(i + 1)) {
            for (int k = partStart(i); k < partEnd(i); k++) {
                boolean range = tokens.is(k, "from") && tokens.is(i + 1, "to", "-", "through", "thru");
                boolean own = k == i - 1 && (range || tokens.is(k, "on", "for"))
                        || tokens.is(k, "to", "be", "taken", "the", "only", "please");
                if (passed.get(k) && !own) {
                    withhold(i);                                                   // "weekend carries"
                    return;
                }
            }
        }
        if (early.nextSetBit(0) >= 0) {
            withhold(early.nextSetBit(0));
            return;
        }
        for (int i = passed.nextSetBit(0); i >= 0; i = passed.nextSetBit(i + 1)) {
            if (isDoubtedPart(i)) {
                continue;
            }
            Said said = said(i);
            Note note = said == null ? null : noteAt(i);
            boolean known = opened.get(i) && said != Said.CHANGE && !NoteRules.opensNewDose(scan, i);
            if (said != null && !known && (note == null || !note.may.contains(said))) {
                withhold(i);
                return;
            }
        }
    }

    /**
     * Passed text parts that were not withheld yet contain a number or a dosing-related word, so the card can show
     * what was set aside (D2, S17). Ordinary remarks such as {@code with food} or {@code for pain} are omitted.
     *
     * @return List of String distinct skipped text fragments in written order
     */
    List<String> skipped() {
        if (passed.isEmpty()) {
            return List.of();
        }
        if (partStarts == null) {
            indexParts();
        }
        LinkedHashSet<String> kept = new LinkedHashSet<>();
        for (int i = passed.nextSetBit(0); i >= 0; i = passed.nextSetBit(i + 1)) {
            if (isDoubtedPart(i)) {
                continue;
            }
            if (tokens.isNumber(i) || said(i) != null) {
                int from = partStart(i);
                int to = partEnd(i);
                if (from < to) {
                    String text = tokens.span(from, to).words().strip();
                    if (!text.isEmpty()) {
                        kept.add(text);
                    }
                    i = Math.max(i, to - 1);
                }
            }
        }
        return List.copyOf(kept);
    }

    /** Precomputes part boundaries in one linear pass so long unbroken clauses stay O(N) (P19). */
    private void indexParts() {
        int size = tokens.size();
        partStarts = new int[size];
        partEnds = new int[size];
        int start = 0;
        for (int i = 0; i < size; i++) {
            if (isBetweenParts(i)) {
                for (int k = start; k < i; k++) {
                    partStarts[k] = start;
                    partEnds[k] = i;
                }
                partStarts[i] = i;
                partEnds[i] = i;
                start = i + 1;
            }
        }
        for (int k = start; k < size; k++) {
            partStarts[k] = start;
            partEnds[k] = size;
        }
        cachedNotePart = -1;
        cachedNote = null;
        cachedDeniedPart = -1;
        cachedFirstDenied = -1;
    }

    private void withhold(int i) {
        withhold(partStart(i), partEnd(i));
    }

    private void withhold(int from, int to) {
        if (from >= to) {
            return;
        }
        scan.recordWithheld(SigDoubt.UNREAD_AMOUNT,
                tokens.span(from, to).words());
    }

    /** The kind of note a word stands in: {@code BP, twice weekly for 4 weeks} goes on after the comma. */
    private Note noteAt(int i) {
        int start = partStart(i);
        if (start == cachedNotePart) {
            return cachedNote;
        }
        Note note = nameOf(start, partEnd(i));
        int at = start;
        while (note == null && at > 0 && said(tokens.skip(at, "at", "in", "on", "for", "x")) != null) {
            int end = at;
            while (end > 0 && isBetweenParts(end - 1)) {
                end--;
            }
            at = partStart(Math.max(end - 1, 0));
            note = nameOf(at, end);
        }
        if (note == null) {
            int cur = start;
            for (int steps = 0; note == null && cur > 0 && steps < 4; steps++) {
                int end = cur;
                boolean canCross = true;
                while (end > 0 && isBetweenParts(end - 1)) {
                    if (tokens.endsSentence(end - 1) || tokens.is(end - 1, ",", ":", "then", "+", "plus", "!", "?")) {
                        canCross = false;
                        break;
                    }
                    end--;
                }
                if (!canCross || end == 0) {
                    break;
                }
                cur = partStart(end - 1);
                Note earlier = nameOf(cur, end);
                if (earlier == Note.MEASUREMENT) {
                    note = earlier;
                }
            }
        }
        cachedNotePart = start;
        cachedNote = note;
        return note;
    }

    private Note nameOf(int from, int to) {
        for (Note note : Note.values()) {
            for (int i = from; i < to; i++) {
                boolean treatmentRepeat = note == Note.SUPPLY && tokens.is(i, "repeat")
                        && (tokens.is(i + 1, "course", "cycle", "cycles", "dose", "doses", "treatment", "regimen",
                                "in", "after", "on", "for")
                                || tokens.isNumber(i + 1) && tokens.is(i + 2, "times", "time"));
                if (note.names.contains(tokens.at(i).word()) && !treatmentRepeat
                        && (!tokens.is(i, "sun") || isAvoidSun(i))
                        && (note != Note.LESS || hasWord(from, to, CONDITIONS))) {
                    return note;
                }
            }
        }
        return null;
    }

    private Said said(int i) {
        if (tokens.is(i, "also") && tokens.is(i - 1, "may", "can", "could")
                && tokens.is(i + 1, "stop", "discontinue")) {
            return null; // Links permission to the stop, without adding a dose.
        }
        if (isPrimaryDeniableChange(i)) {
            return isDenied(i) ? null : Said.CHANGE;
        }
        if (isExplicitChangePhrase(i)) {
            return Said.CHANGE;
        }
        if (NoteRules.opensNewDose(scan, i)) {
            return Said.AMOUNT;                                                    // "take 2 if not sleeping"
        }
        if (isMoveChange(i)) {
            return isDenied(i) ? null : Said.CHANGE;                               // "drop to half"
        }
        if (isBareAmount(i)) {
            return isDenied(i) ? null : Said.AMOUNT;                               // "can take up to 3"
        }
        if (isAvoidSun(i)) {
            return null;                                                           // "avoid sun"
        }
        if (isMeasuredAmount(i)) {
            return Said.AMOUNT;
        }
        return saidScheduleOrLength(i);
    }

    private boolean isPrimaryDeniableChange(int i) {
        if (tokens.is(i, "more") && tokens.is(i + 1, "often", "frequently")) {
            return true;                                                           // "(may use more often)"
        }
        boolean other = tokens.is(i, "extra", "another", "additional", "more")
                && (scan.isUnknownWord(i + 1) || tokens.is(i + 1, "than"));        // "another antacid"
        other |= tokens.is(i, "split", "cut", "change") || tokens.is(i - 1, "for"); // "for double vision"
        return !other && (tokens.in(i, SigVocabulary.CHANGES) || tokens.is(i, CHANGED));
    }

    private boolean isExplicitChangePhrase(int i) {
        return tokens.is(i, "twice") && tokens.is(i + 1, "as")
                || tokens.in(i, SigVocabulary.METHODS) && tokens.is(tokens.skip(i + 1, "the"), "same")
                || tokens.is(i, "none") && tokens.is(i + 1, "on", "during", "for", "if", "when")
                || tokens.is(i, "no") && (DoseUnit.of(tokens.at(i + 1).word()) != null
                        || tokens.is(i + 1, "dose", "doses", "med", "medication"))
                        && tokens.is(i + 2, "on", "during");
    }

    private boolean isMoveChange(int i) {
        return tokens.is(i, MOVES) && tokens.is(i + 1, "up", "down", "to", "off");
    }

    private boolean isAvoidSun(int i) {
        // "Avoid exposure to sun" is advice. In "do not take on Sat to Sun", Sun names a day.
        boolean range = tokens.is(i - 1, "or", "to", "through", "thru")
                && SigVocabulary.WEEKDAYS.containsKey(tokens.at(i - 2).word());
        return tokens.is(i, "sun") && !range && !tokens.is(i - 1, "on", ",", "&", "and", "/", "-");
    }

    private boolean isMeasuredAmount(int i) {
        AmountParser.Range number = tokens.is(i, "a", "an") ? null : scan.amounts.range(i);
        AmountParser.Unit unit = number == null ? null : scan.amounts.unit(number.next());
        return unit != null && unit.unit() != DoseUnit.DOSE && scan.doses.concentration(i) < 0;
    }

    private Said saidScheduleOrLength(int i) {
        if (SigVocabulary.WEEKDAYS.containsKey(tokens.at(i).word())
                || tokens.is(i, "day", "days", "week", "weeks") && tokens.isNumber(i + 1)
                || scan.cycles.cycle(i) != null) {
            return Said.DAY;
        }
        PhraseMatch<Schedule> often = scan.schedules.schedule(i);
        if (often != null && !often.phrase().isOnce()) {
            return classifySchedule(i, often.phrase());
        }
        if (scan.doses.asNeeded(i) > 0) {
            return Said.OFTEN;
        }
        // "in 2 weeks" is a moment
        boolean length = !tokens.in(i - 1, SigVocabulary.BEFORE_A_MOMENT) && scan.courses.course(i, true) != null;
        return length ? Said.LENGTH : null;
    }

    private Said classifySchedule(int i, Schedule schedule) {
        if (schedule.isMoments()) {
            return isDenied(i) || isTimingOffsetAroundMoment(i) ? null : Said.MOMENT; // "not at bedtime"
        }
        if (schedule.isDayPattern()) {
            return Said.DAY;
        }
        return tokens.is(i - 1, "not") ? null : Said.OFTEN;
    }

    private boolean isTimingOffsetAroundMoment(int i) {
        return tokens.is(i, "before", "after")
                && tokens.is(i - 1, "min", "mins", "minute", "minutes", "hr", "hrs", "hour", "hours")
                || tokens.is(i - 1, "before", "after")
                && tokens.is(i - 2, "min", "mins", "minute", "minutes", "hr", "hrs", "hour", "hours");
    }

    private boolean isDoubtedPart(int i) {
        int at = doubted.nextSetBit(partStart(i));
        return at >= 0 && at < partEnd(i);
    }

    /** A number that nothing else explains: {@code take two on bad days}, {@code start with half}. */
    private boolean isBareAmount(int i) {
        AmountParser.Range number = tokens.isNumber(i) ? scan.amounts.range(i) : null;
        boolean opens = number != null && (i == partStart(i) || tokens.in(i - 1, SigVocabulary.METHODS)
                || tokens.is(i - 1, "to", "with", "by", "try", "need", "needs", "or", "extra", "another", "other", "second",
                        "third", "only", "just"));
        return opens && (number.next() >= partEnd(i) || tokens.in(number.next(), SigVocabulary.PREPOSITIONS)
                || tokens.is(number.next(), "if", "when", "while", "at", "as", "per", "each", "every", "more", "extra", "the"));
    }

    private boolean isDenied(int i) {
        int start = partStart(i);
        if (start != cachedDeniedPart) {
            cachedDeniedPart = start;
            cachedFirstDenied = -1;
            int end = partEnd(i);
            for (int at = start; at < end; at++) {
                if (tokens.is(at, DENIED)) {
                    cachedFirstDenied = at;
                    break;
                }
            }
        }
        return cachedFirstDenied >= 0 && cachedFirstDenied < i;
    }

    private boolean hasWord(int from, int to, String[] words) {
        for (int at = from; at < to; at++) {
            if (tokens.is(at, words)) {
                return true;
            }
        }
        return false;
    }

    private int partStart(int i) {
        if (partStarts != null && i >= 0 && i < partStarts.length) {
            return partStarts[i];
        }
        int at = i;
        while (at > 0 && !isBetweenParts(at - 1)) {
            at--;
        }
        return at;
    }

    private int partEnd(int i) {
        if (partEnds != null && i >= 0 && i < partEnds.length) {
            return partEnds[i];
        }
        int at = i;
        while (!tokens.isEnd(at) && !isBetweenParts(at)) {
            at++;
        }
        return at;
    }

    private boolean isBetweenParts(int i) {
        return tokens.endsSentence(i) || tokens.is(i, ",", "and", "&", "+", "plus", "then", "(", ")", ":", "!", "?")
                || tokens.is(i, "-") && !tokens.at(i).attached();
    }
}
