/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Locale;

import org.springframework.web.servlet.View;
import org.springframework.web.servlet.view.InternalResourceView;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

/**
 * Finds what a handler names as its answer: {@code "tickler/ticklerMain"} is the page
 * {@code /WEB-INF/jsp/tickler/ticklerMain.jsp}, {@code "forward:/address"} goes on inside the server,
 * and {@code "redirect:/address"} sends the browser to another address of this application.
 *
 * <p>Spring's own redirect would also lead to other sites, add the model to the address, and replace
 * whatever stands in braces. And it would open any file of the application that a name leads to;
 * {@link PageTarget} has the rules for that.</p>
 *
 * @since 2026-12-29
 */
final class PageViewResolver extends InternalResourceViewResolver {

    PageViewResolver() {
        super("/WEB-INF/jsp/", ".jsp");
        // With JSTL present Spring would choose a view that also decides the language of the page.
        setViewClass(InternalResourceView.class);
    }

    @Override
    public View resolveViewName(String name, Locale locale) throws Exception {
        // An address is not kept for the next time like a page: it can end with a patient's number.
        if (name.startsWith(REDIRECT_URL_PREFIX)) {
            return new LocalRedirectView(name.substring(REDIRECT_URL_PREFIX.length()));
        }
        if (name.startsWith(FORWARD_URL_PREFIX)) {
            String target = name.substring(FORWARD_URL_PREFIX.length());
            check(PageTarget.isAddress(target) || PageTarget.isPageFile(target));
            return new InternalResourceView(target);
        }
        check(PageTarget.isPageName(name));
        return super.resolveViewName(name, locale);
    }

    private static void check(boolean isKnownKind) {
        if (!isKnownKind) {
            // The name is left out: a wrong one has probably come from the request.
            throw new IllegalArgumentException("A handler can only name a page or an address of this application");
        }
    }
}
