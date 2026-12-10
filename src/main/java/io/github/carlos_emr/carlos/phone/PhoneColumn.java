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

    private PhoneColumn() {
    }

    /**
     * @param stored the column value; may be null
     * @return the readable form ({@code 604-555-1234 ext. 22}); unreadable text as stored; null for null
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

    /**
     * The value a setter stores for a contact column.
     *
     * <p>When nothing is stored and nothing is typed (null, blank, or a placeholder typed over
     * nothing) it stores what today's setter stores: null for a null argument, otherwise
     * {@code ""}. It never decides between NULL and {@code ''} any other way, because an entity
     * cannot tell a new row from a loaded one, and a kept NULL would fail an insert into a
     * {@code NOT NULL} column. Otherwise: {@code current} itself when {@link #unchanged}; else
     * what was typed, read on route {@code SETTER}: a number in the stored form, a placeholder as
     * {@code ""} (null for a null argument), and text that cannot be read exactly as typed.
     *
     * @param current the value the entity holds; may be null
     * @param typed the value given to the setter; may be null
     * @param kind the field's kind; {@link PhoneFieldKind#EXTENSION} is read as {@link #assignExtension}
     * @return the value to hold
     */
    public static String assign(String current, String typed, PhoneFieldKind kind) {
        if (kind == PhoneFieldKind.EXTENSION) {
            return assignExtension(current, typed);
        }
        if (isBlank(current) && readsEmpty(typed, kind)) {
            return typed == null ? null : "";
        }
        if (unchanged(current, typed, kind)) {
            return current;
        }
        PhoneReading reading = read(typed, kind);
        return switch (reading.outcome()) {
            case NUMBER -> reading.number().stored();
            case EMPTY -> typed == null ? null : "";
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
        if (isBlank(current) && readsEmpty(typed, PhoneFieldKind.EXTENSION)) {
            return typed == null ? null : "";
        }
        if (unchanged(current, typed, PhoneFieldKind.EXTENSION)) {
            return current;
        }
        ExtensionReading reading = PhoneNumberParser.readExtension(typed, PhoneRoute.SETTER);
        return switch (reading.outcome()) {
            case NUMBER -> reading.digits();
            case EMPTY -> typed == null ? null : "";
            case REFUSED -> typed;
        };
    }

    /**
     * The first rule of "Saving": a value the user did not change is not written. True when
     * {@code typed} equals what the getter showed for {@code current} once both are folded as
     * rule 1 folds them (a browser may trim a value or change its spaces and line breaks, so a
     * line break is taken as a space before the fold); or when both read as the same number with
     * the same extension; or when nothing is stored and {@code typed} is null or reads as empty.
     *
     * @param current the value the entity holds; may be null
     * @param typed the value given to the setter; may be null
     * @param kind the field's kind
     * @return true when {@code typed} is not a change
     */
    public static boolean unchanged(String current, String typed, PhoneFieldKind kind) {
        if (comparable(typed).equals(comparable(shown(current)))) {
            return true;
        }
        if (isBlank(current)) {
            return typed == null || readsEmpty(typed, kind);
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

    private static PhoneReading read(String value, PhoneFieldKind kind) {
        return PhoneNumberParser.read(value, PhoneReadContext.of(kind, PhoneRoute.SETTER));
    }

    private static boolean readsEmpty(String typed, PhoneFieldKind kind) {
        if (typed == null || typed.isBlank()) {
            return true;
        }
        PhoneReading.Outcome outcome = kind == PhoneFieldKind.EXTENSION
                ? PhoneNumberParser.readExtension(typed, PhoneRoute.SETTER).outcome()
                : read(typed, kind).outcome();
        return outcome == PhoneReading.Outcome.EMPTY;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** Rule 1's fold, after taking each CR and LF as a space; empty for null. */
    private static String comparable(String value) {
        if (value == null) {
            return "";
        }
        return PhoneNumberParser.fold(value.replace('\r', ' ').replace('\n', ' '));
    }
}
