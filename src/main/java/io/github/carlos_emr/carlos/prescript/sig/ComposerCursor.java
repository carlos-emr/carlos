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

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;

import java.util.List;

/**
 * Tracks the lookahead window and preceding connector while {@link SigStepComposer} walks phrases
 * in written order.
 *
 * @since 2026-12-25
 */
final class ComposerCursor {

    /** What stands before the phrase being read. */
    private Link link = Link.NONE;
    private SigText.Span boundary;
    /** A verb such as {@code take} stands before the phrase being read. */
    private boolean afterVerb;
    private SigPhrase before;
    private SigPhrase next;
    /** The phrases after the one being read. */
    private List<SigPhrase> following = List.of();

    void moveTo(List<SigPhrase> phrases, int index) {
        following = phrases.subList(index + 1, phrases.size());
        next = following.isEmpty() ? null : following.getFirst();
    }

    void join(SigPhrase.Joint joint) {
        link = link.and(joint.link());
        if (joint.boundary() != null) {
            boundary = joint.boundary();
        }
    }

    SigText.Span boundary() {
        return boundary;
    }

    void markAfterVerb() {
        afterVerb = true;
    }

    void advance(SigPhrase phrase) {
        link = Link.NONE;
        boundary = null;
        afterVerb = false;
        before = phrase;
    }

    Link link() {
        return link;
    }

    boolean isAfterVerb() {
        return afterVerb;
    }

    SigPhrase before() {
        return before;
    }

    SigPhrase next() {
        return next;
    }

    List<SigPhrase> following() {
        return following;
    }

    /** Whether only joints remain after the current phrase. */
    boolean onlyJointsFollow() {
        return following.stream().allMatch(SigPhrase.Joint.class::isInstance);
    }

    /** The next phrase of a kind, or {@code null} when another dose or step comes first. */
    <T extends SigPhrase> T beforeNextDose(Class<T> kind) {
        for (SigPhrase phrase : following) {
            boolean then = phrase instanceof SigPhrase.Joint joint && joint.link() == Link.THEN;
            if (kind.isInstance(phrase) || then || phrase instanceof Dose || phrase instanceof SigPhrase.DayHeader) {
                return kind.isInstance(phrase) ? kind.cast(phrase) : null;
            }
        }
        return null;
    }
}
