/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.EpsilonHandler;
import org.mockito.Mockito;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EpsilonEnvelopeUnitTest {
    private static final String MSH = "MSH|^~\\&|SYNTHETIC||||20240601120000||ORU^R01|A|P|2.3\r";
    private static final String PID = "PID|1||123\rOBR|1|||||20240601120000|20240601113000\r"
            + "OBX|1|NM|T^Demo||5~6|mg|||||F|||20240601115900-0400\r";
    private static final String BOTH = MSH + PID + PID.replace("123", "789");

    @Test
    void shouldKeepExactEnvelopeAndSeparatePatientsAndClocks() throws Exception {
        var bytes = (BOTH + MSH + PID).getBytes(UTF_8);
        var file = EpsilonEnvelope.read(new ByteArrayInputStream(bytes), bytes.length);
        var groups = file.fragments();
        assertThat(groups).hasSize(3);
        for (var group : groups) assertThat(EpsilonHandler.checkedParser(group).getOBXCount(0)).isEqualTo(1);
        var first = groups.getFirst();
        var changed = new EpsilonEnvelope.Fragment(1, 1, first.body().replace("T^Demo", "U^Demo"),
                first.clocks(), first.results(), false);
        assertThatThrownBy(() -> EpsilonHandler.checkedParser(changed)).isInstanceOf(IllegalStateException.class);
        assertThat(groups).extracting(EpsilonEnvelope.Fragment::patient).containsExactly(1, 2, 1);
        assertThat(groups).extracting(EpsilonEnvelope.Fragment::message).containsExactly(1, 1, 2);
        assertThat(groups.getFirst().body()).doesNotContain("789");
        assertThat(groups.get(1).body()).doesNotContain("123");
        assertThat(groups.getFirst().clocks().get(2).raw()).isEqualTo("20240601113000");
        assertThat(groups.getFirst().results().getFirst().values()).containsExactly("5", "6");
        assertThat(groups.getFirst().results().getFirst().clock().raw()).isEqualTo("20240601115900-0400");
        assertThat(groups.toString()).doesNotContain("123", "789", "20240601");
        file.bytes()[0] = 0;
        assertThat(file.bytes()).isEqualTo(bytes);
        var source = new TemporalPilotDao.Source(1, 1, 1, 1, bytes);
        assertThat(TemporalPilotDao.disposition(source, groups.getFirst(), Optional.of(ZoneId.of("America/Toronto")), "FILE"))
                .isEqualTo("RESULT_REVIEW");
    }

    @Test
    void shouldProtectStoredFragmentsFromMutationAndDiagnosticOutput() {
        byte[] supplied = (MSH + PID).getBytes(UTF_8);
        var source = new TemporalPilotDao.Source(91, 92, 93, 94, supplied);
        supplied[0] = 0;
        source.bytes()[1] = 0;
        assertThat(source.bytes()).isEqualTo((MSH + PID).getBytes(UTF_8));
        assertThat(source.toString()).isEqualTo("Source[protected]");
    }

    @Test
    void shouldHoldAnUnmatchedPatientOrUnresolvedReportEvenWithAnOffsetOnTheResult() throws Exception {
        byte[] body = (MSH + PID.replace("5~6", "5")).getBytes(UTF_8);
        var group = EpsilonEnvelope.parse(body).fragments().getFirst();
        var sender = Optional.of(ZoneId.of("America/Toronto"));
        var unmatched = new TemporalPilotDao.Source(1, 2, 0, 3, body);
        var matched = new TemporalPilotDao.Source(1, 2, 4, 3, body);
        assertThat(TemporalPilotDao.disposition(unmatched, group, sender, "FILE")).isEqualTo("UNMATCHED");
        assertThat(TemporalPilotDao.disposition(matched, group, Optional.empty(), "FILE")).isEqualTo("REPORT_REVIEW");
        assertThat(TemporalPilotDao.disposition(matched, group, sender, "FILE")).isEqualTo("CANDIDATE");
    }

    @Test
    void shouldBlockEarlierPatientsOnLateRestrictionsAndKeepNextMessageSeparate() throws Exception {
        for (var block : new String[]{BOTH + "ZPD|||blocked\r", MSH + PID + PID.replace("|F|||", "|F||blocked|")}) {
            var file = EpsilonEnvelope.parse((block + MSH + PID).getBytes(UTF_8));
            assertThat(file.fragments()).extracting(EpsilonEnvelope.Fragment::restricted)
                    .containsExactly(true, true, false);
        }
    }

    @Test
    void shouldRefuseIncompleteReadAndMalformedSuffixAfterCompleteGroup() {
        byte[] bytes = BOTH.getBytes(UTF_8);
        for (long n : new long[]{0, bytes.length - 1, bytes.length + 1, EpsilonEnvelope.MAX_BYTES + 1L}) {
            assertThatThrownBy(() -> EpsilonEnvelope.read(new ByteArrayInputStream(bytes), n))
                    .isInstanceOf(IOException.class);
        }
        for (String tail : new String[]{"PID|2||X\r", "MSH|bad\r", "OBR|2\r", "OBX|", "BTS|99\r", "\r"}) {
            assertThatThrownBy(() -> EpsilonEnvelope.parse((BOTH + tail).getBytes(UTF_8)))
                    .isInstanceOf(IOException.class);
        }
        bytes[bytes.length - 2] = (byte) 0xc0;
        assertThatThrownBy(() -> EpsilonEnvelope.parse(bytes)).isInstanceOf(IOException.class);
    }

    @Test
    void shouldBindAuthenticatedOriginalToGenerationRoleAndRules() throws Exception {
        var config = settings(UUID.randomUUID());
        byte[] bytes = BOTH.getBytes(UTF_8);
        var digest = TemporalRehearsal.hash(bytes);
        var sealed = config.seal(bytes, "FILE");
        assertThat(config.open(sealed, digest, "FILE")).isEqualTo(bytes);
        assertThat(config.seal(bytes, "FILE")).isNotEqualTo(sealed);
        assertThatThrownBy(() -> settings(UUID.randomUUID()).open(sealed, digest, "FILE"))
                .isInstanceOf(java.sql.SQLException.class);
        assertThatThrownBy(() -> config.open(sealed, digest, "FRAGMENT")).isInstanceOf(java.sql.SQLException.class);
        sealed[20] ^= 1;
        assertThatThrownBy(() -> config.open(sealed, digest, "FILE")).isInstanceOf(java.sql.SQLException.class);
    }

    private TemporalRehearsal settings(UUID generation) {
        return new TemporalRehearsal("temporal_rehearsal_fixture", generation, new byte[32], new byte[32],
                new ClinicZone(ZoneId.of("America/Toronto")), 1, Optional.empty(), "test", "1".repeat(40));
    }

    @Test
    void shouldNeverPromoteReceiptToObservationForTheShippedExamples() throws Exception {
        int count = 0;
        for (String name : new String[]{"medhealth-general.hl7", "medhealth-pap.hl7"}) {
            byte[] bytes = Files.readAllBytes(Path.of("src/test/resources/labs/HL7-Epsilon", name));
            for (var group : EpsilonEnvelope.parse(bytes).fragments()) {
                assertThat(EpsilonHandler.checkedParser(group).getOBRCount()).isPositive();
                for (var row : group.results()) {
                    assertThat(row.clock().raw()).isNullOrEmpty();
                    count++;
                }
            }
        }
        assertThat(count).isEqualTo(108);
    }

    @Test
    void shouldRejectAFallbackParserOrDivergingOrderObservationAndIdentifier() throws Exception {
        var group = EpsilonEnvelope.parse((MSH + PID).getBytes(UTF_8)).fragments().getFirst();
        var parser = Mockito.mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.EpsilonHandler.class);
        try (var factory = Mockito.mockStatic(Factory.class)) {
            assertThatThrownBy(() -> EpsilonHandler.checkedParser(group)).hasMessageContaining("Unexpected");
            factory.when(() -> Factory.getHandler("EPSILON", group.body())).thenReturn(parser);
            Mockito.when(parser.getMsgType()).thenReturn("OTHER", "EPSILON");
            assertThatThrownBy(() -> EpsilonHandler.checkedParser(group)).hasMessageContaining("Unexpected");
            assertThatThrownBy(() -> EpsilonHandler.checkedParser(group)).hasMessageContaining("Lost");
            Mockito.when(parser.getOBRCount()).thenReturn(1);
            assertThatThrownBy(() -> EpsilonHandler.checkedParser(group)).hasMessageContaining("Empty");
            Mockito.when(parser.getOBXCount(0)).thenReturn(1);
            Mockito.when(parser.getOBXIdentifier(0, 0)).thenReturn("OTHER", "T");
            assertThatThrownBy(() -> EpsilonHandler.checkedParser(group)).hasMessageContaining("coordinates");
            assertThat(EpsilonHandler.checkedParser(group)).isSameAs(parser);
            Mockito.when(parser.getOBXCount(0)).thenReturn(2);
            assertThatThrownBy(() -> EpsilonHandler.checkedParser(group)).hasMessageContaining("Extra");
            Mockito.when(parser.getOBXCount(0)).thenReturn(1);
            for (String additional : java.util.List.of(
                    "OBX|2|NM|T^Demo||8|mg|||||F|||20240601120000-0400\r",
                    "OBR|2|||||20240601120000\rOBX|1|NM|T^Demo||8|mg|||||F|||20240601120000-0400\r")) {
                var two = EpsilonEnvelope.parse((MSH + PID + additional).getBytes(UTF_8)).fragments().getFirst();
                factory.when(() -> Factory.getHandler("EPSILON", two.body())).thenReturn(parser);
                assertThatThrownBy(() -> EpsilonHandler.checkedParser(two)).hasMessageContaining("Lost");
                var misplaced = new EpsilonEnvelope.Fragment(1, 1, two.body(), two.clocks(),
                        java.util.List.of(two.results().getLast()), false);
                assertThatThrownBy(() -> EpsilonHandler.checkedParser(misplaced)).hasMessageContaining("coordinates");
            }
        }
    }
}
