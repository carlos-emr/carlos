/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Everything the code declares about the answers of one handler method, checked when the
 * application starts.
 *
 * @param handler     the class and method, for messages and logs
 * @param bare        whether the method is a {@link BarePage}
 * @param outcomes    the view behind each name the method can return
 * @param failurePage the page that answers an unexpected failure, or {@code null} for the general
 *                    error page
 * @since 2026-12-28
 */
record PageRoute(String handler, boolean bare, Map<String, OutcomeView> outcomes, OutcomeView failurePage) {

    /** The name that means "the response is complete"; it can never be declared. */
    static final String HANDLED = "none";

    /** Stands in front of an address computed by the handler; no name can start with it. */
    static final String REDIRECT = "redirect:";

    /** A page is a file of this application: a JSP, or one of the few plain HTML files. */
    private static final Pattern PAGE_FILE = Pattern.compile("/[^/\\\\?#][^\\\\?#]*\\.(?:jsp|jspf|html|htm)(?:\\?[^#]*)?");

    /** An address starts with one slash and is never a file below WEB-INF. */
    private static final Pattern ADDRESS = Pattern.compile("/(?!WEB-INF/)[^/\\\\?#][^\\\\?#]*(?:\\?[^#]*)?");

    /** Reads and checks the declarations of a handler method. */
    static PageRoute of(Method method) {
        String handler = method.getDeclaringClass().getName() + "." + method.getName();
        Map<String, OutcomeView> outcomes = new LinkedHashMap<>();
        OutcomeView failurePage = null;
        for (Outcome declared : method.getAnnotationsByType(Outcome.class)) {
            String name = declared.name();
            if (name.isBlank() || HANDLED.equals(name) || name.startsWith(REDIRECT)) {
                throw new InvalidPageException(handler, "\"" + name + "\" cannot be the name of an outcome");
            }
            OutcomeView view = view(handler, declared);
            if (outcomes.putIfAbsent(name, view) != null) {
                throw new InvalidPageException(handler, "the outcome \"" + name + "\" is declared twice");
            }
            if (declared.onFailure()) {
                if (failurePage != null || !view.handsOver()) {
                    throw new InvalidPageException(handler, "onFailure belongs to one page or address");
                }
                failurePage = view;
            }
        }
        return new PageRoute(handler, method.isAnnotationPresent(BarePage.class),
                Collections.unmodifiableMap(outcomes), failurePage);
    }

    /** The view behind a returned name. */
    OutcomeView outcome(String name) throws UndeclaredOutcomeException {
        OutcomeView view = outcomes.get(name);
        if (view == null) {
            throw new UndeclaredOutcomeException(handler);
        }
        return view;
    }

    private static OutcomeView view(String handler, Outcome declared) {
        OutcomeView view = null;
        int targets = 0;
        if (!declared.view().isEmpty()) {
            targets++;
            view = new DispatchView(checked(handler, declared.view(), PAGE_FILE));
        }
        if (!declared.forward().isEmpty()) {
            targets++;
            view = new DispatchView(checked(handler, declared.forward(), ADDRESS));
        }
        if (!declared.redirect().isEmpty()) {
            targets++;
            view = new LocalRedirectView(checked(handler, declared.redirect(), ADDRESS));
        }
        if (declared.status() != 0) {
            targets++;
            view = new StatusView(inRange(handler, declared.status(), 200), false);
        }
        if (declared.error() != 0) {
            targets++;
            view = new StatusView(inRange(handler, declared.error(), 400), true);
        }
        if (targets != 1) {
            throw new InvalidPageException(handler,
                    "the outcome \"" + declared.name() + "\" needs exactly one target, not " + targets);
        }
        return view;
    }

    private static String checked(String handler, String location, Pattern form) {
        if (!form.matcher(location).matches()) {
            throw new InvalidPageException(handler, "\"" + location + "\" is not a page or address of this application");
        }
        return location;
    }

    private static int inRange(String handler, int status, int lowest) {
        if (status < lowest || status > 599) {
            throw new InvalidPageException(handler, status + " is not a status this kind of outcome can have");
        }
        return status;
    }
}
