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
 * ({@code /mycarlos/send-job-routes-v2.json}, copied byte for byte from the portal) with a FAKE exchange.
 * The file's own sha256 is pinned here, so a changed copy fails before anything else does. Version 2 adds
 * only the closed-requests route; every version 1 route, field and answer is unchanged.
 *
 * @since 2026-12-16
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendJobClientUnitTest {

    private static final String ROUTES_SHA256 = "e21720c46ab5dcb22369a4ac578a329fe4cac906e4532342330e750260a5fcc7";
    private static final byte[] ROUTE_BYTES = resource("/mycarlos/send-job-routes-v2.json");
    private static final String REF = "FAKEref_0123456789-abc";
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

    /** One of a route's answers, found by its {@code case} so that an answer added to the file moves nothing. */
    private static JsonNode answer(String route, String scenario) {
        for (JsonNode answer : route(route).get("answers")) {
            if (scenario.equals(answer.get("case").asText())) return answer;
        }
        throw new IllegalStateException("no answer " + scenario + " in " + route);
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
        assertThat(ROUTES.get("format_version").asInt()).isEqualTo(2);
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

    private static Map<String, Object> closedRequest(String ref, String state, long closedAt, long seq) {
        return Map.of("request_ref", ref, "state", state, "closed_at", closedAt, "seq", seq);
    }

    @Test
    @DisplayName("should use the closed route's path, limits and default page as the route file sets them")
    void shouldUseTheClosedRoutes_limits() {
        JsonNode closed = route("closed");
        assertThat(closed.get("method").asText()).isEqualTo("POST");
        assertThat(closed.get("path").asText()).isEqualTo(PortalMyCarlosSendJobClient.CLOSED_PATH);
        assertThat(closed.get("request").get("limit").get("max").asInt()).isEqualTo(PortalMyCarlosSendJobClient.CLOSED_LIMIT_MAX);
        assertThat(closed.get("request").get("limit").get("min").asInt()).isEqualTo(1);
        assertThat(closed.get("request").get("after").get("min").asLong()).isZero();
        assertThat(closed.get("request").get("after").get("max").asLong()).isEqualTo(Long.MAX_VALUE);
        assertThat(PortalUploadRequestClosingService.PAGE).isEqualTo(closed.get("request").get("limit").get("max").asInt());
        List<String> fields = new ArrayList<>();
        closed.get("closed_request").fieldNames().forEachRemaining(fields::add);
        assertThat(closedRequest(REF, "declined", 1, 1).keySet()).containsExactlyInAnyOrderElementsOf(fields);
        assertThat(closed.get("closed_request").get("state").asText()).isEqualTo("declined or expired");
    }

    @Test
    @DisplayName("should send the cursor and page size, and read an empty page as the cursor unchanged")
    void shouldAskForClosedRequests_afterTheCursor() throws IOException {
        JsonNode empty = answer("closed", "nothing closed after the cursor");
        Fake fake = new Fake().answer(empty.get("status").asInt(), "application/json",
                empty.get("body").toString().getBytes(StandardCharsets.UTF_8));
        PortalMyCarlosSendJobClient.ClosedPage page = client(fake).closed(0, 100);
        assertThat(page.requests()).isEmpty();
        assertThat(page.after()).isZero();
        assertThat(fake.calls).containsExactly("POST " + PortalMyCarlosSendJobClient.CLOSED_PATH);
        assertThat(fake.tokens).containsOnlyNulls();
        assertThat(new String(fake.bodies.get(0), StandardCharsets.UTF_8)).isEqualTo("{\"after\":0,\"limit\":100}");

        Fake later = new Fake().json(200, Map.of("requests", List.of(), "after", 41));
        assertThat(client(later).closed(41, 1).after()).as("the portal echoes the cursor").isEqualTo(41);
        assertThat(new String(later.bodies.get(0), StandardCharsets.UTF_8)).isEqualTo("{\"after\":41,\"limit\":1}");

        var client = client(new Fake());
        assertThatThrownBy(() -> client.closed(-1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.closed(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.closed(0, 101)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should keep a cursor already read when the route file's empty page answers it unchanged")
    void shouldKeepTheCursor_whenTheRouteFilesEmptyPageAnswersACursorAlreadyRead() throws IOException {
        JsonNode closed = route("closed");
        assertThat(closed.get("next_after").asText()).contains("last seq").contains("unchanged");
        JsonNode read = answer("closed", "nothing closed after a cursor already read");
        long cursor = read.get("request").get("after").asLong();
        assertThat(cursor).isPositive();
        Fake fake = new Fake().answer(read.get("status").asInt(), "application/json",
                read.get("body").toString().getBytes(StandardCharsets.UTF_8));
        PortalMyCarlosSendJobClient.ClosedPage page = client(fake).closed(cursor, PortalMyCarlosSendJobClient.CLOSED_LIMIT_MAX);
        assertThat(page.requests()).isEmpty();
        assertThat(page.after()).isEqualTo(cursor);
        assertThat(new String(fake.bodies.get(0), StandardCharsets.UTF_8))
                .isEqualTo("{\"after\":" + cursor + ",\"limit\":" + PortalMyCarlosSendJobClient.CLOSED_LIMIT_MAX + "}");
    }

    @Test
    @DisplayName("should read closed requests in seq order with the last seq as the next cursor")
    void shouldReadClosedRequests_withTheLastSeqAsCursor() throws IOException {
        List<String> fields = new ArrayList<>();
        answer("closed", "requests closed after the cursor").get("body_fields").get("requests").forEach(f -> fields.add(f.asText()));
        assertThat(closedRequest(REF, "declined", 1, 1).keySet()).containsExactlyInAnyOrderElementsOf(fields);
        String other = "FAKEref_9876543210-xyz";
        Fake fake = new Fake().json(200, Map.of("requests",
                List.of(closedRequest(REF, "declined", 1_800_000_100L, 8), closedRequest(other, "expired", 1_800_000_000L, 12)),
                "after", 12));
        PortalMyCarlosSendJobClient.ClosedPage page = client(fake).closed(7, 2);
        assertThat(page.after()).isEqualTo(12);
        assertThat(page.requests()).extracting(PortalMyCarlosSendJobClient.Closed::requestRef).containsExactly(REF, other);
        assertThat(page.requests()).extracting(PortalMyCarlosSendJobClient.Closed::state).containsExactly("declined", "expired");
        assertThat(page.requests()).extracting(PortalMyCarlosSendJobClient.Closed::closedAt)
                .containsExactly(1_800_000_100L, 1_800_000_000L);
        assertThat(page.requests()).extracting(PortalMyCarlosSendJobClient.Closed::seq).containsExactly(8L, 12L);
        assertThat(page.requests().get(0).toString()).doesNotContain(REF).doesNotContain("1800000100");
    }

    @Test
    @DisplayName("should refuse a closed page the route file does not describe")
    void shouldRefuseAClosedPage_outsideTheFile() throws IOException {
        var good = closedRequest(REF, "declined", 1_800_000_000L, 5);
        List<Object> broken = new ArrayList<>();
        broken.add(Map.of("requests", List.of(good)));
        broken.add(Map.of("requests", List.of(good), "after", 5, "extra", 1));
        broken.add(Map.of("requests", List.of(good), "after", 4));
        broken.add(Map.of("requests", List.of(good), "after", 6));
        broken.add(Map.of("requests", List.of(), "after", 0));
        broken.add(Map.of("requests", List.of(good), "after", "5"));
        broken.add(Map.of("requests", List.of(closedRequest(REF, "declined", 1_800_000_000L, 3)), "after", 3));
        broken.add(Map.of("requests", List.of(closedRequest(REF, "declined", 1_800_000_000L, 4)), "after", 4));
        broken.add(Map.of("requests", List.of(closedRequest(REF, "withdrawn", 1_800_000_000L, 5)), "after", 5));
        broken.add(Map.of("requests", List.of(closedRequest(REF, "open", 1_800_000_000L, 5)), "after", 5));
        broken.add(Map.of("requests", List.of(closedRequest("short", "declined", 1_800_000_000L, 5)), "after", 5));
        broken.add(Map.of("requests", List.of(closedRequest(REF + "x", "declined", 1_800_000_000L, 5)), "after", 5));
        broken.add(Map.of("requests", List.of(closedRequest("FAKEref_0123456789+abc", "declined", 1_800_000_000L, 5)), "after", 5));
        broken.add(Map.of("requests", List.of(closedRequest(REF, "declined", 0, 5)), "after", 5));
        var stringTime = new java.util.HashMap<>(good);
        stringTime.put("closed_at", "1800000000");
        broken.add(Map.of("requests", List.of(stringTime), "after", 5));
        var extra = new java.util.HashMap<>(good);
        extra.put("demographic_no", 7);
        broken.add(Map.of("requests", List.of(extra), "after", 5));
        var missing = new java.util.HashMap<>(good);
        missing.remove("seq");
        broken.add(Map.of("requests", List.of(missing), "after", 5));
        String other = "FAKEref_9876543210-xyz";
        broken.add(Map.of("requests", List.of(good, closedRequest(other, "expired", 1_800_000_000L, 5)), "after", 5));
        broken.add(Map.of("requests", List.of(closedRequest(other, "expired", 1_800_000_000L, 6), good), "after", 5));
        broken.add(Map.of("requests", List.of(good, closedRequest(REF, "expired", 1_800_000_000L, 6)), "after", 6));
        for (Object body : broken) {
            assertThatThrownBy(() -> client(new Fake().json(200, body)).closed(4, 2)).as(body.toString())
                    .isInstanceOf(ContractBroken.class);
        }
        var twoGood = Map.of("requests", List.of(good, closedRequest(other, "expired", 1_800_000_000L, 6)), "after", 6);
        assertThat(client(new Fake().json(200, twoGood)).closed(4, 2).after()).as("control: the same page fits 2").isEqualTo(6);
        assertThatThrownBy(() -> client(new Fake().json(200, twoGood)).closed(4, 1))
                .as("more than the limit").isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().json(201, Map.of("requests", List.of(), "after", 4))).closed(4, 1))
                .as("another status").isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().json(422, Map.of("detail", List.of(Map.of("msg", "FAKE"))))).closed(4, 1))
                .as("FastAPI's validation list").isInstanceOf(ContractBroken.class);
        assertThatThrownBy(() -> client(new Fake().json(200, Map.of("requests", List.of(good), "after", 5))).closed(5, 1))
                .as("a seq at the cursor").isInstanceOf(ContractBroken.class);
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
            assertThatThrownBy(() -> client(new Fake().answer(status, "application/json", body)).closed(0, 50))
                    .isInstanceOf(JobRefused.class);
        }
        assertThatThrownBy(() -> client(new Fake().json(403, Map.of("detail", "other"))).claim(1, 300))
                .isInstanceOf(ContractBroken.class);
        assertThat(new JobRefused().getMessage()).doesNotContain("7");
    }
}
