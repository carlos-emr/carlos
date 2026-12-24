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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrBundlePage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConnection;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrGatewayExchange;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTimeBudget;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionRecord;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * One search of the DHDR EHR Service for one patient, end to end (plan section 5): check the
 * period, read the patient's identity and the user's ONE ID connection, build the address and
 * the query, send it, read the reply, follow the pages, log every call and keep the result for
 * printing.
 *
 * <p>The service is deliberately not transactional. Each log row is written and committed in a
 * transaction of its own before the next gateway call starts, so no database connection or row
 * lock is held while a call is in flight.</p>
 *
 * <p>Every search the user asked for writes at least one row to {@code dhdr_transaction_log}:
 * one per gateway call, or one for a search that was refused before anything was sent. Only a
 * period that is not acceptable is answered without a row, because no search was attempted. A
 * row that cannot be written fails the search with the database's own exception, so a reply is
 * never shown without the record DHDR15.01 requires.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrSearchService {

    private final DhdrSearchValidator validator;
    private final DhdrPatientIdentityLoader identityLoader;
    private final DhdrGatewayService gatewayService;
    private final DhdrEndpointResolver endpointResolver;
    private final DhdrSearchRequestComposer requestComposer;
    private final DhdrBundleParser bundleParser;
    private final DhdrTransactionLogPersister logPersister;
    private final DhdrResultCacheService resultCache;
    private final Clock clock;
    private final ZoneId clinicZone;

    /**
     * The service as Spring creates it: the clinic's day is the server's.
     *
     * @param validator        DhdrSearchValidator checks the period
     * @param identityLoader   DhdrPatientIdentityLoader reads the patient's identity
     * @param gatewayService   DhdrGatewayService reads the connection and sends the calls
     * @param endpointResolver DhdrEndpointResolver builds the address
     * @param requestComposer  DhdrSearchRequestComposer builds the queries
     * @param bundleParser     DhdrBundleParser reads the replies
     * @param logPersister     DhdrTransactionLogPersister writes the log rows
     * @param resultCache      DhdrResultCacheService keeps results for printing
     * @param clock            Clock the ONE ID clock
     */
    @Autowired
    public DhdrSearchService(
            DhdrSearchValidator validator,
            DhdrPatientIdentityLoader identityLoader,
            DhdrGatewayService gatewayService,
            DhdrEndpointResolver endpointResolver,
            DhdrSearchRequestComposer requestComposer,
            DhdrBundleParser bundleParser,
            DhdrTransactionLogPersister logPersister,
            DhdrResultCacheService resultCache,
            @Qualifier("oneIdClock") Clock clock) {
        this(validator, identityLoader, gatewayService, endpointResolver, requestComposer, bundleParser,
                logPersister, resultCache, clock, ZoneId.systemDefault());
    }

    /**
     * @param clinicZone ZoneId the zone whose date is "today"; a test passes its own
     */
    DhdrSearchService(
            DhdrSearchValidator validator,
            DhdrPatientIdentityLoader identityLoader,
            DhdrGatewayService gatewayService,
            DhdrEndpointResolver endpointResolver,
            DhdrSearchRequestComposer requestComposer,
            DhdrBundleParser bundleParser,
            DhdrTransactionLogPersister logPersister,
            DhdrResultCacheService resultCache,
            Clock clock,
            ZoneId clinicZone) {
        this.validator = Objects.requireNonNull(validator, "validator");
        this.identityLoader = Objects.requireNonNull(identityLoader, "identityLoader");
        this.gatewayService = Objects.requireNonNull(gatewayService, "gatewayService");
        this.endpointResolver = Objects.requireNonNull(endpointResolver, "endpointResolver");
        this.requestComposer = Objects.requireNonNull(requestComposer, "requestComposer");
        this.bundleParser = Objects.requireNonNull(bundleParser, "bundleParser");
        this.logPersister = Objects.requireNonNull(logPersister, "logPersister");
        this.resultCache = Objects.requireNonNull(resultCache, "resultCache");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.clinicZone = Objects.requireNonNull(clinicZone, "clinicZone");
    }

    /**
     * @return LocalDate today's date at the clinic, which every period is measured from
     */
    public LocalDate today() {
        return LocalDate.now(clock.withZone(clinicZone));
    }

    /**
     * Runs one search.
     *
     * @param request      HttpServletRequest the user's request; the gateway reads the session from it
     * @param providerNo   String the signed-in user
     * @param availability DhdrAvailability availability as the action read it; DHDR must be enabled
     * @param command      DhdrSearchCommand the patient, the period and the kind of search
     * @return DhdrSearchResult how the search ended; never {@code null}
     * @throws IllegalArgumentException when DHDR is not enabled
     */
    public DhdrSearchResult search(
            HttpServletRequest request, String providerNo, DhdrAvailability availability, DhdrSearchCommand command) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(availability, "availability");
        Objects.requireNonNull(command, "command");
        if (!availability.isEnabled()) {
            throw new IllegalArgumentException("a DHDR search needs DHDR to be enabled");
        }
        Instant startedAt = clock.instant();
        LocalDate today = today();
        DhdrSettings settings = availability.settings();
        Attempt attempt = new Attempt(providerNo, command, settings, startedAt);

        // 1. The period. A period that is not acceptable is answered without a row.
        List<String> invalid = validator.validate(command.period(), today);
        if (!invalid.isEmpty()) {
            return attempt.invalid(invalid);
        }
        attempt.from = command.period().lowerBound(today, settings.allEventsFromDate());
        attempt.to = command.period().upperBound().orElse(null);

        // 2. Set up: nothing can be sent until an administrator has finished.
        if (!availability.isAvailable()) {
            List<String> missing = availability.missing().stream().map(Enum::name).toList();
            return attempt.notSent(DhdrSearchOutcome.NOT_SET_UP, missing, null, "NOT_SET_UP");
        }

        // 3. The patient: the Ontario health card number and the date of birth are required.
        Optional<DhdrPatientIdentity> identity = identityLoader.load(command.demographicNo());
        List<DhdrPatientIdentity.Item> missingItems = identity.map(DhdrPatientIdentity::missingForSearch)
                .orElse(List.of(DhdrPatientIdentity.Item.HEALTH_CARD_NUMBER, DhdrPatientIdentity.Item.BIRTH_DATE));
        if (!missingItems.isEmpty()) {
            attempt.missingPatientItems = missingItems;
            return attempt.notSent(DhdrSearchOutcome.MISSING_PATIENT_DATA, List.of(), null, null);
        }

        // 4. The ONE ID connection, read once: every call of this search goes out under it.
        DhdrConnection connection = gatewayService.connect(request);
        if (!connection.isReady()) {
            if (connection.state() == DhdrConnection.State.AUTHORITY_PENDING) {
                return attempt.notSent(DhdrSearchOutcome.AUTHORITY_PENDING, List.of(), null, null);
            }
            attempt.connectUnasked = gatewayService.canConnectUnasked(request);
            return attempt.notSent(DhdrSearchOutcome.CONNECT_REQUIRED, List.of(), null, null);
        }
        attempt.connection = connection;

        // 5. The address, from the toolbar of this very grant.
        DhdrEndpoint endpoint = endpointResolver.resolve(settings, connection.context().parameters());
        if (!endpoint.isUsable()) {
            String problem = endpoint.problem().name();
            return attempt.notSent(DhdrSearchOutcome.NOT_SET_UP, List.of(problem), null, problem);
        }

        // 6. Time. A request that began with this search may always make its first call; a
        //    search that follows another call in the same request (the search after a viewlet
        //    session) starts only while the request's budget still covers a whole call.
        DhdrTimeBudget budget = command.budget() != null ? command.budget() : DhdrTimeBudget.startingAt(startedAt);
        Instant deadline = budget.earlierOf(startedAt.plusSeconds(settings.searchDeadlineSeconds()));
        if (command.budget() != null && !budget.covers(clock.instant(), connection.wholeCall(), 1)) {
            return attempt.notSent(DhdrSearchOutcome.OUT_OF_TIME, List.of(), null, "REQUEST_BUDGET_USED");
        }

        // 7. The pages.
        String query = requestComposer.compose(
                settings.queryProfile(), identity.get(), attempt.from, attempt.to, settings.pageSize());
        boolean followingPage = false;
        // Every page asked for, so a next link that leads back to one already read ends the search
        // instead of fetching the same events again until the event limit or the deadline.
        Set<String> queriesSent = new HashSet<>();
        queriesSent.add(query);
        while (true) {
            DhdrGatewayExchange exchange = gatewayService.search(
                    request, connection, endpoint, query, command.demographicNo(), followingPage);
            PageReading reading = read(exchange);
            DhdrTransactionLogPersister.Receipt receipt = logPersister.record(attempt.record(
                    reading.outcome(), exchange, reading.page(), reading.emrMessage()));
            boolean ended = attempt.take(followingPage, reading, exchange, receipt);
            if (ended) {
                break;
            }
            // Another page only when one is offered, the limit is not reached, the link is one
            // CARLOS follows, and a whole call still fits before the deadline.
            String nextLink = reading.page().nextLink();
            if (nextLink == null) {
                break;
            }
            if (attempt.events.size() >= settings.maxEvents()) {
                attempt.truncate(DhdrSearchResult.Truncation.EVENT_LIMIT);
                break;
            }
            Optional<String> nextQuery = requestComposer.composeNextPage(endpoint, nextLink);
            if (nextQuery.isEmpty()) {
                attempt.truncate(DhdrSearchResult.Truncation.NEXT_LINK_REFUSED);
                break;
            }
            if (!queriesSent.add(nextQuery.get())) {
                attempt.truncate(DhdrSearchResult.Truncation.NEXT_LINK_REPEATED);
                break;
            }
            Instant now = clock.instant();
            if (now.plus(connection.wholeCall()).isAfter(deadline)) {
                attempt.truncate(DhdrSearchResult.Truncation.DEADLINE);
                break;
            }
            query = nextQuery.get();
            followingPage = true;
        }
        // A first call refused for want of a usable connection (HTTP 401, or a grant the gateway
        // would not use) is answered like a search that found none before sending: the page may
        // reconnect by itself, once, when the session already holds an organisation's grant.
        if (attempt.decided != null && attempt.decided.isReconnect()) {
            attempt.connectUnasked = gatewayService.canConnectUnasked(request);
        }
        return attempt.finish();
    }

    /** What one call's reply means to the search, before it is logged. */
    private record PageReading(DhdrSearchOutcome outcome, DhdrBundlePage page, String emrMessage) {
    }

    /**
     * Classifies one call (plan sections 5.4 and 12). The HTTP status is read for every reply
     * that has one, and an error reply's OperationOutcome is read so its issues can be shown.
     */
    private PageReading read(DhdrGatewayExchange exchange) {
        return switch (exchange.kind()) {
            case SUCCESS -> {
                DhdrBundlePage page = bundleParser.parse(exchange.body());
                if (!page.readable()) {
                    yield new PageReading(DhdrSearchOutcome.UNREADABLE_RESPONSE, page, "UNREADABLE_RESPONSE");
                }
                if (page.hasConsentBlock()) {
                    yield new PageReading(DhdrSearchOutcome.CONSENT_BLOCKED, page, null);
                }
                if (page.events().isEmpty() && page.hasErrorIssue()) {
                    yield new PageReading(DhdrSearchOutcome.SERVICE_REPORTED_ERROR, page, null);
                }
                if (page.events().isEmpty() && page.unreadEntries() > 0) {
                    // Records were returned, so "no records" would be untrue.
                    yield new PageReading(DhdrSearchOutcome.UNREADABLE_RESPONSE, page, "UNREADABLE_RESPONSE");
                }
                yield new PageReading(
                        page.events().isEmpty() ? DhdrSearchOutcome.NO_RECORDS : DhdrSearchOutcome.RESULTS, page, null);
            }
            case HTTP_ERROR -> {
                DhdrBundlePage page = exchange.body() == null ? null : bundleParser.parse(exchange.body());
                yield new PageReading(httpOutcome(exchange.httpStatus()),
                        page != null && page.readable() ? page : null, null);
            }
            case TIMEOUT, TRANSPORT_ERROR -> new PageReading(DhdrSearchOutcome.NOT_RESPONDING, null, exchange.reasonCode());
            case RESPONSE_TOO_LARGE -> new PageReading(DhdrSearchOutcome.RESPONSE_TOO_LARGE, null, exchange.reasonCode());
            case BUSY -> new PageReading(DhdrSearchOutcome.BUSY, null, exchange.reasonCode());
            case CONNECT_REQUIRED -> new PageReading(DhdrSearchOutcome.CONNECT_REQUIRED, null, exchange.reasonCode());
            case AUTHORITY_PENDING -> new PageReading(DhdrSearchOutcome.AUTHORITY_PENDING, null, exchange.reasonCode());
            case CONNECTION_CHANGED -> new PageReading(DhdrSearchOutcome.CONNECTION_CHANGED, null, exchange.reasonCode());
            case NOT_SET_UP -> new PageReading(DhdrSearchOutcome.NOT_SET_UP, null, exchange.reasonCode());
            case REFUSED_LOCALLY -> new PageReading(DhdrSearchOutcome.REFUSED_LOCALLY, null, exchange.reasonCode());
        };
    }

    /**
     * @param status Integer an HTTP status that was not a success
     * @return DhdrSearchOutcome its meaning to the user
     */
    static DhdrSearchOutcome httpOutcome(Integer status) {
        if (status == null) {
            return DhdrSearchOutcome.NOT_RESPONDING;
        }
        if (status == 400) {
            return DhdrSearchOutcome.REQUEST_REJECTED;
        }
        if (status == 401) {
            return DhdrSearchOutcome.UNAUTHORIZED;
        }
        if (status == 403 || status == 404 || status == 405) {
            return DhdrSearchOutcome.NOT_AVAILABLE;
        }
        if (status >= 500 && status <= 599) {
            return DhdrSearchOutcome.SERVICE_ERROR;
        }
        return DhdrSearchOutcome.UNEXPECTED_STATUS;
    }

    /**
     * Whether two documents describe the same person: the same health card number, date of
     * birth, family name, given names and gender, letter case and surrounding spaces aside.
     */
    static boolean samePerson(DhdrPatientIdentity a, DhdrPatientIdentity b) {
        return Objects.equals(hcn(a.healthCardNumber()), hcn(b.healthCardNumber()))
                && Objects.equals(a.birthDate(), b.birthDate())
                && Objects.equals(folded(a.familyName()), folded(b.familyName()))
                && Objects.equals(folded(a.givenNamesJoined()), folded(b.givenNamesJoined()))
                && Objects.equals(folded(a.gender()), folded(b.gender()));
    }

    private static String hcn(String value) {
        String digits = DhdrPatientIdentity.ontarioHealthCardDigits(value);
        return digits != null ? digits : value;
    }

    private static String folded(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    /** The state of one search while its pages are read. */
    private final class Attempt {
        private final String providerNo;
        private final DhdrSearchCommand command;
        private final DhdrSettings settings;
        private final Instant startedAt;
        private final List<DhdrDispenseEvent> events = new ArrayList<>();
        private final List<DhdrOutcomeIssue> issues = new ArrayList<>();
        private LocalDate from;
        private LocalDate to;
        private DhdrConnection connection;
        private List<DhdrPatientIdentity.Item> missingPatientItems = List.of();
        private boolean connectUnasked;
        private DhdrSearchOutcome decided;
        private DhdrSearchOutcome pageFailure;
        private DhdrSearchResult.Truncation truncation = DhdrSearchResult.Truncation.NONE;
        private Integer httpStatus;
        private String supportRef;
        private String reasonCode;
        private Long transactionId;
        private int unreadEntries;

        private Attempt(String providerNo, DhdrSearchCommand command, DhdrSettings settings, Instant startedAt) {
            this.providerNo = providerNo;
            this.command = command;
            this.settings = settings;
            this.startedAt = startedAt;
        }

        private DhdrTransactionRecord record(
                DhdrSearchOutcome outcome, DhdrGatewayExchange exchange, DhdrBundlePage page, String emrMessage) {
            return new DhdrTransactionRecord(
                    command.transactionType(),
                    settings.serviceLabel(),
                    providerNo,
                    command.demographicNo(),
                    outcome,
                    command.period(),
                    from,
                    to,
                    connection == null ? null : connection.context().uaoUpi(),
                    connection == null ? null : connection.gatewayClientId(),
                    exchange,
                    page,
                    emrMessage,
                    exchange == null ? startedAt : exchange.startedAt(),
                    exchange == null ? clock.instant() : exchange.completedAt());
        }

        private DhdrSearchResult invalid(List<String> invalidFields) {
            return DhdrSearchResult.invalidRequest(invalidFields, clock.instant());
        }

        /** A search refused before anything was sent: one row, and the answer. */
        private DhdrSearchResult notSent(
                DhdrSearchOutcome outcome, List<String> missingSetup, DhdrGatewayExchange exchange, String code) {
            DhdrTransactionLogPersister.Receipt receipt = logPersister.record(record(outcome, exchange, null, code));
            decided = outcome;
            reasonCode = code;
            supportRef = receipt.supportRef();
            transactionId = receipt.transactionId();
            return result(missingSetup);
        }

        /**
         * Takes one logged call into the result.
         *
         * @return boolean whether the search ends here
         */
        private boolean take(boolean followingPage, PageReading reading, DhdrGatewayExchange exchange,
                DhdrTransactionLogPersister.Receipt receipt) {
            DhdrSearchOutcome outcome = reading.outcome();
            if (reading.page() != null) {
                issues.addAll(reading.page().issues());
            }
            // A page whose records could not be read is still an answer: another page may hold events.
            boolean answered = outcome == DhdrSearchOutcome.RESULTS || outcome == DhdrSearchOutcome.NO_RECORDS
                    || (outcome == DhdrSearchOutcome.UNREADABLE_RESPONSE && reading.page().readable());
            if (!followingPage || !answered) {
                // The first call decides the outcome; a later call does only when it ends the search.
                httpStatus = exchange.httpStatus();
                supportRef = receipt.supportRef();
                reasonCode = answered ? null : reading.emrMessage();
                if (!followingPage || outcome == DhdrSearchOutcome.CONSENT_BLOCKED) {
                    transactionId = receipt.transactionId();
                }
            }
            if (answered) {
                unreadEntries += reading.page().unreadEntries();
                events.addAll(reading.page().events());
                if (events.size() > settings.maxEvents()) {
                    events.subList(settings.maxEvents(), events.size()).clear();
                    truncate(DhdrSearchResult.Truncation.EVENT_LIMIT);
                    return true;
                }
                return false;
            }
            if (outcome == DhdrSearchOutcome.CONSENT_BLOCKED || !followingPage) {
                decided = outcome;
                if (outcome == DhdrSearchOutcome.CONSENT_BLOCKED) {
                    unreadEntries += reading.page().unreadEntries();
                    events.addAll(reading.page().events());
                }
                return true;
            }
            // A later page failed: what the earlier pages returned is shown, labelled partial.
            pageFailure = outcome;
            truncate(DhdrSearchResult.Truncation.PAGE_FAILED);
            return true;
        }

        private void truncate(DhdrSearchResult.Truncation why) {
            if (truncation == DhdrSearchResult.Truncation.NONE) {
                truncation = why;
            }
        }

        private DhdrSearchResult finish() {
            if (decided == null) {
                if (!events.isEmpty()) {
                    decided = DhdrSearchOutcome.RESULTS;
                } else if (pageFailure != null) {
                    decided = pageFailure;
                } else {
                    decided = unreadEntries > 0
                            ? DhdrSearchOutcome.UNREADABLE_RESPONSE : DhdrSearchOutcome.NO_RECORDS;
                }
            }
            // Most recent first; an event without a dispensed date last. The sort is stable, so
            // events with the same date keep the order the repository returned them in.
            events.sort(Comparator.comparingLong(DhdrDispenseEvent::dispensedSortKey).reversed());
            DhdrSearchResult result = result(List.of());
            if (!events.isEmpty()) {
                result = result.withPrintToken(resultCache.put(providerNo, command.demographicNo(), result));
            }
            return result;
        }

        private DhdrSearchResult result(List<String> missingSetup) {
            DhdrPatientIdentity dhdrPatient = null;
            boolean patientsDiffer = false;
            for (DhdrDispenseEvent event : events) {
                if (event.patient() == null) {
                    continue;
                }
                if (dhdrPatient == null) {
                    dhdrPatient = event.patient();
                } else if (!samePerson(dhdrPatient, event.patient())) {
                    patientsDiffer = true;
                }
            }
            DhdrSearchPeriod period = command.period();
            return new DhdrSearchResult(
                    decided,
                    period,
                    from,
                    to,
                    events,
                    dhdrPatient,
                    patientsDiffer,
                    issues,
                    truncation,
                    missingPatientItems,
                    missingSetup,
                    List.of(),
                    pageFailure,
                    reasonCode,
                    connectUnasked,
                    httpStatus,
                    supportRef,
                    transactionId,
                    connection == null ? null : connection.context().uaoName(),
                    clock.instant(),
                    null,
                    settings.queryProfile() == null || settings.queryProfile().asksNewestFirst(),
                    unreadEntries);
        }
    }
}
