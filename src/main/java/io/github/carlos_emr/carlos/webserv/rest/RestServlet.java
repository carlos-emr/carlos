/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1ExceptionMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.glassfish.jersey.servlet.ServletContainer;
import org.springframework.web.context.support.WebApplicationContextUtils;

/** One servlet per Spring REST application. No classpath scanning or shared provider registry. */
public final class RestServlet extends HttpServlet {
    private transient RestApplication application;
    private transient ServletContainer jersey;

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
        jersey = new ServletContainer(application.configuration());
        jersey.init(getServletConfig());
    }

    @Override
    public void destroy() {
        if (jersey != null) jersey.destroy();
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        XmlWireProfile profile;
        try {
            var values = RestRequestContext.headers(request, XmlWireProfile.HEADER);
            if (values != null && values.size() != 1) throw new BadRequestException();
            try {
                profile = values == null ? XmlWireProfile.PUBLISHED : XmlWireProfile.parse(values.getFirst());
            } catch (IllegalArgumentException invalid) {
                throw new BadRequestException();
            }
            profileHeader(response, XmlWireProfile.HEADER, profile.wireName());
            for (RestRequestFilter filter : application.filters()) {
                request = filter.filter(request, response);
            }
        } catch (OAuth1Exception refused) {
            reject(response, new OAuth1ExceptionMapper().toResponse(refused));
            return;
        } catch (WebApplicationException refused) {
            reject(response, refused.getResponse());
            return;
        }

        var incoming = request;
        var outgoing = new DispatchResponse(response);
        try {
            RestRequestContext.bind(incoming, outgoing).where(XmlWireProfile.SCOPE, profile).call(() -> {
                jersey.service(incoming, outgoing);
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

    private static void reject(HttpServletResponse response, Response refusal) throws IOException {
        response.setStatus(refusal.getStatus());
        if (refusal.hasEntity()) {
            response.setContentType(refusal.getMediaType().toString());
            response.getOutputStream().write(((String) refusal.getEntity()).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A JSP forward can still be buffered by an outer servlet filter. Keep its body and status. */
    public static void markResponseWritten() {
        if (RestRequestContext.response() instanceof DispatchResponse response) response.forwarded = true;
    }

    private static final class DispatchResponse extends HttpServletResponseWrapper {
        private boolean forwarded;

        private DispatchResponse(HttpServletResponse response) { super(response); }

        @Override public void setStatus(int status) { if (!forwarded) super.setStatus(status); }
        @Override public void setContentLength(int length) { if (!forwarded) super.setContentLength(length); }
        @Override public void setHeader(String name, String value) { if (!forwarded) super.setHeader(name, value); }
        @Override public void addHeader(String name, String value) { if (!forwarded) super.addHeader(name, value); }
    }
}
