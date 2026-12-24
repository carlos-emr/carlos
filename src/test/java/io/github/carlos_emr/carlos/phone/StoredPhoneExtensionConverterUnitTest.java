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
@DisplayName("StoredPhoneExtensionConverter")
@ResourceLock(PhoneStorageStateTestSupport.LOCK)
class StoredPhoneExtensionConverterUnitTest {

    private final StoredPhoneExtensionConverter converter = new StoredPhoneExtensionConverter();

    @AfterEach
    void resetState() {
        PhoneStorageStateTestSupport.reset();
    }

    @Test
    void shouldKeepStoredExtensions_whenConversionIsOnRecord() {
        PhoneStorageStateTestSupport.activate();
        // A telephone-shaped extension is still an extension here; the number converter would make it +1....
        for (String value : new String[] {"13101234", "22", "6045551234"}) {
            assertThat(converter.convertToDatabaseColumn(value)).as(value).isSameAs(value);
        }
    }

    @Test
    void shouldStoreDigits_whenLabelledExtensionIsWritten() {
        PhoneStorageStateTestSupport.activate();
        assertThat(converter.convertToDatabaseColumn("x22")).isEqualTo("22");
        assertThat(converter.convertToDatabaseColumn("ext. 22")).isEqualTo("22");
    }

    @Test
    void shouldNeverClearOrDrop_whenConversionIsOnRecord() {
        PhoneStorageStateTestSupport.activate();
        for (String value : new String[] {"ext", "22 (desk)", "%22%"}) {
            assertThat(converter.convertToDatabaseColumn(value)).as(value).isSameAs(value);
        }
    }

    @Test
    void shouldPassEveryValueThrough_whenNoConversionIsOnRecord() {
        PhoneStorageStateTestSupport.reset();
        for (String value : Arrays.asList("x22", "ext. 22", "22", null, "")) {
            assertThat(converter.convertToDatabaseColumn(value)).as("%s", value).isSameAs(value);
            assertThat(converter.convertToEntityAttribute(value)).as("%s", value).isSameAs(value);
        }
    }
}
