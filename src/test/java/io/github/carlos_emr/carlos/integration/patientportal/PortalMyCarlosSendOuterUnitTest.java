/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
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

/** The outer record of a patient's sent message, as CARLOS checks it when it claims the message (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendOuterUnitTest {
    private static final JsonNode FIXTURE = fixture();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendOuterUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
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

    private static String expected(JsonNode c) {
        return "accept".equals(c.get("expect").asText()) ? null : c.get("expect").asText();
    }

    static Stream<Arguments> outerCases() {
        List<Arguments> cases = new ArrayList<>();
        FIXTURE.get("outer_cases").forEach(c -> cases.add(Arguments.of(c.get("name").asText(), c.get("object"),
                c.get("now").isNull() ? null : c.get("now").asLong(), c.get("anytime").asBoolean(), expected(c))));
        return cases.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("outerCases")
    @DisplayName("should accept and refuse each outer record as the shared fixture says")
    void shouldCheckEachOuterRecord_asTheFixtureSays(String name, JsonNode object, Long now, boolean anytime,
            String expected) {
        assertThat(PortalMyCarlosSendOuter.check(plain(object), PortalMyCarlosSendEnvelope.PHASE1, now, anytime))
                .isEqualTo(expected);
    }

    static Stream<Arguments> timeCases() {
        List<Arguments> cases = new ArrayList<>();
        FIXTURE.get("time_cases").forEach(c -> cases.add(Arguments.of(c.get("name").asText(), plain(c.get("created_at")),
                plain(c.get("expires_at")), plain(c.get("now")), expected(c))));
        return cases.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("timeCases")
    @DisplayName("should apply the lifetime rules with a clock as the shared fixture says")
    void shouldCheckEachTime_asTheFixtureSays(String name, Object created, Object expires, Object now, String expected) {
        assertThat(PortalMyCarlosSendOuter.checkTimes(created, expires, now)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should hold the fixture's outer limits")
    void shouldHoldTheFixtureLimits_forTheOuterRecord() {
        JsonNode limits = FIXTURE.get("limits");
        assertThat(PortalMyCarlosSendOuter.MAX_BYTES).isEqualTo(limits.get("outer_max_bytes").asInt());
        assertThat(PortalMyCarlosSendOuter.SEALED_KEY_BYTES).isEqualTo(limits.get("sealed_key_bytes").asInt());
        assertThat(PortalMyCarlosSendOuter.ENVELOPE_SEALED_MAX).isEqualTo(limits.get("envelope_sealed_max").asInt());
        assertThat(PortalMyCarlosSendOuter.CHUNKS_PER_ATTACHMENT_MAX)
                .isEqualTo(limits.get("chunks_per_attachment_max").asInt());
        assertThat(PortalMyCarlosSendOuter.ENVELOPE_SEALED_MIN).isEqualTo(FIXTURE.at("/envelope/min_sealed_size").asLong());
        assertThat(PortalMyCarlosSendContract.CREATED_SKEW_SECONDS).isEqualTo(limits.get("created_skew_seconds").asLong());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> outer() {
        return (Map<String, Object>) plain(FIXTURE.at("/end_to_end/outer"));
    }

    @Test
    @DisplayName("should hold the envelope size between the smallest envelope and the ceiling")
    void shouldBoundTheEnvelopeSize_onBothSides() {
        Map<String, Object> record = outer();
        long envelope = (Long) record.get("envelope_size");
        long total = (Long) record.get("total_size");
        for (long size : new long[] {PortalMyCarlosSendOuter.ENVELOPE_SEALED_MIN - 1,
            PortalMyCarlosSendOuter.ENVELOPE_SEALED_MAX + 1L}) {
            Map<String, Object> changed = outer();
            changed.put("envelope_size", size);
            changed.put("total_size", total - envelope + size);
            assertThat(PortalMyCarlosSendOuter.check(changed, PortalMyCarlosSendEnvelope.PHASE1, null, false))
                    .as("envelope of %d", size).isEqualTo("envelope_size");
        }
        Map<String, Object> smallest = outer();
        smallest.put("envelope_size", PortalMyCarlosSendOuter.ENVELOPE_SEALED_MIN);
        smallest.put("total_size", total - envelope + PortalMyCarlosSendOuter.ENVELOPE_SEALED_MIN);
        assertThat(PortalMyCarlosSendOuter.check(smallest, PortalMyCarlosSendEnvelope.PHASE1, null, false)).isNull();
    }

    /** The fixture's outer record carrying these sealed attachments (sizes and chunk counts), totals kept consistent. */
    private static Map<String, Object> withAttachments(long[][] sizesAndCounts) {
        Map<String, Object> record = outer();
        List<Object> items = new ArrayList<>();
        long chunks = 0;
        long total = (Long) record.get("envelope_size");
        for (int i = 0; i < sizesAndCounts.length; i++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("attachment_id", String.format("00000000-0000-4000-8000-%012d", i + 1));
            item.put("chain_head", "a".repeat(64));
            item.put("chunk_count", sizesAndCounts[i][1]);
            item.put("index", (long) i);
            item.put("size", sizesAndCounts[i][0]);
            items.add(item);
            chunks += sizesAndCounts[i][1];
            total += sizesAndCounts[i][0];
        }
        record.put("kind", "documents");
        record.put("attachments", items);
        record.put("attachment_count", (long) items.size());
        record.put("chunk_total", chunks);
        record.put("total_size", total);
        return record;
    }

    @Test
    @DisplayName("should take an attachment of exactly the phase limit with its tags, and refuse one byte more")
    void shouldTakeTheLargestAttachment_andRefuseOneByteMore() {
        long chunks = PortalMyCarlosSendEnvelope.PHASE1.attachmentMaxBytes() / PortalMyCarlosSendEnvelope.CHUNK_PLAIN_MAX;
        long largest = PortalMyCarlosSendEnvelope.PHASE1.attachmentMaxBytes() + chunks * PortalMyCarlosSendEnvelope.AEAD_TAG;

        assertThat(PortalMyCarlosSendOuter.check(withAttachments(new long[][] {{largest, chunks}}),
                PortalMyCarlosSendEnvelope.PHASE1, null, false)).isNull();
        // The smallest well-formed attachment with one more chunk: a full last chunk plus a one-byte chunk and tags.
        long smallestOneChunkMore = largest + PortalMyCarlosSendEnvelope.AEAD_TAG + 1;
        assertThat(PortalMyCarlosSendOuter.check(withAttachments(new long[][] {{smallestOneChunkMore, chunks + 1}}),
                PortalMyCarlosSendEnvelope.PHASE1, null, false)).isEqualTo("too_large");
    }

    @Test
    @DisplayName("should take a message of exactly the phase limit plus the largest envelope, and refuse one byte more")
    void shouldTakeTheLargestMessage_andRefuseOneByteMore() {
        long chunks = PortalMyCarlosSendEnvelope.PHASE1.attachmentMaxBytes() / PortalMyCarlosSendEnvelope.CHUNK_PLAIN_MAX;
        long largest = PortalMyCarlosSendEnvelope.PHASE1.attachmentMaxBytes() + chunks * PortalMyCarlosSendEnvelope.AEAD_TAG;
        long envelope = (Long) outer().get("envelope_size");
        long limit = PortalMyCarlosSendEnvelope.PHASE1.messageMaxBytes() + PortalMyCarlosSendOuter.ENVELOPE_SEALED_MAX;
        // Three of the largest attachments and a two-chunk one making up the rest, to the byte.
        long last = limit - envelope - 3 * largest;

        assertThat(PortalMyCarlosSendOuter.check(
                withAttachments(new long[][] {{largest, chunks}, {largest, chunks}, {largest, chunks}, {last, 2}}),
                PortalMyCarlosSendEnvelope.PHASE1, null, false)).isNull();
        assertThat(PortalMyCarlosSendOuter.check(
                withAttachments(new long[][] {{largest, chunks}, {largest, chunks}, {largest, chunks}, {last + 1, 2}}),
                PortalMyCarlosSendEnvelope.PHASE1, null, false)).isEqualTo("too_large");
    }

    @Test
    @DisplayName("should refuse a wrong type or kind, a bad hash and a sealed key that is not base64url")
    void shouldRefuse_forTheRulesTheFixtureDoesNotCover() {
        Map<String, Object[]> faults = new LinkedHashMap<>();
        faults.put("bad_type", new Object[] {"typ", "mycarlos-send-envelope"});
        faults.put("bad_type ", new Object[] {"kind", "letter"});
        faults.put("bad_hash", new Object[] {"envelope_sha256", "0".repeat(63)});
        faults.put("bad_sealed_key", new Object[] {"sealed_key", "!".repeat(107)});
        // Text, not a negative number: a negative number has no canonical form, so the ceiling refuses it first.
        faults.put("bad_number", new Object[] {"chunk_total", "3"});
        for (var fault : faults.entrySet()) {
            Map<String, Object> changed = outer();
            changed.put((String) fault.getValue()[0], fault.getValue()[1]);
            assertThat(PortalMyCarlosSendOuter.check(changed, PortalMyCarlosSendEnvelope.PHASE1, null, false))
                    .as(fault.getKey()).isEqualTo(fault.getKey().strip());
        }
        assertThat(PortalMyCarlosSendOuter.check(List.of(), PortalMyCarlosSendEnvelope.PHASE1, null, false))
                .isEqualTo("not_object");
    }
}
