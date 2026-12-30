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

import java.util.List;
import java.util.Objects;

/**
 * What a direction comes to for the prescription card: the dose, the schedule, the length and, when
 * nothing stands in the way, the quantity to dispense.
 *
 * <p>A part that the direction does not state, or that the card has no field for, is empty: a
 * direction with one tablet in the morning and two at bedtime has a quantity and no single dose.
 *
 * @param minDose               ExactAmount smallest number of units at one time, for one place; zero when not known
 * @param maxDose               ExactAmount largest number of units at one time, for one place; zero when not known
 * @param method                String verb, such as {@code Take}; empty when none is written
 * @param route                 String route or place, such as {@code PO}; empty when none is written
 * @param frequencyCode         String frequency code; empty when there is no single schedule
 * @param duration              String length of the course; {@code "0"} when none is written
 * @param durationUnit          String {@code D}, {@code W} or {@code M}; without a length it is the unit in which the
 *                              frequency is usually supplied, and empty when there is no frequency either
 * @param durationSpecifiedByUser boolean whether the length is written in the directions
 * @param prn                   boolean whether the drug is taken as needed
 * @param suggestedQuantity     int units to dispense; 0 when none can be calculated
 * @param noQuantityReason      NoQuantityReason why there is no quantity; {@code null} when there is one or nothing to
 *                              explain
 * @param unreadText            String the words that were not understood, as typed; empty when that is not the reason
 * @param clarifications        List of SigClarification questions to the prescriber
 * @param saveBlocker           SigClarification the question that has to be answered before saving, or {@code null}
 * @param suggestionSites       int by how many places the dose is multiplied when the card itself converts between
 *                              dose, length and quantity; 0 when it must not convert
 * @param pairedPlace           String {@code eye}, {@code ear} or {@code nostril} when the dose goes into both of a
 *                              pair, which makes {@code suggestionSites} 2; empty otherwise
 * @param calendarDependent     boolean whether the saved frequency alone loses the treatment days in a partial week
 * @param suggestedQuantityText String exact decimal quantity for measured volumes/weights or integer text for counted
 *                              units; empty when no quantity can be calculated
 * @param quantityUnit          String {@code mL} or {@code g} for measured quantities; empty for counted units or none
 * @param atMost                boolean whether the calculated quantity is an upper bound rather than fixed use
 * @param skippedWords          List of String passed text fragments containing dosing or numeric words set aside
 * @param use                  Use status of the written condition, independent of the calculated amount
 * @since 2026-12-15
 */
public record ParsedSig(ExactAmount minDose, ExactAmount maxDose, String method, String route, String frequencyCode,
        String duration, String durationUnit, boolean durationSpecifiedByUser, boolean prn, int suggestedQuantity,
        NoQuantityReason noQuantityReason, String unreadText, List<SigClarification> clarifications,
        SigClarification saveBlocker, int suggestionSites, String pairedPlace, boolean calendarDependent,
        String suggestedQuantityText, String quantityUnit, boolean atMost, List<String> skippedWords, Use use,
        Division division) {

    /** A written daily total, number of portions (zero if unspecified) and any explicit schedule. */
    public record Division(ExactAmount dailyTotal, String unit, int portions, String frequency) {
    }

    /** A calculated average portion cannot be used as a prescribed administration. */
    public ExactAmount administrationMin() {
        return division == null && use != Use.UNRESOLVED ? minDose : ExactAmount.ZERO;
    }

    public ExactAmount administrationMax() {
        return division == null && use != Use.UNRESOLVED ? maxDose : ExactAmount.ZERO;
    }

    /** A daily supply calculation does not imply a once-daily administration. */
    public String administrationFrequency() {
        if (use == Use.UNRESOLVED || use == Use.CONDITIONAL && minDose.isZero()) {
            return "";
        }
        return division == null || frequencyCode.isEmpty() ? frequencyCode : division.frequency();
    }

    /** The boolean PRN field alone cannot represent a condition with unresolved scope. */
    public enum Use { SCHEDULED, AS_NEEDED, CONDITIONAL, UNRESOLVED }

    /** A bound always needs a qualifier, including a non-PRN range. */
    public enum QuantityKind { FIXED, BOUND, WITHHELD }

    /** A quantity warning and a reason to prevent issue are independent. */
    public enum Action { NONE, REVIEW, BLOCK }

    public QuantityKind quantityKind() {
        if (suggestedQuantityText.isEmpty()) {
            return QuantityKind.WITHHELD;
        }
        return atMost ? QuantityKind.BOUND : QuantityKind.FIXED;
    }

    public Action action() {
        if (saveBlocker != null) {
            return Action.BLOCK;
        }
        return noQuantityReason == null ? Action.NONE : Action.REVIEW;
    }

    /** Constructor for consumers with only the legacy PRN flag. */
    public ParsedSig(ExactAmount minDose, ExactAmount maxDose, String method, String route, String frequencyCode,
            String duration, String durationUnit, boolean durationSpecifiedByUser, boolean prn, int suggestedQuantity,
            NoQuantityReason noQuantityReason, String unreadText, List<SigClarification> clarifications,
            SigClarification saveBlocker, int suggestionSites, String pairedPlace, boolean calendarDependent,
            String suggestedQuantityText, String quantityUnit, boolean atMost, List<String> skippedWords) {
        this(minDose, maxDose, method, route, frequencyCode, duration, durationUnit, durationSpecifiedByUser, prn,
                suggestedQuantity, noQuantityReason, unreadText, clarifications, saveBlocker, suggestionSites,
                pairedPlace, calendarDependent, suggestedQuantityText, quantityUnit, atMost, skippedWords,
                prn ? Use.AS_NEEDED : Use.SCHEDULED, null);
    }

    /** Directions without any text. */
    static final ParsedSig EMPTY = new ParsedSig(ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "", false,
            false, 0, null, "", List.of(), null, 1, "", false, "", "", false, List.of());

    /** Directions that are too long to read. */
    static final ParsedSig TOO_LONG = new ParsedSig(ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "", false,
            false, 0, NoQuantityReason.TOO_LONG, "", List.of(), null, 0, "", false, "", "", false, List.of());

    /** Directions on which the reading failed unexpectedly. */
    public static final ParsedSig UNREADABLE = new ParsedSig(ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "",
            false, false, 0, NoQuantityReason.UNCLEAR, "", List.of(), null, 0, "", false, "", "", false, List.of());

    /** Enforces non-null component invariants and keeps the lists from changing. */
    public ParsedSig {
        Objects.requireNonNull(use, "use must not be null");
        Objects.requireNonNull(minDose, "minDose must not be null");
        Objects.requireNonNull(maxDose, "maxDose must not be null");
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(route, "route must not be null");
        Objects.requireNonNull(frequencyCode, "frequencyCode must not be null");
        Objects.requireNonNull(duration, "duration must not be null");
        Objects.requireNonNull(durationUnit, "durationUnit must not be null");
        Objects.requireNonNull(unreadText, "unreadText must not be null");
        Objects.requireNonNull(pairedPlace, "pairedPlace must not be null");
        Objects.requireNonNull(suggestedQuantityText, "suggestedQuantityText must not be null");
        Objects.requireNonNull(quantityUnit, "quantityUnit must not be null");
        clarifications = List.copyOf(clarifications);
        skippedWords = List.copyOf(skippedWords);
    }
}
