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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentStepViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSearchResultViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentContextCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentDecisionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentSessionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletAttemptCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletOutcomeCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSessionLimits;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrEmrMedicationLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrPatientIdentityLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentDecisionValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentStepValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The five consent step routes of the DHDR page (plan section 6): each checks the user's right to
 * read the patient's prescriptions before anything else, refuses anything but POST, hides itself
 * while DHDR is switched off, answers values it does not accept with 400, writes the step as JSON
 * with the step's HTTP status, keeps an unexpected failure's text off the page, and audits only
 * codes. Every patient, user and address is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR consent step actions")
class DhdrConsentActionsUnitTest {

    private static final int DEMO = 123;
    private static final String PROVIDER = "999998";
    private static final long OVERRIDE = 7L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(DhdrText.BUNDLE, Locale.ENGLISH);
    private static final String VIEWLET_ORIGIN = "https://viewlet.fake.example";
    private static final String VIEWLET_ENDPOINT = VIEWLET_ORIGIN + "/pcoi";
    private static final String LAUNCH_URL =
            VIEWLET_ENDPOINT + "?launch=FAKE-TOPIC&iss=https%3A%2F%2Ffhir.fake.example&inheritanceID=FAKE-AUTH";
    private static final String FAILURE_TEXT = "FAKE detail that must not reach the page";
    private static final String REASON = "FAKE reason typed at the prompt";
    /** Marks a parameter a parameterized case does not post. */
    private static final String ABSENT = "ABSENT";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo loggedIn = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DhdrAvailabilityResolver availabilityResolver = mock(DhdrAvailabilityResolver.class);
    private final DhdrConsentOverrideService consentService = mock(DhdrConsentOverrideService.class);
    private final DhdrSearchService searchService = mock(DhdrSearchService.class);
    private final DhdrConsentStepViewModelAssembler assembler = new DhdrConsentStepViewModelAssembler(
            new DhdrSearchResultViewModelAssembler(mock(DhdrPatientIdentityLoader.class),
                    mock(DhdrEmrMedicationLoader.class)));
    private final DhdrConsentStepValidator stepValidator = new DhdrConsentStepValidator(
            new OneIdDeploymentTrustRoots("fake-deployment", Set.of(), Set.of(), Set.of(VIEWLET_ORIGIN), null, null,
                    null, null, false),
            new PcoiViewletMessageParser());
    private final DhdrSettings settings = new DhdrSettings(true, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025,
            "dhdr/Bundle", "FHIR_iss", "PCOI_url", "hub.url", List.of("FAKE-TARGET"), DhdrSearchDefault.STANDARD,
            LocalDate.of(1900, 1, 1), 50, 1000, 120, 300, "https://fake.example/dhdr", null, null, 1L);
    private final DhdrAvailability available = DhdrAvailability.available(settings);

    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<LogAction> log;

    @BeforeEach
    void setUp() {
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedIn);
        log = mockStatic(LogAction.class);
        when(loggedIn.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMO))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(true);
        when(availabilityResolver.resolve()).thenReturn(available);
        when(searchService.today()).thenReturn(TODAY);
        request.setParameter("demographicNo", String.valueOf(DEMO));
        request.setContextPath("/carlos");
    }

    @AfterEach
    void tearDown() {
        log.close();
        login.close();
    }

    // ------------------------------------------------------------------ shared helpers

    private void posting(String... namesAndValues) {
        request.setMethod("POST");
        for (int i = 0; i < namesAndValues.length; i += 2) {
            if (!ABSENT.equals(namesAndValues[i + 1])) {
                request.setParameter(namesAndValues[i], namesAndValues[i + 1]);
            }
        }
    }

    private String body() throws Exception {
        return response.getContentAsString(StandardCharsets.UTF_8);
    }

    private JsonNode json() throws Exception {
        return new ObjectMapper().readTree(body());
    }

    private static String consent(String key) {
        return BUNDLE.getString("dhdr.history.consent." + key);
    }

    private static List<String> texts(JsonNode array) {
        assertThat(array.isArray()).isTrue();
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    private static DhdrConsentStep step(DhdrConsentStep.Status status) {
        return DhdrConsentStep.of(status, OVERRIDE).withDecision(DhdrConsentCodes.Decision.CONTINUE);
    }

    private static DhdrConsentStep viewletReady(Instant usableUntil) {
        return step(DhdrConsentStep.Status.VIEWLET_READY).withLaunch(
                PcoiViewletLaunch.of(VIEWLET_ORIGIN, "/pcoi", LAUNCH_URL), usableUntil,
                new DhdrSessionLimits(900, null, 30));
    }

    private void assertRefusedWithoutRxRead(PageSupport action) {
        request.setMethod("POST");
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMO))).thenReturn(false);

        assertThatThrownBy(() -> PageRequests.call(action, "execute", request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(consentService, availabilityResolver, searchService);
        log.verifyNoInteractions();
    }

    private void assertGetRejected(PageSupport action) throws Exception {
        request.setMethod("GET");
        request.setParameter("overrideRef", "7");

        assertThat(PageRequests.answer(action, "execute", security, request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(consentService, availabilityResolver, searchService);
        log.verifyNoInteractions();
    }

    private void assertHiddenWhileSwitchedOff(PageSupport action) throws Exception {
        request.setMethod("POST");
        request.setParameter("overrideRef", "7");
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.disabled(settings));

        assertThat(PageRequests.call(action, "execute", request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(consentService, searchService);
        log.verifyNoInteractions();
    }

    private void assertInvalid(PageSupport action, String... errors) throws Exception {
        assertThat(PageRequests.call(action, "execute", request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode reply = json();
        assertThat(reply.get("status").asText()).isEqualTo(DhdrConsentReplies.INVALID);
        assertThat(reply.get("message").asText()).isEqualTo(consent("msg.INVALID"));
        if (errors.length == 0) {
            assertThat(texts(reply.get("errors"))).isEmpty();
        } else {
            assertThat(texts(reply.get("errors"))).containsExactly(errors);
        }
        verifyNoInteractions(consentService);
        log.verifyNoInteractions();
    }

    private void assertInternalError(PageSupport action) throws Exception {
        assertThat(PageRequests.call(action, "execute", request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(503);
        JsonNode reply = json();
        assertThat(reply.get("status").asText()).isEqualTo(DhdrConsentReplies.INTERNAL_ERROR);
        assertThat(reply.get("message").asText()).isEqualTo(consent("msg.INTERNAL_ERROR"));
        assertThat(body()).doesNotContain("FAKE detail").doesNotContain("IllegalStateException");
        log.verifyNoInteractions();
    }

    // ------------------------------------------------------------------ the routes

    @Nested
    @DisplayName("dhdr/consentDecision")
    class Decision {

        private final RecordDhdrConsentDecisionController action = new RecordDhdrConsentDecisionController(security,
                providerOf(availabilityResolver), providerOf(new DhdrConsentDecisionValidator()), providerOf(consentService), providerOf(searchService), providerOf(assembler));

        private void decided(DhdrConsentStep step) {
            when(consentService.decide(any(), any(), any(), any(), any())).thenReturn(step);
        }

        @Test
        @DisplayName("should record a refusal, answer with the mandated wording and audit the codes")
        void shouldRecordRefusal_withMandatedWording() throws Exception {
            posting("searchRef", "41", "decision", "REFUSE", "reason", "  " + REASON + " ");
            decided(DhdrConsentStep.of(DhdrConsentStep.Status.DECISION_RECORDED, OVERRIDE)
                    .withDecision(DhdrConsentCodes.Decision.REFUSE)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.REFUSED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).decide(eq(request), eq(PROVIDER), eq(Locale.ENGLISH), same(available),
                    eq(new DhdrConsentDecisionCommand(DEMO, 41L, DhdrConsentCodes.Decision.REFUSE, REASON)));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            JsonNode reply = json();
            assertThat(reply.get("status").asText()).isEqualTo("DECISION_RECORDED");
            assertThat(reply.get("overrideRef").asText()).isEqualTo("7");
            assertThat(reply.get("decision").asText()).isEqualTo("REFUSE");
            assertThat(reply.get("finalOutcome").asText()).isEqualTo("REFUSED");
            assertThat(reply.get("message").asText()).isEqualTo(DhdrMessages.CONSENT_REFUSED);
            assertThat(reply.get("toast").asBoolean()).isTrue();
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.ADD, LogConst.CON_DHDR, "123", "123",
                    "consent decision REFUSE DECISION_RECORDED"));
        }

        @ParameterizedTest
        @EnumSource(DhdrConsentCodes.Decision.class)
        @DisplayName("should keep the reason the user typed out of the audit row and the reply")
        void shouldKeepReasonOutOfAudit_forEveryDecision(DhdrConsentCodes.Decision decision) throws Exception {
            posting("searchRef", "41", "decision", decision.name(), "reason", REASON);
            decided(DhdrConsentStep.of(DhdrConsentStep.Status.DECISION_RECORDED, OVERRIDE).withDecision(decision));

            action.execute(request, response);

            ArgumentCaptor<String> data = ArgumentCaptor.forClass(String.class);
            log.verify(() -> LogAction.addLog(eq(loggedIn), eq(LogConst.ADD), eq(LogConst.CON_DHDR), eq("123"),
                    eq("123"), data.capture()));
            assertThat(data.getValue()).isEqualTo("consent decision " + decision.name() + " DECISION_RECORDED")
                    .doesNotContain(REASON).doesNotContain("FAKE");
            assertThat(body()).doesNotContain(REASON);
        }

        @Test
        @DisplayName("should hand Continue's launch to the page, with its limits and the address escaped in JSON")
        void shouldGiveViewletLaunch_whenContinueAcknowledged() throws Exception {
            posting("searchRef", "41", "decision", "CONTINUE");
            decided(viewletReady(Instant.now().plusSeconds(600)));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).decide(any(), any(), any(), any(),
                    eq(new DhdrConsentDecisionCommand(DEMO, 41L, DhdrConsentCodes.Decision.CONTINUE, null)));
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode reply = json();
            assertThat(reply.get("status").asText()).isEqualTo("VIEWLET_READY");
            assertThat(reply.get("launchUrl").asText()).isEqualTo(LAUNCH_URL);
            assertThat(reply.get("viewletOrigin").asText()).isEqualTo(VIEWLET_ORIGIN);
            assertThat(reply.get("viewletEndpoint").asText()).isEqualTo(VIEWLET_ENDPOINT);
            assertThat(reply.get("usableSeconds").asLong()).isBetween(590L, 600L);
            assertThat(reply.get("idleSeconds").asInt()).isEqualTo(900);
            assertThat(reply.get("loadSeconds").asInt()).isEqualTo(30);
            assertThat(reply.get("fixedEndSeconds").isNull()).isTrue();
            assertThat(body()).doesNotContain("&inheritanceID").contains("\\u0026inheritanceID");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.ADD, LogConst.CON_DHDR, "123", "123",
                    "consent decision CONTINUE VIEWLET_READY"));
        }

        @Test
        @DisplayName("should answer 409 and offer a new search when the blocked search is too old")
        void shouldAnswerConflict_whenSearchTooOld() throws Exception {
            posting("searchRef", "41", "decision", "CONTINUE");
            decided(DhdrConsentStep.of(DhdrConsentStep.Status.SEARCH_TOO_OLD, null)
                    .withDecision(DhdrConsentCodes.Decision.CONTINUE));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(409);
            JsonNode reply = json();
            assertThat(reply.get("status").asText()).isEqualTo("SEARCH_TOO_OLD");
            assertThat(reply.get("overrideRef").asText()).isEmpty();
            assertThat(reply.get("message").asText()).isEqualTo(consent("msg.SEARCH_TOO_OLD"));
            assertThat(texts(reply.get("actions"))).containsExactly("SEARCH_AGAIN");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.ADD, LogConst.CON_DHDR, "123", "123",
                    "consent decision CONTINUE SEARCH_TOO_OLD"));
        }

        @Test
        @DisplayName("should answer 404 for a search that is not this user's blocked search")
        void shouldAnswerNotFound_whenSearchNotUsers() throws Exception {
            posting("searchRef", "41", "decision", "REFUSE");
            decided(DhdrConsentStep.notFound());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(json().get("status").asText()).isEqualTo("NOT_FOUND");
            assertThat(json().get("message").asText()).isEqualTo(consent("msg.NOT_FOUND"));
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.ADD, LogConst.CON_DHDR, "123", "123",
                    "consent decision REFUSE NOT_FOUND"));
        }

        @Test
        @DisplayName("should go on while DHDR is switched on but not set up, handing the service that reading")
        void shouldPassAvailability_whenNotSetUp() throws Exception {
            DhdrAvailability notSetUp = DhdrAvailability.notSetUp(List.of(DhdrAvailability.Missing.ENDPOINT_VALUE),
                    settings);
            when(availabilityResolver.resolve()).thenReturn(notSetUp);
            posting("searchRef", "41", "decision", "CANCEL");
            decided(DhdrConsentStep.of(DhdrConsentStep.Status.DECISION_RECORDED, OVERRIDE)
                    .withDecision(DhdrConsentCodes.Decision.CANCEL)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.CANCELLED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).decide(any(), any(), any(), same(notSetUp), any());
            assertThat(json().get("message").asText()).isEqualTo(DhdrMessages.CONSENT_CANCELLED);
        }

        @Test
        @DisplayName("should answer 400 with every value at fault, and record nothing, for a bad decision")
        void shouldRejectDecision_whenValuesInvalid() throws Exception {
            posting("searchRef", "abc", "decision", "MAYBE", "reason", "r".repeat(513));

            assertInvalid(action, DhdrConsentDecisionValidator.DECISION_INVALID,
                    DhdrConsentDecisionValidator.SEARCH_INVALID, DhdrConsentDecisionValidator.REASON_TOO_LONG);
        }

        @Test
        @DisplayName("should answer 503 without the failure's text, and audit nothing, when recording fails")
        void shouldAnswerUnavailable_whenServiceFails() throws Exception {
            posting("searchRef", "41", "decision", "CONTINUE");
            when(consentService.decide(any(), any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException(FAILURE_TEXT));

            assertInternalError(action);
        }

        @Test
        @DisplayName("should let a refusal from the service through rather than answer 503")
        void shouldRethrowRefusal_fromService() {
            posting("searchRef", "41", "decision", "CONTINUE");
            when(consentService.decide(any(), any(), any(), any(), any()))
                    .thenThrow(new SecurityException("missing required sec object (_rx)"));

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);

            assertThat(response.getContentAsByteArray()).isEmpty();
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should refuse a user without prescription read for the patient before anything else")
        void shouldRefuse_withoutRxRead() {
            posting("searchRef", "41", "decision", "REFUSE");

            assertRefusedWithoutRxRead(action);
        }

        @Test
        @DisplayName("should refuse a user who may not open the patient's record")
        void shouldRefuse_withoutRecordAccess() {
            posting("searchRef", "41", "decision", "REFUSE");
            when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(false);

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_rx)");
            verifyNoInteractions(consentService, availabilityResolver);
        }

        @Test
        @DisplayName("should refuse a request that names no patient")
        void shouldRefuse_withoutPatient() {
            posting("searchRef", "41", "decision", "REFUSE");
            request.removeParameter("demographicNo");

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);
            verifyNoInteractions(consentService, availabilityResolver);
        }

        @Test
        @DisplayName("should answer 405 with Allow POST to a GET and touch nothing")
        void shouldRejectGet_withMethodNotAllowed() throws Exception {
            assertGetRejected(action);
        }

        @Test
        @DisplayName("should answer 404 while DHDR is switched off")
        void shouldHideRoute_whenSwitchedOff() throws Exception {
            assertHiddenWhileSwitchedOff(action);
        }
    }

    @Nested
    @DisplayName("dhdr/consentContext")
    class Context {

        private final SubmitDhdrConsentContextController action = new SubmitDhdrConsentContextController(security,
                providerOf(availabilityResolver), providerOf(stepValidator), providerOf(consentService), providerOf(searchService), providerOf(assembler));

        private void continued(DhdrConsentStep step) {
            when(consentService.continueContext(any(), any(), any(), any(), any())).thenReturn(step);
        }

        @Test
        @DisplayName("should send the context again and offer Try again when an event is not acknowledged")
        void shouldRetryContext_forOwnDecision() throws Exception {
            posting("overrideRef", "7");
            continued(step(DhdrConsentStep.Status.CONTEXT_FAILED).withFailedEvent(new CmsEventResult("Patient-open",
                    CmsEventResult.Outcome.NO_ANSWER, null, null, null, List.of(), "FAKE-TOPIC", 3, "evt-1",
                    "FAKE-SUP-1", List.of())));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).continueContext(eq(request), eq(PROVIDER), eq(Locale.ENGLISH), same(available),
                    eq(new DhdrConsentContextCommand(DEMO, OVERRIDE, null)));
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode reply = json();
            assertThat(reply.get("status").asText()).isEqualTo("CONTEXT_FAILED");
            assertThat(reply.get("message").asText()).isEqualTo(consent("msg.context.NO_ANSWER"));
            assertThat(texts(reply.get("actions"))).containsExactly("TRY_AGAIN", "CANCEL");
            assertThat(reply.get("failedEvent").asText()).isEqualTo("Patient-open");
            assertThat(reply.get("supportRef").asText()).isEqualTo("FAKE-SUP-1");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent context CONTEXT_FAILED"));
        }

        @Test
        @DisplayName("should close the other session when asked to take it over, and say so")
        void shouldTakeOverOtherSession_whenAsked() throws Exception {
            posting("overrideRef", "7", "takeOver", "true", "takeOverRef", "8");
            continued(viewletReady(Instant.now().plusSeconds(600))
                    .withSupersededClose(DhdrConsentCodes.CloseStatus.ACKNOWLEDGED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).continueContext(any(), any(), any(), any(),
                    eq(new DhdrConsentContextCommand(DEMO, OVERRIDE, 8L)));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(json().get("supersededNotice").asText()).isEqualTo(consent("msg.superseded.CLOSED"));
            assertThat(json().get("launchUrl").asText()).isEqualTo(LAUNCH_URL);
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent context takeover VIEWLET_READY"));
        }

        @Test
        @DisplayName("should offer to take over when the user has another consent session open")
        void shouldOfferTakeOver_whenOtherSessionOpen() throws Exception {
            posting("overrideRef", "7", "takeOver", "false");
            continued(step(DhdrConsentStep.Status.OTHER_SESSION_OPEN)
                    .withOtherSession(8L, Instant.parse("2026-12-08T14:05:00Z")));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).continueContext(any(), any(), any(), any(),
                    eq(new DhdrConsentContextCommand(DEMO, OVERRIDE, null)));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(texts(json().get("actions"))).containsExactly("TAKE_OVER", "CANCEL");
            assertThat(json().get("otherStartedAt").asText()).isNotEmpty();
            assertThat(json().get("otherRef").asText()).isEqualTo("8");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent context OTHER_SESSION_OPEN"));
        }

        @Test
        @DisplayName("should refuse a take-over that does not name the other session, and send nothing")
        void shouldRefuseTakeOver_whenOtherSessionNotNamed() throws Exception {
            posting("overrideRef", "7", "takeOver", "true");

            assertInvalid(action);
        }

        @ParameterizedTest
        @CsvSource({"NOT_STARTED,200", "FINISHED,409", "CONNECTION_CHANGED,409", "CONFLICT,409", "NOT_FOUND,404"})
        @DisplayName("should write the step with its own HTTP status and audit its code")
        void shouldAnswerStepStatus_forEachOutcome(DhdrConsentStep.Status status, int httpStatus) throws Exception {
            posting("overrideRef", "7");
            continued(step(status));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(httpStatus);
            assertThat(json().get("status").asText()).isEqualTo(status.name());
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent context " + status.name()));
        }

        @ParameterizedTest
        @CsvSource({"abc,ABSENT", "0,ABSENT", "ABSENT,true", "7,yes", "7,TRUE"})
        @DisplayName("should answer 400, and send nothing, for a bad decision number or take-over flag")
        void shouldRejectContext_whenValuesInvalid(String overrideRef, String takeOver) throws Exception {
            posting("overrideRef", overrideRef, "takeOver", takeOver);

            assertInvalid(action);
        }

        @Test
        @DisplayName("should answer 503 without the failure's text when the context step fails")
        void shouldAnswerUnavailable_whenServiceFails() throws Exception {
            posting("overrideRef", "7");
            when(consentService.continueContext(any(), any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException(FAILURE_TEXT));

            assertInternalError(action);
        }

        @Test
        @DisplayName("should refuse a user without prescription read for the patient before anything else")
        void shouldRefuse_withoutRxRead() {
            posting("overrideRef", "7");

            assertRefusedWithoutRxRead(action);
        }

        @Test
        @DisplayName("should answer 405 with Allow POST to a GET and touch nothing")
        void shouldRejectGet_withMethodNotAllowed() throws Exception {
            assertGetRejected(action);
        }

        @Test
        @DisplayName("should answer 404 while DHDR is switched off")
        void shouldHideRoute_whenSwitchedOff() throws Exception {
            assertHiddenWhileSwitchedOff(action);
        }
    }

    @Nested
    @DisplayName("dhdr/viewletAttempt")
    class Attempt {

        private final RecordDhdrViewletAttemptController action = new RecordDhdrViewletAttemptController(security,
                providerOf(availabilityResolver), providerOf(stepValidator), providerOf(consentService), providerOf(searchService), providerOf(assembler));

        private void recorded(DhdrConsentStep step) {
            when(consentService.recordAttempt(any(), any())).thenReturn(step);
        }

        @Test
        @DisplayName("should record a load of the allowed viewlet address, and write no audit row")
        void shouldRecordAttempt_forAllowedViewlet() throws Exception {
            posting("overrideRef", "7", "attemptNo", "1", "status", "LOADED", "endpoint", VIEWLET_ENDPOINT,
                    "blockedOrigin", "https://blocked.fake.example");
            recorded(step(DhdrConsentStep.Status.ATTEMPT_RECORDED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).recordAttempt(PROVIDER, new DhdrViewletAttemptCommand(DEMO, OVERRIDE, 1,
                    DhdrConsentCodes.AttemptStatus.LOADED, VIEWLET_ENDPOINT, null));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(json().get("status").asText()).isEqualTo("ATTEMPT_RECORDED");
            assertThat(json().get("message").asText()).isEmpty();
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should record the origin the page's frame policy refused")
        void shouldRecordBlockedOrigin_forBlockedLoad() throws Exception {
            posting("overrideRef", "7", "attemptNo", "2", "status", "BLOCKED", "endpoint", VIEWLET_ENDPOINT,
                    "blockedOrigin", "https://blocked.fake.example");
            recorded(step(DhdrConsentStep.Status.ATTEMPT_RECORDED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).recordAttempt(PROVIDER, new DhdrViewletAttemptCommand(DEMO, OVERRIDE, 2,
                    DhdrConsentCodes.AttemptStatus.BLOCKED, VIEWLET_ENDPOINT, "https://blocked.fake.example"));
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @ParameterizedTest
        @CsvSource({"ATTEMPT_RECORDED,200", "FINISHED,409", "CONFLICT,409", "NOT_FOUND,404"})
        @DisplayName("should write the step with its own HTTP status and never audit an attempt")
        void shouldAnswerStepStatus_forEachOutcome(DhdrConsentStep.Status status, int httpStatus) throws Exception {
            posting("overrideRef", "7", "attemptNo", "3", "status", "FAILED", "endpoint", VIEWLET_ENDPOINT);
            recorded(step(status));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(httpStatus);
            assertThat(json().get("status").asText()).isEqualTo(status.name());
            log.verifyNoInteractions();
        }

        // The cases come before the test annotation so the naming lint, which reads the first
        // line after that annotation that is not itself an annotation, finds the method's name.
        @CsvSource({
            "abc,1,LOADED,https://viewlet.fake.example/pcoi,ABSENT",
            "7,0,LOADED,https://viewlet.fake.example/pcoi,ABSENT",
            "7,4,LOADED,https://viewlet.fake.example/pcoi,ABSENT",
            "7,1,COMPLETED,https://viewlet.fake.example/pcoi,ABSENT",
            "7,1,LOADED,https://other.fake.example/pcoi,ABSENT",
            "7,1,LOADED,https://viewlet.fake.example/pcoi?launch=FAKE,ABSENT",
            "7,1,LOADED,http://viewlet.fake.example/pcoi,ABSENT",
            "7,1,LOADED,ABSENT,ABSENT",
            "7,1,BLOCKED,https://viewlet.fake.example/pcoi,https://blocked.fake.example/path"
        })
        @ParameterizedTest
        @DisplayName("should answer 400, and record nothing, for a value it does not accept")
        void shouldRejectAttempt_whenValuesInvalid(String overrideRef, String attemptNo, String status,
                String endpoint, String blockedOrigin) throws Exception {
            posting("overrideRef", overrideRef, "attemptNo", attemptNo, "status", status, "endpoint", endpoint,
                    "blockedOrigin", blockedOrigin);

            assertInvalid(action);
        }

        @Test
        @DisplayName("should answer 503 without the failure's text when the attempt cannot be recorded")
        void shouldAnswerUnavailable_whenServiceFails() throws Exception {
            posting("overrideRef", "7", "attemptNo", "1", "status", "LOADED", "endpoint", VIEWLET_ENDPOINT);
            when(consentService.recordAttempt(any(), any())).thenThrow(new IllegalStateException(FAILURE_TEXT));

            assertInternalError(action);
        }

        @Test
        @DisplayName("should refuse a user without prescription read for the patient before anything else")
        void shouldRefuse_withoutRxRead() {
            posting("overrideRef", "7", "attemptNo", "1", "status", "LOADED", "endpoint", VIEWLET_ENDPOINT);

            assertRefusedWithoutRxRead(action);
        }

        @Test
        @DisplayName("should answer 405 with Allow POST to a GET and touch nothing")
        void shouldRejectGet_withMethodNotAllowed() throws Exception {
            assertGetRejected(action);
        }

        @Test
        @DisplayName("should answer 404 while DHDR is switched off")
        void shouldHideRoute_whenSwitchedOff() throws Exception {
            assertHiddenWhileSwitchedOff(action);
        }
    }

    @Nested
    @DisplayName("dhdr/viewletOutcome")
    class Outcome {

        // A mock that runs the real validator, so the posted arrays it receives can be verified.
        private final DhdrConsentStepValidator validator =
                mock(DhdrConsentStepValidator.class, delegatesTo(stepValidator));
        private final RecordDhdrViewletOutcomeController action = new RecordDhdrViewletOutcomeController(security,
                providerOf(availabilityResolver), providerOf(validator), providerOf(consentService), providerOf(searchService), providerOf(assembler));

        private void recorded(DhdrConsentStep step) {
            when(consentService.recordOutcome(any(), any(), any(), any())).thenReturn(step);
        }

        @Test
        @DisplayName("should record the viewlet's result and answer with the search that followed")
        void shouldRecordOutcome_withSearchThatFollowed() throws Exception {
            posting("overrideRef", "7", "ending", "MESSAGE", "successCode", "PCOI_CONSENT_SUCCESS_02");
            DhdrSearchResult search = new DhdrSearchResult(DhdrSearchOutcome.NO_RECORDS, DhdrSearchPeriod.daysBack(30),
                    TODAY.minusDays(30), null, List.of(), null, List.of(), DhdrSearchResult.Truncation.NONE,
                    List.of(), List.of(), List.of(), null, null, false, null, "REF-1", 5L, "FAKE Clinic",
                    Instant.parse("2026-12-08T15:30:00Z"), "token-1");
            recorded(step(DhdrConsentStep.Status.OUTCOME_RECORDED)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED)
                    .withOutcome(DhdrConsentCodes.CloseStatus.FAILED, PcoiViewletMessage.NONE, search));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).recordOutcome(eq(request), eq(PROVIDER), same(available),
                    eq(new DhdrViewletOutcomeCommand(DEMO, OVERRIDE, DhdrConsentCodes.Ending.MESSAGE,
                            new PcoiViewletMessage(List.of("PCOI_CONSENT_SUCCESS_02"), List.of(), List.of(), 0))));
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode reply = json();
            assertThat(reply.get("status").asText()).isEqualTo("OUTCOME_RECORDED");
            assertThat(reply.get("finalOutcome").asText()).isEqualTo("OVERRIDE_REPORTED");
            assertThat(reply.get("level").asText()).isEqualTo("success");
            assertThat(reply.get("message").asText()).isEqualTo(consent("msg.outcome.OVERRIDE_REPORTED"));
            assertThat(reply.get("closeNotice").asText()).isEqualTo(consent("msg.close.FAILED"));
            assertThat(reply.get("search").get("outcome").asText()).isEqualTo("NO_RECORDS");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent outcome MESSAGE OUTCOME_RECORDED OVERRIDE_REPORTED"));
        }

        @Test
        @DisplayName("should hand every repeated success, error and utility code to the validator")
        void shouldPassRepeatedCodes_toValidator() throws Exception {
            posting("overrideRef", "7", "ending", "MESSAGE", "dropped", "2");
            request.addParameter("successCode", "PCOI_CONSENT_SUCCESS_01");
            request.addParameter("successCode", "PCOI_CONSENT_SUCCESS_02");
            request.addParameter("errorCode", "PCOI_FAKE_ERROR_01");
            request.addParameter("errorCode", "PCOI_FAKE_ERROR_02");
            request.addParameter("utilityCode", "PCOI_CONSENT_CANCELLED");
            request.addParameter("utilityCode", "PCOI_FAKE_UTILITY_01");
            recorded(step(DhdrConsentStep.Status.OUTCOME_RECORDED)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(validator).outcome(eq(DEMO), eq("7"), eq("MESSAGE"),
                    aryEq(new String[] {"PCOI_CONSENT_SUCCESS_01", "PCOI_CONSENT_SUCCESS_02"}),
                    aryEq(new String[] {"PCOI_FAKE_ERROR_01", "PCOI_FAKE_ERROR_02"}),
                    aryEq(new String[] {"PCOI_CONSENT_CANCELLED", "PCOI_FAKE_UTILITY_01"}), eq("2"));
            ArgumentCaptor<DhdrViewletOutcomeCommand> command = ArgumentCaptor.forClass(DhdrViewletOutcomeCommand.class);
            verify(consentService).recordOutcome(any(), any(), any(), command.capture());
            PcoiViewletMessage message = command.getValue().message();
            assertThat(message.successes()).containsExactly("PCOI_CONSENT_SUCCESS_01", "PCOI_CONSENT_SUCCESS_02");
            assertThat(message.errors()).containsExactly("PCOI_FAKE_ERROR_01", "PCOI_FAKE_ERROR_02");
            assertThat(message.utility()).containsExactly("PCOI_CONSENT_CANCELLED", "PCOI_FAKE_UTILITY_01");
            assertThat(message.dropped()).isEqualTo(2);
        }

        @Test
        @DisplayName("should audit the ending and status alone when the step names no final outcome")
        void shouldAuditWithoutOutcome_whenStepHasNone() throws Exception {
            posting("overrideRef", "7", "ending", "SUPERSEDED");
            recorded(step(DhdrConsentStep.Status.CONFLICT));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(texts(json().get("actions"))).containsExactly("SEARCH_AGAIN");
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent outcome SUPERSEDED CONFLICT"));
        }

        @ParameterizedTest
        @CsvSource({"OUTCOME_RECORDED,200", "FINISHED,409", "CONNECTION_CHANGED,409", "NOT_FOUND,404"})
        @DisplayName("should write the step with its own HTTP status and audit its code")
        void shouldAnswerStepStatus_forEachOutcome(DhdrConsentStep.Status status, int httpStatus) throws Exception {
            posting("overrideRef", "7", "ending", "WINDOW_LEFT");
            recorded(step(status));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(httpStatus);
            assertThat(json().get("status").asText()).isEqualTo(status.name());
            log.verify(() -> LogAction.addLog(loggedIn, LogConst.UPDATE, LogConst.CON_DHDR, "123", "123",
                    "consent outcome WINDOW_LEFT " + status.name()));
        }

        @ParameterizedTest
        @CsvSource({"abc,MESSAGE,ABSENT", "0,WINDOW_LEFT,ABSENT", "7,LEFT,ABSENT", "7,ABSENT,ABSENT", "7,MESSAGE,-1", "7,MESSAGE,many"})
        @DisplayName("should answer 400, and record nothing, for a value it does not accept")
        void shouldRejectOutcome_whenValuesInvalid(String overrideRef, String ending, String dropped)
                throws Exception {
            posting("overrideRef", overrideRef, "ending", ending, "dropped", dropped);

            assertInvalid(action);
        }

        @Test
        @DisplayName("should answer 503 without the failure's text when the outcome cannot be recorded")
        void shouldAnswerUnavailable_whenServiceFails() throws Exception {
            posting("overrideRef", "7", "ending", "CLOSED_NO_MESSAGE");
            when(consentService.recordOutcome(any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException(FAILURE_TEXT));

            assertInternalError(action);
        }

        @Test
        @DisplayName("should refuse a user without prescription read for the patient before anything else")
        void shouldRefuse_withoutRxRead() {
            posting("overrideRef", "7", "ending", "WINDOW_LEFT");

            assertRefusedWithoutRxRead(action);
        }

        @Test
        @DisplayName("should answer 405 with Allow POST to a GET and touch nothing")
        void shouldRejectGet_withMethodNotAllowed() throws Exception {
            assertGetRejected(action);
        }

        @Test
        @DisplayName("should answer 404 while DHDR is switched off")
        void shouldHideRoute_whenSwitchedOff() throws Exception {
            assertHiddenWhileSwitchedOff(action);
        }
    }

    @Nested
    @DisplayName("dhdr/consentSession")
    class Session {

        private final CheckDhdrConsentSessionController action = new CheckDhdrConsentSessionController(security,
                providerOf(availabilityResolver), providerOf(stepValidator), providerOf(consentService), providerOf(searchService), providerOf(assembler));

        private void checked(DhdrConsentStep step) {
            when(consentService.checkSession(any(), any())).thenReturn(step);
        }

        @Test
        @DisplayName("should say the session is still current, quietly and without an audit row")
        void shouldAnswerCurrent_forOwnSession() throws Exception {
            posting("overrideRef", "7", "autoRefresh", "true");
            checked(step(DhdrConsentStep.Status.SESSION_CURRENT));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(consentService).checkSession(PROVIDER, new DhdrConsentSessionCommand(DEMO, OVERRIDE));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(json().get("status").asText()).isEqualTo("SESSION_CURRENT");
            assertThat(json().get("message").asText()).isEmpty();
            assertThat(json().get("actions").size()).isZero();
            log.verifyNoInteractions();
        }

        @Test
        @DisplayName("should tell a window whose session was taken over to search again")
        void shouldOfferSearchAgain_whenSessionSuperseded() throws Exception {
            posting("overrideRef", "7");
            checked(step(DhdrConsentStep.Status.SESSION_SUPERSEDED)
                    .withFinalOutcome(DhdrConsentCodes.FinalOutcome.SUPERSEDED));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(json().get("message").asText()).isEqualTo(consent("msg.SESSION_SUPERSEDED"));
            assertThat(texts(json().get("actions"))).containsExactly("SEARCH_AGAIN");
            log.verifyNoInteractions();
        }

        @ParameterizedTest
        @CsvSource({"SESSION_CURRENT,200", "SESSION_SUPERSEDED,200", "SESSION_CLOSED,200", "NOT_FOUND,404"})
        @DisplayName("should write the step with its own HTTP status and never audit a check")
        void shouldAnswerStepStatus_forEachOutcome(DhdrConsentStep.Status status, int httpStatus) throws Exception {
            posting("overrideRef", "7");
            checked(step(status));

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(httpStatus);
            assertThat(json().get("status").asText()).isEqualTo(status.name());
            log.verifyNoInteractions();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"abc", "0", "-7", "1234567890123456789"})
        @DisplayName("should answer 400, and read nothing, for a missing or bad decision number")
        void shouldRejectCheck_whenOverrideRefInvalid(String overrideRef) throws Exception {
            posting("overrideRef", overrideRef == null ? ABSENT : overrideRef);

            assertInvalid(action);
        }

        @Test
        @DisplayName("should answer 503 without the failure's text when the session cannot be read")
        void shouldAnswerUnavailable_whenServiceFails() throws Exception {
            posting("overrideRef", "7");
            when(consentService.checkSession(any(), any())).thenThrow(new IllegalStateException(FAILURE_TEXT));

            assertInternalError(action);
        }

        @Test
        @DisplayName("should refuse a user without prescription read for the patient before anything else")
        void shouldRefuse_withoutRxRead() {
            posting("overrideRef", "7");

            assertRefusedWithoutRxRead(action);
        }

        @Test
        @DisplayName("should answer 405 with Allow POST to a GET and touch nothing")
        void shouldRejectGet_withMethodNotAllowed() throws Exception {
            assertGetRejected(action);
        }

        @Test
        @DisplayName("should answer 404 while DHDR is switched off")
        void shouldHideRoute_whenSwitchedOff() throws Exception {
            assertHiddenWhileSwitchedOff(action);
        }
    }
}
