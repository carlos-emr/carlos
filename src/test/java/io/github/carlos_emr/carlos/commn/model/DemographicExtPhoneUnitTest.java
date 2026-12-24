/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class DemographicExtPhoneUnitTest {
    private static final String TYPED = "(604) 555-1234";
    private static final String STORED = "+16045551234";

    @Test
    void shouldStoreStoredForm_forANumberKeyFromEveryConstructorAndSetter() {
        DemographicExt keyFirst = new DemographicExt();
        keyFirst.setKey("demo_cell");
        keyFirst.setValue(TYPED);
        DemographicExt valueFirst = new DemographicExt(1);
        valueFirst.setValue(TYPED);
        valueFirst.setKey("demo_cell");
        for (DemographicExt row : List.of(keyFirst, valueFirst,
                new DemographicExt("p", 1, "demo_cell", TYPED),
                new DemographicExt(1, "p", 1, "demo_cell", TYPED),
                new DemographicExt("1", "p", 1, "demo_cell", TYPED))) {
            assertThat(ReflectionTestUtils.getField(row, "value")).isEqualTo(STORED);
            assertThat(row.getValue()).isEqualTo("604-555-1234");
            assertThat(row.valueAsNumber().stored()).isEqualTo(STORED);
        }
    }

    @Test
    void shouldLeaveOtherKeysAlone_whenTheirValueLooksLikeANumber() {
        for (String key : List.of("phoneComment", "clinic_custom")) {
            DemographicExt row = new DemographicExt("p", 1, key, TYPED);
            assertThat(row.getValue()).isEqualTo(TYPED);
            assertThat(row.valueAsNumber().isEmpty()).isTrue();
        }
    }

    @Test
    void shouldStoreDigits_forAnExtensionKey() {
        for (String key : List.of("hPhoneExt", "wPhoneExt")) {
            DemographicExt row = new DemographicExt("p", 1, key, "x22");
            assertThat(row.getValue()).isEqualTo("22");
            assertThat(row.valueAsNumber().isEmpty()).isTrue();
            row.setValue("after 5pm");
            assertThat(row.getValue()).isEqualTo("after 5pm");
        }
    }

    @Test
    void shouldClearToEmpty_whenANullReplacesAnExistingContactValue() {
        for (String key : List.of("demo_cell", "hPhoneExt", "wPhoneExt")) {
            DemographicExt row = new DemographicExt("p", 1, key, key.equals("demo_cell") ? TYPED : "22");
            row.setValue(null);
            assertThat(row.getValue()).isEmpty();
            row.setValue(null);
            assertThat(row.getValue()).isEmpty();
        }
        DemographicExt comment = new DemographicExt("p", 1, "phoneComment", "text");
        comment.setValue(null);
        assertThat(comment.getValue()).isNull();
    }

    @Test
    void shouldNotTreatThePreference_asANumber() {
        DemographicExt row = new DemographicExt("p", 1, "phone_preference", "home");
        assertThat(row.getValue()).isEqualTo("home");
        assertThat(row.valueAsNumber().isEmpty()).isTrue();
    }
}
