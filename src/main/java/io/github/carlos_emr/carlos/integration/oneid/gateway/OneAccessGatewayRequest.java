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
package io.github.carlos_emr.carlos.integration.oneid.gateway;

import io.github.carlos_emr.carlos.integration.oneid.audit.OneAccessGatewayTransactionLogService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Immutable outbound request specification for {@link OneAccessGatewayClient}.
 *
 * <p>Callers supply the clinical privilege object/rights (for example {@code _prevention} {@code r}
 * for DHIR immunization queries; eligibility privilege {@code _oneid.use} is rejected here), a
 * relative gateway endpoint path (never an absolute origin), optional FHIR query string (stripped
 * before entering {@code oneid_gateway_transaction_log}), optional idempotency {@code X-Request-Id}
 * for safe write retries, and optional request payload.</p>
 *
 * <p>{@link #toString()} strictly omits query strings, patient identifiers ({@code demographicNo}),
 * request payloads, and client secret overrides to uphold zero-PHI / zero-secret logging guarantees.</p>
 *
 * @since 2026-12-05
 */
public final class OneAccessGatewayRequest {

    private static final Set<String> ALLOWED_METHODS = Set.of("GET", "POST", "PUT", "DELETE", "PATCH");
    private static final Pattern SERVICE_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");
    private static final Pattern OPERATION_NAME_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9._-]{0,63}$");
    private static final Pattern EMBEDDED_ID_DIGITS = Pattern.compile(".*\\d{4,}.*");
    private static final Pattern RIGHTS_PATTERN = Pattern.compile("^[rwud]$");
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{8,64}$");

    private final String httpMethod;
    private final String serviceCode;
    private final String operationName;
    private final String endpointPath;
    private final String rawQueryString;
    private final String acceptHeader;
    private final String contentType;
    private final byte[] bodyBytes;
    private final String requiredClinicalObject;
    private final String requiredClinicalRights;
    private final Integer demographicNo;
    private final String productClientIdOverride;
    private final String productClientSecretOverride;
    private final Integer readTimeoutOverrideSeconds;
    private final String idempotencyRequestId;

    private OneAccessGatewayRequest(Builder b) {
        String method = b.httpMethod == null ? "" : b.httpMethod.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_METHODS.contains(method)) {
            throw new IllegalArgumentException("Unsupported gateway HTTP method: " + method);
        }
        if (b.serviceCode == null || !SERVICE_CODE_PATTERN.matcher(b.serviceCode.trim()).matches()) {
            throw new IllegalArgumentException("Invalid gateway serviceCode");
        }
        if (b.operationName == null
                || !OPERATION_NAME_PATTERN.matcher(b.operationName.trim()).matches()
                || EMBEDDED_ID_DIGITS.matcher(b.operationName.trim()).matches()) {
            throw new IllegalArgumentException(
                    "operationName must be a structural identifier without embedded numeric IDs");
        }
        if (b.endpointPath == null || b.endpointPath.isBlank()) {
            throw new IllegalArgumentException("endpointPath must not be blank");
        }
        String rawPath = b.endpointPath.trim();
        if (!rawPath.startsWith("/") || rawPath.startsWith("//")
                || rawPath.contains("://") || rawPath.contains("\\")
                || rawPath.contains("\r") || rawPath.contains("\n")) {
            throw new IllegalArgumentException("endpointPath must be a clean relative path starting with '/'");
        }
        // Split inline query if caller passed '/path?patient.identifier=...' so audit path is always clean.
        String pathOnly = rawPath;
        String inlineQuery = null;
        int fragIdx = pathOnly.indexOf('#');
        if (fragIdx >= 0) {
            pathOnly = pathOnly.substring(0, fragIdx);
        }
        int qIdx = pathOnly.indexOf('?');
        if (qIdx >= 0) {
            inlineQuery = pathOnly.substring(qIdx + 1);
            pathOnly = pathOnly.substring(0, qIdx);
        }
        String lowerPath = pathOnly.toLowerCase(Locale.ROOT);
        if (pathOnly.contains("/../") || pathOnly.endsWith("/..") || lowerPath.contains("%2e%2e")
                || lowerPath.contains("%2f") || lowerPath.contains("%5c") || lowerPath.contains("%00")) {
            throw new IllegalArgumentException("endpointPath contains disallowed traversal or encoded separator");
        }
        if (b.requiredClinicalObject == null || b.requiredClinicalObject.isBlank()) {
            throw new IllegalArgumentException("requiredClinicalObject must not be blank");
        }
        String clinicalObj = b.requiredClinicalObject.trim();
        if (OneIdPrivileges.USE.equalsIgnoreCase(clinicalObj)) {
            throw new IllegalArgumentException(
                    "requiredClinicalObject must specify a clinical resource privilege, not " + OneIdPrivileges.USE);
        }
        String rights = b.requiredClinicalRights == null ? "" : b.requiredClinicalRights.trim().toLowerCase(Locale.ROOT);
        if (!RIGHTS_PATTERN.matcher(rights).matches()) {
            throw new IllegalArgumentException("requiredClinicalRights must be one of r, w, u, d");
        }

        String effectiveQuery = b.rawQueryString != null && !b.rawQueryString.isBlank()
                ? b.rawQueryString.trim()
                : inlineQuery;
        if (effectiveQuery != null) {
            if (effectiveQuery.startsWith("?")) {
                effectiveQuery = effectiveQuery.substring(1);
            }
            if (effectiveQuery.contains("\r") || effectiveQuery.contains("\n") || effectiveQuery.contains("#")) {
                throw new IllegalArgumentException("queryString contains disallowed control or fragment characters");
            }
        }

        String idemId = blankToNull(b.idempotencyRequestId);
        if (idemId != null && !REQUEST_ID_PATTERN.matcher(idemId).matches()) {
            throw new IllegalArgumentException("idempotencyRequestId must match [A-Za-z0-9._-]{8,64}");
        }

        this.httpMethod = method;
        this.serviceCode = b.serviceCode.trim();
        this.operationName = b.operationName.trim();
        this.endpointPath = pathOnly;
        this.rawQueryString = effectiveQuery;
        this.acceptHeader = (b.acceptHeader == null || b.acceptHeader.isBlank())
                ? "application/fhir+json" : sanitizeHeader(b.acceptHeader);
        this.contentType = (b.contentType == null || b.contentType.isBlank())
                ? null : sanitizeHeader(b.contentType);
        this.bodyBytes = b.bodyBytes == null ? null : Arrays.copyOf(b.bodyBytes, b.bodyBytes.length);
        this.requiredClinicalObject = clinicalObj;
        this.requiredClinicalRights = rights;
        this.demographicNo = b.demographicNo;
        this.productClientIdOverride = blankToNull(b.productClientIdOverride);
        this.productClientSecretOverride = blankToNull(b.productClientSecretOverride);
        this.readTimeoutOverrideSeconds = b.readTimeoutOverrideSeconds;
        this.idempotencyRequestId = idemId;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public String getServiceCode() {
        return serviceCode;
    }

    public String getOperationName() {
        return operationName;
    }

    /**
     * Returns the clean query-free, fragment-free, identifier-redacted relative path suitable for
     * persistence in {@code oneid_gateway_transaction_log.endpoint_path}.
     *
     * @return String sanitized relative path without query string, fragment, or embedded identifiers
     */
    public String getAuditEndpointPath() {
        return OneAccessGatewayTransactionLogService.sanitizeAuditEndpointPath(endpointPath);
    }

    /**
     * Returns the relative path including query string when present, strictly for building the
     * outbound HTTPS request URI (never for logging or audit storage).
     *
     * @return String relative path with optional query string
     */
    public String getWirePathWithOptionalQuery() {
        if (rawQueryString == null || rawQueryString.isEmpty()) {
            return endpointPath;
        }
        return endpointPath + "?" + rawQueryString;
    }

    public String getAcceptHeader() {
        return acceptHeader;
    }

    public String getContentType() {
        return contentType;
    }

    public byte[] getBodyBytes() {
        return bodyBytes == null ? null : Arrays.copyOf(bodyBytes, bodyBytes.length);
    }

    public String getRequiredClinicalObject() {
        return requiredClinicalObject;
    }

    public String getRequiredClinicalRights() {
        return requiredClinicalRights;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public String getProductClientIdOverride() {
        return productClientIdOverride;
    }

    public String getProductClientSecretOverride() {
        return productClientSecretOverride;
    }

    public Integer getReadTimeoutOverrideSeconds() {
        return readTimeoutOverrideSeconds;
    }

    /**
     * Returns an optional caller-supplied stable {@code X-Request-Id} / idempotency key for safe
     * retries of non-idempotent gateway writes ({@code null} causes a fresh UUID v4 to be generated).
     *
     * @return String stable request id or {@code null}
     */
    public String getIdempotencyRequestId() {
        return idempotencyRequestId;
    }

    @Override
    public String toString() {
        return "OneAccessGatewayRequest{"
                + "httpMethod='" + httpMethod + '\''
                + ", serviceCode='" + serviceCode + '\''
                + ", operationName='" + operationName + '\''
                + ", auditEndpointPath='" + getAuditEndpointPath() + '\''
                + ", requiredClinicalObject='" + requiredClinicalObject + '\''
                + ", requiredClinicalRights='" + requiredClinicalRights + '\''
                + '}';
    }

    private static String sanitizeHeader(String raw) {
        String s = raw.trim();
        if (s.contains("\r") || s.contains("\n")) {
            throw new IllegalArgumentException("Header value must not contain CR/LF");
        }
        return s;
    }

    private static String blankToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }

    /** Fluent builder for {@link OneAccessGatewayRequest}. */
    public static final class Builder {
        private String httpMethod = "GET";
        private String serviceCode;
        private String operationName;
        private String endpointPath;
        private String rawQueryString;
        private String acceptHeader = "application/fhir+json";
        private String contentType;
        private byte[] bodyBytes;
        private String requiredClinicalObject;
        private String requiredClinicalRights = "r";
        private Integer demographicNo;
        private String productClientIdOverride;
        private String productClientSecretOverride;
        private Integer readTimeoutOverrideSeconds;
        private String idempotencyRequestId;

        public Builder httpMethod(String httpMethod) {
            this.httpMethod = httpMethod;
            return this;
        }

        public Builder serviceCode(String serviceCode) {
            this.serviceCode = serviceCode;
            return this;
        }

        public Builder operationName(String operationName) {
            this.operationName = operationName;
            return this;
        }

        public Builder endpointPath(String endpointPath) {
            this.endpointPath = endpointPath;
            return this;
        }

        public Builder queryString(String rawQueryString) {
            this.rawQueryString = rawQueryString;
            return this;
        }

        public Builder acceptHeader(String acceptHeader) {
            this.acceptHeader = acceptHeader;
            return this;
        }

        public Builder contentType(String contentType) {
            this.contentType = contentType;
            return this;
        }

        public Builder bodyUtf8(String bodyUtf8) {
            this.bodyBytes = bodyUtf8 == null ? null : bodyUtf8.getBytes(StandardCharsets.UTF_8);
            return this;
        }

        public Builder bodyBytes(byte[] bodyBytes) {
            this.bodyBytes = bodyBytes == null ? null : Arrays.copyOf(bodyBytes, bodyBytes.length);
            return this;
        }

        public Builder requiredClinicalPrivilege(String objectName, String rights) {
            this.requiredClinicalObject = objectName;
            this.requiredClinicalRights = rights;
            return this;
        }

        public Builder demographicNo(Integer demographicNo) {
            this.demographicNo = demographicNo;
            return this;
        }

        public Builder productApiKeyOverride(String clientIdOverride, String clientSecretOverride) {
            this.productClientIdOverride = clientIdOverride;
            this.productClientSecretOverride = clientSecretOverride;
            return this;
        }

        public Builder readTimeoutOverrideSeconds(Integer readTimeoutOverrideSeconds) {
            this.readTimeoutOverrideSeconds = readTimeoutOverrideSeconds;
            return this;
        }

        public Builder idempotencyRequestId(String idempotencyRequestId) {
            this.idempotencyRequestId = idempotencyRequestId;
            return this;
        }

        public OneAccessGatewayRequest build() {
            return new OneAccessGatewayRequest(this);
        }
    }
}
