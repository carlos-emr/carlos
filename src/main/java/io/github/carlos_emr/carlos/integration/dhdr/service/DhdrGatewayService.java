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
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * DHDR's one door to the ONE Access Gateway and to the user's ONE ID grant. It is the only DHDR
 * class that touches a gateway type: it reads the connection once for a user action, sends a
 * search under exactly that grant, and hands the answer back in DHDR's own terms.
 *
 * <p>Every search is a {@code GET} with {@code Accept: application/fhir+json} under service code
 * {@code DHDR}, checked against {@code _rx} read for the patient, sent to the origin the endpoint
 * was resolved to, bound to the grant the connection was read from, with the body of an error
 * reply kept so its OperationOutcome can be shown, and with the client's largest response limit.
 * No call passes a timeout of its own: the gateway profile's read timeout is the one that
 * applies (OAG02.03).</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrGatewayService {

    /** The service code DHDR calls are made, limited and logged under. */
    public static final String SERVICE_CODE = "DHDR";

    /** Operation name of a search's first page in the gateway's own log. */
    static final String OPERATION_SEARCH = "dhdr-search";

    /** Operation name of a following page. */
    static final String OPERATION_SEARCH_PAGE = "dhdr-search-page";

    private static final String ACCEPT = "application/fhir+json";
    private static final String CLINICAL_OBJECT = "_rx";
    private static final String CLINICAL_RIGHTS = "r";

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

    /** The client's reason when a call succeeded but its own audit row could not be completed. */
    private static final String AUDIT_COMPLETION_FAILED = "AUDIT_COMPLETION_FAILED";

    private final OneAccessGatewayClient gatewayClient;
    private final OneIdGrantEnforcementService grantEnforcementService;
    private final OneIdLaunchContextResolver launchContextResolver;
    private final Clock clock;

    /**
     * @param gatewayClient           OneAccessGatewayClient sends the calls
     * @param grantEnforcementService OneIdGrantEnforcementService chooses and verifies the session's grant
     * @param launchContextResolver   OneIdLaunchContextResolver reads a verified grant's launch context
     * @param clock                   Clock the ONE ID clock
     */
    public DhdrGatewayService(
            OneAccessGatewayClient gatewayClient,
            OneIdGrantEnforcementService grantEnforcementService,
            OneIdLaunchContextResolver launchContextResolver,
            @Qualifier("oneIdClock") Clock clock) {
        this.gatewayClient = Objects.requireNonNull(gatewayClient, "gatewayClient");
        this.grantEnforcementService = Objects.requireNonNull(grantEnforcementService, "grantEnforcementService");
        this.launchContextResolver = Objects.requireNonNull(launchContextResolver, "launchContextResolver");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Reads the user's ONE ID connection once, at the start of a search or a consent step.
     *
     * @param request HttpServletRequest the user's request
     * @return DhdrConnection a usable connection, or why there is none
     */
    public DhdrConnection connect(HttpServletRequest request) {
        OneIdGrantEnforcementService.GatewayGrantDecision decision =
                grantEnforcementService.resolveGatewayGrant(request);
        if (decision == null || !decision.isVerified()) {
            return DhdrConnection.unusable(decision != null && decision.isAuthoritySelectionPending()
                    ? DhdrConnection.State.AUTHORITY_PENDING
                    : DhdrConnection.State.CONNECT_REQUIRED);
        }
        OneIdGrantEnforcementService.VerifiedGatewayGrant verified = decision.verified();
        Optional<OneIdLaunchContext> context = launchContextResolver.resolve(verified);
        if (context.isEmpty()) {
            // The stored launch parameters could not be opened: a new sign-in stores new ones.
            return DhdrConnection.unusable(DhdrConnection.State.CONNECT_REQUIRED);
        }
        return new DhdrConnection(
                DhdrConnection.State.READY,
                context.get(),
                verified.profile().getGatewayClientId(),
                OneAccessGatewayConfig.longestCall(verified.profile()));
    }

    /**
     * Says whether a session without a usable connection can be connected without asking the
     * user (SSO01.01): it already holds an active ONE ID grant with an organisation, because it
     * was opened with ONE ID or was connected earlier. Any other session is offered the
     * <strong>Connect ONE ID</strong> button (SSO01.04).
     *
     * @param request HttpServletRequest the user's request
     * @return boolean whether the DHDR page may submit the connect by itself, once
     */
    public boolean canConnectUnasked(HttpServletRequest request) {
        return grantEnforcementService.findSessionGrantOrganisation(request).isPresent();
    }

    /**
     * Sends one page of a search.
     *
     * @param request       HttpServletRequest the user's request
     * @param connection    DhdrConnection the connection read at the start of the action; must be usable
     * @param endpoint      DhdrEndpoint where the search goes; must be usable
     * @param query         String the query string, already encoded by {@link DhdrSearchRequestComposer}
     * @param demographicNo int the patient, for the gateway's own privilege check and log
     * @param followingPage boolean {@code false} for the first page of a search
     * @return DhdrGatewayExchange how the call ended
     */
    public DhdrGatewayExchange search(
            HttpServletRequest request,
            DhdrConnection connection,
            DhdrEndpoint endpoint,
            String query,
            int demographicNo,
            boolean followingPage) {
        Objects.requireNonNull(connection, "connection");
        Objects.requireNonNull(endpoint, "endpoint");
        if (!connection.isReady() || !endpoint.isUsable()) {
            throw new IllegalArgumentException("a DHDR search needs a usable connection and endpoint");
        }
        Instant startedAt = clock.instant();
        OneAccessGatewayRequest gatewayRequest;
        try {
            gatewayRequest = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode(SERVICE_CODE)
                    .operationName(followingPage ? OPERATION_SEARCH_PAGE : OPERATION_SEARCH)
                    .endpointPath(endpoint.path())
                    .queryString(query)
                    .acceptHeader(ACCEPT)
                    .requiredClinicalPrivilege(CLINICAL_OBJECT, CLINICAL_RIGHTS)
                    .demographicNo(demographicNo)
                    .targetOrigin(endpoint.origin())
                    .requireGrantId(connection.context().grantId())
                    .retainErrorBody(true)
                    .maxResponseBytesOverride(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES)
                    .build();
        } catch (IllegalArgumentException refused) {
            // The request type refused the address or the query before anything was sent.
            Instant now = clock.instant();
            return new DhdrGatewayExchange(DhdrGatewayExchange.Kind.NOT_SET_UP, null, null, null, null, null,
                    null, null, "GATEWAY_REQUEST_INVALID", startedAt, now);
        }
        OneAccessGatewayResponse response = gatewayClient.execute(request, gatewayRequest);
        return toExchange(response, startedAt, clock.instant());
    }

    /**
     * Turns the gateway client's answer into DHDR's. The HTTP status is read before the
     * category, because the client files statuses it has no category for (422 and 429 among
     * them) with transport failures.
     */
    static DhdrGatewayExchange toExchange(OneAccessGatewayResponse response, Instant startedAt, Instant completedAt) {
        String reason = response.getPreflightReasonCode();
        DhdrGatewayExchange.Kind kind;
        String body = null;
        switch (response.getOutcomeCategory()) {
            case SUCCESS -> {
                kind = DhdrGatewayExchange.Kind.SUCCESS;
                body = response.getBodyUtf8();
            }
            case TIMEOUT -> kind = DhdrGatewayExchange.Kind.TIMEOUT;
            case CONCURRENCY_LIMITED -> kind = DhdrGatewayExchange.Kind.BUSY;
            case PREFLIGHT_DENIED -> kind = refusalKind(reason, response.isReauthRequired());
            case TRANSPORT_ERROR -> {
                if (OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE.equals(reason)) {
                    kind = DhdrGatewayExchange.Kind.RESPONSE_TOO_LARGE;
                } else if (AUDIT_COMPLETION_FAILED.equals(reason)) {
                    // The client withholds a result it could not audit; to the user the search
                    // failed and can be tried again.
                    kind = DhdrGatewayExchange.Kind.TRANSPORT_ERROR;
                } else if (response.getHttpStatus() != null) {
                    kind = DhdrGatewayExchange.Kind.HTTP_ERROR;
                    body = emptyToNull(response.getErrorBodyUtf8());
                } else {
                    kind = DhdrGatewayExchange.Kind.TRANSPORT_ERROR;
                }
            }
            default -> {
                kind = DhdrGatewayExchange.Kind.HTTP_ERROR;
                body = emptyToNull(response.getErrorBodyUtf8());
            }
        }
        return new DhdrGatewayExchange(
                kind,
                response.getHttpStatus(),
                body,
                response.getXRequestIdSent(),
                response.getXRequestIdGateway(),
                response.getXCorrelationId(),
                response.getXLobTxId(),
                response.getSupportRef(),
                reason,
                startedAt,
                completedAt);
    }

    private static DhdrGatewayExchange.Kind refusalKind(String reason, boolean reauthRequired) {
        if (OneAccessGatewayClient.REASON_AUTHORITY_SELECTION_PENDING.equals(reason)) {
            return DhdrGatewayExchange.Kind.AUTHORITY_PENDING;
        }
        if (reason != null && GRANT_CHANGED.contains(reason)) {
            return DhdrGatewayExchange.Kind.CONNECTION_CHANGED;
        }
        if (reauthRequired) {
            return DhdrGatewayExchange.Kind.CONNECT_REQUIRED;
        }
        if (reason != null && NOT_SET_UP.contains(reason)) {
            return DhdrGatewayExchange.Kind.NOT_SET_UP;
        }
        return DhdrGatewayExchange.Kind.REFUSED_LOCALLY;
    }

    private static String emptyToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }
}
