/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

/** The real page servlet with a few controllers, called without a container. */
final class PageServletFixture implements AutoCloseable {

    static final String CONTEXT_PATH = "/carlos";

    private final MockServletContext application = new MockServletContext();
    private final GenericWebApplicationContext pages;
    private final PageDispatcherServlet servlet = new PageDispatcherServlet();

    PageServletFixture(Class<?>... controllers) {
        this(null, controllers);
    }

    PageServletFixture(ApplicationContext root, Class<?>... controllers) {
        pages = PageApplication.create(application, root, controllers);
        application.setAttribute(PageContextListener.CONTEXT_ATTRIBUTE, pages);
        try {
            servlet.init(new MockServletConfig(application, "pages"));
        } catch (jakarta.servlet.ServletException failure) {
            throw new IllegalStateException(failure);
        }
    }

    GenericWebApplicationContext pages() {
        return pages;
    }

    PageDispatcherServlet servlet() {
        return servlet;
    }

    MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = new MockHttpServletRequest(application, method, CONTEXT_PATH + address);
        request.setContextPath(CONTEXT_PATH);
        request.setServletPath(address);
        return request;
    }

    MockHttpServletRequest signedIn(String method, String address) {
        MockHttpServletRequest request = request(method, address);
        MockHttpSession session = new MockHttpSession(application);
        session.setAttribute("user", "999998");
        request.setSession(session);
        return request;
    }

    MockHttpServletResponse send(HttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        servlet.service(request, response);
        return response;
    }

    @Override
    public void close() {
        servlet.destroy();
        pages.close();
    }
}
