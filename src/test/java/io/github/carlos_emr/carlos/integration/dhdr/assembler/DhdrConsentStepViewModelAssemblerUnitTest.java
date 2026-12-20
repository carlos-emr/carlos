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
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSessionLimits;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentStepViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What the DHDR page's consent script is told after each consent step request: the wording
 * (English bundle, or the OntarioMD-mandated English text), what it offers next, the context
 * event that failed, the viewlet launch and its countdowns, and the close notices. Every value is
 * synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrConsentStepViewModelAssembler")
class DhdrConsentStepViewModelAssemblerUnitTest {

    private static final String KEY = "dhdr.history.consent.";
    private static final int DEMO = 123;
    private static final long OVERRIDE = 7L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Instant NOW = Instant.parse("2026-12-08T15:30:00Z");
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);
    private static final String ORIGIN = "https://viewlet.fake.example";
    private static final String LAUNCH_URL =
            ORIGIN + "/pcoi?launch=FAKE-TOPIC&iss=https%3A%2F%2Ffhir.fake.example&inheritanceID=FAKE-AUTH";
    private static final PcoiViewletLaunch LAUNCH = PcoiViewletLaunch.of(ORIGIN, "/pcoi", LAUNCH_URL);

    private final DhdrSearchResultViewModelAssembler searchAssembler = mock(DhdrSearchResultViewModelAssembler.class);
    private final DhdrConsentStepViewModelAssembler assembler = new DhdrConsentStepViewModelAssembler(searchAssembler);

    private DhdrConsentStepViewModel assemble(DhdrConsentStep step) {
        return assembler.assemble(step, DEMO, BUNDLE, ZONE, TODAY, NOW);
    }

    /** A consent step of a Continue: the decision every status but the recorded ones carries. */
    private static DhdrConsentStep step(DhdrConsentStep.Status status) {
        return DhdrConsentStep.of(status, OVERRIDE).withDecision(DhdrConsentCodes.Decision.CONTINUE);
    }

    private static CmsEventResult failed(CmsEventResult.Outcome outcome) {
        return new CmsEventResult("Patient-open", outcome, 503, "FAKE-CM-1", "FAKE reason", List.of(), "FAKE-TOPIC",
                2, "evt-1", "FAKE-SUP-1", List.of());
    }

    private static DhdrConsentStep notStarted(String detail, List<String> items) {
        return step(DhdrConsentStep.Status.NOT_STARTED).withFinalOutcome(DhdrConsentCodes.FinalOutcome.NOT_STARTED)
                .withDetail(detail, items);
    }

    /** The English wording; a key the bundle lacks fails the test here rather than showing as the key. */
    private static String consent(String key) {
        return BUNDLE.getString(KEY + key);
    }

    private static String history(String key) {
        return BUNDLE.getString("dhdr.history." + key);
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    /** Every reason code the consent service can give a step that did not start. */
    static Stream<String> notStartedDetails() {
        return Arrays.stream(DhdrConsentOverrideService.class.getFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()) && field.getName().startsWith("DETAIL_"))
                .map(DhdrConsentStepViewModelAssemblerUnitTest::constant);
    }

    private static String constant(Field field) {
        try {
            return (String) field.get(null);
        } catch (IllegalAccessException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    @Nested
    @DisplayName("the reply's shape")
    class Shape {

        @Test
        @DisplayName("should require the search assembler")
        void shouldRefuseConstruction_withoutSearchAssembler() {
            assertThatThrownBy(() -> new DhdrConsentStepViewModelAssembler(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("should require a step and the moment of the reply")
        void shouldRefuseAssembly_withoutStepOrMoment() {
            assertThatThrownBy(() -> assembler.assemble(null, DEMO, BUNDLE, ZONE, TODAY, NOW))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> assembler.assemble(step(DhdrConsentStep.Status.SESSION_CURRENT), DEMO, BUNDLE,
                    ZONE, TODAY, null)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("should give empty text, not null, for a step that names nothing")
        void shouldGiveEmptyFields_forStepWithNothingToSay() {
            DhdrConsentStepViewModel view = assemble(DhdrConsentStep.notFound());

            assertThat(view.status()).isEqualTo("NOT_FOUND");
            assertThat(view.overrideRef()).isEmpty();
            assertThat(view.decision()).isEmpty();
            assertThat(view.finalOutcome()).isEmpty();
            assertThat(view.items()).isEmpty();
            assertThat(view.failedEvent()).isEmpty();
            assertThat(view.eventCode()).isEmpty();
            assertThat(view.eventReason()).isEmpty();
            assertThat(view.supportRef()).isEmpty();
            assertThat(view.launchUrl()).isEmpty();
            assertThat(view.viewletOrigin()).isEmpty();
            assertThat(view.viewletEndpoint()).isEmpty();
            assertThat(view.usableSeconds()).isNull();
            assertThat(view.idleSeconds()).isNull();
            assertThat(view.loadSeconds()).isNull();
            assertThat(view.fixedEndSeconds()).isNull();
            assertThat(view.otherStartedAt()).isEmpty();
            assertThat(view.otherRef()).isEmpty();
            assertThat(view.closeNotice()).isEmpty();
            assertThat(view.supersededNotice()).isEmpty();
            assertThat(view.search()).isNull();
        }

        @Test
        @DisplayName("should name the decision, its outcome and its reference")
        void shouldCarryDecisionCodes_forNamedDecision() {
            DhdrConsentStepViewModel view = assemble(DhdrConsentStep.of(DhdrConsentStep.Status.FINISHED, OVERRIDE)
                    .withDecision(DhdrConsentCodes.Decision.CONTINUE)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED));

            assertThat(view.status()).isEqualTo("FINISHED");
            assertThat(view.overrideRef()).isEqualTo("7");
            assertThat(view.decision()).isEqualTo("CONTINUE");
            assertThat(view.finalOutcome()).isEqualTo("OVERRIDE_REPORTED");
        }

        @Test
        @DisplayName("should word the search that followed with the search assembler")
        void shouldAssembleSearch_whenStepCarriesOne() {
            DhdrSearchResult result = new DhdrSearchResult(DhdrSearchOutcome.NO_RECORDS, DhdrSearchPeriod.daysBack(30),
                    TODAY.minusDays(30), null, List.of(), null, false, List.of(), DhdrSearchResult.Truncation.NONE,
                    List.of(), List.of(), List.of(), null, null, false, null, "REF-1", 5L, "FAKE Clinic", NOW,
                    "token-1");
            DhdrSearchResultViewModel searched = mock(DhdrSearchResultViewModel.class);
            when(searchAssembler.assemble(result, DEMO, BUNDLE, ZONE, TODAY)).thenReturn(searched);

            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.OUTCOME_RECORDED)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED)
                    .withOutcome(DhdrConsentCodes.CloseStatus.ACKNOWLEDGED, PcoiViewletMessage.NONE, result));

            assertThat(view.search()).isSameAs(searched);
        }

        @Test
        @DisplayName("should not touch the search assembler when no search followed")
        void shouldLeaveSearchEmpty_whenNoneFollowed() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.ATTEMPT_RECORDED));

            assertThat(view.search()).isNull();
            verifyNoInteractions(searchAssembler);
        }

        @ParameterizedTest
        @EnumSource(DhdrConsentStep.Status.class)
        @DisplayName("should never show a raw bundle key, whatever the status")
        void shouldWordEveryStatus_fromBundle(DhdrConsentStep.Status status) {
            DhdrConsentStep step = switch (status) {
                case CONTEXT_FAILED, PATIENT_OPEN_REFUSED -> step(status).withFailedEvent(
                        failed(CmsEventResult.Outcome.REFUSED));
                case NOT_STARTED -> notStarted(DhdrConsentOverrideService.DETAIL_PATIENT_DATA_MISSING,
                        names(DhdrPatientIdentity.Item.values()));
                case OUTCOME_RECORDED -> step(status).withFinalOutcome(DhdrConsentCodes.FinalOutcome.VIEWLET_ERROR);
                case OTHER_SESSION_OPEN -> step(status).withOtherSession(8L, NOW.minusSeconds(600));
                default -> step(status);
            };

            DhdrConsentStepViewModel view = assemble(step);

            assertThat(view.message()).doesNotContain("dhdr.history");
            assertThat(view.items()).allSatisfy(item -> assertThat(item).doesNotContain("dhdr.history"));
            assertThat(view.level()).isIn(DhdrNotice.DANGER, DhdrNotice.WARNING, DhdrNotice.INFO, "success");
        }
    }

    @Nested
    @DisplayName("Refuse and Cancel")
    class Decisions {

        @Test
        @DisplayName("should show the mandated refusal wording briefly")
        void shouldShowMandatedRefusal_asToast() {
            DhdrConsentStepViewModel view = assemble(DhdrConsentStep.of(DhdrConsentStep.Status.DECISION_RECORDED,
                    OVERRIDE).withDecision(DhdrConsentCodes.Decision.REFUSE)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.REFUSED));

            assertThat(view.message()).isEqualTo(DhdrMessages.CONSENT_REFUSED);
            assertThat(view.toast()).isTrue();
            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.actions()).isEmpty();
            assertThat(view.items()).isEmpty();
            assertThat(view.decision()).isEqualTo("REFUSE");
            assertThat(view.finalOutcome()).isEqualTo("REFUSED");
        }

        @Test
        @DisplayName("should show the mandated cancellation wording briefly")
        void shouldShowMandatedCancellation_asToast() {
            DhdrConsentStepViewModel view = assemble(DhdrConsentStep.of(DhdrConsentStep.Status.DECISION_RECORDED,
                    OVERRIDE).withDecision(DhdrConsentCodes.Decision.CANCEL)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.CANCELLED));

            assertThat(view.message()).isEqualTo(DhdrMessages.CONSENT_CANCELLED);
            assertThat(view.toast()).isTrue();
            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.actions()).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentStep.Status.class, names = {"VIEWLET_READY", "ATTEMPT_RECORDED", "SESSION_CURRENT", "SESSION_CLOSED"})
        @DisplayName("should say nothing for the steps the page handles silently")
        void shouldStayQuiet_forSilentSteps(DhdrConsentStep.Status status) {
            DhdrConsentStepViewModel view = assemble(step(status));

            assertThat(view.message()).isEmpty();
            assertThat(view.toast()).isFalse();
            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.actions()).isEmpty();
            assertThat(view.items()).isEmpty();
        }
    }

    @Nested
    @DisplayName("the context sequence")
    class Context {

        @Test
        @DisplayName("should show when the other session began and offer to take it over or cancel")
        void shouldOfferTakeOver_whenOtherSessionOpen() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.OTHER_SESSION_OPEN)
                    .withOtherSession(8L, Instant.parse("2026-12-08T14:05:00Z")));

            assertThat(view.otherStartedAt()).isEqualTo("2026-12-08 09:05");
            assertThat(view.otherRef()).isEqualTo("8");
            assertThat(view.message()).isEqualTo(consent("msg.otherSession").replace("{0}", "2026-12-08 09:05"))
                    .contains("started 2026-12-08 09:05.");
            assertThat(view.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(view.toast()).isFalse();
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.TAKE_OVER,
                    DhdrConsentStepViewModel.CANCEL);
        }

        @ParameterizedTest
        @EnumSource(CmsEventResult.Outcome.class)
        @DisplayName("should word every context failure from the bundle, or with the general wording")
        void shouldWordContextFailure_forEveryOutcome(CmsEventResult.Outcome outcome) {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(failed(outcome)));

            String key = KEY + "msg.context." + outcome.name();
            String expected = BUNDLE.containsKey(key) ? BUNDLE.getString(key) : consent("msg.context.other");
            assertThat(view.message()).isEqualTo(expected).doesNotStartWith("dhdr.");
            assertThat(view.level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(view.toast()).isFalse();
            assertThat(view.actions()).endsWith(DhdrConsentStepViewModel.CANCEL);
        }

        @ParameterizedTest
        @EnumSource(value = CmsEventResult.Outcome.class, names = {"CONNECT_REQUIRED", "UNAUTHORIZED"})
        @DisplayName("should offer Connect ONE ID when the context failed for the connection")
        void shouldOfferConnect_whenContextNeedsOneId(CmsEventResult.Outcome outcome) {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(failed(outcome)));

            assertThat(view.message()).isEqualTo(consent("msg.context." + outcome.name()));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.CONNECT,
                    DhdrConsentStepViewModel.CANCEL);
        }

        @Test
        @DisplayName("should offer the organisation picker when an organisation choice is pending")
        void shouldOfferOrganisationPicker_whenAuthorityPending() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(failed(CmsEventResult.Outcome.AUTHORITY_PENDING)));

            assertThat(view.message()).isEqualTo(consent("msg.context.AUTHORITY_PENDING"));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.PICK_ORGANISATION,
                    DhdrConsentStepViewModel.CANCEL);
        }

        @Test
        @DisplayName("should offer only Cancel when the context service is not set up")
        void shouldOfferOnlyCancel_whenContextServiceNotSetUp() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(failed(CmsEventResult.Outcome.NOT_SET_UP)));

            assertThat(view.message()).isEqualTo(consent("msg.context.NOT_SET_UP"));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.CANCEL);
        }

        @ParameterizedTest
        @EnumSource(value = CmsEventResult.Outcome.class, mode = EnumSource.Mode.EXCLUDE, names = {"CONNECT_REQUIRED", "UNAUTHORIZED", "AUTHORITY_PENDING", "NOT_SET_UP"})
        @DisplayName("should offer Try again and Cancel for every other context failure (CM05.01)")
        void shouldOfferTryAgain_forOtherContextFailures(CmsEventResult.Outcome outcome) {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(failed(outcome)));

            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.TRY_AGAIN,
                    DhdrConsentStepViewModel.CANCEL);
        }

        @Test
        @DisplayName("should use the general wording for an outcome the bundle has no sentence for")
        void shouldUseGeneralWording_forMissingDataFailure() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(failed(CmsEventResult.Outcome.MISSING_DATA)));

            assertThat(view.message()).isEqualTo(consent("msg.context.other"));
        }

        @Test
        @DisplayName("should show the failed event, its code, its reason cut to 300 characters and its support reference")
        void shouldShowFailedEvent_withReasonCut() {
            String reason = "FAKE reason " + "r".repeat(400);
            CmsEventResult event = new CmsEventResult("OH.consentTargetChange", CmsEventResult.Outcome.SERVICE_ERROR,
                    500, "FAKE-CM-500", reason, List.of("E1"), "FAKE-TOPIC", 3, "evt-2", "FAKE-SUP-2", List.of());

            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED).withFailedEvent(event));

            assertThat(view.failedEvent()).isEqualTo("OH.consentTargetChange");
            assertThat(view.eventCode()).isEqualTo("FAKE-CM-500");
            assertThat(view.eventReason()).hasSize(DhdrConsentStepViewModelAssembler.MAX_REASON)
                    .isEqualTo(reason.substring(0, 300));
            assertThat(view.supportRef()).isEqualTo("FAKE-SUP-2");
            assertThat(view.message()).isEqualTo(consent("msg.context.SERVICE_ERROR"));
        }

        @Test
        @DisplayName("should keep a reason of exactly 300 characters whole")
        void shouldKeepReason_whenAtLimit() {
            String reason = "q".repeat(300);
            CmsEventResult event = new CmsEventResult("Patient-open", CmsEventResult.Outcome.REFUSED, 400, "C",
                    reason, List.of(), null, 1, "evt-3", null, List.of());

            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED).withFailedEvent(event));

            assertThat(view.eventReason()).isEqualTo(reason);
        }

        @Test
        @DisplayName("should give empty text for a failed event that came back without code, reason or reference")
        void shouldGiveEmptyEventDetail_whenEventCarriesNone() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED)
                    .withFailedEvent(CmsEventResult.notSent("createHubTopic", CmsEventResult.Outcome.BUSY, null)));

            assertThat(view.failedEvent()).isEqualTo("createHubTopic");
            assertThat(view.eventCode()).isEmpty();
            assertThat(view.eventReason()).isEmpty();
            assertThat(view.supportRef()).isEmpty();
            assertThat(view.message()).isEqualTo(consent("msg.context.BUSY"));
        }

        @Test
        @DisplayName("should read a context failure without an event as no answer")
        void shouldTreatMissingEvent_asNoAnswer() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONTEXT_FAILED));

            assertThat(view.message()).isEqualTo(consent("msg.context.NO_ANSWER"));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.TRY_AGAIN,
                    DhdrConsentStepViewModel.CANCEL);
            assertThat(view.failedEvent()).isEmpty();
        }

        @Test
        @DisplayName("should offer Try again, Connect ONE ID and Cancel when Patient-open was refused")
        void shouldOfferRetryOrConnect_whenPatientOpenRefused() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.PATIENT_OPEN_REFUSED)
                    .withFailedEvent(failed(CmsEventResult.Outcome.REFUSED)));

            assertThat(view.message()).isEqualTo(consent("msg.patientOpenRefused"));
            assertThat(view.level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.TRY_AGAIN,
                    DhdrConsentStepViewModel.CONNECT, DhdrConsentStepViewModel.CANCEL);
            assertThat(view.failedEvent()).isEqualTo("Patient-open");
            assertThat(view.eventCode()).isEqualTo("FAKE-CM-1");
            assertThat(view.supportRef()).isEqualTo("FAKE-SUP-1");
        }

        @Test
        @DisplayName("should offer Connect ONE ID when the connection must be renewed")
        void shouldOfferConnect_whenConnectRequired() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.CONNECT_REQUIRED));

            assertThat(view.message()).isEqualTo(consent("msg.CONNECT_REQUIRED"));
            assertThat(view.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.CONNECT);
        }

        @Test
        @DisplayName("should offer the organisation picker when it is waiting for the user")
        void shouldOfferOrganisationPicker_whenStepAuthorityPending() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.AUTHORITY_PENDING));

            assertThat(view.message()).isEqualTo(consent("msg.AUTHORITY_PENDING"));
            assertThat(view.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.PICK_ORGANISATION);
        }
    }

    @Nested
    @DisplayName("a step that did not start")
    class NotStarted {

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentStepViewModelAssemblerUnitTest#notStartedDetails")
        @DisplayName("should have English wording for every reason the service can give")
        void shouldWordEveryDetail_fromBundle(String detail) {
            assertThat(BUNDLE.containsKey(KEY + "msg.notStarted." + detail)).as(detail).isTrue();

            DhdrConsentStepViewModel view = assemble(notStarted(detail, List.of()));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted." + detail));
            assertThat(view.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(view.finalOutcome()).isEqualTo("NOT_STARTED");
        }

        @Test
        @DisplayName("should list what DHDR's setup lacks with the setup labels")
        void shouldWordSetupItems_whenNotSetUp() {
            List<String> missing = names(DhdrAvailability.Missing.values());

            DhdrConsentStepViewModel view = assemble(notStarted(DhdrConsentOverrideService.DETAIL_NOT_SET_UP, missing));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.NOT_SET_UP"));
            assertThat(view.items()).containsExactlyElementsOf(
                    missing.stream().map(item -> history("label.setup." + item)).toList());
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.SEARCH_AGAIN);
        }

        @Test
        @DisplayName("should word every Context Management address problem")
        void shouldWordCmsProblems_whenCmsNotSetUp() {
            List<String> problems = names(CmsEndpoint.Problem.values());

            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_CMS_NOT_SET_UP, problems));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.CMS_NOT_SET_UP"));
            assertThat(view.items()).containsExactlyElementsOf(
                    problems.stream().map(problem -> consent("setup.cms." + problem)).toList());
        }

        @Test
        @DisplayName("should word every viewlet launch problem")
        void shouldWordViewletProblems_whenViewletNotSetUp() {
            List<String> problems = names(PcoiViewletLaunch.Problem.values());

            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_VIEWLET_NOT_SET_UP, problems));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.VIEWLET_NOT_SET_UP"));
            assertThat(view.items()).containsExactlyElementsOf(
                    problems.stream().map(problem -> consent("setup.viewlet." + problem)).toList());
        }

        @Test
        @DisplayName("should word the chart's missing items with the DHDR page's item labels")
        void shouldWordPatientItems_whenPatientDataMissing() {
            List<String> items = names(DhdrPatientIdentity.Item.values());

            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_PATIENT_DATA_MISSING, items));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.PATIENT_DATA_MISSING"));
            assertThat(view.items()).containsExactlyElementsOf(
                    items.stream().map(item -> history("label.item." + item)).toList());
        }

        @Test
        @DisplayName("should word every item Context Management may find missing from the patient")
        void shouldWordCmsPatientItems_whenPatientOpenLackedData() {
            List<String> items = names(CmsPatientContext.Item.values());

            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_PATIENT_DATA_MISSING, items));

            assertThat(view.items()).hasSameSizeAs(items).doesNotContainAnyElementsOf(items)
                    .allSatisfy(item -> assertThat(item).doesNotStartWith("dhdr."));
            assertThat(view.items()).contains(history("label.item.HEALTH_CARD_NUMBER"), consent("item.GIVEN_NAME"),
                    consent("item.FAMILY_NAME"));
        }

        @Test
        @DisplayName("should word every item the user's own record may lack")
        void shouldWordUserItems_whenUserDataMissing() {
            List<String> items = names(CmsUserContext.Item.values());

            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_USER_DATA_MISSING, items));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.USER_DATA_MISSING"));
            assertThat(view.items()).containsExactlyElementsOf(
                    items.stream().map(item -> consent("item." + item)).toList());
        }

        @Test
        @DisplayName("should offer Connect ONE ID, not a new search, when the connection is about to run out")
        void shouldOfferConnect_whenConnectionEnding() {
            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_CONNECTION_ENDING, List.of()));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.CONNECTION_ENDING"));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.CONNECT);
        }

        @Test
        @DisplayName("should offer a new search when no consent target is set up")
        void shouldOfferSearchAgain_whenConsentTargetsMissing() {
            DhdrConsentStepViewModel view = assemble(
                    notStarted(DhdrConsentOverrideService.DETAIL_CONSENT_TARGETS_MISSING, List.of()));

            assertThat(view.message()).isEqualTo(consent("msg.notStarted.CONSENT_TARGETS_MISSING"));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.SEARCH_AGAIN);
            assertThat(view.items()).isEmpty();
        }

        @Test
        @DisplayName("should use the general wording for an unknown reason and show an unknown item by its name")
        void shouldUseGeneralWording_forUnknownDetail() {
            DhdrConsentStepViewModel unknown = assemble(notStarted("FAKE_DETAIL", List.of("FAKE_ITEM")));
            DhdrConsentStepViewModel none = assemble(notStarted(null, List.of()));

            assertThat(unknown.message()).isEqualTo(consent("msg.notStarted.other"));
            assertThat(unknown.items()).containsExactly("FAKE_ITEM");
            assertThat(unknown.actions()).containsExactly(DhdrConsentStepViewModel.SEARCH_AGAIN);
            assertThat(none.message()).isEqualTo(consent("msg.notStarted.other"));
        }
    }

    @Nested
    @DisplayName("the viewlet's outcome")
    class Outcomes {

        private DhdrConsentStepViewModel recorded(DhdrConsentCodes.FinalOutcome outcome) {
            return assemble(step(DhdrConsentStep.Status.OUTCOME_RECORDED).withFinalOutcome(outcome));
        }

        @Test
        @DisplayName("should report a reported override as a success")
        void shouldReportSuccess_whenOverrideReported() {
            DhdrConsentStepViewModel view = recorded(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED);

            assertThat(view.level()).isEqualTo("success");
            assertThat(view.message()).isEqualTo(consent("msg.outcome.OVERRIDE_REPORTED"));
            assertThat(view.toast()).isFalse();
            assertThat(view.actions()).isEmpty();
            assertThat(view.finalOutcome()).isEqualTo("OVERRIDE_REPORTED");
        }

        @Test
        @DisplayName("should report a viewlet error as a danger")
        void shouldReportDanger_whenViewletError() {
            DhdrConsentStepViewModel view = recorded(DhdrConsentCodes.FinalOutcome.VIEWLET_ERROR);

            assertThat(view.level()).isEqualTo(DhdrNotice.DANGER);
            assertThat(view.message()).isEqualTo(consent("msg.outcome.VIEWLET_ERROR"));
            assertThat(view.actions()).isEmpty();
        }

        @Test
        @DisplayName("should show the mandated cancellation wording, kept on screen, when cancelled in the viewlet")
        void shouldShowMandatedCancellation_whenViewletCancelled() {
            DhdrConsentStepViewModel view = recorded(DhdrConsentCodes.FinalOutcome.VIEWLET_CANCELLED);

            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.message()).isEqualTo(DhdrMessages.CONSENT_CANCELLED);
            assertThat(view.toast()).isFalse();
        }

        @Test
        @DisplayName("should say the viewlet closed without a result")
        void shouldReportNoResult_whenViewletClosedSilently() {
            DhdrConsentStepViewModel view = recorded(DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED);

            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.message()).isEqualTo(consent("msg.outcome.NO_RESULT_REPORTED"));
            assertThat(view.actions()).isEmpty();
        }

        @Test
        @DisplayName("should show the mandated cancellation wording briefly when the context was abandoned")
        void shouldShowCancellationToast_whenContextAbandoned() {
            DhdrConsentStepViewModel view = recorded(DhdrConsentCodes.FinalOutcome.CONTEXT_ABANDONED);

            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.message()).isEqualTo(DhdrMessages.CONSENT_CANCELLED);
            assertThat(view.toast()).isTrue();
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.FinalOutcome.class, names = {"VIEWLET_NOT_LOADED", "ORGANISATION_SWITCH", "SUPERSEDED"})
        @DisplayName("should warn and offer a new search when the viewlet ended without a result")
        void shouldOfferSearchAgain_whenViewletEndedEarly(DhdrConsentCodes.FinalOutcome outcome) {
            DhdrConsentStepViewModel view = recorded(outcome);

            assertThat(view.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(view.message()).isEqualTo(consent("msg.outcome." + outcome.name()));
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.SEARCH_AGAIN);
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.FinalOutcome.class, names = {"REFUSED", "CANCELLED", "WINDOW_LEFT", "CONNECTION_CHANGED", "NOT_STARTED", "LAPSED"})
        @DisplayName("should say nothing for an outcome the page does not report")
        void shouldStayQuiet_forUnreportedOutcomes(DhdrConsentCodes.FinalOutcome outcome) {
            DhdrConsentStepViewModel view = recorded(outcome);

            assertThat(view.message()).isEmpty();
            assertThat(view.level()).isEqualTo(DhdrNotice.INFO);
            assertThat(view.actions()).isEmpty();
            assertThat(view.finalOutcome()).isEqualTo(outcome.name());
        }

        @Test
        @DisplayName("should say nothing for an outcome step that names no outcome")
        void shouldStayQuiet_whenOutcomeMissing() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.OUTCOME_RECORDED));

            assertThat(view.message()).isEmpty();
            assertThat(view.finalOutcome()).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(DhdrConsentCodes.FinalOutcome.class)
        @DisplayName("should never show a raw bundle key for any recorded outcome")
        void shouldWordEveryOutcome_fromBundle(DhdrConsentCodes.FinalOutcome outcome) {
            assertThat(recorded(outcome).message()).doesNotStartWith("dhdr.");
        }
    }

    @Nested
    @DisplayName("a finished or lost step")
    class Closing {

        @ParameterizedTest
        @EnumSource(value = DhdrConsentStep.Status.class, names = {"SESSION_SUPERSEDED", "SEARCH_TOO_OLD", "FINISHED", "CONNECTION_CHANGED", "CONFLICT", "NOT_FOUND"})
        @DisplayName("should warn with the status's own wording and offer a new search")
        void shouldOfferSearchAgain_forClosingStatuses(DhdrConsentStep.Status status) {
            DhdrConsentStepViewModel view = assemble(DhdrConsentStep.of(status, OVERRIDE));

            assertThat(view.message()).isEqualTo(consent("msg." + status.name()));
            assertThat(view.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(view.toast()).isFalse();
            assertThat(view.actions()).containsExactly(DhdrConsentStepViewModel.SEARCH_AGAIN);
        }
    }

    @Nested
    @DisplayName("the close notices")
    class Notices {

        private DhdrConsentStepViewModel closed(DhdrConsentCodes.CloseStatus close) {
            return assemble(step(DhdrConsentStep.Status.OUTCOME_RECORDED)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED)
                    .withOutcome(close, PcoiViewletMessage.NONE, null));
        }

        private DhdrConsentStepViewModel tookOver(DhdrConsentCodes.CloseStatus close) {
            return assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(LAUNCH, NOW.plusSeconds(600), null)
                    .withSupersededClose(close));
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"FAILED", "NOT_SENT"})
        @DisplayName("should tell the user when this session's Patient-close did not go through")
        void shouldShowCloseNotice_whenCloseNotAcknowledged(DhdrConsentCodes.CloseStatus close) {
            assertThat(closed(close).closeNotice()).isEqualTo(consent("msg.close." + close.name()));
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"ACKNOWLEDGED", "NOT_NEEDED"})
        @DisplayName("should say nothing of a close that was acknowledged or not needed")
        void shouldOmitCloseNotice_whenCloseFine(DhdrConsentCodes.CloseStatus close) {
            assertThat(closed(close).closeNotice()).isEmpty();
        }

        @Test
        @DisplayName("should say nothing of a close the step did not report")
        void shouldOmitCloseNotice_whenCloseUnknown() {
            assertThat(closed(null).closeNotice()).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"FAILED", "NOT_SENT"})
        @DisplayName("should say the taken-over session's context could not be closed")
        void shouldShowSupersededProblem_whenTakenOverCloseFailed(DhdrConsentCodes.CloseStatus close) {
            DhdrConsentStepViewModel view = tookOver(close);

            assertThat(view.supersededNotice()).isEqualTo(consent("msg.superseded." + close.name()));
            assertThat(view.closeNotice()).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"ACKNOWLEDGED", "NOT_NEEDED"})
        @DisplayName("should say the taken-over session was closed")
        void shouldShowSupersededClosed_whenTakenOverCloseFine(DhdrConsentCodes.CloseStatus close) {
            assertThat(tookOver(close).supersededNotice()).isEqualTo(consent("msg.superseded.CLOSED"));
        }

        @Test
        @DisplayName("should say nothing of a take-over when there was none")
        void shouldOmitSupersededNotice_withoutTakeOver() {
            assertThat(tookOver(null).supersededNotice()).isEmpty();
        }
    }

    @Nested
    @DisplayName("the viewlet launch")
    class Launch {

        @Test
        @DisplayName("should give the launch and count every limit from the moment of the reply")
        void shouldGiveLaunchAndCountdowns_forViewletReady() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(LAUNCH,
                    NOW.plusSeconds(600), new DhdrSessionLimits(900, NOW.plusSeconds(3600), 30)));

            assertThat(view.launchUrl()).isEqualTo(LAUNCH_URL);
            assertThat(view.viewletOrigin()).isEqualTo(ORIGIN);
            assertThat(view.viewletEndpoint()).isEqualTo(ORIGIN + "/pcoi");
            assertThat(view.usableSeconds()).isEqualTo(600L);
            assertThat(view.idleSeconds()).isEqualTo(900);
            assertThat(view.loadSeconds()).isEqualTo(30);
            assertThat(view.fixedEndSeconds()).isEqualTo(3600L);
            assertThat(view.message()).isEmpty();
        }

        @Test
        @DisplayName("should count a time already past as zero")
        void shouldCountZero_whenLimitsAlreadyPassed() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(LAUNCH,
                    NOW.minusSeconds(5), new DhdrSessionLimits(900, NOW.minusSeconds(1), 30)));

            assertThat(view.usableSeconds()).isZero();
            assertThat(view.fixedEndSeconds()).isZero();
        }

        @Test
        @DisplayName("should leave out the times the step does not know")
        void shouldLeaveOutUnknownTimes_forViewletReady() {
            DhdrConsentStepViewModel noEnd = assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(LAUNCH,
                    null, new DhdrSessionLimits(900, null, 30)));
            DhdrConsentStepViewModel noLimits = assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(LAUNCH,
                    NOW.plusSeconds(60), null));

            assertThat(noEnd.usableSeconds()).isNull();
            assertThat(noEnd.fixedEndSeconds()).isNull();
            assertThat(noEnd.idleSeconds()).isEqualTo(900);
            assertThat(noEnd.loadSeconds()).isEqualTo(30);
            assertThat(noLimits.usableSeconds()).isEqualTo(60L);
            assertThat(noLimits.idleSeconds()).isNull();
            assertThat(noLimits.loadSeconds()).isNull();
            assertThat(noLimits.fixedEndSeconds()).isNull();
            assertThat(noLimits.launchUrl()).isEqualTo(LAUNCH_URL);
        }

        @Test
        @DisplayName("should give no launch fields for a launch that cannot be used")
        void shouldOmitLaunch_whenLaunchUnusable() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(
                    PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED), NOW.plusSeconds(600),
                    new DhdrSessionLimits(900, NOW.plusSeconds(3600), 30)));

            assertThat(view.launchUrl()).isEmpty();
            assertThat(view.viewletOrigin()).isEmpty();
            assertThat(view.viewletEndpoint()).isEmpty();
            assertThat(view.usableSeconds()).isNull();
            assertThat(view.idleSeconds()).isNull();
            assertThat(view.loadSeconds()).isNull();
            assertThat(view.fixedEndSeconds()).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentStep.Status.class, mode = EnumSource.Mode.EXCLUDE, names = {"VIEWLET_READY"})
        @DisplayName("should give the launch only to a step that is ready to open the viewlet")
        void shouldOmitLaunch_forOtherStatuses(DhdrConsentStep.Status status) {
            DhdrConsentStepViewModel view = assemble(step(status).withLaunch(LAUNCH, NOW.plusSeconds(600),
                    new DhdrSessionLimits(900, NOW.plusSeconds(3600), 30)));

            assertThat(view.launchUrl()).isEmpty();
            assertThat(view.viewletOrigin()).isEmpty();
            assertThat(view.viewletEndpoint()).isEmpty();
            assertThat(view.usableSeconds()).isNull();
            assertThat(view.idleSeconds()).isNull();
            assertThat(view.loadSeconds()).isNull();
            assertThat(view.fixedEndSeconds()).isNull();
        }

        @Test
        @DisplayName("should keep the launch address, its hub topic and authorisation out of the reply's text form")
        void shouldHideLaunchUrl_inToString() {
            DhdrConsentStepViewModel view = assemble(step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(LAUNCH,
                    NOW.plusSeconds(600), new DhdrSessionLimits(900, null, 30)));

            assertThat(view.toString()).contains("VIEWLET_READY").contains("overrideRef=7")
                    .doesNotContain(LAUNCH_URL).doesNotContain("FAKE-TOPIC").doesNotContain("FAKE-AUTH")
                    .doesNotContain(ORIGIN);
        }
    }
}
