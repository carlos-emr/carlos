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
 * <p>Build one with {@link #builder(String, boolean)}, or derive one from another with
 * {@link #toBuilder()}; the package builds every result that way.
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
 * @param clarifications          List&lt;SigClarification&gt; questions to surface on the Rx card; each
 *                                {@link SigClarification#message()} is the prompt shown
 * @param residualNumericTokens   List&lt;SigToken&gt; the numbers of the dosing clause no parser read
 *                                ({@link ResidualNumberValidator}); while one is left the parse
 *                                suggests no quantity ({@code suggestedQuantity} {@code null},
 *                                {@code MANUAL_ONLY}, no suggestion sites). Each token's span indexes
 *                                the administration text of the document it was read in: the whole
 *                                direction's, or a taper step's own
 * @param reversedBounds          boolean {@code true} when a written dose range has max below min
 * @param customNote              boolean {@code true} when product context marks a custom note
 * @param tapered                 boolean {@code true} when parsed as a multi-step tapering course
 * @param saveBlocker             SigClarification the question that must be answered before the directions
 *                                are saved, or {@code null} when saving is not blocked; read from this parse
 *                                (its eye context, schedule reading, taper reading and course check), so a
 *                                caller that asks whether to save and a caller that asks for a quantity are
 *                                answered by the same reading. It depends on the directions, the drug form and
 *                                the strength (the parse reads a mass dose by the strength), never on the typed
 *                                dispense unit, the quantity or another field of the product context: every
 *                                context with the same form and strength gives the same blocker.
 *                                {@code RxUtil.eyeDirectionClarification} asks with the drug form alone
 * @param suggestionSites         int site multiplier for converting between a structured dose and a supply
 *                                quantity on the prescription card ({@code 2} bilateral per-eye, {@code 1}
 *                                standard or total, {@code 0} to withhold a suggestion); always {@code 0}
 *                                while {@code saveBlocker} is set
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
        List<SigClarification> clarifications,
        List<SigToken> residualNumericTokens,
        boolean reversedBounds,
        boolean customNote,
        boolean tapered,
        SigClarification saveBlocker,
        int suggestionSites) {

    /**
     * Ensures immutable defensive copies and non-null defaults. A result whose saving is blocked
     * suggests no quantity: {@code suggestionSites} is {@code 0} whenever {@code saveBlocker} is set.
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
        if (saveBlocker != null) {
            suggestionSites = 0;
        }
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
     * @param span          TextSpan where the cycle and its course are written, in the dosing text the
     *                      schedule was read from (a prefix of the step's administration text)
     * @since 2026-12-15
     */
    public record IntermittentCourse(String duration, String durationUnit, BigDecimal treatmentDays, TextSpan span) {}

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
     * @param courseTotal       ExactAmount exact unit total for this step offered as a quantity, or {@code null}
     * @param intermittent      IntermittentCourse intermittent cycle if applicable, otherwise {@code null}
     * @param courseDropCount   String trailing parenthesized course drop total if present, otherwise {@code null}
     * @param writtenCourseTotal ExactAmount exact unit total of the course as written, calculated whether or
     *                          not it is offered as a quantity ({@code courseTotal} is {@code null} beside a
     *                          typed dispense unit); {@code null} when no course total was calculated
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
            String courseDropCount,
            ExactAmount writtenCourseTotal) {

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
     * Returns a builder for a result of {@code rawText}, every other component at its default: no
     * steps, doses of zero, empty method, route and frequency, duration {@code "0"}, no course
     * total, no suggested quantity ({@code null}), {@link QuantityEligibility#MANUAL_ONLY}, no
     * clarification, no save blocker, a suggestion multiplier of {@code 0} and every other flag
     * {@code false}.
     *
     * @param rawText    String original prescription text
     * @param customNote boolean {@code true} when the product is a custom note
     * @return Builder a new builder
     */
    public static Builder builder(String rawText, boolean customNote) {
        return new Builder().rawText(rawText).customNote(customNote);
    }

    /**
     * Returns a builder holding every component of this result, for deriving another result from it.
     *
     * @return Builder a new builder initialised from this result
     */
    public Builder toBuilder() {
        return new Builder()
                .rawText(rawText).steps(steps).minDose(minDose).maxDose(maxDose)
                .method(method).route(route).frequencyCode(frequencyCode)
                .duration(duration).durationUnit(durationUnit).durationSpecifiedByUser(durationSpecifiedByUser)
                .prn(prn).dispensingSites(dispensingSites).courseTotal(courseTotal)
                .suggestedQuantity(suggestedQuantity).eligibility(eligibility)
                .clarifications(clarifications).residualNumericTokens(residualNumericTokens)
                .reversedBounds(reversedBounds).customNote(customNote).tapered(tapered)
                .saveBlocker(saveBlocker).suggestionSites(suggestionSites);
    }

    /**
     * Returns the result for directions that were not parsed because they are longer than
     * {@link SigText#MAX_LENGTH}: no dose, method, route, frequency or duration, no suggested quantity
     * ({@code null}), {@link QuantityEligibility#MANUAL_ONLY}, no clarification, no save blocker and a
     * suggestion multiplier of {@code 0}. The directions are saved as written and the prescriber enters
     * the structured fields.
     *
     * @param rawText    String original prescription text
     * @param customNote boolean {@code true} when the product is a custom note
     * @return ParsedSig unparsed result
     */
    public static ParsedSig unparsed(String rawText, boolean customNote) {
        return builder(rawText, customNote).eligibility(QuantityEligibility.MANUAL_ONLY).build();
    }

    /**
     * Returns a refused/clarification-required parse result that clears all calculated fields
     * while preserving the raw instruction text and the clarification. Its
     * {@code suggestedQuantity} is the withheld sentinel {@code 0}, not {@code null}, and its
     * {@code dispensingSites} is {@code 0}.
     *
     * @param rawText       String original prescription text
     * @param clarification SigClarification question to surface, or {@code null}
     * @param customNote    boolean {@code true} when the product is a custom note
     * @return ParsedSig refused parse result
     */
    public static ParsedSig refused(String rawText, SigClarification clarification, boolean customNote) {
        return builder(rawText, customNote)
                .suggestedQuantity(0)
                .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                .clarifications(clarification == null ? List.of() : List.of(clarification))
                .build();
    }

    /**
     * Mutable builder of a {@link ParsedSig}, one setter per component. A component left unset
     * keeps the default {@link ParsedSig#builder(String, boolean)} describes; {@link #build()}
     * applies the record's null defaults and defensive copies.
     *
     * @since 2026-12-20
     */
    public static final class Builder {
        private String rawText;
        private List<DosingStep> steps;
        private ExactAmount minDose;
        private ExactAmount maxDose;
        private String method;
        private String route;
        private String frequencyCode;
        private String duration;
        private String durationUnit;
        private boolean durationSpecifiedByUser;
        private boolean prn;
        private int dispensingSites;
        private ExactAmount courseTotal;
        private Integer suggestedQuantity;
        private QuantityEligibility eligibility;
        private List<SigClarification> clarifications;
        private List<SigToken> residualNumericTokens;
        private boolean reversedBounds;
        private boolean customNote;
        private boolean tapered;
        private SigClarification saveBlocker;
        private int suggestionSites;

        private Builder() {
        }

        /**
         * @param value String original instruction text
         * @return Builder this builder
         */
        public Builder rawText(String value) {
            rawText = value;
            return this;
        }

        /**
         * @param value List&lt;DosingStep&gt; ordered dosing steps
         * @return Builder this builder
         */
        public Builder steps(List<DosingStep> value) {
            steps = value;
            return this;
        }

        /**
         * @param value ExactAmount minimum dose per administration
         * @return Builder this builder
         */
        public Builder minDose(ExactAmount value) {
            minDose = value;
            return this;
        }

        /**
         * @param value ExactAmount maximum dose per administration
         * @return Builder this builder
         */
        public Builder maxDose(ExactAmount value) {
            maxDose = value;
            return this;
        }

        /**
         * @param value String administration verb
         * @return Builder this builder
         */
        public Builder method(String value) {
            method = value;
            return this;
        }

        /**
         * @param value String route or ophthalmic site
         * @return Builder this builder
         */
        public Builder route(String value) {
            route = value;
            return this;
        }

        /**
         * @param value String canonical frequency code
         * @return Builder this builder
         */
        public Builder frequencyCode(String value) {
            frequencyCode = value;
            return this;
        }

        /**
         * @param value String course duration text
         * @return Builder this builder
         */
        public Builder duration(String value) {
            duration = value;
            return this;
        }

        /**
         * @param value String duration unit code
         * @return Builder this builder
         */
        public Builder durationUnit(String value) {
            durationUnit = value;
            return this;
        }

        /**
         * @param value boolean {@code true} when the duration was written
         * @return Builder this builder
         */
        public Builder durationSpecifiedByUser(boolean value) {
            durationSpecifiedByUser = value;
            return this;
        }

        /**
         * @param value boolean {@code true} when any step is as needed
         * @return Builder this builder
         */
        public Builder prn(boolean value) {
            prn = value;
            return this;
        }

        /**
         * @param value int site multiplier
         * @return Builder this builder
         */
        public Builder dispensingSites(int value) {
            dispensingSites = value;
            return this;
        }

        /**
         * @param value ExactAmount exact course total, or {@code null}
         * @return Builder this builder
         */
        public Builder courseTotal(ExactAmount value) {
            courseTotal = value;
            return this;
        }

        /**
         * @param value Integer suggested dispense quantity, or {@code null}
         * @return Builder this builder
         */
        public Builder suggestedQuantity(Integer value) {
            suggestedQuantity = value;
            return this;
        }

        /**
         * @param value QuantityEligibility calculation eligibility
         * @return Builder this builder
         */
        public Builder eligibility(QuantityEligibility value) {
            eligibility = value;
            return this;
        }

        /**
         * @param value List&lt;SigClarification&gt; questions for the prescriber
         * @return Builder this builder
         */
        public Builder clarifications(List<SigClarification> value) {
            clarifications = value;
            return this;
        }

        /**
         * @param value List&lt;SigToken&gt; residual numeric tokens
         * @return Builder this builder
         */
        public Builder residualNumericTokens(List<SigToken> value) {
            residualNumericTokens = value;
            return this;
        }

        /**
         * @param value boolean {@code true} when a written dose range is reversed
         * @return Builder this builder
         */
        public Builder reversedBounds(boolean value) {
            reversedBounds = value;
            return this;
        }

        /**
         * @param value boolean {@code true} when the product is a custom note
         * @return Builder this builder
         */
        public Builder customNote(boolean value) {
            customNote = value;
            return this;
        }

        /**
         * @param value boolean {@code true} when parsed as a multi-step course
         * @return Builder this builder
         */
        public Builder tapered(boolean value) {
            tapered = value;
            return this;
        }

        /**
         * @param value SigClarification the question that blocks saving, or {@code null}
         * @return Builder this builder
         */
        public Builder saveBlocker(SigClarification value) {
            saveBlocker = value;
            return this;
        }

        /**
         * @param value int suggestion site multiplier; read as {@code 0} while a save blocker is set
         * @return Builder this builder
         */
        public Builder suggestionSites(int value) {
            suggestionSites = value;
            return this;
        }

        /**
         * Builds the result.
         *
         * @return ParsedSig immutable result of the components set
         */
        public ParsedSig build() {
            return new ParsedSig(
                    rawText, steps, minDose, maxDose, method, route, frequencyCode,
                    duration, durationUnit, durationSpecifiedByUser, prn, dispensingSites, courseTotal,
                    suggestedQuantity, eligibility, clarifications, residualNumericTokens,
                    reversedBounds, customNote, tapered, saveBlocker, suggestionSites);
        }
    }
}
