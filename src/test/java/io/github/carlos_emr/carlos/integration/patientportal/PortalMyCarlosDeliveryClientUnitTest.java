/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

@Tag("unit")
class PortalMyCarlosDeliveryClientUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @TestFactory
    List<DynamicTest> shouldHonorFrozenEventSchema_whenReadingAllSharedVectors() throws Exception {
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode vector : fixture().get("events")) {
            byte[] exact = HexFormat.of().parseHex(vector.at("/json/hex").textValue());
            tests.add(DynamicTest.dynamicTest(vector.get("name").textValue(), () -> {
                assertEquals(vector.at("/json/sha256").textValue(), PortalMyCarlosDeviceApprovalCrypto.sha256(exact));
                if ("accept".equals(vector.get("expect").textValue())) {
                    var result = PortalMyCarlosDeliveryClient.event(exact);
                    assertEquals(vector.get("name").textValue(), result.kind());
                    String page = "{\"events\":[" + new String(exact, StandardCharsets.UTF_8)
                            + "],\"last_sequence\":\"" + result.sequence() + "\",\"next_cursor\":null}";
                    var parsed = PortalMyCarlosDeliveryClient.page(page.getBytes(StandardCharsets.UTF_8), result.sequence() - 1);
                    assertEquals(result.sequence(), parsed.lastSequence());
                    assertArrayEquals(page.getBytes(StandardCharsets.UTF_8), parsed.exactBytes().copy());
                    assertEquals(result, parsed.events().getFirst());
                } else {
                    assertThrows(IllegalArgumentException.class, () -> PortalMyCarlosDeliveryClient.event(exact));
                }
            }));
        }
        assertEquals(17, tests.size());
        return tests;
    }

    @TestFactory
    List<DynamicTest> shouldHonorCanonicalDecimal_whenReadingSharedCursors() throws Exception {
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode vector : fixture().get("cursors")) {
            String value = vector.get("text").textValue();
            tests.add(DynamicTest.dynamicTest("cursor " + value, () -> {
                if ("accept".equals(vector.get("expect").textValue())) {
                    assertEquals(Long.parseLong(value), PortalMyCarlosDeliveryClient.cursor(value));
                } else assertThrows(IllegalArgumentException.class, () -> PortalMyCarlosDeliveryClient.cursor(value));
            }));
        }
        return tests;
    }

    @Test
    void shouldRejectMismatchedCheckpointOrMalformedEnvelope_whenParsingPage() throws Exception {
        var vector = fixture().at("/events/0");
        String event = new String(HexFormat.of().parseHex(vector.at("/json/hex").textValue()), StandardCharsets.UTF_8);
        for (String page : List.of(
                "{\"events\":[" + event + "],\"last_sequence\":\"2\",\"next_cursor\":null}",
                "{\"events\":[" + event + "],\"last_sequence\":\"1\",\"next_cursor\":\"2\"}",
                "{\"events\":[],\"last_sequence\":\"0\",\"next_cursor\":\"0\"}",
                "{\"events\":[],\"last_sequence\":\"0\",\"next_cursor\":null,\"extra\":0}",
                "{\"events\":[],\"last_sequence\":\"0\",\"last_sequence\":\"0\",\"next_cursor\":null}")) {
            assertThrows(IllegalArgumentException.class, () -> PortalMyCarlosDeliveryClient.page(
                    page.getBytes(StandardCharsets.UTF_8), 0));
        }
        var empty = PortalMyCarlosDeliveryClient.page(
                "{\"events\":[],\"last_sequence\":\"7\",\"next_cursor\":null}".getBytes(StandardCharsets.UTF_8), 7);
        assertEquals(7, empty.lastSequence());
        assertNull(empty.nextCursor());
    }

    @Test
    void shouldCountOriginalEventWhitespace_whenCheckingExactEventCap() throws Exception {
        String event = new String(HexFormat.of().parseHex(fixture().at("/events/0/json/hex").textValue()), StandardCharsets.UTF_8);
        String padded = "{" + " ".repeat(16384 - event.length()) + event.substring(1);
        String page = "{\"events\":[" + padded + "],\"last_sequence\":\"1\",\"next_cursor\":null}";
        assertEquals(16384, padded.length());
        assertEquals(1, PortalMyCarlosDeliveryClient.page(page.getBytes(StandardCharsets.UTF_8), 0).events().size());
        String tooLarge = page.replace("{ ", "{  ");
        assertThrows(IllegalArgumentException.class,
                () -> PortalMyCarlosDeliveryClient.page(tooLarge.getBytes(StandardCharsets.UTF_8), 0));
    }

    @Test
    void shouldRejectWrongUploadIdentityAndUnknownStates_whenReadingRealFacadeReply() throws Exception {
        String id = "6f1c2a7e-0b9d-4e53-8a41-2d7c9b0e5f13";
        String kid = "Ebz2sH2jVoqcdFhl1BmIOBRm1xuT-zW5bvFBcCeERPY";
        String valid = "{\"delivery_id\":\"" + id + "\",\"device_key_id\":\"" + kid + "\",\"status\":\"waiting\"}";
        for (String malformed : List.of(valid.replace(id, "00000000-0000-4000-8000-000000000000"),
                valid.replace(kid, "A".repeat(43)), valid.replace("waiting", "sent"), valid.replace("waiting", "picked_up"))) {
            var transport = new Exchange(201, malformed);
            assertThrows(IllegalArgumentException.class, () -> client(transport).upload(123, id, kid, new byte[] {0, -1}));
        }
        assertEquals("waiting", client(new Exchange(201, valid)).upload(123, id, kid, new byte[] {0, -1}));
        // This string is transport information only; the client has no staff pickup-state mutator.
        assertEquals("picked_up", client(new Exchange(200, valid.replace("waiting", "picked_up")))
                .upload(123, id, kid, new byte[] {0, -1}));
    }

    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";

    private static String bindingEvent(String kind, String kid, String delivery, String payload) {
        return "{\"sequence\":\"3\",\"kind\":\"" + kind + "\",\"occurred_at\":1792454400,\"recipient_id\":\"" + RECIPIENT
                + "\",\"device_key_id\":" + kid + ",\"delivery_id\":" + delivery + ",\"payload\":" + payload + "}";
    }

    @Test
    void shouldReadThePatientsStopAndResume_whenTheyNameOnlyTheBinding() {
        for (String kind : List.of("sending_stopped", "sending_resumed")) {
            for (String by : List.of("patient", "device")) {
                String exact = bindingEvent(kind, "null", "null", "{\"by\":\"" + by + "\"}");
                var event = PortalMyCarlosDeliveryClient.event(exact.getBytes(StandardCharsets.UTF_8));
                assertEquals(kind, event.kind());
                assertEquals(by, event.by());
                assertEquals(RECIPIENT, event.recipientId());
                assertNull(event.deviceKid());
                assertNull(event.deliveryId());
                String page = "{\"events\":[" + exact + "],\"last_sequence\":\"3\",\"next_cursor\":null}";
                assertEquals(event, PortalMyCarlosDeliveryClient.page(page.getBytes(StandardCharsets.UTF_8), 2).events().getFirst());
            }
        }
    }

    @Test
    void shouldRefuseAStopOrResume_whenItsTimeIsPastWhatAStatusReadCanShow() {
        assertEquals(java.time.Instant.parse("9999-12-31T23:59:59Z").getEpochSecond(),
                PortalMyCarlosDeliveryClient.LATEST_OCCURRED_AT);
        for (String kind : List.of("sending_stopped", "sending_resumed")) {
            String base = bindingEvent(kind, "null", "null", "{\"by\":\"patient\"}");
            // The last second of year 9999 is read, and still shows as a date in the zone furthest ahead.
            String latest = base.replace("1792454400", Long.toString(PortalMyCarlosDeliveryClient.LATEST_OCCURRED_AT));
            var event = PortalMyCarlosDeliveryClient.event(latest.getBytes(StandardCharsets.UTF_8));
            assertEquals("+10000-01-01", java.time.Instant.ofEpochSecond(event.occurredAt())
                    .atZone(java.time.ZoneOffset.MAX).toLocalDate().toString());
            // One second later, and a time Instant cannot hold at all, are refused like a negative time.
            for (long past : List.of(PortalMyCarlosDeliveryClient.LATEST_OCCURRED_AT + 1, Long.MAX_VALUE)) {
                String malformed = base.replace("1792454400", Long.toString(past));
                assertThrows(IllegalArgumentException.class,
                        () -> PortalMyCarlosDeliveryClient.event(malformed.getBytes(StandardCharsets.UTF_8)), malformed);
                String page = "{\"events\":[" + malformed + "],\"last_sequence\":\"3\",\"next_cursor\":null}";
                assertThrows(IllegalArgumentException.class,
                        () -> PortalMyCarlosDeliveryClient.page(page.getBytes(StandardCharsets.UTF_8), 2), malformed);
            }
        }
    }

    @Test
    void shouldRefuseAStopOrResume_whenItNamesADeviceADeliveryOrAnyOtherPayload() {
        String kid = "\"Ebz2sH2jVoqcdFhl1BmIOBRm1xuT-zW5bvFBcCeERPY\"";
        String delivery = "\"6f1c2a7e-0b9d-4e53-8a41-2d7c9b0e5f13\"";
        for (String kind : List.of("sending_stopped", "sending_resumed")) {
            for (String malformed : List.of(
                    bindingEvent(kind, kid, "null", "{\"by\":\"patient\"}"),
                    bindingEvent(kind, "null", delivery, "{\"by\":\"patient\"}"),
                    bindingEvent(kind, "null", "null", "{}"),
                    bindingEvent(kind, "null", "null", "{\"by\":\"staff\"}"),
                    bindingEvent(kind, "null", "null", "{\"by\":\"Patient\"}"),
                    bindingEvent(kind, "null", "null", "{\"by\":null}"),
                    bindingEvent(kind, "null", "null", "{\"by\":\"patient\",\"reason\":\"x\"}"),
                    bindingEvent(kind, "null", "null", "null"),
                    bindingEvent(kind, "null", "null", "{\"by\":\"patient\"}").replace("\"device_key_id\":null,", ""))) {
                assertThrows(IllegalArgumentException.class,
                        () -> PortalMyCarlosDeliveryClient.event(malformed.getBytes(StandardCharsets.UTF_8)), malformed);
            }
        }
        // A device event still needs its device: only the two binding kinds may leave it null.
        for (String kind : List.of("device_removed", "anchor")) {
            String noDevice = bindingEvent(kind, "null", "null", "{}");
            assertThrows(IllegalArgumentException.class,
                    () -> PortalMyCarlosDeliveryClient.event(noDevice.getBytes(StandardCharsets.UTF_8)), kind);
        }
        assertThrows(IllegalArgumentException.class, () -> PortalMyCarlosDeliveryClient.event(
                bindingEvent("sending_paused", "null", "null", "{\"by\":\"patient\"}").getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void shouldAskForTheBindingKinds_andReadOnceWithoutThemOnlyWhenAnOlderPortalRefusesTheQuery() {
        String empty = "{\"events\":[],\"last_sequence\":\"7\",\"next_cursor\":null}";
        String base = "/internal/carlos/mycarlos/delivery-events?after=7&limit=25";
        var current = new Exchange(200, empty);
        assertEquals(7, client(current).events(7).lastSequence());
        assertEquals(List.of(base + "&kinds=v2"), current.uris());

        var older = new Exchange(new PatientPortalHttpResponse(400, "{\"code\":\"invalid_cursor\"}"),
                new PatientPortalHttpResponse(200, empty));
        assertEquals(7, client(older).events(7).lastSequence());
        assertEquals(List.of(base + "&kinds=v2", base), older.uris());

        // Any other refusal is the caller's error, and nothing is asked again.
        for (var refusal : List.of(new PatientPortalHttpResponse(400, "{\"code\":\"cursor_too_old\"}"),
                new PatientPortalHttpResponse(400, "{}"), new PatientPortalHttpResponse(409, "{\"code\":\"invalid_cursor\"}"),
                new PatientPortalHttpResponse(500, "{\"code\":\"invalid_cursor\"}"))) {
            var other = new Exchange(refusal, new PatientPortalHttpResponse(200, empty));
            assertThrows(PatientPortalException.class, () -> client(other).events(7));
            assertEquals(List.of(base + "&kinds=v2"), other.uris());
        }
        // The read without the query is not retried again.
        var twice = new Exchange(new PatientPortalHttpResponse(400, "{\"code\":\"invalid_cursor\"}"),
                new PatientPortalHttpResponse(400, "{\"code\":\"invalid_cursor\"}"));
        assertThrows(PatientPortalException.class, () -> client(twice).events(7));
        assertEquals(List.of(base + "&kinds=v2", base), twice.uris());
    }

    @Test
    void shouldBindPagingAndCommitAckBody_whenUsingProductionTransport() throws Exception {
        Exchange events = new Exchange(200, "{\"events\":[],\"last_sequence\":\"7\",\"next_cursor\":null}");
        assertEquals(7, client(events).events(7).lastSequence());
        assertEquals("/internal/carlos/mycarlos/delivery-events?after=7&limit=25&kinds=v2", events.sent.getFirst().getRequestUri());
        Exchange ack = new Exchange(200, "{\"acked_through\":\"7\"}");
        assertEquals(7, client(ack).acknowledge(7));
        assertEquals("/internal/carlos/mycarlos/delivery-events/ack", ack.sent.getFirst().getRequestUri());
        assertArrayEquals("{\"through\":\"7\"}".getBytes(StandardCharsets.UTF_8),
                ack.sent.getFirst().getEntity().getContent().readAllBytes());
    }

    @Test
    void shouldRefuseAckMismatchAndWrongTypes_whenServerClaimsAnotherCheckpoint() {
        for (String response : List.of("{\"acked_through\":\"07\"}", "{\"acked_through\":7}",
                "{\"acked_through\":\"8\"}", "{\"acked_through\":\"6\"}",
                "{\"acked_through\":\"7\",\"extra\":0}")) {
            assertThrows(IllegalArgumentException.class, () -> client(new Exchange(200, response)).acknowledge(7));
        }
    }

    /** Answers each request with the next response; the last one repeats. */
    private static final class Exchange implements PatientPortalHttpExchange {
        final List<ClassicHttpRequest> sent = new ArrayList<>();
        final List<PatientPortalHttpResponse> responses;
        Exchange(int status, String body) { this(new PatientPortalHttpResponse(status, body)); }
        Exchange(PatientPortalHttpResponse... responses) { this.responses = List.of(responses); }
        public PatientPortalHttpResponse send(ClassicHttpRequest request) { sent.add(request);
            return responses.get(Math.min(sent.size(), responses.size()) - 1); }
        List<String> uris() { return sent.stream().map(ClassicHttpRequest::getRequestUri).toList(); }
    }
    private static PortalMyCarlosDeliveryClient client(Exchange exchange) {
        var settings = PatientPortalSettings.fromProperties(Map.of(
                PatientPortalSettings.BASE_URL_KEY, "https://portal.example.test",
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a",
                PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY,
                PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff-key",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        var service = new PatientPortalService(settings, exchange,
                PortalStaffAssertionSigner.from(settings.staffAssertionPrivateKey()), () -> true);
        var signer = PortalJobAssertionSigner.from(new PortalJobKey(PortalJob.DELIVERY_SYNC,
                PortalSecret.of(PortalTestKeys.JOB_PRIVATE_KEY), "FAKE-delivery-job"));
        return new PortalMyCarlosDeliveryClient(service, signer);
    }

    private static JsonNode fixture() throws Exception {
        try (var stream = PortalMyCarlosDeliveryClientUnitTest.class.getResourceAsStream("/patientportal/mailbox-contract-v1.json")) {
            return JSON.readTree(stream);
        }
    }
}
