/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

import io.github.carlos_emr.carlos.phone.PhoneNumber;

/** What CARLOS puts in a FHIR {@code ContactPoint} for a phone or fax number. */
public final class ContactPointPhoneComposer {

    private ContactPointPhoneComposer() {
    }

    /**
     * @param number the number; may be null
     * @return the readable form for a number, the text for unreadable text (FHIR allows a value
     *     that is not a tightly formatted number), empty for none
     */
    public static String value(PhoneNumber number) {
        return number == null ? "" : number.toString();
    }

    /**
     * @param preferred whether this is the patient's preferred number
     * @return 1 for the preferred number, otherwise null so the element is left out
     */
    public static Integer rank(boolean preferred) {
        return preferred ? Integer.valueOf(1) : null;
    }
}
