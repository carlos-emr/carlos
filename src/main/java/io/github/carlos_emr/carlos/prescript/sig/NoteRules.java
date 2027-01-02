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
 * Rules for the parts of a direction that are not a dose: advice, conditions and remarks.
 *
 * <p>A note opens with a word that says so and lasts to the end of its sentence, or until a new
 * instruction clearly begins. What a note says never adds to the quantity. A note that makes another
 * dose depend on a condition, or that changes the dose, leaves a {@link SigDoubt} instead, so that
 * the prescriber decides.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class NoteRules {

    /** Verbs that say how to take a dose and, without an amount, open a remark. */
    private static final Set<String> HANDLING = Set.of("drink", "swallow", "suck", "chew", "dissolve", "place",
            "put", "massage", "rub");
    private static final Set<String> PURPOSE_WORDS = Set.of("increase", "decrease", "reduce", "adjust");
    private static final Set<String> PROHIBITION_WORDS = Set.of("do", "don't", "dont", "never", "avoid", "no", "not",
            "cannot", "can't", "without");
    private static final Set<String> SITE_EXCLUSIONS = Set.of("skip", "omit", "exclude", "excluding", "except",
            "avoid", "éviter", "évitez", "eviter", "evitez");
    private static final Set<String> CONDITION_WORDS = Set.of("if", "unless", "when", "should", "while");
    private static final Set<String> OMISSION_QUALIFIERS = PhraseRuleTable.union(
            PhraseRuleTable.union(CONDITION_WORDS, SigVocabulary.WEEKDAYS.keySet()), SigVocabulary.DAY_PARTS.keySet(),
            "on", "for", "every", "except", "until", "today", "tomorrow", "tonight", "after", "before", "during",
            "at", "once", "in", "this", "each");

    static final Spec PURPOSE_SPEC = PhraseRuleTable.specWords("NoteRules.purpose", NoteRules::purpose, PURPOSE_WORDS);
    static final Spec REST_BETWEEN_DOSES_SPEC = PhraseRuleTable.specWords("NoteRules.restBetweenDoses",
            NoteRules::restBetweenDoses, CycleParser.REST_LEADERS);
    static final Spec TECHNIQUE_SPEC = PhraseRuleTable.specWords("NoteRules.technique",
            NoteRules::technique, PhraseRuleTable.union(SigVocabulary.TECHNIQUES, "change", "replace"));
    static final Spec PROHIBITION_SPEC = PhraseRuleTable.specWords("NoteRules.prohibition",
            NoteRules::prohibition, PROHIBITION_WORDS);
    static final Spec CONDITION_OPENS_SPEC = PhraseRuleTable.specWords("NoteRules.conditionOpens",
            NoteRules::conditionOpens, PhraseRuleTable.union(CONDITION_WORDS, "once"));
    static final Spec OTHER_INSTRUCTION_SPEC = PhraseRuleTable.specWords("NoteRules.otherInstruction",
            NoteRules::otherInstruction, SigVocabulary.METHODS);
    static final Spec EVEN_THOUGH_SPEC = PhraseRuleTable.specWords("NoteRules.evenThough",
            NoteRules::evenThough, "even", "including");
    static final Spec HANDLING_SPEC = PhraseRuleTable.specWords("NoteRules.handling",
            NoteRules::handling, PhraseRuleTable.union(HANDLING, "pump", "off", "wash"));
    static final Spec ADVICE_SPEC = PhraseRuleTable.specWords("NoteRules.advice",
            NoteRules::advice, PhraseRuleTable.union(SigVocabulary.ADVICE, "repeated"));
    static final Spec LENGTH_OF_STATE_SPEC = PhraseRuleTable.specWords("NoteRules.lengthOfState",
            NoteRules::lengthOfState, "for", "x");
    static final Spec DOSE_AFTER_CONDITION_SPEC = PhraseRuleTable.specWords("NoteRules.doseAfterCondition",
            NoteRules::doseAfterCondition, "then");
    static final Spec DOSE_INSIDE_NOTE_SPEC = PhraseRuleTable.specAny("NoteRules.doseInsideNote",
            NoteRules::doseInsideNote);
    static final Spec CHANGE_INSIDE_NOTE_SPEC = PhraseRuleTable.specAny("NoteRules.changeInsideNote",
            NoteRules::changeInsideNote);
    static final Spec EXCLUDED_SITE_SPEC = PhraseRuleTable.specAny("NoteRules.excludedSite", NoteRules::excludedSite);
    static final Spec DIRECT_SITE_EXCLUSION_SPEC = EXCLUDED_SITE_SPEC.onlyWords(SITE_EXCLUSIONS);
    static final Spec LATE_SITE_SPEC = PhraseRuleTable.specAny("NoteRules.lateSite", NoteRules::lateSite);
    static final Spec LATE_LENGTH_SPEC = PhraseRuleTable.specWords("NoteRules.lateLength",
            NoteRules::lateLength, "x", "for");
    static final Spec LENGTH_IN_CONDITION_SPEC = PhraseRuleTable.specAny("NoteRules.lengthInCondition",
            NoteRules::lengthInCondition);
    static final Spec INSTRUCTION_AFTER_NOTE_SPEC = PhraseRuleTable.specWords("NoteRules.instructionAfterNote",
            NoteRules::instructionAfterNote, SigVocabulary.METHODS);
    static final Spec DOSE_AFTER_NOTE_SPEC = PhraseRuleTable.specWords("NoteRules.doseAfterNote",
            NoteRules::doseAfterNote, PhraseRuleTable.union(SigVocabulary.METHODS, "please", "and", "then"));
    static final Spec FIRST_DOSE_AFTER_NOTE_SPEC = PhraseRuleTable.specAny("NoteRules.firstDoseAfterNote",
            NoteRules::firstDoseAfterNote);
    static final Spec SCHEDULE_AFTER_NAME_SPEC = PhraseRuleTable.specAny("NoteRules.scheduleAfterName",
            NoteRules::scheduleAfterName);

    private NoteRules() {
    }

    // ---- inside a note

    /**
     * {@code if BP is high then take 2 tabs}: the dose depends on the condition. {@code (check BP, then 2 tabs BID)} is
     * the next step.
     */
    static int doseAfterCondition(SigPhraseScan scan, int i) {
        boolean leads = scan.hasStarted() && scan.tokens.is(i, "then")
                && (scan.isConditional()
                        || scan.conditions.isConditionalClause(i) && scan.conditions.opensWithCondition(i))
                && (scan.schedules.schedule(i + 1) != null || scan.doses.opensDose(i + 1)
                        || scan.tokens.in(i + 1, SigVocabulary.METHODS));
        if (!leads) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.CONDITIONAL_DOSE, i + 1);
        return i + 1;
    }

    /**
     * {@code if in pain take 2 tabs}, {@code BID if severe, otherwise daily}: another dose or
     * schedule inside a condition.
     */
    static int doseInsideNote(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean advice = scan.notes.isInAdviceBracket(i);
        // "(may decrease to 1 tab BID)": what is written before is the most that is used
        boolean less = tokens.is(i - 1, "to") && scan.conditions.isDownwards(i - 2) && tokens.is(i - 3, "may", "can");
        boolean known = scan.last() instanceof SigPhrase.Doubtful;                 // "may increase to 2 tabs"
        if (!scan.hasStarted() || !advice && !scan.conditions.isConditionalClause(i) || less || known
                || scan.conditions.isDenied(i)) {
            return NOT_MINE;
        }
        PhraseMatch<Schedule> schedule = scan.schedules.schedule(i);
        PhraseMatch<Dose> bare = scan.doses.bareDose(i);
        boolean afterVerb = tokens.in(i - 1, SigVocabulary.METHODS)
                && (scan.doses.opensDose(i) || tokens.isNumber(i) && tokens.is(i + 1, "extra", "additional", "more"));
        boolean condition = !advice || scan.conditions.isConditionalClause(i);     // "(BP > 160, BID)"
        boolean newPart = tokens.is(i - 1, ",", "and", "then", "&", "or") && condition
                && (schedule != null || scan.doses.dose(i) != null
                        || bare != null && scan.schedules.schedule(bare.next()) != null);
        boolean conditionFollows = schedule != null
                && (tokens.isNumber(i - 1) && tokens.is(schedule.next(), "if", "when")
                        || tokens.is(schedule.next(), "otherwise", "instead"));
        if (!afterVerb && !newPart && !conditionFollows && !isTimedDose(scan, i)) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.CONDITIONAL_DOSE, i);
        return i + 1;
    }

    /**
     * {@code if tolerated 2 tabs HS}, {@code if BP > 160 2 tabs BID}, but not {@code if using more than 2 tabs daily}
     * or {@code if using 6 puffs per day}.
     */
    private static boolean isTimedDose(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> dose = scan.doses.dose(i);
        boolean limit = scan.tokens.at(i - 1).kind() == SigToken.Kind.COMPARISON
                || scan.tokens.is(i - 1, "than", "over", "above", "under", "below", "exceed", "exceeds", "exceeding",
                        "using", "taking", "need", "needing", "missed", "miss")
                || scan.tokens.is(i - 1, "on") && !scan.tokens.is(i - 2, "carry", "go");
        return dose != null && !limit && (scan.schedules.schedule(dose.next()) != null
                || scan.courses.course(dose.next(), false) != null);
    }

    /**
     * {@code if tolerated increase to 2 tabs}, {@code may increase as tolerated}: a change of dose inside a note.
     * {@code See doctor to titrate} comes later, and after {@code may reduce} what is written is the most that is used.
     */
    static int changeInsideNote(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean ofTheDose = tokens.is(i + 1, "to", "by", "dose") || tokens.is(i + 1, "the")
                && tokens.is(i + 2, "dose", "dosage") || scan.doses.dose(i + 1) != null;
        boolean open = !tokens.is(i, "decrease", "reduce") && scan.conditions.isOpenChange(i);
        boolean change = scan.hasStarted() && !scan.conditions.isDenied(i)
                && !scan.conditions.isLeftToThePrescriber(i)
                && (tokens.is(i, "increase", "double") && ofTheDose || open
                        || tokens.is(i, "titrate", "uptitrate") && !tokens.is(i + 1, "at") && !tokens.is(i - 1, "to"));
        if (!change) {
            return NOT_MINE;
        }
        scan.doubtChange(i);
        return i + 1;
    }

    /** Read “On Monday, omit left eye” before Monday can become a second schedule for the dose. */
    static int qualifiedSiteOmissionEnd(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (scan.isInName() || i != tokens.clauseStart(i) && !tokens.is(i - 1, ",")
                || !qualifiesOmission(tokens, i) || tokens.is(i, "once") && scan.schedules.schedule(i) != null) {
            return NOT_MINE;
        }
        // Only the local clause can qualify an omission. Never jump over a dose or a maximum.
        int verb = i + 1;
        while (verb < tokens.sentenceEnd(i) && !tokens.in(verb, SITE_EXCLUSIONS)) {
            if (tokens.is(verb, ",", "then", "max", "maximum")) {
                break;
            }
            if (tokens.isNumber(verb) && scan.doses.dose(verb) != null) {
                return NOT_MINE;
            }
            verb++;
        }
        verb = tokens.skip(verb, ",", "please", "also", "temporarily", "kindly");
        if (!tokens.in(verb, SITE_EXCLUSIONS)) {
            return NOT_MINE;
        }
        PhraseMatch<Site> site = scan.sites.site(verb + 1);
        return site != null && site.phrase().isDropOrSpraySite() ? site.next() : NOT_MINE;
    }

    private static boolean qualifiesOmission(SigTokens tokens, int i) {
        return tokens.in(i, OMISSION_QUALIFIERS)
                || tokens.is(i, "the", "le") && tokens.in(i + 1, SigVocabulary.DAY_PARTS.keySet());
    }

    /** {@code not in the left eye}, {@code omit left eye}, {@code sauf l’œil gauche}. */
    static int excludedSite(SigPhraseScan scan, int i) {
        PhraseMatch<Site> site;
        if (scan.tokens.in(i, SITE_EXCLUSIONS) && !scan.isInName()) {
            site = scan.sites.site(i + 1);
            if (site == null || !site.phrase().isDropOrSpraySite()) {
                return NOT_MINE;
            }
            if (qualifiedOmission(scan, i, site.next())) {
                return site.next();
            }
        } else {
            site = scan.hasStarted() && scan.isNegated() && scan.conditions.isDenied(i)
                    ? scan.sites.site(i) : null;
        }
        if (site == null || !site.phrase().side().isCertain() && !site.phrase().side().isPair()) {
            return NOT_MINE;
        }
        scan.add(new SigPhrase.ExcludedSite(site.phrase(), scan.tokens.span(i, site.next())));
        return site.next();
    }

    /** A conditional, time-limited or negated omission is not a ban throughout the course. */
    private static boolean qualifiedOmission(SigPhraseScan scan, int i, int next) {
        int clause = scan.tokens.clauseStart(i);
        boolean prefix = scan.conditions.isDenied(i)
                || scan.tokens.is(clause, "once") && scan.schedules.schedule(clause) == null
                || scan.conditions.isConditionalClause(i) && scan.conditions.opensWithCondition(i);
        if (!prefix && !qualifiesOmission(scan.tokens, next)) {
            return false;
        }
        int start = prefix ? clause : i;
        scan.doubt(SigDoubt.UNRESOLVED_OMISSION, start, scan.tokens.sentenceEnd(i));
        scan.openNegatedNote();
        return true;
    }

    /** {@code shake well both eyes}, {@code For redness in both eyes instill 1 drop}: a drop or spray site in a note. */
    static int lateSite(SigPhraseScan scan, int i) {
        if (scan.conditions.isDenied(i) || scan.isConditional() || scan.has(Site.class)) {
            return NOT_MINE;
        }
        boolean localForm = scan.product.is(ProductForm.Trait.EYE) || scan.product.is(ProductForm.Trait.EAR)
                || scan.product.is(ProductForm.Trait.DROPS) || scan.product.is(ProductForm.Trait.SPRAYED);
        boolean localDose = scan.last(Dose.class) instanceof Dose dose
                && (dose.unit() == DoseUnit.DROP || dose.unit() == DoseUnit.SPRAY);
        boolean local = !scan.product.is(ProductForm.Trait.ORAL_SOLID) && (localForm || scan.hasStarted() && localDose);
        if (!local && !scan.isInName()) {
            return NOT_MINE;
        }
        PhraseMatch<Site> site = scan.isInName() ? scan.sites.siteInName(i, null) : scan.sites.site(i);
        if (site == null || !site.phrase().isDropOrSpraySite() || site.phrase().side() == Site.Side.UNSTATED) {
            return NOT_MINE;
        }
        if (scan.isInName()) {
            site = togetherBeforeDose(scan, site);
        }
        if (!local && !eyeDoseAfterName(scan, i, site)) {
            return NOT_MINE;
        }
        scan.add(site.phrase());
        return site.next();
    }

    /** Keep both sides in "right eye and left eye 1 drop", including an unresolved choice with "or". */
    private static PhraseMatch<Site> togetherBeforeDose(SigPhraseScan scan, PhraseMatch<Site> first) {
        int link = first.next();
        SigTokens tokens = scan.tokens;
        if (tokens.is(link, ",") && tokens.is(link + 1, "and", "or")) {
            link++;
        }
        if (tokens.is(link, "and") && tokens.is(link + 1, "/")) {
            link += tokens.is(link + 2, "or") ? 2 : 1;                            // "et/ou" or an unfinished "et/"
        }
        if (!tokens.is(link, "and", "&", "+", "or", "/", ",", "then")) {
            return first;
        }
        PhraseMatch<Site> second = scan.sites.siteInName(link + 1, first.phrase().organ());
        if (second == null || first.phrase().organ() != Site.Organ.EYE && second.phrase().organ() != Site.Organ.EYE) {
            return first;
        }
        boolean unresolved = !tokens.is(link, "and", "&", "+")
                || first.phrase().organ() != second.phrase().organ();
        Site combined = unresolved ? first.phrase().or(second.phrase()) : first.phrase().and(second.phrase());
        return new PhraseMatch<>(combined, second.next());
    }

    /**
     * {@code Tobramycin in both eyes 1 drop}: before a dose the product name is still a note.
     * Only attach the site to an adjacent eye dose, without crossing an indication or condition.
     */
    private static boolean eyeDoseAfterName(SigPhraseScan scan, int from, PhraseMatch<Site> site) {
        if (site.phrase().organ() != Site.Organ.EYE) {
            return false;
        }
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(site.next(), ",", ":", "-");
        boolean separate = tokens.endsSentence(at);
        if (separate) {
            at++;
        }
        int amount = tokens.is(at, "instill", "instil", "apply", "use", "put", "place", "administer") ? at + 1 : at;
        PhraseMatch<Dose> dose = scan.doses.dose(amount);
        if (dose == null || dose.phrase().unit() != DoseUnit.DROP && dose.phrase().unit() != DoseUnit.APPLICATION) {
            return false;
        }
        if (separate) {
            // A site written alongside the dose in the next sentence takes precedence.
            for (int k = dose.next(); k < tokens.sentenceEnd(at); k++) {
                if (scan.sites.site(k) != null) {
                    return false;
                }
            }
        }
        for (int k = scan.noteStart(); k < site.next() - 1; k++) {
            if (tokens.is(k, "between", "dry", "except", "sauf") || tokens.in(k, CONDITION_WORDS)
                    || k < from && tokens.is(k, "for") && !tokens.is(k + 1, "use")
                    || ComplaintWords.isComplaintInName(tokens.at(k).word())) {
                return false;
            }
        }
        return true;
    }

    /** {@code until afebrile x 48 hours}: how long the fever has to be gone, not how long the drug is taken. */
    static int lengthOfState(SigPhraseScan scan, int i) {
        return scan.eventLengths.lengthOfState(i);
    }

    /**
     * {@code see doctor in 2 weeks x 7 days}: a length with {@code x} is the length of the course wherever it stands,
     * unless the note itself lasts so long. {@code rinse mouth after use for 30 days} says how each dose is handled,
     * and {@code may decrease to 1 tab BID for 30 days} how the course may end, so there {@code for} is its length too.
     */
    static int lateLength(SigPhraseScan scan, int i) {
        int opened = scan.noteStart();
        boolean length = scan.hasStarted() && scan.tokens.is(i, "x") && !scan.notes.isLengthOfHold(opened, i)
                && !scan.notes.isLengthOfCheck(opened, i) && !scan.notes.isLengthOfComplaint(opened)
                && !scan.notes.isLengthOfAdvice(opened, i)
                && BesideDoseRules.afterTestStrips(scan, scan.tokens.in(opened, SigVocabulary.METHODS)
                        ? opened + 1 : opened) < 0;
        // "may decrease to 1 tab BID for 30 days"
        boolean less = scan.tokens.is(opened, "may", "can") && scan.conditions.isDownwards(opened + 1);
        length |= scan.hasStarted() && scan.tokens.is(i, "for")
                && (less || scan.notes.isAboutHandling(opened) || isHowItIsTaken(scan, opened, i))
                && !scan.has(Course.class);
        // "then omeprazole x 4 weeks"
        PhraseMatch<Course> late = length && !scan.isInNameNote() ? scan.courses.course(i, false) : null;
        if (late == null) {
            return NOT_MINE;
        }
        if (scan.eventLengths.isOnePartAroundAnEvent(late.next())) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);
        }
        scan.add(late.phrase());
        return late.next();
    }

    /** {@code take with food for 10 days}, {@code use spacer for 30 days}, {@code finish all for 7 days}. */
    private static boolean isHowItIsTaken(SigPhraseScan scan, int opened, int i) {
        SigTokens tokens = scan.tokens;
        boolean taken = tokens.in(opened, SigVocabulary.METHODS) || tokens.is(opened, "finish", "complete", "with");
        for (int at = opened + 1; taken && at < i; at++) {
            taken = tokens.is(at, "with", "without", "food", "meals", "meal", "milk", "water", "on", "an", "empty", "stomach",
                    "before", "after", "spacer", "chamber", "a", "the", "all", "until", "gone", "finished", "to", "inside", "of",
                    "cheeks", "cheek", "each");
        }
        return taken && !scan.isConditional();
    }

    /** {@code x 7 days, if no better 14 days}: a condition decides how long the course is. */
    static int lengthInCondition(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        Course known = scan.last(Course.class);
        boolean inside = known != null && scan.conditions.isConditionalClause(i) && !scan.conditions.isDenied(i)
                && !tokens.in(i - 1, SigVocabulary.BEFORE_A_MOMENT) && !tokens.is(i - 1, "for", "than", "over", "under")
                && tokens.at(i - 1).kind() != SigToken.Kind.COMPARISON;
        PhraseMatch<Course> length = inside ? scan.courses.course(i, true) : null;
        boolean longer = length != null && length.phrase().days().isAbove(known.days())
                && (tokens.isEnd(length.next()) || tokens.endsSentence(length.next())
                        || tokens.is(length.next(), ",", ")"));
        if (!longer) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.LENGTH_OPEN, i);
        return length.next();
    }

    /** {@code do not crush, take BID}: a new instruction ends the note. */
    static int instructionAfterNote(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean verb = !scan.isConditional() && scan.hasStarted() && scan.isAfterJoint()
                && tokens.in(i, SigVocabulary.METHODS)
                && !tokens.is(i, "dose", "use") && tokens.is(i - 1, ",", "and", "&", "then", ";", ".", "\n");
        if (!verb || scan.schedules.schedule(i + 1) == null
                && (scan.sites.route(i + 1) == null || tokens.is(i + 1, "oral"))) {
            return NOT_MINE;
        }
        scan.endNegation();
        return i;
    }

    /** {@code If in pain take 1 tab BID}: a verb and an amount open a dose. */
    static int doseAfterNote(SigPhraseScan scan, int i) {
        if (scan.isNegated() || !opensNewDose(scan, i)) {
            return NOT_MINE;
        }
        if (scan.isConditional() && scan.hasStarted()) {
            scan.doubt(SigDoubt.CONDITIONAL_DOSE, i);
            return i + 1;
        }
        if (scan.isConditional()) {
            scan.add(new SigPhrase.OnCondition());
        }
        scan.endCondition();
        return i;
    }

    /** {@code Metformin 500 mg BID}: an amount opens the first dose even without a verb. */
    static int firstDoseAfterNote(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> dose = scan.hasStarted() || scan.isConditional() || scan.isNegated()
                ? null : scan.doses.dose(i);
        boolean first = dose != null
                && (!scan.tokens.in(i + 1, SigVocabulary.OTHER_MEASURES) || dose.next() > i + 2);  // "1 cm ribbon"
        if (!first) {
            return NOT_MINE;
        }
        scan.enter(Mode.DOSING);
        return i;
    }

    /** {@code For pain BID}, {@code Hydrocortisone cream at bedtime}: how often is all the direction says. */
    static int scheduleAfterName(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> often = scan.isInName() ? scan.schedules.schedule(i) : null;
        if (often == null || scan.events.moments(i, false) != null
                || scan.events.moments(often.next(), false) != null) {
            return NOT_MINE;                                                       // "1st sachet at 6 pm the day of"
        }
        // A leading rate can qualify or contradict the schedule after the dose or site.
        if (scan.firstDose() != null && !qualifiesLaterSchedule(scan, often.next())) {
            return NOT_MINE;
        }
        scan.enter(Mode.DOSING);
        return i;
    }

    /** "matin et soir 1 comprimé 1 jour sur 2" or "daily in both eyes 1 drop BID". */
    private static boolean qualifiesLaterSchedule(SigPhraseScan scan, int next) {
        if (scan.tokens.is(next, "and", "&")) {
            PhraseMatch<Schedule> second = scan.schedules.schedule(next + 1);
            if (second != null) {
                next = second.next();
            }
        }
        PhraseMatch<Site> site = scan.sites.site(next);
        PhraseMatch<Dose> dose = scan.doses.dose(site == null ? next : site.next());
        return dose != null && scan.schedules.schedule(dose.next()) != null;
    }

    /**
     * Everything else in a note is passed over, but not a count of tablets outside a condition,
     * or a number before the dose.
     */
    static int restOfNote(SigPhraseScan scan, int i) {
        // Resume at the qualifier itself. A leading drug name must not hide a stop, prohibition or PRN.
        if (scan.isInName()) {
            SigTokens tokens = scan.tokens;
            boolean denied = tokens.is(i, "contra") && tokens.is(tokens.skip(i + 1, "-"), "indicated");
            if (denied || tokens.is(i, "except", "sauf", "discontinue", "contraindicated")
                    || tokens.in(i, NoteParser.HOLDS)) {
                return scan.note(i);
            }
            boolean productNumber = tokens.is(i, "no") && (tokens.is(i + 1, ".") || tokens.isNumber(i + 1));
            boolean condition = tokens.in(i, CONDITION_WORDS) && !tokens.is(i - 1, "even", "including");
            if (condition || scan.doses.asNeeded(i) > i || tokens.in(i, PROHIBITION_WORDS) && !productNumber) {
                scan.open();
                return i;
            }
        }
        AmountParser.Range range = scan.amounts.range(i);
        if (range == null) {
            return i + 1;
        }
        int aside = scan.isInName() ? scan.asides.aside(i) : NOT_MINE;             // "Haldol 2 mg/mL 70 drops TID"
        if (aside > 0) {
            return aside;
        }
        boolean plain = scan.hasStarted() && !scan.isNegated() && !scan.isConditional()
                && !scan.tokens.is(i - 1, "from");
        // "Type 2 diabetes:", "INR 2.5, take 1 tab daily"
        boolean explained = ComplaintWords.isNumbered(scan.tokens.at(i - 1).word())
                || scan.tokens.in(range.next(), SigVocabulary.OTHER_MEASURES)
                || scan.notes.isMeasurementNamed(scan.noteStart(), i);
        if (scan.isInName() && !explained) {
            scan.leaveNumberInName(i);
        }
        if (plain && scan.amounts.isCountedUnit(range.next())) {
            scan.doubt(SigDoubt.UNREAD_AMOUNT, i);
        }
        // "Reassess xyzzy 3 daily": a dose of something, unless it says how often to check
        boolean unknownDose = scan.hasStarted() && scan.isUnknownWord(i - 1) && scan.schedules.schedule(i) == null
                && scan.schedules.schedule(range.next()) != null
                && !scan.tokens.is(scan.noteStart(), "check", "monitor", "test", "measure", "record", "weigh");
        if (unknownDose) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);
        }
        return range.next();
    }

    // ---- what opens a note

    /** {@code to increase appetite}: a purpose, not a change of dose. */
    static int purpose(SigPhraseScan scan, int i) {
        boolean purpose = scan.tokens.is(i - 1, "to") && scan.isAfterPreposition()
                && scan.tokens.in(i, PURPOSE_WORDS);
        return purpose ? i + 1 : NOT_MINE;
    }

    /** {@code , rinse and spit}: what is done after the dose. */
    static int technique(SigPhraseScan scan, int i) {
        boolean dressing = scan.tokens.is(i, "change", "replace") && scan.tokens.is(
                scan.tokens.skip(i + 1, "the", "your"), "dressing", "dressings", "bandage", "bandages", "gauze");
        boolean technique = scan.hasStarted() && scan.mode() == Mode.CONTINUING
                && (dressing || scan.tokens.in(i, SigVocabulary.TECHNIQUES))
                && !scan.tokens.is(i, "hold") && !scan.doses.opensDose(i + 1);
        if (!technique) {
            return NOT_MINE;
        }
        if (dressing && scan.isScheduled()) {
            return scan.note(i);                                                   // "1 tab BID, change dressing daily"
        }
        if (scan.tokens.is(i - 1, "and", "&", "+")) {
            scan.dropJoint();                                                      // "Swish 15 mL and spit, BID"
        }
        if (scan.tokens.is(i, "drink")) {
            scan.add(new SigPhrase.Route("PO"));                                   // "mix 17 g in water and drink"
        }
        scan.enterOpenRemark();
        return i + 1;
    }

    /** {@code rest a day after each dose}: unless the schedule leaves that much time, it is not the real one. */
    static int restBetweenDoses(SigPhraseScan scan, int i) {
        PhraseMatch<SigPhrase.DaysOff> rest = scan.cycles.restBetweenDoses(i);
        if (rest == null) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        boolean fits = often != null && often.days() > 1 && rest.phrase().days() * often.times() <= often.days();
        if (!fits) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        if (scan.hasStarted()) {
            scan.openNegatedNote();
        } else {
            scan.openAdvisoryNote();
        }
        return rest.next();
    }

    /** {@code do not crush}, {@code avoid alcohol}, but {@code do not take on dialysis days} leaves out doses. */
    static int prohibition(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.in(i, PROHIBITION_WORDS)) {
            return NOT_MINE;
        }
        int rest = tokens.skip(i, "do", "don't", "dont", "never", "no", "not", "take", "give", "use", "apply", "it",
                "this", "dose", "doses");
        int at = tokens.skip(rest, "avoid", "taking", "to", "be", "taken", "administer");
        if (tokens.is(at, "on") && SigLexer.afterUnresolvedDay(tokens, at + 1) > at + 1) {
            scan.doubt(SigDoubt.ALTERNATIVE_SCHEDULE, at + 1);                      // "not on W"
        }
        PhraseMatch<Schedule> denied = excludedRate(scan, i, at);
        if (denied != null) {
            Schedule rate = denied.phrase();
            boolean everyDay = rate.days() == 1 && rate.times() == 1
                    && tokens.is(at, "daily", "everyday", "every", "each");
            scan.add(new SigPhrase.ExcludedFrequency(rate.times(), rate.days(), everyDay, rate.moments()));
            scan.checkRateRange(at, denied);
            scan.openNegatedNote();
            return denied.next();
        }
        if (scan.hasStarted() && scan.cycles.isRest(rest)) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        return scan.note(i);
    }

    /** A warning about monitoring, such as “no daily BP checks”, does not change dosing. */
    private static PhraseMatch<Schedule> excludedRate(SigPhraseScan scan, int i, int at) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "not", "never", "don't", "dont", "avoid", "no")
                && !(tokens.is(i, "do") && tokens.is(i + 1, "not"))) {
            return null;
        }
        PhraseMatch<Schedule> denied = scan.schedules.schedule(at);
        return denied != null && (denied.phrase().isRate() || denied.phrase().isMoments())
                && !scan.notes.isMeasured(at) && !scan.conditions.isConditionalClause(i) ? denied : null;
    }

    /** {@code in pain}, {@code you have pain}, and {@code pain} alone, but not {@code pain persists}. */
    private static boolean isComplaint(SigTokens tokens, int i) {
        int complaint = tokens.skip(i, "in", "you", "have", "having");
        int end = complaint + 1;
        boolean alone = tokens.isEnd(end) || tokens.is(end, ",", "x", "for", ")", ".", "\n");
        return ComplaintWords.contains(tokens.at(complaint).word()) && (complaint > i || alone);
    }

    /** {@code if pain persists}, {@code when you feel dizzy}. */
    static int conditionOpens(SigPhraseScan scan, int i) {
        boolean once = scan.tokens.is(i, "once") && scan.tokens.is(i + 1, "you", "symptoms", "a", "opened")
                && scan.schedules.schedule(i) == null;
        if (!once && !scan.tokens.in(i, CONDITION_WORDS)) {
            return NOT_MINE;
        }
        if (scan.tokens.is(i, "if", "when") && OccasionRules.isAddedToSchedule(scan, i)
                && isComplaint(scan.tokens, i + 1)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "1 tab BID and when in pain"
        }
        int step = scan.hasStarted() && scan.tokens.is(i, "if", "when") && scan.tokens.is(i + 1, "tolerated")
                ? scan.tokens.skip(i + 2, ",") : NOT_MINE;
        if (step > 0 && scan.doses.dose(step) != null) {
            scan.enter(Mode.CONTINUING);                                          // "x 4 weeks, if tolerated 2 tabs HS"
            return step;
        }
        // "Every other day for a week only if in pain" leaves the treatment days uncertain.
        Schedule prior = scan.last(Schedule.class);
        if (prior != null && prior.basis() == Schedule.Basis.DAYS && scan.tokens.is(i, "if", "when")
                && !scan.tokens.in(i - 1, NoteParser.HOLDS) && !scan.notes.isFollowUpCondition(i)
                && (scan.tokens.is(i - 1, "only") || isComplaint(scan.tokens, i + 1))) {
            scan.doubt(SigDoubt.CONDITIONAL_DOSE, i);
        }
        // "If fever lasts ... call the clinic" conditions the follow-up, not the dose.
        if (scan.tokens.is(i, "if", "when") && scan.isAwaitingSchedule()
                && !scan.notes.isFollowUpCondition(i)) {
            scan.add(new SigPhrase.OnOccasion());
        }
        scan.openConditionalNote();
        return i + 1;
    }

    /** {@code even if you feel better}, {@code including weekends}: the drug is taken whatever happens. */
    static int evenThough(SigPhraseScan scan, int i) {
        boolean always = scan.tokens.is(i, "even") && scan.tokens.is(i + 1, "if", "when", "though", "after", "on")
                || scan.tokens.is(i, "including") && !scan.doses.opensDose(i + 1);
        return always && scan.hasStarted() ? scan.note(i) : NOT_MINE;
    }

    /** {@code Take care when driving}, {@code use sunscreen}: a verb of dosing without anything to dose. */
    static int otherInstruction(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean opens = scan.mode() == Mode.OPENING
                || scan.mode() == Mode.CONTINUING && tokens.is(i - 1, ",", "-", ";", "(")
                || scan.isAfterFrequencyOrLength() && tokens.isWord(i + 1)
                        && !tokens.in(i + 1, SigVocabulary.PREPOSITIONS)
                        && !tokens.in(i + 1, SigVocabulary.REMARKS);
        if (!opens || !scan.hasStarted() || scan.isAfterThen() || !tokens.in(i, SigVocabulary.METHODS)) {
            return NOT_MINE;
        }
        boolean dosing = scan.doses.opensDose(i + 1) || scan.schedules.schedule(i + 1) != null
                || scan.sites.route(i + 1) != null
                || scan.sites.site(i + 1) != null || scan.courses.course(i + 1, false) != null
                || scan.cycles.cycle(i + 1) != null || scan.timings.furtherDose(i + 1) != null
                || tokens.is(i + 1, "up", "an", "a", "extra", "additional")
                || tokens.is(i + 2, "extra", "additional", "more");
        if (dosing) {
            return NOT_MINE;
        }
        return scan.note(i);
    }

    /** {@code dissolve under the tongue}, {@code rub gently}: a verb of handling without an amount. */
    static int handling(SigPhraseScan scan, int i) {
        if (scan.hasStarted() && scan.tokens.is(i, "pump") && scan.tokens.is(
                scan.tokens.skip(i + 1, "the", "your"), "tragus", "ear")) {
            return scan.note(i);                                                   // "pump tragus 5 times"
        }
        if (scan.product.is(ProductForm.Trait.PATCH) && scan.has(Schedule.class) && scan.tokens.is(i, "off")
                && scan.tokens.is(i + 1, "at", "in", "overnight")) {
            return scan.note(i);                                              // "1 patch every morning, off at bedtime"
        }
        boolean drinking = scan.tokens.is(i, "drink") && !scan.hasStarted();
        boolean washing = scan.tokens.is(i, "wash") && scan.product.is(ProductForm.Trait.TOPICAL)
                && scan.mode() == Mode.OPENING && scan.firstDose() == null;        // "Wash scalp twice weekly"
        PhraseMatch<Schedule> leading = scan.schedules.schedule(i + 1);
        boolean timedDose = leading != null && scan.doses.opensDose(leading.next()); // "Place daily 1 drop"
        if (!scan.tokens.in(i, HANDLING) && !washing || drinking || scan.doses.opensDose(i + 1) || timedDose) {
            return NOT_MINE;
        }
        if (scan.mode() != Mode.OPENING) {
            scan.enter(Mode.REMARK);
        } else if (scan.firstDose() == null) {
            scan.openNameNote();                                                   // "Rub into rash TID"
        } else {
            scan.openNegatedNote();
        }
        return i + 1;
    }

    /** {@code see your doctor}, {@code may repeat in 2 hours}, {@code stop}: a new part that opens with advice. */
    static int advice(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean repeat = tokens.is(i, "repeat", "repeated");
        if (repeat && scan.hasStarted() && scan.doses.opensDose(i + 1)) {
            scan.enter(Mode.DOSING);                                               // "then repeat 1 tab bid for 1 wk"
            return i + 1;
        }
        boolean afterCount = scan.last() instanceof Course || scan.last() instanceof SigPhrase.Dispensed;
        // "BID call if worse"
        boolean runOn = scan.isAfterFrequencyOrLength() && !repeat && !tokens.is(i, "rest", "limit", "space");
        // "#60 repeat x 3"
        boolean opens = scan.isIn(Mode.OPENING, Mode.CONTINUING) || repeat && afterCount || runOn;
        if (!opens || !tokens.in(i, SigVocabulary.ADVICE)) {
            return NOT_MINE;
        }
        boolean may = tokens.is(i, "may", "can");
        int again = may ? i + 1 : i;
        int later = tokens.is(again, "repeat") ? RepeatRules.laterDose(scan, again) : NOT_MINE;
        if (later > 0) {
            return later;                                                          // "1 tab in am, may repeat in 6 h"
        }
        boolean stop = tokens.is(i, "stop", "discontinue");
        if (stop) {
            if (ChangeRules.isTimedPause(scan, i) || conflictingStop(scan, i)) {
                scan.doubt(SigDoubt.LENGTHS_DIFFER, i);
            }
            scan.add(new SigPhrase.Stop());
        }
        int cycleRepeat = tokens.is(again, "repeat")
                ? tokens.skip(again + 1, "the", "this", "same", "cycle", "course") : again;
        boolean repeatsTimes = tokens.is(again, "repeat") && scan.has(SigPhrase.DaysOff.class)
                && tokens.isNumber(cycleRepeat) && tokens.is(cycleRepeat + 1, "times", "time");
        boolean repeatsOpenCycle = tokens.is(again, "repeat") && scan.has(SigPhrase.DaysOff.class)
                && cycleRepeat > again + 1 && tokens.is(cycleRepeat - 1, "cycle", "course");
        // The site of a second course cannot be folded into the first course's route.
        if (scan.has(Course.class) && RepeatRules.repeatsAtSite(scan, again)) {
            scan.doubt(SigDoubt.SITES_UNKNOWN, again);
        } else if (scan.hasStarted() && (repeatsTimes || repeatsOpenCycle
                || RepeatRules.isRepeatOfDose(scan, may ? i + 1 : i, may)
                || may && tokens.is(i + 1, "take") && !hasRegularSchedule(scan))) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);
        }
        boolean nothingPrescribed = !may && (scan.hasStarted() || stop) || tokens.is(i, "repeat")
                || may && tokens.is(i + 1, "repeat");
        if (nothingPrescribed) {
            scan.openNegatedNote();
        } else {
            scan.openAdvisoryNote();
        }
        return i + 1;
    }

    /**
     * An unconditional “stop after 1 dose” or “discontinue in 3 days” can contradict a written course.
     * A stop alone never supplies a missing length. Only accept matching endpoints for a single course.
     */
    private static boolean conflictingStop(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i + 1, "taking", "it", "this", "medication");
        if (!tokens.is(at, "after", "in") || scan.conditions.isConditionalClause(i)) {
            return false;
        }
        if (!scan.has(Course.class) && !scan.has(SigPhrase.DoseCount.class)) {
            return false;
        }
        int number = tokens.skip(at + 1, "the");
        int ordinal = scan.schedules.ordinal(number);
        Integer unitDays = SigVocabulary.DAYS_IN.get(tokens.at(number + 1).word());
        if (ordinal > 0 && unitDays != null) {
            return !matchesCourseDays(scan, ExactAmount.of(ordinal).times(unitDays));
        }
        int amount = ordinal == 1 ? number + 1 : number;                            // "after the first 3 days"
        PhraseMatch<Course> length = scan.courses.plainLength(amount);
        if (length != null) {
            return !matchesCourseDays(scan, length.phrase().days());
        }
        if (tokens.isNumber(number) && tokens.in(number + 1, SigVocabulary.HOUR_WORDS)) {
            ExactAmount hours = tokens.at(number).value();
            return !matchesCourseDays(scan, hours.dividedBy(ExactAmount.of(ScheduleCodes.HOURS_A_DAY)));
        }
        if (tokens.is(number + 1, "dose")) {
            if (tokens.is(number, "a", "next")) {
                return !matchesDoseCount(scan, 1);
            }
            if (ordinal > 0) {
                return !matchesDoseCount(scan, ordinal);
            }
        }
        AmountParser.Range count = scan.amounts.range(amount);
        return count != null && tokens.is(count.next(), "dose", "doses")
                && (!count.min().sameValue(count.max()) || count.whole() <= 0 || !matchesDoseCount(scan, count.whole()));
    }

    private static boolean matchesCourseDays(SigPhraseScan scan, ExactAmount days) {
        return scan.countOf(Course.class) == 1 && scan.last(Course.class).days().sameValue(days);
    }

    private static boolean matchesDoseCount(SigPhraseScan scan, int count) {
        SigPhrase.DoseCount doses = scan.last(SigPhrase.DoseCount.class);
        if (doses != null) {
            return scan.countOf(SigPhrase.DoseCount.class) == 1 && doses.count() == count;
        }
        if (scan.countOf(Course.class) != 1 || scan.countOf(Schedule.class) != 1) {
            return false;
        }
        ExactAmount times = scan.last(Course.class).administrations(scan.last(Schedule.class));
        return times != null && times.wholeValue() == count;
    }

    private static boolean hasRegularSchedule(SigPhraseScan scan) {
        Schedule known = scan.last(Schedule.class);
        return known != null && !known.isOnce() && !scan.has(SigPhrase.AsNeeded.class)
                && !scan.has(SigPhrase.OnCondition.class);
    }

    /**
     * Whether a verb with an amount stands at a position: {@code please take 2 tabs}.
     *
     * @param scan SigPhraseScan the reader
     * @param i    int position
     * @return boolean {@code true} when a dose clearly opens there
     */
    static boolean opensNewDose(SigPhraseScan scan, int i) {
        int verb = scan.tokens.skip(i, "please", "and", "then");
        return scan.tokens.in(verb, SigVocabulary.METHODS) && !scan.tokens.is(verb, "dose")
                && scan.doses.opensDose(verb + 1);
    }
}
