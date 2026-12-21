/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * The CARLOS message bundle ({@code oscarResources}) for one locale, as the Schedule Workspace's
 * server-built labels and titles read it (#7452). A missing key gives the fallback rather than an
 * exception, so an untranslated label never fails a schedule.
 *
 * @since 2026-12-21
 */
public final class ScheduleMessages {

    private static final String BUNDLE = "oscarResources";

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
     * @return the trimmed message
     */
    public String get(String key, String fallback) {
        if (bundle == null) {
            return fallback;
        }
        try {
            String value = bundle.getString(key).trim();
            return value.isEmpty() ? fallback : value;
        } catch (MissingResourceException missing) {
            return fallback;
        }
    }
}
