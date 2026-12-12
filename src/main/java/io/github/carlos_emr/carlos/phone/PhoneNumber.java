/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.Phonenumber;
import java.util.regex.Pattern;

/**
 * A phone or fax number as read from a stored column: E.164 with an optional RFC 3966
 * extension ({@code +16045551234;ext=22}), or text CARLOS cannot read as a number, or nothing.
 *
 * <p>Instances are immutable and made only by {@link #fromStored(String)} and {@link #empty()}.
 * Reading a stored value never throws and never calls the library; only the forms that need
 * country data for a number outside North America ({@link #toString()}, {@link #international()},
 * {@link #rfc3966()}, {@link #countryCode()}, {@link #localNumber()}) do, and each falls back to
 * the stored text if the library cannot help. Text typed by a user is read by the parser, not here.
 *
 * <p>Unreadable text is never rewritten: {@link #stored()} and {@link #toString()} give it back
 * exactly as it was stored.
 */
public final class PhoneNumber {

    /**
     * The stored grammar's source, unanchored: ASCII digits only. The one definition, shared with
     * the SQL shape test of {@link PhoneStorageCheck} (anchored there), so Java and SQL cannot drift.
     */
    static final String STORED_SHAPE =
            "\\+(?:1[2-9][0-9]{2}[2-9][0-9]{6}|1310[0-9]{4}|[2-9][0-9]{6,14})(?:;ext=[0-9]{1,10})?";

    /** The stored form of a separate extension field: one to ten ASCII digits. */
    static final String STORED_EXTENSION_SHAPE = "[0-9]{1,10}";

    /** The stored grammar: ASCII digits only, the whole string. */
    private static final Pattern STORED_PATTERN = Pattern.compile(STORED_SHAPE);

    /** The stored form of an extension field, the whole string. */
    private static final Pattern STORED_EXTENSION = Pattern.compile(STORED_EXTENSION_SHAPE);

    private static final String EXT_MARK = ";ext=";
    private static final String EXT_SPELLING = " ext. ";

    private static final PhoneNumber EMPTY = new PhoneNumber("");

    private final String stored;
    private final boolean blank;
    private final boolean number;
    private final String e164;
    private final String extension;
    /**
     * The shown form, worked out once. Racy but safe: {@link Shown} has only final fields, and a
     * second computation gives an equal value.
     */
    private Shown shown;

    /** What {@link #toString()} returns, and whether that is the stored text because the readable form did not read back. */
    private record Shown(String text, boolean asStored) {
    }

    private PhoneNumber(String text) {
        this.stored = text == null ? "" : text;
        this.blank = this.stored.isBlank();
        this.number = !blank && isStoredShape(this.stored);
        if (number) {
            int mark = this.stored.indexOf(EXT_MARK);
            this.e164 = mark < 0 ? this.stored : this.stored.substring(0, mark);
            this.extension = mark < 0 ? "" : this.stored.substring(mark + EXT_MARK.length());
        } else {
            this.e164 = "";
            this.extension = "";
        }
    }

    /**
     * Reads a value from a stored column. Never calls the library and never throws.
     *
     * @param stored the column value; may be null
     * @return a number, unreadable text or the empty value
     */
    public static PhoneNumber fromStored(String stored) {
        return stored == null || stored.isEmpty() ? EMPTY : new PhoneNumber(stored);
    }

    /** @return the value for no number */
    public static PhoneNumber empty() {
        return EMPTY;
    }

    /**
     * Whether the whole text has the stored shape: E.164 in a North American or generic range,
     * then an optional {@code ;ext=} of up to ten digits. ASCII digits only.
     *
     * @param text any text; may be null
     * @return true when the text is exactly a stored number
     */
    public static boolean isStoredShape(String text) {
        return text != null && STORED_PATTERN.matcher(text).matches();
    }

    /**
     * Whether the whole text is a stored extension field: one to ten ASCII digits.
     *
     * @param text any text; may be null
     * @return true when the text is exactly a stored extension
     */
    static boolean isStoredExtensionShape(String text) {
        return text != null && STORED_EXTENSION.matcher(text).matches();
    }

    /** @return true for null, empty or blank text */
    public boolean isEmpty() {
        return blank;
    }

    /** @return true when the text has the stored shape */
    public boolean isNumber() {
        return number;
    }

    /** @return true when the text is neither empty nor a stored number */
    public boolean isUnreadable() {
        return !blank && !number;
    }

    /** @return true for a stored number whose readable form would not be read back as it is */
    public boolean isShownAsStored() {
        return number && shown().asStored();
    }

    /** @return the text given to {@link #fromStored(String)}, unchanged; empty for null */
    public String stored() {
        return stored;
    }

    /**
     * @return the readable form ({@code 604-555-1234 ext. 22}); empty when blank; the stored text when the readable
     *     form would not read back; the text itself when it is unreadable
     */
    @Override
    public String toString() {
        if (blank) {
            return "";
        }
        if (!number) {
            return stored;
        }
        return shown().text();
    }

    private Shown shown() {
        Shown result = shown;
        if (result == null) {
            String readable = readable();
            result = PhoneNumberParser.readsBackAs(readable, stored)
                    ? new Shown(readable, false) : new Shown(stored, true);
            shown = result;
        }
        return result;
    }

    /** @return {@code +16045551234}, or empty unless this is a number */
    public String e164() {
        return e164;
    }

    /** @return {@code +1 604-555-1234 ext. 22}, or the stored text unless this is a number */
    public String international() {
        if (!number) {
            return stored;
        }
        if (isNorthAmerican()) {
            return "+1 " + northAmericanLocal() + withExtensionText();
        }
        return libraryInternational();
    }

    /** @return {@code tel:+1-604-555-1234;ext=22}, or empty unless this is a number */
    public String rfc3966() {
        if (!number) {
            return "";
        }
        if (isNorthAmerican()) {
            return "tel:+1-" + northAmericanLocal() + (extension.isEmpty() ? "" : EXT_MARK + extension);
        }
        try {
            return PhoneNumberUtil.getInstance().format(parse(), PhoneNumberFormat.RFC3966)
                    + (extension.isEmpty() ? "" : EXT_MARK + extension);
        } catch (RuntimeException | NumberParseException e) {
            return "tel:" + stored;
        }
    }

    /**
     * @return the digits to dial from North America, never the extension: ten digits, seven for a
     *     310 number, {@code 011} and the full number elsewhere; empty unless this is a number
     */
    public String dialDigits() {
        if (!number) {
            return "";
        }
        if (isNorthAmerican()) {
            return e164.substring(2);
        }
        return "011" + e164.substring(1);
    }

    /** @return {@code 1} for North America, the library's country code elsewhere, else empty */
    public String countryCode() {
        if (!number) {
            return "";
        }
        if (isNorthAmerican()) {
            return "1";
        }
        try {
            return Integer.toString(parse().getCountryCode());
        } catch (RuntimeException | NumberParseException e) {
            return "";
        }
    }

    /** @return {@code 604}; empty for a 310 number, outside North America and unless a number */
    public String areaCode() {
        return hasAreaCode() ? e164.substring(2, 5) : "";
    }

    /** @return {@code 5551234}: the number without country and area code; empty unless a number */
    public String localNumber() {
        if (!number) {
            return "";
        }
        if (isNorthAmerican()) {
            return hasAreaCode() ? e164.substring(5) : e164.substring(2);
        }
        try {
            return PhoneNumberUtil.getInstance().getNationalSignificantNumber(parse());
        } catch (RuntimeException | NumberParseException e) {
            return "";
        }
    }

    /** @return the extension digits with leading zeros kept, or empty */
    public String extension() {
        return extension;
    }

    /**
     * @return every ASCII digit of the stored text, in order, for search and for unreadable text
     */
    public String digits() {
        StringBuilder out = new StringBuilder(stored.length());
        for (int i = 0; i < stored.length(); i++) {
            char c = stored.charAt(i);
            if (c >= '0' && c <= '9') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** @return this number without its extension; this value when it has none or is not a number */
    public PhoneNumber withoutExtension() {
        return number && !extension.isEmpty() ? new PhoneNumber(e164) : this;
    }

    /**
     * Adds the extension a form keeps in a separate field. The number's own extension wins; a
     * blank or non-digit field (or one over ten digits) adds nothing.
     *
     * @param extensionField the separate extension text; may be null
     * @return this number with the field's extension, or this value
     */
    public PhoneNumber withFieldExtension(String extensionField) {
        if (!number || !extension.isEmpty() || extensionField == null) {
            return this;
        }
        String field = extensionField.strip();
        if (field.isEmpty() || field.length() > 10) {
            return this;
        }
        for (int i = 0; i < field.length(); i++) {
            char c = field.charAt(i);
            if (c < '0' || c > '9') {
                return this;
            }
        }
        return new PhoneNumber(e164 + EXT_MARK + field);
    }

    /**
     * Whether both are the same telephone number, ignoring extensions. Two numbers compare by
     * E.164; unreadable text compares by digits, ignoring a leading 1 before ten digits. Empty
     * equals nothing, itself included.
     *
     * @param other the value to compare with; may be null
     * @return true when they are the same number
     */
    public boolean sameNumberAs(PhoneNumber other) {
        if (other == null || blank || other.blank) {
            return false;
        }
        if (number && other.number) {
            return e164.equals(other.e164);
        }
        String mine = comparableDigits();
        return !mine.isEmpty() && mine.equals(other.comparableDigits());
    }

    /**
     * @param other the value to compare with; may be null
     * @return true when {@link #sameNumberAs} and both extensions are equal
     */
    public boolean sameNumberAndExtensionAs(PhoneNumber other) {
        return sameNumberAs(other) && extension.equals(other.extension);
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof PhoneNumber p && stored.equals(p.stored));
    }

    @Override
    public int hashCode() {
        return stored.hashCode();
    }

    private String comparableDigits() {
        String d = number ? digits(withoutExtension()) : digits();
        return d.length() == 11 && d.charAt(0) == '1' ? d.substring(1) : d;
    }

    private static String digits(PhoneNumber n) {
        return n.digits();
    }

    private boolean isNorthAmerican() {
        return number && e164.startsWith("+1");
    }

    /** A 310 number has seven digits after the country code and no area code. */
    private boolean hasAreaCode() {
        return isNorthAmerican() && e164.length() == 12;
    }

    private String northAmericanLocal() {
        return hasAreaCode()
                ? e164.substring(2, 5) + "-" + e164.substring(5, 8) + "-" + e164.substring(8)
                : e164.substring(2, 5) + "-" + e164.substring(5);
    }

    private String withExtensionText() {
        return extension.isEmpty() ? "" : EXT_SPELLING + extension;
    }

    private String readable() {
        return isNorthAmerican() ? northAmericanLocal() + withExtensionText() : libraryInternational();
    }

    /** The library's international form without its extension, then CARLOS's own extension spelling. */
    private String libraryInternational() {
        try {
            Phonenumber.PhoneNumber parsed = parse();
            return PhoneNumberUtil.getInstance().format(parsed, PhoneNumberFormat.INTERNATIONAL)
                    + withExtensionText();
        } catch (RuntimeException | NumberParseException e) {
            return stored;
        }
    }

    /** The number part only: the library's extension spelling varies by country, so it is not used. */
    private Phonenumber.PhoneNumber parse() throws NumberParseException {
        return PhoneNumberUtil.getInstance().parse(e164, "ZZ");
    }
}
