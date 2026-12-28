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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the number of tablets or capsules that the directions order the pharmacy to dispense
 * ({@code dispense 30 tablets}) and checks a proposed quantity against it.
 *
 * <p>Only a complete order counts: {@code dispense 7 tablets weekly} and {@code dispense 2 tablets for travel} say
 * something else than how many are supplied in all.
 *
 * @since 2026-12-20
 */
public final class DispenseCountParser {

    enum Evidence {
        TEXT_ONLY, DISPENSING_DISCREPANCY, COUNTED_COURSE
    }

    private DispenseCountParser() {
    }

    /**
     * Whether the directions order another number of tablets or capsules than the proposed one.
     *
     * <p>Directions that are too long to read never conflict: this check runs before a prescription is issued and must
     * not block it (owner decision D3).
     *
     * @param written  String the directions, possibly {@code null}
     * @param proposed BigDecimal the proposed quantity, or {@code null}
     * @param unit     String the unit recorded for the quantity, or {@code null} for a bare number
     * @return boolean {@code true} when an ordered count differs
     */
    public static boolean conflicts(String written, BigDecimal proposed, String unit) {
        SigText text = SigText.of(written);
        if (proposed == null || text.tooLong() || unit != null && !unit.isBlank()
                && !isCounted(DoseUnit.of(SigLexer.tokenize(unit).at(0).word()))) {
            return false;
        }
        List<ExactAmount> counts = ordered(SigLexer.tokenize(text.text()), Evidence.TEXT_ONLY);
        if (counts.isEmpty()) {
            return false;
        }
        ExactAmount quantity = proposed.signum() == 0 ? ExactAmount.ZERO : ExactAmount.ofBounded(proposed);
        if (quantity == null) {
            return true;
        }
        return counts.stream().anyMatch(count -> !count.sameValue(quantity));
    }

    /**
     * A confirmed tablet course supplies the missing unit in "Dispense 60" or "#60".
     * A fractional Qty label may introduce the dose itself. Only ask about it when the parser
     * has independently established a dispensing discrepancy.
     *
     * @param tokens SigTokens the directions
     * @param evidence Evidence available from parsing the course
     * @return List of ExactAmount the numbers in written order
     */
    static List<ExactAmount> ordered(SigTokens tokens, Evidence evidence) {
        boolean courseConfirmsUnit = evidence == Evidence.COUNTED_COURSE;
        List<ExactAmount> counts = new ArrayList<>();
        for (int i = 0; !tokens.isEnd(i); i++) {
            if (!isOrderLabel(tokens, i)
                    && !(courseConfirmsUnit && tokens.is(i, "#"))) {
                continue;
            }
            int count = tokens.skip(i + 1, ".", ":");
            if (!tokens.isNumber(count) || evidence != Evidence.DISPENSING_DISCREPANCY
                    && SupplyParser.isFractionalDose(tokens, i, tokens.at(count).value())) {
                continue;
            }
            boolean counted = isCounted(DoseUnit.of(tokens.at(count + 1).word()));
            if ((counted || courseConfirmsUnit) && isComplete(tokens, counted ? count + 2 : count + 1)) {
                counts.add(tokens.at(count).value());
            }
        }
        return counts;
    }

    private static boolean isOrderLabel(SigTokens tokens, int i) {
        return tokens.is(i, "dispense", "dispensed", "disp", "mitte", "qty", "quantity");
    }

    /** Require one counted order with the numeric refill qualifier already recognized by isComplete. */
    static boolean matchesRefillOrder(SigTokens tokens, ExactAmount amount, int repeats) {
        int count = -1;
        int refill = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (isOrderLabel(tokens, i)) {
                if (count >= 0) return false;
                count = tokens.skip(i + 1, ".", ":");
            }
            if (tokens.in(i, SigVocabulary.REFILLS) || tokens.is(i, "repeat")) {
                if (refill >= 0) return false;
                refill = i;
            }
        }
        // "Dispense 30 tablets with 2 refills" or "Qty: 30 caps, 2 repeats".
        return count >= 0 && refill == count + 4 && tokens.isNumber(count)
                && amount.sameValue(tokens.at(count).value()) && isCounted(DoseUnit.of(tokens.at(count + 1).word()))
                && tokens.is(count + 2, ",", "(", "with", "and") && isComplete(tokens, count + 2)
                && tokens.isNumber(refill - 1)
                && tokens.at(refill - 1).value().wholeValue() == repeats && endsCount(tokens, refill + 1);
    }

    private static boolean isCounted(DoseUnit.Written unit) {
        return unit != null && (unit.unit() == DoseUnit.TABLET || unit.unit() == DoseUnit.CAPSULE);
    }

    /** {@code for 7 days} and {@code , 1 refill} may follow the number of tablets that are supplied in all. */
    private static boolean isComplete(SigTokens tokens, int next) {
        // A terminal qualifier closes the count. A period of supply such as "only per week" does not.
        if (tokens.is(next, "only")) {
            return endsCount(tokens, next + 1);
        }
        if (tokens.is(next, "x") && tokens.is(next + 1, "0")
                || tokens.is(next, "in") && tokens.is(next + 1, "total")) {
            return endsCount(tokens, next + 2);
        }
        if (tokens.is(next, ",", "(", "with", "and")) {
            boolean no = tokens.is(next + 1, "no");
            return (no || tokens.isNumber(next + 1)) && tokens.is(next + 2, "repeat", "repeats", "refill", "refills")
                    || no && tokens.is(next + 2, "substitution", "substitutions", "subs") && endsCount(tokens, next + 3);
        }
        return endsCount(tokens, next) || tokens.is(next, "total")
                || tokens.is(next, "for") && tokens.isNumber(next + 1);
    }

    private static boolean endsCount(SigTokens tokens, int next) {
        return tokens.isEnd(next) || tokens.is(next, ")", ".", ";", "\n");
    }
}
