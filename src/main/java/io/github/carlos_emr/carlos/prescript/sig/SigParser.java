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
import java.util.Set;
import java.util.regex.MatchResult;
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
            SigLexer.DEFAULT,
            SigClauseSplitter.DEFAULT,
            EyeSiteResolver.DEFAULT,
            ScheduleParser.DEFAULT,
            DoseParser.DEFAULT);

    private static final Pattern AS_NEEDED = Pattern.compile(
            "\\b(?:p\\.?r\\.?n|as\\s++(?:needed|required)|when\\s++needed)\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> NON_DOSING_PROSE_PREFIXES = Set.of(
            "type", "stage", "grade", "class", "level", "phase", "step", "tier", "ext", "extension",
            "room", "suite", "floor", "line", "call", "dial", "age", "years", "year");

    private final SigLexer lexer;
    private final SigClauseSplitter splitter;
    private final EyeSiteResolver eyeResolver;
    private final ScheduleParser scheduleParser;
    private final DoseParser doseParser;

    /**
     * Constructs a parser from its five collaborating components.
     *
     * @param lexer          SigLexer lexical scanner
     * @param splitter       SigClauseSplitter clause splitter
     * @param eyeResolver    EyeSiteResolver ophthalmic site resolver
     * @param scheduleParser ScheduleParser schedule and duration parser
     * @param doseParser     DoseParser dose and strength-conversion parser
     */
    public SigParser(SigLexer lexer, SigClauseSplitter splitter, EyeSiteResolver eyeResolver,
            ScheduleParser scheduleParser, DoseParser doseParser) {
        this.lexer = lexer == null ? SigLexer.DEFAULT : lexer;
        this.splitter = splitter == null ? SigClauseSplitter.DEFAULT : splitter;
        this.eyeResolver = eyeResolver == null ? EyeSiteResolver.DEFAULT : eyeResolver;
        this.scheduleParser = scheduleParser == null ? ScheduleParser.DEFAULT : scheduleParser;
        this.doseParser = doseParser == null ? DoseParser.DEFAULT : doseParser;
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

    private ParsedSig parseNormalised(String written, ProductContext ctx) {
        ParsedSig parsed = parseInternal(written, ctx, false);

        // A custom note keeps no quantity, so a count written in it has nothing to disagree with.
        if (!ctx.customNote() && parsed.suggestedQuantity() != null && parsed.suggestedQuantity() > 0) {
            String recordedUnit = ctx.hasQuantityUnit() ? ctx.unitName().strip() : null;
            if (DispenseCalculator.conflictingDispenseCount(
                    written, BigDecimal.valueOf(parsed.suggestedQuantity()), recordedUnit)) {
                List<String> updated = new ArrayList<>(parsed.clarifications());
                updated.add(CLARIFY_DISPENSING);
                return new ParsedSig(
                        parsed.rawText(), parsed.steps(), parsed.minDose(), parsed.maxDose(),
                        parsed.method(), parsed.route(), parsed.frequencyCode(),
                        parsed.duration(), parsed.durationUnit(), parsed.durationSpecifiedByUser(),
                        parsed.prn(), parsed.dispensingSites(), parsed.courseTotal(), 0,
                        QuantityEligibility.CLARIFY_REQUIRED, updated, parsed.residualNumericTokens(),
                        parsed.reversedBounds(), parsed.customNote(), parsed.tapered());
            }
        }
        return parsed;
    }

    /** Returns {@code parsed} with {@code rawText} as its raw text, so the result keeps the directions as written. */
    private static ParsedSig withRawText(ParsedSig parsed, String rawText) {
        if (parsed.rawText().equals(rawText)) {
            return parsed;
        }
        return new ParsedSig(
                rawText, parsed.steps(), parsed.minDose(), parsed.maxDose(),
                parsed.method(), parsed.route(), parsed.frequencyCode(),
                parsed.duration(), parsed.durationUnit(), parsed.durationSpecifiedByUser(),
                parsed.prn(), parsed.dispensingSites(), parsed.courseTotal(), parsed.suggestedQuantity(),
                parsed.eligibility(), parsed.clarifications(), parsed.residualNumericTokens(),
                parsed.reversedBounds(), parsed.customNote(), parsed.tapered());
    }

    /**
     * Checks proposed written directions (including every taper step) for ophthalmic or schedule
     * ambiguities requiring prescriber clarification before save.
     *
     * <p>Reads the {@link SigText} normal form; directions above {@link SigText#MAX_LENGTH} are not
     * read and need no clarification.
     *
     * @param instructions String proposed written directions, possibly {@code null}
     * @param drugForm     String product dosage form, possibly {@code null}
     * @return String clarification prompt when clarification is required, otherwise {@code null}
     */
    public String eyeDirectionClarification(String instructions, String drugForm) {
        if (instructions == null) {
            return null;
        }
        SigText sigText = SigText.of(instructions);
        if (sigText.tooLong()) {
            return null;
        }
        String admin = administrationText(sigText.text(), drugForm, false);
        boolean eyeContext = eyeResolver.isEyeDirection(admin, drugForm);
        String clarification = scheduleClarification(admin, eyeContext);
        if (clarification != null) {
            return clarification;
        }
        if (!eyeContext) {
            return null;
        }
        boolean taper = splitter.hasMultipleDosingSteps(admin);
        if (taper || eyeResolver.eyeDoseClause(admin).courseCount() != null) {
            ProductContext previewCtx = ProductContext.ofForm(drugForm);
            if (taper) {
                ParsedSig taperResult = parseTaper(admin, admin, previewCtx, true);
                if (taperResult == null) {
                    return CLARIFY_TAPER;
                }
            } else {
                ParsedSig single = parseSingleStep(admin, admin, previewCtx, true);
                if (single.courseTotal() == null) {
                    return CLARIFY_COURSE;
                }
            }
        }
        return null;
    }

    /**
     * Returns the site multiplier to use when converting between a structured dose and a supply
     * quantity on the prescription card ({@code 2} bilateral per-eye, {@code 1} standard/total,
     * {@code 0} to withhold automatic suggestion).
     *
     * <p>Reads the {@link SigText} normal form; directions above {@link SigText#MAX_LENGTH} are not
     * read, so no quantity is suggested from them ({@code 0}).
     *
     * @param trimmedWritten String directions trimmed of product heading and dispensing footer
     * @param drugForm       String product dosage form, possibly {@code null}
     * @return int {@code 0}, {@code 1}, or {@code 2}
     */
    public int quantitySuggestionSites(String trimmedWritten, String drugForm) {
        SigText sigText = SigText.of(trimmedWritten);
        if (sigText.tooLong()) {
            return 0;
        }
        String written = sigText.text();
        String directions = administrationText(written, drugForm, false);
        String dosing = splitter.dosingClause(directions);
        if (splitter.hasMultipleDosingSteps(directions)
                || splitter.hasDailyLimit(written)
                || DispenseCalculator.hasWrittenDispenseCount(written)
                || scheduleParser.hasNonUniformSuggestionMarker(dosing)) {
            return 0;
        }
        boolean eyeContext = eyeResolver.isEyeDirection(directions, drugForm);
        if (eyeContext) {
            if (eyeDirectionClarification(directions, drugForm) != null) {
                return 0;
            }
        } else {
            ScheduleResult schedule = scheduleParser.readSchedule(directions, false);
            if (schedule.clarification() != null
                    || (schedule.frequency() == null && hasSchedule(written))
                    || scheduleParser.hasSeparateParenthesizedDose(directions, schedule, ProductContext.ofForm(drugForm))) {
                return 0;
            }
        }
        return eyeResolver.dispensingSites(directions, eyeContext);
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

        if (splitter.hasTaperSeparator(instructions)) {
            String clarification = scheduleClarification(instructions, eyeContext);
            if (clarification != null) {
                return ParsedSig.refused(written, clarification, ctx.customNote());
            }
            ParsedSig taper = parseTaper(written, instructions, ctx, eyeContext);
            if (taper != null) {
                return taper;
            }
            if (!ctx.hasQuantityUnit() && splitter.hasMultipleDosingSteps(instructions)) {
                ParsedSig unitDoses = parseUnitDoseSequence(written, instructions, ctx, eyeContext);
                return unitDoses != null ? unitDoses : ParsedSig.refused(written, CLARIFY_TAPER, ctx.customNote());
            }
        }
        return parseSingleStep(written, instructions, ctx, eyeContext);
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
            return new ParsedSig(
                    whole.rawText(), List.of(), ExactAmount.ZERO, ExactAmount.ZERO, whole.method(), whole.route(),
                    whole.frequencyCode(), whole.duration(), whole.durationUnit(), whole.durationSpecifiedByUser(),
                    whole.prn(), whole.dispensingSites(), null, null, QuantityEligibility.CLARIFY_REQUIRED,
                    whole.clarifications(), whole.residualNumericTokens(), false, whole.customNote(), false);
        }
        // One frequency is saved for the whole sequence only when every step reads it: a frequency
        // written in one step alone ("at bedtime, then 2 tabs OD") is not the course's.
        for (String stepFrequency : stepFrequencies) {
            if (!whole.frequencyCode().isEmpty() && !whole.frequencyCode().equalsIgnoreCase(stepFrequency)) {
                return null;
            }
        }
        boolean summed = totalDays != null;
        return new ParsedSig(
                whole.rawText(), List.of(), ExactAmount.ZERO, ExactAmount.ZERO, whole.method(), whole.route(),
                whole.frequencyCode(), summed ? totalDays.stripTrailingZeros().toPlainString() : whole.duration(),
                summed ? "D" : whole.durationUnit(), summed || whole.durationSpecifiedByUser(),
                whole.prn(), whole.dispensingSites(), null, null, QuantityEligibility.MANUAL_ONLY,
                whole.clarifications(), whole.residualNumericTokens(), false, whole.customNote(), false);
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
        List<String> clarifications = new ArrayList<>();
        if (schedule.clarification() != null) {
            clarifications.add(schedule.clarification());
        }

        boolean separateDose = !eyeContext && scheduleParser.hasSeparateParenthesizedDose(instructions, schedule, ctx);
        MatchResult freqMatch = separateDose ? null : schedule.frequency();
        String frequencyCode = freqMatch == null ? "" : schedule.frequencyCode();
        int frequencyStart = freqMatch == null ? -1 : freqMatch.start();
        int frequencyEnd = freqMatch == null ? -1 : freqMatch.end();

        String dosing = splitter.dosingClause(instructions, Math.max(0, frequencyEnd));
        // A withheld schedule saves no frequency, but the dose is still read where it is written.
        MatchResult doseFrequency = separateDose ? null : schedule.doseFrequency();
        DoseResult dose = doseParser.parse(instructions, dosing, schedule.doseRoute(),
                doseFrequency == null ? -1 : doseFrequency.start(), doseFrequency == null ? -1 : doseFrequency.end(),
                separateDose, ctx);

        if (dose.reversedBounds()) {
            clarifications.add(CLARIFY_REVERSED_BOUNDS);
            return new ParsedSig(
                    written, List.of(), dose.minDose(), dose.maxDose(), "", "", "", "0", "",
                    false, false, 0, null, 0, QuantityEligibility.CLARIFY_REQUIRED,
                    clarifications, List.of(), true, ctx.customNote(), false);
        }

        IntermittentCourse intermittent = schedule.intermittent();
        DurationResult dur = scheduleParser.readDuration(dosing, frequencyCode, frequencyStart, frequencyEnd, intermittent);
        int sites = eyeResolver.dispensingSites(instructions, eyeContext);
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
            return ParsedSig.refused(written, CLARIFY_COURSE, ctx.customNote());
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
                courseTotal, intermittent, courseDropCount);

        return new ParsedSig(
                written, List.of(step), dose.minDose(), dose.maxDose(), dose.method(), finalRoute,
                frequencyCode, finalDuration, dur.durationUnit(), durationSpecified, prn, sites,
                courseTotal, suggestedQuantity, eligibility, clarifications,
                auditResidualNumericTokens(written), false, ctx.customNote(), false);
    }

    private ParsedSig parseTaper(String written, String instructions, ProductContext ctx, boolean eyeContext) {
        if (ctx.hasQuantityUnit()) {
            return null;
        }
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
            if (stepParsed.courseTotal() == null || !stepParsed.durationSpecifiedByUser()
                    || stepParsed.frequencyCode().isEmpty() || stepParsed.maxDose().isZero()) {
                return null;
            }
            courseTotal = courseTotal.plus(stepParsed.courseTotal());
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
                    base.prn(), base.dispensingSites(), base.courseTotal(), base.intermittent(), base.courseDropCount()));
        }

        DosingStep first = steps.get(0);
        int suggestedQty = courseTotal.ceilingUnits();
        return new ParsedSig(
                written, steps, first.minDose(), first.maxDose(), firstMethod, firstRoute,
                first.frequencyCode(), totalDays.stripTrailingZeros().toPlainString(), "D",
                true, coursePrn, first.dispensingSites(), courseTotal, suggestedQty,
                QuantityEligibility.CALCULABLE, List.of(), List.of(), false, ctx.customNote(), true);
    }

    private String scheduleClarification(String instructions, boolean eyeContext) {
        for (String step : splitter.splitTaperSteps(instructions)) {
            String clarification = scheduleParser.readSchedule(step, eyeContext).clarification();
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
