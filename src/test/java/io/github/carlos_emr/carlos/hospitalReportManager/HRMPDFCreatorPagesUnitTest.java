/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PatientRecord;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportContent;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportsReceived;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What every page of a printed text report carries. All values are synthetic. */
@Tag("unit")
@Tag("hrm")
@Tag("pdf")
@DisplayName("HRM text report PDF pages")
class HRMPDFCreatorPagesUnitTest extends CarlosUnitTestBase {

    private final HRMReport report = mock(HRMReport.class);

    private SecurityInfoManager security;
    private HRMDocumentToDemographicDao links;

    @BeforeEach
    void describeReport() {
        security = mock(SecurityInfoManager.class);
        links = mock(HRMDocumentToDemographicDao.class);
        registerMock(SecurityInfoManager.class, security);
        registerMock(HRMDocumentToDemographicDao.class, links);
        when(report.getLegalName()).thenReturn("FAKE-Nguyễn, FAKE-Łukasz");
        when(report.getDateOfBirthAsString()).thenReturn("1980-02-03");
        when(report.getHCN()).thenReturn("1234567890");
        when(report.getHCNVersion()).thenReturn("AB");
        when(report.getResultStatus()).thenReturn("S");
    }

    /** OntarioMD HRM 4.3, HRM04.03: on every page of a printed text report. */
    @Test
    void shouldCarryTheClinicsConfidentialityStatement_onEveryPage() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        Map<String, String> configured = properties.stringPropertyNames().stream()
                .filter(name -> name.startsWith("confidentiality_statement.v"))
                .collect(Collectors.toMap(name -> name, properties::getProperty));
        try {
            configured.keySet().forEach(properties::remove);
            String statement = "FAKE confidentiality statement of the clinic.";
            properties.setProperty("confidentiality_statement.v1", statement);

            List<String> pages = print(lines(150));

            assertThat(pages).hasSizeGreaterThan(1).allSatisfy(page -> assertThat(page).contains(statement));
        } finally {
            properties.remove("confidentiality_statement.v1");
            configured.forEach(properties::setProperty);
        }
    }

    @Test
    void shouldNameThePatientAndThePage_onEveryPage() throws Exception {
        List<String> pages = print(lines(150));

        assertThat(pages).hasSizeGreaterThan(1);
        for (int page = 1; page <= pages.size(); page++) {
            assertThat(pages.get(page - 1))
                    .contains("FAKE-Nguyễn, FAKE-Łukasz DOB: 1980-02-03 HCN: 1234567890 AB")
                    .contains("Page " + page + " of " + pages.size());
        }
    }

    @Test
    void shouldStartTheTextOnTheFirstPage_whenItDoesNotFitThere() throws Exception {
        List<String> pages = print(lines(150));

        assertThat(pages.get(0)).contains("Demographic Info:", "FAKE line 1.", "FAKE line 20.");
        // The closing box is read as one block, so it is not torn apart by a page end.
        assertThat(pages.get(pages.size() - 1)).contains("Message Unique ID:", "Result Status:");
        assertThat(Pattern.compile("FAKE line (\\d+)\\.").matcher(String.join(" ", pages)).results()
                .map(line -> Integer.valueOf(line.group(1))))
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 150).boxed().toList());
    }

    /** Only the length decides where a page ends, so try every length around the end of a page. */
    @Test
    void shouldKeepTheClosingBoxTogether_whereverThePageEnds() throws Exception {
        for (int count = 25; count <= 60; count++) {
            assertThat(print(lines(count))).as("%d lines", count)
                    .filteredOn(page -> page.contains("Message Unique ID:") || page.contains("Result Status:"))
                    .singleElement().asString().contains("Message Unique ID:", "Result Status:");
        }
    }

    @Test
    void shouldLeaveOutWhatTheReportDoesNotSay_fromThePageHeading() throws Exception {
        when(report.getDateOfBirthAsString()).thenReturn("");
        when(report.getHCN()).thenReturn(null);
        when(report.getHCNVersion()).thenReturn(null);

        List<String> pages = print(lines(150));

        assertThat(pages.get(1)).contains("FAKE-Nguyễn, FAKE-Łukasz").doesNotContain("DOB", "HCN", "null");
    }

    /** The heading grows with the name instead of running off the paper or into the text. */
    @Test
    void shouldPrintTheWholeName_whenItIsLongerThanALine() throws Exception {
        String name = "FAKE-" + "Longname-".repeat(20) + "Last, FAKE-" + "Given-".repeat(12) + "End";
        when(report.getLegalName()).thenReturn(name);

        List<String> pages = print(lines(150));

        assertThat(pages).allSatisfy(page -> assertThat(page.replace(" ", "")).contains(name.replace(" ", "")));
        assertThat(pages.get(1)).contains("DOB: 1980-02-03 HCN: 1234567890 AB");
    }

    /** The copy that is faxed or filed must not look complete when the file holds more reports. */
    @ParameterizedTest(name = "{0} reports")
    @ValueSource(ints = {1, 2})
    void shouldSayThatTheFileHoldsMoreReports_whenOnlyTheFirstIsPrinted(int reports) throws Exception {
        OmdCds file = new OmdCds();
        file.setPatientRecord(new PatientRecord());
        for (int number = 1; number <= reports; number++) {
            ReportContent content = new ReportContent();
            content.setTextContent("FAKE part " + number);
            ReportsReceived received = new ReportsReceived();
            received.setContent(content);
            file.getPatientRecord().getReportsReceived().add(received);
        }

        String page = print(new HRMReport(file, null)).get(0);

        assertThat(page).contains("FAKE part 1").doesNotContain("FAKE part 2");
        assertThat(page.contains("holds 2 reports. Only the first one is printed here.")).isEqualTo(reports == 2);
    }

    private List<String> print(String text) throws Exception {
        when(report.getFirstReportTextContent()).thenReturn(text);
        return print(report);
    }

    private List<String> print(HRMReport report) throws Exception {
        HRMDocument stored = new HRMDocument();
        stored.setReportFile("FAKE-pages.xml");
        HRMDocumentDao dao = mock(HRMDocumentDao.class);
        when(dao.findById(7127)).thenReturn(List.of(stored));
        registerMock(HRMDocumentDao.class, dao);
        LoggedInInfo user = mock(LoggedInInfo.class);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(user, "FAKE-pages.xml")).thenReturn(report);
            new HRMPDFCreator(output, 7127, user,
                    new HRMPDFCreator.Collaborators(security, links, dao, null)).printPdf();
        }
        List<String> pages = new ArrayList<>();
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(stripper.getText(pdf).replaceAll("\\s+", " "));
            }
        }
        return pages;
    }

    private static String lines(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(line -> "FAKE line " + line + ".")
                .collect(Collectors.joining("\n"));
    }
}
