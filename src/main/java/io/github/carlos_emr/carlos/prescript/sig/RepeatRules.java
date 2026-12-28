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

import static io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.NOT_MINE;

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Spec;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;

import java.util.Set;

/**
 * Rules for one dose more than the direction began with.
 *
 * <p>{@code 1 tab now, another in 12 hours} has two doses. {@code 1 tab BID, second dose at 2 pm} names one of the two
 * that are counted. {@code 1 tab now, another if needed} may be one tablet or two, so it leaves a {@link SigDoubt}.
 *
 * @since 2026-12-23
 */
final class RepeatRules {

    static final Spec ADVICE_ON_EXTRA_DOSES_SPEC = PhraseRuleTable.specWords("RepeatRules.adviceOnExtraDoses",
            RepeatRules::adviceOnExtraDoses, "extra", "additional");
    static final Spec EXTRA_DOSE_SPEC = PhraseRuleTable.specAny("RepeatRules.extraDose", RepeatRules::extraDose);
    static final Spec MORE_ALLOWED_SPEC = PhraseRuleTable.specWords("RepeatRules.moreAllowed",
            RepeatRules::moreAllowed, "may", "can");
    static final Spec NUMBERED_UNIT_SPEC = PhraseRuleTable.specAny("RepeatRules.numberedUnit",
            RepeatRules::numberedUnit);
    static final Spec LATER_DOSE_SPEC = PhraseRuleTable.specAny("RepeatRules.laterDose", RepeatRules::laterDose);
    static final Spec REPEAT_INSIDE_NOTE_SPEC = PhraseRuleTable.specAny("RepeatRules.repeatInsideNote",
            RepeatRules::repeatInsideNote);

    private RepeatRules() {
    }

    // ---- one more dose at a time of its own

    /** {@code 1st sachet at 6 pm the day before, 2nd sachet 5 hours before}, {@code 1 tab now, another in 12 hours}. */
    static int numberedUnit(SigPhraseScan scan, int i) {
        return scan.dosing(oneMoreAtItsTime(scan, i));
    }

    /**
     * Reads a numbered unit, or one more after a single dose, when a time of its own follows it.
     *
     * @param scan SigPhraseScan the reader
     * @param i    int position
     * @return PhraseMatch the dose of {@code 2nd sachet at 8 pm} or {@code another in 12 hours}, or {@code null}
     */
    private static PhraseMatch<Dose> oneMoreAtItsTime(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> dose = scan.isConditional() || scan.isNegated() ? null : unitInOrder(scan, i);
        dose = dose == null && !scan.isConditional() && !scan.isNegated() ? oneMoreOfASingleDose(scan, i) : dose;
        Schedule often = scan.last(Schedule.class);
        if (dose != null && often != null && !often.isOnce() && scan.timings.isMinutesLater(dose.next())) {
            return null;                                                           // "daily, a second drop in 5 min"
        }
        PhraseMatch<Schedule> time = dose == null ? null : scan.schedules.schedule(dose.next());
        boolean timed = dose != null && (scan.events.moments(dose.next(), true) != null
                || scan.timings.laterMoment(dose.next()) != null
                || scan.tokens.is(dose.next(), "now", "stat", "today")
                || time != null && (time.phrase().isMoments() || time.phrase().isOnce()));
        return timed && !scan.timings.isOnlyIfNeeded(dose.next()) ? dose : null;
    }

    /** {@code 1st sachet ...}, and {@code 2nd sachet} when one was read before it: each of them is one unit. */
    private static PhraseMatch<Dose> unitInOrder(SigPhraseScan scan, int i) {
        int at = scan.tokens.skip(i, "a", "the", "your");
        int number = SigVocabulary.ORDINALS.getOrDefault(scan.tokens.at(at).word(), 0);
        DoseUnit.Written unit = number == 0 ? null : DoseUnit.of(scan.tokens.at(at + 1).word());
        boolean same = number > 1 && scan.tokens.is(at + 1, "dose", "injection", "shot") && scan.has(Dose.class);
        if (!same && (unit == null || !unit.unit().isCounted())) {
            return null;
        }
        Dose previous = scan.last(Dose.class);
        Dose one = same ? previous : Dose.of(ExactAmount.ONE, ExactAmount.ONE, unit.unit(), false);
        int before = scan.countOf(Dose.class);
        Schedule often = scan.last(Schedule.class);
        boolean sameDose = one != null && previous != null && one.sameAmount(previous)
                && one.unit() == previous.unit() && one.reversed() == previous.reversed();
        boolean inOrder = one != null && before == number - 1 && (before == 0 ? scan.firstDose() == null
                : sameDose && often != null && !often.isDailyRate());
        return inOrder ? new PhraseMatch<>(one, at + 2) : null;
    }

    /** {@code another}, {@code one more} and {@code a second dose} after {@code 1 tab now} or {@code 1 tab at noon}. */
    private static PhraseMatch<Dose> oneMoreOfASingleDose(SigPhraseScan scan, int i) {
        NoteTimingParser.Further more = scan.timings.furtherDose(i);
        Schedule often = scan.last(Schedule.class);
        boolean single = more != null && scan.hasOneDose() && often != null && !scan.has(Course.class)
                && (often.isOnce() || often.isMoments() && often.times() == 1);
        if (!single) {
            return null;
        }
        Dose before = scan.last(Dose.class);
        if (before == null) {
            return null;
        }
        PhraseMatch<Dose> amount = scan.doses.dose(more.amount());
        boolean same = scan.tokens.is(more.next() - 1, "dose", "injection", "shot")
                || before.min().sameValue(ExactAmount.ONE) && before.max().sameValue(ExactAmount.ONE);
        return amount == null && same ? new PhraseMatch<>(before, more.next()) : amount;
    }

    /**
     * {@code 1 tab now and 1 tab in 12 hours}, {@code 2 tabs today, 1 tab tomorrow}, {@code 1 tab today and tomorrow}:
     * one more dose at a later moment.
     */
    static int laterDose(SigPhraseScan scan, int i) {
        Schedule first = scan.last(Schedule.class);
        if (first != null && first.isMoments() && first.times() == 1) {
            return secondTime(scan, first, i);
        }
        PhraseMatch<Schedule> later = first != null && first.isOnce() ? scan.timings.laterMoment(i) : null;
        if (later == null) {
            return first == null ? NOT_MINE : minutesLater(scan, i);
        }
        if (scan.last() instanceof Dose) {
            scan.add(later.phrase());
        } else if (scan.last() instanceof SigPhrase.Joint) {
            if (scan.hasOneDose()) {
                ExactAmount after = laterDelay(scan, i, later);
                scan.add(new SigPhrase.Again(after));
            } else {
                scan.doubt(SigDoubt.MAY_REPEAT, i);
            }
        }
        scan.enter(Mode.DOSING);
        return later.next();
    }

    private static ExactAmount laterDelay(SigPhraseScan scan, int i, PhraseMatch<Schedule> later) {
        int at = scan.tokens.skip(i, "again", "the", "on");
        if (scan.tokens.is(at, "this", "later")) {
            return ExactAmount.fraction(1, 2);
        }
        if (scan.tokens.is(at, "in", "after") || scan.tokens.is(later.next() - 1, "later")) {
            int numAt = scan.tokens.is(at, "in", "after") ? at + 1 : at;
            AmountParser.Range count = scan.amounts.range(numAt);
            if (count != null && scan.tokens.in(count.next(), SigVocabulary.HOUR_WORDS)) {
                return count.min().dividedBy(ExactAmount.of(24));
            }
        }
        return ExactAmount.of(later.phrase().days());
    }

    /** {@code 1 drop at bedtime and again 5 minutes later}: a second dose that no frequency describes. */
    private static int minutesLater(SigPhraseScan scan, int i) {
        boolean joined = scan.last() instanceof SigPhrase.Joint joint && (scan.tokens.is(i, "again")
                || joint.link() == SigPhrase.Link.AND || joint.link() == SigPhrase.Link.THEN);
        int next = joined ? scan.timings.minutesLater(i) : -1;
        if (next < 0) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.MAY_REPEAT, i);
        return next;
    }

    /** {@code 1 tab in the morning and 6 hours later}, {@code 2 tabs at 8 am and 1 tab 6 hours later}. */
    private static int secondTime(SigPhraseScan scan, Schedule first, int i) {
        boolean joined = scan.last() instanceof SigPhrase.Joint joint && (scan.tokens.is(i, "repeat")
                || joint.link() == SigPhrase.Link.AND || joint.link() == SigPhrase.Link.THEN);
        PhraseMatch<Schedule> second = joined || scan.last() instanceof Dose
                ? scan.timings.hoursLater(i, first.moments().iterator().next()) : null;
        if (second == null) {
            return minutesLater(scan, i);
        }
        if (joined) {
            scan.replace(first, Schedule.rate(2, 1));
        } else {
            scan.add(second.phrase());
        }
        scan.enter(Mode.DOSING);
        return second.next();
    }

    // ---- one more dose when it is needed

    /**
     * {@code take an extra dose before exercise}, {@code a second tablet if needed}, {@code one more for pain}.
     * {@code BID, second dose at 2 pm} is one of the two, and {@code another in 12 hours} a dose with its own time.
     */
    static int extraDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int named = tokens.in(i, SigVocabulary.METHODS) ? i + 1 : i;
        NoteTimingParser.Further further = scan.hasStarted() && scan.mode() != Mode.REMARK
                && !isAfterOrdinal(tokens, named) ? scan.timings.furtherDose(named) : null;
        if (further != null && oneMoreAtItsTime(scan, named) == null) {
            boolean counted = isAlreadyCounted(scan, named, further.next());
            if (!counted) {
                scan.doubtExtraDose(named);
            }
            int end = further.next();
            int needed = counted ? scan.doses.asNeeded(end) : -1;
            if (counted) {
                scan.openAdvisoryNote();
            } else {
                scan.openNegatedNote();
            }
            return needed > 0 ? needed : end;
        }
        boolean more = scan.hasStarted() && (tokens.isNumber(i) || tokens.is(i, "a", "an"))
                && tokens.is(i + 1, "extra", "additional")
                && scan.amounts.unit(i + 2) != null;
        PhraseMatch<Dose> dose = scan.hasStarted() && !more && tokens.isNumber(i) ? scan.doses.dose(i) : null;
        boolean behind = dose != null && tokens.is(dose.next(), "extra", "additional");       // "1 tab extra if pain"
        if (more || behind) {
            scan.doubtExtraDose(i + 1);
            scan.openNegatedNote();
            return more ? i + 3 : dose.next() + 1;
        }
        int needed = moreAsNeeded(scan, i);
        if (needed > 0) {
            scan.doubtExtraDose(i);
            scan.openNegatedNote();
            return needed;
        }
        if (!tokens.in(i, SigVocabulary.METHODS)) {
            return NOT_MINE;
        }
        boolean counted = tokens.is(i + 1, "an") || tokens.isNumber(i + 1);
        int extra = tokens.isNumber(i + 1) ? scan.amounts.range(i + 1).next() : counted ? i + 2 : i + 1;
        if (!tokens.is(extra, "extra", "additional") || !isDoseAfterExtra(scan, extra + 1)) {
            return NOT_MINE;
        }
        AmountParser.Amount amount = scan.amounts.amount(extra + 1);
        if (amount != null && tokens.in(amount.next(), SigVocabulary.OTHER_MEASURES)) {
            return scan.note(i);                                                   // "an extra 2 glasses of water"
        }
        scan.doubtExtraDose(extra);
        scan.openNegatedNote();
        return i + 2;
    }

    /** {@code 1 minute between first and second puff}. */
    private static boolean isAfterOrdinal(SigTokens tokens, int i) {
        return tokens.is(i - 1, "and", "&") && SigVocabulary.ORDINALS.containsKey(tokens.at(i - 2).word());
    }

    /** {@code BID, second dose at 2 pm}, {@code 1-2 tabs, second tab if needed}: one of the doses that are written. */
    private static boolean isAlreadyCounted(SigPhraseScan scan, int i, int next) {
        SigTokens tokens = scan.tokens;
        int number = SigVocabulary.ORDINALS.getOrDefault(tokens.at(tokens.skip(i, "a", "the", "your")).word(), 0);
        Dose dose = scan.last(Dose.class);
        Schedule often = scan.last(Schedule.class);
        boolean ofTheDay = often != null && often.isDailyRate() && often.times() >= number
                && !scan.timings.isMinutesLater(next) && !scan.conditions.isConditionalClause(i)
                && !tokens.is(next, "as", "for", "prn");
        return number > 0 && (ofTheDay || dose != null && dose.max().wholeValue() >= number);
    }

    /** {@code 1 puff BID plus 1 puff prn}, not {@code 1 tab BID and 1 tab prn at bedtime}: the position after it. */
    private static int moreAsNeeded(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean joined = scan.hasStarted() && scan.isScheduled() && tokens.is(i - 1, "and", "&", "+", "plus");
        PhraseMatch<Dose> dose = joined ? scan.doses.dose(i) : null;
        dose = joined && dose == null ? scan.doses.bareDose(i) : dose;             // "1 inh prn"
        if (dose == null) {
            return NOT_MINE;
        }
        PhraseMatch<SigPhrase.Route> route = scan.sites.route(dose.next());
        int needed = scan.doses.asNeeded(route == null ? dose.next() : route.next());
        for (int at = needed; needed > 0 && !tokens.isEnd(at) && !tokens.endsSentence(at)
                && !tokens.is(at, ",", ")", "max", "maximum", "up", "no", "not"); at++) {
            if (scan.schedules.schedule(at) != null) {
                return NOT_MINE;
            }
        }
        return needed;
    }

    private static boolean isDoseAfterExtra(SigPhraseScan scan, int i) {
        return scan.tokens.isEnd(i)
                || scan.tokens.is(i, "dose", "doses", "if", "when", "as", "for", "prn", "at", ".", ",")
                || scan.amounts.amount(i) != null || scan.amounts.unit(i) != null || scan.schedules.schedule(i) != null;
    }

    /** {@code Extra doses may cause drowsiness}. */
    static int adviceOnExtraDoses(SigPhraseScan scan, int i) {
        boolean advice = scan.mode() == Mode.OPENING && scan.tokens.is(i, "extra", "additional")
                && scan.tokens.is(i + 1, "dose", "doses")
                && scan.tokens.is(i + 2, "will", "may", "can", "do", "are", "is", "should", "could", "cause");
        return advice ? scan.note(i) : NOT_MINE;
    }

    /**
     * {@code may take an extra tablet if needed}, {@code can use it more often}, {@code may take TID}: more than the
     * dose that is written may be used, and nobody can tell how much.
     */
    static int moreAllowed(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "may", "can") || !scan.hasStarted()) {
            return NOT_MINE;
        }
        if (scan.conditions.isDownwards(i + 1)) {
            // "may reduce to 1 tab": what is written is the most that is used
            PhraseMatch<Dose> less = scan.doses.dose(tokens.skip(i + 2, "down", "back", "the", "your", "dose", "dosage",
                    "to", "by"));
            boolean later = tokens.isNumber(i - 2) && SigVocabulary.DAYS_IN.containsKey(tokens.at(i - 1).word());
            if (later && !scan.has(Course.class)) {
                scan.doubt(SigDoubt.LENGTH_OPEN, i);                               // "in 7 days may reduce to 1 tab"
            }
            scan.openNegatedNote();
            return less == null ? i + 2 : less.next();
        }
        boolean verb = tokens.in(i + 1, SigVocabulary.METHODS) || tokens.is(i + 1, "add", "have", "need", "require");
        int at = tokens.skip(verb ? i + 2 : i + 1, "it", "this", "them", "up", "to");
        int second = tokens.is(at, "a", "an") ? at + 1 : tokens.isNumber(at) ? scan.amounts.range(at).next() : at;
        boolean extra = verb && tokens.is(second, "extra", "additional", "another", "more", "second", "third", "fourth")
                && isDoseAfterExtra(scan, second + 1);
        boolean oftener = tokens.is(at, "more") && tokens.is(at + 1, "often", "frequently");
        boolean twice = tokens.is(i + 1, "double") && tokens.is(tokens.skip(i + 2, "the", "dose", "up"), "if", "when",
                "as", "prn", ".", ",", ")", "x", "for");
        PhraseMatch<Schedule> schedule = verb ? scan.schedules.schedule(at) : null;
        boolean asOften = schedule == null || !isMoreOften(schedule.phrase(), scan.last(Schedule.class));
        boolean added = tokens.is(i + 1, "add") && (scan.doses.dose(second) != null
                || scan.schedules.schedule(second) != null && tokens.is(second + 1, "dose"));
        if (!extra && !oftener && !twice && !added && asOften) {
            PhraseMatch<Dose> less = verb ? smallerDose(scan, at) : null;
            if (less != null) {
                scan.openNegatedNote();
            }
            return less == null ? NOT_MINE : less.next();
        }
        if (asOften && !twice) {
            scan.doubtExtraDose(i + 1);
        } else {
            scan.doubtChange(i + 1);
        }
        scan.openNegatedNote();
        return i + 1;
    }

    private static boolean isMoreOften(Schedule other, Schedule known) {
        return known != null && !known.isOnce() && !other.isOnce()
                && other.times() * (long) known.days() > known.times() * (long) other.days();
    }

    /** {@code may take 1/2 tab if drowsy}: the written dose is the largest that is used. */
    private static PhraseMatch<Dose> smallerDose(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> other = scan.doses.dose(i);
        Dose known = scan.last(Dose.class);
        boolean less = other != null && known != null && known.unit() == other.phrase().unit()
                && known.max().isAbove(other.phrase().max());
        PhraseMatch<Schedule> often = less ? scan.schedules.schedule(other.next()) : null;
        return less && (often == null || !isMoreOften(often.phrase(), scan.last(Schedule.class))) ? other : null;
    }

    // ---- the same dose once more

    /**
     * {@code if vomits repeat dose}, {@code if no better in 2 hours may repeat}, {@code if pain persists take another}:
     * another dose may be taken.
     */
    static int repeatInsideNote(SigPhraseScan scan, int i) {
        boolean open = scan.hasStarted() && !scan.conditions.isDenied(i) && scan.conditions.isConditionalClause(i);
        boolean repeat = open && scan.tokens.is(i, "repeat", "repeated")
                && isRepeatOfDose(scan, i, scan.tokens.is(i - 1, "may", "can"));
        boolean further = open && !(scan.last() instanceof SigPhrase.Doubtful)
                && (scan.tokens.in(i - 1, SigVocabulary.METHODS) || scan.tokens.is(i - 1, ",", "then"))
                && (scan.timings.furtherDose(i) != null
                        || scan.tokens.in(i - 1, SigVocabulary.METHODS) && scan.tokens.isNumber(i)
                        && scan.tokens.is(i + 1, "dose", "doses"));
        if (!repeat && !further) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.MAY_REPEAT, i);
        return i + 1;
    }

    /** An instruction to repeat at a site is a further administration, even after a course length. */
    static boolean repeatsAtSite(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "repeat", "repeated") || scan.conditions.isDenied(i)) {
            return false;
        }
        int next = tokens.skip(i + 1, "the", "this", "same", "dose", "doses", "once");
        if (scan.sites.site(next) != null) {
            return true;
        }
        int side = tokens.skip(next, "on", "in", "into", "to", "for", "the", "your");
        return tokens.is(side, "other", "opposite") && tokens.is(side + 1, "side", "eye", "ear");
    }

    /**
     * {@code may repeat in 2 hours}, {@code repeat if needed}: another dose may be taken. {@code repeat x 3} is about
     * refills, and so is {@code may repeat x 3} after a length or a count for the pharmacy; {@code repeat BW} is a
     * test.
     */
    static boolean isRepeatOfDose(SigPhraseScan scan, int i, boolean may) {
        SigTokens tokens = scan.tokens;
        int next = tokens.skip(i + 1, "the", "this", "same", "dose", "doses", "once", "one", "1", "time");
        boolean ofDose = tokens.is(i, "repeat", "repeated") && (next > i + 1 || tokens.isEnd(next)
                || tokens.at(next).kind() == SigToken.Kind.PUNCTUATION || tokens.isNumber(next)
                || tokens.is(next, "x", "in", "after", "within", "every", "if", "as", "when", "prn", "until", "up")
                // "repeat q4h prn", but not "BID x 3 days then 4 days off, repeat weekly"
                || !(scan.lastBeforeJoint() instanceof SigPhrase.DaysOff) && scan.schedules.schedule(next) != null);
        if (!ofDose) {
            return false;
        }
        SigPhrase before = scan.lastBeforeJoint();
        boolean refills = before instanceof Course || before instanceof SigPhrase.Dispensed
                || !may && !(before instanceof SigPhrase.DaysOff) && (tokens.is(i + 1, "x") || tokens.isNumber(i + 1));
        return !refills || scan.timings.isWithinHours(tokens.skip(i + 1, "x", "once", "1", "one", "the", "dose"))
                || isOneMoreDose(scan, i + 1, may);
    }

    /**
     * After a course, {@code repeat x 1} is a refill. {@code repeat the dose}, {@code repeat once},
     * {@code repeat x 1 if not asleep} and {@code may repeat x 1} of a dose at bedtime may be one more dose.
     */
    private static boolean isOneMoreDose(SigPhraseScan scan, int i, boolean may) {
        SigTokens tokens = scan.tokens;
        boolean one = tokens.is(i, "x") && tokens.at(i + 1).wholeValue() == 1;
        Schedule often = scan.last(Schedule.class);
        boolean atBedtime = may && often != null && often.isMoments()
                && often.moments().equals(Set.of(DayMoment.Part.BEDTIME));
        return tokens.is(tokens.skip(i, "the", "this", "same"), "dose", "once")
                || one && (atBedtime || scan.timings.isOnlyIfNeeded(i + 2));
    }
}
