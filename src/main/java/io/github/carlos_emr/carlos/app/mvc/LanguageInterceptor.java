/*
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
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.servlet.HandlerInterceptor;

import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Lets a user choose the language of the pages, in place of the browser's:
 * {@code request_locale=fr} for the rest of the session, {@code request_only_locale=fr} for this
 * request alone.
 *
 * @since 2026-12-28
 */
final class LanguageInterceptor implements HandlerInterceptor {

    static final String FOR_THE_SESSION = "request_locale";
    static final String FOR_THIS_REQUEST = "request_only_locale";

    private final PageHandlerMapping mapping;
    private final PageLocaleResolver languages;

    LanguageInterceptor(PageHandlerMapping mapping, PageLocaleResolver languages) {
        this.mapping = mapping;
        this.languages = languages;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (mapping.isFormRead(handler)) {
            Locale lasting = language(request.getParameter(FOR_THE_SESSION));
            Locale once = lasting == null ? language(request.getParameter(FOR_THIS_REQUEST)) : null;
            if (lasting != null) {
                languages.setLocale(request, response, lasting);
            } else if (once != null) {
                languages.chooseOnce(request, once);
            }
            // The answer names its language, also when it was chosen by an earlier request.
            response.setLocale(languages.resolveLocale(request));
        }
        return true;
    }

    /** A language that CARLOS has no texts in is no choice: messages and labels could not follow it. */
    private static Locale language(String name) {
        if (name == null) {
            return null;
        }
        Locale language = Locale.forLanguageTag(name.trim().replace('_', '-'));
        return LocaleUtils.hasTexts(language) ? language : null;
    }
}
