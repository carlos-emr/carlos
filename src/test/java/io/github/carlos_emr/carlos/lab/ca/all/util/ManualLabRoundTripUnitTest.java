/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.util;

import ca.uhn.hl7v2.parser.PipeParser;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MDSHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What staff type into the Create Lab form is written as an HL7 message and read back by the parser of
 * that lab type for the report, the inbox and the measurements. Text must survive that round trip.
 */
@Tag("unit")
@Tag("lab")
@DisplayName("Manually entered labs, read back by their own parser")
class ManualLabRoundTripUnitTest extends CarlosUnitTestBase {

    private static final String SEPARATORS = "a|b~c&d^e\\f";

    @BeforeEach
    void registerDynacareHistoryLookup() {
        // The GDML parser merges earlier deliveries of the accession; there are none here.
        createAndRegisterMock(Hl7TextInfoDao.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "GDML", "MDS"})
    void shouldKeepEachCollectionTime_whenRepeatedResultsCrossMidnight(String type) throws Exception {
        LabTest first = labTest("FU PROTEIN", "4.25", "mg/L", "A", "Morning sample");
        LabTest second = labTest("FU PROTEIN", "2.75", "mg/L", "N", "Overnight sample");
        first.setDate(java.sql.Timestamp.valueOf("2026-09-18 08:05:00"));
        second.setDate(java.sql.Timestamp.valueOf("2026-09-19 00:15:00"));

        MessageHandler report = readBack(lab(type, first, second));
        // MDS writes separate orders. CML and GDML share one OBR across both results.
        int order = "MDS".equals(type) ? 1 : 0;
        int result = "MDS".equals(type) ? 0 : 1;
        assertThat(resultCount(report)).isEqualTo(2);
        assertThat(report.getOBXResult(0, 0)).isEqualTo("4.25");
        assertThat(report.getTimeStamp(0, 0)).startsWith("2026-09-18 08:05");
        assertThat(report.getOBXResult(order, result)).isEqualTo("2.75");
        assertThat(report.getTimeStamp(order, result)).startsWith("2026-09-19 00:15");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "GDML"})
    void shouldInheritSharedTime_whenResultHasNoObservationTime(String type) throws Exception {
        LabTest first = labTest("Protein", "4.25", "mg/L", "A", null);
        LabTest second = labTest("Protein", "2.75", "mg/L", "N", null);
        first.setDate(java.sql.Timestamp.valueOf("2026-09-18 08:05:00"));
        second.setDate(null);

        MessageHandler report = readBack(lab(type, first, second));
        assertThat(report.getTimeStamp(0, 1)).startsWith("2026-09-18 08:05");
    }

    @Test
    void shouldKeepCmlTimePrecisionAndRejectInvalidDates_withoutChangingRevisionTime() throws Exception {
        var parser = new CMLHandler();
        parser.init(String.join("\r", "MSH|^~\\&|Reports|CML|||202609191300||ORU^R01|FAKE|P|2.3",
                "PID|1||||FAKE^Patient", "ORC|RE",
                "OBR|1|||Panel|||20260918080500|||||||||||||||20260919123000",
                "OBX|1|NM|7941||4.25|mg/L|||||F|||20260918080500",
                "OBX|2|NM|7941||2.75|mg/L|||||F|||20260230001500",
                "OBX|3|NM|7941||2.05|mg/L|||||F|||20260919",
                "OBX|4|NM|7941||2.10|mg/L|||||F|||20260919101530.1234-0700"));

        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2026-09-18 08:05:00");
        assertThat(parser.getTimeStamp(0, 1)).isEmpty();
        assertThat(parser.getTimeStamp(0, 2)).isEqualTo("2026-09-19");
        assertThat(parser.getTimeStamp(0, 3)).isEqualTo(ObservationTime.display("20260919101530.1234-0700"));
        assertThat(parser.getRevisionTimestamp(0, 1)).isEqualTo("20260919123000");
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', textBlock = """
            CML,  "10^5 CFU",      "x10^9/L",  "BP 120/80 | repeat in 1 week"
            GDML, "10^5 CFU",      "x10^9/L",  "BP 120/80 | repeat in 1 week"
            MDS,  "10^5 CFU",      "x10^9/L",  "BP 120/80 | repeat in 1 week"
            CML,  "5 ~ 10",        "10^9/L",   "Sample ~3 h after meal & rest"
            GDML, "5 ~ 10",        "10^9/L",   "Sample ~3 h after meal & rest"
            MDS,  "5 ~ 10",        "10^9/L",   "Sample ~3 h after meal & rest"
            CML,  "1:320 & 1:640", "a|b~c&d",  "C:\\F\\S and \\.br\\x"
            MDS,  "1:320 & 1:640", "a|b~c&d",  "C:\\F\\S and \\.br\\x"
            CML,  "a|b~c&d",       "a\\b",     "a|b~c&d^e\\f"
            GDML, "a|b~c&d",       "a\\b",     "a|b~c&d^e\\f"
            MDS,  "a|b~c&d",       "a\\b",     "a|b~c&d^e\\f"
            CML,  "\\Xray|2^3\\",   "\\Z~1\\",   "Scan on \\\\srv\\Cardio | repeat ECG, then see \\scan"
            GDML, "\\Xray|2^3\\",   "\\Z~1\\",   "Scan on \\\\srv\\Cardio | repeat ECG, then see \\scan"
            MDS,  "\\Xray|2^3\\",   "\\Z~1\\",   "Scan on \\\\srv\\Cardio | repeat ECG, then see \\scan"
            """)
    void shouldKeepValueUnitAndNote_withHl7SeparatorCharacters(String type, String value, String unit, String note)
            throws Exception {
        LabTest test = labTest("Urine culture", value, unit, "A", note);

        MessageHandler report = readBack(lab(type, test, labTest("Sodium", "140", "mmol/L", "N", null)));

        assertThat(resultCount(report)).isEqualTo(2);
        assertThat(report.getOBXResult(0, 0)).isEqualTo(value);
        assertThat(report.getOBXUnits(0, 0)).isEqualTo(unit);
        assertThat(report.getOBXAbnormalFlag(0, 0)).isEqualTo("A");
        assertThat(report.getOBXCommentCount(0, 0)).isEqualTo(1);
        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("CML".equals(type) ? "NOTE: " + note : note);
    }

    @Test
    void shouldReportAnInvalidMessage_whenCmlHeaderIsTruncated() {
        var parser = new CMLHandler();
        assertThatThrownBy(() -> parser.init("MSH")).isInstanceOf(ca.uhn.hl7v2.HL7Exception.class);
    }

    @Test
    void shouldKeepPatientAndOrderNotesSeparate_whenCmlCommentsHaveBlankRepetitions() throws Exception {
        var parser = new CMLHandler();
        parser.init(String.join("\r", "MSH|^~\\&|Reports|CML|||202603101200||ORU^R01|FAKE|P|2.3",
                "PID|1||||FAKE^Patient", "NTE|1||Fasting~~sample\\.br\\taken", "NTE|2|L|",
                "ORC|RE", "OBR|1|||Panel", "NTE|1||Repeat\\.br\\today", "NTE|2|\\.br\\",
                "OBX|1|NM|Sodium||140|mmol/L|||||F", "NTE|1||"));
        assertThat(parser.getNteForPID()).isEqualTo("Fasting\nsample<br />taken");
        assertThat(parser.getOBRCommentCount(0)).isEqualTo(2);
        assertThat(parser.getOBRComment(0, 0)).isEqualTo("Repeat<br />today");
        assertThat(parser.getOBRComment(0, 1)).isEmpty();
        assertThat(parser.getOBXCommentCount(0, 0)).isZero();
    }

    @ParameterizedTest
    @ValueSource(chars = {'|', ';', '/'})
    void shouldDistinguishFormattingFromLiteralText_whenCmlNotesContainBoth(char separator) throws Exception {
        String body = CMLLabHL7Generator.generate(lab("CML", labTest("Sodium", "140", "mM", "N", "a\\.br\\b")));
        var parser = new CMLHandler();
        parser.init(body.replace('|', separator).replace("NOTE: ", "NOTE: line\\.br\\two~"));
        assertThat(parser.getOBXComment(0, 0, 0)).isEqualTo("NOTE: line<br />two\na\\.br\\b");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "GDML", "MDS"})
    void shouldKeepNamesCodesAndIdentifiers_withHl7SeparatorCharacters(String type) throws Exception {
        LabTest test = labTest("Gram " + SEPARATORS, "seen", "", "A", null);
        test.setCode("C" + SEPARATORS);
        test.setDescription("Stain " + SEPARATORS);
        test.setRefRangeText("< " + SEPARATORS);
        Lab lab = lab(type, test);
        lab.setLastName("FAKE-" + SEPARATORS);
        lab.setFirstName("Pat " + SEPARATORS);
        lab.setAccession("ACC" + SEPARATORS);
        lab.setPhone("555-0100 | 2");
        lab.setBillingNo("B" + SEPARATORS);
        lab.setProviderLastName("FAKE-DOC " + SEPARATORS);
        lab.setCc("123|4,Fay & Co,FAKE^COPY");

        MessageHandler report = readBack(lab);

        assertThat(resultCount(report)).isEqualTo(1);
        assertThat(report.getOBXName(0, 0)).isEqualToIgnoringCase("Gram " + SEPARATORS);
        assertThat(report.getOBXIdentifier(0, 0)).contains("C" + SEPARATORS);
        assertThat(report.getOBXReferenceRange(0, 0)).contains("< " + SEPARATORS);
        assertThat(report.getLastName()).isEqualToIgnoringCase("FAKE-" + SEPARATORS);
        assertThat(report.getFirstName()).isEqualToIgnoringCase("Pat " + SEPARATORS);
        assertThat(report.getSex()).isEqualTo("F");
        assertThat(report.getHealthNum()).isEqualTo("9999999999");
        assertThat(report.getHomePhone()).isEqualTo("555-0100 | 2");
        assertThat(report.getAccessionNum()).isEqualTo("ACC" + SEPARATORS);
        assertThat(report.getDocNums()).contains("B" + SEPARATORS);
        assertThat(report.getDocName().toUpperCase(Locale.ROOT))
                .contains("FAKE-DOC " + SEPARATORS.toUpperCase(Locale.ROOT));
        assertThat(report.getCCDocs().toUpperCase(Locale.ROOT)).contains("FAKE^COPY");
        // The report lists a result under its heading only when both name the same section.
        assertThat(report.getHeaders()).contains(report.getObservationHeader(0, 0));
    }

    @Test
    void shouldOnlyRenderWireBreaks_whenCmlNoteAlsoContainsLiteralBackslashes() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol/L", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("FAKE-NOTE", "\\E\\.br\\E\\ then \\F\\\\.br\\next~second\\.br\\line");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: \\.br\\ then |<br />next\nsecond<br />line");
    }

    @Test
    void shouldPreserveTheWholeNote_whenTheFieldSeparatorOccursInRenderedMarkup() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("FAKE-NOTE", "First\\.br\\Repeat today").replace('|', '/');
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: First<br />Repeat today");
    }

    @Test
    void shouldDecodeEachRepetition_whenThePreviousEscapeIsUnfinished() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("FAKE-NOTE", "First\\.br~Next\\.br\\line");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: First\\.br\nNext<br />line");
    }

    @Test
    void shouldKeepLaterBreaks_whenAnUnknownEscapePrecedesThem() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("FAKE-NOTE", "A\\oops\\.br\\B\\Q\\.br\\C\\H\\bold\\N\\\\.br\\D");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0))
                .isEqualTo("NOTE: Aoops<br />BQ<br />C\\H\\bold\\N\\<br />D");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Calcium", "Magnesium", "Zinc"})
    void shouldKeepTheNextBreak_whenAnUnknownEscapeIsFollowedByOrdinaryText(String testName) throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("FAKE-NOTE", "A\\Q\\" + testName + " 5\\.br\\10 days");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: AQ" + testName + " 5<br />10 days");
    }

    @Test
    void shouldKeepAFlagBeforeTheBreak_whenItFollowsAClosedUnknownEscape() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab).replace("FAKE-NOTE", "A\\Q\\F\\.br\\10 days");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: AQF<br />10 days");
    }

    @Test
    void shouldPreserveUnits_whenAStrayBackslashPrecedesACompleteEscape() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("FAKE-NOTE", "Previous results\\.br\\CRP 5 mg\\L, WBC 4.2 x 10\\S\\9/L");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0))
                .isEqualTo("NOTE: Previous results<br />CRP 5 mgL, WBC 4.2 x 10^9/L");
    }

    @Test
    void shouldSkipEmptyRepetitions_whenCmlNotesContainAdditionalSeparators() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol", "N", "FAKE-NOTE"));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("NOTE: FAKE-NOTE", "~First~~Next\\.br\\line~");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("First\nNext<br />line");
    }

    @Test
    void shouldKeepPatientAndOrderNotes_whenCmlContainsOtherOrUnfinishedEscapes() throws Exception {
        Lab lab = lab("CML", labTest("Sodium", "140", "mmol/L", "N", null));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("\nORC|", "\nNTE|1|L|First\\.br\\line\nNTE|2|L|\nNTE|3|L|Next\\.sp\\part\\.br\\end\nORC|")
                .replace("\nOBX|", "\nNTE|1|L|Unfinished\\.br\nOBX|");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getNteForPID()).isEqualTo("First<br />line\nNext\\.sp\\part<br />end");
        assertThat(report.getOBRComment(0, 0)).isEqualTo("Unfinished\\.br");
        assertThat(report.getOBXCommentCount(0, 0)).isZero();
    }

    @Test
    void shouldDistinguishCmlFormattingFromLiteralEscapesInRepeatedNotes() throws Exception {
        Lab lab = lab("CML", labTest("Potassium", "6.9", "mmol/L", "A", "literal \\.br\\"),
                labTest("Sodium", "140", "mmol/L", "N", null));
        String message = CMLLabHL7Generator.generate(lab)
                .replace("NOTE: literal", "first\\.br\\second~NULL~NOTE: literal");
        CMLHandler report = new CMLHandler();
        report.init(message);
        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("first<br />second\nNULL\nNOTE: literal \\.br\\");
    }

    @Test
    void shouldDistinguishCmlBreakCommands_fromEscapedTextAcrossNoteRepetitions() throws Exception {
        Lab source = lab("CML", labTest("Potassium", "6.9", "mmol/L", "A", "First\\.br\\line"));
        String message = CMLLabHL7Generator.generate(source)
                .replace("\nORC|", "\nNTE|1|L|Patient\\.br\\note\nORC|")
                .replace("\nOBX|", "\nNTE|1|L|Order~note\nOBX|")
                .replace("line", "line~~Next\\.br\\last");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getNteForPID()).isEqualTo("Patient<br />note");
        assertThat(report.getOBRComment(0, 0)).isEqualTo("Order\nnote");
        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: First\\.br\\line\nNext<br />last");
    }

    @ParameterizedTest
    @CsvSource({"|,\\,&", "|,\\,/", "/,\\,&", "|,$,/", "!,/,&"})
    void shouldDistinguishCmlBreakCommands_fromEscapedTextAcrossNoteRepetitions(
            char field, char escape, char subcomponent) throws Exception {
        Lab source = lab("CML", labTest("Potassium", "6.9", "mmol", "A", "First\\.br\\line"));
        String message = CMLLabHL7Generator.generate(source)
                .replace("\nORC|", "\nNTE|1|L|Patient\\.br\\note\nORC|")
                .replace("\nOBX|", "\nNTE|1|L|Order~note\nOBX|")
                .replace("line", "line~~Next\\.br\\last\\T\\end")
                .replace('|', field).replace('\\', escape).replace('&', subcomponent);
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getNteForPID()).isEqualTo("Patient<br />note");
        assertThat(report.getOBRComment(0, 0)).isEqualTo("Order\nnote");
        assertThat(report.getOBXComment(0, 0, 0))
                .isEqualTo("NOTE: First" + escape + ".br" + escape + "line\nNext<br />last" + subcomponent + "end");
    }

    @Test
    void shouldKeepLiteralBackslashes_whenCmlDeclaresAnotherEscapeCharacter() throws Exception {
        Lab source = lab("CML", labTest("Potassium", "6.9", "mmol/L", "A", "First"));
        String message = CMLLabHL7Generator.generate(source)
                .replace("^~\\&", "^~!&")
                .replace("First", "First\\.br\\line!.br!next");
        CMLHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: First\\.br\\line<br />next");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void shouldKeepResultAndEveryNoteLine_whenCmlNoteHasSeveralLines(String lineBreak) throws Exception {
        String note = "Phoned in 09:10" + lineBreak + "Repeat today | fasting" + lineBreak;

        MessageHandler report = readBack(lab("CML", labTest("Potassium", "6.9", "mmol/L", "A", note),
                labTest("Sodium", "140", "mmol/L", "N", "PID and MSH" + lineBreak + "MSH|^~")));

        assertThat(resultCount(report)).isEqualTo(2);
        assertThat(report.getOBXResult(0, 0)).isEqualTo("6.9");
        assertThat(report.isOBXAbnormal(0, 0)).isTrue();
        assertThat(comments(report, 0, 0)).containsExactly("NOTE: Phoned in 09:10", "Repeat today | fasting");
        assertThat(report.getOBXResult(0, 1)).isEqualTo("140");
        assertThat(comments(report, 0, 1)).containsExactly("NOTE: PID and MSH", "MSH|^~");
        assertThat(report.getAccessionNum()).isEqualTo("ACC77");
        assertThat(report.getOrderStatus()).isEqualTo("F");
    }

    @ParameterizedTest
    @ValueSource(chars = {'^', '>', '/'})
    void shouldDistinguishBreaksFromLiteralBackslashes_whenBothAppearInACmlNote(char component) throws Exception {
        String message = CMLLabHL7Generator.generate(lab("CML",
                labTest("Potassium", "6.9", "mg", "A", "literal \\.br\\ then BREAKnext")));
        String wire = message.replace('^', component).replace("BREAKnext", "\\.br\\next~another\\.br\\line");
        CMLHandler report = new CMLHandler();
        report.init(wire);

        assertThat(report.getOBXResult(0, 0)).isEqualTo("6.9");
        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("NOTE: literal \\.br\\ then <br />next\nanother<br />line");
        var original = PipeParser.getInstanceWithNoValidation().parse(wire.replace("\n", "\r\n"));
        assertThat(report.getOBXSegment(0, 0).getMessage().encode()).isEqualTo(original.encode());
    }

    @Test
    void shouldExpandOnlyWireBreaks_whenCmlNoteAlsoContainsLiteralEscapesAndRepetitions() throws Exception {
        Lab lab = lab("CML", labTest("Potassium", "4.1", "mmol/L", "N", "First line"));
        String message = CMLLabHL7Generator.generate(lab).replace("NOTE: First line",
                "First\\.br\\Second~Literal \\E\\.br\\E\\ and \\F\\ $5");

        MessageHandler report = new CMLHandler();
        report.init(message);

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("First<br />Second\nLiteral \\.br\\ and | $5");
    }

    @Test
    void shouldKeepResultAndEveryNoteLine_whenGdmlNoteHasSeveralLines() throws Exception {
        MessageHandler report = readBack(lab("GDML",
                labTest("Potassium", "6.9", "mmol/L", "A", "Phoned in 09:10\r\n\r\nRepeat today")));

        assertThat(resultCount(report)).isEqualTo(1);
        assertThat(report.getOBXResult(0, 0)).isEqualTo("6.9");
        assertThat(report.isOBXAbnormal(0, 0)).isTrue();
        assertThat(comments(report, 0, 0)).containsExactly("Phoned in 09:10", "", "Repeat today");
    }

    @Test
    void shouldKeepResultAndEveryNoteLine_whenMdsNoteHasSeveralLines() throws Exception {
        MessageHandler report = readBack(lab("MDS",
                labTest("Potassium", "6.9", "mmol/L", "A", "Phoned in 09:10\r\nRepeat today")));

        assertThat(resultCount(report)).isEqualTo(1);
        assertThat(report.getOBXResult(0, 0)).isEqualTo("6.9");
        assertThat(report.isOBXAbnormal(0, 0)).isTrue();
        // The MDS parser joins the lines of a note itself, with the marker the report shows as a line break.
        assertThat(comments(report, 0, 0)).containsExactly("Phoned in 09:10<br />Repeat today");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "GDML", "MDS"})
    void shouldAddNoComment_whenNoteHoldsOnlyBlankLines(String type) throws Exception {
        MessageHandler report = readBack(lab(type, labTest("Potassium", "4.1", "mmol/L", "N", " \r\n\r\n")));

        assertThat(resultCount(report)).isEqualTo(1);
        assertThat(comments(report, 0, 0)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"CML,''", "GDML,''", "MDS,''", "CML,", "GDML,", "MDS,", "CML,N", "GDML,N", "GDML,A"})
    void shouldShowOnlyTheFlagThatWasChosen_forEveryLabType(String type, String flag) throws Exception {
        LabTest potassium = labTest("Potassium", "7.1", "mmol/L", flag, null);
        potassium.setRefRangeLow("3.5");
        potassium.setRefRangeHigh("5.0");

        MessageHandler report = readBack(lab(type, potassium));

        // N means that somebody judged the result to be normal; "None" on the form does not say so.
        assertThat(report.getOBXAbnormalFlag(0, 0)).isEqualTo(flag == null ? "" : flag);
        assertThat(report.isOBXAbnormal(0, 0)).isEqualTo("A".equals(flag));
    }

    private static List<String> comments(MessageHandler report, int order, int result) {
        return IntStream.range(0, report.getOBXCommentCount(order, result))
                .mapToObj(k -> report.getOBXComment(order, result, k)).toList();
    }

    private static Lab lab(String type, LabTest... tests) {
        Lab lab = new Lab();
        lab.setLabName(type);
        lab.setAccession("ACC77");
        lab.setLabReqDate(new Date(1_790_000_000_000L));
        lab.setLastName("FAKE-ROUNDTRIP");
        lab.setFirstName("Pat");
        lab.setHin("9999999999");
        lab.setSex("F");
        lab.setDob(new Date(315_600_000_000L));
        lab.setPhone("555-0100");
        lab.setBillingNo("99999");
        lab.setProviderLastName("FAKE-DOC");
        lab.setProviderFirstName("Fay");
        lab.setTests(new ArrayList<>(List.of(tests)));
        return lab;
    }

    private static LabTest labTest(String name, String value, String unit, String flag, String notes) {
        LabTest test = new LabTest();
        test.setDate(new Date(1_790_000_000_000L));
        test.setName(name);
        test.setCodeType("ST");
        test.setCode("TC" + name.length());
        test.setCodeValue(value);
        test.setCodeUnit(unit);
        test.setFlag(flag);
        test.setStat("F");
        test.setNotes(notes);
        return test;
    }

    private static MessageHandler readBack(Lab lab) throws Exception {
        MessageHandler parser;
        String message;
        switch (lab.getLabName()) {
            case "GDML" -> {
                parser = new GDMLHandler();
                message = GDMLLabHL7Generator.generate(lab);
            }
            case "MDS" -> {
                parser = new MDSHandler();
                message = MDSLabHL7Generator.generate(lab);
            }
            default -> {
                parser = new CMLHandler();
                message = CMLLabHL7Generator.generate(lab);
            }
        }
        parser.init(message);
        return parser;
    }

    private static int resultCount(MessageHandler report) {
        int count = 0;
        for (int i = 0; i < report.getOBRCount(); i++) {
            count += report.getOBXCount(i);
        }
        return count;
    }
}
