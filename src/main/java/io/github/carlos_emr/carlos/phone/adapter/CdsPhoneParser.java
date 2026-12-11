/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRoute;

/** Chooses the text to read from the phone elements of a CDS import. */
public final class CdsPhoneParser {

    private static final PhoneReadContext CONTEXT =
            PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.CDS_IMPORT);

    private CdsPhoneParser() {
    }

    /**
     * The outcome of {@link #typedValue}.
     *
     * @param value the raw text to read through the intake (not a stored form); empty when nothing is kept
     * @param partsDisagree true when the parts do not fit together: the area code and a number with its
     *     own, different area code, or an exchange with a number that is not four digits. Nothing is
     *     kept and the caller puts the parts, as received, in the notes
     */
    public record CdsTyped(String value, boolean partsDisagree) {
    }

    /**
     * One text is the value. Otherwise, when {@code number} reads alone as a whole number, it is the
     * value if its own area code equals {@code areaCode} (the area code was sent twice) and nothing
     * is kept if it differs (two area codes are never fixed). Otherwise the parts are joined as
     * written ({@code area-exchange-number}); an exchange needs a four-digit {@code number}
     * (the CDS schema's shape, as in {@code CdsPhoneComponents.combine}), and any other number with
     * an exchange makes the parts disagree.
     *
     * @param phoneNumberText the CDS {@code phoneNumber} text; may be null
     * @param areaCode the {@code areaCode} part; may be null
     * @param number the {@code number} part; may be null
     * @param exchange the {@code exchange} part; may be null
     * @return the value and whether the parts disagree
     */
    public static CdsTyped typedValue(String phoneNumberText, String areaCode, String number, String exchange) {
        if (!blank(phoneNumberText)) {
            return new CdsTyped(phoneNumberText, false);
        }
        if (blank(number)) {
            return new CdsTyped("", false);
        }
        if (!blank(exchange) && !number.replaceAll("[^0-9]", "").matches("[0-9]{4}")) {
            return new CdsTyped("", true);
        }
        String area = blank(areaCode) ? "" : areaCode.strip();
        PhoneReading alone = PhoneNumberParser.read(number, CONTEXT);
        if (alone.outcome() == PhoneReading.Outcome.NUMBER && !alone.number().areaCode().isEmpty()) {
            if (area.isEmpty() || area.equals(alone.number().areaCode())) {
                return new CdsTyped(number, false);
            }
            return new CdsTyped("", true);
        }
        StringBuilder joined = new StringBuilder(area);
        for (String part : new String[] {exchange, number}) {
            if (!blank(part)) {
                if (joined.length() > 0) {
                    joined.append('-');
                }
                joined.append(part.strip());
            }
        }
        return new CdsTyped(joined.toString(), false);
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
