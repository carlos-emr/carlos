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
package io.github.carlos_emr.carlos.integration.dhdr.validator;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentContextCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentSessionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletAttemptCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletOutcomeCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletLaunchResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads the posted values of the four requests that continue a consent step: the context retry,
 * a viewlet attempt, the viewlet's outcome and the session check (plan section 6). Each answers
 * empty when a value is not acceptable, and the controller answers 400.
 *
 * <p>A viewlet attempt records the address the frame loaded. It is never used to call anything;
 * it is accepted only when it is a plain HTTPS address, without query or fragment, whose origin
 * is in {@code oneid.viewlet.allowedOrigins}. A blocked origin is accepted only as a plain HTTPS
 * origin.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrConsentStepValidator {

    private static final Pattern DIGITS = Pattern.compile("^[0-9]{1,18}$");
    private static final int MAX_ENDPOINT = 512;
    private static final int MAX_ORIGIN = 255;

    private final OneIdDeploymentTrustRoots trustRoots;
    private final PcoiViewletMessageParser messageParser;

    /**
     * @param trustRoots    OneIdDeploymentTrustRoots the server's viewlet allowlist
     * @param messageParser PcoiViewletMessageParser reads the viewlet's codes
     */
    public DhdrConsentStepValidator(OneIdDeploymentTrustRoots trustRoots, PcoiViewletMessageParser messageParser) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
        this.messageParser = Objects.requireNonNull(messageParser, "messageParser");
    }

    /**
     * A take-over names the other session the page was shown, so that only that session is closed;
     * any other request names none.
     *
     * @param demographicNo int the patient
     * @param overrideRef   String the posted decision number
     * @param takeOver      String {@code true} when the user chose to close the other session
     * @param takeOverRef   String the other session's decision number, posted with a take-over only
     * @return Optional&lt;DhdrConsentContextCommand&gt; the command, or empty
     */
    public Optional<DhdrConsentContextCommand> context(int demographicNo, String overrideRef, String takeOver,
            String takeOverRef) {
        long overrideId = positiveLong(overrideRef);
        if (overrideId <= 0 || (takeOver != null && !"true".equals(takeOver) && !"false".equals(takeOver))) {
            return Optional.empty();
        }
        if (!"true".equals(takeOver)) {
            return takeOverRef == null || takeOverRef.isEmpty()
                    ? Optional.of(new DhdrConsentContextCommand(demographicNo, overrideId, null))
                    : Optional.empty();
        }
        long takeOverId = positiveLong(takeOverRef);
        if (takeOverId <= 0 || takeOverId == overrideId) {
            return Optional.empty();
        }
        return Optional.of(new DhdrConsentContextCommand(demographicNo, overrideId, takeOverId));
    }

    /**
     * @param demographicNo int the patient
     * @param overrideRef   String the posted decision number
     * @return Optional&lt;DhdrConsentSessionCommand&gt; the command, or empty
     */
    public Optional<DhdrConsentSessionCommand> session(int demographicNo, String overrideRef) {
        long overrideId = positiveLong(overrideRef);
        return overrideId <= 0 ? Optional.empty() : Optional.of(new DhdrConsentSessionCommand(demographicNo, overrideId));
    }

    /**
     * @param demographicNo int the patient
     * @param overrideRef   String the posted decision number
     * @param attemptRef    String the posted attempt number
     * @param status        String the posted status
     * @param endpoint      String the address the frame loaded
     * @param blockedOrigin String the origin the frame policy refused, or {@code null}
     * @return Optional&lt;DhdrViewletAttemptCommand&gt; the command, or empty
     */
    public Optional<DhdrViewletAttemptCommand> attempt(int demographicNo, String overrideRef, String attemptRef,
            String status, String endpoint, String blockedOrigin) {
        long overrideId = positiveLong(overrideRef);
        long attemptNo = positiveLong(attemptRef);
        Optional<DhdrConsentCodes.AttemptStatus> reported = DhdrConsentCodes.AttemptStatus.reported(status);
        String loaded = viewletEndpoint(endpoint);
        if (overrideId <= 0 || attemptNo < 1 || attemptNo > DhdrViewletAttemptCommand.MAX_ATTEMPTS
                || reported.isEmpty() || loaded == null) {
            return Optional.empty();
        }
        String blocked = null;
        if (reported.get() == DhdrConsentCodes.AttemptStatus.BLOCKED && blockedOrigin != null
                && !blockedOrigin.isBlank()) {
            blocked = plainOrigin(blockedOrigin.trim());
            if (blocked == null) {
                return Optional.empty();
            }
        }
        return Optional.of(new DhdrViewletAttemptCommand(demographicNo, overrideId, (int) attemptNo, reported.get(),
                loaded, blocked));
    }

    /**
     * @param demographicNo int the patient
     * @param overrideRef   String the posted decision number
     * @param ending        String the posted ending
     * @param successes     String[] the posted success codes, or {@code null}
     * @param errors        String[] the posted error codes, or {@code null}
     * @param utility       String[] the posted utility codes, or {@code null}
     * @param droppedRef    String how many codes the page dropped, or {@code null}
     * @return Optional&lt;DhdrViewletOutcomeCommand&gt; the command, or empty
     */
    public Optional<DhdrViewletOutcomeCommand> outcome(int demographicNo, String overrideRef, String ending,
            String[] successes, String[] errors, String[] utility, String droppedRef) {
        long overrideId = positiveLong(overrideRef);
        Optional<DhdrConsentCodes.Ending> ended = DhdrConsentCodes.Ending.fromCode(ending);
        long droppedOnPage = droppedRef == null || droppedRef.isBlank() ? 0 : positiveOrZero(droppedRef);
        if (overrideId <= 0 || ended.isEmpty() || droppedOnPage < 0) {
            return Optional.empty();
        }
        PcoiViewletMessage message = messageParser.read(successes, errors, utility,
                (int) Math.min(droppedOnPage, 1_000));
        return Optional.of(new DhdrViewletOutcomeCommand(demographicNo, overrideId, ended.get(), message));
    }

    /**
     * @param raw String a posted value
     * @return long the positive whole number it holds, or 0 when it holds none
     */
    static long positiveLong(String raw) {
        long value = positiveOrZero(raw);
        return value > 0 ? value : 0;
    }

    private static long positiveOrZero(String raw) {
        if (raw == null || !DIGITS.matcher(raw.trim()).matches()) {
            return -1;
        }
        return Long.parseLong(raw.trim());
    }

    /**
     * The origin and path of an allowed viewlet address, written as the launch writes it
     * ({@code PcoiViewletLaunch#endpoint()}): the canonical origin, and {@code /} for the root.
     * The path takes plain segments only, as the launch's does. Returns {@code null} otherwise.
     */
    // FindSecBugs IMPROPER_UNICODE: The scheme of a parsed java.net.URI, which admits only ASCII scheme letters, so no other character folds to https; the address must also match an allowed viewlet origin. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "the scheme of a parsed java.net.URI, which admits only ASCII scheme letters, so no other character folds to https; the address must also match an allowed viewlet origin")
    private String viewletEndpoint(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty() || value.length() > MAX_ENDPOINT) {
            return null;
        }
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getRawUserInfo() != null || uri.getHost() == null) {
                return null;
            }
            String path = uri.getRawPath() == null ? "" : uri.getRawPath();
            if (!PcoiViewletLaunchResolver.PLAIN_PATH.matcher(path).matches() || !trustRoots.isAllowedViewletUrl(value)) {
                return null;
            }
            return OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(value) + (path.isEmpty() ? "/" : path);
        } catch (URISyntaxException | IllegalArgumentException notAnAddress) {
            return null;
        }
    }

    /** A plain HTTPS origin, or {@code null}. */
    private static String plainOrigin(String raw) {
        if (raw.length() > MAX_ORIGIN) {
            return null;
        }
        try {
            String origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(raw);
            return origin.equals(raw) ? origin : null;
        } catch (IllegalArgumentException notAnOrigin) {
            return null;
        }
    }
}
