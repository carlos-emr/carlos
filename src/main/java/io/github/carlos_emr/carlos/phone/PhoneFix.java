/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * The clear typos the reader may fix, one at a time (spec "Fixing clear typos"). There is no
 * fix F: a value of zeros or {@code x} is a placeholder. Each fix is tried by itself on the value
 * as rule 1 folded it, without the preference mark; its result must be one whole number by
 * rules 4 to 13; when two fixes would give different numbers neither is used, and when they
 * agree the earlier letter is named. Where each may be used is {@link #allowedOn}.
 */
public enum PhoneFix {
    /** {@code =}, {@code _} or a backtick between digits. */
    A,
    /** Extension spellings the reader does not read: {@code ex}, {@code loc}, {@code local}, brackets, {@code Ext #}. */
    B,
    /** One more group of 2 to 6 digits after a whole number grouped 3-3-4: an extension. */
    C,
    /** The international prefix {@code 00} read as {@code +}. */
    D,
    /** A trunk {@code 0} after a country code, without brackets. */
    E,
    /** A label that only repeats the field's kind ({@code T:}, {@code Fax:}). */
    G,
    /** The clinic's prefix left in front of a whole number in a patient's home phone. */
    H,
    /** Letters for digits in a toll-free number, by the telephone keypad. */
    I,
    /** As C, after ten digits written with no breaks. */
    J,
    /** A number written in its country's national style on a record in that country. */
    K,
    /** A Canadian area code in front of a whole number from the same province. */
    L;

    /**
     * The second fix table's "Fields" and "Routes" columns. A setter uses no fix, because it
     * cannot tell anyone what it changed. A, B, C, D, E, G and J are used on every other route
     * and in every kind of field (G drops the label of the field's own kind). I is never used in
     * a fax field. H is used only on the conversion and the add-patient form, in a patient's
     * number: the caller gives the clinic's prefix for the home phone only. K and L need the
     * record's country or the area code list and are kept off forms, where the person can type
     * the number right.
     *
     * @param route where the value comes from
     * @param kind the field's kind
     * @return whether this fix may be tried
     */
    public boolean allowedOn(PhoneRoute route, PhoneFieldKind kind) {
        if (route == PhoneRoute.SETTER) {
            return false;
        }
        boolean form = route == PhoneRoute.FORM || route == PhoneRoute.ADD_PATIENT_FORM;
        return switch (this) {
            case A, B, C, D, E, G, J -> true;
            case I -> kind != PhoneFieldKind.FAX;
            case H -> kind == PhoneFieldKind.PATIENT_PHONE
                    && (route == PhoneRoute.CONVERSION || route == PhoneRoute.ADD_PATIENT_FORM);
            case K, L -> !form;
        };
    }
}
