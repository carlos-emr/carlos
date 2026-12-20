/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * The JPA converter on every contact column: it puts a readable number in the stored form when
 * Hibernate writes the column or binds a query parameter against it (spec "Where stored becomes
 * shown"). Reading from the database does nothing; the entity's getter makes the readable form.
 *
 * <p>The rule, in order, for {@link #convertToDatabaseColumn}:
 * <ol>
 *   <li>{@code null} and {@code ""} are returned as given;</li>
 *   <li>a value already of the stored shape is returned as given;</li>
 *   <li>a value holding {@code %} or {@code _} is returned as given. Hibernate 7.4.14 passes every
 *       {@code LIKE} pattern through the converter, as a parameter, a literal or a Criteria
 *       argument alike (Task B0, item 1a). Reading {@code %604-555%} as a number would break the
 *       search, and a typed {@code 604_555_1234} is a fix-A typo that only a form or a machine
 *       route may fix, where it can be shown or logged;</li>
 *   <li>until a conversion is on record ({@link PhoneStorageState#active()}), every value is
 *       returned as given, so no legacy value is rewritten without its original archived;</li>
 *   <li>otherwise the value is read as a phone number on route {@link PhoneRoute#SETTER}, which
 *       uses no fix, no preference mark and no area code. Only a number read with nothing dropped
 *       on the way is returned in the stored form. Everything else, a placeholder, a cut-off label
 *       or text that cannot be read, is returned as given: the converter never clears a value and
 *       never drops anything from one, because it cannot tell anyone what it changed.</li>
 * </ol>
 *
 * <p>Not auto-applied: it is named on each contact column ({@code PhoneMappingPolicyUnitTest}).
 * Key/value stores have no converter: the entity reads the value where key and value meet.
 */
@Converter
public final class StoredPhoneNumberConverter implements AttributeConverter<String, String> {

    private static final PhoneReadContext SETTER =
            PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.SETTER);

    @Override
    public String convertToDatabaseColumn(String value) {
        if (value == null || value.isEmpty() || PhoneNumber.isStoredShape(value)
                || value.indexOf('%') >= 0 || value.indexOf('_') >= 0 || !PhoneStorageState.active()) {
            return value;
        }
        PhoneReading reading = PhoneNumberParser.read(value, SETTER);
        if (reading.outcome() == PhoneReading.Outcome.NUMBER && !reading.leftoverDropped()) {
            return reading.number().stored();
        }
        return value;
    }

    /** @return the column value unchanged */
    @Override
    public String convertToEntityAttribute(String stored) {
        return stored;
    }
}
