/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The parts of the text that names a recipient of a message. */
@Tag("unit")
@Tag("messenger")
class ContactIdentifierUnitTest {

    @ParameterizedTest
    @CsvSource({"999998, 999998, 0, 0, 0", "999998-1, 999998, 1, 0, 0", "999998-1-145, 999998, 1, 145, 0",
            "999998-1-145-7, 999998, 1, 145, 7", "' 999998 - 1 - 145 - 7 ', 999998, 1, 145, 7"})
    void shouldReadEachPart_ofTheCompositeId(String text, String contact, int facility, int location, int group) {
        ContactIdentifier identifier = new ContactIdentifier();

        identifier.setCompositeId(text);

        assertThat(identifier.getContactId()).isEqualTo(contact);
        assertThat(identifier.getFacilityId()).isEqualTo(facility);
        assertThat(identifier.getClinicLocationNo()).isEqualTo(location);
        assertThat(identifier.getGroupId()).isEqualTo(group);
    }
}
