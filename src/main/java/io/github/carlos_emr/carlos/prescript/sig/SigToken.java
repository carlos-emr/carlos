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

/**
 * Immutable lexical token produced by {@link SigLexer} with exact character offsets into the
 * original prescription direction string.
 *
 * @param kind       Kind lexical category of the token
 * @param text       String verbatim slice from the input text
 * @param normalized String canonical representation (e.g. {@code "3/2"} for {@code "1 and 1/2"}, {@code "PO"} for {@code "per os"})
 * @param start      int inclusive start offset in the input string
 * @param end        int exclusive end offset in the input string
 * @since 2026-12-15
 */
public record SigToken(Kind kind, String text, String normalized, int start, int end) {

    /**
     * Lexical categories emitted by {@link SigLexer}.
     *
     * @since 2026-12-15
     */
    public enum Kind {
        /** Integer or decimal literal (e.g. {@code 2}, {@code 0.5}, {@code .5}). */
        NUMBER,
        /** Fraction literal or Unicode vulgar fraction (e.g. {@code 1/2}, {@code ½}). */
        FRACTION,
        /** Mixed whole-and-fraction number combined into an improper fraction (e.g. {@code 1 and 1/2} -> {@code 3/2}). */
        MIXED_NUMBER,
        /** Written English number word ({@code zero} through {@code ten}). */
        WORD_NUMBER,
        /** Recognized schedule code or frequency word ({@code BID}, {@code Q4-6H}, {@code daily}, {@code OD}). */
        FREQUENCY_CODE,
        /** Recognized route abbreviation or phrase ({@code PO}, {@code per os}, {@code SL}, {@code IM}, {@code TOP.}). */
        ROUTE_CODE,
        /** Ophthalmic site code ({@code OS}, {@code O.S.}, {@code OU}, {@code O.U.}) the lexer read as an eye site, not the French "or" or a plain word. */
        EYE_SITE,
        /** Unit of time ({@code hr}, {@code hours}, {@code min}, {@code days}, {@code weeks}, {@code months}). */
        TIME_UNIT,
        /** Clinical measurement or vital-sign token ({@code BP}, {@code SBP}, {@code DBP}, {@code HR}, {@code INR}). */
        MEASUREMENT,
        /** Dosage form or strength/volume unit ({@code tab}, {@code drops}, {@code mg}, {@code mL}, {@code IU}). */
        DOSE_UNIT,
        /** Administration verb ({@code take}, {@code apply}, {@code instill}, {@code inhale}, {@code inject}). */
        METHOD_VERB,
        /** Step, range, or French/English connector ({@code then}, {@code followed by}, {@code and}, {@code or}, {@code to}, {@code for}, {@code x}). */
        CONNECTOR,
        /** Comparison operator ({@code <}, {@code >}, {@code <=}, {@code >=}, {@code ≤}, {@code ≥}, {@code =}). */
        COMPARISON,
        /** Delimiter or punctuation symbol ({@code ,}, {@code ;}, {@code .}, {@code (}, {@code )}, {@code -}, {@code #}, newline). */
        PUNCTUATION,
        /** Any other word token. */
        WORD
    }

    /**
     * Returns {@code true} when this token carries a numeric value.
     *
     * @return boolean {@code true} for {@link Kind#NUMBER}, {@link Kind#FRACTION}, {@link Kind#MIXED_NUMBER}, or {@link Kind#WORD_NUMBER}
     */
    public boolean isNumeric() {
        return kind == Kind.NUMBER || kind == Kind.FRACTION
                || kind == Kind.MIXED_NUMBER || kind == Kind.WORD_NUMBER;
    }

    /**
     * Returns {@code true} when this token represents a sentence-level boundary ({@code ;}, {@code !},
     * {@code ?}, newline, or a sentence-terminating period).
     *
     * @return boolean {@code true} when the token terminates a sentence
     */
    public boolean isSentenceBreak() {
        if (kind != Kind.PUNCTUATION) {
            return false;
        }
        return switch (normalized) {
            case ";", "!", "?", "\n", "." -> true;
            default -> false;
        };
    }

    /**
     * Returns the lower-cased verbatim text using {@link Locale#ROOT}.
     *
     * @return String root-locale lower-case token text
     */
    public String lower() {
        return text.toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the character length of this token in the source text.
     *
     * @return int {@code end - start}
     */
    public int length() {
        return end - start;
    }

    /**
     * Returns the tokens of {@code tokens} that lie in {@code clause}, a clause of the text they were
     * read from that starts where it starts (a dosing clause, a first sentence, or one of them with a
     * region set aside as spaces): each token that ends inside the clause and still stands there.
     * A dotted token whose closing full stop the clause leaves out ({@code O.U.} in a clause that
     * ends at that full stop) stands there without it ({@code O.U}). A token with a letter, digit,
     * underscore or dot written against it ({@code xOS}, {@code OS..}, {@code O.S.5}) does not
     * stand; one closing full stop after it ({@code OS.}) is allowed.
     *
     * @param tokens List&lt;SigToken&gt; tokens whose spans index the text {@code clause} starts
     * @param clause String the clause
     * @return List&lt;SigToken&gt; the tokens of {@code clause}, in their order
     */
    public static List<SigToken> standingIn(List<SigToken> tokens, String clause) {
        List<SigToken> standing = new ArrayList<>(tokens.size());
        for (SigToken token : tokens) {
            SigToken within = null;
            if (token.end <= clause.length() && clause.startsWith(token.text, token.start)) {
                within = token;
            } else if (token.end - 1 == clause.length() && token.length() > 1 && token.text.endsWith(".")
                    && clause.startsWith(token.text.substring(0, token.length() - 1), token.start)) {
                within = new SigToken(token.kind, token.text.substring(0, token.length() - 1), token.normalized,
                        token.start, token.end - 1);
            }
            if (within != null && stands(within, clause)) {
                standing.add(within);
            }
        }
        return List.copyOf(standing);
    }

    /** Whether no letter, digit, underscore or dot is written against {@code token} in {@code clause}. */
    private static boolean stands(SigToken token, String clause) {
        if (token.start > 0 && isWordCharOrDot(clause.charAt(token.start - 1))) {
            return false;
        }
        int end = token.end;
        if (end >= clause.length() || !isWordCharOrDot(clause.charAt(end))) {
            return true;
        }
        return !token.text.endsWith(".") && clause.charAt(end) == '.'
                && (end + 1 == clause.length() || !isWordCharOrDot(clause.charAt(end + 1)));
    }

    private static boolean isWordCharOrDot(char c) {
        return c == '.' || c == '_' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }
}
