/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import jakarta.servlet.http.HttpSession;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Owns the short-lived OAuth authorization nonce session state used by the consent page.
 *
 * <p>Login rotates the servlet session after credentials are accepted (both for standard login
 * and for the pending-MFA challenge transition). The OAuth consent page is rendered before that
 * rotation for unauthenticated users, so this helper provides a narrow copy operation for only
 * the authorization nonce attributes. It must not become a general-purpose session-preservation
 * mechanism.</p>
 *
 * <p>Staged nonces are strictly capped at {@value #MAX_STAGED_NONCES} entries per session,
 * evicting the oldest staged entries first so repeated consent-page loads cannot grow session
 * state without bound.</p>
 *
 * @since 2026-05-18
 */
public final class OAuthAuthorizationSessionState {

    /** Strict per-session upper bound on simultaneously staged OAuth consent nonces. */
    public static final int MAX_STAGED_NONCES = 8;

    private static final String AUTHORIZATION_NONCE_PREFIX = "oauth.authorize.nonce.";
    private static final String NONCE_ORDER_ATTRIBUTE = "oauth.authorize.nonceOrder";
    /**
     * The request token a consent-page login carried while the provider still has to choose a
     * facility. Deliberately outside {@link #AUTHORIZATION_NONCE_PREFIX}: it is written after the
     * login's session rotation and must not be copied by {@link #snapshotNonces}.
     */
    private static final String FACILITY_SELECTION_TOKEN_ATTRIBUTE = "oauth.login.facilitySelectionToken";
    private static final Object[] SESSION_LOCKS = createSessionLocks();

    private OAuthAuthorizationSessionState() {
    }

    private static Object[] createSessionLocks() {
        Object[] locks = new Object[64];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        return locks;
    }

    private static Object lockFor(HttpSession session) {
        String id = session.getId();
        return id != null ? SESSION_LOCKS[Math.floorMod(id.hashCode(), SESSION_LOCKS.length)] : session;
    }

    /**
     * Stages a one-time nonce for the request token and returns the nonce value for the consent
     * form, evicting the oldest staged nonce(s) if the session exceeds {@value #MAX_STAGED_NONCES}
     * entries.
     *
     * @param session HttpSession the user's HTTP session
     * @param tokenId String the OAuth request token identifier
     * @return String the newly staged nonce value
     */
    public static String stageNonce(HttpSession session, String tokenId) {
        if (session == null || tokenId == null || tokenId.isBlank()) {
            throw new IllegalArgumentException("session and tokenId are required");
        }
        String attribute = nonceAttribute(tokenId);
        String nonce = UUID.randomUUID().toString();
        synchronized (lockFor(session)) {
            List<String> order = loadOrderedNonceAttributes(session);
            order.remove(attribute);
            order.add(attribute);
            evictExcess(session, order);
            session.setAttribute(attribute, nonce);
            session.setAttribute(NONCE_ORDER_ATTRIBUTE, new ArrayList<>(order));
        }
        return nonce;
    }

    /**
     * Consumes the staged nonce exactly once, returning {@code true} only for a constant-time
     * matching value.
     *
     * @param session HttpSession the user's HTTP session, or {@code null}
     * @param tokenId String the OAuth request token identifier
     * @param submittedNonce String the nonce submitted by the consent form
     * @return boolean {@code true} only when a matching staged nonce was present and consumed
     */
    public static boolean consumeNonce(HttpSession session, String tokenId, String submittedNonce) {
        if (session == null || tokenId == null || tokenId.isBlank()
                || submittedNonce == null || submittedNonce.isBlank()) {
            return false;
        }
        String attribute = nonceAttribute(tokenId);
        Object expected;
        synchronized (lockFor(session)) {
            expected = session.getAttribute(attribute);
            session.removeAttribute(attribute);
            List<String> order = loadOrderedNonceAttributes(session);
            order.remove(attribute);
            if (order.isEmpty()) {
                session.removeAttribute(NONCE_ORDER_ATTRIBUTE);
            } else {
                session.setAttribute(NONCE_ORDER_ATTRIBUTE, new ArrayList<>(order));
            }
        }
        if (!(expected instanceof String expectedNonce)) {
            return false;
        }
        return MessageDigest.isEqual(
                submittedNonce.getBytes(StandardCharsets.UTF_8),
                expectedNonce.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Captures staged authorization nonces before the login or pending-MFA session is invalidated,
     * preserving staging order and enforcing {@value #MAX_STAGED_NONCES} entries at most.
     *
     * @param session HttpSession the pre-rotation session, or {@code null}
     * @return Map ordered map of attribute name to nonce value, capped at {@value #MAX_STAGED_NONCES}
     */
    public static Map<String, String> snapshotNonces(HttpSession session) {
        if (session == null) {
            return Collections.emptyMap();
        }
        Map<String, String> nonces = new LinkedHashMap<>();
        synchronized (lockFor(session)) {
            List<String> order = loadOrderedNonceAttributes(session);
            int start = Math.max(0, order.size() - MAX_STAGED_NONCES);
            for (int i = start; i < order.size(); i++) {
                String name = order.get(i);
                Object value = session.getAttribute(name);
                if (value instanceof String nonce && !nonce.isBlank()) {
                    nonces.put(name, nonce);
                }
            }
            return nonces;
        }
    }

    /**
     * Restores authorization nonces onto the freshly rotated session, enforcing the
     * {@value #MAX_STAGED_NONCES}-entry cap and retaining only the most recent valid entries.
     *
     * @param session HttpSession the newly created session, or {@code null}
     * @param nonces Map snapshot captured via {@link #snapshotNonces(HttpSession)}
     */
    public static void restoreNonces(HttpSession session, Map<String, String> nonces) {
        if (session == null || nonces == null || nonces.isEmpty()) {
            return;
        }
        synchronized (lockFor(session)) {
            List<String> order = loadOrderedNonceAttributes(session);
            for (Map.Entry<String, String> entry : nonces.entrySet()) {
                String name = entry.getKey();
                String nonce = entry.getValue();
                if (name == null || !name.startsWith(AUTHORIZATION_NONCE_PREFIX)
                        || name.length() <= AUTHORIZATION_NONCE_PREFIX.length()
                        || nonce == null || nonce.isBlank()) {
                    continue;
                }
                order.remove(name);
                order.add(name);
                session.setAttribute(name, nonce);
            }
            evictExcess(session, order);
            if (order.isEmpty()) {
                session.removeAttribute(NONCE_ORDER_ATTRIBUTE);
            } else {
                session.setAttribute(NONCE_ORDER_ATTRIBUTE, new ArrayList<>(order));
            }
        }
    }

    /**
     * Holds the request token a consent-page login carried until the provider chooses a facility.
     *
     * <p>A provider assigned to more than one facility signs in to a session that is restricted to
     * the facility picker. The request token is bound to the provider only once a permitted
     * facility is chosen ({@link #takeTokenHeldForFacilitySelection}), so the consent page can
     * resume the original request afterwards.</p>
     *
     * @param session HttpSession the authenticated, facility-pending session
     * @param tokenId String the validated OAuth request token identifier
     */
    public static void holdTokenForFacilitySelection(HttpSession session, String tokenId) {
        if (session == null || tokenId == null || tokenId.isBlank()) {
            return;
        }
        session.setAttribute(FACILITY_SELECTION_TOKEN_ATTRIBUTE, tokenId);
    }

    /**
     * Removes and returns the request token held by {@link #holdTokenForFacilitySelection}.
     *
     * @param session HttpSession the session that just completed facility selection, or {@code null}
     * @return String the held request token identifier, or {@code null} when none was held
     */
    public static String takeTokenHeldForFacilitySelection(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object held = session.getAttribute(FACILITY_SELECTION_TOKEN_ATTRIBUTE);
        session.removeAttribute(FACILITY_SELECTION_TOKEN_ATTRIBUTE);
        return held instanceof String tokenId && !tokenId.isBlank() ? tokenId : null;
    }

    /**
     * Builds the session attribute name for one request token's consent nonce.
     */
    static String nonceAttribute(String tokenId) {
        return AUTHORIZATION_NONCE_PREFIX + tokenId;
    }

    private static List<String> loadOrderedNonceAttributes(HttpSession session) {
        List<String> ordered = new ArrayList<>();
        Object rawOrder = session.getAttribute(NONCE_ORDER_ATTRIBUTE);
        if (rawOrder instanceof List<?> stored) {
            for (Object item : stored) {
                if (item instanceof String name
                        && name.startsWith(AUTHORIZATION_NONCE_PREFIX)
                        && session.getAttribute(name) instanceof String
                        && !ordered.contains(name)) {
                    ordered.add(name);
                }
            }
        }
        // Reconcile any directly-set nonce attributes (e.g. from legacy paths or tests).
        Enumeration<String> names = session.getAttributeNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name.startsWith(AUTHORIZATION_NONCE_PREFIX)
                    && session.getAttribute(name) instanceof String
                    && !ordered.contains(name)) {
                ordered.add(name);
            }
        }
        return ordered;
    }

    private static void evictExcess(HttpSession session, List<String> order) {
        while (order.size() > MAX_STAGED_NONCES) {
            String evicted = order.remove(0);
            session.removeAttribute(evicted);
        }
    }
}
