/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.cms.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsTopicSession;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse.OutcomeCategory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * A real {@link ContextManagementService} over a stand-in gateway, for tests of the modules that
 * share the user's topic. It records which patient events would reach Ontario Health, in order,
 * and answers each kind as the test says; an event with no answer set is acknowledged. The user
 * has already signed in on the topic, so only the events the module asks for are seen.
 *
 * @since 2026-12-24
 */
public final class ContextServiceHarness {

    /** When the harness's clock stands. */
    public static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    /** The clock the service runs on. */
    public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    /** The topic every module of the session shares. */
    public static final String TOPIC = "fake-topic";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Map<String, OneAccessGatewayResponse> answers = new HashMap<>();
    private final List<String> events = new ArrayList<>();
    private final List<OneAccessGatewayRequest> requests = new ArrayList<>();
    private final ContextManagementService service;

    /** Builds the service over the stand-in gateway. */
    public ContextServiceHarness() {
        CmsContextSessionLoader sessionLoader = mock(CmsContextSessionLoader.class);
        when(sessionLoader.findCurrent(anyLong())).thenReturn(Optional.of(
                new CmsTopicSession(4, 55, TOPIC, NOW, "FAKE-UAO-001", "en")));
        OneAccessGatewayClient gatewayClient = mock(OneAccessGatewayClient.class);
        when(gatewayClient.execute(any(), any())).thenAnswer(call -> receive(call.getArgument(1)));
        service = new ContextManagementService(gatewayClient, new CmsEventComposer(), new CmsResponseParser(),
                sessionLoader, mock(CmsContextSessionPersister.class), mock(CmsContextLogPersister.class), CLOCK);
    }

    /** @return ContextManagementService the service under test */
    public ContextManagementService service() {
        return service;
    }

    /** @return List&lt;String&gt; the events sent, each as its name and the card number it carried, if any */
    public List<String> events() {
        return events;
    }

    /** @return List&lt;OneAccessGatewayRequest&gt; the gateway calls behind those events */
    public List<OneAccessGatewayRequest> requests() {
        return requests;
    }

    /** Has CMS refuse every further event of this name (HTTP 400). */
    public void refuse(String event) {
        answers.put(event, OneAccessGatewayResponse.builder(OutcomeCategory.TRANSPORT_ERROR).httpStatus(400)
                .supportRef("GW-ERR").build());
    }

    /** Has every further event of this name go unanswered. */
    public void silence(String event) {
        answers.put(event, OneAccessGatewayResponse.builder(OutcomeCategory.TIMEOUT).supportRef("GW-TO").build());
    }

    /** Has every event acknowledged again, and forgets the events seen so far. */
    public void restart() {
        answers.clear();
        events.clear();
        requests.clear();
    }

    /**
     * @param clinicalObject String the security object of the module that sends the events
     * @return CmsCallScope a request's calls, with time for all of them
     */
    public static CmsCallScope scope(String clinicalObject) {
        return new CmsCallScope(new MockHttpServletRequest(), oneIdContext(), "FAKE-gateway-client",
                Duration.ofSeconds(5), "999998", clinicalObject, "r",
                CmsEndpoint.of("https://cms.example.test", "/cms/v1"), NOW.plusSeconds(60), 0);
    }

    /** @return OneIdLaunchContext the grant the session's topic belongs to */
    public static OneIdLaunchContext oneIdContext() {
        return new OneIdLaunchContext(55L, "FAKE-UAO-001", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(600), NOW.plusSeconds(600));
    }

    /** @return CmsUserContext the clinician who has signed in on the topic */
    public static CmsUserContext user() {
        return new CmsUserContext("999998", "FAKE-UAO-001", "FAKE Clinic", List.of("FAKE-Jo"), "FAKE-Doc",
                CmsRealIdentity.without(CmsRealIdentity.Kind.NOT_REGULATED), null, "en");
    }

    /**
     * @param resourceId       String the id the module gives the patient on the topic
     * @param healthCardNumber String the card number the events are recognised by
     * @return CmsPatientContext a complete FAKE patient
     */
    public static CmsPatientContext patient(String resourceId, String healthCardNumber) {
        return new CmsPatientContext(resourceId, healthCardNumber, List.of("FAKE-Patient"), "FAKE-Record", "female",
                LocalDate.of(1985, 4, 12));
    }

    private OneAccessGatewayResponse receive(OneAccessGatewayRequest sent) {
        JsonNode event;
        try {
            event = JSON.readTree(sent.getBodyBytes()).get("event");
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        String name = event.get("hub.event").asText();
        requests.add(sent);
        events.add((name + " " + event.at("/context/0/resource/identifier/0/value").asText()).trim());
        return answers.getOrDefault(name,
                OneAccessGatewayResponse.builder(OutcomeCategory.SUCCESS).httpStatus(204).supportRef("GW-OK").build());
    }
}
