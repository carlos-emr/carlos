/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.filter.ServerHttpObservationFilter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Thin HTTP transport and error-envelope filter for CARLOS Mobile routes.
 * Applies strict security headers, request-size guards, correlation IDs, JSON serialization,
 * and delegates OAuth 2.0 and resource dispatch to dedicated endpoint components.
 */
@Component("mobileProtocol")
public class MobileProtocol extends OncePerRequestFilter {
    static final String TOKEN_PATH = MobileOAuthEndpoint.TOKEN_PATH;
    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private final MobileSettings settings;
    private final MobileOAuthEndpoint oauth;
    private final MobileResourceEndpoint resources;

    /** Connects the mobile transport filter to its OAuth 2.0 and resource endpoint handlers. */
    @Autowired
    public MobileProtocol(MobileSettings settings, MobileOAuthEndpoint oauth, MobileResourceEndpoint resources) {
        this.settings = settings;
        this.oauth = oauth;
        this.resources = resources;
    }

    /** Convenience constructor for unit tests wiring services directly. */
    MobileProtocol(MobileSettings settings, MobileGrantsService grants) {
        this(settings, new MobileOAuthEndpoint(grants, new MobileMetrics()),
                new MobileResourceEndpoint(grants, new MobileMetrics()));
    }

    void setMaintenance(CdsImportMaintenanceFilter maintenance) {
        oauth.setMaintenance(maintenance);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        String id = RequestNumber.current();
        response.setHeader("X-Correlation-ID", id);
        String path = ContainerRequestPath.of(request);
        // No handler names an address for the times of these requests. Those of OAuth are three fixed ones; below the
        // prefix a client can ask for anything, a patient number included, so all of that is one address.
        ServerHttpObservationFilter.findObservationContext(request).ifPresent(timed ->
                timed.setPathPattern(oauth.handles(path) ? path : MobileResourceEndpoint.PREFIX + "*"));
        var body = new ByteArrayOutputStream();
        try {
            var config = settings.read();
            config.requireContext(request.getContextPath());
            if (!request.isSecure()) throw new MobileError(400, "https_required");
            checkLength(request, path);
            Object result = dispatch(request, response, path, config);
            if (result == null) return;
            JSON.writeValue(body, result);
            if (body.size() > 262144) throw new MobileError(503, "response_limit");
        } catch (MobileError e) {
            protocolError(response, body, id, path, e);
        } catch (Exception e) {
            unexpectedError(response, body, id, e);
        }
        response.setContentType("application/json");
        response.setContentLength(body.size());
        body.writeTo(response.getOutputStream());
    }

    private Object dispatch(HttpServletRequest req, HttpServletResponse res, String path, MobileSettings.Config config) {
        if (oauth.handles(path)) {
            return oauth.handle(req, res, path, config);
        }
        if (resources.handles(path)) {
            return resources.handle(req, res, path, config);
        }
        throw new MobileError(404, "not_found");
    }

    // Only the presence of the headers and the length of the query string are examined, to refuse
    // an oversized request before the container parses it. None of the values is trusted, stored
    // or written anywhere, which is what these SpotBugs patterns warn about.
    @SuppressFBWarnings(value = {"SERVLET_HEADER", "SERVLET_CONTENT_TYPE", "SERVLET_QUERY_STRING"},
            justification = "Strictly rejects chunked, unbounded or oversized requests before servlet form parsing; never used for trust or output")
    private static void checkLength(HttpServletRequest request, String path) {
        // Servlet parameter parsing can otherwise consume an unbounded HTTP/2 form
        // without a Content-Length. Require a declared length before any form lookup.
        if (request.getContentLengthLong() > 4096 || request.getHeader("Transfer-Encoding") != null
                || "POST".equals(request.getMethod()) && request.getContentLengthLong() < 0
                && (TOKEN_PATH.equals(path) || formEncoded(request.getContentType()))
                || request.getQueryString() != null && request.getQueryString().length() > 4096) {
            throw new MobileError(400, "invalid_request");
        }
    }

    private static void protocolError(HttpServletResponse response, ByteArrayOutputStream body, String id,
                                      String path, MobileError e) throws IOException {
        boolean exchange = TOKEN_PATH.equals(path);
        int status = exchange && e.status == 401 ? 400 : e.status;
        String code = exchange && e.status == 401 ? "invalid_grant" : e.code;
        if (status == 401) response.setHeader("WWW-Authenticate", "DPoP error=\"" + code + "\", algs=\"ES256\"");
        if (status >= 500) LogManager.getLogger(MobileProtocol.class).error("Mobile {} ({})", code, id);
        response.setStatus(status);
        error(body, id, code);
    }

    private static void unexpectedError(HttpServletResponse response, ByteArrayOutputStream body, String id,
                                        Exception e) throws IOException {
        if (io.github.carlos_emr.carlos.app.MalformedRequestParameters.in(e) != null) {
            response.setStatus(400);
            error(body, id, "invalid_request");
            return;
        }
        LogManager.getLogger(MobileProtocol.class).error("Mobile failure {} ({})", id, e.getClass().getName());
        boolean unavailable = e instanceof DataAccessException
                || e instanceof TransactionException
                || e instanceof PersistenceException;
        if (unavailable) {
            var vendorCode = databaseErrorCode(e);
            if (vendorCode != null) {
                LogManager.getLogger(MobileProtocol.class).error("Mobile database failure {} (vendor code {})", id, vendorCode);
            }
        }
        response.setStatus(unavailable ? 503 : 500);
        error(body, id, unavailable ? "temporarily_unavailable" : "server_error");
    }

    private static void error(ByteArrayOutputStream body, String id, String code) throws IOException {
        body.reset();
        JSON.writeValue(body, Map.of("error", code, "correlationId", id));
    }

    static boolean formEncoded(String type) {
        return type != null && type.split(";", 2)[0].trim().matches("(?i)application/x-www-form-urlencoded");
    }

    static String header(HttpServletRequest req, String name) {
        var headers = Collections.list(req.getHeaders(name));
        return headers.size() == 1 ? headers.getFirst() : null;
    }

    static Map<String, String> params(HttpServletRequest req, Set<String> allowed) {
        var result = new LinkedHashMap<String, String>();
        req.getParameterMap().forEach((key, values) -> {
            if (!allowed.contains(key) || values.length != 1 || values[0].length() > 1024) {
                throw new MobileError(400, "invalid_request");
            }
            result.put(key, values[0]);
        });
        return result;
    }

    /**
     * Reads the parameters an authorization request may carry. RFC 6749 section 3.1 has the
     * server ignore a parameter it does not recognize and treat one sent without a value as
     * omitted, so a browser or library that adds its own does not break sign-in. A recognized
     * parameter sent more than once, or longer than 1,024 characters, is still refused.
     */
    static Map<String, String> recognized(HttpServletRequest req, Set<String> recognized) {
        var result = new LinkedHashMap<String, String>();
        req.getParameterMap().forEach((key, values) -> {
            if (!recognized.contains(key)) return;
            if (values.length != 1 || values[0].length() > 1024) throw new MobileError(400, "invalid_request");
            if (!values[0].isEmpty()) result.put(key, values[0]);
        });
        return result;
    }

    static Map<String, Object> metadata(MobileSettings.Config config) {
        return MobileOAuthEndpoint.metadata(config);
    }

    static Integer databaseErrorCode(Throwable error) {
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof java.sql.SQLException sql) return sql.getErrorCode();
        }
        return null;
    }
}
