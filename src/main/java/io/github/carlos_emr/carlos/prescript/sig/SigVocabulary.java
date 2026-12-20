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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared package-private clinical vocabularies, linear-time compiled patterns, clarification
 * messages, and small text-navigation helpers used across {@code io.github.carlos_emr.carlos.prescript.sig}.
 *
 * @since 2026-12-15
 */
final class SigVocabulary {

    private SigVocabulary() {
    }

    /** Inclusive-start, exclusive-end span in a source instruction string. */
    record TextSpan(int start, int end) {}

    static final String CLARIFY_OD =
            "OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity.";
    static final String CLARIFY_SEPARATE_EYES =
            "Enter separate directions for different doses or sites. For equal eye doses, write the number of drops per eye.";
    static final String CLARIFY_ALLOCATION =
            "Check that the total drop count equals the sum of the doses for both eyes.";
    static final String CLARIFY_FREQUENCY =
            "Write one supported administration frequency for each dosing step.";
    static final String CLARIFY_TAPER =
            "Write the dose, frequency and duration for every dosing step before calculating the quantity.";
    static final String CLARIFY_COURSE =
            "Check that the total drop count agrees with the dose and course duration.";
    static final String CLARIFY_DISPENSING =
            "Check the written dispensing quantity against the dose and course duration.";
    static final String CLARIFY_REVERSED_BOUNDS =
            "The entered maximum dose is below the minimum. Review the written range.";

    static final String FREQ_WEEKLY = "Q1Week";
    static final String TWICE_WEEKLY = "twice weekly";

    static final String COUNT = "(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|[0-9]++(?:\\.[0-9]++)?)";

    static final Map<String, String> WORD_NUMBERS = Map.ofEntries(
            Map.entry("zero", "0"), Map.entry("one", "1"), Map.entry("two", "2"), Map.entry("three", "3"),
            Map.entry("four", "4"), Map.entry("five", "5"), Map.entry("six", "6"), Map.entry("seven", "7"),
            Map.entry("eight", "8"), Map.entry("nine", "9"), Map.entry("ten", "10"));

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

    /**
     * The two letters {@code ou} with another amount after them (digits, a leading-dot decimal, a
     * vulgar fraction, or a written number). The amount before them is checked in code
     * ({@link #endsWithAmount}), which keeps this pattern free of a variable-width lookbehind.
     */
    private static final Pattern OU_BEFORE_AMOUNT = Pattern.compile(
            "(?<=\\h)(?i:ou)(?=\\h++(?:\\.?[0-9]|[\u00bc-\u00be]"
                    + "|(?i:zero|one|two|three|four|five|six|seven|eight|nine|ten)(?![\\w'])))");

    /**
     * An amount that counts administrations ({@code 2 times}, {@code 2x daily}), as opposed to a
     * second dose amount ({@code 2 tabs}) or a course ({@code 2 x 10 days}).
     */
    private static final Pattern ADMINISTRATION_COUNT_AHEAD = Pattern.compile(
            "\\h++" + COUNT + "\\h*+(?:times?\\b|[x\u00d7](?![a-z])(?!\\h*+[0-9]))", Pattern.CASE_INSENSITIVE);

    static final Pattern ORAL_CONTEXT = Pattern.compile(
            "\\b(?:by\\s++mouth|orally|per\\s++os|p\\.o\\.)(?!\\w)", Pattern.CASE_INSENSITIVE);

    static final Pattern PER_OS_ROUTE = Pattern.compile("\\b(?:per\\s++os\\b|p\\.o\\.(?!\\w))", Pattern.CASE_INSENSITIVE);

    // In the base parser's priority order: RouteResolver saves the first of these a step writes.
    static final String ROUTE_CODE_ALTERNATIVES = "PO|SL|IM|SC|PATCH|TOP\\.|INH|SUPP|O\\.D\\.|O\\.S\\.|O\\.U\\.|OD|OS|OU";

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

    static final Pattern DISPENSING_UNIT = Pattern.compile(COUNTED_UNIT, Pattern.CASE_INSENSITIVE);

    static final String DISPENSE_COUNT = "([0-9]++)\\h++" + COUNTED_UNIT;

    static final Pattern WRITTEN_DISPENSE_COUNT = Pattern.compile(
            "\\bdispensed?\\h++" + DISPENSE_COUNT + "(?=\\h++for\\h++[0-9]|\\h*+(?:[).;\\r\\n]|$"
                    + "|,\\h*+(?:no|[0-9]++)\\h++(?:repeats?|refills?)\\b))", Pattern.CASE_INSENSITIVE);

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

    private static final Pattern WORD = Pattern.compile("\\w++");

    static boolean isCountedForm(String word) {
        return word != null && COUNTED_FORMS.contains(lowerCase(word));
    }

    static String lowerCase(String text) {
        return text == null ? null : text.toLowerCase(Locale.ROOT);
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static boolean isWordCharacter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || isDigit(c) || c == '_';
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

    static int decimalEndAt(String text, int start) {
        if (start < 0 || start >= text.length()) {
            return -1;
        }
        int index = start;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }
        if (index < text.length() && text.charAt(index) == '.') {
            int dot = index;
            index++;
            int fracStart = index;
            while (index < text.length() && isDigit(text.charAt(index))) {
                index++;
            }
            if (index > fracStart) {
                return index;
            }
            return dot > start ? dot : -1;
        }
        return index > start ? index : -1;
    }

    static int skipWhitespaceForward(String text, int start) {
        int index = Math.max(0, start);
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    static int skipWhitespaceBackward(String text, int endExclusive) {
        int index = Math.min(endExclusive, text.length());
        while (index > 0 && Character.isWhitespace(text.charAt(index - 1))) {
            index--;
        }
        return index;
    }

    static boolean hasTokenBoundaryAt(String text, int index) {
        return index >= text.length() || Character.isWhitespace(text.charAt(index));
    }

    static boolean hasTokenBoundaryBefore(String text, int index) {
        return index <= 0 || Character.isWhitespace(text.charAt(index - 1));
    }

    static String wordAt(String text, int start, int limit) {
        int end = start;
        int stop = Math.min(limit, text.length());
        while (end < stop && Character.isLetter(text.charAt(end))) {
            end++;
        }
        if (end == start || (end < text.length() && Character.isLetterOrDigit(text.charAt(end)))) {
            return null;
        }
        return text.substring(start, end);
    }

    static String wordBefore(String text, int end) {
        int wordEnd = skipWhitespaceBackward(text, end);
        int start = wordEnd;
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) {
            start--;
        }
        return text.substring(start, wordEnd);
    }

    static int wordBeforeStart(String text, int end) {
        int wordEnd = skipWhitespaceBackward(text, end);
        int start = wordEnd;
        while (start > 0 && (Character.isLetter(text.charAt(start - 1))
                || text.charAt(start - 1) == '\'' || text.charAt(start - 1) == '\u2019')) {
            start--;
        }
        return start;
    }

    static List<String> wordsOf(String text) {
        List<String> words = new ArrayList<>();
        Matcher word = WORD.matcher(text);
        while (word.find()) {
            words.add(lowerCase(word.group()));
        }
        return words;
    }

    static String replaceRegionWithSpaces(String text, int start, int end) {
        return text.substring(0, start) + " ".repeat(end - start) + text.substring(end);
    }

    static String stripTrailingCommas(String segment) {
        int start = 0;
        int end = segment.length();
        while (start < end && segment.charAt(start) <= ' ') {
            start++;
        }
        while (end > start && (segment.charAt(end - 1) <= ' ' || segment.charAt(end - 1) == ',')) {
            end--;
        }
        return segment.substring(start, end);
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

    static boolean matchesAny(Pattern[] patterns, String text) {
        for (Pattern pattern : patterns) {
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
     * Rewrites the French alternative in {@code 1 ou 2 comprimes} as the English {@code or} it
     * means, so that the two letters are never read as the both-eyes abbreviation {@code OU} and the
     * two amounts are read as one dose range. The result has the same length as {@code text}, so
     * offsets into either string agree.
     *
     * <p>A lowercase {@code ou} between two amounts is always the alternative. Any other
     * capitalization ({@code 1 OU 2 TABS}) is rewritten only when {@code anyCapitalization} is set,
     * which the caller does when nothing else makes the direction ophthalmic, and only when the
     * second amount is not an administration count: {@code 1 OU 2 times daily} keeps its eye site.
     *
     * @param text              String directions, possibly {@code null}
     * @param anyCapitalization boolean {@code true} to rewrite {@code OU} and {@code Ou} as well
     * @return String {@code text} with every numeric alternative written as {@code or}
     */
    static String frenchAlternativesAsOr(String text, boolean anyCapitalization) {
        if (text == null) {
            return null;
        }
        Matcher ou = OU_BEFORE_AMOUNT.matcher(text);
        StringBuilder rewritten = null;
        while (ou.find()) {
            boolean lowercase = text.charAt(ou.start()) == 'o' && text.charAt(ou.start() + 1) == 'u';
            if (!endsWithAmount(text, ou.start(), lowercase)) {
                continue;
            }
            if (!lowercase && (!anyCapitalization
                    || ADMINISTRATION_COUNT_AHEAD.matcher(text).region(ou.end(), text.length()).lookingAt())) {
                continue;
            }
            if (rewritten == null) {
                rewritten = new StringBuilder(text);
            }
            rewritten.setCharAt(ou.start(), 'o');
            rewritten.setCharAt(ou.start() + 1, 'r');
        }
        return rewritten == null ? text : rewritten.toString();
    }

    /**
     * Returns {@code true} when the text before {@code end} (ignoring spaces) ends in an amount:
     * a number, a vulgar fraction, or a written number from zero to ten. Unless {@code anyDigit}
     * is set, a number that is the tail of a word such as {@code B12} is a name, not an amount.
     * A lowercase {@code ou} passes {@code anyDigit}, as any digit before it has always sufficed.
     */
    private static boolean endsWithAmount(String text, int end, boolean anyDigit) {
        int amountEnd = end;
        while (amountEnd > 0 && isHorizontalSpace(text.charAt(amountEnd - 1))) {
            amountEnd--;
        }
        if (amountEnd == 0) {
            return false;
        }
        char last = text.charAt(amountEnd - 1);
        if (last >= '\u00bc' && last <= '\u00be') {
            return true;
        }
        if (isDigit(last)) {
            if (anyDigit) {
                return true;
            }
            int start = amountEnd - 1;
            while (start > 0 && isDigit(text.charAt(start - 1))) {
                start--;
            }
            return start == 0 || !Character.isLetter(text.charAt(start - 1));
        }
        return WORD_NUMBERS.containsKey(lowerCase(wordBefore(text, amountEnd)));
    }

    private static boolean isHorizontalSpace(char c) {
        return c == ' ' || c == '\t' || c == '\u00a0';
    }

    static String normalizeFractions(String text) {
        String normalized = MIXED_HALF.matcher(text)
                .replaceAll(m -> convertWordToNumerical(m.group(1)) + " 1/2")
                .replace("\u00bd", " 1/2")
                .replace("\u00bc", " 1/4")
                .replace("\u00be", " 3/4");
        return WRITTEN_FRACTION.matcher(normalized)
                .replaceAll(m -> "half".equalsIgnoreCase(m.group(1)) ? "1/2" : "1/4");
    }
}
