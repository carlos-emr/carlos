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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable, server-pinned runtime configuration for outbound Ontario ONE Access Provider Gateway
 * calls per ONE Access Gateway Transport Specification v1.0 (§3.0–§8.0).
 *
 * <p>Enforces:</p>
 * <ul>
 *   <li>Base origin strictly validated against {@code oneid.gateway.allowedOrigins}
 *       ({@code https://provider.ehealthontario.ca} for PROD,
 *       {@code https://provider.pst.ehealthontario.ca} for PST).</li>
 *   <li>4-part API product version strings ({@code <Major>.<minor>.<revision>.<build>}, §6.1).</li>
 *   <li>Bounded connect timeout ({@code 5s} default), bounded read timeout ({@code 15s} default,
 *       strictly capped at {@code <= 65s} to accommodate §5.1's {@code 60s} backend SLA without
 *       exhausting servlet threads), per-service concurrency cap, and {@code 1 MiB} response cap.</li>
 *   <li>Secret redaction in {@link #toString()} so {@code gatewayClientSecret} and keystore
 *       passwords are never exposed in logs or diagnostics.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public final class OneAccessGatewayConfig {

    /** Default connect timeout in seconds (§9.1). */
    public static final int DEFAULT_CONNECT_TIMEOUT_SECONDS = 5;

    /** Maximum permitted connect timeout in seconds. */
    public static final int MAX_CONNECT_TIMEOUT_SECONDS = 10;

    /** Default read timeout in seconds (§9.1). */
    public static final int DEFAULT_READ_TIMEOUT_SECONDS = 15;

    /** Hard maximum read timeout in seconds (§9.1: {@code <= 65s} for §5.1 60s backend SLA). */
    public static final int MAX_READ_TIMEOUT_SECONDS = 65;

    /** Default response payload cap in bytes (1 MiB, §9.1). */
    public static final int DEFAULT_MAX_RESPONSE_BYTES = 1024 * 1024;

    /** Hard ceiling for response payload cap in bytes (4 MiB). */
    public static final int HARD_MAX_RESPONSE_BYTES = 4 * 1024 * 1024;

    /** Default per-service bounded concurrency semaphore permits. */
    public static final int DEFAULT_MAX_CONCURRENT_PER_SERVICE = 16;

    /**
     * What the client adds to the connect and read timeouts to get its wall-clock limit on one
     * call, so that a reply that keeps trickling in cannot hold a request past both timeouts.
     */
    public static final Duration WALL_CLOCK_MARGIN = Duration.ofSeconds(2);

    /** Gateway Spec §6.1 four-part API product version format ({@code <Major>.<minor>.<revision>.<build>}). */
    public static final Pattern PRODUCT_VERSION_PATTERN = Pattern.compile("^\\d+\\.\\d+\\.\\d+\\.\\d+$");

    private final String gatewayBaseOrigin;
    private final String gatewayClientId;
    private final String gatewayClientSecret;
    private final String mtlsKeystorePath;
    private final String mtlsKeyAlias;
    private final String mtlsKeystorePassword;
    private final Map<String, String> subscribedProductVersions;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final int maxResponseBytes;
    private final int maxConcurrentPerService;

    /**
     * Constructs a validated gateway runtime configuration.
     *
     * @param gatewayBaseOrigin         String canonical HTTPS origin validated against server trust roots
     * @param gatewayClientId           String {@code X-Gtwy-Client-Id}
     * @param gatewayClientSecret       String {@code X-Gtwy-Client-Secret} of an earlier registration, or {@code null};
     *                                  gateway specification v1.1.0 no longer has it
     * @param mtlsKeystorePath          String PKCS#12 path inside {@code oneid.keystore.dir}
     * @param mtlsKeyAlias              String mTLS client certificate alias
     * @param mtlsKeystorePassword      String mTLS keystore password
     * @param subscribedProductVersions Map&lt;String, String&gt; subscribed API product paths/codes to 4-part versions
     * @param connectTimeoutSeconds     int connect timeout in seconds (1..10)
     * @param readTimeoutSeconds        int read timeout in seconds (1..65)
     * @param maxResponseBytes          int response body ceiling in bytes
     * @param maxConcurrentPerService   int per-service semaphore permits (&gt;= 1)
     */
    public OneAccessGatewayConfig(
            String gatewayBaseOrigin,
            String gatewayClientId,
            String gatewayClientSecret,
            String mtlsKeystorePath,
            String mtlsKeyAlias,
            String mtlsKeystorePassword,
            Map<String, String> subscribedProductVersions,
            int connectTimeoutSeconds,
            int readTimeoutSeconds,
            int maxResponseBytes,
            int maxConcurrentPerService) {
        this.gatewayBaseOrigin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(gatewayBaseOrigin);
        if (gatewayClientId == null || gatewayClientId.isBlank()) {
            throw new IllegalArgumentException("gatewayClientId must not be blank");
        }
        this.gatewayClientId = gatewayClientId.trim();
        this.gatewayClientSecret = (gatewayClientSecret == null || gatewayClientSecret.isBlank())
                ? null : gatewayClientSecret;
        if (mtlsKeystorePath == null || mtlsKeystorePath.isBlank()) {
            throw new IllegalArgumentException("gatewayMtlsKeystorePath must not be blank");
        }
        if (mtlsKeyAlias == null || mtlsKeyAlias.isBlank()) {
            throw new IllegalArgumentException("gatewayMtlsKeyAlias must not be blank");
        }
        this.mtlsKeystorePath = mtlsKeystorePath.trim();
        this.mtlsKeyAlias = mtlsKeyAlias.trim();
        this.mtlsKeystorePassword = mtlsKeystorePassword;

        Map<String, String> versionsCopy = new LinkedHashMap<>();
        if (subscribedProductVersions != null) {
            for (Map.Entry<String, String> entry : subscribedProductVersions.entrySet()) {
                String k = entry.getKey() != null ? entry.getKey().trim() : "";
                String v = entry.getValue() != null ? entry.getValue().trim() : "";
                if (k.isEmpty() || !PRODUCT_VERSION_PATTERN.matcher(v).matches()) {
                    throw new IllegalArgumentException(
                            "Invalid gateway subscribed product version entry for key '" + k + "'");
                }
                versionsCopy.put(k, v);
            }
        }
        this.subscribedProductVersions = Collections.unmodifiableMap(versionsCopy);

        this.connectTimeout = Duration.ofSeconds(boundedConnectSeconds(connectTimeoutSeconds));
        this.readTimeout = Duration.ofSeconds(boundedReadSeconds(readTimeoutSeconds));

        int boundedBytes = maxResponseBytes <= 0
                ? DEFAULT_MAX_RESPONSE_BYTES
                : Math.min(maxResponseBytes, HARD_MAX_RESPONSE_BYTES);
        this.maxResponseBytes = boundedBytes;
        this.maxConcurrentPerService = Math.max(1, maxConcurrentPerService);
    }

    /**
     * Resolves and validates a {@link OneAccessGatewayConfig} from an active registration profile,
     * decrypted ephemeral secrets, and server-owned trust roots.
     *
     * @param profile    OneIdRegistrationProfile active registration profile
     * @param secrets    OneIdProfileRuntimeLoader.ProfileSecrets decrypted ephemeral secrets
     * @param trustRoots OneIdDeploymentTrustRoots immutable server trust roots
     * @return OneAccessGatewayConfig validated runtime gateway configuration
     */
    public static OneAccessGatewayConfig fromActiveProfile(
            OneIdRegistrationProfile profile,
            OneIdProfileRuntimeLoader.ProfileSecrets secrets,
            OneIdDeploymentTrustRoots trustRoots) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(trustRoots, "trustRoots");
        OneIdProfileRuntimeLoader.ProfileSecrets effectiveSecrets =
                secrets != null ? secrets : OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY;

        String origin = profile.getGatewayBaseOrigin();
        if (origin == null || origin.isBlank() || !trustRoots.isAllowedGatewayUrl(origin)) {
            throw new SecurityException(
                    "Gateway base origin is missing or not allowed by server-owned oneid.gateway.allowedOrigins");
        }
        int connectSec = profile.getGatewayConnectTimeoutSeconds() > 0
                ? profile.getGatewayConnectTimeoutSeconds()
                : DEFAULT_CONNECT_TIMEOUT_SECONDS;
        int readSec = profile.getGatewayReadTimeoutSeconds() > 0
                ? Math.min(profile.getGatewayReadTimeoutSeconds(), MAX_READ_TIMEOUT_SECONDS)
                : DEFAULT_READ_TIMEOUT_SECONDS;

        return new OneAccessGatewayConfig(
                origin,
                profile.getGatewayClientId(),
                effectiveSecrets.gatewayClientSecret(),
                profile.getGatewayMtlsKeystorePath(),
                profile.getGatewayMtlsKeyAlias(),
                effectiveSecrets.gatewayMtlsKeystorePassword(),
                profile.getGatewaySubscribedProductVersions(),
                connectSec,
                readSec,
                DEFAULT_MAX_RESPONSE_BYTES,
                DEFAULT_MAX_CONCURRENT_PER_SERVICE);
    }

    /**
     * The longest one call can take under the given profile's timeouts, worked out exactly as
     * {@link #fromActiveProfile} and the client apply them: the wait for a free slot (up to the
     * connect timeout), the connect timeout, the read timeout and {@link #WALL_CLOCK_MARGIN}. It
     * holds for a call that names no read timeout of its own. A caller that must finish within
     * a limit of its own uses it to decide whether another call can still start; it needs no
     * secrets, so it can be read before any call is made.
     *
     * @param profile OneIdRegistrationProfile the active registration profile
     * @return Duration the longest one call can take
     */
    public static Duration longestCall(OneIdRegistrationProfile profile) {
        Objects.requireNonNull(profile, "profile");
        return longestCall(
                Duration.ofSeconds(boundedConnectSeconds(profile.getGatewayConnectTimeoutSeconds())),
                Duration.ofSeconds(boundedReadSeconds(profile.getGatewayReadTimeoutSeconds())));
    }

    /**
     * @return Duration the longest one call can take under this configuration, as
     *         {@link #longestCall(OneIdRegistrationProfile)} defines it
     */
    public Duration getLongestCall() {
        return longestCall(connectTimeout, readTimeout);
    }

    private static Duration longestCall(Duration connect, Duration read) {
        // The client waits up to the connect timeout for a slot, then connects and reads.
        return connect.multipliedBy(2).plus(read).plus(WALL_CLOCK_MARGIN);
    }

    private static int boundedConnectSeconds(int connectTimeoutSeconds) {
        return connectTimeoutSeconds <= 0
                ? DEFAULT_CONNECT_TIMEOUT_SECONDS
                : Math.min(connectTimeoutSeconds, MAX_CONNECT_TIMEOUT_SECONDS);
    }

    /**
     * The read timeout the gateway client applies for a profile's setting: the default when the
     * setting is 0 or less, otherwise the setting capped at {@value #MAX_READ_TIMEOUT_SECONDS}.
     * DHDR's settings page shows this value, so it states the timeout actually in force.
     *
     * @param readTimeoutSeconds int the profile's {@code gatewayReadTimeoutSeconds}
     * @return int the timeout in seconds the client uses
     */
    public static int boundedReadSeconds(int readTimeoutSeconds) {
        return readTimeoutSeconds <= 0
                ? DEFAULT_READ_TIMEOUT_SECONDS
                : Math.min(readTimeoutSeconds, MAX_READ_TIMEOUT_SECONDS);
    }

    public String getGatewayBaseOrigin() {
        return gatewayBaseOrigin;
    }

    public String getGatewayClientId() {
        return gatewayClientId;
    }

    public String getGatewayClientSecret() {
        return gatewayClientSecret;
    }

    public String getMtlsKeystorePath() {
        return mtlsKeystorePath;
    }

    public String getMtlsKeyAlias() {
        return mtlsKeyAlias;
    }

    public String getMtlsKeystorePassword() {
        return mtlsKeystorePassword;
    }

    public Map<String, String> getSubscribedProductVersions() {
        return subscribedProductVersions;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public int getMaxResponseBytes() {
        return maxResponseBytes;
    }

    public int getMaxConcurrentPerService() {
        return maxConcurrentPerService;
    }

    @Override
    public String toString() {
        return "OneAccessGatewayConfig{"
                + "gatewayBaseOrigin='" + gatewayBaseOrigin + '\''
                + ", gatewayClientId='" + gatewayClientId + '\''
                + ", gatewayClientSecret=<REDACTED>"
                + ", mtlsKeyAlias='" + mtlsKeyAlias + '\''
                + ", mtlsKeystorePassword=<REDACTED>"
                + ", connectTimeout=" + connectTimeout
                + ", readTimeout=" + readTimeout
                + ", maxResponseBytes=" + maxResponseBytes
                + '}';
    }
}
