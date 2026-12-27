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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.web.FhirR4EndpointDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.hl7.fhir.r4.model.OperationOutcome;

/**
 * {@link FhirR4EndpointDispatcher} mounted inside {@code FhirSmartProtocolFilter} handling
 * {@code POST /fhir/r4/$process-message} with SMART v2.0 scope checks, bounded request body
 * reading, and {@code application/fhir+json; fhirVersion=4.0} encoding.
 *
 * @since 2026-12-21
 */
@SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII HTTP Content-Type media-type normalization using Locale.ROOT")
public class FhirProcessMessageDispatcher implements FhirR4EndpointDispatcher {

    /** Sub-path under {@code /fhir/r4} handled by this dispatcher. */
    public static final String PROCESS_MESSAGE_SUBPATH = "/$process-message";

    private static final String FHIR_JSON_RESPONSE_TYPE = "application/fhir+json; fhirVersion=4.0; charset=UTF-8";

    private final EReferralDirectMessagingService messagingService;

    public FhirProcessMessageDispatcher(EReferralDirectMessagingService messagingService) {
        this.messagingService = Objects.requireNonNull(messagingService, "messagingService");
    }

    @Override
    public boolean ontarioOnly() {
        return true;
    }

    @Override
    public boolean handles(String subPath, String method) {
        return PROCESS_MESSAGE_SUBPATH.equals(subPath) && "POST".equals(method);
    }

    @Override
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "Strictly validates Content-Type media type against application/fhir+json and application/json; never trusted for security bypass or echoed")
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            SmartAuthorizationService.SmartPrincipal principal,
            String subPath,
            String correlationId) throws IOException {
        if (!hasMessageWriteScope(principal)) {
            if (principal != null) {
                messagingService.recordRefusal(principal, null, correlationId, "INSUFFICIENT_SCOPE");
            }
            throw new SmartProtocolException(
                    403, "insufficient_scope", "SMART write scope required for $process-message");
        }
        String contentType = request.getContentType();
        if (!isAcceptedFhirJson(contentType)) {
            writeOperationOutcome(response, 415, "not-supported",
                    "Content-Type must be application/fhir+json or application/json", correlationId);
            return;
        }

        int maxBytes = messagingService.getMaxPayloadBytes();
        String rawBody;
        try {
            rawBody = readBoundedUtf8Body(request.getInputStream(), maxBytes);
        } catch (PayloadTooLargeMarker ex) {
            writeOperationOutcome(response, 413, "too-long",
                    "FHIR message Bundle exceeds maximum payload limit", correlationId);
            return;
        }

        try {
            EReferralDirectMessagingService.ProcessMessageResult result =
                    messagingService.processInboundMessage(rawBody, principal, correlationId);
            writeFhirJson(response, result.httpStatus(), result.responseJson());
        } catch (EReferralMessageValidationException ex) {
            writeOperationOutcome(response, ex.getHttpStatus(), ex.getIssueCode(), ex.getMessage(), correlationId);
        }
    }

    private static boolean hasMessageWriteScope(SmartAuthorizationService.SmartPrincipal principal) {
        if (principal == null || principal.grantedScopes() == null || principal.grantedScopes().isBlank()) {
            return false;
        }
        List<SmartScopeParser.ParsedScope> parsed = SmartScopeParser.parse(principal.grantedScopes());
        return parsed.stream().anyMatch(s ->
                s.allows("Bundle", 'c')
                        || s.allows("ServiceRequest", 'c')
                        || s.allows("ServiceRequest", 'u')
                        || s.allows("ServiceRequest", 'd')
                        || s.allows("Task", 'c')
                        || s.allows("Task", 'u')
                        || s.allows("Appointment", 'c')
                        || s.allows("Appointment", 'u')
                        || s.allows("Communication", 'c'));
    }

    private static boolean isAcceptedFhirJson(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return false;
        }
        String media = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return "application/fhir+json".equals(media) || "application/json".equals(media);
    }

    private static String readBoundedUtf8Body(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
        byte[] buf = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new PayloadTooLargeMarker();
            }
            out.write(buf, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static void writeOperationOutcome(
            HttpServletResponse response,
            int status,
            String issueCode,
            String diagnostics,
            String correlationId) throws IOException {
        OperationOutcome oo = EReferralMessageBundleBuilder.buildOperationOutcome(
                OperationOutcome.IssueSeverity.ERROR, issueCode, diagnostics, correlationId);
        writeFhirJson(response, status, EReferralMessageBundleBuilder.encode(oo));
    }

    private static void writeFhirJson(
            HttpServletResponse response, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        response.setStatus(status);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType(FHIR_JSON_RESPONSE_TYPE);
        response.setContentLength(bytes.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- HAPI FHIR R4 application/fhir+json payload with nosniff
        response.getOutputStream().write(bytes);
    }

    private static final class PayloadTooLargeMarker extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
