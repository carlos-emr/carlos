/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@Tag("unit")
@DisplayName("StoredPhoneNumberConverter")
@ResourceLock(PhoneStorageStateTestSupport.LOCK)
class StoredPhoneNumberConverterUnitTest {

    private final StoredPhoneNumberConverter converter = new StoredPhoneNumberConverter();

    @AfterEach
    void resetState() {
        PhoneStorageStateTestSupport.reset();
    }

    @Test
    void shouldPassEveryValueThrough_whenNoConversionIsOnRecord() {
        PhoneStorageStateTestSupport.reset();
        assertThat(PhoneStorageState.active()).isFalse();
        for (String value : Arrays.asList("(604) 555-1234", "n/a", "+16045551234", null, "")) {
            assertThat(converter.convertToDatabaseColumn(value)).as("%s", value).isSameAs(value);
            assertThat(converter.convertToEntityAttribute(value)).as("%s", value).isSameAs(value);
        }
    }

    @Test
    void shouldStoreReadableNumber_whenConversionIsOnRecord() {
        PhoneStorageStateTestSupport.activate();
        assertThat(converter.convertToDatabaseColumn("(604) 555-1234 x22")).isEqualTo("+16045551234;ext=22");
        assertThat(converter.convertToDatabaseColumn("604-555-1234 ext. 22")).isEqualTo("+16045551234;ext=22");
        // On the way out of the database it does nothing.
        assertThat(converter.convertToEntityAttribute("(604) 555-1234 x22")).isEqualTo("(604) 555-1234 x22");
    }

    @Test
    void shouldPassLikePatternsThrough_whenConversionIsOnRecord() {
        PhoneStorageStateTestSupport.activate();
        for (String pattern : new String[] {"%6045551234%", "%604-555%", "604555%", "604_555_1234", "+1604555%"}) {
            assertThat(converter.convertToDatabaseColumn(pattern)).as(pattern).isSameAs(pattern);
        }
    }

    @Test
    void shouldStoreTheNumber_whenFormCheckReadsOtherSeparators() {
        PhoneReadContext form = PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.FORM);
        PhoneReading underscores = PhoneNumberParser.read("604_555_1234", form);
        PhoneReading equals = PhoneNumberParser.read("604=555-1234", form);
        PhoneReading dots = PhoneNumberParser.read("604.555.1234", form);
        for (PhoneReading reading : new PhoneReading[] {underscores, equals, dots}) {
            assertThat(reading.outcome()).isEqualTo(PhoneReading.Outcome.NUMBER);
            assertThat(reading.number().stored()).isEqualTo("+16045551234");
        }
        assertThat(underscores.fix()).isEqualTo(PhoneFix.A);
        assertThat(equals.fix()).isEqualTo(PhoneFix.A);
        assertThat(dots.fix()).isNull();

        // What the browser posts once the form check has shown the number.
        assertThat(PhoneColumn.assign(null, "604-555-1234", PhoneFieldKind.PHONE)).isEqualTo("+16045551234");
        assertThat(PhoneColumn.assign(null, "604.555.1234", PhoneFieldKind.PHONE)).isEqualTo("+16045551234");
        // Route SETTER applies no fix: a fix is made where it is shown or logged, never in a setter.
        assertThat(PhoneColumn.assign(null, "604_555_1234", PhoneFieldKind.PHONE)).isEqualTo("604_555_1234");
    }

    @Test
    void shouldNeverClearOrDrop_whenConversionIsOnRecord() {
        PhoneStorageStateTestSupport.activate();
        for (String value : new String[] {"n/a", "905-", "604-555-1234 ext", "604-555-1234*", "604=555-1234",
                "604-555-1234 (mom)"}) {
            assertThat(converter.convertToDatabaseColumn(value)).as(value).isSameAs(value);
        }
    }
}
