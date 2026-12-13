/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope;
import io.github.carlos_emr.carlos.temporal.TemporalPilotDao.Evidence;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EpsilonFilingProjectionUnitTest {
    private static final ZoneId CLINIC = ZoneId.of("America/Toronto");

    private static FiledMeasurementDto value(int patient, String coordinate, String value) {
        var m = new Measurement();
        m.setType("A1C");
        m.setDemographicId(patient);
        m.setDataField(value);
        m.setDateObserved(null);
        return new FiledMeasurementDto(m, Map.of("lab_no", "123", "other_id", coordinate, "identifier", "A"));
    }

    private static Evidence evidence(String token) throws Exception {
        var body = "MSH|^~\\&|SYNTHETIC||||20240701120000||ORU^R01|ABC|P|2.3\rPID|1||22\r"
                + "OBR|1|||||20240701110000|20240701090000\r"
                + "OBX|1|NM|A^Test||7|mg|||||F|||20240701100000-0400\r"
                + "OBX|2|NM|A^Test||8|mg|||||F|||" + token + "\r";
        return new Evidence(EpsilonEnvelope.parse(body.getBytes(UTF_8)).fragments().getFirst(),
                "CANDIDATE", Optional.of(CLINIC));
    }

    private static LabMeasurementFilingDto filing(FiledMeasurementDto second) {
        return new LabMeasurementFilingDto("123", 22, false, "ABC", "F", List.of(value(22, "0-0", "7"), second));
    }

    @Test
    void shouldKeepFeedFlagsSeparateFromTheRehearsalAttempt() {
        var values = List.of(value(22, "0-0", "7"));
        var epsilon = new LabMeasurementFilingDto("123", 22, false, false, "ABC", "F", values, 0L);
        assertThat(epsilon.withAttempt(9)).isEqualTo(
                new LabMeasurementFilingDto("123", 22, false, false, false, false, "ABC", "F", values, 9L));
        assertThat(epsilon.temporalAttempt()).isZero();

        var dynacare = new LabMeasurementFilingDto("123", 22, false, false, true, true, "ABC", "F", values);
        assertThat(dynacare.temporalAttempt()).isNull();
        assertThat(dynacare.withAttempt(9)).isEqualTo(
                new LabMeasurementFilingDto("123", 22, false, false, true, true, "ABC", "F", values, 9L));
        var split = new LabMeasurementFilingDto("123", 22, false, false, true, "ABC", "F", values);
        assertThat(split).isEqualTo(
                new LabMeasurementFilingDto("123", 22, false, false, true, false, "ABC", "F", values, null));
    }

    @Test
    void shouldHoldTheWholeSetEvenWhenTheAdapterEchoesAMissingCodeOrExplicitNull() throws Exception {
        String time = "20240701110000-0400";
        var group = evidence(time).group();
        for (String missing : List.of("", " ", "\"\"", " \"\" ")) {
            for (boolean code : List.of(true, false)) {
                String identifier = code ? missing : "A";
                String data = code ? "8" : missing;
                var body = group.body().replace("A^Test||8", identifier + "^Test||" + data);
                var parsed = EpsilonEnvelope.parse(body.getBytes(UTF_8)).fragments().getFirst();
                var source = new Evidence(parsed, "CANDIDATE", Optional.of(CLINIC));
                var second = new FiledMeasurementDto(value(22, "0-1", data).newTransientMeasurement(),
                        Map.of("lab_no", "123", "other_id", "0-1", "identifier", identifier));
                assertThat(EpsilonFilingProjection.project(filing(second), source, CLINIC)).isEmpty();
            }
        }
    }

    @Test
    void shouldHoldTheWholeSetWhenADestinationIsIncomplete() throws Exception {
        var source = evidence("20240701110000-0400");
        var second = value(22, "0-1", "8");
        var measurement = second.newTransientMeasurement();
        measurement.setType(" ");
        assertThat(EpsilonFilingProjection.project(filing(new FiledMeasurementDto(measurement, second.extensions())),
                source, CLINIC)).isEmpty();
        measurement.setType("A1C");
        measurement.setMeasuringInstruction(null);
        assertThat(EpsilonFilingProjection.project(filing(new FiledMeasurementDto(measurement, second.extensions())),
                source, CLINIC)).isEmpty();
    }

    @Test
    void shouldBindRepeatedCodesToOriginalOrderedClocksAndPreserveTheRetryDto() throws Exception {
        var input = filing(value(22, "0-1", "8"));
        var output = EpsilonFilingProjection.project(input, evidence("20240701110000-0400"), CLINIC);
        assertThat(output).extracting(dto -> dto.measurement().getDateObserved().toInstant())
                .containsExactly(Instant.parse("2024-07-01T14:00:00Z"), Instant.parse("2024-07-01T15:00:00Z"));
        assertThat(input.measurements().getFirst().measurement().getDateObserved()).isNull();
    }

    @Test
    void shouldHoldEntireReplacementForMissingOrLossyClocksOrMismatchedResultIdentities() throws Exception {
        var unmatched = new LabMeasurementFilingDto("123", null, false, "ABC", "F", List.of());
        assertThat(unmatched.routedPatient()).isZero();
        assertThat(EpsilonFilingProjection.project(unmatched, evidence("20240701110000-0400"), CLINIC)).isEmpty();
        for (String time : List.of("", "202407011100", "20240701110000.0000-0400", "20251102013000-0400",
                "20251102013000-0500", "20250309023000", "20241201110000-0400")) {
            assertThat(EpsilonFilingProjection.project(filing(value(22, "0-1", "8")), evidence(time), CLINIC)).isEmpty();
        }
        for (var item : List.of(value(21, "0-1", "8"), value(22, "0-0", "8"), value(22, "0-1", "7"))) {
            assertThat(EpsilonFilingProjection.project(filing(item), evidence("20240701110000-0400"), CLINIC)).isEmpty();
        }
    }
}
