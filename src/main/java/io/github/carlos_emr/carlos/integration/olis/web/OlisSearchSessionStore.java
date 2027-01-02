/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import jakarta.servlet.http.HttpSession;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Bounded per-session server-side store for short-lived OLIS query result handles and active
 * CMS/PCOI consent-override session state.
 *
 * <p>Keeps raw payloads and CMS hub topics strictly on the server inside bounded TTL caches,
 * storing only {@code Serializable} opaque String handles in {@code HttpSession} so Tomcat session
 * persistence/failover never encounters {@code NotSerializableException}.</p>
 *
 * @since 2026-12-20
 */
final class OlisSearchSessionStore {

    static final String SESSION_RESULT_HANDLES_ATTR = "olis.search.resultHandles";
    static final String SESSION_PCOI_STATE_ATTR = "olis.pcoi.sessionState";
    /** Session attribute storing the active OLIS CMS hub topic token per session. */
    static final String SESSION_HUB_TOPIC_ATTR = "olis.pcoi.hubTopic";

    static final Duration RESULT_TTL = Duration.ofMinutes(15);
    static final Duration PCOI_TTL = Duration.ofMinutes(30);
    private static final int MAX_HANDLES_PER_SESSION = 10;
    private static final int HANDLE_BYTES = 18;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final com.github.benmanes.caffeine.cache.Cache<String, StoredSearchResult> RESULT_CACHE =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(2_000)
                    .expireAfterWrite(RESULT_TTL)
                    .build();
    private static final com.github.benmanes.caffeine.cache.Cache<String, StoredPcoiSession> PCOI_CACHE =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(2_000)
                    .expireAfterWrite(PCOI_TTL)
                    .build();

    private OlisSearchSessionStore() {
    }

    /**
     * Server-held search result snapshot bound to an opaque session handle. It is {@code incomplete} when the search
     * ended before OLIS had sent everything.
     */
    record StoredSearchResult(
            String handle,
            String providerNo,
            Integer demographicNo,
            OlisTransactionLog.Transport transport,
            List<OlisNormalizedReport> reports,
            boolean overrideVerified,
            boolean incomplete,
            Instant expiresAt) {

        StoredSearchResult {
            Objects.requireNonNull(handle, "handle");
            Objects.requireNonNull(providerNo, "providerNo");
            Objects.requireNonNull(transport, "transport");
            reports = reports == null ? List.of() : List.copyOf(reports);
            Objects.requireNonNull(expiresAt, "expiresAt");
        }
    }

    /**
     * Server-held active CMS + PCOI consent viewlet session needed to invoke
     * {@code Patient-close} and persist the terminal outcome.
     */
    record StoredPcoiSession(
            String providerNo,
            int demographicNo,
            String hubTopic,
            String hubTopicHash,
            CmsPatientContext patientContext,
            CmsEndpoint cmsEndpoint,
            OneIdLaunchContext launchContext,
            String gatewayClientId,
            Duration wholeCall,
            PcoiConsentCodes.BlockType blockType,
            PcoiConsentCodes.ConsentBasis consentBasis,
            String reasonText,
            Long transactionLogId,
            Instant expiresAt) {

        @Override
        public String toString() {
            return "StoredPcoiSession[demographicNo=" + demographicNo
                    + ", blockType=" + blockType
                    + ", hubTopicHash=" + hubTopicHash + "]";
        }
    }

    static String storeResult(
            HttpSession session,
            String providerNo,
            Integer demographicNo,
            OlisTransactionLog.Transport transport,
            List<OlisNormalizedReport> reports,
            boolean overrideVerified,
            boolean incomplete,
            Instant now) {
        if (session == null || providerNo == null || providerNo.isBlank()
                || reports == null || reports.isEmpty()) {
            return null;
        }
        String handle = generateHandle();
        Instant effectiveNow = now != null ? now : Instant.now();
        Instant expiresAt = effectiveNow.plus(RESULT_TTL);
        StoredSearchResult entry = new StoredSearchResult(
                handle, providerNo.trim(), demographicNo, transport, reports, overrideVerified, incomplete,
                expiresAt);
        RESULT_CACHE.put(sessionKey(session, handle), entry);

        ArrayList<String> handles = getOrCreateHandleList(session);
        synchronized (handles) {
            handles.removeIf(h -> {
                StoredSearchResult s = RESULT_CACHE.getIfPresent(sessionKey(session, h));
                return s == null || effectiveNow.isAfter(s.expiresAt());
            });
            while (handles.size() >= MAX_HANDLES_PER_SESSION) {
                String evicted = handles.remove(0);
                RESULT_CACHE.invalidate(sessionKey(session, evicted));
            }
            handles.add(handle);
        }
        return handle;
    }

    static Optional<StoredSearchResult> lookupResult(
            HttpSession session,
            String handle,
            String providerNo,
            Integer demographicNo,
            Instant now) {
        if (session == null || handle == null || handle.isBlank()
                || providerNo == null || providerNo.isBlank()) {
            return Optional.empty();
        }
        String trimmedHandle = handle.trim();
        ArrayList<String> handles = findHandleList(session);
        if (handles == null) {
            return Optional.empty();
        }
        boolean owned;
        synchronized (handles) {
            owned = handles.contains(trimmedHandle);
        }
        if (!owned) {
            return Optional.empty();
        }
        StoredSearchResult found = RESULT_CACHE.getIfPresent(sessionKey(session, trimmedHandle));
        if (found == null) {
            return Optional.empty();
        }
        if (now != null && now.isAfter(found.expiresAt())) {
            RESULT_CACHE.invalidate(sessionKey(session, trimmedHandle));
            return Optional.empty();
        }
        if (!found.providerNo().equals(providerNo.trim())) {
            return Optional.empty();
        }
        if (found.demographicNo() != null
                && (demographicNo == null || !found.demographicNo().equals(demographicNo))) {
            return Optional.empty();
        }
        return Optional.of(found);
    }

    static void storePcoiSession(HttpSession session, StoredPcoiSession state) {
        if (session == null || state == null) {
            return;
        }
        String token = generateHandle();
        PCOI_CACHE.put(sessionKey(session, token), state);
        session.setAttribute(SESSION_PCOI_STATE_ATTR, token);
        session.setAttribute(SESSION_HUB_TOPIC_ATTR, state.hubTopic());
    }

    static Optional<StoredPcoiSession> consumePcoiSession(
            HttpSession session, String providerNo, Integer demographicNo, Instant now) {
        if (session == null) {
            return Optional.empty();
        }
        Object raw = session.getAttribute(SESSION_PCOI_STATE_ATTR);
        if (!(raw instanceof String token) || token.isBlank()) {
            return Optional.empty();
        }
        String cacheKey = sessionKey(session, token);
        StoredPcoiSession state = PCOI_CACHE.getIfPresent(cacheKey);
        if (state == null) {
            session.removeAttribute(SESSION_PCOI_STATE_ATTR);
            session.removeAttribute(SESSION_HUB_TOPIC_ATTR);
            return Optional.empty();
        }
        if (state.expiresAt() != null && now != null && now.isAfter(state.expiresAt())) {
            PCOI_CACHE.invalidate(cacheKey);
            session.removeAttribute(SESSION_PCOI_STATE_ATTR);
            session.removeAttribute(SESSION_HUB_TOPIC_ATTR);
            return Optional.empty();
        }
        // Validate ownership BEFORE removing session state so mismatched requests never destroy an active session.
        if (providerNo == null || providerNo.isBlank()
                || !state.providerNo().equals(providerNo.trim())) {
            return Optional.empty();
        }
        if (demographicNo != null && state.demographicNo() != demographicNo) {
            return Optional.empty();
        }
        PCOI_CACHE.invalidate(cacheKey);
        session.removeAttribute(SESSION_PCOI_STATE_ATTR);
        session.removeAttribute(SESSION_HUB_TOPIC_ATTR);
        return Optional.of(state);
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<String> getOrCreateHandleList(HttpSession session) {
        Object existing = session.getAttribute(SESSION_RESULT_HANDLES_ATTR);
        if (existing instanceof ArrayList<?> list) {
            return (ArrayList<String>) list;
        }
        ArrayList<String> created = new ArrayList<>();
        session.setAttribute(SESSION_RESULT_HANDLES_ATTR, created);
        return created;
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<String> findHandleList(HttpSession session) {
        Object existing = session.getAttribute(SESSION_RESULT_HANDLES_ATTR);
        if (existing instanceof ArrayList<?> list) {
            return (ArrayList<String>) list;
        }
        return null;
    }

    private static String sessionKey(HttpSession session, String token) {
        return session.getId() + ":" + token;
    }

    private static String generateHandle() {
        byte[] bytes = new byte[HANDLE_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
