/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.app;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.utility.LogSafe;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Per-IP rate-limiting filter for CARLOS EMR.
 *
 * <p>Implements a fixed-window counter algorithm to limit the number of HTTP requests
 * per client IP bucket within a configurable time window. IPv4 addresses (including
 * IPv4-mapped IPv6 literals) are keyed per {@code /32}, while IPv6 addresses are masked
 * to a configurable network prefix (default {@code /64}) to prevent interface-identifier
 * rotation bypasses. Supports per-path rate tiers, detect/enforce mode, IP exemptions,
 * and PHI-safe audit logging.</p>
 *
 * <p><strong>Standards Alignment:</strong></p>
 * <ul>
 *   <li>NIST SP 800-53 SC-5 — Denial-of-Service Protection</li>
 *   <li>NIST SP 800-53 SI-4 — System Monitoring (detect mode)</li>
 *   <li>OWASP Top 10 A07 — Identification and Authentication Failures (brute force)</li>
 *   <li>OWASP CRS 912xxx — DoS Protection rules</li>
 *   <li>OWASP ASVS 4.0 §11.1.4 — Rate limiting on authentication endpoints</li>
 * </ul>
 *
 * <p><strong>Configuration</strong> (via {@code carlos.properties}). The shipped file enforces
 * rate limiting with the values below. In parentheses is what this filter uses instead when a key
 * is missing or its value is unusable:</p>
 * <ul>
 *   <li>{@code WAF_RATE_LIMIT_ENABLED} — master toggle; only {@code true}, {@code yes} or
 *       {@code on}, in any letter case, turn it on (shipped: true; missing or any other value:
 *       off)</li>
 *   <li>{@code WAF_RATE_LIMIT_MODE} — {@code enforce} (block with 429) or {@code detect}
 *       (log only), in any letter case (shipped: enforce; missing, blank or any other value:
 *       detect, with a warning for an unrecognised value)</li>
 *   <li>{@code WAF_RATE_LIMIT_DEFAULT_REQUESTS} — global requests per window (shipped: 3000;
 *       missing, blank, not an integer or not positive: 100)</li>
 *   <li>{@code WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS} — global window duration (shipped: 60;
 *       same rule, falls back to 60)</li>
 *   <li>{@code WAF_RATE_LIMIT_PATHS} — comma-separated path-specific tiers, format:
 *       {@code /login=30/60,/ws/=1200/60} (a path ending in "/" matches as a prefix). An entry
 *       that does not parse or holds a number that is not positive is skipped with a warning; a
 *       missing key means no path tiers.</li>
 *   <li>{@code WAF_RATE_LIMIT_INDEPENDENT_PATHS} — comma-separated tiers, each named exactly as in
 *       {@code WAF_RATE_LIMIT_PATHS}, whose requests are counted on that tier alone and neither use
 *       nor wait for the global counter (shipped: {@code /ws/rs/soapTokens}; missing: none). An
 *       entry that is not a tier is skipped with a warning.</li>
 *   <li>{@code WAF_RATE_LIMIT_EXEMPT_IPS} — comma-separated IPs exempt from limiting
 *       (missing: loopback addresses; present but empty: no exemptions). Forwarded traffic
 *       never inherits an exemption from loopback or an unresolved proxy.</li>
 *   <li>{@code WAF_RATE_LIMIT_IPV6_PREFIX_LENGTH} — IPv6 prefix length used to aggregate client
 *       counters (shipped: 64; valid range 1–128, falls back to 64)</li>
 *   <li>{@code WAF_RATE_LIMIT_MAX_COUNTERS} — maximum retained counter entries in the bounded
 *       Caffeine cache (shipped: 50000)</li>
 *   <li>{@code WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS} — periodic cache maintenance interval
 *       for idle expiry reclamation (shipped: 300; same rule as the other numbers, falls back to 300)</li>
 * </ul>
 *
 * <p><strong>Thread Safety:</strong> Counter storage uses a bounded Caffeine {@link Cache}
 * with W-TinyLFU eviction and per-entry access expiry for O(1) lock-free reads and per-key
 * atomic creation without a global filter monitor. Each {@link FixedWindowCounter} uses an
 * {@link AtomicInteger} for the request count and {@code synchronized} only on the rare
 * window-reset path.</p>
 *
 * <p><strong>Filter Chain Position:</strong> Should be first in the WAF layer, after the
 * monitoring filter. If the application is behind a reverse proxy, ensure
 * {@code XforwardHeaderFilter} is mapped before this filter so rate limiting uses the
 * real client IP.</p>
 *
 * @since 2026-04-05
 */
public final class RateLimitFilter implements Filter {

    /**
     * Dedicated SLF4J logger category for WAF rate-limit events.
     * PHI-safe: logs IP, URI, and rule name only — never request parameter values.
     */
    private static final Logger logger = LoggerFactory.getLogger("waf.ratelimit");
    private static final int DEFAULT_MAX_COUNTERS = 50_000;
    static final String IPV6_PREFIX_LENGTH_PROPERTY = "WAF_RATE_LIMIT_IPV6_PREFIX_LENGTH";
    static final int DEFAULT_IPV6_PREFIX_LENGTH = 64;
    private static final int MIN_IPV6_PREFIX_LENGTH = 1;
    private static final int MAX_IPV6_PREFIX_LENGTH = 128;

    // --- Configuration fields (effectively final after init()) ---

    /** Whether rate limiting is enabled (WAF_RATE_LIMIT_ENABLED). */
    private boolean enabled;

    /**
     * Whether the filter is in enforce mode ({@code true}) or detect mode ({@code false}).
     * In enforce mode, rate-limited requests receive a 429 response.
     * In detect mode, violations are logged but the request continues.
     */
    private boolean enforcing;

    /** Global default maximum requests per window (WAF_RATE_LIMIT_DEFAULT_REQUESTS). */
    private int defaultRequests;

    /** Global default window duration in seconds (WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS). */
    private int defaultWindowSeconds;

    /**
     * Per-path rate configurations. Key is the URL path prefix; value is the rate config.
     * Checked before the global default. More specific paths take precedence.
     */
    private Map<String, RateConfig> pathRates;

    /**
     * Path tiers counted on their own counter alone, not also on the global counter
     * (WAF_RATE_LIMIT_INDEPENDENT_PATHS). Holds only keys of {@link #pathRates}, so every path
     * here keeps a limit of its own.
     */
    private Set<String> independentPaths = Collections.emptySet();

    /** Configured client IP addresses that are exempt from rate limiting. */
    private Set<String> exemptIps = Collections.emptySet();

    /** Canonical exact-host forms of {@link #exemptIps} (IPv4 /32 or IPv6 /128, never /64-masked). */
    private Set<String> normalizedExemptIps = Collections.emptySet();

    /** IPv6 prefix length used to aggregate client counters (default /64). */
    private int ipv6PrefixLength = DEFAULT_IPV6_PREFIX_LENGTH;


    /** Trusted reverse-proxy addresses used to decide whether X-Forwarded-For mismatch warnings are actionable. */
    private Set<String> trustedProxyIps = Collections.emptySet();
    private Set<XforwardHeaderFilter.CidrRange> trustedProxyCidrs = Collections.emptySet();

    // --- Runtime state ---

    /**
     * Bounded counter cache. Key format:
     * <ul>
     *   <li>Global counter: {@code normalizedClientKey} (IPv4 address or IPv6 {@code /prefix})</li>
     *   <li>Path-specific counter: {@code normalizedClientKey|pathKey}</li>
     * </ul>
     */
    private Cache<String, FixedWindowCounter> counters;
    private Cache<String, Boolean> forwardedAddressWarningIps;

    /** Background thread for periodic Caffeine maintenance so idle expired counters are reclaimed. */
    private ScheduledExecutorService cleanupScheduler;

    /**
     * Clock supplier used to obtain the current time in milliseconds.
     * Defaults to {@link System#currentTimeMillis()}; may be replaced in tests for
     * deterministic timing control without wall-clock delays.
     */
    private LongSupplier clock = System::currentTimeMillis;

    /** Whether a deterministic test clock was injected via {@link #setClock(LongSupplier)}. */
    private boolean customClock;

    /**
     * Initialises the filter by loading all configuration from {@link CarlosProperties}.
     *
     * @param filterConfig the servlet container filter configuration (not used; all config
     *                     comes from {@code CarlosProperties})
     * @throws ServletException if initialisation fails
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        CarlosProperties props = CarlosProperties.getInstance();

        enabled = props.isPropertyActive("WAF_RATE_LIMIT_ENABLED");
        if (!enabled) {
            logger.info("Rate limit filter: disabled (WAF_RATE_LIMIT_ENABLED is not set to true/yes/on)");
            return;
        }

        String mode = props.getProperty("WAF_RATE_LIMIT_MODE");
        if (mode == null || mode.isEmpty()) {
            mode = "detect";
        }
        String normalizedMode = mode.trim();
        if ("enforce".equalsIgnoreCase(normalizedMode)) {
            enforcing = true;
        } else if ("detect".equalsIgnoreCase(normalizedMode)) {
            enforcing = false;
        } else {
            enforcing = false;
            logger.warn("Rate limit filter: unrecognized WAF_RATE_LIMIT_MODE '{}'; defaulting to detect mode",
                    normalizedMode);
        }

        defaultRequests = getIntProperty(props, "WAF_RATE_LIMIT_DEFAULT_REQUESTS", 100);
        defaultWindowSeconds = getIntProperty(props, "WAF_RATE_LIMIT_DEFAULT_WINDOW_SECONDS", 60);
        int maxCounterEntries = getIntProperty(props, "WAF_RATE_LIMIT_MAX_COUNTERS", DEFAULT_MAX_COUNTERS);
        ipv6PrefixLength = getBoundedIntProperty(
                props, IPV6_PREFIX_LENGTH_PROPERTY, DEFAULT_IPV6_PREFIX_LENGTH,
                MIN_IPV6_PREFIX_LENGTH, MAX_IPV6_PREFIX_LENGTH);

        String pathsConfig = props.getProperty("WAF_RATE_LIMIT_PATHS");
        pathRates = parsePathRates(pathsConfig != null ? pathsConfig : "");
        independentPaths = parseIndependentPaths(props.getProperty("WAF_RATE_LIMIT_INDEPENDENT_PATHS"), pathRates);

        String exemptConfig = props.getProperty("WAF_RATE_LIMIT_EXEMPT_IPS");
        // Both ::1 and 0:0:0:0:0:0:0:1 represent IPv6 loopback — both are included because
        // different JVMs/platforms may return either compressed or full form from getRemoteAddr().
        exemptIps = parseCsv(exemptConfig != null ? exemptConfig : "127.0.0.1,::1,0:0:0:0:0:0:0:1");
        normalizedExemptIps = normalizeExemptIps(exemptIps);
        String trustedIpConfig = props.getProperty(XforwardHeaderFilter.TRUSTED_PROXY_IPS_PROPERTY);
        String trustedCidrConfig = props.getProperty(XforwardHeaderFilter.TRUSTED_PROXY_CIDRS_PROPERTY);
        trustedProxyIps = XforwardHeaderFilter.parseCsv(trustedIpConfig != null ? trustedIpConfig : "");
        trustedProxyCidrs = XforwardHeaderFilter.parseCidrs(trustedCidrConfig != null ? trustedCidrConfig : "");

        Ticker cacheTicker = customClock ? monotonicClockTicker(clock) : Ticker.systemTicker();
        counters = Caffeine.newBuilder()
                .maximumSize(maxCounterEntries)
                .ticker(cacheTicker)
                .expireAfter(new CounterExpiry())
                .build();
        forwardedAddressWarningIps = Caffeine.newBuilder()
                .maximumSize(maxCounterEntries)
                .ticker(cacheTicker)
                .expireAfterAccess(defaultWindowSeconds * 2L, TimeUnit.SECONDS)
                .build();

        int cleanupInterval = getIntProperty(props, "WAF_RATE_LIMIT_CLEANUP_INTERVAL_SECONDS", 300);
        cleanupScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "waf-ratelimit-cleanup");
            t.setDaemon(true);
            return t;
        });
        cleanupScheduler.scheduleAtFixedRate(
                this::evictStaleCounters, cleanupInterval, cleanupInterval, TimeUnit.SECONDS);

        logger.info("Rate limit filter: mode={}, default={}/{}, ipv6-prefix=/{}, max-counters={}, paths={}, independent-paths={}, exempt-ips={}",
                enforcing ? "enforce" : "detect",
                defaultRequests, defaultWindowSeconds, ipv6PrefixLength, maxCounterEntries,
                pathRates.size(), independentPaths.size(), exemptIps.size());
    }

    /**
     * Applies rate limiting to the incoming request.
     *
     * <p>Processing steps:</p>
     * <ol>
     *   <li>If disabled, pass through immediately.</li>
     *   <li>Extract client IP from {@code request.getRemoteAddr()}.</li>
     *   <li>Apply exact client exemptions after proxy resolution.</li>
     *   <li>Find the most specific path tier. Unless that tier is independent, increment the
     *       global counter first; then, if a tier matched, increment its counter as well
     *       (defense-in-depth — both are checked for every tier that is not independent). If a
     *       limit is exceeded, log and (in enforce mode) send 429.</li>
     * </ol>
     *
     * <p>Logs retain IP, rule category and numeric limits; request/configured paths and parameter values are omitted.</p>
     *
     * @param request  the incoming servlet request
     * @param response the outgoing servlet response
     * @param chain    the filter chain
     * @throws IOException      if an I/O error occurs
     * @throws ServletException if a servlet error occurs
     */
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        if (!enabled) {
            chain.doFilter(request, response);
            return;
        }

        if (!(request instanceof HttpServletRequest)) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String clientIp = httpRequest.getRemoteAddr();
        boolean exemptIp = isExemptIp(clientIp);
        String forwardedClient = extractForwardedClient(httpRequest);
        if (forwardedClient != null) {
            warnIfForwardedAddressWasNotApplied(clientIp, forwardedClient, exemptIp);
        }

        if (exemptIp && (forwardedClient == null || isResolvedClient(clientIp))) {
            chain.doFilter(request, response);
            return;
        }

        // Normalize the rate-limit bucket key after exact-host exemption checks:
        // IPv4 (including IPv4-mapped IPv6) stays /32; IPv6 aggregates per configured prefix (default /64).
        String rateKey = normalizeRateLimitKey(clientIp, ipv6PrefixLength);

        // Match tiers against the path the container will run, not the raw URI: Tomcat decodes and
        // normalises the path, so /%6cogin, //login and /./login all run /login and must count
        // against the /login tier.
        String path = ContainerRequestPath.of(httpRequest);
        String matchedPath = findMatchingPath(path);

        // An independent tier is counted on its own counter alone. The address's global allowance
        // is shared with all its other traffic (static assets included, and a stolen SOAP token's
        // flood), so if it also applied here, that traffic could refuse the one request meant to
        // stop the flood: revoking the token. The tier's own limit still bounds a flood aimed at
        // the route itself.
        if (matchedPath == null || !independentPaths.contains(matchedPath)) {
            FixedWindowCounter globalCounter =
                    counterFor(rateKey, defaultRequests, defaultWindowSeconds * 1000L);
            if (refused(globalCounter, null, rateKey, path, httpResponse)) {
                return;
            }
        }

        // Check path-specific counter (defense-in-depth: every other tier is counted against both
        // the global counter and its own)
        if (matchedPath != null) {
            RateConfig pathConfig = pathRates.get(matchedPath);
            String counterKey = rateKey + "|" + matchedPath;
            // Each successful sign-in displays the challenge and then submits proof. Keep the
            // full proof budget for the shared clinic address without increasing the POST limit.
            if ("/oneId/directChallenge".equals(matchedPath) && "POST".equalsIgnoreCase(httpRequest.getMethod())) {
                counterKey += "|POST";
            }
            FixedWindowCounter pathCounter = counterFor(
                    counterKey, pathConfig.requests, pathConfig.windowSeconds * 1000L);
            if (refused(pathCounter, pathConfig, rateKey, path, httpResponse)) {
                return;
            }
        }

        chain.doFilter(request, response);
    }

    /**
     * Counts one request on {@code counter}. Over the limit, logs the event and, in enforce mode,
     * answers 429 with {@code Retry-After}; detect mode only logs.
     *
     * @param counter    the counter to charge
     * @param pathConfig the tier the counter belongs to, or {@code null} for the global counter
     * @param clientIp   the client address, for the log line
     * @param response   the response that carries the 429
     * @param path container route for selecting the response format
     * @return {@code true} when the request was refused and must not reach the chain
     * @throws IOException if sending the 429 fails
     */
    // The JSON body below is two constants around the number of the request, a UUID; nothing from
    // the request reaches the writer, and the response is typed application/json. SpotBugs flags
    // any servlet writer fed a non-constant string, so the false positive is suppressed here.
    @SuppressFBWarnings(value = "XSS_SERVLET",
            justification = "The body is a constant JSON template around a server-generated UUID; no request data is written.")
    private boolean refused(FixedWindowCounter counter, RateConfig pathConfig, String clientIp,
            String path, HttpServletResponse response) throws IOException {
        if (counter.tryAcquire()) {
            return false;
        }
        String event = enforcing ? "BLOCK" : "DETECT";
        if (pathConfig == null) {
            logger.warn("RATE {}: ip={} rule=rate-limit-global", event, LogSafe.sanitize(clientIp));
        } else {
            logger.warn("RATE {}: ip={} rule=rate-limit-path limit={} windowSeconds={}", event,
                    LogSafe.sanitize(clientIp), LogSafe.sanitizeObject(pathConfig.requests),
                    LogSafe.sanitizeObject(pathConfig.windowSeconds));
        }
        if (!enforcing) {
            return false;
        }
        if (!response.isCommitted()) {
            response.setHeader("Retry-After", String.valueOf(counter.retryAfterSeconds()));
            if ("/oneId/backchannelLogout".equals(path)) {
                // The broker expects the same reply whether the filter or the logout service throttles it.
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setStatus(429);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"rate_limited\"}");
            } else if (path.startsWith("/mobile/v1/") || "/oauth2/token".equals(path) || "/oauth2/authorize".equals(path)
                    || "/.well-known/oauth-authorization-server".equals(path)
                    || path.startsWith("/fhir/r4/smart/")
                    || "/fhir/r4/.well-known/smart-configuration".equals(path)
                    || "/fhir/r4/.well-known/openid-configuration".equals(path)) {
                String id = RequestNumber.current();
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Correlation-ID", id);
                response.setStatus(429);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"rate_limited\",\"correlationId\":\"" + id + "\"}");
            } else if (path.startsWith("/fhir/r4/")) {
                String id = RequestNumber.current();
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Correlation-ID", id);
                response.setStatus(429);
                response.setContentType("application/fhir+json;charset=UTF-8");
                // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static FHIR R4 JSON OperationOutcome with server-generated UUID correlationId and application/fhir+json content type
                response.getWriter().write(
                        "{\"resourceType\":\"OperationOutcome\",\"issue\":[{\"severity\":\"error\","
                                + "\"code\":\"throttled\",\"diagnostics\":\"Too Many Requests [correlationId="
                                + id + "]\"}]}");
            } else {
                response.sendError(429, "Too Many Requests");
            }
        }
        return true;
    }

    // Use only the address supplied by the container or XforwardHeaderFilter. A forwarding
    // header cannot grant an exemption, and a proxy still visible as the peer cannot pass one on.
    private boolean isResolvedClient(String clientIp) {
        InetAddress address = parseIpLiteral(cleanIpLiteral(clientIp));
        return address != null && !address.isLoopbackAddress()
                && !XforwardHeaderFilter.isTrustedProxy(clientIp, trustedProxyIps, trustedProxyCidrs);
    }

    private static String extractForwardedClient(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (isNonBlank(forwardedFor)) {
            return forwardedFor.split(",", 2)[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (isNonBlank(realIp)) {
            return realIp.trim();
        }
        String forwarded = request.getHeader("Forwarded");
        if (isNonBlank(forwarded)) {
            return forwarded.trim();
        }
        return null;
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    private void warnIfForwardedAddressWasNotApplied(String clientIp, String firstForwardedIp, boolean exemptIp) {
        if (!firstForwardedIp.isEmpty()
                && !canonicalExactIp(firstForwardedIp).equals(canonicalExactIp(clientIp))) {
            boolean warnEligible = exemptIp
                    || XforwardHeaderFilter.isTrustedProxy(clientIp, trustedProxyIps, trustedProxyCidrs);
            if (warnEligible && rememberForwardedAddressWarningIp(clientIp)) {
                logger.warn(
                        "RATE CONFIG: client forwarding header present but rate limit is using remoteAddr; "
                                + "verify RemoteIpValve/XforwardHeaderFilter trusted proxy configuration. remoteAddr={} forwardedClient={}",
                        LogSafe.sanitize(clientIp),
                        LogSafe.sanitize(firstForwardedIp));
            } else if (!warnEligible && rememberForwardedAddressWarningIp(clientIp)) {
                logger.debug(
                        "RATE CONFIG: untrusted remoteAddr supplied client forwarding header; ignoring forwarded value. remoteAddr={} forwardedClient={}",
                        LogSafe.sanitize(clientIp),
                        LogSafe.sanitize(firstForwardedIp));
            } else if (warnEligible) {
                logger.debug(
                        "RATE CONFIG: repeated forwarding header mismatch suppressed for remoteAddr={} forwardedClient={}",
                        LogSafe.sanitize(clientIp),
                        LogSafe.sanitize(firstForwardedIp));
            }
        }
    }

    private boolean rememberForwardedAddressWarningIp(String clientIp) {
        String key = canonicalExactIp(clientIp);
        return forwardedAddressWarningIps.asMap().putIfAbsent(key, Boolean.TRUE) == null;
    }

    /**
     * Shuts down the cleanup scheduler and releases resources.
     */
    @Override
    public void destroy() {
        if (cleanupScheduler != null) {
            cleanupScheduler.shutdownNow();
        }
        if (counters != null) {
            counters.invalidateAll();
            counters.cleanUp();
        }
        if (forwardedAddressWarningIps != null) {
            forwardedAddressWarningIps.invalidateAll();
            forwardedAddressWarningIps.cleanUp();
        }
    }

    // --- Package-visible for testing ---

    /**
     * Overrides the clock supplier used for time measurements (for testing only).
     * Must be called before {@link #init(FilterConfig)} so that counters created during
     * the filter's lifetime use the injected clock.
     *
     * @param clock a supplier that returns the current time in milliseconds
     */
    void setClock(LongSupplier clock) {
        this.clock = clock;
        this.customClock = true;
    }

    /**
     * Wraps a millisecond test clock in a strictly monotonically non-decreasing nanosecond
     * {@link Ticker} so backward clock steps never violate Caffeine's timer-wheel invariant.
     */
    static Ticker monotonicClockTicker(LongSupplier source) {
        long originMillis = source.getAsLong();
        AtomicLong highWaterNanos = new AtomicLong(0L);
        return () -> {
            long candidateNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(0L, source.getAsLong() - originMillis));
            return highWaterNanos.accumulateAndGet(candidateNanos, Math::max);
        };
    }

    /**
     * Returns a snapshot copy of the current counter map (for testing).
     * Returns a copy to avoid exposing the mutable internal map.
     *
     * @return snapshot copy of the counter map
     */
    Map<String, FixedWindowCounter> getCounters() {
        if (counters == null) {
            return Collections.emptyMap();
        }
        counters.cleanUp();
        return new HashMap<>(counters.asMap());
    }

    /**
     * Returns the configured path rates map (for testing).
     *
     * @return unmodifiable view of the path rates map
     */
    Map<String, RateConfig> getPathRates() {
        return Collections.unmodifiableMap(pathRates);
    }

    /**
     * Returns the exempt IPs set (for testing).
     *
     * @return unmodifiable view of the exempt IPs set
     */
    Set<String> getExemptIps() {
        return Collections.unmodifiableSet(exemptIps);
    }

    /**
     * Returns the configured IPv6 aggregation prefix length (for testing).
     *
     * @return prefix length in bits (1–128)
     */
    int getIpv6PrefixLength() {
        return ipv6PrefixLength;
    }

    /**
     * Returns whether the filter is in enforcing mode (for testing).
     *
     * @return {@code true} if enforcing, {@code false} if in detect mode
     */
    boolean isEnforcing() {
        return enforcing;
    }

    /**
     * Returns whether the filter is enabled (for testing).
     *
     * @return {@code true} if enabled
     */
    boolean isEnabled() {
        return enabled;
    }

    int forwardedAddressWarningIpCount() {
        if (forwardedAddressWarningIps == null) {
            return 0;
        }
        forwardedAddressWarningIps.cleanUp();
        return forwardedAddressWarningIps.asMap().size();
    }

    // --- IP normalization helpers ---

    /**
     * Normalizes a client IP literal into a rate-limit bucket key without consulting DNS.
     *
     * <p>{@link InetAddress#ofLiteral(String)} natively unwraps IPv4-mapped IPv6 literals
     * (such as {@code ::ffff:192.0.2.1}) into 4-byte IPv4 addresses, which stay at {@code /32}
     * granularity. IPv6 addresses (16 bytes) are masked to {@code ipv6PrefixLength} bits
     * (default {@code /64}) so all interface identifiers within the same allocation share one
     * rate-limit bucket. Non-literal strings are returned trimmed as a safe fallback.</p>
     *
     * @param rawIp            the client address string from the servlet request
     * @param ipv6PrefixLength number of leading network bits to retain for IPv6 addresses (1–128)
     * @return normalized bucket key
     */
    static String normalizeRateLimitKey(String rawIp, int ipv6PrefixLength) {
        String cleaned = cleanIpLiteral(rawIp);
        if (cleaned.isEmpty()) {
            return "";
        }
        InetAddress parsed = parseIpLiteral(cleaned);
        if (parsed == null) {
            return cleaned;
        }
        byte[] addressBytes = parsed.getAddress();
        if (addressBytes.length == 4) {
            return parsed.getHostAddress();
        }
        int clampedPrefix = Math.clamp(ipv6PrefixLength, MIN_IPV6_PREFIX_LENGTH, MAX_IPV6_PREFIX_LENGTH);
        maskPrefixBytes(addressBytes, clampedPrefix);
        return formatIpv6Hex(addressBytes) + "/" + clampedPrefix;
    }

    /**
     * Canonicalizes an IP literal to its exact host address ({@code /32} IPv4 with IPv4-mapped
     * IPv6 unwrapped, or full {@code /128} IPv6) for exact-match comparisons such as exempt IPs.
     */
    static String canonicalExactIp(String rawIp) {
        String cleaned = cleanIpLiteral(rawIp);
        if (cleaned.isEmpty()) {
            return "";
        }
        InetAddress parsed = parseIpLiteral(cleaned);
        if (parsed == null) {
            return cleaned;
        }
        return parsed.getHostAddress();
    }

    private static String cleanIpLiteral(String rawIp) {
        if (rawIp == null) {
            return "";
        }
        String trimmed = rawIp.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        int zoneIndex = trimmed.indexOf('%');
        if (zoneIndex > 0 && trimmed.indexOf(':') >= 0) {
            trimmed = trimmed.substring(0, zoneIndex);
        }
        return trimmed;
    }

    private static InetAddress parseIpLiteral(String cleaned) {
        try {
            return InetAddress.ofLiteral(cleaned);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void maskPrefixBytes(byte[] bytes, int prefixLength) {
        int fullBytes = prefixLength / 8;
        int remainingBits = prefixLength % 8;
        if (fullBytes < bytes.length) {
            if (remainingBits > 0) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                bytes[fullBytes] = (byte) ((bytes[fullBytes] & 0xFF) & mask);
                fullBytes++;
            }
            Arrays.fill(bytes, fullBytes, bytes.length, (byte) 0);
        }
    }

    private static String formatIpv6Hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(39);
        for (int i = 0; i < 16; i += 2) {
            if (i > 0) {
                sb.append(':');
            }
            int group = ((bytes[i] & 0xFF) << 8) | (bytes[i + 1] & 0xFF);
            sb.append(Integer.toHexString(group));
        }
        return sb.toString();
    }

    private static Set<String> normalizeExemptIps(Set<String> rawExemptIps) {
        Set<String> normalized = HashSet.newHashSet(rawExemptIps.size());
        for (String ip : rawExemptIps) {
            normalized.add(canonicalExactIp(ip));
        }
        return Collections.unmodifiableSet(normalized);
    }

    private boolean isExemptIp(String clientIp) {
        if (normalizedExemptIps.isEmpty()) {
            return false;
        }
        if (exemptIps.contains(clientIp)) {
            return true;
        }
        String canonical = canonicalExactIp(clientIp);
        return !canonical.isEmpty() && normalizedExemptIps.contains(canonical);
    }

    // --- Private helpers ---

    private FixedWindowCounter counterFor(String key, int requests, long windowMillis) {
        return counters.get(key, k -> new FixedWindowCounter(requests, windowMillis, clock));
    }

    /**
     * Finds the most specific path prefix in {@link #pathRates} that matches the given path.
     *
     * @param path the request path (without context path)
     * @return the matching path key, or {@code null} if no path-specific rate applies
     */
    private String findMatchingPath(String path) {
        // Path matching rules:
        //  - A pattern ending with "/" is a prefix match (e.g. "/mfa/" matches
        //    "/mfa/whatever").
        //  - A pattern NOT ending with "/" matches the exact path or a path
        //    that has the pattern followed by '/' or ';' (e.g. "/login"
        //    matches "/login", "/login/something", and "/login;jsessionid=..."
        //    but NOT "/loginfailed" or "/loginResource/foo"). The ';' boundary
        //    closes the path-parameter bypass where attackers append
        //    ";jsessionid=…" or other matrix params to dodge the rate limit.
        //  - When multiple patterns match, prefer the longest (most specific).
        String bestMatch = null;
        for (String prefix : pathRates.keySet()) {
            boolean matches;
            if (prefix.endsWith("/")) {
                matches = path.startsWith(prefix);
            } else if (path.equals(prefix)) {
                matches = true;
            } else if (path.startsWith(prefix)) {
                char nextChar = path.charAt(prefix.length());
                matches = nextChar == '/' || nextChar == ';';
            } else {
                matches = false;
            }
            if (matches && (bestMatch == null || prefix.length() > bestMatch.length())) {
                bestMatch = prefix;
            }
        }
        return bestMatch;
    }

    /**
     * Parses a comma-separated list of path rate configurations.
     *
     * <p>Format: {@code /path=requests/windowSeconds} (e.g. {@code /login=10/60}).</p>
     * Invalid entries are skipped with a warning log.
     *
     * @param config the raw configuration string from {@code carlos.properties}
     * @return an unmodifiable map from path prefix to {@link RateConfig}
     */
    Map<String, RateConfig> parsePathRates(String config) {
        Map<String, RateConfig> result = new HashMap<>();
        if (config == null || config.trim().isEmpty()) {
            return Collections.unmodifiableMap(result);
        }
        for (String entry : config.split(",")) {
            entry = entry.trim();
            if (entry.isEmpty()) {
                continue;
            }
            int eqIdx = entry.indexOf('=');
            if (eqIdx <= 0 || eqIdx == entry.length() - 1) {
                logger.warn("Rate limit: skipping invalid path config entry (missing '='): {}", entry);
                continue;
            }
            String pathPrefix = entry.substring(0, eqIdx).trim();
            // No warning needed for non-"/"-terminated prefixes: findMatchingPath
            // applies a boundary-aware match (exact, or followed by '/' or
            // ';'), so '/login' will NOT match '/loginRedirect' or
            // '/login-recovery'. The historical warning that fired here
            // pre-dated the boundary fix and produced noisy startup logs for
            // valid configs.
            String rateStr = entry.substring(eqIdx + 1).trim();
            int slashIdx = rateStr.indexOf('/');
            if (slashIdx <= 0 || slashIdx == rateStr.length() - 1) {
                logger.warn("Rate limit: skipping invalid rate format for path '{}': {}", pathPrefix, rateStr);
                continue;
            }
            try {
                int requests = Integer.parseInt(rateStr.substring(0, slashIdx).trim());
                int windowSecs = Integer.parseInt(rateStr.substring(slashIdx + 1).trim());
                if (requests <= 0 || windowSecs <= 0) {
                    logger.warn("Rate limit: skipping non-positive rate for path '{}': {}", pathPrefix, rateStr);
                    continue;
                }
                result.put(pathPrefix, new RateConfig(requests, windowSecs));
            } catch (NumberFormatException e) {
                logger.warn("Rate limit: skipping non-numeric rate for path '{}': {}", pathPrefix, rateStr, e);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Parses {@code WAF_RATE_LIMIT_INDEPENDENT_PATHS}: the tiers counted on their own counter
     * alone.
     *
     * <p>An entry must name a tier of {@code WAF_RATE_LIMIT_PATHS} exactly. One that does not is
     * skipped with a warning, and the requests it names keep the global counter: otherwise an
     * override that drops a tier would leave its route with no limit at all.</p>
     *
     * @param config    the raw configuration string, or {@code null} when the key is missing
     * @param pathRates the parsed path tiers
     * @return an unmodifiable set of tier keys, each present in {@code pathRates}
     */
    Set<String> parseIndependentPaths(String config, Map<String, RateConfig> pathRates) {
        Set<String> result = new HashSet<>();
        for (String entry : parseCsv(config)) {
            if (pathRates.containsKey(entry)) {
                result.add(entry);
            } else {
                logger.warn("Rate limit: WAF_RATE_LIMIT_INDEPENDENT_PATHS entry '{}' is not a tier in "
                        + "WAF_RATE_LIMIT_PATHS; skipping it, so its requests keep the global counter",
                        LogSafe.sanitize(entry));
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * Parses a comma-separated string into an unmodifiable set of trimmed, non-empty strings.
     *
     * @param csv the comma-separated input
     * @return an unmodifiable set of values
     */
    Set<String> parseCsv(String csv) {
        Set<String> result = new HashSet<>();
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.unmodifiableSet(result);
        }
        for (String item : csv.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * Reads an integer property from {@link CarlosProperties} with a fallback default.
     *
     * @param props        the properties instance
     * @param key          the property key
     * @param defaultValue the fallback value if the property is absent or not parseable
     * @return the parsed integer value, or {@code defaultValue} on error
     */
    private int getIntProperty(CarlosProperties props, String key, int defaultValue) {
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed <= 0) {
                logger.warn("Rate limit: property '{}' must be positive; using default {}", key, defaultValue);
                return defaultValue;
            }
            return parsed;
        } catch (NumberFormatException e) {
            logger.warn("Rate limit: property '{}' is not a valid integer '{}'; using default {}", key, value, defaultValue, e);
            return defaultValue;
        }
    }

    private int getBoundedIntProperty(
            CarlosProperties props, String key, int defaultValue, int minValue, int maxValue) {
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < minValue || parsed > maxValue) {
                logger.warn("Rate limit: property '{}' must be between {} and {}; using default {}",
                        key, minValue, maxValue, defaultValue);
                return defaultValue;
            }
            return parsed;
        } catch (NumberFormatException e) {
            logger.warn("Rate limit: property '{}' is not a valid integer '{}'; using default {}",
                    key, value, defaultValue, e);
            return defaultValue;
        }
    }

    /**
     * Runs Caffeine maintenance to reclaim expired and over-capacity entries without a full map scan.
     */
    void evictStaleCounters() {
        if (counters != null) {
            counters.cleanUp();
        }
        if (forwardedAddressWarningIps != null) {
            forwardedAddressWarningIps.cleanUp();
        }
    }

    // --- Inner classes ---

    /**
     * Immutable configuration for a single rate tier (requests per window).
     */
    static final class RateConfig {
        final int requests;
        final int windowSeconds;

        /**
         * Creates a new rate configuration.
         *
         * @param requests      maximum allowed requests within the window
         * @param windowSeconds duration of the window in seconds
         */
        RateConfig(int requests, int windowSeconds) {
            this.requests = requests;
            this.windowSeconds = windowSeconds;
        }
    }

    /**
     * Fixed-window request counter for a single (IP, rate-tier) combination.
     *
     * <p>Thread safety:</p>
     * <ul>
     *   <li>{@link AtomicInteger} for the request count (lock-free increment)</li>
     *   <li>{@code volatile} on {@code windowStart} for cross-thread visibility</li>
     *   <li>{@code synchronized} only on the window-reset path (rare, amortised)</li>
     * </ul>
     *
     * <p>Algorithm: Fixed window. When {@code System.currentTimeMillis() - windowStart >= windowMillis},
     * the window has expired and the counter resets to zero before counting the new request.</p>
     */
    static final class FixedWindowCounter {

        private final AtomicInteger count = new AtomicInteger(0);
        private volatile long windowStart;
        private volatile long lastSeenMillis;
        private final int maxRequests;
        private final long windowMillis;
        private final LongSupplier clock;

        /**
         * Creates a new counter using the system wall clock.
         *
         * @param maxRequests  maximum requests allowed per window
         * @param windowMillis window duration in milliseconds
         */
        FixedWindowCounter(int maxRequests, long windowMillis) {
            this(maxRequests, windowMillis, System::currentTimeMillis);
        }

        /**
         * Creates a new counter with a custom clock supplier (for testing).
         *
         * @param maxRequests  maximum requests allowed per window
         * @param windowMillis window duration in milliseconds
         * @param clock        supplier of current time in milliseconds
         */
        FixedWindowCounter(int maxRequests, long windowMillis, LongSupplier clock) {
            this.maxRequests = maxRequests;
            this.windowMillis = windowMillis;
            this.clock = clock;
            this.windowStart = clock.getAsLong();
            this.lastSeenMillis = this.windowStart;
        }

        /**
         * Attempts to consume one request token.
         *
         * @return {@code true} if within the rate limit; {@code false} if the limit is exceeded
         */
        boolean tryAcquire() {
            long now = clock.getAsLong();
            lastSeenMillis = now;
            if (now - windowStart >= windowMillis) {
                // Window has expired — reset under lock to avoid multiple simultaneous resets
                synchronized (this) {
                    if (now - windowStart >= windowMillis) {
                        count.set(0);
                        windowStart = now;
                    }
                }
            }
            return count.incrementAndGet() <= maxRequests;
        }

        /**
         * Returns the number of seconds until the current window expires.
         * Used to populate the {@code Retry-After} response header.
         *
         * @return seconds until window expiry, minimum 1
         */
        long retryAfterSeconds() {
            long remaining = (windowStart + windowMillis - clock.getAsLong()) / 1000L;
            return Math.max(1L, remaining);
        }

        /**
         * Returns {@code true} if this counter has been inactive for more than two full
         * window durations and is safe to evict.
         *
         * @param now current time in milliseconds
         * @return {@code true} if the entry is stale
         */
        boolean isStale(long now) {
            return now - lastSeenMillis > windowMillis * 2;
        }

        long staleAfterNanos() {
            return TimeUnit.MILLISECONDS.toNanos(windowMillis * 2L);
        }

        long lastSeenMillis() {
            return lastSeenMillis;
        }
    }

    /**
     * Per-entry Caffeine expiry matching {@link FixedWindowCounter#isStale(long)}: each global
     * or path-tier counter expires after twice its own window duration without being prolonged
     * by a longer unrelated path tier.
     */
    static final class CounterExpiry implements Expiry<String, FixedWindowCounter> {
        @Override
        public long expireAfterCreate(String key, FixedWindowCounter counter, long currentTime) {
            return counter.staleAfterNanos();
        }

        @Override
        public long expireAfterUpdate(
                String key, FixedWindowCounter counter, long currentTime, long currentDuration) {
            return counter.staleAfterNanos();
        }

        @Override
        public long expireAfterRead(
                String key, FixedWindowCounter counter, long currentTime, long currentDuration) {
            return counter.staleAfterNanos();
        }
    }
}
