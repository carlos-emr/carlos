/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("PhoneNumber")
class PhoneNumberUnitTest {

    @Test
    void shouldGiveEveryForm_forNorthAmericanNumberWithExtension() {
        PhoneNumber n = PhoneNumber.fromStored("+16045551234;ext=22");
        assertThat(n.isNumber()).isTrue();
        assertThat(n.isEmpty()).isFalse();
        assertThat(n.isUnreadable()).isFalse();
        assertThat(n.isShownAsStored()).isFalse();
        assertThat(n.stored()).isEqualTo("+16045551234;ext=22");
        assertThat(n.toString()).isEqualTo("604-555-1234 ext. 22");
        assertThat(n.e164()).isEqualTo("+16045551234");
        assertThat(n.international()).isEqualTo("+1 604-555-1234 ext. 22");
        assertThat(n.rfc3966()).isEqualTo("tel:+1-604-555-1234;ext=22");
        assertThat(n.dialDigits()).isEqualTo("6045551234");
        assertThat(n.countryCode()).isEqualTo("1");
        assertThat(n.areaCode()).isEqualTo("604");
        assertThat(n.localNumber()).isEqualTo("5551234");
        assertThat(n.extension()).isEqualTo("22");
        assertThat(n.digits()).isEqualTo("1604555123422");
    }

    @Test
    void shouldGiveInternationalForm_forNumberOutsideNorthAmerica() {
        PhoneNumber n = PhoneNumber.fromStored("+442079460958;ext=22");
        assertThat(n.isNumber()).isTrue();
        assertThat(n.isShownAsStored()).isFalse();
        assertThat(n.toString()).isEqualTo("+44 20 7946 0958 ext. 22");
        assertThat(n.e164()).isEqualTo("+442079460958");
        assertThat(n.dialDigits()).isEqualTo("011442079460958");
        assertThat(n.countryCode()).isEqualTo("44");
        assertThat(n.areaCode()).isEmpty();
        assertThat(n.extension()).isEqualTo("22");
        assertThat(n.international()).isEqualTo("+44 20 7946 0958 ext. 22");
        assertThat(n.rfc3966()).startsWith("tel:+44-").endsWith(";ext=22");
    }

    @Test
    void shouldShowSevenDigits_for310Number() {
        PhoneNumber n = PhoneNumber.fromStored("+13101234");
        assertThat(n.isNumber()).isTrue();
        assertThat(n.toString()).isEqualTo("310-1234");
        assertThat(n.e164()).isEqualTo("+13101234");
        assertThat(n.dialDigits()).isEqualTo("3101234");
        assertThat(n.areaCode()).isEmpty();
        assertThat(n.countryCode()).isEqualTo("1");
        assertThat(n.localNumber()).isEqualTo("3101234");
        assertThat(n.extension()).isEmpty();
    }

    @Test
    void shouldKeepSignificantLeadingZero_inInternationalLocalNumber() {
        assertThat(PhoneNumber.fromStored("+390212345678").localNumber()).isEqualTo("0212345678");
    }

    @Test
    void shouldKeepLeadingZeros_inExtension() {
        PhoneNumber n = PhoneNumber.fromStored("+16045551234;ext=007");
        assertThat(n.extension()).isEqualTo("007");
        assertThat(n.toString()).isEqualTo("604-555-1234 ext. 007");
    }

    @Test
    void shouldShowAsStored_whenReadableFormDoesNotReadBack() {
        for (String stored : new String[] {"+2505551234", "+16045551234;ext=7785550000", "+13101234;ext=5551234"}) {
            PhoneNumber n = PhoneNumber.fromStored(stored);
            assertThat(n.isNumber()).as(stored).isTrue();
            assertThat(n.isShownAsStored()).as(stored).isTrue();
            assertThat(n.toString()).as(stored).isEqualTo(stored);
        }
    }

    @Test
    void shouldReturnTextUnchanged_forUnreadableText() {
        String[][] cases = {
            {"604-555-1234 (mom)", "6045551234"},
            {"+16045551234;EXT=22", "1604555123422"},
            {"+16045551234 ", "16045551234"}
        };
        for (String[] c : cases) {
            PhoneNumber n = PhoneNumber.fromStored(c[0]);
            assertThat(n.isUnreadable()).as(c[0]).isTrue();
            assertThat(n.isNumber()).isFalse();
            assertThat(n.isEmpty()).isFalse();
            assertThat(n.toString()).isEqualTo(c[0]);
            assertThat(n.stored()).isEqualTo(c[0]);
            assertThat(n.e164()).isEmpty();
            assertThat(n.dialDigits()).isEmpty();
            assertThat(n.digits()).isEqualTo(c[1]);
        }
    }

    @Test
    void shouldBeEmpty_forNullAndBlank() {
        for (String text : new String[] {null, "", "   "}) {
            PhoneNumber n = PhoneNumber.fromStored(text);
            assertThat(n.isEmpty()).isTrue();
            assertThat(n.isNumber()).isFalse();
            assertThat(n.isUnreadable()).isFalse();
            assertThat(n.toString()).isEmpty();
            assertThat(n.stored()).isEqualTo(text == null ? "" : text);
        }
        assertThat(PhoneNumber.empty().isEmpty()).isTrue();
    }

    @Test
    void shouldCompareNumbers_ignoringExtension() {
        PhoneNumber with = PhoneNumber.fromStored("+16045551234;ext=22");
        PhoneNumber without = PhoneNumber.fromStored("+16045551234");
        assertThat(with.sameNumberAs(without)).isTrue();
        assertThat(with.sameNumberAndExtensionAs(without)).isFalse();
        assertThat(with.withoutExtension()).isEqualTo(without);
        assertThat(with.sameNumberAndExtensionAs(PhoneNumber.fromStored("+16045551234;ext=22"))).isTrue();
    }

    @Test
    void shouldCompareUnreadableText_byDigits() {
        PhoneNumber a = PhoneNumber.fromStored("1-604-555-1234");
        PhoneNumber b = PhoneNumber.fromStored("(604) 555-1234");
        assertThat(a.sameNumberAs(b)).isTrue();
        assertThat(PhoneNumber.empty().sameNumberAs(PhoneNumber.fromStored(""))).isFalse();
        assertThat(PhoneNumber.empty().sameNumberAs(a)).isFalse();
    }

    @Test
    void shouldPreferOwnExtension_overFieldExtension() {
        assertThat(PhoneNumber.fromStored("+16045551234;ext=22").withFieldExtension("201").stored())
                .isEqualTo("+16045551234;ext=22");
        assertThat(PhoneNumber.fromStored("+16045551234").withFieldExtension("201").stored())
                .isEqualTo("+16045551234;ext=201");
        assertThat(PhoneNumber.fromStored("+16045551234").withFieldExtension("after 5pm").stored())
                .isEqualTo("+16045551234");
    }

    @Test
    void shouldRefuseNonAsciiDigits_inStoredShape() {
        assertThat(PhoneNumber.isStoredShape("+１６０４５５５１２３４")).isFalse();
        assertThat(PhoneNumber.isStoredShape("+1٦٠٤٥٥٥١٢٣٤")).isFalse();
        assertThat(PhoneNumber.isStoredShape("+16045551234")).isTrue();
        assertThat(PhoneNumber.isStoredShape(null)).isFalse();
    }
}
