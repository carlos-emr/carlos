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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.ChainElement;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.HostnameVerificationPolicy;
import org.apache.hc.client5.http.ssl.HttpsSupport;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.ssl.TLS;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pinned, TLS-hardened, non-redirecting, non-retrying, cookie-free HTTPS transport for all
 * outbound Ontario ONE ID OIDC calls (discovery, JWKS, token exchange, and RFC 7009 revocation).
 *
 * <p>Security invariants:</p>
 * <ul>
 *   <li>Every destination URL must be {@code https}, carry no userinfo/query/fragment or ambiguous
 *       percent-encodings, and match {@link OneIdDeploymentTrustRoots#isAllowedOidcUrl(String)}.</li>
 *   <li>In production, resolved addresses must all be globally routable public IPs (rejecting
 *       loopback, link-local, RFC 1918 site-local, CGNAT, documentation/reserved, ULA, NAT64
 *       {@code 64:ff9b::/96} and {@code 64:ff9b:1::/48}, multicast, and broadcast) with zero
 *       system-property loopback bypasses. Automated tests inject a test-only
 *       {@link HostAddressResolver} and test CA {@link SSLContext} via the test constructor.</li>
 *   <li>DNS resolution and the HTTP exchange share the same concurrency permit and wall-clock deadline.</li>
 *   <li>Resolved {@link InetAddress} entries are pinned directly onto HttpClient 5's
 *       {@link DnsResolver} while enforcing TLS 1.2/1.3 and dual hostname verification.</li>
 *   <li>Redirects, automatic retries, and cookie storage are unconditionally disabled.</li>
 *   <li>Separate bounded concurrency semaphores cap token/revocation calls at 16 and single-flight
 *       JWKS refreshes at 1, with 5s connect, 10s read, 12s wall-clock deadline, and 64 KiB body cap.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdPinnedHttpsTransport implements Closeable {

    /** Maximum concurrent OIDC token or revocation exchanges. */
    public static final int MAX_CONCURRENT_EXCHANGES = 16;

    /** Single-flight JWKS refresh permit count. */
    public static final int MAX_CONCURRENT_JWKS = 1;

    /** Default connect timeout (5 seconds). */
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** Default socket read timeout (10 seconds). */
    public static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(10);

    /** Default total wall-clock exchange deadline (12 seconds). */
    public static final Duration DEFAULT_WALL_CLOCK_TIMEOUT = Duration.ofSeconds(12);

    /** Maximum OIDC response payload size in bytes (64 KiB). */
    public static final int MAX_RESPONSE_BYTES = OneIdStrictJsonReader.MAX_OIDC_PAYLOAD_BYTES;

    /**
     * Injectable DNS address resolver interface (defaults to public-IP-enforcing system DNS;
     * tests may supply a loopback resolver without introducing any production bypass flags).
     */
    @FunctionalInterface
    public interface HostAddressResolver {
        /**
         * Resolves a host name to one or more pinned {@link InetAddress} entries.
         *
         * @param host String normalized host name
         * @return InetAddress[] resolved IP addresses
         * @throws UnknownHostException if the host cannot be resolved
         */
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    /**
     * Immutable HTTP response returned by {@link OneIdPinnedHttpsTransport}.
     *
     * @param statusCode  int HTTP status code
     * @param contentType String response Content-Type header (may be null)
     * @param bodyBytes   byte[] raw response body capped at {@link #MAX_RESPONSE_BYTES}
     * @param headers     Map&lt;String, String&gt; lowercase-keyed response headers
     */
    public record HttpResponseData(
            int statusCode,
            String contentType,
            byte[] bodyBytes,
            Map<String, String> headers) {
        public HttpResponseData {
            bodyBytes = bodyBytes == null ? new byte[0] : Arrays.copyOf(bodyBytes, bodyBytes.length);
            headers = headers == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(headers));
        }

        @Override
        public byte[] bodyBytes() {
            return Arrays.copyOf(bodyBytes, bodyBytes.length);
        }

        /**
         * Returns the response body decoded as UTF-8.
         *
         * @return String UTF-8 decoded body
         */
        public String bodyAsUtf8() {
            return new String(bodyBytes, StandardCharsets.UTF_8);
        }
    }

    /** Semaphore lane distinguishing interactive/token exchanges from single-flight JWKS fetches. */
    public enum Lane {
        EXCHANGE,
        JWKS
    }

    private final OneIdDeploymentTrustRoots trustRoots;
    private final HostAddressResolver addressResolver;
    private final boolean enforcePublicIpAddresses;
    private final SSLContext defaultSslContext;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final Duration wallClockTimeout;
    private final Semaphore exchangeSlots = new Semaphore(MAX_CONCURRENT_EXCHANGES);
    private final Semaphore jwksSlots = new Semaphore(MAX_CONCURRENT_JWKS);
    private final ExecutorService executor;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Production constructor enforcing globally routable public IPs and platform default TLS trust.
     *
     * @param trustRoots OneIdDeploymentTrustRoots immutable server-owned trust roots
     */
    public OneIdPinnedHttpsTransport(OneIdDeploymentTrustRoots trustRoots) {
        this(
                trustRoots,
                InetAddress::getAllByName,
                true,
                defaultPlatformSslContext(),
                DEFAULT_CONNECT_TIMEOUT,
                DEFAULT_READ_TIMEOUT,
                DEFAULT_WALL_CLOCK_TIMEOUT);
    }

    /**
     * Injectable constructor for local HTTPS simulator testing (supplies test resolver + test CA
     * {@link SSLContext} without exposing any production loopback bypass property).
     *
     * @param trustRoots               OneIdDeploymentTrustRoots immutable server-owned trust roots
     * @param addressResolver          HostAddressResolver host-to-address resolver
     * @param enforcePublicIpAddresses boolean true in production; false only in test harnesses
     * @param defaultSslContext        SSLContext TLS context (with test CA in unit/conformance tests)
     * @param connectTimeout           Duration socket connect timeout
     * @param readTimeout              Duration socket read timeout
     * @param wallClockTimeout         Duration whole-request wall-clock deadline
     */
    public OneIdPinnedHttpsTransport(
            OneIdDeploymentTrustRoots trustRoots,
            HostAddressResolver addressResolver,
            boolean enforcePublicIpAddresses,
            SSLContext defaultSslContext,
            Duration connectTimeout,
            Duration readTimeout,
            Duration wallClockTimeout) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
        this.addressResolver = Objects.requireNonNull(addressResolver, "addressResolver");
        this.enforcePublicIpAddresses = enforcePublicIpAddresses;
        this.defaultSslContext = Objects.requireNonNull(defaultSslContext, "defaultSslContext");
        this.connectTimeout = Objects.requireNonNull(connectTimeout, "connectTimeout");
        this.readTimeout = Objects.requireNonNull(readTimeout, "readTimeout");
        this.wallClockTimeout = Objects.requireNonNull(wallClockTimeout, "wallClockTimeout");
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    /**
     * Executes a pinned HTTPS {@code GET} request (used for JWKS and discovery metadata).
     *
     * @param url            String registered OIDC endpoint URL
     * @param lane           Lane concurrency semaphore lane
     * @param overrideSsl    SSLContext optional per-profile mTLS/TLS context (null uses default)
     * @param timeoutOverride Duration optional bounded wall-clock timeout override
     * @return HttpResponseData bounded HTTP response
     */
    public HttpResponseData get(
            String url, Lane lane, SSLContext overrideSsl, Duration timeoutOverride) {
        URI uri = validateOidcUrlSyntaxAndOrigin(url);
        HttpGet request = new HttpGet(uri);
        request.setHeader("Accept", "application/json");
        request.setHeader("Cache-Control", "no-store");
        return executePinned(uri, request, lane, overrideSsl, timeoutOverride);
    }

    /**
     * Executes a pinned HTTPS {@code POST} with {@code application/x-www-form-urlencoded} parameters
     * (used for OIDC token exchange and RFC 7009 token revocation).
     *
     * @param url             String registered OIDC endpoint URL
     * @param formParams      Map&lt;String, String&gt; form key-value pairs
     * @param overrideSsl     SSLContext optional per-profile mTLS/TLS context (null uses default)
     * @param timeoutOverride Duration optional bounded wall-clock timeout override
     * @return HttpResponseData bounded HTTP response
     */
    public HttpResponseData postForm(
            String url,
            Map<String, String> formParams,
            SSLContext overrideSsl,
            Duration timeoutOverride) {
        URI uri = validateOidcUrlSyntaxAndOrigin(url);
        HttpPost request = new HttpPost(uri);
        request.setHeader("Accept", "application/json");
        request.setHeader("Cache-Control", "no-store");
        String encodedBody = encodeFormBody(formParams);
        request.setEntity(new StringEntity(encodedBody, ContentType.APPLICATION_FORM_URLENCODED));
        return executePinned(uri, request, Lane.EXCHANGE, overrideSsl, timeoutOverride);
    }

    /**
     * Validates an OIDC endpoint URL against {@link OneIdDeploymentTrustRoots} and resolves/pins
     * its IP addresses once prior to connecting.
     *
     * @param rawUrl String candidate OIDC endpoint URL
     * @return ValidatedPinnedEndpoint validated URI + pinned InetAddress set
     */
    public ValidatedPinnedEndpoint validateAndPinOidcEndpoint(String rawUrl) {
        URI uri = validateOidcUrlSyntaxAndOrigin(rawUrl);
        return resolveAndValidateAddresses(uri);
    }

    private URI validateOidcUrlSyntaxAndOrigin(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false, "OIDC endpoint URL is blank");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.contains("%2f") || trimmed.contains("%2F") || trimmed.contains("%5c")
                || trimmed.contains("%5C") || trimmed.contains("..")) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false,
                    "OIDC endpoint URL contains ambiguous path encoding or traversal sequence");
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false, "Malformed OIDC endpoint URI", e);
        }
        if (uri.getScheme() == null || !"https".equals(uri.getScheme().toLowerCase(Locale.ROOT))) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false, "OIDC endpoint must use https");
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false,
                    "OIDC endpoint must not include userinfo, query, or fragment");
        }
        if (!trustRoots.isAllowedOidcUrl(trimmed)) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false,
                    "OIDC endpoint origin is not permitted by server-owned oneid.trust.allowedOrigins");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false, "OIDC endpoint missing host");
        }
        return uri;
    }

    private ValidatedPinnedEndpoint resolveAndValidateAddresses(URI uri) {
        String normalizedHost = uri.getHost().toLowerCase(Locale.ROOT);
        InetAddress[] resolved;
        try {
            resolved = addressResolver.resolve(normalizedHost);
        } catch (UnknownHostException e) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false,
                    "OIDC endpoint host could not be resolved", e);
        }
        if (resolved == null || resolved.length == 0) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.ENDPOINT_REJECTED, false,
                    "OIDC endpoint host resolved to zero addresses");
        }
        if (enforcePublicIpAddresses) {
            for (InetAddress address : resolved) {
                if (isDisallowedPrivateOrNonGlobalAddress(address)) {
                    throw new OneIdTransportException(
                            OneIdTransportException.Category.ENDPOINT_REJECTED, false,
                            "OIDC endpoint resolved to a disallowed private, loopback, or non-global IP address");
                }
            }
        }
        return new ValidatedPinnedEndpoint(uri, normalizedHost, resolved);
    }

    /**
     * Checks whether an {@link InetAddress} belongs to any loopback, link-local, RFC 1918, CGNAT,
     * documentation, reserved, ULA, NAT64 ({@code 64:ff9b::/96} and {@code 64:ff9b:1::/48}),
     * multicast, broadcast, or non-global range disallowed for production egress.
     *
     * @param address InetAddress resolved IP address
     * @return boolean {@code true} if the address is private or non-globally routable
     */
    public static boolean isDisallowedPrivateOrNonGlobalAddress(InetAddress address) {
        if (address == null
                || address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] octets = address.getAddress();
        if (octets.length == 4) {
            return isDisallowedIpv4(octets[0] & 0xff, octets[1] & 0xff, octets[2] & 0xff, octets[3] & 0xff);
        }
        if (octets.length == 16) {
            // IPv4-mapped IPv6 ::ffff:0:0/96 -> enforce full IPv4 non-global rules on the embedded IPv4 address.
            boolean ipv4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (octets[i] != 0) {
                    ipv4Mapped = false;
                    break;
                }
            }
            if (ipv4Mapped && (octets[10] & 0xff) == 0xff && (octets[11] & 0xff) == 0xff) {
                return isDisallowedIpv4(octets[12] & 0xff, octets[13] & 0xff, octets[14] & 0xff, octets[15] & 0xff);
            }
            int b0 = octets[0] & 0xff;
            int b1 = octets[1] & 0xff;
            int b2 = octets[2] & 0xff;
            int b3 = octets[3] & 0xff;
            // Only IANA Global Unicast 2000::/3 is globally routable on the public Internet.
            // This automatically rejects ::/128, ::1/128, 64:ff9b::/96, 64:ff9b:1::/48, 100::/64,
            // fc00::/7 (ULA), fe80::/10, ff00::/8, and all other non-global/unassigned prefixes.
            if ((b0 & 0xe0) != 0x20) {
                return true;
            }
            // Reject special-purpose non-global allocations inside 2000::/3:
            // 2001:db8::/32 (documentation), 2001:0000::/32 (Teredo), 2001:0002::/48 (benchmarking),
            // 2001:0010::/28 & 2001:0020::/28 (ORCHID/ORCHIDv2), 2002::/16 (6to4), 3fff::/20 (RFC 9637 doc).
            if (b0 == 0x20 && b1 == 0x01) {
                if (b2 == 0x0d && b3 == 0xb8) {
                    return true;
                }
                if (b2 == 0x00 && b3 == 0x00) {
                    return true;
                }
                if (b2 == 0x00 && b3 == 0x02 && octets[4] == 0 && octets[5] == 0) {
                    return true;
                }
                if (b2 == 0x00 && ((b3 & 0xf0) == 0x10 || (b3 & 0xf0) == 0x20)) {
                    return true;
                }
            }
            if (b0 == 0x20 && b1 == 0x02) {
                return true;
            }
            return b0 == 0x3f && b1 == 0xff && (b2 & 0xf0) == 0x00;
        }
        return true;
    }

    private static boolean isDisallowedIpv4(int first, int second, int third, int fourth) {
        // 0.0.0.0/8 ("This network")
        if (first == 0) {
            return true;
        }
        // 10.0.0.0/8 (RFC 1918), 127.0.0.0/8 (loopback)
        if (first == 10 || first == 127) {
            return true;
        }
        // 100.64.0.0/10 (RFC 6598 CGNAT)
        if (first == 100 && second >= 64 && second <= 127) {
            return true;
        }
        // 169.254.0.0/16 (link-local), 172.16.0.0/12 (RFC 1918)
        if ((first == 169 && second == 254) || (first == 172 && second >= 16 && second <= 31)) {
            return true;
        }
        // 192.0.0.0/24 (IETF protocol assignments), 192.0.2.0/24 (TEST-NET-1), 192.88.99.0/24 (6to4), 192.168.0.0/16
        if (first == 192 && ((second == 0 && (third == 0 || third == 2))
                || (second == 88 && third == 99)
                || second == 168)) {
            return true;
        }
        // 198.18.0.0/15 (benchmarking), 198.51.100.0/24 (TEST-NET-2)
        if (first == 198 && (second == 18 || second == 19 || (second == 51 && third == 100))) {
            return true;
        }
        // 203.0.113.0/24 (TEST-NET-3)
        if (first == 203 && second == 0 && third == 113) {
            return true;
        }
        // 224.0.0.0/4 (multicast) and 240.0.0.0/4 (reserved + 255.255.255.255 broadcast)
        return first >= 224;
    }

    private HttpResponseData executePinned(
            URI uri,
            HttpUriRequestBase request,
            Lane lane,
            SSLContext overrideSsl,
            Duration timeoutOverride) {
        if (closed.get()) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.BUSY_OR_CLOSED, false, "ONE ID HTTPS transport is closed");
        }
        Semaphore semaphore = lane == Lane.JWKS ? jwksSlots : exchangeSlots;
        if (!semaphore.tryAcquire()) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.BUSY_OR_CLOSED, false,
                    "ONE ID outbound concurrency limit reached for lane " + lane);
        }

        Duration effectiveDeadline = timeoutOverride != null && timeoutOverride.compareTo(wallClockTimeout) < 0
                ? timeoutOverride
                : wallClockTimeout;
        Duration effectiveRead = timeoutOverride != null && timeoutOverride.compareTo(readTimeout) < 0
                ? timeoutOverride
                : readTimeout;
        SSLContext sslContext = overrideSsl != null ? overrideSsl : defaultSslContext;
        AtomicBoolean requestDispatched = new AtomicBoolean(false);

        Future<HttpResponseData> future = null;
        try {
            future = executor.submit(() -> {
                ValidatedPinnedEndpoint endpoint = resolveAndValidateAddresses(uri);
                return runHttpExchange(endpoint, request, sslContext, effectiveRead, requestDispatched);
            });
            return future.get(effectiveDeadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            throw new OneIdTransportException(
                    OneIdTransportException.Category.BUSY_OR_CLOSED, false,
                    "ONE ID HTTPS transport executor rejected task (transport closing)", e);
        } catch (TimeoutException e) {
            request.abort();
            if (future != null) {
                future.cancel(true);
            }
            boolean mayHaveBeenSent = requestDispatched.get();
            throw new OneIdTransportException(
                    OneIdTransportException.Category.AMBIGUOUS_NETWORK_TIMEOUT, mayHaveBeenSent,
                    "ONE ID outbound HTTPS call exceeded wall-clock deadline", e);
        } catch (InterruptedException e) {
            request.abort();
            if (future != null) {
                future.cancel(true);
            }
            Thread.currentThread().interrupt();
            boolean mayHaveBeenSent = requestDispatched.get();
            throw new OneIdTransportException(
                    OneIdTransportException.Category.AMBIGUOUS_NETWORK_TIMEOUT, mayHaveBeenSent,
                    "ONE ID outbound HTTPS call was interrupted", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof OneIdTransportException ote) {
                throw ote;
            }
            boolean mayHaveBeenSent = requestDispatched.get();
            if (cause instanceof SSLException) {
                if (mayHaveBeenSent) {
                    throw new OneIdTransportException(
                            OneIdTransportException.Category.AMBIGUOUS_NETWORK_TIMEOUT, true,
                            "ONE ID TLS error occurred after request dispatch; remote outcome is unknown", cause);
                }
                throw new OneIdTransportException(
                        OneIdTransportException.Category.TLS_FAILURE, false,
                        "ONE ID TLS/mTLS handshake or hostname verification failed", cause);
            }
            if (cause instanceof SocketTimeoutException) {
                throw new OneIdTransportException(
                        OneIdTransportException.Category.AMBIGUOUS_NETWORK_TIMEOUT, mayHaveBeenSent,
                        "ONE ID outbound socket timed out", cause);
            }
            throw new OneIdTransportException(
                    OneIdTransportException.Category.IO_FAILURE, mayHaveBeenSent,
                    "ONE ID outbound HTTPS exchange failed", cause);
        } finally {
            semaphore.release();
        }
    }

    private HttpResponseData runHttpExchange(
            ValidatedPinnedEndpoint endpoint,
            HttpUriRequestBase request,
            SSLContext sslContext,
            Duration effectiveRead,
            AtomicBoolean requestDispatched) throws IOException {
        ConnectionConfig connConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(connectTimeout.toMillis()))
                .setSocketTimeout(Timeout.ofMilliseconds(effectiveRead.toMillis()))
                .build();

        PoolingHttpClientConnectionManager cm = PoolingHttpClientConnectionManagerBuilder.create()
                .setMaxConnTotal(2)
                .setMaxConnPerRoute(2)
                .setDefaultConnectionConfig(connConfig)
                .setDnsResolver(endpoint.pinnedDnsResolver())
                .setTlsSocketStrategy(ClientTlsStrategyBuilder.create()
                        .setTlsVersions(TLS.V_1_2, TLS.V_1_3)
                        .setSslContext(sslContext)
                        .setHostVerificationPolicy(HostnameVerificationPolicy.BOTH)
                        .setHostnameVerifier(HttpsSupport.getDefaultHostnameVerifier())
                        .buildClassic())
                .build();

        RequestConfig reqConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(connectTimeout.toMillis()))
                .setResponseTimeout(Timeout.ofMilliseconds(effectiveRead.toMillis()))
                .setRedirectsEnabled(false)
                .build();

        try (CloseableHttpClient client = HttpClients.custom()
                .setConnectionManager(cm)
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .setDefaultRequestConfig(reqConfig)
                .addExecInterceptorAfter(
                        ChainElement.CONNECT.name(),
                        "oneid-dispatch-tracker",
                        (req, scope, chain) -> {
                            requestDispatched.set(true);
                            return chain.proceed(req, scope);
                        })
                .build()) {
            return client.execute(request, OneIdPinnedHttpsTransport::readBoundedResponse);
        } finally {
            cm.close(CloseMode.IMMEDIATE);
        }
    }

    private static HttpResponseData readBoundedResponse(ClassicHttpResponse response) throws IOException {
        int status = response.getCode();
        Map<String, String> headers = new LinkedHashMap<>();
        for (Header h : response.getHeaders()) {
            headers.putIfAbsent(h.getName().toLowerCase(Locale.ROOT), h.getValue());
        }
        String contentType = headers.get("content-type");
        byte[] body = new byte[0];
        HttpEntity entity = response.getEntity();
        if (entity != null) {
            try (InputStream in = entity.getContent()) {
                body = readCappedBytes(in, MAX_RESPONSE_BYTES);
            }
        }
        return new HttpResponseData(status, contentType, body, headers);
    }

    private static byte[] readCappedBytes(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new OneIdTransportException(
                        OneIdTransportException.Category.RESPONSE_SIZE_OR_ENCODING, true,
                        "ONE ID response exceeded maximum size cap of " + maxBytes + " bytes");
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private static String encodeFormBody(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            sb.append('=');
            sb.append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static SSLContext defaultPlatformSslContext() {
        try {
            return SSLContext.getDefault();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Default TLS SSLContext is unavailable", e);
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            executor.shutdownNow();
        }
    }

    /**
     * Validated HTTPS endpoint paired with its single-resolution pinned IP address set.
     */
    public static final class ValidatedPinnedEndpoint {
        private final URI uri;
        private final String normalizedHost;
        private final InetAddress[] pinnedAddresses;

        ValidatedPinnedEndpoint(URI uri, String normalizedHost, InetAddress[] pinnedAddresses) {
            this.uri = uri;
            this.normalizedHost = normalizedHost;
            this.pinnedAddresses = pinnedAddresses.clone();
        }

        public URI uri() {
            return uri;
        }

        public String normalizedHost() {
            return normalizedHost;
        }

        public DnsResolver pinnedDnsResolver() {
            InetAddress[] copy = pinnedAddresses.clone();
            return new DnsResolver() {
                @Override
                public InetAddress[] resolve(String host) throws UnknownHostException {
                    if (host == null || !normalizedHost.equals(host.toLowerCase(Locale.ROOT))) {
                        throw new UnknownHostException("Host does not match pinned ONE ID endpoint");
                    }
                    return copy.clone();
                }

                @Override
                public String resolveCanonicalHostname(String host) throws UnknownHostException {
                    if (host == null || !normalizedHost.equals(host.toLowerCase(Locale.ROOT))) {
                        throw new UnknownHostException("Host does not match pinned ONE ID endpoint");
                    }
                    return normalizedHost;
                }
            };
        }
    }
}
