/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@Tag("lab")
class RepeatedAbnormalFlagsUnitTest {
    @ParameterizedTest
    @CsvSource({
            "N~AA, N~AA, A, true", "AA~N, AA~N, A, true", "N~C, N~C, A, true",
            "N~LL, N~LL, L, true", "LL~HH, LL~HH, A, true", "N~~H, N~H, A, true",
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
}
