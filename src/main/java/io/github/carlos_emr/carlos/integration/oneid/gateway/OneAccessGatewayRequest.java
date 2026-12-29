/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.gateway;

import io.github.carlos_emr.carlos.integration.oneid.audit.OneAccessGatewayTransactionLogService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;

import java.net.URI;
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
 * <p>Four options are off unless a caller sets them: {@link Builder#targetOrigin(String)} sends
 * the call to another server-allowed gateway origin than the profile's;
 * {@link Builder#requireGrantId(Long)} binds the call to one browser grant;
 * {@link Builder#retainErrorBody(boolean)} keeps the body of an error response; and
 * {@link Builder#maxResponseBytesOverride(Integer)} changes the response size limit for one call.</p>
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
    private final String targetOrigin;
    private final Long requiredGrantId;
    private final boolean retainErrorBody;
    private final Integer maxResponseBytesOverride;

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
        if (pathOnly.contains("/../") || pathOnly.endsWith("/..") || lowerPath.contains("%2e")
                || lowerPath.contains("%2f") || lowerPath.contains("%5c") || lowerPath.contains("%00")
                || containsControlChar(pathOnly)) {
            throw new IllegalArgumentException("endpointPath contains disallowed traversal, control char, or encoded separator");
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
            if (effectiveQuery.contains("#") || containsControlChar(effectiveQuery)) {
                throw new IllegalArgumentException("queryString contains disallowed control or fragment characters");
            }
        }

        String idemId = blankToNull(b.idempotencyRequestId);
        if (idemId != null && !REQUEST_ID_PATTERN.matcher(idemId).matches()) {
            throw new IllegalArgumentException("idempotencyRequestId must match [A-Za-z0-9._-]{8,64}");
        }

        String origin = blankToNull(b.targetOrigin);
        if (origin != null) {
            // An origin and nothing else: a path, query or fragment here would be dropped silently
            // when the URL is built from the origin and endpointPath.
            String canonical;
            try {
                canonical = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(origin);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("targetOrigin must be an https origin", ex);
            }
            URI originUri = URI.create(origin);
            String originPath = originUri.getRawPath();
            if ((originPath != null && !originPath.isEmpty() && !"/".equals(originPath))
                    || originUri.getRawQuery() != null || originUri.getRawFragment() != null) {
                throw new IllegalArgumentException("targetOrigin must not carry a path, query or fragment");
            }
            origin = canonical;
        }
        if (b.requiredGrantId != null && b.requiredGrantId <= 0) {
            throw new IllegalArgumentException("requireGrantId must be a positive grant id");
        }
        if (b.maxResponseBytesOverride != null && b.maxResponseBytesOverride <= 0) {
            throw new IllegalArgumentException("maxResponseBytesOverride must be positive");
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
        this.targetOrigin = origin;
        this.requiredGrantId = b.requiredGrantId;
        this.retainErrorBody = b.retainErrorBody;
        this.maxResponseBytesOverride = b.maxResponseBytesOverride;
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

    /**
     * Returns the canonical HTTPS origin to send this call to instead of the profile's gateway
     * origin, or {@code null} to use the profile's. The client accepts it only when it is in the
     * server-owned {@code oneid.gateway.allowedOrigins} list.
     *
     * @return String canonical HTTPS origin, or {@code null}
     */
    public String getTargetOrigin() {
        return targetOrigin;
    }

    /**
     * Returns the id of the only browser grant this call may be sent under, or {@code null} when
     * the call is not bound to one.
     *
     * @return Long required {@code oneid_browser_grant.id}, or {@code null}
     */
    public Long getRequiredGrantId() {
        return requiredGrantId;
    }

    /**
     * Says whether the body of a response that is not a success is kept for the caller.
     *
     * @return boolean {@code true} to keep an error response's body
     */
    public boolean isRetainErrorBody() {
        return retainErrorBody;
    }

    /**
     * Returns the response size limit for this call in bytes, or {@code null} to use the gateway
     * configuration's. The client never reads past its hard ceiling whatever this says.
     *
     * @return Integer positive byte limit, or {@code null}
     */
    public Integer getMaxResponseBytesOverride() {
        return maxResponseBytesOverride;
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
        private String targetOrigin;
        private Long requiredGrantId;
        private boolean retainErrorBody;
        private Integer maxResponseBytesOverride;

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

        /**
         * Sends the call to this HTTPS origin instead of the active profile's gateway origin.
         * Used for a service whose address arrives in the ONE ID launch context. The value must be
         * an origin only; the client refuses any origin outside the server-owned
         * {@code oneid.gateway.allowedOrigins} list, and the audit row records the origin used.
         *
         * @param targetOrigin String HTTPS origin, or {@code null}/blank for the profile's
         * @return Builder this builder
         */
        public Builder targetOrigin(String targetOrigin) {
            this.targetOrigin = targetOrigin;
            return this;
        }

        /**
         * Binds the call to one browser grant. When the session's gateway grant is a different one
         * by the time the call is made, nothing is sent and the response carries the pre-flight
         * reason {@code GATEWAY_GRANT_CHANGED}. A caller that reads launch context from a grant
         * and then makes several calls uses this so that none of them goes out under another
         * organisation's grant.
         *
         * @param grantId Long the {@code oneid_browser_grant.id} the call must use, or {@code null}
         * @return Builder this builder
         */
        public Builder requireGrantId(Long grantId) {
            this.requiredGrantId = grantId;
            return this;
        }

        /**
         * Keeps the body of a response whose status is not 200, 201 or 204, which is otherwise
         * discarded. It is read through
         * {@link OneAccessGatewayResponse#getErrorBodyBytes()}; the success accessors are unchanged.
         *
         * @param retainErrorBody boolean {@code true} to keep an error response's body
         * @return Builder this builder
         */
        public Builder retainErrorBody(boolean retainErrorBody) {
            this.retainErrorBody = retainErrorBody;
            return this;
        }

        /**
         * Sets the response size limit for this call, in bytes, in place of the gateway
         * configuration's default. The client caps it at
         * {@link OneAccessGatewayConfig#HARD_MAX_RESPONSE_BYTES}.
         *
         * @param maxResponseBytes Integer positive byte limit, or {@code null} for the default
         * @return Builder this builder
         */
        public Builder maxResponseBytesOverride(Integer maxResponseBytes) {
            this.maxResponseBytesOverride = maxResponseBytes;
            return this;
        }

        public OneAccessGatewayRequest build() {
            return new OneAccessGatewayRequest(this);
        }
    }

    private static boolean containsControlChar(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                return true;
            }
        }
        return false;
    }
}
