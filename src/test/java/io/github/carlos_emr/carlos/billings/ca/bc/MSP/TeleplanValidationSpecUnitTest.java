/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanAmount;

/** Teleplan 4.8 worked examples from §§1.14–1.15 and field rules from §2.4. */
@Tag("unit")
@Tag("billing")
@DisplayName("Teleplan 4.8 claim edits and signed amounts")
class TeleplanValidationSpecUnitTest {
    private final CheckBillingData checker = new CheckBillingData();

    @ParameterizedTest
    @ValueSource(strings = {"9012372173", "618622658"})
    void shouldAcceptMinistryExamples_forPhnAndCorrectionalId(String id) {
        assertThat(checker.checkMSPPHN(id, "")).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"9012372174", "8012372173", "90123721A3", "90123721730", "618622659", "61862X658"})
    void shouldFlagP14_forInvalidRegistrationNumbers(String id) {
        assertThat(checker.checkMSPPHN(id, "")).contains("C02:P14");
    }

    @Test
    void shouldAllowAnEmptyBcNumber_forAnotherInsurer() {
        assertThat(checker.checkMSPPHN("", "AB")).isEmpty();
        assertThat(checker.checkMSPPHN("invalid", "AB")).contains("C02:P14");
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB", "NU", "WC", "PP", "IN"})
    void shouldAcceptTheZeroFilledP14SavedByTheBillingForm_forOtherInsurers(String insurer) {
        assertThat(checker.checkMSPPHN("0000000000", insurer)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  "})
    void shouldRequireARealRegistrationNumber_whenNoOtherInsurerIsPresent(String insurer) {
        assertThat(checker.checkMSPPHN("0000000000", insurer)).contains("C02:P14");
        assertThat(checker.checkMSPPHN("", insurer)).contains("C02:P14");
    }

    @Test
    void shouldRecognizeTheRegularAndNewbornDependentCodes_forP18() {
        assertThat(checker.checkDependentNum("00")).isEmpty();
        assertThat(checker.checkDependentNum("66")).isEmpty();
        assertThat(checker.checkDependentNum("01")).contains("C02:P18");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "000", "-1", "999.1", "1001", "invalid"})
    void shouldFlagP20_forUnrepresentableServiceUnits(String units) {
        assertThat(checker.checkSrvUnits(units)).contains("C02:P20");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "001", "2.0", "998.1", "999"})
    void shouldAcceptServiceUnits_thatFitAfterRounding(String units) {
        assertThat(checker.checkSrvUnits(units)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"0.00,0000000", "0.01,0000001", "12.,0001200", "' 012.300 ',0001230",
            "234.67,0023467", "99999.99,9999999"})
    void shouldEncodeSevenUnsignedDigits_forP27(String dollars, String expected) {
        assertThat(TeleplanClaimFields.wireClaimAmount(dollars)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "-0.01", "-0", "+12", ".50", "0.001", "100000.00", "1e3", "12,34", "12.3.4", "１２"})
    void shouldRejectUnrepresentableAmounts_beforeP27CanBeTruncated(String dollars) {
        assertThatThrownBy(() -> TeleplanClaimFields.wireClaimAmount(dollars)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAllowABlank_forTheP24AfterHoursDefault() {
        assertThat(checker.checkAfterHourIndicator(" ")).as("P24 blank").isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"X", "EE"})
    void shouldFlagP24_whenAnUnsupportedValueIsSupplied(String indicator) {
        assertThat(checker.checkAfterHourIndicator(indicator)).contains("C02:P24");
    }

    @Test
    void shouldTreatZeroAsNo_forTheP60MotorVehicleIndicator() {
        assertThat(checker.checkMVACode("0")).as("P60 zero means N").isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"X", "1"})
    void shouldFlagP60_whenTheIndicatorIsInvalid(String indicator) {
        assertThat(checker.checkMVACode(indicator)).contains("C02:P60");
    }

    @ParameterizedTest
    @ValueSource(strings = {"010", "V104", "10251"})
    void shouldAcceptThePublishedIcdExamples_forP36(String code) {
        assertThat(checker.checkDxCode1(code)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"01", "V10.4", "123456", "01_0", "10-25", "12/3"})
    void shouldFlagP36_forMalformedOrOverlongDiagnoses(String code) {
        assertThat(checker.checkDxCode1(code)).contains("C02:P36");
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB", "SK", "MB", "ON", "NB", "NS", "PE", "NF", "NL", "NT", "YT", "NU", "IN", "PP", "WC"})
    void shouldAcceptTheListedOtherInsurers_forP100(String code) {
        assertThat(checker.checkOinInsCode(code)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"QC", "XX", "NUN"})
    void shouldFlagP100_forUnsupportedReciprocalCodes(String code) {
        assertThat(checker.checkOinInsCode(code)).contains("C02:P100");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "D", "E", "R", "A", "C", "I", "W", "X"})
    void shouldAcceptRegularAndLateSubmissionCodes_forP34(String code) {
        assertThat(checker.checkSubmissionCode(code)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1", "N", "DE"})
    void shouldFlagAnUnknownSubmissionCode_forP34(String code) {
        assertThat(checker.checkSubmissionCode(code)).contains("C02:P34");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0000000", "123", "9999999"})
    void shouldAcceptNumericOfficeFolios_forP54(String folio) {
        assertThat(checker.checkOfficeFolioNum(folio)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"10000123", "-12", "12_34", "LAB1234"})
    void shouldFlagUnrepresentableOfficeFolios_forP54(String folio) {
        assertThat(checker.checkOfficeFolioNum(folio)).contains("C02:P54");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "C", "N", "B"})
    void shouldRecognizePaperAndElectronicCorrespondence_forP56(String code) {
        assertThat(checker.checkCorrespondenceCode(code)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1", "X", "CN"})
    void shouldFlagAnUnknownCorrespondenceCode_forP56(String code) {
        assertThat(checker.checkCorrespondenceCode(code)).contains("C02:P56");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "12", "12.3", "12.340", "99999.99"})
    void shouldAcceptExactlyRepresentableDollarValues_whenCheckingP27(String dollars) {
        assertThat(checker.checkBilledAmount(dollars)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.001", "100000.00", "-1.00", "1e2", "1,200.00"})
    void shouldReportAnInvalidAmount_beforeGeneratingP27(String dollars) {
        assertThat(checker.checkBilledAmount(dollars)).contains("C02:P27");
    }

    @ParameterizedTest
    @ValueSource(strings = {"00000J1", "000001A", "00001.2", "1234RRR", "0000+12"})
    void shouldKeepMalformedAmountsDistinctFromZero_whenReadingSignedCents(String field) {
        assertThatThrownBy(() -> TeleplanAmount.decode(field)).isInstanceOf(NumberFormatException.class);
        assertThat(TeleplanAmount.known(field)).isNull();
        assertThat(TeleplanAmount.unparsedCount("0000000", field, "000000J")).isOne();
    }

    @ParameterizedTest
    @CsvSource({"000000J,-0.01", "999999R,-99999.99", "99999999R,-9999999.99", "0000000,0.00",
            "9999999,99999.99", "999999999,9999999.99"})
    void shouldPreserveCentsAndSign_atDetailAndSummaryLimits(String field, String amount) {
        assertThat(TeleplanAmount.known(field)).isEqualByComparingTo(amount);
        assertThat(TeleplanAmount.isUnparsed(field)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"150},-15.00", "150J,-15.01", "150K,-15.02", "150L,-15.03", "150M,-15.04",
            "150N,-15.05", "150O,-15.06", "150P,-15.07", "150Q,-15.08", "150R,-15.09", "01202548,12025.48"})
    void shouldDecodeSignedCents_forThePublishedOverpunchTable(String encoded, String dollars) {
        assertThat(TeleplanAmount.decode(encoded)).isEqualTo(dollars);
    }

    @Test
    void shouldCheckVendorAndSequenceWidths_forVS1() {
        assertThat(checker.checkVS1DataCenterSeq("0000001")).isEmpty();
        assertThat(checker.checkVS1DataCenterSeq("9999999")).isEmpty();
        assertThat(checker.checkVS1VendorsMSPDCNum("V6242")).isEmpty();
        assertThat(checker.checkVS1DataCenterSeq("123456")).contains("VS1:P03");
        assertThat(checker.checkVS1DataCenterSeq("10000000")).contains("VS1:P03");
        assertThat(checker.checkVS1VendorsMSPDCNum(null)).contains("VS1:P04");
        assertThat(checker.checkVS1VendorsMSPDCNum("V12345")).contains("VS1:P04");
    }

    @ParameterizedTest
    @CsvSource({"'','',true", "0,00000,true", "0,'',true", "B,12345,true", "T,99996,true",
            "'',12345,false", "0,12345,false", "X,12345,false", "B,'',false", "T,12-34,false"})
    void shouldCheckReferralFlagsTogetherWithPractitioners_forP41AndP42(String flag, String number, boolean valid) {
        assertThat(checker.checkReferral(flag, number, "Referral 1").isEmpty()).isEqualTo(valid);
    }

    @Test
    void shouldRejectMalformedBirthAndSexFields_forLocalAndOtherInsurerClaims() {
        assertThat(checker.checkBirthDate("")).isEmpty();
        assertThat(checker.checkBirthDate("00000000")).isEmpty();
        assertThat(checker.checkBirthDate("20000229")).isEmpty();
        assertThat(checker.checkBirthDate("2000022")).contains("C02:P52");
        assertThat(checker.checkBirthDate(null)).contains("C02:P52");
        assertThat(checker.checkOinBirthDate("19800229")).isEmpty();
        assertThat(checker.checkOinBirthDate("1980-02-29")).contains("C02:P104");
        assertThat(checker.checkOinBirthDate(null)).contains("C02:P104");
        assertThat(checker.checkOinSexCode("F")).isEmpty();
        assertThat(checker.checkOinSexCode("M")).isEmpty();
        assertThat(checker.checkOinSexCode("MF")).contains("C02:P112");
        assertThat(checker.checkOinSexCode(null)).contains("C02:P112");
    }
}
