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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Keeps a search result for a short while so the page can print exactly what it showed (plan
 * sections 10 and 11.4). In memory only, never on disk.
 *
 * <p>A result is kept for 15 minutes under a random key that only the page that searched holds,
 * and is returned only to the same user for the same patient; anything else is answered as if
 * nothing were kept. The cache is bounded by the number of events it holds, so a busy clinic
 * cannot grow it without limit; the oldest results give way first. A result that has gone, or
 * that was kept on another node, is searched again by the page.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrResultCacheService {

    /** How long a result is kept. */
    public static final Duration TIME_TO_LIVE = Duration.ofMinutes(15);

    /** The most events all kept results may hold together. */
    static final long MAX_EVENTS_HELD = 50_000;

    /** What a key looks like: 22 characters of URL-safe Base64, 128 random bits. */
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9_-]{22}$");

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Cache<String, Entry> cache;

    private record Entry(String providerNo, int demographicNo, DhdrSearchResult result) {
    }

    /** The cache as Spring creates it. */
    public DhdrResultCacheService() {
        this(Ticker.systemTicker());
    }

    /**
     * @param ticker Ticker the time source; a test passes its own
     */
    DhdrResultCacheService(Ticker ticker) {
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(TIME_TO_LIVE)
                .maximumWeight(MAX_EVENTS_HELD)
                .weigher((String key, Entry entry) -> 1 + entry.result().events().size())
                .ticker(ticker)
                .build();
    }

    /**
     * @param providerNo    String the user who searched
     * @param demographicNo int the patient
     * @param result        DhdrSearchResult the result to keep
     * @return String the key the page passes back to print it
     */
    public String put(String providerNo, int demographicNo, DhdrSearchResult result) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(result, "result");
        byte[] random = new byte[16];
        SECURE_RANDOM.nextBytes(random);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        cache.put(token, new Entry(providerNo, demographicNo, result));
        return token;
    }

    /**
     * @param token         String the key the page holds
     * @param providerNo    String the user asking
     * @param demographicNo int the patient the request is authorised for
     * @return Optional&lt;DhdrSearchResult&gt; the result, or empty when it has gone or belongs
     *         to another user or patient
     */
    public Optional<DhdrSearchResult> find(String token, String providerNo, int demographicNo) {
        if (token == null || providerNo == null || !TOKEN.matcher(token).matches()) {
            return Optional.empty();
        }
        Entry entry = cache.getIfPresent(token);
        if (entry == null
                || entry.demographicNo() != demographicNo
                || !MessageDigest.isEqual(bytes(entry.providerNo()), bytes(providerNo))) {
            return Optional.empty();
        }
        return Optional.of(entry.result());
    }

    private static byte[] bytes(String text) {
        return text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
