/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * What an entity's contact-column getter and setter do, in one place, so every mapped entity
 * behaves the same (spec "Where stored becomes shown" and "Saving").
 *
 * <p>The getter shows the readable form ({@link #shown}); the setter keeps the stored value when
 * the user did not change it and otherwise reads what was typed on route {@link PhoneRoute#SETTER}
 * ({@link #assign}, {@link #assignExtension}). A setter uses no typo fix, no preference mark and
 * no area code: it cannot tell anyone what it changed, so a fix is made where it is shown or
 * logged (the form check, a machine route, the conversion), never here.
 */
public final class PhoneColumn {

    /** An audit snapshot displays stored numbers and preserves every other value, including database NULL. */
    public static String historyValue(String stored) {
        return PhoneNumber.isStoredShape(stored) ? shown(stored) : stored;
    }

    private PhoneColumn() {
    }

    /**
     * @param stored the column value; may be null
     * @return the readable form ({@code 604-555-1234 ext. 22}), unreadable text as stored,
     *         an empty string for blank text, or null for null
     */
    public static String shown(String stored) {
        return stored == null ? null : PhoneNumber.fromStored(stored).toString();
    }

    /**
     * @param stored the column value; may be null
     * @return the number object; {@link PhoneNumber#empty()} for null or empty
     */
    public static PhoneNumber number(String stored) {
        return PhoneNumber.fromStored(stored);
    }

    /** Combine a stored patient number and its separate extension for a reader. */
    public static PhoneNumber withPatientExtension(PhoneNumber number, String extension) {
        if (!number.isNumber() && extension != null && !extension.isBlank()) {
            PhoneReading reading = read(number.stored(), PhoneFieldKind.PATIENT_PHONE);
            if (reading.outcome() == PhoneReading.Outcome.NUMBER) number = reading.number();
        }
        return number.withFieldExtension(extension);
    }

    /**
     * The value a setter stores for a contact column.
     *
     * <p>Explicit null arguments store null. Other unchanged values keep {@code current},
     * including the original text of a whitespace-only value. An explicit empty value over NULL
     * still stores {@code ""} so new rows can be inserted into {@code NOT NULL} columns. Changed
     * values are read on route {@code SETTER}. A number uses its stored form, blanks and
     * placeholders become {@code ""}, and unreadable text is kept exactly as typed.
     *
     * @param current the value the entity holds; may be null
     * @param typed the value given to the setter; may be null
     * @param kind the field's kind; {@link PhoneFieldKind#EXTENSION} is read as {@link #assignExtension}
     * @return the value to hold
     */
    public static String assign(String current, String typed, PhoneFieldKind kind) {
        if (typed == null) {
            return null;
        }
        if (unchanged(current, typed, kind)) {
            return current == null ? "" : current;
        }
        if (typed.isBlank()) {
            return "";
        }
        if (kind == PhoneFieldKind.EXTENSION) {
            ExtensionReading reading = PhoneNumberParser.readExtension(typed, PhoneRoute.SETTER);
            return switch (reading.outcome()) {
                case NUMBER -> reading.digits();
                case EMPTY -> "";
                case REFUSED -> typed;
            };
        }
        PhoneReading reading = read(typed, kind);
        return switch (reading.outcome()) {
            case NUMBER -> reading.number().stored();
            case EMPTY -> "";
            case REFUSED -> typed;
        };
    }

    /**
     * {@link #assign} for a separate extension field, over
     * {@link PhoneNumberParser#readExtension} on route {@code SETTER}, which applies no fix:
     * {@code x22} and {@code ext. 22} give {@code 22}; anything it cannot read is kept as typed.
     *
     * @param current the value the entity holds; may be null
     * @param typed the value given to the setter; may be null
     * @return the value to hold
     */
    public static String assignExtension(String current, String typed) {
        return assign(current, typed, PhoneFieldKind.EXTENSION);
    }

    /** Assign a value under its row's key. A newly classified key has no previous contact value. */
    public static String assignKeyValue(String table, String key, String current, String typed) {
        PhoneFieldKind kind = PhoneFields.contactKeyKind(table, key);
        if (kind == null) {
            return typed;
        }
        return kind == PhoneFieldKind.EXTENSION ? assignExtension(current, typed) : assign(current, typed, kind);
    }

    /** Show only number keys in readable form. Extensions and unrelated values retain their spelling. */
    public static String shownKeyValue(String table, String key, String stored) {
        PhoneFieldKind kind = PhoneFields.contactKeyKind(table, key);
        return kind == null || kind == PhoneFieldKind.EXTENSION ? stored : shown(stored);
    }

    /** A key holding an extension, setting or free text has no standalone phone number. */
    public static PhoneNumber numberForKey(String table, String key, String stored) {
        PhoneFieldKind kind = PhoneFields.contactKeyKind(table, key);
        return kind == null || kind == PhoneFieldKind.EXTENSION ? PhoneNumber.empty() : number(stored);
    }

    /**
     * The first rule of "Saving": a value the user did not change is not written. True when
     * {@code typed} equals what the getter showed for {@code current} once both are folded as
     * rule 1 folds them (a browser may trim a value or change its spaces and line breaks, so a
     * line break is taken as a space before the fold); or when both read as the same number with
     * the same extension; or when the column is null or empty and {@code typed} is null or reads
     * as empty.
     *
     * @param current the value the entity holds; may be null
     * @param typed the value given to the setter; may be null
     * @param kind the field's kind
     * @return true when {@code typed} is not a change
     */
    public static boolean unchanged(String current, String typed, PhoneFieldKind kind) {
        if (typed == null) {
            return isEmpty(current);
        }
        String displayed = kind == PhoneFieldKind.EXTENSION ? current : shown(current);
        if (comparable(typed).equals(comparable(displayed))) {
            return true;
        }
        if (isEmpty(current)) {
            return readsEmpty(typed, kind);
        }
        if (kind == PhoneFieldKind.EXTENSION) {
            ExtensionReading was = PhoneNumberParser.readExtension(current, PhoneRoute.SETTER);
            ExtensionReading now = PhoneNumberParser.readExtension(typed, PhoneRoute.SETTER);
            return was.outcome() == PhoneReading.Outcome.NUMBER && now.outcome() == PhoneReading.Outcome.NUMBER
                    && was.digits().equals(now.digits());
        }
        PhoneReading was = read(current, kind);
        PhoneReading now = read(typed, kind);
        return was.outcome() == PhoneReading.Outcome.NUMBER && now.outcome() == PhoneReading.Outcome.NUMBER
                && was.number().sameNumberAndExtensionAs(now.number());
    }

    /** Single-line HTML inputs remove line endings from their initial value before submitting it. */
    static boolean unchangedOnForm(String shown, String posted, PhoneFieldKind kind) {
        if (shown != null && posted != null && (shown.indexOf('\r') >= 0 || shown.indexOf('\n') >= 0)
                && comparable(shown.replace("\r", "").replace("\n", "")).equals(comparable(posted))) {
            return true;
        }
        return unchanged(shown, posted, kind);
    }

    private static PhoneReading read(String value, PhoneFieldKind kind) {
        return PhoneNumberParser.read(value, PhoneReadContext.of(kind, PhoneRoute.SETTER));
    }

    private static boolean readsEmpty(String typed, PhoneFieldKind kind) {
        PhoneReading.Outcome outcome = kind == PhoneFieldKind.EXTENSION
                ? PhoneNumberParser.readExtension(typed, PhoneRoute.SETTER).outcome()
                : read(typed, kind).outcome();
        return outcome == PhoneReading.Outcome.EMPTY;
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    /** Rule 1's fold after treating CR and LF as spaces, with null and blank values folded to empty. */
    private static String comparable(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return PhoneNumberParser.fold(value.replace('\r', ' ').replace('\n', ' '));
    }
}
