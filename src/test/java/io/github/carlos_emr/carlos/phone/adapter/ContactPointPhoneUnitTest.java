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
@DisplayName("FHIR ContactPoint phone adapter")
class ContactPointPhoneUnitTest {

    @Test
    void shouldGiveReadableForm_forNorthAmericanNumberWithExtension() {
        assertThat(ContactPointPhoneComposer.value(PhoneNumber.fromStored("+16045551234;ext=22")))
                .isEqualTo("604-555-1234 ext. 22");
    }

    @Test
    void shouldGiveInternationalForm_forNumberOutsideNorthAmerica() {
        assertThat(ContactPointPhoneComposer.value(PhoneNumber.fromStored("+442079460958")))
                .isEqualTo("+44 20 7946 0958");
    }

    @Test
    void shouldGiveText_forUnreadable() {
        assertThat(ContactPointPhoneComposer.value(PhoneNumber.fromStored("unlisted"))).isEqualTo("unlisted");
    }

    @Test
    void shouldGiveEmpty_forEmptyNumber() {
        assertThat(ContactPointPhoneComposer.value(PhoneNumber.empty())).isEmpty();
        assertThat(ContactPointPhoneComposer.value(null)).isEmpty();
    }

    @Test
    void shouldRankOne_onlyForPreferred() {
        assertThat(ContactPointPhoneComposer.rank(true)).isEqualTo(1);
        assertThat(ContactPointPhoneComposer.rank(false)).isNull();
    }
}
