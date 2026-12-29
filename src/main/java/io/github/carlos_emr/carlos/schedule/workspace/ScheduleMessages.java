/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The CARLOS message bundle ({@code oscarResources}) for one locale, as the Schedule Workspace's
 * server-built labels and titles read it (#7452). A missing key gives the fallback rather than an
 * exception, so an untranslated label never fails a schedule.
 *
 * @since 2026-12-21
 */
public final class ScheduleMessages {

    private static final String BUNDLE = "oscarResources";
    private static final Pattern MARKUP = Pattern.compile("<[^>]*>");
    private static final Pattern CHARACTER_REFERENCE = Pattern.compile("&(#[xX]([0-9A-Fa-f]{1,6})|#([0-9]{1,7})|(amp|lt|gt|quot|apos|nbsp));");

    private final ResourceBundle bundle;

    private ScheduleMessages(ResourceBundle bundle) {
        this.bundle = bundle;
    }

    /**
     * @param locale the request locale; {@code null} for the default
     * @return the messages of that locale
     */
    public static ScheduleMessages of(Locale locale) {
        try {
            return new ScheduleMessages(ResourceBundle.getBundle(BUNDLE, locale == null ? Locale.getDefault() : locale));
        } catch (MissingResourceException noBundle) {
            return new ScheduleMessages(null);
        }
    }

    /**
     * @param key      the message key
     * @param fallback the text when the key is missing or blank
     * @return the message, trimmed, as plain text
     */
    public String get(String key, String fallback) {
        if (bundle == null) {
            return fallback;
        }
        try {
            String value = plainText(bundle.getString(key)).trim();
            return value.isEmpty() ? fallback : value;
        } catch (MissingResourceException missing) {
            return fallback;
        }
    }

    /**
     * A bundle message as plain text: tags removed (legacy labels underline their access key,
     * {@code <u>T</u>oday}) and character references decoded (some translations spell letters as
     * {@code &#X119;}). The result is text for the scripts' {@code textContent} and for the JSP's
     * encoder; it is never markup.
     *
     * @param message a bundle message
     * @return the message as plain text
     */
    static String plainText(String message) {
        if (message == null) {
            return "";
        }
        String text = MARKUP.matcher(message).replaceAll("");
        Matcher reference = CHARACTER_REFERENCE.matcher(text);
        StringBuilder decoded = new StringBuilder(text.length());
        while (reference.find()) {
            reference.appendReplacement(decoded, Matcher.quoteReplacement(decode(reference)));
        }
        reference.appendTail(decoded);
        return decoded.toString();
    }

    private static String decode(Matcher reference) {
        if (reference.group(4) != null) {
            return switch (reference.group(4)) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                default -> "\u00a0";
            };
        }
        int codePoint = reference.group(2) != null ? Integer.parseInt(reference.group(2), 16)
                : Integer.parseInt(reference.group(3));
        // A reference to nothing printable (a control character, a lone surrogate, past Unicode) is
        // left as it was rather than decoded into something the page should not hold.
        if (!Character.isValidCodePoint(codePoint) || Character.isISOControl(codePoint)
                || (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE)) {
            return reference.group();
        }
        return new String(Character.toChars(codePoint));
    }
}
