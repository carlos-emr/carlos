/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionInvocation;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.Parameter;
import org.apache.struts2.interceptor.I18nInterceptor;

import java.util.Locale;

/**
 * Hardened Struts {@link I18nInterceptor} that prevents pre-authentication HTTP session minting.
 *
 * <p>Struts' default {@code I18nInterceptor} uses {@code localeStorage=session}, whose
 * {@code SessionLocaleHandler.store()} calls {@code HttpServletRequest.getSession(true)} whenever
 * a request carries {@code ?request_locale=<locale>}. On pre-authentication routes such as
 * {@code /status/SessionHeartbeat}, {@code /logoutPage}, and {@code /loginfailed}, that allows
 * unauthenticated callers to mint unbounded sessions, allocate CSRF/monitoring state, and
 * trigger database cleanup work on expiry (issues #6587 / #6854).</p>
 *
 * <p>When {@code storage == Storage.SESSION}, this interceptor delegates to Struts' session-backed
 * handler only when {@code request.getSession(false)} already exists and holds an authenticated
 * {@code user} attribute. For all unauthenticated or sessionless requests it falls back to
 * request-scoped locale handling that never creates or writes to an {@link HttpSession}.</p>
 *
 * @since 2026-12-06
 */
public class CarlosI18nInterceptor extends I18nInterceptor {

    /**
     * Selects request-scoped locale handling whenever session storage is configured but no
     * authenticated HTTP session exists, preventing anonymous requests from creating sessions.
     *
     * @param invocation ActionInvocation the current Struts action invocation
     * @return LocaleHandler request-scoped handler for unauthenticated callers, or Struts'
     *         configured handler when an authenticated session already exists
     */
    @Override
    @SuppressWarnings("removal")
    protected LocaleHandler getLocaleHandler(ActionInvocation invocation) {
        if (storage == Storage.SESSION && !hasAuthenticatedSession(invocation)) {
            return new RequestScopedLocaleHandler(invocation);
        }
        return super.getLocaleHandler(invocation);
    }

    /**
     * Reports whether the invocation belongs to an already-existing authenticated HTTP session
     * (matching {@code LoginFilter}'s {@code user} attribute rule). Never creates a session.
     *
     * @param invocation ActionInvocation the current Struts action invocation
     * @return boolean {@code true} only when an existing session holds a non-blank {@code user}
     */
    static boolean hasAuthenticatedSession(ActionInvocation invocation) {
        HttpServletRequest request = null;
        if (invocation != null && invocation.getInvocationContext() != null) {
            request = invocation.getInvocationContext().getServletRequest();
        }
        if (request == null && ActionContext.getContext() != null) {
            request = ServletActionContext.getRequest();
        }
        if (request == null) {
            return false;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        Object user = session.getAttribute("user");
        return user instanceof String name ? !name.isBlank() : user != null;
    }

    /**
     * Request-scoped locale handler used for unauthenticated callers when {@code storage} is
     * {@link Storage#SESSION}. Resolves {@code request_locale} or {@code request_only_locale} for
     * the current request only without ever creating or touching an {@link HttpSession}.
     */
    @SuppressWarnings("removal")
    private final class RequestScopedLocaleHandler implements LocaleHandler {
        private final ActionInvocation actionInvocation;

        private RequestScopedLocaleHandler(ActionInvocation actionInvocation) {
            this.actionInvocation = actionInvocation;
        }

        @Override
        public Locale find() {
            Locale requested = findSupportedLocale(parameterName);
            if (requested != null) {
                return requested;
            }
            return findSupportedLocale(requestOnlyParameterName);
        }

        @Override
        public Locale read(ActionInvocation invocation) {
            return invocation.getInvocationContext().getLocale();
        }

        @Override
        public Locale store(ActionInvocation invocation, Locale locale) {
            // Never create or mutate an HttpSession for unauthenticated callers.
            return locale;
        }

        @Override
        public boolean shouldStore() {
            return false;
        }

        private Locale findSupportedLocale(String paramName) {
            if (paramName == null || paramName.isEmpty()) {
                return null;
            }
            Parameter param = findLocaleParameter(actionInvocation, paramName);
            if (!param.isDefined()) {
                return null;
            }
            Locale candidate = getLocaleFromParam(param.getValue());
            return candidate != null && isLocaleSupported(candidate) ? candidate : null;
        }
    }
}
