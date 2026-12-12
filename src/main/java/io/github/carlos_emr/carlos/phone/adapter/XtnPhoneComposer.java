/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

import ca.uhn.hl7v2.model.DataTypeException;
import ca.uhn.hl7v2.model.v26.datatype.XTN;
import io.github.carlos_emr.carlos.phone.PhoneNumber;

/** Writes a {@link PhoneNumber} into an HL7 v2.6 {@code XTN}. */
public final class XtnPhoneComposer {

    private XtnPhoneComposer() {
    }

    /**
     * Fills component 12 (unformatted telephone number): the readable form for a number, the text
     * for unreadable text, nothing for an empty or null value. HL7 has withdrawn component 1, and a
     * number the structured components 5 to 8 cannot hold in full (an extension over five digits)
     * still fits here.
     *
     * @param xtn the field to fill
     * @param number the number; may be null
     * @throws DataTypeException when HAPI refuses the value
     */
    public static void fillUnformatted(XTN xtn, PhoneNumber number) throws DataTypeException {
        if (number == null || number.isEmpty()) {
            return;
        }
        xtn.getUnformattedTelephoneNumber().setValue(number.toString());
    }
}
