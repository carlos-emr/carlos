/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.prescript.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Unit tests for {@link RxUtil#instrucParser(RxPrescriptionData.Prescription)}.
 *
 * <p>Covers regex injection safety (CodeQL CWE-730) for the pattern-building
 * code in the word-amount branch that concatenates user-derived {@code frequency}
 * into {@code Pattern.compile()} calls. The fix applies {@code Pattern.quote(frequency)}
 * so that any regex metacharacters in the frequency string are treated as literals
 * and cannot alter the compiled pattern or cause
 * {@link java.util.regex.PatternSyntaxException}.</p>
 *
 * @since 2026-04-04
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RxUtil.instrucParser unit tests")
class RxUtilInstrucParserUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "then resume", "bottle (unknown)"})
    void shouldRejectMissingOrUnrecognizedUnits_whenReadingRecordedDispenseText(String unit) {
        assertThat(RxUtil.isDispenseUnit(unit)).isFalse();
    }


    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private static RxPrescriptionData.Prescription prescriptionWithSpecial(String special) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setSpecial(special);
        return rx;
    }

    private static RxPrescriptionData.Prescription stagedDispense(String quantity) {
        RxPrescriptionData.Prescription rx = prescriptionWithSpecial("");
        RxUtil.applyQuantityText(rx, quantity);
        return rx;
    }

    /** Parses the directions of a custom drug and checks the dose range and the dispense quantity. */
    private static void assertParsedDose(String instructions, float minimum, float maximum, String quantity) {
        RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
        RxUtil.instrucParser(rx);
        assertDoseAndQuantity(rx, minimum, maximum, quantity);
    }

    /**
     * Parses the directions for a selected product, given by its dosage text and form as the drug
     * pages stage them ("500.0mg" on the Rx page, "500.0 mg" on the legacy drug-choice page; "TABLET"),
     * and checks the dose range and the dispense quantity.
     */
    private static void assertParsedDose(String instructions, String dosage, String drugForm,
            float minimum, float maximum, String quantity) {
        RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
        rx.setDosage(dosage);
        rx.setDrugForm(drugForm);
        RxUtil.instrucParser(rx);
        assertDoseAndQuantity(rx, minimum, maximum, quantity);
    }

    private static void assertDoseAndQuantity(RxPrescriptionData.Prescription rx, float minimum, float maximum,
            String quantity) {
        assertThat(rx.getTakeMin()).isEqualTo(minimum);
        assertThat(rx.getTakeMax()).isEqualTo(maximum);
        assertThat(rx.getQuantity()).isEqualTo(quantity);
    }

    @Nested
    @DisplayName("strengths and dispense quantities (issue #3876)")
    class StrengthQuantities {

        /** Decision 5: strength doses with no known product strength withhold dose and quantity (STRENGTH_UNKNOWN). */
        @ParameterizedTest(name = "{0} withholds dose and quantity without product strength")
        @ValueSource(strings = {
            "1000 mg po tid x 7 days", "Take 1000 mg po tid x 7 days",
            "1000mg po tid x 7 days", "Take 1000MG po tid x 7 days",
            "5 mg po tid x 7 days", "0.5 mg po tid x 7 days", ".5mg po tid x 7 days",
            "250 mcg po tid x 7 days", "250 µg po tid x 7 days", "250 μg po tid x 7 days",
            "1 g po tid x 7 days", "1.5 g po tid x 7 days", "Take 1000 mg TID x 7 days", "1000mg TID x 7 days",
            "1000 IU po tid x 7 days", "20 mEq po tid x 7 days",
            "1/2 g po tid x 7 days", "1/2g po tid x 7 days",
            "1000 mgs po tid x 7 days", "Take 1000 milligrams po tid x 7 days",
            "250 mcgs po tid x 7 days", "250 ug po tid x 7 days", "250 micrograms po tid x 7 days",
            "20 mmol po tid x 7 days", "500 mg per dose PO tid x 7 days", "500mg/dose PO tid x 7 days",
            "20 mEq per dose PO tid x 7 days", "250 mcg/dose INH tid x 7 days",
            "20 mEq tid x 7 days", "Take 20 mEq tid x 7 days", "20 mmol tid x 7 days",
            "Take 1 gram PO TID x 7 days", "1 gm po tid x 7 days", "Take 1 gms po tid x 7 days",
            "20 milliequivalents po tid x 7 days", "20 Millimoles tid x 7 days",
            "1000 international units po tid x 7 days", "Take 1000 International Unit by mouth tid x 7 days"
        })
        void shouldDefaultToOneUnit_whenLeadingNumberHasStrengthUnit(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isZero();
            assertThat(rx.getTakeMax()).isZero();
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("TID");
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH_UNKNOWN);
        }

        /**
         * Without a strength on file, one amount of drug counts as one unit only while one unit can hold it.
         * Nobody makes a 2 g tablet, and a range such as 500 to 1000 mg is one tablet or two.
         */
        @ParameterizedTest(name = "{0} gives no quantity")
        @ValueSource(strings = {
            "2g po tid x 7 days", "Take 2g po tid x 7 days", "2g TID x 7 days", "Take 2 grams po tid x 7 days",
            "2 grams po tid x 7 days", "2 gm po tid x 7 days", "Take 2 gms po tid x 7 days", "2 g po tid x 7 days",
            "Take 17 g PO tid x 7 days", "Take 17 g per dose PO tid x 7 days", "Take 17g/dose PO tid x 7 days",
            "17 grams per dose PO tid x 7 days", "Take 17 g PO in 250 mL tid x 7 days",
            "Take 17 g po in 125-250 mL tid x 7 days", "Take 17 g po in 125 - 250 mL tid x 7 days",
            "Take 4 g PO dissolved in 100 mL TID x 7 days", "17 g mixed with 250 mL tid x 7 days",
            "250-500 mg/dose PO tid x 7 days", "500-1000 mg po tid x 7 days", "500-1000mg po tid x 7 days",
            "Take 1-2 mg po tid x 7 days"
        })
        void shouldLeaveTheQuantityOpen_whenOneUnitCannotHoldTheAmount(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isZero();
            assertThat(rx.getTakeMax()).isZero();
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("TID");
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH_UNKNOWN);
            assertThat(rx.getPolicyViolations()).isEmpty();
        }

        /** Two strengths ({@code 1000/500}) or a range the wrong way round: the prescriber has to say which. */
        @Test
        void shouldLeaveTheQuantityOpen_whenARangeOfStrengthRunsBackwards() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("1000-500 mg po tid x 7 days");
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMax()).isZero();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.TWO_READINGS);
        }

        /**
         * A concentration names the product, not an administered amount: no dose is
         * invented and a zero quantity tells the Rx page to keep the card's quantity.
         */
        @ParameterizedTest(name = "{0} leaves the dose and quantity unset")
        @ValueSource(strings = {
            "100units/mL SC BID x 7 days", "250mg/5mL PO TID x 7 days",
            "Take 250 mg/5 mL PO TID x 7 days", "250 mg per 5 mL PO TID x 7 days",
            "Take 250 mg per 5 mL TID x 7 days", "Take 250 mg / 5 mL TID x 7 days",
            "250 mg/5 mL TID x 7 days", "100 IU per 1 mL BID x 7 days", "100IU/5mL tid x 7 days",
            "100IU/mL tid x 7 days", "100IU/5mL IV tid x 7 days",
            "100 IU/mL SC tid x 7 days", "100IU/mL SC tid x 7 days",
            "100 IU/5mL IM tid x 7 days", "100 IU / 5 mL SC tid x 7 days",
            "Apply 2g/g tid x 7 days", "2g/g TOP. tid x 7 days",
            "100IU per mL SC tid x 7 days", "Apply 2g per g tid x 7 days",
            "100units/mL SC tid x 7 days", "100 units/mL SC tid x 7 days",
            "100unit/mL SC tid x 7 days", "100UNITS per 5mL IM tid x 7 days",
            "50-100units/mL SC tid x 7 days", "1/2units/mL SC tid x 7 days"
        })
        void shouldLeaveDoseUnset_whenInstructionsGiveOnlyAConcentration(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setQuantity("200");
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(0f);
            assertThat(rx.getTakeMax()).isEqualTo(0f);
            assertThat(rx.getFrequencyCode()).isNotEmpty();
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        /**
         * Administered amounts retain their dose bounds and round fractional dispense totals upward. An injected
         * amount of an electrolyte cannot be counted without the strength of the product, a bag of 100 mL can.
         */
        @ParameterizedTest(name = "{0} keeps dose {1}-{2}")
        @CsvSource(delimiter = '|', value = {
            "2 tabs po tid x 7 days | 2 | 2 | 42",
            "Take 2 tablets (1000 mg) po tid x 7 days | 2 | 2 | 42",
            "1000 mg po 2 tid x 7 days | 2 | 2 | 42",
            "1000mg po 2 tid x 7 days | 2 | 2 | 42",
            "1000 mg po 1-2 tid x 7 days | 1 | 2 | 42",
            "1000 mg po 2-10 tid x 7 days | 2 | 10 | 210",
            "1000 mg po 0 tid x 7 days | 0 | 0 | 0",
            "1000 mg po 1/2 tid x 8 days | 0.5 | 0.5 | 12",
            "Take 20 tabs (20 mg) po tid x 7 days | 20 | 20 | 420",
            "1/2 tab po tid x 8 days | 0.5 | 0.5 | 12",
            "0.5 tab po tid x 8 days | 0.5 | 0.5 | 12",
            "1-2 tabs po tid x 7 days | 1 | 2 | 42",
            "two tablets po tid x 7 days | 2 | 2 | 42",
            "Take 5 mL po tid x 7 days | 5 | 5 | 105",
            "Take 5mL po tid x 7 days | 5 | 5 | 105",
            "Take 5 mL tid x 7 days | 5 | 5 | 105",
            "1/2mL po tid x 8 days | 0.5 | 0.5 | 12",
            "5-10mL po tid x 7 days | 5 | 10 | 210",
            "Apply 2 g BID x 7 days | 2 | 2 | 28",
            "Apply 2g BID x 7 days | 2 | 2 | 28",
            "Rub well in 2 g BID x 7 days | 2 | 2 | 28",
            "rub WELL IN 2G BID x 7 days | 2 | 2 | 28",
            "Apply 2 grams BID x 7 days | 2 | 2 | 28",
            "Rub well in 2 gm BID x 7 days | 2 | 2 | 28",
            "Apply 0.5g BID x 7 days | 0.5 | 0.5 | 7",
            "Apply 1/2g BID x 7 days | 0.5 | 0.5 | 7",
            "Apply 2-5g BID x 7 days | 2 | 5 | 70",
            "Apply 5mg BID x 7 days | 0 | 0 | 0",
            "2 g TOP. BID x 7 days | 2 | 2 | 28",
            "2g top. BID x 7 days | 2 | 2 | 28",
            "1/2g TOP. BID x 7 days | 0.5 | 0.5 | 7",
            "2-5g TOP. BID x 7 days | 2 | 5 | 70",
            "5mg TOP. BID x 7 days | 0 | 0 | 0",
            "20 mEq IV daily x 3 days | 0 | 0 | 0",
            "40 mEq IV OD x 3 days | 0 | 0 | 0",
            "20 mEq intravenously daily x 3 days | 0 | 0 | 0",
            "20 mEq in 100 mL IV Q8H x 3 days | 0 | 0 | 0",
            "20 mmol IV daily x 3 days | 0 | 0 | 0",
            "20 mmol SC BID x 7 days | 0 | 0 | 0",
            "20 milliequivalents IV daily x 3 days | 0 | 0 | 0",
            "20 millimoles IV daily x 3 days | 0 | 0 | 0",
            "Take 1 - 2 tabs po bid x 7 days | 1 | 2 | 28",
            "1 - 2 tabs po bid x 7 days | 1 | 2 | 28",
            "0IU SC BID x 7 days | 0 | 0 | 0",
            "100IU/mL SC 2 tid x 7 days | 0 | 0 | 0",
            "Take 1 g per dose PO daily x 7 days | 0 | 0 | 0",
            "Take 1 g/dose PO daily x 7 days | 0 | 0 | 0",
            "Take 1g/dose PO daily x 7 days | 0 | 0 | 0",
            "Take 1 gram per dose PO daily x 7 days | 0 | 0 | 0",
            "1 g per dose PO daily x 7 days | 0 | 0 | 0",
            "500 mg per dose PO BID x 7 days | 0 | 0 | 0",
            "500mg/dose PO BID x 7 days | 0 | 0 | 0",
            "1/2 g per dose PO BID x 8 days | 0 | 0 | 0",
            "20 mEq per dose PO BID x 7 days | 0 | 0 | 0",
            "250 mcg/dose INH BID x 7 days | 0 | 0 | 0",
            "Take 0.2 mL po tid x 7 days | 0.2 | 0.2 | 4.2",
            "100 mg/5mL PO 10mL TID x 7 days | 10 | 10 | 210",
            "100 mg/5mL PO 10 mL TID x 7 days | 10 | 10 | 210",
            "250mg/5mL PO 5-10mL TID x 7 days | 5 | 10 | 210",
            "250mg/5mL PO 5-10 mL TID x 7 days | 5 | 10 | 210",
            "100 mg/5mL PO 1/2mL TID x 8 days | 0.5 | 0.5 | 12",
            "100units/mL SC 0.5mL BID x 7 days | 0.5 | 0.5 | 7",
            "1000 mg po 10mL tid x 7 days | 10 | 10 | 210",
            "1000 mg PO 2 tablets TID x 7 days | 2 | 2 | 42",
            "1000 mg po 2 tabs tid x 7 days | 2 | 2 | 42",
            "500 mg PO 1-2 capsules BID x 7 days | 1 | 2 | 28",
            "100 mcg INH 2 puffs BID x 7 days | 2 | 2 | 28",
            "50 mcg 1 spray OD x 7 days | 1 | 1 | 7",
            "500 mg PO 1 cap BID x 7 days | 1 | 1 | 14",
            "5 mg TD 2 patches daily x 7 days | 2 | 2 | 14",
            "5 mg/mL OU 2 drops BID x 7 days | 2 | 2 | 56",
            // a strength per mL is that of a liquid, not of a tablet
            "250 mg/5 mL PO 1/2 tablet BID x 8 days | 0.5 | 0.5 | 0",
            "Take 1 sachet in 125 mL BID x 7 days | 1 | 1 | 14",
            "Take 1 tab PO with 250 mL BID x 7 days | 1 | 1 | 14",
            "two tablets po with 250 mL tid x 7 days | 2 | 2 | 42",
            "Mix medication in 100 mL BID x 7 days | 0 | 0 | 0",
            "Dissolve in 100 mL BID x 7 days | 0 | 0 | 0",
            "Take 0.5mL po OD x 7 days | 0.5 | 0.5 | 3.5",
            "Take 1/2mL po OD x 7 days | 0.5 | 0.5 | 3.5",
            "Take 1/2 tab po OD x 7 days | 0.5 | 0.5 | 4",
            "Apply 0.5g OD x 7 days | 0.5 | 0.5 | 3.5",
            "1-1.5mL po OD x 7 days | 1 | 1.5 | 10.5",
            "0.1mL po tid x 10 days | 0.1 | 0.1 | 3",
            "1 tab po Q1Week x 7 days | 1 | 1 | 1",
            "1 tab po Q2Week x 14 days | 1 | 1 | 1",
            "1 tab po Q1Month x 30 days | 1 | 1 | 1",
            "1 tab po once a month x 90 days | 1 | 1 | 3",
            "1 tab po Q3Month x 90 days | 1 | 1 | 1",
            "1 tab po Q3Month x 3 months | 1 | 1 | 1",
            "2 mgtablets po tid x 7 days | 0 | 0 | 0"
        })
        void shouldPreserveDoseCounts_whenInstructionsSpecifyAdministeredAmounts(String instructions,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * An amount written in units or IU with no Take, Apply or Rub well in before it is how
         * insulin and heparin are written. As in OSCAR 19, no dose is read and no quantity is
         * suggested: the product is dispensed in mL, pens or vials, so a total of units is not a
         * dispense quantity. The zero quantity tells the Rx page to keep the card's quantity, and
         * the frequency and duration are still read. Until PR #7327 the typed amount was kept and
         * multiplied ("20 IU qhs x 30 days" gave 600); issue #7335 reviews which is preferred.
         */
        @ParameterizedTest(name = "{0} leaves the dose and the quantity to the prescriber")
        @ValueSource(strings = {
            "20 units po tid x 7 days",
            "20units po tid x 7 days",
            "20 IU SC BID x 7 days",
            "20 international units SC BID x 7 days",
            "20 international units qhs x 30 days",
            "20IU sc BID x 7 days",
            "20IU IM BID x 7 days",
            "20 IU qhs x 30 days",
            "20IU qhs x 30 days",
            "20IU IV qhs x 30 days",
            "1/2IU qhs x 8 days",
            "10-20IU IV qhs x 30 days",
            "20IU INH qhs x 30 days",
            "20 units SC BID x 7 days",
            "20units SC BID x 7 days",
            "1/2units SC OD x 7 days",
            "0.5IU SC BID x 8 days",
            "1/2IU SC BID x 8 days",
            "10-20IU SC BID x 7 days",
            "20IU/dose SC BID x 7 days",
            "20IU per dose SC BID x 7 days",
            "20 IU per dose PO BID x 7 days",
            "20IU/dose PO BID x 7 days",
            "20IU PER DOSE sl BID x 7 days",
            "10-20IU/dose PO BID x 7 days",
            "1/2IU per dose PO BID x 8 days",
            "100units/mL SC 10 units BID x 7 days",
            "0.5IU SC OD x 7 days",
            "10 units SC BID x 14 days",
            "12 units SC QHS x 30 days",
            "4-6 units SC TID x 30 days",
            "5000 units SC BID x 10 days",
            "12 IU SC daily x 30 days",
            "Instill 20 units OU BID x 7 days"
        })
        void shouldLeaveDoseUnset_whenUnitsFollowNoLegacyMethod(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setQuantity("200");
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(0f);
            assertThat(rx.getTakeMax()).isEqualTo(0f);
            assertThat(rx.getFrequencyCode()).isNotEmpty();
            assertThat(rx.getDuration()).isNotEqualTo("0");
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getPolicyViolations()).isEmpty();
        }

        /**
         * Units of activity are no count of the product: 20 units of insulin are a fifth of a millilitre. 2026.08
         * saved them as the dose after "Take" and multiplied them into the quantity ("Take 12 units SC QHS x 30
         * days" gave 360). Until issue #7335 is settled the dose and the quantity stay open, whatever verb opens
         * the direction, and the frequency and length are still saved.
         */
        @ParameterizedTest(name = "{0} leaves the dose open")
        @CsvSource(delimiter = '|', value = {
            "20 IU po tid x 7 days | tid | 7",
            "20IU po tid x 7 days | tid | 7",
            "20 IU PO TID x 7 days | TID | 7",
            "20IU sl tid x 7 days | tid | 7",
            "Take 20 units SC BID x 7 days | BID | 7",
            "Take 20 units po tid x 7 days | tid | 7",
            "Take 20 IU SC BID x 7 days | BID | 7",
            "Take 20 international units SC BID x 7 days | BID | 7",
            "Take 10-20IU SC BID x 7 days | BID | 7",
            "Take 1/2IU SC BID x 8 days | BID | 8",
            "Take 20IU/dose SC BID x 7 days | BID | 7",
            "Take 20 IU per dose PO BID x 7 days | BID | 7",
            "Take 100units/mL SC 10 units BID x 7 days | BID | 7",
            "Apply 20 units BID x 7 days | BID | 7",
            "Rub well in 20 units BID x 7 days | BID | 7",
            "Take 20 IU IV qhs x 30 days | qhs | 30",
            "Take 10 IU SC qhs x 30 days | qhs | 30"
        })
        void shouldLeaveTheDoseOpen_whenItIsWrittenInUnitsOfActivity(String instructions, String frequency,
                String duration) {
            var rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);
            assertDoseAndQuantity(rx, 0f, 0f, "0");
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getPolicyViolations()).isEmpty();
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(ints = {0, -3})
        void shouldPreserveTheStagedFraction_whenAnInvalidDenominatorIsSubmitted(int denominator) {
            var rx = prescriptionWithSpecial("1/3 tab PO daily x 90 days");
            RxUtil.instrucParser(rx);
            var invalid = java.math.BigDecimal.valueOf(denominator);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> rx.setTakeMin(java.math.BigDecimal.ONE, invalid))
                    .isInstanceOf(IllegalArgumentException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> rx.setTakeMax(java.math.BigDecimal.ONE, invalid))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(rx.getExactTakeMin()).isEqualTo("1/3");
            assertThat(rx.getExactTakeMax()).isEqualTo("1/3");
            assertThat(rx.getQuantity()).isEqualTo("30");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"10-5mL po tid x 7 days | 10 | 5", "Apply 5-2g BID x 7 days | 5 | 2",
                "Take 2-1 tab | 2 | 1"})
        void shouldKeepTheWrittenRangeForReview_whenTheUpperDoseIsSmaller(String instructions, float lower, float upper) {
            var rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(instructions);
            assertThat(rx.getTakeMin()).isEqualTo(lower);
            assertThat(rx.getTakeMax()).isEqualTo(upper);
            assertThat(rx.getPolicyViolations()).anyMatch(issue -> issue.contains("below the minimum"));
            org.assertj.core.api.Assertions.assertThatThrownBy(rx::requireOrderedDose).isInstanceOf(IllegalArgumentException.class);
        }

        /** A dose in units is never saved (issue #7335), so only the question reports the reversed range. */
        @Test
        void shouldAskForReview_whenAReversedRangeIsWrittenInUnits() {
            var rx = prescriptionWithSpecial("Take 20-10IU IM BID x 7 days");
            RxUtil.instrucParser(rx);
            assertDoseAndQuantity(rx, 0f, 0f, "0");
            assertThat(rx.getPolicyViolations()).anyMatch(issue -> issue.contains("below the minimum"));
        }

        /**
         * A fraction keeps its numerator and denominator until the final division, so an
         * exact course total is not pushed over the next whole unit by a decimal approximation.
         */
        @ParameterizedTest(name = "{0} dispenses {3}")
        @CsvSource(delimiter = '|', value = {
            "5/6 tab PO daily x 6 days | 5 | 6 | 5",
            "5/3 tab PO TID x 1 days | 5 | 3 | 5",
            "2/3 tab PO TID x 1 days | 2 | 3 | 2",
            "1/3 tab PO TID x 2 days | 1 | 3 | 2",
            "1/6 tab PO BID x 3 days | 1 | 6 | 1",
            "Take 5/6 tab PO daily x 7 days | 5 | 6 | 6",
            "1/2 tab PO daily x 7 days | 1 | 2 | 4",
            "1/3 tab PO Q1Week x 3 weeks | 1 | 3 | 1",
            "1/3 tab PO daily x 7 days | 1 | 3 | 3",
            "1/3 tab PO daily x 90 days | 1 | 3 | 30",
            "1/4 tab PO daily x 9 days | 1 | 4 | 3",
            "2/3 tab PO Q1Week x 6 weeks | 2 | 3 | 4"
        })
        void shouldRoundFractionTotals_atTheFinalDivision(String instructions, int numerator,
                int denominator, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            float dose = (float) numerator / denominator;
            assertThat(rx.getTakeMin()).isCloseTo(dose, within(1e-6f));
            assertThat(rx.getTakeMax()).isCloseTo(dose, within(1e-6f));
            var staged = rx.copyForCalculation();
            assertThat(staged.getExactTakeMin()).isEqualTo(numerator + "/" + denominator);
            assertThat(staged.getExactTakeMax()).isEqualTo(staged.getExactTakeMin());
            staged.setTakeMin(2f);
            staged.setTakeMax(3f);
            assertThat(staged.getExactTakeMin()).isNull();
            assertThat(staged.getExactTakeMax()).isNull();
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "Take 1 tablet every day x 7 days | 1 | 1 | 7",
            "Take 1 tablet every 7 days for 2 weeks | 1 | 1 | 2",
            "Take 1 tablet every month for 3 months | 1 | 1 | 3",
            "Take 1 tablet every 3 months for 6 months | 1 | 1 | 2",
            "Take 1 tablet every 5 hours x 7 days | 1 | 1 | 34",
            "Take 1 tablet every 2 days x 7 days | 1 | 1 | 4",
            "Take 1 tablet every 3 weeks x 6 weeks | 1 | 1 | 2",
            "Take 1 tablet every 2 months x 6 months | 1 | 1 | 3",
            "Take 1 tablet BID (twice daily) x 7 days | 1 | 1 | 14",
            "Take 1 tablet BID, QID x 7 days | 1 | 1 | 0",
            "for 7 days take 1 tablet twice daily | 1 | 1 | 14",
            "Take 1 tab PO 3/7 BID | 1 | 1 | 0",
            "Take 1 tablet BID in 2/52 | 1 | 1 | 0",
            "Take 1 tablet BID max 3 daily | 1 | 1 | 0",
            "Take 1 to 2 times daily x 7 days | 0 | 0 | 0",
            "Take 1-2tabs PO daily x 7 days | 1 | 2 | 14",
            "Take 1-2mL PO daily x 7 days | 1 | 2 | 14",
            "Take 1-2unknown PO daily x 7 days | 0 | 0 | 0",
            "Take 1 to relieve pain BID x 7 days | 1 | 1 | 14",
            "Inhale 1 to 2 puffs every 4 hours for 7 days | 1 | 2 | 84",
            "Inhale 2 puffs via spacer q6h x 10 days | 2 | 2 | 80",
            "Inhale one puff BID x 14 days | 1 | 1 | 28",
            "2 puffs INH q6h x 10 days | 2 | 2 | 80",
            "Apply 1 patch every twenty-four hours x 2 weeks | 1 | 1 | 14",
            "Apply 2 grams topically twice daily for 7 days | 2 | 2 | 28",
            "Use 1 test strip daily x 30 days | 1 | 1 | 30",
            "Insert 1 suppository PR daily for 7 days | 1 | 1 | 7",
            "Instill 3 drops in left ear twice daily for 7 days | 3 | 3 | 42",
            "Instill 3 drops in each ear twice daily for 7 days | 3 | 3 | 84",
            "Use 1 spray in each nostril BID x 7 days | 1 | 1 | 28",
            "Use 1 bottle daily x 7 days | 1 | 1 | 7",
            "Take 30 to 60 minutes before breakfast 1 tablet daily for 7 days | 1 | 1 | 7",
            "Take 15-30 minutes before food daily for 7 days | 0 | 0 | 0"
        })
        void shouldCountExplicitAdministeredUnits_whenRoutesAndTimingVary(String text,
                float minimum, float maximum, String quantity) {
            assertParsedDose(text, minimum, maximum, quantity);
        }

        /**
         * A whole number written before a fraction is one mixed amount: "1 1/2" is one and a
         * half units, so the fraction found just before the frequency must not drop the whole
         * part. In a range such as "1-1 1/2", the fraction belongs to the upper bound, just as
         * it does after an explicit product strength. A fraction written as a schedule or
         * a ratio ("x 3/7", "140/90") never replaces an explicit leading count, and after a strength a
         * date or a comparison ("starting 3/15", "on 1/4", "> 90/140") is not the dose either, whether
         * the route is written before it or right after it ("starting 3/15 PO"), a hyphenated date
         * ("starting 3-15 PO") is not a dose range, and a threshold ("if SBP >= 140", "greater than
         * 140", "over 140") is not a dose before the frequency either. An amount that
         * measures a time ("2 1/2 hours before meals", "30 min before meals") is not a dose; the dose
         * is the one explicit amount written after it, if any.
         */
        @ParameterizedTest(name = "{0} keeps dose {1}-{2}")
        @CsvSource(delimiter = '|', value = {
            "Take 1 1/2 TID x 10 days | 1.5 | 1.5 | 45",
            "1 1/2 TID x 10 days | 1.5 | 1.5 | 45",
            "Take 2 1/2 BID x 4 days | 2.5 | 2.5 | 20",
            "1000 mg po 1 1/2 tid x 10 days | 1.5 | 1.5 | 45",
            "Take 1/2 TID x 10 days | 0.5 | 0.5 | 15",
            "1 1/4 BID x 30 days | 1.25 | 1.25 | 75",
            "Take 1-1 1/2 TID x 10 days | 1 | 1.5 | 45",
            "Take 1 tab x 3/7 BID x 3 days | 1 | 1 | 6",
            "1 tab po for 3/7 bid x 3 days | 1 | 1 | 6",
            "Take 6 tabs po 1/7 weekly x 12 weeks | 6 | 6 | 72",
            "Take 1 tab PO if SBP > 140/90 BID x 30 days | 1 | 1 | 60",
            "1000 mg po starting 3/15 bid x 30 days | 0 | 0 | 0",
            // "1/4" is the first of April or a quarter of a tablet
            "500 mg po on 1/4 bid x 30 days | 0 | 0 | 0",
            "1000 mg po if BP > 90/140 bid x 30 days | 0 | 0 | 0",
            "1000 mg starting 3/15 PO BID x 30 days | 0 | 0 | 0",
            "Take 1000 mg starting 3/15 po bid x 30 days | 0 | 0 | 0",
            "500 mg on 1/4 po bid x 30 days | 0 | 0 | 0",
            "1000 mg if BP > 90/140 PO bid x 30 days | 0 | 0 | 0",
            "500 mg on 1/4 by mouth bid x 30 days | 0 | 0 | 0",
            "1000 mg starting 3-15 PO BID x 30 days | 0 | 0 | 0",
            "Take 1000 mg starting 3-15 po bid x 30 days | 0 | 0 | 0",
            "500 mg on 1-4 po bid x 30 days | 0 | 0 | 0",
            "1000 mg if BP > 140-90 PO bid x 30 days | 0 | 0 | 0",
            "1000 mg po starting 3-15 bid x 30 days | 0 | 0 | 0",
            "Take 1 tab po starting 3-15 bid x 30 days | 1 | 1 | 60",
            "1000 mg po if SBP > 140 bid x 30 days | 0 | 0 | 0",
            "Take 1 tab po if SBP > 140 bid x 30 days | 1 | 1 | 60",
            "Take 1 tab po if SBP >= 140 BID x 30 days | 1 | 1 | 60",
            "1000 mg po if SBP >= 140 bid x 30 days | 0 | 0 | 0",
            "1000 mg if SBP <= 140 PO bid x 30 days | 0 | 0 | 0",
            "1000 mg if BP >= 90/140 PO bid x 30 days | 0 | 0 | 0",
            "Take 1 tab po if SBP greater than 140 bid x 30 days | 1 | 1 | 60",
            "1000 mg po if BP over 140 bid x 30 days | 0 | 0 | 0",
            "1000 mg if glucose above 10 PO bid x 30 days | 0 | 0 | 0",
            "Take 1 tab po if HR below 60 daily x 30 days | 1 | 1 | 30",
            // Twelve per day at the maximum would exceed the written limit of eight.
            "Take 1-2 tabs po q4h prn not to exceed 8 daily x 5 days | 1 | 2 | 0",
            "Take 1 tab po q4h prn max 6 daily x 5 days | 1 | 1 | 30",
            "1000 mg = 2 tabs po bid x 7 days | 2 | 2 | 28",
            "Take 1000 mg (= 2 tabs) po bid x 7 days | 2 | 2 | 28",
            "500 mg = 1/2 tab po bid x 7 days | 0.5 | 0.5 | 7",
            "1000 mg 1/2 po tid x 8 days | 0.5 | 0.5 | 12",
            "1000 mg 1/2 - 1 tab po bid x 7 days | 0.5 | 1 | 14",
            "1000 mg 1 1/2 po bid x 7 days | 1.5 | 1.5 | 21",
            "Take 1 1/2 hr before meals 1 tab po bid x 7 days | 1 | 1 | 14",
            "Take 1 1/2 hours before meals 1 tab po bid x 7 days | 1 | 1 | 14",
            "Take 2 1/2 hours before meals 1 tab po bid x 7 days | 1 | 1 | 14",
            "Take 30 min before meals 1 tab po bid x 7 days | 1 | 1 | 14",
            "Take 2 hours before bed 1 tab po qhs x 30 days | 1 | 1 | 30",
            "Take 1/2 hr before meals 1 tab po bid x 7 days | 1 | 1 | 14",
            "30 min before meals 1 tab po bid x 7 days | 1 | 1 | 14",
            "Take 30 min before meals bid x 7 days | 0 | 0 | 0",
            "Take 1 tab 30 min before breakfast daily x 30 days | 1 | 1 | 30",
            "1 1/2 tabs po bid x 30 days | 1.5 | 1.5 | 90",
            "Take 1 1/2 tab po daily x 30 days | 1.5 | 1.5 | 45",
            "2 1/2 tabs po daily x 30 days | 2.5 | 2.5 | 75",
            "1 3/4 tabs po daily x 30 days | 1.75 | 1.75 | 53",
            "Take 1 1/2 po TID x 10 days | 1.5 | 1.5 | 45",
            "1 1/2 tab weekly x 12 weeks | 1.5 | 1.5 | 18",
            "Take 1 1/2 tablets po q4-6h prn x 5 days | 1.5 | 1.5 | 45"
        })
        void shouldKeepWholePart_whenMixedNumberPrecedesFrequency(String instructions,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * Issue #3876 defaults a strength to one unit only when no explicit count is given. A
         * count written with its dose form between the strength and the frequency, such as
         * "1000 mg (2 tabs)", is that explicit count. A range is one count, with or without spaces
         * and with mixed-number bounds ("1 - 2 tabs", "1-1 1/2 tabs"). Dispensing counts ("#30 tabs",
         * "dispense 30 tabs") are not doses, and one that differs from the course leaves the quantity
         * to the prescriber. So does a count after the course, which contradicts the single unit.
         */
        @ParameterizedTest(name = "{0} keeps dose {1}-{2}")
        @CsvSource(delimiter = '|', value = {
            "1000 mg (2 tabs) po tid x 7 days | 2 | 2 | 42",
            "Take 1000 mg (2 tabs) po tid x 7 days | 2 | 2 | 42",
            "Take 1000mg (2 tablets) PO TID x 7 days | 2 | 2 | 42",
            "1000 mg po 2 tabs tid x 7 days | 2 | 2 | 42",
            "500 mg 2 tabs po bid x 10 days | 2 | 2 | 40",
            "500 mg 2 caps po bid x 10 days | 2 | 2 | 40",
            "Take 500 mg (1 capsule) po tid x 7 days | 1 | 1 | 21",
            "Take 500-1000 mg (1-2 tabs) po q6h x 5 days | 1 | 2 | 40",
            "Take 1000 mg (1/2 tab) po bid x 10 days | 0.5 | 0.5 | 10",
            "100 mcg 2 puffs BID x 30 days | 2 | 2 | 120",
            "Take 2 g (4 tabs) po once daily x 1 day | 4 | 4 | 4",
            "Take 12.5 mg (1/2 tab) po daily x 30 days | 0.5 | 0.5 | 15",
            "1000 mg po 2 tablets with food tid x 7 days | 2 | 2 | 42",
            "Take 250 mg (5 mL) po tid x 10 days | 5 | 5 | 150",
            "500mg 2 po tid x 7 days | 2 | 2 | 42",
            "15 mg (6 tabs) po weekly x 12 weeks | 6 | 6 | 72",
            "2000 IU (2 caps) po daily x 30 days | 2 | 2 | 60",
            "1000 mg (2 x 500 mg tabs) po q6h for 7 days | 2 | 2 | 56",
            "1000 mg (2 x 500 mg) po tid x 7 days | 2 | 2 | 42",
            "Take 1000 mg (2 x 500mg) po tid x 7 days | 2 | 2 | 42",
            "Take 20 mg (2 x 10 mg tabs) po daily x 30 days | 2 | 2 | 60",
            "2.5 mg (1/2 x 5 mg tabs) po daily x 30 days | 0.5 | 0.5 | 15",
            "1000 mg 1 1/2 tabs PO BID x 7 days | 1.5 | 1.5 | 21",
            "1000 mg (1 1/2 tabs) po bid x 7 days | 1.5 | 1.5 | 21",
            "500 mg 2 1/2 tabs po bid x 7 days | 2.5 | 2.5 | 35",
            "1000 mg 1 1/2 po bid x 7 days | 1.5 | 1.5 | 21",
            "Take 30 min before meals 1 1/2 tabs po bid x 7 days | 1.5 | 1.5 | 21",
            "1000 mg 1 - 2 tabs po bid x 7 days | 1 | 2 | 28",
            "1000 mg (1 - 2 tabs) po bid x 7 days | 1 | 2 | 28",
            "1000 mg 1-1 1/2 tabs po bid x 7 days | 1 | 1.5 | 21",
            "1000 mg 1 - 1 1/2 tabs po bid x 7 days | 1 | 1.5 | 21",
            "500 mg 1 1/2 - 2 tabs po bid x 7 days | 1.5 | 2 | 28",
            "Take 30 min before meals 1 - 2 tabs po bid x 7 days | 1 | 2 | 28",
            "1000 mg #30 tabs po tid x 7 days | 0 | 0 | 0",
            "1000 mg dispense 30 tabs po tid x 7 days | 0 | 0 | 0",
            "1000 mg dispense 30 tabs po tid x 4 weeks; follow up in 7 days | 0 | 0 | 0",
            "1000 mg po tid x 7 days (2 tabs) | 0 | 0 | 0",
            "1000 mg 1 tab or 2 tabs po tid x 7 days | 1 | 2 | 42"
        })
        void shouldUseExplicitCount_whenStrengthIsFollowedByCountedDoseForm(String instructions,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * A volume or count written as a vehicle, a ceiling or an amount to dispense is not the
         * dose, even when it sits right before the frequency: "1 g IV in 100 mL Q8H" does not
         * read 100 mL as the dose (and withholds dose/quantity without a product strength under
         * Decision 5), and "max 8 tabs daily" is a limit that lends the dose no frequency.
         */
        @ParameterizedTest(name = "{0} keeps dose {1}-{2}")
        @CsvSource(delimiter = '|', value = {
            "1 g IV in 100 mL Q8H x 7 days | 0 | 0 | 0",
            "2 g IV in 50 mL TID x 7 days | 0 | 0 | 0",
            "Take 1 g PO in 250 mL OD x 30 days | 0 | 0 | 0",
            "Take 1 g PO dissolved in 100 mL TID x 7 days | 0 | 0 | 0",
            "1 g mixed with 250 mL BID x 14 days | 0 | 0 | 0",
            "Take 1 g po in 125-250 mL daily x 30 days | 0 | 0 | 0",
            "Take 1 g po in 125 - 250 mL daily x 30 days | 0 | 0 | 0",
            "1 g IM reconstituted in 3.5 mL daily x 3 days | 0 | 0 | 0",
            "Take 500 mg with 250 mL BID x 7 days | 0 | 0 | 0",
            "Take 1000 mg PO, max 8 tabs daily x 7 days | 0 | 0 | 0",
            "Take 1 g PO, max 4 sachets daily x 7 days | 0 | 0 | 0",
            "100 mg/5mL PO 10mL TID x 7 days | 10 | 10 | 210"
        })
        void shouldNotReadVehicleOrCeilingAsDose_whenStrengthLeads(String instructions,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * Grams put on the skin or a mucosa are the amount applied, however the site is written,
         * not only after Apply, Rub well in or the TOP. route.
         */
        @ParameterizedTest(name = "{0} keeps dose {1}-{2}")
        @CsvSource(delimiter = '|', value = {
            "2 g TOP BID x 14 days | 2 | 2 | 56",
            "2 g topically BID x 14 days | 2 | 2 | 56",
            "2g topical bid x 14 days | 2 | 2 | 56",
            "2 g to affected area BID x 14 days | 2 | 2 | 56",
            "2 g bid to affected area x 14 days | 2 | 2 | 56",
            // one amount for two knees may be for each of them or for both
            "4 g qid to knees x 30 days | 4 | 4 | 0",
            "5 g PV qhs x 7 days | 5 | 5 | 35",
            "5 g intravaginally qhs x 7 days | 5 | 5 | 35",
            "1 g po bid x 14 days | 0 | 0 | 0"
        })
        void shouldKeepGramAmount_whenAppliedToSkinOrMucosa(String instructions,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * A rectal gram amount is the strength of one suppository or enema (mesalamine 1 g,
         * 4 g/60 mL), not grams of cream: withheld without a product strength (Decision 5), units
         * of the selected suppository's strength, and one enema when the dose is what the label
         * says one holds. A 4 g enema is never dispensed as 120, and part of an enema is not counted.
         */
        @ParameterizedTest(name = "{0} with {1} {2} gives {3}-{4}, quantity {5}")
        @CsvSource(delimiter = '|', value = {
            "4 g PR qhs x 30 days | | | 0 | 0 | 0",
            "4 g rectally qhs x 30 days | | | 0 | 0 | 0",
            "4 g PR qhs x 30 days | 4g/60ml | ENEMA | 1 | 1 | 30",
            "2 g PR qhs x 30 days | 4g/60ml | ENEMA | 0 | 0 | 0",
            "1 g PR qhs x 30 days | 500mg | SUPPOSITORY | 2 | 2 | 60"
        })
        void shouldReadGramsAsStrength_whenGivenRectally(String instructions, String dosage, String drugForm,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, dosage, drugForm, minimum, maximum, quantity);
        }

        /**
         * With a cream, ointment or gel selected, a gram amount is what is applied even when the
         * directions name no site or route: "2-4 g qid" of diclofenac gel is grams of gel, as it was
         * before #3876. A gram tablet stays a strength.
         */
        @ParameterizedTest(name = "{0} with {1} {2} gives {3}-{4}, quantity {5}")
        @CsvSource(delimiter = '|', value = {
            "2-4 g qid x 30 days | 1.16% | GEL | 2 | 4 | 480",
            "4g QID x 30 days | 1.16% | GEL | 4 | 4 | 480",
            "1 g bid x 14 days | 1.0% | CREAM | 1 | 1 | 28",
            "2 g PR bid x 14 days | 1.0% | OINTMENT | 2 | 2 | 56",
            "1 g po qid x 7 days | 1.0g | TABLET | 1 | 1 | 28"
        })
        void shouldKeepGramAmount_whenSelectedProductIsTopical(String instructions, String dosage, String drugForm,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, dosage, drugForm, minimum, maximum, quantity);
        }

        /**
         * A dose per body size and a zero strength state no fixed administered amount, so nothing
         * is inferred and the Rx page keeps the card's quantity.
         */
        @ParameterizedTest(name = "{0} leaves the dose and quantity unset")
        @ValueSource(strings = {
            "Take 10 mg/kg po tid x 7 days", "15 mg/kg po tid x 7 days", "5 mcg/kg IV tid x 7 days",
            "100 mg/m2 po tid x 7 days", "0.0 mg po bid x 7 days"
        })
        void shouldLeaveDoseUnset_whenStrengthHasNoFixedAmount(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(0f);
            assertThat(rx.getTakeMax()).isEqualTo(0f);
            assertThat(rx.getFrequencyCode()).isNotEmpty();
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        /**
         * When the selected product has one known strength (the Rx page stages {@code dosage} as
         * "500.0mg", the legacy drug-choice page as "500.0 mg"), the typed strength is divided by it:
         * 1000 mg of a 500 mg tablet is two tablets, 0.5 mg of a 1 mg tablet is half a tablet. A
         * result that is not a whole number of units (halves and quarters for tablets only) or more
         * than 20 units leaves the dose unset so the prescriber's quantity is kept, and a modified-release or
         * enteric-coated tablet is never split. A patch named after what it gives off ("25.0mcg/hr") counts as
         * one patch when the dose is the same amount. A liquid is counted in millilitres: 250 mg of
         * "250.0mg/5.0ml" is 5 mL. A count that contradicts the strength (two tablets of 1000 mg for 1000 mg)
         * leaves the dose unset as well. Only comparable strengths can be used, including an IU
         * amount for a tablet or capsule labelled in IU. The weight of one IU depends on the
         * ingredient. Insulin doses in units alone leave the dose fields empty.
         */
        @ParameterizedTest(name = "{0} with {1} {2} gives {3}-{4}, quantity {5}")
        @CsvSource(delimiter = '|', value = {
            "1000 mg po tid x 7 days | 500.0mg | TABLET | 2 | 2 | 42",
            "1000 mg po tid x 7 days | 1000.0mg | TABLET | 1 | 1 | 21",
            "1000mg po tid x 7 days | 500.0mg | TABLET | 2 | 2 | 42",
            "Take 1 g po tid x 7 days | 500.0mg | CAPSULE | 2 | 2 | 42",
            "Take 2 grams po tid x 7 days | 1000.0mg | TABLET | 2 | 2 | 42",
            "Take 1 gram po bid x 7 days | 500.0mg | CAPSULE | 2 | 2 | 28",
            "Take 2000 international units po daily x 30 days | 1000.0unit | TABLET | 2 | 2 | 60",
            "Take 40 milliequivalents po daily x 7 days | 20.0meq | TABLET (EXTENDED-RELEASE) | 2 | 2 | 14",
            "Take 0.5 mg po qhs x 30 days | 1.0mg | TABLET | 0.5 | 0.5 | 15",
            "Take 3 mg po daily x 30 days | 1.0mg | TABLET | 3 | 3 | 90",
            "Take 2 mg po q4h x 5 days | 1.0mg | TABLET | 2 | 2 | 60",
            "Take 40 mg po daily x 5 days | 5.0mg | TABLET | 8 | 8 | 40",
            "Take 100 mcg po daily x 90 days | 50.0mcg | TABLET | 2 | 2 | 180",
            "Take 2000 IU po daily x 90 days | 1000.0unit | TABLET | 2 | 2 | 180",
            "Take 250 mg po daily x 30 days | 500.0mg | TABLET | 0.5 | 0.5 | 15",
            "Take 750 mg po daily x 30 days | 1500.0mg | TABLET (EXTENDED-RELEASE) | 0 | 0 | 0",
            "Take 40 mg po daily x 30 days | 80.0mg | TABLET (ENTERIC-COATED) | 0 | 0 | 0",
            "Take 1000 mg po daily x 30 days | 500.0mg | TABLET (EXTENDED-RELEASE) | 2 | 2 | 60",
            "Take 500-1000 mg po q6h x 5 days | 500.0mg | TABLET | 1 | 2 | 40",
            "Take 20 mg po daily x 30 days | 20.0mg tablet | TABLET | 1 | 1 | 30",
            "Take 250 mg po daily x 30 days | 500.0mg | CAPSULE | 0 | 0 | 0",
            "Take 300 mg po daily x 30 days | 500.0mg | TABLET | 0 | 0 | 0",
            "Take 1000 mg po daily x 30 days | 5.0mg | TABLET | 0 | 0 | 0",
            "Take 250 mg po tid x 10 days | 250.0mg/5.0ml | SUSPENSION | 5 | 5 | 150",
            "Take 10 mg po daily x 30 days | 10.0mg | SOLUTION | 0 | 0 | 0",
            "1000 mg po tid x 7 days | 500.0 mg | TABLET | 2 | 2 | 42",
            "Take 325 mg po q4h x 5 days | 325.0mg 30.0mg | TABLET | 1 | 1 | 30",
            "Take 300 mg po q4h x 5 days | 300.0 mg / 30.0 mg / 15.0 mg | TABLET | 1 | 1 | 30",
            "Take 5 mg po q4h prn x 5 days | 5.0 mg / 325.0 mg | TABLET | 1 | 1 | 30",
            "Take 1 tab po q4h prn x 5 days | 5.0 mg / 325.0 mg | TABLET | 1 | 1 | 30",
            "Take 25 mcg daily x 30 days | 25.0mcg/hr | PATCH | 1 | 1 | 30",
            "Take 250 mg po tid x 10 days | 250.0 mg/5.0ml | SUSPENSION | 5 | 5 | 150",
            "Take 125 mg po tid x 10 days | 125.0 mg / 31.25 mg | SUSPENSION | 0 | 0 | 0",
            "Apply 50 mg bid x 14 days | 50.0mg/1.0g | CREAM | 0 | 0 | 0",
            "Take 1000 IU po daily x 30 days | 25.0mcg | TABLET | 0 | 0 | 0",
            "1000 IU daily x 90 days | 1000.0unit | TABLET | 1 | 1 | 90",
            "2000 IU daily x 90 days | 1000.0unit | CAPSULE | 2 | 2 | 180",
            "20 IU qhs x 30 days | 100.0unit/ml | SOLUTION | 0 | 0 | 0",
            "20 IU qhs x 30 days | 100.0unit | SOLUTION | 0 | 0 | 0",
            "Take 10 IU SC qhs x 30 days | 1000.0unit | TABLET | 0 | 0 | 0",
            "1000 mg (2 tabs) po tid x 7 days | 1000.0mg | TABLET | 0 | 0 | 0",
            "Take 1 1/2 mg po daily x 30 days | 0.5mg | TABLET | 3 | 3 | 90",
            "Take 5 mL po tid x 7 days | 250.0mg/5.0ml | SUSPENSION | 5 | 5 | 105",
            "Take 100 mcg INH BID x 30 days | 50.0mcg/act | METERED-DOSE AEROSOL | 2 | 2 | 120",
            "Take 800 mcg INH BID x 30 days | 400.0mcg/actuation | INHALER | 2 | 2 | 120",
            "Take 100 mcg INH BID x 30 days | 50.0 MCG/ACT | AEROSOL | 2 | 2 | 120",
            "Take 100 mcg intranasally daily x 30 days | 50.0mcg/spray | SPRAY, METERED DOSE | 2 | 2 | 60",
            "Take 400 mcg INH BID x 30 days | 200.0mcg/dose | POWDER (METERED DOSE) | 2 | 2 | 120",
            "Take 50 mcg INH BID x 30 days | 50.0mcg/act | METERED-DOSE AEROSOL | 1 | 1 | 60",
            "Take 2 puffs INH BID x 30 days | 50.0mcg/act | METERED-DOSE AEROSOL | 2 | 2 | 120",
            "Take 75 mcg INH BID x 30 days | 50.0mcg/act | METERED-DOSE AEROSOL | 0 | 0 | 0"
        })
        void shouldDivideByProductStrength_whenSelectedProductStrengthIsKnown(String instructions,
                String dosage, String drugForm, float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, dosage, drugForm, minimum, maximum, quantity);
        }

        @Test
        void shouldNotReuseAStoredDose_whenActivityAndMassCannotBeCompared() {
            String instructions = "Take 1000 IU daily";
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setDosage("25 mcg");
            rx.setDrugForm("TABLET");
            rx.setFrequencyCode("OD");
            rx.setTakeMin(1f);
            rx.setTakeMax(1f);
            rx.suggestQuantity("30");

            assertThat(RxUtil.wholeDurationUnits(rx, "D")).isNull();
            RxUtil.instrucParser(rx);

            assertDoseAndQuantity(rx, 0, 0, "0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);
            assertThat(rx.getSpecial()).isEqualTo(instructions);
        }

        /**
         * Product strengths are staged without a trailing zero since #6185 ("500mg", "500 mg",
         * "5 mg / 325 mg"), while prescriptions written before it keep "500.0mg". The typed strength
         * is divided by the product strength the same way in both shapes.
         */
        @ParameterizedTest(name = "{0} with {1} {2} gives {3}-{4}, quantity {5}")
        @CsvSource(delimiter = '|', value = {
            "1000 mg po tid x 7 days | 500mg | TABLET | 2 | 2 | 42",
            "1000 mg po tid x 7 days | 500 mg | TABLET | 2 | 2 | 42",
            "Take 1 g po tid x 7 days | 500mg | CAPSULE | 2 | 2 | 42",
            "Take 0.5 mg po qhs x 30 days | 1mg | TABLET | 0.5 | 0.5 | 15",
            "Take 250 mg po daily x 30 days | 500mg | TABLET | 0.5 | 0.5 | 15",
            "Take 20 mg po daily x 30 days | 20mg tablet | TABLET | 1 | 1 | 30",
            "Take 2000 IU po daily x 90 days | 1000unit | TABLET | 2 | 2 | 180",
            "Take 325 mg po q4h x 5 days | 325mg 30mg | TABLET | 1 | 1 | 30",
            "Take 5 mg po q4h prn x 5 days | 5 mg / 325 mg | TABLET | 1 | 1 | 30",
            "Take 250 mg po tid x 10 days | 250mg/5ml | SUSPENSION | 5 | 5 | 150",
            "Take 5 mL po tid x 7 days | 250mg/5ml | SUSPENSION | 5 | 5 | 105",
            "Take 25 mcg daily x 30 days | 25mcg/hr | PATCH | 1 | 1 | 30",
            "Take 100 mcg INH BID x 30 days | 50mcg/act | METERED-DOSE AEROSOL | 2 | 2 | 120",
            "Take 125 mg po tid x 10 days | 125 mg / 31.25 mg | SUSPENSION | 0 | 0 | 0",
            "Apply 50 mg bid x 14 days | 50mg/1g | CREAM | 0 | 0 | 0"
        })
        void shouldDivideByProductStrength_whenStrengthHasNoTrailingZero(String instructions,
                String dosage, String drugForm, float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, dosage, drugForm, minimum, maximum, quantity);
        }

        /**
         * A drug that is typed in by hand has no strength on record, only a name. The name often says it. Without it,
         * one amount of drug counts as one unit, as in the releases before.
         */
        @ParameterizedTest(name = "{1} of {0} gives {2}")
        @CsvSource(delimiter = '|', value = {
            "Amoxicillin 250 mg | Take 500 mg TID x 7 days | 42",
            "Amoxicillin 250mg/5mL susp | Take 500 mg TID x 7 days | 210",
            "Prednisone 5 mg tab | Take 20 mg daily x 5 days | 20",
            "Prednisone 5 mg tab | Take 40 mg daily x 5 days then 20 mg daily x 5 days | 60",
            "Synthroid 0.05 mg | Take 100 mcg daily x 30 days | 60",
            "Vitamin D 1000 IU | Take 2000 IU daily x 30 days | 60",
            "Losartan 50 mg / HCTZ 12.5 mg | Take 50 mg daily x 30 days | 30",
            "Compounded naltrexone 1.5 mg caps x 90 | Take 15 mg daily x 30 days | 300",
            "Lipitor 20 | Take 20 mg daily x 30 days | 30",
            "Lipitor 20 | Take 40 mg daily x 30 days | 0",
            "Ramipril 10 mg | Take 5 mg daily x 30 days | 0",
            "Amoxicillin | Take 500 mg TID x 7 days | 0",
            "Prednisone | Take 40 mg daily x 5 days then 20 mg daily x 5 days | 0",
            "Tylenol #3 | Take 30 mg daily x 30 days | 0",
            "Metformin 500 mg | Take 2 tabs BID x 7 days | 28",
            "Voltaren Emulgel 1.16% 100 g | Apply 2 g QID x 7 days | 56"
        })
        void shouldReadTheStrength_fromTheNameOfATypedDrug(String name, String directions, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(directions);
            rx.setCustomName(name);

            RxUtil.instrucParser(rx);

            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        /** Only a unit that is wrong for every product of the form is refused. */
        @ParameterizedTest(name = "{0} of a {1} gives {2}")
        @CsvSource(delimiter = '|', value = {
            "Take 5 mL BID x 7 days | TABLET | 0", "Take 5 mL BID x 7 days | SYRUP | 70",
            "Take 1 tab BID x 7 days | CREAM | 0", "Take 1 tab BID x 7 days | ORAL SUSPENSION | 0",
            "Take 1 tab BID x 7 days | METERED-DOSE AEROSOL | 0", "Take 1 tab BID x 7 days | KIT | 14",
            "Inhale 2 puffs BID x 7 days | TABLET | 0", "Inhale 2 puffs BID x 7 days | SOLUTION | 28",
            "Instill 1 drop BID x 7 days | CAPSULE | 0", "Instill 1 drop BID x 7 days | SOLUTION | 14",
            "Apply 1 patch daily x 7 days | GEL | 0", "Apply 1 patch daily x 7 days | PATCH | 7",
            "Apply 5 mL BID x 7 days | LOTION | 70", "Insert 1 supp daily x 7 days | VAGINAL TABLET | 7"
        })
        void shouldWithholdTheQuantity_whenTheUnitDoesNotFitTheProduct(String directions, String form, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(directions);
            rx.setDrugForm(form);

            RxUtil.instrucParser(rx);

            assertThat(rx.getQuantity()).isEqualTo(quantity);
            assertThat(rx.getNoQuantityReason()).isEqualTo("0".equals(quantity) ? NoQuantityReason.DOSE_FORM : null);
            assertThat(rx.getTakeMax() > 0).as("a saved dose counts units of the product").isEqualTo(!"0".equals(quantity));
            assertThat(rx.getPolicyViolations()).isEmpty();
        }

        /**
         * IU taken by mouth is a strength even when no PO/SL token is parsed ("by mouth", "orally",
         * or the method Take with no other route). Without a product strength on file, Decision 5
         * withholds both dose and quantity (STRENGTH_UNKNOWN); smaller injectable/unit amounts stay
         * withheld as DOSE_IN_UNITS.
         */
        @ParameterizedTest(name = "{0} keeps dose {1}-{2}")
        @CsvSource(delimiter = '|', value = {
            "Take 1000 IU daily x 30 days | 0 | 0 | 0",
            "1000 IU by mouth daily x 30 days | 0 | 0 | 0",
            "1000 IU orally daily x 30 days | 0 | 0 | 0",
            "Take 50000 IU weekly x 8 weeks | 0 | 0 | 0",
            "20 IU qhs x 30 days | 0 | 0 | 0",
            "10 IU subcut qhs x 30 days | 0 | 0 | 0"
        })
        void shouldReadOralInternationalUnits_whenDirectionsSayByMouth(String instructions,
                float minimum, float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * A prescription that already carries an administered unit keeps the amount the
         * prescriber typed with explicit per-dose syntax, so the structured dose, the
         * original directions and the clinical export (takeMin with unit) still agree.
         */
        @Test
        void shouldPreserveExplicitGramDoseAndUnit_whenPerDoseSyntaxIsUsed() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 17 g per dose PO daily x 7 days");
            rx.setUnit("gm");
            rx.setDosage("");
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(17f);
            assertThat(rx.getTakeMax()).isEqualTo(17f);
            assertThat(rx.getUnit()).isEqualTo("gm");
            assertThat(rx.getDosage()).isEmpty();
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("OD");
            assertThat(rx.getQuantity()).isEqualTo("119");
            assertThat(rx.getSpecial()).isEqualTo("Take 17 g per dose PO daily x 7 days");
        }

        /**
         * Detailed review item 2: a prescription with no product strength that carries an explicit
         * gram dose unit (as the legacy dose editor stores it) keeps the typed gram amount, with or
         * without "per dose", so the structured dose and the exported unit agree (17 gm, not 1 gm).
         * Without that unit, or with a drug-reference strength, the strength rules apply.
         */
        @ParameterizedTest(name = "{0} with unit ''{1}'' and dosage ''{2}'' keeps {3}, quantity {4}")
        @CsvSource(delimiter = '|', value = {
            "Take 17 g PO daily x 7 days | gm | '' | 17 | 119",
            "Take 17 g PO daily x 7 days | g | '' | 17 | 119",
            "Take 17 g per dose PO daily x 7 days | gm | '' | 17 | 119",
            "Take 17 g PO daily x 7 days | '' | '' | 0 | 0",
            "Take 1 g PO daily x 7 days | '' | '' | 0 | 0",
            "Take 17 g PO daily x 7 days | gm | 17.0g | 1 | 7",
            "Take 500 mg PO BID x 7 days | mg | '' | 0 | 0"
        })
        void shouldKeepTypedGramDose_whenPrescriptionCarriesGramDoseUnit(String instructions, String unit,
                String dosage, float dose, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setUnit(unit);
            rx.setDosage(dosage);
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(dose);
            assertThat(rx.getTakeMax()).isEqualTo(dose);
            assertThat(rx.getUnit()).isEqualTo(unit);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        /**
         * No dispensing quantity is calculated when the entered quantity carries a unit suffix, so the
         * Rx page keeps what the prescriber typed ("119 g").
         */
        @Test
        void shouldNotCalculateQuantity_whenQuantityUnitIsPresent() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 17 g per dose PO daily x 7 days");
            rx.setUnit("gm");
            rx.setQuantity("119");
            rx.setUnitName("g");
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(17f);
            assertThat(rx.getUnit()).isEqualTo("gm");
            assertThat(rx.getUnitName()).isEqualTo("g");
            // The Rx page keeps the typed "119 g" when no quantity is calculated.
            assertThat(rx.getQuantity()).isEqualTo("0");
        }
    }

    // -------------------------------------------------------------------------
    // Null / empty guard
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("null and empty instructions")
    class NullAndEmpty {

        @Test
        @DisplayName("should not throw when prescription is null")
        void shouldNotThrow_whenPrescriptionIsNull() {
            assertThatCode(() -> RxUtil.instrucParser(null)).doesNotThrowAnyException();
        }

        @Test
        void shouldAnswerNothing_whenThereIsNoPrescription() {
            assertThat(RxUtil.findDuration(null)).isNull();
            assertThat(RxUtil.wholeDurationUnits((RxPrescriptionData.Prescription) null, "D")).isNull();
            assertThat(RxUtil.wholeDurationUnits("30", (RxPrescriptionData.Prescription) null, "D")).isNull();
            assertThat(RxUtil.quantitySuggestionSites(null)).isZero();
        }

        @Test
        @DisplayName("should not throw when special is null")
        void shouldNotThrow_whenSpecialIsNull() {
            RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
            assertThatCode(() -> RxUtil.instrucParser(rx)).doesNotThrowAnyException();
        }
    }

    // -------------------------------------------------------------------------
    // Normal frequency parsing
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("normal frequency parsing")
    class NormalFrequency {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet PO (twice daily) x 7 days | PO | BID | 14",
                "Take 1 tablet PO (2 times daily) x 7 days | PO | BID | 14",
                "Take 1 tablet PO (BID) x 7 days | PO | BID | 14",
                "Take 1 tablet PO (daily for 7 days) | PO | OD | 7",
                "Take 1 tablet PO (BID x 7/7) | PO | BID | 14",
                "Take 1 tablet PO (in the morning daily) x 7 days | PO | OD | 7",
                "(Take 1 tablet PO twice daily) x 7 days | PO | BID | 14",
                "1 drop OD QID x 7 days | OD | QID | 28",
                "1 drop OD QID x 7 days; check pressure daily | OD | QID | 28",
                "1 drop QID OD x 7 days | OD | QID | 28",
                "1 drop O.D. twice daily x 7 days | OD | BID | 14",
                "1 drop OD (BID) x 7 days | OD | BID | 14",
                "1 drop OD 3 times a day x 7 days | OD | TID | 21",
                "1 drop OD 3 times every day x 7 days | OD | TID | 21",
                "1 drop OD twice-daily x 7 days | OD | BID | 14",
                "1 drop OD b.i.d. x 7 days | OD | BID | 14",
                "1 drop OD BID x 7 days, follow up weekly | OD | BID | 14",
                "1 drop OD BID x 7 days, test blood sugar daily | OD | BID | 14",
                "1 drop OS BID x 7 days | OS | BID | 14",
                "1 drop OS, BID x 7 days | OS | BID | 14",
                "1 OS, (BID) x 7 days | OS | BID | 14",
                "1 drop OU, BID x 7 days | OU | BID | 28",
                "Take 1 tablet per os, BID x 7 days | PO | BID | 14",
                "Instill 1 drop OS BID x 7 days. Monitor glucose OD | OS | BID | 14",
                "1 drop OS BID x 7 days; dispense a labeled bottle for each eye | OS | BID | 14",
                "Take 1 tablet OD x 7 days; monitor eye pressure daily | '' | OD | 7",
                "Take 1 tablet PO daily for 7 days. Check blood pressure 2-3 times daily | PO | OD | 7",
                "Take 1 tablet PO BID for 7 days (monitor glucose 2 or 3 times a day) | PO | BID | 14",
                "Instill 1 drop OD twice daily for 7 days; check pressure once or twice daily | OD | BID | 14",
                "2 drops total OU daily x 7 days | OU | OD | 14",
                "1 drop in each eye BID x 7 days | OU | BID | 28",
                "2 gtts per eye BID x 7 days | OU | BID | 56",
                "1 per eye BID x 7 days | OU | BID | 28",
                "2 drops total (1 in each eye) BID x 7 days | OU | BID | 28",
                "2 drops (one per eye) BID x 7 days | OU | BID | 28",
                "2 drops (1 into each eye) BID x 7 days | OU | BID | 28",
                "Instill 2 drops split evenly (1 drop in each eye) BID x 7 days | OU | BID | 28",
                "Instill 2 drops split between eyes (1 in each eye) BID x 7 days | OU | BID | 28",
                "Instill 2 drops split into (1 drop in each eye) BID x 7 days | OU | BID | 28",
                "Instill 2 drops divided as 1 drop in each eye BID x 7 days | OU | BID | 28",
                "Instill 4 drops, giving 2 in each eye BID x 7 days | OU | BID | 56",
                "1 drop in the right eye BID x 7 days then review in 2 weeks | OD | BID | 14",
                "1 drop OS BID x 7 days (14 drops total) then follow up in 2 weeks | OS | BID | 14",
                "1 drop into the right eye BID x 7 days, do not use in left eye | OD | BID | 14",
                "1 drop in the left eye BID x 7 days. Do not instill in the right eye. | OS | BID | 14",
                "1 drop OD BID x 7 days (14 drops total), then stop | OD | BID | 14",
                "1 drop OD BID x 7 days (14 drops total) | OD | BID | 14",
                "1 drop OS BID for 7 days (14 drops) | OS | BID | 14",
                "1 drop in the right eye and 1 in the left BID x 7 days (28 drops total) | OU | BID | 28",
                "1 drop in the left eye BID x 7 days. Wash hands right away. | OS | BID | 14",
                "1 drop in the left eye BID x 7 days. Lie on the right side. | OS | BID | 14",
                "1 drop OD BID x 7 days. Do not use in the left eye. | OD | BID | 14",
                "1 drop BID x 7 days. Do not use in the left eye. | '' | BID | 14",
                "1 drop OS BID x 7 days. Do not use in the right eye. | OS | BID | 14",
                "Instill 1 drop in the right eye and 1 in the left twice daily for 7 days | OU | BID | 28",
                "Instill 1 drop in the right and 1 drop in the left eye twice daily for 7 days | OU | BID | 28",
                "Instill one drop left eye and one drop right BID x 7 days | OU | BID | 28",
                "Instill 1 drop in the right eye and 1 drop in the left eye twice daily for 7 days | OU | BID | 28",
                "Instill 2 drops left eye and 2 drops right eye BID x 7 days | OU | BID | 56",
                "one drop into the left eye & 1 drop into the right eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops (1 drop into each eye) BID x 7 days | OU | BID | 28",
                "Instill 2 drops, one drop to each eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops, 1 in each eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops: 1 in each eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops; 1 in each eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops - 1 in each eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops – 1 in each eye BID x 7 days | OU | BID | 28",
                "Instill 2 drops — 1 in each eye BID x 7 days | OU | BID | 28",
                "4 drops (2 in each eye) BID x 7 days | OU | BID | 56",
                "Instill four drops (two drops in each eye) BID x 7 days | OU | BID | 56",
                "Instill 2 drops (1 in each eye) BID x 7 days | OU | BID | 28",
                "Instill two drops (one drop in each eye) BID x 7 days | OU | BID | 28",
                "Instill a total of 2 drops (1 in each eye) BID x 7 days | OU | BID | 28",
                "Instill a total of two drops (1 in each eye) BID x 7 days | OU | BID | 28",
                "1 drop (dispense 28 drops total) in each eye BID x 7 days | OU | BID | 28",
                "1 drop in each eye BID x 7 days; dispense 28 drops total | OU | BID | 28",
                "2 gtts per eye BID x 7 days, dispense a total of 56 gtts | OU | BID | 56",
                "Instill 2 drops in total (1 in each eye) BID x 7 days | OU | BID | 28",
                "Instill two drops in each eye (four drops in total) BID x 7 days | OU | BID | 56",
                "Instill 1 drop in each eye (a total of 2 drops) BID x 7 days | OU | BID | 28",
                "1 drop per eye (2 drops total per dose) BID x 7 days | OU | BID | 28",
                "1 drop right eye once daily x 7 days | OD | OD | 7",
                "1 drop in the left eye OD x 7 days | OS | OD | 7",
                "1 drop in the left eye OD, 7 days | OS | OD | 7",
                "1 drop OS OD, 7 days | OS | OD | 7",
                "1 tablet PO OD x 7 days | PO | OD | 7",
                "Take 1 tablet PO OD once daily x 7 days | PO | OD | 7",
                "Take 1 tablet PO OD once daily x 7 days, monitor blood pressure BID | PO | OD | 7",
                "Take 1 tablet PO once a day O.D. x 7 days | PO | OD | 7",
                "Take 1 drop by mouth OD once daily x 7 days | PO | OD | 7",
                "Take 1 drop per os O.D. daily x 7 days | PO | OD | 7"
        })
        void shouldKeepSiteAndFrequency_whenDirectionsStateBoth(String text, String route, String frequency, String quantity) {
            var rx = prescriptionWithSpecial(text);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(text);
            assertThat(rx.getFullOutLine()).contains(text);
            assertThat(rx.getRoute()).isEqualTo(route);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(RxUtil.eyeDirectionClarification(text, rx)).isNull();
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        @ParameterizedTest
        @ValueSource(strings = {"follow up in 7 days", "follow up in 7d", "follow up in 3/12", "return in 7 days",
                "return for review in 3 days", "f/u in 2 weeks", "review in 7 days",
                "see me in 7 days", "visit in 3/12", "see doctor in 7d"})
        void shouldLeaveDurationUnspecified_whenOnlyTheFollowUpHasAnInterval(String followUp) {
            var rx = prescriptionWithSpecial("Instill 1 drop OD twice weekly; " + followUp);
            RxUtil.instrucParser(rx);
            assertThat(rx.isDurationSpecifiedByUser()).isFalse();
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "1 drop OD twice weekly x 4 weeks followed by recheck in 7 days | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4 weeks | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4 weeks; follow up in 7 days | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4 weeks; review in 7 days | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4 weeks; see me in 7 days | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4/52, visit in 7d | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4 weeks; return in 7 days | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4/52, return to clinic in 7 days | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4w; RTC in 7d | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4w; follow up in 7d | twice weekly | 8",
                "Instill 1 drop OD twice weekly x 4/52; follow up in 7 days | twice weekly | 8",
                "Instill 1 drop in the right eye twice a week for 4 weeks | twice weekly | 8",
                "Instill 1 drop OD twice per week for 4 weeks | twice weekly | 8",
                "Instill 1 drop OD 2x/week x 4 weeks | twice weekly | 8",
                "2 times weekly instill 1 drop OD x 4 weeks | twice weekly | 8",
                "Instill 1 drop OD once weekly x 4 weeks | Q1Week | 4",
                "Instill 1 drop OD Q2Week x 4 weeks | Q2Week | 2"
        })
        void shouldRoundTripWeeklySchedules_whenCalculatingQuantityAndDuration(
                String text, String frequency, String quantity) {
            var rx = prescriptionWithSpecial(text);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(text);
            assertThat(rx.getRoute()).isEqualTo("OD");
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getDuration()).isEqualTo("4");
            assertThat(rx.getDurationUnit()).isEqualTo("W");
            assertThat(rx.getQuantity()).isEqualTo(quantity);
            assertThat(RxUtil.eyeDirectionClarification(text, prescriptionWithSpecial(text))).isNull();
            assertThat(RxUtil.wholeDurationUnits(quantity, rx, "W")).isEqualTo("4");
            assertThat(RxUtil.wholeDurationUnits(quantity, 1f, frequency, "D")).isEqualTo("28");
        }

        @Test
        void shouldUseTheAllocatedTotal_whenInferringDurationOrCombiningWeeklySteps() {
            var rx = prescriptionWithSpecial("Instill 2 drops (1 into each eye) twice weekly");
            RxUtil.instrucParser(rx);
            assertThat(rx.getDurationUnit()).isEqualTo("W");
            assertThat(RxUtil.wholeDurationUnits("16", rx, "W")).isEqualTo("4");
            assertThat(RxUtil.findNPerDay(rx.getFrequencyCode())).isEqualTo(2.0 / 7);
            rx.setSpecial("1 drop in each eye twice weekly x 4 weeks then 1 drop weekly x 2 weeks");
            RxUtil.instrucParser(rx);
            assertThat(rx.getDuration()).isEqualTo("42");
            assertThat(rx.getQuantity()).isEqualTo("20");
        }

        @ParameterizedTest
        @ValueSource(strings = {"1 drop OD x 7 days", "1 gtt O.D. x 7 days", "1 OD x 7 days",
                "1 drop OD x 7 days; check pressure daily",
                "1 drop OD x 7 days, follow up weekly", "1 drop OD x 7 days, test blood sugar twice daily",
                "1 drop right eye (OD) x 7 days", "1 drop OD BID x 7 days then 1 drop OD x 3 days",
                "1 drop OD BID x 7 days then 1 OD x 3 days"})
        void shouldRequestClarification_whenEyeDirectionsUseAmbiguousOd(String text) {
            var rx = prescriptionWithSpecial(text);
            rx.setDrugForm("OPHTHALMIC SOLUTION");
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(text);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getPolicyViolations()).anyMatch(message -> message.contains("site and frequency"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"1 drop OS BID QID x 7 days",
                "3 drops (1 into each eye) BID x 7 days",
                "Instill a total of 3 drops (1 in each eye) BID x 7 days",
                "Instill 3 drops split evenly (1 drop in each eye) BID x 7 days",
                "Instill 2 drops divided as 2 drops in each eye BID x 7 days",
                "Instill 2 drops with 2 drops in each eye BID x 7 days",
                "Instill 2 drops allocated as follows (2 drops in each eye) BID x 7 days",
                "Instill 2 drops allocated as follows (2 in each eye) BID x 7 days",
                "Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days (12 drops total)",
                "1 drop in each eye BID x 7 days then 1 drop daily x 3 days (3 drops total)",
                "1 drop OD x 7 days then check pressure daily",
                "1 drop right eye and 1 drop left eye BID x 7 days. Do not use in the left eye.",
                "1 drop OD BID x 7 days (28 drops total); follow up in 3 days",
                "1 drop OD BID x 7 days (28 drops total) do not use in left eye",
                "1 drop OS x 7 days (14 drops total)",
                "1 drop OD BID x 7 days (28 drops total) then stop",
                "1 drop OD BID x 7 days (28 drops total)",
                "1 drop in each eye BID x 7 days (14 drops total)",
                "1 drop right eye BID x 7 days. Do not use in the right eye.",
                "1 drop OD BID x 7 days (2 drops per dose)",
                "Instill 2 drops left and 1 drop right eye BID x 7 days",
                "Instill 1 drop right and 2 drops left BID x 7 days",
                "Instill 1 drop OS and 2 OD x 7 days",
                "1 drop OS and 1 drop OD x 7 days",
                "Instill 3 drops in total (1 in each eye) BID x 7 days",
                "Instill 1 drop in each eye (a total of 3 drops) BID x 7 days",
                "Instill 1 drop in each eye (3 drops total per dose) BID x 7 days",
                "Instill 3 drops: 1 in each eye BID x 7 days",
                "Instill 2 drops - 2 in each eye BID x 7 days",
                "1 drop OU BID QID x 7 days", "1 drop in the left eye BID QID x 7 days",
                "1 drop OD x 7 days and check pressure twice daily", "1 drop OD x 7 days; recheck pressure daily"})
        void shouldRefuseAFrequencyOrTaperThatCannotBeCalculatedOrSaved(String text) {
            var rx = prescriptionWithSpecial(text);
            rx.setDrugForm("OPHTHALMIC SOLUTION");
            RxUtil.instrucParser(rx);
            String clarification = RxUtil.eyeDirectionClarification(text, rx);
            assertThat(clarification).isNotBlank();
            assertThat(rx.getPolicyViolations()).contains(clarification);
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "1 drop OS 2 OD x 7 days | OD can mean right eye or once daily",
            "1 drop right eye and 1 drop right eye BID x 7 days | separate directions",
            "1 drop right eye and 1 drop left eye and 1 drop right eye BID x 7 days | separate directions",
            "1 drop right eye and 1 drop left eye (3 drops total) BID x 7 days | total drop count",
            "Right eye 1 drop and left eye 2 drops BID x 7 days | separate directions"
        })
        void shouldRequestClarification_whenNamedEyeDosesCannotShareOneSchedule(String directions, String question) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.eyeDirectionClarification(directions, prescriptionWithSpecial(directions)))
                    .contains(question);
            assertThat(RxUtil.wholeDurationUnits("28", rx, "D")).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "7 tablets (1 daily) x 7 days", "14 tablets (one BID) for 7 days",
                "14 tablets (1 tablet PO twice daily) x 7 days"})
        void shouldLeaveQuantityForManualEntry_whenAnOralScheduleHasNoFrequencyCode(String directions) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getPolicyViolations()).isEmpty();
            var tablet = prescriptionWithSpecial(directions);
            tablet.setDrugForm("TABLET");
            assertThat(RxUtil.eyeDirectionClarification(directions, tablet)).isNull();
        }

        @ParameterizedTest(name = "{0} saves {1}")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tablet PO 2-3 times daily as needed | TID",
            "Take 1 tablet PO once or twice daily as needed | BID",
            "Take 1 tablet PO BID or TID as needed | BID-TID"
        })
        void shouldSaveTheHighestFrequencyWithoutAQuantity_whenAsNeededHasARangeAndNoLength(String directions,
                String frequency) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getPrn()).isTrue();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getPolicyViolations()).isEmpty();
        }

        @Test
        void shouldCountBothWrittenSites_whenDerivingDurationFromQuantity() {
            var rx = prescriptionWithSpecial("1 drop in the left eye, 1 drop in the right eye BID");
            RxUtil.instrucParser(rx);
            assertThat(RxUtil.wholeDurationUnits("28", rx, "D")).isEqualTo("7");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Instill 1 drop in each eye twice weekly x 4 weeks | 2 | 16",
                "Instill 1 drop in the right eye and 1 in the left twice weekly x 4 weeks | 2 | 16",
                "Instill 2 drops total (1 in each eye) twice weekly x 4 weeks | 2 | 16",
                "Instill 1 drop OD twice weekly x 4 weeks | 1 | 8",
                "Take 1 tablet PO twice weekly x 4 weeks | 1 | 8"})
        void shouldUseTheSameDoseOnReopen_whenTheStoredTextIncludesAHeadingAndFooter(
                String directions, int sites, String quantity) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
            rx.setBrandName("Synthetic drug");
            rx.setRepeat(0);
            rx.setSpecial("Synthetic drug\n" + directions + "\nQty:" + quantity + " Repeats:0");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(sites);
            assertThat(RxUtil.wholeDurationUnits(quantity, rx, "W")).isEqualTo("4");
        }

        @ParameterizedTest
        @ValueSource(strings = {"1 drop OD twice weekly x 4 weeks then 1 drop daily x 2 days",
                "1 drop in each eye twice daily x 7 days then 1 drop daily x 3 days",
                "3 drops (1 in each eye) BID x 7 days"})
        void shouldWithholdSingleScheduleSuggestions_whenOneDoseCannotDescribeTheCourse(String directions) {
            var rx = prescriptionWithSpecial(directions);
            rx.setTakeMax(1);
            rx.setFrequencyCode("BID");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
            assertThat(RxUtil.wholeDurationUnits("28", rx, "D")).isNull();
        }

        @Test
        void shouldTreatRepeatedWhitespaceAsPartOfTheWrittenFrequency() {
            var rx = prescriptionWithSpecial("1 drop OD twice  daily x 7 days then stop");
            rx.setDrugForm("OPHTHALMIC SOLUTION");
            RxUtil.instrucParser(rx);
            assertThat(RxUtil.eyeDirectionClarification(rx.getSpecial(), rx)).isNull();
            assertThat(rx.getFrequencyCode()).isEqualTo("BID");
            assertThat(rx.getQuantity()).isEqualTo("14");
        }

        @ParameterizedTest
        @ValueSource(strings = {"1 BID x 3 days", "1 OD BID x 3 days", "1 in the left eye BID x 3 days"})
        void shouldKeepOphthalmicContext_whenALaterTaperStepOmitsTheDosageForm(String laterStep) {
            String text = "1 drop OD QID x 7 days then " + laterStep;
            var rx = prescriptionWithSpecial(text);
            RxUtil.instrucParser(rx);
            assertThat(RxUtil.eyeDirectionClarification(text, prescriptionWithSpecial(text))).isNull();
            assertThat(rx.getSpecial()).isEqualTo(text);
            assertThat(rx.getRoute()).isEqualTo("OD");
            assertThat(rx.getFrequencyCode()).isEqualTo("QID");
            assertThat(rx.getDuration()).isEqualTo("10");
            assertThat(rx.getQuantity()).isEqualTo("34");
        }

        @Test
        void shouldKeepThePerEyeDoseAndUseBothSites_whenCalculatingDispenseOrDuration() {
            var rx = prescriptionWithSpecial("1 drop per eye BID x 7 days; dispense 28 drops total");
            RxUtil.instrucParser(rx);
            assertThat(rx.getTakeMin()).isEqualTo(1f);
            assertThat(rx.getTakeMax()).isEqualTo(1f);
            assertThat(RxUtil.wholeDurationUnits("28", rx, "D")).isEqualTo("7");

            rx.setSpecial("1 drop in each eye BID x 7 days then 1 daily x 3 days");
            RxUtil.instrucParser(rx);
            assertThat(rx.getDuration()).isEqualTo("10");
            assertThat(rx.getQuantity()).isEqualTo("34");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Instill 1 drop in each eye twice daily for 7 days then 1 drop daily for 3 days (34 drops total) | OU | 10 | 34",
                "1 drop OD BID x 7 days then 1 drop daily x 3 days (17 drops total) then stop | OD | 10 | 17",
                "1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days (34 drops total); review in 1 week | OU | 10 | 34",
                "Instill 1 drop in each eye BID x 7 days then instill 1 drop daily x 3 days | OU | 10 | 34",
                "1 drop per eye BID x 7 days then instill 1 drop daily x 3 days; check the left eye daily | OU | 10 | 34",
                "1 drop in each eye BID x 7 days then instill 1 drop OS, daily x 3 days then 1 drop daily x 2 days | OU | 12 | 33",
                "1 drop OD BID x 7 days then 1 drop per eye QID x 3 days then instill 1 drop QID x 2 days | OD | 12 | 54",
                "1 drop in each eye BID x 7 days then instill 1 drop in the left ear daily x 3 days | OU | 10 | 31"
        })
        void shouldCarryTheMostRecentEyeSite_whenCalculatingEachTaperStep(String directions, String firstSite,
                String duration, String quantity) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getRoute()).isEqualTo(firstSite);
            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        @Test
        @DisplayName("should parse OD frequency from instructions ending with OD")
        void shouldParseOdFrequency_whenInstructionsEndWithOd() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take one tablet OD");
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("OD");
        }

        @Test
        @DisplayName("should parse BID frequency from instructions ending with BID")
        void shouldParseBidFrequency_whenInstructionsEndWithBid() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take one tablet BID");
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("BID");
        }

        @Test
        @DisplayName("should parse OD frequency from 'once daily' synonym")
        void shouldParseOdFrequency_whenOnceDailySynonymUsed() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take one tablet once daily");
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("OD");
        }
    }

    // -------------------------------------------------------------------------
    // Word-amount code path — the fixed injection site
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("word-amount frequency parsing (regex injection fix)")
    class WordAmountFrequency {

        @Test
        @DisplayName("should parse word amount 'one OD' without PatternSyntaxException")
        void shouldParseWordAmount_withOdFrequency() {
            // Exercises the word-amount else branch which builds Pattern.compile(r1/r2)
            // using the frequency value with Pattern.quote() applied as defense-in-depth.
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("one OD");
            assertThatCode(() -> RxUtil.instrucParser(rx)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("should parse word amount 'two BID' without PatternSyntaxException")
        void shouldParseWordAmount_withBidFrequency() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("two BID");
            assertThatCode(() -> RxUtil.instrucParser(rx)).doesNotThrowAnyException();
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("BID");
        }

        @ParameterizedTest(name = "word amount ''{0}'' with OD")
        @ValueSource(strings = {
            "one OD",
            "two OD",
            "three OD",
            "four OD"
        })
        @DisplayName("should not throw for various word amounts with OD frequency")
        void shouldNotThrow_forVariousWordAmountsWithOdFrequency(String special) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(special);
            assertThatCode(() -> RxUtil.instrucParser(rx)).doesNotThrowAnyException();
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("OD");
        }
    }

    // -------------------------------------------------------------------------
    // Regex injection safety (CWE-730 / CodeQL alerts)
    // -------------------------------------------------------------------------

    /**
     * The {@code frequency} variable at the injection sites is always a standard
     * medical code extracted from a fixed {@code frequences} array (e.g. "OD",
     * "BID", "Q3-4H"). Those codes do not contain regex metacharacters in practice,
     * so direct regex injection via frequency is not currently exploitable. However,
     * {@code Pattern.quote(frequency)} is applied as defense-in-depth (consistent
     * with the same safeguard already used at the numeric-amount regex sites) to
     * guard against future additions to the frequency table and to satisfy CodeQL.
     *
     * <p>These tests verify two complementary properties:</p>
     * <ol>
     *   <li>The full instruction string can contain regex metacharacters without
     *       causing a {@link java.util.regex.PatternSyntaxException}.</li>
     *   <li>Frequencies with hyphen-range syntax (Q3-4H, Q4-6H, Q1-2H) — the
     *       closest real-world values to metacharacter-containing strings — are
     *       handled correctly through the word-amount code path.</li>
     * </ol>
     */
    @Nested
    @DisplayName("regex injection safety")
    class RegexInjectionSafety {

        @Test
        @DisplayName("should not throw PatternSyntaxException for instructions with regex metacharacters in the special string")
        void shouldNotThrowPatternSyntaxException_forMetacharactersInSpecialString() {
            // The full special string is user-derived. Verify that metacharacters
            // present elsewhere in the instruction string do not cause PatternSyntaxException
            // when instrucParser processes the recognized frequency.
            String[] adversarialPrefixes = {
                "(a+)+",      // catastrophic backtracking
                ".*.*.*",     // nested wildcards
                "[invalid",   // unclosed character class
                "(?invalid)", // invalid group
                "one\\Q OD",  // \\Q...\\E is Pattern.quote()'s own escape syntax; ensures
                              // user input containing \\Q does not break the quoting wrapper
            };
            for (String prefix : adversarialPrefixes) {
                // Embed the adversarial text before the recognized frequency so that
                // frequency detection still finds "OD" while the rest of the string
                // contains potential injection content.
                String special = prefix + " OD";
                RxPrescriptionData.Prescription rx = prescriptionWithSpecial(special);
                final String label = special;
                assertThatCode(() -> RxUtil.instrucParser(rx))
                    .as("instrucParser should not throw for special=%s", label)
                    .doesNotThrowAnyException();
            }
        }

        @ParameterizedTest(name = "word-amount path with hyphenated frequency ''{0}''")
        @ValueSource(strings = {"Q1-2H", "Q3-4H", "Q4-6H"})
        @DisplayName("should handle hyphenated frequency codes through the word-amount path without PatternSyntaxException")
        void shouldHandleHyphenatedFrequency_throughWordAmountPath(String frequencyCode) {
            // Hyphenated codes (Q3-4H, Q4-6H, Q1-2H) are the real values that come
            // closest to containing regex metacharacters — the hyphen is literal
            // outside a character class but signals a range inside one. Pattern.quote()
            // ensures the frequency is always treated as a literal regardless.
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("one " + frequencyCode);
            assertThatCode(() -> RxUtil.instrucParser(rx)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("duration derived from the quantity (findDuration)")
    class DurationFromQuantity {

        /**
         * A duration the directions state is returned as parsed; otherwise the quantity is divided
         * by the whole daily amount (dose per administration times administrations per day), which
         * the old formula multiplied by instead.
         */
        @ParameterizedTest(name = "{0} with quantity {1} lasts {2} days")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab po tid x 7 days | 21 | 7",
            "Take 1 tab po tid | 21 | 7",
            "Take 0.5 tab po tid | 7.5 | 5",
            "Take 1 tab po tid | 0.5 | 0",
            "Take 2 tabs po bid | 28 | 7",
            "Take 1/3 tab po od | 30 | 90",
            "Take 2/3 tab po od | 30 | 45"
        })
        @DisplayName("should return the stated duration or derive it by dividing the quantity by the daily amount")
        void shouldFindDuration_fromStatedDurationOrQuantity(String instructions, String quantity, String duration) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setQuantity(quantity);

            assertThat(RxUtil.findDuration(rx)).isEqualTo(duration);
        }

        /** A stated duration is returned, and the typed quantity is kept when nothing was calculated. */
        @Test
        @DisplayName("should keep the typed quantity when the directions state a duration but no dose")
        void shouldKeepTypedQuantity_whenDurationIsStatedWithoutADose() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Apply sparingly bid x 7 days");
            rx.setQuantity("30");

            assertThat(RxUtil.findDuration(rx)).isEqualTo("7");
            assertThat(rx.getQuantity()).isEqualTo("30");
        }

        @ParameterizedTest
        @ValueSource(strings = {"1,000 mL", "1/2 bottle", "2–4 bottles", "1 bottle (120 mL)", "2.5 mL"})
        void shouldKeepUnavailableDurationAndOriginalQuantity(String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 0.5 tab po tid");
            rx.setQuantity(quantity);
            assertThat(RxUtil.findDuration(rx)).isNull();
            assertThat(rx.getDispenseQuantityText()).isEqualTo(quantity);
        }

        @ParameterizedTest
        @ValueSource(strings = {"7 dispense weekly", "7 hold", "7 then stop", "7 tablets (1 daily)", "7 tablets (1 day)", "7 days (10 tablets)", "7 tablets (5 mg) daily"})
        void shouldKeepClinicalProseInTheRecordedQuantity(String text) {
            assertThat(stagedDispense(text).getRecordedQuantity()).isEqualTo(text);
            assertThat(stagedDispense(text).getRecordedUnitName()).isNull();
        }

        @Test
        void shouldSplitACompleteDecimalAndKeepThePackagingDetail() {
            assertThat(stagedDispense("2.5 mL").getRecordedQuantity()).isEqualTo("2.5");
            assertThat(stagedDispense("2.5 mL").getRecordedUnitName()).isEqualTo("mL");
            assertThat(stagedDispense("1 bottle (120 mL)").getRecordedQuantity()).isEqualTo("1");
            assertThat(stagedDispense("1 bottle (120 mL)").getRecordedUnitName()).isEqualTo("bottle (120 mL)");
        }

        /**
         * The typed quantity was split at its first run of digits, so "2.5" was read as the amount 2
         * with the unit ".5": the duration was left unset and ".5" was saved as the quantity's unit,
         * which printed as {@code Qty:2.5 .5} (#6185).
         */
        @Test
        @DisplayName("should derive the duration from a decimal quantity without inventing a unit")
        void shouldDeriveDuration_whenTypedQuantityIsADecimal() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 0.5 tab po bid");
            rx.setQuantity("2.5");

            // Half a tablet twice a day is one a day: two and a half tablets last two whole days.
            assertThat(RxUtil.findDuration(rx)).isEqualTo("2");
            assertThat(rx.getUnitName()).isNull();
            assertThat(rx.getQuantity()).isEqualTo("2.5");
        }

        @ParameterizedTest
        @CsvSource({"7.5, 75", "12.5, 125", "7.49, 74", "7.49999999, 74"})
        void shouldFloorDurationAfterDecimalDivision_whenDoseAndQuantityAreDecimal(String quantity, String days) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 0.1 tab po od");
            rx.setQuantity(quantity);

            assertThat(RxUtil.findDuration(rx)).isEqualTo(days);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        @Test
        void shouldUseExactParsedFraction_whenDerivingDurationFromQuantity() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 2/3 tab po daily");
            rx.setQuantity("2");

            assertThat(RxUtil.findDuration(rx)).isEqualTo("3");
        }

        @ParameterizedTest
        @CsvSource(nullValues = "NULL", value = {
            "NaN, OD, D", "Infinity, OD, D", "0.1, NULL, D", "0.1, OD, NULL", "0.1, PRN, D", "0, OD, D"
        })
        void shouldLeaveDurationUnknown_whenDoseOrScheduleCannotDetermineIt(String dose, String frequency, String unit) {
            assertThat(RxUtil.wholeDurationUnits("7.5", Float.parseFloat(dose), frequency, unit)).isNull();
        }

        /** Without a number in the typed quantity there is nothing to divide; no unit is invented. */
        @ParameterizedTest(name = "typed quantity \"{0}\"")
        @ValueSource(strings = {"as directed", "one bottle"})
        @DisplayName("should derive no duration from a quantity that states no number")
        void shouldDeriveNoDuration_whenTypedQuantityHasNoNumber(String typed) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid");
            rx.setQuantity(typed);

            assertThat(RxUtil.findDuration(rx)).isNull();
            assertThat(rx.getUnitName()).isNull();
        }

        /** A quantity typed with its own unit leaves the duration incalculable; the unit is split off cleanly. */
        @Test
        @DisplayName("should separate the plain amount and unit when a decimal quantity is typed with a unit")
        void shouldKeepOnlyTheUnit_whenDecimalQuantityIsTypedWithUnit() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 2.5 mL po bid");
            rx.setQuantity("2.5 mL");

            assertThat(RxUtil.findDuration(rx)).isNull();
            assertThat(rx.getQuantity()).isEqualTo("2.5");
            assertThat(rx.getUnitName()).isEqualTo("mL");
        }

        @ParameterizedTest(name = "ambiguous quantity \"{0}\"")
        @ValueSource(strings = {"1/2", "1 to 2 bottles", "1 tab to 2 tabs"})
        @DisplayName("should derive no duration or invented unit for bare fractional or range quantities")
        void shouldLeaveAmbiguousQuantityUnmodified_whenDerivingDuration(String typed) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid");
            rx.setQuantity(typed);

            assertThat(RxUtil.findDuration(rx)).isNull();
            assertThat(rx.getQuantity()).isEqualTo(typed);
            assertThat(rx.getUnitName()).isNull();
        }

        @Test
        @DisplayName("should split fractional dispense quantity and unit when deriving duration")
        void shouldSplitFractionAndUnit_whenDerivingDuration() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid");
            rx.setQuantity("1/2 bottle");

            assertThat(RxUtil.findDuration(rx)).isNull();
            assertThat(rx.getQuantity()).isEqualTo("1/2");
            assertThat(rx.getUnitName()).isEqualTo("bottle");
        }

        @ParameterizedTest(name = "unitless quantity \"{0}\" -> \"{1}\" (duration {2})")
        @CsvSource({"30.0, 30, 15", ".5, 0.5, 0"})
        @DisplayName("should normalize unitless decimal quantity on the staged card when deriving duration")
        void shouldNormalizeUnitlessQuantity_whenDerivingDuration(String typed, String expectedQuantity, String expectedDuration) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid");
            rx.setQuantity(typed);

            assertThat(RxUtil.findDuration(rx)).isEqualTo(expectedDuration);
            assertThat(rx.getQuantity()).isEqualTo(expectedQuantity);
            assertThat(rx.getUnitName()).isNull();
        }

        @ParameterizedTest(name = "applyQuantityText(\"{0}\") -> quantity=\"{1}\", unitName={2}")
        @CsvSource(nullValues = "NULL", value = {
                "'', 0, NULL",
                "'  ', 0, NULL",
                "30.0, 30, NULL",
                ".5, 0.5, NULL",
                "2.5 mL, 2.5, mL",
                "1 bottle (120 mL), 1, bottle (120 mL)",
                "1/2 bottle, 1/2, bottle",
                "1/2, 1/2, NULL",
                "1/2/3, 1/2/3, NULL",
                "1/2.5 bottle, 1/2.5 bottle, NULL",
                "1.5/2 mL, 1.5/2 mL, NULL",
                "1/ bottle, 1/ bottle, NULL",
                "one bottle, one bottle, NULL",
                "1 tab to 2 tabs, 1 tab to 2 tabs, NULL"
        })
        @DisplayName("should split clean dispense units and preserve ambiguous quantities unsplit")
        void shouldApplyQuantityTextSafely_forCleanAndAmbiguousValues(String input, String expectedQuantity, String expectedUnit) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid");
            rx.setUnitName("oldUnit");

            RxUtil.applyQuantityText(rx, input);

            assertThat(rx.getQuantity()).isEqualTo(expectedQuantity);
            assertThat(rx.getUnitName()).isEqualTo(expectedUnit);
        }

        @Test
        @DisplayName("should strip duplicate embedded unit while keeping distinct stored unitName")
        void shouldNormalizeCarriedQuantity_withoutDroppingDistinctUnit() {
            RxPrescriptionData.Prescription sameUnit = prescriptionWithSpecial("Take 5 mL po bid");
            RxUtil.normalizeCarriedQuantity(sameUnit, "100.0 mL", "mL");
            assertThat(sameUnit.getQuantity()).isEqualTo("100");
            assertThat(sameUnit.getUnitName()).isEqualTo("mL");

            RxPrescriptionData.Prescription distinctUnit = prescriptionWithSpecial("Take 5 mL po bid");
            RxUtil.normalizeCarriedQuantity(distinctUnit, "100 mL", "bottle");
            assertThat(distinctUnit.getQuantity()).isEqualTo("100 mL");
            assertThat(distinctUnit.getUnitName()).isEqualTo("bottle");
        }

        /** Periodic frequencies divide by their exact interval, so three doses every three months last nine months. */
        @ParameterizedTest(name = "{0} with quantity {1} lasts {2} {3}")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab po q3month | 1 | 3 | M",
            "Take 1 tab po q3month | 2 | 6 | M",
            "Take 1 tab po monthly | 3 | 3 | M",
            "Take 1 tab po weekly | 4 | 4 | W",
            "Take 1 tab po q2week | 2 | 4 | W"
        })
        @DisplayName("should derive whole periods for weekly and monthly frequencies")
        void shouldDeriveWholePeriods_forPeriodicFrequencies(String instructions, String quantity, String duration,
                String durationUnit) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setQuantity(quantity);

            String derived = RxUtil.findDuration(rx);

            assertThat(rx.getDurationUnit()).isEqualTo(durationUnit);
            assertThat(derived).isEqualTo(duration);
        }
    }

    @Nested
    @DisplayName("duration phrases")
    class DurationPhrases {

        /**
         * The duration scan reads every unit word with a pattern that starts at a run of spaces. A
         * pattern that could also start inside the run backtracked over the rest of it at every
         * position, so 60,000 spaces typed into the directions held the request for half a minute
         * (CodeQL "polynomial regular expression used on uncontrolled data"). The run is now collapsed
         * to one space before any scan ({@code SigText}), so this test exercises the normal form; the
         * scan tests are the families repeated up to the length bound in
         * {@code RxUtilComprehensiveParserUnitTest}.
         */
        @Test
        @DisplayName("should parse directions holding a long run of spaces in linear time")
        void shouldParseQuickly_whenDirectionsHoldLongRunOfSpaces() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po tid" + " ".repeat(60_000) + "x 2 days");

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> RxUtil.instrucParser(rx));

            assertThat(rx.getDuration()).isEqualTo("2");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo("6");
        }

        /**
         * "days" first appears in "alternate days"; the number belongs to the later "10 days". The
         * parser used to cut the text between the two matches and threw when the number came after
         * the first unit, which the AJAX path swallowed.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "Take 1 tab po on alternate days x 10 days with food",
            "Take 1 tab po on alternate days x 10 days ",
            "Take 1 tab po on alternate days x 10 days"
        })
        @DisplayName("should pair the duration number with its own unit when another day word comes first")
        void shouldReadDuration_whenAnotherDayWordPrecedesIt(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);

            assertThatCode(() -> RxUtil.instrucParser(rx)).doesNotThrowAnyException();
            assertThat(rx.getDuration()).isEqualTo("10");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
        }

        /**
         * The shorthand n/7, n/52 and n/12 states a duration in days, weeks or months. A duration
         * written with a unit wins when both appear.
         */
        @ParameterizedTest(name = "{0} lasts {1} {2} and dispenses {3}")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab PO BID x 5/7 | 5 | D | 10",
            "1 tab po bid 5/7 | 5 | D | 10",
            "Take 1 tab PO daily x 2/52 | 2 | W | 14",
            "Take 1 tab PO daily for 3/12 | 3 | M | 90",
            "Take 1 tab x 3/7 BID x 3 days | 3 | D | 6"
        })
        @DisplayName("should read n/7, n/52 and n/12 as a duration in days, weeks or months")
        void shouldReadShorthandDuration_whenWrittenOverSevenFiftyTwoOrTwelve(String instructions, String duration,
                String durationUnit, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getDurationUnit()).isEqualTo(durationUnit);
            assertThat(rx.getTakeMax()).isEqualTo(1f);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        /**
         * "w/" (with) and "d/c" (discontinue) are abbreviations, not a week or a day: the unit of a
         * duration derived from the quantity still follows the frequency.
         */
        @ParameterizedTest(name = "{0} with quantity {1} lasts {2} {3}")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab PO BID w/ food | 14 | 7 | D",
            "Take 1 tab PO weekly and d/c if rash | 4 | 4 | W"
        })
        @DisplayName("should not read a slashed abbreviation as a duration unit")
        void shouldKeepFrequencyUnit_whenAbbreviationHasSlash(String instructions, String quantity,
                String duration, String durationUnit) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            rx.setQuantity(quantity);

            String derived = RxUtil.findDuration(rx);

            assertThat(rx.getDurationUnit()).isEqualTo(durationUnit);
            assertThat(derived).isEqualTo(duration);
        }

        /** A date after the frequency ("until 11/12", "starting 3/12") is not the n/7, n/52 or n/12 shorthand. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "Take 1 tab po daily until 11/12",
            "Take 1 tab po bid starting 3/12",
            "Take 1 tab po bid starting 3-15",
            "Take 1 tab po bid until 10/12",
            "Take 1 tab po bid from 5/7"
        })
        @DisplayName("should not read a date after the frequency as a shorthand duration")
        void shouldNotReadDate_asShorthandDuration(String instructions) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getDuration()).isEqualTo("0");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        @Test
        @DisplayName("M-F is ten tablets a week, so twenty tablets last two weeks and not ten days")
        void shouldDeriveWholeWeeks_whenMondayToFridayIsWritten() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid M-F");
            rx.setQuantity("20");

            String derived = RxUtil.findDuration(rx);

            assertThat(rx.getFrequencyCode()).isEqualTo("bid 5 days weekly");
            assertThat(rx.getDurationUnit()).isEqualTo("W");
            assertThat(derived).isEqualTo("2");
        }
    }

    @Nested
    @DisplayName("frequency phrases")
    class FrequencyPhrases {

        @ParameterizedTest(name = "{0}")
        @DisplayName("should never lend the schedule of a check to the medication beside it")
        @CsvSource(delimiter = '|', textBlock = """
                Take 1 tablet once only. INR 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Have INR checked 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only INR is checked 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. INR to be checked 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Repeat INR OD for 3 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Repeat INR: 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Home BP readings twice daily for 7 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. BP at home twice daily for 7 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. BP should be checked twice daily for 7 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. INR to be repeated 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. INR drawn twice weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. INR is to be checked twice weekly for 2 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Have your blood pressure taken twice daily for 1 week | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Repeat INR in clinic twice weekly for 4 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Repeat INR at the lab twice weekly for 4 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. INR 2.0 - 3.0 twice weekly for 2 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. INR and CBC twice weekly for 2 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. BP sitting and standing twice daily for 7 days | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. BP (sitting) twice daily for 7 days | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Repeat INR (twice weekly for 4 weeks) | '' | 0 | '' | 1 | 0
                Take 1 tablet once only and INR 2.0-3.0 twice weekly for 4 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only if needed and INR 2.0-3.0 twice weekly for 4 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Blood work every morning twice weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Go for blood work twice weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only, go for blood work twice weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Go for BP twice daily for 7 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Use test strips for fasting blood glucose monitoring daily for 7 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Use test strips for glucose daily for 7 days. | '' | 0 | '' | 1 | 0
                Take 1 tablet now, BP twice daily for 7 days | '' | 0 | '' | 1 | 0
                Take 1 tablet now. BP:  5 times daily for 7 days | '' | 0 | '' | 1 | 0
                Take 1 tablet tonight. INR, 3 times weekly for 4 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet once only. Blood pressure OD for 3 days | '' | 0 | '' | 1 | 0
                Take 1 tablet once. INR is checked 3 times weekly for 2 weeks. | '' | 0 | '' | 1 | 0
                Take 1 tablet every morning for 7 days. BP x 5 times daily. | QAM | 7 | D | 7 | 1
                Take 1 tablet once only INR 3 times weekly for 2 weeks | '' | 0 | '' | 1 | 0
                Take 1 tablet now for BP monitoring twice daily for 1 week | '' | 0 | '' | 1 | 0
                Take 1 tablet as needed with glucose checks 4 times daily for 2 weeks | '' | 0 | '' | 0 | 1
                Take 1 tablet every morning for 7 days. BP 5 times daily. | QAM | 7 | D | 7 | 1
                """)
        void shouldExcludeMonitoringSchedule_whenMedicationHasNoRecognizedFrequency(String directions,
                String frequency, String duration, String unit, String quantity, int sites) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getDurationUnit()).isEqualTo(unit);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
            assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(sites);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "Check BP twice daily. Take 1 tablet.",
            "Monitor glucose twice daily. Take 1 tablet for 7 days",
            "Check BP, 3 times daily. Take 1 tablet for 7 days",
            "Monitor BP weekly; 1 tablet for 7 days"
        })
        @DisplayName("should save no frequency when only the check before the dose has one")
        void shouldSaveNoFrequency_whenOnlyACheckBeforeTheDoseHasOne(String directions) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.wholeDurationUnits("14", rx, "D")).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"0 times weekly", "100 times daily", "1.5 times weekly"})
        void shouldRejectInvalidDoseCountsInBothDirections(String rate) {
            var rx = prescriptionWithSpecial("Take 1 tablet " + rate + " for 4 weeks");
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.wholeDurationUnits("28", 1f, rate, "D")).isNull();
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "Dispense 7 tablets for 7 days      | 7",
            "Take 1 tablet. BP checks in 7 days | 0"
        })
        void shouldLeaveTheFrequencyUnset_whenOnlyASupplyOrCheckIsScheduled(String text, String quantity) {
            var rx = prescriptionWithSpecial(text);
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo(quantity);
            assertThat(rx.getSpecial()).isEqualTo(text);
        }

        @ParameterizedTest
        @CsvSource({"daily,1", "BID,2", "TID,3", "QID,4"})
        void shouldReconcileTheRoundedCourseAcrossSupplyAndMonitoringNotes(String rate, int perDay) {
            for (int days : new int[] {1, 3, 7, 14}) {
                int count = (days * perDay + 1) / 2;
                String dose = "Take 1/2 tablet " + rate;
                for (String pattern : new String[] {
                        dose + " (check BP (sitting) before each dose) (dispense %d tabs for " + days + " days)",
                        "Monitor glucose twice weekly. " + dose + " for " + days + " days. Dispense %d tablets.",
                        dose + " for " + days + " days (dispense %d tablets). INR twice weekly"
                }) {
                    for (int written : new int[] {count - 1, count, count + 1}) {
                        String directions = pattern.formatted(written);
                        var rx = prescriptionWithSpecial(directions);
                        RxUtil.instrucParser(rx);
                        assertThat(rx.getSpecial()).isEqualTo(directions);
                        assertThat(rx.getDuration()).as(directions).isEqualTo(Integer.toString(days));
                        assertThat(rx.getQuantity()).as(directions).isEqualTo(written == count ? Integer.toString(count) : "0");
                        assertThat(rx.getPolicyViolations().isEmpty()).as(directions).isEqualTo(written == count);
                    }
                }
            }
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "Take 1 tablet daily for 7 days (check BP, then take 2 tablets daily for 7 days) | 14 | 21",
            "Take 1 tablet daily for 7 days (check BP (sitting), then take 2 tablets BID x 3 days) | 10 | 19",
            "Take 1 tablet daily x 2 days (monitor glucose, followed by 1 tablet BID x 3 days) | 5 | 8",
            "Take 1 tablet BID for 7 days (check BP, then 2 BID x 7 days) | 14 | 42",
            "Take 1 tablet daily x 2 days (check BP, then 2 tablets BID x 3 days) then stop | 5 | 14",
            "Take 1/2 tablet daily x 1 day (check BP, then take 1/2 tablet daily x 1 day) | 2 | 1"
        })
        void shouldIncludeEveryDosingStepInsideAMonitoringNote(String directions, String days, String quantity) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getDuration()).isEqualTo(days);
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo(quantity);
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "Take 1 tablet daily for 7 days if BP 140-160, twice daily if BP above 160",
            "Take 1 tablet daily for 7 days if pulse >60 and BP 100-110 twice daily if higher",
            "Take 1 tablet daily for 7 days. If your BP readings remain high, increase to BID after 3 days.",
            "Take 1 tablet daily for 7 days. INR is checked weekly. Increase to BID after 3 days.",
            "Take 1 tablet daily for 7 days. BP permitting, increase to twice daily after 3 days.",
            "Take 1 tablet daily for 7 days if BP 140–160, BID if higher",
            "Take 1 tablet daily for 7 days when INR 2.0-3.0, twice daily otherwise",
            "Take 1 tablet daily for 7 days (BP >160 take 2 tablets BID instead)",
            "Take 1 tablet daily for 7 days (check BP and take 2 tablets if high)",
            "Take 1 tablet BID x 7 days. BP daily. Take 1 extra tablet QHS x 7 days.",
            "Take 1 tablet BID x 7 days. Monitor BP weekly, 2 tablets daily if high.",
            "Take 1 tablet daily x 7 days (check BP, then take 2 tablets daily)",
            "Take 1 tablet daily x 7 days (BP >160 then take 2 tablets daily x 7 days)",
            "Take 1 tablet daily x 7 days (if BP high then take 2 tablets daily x 7 days)",
            "Take 1 tablet daily x 7 days (check BP, then 2 tablets daily x 7 days if BP high)",
            "Take 1 tablet daily x 7 days (BP >160, twice daily instead)",
            "Take 1 tablet daily x 7 days (BP >160, twice daily)",
            "Take 1 tablet daily x 7 days (BP >160, BID)",
            "Take 1 tablet daily x 7 days (BP below 100: 1/2 tablet daily)",
            "Take 1 tablet daily x 7 days if BP 140-160, 2 daily if BP above 160",
            "Take 1 tablet daily x 7 days (check BP, then take 2 tablets daily x 7 days if high)",
            "Take 1 tablet daily x 7 days if BP 140-160 twice daily if higher",
            "Take 1 tablet daily if BP 140-160. Take 2 tablets if BP above 160. For 7 days.",
            "Take 1 tablet daily x 7 days (check BP and take 2 tablets if high then stop)",
            "Take 1 tablet daily x 7 days (check BP, take 1 extra tablet, then take 2 tablets daily for 7 days)",
            "Take 1 tablet BID x 7 days. BP daily. Take an extra tablet QHS x 7 days."
        })
        void shouldNotSuggestTheFirstDoseAloneForMixedInstructions(String directions) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "Take 1 tablet BID (dispense 7 tablets for 7 days)",
            "Take 1 tablet BID for 7 days (dispense 7 tablets)",
            "Take 1 tablet BID for 7 days. Dispense 7 tablets.",
            "Take 1 tablet BID for 7 days. Dispense 7 tablets, no repeats.",
            "Take 1 tablet BID for 7 days. Dispense 7 tabs, 1 refill.",
            "Take 1 tablet BID, dispense 15 tabs for 7 days",
            "Take 1 cap BID and dispense 13 capsules for 1 week",
            "Take 1 capsule BID to be dispensed 1 cap for 1 week",
            "Take 1/2 tablet daily (dispense 3 tablets for 7 days)",
            "Take 1 tablet daily x 2 days then 1 tablet BID x 3 days (dispense 6 tablets for 5 days)"
        })
        void shouldFlagDispensingCountsThatDisagreeWithTheFullCourse(String directions) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
            assertThat(rx.getPolicyViolations()).anyMatch(message -> message.contains("dispensing quantity"));
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab TWICE\tdaily x 1.5days | BID | 3",
            "Take 1 tab twice a week for 4 weeks | twice weekly | 8",
            "Take 1 tablet thrice weekly for 4 weeks | 3 times weekly | 12",
            "Take 1 tablet thrice daily for 7 days | TID | 21",
            "Take 1 tablet PO OD x 7 days. BP checks in 2 days. | OD | 7",
            "Monitor glucose twice weekly; take 1 tablet BID for 7 days | BID | 14",
            "Monitor glucose twice weekly. Take half a tablet BID for 7 days | BID | 7",
            "Monitor BP daily. Inhale 2 puffs BID x 7 days | BID | 28",
            "Monitor BP weekly; 1 time daily if high. Take 1 tablet BID for 7 days | BID | 14",
            "Check BP, 3 times daily. Take 1 tablet BID for 7 days | BID | 14",
            "Check BP, 4 times daily. 1 tablet BID for 7 days | BID | 14",
            "Take 1 tablet bid twice daily for 7 days | bid | 14",
            "Take 1 tablet BID if BP 120-140 for 7 days | BID | 14",
            "Take 1 tablet daily if INR 2.0-3.0 for 7 days | OD | 7",
            "Take 1 tablet BID (check BP now then daily) x 7 days | BID | 14",
            "Take 1 tablet BID (check BP twice daily if BP high) x 7 days | BID | 14",
            "Take 1 tablet BID if BP above 160 for 7 days. INR twice weekly | BID | 14",
            "Take 1 tablet BID for 7 days. Dispense 7 tablets at a time. | BID | 14",
            "Take 1 tablet BID for 7 days. Dispense 7 tablets, every 3 days. | BID | 14",
            "Take 1 tablet BID (INR in 2 days then twice weekly) x 7 days | BID | 14",
            "Take 1/2 tablet daily (dispense 4 tablets for 7 days) | OD | 4",
            "Take 1 cap BID, dispense 14 caps for 7 days | BID | 14",
            "Take 1 tablet daily x 2 days then 1 tablet BID x 3 days (dispense 8 tablets for 5 days) | OD | 8",
            "Take 1 tablet daily x 2 days then 1 tablet BID x 3 days (dispense 8 tablets) | OD | 8",
            "Take 1 tablet BID x 7 days. Follow up in 2 weeks unless otherwise instructed. | BID | 14",
            "Check pressure twice weekly for 4 weeks, take 1 tablet BID for 7 days | BID | 14",
            "500 mg, dispense 21 tablets, take 1 tablet PO TID x 7 days | TID | 21",
            "Dispense twice weekly; take 1 tablet BID for 4 weeks | BID | 56",
            "Take 1 tablet BID x 7 days and check pressure twice weekly | BID | 14",
            "Take 1 tablet BID and dispense twice weekly for 4 weeks | BID | 56",
            "Take 1 tablet BID, dispense twice weekly for 4 weeks | BID | 56",
            "Take 1 tablet BID; dispense weekly for 4 weeks | BID | 56",
            "Take 1 tablet BID (dispense twice weekly for 4 weeks) | BID | 56",
            "Take 1 tablet BID (dispense 28 tablets for 2 weeks) | BID | 28",
            "Take 1 tablet BID and dispense 28 tablets for 2 weeks | BID | 28",
            "Take 1 tablet twice weekly for 4 weeks | twice weekly | 8",
            "Take 1 tab twice daily for 3 days; monitor glucose 4 times daily | BID | 6",
            "Take 1 tab BID and check pressure twice weekly for 4 weeks | BID | 0",
            "Take 1 tablet QHS. BP checks 4 times daily for 7 days. | QHS | 0",
            "Take 1 tablet QHS. Take your blood pressure twice daily. | QHS | 0",
            "Take 1 tablet BID, for 7 days. BP checks 4 times daily | BID | 14",
            "Take 1 tablet if BP high BID for 7 days. INR twice weekly | BID | 14",
            "Take 1 tablet for BP daily x 7 days | OD | 7",
            "Take 1 tablet for high blood pressure twice daily for 7 days | BID | 14",
            "Take 1 tablet p.o. for high blood pressure twice daily for 7 days | BID | 14",
            "Take 1 tablet to control BP daily for 7 days | OD | 7",
            "Take 1 tablet for your high blood pressure daily for 7 days | OD | 7",
            "For high blood pressure daily | OD | 0",
            "Take 1 tablet for elevated BP twice daily for 7 days | BID | 14",
            "Take 1 tablet to control your blood pressure twice daily for 7 days | BID | 14",
            "Take 1 tablet for low BP OD for 7 days | OD | 7",
            "Take 1 tablet twice daily for 7 days. Check glucose daily. Do not skip meals. | BID | 14",
            "Take 1 tablet twice daily for 7 days. Check glucose daily. Skip meals if nauseous. | BID | 14",
            "Take 1 tablet daily for 7 days. Check glucose daily. Do not skip doses. | OD | 7",
            "Take 1 tablet daily for 7 days. Call if bleeding. PT and INR 2.0-3.0 twice weekly. | OD | 7",
            "Take 1 tablet BID x 7 days. Use test strips for fasting blood glucose monitoring daily for 7 days. | BID | 14",
            "Use 1 test strip to check fasting blood glucose daily for 30 days | OD | 30",
            "Take 1 tablet BID x 7 days for BP monitoring twice weekly | BID | 14",
            "Take 1 tablet BID x 7 days for BP twice weekly | BID | 14",
            "Take 1 tablet BID x 7 days and BP twice weekly | BID | 14",
            "Take 1 tablet BID x 7 days INR twice weekly | BID | 14",
            "Take 1 tablet BID x 7 days (INR twice weekly) | BID | 14",
            "Take 1 tablet QHS for 7 days BP checks 4 times daily | QHS | 7",
            "BP checks 4 times daily. Take 1 tablet QHS for 7 days | QHS | 7",
            "INR twice weekly. 1 tablet BID x 7 days | BID | 14",
            "INR twice weekly. 1 tablet BID x 1.5 weeks. Weigh yourself daily. | BID | 21",
            "Monitor glucose weekly, 2 hours after meals. 1 tablet BID x 7 days | BID | 14",
            "Take 1 tablet QHS for 7 days. Check BP 2 hours after dose twice daily | QHS | 7",
            "1 strip to measure INR twice weekly for 4 weeks | twice weekly | 8",
            "1 test strip to check glucose twice daily x 30 days. Monitor results weekly | BID | 60",
            "Monitor BP weekly; 1 strip to test glucose BID for 30 days | BID | 60",
            "1 drop OD, use twice daily x 7 days | BID | 14",
            "1 drop OD, twice daily x 7 days | BID | 14",
            "1 drop OD twice daily x 7 days | BID | 14",
            "Take 1 tablet OD x 7 days with BP monitoring twice weekly | OD | 7",
            "Take 1 tablet daily x 7 days with glucose checks 4 times daily | OD | 7",
            "Take 1 tablet weekly for 4 weeks with blood tests twice weekly | Q1Week | 4",
            "Take 1 tablet BID with glucose checks 4 times daily for 2 weeks | BID | 0",
            "Take 1 tablet QHS with BP monitoring twice weekly for 4 weeks | QHS | 0",
            "Take 1 tablet BID to be dispensed twice weekly for 4 weeks | BID | 56",
            "Take 1 tablet BID x 7 days with BP monitoring twice weekly. Maximum 1 tablet daily | BID | 0",
            "Take 1 tablet BID for 7 days then 1 tablet QHS for 7 days with BP monitoring twice weekly | BID | 21",
            "Take 1 tab BID x1.5w | BID | 21",
            "Take 1 tab 3x day x 2 days | TID | 6",
            "Take 1 tab 4x day for .5 weeks | QID | 14",
            "Take 1 tab BID for .5 days | BID | 1",
            "Take 1 tab five times a day x 2 days | 5 times daily | 10",
            "Take 1 tab 2x weekly x 14 days | twice weekly | 4",
            "Take 1 tablet PO 3 times a week for 4 weeks | 3 times weekly | 12",
            "Take 1/3 tab three times weekly x 7 days | 3 times weekly | 1",
            "Take 1 tab 2 times per month x 3 months | 2 times monthly | 6",
            "Take 2 weekly x 4 weeks | Q1Week | 8",
            "Take 1 tab Q2Week x 4 weeks | Q2Week | 2",
            "Take 1 tab BID x 1.2.5 days | BID | 0"
        })
        void shouldReadCountedPeriodsAndDecimalCourses(String directions, String frequency, String amount) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getQuantity()).isEqualTo(amount);
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "Take 1 tablet BID x 7 days with BP monitoring twice weekly",
            "Take 1 tablet BID x 7 days with glucose checks 4 times daily",
            "Take 1 tablet BID x 7 days with INR testing twice weekly",
            "Take 1 tablet BID for 7 days to be dispensed twice weekly",
            "Take 1 tablet BID x 7 days - blood work twice weekly",
            "Take 1 tablet BID x 7 days - take your temperature three times daily",
            "Take 1 tablet BID x 7 days (check pressure twice weekly)",
            "Take 1 tablet BID (check BP before each dose) x 7 days",
            "Take 1 tablet (check BP first) BID for 7 days",
            "Take 1 tablet BID (check BP (sitting) before each dose) x 7 days",
            "Take 1 tablet BID for 7 days. INR 2.0-3.0 twice weekly",
            "Take 1 tablet BID for 7 days and INR 2.0-3.0 twice weekly",
            "Take 1 tablet BID for 7 days. Weigh at 2pm three times daily",
            "Take 1 tablet BID for 7 days. Blood work in 2 days then twice weekly",
            "Take 1 tablet BID for 7 days. Record symptoms twice weekly",
            "Take 1 tablet BID for 7 days. Repeat labs 2 hours later twice weekly",
            "Take 1 tablet BID x 7 days (dispense in blister packs twice weekly)",
            "Take 1 tablet BID for 7 days. SpO2 three times daily",
            "SpO2 twice weekly. Take 1 tablet BID for 7 days",
            "Monitor BP daily.\r\n\r\n Take 1 tablet BID for 7 days",
            "Take 1 tablet BID for 7 days. O2 sats twice weekly",
            "Take 1 tablet BID for 7 days. BP checks 2 hours after dose twice weekly",
            "Take 1 tablet BID for 7 days. INR in 2 days then twice weekly",
            "Take 1 tablet BID x 7 days. BP in 3 days and twice weekly thereafter",
            "Take 1 tablet BID x 7 days blood glucose twice weekly",
            "Take 1 tablet BID x 7 days. BP\ntwice weekly for 4 weeks",
            "Take 1 tablet BID x 7 days. BP:\r\ntwice weekly for 4 weeks",
            "Take 1 tablet BID x 7 days. INR 2.0-3.0\ntwice weekly for 4 weeks",
            "Take 1 tablet BID x 7 days SpO2 three times daily"
        })
        void shouldKeepTheSevenDayCourse_whenOtherInstructionsHaveTheirOwnSchedule(String directions) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo("BID");
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo("14");
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "1 test strip, check glucose BID x 7 days",
            "1 strip for glucose BID x 7 days. BP twice weekly",
            "1 test strip, check glucose twice daily x 7 days",
            "1 strip - check glucose BID x 7 days",
            "1 lancet to test blood glucose BID x 7 days",
            "Use 1 lancet to check blood glucose twice daily x 7 days",
            "Use 1 lancet to test capillary blood glucose twice daily for 7 days",
            "Use 1 test strip to check your blood glucose twice daily x 7 days",
            "Use 1 test strip to check your fasting blood glucose BID x 7 days. BP twice weekly",
            "Use one strip to test urine glucose twice daily x 7 days",
            "Use one strip to test fasting capillary blood glucose twice daily x 7 days. BP twice weekly",
            "Use 1 strip to test blood sugar twice daily x 7 days",
            "Use 1 test strip for glucose monitoring twice daily x 7 days",
            "Use 1 test strip for fasting blood glucose monitoring twice daily x 7 days",
            "1 test strip, check glucose BID x 7 days. INR twice weekly",
            "1 test strip to check glucose BID x 7 days. Monitor results weekly"
        })
        void shouldKeepTheTestingSchedule_whenItDescribesHowToUseTheSupply(String directions) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo("BID");
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertDoseAndQuantity(rx, 1f, 1f, "14");
        }

        @ParameterizedTest
        @CsvSource({"3x day,TID", "4x day,QID", "2x week,twice weekly", "5 times daily,5 times daily"})
        void shouldLeaveCourseUnspecified_whenOnlyAFrequencyIsWritten(String schedule, String code) {
            var rx = prescriptionWithSpecial("Take 1 tablet " + schedule);
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEqualTo(code);
            assertThat(rx.isDurationSpecifiedByUser()).isFalse();
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        @Test
        void shouldKeepExplicitDecimalCourse_whenDispenseIsTimeBased() {
            var rx = stagedDispense("30 days");
            rx.setDuration("1.5");
            rx.setDurationUnit("W");
            rx.setDurationSpecifiedByUser(true);
            assertThat(RxUtil.applyMitteDuration(rx)).isTrue();
            assertThat(rx.getDuration()).isEqualTo("1.5");
            assertThat(rx.getDurationUnit()).isEqualTo("W");
        }

        @Test
        void shouldUseTheSameRate_whenCalculatingDurationFromQuantity() {
            var rx = prescriptionWithSpecial("Take 1 tablet twice weekly");
            rx.setQuantity("8");
            assertThat(RxUtil.findDuration(rx)).isEqualTo("4");
            assertThat(rx.getDurationUnit()).isEqualTo("W");
            assertThat(RxUtil.wholeDurationUnits("8", 1f, rx.getFrequencyCode(), "D")).isEqualTo("28");
            assertThat(RxUtil.findNPerDay(rx.getFrequencyCode())).isEqualTo(2d / 7d);
            assertThat(RxUtil.wholeDurationUnits("8", 1f, "2 times weekly", "D")).isEqualTo("28");
        }

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab 3 times daily x 7 days | TID | 21",
            "Take 1 tab 2x daily x 7 days | BID | 14",
            "Take 1 tab 2 x daily x 7 days | BID | 14",
            "Take 1 tab 3x/day x 7 days | TID | 21",
            "Take 1 tab three times a day x 7 days | TID | 21",
            "Take 1 tab 4 times per day x 7 days | QID | 28",
            "Take 1 tab once a day x 7 days | OD | 7",
            "Take 1 tab twice a day x 7 days | BID | 14",
            "Take 1 tab 3 times daily | TID | 0"
        })
        @DisplayName("should read 'N times daily' and 'Nx daily' as the matching frequency code")
        void shouldReadTimesDailyPhrases_asFrequencyCodes(String instructions, String frequency, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase(frequency);
            assertThat(rx.getTakeMin()).isEqualTo(1f);
            assertThat(rx.getTakeMax()).isEqualTo(1f);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }
    }

    @Nested
    @DisplayName("method words")
    class MethodWords {

        @Test
        @DisplayName("should not read a trailing 'take with food' as the method or lose the leading dose")
        void shouldKeepLeadingDose_whenTakeAppearsOnlyInTrailingAdvice() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("1 tab po bid x 7 days, take with food");
            RxUtil.instrucParser(rx);

            assertThat(rx.getMethod()).isEmpty();
            assertThat(rx.getTakeMin()).isEqualTo(1f);
            assertThat(rx.getTakeMax()).isEqualTo(1f);
            assertThat(rx.getQuantity()).isEqualTo("14");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "1 tablet BID x 7 days. Monitor blood pressure twice weekly. Take with food. | 1 | 14",
            "Monitor glucose twice weekly. 1 BID x 7 days | 1 | 14",
            "Monitor glucose twice weekly. 1 BID x 7 days. Take with food. | 1 | 14",
            "1 BID x 7 days. Dispense twice weekly. Take with food. | 1 | 14",
            "1 BID, dispense twice weekly for 7 days. Take with food. | 1 | 14",
            "Monitor glucose twice weekly; 1 BID x 7 days and check pressure daily | 1 | 14",
            "Dispense twice weekly; 1 tablet BID x 7 days | 1 | 14",
            "Monitor glucose 2 times weekly for 4 weeks, 1.5 tablets twice daily x 7 days | 1.5 | 21",
            "Check pressure weekly and 1/2 tablet BID x 7 days | 0.5 | 7"
        })
        void shouldPreserveShorthandDose_whenOtherInstructionsHaveTheirOwnSchedule(
                String directions, float dose, String quantity) {
            var rx = prescriptionWithSpecial(directions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getSpecial()).isEqualTo(directions);
            assertThat(rx.getMethod()).isEmpty();
            assertThat(rx.getTakeMin()).isEqualTo(dose);
            assertThat(rx.getTakeMax()).isEqualTo(dose);
            assertThat(rx.getFrequencyCode()).isEqualTo("BID");
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        @Test
        @DisplayName("should still read a leading Take as the method")
        void shouldReadLeadingTake_asMethod() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab po bid x 7 days, take with food");
            RxUtil.instrucParser(rx);

            assertThat(rx.getMethod()).isEqualTo("Take");
            assertThat(rx.getTakeMin()).isEqualTo(1f);
            assertThat(rx.getQuantity()).isEqualTo("14");
        }

        /**
         * A method word written before the frequency opens the dose even when a drug name, a
         * strength or a few words come first; only a method word after the frequency, once a dose
         * has been written ("..., take with food"), is advice. "intake" and "mistake" never count.
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "Amoxicillin 250 mg/5 mL: take 7.5 mL po tid x 10 days | take | 7.5 | 7.5 | 225",
            "Amoxicillin 250 mg/5 mL take 7.5 mL po tid x 10 days | take | 7.5 | 7.5 | 225",
            "Cephalexin 500 mg: take 1 cap po qid x 7 days | take | 1 | 1 | 28",
            "Prednisone 5 mg: take 8 tabs po daily x 5 days | take | 8 | 8 | 40",
            "Please take 1 tab po bid x 7 days | take | 1 | 1 | 14",
            "Patient to take 2 tabs po daily x 10 days | take | 2 | 2 | 20",
            "Mometasone: apply 2 g to affected area daily x 14 days | apply | 2 | 2 | 28",
            "Hydrocortisone cream - apply 1 application bid x 7 days | apply | 1 | 1 | 14",
            "Take1 tab po bid x 7 days | Take | 1 | 1 | 14",
            "One tab po bid x 7 days, take with food | '' | 1 | 1 | 14",
            "1 tab po bid x 7 days. Take with food. | '' | 1 | 1 | 14",
            "1 tab po daily with fluid intake x 7 days | '' | 1 | 1 | 7"
        })
        @DisplayName("should read a method word written before the frequency, after a drug name or strength")
        void shouldReadMethodWord_whenWrittenBeforeFrequency(String instructions, String method, float minimum,
                float maximum, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getMethod()).isEqualTo(method);
            assertDoseAndQuantity(rx, minimum, maximum, quantity);
        }

        /**
         * The count of a written daily frequency belongs to the frequency: "3 times daily take 1 tab"
         * is one tablet three times a day, not three tablets (read as the dose, the count was also
         * multiplied by the frequency it names: 3 / 63).
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "3 times daily take 1 tab x 7 days | 1 | 1 | 21",
            "3 times daily: take 1 tab x 7 days | 1 | 1 | 21",
            "2x daily take 2 tabs x 7 days | 2 | 2 | 28",
            "4 times a day take 2 puffs x 7 days | 2 | 2 | 56",
            "3 times daily take 1/2 tab x 7 days | 0.5 | 0.5 | 11",
            "1 tab 3 times daily x 7 days | 1 | 1 | 21"
        })
        @DisplayName("should read the dose apart from the count of a written daily frequency")
        void shouldReadDoseApartFromDailyCount_whenFrequencyIsWrittenOut(String instructions, float minimum,
                float maximum, String quantity) {
            assertParsedDose(instructions, minimum, maximum, quantity);
        }

        /**
         * Where the count stands in the place of the dose, no dose is written: nothing is calculated,
         * as for "tid x 7 days" and "tid 1 tab", and the number after the count (a duration, an
         * interval) is not read in its place.
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "Take 3 times daily x 7 days",
            "Take three times daily x 7 days",
            "apply 3 times daily x 7 days",
            "3 times daily x 7 days",
            "3 times daily x 7 days, take with food",
            "2 x daily x 7 days",
            "Take once daily 7 days",
            "Take twice a day 14 days",
            "3 times daily 10 days",
            "twice a day 30 minutes before meals"
        })
        @DisplayName("should read no dose when the count of a written daily frequency stands where the dose would be")
        void shouldReadNoDose_whenDailyCountStandsInPlaceOfDose(String instructions) {
            assertParsedDose(instructions, 0f, 0f, "0");
        }

        /**
         * A shorthand duration written straight after a daily count ("3 times daily 2/52", two weeks)
         * is the duration, and neither it nor the count is the dose: nothing is calculated, as for
         * "tid 2/52".
         */
        @ParameterizedTest(name = "{0} lasts {1} {2}")
        @CsvSource(delimiter = '|', value = {
            "3 times daily 2/52 | 2 | W",
            "4x daily 2/52 | 2 | W",
            "3 times daily 5/7 | 5 | D",
            "twice a day 1/12 | 1 | M"
        })
        @DisplayName("should read a shorthand duration after a written daily count as the duration, not the dose")
        void shouldReadShorthandAsDuration_whenWrittenAfterDailyCount(String instructions, String duration,
                String durationUnit) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getDurationUnit()).isEqualTo(durationUnit);
            assertDoseAndQuantity(rx, 0f, 0f, "0");
        }

        @Test
        @DisplayName("should read a method word after a leading frequency when no dose comes before it")
        void shouldReadMethodWord_whenFrequencyIsWrittenFirst() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Twice daily take 1 tab po x 7 days");
            RxUtil.instrucParser(rx);

            assertThat(rx.getMethod()).isEqualTo("take");
            assertThat(rx.getTakeMin()).isEqualTo(1f);
            assertThat(rx.getTakeMax()).isEqualTo(1f);
        }
    }

    @Nested
    @DisplayName("tapers")
    class Tapers {

        /**
         * Segments joined by "then" each carry their own dose, frequency and duration; the course
         * dispenses their sum and lasts their total days, while the card shows the first segment's
         * dose and frequency. A later segment that names no method or route is read with the first
         * segment's ("Apply 2 g bid x 2 weeks then 2 g daily x 2 weeks" stays grams of cream).
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "Take 2 tabs daily x 1.5 days then 1 tab daily x 1.5 days | 2 | 2 | OD | 3 | 5",
            "Take 3 tabs po daily x 3 days, then 2 tabs daily x 3 days, then 1 tab daily x 3 days | 3 | 3 | OD | 9 | 18",
            "Take 2 tabs BID x 5 days then 1 tab BID x 5 days | 2 | 2 | BID | 10 | 30",
            "Take 1 tab daily x 1 week then 1/2 tab daily x 1 week | 1 | 1 | OD | 14 | 11",
            "Take 1 tab daily x 5 days then stop | 1 | 1 | OD | 5 | 5",
            "Take 2 tabs po bid x 3 days then 1 tab po bid x 3 days then stop | 2 | 2 | BID | 6 | 18",
            "Take 2 tabs po bid x 3 days, then 1 tab po bid x 3 days, then discontinue. | 2 | 2 | BID | 6 | 18",
            "Take 1 1/2 tabs daily x 3 days then 1/2 tab daily x 3 days | 1.5 | 1.5 | OD | 6 | 6",
            "Take 1/2 tab daily x 3 days then 1/2 tab daily x 3 days | 0.5 | 0.5 | OD | 6 | 3",
            "Take 5/6 tab daily x 3 days then 5/6 tab daily x 3 days | 0.8333333 | 0.8333333 | OD | 6 | 5",
            "Apply 2 g bid x 2 weeks then 2 g daily x 2 weeks | 2 | 2 | BID | 28 | 84",
            "2 g TOP. bid x 7 days then 2 g daily x 7 days | 2 | 2 | BID | 14 | 42",
            "Take 2000 IU po daily x 7 days then 1000 IU daily x 7 days | 0 | 0 | OD | 14 | 0",
            "Take 2 tabs po bid x 3 days then 1 tab po bid prn x 7 days | 2 | 2 | BID | 10 | 26"
        })
        @DisplayName("should dispense the sum of the taper segments over their total duration")
        void shouldSumTaperSegments_whenJoinedByThen(String instructions, float takeMin, float takeMax,
                String frequency, String duration, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getTakeMin()).isEqualTo(takeMin);
            assertThat(rx.getTakeMax()).isEqualTo(takeMax);
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase(frequency);
            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getDurationUnit()).isEqualTo("D");
            assertThat(rx.getQuantity()).isEqualTo(quantity);
            assertThat(rx.getSpecial()).isEqualTo(instructions);
        }

        /**
         * A later segment that names its own route, as a route token or in words, is read as
         * written: an IV or subcutaneous IU amount after an oral course is not an oral strength, and
         * oral or vaginal wording keeps its own meaning (Codex on 820a60b2). The injected amount is
         * typed in IU with no method of its own, so the sequence keeps its 14 days and gets no
         * quantity; tablets and injected units were added together (147) before PR #7327. Two
         * different oral amounts cannot both be one tablet, so without a strength they get none.
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "Take 1000 IU po daily x 7 days then 20 IU IV daily x 7 days | 0",
            "Take 1000 IU po daily x 7 days then 20 IU intravenously daily x 7 days | 0",
            "Take 1000 IU po daily x 7 days then 20 IU subcut daily x 7 days | 0",
            "Take 2000 IU po daily x 7 days then 1000 IU orally daily x 7 days | 0",
            "Take 2000 IU po daily x 7 days then 1000 IU by mouth daily x 7 days | 0",
            "Apply 2 g topically bid x 7 days then 2 g vaginally daily x 7 days | 42"
        })
        @DisplayName("should read a later taper segment that names its own route as written")
        void shouldKeepSegmentRoute_whenLaterSegmentNamesItsOwn(String instructions, String quantity) {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(instructions);
            RxUtil.instrucParser(rx);

            assertThat(rx.getDuration()).isEqualTo("14");
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        /** With one dosing segment left after the end marker, the ordinary parse keeps its own unit. */
        @Test
        @DisplayName("should leave a single segment followed by 'then stop' to the ordinary parse")
        void shouldKeepOrdinaryParse_whenOnlyAnEndMarkerFollowsTheSegment() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial("Take 1 tab daily x 1 week then stop");

            RxUtil.instrucParser(rx);

            assertThat(rx.getDuration()).isEqualTo("1");
            assertThat(rx.getDurationUnit()).isEqualTo("W");
            assertThat(rx.getQuantity()).isEqualTo("7");
        }

        /**
         * Absurd segment durations must not wrap the course's day total into a negative duration: the days are
         * clamped to the integer range. Such a length is a mistake in typing, so it gives no quantity.
         */
        @Test
        @DisplayName("should clear implausible course duration when taper days exceed the maximum range")
        void shouldClampCourseDays_whenTaperDurationsOverflow() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(
                    "Take 2 tabs daily x 2000000000 days then 1 tab daily x 2000000000 days");

            RxUtil.instrucParser(rx);

            assertThat(rx.getDuration()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.IMPLAUSIBLE);
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        /** "prn" on any segment marks the course as needed, as the whole-text scan did before tapers were summed. */
        @Test
        @DisplayName("should keep prn when a later segment is as needed")
        void shouldKeepPrn_whenLaterSegmentIsAsNeeded() {
            RxPrescriptionData.Prescription rx = prescriptionWithSpecial(
                    "Take 2 tabs po bid x 3 days then 1 tab po bid prn x 7 days");

            RxUtil.instrucParser(rx);

            assertThat(rx.getPrn()).isTrue();
            assertThat(rx.getQuantity()).isEqualTo("26");
        }

        @Test
        @DisplayName("should treat legacy null unitName as absent in findDuration while excluding real units")
        void shouldTreatLegacyNullUnitAsAbsent_whenFindingDuration() {
            RxPrescriptionData.Prescription withNullUnit = prescriptionWithSpecial("Take 1 tab BID");
            withNullUnit.setQuantity("30");
            withNullUnit.setUnitName("null");

            assertThat(RxUtil.findDuration(withNullUnit)).isEqualTo("15");

            RxPrescriptionData.Prescription withRealUnit = prescriptionWithSpecial("Take 1 tab BID");
            withRealUnit.setQuantity("30");
            withRealUnit.setUnitName("mL");

            assertThat(RxUtil.findDuration(withRealUnit)).isNull();

            assertThat(RxUtil.wholeDurationUnits("9", 0.1f, "OD", "D")).isEqualTo("90");
            RxPrescriptionData.Prescription pointOneDaily = prescriptionWithSpecial("Take 0.1 mL PO OD");
            pointOneDaily.setQuantity("9");
            assertThat(RxUtil.findDuration(pointOneDaily)).isEqualTo("90");
        }
    }

    @Nested
    @DisplayName("discontinued medication matching (#6403)")
    class DiscontinuedMedicationMatching {

        @ParameterizedTest
        @ValueSource(strings = {"allergy", "cds:Aborted", "stopped for dizziness"})
        void shouldShowRecentDiscontinuation_whenHigherIdCourseExpiredAndSourceLacksDin(String reason) {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            var stopped = new io.github.carlos_emr.carlos.commn.model.Drug();
            stopped.setId(100);
            stopped.setBrandName("Synthetic brand");
            stopped.setDrugForm("Tablet");
            stopped.setDosage("5 mg");
            stopped.archive(reason, new java.util.Date());
            var expired = new io.github.carlos_emr.carlos.commn.model.Drug();
            expired.setId(200);
            expired.setRegionalIdentifier("01234567");
            expired.setEndDate(RxUtil.StringToDate("2020-01-01", "yyyy-MM-dd"));
            org.mockito.Mockito.when(dao.findByDemographicId(1001)).thenReturn(java.util.List.of(expired, stopped));
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);
            var rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
            rx.setRegionalIdentifier("01234567");
            rx.setBrandName("Synthetic brand");
            rx.setGenericName("Synthetic ingredient");
            rx.setDrugForm("TAB");
            rx.setDosage("5 mg");
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
            assertThat(rx.getLastArchReason()).isEqualTo(reason);
        }

        @Test
        void shouldUseTheDatedDiscontinuation_whenAnOlderLongTermOrderHasNoEventDate() {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            var undated = new io.github.carlos_emr.carlos.commn.model.Drug();
            undated.setId(20);
            undated.setRegionalIdentifier("01234567");
            undated.setLongTerm(true);
            undated.setCreateDate(null);
            undated.setWrittenDate(null);
            undated.setRxDate(null);
            undated.setEndDate(RxUtil.StringToDate("2000-01-01", "yyyy-MM-dd"));
            var withdrawn = new io.github.carlos_emr.carlos.commn.model.Drug();
            withdrawn.setId(10);
            withdrawn.setRegionalIdentifier("01234567");
            withdrawn.archive("allergy", RxUtil.StringToDate("2025-05-01", "yyyy-MM-dd"));
            org.mockito.Mockito.when(dao.findByDemographicId(1001))
                    .thenReturn(java.util.List.of(undated, withdrawn), java.util.List.of(withdrawn, undated));
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);
            var rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
            rx.setRegionalIdentifier("01234567");
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
            assertThat(rx.getLastArchReason()).isEqualTo("allergy");
            assertThat(undated.getCreateDate()).isNull();
        }

        @Test
        @DisplayName("should match discontinued custom drugs when staged dosage and form are blank strings")
        void shouldMatchDiscontinuedCustomDrug_whenStagedDosageAndFormAreBlank() {
            io.github.carlos_emr.carlos.commn.dao.DrugDao dao =
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            io.github.carlos_emr.carlos.commn.model.Drug discontinued = new io.github.carlos_emr.carlos.commn.model.Drug();
            discontinued.setId(41);
            discontinued.setCustomName("Magic Mouthwash");
            discontinued.setArchived(true);
            discontinued.setArchivedReason("allergy");
            discontinued.setArchivedDate(RxUtil.StringToDate("2026-03-10", "yyyy-MM-dd"));
            org.mockito.Mockito.when(dao.findByDemographicId(1001)).thenReturn(java.util.List.of(discontinued));
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);

            RxPrescriptionData.Prescription customRx = new RxPrescriptionData.Prescription(0, "999998", 1001);
            customRx.setCustomName("Magic Mouthwash");
            customRx.setDosage("");
            customRx.setDrugForm("");
            customRx.setGCN_SEQNO("0");

            assertThat(RxUtil.checkDiscontinuedBefore(customRx)).isTrue();
            assertThat(customRx.getLastArchReason()).isEqualTo("allergy");
            assertThat(customRx.getLastArchDate()).isNotBlank();
        }

        @ParameterizedTest
        @CsvSource({"extended release tablet,extended release tablet", "TAB,tablet", "caps,capsule"})
        void shouldMatchTheRecordedIngredient_whenTheCatalogueAddsADosageForm(String suffix, String form) {
            var staged = new RxPrescriptionData.Prescription(0, "999998", 1001);
            staged.setGenericName("Test ingredient 50 mg " + suffix);
            staged.setDosage("50 mg");
            staged.setDrugForm(form);
            var source = new io.github.carlos_emr.carlos.commn.model.Drug();
            source.setGenericName("Test ingredient");
            source.setDosage("50 mg");
            source.setDrugForm(form);
            assertThat(RxUtil.sameMedicationProduct(staged, source)).isTrue();
            source.setGenericName("Different ingredient");
            assertThat(RxUtil.sameMedicationProduct(staged, source)).isFalse();
        }

        @Test
        @DisplayName("should match legacy DIN-less discontinued drug by strength and form while distinguishing different strengths")
        void shouldMatchLegacyDinlessDiscontinuedDrug_byStrengthAndFormOnlyWhenIdentical() {
            io.github.carlos_emr.carlos.commn.model.Drug legacySameStrength = new io.github.carlos_emr.carlos.commn.model.Drug();
            legacySameStrength.setRegionalIdentifier("null");
            legacySameStrength.setGenericName("AMOXICILLIN 500 MG");
            legacySameStrength.setBrandName("AMOXIL");
            legacySameStrength.setDosage("500.0 mg");
            legacySameStrength.setDrugForm("Capsule");

            RxPrescriptionData.Prescription staged = new RxPrescriptionData.Prescription(0, "999998", 1001);
            staged.setRegionalIdentifier("02242964");
            staged.setGenericName("Amoxicillin 500 mg");
            staged.setBrandName("Amoxil");
            staged.setDosage("500 mg");
            staged.setDrugForm("Capsule");

            assertThat(RxUtil.sameMedicationProduct(staged, legacySameStrength)).isTrue();

            io.github.carlos_emr.carlos.commn.model.Drug differentStrength = new io.github.carlos_emr.carlos.commn.model.Drug();
            differentStrength.setGenericName("AMOXICILLIN 250 MG");
            differentStrength.setBrandName("AMOXIL");
            differentStrength.setDosage("250 mg");
            differentStrength.setDrugForm("Capsule");
            assertThat(RxUtil.sameMedicationProduct(staged, differentStrength)).isFalse();

            io.github.carlos_emr.carlos.commn.model.Drug differentDin = new io.github.carlos_emr.carlos.commn.model.Drug();
            differentDin.setRegionalIdentifier("99999999");
            differentDin.setGenericName("AMOXICILLIN 500 MG");
            differentDin.setBrandName("AMOXIL");
            differentDin.setDosage("500 mg");
            differentDin.setDrugForm("Capsule");
            assertThat(RxUtil.sameMedicationProduct(staged, differentDin)).isFalse();
        }

        @Test
        void shouldOrderDiscontinuationsAtTheirRecordedPrecisionAndAvoidInventingAnArchiveDate() {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);
            var rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
            rx.setRegionalIdentifier("01234567");
            var archived = new io.github.carlos_emr.carlos.commn.model.Drug();
            archived.setId(20);
            archived.setRegionalIdentifier(rx.getRegionalIdentifier());
            archived.setArchived(true);
            archived.setArchivedReason("cds:Aborted");
            archived.setArchivedDate(java.sql.Timestamp.valueOf("2026-11-29 09:30:00"));
            var active = new io.github.carlos_emr.carlos.commn.model.Drug();
            active.setRegionalIdentifier(rx.getRegionalIdentifier());
            active.setCdsCurrentness("CURRENT");
            active.setId(21);
            active.setWrittenDate(java.sql.Date.valueOf("2026-11-29"));
            org.mockito.Mockito.when(dao.findByDemographicId(1001)).thenReturn(java.util.List.of(archived, active));
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isFalse();
            active.setId(19);
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
            active.setWrittenDate(null);
            active.setRxDate(null);
            active.setCreateDate(java.sql.Timestamp.valueOf("2026-11-29 10:30:00"));
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isFalse();
            active.setWrittenDate(java.sql.Date.valueOf("2020-05-10"));
            archived.setArchivedDate(null);
            archived.setWrittenDate(java.sql.Date.valueOf("2026-11-29"));
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
            assertThat(rx.getLastArchReason()).isEqualTo("cds:Aborted");
            assertThat(rx.getLastArchDate()).isNull();
        }

        @Test
        void shouldChooseTheSameDiscontinuation_whenEventsHaveMixedDatePrecision() {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);
            var rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
            rx.setRegionalIdentifier("01234567");
            var rows = new java.util.ArrayList<io.github.carlos_emr.carlos.commn.model.Drug>();
            for (int id : new int[]{30, 10, 20}) {
                var row = new io.github.carlos_emr.carlos.commn.model.Drug();
                row.setId(id);
                row.setRegionalIdentifier(rx.getRegionalIdentifier());
                row.setArchived(true);
                row.setArchivedReason(id == 30 ? io.github.carlos_emr.carlos.commn.model.Drug.ALLERGY : id == 10
                        ? io.github.carlos_emr.carlos.commn.model.Drug.COST : "cds:Aborted");
                row.setWrittenDate(java.sql.Date.valueOf("2026-11-29"));
                if (id != 20) row.setArchivedDate(java.sql.Timestamp.valueOf(id == 30 ? "2026-11-29 09:00:00" : "2026-11-29 17:00:00"));
                rows.add(row);
            }
            org.mockito.Mockito.when(dao.findByDemographicId(1001)).thenReturn(rows);
            for (int order = 0; order < 6; order++) {
                java.util.Collections.swap(rows, order % 2, order % 2 + 1);
                assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
                assertThat(rx.getLastArchReason()).isEqualTo(io.github.carlos_emr.carlos.commn.model.Drug.ALLERGY);
            }
            rows.removeIf(row -> row.getId() == 20);
            assertThat(RxUtil.checkDiscontinuedBefore(rx)).isTrue();
            assertThat(rx.getLastArchReason()).isEqualTo(io.github.carlos_emr.carlos.commn.model.Drug.COST);
        }

        @Test
        @DisplayName("should suppress discontinued warning when a newer active prescription exists for the same DIN")
        void shouldSuppressDiscontinuedWarning_whenNewerActiveOrderExists() {
            io.github.carlos_emr.carlos.commn.dao.DrugDao dao =
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            io.github.carlos_emr.carlos.commn.model.Drug oldDiscontinued = new io.github.carlos_emr.carlos.commn.model.Drug();
            oldDiscontinued.setId(10);
            oldDiscontinued.setRegionalIdentifier("02242964");
            oldDiscontinued.setArchived(true);
            oldDiscontinued.setArchivedReason("ineffective");

            io.github.carlos_emr.carlos.commn.model.Drug newerActive = new io.github.carlos_emr.carlos.commn.model.Drug();
            newerActive.setId(25);
            newerActive.setRegionalIdentifier("02242964");
            newerActive.setArchived(false);

            org.mockito.Mockito.when(dao.findByDemographicId(1001)).thenReturn(java.util.List.of(oldDiscontinued, newerActive));
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);

            RxPrescriptionData.Prescription staged = new RxPrescriptionData.Prescription(0, "999998", 1001);
            staged.setRegionalIdentifier("02242964");

            assertThat(RxUtil.checkDiscontinuedBefore(staged)).isFalse();
            assertThat(staged.getLastArchReason()).isNull();
            assertThat(staged.getLastArchDate()).isNull();
        }

        @Test
        void shouldCalculatePositiveCreatinineClearance_forBothSexFactors() throws Exception {
            assertThat(RxUtil.getClcr(60, 70.0, 80.0, false)).isPositive();
            assertThat(RxUtil.getClcr(60, 70.0, 80.0, true)).isPositive();

        }

        @Test
        void shouldRetainAmbiguousQuantities_andExtractOnlyAnUnambiguousDispenseAmount() throws Exception {
            assertThat(RxUtil.getQuantityFromQuantityText(null)).isNull();
            assertThat(RxUtil.getQuantityFromQuantityText("   ")).isNull();
            assertThat(stagedDispense("as directed").getRecordedQuantity()).isEqualTo("as directed");
            assertThat(stagedDispense("30 tabs) bad").getRecordedQuantity()).isEqualTo("30 tabs) bad");
            assertThat(stagedDispense("30 tabs 5").getRecordedQuantity()).isEqualTo("30 tabs 5");
            assertThat(stagedDispense("30 (120 mL)").getRecordedQuantity()).isEqualTo("30 (120 mL)");
            assertThat(stagedDispense("30 bottles (120 mL)").getRecordedQuantity()).isEqualTo("30");

        }

        @Test
        void shouldCalculateOnlyWholeDurationPeriods_whenTheAmountAndDoseAreUsable() throws Exception {
            assertThat(RxUtil.wholeDurationUnits(30.0, 1.0, "OD", "D")).isEqualTo("30");
            assertThat(RxUtil.wholeDurationUnits(Double.NaN, 1.0, "OD", "D")).isNull();
            assertThat(RxUtil.wholeDurationUnits(-1.0, 1.0, "OD", "D")).isNull();
            assertThat(RxUtil.wholeDurationUnits(30.0, 0.0, "OD", "D")).isNull();
            RxPrescriptionData.Prescription fracRx = new RxPrescriptionData.Prescription(0, "999998", 1002);
            fracRx.setTakeMax(java.math.BigDecimal.ONE, java.math.BigDecimal.valueOf(3));
            fracRx.setFrequencyCode("OD");
            assertThat(RxUtil.wholeDurationUnits("not-a-number", fracRx, "D")).isNull();

        }

        @Test
        void shouldKeepTheFirstWholeDoseAndTotalQuantity_whenParsingATaper() throws Exception {
            // Non-fractional taper segment 1 keeps whole takeMax via float setter branch.
            RxPrescriptionData.Prescription taper = prescriptionWithSpecial("Take 2 tabs daily x 5 days then 1 tab daily x 5 days");
            RxUtil.instrucParser(taper);
            assertThat(taper.getTakeMin()).isEqualTo(2f);
            assertThat(taper.getTakeMax()).isEqualTo(2f);
            assertThat(taper.getQuantity()).isEqualTo("15");

        }

        @Test
        void shouldSelectTheLatestDiscontinuedPrescription_forTheSameCustomProduct() throws Exception {
            // Custom vs non-custom product matching and multiple discontinued orders picking highest id.
            io.github.carlos_emr.carlos.commn.dao.DrugDao dao =
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
            io.github.carlos_emr.carlos.commn.model.Drug disc1 = new io.github.carlos_emr.carlos.commn.model.Drug();
            disc1.setId(5);
            disc1.setCustomName("Custom Cream");
            disc1.setArchived(true);
            disc1.setArchivedReason("allergy");
            disc1.setArchivedDate(new java.util.Date(1704067200000L));

            io.github.carlos_emr.carlos.commn.model.Drug disc2 = new io.github.carlos_emr.carlos.commn.model.Drug();
            disc2.setId(12);
            disc2.setCustomName("Custom Cream");
            disc2.setArchived(true);
            disc2.setArchivedReason("ineffectiveTreatment");
            disc2.setArchivedDate(new java.util.Date(1704153600000L));

            io.github.carlos_emr.carlos.commn.model.Drug nonCustom = new io.github.carlos_emr.carlos.commn.model.Drug();
            nonCustom.setId(20);
            nonCustom.setGenericName("Standard Drug");
            nonCustom.setArchived(true);
            nonCustom.setArchivedReason("cost");

            org.mockito.Mockito.when(dao.findByDemographicId(1002)).thenReturn(java.util.List.of(disc1, disc2, nonCustom));
            registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);

            RxPrescriptionData.Prescription customRx = new RxPrescriptionData.Prescription(0, "999998", 1002);
            customRx.setCustomName("Custom Cream");
            assertThat(RxUtil.checkDiscontinuedBefore(customRx)).isTrue();
            assertThat(customRx.getLastArchReason()).isEqualTo("ineffectiveTreatment");
            assertThat(RxUtil.sameMedicationProduct(customRx, nonCustom)).isFalse();
        }
    }

    @Test
    void shouldRecognizeTheDrugRefIngredientInAnOtherwiseMatchingLegacyDiscontinuation() {
        var staged = new RxPrescriptionData.Prescription(0, null, 0);
        staged.setGenericName("amoxicillin 500mg capsule");
        staged.setDosage("500 mg");
        staged.setDrugForm("capsule");
        var legacy = new io.github.carlos_emr.carlos.commn.model.Drug();
        legacy.setCustomName("Amoxicillin");
        legacy.setDosage("500mg");
        legacy.setDrugForm("CAP");
        assertThat(RxUtil.sameMedicationProduct(staged, legacy)).isTrue();
        legacy.setCustomName("Amoxicillin / clavulanate");
        assertThat(RxUtil.sameMedicationProduct(staged, legacy)).isFalse();
        legacy.setCustomName("Amoxicillin");
        legacy.setDosage("250mg");
        assertThat(RxUtil.sameMedicationProduct(staged, legacy)).isFalse();
    }
}
