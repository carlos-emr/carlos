/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.export;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ScopedExportDrafts}: tab cohort isolation, cross-provider
 * separation, TTL expiry, size/entry bounds, snapshot immutability, and session-end release.
 *
 * @since 2026-12-06
 */
@DisplayName("ScopedExportDrafts cohort isolation and bounds")
@Tag("unit")
@Tag("security")
@Tag("report")
class ScopedExportDraftsUnitTest {

    private static final long START = 1_000_000_000L;

    @Test
    @DisplayName("should isolate concurrent Dx registry cohorts and protect snapshots from mutation")
    void shouldIsolateDxCohorts_whenTwoTabsStoreDraftsInSameSession() {
        var store = new ScopedExportDrafts.Store(1024 * 1024);
        var session = new MockHttpSession();

        DxRegistedPTInfo patientA = samplePatient("Alpha", "250");
        List<DxRegistedPTInfo> listA = new ArrayList<>(List.of(patientA));
        List<DxRegistedPTInfo> listB = List.of(samplePatient("Beta", "401"));

        String tokenA = ScopedExportDrafts.putDxRegistry(store, session, "999998", listA, 65_536, START).orElseThrow();
        String tokenB = ScopedExportDrafts.putDxRegistry(store, session, "999998", listB, 65_536, START + 1).orElseThrow();

        // Mutate original list after storage; stored snapshot must remain unchanged and unmodifiable.
        listA.clear();

        List<DxRegistedPTInfo> redeemedA = ScopedExportDrafts.getDxRegistry(session, "999998", tokenA, START + 2).orElseThrow();
        List<DxRegistedPTInfo> redeemedB = ScopedExportDrafts.getDxRegistry(session, "999998", tokenB, START + 2).orElseThrow();
        assertThat(redeemedA).singleElement().extracting(DxRegistedPTInfo::getStrFirstName).isEqualTo("Alpha");
        assertThat(redeemedB).singleElement().extracting(DxRegistedPTInfo::getStrFirstName).isEqualTo("Beta");
        assertThatThrownBy(redeemedA::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("should reject cross-session, cross-provider, and malformed token lookups")
    void shouldRejectMismatchedSessionOrProvider_whenRedeemingToken() {
        var store = new ScopedExportDrafts.Store(1024 * 1024);
        var session = new MockHttpSession();

        String dxToken = ScopedExportDrafts.putDxRegistry(store, session, "999998", List.of(samplePatient("Alpha", "250")),
                65_536, START + 1).orElseThrow();

        assertThat(ScopedExportDrafts.isValidTokenFormat(dxToken)).isTrue();
        assertThat(ScopedExportDrafts.getDxRegistry(new MockHttpSession(), "999998", dxToken, START + 2)).isEmpty();
        assertThat(ScopedExportDrafts.getDxRegistry(session, "999999", dxToken, START + 2)).isEmpty();
        assertThat(ScopedExportDrafts.getDxRegistry(session, "999998", "not-a-valid-token", START + 2)).isEmpty();
        assertThat(ScopedExportDrafts.getDxRegistry(null, "999998", dxToken, START + 2)).isEmpty();
    }

    @Test
    @DisplayName("should expire drafts after lifetime and reclaim store bytes")
    void shouldExpireDrafts_whenLifetimeElapses() {
        var store = new ScopedExportDrafts.Store(1024 * 1024);
        var session = new MockHttpSession();

        String token = ScopedExportDrafts.putDxRegistry(store, session, "999998", List.of(samplePatient("Alpha", "250")), 4096, START)
                .orElseThrow();
        assertThat(store.bytes()).isPositive();

        long afterExpiry = START + TimeUnit.MINUTES.toNanos(ScopedExportDrafts.LIFETIME_MINUTES);
        assertThat(ScopedExportDrafts.getDxRegistry(session, "999998", token, afterExpiry)).isEmpty();
        assertThat(store.bytes()).isZero();
    }

    @Test
    @DisplayName("should evict oldest drafts past per-session cap and reject oversized payloads")
    void shouldEnforceSessionEntryCapAndByteLimit_whenStoringDrafts() {
        var store = new ScopedExportDrafts.Store(1024 * 1024);
        var session = new MockHttpSession();

        List<String> tokens = new ArrayList<>();
        for (int i = 0; i <= ScopedExportDrafts.MAX_DRAFTS_PER_SESSION; i++) {
            String token = ScopedExportDrafts.putDxRegistry(store, session, "999998",
                    List.of(samplePatient("row-" + i, "250")), 4096, START + i)
                    .orElseThrow();
            tokens.add(token);
        }

        // Oldest draft was evicted; newest drafts stay downloadable.
        assertThat(ScopedExportDrafts.getDxRegistry(session, "999998", tokens.getFirst(), START + 100)).isEmpty();
        assertThat(ScopedExportDrafts.getDxRegistry(session, "999998", tokens.getLast(), START + 100)
                .orElseThrow()).extracting(DxRegistedPTInfo::getStrFirstName)
                .containsExactly("row-" + ScopedExportDrafts.MAX_DRAFTS_PER_SESSION);

        // Oversized payload is refused without altering existing drafts.
        long before = store.bytes();
        var oversized = ScopedExportDrafts.putDxRegistry(store, session, "999998",
                List.of(samplePatient("A".repeat(4096), "250")), 4096, START + 200);
        assertThat(oversized).isEmpty();
        assertThat(store.bytes()).isEqualTo(before);
    }

    @Test
    @DisplayName("should release all session drafts immediately when session invalidates")
    void shouldReleaseSessionDrafts_whenSessionInvalidates() {
        var store = new ScopedExportDrafts.Store(1024 * 1024);
        var session = new MockHttpSession();

        ScopedExportDrafts.putDxRegistry(store, session, "999998",
                List.of(samplePatient("Beta", "250")), 4096, START).orElseThrow();
        assertThat(store.bytes()).isPositive();

        session.invalidate();

        assertThat(store.bytes()).isZero();
    }

    @Test
    @DisplayName("should expose idleExpiryTask runnable and account for retained Dx object overhead")
    void shouldExposeIdleExpiryTaskAndAccountForDxHeapOverhead_whenEnforcingBudgets() {
        Runnable task = ScopedExportDrafts.idleExpiryTask();
        assertThat(task).isNotNull();
        task.run();

        // A populated DxRegistedPTInfo with 11 String fields exceeds a tiny 500-byte budget once
        // DTO, String headers, backing arrays, and list overhead are counted.
        var store = new ScopedExportDrafts.Store(1024 * 1024);
        var session = new MockHttpSession();
        assertThat(ScopedExportDrafts.putDxRegistry(store, session, "999998",
                List.of(samplePatient("Alpha", "250")), 500, START)).isEmpty();
    }

    @Test
    @DisplayName("should reject registries over the minimum memory budget without reading rows")
    void shouldRejectDxRegistryBeforeReadingRows_whenMinimumSizeExceedsBudget() {
        var store = new ScopedExportDrafts.Store(1_024);
        var session = new MockHttpSession();
        List<DxRegistedPTInfo> patients = new AbstractList<>() {
            @Override
            public DxRegistedPTInfo get(int index) {
                throw new AssertionError("An oversized registry must be rejected before reading rows");
            }

            @Override
            public int size() {
                return 10;
            }
        };

        assertThat(ScopedExportDrafts.putDxRegistry(store, session, "999998", patients, 1_024, START))
                .isEmpty();
        assertThat(store.bytes()).isZero();
    }

    @Test
    void shouldRejectMalformedRegistryDrafts_withoutRetainingPatientData() {
        var store = new ScopedExportDrafts.Store(4096);
        var session = new MockHttpSession();
        var patient = samplePatient("Alpha", "250");
        assertThat(ScopedExportDrafts.putDxRegistry(store, session, " ", List.of(patient), 4096, START)).isEmpty();
        assertThat(ScopedExportDrafts.putDxRegistry(store, session, "999998", List.of(), 4096, START)).isEmpty();
        assertThat(ScopedExportDrafts.putDxRegistry(store, session, "999998",
                java.util.Arrays.asList(patient, null), 4096, START)).isEmpty();
        assertThat(store.bytes()).isZero();
        assertThat(session.getAttribute(ScopedExportDrafts.SESSION_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldEvictOldestRegistryAcrossSessions_whenProcessBudgetIsReached() {
        var store = new ScopedExportDrafts.Store(1600);
        var session = new MockHttpSession();
        var other = new MockHttpSession();
        var patients = List.of(samplePatient("Alpha", "250"));
        var first = ScopedExportDrafts.putDxRegistry(store, session, "999998", patients, 4096, START).orElseThrow();
        var second = ScopedExportDrafts.putDxRegistry(store, other, "999999", patients, 4096, START + 1).orElseThrow();
        assertThat(ScopedExportDrafts.getDxRegistry(session, "999998", first, START + 2)).isEmpty();
        assertThat(ScopedExportDrafts.getDxRegistry(other, "999999", second, START + 2)).isPresent();
    }

    private static DxRegistedPTInfo samplePatient(String firstName, String code) {
        return new DxRegistedPTInfo(firstName, "Synthetic", "F", "1990-01-01", "555-0100",
                "9000000001", "icd9", code, "2026-01-01", "2026-06-01", "A");
    }
}
