/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSessionLimits;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Works out the viewlet window's time limits (plan section 6.4): how long the page waits for the
 * frame to load, and when the user's CARLOS session will end while the PCOI viewlet is open, so
 * the window can say so from the start.
 *
 * <p>The load wait is the gateway timeout period, the ONE ID profile's gateway read timeout,
 * bounded as the gateway client bounds it; with no readable profile it is the client's default.</p>
 *
 * <p>Work inside the viewlet is not activity CARLOS can see, so the window shows the shortest
 * inactivity limit that applies: {@code INACTIVITY_LIMIT_MINS} (60 minutes by default), the
 * container's session timeout, and, for a session opened with ONE ID, the ONE ID profile's idle
 * limit. A session opened with ONE ID also ends at its sign-in grant's absolute limit or broker
 * end, whichever comes first; no activity moves that time.</p>
 *
 * <p>Nothing here changes a limit: it only reads them. The limits are shown, not enforced here,
 * so a profile or grant that cannot be read leaves the other limits standing rather than failing
 * a consent step whose patient context is already open at Ontario Health. For that reason this
 * class opens no transaction of its own: each read runs in the DAO's own transaction, so a read
 * that fails rolls back only itself, and catching it here really does let the step go on. Inside
 * one shared transaction the failed read would mark the whole transaction for rollback, and its
 * commit would throw even though the failure had been caught.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrSessionLimitResolver {

    /** The general inactivity limit when {@code INACTIVITY_LIMIT_MINS} is not set or not a number. */
    static final int DEFAULT_INACTIVITY_LIMIT_MINS = 60;

    private static final Logger LOGGER = LogManager.getLogger(DhdrSessionLimitResolver.class);

    private final OneIdBrowserGrantDao grantDao;
    private final OneIdProfileRuntimeLoader profileLoader;
    private final Supplier<String> inactivitySetting;

    /**
     * The resolver as Spring creates it: the general limit is read from {@code CarlosProperties}.
     *
     * @param grantDao      OneIdBrowserGrantDao the ONE ID grants
     * @param profileLoader OneIdProfileRuntimeLoader the active ONE ID profile
     */
    @Autowired
    public DhdrSessionLimitResolver(OneIdBrowserGrantDao grantDao, OneIdProfileRuntimeLoader profileLoader) {
        this(grantDao, profileLoader,
                () -> CarlosProperties.getInstance().getProperty("INACTIVITY_LIMIT_MINS"));
    }

    /**
     * @param inactivitySetting Supplier&lt;String&gt; the raw {@code INACTIVITY_LIMIT_MINS} value; a test passes its own
     */
    DhdrSessionLimitResolver(OneIdBrowserGrantDao grantDao, OneIdProfileRuntimeLoader profileLoader,
            Supplier<String> inactivitySetting) {
        this.grantDao = Objects.requireNonNull(grantDao, "grantDao");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.inactivitySetting = Objects.requireNonNull(inactivitySetting, "inactivitySetting");
    }

    /**
     * @param request HttpServletRequest the user's request
     * @return DhdrSessionLimits the shortest inactivity limit and, for a session opened with ONE
     *         ID, the end no activity moves; never fails because a profile or grant cannot be read
     */
    public DhdrSessionLimits resolve(HttpServletRequest request) {
        Objects.requireNonNull(request, "request");
        Optional<OneIdRegistrationProfile> profile = activeProfile();
        long idleSeconds = generalLimitMinutes() * 60L;
        Instant fixedEnd = null;
        HttpSession session = request.getSession(false);
        if (session != null) {
            int containerSeconds = session.getMaxInactiveInterval();
            if (containerSeconds > 0) {
                idleSeconds = Math.min(idleSeconds, containerSeconds);
            }
            Object handle = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
            if (handle instanceof String raw && !raw.isBlank()) {
                Optional<Integer> oneIdIdle = profile.map(OneIdRegistrationProfile::getMaxIdleSeconds)
                        .filter(seconds -> seconds > 0);
                if (oneIdIdle.isPresent()) {
                    idleSeconds = Math.min(idleSeconds, oneIdIdle.get());
                }
                fixedEnd = grantEnd(raw);
            }
        }
        int loadSeconds = profile.map(OneIdRegistrationProfile::getGatewayReadTimeoutSeconds)
                .filter(seconds -> seconds > 0)
                .map(seconds -> Math.min(seconds, OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS))
                .orElse(OneAccessGatewayConfig.DEFAULT_READ_TIMEOUT_SECONDS);
        return new DhdrSessionLimits((int) Math.max(1, Math.min(Integer.MAX_VALUE, idleSeconds)), fixedEnd,
                loadSeconds);
    }

    /** {@code INACTIVITY_LIMIT_MINS}, read as {@code LoginFilter} and the logout broadcast read it. */
    private long generalLimitMinutes() {
        String raw = inactivitySetting.get();
        if (raw != null && !raw.isBlank()) {
            try {
                int minutes = Integer.parseInt(raw.trim());
                if (minutes > 0) {
                    return minutes;
                }
            } catch (NumberFormatException notANumber) {
                LOGGER.debug("INACTIVITY_LIMIT_MINS is not a number; the default applies");
            }
        }
        return DEFAULT_INACTIVITY_LIMIT_MINS;
    }

    private Optional<OneIdRegistrationProfile> activeProfile() {
        try {
            return profileLoader.loadActiveProfile().map(OneIdProfileRuntimeLoader.LoadedProfile::profile);
        } catch (RuntimeException unreadable) {
            // The limits are shown, not enforced here: a profile that cannot be read leaves the
            // other limits standing rather than failing the consent step.
            LOGGER.warn("ONE ID profile limits could not be read: {}", unreadable.getClass().getName());
            return Optional.empty();
        }
    }

    /** The sign-in grant's absolute limit or broker end, whichever is earlier; {@code null} when unknown. */
    private Instant grantEnd(String rawHandle) {
        Optional<OneIdBrowserGrant> grant;
        try {
            grant = grantDao.findByGrantHandleSha256(
                    OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle)));
        } catch (RuntimeException unreadable) {
            // As for the profile: the window then shows the inactivity limit alone.
            LOGGER.warn("ONE ID grant limits could not be read: {}", unreadable.getClass().getName());
            return null;
        }
        if (grant.isEmpty()) {
            return null;
        }
        Instant absolute = grant.get().getAbsoluteExpiresAt();
        Instant broker = grant.get().getBrokerExpiresAt();
        if (absolute == null) {
            return broker;
        }
        return broker != null && broker.isBefore(absolute) ? broker : absolute;
    }
}
