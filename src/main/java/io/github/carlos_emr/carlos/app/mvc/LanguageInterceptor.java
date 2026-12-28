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
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.LocaleUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Lets a user choose the language of messages and numbers, in place of the browser's.
 *
 * <p>{@code request_locale=fr} chooses it for the rest of the session, {@code request_only_locale=fr}
 * for this request alone. Without a signed-in user nothing is stored and no session is created:
 * otherwise anybody could fill the server's memory with sessions through the login page.</p>
 *
 * @since 2026-12-28
 */
final class LanguageInterceptor implements HandlerInterceptor {

    static final String FOR_THE_SESSION = "request_locale";
    static final String FOR_THIS_REQUEST = "request_only_locale";
    static final String SESSION_ATTRIBUTE = LanguageInterceptor.class.getName() + ".language";

    private final PageHandlerMapping mapping;

    LanguageInterceptor(PageHandlerMapping mapping) {
        this.mapping = mapping;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // A bare page may have to read the body itself, before anybody asks for a parameter.
        if (!mapping.route(((HandlerMethod) handler).getMethod()).bare()) {
            Locale chosen = chosen(request);
            if (chosen != null) {
                PageRequestContext.current().language(chosen);
            }
        }
        return true;
    }

    private static Locale chosen(HttpServletRequest request) {
        HttpSession session = signedInSession(request);
        Locale lasting = language(request.getParameter(FOR_THE_SESSION));
        if (lasting != null) {
            if (session != null) {
                session.setAttribute(SESSION_ATTRIBUTE, lasting);
            }
            return lasting;
        }
        Locale once = language(request.getParameter(FOR_THIS_REQUEST));
        if (once != null || session == null) {
            return once;
        }
        return (Locale) session.getAttribute(SESSION_ATTRIBUTE);
    }

    /** The existing session of a signed-in user, by the same rule as {@code LoginFilter}, or {@code null}. */
    private static HttpSession signedInSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object user = session == null ? null : session.getAttribute("user");
        boolean signedIn = user instanceof String name ? !name.isBlank() : user != null;
        return signedIn ? session : null;
    }

    private static Locale language(String name) {
        if (name == null) {
            return null;
        }
        Locale language = Locale.forLanguageTag(name.trim().replace('_', '-'));
        return LocaleUtils.isAvailableLocale(language) && !language.getLanguage().isEmpty() ? language : null;
    }
}
