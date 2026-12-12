/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/** A read-only wire view, including charts that have not undergone the conversion. */
public final class PhoneWire {
    private PhoneWire() {}

    private static PhoneReading read(String value) {
        return PhoneNumberParser.read(value, PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.FORM));
    }

    /** Never send the preference marker in a telephone field. Leave unparseable text intact. */
    public static PhoneNumber number(String value) {
        var stored = PhoneColumn.number(value);
        if (stored.isNumber() || stored.isEmpty()) return stored;
        var result = read(value);
        if (result.outcome() == PhoneReading.Outcome.NUMBER && result.fix() == null) return result.number();
        return stored;
    }

    public static String shown(String value) {
        return value == null ? null : number(value).toString();
    }

    /** A stored setting, even an explicit clear, overrides legacy marks. */
    public static String preferred(String setting, String home, String work, String cell) {
        if (setting != null) return setting;
        String selected = null;
        String[] values = {home, work, cell};
        String[] names = {"home", "work", "cell"};
        for (int i = 0; i < values.length; i++) {
            if (values[i] != null && values[i].contains("*") && read(values[i]).markedPreferred()) {
                if (selected != null) return null;
                selected = names[i];
            }
        }
        return selected;
    }
}
