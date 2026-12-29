/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.pageUtil.StagedSigCalculator;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prescription")
@DisplayName("Ophthalmic prescription quantities from written directions")
class RxUtilEyeDirectionsUnitTest extends CarlosUnitTestBase {
    private static final String FORM = "OPHTHALMIC SOLUTION";

    // Count administrations over a fixed fortnight independently of the frequency table.
    private record Schedule(String text, String code, int administrations) {}

    private static final List<Schedule> SCHEDULES = List.of(
            new Schedule("daily", "OD", 14),
            new Schedule("once a day", "OD", 14),
            new Schedule("twice daily", "BID", 28),
            new Schedule("B.I.D.", "BID", 28),
            new Schedule("2 times each day", "BID", 28),
            new Schedule("3x/day", "TID", 42),
            new Schedule("three times a day", "TID", 42),
            new Schedule("four times per day", "QID", 56),
            new Schedule("every six hours", "Q6H", 56),
            new Schedule("every 8 hours", "Q8H", 42),
            new Schedule("Q12H", "Q12H", 28),
            new Schedule("once weekly", "Q1Week", 2),
            new Schedule("2x wkly", "twice weekly", 4),
            new Schedule("2× weekly", "twice weekly", 4),
            new Schedule("2× daily", "BID", 28),
            new Schedule("twice weekly", "twice weekly", 4),
            new Schedule("once every 2 weeks", "Q2Week", 1));

    private static final List<String> NOTES = List.of(
            "", ". Discard bottle 28 days after opening.", ", keep refrigerated for 30 days",
            "; check pressure daily", "; check pressure every other day", " (monitor blood pressure daily)", "; follow up in 7 days",
            " (dispense 1 bottle weekly)", ", dispense 1 bottle for 30 days", ". Replace bottle every 28 days",
            ", do not use after 28 days");

    private static Prescription parse(String directions) {
        var rx = new Prescription(0, "999998", 0);
        rx.setDrugForm(FORM);
        rx.setSpecial(directions);
        RxUtil.instrucParser(rx);
        assertThat(rx.getSpecial()).isEqualTo(directions);
        return rx;
    }

    private static Prescription prescription(String sig, String form, String dosage) {
        var rx = new Prescription(0, null, 0);
        rx.setSpecial(sig);
        rx.setDrugForm(form);
        rx.setDosage(dosage);
        rx.setQuantity("0");
        rx.setRoute("");
        return rx;
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "1 drop OD                              | OD | 1 | 1 | 1",
            "2 gtts OS                             | OS | 2 | 2 | 1",
            "one drop in the right eye             | OD | 1 | 1 | 1",
            "1 drop in Lt. eye                     | OS | 1 | 1 | 1",
            "ONE drop in each eye                  | OU | 1 | 1 | 2",
            "2 drops per eye                       | OU | 2 | 2 | 2",
            "1 drop in both eyes                   | OU | 1 | 1 | 2",
            "1 drop OU                             | OU | 1 | 1 | 2",
            "2 gtts O.U.                           | O.U. | 2 | 2 | 2",
            "2 drops total in both eyes            | OU | 2 | 2 | 1",
            "2 drops split between both eyes       | OU | 2 | 2 | 1",
            "2 drops (split between both eyes)     | OU | 2 | 2 | 1",
            "2 drops (total for both eyes)         | OU | 2 | 2 | 1",
            "2 drops total OU                      | OU | 2 | 2 | 1",
            "2 drops OU (in total)                 | OU | 2 | 2 | 1",
            "2 drops for both eyes in total        | OU | 2 | 2 | 1",
            "2 drops divided equally into both eyes| OU | 2 | 2 | 1",
            "one to two drops in each eye          | OU | 1 | 2 | 2",
            "1–2 drops in the left eye             | OS | 1 | 2 | 1",
            "1 drop right eye and 1 drop left eye  | OU | 1 | 1 | 2",
            "2 drops total (1 per eye)             | OU | 1 | 1 | 2",
            "4 drops (2 drops in each eye)         | OU | 2 | 2 | 2",
            "1 drop (dispense 1 bottle) in each eye| OU | 1 | 1 | 2"
    })
    void shouldCountOnlyAdministeredDrops_whenScheduleAndNonDosingNotesVary(
            String dose, String route, int minimum, int maximum, int multiplier) {
        for (Schedule schedule : SCHEDULES) {
            for (String note : NOTES) {
                String text = "Instill " + dose + " " + schedule.text() + " for 2 weeks" + note;
                var rx = parse(text);
                assertThat(rx.getRoute()).as(text).isEqualTo(route);
                assertThat(rx.getTakeMin()).as(text).isEqualTo(minimum);
                assertThat(rx.getTakeMax()).as(text).isEqualTo(maximum);
                assertThat(rx.getFrequencyCode()).as(text).isEqualTo(schedule.code());
                assertThat(rx.getDuration()).as(text).isEqualTo("2");
                assertThat(rx.getDurationUnit()).as(text).isEqualTo("W");
                assertThat(RxUtil.quantitySuggestionSites(rx)).as(text).isEqualTo(multiplier);
                int expected = maximum * multiplier * schedule.administrations();
                assertThat(rx.getQuantity()).as(text).isEqualTo(Integer.toString(expected));
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Instill 1 drop in each eye twice daily for 1 week. Discard bottle 28 days after opening. | 28",
            "Instill 1 drop in each eye twice daily at 8 AM and 8 PM for 7 days | 28",
            "Instill 1 drop in each eye twice daily for 7 days. Store for up to 30 days. | 28",
            "Instill 1 drop in each eye BID x 4/52; use within 28 days of opening | 112",
            "Instill 1 drop in each eye twice daily x 1 week then discard after 28 days | 28",
            "Instill 1 drop (dispense 28 drops total) in each eye BID for 1 week | 28",
            "Instill 1 drop OS in the left eye BID for 7 days | 14",
            "Instill 1 drop OD twice daily x7 days (14 drops total) | 14",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop in right eye daily for 7 days (35 drops total) | 35",
            "Instill 1 drop OU BID x7 days (28 drops total) | 28",
            "Instill 2 Drops total for both eyes twice weekly for 4Weeks | 16",
            "5 mg/mL OU 2 drops total BID x 7 days | 28",
            "1 OU BID x 7 days | 28",
            "Instill 2 drops OU (total) twice daily for 7 days | 28",
            "Instill 2 drops in both eyes combined twice daily for 7 days | 28",
            "Instill 2 drops to be split between both eyes twice daily for 7 days | 28",
            "Instill 1 drop OU BID for 7 days. Check pressure on Mondays and Thursdays. | 28",
            "Instill 1 drop OU BID for 7 days. Avoid sun exposure. | 28",
            "Instill 1 drop OU BID for 7 days starting Monday. | 28",
            "Instill 1 drop OU BID for 7 days then 1 drop daily for 7 days | 42",
            "Instill 2 drops (divided equally between both eyes) BID for 7 days then 1 drop daily for 7 days | 42",
            "Instill 1 drop OU (2 drops total) BID for 7 days | 28",
            "Instill 2 drops (1 per eye) OU BID for 7 days | 28",
            "Instill 1 drop in each eye twice daily for 7 days, then stop. Recheck in 2 weeks. | 28",
            "Instill 1 drop in both eyes BID for 7 days, then discontinue and check pressure daily | 28",
            "1 drop in each eye BID x 7 days then 1 drop daily in the left for 7 days | 35",
            "1 drop in each eye BID x 7 days then 1 drop daily in the left, for 7 days | 35",
            "1 drop in each eye BID x 7 days then 1 drop daily in the left 7 days | 35",
            "1 drop in each eye BID x 7 days then 1 drop daily for 7 days in the left | 35",
            "Instill 1 drop in each eye once daily in morning and once daily at night for 7 days | 28",
            "Instill 1 drop in each eye every 2 weeks for 15 days | 4",
            "Q6H instill 1 drop right eye for 2 weeks | 56",
            "Instill 1 drop OS BID for .5 weeks | 7",
            "Instill 1 drop OS BID for 1.5 weeks | 21",
            "Instill 1 drop OD QID x1.5d | 6",
            "Instill 1 drop in each eye BID x 1.5 weeks then 1 drop Rt. eye daily x 1.5 weeks | 53",
            "Instill 1 drop OS daily x .5 days then 1 drop daily x .5 days | 1"
    })
    void shouldRoundOnlyTheFullCourse_whenParsingDuration(String text, String drops) {
        var rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo(drops);
        assertThat(RxUtil.eyeDirectionClarification(text, prescription(text, FORM, ""))).isNull();
    }

    @ParameterizedTest(name = "{0} requires {1} drops")
    @CsvSource(delimiter = '|', value = {
            "2 drops split between both eyes BID x 7 days then daily x 7 days | 42",
            "2 drops split between both eyes BID x 7 days then OU daily x 7 days | 42",
            "1 drop in each eye BID x 7 days then daily x 7 days | 42",
            "1 drop in right eye and 1 drop in left eye BID x 7 days then daily x 7 days (42 drops total) | 42",
            "1 drop in right eye and 2 drops in left eye BID x 7 days then daily x 7 days | 63",
            "2 drops in left eye and 1 drop in right eye BID x 7 days then daily x 7 days | 63",
            "1 drop OD and 2 drops OS BID x 7 days then daily on Mondays and Wednesdays x 7 days | 48",
            "1 drop OD and 2 drops OS BID x 7 days then daily x 7 days then every other day x 7 days | 75",
            "1 drop in right eye and 2 drops in left eye BID x 7 days then daily in right eye x 7 days | 49",
            "1 drop in right eye and 2 drops in left eye BID x 7 days then left eye daily x 7 days | 56",
            "1 drop OD and 2 drops OS BID x 7 days then daily in right eye x 7 days then QOD x 7 days | 53",
            "1 drop OD and 2 drops OS BID x 7 days then 1 drop OU daily x 7 days | 56",
            "1 drop OD BID x 7 days then 2 drops OS BID x 7 days then daily x 7 days | 56"
    })
    void shouldCarryTheFullEyeAllocation_whenOnlyTheFrequencyChanges(String text, String drops) {
        Prescription card = prescription("", FORM, "");
        StagedSigCalculator.applyDirectionsEdit(prescription("", FORM, ""), card, text, false);
        assertThat(card.getDispenseQuantityText()).isEqualTo(drops);
        assertThat(card.isQuantitySuggested()).isTrue();
        assertThat(RxUtil.eyeDirectionClarification(text, card)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "1 drop OD BID and 2 drops OS TID x 7 days then daily x 7 days",
            "1 drop OD QAM and 2 drops OS QHS x 7 days then BID x 7 days",
            "1 drop OD BID x 7 days and 2 drops OS TID x 14 days then daily x 7 days",
            "2 drops split between both eyes BID x 7 days then left eye daily x 7 days",
            "2 drops split between both eyes BID x 7 days then daily in left eye x 7 days",
            "1 drop OD and 1 drop OS BID x 7 days then daily x 7 days (35 drops total)",
            "2 drops split between both eyes BID x 7 days then daily x 7 days (56 drops total)"
    })
    void shouldRequireClarification_whenTheRepeatedEyeDoseIsUnclearOrTheTotalDiffers(String text) {
        Prescription rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.eyeDirectionClarification(text, rx)).isNotBlank();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 drop in right eye and 2 drops in left eye",
            "2 drops in left eye and 1 drop in right eye"})
    void shouldRequireANewDose_whenChangingSitesAfterSelectingOneOfTwoUnequalDoses(String initial) {
        String course = initial + " BID x 7 days then right eye daily x 7 days";
        for (String change : new String[]{"then both eyes daily", "then left eye daily", "then BID x 7 days then left eye daily"}) {
            String text = course + " " + change + " x 7 days";
            Prescription rx = parse(text);
            assertThat(rx.getQuantity()).as(text).isEqualTo("0");
            assertThat(RxUtil.eyeDirectionClarification(text, rx)).as(text).isNotBlank();
        }
        assertThat(parse(course + " then BID x 7 days").getQuantity()).isEqualTo("63");
        assertThat(parse(course + " then 2 drops in left eye daily x 7 days").getQuantity()).isEqualTo("63");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "2 drops in each eye BID (1 drop in each eye BID) x 7 days",
            "2 drops OU BID (1 drop OU BID) x 7 days",
            "2 drops in each eye (1 drop in each eye) BID x 7 days",
            "2 drops in each eye BID (1 drop in each eye) x 7 days",
            "2 drops per eye, 1 drop in each eye BID x 7 days",
            "2 gouttes dans chaque œil (1 goutte dans chaque œil) BID x 7 jours"})
    void shouldNotReinterpretAPerEyeDoseAsATotal_whenAnotherPerEyeAmountFollows(String text) {
        Prescription rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.eyeDirectionClarification(text, rx)).isNotBlank();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2 drops split between both eyes", "2 drops total for both eyes"})
    void shouldCheckSharedTotalsBeforeTheFrequency_whenASecondAmountAppearsInParentheses(String amount) {
        for (String restatement : new String[]{"2 drops in each eye", "4 drops split between both eyes"}) {
            String text = amount + " (" + restatement + ") BID x 7 days";
            Prescription rx = parse(text);
            assertThat(rx.getQuantity()).as(text).isEqualTo("0");
            assertThat(RxUtil.eyeDirectionClarification(text, rx)).as(text).isNotBlank();
        }
        assertThat(parse(amount + " (2 drops split between both eyes) BID x 7 days").getQuantity()).isEqualTo("28");
        assertThat(parse(amount + " (1 drop in each eye) BID x 7 days").getQuantity()).isEqualTo("28");
    }

    @Test
    void shouldNeverEstimateFromTheSavedWeeklyAverage_whenTheStartAffectsTheCount() {
        String directions = "1 drop OU BID on Mondays and Tuesdays for 10 days";
        var rx = parse(directions + " starting Monday");
        assertThat(rx.getQuantity()).isEqualTo("16");
        assertThat(RxUtil.wholeDurationUnits("16", rx, "D")).isNull();
        assertThat(RxUtil.eyeDirectionClarification(rx.getSpecial(), rx)).isNull();

        rx.setSpecial(directions);
        RxUtil.instrucParser(rx);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.DAYS_OFF);
        rx.setQuantity("16");
        rx.setUnitName("drops");
        // S20: incomplete-week eye schedule withholds auto-calculated quantity without blocking manual save.
        assertThat(RxUtil.eyeDirectionClarification(directions, rx)).isNull();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    @Test
    void shouldOnlyDeriveWholeWeeks_fromAnUnchangedWeekdayPattern() {
        var rx = parse("1 drop OU BID on Mondays and Tuesdays");
        assertThat(RxUtil.wholeDurationUnits("16", rx, "W")).isEqualTo("2");
        assertThat(RxUtil.wholeDurationUnits("12", rx, "W")).isNull();
        assertThat(RxUtil.wholeDurationUnits("12", rx, "D")).isNull();
        rx.setFrequencyCode("BID");
        assertThat(RxUtil.wholeDurationUnits("16", rx, "W")).isNull();
    }

    @Test
    void shouldClearAnEstimatedWeek_whenEditedQuantityOnlyCoversPartOfTheNextWeekdayPattern() {
        var rx = parse("1 drop OU BID on Mondays and Tuesdays");
        StagedSigCalculator.applyQuantityEdit(rx, "8");
        assertThat(rx.getDuration()).isEqualTo("1");
        assertThat(rx.getDurationUnit()).isEqualTo("W");

        StagedSigCalculator.applyQuantityEdit(rx, "12");
        assertThat(rx.getDuration()).isNull();
        assertThat(rx.getDurationUnit()).isNull();
        assertThat(rx.isDurationEstimatedFromQuantity()).isFalse();

        StagedSigCalculator.applyQuantityEdit(rx, "16");
        assertThat(rx.getDuration()).isEqualTo("2");
        assertThat(rx.getDurationUnit()).isEqualTo("W");
    }

    // One of the two lengths must be a slip, so the card asks for it instead of counting one dose.
    @ParameterizedTest
    @ValueSource(strings = {
            "Instill 1 drop in each eye every 2 weeks for 1 week",
            "Instill 2 drops total (1 per eye) every 2 weeks for 1 week"
    })
    void shouldGiveNoQuantity_whenTheCourseIsShorterThanTheInterval(String text) {
        var rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.TOO_SHORT);
        assertThat(rx.getPolicyViolations()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Instill 1 drop in each eye twice daily, 5 days per week for 4 weeks | 80",
            "Instill 2 drops for both eyes in total BID five days a week for 4 weeks | 80",
            "Instill 1 drop OD daily 3 days/week x4 weeks | 12",
            "Instill 1 drop OU BID 5 days every week ×4 weeks | 80",
            "Instill 1 drop OU BID 5d/wk x4w | 80",
            "Instill 1 drop OU BID for 1 day each week for 4 weeks. Monitor pressure daily. | 16",
            "Instill 1 drop OU BID 7 days per week for 4 weeks | 112"
    })
    void shouldCountOnlyDosingDays_whenTheCourseHasCompleteWeeks(String text, String quantity) {
        var rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(rx.getDuration()).isEqualTo("4");
        assertThat(rx.getDurationUnit()).isEqualTo("W");
        assertThat(rx.isDurationSpecifiedByUser()).isTrue();
        assertThat(RxUtil.eyeDirectionClarification(text, prescription(text, FORM, ""))).isNull();
        // A quantity edit counts treatment days too: the same drops last the same four weeks.
        assertThat(RxUtil.wholeDurationUnits(quantity, rx, "W")).isEqualTo("4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"R eye", "L eye", "Rt. eye", "Lt. eye", "the left", "the right", "the right eye", "the left eye"})
    void shouldRetainTheChangedSite_whenOnlyTheMiddleStepNamesIt(String side) {
        String text = "Instill 1 drop in each eye twice daily for 7 days then 1 drop in " + side + " daily for 7 days";
        assertThat(parse(text + ".").getQuantity()).isEqualTo("35");

        String course = text + " then 2 drops daily for 3 days";
        var rx = parse(course);
        assertThat(rx.getQuantity()).isEqualTo("41");
        assertThat(rx.getDuration()).isEqualTo("17");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
        assertThat(RxUtil.eyeDirectionClarification(course, prescription(course, FORM, ""))).isNull();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Instill 1 drop OS in the right eye BID for 7 days",
            "Instill 1 drop OU in the L eye BID for 7 days",
            "Instill 1 drop OD BID,TID x 7 days",
            "Instill 1 drop OU for 7 days BID 5 days per week for 4 weeks",
            "Instill 1 drop OU BID 8 days per week for 4 weeks",
            "Instill 1 drop OU twice weekly 5 days per week for 4 weeks",
            "Instill 1 drop OD 5 days per week for 4 weeks",
            "Instill 1 drop OU BID 5 days per week except Friday for 4 weeks",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop in right eye daily for 7 days (7 drops total)",
            "Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days (6 drops total)",
            "1 drop OD BID x 7 days then 1 drop daily x 3 days (3 drops total) then stop",
            "1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days (6 drops total); review in 1 week",
            "Instill 1 drop OU BID x7 days (14 drops total)",
            "Instill 1 drop OU (3 drops total) BID for 7 days",
            "Instill 1 drop in each eye BID x 7 days. Do not use in OD",
            "Instill 1 drop in each eye BID,QID for 7 days",
            "Instill 1 drop OD every 2 hours 8am-8pm x 7 days",
            "Instill 1 drop OU Q2H 08:00–20:00 for 7 days",
            "Instill 1 drop in each eye BID for 7 days then 1 drop in right only if worse daily for 7 days",
            "Instill 1 drop in both eyes (3 drops total) BID for 7 days"
    })
    void shouldAskForClarification_whenSitesOrSchedulesAreAmbiguous(String text) {
        var rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.eyeDirectionClarification(text, prescription(text, FORM, ""))).isNotBlank();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    /** S20: valid waking-hours and conditional eye schedules withhold quantity without blocking save. */
    @ParameterizedTest
    @ValueSource(strings = {
            "Instill 1 drop OD every hour while awake x 7 days",
            "Instill 1 drop in each eye every 2 hours from 8 AM to 8 PM for 7 days",
            "Instill 1 drop OU Q2H between 8 a.m. and 8 p.m. for 7 days",
            "Instill 1 drop OU Q2H between 8 AM & 8 PM for 7 days",
            "Instill 1 drop OU Q2H from 8 to 20 for 7 days",
            "Instill 1 drop in each eye every 2 hours from 8 to 8 pm for 7 days",
            "Instill 1 drop in each eye every 2 hours from 0800 to 2000 for 7 days",
            "Instill 1 drop in the right eye every 6 hours for 7 days during waking hours only",
            "Instill 1 drop in each eye twice daily for 7 days (check pressure and instill 1 extra drop if high)"
    })
    void shouldWithholdQuantityWithoutBlockingSave_whenEyeScheduleVariesByWakingHoursOrCondition(String text) {
        var rx = parse(text);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getNoQuantityReason()).isNotNull();
        assertThat(RxUtil.eyeDirectionClarification(text, prescription(text, FORM, ""))).isNull();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    @Test
    void shouldDeriveTheSameDuration_whenTheBilateralAllocationIsWrittenDifferently() {
        for (String dose : List.of("1 drop OU", "1 drop O.U.", "1 drop in both eyes",
                "2 drops (split between both eyes)", "2 drops total OU", "2 drops total for both eyes",
                "2 drops for both eyes in total", "2 drops OU in total", "2 drops split equally to both eyes")) {
            var rx = parse("Instill " + dose + " twice daily");
            assertThat(RxUtil.wholeDurationUnits("28", rx, "D")).as(dose).isEqualTo("7");
        }
    }

    @Test
    void shouldKeepTheFullInterval_whenOnlyMonitoringHasAClockWindow() {
        var rx = parse("Instill 1 drop in each eye every 2 hours for 7 days. Check pressure from 8 AM to 8 PM.");
        assertThat(rx.getFrequencyCode()).isEqualTo("Q2H");
        assertThat(rx.getQuantity()).isEqualTo("168");
        assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {". Discard bottle 28 days after opening", "; return in 7 days", ". Store for 14 days",
            ". Use within 28 days", " for 1.2.5 weeks"})
    void shouldWithholdQuantity_whenThereIsNoUsableCourseDuration(String suffix) {
        var rx = parse("Instill 1 drop in each eye BID" + suffix);
        assertThat(rx.isDurationSpecifiedByUser()).isFalse();
        assertThat(rx.getQuantity()).isEqualTo("0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " x 1 week", " x 1.5 weeks", " x 1 week. Discard after 28 days"})
    void shouldKeepDropCountsOutOfPackageQuantities_whenDispensingByBottle(String course) {
        var rx = new Prescription(0, "999998", 0);
        rx.setSpecial("Instill 1 drop in each eye BID" + course);
        rx.setDrugForm(FORM);
        rx.setUnitName("bottle");
        RxUtil.instrucParser(rx);

        assertThat(rx.getUnitName()).isEqualTo("bottle");
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getTakeMax()).isEqualTo(1f);
        assertThat(rx.isDurationSpecifiedByUser()).isEqualTo(!course.isEmpty());
    }

    // Without eye wording, an OU or OS abbreviation is an eye site only in capitals on a blank drug
    // form. In lower case on a tablet, or on a blank form, "ou" is French "or". Where neither reading
    // makes sense ("1 ou BID", both eyes for a tablet) the direction gives no quantity.
    @ParameterizedTest(name = "{0} [{1}] suggests {3} at {4} site(s)")
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet twice daily for 7 days ou as directed | TABLET  | 500.0mg | 14 | 1",
            "'Take 1 capsule TID x 10 days, matin ou soir'       | CAPSULE | 250.0mg | 0 | 0",
            "1 co OD x 30 days ou selon avis                     | ''      | ''      | 30 | 1",
            "1 ou BID x 7 days                                   | ''      | ''      | 0 | 0",
            "1 OU BID x 7 days                                   | ''      | ''      | 28 | 2",
            "1 OU BID x 7 days                                   | '   '   | ''      | 28 | 2",
            "1 O.U. BID x 7 days                                 | TABLET  | 500.0mg | 0 | 0",
            "Instill 1 drop ou bid x 7 days                      | OPHTHALMIC SOLUTION | '' | 28 | 2"
    })
    void shouldReadEyeSite_onlyWhereTheProductOrSpellingAllowsIt(String sig, String form, String dosage, String quantity, int sites) {
        Prescription rx = prescription(sig, form, dosage);
        RxUtil.instrucParser(rx);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(sites);
    }

    private static final String STEP_QUESTION = "Write one supported administration frequency for each dosing step.";
    private static final String SITES_QUESTION = "Enter separate directions for different doses or sites. "
            + "For equal eye doses, write the number of drops per eye.";

    // A taper in units is complete as written, but units are no count of a product (#7335). None of its steps is
    // for an eye, so there is nothing to ask, whatever the product.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Take 1000 IU po daily x 7 days then 20 IU IV daily x 7 days",
            "Take 1000 IU po daily x 7 days then 20 IU intravenously daily x 7 days",
            "Take 1000 IU po daily x 7 days then 20 IU subcut daily x 7 days"})
    void shouldReadNoDoseAndAskNothing_whenATaperIsDosedInUnits(String sig) {
        for (Prescription rx : List.of(prescription(sig, FORM, ""), prescription(sig, "TABLET", "500.0mg"))) {
            RxUtil.instrucParser(rx);
            assertThat(rx.getTakeMin()).isZero();
            assertThat(rx.getTakeMax()).isZero();
            assertThat(rx.getDuration()).isEqualTo("14");
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isNotNull();
            assertThat(rx.getPolicyViolations()).isEmpty();
            assertThat(RxUtil.eyeDirectionClarification(sig, rx)).isNull();
        }
    }

    // A dose change withholds the quantity, but the dose, the frequency and the eye written before it stay.
    // Milliequivalents are no count of a product, and a tablet does not go into an eye, so those stay open.
    @ParameterizedTest(name = "{0} [{1}] keeps the dose {3}, the route {4} and the frequency {5}")
    @CsvSource(delimiter = '|', value = {
            "Inhale 1 every 6 hours in the left eye. Increase to 2 tabs if needed | SOLUTION | 100.0unit/ml | 1.0 | OS | Q6H | MAY_CHANGE",
            "Rub well in 2 mEq in each eye 3x/day x 1.5 weeks. Increase to 2 tabs if needed | TABLET | 1000.0iu | 0.0 | '' | TID | SITES_UNCLEAR"
    })
    void shouldKeepWhatWasWritten_whenADoseChangeWithholdsAnEyeQuantity(
            String sig, String form, String dosage, float dose, String route, String frequency,
            NoQuantityReason expectedReason) {
        Prescription rx = prescription(sig, form, dosage);
        RxUtil.instrucParser(rx);

        assertThat(rx.getTakeMin()).isEqualTo(dose);
        assertThat(rx.getTakeMax()).isEqualTo(dose);
        assertThat(rx.getRoute()).isEqualTo(route);
        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getNoQuantityReason()).isEqualTo(expectedReason);
        assertThat(rx.getPolicyViolations()).isEmpty();
    }

    // One prescription cannot be for a tablet and for drops: the eye product asks for separate directions.
    @Test
    void shouldAskForSeparateDirections_whenAnEyeDoseFollowsATabletDose() {
        String sig = "Take 1 tab b.i.d. PRN Instill 2 drops OU at bedtime";
        Prescription rx = prescription(sig, FORM, "");
        RxUtil.instrucParser(rx);

        assertThat(rx.getPolicyViolations()).containsExactly(SITES_QUESTION);
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    // "Qty:30 tabs" says what to dispense. It is no second dose, so nothing is asked, and it is the quantity.
    // A range leaves the number to the pharmacy.
    @ParameterizedTest(name = "{0} is supplied as {1}")
    @CsvSource(delimiter = '|', value = {
            "'Take as directed\nQty:30-60 tablets Repeats:0' | 0",
            "Take daily and record Qty:30 tabs               | 30"
    })
    void shouldSupplyTheWrittenCount_whenItFollowsDirectionsWithoutADose(String sig, String quantity) {
        Prescription rx = prescription(sig, "TABLET", "");
        RxUtil.instrucParser(rx);

        assertThat(rx.getPolicyViolations()).isEmpty();
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(RxUtil.eyeDirectionClarification(sig, prescription(sig, FORM, ""))).isNull();
    }

    @Test
    void shouldAskNothing_whenOuJoinsTwoFrequenciesOnATablet() {
        assertThat(RxUtil.eyeDirectionClarification("Take 1 tab PO BID ou TID for 10 days",
                prescription("", "TABLET", ""))).isNull();
    }

    @Test
    void shouldSaveNoRoute_whenOuIsAWordOnATablet() {
        Prescription rx = prescription("Take 1 tablet twice daily for 7 days ou as directed", "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getRoute()).isEmpty();
        assertThat(rx.getQuantity()).isEqualTo("14");
    }

    // An "OS" on a tablet is a word, not an eye site, so it asks no step question and the written
    // course is read (#7327).
    @Test
    void shouldAskNoStepQuestion_whenOsIsAWordOnATablet() {
        Prescription rx = prescription("Give 1 1/2 tab. OS every other day for 10 days then stop", "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getPolicyViolations()).doesNotContain(STEP_QUESTION);
        assertThat(rx.getRoute()).isEmpty();
        assertThat(rx.getDuration()).isEqualTo("10");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
    }

    // A units taper with "OU" on a tablet: the course is both steps' and nothing is asked. The quantity stays
    // withheld, as units and tablets do not add up to one count (#7327).
    @Test
    void shouldReadTheWholeTaperCourse_whenOuIsAWordInAUnitsTaperOnATablet() {
        Prescription rx = prescription("10 unit OU every 8 hrs x 7d then 1 tab daily x 7 days. Refill x 2",
                "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getPolicyViolations()).isEmpty();
        assertThat(rx.getRoute()).isEmpty();
        assertThat(rx.getDuration()).isEqualTo("14");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
        assertThat(rx.getQuantity()).isEqualTo("0");
    }

    // "OS" beside a tablet is Latin for "by mouth" and "OU" is a mistake: neither is saved as an eye, and an amount
    // in IU or mEq leaves the dose open as it does without them (#7327, #7335).
    @ParameterizedTest(name = "{0} saves the frequency {1}")
    @CsvSource(delimiter = '|', value = {
            "take one and a half international units OS 4 times a day x 90 d | QID",
            "2 mEq OU TID until finished                                     | TID"
    })
    void shouldSaveNoEyeAndNoDose_whenAnAmountInUnitsIsForATablet(String sig, String frequency) {
        Prescription rx = prescription(sig, "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getRoute()).isEmpty();
        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getQuantity()).isEqualTo("0");
    }

    // The number of tablets is the same whether "os" is read as "by mouth" or as one eye, so it is counted, and the
    // left eye is not saved as the route of a tablet.
    @ParameterizedTest(name = "{0} [{1}] supplies {3} by the route {4}")
    @CsvSource(delimiter = '|', value = {
            "1 tab OS BID x 7 days         | TABLET     | 500.0mg       | 14 | ''",
            "Take 1 tab os daily x 30 days | TABLET     | 500.0mg       | 30 | ''",
            "1 cap O.S. TID x 10 days      | CAPSULE    | 250.0mg       | 30 | ''",
            "1 tab OS BID x 7 days         | ''         | ''            | 14 | ''",
            "Take 5 mL os BID x 7 days     | SUSPENSION | 250.0mg/5.0ml | 70 | ''",
            "1 tab per os BID x 7 days     | TABLET     | 500.0mg       | 14 | PO",
            "1 drop OS BID x 7 days        | DROPS      | ''            | 14 | OS",
            "1 tab OU BID x 7 days         | TABLET     | 500.0mg       | 0  | ''"
    })
    void shouldReadOsAsByMouth_whenTheDoseIsSwallowed(String sig, String form, String dosage, String quantity,
            String route) {
        Prescription rx = prescription(sig, form, dosage);
        RxUtil.instrucParser(rx);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
        assertThat(rx.getRoute()).isEqualTo(route);
    }

    @Test
    void shouldRefuseTaperQuantity_whenClosingDropCountPrecedesDailyLimitAfterMonitoringNote() {
        String text = "Instill 1 drop in each eye BID for 7 days then 1 drop in each eye QID for 7 days "
                + "(84 drops total). Monitor IOP weekly. Maximum 2 drops daily.";
        var rx = parse(text);

        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.eyeDirectionClarification(text, prescription(text, FORM, ""))).isNotBlank();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    @Test
    void shouldCalculateTaperQuantity_whenClosingDropCountPrecedesBenignMonitoringNote() {
        String text = "Instill 1 drop in each eye BID for 7 days then 1 drop in each eye QID for 7 days "
                + "(84 drops total). Monitor IOP weekly.";
        var rx = parse(text);

        assertThat(rx.getQuantity()).isEqualTo("84");
        assertThat(rx.getDuration()).isEqualTo("14");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
        assertThat(RxUtil.eyeDirectionClarification(text, prescription(text, FORM, ""))).isNull();
    }

    @Test
    void shouldPropagateDpdOphthalmicAtcAndCatalogRoute_whenDrugFormOmitsOphthalmic() {
        Prescription vigamox = prescription("1 OD x 7 days", "SOLUTION", "0.5%");
        vigamox.setBrandName("VIGAMOX");
        vigamox.setAtcCode("S01AE07");
        RxUtil.instrucParser(vigamox);
        assertThat(vigamox.getQuantity()).isEqualTo("0");
        assertThat(vigamox.getClarifications()).isNotEmpty();

        Prescription lotemax = prescription("Instill 1-2 drops affected eye QID x 14 days", "GEL", "0.5%");
        lotemax.setBrandName("LOTEMAX");
        lotemax.setAtcCode("S01BA04");
        RxUtil.instrucParser(lotemax);
        assertThat(lotemax.getQuantity()).isEqualTo("112");
    }
}
