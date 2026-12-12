/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
    @ValueSource(strings = {"9012372174", "8012372173", "90123721A3", "90123721730", "618622659"})
    void shouldFlagP14_forInvalidRegistrationNumbers(String id) {
        assertThat(checker.checkMSPPHN(id, "")).contains("C02:P14");
    }

    @Test
    void shouldAllowAnEmptyBcNumber_forAnotherInsurer() {
        assertThat(checker.checkMSPPHN("", "AB")).isEmpty();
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
    @CsvSource({"0.00,0000000", "0.01,0000001", "234.67,0023467", "99999.99,9999999"})
    void shouldEncodeSevenUnsignedDigits_forP27(String dollars, String expected) {
        assertThat(ExtractBean.wireClaimAmount(dollars)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"-0.01", "0.001", "100000.00", "1e3", "12,34"})
    void shouldRejectUnrepresentableAmounts_beforeP27CanBeTruncated(String dollars) {
        assertThatThrownBy(() -> ExtractBean.wireClaimAmount(dollars)).isInstanceOf(IllegalArgumentException.class);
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
    @CsvSource({"150},-15.00", "150J,-15.01", "150K,-15.02", "150L,-15.03", "150M,-15.04",
            "150N,-15.05", "150O,-15.06", "150P,-15.07", "150Q,-15.08", "150R,-15.09", "01202548,12025.48"})
    void shouldDecodeSignedCents_forThePublishedOverpunchTable(String encoded, String dollars) {
        assertThat(TeleplanAmount.decode(encoded)).isEqualTo(dollars);
    }
}
