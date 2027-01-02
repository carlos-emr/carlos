/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Where a drawn page leads.
 *
 * @since 2026-12-29
 */
public final class PageLinks {

    private PageLinks() {
    }

    /** Every link, form and button leads to an address of CARLOS that takes the HTTP method the browser will use. */
    public static void assertAnswered(Document page) {
        page.select("a[href^=/]").forEach(link -> assertAnswered("GET", link.attr("href")));
        for (Element form : page.select("form[action]")) {
            String method = form.attr("method").toUpperCase(Locale.ROOT);
            assertAnswered(method, form.attr("action"));
            form.select("[formaction]").forEach(button -> assertAnswered(method, button.attr("formaction")));
        }
    }

    private static void assertAnswered(String method, String target) {
        PageRoutes.of(StringUtils.substringBefore(StringUtils.removeStart(target, JspRenderServer.CONTEXT_PATH), "?"),
                method);
    }
}
