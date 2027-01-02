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
import jakarta.servlet.jsp.jstl.core.Config;
import org.springframework.web.servlet.LocaleResolver;

import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * The language of a page, of its messages and of the numbers typed into it. A choice of the user is
 * kept where JSTL looks for one, so that the texts of a page follow it.
 *
 * <p>Never asks for a request parameter, because it is also asked by pages that have to read the body
 * of the request themselves; {@link LanguageInterceptor} does that.</p>
 *
 * @since 2026-12-29
 */
final class PageLocaleResolver implements LocaleResolver {

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        return LocaleUtils.resolveBundleLocale(request);
    }

    /**
     * Keeps a choice for the rest of the session. Without a signed-in user it counts for this request
     * only and no session is created: otherwise anybody could fill the server's memory with sessions
     * through the login page.
     */
    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale language) {
        chooseOnce(request, language);
        HttpSession session = signedInSession(request);
        if (session != null) {
            Config.set(session, Config.FMT_LOCALE, language);
        }
    }

    /** Uses a language for this request alone. */
    void chooseOnce(HttpServletRequest request, Locale language) {
        Config.set(request, Config.FMT_LOCALE, language);
    }

    /** The existing session of a signed-in user, by the same rule as {@code LoginFilter}, or {@code null}. */
    private static HttpSession signedInSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object user = session == null ? null : session.getAttribute("user");
        boolean signedIn = user instanceof String name ? !name.isBlank() : user != null;
        return signedIn ? session : null;
    }
}
