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
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.web.util.WebUtils;

/**
 * Carries opaque, session-bound SMART-on-FHIR consent handles across {@code /fhir/r4/smart/authorize}
 * and {@code /smart/consent}. No OAuth credentials, tokens, or PHI are placed in session URLs or logs.
 *
 * <p>Bounded to at most 8 concurrent handles per browser session with a 300-second TTL, mirroring
 * CARLOS's {@link MobileBrowser} hygiene without touching or colliding with {@code /oauth2/*}.</p>
 *
 * @since 2026-12-21
 */
public final class SmartBrowser {

    /** Context-relative clinician SMART consent route. */
    public static final String CONSENT = "/smart/consent";

    /** Maximum concurrent pending SMART consent handles per browser session. */
    public static final int MAX_PENDING_PER_SESSION = 8;

    /** Maximum lifetime of a session-bound consent handle (seconds). */
    public static final long HANDLE_TTL_SECONDS = 300L;

    private static final String PENDING_ATTR = SmartBrowser.class.getName() + ".pending";
    private static final String NATIVE_MFA_VERIFIED_ATTR = MobileBrowser.class.getName() + ".verifiedLogin";

    private SmartBrowser() {
    }

    /**
     * Session-bound opaque handle and its expiration timestamp.
     *
     * @param id        String high-entropy URL-safe handle
     * @param expiresAt long epoch seconds deadline
     */
    public record Attempt(String id, long expiresAt) implements Serializable {
        @Override
        public String toString() {
            return "Attempt[protected]";
        }
    }

    /**
     * Returns whether the current authenticated clinician session carries either verified native
     * CARLOS MFA assurance or an active Direct ONE ID primary session handle.
     *
     * @param staff LoggedInInfo active clinician session
     * @return boolean {@code true} if MFA or Direct ONE ID assurance is present
     */
    public static boolean isClinicianAssuranceVerified(LoggedInInfo staff) {
        if (staff == null || staff.getSession() == null || staff.getLoggedInSecurity() == null
                || staff.getLoggedInSecurity().getSecurityNo() == null) {
            return false;
        }
        return isDirectOneIdSession(staff.getSession()) || isNativeMfaVerified(staff);
    }

    /**
     * Returns whether the current authenticated clinician session satisfies the exact assurance
     * method bound to a staged SMART launch context.
     *
     * <p>For {@link SmartLaunchContext#AUTH_METHOD_NATIVE_MFA}, strictly requires
     * {@code NATIVE_MFA_VERIFIED_ATTR} so a hybrid Direct ONE ID session handle can never satisfy
     * a native-MFA-bound launch. For {@link SmartLaunchContext#AUTH_METHOD_ONEID_DIRECT}, strictly
     * requires an active {@code ONEID_PRIMARY_GRANT_HANDLE}. Unknown methods fail closed.</p>
     *
     * @param staff              LoggedInInfo active clinician session
     * @param expectedAuthMethod String staged launch {@code authMethod}
     * @return boolean {@code true} only when the session satisfies {@code expectedAuthMethod}
     */
    public static boolean isClinicianAssuranceVerified(LoggedInInfo staff, String expectedAuthMethod) {
        if (staff == null || staff.getSession() == null || staff.getLoggedInSecurity() == null
                || staff.getLoggedInSecurity().getSecurityNo() == null) {
            return false;
        }
        if (SmartLaunchContext.AUTH_METHOD_NATIVE_MFA.equals(expectedAuthMethod)) {
            return isNativeMfaVerified(staff);
        }
        if (SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(expectedAuthMethod)) {
            return isDirectOneIdSession(staff.getSession());
        }
        return false;
    }

    /**
     * Returns whether the clinician session holds a verified native CARLOS MFA marker matching
     * the logged-in security account id.
     *
     * @param staff LoggedInInfo active clinician session
     * @return boolean {@code true} when {@code NATIVE_MFA_VERIFIED_ATTR} matches {@code security.id}
     */
    public static boolean isNativeMfaVerified(LoggedInInfo staff) {
        if (staff == null || staff.getSession() == null || staff.getLoggedInSecurity() == null) {
            return false;
        }
        Integer securityId = staff.getLoggedInSecurity().getId();
        return securityId != null
                && Objects.equals(securityId, staff.getSession().getAttribute(NATIVE_MFA_VERIFIED_ATTR));
    }

    /**
     * Returns whether the clinician session holds an active Direct ONE ID primary grant handle.
     *
     * @param session HttpSession current browser session
     * @return boolean {@code true} when backed by Direct ONE ID
     */
    public static boolean isDirectOneIdSession(HttpSession session) {
        if (session == null) {
            return false;
        }
        Object oneIdHandle = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
        return oneIdHandle instanceof String handle && !handle.isBlank();
    }

    /**
     * Returns unexpired pending SMART consent handles held in {@code session}.
     *
     * @param session HttpSession browser session
     * @return List&lt;Attempt&gt; live attempts
     */
    public static List<Attempt> pending(HttpSession session) {
        if (session == null || !(session.getAttribute(PENDING_ATTR) instanceof List<?> values)) {
            return List.of();
        }
        long now = Instant.now().getEpochSecond();
        return values.stream()
                .filter(Attempt.class::isInstance)
                .map(Attempt.class::cast)
                .filter(attempt -> attempt.expiresAt() > now)
                .toList();
    }

    /**
     * Binds an opaque staged SMART consent handle to the clinician's authenticated session.
     *
     * @param request       HttpServletRequest incoming authorize request (must have active session)
     * @param handle        String opaque high-entropy handle
     * @param startedEpochS long epoch seconds timestamp
     * @return String context-relative redirect path to {@code /smart/consent?request=<handle>}
     */
    public static String stage(HttpServletRequest request, String handle, long startedEpochS) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new SmartProtocolException(401, "login_required", "Authenticated clinician session is required");
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                List<Attempt> ids = new ArrayList<>(pending(session));
                while (ids.size() >= MAX_PENDING_PER_SESSION) {
                    ids.removeFirst();
                }
                ids.add(new Attempt(handle, startedEpochS + HANDLE_TTL_SECONDS));
                session.setAttribute(PENDING_ATTR, List.copyOf(ids));
                return CONSENT + "?request=" + handle;
            }
        } catch (IllegalStateException invalidated) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "Session rotated during staging");
        }
    }

    /**
     * Extracts and verifies a single session-bound handle from parameter {@code field}.
     *
     * @param request HttpServletRequest incoming consent request
     * @param field   String parameter name (e.g. {@code request})
     * @return String matching session-bound handle or {@code null}
     */
    public static String handle(HttpServletRequest request, String field) {
        String[] values = request.getParameterValues(field);
        if (values == null || values.length != 1 || !values[0].matches("[A-Za-z0-9_-]{43}")) {
            return null;
        }
        return pending(request.getSession(false)).stream()
                .map(Attempt::id)
                .filter(values[0]::equals)
                .findFirst()
                .orElse(null);
    }

    /**
     * Removes a consumed or abandoned handle from the browser session without discarding other tabs.
     *
     * @param session HttpSession browser session
     * @param handle  String handle to remove
     */
    public static void consume(HttpSession session, String handle) {
        if (session == null || handle == null) {
            return;
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                List<Attempt> ids = new ArrayList<>(pending(session));
                ids.removeIf(attempt -> attempt.id().equals(handle));
                if (ids.isEmpty()) {
                    session.removeAttribute(PENDING_ATTR);
                } else {
                    session.setAttribute(PENDING_ATTR, List.copyOf(ids));
                }
            }
        } catch (IllegalStateException ignored) {
            // Session already invalidated.
        }
    }
}
