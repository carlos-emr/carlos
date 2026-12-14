/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link OAuthAuthorizationSessionState} covering per-session nonce capping,
 * FIFO eviction, single-use consumption, and bounded snapshot/restore across session rotations.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("OAuthAuthorizationSessionState")
class OAuthAuthorizationSessionStateUnitTest {

    @Test
    @DisplayName("should cap staged nonces at MAX_STAGED_NONCES by evicting oldest entries")
    void shouldEvictOldestNonces_whenSessionExceedsCap() {
        MockHttpSession session = new MockHttpSession();
        List<String> nonces = new ArrayList<>();

        for (int i = 0; i < OAuthAuthorizationSessionState.MAX_STAGED_NONCES + 4; i++) {
            nonces.add(OAuthAuthorizationSessionState.stageNonce(session, "tok-" + i));
        }

        // First 4 tokens must have been evicted; last 8 remain valid.
        for (int i = 0; i < 4; i++) {
            assertThat(session.getAttribute(OAuthAuthorizationSessionState.nonceAttribute("tok-" + i))).isNull();
            assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok-" + i, nonces.get(i))).isFalse();
        }
        Map<String, String> snapshot = OAuthAuthorizationSessionState.snapshotNonces(session);
        assertThat(snapshot).hasSize(OAuthAuthorizationSessionState.MAX_STAGED_NONCES);
        for (int i = 4; i < nonces.size(); i++) {
            assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok-" + i, nonces.get(i))).isTrue();
            // Single-use: replay must fail.
            assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok-" + i, nonces.get(i))).isFalse();
        }
    }

    @Test
    @DisplayName("should refresh recency without growing count when re-staging same token")
    void shouldRefreshNonceWithoutEvicting_whenRestagingExistingToken() {
        MockHttpSession session = new MockHttpSession();
        String originalTok0 = OAuthAuthorizationSessionState.stageNonce(session, "tok-0");
        for (int i = 1; i < OAuthAuthorizationSessionState.MAX_STAGED_NONCES; i++) {
            OAuthAuthorizationSessionState.stageNonce(session, "tok-" + i);
        }
        String refreshedTok0 = OAuthAuthorizationSessionState.stageNonce(session, "tok-0");
        // Staging one more token now evicts tok-1 (oldest), NOT tok-0 (refreshed).
        OAuthAuthorizationSessionState.stageNonce(session, "tok-new");

        assertThat(refreshedTok0).isNotEqualTo(originalTok0);
        assertThat(session.getAttribute(OAuthAuthorizationSessionState.nonceAttribute("tok-1"))).isNull();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok-0", refreshedTok0)).isTrue();
    }

    @Test
    @DisplayName("should cap snapshot and restore even when external attributes exceed limit")
    void shouldCapSnapshotAndRestore_whenExternalAttributesExceedLimit() {
        MockHttpSession source = new MockHttpSession();
        Map<String, String> oversized = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) {
            String attr = OAuthAuthorizationSessionState.nonceAttribute("ext-" + i);
            source.setAttribute(attr, "nonce-" + i);
            oversized.put(attr, "nonce-" + i);
        }
        oversized.put("unrelated.attr", "should-be-ignored");

        Map<String, String> snapshot = OAuthAuthorizationSessionState.snapshotNonces(source);
        assertThat(snapshot).hasSize(OAuthAuthorizationSessionState.MAX_STAGED_NONCES);

        MockHttpSession target = new MockHttpSession();
        OAuthAuthorizationSessionState.restoreNonces(target, oversized);
        assertThat(target.getAttribute("unrelated.attr")).isNull();
        assertThat(OAuthAuthorizationSessionState.snapshotNonces(target))
                .hasSize(OAuthAuthorizationSessionState.MAX_STAGED_NONCES);
        assertThat(OAuthAuthorizationSessionState.consumeNonce(target, "ext-11", "nonce-11")).isTrue();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(target, "ext-0", "nonce-0")).isFalse();
    }

    @Test
    @DisplayName("should reject null session or blank token id when staging")
    void shouldRejectInvalidArguments_whenStagingNonce() {
        MockHttpSession session = new MockHttpSession();
        assertThatThrownBy(() -> OAuthAuthorizationSessionState.stageNonce(null, "tok"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OAuthAuthorizationSessionState.stageNonce(session, "  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(OAuthAuthorizationSessionState.snapshotNonces(null)).isEmpty();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(null, "tok", "nonce")).isFalse();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok", "  ")).isFalse();
    }

    @Test
    @DisplayName("should reject null or blank token ids when staging or consuming")
    void shouldRejectMissingTokenId_whenStagingOrConsuming() {
        MockHttpSession session = new MockHttpSession();
        String nonce = OAuthAuthorizationSessionState.stageNonce(session, "tok");

        assertThatThrownBy(() -> OAuthAuthorizationSessionState.stageNonce(session, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, null, nonce)).isFalse();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, " ", nonce)).isFalse();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok", null)).isFalse();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "tok", nonce)).isTrue();
    }

    @Test
    @DisplayName("should hand the held facility-selection token over exactly once")
    void shouldReturnHeldTokenOnce_whenFacilitySelectionCompletes() {
        MockHttpSession session = new MockHttpSession();

        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(session, "request-token");

        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(session)).isEqualTo("request-token");
        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(session)).isNull();
    }

    @Test
    @DisplayName("should hold nothing for a missing session or token, and return nothing without a session")
    void shouldIgnoreMissingSessionOrToken_whenHoldingForFacilitySelection() {
        MockHttpSession session = new MockHttpSession();

        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(null, "request-token");
        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(session, null);
        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(session, "  ");

        assertThat(session.getAttributeNames().hasMoreElements()).isFalse();
        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(session)).isNull();
        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(null)).isNull();
    }

    @Test
    @DisplayName("should refuse a held facility-selection value that is not a token id, and remove it")
    void shouldDiscardMalformedHeldValue_whenTakingFacilitySelectionToken() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("oauth.login.facilitySelectionToken", 42);
        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(session)).isNull();
        assertThat(session.getAttribute("oauth.login.facilitySelectionToken")).isNull();

        session.setAttribute("oauth.login.facilitySelectionToken", " ");
        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(session)).isNull();
        assertThat(session.getAttribute("oauth.login.facilitySelectionToken")).isNull();
    }

    @Test
    @DisplayName("should restore only well-formed nonce entries and leave no order list when none survive")
    void shouldSkipMalformedEntries_whenRestoringNonces() {
        String prefix = OAuthAuthorizationSessionState.nonceAttribute("");
        Map<String, String> malformed = new LinkedHashMap<>();
        malformed.put(null, "nonce-a");
        malformed.put("unrelated.attr", "nonce-b");
        malformed.put(prefix, "nonce-c");
        malformed.put(prefix + "blank", " ");
        malformed.put(prefix + "missing", null);
        MockHttpSession empty = new MockHttpSession();

        OAuthAuthorizationSessionState.restoreNonces(empty, malformed);

        assertThat(empty.getAttributeNames().hasMoreElements()).isFalse();
        assertThat(OAuthAuthorizationSessionState.snapshotNonces(empty)).isEmpty();

        malformed.put(prefix + "tok", "nonce-ok");
        MockHttpSession target = new MockHttpSession();
        OAuthAuthorizationSessionState.restoreNonces(target, malformed);
        assertThat(OAuthAuthorizationSessionState.snapshotNonces(target)).containsExactly(Map.entry(prefix + "tok", "nonce-ok"));
        OAuthAuthorizationSessionState.restoreNonces(null, malformed);
        OAuthAuthorizationSessionState.restoreNonces(target, Map.of());
        OAuthAuthorizationSessionState.restoreNonces(target, null);
        assertThat(OAuthAuthorizationSessionState.consumeNonce(target, "tok", "nonce-ok")).isTrue();
    }

    @Test
    @DisplayName("should ignore stale, foreign or duplicate names in the stored nonce order")
    void shouldIgnoreInvalidOrderEntries_whenLoadingStoredOrder() {
        String prefix = OAuthAuthorizationSessionState.nonceAttribute("");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(prefix + "live", "nonce-live");
        session.setAttribute(prefix + "notString", 7);
        session.setAttribute(prefix + "blankNonce", " ");
        List<Object> order = new ArrayList<>();
        order.add(5);
        order.add("unrelated.attr");
        order.add(prefix + "gone");
        order.add(prefix + "notString");
        order.add(prefix + "live");
        order.add(prefix + "live");
        session.setAttribute("oauth.authorize.nonceOrder", order);

        Map<String, String> snapshot = OAuthAuthorizationSessionState.snapshotNonces(session);

        assertThat(snapshot).containsExactly(Map.entry(prefix + "live", "nonce-live"));
        String staged = OAuthAuthorizationSessionState.stageNonce(session, "next");
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "live", "nonce-live")).isTrue();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(session, "next", staged)).isTrue();
    }
}
