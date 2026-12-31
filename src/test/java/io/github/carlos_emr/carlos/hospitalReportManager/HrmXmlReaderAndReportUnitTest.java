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
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

/**
 * Unit tests for {@link HrmXmlReader}, {@link HRMReport}, {@link HRMReportParser},
 * and {@link HrmVersionOrdering}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("HRM XML reader, report extraction, and version ordering unit tests")
class HrmXmlReaderAndReportUnitTest {

    @Test
    void shouldDecodeBinaryReportAndHandlePartialDobAndStructuredAddress_whenParsingValidXml(@TempDir Path docDir)
            throws Exception {
        byte[] samplePayload = "FAKE-PDF-BYTES".getBytes(StandardCharsets.UTF_8);
        String base64 = Base64.getEncoder().encodeToString(samplePayload);

        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>   </cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>FAKE-OnlyLast</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:YearOnly>1985</cdsd:YearOnly></DateOfBirth>\n"
                + "      <Gender>M</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <Address addressType=\"R\">\n"
                + "        <cdsd:Structured>\n"
                + "          <cdsd:Line1>10 FAKE St</cdsd:Line1>\n"
                + "        </cdsd:Structured>\n"
                + "      </Address>\n"
                + "      <PhoneNumber phoneNumberType=\"R\">\n"
                + "        <cdsd:areaCode>613</cdsd:areaCode>\n"
                + "        <cdsd:number>5550199</cdsd:number>\n"
                + "        <cdsd:extension>42</cdsd:extension>\n"
                + "      </PhoneNumber>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Binary</Format>\n"
                + "      <FileExtensionAndVersion>.pdf</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:Media>" + base64 + "</cdsd:Media></Content>\n"
                + "      <Class>Consultant Report</Class>\n"
                + "      <EventDateTime><cdsd:DateTime>2026-01-15T10:00:00</cdsd:DateTime></EventDateTime>\n"
                + "      <SendingFacility>FBIN</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>RPT-BIN-1</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>uid-bin-1</MessageUniqueID>\n"
                + "      <DeliverToUserID>N87654321</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Recip</cdsd:FirstName><cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";

        Files.writeString(docDir.resolve("binary-report.xml"), xml, StandardCharsets.UTF_8);

        CarlosProperties props = mockDocDir(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);
            HRMReport report = HRMReportParser.parseReport(new LoggedInInfo(), "binary-report.xml");
            assertThat(report).isNotNull();
            assertThat(report.isBinary()).isTrue();
            assertThat(report.getBinaryContent()).isEqualTo(samplePayload);
            assertThat(report.getFirstReportTextContent()).isEqualTo(base64);
            assertThat(report.getDateOfBirthAsString()).isEmpty();
            assertThat(report.getLegalName()).isEqualTo("FAKE-OnlyLast");
            assertThat(report.getPrimaryAddress().addressLines()).containsExactly("10 FAKE St");
            assertThat(report.getPrimaryAddress().postalCode()).isEmpty();
            assertThat(report.getPrimaryPhoneNumber()).isEqualTo("613-5550199 ext. 42");
            assertThat(report.getDeliverToUserId()).isEqualTo("N87654321");
        }
    }

    @Test
    void shouldRecoverRelocatedBasenameFallBackToLatin1AndRejectEscapingSymlink_whenParsingFiles(@TempDir Path root)
            throws Exception {
        Path docDir = Files.createDirectories(root.resolve("docs"));
        Path outsideDir = Files.createDirectories(root.resolve("outside"));

        String latin1Xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>René</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>Côté</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1980-03-04</cdsd:FullDate></DateOfBirth>\n"
                + "      <Gender>M</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Text</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>Résumé clinique</cdsd:TextContent></Content>\n"
                + "      <Class>Medical Records Report</Class>\n"
                + "      <EventDateTime><cdsd:DateTime>2026-03-01T12:00:00</cdsd:DateTime></EventDateTime>\n"
                + "      <SendingFacility>FLAT</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>RPT-LATIN-1</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>uid-latin-1</MessageUniqueID>\n"
                + "      <DeliverToUserID>D123456</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Recip</cdsd:FirstName><cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";

        Files.write(docDir.resolve("relocated.xml"), latin1Xml.getBytes(StandardCharsets.ISO_8859_1));

        Path secretOutside = outsideDir.resolve("secret.xml");
        Files.writeString(secretOutside, latin1Xml, StandardCharsets.UTF_8);
        Path escapingSymlink = docDir.resolve("escape-link.xml");
        Files.createSymbolicLink(escapingSymlink, secretOutside);

        CarlosProperties props = mockDocDir(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);
            LoggedInInfo info = new LoggedInInfo();

            // Relocated legacy server path recovers basename inside DOCUMENT_DIR and decodes ISO-8859-1 cleanly
            HRMReport recovered = HRMReportParser.parseReport(info, "/legacy/var/hrm/relocated.xml");
            assertThat(recovered).isNotNull();
            assertThat(recovered.getLegalFirstName()).isEqualTo("René");
            assertThat(recovered.getFirstReportTextContent()).isEqualTo("Résumé clinique");

            // Symlink pointing outside DOCUMENT_DIR must fail closed (null)
            assertThat(HRMReportParser.parseReport(info, "escape-link.xml")).isNull();
            // Existing absolute path outside DOCUMENT_DIR must fail closed (null)
            assertThat(HRMReportParser.parseReport(info, secretOutside.toString())).isNull();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(nullValues = "none", value = {
            "UTF-8 with a byte order mark,             UTF-8,        true,  UTF-8",
            "UTF-8 with a mark and no declaration,     none,         true,  UTF-8",
            "UTF-8 with a mark and a wrong label,      utf-16,       true,  UTF-8",
            "UTF-8 with a wrong label,                 ISO-8859-1,   false, UTF-8",
            "windows-1252,                             windows-1252, false, windows-1252",
            "windows-1252 without a declaration,       none,         false, windows-1252",
            "windows-1252 labelled ISO-8859-1,         ISO-8859-1,   false, windows-1252",
            "UTF-16 with a byte order mark,            UTF-16,       false, UTF-16"})
    void shouldReadEveryCharacter_forStoredFileEncoding(
            String file, String declared, boolean mark, String actual, @TempDir Path docDir) throws Exception {
        String text = "Dose 5–10 mg, l’été, 100 €";
        String xml = (mark ? "\uFEFF" : "")
                + (declared == null ? "" : "<?xml version=\"1.0\" encoding=\"" + declared + "\"?>\n")
                + textReport(text);
        Files.write(docDir.resolve("report.xml"), xml.getBytes(Charset.forName(actual)));

        CarlosProperties props = mockDocDir(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            HRMReport report = HRMReportParser.parseReport(new LoggedInInfo(), "report.xml");

            assertThat(report).as(file).isNotNull();
            assertThat(report.getFirstReportTextContent()).isEqualTo(text);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "windows-1250, FAKE Łukasz Żółć",
            "ISO-8859-2,   FAKE Łukasz Żółć",
            "ISO-8859-15,  FAKE Œuvré 100 €",
            "IBM850,       FAKE été",
            "UTF-16LE,     FAKE Łukasz l’été"})
    void shouldReadAStoredFile_byItsDeclaredEncoding(String encoding, String text, @TempDir Path docDir)
            throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"" + encoding + "\"?>" + textReport(text);
        Files.write(docDir.resolve("report.xml"), xml.getBytes(Charset.forName(encoding)));

        CarlosProperties props = mockDocDir(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            HRMReport report = HRMReportParser.parseReport(new LoggedInInfo(), "report.xml");

            assertThat(report).isNotNull();
            assertThat(report.getFirstReportTextContent()).isEqualTo(text);
        }
    }

    @ParameterizedTest(name = "declared {0}, stored as {1}")
    @CsvSource({"ISO-8859-1, UTF-8", "ISO-8859-1, windows-1252", "x-fake-unknown, UTF-8"})
    void shouldReadTheSameText_fromTheBytesOfAStoredFile(String declared, String actual) throws Exception {
        String text = "FAKE l’été 5–10 mg";
        byte[] xml = ("<?xml version=\"1.0\" encoding=\"" + declared + "\"?>" + textReport(text))
                .getBytes(Charset.forName(actual));

        OmdCds root = HRMReportParser.unmarshal(new ByteArrayInputStream(xml));

        assertThat(root.getPatientRecord().getReportsReceived().get(0).getContent().getTextContent()).isEqualTo(text);
    }

    @Test
    void shouldRefuseDocumentType_whenStoredFileHasByteOrderMark(@TempDir Path docDir) throws Exception {
        Files.writeString(docDir.resolve("report.xml"),
                "\uFEFF<!DOCTYPE OmdCds [<!ENTITY fake \"FAKE\">]>" + textReport("&fake;"), StandardCharsets.UTF_8);

        CarlosProperties props = mockDocDir(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            assertThat(HRMReportParser.parseReport(new LoggedInInfo(), "report.xml")).isNull();
        }
    }

    @Test
    void shouldUseObservationDateAndKeepClinicalText_whenStoredImagingCodesArePadded(@TempDir Path docDir)
            throws Exception {
        String text = "  FAKE  finding\n    second line  ";
        String xml = textReport(text)
                .replace("<Gender>M</Gender>", "<Gender> M </Gender>")
                .replace("Medical Records Report", " Diagnostic\t Imaging\nReport ")
                .replace("<ResultStatus>", "<OBRContent><AccompanyingSubClass>FAKE</AccompanyingSubClass>"
                        + "<ObservationDateTime><cdsd:FullDate>2026-02-28</cdsd:FullDate></ObservationDateTime>"
                        + "</OBRContent><ResultStatus>");
        Path stored = Files.writeString(docDir.resolve("padded.xml"), xml);
        CarlosProperties props = mockDocDir(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);
            HRMReport report = HRMReportParser.parseReport(new LoggedInInfo(), stored.toString());

            assertThat(report).isNotNull();
            assertThat(report.getGender()).isEqualTo("M");
            assertThat(report.getFirstReportClass()).isEqualTo("Diagnostic Imaging Report");
            assertThat(report.getFirstReportTextContent()).isEqualTo(text);
            assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).isEqualTo("2026-02-28 00:00:00");
        }
    }

    /** The clinic's own time, as the report page shows it, whatever offset the sender used. */
    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "Medical Records Report, 2026-11-18T04:45:00Z, 2026-11-18T04:45:00Z",
            "Medical Records Report, 2026-11-18T13:45:00+09:00, 2026-11-18T04:45:00Z",
            "Diagnostic Imaging Report, 2026-07-20T02:15:00-09:30, 2026-07-20T11:45:00Z"})
    void shouldPrintTheReportTime_inTheClinicsZone(String reportClass, String sent, String instant) throws Exception {
        String time = "<cdsd:DateTime>" + sent + "</cdsd:DateTime>";
        String xml = textReport("FAKE text").replace("<cdsd:DateTime>2026-03-01T12:00:00</cdsd:DateTime>", time)
                .replace("Medical Records Report", reportClass)
                .replace("<ResultStatus>", "<OBRContent><AccompanyingSubClass>FAKE</AccompanyingSubClass>"
                        + "<ObservationDateTime>" + time + "</ObservationDateTime></OBRContent><ResultStatus>");
        HRMReport report = new HRMReport(HRMReportParser.unmarshal(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);

        assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).isEqualTo(
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                        .format(Instant.parse(instant)));
    }

    /** A date is not a moment in time, so no offset may turn it into the day before or after. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"2026-11-18", "2026-11-18Z", "2026-11-18+09:00", "2026-11-18-10:00"})
    void shouldKeepTheDay_whenOnlyADateWasSent(String sent) throws Exception {
        String xml = textReport("FAKE text").replace("<cdsd:DateTime>2026-03-01T12:00:00</cdsd:DateTime>",
                "<cdsd:FullDate>" + sent + "</cdsd:FullDate>");
        HRMReport report = new HRMReport(HRMReportParser.unmarshal(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);

        assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).isEqualTo("2026-11-18 00:00:00");
    }

    /** The hospital may name only a year or a month; a first of January that nobody wrote must not appear. */
    @ParameterizedTest(name = "{0}: observed {1}, event {2}")
    @CsvSource(textBlock = """
            Medical Records Report,    '',                                     <cdsd:YearOnly>2018</cdsd:YearOnly>,      2018
            Medical Records Report,    '',                                     <cdsd:YearMonth>2018-07</cdsd:YearMonth>, 2018-07
            Medical Records Report,    '',                                     '',                                       ''
            Medical Records Report,    <cdsd:YearOnly>2017</cdsd:YearOnly>,    <cdsd:YearMonth>2018-07</cdsd:YearMonth>, 2018-07
            Diagnostic Imaging Report, <cdsd:YearOnly>2017</cdsd:YearOnly>,    <cdsd:YearMonth>2018-07</cdsd:YearMonth>, 2017
            Diagnostic Imaging Report, '',                                     <cdsd:YearMonth>2018-07</cdsd:YearMonth>, 2018-07
            Cardio Respiratory Report, <cdsd:YearMonth>2017-03</cdsd:YearMonth>, '',                                     2017-03
            """)
    void shouldKeepToThePartOfTheDate_thatTheHospitalSent(String reportClass, String observed, String event, String shown)
            throws Exception {
        String xml = textReport("FAKE text").replace("<cdsd:DateTime>2026-03-01T12:00:00</cdsd:DateTime>", event)
                .replace("<EventDateTime></EventDateTime>", "")
                .replace("Medical Records Report", reportClass)
                .replace("<ResultStatus>", "<OBRContent><AccompanyingSubClass>FAKE</AccompanyingSubClass>"
                        + (observed.isEmpty() ? "" : "<ObservationDateTime>" + observed + "</ObservationDateTime>")
                        + "</OBRContent><ResultStatus>");
        HRMReport report = new HRMReport(HRMReportParser.unmarshal(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);

        assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).isEqualTo(shown);
    }

    private static String textReport(String text) {
        return "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\"><PatientRecord><Demographics><Names>"
                + "<cdsd:LegalName namePurpose=\"L\">"
                + "<cdsd:FirstName><cdsd:Part>FAKE</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>"
                + "<cdsd:LastName><cdsd:Part>FAKE-Patient</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                + "</cdsd:LegalName></Names>"
                + "<DateOfBirth><cdsd:FullDate>1980-03-04</cdsd:FullDate></DateOfBirth><Gender>M</Gender>"
                + "<UniqueVendorIdSequence>1</UniqueVendorIdSequence><PersonStatusCode>A</PersonStatusCode></Demographics>"
                + "<ReportsReceived><Media>Download</Media><Format>Text</Format>"
                + "<FileExtensionAndVersion>.txt</FileExtensionAndVersion>"
                + "<Content><cdsd:TextContent>" + text + "</cdsd:TextContent></Content>"
                + "<Class>Medical Records Report</Class>"
                + "<EventDateTime><cdsd:DateTime>2026-03-01T12:00:00</cdsd:DateTime></EventDateTime>"
                + "<SendingFacility>FAKE</SendingFacility>"
                + "<SendingFacilityReportNumber>FAKE-RPT-1</SendingFacilityReportNumber><ResultStatus>S</ResultStatus>"
                + "</ReportsReceived><TransactionInformation><MessageUniqueID>FAKE-uid-1</MessageUniqueID>"
                + "<DeliverToUserID>D77123</DeliverToUserID>"
                + "<Provider><cdsd:FirstName>FAKE</cdsd:FirstName><cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider>"
                + "</TransactionInformation></PatientRecord></OmdCds>";
    }

    @Test
    void shouldGiveOneOrder_forEveryOrderOfReading() {
        // The dates of 1, 2 and 3 run in a circle: 1 is newer than 3 by the message date, 3 than 2 and 2 than 1
        // by the process date.
        List<HrmVersionOrdering.VersionKey> keys = List.of(
                new HrmVersionOrdering.VersionKey(1, OptionalLong.of(202501020100L), OptionalLong.of(1), false),
                new HrmVersionOrdering.VersionKey(2, OptionalLong.empty(), OptionalLong.of(2), true),
                new HrmVersionOrdering.VersionKey(3, OptionalLong.of(202501010100L), OptionalLong.of(3), false),
                new HrmVersionOrdering.VersionKey(4, OptionalLong.of(202501010100L), OptionalLong.empty(), true),
                new HrmVersionOrdering.VersionKey(5, OptionalLong.empty(), OptionalLong.empty(), false));

        for (int seed = 0; seed < 50; seed++) {
            List<HrmVersionOrdering.VersionKey> read = new ArrayList<>(keys);
            java.util.Collections.shuffle(read, new java.util.Random(seed));
            assertThat(HrmVersionOrdering.newestFirst(read, key -> key))
                    .extracting(HrmVersionOrdering.VersionKey::documentId).containsExactly(5, 2, 1, 4, 3);
        }
    }

    private static CarlosProperties mockDocDir(Path docDir) {
        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty("DOCUMENT_DIR")).thenReturn(docDir.toString());
        when(mockProps.getDocumentDirectory()).thenReturn(docDir.toString());
        return mockProps;
    }
}
