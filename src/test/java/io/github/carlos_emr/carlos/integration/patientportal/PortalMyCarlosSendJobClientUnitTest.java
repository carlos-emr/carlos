/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.Answer;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.Claimed;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.ContractBroken;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.JobRefused;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.ResultAnswer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Drives {@link PortalMyCarlosSendJobClient} through every answer in the portal's pinned route file
 * ({@code /mycarlos/send-job-routes-v1.json}, copied byte for byte from the portal) with a FAKE exchange.
 * The file's own sha256 is pinned here, so a changed copy fails before anything else does.
 *
 * @since 2026-12-16
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendJobClientUnitTest {

    private static final String ROUTES_SHA256 = "2cda3b4a8384aa3c71383f4d767fa2ee321f115b90c57cf8f88ecfb6aade65c7";
    private static final byte[] ROUTE_BYTES = resource("/mycarlos/send-job-routes-v1.json");
    private static final JsonNode ROUTES = json(ROUTE_BYTES);
    private static final String TOKEN = "A".repeat(42) + "w";
    private static final String ACK = "eyJ0eXAiOiJGQUtFIn0.c2lnbmF0dXJl";

    /** A FAKE portal: answers in order and keeps every request it was sent. */
    private static final class Fake implements PortalMyCarlosSendJobClient.Exchange {
        final List<Answer> answers = new ArrayList<>();
        final List<String> calls = new ArrayList<>();
        final List<String> tokens = new ArrayList<>();
        final List<byte[]> bodies = new ArrayList<>();

        Fake answer(int status, String contentType, byte[] body) {
            answers.add(new Answer(status, contentType, body));
            return this;
        }

        Fake json(int status, Object body) {
            try {
                return answer(status, "application/json", new ObjectMapper().writeValueAsBytes(body));
            } catch (IOException impossible) {
                throw new IllegalStateException(impossible);
            }
        }

        @Override
        public Answer call(String method, String path, String leaseToken, byte[] body) {
            calls.add(method + " " + path);
            tokens.add(leaseToken);
            bodies.add(body.clone());
            return answers.remove(0);
        }
    }

    private static byte[] resource(String name) {
        try (InputStream input = PortalMyCarlosSendJobClientUnitTest.class.getResourceAsStream(name)) {
            if (input == null) throw new IllegalStateException("pinned route file is not installed");
            return input.readAllBytes();
        } catch (IOException unreadable) {
            throw new IllegalStateException("pinned route file is unreadable", unreadable);
        }
    }

    private static JsonNode json(byte[] bytes) {
        try {
            return new ObjectMapper().readTree(bytes);
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    private static JsonNode route(String name) {
        for (JsonNode route : ROUTES.get("routes")) {
            if (name.equals(route.get("name").asText())) return route;
        }
        throw new IllegalStateException("no route " + name);
    }

    private static PortalMyCarlosSendJobClient client(Fake fake) {
        return new PortalMyCarlosSendJobClient(fake);
    }

    private static Map<String, Object> claimedSend(long id, String state, byte[] outer) {
        return Map.of("id", id, "state", state, "outer", Base64.getUrlEncoder().withoutPadding().encodeToString(outer),
                "lease_token", TOKEN, "lease_expires_at", 1_800_000_000L);
    }

    @Test
    @DisplayName("should hold the route file byte for byte as the portal pinned it")
    void shouldHoldTheRouteFile_byteForByte() throws NoSuchAlgorithmException {
        assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(ROUTE_BYTES)))
                .isEqualTo(ROUTES_SHA256);
        assertThat(ROUTES.get("contract").asText()).isEqualTo("mycarlos-send/1");
        assertThat(ROUTES.get("format_version").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("should use the route file's paths, header and limits")
    void shouldUseTheRouteFiles_limits() {
        assertThat(ROUTES.get("lease_token").get("header").asText()).isEqualTo(PortalMyCarlosSendJobClient.LEASE_HEADER);
        assertThat(ROUTES.get("lease_token").get("pattern").asText()).isEqualTo("^[A-Za-z0-9_-]{43}$");
        JsonNode claim = route("claim");
        assertThat(claim.get("path").asText()).isEqualTo(PortalMyCarlosSendJobClient.ROOT + "/claim");
        assertThat(claim.get("request").get("limit").get("max").asInt()).isEqualTo(PortalMyCarlosSendJobClient.CLAIM_LIMIT_MAX);
        assertThat(claim.get("request").get("limit").get("min").asInt()).isEqualTo(1);
        assertThat(claim.get("request").get("lease_seconds").get("min").asInt())
                .isEqualTo(PortalMyCarlosSendJobClient.LEASE_SECONDS_MIN);
        assertThat(claim.get("request").get("lease_seconds").get("max").asInt())
                .isEqualTo(PortalMyCarlosSendJobClient.LEASE_SECONDS_MAX);
        assertThat(route("envelope").get("path").asText()).isEqualTo(PortalMyCarlosSendJobClient.ROOT + "/{id}/envelope");
        assertThat(route("chunk").get("path").asText())
                .isEqualTo(PortalMyCarlosSendJobClient.ROOT + "/{id}/attachments/{a}/chunks/{n}");
        assertThat(route("chunk").get("path_limits").get("a").get(1).asInt())
                .isEqualTo(PortalMyCarlosSendContract.ATTACHMENTS_MAX - 1);
        assertThat(route("chunk").get("path_limits").get("n").get(1).asInt())
                .isEqualTo(PortalMyCarlosSendOuter.CHUNKS_PER_ATTACHMENT_MAX - 1);
        assertThat(route("envelope").get("path_limits").get("id").get(1).asLong()).isEqualTo(Integer.MAX_VALUE);
        JsonNode result = route("result");
        assertThat(result.get("path").asText()).isEqualTo(PortalMyCarlosSendJobClient.ROOT + "/{id}/result");
        assertThat(result.get("request").get("ack").get("max_length").asInt()).isEqualTo(PortalMyCarlosSendJobClient.ACK_TEXT_MAX);
        assertThat(result.get("request").get("ack").get("min_length").asInt()).isEqualTo(3);
        List<String> outcomes = new ArrayList<>();
        result.get("request").get("outcome").get("one_of").forEach(o -> outcomes.add(o.asText()));
        assertThat(outcomes).containsExactly("collected", "filed", "refused");
    }

    @Test
    @DisplayName("should send the claim's two fields and read nothing to claim as an empty list")
    void shouldClaim_withTheTwoFields() throws IOException {
        Fake fake = new Fake().json(200, json(route("claim").get("answers").get(0).get("body").toString().getBytes(StandardCharsets.UTF_8)));
        assertThat(client(fake).claim(20, 300)).isEmpty();
        assertThat(fake.calls).containsExactly("POST /internal/carlos/mycarlos/sends/claim");
        assertThat(fake.tokens).containsOnlyNulls();
        assertThat(new String(fake.bodies.get(0), StandardCharsets.UTF_8)).isEqualTo("{\"limit\":20,\"lease_seconds\":300}");
        assertThatThrownBy(() -> client(new Fake()).claim(21, 300)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client(new Fake()).claim(0, 300)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client(new Fake()).claim(1, 29)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client(new Fake()).claim(1, 3601)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should read claimed sends with exactly the route file's fields")
    void shouldReadClaimedSends_withTheFilesFields() throws IOException {
        List<String> fields = new ArrayList<>();
        route("claim").get("answers").get(1).get("body_fields").get("sends").forEach(f -> fields.add(f.asText()));
        byte[] outer = "{\"FAKE\":\"outer\"}".getBytes(StandardCharsets.UTF_8);
        var send = claimedSend(7, "received", outer);
        assertThat(send.keySet()).containsExactlyInAnyOrderElementsOf(fields);
        Fake fake = new Fake().json(200, Map.of("sends", List.of(send, claimedSend(8, "collected", outer))));
        List<Claimed> claimed = client(fake).claim(2, 300);
        assertThat(claimed).extracting(Claimed::id).containsExactly(7L, 8L);
        assertThat(claimed).extracting(Claimed::state).containsExactly("received", "collected");
        assertThat(claimed.get(0).outer()).isEqualTo(outer);
        assertThat(claimed.get(0).leaseToken()).isEqualTo(TOKEN);
        assertThat(claimed.get(0).leaseExpiresAt()).isEqualTo(1_800_000_000L);
        assertThat(claimed.get(0).toString()).doesNotContain(TOKEN).doesNotContain("7");
    }

    @Test
    @DisplayName("should refuse a claim answer the route file does not describe")
    void shouldRefuseAClaimAnswer_outsideTheFile() {
        byte[] outer = "{}".getBytes(StandardCharsets.UTF_8);
        var good = claimedSend(7, "received", outer);
        List<Object> broken = new ArrayList<>();
        broken.add(Map.of("sends", List.of(good), "extra", 1));
        broken.add(Map.of("sends", List.of(good, claimedSend(8, "received", outer))));
        broken.add(Map.of("sends", List.of(claimedSend(7, "filed", outer))));
        broken.add(Map.of("sends", List.of(claimedSend(0, "received", outer))));
        broken.add(Map.of("sends", List.of(claimedSend(2_147_483_648L, "received", outer))));
        var extra = new java.util.HashMap<>(good);
        extra.put("demographic_no", 7);
        broken.add(Map.of("sends", List.of(extra)));
        var shortToken = new java.util.HashMap<>(good);
        shortToken.put("lease_token", "short");
        broken.add(Map.of("sends", List.of(shortToken)));
        var padded = new java.util.HashMap<>(good);
        padded.put("outer", "e30=");
        broken.add(Map.of("sends", List.of(padded)));
        var trailingBits = new java.util.HashMap<>(good);
        trailingBits.put("outer", "e31");
        broken.add(Map.of("sends", List.of(trailingBits)));
        var stringExpiry = new java.util.HashMap<>(good);
        stringExpiry.put("lease_expires_at", "1800000000");
        broken.add(Map.of("sends", List.of(stringExpiry)));
        for (Object body : broken) {
            assertThatThrownBy(() -> client(new Fake().json(200, body)).claim(1, 300)).as(body.toString())
                    .isInstanceOf(ContractBroken.class);
        }
        assertThatThrownBy(() -> client(new Fake().json(200, Map.of("sends", List.of(good, good)))).claim(2, 300))
                .as("the same id twice").isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().json(201, Map.of("sends", List.of()))).claim(1, 300))
                .as("another status").isInstanceOf(ContractBroken.class);
    }

    @Test
    @DisplayName("should fetch sealed parts under the lease header and read not_found as no part")
    void shouldFetchSealedParts_underTheLease() throws IOException {
        for (String name : List.of("envelope", "chunk")) {
            JsonNode found = route(name).get("answers").get(0);
            JsonNode missing = route(name).get("answers").get(1);
            assertThat(found.get("content_type").asText()).isEqualTo("application/octet-stream");
            byte[] sealed = {1, 2, 3};
            Fake fake = new Fake().answer(found.get("status").asInt(), "application/octet-stream", sealed)
                    .answer(missing.get("status").asInt(), "application/json",
                            missing.get("body").toString().getBytes(StandardCharsets.UTF_8));
            var client = client(fake);
            Optional<byte[]> first = "envelope".equals(name) ? client.envelope(7, TOKEN) : client.chunk(7, 9, 127, TOKEN);
            Optional<byte[]> second = "envelope".equals(name) ? client.envelope(7, TOKEN) : client.chunk(7, 9, 127, TOKEN);
            assertThat(first).hasValueSatisfying(bytes -> assertThat(bytes).isEqualTo(sealed));
            assertThat(second).as(name + " not_found").isEmpty();
            assertThat(fake.tokens).containsOnly(TOKEN);
            assertThat(fake.bodies).allSatisfy(body -> assertThat(body).isEmpty());
            assertThat(fake.calls.get(0)).isEqualTo("envelope".equals(name)
                    ? "GET /internal/carlos/mycarlos/sends/7/envelope"
                    : "GET /internal/carlos/mycarlos/sends/7/attachments/9/chunks/127");
        }
        var client = client(new Fake());
        assertThatThrownBy(() -> client.chunk(7, 10, 0, TOKEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.chunk(7, 0, 128, TOKEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.chunk(7, -1, 0, TOKEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.envelope(0, TOKEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.envelope(7, "short")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse a sealed part with another type, no bytes or too many")
    void shouldRefuseASealedPart_outsideTheFile() {
        assertThatThrownBy(() -> client(new Fake().answer(200, "application/json", new byte[] {1})).envelope(7, TOKEN))
                .isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().answer(200, null, new byte[] {1})).envelope(7, TOKEN))
                .isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().answer(200, "application/octet-stream", new byte[0])).envelope(7, TOKEN))
                .isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().answer(200, "application/octet-stream",
                new byte[PortalMyCarlosSendOuter.ENVELOPE_SEALED_MAX + 1])).envelope(7, TOKEN))
                .isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().answer(404, "application/json",
                "{\"detail\":\"lease_expired\"}".getBytes(StandardCharsets.UTF_8))).envelope(7, TOKEN))
                .isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().answer(500, "text/plain", new byte[] {1})).chunk(7, 0, 0, TOKEN))
                .isInstanceOf(ContractBroken.class);
    }

    @Test
    @DisplayName("should read every result answer in the route file as its outcome")
    void shouldReadEveryResultAnswer_asItsOutcome() throws IOException {
        Map<String, ResultAnswer> expected = Map.of(
                "a result recorded", ResultAnswer.RECORDED,
                "the same outcome and the same ack bytes again (a repeat after a lost answer)", ResultAnswer.ALREADY_RECORDED,
                "an unknown id, another clinic's send, or a wrong token", ResultAnswer.NOT_FOUND,
                "an outcome the send's state does not allow, or any other result after filed or refused", ResultAnswer.CONFLICT,
                "the lease ran out first (the lease is freed, so the send can be claimed again)", ResultAnswer.LEASE_EXPIRED,
                "an ack the portal cannot match to this send and outcome", ResultAnswer.BAD_ACK);
        int driven = 0;
        for (JsonNode answer : route("result").get("answers")) {
            String outcome = answer.get("body").has("state") ? answer.get("body").get("state").asText() : "filed";
            Fake fake = new Fake().answer(answer.get("status").asInt(), "application/json",
                    answer.get("body").toString().getBytes(StandardCharsets.UTF_8));
            assertThat(client(fake).result(7, TOKEN, outcome, ACK)).as(answer.get("case").asText())
                    .isEqualTo(expected.get(answer.get("case").asText()));
            driven++;
        }
        assertThat(driven).isEqualTo(expected.size());
    }

    @Test
    @DisplayName("should send the result's token, outcome and stored ack, and refuse anything else first")
    void shouldSendTheResult_withTheStoredAck() throws IOException {
        Fake fake = new Fake().json(200, Map.of("state", "collected", "recorded", true));
        assertThat(client(fake).result(7, TOKEN, "collected", ACK)).isEqualTo(ResultAnswer.RECORDED);
        assertThat(fake.calls).containsExactly("POST /internal/carlos/mycarlos/sends/7/result");
        assertThat(fake.tokens).containsOnlyNulls();
        assertThat(new String(fake.bodies.get(0), StandardCharsets.UTF_8))
                .isEqualTo("{\"lease_token\":\"" + TOKEN + "\",\"outcome\":\"collected\",\"ack\":\"" + ACK + "\"}");
        var client = client(new Fake());
        assertThatThrownBy(() -> client.result(7, TOKEN, "recalled", ACK)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.result(7, TOKEN, "filed", "no-dot")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.result(7, TOKEN, "filed", "a.")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.result(7, TOKEN, "filed", "a." + "b".repeat(6143)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(client(new Fake().json(200, Map.of("state", "filed", "recorded", false)))
                .result(7, TOKEN, "filed", "a." + "b".repeat(6142))).isEqualTo(ResultAnswer.ALREADY_RECORDED);
        assertThatThrownBy(() -> client.result(7, null, "filed", ACK)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse a result answer for another outcome or with extra fields")
    void shouldRefuseAResultAnswer_outsideTheFile() {
        List<Object> broken = List.of(
                Map.of("state", "refused", "recorded", true),
                Map.of("state", "filed", "recorded", "true"),
                Map.of("state", "filed", "recorded", true, "id", 7),
                Map.of("state", "filed"));
        for (Object body : broken) {
            assertThatThrownBy(() -> client(new Fake().json(200, body)).result(7, TOKEN, "filed", ACK)).as(body.toString())
                    .isInstanceOf(ContractBroken.class);
        }
        assertThatThrownBy(() -> client(new Fake().json(409, Map.of("detail", "not_found"))).result(7, TOKEN, "filed", ACK))
                .isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().json(422, Map.of("detail", List.of(Map.of("msg", "FAKE")))))
                .result(7, TOKEN, "filed", ACK)).as("FastAPI's validation list").isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().answer(200, "application/json", "not json".getBytes(StandardCharsets.UTF_8)))
                .result(7, TOKEN, "filed", ACK)).isInstanceOf(ContractBroken.class);
    }

    @Test
    @DisplayName("should stop the whole job, on every route, when the portal refuses the caller")
    void shouldStopTheJob_whenThePortalRefusesTheCaller() {
        JsonNode refusals = ROUTES.get("caller").get("refusals");
        assertThat(refusals).hasSize(2);
        for (JsonNode refusal : refusals) {
            byte[] body = refusal.get("body").toString().getBytes(StandardCharsets.UTF_8);
            int status = refusal.get("status").asInt();
            assertThatThrownBy(() -> client(new Fake().answer(status, "application/json", body)).claim(1, 300))
                    .as(refusal.get("case").asText()).isInstanceOf(JobRefused.class);
            assertThatThrownBy(() -> client(new Fake().answer(status, "application/json", body)).envelope(7, TOKEN))
                    .isInstanceOf(JobRefused.class);
            assertThatThrownBy(() -> client(new Fake().answer(status, "application/json", body)).chunk(7, 0, 0, TOKEN))
                    .isInstanceOf(JobRefused.class);
            assertThatThrownBy(() -> client(new Fake().answer(status, "application/json", body)).result(7, TOKEN, "filed", ACK))
                    .isInstanceOf(JobRefused.class);
        }
        assertThatThrownBy(() -> client(new Fake().json(403, Map.of("detail", "other"))).claim(1, 300))
                .isInstanceOf(ContractBroken.class);
        assertThat(new JobRefused().getMessage()).doesNotContain("7");
    }
}
