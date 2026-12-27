/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("ereferral")
@DisplayName("Searches kept for the link to the next page")
class FhirR4SearchPageServiceUnitTest {

    private static final SmartAuthorizationService.SmartPrincipal CALLER = new SmartAuthorizationService.SmartPrincipal(
            "g-page", "fake-app", "999998", 1, 7, null, null, "user/*.rs", null, "NATIVE_MFA");

    private final AtomicLong nanos = new AtomicLong();
    private final FhirR4SearchPageService pages = new FhirR4SearchPageService(nanos::get);

    @Test
    @DisplayName("should forget a search after a few minutes")
    void shouldForgetASearch_afterItsLifetime() {
        String key = pages.keep(CALLER, "Patient", Map.of("identifier", "9990000002"));
        nanos.addAndGet(FhirR4SearchPageService.LIFETIME.minusSeconds(1).toNanos());
        assertThat(pages.find(CALLER, "Patient", key)).contains(Map.of("identifier", "9990000002"));

        nanos.addAndGet(Duration.ofSeconds(1).toNanos());
        assertThat(pages.find(CALLER, "Patient", key)).isEmpty();
    }

    @Test
    @DisplayName("should give each page its own key, which says nothing about the search")
    void shouldMakeAnotherKey_forTheSameSearch() {
        String first = pages.keep(CALLER, "Patient", Map.of("family", "FAKE-Beta"));
        String second = pages.keep(CALLER, "Patient", Map.of("family", "FAKE-Beta"));

        assertThat(first).isNotEqualTo(second).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    @DisplayName("should not keep a search that would fill the memory")
    void shouldNotKeepASearch_ofExcessiveLength() {
        String key = pages.keep(CALLER, "Patient", Map.of("family", "FAKE".repeat(2_600_000)));

        assertThat(pages.find(CALLER, "Patient", key)).isEmpty();
    }
}
