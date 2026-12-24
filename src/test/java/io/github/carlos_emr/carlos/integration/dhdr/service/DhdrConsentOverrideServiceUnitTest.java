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
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult.Outcome;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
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
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.AttemptStatus;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.CloseStatus;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.Decision;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.Ending;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.FinalOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes.State;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep.Status;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSessionLimits;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTimeBudget;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import org.hibernate.StaleStateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * The consent override of plan section 6.2, rule by rule: the decision at the prompt, the
 * context sequence before the PCOI viewlet, one consent session per user and the take-over, the
 * viewlet's attempts and outcome with the {@code Patient-close} and the search that follow, and
 * the session check a consent page makes every 15 seconds.
 *
 * <p>Every collaborator is a mock except the viewlet message parser, which is the real table of
 * section 6.3. The version-checked writes of the persister are answered by a small in-memory
 * stand-in that, like the real persister, refuses a write whose version has moved on, so a
 * test can follow one decision's version from write to write. The clock is fixed. Every
 * patient, user and address is synthetic.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR consent override service: plan section 6.2 rules")
class DhdrConsentOverrideServiceUnitTest {

    private static final String PROVIDER = "999998";
    private static final String OTHER_PROVIDER = "999990";
    private static final int DEMOGRAPHIC = 123;
    private static final int OTHER_DEMOGRAPHIC = 456;
    private static final long SEARCH_ID = 77L;
    private static final long OVERRIDE_ID = 10L;
    private static final long OTHER_ID = 9L;
    private static final long EARLIER_ID = 8L;
    private static final long GRANT = 5L;
    private static final long OTHER_GRANT = 6L;
    private static final String TOPIC = "FAKE-TOPIC-5";
    private static final String OTHER_TOPIC = "FAKE-TOPIC-6";
    private static final int MIN_TOKEN_SECONDS = 300;
    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Instant USABLE_UNTIL = NOW.plusSeconds(1_800);
    private static final Duration WHOLE_CALL = Duration.ofSeconds(72);
    private static final Locale LOCALE = Locale.CANADA;
    private static final List<String> TARGETS = List.of("FAKE-TARGET-A", "FAKE-TARGET-B");
    private static final String JOINED_TARGETS = "FAKE-TARGET-A,FAKE-TARGET-B";
    private static final OneIdLaunchParameters PARAMETERS = new OneIdLaunchParameters(
            Map.of("cms", "https://cms.fake.example/cms", "PCOI_url", "https://pcoi.fake.example/viewlet",
                    "fhir_iss", "https://fhir.fake.example"),
            "FAKE-AUTHZ", List.of());
    private static final DhdrSettings SETTINGS = settings(TARGETS, DhdrSearchDefault.STANDARD);
    private static final DhdrAvailability AVAILABLE = DhdrAvailability.available(SETTINGS);
    private static final CmsEndpoint ENDPOINT = CmsEndpoint.of("https://cms.fake.example", "/cms");
    private static final PcoiViewletLaunch LAUNCH = PcoiViewletLaunch.of("https://pcoi.fake.example", "/viewlet",
            "https://pcoi.fake.example/viewlet?launch=FAKE-TOPIC-5");
    private static final DhdrSessionLimits LIMITS = new DhdrSessionLimits(900, NOW.plusSeconds(600), 60);
    private static final DhdrPatientIdentity IDENTITY = new DhdrPatientIdentity(List.of("FAKE-Ada"), "FAKE-Tester",
            "9999999999", "female", LocalDate.of(1980, 2, 29));
    private static final CmsUserContext USER = new CmsUserContext(PROVIDER, "UAO-FAKE", "FAKE Clinic",
            List.of("FAKE-Pat"), "FAKE-Doctor", CmsRealIdentity.without(CmsRealIdentity.Kind.ABSENT), null,
            CmsUserContext.ENGLISH);
    private static final DhdrSearchResult RESUMED = searchResult(DhdrSearchOutcome.RESULTS, 501L);
    private static final PcoiViewletMessage SUCCESS = message(List.of("PCOI_CONSENT_SUCCESS_02"), List.of(),
            List.of());

    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final DhdrConsentOverrideLoader loader = mock(DhdrConsentOverrideLoader.class);
    private final DhdrConsentOverridePersister persister = mock(DhdrConsentOverridePersister.class);
    private final DhdrViewletAttemptPersister attemptPersister = mock(DhdrViewletAttemptPersister.class);
    private final DhdrGatewayService gatewayService = mock(DhdrGatewayService.class);
    private final DhdrPatientIdentityLoader identityLoader = mock(DhdrPatientIdentityLoader.class);
    private final CmsUserContextLoader userContextLoader = mock(CmsUserContextLoader.class);
    private final CmsEndpointResolver cmsEndpointResolver = mock(CmsEndpointResolver.class);
    private final ContextManagementService contextManagement = mock(ContextManagementService.class);
    private final PcoiViewletLaunchResolver launchResolver = mock(PcoiViewletLaunchResolver.class);
    private final DhdrSearchService searchService = mock(DhdrSearchService.class);
    private final DhdrSessionLimitResolver limitResolver = mock(DhdrSessionLimitResolver.class);

    /** The decision rows as the stand-in persister holds them, by id. */
    private final Map<Long, DhdrConsentOverride> rows = new HashMap<>();

    private DhdrConnection connection;
    private DhdrConsentOverrideService service;

    @BeforeEach
    void setUp() {
        service = new DhdrConsentOverrideService(loader, persister, attemptPersister, gatewayService, identityLoader,
                userContextLoader, cmsEndpointResolver, contextManagement, launchResolver,
                new PcoiViewletMessageParser(), searchService, limitResolver, CLOCK);
        connection = ready(GRANT, USABLE_UNTIL);
        // A decision read again by number answers as the database would: the row as last written,
        // when it is this user's and this patient's. Tests that need another answer stub their own.
        when(loader.findOwned(anyLong(), anyString(), anyInt())).thenAnswer(call -> Optional
                .ofNullable(rows.get(call.<Long>getArgument(0)))
                .filter(row -> call.getArgument(1).equals(row.getProviderNo()))
                .filter(row -> row.getDemographicNo() != null
                        && row.getDemographicNo() == call.<Integer>getArgument(2)));
        when(gatewayService.connect(request)).thenReturn(connection);
        when(identityLoader.load(anyInt())).thenReturn(Optional.of(IDENTITY));
        when(cmsEndpointResolver.resolve(any(), any())).thenReturn(ENDPOINT);
        when(launchResolver.problem(any(), any())).thenReturn(Optional.empty());
        when(launchResolver.resolve(any(), any(), anyString())).thenReturn(LAUNCH);
        when(userContextLoader.load(anyString(), any(), any())).thenReturn(USER);
        when(limitResolver.resolve(request)).thenReturn(LIMITS);
        when(contextManagement.establishUserContext(any(), any())).thenReturn(acknowledged(CmsEvents.USER_LOGIN));
        when(contextManagement.closePatientOfAnotherModule(any(), anyString()))
                .thenReturn(CmsEventResult.notNeeded(CmsEvents.PATIENT_CLOSE, TOPIC));
        when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any()))
                .thenReturn(acknowledged(CmsEvents.PATIENT_OPEN));
        when(contextManagement.consentTargetChange(any(), anyString(), anyString(), anyInt()))
                .thenReturn(acknowledged(CmsEvents.CONSENT_TARGET_CHANGE));
        when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                .thenReturn(acknowledged(CmsEvents.PATIENT_CLOSE));
        when(searchService.today()).thenReturn(TODAY);
        when(searchService.search(any(), anyString(), any(), any())).thenReturn(RESUMED);
        standInForVersionedWrites();
    }

    // ------------------------------------------------------------------ decide

    @Nested
    @DisplayName("decide: the answer at the consent prompt")
    class Decide {

        @Test
        @DisplayName("should answer not found and write nothing when the search is not this user's blocked search")
        void shouldAnswerNotFound_whenSearchIsNotUsersBlockedSearch() {
            DhdrConsentStep step = decide(Decision.CONTINUE);

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            assertThat(step.status().httpStatus()).isEqualTo(404);
            assertThat(step.overrideId()).isNull();
            verify(loader).findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC);
            verify(loader, never()).findBySearch(anyLong());
            verifyNoInteractions(persister, gatewayService, contextManagement, searchService);
        }

        @ParameterizedTest
        @CsvSource({"REFUSE, REFUSED", "CANCEL, CANCELLED"})
        @DisplayName("should record Refuse and Cancel and answer recorded however old the search is")
        void shouldRecordDecision_whateverSearchAge(Decision decision, FinalOutcome expected) {
            DhdrTransactionLog search = searchIsBlocked(Duration.ofHours(3));
            DhdrConsentDecisionCommand command = decisionCommand(decision);

            DhdrConsentStep step = service.decide(request, PROVIDER, LOCALE, AVAILABLE, command);

            assertThat(step.status()).isEqualTo(Status.DECISION_RECORDED);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(decision);
            assertThat(step.finalOutcome()).isEqualTo(expected);
            verify(persister).recordDecision(command, PROVIDER, search, NOW);
            verifyNoInteractions(gatewayService, identityLoader, contextManagement, searchService);
        }

        @Test
        @DisplayName("should record nothing and answer too old when Continue comes more than fifteen minutes after the search")
        void shouldAnswerSearchTooOld_whenContinueComesTooLate() {
            searchIsBlocked(Duration.ofMinutes(15).plusSeconds(1));

            DhdrConsentStep step = decide(Decision.CONTINUE);

            assertThat(step.status()).isEqualTo(Status.SEARCH_TOO_OLD);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.overrideId()).isNull();
            verify(persister, never()).recordDecision(any(), anyString(), any(), any());
            verifyNoInteractions(gatewayService, contextManagement, searchService);
        }

        @Test
        @DisplayName("should measure a search's age from its start when it records no completion time")
        void shouldAnswerSearchTooOld_whenOnlyStartTimeIsTooOld() {
            DhdrTransactionLog search = searchIsBlocked(Duration.ofMinutes(16));
            search.setCompletedAt(null);

            DhdrConsentStep step = decide(Decision.CONTINUE);

            assertThat(step.status()).isEqualTo(Status.SEARCH_TOO_OLD);
            verify(persister, never()).recordDecision(any(), anyString(), any(), any());
        }

        @Test
        @DisplayName("should treat a search with no recorded time as too old for Continue")
        void shouldAnswerSearchTooOld_whenSearchHasNoTime() {
            DhdrTransactionLog search = searchIsBlocked(Duration.ofMinutes(1));
            search.setStartedAt(null);
            search.setCompletedAt(null);

            DhdrConsentStep step = decide(Decision.CONTINUE);

            assertThat(step.status()).isEqualTo(Status.SEARCH_TOO_OLD);
            verifyNoInteractions(persister, contextManagement);
        }

        @Test
        @DisplayName("should record Continue and begin the consent step when the search is exactly fifteen minutes old")
        void shouldBeginConsentStep_whenSearchIsExactlyFifteenMinutesOld() {
            DhdrTransactionLog search = searchIsBlocked(Duration.ofMinutes(15));
            DhdrConsentDecisionCommand command = decisionCommand(Decision.CONTINUE);

            DhdrConsentStep step = service.decide(request, PROVIDER, LOCALE, AVAILABLE, command);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            InOrder order = inOrder(persister, contextManagement);
            order.verify(persister).recordDecision(command, PROVIDER, search, NOW);
            order.verify(persister).beginContext(OVERRIDE_ID, 0L, GRANT, PROVIDER, NOW);
            order.verify(contextManagement).establishUserContext(any(CmsCallScope.class), eq(USER));
        }

        @Test
        @DisplayName("should answer a repeated Refuse with the decision already recorded")
        void shouldAnswerRecorded_whenSameRefuseIsPostedAgain() {
            searchIsBlocked(Duration.ofMinutes(2));
            existing(row(11L, Decision.REFUSE));

            DhdrConsentStep step = decide(Decision.REFUSE);

            assertThat(step.status()).isEqualTo(Status.DECISION_RECORDED);
            assertThat(step.overrideId()).isEqualTo(11L);
            assertThat(step.decision()).isEqualTo(Decision.REFUSE);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.REFUSED);
            verify(persister, never()).recordDecision(any(), anyString(), any(), any());
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should continue the first decision when Continue is posted twice")
        void shouldContinueFirstDecision_whenContinueIsPostedAgain() {
            searchIsBlocked(Duration.ofMinutes(2));
            existing(row(OVERRIDE_ID, Decision.CONTINUE));

            DhdrConsentStep step = decide(Decision.CONTINUE);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            verify(persister, never()).recordDecision(any(), anyString(), any(), any());
            verify(persister).beginContext(OVERRIDE_ID, 0L, GRANT, PROVIDER, NOW);
        }

        @ParameterizedTest
        @CsvSource({"REFUSE, CONTINUE", "CONTINUE, REFUSE", "CANCEL, REFUSE"})
        @DisplayName("should answer conflict and change nothing when a second decision differs from the first")
        void shouldAnswerConflict_whenSecondDecisionDiffers(Decision first, Decision second) {
            searchIsBlocked(Duration.ofMinutes(2));
            existing(row(OVERRIDE_ID, first));

            DhdrConsentStep step = decide(second);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(first);
            assertThat(step.finalOutcome()).isEqualTo(promptOutcome(first));
            verify(persister, never()).recordDecision(any(), anyString(), any(), any());
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should answer not found when the decision recorded for the search is another user's")
        void shouldAnswerNotFound_whenRecordedDecisionIsAnotherUsers() {
            searchIsBlocked(Duration.ofMinutes(2));
            DhdrConsentOverride foreign = row(OVERRIDE_ID, Decision.REFUSE);
            foreign.setProviderNo(OTHER_PROVIDER);
            existing(foreign);

            DhdrConsentStep step = decide(Decision.REFUSE);

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            assertThat(step.overrideId()).isNull();
            verify(persister, never()).recordDecision(any(), anyString(), any(), any());
        }

        @Test
        @DisplayName("should answer with the decision that won when the unique key refuses a second one")
        void shouldAnswerWithWinner_whenUniqueKeyRefusesSecondDecision() {
            searchIsBlocked(Duration.ofMinutes(2));
            DhdrConsentOverride winner = row(11L, Decision.REFUSE);
            when(loader.findBySearch(SEARCH_ID)).thenReturn(Optional.empty(), Optional.of(winner));
            doThrow(new DataIntegrityViolationException("FAKE uq_dhdr_override_search"))
                    .when(persister).recordDecision(any(), anyString(), any(), any());

            DhdrConsentStep step = decide(Decision.REFUSE);

            assertThat(step.status()).isEqualTo(Status.DECISION_RECORDED);
            assertThat(step.overrideId()).isEqualTo(11L);
            assertThat(step.decision()).isEqualTo(Decision.REFUSE);
            verify(loader, times(2)).findBySearch(SEARCH_ID);
        }

        @Test
        @DisplayName("should answer conflict when the decision that won the race differs from this one")
        void shouldAnswerConflict_whenRaceWinnerDiffers() {
            searchIsBlocked(Duration.ofMinutes(2));
            DhdrConsentOverride winner = row(11L, Decision.CONTINUE);
            when(loader.findBySearch(SEARCH_ID)).thenReturn(Optional.empty(), Optional.of(winner));
            doThrow(new DataIntegrityViolationException("FAKE uq_dhdr_override_search"))
                    .when(persister).recordDecision(any(), anyString(), any(), any());

            DhdrConsentStep step = decide(Decision.REFUSE);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.overrideId()).isEqualTo(11L);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should rethrow the write's failure when no decision won the race")
        void shouldRethrow_whenWriteFailsWithoutWinner() {
            searchIsBlocked(Duration.ofMinutes(2));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("FAKE failure");
            doThrow(failure).when(persister).recordDecision(any(), anyString(), any(), any());

            assertThatThrownBy(() -> decide(Decision.REFUSE)).isSameAs(failure);
        }
    }

    // ------------------------------------------------------------------ continueContext / proceed

    @Nested
    @DisplayName("continueContext: starting or retrying the consent step")
    class ConsentStep {

        @Test
        @DisplayName("should answer not found and touch nothing when the decision is not this user's and patient's")
        void shouldAnswerNotFound_whenDecisionIsNotOwned() {
            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            assertThat(step.overrideId()).isNull();
            verify(loader).findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC);
            verifyNoInteractions(persister, gatewayService, identityLoader, contextManagement);
        }

        @ParameterizedTest
        @CsvSource({"CONTINUE, WINDOW_LEFT", "CONTINUE, SUPERSEDED", "REFUSE, REFUSED"})
        @DisplayName("should never continue a finished decision")
        void shouldAnswerFinished_whenDecisionIsFinished(Decision decision, FinalOutcome outcome) {
            given(finished(row(OVERRIDE_ID, decision), outcome));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.decision()).isEqualTo(decision);
            assertThat(step.finalOutcome()).isEqualTo(outcome);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should record its own session as lapsed, its close not sent, when opened more than eight hours ago")
        void shouldCloseAsLapsed_whenOwnSessionIsOlderThanEightHours() {
            DhdrConsentOverride row = opened(State.VIEWLET_OPEN);
            row.setPatientOpenedAt(NOW.minus(Duration.ofHours(8)).minusSeconds(1));
            given(row);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.LAPSED);
            verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.LAPSED, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should not lapse a session opened exactly eight hours ago")
        void shouldReissueViewlet_whenOpenedExactlyEightHoursAgo() {
            DhdrConsentOverride row = opened(State.VIEWLET_READY);
            row.setPatientOpenedAt(NOW.minus(Duration.ofHours(8)));
            given(row);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
        }

        @Test
        @DisplayName("should close the decision as not started and name what is missing when DHDR is not set up")
        void shouldAnswerNotStarted_whenDhdrIsNotSetUp() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrAvailability notSetUp = DhdrAvailability.notSetUp(
                    List.of(DhdrAvailability.Missing.ENDPOINT_VALUE, DhdrAvailability.Missing.ONE_ID_STEP_UP),
                    SETTINGS);

            DhdrConsentStep step = continueStep(notSetUp, false);

            assertThat(step.status()).isEqualTo(Status.NOT_STARTED);
            assertThat(step.detail()).isEqualTo(DhdrConsentOverrideService.DETAIL_NOT_SET_UP);
            assertThat(step.missingItems()).containsExactly("ENDPOINT_VALUE", "ONE_ID_STEP_UP");
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.NOT_STARTED);
            verify(persister).close(OVERRIDE_ID, 0L, FinalOutcome.NOT_STARTED, CloseStatus.NOT_NEEDED, PROVIDER, NOW);
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConnection.State.class, names = {"CONNECT_REQUIRED", "AUTHORITY_PENDING"})
        @DisplayName("should close a step that never began as not started when there is no usable connection")
        void shouldCloseAsNotStarted_whenUnboundStepHasNoConnection(DhdrConnection.State state) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(gatewayService.connect(request)).thenReturn(DhdrConnection.unusable(state));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.valueOf(state.name()));
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.NOT_STARTED);
            verify(persister).close(OVERRIDE_ID, 0L, FinalOutcome.NOT_STARTED, CloseStatus.NOT_NEEDED, PROVIDER, NOW);
            verifyNoInteractions(identityLoader, contextManagement);
        }

        @Test
        @DisplayName("should send the owed close when a retried opened step finds the viewlet not set up")
        void shouldSendClose_whenOpenedStepFindsViewletNotSetUp() {
            given(opened(State.CONTEXT_PENDING));
            when(launchResolver.problem(any(), any()))
                    .thenReturn(Optional.of(PcoiViewletLaunch.Problem.ADDRESS_MISSING));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.NOT_STARTED);
            assertThat(step.detail()).isEqualTo(DhdrConsentOverrideService.DETAIL_VIEWLET_NOT_SET_UP);
            verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.NOT_STARTED, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(CmsCallScope.class), eq(TOPIC), any(),
                    eq(DEMOGRAPHIC), any());
            verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should record the close as not sent when a retried opened step finds the patient's data missing")
        void shouldNotSendClose_whenOpenedStepFindsPatientDataMissing() {
            given(opened(State.CONTEXT_PENDING));
            when(identityLoader.load(anyInt())).thenReturn(Optional.empty());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.NOT_STARTED);
            assertThat(step.detail()).isEqualTo(DhdrConsentOverrideService.DETAIL_PATIENT_DATA_MISSING);
            verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.NOT_STARTED, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verifyNoInteractions(contextManagement);
        }

        @Test
        @DisplayName("should close a begun session as connection changed, its close not sent, when the connection is gone")
        void shouldCloseAsConnectionChanged_whenBoundStepHasNoConnection() {
            given(opened(State.CONTEXT_PENDING));
            when(gatewayService.connect(request)).thenReturn(
                    DhdrConnection.unusable(DhdrConnection.State.CONNECT_REQUIRED));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONNECT_REQUIRED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONNECTION_CHANGED);
            verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.CONNECTION_CHANGED, CloseStatus.NOT_SENT,
                    PROVIDER, NOW);
            verifyNoInteractions(identityLoader, contextManagement);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("should close the session and answer 409 when the step comes back under another grant")
        void shouldCloseAsConnectionChanged_whenBoundToAnotherGrant(boolean patientOpened) {
            DhdrConsentOverride row = patientOpened ? opened(State.VIEWLET_OPEN) : bound();
            row.setGrantId(OTHER_GRANT);
            given(row);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONNECTION_CHANGED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONNECTION_CHANGED);
            verify(persister).close(OVERRIDE_ID, row.getVersion(), FinalOutcome.CONNECTION_CHANGED,
                    patientOpened ? CloseStatus.NOT_SENT : CloseStatus.NOT_NEEDED, PROVIDER, NOW);
            verifyNoInteractions(identityLoader, contextManagement);
        }

        @Test
        @DisplayName("should not start the sequence when the connection has less than the minimum time left")
        void shouldAnswerConnectionEnding_whenTooLittleTimeIsLeft() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(gatewayService.connect(request)).thenReturn(ready(GRANT, NOW.plusSeconds(MIN_TOKEN_SECONDS - 1)));

            DhdrConsentStep step = continueStep(false);

            assertNotStartedBeforeAnythingIsSent(step, DhdrConsentOverrideService.DETAIL_CONNECTION_ENDING);
            verifyNoInteractions(identityLoader);
        }

        @Test
        @DisplayName("should start the sequence when exactly the minimum time is left")
        void shouldBeginConsentStep_whenExactlyMinimumTimeIsLeft() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(gatewayService.connect(request)).thenReturn(ready(GRANT, NOW.plusSeconds(MIN_TOKEN_SECONDS)));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
        }

        @Test
        @DisplayName("should not ask for the minimum time again once the step is bound to its grant")
        void shouldReissueViewlet_whenBoundStepHasLittleTimeLeft() {
            given(opened(State.VIEWLET_READY));
            when(gatewayService.connect(request)).thenReturn(ready(GRANT, NOW.plusSeconds(60)));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.usableUntil()).isEqualTo(NOW.plusSeconds(60));
        }

        @Test
        @DisplayName("should name the patient's missing items and send nothing when the chart lacks them")
        void shouldAnswerPatientDataMissing_whenIdentityLacksItems() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(identityLoader.load(DEMOGRAPHIC)).thenReturn(Optional.of(new DhdrPatientIdentity(
                    List.of("FAKE-Ada"), "FAKE-Tester", "9999999999", null, null)));

            DhdrConsentStep step = continueStep(false);

            assertNotStartedBeforeAnythingIsSent(step, DhdrConsentOverrideService.DETAIL_PATIENT_DATA_MISSING,
                    "GENDER", "BIRTH_DATE");
            verify(cmsEndpointResolver, never()).resolve(any(), any());
        }

        @Test
        @DisplayName("should name the health card number and send nothing when the patient cannot be read")
        void shouldAnswerPatientDataMissing_whenIdentityIsAbsent() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(identityLoader.load(DEMOGRAPHIC)).thenReturn(Optional.empty());

            DhdrConsentStep step = continueStep(false);

            assertNotStartedBeforeAnythingIsSent(step, DhdrConsentOverrideService.DETAIL_PATIENT_DATA_MISSING,
                    "HEALTH_CARD_NUMBER");
        }

        @Test
        @DisplayName("should send nothing when the toolbar gives no usable Context Management address")
        void shouldAnswerCmsNotSetUp_whenEndpointIsUnusable() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(cmsEndpointResolver.resolve(any(), any()))
                    .thenReturn(CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_MISSING));

            DhdrConsentStep step = continueStep(false);

            assertNotStartedBeforeAnythingIsSent(step, DhdrConsentOverrideService.DETAIL_CMS_NOT_SET_UP,
                    "ADDRESS_MISSING");
            verify(cmsEndpointResolver).resolve("cms", PARAMETERS);
        }

        @Test
        @DisplayName("should send nothing when the viewlet could not be launched under this grant")
        void shouldAnswerViewletNotSetUp_whenLaunchHasProblem() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(launchResolver.problem(any(), any()))
                    .thenReturn(Optional.of(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED));

            DhdrConsentStep step = continueStep(false);

            assertNotStartedBeforeAnythingIsSent(step, DhdrConsentOverrideService.DETAIL_VIEWLET_NOT_SET_UP,
                    "ORIGIN_NOT_ALLOWED");
            verify(launchResolver).problem(SETTINGS, PARAMETERS);
        }

        @Test
        @DisplayName("should send nothing when no consent target has been entered")
        void shouldAnswerConsentTargetsMissing_whenNoTargetIsConfigured() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrAvailability noTargets = DhdrAvailability.available(settings(List.of(), DhdrSearchDefault.STANDARD));

            DhdrConsentStep step = continueStep(noTargets, false);

            assertNotStartedBeforeAnythingIsSent(step,
                    DhdrConsentOverrideService.DETAIL_CONSENT_TARGETS_MISSING);
        }

        @Test
        @DisplayName("should name the user's missing items and send nothing when the profile lacks them")
        void shouldAnswerUserDataMissing_whenUserContextLacksItems() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(userContextLoader.load(anyString(), any(), any())).thenReturn(new CmsUserContext(PROVIDER, null,
                    null, List.of("FAKE-Pat"), null, CmsRealIdentity.without(CmsRealIdentity.Kind.ABSENT), null,
                    CmsUserContext.ENGLISH));

            DhdrConsentStep step = continueStep(false);

            assertNotStartedBeforeAnythingIsSent(step, DhdrConsentOverrideService.DETAIL_USER_DATA_MISSING,
                    "ORGANIZATION", "PRACTITIONER_FAMILY_NAME");
            verify(userContextLoader).load(PROVIDER, connection.context(), LOCALE);
        }

        @Test
        @DisplayName("should answer conflict when the not-started close loses its version race")
        void shouldAnswerConflict_whenNotStartedCloseLosesRace() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(identityLoader.load(DEMOGRAPHIC)).thenReturn(Optional.empty());
            doThrow(new OptimisticLockException("FAKE stale row"))
                    .when(persister).close(anyLong(), anyLong(), any(), any(), anyString(), any());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            verifyNoInteractions(contextManagement);
        }

        @ParameterizedTest
        @EnumSource(value = State.class, names = {"VIEWLET_READY", "VIEWLET_OPEN"})
        @DisplayName("should give an issued viewlet its address again without sending any context event")
        void shouldReissueViewlet_whenViewletWasAlreadyIssued(State state) {
            given(opened(state));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.launch()).isEqualTo(LAUNCH);
            assertThat(step.usableUntil()).isEqualTo(USABLE_UNTIL);
            assertThat(step.limits()).isEqualTo(LIMITS);
            assertThat(step.supersededClose()).isNull();
            verify(launchResolver).resolve(SETTINGS, PARAMETERS, TOPIC);
            verifyNoInteractions(contextManagement);
            verify(loader, never()).findOpen(anyString());
            verify(persister, never()).markViewletReady(anyLong(), anyLong(), anyString(), any());
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
        }

        @Test
        @DisplayName("should answer conflict and send nothing when binding the step to its grant loses its race")
        void shouldAnswerConflict_whenBindingLosesRace() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            doReturn(Optional.empty()).when(persister).beginContext(anyLong(), anyLong(), anyLong(), anyString(),
                    any());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            verifyNoInteractions(contextManagement);
        }

        @Test
        @DisplayName("should answer finished, so the page reports a take-over, when binding loses its race to one")
        void shouldAnswerFinished_whenBindingLosesRaceToTakeOver() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            doAnswer(call -> {
                DhdrConsentOverride taken = copy(start);
                taken.setVersion(start.getVersion() + 1);
                rows.put(OVERRIDE_ID, finished(taken, FinalOutcome.SUPERSEDED));
                return Optional.empty();
            }).when(persister).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            verifyNoInteractions(contextManagement);
        }

        @Test
        @DisplayName("should answer finished when the not-started close loses its race to a take-over")
        void shouldAnswerFinished_whenNotStartedCloseLosesRaceToTakeOver() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(identityLoader.load(DEMOGRAPHIC)).thenReturn(Optional.empty());
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            doAnswer(call -> {
                DhdrConsentOverride taken = copy(start);
                taken.setVersion(start.getVersion() + 1);
                rows.put(OVERRIDE_ID, finished(taken, FinalOutcome.SUPERSEDED));
                throw new OptimisticLockException("FAKE stale row");
            }).when(persister).close(anyLong(), anyLong(), any(), any(), anyString(), any());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            verifyNoInteractions(contextManagement);
        }

        @Test
        @DisplayName("should offer the take-over, say when the other session began and send nothing")
        void shouldOfferTakeOver_whenAnotherSessionIsOpen() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride other = otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OTHER_SESSION_OPEN);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.otherStartedAt()).isEqualTo(other.getPatientOpenedAt());
            assertThat(step.otherOverrideId()).isEqualTo(OTHER_ID);
            verifyNoInteractions(contextManagement);
            verify(persister, never()).supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());
            verify(persister, never()).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
        }

        @Test
        @DisplayName("should close nothing and offer the session open now when a take-over names another session")
        void shouldOfferOpenSession_whenTakeOverNamesAnotherSession() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride other = otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));

            DhdrConsentStep step = takeOver(AVAILABLE, OTHER_ID + 1000);

            assertThat(step.status()).isEqualTo(Status.OTHER_SESSION_OPEN);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.otherOverrideId()).isEqualTo(OTHER_ID);
            assertThat(step.otherStartedAt()).isEqualTo(other.getPatientOpenedAt());
            assertThat(rows.get(OTHER_ID).getFinalOutcome()).isNull();
            verifyNoInteractions(contextManagement);
            verify(persister, never()).supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());
            verify(persister, never()).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should supersede the other session, send its close once under the shared grant, then run the sequence")
        void shouldCloseOtherSessionOnce_whenTakingOverUnderSameGrant() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            ArgumentCaptor<CmsPatientContext> closed = ArgumentCaptor.forClass(CmsPatientContext.class);

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            InOrder order = inOrder(persister, contextManagement);
            order.verify(persister).supersede(OTHER_ID, 2L, true, PROVIDER, NOW);
            order.verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC), closed.capture(),
                    eq(OTHER_DEMOGRAPHIC), eq(CmsAttempts.once(0)));
            order.verify(persister).recordCloseStatus(OTHER_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            order.verify(persister).beginContext(OVERRIDE_ID, 0L, GRANT, PROVIDER, NOW);
            order.verify(contextManagement).establishUserContext(any(CmsCallScope.class), eq(USER));
            order.verify(contextManagement).patientOpen(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.STANDARD));
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            assertThat(closed.getValue().resourceId())
                    .isEqualTo(CmsResourceIds.of(DhdrConsentOverrideService.PATIENT_RESOURCE, String.valueOf(OTHER_ID)));
            // The take-over itself recorded the close as being sent, so the superseded window,
            // which sends only a close recorded as not sent, leaves it alone meanwhile.
            assertThat(rows.get(OTHER_ID).getPatientCloseStatus()).isEqualTo(CloseStatus.FAILED.name());
        }

        @Test
        @DisplayName("should read the other session again and take it over when only its version moved first")
        void shouldRetryTakeOver_whenOtherSessionChangedWithoutFinishing() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride other = otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            DhdrConsentOverride moved = copy(other);
            moved.setVersion(3L);
            moved.setState(State.VIEWLET_OPEN.name());
            rows.put(OTHER_ID, moved);
            when(loader.findOpen(PROVIDER)).thenReturn(Optional.of(other), Optional.of(other), Optional.of(moved));

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            InOrder order = inOrder(persister);
            order.verify(persister).supersede(OTHER_ID, 2L, true, PROVIDER, NOW);
            order.verify(persister).supersede(OTHER_ID, 3L, true, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            assertThat(rows.get(OTHER_ID).getFinalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED.name());
        }

        @Test
        @DisplayName("should answer 409 and send nothing when another take-over superseded the other session first")
        void shouldAnswerConflict_whenAnotherTakeOverWonFirst() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride other = otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            DhdrConsentOverride takenByAnother = copy(other);
            takenByAnother.setVersion(3L);
            takenByAnother.setState(State.CLOSED.name());
            takenByAnother.setFinalOutcome(FinalOutcome.SUPERSEDED.name());
            takenByAnother.setOpenProviderNo(null);
            rows.put(OTHER_ID, takenByAnother);
            when(loader.findUsers(OTHER_ID, PROVIDER)).thenReturn(Optional.of(takenByAnother));

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            verify(persister, times(1)).supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());
            verifyNoInteractions(contextManagement);
            verify(persister, never()).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());
            assertThat(rows.get(OVERRIDE_ID).getFinalOutcome()).isNull();
            assertThat(start.getFinalOutcome()).isNull();
        }

        @Test
        @DisplayName("should offer the take-over again, send nothing and keep its own step open when every take-over loses")
        void shouldOfferTakeOverAgain_whenTakeOverKeepsLosingRace() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride other = otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            doReturn(Optional.empty()).when(persister).supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.OTHER_SESSION_OPEN);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.otherStartedAt()).isEqualTo(other.getPatientOpenedAt());
            verify(persister, times(DhdrConsentOverrideService.RACE_RETRIES + 1))
                    .supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());
            verifyNoInteractions(contextManagement);
            verify(persister, never()).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            assertThat(rows.get(OVERRIDE_ID).getFinalOutcome()).isNull();
            assertThat(start.getFinalOutcome()).isNull();
        }

        @Test
        @DisplayName("should go on with the new session when recording the taken-over close loses a race")
        void shouldContinueTakeOver_whenRecordingTakenOverCloseIsStale() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            doThrow(new OptimisticLockException("FAKE stale row")).when(persister)
                    .recordCloseStatus(OTHER_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(persister).beginContext(OVERRIDE_ID, 0L, GRANT, PROVIDER, NOW);
        }

        @Test
        @DisplayName("should record the taken-over close as not sent when the other session ran under another grant")
        void shouldNotSendOtherClose_whenOtherSessionRanUnderAnotherGrant() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            otherSessionOpen(OTHER_GRANT, NOW.minus(Duration.ofMinutes(10)));

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.NOT_SENT);
            verify(persister).supersede(OTHER_ID, 2L, false, PROVIDER, NOW);
            assertThat(rows.get(OTHER_ID).getPatientCloseStatus()).isEqualTo(CloseStatus.NOT_SENT.name());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(persister, never()).recordCloseStatus(anyLong(), any(), anyString(), any());
        }

        @ParameterizedTest
        @CsvSource({"REFUSED, 1", "NO_ANSWER, 1", "SERVICE_ERROR, 1"})
        @DisplayName("should record a taken-over close that failed, name it, and still run the new sequence")
        void shouldRecordFailedClose_whenTakenOverCloseIsNotAcknowledged(Outcome outcome, int attempts) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(answered(CmsEvents.PATIENT_CLOSE, outcome, attempts));

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.FAILED);
            verify(persister).recordCloseStatus(OTHER_ID, CloseStatus.FAILED, PROVIDER, NOW);
            verify(contextManagement).consentTargetChange(any(), eq(TOPIC), eq(JOINED_TARGETS), eq(DEMOGRAPHIC));
        }

        @Test
        @DisplayName("should record the taken-over close as not sent when the call could not be made")
        void shouldRecordNotSent_whenTakenOverCloseCouldNotBeSent() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(CmsEventResult.notSent(CmsEvents.PATIENT_CLOSE, Outcome.BUSY, TOPIC));

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.NOT_SENT);
            // The take-over recorded the close as being sent; what it then could not send replaces that.
            verify(persister).recordCloseStatus(OTHER_ID, CloseStatus.NOT_SENT, PROVIDER, NOW);
        }

        @Test
        @DisplayName("should record another session open for more than eight hours as lapsed and continue without an offer")
        void shouldCloseLapsedOtherSession_whenItWasOpenedMoreThanEightHoursAgo() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride lapsed = otherSessionOpen(GRANT, NOW.minus(Duration.ofHours(9)));
            when(loader.findOpen(PROVIDER)).thenReturn(Optional.of(lapsed), Optional.empty());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.supersededClose()).isNull();
            verify(persister).close(OTHER_ID, 2L, FinalOutcome.LAPSED, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verify(persister, never()).supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should not offer its own open session for take-over when the step is retried")
        void shouldRetrySequence_whenOwnSessionIsTheOpenOne() {
            DhdrConsentOverride own = given(opened(State.CONTEXT_PENDING));
            when(loader.findOpen(PROVIDER)).thenReturn(Optional.of(own));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            verify(persister, never()).supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any());
            verify(persister, never()).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());
            verify(persister).openPatient(OVERRIDE_ID, 3L, TOPIC, PROVIDER, NOW);
            verify(persister).markViewletReady(OVERRIDE_ID, 4L, PROVIDER, NOW);
        }
    }

    // ------------------------------------------------------------------ runSequence

    @Nested
    @DisplayName("runSequence: the context events before the viewlet")
    class ContextSequence {

        @Test
        @DisplayName("should send the user context, Patient-open and consent targets in order, then issue the viewlet")
        void shouldIssueViewlet_whenEveryEventIsAcknowledged() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.finalOutcome()).isNull();
            assertThat(step.launch()).isEqualTo(LAUNCH);
            assertThat(step.usableUntil()).isEqualTo(USABLE_UNTIL);
            assertThat(step.limits()).isEqualTo(LIMITS);
            assertThat(step.supersededClose()).isNull();
            InOrder order = inOrder(persister, contextManagement, launchResolver);
            order.verify(persister).beginContext(OVERRIDE_ID, 0L, GRANT, PROVIDER, NOW);
            order.verify(contextManagement).establishUserContext(any(CmsCallScope.class), eq(USER));
            order.verify(persister).openPatient(OVERRIDE_ID, 1L, TOPIC, PROVIDER, NOW);
            order.verify(contextManagement).patientOpen(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.STANDARD));
            order.verify(contextManagement).consentTargetChange(any(CmsCallScope.class), eq(TOPIC),
                    eq(JOINED_TARGETS), eq(DEMOGRAPHIC));
            order.verify(persister).markViewletReady(OVERRIDE_ID, 2L, PROVIDER, NOW);
            order.verify(launchResolver).resolve(SETTINGS, PARAMETERS, TOPIC);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            assertThat(rows.get(OVERRIDE_ID).getState()).isEqualTo(State.VIEWLET_READY.name());
        }

        @Test
        @DisplayName("should send no consent targets when the step was ended while Patient-open was on its way")
        void shouldSendNoTargets_whenStepEndedDuringPatientOpen() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride ended = copy(start);
            ended.setState(State.CLOSED.name());
            ended.setFinalOutcome(FinalOutcome.CONTEXT_ABANDONED.name());
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(ended));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONTEXT_ABANDONED);
            verify(contextManagement).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, never()).consentTargetChange(any(), anyString(), anyString(), anyInt());
            verify(persister, never()).markViewletReady(anyLong(), anyLong(), anyString(), any());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should send the step's own close once, as its superseded window would, when it was taken over"
                + " during Patient-open")
        void shouldSendOwnCloseOnce_whenTakenOverDuringPatientOpen() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                rows.put(OVERRIDE_ID, taken); // another browser took the step over meanwhile
                return acknowledged(CmsEvents.PATIENT_OPEN);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            InOrder order = inOrder(contextManagement, persister);
            order.verify(contextManagement).patientOpen(any(), eq(TOPIC), any(), eq(DEMOGRAPHIC), any());
            order.verify(persister).claimClose(OVERRIDE_ID, 4L, PROVIDER, NOW);
            order.verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.once(0)));
            order.verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, never()).consentTargetChange(any(), anyString(), anyString(), anyInt());
            verify(persister, never()).markViewletReady(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should send the step's own close once when it was taken over while its consent targets were sent")
        void shouldSendOwnCloseOnce_whenTakenOverDuringConsentTargets() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(start), Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            when(contextManagement.consentTargetChange(any(), anyString(), anyString(), anyInt())).thenAnswer(call -> {
                rows.put(OVERRIDE_ID, taken);
                return acknowledged(CmsEvents.CONSENT_TARGET_CHANGE);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(persister).claimClose(OVERRIDE_ID, 4L, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(launchResolver, never()).resolve(any(), any(), anyString());
        }

        @Test
        @DisplayName("should send the own close under the sequence's own scope, with the patient its open carried")
        void shouldSendOwnClose_underSequenceScope() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            ArgumentCaptor<CmsCallScope> openScope = ArgumentCaptor.forClass(CmsCallScope.class);
            ArgumentCaptor<CmsCallScope> closeScope = ArgumentCaptor.forClass(CmsCallScope.class);
            when(contextManagement.patientOpen(openScope.capture(), anyString(), any(), anyInt(), any()))
                    .thenAnswer(call -> {
                        rows.put(OVERRIDE_ID, taken);
                        return acknowledged(CmsEvents.PATIENT_OPEN);
                    });

            continueStep(false);

            verify(contextManagement).patientClose(closeScope.capture(), eq(TOPIC), any(), eq(DEMOGRAPHIC), any());
            assertThat(closeScope.getValue()).isSameAs(openScope.getValue());
            verify(gatewayService, times(1)).connect(request);
            verify(identityLoader, times(1)).load(DEMOGRAPHIC);
        }

        @Test
        @DisplayName("should leave the close to the page's report when the sequence has no time left for it")
        void shouldAnswerTakenOver_whenSequenceHasNoTimeLeftForClose() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            // Each call may take longer than the request's whole budget: after the first, none fits.
            OneIdLaunchContext context = connection.context();
            when(gatewayService.connect(request)).thenReturn(new DhdrConnection(DhdrConnection.State.READY, context,
                    "client-fake", Duration.ofSeconds(300)));
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                call.<CmsCallScope>getArgument(0).recordCall();
                rows.put(OVERRIDE_ID, taken);
                return acknowledged(CmsEvents.PATIENT_OPEN);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            verify(persister, never()).claimClose(anyLong(), anyLong(), anyString(), any());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            assertThat(rows.get(OVERRIDE_ID).getPatientCloseStatus()).isEqualTo(CloseStatus.NOT_SENT.name());
        }

        @Test
        @DisplayName("should give the claim back and leave the close to the page when the own close is not sent")
        void shouldReleaseClaim_whenOwnCloseIsNotSent() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                rows.put(OVERRIDE_ID, taken);
                return acknowledged(CmsEvents.PATIENT_OPEN);
            });
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(CmsEventResult.notSent(CmsEvents.PATIENT_CLOSE, Outcome.OUT_OF_TIME, TOPIC));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            verify(persister).releaseClose(OVERRIDE_ID, 5L, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verify(persister, never()).recordCloseStatus(anyLong(), any(), anyString(), any());
            assertThat(rows.get(OVERRIDE_ID).getPatientCloseStatus()).isEqualTo(CloseStatus.NOT_SENT.name());
        }

        @Test
        @DisplayName("should send the own close, with no call held back, when one more call still fits the budget")
        void shouldSendOwnClose_whenOneCallStillFits() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            // One call of 150 seconds fits what is left of the 240-second budget; two do not.
            OneIdLaunchContext context = connection.context();
            when(gatewayService.connect(request)).thenReturn(new DhdrConnection(DhdrConnection.State.READY, context,
                    "client-fake", Duration.ofSeconds(150)));
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                call.<CmsCallScope>getArgument(0).recordCall();
                rows.put(OVERRIDE_ID, taken);
                return acknowledged(CmsEvents.PATIENT_OPEN);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC), any(CmsPatientContext.class),
                    eq(DEMOGRAPHIC), eq(CmsAttempts.once(0)));
        }

        @Test
        @DisplayName("should send the step's own close when its consent targets went unanswered and it was taken over"
                + " meanwhile")
        void shouldSendOwnClose_whenTargetsGoUnansweredAfterTakeOver() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(start), Optional.of(start), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            when(contextManagement.consentTargetChange(any(), anyString(), anyString(), anyInt())).thenAnswer(call -> {
                rows.put(OVERRIDE_ID, taken); // another browser took the step over meanwhile
                return answered(CmsEvents.CONSENT_TARGET_CHANGE, Outcome.UNEXPECTED_REPLY, 1);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(persister).claimClose(OVERRIDE_ID, 4L, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(persister, never()).markViewletReady(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should answer finished when Patient-open was refused after the page had ended the step")
        void shouldAnswerFinished_whenPatientOpenIsRefusedAfterStepEnded() {
            DhdrConsentOverride start = given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride ended = finished(opened(State.CONTEXT_PENDING), FinalOutcome.CONTEXT_ABANDONED);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(start), Optional.of(ended));
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONTEXT_ABANDONED);
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, never()).consentTargetChange(any(), anyString(), anyString(), anyInt());
        }

        @Test
        @DisplayName("should send the close of a session opened before, when its open write finds it taken over")
        void shouldSendOwnClose_whenOpenWriteFindsStepTakenOver() {
            DhdrConsentOverride start = given(opened(State.CONTEXT_PENDING));
            start.setOpenProviderNo(PROVIDER);
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            when(contextManagement.establishUserContext(any(), any())).thenAnswer(call -> {
                rows.put(OVERRIDE_ID, taken); // another browser took the step over meanwhile
                return acknowledged(CmsEvents.USER_LOGIN);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(persister).claimClose(OVERRIDE_ID, 4L, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(), eq(TOPIC), any(), eq(DEMOGRAPHIC), any());
        }

        @Test
        @DisplayName("should answer finished when the open write finds the step ended by the page")
        void shouldAnswerFinished_whenOpenWriteFindsStepEnded() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            when(contextManagement.establishUserContext(any(), any())).thenAnswer(call -> {
                DhdrConsentOverride ended = copy(rows.get(OVERRIDE_ID));
                ended.setVersion(ended.getVersion() + 1);
                rows.put(OVERRIDE_ID, finished(ended, FinalOutcome.CONTEXT_ABANDONED));
                return acknowledged(CmsEvents.USER_LOGIN);
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONTEXT_ABANDONED);
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should send every event of the step under one grant, one address and one time budget")
        void shouldShareOneCallScope_forEveryEventOfStep() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            ArgumentCaptor<CmsCallScope> scopes = ArgumentCaptor.forClass(CmsCallScope.class);

            continueStep(false);

            verify(contextManagement).establishUserContext(scopes.capture(), eq(USER));
            verify(contextManagement).patientOpen(scopes.capture(), eq(TOPIC), any(), eq(DEMOGRAPHIC), any());
            verify(contextManagement).consentTargetChange(scopes.capture(), eq(TOPIC), eq(JOINED_TARGETS),
                    eq(DEMOGRAPHIC));
            CmsCallScope scope = scopes.getAllValues().get(0);
            assertThat(scopes.getAllValues()).allSatisfy(each -> assertThat(each).isSameAs(scope));
            assertThat(scope.request()).isSameAs(request);
            assertThat(scope.context().grantId()).isEqualTo(GRANT);
            assertThat(scope.providerNo()).isEqualTo(PROVIDER);
            assertThat(scope.clinicalObject()).isEqualTo("_rx");
            assertThat(scope.clinicalRights()).isEqualTo("r");
            assertThat(scope.endpoint()).isEqualTo(ENDPOINT);
            assertThat(scope.wholeCall()).isEqualTo(WHOLE_CALL);
            assertThat(scope.gatewayClientId()).isEqualTo("client-fake");
            assertThat(scope.budgetEndsAt()).isEqualTo(NOW.plus(DhdrTimeBudget.REQUEST_BUDGET));
            assertThat(scope.callsMade()).isZero();
        }

        @Test
        @DisplayName("should describe the patient by a digest of the decision number, never the chart number")
        void shouldSendPatientResource_forDecisionNumber() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            ArgumentCaptor<CmsPatientContext> patients = ArgumentCaptor.forClass(CmsPatientContext.class);

            continueStep(false);

            verify(contextManagement).patientOpen(any(), eq(TOPIC), patients.capture(), eq(DEMOGRAPHIC), any());
            CmsPatientContext patient = patients.getValue();
            assertThat(patient.resourceId()).isEqualTo(
                    CmsResourceIds.of(DhdrConsentOverrideService.PATIENT_RESOURCE, String.valueOf(OVERRIDE_ID)));
            assertThat(patient.resourceId()).isNotEqualTo(
                    CmsResourceIds.of(DhdrConsentOverrideService.PATIENT_RESOURCE, String.valueOf(DEMOGRAPHIC)));
            assertThat(patient.healthCardNumber()).isEqualTo("9999999999");
            assertThat(patient.givenNames()).containsExactly("FAKE-Ada");
            assertThat(patient.familyName()).isEqualTo("FAKE-Tester");
            assertThat(patient.gender()).isEqualTo("female");
            assertThat(patient.birthDate()).isEqualTo(LocalDate.of(1980, 2, 29));
        }

        @ParameterizedTest
        @EnumSource(value = CloseStatus.class, names = {"NOT_SENT", "FAILED"})
        @DisplayName("should close the earlier session under the grant once and retry Patient-open once when it is refused")
        void shouldRetryPatientOpenOnce_whenEarlierCloseIsOutstanding(CloseStatus earlierClose) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            earlierSession(earlierClose);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), eq(CmsAttempts.STANDARD)))
                    .thenReturn(answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1));
            ArgumentCaptor<CmsPatientContext> closed = ArgumentCaptor.forClass(CmsPatientContext.class);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.VIEWLET_READY);
            InOrder order = inOrder(persister, contextManagement);
            order.verify(contextManagement).patientOpen(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.STANDARD));
            order.verify(persister).claimClose(EARLIER_ID, 4L, PROVIDER, NOW);
            order.verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC), closed.capture(),
                    eq(OTHER_DEMOGRAPHIC), eq(CmsAttempts.once(1)));
            order.verify(persister).recordCloseStatus(EARLIER_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            order.verify(contextManagement).patientOpen(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.once(0)));
            order.verify(contextManagement).consentTargetChange(any(CmsCallScope.class), eq(TOPIC),
                    eq(JOINED_TARGETS), eq(DEMOGRAPHIC));
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(loader).findLatestOpenedUnder(GRANT, PROVIDER, OVERRIDE_ID);
            assertThat(closed.getValue().resourceId()).isEqualTo(
                    CmsResourceIds.of(DhdrConsentOverrideService.PATIENT_RESOURCE, String.valueOf(EARLIER_ID)));
        }

        @Test
        @DisplayName("should answer Patient-open refused and keep the decision open when the retried open is refused too")
        void shouldAnswerPatientOpenRefused_whenRetriedOpenIsRefused() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            earlierSession(CloseStatus.NOT_SENT);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), eq(CmsAttempts.STANDARD)))
                    .thenReturn(answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1));
            CmsEventResult refusedAgain = answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1)
                    .withAttempts(1, "evt-second");
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), eq(CmsAttempts.once(0))))
                    .thenReturn(refusedAgain);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.PATIENT_OPEN_REFUSED);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.failedEvent()).isEqualTo(refusedAgain);
            assertThat(step.finalOutcome()).isNull();
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, times(2)).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, never()).consentTargetChange(any(), anyString(), anyString(), anyInt());
            verify(persister, never()).markViewletReady(anyLong(), anyLong(), anyString(), any());
            verify(persister, never()).close(eq(OVERRIDE_ID), anyLong(), any(), any(), anyString(), any());
        }

        @Test
        @DisplayName("should answer Patient-open refused without a retry when no earlier session needs closing")
        void shouldAnswerPatientOpenRefused_whenNoEarlierSessionNeedsClosing() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            CmsEventResult refused = answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenReturn(refused);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.PATIENT_OPEN_REFUSED);
            assertThat(step.failedEvent()).isEqualTo(refused);
            verify(contextManagement, times(1)).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(persister, never()).claimClose(anyLong(), anyLong(), anyString(), any());
        }

        @ParameterizedTest
        @EnumSource(value = CloseStatus.class, names = {"ACKNOWLEDGED", "NOT_NEEDED"})
        @DisplayName("should not resend an earlier close that is not outstanding")
        void shouldAnswerPatientOpenRefused_whenEarlierCloseIsNotOutstanding(CloseStatus earlierClose) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            earlierSession(earlierClose);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.PATIENT_OPEN_REFUSED);
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, times(1)).patientOpen(any(), anyString(), any(), anyInt(), any());
        }

        @ParameterizedTest
        @EnumSource(value = CloseStatus.class, names = {"NOT_SENT", "FAILED"})
        @DisplayName("should not retry Patient-open, and give the claim back, when the budget left no room for the earlier close")
        void shouldAnswerPatientOpenRefused_whenEarlierCloseCouldNotBeSent(CloseStatus earlierClose) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            earlierSession(earlierClose);
            CmsEventResult refused = answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenReturn(refused);
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(CmsEventResult.notSent(CmsEvents.PATIENT_CLOSE, Outcome.OUT_OF_TIME, TOPIC));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.PATIENT_OPEN_REFUSED);
            assertThat(step.failedEvent()).isEqualTo(refused);
            verify(contextManagement, times(1)).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(persister, never()).recordCloseStatus(anyLong(), any(), anyString(), any());
            verify(persister).releaseClose(EARLIER_ID, 5L, earlierClose, PROVIDER, NOW);
            assertThat(rows.get(EARLIER_ID).getPatientCloseStatus()).isEqualTo(earlierClose.name());
        }

        @Test
        @DisplayName("should not claim the earlier close when the budget has room for one more call but not two")
        void shouldNotClaimEarlierClose_whenBudgetHasNoRoomForBoth() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            earlierSession(CloseStatus.NOT_SENT);
            // One call of 150 seconds fits what is left of the 240-second budget; the close and the
            // second Patient-open after it do not.
            OneIdLaunchContext context = connection.context();
            when(gatewayService.connect(request)).thenReturn(new DhdrConnection(DhdrConnection.State.READY, context,
                    "client-fake", Duration.ofSeconds(150)));
            CmsEventResult refused = answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                call.<CmsCallScope>getArgument(0).recordCall();
                return refused;
            });

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.PATIENT_OPEN_REFUSED);
            assertThat(step.failedEvent()).isEqualTo(refused);
            verify(persister, never()).claimClose(anyLong(), anyLong(), anyString(), any());
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(contextManagement, times(1)).patientOpen(any(), anyString(), any(), anyInt(), any());
            assertThat(rows.get(EARLIER_ID).getPatientCloseStatus()).isEqualTo(CloseStatus.NOT_SENT.name());
        }

        @Test
        @DisplayName("should record the earlier close as on its way while it is sent")
        void shouldMarkEarlierCloseOnItsWay_whenClaimed() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            earlierSession(CloseStatus.NOT_SENT);
            when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(), eq(CmsAttempts.STANDARD)))
                    .thenReturn(answered(CmsEvents.PATIENT_OPEN, Outcome.REFUSED, 1));
            AtomicReference<String> whileSent = new AtomicReference<>();
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                whileSent.set(rows.get(EARLIER_ID).getPatientCloseStatus());
                return acknowledged(CmsEvents.PATIENT_CLOSE);
            });

            continueStep(false);

            assertThat(whileSent.get()).isEqualTo(CloseStatus.FAILED.name());
            verify(persister).recordCloseStatus(EARLIER_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(persister, never()).releaseClose(anyLong(), anyLong(), any(), anyString(), any());
        }

        @ParameterizedTest
        @CsvSource({
                "OH.userLogin, NO_ANSWER, 3",
                "Patient-open, SERVICE_ERROR, 3",
                "Patient-open, UNAUTHORIZED, 1",
                "OH.consentTargetChange, UNEXPECTED_REPLY, 1"})
        @DisplayName("should answer context failed and keep the decision open when an event is not acknowledged")
        void shouldAnswerContextFailed_whenEventIsNotAcknowledged(String event, Outcome outcome, int attempts) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            CmsEventResult failure = answered(event, outcome, attempts);
            failAt(event, failure);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONTEXT_FAILED);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.finalOutcome()).isNull();
            assertThat(step.failedEvent()).isEqualTo(failure);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verify(persister, never()).markViewletReady(anyLong(), anyLong(), anyString(), any());
            verify(launchResolver, never()).resolve(any(), any(), anyString());
        }

        @Test
        @DisplayName("should stop at the user context and send no patient when the user context fails")
        void shouldSendNoPatient_whenUserContextFails() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            failAt(CmsEvents.USER_LOGIN, answered(CmsEvents.USER_LOGIN, Outcome.NO_ANSWER, 3));

            continueStep(false);

            verify(persister, never()).openPatient(anyLong(), anyLong(), anyString(), anyString(), any());
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should close the patient eConsult or OLIS left open before this patient is opened")
        void shouldCloseOtherModulesPatient_beforePatientOpen() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));

            assertThat(continueStep(false).status()).isEqualTo(Status.VIEWLET_READY);

            InOrder order = inOrder(contextManagement);
            order.verify(contextManagement).closePatientOfAnotherModule(any(CmsCallScope.class), eq(TOPIC));
            order.verify(contextManagement).patientOpen(any(), eq(TOPIC), any(), eq(DEMOGRAPHIC), any());
        }

        @Test
        @DisplayName("should open no patient and offer another try when the other module's close gets no answer")
        void shouldAnswerContextFailed_whenOtherModulesPatientStaysOpen() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            CmsEventResult unanswered = answered(CmsEvents.PATIENT_CLOSE, Outcome.NO_ANSWER, 2);
            when(contextManagement.closePatientOfAnotherModule(any(), anyString())).thenReturn(unanswered);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONTEXT_FAILED);
            assertThat(step.failedEvent()).isEqualTo(unanswered);
            assertThat(step.finalOutcome()).isNull();
            verify(persister, never()).openPatient(anyLong(), anyLong(), anyString(), anyString(), any());
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should close the session as connection changed when an event reports another grant")
        void shouldCloseAsConnectionChanged_whenEventReportsAnotherGrant() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            CmsEventResult changed = CmsEventResult.notSent(CmsEvents.PATIENT_OPEN, Outcome.CONNECTION_CHANGED,
                    TOPIC);
            failAt(CmsEvents.PATIENT_OPEN, changed);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONNECTION_CHANGED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONNECTION_CHANGED);
            assertThat(step.failedEvent()).isEqualTo(changed);
            verify(persister).close(OVERRIDE_ID, 2L, FinalOutcome.CONNECTION_CHANGED, CloseStatus.NOT_SENT,
                    PROVIDER, NOW);
            verify(contextManagement, never()).consentTargetChange(any(), anyString(), anyString(), anyInt());
        }

        @ParameterizedTest
        @CsvSource({
                "OH.userLogin, PRACTITIONER_FAMILY_NAME, USER_DATA_MISSING, 1, NOT_NEEDED, false",
                "Patient-open, GENDER, PATIENT_DATA_MISSING, 2, NOT_SENT, false",
                "OH.consentTargetChange, consentTarget, CONSENT_TARGETS_MISSING, 2, NOT_SENT, true"})
        @DisplayName("should close the decision as not started, name the missing item, and close an opened patient")
        void shouldCloseAsNotStarted_whenEventFindsDataMissing(String event, String item, String detail,
                long version, CloseStatus closeStatus, boolean closeSent) {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            CmsEventResult missing = CmsEventResult.missingData(event, TOPIC, List.of(item));
            failAt(event, missing);

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.NOT_STARTED);
            assertThat(step.detail()).isEqualTo(detail);
            assertThat(step.missingItems()).containsExactly(item);
            assertThat(step.failedEvent()).isEqualTo(missing);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.NOT_STARTED);
            verify(persister).close(OVERRIDE_ID, version, FinalOutcome.NOT_STARTED, closeStatus, PROVIDER, NOW);
            if (closeSent) {
                // The Patient-open was acknowledged, so its close goes out (CM06.03).
                verify(contextManagement, times(1)).patientClose(any(CmsCallScope.class), eq(TOPIC), any(),
                        eq(DEMOGRAPHIC), any());
                verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            } else {
                verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
                verify(persister, never()).recordCloseStatus(anyLong(), any(), anyString(), any());
            }
        }

        @Test
        @DisplayName("should send the close when the viewlet address cannot be made after every event was acknowledged")
        void shouldSendClose_whenLaunchUnusableAfterContextAcknowledged() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            when(launchResolver.resolve(any(), any(), anyString()))
                    .thenReturn(PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED));

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.NOT_STARTED);
            assertThat(step.detail()).isEqualTo(DhdrConsentOverrideService.DETAIL_VIEWLET_NOT_SET_UP);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.NOT_STARTED);
            InOrder order = inOrder(persister, contextManagement);
            order.verify(persister).markViewletReady(eq(OVERRIDE_ID), anyLong(), eq(PROVIDER), any());
            order.verify(persister).close(eq(OVERRIDE_ID), anyLong(), eq(FinalOutcome.NOT_STARTED),
                    eq(CloseStatus.NOT_SENT), eq(PROVIDER), any());
            order.verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC), any(), eq(DEMOGRAPHIC),
                    any());
            order.verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
        }

        @Test
        @DisplayName("should offer the take-over when another request opened a session at the same moment")
        void shouldOfferTakeOver_whenAnotherRequestOpensSessionAtSameMoment() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DhdrConsentOverride other = otherSessionOpen(GRANT, NOW.minusSeconds(1));
            when(loader.findOpen(PROVIDER)).thenReturn(Optional.empty(), Optional.empty(), Optional.of(other));
            doThrow(new DataIntegrityViolationException("FAKE uq_dhdr_override_open"))
                    .when(persister).openPatient(anyLong(), anyLong(), anyString(), anyString(), any());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.OTHER_SESSION_OPEN);
            assertThat(step.otherStartedAt()).isEqualTo(other.getPatientOpenedAt());
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
        }

        @Test
        @DisplayName("should rethrow the open write's failure when no other session is open")
        void shouldRethrow_whenOpenWriteFailsWithoutOtherSession() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("FAKE failure");
            doThrow(failure).when(persister).openPatient(anyLong(), anyLong(), anyString(), anyString(), any());

            assertThatThrownBy(() -> continueStep(false)).isSameAs(failure);
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should answer conflict and send no Patient-open when the open write loses its version race")
        void shouldAnswerConflict_whenOpenWriteLosesVersionRace() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            doThrow(new OptimisticLockingFailureException("FAKE stale row"))
                    .when(persister).openPatient(anyLong(), anyLong(), anyString(), anyString(), any());

            DhdrConsentStep step = continueStep(false);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            verify(contextManagement, never()).patientOpen(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should still name the taken-over close when the new sequence then fails")
        void shouldCarrySupersededClose_whenSequenceFailsAfterTakeOver() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));
            otherSessionOpen(GRANT, NOW.minus(Duration.ofMinutes(10)));
            failAt(CmsEvents.USER_LOGIN, answered(CmsEvents.USER_LOGIN, Outcome.NO_ANSWER, 3));

            DhdrConsentStep step = continueStep(true);

            assertThat(step.status()).isEqualTo(Status.CONTEXT_FAILED);
            assertThat(step.supersededClose()).isEqualTo(CloseStatus.ACKNOWLEDGED);
        }
    }

    // ------------------------------------------------------------------ recordAttempt

    @Nested
    @DisplayName("recordAttempt: one attempt to load the viewlet")
    class ViewletAttempt {

        @Test
        @DisplayName("should answer not found and record nothing for another user's decision")
        void shouldAnswerNotFound_whenDecisionIsNotOwned() {
            DhdrConsentStep step = service.recordAttempt(PROVIDER, attemptCommand(AttemptStatus.LOADED));

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            verifyNoInteractions(attemptPersister, persister, gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should answer finished and record nothing for a finished decision")
        void shouldAnswerFinished_whenDecisionIsFinished() {
            given(finished(opened(State.VIEWLET_OPEN), FinalOutcome.WINDOW_LEFT));

            DhdrConsentStep step = service.recordAttempt(PROVIDER, attemptCommand(AttemptStatus.LOADED));

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.WINDOW_LEFT);
            verifyNoInteractions(attemptPersister);
        }

        @Test
        @DisplayName("should still record a block on the attempt that loaded when the ending was recorded first")
        void shouldRecordBlockOnLoadedAttempt_whenBlockArrivesAfterEnding() {
            given(finished(opened(State.VIEWLET_OPEN), FinalOutcome.OVERRIDE_REPORTED));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.BLOCKED);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, command);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            verify(attemptPersister).blockAfterLoad(command, PROVIDER, NOW);
            verifyNoMoreInteractions(attemptPersister);
            verify(persister, never()).markViewletOpen(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should answer finished all the same when a late block cannot be recorded")
        void shouldAnswerFinished_whenLateBlockWriteFails() {
            given(finished(opened(State.VIEWLET_OPEN), FinalOutcome.OVERRIDE_REPORTED));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.BLOCKED);
            doThrow(new IllegalStateException("FAKE write failure"))
                    .when(attemptPersister).blockAfterLoad(command, PROVIDER, NOW);

            assertThat(service.recordAttempt(PROVIDER, command).status()).isEqualTo(Status.FINISHED);
        }

        @ParameterizedTest
        @EnumSource(value = AttemptStatus.class, names = {"FAILED", "BLOCKED"})
        @DisplayName("should still record the third failed load when its ending reached CARLOS first")
        void shouldRecordLateFailedLoad_whenDecisionEndedAsNotLoaded(AttemptStatus status) {
            given(finished(opened(State.VIEWLET_READY), FinalOutcome.VIEWLET_NOT_LOADED));
            DhdrViewletAttemptCommand command = attemptCommand(status);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, command);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.VIEWLET_NOT_LOADED);
            verify(attemptPersister).record(command, PROVIDER, NOW);
            verifyNoMoreInteractions(attemptPersister);
            verify(persister, never()).markViewletOpen(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should keep the first record of a late failed load that was already recorded")
        void shouldNotRecordLateFailedLoadTwice_whenAlreadyRecorded() {
            given(finished(opened(State.VIEWLET_READY), FinalOutcome.VIEWLET_NOT_LOADED));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.FAILED);
            when(loader.attemptRecorded(OVERRIDE_ID, command.attemptNo())).thenReturn(true);

            assertThat(service.recordAttempt(PROVIDER, command).status()).isEqualTo(Status.FINISHED);

            verifyNoInteractions(attemptPersister);
        }

        @Test
        @DisplayName("should record no failed load for a decision that ended any other way")
        void shouldNotRecordLateFailedLoad_whenDecisionEndedOtherwise() {
            given(finished(opened(State.VIEWLET_OPEN), FinalOutcome.WINDOW_LEFT));

            assertThat(service.recordAttempt(PROVIDER, attemptCommand(AttemptStatus.FAILED)).status())
                    .isEqualTo(Status.FINISHED);

            verifyNoInteractions(attemptPersister);
        }

        @Test
        @DisplayName("should answer finished all the same when a late failed load cannot be recorded")
        void shouldAnswerFinished_whenLateFailedLoadWriteFails() {
            given(finished(opened(State.VIEWLET_READY), FinalOutcome.VIEWLET_NOT_LOADED));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.BLOCKED);
            doThrow(new IllegalStateException("FAKE write failure"))
                    .when(attemptPersister).record(command, PROVIDER, NOW);

            assertThat(service.recordAttempt(PROVIDER, command).status()).isEqualTo(Status.FINISHED);
        }

        @ParameterizedTest
        @EnumSource(value = State.class, names = {"RECORDED", "CONTEXT_PENDING"})
        @DisplayName("should answer conflict and record nothing when no viewlet address was issued")
        void shouldAnswerConflict_whenViewletWasNotIssued(State state) {
            DhdrConsentOverride row = bound();
            row.setState(state.name());
            given(row);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, attemptCommand(AttemptStatus.LOADED));

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            verifyNoInteractions(attemptPersister);
        }

        @Test
        @DisplayName("should record a load and mark the viewlet open when it was ready")
        void shouldMarkViewletOpen_whenLoadIsReportedFromReady() {
            given(opened(State.VIEWLET_READY));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.LOADED);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, command);

            assertThat(step.status()).isEqualTo(Status.ATTEMPT_RECORDED);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            InOrder order = inOrder(attemptPersister, persister);
            order.verify(attemptPersister).record(command, PROVIDER, NOW);
            order.verify(persister).markViewletOpen(OVERRIDE_ID, 3L, PROVIDER, NOW);
            assertThat(rows.get(OVERRIDE_ID).getState()).isEqualTo(State.VIEWLET_OPEN.name());
            verifyNoInteractions(gatewayService, contextManagement);
        }

        @ParameterizedTest
        @EnumSource(value = AttemptStatus.class, names = {"FAILED", "BLOCKED"})
        @DisplayName("should record a failed or blocked load without marking the viewlet open")
        void shouldRecordAttemptOnly_whenLoadFailed(AttemptStatus status) {
            given(opened(State.VIEWLET_READY));
            DhdrViewletAttemptCommand command = attemptCommand(status);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, command);

            assertThat(step.status()).isEqualTo(Status.ATTEMPT_RECORDED);
            verify(attemptPersister).record(command, PROVIDER, NOW);
            verify(persister, never()).markViewletOpen(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should not mark an already open viewlet open again")
        void shouldRecordAttemptOnly_whenViewletIsAlreadyOpen() {
            given(opened(State.VIEWLET_OPEN));

            DhdrConsentStep step = service.recordAttempt(PROVIDER, attemptCommand(AttemptStatus.LOADED));

            assertThat(step.status()).isEqualTo(Status.ATTEMPT_RECORDED);
            verify(persister, never()).markViewletOpen(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should answer recorded when the page reports the same attempt twice")
        void shouldTolerateDuplicate_whenAttemptIsAlreadyRecorded() {
            given(opened(State.VIEWLET_READY));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.LOADED);
            doThrow(new DataIntegrityViolationException("FAKE uq_dhdr_viewlet_attempt"))
                    .when(attemptPersister).record(command, PROVIDER, NOW);
            when(loader.attemptRecorded(OVERRIDE_ID, 1)).thenReturn(true);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, command);

            assertThat(step.status()).isEqualTo(Status.ATTEMPT_RECORDED);
            verify(loader).attemptRecorded(OVERRIDE_ID, 1);
            verify(attemptPersister, never()).blockAfterLoad(any(), anyString(), any());
        }

        @Test
        @DisplayName("should record a block on the attempt that loaded when the viewlet later goes to a refused origin")
        void shouldRecordBlockOnLoadedAttempt_whenBlockedAfterLoad() {
            given(opened(State.VIEWLET_OPEN));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.BLOCKED);
            doThrow(new DataIntegrityViolationException("FAKE uq_dhdr_viewlet_attempt"))
                    .when(attemptPersister).record(command, PROVIDER, NOW);
            when(loader.attemptRecorded(OVERRIDE_ID, 1)).thenReturn(true);

            DhdrConsentStep step = service.recordAttempt(PROVIDER, command);

            assertThat(step.status()).isEqualTo(Status.ATTEMPT_RECORDED);
            verify(attemptPersister).blockAfterLoad(command, PROVIDER, NOW);
        }

        @Test
        @DisplayName("should rethrow the write's failure when the attempt was not recorded after all")
        void shouldRethrow_whenAttemptWriteFailsWithoutRow() {
            given(opened(State.VIEWLET_READY));
            DhdrViewletAttemptCommand command = attemptCommand(AttemptStatus.LOADED);
            DataIntegrityViolationException failure = new DataIntegrityViolationException("FAKE failure");
            doThrow(failure).when(attemptPersister).record(command, PROVIDER, NOW);

            assertThatThrownBy(() -> service.recordAttempt(PROVIDER, command)).isSameAs(failure);
            verify(persister, never()).markViewletOpen(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should answer recorded when marking the viewlet open loses its version race")
        void shouldAnswerRecorded_whenMarkOpenLosesRace() {
            given(opened(State.VIEWLET_READY));
            doThrow(new OptimisticLockException("FAKE stale row"))
                    .when(persister).markViewletOpen(anyLong(), anyLong(), anyString(), any());

            DhdrConsentStep step = service.recordAttempt(PROVIDER, attemptCommand(AttemptStatus.LOADED));

            assertThat(step.status()).isEqualTo(Status.ATTEMPT_RECORDED);
        }
    }

    // ------------------------------------------------------------------ recordOutcome

    @Nested
    @DisplayName("recordOutcome: how the consent session ended")
    class ViewletOutcome {

        @Test
        @DisplayName("should answer not found and touch nothing for another user's decision")
        void shouldAnswerNotFound_whenDecisionIsNotOwned() {
            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            verifyNoInteractions(persister, attemptPersister, gatewayService, contextManagement, searchService);
        }

        @Test
        @DisplayName("should answer finished and send nothing for a decision that already ended")
        void shouldAnswerFinished_whenDecisionIsFinished() {
            given(finished(opened(State.VIEWLET_OPEN), FinalOutcome.WINDOW_LEFT));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.WINDOW_LEFT);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verifyNoInteractions(attemptPersister, gatewayService, contextManagement, searchService);
        }

        @ParameterizedTest
        @CsvSource({"CONTEXT_PENDING, MESSAGE", "CONTEXT_PENDING, CLOSED_NO_MESSAGE", "CONTEXT_PENDING, NOT_LOADED",
                "RECORDED, MESSAGE"})
        @DisplayName("should refuse a viewlet result for a step whose viewlet was never issued, and search nothing")
        void shouldAnswerConflict_whenViewletNeverIssued(State state, Ending ending) {
            DhdrConsentOverride row = state == State.RECORDED ? row(OVERRIDE_ID, Decision.CONTINUE)
                    : opened(State.CONTEXT_PENDING);
            given(row);

            DhdrConsentStep step = reportOutcome(ending, ending == Ending.MESSAGE ? SUCCESS : PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verifyNoInteractions(attemptPersister, gatewayService, contextManagement, searchService);
        }

        @Test
        @DisplayName("should take another ending reported after a take-over as the superseded window's report")
        void shouldSendOwnClose_whenSupersededWindowReportsOtherEnding() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(step.search()).isNull();
            verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verify(attemptPersister).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);
            verifyNoMoreInteractions(attemptPersister);
            verifyNoInteractions(searchService);
        }

        @Test
        @DisplayName("should answer conflict and change nothing when an open decision says it was taken over")
        void shouldAnswerConflict_whenOpenDecisionReportsSuperseded() {
            given(opened(State.VIEWLET_OPEN));

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.CONFLICT);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verifyNoInteractions(attemptPersister, gatewayService, contextManagement, searchService);
        }

        @Test
        @DisplayName("should send a superseded session's own close once when it is the latest under this request's grant")
        void shouldSendOwnClose_whenSupersededWindowReportsUnderSameGrant() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(step.message()).isEqualTo(PcoiViewletMessage.NONE);
            assertThat(step.search()).isNull();
            InOrder order = inOrder(persister, contextManagement);
            order.verify(persister).claimClose(OVERRIDE_ID, 4L, PROVIDER, NOW);
            order.verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.once(0)));
            order.verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(persister, never()).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verify(attemptPersister).complete(OVERRIDE_ID, PcoiViewletMessage.NONE, PROVIDER, NOW);
            verifyNoMoreInteractions(attemptPersister);
            verifyNoInteractions(searchService);
        }

        @ParameterizedTest
        @EnumSource(value = CloseStatus.class, names = {"ACKNOWLEDGED", "FAILED", "NOT_NEEDED"})
        @DisplayName("should change nothing and say nothing of a close the take-over sent or that was not needed")
        void shouldChangeNothing_whenSupersededCloseIsNotOutstanding(CloseStatus closeStatus) {
            given(supersededRow(closeStatus));

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isNull();
            verifyNoInteractions(gatewayService, contextManagement, searchService);
            verify(persister, never()).claimClose(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should change nothing for a superseded session when this request runs under another grant")
        void shouldChangeNothing_whenSupersededWindowReportsUnderAnotherGrant() {
            given(supersededRow(CloseStatus.NOT_SENT));
            when(gatewayService.connect(request)).thenReturn(ready(OTHER_GRANT, USABLE_UNTIL));

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            verify(persister, never()).claimClose(anyLong(), anyLong(), anyString(), any());
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should change nothing for a superseded session when the connection can no longer be used")
        void shouldChangeNothing_whenSupersededWindowHasNoConnection() {
            given(supersededRow(CloseStatus.NOT_SENT));
            when(gatewayService.connect(request)).thenReturn(
                    DhdrConnection.unusable(DhdrConnection.State.CONNECT_REQUIRED));

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should change nothing when a later session was opened under the grant since")
        void shouldChangeNothing_whenSupersededSessionIsNotLatestUnderGrant() {
            given(supersededRow(CloseStatus.NOT_SENT));
            DhdrConsentOverride later = opened(State.VIEWLET_OPEN);
            later.setId(12L);
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(later));

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            verify(persister, never()).claimClose(anyLong(), anyLong(), anyString(), any());
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should send nothing and say nothing of the close when another request's claim is on its way")
        void shouldChangeNothing_whenSupersededCloseClaimIsLost() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            // Another report claimed the close after this one read the row, and is sending it.
            DhdrConsentOverride onItsWay = copy(row);
            onItsWay.setPatientCloseStatus(CloseStatus.FAILED.name());
            onItsWay.setVersion(5L);
            doAnswer(call -> {
                rows.put(OVERRIDE_ID, onItsWay);
                return Optional.empty();
            }).when(persister).claimClose(anyLong(), anyLong(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isNull();
            verify(persister, times(1)).claimClose(anyLong(), anyLong(), anyString(), any());
            verify(persister, never()).releaseClose(anyLong(), anyLong(), any(), anyString(), any());
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should try the claim a bounded number of times when it keeps losing while the row still owes the close")
        void shouldBoundClaimRetries_whenSupersededCloseClaimKeepsLosing() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));
            doReturn(Optional.empty()).when(persister).claimClose(anyLong(), anyLong(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isNull();
            verifyNoInteractions(contextManagement, searchService);
            // The row read again still owes the close, so the claim is tried again, a bounded number of times.
            verify(persister, times(DhdrConsentOverrideService.RACE_RETRIES + 1))
                    .claimClose(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should send the close itself when the claim it lost was given back by a report that sent nothing")
        void shouldSendSupersededClose_whenLostClaimWasGivenBack() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            // Another report claimed the close after this one read the row, sent nothing and gave it back.
            DhdrConsentOverride givenBack = copy(row);
            givenBack.setVersion(6L);
            doAnswer(call -> {
                rows.put(OVERRIDE_ID, givenBack);
                return Optional.empty();
            }).doAnswer(call -> versioned(call,
                    stored -> CloseStatus.NOT_SENT.name().equals(stored.getPatientCloseStatus()),
                    stored -> stored.setPatientCloseStatus(CloseStatus.FAILED.name())))
                    .when(persister).claimClose(anyLong(), anyLong(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            InOrder order = inOrder(persister, contextManagement);
            order.verify(persister).claimClose(OVERRIDE_ID, 4L, PROVIDER, NOW);
            order.verify(persister).claimClose(OVERRIDE_ID, 6L, PROVIDER, NOW);
            order.verify(contextManagement).patientClose(any(CmsCallScope.class), eq(TOPIC),
                    any(CmsPatientContext.class), eq(DEMOGRAPHIC), eq(CmsAttempts.once(0)));
            order.verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should send a superseded session's close once when a second report reads it while the first sends it")
        void shouldSendSupersededCloseOnce_whenTwoReportsCross() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenAnswer(call -> Optional.of(rows.get(OVERRIDE_ID)));
            AtomicReference<DhdrConsentStep> second = new AtomicReference<>();
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any())).thenAnswer(call -> {
                if (second.get() == null) {
                    // The window's report is sent again while the first one's close is on its way.
                    second.set(DhdrConsentStep.notFound());
                    second.set(reportOutcome(Ending.WINDOW_LEFT, PcoiViewletMessage.NONE));
                }
                return acknowledged(CmsEvents.PATIENT_CLOSE);
            });

            DhdrConsentStep first = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(first.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(second.get().status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(second.get().finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(second.get().closeStatus()).isNull();
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(persister, times(1)).claimClose(anyLong(), anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("should answer with what became of the close when recording it fails")
        void shouldKeepCloseStatus_whenRecordingCloseFails() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));
            doThrow(new IllegalStateException("FAKE write failure"))
                    .when(persister).recordCloseStatus(anyLong(), any(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.SUPERSEDED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should change nothing for a superseded session while DHDR is not set up")
        void shouldChangeNothing_whenSupersededWindowReportsWhileNotSetUp() {
            given(supersededRow(CloseStatus.NOT_SENT));
            DhdrAvailability notSetUp = DhdrAvailability.notSetUp(
                    List.of(DhdrAvailability.Missing.ENDPOINT_VALUE), SETTINGS);

            DhdrConsentStep step = service.recordOutcome(request, PROVIDER, notSetUp,
                    outcomeCommand(Ending.SUPERSEDED, PcoiViewletMessage.NONE));

            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            verifyNoInteractions(gatewayService, contextManagement, searchService);
        }

        @Test
        @DisplayName("should close the session, send its Patient-close before the search, then search again with the stored period")
        void shouldCloseAndSearchAgain_whenViewletReportsSuccess() {
            given(opened(State.VIEWLET_OPEN));
            ArgumentCaptor<CmsCallScope> scope = ArgumentCaptor.forClass(CmsCallScope.class);
            ArgumentCaptor<CmsPatientContext> patient = ArgumentCaptor.forClass(CmsPatientContext.class);
            ArgumentCaptor<DhdrSearchCommand> search = ArgumentCaptor.forClass(DhdrSearchCommand.class);

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.OVERRIDE_REPORTED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(step.message()).isEqualTo(SUCCESS);
            assertThat(step.search()).isSameAs(RESUMED);
            InOrder order = inOrder(persister, attemptPersister, contextManagement, searchService);
            order.verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.OVERRIDE_REPORTED, CloseStatus.NOT_SENT,
                    PROVIDER, NOW);
            order.verify(attemptPersister).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);
            order.verify(contextManagement).patientClose(scope.capture(), eq(TOPIC), patient.capture(),
                    eq(DEMOGRAPHIC), eq(CmsAttempts.BEFORE_SEARCH));
            order.verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            order.verify(searchService).search(eq(request), eq(PROVIDER), eq(AVAILABLE), search.capture());
            order.verify(persister).recordResubmit(OVERRIDE_ID, 501L, DhdrSearchOutcome.RESULTS.name(), PROVIDER,
                    NOW);
            assertThat(patient.getValue().resourceId()).isEqualTo(
                    CmsResourceIds.of(DhdrConsentOverrideService.PATIENT_RESOURCE, String.valueOf(OVERRIDE_ID)));
            assertThat(scope.getValue().context().grantId()).isEqualTo(GRANT);
            DhdrSearchCommand resubmit = search.getValue();
            assertThat(resubmit.demographicNo()).isEqualTo(DEMOGRAPHIC);
            assertThat(resubmit.period()).isEqualTo(DhdrSearchPeriod.daysBack(120));
            assertThat(resubmit.transactionType()).isEqualTo(DhdrSearchCommand.TYPE_RETRIEVAL_AFTER_OVERRIDE);
            assertThat(resubmit.budget()).isEqualTo(DhdrTimeBudget.startingAt(NOW));
            assertThat(scope.getValue().budgetEndsAt()).isEqualTo(resubmit.budget().endsAt());
        }

        @Test
        @DisplayName("should still send the close and search again when the viewlet's codes cannot be recorded")
        void shouldCloseAndSearchAgain_whenAttemptWriteFails() {
            given(opened(State.VIEWLET_OPEN));
            doThrow(new IllegalStateException("FAKE write failure"))
                    .when(attemptPersister).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.OVERRIDE_REPORTED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(step.search()).isSameAs(RESUMED);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("should still show the search that followed when linking it to the decision fails")
        void shouldShowSearch_whenLinkingItFails() {
            given(opened(State.VIEWLET_OPEN));
            doThrow(new IllegalStateException("FAKE write failure"))
                    .when(persister).recordResubmit(anyLong(), any(), anyString(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(step.search()).isSameAs(RESUMED);
        }

        @Test
        @DisplayName("should still send a superseded session's own close when the viewlet's codes cannot be recorded")
        void shouldSendOwnClose_whenSupersededAttemptWriteFails() {
            DhdrConsentOverride row = given(supersededRow(CloseStatus.NOT_SENT));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(row));
            doThrow(new IllegalStateException("FAKE write failure"))
                    .when(attemptPersister).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideServiceUnitTest#viewletResults")
        @DisplayName("should search again after every outcome the viewlet itself returned")
        void shouldSearchAgain_afterEveryViewletResult(Ending ending, PcoiViewletMessage message,
                FinalOutcome expected) {
            given(opened(State.VIEWLET_OPEN));
            ArgumentCaptor<DhdrSearchCommand> search = ArgumentCaptor.forClass(DhdrSearchCommand.class);

            DhdrConsentStep step = reportOutcome(ending, message);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(expected);
            assertThat(step.search()).isSameAs(RESUMED);
            verify(persister).close(OVERRIDE_ID, 3L, expected, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verify(contextManagement).patientClose(any(), eq(TOPIC), any(), eq(DEMOGRAPHIC),
                    eq(CmsAttempts.BEFORE_SEARCH));
            verify(searchService).search(eq(request), eq(PROVIDER), eq(AVAILABLE), search.capture());
            assertThat(search.getValue().transactionType())
                    .isEqualTo(DhdrSearchCommand.TYPE_RETRIEVAL_AFTER_OVERRIDE);
            verify(persister).recordResubmit(OVERRIDE_ID, 501L, DhdrSearchOutcome.RESULTS.name(), PROVIDER, NOW);
        }

        @ParameterizedTest
        @CsvSource({
                "WINDOW_LEFT, WINDOW_LEFT",
                "NOT_LOADED, VIEWLET_NOT_LOADED",
                "ORGANISATION_SWITCH, ORGANISATION_SWITCH",
                "CONTEXT_ABANDONED, CONTEXT_ABANDONED"})
        @DisplayName("should close and send Patient-close but not search again when the viewlet returned nothing")
        void shouldNotSearchAgain_whenEndingIsNotViewletResult(Ending ending, FinalOutcome expected) {
            given(opened(State.VIEWLET_READY));

            DhdrConsentStep step = reportOutcome(ending, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(expected);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            assertThat(step.search()).isNull();
            verify(persister).close(OVERRIDE_ID, 3L, expected, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verify(contextManagement).patientClose(any(), eq(TOPIC), any(), eq(DEMOGRAPHIC),
                    eq(CmsAttempts.STANDARD));
            verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);
            verify(searchService, never()).search(any(), anyString(), any(), any());
            verify(persister, never()).recordResubmit(anyLong(), any(), anyString(), anyString(), any());
        }

        @Test
        @DisplayName("should close the session and answer 409 when a viewlet result comes back under another grant")
        void shouldAnswerConnectionChanged_whenViewletResultComesUnderAnotherGrant() {
            given(opened(State.VIEWLET_OPEN));
            when(gatewayService.connect(request)).thenReturn(ready(OTHER_GRANT, USABLE_UNTIL));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.CONNECTION_CHANGED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONNECTION_CHANGED);
            InOrder order = inOrder(attemptPersister, persister);
            order.verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.CONNECTION_CHANGED, CloseStatus.NOT_SENT,
                    PROVIDER, NOW);
            order.verify(attemptPersister).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should read the decision again and close it under another grant when only its version moved first")
        void shouldRetryConnectionChanged_whenCloseLosesRaceToUnfinishedChange() {
            DhdrConsentOverride ready = opened(State.VIEWLET_READY);
            DhdrConsentOverride loaded = copy(ready);
            loaded.setVersion(ready.getVersion() + 1);
            loaded.setState(State.VIEWLET_OPEN.name());
            rows.put(OVERRIDE_ID, loaded);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(ready), Optional.of(loaded), Optional.of(loaded));
            when(gatewayService.connect(request)).thenReturn(ready(OTHER_GRANT, USABLE_UNTIL));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.CONNECTION_CHANGED);
            assertThat(rows.get(OVERRIDE_ID).getFinalOutcome()).isEqualTo(FinalOutcome.CONNECTION_CHANGED.name());
            verify(persister, times(2)).close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verify(attemptPersister, times(1)).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should answer an ending taken over while it was recorded as the superseded window's report")
        void shouldSendOwnClose_whenTakenOverWhileEndingRecorded() {
            DhdrConsentOverride open = opened(State.VIEWLET_OPEN);
            DhdrConsentOverride taken = supersededRow(CloseStatus.NOT_SENT);
            rows.put(OVERRIDE_ID, taken);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(open), Optional.of(taken), Optional.of(taken));
            when(loader.findLatestOpenedUnder(GRANT, PROVIDER, null)).thenReturn(Optional.of(taken));
            doReturn(Optional.empty()).when(persister).close(anyLong(), anyLong(), any(), any(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.ACKNOWLEDGED);
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(attemptPersister, times(1)).complete(OVERRIDE_ID, SUCCESS, PROVIDER, NOW);
            verifyNoInteractions(searchService);
        }

        @Test
        @DisplayName("should record the close as not sent when the window left under another grant")
        void shouldRecordCloseNotSent_whenWindowLeavesUnderAnotherGrant() {
            given(opened(State.VIEWLET_OPEN));
            when(gatewayService.connect(request)).thenReturn(ready(OTHER_GRANT, USABLE_UNTIL));

            DhdrConsentStep step = reportOutcome(Ending.WINDOW_LEFT, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.WINDOW_LEFT);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.WINDOW_LEFT, CloseStatus.NOT_SENT, PROVIDER, NOW);
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should never send Patient-close twice when the close write loses its version race")
        void shouldAnswerFinished_whenCloseWriteLosesRace() {
            DhdrConsentOverride open = opened(State.VIEWLET_OPEN);
            rows.put(OVERRIDE_ID, open);
            DhdrConsentOverride closedElsewhere = finished(opened(State.VIEWLET_OPEN), FinalOutcome.WINDOW_LEFT);
            closedElsewhere.setVersion(4L);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(open), Optional.of(closedElsewhere));
            doThrow(new OptimisticLockException("FAKE stale row"))
                    .when(persister).close(anyLong(), anyLong(), any(), any(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.FINISHED);
            assertThat(step.status().httpStatus()).isEqualTo(409);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.WINDOW_LEFT);
            verify(contextManagement, never()).patientClose(any(), anyString(), any(), anyInt(), any());
            verifyNoInteractions(attemptPersister, searchService);
        }

        @Test
        @DisplayName("should report the ending again, close once and search, when only the version moved first")
        void shouldRetryOutcome_whenCloseWriteLosesRaceToUnfinishedChange() {
            DhdrConsentOverride ready = opened(State.VIEWLET_READY);
            DhdrConsentOverride loaded = copy(ready);
            loaded.setVersion(ready.getVersion() + 1);
            loaded.setState(State.VIEWLET_OPEN.name());
            rows.put(OVERRIDE_ID, loaded);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(ready), Optional.of(loaded), Optional.of(loaded));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.OVERRIDE_REPORTED);
            InOrder order = inOrder(persister);
            order.verify(persister).close(eq(OVERRIDE_ID), eq(ready.getVersion()), any(), any(), anyString(), any());
            order.verify(persister).close(eq(OVERRIDE_ID), eq(loaded.getVersion()), any(), any(), anyString(), any());
            verify(contextManagement, times(1)).patientClose(any(), anyString(), any(), anyInt(), any());
            verify(searchService, times(1)).search(any(), anyString(), any(), any());
            assertThat(rows.get(OVERRIDE_ID).getFinalOutcome()).isEqualTo(FinalOutcome.OVERRIDE_REPORTED.name());
        }

        @Test
        @DisplayName("should fail, so the page can try again, when the decision keeps changing without finishing")
        void shouldThrow_whenCloseKeepsLosingRaceToUnfinishedChanges() {
            DhdrConsentOverride open = opened(State.VIEWLET_OPEN);
            rows.put(OVERRIDE_ID, open);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(open));
            doReturn(Optional.empty()).when(persister).close(anyLong(), anyLong(), any(), any(), anyString(), any());

            assertThatThrownBy(() -> reportOutcome(Ending.MESSAGE, SUCCESS)).isInstanceOf(IllegalStateException.class);

            verify(persister, times(DhdrConsentOverrideService.RACE_RETRIES + 1))
                    .close(anyLong(), anyLong(), any(), any(), anyString(), any());
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should answer not found when the decision cannot be read again after a lost close race")
        void shouldAnswerNotFound_whenDecisionVanishesAfterLostRace() {
            DhdrConsentOverride open = opened(State.VIEWLET_OPEN);
            rows.put(OVERRIDE_ID, open);
            when(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC))
                    .thenReturn(Optional.of(open), Optional.empty());
            doReturn(Optional.empty()).when(persister).close(anyLong(), anyLong(), any(), any(), anyString(), any());

            DhdrConsentStep step = reportOutcome(Ending.WINDOW_LEFT, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            verifyNoInteractions(contextManagement, searchService);
        }

        @Test
        @DisplayName("should record the close as not sent and still search when the connection is gone")
        void shouldStillSearch_whenConnectionIsGone() {
            given(opened(State.VIEWLET_OPEN));
            when(gatewayService.connect(request)).thenReturn(
                    DhdrConnection.unusable(DhdrConnection.State.CONNECT_REQUIRED));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.OVERRIDE_REPORTED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            assertThat(step.search()).isSameAs(RESUMED);
            verify(persister).close(OVERRIDE_ID, 3L, FinalOutcome.OVERRIDE_REPORTED, CloseStatus.NOT_SENT, PROVIDER,
                    NOW);
            verifyNoInteractions(contextManagement);
            verify(searchService).search(eq(request), eq(PROVIDER), eq(AVAILABLE), any());
        }

        @Test
        @DisplayName("should record a close that failed, say so, and still search")
        void shouldStillSearch_whenPatientCloseFails() {
            given(opened(State.VIEWLET_OPEN));
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(answered(CmsEvents.PATIENT_CLOSE, Outcome.NO_ANSWER, 3));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.closeStatus()).isEqualTo(CloseStatus.FAILED);
            assertThat(step.search()).isSameAs(RESUMED);
            verify(persister).recordCloseStatus(OVERRIDE_ID, CloseStatus.FAILED, PROVIDER, NOW);
        }

        @Test
        @DisplayName("should leave the close recorded as not sent when the budget left no room for it")
        void shouldLeaveCloseNotSent_whenBudgetLeavesNoRoom() {
            given(opened(State.VIEWLET_OPEN));
            when(contextManagement.patientClose(any(), anyString(), any(), anyInt(), any()))
                    .thenReturn(CmsEventResult.notSent(CmsEvents.PATIENT_CLOSE, Outcome.OUT_OF_TIME, TOPIC));

            DhdrConsentStep step = reportOutcome(Ending.MESSAGE, SUCCESS);

            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_SENT);
            assertThat(step.search()).isSameAs(RESUMED);
            verify(persister, never()).recordCloseStatus(anyLong(), any(), anyString(), any());
        }

        @Test
        @DisplayName("should send no close and run no search when a step that never opened a patient is abandoned")
        void shouldSendNothing_whenUnopenedStepIsAbandoned() {
            given(row(OVERRIDE_ID, Decision.CONTINUE));

            DhdrConsentStep step = reportOutcome(Ending.CONTEXT_ABANDONED, PcoiViewletMessage.NONE);

            assertThat(step.status()).isEqualTo(Status.OUTCOME_RECORDED);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.CONTEXT_ABANDONED);
            assertThat(step.closeStatus()).isEqualTo(CloseStatus.NOT_NEEDED);
            verify(persister).close(OVERRIDE_ID, 0L, FinalOutcome.CONTEXT_ABANDONED, CloseStatus.NOT_NEEDED,
                    PROVIDER, NOW);
            verifyNoInteractions(contextManagement, searchService);
        }
    }

    // ------------------------------------------------------------------ checkSession

    @Nested
    @DisplayName("checkSession: is the consent session still the current one")
    class SessionCheck {

        @Test
        @DisplayName("should answer not found for another user's decision")
        void shouldAnswerNotFound_whenDecisionIsNotOwned() {
            DhdrConsentStep step = checkSession();

            assertThat(step.status()).isEqualTo(Status.NOT_FOUND);
            verifyNoInteractions(persister, gatewayService, contextManagement);
        }

        @Test
        @DisplayName("should say the session was superseded when another window took it over")
        void shouldAnswerSuperseded_whenSessionWasTakenOver() {
            given(supersededRow(CloseStatus.NOT_SENT));

            DhdrConsentStep step = checkSession();

            assertThat(step.status()).isEqualTo(Status.SESSION_SUPERSEDED);
            assertThat(step.status().httpStatus()).isEqualTo(200);
            assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.SUPERSEDED);
            assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
            verifyNoInteractions(persister, gatewayService, contextManagement);
        }

        @ParameterizedTest
        @EnumSource(value = FinalOutcome.class, names = {"WINDOW_LEFT", "LAPSED", "OVERRIDE_REPORTED"})
        @DisplayName("should say the session has ended for any other outcome")
        void shouldAnswerClosed_whenSessionHasEnded(FinalOutcome outcome) {
            given(finished(opened(State.VIEWLET_OPEN), outcome));

            DhdrConsentStep step = checkSession();

            assertThat(step.status()).isEqualTo(Status.SESSION_CLOSED);
            assertThat(step.finalOutcome()).isEqualTo(outcome);
        }

        @Test
        @DisplayName("should say the session is current while it is open")
        void shouldAnswerCurrent_whenSessionIsOpen() {
            given(opened(State.VIEWLET_OPEN));

            DhdrConsentStep step = checkSession();

            assertThat(step.status()).isEqualTo(Status.SESSION_CURRENT);
            assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(step.finalOutcome()).isNull();
            verifyNoInteractions(persister, gatewayService, contextManagement);
        }
    }

    // ------------------------------------------------------------------ static helpers

    @Nested
    @DisplayName("helpers: the stored period, close status and lost races")
    class Helpers {

        @Test
        @DisplayName("should keep the first day of a days-back search, so a search a day later covers the same events")
        void shouldKeepFirstDay_forDaysBackPeriod() {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);

            assertThat(DhdrConsentOverrideService.storedPeriod(row, SETTINGS, TODAY))
                    .isEqualTo(DhdrSearchPeriod.daysBack(120));
            assertThat(DhdrConsentOverrideService.storedPeriod(row, SETTINGS, TODAY.plusDays(1)))
                    .isEqualTo(DhdrSearchPeriod.daysBack(121));
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -3})
        @DisplayName("should search at least one day back when the stored first day is today or later")
        void shouldClampToOneDay_whenFirstDayIsNotInPast(int daysAgo) {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchFrom(TODAY.minusDays(daysAgo));

            assertThat(DhdrConsentOverrideService.storedPeriod(row, SETTINGS, TODAY))
                    .isEqualTo(DhdrSearchPeriod.daysBack(1));
        }

        @Test
        @DisplayName("should search no further back than the validator accepts")
        void shouldClampToMaximum_whenFirstDayIsTooFarBack() {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchFrom(TODAY.minusDays(DhdrSearchValidator.MAX_DAYS_BACK + 400L));

            assertThat(DhdrConsentOverrideService.storedPeriod(row, SETTINGS, TODAY))
                    .isEqualTo(DhdrSearchPeriod.daysBack(DhdrSearchValidator.MAX_DAYS_BACK));
        }

        @Test
        @DisplayName("should keep both days of a date range")
        void shouldKeepBothDays_forDateRangePeriod() {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchMode(DhdrSearchMode.DATE_RANGE.name());
            row.setSearchFrom(LocalDate.of(2026, 6, 1));
            row.setSearchTo(LocalDate.of(2026, 9, 30));

            assertThat(DhdrConsentOverrideService.storedPeriod(row, SETTINGS, TODAY))
                    .isEqualTo(DhdrSearchPeriod.dateRange(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 9, 30)));
        }

        @Test
        @DisplayName("should search every event again for an all-events search")
        void shouldSearchAllEvents_forAllEventsPeriod() {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchMode(DhdrSearchMode.ALL_EVENTS.name());
            row.setSearchFrom(LocalDate.of(2000, 1, 1));

            assertThat(DhdrConsentOverrideService.storedPeriod(row, SETTINGS, TODAY))
                    .isEqualTo(DhdrSearchPeriod.allEvents());
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"WEEKLY", "days_back"})
        @DisplayName("should fall back to the clinic's default when the stored mode cannot be read")
        void shouldUseClinicDefault_whenModeIsMissing(String mode) {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchMode(mode);
            DhdrSettings clinic = settings(TARGETS, new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 0));

            assertThat(DhdrConsentOverrideService.storedPeriod(row, clinic, TODAY))
                    .isEqualTo(DhdrSearchPeriod.dateRange(TODAY.minusDays(30), TODAY));
        }

        @Test
        @DisplayName("should fall back to the standard 120 days when neither the row nor the clinic has a period")
        void shouldUseStandardDefault_whenClinicHasNoDefault() {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchMode(null);

            assertThat(DhdrConsentOverrideService.storedPeriod(row, settings(TARGETS, null), TODAY))
                    .isEqualTo(DhdrSearchPeriod.daysBack(120));
        }

        @ParameterizedTest
        @CsvSource({"DAYS_BACK, , ", "DATE_RANGE, 2026-06-01, "})
        @DisplayName("should fall back to the clinic's default when the stored mode lacks its days")
        void shouldUseClinicDefault_whenStoredDaysAreMissing(DhdrSearchMode mode, LocalDate from, LocalDate to) {
            DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
            row.setSearchMode(mode.name());
            row.setSearchFrom(from);
            row.setSearchTo(to);
            DhdrSettings clinic = settings(TARGETS, new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null,
                    null));

            assertThat(DhdrConsentOverrideService.storedPeriod(row, clinic, TODAY))
                    .isEqualTo(DhdrSearchPeriod.allEvents());
        }

        @ParameterizedTest
        @CsvSource({
                "ACKNOWLEDGED, 1, ACKNOWLEDGED",
                "NOT_NEEDED, 0, ACKNOWLEDGED",
                "REFUSED, 1, FAILED",
                "NO_ANSWER, 3, FAILED",
                "SERVICE_ERROR, 2, FAILED",
                "OUT_OF_TIME, 0, NOT_SENT",
                "CONNECTION_CHANGED, 0, NOT_SENT"})
        @DisplayName("should tell an acknowledged close from one sent and not acknowledged and one never sent")
        void shouldClassifyClose_byOutcomeAndAttempts(Outcome outcome, int attempts, CloseStatus expected) {
            CmsEventResult result = answered(CmsEvents.PATIENT_CLOSE, outcome, attempts);

            assertThat(DhdrConsentOverrideService.closeStatusOf(result)).isEqualTo(expected);
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideServiceUnitTest#writeFailures")
        @DisplayName("should treat only an optimistic-lock failure, however wrapped, as a lost race")
        void shouldRecogniseLostRace_byExceptionType(RuntimeException failure, boolean stale) {
            assertThat(DhdrConsentOverrideService.isStale(failure)).isEqualTo(stale);
        }

        @Test
        @DisplayName("should need a Patient-close only once a patient was opened")
        void shouldNeedClose_onlyAfterPatientOpen() {
            assertThat(DhdrConsentOverridePersister.neededClose(bound())).isEqualTo(CloseStatus.NOT_NEEDED);
            assertThat(DhdrConsentOverridePersister.neededClose(opened(State.CONTEXT_PENDING)))
                    .isEqualTo(CloseStatus.NOT_SENT);
        }

        @Test
        @DisplayName("should keep a blocked search answerable for fifteen minutes and lapse a session after eight hours")
        void shouldUsePlanLimits_forSearchAndLapse() {
            assertThat(DhdrConsentOverrideService.SEARCH_KEPT).isEqualTo(Duration.ofMinutes(15));
            assertThat(DhdrConsentOverrideService.LAPSE_AFTER).isEqualTo(Duration.ofHours(8));
        }
    }

    // ------------------------------------------------------------------ parameter sources

    static Stream<Arguments> viewletResults() {
        return Stream.of(
                Arguments.of(Ending.MESSAGE, message(List.of("PCOI_CONSENT_SUCCESS_01"), List.of(), List.of()),
                        FinalOutcome.OVERRIDE_REPORTED),
                Arguments.of(Ending.MESSAGE, message(List.of("PCOI_CONSENT_SUCCESS_02"), List.of("FAKE_ERROR_1"),
                        List.of(PcoiViewletMessageParser.CANCELLED)), FinalOutcome.OVERRIDE_REPORTED),
                Arguments.of(Ending.MESSAGE, message(List.of(), List.of("FAKE_ERROR_1"), List.of()),
                        FinalOutcome.VIEWLET_ERROR),
                Arguments.of(Ending.MESSAGE, message(List.of(), List.of(), List.of(PcoiViewletMessageParser.CANCELLED)),
                        FinalOutcome.VIEWLET_CANCELLED),
                Arguments.of(Ending.MESSAGE, PcoiViewletMessage.NONE, FinalOutcome.NO_RESULT_REPORTED),
                Arguments.of(Ending.CLOSED_NO_MESSAGE, PcoiViewletMessage.NONE, FinalOutcome.NO_RESULT_REPORTED));
    }

    static Stream<Arguments> writeFailures() {
        return Stream.of(
                Arguments.of(new OptimisticLockException("FAKE stale row"), true),
                Arguments.of(new OptimisticLockingFailureException("FAKE stale row"), true),
                Arguments.of(new StaleStateException("FAKE stale row"), true),
                Arguments.of(new IllegalStateException("FAKE wrapper", new OptimisticLockException("FAKE stale row")),
                        true),
                Arguments.of(new DataIntegrityViolationException("FAKE unique key"), false),
                Arguments.of(new IllegalStateException("FAKE unrelated failure"), false));
    }

    // ------------------------------------------------------------------ requests

    private DhdrConsentStep decide(Decision decision) {
        return service.decide(request, PROVIDER, LOCALE, AVAILABLE, decisionCommand(decision));
    }

    private DhdrConsentStep continueStep(boolean takeOver) {
        return continueStep(AVAILABLE, takeOver);
    }

    /** A take-over names {@link #OTHER_ID}, the other session the fixtures open. */
    private DhdrConsentStep continueStep(DhdrAvailability availability, boolean takeOver) {
        return takeOver(availability, takeOver ? OTHER_ID : null);
    }

    private DhdrConsentStep takeOver(DhdrAvailability availability, Long otherId) {
        return service.continueContext(request, PROVIDER, LOCALE, availability,
                new DhdrConsentContextCommand(DEMOGRAPHIC, OVERRIDE_ID, otherId));
    }

    private DhdrConsentStep reportOutcome(Ending ending, PcoiViewletMessage message) {
        return service.recordOutcome(request, PROVIDER, AVAILABLE, outcomeCommand(ending, message));
    }

    private DhdrConsentStep checkSession() {
        return service.checkSession(PROVIDER, new DhdrConsentSessionCommand(DEMOGRAPHIC, OVERRIDE_ID));
    }

    private static DhdrConsentDecisionCommand decisionCommand(Decision decision) {
        return new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID, decision, "FAKE reason for the override");
    }

    private static DhdrViewletAttemptCommand attemptCommand(AttemptStatus status) {
        return new DhdrViewletAttemptCommand(DEMOGRAPHIC, OVERRIDE_ID, 1, status, "https://pcoi.fake.example/viewlet",
                status == AttemptStatus.BLOCKED ? "https://pcoi.fake.example" : null);
    }

    private static DhdrViewletOutcomeCommand outcomeCommand(Ending ending, PcoiViewletMessage message) {
        return new DhdrViewletOutcomeCommand(DEMOGRAPHIC, OVERRIDE_ID, ending, message);
    }

    // ------------------------------------------------------------------ assertions

    /** A step refused before any context event: closed as not started, nothing bound and nothing sent. */
    private void assertNotStartedBeforeAnythingIsSent(DhdrConsentStep step, String detail, String... items) {
        assertThat(step.status()).isEqualTo(Status.NOT_STARTED);
        assertThat(step.status().httpStatus()).isEqualTo(200);
        assertThat(step.overrideId()).isEqualTo(OVERRIDE_ID);
        assertThat(step.decision()).isEqualTo(Decision.CONTINUE);
        assertThat(step.finalOutcome()).isEqualTo(FinalOutcome.NOT_STARTED);
        assertThat(step.detail()).isEqualTo(detail);
        assertThat(step.missingItems()).containsExactly(items);
        verify(persister).close(OVERRIDE_ID, 0L, FinalOutcome.NOT_STARTED, CloseStatus.NOT_NEEDED, PROVIDER, NOW);
        verify(persister, never()).beginContext(anyLong(), anyLong(), anyLong(), anyString(), any());
        verify(loader, never()).findOpen(anyString());
        verifyNoInteractions(contextManagement, searchService);
    }

    // ------------------------------------------------------------------ rows and stubs

    /** Makes the row the one {@code findOwned} answers for this user and patient, and the one the persister holds. */
    private DhdrConsentOverride given(DhdrConsentOverride row) {
        rows.put(row.getId(), row);
        when(loader.findOwned(row.getId(), PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(row));
        return row;
    }

    /** Makes the row the decision already recorded for the blocked search. */
    private DhdrConsentOverride existing(DhdrConsentOverride row) {
        rows.put(row.getId(), row);
        when(loader.findBySearch(SEARCH_ID)).thenReturn(Optional.of(row));
        return row;
    }

    private DhdrTransactionLog searchIsBlocked(Duration age) {
        DhdrTransactionLog search = new DhdrTransactionLog();
        search.setId(SEARCH_ID);
        search.setStartedAt(NOW.minus(age).minusSeconds(2));
        search.setCompletedAt(NOW.minus(age));
        search.setEhrService("DHDR");
        search.setTransactionType(DhdrSearchCommand.TYPE_RETRIEVAL);
        search.setProviderNo(PROVIDER);
        search.setDemographicNo(DEMOGRAPHIC);
        search.setStatus("SUCCESS");
        search.setOutcome(DhdrSearchOutcome.CONSENT_BLOCKED.name());
        search.setSearchMode(DhdrSearchMode.DAYS_BACK.name());
        search.setSearchFrom(TODAY.minusDays(120));
        search.setSupportRef("SR-FAKE-1");
        search.setLastUpdateUser(PROVIDER);
        search.setLastUpdateDate(NOW.minus(age));
        when(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).thenReturn(Optional.of(search));
        return search;
    }

    /** The user's other open session, the one {@code findOpen} answers with. */
    private DhdrConsentOverride otherSessionOpen(long grantId, Instant openedAt) {
        DhdrConsentOverride other = row(OTHER_ID, Decision.CONTINUE);
        other.setDemographicNo(OTHER_DEMOGRAPHIC);
        other.setSearchTransactionId(SEARCH_ID - 1);
        other.setGrantId(grantId);
        // One topic per grant: a session under the same grant shares this step's topic.
        other.setHubTopic(grantId == GRANT ? TOPIC : OTHER_TOPIC);
        other.setPatientOpenedAt(openedAt);
        other.setOpenProviderNo(PROVIDER);
        other.setState(State.VIEWLET_OPEN.name());
        other.setVersion(2L);
        rows.put(OTHER_ID, other);
        when(loader.findOpen(PROVIDER)).thenReturn(Optional.of(other));
        return other;
    }

    /** The user's latest earlier session under this grant, finished, with its close as given. */
    private DhdrConsentOverride earlierSession(CloseStatus closeStatus) {
        DhdrConsentOverride earlier = row(EARLIER_ID, Decision.CONTINUE);
        earlier.setDemographicNo(OTHER_DEMOGRAPHIC);
        earlier.setSearchTransactionId(SEARCH_ID - 2);
        earlier.setGrantId(GRANT);
        earlier.setHubTopic(TOPIC);
        earlier.setPatientOpenedAt(NOW.minus(Duration.ofMinutes(40)));
        earlier.setState(State.CLOSED.name());
        earlier.setFinalOutcome(FinalOutcome.WINDOW_LEFT.name());
        earlier.setPatientCloseStatus(closeStatus.name());
        earlier.setCompletedAt(NOW.minus(Duration.ofMinutes(30)));
        earlier.setVersion(4L);
        rows.put(EARLIER_ID, earlier);
        when(loader.findLatestOpenedUnder(GRANT, PROVIDER, OVERRIDE_ID)).thenReturn(Optional.of(earlier));
        return earlier;
    }

    private void failAt(String event, CmsEventResult result) {
        switch (event) {
            case CmsEvents.USER_LOGIN -> when(contextManagement.establishUserContext(any(), any())).thenReturn(result);
            case CmsEvents.PATIENT_OPEN -> when(contextManagement.patientOpen(any(), anyString(), any(), anyInt(),
                    any())).thenReturn(result);
            case CmsEvents.CONSENT_TARGET_CHANGE -> when(contextManagement.consentTargetChange(any(), anyString(),
                    anyString(), anyInt())).thenReturn(result);
            default -> throw new IllegalArgumentException("no such stage: " + event);
        }
    }

    /**
     * Answers the persister's version-checked writes as the real one does: a write naming a
     * version that has moved on, or a row its rule refuses, changes nothing and answers empty;
     * otherwise the change is applied to a copy whose version is one higher.
     */
    private void standInForVersionedWrites() {
        when(persister.recordDecision(any(), anyString(), any(), any())).thenAnswer(call -> {
            DhdrConsentDecisionCommand command = call.getArgument(0);
            DhdrConsentOverride row = row(OVERRIDE_ID, command.decision());
            row.setReason(command.reason());
            rows.put(row.getId(), row);
            return row;
        });
        when(persister.beginContext(anyLong(), anyLong(), anyLong(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() == null && row.getGrantId() == null, row -> {
                    row.setGrantId(call.getArgument(2));
                    row.setState(State.CONTEXT_PENDING.name());
                }));
        when(persister.openPatient(anyLong(), anyLong(), anyString(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() == null, row -> {
                    row.setOpenProviderNo(call.getArgument(3));
                    if (row.getPatientOpenedAt() == null) {
                        row.setPatientOpenedAt(call.getArgument(4));
                    }
                    row.setHubTopic(call.getArgument(2));
                    row.setState(State.CONTEXT_PENDING.name());
                }));
        when(persister.markViewletReady(anyLong(), anyLong(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() == null,
                        row -> row.setState(State.VIEWLET_READY.name())));
        when(persister.markViewletOpen(anyLong(), anyLong(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() == null
                                && State.VIEWLET_READY.name().equals(row.getState()),
                        row -> row.setState(State.VIEWLET_OPEN.name())));
        when(persister.close(anyLong(), anyLong(), any(), any(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() == null, row -> {
                    FinalOutcome outcome = call.getArgument(2);
                    CloseStatus status = call.getArgument(3);
                    row.setState(State.CLOSED.name());
                    row.setFinalOutcome(outcome.name());
                    row.setPatientCloseStatus(status.name());
                    row.setOpenProviderNo(null);
                    row.setCompletedAt(call.getArgument(5));
                }));
        when(persister.supersede(anyLong(), anyLong(), anyBoolean(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() == null, row -> {
                    boolean closeBeingSent = call.getArgument(2);
                    CloseStatus needed = DhdrConsentOverridePersister.neededClose(row);
                    row.setState(State.CLOSED.name());
                    row.setFinalOutcome(FinalOutcome.SUPERSEDED.name());
                    row.setPatientCloseStatus((closeBeingSent && needed == CloseStatus.NOT_SENT
                            ? CloseStatus.FAILED : needed).name());
                    row.setOpenProviderNo(null);
                    row.setCompletedAt(call.getArgument(4));
                }));
        when(persister.claimClose(anyLong(), anyLong(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> row.getFinalOutcome() != null
                                && (CloseStatus.NOT_SENT.name().equals(row.getPatientCloseStatus())
                                || CloseStatus.FAILED.name().equals(row.getPatientCloseStatus())),
                        row -> row.setPatientCloseStatus(CloseStatus.FAILED.name())));
        when(persister.releaseClose(anyLong(), anyLong(), any(), anyString(), any())).thenAnswer(call ->
                versioned(call, row -> CloseStatus.FAILED.name().equals(row.getPatientCloseStatus()),
                        row -> row.setPatientCloseStatus(call.<CloseStatus>getArgument(2).name())));
    }

    private Optional<DhdrConsentOverride> versioned(InvocationOnMock call, Predicate<DhdrConsentOverride> allowed,
            Consumer<DhdrConsentOverride> change) {
        Long id = call.getArgument(0);
        Long version = call.getArgument(1);
        DhdrConsentOverride current = rows.get(id);
        if (current == null || !version.equals(current.getVersion()) || !allowed.test(current)) {
            return Optional.empty();
        }
        DhdrConsentOverride next = copy(current);
        change.accept(next);
        next.setVersion(current.getVersion() + 1);
        rows.put(id, next);
        return Optional.of(next);
    }

    private static DhdrConsentOverride row(long id, Decision decision) {
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setId(id);
        row.setCreatedAt(NOW.minusSeconds(60));
        row.setProviderNo(PROVIDER);
        row.setDemographicNo(DEMOGRAPHIC);
        row.setDecision(decision.name());
        row.setSearchTransactionId(SEARCH_ID);
        row.setSearchMode(DhdrSearchMode.DAYS_BACK.name());
        row.setSearchFrom(TODAY.minusDays(120));
        row.setState(State.RECORDED.name());
        row.setLastUpdateUser(PROVIDER);
        row.setLastUpdateDate(NOW.minusSeconds(60));
        row.setVersion(0L);
        FinalOutcome atPrompt = promptOutcome(decision);
        if (atPrompt != null) {
            row.setFinalOutcome(atPrompt.name());
            row.setPatientCloseStatus(CloseStatus.NOT_NEEDED.name());
            row.setCompletedAt(NOW.minusSeconds(60));
        }
        return row;
    }

    /** A Continue bound to the grant, with no patient opened yet. */
    private static DhdrConsentOverride bound() {
        DhdrConsentOverride row = row(OVERRIDE_ID, Decision.CONTINUE);
        row.setGrantId(GRANT);
        row.setState(State.CONTEXT_PENDING.name());
        row.setVersion(1L);
        return row;
    }

    /** A Continue whose patient was opened five minutes ago on the grant's topic. */
    private static DhdrConsentOverride opened(State state) {
        DhdrConsentOverride row = bound();
        row.setHubTopic(TOPIC);
        row.setPatientOpenedAt(NOW.minus(Duration.ofMinutes(5)));
        row.setOpenProviderNo(PROVIDER);
        row.setState(state.name());
        row.setVersion(3L);
        return row;
    }

    private static DhdrConsentOverride finished(DhdrConsentOverride row, FinalOutcome outcome) {
        row.setState(State.CLOSED.name());
        row.setFinalOutcome(outcome.name());
        row.setPatientCloseStatus(DhdrConsentOverridePersister.neededClose(row).name());
        row.setOpenProviderNo(null);
        row.setCompletedAt(NOW.minusSeconds(30));
        return row;
    }

    /** An opened session another window took over, with its close as recorded. */
    private static DhdrConsentOverride supersededRow(CloseStatus closeStatus) {
        DhdrConsentOverride row = finished(opened(State.VIEWLET_OPEN), FinalOutcome.SUPERSEDED);
        row.setPatientCloseStatus(closeStatus.name());
        row.setVersion(4L);
        return row;
    }

    private static FinalOutcome promptOutcome(Decision decision) {
        return switch (decision) {
            case REFUSE -> FinalOutcome.REFUSED;
            case CANCEL -> FinalOutcome.CANCELLED;
            case CONTINUE -> null;
        };
    }

    private static DhdrConsentOverride copy(DhdrConsentOverride source) {
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setId(source.getId());
        row.setCreatedAt(source.getCreatedAt());
        row.setProviderNo(source.getProviderNo());
        row.setDemographicNo(source.getDemographicNo());
        row.setDecision(source.getDecision());
        row.setReason(source.getReason());
        row.setSearchTransactionId(source.getSearchTransactionId());
        row.setSearchMode(source.getSearchMode());
        row.setSearchFrom(source.getSearchFrom());
        row.setSearchTo(source.getSearchTo());
        row.setState(source.getState());
        row.setHubTopic(source.getHubTopic());
        row.setGrantId(source.getGrantId());
        row.setPatientOpenedAt(source.getPatientOpenedAt());
        row.setOpenProviderNo(source.getOpenProviderNo());
        row.setPatientCloseStatus(source.getPatientCloseStatus());
        row.setFinalOutcome(source.getFinalOutcome());
        row.setCompletedAt(source.getCompletedAt());
        row.setResubmitTransactionId(source.getResubmitTransactionId());
        row.setResubmitOutcome(source.getResubmitOutcome());
        row.setLastUpdateUser(source.getLastUpdateUser());
        row.setLastUpdateDate(source.getLastUpdateDate());
        row.setVersion(source.getVersion());
        return row;
    }

    // ------------------------------------------------------------------ values

    private static DhdrConnection ready(long grantId, Instant usableUntil) {
        OneIdLaunchContext context = new OneIdLaunchContext(grantId, "UAO-FAKE", "FAKE Clinic", PARAMETERS,
                usableUntil, usableUntil);
        return new DhdrConnection(DhdrConnection.State.READY, context, "client-fake", WHOLE_CALL);
    }

    private static DhdrSettings settings(List<String> targets, DhdrSearchDefault defaultPeriod) {
        return new DhdrSettings(true, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025, "dhdr/Bundle", "fhir_iss",
                "PCOI_url", "cms", targets, defaultPeriod, LocalDate.of(2000, 1, 1), 50, 1_000, 240,
                MIN_TOKEN_SECONDS, null, null, null, 1L);
    }

    private static CmsEventResult acknowledged(String event) {
        return new CmsEventResult(event, Outcome.ACKNOWLEDGED, 200, null, null, List.of(), TOPIC, 1,
                "evt-" + event, "SR-CMS-1", List.of());
    }

    private static CmsEventResult answered(String event, Outcome outcome, int attempts) {
        return new CmsEventResult(event, outcome, null, null, null, List.of(), TOPIC, attempts,
                attempts > 0 ? "evt-" + event : null, null, List.of());
    }

    private static PcoiViewletMessage message(List<String> successes, List<String> errors, List<String> utility) {
        return new PcoiViewletMessage(successes, errors, utility, 0);
    }

    private static DhdrSearchResult searchResult(DhdrSearchOutcome outcome, Long transactionId) {
        return new DhdrSearchResult(outcome, DhdrSearchPeriod.daysBack(120), TODAY.minusDays(120), null, List.of(),
                null, false, List.of(), DhdrSearchResult.Truncation.NONE, List.of(), List.of(), List.of(), null,
                null, false, 200, "SR-FAKE-2", transactionId, "FAKE Clinic", NOW, null);
    }
}
