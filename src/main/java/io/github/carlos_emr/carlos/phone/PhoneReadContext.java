/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.util.Objects;

/**
 * What the reader is told about a value besides its text.
 *
 * @param kind the field's kind; never null
 * @param route where the value comes from; never null
 * @param recordRegion the record's own country, ISO 3166-1 alpha-2, or null when the record states none (fix K)
 * @param clinicPrefix the clinic's {@code phoneprefix}, given only for a patient's home phone (fix H), else null
 * @param localAreaCode the area code an operator gave a conversion run (decision 4), else null
 */
public record PhoneReadContext(PhoneFieldKind kind, PhoneRoute route, String recordRegion,
                               String clinicPrefix, String localAreaCode) {

    public PhoneReadContext {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(route, "route");
    }

    /** @return a context with no country, prefix or area code */
    public static PhoneReadContext of(PhoneFieldKind kind, PhoneRoute route) {
        return new PhoneReadContext(kind, route, null, null, null);
    }
}
