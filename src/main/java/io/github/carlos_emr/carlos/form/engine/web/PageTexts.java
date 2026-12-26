/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** The engine's own wording. A language that CARLOS does not have is English, never the language of the server. */
final class PageTexts {
    static final String PREFIX = "form.engine.";
    private static final ResourceBundle.Control EXACT = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    /** Request attribute with the text that ends a printed page. */
    static final String CONFIDENTIALITY = "confidentiality";

    private PageTexts() { }

    /** Statement of the clinic for the end of a printed page, empty when it has set none. */
    static String confidentiality() {
        String statement = CarlosProperties.getConfidentialityStatement();
        return statement == null ? "" : statement.strip();
    }

    static ResourceBundle bundle(Locale locale) {
        try {
            return ResourceBundle.getBundle(LocaleUtils.BASE_NAME, locale, EXACT);
        } catch (MissingResourceException unknown) {
            return ResourceBundle.getBundle(LocaleUtils.BASE_NAME, Locale.ENGLISH, EXACT);
        }
    }

    /** Language of a page for this user. It is one that CARLOS has texts for, so the page names the language it really is in. */
    static Locale locale(LoggedInInfo user, HttpServletRequest request) {
        Locale chosen = user == null || user.getLocale() == null ? request.getLocale() : user.getLocale();
        Locale found = bundle(chosen).getLocale();
        return found.getLanguage().isEmpty() ? Locale.ENGLISH : found;
    }
}
