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
}
