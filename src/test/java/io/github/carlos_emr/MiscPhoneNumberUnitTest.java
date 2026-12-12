/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.billings.ca.bc.WcbContactPhone;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Optional WCB phone fields must not log caught substring exceptions. */
@Tag("unit")
class MiscPhoneNumberUnitTest {

    @Test
    void shouldLeaveBillingPartsEmpty_whenInputHasNoCompleteNumber() {
        try (LogCapture logs = LogCapture.forLogger(WcbContactPhone.class)) {
            for (String input : new String[]{null, "", " ", "N/A", "1", "(12)"}) {
                assertThat(WcbContactPhone.read(input)).isEqualTo(new WcbContactPhone("", ""));
            }
            assertThat(logs.events()).isEmpty();
        }
    }

    @Test
    void shouldExtractBillingDigits_whenTheStoredNumberHasAnExtension() {
        var expected = new WcbContactPhone("604", "5550123");
        assertThat(WcbContactPhone.read("(604) 555-0123")).isEqualTo(expected);
        assertThat(WcbContactPhone.read("+16045550123;ext=22")).isEqualTo(expected);
    }
}
