/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneNumber;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("Ontario CDS phone adapter")
class CdsPhoneUnitTest {

    @Test
    void shouldGiveTextWithoutExtension_forNumberWithExtension() {
        assertThat(CdsPhoneComposer.phoneNumberText(PhoneNumber.fromStored("+16045551234;ext=22")))
                .isEqualTo("604-555-1234");
        assertThat(CdsPhoneComposer.phoneNumberText(PhoneNumber.fromStored("+442079460958")))
                .isEqualTo("+44 20 7946 0958");
        assertThat(CdsPhoneComposer.phoneNumberText(PhoneNumber.fromStored("unlisted"))).isEqualTo("unlisted");
        assertThat(CdsPhoneComposer.phoneNumberText(PhoneNumber.empty())).isEmpty();
    }

    @Test
    void shouldGiveExtensionDigits_onlyForNumberWithExtension() {
        assertThat(CdsPhoneComposer.extension(PhoneNumber.fromStored("+16045551234;ext=22"))).isEqualTo("22");
        assertThat(CdsPhoneComposer.extension(PhoneNumber.fromStored("+442079460958"))).isEmpty();
        assertThat(CdsPhoneComposer.extension(PhoneNumber.fromStored("unlisted"))).isEmpty();
        assertThat(CdsPhoneComposer.extension(PhoneNumber.empty())).isEmpty();
    }

    @Test
    void shouldFit_whenTextAtMostTwentyFiveAndExtensionAtMostFive() {
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored("+16045551234;ext=22"))).isTrue();
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored("+442079460958"))).isTrue();
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored("unlisted"))).isTrue();
        assertThat(CdsPhoneComposer.fits(PhoneNumber.empty())).isTrue();
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored("+16045551234;ext=12345"))).isTrue();
    }

    @Test
    void shouldNotFit_whenExtensionOrTextIsTooLong() {
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored("+16045551234;ext=123456"))).isFalse();
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored("call the front desk after nine o'clock")))
                .isFalse();
    }

    @Test
    void shouldReturnOneText_asTheValue() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("604-555-1234", "", "", "");
        assertThat(typed.value()).isEqualTo("604-555-1234");
        assertThat(typed.partsDisagree()).isFalse();
    }

    @Test
    void shouldJoinParts_whenNumberIsSevenDigits() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("", "604", "5551234", "");
        assertThat(typed.value()).isEqualTo("604-5551234");
        assertThat(typed.partsDisagree()).isFalse();
    }

    @Test
    void shouldJoinAreaExchangeAndNumber_whenExchangeIsGiven() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("", "604", "1234", "555");
        assertThat(typed.value()).isEqualTo("604-555-1234");
        assertThat(typed.partsDisagree()).isFalse();
    }

    @Test
    void shouldUseNumberAlone_whenItsAreaCodeEqualsTheAreaCode() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("", "416", "416-555-1234", "");
        assertThat(typed.value()).isEqualTo("416-555-1234");
        assertThat(typed.partsDisagree()).isFalse();
    }

    @Test
    void shouldKeepNothingAndFlag_whenTwoAreaCodesDisagree() {
        for (String area : new String[] {"905", "604"}) {
            CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("", area, "416-555-1234", "");
            assertThat(typed.value()).isEmpty();
            assertThat(typed.partsDisagree()).isTrue();
        }
    }

    @Test
    void shouldGiveEmptyValue_whenNothingIsSent() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue(null, null, null, null);
        assertThat(typed.value()).isEmpty();
        assertThat(typed.partsDisagree()).isFalse();
    }

    @Test
    void shouldKeepNothingAndFlag_whenExchangeComesWithLongNumber() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("", "604", "5550142", "555");
        assertThat(typed.value()).isEmpty();
        assertThat(typed.partsDisagree()).isTrue();
    }

    @Test
    void shouldRefuseAdditionalExchange_whenNumberAlreadyHasAnAreaCodeAndExchange() {
        var typed = CdsPhoneParser.typedValue("", "416", "416-555-0100", "222");
        assertThat(typed.partsDisagree()).isTrue();
        assertThat(typed.value()).isEmpty();
    }

    @Test
    void shouldCountUnicodeCharacters_whenCheckingPhoneTextLength() {
        var boundary = PhoneNumber.fromStored("a".repeat(24) + Character.toString(0x20000));
        assertThat(CdsPhoneComposer.fits(boundary)).isTrue();
        assertThat(CdsPhoneComposer.fits(PhoneNumber.fromStored(boundary.stored() + "a"))).isFalse();
    }

    @Test
    void shouldJoinParts_whenExchangeComesWithFourDigitNumber() {
        CdsPhoneParser.CdsTyped typed = CdsPhoneParser.typedValue("", "604", "0142", "555");
        assertThat(typed.value()).isEqualTo("604-555-0142");
        assertThat(typed.partsDisagree()).isFalse();
    }
}
