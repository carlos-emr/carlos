/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@Tag("lab")
class RepeatedAbnormalFlagsUnitTest {
    @ParameterizedTest
    @CsvSource({
            "N~AA, N~AA, A, true", "AA~N, AA~N, A, true", "N~C, N~C, A, true",
            "N~LL, N~LL, L, true", "LL~HH, LL~HH, A, true", "N~~H, N~H, A, true",
            "HIGH, HIGH, A, true", "LOW, LOW, L, true", "N~LOW, N~LOW, L, true",
            "L~HIGH, L~HIGH, A, true", "HIGH~N, HIGH~N, A, true",
            "N~N, N~N, N, false", "N, N, N, false", "'', '', U, false"
    })
    void shouldPreserveFlagsForFilingAndInbox_whenObx8Repeats(
            String wire, String source, String measurement, boolean abnormal) throws Exception {
        String body = "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|2.3.1\r\n"
                + "PID||9999999999|9999999999||FAKE^RESULT||19800102|F\r\n"
                + "ORC|RE||TEST1\r\n"
                + "OBR|1||TEST1|CHEM^Synthetic panel|||20260310080000\r\n"
                + "OBX|1|NM|QAGLU^Glucose||12|mmol/L|3-8|" + wire + "|||F|||20260310080000\r\n";
        var ontario = new ExcellerisOntarioHandler();
        ontario.init(body);
        ontario.requireUploadableReport();
        var generic = new DefaultGenericHandler();
        generic.init(body.replace("ORU^R01", "ORU^Z01").replace("2.3.1", "2.3"));
        assertThat(generic.getOBXAbnormalFlag(0, 1)).isEmpty();
        for (MessageHandler parser : List.of(ontario, generic)) {
            String flags = parser.getOBXAbnormalFlag(0, 0);
            assertThat(flags).as(parser.getClass().getSimpleName()).isEqualTo(source);
            assertThat(MessageHandler.measurementFlag(parser, 0, 0, flags)).isEqualTo(measurement);
            assertThat(MessageHandler.hasCurrentAbnormalResult(parser)).isEqualTo(abnormal);
        }
    }

    @Test
    void shouldRecognizeHighAndLowWordFlags_whenClassifyingEffectiveFlags() {
        assertThat(MessageHandler.isAbnormalFlag("HIGH")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("LOW")).isTrue();
        assertThat(MessageHandler.effectiveFlag("HIGH")).isEqualTo("HIGH");
        assertThat(MessageHandler.effectiveFlag("LOW")).isEqualTo("LOW");
        assertThat(MessageHandler.effectiveFlag("L~HIGH")).isEqualTo("A");
        assertThat(MessageHandler.effectiveFlag("HIGH~N")).isEqualTo("A");
        assertThat(MessageHandler.effectiveFlag("N~LOW")).isEqualTo("L");
    }

    @ParameterizedTest
    @CsvSource({
            "HIGH, A", "LOW, L", "N~LOW, L", "L~HIGH, A", "HIGH~N, A"
    })
    void shouldClassifyHighAndLowFlagsConsistently_acrossLabHandlers(String wire, String expectedMeasurement) throws Exception {
        String body = String.join("\r",
                "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|2.3",
                "PID||9999999999|9999999999||FAKE^RESULT||19800102|F",
                "ORC|RE||TEST1",
                "OBR|1||TEST1|CHEM^Synthetic panel|||20260310080000",
                "OBX|1|NM|QAGLU^Glucose||12|mmol/L|3-8|" + wire + "|||F|||20260310080000") + "\r";
        for (MessageHandler parser : List.of(new CMLHandler(), new CLSHandler(), new AlphaHandler())) {
            parser.init(body);
            String flags = parser.getOBXAbnormalFlag(0, 0);
            assertThat(flags).as(parser.getClass().getSimpleName()).isEqualTo(wire);
            assertThat(parser.isOBXAbnormal(0, 0)).as(parser.getClass().getSimpleName()).isTrue();
            assertThat(MessageHandler.hasCurrentAbnormalResult(parser)).as(parser.getClass().getSimpleName()).isTrue();
            assertThat(MessageHandler.measurementFlag(parser, 0, 0, flags))
                    .as(parser.getClass().getSimpleName()).isEqualTo(expectedMeasurement);
        }
    }

    @Test
    void shouldTreatRepeatedNormalFlagsAsNormal_inEpsilonHandler() throws Exception {
        String normalBody = String.join("\r",
                "MSH|^~\\&|SYNTHETIC|EPSILON|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|2.3",
                "PID||9999999999|9999999999||FAKE^RESULT||19800102|F",
                "ORC|RE||TEST1",
                "OBR|1||TEST1|CHEM^Synthetic panel|||20260310080000",
                "OBX|1|NM|QAGLU^Glucose||5|mmol/L|3-8|N~N|||F|||20260310080000") + "\r";
        var normal = new EpsilonHandler();
        normal.init(normalBody);
        assertThat(normal.getOBXAbnormalFlag(0, 0)).isEqualTo("N~N");
        assertThat(normal.isOBXAbnormal(0, 0)).isFalse();

        var abnormal = new EpsilonHandler();
        abnormal.init(normalBody.replace("|N~N|", "|N~H|"));
        assertThat(abnormal.isOBXAbnormal(0, 0)).isTrue();
    }

    @Test
    void shouldPreserveRepeatedFlags_inAlphaHandlerV22() throws Exception {
        String body = String.join("\r",
                "MSH|^~\\&|SYNTHETIC|ALPHA|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|2.2",
                "PID||9999999999|9999999999||FAKE^RESULT||19800102|F",
                "OBR|1||TEST1|CHEM^Synthetic panel|||20260310080000",
                "OBX|1|NM|QAGLU^Glucose||12|mmol/L|3-8|N~H|||F|||20260310080000") + "\r";
        var parser = new AlphaHandler();
        parser.init(body);
        assertThat(parser.getOBXAbnormalFlag(0, 0)).isEqualTo("N~H");
        assertThat(parser.isOBXAbnormal(0, 0)).isTrue();
    }

    @Test
    void shouldTrimTokensAndIgnoreEmptySeparators_inEffectiveFlag() {
        assertThat(MessageHandler.effectiveFlag("N ~ L")).isEqualTo("L");
        assertThat(MessageHandler.effectiveFlag("~")).isEmpty();
        assertThat(MessageHandler.effectiveFlag("~~")).isEmpty();
        assertThat(MessageHandler.effectiveFlag("N~~N")).isEqualTo("N");
    }
}
