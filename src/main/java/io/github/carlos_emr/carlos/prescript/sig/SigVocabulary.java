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

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;

/**
 * Shared package-private clinical vocabularies: each word list declared once, the linear-time
 * pattern fragments two or more classes of {@code io.github.carlos_emr.carlos.prescript.sig} compose,
 * and the small readings built on them. The character-level helpers are {@link SigScan}'s.
 *
 * @since 2026-12-15
 */
final class SigVocabulary {

    private SigVocabulary() {
    }

    static final String FREQ_WEEKLY = "Q1Week";
    static final String TWICE_WEEKLY = "twice weekly";

    static final String COUNT = "(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|[0-9]++(?:\\.[0-9]++)?)";

    static final Map<String, String> WORD_NUMBERS = Map.ofEntries(
            Map.entry("zero", "0"), Map.entry("one", "1"), Map.entry("two", "2"), Map.entry("three", "3"),
            Map.entry("four", "4"), Map.entry("five", "5"), Map.entry("six", "6"), Map.entry("seven", "7"),
            Map.entry("eight", "8"), Map.entry("nine", "9"), Map.entry("ten", "10"));

    // The word classes of SigLexer: a word in one of these lists is lexed as that kind of token.
    // DOSE_UNITS overlaps COUNTED_FORMS and MEASURED_DOSE_UNITS, and TIME_UNITS overlaps TIME_WORDS:
    // they are different lists on purpose, and merging any two would change what a word is.

    static final Set<String> FREQUENCY_WORDS = Set.of(
            "od", "bid", "tid", "qid", "qam", "qpm", "qhs", "daily", "weekly", "monthly");
    static final Set<String> ROUTE_CODES = Set.of(
            "po", "sl", "im", "sc", "patch", "inh", "supp");
    static final Set<String> EYE_SITE_CODES = Set.of("os", "ou");
    static final Set<String> TIME_UNITS = Set.of(
            "h", "hr", "hrs", "hour", "hours", "min", "mins", "minute", "minutes",
            "sec", "secs", "second", "seconds", "d", "day", "days",
            "w", "wk", "wks", "week", "weeks", "m", "mo", "mos", "month", "months");
    static final Set<String> MEASUREMENT_WORDS = Set.of(
            "bp", "sbp", "dbp", "inr", "spo2", "bg", "pulse", "glucose", "temperature");
    static final Set<String> DOSE_UNITS = Set.of(
            "tab", "tabs", "tablet", "tablets", "cap", "caps", "capsule", "capsules",
            "pill", "pills", "puff", "puffs", "spray", "sprays", "drop", "drops", "gtt", "gtts",
            "patch", "patches", "supp", "supps", "suppository", "suppositories",
            "sachet", "sachets", "packet", "packets", "lozenge", "lozenges",
            "vial", "vials", "amp", "amps", "ampoule", "ampoules", "inhalation", "inhalations",
            "ml", "unit", "units", "mg", "mgs", "milligram", "milligrams",
            "mcg", "mcgs", "\u00b5g", "\u03bcg", "ug", "microgram", "micrograms",
            "g", "gm", "gms", "gram", "grams", "iu", "meq", "milliequivalent", "milliequivalents",
            "mmol", "millimole", "millimoles");
    static final Set<String> METHOD_VERBS = Set.of(
            "take", "apply", "rub", "instill", "inhale", "insert", "use", "inject", "give");
    static final Set<String> CONNECTORS = Set.of(
            "then", "and", "or", "to", "for", "per", "x");
    static final Set<String> DOTTED_DOSE_ABBREVS = Set.of("tab", "tabs", "cap", "caps");

    static final Set<String> COUNTED_FORMS = Set.of(
            "tab", "tabs", "tablet", "tablets", "cap", "caps", "capsule", "capsules",
            "pill", "pills", "puff", "puffs", "spray", "sprays", "drop", "drops", "gtt", "gtts",
            "patch", "patches", "supp", "supps", "suppository", "suppositories",
            "sachet", "sachets", "packet", "packets", "lozenge", "lozenges",
            "vial", "vials", "amp", "amps", "ampoule", "ampoules", "inhalation", "inhalations");

    static final Set<String> MEASURED_DOSE_UNITS = Set.of("ml", "unit", "units");

    static final Set<String> DATE_WORDS = Set.of(
            "until", "till", "on", "by", "from", "starting", "after", "before", "since");

    static final Set<String> TIME_WORDS = Set.of(
            "h", "hr", "hrs", "hour", "hours", "min", "mins", "minute", "minutes");

    /**
     * Operators that make the number after them a threshold, not a dose: {@code INR < 3},
     * {@code INR >= 2}. An equals sign is decided by what it follows ({@link #isDatedOrCompared}).
     */
    static final String COMPARISON_CHARACTERS = "<>\u2264\u2265";

    static final Set<String> THRESHOLD_WORDS = Set.of("than", "over", "above", "below", "under");

    static final Set<String> INTERVAL_WORDS = Set.of("in", "every", "after", "within");

    static final Set<String> NON_ORAL_WORDS = Set.of("iv", "im", "sc", "sq", "subq");

    static final List<String> NON_ORAL_WORD_STARTS = List.of("subcut", "intramuscular", "intravenous", "inject", "inh");

    static final Set<String> OTHER_ROUTE_WORDS = Set.of(
            "pr", "rectal", "rectally", "rectum", "vagina", "nasal", "nasally", "intranasal", "intranasally",
            "buccal", "buccally", "sublingual", "sublingually", "ophthalmic", "otic", "ear", "ears",
            "nostril", "nostrils", "transdermal", "transdermally");

    static final Set<String> TOPICAL_WORDS = Set.of(
            "top", "topical", "topically", "externally", "pv", "vaginal", "vaginally",
            "intravaginal", "intravaginally", "apply", "applied");

    static final Set<String> APPLICATION_SITES = Set.of(
            "skin", "face", "scalp", "hand", "hands", "feet", "foot", "knee", "knees", "elbow", "elbows",
            "back", "leg", "legs", "arm", "arms", "chest", "neck", "rash", "lesion", "lesions",
            "wound", "wounds", "nail", "nails", "lip", "lips");

    static final Set<String> AFFECTED_SITES = Set.of("area", "areas", "skin", "site", "sites");

    static final String WEEKDAY =
            "(?:(?:mon|tues|wednes|thurs|fri|satur|sun)day|mon|tues?|weds?|thu(?:rs?)?|fri|sat|sun)";

    static final String PERIOD =
            "\\s*+(?:(?:/|per|a|each|every|-)\\s*+)?(daily|day|weekly|wkly|week|monthly|month)(?![a-z])";

    static final Pattern WRITTEN_FREQUENCY = Pattern.compile(
            "(?:(once|twice|thrice)|(" + COUNT + ")\\s*+(?:x|times?|doses?))" + PERIOD, Pattern.CASE_INSENSITIVE);

    static final Pattern DOSE_COUNT = Pattern.compile("[1-9][0-9]?");

    static final Pattern INTERVAL = Pattern.compile(
            "(?:(once|twice|thrice|" + COUNT + "\\s*+(?:x|times?|doses?))\\s++)?every\\s++(?:("
                    + COUNT + "|twelve|twenty-four)\\s*+)?(hours?|hrs?|h|days?|weeks?|wks?|months?)\\b",
            Pattern.CASE_INSENSITIVE);

    static final String SHORT_FREQUENCY =
            "(?:[BTQ](?:ID|\\.I\\.D\\.?)|Q(?:1|2|1-2|3-4|4|4-6|6|8|12)H|QAM|QPM|QHS|Q[12]Week|Q[13]Month|weekly|monthly|daily)";

    static final Pattern OD_ABBREVIATION = Pattern.compile("(?<![\\w.])O\\.?D\\.?(?![\\w.])", Pattern.CASE_INSENSITIVE);

    static final String FREQUENCY_PHRASE = "(?:" + WRITTEN_FREQUENCY.pattern()
            + "|" + INTERVAL.pattern() + "|" + SHORT_FREQUENCY + "(?=$|[\\s,.;:]))";

    static final Pattern EXPLICIT_FREQUENCY = Pattern.compile(
            "(?:^|\\s|(?<=[,;:]))" + FREQUENCY_PHRASE, Pattern.CASE_INSENSITIVE);

    static final Pattern OTHER_EYE_ABBREVIATION =
            Pattern.compile("(?<![\\w.])O\\.?[SU]\\.?(?![\\w.])", Pattern.CASE_INSENSITIVE);

    static final Pattern ORAL_CONTEXT = Pattern.compile(
            "\\b(?:by\\s++mouth|orally|per\\s++os|p\\.o\\.)(?!\\w)", Pattern.CASE_INSENSITIVE);

    static final Pattern PER_OS_ROUTE = Pattern.compile("\\b(?:per\\s++os\\b|p\\.o\\.(?!\\w))", Pattern.CASE_INSENSITIVE);

    // In the base parser's priority order: RouteResolver saves the first of these a step writes. The
    // eye sites OU and OS are not here: whether the two letters are an eye site is SigLexer's answer,
    // and RouteResolver reads the sites from its tokens.
    static final String ROUTE_CODE_ALTERNATIVES = "PO|SL|IM|SC|PATCH|TOP\\.|INH|SUPP|O\\.D\\.|OD";

    static final Pattern ROUTE_END_PATTERN = Pattern.compile("\\s(" + ROUTE_CODE_ALTERNATIVES + ")$", Pattern.CASE_INSENSITIVE);

    static final Pattern ROUTE_SPACE_PATTERN = Pattern.compile("\\s(" + ROUTE_CODE_ALTERNATIVES + ")(?=\\s)", Pattern.CASE_INSENSITIVE);

    static final String FOLLOW_UP =
            "(?:recheck|checks?|review|reassess|monitor(?:ing)?|measure|weigh|record|test(?!\\h++strips?\\b)|follow[ -]?up|f/u|rtc"
                    + "|repeat\\h++labs?|testing\\h++(?:blood|glucose|INR)"
                    + "|return\\h++(?:in|to\\h++clinic|for)|discard|dispose|refrigerate|store|keep\\h++refrigerated"
                    + "|replace\\h++(?:the\\h++)?bottle|use\\h++within|do\\h++not\\h++(?:keep|use\\h++after))\\b";

    static final String STEP_JOIN = "\\b(?:then|followed by)\\b";

    static final Pattern TAPER_SEPARATOR = Pattern.compile(
            STEP_JOIN + "(?!\\s++(?:" + FOLLOW_UP + "|(?:spit|rinse|gargle)\\b))", Pattern.CASE_INSENSITIVE);

    static final String SUPPLY = "(?:dispensed?|disp|qty|quantity|supply|mitte)\\b";

    static final String COUNTED_UNIT = "(?:tab(?:let)?s?|caps?(?:ules?)?)";

    static final String DISPENSE_COUNT = "([0-9]++)\\h++" + COUNTED_UNIT;

    static final Pattern COURSE = Pattern.compile(
            "(?<![\\w.,/\\u2013\\u2014-])x?([0-9]++(?:\\.[0-9]++)?|\\.[0-9]++)\\s*+(days?|weeks?|months?|mo|[dwm])(?![a-z/])",
            Pattern.CASE_INSENSITIVE);

    static final Pattern SHORTHAND_DURATION = Pattern.compile(
            "(?:^|\\s)(?:(x|for)\\s*+)?(\\d++)\\s*+/\\s*+(7|52|12)(?![0-9/])", Pattern.CASE_INSENSITIVE);

    static final Pattern DOSE_NUMBER = Pattern.compile(
            "\\d|\\b(?:zero|one|two|three|four|five|six|seven|eight|nine|ten)\\b", Pattern.CASE_INSENSITIVE);

    static final Pattern NUMERIC_COMMA = Pattern.compile("[0-9],[0-9]");

    static final Pattern RANGE_SEPARATOR = Pattern.compile(
            "\\s*+(?:[-\\u2013\\u2014]|\\b(?:to|or)\\b)\\s*+", Pattern.CASE_INSENSITIVE);

    static final Pattern MIXED_HALF = Pattern.compile(
            "\\b(" + COUNT + ")\\s++and\\s++(?:a\\s++|one\\s++)?half\\b", Pattern.CASE_INSENSITIVE);

    // A mixed number written with "and" ("1 and 1/2"). The unit may be written against the
    // fraction ("1 and 1/2mL"), so the denominator ends at its last digit, not at a word boundary.
    static final Pattern MIXED_FRACTION = Pattern.compile(
            "\\b" + COUNT + "\\h++and\\h++[0-9]++/[0-9]++", Pattern.CASE_INSENSITIVE);

    static final Pattern WRITTEN_FRACTION = Pattern.compile(
            "\\b(?:one\\s++|a\\s++)?(half|quarter)\\b(?=\\s++(?:(?:of\\s++)?a\\s++)?(?:tab(?:let)?s?|capsules?|ml)\\b)",
            Pattern.CASE_INSENSITIVE);

    static final String TEST_SUPPLY_MODIFIER_TEXT = "(?:blood\\h++(?:glucose|sugar)|glucose|ketone|urine|test)";

    static final Pattern INSTILL_METHOD = Pattern.compile("\\binstill(?![a-z])", Pattern.CASE_INSENSITIVE);

    // These verbs open a dose only where a counted administration follows ("use within 30 days"
    // does not). Units and IU are left out on purpose: "Inject 12 units QHS" is how insulin and
    // heparin are written, the product is dispensed in mL, pens or vials, and OSCAR 19 read neither
    // a dose nor a quantity from such a direction, so the prescriber enters the quantity.
    static final Pattern COUNTED_METHOD_PATTERN = Pattern.compile(
            "\\b(?:inhale|insert|use|inject)\\b(?=\\s++" + COUNT
                    + "(?:" + RANGE_SEPARATOR.pattern() + COUNT + ")?\\s*+(?:puffs?|inhalations?|suppositories|suppository"
                    + "|(?:" + TEST_SUPPLY_MODIFIER_TEXT + "\\s++)*+strips?|lancets?|sprays?|vials?|amp(?:oule)?s?|sachets?|packets?|patches?|ml|mc?g)\\b)",
            Pattern.CASE_INSENSITIVE);

    // An amount written in units or IU ("12 units", "4-6 IU"), not a concentration ("100 units/mL").
    static final Pattern UNIT_AMOUNT = Pattern.compile(
            "(?<![\\w.,/#-])" + COUNT + "(?:" + RANGE_SEPARATOR.pattern() + COUNT + ")?\\s*+"
                    + "(?:units?|iu|international\\s++units?)\\b(?!\\s*+(?:/|per\\b))",
            Pattern.CASE_INSENSITIVE);

    static final Pattern[] METHOD_PATTERNS = {
            Pattern.compile("\\btake(?![a-z])", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bapply(?![a-z])", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\brub well in\\b", Pattern.CASE_INSENSITIVE),
            INSTILL_METHOD,
            COUNTED_METHOD_PATTERN
    };

    // Fragments of a dose and of a condition that both SigClauseSplitter and DoseConditionParser compose.

    static final String DETERMINER = "(?:(?:your|the)\\h++)?";
    static final String CONDITION_PREFIX =
            "(?:if|when|unless)\\h++" + DETERMINER + "(?:(?:home|systolic|diastolic|fasting)\\h++)?";
    static final String ADMINISTRATION_VERB = "(?:take|use|apply|instill|inhale|inject|insert|give)";
    static final String SINGLE_DOSE_AMOUNT = "(?:" + COUNT + "(?:/[0-9]++)?|[\\u00bc\\u00bd\\u00be]|\\.[0-9]++|half|quarter)";
    static final String DOSE_AMOUNT = SINGLE_DOSE_AMOUNT + "(?:\\h*+[-\\u2013\\u2014]\\h*+" + SINGLE_DOSE_AMOUNT + ")?"
            + "(?![0-9./]|\\h*+[-\\u2013\\u2014]\\h*+[0-9]|\\h*+(?:hours?|hrs?|h|days?|weeks?|wks?|months?|mos?|minutes?|mins?|seconds?|secs?|glass(?:es)?|cups?|oz)\\b)";
    static final String ATTACHED_TEST_SUPPLY =
            "use\\h++(?:" + COUNT + "\\h++)?(?:" + TEST_SUPPLY_MODIFIER_TEXT + "\\h++)*+(?:strips?|lancets?|glucometer|meter|cuff)\\b";
    static final Pattern ATTACHED_TEST_SUPPLY_PATTERN = Pattern.compile(ATTACHED_TEST_SUPPLY, Pattern.CASE_INSENSITIVE);

    // What a note is (a monitoring, follow-up or supply clause) and what a daily ceiling is: the clause
    // splitter ends a dosing clause at a note and classifies a ceiling; DailyLimitParser reads ceilings
    // outside notes; ScheduleParser sets a ceiling aside before it reads a frequency.

    static final String MEASUREMENT =
            "(?:BP|INR|SpO2|O2\\h++sats?|temperature|glucose|blood\\h++(?:pressure|glucose|sugars?|work|tests?))\\b";
    static final String INLINE_SUPPLY = "\\h++[0-9]++\\h++[a-z]++\\h++(?:po|sl|by\\h++mouth|orally)\\b";
    static final Pattern MONITORING_ASIDE_START = Pattern.compile(
            "\\(\\h*+(?:" + FOLLOW_UP + "|" + MEASUREMENT + ")", Pattern.CASE_INSENSITIVE);
    static final Pattern NON_DOSING_CLAUSE = Pattern.compile(
            "(?:[,;.\\r\\n]\\h*+|\\band\\h++|" + STEP_JOIN + "\\s++|(?<=\\s))"
                    + "(?:" + FOLLOW_UP + "|" + SUPPLY + "(?!" + INLINE_SUPPLY + "))"
                    + "|(?:[,;.\\r\\n]\\h*+|\\band\\h++|" + STEP_JOIN + "\\s++)" + ATTACHED_TEST_SUPPLY
                    + "|" + MONITORING_ASIDE_START.pattern(), Pattern.CASE_INSENSITIVE);
    static final Pattern DAILY_LIMIT = Pattern.compile(
            "\\b(?:(?:max(?:imum)?|limit)\\b[.:]?(?:\\s++(?:of|to))?|(?:not\\s++to|do\\s++not)\\s++exceed\\b"
                    + "|(?:no|(?:not|never)(?:\\s++(?:take|use|give))?)\\s++more\\s++than\\b|up\\s++to\\b)"
                    + "(?:\\s++(" + COUNT + ")(?:\\s*+([a-z]++))?\\s*+"
                    + "(?:daily|(?:per|a|each|/|in\\s++(?:a|one|any))\\s*+day|(?:in|per|/)\\s*+(?:(?:any|a)\\s++)?24[\\s-]*+(?:hours?|hrs?|h))\\b)?",
            Pattern.CASE_INSENSITIVE);

    // Patterns two components read: a frequency range ("1-2 times daily": ScheduleParser and
    // DoseParser), written eye wording (RouteResolver, EyeSiteResolver, ScheduleParser), a pair that
    // is not two eyes (EyeSiteResolver, ScheduleParser), and a drop count with its total prefix
    // (EyeSiteResolver and DoseParser).

    static final String RANGE_JOIN = "\\s*+(?:[-\\u2013\\u2014/]|to|or)\\s*+";
    static final Pattern FREQUENCY_RANGE = Pattern.compile(
            "\\b(?:(?:once|twice|thrice|" + COUNT + "(?:\\s*+(?:x|times?))?)"
                    + RANGE_JOIN + WRITTEN_FREQUENCY.pattern() + "|"
                    + SHORT_FREQUENCY + RANGE_JOIN + SHORT_FREQUENCY + "(?![a-z]))",
            Pattern.CASE_INSENSITIVE);
    static final Pattern WRITTEN_EYE = Pattern.compile(
            "\\b(right|left|both|each|per|r(?:t)?\\.?|l(?:t)?\\.?)\\s++eyes?\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern NON_EYE_PAIR = Pattern.compile("\\b(?:per|each)\\s++(?:ear|nostril)\\b", Pattern.CASE_INSENSITIVE);
    static final String DROP_COUNT =
            "(?:[\\d./-]++|one|two|three|four|five|six|seven|eight|nine|ten)\\s*+(?:drops?|gtts?)\\b";
    static final String DROP_TOTAL_PREFIX = "(?:a\\s++)?total(?:\\s++of)?\\s++";

    /**
     * A written rate's dose count and period ({@code twice daily}, {@code 3 times a week}), from a
     * whole-text {@code WRITTEN_FREQUENCY} match.
     *
     * @param doses  int the dose count ({@link #doseCount}), {@code 0} when the count is not a supported number
     * @param period char the period ({@link #periodUnit}): {@code D}, {@code W} or {@code M}
     */
    record WrittenRate(int doses, char period) {}

    /**
     * Reads {@code text} as a whole written rate.
     *
     * @param text String the text, matched whole and as it is
     * @return WrittenRate its dose count and period, or {@code null} when {@code text} is not a written rate
     */
    static WrittenRate writtenRate(String text) {
        Matcher counted = WRITTEN_FREQUENCY.matcher(text);
        return counted.matches()
                ? new WrittenRate(doseCount(counted.group(1), counted.group(2)), periodUnit(counted.group(3)))
                : null;
    }

    /**
     * Returns the number of doses a written rate states, from the parts of a
     * {@code WRITTEN_FREQUENCY} match: {@code once}, {@code twice} or {@code thrice}, or a count.
     *
     * @param multiplier String {@code once}, {@code twice} or {@code thrice}, or {@code null} when a count is written
     * @param count      String the written count (digits or a number word), read when {@code multiplier} is {@code null}
     * @return int the dose count, or {@code 0} when the count is not a supported number
     */
    static int doseCount(String multiplier, String count) {
        if (multiplier != null) {
            return switch (multiplier.toLowerCase(Locale.ROOT)) {
                case "once" -> 1;
                case "twice" -> 2;
                default -> 3;
            };
        }
        String number = convertWordToNumerical(count);
        return DOSE_COUNT.matcher(number).matches() ? Integer.parseInt(number) : 0;
    }

    /**
     * Returns the period of a written rate ({@code D}, {@code W} or {@code M}) from the period word
     * of a {@code WRITTEN_FREQUENCY} match.
     *
     * @param period String the written period word ({@code daily}, {@code a week}, ...)
     * @return char upper-case first letter of the period
     */
    static char periodUnit(String period) {
        return Character.toUpperCase(period.charAt(0));
    }

    static boolean isCountedForm(String word) {
        return word != null && COUNTED_FORMS.contains(lowerCase(word));
    }

    static boolean isPlainInteger(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (!isDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    static String convertWordToNumerical(String s) {
        if (s == null) {
            return "0";
        }
        String trimmed = s.trim();
        if ("null".equalsIgnoreCase(trimmed)) {
            return "0";
        }
        String wordValue = WORD_NUMBERS.get(lowerCase(trimmed));
        if (wordValue != null) {
            return wordValue;
        }
        return isStringToNumber(trimmed) ? trimmed : "0";
    }

    static boolean isStringToNumber(String s) {
        if (s == null) {
            return false;
        }
        String trimmed = s.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        int end = decimalEndAt(trimmed, 0);
        return end == trimmed.length();
    }

    static boolean hasSchedule(String text) {
        return EXPLICIT_FREQUENCY.matcher(text).find() || OD_ABBREVIATION.matcher(text).find();
    }

    static int firstScheduleEnd(String text) {
        Matcher explicit = EXPLICIT_FREQUENCY.matcher(text);
        int end = explicit.find() ? explicit.end() : -1;
        Matcher od = OD_ABBREVIATION.matcher(text);
        if (od.find() && (end < 0 || od.end() < end)) {
            end = od.end();
        }
        return end;
    }

    static boolean isTimingInterval(String directions, int start) {
        return INTERVAL_WORDS.contains(lowerCase(wordBefore(directions, start)));
    }

    /** Returns {@code true} when {@code text} contains an administration verb of {@link #METHOD_PATTERNS}. */
    static boolean hasMethodWord(String text) {
        for (Pattern pattern : METHOD_PATTERNS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasNonOralWord(String instructions) {
        for (String word : wordsOf(instructions)) {
            if (NON_ORAL_WORDS.contains(word) || NON_ORAL_WORD_STARTS.stream().anyMatch(word::startsWith)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasTopicalWording(String instructions) {
        List<String> words = wordsOf(instructions);
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            String next = i + 1 < words.size() ? words.get(i + 1) : "";
            String afterNext = i + 2 < words.size() ? words.get(i + 2) : "";
            if (TOPICAL_WORDS.contains(word)
                    || ("affected".equals(word) && AFFECTED_SITES.contains(next))
                    || ("to".equals(word) && (APPLICATION_SITES.contains(next)
                    || ("the".equals(next) && APPLICATION_SITES.contains(afterNext))))) {
                return true;
            }
        }
        return false;
    }

    static boolean isDatedOrCompared(String instructions, int start) {
        int operatorEnd = skipWhitespaceBackward(instructions, start);
        if (operatorEnd > 0) {
            char operator = instructions.charAt(operatorEnd - 1);
            if (COMPARISON_CHARACTERS.indexOf(operator) >= 0
                    || (operator == '=' && !restatesAmount(instructions, operatorEnd - 1))) {
                return true;
            }
        }
        String word = lowerCase(wordBefore(instructions, start));
        return DATE_WORDS.contains(word) || THRESHOLD_WORDS.contains(word);
    }

    /**
     * Returns {@code true} when the equals sign at {@code equalsIndex} restates an amount
     * ({@code 1000 mg = 2 tabs}, {@code 1000 mg (= 2 tabs)}) rather than comparing a measurement
     * with a threshold ({@code INR = 3}, {@code SBP >= 140}, {@code A1C = 7}). It restates when it
     * follows a number of its own, with or without a unit, or opens a parenthesis; a number that is
     * the tail of a name ({@code A1C}, {@code O2}) is not an amount.
     */
    private static boolean restatesAmount(String text, int equalsIndex) {
        int end = skipWhitespaceBackward(text, equalsIndex);
        if (end == 0) {
            return true;
        }
        char last = text.charAt(end - 1);
        if (last == '(') {
            return true;
        }
        if (last == '=' || last == '!' || COMPARISON_CHARACTERS.indexOf(last) >= 0) {
            return false;
        }
        int numberEnd = end;
        while (numberEnd > 0 && Character.isLetter(text.charAt(numberEnd - 1))) {
            numberEnd--;
        }
        numberEnd = skipWhitespaceBackward(text, numberEnd);
        int numberStart = numberEnd;
        while (numberStart > 0 && (isDigit(text.charAt(numberStart - 1))
                || text.charAt(numberStart - 1) == '.' || text.charAt(numberStart - 1) == '/')) {
            numberStart--;
        }
        return numberStart < numberEnd && isDigit(text.charAt(numberEnd - 1))
                && (numberStart == 0 || !Character.isLetter(text.charAt(numberStart - 1)));
    }

    /**
     * Returns {@code text} with written fractions as numbers ({@code one and a half} as
     * {@code 1 1/2}, {@code ½} as {@code  1/2}, {@code half a tab} as {@code 1/2 a tab}), and where
     * each character of the result was written in {@code text}.
     *
     * @param text String administration text as written
     * @return FractionText the text with fractions as numbers
     */
    static FractionText normalizeFractions(String text) {
        FractionText mixed = FractionText.written(text).rewrite(MIXED_HALF.matcher(text),
                match -> convertWordToNumerical(match.group(1)) + " 1/2");
        FractionText vulgar = mixed.withVulgarFractionsAsNumbers();
        return vulgar.rewrite(WRITTEN_FRACTION.matcher(vulgar.text()),
                match -> "half".equalsIgnoreCase(match.group(1)) ? "1/2" : "1/4");
    }

    /**
     * Administration text with written fractions as numbers, and for each of its offsets the offset
     * in the text as written that it was read from: an offset outside a rewritten fraction maps to
     * the same character, one inside maps to where the fraction starts.
     */
    static final class FractionText {

        private final String text;
        private final int[] writtenOffsets;

        private FractionText(String text, int[] writtenOffsets) {
            this.text = text;
            this.writtenOffsets = writtenOffsets;
        }

        private static FractionText written(String text) {
            int[] offsets = new int[text.length() + 1];
            for (int i = 0; i < offsets.length; i++) {
                offsets[i] = i;
            }
            return new FractionText(text, offsets);
        }

        /** The text with fractions as numbers. */
        String text() {
            return text;
        }

        /**
         * Returns the offset in the text as written of {@code offset} into {@link #text()}.
         *
         * @param offset int an offset into {@link #text()}, from {@code 0} to its length
         * @return int the offset in the text as written
         */
        int writtenOffset(int offset) {
            return writtenOffsets[offset];
        }

        /** Replaces every match of {@code matcher}, which reads {@link #text()}, as {@code Matcher.replaceAll} would. */
        private FractionText rewrite(Matcher matcher, Function<MatchResult, String> replacement) {
            if (!matcher.find()) {
                return this;
            }
            Builder out = new Builder(text.length());
            int copied = 0;
            do {
                out.copy(this, copied, matcher.start());
                out.insert(replacement.apply(matcher), writtenOffsets[matcher.start()]);
                copied = matcher.end();
            } while (matcher.find());
            out.copy(this, copied, text.length());
            return out.build(writtenOffsets[text.length()]);
        }

        private FractionText withVulgarFractionsAsNumbers() {
            Builder out = new Builder(text.length());
            int copied = 0;
            for (int i = 0; i < text.length(); i++) {
                String number = switch (text.charAt(i)) {
                    case '\u00bd' -> " 1/2";
                    case '\u00bc' -> " 1/4";
                    case '\u00be' -> " 3/4";
                    default -> null;
                };
                if (number != null) {
                    out.copy(this, copied, i);
                    out.insert(number, writtenOffsets[i]);
                    copied = i + 1;
                }
            }
            if (copied == 0) {
                return this;
            }
            out.copy(this, copied, text.length());
            return out.build(writtenOffsets[text.length()]);
        }

        private static final class Builder {
            private final StringBuilder text;
            private int[] offsets;

            Builder(int capacity) {
                text = new StringBuilder(capacity + 8);
                offsets = new int[capacity + 9];
            }

            void copy(FractionText from, int start, int end) {
                for (int i = start; i < end; i++) {
                    add(from.text.charAt(i), from.writtenOffsets[i]);
                }
            }

            void insert(String replacement, int writtenOffset) {
                for (int i = 0; i < replacement.length(); i++) {
                    add(replacement.charAt(i), writtenOffset);
                }
            }

            private void add(char c, int writtenOffset) {
                if (text.length() + 1 >= offsets.length) {
                    offsets = Arrays.copyOf(offsets, offsets.length * 2);
                }
                offsets[text.length()] = writtenOffset;
                text.append(c);
            }

            FractionText build(int writtenEnd) {
                int length = text.length();
                int[] result = Arrays.copyOf(offsets, length + 1);
                result[length] = writtenEnd;
                return new FractionText(text.toString(), result);
            }
        }
    }
}
