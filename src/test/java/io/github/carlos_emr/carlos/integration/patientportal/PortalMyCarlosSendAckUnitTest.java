/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The clinic's signed acknowledgement of a patient's sent message, against the shared fixture (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendAckUnitTest {
    private static final JsonNode FIXTURE = fixture();
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendAckUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IllegalStateException("shared send fixture is not installed");
            }
            return new ObjectMapper().readTree(input);
        } catch (IOException unreadable) {
            throw new IllegalStateException("shared send fixture is unreadable", unreadable);
        }
    }

    /** A fixture value as the plain Java values the contract code works on. */
    private static Object plain(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            Map<String, Object> out = new LinkedHashMap<>();
            node.properties().forEach(e -> out.put(e.getKey(), plain(e.getValue())));
            return out;
        }
        if (node.isArray()) {
            List<Object> out = new ArrayList<>();
            node.forEach(item -> out.add(plain(item)));
            return out;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.longValue();
        }
        return node.asText();
    }

    private static PortalMyCarlosSendAck.Facts facts(Map<?, ?> ack) {
        return new PortalMyCarlosSendAck.Facts(UUID.fromString((String) ack.get("message_id")),
                (String) ack.get("clinic_id"), (String) ack.get("recipient_id"), (String) ack.get("device_key_id"),
                (String) ack.get("chain_head"), (String) ack.get("state"), (String) ack.get("reason"),
                (String) ack.get("ref"), (Long) ack.get("at"));
    }

    private static PortalMyCarlosSendCompactComposer signer() {
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR), (bytes, kid) -> {
            try {
                Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
                signature.initSign(CLINIC_PAIR.getPrivate());
                signature.update(bytes);
                return signature.sign();
            } catch (Exception failure) {
                throw new IOException("FAKE signing failed", failure);
            }
        });
    }

    static Stream<Arguments> ackCases() {
        List<Arguments> cases = new ArrayList<>();
        FIXTURE.get("ack_cases").forEach(c -> cases.add(Arguments.of(c.get("name").asText(), c.get("object"),
                "accept".equals(c.get("expect").asText()) ? null : c.get("expect").asText())));
        return cases.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("ackCases")
    @DisplayName("should accept and refuse each acknowledgement as the shared fixture says")
    void shouldCheckEachAck_asTheFixtureSays(String name, JsonNode object, String expected) {
        assertThat(PortalMyCarlosSendAck.check(plain(object))).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("ackCases")
    @DisplayName("should rebuild every acceptable acknowledgement byte for byte from its facts")
    void shouldRebuildEachAcceptedAck_byteForByte(String name, JsonNode object, String expected) {
        if (expected != null) {
            return;
        }
        Map<?, ?> ack = (Map<?, ?>) plain(object);

        Map<String, Object> rebuilt = PortalMyCarlosSendAck.claims(facts(ack), (String) ack.get("kid"));

        assertThat(PortalMyCarlosSendJson.canonical(rebuilt)).isEqualTo(PortalMyCarlosSendJson.canonical(ack));
    }

    @Test
    @DisplayName("should rebuild the fixture's five acknowledgements and their signing inputs")
    void shouldRebuildTheFixtureAcks_withTheirSigningInputs() {
        HexFormat hex = HexFormat.of();
        for (String state : List.of("collected", "filed", "refused", "recalled", "recall_refused")) {
            JsonNode vector = FIXTURE.get("acks").get(state);
            // "collected" carries canonical + signing_input; the other four carry their canonical hex alone.
            byte[] canonical = hex.parseHex((vector.has("canonical") ? vector.at("/canonical/hex") : vector.get("hex")).asText());
            Map<?, ?> ack = (Map<?, ?>) PortalMyCarlosSendJson.parseCanonical(canonical).value();

            byte[] rebuilt = PortalMyCarlosSendJson.canonical(PortalMyCarlosSendAck.claims(facts(ack), (String) ack.get("kid")));

            assertThat(rebuilt).as(state).isEqualTo(canonical);
            if (vector.has("signing_input")) {
                assertThat(PortalMyCarlosSendContract.SignedObject.ACK.signingInput(rebuilt)).as(state)
                        .isEqualTo(hex.parseHex(vector.at("/signing_input/hex").asText()));
            }
        }
    }

    @Test
    @DisplayName("should sign a filed acknowledgement with the clinic key over the ack domain only")
    void shouldSignWithTheClinicKey_overTheAckDomain() throws Exception {
        Map<?, ?> base = (Map<?, ?>) plain(FIXTURE.at("/ack_cases/1/object"));
        PortalMyCarlosSendCompactComposer signer = signer();

        String compact = PortalMyCarlosSendAck.compose(signer, facts(base));

        String[] halves = compact.split("\\.", -1);
        byte[] payload = PortalMyCarlosSendJson.base64UrlDecode(halves[0]);
        byte[] signature = PortalMyCarlosSendJson.base64UrlDecode(halves[1]);
        Map<?, ?> signed = (Map<?, ?>) PortalMyCarlosSendJson.parseCanonical(payload).value();
        assertThat(signed.get("kid")).isEqualTo(signer.kid());
        assertThat(signed.get("scan")).isEqualTo("clean");
        assertThat(PortalMyCarlosSendAck.check(signed)).isNull();
        Signature check = Signature.getInstance("SHA256withECDSAinP1363Format");
        check.initVerify(CLINIC_PAIR.getPublic());
        check.update(PortalMyCarlosSendContract.SignedObject.ACK.signingInput(payload));
        assertThat(check.verify(signature)).isTrue();
        Signature other = Signature.getInstance("SHA256withECDSAinP1363Format");
        other.initVerify(CLINIC_PAIR.getPublic());
        other.update(PortalMyCarlosSendContract.SignedObject.REQUEST.signingInput(payload));
        assertThat(other.verify(signature)).isFalse();
    }

    @Test
    @DisplayName("should refuse to sign an acknowledgement the app would refuse")
    void shouldRefuseToSign_whenTheAppWouldRefuse() {
        Map<?, ?> base = (Map<?, ?>) plain(FIXTURE.at("/ack_cases/0/object"));
        PortalMyCarlosSendAck.Facts good = facts(base);
        PortalMyCarlosSendCompactComposer signer = signer();

        assertThatThrownBy(() -> PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(good.messageId(),
                good.clinicId(), good.recipientId(), good.deviceKeyId(), good.chainHead(), "refused", null, good.ref(),
                good.at()))).isInstanceOf(IllegalArgumentException.class).hasMessage("reason_mismatch");
        assertThatThrownBy(() -> PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(good.messageId(),
                good.clinicId(), good.recipientId(), good.deviceKeyId(), good.chainHead(), "refused", "recall_too_late",
                good.ref(), good.at()))).isInstanceOf(IllegalArgumentException.class).hasMessage("bad_reason");
        assertThatThrownBy(() -> PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(good.messageId(),
                good.clinicId(), good.recipientId(), good.deviceKeyId(), good.chainHead(), "read", null, good.ref(),
                good.at()))).isInstanceOf(IllegalArgumentException.class).hasMessage("bad_type");
        assertThatThrownBy(() -> PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(good.messageId(),
                good.clinicId(), good.recipientId(), good.deviceKeyId(), "not-a-head", "collected", null, good.ref(),
                good.at()))).isInstanceOf(IllegalArgumentException.class).hasMessage("bad_hash");
    }

    private static Map<String, Object> baseAck() {
        @SuppressWarnings("unchecked")
        Map<String, Object> ack = (Map<String, Object>) plain(FIXTURE.at("/ack_cases/0/object"));
        return ack;
    }

    @Test
    @DisplayName("should refuse a message id that is not a random lowercase UUID")
    void shouldRefuse_forAMessageIdThatIsNotAVersion4Uuid() {
        Map<String, Object> timeBased = baseAck();
        timeBased.put("message_id", "5b0f6f0a-1c3d-1e8a-9a41-0d1e2f3a4b5c");
        Map<String, Object> upper = baseAck();
        upper.put("message_id", "5B0F6F0A-1C3D-4E8A-9A41-0D1E2F3A4B5C");

        assertThat(PortalMyCarlosSendAck.check(timeBased)).isEqualTo("bad_id");
        assertThat(PortalMyCarlosSendAck.check(upper)).isEqualTo("bad_id");
        assertThat(PortalMyCarlosSendAck.check(baseAck())).isNull();
    }

    @Test
    @DisplayName("should give the reference checker's first reason when an acknowledgement has two faults")
    void shouldGiveTheReferenceOrder_whenTwoFieldsAreWrong() {
        Map<String, Object> reasonAndRef = baseAck();
        reasonAndRef.put("reason", "expired");
        reasonAndRef.put("ref", "short");
        Map<String, Object> scanAndId = baseAck();
        scanAndId.put("scan", "clean");
        scanAndId.put("clinic_id", 5L);
        Map<String, Object> idAndHead = baseAck();
        idAndHead.put("kid", "has space");
        idAndHead.put("chain_head", "nothex");

        assertThat(PortalMyCarlosSendAck.check(reasonAndRef)).isEqualTo("reason_mismatch");
        assertThat(PortalMyCarlosSendAck.check(scanAndId)).isEqualTo("scan_mismatch");
        assertThat(PortalMyCarlosSendAck.check(idAndHead)).isEqualTo("bad_id");
    }

    @Test
    @DisplayName("should say clean only on a filed and rejected only on a scan_rejected refusal")
    void shouldDeriveTheScan_fromStateAndReason() {
        assertThat(PortalMyCarlosSendAck.scanFor("filed", null)).isEqualTo("clean");
        assertThat(PortalMyCarlosSendAck.scanFor("refused", "scan_rejected")).isEqualTo("rejected");
        assertThat(PortalMyCarlosSendAck.scanFor("refused", "scan_unavailable")).isNull();
        assertThat(PortalMyCarlosSendAck.scanFor("collected", null)).isNull();
        assertThat(PortalMyCarlosSendAck.scanFor("recalled", null)).isNull();
    }

    @Test
    @DisplayName("should make each ref 22 random base64url characters")
    void shouldMakeRandomRefs_of22Characters() {
        SecureRandom random = new SecureRandom();
        Set<String> refs = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String ref = PortalMyCarlosSendAck.newRef(random);
            assertThat(ref).matches("[A-Za-z0-9_-]{22}");
            refs.add(ref);
        }
        assertThat(refs).hasSize(200);
    }

    @Test
    @DisplayName("should list exactly the fixture's refusal and recall-refusal reasons")
    void shouldListTheFixtureReasons_exactly() {
        Set<String> refusals = new HashSet<>();
        FIXTURE.get("refusal_reasons").forEach(r -> refusals.add(r.asText()));
        Set<String> recalls = new HashSet<>();
        FIXTURE.get("recall_refusal_reasons").forEach(r -> recalls.add(r.asText()));
        Set<String> states = new HashSet<>();
        FIXTURE.get("ack_states").forEach(r -> states.add(r.asText()));

        assertThat(PortalMyCarlosSendAck.REFUSAL_REASONS).isEqualTo(refusals);
        assertThat(PortalMyCarlosSendAck.RECALL_REFUSAL_REASONS).isEqualTo(recalls);
        assertThat(PortalMyCarlosSendAck.STATES).isEqualTo(states);
    }
}
