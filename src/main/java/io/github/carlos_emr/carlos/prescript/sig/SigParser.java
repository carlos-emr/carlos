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

import io.github.carlos_emr.carlos.prescript.sig.DoseParser.DoseResult;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.DosingStep;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.IntermittentCourse;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import io.github.carlos_emr.carlos.prescript.sig.ScheduleParser.DurationResult;
import io.github.carlos_emr.carlos.prescript.sig.ScheduleParser.ScheduleResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Stateless top-level orchestrator for CARLOS prescription SIG parsing.
 *
 * <p>Reads the {@link SigText} normal form of the directions and coordinates {@link SigLexer},
 * {@link SigClauseSplitter}, {@link ScheduleParser}, {@link DoseParser}, {@link RouteResolver},
 * {@link EyeSiteResolver}, and {@link DispenseCalculator} to transform
 * free-text directions and an immutable {@link ProductContext} into an immutable {@link ParsedSig}
 * AST with zero mutation of prescription beans.
 *
 * @since 2026-12-15
 */
public final class SigParser {

    /** Shared stateless default SIG parser instance. */
    public static final SigParser DEFAULT = new SigParser(
            SigClauseSplitter.DEFAULT,
            EyeSiteResolver.DEFAULT,
            ScheduleParser.DEFAULT,
            DoseParser.DEFAULT);

    private static final Pattern AS_NEEDED = Pattern.compile(
            "\\b(?:p\\.?r\\.?n|as\\s++(?:needed|required)|when\\s++needed)\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> NON_DOSING_PROSE_PREFIXES = Set.of(
            "type", "stage", "grade", "class", "level", "phase", "step", "tier", "ext", "extension",
            "room", "suite", "floor", "line", "call", "dial", "age", "years", "year");

    private final SigClauseSplitter splitter;
    private final EyeSiteResolver eyeResolver;
    private final ScheduleParser scheduleParser;
    private final DoseParser doseParser;

    /**
     * Constructs a parser from its four collaborating components.
     *
     * @param splitter       SigClauseSplitter clause splitter
     * @param eyeResolver    EyeSiteResolver ophthalmic site resolver
     * @param scheduleParser ScheduleParser schedule and duration parser
     * @param doseParser     DoseParser dose and strength-conversion parser
     * @throws NullPointerException when any component is {@code null}
     */
    public SigParser(SigClauseSplitter splitter, EyeSiteResolver eyeResolver,
            ScheduleParser scheduleParser, DoseParser doseParser) {
        this.splitter = Objects.requireNonNull(splitter, "splitter");
        this.eyeResolver = Objects.requireNonNull(eyeResolver, "eyeResolver");
        this.scheduleParser = Objects.requireNonNull(scheduleParser, "scheduleParser");
        this.doseParser = Objects.requireNonNull(doseParser, "doseParser");
    }

    /**
     * Parses free-text prescription directions against {@code product} into an immutable {@link ParsedSig}.
     *
     * <p>Every stage reads the {@link SigText} normal form of the directions; the result's
     * {@code rawText} is the text as written. Directions above {@link SigText#MAX_LENGTH} are not
     * parsed: the result is {@link ParsedSig#unparsed}.
     *
     * @param rawText String raw prescription directions, possibly {@code null}
     * @param product ProductContext immutable product metadata, possibly {@code null}
     * @return ParsedSig immutable parse result
     */
    public ParsedSig parse(String rawText, ProductContext product) {
        ProductContext ctx = product == null ? ProductContext.EMPTY : product;
        SigText sigText = SigText.of(rawText);
        if (sigText.tooLong()) {
            return ParsedSig.unparsed(sigText.raw(), ctx.customNote());
        }
        return withRawText(parseNormalised(sigText.text(), ctx), sigText.raw());
    }

    /**
     * Parses normalised directions once and answers every question a caller acts on from that one
     * reading: the result, its save blocker ({@link ParsedSig#saveBlocker()}) and its suggestion
     * multiplier ({@link ParsedSig#suggestionSites()}), so the three cannot disagree.
     */
    private ParsedSig parseNormalised(String written, ProductContext ctx) {
        String instructions = administrationText(written, ctx.drugForm(), false);
        boolean eyeContext = eyeResolver.isEyeDirection(instructions, ctx.drugForm());
        SigClarification scheduleClarification = scheduleClarification(instructions, eyeContext);
        Reading reading = readInstructions(written, instructions, ctx, eyeContext, scheduleClarification);
        ParsedSig parsed = reading.parsed();

        SigClarification blocker = saveBlocker(instructions, eyeContext, scheduleClarification, reading);
        int sites = blocker != null || withholdsSuggestion(written, instructions) ? 0 : parsed.suggestionSites();
        ParsedSig.Builder answered = parsed.toBuilder().saveBlocker(blocker).suggestionSites(sites);

        // A custom note keeps no quantity, so a count written in it has nothing to disagree with.
        if (!ctx.customNote() && parsed.suggestedQuantity() != null && parsed.suggestedQuantity() > 0) {
            String recordedUnit = ctx.hasQuantityUnit() ? ctx.unitName().strip() : null;
            if (DispenseCalculator.conflictingDispenseCount(
                    written, BigDecimal.valueOf(parsed.suggestedQuantity()), recordedUnit)) {
                List<SigClarification> updated = new ArrayList<>(parsed.clarifications());
                updated.add(SigClarification.DISPENSING);
                answered.suggestedQuantity(0)
                        .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                        .clarifications(updated);
            }
        }
        return answered.build();
    }

    /**
     * Returns the question that must be answered before the directions are saved, read from the
     * parse of the whole directions: a schedule that needs clarification in any step; for an eye
     * direction, a course of two or more steps whose steps could not be read as a taper, or a
     * written course drop count with no written course total to agree with it.
     *
     * <p>Whether the directions may be saved depends on the directions and the drug form, not on
     * whether a quantity is offered: the taper reading and the written course total are kept
     * whether or not a typed dispense unit keeps the prescriber's own quantity.
     *
     * @param instructions          String administration text of the whole directions
     * @param eyeContext            boolean {@code true} when the directions are read as eye directions
     * @param scheduleClarification SigClarification the first schedule question a dosing step asks, or {@code null}
     * @param reading               Reading the parse of {@code instructions}
     * @return SigClarification the blocking question, or {@code null} when saving is not blocked
     */
    private SigClarification saveBlocker(String instructions, boolean eyeContext,
            SigClarification scheduleClarification, Reading reading) {
        if (scheduleClarification != null) {
            return scheduleClarification;
        }
        if (!eyeContext) {
            return null;
        }
        if (splitter.hasMultipleDosingSteps(instructions)) {
            // Two or more steps are one course only when every step was readable as a taper step.
            return reading.taperRead() ? null : SigClarification.TAPER;
        }
        if (eyeResolver.eyeDoseClause(instructions).courseCount() != null
                && writtenCourseTotal(reading.parsed()) == null) {
            return SigClarification.COURSE;
        }
        return null;
    }

    /**
     * Returns {@code true} when something written across the whole directions withholds a quantity
     * suggestion whatever the step reading gave: two or more dosing steps, a daily limit, a written
     * dispense count, or a schedule that is not the same every day.
     */
    private boolean withholdsSuggestion(String written, String instructions) {
        return splitter.hasMultipleDosingSteps(instructions)
                || splitter.hasDailyLimit(written)
                || DispenseCalculator.hasWrittenDispenseCount(written)
                || scheduleParser.hasNonUniformSuggestionMarker(splitter.dosingClause(instructions));
    }

    /** Returns {@code parsed} with {@code rawText} as its raw text, so the result keeps the directions as written. */
    private static ParsedSig withRawText(ParsedSig parsed, String rawText) {
        if (parsed.rawText().equals(rawText)) {
            return parsed;
        }
        return parsed.toBuilder().rawText(rawText).build();
    }

    /**
     * Identifies numeric tokens inside {@code ADMINISTRATION} clauses that look like unexplained
     * clinical numbers (excluding known non-dosing prose such as {@code type 2 diabetes} or
     * {@code stage 3}), inspired by OpenCDS RxSig's fail-closed residual audit.
     *
     * @param rawText String raw directions
     * @return List&lt;SigToken&gt; diagnostic list of residual numeric tokens in non-dosing contexts
     */
    public List<SigToken> auditResidualNumericTokens(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return List.of();
        }
        List<SigToken> flagged = new ArrayList<>();
        for (SigClause clause : splitter.splitClauses(rawText)) {
            if (clause.kind() != SigClause.ClauseKind.ADMINISTRATION) {
                continue;
            }
            List<SigToken> tokens = clause.tokens();
            for (int i = 0; i < tokens.size(); i++) {
                SigToken token = tokens.get(i);
                if (!token.isNumeric()) {
                    continue;
                }
                if (isBenignProseNumber(tokens, i)) {
                    continue;
                }
                if (isStandaloneSuspiciousNumber(tokens, i)) {
                    flagged.add(token);
                }
            }
        }
        return List.copyOf(flagged);
    }

    private ParsedSig parseInternal(String written, ProductContext ctx, boolean inheritedEyeContext) {
        String instructions = administrationText(written, ctx.drugForm(), inheritedEyeContext);
        boolean eyeContext = inheritedEyeContext || eyeResolver.isEyeDirection(instructions, ctx.drugForm());
        SigClarification clarification = splitter.hasTaperSeparator(instructions)
                ? scheduleClarification(instructions, eyeContext) : null;
        return readInstructions(written, instructions, ctx, eyeContext, clarification).parsed();
    }

    /**
     * The parse of one administration text, and whether its steps were readable as a taper
     * ({@code taperRead}) whether or not the taper was the result: a typed dispense unit keeps the
     * prescriber's own quantity, so a readable taper is not offered as one then.
     */
    private record Reading(ParsedSig parsed, boolean taperRead) {}

    /**
     * Parses the administration text {@code instructions} of {@code written}: refused when a step's
     * schedule needs clarification ({@code scheduleClarification}, read only for directions with a
     * taper separator), else as a taper (only without a typed dispense unit), a sequence of unit
     * doses or a single step.
     */
    private Reading readInstructions(String written, String instructions, ProductContext ctx,
            boolean eyeContext, SigClarification scheduleClarification) {
        boolean taperRead = false;
        if (splitter.hasTaperSeparator(instructions)) {
            if (scheduleClarification != null) {
                return new Reading(ParsedSig.refused(written, scheduleClarification, ctx.customNote()), false);
            }
            ParsedSig taper = readTaper(written, instructions, ctx, eyeContext);
            taperRead = taper != null;
            if (taperRead && !ctx.hasQuantityUnit()) {
                return new Reading(taper, true);
            }
            if (!ctx.hasQuantityUnit() && splitter.hasMultipleDosingSteps(instructions)) {
                ParsedSig unitDoses = parseUnitDoseSequence(written, instructions, ctx, eyeContext);
                return new Reading(unitDoses != null
                        ? unitDoses : ParsedSig.refused(written, SigClarification.TAPER, ctx.customNote()), false);
            }
        }
        return new Reading(parseSingleStep(written, instructions, ctx, eyeContext), taperRead);
    }

    /**
     * The total of the course a single-step parse read as written, whether or not it is offered as
     * a quantity: {@code null} when no course total was calculated or the step was refused.
     */
    private static ExactAmount writtenCourseTotal(ParsedSig step) {
        return step.steps().size() == 1 ? step.steps().get(0).writtenCourseTotal() : null;
    }

    /**
     * Reads a sequence in which a step states an amount in units or IU and no dose was read from
     * it: "10 units SC QHS x 7 days then 12 units SC QHS x 7 days", "Inject 10 units SC QHS x 1
     * week, then increase by 2 units every 3 days". The prescriber wrote every step, so the
     * sequence is not refused for a missing dose. As in OSCAR 19, it is saved as written with no
     * dose and no quantity, and the prescriber enters the quantity (see {@code DoseParser} on typed
     * units). The course is the sum of the steps when every step states one. A frequency is saved
     * only when every step reads that frequency; a sequence whose steps read different frequencies,
     * or none, is refused like any other taper. Call it only for a direction with two or more dosing
     * steps ({@code hasMultipleDosingSteps}).
     *
     * @return ParsedSig the reading without a dose, or {@code null} when no step is such a step or
     *         the steps do not share the frequency the whole directions read
     */
    private ParsedSig parseUnitDoseSequence(String written, String instructions, ProductContext ctx,
            boolean eyeContext) {
        ProductContext stepCtx = stepContext(ctx);
        List<String> segments = splitter.splitTaperSteps(instructions);
        // The caller has established two or more dosing steps, so there is a step before any end marker.
        int segmentCount = segments.size();
        if (splitter.isTaperEndMarker(segments.get(segmentCount - 1))) {
            segmentCount--;
        }
        String firstMethod = "";
        String firstRoute = "";
        boolean unitDoseStep = false;
        List<String> stepFrequencies = new ArrayList<>(segmentCount);
        BigDecimal totalDays = BigDecimal.ZERO;
        for (int i = 0; i < segmentCount; i++) {
            String segment = stripTrailingCommas(segments.get(i));
            String stepText = i == 0 || segment.isEmpty()
                    ? segment : eyeResolver.inheritTaperContext(segment, firstMethod, firstRoute);
            if (stepText == null || stepText.isEmpty()) {
                // An empty step, or one whose eye site cannot be inherited, stays refused.
                return null;
            }
            ParsedSig step = parseInternal(stepText, stepCtx, eyeContext);
            unitDoseStep |= step.maxDose().isZero() && UNIT_AMOUNT.matcher(stepText).find();
            stepFrequencies.add(step.frequencyCode());
            if (i == 0) {
                firstMethod = step.method();
                firstRoute = step.route();
            }
            totalDays = totalDays == null ? null : plusStepDays(totalDays, step);
        }
        if (!unitDoseStep) {
            return null;
        }
        ParsedSig whole = parseSingleStep(written, instructions, ctx, eyeContext);
        if (whole.eligibility() == QuantityEligibility.CLARIFY_REQUIRED) {
            // The question the whole reading asks stays, but a step's amount in units is not a dose,
            // so no dose is kept from that reading either.
            return withoutDose(whole)
                    .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                    .build();
        }
        // One frequency is saved for the whole sequence only when every step reads it: a frequency
        // written in one step alone ("at bedtime, then 2 tabs OD") is not the course's.
        for (String stepFrequency : stepFrequencies) {
            if (!whole.frequencyCode().isEmpty() && !whole.frequencyCode().equalsIgnoreCase(stepFrequency)) {
                return null;
            }
        }
        boolean summed = totalDays != null;
        return withoutDose(whole)
                .duration(summed ? totalDays.stripTrailingZeros().toPlainString() : whole.duration())
                .durationUnit(summed ? "D" : whole.durationUnit())
                .durationSpecifiedByUser(summed || whole.durationSpecifiedByUser())
                .eligibility(QuantityEligibility.MANUAL_ONLY)
                .build();
    }

    /**
     * Returns a builder of {@code whole} with no steps, dose, course total or quantity, and neither
     * a reversed range nor a taper: the reading of a sequence whose amounts in units are not doses.
     */
    private static ParsedSig.Builder withoutDose(ParsedSig whole) {
        return whole.toBuilder()
                .steps(List.of())
                .minDose(ExactAmount.ZERO)
                .maxDose(ExactAmount.ZERO)
                .courseTotal(null)
                .suggestedQuantity(null)
                .reversedBounds(false)
                .tapered(false);
    }

    /**
     * Adds the step's written course in days, or returns {@code null} when it states none. A
     * duration a step reports as written has already been read as a number by the step's own parse.
     */
    private static BigDecimal plusStepDays(BigDecimal totalDays, ParsedSig step) {
        if (!step.durationSpecifiedByUser()) {
            return null;
        }
        return totalDays.add(new BigDecimal(step.duration())
                .multiply(BigDecimal.valueOf(DispenseCalculator.findNDays(step.durationUnit()))))
                .min(BigDecimal.valueOf(Integer.MAX_VALUE));
    }

    private static ProductContext stepContext(ProductContext ctx) {
        return new ProductContext(
                ctx.drugForm(), ctx.dosage(), ctx.unit(), ctx.unitName(), "0", "", ctx.customNote());
    }

    /**
     * Returns the administration text of {@code written} with every French numeric alternative
     * ({@code 1 ou 2 comprimes}) written as {@code or}, so route, eye-site and dose parsing all
     * read the same alternative. A taper step of an ophthalmic direction ({@code ophthalmic})
     * keeps any uppercase {@code OU} as its eye site even when the step itself has no eye wording.
     */
    private String administrationText(String written, String drugForm, boolean ophthalmic) {
        String admin = splitter.administrationText(written);
        return ophthalmic
                ? frenchAlternativesAsOr(admin, false)
                : eyeResolver.resolveNumericAlternatives(admin, drugForm);
    }

    private ParsedSig parseSingleStep(String written, String adminText, ProductContext ctx, boolean eyeContext) {
        String instructions = normalizeFractions(adminText);
        boolean prn = AS_NEEDED.matcher(splitter.dosingClause(instructions)).find();

        ScheduleResult schedule = scheduleParser.readSchedule(instructions, eyeContext);
        List<SigClarification> clarifications = new ArrayList<>();
        if (schedule.clarification() != null) {
            clarifications.add(schedule.clarification());
        }

        boolean separateDose = !eyeContext && scheduleParser.hasSeparateParenthesizedDose(instructions, schedule, ctx);
        TextSpan frequency = separateDose ? null : schedule.frequencySpan();
        String frequencyCode = frequency == null ? "" : schedule.frequencyCode();
        int frequencyStart = frequency == null ? -1 : frequency.start();
        int frequencyEnd = frequency == null ? -1 : frequency.end();

        String dosing = splitter.dosingClause(instructions, Math.max(0, frequencyEnd));
        // A withheld schedule saves no frequency, but the dose is still read where it is written.
        TextSpan doseFrequency = separateDose ? null : schedule.doseFrequencySpan();
        DoseResult dose = doseParser.parse(instructions, dosing, schedule.doseRoute(),
                doseFrequency == null ? -1 : doseFrequency.start(), doseFrequency == null ? -1 : doseFrequency.end(),
                separateDose, ctx);

        int sites = eyeResolver.dispensingSites(instructions, eyeContext);
        // The step's schedule reading withholds a suggestion when it needs clarification, when a
        // schedule is written but none was read, or when a separate dose is written in parentheses.
        // An eye direction is answered by its save blocker instead (see saveBlocker).
        boolean scheduleWithholds = !eyeContext && (schedule.clarification() != null || separateDose
                || (schedule.frequencySpan() == null && hasSchedule(written)));
        int suggestionSites = scheduleWithholds ? 0 : sites;

        if (dose.reversedBounds()) {
            clarifications.add(SigClarification.REVERSED_BOUNDS);
            return ParsedSig.builder(written, ctx.customNote())
                    .minDose(dose.minDose())
                    .maxDose(dose.maxDose())
                    .suggestedQuantity(0)
                    .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                    .clarifications(clarifications)
                    .reversedBounds(true)
                    .suggestionSites(suggestionSites)
                    .build();
        }

        IntermittentCourse intermittent = schedule.intermittent();
        DurationResult dur = scheduleParser.readDuration(dosing, frequencyCode, frequencyStart, frequencyEnd, intermittent);
        ExactAmount dispensePerAdministration = dose.maxDose().times(sites);

        boolean unitNameUsed = ctx.hasQuantityUnit();
        boolean durationSpecified = new BigDecimal(dur.duration()).signum() != 0;
        String finalDuration = dur.duration();
        ExactAmount writtenCourseTotal = null;
        ExactAmount courseTotal = null;
        Integer suggestedQuantity = null;

        if (!durationSpecified) {
            finalDuration = "0";
        } else if (!dose.minDose().isZero() && !frequencyCode.isEmpty()
                && splitter.withinDailyLimit(written, dispensePerAdministration, frequencyCode)) {
            BigDecimal dosingDays = intermittent != null
                    ? intermittent.treatmentDays()
                    : new BigDecimal(finalDuration).multiply(BigDecimal.valueOf(DispenseCalculator.findNDays(dur.durationUnit())));
            writtenCourseTotal = DispenseCalculator.exactDispenseTotal(dispensePerAdministration, dosingDays, frequencyCode);
            // A typed dispense unit (bottle, box) keeps the prescriber's own quantity: the total of the
            // written course still checks a stated drop count below, but is never offered as a quantity.
            if (!unitNameUsed) {
                courseTotal = writtenCourseTotal;
                suggestedQuantity = courseTotal.ceilingUnits();
            }
        }

        String courseDropCount = eyeContext ? eyeResolver.eyeDoseClause(instructions).courseCount() : null;
        if (eyeContext && courseDropCount != null && (writtenCourseTotal == null
                || ExactAmount.parse(courseDropCount).compareValueTo(writtenCourseTotal) != 0)) {
            return ParsedSig.refused(written, SigClarification.COURSE, ctx.customNote());
        }

        String finalRoute = resolveFinalRoute(schedule.route(), ctx.route());
        QuantityEligibility eligibility = !clarifications.isEmpty()
                ? QuantityEligibility.CLARIFY_REQUIRED
                : (suggestedQuantity != null && suggestedQuantity > 0
                        ? QuantityEligibility.CALCULABLE
                        : QuantityEligibility.MANUAL_ONLY);

        DosingStep step = new DosingStep(
                1, dose.minDose(), dose.maxDose(), dose.method(), finalRoute, frequencyCode,
                finalDuration, dur.durationUnit(), durationSpecified, prn, sites,
                courseTotal, intermittent, courseDropCount, writtenCourseTotal);

        return ParsedSig.builder(written, ctx.customNote())
                .steps(List.of(step))
                .minDose(dose.minDose())
                .maxDose(dose.maxDose())
                .method(dose.method())
                .route(finalRoute)
                .frequencyCode(frequencyCode)
                .duration(finalDuration)
                .durationUnit(dur.durationUnit())
                .durationSpecifiedByUser(durationSpecified)
                .prn(prn)
                .dispensingSites(sites)
                .courseTotal(courseTotal)
                .suggestedQuantity(suggestedQuantity)
                .eligibility(eligibility)
                .clarifications(clarifications)
                .residualNumericTokens(auditResidualNumericTokens(written))
                .suggestionSites(suggestionSites)
                .build();
    }

    /**
     * Reads {@code instructions} as a taper: every step states a dose, a frequency and a course
     * whose total was calculated. The reading does not depend on a typed dispense unit (each step's
     * written course total is summed); the caller offers it as the result only without one.
     *
     * @return ParsedSig the taper, or {@code null} when a step cannot be read as a taper step
     */
    private ParsedSig readTaper(String written, String instructions, ProductContext ctx, boolean eyeContext) {
        List<String> segments = splitter.splitTaperSteps(instructions);
        int segmentCount = segments.size();
        if (segmentCount > 1 && splitter.isTaperEndMarker(segments.get(segmentCount - 1))) {
            segmentCount--;
        }
        if (segmentCount < 2 || splitter.findMeasurementCondition(instructions) != null) {
            return null;
        }
        ExactAmount courseTotal = ExactAmount.ZERO;
        BigDecimal totalDays = BigDecimal.ZERO;
        List<DosingStep> steps = new ArrayList<>(segmentCount);
        String firstMethod = "";
        String firstRoute = "";
        String inheritedRoute = "";
        boolean coursePrn = false;
        ProductContext stepCtx = stepContext(ctx);

        for (int i = 0; i < segmentCount; i++) {
            String segment = stripTrailingCommas(segments.get(i));
            if (segment.isEmpty()) {
                return null;
            }
            String stepText = i == 0 ? segment : eyeResolver.inheritTaperContext(segment, firstMethod, inheritedRoute);
            if (stepText == null) {
                return null;
            }
            ParsedSig stepParsed = parseInternal(stepText, stepCtx, eyeContext);
            ExactAmount stepTotal = writtenCourseTotal(stepParsed);
            if (stepTotal == null || !stepParsed.durationSpecifiedByUser()
                    || stepParsed.frequencyCode().isEmpty() || stepParsed.maxDose().isZero()) {
                return null;
            }
            courseTotal = courseTotal.plus(stepTotal);
            BigDecimal stepDays = new BigDecimal(stepParsed.duration())
                    .multiply(BigDecimal.valueOf(DispenseCalculator.findNDays(stepParsed.durationUnit())));
            totalDays = totalDays.add(stepDays).min(BigDecimal.valueOf(Integer.MAX_VALUE));
            coursePrn |= stepParsed.prn();
            if (i == 0) {
                firstMethod = stepParsed.method();
                firstRoute = stepParsed.route();
            }
            if (i == 0 || eyeResolver.isEyeSite(inheritedRoute) || eyeResolver.isEyeSite(stepParsed.route())) {
                inheritedRoute = eyeResolver.dispensingSites(stepText, eyeContext) == 2 ? "each eye" : stepParsed.route();
            }
            DosingStep base = stepParsed.steps().get(0);
            steps.add(new DosingStep(
                    i + 1, base.minDose(), base.maxDose(), base.method(), base.route(),
                    base.frequencyCode(), base.duration(), base.durationUnit(), true,
                    base.prn(), base.dispensingSites(), base.courseTotal(), base.intermittent(), base.courseDropCount(),
                    base.writtenCourseTotal()));
        }

        DosingStep first = steps.get(0);
        int suggestedQty = courseTotal.ceilingUnits();
        return ParsedSig.builder(written, ctx.customNote())
                .steps(steps)
                .minDose(first.minDose())
                .maxDose(first.maxDose())
                .method(firstMethod)
                .route(firstRoute)
                .frequencyCode(first.frequencyCode())
                .duration(totalDays.stripTrailingZeros().toPlainString())
                .durationUnit("D")
                .durationSpecifiedByUser(true)
                .prn(coursePrn)
                .dispensingSites(first.dispensingSites())
                .courseTotal(courseTotal)
                .suggestedQuantity(suggestedQty)
                .eligibility(QuantityEligibility.CALCULABLE)
                .tapered(true)
                .build();
    }

    private SigClarification scheduleClarification(String instructions, boolean eyeContext) {
        for (String step : splitter.splitTaperSteps(instructions)) {
            SigClarification clarification = scheduleParser.readSchedule(step, eyeContext).clarification();
            if (clarification != null) {
                return clarification;
            }
        }
        return null;
    }

    private static String resolveFinalRoute(String parsedRoute, String existingRoute) {
        if (parsedRoute != null && !parsedRoute.isEmpty()) {
            return parsedRoute;
        }
        return "";
    }

    private static boolean isBenignProseNumber(List<SigToken> tokens, int idx) {
        if (idx > 0 && NON_DOSING_PROSE_PREFIXES.contains(tokens.get(idx - 1).lower())) {
            return true;
        }
        return idx + 1 < tokens.size() && NON_DOSING_PROSE_PREFIXES.contains(tokens.get(idx + 1).lower());
    }

    private static boolean isStandaloneSuspiciousNumber(List<SigToken> tokens, int idx) {
        SigToken prev = idx > 0 ? tokens.get(idx - 1) : null;
        SigToken next = idx + 1 < tokens.size() ? tokens.get(idx + 1) : null;
        boolean recognizedNeighbor = (prev != null && (prev.kind() == SigToken.Kind.METHOD_VERB
                || prev.kind() == SigToken.Kind.CONNECTOR
                || prev.kind() == SigToken.Kind.COMPARISON
                || prev.kind() == SigToken.Kind.PUNCTUATION))
                || (next != null && (next.kind() == SigToken.Kind.DOSE_UNIT
                || next.kind() == SigToken.Kind.TIME_UNIT
                || next.kind() == SigToken.Kind.FREQUENCY_CODE
                || next.kind() == SigToken.Kind.ROUTE_CODE
                || next.kind() == SigToken.Kind.EYE_SITE
                || next.kind() == SigToken.Kind.CONNECTOR
                || next.kind() == SigToken.Kind.PUNCTUATION));
        return !recognizedNeighbor;
    }
}
