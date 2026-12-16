/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendRequestRule.AnyTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Whether CARLOS asked for a message a patient sent (issue #282, point 8 of the request window). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendRequestRuleUnitTest {
    private static final String REF = "FAKErequestrefFAKEref0";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final PortalMyCarlosSendOpener.Device DEVICE =
            new PortalMyCarlosSendOpener.Device(3, 7, RECIPIENT, new byte[32]);
    private static final AnyTime OFF = new AnyTime(false, true, 0, 5);

    private static PortalUploadRequestDao.Row request(String state, int demographicNo, String recipientId) {
        return new PortalUploadRequestDao.Row(11, "clinic-FAKE0001", REF, demographicNo, recipientId, "999998",
                "FAKE need", "FAKE why", 3, 10_000, 1_792_450_000L, 1_793_054_800L, "kid-FAKE", "FAKE.signed",
                new byte[32], state, null, "999998", 1_792_450_000L, 0);
    }

    private static Map<String, Object> envelope(String ref, long... sizes) {
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("request_ref", ref);
        List<Object> files = new ArrayList<>();
        for (long size : sizes) {
            files.add(Map.of("size", size));
        }
        envelope.put("attachments", files);
        return envelope;
    }

    @Test
    @DisplayName("should take an answer to this patient's open request within its limits")
    void shouldTakeAnAnswer_toAnOpenRequest() {
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 4_000, 6_000),
                Optional.of(request("open", 7, RECIPIENT)), DEVICE, OFF)).isNull();
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF), Optional.of(request("open", 7, RECIPIENT)),
                DEVICE, OFF)).as("a message with words only").isNull();
    }

    @Test
    @DisplayName("should refuse a request CARLOS never issued, or issued for another patient or recipient")
    void shouldRefuse_forNoSuchRequest() {
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 100), Optional.empty(), DEVICE, OFF))
                .isEqualTo("no_such_request");
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 100), Optional.of(request("open", 8, RECIPIENT)),
                DEVICE, OFF)).isEqualTo("no_such_request");
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 100),
                Optional.of(request("open", 7, "rcp-FAKE0002bbbbbbbbbbbb")), DEVICE, OFF)).isEqualTo("no_such_request");
        assertThat(PortalMyCarlosSendRequestRule.check(envelope("FAKErequestrefOTHER000", 100),
                Optional.of(request("open", 7, RECIPIENT)), DEVICE, OFF)).isEqualTo("no_such_request");
    }

    @Test
    @DisplayName("should refuse an answer to a request that is no longer open")
    void shouldRefuse_forAClosedRequest() {
        for (String state : List.of("withdrawn", "declined", "expired", "answered", "answer_refused")) {
            assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 100),
                    Optional.of(request(state, 7, RECIPIENT)), DEVICE, OFF)).as(state).isEqualTo("request_closed");
        }
        // Another patient's closed request is still "no such request": nothing about it is told.
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 100),
                Optional.of(request("withdrawn", 8, RECIPIENT)), DEVICE, OFF)).isEqualTo("no_such_request");
    }

    @Test
    @DisplayName("should refuse more files or bytes than the request allowed, and take exactly its limits")
    void shouldRefuse_overTheRequestLimits() {
        Optional<PortalUploadRequestDao.Row> open = Optional.of(request("open", 7, RECIPIENT));

        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 1, 1, 1), open, DEVICE, OFF)).isNull();
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 1, 1, 1, 1), open, DEVICE, OFF))
                .isEqualTo("request_limit_exceeded");
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 5_000, 5_000), open, DEVICE, OFF)).isNull();
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 5_000, 5_001), open, DEVICE, OFF))
                .isEqualTo("request_limit_exceeded");
        // A closed request says closed before its limits are weighed.
        assertThat(PortalMyCarlosSendRequestRule.check(envelope(REF, 1, 1, 1, 1),
                Optional.of(request("withdrawn", 7, RECIPIENT)), DEVICE, OFF)).isEqualTo("request_closed");
    }

    /** FAKE lookups that record what was asked. */
    private static final class Lookups implements PortalMyCarlosSendRequestRule.Lookups {
        final List<String> asked = new ArrayList<>();
        Optional<PortalUploadRequestDao.Row> request =
                Optional.of(PortalMyCarlosSendRequestRuleUnitTest.request("open", 7, RECIPIENT));
        AnyTime anyTime = new AnyTime(true, true, 0, 5);
        boolean seen;

        @Override
        public Optional<PortalUploadRequestDao.Row> request(String requestRef) {
            asked.add("request " + requestRef);
            return request;
        }

        @Override
        public AnyTime anyTime(int demographicNo) {
            asked.add("anyTime " + demographicNo);
            return anyTime;
        }

        @Override
        public boolean seenWithAnotherHead(String deviceKeyId, String messageId, String chainHead) {
            asked.add("seen " + deviceKeyId + " " + messageId + " " + chainHead);
            return seen;
        }
    }

    private static Map<String, Object> signed(String ref) {
        Map<String, Object> envelope = envelope(ref, 100);
        envelope.put("device_key_id", "kid-FAKE");
        envelope.put("message_id", "msg-FAKE");
        return envelope;
    }

    @Test
    @DisplayName("should gate a request's answer by its request, then by whether it was seen with another head")
    void shouldGateAnAnswer_byItsRequestThenSeen() throws Exception {
        Lookups lookups = new Lookups();
        PortalMyCarlosSendOpener.Gate gate = PortalMyCarlosSendRequestRule.gate(lookups, "head-FAKE");

        assertThat(gate.check(signed(REF), DEVICE)).isNull();
        assertThat(lookups.asked).containsExactly("request " + REF, "seen kid-FAKE msg-FAKE head-FAKE");

        lookups.seen = true;
        assertThat(gate.check(signed(REF), DEVICE)).isEqualTo("duplicate_message");

        lookups.asked.clear();
        lookups.request = Optional.of(request("withdrawn", 7, RECIPIENT));
        assertThat(gate.check(signed(REF), DEVICE)).as("the request step comes first").isEqualTo("request_closed");
        assertThat(lookups.asked).containsExactly("request " + REF);
    }

    @Test
    @DisplayName("should gate a message without a request by the patient's any-time settings")
    void shouldGateAnAnyTimeMessage_byThePatientsSettings() throws Exception {
        Lookups lookups = new Lookups();
        PortalMyCarlosSendOpener.Gate gate = PortalMyCarlosSendRequestRule.gate(lookups, "head-FAKE");

        assertThat(gate.check(signed(null), DEVICE)).isNull();
        assertThat(lookups.asked).containsExactly("anyTime 7", "seen kid-FAKE msg-FAKE head-FAKE");

        lookups.anyTime = new AnyTime(true, true, 5, 5);
        assertThat(gate.check(signed(null), DEVICE)).isEqualTo("request_required");
    }

    @Test
    @DisplayName("should take a message without a request only with both switches on and under the day's cap")
    void shouldTakeAnAnyTimeMessage_onlyWhenAllowed() {
        Map<String, Object> anyTime = envelope(null, 100);

        assertThat(PortalMyCarlosSendRequestRule.check(anyTime, Optional.empty(), DEVICE, new AnyTime(true, true, 4, 5)))
                .isNull();
        assertThat(PortalMyCarlosSendRequestRule.check(anyTime, Optional.empty(), DEVICE, new AnyTime(true, true, 5, 5)))
                .isEqualTo("request_required");
        assertThat(PortalMyCarlosSendRequestRule.check(anyTime, Optional.empty(), DEVICE, new AnyTime(false, true, 0, 5)))
                .isEqualTo("request_required");
        assertThat(PortalMyCarlosSendRequestRule.check(anyTime, Optional.empty(), DEVICE, new AnyTime(true, false, 0, 5)))
                .isEqualTo("request_required");
    }
}
