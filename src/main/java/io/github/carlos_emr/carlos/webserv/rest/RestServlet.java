/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1ExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestDispatchRequestWrapper;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestResponseFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import org.springframework.web.context.support.WebApplicationContextUtils;

/** One servlet per Spring REST application. No classpath scanning or shared provider registry. */
public final class RestServlet extends HttpServlet {
    private transient RestApplication application;
    private transient RestApplication.Surface surface;

    public RestServlet() { }

    public RestServlet(RestApplication application) {
        this.application = application;
    }

    @Override
    public void init() throws ServletException {
        if (application == null) {
            var context = WebApplicationContextUtils.getRequiredWebApplicationContext(getServletContext());
            application = context.getBean(getServletName(), RestApplication.class);
        }
        surface = application.createSurface();
        surface.dispatcher().init(getServletConfig());
    }

    @Override
    public void destroy() {
        if (surface != null) {
            surface.dispatcher().destroy();
            surface.context().close();
        }
    }

    /** Exposes the initialized runtime surface to same-package tests and test clients. */
    RestApplication.Surface surface() {
        return surface;
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            dispatch(request, response);
        } catch (ServletException | IOException | RuntimeException failure) {
            if (io.github.carlos_emr.carlos.app.MalformedRequestParameters.in(failure) == null) throw failure;
            surface.exceptionResolver().refuseMalformedParameters(request, response);
        }
    }

    private void dispatch(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        XmlWireProfile profile;
        try {
            var values = RestRequestContext.headers(request, XmlWireProfile.HEADER);
            if (values != null && values.size() != 1) throw new RestBadRequestException();
            try {
                profile = values == null ? XmlWireProfile.PUBLISHED : XmlWireProfile.parse(values.getFirst());
            } catch (IllegalArgumentException invalid) {
                throw new RestBadRequestException();
            }
            profileHeader(response, XmlWireProfile.HEADER, profile.wireName());
            for (RestRequestFilter filter : surface.preDispatchFilters()) {
                request = filter.filter(request, response);
            }
        } catch (OAuth1Exception refused) {
            surface.exceptionResolver().writeResponseEntity(response, new OAuth1ExceptionMapper().toResponse(refused));
            return;
        } catch (RestHttpException refused) {
            surface.exceptionResolver().resolveRestHttpException(response, refused);
            return;
        }

        var incoming = request;
        var outgoing = new DispatchResponse(response, incoming, surface.responseFilters());
        var dispatched = RestDispatchRequestWrapper.wrap(incoming, RestApplication.MEDIA_TYPES);
        try {
            dispatched.validateForm();
        } catch (RestDispatchRequestWrapper.FormLimitExceeded tooLarge) {
            surface.exceptionResolver().resolveRestHttpException(outgoing, new RestHttpException(413, "Form exceeds the request limits"));
            outgoing.applyResponseFiltersIfNeeded();
            return;
        }
        try {
            RestRequestContext.bind(incoming, outgoing).where(XmlWireProfile.SCOPE, profile).call(() -> {
                surface.dispatcher().service(dispatched, outgoing);
                outgoing.applyResponseFiltersIfNeeded();
                return null;
            });
        } catch (IOException | ServletException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        }
    }

    public static void profileHeader(HttpServletResponse response, String name, String value) {
        response.setHeader(name, value);
        boolean present = response.getHeaders("Vary").stream()
                .flatMap(v -> java.util.Arrays.stream(v.split(",")))
                .anyMatch(v -> AsciiStrings.equalsIgnoreCase(v.trim(), name) || v.trim().equals("*"));
        if (!present) response.addHeader("Vary", name);
    }

    /** A JSP forward can still be buffered by an outer servlet filter. Keep its body and status. */
    public static void markResponseWritten() {
        if (RestRequestContext.response() instanceof DispatchResponse response) response.forwarded = true;
    }

    /** Reports whether the active response was already written externally (e.g. via JSP forward). */
    static boolean isResponseWritten() {
        return RestRequestContext.response() instanceof DispatchResponse response && response.forwarded;
    }

    private static final class DispatchResponse extends HttpServletResponseWrapper {
        private final HttpServletRequest incoming;
        private final List<RestResponseFilter> responseFilters;
        private boolean forwarded;
        private boolean filtersApplied;

        private DispatchResponse(HttpServletResponse response, HttpServletRequest incoming,
                                 List<RestResponseFilter> responseFilters) {
            super(response);
            this.incoming = incoming;
            this.responseFilters = responseFilters;
        }

        private void applyResponseFiltersIfNeeded() {
            if (filtersApplied || forwarded) {
                return;
            }
            filtersApplied = true;
            for (RestResponseFilter filter : responseFilters) {
                filter.filter(incoming, this);
            }
        }

        @Override public void setStatus(int status) { if (!forwarded) super.setStatus(status); }
        @Override public void setContentLength(int length) { if (!forwarded) super.setContentLength(length); }
        @Override public void setContentType(String type) { if (!forwarded) super.setContentType(type); }
        @Override public void setHeader(String name, String value) { if (!forwarded) super.setHeader(name, value); }
        @Override public void addHeader(String name, String value) { if (!forwarded) super.addHeader(name, value); }

        @Override
        public ServletOutputStream getOutputStream() throws IOException {
            applyResponseFiltersIfNeeded();
            return super.getOutputStream();
        }

        @Override
        public PrintWriter getWriter() throws IOException {
            applyResponseFiltersIfNeeded();
            return super.getWriter();
        }

        @Override
        public void flushBuffer() throws IOException {
            applyResponseFiltersIfNeeded();
            super.flushBuffer();
        }

        @Override
        public void sendRedirect(String location) throws IOException {
            applyResponseFiltersIfNeeded();
            super.sendRedirect(location);
        }
    }
}
