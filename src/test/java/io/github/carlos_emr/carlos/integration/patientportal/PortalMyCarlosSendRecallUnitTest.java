/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** A patient's signed recall of a sent message, as CARLOS verifies and binds it (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendRecallUnitTest {
    private static final JsonNode FIXTURE = fixture();
    private static final HexFormat HEX = HexFormat.of();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendRecallUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IllegalStateException("shared send fixture is not installed");
            }
            return new ObjectMapper().readTree(input);
        } catch (IOException unreadable) {
            throw new IllegalStateException("shared send fixture is unreadable", unreadable);
        }
    }

    /** A fixture value as plain Java values (a non-integral number stays a double, so it fails as one). */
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
        return node.isNumber() ? Double.valueOf(node.doubleValue()) : node.asText();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(String pointer) {
        return (Map<String, Object>) plain(FIXTURE.at(pointer));
    }

    static Stream<Arguments> recallCases() {
        List<Arguments> cases = new ArrayList<>();
        FIXTURE.get("recall_cases").forEach(c -> cases.add(Arguments.of(c.get("name").asText(), c.get("object"),
                "accept".equals(c.get("expect").asText()) ? null : c.get("expect").asText())));
        return cases.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("recallCases")
    @DisplayName("should accept and refuse each recall as the shared fixture says")
    void shouldCheckEachRecall_asTheFixtureSays(String name, JsonNode object, String expected) {
        assertThat(PortalMyCarlosSendRecall.check(plain(object))).isEqualTo(expected);
    }

    static Stream<Arguments> bindingCases() {
        List<Arguments> cases = new ArrayList<>();
        FIXTURE.get("recall_binding_cases").forEach(c -> cases.add(Arguments.of(c.get("name").asText(), c.get("recall"),
                "accept".equals(c.get("expect").asText()) ? null : c.get("expect").asText())));
        return cases.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("bindingCases")
    @DisplayName("should bind each recall to the fixture's message as the shared fixture says")
    @SuppressWarnings("unchecked")
    void shouldBindEachRecall_asTheFixtureSays(String name, JsonNode recall, String expected) {
        assertThat(PortalMyCarlosSendRecall.checkBinding((Map<String, Object>) plain(recall), map("/end_to_end/outer")))
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("should refuse each bad field the fixture does not already cover")
    void shouldRefuse_forEachBadField() {
        Map<String, Object> recall = map("/recall_cases/0/object");
        assertThat(PortalMyCarlosSendRecall.check(recall)).isNull();
        Map<String, Object[]> faults = new LinkedHashMap<>();
        faults.put("bad_type", new Object[] {"typ", "mycarlos-send-ack"});
        faults.put("bad_id", new Object[] {"message_id", "5b0f6f0a-1c3d-1e8a-9a41-0d1e2f3a4b5c"});
        faults.put("bad_hash", new Object[] {"chain_head", "AB".repeat(32)});
        // A negative number has no canonical form (the ceiling refuses it first); text is canonical.
        faults.put("bad_number", new Object[] {"at", "1792451700"});
        for (var fault : faults.entrySet()) {
            Map<String, Object> changed = new LinkedHashMap<>(recall);
            changed.put((String) fault.getValue()[0], fault.getValue()[1]);
            assertThat(PortalMyCarlosSendRecall.check(changed)).as(fault.getKey()).isEqualTo(fault.getKey());
        }
        for (String field : List.of("clinic_id", "recipient_id", "device_key_id")) {
            Map<String, Object> changed = new LinkedHashMap<>(recall);
            changed.put(field, "has space");
            assertThat(PortalMyCarlosSendRecall.check(changed)).as(field).isEqualTo("bad_id");
        }
        Map<String, Object> noVersion = new LinkedHashMap<>(recall);
        noVersion.put("v", 2L);
        assertThat(PortalMyCarlosSendRecall.check(noVersion)).isEqualTo("unsupported_version");
        assertThat(PortalMyCarlosSendRecall.check(List.of())).isEqualTo("not_object");
    }

    @Test
    @DisplayName("should sign over the fixture's recall signing input")
    void shouldUseTheFixtureSigningInput_forTheRecall() {
        byte[] canonical = HEX.parseHex(FIXTURE.at("/recall/canonical/hex").asText());

        assertThat(PortalMyCarlosSendContract.SignedObject.RECALL.signingInput(canonical))
                .isEqualTo(HEX.parseHex(FIXTURE.at("/recall/signing_input/hex").asText()));
        assertThat(PortalMyCarlosSendJson.canonical(map("/recall_cases/0/object"))).isEqualTo(canonical);
    }

    private static byte[] raw(KeyPair pair) {
        byte[] spki = pair.getPublic().getEncoded();
        return Arrays.copyOfRange(spki, spki.length - 32, spki.length);
    }

    private static byte[] compact(byte[] payload, KeyPair pair, PortalMyCarlosSendContract.SignedObject domain)
            throws Exception {
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(pair.getPrivate());
        signer.update(domain.signingInput(payload));
        return (PortalMyCarlosSendJson.base64Url(payload) + "." + PortalMyCarlosSendJson.base64Url(signer.sign()))
                .getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("should verify a recall only from the message's device over the recall domain")
    void shouldVerifyOnlyTheDeviceSignature_overTheRecallDomain() throws Exception {
        KeyPair device = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        KeyPair other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] payload = HEX.parseHex(FIXTURE.at("/recall/canonical/hex").asText());

        PortalMyCarlosSendRecall.Verified verified = PortalMyCarlosSendRecall.verify(
                compact(payload, device, PortalMyCarlosSendContract.SignedObject.RECALL), raw(device));
        assertThat(verified.refused()).isNull();
        assertThat(verified.recall()).isEqualTo(map("/recall_cases/0/object"));
        assertThat(PortalMyCarlosSendRecall.verify(
                compact(payload, device, PortalMyCarlosSendContract.SignedObject.ENVELOPE), raw(device)).refused())
                .isEqualTo("bad_signature");
        assertThat(PortalMyCarlosSendRecall.verify(
                compact(payload, other, PortalMyCarlosSendContract.SignedObject.RECALL), raw(device)).refused())
                .isEqualTo("bad_signature");
        byte[] notJson = compact("not json".getBytes(StandardCharsets.US_ASCII), device,
                PortalMyCarlosSendContract.SignedObject.RECALL);
        assertThat(PortalMyCarlosSendRecall.verify(notJson, raw(device)).refused()).isEqualTo("not_json");
        Map<String, Object> state = map("/recall_cases/0/object");
        state.put("typ", "mycarlos-send-ack");
        assertThat(PortalMyCarlosSendRecall.verify(compact(PortalMyCarlosSendJson.canonical(state), device,
                PortalMyCarlosSendContract.SignedObject.RECALL), raw(device)).refused()).isEqualTo("bad_type");
        for (String broken : List.of("abc", "a.b.c", "a=.b", "a.bc")) {
            assertThat(PortalMyCarlosSendRecall.verify(broken.getBytes(StandardCharsets.US_ASCII), raw(device)).refused())
                    .as(broken).isEqualTo("not_base64url");
        }
    }

    @Test
    @DisplayName("should hold the fixture's recall ceiling")
    void shouldHoldTheFixtureCeiling_forTheRecall() {
        assertThat(PortalMyCarlosSendRecall.MAX_BYTES).isEqualTo(FIXTURE.at("/limits/recall_max_bytes").asInt());
    }
}
