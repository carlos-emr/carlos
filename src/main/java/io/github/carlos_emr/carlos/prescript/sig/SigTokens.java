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
import java.util.Set;

/**
 * The tokens of one direction, readable at any position without a bounds check.
 *
 * <p>Parsers look ahead and behind by a few tokens; a position before the first token or after the
 * last one holds {@link SigToken#ABSENT}, which equals no word.
 *
 * @since 2026-12-22
 */
final class SigTokens {

    /** Reads tokens at a position as one, or answers {@code null} when they are not. */
    @FunctionalInterface
    interface Joiner {
        /**
         * Tries to join the tokens from a position on.
         *
         * @param tokens SigTokens the tokens so far
         * @param at     int position of the first token
         * @return Joined the joined token and the position after it, or {@code null}
         */
        Joined join(SigTokens tokens, int at);
    }

    /**
     * Tokens read as one.
     *
     * @param token SigToken the token that replaces them
     * @param next  int position after the last token it replaces
     */
    record Joined(SigToken token, int next) {
    }

    private static final int MOST_SKIPPED = 8;

    private final SigText source;
    private final String productConflict;
    private final String text;
    private final boolean french;
    private final List<SigToken> tokens;
    private final int[] clauseStarts;
    private final int[] sentenceEnds;

    /**
     * Holds the tokens of a direction.
     *
     * @param text   String the direction the tokens were read from
     * @param tokens List of SigToken tokens in written order
     */
    SigTokens(String text, List<SigToken> tokens) {
        this(SigText.normalized(text), false, tokens);
    }

    String originalWord(int i) {
        return at(i) == SigToken.ABSENT ? "" : span(i, i + 1).words();
    }

    SigText.Span span(int from, int next) {
        return source.span(at(from).start(), at(next - 1).end());
    }

    SigTokens(SigText source, boolean french, List<SigToken> tokens) {
        this(source, french, tokens, "");
    }

    private SigTokens(SigText source, boolean french, List<SigToken> tokens, String productConflict) {
        this.productConflict = productConflict;
        this.source = source;
        this.text = source.text();
        this.french = french;
        this.tokens = List.copyOf(tokens);
        int size = this.tokens.size();
        clauseStarts = new int[size + 1];
        sentenceEnds = new int[size + 1];
        for (int i = 1; i <= size; i++) {
            clauseStarts[i] = endsSentence(i - 1) || at(i - 1).is("(") ? i : clauseStarts[i - 1];
        }
        sentenceEnds[size] = size;
        for (int i = size - 1; i >= 0; i--) {
            sentenceEnds[i] = endsSentence(i) ? i : sentenceEnds[i + 1];
        }
    }

    /**
     * The token at a position.
     *
     * @param i int position, which may lie outside the direction
     * @return SigToken the token, or {@link SigToken#ABSENT}
     */
    SigToken at(int i) {
        return i >= 0 && i < tokens.size() ? tokens.get(i) : SigToken.ABSENT;
    }

    /**
     * How many tokens the direction has.
     *
     * @return int number of tokens
     */
    int size() {
        return tokens.size();
    }

    /**
     * Whether the token at a position is one of some words or symbols.
     *
     * @param i     int position
     * @param words String[] agreed spellings
     * @return boolean {@code true} when it is
     */
    boolean is(int i, String... words) {
        return at(i).is(words);
    }

    /**
     * Whether the token at a position belongs to a group of words.
     *
     * @param i     int position
     * @param words Set of String agreed spellings
     * @return boolean {@code true} when it does
     */
    boolean in(int i, Set<String> words) {
        return words.contains(at(i).word());
    }

    /**
     * Whether the token at a position is an amount with a known value.
     *
     * @param i int position
     * @return boolean {@code true} for a number
     */
    boolean isNumber(int i) {
        return at(i).isNumber();
    }

    /**
     * Whether the token at a position is a word.
     *
     * @param i int position
     * @return boolean {@code true} for a word
     */
    boolean isWord(int i) {
        return at(i).isWord();
    }

    /**
     * Whether a position lies after the last token.
     *
     * @param i int position
     * @return boolean {@code true} at the end of the direction
     */
    boolean isEnd(int i) {
        return i >= tokens.size();
    }

    /**
     * Whether the token at a position ends a sentence: a full stop, a semicolon or a line end.
     *
     * @param i int position
     * @return boolean {@code true} when it does
     */
    boolean endsSentence(int i) {
        return at(i).kind() == SigToken.Kind.LINE_BREAK || is(i, ".", ";", "!", "?");
    }

    /**
     * Skips words that are allowed at a position. No direction has more than a few of them in a row; the limit keeps
     * the time short for a text that repeats one.
     *
     * @param i     int position
     * @param words String[] words to pass over
     * @return int the first position that holds none of them
     */
    int skip(int i, String... words) {
        int next = i;
        while (next < i + MOST_SKIPPED && is(next, words)) {
            next++;
        }
        return next;
    }

    /**
     * Skips words belonging to a set, up to the fixed lookahead cap.
     *
     * @param i     int position
     * @param words Set of String words to pass over
     * @return int the first position that holds none of them
     */
    int skip(int i, Set<String> words) {
        int next = i;
        while (next < i + MOST_SKIPPED && in(next, words)) {
            next++;
        }
        return next;
    }

    /**
     * Where the clause around a position opens: after the last sentence end or opening bracket.
     *
     * @param i int position
     * @return int position of the first token of the clause
     */
    int clauseStart(int i) {
        return clauseStarts[Math.clamp(i, 0, tokens.size())];
    }

    /**
     * Where the sentence around a position ends.
     *
     * @param i int position
     * @return int position of the sentence end at or after {@code i}, or {@link #size()}
     */
    int sentenceEnd(int i) {
        return sentenceEnds[Math.clamp(i, 0, tokens.size())];
    }

    /**
     * Applies one joining rule from the first token to the last.
     *
     * @param rule Joiner the rule; a token it does not join is kept
     * @return SigTokens the tokens after joining
     */
    SigTokens join(Joiner rule) {
        List<SigToken> read = new ArrayList<>(tokens.size());
        int i = 0;
        while (i < tokens.size()) {
            Joined joined = rule.join(this, i);
            read.add(joined == null ? tokens.get(i) : joined.token());
            i = joined == null ? i + 1 : joined.next();
        }
        return with(read);
    }

    /**
     * The same direction with other tokens.
     *
     * @param read List of SigToken the tokens in written order
     * @return SigTokens the direction
     */
    SigTokens with(List<SigToken> read) {
        return new SigTokens(source, french, read, productConflict);
    }

    SigTokens withProductConflict(String words) {
        return new SigTokens(source, french, tokens, words);
    }

    String productConflict() {
        return productConflict;
    }

    /**
     * The same direction, known to be written in French.
     *
     * @return SigTokens the direction
     */
    SigTokens inFrench() {
        return new SigTokens(source, true, tokens, productConflict);
    }

    /**
     * Whether the direction is written in French.
     *
     * @return boolean {@code true} when it holds a word that is clearly French
     */
    boolean isFrench() {
        return french;
    }

    /**
     * Joins neighbouring tokens into one that covers their text.
     *
     * @param first int position of the first token
     * @param last  int position of the last token
     * @param kind  SigToken.Kind what the joined token is
     * @param word  String its agreed spelling
     * @param value ExactAmount its value, or {@code null}
     * @return Joined the joined token and the position after the last one
     */
    Joined joined(int first, int last, SigToken.Kind kind, String word, ExactAmount value) {
        SigToken from = at(first);
        int end = at(last).end();
        return new Joined(new SigToken(kind, text.substring(from.start(), end), word, value, from.start(), end,
                from.attached()), last + 1);
    }

    /**
     * The direction the tokens were read from.
     *
     * @return String the text
     */
    String text() {
        return text;
    }

    List<SigToken> asList() {
        return tokens;
    }
}
