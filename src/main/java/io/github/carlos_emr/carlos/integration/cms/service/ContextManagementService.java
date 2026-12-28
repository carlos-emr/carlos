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
package io.github.carlos_emr.carlos.integration.cms.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogRecord;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsReply;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsTopicSession;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsEvents;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import jakarta.persistence.PersistenceException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Sends Context Management Service events through the ONE Access Gateway (CM01 to CM08).
 *
 * <p><b>One grant.</b> Every call is bound to the grant in the caller's {@link CmsCallScope},
 * read once when the user's action began. If the session's grant changes part-way, the gateway
 * refuses the next call and nothing more is sent.</p>
 *
 * <p><b>Which event, when.</b> A topic is created once per grant; {@code OH.userLogin} is sent
 * once per topic, because CMS ignores a second one; {@code OH.languageChange} only when the user's
 * language differs from the one last acknowledged on the topic. {@code Patient-open},
 * {@code OH.consentTargetChange} and {@code Patient-close} are sent as the caller asks.</p>
 *
 * <p><b>One patient on a topic.</b> Contextual launch, OLIS and DHDR share the grant's topic, and
 * the provincial applications show whichever patient it holds. The service therefore remembers
 * which patient was last opened on each topic and not yet closed, whichever module opened it. A
 * module that opens another one closes that patient first ({@link #switchPatient},
 * {@link #closePatientOfAnotherModule}), and a late {@code Patient-close} for a patient who has
 * been replaced is not sent, since it would clear the patient the user sees now. The memory is
 * this server's only: a grant is usable only in the browser session it was given to, which does
 * not outlive the server either.</p>
 *
 * <p><b>Repeats.</b> An event that receives no acknowledgement (a timeout, a transport failure or
 * any HTTP 5xx) is sent again, up to {@link CmsAttempts#maxAttempts()} attempts in total, with a
 * new {@code X-Request-Id} each time and the same event {@code id} and {@code timestamp}, so CMS
 * can recognise the repeat. The event id is the first attempt's {@code X-Request-Id}. A 4xx is an
 * answer, not silence, and is not repeated. A 5xx whose body is CMS's own error is reported as
 * the service's error after the last attempt; a bare 5xx as no answer.</p>
 *
 * <p><b>Time.</b> No CMS call has a timeout of its own: the gateway profile's read timeout applies
 * (OAG03.02). The request's first call always runs; any later one starts only while the
 * request's time budget covers it and the calls {@link CmsAttempts} reserves after it.</p>
 *
 * <p><b>Log.</b> Every attempt, and every event that could not be sent, is written to the context
 * log (CM07.01) in a transaction of its own.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class ContextManagementService {

    /** The service code CMS calls are made, limited and logged under. */
    public static final String SERVICE_CODE = "CMS";

    /** A topic CMS returned: visible ASCII, at most the column's 255. */
    static final Pattern HUB_TOPIC = Pattern.compile("^[\\x21-\\x7E]{1,255}$");

    private static final Logger LOG = LogManager.getLogger(ContextManagementService.class);

    private static final String JSON = "application/json";

    /** Ontario Health clears a topic's context after eight hours, with the ONE ID session. */
    private static final Duration TOPIC_LIFE = Duration.ofHours(8);

    private static final int MOST_TOPICS = 10_000;

    /** Refusals that mean the grant this action began under is no longer the session's. */
    private static final Set<String> GRANT_CHANGED = Set.of(
            OneAccessGatewayClient.REASON_GATEWAY_GRANT_CHANGED,
            OneAccessGatewayClient.REASON_GRANT_CHANGED_BEFORE_DISPATCH);

    /** Refusals that an administrator must fix in the ONE ID or server settings. */
    private static final Set<String> NOT_SET_UP = Set.of(
            "GATEWAY_CONFIG_INVALID",
            "UNSUBSCRIBED_GATEWAY_SERVICE",
            "GATEWAY_ORIGIN_REJECTED",
            "GATEWAY_ENDPOINT_INVALID",
            "GATEWAY_DNS_EMPTY",
            "GATEWAY_NON_PUBLIC_IP_REJECTED");

    /** The client's reason when a call was made but its own audit row could not be completed. */
    private static final String AUDIT_COMPLETION_FAILED = "AUDIT_COMPLETION_FAILED";

    private final OneAccessGatewayClient gatewayClient;
    private final CmsEventComposer composer;
    private final CmsResponseParser responseParser;
    private final CmsContextSessionLoader sessionLoader;
    private final CmsContextSessionPersister sessionPersister;
    private final CmsContextLogPersister logPersister;
    private final Clock clock;

    /** The patient each topic may still hold, by topic. Kept in memory only and never logged. */
    private final Cache<String, OpenPatient> openPatients = Caffeine.newBuilder()
            .maximumSize(MOST_TOPICS)
            .expireAfterWrite(TOPIC_LIFE)
            .build();

    /** One lock per grant while its topic is looked up or created; a lock nobody holds is dropped. */
    private final Cache<Long, Object> topicLocks = Caffeine.newBuilder().weakValues().build();

    /** One lock per hub topic serializing patient open, switch, and close transitions on that topic. */
    private final Cache<String, Object> patientTopicLocks = Caffeine.newBuilder().weakValues().build();

    /**
     * A patient opened on a topic and not known to be closed. The close must carry the same
     * patient as the open (CM06.03), so the patient is kept as it was sent.
     *
     * @param clinicalObject String the clinical security object of the module that opened the patient
     * @param patient        CmsPatientContext the patient
     * @param demographicNo  int the patient's number
     * @param confirmed      boolean whether CMS acknowledged the {@code Patient-open}
     */
    private record OpenPatient(String clinicalObject, CmsPatientContext patient, int demographicNo,
                               boolean confirmed) {

        boolean isFor(CmsPatientContext other) {
            return patient.resourceId().equals(other.resourceId());
        }

        OpenPatient acknowledged() {
            return new OpenPatient(clinicalObject, patient, demographicNo, true);
        }
    }

    /** Builds the body of an event from its id and timestamp, which every attempt repeats. */
    @FunctionalInterface
    interface BodyMaker {
        String make(String eventId, Instant timestamp);
    }

    /** What one event sends. */
    record Outgoing(String event, String operation, String path, String hubTopic, Integer demographicNo,
                    BodyMaker body, boolean expectsTopic) {
    }

    /** One attempt's outcome, before the attempts are counted. */
    record Attempt(CmsEventResult result, boolean sent, String detail, OneAccessGatewayResponse response) {
    }

    /**
     * @param gatewayClient    OneAccessGatewayClient sends the calls
     * @param composer         CmsEventComposer builds the bodies
     * @param responseParser   CmsResponseParser reads the replies
     * @param sessionLoader    CmsContextSessionLoader reads each grant's topic
     * @param sessionPersister CmsContextSessionPersister writes each grant's topic
     * @param logPersister     CmsContextLogPersister writes the context log
     * @param clock            Clock the ONE ID clock
     */
    public ContextManagementService(
            OneAccessGatewayClient gatewayClient,
            CmsEventComposer composer,
            CmsResponseParser responseParser,
            CmsContextSessionLoader sessionLoader,
            CmsContextSessionPersister sessionPersister,
            CmsContextLogPersister logPersister,
            @Qualifier("oneIdClock") Clock clock) {
        this.gatewayClient = Objects.requireNonNull(gatewayClient, "gatewayClient");
        this.composer = Objects.requireNonNull(composer, "composer");
        this.responseParser = Objects.requireNonNull(responseParser, "responseParser");
        this.sessionLoader = Objects.requireNonNull(sessionLoader, "sessionLoader");
        this.sessionPersister = Objects.requireNonNull(sessionPersister, "sessionPersister");
        this.logPersister = Objects.requireNonNull(logPersister, "logPersister");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Makes sure the grant has a topic, that {@code OH.userLogin} has been acknowledged on it, and
     * that the language last acknowledged is the user's. Each step runs only when it is needed.
     *
     * @param scope CmsCallScope the request's calls
     * @param user  CmsUserContext who the user is
     * @return CmsEventResult the first step that was not acknowledged, or the last that was; its
     *         {@code hubTopic} names the topic whenever one exists
     */
    public CmsEventResult establishUserContext(CmsCallScope scope, CmsUserContext user) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(user, "user");
        CmsEventResult topicResult = ensureHubTopic(scope);
        if (!topicResult.isAcknowledged()) {
            return topicResult;
        }
        Optional<CmsTopicSession> session = sessionLoader.findCurrent(scope.context().grantId());
        if (session.isEmpty()) {
            // The row written a moment ago is gone: the grant was purged meanwhile.
            return CmsEventResult.notSent(CmsEvents.USER_LOGIN, CmsEventResult.Outcome.CONNECT_REQUIRED, null);
        }
        CmsTopicSession current = session.get();
        String topic = current.hubTopic();
        if (!current.hasUserLogin()) {
            CmsEventResult login = userLogin(scope, topic, user);
            if (login.outcome() == CmsEventResult.Outcome.ACKNOWLEDGED) {
                remember(() -> sessionPersister.markUserLogin(current.id(), user.organizationUpi(),
                        user.appLanguage(), scope.providerNo(), clock.instant()));
            }
            return login;
        }
        if (!user.appLanguage().equals(current.sentAppLanguage())) {
            CmsEventResult change = languageChange(scope, topic, user.appLanguage());
            if (change.outcome() == CmsEventResult.Outcome.ACKNOWLEDGED) {
                remember(() -> sessionPersister.markLanguage(current.id(), user.appLanguage(), scope.providerNo(),
                        clock.instant()));
            }
            return change;
        }
        return CmsEventResult.notNeeded(CmsEvents.USER_LOGIN, topic);
    }

    /**
     * Returns the grant's topic, creating it when the grant has none. Two windows of one session can
     * ask at the same moment: the second then waits, and uses the topic the first has created.
     *
     * @param scope CmsCallScope the request's calls
     * @return CmsEventResult {@code NOT_NEEDED} with the existing topic, {@code ACKNOWLEDGED} with
     *         a new one, or why none could be had
     */
    public CmsEventResult ensureHubTopic(CmsCallScope scope) {
        synchronized (topicLocks.get(scope.context().grantId(), grantId -> new Object())) {
            return findOrCreateHubTopic(scope);
        }
    }

    private CmsEventResult findOrCreateHubTopic(CmsCallScope scope) {
        long grantId = scope.context().grantId();
        Optional<CmsTopicSession> existing = sessionLoader.findCurrent(grantId);
        if (existing.isPresent()) {
            return CmsEventResult.notNeeded(CmsEvents.CREATE_HUB_TOPIC, existing.get().hubTopic());
        }
        CmsEventResult created = send(scope, new Outgoing(CmsEvents.CREATE_HUB_TOPIC, "cms-create-hub-topic",
                scope.endpoint().topicPath(), null, null, null, true), CmsAttempts.STANDARD);
        if (created.outcome() != CmsEventResult.Outcome.ACKNOWLEDGED) {
            return created;
        }
        CmsTopicSession stored;
        try {
            stored = sessionPersister.saveTopic(grantId, scope.providerNo(), created.hubTopic(), clock.instant());
        } catch (DataAccessException | PersistenceException conflict) {
            // Another request stored a topic for this grant at the same moment: use that one.
            Optional<CmsTopicSession> winner = sessionLoader.findCurrent(grantId);
            if (winner.isEmpty()) {
                throw conflict;
            }
            stored = winner.get();
        }
        return created.withHubTopic(stored.hubTopic());
    }

    /**
     * {@code OH.userLogin}, with the language.
     *
     * @param scope    CmsCallScope the request's calls
     * @param hubTopic String the topic
     * @param user     CmsUserContext who the user is
     * @return CmsEventResult how it ended
     */
    public CmsEventResult userLogin(CmsCallScope scope, String hubTopic, CmsUserContext user) {
        if (!user.missingItems().isEmpty()) {
            return missing(scope, CmsEvents.USER_LOGIN, hubTopic, null,
                    user.missingItems().stream().map(Enum::name).toList());
        }
        return send(scope, new Outgoing(CmsEvents.USER_LOGIN, "cms-user-login", scope.endpoint().eventPath(),
                hubTopic, null, (id, at) -> composer.userLogin(id, at, hubTopic, user), false),
                CmsAttempts.STANDARD);
    }

    /**
     * {@code OH.languageChange}.
     *
     * @param scope       CmsCallScope the request's calls
     * @param hubTopic    String the topic
     * @param appLanguage String {@code en} or {@code fr}
     * @return CmsEventResult how it ended
     */
    public CmsEventResult languageChange(CmsCallScope scope, String hubTopic, String appLanguage) {
        return send(scope, new Outgoing(CmsEvents.LANGUAGE_CHANGE, "cms-language-change",
                scope.endpoint().eventPath(), hubTopic, null,
                (id, at) -> composer.languageChange(id, at, hubTopic, appLanguage), false), CmsAttempts.STANDARD);
    }

    /**
     * {@code Patient-open}. The caller records that a patient is about to be opened before it
     * calls this, because the event may reach CMS even when no acknowledgement comes back.
     *
     * @param scope         CmsCallScope the request's calls
     * @param hubTopic      String the topic
     * @param patient       CmsPatientContext the patient
     * @param demographicNo int the patient's number, for the gateway's privilege check and the log
     * @param attempts      CmsAttempts how often it may be sent
     * @return CmsEventResult how it ended
     */
    public CmsEventResult patientOpen(CmsCallScope scope, String hubTopic, CmsPatientContext patient,
                                      int demographicNo, CmsAttempts attempts) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        Objects.requireNonNull(patient, "patient");
        synchronized (patientTopicLock(hubTopic)) {
            // Remembered before it is sent: the event may reach CMS even when no answer comes back.
            OpenPatient opening = new OpenPatient(scope.clinicalObject(), patient, demographicNo, false);
            OpenPatient before = openPatients.asMap().put(hubTopic, opening);
            CmsEventResult result = patientEvent(scope, CmsEvents.PATIENT_OPEN, "cms-patient-open", hubTopic, patient,
                    demographicNo, attempts);
            if (result.outcome() == CmsEventResult.Outcome.ACKNOWLEDGED) {
                openPatients.asMap().replace(hubTopic, opening, opening.acknowledged());
            } else if (certainlyNotOpened(result)) {
                if (before == null) { // NOSONAR java:S2583 - put returns null when no patient was open
                    openPatients.asMap().remove(hubTopic, opening);
                } else {
                    openPatients.asMap().replace(hubTopic, opening, before);
                }
            }
            return result;
        }
    }

    /**
     * {@code Patient-open} for a module whose patient takes the place of any other on the topic:
     * a different patient still open there is closed first, whichever module opened it (the
     * viewlet guide's section 10.2). When that close gets no answer the new patient is not
     * opened, and the close's result is returned. When CMS refuses the close, or the user may not
     * send it, trying again would not help: the {@code Patient-open} goes ahead, and its own
     * acknowledgement decides.
     *
     * @param scope         CmsCallScope the request's calls
     * @param hubTopic      String the topic
     * @param patient       CmsPatientContext the patient to open
     * @param demographicNo int the patient's number, for the gateway's privilege check and the log
     * @return CmsEventResult how the {@code Patient-open} ended, or the {@code Patient-close} that stopped it
     */
    public CmsEventResult switchPatient(CmsCallScope scope, String hubTopic, CmsPatientContext patient,
                                        int demographicNo) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        Objects.requireNonNull(patient, "patient");
        synchronized (patientTopicLock(hubTopic)) {
            OpenPatient open = openPatients.getIfPresent(hubTopic);
            if (open != null && !open.isFor(patient)) {
                CmsEventResult closed = close(scope, hubTopic, open, CmsAttempts.BEFORE_SEARCH);
                if (stopsNextOpen(closed)) {
                    return closed;
                }
            }
            return patientOpen(scope, hubTopic, patient, demographicNo, CmsAttempts.STANDARD);
        }
    }

    /**
     * Closes the patient another module left open on the topic, for a module that keeps its own
     * record of the patients it opened and closes those itself.
     *
     * @param scope    CmsCallScope the request's calls; its clinical object tells the modules apart
     * @param hubTopic String the topic
     * @return CmsEventResult {@code NOT_NEEDED} when no other module's patient stands in the way of
     *         a {@code Patient-open}, else how the {@code Patient-close} ended
     */
    public CmsEventResult closePatientOfAnotherModule(CmsCallScope scope, String hubTopic) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        synchronized (patientTopicLock(hubTopic)) {
            OpenPatient open = openPatients.getIfPresent(hubTopic);
            if (open == null || open.clinicalObject().equals(scope.clinicalObject())) {
                return CmsEventResult.notNeeded(CmsEvents.PATIENT_CLOSE, hubTopic);
            }
            CmsEventResult closed = close(scope, hubTopic, open, CmsAttempts.BEFORE_SEARCH);
            return stopsNextOpen(closed) ? closed : CmsEventResult.notNeeded(CmsEvents.PATIENT_CLOSE, hubTopic);
        }
    }

    /**
     * Closes whichever patient the topic may still hold, for a sequence that stopped after its
     * {@code Patient-open} was sent.
     *
     * @param scope    CmsCallScope the request's calls
     * @param hubTopic String the topic
     * @param attempts CmsAttempts how often it may be sent
     * @return CmsEventResult how the {@code Patient-close} ended, or {@code NOT_NEEDED} when no patient is open
     */
    public CmsEventResult closeOpenPatient(CmsCallScope scope, String hubTopic, CmsAttempts attempts) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        synchronized (patientTopicLock(hubTopic)) {
            OpenPatient open = openPatients.getIfPresent(hubTopic);
            return open == null ? CmsEventResult.notNeeded(CmsEvents.PATIENT_CLOSE, hubTopic)
                    : close(scope, hubTopic, open, attempts);
        }
    }

    private Object patientTopicLock(String hubTopic) {
        return patientTopicLocks.get(hubTopic, topic -> new Object());
    }

    private CmsEventResult close(CmsCallScope scope, String hubTopic, OpenPatient open, CmsAttempts attempts) {
        return patientClose(scope, hubTopic, open.patient(), open.demographicNo(), attempts);
    }

    /** Whether a failed {@code Patient-close} leaves it unknown whom the topic holds, so that nothing may follow. */
    private static boolean stopsNextOpen(CmsEventResult closed) {
        return !closed.isAcknowledged() && closed.outcome() != CmsEventResult.Outcome.REFUSED
                && closed.outcome() != CmsEventResult.Outcome.REFUSED_LOCALLY;
    }

    /**
     * Whether a {@code Patient-open} cannot have taken effect: nothing was sent, or the only
     * attempt was refused. A refusal after an unanswered attempt proves nothing, because CMS may
     * have acted on the first.
     */
    private static boolean certainlyNotOpened(CmsEventResult open) {
        return !open.wasSent() || (open.attempts() == 1 && (open.outcome() == CmsEventResult.Outcome.REFUSED
                || open.outcome() == CmsEventResult.Outcome.UNAUTHORIZED));
    }

    /**
     * {@code OH.consentTargetChange}.
     *
     * @param scope          CmsCallScope the request's calls
     * @param hubTopic       String the topic
     * @param consentTargets String the comma-separated consent targets
     * @param demographicNo  int the patient whose consent is concerned, for the gateway and the log
     * @return CmsEventResult how it ended
     */
    public CmsEventResult consentTargetChange(CmsCallScope scope, String hubTopic, String consentTargets,
                                              int demographicNo) {
        if (consentTargets == null || consentTargets.isBlank()) {
            return missing(scope, CmsEvents.CONSENT_TARGET_CHANGE, hubTopic, demographicNo,
                    List.of(CmsEvents.PARAMETER_CONSENT_TARGET));
        }
        return send(scope, new Outgoing(CmsEvents.CONSENT_TARGET_CHANGE, "cms-consent-target-change",
                scope.endpoint().eventPath(), hubTopic, demographicNo,
                (id, at) -> composer.consentTargetChange(id, at, hubTopic, consentTargets), false),
                CmsAttempts.STANDARD);
    }

    /**
     * {@code Patient-close}, carrying the same patient as the open (CM06.03). Nothing is sent when
     * CMS has acknowledged another patient on the topic since: the close is then no longer needed.
     *
     * @param scope         CmsCallScope the request's calls
     * @param hubTopic      String the topic the patient was opened on
     * @param patient       CmsPatientContext the patient
     * @param demographicNo int the patient's number, for the gateway's privilege check and the log
     * @param attempts      CmsAttempts how often it may be sent
     * @return CmsEventResult how it ended
     */
    public CmsEventResult patientClose(CmsCallScope scope, String hubTopic, CmsPatientContext patient,
                                       int demographicNo, CmsAttempts attempts) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        Objects.requireNonNull(patient, "patient");
        synchronized (patientTopicLock(hubTopic)) {
            OpenPatient open = openPatients.getIfPresent(hubTopic);
            boolean recorded = open != null && open.isFor(patient);
            if (open != null && open.confirmed() && !recorded) {
                return CmsEventResult.notNeeded(CmsEvents.PATIENT_CLOSE, hubTopic);
            }
            CmsEventResult result = patientEvent(scope, CmsEvents.PATIENT_CLOSE, "cms-patient-close", hubTopic, patient,
                    demographicNo, attempts);
            if (recorded && (result.outcome() == CmsEventResult.Outcome.ACKNOWLEDGED
                    || result.outcome() == CmsEventResult.Outcome.REFUSED)) {
                openPatients.asMap().remove(hubTopic, open);
            }
            return result;
        }
    }

    private CmsEventResult patientEvent(CmsCallScope scope, String event, String operation, String hubTopic,
                                        CmsPatientContext patient, int demographicNo, CmsAttempts attempts) {
        Objects.requireNonNull(patient, "patient");
        if (!patient.missingItems().isEmpty()) {
            return missing(scope, event, hubTopic, demographicNo,
                    patient.missingItems().stream().map(Enum::name).toList());
        }
        return send(scope, new Outgoing(event, operation, scope.endpoint().eventPath(), hubTopic, demographicNo,
                (id, at) -> composer.patient(id, at, hubTopic, event, patient), false), attempts);
    }

    /**
     * Sends one event, repeating it while no acknowledgement arrives and the attempts and time
     * allow, and logs every attempt.
     */
    CmsEventResult send(CmsCallScope scope, Outgoing outgoing, CmsAttempts attempts) {
        if (outgoing.body() != null && (outgoing.hubTopic() == null || outgoing.hubTopic().isBlank())) {
            throw new IllegalArgumentException(outgoing.event() + " needs a topic");
        }
        String eventId = null;
        String body = null;
        CmsEventResult last = null;
        int sent = 0;
        for (int attemptNo = 1; attemptNo <= attempts.maxAttempts(); attemptNo++) {
            Instant now = clock.instant();
            if (!scope.mayStartCall(now, attempts.reserveFor(attemptNo))) {
                if (last != null) {
                    // The attempt that was sent stands; the budget leaves no room to repeat it.
                    break;
                }
                CmsEventResult outOfTime = CmsEventResult.notSent(outgoing.event(),
                        CmsEventResult.Outcome.OUT_OF_TIME, outgoing.hubTopic());
                log(scope, outgoing, attemptNo, new Attempt(outOfTime, false, null, null), null);
                return outOfTime;
            }
            String requestId = UUID.randomUUID().toString();
            if (eventId == null) {
                eventId = requestId;
                body = outgoing.body() == null ? null : outgoing.body().make(eventId, now);
            }
            OneAccessGatewayRequest request;
            try {
                request = request(scope, outgoing, body, requestId);
            } catch (IllegalArgumentException refused) {
                // The request type refused the address before anything was sent.
                Attempt notSetUp = new Attempt(CmsEventResult.notSent(outgoing.event(),
                        CmsEventResult.Outcome.NOT_SET_UP, outgoing.hubTopic()), false, "GATEWAY_REQUEST_INVALID",
                        null);
                log(scope, outgoing, attemptNo, notSetUp, requestId);
                return notSetUp.result().withAttempts(sent, sent > 0 ? eventId : null);
            }
            scope.recordCall();
            OneAccessGatewayResponse response = gatewayClient.execute(scope.request(), request);
            Attempt attempt = interpret(outgoing, response);
            if (attempt.sent()) {
                sent++;
            }
            log(scope, outgoing, attemptNo, attempt, requestId);
            last = attempt.result().withAttempts(sent, sent > 0 ? eventId : null);
            if (!repeatable(last.outcome())) {
                return last;
            }
        }
        return last;
    }

    private static boolean repeatable(CmsEventResult.Outcome outcome) {
        return outcome == CmsEventResult.Outcome.NO_ANSWER || outcome == CmsEventResult.Outcome.SERVICE_ERROR;
    }

    private static OneAccessGatewayRequest request(CmsCallScope scope, Outgoing outgoing, String body,
                                                   String requestId) {
        OneAccessGatewayRequest.Builder builder = OneAccessGatewayRequest.builder()
                .httpMethod("POST")
                .serviceCode(SERVICE_CODE)
                .operationName(outgoing.operation())
                .endpointPath(outgoing.path())
                .acceptHeader(JSON)
                .requiredClinicalPrivilege(scope.clinicalObject(), scope.clinicalRights())
                .demographicNo(outgoing.demographicNo())
                .targetOrigin(scope.endpoint().origin())
                .requireGrantId(scope.context().grantId())
                .idempotencyRequestId(requestId)
                .retainErrorBody(true);
        if (body != null) {
            builder.contentType(JSON).bodyUtf8(body);
        }
        return builder.build();
    }

    /**
     * Reads one attempt's answer. The HTTP status is read before the category, because the
     * client files statuses it has no category for with transport failures.
     */
    Attempt interpret(Outgoing outgoing, OneAccessGatewayResponse response) {
        String event = outgoing.event();
        String topic = outgoing.hubTopic();
        String reason = response.getPreflightReasonCode();
        return switch (response.getOutcomeCategory()) {
            case SUCCESS -> success(outgoing, response);
            case TIMEOUT -> answer(event, CmsEventResult.Outcome.NO_ANSWER, topic, CmsReply.EMPTY, response, "TIMEOUT");
            case CONCURRENCY_LIMITED -> notSent(event, CmsEventResult.Outcome.BUSY, topic, reason);
            case PREFLIGHT_DENIED -> notSent(event, refusal(reason, response.isReauthRequired()), topic, reason);
            case UNAUTHORIZED_REAUTH_REQUIRED ->
                    answer(event, CmsEventResult.Outcome.UNAUTHORIZED, topic, parseError(response), response, null);
            case TRANSPORT_ERROR -> {
                if (OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE.equals(reason)) {
                    yield answer(event, CmsEventResult.Outcome.UNEXPECTED_REPLY, topic, CmsReply.EMPTY, response,
                            reason);
                }
                if (response.getHttpStatus() != null && !AUDIT_COMPLETION_FAILED.equals(reason)) {
                    yield httpError(outgoing, response);
                }
                // A connection or read failure, or a call whose result the client withheld because
                // it could not complete its own audit row: either way, no acknowledgement.
                yield answer(event, CmsEventResult.Outcome.NO_ANSWER, topic, CmsReply.EMPTY, response,
                        reason != null ? reason : "TRANSPORT_ERROR");
            }
            default -> httpError(outgoing, response);
        };
    }

    private Attempt success(Outgoing outgoing, OneAccessGatewayResponse response) {
        CmsReply reply = responseParser.parse(response.getBodyUtf8());
        if (reply.saysFailed()) {
            return answer(outgoing.event(), CmsEventResult.Outcome.REFUSED, outgoing.hubTopic(), reply, response,
                    "SUCCESS_STATUS_WITH_ERROR");
        }
        if (!outgoing.expectsTopic()) {
            return answer(outgoing.event(), CmsEventResult.Outcome.ACKNOWLEDGED, outgoing.hubTopic(), reply,
                    response, null);
        }
        String topic = reply.hubTopic() == null ? null : reply.hubTopic().trim();
        if (topic == null || !HUB_TOPIC.matcher(topic).matches()) {
            return answer(outgoing.event(), CmsEventResult.Outcome.UNEXPECTED_REPLY, null, reply, response,
                    "NO_USABLE_TOPIC");
        }
        return answer(outgoing.event(), CmsEventResult.Outcome.ACKNOWLEDGED, topic, reply, response, null);
    }

    private Attempt httpError(Outgoing outgoing, OneAccessGatewayResponse response) {
        Integer status = response.getHttpStatus();
        CmsReply reply = parseError(response);
        if (status != null && status >= 500) {
            CmsEventResult.Outcome outcome = reply.isServiceError()
                    ? CmsEventResult.Outcome.SERVICE_ERROR : CmsEventResult.Outcome.NO_ANSWER;
            return answer(outgoing.event(), outcome, outgoing.hubTopic(), reply, response, "HTTP_5XX");
        }
        if (status != null && status >= 400) {
            return answer(outgoing.event(), CmsEventResult.Outcome.REFUSED, outgoing.hubTopic(), reply, response,
                    null);
        }
        return answer(outgoing.event(), CmsEventResult.Outcome.UNEXPECTED_REPLY, outgoing.hubTopic(), reply,
                response, "UNEXPECTED_STATUS");
    }

    private CmsReply parseError(OneAccessGatewayResponse response) {
        return responseParser.parse(response.getErrorBodyUtf8());
    }

    private static Attempt answer(String event, CmsEventResult.Outcome outcome, String topic, CmsReply reply,
                                  OneAccessGatewayResponse response, String detail) {
        CmsEventResult result = new CmsEventResult(event, outcome, response.getHttpStatus(), reply.code(),
                reply.reason(), reply.errorCodes(), topic, 0, null, response.getSupportRef(), List.of());
        return new Attempt(result, true, detail, response);
    }

    private static Attempt notSent(String event, CmsEventResult.Outcome outcome, String topic, String reason) {
        return new Attempt(CmsEventResult.notSent(event, outcome, topic), false, reason, null);
    }

    private static CmsEventResult.Outcome refusal(String reason, boolean reauthRequired) {
        if (OneAccessGatewayClient.REASON_AUTHORITY_SELECTION_PENDING.equals(reason)) {
            return CmsEventResult.Outcome.AUTHORITY_PENDING;
        }
        if (reason != null && GRANT_CHANGED.contains(reason)) {
            return CmsEventResult.Outcome.CONNECTION_CHANGED;
        }
        if (reauthRequired) {
            return CmsEventResult.Outcome.CONNECT_REQUIRED;
        }
        if (reason != null && NOT_SET_UP.contains(reason)) {
            return CmsEventResult.Outcome.NOT_SET_UP;
        }
        return CmsEventResult.Outcome.REFUSED_LOCALLY;
    }

    private CmsEventResult missing(CmsCallScope scope, String event, String hubTopic, Integer demographicNo,
                                   List<String> items) {
        CmsEventResult result = CmsEventResult.missingData(event, hubTopic, items);
        Outgoing outgoing = new Outgoing(event, event, scope.endpoint().eventPath(), hubTopic, demographicNo, null,
                false);
        log(scope, outgoing, 1, new Attempt(result, false, String.join(", ", items), null), null);
        return result;
    }

    /** Writes one row of the context log; a failure to write it is reported and does not stop the event. */
    private void log(CmsCallScope scope, Outgoing outgoing, int attemptNo, Attempt attempt, String requestId) {
        CmsEventResult result = attempt.result();
        OneAccessGatewayResponse response = attempt.response();
        String status = attempt.sent() ? result.outcome().name() : CmsLogRecord.NOT_SENT;
        String emrMessage = attempt.detail() == null
                ? result.outcome().name() : result.outcome().name() + ": " + attempt.detail();
        try {
            logPersister.record(new CmsLogRecord(
                    scope.providerNo(),
                    outgoing.event(),
                    attemptNo,
                    result.hubTopic() != null ? result.hubTopic() : outgoing.hubTopic(),
                    status,
                    result.httpStatus(),
                    result.errorCodes(),
                    result.reason(),
                    emrMessage,
                    response != null ? response.getXRequestIdSent() : requestId,
                    response != null ? response.getXCorrelationId() : null,
                    response != null ? response.getXLobTxId() : null,
                    scope.gatewayClientId(),
                    outgoing.demographicNo(),
                    response != null ? response.getSupportRef() : null));
        } catch (RuntimeException notLogged) {
            // The gateway's own transaction log holds every call that was sent.
            LOG.error("The CMS context log row for {} attempt {} could not be written: {}", outgoing.event(),
                    attemptNo, notLogged.getClass().getSimpleName());
        }
    }

    /** Records what was acknowledged on a topic; a failure only means the step is sent again next time. */
    private static void remember(Runnable write) {
        try {
            write.run();
        } catch (RuntimeException notRecorded) {
            LOG.warn("An acknowledged CMS step could not be recorded and will be sent again next time: {}",
                    notRecorded.getClass().getSimpleName());
        }
    }
}
