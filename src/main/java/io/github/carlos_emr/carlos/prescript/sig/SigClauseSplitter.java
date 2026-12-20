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

import io.github.carlos_emr.carlos.prescript.sig.SigClause.ClauseKind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Segments free-text prescription directions into classified {@link SigClause}s and provides
 * linear-time isolation of medication administration steps from monitoring notes, parenthetical
 * asides, test-supply instructions, dose holds, dose modifications, vital-sign thresholds,
 * daily dose ceilings, and tapering step boundaries.
 *
 * @since 2026-12-15
 */
public final class SigClauseSplitter {

    /** Shared stateless default clause splitter instance. */
    public static final SigClauseSplitter DEFAULT = new SigClauseSplitter(SigLexer.DEFAULT);

    private static final String MEASUREMENT =
            "(?:BP|INR|SpO2|O2\\h++sats?|temperature|glucose|blood\\h++(?:pressure|glucose|sugars?|work|tests?))\\b";
    private static final String CONDITION_MEASUREMENT_TEXT =
            "(?:BP|SBP|DBP|INR|SpO2|O2\\h++sats?|HR|heart\\h++rate|pulse|BG|temperature|glucose|blood\\h++(?:pressure|glucose|sugars?|work|tests?))\\b";
    private static final String MEASUREMENT_CHECK =
            "(?:checks?|readings?|measurements?|monitoring|testing|in\\h++[0-9]++"
                    + "|every\\h++(?:morning|evening|night)|(?:is\\h++)?(?:(?:to|should|must|will)\\h++be\\h++)?"
                    + "(?:(?:re-?)?checked|monitored|measured|tested|repeated|drawn|recorded|taken|done))\\b";
    private static final String CHECK_QUALIFIER =
            "(?:at\\h++(?:home|(?:the\\h++)?lab)|in\\h++clinic"
                    + "|\\(?(?:sitting|standing)(?:\\h++and\\h++standing)?\\)?|and\\h++(?:pulse|CBC|HR))\\s++";
    private static final String MEASUREMENT_RANGE = "[\\d.]++\\h*+[-\\u2013]\\h*+[\\d.]++\\s++";
    private static final Pattern MEASUREMENT_SCHEDULE = Pattern.compile(
            "\\b" + MEASUREMENT + "(?=(?:\\h*+[:,\\u2013\\u2014-]\\s*+|\\s++)(?:" + MEASUREMENT_CHECK
                    + "|(?:(?<range>" + MEASUREMENT_RANGE + ")|" + CHECK_QUALIFIER + "|x\\h*+)?\\(?"
                    + "(?<rate>" + FREQUENCY_PHRASE + "|" + OD_ABBREVIATION.pattern() + ")))",
            Pattern.CASE_INSENSITIVE);

    private static final String DETERMINER = "(?:(?:your|the)\\h++)?";
    private static final Pattern LAB_ORDER_MEASUREMENT = Pattern.compile(
            "\\bblood\\h++(?:work|tests?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SENTENCE_PUNCTUATION = Pattern.compile("[;!?\\r\\n]|\\.(?=\\s|\\z)");
    /**
     * Abbreviations whose dot never ends a sentence: the dosing abbreviations ({@code p.o.},
     * {@code tab.}) and {@code max.}, which opens a daily ceiling ({@code Max. 2 tablets per day}).
     */
    private static final Pattern DOSING_ABBREVIATION = Pattern.compile(
            "\\b(?:p\\.o|s\\.l|i\\.m|s\\.c|tabs?|caps?|max)\\z", Pattern.CASE_INSENSITIVE);
    /**
     * The dotted schedule, site and time abbreviations the lexer reads as one token
     * ({@code b.i.d.}, {@code o.u.}, {@code p.r.n.}, {@code a.m.}), without their final dot.
     */
    private static final Pattern SCHEDULE_ABBREVIATION = Pattern.compile(
            "(?<![\\w.])(?:[btq]\\.i\\.d|o\\.[dsu]|p\\.r\\.n|[ap]\\.m)\\z", Pattern.CASE_INSENSITIVE);
    /** "As needed" after a schedule abbreviation, in any case ({@code b.i.d. PRN}): it goes on with the same instruction. */
    private static final Pattern AS_NEEDED_WORD = Pattern.compile("p\\.?+r\\.?+n\\.?+(?!\\w)", Pattern.CASE_INSENSITIVE);
    /** Longest spelling either abbreviation pattern can match before a dot, with room for the boundary before it. */
    private static final int ABBREVIATION_WINDOW = 10;

    private static final Set<String> INDICATION_LEVELS = Set.of("high", "low", "elevated");
    private static final Set<String> INDICATION_DETERMINERS = Set.of("your", "the");
    private static final Set<String> INDICATION_VERBS = Set.of("control", "lower", "manage", "reduce", "treat");
    private static final Pattern CLAUSE_CUE = Pattern.compile(
            "[,;!?\\r\\n]|\\.(?=\\s)|(?<!\\w)(?:if|when|unless)(?!\\w)", Pattern.CASE_INSENSITIVE);
    private static final Set<String> NON_INDICATION_PRIOR_WORDS = Set.of(
            "go", "come", "return", "report", "book", "schedule", "attend", "send", "order", "arrange", "visit", "call",
            "strip", "strips", "lancet", "lancets", "meter", "glucometer", "sensor", "sensors", "cuff", "monitor", "monitors");
    private static final Set<String> MONITORING_CLAUSE_VERBS = Set.of(
            "use", "test", "check", "monitor", "measure", "record", "go", "return", "visit", "book", "schedule");

    private static final String CONDITION_PREFIX =
            "(?:if|when|unless)\\h++" + DETERMINER + "(?:(?:home|systolic|diastolic|fasting)\\h++)?";
    private static final Pattern DOSE_CONDITION = Pattern.compile("\\b" + CONDITION_PREFIX + "\\z", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_LEAD = Pattern.compile("\\b" + CONDITION_PREFIX, Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_MEASUREMENT_TOKEN = Pattern.compile("\\b" + CONDITION_MEASUREMENT_TEXT, Pattern.CASE_INSENSITIVE);
    private static final String HORIZONTAL_GAP = "\\h++";
    private static final Pattern MEASUREMENT_PREFIX = Pattern.compile("\\b" + MEASUREMENT + HORIZONTAL_GAP, Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_LEVEL = Pattern.compile("(?:high|low)(?:er)?\\b", Pattern.CASE_INSENSITIVE);

    private static final String THRESHOLD_QUALIFIER =
            "(?:\\h++(?:at\\h++(?:home|(?:the\\h++)?lab)|in\\h++clinic|\\(?(?:sitting|standing)(?:\\h++and\\h++standing)?\\)?|readings?))*+";
    private static final String THRESHOLD_VERB =
            "(?:\\h++(?:is|are|remains?|stays?|drops?|falls?|rises?|goes?|exceeds?))?";
    private static final Pattern THRESHOLD_AFTER = Pattern.compile(
            THRESHOLD_QUALIFIER + THRESHOLD_VERB
                    + "\\h*+(?:[<>=\\u2264\\u2265]|(?:above|below|over|under|high(?:er)?|low(?:er)?|(?:greater|more|less|fewer|higher|lower)\\h++than)\\b)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern MEASUREMENT_INTERVAL = Pattern.compile(
            "(\\b" + MEASUREMENT + "\\h++in\\h++[0-9]++\\h++(?:hours?|days?|weeks?))\\h++then(?="
                    + EXPLICIT_FREQUENCY.pattern() + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern MONITORING_ASIDE_START = Pattern.compile(
            "\\(\\h*+(?:" + FOLLOW_UP + "|" + MEASUREMENT + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_NOTE = Pattern.compile(
            "(?:^|[,;.])\\h*+(?:" + MEASUREMENT + "|" + FOLLOW_UP + "|" + SUPPLY + ")", Pattern.CASE_INSENSITIVE);

    private static final String ADMINISTRATION_VERB = "(?:take|use|apply|instill|inhale|inject|insert|give)";
    private static final String SINGLE_DOSE_AMOUNT = "(?:" + COUNT + "(?:/[0-9]++)?|[\\u00bc\\u00bd\\u00be]|\\.[0-9]++|half|quarter)";
    private static final String DOSE_AMOUNT = SINGLE_DOSE_AMOUNT + "(?:\\h*+[-\\u2013\\u2014]\\h*+" + SINGLE_DOSE_AMOUNT + ")?"
            + "(?![0-9./]|\\h*+[-\\u2013\\u2014]\\h*+[0-9]|\\h*+(?:hours?|hrs?|h|days?|weeks?|wks?|months?|mos?|minutes?|mins?|seconds?|secs?|glass(?:es)?|cups?|oz)\\b)";

    private static final Pattern LEADING_SPACE = Pattern.compile("\\s*+");
    private static final Pattern LEADING_ADMIN_VERB = Pattern.compile(ADMINISTRATION_VERB + HORIZONTAL_GAP, Pattern.CASE_INSENSITIVE);
    private static final Pattern SUPPLY_NUMBER = Pattern.compile("[\\u00bc\\u00bd\\u00be]|\\d++(?:\\.\\d++)?|\\.\\d++");
    private static final Pattern SUPPLY_WORD_AMOUNT = Pattern.compile(
            "(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|half|quarter)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUPPLY_RANGE_SEPARATOR = Pattern.compile(
            "\\h*+(?:[-\\u2013\\u2014]|\\b(?:to|or)\\b)\\h*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern HORIZONTAL_SPACE = Pattern.compile(HORIZONTAL_GAP);
    private static final Pattern TEST_SUPPLY_MODIFIER = Pattern.compile(TEST_SUPPLY_MODIFIER_TEXT + "\\h++", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_ITEM = Pattern.compile("\\b(?:strips?|lancets?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_LEAD = Pattern.compile(
            "\\h*+(?:[,;:\\u2013\\u2014-]\\h*+)?(?:(?:to|for|and)\\h++)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DETERMINER_TOKEN = Pattern.compile(DETERMINER, Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_QUALIFIER = Pattern.compile(
            "(?:(?:fasting|post-?prandial)\\h++)?(?:(?:capillary|urine)\\h++)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_ACTION = Pattern.compile(
            "(?:test(?:ing)?|check(?:ing)?|monitor(?:ing)?|measur(?:e|ing))\\b", Pattern.CASE_INSENSITIVE);
    private static final String ATTACHED_TEST_SUPPLY =
            "use\\h++(?:" + COUNT + "\\h++)?(?:" + TEST_SUPPLY_MODIFIER_TEXT + "\\h++)*+(?:strips?|lancets?|glucometer|meter|cuff)\\b";
    private static final Pattern ATTACHED_TEST_SUPPLY_PATTERN = Pattern.compile(ATTACHED_TEST_SUPPLY, Pattern.CASE_INSENSITIVE);

    private static final Pattern NOTE_SEPARATOR = Pattern.compile("(?:[,;\\r\\n]|\\.(?=\\s)|\\band\\b)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOSE_AFTER_NOTE = Pattern.compile("(?:" + ADMINISTRATION_VERB + "\\h++)?" + DOSE_AMOUNT, Pattern.CASE_INSENSITIVE);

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

    private static final Pattern DISPENSING_SCHEDULE = Pattern.compile(
            "\\bdispensed?\\h++(?:" + WRITTEN_FREQUENCY.pattern() + "|weekly|monthly|daily|" + DISPENSE_COUNT + ")"
                    + "(?=\\h++for\\h++[0-9])", Pattern.CASE_INSENSITIVE);

    private static final String INLINE_SUPPLY = "\\h++[0-9]++\\h++[a-z]++\\h++(?:po|sl|by\\h++mouth|orally)\\b";
    private static final Pattern NON_DOSING_CLAUSE = Pattern.compile(
            "(?:[,;.\\r\\n]\\h*+|\\band\\h++|" + STEP_JOIN + "\\s++|(?<=\\s))"
                    + "(?:" + FOLLOW_UP + "|" + SUPPLY + "(?!" + INLINE_SUPPLY + "))"
                    + "|(?:[,;.\\r\\n]\\h*+|\\band\\h++|" + STEP_JOIN + "\\s++)" + ATTACHED_TEST_SUPPLY
                    + "|" + MONITORING_ASIDE_START.pattern(), Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTE_TEXT = Pattern.compile("(?:" + NON_DOSING_CLAUSE.pattern() + ")[^.,;()\\r\\n]*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTE_BOUND = Pattern.compile(
            "\\bup\\h++to\\h++(?:once|twice|thrice|" + COUNT + "\\h*+(?:times?|hours?|days?|weeks?|months?))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PARENTHETICAL_SUPPLY = Pattern.compile("\\(\\h*+" + SUPPLY + "[^()]*+\\)", Pattern.CASE_INSENSITIVE);

    static final Pattern DAILY_LIMIT = Pattern.compile(
            "\\b(?:(?:max(?:imum)?|limit)\\b[.:]?(?:\\s++(?:of|to))?|(?:not\\s++to|do\\s++not)\\s++exceed\\b"
                    + "|(?:no|(?:not|never)(?:\\s++(?:take|use|give))?)\\s++more\\s++than\\b|up\\s++to\\b)"
                    + "(?:\\s++(" + COUNT + ")(?:\\s*+([a-z]++))?\\s*+"
                    + "(?:daily|(?:per|a|each|/|in\\s++(?:a|one|any))\\s*+day|(?:in|per|/)\\s*+(?:(?:any|a)\\s++)?24[\\s-]*+(?:hours?|hrs?|h))\\b)?",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern LEADING_FOLLOW_UP_OR_MEASUREMENT =
            Pattern.compile("^(?:" + FOLLOW_UP + "|" + MEASUREMENT + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_SUPPLY =
            Pattern.compile("^" + SUPPLY, Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_INLINE_SUPPLY =
            Pattern.compile("^" + SUPPLY + INLINE_SUPPLY, Pattern.CASE_INSENSITIVE);

    /**
     * A labelled note that opens a sentence: a ceiling ({@code Max.}, {@code Maximum:}), a total
     * ({@code Total: 14 tablets}) or the product strength ({@code Strength: 500 mg}). It limits or
     * describes the course and is not a dose, whatever number and unit follow it.
     */
    private static final Pattern LABELLED_NOTE = Pattern.compile(
            "(?:(?<limit>max(?:imum)?+)|(?<total>total)|strength)\\h*+[.:]", Pattern.CASE_INSENSITIVE);

    /**
     * A comma or semicolon inside a labelled note's sentence after which a dose may start. A comma
     * between digits groups a number ({@code Max. 4,000 mg/day}) and is never one.
     */
    private static final Pattern NOTE_END = Pattern.compile(";|(?<![0-9]),|,(?![0-9])");

    /** The clause kinds a later sentence must have to count as a second dose. */
    private static final Set<ClauseKind> DOSE_KINDS =
            Set.of(ClauseKind.ADMINISTRATION, ClauseKind.HOLD, ClauseKind.MODIFICATION);

    private static final Set<String> TAPER_END_MARKERS = Set.of("stop", "discontinue", "d/c", "dc");

    private final SigLexer lexer;

    /**
     * Creates a clause splitter backed by the given lexer.
     *
     * @param lexer SigLexer lexical scanner for tokenizing segmented clauses
     * @throws NullPointerException when {@code lexer} is {@code null}
     */
    public SigClauseSplitter(SigLexer lexer) {
        this.lexer = Objects.requireNonNull(lexer, "lexer");
    }

    /**
     * Segments {@code written} into ordered, classified {@link SigClause}s covering sentence
     * segments, balanced parenthetical asides, and taper step joins.
     *
     * @param written String raw prescription directions, possibly {@code null}
     * @return List&lt;SigClause&gt; immutable list of classified clauses
     */
    public List<SigClause> splitClauses(String written) {
        if (written == null || written.isBlank()) {
            return List.of();
        }
        List<SigClause> clauses = new ArrayList<>();
        int length = written.length();
        int segStart = 0;
        int i = 0;
        while (i < length) {
            char ch = written.charAt(i);
            if (ch == '(') {
                addSubClauses(written, segStart, i, false, clauses);
                int close = findBalancedClose(written, i);
                if (close < 0) {
                    segStart = i;
                    break;
                }
                addSubClauses(written, i + 1, close, true, clauses);
                i = close + 1;
                segStart = i;
            } else if (isSentenceBreakAt(written, i)) {
                addSubClauses(written, segStart, i, false, clauses);
                i++;
                segStart = i;
            } else {
                i++;
            }
        }
        if (segStart < length) {
            addSubClauses(written, segStart, length, false, clauses);
        }
        return List.copyOf(clauses);
    }

    private void addSubClauses(String source, int start, int end, boolean parenthesized, List<SigClause> out) {
        if (start >= end) {
            return;
        }
        Matcher stepJoin = TAPER_SEPARATOR.matcher(source).region(start, end);
        int cursor = start;
        boolean afterStepJoin = false;
        while (stepJoin.find()) {
            emitClause(source, cursor, stepJoin.start(), parenthesized, afterStepJoin, out);
            cursor = stepJoin.end();
            afterStepJoin = true;
        }
        emitClause(source, cursor, end, parenthesized, afterStepJoin, out);
    }

    private void emitClause(String source, int rawStart, int rawEnd, boolean parenthesized, boolean afterStepJoin,
            List<SigClause> out) {
        int start = rawStart;
        int end = rawEnd;
        while (start < end && (source.charAt(start) <= ' ' || source.charAt(start) == ',')) {
            start++;
        }
        while (end > start && (source.charAt(end - 1) <= ' ' || source.charAt(end - 1) == ',')) {
            end--;
        }
        if (start >= end) {
            return;
        }
        String slice = source.substring(start, end);
        List<SigToken> tokens = lexer.tokenize(slice);
        if (tokens.isEmpty()) {
            return;
        }
        ClauseKind kind = classifyClause(slice, tokens, afterStepJoin);
        boolean negated = kind == ClauseKind.COUNSELING && containsNegatedHoldOrMod(slice);
        out.add(new SigClause(kind, slice, tokens, start, end, parenthesized, negated));
    }

    private ClauseKind classifyClause(String slice, List<SigToken> tokens, boolean afterStepJoin) {
        if (afterStepJoin && isTaperEndMarker(slice)) {
            return ClauseKind.TAPER_END_MARKER;
        }
        Matcher label = LABELLED_NOTE.matcher(slice);
        if (label.lookingAt()) {
            return label.group("limit") != null ? ClauseKind.DAILY_LIMIT
                    : label.group("total") != null ? ClauseKind.SUPPLY : ClauseKind.COUNSELING;
        }
        if (hasDoseHold(slice, 0, slice.length())) {
            return ClauseKind.HOLD;
        }
        if (hasDoseModification(slice, 0, slice.length())) {
            return ClauseKind.MODIFICATION;
        }
        if (findMeasurementCondition(slice, 0, slice.length()) != null) {
            return ClauseKind.CONDITIONAL_THRESHOLD;
        }
        if (ATTACHED_TEST_SUPPLY_PATTERN.matcher(slice).lookingAt()) {
            return ClauseKind.TEST_SUPPLY;
        }
        if (DAILY_LIMIT.matcher(slice).lookingAt()) {
            return ClauseKind.DAILY_LIMIT;
        }
        if (startsWithFollowUpOrMeasurement(slice) && !hasLeadingDose(slice)) {
            return ClauseKind.MONITORING_FOLLOWUP;
        }
        if (startsWithSupply(slice) && !hasInlineSupplyAdministration(slice)) {
            return ClauseKind.SUPPLY;
        }
        if (hasSchedule(slice) || hasAdministrationSignal(tokens)) {
            return ClauseKind.ADMINISTRATION;
        }
        return ClauseKind.COUNSELING;
    }

    private static boolean containsNegatedHoldOrMod(String slice) {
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

    private static boolean startsWithFollowUpOrMeasurement(String slice) {
        return LEADING_FOLLOW_UP_OR_MEASUREMENT.matcher(slice).lookingAt();
    }

    private static boolean startsWithSupply(String slice) {
        return LEADING_SUPPLY.matcher(slice).lookingAt();
    }

    private static boolean hasInlineSupplyAdministration(String slice) {
        return LEADING_INLINE_SUPPLY.matcher(slice).lookingAt();
    }

    private static boolean hasLeadingDose(String slice) {
        return DOSE_AFTER_NOTE.matcher(slice).lookingAt();
    }

    private static boolean hasAdministrationSignal(List<SigToken> tokens) {
        boolean hasNumeric = false;
        boolean hasDoseUnitOrVerb = false;
        for (SigToken tok : tokens) {
            if (tok.isNumeric()) {
                hasNumeric = true;
            } else if (tok.kind() == SigToken.Kind.METHOD_VERB
                    || tok.kind() == SigToken.Kind.DOSE_UNIT
                    || tok.kind() == SigToken.Kind.ROUTE_CODE
                    || tok.kind() == SigToken.Kind.EYE_SITE) {
                hasDoseUnitOrVerb = true;
            }
        }
        return hasNumeric && hasDoseUnitOrVerb;
    }

    private static int findBalancedClose(String text, int openIndex) {
        int depth = 1;
        int end = openIndex + 1;
        while (end < text.length() && depth > 0) {
            char ch = text.charAt(end);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return end;
                }
            }
            end++;
        }
        return -1;
    }

    private static boolean isSentenceBreakAt(String text, int pos) {
        char ch = text.charAt(pos);
        if (ch == ';' || ch == '!' || ch == '?' || ch == '\r' || ch == '\n') {
            return true;
        }
        if (ch != '.') {
            return false;
        }
        if (pos + 1 < text.length() && !Character.isWhitespace(text.charAt(pos + 1))) {
            return false;
        }
        return !isAbbreviationDot(text, pos, text.length(),
                DOSING_ABBREVIATION.matcher(text).useTransparentBounds(true),
                SCHEDULE_ABBREVIATION.matcher(text).useTransparentBounds(true));
    }

    /**
     * Returns {@code true} when the dot at {@code dot} belongs to an abbreviation and does not
     * also end the sentence. The dot of a dosing abbreviation ({@code p.o.}, {@code tab.}) never
     * ends one. The final dot of a schedule abbreviation ({@code b.i.d.}, {@code o.u.},
     * {@code p.r.n.}) ends one unless the same instruction visibly goes on, as in
     * {@code Take 1 tab b.i.d. for 7 days}: {@code b.i.d. Check BP weekly} and
     * {@code b.i.d. Take 2 tabs at bedtime} are still two sentences.
     */
    private static boolean isAbbreviationDot(String text, int dot, int limit, Matcher dosing, Matcher schedule) {
        int windowStart = Math.max(0, dot - ABBREVIATION_WINDOW);
        if (dosing.region(windowStart, dot).find()) {
            return true;
        }
        return schedule.region(windowStart, dot).find() && continuesInstruction(text, dot + 1, limit);
    }

    /**
     * Returns {@code true} when the text after an abbreviation's dot carries on the same
     * instruction: it starts in lowercase or with a number, and does not open another dose
     * ({@code take 2 tabs}, {@code 2 tabs at bedtime}), or it is "as needed" in any case and what
     * follows "as needed" does not open another dose ({@code b.i.d. PRN x 3 days}, but not
     * {@code b.i.d. PRN Take 2 tabs at bedtime}).
     */
    private static boolean continuesInstruction(String text, int start, int limit) {
        int next = start;
        while (next < limit && (text.charAt(next) == ' ' || text.charAt(next) == '\t')) {
            next++;
        }
        if (next >= limit) {
            return false;
        }
        Matcher asNeeded = AS_NEEDED_WORD.matcher(text).region(next, limit);
        if (asNeeded.lookingAt()) {
            // "PRN" goes on with the step, unless what follows it opens another dose
            // ("b.i.d. PRN Take 2 tabs at bedtime").
            int after = asNeeded.end();
            while (after < limit && (text.charAt(after) == ' ' || text.charAt(after) == '\t')) {
                after++;
            }
            return after >= limit || !DOSE_AFTER_NOTE.matcher(text).region(after, limit).lookingAt();
        }
        char first = text.charAt(next);
        return (Character.isLowerCase(first) || isDigit(first))
                && !DOSE_AFTER_NOTE.matcher(text).region(next, limit).lookingAt();
    }

    /**
     * Isolates medication administration text from leading monitoring/supply notes, closed
     * monitoring parentheticals, test-supply measurement verbs, and inline dispensing schedules.
     *
     * @param written String raw instruction text
     * @return String administration text ready for step and schedule parsing
     */
    public String administrationText(String written) {
        if (written == null || written.isEmpty()) {
            return "";
        }
        String text = MEASUREMENT_INTERVAL.matcher(written).replaceAll("$1");
        if (text.indexOf('(') >= 0) {
            text = withoutMonitoringAsides(text);
        }
        Matcher note = LEADING_NOTE.matcher(text);
        if (note.find() && !hasSchedule(text.substring(0, note.start()))) {
            Matcher separator = NOTE_SEPARATOR.matcher(text).region(note.end(), text.length());
            Matcher dose = DOSE_AFTER_NOTE.matcher(text);
            Matcher rate = WRITTEN_FREQUENCY.matcher(text);
            while (separator.find()) {
                int start = separator.end();
                if (dose.region(start, text.length()).lookingAt() && !rate.region(start, text.length()).lookingAt()) {
                    text = text.substring(start);
                    break;
                }
            }
        }
        text = stripTestSupplyUse(text);
        Matcher supply = DISPENSING_SCHEDULE.matcher(text);
        if (supply.find() && hasSchedule(text.substring(0, supply.start()))) {
            text = supply.replaceFirst(" ");
        }
        return text;
    }

    /**
     * Splits an instruction on tapering step joins ({@code then}, {@code followed by}), excluding
     * follow-up/rinse/gargle verbs.
     *
     * @param instructions String administration text
     * @return List&lt;String&gt; raw segment texts in reading order
     */
    public List<String> splitTaperSteps(String instructions) {
        return Arrays.asList(TAPER_SEPARATOR.split(instructions, -1));
    }

    /**
     * Returns {@code true} when {@code instructions} contains a taper separator token.
     *
     * @param instructions String administration text
     * @return boolean {@code true} when a taper join is present
     */
    public boolean hasTaperSeparator(String instructions) {
        return TAPER_SEPARATOR.matcher(instructions).find();
    }

    /**
     * Returns {@code true} when {@code instructions} describes two or more dosing steps
     * (excluding a single step followed only by {@code then stop}).
     *
     * @param instructions String administration text
     * @return boolean {@code true} for multi-step dosing courses
     */
    public boolean hasMultipleDosingSteps(String instructions) {
        String[] steps = TAPER_SEPARATOR.split(instructions, -1);
        return steps.length > 2 || (steps.length == 2 && !isTaperEndMarker(steps[1]));
    }

    /**
     * Returns {@code true} when a taper segment is only a closing marker such as {@code stop},
     * {@code discontinue}, {@code d/c}, or {@code dc}.
     *
     * @param segment String taper segment text
     * @return boolean {@code true} when the segment is a taper end marker
     */
    public boolean isTaperEndMarker(String segment) {
        String word = stripTrailingCommas(dosingClause(segment)).toLowerCase(Locale.ROOT);
        int end = word.length();
        // "then stop." and "then stop!" close the course the same way: drop whatever ends the sentence.
        while (end > 0 && (word.charAt(end - 1) == '.' || word.charAt(end - 1) == '!'
                || word.charAt(end - 1) == ';' || word.charAt(end - 1) <= ' ')) {
            end--;
        }
        return TAPER_END_MARKERS.contains(word.substring(0, end));
    }

    /**
     * Returns the leading dosing portion of {@code instructions}, stripping parenthesized supply
     * notes and truncating before trailing monitoring schedules or non-dosing clauses.
     *
     * @param instructions String administration text
     * @return String dosing clause prefix
     */
    public String dosingClause(String instructions) {
        return dosingClause(instructions, 0);
    }

    /**
     * Returns the dosing clause starting scanning from {@code start}.
     *
     * @param instructions String administration text
     * @param start        int scan offset (e.g. end of parsed frequency)
     * @return String dosing clause
     */
    public String dosingClause(String instructions, int start) {
        if (instructions.indexOf('(') >= 0) {
            instructions = PARENTHETICAL_SUPPLY.matcher(instructions)
                    .replaceAll(match -> " ".repeat(match.end() - match.start()));
        }
        Matcher measurement = MEASUREMENT_SCHEDULE.matcher(instructions.replace('\u00d7', 'x'))
                .region(start, instructions.length());
        if (measurement.find()) {
            Matcher doseCondition = DOSE_CONDITION.matcher(instructions).useTransparentBounds(true);
            ClauseConditionScan clauseCondition = new ClauseConditionScan(instructions);
            int firstBreak = firstSentenceBreak(instructions, 0, instructions.length());
            int firstSchedEnd = firstScheduleEnd(instructions);
            TextSpan leadingSupply = matchTestSupply(instructions);
            do {
                if (!describesDose(instructions, measurement, doseCondition, clauseCondition,
                        firstBreak, firstSchedEnd, leadingSupply)) {
                    instructions = instructions.substring(0, measurement.start());
                    break;
                }
            } while (measurement.find());
        }
        Matcher otherInstruction = NON_DOSING_CLAUSE.matcher(instructions);
        return otherInstruction.find(start) ? instructions.substring(0, otherInstruction.start()) : instructions;
    }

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
     * Returns {@code true} when a second sentence inside {@code dosing} introduces an additional dose.
     * A later sentence counts only when it is itself a dose, a hold or a dose change; a note with a
     * number and a unit ({@code Max. 8 tablets/day}, {@code Total: 14 tablets},
     * {@code Strength: 500 mg}) limits or describes the course and is not a second dose.
     *
     * @param dosing String dosing clause text
     * @return boolean {@code true} when a later sentence adds a dose
     */
    public boolean hasLaterSentenceDose(String dosing) {
        int sentenceBreak = firstSentenceBreak(dosing, 0, dosing.length());
        if (sentenceBreak < 0 || !hasSchedule(dosing.substring(0, sentenceBreak))) {
            return false;
        }
        return hasDoseSentence(dosing, sentenceBreak + 1);
    }

    /**
     * Returns {@code true} when {@code text} from {@code from} on holds an additional dose, a hold
     * or a dose change ({@link #findAdditionalDose}) in a sentence that is itself a dose, a hold or
     * a dose change. A dose-like number in a note sentence ({@code Max. 8 tablets/day}) is not one.
     */
    private boolean hasDoseSentence(String text, int from) {
        int length = text.length();
        int searchFrom = from;
        int sentenceStart = from;
        TextSpan dose;
        while ((dose = findAdditionalDose(text, searchFrom, length)) != null) {
            // The sentence that holds the dose's last character: a dose found at a sentence's
            // opening punctuation (". 2 tabs") belongs to the sentence it opens.
            int sentenceEnd = sentenceEnd(text, sentenceStart);
            while (sentenceEnd < dose.end()) {
                sentenceStart = sentenceEnd + 1;
                sentenceEnd = sentenceEnd(text, sentenceStart);
            }
            if (isDoseSentence(text, sentenceStart, sentenceEnd)) {
                return true;
            }
            if (sentenceEnd >= length) {
                return false;
            }
            // Search on from the break, so a dose its punctuation opens is still found.
            searchFrom = sentenceEnd;
            sentenceStart = sentenceEnd + 1;
        }
        return false;
    }

    private int sentenceEnd(String text, int start) {
        int next = firstSentenceBreak(text, start, text.length());
        return next < 0 ? text.length() : next;
    }

    private boolean isDoseSentence(String text, int start, int end) {
        String sentence = text.substring(start, end).strip();
        Matcher label = LABELLED_NOTE.matcher(sentence);
        if (label.lookingAt()) {
            // A labelled note runs on after a comma or semicolon ("Max. 4 tabs/day, 1 tab at a time")
            // unless what follows starts as a dose does, with an administration verb: then that part
            // is read on its own ("Max. 4 tabs/day, take 2 tabs at bedtime").
            Matcher noteEnd = NOTE_END.matcher(sentence).region(label.end(), sentence.length());
            Matcher verb = LEADING_ADMIN_VERB.matcher(sentence);
            int doseStart = -1;
            while (doseStart < 0 && noteEnd.find()) {
                int after = noteEnd.end();
                while (after < sentence.length() && Character.isWhitespace(sentence.charAt(after))) {
                    after++;
                }
                if (verb.region(after, sentence.length()).lookingAt()) {
                    doseStart = after;
                }
            }
            if (doseStart < 0) {
                return false;
            }
            sentence = sentence.substring(doseStart);
        }
        List<SigToken> tokens = lexer.tokenize(sentence);
        return !tokens.isEmpty() && DOSE_KINDS.contains(classifyClause(sentence, tokens, false));
    }

    /**
     * Returns a matcher over daily dose limit clauses in {@code instructions}, ignoring bounds
     * written inside monitoring or supply notes (such as {@code check BP up to twice daily}).
     *
     * @param instructions String full written directions
     * @return Matcher matcher positioned at the start of normalized text
     */
    private Matcher dailyLimits(String instructions) {
        String text = NOTE_TEXT.matcher(instructions).replaceAll(note ->
                Matcher.quoteReplacement(NOTE_BOUND.matcher(note.group()).replaceAll(" ")));
        return DAILY_LIMIT.matcher(text);
    }

    /**
     * Returns {@code true} when {@code instructions} states any daily dose ceiling.
     *
     * @param instructions String full written directions
     * @return boolean {@code true} if a daily ceiling is present
     */
    public boolean hasDailyLimit(String instructions) {
        return dailyLimits(instructions).find();
    }

    /**
     * Returns {@code true} when the daily consumption for {@code dose} at {@code frequency} satisfies
     * every explicit daily ceiling in {@code written}.
     *
     * @param written   String full written directions
     * @param dose      ExactAmount dose per administration (including eye-site multiplier)
     * @param frequency String canonical frequency code
     * @return boolean {@code true} if no daily limit is violated or unparseable
     */
    public boolean withinDailyLimit(String written, ExactAmount dose, String frequency) {
        Matcher limit = dailyLimits(written);
        while (limit.find()) {
            if (limit.group(1) == null) {
                return false;
            }
            String unit = limit.group(2);
            if (unit != null && !isCountedForm(unit)) {
                return false;
            }
            ExactAmount daily = DispenseCalculator.exactDispenseTotal(dose, "1", "D", frequency);
            if (daily.compareValueTo(ExactAmount.parse(convertWordToNumerical(limit.group(1)))) > 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Finds the first sentence break index in {@code text[start..end)}, skipping dosing abbreviations
     * such as {@code p.o.}, {@code tab.}, or {@code cap.}, and the dot of a schedule abbreviation
     * such as {@code b.i.d.} when the instruction continues after it ({@code b.i.d. for 7 days}).
     *
     * @param text  String text to scan
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return int index of first sentence punctuation, or {@code -1} when none exists
     */
    public int firstSentenceBreak(String text, int start, int end) {
        Matcher punct = SENTENCE_PUNCTUATION.matcher(text).region(start, end);
        Matcher dosing = DOSING_ABBREVIATION.matcher(text).useTransparentBounds(true);
        Matcher schedule = SCHEDULE_ABBREVIATION.matcher(text).useTransparentBounds(true);
        while (punct.find()) {
            if (text.charAt(punct.start()) != '.' || !isAbbreviationDot(text, punct.start(), end, dosing, schedule)) {
                return punct.start();
            }
        }
        return -1;
    }

    private String withoutMonitoringAsides(String text) {
        Matcher opening = MONITORING_ASIDE_START.matcher(text);
        int start = 0;
        StringBuilder result = new StringBuilder();
        while (opening.find(start)) {
            int close = findBalancedClose(text, opening.start());
            if (close < 0) {
                break;
            }
            int end = close + 1;
            result.append(text, start, opening.start()).append(' ');
            TextSpan dose = findAdditionalDose(text, opening.end(), close);
            if (dose != null) {
                Matcher join = TAPER_SEPARATOR.matcher(text).region(opening.end(), close);
                if (join.find() && join.start() <= dose.start()
                        && findMeasurementCondition(text, opening.start(), join.start()) == null) {
                    result.append(text, join.start(), close).append(' ');
                } else {
                    result.append(text, opening.start(), end);
                }
            } else if (hasConditionalRate(text, opening.start(), close)) {
                result.append(text, opening.start(), end);
            }
            start = end;
        }
        return start == 0 ? text : result.append(text, start, text.length()).toString();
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

    private static boolean describesDose(String instructions, Matcher measurement, Matcher doseCondition,
            ClauseConditionScan clauseCondition, int firstBreak, int firstSchedEnd, TextSpan leadingSupply) {
        int mStart = measurement.start();
        int condWindowStart = Math.max(0, mStart - 48);
        if (doseCondition.region(condWindowStart, mStart).find()) {
            return true;
        }
        boolean scheduleBefore = firstSchedEnd >= 0 && firstSchedEnd <= mStart;
        if (measurement.group("range") != null && "and".equals(lowerCase(wordBefore(instructions, mStart)))) {
            return scheduleBefore && clauseCondition.namesConditionBefore(mStart);
        }
        if (leadingSupply != null && leadingSupply.end() == mStart) {
            return true;
        }
        boolean sentenceBreakBefore = firstBreak >= 0 && firstBreak < mStart;
        return measurement.group("rate") != null
                && !LAB_ORDER_MEASUREMENT.matcher(measurement.group()).matches()
                && !sentenceBreakBefore
                && !scheduleBefore
                && endsWithDoseIndication(instructions, mStart);
    }

    /**
     * Tracks, while {@link #dosingClause(String, int)} visits the measurements of one instruction
     * from left to right, whether the clause being read has named a condition ({@code if},
     * {@code when}, {@code unless}). The text is read once: each query resumes where the previous
     * one stopped, and a clause boundary clears the condition so a later clause does not inherit it.
     */
    private static final class ClauseConditionScan {
        private final String text;
        private final Matcher cue;
        private boolean pending;
        private boolean exhausted;
        private boolean conditionInClause;

        ClauseConditionScan(String text) {
            this.text = text;
            this.cue = CLAUSE_CUE.matcher(text);
        }

        /** Queries must come with a non-decreasing {@code end}. */
        boolean namesConditionBefore(int end) {
            while (!exhausted) {
                if (!pending) {
                    if (!cue.find()) {
                        exhausted = true;
                        break;
                    }
                    pending = true;
                }
                if (cue.end() > end) {
                    break;
                }
                conditionInClause = Character.isLetter(text.charAt(cue.start()));
                pending = false;
            }
            // A dot directly before the measurement closes the clause as well.
            return conditionInClause && (end == 0 || text.charAt(end - 1) != '.');
        }
    }

    /**
     * Returns {@code true} when the words before the measurement at {@code end} give it as the
     * reason for the dose: {@code for BP}, {@code for your high BP}, {@code to control the BP}.
     * The words are read from right to left whatever the spacing between them, so wide spacing
     * after {@code for} does not turn a dosing instruction into a monitoring one.
     */
    private static boolean endsWithDoseIndication(String text, int end) {
        TextSpan word = horizontalWordBefore(text, end);
        if (word != null && INDICATION_LEVELS.contains(lowerWord(text, word))) {
            word = horizontalWordBefore(text, word.start());
        }
        if (word != null && INDICATION_DETERMINERS.contains(lowerWord(text, word))) {
            word = horizontalWordBefore(text, word.start());
        }
        if (word == null) {
            return false;
        }
        int indicationStart = word.start();
        if (INDICATION_VERBS.contains(lowerWord(text, word))) {
            TextSpan to = horizontalWordBefore(text, word.start());
            if (to == null || !"to".equals(lowerWord(text, to))) {
                return false;
            }
            indicationStart = to.start();
        } else if (!"for".equals(lowerWord(text, word))) {
            return false;
        }
        if (indicationStart > 0 && isWordCharacter(text.charAt(indicationStart - 1))) {
            return false;
        }
        TextSpan prior = horizontalWordBefore(text, indicationStart);
        if (prior != null && NON_INDICATION_PRIOR_WORDS.contains(lowerWord(text, prior))) {
            return false;
        }
        int clauseStart = lastClauseBoundaryEnd(text, end);
        if (clauseStart > 0) {
            String firstWord = wordAt(text, skipWhitespaceForward(text, clauseStart), end);
            if (firstWord != null && MONITORING_CLAUSE_VERBS.contains(lowerCase(firstWord))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the run of ASCII letters that ends at the horizontal whitespace before {@code end},
     * or {@code null} when {@code end} is not preceded by whitespace and then a word.
     */
    private static TextSpan horizontalWordBefore(String text, int end) {
        int wordEnd = end;
        while (wordEnd > 0 && isHorizontalWhitespace(text.charAt(wordEnd - 1))) {
            wordEnd--;
        }
        int wordStart = wordEnd;
        while (wordStart > 0 && isAsciiLetter(text.charAt(wordStart - 1))) {
            wordStart--;
        }
        return wordEnd == end || wordStart == wordEnd ? null : new TextSpan(wordStart, wordEnd);
    }

    private static String lowerWord(String text, TextSpan word) {
        return lowerCase(text.substring(word.start(), word.end()));
    }

    private static boolean isHorizontalWhitespace(char c) {
        return c == ' ' || c == '\t' || Character.getType(c) == Character.SPACE_SEPARATOR;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static int lastClauseBoundaryEnd(String text, int end) {
        for (int i = end - 1; i >= 0; i--) {
            char ch = text.charAt(i);
            if (ch == ',' || ch == ';' || ch == '!' || ch == '?' || ch == '\r' || ch == '\n') {
                return i + 1;
            }
            if (ch == '.' && (i + 1 >= end || Character.isWhitespace(text.charAt(i + 1)))) {
                return i + 1;
            }
        }
        return 0;
    }

    private static int advanceIfLookingAt(Pattern pattern, String text, int pos) {
        Matcher matcher = pattern.matcher(text).region(pos, text.length());
        return matcher.lookingAt() ? matcher.end() : pos;
    }

    private static int advanceSupplyAmountToken(String text, int pos) {
        int end = advanceIfLookingAt(SUPPLY_NUMBER, text, pos);
        return end > pos ? end : advanceIfLookingAt(SUPPLY_WORD_AMOUNT, text, pos);
    }

    private static int consumeSupplyAmount(String text, int start) {
        int end = advanceSupplyAmountToken(text, start);
        if (end == start) {
            return start;
        }
        int afterDash = advanceIfLookingAt(SUPPLY_RANGE_SEPARATOR, text, end);
        if (afterDash > end) {
            end = advanceSupplyAmountToken(text, afterDash);
        }
        int afterSpace = advanceIfLookingAt(HORIZONTAL_SPACE, text, end);
        return afterSpace > end ? afterSpace : start;
    }

    private static TextSpan matchTestSupply(String text) {
        int pos = advanceIfLookingAt(LEADING_SPACE, text, 0);
        pos = advanceIfLookingAt(LEADING_ADMIN_VERB, text, pos);
        pos = consumeSupplyAmount(text, pos);
        Matcher modifier = TEST_SUPPLY_MODIFIER.matcher(text);
        while (modifier.region(pos, text.length()).lookingAt()) {
            pos = modifier.end();
        }
        Matcher item = TEST_SUPPLY_ITEM.matcher(text).region(pos, text.length());
        if (!item.lookingAt()) {
            return null;
        }
        int supplyEnd = item.end();
        int tailEnd = advanceIfLookingAt(TEST_SUPPLY_LEAD, text, supplyEnd);
        tailEnd = advanceIfLookingAt(DETERMINER_TOKEN, text, tailEnd);
        tailEnd = advanceIfLookingAt(TEST_SUPPLY_QUALIFIER, text, tailEnd);
        return new TextSpan(supplyEnd, tailEnd);
    }

    private static String stripTestSupplyUse(String text) {
        TextSpan supply = matchTestSupply(text);
        if (supply == null) {
            return text;
        }
        int pos = advanceIfLookingAt(MEASUREMENT_PREFIX, text, supply.end());
        Matcher action = TEST_SUPPLY_ACTION.matcher(text).region(pos, text.length());
        return action.lookingAt() ? text.substring(0, supply.start()) + " " + text.substring(action.end()) : text;
    }
}
