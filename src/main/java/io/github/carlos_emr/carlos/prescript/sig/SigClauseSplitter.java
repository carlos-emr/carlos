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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Decides where the parts of a direction begin and end. It answers four questions, each by one
 * rule. {@code SigParser} is its only caller: it asks them when it builds a document
 * ({@link SigDocument}) and again, of a text no document holds, for a taper step it re-reads and
 * for the dosing clause after a frequency it read; {@code SigArchitectureUnitTest} lists every
 * method that asks:
 * <ul>
 *   <li>the administration text: the directions without a leading monitoring, follow-up or supply
 *       note, closed monitoring asides, test-supply use and an inline dispensing schedule
 *       ({@link #administrationText});</li>
 *   <li>the taper steps: the segments joined by {@code then} or {@code followed by}, whether there
 *       are two or more, and whether a segment only closes the course ({@code then stop})
 *       ({@link #splitTaperSteps}, {@link #hasMultipleDosingSteps}, {@link #isTaperEndMarker});</li>
 *   <li>the dosing clause of a step: its text before a monitoring schedule or a non-dosing clause,
 *       with parenthesised supply notes set aside as spaces ({@link #dosingClause});</li>
 *   <li>where a sentence ends ({@link #firstSentenceBreak}, the package's one sentence-boundary
 *       rule), and whether a later sentence of a dosing clause adds a dose
 *       ({@link #laterDoseSentenceBreak}).</li>
 * </ul>
 * To answer the last question it gives a later sentence a role ({@link ClauseKind}): only an
 * administration step, a hold or a dose change counts as a second dose, so a note such as
 * {@code Max. 8 tablets/day} does not. A sentence takes its words from the tokens its caller
 * lexed. The one word the class has read again is a dotted token cut short by the full stop that
 * ends its sentence ({@code o.u.} before a new sentence): it asks {@link SigLexer#withoutClosingStop}
 * for that token without the stop.
 *
 * @since 2026-12-15
 */
public final class SigClauseSplitter {

    /** Shared stateless default clause splitter instance. */
    public static final SigClauseSplitter DEFAULT = new SigClauseSplitter(DoseConditionParser.DEFAULT);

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

    private static final Pattern LAB_ORDER_MEASUREMENT = Pattern.compile(
            "\\bblood\\h++(?:work|tests?)\\b", Pattern.CASE_INSENSITIVE);
    /**
     * Sentence punctuation: {@code ;}, {@code !}, {@code ?}, a line break, or a full stop before
     * whitespace ({@link Character#isWhitespace}) or the end of the text scanned. Which whitespace
     * after a full stop ends a sentence is narrowed by {@link #sentenceBreak}.
     */
    private static final Pattern SENTENCE_PUNCTUATION = Pattern.compile("[;!?\\r\\n]|\\.(?=\\p{javaWhitespace}|\\z)");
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

    private static final Pattern DOSE_CONDITION = Pattern.compile("\\b" + CONDITION_PREFIX + "\\z", Pattern.CASE_INSENSITIVE);
    private static final String HORIZONTAL_GAP = "\\h++";
    private static final Pattern MEASUREMENT_PREFIX = Pattern.compile("\\b" + MEASUREMENT + HORIZONTAL_GAP, Pattern.CASE_INSENSITIVE);

    private static final Pattern MEASUREMENT_INTERVAL = Pattern.compile(
            "(\\b" + MEASUREMENT + "\\h++in\\h++[0-9]++\\h++(?:hours?|days?|weeks?))\\h++then(?="
                    + EXPLICIT_FREQUENCY.pattern() + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_NOTE = Pattern.compile(
            "(?:^|[,;.])\\h*+(?:" + MEASUREMENT + "|" + FOLLOW_UP + "|" + SUPPLY + ")", Pattern.CASE_INSENSITIVE);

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

    private static final Pattern NOTE_SEPARATOR = Pattern.compile("(?:[,;\\r\\n]|\\.(?=\\s)|\\band\\b)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOSE_AFTER_NOTE = Pattern.compile("(?:" + ADMINISTRATION_VERB + "\\h++)?" + DOSE_AMOUNT, Pattern.CASE_INSENSITIVE);

    private static final Pattern DISPENSING_SCHEDULE = Pattern.compile(
            "\\bdispensed?\\h++(?:" + WRITTEN_FREQUENCY.pattern() + "|weekly|monthly|daily|" + DISPENSE_COUNT + ")"
                    + "(?=\\h++for\\h++[0-9])", Pattern.CASE_INSENSITIVE);

    private static final Pattern PARENTHETICAL_SUPPLY = Pattern.compile("\\(\\h*+" + SUPPLY + "[^()]*+\\)", Pattern.CASE_INSENSITIVE);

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

    private final DoseConditionParser doseConditions;

    /**
     * The roles {@link #classifyClause} gives a sentence. Only {@link #DOSE_KINDS} make a later
     * sentence a second dose ({@link #laterDoseSentenceBreak}); the others are the notes that do not.
     *
     * @since 2026-12-15
     */
    enum ClauseKind {
        /** Primary medication administration step (dose, route, schedule, duration). */
        ADMINISTRATION,
        /** Active hold/skip/withhold instruction that prevents automated dispense calculation. */
        HOLD,
        /** Active dose modification or extra-dose instruction ({@code double the dose}, {@code increase to 2 tabs}). */
        MODIFICATION,
        /** Clinical vital-sign or laboratory threshold condition ({@code if SBP < 100}, {@code HR < 55}). */
        CONDITIONAL_THRESHOLD,
        /** Monitoring, laboratory follow-up, return, or storage instruction ({@code check BP daily}, {@code discard after 28 days}). */
        MONITORING_FOLLOWUP,
        /** Explicit dispensing or supply note ({@code dispense 30 tablets}, {@code qty 30}, {@code mitte 30}). */
        SUPPLY,
        /** Attached test-supply usage clause ({@code use 1 lancet}, {@code use blood glucose strip}). */
        TEST_SUPPLY,
        /** Daily dose ceiling clause ({@code max 8 tablets daily}, {@code not to exceed 4 per 24h}). */
        DAILY_LIMIT,
        /** Non-dosing counseling or safety advice ({@code take with food}, {@code do not double the dose}). */
        COUNSELING
    }

    /**
     * Creates a clause splitter backed by the given dose-condition parser. The splitter reads no
     * word itself: a sentence takes its tokens from what its caller lexed
     * ({@link #laterDoseSentenceBreak(String, List)}).
     *
     * @param doseConditions DoseConditionParser the holds, dose changes and thresholds a clause kind depends on
     * @throws NullPointerException when {@code doseConditions} is {@code null}
     */
    public SigClauseSplitter(DoseConditionParser doseConditions) {
        this.doseConditions = Objects.requireNonNull(doseConditions, "doseConditions");
    }

    /**
     * The tokens of {@code tokens}, read from {@code text}, that lie in {@code [start, end)} and are
     * still written there, with their spans counted from {@code start}: the tokens a sentence of
     * {@code text} holds. A token whose closing full stop is the character at {@code end}
     * ({@code O.U.} or {@code TOP.} in a sentence that ends at that full stop) is held as the lexer
     * reads it without that stop ({@link SigLexer#withoutClosingStop}). {@code text} may have
     * regions set aside as spaces; a token there is no longer written and is not held.
     */
    private static List<SigToken> tokensIn(List<SigToken> tokens, String text, int start, int end) {
        int low = 0;
        int high = tokens.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (tokens.get(mid).start() < start) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        List<SigToken> within = new ArrayList<>();
        for (int i = low; i < tokens.size() && tokens.get(i).start() < end; i++) {
            SigToken token = tokens.get(i);
            if (token.end() <= end) {
                addWritten(token, text, start, within);
            } else if (token.end() - 1 == end && token.length() > 1 && token.text().endsWith(".")) {
                for (SigToken shortened : SigLexer.withoutClosingStop(token)) {
                    addWritten(shortened, text, start, within);
                }
            }
        }
        return within;
    }

    /** Adds {@code token} to {@code within}, its span counted from {@code start}, when {@code text} still writes it. */
    private static void addWritten(SigToken token, String text, int start, List<SigToken> within) {
        if (text.startsWith(token.text(), token.start())) {
            within.add(new SigToken(token.kind(), token.text(), token.normalized(),
                    token.start() - start, token.end() - start));
        }
    }

    /**
     * The role of {@code slice}, one sentence, read with {@code tokens}, its words with spans counted
     * from its start: a labelled note, a hold, a dose change, a threshold, a test supply, a ceiling,
     * monitoring, a supply note, an administration step, or counselling.
     *
     * @param slice  String the sentence
     * @param tokens List&lt;SigToken&gt; the words of {@code slice}
     * @return ClauseKind the role of the sentence
     */
    ClauseKind classifyClause(String slice, List<SigToken> tokens) {
        Matcher label = LABELLED_NOTE.matcher(slice);
        if (label.lookingAt()) {
            return label.group("limit") != null ? ClauseKind.DAILY_LIMIT
                    : label.group("total") != null ? ClauseKind.SUPPLY : ClauseKind.COUNSELING;
        }
        if (doseConditions.hasDoseHold(slice, 0, slice.length())) {
            return ClauseKind.HOLD;
        }
        if (doseConditions.hasDoseModification(slice, 0, slice.length())) {
            return ClauseKind.MODIFICATION;
        }
        if (doseConditions.findMeasurementCondition(slice, 0, slice.length()) != null) {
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
     * Returns where the first sentence of {@code dosing} ends when a later sentence of it adds a
     * dose, or {@code -1} when none does. A later sentence counts only when it is itself a dose, a
     * hold or a dose change, and only after a first sentence that states a schedule; a note with a
     * number and a unit ({@code Max. 8 tablets/day}, {@code Total: 14 tablets},
     * {@code Strength: 500 mg}) limits or describes the course and is not a second dose.
     *
     * <p>Each sentence is read with the words {@code tokens} holds for it; no word is read again.
     *
     * @param dosing String dosing clause text
     * @param tokens List&lt;SigToken&gt; the tokens of the text {@code dosing} was taken from, from one
     *               lexer pass: their spans index {@code dosing}, which starts where that text starts
     *               and may end before it or hold regions set aside as spaces
     * @return int the offset of the first sentence break of {@code dosing} when a later sentence adds
     *         a dose, else {@code -1}
     * @throws NullPointerException when {@code tokens} is {@code null}
     */
    public int laterDoseSentenceBreak(String dosing, List<SigToken> tokens) {
        Objects.requireNonNull(tokens, "tokens");
        int sentenceBreak = firstSentenceBreak(dosing, 0, dosing.length());
        if (sentenceBreak < 0 || !hasSchedule(dosing.substring(0, sentenceBreak))) {
            return -1;
        }
        return hasDoseSentence(dosing, sentenceBreak + 1, tokens) ? sentenceBreak : -1;
    }

    /**
     * Returns {@code true} when {@code text} from {@code from} on holds an additional dose, a hold
     * or a dose change ({@link DoseConditionParser#findAdditionalDose}) in a sentence that is itself a dose, a hold or
     * a dose change. A dose-like number in a note sentence ({@code Max. 8 tablets/day}) is not one.
     */
    private boolean hasDoseSentence(String text, int from, List<SigToken> tokens) {
        int length = text.length();
        int searchFrom = from;
        int sentenceStart = from;
        TextSpan dose;
        while ((dose = doseConditions.findAdditionalDose(text, searchFrom, length)) != null) {
            // The sentence that holds the dose's last character: a dose found at a sentence's
            // opening punctuation (". 2 tabs") belongs to the sentence it opens.
            int sentenceEnd = sentenceEnd(text, sentenceStart);
            while (sentenceEnd < dose.end()) {
                sentenceStart = sentenceEnd + 1;
                sentenceEnd = sentenceEnd(text, sentenceStart);
            }
            if (isDoseSentence(text, sentenceStart, sentenceEnd, tokens)) {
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

    private boolean isDoseSentence(String text, int start, int end, List<SigToken> tokens) {
        int from = start;
        int to = end;
        while (from < to && Character.isWhitespace(text.charAt(from))) {
            from++;
        }
        while (to > from && Character.isWhitespace(text.charAt(to - 1))) {
            to--;
        }
        String sentence = text.substring(from, to);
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
            from += doseStart;
        }
        List<SigToken> words = tokensIn(tokens, text, from, to);
        return !words.isEmpty() && DOSE_KINDS.contains(classifyClause(sentence, words));
    }

    /**
     * Finds the first sentence break index in {@code text[start..end)}, skipping dosing abbreviations
     * such as {@code p.o.}, {@code tab.}, or {@code cap.}, and the dot of a schedule abbreviation
     * such as {@code b.i.d.} when the instruction continues after it ({@code b.i.d. for 7 days}).
     *
     * <p>This is the package's one sentence-boundary rule ({@link #sentenceBreak}): no token or
     * other class answers where a sentence ends. A break is {@code ;}, {@code !}, {@code ?}, a line
     * break, or a full stop before ASCII whitespace or the end of {@code [start, end)} that
     * {@code isAbbreviationDot} does not keep inside an abbreviation.
     *
     * @param text  String text to scan
     * @param start int inclusive start offset
     * @param end   int exclusive end offset
     * @return int index of first sentence punctuation, or {@code -1} when none exists
     */
    public int firstSentenceBreak(String text, int start, int end) {
        return sentenceBreak(text, start, end);
    }

    /**
     * The one sentence-boundary rule, for {@link #firstSentenceBreak}: the first
     * {@link #SENTENCE_PUNCTUATION} in {@code [start, end)} whose full stop, if it is one, comes
     * before ASCII whitespace ({@code \s}) or the end and is not kept inside an abbreviation by
     * {@code isAbbreviationDot}.
     */
    private static int sentenceBreak(String text, int start, int end) {
        Matcher punct = SENTENCE_PUNCTUATION.matcher(text).region(start, end);
        Matcher dosing = DOSING_ABBREVIATION.matcher(text).useTransparentBounds(true);
        Matcher schedule = SCHEDULE_ABBREVIATION.matcher(text).useTransparentBounds(true);
        while (punct.find()) {
            int at = punct.start();
            if (text.charAt(at) != '.') {
                return at;
            }
            if ((at + 1 == end || isAsciiWhitespace(text.charAt(at + 1)))
                    && !isAbbreviationDot(text, at, end, dosing, schedule)) {
                return at;
            }
        }
        return -1;
    }

    /** Whether {@code c} is what {@code \s} matches: space, tab, line feed, vertical tab, form feed, carriage return. */
    private static boolean isAsciiWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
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
            TextSpan dose = doseConditions.findAdditionalDose(text, opening.end(), close);
            if (dose != null) {
                Matcher join = TAPER_SEPARATOR.matcher(text).region(opening.end(), close);
                if (join.find() && join.start() <= dose.start()
                        && doseConditions.findMeasurementCondition(text, opening.start(), join.start()) == null) {
                    result.append(text, join.start(), close).append(' ');
                } else {
                    result.append(text, opening.start(), end);
                }
            } else if (doseConditions.hasConditionalRate(text, opening.start(), close)) {
                result.append(text, opening.start(), end);
            }
            start = end;
        }
        return start == 0 ? text : result.append(text, start, text.length()).toString();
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
