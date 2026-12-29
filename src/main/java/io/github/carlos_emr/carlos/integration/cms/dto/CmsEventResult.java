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
package io.github.carlos_emr.carlos.integration.cms.dto;

import java.util.List;
import java.util.Objects;

/**
 * How one CMS event ended, after every attempt that was made: acknowledged, answered with an
 * error, never answered, or never sent and why. The page tells the user which event stopped the
 * sequence and, for an answer from CMS, its code and reason.
 *
 * @param event        String the event or transaction, as {@code CmsEvents} names it
 * @param outcome      Outcome how it ended
 * @param httpStatus   Integer the last attempt's HTTP status, or {@code null}
 * @param cmsCode      String the {@code code} CMS returned, or {@code null}
 * @param reason       String the {@code reason} CMS returned, already redacted, or {@code null}
 * @param errorCodes   List&lt;String&gt; the error codes CMS returned
 * @param hubTopic     String the topic the event was sent on, or the topic created; {@code null}
 *                     when there is none
 * @param attempts     int how many attempts were sent
 * @param eventId      String the event's {@code id}, the first attempt's {@code X-Request-Id};
 *                     {@code null} when nothing was sent
 * @param supportRef   String the last attempt's support reference, or {@code null}
 * @param missingItems List&lt;String&gt; for {@link Outcome#MISSING_DATA}, the names of what is missing
 * @since 2026-12-08
 */
public record CmsEventResult(
        String event,
        Outcome outcome,
        Integer httpStatus,
        String cmsCode,
        String reason,
        List<String> errorCodes,
        String hubTopic,
        int attempts,
        String eventId,
        String supportRef,
        List<String> missingItems) {

    /** How an event ended. */
    public enum Outcome {
        /** CMS acknowledged it. */
        ACKNOWLEDGED,
        /** Nothing needed sending: the topic exists, the login was sent, the language is the same. */
        NOT_NEEDED,
        /** CMS answered with a 4xx other than 401: an answer, not silence; not repeated. */
        REFUSED,
        /** The gateway answered 401: the ONE ID token is no longer accepted. */
        UNAUTHORIZED,
        /** CMS answered with a 5xx carrying its own error after the last attempt. */
        SERVICE_ERROR,
        /** No acknowledgement after the last attempt: a timeout, a transport failure or a bare 5xx. */
        NO_ANSWER,
        /** A success status whose reply could not be used, or a status CMS does not send. */
        UNEXPECTED_REPLY,
        /** Not sent: no usable ONE ID grant. */
        CONNECT_REQUIRED,
        /** Not sent: an organisation choice is pending. */
        AUTHORITY_PENDING,
        /** Not sent: the session's grant is no longer the one the action began under. */
        CONNECTION_CHANGED,
        /** Not sent: the gateway settings do not allow the call. */
        NOT_SET_UP,
        /** Not sent: the gateway's limit on simultaneous calls was reached. */
        BUSY,
        /** Not sent: refused by CARLOS for another reason. */
        REFUSED_LOCALLY,
        /** Not sent: the request's time budget does not cover the call. */
        OUT_OF_TIME,
        /** Not sent: an item the event needs is missing (CM08.01). */
        MISSING_DATA
    }

    /** Copies the lists and requires the event and the outcome. */
    public CmsEventResult {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(outcome, "outcome");
        errorCodes = errorCodes == null ? List.of() : List.copyOf(errorCodes);
        missingItems = missingItems == null ? List.of() : List.copyOf(missingItems);
    }

    /**
     * @param event    String the event
     * @param outcome  Outcome a not-sent outcome
     * @param hubTopic String the topic, or {@code null}
     * @return CmsEventResult a result for an event that was not sent
     */
    public static CmsEventResult notSent(String event, Outcome outcome, String hubTopic) {
        return new CmsEventResult(event, outcome, null, null, null, List.of(), hubTopic, 0, null, null, List.of());
    }

    /**
     * @param event    String the event
     * @param hubTopic String the topic it would have been sent on
     * @return CmsEventResult the result of an event that did not need sending
     */
    public static CmsEventResult notNeeded(String event, String hubTopic) {
        return notSent(event, Outcome.NOT_NEEDED, hubTopic);
    }

    /**
     * @param event    String the event
     * @param hubTopic String the topic, or {@code null}
     * @param missing  List&lt;String&gt; the names of the missing items
     * @return CmsEventResult the result of an event that lacked data
     */
    public static CmsEventResult missingData(String event, String hubTopic, List<String> missing) {
        return new CmsEventResult(event, Outcome.MISSING_DATA, null, null, null, List.of(), hubTopic, 0, null,
                null, missing);
    }

    /**
     * @return boolean whether the sequence can go on: CMS acknowledged the event, or it was not needed
     */
    public boolean isAcknowledged() {
        return outcome == Outcome.ACKNOWLEDGED || outcome == Outcome.NOT_NEEDED;
    }

    /**
     * @return boolean whether at least one attempt left CARLOS
     */
    public boolean wasSent() {
        return attempts > 0;
    }

    /**
     * @return boolean whether CMS gave an answer that is not an acknowledgement and that a repeat
     *         would not change
     */
    public boolean isAnsweredWithError() {
        return outcome == Outcome.REFUSED || outcome == Outcome.SERVICE_ERROR || outcome == Outcome.UNAUTHORIZED
                || outcome == Outcome.UNEXPECTED_REPLY;
    }

    /**
     * @param newAttempts int how many attempts were made in all
     * @param firstId     String the event id
     * @return CmsEventResult this result with the attempt count and event id of the whole event
     */
    public CmsEventResult withAttempts(int newAttempts, String firstId) {
        return new CmsEventResult(event, outcome, httpStatus, cmsCode, reason, errorCodes, hubTopic, newAttempts,
                firstId, supportRef, missingItems);
    }

    /**
     * @param topic String the topic
     * @return CmsEventResult this result naming the topic
     */
    public CmsEventResult withHubTopic(String topic) {
        return new CmsEventResult(event, outcome, httpStatus, cmsCode, reason, errorCodes, topic, attempts, eventId,
                supportRef, missingItems);
    }
}
