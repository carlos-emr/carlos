/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendScan.Outcome;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendScan.State;
import io.github.carlos_emr.carlos.integration.patientportal.scan.UnconfiguredVirusScanner;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanVerdict;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanner;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The required, fail-closed virus scan of a patient's sent message (issue #282, Q5). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendScanUnitTest {
    private static final JsonNode FIXTURE = fixture();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendScanUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IllegalStateException("shared send fixture is not installed");
            }
            return new ObjectMapper().readTree(input);
        } catch (IOException unreadable) {
            throw new IllegalStateException("shared send fixture is unreadable", unreadable);
        }
    }

    /** A scanner answering per file by the file's FAKE text, and recording which files it read. */
    private static final class ScriptedScanner implements VirusScanner {
        private final Map<String, VirusScanVerdict> answers;
        private final List<String> read = new ArrayList<>();

        ScriptedScanner(Map<String, VirusScanVerdict> answers) {
            this.answers = answers;
        }

        @Override
        public VirusScanVerdict scan(InputStream in) {
            try {
                String content = new String(in.readAllBytes(), StandardCharsets.US_ASCII);
                read.add(content);
                return answers.get(content);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static final PortalMyCarlosSendScan.FileSource FILES =
            token -> new ByteArrayInputStream(token.getBytes(StandardCharsets.US_ASCII));

    @Test
    @DisplayName("should hold exactly the fixture's scan states, final states and transitions")
    void shouldHoldTheFixtureStates_andTransitions() {
        Set<String> names = new HashSet<>();
        for (State state : State.values()) {
            names.add(state.wire());
            JsonNode fixture = FIXTURE.at("/scan_states/" + state.wire());
            assertThat(state.isFinal()).as(state.wire()).isEqualTo(fixture.get("final").asBoolean());
            Set<String> allowed = new HashSet<>();
            FIXTURE.at("/scan_transitions/" + state.wire()).forEach(next -> allowed.add(next.asText()));
            Set<String> ours = new HashSet<>();
            PortalMyCarlosSendScan.TRANSITIONS.get(state).forEach(next -> ours.add(next.wire()));
            assertThat(ours).as(state.wire()).isEqualTo(allowed);
            for (State to : State.values()) {
                assertThat(PortalMyCarlosSendScan.canMove(state, to)).isEqualTo(allowed.contains(to.wire()));
            }
        }
        List<String> fixtureNames = new ArrayList<>();
        FIXTURE.get("scan_states").fieldNames().forEachRemaining(fixtureNames::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(fixtureNames);
    }

    @Test
    @DisplayName("should be clean only when every file is clean")
    void shouldBeClean_whenEveryFileIsClean() {
        ScriptedScanner scanner = new ScriptedScanner(Map.of("a", VirusScanVerdict.clean(), "b", VirusScanVerdict.clean()));

        assertThat(PortalMyCarlosSendScan.scan(List.of("a", "b"), scanner, FILES)).isEqualTo(new Outcome(State.CLEAN, null, null));
        assertThat(scanner.read).containsExactly("a", "b");
    }

    @Test
    @DisplayName("should reject the whole message at the first finding, without reading further")
    void shouldReject_atTheFirstFinding() {
        ScriptedScanner scanner = new ScriptedScanner(Map.of("a", VirusScanVerdict.clean(),
                "b", VirusScanVerdict.found("FAKE.Test.Marker-1"), "c", VirusScanVerdict.clean()));

        assertThat(PortalMyCarlosSendScan.scan(List.of("a", "b", "c"), scanner, FILES))
                .isEqualTo(new Outcome(State.REJECTED, "FAKE.Test.Marker-1", null));
        assertThat(scanner.read).containsExactly("a", "b");
    }

    @Test
    @DisplayName("should reject a message with a finding even after a file the scanner could not answer for")
    void shouldReject_whenAFindingFollowsAnUnansweredFile() {
        ScriptedScanner scanner = new ScriptedScanner(Map.of(
                "a", VirusScanVerdict.unavailable(VirusScanVerdict.REASON_TIMED_OUT), "b", VirusScanVerdict.found("FAKE.X")));

        assertThat(PortalMyCarlosSendScan.scan(List.of("a", "b"), scanner, FILES).state()).isEqualTo(State.REJECTED);
    }

    @Test
    @DisplayName("should wait, never clean, when the scanner could not answer for one file")
    void shouldWait_whenOneFileWasNotAnswered() {
        ScriptedScanner scanner = new ScriptedScanner(Map.of("a", VirusScanVerdict.clean(),
                "b", VirusScanVerdict.unavailable(VirusScanVerdict.REASON_TIMED_OUT),
                "c", VirusScanVerdict.unavailable(VirusScanVerdict.REASON_IO_ERROR)));

        assertThat(PortalMyCarlosSendScan.scan(List.of("a", "b", "c"), scanner, FILES))
                .isEqualTo(new Outcome(State.SCANNER_UNAVAILABLE, null, VirusScanVerdict.REASON_TIMED_OUT));
    }

    @Test
    @DisplayName("should wait when no scanner is configured, and when a file cannot be read or gets no verdict")
    void shouldWait_whenThereIsNoUsableVerdict() {
        PortalMyCarlosSendScan.FileSource unreadable = token -> {
            throw new IOException("FAKE unreadable");
        };
        ScriptedScanner silent = new ScriptedScanner(Map.of());

        assertThat(PortalMyCarlosSendScan.scan(List.of("a"), UnconfiguredVirusScanner.INSTANCE, FILES))
                .isEqualTo(new Outcome(State.SCANNER_UNAVAILABLE, null, VirusScanVerdict.REASON_NOT_CONFIGURED));
        assertThat(PortalMyCarlosSendScan.scan(List.of("a"), silent, unreadable))
                .isEqualTo(new Outcome(State.SCANNER_UNAVAILABLE, null, VirusScanVerdict.REASON_SOURCE_UNREADABLE));
        assertThat(PortalMyCarlosSendScan.scan(List.of("a"), silent, FILES).state()).isEqualTo(State.SCANNER_UNAVAILABLE);
    }

    @Test
    @DisplayName("should refuse to scan a message with no files")
    void shouldRefuse_forNoFiles() {
        assertThatThrownBy(() -> PortalMyCarlosSendScan.scan(List.of(), UnconfiguredVirusScanner.INSTANCE, FILES))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should owe a scan_unavailable refusal only to a waiting message at or after its expiry")
    void shouldOweScanUnavailable_onlyAtExpiryOfAWaitingMessage() {
        long expires = 1_792_710_000L;

        assertThat(PortalMyCarlosSendScan.refusalAtExpiry(State.SCANNER_UNAVAILABLE, expires, expires)).contains("scan_unavailable");
        assertThat(PortalMyCarlosSendScan.refusalAtExpiry(State.PENDING_SCAN, expires, expires + 1)).contains("scan_unavailable");
        assertThat(PortalMyCarlosSendScan.refusalAtExpiry(State.SCANNER_UNAVAILABLE, expires, expires - 1)).isEmpty();
        assertThat(PortalMyCarlosSendScan.refusalAtExpiry(State.CLEAN, expires, expires + 1)).isEmpty();
        assertThat(PortalMyCarlosSendScan.refusalAtExpiry(State.REJECTED, expires, expires + 1)).isEmpty();
    }
}
