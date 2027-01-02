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

import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.cms.support.CmsEvents;
import io.github.carlos_emr.carlos.integration.cms.support.CmsResourceIds;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentContextCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentDecisionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentSessionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletAttemptCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletOutcomeCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConnection;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTimeBudget;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.StaleStateException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Runs the consent override of plan section 6: the decision at the prompt, the context sequence
 * that precedes the PCOI viewlet, the viewlet's attempts and outcome, and the search that follows.
 *
 * <p>The service is deliberately not transactional. Each row is written and committed in a
 * transaction of its own before the next gateway call starts ({@link DhdrConsentOverridePersister}),
 * so a decision is recorded even when every later step fails, and no row lock is held while a
 * call is in flight.</p>
 *
 * <p>Every request that names a decision first requires it to be this user's and this patient's;
 * otherwise the answer is {@link DhdrConsentStep#notFound()} and nothing more is read, written or
 * sent. Only after that are the rules for a finished decision, another ONE ID grant and a
 * superseded session applied.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrConsentOverrideService {

    /** How long a blocked search can be answered with Continue: the time its result is kept. */
    static final Duration SEARCH_KEPT = DhdrResultCacheService.TIME_TO_LIVE;

    /** After this, Ontario Health has cleared a context left open (developer guide, section 13.1). */
    static final Duration LAPSE_AFTER = Duration.ofHours(8);

    /**
     * How many times a step is read again and retried when another request changed one of its
     * rows first without finishing it, such as the viewlet's load report landing while the step
     * closes. A change that finished the row is answered as finished, never retried.
     */
    static final int RACE_RETRIES = 2;

    private static final Logger LOGGER = LogManager.getLogger(DhdrConsentOverrideService.class);

    /** The kind of resource id the consent session's Patient resource is given. */
    static final String PATIENT_RESOURCE = "patient";

    /** {@link DhdrConsentStep.Status#NOT_STARTED}: DHDR is not fully set up. */
    public static final String DETAIL_NOT_SET_UP = "NOT_SET_UP";
    /** {@link DhdrConsentStep.Status#NOT_STARTED}: the patient's chart lacks items the context needs. */
    public static final String DETAIL_PATIENT_DATA_MISSING = "PATIENT_DATA_MISSING";
    /** {@link DhdrConsentStep.Status#NOT_STARTED}: the user's or organisation's details are incomplete. */
    public static final String DETAIL_USER_DATA_MISSING = "USER_DATA_MISSING";
    /** {@link DhdrConsentStep.Status#NOT_STARTED}: the toolbar gives no usable Context Management address. */
    public static final String DETAIL_CMS_NOT_SET_UP = "CMS_NOT_SET_UP";
    /** {@link DhdrConsentStep.Status#NOT_STARTED}: the toolbar gives no usable viewlet launch. */
    public static final String DETAIL_VIEWLET_NOT_SET_UP = "VIEWLET_NOT_SET_UP";
    /** {@link DhdrConsentStep.Status#NOT_STARTED}: no consent target has been entered. */
    public static final String DETAIL_CONSENT_TARGETS_MISSING = "CONSENT_TARGETS_MISSING";
    /** {@link DhdrConsentStep.Status#NOT_STARTED}: the ONE ID connection has too little time left. */
    public static final String DETAIL_CONNECTION_ENDING = "CONNECTION_ENDING";

    private static final String CLINICAL_OBJECT = "_rx";
    private static final String CLINICAL_RIGHTS = "r";

    private final DhdrConsentOverrideLoader loader;
    private final DhdrConsentOverridePersister persister;
    private final DhdrViewletAttemptPersister attemptPersister;
    private final DhdrGatewayService gatewayService;
    private final DhdrPatientIdentityLoader identityLoader;
    private final CmsUserContextLoader userContextLoader;
    private final CmsEndpointResolver cmsEndpointResolver;
    private final ContextManagementService contextManagement;
    private final PcoiViewletLaunchResolver launchResolver;
    private final PcoiViewletMessageParser messageParser;
    private final DhdrSearchService searchService;
    private final DhdrSessionLimitResolver limitResolver;
    private final Clock clock;

    /**
     * @param loader              DhdrConsentOverrideLoader reads decisions and searches
     * @param persister           DhdrConsentOverridePersister writes decisions
     * @param attemptPersister    DhdrViewletAttemptPersister writes viewlet attempts
     * @param gatewayService      DhdrGatewayService reads the session's ONE ID connection
     * @param identityLoader      DhdrPatientIdentityLoader reads the patient's identity
     * @param userContextLoader   CmsUserContextLoader reads who the user is, for CMS
     * @param cmsEndpointResolver CmsEndpointResolver finds Context Management
     * @param contextManagement   ContextManagementService sends the context events
     * @param launchResolver      PcoiViewletLaunchResolver builds the viewlet's address
     * @param messageParser       PcoiViewletMessageParser applies the table of section 6.3
     * @param searchService       DhdrSearchService runs the search that follows
     * @param limitResolver       DhdrSessionLimitResolver reads when the CARLOS session ends
     * @param clock               Clock the ONE ID clock
     */
    @Autowired
    public DhdrConsentOverrideService(
            DhdrConsentOverrideLoader loader,
            DhdrConsentOverridePersister persister,
            DhdrViewletAttemptPersister attemptPersister,
            DhdrGatewayService gatewayService,
            DhdrPatientIdentityLoader identityLoader,
            CmsUserContextLoader userContextLoader,
            CmsEndpointResolver cmsEndpointResolver,
            ContextManagementService contextManagement,
            PcoiViewletLaunchResolver launchResolver,
            PcoiViewletMessageParser messageParser,
            DhdrSearchService searchService,
            DhdrSessionLimitResolver limitResolver,
            @Qualifier("oneIdClock") Clock clock) {
        this.loader = Objects.requireNonNull(loader, "loader");
        this.persister = Objects.requireNonNull(persister, "persister");
        this.attemptPersister = Objects.requireNonNull(attemptPersister, "attemptPersister");
        this.gatewayService = Objects.requireNonNull(gatewayService, "gatewayService");
        this.identityLoader = Objects.requireNonNull(identityLoader, "identityLoader");
        this.userContextLoader = Objects.requireNonNull(userContextLoader, "userContextLoader");
        this.cmsEndpointResolver = Objects.requireNonNull(cmsEndpointResolver, "cmsEndpointResolver");
        this.contextManagement = Objects.requireNonNull(contextManagement, "contextManagement");
        this.launchResolver = Objects.requireNonNull(launchResolver, "launchResolver");
        this.messageParser = Objects.requireNonNull(messageParser, "messageParser");
        this.searchService = Objects.requireNonNull(searchService, "searchService");
        this.limitResolver = Objects.requireNonNull(limitResolver, "limitResolver");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    // ------------------------------------------------------------------ the decision

    /**
     * Records the decision at the prompt, then, for Continue, starts the consent step.
     *
     * @param request      HttpServletRequest the user's request
     * @param providerNo   String the signed-in user
     * @param locale       Locale the user's language, for CMS
     * @param availability DhdrAvailability DHDR's state as the controller read it; DHDR is enabled
     * @param command      DhdrConsentDecisionCommand the decision, already checked
     * @return DhdrConsentStep what the page shows next
     */
    public DhdrConsentStep decide(HttpServletRequest request, String providerNo, Locale locale,
            DhdrAvailability availability, DhdrConsentDecisionCommand command) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(command, "command");
        Instant now = clock.instant();
        Optional<DhdrTransactionLog> search = loader.findBlockedSearch(command.searchTransactionId(), providerNo,
                command.demographicNo());
        if (search.isEmpty()) {
            return DhdrConsentStep.notFound();
        }
        Optional<DhdrConsentOverride> existing = loader.findBySearch(command.searchTransactionId());
        if (existing.isPresent()) {
            return answerAgain(request, providerNo, locale, availability, existing.get(), command);
        }
        if (command.decision() == DhdrConsentCodes.Decision.CONTINUE && isTooOld(search.get(), now)) {
            // The prompt stayed open past the time the search is kept: nothing is recorded.
            return DhdrConsentStep.of(DhdrConsentStep.Status.SEARCH_TOO_OLD, null).withDecision(command.decision());
        }
        DhdrConsentOverride row;
        try {
            row = persister.recordDecision(command, providerNo, search.get(), now);
        } catch (RuntimeException secondDecision) {
            // The database refuses a second decision for one search: answer with the first.
            Optional<DhdrConsentOverride> winner = loader.findBySearch(command.searchTransactionId());
            if (winner.isEmpty()) {
                throw secondDecision;
            }
            return answerAgain(request, providerNo, locale, availability, winner.get(), command);
        }
        if (command.decision() != DhdrConsentCodes.Decision.CONTINUE) {
            return recorded(row);
        }
        return proceed(request, providerNo, locale, availability, row, null, RACE_RETRIES);
    }

    /**
     * The answer to a decision posted for a search that already has one: a double click or a
     * re-sent request finds the first decision and continues it.
     */
    private DhdrConsentStep answerAgain(HttpServletRequest request, String providerNo, Locale locale,
            DhdrAvailability availability, DhdrConsentOverride row, DhdrConsentDecisionCommand command) {
        if (!isOwned(row, providerNo, command.demographicNo())) {
            return DhdrConsentStep.notFound();
        }
        DhdrConsentCodes.Decision first = decisionOf(row);
        if (first != command.decision()) {
            return DhdrConsentStep.of(DhdrConsentStep.Status.CONFLICT, row.getId()).withDecision(first)
                    .withFinalOutcome(outcomeOf(row));
        }
        if (first != DhdrConsentCodes.Decision.CONTINUE) {
            return recorded(row);
        }
        return proceed(request, providerNo, locale, availability, row, null, RACE_RETRIES);
    }

    // ------------------------------------------------------------------ the consent step

    /**
     * Starts or retries the context sequence of a Continue, optionally taking over the user's
     * other open session.
     *
     * @param request      HttpServletRequest the user's request
     * @param providerNo   String the signed-in user
     * @param locale       Locale the user's language, for CMS
     * @param availability DhdrAvailability DHDR's state as the controller read it; DHDR is enabled
     * @param command      DhdrConsentContextCommand the decision, and the other session it takes over, if any
     * @return DhdrConsentStep what the page shows next
     */
    public DhdrConsentStep continueContext(HttpServletRequest request, String providerNo, Locale locale,
            DhdrAvailability availability, DhdrConsentContextCommand command) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(command, "command");
        Optional<DhdrConsentOverride> row = loader.findOwned(command.overrideId(), providerNo,
                command.demographicNo());
        if (row.isEmpty()) {
            return DhdrConsentStep.notFound();
        }
        return proceed(request, providerNo, locale, availability, row.get(), command.takeOverId(), RACE_RETRIES);
    }

    /**
     * @param takeOverId Long the other session the user chose to take over, as the page was shown
     *                   it, or {@code null}: only that session is ever closed by this request
     */
    private DhdrConsentStep proceed(HttpServletRequest request, String providerNo, Locale locale,
            DhdrAvailability availability, DhdrConsentOverride start, Long takeOverId, int raceRetries) {
        Instant now = clock.instant();
        DhdrConsentOverride row = start;
        if (row.getFinalOutcome() != null || decisionOf(row) != DhdrConsentCodes.Decision.CONTINUE) {
            return finished(row);
        }
        if (isLapsed(row, now)) {
            return close(row, DhdrConsentCodes.FinalOutcome.LAPSED, DhdrConsentCodes.CloseStatus.NOT_SENT, providerNo,
                    now).map(this::finished).orElseGet(() -> afterLostRace(start, providerNo));
        }
        if (!availability.isAvailable()) {
            List<String> missing = availability.missing().stream().map(Enum::name).toList();
            return notStarted(row, DETAIL_NOT_SET_UP, missing, providerNo, now);
        }

        // 1. The ONE ID connection, read once: every call of this step goes out under it.
        DhdrConnection connection = gatewayService.connect(request);
        if (!connection.isReady()) {
            DhdrConsentStep.Status status = connection.state() == DhdrConnection.State.AUTHORITY_PENDING
                    ? DhdrConsentStep.Status.AUTHORITY_PENDING : DhdrConsentStep.Status.CONNECT_REQUIRED;
            DhdrConsentCodes.FinalOutcome outcome = row.getGrantId() == null
                    ? DhdrConsentCodes.FinalOutcome.NOT_STARTED : DhdrConsentCodes.FinalOutcome.CONNECTION_CHANGED;
            return close(row, outcome, DhdrConsentOverridePersister.neededClose(row), providerNo, now)
                    .map(closed -> DhdrConsentStep.of(status, closed.getId()).withDecision(decisionOf(closed))
                            .withFinalOutcome(outcome))
                    .orElseGet(() -> afterLostRace(start, providerNo));
        }
        OneIdLaunchContext context = connection.context();
        if (row.getGrantId() != null && row.getGrantId() != context.grantId()) {
            return connectionChanged(row, providerNo, now);
        }
        DhdrSettings settings = availability.settings();
        if (row.getGrantId() == null && Duration.between(now, context.usableUntil()).getSeconds()
                < settings.minTokenSecondsForOverride()) {
            return notStarted(row, DETAIL_CONNECTION_ENDING, List.of(), providerNo, now);
        }

        // 2. Everything the context needs, before anything is sent (CM08.01).
        Optional<DhdrPatientIdentity> identity = identityLoader.load(row.getDemographicNo());
        List<String> patientMissing = identity.map(DhdrPatientIdentity::missingForConsentContext)
                .map(items -> items.stream().map(Enum::name).toList())
                .orElse(List.of(DhdrPatientIdentity.Item.HEALTH_CARD_NUMBER.name()));
        if (!patientMissing.isEmpty()) {
            return notStarted(row, DETAIL_PATIENT_DATA_MISSING, patientMissing, providerNo, now);
        }
        CmsEndpoint endpoint = cmsEndpointResolver.resolve(settings.cmsToolbarKey(), context.parameters());
        if (!endpoint.isUsable()) {
            return notStarted(row, DETAIL_CMS_NOT_SET_UP, List.of(endpoint.problem().name()), providerNo, now);
        }
        // From here a step that stops can still send the Patient-close of a session it opened (CM06.03).
        DhdrTimeBudget budget = DhdrTimeBudget.startingAt(now);
        CmsCallScope scope = callScope(request, connection, endpoint, budget, providerNo);
        Optional<PcoiViewletLaunch.Problem> launchProblem = launchResolver.problem(settings, context.parameters());
        if (launchProblem.isPresent()) {
            return notStarted(row, DETAIL_VIEWLET_NOT_SET_UP, List.of(launchProblem.get().name()), providerNo, now,
                    scope);
        }
        if (settings.consentTargets().isEmpty()) {
            return notStarted(row, DETAIL_CONSENT_TARGETS_MISSING, List.of(), providerNo, now, scope);
        }
        CmsUserContext user = userContextLoader.load(providerNo, context, locale);
        if (!user.missingItems().isEmpty()) {
            return notStarted(row, DETAIL_USER_DATA_MISSING,
                    user.missingItems().stream().map(Enum::name).toList(), providerNo, now, scope);
        }

        // 3. A step whose viewlet was already issued is given its address again; nothing is sent.
        if (isViewletIssued(row)) {
            return viewletReady(request, scope, row, settings, null, providerNo);
        }

        // 4. One consent session at a time (D13): a lapsed one is closed, another is offered for take-over.
        closeLapsed(providerNo, row.getId(), now);
        DhdrConsentCodes.CloseStatus supersededClose = null;
        Optional<DhdrConsentOverride> other = loader.findOpen(providerNo).filter(open -> !open.getId().equals(start.getId()));
        if (other.isPresent()) {
            if (!other.get().getId().equals(takeOverId)) {
                // Not a take-over, or one of a session that is no longer the one open: the user is
                // offered the session open now, and only a take-over naming it closes it. Of two
                // take-overs at once, the second thus never closes the session the first opened.
                return DhdrConsentStep.of(DhdrConsentStep.Status.OTHER_SESSION_OPEN, row.getId())
                        .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                        .withOtherSession(other.get().getId(), other.get().getPatientOpenedAt());
            }
            DhdrConsentOverride taken = other.get();
            // When this request will send the other session's close, the take-over says so in the
            // same write, so the superseded window does not send it a second time (section 6.2).
            Optional<DhdrPatientIdentity> takenIdentity = closableByTaker(scope, taken);
            boolean closeBeingSent = takenIdentity.isPresent();
            Optional<DhdrConsentOverride> superseded = unlessStale(() -> persister.supersede(taken.getId(),
                    taken.getVersion(), closeBeingSent, providerNo, now));
            if (superseded.isEmpty()) {
                // The other session changed first. When another take-over won, of two at once only
                // one proceeds (section 6.2): this one is answered 409 and sends nothing. Otherwise
                // its viewlet reported or it finished on its own; nothing was sent, so read both
                // again and decide afresh. This step is left open either way.
                boolean takenByAnother = loader.findUsers(taken.getId(), providerNo)
                        .map(again -> DhdrConsentCodes.FinalOutcome.SUPERSEDED.name().equals(again.getFinalOutcome()))
                        .orElse(false);
                if (takenByAnother) {
                    return conflict(start);
                }
                if (raceRetries > 0) {
                    return loader.findOwned(start.getId(), providerNo, start.getDemographicNo())
                            .map(fresh -> proceed(request, providerNo, locale, availability, fresh, takeOverId,
                                    raceRetries - 1))
                            .orElseGet(DhdrConsentStep::notFound);
                }
                return DhdrConsentStep.of(DhdrConsentStep.Status.OTHER_SESSION_OPEN, row.getId())
                        .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                        .withOtherSession(taken.getId(), taken.getPatientOpenedAt());
            }
            supersededClose = closeBeingSent
                    ? closeTakenOver(scope, superseded.get(), takenIdentity.get(), providerNo)
                    : DhdrConsentOverridePersister.neededClose(superseded.get());
        }

        // 5. The step is bound to the grant when it first begins.
        if (row.getGrantId() == null) {
            long version = row.getVersion();
            long rowId = row.getId();
            Optional<DhdrConsentOverride> bound = unlessStale(
                    () -> persister.beginContext(rowId, version, context.grantId(), providerNo, now));
            if (bound.isEmpty()) {
                return afterLostRace(start, providerNo).withSupersededClose(supersededClose);
            }
            row = bound.get();
        }
        return runSequence(request, scope, row, identity.get(), user, settings, supersededClose, providerNo);
    }

    /** {@code createHubTopic}, {@code OH.userLogin}, {@code Patient-open}, {@code OH.consentTargetChange}. */
    private DhdrConsentStep runSequence(HttpServletRequest request, CmsCallScope scope,
            DhdrConsentOverride bound, DhdrPatientIdentity identity, CmsUserContext user, DhdrSettings settings,
            DhdrConsentCodes.CloseStatus supersededClose, String providerNo) {
        DhdrConsentOverride row = bound;
        int demographicNo = row.getDemographicNo();

        CmsEventResult userContext = contextManagement.establishUserContext(scope, user);
        if (!userContext.isAcknowledged()) {
            return contextFailed(scope, row, identity, userContext, supersededClose, providerNo);
        }
        String topic = userContext.hubTopic();

        // This service closes the patients of its own sessions; one that eConsult or OLIS left on
        // the shared topic would otherwise stay there, or have this Patient-open refused.
        CmsEventResult othersClosed = contextManagement.closePatientOfAnotherModule(scope, topic);
        if (!othersClosed.isAcknowledged()) {
            return contextFailed(scope, row, identity, othersClosed, supersededClose, providerNo);
        }

        // The session is open from the write before the first Patient-open, acknowledged or not.
        Optional<DhdrConsentOverride> opened;
        try {
            long rowId = row.getId();
            long version = row.getVersion();
            Instant now = clock.instant();
            opened = unlessStale(() -> persister.openPatient(rowId, version, topic, providerNo, now));
        } catch (RuntimeException secondOpen) {
            // Another request opened a session for this user at the same moment.
            Optional<DhdrConsentOverride> other = loader.findOpen(providerNo)
                    .filter(open -> !open.getId().equals(bound.getId()));
            if (other.isEmpty()) {
                throw secondOpen;
            }
            return DhdrConsentStep.of(DhdrConsentStep.Status.OTHER_SESSION_OPEN, row.getId())
                    .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                    .withOtherSession(other.get().getId(), other.get().getPatientOpenedAt())
                    .withSupersededClose(supersededClose);
        }
        if (opened.isEmpty()) {
            // Another request changed the step first. While it runs, the step is its; one that
            // finished it (a report, a take-over) is answered as the ending of this sequence.
            Optional<DhdrConsentOverride> current = loader.findOwned(bound.getId(), providerNo, demographicNo);
            if (current.isPresent() && current.get().getFinalOutcome() == null) {
                return conflict(bound).withSupersededClose(supersededClose);
            }
            return endedDuringSequence(scope, identity, providerNo, current, supersededClose);
        }
        row = opened.get();

        CmsPatientContext patient = patientContext(row.getId(), identity);
        CmsEventResult open = contextManagement.patientOpen(scope, topic, patient, demographicNo, CmsAttempts.STANDARD);
        if (open.outcome() == CmsEventResult.Outcome.REFUSED) {
            Optional<CmsEventResult> again = openAfterEarlierClose(scope, row, topic, patient, providerNo);
            if (again.isPresent()) {
                open = again.get();
            }
            if (open.outcome() == CmsEventResult.Outcome.REFUSED) {
                return stillOpen(scope, row, identity, providerNo, supersededClose,
                        DhdrConsentStep.of(DhdrConsentStep.Status.PATIENT_OPEN_REFUSED, row.getId())
                                .withDecision(DhdrConsentCodes.Decision.CONTINUE).withFailedEvent(open)
                                .withSupersededClose(supersededClose));
            }
        }
        if (!open.isAcknowledged()) {
            return contextFailed(scope, row, identity, open, supersededClose, providerNo);
        }
        // The step may have ended while Patient-open was on its way: the consent targets are not
        // sent for a session that is over.
        Optional<DhdrConsentOverride> still = loader.findOwned(row.getId(), providerNo, demographicNo);
        if (still.isEmpty() || still.get().getFinalOutcome() != null) {
            return endedDuringSequence(scope, identity, providerNo, still, supersededClose);
        }

        CmsEventResult targets = contextManagement.consentTargetChange(scope, topic,
                String.join(",", settings.consentTargets()), demographicNo);
        if (!targets.isAcknowledged()) {
            return contextFailed(scope, row, identity, targets, supersededClose, providerNo);
        }

        // Every event was acknowledged (CM05.01): the viewlet may open.
        long rowId = row.getId();
        long version = row.getVersion();
        Instant now = clock.instant();
        Optional<DhdrConsentOverride> ready = unlessStale(
                () -> persister.markViewletReady(rowId, version, providerNo, now));
        if (ready.isEmpty()) {
            Optional<DhdrConsentOverride> current = loader.findOwned(rowId, providerNo, demographicNo);
            if (current.isPresent() && current.get().getFinalOutcome() == null) {
                return conflict(bound).withSupersededClose(supersededClose);
            }
            return endedDuringSequence(scope, identity, providerNo, current, supersededClose);
        }
        return viewletReady(request, scope, ready.get(), settings, supersededClose, providerNo);
    }

    /**
     * The answer when the step ended while its sequence ran. The page may have ended it (a new
     * search, the window leaving), and that report closed the session and sent its close. Or
     * another window took it over: a take-over from another browser runs under another grant and
     * cannot send this session's close, while this request holds the grant its patient was opened
     * under, so the close is sent here by the superseded window's own rule (section 6.2), within
     * this request's time budget and with the patient its {@code Patient-open} carried. When it
     * could not be sent (no room left in the budget, the gateway busy or refusing the call), the
     * answer says only that the step was taken over: the page reports that, and its report sends
     * the close under a budget of its own.
     *
     * @param scope    CmsCallScope this sequence's calls
     * @param identity DhdrPatientIdentity the patient this sequence opened
     * @param current  Optional&lt;DhdrConsentOverride&gt; the decision as read again, finished, or empty
     */
    private DhdrConsentStep endedDuringSequence(CmsCallScope scope, DhdrPatientIdentity identity, String providerNo,
            Optional<DhdrConsentOverride> current, DhdrConsentCodes.CloseStatus supersededClose) {
        if (current.isEmpty()) {
            return DhdrConsentStep.notFound().withSupersededClose(supersededClose);
        }
        DhdrConsentOverride row = current.get();
        if (DhdrConsentCodes.FinalOutcome.SUPERSEDED.name().equals(row.getFinalOutcome())) {
            return closeSuperseded(scope, row, identity, providerNo)
                    .orElseGet(() -> finished(row))
                    .withSupersededClose(supersededClose);
        }
        return finished(row).withSupersededClose(supersededClose);
    }

    /**
     * A write that lost a race to another request for the same step: the step is read again. One
     * the other request finished is answered as finished, so the page reports a take-over it
     * shows; one still running is a conflict, and this request sends nothing.
     */
    private DhdrConsentStep afterLostRace(DhdrConsentOverride row, String providerNo) {
        return loader.findOwned(row.getId(), providerNo, row.getDemographicNo())
                .map(current -> current.getFinalOutcome() != null ? finished(current) : conflict(current))
                .orElseGet(DhdrConsentStep::notFound);
    }

    /**
     * After a refused {@code Patient-open}: when the user's latest earlier session under this
     * grant has a close that was not sent or not acknowledged, that close is sent once more and
     * then the {@code Patient-open} once more, while the time budget covers both.
     *
     * @return Optional&lt;CmsEventResult&gt; the second {@code Patient-open}, or empty when none was sent
     */
    private Optional<CmsEventResult> openAfterEarlierClose(CmsCallScope scope, DhdrConsentOverride row, String topic,
            CmsPatientContext patient, String providerNo) {
        Optional<DhdrConsentOverride> earlier = loader.findLatestOpenedUnder(scope.context().grantId(), providerNo,
                        row.getId())
                .filter(candidate -> candidate.getFinalOutcome() != null && candidate.getHubTopic() != null
                        && (DhdrConsentCodes.CloseStatus.NOT_SENT.name().equals(candidate.getPatientCloseStatus())
                        || DhdrConsentCodes.CloseStatus.FAILED.name().equals(candidate.getPatientCloseStatus())));
        if (earlier.isEmpty()) {
            return Optional.empty();
        }
        Optional<DhdrPatientIdentity> earlierIdentity = identityLoader.load(earlier.get().getDemographicNo());
        if (earlierIdentity.isEmpty() || !earlierIdentity.get().missingForConsentContext().isEmpty()
                || !scope.mayStartCall(clock.instant(), 1)) {
            return Optional.empty();
        }
        DhdrConsentCodes.CloseStatus before = closeStatusOf(earlier.get());
        Optional<DhdrConsentOverride> claimed = claim(earlier.get(), providerNo);
        if (claimed.isEmpty()) {
            return Optional.empty();
        }
        CmsEventResult close = contextManagement.patientClose(scope, earlier.get().getHubTopic(),
                patientContext(earlier.get().getId(), earlierIdentity.get()), earlier.get().getDemographicNo(),
                CmsAttempts.once(1));
        if (close.attempts() == 0) {
            // The budget left no room for both calls: nothing was sent, and the claim is given back.
            release(claimed.get(), before, providerNo);
            return Optional.empty();
        }
        recordCloseStatus(earlier.get().getId(), closeStatusOf(close), providerNo);
        return Optional.of(contextManagement.patientOpen(scope, topic, patient, row.getDemographicNo(),
                CmsAttempts.once(0)));
    }

    /**
     * Whether this request can send the other session's {@code Patient-close} after taking it
     * over: its patient was opened under the grant this step runs under, on a known topic, and the
     * chart still holds what the close must carry. Under any other grant it cannot be sent.
     *
     * @return Optional&lt;DhdrPatientIdentity&gt; the other patient's identity when it can, else empty
     */
    private Optional<DhdrPatientIdentity> closableByTaker(CmsCallScope scope, DhdrConsentOverride other) {
        if (DhdrConsentOverridePersister.neededClose(other) != DhdrConsentCodes.CloseStatus.NOT_SENT
                || other.getGrantId() == null || other.getGrantId() != scope.context().grantId()
                || other.getHubTopic() == null) {
            return Optional.empty();
        }
        return identityLoader.load(other.getDemographicNo())
                .filter(identity -> identity.missingForConsentContext().isEmpty());
    }

    /**
     * After a take-over that recorded its close as being sent: the other session's
     * {@code Patient-close} is tried once, with no repeat, and what became of it replaces what the
     * take-over recorded, a close that could not be sent included.
     */
    private DhdrConsentCodes.CloseStatus closeTakenOver(CmsCallScope scope, DhdrConsentOverride superseded,
            DhdrPatientIdentity identity, String providerNo) {
        CmsEventResult close = contextManagement.patientClose(scope, superseded.getHubTopic(),
                patientContext(superseded.getId(), identity), superseded.getDemographicNo(), CmsAttempts.once(0));
        DhdrConsentCodes.CloseStatus result = closeStatusOf(close);
        recordCloseStatus(superseded.getId(), result, providerNo);
        return result;
    }

    /**
     * Records what became of a {@code Patient-close} this request sent. This is bookkeeping: the
     * close has already gone, so a failure here (a lost race with a request re-sending the same
     * close, or the database) is logged by its class name and does not change the answer, which
     * still says what became of the close.
     */
    private void recordCloseStatus(long overrideId, DhdrConsentCodes.CloseStatus status, String providerNo) {
        try {
            persister.recordCloseStatus(overrideId, status, providerNo, clock.instant());
        } catch (RuntimeException notRecorded) {
            LOGGER.warn("A Patient-close result was not recorded: {}", notRecorded.getClass().getName());
        }
    }

    /**
     * Gives back a claim whose close was not sent, so the close is recorded as it was. This is
     * bookkeeping too: a claim that stays is a close recorded as sent and not acknowledged, which
     * the refused-open path may still send again; a failure is logged by its class name.
     */
    private void release(DhdrConsentOverride claimed, DhdrConsentCodes.CloseStatus before, String providerNo) {
        long rowId = claimed.getId();
        long version = claimed.getVersion();
        Instant now = clock.instant();
        try {
            unlessStale(() -> persister.releaseClose(rowId, version, before, providerNo, now));
        } catch (RuntimeException notReleased) {
            LOGGER.warn("A claimed Patient-close that was not sent was not given back: {}",
                    notReleased.getClass().getName());
        }
    }

    /** A session left open for more than eight hours is recorded as lapsed, its close not sent. */
    private void closeLapsed(String providerNo, Long currentId, Instant now) {
        loader.findOpen(providerNo)
                .filter(open -> !open.getId().equals(currentId) && isLapsed(open, now))
                .ifPresent(open -> close(open, DhdrConsentCodes.FinalOutcome.LAPSED,
                        DhdrConsentCodes.CloseStatus.NOT_SENT, providerNo, now));
    }

    private DhdrConsentStep contextFailed(CmsCallScope scope, DhdrConsentOverride row, DhdrPatientIdentity identity,
            CmsEventResult failed, DhdrConsentCodes.CloseStatus supersededClose, String providerNo) {
        Instant now = clock.instant();
        if (failed.outcome() == CmsEventResult.Outcome.CONNECTION_CHANGED) {
            return connectionChanged(row, providerNo, now).withFailedEvent(failed)
                    .withSupersededClose(supersededClose);
        }
        if (failed.outcome() == CmsEventResult.Outcome.MISSING_DATA) {
            // Checked before anything was sent, so this is a chart or profile changed meanwhile.
            String detail = CmsEvents.PATIENT_OPEN.equals(failed.event()) || CmsEvents.PATIENT_CLOSE.equals(failed.event())
                    ? DETAIL_PATIENT_DATA_MISSING
                    : CmsEvents.CONSENT_TARGET_CHANGE.equals(failed.event())
                    ? DETAIL_CONSENT_TARGETS_MISSING : DETAIL_USER_DATA_MISSING;
            // Only a consentTargetChange follows an acknowledged Patient-open: a Patient-open that
            // found data missing was never sent, so nothing was opened that needs closing.
            CmsCallScope closeScope = CmsEvents.CONSENT_TARGET_CHANGE.equals(failed.event()) ? scope : null;
            return notStarted(row, detail, failed.missingItems(), providerNo, now, closeScope)
                    .withFailedEvent(failed).withSupersededClose(supersededClose);
        }
        // The decision stays open: the user may try again (CM05.01) or cancel.
        return stillOpen(scope, row, identity, providerNo, supersededClose,
                DhdrConsentStep.of(DhdrConsentStep.Status.CONTEXT_FAILED, row.getId())
                        .withDecision(DhdrConsentCodes.Decision.CONTINUE).withFailedEvent(failed)
                        .withSupersededClose(supersededClose));
    }

    /**
     * An event of the sequence that was not acknowledged leaves the step open, for Try again or
     * Cancel, unless another request ended it while the event was on its way (a report, a
     * take-over): the answer is then that ending, as when it is found between two events
     * (section 6.2), so a take-over's close is sent by the request that holds its grant.
     *
     * @param open DhdrConsentStep the answer for a step that is still open
     */
    private DhdrConsentStep stillOpen(CmsCallScope scope, DhdrConsentOverride row, DhdrPatientIdentity identity,
            String providerNo, DhdrConsentCodes.CloseStatus supersededClose, DhdrConsentStep open) {
        Optional<DhdrConsentOverride> current = loader.findOwned(row.getId(), providerNo, row.getDemographicNo());
        if (current.isPresent() && current.get().getFinalOutcome() == null) {
            return open;
        }
        return endedDuringSequence(scope, identity, providerNo, current, supersededClose);
    }

    private DhdrConsentStep viewletReady(HttpServletRequest request, CmsCallScope scope, DhdrConsentOverride row,
            DhdrSettings settings, DhdrConsentCodes.CloseStatus supersededClose, String providerNo) {
        OneIdLaunchContext context = scope.context();
        PcoiViewletLaunch launch = launchResolver.resolve(settings, context.parameters(), row.getHubTopic());
        if (!launch.isUsable()) {
            return notStarted(row, DETAIL_VIEWLET_NOT_SET_UP, List.of(launch.problem().name()), providerNo,
                    clock.instant(), scope).withSupersededClose(supersededClose);
        }
        return DhdrConsentStep.of(DhdrConsentStep.Status.VIEWLET_READY, row.getId())
                .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                .withLaunch(launch, context.usableUntil(), limitResolver.resolve(request))
                .withSupersededClose(supersededClose);
    }

    // ------------------------------------------------------------------ the viewlet

    /**
     * Records one attempt to load the viewlet.
     *
     * @param providerNo String the signed-in user
     * @param command    DhdrViewletAttemptCommand the attempt, already checked
     * @return DhdrConsentStep {@code ATTEMPT_RECORDED}, or why not
     */
    public DhdrConsentStep recordAttempt(String providerNo, DhdrViewletAttemptCommand command) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(command, "command");
        Optional<DhdrConsentOverride> found = loader.findOwned(command.overrideId(), providerNo,
                command.demographicNo());
        if (found.isEmpty()) {
            return DhdrConsentStep.notFound();
        }
        DhdrConsentOverride row = found.get();
        if (row.getFinalOutcome() != null) {
            recordLateAttempt(row, command, providerNo);
            return finished(row);
        }
        if (!isViewletIssued(row)) {
            // No launch address was issued for this decision: there is nothing to load.
            return conflict(row);
        }
        Instant now = clock.instant();
        try {
            attemptPersister.record(command, providerNo, now);
        } catch (RuntimeException sameAttempt) {
            if (!loader.attemptRecorded(command.overrideId(), command.attemptNo())) {
                throw sameAttempt;
            }
            if (command.status() == DhdrConsentCodes.AttemptStatus.BLOCKED) {
                // A loaded viewlet that then went to an origin the page does not allow: the block
                // is recorded on the attempt that loaded, with the origin, so it can be shown (section 6.4).
                attemptPersister.blockAfterLoad(command, providerNo, now);
            }
            // Otherwise the page reported this attempt twice; the first report stands.
        }
        if (command.status() == DhdrConsentCodes.AttemptStatus.LOADED
                && DhdrConsentCodes.State.VIEWLET_READY.name().equals(row.getState())) {
            long version = row.getVersion();
            unlessStale(() -> persister.markViewletOpen(command.overrideId(), version, providerNo, now));
        }
        return DhdrConsentStep.of(DhdrConsentStep.Status.ATTEMPT_RECORDED, row.getId())
                .withDecision(DhdrConsentCodes.Decision.CONTINUE);
    }

    /**
     * An attempt reported after its decision finished: the viewlet's ending can reach CARLOS
     * first (section 6.4). A block that followed a load is still written on the attempt that
     * loaded. The third load that failed or was blocked, whose record the page sends just before
     * the ending it brings, is still recorded on a decision that ended as not loaded, with any
     * blocked origin, which administrators read to set the frame policy. Nothing else is recorded
     * for a finished decision, and the answer is the same either way. This is bookkeeping: a
     * failure is logged by its class name.
     */
    private void recordLateAttempt(DhdrConsentOverride row, DhdrViewletAttemptCommand command, String providerNo) {
        Instant now = clock.instant();
        boolean failedLoad = command.status() == DhdrConsentCodes.AttemptStatus.FAILED
                || command.status() == DhdrConsentCodes.AttemptStatus.BLOCKED;
        try {
            if (failedLoad && DhdrConsentCodes.FinalOutcome.VIEWLET_NOT_LOADED.name().equals(row.getFinalOutcome())
                    && !loader.attemptRecorded(command.overrideId(), command.attemptNo())) {
                attemptPersister.record(command, providerNo, now);
            } else if (command.status() == DhdrConsentCodes.AttemptStatus.BLOCKED) {
                attemptPersister.blockAfterLoad(command, providerNo, now);
            }
        } catch (RuntimeException notRecorded) {
            LOGGER.warn("A viewlet attempt reported after its ending was not recorded: {}",
                    notRecorded.getClass().getName());
        }
    }

    /**
     * Records how the consent session ended, sends its {@code Patient-close} when its patient was
     * opened, and, after any outcome the viewlet returned, searches again (DHDR11.02).
     *
     * @param request      HttpServletRequest the user's request
     * @param providerNo   String the signed-in user
     * @param availability DhdrAvailability DHDR's state as the controller read it; DHDR is enabled
     * @param command      DhdrViewletOutcomeCommand the ending and the codes, already checked
     * @return DhdrConsentStep {@code OUTCOME_RECORDED} with the close and the search, or why not
     */
    public DhdrConsentStep recordOutcome(HttpServletRequest request, String providerNo, DhdrAvailability availability,
            DhdrViewletOutcomeCommand command) {
        return recordOutcome(request, providerNo, availability, command, RACE_RETRIES);
    }

    private DhdrConsentStep recordOutcome(HttpServletRequest request, String providerNo, DhdrAvailability availability,
            DhdrViewletOutcomeCommand command, int raceRetries) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(command, "command");
        Optional<DhdrConsentOverride> found = loader.findOwned(command.overrideId(), providerNo,
                command.demographicNo());
        if (found.isEmpty()) {
            return DhdrConsentStep.notFound();
        }
        DhdrConsentOverride row = found.get();
        Instant now = clock.instant();
        if (row.getFinalOutcome() != null) {
            if (DhdrConsentCodes.FinalOutcome.SUPERSEDED.name().equals(row.getFinalOutcome())) {
                // Whatever ending the window reports, it may be the only one that can still send
                // the close: its report can cross the take-over, or be sent again after it. The
                // codes a viewlet returned are kept on its attempt all the same (section 6.4).
                completeAttempts(row.getId(), command.message(), providerNo, now);
                return closeFromSupersededWindow(request, providerNo, availability, row, now);
            }
            return finished(row);
        }
        if (decisionOf(row) != DhdrConsentCodes.Decision.CONTINUE
                || command.ending() == DhdrConsentCodes.Ending.SUPERSEDED) {
            // The page says it was taken over, and it was not: nothing is changed.
            return conflict(row);
        }
        DhdrConsentCodes.FinalOutcome outcome = messageParser.classify(command.ending(), command.message());
        boolean searchFollows = outcome.isViewletResult();
        if ((searchFollows || outcome == DhdrConsentCodes.FinalOutcome.VIEWLET_NOT_LOADED) && !isViewletIssued(row)) {
            // No viewlet was issued for this step, so none can have reported or failed to load
            // (section 6.2): nothing is recorded and no search follows. recordAttempt refuses alike.
            return conflict(row);
        }

        DhdrConnection connection = gatewayService.connect(request);
        boolean sameGrant = connection.isReady() && row.getGrantId() != null
                && row.getGrantId() == connection.context().grantId();
        if (connection.isReady() && row.getGrantId() != null && !sameGrant && searchFollows) {
            // A viewlet result reported under another grant: the step does not continue (section 6.2).
            Optional<DhdrConsentOverride> changed = close(row, DhdrConsentCodes.FinalOutcome.CONNECTION_CHANGED,
                    DhdrConsentOverridePersister.neededClose(row), providerNo, now);
            if (changed.isEmpty()) {
                return afterStaleEnding(request, providerNo, availability, command, raceRetries);
            }
            completeAttempts(row.getId(), command.message(), providerNo, now);
            return connectionChangedStep(changed.get());
        }

        DhdrConsentCodes.CloseStatus closeStatus = DhdrConsentOverridePersister.neededClose(row);
        Optional<DhdrConsentOverride> closed = close(row, outcome, closeStatus, providerNo, now);
        if (closed.isEmpty()) {
            return afterStaleEnding(request, providerNo, availability, command, raceRetries);
        }
        completeAttempts(row.getId(), command.message(), providerNo, now);

        DhdrTimeBudget budget = DhdrTimeBudget.startingAt(now);
        if (closeStatus == DhdrConsentCodes.CloseStatus.NOT_SENT && sameGrant && availability.isAvailable()) {
            closeStatus = sendClose(request, connection, availability.settings(), closed.get(), budget,
                    searchFollows ? CmsAttempts.BEFORE_SEARCH : CmsAttempts.STANDARD, providerNo)
                    .orElse(closeStatus);
        }

        DhdrSearchResult search = null;
        if (searchFollows) {
            DhdrSettings settings = availability.settings();
            DhdrSearchPeriod period = storedPeriod(row, settings, searchService.today());
            search = searchService.search(request, providerNo, availability, new DhdrSearchCommand(
                    row.getDemographicNo(), period, DhdrSearchCommand.TYPE_RETRIEVAL_AFTER_OVERRIDE, budget));
            recordResubmit(row.getId(), search, providerNo);
        }
        return DhdrConsentStep.of(DhdrConsentStep.Status.OUTCOME_RECORDED, row.getId())
                .withDecision(DhdrConsentCodes.Decision.CONTINUE).withFinalOutcome(outcome)
                .withOutcome(closeStatus, command.message(), search);
    }

    /**
     * An ending whose close lost a race: the row is read again. When another request moved it on
     * without finishing it (the viewlet's load report, or a context request still under way), the
     * ending is reported again on the row as it is now; were it answered as finished, the page
     * would stop reporting, and the session would stay open with its close unsent and no search
     * after it. A row another request finished is answered as finished.
     */
    private DhdrConsentStep afterStaleEnding(HttpServletRequest request, String providerNo,
            DhdrAvailability availability, DhdrViewletOutcomeCommand command, int raceRetries) {
        Optional<DhdrConsentOverride> current = loader.findOwned(command.overrideId(), providerNo,
                command.demographicNo());
        if (current.isPresent() && current.get().getFinalOutcome() == null) {
            if (raceRetries > 0) {
                return recordOutcome(request, providerNo, availability, command, raceRetries - 1);
            }
            throw new IllegalStateException("The consent decision kept changing while its ending was recorded");
        }
        if (current.isPresent() && DhdrConsentCodes.FinalOutcome.SUPERSEDED.name().equals(current.get().getFinalOutcome())) {
            // Taken over while this ending was being recorded: answered as the superseded window's report.
            return recordOutcome(request, providerNo, availability, command, 0);
        }
        return current.map(this::finished).orElseGet(DhdrConsentStep::notFound);
    }

    /**
     * Links the search that followed the viewlet to its decision (DHDR11.02). This is bookkeeping:
     * the search has run and wrote its own transaction log, and the decision is already finished,
     * so a report sent again would not run it again. A failure is logged by its class name and the
     * search is still shown.
     */
    private void recordResubmit(long overrideId, DhdrSearchResult search, String providerNo) {
        try {
            persister.recordResubmit(overrideId, search.transactionId(), search.outcome().name(), providerNo,
                    clock.instant());
        } catch (RuntimeException notRecorded) {
            LOGGER.warn("The search after a consent override was not linked to it: {}",
                    notRecorded.getClass().getName());
        }
    }

    /**
     * Records the viewlet's codes on its latest attempt. This is bookkeeping: a failure is logged
     * and does not stop the {@code Patient-close} that follows, which the session may still owe;
     * once the decision is finished, a report sent again would no longer send it.
     */
    private void completeAttempts(long overrideId, PcoiViewletMessage message, String providerNo, Instant now) {
        try {
            attemptPersister.complete(overrideId, message, providerNo, now);
        } catch (RuntimeException notRecorded) {
            LOGGER.warn("A viewlet attempt's ending was not recorded: {}", notRecorded.getClass().getName());
        }
    }

    /**
     * The answer to any ending reported for a superseded decision: its close is sent by the
     * superseded window's rule ({@link #closeSuperseded}), under a time budget of this request's own.
     */
    private DhdrConsentStep closeFromSupersededWindow(HttpServletRequest request, String providerNo,
            DhdrAvailability availability, DhdrConsentOverride row, Instant now) {
        DhdrConsentCodes.CloseStatus recorded = closeStatusOf(row);
        DhdrConsentStep unchanged = supersededAnswer(row, recorded == DhdrConsentCodes.CloseStatus.NOT_SENT
                ? recorded : null);
        if (recorded != DhdrConsentCodes.CloseStatus.NOT_SENT || row.getGrantId() == null
                || row.getHubTopic() == null || !availability.isAvailable()) {
            return unchanged;
        }
        DhdrConnection connection = gatewayService.connect(request);
        if (!connection.isReady() || row.getGrantId() != connection.context().grantId()) {
            return unchanged;
        }
        CmsEndpoint endpoint = cmsEndpointResolver.resolve(availability.settings().cmsToolbarKey(),
                connection.context().parameters());
        Optional<DhdrPatientIdentity> identity = identityLoader.load(row.getDemographicNo());
        if (!endpoint.isUsable() || identity.isEmpty() || !identity.get().missingForConsentContext().isEmpty()) {
            return unchanged;
        }
        return closeSuperseded(callScope(request, connection, endpoint, DhdrTimeBudget.startingAt(now), providerNo),
                row, identity.get(), providerNo).orElse(unchanged);
    }

    /**
     * The superseded window's rule (section 6.2): a superseded session's {@code Patient-close} is
     * sent once, under the scope given, when it is recorded as not sent, the session ran under the
     * scope's grant, and it is the user's latest session opened under that grant, so the topic
     * cannot hold a later patient. The claim records the close as on its way before it is sent, so
     * no other report sends it too.
     *
     * @param scope    CmsCallScope the calls the close goes out under
     * @param row      DhdrConsentOverride the superseded decision
     * @param identity DhdrPatientIdentity the patient its {@code Patient-open} carried
     * @return Optional&lt;DhdrConsentStep&gt; {@code OUTCOME_RECORDED} with what is known of the close,
     *         or empty when nothing was sent: no time left in the scope, or the call not made (the
     *         gateway busy or refusing it, the grant changed)
     */
    private Optional<DhdrConsentStep> closeSuperseded(CmsCallScope scope, DhdrConsentOverride row,
            DhdrPatientIdentity identity, String providerNo) {
        return closeSuperseded(scope, row, identity, providerNo, RACE_RETRIES);
    }

    /**
     * @param racesLeft int how many more times a claim lost to another request reads the row again
     */
    private Optional<DhdrConsentStep> closeSuperseded(CmsCallScope scope, DhdrConsentOverride row,
            DhdrPatientIdentity identity, String providerNo, int racesLeft) {
        DhdrConsentCodes.CloseStatus recorded = closeStatusOf(row);
        if (recorded != DhdrConsentCodes.CloseStatus.NOT_SENT) {
            // None was needed, or the take-over or another report sent it and says what became of
            // it: FAILED can still mean on its way, so this answer says nothing about the close.
            return Optional.of(supersededAnswer(row, null));
        }
        DhdrConsentStep unchanged = supersededAnswer(row, recorded);
        if (row.getGrantId() == null || row.getHubTopic() == null || row.getGrantId() != scope.context().grantId()) {
            return Optional.of(unchanged);
        }
        Optional<DhdrConsentOverride> latest = loader.findLatestOpenedUnder(row.getGrantId(), providerNo, null);
        if (latest.isEmpty() || !latest.get().getId().equals(row.getId())) {
            return Optional.of(unchanged);
        }
        if (!scope.mayStartCall(clock.instant(), 0)) {
            return Optional.empty();
        }
        Optional<DhdrConsentOverride> claimed = claim(row, providerNo);
        if (claimed.isEmpty()) {
            // Another request changed the row first. It may be sending the close, which it then
            // says what became of, or it may have sent nothing and given its claim back: the row is
            // read again and the rule applied to what it now holds.
            Optional<DhdrConsentOverride> again = racesLeft > 0
                    ? loader.findOwned(row.getId(), providerNo, row.getDemographicNo())
                            .filter(reread -> DhdrConsentCodes.FinalOutcome.SUPERSEDED.name()
                                    .equals(reread.getFinalOutcome()))
                    : Optional.empty();
            return again.isPresent() ? closeSuperseded(scope, again.get(), identity, providerNo, racesLeft - 1)
                    : Optional.of(supersededAnswer(row, null));
        }
        DhdrConsentCodes.CloseStatus sent = sendClose(scope, claimed.get(), identity, CmsAttempts.once(0),
                providerNo);
        if (sent == DhdrConsentCodes.CloseStatus.NOT_SENT) {
            release(claimed.get(), recorded, providerNo);
            return Optional.empty();
        }
        return Optional.of(supersededAnswer(row, sent));
    }

    /**
     * @param close DhdrConsentCodes.CloseStatus what to say of the close, or {@code null} for nothing
     * @return DhdrConsentStep the answer to a report for a superseded decision
     */
    private static DhdrConsentStep supersededAnswer(DhdrConsentOverride row, DhdrConsentCodes.CloseStatus close) {
        return DhdrConsentStep.of(DhdrConsentStep.Status.OUTCOME_RECORDED, row.getId())
                .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                .withFinalOutcome(DhdrConsentCodes.FinalOutcome.SUPERSEDED)
                .withOutcome(close, PcoiViewletMessage.NONE, null);
    }

    /**
     * Sends a finished session's {@code Patient-close}, carrying the same patient as its open
     * (CM06.03), and records what became of it.
     *
     * @return Optional&lt;DhdrConsentCodes.CloseStatus&gt; what became of it, or empty when it could not be sent
     */
    private Optional<DhdrConsentCodes.CloseStatus> sendClose(HttpServletRequest request, DhdrConnection connection,
            DhdrSettings settings, DhdrConsentOverride row, DhdrTimeBudget budget, CmsAttempts attempts,
            String providerNo) {
        if (row.getHubTopic() == null) {
            return Optional.empty();
        }
        CmsEndpoint endpoint = cmsEndpointResolver.resolve(settings.cmsToolbarKey(), connection.context().parameters());
        Optional<DhdrPatientIdentity> identity = identityLoader.load(row.getDemographicNo());
        if (!endpoint.isUsable() || identity.isEmpty() || !identity.get().missingForConsentContext().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(sendClose(callScope(request, connection, endpoint, budget, providerNo), row,
                identity.get(), attempts, providerNo));
    }

    /** The calls of a request that sends only a close, within the budget given. */
    private static CmsCallScope callScope(HttpServletRequest request, DhdrConnection connection, CmsEndpoint endpoint,
            DhdrTimeBudget budget, String providerNo) {
        return new CmsCallScope(request, connection.context(), connection.gatewayClientId(), connection.wholeCall(),
                providerNo, CLINICAL_OBJECT, CLINICAL_RIGHTS, endpoint, budget.endsAt(), 0);
    }

    /** Sends the close under a scope already built, and records what became of it. */
    private DhdrConsentCodes.CloseStatus sendClose(CmsCallScope scope, DhdrConsentOverride row,
            DhdrPatientIdentity identity, CmsAttempts attempts, String providerNo) {
        CmsEventResult close = contextManagement.patientClose(scope, row.getHubTopic(),
                patientContext(row.getId(), identity), row.getDemographicNo(), attempts);
        DhdrConsentCodes.CloseStatus status = closeStatusOf(close);
        if (status != DhdrConsentCodes.CloseStatus.NOT_SENT) {
            recordCloseStatus(row.getId(), status, providerNo);
        }
        return status;
    }

    // ------------------------------------------------------------------ the session check

    /**
     * Says whether a consent session is still the user's current one; asked every 15 seconds by
     * a page with a consent step open, and by its Stay signed in button.
     *
     * @param providerNo String the signed-in user
     * @param command    DhdrConsentSessionCommand the decision
     * @return DhdrConsentStep {@code SESSION_CURRENT}, {@code SESSION_SUPERSEDED} or {@code SESSION_CLOSED}
     */
    public DhdrConsentStep checkSession(String providerNo, DhdrConsentSessionCommand command) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(command, "command");
        Optional<DhdrConsentOverride> found = loader.findOwned(command.overrideId(), providerNo,
                command.demographicNo());
        if (found.isEmpty()) {
            return DhdrConsentStep.notFound();
        }
        DhdrConsentOverride row = found.get();
        DhdrConsentCodes.FinalOutcome outcome = outcomeOf(row);
        DhdrConsentStep.Status status;
        if (outcome == DhdrConsentCodes.FinalOutcome.SUPERSEDED) {
            status = DhdrConsentStep.Status.SESSION_SUPERSEDED;
        } else if (outcome != null) {
            status = DhdrConsentStep.Status.SESSION_CLOSED;
        } else {
            status = DhdrConsentStep.Status.SESSION_CURRENT;
        }
        return DhdrConsentStep.of(status, row.getId()).withDecision(decisionOf(row)).withFinalOutcome(outcome);
    }

    // ------------------------------------------------------------------ helpers

    /**
     * The period the blocked search covered, for the search that follows the viewlet. A number of
     * days back keeps its first day, so a search a day later covers the same events.
     *
     * @param row      DhdrConsentOverride the decision, which copied the search's period
     * @param settings DhdrSettings the clinic's default, used when the stored period cannot be read
     * @param today    LocalDate today at the clinic
     * @return DhdrSearchPeriod the period to search
     */
    static DhdrSearchPeriod storedPeriod(DhdrConsentOverride row, DhdrSettings settings, LocalDate today) {
        Optional<DhdrSearchMode> mode = DhdrSearchMode.fromCode(row.getSearchMode());
        if (mode.isPresent()) {
            switch (mode.get()) {
                case DAYS_BACK -> {
                    if (row.getSearchFrom() != null) {
                        long days = ChronoUnit.DAYS.between(row.getSearchFrom(), today);
                        return DhdrSearchPeriod.daysBack(
                                (int) Math.max(1, Math.min(DhdrSearchValidator.MAX_DAYS_BACK, days)));
                    }
                }
                case DATE_RANGE -> {
                    if (row.getSearchFrom() != null && row.getSearchTo() != null) {
                        return DhdrSearchPeriod.dateRange(row.getSearchFrom(), row.getSearchTo());
                    }
                }
                case ALL_EVENTS -> {
                    return DhdrSearchPeriod.allEvents();
                }
                default -> {
                    // A mode this version cannot rebuild falls back to the clinic's default below.
                }
            }
        }
        DhdrSearchDefault fallback = settings.defaultPeriod() == null
                ? DhdrSearchDefault.STANDARD : settings.defaultPeriod();
        return fallback.toPeriod(today);
    }

    /**
     * @param result CmsEventResult a {@code Patient-close}
     * @return DhdrConsentCodes.CloseStatus acknowledged, which includes a close that is no longer
     *         needed because the topic has since moved on to another patient; sent and not
     *         acknowledged; or not sent
     */
    static DhdrConsentCodes.CloseStatus closeStatusOf(CmsEventResult result) {
        if (result.isAcknowledged()) {
            return DhdrConsentCodes.CloseStatus.ACKNOWLEDGED;
        }
        return result.attempts() > 0 ? DhdrConsentCodes.CloseStatus.FAILED : DhdrConsentCodes.CloseStatus.NOT_SENT;
    }

    /**
     * @param error Throwable what a write threw
     * @return boolean whether it means another request changed the row first
     */
    static boolean isStale(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof OptimisticLockException || cause instanceof OptimisticLockingFailureException
                    || cause instanceof StaleStateException) {
                return true;
            }
        }
        return false;
    }

    private static <T> Optional<T> unlessStale(Supplier<Optional<T>> write) {
        try {
            return write.get();
        } catch (RuntimeException error) {
            if (isStale(error)) {
                return Optional.empty();
            }
            throw error;
        }
    }

    private Optional<DhdrConsentOverride> close(DhdrConsentOverride row, DhdrConsentCodes.FinalOutcome outcome,
            DhdrConsentCodes.CloseStatus closeStatus, String providerNo, Instant now) {
        long rowId = row.getId();
        long version = row.getVersion();
        return unlessStale(() -> persister.close(rowId, version, outcome, closeStatus, providerNo, now));
    }

    private Optional<DhdrConsentOverride> claim(DhdrConsentOverride row, String providerNo) {
        long rowId = row.getId();
        long version = row.getVersion();
        Instant now = clock.instant();
        return unlessStale(() -> persister.claimClose(rowId, version, providerNo, now));
    }

    private DhdrConsentStep notStarted(DhdrConsentOverride row, String detail, List<String> items, String providerNo,
            Instant now) {
        return notStarted(row, detail, items, providerNo, now, null);
    }

    /**
     * Finishes a step that cannot go on. When it stopped after its {@code Patient-open} and holds
     * a scope under the grant the session was opened with, its {@code Patient-close} is sent too
     * (CM06.03): the session is the user's one open session, so its topic holds no later patient.
     * Without such a scope the close is recorded as not sent.
     *
     * @param scope CmsCallScope the step's calls, or {@code null} when it stopped before it could send any
     */
    private DhdrConsentStep notStarted(DhdrConsentOverride row, String detail, List<String> items, String providerNo,
            Instant now, CmsCallScope scope) {
        DhdrConsentCodes.CloseStatus needed = DhdrConsentOverridePersister.neededClose(row);
        Optional<DhdrConsentOverride> closed = close(row, DhdrConsentCodes.FinalOutcome.NOT_STARTED, needed,
                providerNo, now);
        if (closed.isEmpty()) {
            return afterLostRace(row, providerNo);
        }
        DhdrConsentOverride finished = closed.get();
        if (scope != null && needed == DhdrConsentCodes.CloseStatus.NOT_SENT && finished.getHubTopic() != null
                && finished.getGrantId() != null && finished.getGrantId() == scope.context().grantId()) {
            Optional<DhdrPatientIdentity> identity = identityLoader.load(finished.getDemographicNo());
            if (identity.isPresent() && identity.get().missingForConsentContext().isEmpty()) {
                sendClose(scope, finished, identity.get(), CmsAttempts.STANDARD, providerNo);
            }
        }
        return DhdrConsentStep.of(DhdrConsentStep.Status.NOT_STARTED, finished.getId())
                .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                .withFinalOutcome(DhdrConsentCodes.FinalOutcome.NOT_STARTED)
                .withDetail(detail, items);
    }

    private DhdrConsentStep connectionChanged(DhdrConsentOverride row, String providerNo, Instant now) {
        return close(row, DhdrConsentCodes.FinalOutcome.CONNECTION_CHANGED,
                DhdrConsentOverridePersister.neededClose(row), providerNo, now)
                .map(DhdrConsentOverrideService::connectionChangedStep)
                .orElseGet(() -> afterLostRace(row, providerNo));
    }

    private static DhdrConsentStep connectionChangedStep(DhdrConsentOverride closed) {
        return DhdrConsentStep.of(DhdrConsentStep.Status.CONNECTION_CHANGED, closed.getId())
                .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                .withFinalOutcome(DhdrConsentCodes.FinalOutcome.CONNECTION_CHANGED);
    }

    private DhdrConsentStep recorded(DhdrConsentOverride row) {
        return DhdrConsentStep.of(DhdrConsentStep.Status.DECISION_RECORDED, row.getId()).withDecision(decisionOf(row))
                .withFinalOutcome(outcomeOf(row));
    }

    private DhdrConsentStep finished(DhdrConsentOverride row) {
        return DhdrConsentStep.of(DhdrConsentStep.Status.FINISHED, row.getId()).withDecision(decisionOf(row))
                .withFinalOutcome(outcomeOf(row));
    }

    private DhdrConsentStep conflict(DhdrConsentOverride row) {
        return DhdrConsentStep.of(DhdrConsentStep.Status.CONFLICT, row.getId()).withDecision(decisionOf(row));
    }

    private static boolean isOwned(DhdrConsentOverride row, String providerNo, int demographicNo) {
        return providerNo.equals(row.getProviderNo()) && row.getDemographicNo() != null
                && row.getDemographicNo() == demographicNo;
    }

    private static boolean isTooOld(DhdrTransactionLog search, Instant now) {
        Instant at = search.getCompletedAt() != null ? search.getCompletedAt() : search.getStartedAt();
        return at == null || at.plus(SEARCH_KEPT).isBefore(now);
    }

    private static boolean isLapsed(DhdrConsentOverride row, Instant now) {
        return row.getPatientOpenedAt() != null && row.getPatientOpenedAt().plus(LAPSE_AFTER).isBefore(now);
    }

    private static boolean isViewletIssued(DhdrConsentOverride row) {
        return DhdrConsentCodes.State.VIEWLET_READY.name().equals(row.getState())
                || DhdrConsentCodes.State.VIEWLET_OPEN.name().equals(row.getState());
    }

    private static DhdrConsentCodes.Decision decisionOf(DhdrConsentOverride row) {
        return DhdrConsentCodes.Decision.fromCode(row.getDecision()).orElse(null);
    }

    private static DhdrConsentCodes.FinalOutcome outcomeOf(DhdrConsentOverride row) {
        if (row.getFinalOutcome() == null) {
            return null;
        }
        for (DhdrConsentCodes.FinalOutcome outcome : DhdrConsentCodes.FinalOutcome.values()) {
            if (outcome.name().equals(row.getFinalOutcome())) {
                return outcome;
            }
        }
        return null;
    }

    private static DhdrConsentCodes.CloseStatus closeStatusOf(DhdrConsentOverride row) {
        for (DhdrConsentCodes.CloseStatus status : DhdrConsentCodes.CloseStatus.values()) {
            if (status.name().equals(row.getPatientCloseStatus())) {
                return status;
            }
        }
        return null;
    }

    /** The Patient resource of a consent session: the same for its open and its close (CM06.03). */
    private static CmsPatientContext patientContext(long overrideId, DhdrPatientIdentity identity) {
        return new CmsPatientContext(CmsResourceIds.of(PATIENT_RESOURCE, String.valueOf(overrideId)),
                DhdrPatientIdentity.ontarioHealthCardDigits(identity.healthCardNumber()), identity.givenNames(),
                identity.familyName(), identity.gender(), identity.birthDate());
    }
}
