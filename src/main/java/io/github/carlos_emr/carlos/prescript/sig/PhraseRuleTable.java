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
import java.util.Collection;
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
 * <p>Precomputes one ordered {@link Entry} array per {@link SigToken.Kind} and, for
 * {@link SigToken.Kind#WORD}, one ordered array per registered trigger word plus a compact wildcard
 * array at class load time. Token dispatch is therefore a single array or map lookup that stays
 * bit-for-bit identical to a full linear scan while avoiding probing rules whose leading token kind
 * or word cannot match.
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
    private static final Set<SigToken.Kind> WORD_ONLY = Set.of(SigToken.Kind.WORD);

    private final List<Entry> entries;
    private final Map<SigToken.Kind, Entry[]> byKind;
    private final Map<String, Entry[]> byWord;
    private final Entry[] wordWildcards;

    PhraseRuleTable(List<Entry> entries) {
        this.entries = List.copyOf(entries);
        EnumMap<SigToken.Kind, Entry[]> kindMap = new EnumMap<>(SigToken.Kind.class);
        for (SigToken.Kind kind : SigToken.Kind.values()) {
            List<Entry> matching = new ArrayList<>();
            for (Entry entry : this.entries) {
                if (entry.kinds().contains(kind)) {
                    matching.add(entry);
                }
            }
            kindMap.put(kind, matching.toArray(Entry[]::new));
        }
        this.byKind = kindMap;

        Entry[] allWordEntries = kindMap.get(SigToken.Kind.WORD);
        List<Entry> wildcards = new ArrayList<>();
        Set<String> indexedWords = new HashSet<>();
        for (Entry entry : allWordEntries) {
            if (entry.words().isEmpty()) {
                wildcards.add(entry);
            } else {
                indexedWords.addAll(entry.words());
            }
        }
        this.wordWildcards = wildcards.toArray(Entry[]::new);

        Map<String, Entry[]> wordMap = new HashMap<>(indexedWords.size() * 2);
        for (String word : indexedWords) {
            List<Entry> matching = new ArrayList<>();
            for (Entry entry : allWordEntries) {
                if (entry.words().isEmpty() || entry.words().contains(word)) {
                    matching.add(entry);
                }
            }
            wordMap.put(word, matching.toArray(Entry[]::new));
        }
        this.byWord = Map.copyOf(wordMap);
    }

    static Entry any(String name, Phase phase, Rule rule) {
        return new Entry(name, phase, ALL_KINDS, Set.of(), rule);
    }

    static Entry guard(String name, Phase phase, Guard guard) {
        return new Entry(name, phase, ALL_KINDS, Set.of(), (scan, i) -> {
            guard.check(scan, i);
            return SigPhraseScan.NOT_MINE;
        });
    }

    static Entry on(String name, Phase phase, Rule rule, SigToken.Kind first, SigToken.Kind... rest) {
        return new Entry(name, phase, Set.copyOf(EnumSet.of(first, rest)), Set.of(), rule);
    }

    static Entry onWords(String name, Phase phase, Rule rule, String... words) {
        return new Entry(name, phase, WORD_ONLY, Set.of(words), rule);
    }

    static Entry onWords(String name, Phase phase, Rule rule, Collection<String> words) {
        return new Entry(name, phase, WORD_ONLY, Set.copyOf(words), rule);
    }

    static Entry onWordsAnd(String name, Phase phase, Rule rule, Set<SigToken.Kind> extraKinds, String... words) {
        EnumSet<SigToken.Kind> kinds = EnumSet.copyOf(extraKinds);
        kinds.add(SigToken.Kind.WORD);
        return new Entry(name, phase, Set.copyOf(kinds), Set.of(words), rule);
    }

    static Entry onWordsAnd(String name, Phase phase, Rule rule, Set<SigToken.Kind> extraKinds,
                            Collection<String> words) {
        EnumSet<SigToken.Kind> kinds = EnumSet.copyOf(extraKinds);
        kinds.add(SigToken.Kind.WORD);
        return new Entry(name, phase, Set.copyOf(kinds), Set.copyOf(words), rule);
    }

    List<Entry> allEntries() {
        return entries;
    }

    Entry[] entriesFor(SigToken.Kind kind) {
        return byKind.get(kind);
    }

    Entry[] entriesFor(SigToken token) {
        if (token.kind() == SigToken.Kind.WORD) {
            return byWord.getOrDefault(token.word(), wordWildcards);
        }
        return byKind.get(token.kind());
    }

    Entry[] entriesForWord(String word) {
        return byWord.getOrDefault(word, wordWildcards);
    }

    Entry[] wildcardWordEntries() {
        return wordWildcards;
    }

    Set<String> indexedWords() {
        return byWord.keySet();
    }
}
