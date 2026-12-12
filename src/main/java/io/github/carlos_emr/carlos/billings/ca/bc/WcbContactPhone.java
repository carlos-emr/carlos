/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneRoute;

/** Teleplan accepts only the North American area code and seven-digit subscriber number. */
public record WcbContactPhone(String area, String number) {
    /** Work-phone fields on a correction preserve the original fallback, including null. */
    public static WcbContactPhone read(String shown) {
        return split(shown, false);
    }

    /** The original home-phone form removed hyphens from the local field only. */
    public static WcbContactPhone home(String shown) {
        return split(shown, true);
    }

    private static WcbContactPhone split(String shown, boolean home) {
        var phone = PhoneColumn.number(shown);
        if (!phone.isNumber()) {
            phone = PhoneNumberParser.read(shown,
                    PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.FORM)).number();
        }
        if (!phone.isNumber()) {
            String local = home && shown != null ? shown.replace("-", "") : shown;
            return new WcbContactPhone(Misc.areaCode(shown), Misc.phoneNumber(local));
        }
        if ("1".equals(phone.countryCode()) && phone.localNumber().length() == 7) {
            return new WcbContactPhone(phone.areaCode(), phone.localNumber());
        }
        return new WcbContactPhone("", "");
    }
}
