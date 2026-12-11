/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class WcbContactPhoneUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {"+14165550100;ext=22", "416-555-0100 ext. 22", "(416) 555-0100 x22"})
    void shouldKeepTheSubscriberNumber_notTheExtension(String value) {
        assertThat(WcbContactPhone.read(value)).isEqualTo(new WcbContactPhone("416", "5550100"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"+442079460100", "unknown", ""})
    void shouldLeaveTeleplanNumberBlank_whenUnsupported(String value) {
        assertThat(WcbContactPhone.read(value)).isEqualTo(new WcbContactPhone("", ""));
    }
}
