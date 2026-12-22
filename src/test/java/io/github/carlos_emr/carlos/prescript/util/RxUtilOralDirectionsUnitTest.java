/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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

    // The plan's shared helper takes (sig, form, dosage); this class's own prescription(...)
    // already takes three strings in another order, so the shared one is named for its product.
    private static Prescription prescriptionOfProduct(String sig, String form, String dosage) {
        var rx = new Prescription(0, null, 0);
        rx.setSpecial(sig);
        rx.setDrugForm(form);
        rx.setDosage(dosage);
        rx.setQuantity("0");
        rx.setRoute("");
        return rx;
    }

    // A later sentence that limits, totals or describes the course is not a second dose: the route,
    // frequency and quantity of the first sentence stay (base values). A later sentence with its own
    // dose (the last rows) still withholds the frequency and quantity, but keeps the route written
    // in the first sentence.
    @ParameterizedTest(name = "{0} keeps {1} {2}, quantity {3}")
    @CsvSource(delimiter = '|', value = {
            "Take 2 tablets PO QID prn pain x 5 days. Max. 8 tablets/day     | PO | QID | 40",
            "Take 1 tablet PO BID x 7 days. Total: 14 tablets                | PO | BID | 14",
            "Take 1 tablet PO BID x 7 days. Strength: 500 mg                 | PO | BID | 14",
            "Take 1 tablet PO Q6H prn x 5 days. Max. 2 tablets per 24 hours. | PO | Q6H | 0",
            "Take 1 tablet PO every 6 hours for 7 days. Max. 2 tablets per 24 hours. | PO | Q6H | 0",
            "Take 1 tab PO BID x 7 days. Take 2 tabs QHS x 7 days            | PO | '' | 0",
            // A labelled note runs on after a comma unless what follows starts with an administration
            // verb: then it is a second dose.
            "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, with food          | PO | BID | 14",
            "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, 1 tab at a time    | PO | BID | 14",
            "Take 1 tab PO BID x 7 days. Max. 8 tablets/day, 2 tablets per dose | PO | BID | 14",
            "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, take 2 tabs at bedtime | PO | '' | 0"
    })
    void shouldKeepTheSchedule_whenALaterSentenceIsANote(String sig, String route, String frequency, String quantity) {
        Prescription rx = prescriptionOfProduct(sig, "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getRoute()).isEqualTo(route);
        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }

    // A later sentence with its own dose withholds the frequency and the quantity, but the saved dose
    // is the first sentence's even when that sentence has no administration verb: the later
    // sentence's verb never opens the dose. The method is then blank, as for the first sentence
    // alone. The last row is the control, whose first sentence has a verb; the row before it has a
    // third sentence.
    @ParameterizedTest(name = "{0} ({1}) saves dose {2}-{3}")
    @CsvSource(delimiter = '|', value = {
            "1 cap TID. Take 2 caps at bedtime                                  | TABLET  | 1.0 | 1.0 | '' | 0  | ''",
            "1 cap TID. Take 2 caps at bedtime                                  | CAPSULE | 1.0 | 1.0 | '' | 0  | ''",
            "1 tab daily x 30 days. Take 2 tabs at night                        | TABLET  | 1.0 | 1.0 | '' | 30 | D",
            "1 tab daily x 30 days. Take 2 tabs at night                        | CAPSULE | 1.0 | 1.0 | '' | 30 | D",
            "1 tab BID x 7 days. Use 2 puffs before exercise                    | TABLET  | 1.0 | 1.0 | '' | 7  | D",
            "1 tab BID x 7 days. Use 2 puffs before exercise                    | CAPSULE | 1.0 | 1.0 | '' | 7  | D",
            "1 1/2 cap q8h. Use 2 puffs before exercise                         | TABLET  | 1.5 | 1.5 | '' | 0  | ''",
            "1 1/2 cap q8h. Use 2 puffs before exercise                         | CAPSULE | 1.5 | 1.5 | '' | 0  | ''",
            "1 tab BID x 7 days. Take 2 tabs at night. Take 3 tabs in the morning | TABLET | 1.0 | 1.0 | '' | 7 | D",
            "Take 1 tab daily x 30 days. Take 2 tabs at night                   | TABLET  | 1.0 | 1.0 | Take | 30 | D"
    })
    void shouldSaveTheFirstDose_whenALaterSentenceAddsADose(String sig, String form, float takeMin, float takeMax,
            String method, String duration, String durationUnit) {
        Prescription rx = prescriptionOfProduct(sig, form, "");
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isEqualTo(takeMin);
        assertThat(rx.getTakeMax()).isEqualTo(takeMax);
        assertThat(rx.getMethod()).isEqualTo(method);
        assertThat(rx.getRoute()).isEmpty();
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(rx.getDuration()).isEqualTo(duration);
        assertThat(rx.getDurationUnit()).isEqualTo(durationUnit);
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getPolicyViolations()).isEmpty();
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    // A taper whose last sentence adds a dose asks for every step's dose, frequency and duration: no
    // dose is saved, so the later sentence's dose is not saved either.
    @Test
    void shouldSaveNoDose_whenATaperIsFollowedByADoseSentence() {
        Prescription rx = prescriptionOfProduct(
                "1 tab BID x 7 days then 1 tab daily x 7 days. Take 2 tabs at night", "TABLET", "");
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isZero();
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getMethod()).isEmpty();
        assertThat(rx.getRoute()).isEmpty();
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(rx.getDuration()).isEqualTo("0");
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(rx.getPolicyViolations()).containsExactly(TAPER_QUESTION);
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    // The count of a frequency written twice, in words and in brackets, is one count and not a dose.
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet two (2) times daily for 10 days               | 20",
            "Take 1 tablet by mouth two (2) times daily for 10 days      | 20",
            "Take 1 tablet three (3) times a day for 10 days             | 30",
            "Take 1 tablet (2) times daily for 10 days                   | 20"})
    void shouldReadOneDose_whenTheFrequencyCountIsWrittenTwice(String sig, String quantity) {
        Prescription rx = prescriptionOfProduct(sig, "TABLET", "");
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isEqualTo(1.0f);
        assertThat(rx.getTakeMax()).isEqualTo(1.0f);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }

    // "30 g" is a package and "1 pump" the dose, so the mass is not the dose of the schedule in the
    // bracket; and a fraction that is not below one, or has a zero in it, is not an amount.
    @ParameterizedTest(name = "{0} [{1} {2}] suggests no quantity")
    @CsvSource(delimiter = '|', value = {
            "Apply 30 g (1 pump BID) x 7 days            | CREAM    | ''",
            "Apply 30 g (1 application BID) x 7 days     | OINTMENT | ''",
            "Apply 60 g (2 pumps daily) for 2 weeks      | GEL      | 1%",
            "Apply 500 mg (2 pumps BID) x 7 days         | CREAM    | ''",
            "Apply 30 g (1 FTU BID) x 7 days             | CREAM    | 1%",
            "Take 30 g (1 scoop daily) x 7 days          | POWDER   | ''",
            "Take 10 mg (1 1/0 tablet PO BID) x 7 days   | TABLET   | 10.0mg",
            "Take 10 mg (1 0/2 tablet PO BID) x 7 days   | TABLET   | 10.0mg",
            "Take 25 mg (1 3/2 tablets PO BID) x 7 days  | TABLET   | 10.0mg"})
    void shouldSuggestNoQuantity_whenABracketDoesNotRestateTheDose(String sig, String form, String strength) {
        Prescription rx = prescriptionOfProduct(sig, form, strength);
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(rx.getQuantity()).isEqualTo("0");
    }

    @ParameterizedTest(name = "{0} [{1} {2}] -> {3}")
    @CsvSource(delimiter = '|', value = {
            "Take 15 mg (1 1/2 tablets PO BID) x 7 days  | TABLET   | 10.0mg | 21",
            "Take 5 mg (1/2 tablet PO BID) x 7 days      | TABLET   | 10.0mg | 7",
            "Take 1000 mg (2 tablets BID) x 7 days       | TABLET   | ''     | 28",
            "Take 500 mg (1 capsule BID) x 7 days        | CAPSULE  | ''     | 14"})
    void shouldCountTheBracketedUnits_whenTheyRestateTheMass(String sig, String form, String strength, String quantity) {
        Prescription rx = prescriptionOfProduct(sig, form, strength);
        RxUtil.instrucParser(rx);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }

    // A dose change in a later sentence keeps the first sentence's dose, as before.
    @Test
    void shouldSaveTheFirstDose_whenALaterSentenceChangesTheDose() {
        Prescription rx = prescriptionOfProduct(
                "1 tab BID x 7 days. Increase to 2 tabs BID after 1 week", "TABLET", "");
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isEqualTo(1.0f);
        assertThat(rx.getTakeMax()).isEqualTo(1.0f);
        assertThat(rx.getMethod()).isEmpty();
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(rx.getDuration()).isEqualTo("7");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    // A comma between digits groups a number ("4,000"): it never ends the note, so the schedule
    // stays as the base parser saved it.
    @ParameterizedTest(name = "{0} keeps {1} {2}, sites {3}")
    @CsvSource(delimiter = '|', value = {
            "Take 1-2 tabs PO Q6H PRN pain x 5 days. Max. 4,000 mg/day      | PO | Q6H | 0",
            "Take 1-2 tabs PO Q6H PRN pain x 5 days. Max: 4,000 mg per day  | PO | Q6H | 0",
            "Take 1 tab PO BID x 7 days. Total: 1,000 tablets               | PO | BID | 1"
    })
    void shouldKeepTheSchedule_whenANoteGroupsANumberWithAComma(String sig, String route, String frequency, int sites) {
        Prescription rx = prescriptionOfProduct(sig, "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getRoute()).isEqualTo(route);
        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(sites);
    }

    // "PRN" after "b.i.d." goes on with the step only when no dose follows it: a second dose after
    // it withholds the frequency and quantity, whatever the case of "PRN".
    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tab b.i.d. PRN Take 2 tabs at bedtime x 7 days",
            "Take 1 tab b.i.d. prn take 2 tabs at bedtime x 7 days"})
    void shouldWithholdTheSchedule_whenADoseFollowsAsNeededAfterBid(String sig) {
        Prescription rx = prescriptionOfProduct(sig, "TABLET", "500.0mg");
        RxUtil.instrucParser(rx);
        assertThat(rx.getFrequencyCode()).isEmpty();
        assertThat(rx.getQuantity()).isEqualTo("0");
        assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
    }

    private static final String OD_QUESTION =
            "OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity.";
    private static final String TAPER_QUESTION =
            "Write the dose, frequency and duration for every dosing step before calculating the quantity.";

    // "PRN" after "b.i.d." goes on with the same step: the directions are one taper, and the later
    // step's OD is asked about as the base parser asked, whatever the case of "PRN".
    @ParameterizedTest
    @ValueSource(strings = {"PRN", "prn", "P.R.N."})
    void shouldAskAboutOd_whenAsNeededFollowsBidInTheFirstTaperStep(String asNeeded) {
        Prescription rx = prescriptionOfProduct(
                "Inject \u00bd supp po b.i.d. " + asNeeded + " x 3 days, then 2 tabs OD x 5 days", "TABLET", "");
        rx.setUnitName("g");
        rx.setQuantity("2.5");
        RxUtil.instrucParser(rx);

        assertThat(rx.getPolicyViolations()).containsExactly(OD_QUESTION);
    }

    // A frequency written in one step of a taper dosed in units is not the course's frequency: the
    // taper asks for every step's dose, frequency and duration, as the base parser did. Steps that
    // all write the same frequency keep it (no dose: the amounts are in units).
    @ParameterizedTest(name = "{0} reads frequency [{1}]")
    @CsvSource(delimiter = '|', value = {
            "Use 0.25 IU at bedtime, then 2 tabs OD x 5 days           | ''  | 0  | true",
            "Give 0.5 unit PO for 1 week, then 2 tabs OD x 5 days      | ''  | 0  | true",
            "10 units SC QHS x 7 days then 12 units SC QHS x 7 days    | QHS | 14 | false"
    })
    void shouldKeepOneFrequency_onlyWhenEveryStepOfAUnitTaperWritesIt(
            String sig, String frequency, String duration, boolean asked) {
        Prescription rx = prescriptionOfProduct(sig, "", "");
        RxUtil.instrucParser(rx);

        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(rx.getDuration()).isEqualTo(duration);
        assertThat(rx.getPolicyViolations().contains(TAPER_QUESTION)).isEqualTo(asked);
    }

    // "1 and 1/2" is one amount even with its unit written against the fraction ("1/2mL"): it is
    // not a second dose, so the frequency and quantity stay as the base parser saved them. "O.U."
    // on a tablet is a word, not a route (#7327), so no route is saved from it.
    @ParameterizedTest(name = "{0} reads {4} {3}")
    @CsvSource(delimiter = '|', value = {
            "take 1 and 1/2mL orally every 12 hours prn x 30 days, check INR in 3 days | TABLET | 500.0mg | '' | Q12H | 1.5 | 90",
            "Use 1 and 1/2mL SL BID prn for 1 week                                     | CAPSULE | 250.0mg | SL | BID | 0.0 | 0",
            "Rub well in 1 and 1/2mL O.U. 3x/day x 2 wks                               | TABLET | 500.0mg | ''   | TID | 1.5 | 0",
            "Inject 1 and 1/2mL in the left eye every day x 1 m                        | CREAM | '' | OS | OD | 0.0 | 0"
    })
    void shouldReadOneAmount_whenAMixedNumberWithAndIsWrittenAgainstItsUnit(
            String sig, String form, String dosage, String route, String frequency, float dose, String quantity) {
        Prescription rx = prescriptionOfProduct(sig, form, dosage);
        RxUtil.instrucParser(rx);
        assertThat(rx.getRoute()).isEqualTo(route);
        assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
        assertThat(rx.getTakeMax()).isEqualTo(dose);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }

    // A mixed number is one amount or none, never its whole part alone. With mL or units written
    // against the fraction it is read; with the form written against it ("1/2tab") it is not, as
    // "1tablet", "1-2tabs" and "1/2tab" are not, so no quantity is suggested from it.
    @ParameterizedTest(name = "{0} reads {3}, quantity {4}")
    @CsvSource(delimiter = '|', value = {
            "Take 1 and 1/2tab BID x 7 days   | TABLET  | 500.0mg | 0.0 | 0",
            "Take 1 and 1/2tabs BID x 7 days  | TABLET  | 500.0mg | 0.0 | 0",
            "Take 1 and 1/2cap BID x 7 days   | CAPSULE | 250.0mg | 0.0 | 0",
            "Take 1 1/2tab BID x 7 days       | TABLET  | 500.0mg | 0.0 | 0",
            "1 and 1/2tab BID x 7 days        | TABLET  | 500.0mg | 0.0 | 0",
            "Take 1/2tab BID x 7 days         | TABLET  | 500.0mg | 0.0 | 0",
            "Take 1 and 1/2mL BID x 7 days    | TABLET  | 500.0mg | 1.5 | 21",
            "Take 1 1/2units BID x 7 days     | TABLET  | 500.0mg | 1.5 | 21",
            "Take 1 and 1/2 tab BID x 7 days  | TABLET  | 500.0mg | 1.5 | 21"
    })
    void shouldNeverReadTheWholePartAlone_whenAUnitIsWrittenAgainstTheFraction(
            String sig, String form, String dosage, float dose, String quantity) {
        Prescription rx = prescriptionOfProduct(sig, form, dosage);
        RxUtil.instrucParser(rx);
        assertThat(rx.getFrequencyCode()).isEqualTo("BID");
        assertThat(rx.getTakeMin()).isEqualTo(dose);
        assertThat(rx.getTakeMax()).isEqualTo(dose);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }

    // "5/7" is five days a week (or, after x or for, a course of five days): never a dose.
    @ParameterizedTest(name = "{0} reads no dose from the fraction")
    @CsvSource(delimiter = '|', value = {
            "Use 1 ou 2 drop orally 5/7 QID      | TABLET | 500.0mg",
            "Insert 1 IU to affected area 5/7 Q1H | CREAM  | ''",
            "Take 3/7 daily                      | TABLET | 500.0mg",
            "Apply thinly 5/7 BID                | CREAM  | ''"
    })
    void shouldReadNoDose_whenTheOnlyAmountIsADaysPerWeekFraction(String sig, String form, String dosage) {
        Prescription rx = prescriptionOfProduct(sig, form, dosage);
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isZero();
        assertThat(rx.getTakeMax()).isZero();
        assertThat(rx.getQuantity()).isEqualTo("0");
    }

    // After Inhale, Inject, Insert or Use, a mass (digits or a word) is a dose only when the
    // product's strength in mass converts it; without one it is not counted as one unit.
    @ParameterizedTest(name = "{0} ({1} {2}) reads {3} to {4}, quantity {5}")
    @CsvSource(delimiter = '|', value = {
            "Inhale 200 mcg BID x 30 days                                    | ''          | ''            | 0 | 0 | 0",
            "Inject 5mg S.C. daily                                           | TABLET      | 1000.0iu      | 0 | 0 | 0",
            "Inhale 5-10mg 3 times daily as needed 5/7                       | TABLET      | ''            | 0 | 0 | 0",
            "Use 0.25 mcg p.o. every other day 5/7                           | TABLET      | ''            | 0 | 0 | 0",
            "Inject 1 - 2 mcg SC Q4H x 10 days                               | ''          | ''            | 0 | 0 | 0",
            "Inhale two mg per os three times a day as needed x 90 d or as directed | ''   | ''            | 0 | 0 | 0",
            "Inhale one mcg in the affected eye q2week                       | CAPSULE     | 250.0mg       | 0 | 0 | 0",
            "Insert two mg BID p.o. when needed x 5/7; then reassess         | SUSPENSION  | 250.0mg/5.0ml | 0 | 0 | 0",
            "Inhale 200 mcg BID x 30 days                                    | AEROSOL     | 100.0mcg/act  | 2 | 2 | 120",
            "Insert two mg PR BID x 7 days                                   | SUPPOSITORY | 1.0mg         | 2 | 2 | 28",
            "Inject one mg SC daily x 7 days                                 | INJECTION   | 0.5mg         | 2 | 2 | 14"
    })
    void shouldConvertAMassOnlyByTheProductStrength_whenACountedMethodPrecedesIt(
            String sig, String form, String dosage, float minimum, float maximum, String quantity) {
        Prescription rx = prescriptionOfProduct(sig, form, dosage);
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isEqualTo(minimum);
        assertThat(rx.getTakeMax()).isEqualTo(maximum);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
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
