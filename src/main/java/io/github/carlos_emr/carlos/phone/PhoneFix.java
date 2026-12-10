/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * The clear typos the reader may fix, one at a time (spec "Fixing clear typos"). There is no
 * fix F: a value of zeros or {@code x} is a placeholder. No fix is applied before Task B3; until
 * then a value only a fix would read is refused.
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
    L
}
