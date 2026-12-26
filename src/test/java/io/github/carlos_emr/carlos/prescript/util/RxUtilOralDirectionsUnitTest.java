/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("prescription")
@DisplayName("Oral prescription quantities from written directions")
@ExtendWith(MockInvocationReleaseExtension.class)
class RxUtilOralDirectionsUnitTest extends CarlosUnitTestBase {

    // Each schedule has a hand-counted number of administrations, independent of the parser
    // and its frequency tables. Fractional courses below all give whole administration counts.
    private record Course(String text, String frequency, String duration, String unit, int administrations) {}

    private static final List<Course> COURSES = List.of(
            new Course("once a day for 5 days", "OD", "5", "D", 5),
            new Course("(OD) x 7 days", "OD", "7", "D", 7),
            new Course("b.i.d. x 10 days", "BID", "10", "D", 20),
            new Course("twice daily x 1 week", "BID", "1", "W", 14),
            new Course("2x/day for 1.5 weeks", "BID", "1.5", "W", 21),
            new Course("3 times per day x 10d", "TID", "10", "D", 30),
            new Course("three times a day for 14 days", "TID", "14", "D", 42),
            new Course("QID x 5/7", "QID", "5", "D", 20),
            new Course("every 6 hours for 2.5 days", "Q6H", "2.5", "D", 10),
            new Course("q8h x 2/52", "Q8H", "2", "W", 42),
            new Course("every twelve hours x1.5w", "Q12H", "1.5", "W", 21),
            new Course("QHS for 7 days", "QHS", "7", "D", 7),
            new Course("daily x 1/12", "OD", "1", "M", 30),
            new Course("once weekly for 8 weeks", "Q1Week", "8", "W", 8),
            new Course("twice weekly x 6 weeks", "twice weekly", "6", "W", 12),
            new Course("once every two weeks for 6 weeks", "Q2Week", "6", "W", 3),
            new Course("every 14 days for 8 weeks", "Q2Week", "8", "W", 4),
            new Course("monthly x 3 months", "Q1Month", "3", "M", 3));

    private static Prescription prescription(String text, String strength, String form) {
        var rx = new Prescription(0, "999998", 0);
        rx.setSpecial(text);
        rx.setDosage(strength);
        rx.setDrugForm(form);
        return rx;
    }

    // The last three columns express the minimum and maximum administered amount over a
    // common denominator. Keep the expected arithmetic integral through the final ceiling.
    @ParameterizedTest(name = "{0} with {1} {2}")
    @CsvSource(delimiter = '|', value = {
            "Take 1 g PO                        | 500 mg        | TABLET     | 2  | 2  | 1",
            "Take 500 micrograms orally         | 0.25mg        | TABLET     | 2  | 2  | 1",
            "Take .25 mg by mouth               | 500 mcg       | TABLET     | 1  | 1  | 2",
            "Take 125 mg PO                     | 500.0mg       | TABLET     | 1  | 1  | 4",
            "Take 1.25 mg PO                    | .5mg          | TABLET     | 5  | 5  | 2",
            "Take 0.75 g po                     | 250 mg        | CAPSULE    | 3  | 3  | 1",
            "Take 250-500 mg PO                 | 250.0 mg      | CAPSULE    | 1  | 2  | 1",
            "Take 1000 mg PO                    | 500 mg        | TABLET XR  | 2  | 2  | 1",
            "Take TWO capsules orally           | 100 mg        | CAPSULE    | 2  | 2  | 1",
            "1/3 tablet by mouth                | 100 mg        | TABLET     | 1  | 1  | 3",
            "Take 2/3 tab PO                    | 100 mg        | TABLET     | 2  | 2  | 3",
            "Take 1 1/2 tablets PO              | 100 mg        | TABLET     | 3  | 3  | 2",
            "Take 2 and 1/2 tabs PO             | 100 mg        | TABLET     | 5  | 5  | 2",
            "Take one and a half tablets PO     | 100 mg        | TABLET     | 3  | 3  | 2",
            "Take ¼ tablet PO                      | 100 mg        | TABLET     | 1  | 1  | 4",
            "Take 1¾ tablets PO                    | 100 mg        | TABLET     | 7  | 7  | 4",
            "Take 2 ½ tablets PO                | 100 mg        | TABLET     | 5  | 5  | 2",
            "Take half a tablet PO                 | 100 mg        | TABLET     | 1  | 1  | 2",
            "Take one half tablet PO               | 100 mg        | TABLET     | 1  | 1  | 2",
            "Take a quarter tablet PO              | 100 mg        | TABLET     | 1  | 1  | 4",
            "Take 1½ to 2 tablets PO               | 100 mg        | TABLET     | 3  | 4  | 2",
            "Take 1/2 to 1 1/2 tablets PO          | 100 mg        | TABLET     | 1  | 3  | 2",
            "Take 30 to 60 min before food 1 tab PO | 100 mg        | TABLET     | 1  | 1  | 1",
            "Take 1 to 2 hours before meals 2 tabs | 100 mg        | TABLET     | 2  | 2  | 1",
            "Take 1/2 to 2 tablets PO           | 100 mg        | TABLET     | 1  | 4  | 2",
            "Take 1/2 or 1 tablet PO            | 100 mg        | TABLET     | 1  | 2  | 2",
            "Take 1-2 tablets PO                | 100 mg        | TABLET     | 1  | 2  | 1",
            "Take one to two tablets by mouth   | 100 mg        | TABLET     | 1  | 2  | 1",
            "Take 1 or 2 tablets by mouth       | 100 mg        | TABLET     | 1  | 2  | 1",
            "Take 2 to 4 mL by mouth            | 10mg/mL       | SOLUTION   | 2  | 4  | 1",
            "Take 0.2mL PO                      | 10mg/mL       | SOLUTION   | 1  | 1  | 5",
            "Take 1/2mL PO                      | 250mg/5mL     | SUSPENSION | 1  | 1  | 2",
            "250 mg/5 mL: take 7.5 mL PO        | 250mg/5mL     | SUSPENSION | 15 | 15 | 2",
            "Take 2.5 mL by mouth               | 250 mg / 5 mL |            | 5  | 5  | 2",
            "Take 2.5 mL of 250 mg/5 mL PO      | 250mg/5mL     | SUSPENSION | 5  | 5  | 2",
            "Take 1 sachet in 125 mL            | 10g           | POWDER     | 1  | 1  | 1",
            "Take 1000 mg (2 x 500 mg) PO       | 500 mg        | TABLET     | 2  | 2  | 1",
            "Take 2000 IU by mouth              | 1000unit      | CAPSULE    | 2  | 2  | 1",
            "Take 20 mEq orally                 | 10.0meq       | TABLET     | 2  | 2  | 1"
    })
    void shouldCountTheMaximumDoseOncePerAdministration_whenUnitsAndSchedulesVary(
            String dose, String strength, String form, int minimum, int maximum, int denominator) {
        for (Course course : COURSES) {
            String directions = dose + " " + course.text();
            var rx = prescription(directions, strength, form);
            RxUtil.instrucParser(rx);

            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getTakeMin()).as(directions).isEqualTo((float) minimum / denominator);
            assertThat(rx.getTakeMax()).as(directions).isEqualTo((float) maximum / denominator);
            assertThat(rx.getFrequencyCode()).as(directions).isEqualToIgnoringCase(course.frequency());
            assertThat(rx.getDuration()).as(directions).isEqualTo(course.duration());
            assertThat(rx.getDurationUnit()).as(directions).isEqualTo(course.unit());
            int units = Math.ceilDiv(maximum * course.administrations(), denominator);
            assertThat(rx.getQuantity()).as(directions).isEqualTo(Integer.toString(units));
        }
    }

    @ParameterizedTest(name = "{0} with quantity {1}")
    @CsvSource(delimiter = '|', value = {
            "Take 1/3 tablet PO three times a day     | 30 | 30 | D",
            "Take 2/3 tablet by mouth TID             | 19 | 9  | D",
            "Take 1 and 1/2 tabs PO twice daily       | 21 | 7  | D",
            "Take 1 to 2 tablets PO every 6 hours     | 40 | 5  | D",
            "Take 2.5 mL by mouth every twelve hours  | 25 | 5  | D",
            "Take 1 tablet twice weekly               | 9  | 4  | W",
            "Take 2 tablets PO every 2 weeks          | 6  | 6  | W",
            "Take 1 capsule monthly                   | 3  | 3  | M"
    })
    void shouldDeriveOnlyWholeDurationUnits_whenAnOralQuantityIsEntered(
            String directions, String quantity, String duration, String unit) {
        var rx = prescription(directions, null, null);
        rx.setQuantity(quantity);

        assertThat(RxUtil.findDuration(rx)).isEqualTo(duration);
        assertThat(rx.getDurationUnit()).isEqualTo(unit);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(rx.getSpecial()).isEqualTo(directions);
    }

    @ParameterizedTest(name = "{0} with {1} {2}")
    @CsvSource(delimiter = '|', value = {
            "Take 250 mg/5 mL PO                   | 250 mg/5 mL      | SUSPENSION",
            "Take 250 mg per 5 mL PO               | 250 mg/5 mL      | SUSPENSION",
            "Take 250 mg/5 mL PO with 100 mL water | 250 mg/5 mL      | SUSPENSION",
            "Take 250 mg PO                        | 250 mg / 5 mL    |",
            "Take 250 mg PO                        | 250mg per 5mL    |",
            "Take 250 mg PO                        | 250 mg per .5 mL |",
            "Take 250 mg PO                        | 250mg/mL         |",
            "Take 10 mg/kg PO                      | 5 mg             | TABLET",
            "Take 1,250 mg PO                      | 250 mg           | TABLET",
            "Take 2,5 mL by mouth                  | 250mg/5mL        | SUSPENSION",
            "Take 1000 mg PO                       | 1,250 mg         | TABLET",
            "Take 250 mg PO                        | 500 mg           | CAPSULE",
            "Take 300 mg PO                        | 500 mg           | TABLET",
            "Take 250 mg PO                        | 500 mg           | TABLET (EXTENDED-RELEASE)",
            "Take 250 mg PO                        | 500 mg           | TABLET XR",
            "Take 250 mg PO                        | 500 mg           | TABLET XL",
            "Take 250 mg PO                        | 500 mg           | TAB.SR",
            "Take 250 mg PO                        | 500 mg           | TABLET ER",
            "Take 250 mg PO                        | 500 mg           | TABLET-CR",
            "Take 250 mg PO                        | 500 mg           | TABLET (MR)",
            "Take 250 mg PO                        | 500 mg           | TABLET DR",
            "Take 250 mg PO                        | 500 mg           | TABLET EC"
    })
    void shouldWithholdQuantity_whenTheVolumeIsUnknownOrTheProductCannotSupplyTheDose(
            String dose, String strength, String form) {
        var rx = prescription(dose + " twice daily for 7 days", strength, form);
        RxUtil.instrucParser(rx);

        assertThat(rx.getFrequencyCode()).isEqualTo("BID");
        assertThat(rx.getTakeMin()).isZero();
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.wholeDurationUnits("14", rx, "D")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"7 tablets (1 PO OD) x 7 days", "7 tablets (1 OD) x 7 days",
            "7 tablets (one PO O.D.) x 7 days", "7 tablets (1 daily) x 7 days",
            "7 tablets (daily dose: 1 tablet) x 7 days", "7 tablets (daily one tablet) × 7 days",
            "7 tablets (daily dose: 1 tablet x 7 days", "7 tablets (1 PO OD) daily x 7 days"})
    void shouldKeepSupplyOutOfDoseFields_whenParenthesesContainAnotherDose(String text) {
        var rx = prescription(text, "100 mg", "TABLET");
        RxUtil.instrucParser(rx);

        assertThat(rx.getSpecial()).isEqualTo(text);
        assertThat(rx.getTakeMin()).isZero();
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.eyeDirectionClarification(text, "TABLET")).isNull();

        // A prescription reopened with the old calculation must not repeat it.
        rx.setTakeMax(7);
        rx.setFrequencyCode("OD");
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        assertThat(RxUtil.wholeDurationUnits("7", rx, "D")).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet PO every 4 hours as needed max 4 daily for 7 days | 0",
            "Take 1 tablet PO every 4 hours as needed maximum 6 tablets daily for 7 days | 42",
            "Take 1 tablet PO every 6 hours for 7 days (maximum 2 tablets per day) | 0",
            "Take 1 tablet PO every 6 hours for 7 days (maximum 2 tabs/day) | 0",
            "Take 1 tablet PO every 6 hours for 7 days (maximum 2 tablets in 24h) | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Maximum 2 tablets per 24 hours. | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Do not exceed 2 tablets per day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Check blood pressure before each dose. Do not exceed 2 tablets per day. | 0",
            "Take 1 tablet PO every 8 hours for 7 days. Dispense 7 tablets total. | 0",
            "Take 1 tablet PO every 8 hours for 7 days. Dispense 7 tablets with no refills. | 0",
            "Take 1 tablet every 6 hours for 7 days. Dispense 14 tablets. Maximum 2 tablets daily. | 0",
            "Take 1 tablet every 6 hours for 7 days. Monitor pressure twice daily. Maximum 4 tablets daily. | 28",
            "Take 1 tablet every 6 hours for 7 days. Monitor pressure up to twice daily. Up to 2 tablets per day. | 0",
            "Take 1 tablet every 6 hours from 8 AM to 8 PM for 7 days | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 2 tablets per day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Not more than two tablets per day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Limit 2 tablets per day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Up to 2 tablets per day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Never take more than two tablets per day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Limit to 4 tablets a day. | 28",
            "Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 2 tablets in a day. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 2 tablets in total. | 0",
            "Take 1 tablet every 6 hours as needed for 7 days. Do not take more than 4 tablets per day. | 28",
            "Take 1 tablet PO every 6 hours for 7 days. Max 2 tabs/24h. | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Max. 2 tablets per 24 hours. | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Maximum of 2 tablets in any 24-hour period. | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Do not exceed two tablets per day. | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Do not exceed 4 tablets per 24 hours. | 28",
            "Take 1 tablet PO every 6 hours for 7 days (maximum 500 mg daily) | 0",
            "Take 1 tablet PO every day except Sunday for 7 days | 0",
            "Take 1 tablet in the morning and 2 tablets at night every day for 7 days | 0",
            "Take 1 tablet PO daily weekdays only for 14 days | 0",
            "Take 1 tablet PO BID Mon-Fri for 2 weeks | 0",
            "Take 1 tablet twice daily on Mondays and Thursdays for 4 weeks | 0",
            "Take 1 tablet twice daily 5 days per week for 4 weeks | 40",
            "Take 1 tablet twice daily 5 days per week for 10 days | 0",
            "Take 1 tablet twice daily on alternating days for 14 days | 0",
            "Take 1 tablet twice daily every other day for 14 days | 0",
            "Take 1 tablet PO OD BID for 7 days | 0",
            "Take 1 tablet BID for 7 to 10 days | 0",
            "Take 1 tablet BID for 7 days or 14 days | 0",
            "Take 1 tablet BID for 7-10 days | 0"
    })
    void shouldRespectDailyLimitsAndDisableSimpleRecalculation_whenTheCourseHasConditions(String text, String quantity) {
        var rx = prescription(text, "100 mg", "TABLET");
        RxUtil.instrucParser(rx);

        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        assertThat(RxUtil.wholeDurationUnits("14", rx, "D")).isNull();
    }

    @org.junit.jupiter.api.Test
    void shouldCountFiveAdministrations_inThirtySixHours() {
        var rx = prescription("Take 2 tablets PO every 8 hours for 1.5 days.", "100 mg", "TABLET");
        RxUtil.instrucParser(rx);
        assertThat(rx.getQuantity()).isEqualTo("10");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 2 tablets every two weeks for 7 days  | 2 | 14",
            "Take 2 tablets every two weeks for 14 days | 2 | 14",
            "Take 2 tablets every two weeks for 15 days | 4 | 28",
            "Take 2 tablets weekly for 30 days         | 10 | 35",
            "Take 3 tablets monthly for 31 days         | 6 | 60",
            "Take 1 1/2 tablets weekly for 8 days       | 3 | 14",
            "Take 2 tablets twice weekly for 8 days     | 6 | 10"
    })
    void shouldCountWholeAdministrations_whenCourseEndsBetweenScheduledDoses(
            String text, String quantity, String daysCovered) {
        var rx = prescription(text, "100 mg", "TABLET");
        RxUtil.instrucParser(rx);

        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(RxUtil.wholeDurationUnits(quantity, rx, "D")).isEqualTo(daysCovered);
        assertThat(RxUtil.wholeDurationUnits("1", rx, "D")).isEqualTo("0");
        assertThat(RxUtil.wholeDurationUnits("1", rx.getTakeMax(), rx.getFrequencyCode(), "D")).isEqualTo("0");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet PO every 6 hours as needed for pain | true  |",
            "Take 1 tablet PO Q6H PRN                         | true  |",
            "Take 1 tablet PO Q6H, p.r.n.                     | true  |",
            "Take 1 tablet PO Q6H as required                 | true  |",
            "Take 1 tablet PO every 6 hours when needed       | true  |",
            "Take 1 tablet PO Q6H. Follow up as needed        | false | 7",
            "Take 1 tablet PO Q6H. Monitor pressure up to twice daily. | false | 7",
            "Take 1 tablet PO Q6H. Check blood pressure. Maximum 2 tablets daily. | false |",
            "Take 1 tablet PO Q6H. Monitor symptoms PRN       | false | 7"
    })
    void shouldAvoidInferringDuration_whenAdministrationDependsOnSymptoms(
            String text, boolean asNeeded, String days) {
        var rx = prescription(text, "100 mg", "TABLET");
        rx.setQuantity("28");

        assertThat(RxUtil.findDuration(rx)).isEqualTo(days);
        assertThat(rx.getPrn()).isEqualTo(asNeeded);
        assertThat(rx.getQuantity()).isEqualTo("28");
        assertThat(rx.getSpecial()).isEqualTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tablet PO every 8 hours for 7 days. Mitte 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Disp 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Disp. 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Qty 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Qty: 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Disp: 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Mitte: 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Dispense: 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Quantity 7 tablets.",
            "Take 1 tablet PO every 8 hours for 7 days. Dispense 7 tablets (no refills)."
    })
    void shouldFlagConflictingDispenseCount_forAlternativeDispensingKeywordsAndParenthesizedRefills(String text) {
        var rx = prescription(text, "100 mg", "TABLET");
        RxUtil.instrucParser(rx);

        assertThat(rx.getSpecial()).isEqualTo(text);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        assertThat(rx.getPolicyViolations()).anyMatch(message -> message.contains("dispensing quantity"));
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(text, "21", null, 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThatCode(() -> PrescriptionDispensingFooter.requireConsistentDispensing(text, "7", null, 0))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tablet PO every 8 hours for 7 days. Mitte 7 tablets weekly.",
            "Take 1 tablet PO every 8 hours for 7 days. Dispense 7 tablets per week."
    })
    void shouldAllowPartialFillDispensingNotes_whenFullCourseQuantityIsCalculated(String text) {
        var rx = prescription(text, "100 mg", "TABLET");
        RxUtil.instrucParser(rx);

        assertThat(rx.getSpecial()).isEqualTo(text);
        assertThat(rx.getQuantity()).isEqualTo("21");
        assertThatCode(() -> PrescriptionDispensingFooter.requireConsistentDispensing(text, "21", null, 0))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 2 tablets PO Q4-6H for 1.25 days. | Q4-6H | 16",
            "Take 2 tablets PO Q3-4H for 1.05 days. | Q3-4H | 18",
            "Take 2 tablets PO Q1-2H for 0.1 days.  | Q1-2H | 6"
    })
    void shouldRoundHourlyRangeAdministrationsUpToWholeDoses_whenCourseHasFractionalDays(
            String text, String frequency, String quantity) {
        var rx = prescription(text, "100 mg", "TABLET");
        RxUtil.instrucParser(rx);

        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }
}
