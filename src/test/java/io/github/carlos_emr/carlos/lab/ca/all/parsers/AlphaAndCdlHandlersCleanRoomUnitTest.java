/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.uhn.hl7v2.HL7Exception;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Clean-room unit tests for Batch 8b1 {@link AlphaHandler} (HL7 v2.2 & v2.3) and
 * {@link CDLHandler} (HL7 v2.3).
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("lab")
@Tag("hl7")
@DisplayName("Batch 8b1 AlphaHandler and CDLHandler clean-room tests")
class AlphaAndCdlHandlersCleanRoomUnitTest {

    @Test
    @DisplayName("AlphaHandler handles HL7 v2.2 FORM suppression, OBR-25 deleted headers, OBX-7 comments, and pending order status")
    void shouldParseHl7V22Features_inAlphaHandler() throws Exception {
        String v22 = String.join("\n",
                "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKEV22|P|2.2",
                "PID|1||FAKE-CLI-22||FAKE-DOE^FAKE-JANE||19850102|F",
                "OBR|1|PL1|ACC-V22-1|100^HEMATOLOGY||20261015070000|20261015073000||||||||||||||||||P",
                "OBX|1|NM|CBC-HGB^Hemoglobin^HGB Long||140|g/L|^120-160~Extra comment 1~Extra comment 2|N|||F",
                "OBX|2|FT|CBC^CBC Form^CBC Form Long^^^FORM||Formatted block||||||F",
                "OBX|3|CE|CODE^Coded Entry^Code Long||POS||||||F",
                "OBX|4|NM|PLT^Platelets^Platelets Long||250|10*9/L|^150-400|N|||C",
                "OBR|2|PL2|ACC-V22-2|200^DELETED_HDR||20261015070000|20261015073500||||||||||||||||||F&D",
                "OBX|1|ST|DEL1||||||N|||F",
                "OBR|3|PL3|ACC-V22-3|300^CHEMISTRY||20261015070000|20261015074000||||||||||||||||||F",
                "OBX|1|NM|NA^Sodium^Serum Sodium||141|mmol/L|^135-145|N|||F") + "\n";

        AlphaHandler handler = new AlphaHandler();
        handler.init(v22);

        assertThat(handler.getMsgType()).isEqualTo("ALPHA");
        assertThat(handler.getVersion()).isEqualTo("2.2");
        assertThat(handler.getClientRef()).isEqualTo("FAKE-CLI-22");
        assertThat(handler.getAccessionNum()).isEqualTo("ACC-V22-1");
        assertThat(handler.getOBRCount()).isEqualTo(3);
        assertThat(handler.getHeaders()).containsExactly("HEMATOLOGY", "CHEMISTRY");
        assertThat(handler.getOrderStatus()).isEqualTo("P");
        assertThat(handler.getRequestDate(0)).isEqualTo("2026-10-15 07:00:00");
        assertThat(handler.getTimeStamp(0, 0)).isEqualTo("2026-10-15 07:30:00");
        assertThat(handler.getServiceDate()).isEqualTo("2026-10-15 07:30:00");

        // FORM sibling suppresses CBC-HGB (identifier contains "CBC") name & long name; CE suppressed; PLT kept
        assertThat(handler.getOBXName(0, 0)).isEmpty();
        assertThat(handler.getOBXNameLong(0, 0)).isEmpty();
        assertThat(handler.getOBXNameLong(0, 1)).isEqualTo("CBC Form Long");
        assertThat(handler.getOBXName(0, 2)).isEmpty();
        assertThat(handler.getOBXNameLong(0, 2)).isEmpty();
        assertThat(handler.getOBXName(0, 3)).isEqualTo("Platelets");
        assertThat(handler.getOBXNameLong(0, 3)).isEqualTo("Platelets Long");

        // v2.2 OBX-7 extra repetitions as comments & ref range component 2
        assertThat(handler.getOBXReferenceRange(0, 0)).isEqualTo("120-160");
        assertThat(handler.getOBXCommentCount(0, 0)).isEqualTo(2);
        assertThat(handler.getOBXComment(0, 0, 0)).isEqualTo("Extra comment 1");
        assertThat(handler.getOBXComment(0, 0, 1)).isEqualTo("Extra comment 2");
        assertThat(handler.getNteForPID()).isEmpty();

        // Single placeholder OBX with null OBX-3.2 returns count 0
        assertThat(handler.getOBXCount(1)).isZero();

        // Pending order status -> no +100/+150 offset (4 F/C in OBR 0 + 1 F in OBR 2 = 5)
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("AlphaHandler handles HL7 v2.3 NTE subcomponent comments, patient NTE, +100 final offset, and bounds safety")
    void shouldParseHl7V23CommentsAndFinalOffsets_inAlphaHandler() throws Exception {
        String v23 = String.join("\r",
                "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKEV23|P|2.3",
                "PID|1||FAKE-CLI-23||FAKE-DOE^FAKE-JANE||19850102|F",
                "NTE|1||FAKE patient note",
                "OBR|1|PL1|ACC-V23-1|CHEM^Chemistry^^CHEMISTRY||20261015090000|||||||||||||||||||CHEM|F",
                "OBX|1|NM|GLU^Glucose^Glucose Long||5.4|mmol/L|^3.6-6.0|N|||F",
                "NTE|1||Part one&Part two") + "\r";

        AlphaHandler handler = new AlphaHandler();
        handler.init(v23);

        assertThat(handler.getVersion()).isEqualTo("2.3");
        assertThat(handler.getServiceDate()).isEqualTo("2026-10-15 08:00:00");
        assertThat(handler.getNteForPID()).isEqualTo("FAKE patient note");
        assertThat(handler.getOBXNameLong(0, 0)).isEqualTo("Glucose Long");
        assertThat(handler.getOBXCommentCount(0, 0)).isEqualTo(1);
        assertThat(handler.getOBXComment(0, 0, 0)).isEqualTo("Part one Part two");
        assertThat(handler.getOrderStatus()).isEqualTo("F");
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(101);
        assertThat(handler.getOBXSegment(9, 9)).isNull();
        assertThat(handler.getObxSetId(9, 9)).isEmpty();
    }

    @Test
    @DisplayName("CDLHandler parses OBX-4 headers, OBX-3 subcomponent &, NTE placeholders, and PV1/PID fields")
    void shouldParseAllCdlFieldsAndEdgeCases() throws Exception {
        String cdl = String.join("\r",
                "MSH|^~\\&|CDL-LAB|FAC|CARLOS|CLINIC|20261015103000||ORU^R01|FAKECDL2|P|2.3",
                "PID|1||FAKE-CLI-9||FAKE-SMITH^FAKE-ALEX||19800510|M|||||416-555-0100~416-555-0101|905-555-0200|||||9876543210",
                "PV1|1|O|||||DOC1^FAKE-LAST^FAKE-FIRST||DOC2^FAKE-CCLAST^FAKE-CCFIRST||||||||||ACC-999|||||||||||||||||||||||||20261015100000",
                "OBR|1|PL1|ACC-999|PNL^Biochemistry Panel||20261015080000|20261015091500",
                "OBX|1|NM|GLU&SUB^Glucose^Glucose Long|CHEM^SUB1^SUB2|5.5|mmol/L|3.6-6.0|N|||F",
                "NTE|1||",
                "OBX|2|NM|K^Potassium^Serum K|CHEM^SUB1^SUB2|6.2|mmol/L|3.5-5.0|HH|||I",
                "NTE|1||Check hemolysis",
                "OBX|3|ST|NONAME|OTHER|FAKE value|u/L||N|||C",
                "OBX|4|ST|NOTHING|UNUSED||u/L||N|||C") + "\r";

        CDLHandler handler = new CDLHandler();
        handler.init(cdl);

        assertThat(handler.getMsgType()).isEqualTo("CDL");
        assertThat(handler.segmentNames).isNotNull();
        assertThat(handler.segmentNames.getNames()).isNotEmpty();
        assertThat(handler.getMsgDate()).isEqualTo("2026-10-15 09:15:00");
        assertThat(handler.getMsgPriority()).isEmpty();
        assertThat(handler.getOBRIdentifier(0)).isNull();
        assertThat(handler.getOBRCommentCount(0)).isZero();
        assertThat(handler.getOBRComment(0, 0)).isEmpty();
        assertThat(handler.getRequestDate(0)).isEqualTo("2026-10-15 08:00:00");
        assertThat(handler.getTimeStamp(0, 0)).isEqualTo("2026-10-15 09:15:00");
        assertThat(handler.getObservationHeader(0, 0)).isEqualTo("CHEM SUB1 SUB2");
        // A result without a name is shown under its code, so it needs its section; an empty row needs none.
        assertThat(handler.getHeaders()).containsExactly("CHEM SUB1 SUB2", "OTHER");
        assertThat(handler.getOBXIdentifier(0, 0)).isEqualTo("GLU&SUB");
        assertThat(handler.getOBXIdentifier(0, 1)).isEqualTo("K");
        assertThat(handler.getOBXNameLong(0, 0)).isEqualTo("Glucose Long");
        assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo("Final");
        assertThat(handler.getOBXResultStatus(0, 1)).isEqualTo("Pending");
        assertThat(handler.getOBXResultStatus(0, 2)).isEqualTo("C");
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(1);
        assertThat(handler.getOrderStatus()).isEqualTo("F");
        assertThat(handler.getOBXCommentCount(0, 0)).isZero();
        assertThat(handler.getOBXCommentCount(0, 1)).isEqualTo(1);
        assertThat(handler.getOBXComment(0, 1, 0)).isEqualTo("Check hemolysis");

        assertThat(handler.getDOB()).isEqualTo("1980-05-10");
        assertThat(handler.getAge()).isNotEqualTo("N/A");
        assertThat(handler.getHomePhone()).isEqualTo("416-555-0100, 416-555-0101");
        assertThat(handler.getWorkPhone()).isEqualTo("905-555-0200");
        assertThat(handler.getPatientLocation()).isEqualTo("CDL-LAB");
        assertThat(handler.getServiceDate()).as("the collection time, not the admission").isEqualTo("2026-10-15 09:15:00");
        assertThat(handler.getClientRef()).isEqualTo("DOC1");
        assertThat(handler.getDocName()).isEqualTo("FAKE-LAST,FAKE-FIRST");
        assertThat(handler.getCCDocs()).isEqualTo("FAKE-CCLAST,FAKE-CCFIRST");
        assertThat(handler.getDocNums()).containsExactly("DOC1");
        assertThat(handler.audit()).isEmpty();
        assertThat(handler.getFillerOrderNumber()).isEmpty();
        assertThat(handler.getNteForOBX(0, 0)).isEmpty();
        assertThat(handler.getNteForPID()).isEmpty();
        assertThat(handler.isTestResultBlocked(0, 0)).isFalse();
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            Sample leaked~Recollect today~Call lab                       | Sample leaked~Recollect today~Call lab                       | Sample leaked~Recollect today~Call lab
            Haemolysed ^ repeat sample ^ urgently                        | Haemolysed ^ repeat sample ^ urgently                        | Haemolysed repeat sample urgently
            Sodium&potassium&chloride invalid                            | Sodium&potassium&chloride invalid                            | Sodium potassium chloride invalid
            Do not use^sample leaked&badly~Recollect today^urgent        | Do not use^sample leaked&badly~Recollect today^urgent        | Do not use sample leaked badly~Recollect today urgent
            Do not use&recollect^urgent                                  | Do not use&recollect^urgent                                  | Do not use recollect urgent
            ^Recollect today                                             | ^Recollect today                                             | Recollect today
            ~~Recollect today                                            | Recollect today                                              | Recollect today
            Between 5\\S\\9 and 5\\T\\10                                  | Between 5^9 and 5&10                                         | Between 5^9 and 5&10
            Line one\\.br\\Line two                                      | Line one<br />Line two                                       | Line one<br />Line two
            """, delimiter = '|')
    @DisplayName("CDL and Alpha show every repetition, component and subcomponent of a result comment")
    void shouldShowTheWholeComment_forRepeatedAndUnescapedText(String sent, String cdlText, String alphaText)
            throws Exception {
        String message = String.join("\r",
                "MSH|^~\\&|LAB|FAC|CARLOS|CLINIC|20261015103000||ORU^R01|FAKENTE|P|2.3",
                "PID|1||FAKE-CLI-9||FAKE-SMITH^FAKE-ALEX||19800510|M",
                "OBR|1|PL1|ACC-9|PNL^Chemistry Panel||20261015080000|20261015091500",
                "OBX|1|NM|K^Potassium^Serum K||6.2|mmol/L|3.5-5.0|H|||F",
                "NTE|1||" + sent,
                "NTE|2||Second note") + "\r";
        CDLHandler cdl = new CDLHandler();
        cdl.init(message);
        AlphaHandler alpha = new AlphaHandler();
        alpha.init(message);

        // Each repetition is a line of its own; the table writes the line break as "~".
        assertThat(cdl.getOBXCommentCount(0, 0)).isEqualTo(2);
        assertThat(cdl.getOBXComment(0, 0, 0)).isEqualTo(cdlText.replace('~', '\n'));
        assertThat(cdl.getOBXComment(0, 0, 1)).isEqualTo("Second note");
        assertThat(alpha.getOBXCommentCount(0, 0)).isEqualTo(2);
        assertThat(alpha.getOBXComment(0, 0, 0)).isEqualTo(alphaText.replace('~', '\n'));
        assertThat(alpha.getOBXComment(0, 0, 1)).isEqualTo("Second note");
    }

    @ParameterizedTest
    @CsvSource({"1980,1980", "198000,1980", "198005,1980-05", "19800510,1980-05-10", "19800510093000-0500,1980-05-10", "'\"\"',''", "'',''",
            // The patient search refuses a birth date it cannot read; left blank, it would not compare it.
            "1980-05-10,1980-05-10", "1980-05,1980-05", "10/05/1980,10/05/1980", "10-05-1980,10-05-1980", "19805,19805",
            "0000,0000", "' not known ',not known"})
    @DisplayName("CDLHandler shows the birth date as far as it was sent, and an age only for a whole one")
    void shouldShowThePartsOfTheBirthDate_thatWereSent(String sent, String shown) throws Exception {
        CDLHandler cdl = new CDLHandler();
        cdl.init(String.join("\r",
                "MSH|^~\\&|LAB|FAC|CARLOS|CLINIC|20261016103000||ORU^R01|FAKEBORN|P|2.3",
                "PID|1||FAKE-CLI-9||FAKE-SMITH^FAKE-ALEX||" + sent + "|M",
                "OBR|1|PL1|ACC-9|PNL^Chemistry Panel|||20261015091500",
                "OBX|1|NM|K^Potassium^Serum K||6.2|mmol/L|3.5-5.0|H|||F") + "\r");

        assertThat(cdl.getDOB()).isEqualTo(shown);
        if (shown.equals("1980-05-10")) {
            assertThat(cdl.getAge()).isNotEqualTo("N/A").isNotBlank();
        } else {
            assertThat(cdl.getAge()).isEqualTo("N/A");
        }
    }

    @ParameterizedTest
    @CsvSource({"20261014080000,20261015091500,20261013,2026-10-14 08:00:00", "'',20261015091500,20261013,2026-10-15 09:15:00",
            "unknown,202610150915,20261013,2026-10-15 09:15", "'','',20261013073000,2026-10-13 07:30:00",
            "'','',20261013,2026-10-13", "'','','',''"})
    @DisplayName("The date of a CDL report is the first collection time; the admission time only stands in for a missing one")
    void shouldDateTheReport_byTheFirstOrderWithACollectionTime(String first, String second, String admitted, String expected)
            throws Exception {
        CDLHandler cdl = new CDLHandler();
        cdl.init(String.join("\r",
                "MSH|^~\\&|LAB|FAC|CARLOS|CLINIC|20261016103000||ORU^R01|FAKEDATE|P|2.3",
                "PID|1||FAKE-CLI-9||FAKE-SMITH^FAKE-ALEX||19800510|M",
                "PV1|1|O" + "|".repeat(42) + admitted,
                "OBR|1|PL1|ACC-9|PNL^Chemistry Panel|||" + first,
                "OBX|1|NM|K^Potassium^Serum K||6.2|mmol/L|3.5-5.0|H|||F",
                "OBR|2|PL1|ACC-9|HEM^Haematology Panel|||" + second,
                "OBX|1|NM|HGB^Hemoglobin^Hemoglobin||140|g/L|120-160||||F") + "\r");

        assertThat(cdl.getServiceDate()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"'',0", "^,0", "~,0", "^&~,0", "^Recollect today,1", "~Recollect today,1", "&Recollect today,1"})
    @DisplayName("A single CDL comment is left out only when none of its parts has text")
    void shouldCountSingleCdlComment_whenAnyPartHasText(String sent, int expected) throws Exception {
        CDLHandler cdl = new CDLHandler();
        cdl.init(String.join("\r",
                "MSH|^~\\&|LAB|FAC|CARLOS|CLINIC|20261015103000||ORU^R01|FAKENTE|P|2.3",
                "PID|1||FAKE-CLI-9||FAKE-SMITH^FAKE-ALEX||19800510|M",
                "OBR|1|PL1|ACC-9|PNL^Chemistry Panel||20261015080000|20261015091500",
                "OBX|1|NM|K^Potassium^Serum K||6.2|mmol/L|3.5-5.0|H|||F",
                "NTE|1||" + sent) + "\r");

        assertThat(cdl.getOBXCommentCount(0, 0)).isEqualTo(expected);
        assertThat(cdl.getOBXComment(0, 0, 0)).isEqualTo(expected == 0 ? "" : sent.replace("~", ""));
    }

    @Test
    @DisplayName("Alpha v2.2 comments keep the text after an unescaped component separator")
    void shouldShowTheWholeComment_forAlphaV22() throws Exception {
        AlphaHandler alpha = new AlphaHandler();
        alpha.init(String.join("\r",
                "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKEV22|P|2.2",
                "PID|1||FAKE-CLI-22||FAKE-DOE^FAKE-JANE||19850102|F",
                "OBR|1|PL1|ACC-22|100^CHEMISTRY||20261015070000|20261015073000",
                "OBX|1|NM|K^Potassium^Serum K||6.2|mmol/L|^3.5-5.0~Haemolysed ^ repeat&today~Call lab|H|||F") + "\r");

        assertThat(alpha.getOBXReferenceRange(0, 0)).isEqualTo("3.5-5.0");
        assertThat(alpha.getOBXCommentCount(0, 0)).isEqualTo(2);
        assertThat(alpha.getOBXComment(0, 0, 0)).isEqualTo("Haemolysed repeat today");
        assertThat(alpha.getOBXComment(0, 0, 1)).isEqualTo("Call lab");
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            2.2 | FAKE specimen haemolysed           | FAKE please call today | FAKE specimen haemolysed<br />FAKE please call today
            2.3 | FAKE specimen haemolysed           | FAKE please call today | FAKE specimen haemolysed<br />FAKE please call today
            2.2 | ''                                 | FAKE please call today | FAKE please call today
            2.3 | ''                                 | FAKE please call today | FAKE please call today
            2.2 | FAKE one~FAKE two^part two~~A&B    | ''                     | FAKE one<br />FAKE two part two<br />A B
            2.3 | FAKE one~FAKE two^part two~~A&B    | ''                     | FAKE one<br />FAKE two part two<br />A B
            2.2 | FAKE one\\.br\\FAKE two            | FAKE three             | FAKE one<br />FAKE two<br />FAKE three
            2.3 | ''                                 | ''                     | ''
            """, delimiter = '|')
    @DisplayName("Alpha shows every note about the patient, each on a line of its own")
    void shouldShowEveryPatientNote_inBothAlphaVersions(String version, String first, String second, String expected)
            throws Exception {
        AlphaHandler alpha = new AlphaHandler();
        alpha.init(String.join("\r",
                "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKENOTE|P|" + version,
                "PID|1||FAKE-CLI-22||FAKE-DOE^FAKE-JANE||19850102|F",
                "NTE|1||" + first,
                "NTE|2||" + second,
                "OBR|1|PL1|ACC-22|100^CHEMISTRY^^CHEMISTRY||20261015070000|20261015073000",
                "OBX|1|NM|K^Potassium^Serum K||4.2|mmol/L|^3.5-5.0|N|||F") + "\r");

        assertThat(alpha.getNteForPID()).isEqualTo(expected);
        assertThat(alpha.getOBXCommentCount(0, 0)).as("a note about the patient is not one about the result").isZero();
    }

    @ParameterizedTest
    @CsvSource({"2.2,88.8,1", "2.3,88.8,1", "2.2,'',0", "2.3,'',0"})
    @DisplayName("Alpha counts the only result of a request when it has a value but no name")
    void shouldCountTheOnlyResult_whenItHasAValueWithoutAName(String version, String value, int expected) throws Exception {
        AlphaHandler alpha = new AlphaHandler();
        alpha.init(String.join("\r",
                "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKEONE|P|" + version,
                "PID|1||FAKE-CLI-22||FAKE-DOE^FAKE-JANE||19850102|F",
                "OBR|1|PL1|ACC-22|100^CHEMISTRY^^CHEMISTRY||20261015070000|20261015073000",
                "OBX|1|NM|ZQ7||" + value + "|U/L|^0-20|N|||F") + "\r");

        assertThat(alpha.getOBXCount(0)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"CBC^CBC Form^CBC Form Long^^^FORM,''", "CBC^CBC Form^CBC Form Long^^FORM,Neutrophils",
            "CBC^CBC Form^CBC Form Long,Neutrophils"})
    @DisplayName("Only an Alpha form marked in the sixth part of OBX-3 replaces the single results")
    void shouldLeaveOutTheSingleResult_whenTheFormCarriesItsMarker(String form, String expected) throws Exception {
        AlphaHandler alpha = new AlphaHandler();
        alpha.init(String.join("\r",
                "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKEFORM|P|2.2",
                "PID|1||FAKE-CLI-22||FAKE-DOE^FAKE-JANE||19850102|F",
                "OBR|1|PL1|ACC-22|100^HEMATOLOGY||20261015070000|20261015073000",
                "OBX|1|NM|CBC-NEU^Neutrophils^Neutrophils||0.4|10*9/L|^2.0-7.5|LL|||F",
                "OBX|2|FT|" + form + "||FAKE formatted block||||||F",
                "OBX|3|NM|PLT^Platelets^Platelets||250|10*9/L|^150-400|N|||F") + "\r");

        assertThat(alpha.getOBXName(0, 0)).isEqualTo(expected);
        assertThat(alpha.getOBXNameLong(0, 0)).isEqualTo(expected);
        assertThat(alpha.getOBXName(0, 1)).isEqualTo("CBC Form");
        assertThat(alpha.getOBXNameLong(0, 1)).isEqualTo(expected.isEmpty() ? "CBC Form Long" : "");
        assertThat(alpha.getOBXName(0, 2)).isEqualTo("Platelets");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.1", "2.3.1", "2.4", "2.5", "2.5.1", "2.6", "2.7", "2.8", "2.8.1"})
    @DisplayName("Neither reader accepts an HL7 version whose results it cannot find")
    void shouldRefuseTheMessage_whenItsVersionIsNotSupported(String version) {
        String message = "MSH|^~\\&|LAB|FAC|CARLOS|CLINIC|20261015103000||ORU^R01|FAKEVER|P|" + version + "\r"
                + "PID|1||FAKE-CLI-9||FAKE-SMITH^FAKE-ALEX||19800510|M\r"
                + "OBR|1|PL1|ACC-9|PNL^Chemistry Panel||20261015080000|20261015091500\r"
                + "OBX|1|NM|K^Potassium^Serum K||6.2|mmol/L|3.5-5.0|H|||F\r";

        for (DefaultGenericHandler reader : List.of(new AlphaHandler(), new CDLHandler())) {
            assertThatThrownBy(() -> reader.init(message)).as(reader.getMsgType()).isInstanceOf(HL7Exception.class)
                    .hasMessageNotContaining("FAKE");
        }
    }
}
