/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class PropertyPhoneUnitTest {
    private static final String TYPED = "(604) 555-0127";
    private static final String STORED = "+16045550127";

    @ParameterizedTest
    @ValueSource(strings = {"rxPhone", "faxnumber", "appointmentCardPhone", "appointmentCardFax", "pref.fax",
            "APPT_CARD_PHONE", "APPT_CARD_FAX"})
    void shouldReadAndWriteNumberProperties_byName(String name) {
        Property property = new Property(name);
        property.setValue(TYPED);
        UserProperty userProperty = new UserProperty();
        userProperty.setValue(TYPED);
        userProperty.setName(name);
        assertThat(ReflectionTestUtils.getField(property, "value")).isEqualTo(STORED);
        assertThat(ReflectionTestUtils.getField(userProperty, "value")).isEqualTo(STORED);
        assertThat(property.valueAsNumber().stored()).isEqualTo(STORED);
        assertThat(userProperty.valueAsNumber().stored()).isEqualTo(STORED);
        assertThat(property.getValue()).isEqualTo("604-555-0127");
        assertThat(userProperty.getValue()).isEqualTo("604-555-0127");
    }

    @Test
    void shouldKeepEachPropertyWritersClearingConvention_forNewAndPopulatedValues() {
        Property property = new Property("rxPhone");
        property.setValue("");
        assertThat(property.getValue()).isNull();
        property.setValue(TYPED);
        property.setValue("000-000-0000");
        assertThat(property.getValue()).isNull();
        property.setName("invoice_payee_info");
        property.setValue("  ");
        assertThat(property.getValue()).isNull();

        Property valueFirst = new Property();
        valueFirst.setValue(" ");
        assertThat(valueFirst.getValue()).isNull();
        valueFirst.setName("rxPhone");
        assertThat(valueFirst.getValue()).isNull();

        UserProperty userProperty = new UserProperty();
        userProperty.setName("rxPhone");
        userProperty.setValue("");
        assertThat(userProperty.getValue()).isEmpty();
        userProperty.setValue(TYPED);
        userProperty.setValue("000-000-0000");
        assertThat(userProperty.getValue()).isEmpty();
    }

    @Test
    void shouldReclassifyTheCurrentValue_whenAPropertyNameChanges() {
        Property property = new Property("faxnumber");
        property.setValue(TYPED);
        property.setName("invoice_payee_info");
        assertThat(property.getValue()).isEqualTo(STORED);
        property.setValue(" " + TYPED + " ");
        assertThat(property.getValue()).isEqualTo(TYPED);
        property.setValue(" true ");
        assertThat(property.getValue()).isEqualTo("true");
        assertThat(property.valueAsNumber().isEmpty()).isTrue();
        UserProperty userProperty = new UserProperty();
        userProperty.setName("invoice_payee_info");
        userProperty.setValue(TYPED);
        assertThat(userProperty.getValue()).isEqualTo(TYPED);
        assertThat(userProperty.valueAsNumber().isEmpty()).isTrue();
        userProperty.setName("rxPhone");
        assertThat(userProperty.valueAsNumber().stored()).isEqualTo(STORED);
    }
}
