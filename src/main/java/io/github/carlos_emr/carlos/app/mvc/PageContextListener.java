/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

/**
 * Creates the page controllers' context when the application starts, after the root context.
 *
 * <p>The servlet could do that itself. But the container starts an application whose servlet has
 * failed, and answers every page with an error, while a failing listener stops the start. A mistake
 * in the declaration of a page should do that.</p>
 *
 * @since 2026-12-28
 */
public final class PageContextListener implements ServletContextListener {

    static final String CONTEXT_ATTRIBUTE = PageContextListener.class.getName() + ".context";

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext application = event.getServletContext();
        application.setAttribute(CONTEXT_ATTRIBUTE, PageApplication.create(application,
                WebApplicationContextUtils.getRequiredWebApplicationContext(application)));
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (event.getServletContext().getAttribute(CONTEXT_ATTRIBUTE) instanceof ConfigurableApplicationContext pages) {
            pages.close();
        }
    }
}
