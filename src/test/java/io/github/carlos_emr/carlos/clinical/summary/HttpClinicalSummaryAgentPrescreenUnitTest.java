/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The agent layer of "the pre-screen must be provable" (Ben, 2 Dec 2026): a request that asks for proof is answered with the
 * pre-screen's counts or refused, the gateway's two fixed error answers are told apart from a generic rejection, and the contract
 * works both ways between CARLOS and the gateway (older CARLOS with a newer gateway, newer CARLOS with an older gateway).
 * FAKE data only; the gateway here is a loopback stub.
 */
@Tag("unit")
class HttpClinicalSummaryAgentPrescreenUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private HttpServer server;
    private volatile int status = 200;
    private volatile Consumer<ObjectNode> alter = response -> { };
    private volatile String rawBody;
    private volatile JsonNode lastRequest;

    @BeforeEach
    void startGateway() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/document-summary", exchange -> {
            lastRequest = JSON.readTree(exchange.getRequestBody());
            ObjectNode response = JSON.createObjectNode().put("contract_version", 1)
                    .put("request_id", lastRequest.path("request_id").asText()).put("status", "completed");
            response.set("output", JSON.createObjectNode());
            alter.accept(response);
            byte[] bytes = rawBody != null ? rawBody.getBytes(StandardCharsets.UTF_8) : JSON.writeValueAsBytes(response);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopGateway() { server.stop(0); }

    private HttpClinicalSummaryAgent agent() {
        return new HttpClinicalSummaryAgent(server.getAddress().getPort(), "/v1/document-summary", "Test gateway", 2000);
    }

    private static ObjectNode request(boolean requirePrescreen) {
        ObjectNode request = JSON.createObjectNode().put("contract_version", 1).put("request_id", UUID.randomUUID().toString());
        if (requirePrescreen) request.put("prescreen", "required");
        return request;
    }

    private static Consumer<ObjectNode> counts(int sentences, int calls, int flagged, int wrapped) {
        return response -> response.set("prescreen", JSON.createObjectNode()
                .put("sentences", sentences).put("calls", calls).put("flagged", flagged).put("wrapped", wrapped));
    }

    private void assertRefused(ClinicalSummaryAgentRefusedException.Kind kind) {
        assertThatThrownBy(() -> agent().generate(request(true)))
                .isInstanceOfSatisfying(ClinicalSummaryAgentRefusedException.class, refused -> {
                    assertThat(refused.kind()).isEqualTo(kind);
                    assertThat(refused.getMessage()).isEqualTo(kind.name());   // a fixed word, nothing of the gateway's body
                });
    }

    @Test
    void shouldAcceptTheOutput_whenTheGatewayProvesThePrescreenWithItsCounts() throws Exception {
        alter = counts(12, 1, 0, 0);
        assertThat(agent().generate(request(true))).isNotNull();
        assertThat(lastRequest.path("prescreen").asText()).isEqualTo("required");
    }

    @Test
    void shouldRefuse_whenAnOlderGatewayAnswersTheFourOldFieldsToARequiredRequest() {
        assertRefused(ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_NOT_CONFIRMED);
    }

    @Test
    void shouldRefuse_whenTheProofIsNotExactlyFourNonNegativeCountsThatAddUp() {
        List<Consumer<ObjectNode>> bad = new ArrayList<>();
        bad.add(response -> response.put("prescreen", true));
        bad.add(response -> response.putNull("prescreen"));
        bad.add(response -> response.set("prescreen", JSON.createObjectNode().put("sentences", 3).put("calls", 1).put("flagged", 0)));
        bad.add(response -> response.set("prescreen", JSON.createObjectNode().put("sentences", 3).put("calls", 1).put("flagged", 0)
                .put("wrapped", 0).put("extra", 1)));
        bad.add(counts(-1, 1, 0, 0));
        bad.add(counts(3, 0, 0, 0));    // sentences to screen but no classifier call: nothing was screened
        bad.add(counts(0, 0, 0, 0));    // a document with text always has a sentence: zero of both proves nothing
        bad.add(counts(0, 1, 0, 0));    // no sentence screened
        bad.add(counts(3, 1, 4, 0));    // more flagged than sentences
        bad.add(response -> response.set("prescreen", JSON.createObjectNode().put("sentences", "3").put("calls", 1)
                .put("flagged", 0).put("wrapped", 0)));
        bad.add(response -> response.set("prescreen", JSON.createObjectNode().put("sentences", 3.5).put("calls", 1)
                .put("flagged", 0).put("wrapped", 0)));
        for (Consumer<ObjectNode> variant : bad) {
            alter = variant;
            assertRefused(ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_NOT_CONFIRMED);
        }
    }

    @Test
    void shouldStillWork_whenANewerGatewayAnswersAnOlderCarlosThatAskedForNoProof() throws Exception {
        // Older CARLOS sends no "prescreen" and checks the response's exact four fields: the gateway adds nothing.
        assertThat(agent().generate(request(false))).isNotNull();
        assertThat(lastRequest.has("prescreen")).isFalse();
    }

    @Test
    void shouldRejectAnUnaskedProof_soTheOldExactFieldCheckStillHolds() {
        alter = counts(3, 1, 0, 0);
        assertThatThrownBy(() -> agent().generate(request(false))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldStayAGenericRejection_whenAnOlderGatewayRefusesTheUnknownRequestField() {
        status = 400;
        rawBody = "{\"error\":\"Request or generated draft failed validation\"}";
        assertThatThrownBy(() -> agent().generate(request(true)))
                .isInstanceOf(IOException.class).isNotInstanceOf(ClinicalSummaryAgentRefusedException.class)
                .hasMessage("Agent request rejected");
    }

    @Test
    void shouldSayWhyTheSafetyCheckFailed_whenTheGatewayAnswers422WithAFixedReason() {
        for (String reason : List.of("answer", "call")) {
            status = 422;
            rawBody = "{\"error\":\"prescreen_failed\",\"reason\":\"" + reason + "\"}";
            assertRefused(ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_FAILED);
        }
        rawBody = "{\"error\":\"prescreen_failed\",\"reason\":\"off\"}";
        assertRefused(ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_OFF);
        rawBody = "{\"error\":\"prescreen_failed\",\"reason\":\"deadline\"}";
        assertRefused(ClinicalSummaryAgentRefusedException.Kind.DEADLINE);
    }

    @Test
    void shouldSayTheSharedTimeBudgetRanOut_whenTheGatewayAnswers504Deadline() {
        status = 504;
        rawBody = "{\"error\":\"deadline\"}";
        assertRefused(ClinicalSummaryAgentRefusedException.Kind.DEADLINE);
    }

    @Test
    void shouldStayGeneric_whenTheErrorAnswerIsNotOneOfTheTwoFixedOnes() {
        String[][] cases = {
                {"422", "{\"error\":\"prescreen_failed\",\"reason\":\"something else\"}"},
                {"422", "{\"error\":\"other\"}"},
                {"422", "not json at all"},
                {"422", "[1,2]"},
                {"504", "{\"error\":\"other\"}"},
                {"502", "{\"error\":\"deadline\"}"},
                {"400", "{\"error\":\"prescreen_failed\",\"reason\":\"off\"}"},
                {"422", "{\"error\":\"prescreen_failed\",\"reason\":\"off\",\"pad\":\"" + "x".repeat(2000) + "\"}"}};
        for (String[] answer : cases) {
            status = Integer.parseInt(answer[0]);
            rawBody = answer[1];
            assertThatThrownBy(() -> agent().generate(request(true)))
                    .as(answer[0] + " " + answer[1].substring(0, Math.min(40, answer[1].length())))
                    .isInstanceOf(IOException.class).isNotInstanceOf(ClinicalSummaryAgentRefusedException.class);
        }
    }

    @Test
    void shouldOnlyTheGatewayAdapterClaimToScreen_whenAskedWhichAgentsCan() {
        assertThat(agent().screensDocuments()).isTrue();
        assertThat(new ClinicalSummaryAgent() {
            @Override public String displayName() { return "Direct"; }
            @Override public JsonNode generate(JsonNode request) { return null; }
        }.screensDocuments()).isFalse();
    }

    @Test
    void shouldRequireThePrescreenByDefault_andOnlyAnExactFalseSwitchesItOff() {
        Properties properties = new Properties();
        assertThat(ClinicalSummaryAgents.requirePrescreen(properties)).isTrue();
        for (String off : new String[] {"false", "FALSE", " false "}) {
            properties.setProperty(ClinicalSummaryAgents.REQUIRE_PRESCREEN, off);
            assertThat(ClinicalSummaryAgents.requirePrescreen(properties)).as(off).isFalse();
        }
        for (String on : new String[] {"true", "flase", "no", "0", ""}) {
            properties.setProperty(ClinicalSummaryAgents.REQUIRE_PRESCREEN, on);
            assertThat(ClinicalSummaryAgents.requirePrescreen(properties)).as("'" + on + "'").isTrue();
        }
    }
}
