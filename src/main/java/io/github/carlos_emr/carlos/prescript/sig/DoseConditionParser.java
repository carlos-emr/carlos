/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Finds what makes a dose conditional or changes it: holds ({@code hold if SBP < 100}, not a dose
 * form kept in place or a missed dose skipped), dose changes and extra doses
 * ({@code double the dose}, {@code take an extra tablet}), vital-sign and laboratory thresholds
 * ({@code if INR > 3}), and rates that apply only under a condition. A negation governs a hold or
 * a change when it, or a list of single verbs it governs, comes directly before it.
 *
 * <p>Every question is asked of a region of one text and answered with a boolean or a
 * {@link TextSpan}; the class splits no text into sentences or steps.
 *
 * @since 2026-12-20
 */
public final class DoseConditionParser {

    /** Shared stateless default instance. */
    public static final DoseConditionParser DEFAULT = new DoseConditionParser();

    private static final String CONDITION_MEASUREMENT_TEXT =
            "(?:BP|SBP|DBP|INR|SpO2|O2\\h++sats?|HR|heart\\h++rate|pulse|BG|temperature|glucose|blood\\h++(?:pressure|glucose|sugars?|work|tests?))\\b";
    private static final Pattern CONDITION_LEAD = Pattern.compile("\\b" + CONDITION_PREFIX, Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_MEASUREMENT_TOKEN = Pattern.compile("\\b" + CONDITION_MEASUREMENT_TEXT, Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_LEVEL = Pattern.compile("(?:high|low)(?:er)?\\b", Pattern.CASE_INSENSITIVE);

    private static final String THRESHOLD_QUALIFIER =
            "(?:\\h++(?:at\\h++(?:home|(?:the\\h++)?lab)|in\\h++clinic|\\(?(?:sitting|standing)(?:\\h++and\\h++standing)?\\)?|readings?))*+";
    private static final String THRESHOLD_VERB =
            "(?:\\h++(?:is|are|remains?|stays?|drops?|falls?|rises?|goes?|exceeds?))?";
    private static final Pattern THRESHOLD_AFTER = Pattern.compile(
            THRESHOLD_QUALIFIER + THRESHOLD_VERB
                    + "\\h*+(?:[<>=\\u2264\\u2265]|(?:above|below|over|under|high(?:er)?|low(?:er)?|(?:greater|more|less|fewer|higher|lower)\\h++than)\\b)",
            Pattern.CASE_INSENSITIVE);

    /**
     * The value a condition is measured against, read directly after it: one number or a range
     * ({@code 140}, {@code 120-140}, {@code 2.0 to 3.0}), with an optional comparison sign and the
     * readings, verb and comparison word {@link #THRESHOLD_AFTER} reads.
     */
    private static final Pattern THRESHOLD_VALUE = Pattern.compile(
            THRESHOLD_QUALIFIER + THRESHOLD_VERB
                    + "(?:\\h*+(?:[<>=\\u2264\\u2265]++|(?:above|below|over|under|between|(?:greater|more|less|fewer|higher|lower)\\h++than)\\b))?+"
                    + "\\h*+\\d++(?:\\.\\d++)?+(?:\\h*+(?:-|to|and)\\h*+\\d++(?:\\.\\d++)?+)?+",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern HOLD_VERB = Pattern.compile("\\b(?:withhold|hold|skip|omit)\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> HOLD_NEGATION_WORDS = Set.of("not", "never", "avoid", "don't", "dont", "can't", "cant", "cannot");
    /** Joins that keep a list of verbs under one negation: {@code do not crush, chew or split}. */
    private static final Set<String> NEGATION_COORDINATORS = Set.of("or", "nor");
    private static final int MAX_COORDINATED_VERBS = 6;
    private static final Set<String> MODIFICATION_BRIDGE_VERBS = Set.of("take", "use", "give", "administer");
    private static final Pattern HOLD_TERMINAL = Pattern.compile("\\h*+(?:[.,;!)\\r\\n]|\\z)");
    private static final Pattern HOLD_NON_DOSE_OBJECT = Pattern.compile(
            "\\h++(?:(?:your\\h++)?breath|bottle|inhaler|dropper|pressure|under|in\\h++mouth|upright|meals?|breakfast|lunch|dinner|food)\\b",
            Pattern.CASE_INSENSITIVE);
    /** The state a dose form is kept in place for: {@code until dissolved}, {@code until it has melted}. */
    private static final String NON_DOSE_UNTIL_STATE =
            "(?:(?:it|they|completely|fully|has|have|is|are)\\h++)*+(?:dissolve[ds]?|melt(?:ed|s)?|absorbed|dry|clear|empty)\\b";
    private static final Pattern HOLD_NON_DOSE_UNTIL = Pattern.compile(
            "\\h++until\\h++" + NON_DOSE_UNTIL_STATE, Pattern.CASE_INSENSITIVE);
    private static final Pattern HOLD_SHORT_DURATION = Pattern.compile(
            "\\h++(?:for\\h++)?(?:(?:a|an)\\h++|" + COUNT + "(?:\\h*+[-\\u2013\\u2014]\\h*+" + COUNT + ")?\\h*+)(?:seconds?|secs?|minutes?|mins?)\\b",
            Pattern.CASE_INSENSITIVE);
    /** What a hold withholds: {@code the next dose}, {@code 2 tablets}, {@code it}. */
    private static final String HOLD_DOSE_OBJECT =
            "(?:(?:the|a|an|this|that|your|next|morning|evening|night|bedtime|afternoon|noon|am|pm|hs|missed|daily|weekly|regular|scheduled|usual|subsequent|remaining|following|first|second|"
                    + DOSE_AMOUNT + ")\\h++)*+(?:doses?|tab(?:let)?s?|caps?(?:ules?)?|med(?:ication|icine)?s?|drugs?|pills?|puffs?|drops?|gtts?|injections?|therapy|treatment|it)\\b";
    /** The longest stretch of one sentence read for a withholding condition after a placed dose form. */
    private static final int PLACED_OBJECT_CONDITION_WINDOW = 80;
    /**
     * A dose form kept in place, not withheld: {@code hold the tablet under the tongue},
     * {@code hold the drop in the eye}, {@code hold it for 10 seconds}. A time of day
     * ({@code hold the dose in the morning}), a threshold ({@code hold the dose under 60}) and a
     * place followed by a withholding condition ({@code hold drops in the affected eye until
     * review}, {@code hold drops in both eyes if red}) stay holds.
     */
    private static final Pattern HOLD_PLACED_OBJECT = Pattern.compile(
            "\\h++" + HOLD_DOSE_OBJECT + "(?:\\h++(?:(?:under|beneath|between|against|inside)(?!\\h*+[0-9<>])|upright"
                    + "|(?:in|on)\\h++(?:(?:the|your|each|both|affected)\\h++)*+(?:mouth|cheeks?|tongue|eyes?|ears?|nose|nostrils?|hands?|palm|place|position))\\b"
                    + "(?![^.;!?\\r\\n]{0," + PLACED_OBJECT_CONDITION_WINDOW + "}?\\b(?:if|unless|today|tomorrow|tonight"
                    + "|until\\h++(?!" + NON_DOSE_UNTIL_STATE + ")"
                    + "|(?:for|x)\\h*+" + COUNT + "\\h*+(?:hours?|hrs?|h|days?|d|weeks?|wks?|w|months?|mos?))\\b)"
                    + "|" + HOLD_NON_DOSE_UNTIL.pattern() + "|" + HOLD_SHORT_DURATION.pattern() + ")",
            Pattern.CASE_INSENSITIVE);
    /** The dose the patient missed, as the object of a hold verb: {@code skip the missed dose}. */
    private static final Pattern HOLD_MISSED_DOSE = Pattern.compile(
            "\\h++(?:(?:the|that|this|your|a|any)\\h++)?(?:missed|forgotten)\\h++(?:doses?|tab(?:let)?s?|caps?(?:ules?)?|pills?|one)\\b",
            Pattern.CASE_INSENSITIVE);
    /** How far before a hold verb a missed-dose condition is looked for; keeps the look-back linear. */
    private static final int MISSED_DOSE_LEAD_WINDOW = 120;
    /**
     * A missed-dose condition that runs, within its sentence, up to the end of the matched region:
     * {@code If you miss a dose,} before {@code skip it}. What follows is counselling about the
     * missed dose, not a prescribed hold.
     */
    private static final Pattern MISSED_DOSE_LEAD = Pattern.compile(
            "\\bif\\h++(?:(?:(?:you|s?he|they|the\\h++patient)\\h++)?(?:miss(?:e[sd])?|forg[eo]ts?(?:\\h++to\\h++" + ADMINISTRATION_VERB + ")?)"
                    + "\\h++(?:(?:a|an|the|your|one|any)\\h++)?"
                    + "(?:doses?|tab(?:let)?s?|caps?(?:ules?)?|pills?|puffs?|drops?|injections?|applications?|one|it)"
                    + "|(?:a|an|the|your|one|any)\\h++(?:dose|tablet|capsule|pill|puff|drop|injection|application)\\h++(?:is|was|has\\h++been)\\h++(?:missed|forgotten))"
                    + "\\b[^.;!?\\r\\n]*+\\z",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HOLD_DOSE_FOLLOW = Pattern.compile(
            "\\h++(?:" + HOLD_DOSE_OBJECT
                    + "|for\\h++(?:(?:a|an)\\h++|" + COUNT + "(?![0-9.])|low\\b|high\\b|elevated\\b|bp\\b|sbp\\b|dbp\\b|systolic\\b|diastolic\\b|hr\\b|inr\\b|pulse\\b|bleeding\\b|dizziness\\b|hypotension\\b|bradycardia\\b|nausea\\b|rash\\b|surgery\\b|procedure\\b)"
                    + "|(?:x\\h*+)?" + COUNT + "\\h*+(?:hours?|hrs?|h|days?|d|weeks?|wks?|w)\\b"
                    + "|in\\h++(?:the\\h++)?(?:morning|evening|afternoon)\\b|at\\h++(?:night|bedtime|noon)\\b"
                    + "|(?:on|if|when|unless|before|after|during|until|today|tomorrow|tonight|weekends?|weekdays?|every|alternate|" + WEEKDAY + "s?)\\b)",
            Pattern.CASE_INSENSITIVE);

    /**
     * An extra dose after an administration verb: {@code an extra tablet}, {@code an extra 5 mg},
     * or a bare {@code an extra} that ends its phrase or meets a condition or a time
     * ({@code an extra if needed}). {@code an extra glass of water} adds no dose.
     */
    private static final String EXTRA_DOSE = "an?\\h++extra\\b(?:\\h++(?:" + SINGLE_DOSE_AMOUNT + "\\h*+)?"
            + "(?:tab(?:let)?s?|caps?(?:ules?)?|pills?|puffs?|inhalations?|sprays?|drops?|gtts?|units?|doses?|injections?"
            + "|applications?|suppositor(?:y|ies)|patch(?:es)?|ml|mg|mcg|one)\\b"
            + "|(?=\\h*+(?:[.,;!)\\r\\n]|\\z))"
            + "|(?=\\h++(?:if|when|as|prn|for|at|on|in|before|after|with|every|each|daily|today|tonight)\\b))";
    private static final Pattern DOSE_MODIFICATION = Pattern.compile(
            "\\b(?:increase|decrease|reduce|change|switch|titrate)(?:\\h++(?:the\\h++)?dose)?\\h++to\\h++"
                    + "(?:" + DOSE_AMOUNT + "|an?\\h++extra\\b|" + FREQUENCY_PHRASE + "|" + OD_ABBREVIATION.pattern() + ")"
                    + "|\\b(?:increase|decrease|reduce)(?:\\h++(?:the\\h++)?dose)?\\h++by\\h++" + DOSE_AMOUNT
                    + "|\\b(?:double|halve)\\h++(?:the\\h++)?dose\\b"
                    + "|\\b(?:cut|split)\\h++(?:the\\h++)?dose\\h++in\\h++half\\b"
                    + "|\\b(?:extra|additional)\\h++(?:tab(?:let)?s?|caps?(?:ules?)?|puffs?|drops?|gtts?|units?|doses?)\\b"
                    + "|\\b" + ADMINISTRATION_VERB + "\\h++" + EXTRA_DOSE,
            Pattern.CASE_INSENSITIVE);
    /**
     * An extra dose, or the next amount of a dose sequence. After punctuation or a joining word only
     * one amount counts ({@code , 2 tabs}), as in the base parser: a range there
     * ({@code Qty:30-60 tablets}) is a supply, not a second dose.
     */
    private static final Pattern ADDITIONAL_DOSE = Pattern.compile(
            "\\b" + ADMINISTRATION_VERB + "\\h++(?:" + DOSE_AMOUNT + "|" + EXTRA_DOSE + ")"
                    + "|" + STEP_JOIN + "\\s*+" + DOSE_AMOUNT + "(?!\\h*+(?:times?|x)\\b)"
                    + "|(?:[,;:.\\r\\n]|\\b(?:and|plus|or|otherwise)\\b)\\s*+" + SINGLE_DOSE_AMOUNT
                    + "\\h++(?:extra\\h++)?(?:tab(?:let)?s?|caps?(?:ules?)?|puffs?|drops?|gtts?|units?|mg|ml)\\b"
                    + "|" + EXPLICIT_FREQUENCY.pattern() + "\\h++(?:instead|otherwise)\\b",
            Pattern.CASE_INSENSITIVE);

    /**
     * Returns {@code true} when {@code text[start..end)} contains an un-negated medication hold
     * instruction (excluding physical holds like {@code hold breath 10 seconds}).
     *
     * @param text  String text to inspect
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return boolean {@code true} when a dose hold is found
     */
    public boolean hasDoseHold(String text, int start, int end) {
        return findDoseHold(text, start, end) != null;
    }

    /**
     * Returns {@code true} when {@code text[start..end)} contains an un-negated dose modification
     * or extra-dose instruction.
     *
     * @param text  String text to inspect
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return boolean {@code true} when a dose modification is found
     */
    public boolean hasDoseModification(String text, int start, int end) {
        return findDoseModification(text, start, end) != null;
    }

    /**
     * Finds the earliest clinical vital-sign or laboratory threshold condition in {@code text[start..end)}.
     *
     * @param text  String text to inspect
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return TextSpan span of the condition, or {@code null} when none is found
     */
    public TextSpan findMeasurementCondition(String text, int start, int end) {
        TextSpan found = findConditionLead(text, start, end);
        int limit = found == null ? end : found.start();
        Matcher measurement = CONDITION_MEASUREMENT_TOKEN.matcher(text).region(start, limit);
        Matcher threshold = THRESHOLD_AFTER.matcher(text);
        while (measurement.find()) {
            if (!isHoursAbbreviation(text, measurement) && threshold.region(measurement.end(), end).lookingAt()) {
                return new TextSpan(measurement.start(), threshold.end());
            }
        }
        return found;
    }

    /**
     * Finds the earliest clinical condition in {@code text}, as {@link #findMeasurementCondition(String)}
     * does, together with the value it is measured against when one is written directly after it
     * ({@code if BP 120-140}, {@code if INR 2.0-3.0}, {@code hold if SBP < 100}). The span says
     * where the condition and its threshold are written, so that their numbers are known to be
     * read; nothing else is decided by it.
     *
     * @param text String text to inspect
     * @return TextSpan span of the condition and its threshold, or {@code null} when there is no condition
     */
    public TextSpan findMeasurementConditionWithThreshold(String text) {
        TextSpan condition = findMeasurementCondition(text);
        if (condition == null) {
            return null;
        }
        Matcher value = THRESHOLD_VALUE.matcher(text).region(condition.end(), text.length());
        return value.lookingAt() ? new TextSpan(condition.start(), value.end()) : condition;
    }

    /**
     * Finds the earliest clinical condition anywhere in {@code text}.
     *
     * @param text String text to inspect
     * @return TextSpan span of the condition, or {@code null}
     */
    public TextSpan findMeasurementCondition(String text) {
        return findMeasurementCondition(text, 0, text.length());
    }

    /**
     * Finds an additional dose, active hold, or dose modification in {@code text[start..end)}.
     *
     * @param text  String text to inspect
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return TextSpan earliest matching span, or {@code null}
     */
    public TextSpan findAdditionalDose(String text, int start, int end) {
        TextSpan earliest = null;
        Matcher additional = ADDITIONAL_DOSE.matcher(text).region(start, end);
        Matcher testSupply = ATTACHED_TEST_SUPPLY_PATTERN.matcher(text);
        while (additional.find()) {
            if (isNegatedClausePrefix(text, additional.start(), false)
                    || testSupply.region(additional.start(), end).lookingAt()) {
                continue;
            }
            earliest = new TextSpan(additional.start(), additional.end());
            break;
        }
        earliest = earlierSpan(earliest, findDoseHold(text, start, end));
        return earlierSpan(earliest, findDoseModification(text, start, end));
    }

    /**
     * Returns {@code true} when a clinical condition in {@code text[start..end)} is followed by a schedule.
     *
     * @param text  String text to inspect
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return boolean {@code true} when a conditional rate exists
     */
    public boolean hasConditionalRate(String text, int start, int end) {
        TextSpan condition = findMeasurementCondition(text, start, end);
        return condition != null && hasSchedule(text.substring(condition.end(), end).replace(')', ' '));
    }

    /**
     * Returns {@code true} when {@code slice} holds a hold or a dose change that a negation governs
     * ({@code do not skip doses}, {@code never take an extra tablet}): counselling, not a dose.
     *
     * @param slice String one clause
     * @return boolean {@code true} when a negated hold or dose change is written
     */
    boolean hasNegatedHoldOrModification(String slice) {
        Matcher hold = HOLD_VERB.matcher(slice);
        while (hold.find()) {
            if (isNegatedClausePrefix(slice, hold.start(), false)) {
                return true;
            }
        }
        Matcher mod = DOSE_MODIFICATION.matcher(slice);
        while (mod.find()) {
            if (isNegatedClausePrefix(slice, mod.start(), true)) {
                return true;
            }
        }
        return false;
    }

    private TextSpan findDoseHold(String text, int start, int end) {
        Matcher verb = HOLD_VERB.matcher(text).region(start, end);
        Matcher terminal = HOLD_TERMINAL.matcher(text);
        Matcher nonDoseObject = HOLD_NON_DOSE_OBJECT.matcher(text);
        Matcher nonDoseUntil = HOLD_NON_DOSE_UNTIL.matcher(text);
        Matcher shortDuration = HOLD_SHORT_DURATION.matcher(text);
        Matcher placedObject = HOLD_PLACED_OBJECT.matcher(text);
        Matcher missedDose = HOLD_MISSED_DOSE.matcher(text);
        // Transparent bounds let the leading word boundary see the text before the look-back window.
        Matcher missedDoseLead = MISSED_DOSE_LEAD.matcher(text).useTransparentBounds(true);
        Matcher doseFollow = HOLD_DOSE_FOLLOW.matcher(text);
        while (verb.find()) {
            if (isNegatedClausePrefix(text, verb.start(), false)) {
                continue;
            }
            if (nonDoseObject.region(verb.end(), end).lookingAt()
                    || nonDoseUntil.region(verb.end(), end).lookingAt()
                    || shortDuration.region(verb.end(), end).lookingAt()
                    || placedObject.region(verb.end(), end).lookingAt()) {
                continue;
            }
            if (missedDose.region(verb.end(), end).lookingAt()
                    || missedDoseLead.region(Math.max(start, verb.start() - MISSED_DOSE_LEAD_WINDOW), verb.start()).find()) {
                continue;
            }
            if (terminal.region(verb.end(), end).lookingAt()) {
                return new TextSpan(verb.start(), terminal.end());
            }
            if (doseFollow.region(verb.end(), end).lookingAt()) {
                return new TextSpan(verb.start(), doseFollow.end());
            }
        }
        return null;
    }

    private TextSpan findDoseModification(String text, int start, int end) {
        Matcher mod = DOSE_MODIFICATION.matcher(text).region(start, end);
        while (mod.find()) {
            if (!isNegatedClausePrefix(text, mod.start(), true)) {
                return new TextSpan(mod.start(), mod.end());
            }
        }
        return null;
    }

    private static TextSpan findConditionLead(String text, int start, int end) {
        Matcher lead = CONDITION_LEAD.matcher(text).region(start, end);
        Matcher token = CONDITION_MEASUREMENT_TOKEN.matcher(text);
        Matcher level = CONDITION_LEVEL.matcher(text);
        while (lead.find()) {
            if (token.region(lead.end(), end).lookingAt()) {
                return new TextSpan(lead.start(), token.end());
            }
            if (level.region(lead.end(), end).lookingAt()) {
                return new TextSpan(lead.start(), level.end());
            }
        }
        return null;
    }

    private static boolean isHoursAbbreviation(String text, MatchResult measurement) {
        if (!"hr".equalsIgnoreCase(measurement.group())) {
            return false;
        }
        int before = skipWhitespaceBackward(text, measurement.start());
        return before > 0 && isDigit(text.charAt(before - 1));
    }

    private static boolean isNegatedClausePrefix(String text, int pos, boolean allowBridgeVerb) {
        int wordEnd = skipWhitespaceBackward(text, pos);
        int wordStart = wordBeforeStart(text, wordEnd);
        if (wordStart == wordEnd) {
            return false;
        }
        String prev = lowerCase(text.substring(wordStart, wordEnd)).replace('\u2019', '\'');
        if (HOLD_NEGATION_WORDS.contains(prev)) {
            return true;
        }
        if (NEGATION_COORDINATORS.contains(prev)) {
            return isCoordinatedUnderNegation(text, wordStart);
        }
        if (!allowBridgeVerb || !MODIFICATION_BRIDGE_VERBS.contains(prev)) {
            return false;
        }
        int prevEnd = skipWhitespaceBackward(text, wordStart);
        int prevStart = wordBeforeStart(text, prevEnd);
        if (prevStart == prevEnd) {
            return false;
        }
        return HOLD_NEGATION_WORDS.contains(lowerCase(text.substring(prevStart, prevEnd)).replace('\u2019', '\''));
    }

    /**
     * Returns {@code true} when the {@code or} starting at {@code coordinatorStart} closes a list of
     * single verbs that one negation governs: {@code do not chew or [split the dose]},
     * {@code do not crush, chew or [double the dose]}. Each item of the list is one word, joined
     * to the next by a comma or another {@code or}, so a longer phrase
     * ({@code do not take with milk or ...}) and anything across a sentence or a semicolon
     * ({@code do not chew; split the dose}) is not read as negated.
     */
    private static boolean isCoordinatedUnderNegation(String text, int coordinatorStart) {
        int cursor = coordinatorStart;
        for (int item = 0; item < MAX_COORDINATED_VERBS; item++) {
            int itemEnd = skipWhitespaceBackward(text, cursor);
            int itemStart = wordBeforeStart(text, itemEnd);
            if (itemStart == itemEnd) {
                return false;
            }
            int beforeItem = skipWhitespaceBackward(text, itemStart);
            if (beforeItem > 0 && text.charAt(beforeItem - 1) == ',') {
                cursor = beforeItem - 1;
                continue;
            }
            int previousStart = wordBeforeStart(text, beforeItem);
            if (previousStart == beforeItem) {
                return false;
            }
            String previous = lowerCase(text.substring(previousStart, beforeItem)).replace('\u2019', '\'');
            if (HOLD_NEGATION_WORDS.contains(previous)) {
                return true;
            }
            if (!NEGATION_COORDINATORS.contains(previous)) {
                return false;
            }
            cursor = previousStart;
        }
        return false;
    }

    private static TextSpan earlierSpan(TextSpan first, TextSpan second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return second.start() < first.start() ? second : first;
    }
}
