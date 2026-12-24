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
import java.util.ArrayList;
import java.util.EnumSet;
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

    /** Doubts about how often the dose is taken: the frequency is then left for the prescriber to choose. */
    private static final Set<SigDoubt> SCHEDULE_OPEN = EnumSet.of(SigDoubt.ALTERNATIVE_SCHEDULE, SigDoubt.TWO_SCHEDULES,
            SigDoubt.SCHEDULES_DIFFER, SigDoubt.TIMES_DIFFER, SigDoubt.TIMES_UNCLEAR, SigDoubt.SAME_TIME_TWICE,
            SigDoubt.SAME_DAY_TWICE, SigDoubt.BIWEEKLY,
            SigDoubt.SCHEDULE_WITHOUT_DOSE, SigDoubt.OTHER_DAYS, SigDoubt.RIGHT_EYE_OR_DAILY,
            SigDoubt.HOURLY_WHILE_AWAKE, SigDoubt.TWO_AMOUNTS,
            SigDoubt.IMPLAUSIBLE_RATE, SigDoubt.DOSE_LEFT_OUT,
            // The directions hold a second frequency, or a second dose on a condition. Neither is the frequency.
            SigDoubt.CONDITIONAL_DOSE, SigDoubt.FREQUENCY_CHANGE, SigDoubt.EXTRA_DOSE_AT_A_TIME,
            SigDoubt.STEP_INCOMPLETE, SigDoubt.LAST_STEP_OPEN, SigDoubt.UNREAD_STEP);

    /** Doubts about which number is the dose: {@code 14 tablets (1 tablet BID)}, {@code 30 g (thin layer BID)}. */
    private static final Set<SigDoubt> DOSE_OPEN =
            EnumSet.of(SigDoubt.TWO_AMOUNTS, SigDoubt.PACKAGE_SIZE, SigDoubt.NOT_A_NUMBER);

    /** Doubts about how many units of the product hold the written amount of drug. The dose is then left open. */
    private static final Set<SigDoubt> STRENGTH_OPEN = EnumSet.of(SigDoubt.STRENGTH_NOT_CONVERTIBLE,
            SigDoubt.STRENGTH_UNKNOWN,
            SigDoubt.DOSE_IN_UNITS);

    /** Doubts about how often or how long the medicine is used. A written count for the pharmacy does not need that. */
    private static final Set<SigDoubt> USE_OPEN = EnumSet.of(SigDoubt.MAY_REPEAT, SigDoubt.LIMITED_USE,
            SigDoubt.DOSE_LEFT_OUT, SigDoubt.EXTRA_DOSE, SigDoubt.EXTRA_DOSE_AT_A_TIME, SigDoubt.LENGTH_OPEN,
            SigDoubt.DOSE_CHANGE, SigDoubt.FREQUENCY_CHANGE,
            SigDoubt.CONDITIONAL_DOSE, SigDoubt.MAXIMUM_NOT_COMPARABLE, SigDoubt.LAST_STEP_OPEN,
            SigDoubt.DAYS_OFF, SigDoubt.DAYS_OF_A_PERIOD);

    private final SigTokens tokens;
    private final SigReading reading;
    private final ProductContext product;
    private final ProductForm form;
    private final SigReading.Step firstStep;
    private final Schedule often;
    private final Set<Doubtful> doubts = new LinkedHashSet<>();
    private final ProductDoseResolver resolver;
    private final Total total;

    private SigAnswerComposer(SigTokens tokens, SigReading reading, ProductContext product, ProductForm form) {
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
        resolver = new ProductDoseResolver(product, form, reading, doubt);
        total = new CourseCalculator(reading, resolver, doubt).total();
        checkPharmacyCount(doubt);
    }

    /** Compares the counts written for the pharmacy with the product and with what the course comes to. */
    private void checkPharmacyCount(Consumer<SigDoubt> doubt) {
        SigPhrase.Dispensed count = reading.dispensed();
        if (count != null && !form.isTakenIn(count.unit())) {
            doubt.accept(SigDoubt.UNIT_OF_ANOTHER_FORM);                           // "Qty: 30 tablets" of eye drops
        }
        if (!doubts.isEmpty()) {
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
     * @param tokens  SigTokens the direction
     * @param reading SigReading what it says
     * @param product ProductContext the product
     * @param form    ProductForm its form
     * @return ParsedSig the answer
     */
    static ParsedSig compose(SigTokens tokens, SigReading reading, ProductContext product, ProductForm form) {
        return new SigAnswerComposer(tokens, reading, product, form).answer();
    }

    /** A length of treatment as the card shows it: {@code 4} and {@code W}. */
    record Length(String amount, String unit) {
    }

    /** How long a supply lasts, or {@code null} when anything but the length is in doubt. */
    static Length lengthCoveredBy(SigTokens tokens, SigReading reading, ProductContext product,
            ProductForm form, ExactAmount supply) {
        SigAnswerComposer answer = new SigAnswerComposer(tokens, reading, product, form);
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
        int whole = days.wholeValue();
        return whole % each == 0 ? new Length(String.valueOf(whole / each), unit.isEmpty() ? "D" : unit)
                : new Length(String.valueOf(whole), "D");
    }

    private ParsedSig answer() {
        QuestionResolver questions = new QuestionResolver(tokens, reading, doubts);
        SigClarification question = questions.beforeSaving(form);
        // A note has no quantity, so a count of drops written in it contradicts nothing.
        SigClarification blocker = product.customNote()
                && (question == SigClarification.COURSE || question == SigClarification.ALLOCATION) ? null : question;
        SigClarification contradiction = blocker != null || product.customNote() ? null : questions.aboutNumbers();
        List<SigClarification> asked = new ArrayList<>();
        if (blocker != null || contradiction != null) {
            asked.add(blocker != null ? blocker : contradiction);
        }
        boolean ownQuantity = product.hasQuantityUnit() || product.customNote();
        int quantity = ownQuantity || !asked.isEmpty() ? 0 : quantity();
        Doubtful why = doubts.isEmpty() ? null : doubts.iterator().next();
        NoQuantityReason reason = quantity > 0 || ownQuantity ? null : reason(why);
        UnitCount units = savedDose();
        String length = length();
        String frequency = frequencyCode();
        boolean lasting = !length.equals("0");
        int places = asked.isEmpty() ? places() : 0;
        return new ParsedSig(units == null ? ExactAmount.ZERO : units.min(),
                units == null ? ExactAmount.ZERO : units.max(),
                reading.method().text(), new RouteResolver(tokens, reading, doubts).route(), frequency,
                length, lasting ? lengthUnit() : unitOfPeriod(frequency), lasting, reading.asNeeded(), quantity,
                reason, reason == NoQuantityReason.UNREAD_TEXT ? why.text() : "", asked, blocker, places,
                places > 1 ? firstStep.doses().getFirst().site().organ().word() : "",
                reading.steps().stream().anyMatch(SigReading.Step::calendarDependent));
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
        // "1 drop OU PO", "4 drops OU" on an otic product
        boolean eyeByMouth = dose.site().organ() == Site.Organ.EYE && reading.routes().contains("PO");
        boolean wrongOrgan = dose.site().organ() == Site.Organ.EYE && form.is(ProductForm.Trait.EAR)
                || dose.site().organ() == Site.Organ.EAR && form.is(ProductForm.Trait.EYE);
        return form.is(ProductForm.Trait.ORAL_SOLID) || unit == DoseUnit.TABLET || unit == DoseUnit.CAPSULE
                || eyeByMouth || wrongOrgan || taken && (unit == DoseUnit.MILLILITRE || unit.isStrength());
    }

    // ---- the quantity

    private int quantity() {
        if (!doubts.isEmpty() && !isUseOpenOnly()) {
            return 0;
        }
        return reading.dispensed() != null ? reading.dispensed().amount().ceilingUnits() : calculated();
    }

    /** {@code 1 tab at onset, may repeat after 2 hours. Mitte 12}: at least what the plain use comes to. */
    private boolean isUseOpenOnly() {
        SigPhrase.Dispensed count = reading.dispensed();
        if (count == null || !count.least().sameValue(count.amount()) || !agreesWithCountsOfSteps()
                || !countsTheDoses(count)) {
            return false;
        }
        boolean limited = reading.asNeeded()
                && doubts.stream().anyMatch(doubt -> doubt.why() == SigDoubt.OVER_MAXIMUM);
        if (!doubts.stream().allMatch(doubt -> USE_OPEN.contains(doubt.why())
                || limited && doubt.why() == SigDoubt.OVER_MAXIMUM)) {
            return false;
        }
        if (limited && total.complete()) {
            // "every 4 hours as needed, max 4 tabs a day x 5 days, disp 20"
            return calculated() == count.amount().ceilingUnits();
        }
        return total.complete() ? calculated() <= count.amount().ceilingUnits()
                : count.amount().isAbove(total.amount());
    }

    /** Whether a count is of the same things as every dose. */
    private boolean countsTheDoses(SigPhrase.Dispensed count) {
        return reading.steps().stream().flatMap(step -> step.doses().stream())
                .allMatch(dose -> dose.dose() == null || count.countsSameAs(dose.dose().unit()));
    }

    private int calculated() {
        return total.complete() ? total.amount().ceilingUnits() : 0;
    }

    /** A count for the pharmacy has to be of the same things as the doses, and equal to what the course comes to. */
    private boolean agreesWithPharmacyCount() {
        int count = reading.dispensed().amount().ceilingUnits();
        return countsTheDoses(reading.dispensed()) && (calculated() == 0 || calculated() == count
                || isUsedForEvents() && count % calculated() == 0);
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
            boolean sameThings = counted == null || steps.get(k).doses().stream()
                    .allMatch(dose -> counted.countsSameAs(dose.dose().unit()));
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
        boolean certain = doubts.stream().noneMatch(doubt -> DOSE_OPEN.contains(doubt.why()));
        Dose dose = certain && firstStep.hasOneAmount() ? reading.firstDose().dose() : null;
        UnitCount units = resolver.resolve(dose);
        boolean reversed = units != null && dose.reversed() && !dose.isPairOrRange() && !product.customNote();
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
        if (often == null || often.isOnce()) {
            return "";
        }
        // The times of several doses make one schedule only when everything was understood.
        Schedule first = reading.regular().doses().getFirst().schedule();
        boolean certain = doubts.isEmpty() || first != null && often.code().equals(first.code());
        boolean decided = doubts.stream().noneMatch(doubt -> SCHEDULE_OPEN.contains(doubt.why()));
        return certain && decided ? often.code() : "";
    }

    /** The course of the only step, or {@code null} when the length is that of several steps together. */
    private Course onlyCourse() {
        return reading.steps().size() == 1 ? firstStep.course() : null;
    }

    private String length() {
        if (doubts.stream().anyMatch(doubt -> doubt.why() == SigDoubt.LAST_STEP_OPEN
                || doubt.why() == SigDoubt.UNREAD_STEP)) {
            return "0";                                    // "1 tab BID x 7 days then BID prn": how long is not written
        }
        Course course = onlyCourse();
        boolean units = course != null && course.counted() == Course.Counted.DAYS_OR_UNITS && !doubts.isEmpty();
        if (units) {
            return "0";                                                            // "2 tabs daily x 30"
        }
        if (course == null) {
            return reading.steps().size() == 1 ? "0" : decimal(total.days());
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
        if (frequency.isEmpty()) {
            return "";
        }
        int days = often.basis() == Schedule.Basis.CYCLE ? 1 : often.days();
        return days % 30 == 0 ? "M" : days % 7 == 0 ? "W" : "D";
    }

    /** {@code 1.5}; a length without a short decimal number, such as a third of a week, is rounded up. */
    private static String decimal(ExactAmount amount) {
        BigDecimal value = amount.numerator().divide(amount.denominator(), 3, RoundingMode.CEILING);
        boolean exact = value.multiply(amount.denominator()).compareTo(amount.numerator()) == 0;
        BigDecimal shown = exact
                ? value.min(BigDecimal.valueOf(Integer.MAX_VALUE)) : BigDecimal.valueOf(amount.ceilingUnits());
        return shown.signum() == 0 ? "0" : shown.stripTrailingZeros().toPlainString();
    }

    // ---- conversions on the card

    /**
     * Into how many places the saved dose goes, for the card's own conversion between quantity and length; 0 when dose
     * and frequency alone do not say how long a quantity lasts.
     */
    private int places() {
        // Only the dose is in doubt, and the prescriber can still enter it on the card.
        boolean plain = doubts.stream().allMatch(doubt -> STRENGTH_OPEN.contains(doubt.why()))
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
                && (schedule == null || !DispenseCalculator.isConvertible(schedule))) {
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
        return all.places() > 1 && all.organ() == Site.Organ.ELSEWHERE ? 0 : all.places();
    }
}
