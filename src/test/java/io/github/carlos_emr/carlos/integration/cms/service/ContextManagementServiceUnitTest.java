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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogRecord;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsTopicSession;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsEvents;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse.OutcomeCategory;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sending CMS events: when each is needed, the request each attempt makes, which answers are
 * repeated and how often, the request's time budget, and the log row of every attempt.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class ContextManagementServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** A clock that stands still until a gateway call moves it on by that call's duration. */
    private static final class CallClock extends Clock {
        private Instant now = NOW;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }
    }

    private final OneAccessGatewayClient gatewayClient = mock(OneAccessGatewayClient.class);
    private final CmsContextSessionLoader sessionLoader = mock(CmsContextSessionLoader.class);
    private final CmsContextSessionPersister sessionPersister = mock(CmsContextSessionPersister.class);
    private final CmsContextLogPersister logPersister = mock(CmsContextLogPersister.class);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final CallClock clock = new CallClock();
    private final ContextManagementService service = new ContextManagementService(gatewayClient,
            new CmsEventComposer(), new CmsResponseParser(), sessionLoader, sessionPersister, logPersister, clock);

    /** How long each gateway call takes: a timeout takes the whole call's time. */
    private Duration callDuration = Duration.ZERO;

    private CmsCallScope scope(Instant budgetEndsAt, int callsMade) {
        OneIdLaunchContext context = new OneIdLaunchContext(7L, "1234567890123", "FAKE Clinic",
                OneIdLaunchParameters.EMPTY, NOW.plusSeconds(600), NOW.plusSeconds(600));
        return new CmsCallScope(request, context, "client-1", Duration.ofSeconds(60), "999998", "_rx", "r",
                CmsEndpoint.of("https://cms.example.test", "/cms/hub"), budgetEndsAt, callsMade);
    }

    private CmsCallScope scope() {
        return scope(NOW.plusSeconds(240), 0);
    }

    private static CmsUserContext user(String language) {
        return new CmsUserContext("999998", "1234567890123", "FAKE Clinic", List.of("FAKE-Jo"), "FAKE-Doc",
                CmsRealIdentity.without(CmsRealIdentity.Kind.NOT_REGULATED), null, language);
    }

    private static CmsPatientContext patient() {
        return new CmsPatientContext("abc123", "9876543210", List.of("FAKE-Ann"), "FAKE-Patient", "female",
                LocalDate.of(1970, 1, 2));
    }

    private static OneAccessGatewayResponse ok(String body) {
        OneAccessGatewayResponse.Builder builder = OneAccessGatewayResponse.builder(OutcomeCategory.SUCCESS)
                .httpStatus(body == null ? 204 : 200).supportRef("GW-OK").xRequestIdSent("sent")
                .xCorrelationId("corr").xLobTxId("lob");
        if (body != null) {
            builder.bodyBytes(body.getBytes(StandardCharsets.UTF_8));
        }
        return builder.build();
    }

    private static OneAccessGatewayResponse error(OutcomeCategory category, int status, String body) {
        OneAccessGatewayResponse.Builder builder = OneAccessGatewayResponse.builder(category).httpStatus(status)
                .supportRef("GW-ERR");
        if (body != null) {
            builder.errorBodyBytes(body.getBytes(StandardCharsets.UTF_8));
        }
        return builder.build();
    }

    private static OneAccessGatewayResponse timeout() {
        return OneAccessGatewayResponse.builder(OutcomeCategory.TIMEOUT).supportRef("GW-TO").build();
    }

    private void answer(OneAccessGatewayResponse... responses) {
        Deque<OneAccessGatewayResponse> queue = new ArrayDeque<>(List.of(responses));
        when(gatewayClient.execute(eq(request), any())).thenAnswer(call -> {
            clock.advance(callDuration);
            return queue.size() > 1 ? queue.poll() : queue.peek();
        });
    }

    private List<OneAccessGatewayRequest> sentRequests(int count) {
        ArgumentCaptor<OneAccessGatewayRequest> sent = ArgumentCaptor.forClass(OneAccessGatewayRequest.class);
        verify(gatewayClient, times(count)).execute(eq(request), sent.capture());
        return sent.getAllValues();
    }

    private List<CmsLogRecord> logged(int count) {
        ArgumentCaptor<CmsLogRecord> rows = ArgumentCaptor.forClass(CmsLogRecord.class);
        verify(logPersister, times(count)).record(rows.capture());
        return rows.getAllValues();
    }

    private static String body(OneAccessGatewayRequest sent) {
        return new String(sent.getBodyBytes(), StandardCharsets.UTF_8);
    }

    private CmsEventResult open(CmsCallScope scope, CmsAttempts attempts) {
        return service.patientOpen(scope, "TOPIC", patient(), 42, attempts);
    }

    @Nested
    @DisplayName("Topics and the user's login")
    class TopicsAndLogin {

        @Test
        @DisplayName("should reuse the grant's topic without a call")
        void shouldReuseTopic_whenGrantHasOne() {
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.of(new CmsTopicSession(1, 7, "TOPIC", null,
                    null, null)));

            CmsEventResult result = service.ensureHubTopic(scope());

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.NOT_NEEDED);
            assertThat(result.hubTopic()).isEqualTo("TOPIC");
            verifyNoInteractions(gatewayClient, logPersister);
        }

        @Test
        @DisplayName("should create a topic with a bodiless POST bound to the grant and store it")
        void shouldCreateTopic_whenGrantHasNone() {
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.empty());
            answer(ok("{\"status\":\"Success\",\"code\":200,\"hub.topic\":\"TOPIC9\",\"success\":true}"));
            when(sessionPersister.saveTopic(eq(7L), eq("999998"), eq("TOPIC9"), any()))
                    .thenReturn(new CmsTopicSession(2, 7, "TOPIC9", null, null, null));

            CmsEventResult result = service.ensureHubTopic(scope());

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);
            assertThat(result.hubTopic()).isEqualTo("TOPIC9");
            assertThat(result.attempts()).isEqualTo(1);
            OneAccessGatewayRequest sent = sentRequests(1).get(0);
            assertThat(sent.getHttpMethod()).isEqualTo("POST");
            assertThat(sent.getServiceCode()).isEqualTo("CMS");
            assertThat(sent.getAuditEndpointPath()).isEqualTo("/cms/hub/createHubTopic");
            assertThat(sent.getTargetOrigin()).isEqualTo("https://cms.example.test");
            assertThat(sent.getRequiredGrantId()).isEqualTo(7L);
            assertThat(sent.getRequiredClinicalObject()).isEqualTo("_rx");
            assertThat(sent.getRequiredClinicalRights()).isEqualTo("r");
            assertThat(sent.getAcceptHeader()).isEqualTo("application/json");
            assertThat(sent.getBodyBytes()).isNull();
            assertThat(sent.getContentType()).isNull();
            assertThat(sent.isRetainErrorBody()).isTrue();
            assertThat(sent.getIdempotencyRequestId()).isEqualTo(result.eventId()).hasSize(36);
            CmsLogRecord row = logged(1).get(0);
            assertThat(row.status()).isEqualTo("ACKNOWLEDGED");
            assertThat(row.action()).isEqualTo("createHubTopic");
            assertThat(row.hubTopic()).isEqualTo("TOPIC9");
            assertThat(row.supportRef()).isEqualTo("GW-OK");
            assertThat(row.gatewayClientId()).isEqualTo("client-1");
        }

        @Test
        @DisplayName("should not store a topic CMS did not return in a usable form")
        void shouldNotStoreTopic_whenReplyUnusable() {
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.empty());
            answer(ok("{\"success\":true,\"hub.topic\":\"has space\"}"));

            CmsEventResult result = service.ensureHubTopic(scope());

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.UNEXPECTED_REPLY);
            verify(sessionPersister, never()).saveTopic(anyLong(), anyString(), anyString(), any());
            assertThat(logged(1).get(0).emrMessage()).isEqualTo("UNEXPECTED_REPLY: NO_USABLE_TOPIC");
        }

        @Test
        @DisplayName("should use the topic another request stored at the same moment")
        void shouldUseWinningTopic_whenInsertRefused() {
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.empty(),
                    Optional.of(new CmsTopicSession(3, 7, "WINNER", null, null, null)));
            answer(ok("{\"hub.topic\":\"LOSER\"}"));
            when(sessionPersister.saveTopic(anyLong(), anyString(), anyString(), any()))
                    .thenThrow(new DataIntegrityViolationException("duplicate"));

            assertThat(service.ensureHubTopic(scope()).hubTopic()).isEqualTo("WINNER");
        }

        @Test
        @DisplayName("should send OH.userLogin once per topic and record it")
        void shouldSendUserLogin_whenNotYetSent() throws Exception {
            CmsTopicSession session = new CmsTopicSession(4, 7, "TOPIC", null, null, null);
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.of(session));
            answer(ok(null));

            CmsEventResult result = service.establishUserContext(scope(), user("fr"));

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);
            assertThat(result.event()).isEqualTo(CmsEvents.USER_LOGIN);
            OneAccessGatewayRequest sent = sentRequests(1).get(0);
            assertThat(sent.getAuditEndpointPath()).isEqualTo("/cms/hub");
            assertThat(sent.getContentType()).isEqualTo("application/json");
            JsonNode message = JSON.readTree(body(sent));
            assertThat(message.at("/event/hub.event").asText()).isEqualTo("OH.userLogin");
            assertThat(message.get("id").asText()).isEqualTo(sent.getIdempotencyRequestId());
            verify(sessionPersister).markUserLogin(eq(4L), eq("1234567890123"), eq("fr"), eq("999998"), any());
        }

        @Test
        @DisplayName("should send a language change only when the language differs")
        void shouldSendLanguageChange_onlyWhenDifferent() throws Exception {
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.of(new CmsTopicSession(4, 7, "TOPIC", NOW,
                    "1234567890123", "fr")));

            CmsEventResult same = service.establishUserContext(scope(), user("fr"));
            assertThat(same.outcome()).isEqualTo(CmsEventResult.Outcome.NOT_NEEDED);
            assertThat(same.hubTopic()).isEqualTo("TOPIC");
            verifyNoInteractions(gatewayClient);

            answer(ok(null));
            CmsEventResult changed = service.establishUserContext(scope(), user("en"));
            assertThat(changed.event()).isEqualTo(CmsEvents.LANGUAGE_CHANGE);
            assertThat(changed.outcome()).isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);
            JsonNode message = JSON.readTree(body(sentRequests(1).get(0)));
            assertThat(message.at("/event/hub.event").asText()).isEqualTo("OH.languageChange");
            verify(sessionPersister).markLanguage(eq(4L), eq("en"), eq("999998"), any());
        }

        @Test
        @DisplayName("should stop at the topic when it cannot be created")
        void shouldStopAtTopic_whenNotCreated() {
            when(sessionLoader.findCurrent(7L)).thenReturn(Optional.empty());
            answer(error(OutcomeCategory.CLIENT_ERROR, 400, "{\"errorCodes\":[\"CMS_ERROR_REQUIRED_UAO\"]}"));

            CmsEventResult result = service.establishUserContext(scope(), user("en"));

            assertThat(result.event()).isEqualTo(CmsEvents.CREATE_HUB_TOPIC);
            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.REFUSED);
            assertThat(result.errorCodes()).containsExactly("CMS_ERROR_REQUIRED_UAO");
            verify(gatewayClient, times(1)).execute(any(), any());
        }
    }

    @Nested
    @DisplayName("Repeats")
    class Repeats {

        @Test
        @DisplayName("should repeat a silent event with the same id and timestamp and a new request id")
        void shouldRepeatSilentEvent_withSameEventId() throws Exception {
            callDuration = Duration.ofSeconds(60);
            answer(timeout(), timeout(), timeout());

            CmsEventResult result = open(scope(), CmsAttempts.STANDARD);

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.NO_ANSWER);
            assertThat(result.attempts()).isEqualTo(3);
            List<OneAccessGatewayRequest> sent = sentRequests(3);
            assertThat(new HashSet<>(sent.stream().map(OneAccessGatewayRequest::getIdempotencyRequestId).toList()))
                    .hasSize(3);
            assertThat(body(sent.get(1))).isEqualTo(body(sent.get(0)));
            assertThat(body(sent.get(2))).isEqualTo(body(sent.get(0)));
            assertThat(JSON.readTree(body(sent.get(0))).get("id").asText())
                    .isEqualTo(sent.get(0).getIdempotencyRequestId()).isEqualTo(result.eventId());
            assertThat(sent.get(0).getDemographicNo()).isEqualTo(42);
            List<CmsLogRecord> rows = logged(3);
            assertThat(rows).extracting(CmsLogRecord::attemptNo).containsExactly(1, 2, 3);
            assertThat(rows).extracting(CmsLogRecord::status).containsOnly("NO_ANSWER");
            assertThat(rows.get(0).demographicNo()).isEqualTo(42);
        }

        @Test
        @DisplayName("should stop repeating once an attempt is acknowledged")
        void shouldStopRepeating_whenAcknowledged() {
            answer(error(OutcomeCategory.SERVER_ERROR, 500, "{\"code\":500,\"reason\":\"busy\"}"), ok(null));

            CmsEventResult result = open(scope(), CmsAttempts.STANDARD);

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);
            assertThat(result.attempts()).isEqualTo(2);
            assertThat(logged(2)).extracting(CmsLogRecord::status).containsExactly("SERVICE_ERROR", "ACKNOWLEDGED");
        }

        @Test
        @DisplayName("should report CMS's own 5xx error and a bare 5xx differently after the last attempt")
        void shouldReportServiceError_apartFromBare5xx() {
            OneAccessGatewayResponse cmsError = error(OutcomeCategory.SERVER_ERROR, 500,
                    "{\"status\":\"Error\",\"code\":500,\"reason\":\"cache\",\"errorCodes\":[\"CMS_ERROR_CACHE\"]}");
            answer(cmsError, cmsError, cmsError);
            CmsEventResult service5xx = open(scope(), CmsAttempts.STANDARD);
            assertThat(service5xx.outcome()).isEqualTo(CmsEventResult.Outcome.SERVICE_ERROR);
            assertThat(service5xx.errorCodes()).containsExactly("CMS_ERROR_CACHE");
            assertThat(service5xx.reason()).isEqualTo("cache");
            assertThat(service5xx.attempts()).isEqualTo(3);

            OneAccessGatewayResponse bare = error(OutcomeCategory.SERVER_ERROR, 500, "<html>gateway</html>");
            answer(bare, bare, bare);
            assertThat(open(scope(), CmsAttempts.STANDARD).outcome()).isEqualTo(CmsEventResult.Outcome.NO_ANSWER);
        }

        @Test
        @DisplayName("should not repeat a 4xx, a 401 or a success that reports failure")
        void shouldNotRepeat_whenAnswered() {
            answer(error(OutcomeCategory.CLIENT_ERROR, 400,
                    "{\"code\":400,\"reason\":\"bad\",\"errorCodes\":[\"CMS_ERROR_INVALID_PATIENT\"]}"));
            CmsEventResult refused = open(scope(), CmsAttempts.STANDARD);
            assertThat(refused.outcome()).isEqualTo(CmsEventResult.Outcome.REFUSED);
            assertThat(refused.httpStatus()).isEqualTo(400);
            assertThat(refused.cmsCode()).isEqualTo("400");
            assertThat(refused.errorCodes()).containsExactly("CMS_ERROR_INVALID_PATIENT");
            assertThat(refused.attempts()).isEqualTo(1);

            answer(error(OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED, 401, null));
            assertThat(open(scope(), CmsAttempts.STANDARD).outcome())
                    .isEqualTo(CmsEventResult.Outcome.UNAUTHORIZED);

            answer(ok("{\"success\":false,\"errorCodes\":[\"CMS_ERROR_EVENT\"]}"));
            CmsEventResult reportedFailure = open(scope(), CmsAttempts.STANDARD);
            assertThat(reportedFailure.outcome()).isEqualTo(CmsEventResult.Outcome.REFUSED);
            assertThat(reportedFailure.errorCodes()).containsExactly("CMS_ERROR_EVENT");

            verify(gatewayClient, times(3)).execute(any(), any());
        }

        @Test
        @DisplayName("should repeat a call whose result the gateway client withheld")
        void shouldRepeat_whenAuditCompletionFailed() {
            OneAccessGatewayResponse withheld = OneAccessGatewayResponse.builder(OutcomeCategory.TRANSPORT_ERROR)
                    .httpStatus(200).preflightReasonCode("AUDIT_COMPLETION_FAILED").build();
            answer(withheld, ok(null));

            assertThat(open(scope(), CmsAttempts.STANDARD).attempts()).isEqualTo(2);
        }

        @Test
        @DisplayName("should not send at all when the gateway client refuses the call")
        void shouldNotSend_whenRefusedLocally() {
            answer(OneAccessGatewayResponse.builder(OutcomeCategory.PREFLIGHT_DENIED)
                    .preflightReasonCode(OneAccessGatewayClient.REASON_GRANT_CHANGED_BEFORE_DISPATCH).build());

            CmsEventResult result = open(scope(), CmsAttempts.STANDARD);

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.CONNECTION_CHANGED);
            assertThat(result.wasSent()).isFalse();
            assertThat(result.eventId()).isNull();
            CmsLogRecord row = logged(1).get(0);
            assertThat(row.status()).isEqualTo("NOT_SENT");
            assertThat(row.emrMessage()).isEqualTo("CONNECTION_CHANGED: GRANT_CHANGED_BEFORE_DISPATCH");
        }

        @Test
        @DisplayName("should map the gateway client's refusals as DHDR does")
        void shouldMapRefusals_toOutcomes() {
            assertThat(refusal(OneAccessGatewayClient.REASON_AUTHORITY_SELECTION_PENDING, false))
                    .isEqualTo(CmsEventResult.Outcome.AUTHORITY_PENDING);
            assertThat(refusal("GRANT_EXPIRED", true)).isEqualTo(CmsEventResult.Outcome.CONNECT_REQUIRED);
            assertThat(refusal("UNSUBSCRIBED_GATEWAY_SERVICE", false)).isEqualTo(CmsEventResult.Outcome.NOT_SET_UP);
            assertThat(refusal("CLINICAL_PRIVILEGE_DENIED", false))
                    .isEqualTo(CmsEventResult.Outcome.REFUSED_LOCALLY);
            answer(OneAccessGatewayResponse.builder(OutcomeCategory.CONCURRENCY_LIMITED).build());
            assertThat(open(scope(), CmsAttempts.STANDARD).outcome()).isEqualTo(CmsEventResult.Outcome.BUSY);
        }

        private CmsEventResult.Outcome refusal(String reason, boolean reauth) {
            answer(OneAccessGatewayResponse.builder(OutcomeCategory.PREFLIGHT_DENIED).preflightReasonCode(reason)
                    .reauthRequired(reauth).build());
            return open(scope(), CmsAttempts.STANDARD).outcome();
        }
    }

    @Nested
    @DisplayName("Time budget")
    class TimeBudget {

        @Test
        @DisplayName("should always run the request's first call and repeat only while a call fits")
        void shouldRunFirstCall_evenWithLittleTime() {
            callDuration = Duration.ofSeconds(60);
            answer(timeout(), timeout());

            CmsEventResult result = open(scope(NOW.plusSeconds(30), 0), CmsAttempts.STANDARD);

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.NO_ANSWER);
            assertThat(result.attempts()).isEqualTo(1);
            verify(gatewayClient, times(1)).execute(any(), any());
        }

        @Test
        @DisplayName("should not start a new event after the first call unless two calls fit")
        void shouldNotStartEvent_whenTwoCallsDoNotFit() {
            CmsEventResult result = open(scope(NOW.plusSeconds(100), 1), CmsAttempts.STANDARD);

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.OUT_OF_TIME);
            verifyNoInteractions(gatewayClient);
            CmsLogRecord row = logged(1).get(0);
            assertThat(row.status()).isEqualTo("NOT_SENT");
            assertThat(row.emrMessage()).isEqualTo("OUT_OF_TIME");
        }

        @Test
        @DisplayName("should repeat while one call fits, or two before a search")
        void shouldRepeat_whileReserveFits() {
            callDuration = Duration.ofSeconds(60);
            answer(timeout(), timeout(), timeout());
            CmsEventResult standard = open(scope(NOW.plusSeconds(170), 1), CmsAttempts.STANDARD);
            assertThat(standard.attempts()).isEqualTo(2);

            clock.now = NOW;
            answer(timeout(), timeout(), timeout());
            CmsEventResult beforeSearch = service.patientClose(scope(NOW.plusSeconds(170), 1), "TOPIC", patient(), 42,
                    CmsAttempts.BEFORE_SEARCH);
            assertThat(beforeSearch.attempts()).isEqualTo(1);
            assertThat(beforeSearch.outcome()).isEqualTo(CmsEventResult.Outcome.NO_ANSWER);
        }

        @Test
        @DisplayName("should count every call on the scope")
        void shouldCountCalls_onScope() {
            answer(timeout(), ok(null));
            CmsCallScope scope = scope();

            open(scope, CmsAttempts.STANDARD);

            assertThat(scope.callsMade()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Missing data and the log")
    class MissingDataAndLog {

        @Test
        @DisplayName("should send nothing when the patient lacks an item, and name it")
        void shouldSendNothing_whenPatientIncomplete() {
            CmsPatientContext incomplete = new CmsPatientContext("abc", null, List.of("A"), "B", null,
                    LocalDate.of(1970, 1, 2));

            CmsEventResult result = service.patientOpen(scope(), "TOPIC", incomplete, 42, CmsAttempts.STANDARD);

            assertThat(result.outcome()).isEqualTo(CmsEventResult.Outcome.MISSING_DATA);
            assertThat(result.missingItems()).containsExactly("HEALTH_CARD_NUMBER", "GENDER");
            verifyNoInteractions(gatewayClient);
            CmsLogRecord row = logged(1).get(0);
            assertThat(row.status()).isEqualTo("NOT_SENT");
            assertThat(row.emrMessage()).isEqualTo("MISSING_DATA: HEALTH_CARD_NUMBER, GENDER");
        }

        @Test
        @DisplayName("should send nothing when the user or consent target is incomplete")
        void shouldSendNothing_whenUserOrTargetIncomplete() {
            CmsUserContext noName = new CmsUserContext("999998", "1234567890123", null, null, null,
                    CmsRealIdentity.without(CmsRealIdentity.Kind.ABSENT), null, "en");
            assertThat(service.userLogin(scope(), "TOPIC", noName).outcome())
                    .isEqualTo(CmsEventResult.Outcome.MISSING_DATA);
            assertThat(service.consentTargetChange(scope(), "TOPIC", " ", 42).missingItems())
                    .containsExactly("consentTarget");
            verifyNoInteractions(gatewayClient);
        }

        @Test
        @DisplayName("should go on when a log row cannot be written")
        void shouldGoOn_whenLogFails() {
            answer(ok(null));
            doThrow(new IllegalStateException("database")).when(logPersister).record(any());

            assertThat(open(scope(), CmsAttempts.STANDARD).outcome())
                    .isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);
        }

        @Test
        @DisplayName("should send the consent target and the close with the patient's number")
        void shouldSendConsentTargetAndClose_forPatient() throws Exception {
            answer(ok(null), ok(null));

            assertThat(service.consentTargetChange(scope(), "TOPIC", "http://x.test/A", 42).outcome())
                    .isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);
            assertThat(service.patientClose(scope(), "TOPIC", patient(), 42, CmsAttempts.once(0)).outcome())
                    .isEqualTo(CmsEventResult.Outcome.ACKNOWLEDGED);

            List<OneAccessGatewayRequest> sent = sentRequests(2);
            assertThat(JSON.readTree(body(sent.get(0))).at("/event/hub.event").asText())
                    .isEqualTo("OH.consentTargetChange");
            assertThat(JSON.readTree(body(sent.get(1))).at("/event/hub.event").asText()).isEqualTo("Patient-close");
            assertThat(sent).extracting(OneAccessGatewayRequest::getDemographicNo).containsOnly(42);
            assertThat(sent).extracting(OneAccessGatewayRequest::getOperationName)
                    .containsExactly("cms-consent-target-change", "cms-patient-close");
        }
    }
}
