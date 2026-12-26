/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.crypto;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.nimbusds.jose.jwk.JWKSet;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Logger;

/**
 * The key sets that partner applications publish at their {@code jwks_uri}.
 *
 * <p>Anyone who knows the id of an application can make the token endpoint look up its keys. A set is
 * therefore kept for as long as the partner's {@code Cache-Control} header says, within bounds (SMART App
 * Launch 2.0, asymmetric client authentication), and one request at a time downloads the set of an
 * application. While the partner's server is out of order, the last set stays usable for a limited time.</p>
 *
 * @since 2026-12-24
 */
public class SmartJwksCacheService {

    private static final Logger LOG = MiscUtils.getLogger();

    private static final Duration DEFAULT_FRESH = Duration.ofMinutes(10);
    /** Also the shortest time between two downloads that an assertion with an unknown key can cause. */
    private static final Duration MIN_FRESH = Duration.ofMinutes(1);
    private static final Duration MAX_FRESH = Duration.ofHours(1);
    /** How long an outdated set still counts while no newer one can be downloaded. */
    private static final Duration OUTAGE_GRACE = Duration.ofHours(1);
    private static final Duration RETRY_AFTER_FAILURE = Duration.ofSeconds(30);
    /** For the whole download: name lookup, connection and every read together. */
    private static final Duration DOWNLOAD_LIMIT = Duration.ofSeconds(10);
    private static final int STEP_TIMEOUT_MS = 5_000;
    private static final int MAX_CLIENTS = 500;

    private static final Pattern MAX_AGE =
            Pattern.compile("(?:^|[\\s,])max-age\\s*=\\s*\"?(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DO_NOT_KEEP =
            Pattern.compile("(?:^|[\\s,])no-(?:store|cache)\\b", Pattern.CASE_INSENSITIVE);
    private static final SmartOriginValidator ORIGIN_VALIDATOR = new SmartOriginValidator();

    /** The answer of a partner's server: the key set and its {@code Cache-Control} header, if any. */
    public record Download(String json, String cacheControl) {
    }

    /** A changed registration gets a slot of its own, so that it counts from the next request on. */
    private record SlotId(String clientId, String jwksUri, Instant registeredAt) {
    }

    private record Keys(JWKSet set, Instant freshUntil) {
        boolean isFresh(Instant now) {
            return now.isBefore(freshUntil);
        }

        boolean isUsable(Instant now) {
            return now.isBefore(freshUntil.plus(OUTAGE_GRACE));
        }
    }

    private static final class Slot {
        private final ReentrantLock download = new ReentrantLock();
        private volatile Keys keys;
        /** Read and written by the holder of the lock only. */
        private Instant nextDownload = Instant.MIN;
    }

    private final Function<String, Download> fetcher;
    private final Clock clock;
    private final Cache<SlotId, Slot> slots = Caffeine.newBuilder()
            .maximumSize(MAX_CLIENTS)
            .expireAfterAccess(MAX_FRESH.plus(OUTAGE_GRACE))
            .build();

    /**
     * Downloads over HTTPS from public addresses only.
     *
     * @param clock Clock UTC clock
     */
    public SmartJwksCacheService(Clock clock) {
        this(SmartJwksCacheService::fetchFromPartner, clock);
    }

    /**
     * @param fetcher Function that downloads the key set of a {@code jwks_uri}; null for a failed download
     * @param clock   Clock UTC clock
     */
    public SmartJwksCacheService(Function<String, Download> fetcher, Clock clock) {
        this.fetcher = Objects.requireNonNull(fetcher, "fetcher");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * The key set of an application that publishes its keys.
     *
     * @param client SmartClient registered application with a {@code jwks_uri}
     * @return JWKSet the set to check a signature with, or null when none can be had
     */
    JWKSet current(SmartClient client) {
        Slot slot = slotOf(client);
        Keys kept = slot.keys;
        Instant now = clock.instant();
        if (kept != null && kept.isFresh(now)) {
            return kept.set();
        }
        if (kept == null || !kept.isUsable(now)) {
            slot.download.lock();
        } else if (!slot.download.tryLock()) {
            // Another request is downloading; the outdated set does until it has finished.
            return kept.set();
        }
        try {
            if (slot.keys == null || !slot.keys.isFresh(clock.instant())) {
                downloadIfDue(slot, client);
            }
            kept = slot.keys;
            return kept != null && kept.isUsable(clock.instant()) ? kept.set() : null;
        } finally {
            slot.download.unlock();
        }
    }

    /**
     * A key set that replaced the one that did not fit a signature: the partner may have new keys.
     *
     * @param seen   JWKSet the set that did not fit
     * @param client SmartClient registered application with a {@code jwks_uri}
     * @return JWKSet the newer set, or null when there is none
     */
    JWKSet newerThan(JWKSet seen, SmartClient client) {
        Slot slot = slotOf(client);
        slot.download.lock();
        try {
            if (slot.keys == null || slot.keys.set() == seen) {
                downloadIfDue(slot, client);
            }
            return slot.keys == null || slot.keys.set() == seen ? null : slot.keys.set();
        } finally {
            slot.download.unlock();
        }
    }

    private Slot slotOf(SmartClient client) {
        return slots.get(new SlotId(client.getClientId(), client.getJwksUri(), client.getLastUpdateDate()),
                id -> new Slot());
    }

    private void downloadIfDue(Slot slot, SmartClient client) {
        if (clock.instant().isBefore(slot.nextDownload)) {
            return;
        }
        Keys downloaded = download(client.getJwksUri());
        if (downloaded != null) {
            slot.keys = downloaded;
        } else {
            LOG.warn("The key set of SMART application {} could not be downloaded",
                    LogSafe.sanitize(client.getClientId()));
        }
        slot.nextDownload = clock.instant().plus(downloaded != null ? MIN_FRESH : RETRY_AFTER_FAILURE);
    }

    private Keys download(String jwksUri) {
        try {
            Download answer = fetcher.apply(jwksUri);
            if (answer == null || answer.json() == null
                    || answer.json().length() > SmartJwtAssertionVerifier.MAX_JWKS_BYTES) {
                return null;
            }
            JWKSet set = JWKSet.parse(answer.json());
            return set.getKeys().size() > SmartJwtAssertionVerifier.MAX_JWKS_KEYS
                    ? null : new Keys(set, clock.instant().plus(freshTime(answer.cacheControl())));
        } catch (ParseException | RuntimeException e) {
            return null;
        }
    }

    private static Duration freshTime(String cacheControl) {
        if (cacheControl == null) {
            return DEFAULT_FRESH;
        }
        if (DO_NOT_KEEP.matcher(cacheControl).find()) {
            return MIN_FRESH;
        }
        Matcher maxAge = MAX_AGE.matcher(cacheControl);
        if (!maxAge.find()) {
            return DEFAULT_FRESH;
        }
        // More digits than this are far beyond the upper bound and would not fit a number.
        if (maxAge.group(1).length() > 9) {
            return MAX_FRESH;
        }
        Duration asked = Duration.ofSeconds(Long.parseLong(maxAge.group(1)));
        if (asked.compareTo(MIN_FRESH) < 0) {
            return MIN_FRESH;
        }
        return asked.compareTo(MAX_FRESH) > 0 ? MAX_FRESH : asked;
    }

    private static Download fetchFromPartner(String jwksUri) {
        return withinLimit(() -> {
            URI uri = ORIGIN_VALIDATOR.validateHttpsUri(jwksUri, "jwks_uri");
            ORIGIN_VALIDATOR.resolveAndValidatePublicAddresses(uri, "jwks_uri");
            return read((HttpURLConnection) uri.toURL().openConnection());
        }, DOWNLOAD_LIMIT);
    }

    /** The result of a download, or null when it fails or takes longer than the limit in all. */
    static Download withinLimit(Callable<Download> download, Duration limit) {
        FutureTask<Download> task = new FutureTask<>(download);
        Thread.ofVirtual().name("smart-jwks-download").start(task);
        try {
            return task.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            // An interrupt closes the socket that a virtual thread waits for, so the download really ends.
            task.cancel(true);
        }
    }

    static Download read(HttpURLConnection connection) throws IOException {
        try {
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(STEP_TIMEOUT_MS);
            connection.setReadTimeout(STEP_TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/jwk-set+json, application/json");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream in = connection.getInputStream()) {
                byte[] body = in.readNBytes(SmartJwtAssertionVerifier.MAX_JWKS_BYTES + 1);
                return body.length > SmartJwtAssertionVerifier.MAX_JWKS_BYTES ? null : new Download(
                        new String(body, StandardCharsets.UTF_8), connection.getHeaderField("Cache-Control"));
            }
        } finally {
            connection.disconnect();
        }
    }
}
