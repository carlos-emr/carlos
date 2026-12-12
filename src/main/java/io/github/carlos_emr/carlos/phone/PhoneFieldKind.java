/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * What kind of field a value is read for. A patient's home, work or cell number may carry a
 * preference mark; a fax number never has an area code added nor letters read as digits; an
 * extension field holds digits only (read by {@link PhoneNumberParser#readExtension}).
 */
public enum PhoneFieldKind {
    /** A phone number of a provider, a contact, a clinic or any record other than a patient. */
    PHONE,
    /** A fax number. */
    FAX,
    /** A patient's home, work or cell number, which may carry one {@code *} as a preference mark. */
    PATIENT_PHONE,
    /** A separate extension box. */
    EXTENSION
}
