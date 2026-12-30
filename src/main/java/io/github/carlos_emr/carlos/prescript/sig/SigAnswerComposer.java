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

import io.github.carlos_emr.carlos.prescript.sig.CourseCalculator.Total;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Doubtful;
import io.github.carlos_emr.carlos.prescript.sig.SigReading.TimedDose;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Makes the answer for the prescription card from what a direction says and the product it is for.
 *
 * <p>The quantity is all or nothing: one doubt anywhere withholds it. The other fields are filled as far as they are
 * certain, so that a direction with an unread remark still saves its dose and frequency.
 *
 * @since 2026-12-20
 */
final class SigAnswerComposer {

    private final SigTokens tokens;
    private final SigReading reading;
    private final ProductContext product;
    private final ProductForm form;
    private final SigReading.Step firstStep;
    private final Schedule often;
    private final Set<Doubtful> doubts = new LinkedHashSet<>();
    private final ProductDoseResolver resolver;
    private final ProductDoseResolver readOnlyResolver;
    private final Total total;

    private SigAnswerComposer(SigTokens tokens, SigReading reading, ProductContext product, ProductForm form,
            ProductStrength strength) {
        this.tokens = tokens;
        this.reading = reading;
        this.product = product;
        this.form = form;
        firstStep = reading.opening();
        often = savedSchedule();
        doubts.addAll(reading.doubts());
        Consumer<SigDoubt> doubt = why -> doubts.add(new Doubtful(why, ""));
        if (reading.steps().stream().flatMap(step -> step.doses().stream()).anyMatch(this::isSwallowedAtPlaceOfDrops)) {
            doubt.accept(SigDoubt.SITE_OF_AN_ORAL_PRODUCT);
        }
        if (reading.dispensed() != null && reading.dispensed().beside() && isEyeDoseWithoutSchedule()) {
            doubt.accept(SigDoubt.TOTAL_WITHOUT_SCHEDULE);
        }
        resolver = new ProductDoseResolver(product, form, strength, reading, doubt);
        readOnlyResolver = new ProductDoseResolver(product, form, strength, reading, ignored -> { });
        if (!resolver.isInjected() && WrittenStrengths.contradict(tokens, strength, form)) {
            doubt.accept(SigDoubt.STRENGTH_CONTRADICTS_COUNT);
        }
        checkAmountEvidence(strength);
        total = new CourseCalculator(reading, resolver, doubt).total();
        checkPharmacyCount(doubt);
    }

    /** Resolve roles before converting a product label, an application or a weekly total into a count. */
    private void checkAmountEvidence(ProductStrength strength) {
        TimedDose first = reading.firstDose();
        Dose dose = first == null ? null : first.dose();
        if (dose == null) {
            return;
        }
        for (int i = 0; !tokens.isEnd(i); i++) {
            if (!tokens.isNumber(i)) {
                continue;
            }
            DoseUnit.Written unit = DoseUnit.of(tokens.at(i + 1).word());
            if (unit == null) {
                continue;
            }
            if (dose.unit() == DoseUnit.APPLICATION && unit.unit() == DoseUnit.APPLICATION
                    && first.site() == null && tokens.is(i - 1, "eyes", "ears")) {
                unconfirmed(i - 1, i + 2);
            }
            if (dose.unit() == DoseUnit.VIAL && unit.unit() == DoseUnit.VIAL && dose.max().isAbove(ExactAmount.ONE)
                    && tokens.is(i + 2, "per", "/") && tokens.is(i + 3, "week")
                    && first.schedule() != null && first.schedule().weekdays().isEmpty()) {
                unconfirmed(i, i + 4);
            }
            if (!unit.unit().isStrength() || !tokens.isNumber(i + 2)) {
                continue;
            }
            // An explicit route, verb or named dosage form can independently introduce a count.
            if (dose.unit() == DoseUnit.UNSTATED && dose.strength() != null && reading.routes().isEmpty()
                    && reading.method().verb().isEmpty() && !DoseUnit.isFormInAStrength(tokens.at(i - 1).word())
                    && (form.isUnknown() || !strength.isComparableWith(unit.unit()))) {
                unconfirmed(i, i + 3);
            }
        }
    }

    private void unconfirmed(int from, int next) {
        doubts.add(new Doubtful(SigDoubt.UNCONFIRMED_AMOUNT, tokens.span(from, next).words()));
    }

    /**
     * An unresolved omission or stop must not hide an existing discrepancy with the written course.
     * Agreement with that course still cannot settle the schedule or authorize a suggestion.
     */
    private boolean canCheckWrittenCount() {
        return doubts.isEmpty() || doubts.stream().allMatch(doubt -> doubt.why().isUnresolvedCourseChange());
    }

    /** Compares the counts written for the pharmacy with the product and with what the course comes to. */
    private void checkPharmacyCount(Consumer<SigDoubt> doubt) {
        SigPhrase.Dispensed count = reading.dispensed();
        if (count != null && !form.isTakenIn(count.unit())) {
            doubt.accept(SigDoubt.UNIT_OF_ANOTHER_FORM);                           // "Qty: 30 tablets" of eye drops
        }
        if (!canCheckWrittenCount()) {
            return;
        }
        if (count != null && !agreesWithPharmacyCount() || !agreesWithCountsOfSteps()) {
            doubt.accept(SigDoubt.DISPENSED_DIFFERS);
        } else if (count != null && calculated() == 0 && !count.least().sameValue(count.amount())) {
            doubt.accept(SigDoubt.COUNT_OPEN);
        }
    }

    /**
     * Makes the answer.
     *
     * @param tokens   SigTokens the direction
     * @param reading  SigReading what it says
     * @param product  ProductContext the product
     * @param form     ProductForm its form
     * @param strength ProductStrength its strength
     * @param skipped  List of String passed text fragments set aside
     * @param singleFillCount BigDecimal proposed tablet or capsule count, or null
     * @return ParsedSig the answer
     */
    static ParsedSig compose(SigTokens tokens, SigReading reading, ProductContext product, ProductForm form,
            ProductStrength strength, List<String> skipped, BigDecimal singleFillCount) {
        return new SigAnswerComposer(tokens, reading, product, form, strength).answer(skipped, singleFillCount);
    }

    /** Only the comparison of one fill with the whole course may have failed. */
    static boolean confirmsRefillOrder(SigTokens tokens, SigReading reading, ProductContext product,
            ProductForm form, ProductStrength strength, ExactAmount fill, int repeats, BigDecimal courseDays) {
        SigPhrase.Dispensed order = reading.dispensed();
        if (order == null || order.beside() || !fill.sameValue(order.least()) || !fill.sameValue(order.amount())
                || reading.asNeeded() || reading.onOccasion() || !reading.doubts().isEmpty()) {
            return false;
        }
        var answer = new SigAnswerComposer(tokens, reading, product, form, strength);
        return answer.doubts.equals(Set.of(new Doubtful(SigDoubt.DISPENSED_DIFFERS, "")))
                && answer.agreesWithCountsOfSteps() && answer.countsTheDoses(order)
                && answer.total.complete() && answer.total.quantityUnit().isEmpty()
                && courseDays != null && courseDays.signum() > 0 && answer.total.days().sameValue(ExactAmount.of(courseDays))
                && answer.total.amount().sameValue(fill.times(BigDecimal.valueOf(1L + repeats)));
    }

    /** A length of treatment as the card shows it: {@code 4} and {@code W}. */
    record Length(String amount, String unit) {
    }

    /** How long a supply lasts, or {@code null} when anything but the length is in doubt. */
    static Length lengthCoveredBy(SigTokens tokens, SigReading reading, ProductContext product,
            ProductForm form, ProductStrength strength, ExactAmount supply) {
        if (product.hasQuantityUnit() || product.customNote()) {
            return null;
        }
        SigAnswerComposer answer = new SigAnswerComposer(tokens, reading, product, form, strength);
        if (!answer.doubts.stream().allMatch(doubt -> doubt.why() == SigDoubt.LAST_STEP_OPEN)) {
            return null;
        }
        // "1 tab BID x 4 doses": the course is what the written doses fill.
        ExactAmount days = new CourseCalculator(reading, answer.resolver, why -> { })
                .daysCoveredBy(reading.steps().getLast().doseCount() > 0 ? null : supply);
        if (days == null) {
            return null;
        }
        String unit = reading.steps().size() > 1 ? "D" : answer.unitOfPeriod(answer.frequencyCode());
        int each = unit.equals("M") ? 30 : unit.equals("W") ? 7 : 1;
        int whole = days.floorUnits();
        if (whole <= 0) {
            return null;
        }
        return whole % each == 0 ? new Length(String.valueOf(whole / each), unit.isEmpty() ? "D" : unit)
                : new Length(String.valueOf(whole), "D");
    }

    private ParsedSig answer(List<String> skipped, BigDecimal singleFillCount) {
        QuestionResolver questions = new QuestionResolver(tokens, reading, doubts);
        SigClarification question = questions.beforeSaving(form);
        // A note has no quantity, so a count of drops written in it contradicts nothing.
        SigClarification blocker = product.customNote()
                && (question == SigClarification.COURSE || question == SigClarification.ALLOCATION) ? null : question;
        SigClarification contradiction = blocker != null || product.customNote() ? null : questions.aboutNumbers();
        SigClarification effectiveBlocker = blocker != null ? blocker : contradiction;
        if (effectiveBlocker == null && conflictsWithWrittenCount(singleFillCount)) {
            effectiveBlocker = SigClarification.DISPENSING;
        }
        List<SigClarification> asked = effectiveBlocker == null ? List.of() : List.of(effectiveBlocker);
        boolean ownQuantity = product.hasQuantityUnit() || product.customNote();
        ExactAmount rawAmount = ownQuantity || !asked.isEmpty() ? ExactAmount.ZERO : quantityAmount();
        String quantityText = quantityText(rawAmount);
        String quantityUnit = quantityText.isEmpty() ? "" : quantityUnit();
        int quantity = quantityText.isEmpty() ? 0 : rawAmount.ceilingUnits();
        boolean atMost = quantity > 0 && reading.variableUse() && reading.dispensed() == null;
        Doubtful why = primaryDoubt();
        NoQuantityReason reason = quantity > 0 || ownQuantity ? null
                : rawAmount.isZero() ? reason(why) : NoQuantityReason.UNCLEAR;
        UnitCount units = savedDose();
        String length = length();
        String frequency = frequencyCode();
        boolean lasting = !length.equals("0");
        int places = asked.isEmpty() ? places() : 0;
        Site firstSite = firstStep.doses().isEmpty() ? null : firstStep.doses().getFirst().site();
        return new ParsedSig(units == null ? ExactAmount.ZERO : units.min(),
                units == null ? ExactAmount.ZERO : units.max(),
                reading.method().text(), new RouteResolver(tokens, reading, doubts).route(), frequency,
                length, lasting ? lengthUnit() : unitOfPeriod(frequency), lasting, reading.asNeeded(), quantity,
                reason, reason == NoQuantityReason.UNREAD_TEXT && why != null ? why.text() : "", asked,
                effectiveBlocker, places,
                places > 1 && firstSite != null ? firstSite.organ().word() : "",
                reading.steps().stream().anyMatch(SigReading.Step::calendarDependent),
                quantityText, quantityUnit, atMost, skipped, reading.use(),
                reading.firstDose() == null ? null : reading.firstDose().division());
    }

    /** A calculated suggestion alone cannot overrule the prescriber's quantity. */
    private boolean conflictsWithWrittenCount(BigDecimal proposed) {
        SigPhrase.Dispensed written = reading.dispensed();
        if (proposed == null || written == null || written.beside() || !canCheckWrittenCount()
                || !total.complete() || !total.quantityUnit().isEmpty() || !written.least().sameValue(written.amount())) {
            return false;
        }
        ExactAmount count = written.amount();
        return !count.isZero() && matchesCalculatedCount(count) && !count.sameValue(ExactAmount.ofBounded(proposed))
                && DispenseCountParser.ordered(tokens, DispenseCountParser.Evidence.COUNTED_COURSE)
                .stream().anyMatch(count::sameValue);
    }

    /** Selects the highest-severity doubt (Tier 1 unread > Tier 2 contradiction > Tier 3 ambiguity > Tier 4 open). */
    private Doubtful primaryDoubt() {
        Doubtful best = null;
        int bestTier = Integer.MAX_VALUE;
        for (Doubtful candidate : doubts) {
            int tier = severityTier(candidate.why());
            if (tier < bestTier) {
                best = candidate;
                bestTier = tier;
            }
        }
        return best;
    }

    private static int severityTier(SigDoubt doubt) {
        return switch (doubt) {
            case UNKNOWN_WORD, UNREAD_NUMBER, NOT_A_NUMBER, UNREAD_AMOUNT, UNCONFIRMED_AMOUNT, UNREAD_SCHEDULING_WORD,
                    UNREAD_STEP, UNFINISHED, BOUNDARY_WORDS, CONDITION_SCOPE, UNRESOLVED_OMISSION,
                    RELATIVE_STOP -> 1;
            case REVERSED_RANGE, RIGHT_EYE_OR_DAILY, SITE_OF_AN_ORAL_PRODUCT, SITES_DIFFER, TOTAL_DIFFERS,
                    CONFLICTING_FREQUENCIES, SCHEDULES_DIFFER, TIMES_DIFFER, SAME_TIME_TWICE, SAME_DAY_TWICE,
                    IMPLAUSIBLE_RATE, IMPLAUSIBLE_COUNT, COURSE_TOO_LONG, COURSE_TOO_SHORT, LENGTHS_DIFFER, OVER_MAXIMUM,
                    DOSE_OVER_MAXIMUM,
                    UNIT_OF_ANOTHER_FORM, UNITS_DIFFER, STRENGTH_CONTRADICTS_COUNT, ACTIVITY_MASS_MISMATCH,
                    DISPENSED_DIFFERS -> 2;
            case BOUNDARY_UNKNOWN, ALTERNATIVE_DOSE, ALTERNATIVE_SCHEDULE, TWO_DOSES, TWO_AMOUNTS, PACKAGE_SIZE, TWO_SCHEDULES,
                    TIMES_UNCLEAR, COUNT_OPEN, NUMBER_UNCLEAR, BIWEEKLY, SCHEDULE_WITHOUT_DOSE, OTHER_DAYS,
                    UNIT_MISSING, SITES_UNKNOWN, TOTAL_WITHOUT_SCHEDULE, STRENGTH_NOT_CONVERTIBLE,
                    STRENGTH_UNKNOWN, DOSE_IN_UNITS, STEP_INCOMPLETE, CALENDAR_UNRESOLVED,
                    MAXIMUM_NOT_COMPARABLE -> 3;
            case CONDITIONAL_DOSE, DOSE_CHANGE, FREQUENCY_CHANGE, EXTRA_DOSE, EXTRA_DOSE_AT_A_TIME, MAY_REPEAT,
                    LIMITED_USE, DOSE_LEFT_OUT, HOURLY_WHILE_AWAKE, LENGTH_OPEN, DAYS_OFF, DAYS_OF_A_PERIOD,
                    LAST_STEP_OPEN -> 4;
        };
    }

    private boolean isEyeDoseWithoutSchedule() {
        return firstStep.doseCount() == 0 && firstStep.doses().stream().anyMatch(dose -> dose.schedule() == null
                && dose.site() != null && dose.site().organ() == Site.Organ.EYE);
    }

    /** {@code 1 tab in both eyes}, {@code take 5 mL in the left ear}: one of the two is a mistake. */
    private boolean isSwallowedAtPlaceOfDrops(TimedDose dose) {
        if (dose.site() == null || !dose.site().isDropOrSpraySite()) {
            return false;
        }
        DoseUnit unit = dose.dose() == null ? DoseUnit.UNSTATED : dose.dose().unit();
        boolean taken = reading.method().verb().equals("take") || reading.routes().contains("PO");
        // "1 drop OU PO", "2 drops AD PO", "1 spray each nostril PO", or wrong organ (e.g. nostril on eye/ear drops)
        boolean byMouth = reading.routes().contains("PO");
        Site.Organ organ = dose.site().organ();
        // An ear can be the location of a patch. Only local administration units target the organ.
        boolean targeted = unit == DoseUnit.DROP || unit == DoseUnit.SPRAY
                || unit == DoseUnit.PUFF || unit == DoseUnit.APPLICATION;
        boolean wrongOrgan = targeted && (organ == Site.Organ.EYE || organ == Site.Organ.EAR)
                && form.excludesEyeAndEar()
                || organ == Site.Organ.EYE && (unit == DoseUnit.DROP && !form.canBeForEye()
                || form.is(ProductForm.Trait.EAR) && !form.is(ProductForm.Trait.EYE))
                || organ == Site.Organ.EAR && form.is(ProductForm.Trait.EYE) && !form.is(ProductForm.Trait.EAR)
                || organ == Site.Organ.NOSTRIL && (form.is(ProductForm.Trait.EYE) || form.is(ProductForm.Trait.EAR));
        return form.is(ProductForm.Trait.ORAL_SOLID) || unit == DoseUnit.TABLET || unit == DoseUnit.CAPSULE
                || byMouth || wrongOrgan || taken && (unit == DoseUnit.MILLILITRE || unit.isStrength());
    }

    // ---- the quantity

    private ExactAmount quantityAmount() {
        if (!doubts.isEmpty() && !isUseOpenOnly()) {
            return ExactAmount.ZERO;
        }
        if (reading.dispensed() != null) {
            return reading.dispensed().amount();
        }
        return total.complete() ? total.amount() : ExactAmount.ZERO;
    }

    /** Round a calculated tablet supply up only when the pharmacy has no explicit order to fill. */
    private String quantityText(ExactAmount amount) {
        if (amount.isZero()) {
            return "";
        }
        if (reading.dispensed() != null && !reading.dispensed().beside()) {
            return exactDecimal(amount);
        }
        return quantityUnit().isEmpty() ? String.valueOf(amount.ceilingUnits()) : decimal(amount);
    }

    private String quantityUnit() {
        SigPhrase.Dispensed count = reading.dispensed();
        return count == null || count.unit() == DoseUnit.UNSTATED ? total.quantityUnit() : measureOf(count.unit());
    }

    private static String measureOf(DoseUnit unit) {
        return switch (unit) {
            case MILLILITRE -> "mL";
            case GRAM -> "g";
            default -> "";
        };
    }

    /** A written strength may resolve to a count, weight or volume. Compare like units before comparing numbers. */
    private boolean matchesCourseUnit(SigPhrase.Dispensed count) {
        DoseUnit unit = count.unit();
        if (unit == DoseUnit.UNSTATED) {
            return true;
        }
        if (unit.isStrength() && unit != DoseUnit.GRAM) {
            return false;
        }
        if (total.quantityUnit().equals(measureOf(unit))) {
            return true;
        }
        // Without a calculated amount, a written supply may stand alone ("Mitte 30 g") or name
        // containers for an open course ("0.3 mg IM if needed. Dispense 2 pens").
        return !total.complete() && total.amount().isZero() && (unit == DoseUnit.VIAL
                || reading.steps().stream().flatMap(step -> step.doses().stream()).noneMatch(dose -> dose.dose() != null));
    }

    /** {@code 1 tab at onset, may repeat after 2 hours. Mitte 12}: at least what the plain use comes to. */
    private boolean isUseOpenOnly() {
        SigPhrase.Dispensed count = reading.dispensed();
        if (count == null || !count.least().sameValue(count.amount()) || !agreesWithCountsOfSteps()
                || !countsTheDoses(count)) {
            return false;
        }
        // A completed PRN course has already been capped. Any remaining conflict must be reviewed.
        boolean limited = !total.complete() && reading.asNeeded()
                && doubts.stream().anyMatch(doubt -> doubt.why() == SigDoubt.OVER_MAXIMUM);
        if (!doubts.stream().allMatch(doubt -> doubt.why().allowsDispensed()
                || limited && doubt.why() == SigDoubt.OVER_MAXIMUM)) {
            return false;
        }
        return total.complete() ? !total.amount().isAbove(count.amount())
                : count.amount().isAbove(total.amount());
    }

    /** Whether a count is of the same things as every dose. */
    private boolean countsTheDoses(SigPhrase.Dispensed count) {
        return matchesCourseUnit(count) && reading.steps().stream().flatMap(step -> step.doses().stream())
                .allMatch(dose -> dose.dose() == null || count.countsSameAs(dose.dose().unit()));
    }

    private int calculated() {
        return total.complete() ? total.amount().ceilingUnits() : 0;
    }

    /** A count for the pharmacy has to be of the same things as the doses, and equal to what the course comes to. */
    private boolean agreesWithPharmacyCount() {
        ExactAmount dispensed = reading.dispensed().amount();
        int count = dispensed.ceilingUnits();
        return countsTheDoses(reading.dispensed()) && (calculated() == 0
                || matchesCalculatedCount(dispensed)
                || isUsedForEvents() && dispensed.wholeValue() > 0 && count % calculated() == 0);
    }

    /** Exact match, or a whole dispense count rounding up a fractional total (never an under-dispense like 4.1 mL for 5 mL). */
    private boolean matchesCalculatedCount(ExactAmount dispensed) {
        return dispensed.sameValue(total.amount())
                || dispensed.wholeValue() > 0 && !total.amount().isAbove(dispensed)
                && calculated() == dispensed.wholeValue();
    }

    /** {@code 4 caps 1 hour before dental work}: the count may be for several of these events. */
    private boolean isUsedForEvents() {
        List<SigReading.TimedDose> doses = reading.steps().stream().flatMap(step -> step.doses().stream()).toList();
        return !doses.isEmpty() && doses.stream()
                .allMatch(dose -> dose.schedule() != null && dose.schedule().isOnce())
                && doses.getFirst().schedule().isForAnEvent();
    }

    /**
     * {@code x 7 days (7 tabs)} after another step: what this step or the whole course comes to. The only count of
     * drops, {@code (34 drops total)} at the end of a taper, is that of the whole course.
     */
    private boolean agreesWithCountsOfSteps() {
        List<SigReading.Step> steps = reading.steps();
        int last = steps.size() - 1;
        boolean onlyAtTheEnd = steps.stream().filter(step -> step.counted() != null).count() == 1
                && steps.get(last).counted() != null && steps.get(last).counted().unit() == DoseUnit.DROP;
        for (int k = 0; k < total.steps().size() && last > 0; k++) {
            SigPhrase.Dispensed counted = steps.get(k).counted();
            boolean agrees = counted == null || counted.amount().sameValue(total.amount())
                    || !onlyAtTheEnd && counted.amount().sameValue(total.steps().get(k));
            boolean sameThings = counted == null || matchesCourseUnit(counted) && steps.get(k).doses().stream()
                    .allMatch(dose -> dose.dose() != null && counted.countsSameAs(dose.dose().unit()));
            if (!agrees || !sameThings) {
                return false;
            }
        }
        return true;
    }

    private NoQuantityReason reason(Doubtful why) {
        if (why != null) {
            boolean nothingToShow = why.why().reason() == NoQuantityReason.UNREAD_TEXT && why.text().isBlank();
            return nothingToShow ? NoQuantityReason.UNCLEAR : why.why().reason();
        }
        List<TimedDose> doses = reading.steps().stream().flatMap(step -> step.doses().stream()).toList();
        if (doses.isEmpty() || doses.stream().anyMatch(dose -> dose.dose() == null)) {
            return NoQuantityReason.NO_DOSE;
        }
        return doses.stream().anyMatch(dose -> dose.schedule() == null)
                ? NoQuantityReason.NO_FREQUENCY : NoQuantityReason.NO_LENGTH;
    }

    // ---- the fields of the prescription

    /** The dose, or {@code null}. A range from high to low is saved as written, so that saving it is refused. */
    private UnitCount savedDose() {
        boolean certain = doubts.stream().noneMatch(doubt -> doubt.why().clearsDose());
        TimedDose first = reading.firstDose();
        Dose dose = certain && firstStep.hasOneAmount() && first != null ? first.dose() : null;
        UnitCount units = readOnlyResolver.resolve(dose);
        boolean reversed = units != null && dose != null && dose.reversed() && !dose.isPairOrRange()
                && !product.customNote();
        return reversed ? new UnitCount(units.max(), units.min()) : units;
    }

    /** How often the saved dose is taken. {@code 1 tab as needed, max TID} names nothing but how often at most. */
    private Schedule savedSchedule() {
        SigPhrase.Maximum limit = reading.maxima().size() == 1 ? reading.maxima().getFirst() : null;
        boolean limited = limit != null && limit.unit() == DoseUnit.DOSE && limit.days() > 0
                && limit.amount().wholeValue() > 0 && reading.asNeeded()
                && firstStep.doses().size() == 1 && firstStep.doses().getFirst().schedule() == null;
        return limited ? Schedule.rate(limit.amount().wholeValue(), limit.days()) : reading.regular().schedule();
    }

    private String frequencyCode() {
        if (often == null || often.isOnce() || reading.steps().stream().anyMatch(step -> step.course() != null
                && (step.course().offset() > 0 || step.course().counted() == Course.Counted.REPEATED_PHASE))) {
            return "";
        }
        // The times of several doses make one schedule only when everything was understood.
        SigReading.Step regular = reading.regular();
        Schedule first = regular.doses().isEmpty() ? null : regular.doses().getFirst().schedule();
        boolean certain = doubts.isEmpty() || first != null && often.code().equals(first.code());
        boolean decided = doubts.stream().noneMatch(doubt -> doubt.why().clearsFrequency());
        return certain && decided ? often.code() : "";
    }

    /** The course of the only step, or {@code null} when the length is that of several steps or cycles together. */
    private Course onlyCourse() {
        return reading.steps().size() == 1 && reading.cycles() == 0 ? firstStep.course() : null;
    }

    private String length() {
        if (doubts.stream().anyMatch(doubt -> doubt.why().clearsLength())) {
            return "0";                                    // open, unread, conflicting, or implausible length
        }
        Course course = onlyCourse();
        boolean units = course != null && course.counted() == Course.Counted.DAYS_OR_UNITS && !doubts.isEmpty();
        if (units) {
            return "0";                                                            // "2 tabs daily x 30"
        }
        if (course == null) {
            if (reading.cycles() > 0) {
                return reading.daysOff() > 0 && !total.days().isZero() ? decimal(total.days()) : "0";
            }
            // A pause between steps is outside the sum of active days unless cycles account for it.
            return reading.steps().size() == 1 || reading.daysOff() > 0 ? "0" : decimal(total.days());
        }
        return decimal(lengthUnit().equals("D") ? course.days() : course.amount());
    }

    private String lengthUnit() {
        Course course = onlyCourse();
        return course == null ? "D" : switch (course.unitDays()) {
            case 7 -> "W";
            case 30 -> "M";
            default -> "D";
        };
    }

    /**
     * Without a length, the unit the card counts in when it turns a quantity into one: weeks for {@code twice weekly}.
     */
    private String unitOfPeriod(String frequency) {
        if (frequency.isEmpty() || often == null) {
            return "";
        }
        int days = often.basis() == Schedule.Basis.CYCLE ? 1 : often.days();
        return days % 30 == 0 ? "M" : days % 7 == 0 ? "W" : "D";
    }

    /** {@code 1.5}; a length without a short decimal number, such as a third of a week, is rounded up. */
    private static String decimal(ExactAmount amount) {
        String exact = exactDecimal(amount);
        return exact.isEmpty() ? String.valueOf(amount.ceilingUnits()) : exact;
    }

    /** An explicit dispensing order must fit the card's decimal precision without rounding. */
    private static String exactDecimal(ExactAmount amount) {
        BigDecimal value = amount.numerator().divide(amount.denominator(), 6, RoundingMode.CEILING);
        if (value.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0
                || value.multiply(amount.denominator()).compareTo(amount.numerator()) != 0) {
            return "";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    // ---- conversions on the card

    /**
     * Into how many places the saved dose goes, for the card's own conversion between quantity and length; 0 when dose
     * and frequency alone do not say how long a quantity lasts.
     */
    private int places() {
        // Only the dose is in doubt, and the prescriber can still enter it on the card.
        boolean plain = firstStep.doses().stream().noneMatch(dose -> dose.division() != null)
                && doubts.stream().allMatch(doubt -> doubt.why().keepsPlaces())
                && reading.steps().size() == 1 && firstStep.doseCount() == 0
                && reading.maxima().isEmpty()
                && (reading.dispensed() == null || reading.dispensed().unit() == DoseUnit.DROP)
                && reading.cycles() == 0 && reading.daysOff() == 0 && !reading.again();
        if (!plain) {
            return 0;
        }
        if (firstStep.doses().isEmpty()) {
            return 1;
        }
        Schedule schedule = firstStep.schedule();
        boolean scheduled = firstStep.doses().stream().anyMatch(dose -> dose.schedule() != null);
        if (!firstStep.hasOneAmount() && !firstStep.hasNoAmount() || scheduled
                && (schedule == null || !schedule.isConvertible())) {
            return 0;
        }
        // A frequency code such as "BID 2 days weekly" cannot reconstruct part of a week after an edit.
        if (schedule != null && schedule.calendarDependent() && firstStep.course() != null
                && firstStep.course().days().wholeValue() % schedule.days() != 0) {
            return 0;
        }
        return placesOfEachTime();
    }

    /** One dose for each eye is one dose in two places; two doses at two times of day are one place each time. */
    private int placesOfEachTime() {
        Site all = null;
        for (TimedDose dose : firstStep.doses()) {
            Site site = dose.wholeDose() ? null : dose.site();
            if (site == null) {
                return 1;
            }
            all = all == null ? site : all.and(site);
        }
        // The card has no words for "each knee", so that it could not write the directions again.
        return all == null ? 1 : all.places() > 1 && all.organ() == Site.Organ.ELSEWHERE ? 0 : all.places();
    }
}
