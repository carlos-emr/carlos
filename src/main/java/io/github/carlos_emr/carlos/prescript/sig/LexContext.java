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

/**
 * What the lexer needs to know about a direction to decide what {@code ou}, {@code os},
 * {@code o.u.} and {@code o.s.} are: the French "or", an eye site, or a plain word (see
 * {@link SigLexer#tokenize(String, LexContext)}).
 *
 * <p>The lexer makes two decisions, and each has one definition of eye evidence:
 * <ul>
 *   <li><b>Is an {@code OU} that is not all lower case, between two amounts, the French "or"?</b>
 *       Not when the text being read is ophthalmic ({@link #ophthalmic()}): an eye product, a step
 *       of an eye direction, or eye wording in the text being read. Eye wording outside that text (a
 *       supply note, a label) does not count: the base parser asked the administration text only
 *       before it wrote the alternative as {@code or}.</li>
 *   <li><b>Is a spelling an eye site or a plain word?</b> An eye site when anything in the direction
 *       says so ({@link #eyeEvidence()}): an eye product, or eye wording anywhere in the direction,
 *       also outside the text being read. The base parser read every spelling as a route on every
 *       product; reading it as a word needs a direction with nothing ophthalmic in it.</li>
 * </ul>
 *
 * @param eyeForm    boolean {@code true} when the drug form is an eye product, or when the text is a
 *                   step of a direction already read as an eye direction
 * @param eyeWording boolean {@code true} when the text being read, the administration text, has eye
 *                   wording ({@code eye}, {@code ophthalmic}, {@code ocular}, {@code drops},
 *                   {@code gtts}, {@code instill})
 * @param blankForm  boolean {@code true} when no drug form is known, so nothing says what the product is
 * @param siteSpelling boolean {@code true} when the whole direction writes an abbreviation that is not
 *                   a plain lower-case {@code ou} or {@code os} ({@code O.S.}, {@code Ou}, {@code o.u.}),
 *                   also outside the text being read ({@link SigLexer#hasSiteSpelling(String)})
 * @param eyeWordingElsewhere boolean {@code true} when the direction has eye wording outside the text
 *                   being read: in a supply note or a label the administration text leaves out, or,
 *                   for a taper step, anywhere in the direction the step belongs to
 * @since 2026-12-20
 */
public record LexContext(boolean eyeForm, boolean eyeWording, boolean blankForm, boolean siteSpelling,
        boolean eyeWordingElsewhere) {

    /**
     * A context whose direction has no eye wording outside the text being read.
     *
     * @param eyeForm      boolean see the record
     * @param eyeWording   boolean see the record
     * @param blankForm    boolean see the record
     * @param siteSpelling boolean see the record
     */
    public LexContext(boolean eyeForm, boolean eyeWording, boolean blankForm, boolean siteSpelling) {
        this(eyeForm, eyeWording, blankForm, siteSpelling, false);
    }

    /**
     * A context whose direction writes no abbreviation other than a plain lower-case one, and has
     * no eye wording outside the text being read.
     *
     * @param eyeForm    boolean see the record
     * @param eyeWording boolean see the record
     * @param blankForm  boolean see the record
     */
    public LexContext(boolean eyeForm, boolean eyeWording, boolean blankForm) {
        this(eyeForm, eyeWording, blankForm, false, false);
    }

    /** No product and no eye wording: an abbreviation is an eye site only when nothing else can say so. */
    public static final LexContext NONE = new LexContext(false, false, false);

    /**
     * Whether the text being read is ophthalmic, so an {@code OU} that is not all lower case keeps
     * its eye site between two amounts ({@code 1 OU 2 drops}): the first decision of the record.
     *
     * @return boolean {@code true} for an eye product, a step of an eye direction, or eye wording in
     *         the text being read
     */
    public boolean ophthalmic() {
        return eyeForm || eyeWording;
    }

    /**
     * Whether something other than the abbreviation itself says the abbreviations of the direction
     * are eye sites, not plain words: the second decision of the record.
     *
     * @return boolean {@code true} for an eye product, a step of an eye direction, or eye wording
     *         anywhere in the direction
     */
    public boolean eyeEvidence() {
        return eyeForm || eyeWording || eyeWordingElsewhere;
    }

    /**
     * Whether the direction has eye wording anywhere, in the text being read or outside it: what a
     * taper step is told of the direction it belongs to.
     *
     * @return boolean {@code true} when eye wording is written anywhere in the direction
     */
    public boolean directionEyeWording() {
        return eyeWording || eyeWordingElsewhere;
    }

    /**
     * This context read as on an eye product: what a text is read with once its direction is read
     * as an eye direction, or once the direction's abbreviations are eye sites. Every spelling is
     * then an eye site, and only a lower-case {@code ou} between two amounts is "or", as the base
     * lexer read the clauses of every direction.
     *
     * @return LexContext this context with {@code eyeForm} set
     */
    public LexContext withEyeEvidence() {
        return eyeForm ? this : new LexContext(true, eyeWording, blankForm, siteSpelling, eyeWordingElsewhere);
    }
}
