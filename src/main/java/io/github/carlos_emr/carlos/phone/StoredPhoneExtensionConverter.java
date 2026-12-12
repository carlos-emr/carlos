/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * The JPA converter on every separate extension column ({@code Contact.workPhoneExtension}):
 * it puts a readable extension in its stored form, one to ten ASCII digits, when Hibernate writes
 * the column or binds a query parameter against it. Reading from the database does nothing.
 *
 * <p>An extension column must not carry {@link StoredPhoneNumberConverter}: that one would read
 * a stored extension such as {@code 13101234} or {@code 6045551234} as a telephone number and
 * write {@code +13101234}, which is not an extension and fails the shape check at the next start.
 *
 * <p>The rule, in order, for {@link #convertToDatabaseColumn}:
 * <ol>
 *   <li>{@code null} and {@code ""} are returned as given;</li>
 *   <li>a value already of the stored extension shape is returned as given;</li>
 *   <li>a value holding {@code %} or {@code _} is returned as given: Hibernate 7.4.14 passes every
 *       {@code LIKE} pattern through the converter (Task B0, item 1a);</li>
 *   <li>until a conversion is on record ({@link PhoneStorageState#active()}), every value is
 *       returned as given;</li>
 *   <li>otherwise the value is read by {@link PhoneNumberParser#readExtension} on route
 *       {@link PhoneRoute#SETTER}, which uses no fix: digits read from it ({@code x22},
 *       {@code ext. 22}) are returned; anything else, a placeholder or text it cannot read, is
 *       returned as given, so the converter never clears a value nor drops part of one.</li>
 * </ol>
 */
@Converter
public final class StoredPhoneExtensionConverter implements AttributeConverter<String, String> {

    @Override
    public String convertToDatabaseColumn(String value) {
        if (value == null || value.isEmpty() || PhoneNumber.isStoredExtensionShape(value)
                || value.indexOf('%') >= 0 || value.indexOf('_') >= 0 || !PhoneStorageState.active()) {
            return value;
        }
        ExtensionReading reading = PhoneNumberParser.readExtension(value, PhoneRoute.SETTER);
        return reading.outcome() == PhoneReading.Outcome.NUMBER ? reading.digits() : value;
    }

    /** @return the column value unchanged */
    @Override
    public String convertToEntityAttribute(String stored) {
        return stored;
    }
}
