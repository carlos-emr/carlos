/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.util.Map;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.tomcat.util.http.InvalidParameterException;

/**
 * Sends the OSCAR 19 page addresses that installed eForms still open to the CARLOS routes that
 * replaced them.
 *
 * <p>An eForm is clinic data, written against OSCAR's public JSP paths and carried over unchanged
 * when a clinic moves to CARLOS. Its script opens pages by those paths: the Rourke Baby Record
 * opens {@code ../oscarPrevention/index.jsp} from "Record Vaccines" and the consultation form or a
 * referral eForm from "Community Resources". CARLOS has no public JSPs, so each of those links
 * ended on a 404. The pages still exist under extensionless routes; this filter answers a
 * {@code GET} or {@code HEAD} for a listed legacy path with a redirect to its route, carrying the
 * query parameters across.</p>
 *
 * <p>A redirect, not a forward or a second Struts action name: the page then runs under its one
 * canonical address, so its relative links resolve and every per-route rule written for that
 * address (method guard, WAF exclusions, logout broadcast) applies without a second entry. The
 * list is closed. A legacy path is added only when a real form needs it and a route that takes
 * the same parameters exists; there is no pattern rewrite from {@code .jsp} to a guessed
 * route.</p>
 *
 * <p>The filter runs after {@code LoginFilter}, so a visitor without a session is sent to the
 * login page like any other request and learns nothing about which legacy paths are known. The
 * route it redirects to makes its own privilege and patient-access decisions.</p>
 *
 * @since 2026-12-09
 */
public class LegacyPageRedirectFilter extends HttpFilter {

    /**
     * Legacy public page path, within the context, to the route that now renders that page. Every
     * target takes the same query parameters its OSCAR page took.
     */
    static final Map<String, String> LEGACY_PAGES = Map.of(
            "/oscarPrevention/index.jsp",
            "/prevention/ViewPreventionIndex",
            "/oscarEncounter/oscarConsultationRequest/ConsultationFormRequest.jsp",
            "/encounter/oscarConsultationRequest/ViewConsultationFormRequest",
            "/eform/efmformadd_data.jsp",
            "/eform/efmformadd_data"
    );

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL. Here it is the context path plus a route from the closed lists of legacy pages and retired forms, and the request contributes only URI-component-encoded query parameters (queryString). See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    @Override
    protected void doFilter(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        // The path the container will serve, not the raw URI: /eform/%65fmformadd_data.jsp and
        // /eform/efmformadd_data.jsp;x reach the same (missing) JSP as the plain spelling.
        String route = null;
        if (isViewMethod(request.getMethod())) {
            String path = ContainerRequestPath.of(request);
            route = LEGACY_PAGES.get(path);
            if (route == null) route = FormViewRoutes.retiredActionPath(path);
        }
        if (route == null) {
            chain.doFilter(request, response);
            return;
        }
        String query;
        try {
            query = queryString(request);
        } catch (InvalidParameterException malformed) {
            // Tomcat 11 refuses to decode a query with a stray "%" (a bookmarked or hand-edited
            // link) on the first parameter read. Answer it as the filters before this one do: a
            // 400 for this request, the session untouched, nothing of the query logged (#6991).
            MalformedRequestParameters.refuse(malformed, request, response);
            return;
        }
        response.sendRedirect(ContainerRequestPath.localPath(request, route) + query);
    }

    /**
     * Rebuilds the query string from the decoded parameters instead of echoing the raw one, so
     * nothing the browser sent reaches the {@code Location} header unencoded.
     *
     * @param request HttpServletRequest the legacy page request
     * @return String {@code ""} when there are no parameters, otherwise {@code ?name=value&...} in
     *         the order the container reports them
     * @throws InvalidParameterException when the container cannot decode the request's parameters
     */
    static String queryString(HttpServletRequest request) {
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String[]> parameter : request.getParameterMap().entrySet()) {
            for (String value : parameter.getValue()) {
                query.append(query.isEmpty() ? '?' : '&')
                        .append(SafeEncode.forUriComponent(parameter.getKey()))
                        .append('=')
                        .append(SafeEncode.forUriComponent(value));
            }
        }
        return query.toString();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of the HTTP method token against two ASCII constants; it selects which requests are redirected and grants nothing. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of the HTTP method token against two ASCII constants; it selects which requests are redirected and grants nothing")
    private static boolean isViewMethod(String method) {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
    }
}
