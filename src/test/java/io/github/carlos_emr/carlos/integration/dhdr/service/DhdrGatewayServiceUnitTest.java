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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConnection;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrGatewayExchange;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse.OutcomeCategory;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService.GatewayGrantDecision;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService.VerifiedGatewayGrant;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The DHDR side of the ONE Access Gateway: reading the session's connection, the shape of the
 * request a search sends, and the meaning given to every kind of answer the gateway client
 * returns.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrGatewayServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final DhdrEndpoint ENDPOINT = DhdrEndpoint.of("https://fhir.example.test", "/api/v1/dhdr/Bundle");

    private final OneAccessGatewayClient gatewayClient = mock(OneAccessGatewayClient.class);
    private final OneIdGrantEnforcementService enforcement = mock(OneIdGrantEnforcementService.class);
    private final OneIdLaunchContextResolver contextResolver = mock(OneIdLaunchContextResolver.class);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final DhdrGatewayService service = new DhdrGatewayService(
            gatewayClient, enforcement, contextResolver, Clock.fixed(NOW, ZoneOffset.UTC));

    private static OneIdLaunchContext context() {
        return new OneIdLaunchContext(7L, "UAO-FAKE", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(1800), NOW.plusSeconds(1800));
    }

    private static DhdrConnection ready() {
        return new DhdrConnection(DhdrConnection.State.READY, context(), "client-fake", Duration.ofSeconds(72));
    }

    @Test
    @DisplayName("should be ready with the profile's client id and the longest call its timeouts allow")
    void shouldReturnReady_whenGrantVerified() {
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft("dep-fake", OneIdEnvironment.PST);
        profile.setGatewayClientId("client-fake");
        profile.setGatewayConnectTimeoutSeconds(4);
        profile.setGatewayReadTimeoutSeconds(30);
        VerifiedGatewayGrant verified = new VerifiedGatewayGrant(null, profile, null);
        when(enforcement.resolveGatewayGrant(request)).thenReturn(new GatewayGrantDecision(verified, null));
        when(contextResolver.resolve(verified)).thenReturn(Optional.of(context()));

        DhdrConnection connection = service.connect(request);

        assertThat(connection.isReady()).isTrue();
        assertThat(connection.gatewayClientId()).isEqualTo("client-fake");
        assertThat(connection.context().grantId()).isEqualTo(7L);
        assertThat(connection.wholeCall()).isEqualTo(Duration.ofSeconds(4 + 4 + 30 + 2));
        assertThat(connection.wholeCall()).isEqualTo(OneAccessGatewayConfig.longestCall(profile));
    }

    @Test
    @DisplayName("should wait for the organisation choice when the picker is open")
    void shouldReturnAuthorityPending_whenPickerOpen() {
        when(enforcement.resolveGatewayGrant(request)).thenReturn(new GatewayGrantDecision(null,
                OneIdGrantEnforcementService.GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING));

        assertThat(service.connect(request).state()).isEqualTo(DhdrConnection.State.AUTHORITY_PENDING);
    }

    @Test
    @DisplayName("should ask to connect when there is no grant or its launch context cannot be read")
    void shouldReturnConnectRequired_whenNoUsableGrant() {
        when(enforcement.resolveGatewayGrant(request)).thenReturn(new GatewayGrantDecision(null,
                OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT));
        assertThat(service.connect(request).state()).isEqualTo(DhdrConnection.State.CONNECT_REQUIRED);

        VerifiedGatewayGrant verified = new VerifiedGatewayGrant(null,
                OneIdRegistrationProfile.defaultDraft("dep-fake", OneIdEnvironment.PST), null);
        when(enforcement.resolveGatewayGrant(request)).thenReturn(new GatewayGrantDecision(verified, null));
        when(contextResolver.resolve(verified)).thenReturn(Optional.empty());
        assertThat(service.connect(request).state()).isEqualTo(DhdrConnection.State.CONNECT_REQUIRED);
    }

    @Test
    @DisplayName("should connect unasked only when the session already chose an organisation")
    void shouldConnectUnasked_whenOrganisationKnown() {
        when(enforcement.findSessionGrantOrganisation(request)).thenReturn(Optional.of("UAO-FAKE"));
        assertThat(service.canConnectUnasked(request)).isTrue();

        when(enforcement.findSessionGrantOrganisation(request)).thenReturn(Optional.empty());
        assertThat(service.canConnectUnasked(request)).isFalse();
    }

    @Test
    @DisplayName("should send a read of the patient's drug record bound to the grant and the endpoint's origin")
    void shouldBuildRequest_boundToGrantAndOrigin() {
        when(gatewayClient.execute(eq(request), any())).thenReturn(
                OneAccessGatewayResponse.builder(OutcomeCategory.SUCCESS).httpStatus(200)
                        .bodyBytes("{}".getBytes(StandardCharsets.UTF_8)).supportRef("GW-1").build());

        DhdrGatewayExchange exchange = service.search(request, ready(), ENDPOINT, "a=1", 42, true);

        ArgumentCaptor<OneAccessGatewayRequest> sent = ArgumentCaptor.forClass(OneAccessGatewayRequest.class);
        verify(gatewayClient).execute(eq(request), sent.capture());
        OneAccessGatewayRequest call = sent.getValue();
        assertThat(call.getHttpMethod()).isEqualTo("GET");
        assertThat(call.getServiceCode()).isEqualTo(DhdrGatewayService.SERVICE_CODE);
        assertThat(call.getOperationName()).isEqualTo(DhdrGatewayService.OPERATION_SEARCH_PAGE);
        assertThat(call.getWirePathWithOptionalQuery()).isEqualTo("/api/v1/dhdr/Bundle?a=1");
        assertThat(call.getAcceptHeader()).isEqualTo("application/fhir+json");
        assertThat(call.getRequiredClinicalObject()).isEqualTo("_rx");
        assertThat(call.getRequiredClinicalRights()).isEqualTo("r");
        assertThat(call.getDemographicNo()).isEqualTo(42);
        assertThat(call.getTargetOrigin()).isEqualTo("https://fhir.example.test");
        assertThat(call.getRequiredGrantId()).isEqualTo(7L);
        assertThat(call.isRetainErrorBody()).isTrue();
        assertThat(call.getMaxResponseBytesOverride()).isEqualTo(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES);
        assertThat(exchange.kind()).isEqualTo(DhdrGatewayExchange.Kind.SUCCESS);
        assertThat(exchange.body()).isEqualTo("{}");
        assertThat(exchange.supportRef()).isEqualTo("GW-1");
        assertThat(exchange.startedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("should send nothing and report set-up when the request type refuses the query")
    void shouldReturnNotSetUp_whenRequestRefused() {
        DhdrGatewayExchange exchange = service.search(request, ready(), ENDPOINT, "a=1#fragment", 42, false);

        assertThat(exchange.kind()).isEqualTo(DhdrGatewayExchange.Kind.NOT_SET_UP);
        assertThat(exchange.reasonCode()).isEqualTo("GATEWAY_REQUEST_INVALID");
        assertThat(exchange.wasSent()).isFalse();
        verifyNoInteractions(gatewayClient);
    }

    private static DhdrGatewayExchange map(OneAccessGatewayResponse response) {
        return DhdrGatewayService.toExchange(response, NOW, NOW.plusSeconds(1));
    }

    @Test
    @DisplayName("should keep an error reply's body and status, including statuses the client files as transport errors")
    void shouldMapHttpErrors_withRetainedBody() {
        byte[] outcome = "{\"resourceType\":\"OperationOutcome\"}".getBytes(StandardCharsets.UTF_8);

        DhdrGatewayExchange serverError = map(OneAccessGatewayResponse.builder(OutcomeCategory.SERVER_ERROR)
                .httpStatus(503).errorBodyBytes(outcome).xLobTxId("LOB-1").build());
        DhdrGatewayExchange unprocessable = map(OneAccessGatewayResponse.builder(OutcomeCategory.TRANSPORT_ERROR)
                .httpStatus(422).errorBodyBytes(outcome).build());
        DhdrGatewayExchange noBody = map(OneAccessGatewayResponse.builder(OutcomeCategory.NOT_FOUND)
                .httpStatus(404).build());

        assertThat(serverError.kind()).isEqualTo(DhdrGatewayExchange.Kind.HTTP_ERROR);
        assertThat(serverError.httpStatus()).isEqualTo(503);
        assertThat(serverError.body()).contains("OperationOutcome");
        assertThat(serverError.lobTransactionId()).isEqualTo("LOB-1");
        assertThat(unprocessable.kind()).isEqualTo(DhdrGatewayExchange.Kind.HTTP_ERROR);
        assertThat(unprocessable.httpStatus()).isEqualTo(422);
        assertThat(noBody.body()).isNull();
    }

    @Test
    @DisplayName("should tell an oversized reply, a failed audit and a lost connection apart")
    void shouldMapTransportErrors_byReason() {
        assertThat(map(OneAccessGatewayResponse.builder(OutcomeCategory.TRANSPORT_ERROR)
                .preflightReasonCode(OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE).build()).kind())
                .isEqualTo(DhdrGatewayExchange.Kind.RESPONSE_TOO_LARGE);
        assertThat(map(OneAccessGatewayResponse.builder(OutcomeCategory.TRANSPORT_ERROR)
                .httpStatus(200).preflightReasonCode("AUDIT_COMPLETION_FAILED").build()).kind())
                .isEqualTo(DhdrGatewayExchange.Kind.TRANSPORT_ERROR);
        assertThat(map(OneAccessGatewayResponse.builder(OutcomeCategory.TRANSPORT_ERROR).build()).kind())
                .isEqualTo(DhdrGatewayExchange.Kind.TRANSPORT_ERROR);
        assertThat(map(OneAccessGatewayResponse.builder(OutcomeCategory.TIMEOUT).build()).kind())
                .isEqualTo(DhdrGatewayExchange.Kind.TIMEOUT);
        assertThat(map(OneAccessGatewayResponse.builder(OutcomeCategory.CONCURRENCY_LIMITED).build()).kind())
                .isEqualTo(DhdrGatewayExchange.Kind.BUSY);
    }

    @Test
    @DisplayName("should give each pre-flight refusal its meaning")
    void shouldMapPreflightRefusals_byReason() {
        assertThat(refusal(OneAccessGatewayClient.REASON_AUTHORITY_SELECTION_PENDING, false))
                .isEqualTo(DhdrGatewayExchange.Kind.AUTHORITY_PENDING);
        assertThat(refusal(OneAccessGatewayClient.REASON_GATEWAY_GRANT_CHANGED, false))
                .isEqualTo(DhdrGatewayExchange.Kind.CONNECTION_CHANGED);
        assertThat(refusal(OneAccessGatewayClient.REASON_GRANT_CHANGED_BEFORE_DISPATCH, true))
                .isEqualTo(DhdrGatewayExchange.Kind.CONNECTION_CHANGED);
        assertThat(refusal(OneAccessGatewayClient.REASON_ORGANISATION_UNCONFIRMED, true))
                .isEqualTo(DhdrGatewayExchange.Kind.CONNECT_REQUIRED);
        assertThat(refusal("NO_ACTIVE_GATEWAY_GRANT", true))
                .isEqualTo(DhdrGatewayExchange.Kind.CONNECT_REQUIRED);
        assertThat(refusal("SERVICE_UNDER_MAINTENANCE", false))
                .isEqualTo(DhdrGatewayExchange.Kind.REFUSED_LOCALLY);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GATEWAY_CONFIG_INVALID", "UNSUBSCRIBED_GATEWAY_SERVICE", "GATEWAY_ORIGIN_REJECTED",
            "GATEWAY_ENDPOINT_INVALID", "GATEWAY_DNS_EMPTY", "GATEWAY_NON_PUBLIC_IP_REJECTED"})
    @DisplayName("should report a configuration refusal as set-up")
    void shouldMapConfigurationRefusal_toNotSetUp(String reason) {
        assertThat(refusal(reason, false)).isEqualTo(DhdrGatewayExchange.Kind.NOT_SET_UP);
    }

    private static DhdrGatewayExchange.Kind refusal(String reason, boolean reauth) {
        DhdrGatewayExchange exchange = map(OneAccessGatewayResponse.builder(OutcomeCategory.PREFLIGHT_DENIED)
                .preflightReasonCode(reason).reauthRequired(reauth).build());
        assertThat(exchange.wasSent()).isFalse();
        assertThat(exchange.reasonCode()).isEqualTo(reason);
        return exchange.kind();
    }
}
