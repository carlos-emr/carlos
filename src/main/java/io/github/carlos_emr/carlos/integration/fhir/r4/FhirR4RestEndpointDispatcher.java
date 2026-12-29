/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.fhir.r4;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.web.FhirR4EndpointDispatcher;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Resource;

/**
 * {@link FhirR4EndpointDispatcher} mounted inside {@link FhirSmartProtocolFilter} handling:
 * <ul>
 *   <li>{@code GET /fhir/r4/{ResourceType}/{id}} (read)</li>
 *   <li>{@code GET /fhir/r4/{ResourceType}} (search)</li>
 *   <li>{@code POST /fhir/r4/{ResourceType}/_search} ({@code application/x-www-form-urlencoded},
 *       keeping sensitive query parameters such as HIN and DOB out of URLs and access logs)</li>
 * </ul>
 *
 * @since 2026-12-21
 */
@SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII HTTP Content-Type media-type normalization using Locale.ROOT")
public class FhirR4RestEndpointDispatcher implements FhirR4EndpointDispatcher {

    private static final String FHIR_JSON_CONTENT_TYPE = "application/fhir+json; fhirVersion=4.0; charset=UTF-8";
    private static final int MAX_SEARCH_PARAMS = 32;
    private static final int MAX_SEARCH_PARAM_VALUE_LEN = 512;

    private final FhirR4RestService restService;

    public FhirR4RestEndpointDispatcher(FhirR4RestService restService) {
        this.restService = Objects.requireNonNull(restService, "restService");
    }

    @Override
    public boolean handles(String subPath, String method) {
        if (subPath == null || !subPath.startsWith("/")) {
            return false;
        }
        String trimmed = subPath.substring(1);
        String[] parts = trimmed.split("/", -1);
        if (parts.length == 0 || !restService.supports(parts[0])) {
            return false;
        }
        if ("GET".equals(method)) {
            return parts.length == 1 || (parts.length == 2 && !parts[1].isBlank() && !"_search".equals(parts[1]));
        }
        return "POST".equals(method) && parts.length == 2 && "_search".equals(parts[1]);
    }

    @Override
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "Strictly checks POST _search media type against application/x-www-form-urlencoded; never echoed or trusted for security bypass")
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            SmartAuthorizationService.SmartPrincipal principal,
            String subPath,
            String correlationId) throws IOException {
        String trimmed = subPath.substring(1);
        String[] parts = trimmed.split("/", -1);
        String resourceType = parts[0];
        String fhirBaseUrl = resolveFhirBaseUrl(request);

        Resource payload;
        if ("POST".equals(request.getMethod()) && parts.length == 2 && "_search".equals(parts[1])) {
            if (!isFormUrlEncoded(request.getContentType())) {
                throw new SmartProtocolException(
                        415, "unsupported_media_type", "POST _search requires application/x-www-form-urlencoded");
            }
            Map<String, String> params = flattenSingleParams(request);
            Bundle results = restService.searchResources(principal, resourceType, params, fhirBaseUrl, correlationId, true);
            payload = results;
        } else if ("GET".equals(request.getMethod()) && parts.length == 1) {
            Map<String, String> params = flattenSingleParams(request);
            Bundle results = restService.searchResources(principal, resourceType, params, fhirBaseUrl, correlationId, false);
            payload = results;
        } else if ("GET".equals(request.getMethod()) && parts.length == 2) {
            payload = restService.readResource(principal, resourceType, parts[1], correlationId);
        } else {
            throw new SmartProtocolException(405, "invalid_request", "Unsupported FHIR REST interaction");
        }

        byte[] bytes = FhirJsonCompatibility.encode(FhirContext.forR4Cached(), payload).getBytes(StandardCharsets.UTF_8);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType(FHIR_JSON_CONTENT_TYPE);
        response.setContentLength(bytes.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- HAPI FHIR R4 application/fhir+json payload with nosniff
        response.getOutputStream().write(bytes);
    }

    private static boolean isFormUrlEncoded(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return false;
        }
        String media = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return "application/x-www-form-urlencoded".equals(media);
    }

    private static Map<String, String> flattenSingleParams(HttpServletRequest request) {
        Map<String, String[]> paramMap = request.getParameterMap();
        if (paramMap.size() > MAX_SEARCH_PARAMS) {
            throw new SmartProtocolException(400, "invalid_request", "Too many search parameters");
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> entry : paramMap.entrySet()) {
            String key = entry.getKey();
            String[] values = entry.getValue();
            if (key == null || values == null || values.length == 0) {
                continue;
            }
            if (values.length > 1) {
                throw new SmartProtocolException(
                        400, "invalid_request", "Duplicate search parameters are not supported");
            }
            if (values[0] != null) {
                if (values[0].length() > MAX_SEARCH_PARAM_VALUE_LEN) {
                    throw new SmartProtocolException(
                            400, "invalid_request", "Search parameter value exceeds limit");
                }
                out.put(key, values[0]);
            }
        }
        return out;
    }

    private static String resolveFhirBaseUrl(HttpServletRequest request) {
        Object resolved = request.getAttribute(FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR);
        if (resolved instanceof String base && !base.isBlank()) {
            return base;
        }
        throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL not configured");
    }
}
