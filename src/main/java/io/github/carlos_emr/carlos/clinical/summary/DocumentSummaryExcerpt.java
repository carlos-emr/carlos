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

    private static final char SOFT_HYPHEN = '­';

    private DocumentSummaryExcerpt() {}

    /** Whether {@code excerpt} is in {@code source}, exactly or across a word the document broke at a line end. */
    static boolean isIn(String source, String excerpt) {
        return locate(source, excerpt) != null;
    }

    /** The first place of {@code excerpt} in {@code source}, plain first, or null. A blank excerpt is never found. */
    static Place locate(String source, String excerpt) {
        if (excerpt.isEmpty()) return null;
        int at = source.indexOf(excerpt);
        if (at >= 0) return new Place(at, at + excerpt.length(), false);
        List<int[]> splits = splits(source);
        if (splits.isEmpty() && source.indexOf(SOFT_HYPHEN) < 0) return null;
        Place dropped = find(source, excerpt, splits, true);
        return dropped != null ? dropped : find(source, excerpt, splits, false);
    }

    /** Each split as {@code [hyphen, resume)}: where the hyphen is and where the next word starts. */
    private static List<int[]> splits(String source) {
        List<int[]> found = new ArrayList<>();
        Matcher matcher = LINE_END_HYPHEN.matcher(source);
        while (matcher.find()) found.add(new int[] {matcher.start(1), matcher.end()});
        return found;
    }

    /** Searches a view of the source without the split's break (and, when asked, its hyphen), mapped back. */
    private static Place find(String source, String excerpt, List<int[]> splits, boolean dropHyphen) {
        StringBuilder view = new StringBuilder(source.length());
        int[] origin = new int[source.length()];
        int next = 0;
        for (int i = 0; i < source.length(); i++) {
            // A soft hyphen only marks where a word may break; it is never part of a word, so a model's copy has none.
            if (source.charAt(i) == SOFT_HYPHEN) continue;
            while (next < splits.size() && splits.get(next)[1] <= i) next++;
            if (next < splits.size()) {
                int[] split = splits.get(next);
                if (i >= split[0] && i < split[1] && (dropHyphen || i > split[0])) continue;
            }
            origin[view.length()] = i;
            view.append(source.charAt(i));
        }
        int at = view.indexOf(excerpt);
        if (at < 0) return null;
        return new Place(origin[at], origin[at + excerpt.length() - 1] + 1, true);
    }
}
