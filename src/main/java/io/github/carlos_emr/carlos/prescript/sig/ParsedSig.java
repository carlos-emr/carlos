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

import java.math.BigDecimal;
import java.util.List;

/**
 * Immutable FHIR {@code Dosage}-aligned AST produced by {@code SigParser} for a free-text
 * prescription direction string.
 *
 * @param rawText                 String original unmodified instruction text
 * @param steps                   List&lt;DosingStep&gt; ordered dosing steps (one for ordinary SIGs, multiple for tapers)
 * @param minDose                 ExactAmount primary minimum dose per administration (first step for tapers)
 * @param maxDose                 ExactAmount primary maximum dose per administration (first step for tapers)
 * @param method                  String parsed administration verb (e.g. {@code "Take"}, {@code "Apply"}, {@code "Instill"})
 * @param route                   String parsed route or ophthalmic site (e.g. {@code "PO"}, {@code "OD"}, {@code "OU"})
 * @param frequencyCode           String canonical frequency code (e.g. {@code "BID"}, {@code "Q6H"}, {@code "Q1Week"})
 * @param duration                String course duration text (sum of days for tapers, {@code "0"} when absent)
 * @param durationUnit            String duration unit code ({@code "D"}, {@code "W"}, {@code "M"}, or {@code ""})
 * @param durationSpecifiedByUser boolean {@code true} when an explicit duration was parsed from the SIG
 * @param prn                     boolean {@code true} when any dosing step is as-needed (PRN)
 * @param dispensingSites         int site multiplier ({@code 1} standard/total, {@code 2} bilateral per-eye, {@code 0} withheld)
 * @param courseTotal             ExactAmount exact total dispensable units across the course, or {@code null} when unavailable
 * @param suggestedQuantity       Integer upward-rounded dispense quantity when {@code eligibility} is
 *                                {@code CALCULABLE}; otherwise no suggestion: {@code null} when nothing was
 *                                calculated, or {@code 0} when a quantity was withheld ({@link #refused} and a
 *                                written dispense count that disagrees with the course, both
 *                                {@code CLARIFY_REQUIRED}). Check {@code eligibility} before applying it
 * @param eligibility             QuantityEligibility dispense-quantity calculation eligibility state; the
 *                                only state in which {@code suggestedQuantity} may be applied is
 *                                {@code CALCULABLE}
 * @param clarifications          List&lt;String&gt; human-readable clarification prompts to surface on the Rx card
 * @param residualNumericTokens   List&lt;SigToken&gt; unconsumed numeric tokens flagged by safety accounting
 * @param reversedBounds          boolean {@code true} when a written dose range has max below min
 * @param customNote              boolean {@code true} when product context marks a custom note
 * @param tapered                 boolean {@code true} when parsed as a multi-step tapering course
 * @since 2026-12-15
 */
public record ParsedSig(
        String rawText,
        List<DosingStep> steps,
        ExactAmount minDose,
        ExactAmount maxDose,
        String method,
        String route,
        String frequencyCode,
        String duration,
        String durationUnit,
        boolean durationSpecifiedByUser,
        boolean prn,
        int dispensingSites,
        ExactAmount courseTotal,
        Integer suggestedQuantity,
        QuantityEligibility eligibility,
        List<String> clarifications,
        List<SigToken> residualNumericTokens,
        boolean reversedBounds,
        boolean customNote,
        boolean tapered) {

    /**
     * Ensures immutable defensive copies and non-null defaults.
     */
    public ParsedSig {
        rawText = rawText == null ? "" : rawText;
        steps = steps == null ? List.of() : List.copyOf(steps);
        minDose = minDose == null ? ExactAmount.ZERO : minDose;
        maxDose = maxDose == null ? ExactAmount.ZERO : maxDose;
        method = method == null ? "" : method;
        route = route == null ? "" : route;
        frequencyCode = frequencyCode == null ? "" : frequencyCode;
        duration = duration == null ? "0" : duration;
        durationUnit = durationUnit == null ? "" : durationUnit;
        eligibility = eligibility == null ? QuantityEligibility.MANUAL_ONLY : eligibility;
        clarifications = clarifications == null ? List.of() : List.copyOf(clarifications);
        residualNumericTokens = residualNumericTokens == null ? List.of() : List.copyOf(residualNumericTokens);
    }

    /**
     * Eligibility of a parsed SIG for automated dispense-quantity calculation.
     *
     * @since 2026-12-15
     */
    public enum QuantityEligibility {
        /** Dose, schedule, and course are unambiguous and safe for automated quantity calculation. */
        CALCULABLE,
        /**
         * Directions are valid but require manual dispense entry (e.g., PRN without a stated course,
         * hold/modification, variable schedule, unit-typed quantity). An as-needed direction that
         * states its course ({@code Q1H PRN x 2 days}) is {@link #CALCULABLE} at its maximum use.
         */
        MANUAL_ONLY,
        /** Directions contain an explicit clinical ambiguity or contradiction that must be clarified before saving. */
        CLARIFY_REQUIRED
    }

    /**
     * Classification of how a leading or pre-frequency amount relates to the medication product.
     *
     * @since 2026-12-15
     */
    public enum AmountKind {
        /**
         * Administered count or volume (tablets, mL, puffs, drops, topical grams, and units or IU
         * written directly after Take, Apply or Rub well in).
         */
        ADMINISTERED,
        /** Product strength (e.g. {@code 1000 mg}) to be converted into units per administration. */
        STRENGTH,
        /**
         * Product-only descriptor supplying no administered dose (e.g. {@code 250 mg/5 mL},
         * {@code 10 mg/kg}), and units or IU written with no such method ({@code 12 units SC QHS},
         * {@code Inject 12 units QHS}), which the prescriber quantifies as in OSCAR 19.
         */
        PRODUCT_ONLY
    }

    /**
     * Exact intermittent treatment cycle (such as {@code 5 days/week x 4 weeks}, {@code 5 days on 2 days off x 4 weeks},
     * or {@code every other week x 8 weeks}).
     *
     * @param duration      String calendar course length text
     * @param durationUnit  String calendar course unit ({@code D}, {@code W}, {@code M})
     * @param treatmentDays BigDecimal exact count of active dosing days within the calendar course
     * @since 2026-12-15
     */
    public record IntermittentCourse(String duration, String durationUnit, BigDecimal treatmentDays) {}

    /**
     * Single ordered dosing step inside a prescription (analogous to one FHIR {@code Dosage} sequence entry).
     *
     * @param sequence          int 1-based step index
     * @param minDose           ExactAmount minimum dose per administration
     * @param maxDose           ExactAmount maximum dose per administration
     * @param method            String administration verb
     * @param route             String route or ophthalmic site
     * @param frequencyCode     String canonical frequency code
     * @param duration          String step duration text
     * @param durationUnit      String step duration unit ({@code D}, {@code W}, {@code M}, or {@code ""})
     * @param durationSpecified boolean {@code true} when step stated an explicit duration
     * @param prn               boolean {@code true} when step is as-needed
     * @param dispensingSites   int site multiplier ({@code 1}, {@code 2}, or {@code 0})
     * @param courseTotal       ExactAmount exact unit total for this step, or {@code null}
     * @param intermittent      IntermittentCourse intermittent cycle if applicable, otherwise {@code null}
     * @param courseDropCount   String trailing parenthesized course drop total if present, otherwise {@code null}
     * @since 2026-12-15
     */
    public record DosingStep(
            int sequence,
            ExactAmount minDose,
            ExactAmount maxDose,
            String method,
            String route,
            String frequencyCode,
            String duration,
            String durationUnit,
            boolean durationSpecified,
            boolean prn,
            int dispensingSites,
            ExactAmount courseTotal,
            IntermittentCourse intermittent,
            String courseDropCount) {

        /**
         * Normalizes nullable fields to safe defaults.
         */
        public DosingStep {
            minDose = minDose == null ? ExactAmount.ZERO : minDose;
            maxDose = maxDose == null ? ExactAmount.ZERO : maxDose;
            method = method == null ? "" : method;
            route = route == null ? "" : route;
            frequencyCode = frequencyCode == null ? "" : frequencyCode;
            duration = duration == null ? "0" : duration;
            durationUnit = durationUnit == null ? "" : durationUnit;
        }
    }

    /**
     * Returns the result for directions that were not parsed because they are longer than
     * {@link SigText#MAX_LENGTH}: no dose, method, route, frequency or duration, no suggested quantity
     * ({@code null}), {@link QuantityEligibility#MANUAL_ONLY} and no clarification. The directions are
     * saved as written and the prescriber enters the structured fields.
     *
     * @param rawText    String original prescription text
     * @param customNote boolean {@code true} when the product is a custom note
     * @return ParsedSig unparsed result
     */
    public static ParsedSig unparsed(String rawText, boolean customNote) {
        return new ParsedSig(
                rawText, List.of(), ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "",
                false, false, 0, null, null, QuantityEligibility.MANUAL_ONLY,
                List.of(), List.of(), false, customNote, false);
    }

    /**
     * Returns a refused/clarification-required parse result that clears all calculated fields
     * while preserving the raw instruction text and clarification message. Its
     * {@code suggestedQuantity} is the withheld sentinel {@code 0}, not {@code null}, and its
     * {@code dispensingSites} is {@code 0}.
     *
     * @param rawText       String original prescription text
     * @param clarification String clarification message to surface
     * @param customNote    boolean {@code true} when the product is a custom note
     * @return ParsedSig refused parse result
     */
    public static ParsedSig refused(String rawText, String clarification, boolean customNote) {
        return new ParsedSig(
                rawText, List.of(), ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "",
                false, false, 0, null, 0, QuantityEligibility.CLARIFY_REQUIRED,
                clarification == null ? List.of() : List.of(clarification),
                List.of(), false, customNote, false);
    }
}
