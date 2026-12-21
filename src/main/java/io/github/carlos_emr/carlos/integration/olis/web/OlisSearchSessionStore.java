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
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Bounded per-session server-side store for short-lived OLIS query result handles and active
 * CMS/PCOI consent-override session state.
 *
 * <p>Keeps raw payloads and CMS hub topics strictly on the server, binding every handle to the
 * authenticated clinician ({@code providerNo}), patient ({@code demographicNo}), transport, and
 * strict expiration TTL so browser pages never receive or echo unredacted HL7 or forged override
 * flags.</p>
 *
 * @since 2026-12-20
 */
final class OlisSearchSessionStore {

    static final String SESSION_RESULT_HANDLES_ATTR = "olis.search.resultHandles";
    static final String SESSION_PCOI_STATE_ATTR = "olis.pcoi.sessionState";

    static final Duration RESULT_TTL = Duration.ofMinutes(15);
    static final Duration PCOI_TTL = Duration.ofMinutes(30);
    private static final int MAX_HANDLES_PER_SESSION = 10;
    private static final int HANDLE_BYTES = 18;
    private static final SecureRandom RANDOM = new SecureRandom();

    private OlisSearchSessionStore() {
    }

    /**
     * Server-held search result snapshot bound to an opaque session handle.
     *
     * @param handle           String opaque handle token
     * @param providerNo       String owning clinician provider number
     * @param demographicNo    Integer patient demographic ID (nullable for clinic queries)
     * @param transport        OlisTransactionLog.Transport originating transport
     * @param reports          List&lt;OlisNormalizedReport&gt; normalized reports from the search
     * @param overrideVerified boolean {@code true} only when query ran under a server-verified override
     * @param expiresAt        Instant handle expiration timestamp
     */
    record StoredSearchResult(
            String handle,
            String providerNo,
            Integer demographicNo,
            OlisTransactionLog.Transport transport,
            List<OlisNormalizedReport> reports,
            boolean overrideVerified,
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
     *
     * @param providerNo       String acting clinician provider number
     * @param demographicNo    int target patient demographic ID
     * @param hubTopic         String CMS hub topic (never sent to browser or logged)
     * @param hubTopicHash     String SHA-256 hex digest of {@code hubTopic}
     * @param patientContext   CmsPatientContext patient resource used in {@code Patient-open}
     * @param cmsEndpoint      CmsEndpoint validated CMS hub endpoint
     * @param launchContext    OneIdLaunchContext bound ONE ID grant context
     * @param gatewayClientId  String ONE Access Gateway client ID
     * @param wholeCall        Duration per-call timeout budget
     * @param blockType        PcoiConsentCodes.BlockType consent block type
     * @param consentBasis     PcoiConsentCodes.ConsentBasis PHIPA basis
     * @param reasonText       String clinician justification recorded at prompt
     * @param transactionLogId Long optional blocked search transaction log ID
     * @param expiresAt        Instant session expiration timestamp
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
            Instant now) {
        if (session == null || providerNo == null || providerNo.isBlank()
                || reports == null || reports.isEmpty()) {
            return null;
        }
        String handle = generateHandle();
        Instant expiresAt = now.plus(RESULT_TTL);
        StoredSearchResult entry = new StoredSearchResult(
                handle, providerNo.trim(), demographicNo, transport, reports, overrideVerified, expiresAt);

        Map<String, StoredSearchResult> map = getOrCreateHandleMap(session);
        synchronized (map) {
            evictExpired(map, now);
            while (map.size() >= MAX_HANDLES_PER_SESSION) {
                Iterator<String> it = map.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            map.put(handle, entry);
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
        Map<String, StoredSearchResult> map = findHandleMap(session);
        if (map == null) {
            return Optional.empty();
        }
        StoredSearchResult found;
        synchronized (map) {
            evictExpired(map, now);
            found = map.get(handle.trim());
        }
        if (found == null) {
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
        session.setAttribute(SESSION_PCOI_STATE_ATTR, state);
        session.setAttribute(SubmitOlisConsentContext2Action.SESSION_HUB_TOPIC_ATTR, state.hubTopic());
    }

    static Optional<StoredPcoiSession> consumePcoiSession(
            HttpSession session, String providerNo, Integer demographicNo, Instant now) {
        if (session == null) {
            return Optional.empty();
        }
        Object raw = session.getAttribute(SESSION_PCOI_STATE_ATTR);
        session.removeAttribute(SESSION_PCOI_STATE_ATTR);
        session.removeAttribute(SubmitOlisConsentContext2Action.SESSION_HUB_TOPIC_ATTR);
        if (!(raw instanceof StoredPcoiSession state)) {
            return Optional.empty();
        }
        if (providerNo == null || providerNo.isBlank()
                || !state.providerNo().equals(providerNo.trim())) {
            return Optional.empty();
        }
        if (demographicNo != null && state.demographicNo() != demographicNo) {
            return Optional.empty();
        }
        if (state.expiresAt() != null && now.isAfter(state.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(state);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, StoredSearchResult> getOrCreateHandleMap(HttpSession session) {
        Object existing = session.getAttribute(SESSION_RESULT_HANDLES_ATTR);
        if (existing instanceof Map<?, ?> map) {
            return (Map<String, StoredSearchResult>) map;
        }
        Map<String, StoredSearchResult> created = new LinkedHashMap<>();
        session.setAttribute(SESSION_RESULT_HANDLES_ATTR, created);
        return created;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, StoredSearchResult> findHandleMap(HttpSession session) {
        Object existing = session.getAttribute(SESSION_RESULT_HANDLES_ATTR);
        if (existing instanceof Map<?, ?> map) {
            return (Map<String, StoredSearchResult>) map;
        }
        return null;
    }

    private static void evictExpired(Map<String, StoredSearchResult> map, Instant now) {
        map.entrySet().removeIf(e -> e.getValue() == null || now.isAfter(e.getValue().expiresAt()));
    }

    private static String generateHandle() {
        byte[] bytes = new byte[HANDLE_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
