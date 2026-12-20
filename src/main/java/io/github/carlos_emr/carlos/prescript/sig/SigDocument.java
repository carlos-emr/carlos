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

import java.util.List;
import java.util.Objects;

/**
 * What the front end of one parse produced from a direction (or from one taper step parsed as its
 * own direction), computed once by {@code SigParser}: the administration text, whether the
 * direction is read as an eye direction, and its taper steps with their dosing clauses.
 *
 * <p>The document holds two whole-text views, because the parse has always read two texts:
 * <ul>
 *   <li>{@link #written()}: the administration text as written. Its taper segments are
 *       {@link #steps()}; the eye context, the schedule questions of the steps, the taper and
 *       unit-dose readings, the save blocker and the withheld suggestion read it.</li>
 *   <li>{@link #reading()}: the same text with written fractions as numbers
 *       ({@code one and a half} as {@code 1 1/2}), which is {@link #administration()}. The
 *       single-step reading (schedule, dose, course, sites) reads it, and every offset it reports
 *       indexes this one string.</li>
 * </ul>
 * Rewriting fractions changes what some questions answer (the non-uniform suggestion marker reads
 * {@code and one half tablet} as written), so the views are not interchangeable. What each word is, an eye site, the
 * French "or" or a plain word, is not one of those questions: it is read once, by the lexer, from
 * {@link #administration()} ({@link #tokens()}), and both views carry the one answer (a French
 * {@code ou} is written {@code or} in both, and each step's eye sites are the lexer's). When the text
 * holds no written fraction both views are the same step.
 *
 * <p>Where each sentence and clause ends is decided once too, by the clause splitter: each step's
 * later-sentence dose and first sentence break ({@link SigStep#doseSentenceBreak()}) and the
 * classified {@link #clauses()} of the directions are read here, never again by a later stage.
 *
 * @param source         SigText the directions the document was read from
 * @param administration String the administration text with written fractions as numbers, and each
 *                       French {@code ou} the lexer read as {@code or} written {@code or}; the text
 *                       of {@link #reading()}
 * @param tokens         List&lt;SigToken&gt; the tokens of {@code administration}, from one lexer pass
 * @param eyeContext     boolean {@code true} when ophthalmic rules apply
 * @param steps          List&lt;SigStep&gt; the taper segments of {@link #written()}, in reading order,
 *                       numbered from {@code 1}; one step when the text holds no taper join
 * @param written        SigStep the administration text as written, read as one step
 * @param reading        SigStep {@code administration}, read as one step
 * @param clauseContext  LexContext the context the words of this document's clauses are read in, and
 *                       of the taper steps parsed as documents of their own, decided once per
 *                       document so no step rebuilds it
 * @param clauses        List&lt;SigClause&gt; the classified clauses of {@code source}'s normal form,
 *                       each holding the words the lexer read there in {@code clauseContext}
 * @since 2026-12-20
 */
public record SigDocument(SigText source, String administration, List<SigToken> tokens, boolean eyeContext,
        List<SigStep> steps, SigStep written, SigStep reading, LexContext clauseContext, List<SigClause> clauses) {

    /**
     * Copies {@code tokens}, {@code steps} and {@code clauses}, and checks that {@code reading} reads
     * {@code administration}.
     *
     * @throws NullPointerException     when any component is {@code null}
     * @throws IllegalArgumentException when {@code steps} is empty or {@code reading} does not read
     *                                  {@code administration}
     */
    public SigDocument {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(administration, "administration");
        Objects.requireNonNull(clauseContext, "clauseContext");
        Objects.requireNonNull(written, "written");
        Objects.requireNonNull(reading, "reading");
        tokens = List.copyOf(tokens);
        steps = List.copyOf(steps);
        clauses = List.copyOf(clauses);
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("a document has at least one step");
        }
        if (!administration.equals(reading.text())) {
            throw new IllegalArgumentException("the reading must read the administration text");
        }
    }

    /**
     * Whether the written administration text holds a taper join ({@code then}, {@code followed by}).
     *
     * @return boolean {@code true} when there are two or more segments
     */
    public boolean hasTaperJoin() {
        return steps.size() > 1;
    }

    /**
     * Whether the direction states two or more dosing steps: two or more segments, unless the only
     * second segment closes the course ({@code 1 tab OD x 7 days then stop}).
     *
     * @return boolean {@code true} for a multi-step course
     */
    public boolean hasMultipleDosingSteps() {
        return steps.size() > 2 || (steps.size() == 2 && !steps.get(1).endMarker());
    }

    /**
     * The dosing segments: every step but a closing end marker after the first.
     *
     * @return List&lt;SigStep&gt; the steps that state a dose
     */
    public List<SigStep> dosingSteps() {
        int count = steps.size();
        return count > 1 && steps.get(count - 1).endMarker() ? steps.subList(0, count - 1) : steps;
    }
}
