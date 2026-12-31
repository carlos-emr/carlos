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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Splits written directions into {@link SigToken}s.
 *
 * <p>One pass over the characters finds words, digits and symbols. A few passes over the tokens then
 * settle everything that is a matter of spelling, each with one rule per method: abbreviations
 * ({@code b.i.d.}, {@code w/o}), French words, numbers in all their forms ({@link WrittenNumbers})
 * and names of two words ({@code blood pressure}). No regular expression is used, so the time taken
 * grows with the length of the text whatever it contains.
 *
 * @since 2026-12-22
 */
final class SigLexer {

    /** A letter, a slash and one or more letters that are one word. */
    private static final Map<String,
            String> SLASHED = Map.ofEntries(Map.entry("w/o", "without"), Map.entry("w/out", "without"),
            Map.entry("w/in", "within"), Map.entry("s/c", "sc"), Map.entry("s/l", "sl"), Map.entry("s/q", "sq"),
            Map.entry("d/c", "discontinue"), Map.entry("f/u", "follow"), Map.entry("b/c", "because"),
            Map.entry("n/v", "nausea"), Map.entry("h/a", "headache"), Map.entry("and/or", "or"));

    /** Abbreviations whose closing dot belongs to them and ends no sentence. */
    private static final Set<String> SHORT_WITH_DOT = Set.of("tab", "tabs", "cap", "caps", "supp",
            "max", "approx", "top");

    private static final Map<String, String> EYELIDS =
            Map.of("lid", "eyelid", "lids", "eyelids", "eyelid", "eyelid", "eyelids", "eyelids");
    /** Two words that name one thing; the first word leads to the second and the word both are read as. */
    private static final Map<String, Map<String, String>> PAIRS = Map.ofEntries(
            Map.entry("followed", Map.of("by", "then")),
            Map.entry("along", Map.of("with", "with")),
            Map.entry("together", Map.of("with", "with")),
            Map.entry("per", Map.of("os", "po", "vagina", "pv", "rectum", "pr")),
            Map.entry("international", Map.of("units", "iu", "unit", "iu")),
            Map.entry("heart", Map.of("rate", "heart rate")),
            Map.entry("blood", Map.of("pressure", "blood pressure", "glucose", "blood glucose", "sugar", "blood sugar",
                    "sugars", "blood sugar", "work", "blood work", "test", "blood test", "tests", "blood test")),
            Map.entry("o2", Map.of("sat", "o2 sat", "sats", "o2 sat")),
            Map.entry("table", Map.of("spoon", "tablespoon", "spoons", "tablespoons")),
            Map.entry("tea", Map.of("spoon", "teaspoon", "spoons", "teaspoons")),
            Map.entry("break", Map.of("fast", "breakfast")),
            Map.entry("bed", Map.of("time", "bedtime")),
            Map.entry("finger", Map.of("stick", "fingerstick", "sticks", "fingersticks", "prick", "fingerprick",
                    "pricks", "fingerpricks")),
            Map.entry("h", Map.of("pylori", "pylori")),
            Map.entry("pre", Map.of("filled", "prefilled")),
            Map.entry("auto", Map.of("injector", "autoinjector", "injectors", "autoinjectors")),
            Map.entry("every", Map.of("single", "every")),
            Map.entry("take", Map.of("off", "remove")),
            Map.entry("lower", EYELIDS), Map.entry("upper", EYELIDS),
            Map.entry("calendar", Map.of("day", "day", "days", "days", "month", "month", "months", "months")),
            Map.entry("each", Map.of("single", "each")),
            Map.entry("fleet", Map.of("enema", "enema", "enemas", "enemas")),
            Map.entry("c", Map.of("diff", "cdiff", "difficile", "cdiff")),
            Map.entry("hep", Map.of("a", "hepatitis", "b", "hepatitis", "c", "hepatitis")));

    /** After {@code at once} these say how often: the words mean that the tablets are taken together. */
    private static final String[] OFTEN = {"daily", "bid", "tid", "qid", "every", "each", "twice", "once", "od", "qhs",
        "qam", "qpm", "hs", "in", "at"};

    /** After one of these, {@code hr} is an hour; anywhere else it is the heart rate. */
    private static final Set<String> BEFORE_AN_HOUR = Set.of("every", "q", "per", "/", "a", "an", "each", "half", "-");

    /** Short day names in a list. An S alone could mean either weekend day. */
    private static final Map<String, String> DAY_LETTERS = Map.of("m", "mon", "t", "tue", "tu", "tue",
            "w", "wed", "th", "thu", "r", "thu", "f", "fri", "sa", "sat", "su", "sun");

    private static final Map<String, Integer> ROMAN = Map.of("i", 1, "ii", 2, "iii", 3);
    /** Words that make a Roman numeral before them a dose: {@code i BID}, {@code ii po q6h}. */
    private static final String[] AFTER_ROMAN = {"bid", "tid", "qid", "od", "qd", "daily", "qhs", "hs", "qam", "qpm",
            "q", "prn", "po", "pr", "sl"};
    /** Words that a Roman numeral belongs to: {@code type II}. */
    private static final String[] BEFORE_ROMAN = {"type", "phase", "class", "grade", "stage", "schedule", "part",
            "bipolar", "vitamin", "vit", "factor", "angiotensin", "level", "step"};

    /** Words that make {@code D/C} before them the discharge from hospital. */
    private static final String[] AFTER_DISCHARGE = {"home", "from", "rx", "meds", "instructions", "planning"};

    /** After {@code w} one of these says that the letter means "with". */
    private static final String[] FOOD = {"food", "meal", "meals", "water", "milk", "juice", "snack", "snacks", "vit",
        "vitamin", "vitamins", "iron"};

    /**
     * A dash after one of these words, or before one of the others, says nothing:
     * {@code once-daily}, {@code as-needed}.
     */
    private static final Set<String> BEFORE_A_DASH = Set.of("once", "twice", "thrice", "times",
            "every", "other", "alternate",
            "alternating", "each", "as", "a", "micro");
    private static final Set<String> AFTER_A_DASH = Set.of("times", "time", "other", "needed",
            "directed", "required", "a");

    /**
     * Words that open an instruction after a full stop. In capitals they do so after the dot of {@code b.i.d.} as well.
     */
    private static final Set<String> OPENS_A_SENTENCE = Set.of("if", "when", "unless", "do", "don't", "dont",
            "never", "avoid", "no",
            "not", "please", "hold", "skip", "omit");

    /** Letters of {@code upto}, which is read as two words. */
    private static final int UP_TO = 4;

    private SigLexer() {
    }

    /**
     * Splits directions into tokens.
     *
     * @param text String directions in the normal form of {@link SigText}, or {@code null}
     * @return SigTokens the tokens in written order
     */
    static SigTokens tokenize(String text) {
        return read(SigText.normalized(text == null ? "" : text));
    }

    static SigTokens read(SigText source) {
        SigTokens tokens = new SigTokens(source, false, scan(source.text())).join(SigLexer::abbreviation);
        List<String> words = new ArrayList<>();
        tokens.asList().forEach(token -> words.add(token.word()));
        if (FrenchWords.appearIn(words)) {
            tokens = tokens.inFrench().join(SigLexer::frenchWord);
        }
        return dayLetters(WrittenNumbers.read(tokens).join(SigLexer::dashedWord)
                .join(SigLexer::timesBeforeLength).join(SigLexer::namedPairOrMeasurement));
    }

    // ---- characters

    private static List<SigToken> scan(String text) {
        List<SigToken> read = new ArrayList<>();
        int previousEnd = -1;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (isBlank(c)) {
                i++;
                continue;
            }
            int end = endOfToken(text, i, read);
            read.add(token(text, i, end, i == previousEnd));
            i = end;
            previousEnd = end;
        }
        return read;
    }

    private static int endOfToken(String text, int start, List<SigToken> read) {
        char c = text.charAt(start);
        if (Character.isLetter(c)) {
            boolean afterNumber = !read.isEmpty() && read.getLast().isNumber() && read.getLast().end() == start;
            int end = endOfWord(text, start);
            return afterNumber ? endOfUnit(text, start, end) : end;
        }
        // "q.4h" is every 4 hours, never 0.4: the dot belongs to the q. So does the one in "No.3".
        SigToken last = read.isEmpty() ? null : read.getLast();
        boolean afterWord = c == '.' && last != null && last.is("q", "no") && last.end() == start;
        if (isDigit(c) || c == '.' && !afterWord && start + 1 < text.length() && isDigit(text.charAt(start + 1))) {
            return endOfDigits(text, start);
        }
        boolean comparison = c == '<' || c == '>';
        return comparison && start + 1 < text.length() && text.charAt(start + 1) == '=' ? start + 2 : start + 1;
    }

    private static int endOfDigits(String text, int start) {
        int i = start;
        while (i < text.length() && isDigit(text.charAt(i))) {
            i++;
        }
        if (i + 1 < text.length() && text.charAt(i) == '.' && isDigit(text.charAt(i + 1))) {
            i++;
            while (i < text.length() && isDigit(text.charAt(i))) {
                i++;
            }
        }
        return i;
    }

    /**
     * Letters with an inner apostrophe; digits belong to the word when it is a name, as in {@code B12} or {@code A1C}.
     */
    private static int endOfWord(String text, int start) {
        int end = endOfLetters(text, start);
        if (end - start == UP_TO && lower(text, start, end).equals("upto")) {
            return start + 2;
        }
        if (end < text.length() && isDigit(text.charAt(end))) {
            String letters = lower(text, start, end);
            if (letters.equals("q") ? !isSchedule(text, end) : !splitsBeforeDigits(letters)) {
                int i = end;
                while (i < text.length() && (isDigit(text.charAt(i)) || Character.isLetter(text.charAt(i)))) {
                    i++;
                }
                return i;
            }
            // "bidx10": the x belongs to the number.
            if (letters.length() > 1 && letters.endsWith("x") && !SigVocabulary.isKnown(letters)) {
                return end - 1;
            }
        }
        return end;
    }

    /**
     * {@code 500mgBID}, {@code 1tabdaily}, {@code 2xday}: a unit typed after a number, with the next word run into it.
     */
    private static int endOfUnit(String text, int start, int end) {
        String letters = lower(text, start, end);
        if (SigVocabulary.isKnown(letters)) {
            return end;
        }
        for (int split = letters.length() - 2; split > 0; split--) {
            String unit = letters.substring(0, split);
            boolean isUnit = unit.equals("x") || DoseUnit.of(unit) != null || SigVocabulary.DAYS_IN.containsKey(unit)
                    || SigVocabulary.HOUR_WORDS.contains(unit);
            if (isUnit && SigVocabulary.isKnown(letters.substring(split))) {
                return start + split;
            }
        }
        return end;
    }

    private static boolean splitsBeforeDigits(String letters) {
        return letters.equals("x") || SigVocabulary.isKnown(letters)
                || letters.endsWith("x") && SigVocabulary.isKnown(letters.substring(0, letters.length() - 1));
    }

    /**
     * Whether the digits after a {@code q} are a schedule, as in {@code q4h}, {@code q6times per day} or
     * {@code q4-6 hours}, not a name such as Q10.
     */
    private static boolean isSchedule(String text, int digits) {
        int i = digits;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (isDigit(c) || c == '-' || isBlank(c)
                    || c == '.' && i + 1 < text.length() && isDigit(text.charAt(i + 1))) {
                i++;
            } else if (Character.isLetter(c)) {
                int end = endOfLetters(text, i);
                if (!lower(text, i, end).equals("to")) {
                    break;
                }
                int after = end;
                while (after < text.length() && isBlank(text.charAt(after))) {
                    after++;
                }
                if (after >= text.length() || !isDigit(text.charAt(after))) {
                    break;
                }
                i = after;
            } else {
                break;
            }
        }
        String unit = i < text.length() && Character.isLetter(text.charAt(i))
                ? lower(text, i, endOfLetters(text, i)) : "";
        return SigVocabulary.HOUR_WORDS.contains(unit) || SigVocabulary.DAYS_IN.containsKey(unit)
                || SigVocabulary.SHORT_TIME_WORDS.contains(unit) || unit.equals("hrly") || unit.equals("hourly")
                || unit.equals("times");
    }

    private static int endOfLetters(String text, int start) {
        int i = start;
        while (i < text.length()) {
            char c = text.charAt(i);
            boolean innerApostrophe = (c == '\'' || c == '\u2019') && i > start && i + 1 < text.length()
                    && Character.isLetter(text.charAt(i + 1));
            if (!Character.isLetter(c) && !innerApostrophe) {
                break;
            }
            i++;
        }
        return i;
    }

    private static SigToken token(String text, int start, int end, boolean attached) {
        String written = text.substring(start, end);
        char c = written.charAt(0);
        if (Character.isLetter(c)) {
            return new SigToken(SigToken.Kind.WORD, written, lower(text, start, end), null, start, end, attached);
        }
        if (isDigit(c) || written.length() > 1 && c == '.') {
            String number = c == '.' ? "0" + written : written;
            return new SigToken(SigToken.Kind.NUMBER, written, number, ExactAmount.parse(number), start, end, attached);
        }
        ExactAmount fraction = WrittenNumbers.singleCharacterFraction(c);
        if (fraction != null) {
            return new SigToken(SigToken.Kind.NUMBER, written, written, fraction, start, end, attached);
        }
        return switch (c) {
            case '\n', '\r' -> new SigToken(SigToken.Kind.LINE_BREAK, written, "\n", null, start, end, attached);
            case '<', '>', '=' -> new SigToken(SigToken.Kind.COMPARISON, written, written, null, start, end, attached);
            case '\u2264' -> new SigToken(SigToken.Kind.COMPARISON, written, "<=", null, start, end, attached);
            case '\u2265' -> new SigToken(SigToken.Kind.COMPARISON, written, ">=", null, start, end, attached);
            case '\u00d7' -> new SigToken(SigToken.Kind.WORD, written, "x", null, start, end, attached);
            case '\u00f7' -> new SigToken(SigToken.Kind.WORD, written, "divided", null, start, end, attached);
            case '\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2212' ->
                    new SigToken(SigToken.Kind.PUNCTUATION, written, "-", null, start, end, attached);
            case '[', '{' -> new SigToken(SigToken.Kind.PUNCTUATION, written, "(", null, start, end, attached);
            case ']', '}' -> new SigToken(SigToken.Kind.PUNCTUATION, written, ")", null, start, end, attached);
            case '\\', '\u2044', '\u2215', '\uff0f' ->
                    new SigToken(SigToken.Kind.PUNCTUATION, written, "/", null, start, end, attached);
            default -> new SigToken(SigToken.Kind.PUNCTUATION, written, written, null, start, end, attached);
        };
    }

    /** Spaces of every width, and characters that print nothing. */
    private static boolean isBlank(char c) {
        return c != '\n' && c != '\r'
                && (Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u200b' || c == '\ufeff');
    }

    /** Only joined "(all) at once" starts with a separate word. A schedule can start with "once" or "once-". */
    static boolean isAtOnce(SigToken token) {
        if (!token.is("once")) {
            return false;
        }
        String text = token.text();
        for (int i = 0; i < text.length(); i++) {
            if (isBlank(text.charAt(i))) {
                String first = text.substring(0, i);
                return SigText.sameAscii(first, "at") || SigText.sameAscii(first, "all");
            }
        }
        return false;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static String lower(String text, int start, int end) {
        return SigText.lowerLetters(text.substring(start, end)).replace('\u2019', '\'');
    }

    // ---- abbreviations

    private static SigTokens.Joined abbreviation(SigTokens tokens, int i) {
        SigToken token = tokens.at(i);
        if (token.is("+") && tokens.is(i + 1, "/") && tokens.is(i + 2, "-")) {
            // "+/- food": with or without.
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, "with", null);
        }
        if (token.kind() != SigToken.Kind.WORD) {
            return null;
        }
        SigTokens.Joined joined = token.word().length() == 1 ? dottedLetters(tokens, i) : null;
        joined = joined == null ? slashed(tokens, i) : joined;
        joined = joined == null ? optionalPlural(tokens, i) : joined;
        if (joined == null && SHORT_WITH_DOT.contains(token.word()) && isAttachedDot(tokens, i + 1)
                && !tokens.at(i + 2).attached() && !opensStep(tokens, i + 2)
                && !opensInstructionAfterUnit(tokens, i)) {
            joined = tokens.joined(i, i + 1, SigToken.Kind.WORD, token.word(), null);
        }
        if (joined == null && token.is("h") && isAttachedDot(tokens, i + 1) && tokens.isNumber(i - 1)
                && tokens.is(i - 2, ".") && tokens.is(i - 3, "q")) {
            // The closing dot of "q.4h." ends no sentence.
            joined = tokens.joined(i, i + 1, SigToken.Kind.WORD, "h", null);
        }
        if (joined == null && token.is("x") && tokens.is(i + 1, "-") && tokens.is(i + 2, "ray", "rays")) {
            joined = tokens.joined(i, i + 2, SigToken.Kind.WORD, "x-ray", null);
        }
        return joined;
    }

    /** {@code b.i.d.}, {@code p.o}, {@code q.am}: letters with a dot between each; a closing dot belongs to them. */
    private static SigTokens.Joined dottedLetters(SigTokens tokens, int i) {
        StringBuilder letters = new StringBuilder(tokens.at(i).word());
        int last = i;
        while (isAttachedDot(tokens, last + 1) && tokens.at(last + 2).attached()
                && tokens.at(last + 2).kind() == SigToken.Kind.WORD
                && (tokens.at(last + 2).word().length() == 1 || tokens.is(last + 2, "am", "pm"))) {
            letters.append(tokens.at(last + 2).word());
            last += 2;
        }
        if (last == i) {
            boolean interval = tokens.is(i, "q") && isAttachedDot(tokens, i + 1) && tokens.isNumber(i + 2);
            return interval ? tokens.joined(i, i + 1, SigToken.Kind.WORD, "q", null) : null;
        }
        if (isAttachedDot(tokens, last + 1) && !opensSentence(tokens, last + 2)) {
            last++;
        }
        return tokens.joined(i, last, SigToken.Kind.WORD, letters.toString(), null);
    }

    /** {@code b.i.d. Check BP weekly}: advice starts a new sentence, so the dot is a full stop as well. */
    private static boolean opensSentence(SigTokens tokens, int i) {
        String typed = tokens.at(i).text();
        boolean capital = typed.length() > 1 && Character.isUpperCase(typed.charAt(0))
                && Character.isLowerCase(typed.charAt(1));
        boolean advice = tokens.in(i, SigVocabulary.ADVICE) && !tokens.in(i, SigVocabulary.METHODS);
        return tokens.isWord(i) && !tokens.at(i).attached() && (advice || capital && tokens.in(i, OPENS_A_SENTENCE));
    }

    /** Keep the full stop between a count and the next instruction, as in {@code Disp 7 tabs. Take with food}. */
    private static boolean opensInstructionAfterUnit(SigTokens tokens, int unit) {
        int next = unit + 2;
        return tokens.is(unit, "tab", "tabs", "cap", "caps", "supp")
                && (opensSentence(tokens, next) || tokens.is(next, "take", "drink", "for"));
    }

    /** {@code 2 tabs. Day 2}, {@code 1 tab. Week 2}: here the dot after the unit ends a sentence. */
    private static boolean opensStep(SigTokens tokens, int i) {
        return tokens.is(i, "day", "days", "week", "weeks") && Character.isUpperCase(tokens.at(i).text().charAt(0))
                && tokens.isNumber(i + 1);
    }

    /** {@code w/o}, {@code s/c}, {@code w/ food}. */
    private static SigTokens.Joined slashed(SigTokens tokens, int i) {
        if (tokens.is(i, "w") && tokens.is(i + 1, FOOD)) {
            return tokens.joined(i, i, SigToken.Kind.WORD, "with", null);          // "2 tabs od w food"
        }
        if (!tokens.is(i + 1, "/") || !tokens.at(i + 1).attached()) {
            return null;
        }
        String together = tokens.at(i).word() + "/" + tokens.at(i + 2).word();
        String word = tokens.at(i + 2).attached() ? SLASHED.get(together) : null;
        if (together.equals("d/c") && tokens.is(i + 3, AFTER_DISCHARGE)) {
            word = "discharge";                                                    // "D/C home on 1 tab BID"
        }
        if (word != null) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, word, null);
        }
        // After a number the letter is weeks, as in "2 w/5 d", and between day letters it is Wednesday.
        boolean day = tokens.is(i - 1, "/") || dayLetter(tokens, i + 2) != null || tokens.is(i + 2, "s");
        boolean apart = tokens.isNumber(i + 2) && !tokens.at(i + 2).attached();    // "w/ 3 refills"
        return tokens.is(i, "w") && !tokens.isNumber(i - 1) && !day && (tokens.at(i + 2).isWord() || apart)
                ? tokens.joined(i, i + 1, SigToken.Kind.WORD, "with", null) : null;
    }

    /**
     * {@code tablet(s)}, {@code eye(s)}: the word, marked as possibly more than one;
     * {@code 90 days' supply}: without its mark.
     */
    private static SigTokens.Joined optionalPlural(SigTokens tokens, int i) {
        if (tokens.is(i + 1, "'") && tokens.at(i + 1).attached()
                && SigVocabulary.DAYS_IN.containsKey(tokens.at(i).word())) {
            return tokens.joined(i, i + 1, SigToken.Kind.WORD, tokens.at(i).word(), null);
        }
        boolean optional = tokens.is(i + 1, "(") && tokens.is(i + 2, "s", "es") && tokens.is(i + 3, ")");
        return optional
                ? tokens.joined(i, i + 3, SigToken.Kind.WORD, tokens.at(i).word(), null) : null;
    }

    /** {@code BID times 7 days}, {@code times 3 doses}: the sign before a length, not a count of times. */
    private static SigTokens.Joined timesBeforeLength(SigTokens tokens, int i) {
        boolean counted = tokens.isNumber(i + 1) || tokens.at(i + 1).kind() == SigToken.Kind.RATIO;
        if (!tokens.is(i, "times") || !counted || tokens.isNumber(i - 1)) {
            return null;
        }
        boolean fraction = tokens.at(i + 1).word().indexOf('/', 1) >= 0;           // "times 7/7"
        int unit = tokens.is(i + 2, "-", "to") && tokens.isNumber(i + 3) ? i + 4 : i + 2;
        unit = tokens.is(unit, "-") ? unit + 1 : unit;
        boolean length = fraction || SigVocabulary.DAYS_IN.containsKey(tokens.at(unit).word())
                || tokens.in(unit, SigVocabulary.HOUR_WORDS) || tokens.is(unit, "dose", "doses");
        return length ? tokens.joined(i, i, SigToken.Kind.WORD, "x", null) : null;
    }

    private static boolean isAttachedDot(SigTokens tokens, int i) {
        return tokens.is(i, ".") && tokens.at(i).attached();
    }

    /**
     * {@code once-daily}, {@code every-other-day}, {@code 3-times-daily}, {@code q-6-h}, {@code 2-tabs}: the dash
     * stands for a space. A dash between two schedules, two days or two numbers is a range and stays.
     */
    private static SigTokens.Joined dashedWord(SigTokens tokens, int i) {
        SigToken left = tokens.at(i);
        SigToken right = tokens.at(i + 2);
        if (!tokens.is(i + 1, "-") || !tokens.at(i + 1).attached() || !right.attached() || !left.isWord()
                && !left.isNumber()) {
            return null;
        }
        if (left.is("pre") && right.is("filled")) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, "prefilled", null);
        }
        if (left.is("auto") && right.is("injector", "injectors")) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, left.word() + right.word(), null);
        }
        if (left.is("bi") && right.is("weekly")) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, "biweekly", null);
        }
        // "every-6-hours", "q-6-h"; in "q-6h" a number may be missing before the dash
        boolean interval = right.isNumber() && (left.is("every", "x") || left.is("q") && tokens.is(i + 3, "-"));
        boolean words = right.isWord() && !right.is("once", "twice", "thrice")
                && (BEFORE_A_DASH.contains(left.word()) || AFTER_A_DASH.contains(right.word()));
        boolean unit = left.isNumber() && right.isWord() && DoseUnit.of(right.word()) != null;
        // "COVID-19", "HSV-1"
        boolean name = left.isWord() && !SigVocabulary.hasMeaning(left.word()) && right.wholeValue() > 0
                && left.word().chars().allMatch(Character::isLetter)               // not "D1-21"
                && DoseUnit.of(tokens.at(i + 3).word()) == null
                && !(tokens.is(i + 3, "-", "/") && tokens.at(i + 3).attached());
        if (name) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, left.word() + "-" + right.word(), null);
        }
        return interval || words || unit
                ? tokens.joined(i, i + 1, left.kind(), left.word(), left.value()) : null;
    }

    // ---- words of two languages and names of two words

    private static SigTokens.Joined frenchWord(SigTokens tokens, int i) {
        SigToken token = tokens.at(i);
        int everyOther = FrenchWords.everyOtherDay(tokens, i);
        if (everyOther > i) {
            return tokens.joined(i, everyOther - 1, SigToken.Kind.WORD, "qod", null);
        }
        if (token.kind() != SigToken.Kind.WORD) {
            return null;
        }
        int phrase = FrenchWords.asNeeded(tokens, i);
        if (phrase > i) {
            return tokens.joined(i, phrase - 1, SigToken.Kind.WORD, "prn", null);
        }
        int spoon = FrenchWords.spoon(tokens, i);
        if (spoon > i) {
            return tokens.joined(i, spoon - 1, SigToken.Kind.WORD,
                    tokens.is(spoon - 1, "soupe", "table") ? "tablespoon" : "teaspoon", null);
        }
        int number = FrenchWords.number(tokens, i);
        if (number > i) {
            int value = FrenchWords.valueOf(tokens, i, number);
            return value > 0 ? tokens.joined(i, number - 1, SigToken.Kind.NUMBER, Integer.toString(value),
                    ExactAmount.of(value)) : tokens.joined(i, number - 1, SigToken.Kind.UNREADABLE_NUMBER, "", null);
        }
        String english = FrenchWords.toEnglish(tokens, i);
        return english.equals(token.word()) ? null
                : tokens.joined(i, i, SigToken.Kind.WORD, english, null);
    }

    private static SigTokens.Joined namedPairOrMeasurement(SigTokens tokens, int i) {
        SigToken token = tokens.at(i);
        if (token.kind() != SigToken.Kind.WORD) {
            return null;
        }
        if (token.is("rub") && tokens.is(i + 1, "well") && tokens.is(i + 2, "in")) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, "rub well in", null);
        }
        boolean equal = token.is("equal", "equivalent") && tokens.is(i + 1, "to");
        if (equal || token.is("ie", "equals")) {                                   // "2 tabs (i.e. 500 mg)"
            int last = equal || tokens.is(i + 1, ",") ? i + 1 : i;
            return tokens.joined(i, last, SigToken.Kind.COMPARISON, "=", null);
        }
        if (token.is("in") && tokens.is(i + 1, "case") && tokens.is(i + 2, "of")) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, "if", null);        // "in case of pain"
        }
        if (token.is("in") && tokens.is(i + 1, "addition") && tokens.is(i + 2, "to")) {
            return tokens.joined(i, i + 2, SigToken.Kind.WORD, "with", null);
        }
        int total = beforeTotal(tokens, i);
        if (total > i) {
            return tokens.joined(i, total - 1, SigToken.Kind.WORD, "total", null);
        }
        int once = token.is("all") ? i + 1 : i;
        if (tokens.is(once, "at") && tokens.is(once + 1, "once")) {                // "2 tabs at once po BID"
            boolean often = tokens.is(tokens.skip(once + 2, "po", "by", "mouth"), OFTEN);
            return tokens.joined(i, once + 1, SigToken.Kind.WORD, often ? "together" : "once", null);
        }
        String pair = PAIRS.getOrDefault(token.word(), Map.of()).get(tokens.at(i + 1).word());
        if (pair != null) {
            return tokens.joined(i, i + 1, kindOf(pair), pair, null);
        }
        int salt = afterCheckedSalt(tokens, i);
        if (salt > i) {
            return tokens.joined(i, salt - 1, SigToken.Kind.MEASUREMENT, token.word(), null);
        }
        boolean tin = token.is("can") && tokens.isNumber(i - 1) && !tokens.in(i + 1, SigVocabulary.METHODS)
                && !tokens.in(i + 1, SigVocabulary.CHANGES) && !tokens.in(i + 1, SigVocabulary.ADVICE)
                && !tokens.is(i + 1, "be", "also", "have", "not", "start", "begin", "add", "go", "resume");
        if (tin) {
            return tokens.joined(i, i, SigToken.Kind.WORD, "cans", null);          // "1 can TID", not "day 1 can take"
        }
        if (token.is("hr")) {
            boolean hour = tokens.isNumber(i - 1) || tokens.in(i - 1, BEFORE_AN_HOUR);
            return hour ? null : tokens.joined(i, i, SigToken.Kind.MEASUREMENT, "heart rate", null);
        }
        Integer roman = ROMAN.get(token.word());
        DoseUnit.Written unit = roman == null ? null : DoseUnit.of(tokens.at(i + 1).word());
        unit = roman != null && unit == null && !tokens.isNumber(i - 2) ? DoseUnit.of(tokens.at(i - 1).word()) : unit;
        boolean dose = roman != null && tokens.is(i + 1, AFTER_ROMAN) && !tokens.isNumber(i - 1)
                && !tokens.is(i - 1, BEFORE_ROMAN);
        if (dose || unit != null && unit.unit().isCounted()) {                     // "ii BID", "ii tabs", "tabs ii"
            return tokens.joined(i, i, SigToken.Kind.NUMBER, roman.toString(), ExactAmount.of(roman));
        }
        return kindOf(token.word()) == SigToken.Kind.MEASUREMENT
                ? tokens.joined(i, i, SigToken.Kind.MEASUREMENT, token.word(), null) : null;
    }

    /** The position after {@code to equal}, {@code for a total of} or {@code making} before an amount of drug. */
    private static int beforeTotal(SigTokens tokens, int i) {
        int words = tokens.is(i, "to") && tokens.is(i + 1, "equal", "make", "total")
                || tokens.is(i, "which") && tokens.is(i + 1, "is", "=", "makes") ? i + 2
                : tokens.is(i, "for", "making", "totalling", "totaling", "equalling", "equaling") ? i + 1 : i;
        int next = words == i ? i : tokens.skip(words, "a", "total", "daily", "dose", "of");
        DoseUnit.Written unit = tokens.isNumber(next) ? DoseUnit.of(tokens.at(next + 1).word()) : null;
        boolean said = !tokens.is(i, "for") || next > words || tokens.is(next + 2, "total", "altogether");
        return said && unit != null && unit.unit().isStrength() ? next : i;
    }

    /** {@code K+ at 1 week}, {@code sodium on day 7}, {@code potassium level}: a salt in the blood, not one to take. */
    private static int afterCheckedSalt(SigTokens tokens, int i) {
        int next = tokens.is(i, "k", "na") && tokens.is(i + 1, "+") ? i + 2
                : tokens.is(i, "potassium", "sodium", "magnesium", "calcium") ? i + 1 : tokens.size();
        boolean moment = tokens.is(next, "at", "in", "after") && tokens.isNumber(next + 1)
                && SigVocabulary.DAYS_IN.containsKey(tokens.at(next + 2).word())
                || tokens.is(next, "on") && tokens.is(next + 1, "day") && tokens.isNumber(next + 2);
        return moment || tokens.is(next, "level", "levels") ? next : i;
    }

    private static SigToken.Kind kindOf(String word) {
        return SigVocabulary.MEASUREMENTS.contains(word) ? SigToken.Kind.MEASUREMENT : SigToken.Kind.WORD;
    }

    /** {@code M/W/F}, {@code M, W, F}, {@code T,Th}, {@code M W F}, {@code M W Fri}: day letters in a row are days. */
    private static SigTokens dayLetters(SigTokens tokens) {
        List<SigToken> read = new ArrayList<>(tokens.asList());
        int i = 0;
        while (i < tokens.size()) {
            List<Integer> letters = new ArrayList<>();
            int next = i;
            boolean afterDay = tokens.is(i - 1, ",", "/", "&", "and")
                    && SigVocabulary.WEEKDAYS.containsKey(tokens.at(i - 2).word());
            while (dayLetter(tokens, next) != null && !ambiguousShorthand(tokens, next, letters.isEmpty())) {
                letters.add(next);
                next = tokens.is(next + 1, ",", "/", "-", "&", "and", "to") ? next + 2 : next + 1;
            }
            boolean named = afterDay || SigVocabulary.WEEKDAYS.containsKey(tokens.at(next).word());
            boolean list = named || letters.size() >= 2;
            // "M-F" and "M-Th" are ranges. "M-W" and "T-Th" may mean two days or three.
            boolean unsure = letters.size() == 2 && !named && tokens.is(i + 1, "-")
                    && (!tokens.is(i, "m") || tokens.is(i + 2, "m", "w"));
            if (list && !unsure) {
                for (int at : letters) {
                    read.set(at, tokens.joined(at, at, SigToken.Kind.WORD, dayLetter(tokens, at), null).token());
                }
            }
            i = letters.isEmpty() ? i + 1 : letters.getLast() + 1;
        }
        return tokens.with(read);
    }

    /** "w/f", "w/m" and "r/f" can mean with food, with meals or refill even after a list of days. */
    private static boolean ambiguousShorthand(SigTokens tokens, int i, boolean first) {
        return tokens.is(i, "w", "r") && !tokens.is(i - 1, "/", "on", "every", "each")
                && (tokens.is(i + 1, "/") || first && dayLetter(tokens, i + 1) != null);
    }

    /** End of an unresolved day qualifier, or the same position if none is present. */
    static int afterUnresolvedDay(SigTokens tokens, int i) {
        // Compact lists can qualify a daily rate. TTS can also be part of a patch name.
        if (tokens.is(i, "qmwf", "tuthsa", "tuthsat") || tokens.is(i, "tts")
                && (tokens.is(i - 1, "on", "only") || tokens.is(i + 1, "only"))) {
            return i + 1;
        }
        if (dayLetter(tokens, i) == null && !tokens.is(i, "s")) {
            return i;
        }
        if (tokens.is(i + 1, "-", "/", "and", ",") && (dayLetter(tokens, i + 2) != null || tokens.is(i + 2, "s"))) {
            return i + 3;
        }
        if (dayLetter(tokens, i + 1) != null) {
            return i + 2;
        }
        boolean inList = tokens.is(i - 1, ",", "and") && SigVocabulary.WEEKDAYS.containsKey(tokens.at(i - 2).word());
        return inList || tokens.is(i - 1, "on", "each", "every", "only") || tokens.is(i + 1, "only") ? i + 1 : i;
    }

    private static String dayLetter(SigTokens tokens, int at) {
        SigToken token = tokens.at(at);
        String day = DAY_LETTERS.get(token.word());
        if (day == null) {
            return null;
        }
        // Preserve the tablet or duration unit before a list, e.g. "1 t Mon, Wed", "x 1 w, Fridays".
        if (tokens.isNumber(at - 1) && (token.attached() || token.is("t")
                || token.is("m", "w") && tokens.is(at - 2, "for", "x"))) {
            return null;
        }
        if (token.is("r") && tokens.is(at + 1, "eye", "eyes", "ear", "ears", "nostril", "nostrils",
                "nare", "nares")) {
            return null;                                                           // "1W, R EYE", "1M, R EAR"
        }
        return day;
    }
}
