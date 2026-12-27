/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * A laboratory may send one text result as several repetitions of OBX-5, one per line. Every
 * parser that reads OBX-5 itself has to return all of them, because nothing on the report shows
 * that a line is missing.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("lab")
@Tag("hl7")
@DisplayName("Text results sent as repeated OBX-5 lines")
class RepeatedObservationValueUnitTest extends CarlosUnitTestBase {

    private static final String PDF_BASE64 = Base64.getEncoder().encodeToString(PathL7EmbeddedDocumentMessage.PDF);

    /** BioTest and GDML look up earlier versions of the report; with none stored they parse this one. */
    @BeforeEach
    void registerLabLookup() {
        createAndRegisterMock(Hl7TextInfoDao.class);
    }

    static Stream<Arguments> parsers() {
        return Stream.of(
                parser("AlphaHandler HL7 2.2", AlphaHandler::new, "2.2", "ORU^R01"),
                parser("AlphaHandler", AlphaHandler::new, "2.3", "ORU^R01"),
                parser("BioTestHandler", BioTestHandler::new, "2.3", "ORU^R01"),
                parser("CDLHandler", CDLHandler::new, "2.3", "ORU^R01"),
                parser("CLSHandler", CLSHandler::new, "2.3", "ORU^R01"),
                parser("CMLHandler", CMLHandler::new, "2.3", "ORU^R01"),
                parser("DefaultGenericHandler", DefaultGenericHandler::new, "2.3", "ORU^Z01"),
                parser("EpsilonHandler", EpsilonHandler::new, "2.3", "ORU^R01"),
                parser("ExcellerisOntarioHandler", ExcellerisOntarioHandler::new, "2.3.1", "ORU^R01"),
                parser("GDMLHandler", GDMLHandler::new, "2.3", "ORU^R01"),
                parser("HHSEmrDownloadHandler", HHSEmrDownloadHandler::new, "2.3", "ORU^R01"),
                parser("IHAHandler", IHAHandler::new, "2.3", "ORU^R01"),
                parser("IHAPOIHandler", IHAPOIHandler::new, "2.3", "ORU^R01"),
                parser("MDSHandler", MDSHandler::new, "2.3", "ORU^R01"),
                parser("MEDITECHHandler", MEDITECHHandler::new, "2.3", "ORU^R01"),
                parser("PATHL7Handler", PATHL7Handler::new, "2.3", "ORU^R01"),
                parser("SpireHandler", SpireHandler::new, "2.3", "ORU^R01"),
                parser("TRUENORTHHandler", TRUENORTHHandler::new, "2.3", "ORU^R01"));
    }

    /** HL7 2.2 has no embedded document type. */
    static Stream<Arguments> documentParsers() {
        return parsers().filter(parser -> !"2.2".equals(parser.get()[1]));
    }

    private static Arguments parser(String name, Supplier<MessageHandler> factory, String version, String messageType) {
        return Arguments.of(Named.of(name, factory), version, messageType);
    }

    /** One order whose only result has the given value type and OBX-5. */
    private static MessageHandler read(Supplier<MessageHandler> factory, String version, String messageType,
                                       String valueType, String value) throws Exception {
        MessageHandler handler = factory.get();
        handler.init(String.join("\r\n",
                "MSH|^~\\&|SYNTHETIC|FAKELAB|CARLOS|TEST|20260310080000||" + messageType + "|LINES|P|" + version,
                "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                "ORC|RE||TEST1",
                "OBR|1|TEST1|TEST1|CHEM^Synthetic panel^CHEM|||20260310080000",
                "OBX|1|" + valueType + "|QANA^Sodium^Sodium||" + value + "|mmol/L|136-145|L|||F|||20260310080000",
                ""));
        assertThat(handler.getOBXCount(0)).isEqualTo(1);
        return handler;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void shouldReturnEveryLineInOrder_whenATextResultRepeats(
            Supplier<MessageHandler> factory, String version, String messageType) throws Exception {
        for (String valueType : new String[] {"TX", "FT", "ST"}) {
            MessageHandler handler = read(factory, version, messageType, valueType,
                    "Low sodium~ repeat within 24 h ~FAKE call the laboratory");

            assertThat(handler.getOBXResult(0, 0)).as(valueType)
                    .isEqualTo("Low sodium<br />repeat within 24 h<br />FAKE call the laboratory");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void shouldKeepBlankLinesOnlyBetweenText_whenSomeRepetitionsAreEmpty(
            Supplier<MessageHandler> factory, String version, String messageType) throws Exception {
        assertThat(read(factory, version, messageType, "TX", "Low sodium~~repeat within 24 h").getOBXResult(0, 0))
                .isEqualTo("Low sodium<br /><br />repeat within 24 h");
        assertThat(read(factory, version, messageType, "TX", "~Low sodium~~").getOBXResult(0, 0))
                .isEqualTo("Low sodium");
        assertThat(read(factory, version, messageType, "TX", "~~").getOBXResult(0, 0)).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void shouldReturnTheValueUnchanged_whenItIsSentOnce(
            Supplier<MessageHandler> factory, String version, String messageType) throws Exception {
        assertThat(read(factory, version, messageType, "TX", " Low sodium ").getOBXResult(0, 0).trim())
                .isEqualTo("Low sodium");
        assertThat(read(factory, version, messageType, "NM", "131").getOBXResult(0, 0)).isEqualTo("131");
        assertThat(read(factory, version, messageType, "TX", "").getOBXResult(0, 0)).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void shouldKeepTheFirstValue_whenANumberRepeats(
            Supplier<MessageHandler> factory, String version, String messageType) throws Exception {
        assertThat(read(factory, version, messageType, "NM", "131~132").getOBXResult(0, 0)).isEqualTo("131");
    }

    /** The PDF decoder reads this value for some feeds, so nothing may be added to it. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("documentParsers")
    void shouldLeaveTheDocumentUntouched_whenAnEmbeddedDocumentRepeats(
            Supplier<MessageHandler> factory, String version, String messageType) throws Exception {
        String document = "^TEXT^PDF^Base64^" + PDF_BASE64;
        String once = read(factory, version, messageType, "ED", document).getOBXResult(0, 0);

        MessageHandler repeated = read(factory, version, messageType, "ED", document + "~^TEXT^PDF^Base64^RkFLRQ==");

        assertThat(repeated.getOBXResult(0, 0)).isEqualTo(once);
        assertThat(repeated.getOBXEmbeddedDocumentData(0, 0)).doesNotContain("<br />").doesNotContain("RkFLRQ==");
    }
}
