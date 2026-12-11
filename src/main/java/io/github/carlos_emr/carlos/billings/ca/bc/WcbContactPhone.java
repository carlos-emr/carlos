/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc;

import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneRoute;

/** Teleplan accepts only the North American area code and seven-digit subscriber number. */
public record WcbContactPhone(String area, String number) {
    public static WcbContactPhone read(String shown) {
        var phone = PhoneColumn.number(shown);
        if (!phone.isNumber()) {
            phone = PhoneNumberParser.read(shown,
                    PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.FORM)).number();
        }
        if ("1".equals(phone.countryCode()) && phone.localNumber().length() == 7) {
            return new WcbContactPhone(phone.areaCode(), phone.localNumber());
        }
        return new WcbContactPhone("", "");
    }
}
