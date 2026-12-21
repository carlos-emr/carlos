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

import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyeDoseClause;

import java.util.List;
import java.util.Objects;

/**
 * One text a parse reads as a dosing step, with the views of it that the clause splitter derives,
 * computed once by {@code SigParser} so that no later stage splits the text again.
 *
 * <p>A step is usually one taper segment of a {@link SigDocument} ({@code 1 tab BID x 7 days}
 * of {@code 1 tab BID x 7 days then 1 tab OD x 7 days}). A document also reads its whole
 * administration text as one step (index {@code 0}); such a text may hold a taper join, so its
 * eye-dose clause is read from its first segment, as the eye reading has always read it.
 *
 * <p>Every offset a schedule or dose reading of this step reports indexes {@link #text()} or a
 * clause of it ({@link #dosing()}, {@link #eyeDose()}), never another string.
 *
 * @param index                 int position of the step in its document, from {@code 1}; {@code 0} for
 *                              a whole administration text read as one step
 * @param text                  String the step's text
 * @param dosing                String the dosing clause of {@code text} (supply notes, monitoring and
 *                              non-dosing clauses set aside)
 * @param eyeDose               EyeDoseClause the eye-dose clause of the first segment of {@code text}:
 *                              its dosing clause with an opposite-eye warning and a trailing course drop
 *                              count set aside
 * @param endMarker             boolean {@code true} when the step only closes a course ({@code stop},
 *                              {@code d/c})
 * @param doseSentenceBreak     int where the first sentence of {@code dosing} ends when a later sentence
 *                              of it adds a dose, else {@code -1}
 * @param eyeDoseSentenceBreak  int where the first sentence of the eye-dose clause ends when a later
 *                              sentence of it adds a dose, else {@code -1}: the question an eye
 *                              direction's schedule asks of the clause it reads
 * @param eyeSites              List&lt;SigToken&gt; the {@link SigToken.Kind#EYE_SITE} tokens the lexer
 *                              read in {@code text}, in reading order, their spans indexing {@code text}
 * @since 2026-12-20
 */
public record SigStep(int index, String text, String dosing, EyeDoseClause eyeDose,
        boolean endMarker, int doseSentenceBreak, int eyeDoseSentenceBreak, List<SigToken> eyeSites) {

    /**
     * Ensures no text is {@code null}, and copies {@code eyeSites}.
     *
     * @throws NullPointerException when {@code text}, {@code dosing}, {@code eyeDose} or {@code eyeSites} is {@code null}
     */
    public SigStep {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(dosing, "dosing");
        Objects.requireNonNull(eyeDose, "eyeDose");
        eyeSites = List.copyOf(Objects.requireNonNull(eyeSites, "eyeSites"));
    }

    /**
     * The eye sites written in {@code clause}, a clause of {@link #text()} that starts where it
     * starts ({@link #dosing()}, the eye-dose clause, a first sentence, or one of them with a
     * region set aside as spaces): every site that ends inside the clause and still stands there.
     *
     * @param clause String a clause of {@link #text()} with the same offsets
     * @return List&lt;SigToken&gt; the eye sites of {@code clause}, in reading order
     */
    public List<SigToken> eyeSitesIn(String clause) {
        return SigToken.standingIn(eyeSites, clause);
    }

    /**
     * The clause a schedule of this step is read from: the eye-dose clause for an eye direction,
     * else the dosing clause.
     *
     * @param eyeContext boolean {@code true} when ophthalmic rules apply
     * @return String the clause the schedule reads
     */
    public String scheduleDosing(boolean eyeContext) {
        return eyeContext ? eyeDose.text() : dosing;
    }

    /**
     * Whether a later sentence of the clause the schedule reads ({@link #scheduleDosing(boolean)})
     * adds a dose, so no single frequency can be read.
     *
     * @param eyeContext boolean {@code true} when ophthalmic rules apply
     * @return boolean {@code true} when {@link #scheduleSentenceBreak(boolean)} is a break
     */
    public boolean scheduleHasLaterSentenceDose(boolean eyeContext) {
        return scheduleSentenceBreak(eyeContext) >= 0;
    }

    /**
     * Where the first sentence of the clause the schedule reads ({@link #scheduleDosing(boolean)})
     * ends, when a later sentence of that clause adds a dose.
     *
     * @param eyeContext boolean {@code true} when ophthalmic rules apply
     * @return int {@link #eyeDoseSentenceBreak()} for an eye direction, else {@link #doseSentenceBreak()};
     *         {@code -1} when no later sentence adds a dose
     */
    public int scheduleSentenceBreak(boolean eyeContext) {
        return eyeContext ? eyeDoseSentenceBreak : doseSentenceBreak;
    }
}
