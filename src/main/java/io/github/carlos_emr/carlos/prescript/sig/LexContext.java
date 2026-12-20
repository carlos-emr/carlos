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

/**
 * What the lexer needs to know about a direction to decide what {@code ou}, {@code os},
 * {@code o.u.} and {@code o.s.} are: the French "or", an eye site, or a plain word (see
 * {@link SigLexer#tokenize(String, LexContext)}).
 *
 * @param eyeForm    boolean {@code true} when the drug form is an eye product, or when the text is a
 *                   step of a direction already read as an eye direction
 * @param eyeWording boolean {@code true} when the whole direction has eye wording ({@code eye},
 *                   {@code ophthalmic}, {@code ocular}, {@code drops}, {@code gtts}, {@code instill})
 * @param blankForm  boolean {@code true} when no drug form is known, so nothing says what the product is
 * @param siteSpelling boolean {@code true} when the whole direction writes an abbreviation that is not
 *                   a plain lower-case {@code ou} or {@code os} ({@code O.S.}, {@code Ou}, {@code o.u.}),
 *                   also outside the text being read ({@link SigLexer#hasSiteSpelling(String)})
 * @since 2026-12-20
 */
public record LexContext(boolean eyeForm, boolean eyeWording, boolean blankForm, boolean siteSpelling) {

    /**
     * A context whose direction writes no abbreviation other than a plain lower-case one.
     *
     * @param eyeForm    boolean see the record
     * @param eyeWording boolean see the record
     * @param blankForm  boolean see the record
     */
    public LexContext(boolean eyeForm, boolean eyeWording, boolean blankForm) {
        this(eyeForm, eyeWording, blankForm, false);
    }

    /** No product and no eye wording: an abbreviation is an eye site only when nothing else can say so. */
    public static final LexContext NONE = new LexContext(false, false, false);

    /**
     * Whether something other than the abbreviation itself makes the direction an eye direction.
     *
     * @return boolean {@code true} for an eye product or eye wording
     */
    public boolean eyeEvidence() {
        return eyeForm || eyeWording;
    }

    /**
     * This context with eye evidence: what a text is read with once something has made its
     * direction an eye direction (a capital eye site on a blank form), as a taper step of an eye
     * direction is read as on an eye product.
     *
     * @return LexContext this context with {@code eyeForm} set
     */
    public LexContext withEyeEvidence() {
        return eyeForm ? this : new LexContext(true, eyeWording, blankForm, siteSpelling);
    }
}
