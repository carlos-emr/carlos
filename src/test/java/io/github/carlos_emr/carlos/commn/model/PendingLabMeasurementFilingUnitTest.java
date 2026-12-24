/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link PendingLabMeasurementFiling}.
 *
 * @since 2026-12-03
 */
@DisplayName("PendingLabMeasurementFiling")
@Tag("unit")
@Tag("lab")
class PendingLabMeasurementFilingUnitTest {

    @Test
    void shouldReturnNullPatient_whenPatientNoSentinelIsZero() {
        PendingLabMeasurementFiling filing = new PendingLabMeasurementFiling();
        ReflectionTestUtils.setField(filing, "labNo", 42);
        ReflectionTestUtils.setField(filing, "patientNo", 0);

        assertThat(filing.getId()).isEqualTo(42);
        assertThat(filing.getPatient()).isNull();
    }

    @Test
    void shouldReturnPatientId_whenPatientNoIsPositive() {
        PendingLabMeasurementFiling filing = new PendingLabMeasurementFiling();
        ReflectionTestUtils.setField(filing, "labNo", 43);
        ReflectionTestUtils.setField(filing, "patientNo", 1005);

        assertThat(filing.getId()).isEqualTo(43);
        assertThat(filing.getPatient()).isEqualTo(1005);
    }

    @Test
    void shouldIdentifyFirstFailureAndSuppressActiveDeferral_whenDeferringRetries() {
        PendingLabMeasurementFiling filing = new PendingLabMeasurementFiling();
        Instant firstNow = Instant.parse("2026-12-03T10:00:00Z");
        Instant firstRetry = firstNow.plusSeconds(60);

        assertThat(filing.deferUntil(firstNow, firstRetry)).isTrue();
        assertThat(ReflectionTestUtils.getField(filing, "nextAttemptAt")).isEqualTo(firstRetry);
        assertThat(ReflectionTestUtils.getField(filing, "lastUpdateUser")).isEqualTo("system");
        assertThat(ReflectionTestUtils.getField(filing, "lastUpdateDate")).isEqualTo(firstNow);

        // Before the retry deadline elapses, a concurrent failure must not extend or re-signal first failure.
        Instant midWindow = firstNow.plusSeconds(30);
        assertThat(filing.deferUntil(midWindow, midWindow.plusSeconds(120))).isFalse();
        assertThat(ReflectionTestUtils.getField(filing, "nextAttemptAt")).isEqualTo(firstRetry);

        // Once the retry deadline is reached, a subsequent failure updates the backoff but returns false (not first).
        Instant secondRetry = firstRetry.plusSeconds(120);
        assertThat(filing.deferUntil(firstRetry, secondRetry)).isFalse();
        assertThat(ReflectionTestUtils.getField(filing, "nextAttemptAt")).isEqualTo(secondRetry);
        assertThat(ReflectionTestUtils.getField(filing, "lastUpdateDate")).isEqualTo(firstRetry);
    }
}
