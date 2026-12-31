/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("unit")
@Tag("lab")
class RepeatedAbnormalFlagsUnitTest extends CarlosUnitTestBase {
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

    @ParameterizedTest
    @CsvSource({
            "N~HH, N~HH, A, true", "H~A, H~A, A, true", "~H, H, A, true", "N~LOW, N~LOW, L, true",
            "N~~H, N~H, A, true", "HH, HH, A, true", "N~N, N~N, N, false", "N, N, N, false", "'', '', U, false"
    })
    void shouldPreserveAlphaFlagsForFilingAndInbox_whenObx8Repeats(
            String wire, String source, String measurement, boolean abnormal) throws Exception {
        for (String version : List.of("2.2", "2.3")) {
            var alpha = new AlphaHandler();
            alpha.init("MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|" + version + "\r\n"
                    + "PID|1||9999999999||FAKE^RESULT||19800102|F\r\n"
                    + "OBR|1||TEST1|CHEM^Synthetic panel|||20260310080000\r\n"
                    + "OBX|1|NM|QAGLU^Glucose||31.4|mmol/L|^4.0-6.0|" + wire + "|||F\r\n");

            String flags = alpha.getOBXAbnormalFlag(0, 0);
            assertThat(flags).as("flags of HL7 " + version).isEqualTo(source);
            assertThat(alpha.isOBXAbnormal(0, 0)).as("result of HL7 " + version).isEqualTo(abnormal);
            assertThat(MessageHandler.measurementFlag(alpha, 0, 0, flags)).as("chart value").isEqualTo(measurement);
            assertThat(MessageHandler.hasCurrentAbnormalResult(alpha)).as("inbox").isEqualTo(abnormal);
            assertThat(alpha.getOBXAbnormalFlag(0, 9)).as("no such result").isEmpty();
        }
    }

    /** The parsers of the feeds that arrive as HL7 v2.3, each with its own reading of OBX-8. */
    private enum Feed {
        MEDITECH(MEDITECHHandler::new), IHA(IHAHandler::new), IHAPOI(IHAPOIHandler::new),
        CDL(CDLHandler::new), TRUENORTH(TRUENORTHHandler::new), SPIRE(SpireHandler::new),
        BIOTEST(BioTestHandler::new), MDS(MDSHandler::new);

        private final Supplier<MessageHandler> parser;

        Feed(Supplier<MessageHandler> parser) {
            this.parser = parser;
        }
    }

    static Stream<Arguments> repeatedFlagsOfHl7V23Feeds() {
        return Stream.of(Feed.values()).flatMap(feed -> Stream.of(
                Arguments.of(feed, "N~HH", "N~HH", "A"),
                Arguments.of(feed, "A~HH", "A~HH", "A"),
                Arguments.of(feed, "N~LL", "N~LL", "L"),
                Arguments.of(feed, "~HH", "HH", "A"),
                Arguments.of(feed, "H", "H", "A")));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("repeatedFlagsOfHl7V23Feeds")
    void shouldFileAndFlagLaterFlags_forHl7V23Feeds(Feed feed, String wire, String source, String measurement)
            throws Exception {
        MessageHandler parser = parse(feed, wire);

        String flags = parser.getOBXAbnormalFlag(0, 0);
        assertThat(flags).isEqualTo(source);
        assertThat(MessageHandler.measurementFlag(parser, 0, 0, flags)).isEqualTo(measurement);
        assertThat(MessageHandler.hasCurrentAbnormalResult(parser)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "MEDITECH, N~N, N, false", "IHA, N~N, N, false", "IHAPOI, N~N, N, false", "CDL, N~N, N, false",
            "TRUENORTH, N~N, N, false", "SPIRE, N~N, N, false", "BIOTEST, N~N, N, false", "MDS, N~N, N, false",
            "MDS, N, N, false",
            "MEDITECH, '', U, false", "IHA, '', U, false", "IHAPOI, '', U, false", "CDL, '', U, false",
            "TRUENORTH, '', U, false", "SPIRE, '', U, false", "BIOTEST, '', U, false", "MDS, '', U, false",
            // Resistance is a common alert even after a normal repetition. Susceptibility alone is not.
            "MEDITECH, N~R, A, true", "IHA, N~R, A, true", "IHAPOI, N~R, A, true", "CDL, N~R, A, true",
            "TRUENORTH, N~R, A, true", "SPIRE, N~R, A, true", "BIOTEST, N~R, A, true", "MDS, N~R, A, true",
            "CDL, N~S, U, false", "SPIRE, N~S, U, false",
            "SPIRE, N~CRIT, A, true", "SPIRE, CRIT~N, A, true", "SPIRE, HI~N~R, A, true", "SPIRE, Unknown, A, true"
    })
    void shouldKeepTheRuleOfEachFeed_forOtherCodes(Feed feed, String wire, String measurement, boolean abnormal)
            throws Exception {
        MessageHandler parser = parse(feed, wire);

        String flags = parser.getOBXAbnormalFlag(0, 0);
        assertThat(flags).isEqualTo(wire);
        assertThat(MessageHandler.measurementFlag(parser, 0, 0, flags)).isEqualTo(measurement);
        assertThat(MessageHandler.hasCurrentAbnormalResult(parser)).isEqualTo(abnormal);
    }

    @Test
    void shouldReturnNoFlag_forCdlResultThatDoesNotExist() throws Exception {
        assertThat(new CDLHandler().getOBXAbnormalFlag(0, 0)).isEmpty();
        MessageHandler parser = parse(Feed.CDL, "N~HH");
        assertThat(parser.getOBXAbnormalFlag(0, 1)).isEmpty();
        assertThat(parser.getOBXAbnormalFlag(-1, 0)).isEmpty();
    }

    private MessageHandler parse(Feed feed, String flags) throws Exception {
        // BioTest looks up earlier versions of the report; with none stored it parses this one.
        createAndRegisterMock(Hl7TextInfoDao.class);
        MessageHandler parser = feed.parser.get();
        parser.init(String.join("\r",
                "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|2.3|||ER|AL",
                "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                "ORC|RE||TEST1",
                "OBR|1|TEST1|TEST1|CHEM^Synthetic panel||20260310080000|20260310080000|||||||20260310080000"
                        + "||99999^FAKE-DOCTOR||||||20260310080000||LAB|F",
                "OBX|1|NM|K^Potassium||6.9|mmol/L|3.5-5.0|" + flags + "|||F|||20260310080000") + "\r");
        return parser;
    }
}
