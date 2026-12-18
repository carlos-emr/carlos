/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

/**
 * Runs the shared {@code mycarlos-send/1} fixture's case lists against CARLOS's own bytes and field
 * rules: the compact form, the text rules, the inbox key statement and the upload request.
 *
 * <p>Every case comes from the fixture (carlos-portal's reference writes it; the pin test beside
 * this one keeps the copy byte-identical). A case names an input and the one answer it must get, so
 * an answer that differs from the patient's app would fail here, not in a clinic.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendContractCasesUnitTest {
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final JsonNode FIXTURE = fixture();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendContractCasesUnitTest.class
                .getResourceAsStream("/mycarlos/send-contract-v1.json")) {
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
            node.fields().forEachRemaining(entry -> out.put(entry.getKey(), plain(entry.getValue())));
            return out;
        }
        if (node.isArray()) {
            List<Object> out = new ArrayList<>();
            node.forEach(item -> out.add(plain(item)));
            return out;
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber() && node.canConvertToLong()) {
            return node.longValue();
        }
        return node.numberValue();
    }

    private static String expected(JsonNode item) {
        String expect = item.get("expect").textValue();
        return "accept".equals(expect) ? null : expect;
    }

    private static Stream<Arguments> cases(String list) {
        List<Arguments> out = new ArrayList<>();
        FIXTURE.get(list).forEach(item -> out.add(Arguments.of(item.get("name").textValue(), item)));
        assertThat(out).as("the fixture's %s", list).isNotEmpty();
        return out.stream();
    }

    static Stream<Arguments> compactCases() {
        return cases("compact_cases");
    }

    static Stream<Arguments> textCases() {
        return cases("text_cases");
    }

    static Stream<Arguments> inboxKeyCases() {
        return cases("inbox_key_cases");
    }

    static Stream<Arguments> requestCases() {
        return cases("request_cases");
    }

    private static byte[] hex(JsonNode encoded) {
        return HexFormat.of().parseHex(encoded.get("hex").textValue());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("compactCases")
    @DisplayName("should answer each compact payload as the fixture says")
    void shouldAnswerCompactPayload_asFixtureSays(String name, JsonNode item) {
        var parsed = PortalMyCarlosSendJson.parseCompactPayload(item.get("payload_b64url").textValue());

        assertThat(parsed.refused()).as(name).isEqualTo(expected(item));
        assertThat(parsed.accepted()).isEqualTo(expected(item) == null);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("textCases")
    @DisplayName("should answer each text as the fixture says")
    void shouldAnswerText_asFixtureSays(String name, JsonNode item) {
        assertThat(PortalMyCarlosSendJson.checkText(item.get("text").textValue(), item.get("as_name").booleanValue()))
                .as(name)
                .isEqualTo(expected(item));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inboxKeyCases")
    @DisplayName("should answer each inbox key statement as the fixture says")
    void shouldAnswerInboxKeyStatement_asFixtureSays(String name, JsonNode item) {
        JsonNode kept = item.get("known");
        PortalMyCarlosSendContract.KnownInboxKeys known = null;
        if (kept != null && !kept.isNull()) {
            List<String> revoked = new ArrayList<>();
            kept.get("revoked_kids").forEach(kid -> revoked.add(kid.textValue()));
            known = new PortalMyCarlosSendContract.KnownInboxKeys(
                    kept.get("serial").longValue(), kept.get("kid").textValue(), revoked);
        }

        assertThat(PortalMyCarlosSendContract.checkInboxKey(
                        plain(item.get("object")), item.get("now").longValue(), CLINIC, known))
                .as(name)
                .isEqualTo(expected(item));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("requestCases")
    @DisplayName("should answer each upload request as the fixture says")
    void shouldAnswerUploadRequest_asFixtureSays(String name, JsonNode item) {
        assertThat(PortalMyCarlosSendContract.checkRequest(
                        plain(item.get("object")),
                        item.get("now").longValue(),
                        CLINIC,
                        RECIPIENT,
                        PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES))
                .as(name)
                .isEqualTo(expected(item));
    }

    @Test
    @DisplayName("should write the inbox key statement and the request as the fixture's canonical bytes")
    void shouldWriteCanonicalBytes_forStatementAndRequest() {
        Object statement = plain(FIXTURE.get("inbox_key_cases").get(0).get("object"));
        Object request = plain(FIXTURE.at("/request/object"));

        byte[] statementBytes = PortalMyCarlosSendJson.canonical(statement);
        byte[] requestBytes = PortalMyCarlosSendJson.canonical(request);

        assertThat(statementBytes).isEqualTo(hex(FIXTURE.at("/inbox_key/canonical")));
        assertThat(requestBytes).isEqualTo(hex(FIXTURE.at("/request/canonical")));
        // The signature covers frame(domain, payload): each object under its own domain.
        assertThat(PortalMyCarlosSendContract.SignedObject.INBOX_KEY.signingInput(statementBytes))
                .isEqualTo(hex(FIXTURE.at("/inbox_key/signing_input")));
        assertThat(PortalMyCarlosSendContract.SignedObject.REQUEST.signingInput(requestBytes))
                .isEqualTo(hex(FIXTURE.at("/request/signing_input")));
        // Control: the other object's domain gives other bytes, so one signature is not the other's.
        assertThat(PortalMyCarlosSendContract.SignedObject.REQUEST.signingInput(statementBytes))
                .isNotEqualTo(hex(FIXTURE.at("/inbox_key/signing_input")));
        // A parsed payload reads back as the same values.
        assertThat(PortalMyCarlosSendJson.parseCanonical(requestBytes).value()).isEqualTo(request);
    }

    @Test
    @DisplayName("should hold every signing domain the fixture names, and no other")
    void shouldHoldSigningDomains_asFixtureNames() {
        Map<String, PortalMyCarlosSendContract.SignedObject> byName = Map.of(
                "inbox_key", PortalMyCarlosSendContract.SignedObject.INBOX_KEY,
                "request", PortalMyCarlosSendContract.SignedObject.REQUEST,
                "envelope", PortalMyCarlosSendContract.SignedObject.ENVELOPE,
                "ack", PortalMyCarlosSendContract.SignedObject.ACK,
                "recall", PortalMyCarlosSendContract.SignedObject.RECALL);
        List<String> named = new ArrayList<>();
        FIXTURE.get("signing_domains").fieldNames().forEachRemaining(named::add);
        assertThat(named).containsExactlyInAnyOrderElementsOf(byName.keySet());
        assertThat(PortalMyCarlosSendContract.SignedObject.values()).hasSize(byName.size());

        byte[] payload = {1, 2, 3};
        byName.forEach((name, object) -> assertThat(object.signingInput(payload))
                .as(name)
                .isEqualTo(PortalMyCarlosSendJson.frame(hex(FIXTURE.get("signing_domains").get(name)), payload)));
        // The acknowledgement the clinic signs, byte for byte.
        assertThat(PortalMyCarlosSendContract.SignedObject.ACK.signingInput(hex(FIXTURE.at("/acks/collected/canonical"))))
                .isEqualTo(hex(FIXTURE.at("/acks/collected/signing_input")));
    }

    @Test
    @DisplayName("should name the inbox key and bind a request copy as the fixture does")
    void shouldDeriveKidAndSealAad_asFixtureSays() {
        byte[] publicKey = new byte[32];
        for (int i = 0; i < publicKey.length; i++) {
            publicKey[i] = (byte) i;
        }
        JsonNode request = FIXTURE.at("/request/object");

        assertThat(PortalMyCarlosSendContract.inboxKeyKid(publicKey)).isEqualTo(FIXTURE.at("/inbox_key/kid").textValue());
        assertThat(new String(PortalMyCarlosSendContract.REQUEST_SEAL_INFO, StandardCharsets.US_ASCII))
                .isEqualTo(FIXTURE.at("/request/seal/info").textValue());
        assertThat(PortalMyCarlosSendContract.requestSealAad(
                        request.get("request_ref").textValue(),
                        request.get("recipient_id").textValue(),
                        "FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekeyid0"))
                .isEqualTo(hex(FIXTURE.at("/request/seal/aad")));
        // Control: another device's id gives another AAD, so a copy cannot be moved between devices.
        assertThat(PortalMyCarlosSendContract.requestSealAad(
                        request.get("request_ref").textValue(), request.get("recipient_id").textValue(), "other"))
                .isNotEqualTo(hex(FIXTURE.at("/request/seal/aad")));
    }

    @Test
    @DisplayName("should hold the limits the fixture names")
    void shouldHoldLimits_asFixtureSays() {
        JsonNode limits = FIXTURE.get("limits");

        assertThat((long) PortalMyCarlosSendContract.INBOX_KEY_STATEMENT_MAX_BYTES)
                .isEqualTo(limits.get("inbox_key_statement_max_bytes").longValue());
        assertThat(PortalMyCarlosSendContract.INBOX_KEY_VALIDITY_MAX_SECONDS)
                .isEqualTo(limits.get("inbox_key_validity_max_days").longValue() * 86_400);
        assertThat((long) PortalMyCarlosSendContract.REQUEST_MAX_BYTES)
                .isEqualTo(limits.get("request_max_bytes").longValue());
        assertThat(PortalMyCarlosSendContract.REQUEST_LIFETIME_MAX_SECONDS)
                .isEqualTo(limits.get("request_lifetime_max_seconds").longValue());
        assertThat(PortalMyCarlosSendContract.REQUEST_LIFETIME_DEFAULT_SECONDS)
                .isEqualTo(limits.get("request_lifetime_default_seconds").longValue());
        assertThat((long) PortalMyCarlosSendContract.REQUEST_WORDS_MAX_BYTES)
                .isEqualTo(limits.get("request_words_max_bytes").longValue());
        assertThat((long) PortalMyCarlosSendContract.REQUEST_PROVIDER_MAX_CHARS)
                .isEqualTo(limits.get("request_provider_max_chars").longValue());
        assertThat((long) PortalMyCarlosSendContract.REQUEST_MAX_FILES_DEFAULT)
                .isEqualTo(limits.get("request_max_files_default").longValue());
        assertThat((long) PortalMyCarlosSendContract.ATTACHMENTS_MAX)
                .isEqualTo(limits.get("attachments_max").longValue());
        assertThat((long) PortalMyCarlosSendAck.MAX_BYTES).isEqualTo(limits.get("ack_max_bytes").longValue());
        assertThat((long) PortalMyCarlosSendContract.REF_CHARS).isEqualTo(limits.get("ref_chars").longValue());
        assertThat((long) PortalMyCarlosSendContract.ID_CHARS_MAX).isEqualTo(limits.get("id_chars_max").longValue());
        // The patterns every send class checks ids and references with are built from those two numbers.
        int ref = PortalMyCarlosSendContract.REF_CHARS;
        int id = PortalMyCarlosSendContract.ID_CHARS_MAX;
        assertThat("a".repeat(ref)).matches(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
        assertThat("a".repeat(ref - 1)).doesNotMatch(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
        assertThat("a".repeat(ref + 1)).doesNotMatch(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
        assertThat("a".repeat(id)).matches(PortalMyCarlosSendContract.ID_TEXT_REGEX);
        assertThat("a".repeat(id + 1)).doesNotMatch(PortalMyCarlosSendContract.ID_TEXT_REGEX);
        assertThat(PortalMyCarlosSendContract.CREATED_SKEW_SECONDS)
                .isEqualTo(limits.get("created_skew_seconds").longValue());
        assertThat((long) PortalMyCarlosSendJson.MAX_DEPTH).isEqualTo(limits.get("json_depth_max").longValue());
        assertThat(PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES)
                .isEqualTo(FIXTURE.at("/phases/phase1/message_max_bytes").longValue());
    }

    @Test
    @DisplayName("should escape only what RFC 8785 escapes and sort keys by UTF-16 code unit")
    void shouldWriteRfc8785_forEscapesAndKeyOrder() {
        Map<String, Object> value = new LinkedHashMap<>();
        // U+10000 is D800 DC00 in UTF-16, so it sorts before U+E000, where code point order differs.
        value.put("\uE000", 2L);
        value.put("\uD800\uDC00", 1L);
        value.put("a", "<>&' \u007f \u00e9 \" \\ \n \u0001");

        assertThat(new String(PortalMyCarlosSendJson.canonical(value), StandardCharsets.UTF_8))
                .isEqualTo("{\"a\":\"<>&' \u007f \u00e9 \\\" \\\\ \\n \\u0001\",\"\uD800\uDC00\":1,\"\uE000\":2}");
    }

    @Test
    @DisplayName("should refuse to write a value the contract cannot carry")
    void shouldRefuseCanonicalForm_forValuesOutsideTheContract() {
        for (Object refused : new Object[] {
            1.5, -1L, PortalMyCarlosSendJson.MAX_SAFE_INTEGER + 1, "\uD800", Map.of(1, "a")
        }) {
            assertThatThrownBy(() -> PortalMyCarlosSendJson.canonical(refused))
                    .as(String.valueOf(refused.getClass()))
                    .isInstanceOf(PortalMyCarlosSendJson.NotCanonicalValueException.class);
        }
        // Control: the largest safe integer is written.
        assertThat(PortalMyCarlosSendJson.canonical(PortalMyCarlosSendJson.MAX_SAFE_INTEGER))
                .isEqualTo("9007199254740991".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("should refuse an identifier that ends with a line feed")
    void shouldRefuseIdentifier_withTrailingLineFeed() {
        @SuppressWarnings("unchecked")
        Map<String, Object> request = (Map<String, Object>) plain(FIXTURE.at("/request/object"));
        long now = FIXTURE.get("request_cases").get(0).get("now").longValue();
        // Control: unchanged, it is accepted.
        assertThat(PortalMyCarlosSendContract.checkRequest(
                        request, now, CLINIC, RECIPIENT, PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES))
                .isNull();

        request.put("kid", request.get("kid") + "\n");

        assertThat(PortalMyCarlosSendContract.checkRequest(
                        request, now, CLINIC, RECIPIENT, PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES))
                .isEqualTo("bad_id");
    }
}
