/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * Remembers what an application searched for by POST, so that the link to the next page can hold a random key instead
 * of the health card number, name or birth date.
 *
 * <p>A key is no permission. It is valid for the caller it was made for, for a few minutes, and the search checks
 * permissions and rights again. The searches are kept in memory only.</p>
 *
 * @since 2026-12-25
 */
public class FhirR4SearchPageService {

    /** Time enough to work through a page; the search of a page makes a new key for the one after it. */
    static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final int KEY_BYTES = 32;
    private static final int WEIGHT_OF_ONE_PAGE = 500;
    private static final long MAX_WEIGHT = 10_000_000;

    private final SecureRandom random = new SecureRandom();
    private final Cache<String, Page> pages;

    public FhirR4SearchPageService() {
        this(Ticker.systemTicker());
    }

    FhirR4SearchPageService(Ticker ticker) {
        // Weighed by the text it holds, because the caller decides how long a search is, and cleared at once, not
        // by a background thread that may come late.
        pages = Caffeine.newBuilder()
                .expireAfterWrite(LIFETIME)
                .maximumWeight(MAX_WEIGHT)
                .weigher((String key, Page page) -> page.weight())
                .ticker(ticker)
                .executor(Runnable::run)
                .build();
    }

    /**
     * @param principal    SmartPrincipal the caller who may ask for the page
     * @param resourceType String the type that is searched
     * @param parameters   Map the search parameters of the page
     * @return String the key of the page, safe to put into an address
     */
    public String keep(
            SmartAuthorizationService.SmartPrincipal principal, String resourceType, Map<String, String> parameters) {
        byte[] bytes = new byte[KEY_BYTES];
        random.nextBytes(bytes);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        pages.put(key, new Page(Caller.of(principal), resourceType, Map.copyOf(parameters)));
        return key;
    }

    /** @return Optional the search parameters, or empty when the key is unknown, expired or not for this caller */
    public Optional<Map<String, String>> find(
            SmartAuthorizationService.SmartPrincipal principal, String resourceType, String key) {
        return Optional.ofNullable(pages.getIfPresent(key))
                .filter(page -> page.caller().equals(Caller.of(principal)) && page.resourceType().equals(resourceType))
                .map(Page::parameters);
    }

    private record Page(Caller caller, String resourceType, Map<String, String> parameters) {

        int weight() {
            return WEIGHT_OF_ONE_PAGE + parameters.entrySet().stream()
                    .mapToInt(entry -> entry.getKey().length() + entry.getValue().length()).sum();
        }
    }

    private record Caller(String grantId, String clientId, String providerNo, Integer demographicNo) {

        static Caller of(SmartAuthorizationService.SmartPrincipal principal) {
            return new Caller(
                    principal.grantId(), principal.clientId(), principal.providerNo(), principal.demographicNo());
        }
    }
}
