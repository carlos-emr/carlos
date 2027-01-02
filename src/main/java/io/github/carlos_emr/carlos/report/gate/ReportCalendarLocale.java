/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.Locale;
import java.util.Set;

import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Resolves calendar script language tokens against literal allowlists of shipped localization files
 * so report JSPs never interpolate dynamic script paths.
 *
 * @since 2027-01-01
 */
public final class ReportCalendarLocale {

    private static final String DEFAULT_CALENDAR_SCRIPT = "calendar-en.js";
    private static final Set<String> ALLOWED_CALENDAR_SCRIPTS = Set.of(
            "calendar-en.js",
            "calendar-es.js",
            "calendar-fr.js",
            "calendar-pl.js",
            "calendar-pt.js");
    private static final Set<String> ALLOWED_FLATPICKR_LANGS = Set.of("es", "fr", "pl", "pt");

    private ReportCalendarLocale() {
    }

    /**
     * Resolves the shipped JSCalendar localization filename for the given locale.
     *
     * @param locale Locale request locale, may be {@code null}
     * @return String allowlisted filename such as {@code calendar-en.js}
     */
    public static String calendarScript(Locale locale) {
        String configured = locale == null ? null : LocaleUtils.getMessage(locale, "global.javascript.calendar");
        if (configured != null && ALLOWED_CALENDAR_SCRIPTS.contains(configured.trim())) {
            return configured.trim();
        }
        return DEFAULT_CALENDAR_SCRIPT;
    }

    /**
     * Resolves the shipped Flatpickr localization code for the given locale.
     *
     * @param locale Locale request locale, may be {@code null}
     * @return String {@code "en"} or one of {@code "es"}, {@code "fr"}, {@code "pl"}, {@code "pt"}
     */
    public static String flatpickrLanguage(Locale locale) {
        if (locale == null || locale.getLanguage() == null) {
            return "en";
        }
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        return ALLOWED_FLATPICKR_LANGS.contains(language) ? language : "en";
    }
}
