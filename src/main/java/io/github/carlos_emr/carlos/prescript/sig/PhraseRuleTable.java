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
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Structured, immutable rule table for {@link SigPhraseParser} that preserves exact grammar
 * precedence while tagging each rule with its name, {@link Phase}, applicable {@link SigToken.Kind}
 * set, and optional closed set of leading {@link SigToken.Kind#WORD} trigger words.
 *
 * <p>Precomputes one immutable ordered {@link Entry} list per {@link SigToken.Kind} and, for
 * {@link SigToken.Kind#WORD}, one immutable ordered list per registered trigger word plus a compact
 * wildcard list at class load time. Token dispatch stays bit-for-bit identical to a full linear
 * scan while avoiding probing rules whose leading token kind or word cannot match.
 *
 * @since 2026-12-25
 */
final class PhraseRuleTable {

    /** One rule of the grammar. */
    @FunctionalInterface
    interface Rule {
        /** Reads the text at a position and answers the position after it, or {@link SigPhraseScan#NOT_MINE}. */
        int read(SigPhraseScan scan, int i);
    }

    /** A non-consuming grammar guard that inspects the text and may record a doubt without advancing. */
    @FunctionalInterface
    interface Guard {
        /** Checks the text at a position without consuming tokens. */
        void check(SigPhraseScan scan, int i);
    }

    /** Named grammar phase in strict priority order. */
    enum Phase {
        DIRECTION_BOUNDARIES_AND_REMARKS,
        DIRECTION_DISAMBIGUATING_CLAUSES,
        DIRECTION_MODIFIERS_AND_CONDITIONS,
        DIRECTION_CORE_DOSING,
        DIRECTION_LEFTOVERS,
        NOTE_BOUNDARIES_AND_EMBEDDED,
        NOTE_PHARMACY_AND_LIMITS,
        NOTE_POST_RESUMPTION
    }

    /**
     * Phase-independent rule specification co-located with its owning {@code *Rules} class so
     * leading trigger words are declared once beside the rule logic and never duplicated in
     * {@link SigPhraseParser}.
     *
     * @param name  String unique identifier ({@code Class.method})
     * @param kinds Set of SigToken.Kind token kinds that can trigger this rule
     * @param words Set of String lower-case {@link SigToken#word()} triggers for {@code Kind.WORD}, or empty for wildcard
     * @param rule  Rule handler
     */
    record Spec(String name, Set<SigToken.Kind> kinds, Set<String> words, Rule rule) {
        Entry in(Phase phase) {
            return new Entry(name, phase, kinds, words, rule);
        }

        Spec onlyWords(String... restrictedWords) {
            return new Spec(name, WORD_ONLY, Set.of(restrictedWords), rule);
        }

        Spec onlyWords(Collection<String> restrictedWords) {
            return new Spec(name, WORD_ONLY, Set.copyOf(restrictedWords), rule);
        }
    }

    /**
     * One registered rule with its unique name, owning phase, trigger kinds, optional leading word
     * triggers (empty means any {@link SigToken.Kind#WORD} when {@code kinds} includes
     * {@code Kind.WORD}), and implementation.
     *
     * @param name  String unique identifier ({@code Class.method})
     * @param phase Phase precedence group
     * @param kinds Set of SigToken.Kind token kinds that can trigger this rule
     * @param words Set of String lower-case {@link SigToken#word()} triggers for {@code Kind.WORD}, or empty for wildcard
     * @param rule  Rule handler
     */
    record Entry(String name, Phase phase, Set<SigToken.Kind> kinds, Set<String> words, Rule rule) {
    }

    static final Set<SigToken.Kind> ALL_KINDS = Set.copyOf(EnumSet.allOf(SigToken.Kind.class));
    static final Set<SigToken.Kind> PUNCTUATION_ONLY = Set.of(SigToken.Kind.PUNCTUATION);
    static final Set<SigToken.Kind> NUMBER_ONLY = Set.of(SigToken.Kind.NUMBER);
    static final Set<SigToken.Kind> NUMBER_AND_RATIO = Set.of(SigToken.Kind.NUMBER, SigToken.Kind.RATIO);
    static final Set<SigToken.Kind> NUMBER_AND_MEASUREMENT = Set.of(SigToken.Kind.NUMBER, SigToken.Kind.MEASUREMENT);
    static final Set<SigToken.Kind> MEASUREMENT_ONLY = Set.of(SigToken.Kind.MEASUREMENT);
    static final Set<SigToken.Kind> PUNCT_AND_COMPARISON = Set.of(SigToken.Kind.PUNCTUATION, SigToken.Kind.COMPARISON);
    static final Set<SigToken.Kind> PUNCT_COMP_NUMBER = Set.of(SigToken.Kind.PUNCTUATION, SigToken.Kind.COMPARISON,
            SigToken.Kind.NUMBER);
    private static final Set<SigToken.Kind> WORD_ONLY = Set.of(SigToken.Kind.WORD);

    private final List<Entry> entries;
    private final Map<SigToken.Kind, List<Entry>> byKind;
    private final Map<String, List<Entry>> byWord;
    private final List<Entry> wordWildcards;

    PhraseRuleTable(List<Entry> entries) {
        this.entries = List.copyOf(entries);
        EnumMap<SigToken.Kind, List<Entry>> kindMap = new EnumMap<>(SigToken.Kind.class);
        for (SigToken.Kind kind : SigToken.Kind.values()) {
            List<Entry> matching = new ArrayList<>();
            for (Entry entry : this.entries) {
                if (entry.kinds().contains(kind)) {
                    matching.add(entry);
                }
            }
            kindMap.put(kind, List.copyOf(matching));
        }
        this.byKind = Collections.unmodifiableMap(kindMap);

        List<Entry> allWordEntries = kindMap.get(SigToken.Kind.WORD);
        List<Entry> wildcards = new ArrayList<>();
        Set<String> indexedWords = new HashSet<>();
        for (Entry entry : allWordEntries) {
            if (entry.words().isEmpty()) {
                wildcards.add(entry);
            } else {
                indexedWords.addAll(entry.words());
            }
        }
        this.wordWildcards = List.copyOf(wildcards);

        Map<String, List<Entry>> wordMap = new HashMap<>(indexedWords.size() * 2);
        for (String word : indexedWords) {
            List<Entry> matching = new ArrayList<>();
            for (Entry entry : allWordEntries) {
                if (entry.words().isEmpty() || entry.words().contains(word)) {
                    matching.add(entry);
                }
            }
            wordMap.put(word, List.copyOf(matching));
        }
        this.byWord = Map.copyOf(wordMap);
    }

    static Spec specAny(String name, Rule rule) {
        return new Spec(name, ALL_KINDS, Set.of(), rule);
    }

    static Spec specGuard(String name, Guard guard) {
        return new Spec(name, ALL_KINDS, Set.of(), (scan, i) -> {
            guard.check(scan, i);
            return SigPhraseScan.NOT_MINE;
        });
    }

    static Spec specOn(String name, Rule rule, SigToken.Kind first, SigToken.Kind... rest) {
        return new Spec(name, Set.copyOf(EnumSet.of(first, rest)), Set.of(), rule);
    }

    static Spec specWords(String name, Rule rule, String... words) {
        return new Spec(name, WORD_ONLY, Set.of(words), rule);
    }

    static Spec specWords(String name, Rule rule, Collection<String> words) {
        return new Spec(name, WORD_ONLY, Set.copyOf(words), rule);
    }

    static Spec specWordsAnd(String name, Rule rule, Set<SigToken.Kind> extraKinds, String... words) {
        EnumSet<SigToken.Kind> kinds = EnumSet.copyOf(extraKinds);
        kinds.add(SigToken.Kind.WORD);
        return new Spec(name, Set.copyOf(kinds), Set.of(words), rule);
    }

    static Spec specWordsAnd(String name, Rule rule, Set<SigToken.Kind> extraKinds, Collection<String> words) {
        EnumSet<SigToken.Kind> kinds = EnumSet.copyOf(extraKinds);
        kinds.add(SigToken.Kind.WORD);
        return new Spec(name, Set.copyOf(kinds), Set.copyOf(words), rule);
    }

    static Set<String> union(Collection<String> base, String... more) {
        Set<String> merged = new HashSet<>(base);
        merged.addAll(Arrays.asList(more));
        return Set.copyOf(merged);
    }

    static Set<String> union(Collection<String> first, Collection<String> second, String... more) {
        Set<String> merged = new HashSet<>(first);
        merged.addAll(second);
        merged.addAll(Arrays.asList(more));
        return Set.copyOf(merged);
    }

    int matchIndexed(SigPhraseScan scan, int i) {
        return dispatch(entriesFor(scan.tokens.at(i)), scan, i);
    }

    int matchLinear(SigPhraseScan scan, int i) {
        return dispatch(entries, scan, i);
    }

    private static int dispatch(List<Entry> candidates, SigPhraseScan scan, int i) {
        for (int idx = 0, len = candidates.size(); idx < len; idx++) {
            int next = candidates.get(idx).rule().read(scan, i);
            if (next != SigPhraseScan.NOT_MINE) {
                return next;
            }
        }
        return SigPhraseScan.NOT_MINE;
    }

    List<Entry> allEntries() {
        return entries;
    }

    List<Entry> entriesFor(SigToken.Kind kind) {
        return byKind.get(kind);
    }

    List<Entry> entriesFor(SigToken token) {
        if (token.kind() == SigToken.Kind.WORD) {
            return byWord.getOrDefault(token.word(), wordWildcards);
        }
        return byKind.get(token.kind());
    }

    List<Entry> entriesForWord(String word) {
        return byWord.getOrDefault(word, wordWildcards);
    }

    List<Entry> wildcardWordEntries() {
        return wordWildcards;
    }

    Set<String> indexedWords() {
        return byWord.keySet();
    }
}
