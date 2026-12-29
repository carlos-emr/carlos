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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * How one request of a consent step ended (plan section 6): what the page shows next. Built by
 * {@code DhdrConsentOverrideService} and turned into JSON by the consent assembler.
 *
 * @param status          Status what happened
 * @param overrideId      Long the decision the step belongs to, or {@code null} when none was found
 * @param decision        DhdrConsentCodes.Decision what the user chose, or {@code null}
 * @param finalOutcome    DhdrConsentCodes.FinalOutcome how the decision ended, when it is finished
 * @param detail          String a fixed code saying why, for {@link Status#NOT_STARTED} and the refusals
 * @param missingItems    List&lt;String&gt; the context items that are missing, by name (CM08.01)
 * @param failedEvent     CmsEventResult the context event that was not acknowledged
 * @param launch          PcoiViewletLaunch where the viewlet loads from, for {@link Status#VIEWLET_READY}
 * @param usableUntil     Instant when the ONE ID connection can no longer be used
 * @param limits          DhdrSessionLimits when the CARLOS session ends for inactivity, or at the latest
 * @param otherStartedAt  Instant when the user's other open consent session began
 * @param otherOverrideId Long that other session's decision, which a take-over must name
 * @param supersededClose DhdrConsentCodes.CloseStatus what became of a taken-over session's close
 * @param closeStatus     DhdrConsentCodes.CloseStatus what became of this session's close
 * @param message         PcoiViewletMessage the codes the viewlet returned
 * @param search          DhdrSearchResult the search that followed the viewlet, or {@code null}
 * @since 2026-12-08
 */
public record DhdrConsentStep(
        Status status,
        Long overrideId,
        DhdrConsentCodes.Decision decision,
        DhdrConsentCodes.FinalOutcome finalOutcome,
        String detail,
        List<String> missingItems,
        CmsEventResult failedEvent,
        PcoiViewletLaunch launch,
        Instant usableUntil,
        DhdrSessionLimits limits,
        Instant otherStartedAt,
        Long otherOverrideId,
        DhdrConsentCodes.CloseStatus supersededClose,
        DhdrConsentCodes.CloseStatus closeStatus,
        PcoiViewletMessage message,
        DhdrSearchResult search) {

    /** What one request of a consent step did. */
    public enum Status {
        /** Refuse or Cancel was recorded; the decision is finished. */
        DECISION_RECORDED,
        /** Every context event was acknowledged: open the viewlet. */
        VIEWLET_READY,
        /** The user has another consent session open; offer to close it and continue here. */
        OTHER_SESSION_OPEN,
        /** A context event was not acknowledged; the user may try again (CM05.01). */
        CONTEXT_FAILED,
        /** {@code Patient-open} was refused; offer Try again and Connect ONE ID. */
        PATIENT_OPEN_REFUSED,
        /** The context cannot be sent now; {@code detail} says why. The decision is finished. */
        NOT_STARTED,
        /** The session's ONE ID connection must be renewed before the step can go on. */
        CONNECT_REQUIRED,
        /** The ONE ID organisation picker is waiting for the user. */
        AUTHORITY_PENDING,
        /** A viewlet attempt was recorded. */
        ATTEMPT_RECORDED,
        /** The viewlet's outcome was recorded and the session closed. */
        OUTCOME_RECORDED,
        /** The consent session is still the user's current one. */
        SESSION_CURRENT,
        /** The consent session was taken over from another window. */
        SESSION_SUPERSEDED,
        /** The consent session has ended. */
        SESSION_CLOSED,
        /** The search is older than its result is kept: search again (409). */
        SEARCH_TOO_OLD,
        /** The decision is finished: search again (409). */
        FINISHED,
        /** The request came under another ONE ID grant; the session was closed (409). */
        CONNECTION_CHANGED,
        /** Another request changed the decision at the same moment, or it was decided otherwise (409). */
        CONFLICT,
        /** No such decision for this user and patient (404). */
        NOT_FOUND;

        /**
         * @return int the HTTP status the page is answered with
         */
        public int httpStatus() {
            return switch (this) {
                case NOT_FOUND -> 404;
                case SEARCH_TOO_OLD, FINISHED, CONNECTION_CHANGED, CONFLICT -> 409;
                default -> 200;
            };
        }
    }

    /** Copies the list and requires a status. */
    public DhdrConsentStep {
        Objects.requireNonNull(status, "status");
        missingItems = missingItems == null ? List.of() : List.copyOf(missingItems);
    }

    /**
     * @param status     Status what happened
     * @param overrideId Long the decision, or {@code null}
     * @return DhdrConsentStep an answer with nothing else to say
     */
    public static DhdrConsentStep of(Status status, Long overrideId) {
        return new DhdrConsentStep(status, overrideId, null, null, null, List.of(), null, null, null, null, null,
                null, null, null, null, null);
    }

    /**
     * @return DhdrConsentStep the answer for a decision that is not the user's or does not exist
     */
    public static DhdrConsentStep notFound() {
        return of(Status.NOT_FOUND, null);
    }

    /**
     * @param decision DhdrConsentCodes.Decision the decision
     * @return DhdrConsentStep a copy naming the decision
     */
    public DhdrConsentStep withDecision(DhdrConsentCodes.Decision decision) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, detail, missingItems, failedEvent,
                launch, usableUntil, limits, otherStartedAt, otherOverrideId,
                supersededClose, closeStatus, message, search);
    }

    /**
     * @param outcome DhdrConsentCodes.FinalOutcome how the decision ended
     * @return DhdrConsentStep a copy naming the outcome
     */
    public DhdrConsentStep withFinalOutcome(DhdrConsentCodes.FinalOutcome outcome) {
        return new DhdrConsentStep(status, overrideId, decision, outcome, detail, missingItems, failedEvent,
                launch, usableUntil, limits, otherStartedAt, otherOverrideId,
                supersededClose, closeStatus, message, search);
    }

    /**
     * @param why   String a fixed code saying why
     * @param items List&lt;String&gt; the missing items by name, or empty
     * @return DhdrConsentStep a copy carrying the reason
     */
    public DhdrConsentStep withDetail(String why, List<String> items) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, why, items, failedEvent,
                launch, usableUntil, limits, otherStartedAt, otherOverrideId,
                supersededClose, closeStatus, message, search);
    }

    /**
     * @param event CmsEventResult the event that was not acknowledged
     * @return DhdrConsentStep a copy carrying it
     */
    public DhdrConsentStep withFailedEvent(CmsEventResult event) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, detail, missingItems, event,
                launch, usableUntil, limits, otherStartedAt, otherOverrideId,
                supersededClose, closeStatus, message, search);
    }

    /**
     * @param viewlet PcoiViewletLaunch where the viewlet loads from
     * @param until   Instant when the connection ends
     * @param session DhdrSessionLimits when the CARLOS session ends
     * @return DhdrConsentStep a copy carrying the launch
     */
    public DhdrConsentStep withLaunch(PcoiViewletLaunch viewlet, Instant until, DhdrSessionLimits session) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, detail, missingItems, failedEvent,
                viewlet, until, session, otherStartedAt, otherOverrideId,
                supersededClose, closeStatus, message, search);
    }

    /**
     * The user's other open consent session, which the page offers to take over. A take-over names
     * it, so that only the session the user was shown is closed (section 6.2).
     *
     * @param otherId   long that session's decision
     * @param startedAt Instant when that session began
     * @return DhdrConsentStep a copy carrying both
     */
    public DhdrConsentStep withOtherSession(long otherId, Instant startedAt) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, detail, missingItems, failedEvent,
                launch, usableUntil, limits, startedAt, otherId, supersededClose, closeStatus, message, search);
    }

    /**
     * @param taken DhdrConsentCodes.CloseStatus what became of a taken-over session's close, or {@code null}
     * @return DhdrConsentStep a copy carrying it
     */
    public DhdrConsentStep withSupersededClose(DhdrConsentCodes.CloseStatus taken) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, detail, missingItems, failedEvent,
                launch, usableUntil, limits, otherStartedAt, otherOverrideId, taken, closeStatus, message, search);
    }

    /**
     * @param close   DhdrConsentCodes.CloseStatus what became of this session's close
     * @param codes   PcoiViewletMessage what the viewlet returned
     * @param resumed DhdrSearchResult the search that followed, or {@code null}
     * @return DhdrConsentStep a copy carrying the outcome
     */
    public DhdrConsentStep withOutcome(DhdrConsentCodes.CloseStatus close, PcoiViewletMessage codes,
            DhdrSearchResult resumed) {
        return new DhdrConsentStep(status, overrideId, decision, finalOutcome, detail, missingItems, failedEvent,
                launch, usableUntil, limits, otherStartedAt, otherOverrideId, supersededClose, close, codes, resumed);
    }

    @Override
    public String toString() {
        return "DhdrConsentStep[status=" + status + ", overrideId=" + overrideId + ", finalOutcome=" + finalOutcome
                + ", detail=" + detail + "]";
    }
}
