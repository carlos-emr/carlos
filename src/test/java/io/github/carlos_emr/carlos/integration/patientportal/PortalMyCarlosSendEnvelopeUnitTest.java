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

/** The envelope of a patient's sent message, as CARLOS checks it after opening (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendEnvelopeUnitTest {
    private static final JsonNode FIXTURE = fixture();
    private static final HexFormat HEX = HexFormat.of();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendEnvelopeUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IllegalStateException("shared send fixture is not installed");
            }
            return new ObjectMapper().readTree(input);
        } catch (IOException unreadable) {
            throw new IllegalStateException("shared send fixture is unreadable", unreadable);
        }
    }

    /** A fixture value as the plain Java values the contract code works on (a non-integral number stays text). */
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
    private static Map<String, Object> envelope() {
        return (Map<String, Object>) plain(FIXTURE.at("/end_to_end/envelope"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> outer() {
        return (Map<String, Object>) plain(FIXTURE.at("/end_to_end/outer"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> attachment(Map<String, Object> object, int index) {
        return (Map<String, Object>) ((List<Object>) object.get("attachments")).get(index);
    }

    static Stream<Arguments> envelopeCases() {
        List<Arguments> cases = new ArrayList<>();
        FIXTURE.get("envelope_cases").forEach(c -> cases.add(Arguments.of(c.get("name").asText(), c.get("object"),
                c.get("phase").asText(), c.get("anytime").asBoolean(),
                "accept".equals(c.get("expect").asText()) ? null : c.get("expect").asText())));
        return cases.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("envelopeCases")
    @DisplayName("should accept and refuse each envelope as the shared fixture says")
    void shouldCheckEachEnvelope_asTheFixtureSays(String name, JsonNode object, String phase, boolean anytime,
            String expected) {
        PortalMyCarlosSendEnvelope.Phase working = switch (phase) {
            case "phase1" -> PortalMyCarlosSendEnvelope.PHASE1;
            case "phase2_video" -> PortalMyCarlosSendEnvelope.PHASE2_VIDEO;
            default -> throw new IllegalArgumentException(phase);
        };

        assertThat(PortalMyCarlosSendEnvelope.check(plain(object), working, anytime)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should hold the fixture's limits for both phases")
    void shouldHoldTheFixtureLimits_forBothPhases() {
        for (var entry : Map.of("phase1", PortalMyCarlosSendEnvelope.PHASE1, "phase2_video",
                PortalMyCarlosSendEnvelope.PHASE2_VIDEO).entrySet()) {
            JsonNode phase = FIXTURE.at("/phases/" + entry.getKey());
            List<String> types = new ArrayList<>();
            phase.get("media_types").forEach(t -> types.add(t.asText()));

            assertThat(entry.getValue().attachmentMaxBytes()).isEqualTo(phase.get("attachment_max_bytes").asLong());
            assertThat(entry.getValue().messageMaxBytes()).isEqualTo(phase.get("message_max_bytes").asLong());
            assertThat(entry.getValue().mediaTypes()).containsExactlyInAnyOrderElementsOf(types);
        }
        JsonNode limits = FIXTURE.get("limits");
        assertThat(PortalMyCarlosSendEnvelope.BODY_MAX_BYTES).isEqualTo(limits.get("body_max_bytes").asInt());
        assertThat(PortalMyCarlosSendEnvelope.NAME_MAX_CHARS).isEqualTo(limits.get("name_max_chars").asInt());
        assertThat(PortalMyCarlosSendEnvelope.LIFETIME_MAX_SECONDS).isEqualTo(limits.get("lifetime_max_seconds").asLong());
        assertThat(PortalMyCarlosSendEnvelope.CHUNK_PLAIN_MAX).isEqualTo(limits.get("chunk_plain_max").asLong());
        assertThat(PortalMyCarlosSendEnvelope.MANIFEST_MAX_BYTES).isEqualTo(limits.get("manifest_max_bytes").asInt());
        assertThat(PortalMyCarlosSendEnvelope.AEAD_TAG).isEqualTo(limits.get("aead_tag").asInt());
    }

    @Test
    @DisplayName("should pair the fixture's outer record with its envelope")
    void shouldPair_theFixtureOuterAndEnvelope() {
        assertThat(PortalMyCarlosSendEnvelope.checkPair(outer(), envelope())).isNull();
    }

    @Test
    @DisplayName("should refuse each of the fixture's pair cases")
    void shouldRefuse_forEachPairCase() {
        Map<String, Object> otherMessage = envelope();
        otherMessage.put("message_id", FIXTURE.at("/identifiers/other_message_id").asText());
        Map<String, Object> refOnlySigned = outer();
        refOnlySigned.put("request_ref", FIXTURE.at("/identifiers/other_request_ref").asText());
        Map<String, Object> otherHead = outer();
        attachment(otherHead, 1).put("chain_head", "0".repeat(64));
        Map<String, Object> otherCount = outer();
        otherCount.put("attachment_count", 3L);
        Map<String, Object> plainSize = outer();
        attachment(plainSize, 0).put("size", attachment(envelope(), 0).get("size"));

        assertThat(PortalMyCarlosSendEnvelope.checkPair(outer(), otherMessage)).isEqualTo("pair_message");
        assertThat(PortalMyCarlosSendEnvelope.checkPair(refOnlySigned, envelope())).isEqualTo("pair_request_ref");
        assertThat(PortalMyCarlosSendEnvelope.checkPair(otherHead, envelope())).isEqualTo("pair_attachment");
        assertThat(PortalMyCarlosSendEnvelope.checkPair(otherCount, envelope())).isEqualTo("pair_attachment_count");
        assertThat(PortalMyCarlosSendEnvelope.checkPair(plainSize, envelope())).isEqualTo("pair_attachment");
        List<String> names = new ArrayList<>();
        FIXTURE.get("pair_cases").forEach(c -> names.add(c.get("expect").asText()));
        assertThat(names).containsExactly("accept", "pair_message", "pair_request_ref", "pair_attachment",
                "pair_attachment_count", "pair_attachment");
    }

    @Test
    @DisplayName("should refuse any id, time or ref that differs between the outer record and the envelope")
    void shouldRefuse_whenAnyPairedFieldDiffers() {
        for (String field : List.of("clinic_id", "recipient_id", "device_key_id", "created_at", "expires_at")) {
            Map<String, Object> changed = outer();
            changed.put(field, changed.get(field) instanceof Long n ? n + 1 : changed.get(field) + "x");

            assertThat(PortalMyCarlosSendEnvelope.checkPair(changed, envelope())).as(field).isEqualTo("pair_" + field);
        }
    }

    @Test
    @DisplayName("should seal each attachment as its size plus one tag per chunk")
    void shouldComputeTheSealedSize_fromTheFixture() {
        for (int i = 0; i < 2; i++) {
            assertThat(PortalMyCarlosSendEnvelope.sealedSize((Long) attachment(envelope(), i).get("size")))
                    .isEqualTo(attachment(outer(), i).get("size"));
        }
    }

    @Test
    @DisplayName("should sign over the fixture's envelope signing input")
    void shouldUseTheFixtureSigningInput_forTheEnvelope() {
        byte[] canonical = HEX.parseHex(FIXTURE.at("/envelope/canonical/hex").asText());

        assertThat(PortalMyCarlosSendContract.SignedObject.ENVELOPE.signingInput(canonical))
                .isEqualTo(HEX.parseHex(FIXTURE.at("/envelope/signing_input/hex").asText()));
        assertThat(PortalMyCarlosSendJson.canonical(envelope())).isEqualTo(canonical);
    }

    private static KeyPair device() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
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
    @DisplayName("should verify an envelope the accepted device signed, and nothing else")
    void shouldVerifyOnlyTheDeviceSignature_overTheEnvelopeDomain() throws Exception {
        KeyPair device = device();
        byte[] payload = PortalMyCarlosSendJson.canonical(envelope());
        byte[] good = compact(payload, device, PortalMyCarlosSendContract.SignedObject.ENVELOPE);
        byte[] otherDomain = compact(payload, device, PortalMyCarlosSendContract.SignedObject.RECALL);
        byte[] otherDevice = compact(payload, device(), PortalMyCarlosSendContract.SignedObject.ENVELOPE);

        PortalMyCarlosSendEnvelope.Verified verified =
                PortalMyCarlosSendEnvelope.verify(good, raw(device), PortalMyCarlosSendEnvelope.PHASE1, false);
        assertThat(verified.refused()).isNull();
        assertThat(verified.envelope()).isEqualTo(envelope());
        assertThat(PortalMyCarlosSendEnvelope.verify(otherDomain, raw(device), PortalMyCarlosSendEnvelope.PHASE1, false)
                .refused()).isEqualTo("bad_signature");
        assertThat(PortalMyCarlosSendEnvelope.verify(otherDevice, raw(device), PortalMyCarlosSendEnvelope.PHASE1, false)
                .refused()).isEqualTo("bad_signature");
    }

    @Test
    @DisplayName("should check the signature before the JSON and the JSON before the fields")
    void shouldFollowTheContractCheckOrder_forASignedEnvelope() throws Exception {
        KeyPair device = device();
        String unsorted = new String(PortalMyCarlosSendJson.canonical(envelope()), StandardCharsets.UTF_8)
                .replaceFirst("^\\{\"attachments\"", "{\"v\":1,\"attachments\"").replaceFirst(",\"v\":1}$", "}");
        byte[] notCanonical = compact(unsorted.getBytes(StandardCharsets.UTF_8), device,
                PortalMyCarlosSendContract.SignedObject.ENVELOPE);
        Map<String, Object> noRequest = envelope();
        noRequest.put("request_ref", null);
        byte[] fieldFault = compact(PortalMyCarlosSendJson.canonical(noRequest), device,
                PortalMyCarlosSendContract.SignedObject.ENVELOPE);
        byte[] notJsonButSigned = compact("not json".getBytes(StandardCharsets.US_ASCII), device,
                PortalMyCarlosSendContract.SignedObject.ENVELOPE);
        byte[] notJsonUnsigned = compact("not json".getBytes(StandardCharsets.US_ASCII), device(),
                PortalMyCarlosSendContract.SignedObject.ENVELOPE);
        byte[] raw = raw(device);

        assertThat(PortalMyCarlosSendEnvelope.verify(notCanonical, raw, PortalMyCarlosSendEnvelope.PHASE1, false)
                .refused()).isEqualTo("not_canonical");
        assertThat(PortalMyCarlosSendEnvelope.verify(fieldFault, raw, PortalMyCarlosSendEnvelope.PHASE1, false).refused())
                .isEqualTo("request_required");
        assertThat(PortalMyCarlosSendEnvelope.verify(fieldFault, raw, PortalMyCarlosSendEnvelope.PHASE1, true).refused())
                .isNull();
        assertThat(PortalMyCarlosSendEnvelope.verify(notJsonButSigned, raw, PortalMyCarlosSendEnvelope.PHASE1, false)
                .refused()).isEqualTo("not_json");
        assertThat(PortalMyCarlosSendEnvelope.verify(notJsonUnsigned, raw, PortalMyCarlosSendEnvelope.PHASE1, false)
                .refused()).isEqualTo("bad_signature");
        // Two empty halves are canonical base64url: "." reaches the signature and fails there.
        assertThat(PortalMyCarlosSendEnvelope.verify(".".getBytes(StandardCharsets.US_ASCII), raw,
                PortalMyCarlosSendEnvelope.PHASE1, false).refused()).isEqualTo("bad_signature");
        for (String broken : List.of("abc", "a.b.c", "a=.b", "a.bc", "eyJ2IjoxfQ.AAAA+")) {
            assertThat(PortalMyCarlosSendEnvelope.verify(broken.getBytes(StandardCharsets.US_ASCII), raw,
                    PortalMyCarlosSendEnvelope.PHASE1, false).refused()).as(broken).isEqualTo("not_base64url");
        }
    }
}
