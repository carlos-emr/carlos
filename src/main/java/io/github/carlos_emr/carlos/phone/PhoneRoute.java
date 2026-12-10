/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * Where a value comes from. The route decides which typo fixes may be used ({@link PhoneFix#allowedOn}) and
 * whether an operator's area code may complete seven digits (the conversion only).
 */
public enum PhoneRoute {
    /** A form a person typed into; refused values are shown back with the reason. */
    FORM,
    /** The add-patient form, which knows the clinic prefix it put in the home phone box. */
    ADD_PATIENT_FORM,
    /** REST, HL7, the eForm endpoint: never refused for format. */
    MACHINE,
    /** The CDS import. */
    CDS_IMPORT,
    /** The one-time conversion of stored values. */
    CONVERSION,
    /**
     * An entity setter: rules 1 and 3 to 13 only, with no preference mark, no fix and no area
     * code, because a setter cannot tell anyone what it changed.
     */
    SETTER
}
