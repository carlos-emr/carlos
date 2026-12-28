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

import io.github.carlos_emr.carlos.prescript.sig.SigReading.TimedDose;

import java.util.Collection;
import java.util.List;

/**
 * Decides which route is saved with a prescription.
 *
 * <p>Only typed abbreviations are saved, in the letters that were typed: {@code po} stays {@code po}. Words such as
 * {@code by mouth} mean the same, but the card has never saved a route for them, except beside {@code OD}, where they
 * show that it means once a day. The eye that is treated is saved as {@code OD}, {@code OS} or {@code OU}, however it
 * is written.
 *
 * @since 2026-12-20
 */
final class RouteResolver {

    /** The abbreviations that are saved. When a direction has two of them, the first in this list counts. */
    private static final List<String> SAVED = List.of("po", "sl", "im", "sc", "patch", "top", "inh", "supp");

    private final SigTokens tokens;
    private final SigReading reading;
    private final Collection<SigPhrase.Doubtful> doubts;

    /**
     * Decides for one direction.
     *
     * @param tokens  SigTokens the direction
     * @param reading SigReading what it says
     * @param doubts  Collection of Doubtful what is not certain about it
     */
    RouteResolver(SigTokens tokens, SigReading reading, Collection<SigPhrase.Doubtful> doubts) {
        this.tokens = tokens;
        this.reading = reading;
        this.doubts = doubts;
    }

    /**
     * The route to save.
     *
     * @return String the route, or empty when none is written
     */
    String route() {
        // The legacy abbreviation order applies within a step. A route from another
        // step must never be paired with the opening dose and frequency.
        if (reading.hasDifferentRoutes()) {
            return "";
        }
        for (String code : SAVED) {
            String typed = isNamed(code) ? typed(code) : "";
            if (!typed.isEmpty()) {
                return typed;
            }
        }
        return treatedEye();
    }

    /** Whether the word was read as a route or as the unit of a dose, and not in a note. */
    private boolean isNamed(String code) {
        return switch (code) {
            case "patch" -> hasUnit(DoseUnit.PATCH);
            case "supp" -> hasUnit(DoseUnit.SUPPOSITORY);
            case "top" -> reading.routes().contains("TOP.");
            default -> reading.routes().stream().anyMatch(route -> SigText.sameAscii(route, code));
        };
    }

    private boolean hasUnit(DoseUnit unit) {
        return reading.steps().stream().flatMap(step -> step.doses().stream())
                .anyMatch(dose -> dose.dose() != null && dose.dose().unit() == unit);
    }

    /** The abbreviation in the letters that were typed; empty when only words name the route. */
    private String typed(String code) {
        int i = positionOf(code);
        if (tokens.isEnd(i)) {
            boolean settlesOd = !tokens.isEnd(positionOf("od"));                   // "by mouth OD"
            return code.equals("po") && (settlesOd || tokens.is(positionOf("per") + 1, "os")) ? "PO" : "";
        }
        String text = tokens.at(i).text();
        // without its dot "top" is an ordinary word
        if (code.equals("top")) {
            return text.endsWith(".") ? text : tokens.is(i + 1, ".") ? text + "." : "";
        }
        return SigText.sameAscii(text, code) ? text : SigText.asciiUpper(code);    // "p.o."
    }

    private int positionOf(String word) {
        int i = 0;
        while (!tokens.isEnd(i) && !tokens.is(i, word)) {
            i++;
        }
        return i;
    }

    /**
     * The eye all doses go into that the course opens with; empty when they differ in amount or
     * when the eye is not certain.
     */
    private String treatedEye() {
        SigReading.Step first = reading.opening();
        boolean unread = first.doses().size() == 1 && first.doses().getFirst().dose() == null;
        boolean unclear = doubts.stream().map(SigPhrase.Doubtful::why)
                .anyMatch(why -> why == SigDoubt.RIGHT_EYE_OR_DAILY
                        || why.reason() == NoQuantityReason.SITES_UNCLEAR && why != SigDoubt.TOTAL_DIFFERS);
        if (!first.hasOneAmount() && !unread || unclear) {
            return "";
        }
        Site eye = null;
        for (TimedDose dose : first.doses()) {
            if (dose.site() == null || dose.site().organ() != Site.Organ.EYE) {
                return "";
            }
            eye = eye == null ? dose.site() : eye.and(dose.site());
        }
        if (eye != null && eye.places() == 2) {
            return typedOr("OU");
        }
        if (eye == null || !eye.side().isCertain()) {
            return "";
        }
        return eye.side() == Site.Side.LEFT ? typedOr("OS") : "OD";
    }

    private String typedOr(String code) {
        String text = tokens.at(positionOf(SigText.asciiLower(code))).text();
        return text.isEmpty() ? code : text;
    }
}
