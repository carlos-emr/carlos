/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

import io.github.carlos_emr.carlos.phone.PhoneNumber;

/**
 * What CARLOS puts in the Ontario CDS {@code phoneNumber} (text of up to 25 characters) and
 * {@code extension} (up to 5) elements. A value that does not {@link #fits} is not cut: the caller
 * carries it in the native record or the note instead.
 */
public final class CdsPhoneComposer {

    /** The longest {@code phoneNumber} text the CDS schema allows. */
    public static final int MAX_TEXT = 25;
    /** The longest {@code extension} the CDS schema allows. */
    public static final int MAX_EXTENSION = 5;

    private CdsPhoneComposer() {
    }

    /**
     * @param number the number; may be null
     * @return the readable form without the extension (an extension never goes inside
     *     {@code phoneNumber}); the text for unreadable text; empty for none
     */
    public static String phoneNumberText(PhoneNumber number) {
        return number == null ? "" : number.withoutExtension().toString();
    }

    /**
     * @param number the number; may be null
     * @return the extension digits, or empty
     */
    public static String extension(PhoneNumber number) {
        return number == null ? "" : number.extension();
    }

    /**
     * @param number the number; may be null
     * @return true when the text is at most {@value #MAX_TEXT} characters and the extension at most
     *     {@value #MAX_EXTENSION}
     */
    public static boolean fits(PhoneNumber number) {
        String text = phoneNumberText(number);
        return text.codePointCount(0, text.length()) <= MAX_TEXT && extension(number).length() <= MAX_EXTENSION;
    }
}
