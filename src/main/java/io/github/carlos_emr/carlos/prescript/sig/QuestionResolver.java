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

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Doubtful;

import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;

/**
 * Decides which question the prescriber has to answer about a direction that is in doubt.
 *
 * <p>Most doubts only withhold the quantity. Conflicting frequencies need clarification for any product.
 * Eye directions also require a clear site and number of drops.
 *
 * @since 2026-12-20
 */
final class QuestionResolver {

    private final SigTokens tokens;
    private final SigReading reading;
    private final Collection<Doubtful> doubts;

    /**
     * Decides for one direction.
     *
     * @param tokens  SigTokens the direction
     * @param reading SigReading what it says
     * @param doubts  Collection of Doubtful what stands in the way of a quantity
     */
    QuestionResolver(SigTokens tokens, SigReading reading, Collection<Doubtful> doubts) {
        this.tokens = tokens;
        this.reading = reading;
        this.doubts = doubts;
    }

    /**
     * The question that has to be answered before the directions are saved.
     *
     * @param product ProductForm the product's form
     * @return SigClarification the question, or {@code null}
     */
    SigClarification beforeSaving(ProductForm product) {
        if (has(SigDoubt.CONFLICTING_FREQUENCIES)) {
            return SigClarification.FREQUENCY;
        }
        // "5 drops PO BID", "2 drops to the big toenail": the drops are not for an eye
        boolean elsewhere = reading.onBody() || reading.routes().stream().anyMatch(route -> !route.equals("TOP."));
        boolean ambiguousOd = has(SigDoubt.RIGHT_EYE_OR_DAILY);
        boolean eyes = product.is(ProductForm.Trait.EYE)
                || !elsewhere && (product.is(ProductForm.Trait.DROPS) || ambiguousOd)
                || reading.steps().stream()
                .flatMap(step -> step.doses().stream()).anyMatch(dose -> isForAnEye(dose, product, elsewhere));
        if (!eyes) {
            return null;
        }
        if (ambiguousOd) {
            return SigClarification.OD;
        }
        boolean total = has(SigDoubt.DISPENSED_DIFFERS) && reading.hasCountOf(DoseUnit.DROP);
        boolean most = (has(SigDoubt.OVER_MAXIMUM) || has(SigDoubt.DOSE_OVER_MAXIMUM))
                && reading.maxima().stream().anyMatch(maximum -> maximum.unit() == DoseUnit.DROP);
        if (total || most) {
            // "1 drop OU BID x 7 days (30 drops total)", "1 drop OU QID x 7 days, maximum 2 drops daily"
            return SigClarification.COURSE;
        }
        return doubts.stream().map(doubt -> doubt.why().eyeQuestion()).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
    }

    /**
     * A question about numbers that contradict each other: a range from high to low, or an order for the pharmacy that
     * is not what the course comes to.
     *
     * @return SigClarification the question, or {@code null}
     */
    SigClarification aboutNumbers() {
        if (has(SigDoubt.REVERSED_RANGE)) {
            return SigClarification.REVERSED_BOUNDS;
        }
        return has(SigDoubt.DISPENSED_DIFFERS)
                && !DispenseCountParser.ordered(tokens, DispenseCountParser.Evidence.DISPENSING_DISCREPANCY).isEmpty()
                ? SigClarification.DISPENSING : null;
    }

    /** Whether a dose goes into an eye, or may do so: drops that no word and no form says are for another place. */
    private static boolean isForAnEye(SigReading.TimedDose dose, ProductForm product, boolean elsewhere) {
        return dose.site() != null ? dose.site().organ() == Site.Organ.EYE
                : dose.dose() != null && dose.dose().unit() == DoseUnit.DROP && !product.is(ProductForm.Trait.EAR)
                && !elsewhere;
    }

    private boolean has(SigDoubt why) {
        return doubts.stream().anyMatch(doubt -> doubt.why() == why);
    }
}
