/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.util.Locale;

/** Why a value was refused. Each reason names its message in the bundle. */
public enum PhoneRefusal {
    /** Seven digits written as a local number. */
    AREA_CODE_NEEDED,
    /** Only number characters, but not ten digits ({@link PhoneReading#digitCount()} has the count). */
    DIGIT_COUNT,
    /** A number with other text beside it. */
    NOTE_BESIDE_NUMBER,
    /** Two numbers, or a number and digits shaped like another one. */
    MORE_THAN_ONE_NUMBER,
    /** Anything else that is not one whole number. */
    NOT_A_NUMBER,
    /** An extension box holding something other than 1 to 10 digits. */
    EXTENSION_NOT_DIGITS,
    /** A number's own extension disagrees with its Ext box (the form check). */
    EXTENSION_CONFLICT,
    /** Two numbers in one post marked preferred (the form check). */
    TWO_PREFERRED;

    /** @return the bundle key, {@code phone.error.} and the name in camel case ({@code phone.error.areaCodeNeeded}) */
    public String messageKey() {
        StringBuilder key = new StringBuilder("phone.error.");
        boolean upper = false;
        for (char c : name().toLowerCase(Locale.ROOT).toCharArray()) {
            if (c == '_') {
                upper = true;
            } else {
                key.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return key.toString();
    }
}
