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

import java.util.Set;

/**
 * Recognises non-dosing remarks about clinical checks, holds, patient complaints, follow-up advice,
 * and dose handling ({@code recheck INR in 2 days}, {@code hold x 2 days}, {@code wear sling x 2 weeks},
 * {@code rinse mouth after use}).
 *
 * <p>Non-dose amounts and dates live in {@link AsideAmountParser}; relative dose timing, meals,
 * waking hours, and extra-dose cues live in {@link NoteTimingParser}.
 *
 * @since 2026-12-22
 */
final class NoteParser {

    /** Verbs that hold a drug for some time. */
    static final Set<String> HOLDS = Set.of("hold", "withhold", "skip", "omit", "stop", "pause");

    /** What a sentence about the patient's complaint opens with. */
    private static final String[] COMPLAINTS = {"symptoms", "sx", "hx", "history", "had", "has", "having",
            "cough", "rash", "fever",
            "pain", "headache", "nausea", "vomiting", "diarrhea", "diarrhoea", "constipation",
            "insomnia", "itch", "itching",
            "swelling", "sick", "ill", "unwell", "off"};

    /** Verbs that say how a dose is handled each time it is taken. */
    private static final String[] HANDLED = {"rinse", "shake", "spit", "swish", "gargle", "crush",
            "crushed", "chew", "chewed",
            "dissolve", "swallow", "mix", "massage", "rub", "wipe", "blot", "rotate", "clean", "wash",
            "tilt", "breathe", "exhale",
            "press", "wait"};

    /** Verbs of advice that is followed for some time: {@code wear sling x 2 weeks}. */
    static final Set<String> LASTING = Set.of("wear", "sleep", "rest", "elevate", "stay", "remain", "avoid", "ice",
            "soak", "limit", "refrain", "abstain", "drive", "drink", "swim", "exercise", "work");
    /** {@code no sex x 7 days}. */
    static final Set<String> ABSTAINED_FROM = Set.of("sex", "sexual", "intercourse", "alcohol", "sports", "gym",
            "swimming", "lifting", "driving", "work", "school", "exercise");
    /** What is kept dry or clean for some time, unlike a bottle that is kept in the fridge. */
    private static final String[] KEPT = {"dressing", "area", "cast", "splint", "brace", "sling", "site", "incision",
            "bandage", "skin", "off", "still", "elevated"};

    /** Words that open a check of something measured. */
    static final Set<String> CHECKS = Set.of("check", "recheck", "monitor", "measure", "test", "record", "track");

    /** Words of something that is measured or done some time later. */
    static final Set<String> LATER = Set.of("follow", "followup", "follow-up", "fu", "f", "rtc", "rv", "appt",
            "appointment", "return", "review", "reassess", "re-assess", "reevaluate", "re-evaluate", "recheck",
            "re-check", "check", "monitor", "test", "tests", "measure", "weigh", "see", "seen", "call", "book",
            "report", "contact", "refill", "refills", "renew", "renewal", "replace", "discard", "cancel", "visit",
            "back", "lab", "labs", "bloodwork", "blood", "bw", "level", "levels", "culture", "swab", "x-ray",
            "ultrasound", "scan", "referral", "refer", "consult", "surgery", "op", "postop", "until", "next", "last",
            "since", "wait", "good", "expires", "expiry", "keep", "store", "reduce", "increase", "stop", "hold");

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final DoseParser doses;

    /**
     * Reads the checks, holds, advice, and handling notes of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     * @param doses     DoseParser reader of its doses
     */
    NoteParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules, DoseParser doses) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        this.doses = doses;
    }

    // ---- checks, holds and handling

    /**
     * Whether the clause around a position is about something measured: {@code recheck INR in 2 days}.
     *
     * @param i int position
     * @return boolean {@code true} when a measurement opens the clause
     */
    boolean isAboutMeasurement(int i) {
        int at = tokens.skip(tokens.clauseStart(i), "check", "recheck", "repeat", "monitor", "measure",
                "test", "your", "the",
                "please", "home", "serum", "fasting");
        return tokens.at(at).kind() == SigToken.Kind.MEASUREMENT || tokens.is(at, "blood", "bloodwork", "lab", "labs");
    }

    /**
     * Whether a length says how long something is checked, not how long the drug
     * is taken: {@code check BP daily x 7 days}, {@code INR weekly x 30 days},
     * but not {@code eGFR 60 x 30 days}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when it directly follows a check, without a comma or a full stop
     */
    boolean isLengthOfCheck(int opened, int i) {
        int opens = i;
        while (opens > opened && !tokens.endsSentence(opens - 1)
                && !tokens.is(opens - 1, ",", "(", ")", "and", "&", "then")) {
            opens--;
        }
        if (tokens.is(opens - 1, "with")) {
            return false;                                                          // "BID with weekly INR x 30 days"
        }
        opens = tokens.skip(opens, "please", "also", "with", "to");
        if (opens >= i || tokens.in(opens, CHECKS)) {
            return opens < i;
        }
        boolean often = isMeasured(opens);
        int at = opens;
        while (often && at < i && schedules.schedule(at) == null) {
            at++;
        }
        return often && at < i;
    }

    /**
     * Whether something is measured at a position, with or without how often: {@code BP}, {@code weekly INR},
     * {@code daily weights}.
     *
     * @param i int position
     * @return boolean {@code true} when a measurement follows
     */
    boolean isMeasured(int i) {
        PhraseMatch<Schedule> often = schedules.schedule(i);
        int what = often == null ? i : often.next();
        return tokens.at(what).kind() == SigToken.Kind.MEASUREMENT
                || tokens.is(what, "blood", "bloodwork", "lab", "labs")
                || often != null
                && tokens.is(what, "weight", "weights", "weighing", "test", "tests", "testing", "monitoring");
    }

    /**
     * Whether a line holds nothing but a measurement and its target, and the next line says how often it is checked.
     *
     * @param i int position of the line end
     * @return boolean {@code true} for {@code INR 2.0-3.0} above {@code twice weekly}
     */
    boolean isMeasurementHeading(int i) {
        boolean heading = tokens.at(i).kind() == SigToken.Kind.LINE_BREAK && isAboutMeasurement(i)
                && schedules.schedule(i + 1) != null && !doses.opensDose(i + 1);
        for (int at = tokens.clauseStart(i); heading && at < i; at++) {
            heading = tokens.at(at).kind() != SigToken.Kind.WORD
                    || tokens.is(at, "target", "goal", "check", "recheck", "repeat", "monitor");
        }
        return heading;
    }

    /**
     * Whether a semicolon or a colon only separates two parts of a check: {@code Monitor BP weekly; daily if high},
     * {@code BP: twice weekly}.
     *
     * @param i int position of the semicolon or the colon
     * @return boolean {@code true} when a schedule without a dose follows a measurement
     */
    boolean isCheckContinued(int i) {
        int next = tokens.skip(i + 1, "\n");
        return tokens.is(i, ";", ":") && isAboutMeasurement(i) && schedules.schedule(next) != null
                && !doses.opensDose(next);
    }

    /**
     * Whether a colon stands before a result: {@code Last INR on 1/4: 2.5}, {@code INR: 2.5 daily}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the colon
     * @return boolean {@code true} when something was measured and a number without a unit of dosing follows
     */
    boolean isResult(int opened, int i) {
        AmountParser.Range result = tokens.is(i, ":") && isMeasurementNamed(opened, i) ? amounts.range(i + 1) : null;
        return result != null && amounts.unit(result.next()) == null;
    }

    /**
     * Whether a colon stands between something measured and a number that may be its result or the dose:
     * {@code INR: 2.5 mg daily}. No dose is written as {@code INR: 1 tab daily} for its result.
     *
     * @param opened int position where the note opened
     * @param i      int position of the colon
     * @return boolean {@code true} when the number is not a whole one and has a unit of dosing
     */
    boolean isResultOrDose(int opened, int i) {
        boolean heading = tokens.is(i, ":") && opened == i - 1 && tokens.at(opened).kind() == SigToken.Kind.MEASUREMENT;
        AmountParser.Range result = heading ? amounts.range(i + 1) : null;
        return result != null && result.whole() < 0 && amounts.unit(result.next()) != null;
    }

    /**
     * Whether something measured is named in a note.
     *
     * @param opened int position where the note opened
     * @param end    int position up to which it is read
     * @return boolean {@code true} for {@code Last INR on 1/4}
     */
    boolean isMeasurementNamed(int opened, int end) {
        int at = opened;
        while (at < end && tokens.at(at).kind() != SigToken.Kind.MEASUREMENT) {
            at++;
        }
        return at < end;
    }

    /**
     * Whether a length says how long a drug is held, not how long it is taken: {@code hold x 2 days},
     * {@code hold metformin x 3 days}, but not {@code hold if SBP < 100 x 7 days}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when only the name of what is held stands between
     */
    boolean isLengthOfHold(int opened, int i) {
        int before = i - 1;
        while (tokens.is(before, "dose", "doses", "it", "the", "drug", "medication", "med", "for")) {
            before--;
        }
        if (tokens.in(before, HOLDS)) {
            return true;
        }
        boolean names = tokens.in(opened, HOLDS);
        for (int at = opened + 1; names && at < i; at++) {
            names = tokens.isWord(at)
                    && !tokens.is(at, "if", "when", "unless", "for", "before", "until", "while", "during", "as", "and");
        }
        return names;
    }

    /** In {@code if fever lasts more than 3 days call the clinic}, the condition governs a follow-up. */
    boolean isFollowUpCondition(int i) {
        if (!tokens.is(i + 2, "lasts", "persists", "continues") || !ComplaintWords.contains(tokens.at(i + 1).word())) {
            return false;
        }
        int at = tokens.skip(i + 3, "for", "more", "longer", "than", "over");
        if (tokens.isNumber(at)) {
            if (!SigVocabulary.DAYS_IN.containsKey(tokens.at(at + 1).word())
                    && !tokens.in(at + 1, SigVocabulary.HOUR_WORDS)
                    && !tokens.in(at + 1, SigVocabulary.SHORT_TIME_WORDS)) {
                return false;
            }
            at += 2;
        }
        return tokens.in(tokens.skip(at, ","), LATER);
    }

    /**
     * Whether a note that is a sentence of its own tells how long a complaint has lasted: {@code Rash x 2 weeks}.
     *
     * @param opened int position where the note opened
     * @return boolean {@code true} when it opens with a complaint
     */
    boolean isLengthOfComplaint(int opened) {
        return tokens.clauseStart(opened) == opened && tokens.is(opened, COMPLAINTS);
    }

    /**
     * Whether a length may be that of the advice before it: {@code wear sling x 2 weeks}. After a comma it is that of
     * the treatment, as in {@code avoid alcohol, x 10 days}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when the note opens with such advice
     */
    boolean isLengthOfAdvice(int opened, int i) {
        int at = tokens.skip(opened, "please", "also", "and", "do", "not", "don't", "no", "to");
        int kept = tokens.skip(at + 1, "the", "your", "affected", "all");
        boolean lasting = tokens.in(at, LASTING) && !tokens.is(at + 1, "upright", "seated", "sitting")
                || tokens.is(at - 1, "no") && tokens.in(at, ABSTAINED_FROM) && tokens.clauseStart(opened) == opened
                || tokens.is(at, "keep") && (tokens.is(kept, KEPT) || ComplaintWords.contains(tokens.at(kept).word()));
        for (int k = opened; k < i && lasting; k++) {
            // "keep ear upward 5 minutes x 7 days"
            lasting = !tokens.in(k, SigVocabulary.HOUR_WORDS) && !tokens.is(k, "min", "mins", "minute", "minutes");
        }
        return lasting && !tokens.is(i - 1, ",", ")", ";") && !isMeasurementNamed(opened, i);
    }

    /**
     * Whether a note is about something that is measured or done later, so that a number of days after it says when:
     * {@code recheck BP, 2 weeks}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when such a word stands between
     */
    boolean isAboutLater(int opened, int i) {
        for (int at = opened; at < i; at++) {
            if (LATER.contains(tokens.at(at).word()) || tokens.at(at).kind() == SigToken.Kind.MEASUREMENT) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a note says how each dose is handled: {@code rinse mouth after use}, {@code do not crush or chew}.
     *
     * @param opened int position where the note opened
     * @return boolean {@code true} when it opens with such a verb
     */
    boolean isAboutHandling(int opened) {
        int at = tokens.skip(opened, "do", "not", "don't", "dont", "never", "please", "may", "can", "be", "should",
                "must");
        int old = tokens.skip(at + 1, "the", "your", "any");
        // "remove old patch first", "remove at bedtime", but not "remove for 3 days"
        boolean patch = tokens.is(at, "remove", "removing")
                && (SigVocabulary.DAY_PARTS.containsKey(tokens.at(old).word())
                || tokens.is(old, "old", "previous", "prior", "existing", "used", "last", "patch", "at", "in", "every",
                "each", "before", "after"));
        return patch || tokens.is(at, HANDLED);
    }

    /**
     * Whether a position lies in a bracket that opens with advice or a measurement.
     *
     * @param i int position
     * @return boolean {@code true} for {@code (check BP ...}
     */
    boolean isInAdviceBracket(int i) {
        int start = tokens.clauseStart(i);
        return tokens.is(start - 1, "(")
                && (tokens.in(start, SigVocabulary.ADVICE) || tokens.at(start).kind() == SigToken.Kind.MEASUREMENT);
    }
}
