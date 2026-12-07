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
package io.github.carlos_emr.carlos.casemgmt.common;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Refuses forged or patient-mismatched chart contexts before a chart or prescribing action runs.
 * Requests without a window context preserve the legacy standalone entry points.
 *
 * <p>Skips parameter inspection whenever no authenticated HTTP session exists, and never invokes
 * servlet parameter parsing on web-service ({@code /ws/*}) write methods. Signed context on these
 * requests is validated from the query string before CXF/OAuth guards handle the body
 * (issues #6677 / #6854).</p>
 *
 * @since 2026-10-24
 */
public final class ChartProgramContextFilter implements Filter {
    private static final Pattern REST_PRINT_PATH = Pattern.compile("/ws/rs/recordUX/([0-9]+)/print");

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest http = (HttpServletRequest) request;
        if (!hasAuthenticatedSession(http)) {
            chain.doFilter(request, response);
            return;
        }
        String containerPath = ContainerRequestPath.of(http);
        boolean readMethod = isReadMethod(http.getMethod());
        try {
            HttpServletRequest contextRequest = isWebServicePath(containerPath) && !readMethod
                    ? queryOnlyRequest(http)
                    : contextValidationRequest(http, containerPath, readMethod);
            if (contextRequest.getParameterValues(ChartProgramContext.PARAMETER) != null) {
                ChartProgramContext.token(contextRequest);
            }
        } catch (SecurityException | IllegalArgumentException invalidContext) {
            ((HttpServletResponse) response).sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid chart context");
            return;
        }
        chain.doFilter(request, response);
    }

    @SuppressFBWarnings(value = "SERVLET_QUERY_STRING", justification = "The allowlisted query fields are used only "
            + "to verify the signed session context and patient binding. Query values are neither echoed nor logged.")
    private static HttpServletRequest queryOnlyRequest(HttpServletRequest request) {
        Map<String, List<String>> queryParameters = new HashMap<>();
        String query = request.getQueryString();
        if (query != null && !query.isEmpty()) {
            for (String entry : query.split("&")) {
                String[] pair = entry.split("=", 2);
                String name = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
                if (ChartProgramContext.PARAMETER.equals(name) || isPatientParameter(name)) {
                    String value = pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
                    queryParameters.computeIfAbsent(name, ignored -> new ArrayList<>()).add(value);
                }
            }
        }
        return new HttpServletRequestWrapper(request) {
            @Override
            public String[] getParameterValues(String name) {
                List<String> values = queryParameters.get(name);
                return values == null ? null : values.toArray(String[]::new);
            }
        };
    }

    private static boolean hasAuthenticatedSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        Object user = session.getAttribute("user");
        return user instanceof String name ? !name.isBlank() : user != null;
    }

    private static boolean isWebServicePath(String containerPath) {
        return "/ws".equals(containerPath) || containerPath.startsWith("/ws/");
    }

    private static boolean isReadMethod(String method) {
        return "GET".equals(method) || "HEAD".equals(method);
    }

    /** REST print identifies its patient in the CXF path; query aliases cannot select another chart. */
    private static HttpServletRequest contextValidationRequest(
            HttpServletRequest request, String containerPath, boolean readMethod) {
        if (!readMethod) return request;
        Matcher path = REST_PRINT_PATH.matcher(containerPath);
        if (!path.matches()) return request;
        String patient;
        try {
            int identifier = Integer.parseInt(path.group(1));
            if (identifier <= 0) return request;
            patient = Integer.toString(identifier);
        } catch (NumberFormatException invalidPatient) {
            return request;
        }
        // Validation only: the resource receives the original request and authorizes its path patient.
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getParameter(String name) {
                return isPatientParameter(name) ? patient : super.getParameter(name);
            }

            @Override
            public String[] getParameterValues(String name) {
                return isPatientParameter(name) ? new String[]{patient} : super.getParameterValues(name);
            }

            @Override
            public Map<String, String[]> getParameterMap() {
                Map<String, String[]> parameters = new HashMap<>(super.getParameterMap());
                parameters.put("demographicNo", new String[]{patient});
                parameters.put("demographic_no", new String[]{patient});
                return Collections.unmodifiableMap(parameters);
            }

            @Override
            public Enumeration<String> getParameterNames() {
                return Collections.enumeration(getParameterMap().keySet());
            }

        };
    }

    private static boolean isPatientParameter(String name) {
        return "demographicNo".equals(name) || "demographic_no".equals(name);
    }
}
