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
package io.github.carlos_emr.carlos.clinical.summary;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the excerpt a summary point quotes in the document's text (offline; nothing here calls a model).
 *
 * <p>The match is exact, as it always was: same case, same spelling, same white space. One thing is looked past,
 * and only on the document's side: a word a PDF broke at the end of a line ("Placehold-" then "er"). The
 * document's text is only compared this way, never changed, so a clinical compound that a line end falls in
 * ("amoxicillin-" then "clavulanate") keeps the hyphen it has. The excerpt is read two ways after a plain match
 * fails:
 * <ol>
 * <li>with the hyphen and the one line break left out ("Placeholder"), the way a model reads a half word;</li>
 * <li>with only the line break left out ("amoxicillin-clavulanate"), the way a model copies a compound.</li>
 * </ol>
 * A split counts only when a letter, a hyphen (or U+2010), optional spaces, ONE line break, optional spaces and a
 * lowercase letter follow each other (the hyphen may also be U+2010, and the break may be CRLF): a range ("3.5-" then "5.0"), a hyphen before a capital ("Smith-" then
 * "Jones") and a hyphen before a blank line are never dropped, and a hyphen inside a line is never dropped.
 * A soft hyphen (U+00AD) only marks where a word may break and is never part of a word, so it is looked past
 * wherever it is, as in the myCarlos locator.
 *
 * <p>This is the same rule as the myCarlos quote locator ({@code quote_locate.rs}), kept simpler because CARLOS
 * compares exactly. It cannot repair what the extractor itself got wrong: a page whose columns were read
 * line by line puts another column's words after the hyphen, and then nothing is adjacent to find.
 */
final class DocumentSummaryExcerpt {

    /** Where an excerpt is: {@code [start, end)} in the document, and whether a line-end split was looked past. */
    record Place(int start, int end, boolean lookedPast) {}

    private static final Pattern LINE_END_HYPHEN =
            Pattern.compile("\\p{IsAlphabetic}([-\u2010])[ \\t]*\\r?\\n[ \\t]*(?=\\p{IsLowercase})");

    /**
     * A plain wrap: ONE line break with only spaces or tabs around it, between two characters that are not white
     * space. A blank line (two breaks) never matches, so a paragraph, a list item after a blank line or a table row
     * separated by one is not joined.
     */
    private static final Pattern WRAP = Pattern.compile("(?<=\\S)[ \\t]*\\r?\\n[ \\t]*(?=\\S)");

    private static final char SOFT_HYPHEN = '­';

    private DocumentSummaryExcerpt() {}

    /** Whether {@code excerpt} is in {@code source}, exactly or across a word the document broke at a line end. */
    static boolean isIn(String source, String excerpt) {
        return locate(source, excerpt) != null;
    }

    /** The first place of {@code excerpt} in {@code source}, plain first, or null. A blank excerpt is never found. */
    static Place locate(String source, String excerpt) {
        if (excerpt.isEmpty()) return null;
        for (int at = source.indexOf(excerpt); at >= 0; at = source.indexOf(excerpt, at + 1)) {
            if (wholeWords(source, excerpt, at, at + excerpt.length())) return new Place(at, at + excerpt.length(), false);
        }
        List<int[]> splits = splits(source);
        List<int[]> wraps = wraps(source);
        if (splits.isEmpty() && wraps.isEmpty() && source.indexOf(SOFT_HYPHEN) < 0) return null;
        Place dropped = find(source, excerpt, splits, wraps, true, false);
        if (dropped != null) return dropped;
        Place compound = find(source, excerpt, splits, wraps, false, false);
        if (compound != null) return compound;
        // Last, a quote that runs across a plain line wrap: the document's single line breaks are read as one space,
        // and so are the excerpt's own (a model copying wrapped text writes a space or a break there).
        if (wraps.isEmpty() && splits.isEmpty()) return null;
        String reading = WRAP.matcher(excerpt).replaceAll(" ");
        Place wrapped = find(source, reading, splits, wraps, true, true);
        return wrapped != null ? wrapped : find(source, reading, splits, wraps, false, true);
    }

    /** Each plain wrap as {@code [start, end)}: the white space around one line break. */
    private static List<int[]> wraps(String source) {
        List<int[]> found = new ArrayList<>();
        Matcher matcher = WRAP.matcher(source);
        while (matcher.find()) found.add(new int[] {matcher.start(), matcher.end()});
        return found;
    }

    /** Each split as {@code [hyphen, resume)}: where the hyphen is and where the next word starts. */
    private static List<int[]> splits(String source) {
        List<int[]> found = new ArrayList<>();
        Matcher matcher = LINE_END_HYPHEN.matcher(source);
        while (matcher.find()) found.add(new int[] {matcher.start(1), matcher.end()});
        return found;
    }

    /** Searches a view of the source without the split's break (and, when asked, its hyphen), mapped back. */
    private static Place find(String source, String excerpt, List<int[]> splits, List<int[]> wraps,
                              boolean dropHyphen, boolean wrapToSpace) {
        StringBuilder view = new StringBuilder(source.length());
        int[] origin = new int[source.length()];
        int next = 0;
        int nextWrap = 0;
        for (int i = 0; i < source.length(); i++) {
            // A soft hyphen only marks where a word may break; it is never part of a word, so a model's copy has none.
            if (source.charAt(i) == SOFT_HYPHEN) continue;
            while (next < splits.size() && splits.get(next)[1] <= i) next++;
            if (next < splits.size()) {
                int[] split = splits.get(next);
                if (i >= split[0] && i < split[1] && (dropHyphen || i > split[0])) continue;
            }
            if (wrapToSpace) {
                while (nextWrap < wraps.size() && wraps.get(nextWrap)[1] <= i) nextWrap++;
                if (nextWrap < wraps.size()) {
                    int[] wrap = wraps.get(nextWrap);
                    if (i >= wrap[0] && i < wrap[1]) {
                        // The whole white space around the break becomes one space, placed at its first character.
                        if (i == wrap[0]) {
                            origin[view.length()] = i;
                            view.append(' ');
                        }
                        continue;
                    }
                }
            }
            origin[view.length()] = i;
            view.append(source.charAt(i));
        }
        for (int at = view.indexOf(excerpt); at >= 0; at = view.indexOf(excerpt, at + 1)) {
            int start = origin[at];
            int end = origin[at + excerpt.length() - 1] + 1;
            if (wholeWords(source, excerpt, start, end)) return new Place(start, end, true);
        }
        return null;
    }

    /** The shortest white-space-free token whose edges are exempt from the word-boundary rule (see {@link #wholeWords}). */
    static final int LONG_TOKEN_EXEMPT_LENGTH = 400;

    /**
     * Whether an excerpt found at {@code [start, end)} neither starts nor ends in the middle of a word: its first
     * character is not a letter or digit that follows a letter or digit of the document, and likewise at its end
     * (a partial word such as "no hypo" inside "no hypoglycaemia" can say something the document does not). One
     * exemption: an edge inside a white-space-free token of {@link #LONG_TOKEN_EXEMPT_LENGTH} or more characters is
     * not checked, because that is where the host's own 800-unit passage cut falls when a passage has no space or
     * line break to cut at ({@code document_summary.source_passages}), and the host's passage, with the short tail
     * the cut leaves, must still be found. The same rule is kept in {@code document_summary.excerpt_in}, and both
     * read {@code tests/fixtures/excerpt-boundary-cases.json}.
     */
    static boolean wholeWords(String source, String excerpt, int start, int end) {
        if (start > 0 && Character.isLetterOrDigit(source.charAt(start - 1))
                && Character.isLetterOrDigit(source.charAt(start)) && !inLongToken(source, start)) return false;
        return !(end < source.length() && Character.isLetterOrDigit(source.charAt(end))
                && Character.isLetterOrDigit(source.charAt(end - 1)) && !inLongToken(source, end));
    }

    /** Whether the white-space-free run of characters through {@code index} is at least the exemption length. */
    private static boolean inLongToken(String source, int index) {
        int left = index;
        while (left > 0 && index - left < LONG_TOKEN_EXEMPT_LENGTH && !Character.isWhitespace(source.charAt(left - 1))) left--;
        int right = index;
        while (right < source.length() && right - left < LONG_TOKEN_EXEMPT_LENGTH
                && !Character.isWhitespace(source.charAt(right))) right++;
        return right - left >= LONG_TOKEN_EXEMPT_LENGTH;
    }
}
