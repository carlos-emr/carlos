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

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Single-pass, strictly linear {@code O(n)} lexical scanner for free-text prescription directions.
 *
 * <p>Resolves lexical ambiguities once at scan time while preserving exact source offsets:
 * <ul>
 *   <li>Mixed numbers ({@code 1 1/2}, {@code 1 and 1/2}, {@code one and a half}, {@code 2½}) emit
 *       a single {@link SigToken.Kind#MIXED_NUMBER} with improper-fraction normalization.</li>
 *   <li>{@code per os} emits {@link SigToken.Kind#ROUTE_CODE} ({@code PO}) rather than an
 *       ophthalmic {@code OS} site.</li>
 *   <li>{@code ou}, {@code os}, {@code o.u.} and {@code o.s.} are decided here and nowhere else,
 *       against the {@link LexContext} of the direction: the French {@code 1 ou 2} emits
 *       {@link SigToken.Kind#CONNECTOR} ({@code or}), an eye site emits {@link SigToken.Kind#EYE_SITE},
 *       and anything else a plain {@link SigToken.Kind#WORD} (see {@link #tokenize(String, LexContext)}).</li>
 *   <li>{@code 4 hr} emits {@link SigToken.Kind#TIME_UNIT}, whereas {@code HR} without a preceding
 *       number emits {@link SigToken.Kind#MEASUREMENT}.</li>
 *   <li>Dotted clinical abbreviations ({@code p.o.}, {@code b.i.d.}, {@code o.u.}, {@code tab.})
 *       consume their own dots so downstream clause splitting never splits inside them.</li>
 * </ul>
 *
 * @since 2026-12-15
 */
public final class SigLexer {

    /** Shared stateless default lexer instance. */
    public static final SigLexer DEFAULT = new SigLexer();

    // The word lists the lexer classifies a word by are SigVocabulary's (FREQUENCY_WORDS, ROUTE_CODES,
    // EYE_SITE_CODES, TIME_UNITS, MEASUREMENT_WORDS, DOSE_UNITS, METHOD_VERBS, CONNECTORS,
    // DOTTED_DOSE_ABBREVS, WORD_NUMBERS), each declared once there.

    private static final Map<String, DottedAbbrev> DOTTED_ABBREVS = Map.ofEntries(
            Map.entry("p.o.", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "PO")),
            Map.entry("p.o", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "PO")),
            Map.entry("s.l.", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "SL")),
            Map.entry("s.l", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "SL")),
            Map.entry("i.m.", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "IM")),
            Map.entry("i.m", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "IM")),
            Map.entry("s.c.", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "SC")),
            Map.entry("s.c", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "SC")),
            Map.entry("top.", new DottedAbbrev(SigToken.Kind.ROUTE_CODE, "TOP.")),
            Map.entry("b.i.d.", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "BID")),
            Map.entry("b.i.d", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "BID")),
            Map.entry("t.i.d.", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "TID")),
            Map.entry("t.i.d", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "TID")),
            Map.entry("q.i.d.", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "QID")),
            Map.entry("q.i.d", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "QID")),
            Map.entry("o.d.", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "OD")),
            Map.entry("o.d", new DottedAbbrev(SigToken.Kind.FREQUENCY_CODE, "OD")),
            Map.entry("o.s.", new DottedAbbrev(SigToken.Kind.EYE_SITE, "OS")),
            Map.entry("o.s", new DottedAbbrev(SigToken.Kind.EYE_SITE, "OS")),
            Map.entry("o.u.", new DottedAbbrev(SigToken.Kind.EYE_SITE, "OU")),
            Map.entry("o.u", new DottedAbbrev(SigToken.Kind.EYE_SITE, "OU")),
            Map.entry("p.r.n.", new DottedAbbrev(SigToken.Kind.WORD, "prn")),
            Map.entry("p.r.n", new DottedAbbrev(SigToken.Kind.WORD, "prn")),
            Map.entry("a.m.", new DottedAbbrev(SigToken.Kind.WORD, "am")),
            Map.entry("p.m.", new DottedAbbrev(SigToken.Kind.WORD, "pm")));

    private record DottedAbbrev(SigToken.Kind kind, String normalized) {}

    /** Length of the longest spelling in {@link #DOTTED_ABBREVS} ({@code b.i.d.}); bounds the abbreviation probe. */
    private static final int LONGEST_DOTTED_ABBREV =
            DOTTED_ABBREVS.keySet().stream().mapToInt(String::length).max().orElse(0);

    /**
     * Tokenizes {@code input} with no product and no eye wording ({@link LexContext#NONE}).
     *
     * @param input String raw prescription directions, possibly {@code null}
     * @return List&lt;SigToken&gt; immutable list of typed tokens with source spans
     */
    public List<SigToken> tokenize(String input) {
        return tokenize(input, LexContext.NONE);
    }

    /**
     * Tokenizes {@code input} in a single left-to-right pass.
     *
     * <p>{@code ou}, {@code os}, {@code o.u.} and {@code o.s.}, in any case, are read by one rule:
     * <ol>
     *   <li>The undotted letters {@code ou} between two amounts are {@link SigToken.Kind#CONNECTOR},
     *       normalised {@code or} (the French alternative {@code 1 ou 2 comprimes}): always when they
     *       are lower case; in any other case only when {@code input} is not ophthalmic
     *       ({@link LexContext#ophthalmic()}: no eye product, no eye wording in the text being read)
     *       and the second amount does not count administrations ({@code 1 OU 2 times daily} keeps
     *       its site). {@code os}, {@code o.s.} and {@code o.u.} are never a connector.</li>
     *   <li>Otherwise {@link SigToken.Kind#EYE_SITE} when the direction has eye evidence
     *       ({@link LexContext#eyeEvidence()}: an eye product, or eye wording anywhere in the
     *       direction), or when the drug form is blank and the spelling is dotted or not all lower
     *       case.</li>
     *   <li>Otherwise {@link SigToken.Kind#WORD}.</li>
     * </ol>
     * The two rules ask different evidence on purpose, as the base parser did: eye wording in a
     * supply note ({@code Dispense 30 drops. Take 1 OU 2 tabs}) makes a spelling a site, not a word,
     * but does not keep a capital {@code OU} between two amounts from being "or".
     * On a blank form, an eye site that rule 2 read ({@code OS}, {@code Ou}, {@code o.u.}), or an
     * {@code ou} that is not all lower case read as {@code or}, says the abbreviations of the text
     * are not plain words: every spelling that rule 3 read as a word is then an eye site, so on a
     * blank form only a text whose every spelling is lower-case {@code ou} or {@code os} reads them
     * as words.
     * So wherever an eye rule runs, each of these spellings is an eye site or the French
     * {@code or}, never a word.
     *
     * @param input   String raw prescription directions, possibly {@code null}
     * @param context LexContext what is known of the direction and its product
     * @return List&lt;SigToken&gt; immutable list of typed tokens with source spans
     * @throws NullPointerException when {@code context} is {@code null}
     */
    public List<SigToken> tokenize(String input, LexContext context) {
        Objects.requireNonNull(context, "context");
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        List<SigToken> tokens = new ArrayList<>();
        int length = input.length();
        int i = 0;
        while (i < length) {
            char ch = input.charAt(i);
            if (ch == '\r' || ch == '\n') {
                int end = (ch == '\r' && i + 1 < length && input.charAt(i + 1) == '\n') ? i + 2 : i + 1;
                tokens.add(new SigToken(SigToken.Kind.PUNCTUATION, input.substring(i, end), "\n", i, end));
                i = end;
            } else if (Character.isWhitespace(ch)) {
                i++;
            } else if (isVulgarFraction(ch)) {
                tokens.add(new SigToken(SigToken.Kind.FRACTION, String.valueOf(ch), vulgarFractionValue(ch), i, i + 1));
                i++;
            } else if (ch == '\u00d7') {
                tokens.add(new SigToken(SigToken.Kind.CONNECTOR, "\u00d7", "x", i, i + 1));
                i++;
            } else if (isComparisonStart(ch)) {
                i = scanComparison(input, i, tokens);
            } else if (isDigit(ch) || (ch == '.' && i + 1 < length && isDigit(input.charAt(i + 1)))) {
                i = scanNumber(input, i, tokens);
            } else if (isWordStart(ch)) {
                i = scanWord(input, i, tokens, context);
            } else {
                String sym = normalizePunctuation(ch);
                tokens.add(new SigToken(SigToken.Kind.PUNCTUATION, String.valueOf(ch), sym, i, i + 1));
                i++;
            }
        }
        if (context.blankForm() && !context.eyeEvidence()) {
            readWordsAsSitesBesideASite(tokens, context.siteSpelling());
        }
        return List.copyOf(tokens);
    }

    /**
     * On a blank form an eye site ({@code OS}, {@code Ou}, {@code o.s.}) or a capital French or
     * ({@code 1 OU 2 sprays}) says the abbreviations of the text are not plain words, so one the
     * lexer read as a word before or after it is an eye site ({@code 1 OS BID x 7 days ou as directed}).
     */
    private static void readWordsAsSitesBesideASite(List<SigToken> tokens, boolean siteSpelling) {
        boolean site = siteSpelling;
        for (SigToken token : tokens) {
            if (token.kind() == SigToken.Kind.EYE_SITE || isCapitalOr(token)) {
                site = true;
                break;
            }
        }
        if (!site) {
            return;
        }
        for (int i = 0; i < tokens.size(); i++) {
            SigToken token = tokens.get(i);
            if (token.kind() == SigToken.Kind.WORD && isEyeAbbreviationSpelling(token.lower())) {
                tokens.set(i, new SigToken(SigToken.Kind.EYE_SITE, token.text(),
                        eyeSiteOf(token.lower()), token.start(), token.end()));
            }
        }
    }

    /** Whether {@code token} is a French "or" written {@code OU}, {@code Ou} or {@code oU}. */
    private static boolean isCapitalOr(SigToken token) {
        return token.kind() == SigToken.Kind.CONNECTOR && "or".equals(token.normalized())
                && token.length() == 2 && token.text().equalsIgnoreCase("ou") && !"ou".equals(token.text());
    }

    /** Whether {@code lower} is {@code ou}, {@code os}, or one of their dotted spellings. */
    private static boolean isEyeAbbreviationSpelling(String lower) {
        return EYE_SITE_CODES.contains(lower)
                || (DOTTED_ABBREVS.containsKey(lower) && DOTTED_ABBREVS.get(lower).kind() == SigToken.Kind.EYE_SITE);
    }

    /** The normalised site, {@code OU} or {@code OS}, of an eye abbreviation spelling. */
    private static String eyeSiteOf(String lower) {
        return lower.indexOf('u') >= 0 ? "OU" : "OS";
    }

    private int scanComparison(String input, int start, List<SigToken> tokens) {
        char ch = input.charAt(start);
        int end = start + 1;
        if ((ch == '<' || ch == '>') && end < input.length() && input.charAt(end) == '=') {
            end++;
        }
        String raw = input.substring(start, end);
        String norm = switch (raw) {
            case "\u2264" -> "<=";
            case "\u2265" -> ">=";
            default -> raw;
        };
        tokens.add(new SigToken(SigToken.Kind.COMPARISON, raw, norm, start, end));
        return end;
    }

    private int scanNumber(String input, int start, List<SigToken> tokens) {
        int length = input.length();
        int i = start;
        boolean hasDot = false;
        while (i < length && isDigit(input.charAt(i))) {
            i++;
        }
        if (i < length && input.charAt(i) == '.' && i + 1 < length && isDigit(input.charAt(i + 1))) {
            hasDot = true;
            i++;
            while (i < length && isDigit(input.charAt(i))) {
                i++;
            }
        }
        // Check for fraction literal (e.g. 1/2, 3/7, 140/90)
        if (!hasDot && i + 1 < length && input.charAt(i) == '/' && isDigit(input.charAt(i + 1))) {
            int denStart = i + 1;
            int denEnd = denStart;
            while (denEnd < length && isDigit(input.charAt(denEnd))) {
                denEnd++;
            }
            String frac = input.substring(start, denEnd);
            tokens.add(new SigToken(SigToken.Kind.FRACTION, frac, frac, start, denEnd));
            return denEnd;
        }
        String numText = input.substring(start, i);
        // Check for mixed number immediately following an integer (1½, 1 1/2, 1 and 1/2, 1 and a half)
        if (!hasDot && i > start) {
            int mixedEnd = tryScanMixedFraction(input, start, numText, i, tokens);
            if (mixedEnd > i) {
                return mixedEnd;
            }
        }
        String norm = numText.startsWith(".") ? "0" + numText : numText;
        tokens.add(new SigToken(SigToken.Kind.NUMBER, numText, norm, start, i));
        return i;
    }

    private int tryScanMixedFraction(String input, int start, String wholeDigits, int afterWhole, List<SigToken> tokens) {
        int length = input.length();
        // Attached vulgar fraction: 1½, 2¼
        if (afterWhole < length && isVulgarFraction(input.charAt(afterWhole))) {
            String frac = vulgarFractionValue(input.charAt(afterWhole));
            String improper = combineMixed(wholeDigits, frac);
            if (improper != null) {
                int end = afterWhole + 1;
                tokens.add(new SigToken(SigToken.Kind.MIXED_NUMBER, input.substring(start, end), improper, start, end));
                return end;
            }
        }
        int pos = skipHorizontalSpaces(input, afterWhole);
        if (pos == afterWhole || pos >= length) {
            return afterWhole;
        }
        boolean sawAnd = false;
        if (matchesWordAt(input, pos, "and")) {
            sawAnd = true;
            pos = skipHorizontalSpaces(input, pos + 3);
            if (pos >= length) {
                return afterWhole;
            }
        }
        // "1 and a half" / "1 and one half" / "1 and half"
        if (sawAnd) {
            int halfPos = pos;
            if (matchesWordAt(input, halfPos, "a")) {
                halfPos = skipHorizontalSpaces(input, halfPos + 1);
            } else if (matchesWordAt(input, halfPos, "one")) {
                halfPos = skipHorizontalSpaces(input, halfPos + 3);
            }
            if (matchesWordAt(input, halfPos, "half")) {
                int end = halfPos + 4;
                String improper = combineMixed(wholeDigits, "1/2");
                if (improper != null) {
                    tokens.add(new SigToken(SigToken.Kind.MIXED_NUMBER, input.substring(start, end), improper, start, end));
                    return end;
                }
            }
        }
        // Vulgar fraction after space or "and": "1 ½", "1 and ½"
        if (pos < length && isVulgarFraction(input.charAt(pos))) {
            String improper = combineMixed(wholeDigits, vulgarFractionValue(input.charAt(pos)));
            if (improper != null) {
                int end = pos + 1;
                tokens.add(new SigToken(SigToken.Kind.MIXED_NUMBER, input.substring(start, end), improper, start, end));
                return end;
            }
        }
        // ASCII proper fraction after space or "and": "1 1/2", "1 and 1/2"
        if (pos < length && isDigit(input.charAt(pos))) {
            int fracEnd = scanProperFractionEnd(input, pos);
            if (fracEnd > pos) {
                String improper = combineMixed(wholeDigits, input.substring(pos, fracEnd));
                if (improper != null) {
                    tokens.add(new SigToken(SigToken.Kind.MIXED_NUMBER, input.substring(start, fracEnd), improper, start, fracEnd));
                    return fracEnd;
                }
            }
        }
        return afterWhole;
    }

    private int scanWord(String input, int start, List<SigToken> tokens, LexContext context) {
        // 1. Try dotted clinical abbreviation first (p.o., b.i.d., o.u., o.d., top., a.m., p.m.)
        int dottedEnd = tryScanDottedAbbrev(input, start, tokens, context);
        if (dottedEnd > start) {
            return dottedEnd;
        }
        // 2. Try Q-interval frequency code (Q4H, Q4-6H, Q1-2H, Q3-4H, Q1Week, Q2Week, Q1Month, Q3Month)
        int qCodeEnd = tryScanQCode(input, start, tokens);
        if (qCodeEnd > start) {
            return qCodeEnd;
        }
        // 3. Try short slash abbreviations (d/c, f/u) and SpO2 / O2
        int specialEnd = tryScanSpecialAlnum(input, start, tokens);
        if (specialEnd > start) {
            return specialEnd;
        }
        // 4. Scan alphabetic word (with optional internal apostrophe like don't / can't)
        int end = scanWordEnd(input, start);
        String raw = input.substring(start, end);
        String lower = raw.toLowerCase(Locale.ROOT).replace('\u2019', '\'');

        // 5. Consume trailing period on dosing abbreviations (tab., tabs., cap., caps.)
        if (DOTTED_DOSE_ABBREVS.contains(lower) && end < input.length() && input.charAt(end) == '.'
                && (end + 1 >= input.length() || !Character.isLetterOrDigit(input.charAt(end + 1)))) {
            int withDot = end + 1;
            tokens.add(new SigToken(SigToken.Kind.DOSE_UNIT, input.substring(start, withDot), lower, start, withDot));
            return withDot;
        }

        // 6. Check multi-word lexical phrases
        int multiEnd = tryScanMultiWordPhrase(input, start, end, lower, tokens);
        if (multiEnd > end) {
            return multiEnd;
        }

        // 7. Check word-number mixed fraction ("one and a half", "two and 1/2")
        String wordNum = WORD_NUMBERS.get(lower);
        if (wordNum != null) {
            int mixedEnd = tryScanMixedFraction(input, start, wordNum, end, tokens);
            if (mixedEnd > end) {
                return mixedEnd;
            }
            tokens.add(new SigToken(SigToken.Kind.WORD_NUMBER, raw, wordNum, start, end));
            return end;
        }

        // 8. Context-sensitive disambiguation: the French "1 ou 2", the eye sites OU and OS, or a word.
        if (EYE_SITE_CODES.contains(lower)) {
            tokens.add(eyeAbbreviation(input, start, end, raw, lower.toUpperCase(Locale.ROOT), context));
            return end;
        }

        // 9. Context-sensitive disambiguation: "4 hr" (TIME_UNIT) vs "HR" (MEASUREMENT)
        if ("hr".equals(lower)) {
            SigToken.Kind kind = previousIsNumeric(tokens) ? SigToken.Kind.TIME_UNIT : SigToken.Kind.MEASUREMENT;
            tokens.add(new SigToken(kind, raw, kind == SigToken.Kind.TIME_UNIT ? "hr" : "HR", start, end));
            return end;
        }

        tokens.add(classifyWord(raw, lower, start, end));
        return end;
    }

    private int tryScanDottedAbbrev(String input, int start, List<SigToken> tokens, LexContext context) {
        int length = input.length();
        // Match sequences like p.o., b.i.d., t.i.d., q.i.d., o.d., o.s., o.u., p.r.n., s.l., i.m., s.c., top., a.m., p.m.
        // A run of letters and single dots is an abbreviation only when the whole run is one, so the
        // probe stops one character past the longest spelling: a long unrecognized run such as
        // "a.b.c.d.e.f.g" is then rejected in constant time at each of its words, not rescanned to its end.
        int limit = Math.min(length, start + LONGEST_DOTTED_ABBREV + 1);
        int i = start;
        int dotCount = 0;
        while (i < limit) {
            char c = input.charAt(i);
            if (Character.isLetter(c)) {
                i++;
            } else if (c == '.' && i > start && input.charAt(i - 1) != '.') {
                dotCount++;
                i++;
            } else {
                break;
            }
        }
        if (dotCount == 0 || i - start > LONGEST_DOTTED_ABBREV) {
            return start;
        }
        String candidate = input.substring(start, i).toLowerCase(Locale.ROOT);
        DottedAbbrev abbrev = DOTTED_ABBREVS.get(candidate);
        if (abbrev != null && (i >= length || !Character.isLetterOrDigit(input.charAt(i)))) {
            String raw = input.substring(start, i);
            tokens.add(abbrev.kind() == SigToken.Kind.EYE_SITE
                    ? eyeAbbreviation(input, start, i, raw, abbrev.normalized(), context)
                    : new SigToken(abbrev.kind(), raw, abbrev.normalized(), start, i));
            return i;
        }
        return start;
    }

    private int tryScanQCode(String input, int start, List<SigToken> tokens) {
        int length = input.length();
        char first = input.charAt(start);
        if (first != 'q' && first != 'Q') {
            return start;
        }
        int i = start + 1;
        if (i >= length || !isDigit(input.charAt(i))) {
            return start;
        }
        int numStart = i;
        while (i < length && isDigit(input.charAt(i))) {
            i++;
        }
        if (i < length && input.charAt(i) == '-' && i + 1 < length && isDigit(input.charAt(i + 1))) {
            i++;
            while (i < length && isDigit(input.charAt(i))) {
                i++;
            }
        }
        int suffixStart = i;
        while (i < length && Character.isLetter(input.charAt(i))) {
            i++;
        }
        if (suffixStart == i || (i < length && isDigit(input.charAt(i)))) {
            return start;
        }
        String rangePart = input.substring(numStart, suffixStart);
        String suffix = input.substring(suffixStart, i).toLowerCase(Locale.ROOT);
        String code = canonicalQCode(rangePart, suffix);
        if (code == null) {
            return start;
        }
        tokens.add(new SigToken(SigToken.Kind.FREQUENCY_CODE, input.substring(start, i), code, start, i));
        return i;
    }

    private static String canonicalQCode(String rangePart, String suffix) {
        if ("h".equals(suffix)) {
            return switch (rangePart) {
                case "1", "2", "1-2", "3-4", "4", "4-6", "6", "8", "12" -> "Q" + rangePart + "H";
                default -> null;
            };
        }
        if ("week".equals(suffix) && ("1".equals(rangePart) || "2".equals(rangePart))) {
            return "Q" + rangePart + "Week";
        }
        if ("month".equals(suffix) && ("1".equals(rangePart) || "3".equals(rangePart))) {
            return "Q" + rangePart + "Month";
        }
        return null;
    }

    private int tryScanSpecialAlnum(String input, int start, List<SigToken> tokens) {
        int length = input.length();
        // SpO2
        if (start + 4 <= length && input.regionMatches(true, start, "spo2", 0, 4)
                && (start + 4 == length || !Character.isLetterOrDigit(input.charAt(start + 4)))) {
            tokens.add(new SigToken(SigToken.Kind.MEASUREMENT, input.substring(start, start + 4), "SpO2", start, start + 4));
            return start + 4;
        }
        // O2 sat / O2 sats
        if (start + 2 <= length && input.regionMatches(true, start, "o2", 0, 2)
                && (start + 2 == length || Character.isWhitespace(input.charAt(start + 2)))) {
            int next = skipHorizontalSpaces(input, start + 2);
            if (matchesWordAt(input, next, "sats")) {
                int end = next + 4;
                tokens.add(new SigToken(SigToken.Kind.MEASUREMENT, input.substring(start, end), "O2 sats", start, end));
                return end;
            }
            if (matchesWordAt(input, next, "sat")) {
                int end = next + 3;
                tokens.add(new SigToken(SigToken.Kind.MEASUREMENT, input.substring(start, end), "O2 sat", start, end));
                return end;
            }
        }
        // d/c and f/u
        if (start + 3 <= length && input.charAt(start + 1) == '/'
                && (start + 3 == length || !Character.isLetterOrDigit(input.charAt(start + 3)))) {
            String tri = input.substring(start, start + 3).toLowerCase(Locale.ROOT);
            if ("d/c".equals(tri) || "f/u".equals(tri)) {
                tokens.add(new SigToken(SigToken.Kind.WORD, input.substring(start, start + 3), tri, start, start + 3));
                return start + 3;
            }
        }
        return start;
    }

    private int tryScanMultiWordPhrase(String input, int start, int firstEnd, String lower, List<SigToken> tokens) {
        int next = skipHorizontalSpaces(input, firstEnd);
        if (next == firstEnd || next >= input.length()) {
            return firstEnd;
        }
        if ("per".equals(lower) && matchesWordAt(input, next, "os")) {
            int end = next + 2;
            tokens.add(new SigToken(SigToken.Kind.ROUTE_CODE, input.substring(start, end), "PO", start, end));
            return end;
        }
        if ("followed".equals(lower) && matchesWordAt(input, next, "by")) {
            int end = next + 2;
            tokens.add(new SigToken(SigToken.Kind.CONNECTOR, input.substring(start, end), "followed by", start, end));
            return end;
        }
        if ("heart".equals(lower) && matchesWordAt(input, next, "rate")) {
            int end = next + 4;
            tokens.add(new SigToken(SigToken.Kind.MEASUREMENT, input.substring(start, end), "heart rate", start, end));
            return end;
        }
        if ("blood".equals(lower)) {
            for (String second : List.of("pressure", "glucose", "sugars", "sugar", "work", "tests", "test")) {
                if (matchesWordAt(input, next, second)) {
                    int end = next + second.length();
                    tokens.add(new SigToken(SigToken.Kind.MEASUREMENT, input.substring(start, end), "blood " + second, start, end));
                    return end;
                }
            }
        }
        if ("international".equals(lower)) {
            for (String second : List.of("units", "unit")) {
                if (matchesWordAt(input, next, second)) {
                    int end = next + second.length();
                    tokens.add(new SigToken(SigToken.Kind.DOSE_UNIT, input.substring(start, end), "international " + second, start, end));
                    return end;
                }
            }
        }
        if ("rub".equals(lower) && matchesWordAt(input, next, "well")) {
            int third = skipHorizontalSpaces(input, next + 4);
            if (matchesWordAt(input, third, "in")) {
                int end = third + 2;
                tokens.add(new SigToken(SigToken.Kind.METHOD_VERB, input.substring(start, end), "rub well in", start, end));
                return end;
            }
        }
        return firstEnd;
    }

    private static SigToken classifyWord(String raw, String lower, int start, int end) {
        if (FREQUENCY_WORDS.contains(lower)) {
            return new SigToken(SigToken.Kind.FREQUENCY_CODE, raw, lower.toUpperCase(Locale.ROOT), start, end);
        }
        if (ROUTE_CODES.contains(lower)) {
            return new SigToken(SigToken.Kind.ROUTE_CODE, raw, lower.toUpperCase(Locale.ROOT), start, end);
        }
        if (MEASUREMENT_WORDS.contains(lower)) {
            return new SigToken(SigToken.Kind.MEASUREMENT, raw, lower, start, end);
        }
        if (METHOD_VERBS.contains(lower)) {
            return new SigToken(SigToken.Kind.METHOD_VERB, raw, lower, start, end);
        }
        if (DOSE_UNITS.contains(lower)) {
            return new SigToken(SigToken.Kind.DOSE_UNIT, raw, lower, start, end);
        }
        if (TIME_UNITS.contains(lower)) {
            return new SigToken(SigToken.Kind.TIME_UNIT, raw, lower, start, end);
        }
        if (CONNECTORS.contains(lower)) {
            return new SigToken(SigToken.Kind.CONNECTOR, raw, lower, start, end);
        }
        return new SigToken(SigToken.Kind.WORD, raw, lower, start, end);
    }

    private static int scanWordEnd(String input, int start) {
        int length = input.length();
        int i = start;
        while (i < length) {
            char c = input.charAt(i);
            if (Character.isLetter(c)) {
                i++;
            } else if ((c == '\'' || c == '\u2019') && i > start && i + 1 < length && Character.isLetter(input.charAt(i + 1))) {
                i++;
            } else {
                break;
            }
        }
        return i;
    }

    private static int scanProperFractionEnd(String input, int start) {
        int length = input.length();
        int i = start;
        while (i < length && isDigit(input.charAt(i))) {
            i++;
        }
        if (i == start || i >= length || input.charAt(i) != '/') {
            return start;
        }
        int denStart = i + 1;
        int denEnd = denStart;
        while (denEnd < length && isDigit(input.charAt(denEnd))) {
            denEnd++;
        }
        if (denEnd == denStart) {
            return start;
        }
        return denEnd;
    }

    /**
     * The improper fraction of {@code wholeDigits} and the proper fraction {@code fraction}, or
     * {@code null} when {@code fraction} is not proper. Every caller passes digits, a {@code /} and
     * digits ({@code vulgarFractionValue}, {@code 1/2} or what {@code scanProperFractionEnd} read).
     */
    private static String combineMixed(String wholeDigits, String fraction) {
        int slash = fraction.indexOf('/');
        BigInteger num = new BigInteger(fraction.substring(0, slash));
        BigInteger den = new BigInteger(fraction.substring(slash + 1));
        if (num.signum() <= 0 || num.compareTo(den) >= 0) {
            return null;
        }
        BigInteger improper = new BigInteger(wholeDigits).multiply(den).add(num);
        return improper + "/" + den;
    }

    /**
     * Reads {@code ou}, {@code os}, {@code o.u.} or {@code o.s.} at {@code [start, end)} by the rule
     * of {@link #tokenize(String, LexContext)}.
     */
    private static SigToken eyeAbbreviation(String input, int start, int end, String raw, String site,
            LexContext context) {
        boolean lowerCase = raw.equals(raw.toLowerCase(Locale.ROOT));
        boolean undottedOu = raw.length() == 2 && raw.equalsIgnoreCase("ou");
        if (undottedOu && isBetweenAmounts(input, start, end, lowerCase)
                && (lowerCase || (!context.ophthalmic() && !isAdministrationCountAt(input, end)))) {
            return new SigToken(SigToken.Kind.CONNECTOR, raw, "or", start, end);
        }
        if (context.eyeEvidence() || (context.blankForm() && (!lowerCase || raw.indexOf('.') >= 0))) {
            return new SigToken(SigToken.Kind.EYE_SITE, raw, site, start, end);
        }
        return new SigToken(SigToken.Kind.WORD, raw, raw.toLowerCase(Locale.ROOT), start, end);
    }

    /**
     * The tokens the lexer reads for {@code token}'s spelling without its closing full stop, where a
     * sentence ends at that full stop ({@code Apply 1 TOP.} before a new sentence). A
     * dotted abbreviation the lexer also knows without the stop ({@code O.U}, {@code b.i.d}) keeps
     * what this pass read it as; any other spelling ({@code TOP}, {@code a.m}) is read again alone,
     * as the words of a sentence that ends there are, with no context: every dotted eye abbreviation,
     * the only spelling the context decides, is known without its stop, so none is read again.
     *
     * @param token SigToken a token whose text ends with a full stop, and has a character before it
     * @return List&lt;SigToken&gt; the tokens of the shortened spelling, their spans in the text
     *         {@code token} was read from
     */
    public static List<SigToken> withoutClosingStop(SigToken token) {
        String spelling = token.text().substring(0, token.length() - 1);
        if (DOTTED_ABBREVS.containsKey(spelling.toLowerCase(Locale.ROOT))) {
            return List.of(new SigToken(token.kind(), spelling, token.normalized(), token.start(), token.end() - 1));
        }
        List<SigToken> read = new ArrayList<>();
        for (SigToken part : DEFAULT.tokenize(spelling, LexContext.NONE)) {
            read.add(new SigToken(part.kind(), part.text(), part.normalized(),
                    token.start() + part.start(), token.start() + part.end()));
        }
        return List.copyOf(read);
    }

    /**
     * Returns {@code true} when {@code text} writes {@code ou} or {@code os} other than as a plain
     * lower-case word: dotted in any case ({@code o.s.}, {@code O.U}), or with a capital letter
     * ({@code OS}, {@code Ou}, {@code oU}); {@code per os} is the oral route, not an abbreviation.
     * On a blank form such a spelling is an eye site or a capital "or" wherever the lexer reads it,
     * so it says the abbreviations of the direction are not plain words even where it stands outside
     * the text being read (a supply line before the administration text).
     *
     * @param text String the whole direction, possibly {@code null}
     * @return boolean {@code true} when such a spelling is written
     */
    public static boolean hasSiteSpelling(String text) {
        if (text == null) {
            return false;
        }
        int length = text.length();
        for (int i = 0; i + 1 < length; i++) {
            char o = text.charAt(i);
            if ((o != 'o' && o != 'O') || (i > 0 && isWordCharOrDot(text.charAt(i - 1))) || followsPer(text, i)) {
                continue;
            }
            boolean dotted = text.charAt(i + 1) == '.';
            int letter = dotted ? i + 2 : i + 1;
            if (letter >= length || "uUsS".indexOf(text.charAt(letter)) < 0) {
                continue;
            }
            int after = letter + 1;
            boolean standing = after >= length || !isWordChar(text.charAt(after));
            boolean capital = o == 'O' || Character.isUpperCase(text.charAt(letter));
            if (standing && (dotted || capital)) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code per} and one space come just before {@code at} ({@code per os} is the oral route). */
    private static boolean followsPer(String text, int at) {
        return at >= 4 && Character.isWhitespace(text.charAt(at - 1))
                && text.regionMatches(true, at - 4, "per", 0, 3)
                && (at == 4 || !isWordChar(text.charAt(at - 5)));
    }

    private static boolean isWordCharOrDot(char c) {
        return c == '.' || isWordChar(c);
    }

    /**
     * Returns {@code true} when the route reading of {@code routeText} takes {@code site}, an eye site
     * this lexer read in the dosing text, as the French "or". The schedule reads the route from the
     * dosing text with its round brackets blanked ({@code 1/2 ou (28)} becomes {@code 1/2 ou  28 }),
     * as the base parser did before rewriting the alternatives for the route, so a spelling that
     * stands between two amounts only once the brackets are gone is "or" for the route and stays an
     * eye site for every other reading (the sites counted, the eye context). The rule is the one of
     * {@link #tokenize(String, LexContext)}: an undotted {@code ou} between two amounts, always when
     * lower case, otherwise only with no eye context and not before an administration count.
     *
     * <p>The eye context of a blank form asks the same of the text with its oral route wording set
     * aside ({@code 1 OU per os 2}), with no eye context, as the base parser did (see
     * {@code EyeSiteResolver#isEyeDirection}); no other reading sets the wording aside.
     *
     * @param routeText  String the dosing text with brackets blanked, at the offsets of {@code site}
     * @param site       SigToken an eye site this lexer read, indexing {@code routeText}
     * @param eyeContext boolean whether the directions are read as eye directions
     * @return boolean {@code true} when the route reading takes {@code site} as "or"
     */
    public static boolean isFrenchOrInRouteText(String routeText, SigToken site, boolean eyeContext) {
        String raw = site.text();
        if (site.kind() != SigToken.Kind.EYE_SITE || raw.length() != 2 || !raw.equalsIgnoreCase("ou")
                || site.end() > routeText.length()) {
            return false;
        }
        boolean lowerCase = raw.equals(raw.toLowerCase(Locale.ROOT));
        return isBetweenAmounts(routeText, site.start(), site.end(), lowerCase)
                && (lowerCase || (!eyeContext && !isAdministrationCountAt(routeText, site.end())));
    }

    /**
     * Returns {@code true} when the word at {@code [start, end)} stands between two amounts, with
     * spaces on both sides. A number that ends a word such as {@code B12} is a name, not an amount,
     * unless {@code anyDigit} is set: before a lower-case {@code ou} any digit has always been the
     * first amount.
     */
    private static boolean isBetweenAmounts(String input, int start, int end, boolean anyDigit) {
        return start > 0 && isSpace(input.charAt(start - 1))
                && endsWithAmount(input, start, anyDigit)
                && startsWithAmount(input, end);
    }

    /**
     * Returns {@code true} when the text before {@code end}, ignoring spaces, ends in an amount: a
     * number, a vulgar fraction, or a written number from zero to ten.
     */
    private static boolean endsWithAmount(String input, int end, boolean anyDigit) {
        int amountEnd = end;
        while (amountEnd > 0 && isAmountSpace(input.charAt(amountEnd - 1))) {
            amountEnd--;
        }
        if (amountEnd == 0) {
            return false;
        }
        char last = input.charAt(amountEnd - 1);
        if (isVulgarFraction(last)) {
            return true;
        }
        if (isDigit(last)) {
            if (anyDigit) {
                return true;
            }
            int digitsStart = amountEnd - 1;
            while (digitsStart > 0 && isDigit(input.charAt(digitsStart - 1))) {
                digitsStart--;
            }
            return digitsStart == 0 || !Character.isLetter(input.charAt(digitsStart - 1));
        }
        return WORD_NUMBERS.containsKey(SigScan.lowerCase(SigScan.wordBefore(input, amountEnd)));
    }

    /**
     * Returns {@code true} when one or more spaces at {@code pos} are followed by an amount: a digit
     * (after an optional leading dot), a vulgar fraction, or a written number from zero to ten that
     * is a whole word.
     */
    private static boolean startsWithAmount(String input, int pos) {
        int next = skipSpaces(input, pos);
        if (next == pos || next >= input.length()) {
            return false;
        }
        char c = input.charAt(next);
        if (isVulgarFraction(c) || isDigit(c)) {
            return true;
        }
        if (c == '.') {
            return next + 1 < input.length() && isDigit(input.charAt(next + 1));
        }
        int wordEnd = writtenNumberEnd(input, next);
        return wordEnd > next && (wordEnd == input.length()
                || !(isWordChar(input.charAt(wordEnd)) || input.charAt(wordEnd) == '\''));
    }

    /**
     * Returns {@code true} when one or more spaces at {@code pos} are followed by an amount that
     * counts administrations ({@code 2 times}, {@code 2x daily}), as opposed to a second dose amount
     * ({@code 2 tabs}) or a course ({@code 2 x 10 days}).
     */
    private static boolean isAdministrationCountAt(String input, int pos) {
        int length = input.length();
        // Both callers ask only after isBetweenAmounts, whose startsWithAmount has found spaces at
        // pos followed by an amount, so i is past pos and inside the input.
        int i = skipSpaces(input, pos);
        int countEnd = writtenNumberEnd(input, i);
        if (countEnd == i) {
            while (countEnd < length && isDigit(input.charAt(countEnd))) {
                countEnd++;
            }
            if (countEnd == i) {
                return false;
            }
            if (countEnd + 1 < length && input.charAt(countEnd) == '.' && isDigit(input.charAt(countEnd + 1))) {
                countEnd += 2;
                while (countEnd < length && isDigit(input.charAt(countEnd))) {
                    countEnd++;
                }
            }
        }
        i = skipSpaces(input, countEnd);
        if (input.regionMatches(true, i, "time", 0, 4)) {
            int after = i + 4;
            if (after < length && (input.charAt(after) == 's' || input.charAt(after) == 'S')) {
                after++;
            }
            return after == length || !isWordChar(input.charAt(after));
        }
        if (i < length && (input.charAt(i) == 'x' || input.charAt(i) == 'X' || input.charAt(i) == '\u00d7')) {
            int after = i + 1;
            if (after < length && isAsciiLetter(input.charAt(after))) {
                return false;
            }
            int next = skipSpaces(input, after);
            return next >= length || !isDigit(input.charAt(next));
        }
        return false;
    }

    /** Returns the end of the written number from zero to ten that starts at {@code pos}, or {@code pos}. */
    private static int writtenNumberEnd(String input, int pos) {
        for (String word : WORD_NUMBERS.keySet()) {
            if (input.regionMatches(true, pos, word, 0, word.length())) {
                return pos + word.length();
            }
        }
        return pos;
    }

    private static int skipSpaces(String input, int start) {
        int i = start;
        while (i < input.length() && isSpace(input.charAt(i))) {
            i++;
        }
        return i;
    }

    /** The horizontal white space of a regular expression's {@code \h}. */
    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\u00a0' || c == '\u1680' || c == '\u180e'
                || (c >= '\u2000' && c <= '\u200a') || c == '\u202f' || c == '\u205f' || c == '\u3000';
    }

    /** The spaces skipped before a first amount. */
    private static boolean isAmountSpace(char c) {
        return c == ' ' || c == '\t' || c == '\u00a0';
    }

    private static boolean isWordChar(char c) {
        return isAsciiLetter(c) || isDigit(c) || c == '_';
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean previousIsNumeric(List<SigToken> tokens) {
        return !tokens.isEmpty() && tokens.get(tokens.size() - 1).isNumeric();
    }

    private static boolean matchesWordAt(String input, int start, String word) {
        int end = start + word.length();
        return end <= input.length()
                && input.regionMatches(true, start, word, 0, word.length())
                && (end == input.length() || !Character.isLetterOrDigit(input.charAt(end)));
    }

    private static int skipHorizontalSpaces(String input, int start) {
        int i = start;
        while (i < input.length() && (input.charAt(i) == ' ' || input.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isWordStart(char c) {
        return Character.isLetter(c);
    }

    private static boolean isVulgarFraction(char c) {
        return c == '\u00bd' || c == '\u00bc' || c == '\u00be';
    }

    private static String vulgarFractionValue(char c) {
        return switch (c) {
            case '\u00bd' -> "1/2";
            case '\u00bc' -> "1/4";
            default -> "3/4";
        };
    }

    private static boolean isComparisonStart(char c) {
        return c == '<' || c == '>' || c == '=' || c == '\u2264' || c == '\u2265';
    }

    private static String normalizePunctuation(char c) {
        return switch (c) {
            case '\u2013', '\u2014' -> "-";
            default -> String.valueOf(c);
        };
    }
}
