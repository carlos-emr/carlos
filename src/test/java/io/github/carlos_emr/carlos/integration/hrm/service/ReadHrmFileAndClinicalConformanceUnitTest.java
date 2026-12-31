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
package io.github.carlos_emr.carlos.integration.hrm.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.EventType;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.StatusKind;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Calendar;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * BDD unit tests verifying OntarioMD HRM v4.3 clinical conformance: {@link ReadHRMFile}
 * multi-report/multi-OBR indexing, partial-date null safety, streaming media spooling and XXE
 * rejection; {@link HrmENotificationClassifier}; {@link HrmReportStatusBanner}; 8-digit CNO +
 * OLIS identifier-type practitioner matching; 4-way vs 2-way demographic matching; and atomic
 * single-chart manual re-linking.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("ReadHRMFile and HRM v4.3 clinical conformance BDD unit tests")
class ReadHrmFileAndClinicalConformanceUnitTest {

    @Test
    void shouldHandleMultiReportMultiObrEmptyPartialDatesInMemoryAndXxeRejection_inReadHrmFile(@TempDir Path tempDir)
            throws IOException {
        byte[] pdfBytes = "%PDF-1.4\n%FAKE-REPORT-1\n".getBytes(StandardCharsets.UTF_8);
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names><cdsd:LegalName namePurpose=\"L\">"
                + "<cdsd:FirstName><cdsd:Part>FAKE-Pat</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>"
                + "<cdsd:LastName><cdsd:Part>FAKE-Test</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                + "</cdsd:LegalName></Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1975-03-14</cdsd:FullDate></DateOfBirth>\n"
                + "      <Gender>F</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Text</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>FAKE-Clinical-Note-0</cdsd:TextContent></Content>\n"
                + "      <Class>Diagnostic Imaging Report</Class>\n"
                + "      <SubClass>US</SubClass>\n"
                + "      <EventDateTime/>\n"
                + "      <ReceivedDateTime><cdsd:YearMonth>2026-11</cdsd:YearMonth></ReceivedDateTime>\n"
                + "      <AuthorPhysician><cdsd:FirstName>FAKE-AuthFirst</cdsd:FirstName><cdsd:LastName>FAKE-AuthLast</cdsd:LastName></AuthorPhysician>\n"
                + "      <SendingFacility>FAKE-HOSP</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-R0</SendingFacilityReportNumber>\n"
                + "      <OBRContent><AccompanyingSubClass>US1</AccompanyingSubClass><AccompanyingMnemonic>OBR0</AccompanyingMnemonic><AccompanyingDescription>FAKE-0</AccompanyingDescription></OBRContent>\n"
                + "      <OBRContent><AccompanyingSubClass>US2</AccompanyingSubClass><AccompanyingMnemonic>OBR1</AccompanyingMnemonic><AccompanyingDescription>FAKE-1</AccompanyingDescription><ObservationDateTime/></OBRContent>\n"
                + "      <ResultStatus>F</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Binary</Format>\n"
                + "      <FileExtensionAndVersion>.pdf</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:Media>" + Base64.getEncoder().encodeToString(pdfBytes) + "</cdsd:Media></Content>\n"
                + "      <Class>Cardio Respiratory Report</Class>\n"
                + "      <SubClass>ECG</SubClass>\n"
                + "      <EventDateTime><cdsd:YearOnly>2026</cdsd:YearOnly></EventDateTime>\n"
                + "      <SendingFacility>FAKE-HOSP</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-R1</SendingFacilityReportNumber>\n"
                + "      <OBRContent><AccompanyingSubClass>ECG1</AccompanyingSubClass><AccompanyingMnemonic>OBR-R1-0</AccompanyingMnemonic><AccompanyingDescription>FAKE-ECG</AccompanyingDescription></OBRContent>\n"
                + "      <ResultStatus>C</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation><MessageUniqueID>FAKE-TX-0</MessageUniqueID><DeliverToUserID>N87654321</DeliverToUserID></TransactionInformation>\n"
                + "    <TransactionInformation><MessageUniqueID>FAKE-TX-1</MessageUniqueID><DeliverToUserID>D123456</DeliverToUserID></TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";

        Path multiFile = tempDir.resolve("fake-multi.xml");
        Files.writeString(multiFile, xml, StandardCharsets.UTF_8);

        // Test with media spool directory
        Path spoolDir = Files.createDirectories(tempDir.resolve("spool"));
        ReadHRMFile spooledReader = new ReadHRMFile(multiFile.toString(), spoolDir.toFile());
        assertThat(spooledReader.isUnreadable()).isFalse();
        assertThat(spooledReader.getReportsReceivedTotal()).isEqualTo(2);
        assertThat(spooledReader.getReportOBRContentTotal(0)).isEqualTo(2);
        assertThat(spooledReader.getReportOBRContentTotal(1)).isEqualTo(1);
        // Critical bug fix check: r=1, o=0 works even when obr.size() == 1 (r == obr.size() used to fail!)
        assertThat(spooledReader.getReportOBRStrings(1, 0).get("accompanyingmnemonic")).isEqualTo("OBR-R1-0");
        assertThat(spooledReader.getReportOBRStrings(0, 1).get("accompanyingmnemonic")).isEqualTo("OBR1");
        assertThat(spooledReader.getReportOBRObservationDateTime(0, 1)).isNull();
        // Empty EventDateTime node does not throw NPE
        assertThat(spooledReader.getReportDates(0)).doesNotContainKey("eventdatetime");
        assertThat(spooledReader.getReportDates(0).get("receiveddatetime").get(Calendar.YEAR)).isEqualTo(2026);
        assertThat(spooledReader.getReportDates(1).get("eventdatetime").get(Calendar.YEAR)).isEqualTo(2026);
        assertThat(spooledReader.getReportAuthorPhysician(0)).containsEntry("firstname", "FAKE-AuthFirst");
        assertThat(spooledReader.getTransactionMessageUniqueID(1)).isEqualTo("FAKE-TX-1");
        assertThat(spooledReader.getReportOBRContent(-1, 0)).isNull();
        assertThat(spooledReader.getReportStrings(-1)).isNull();

        assertThat(spooledReader.getReportMediaFile(0)).isNull();
        File spooled1 = spooledReader.getReportMediaFile(1);
        assertThat(spooled1).isNotNull().exists();
        assertThat(Files.readAllBytes(spooled1.toPath())).isEqualTo(pdfBytes);
        spooledReader.discardMediaFiles();
        assertThat(spooled1).doesNotExist();

        // In-memory constructor retains media bytes
        ReadHRMFile inMem = new ReadHRMFile(multiFile.toString());
        assertThat(inMem.isUnreadable()).isFalse();
        assertThat((byte[]) inMem.getReportContent(1).get("media")).isEqualTo(pdfBytes);

        // XXE payload MUST be rejected as unreadable
        Path xxeFile = tempDir.resolve("fake-xxe.xml");
        Files.writeString(xxeFile,
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                        + "<!DOCTYPE foo [ <!ENTITY xxe SYSTEM \"file:///etc/passwd\"> ]>\n"
                        + "<OmdCds xmlns=\"cds\"><PatientRecord>&xxe;</PatientRecord></OmdCds>",
                StandardCharsets.UTF_8);
        ReadHRMFile xxeReader = new ReadHRMFile(xxeFile.toString(), spoolDir.toFile());
        assertThat(xxeReader.isUnreadable()).isTrue();
        assertThat(xxeReader.getReportsReceivedTotal()).isZero();
    }

    @Test
    void shouldReadPaddedReportCodes_whenExportingWithOrWithoutMediaSpooling(@TempDir Path tempDir)
            throws IOException {
        Path file = Files.writeString(tempDir.resolve("padded.xml"), """
                <OmdCds xmlns="cds" xmlns:dt="cds_dt">
                  <PatientRecord>
                    <ReportsReceived>
                      <Media> Portable   Media </Media>
                      <Format> Binary </Format>
                      <Content><dt:Media> YWJj </dt:Media></Content>
                      <Class> Diagnostic
                        Imaging Report </Class>
                    </ReportsReceived>
                  </PatientRecord>
                </OmdCds>
                """);
        ReadHRMFile inMemory = new ReadHRMFile(file.toString());
        assertThat(inMemory.getReportStrings(0))
                .containsEntry("media", "PORTABLE_MEDIA")
                .containsEntry("format", "BINARY")
                .containsEntry("class", "DIAGNOSTIC_IMAGING_REPORT");
        assertThat(inMemory.getReportContent(0).get("media")).isEqualTo("abc".getBytes(StandardCharsets.UTF_8));

        ReadHRMFile spooled = new ReadHRMFile(file.toString(), tempDir.toFile());
        try {
            assertThat(spooled.getReportStrings(0)).isEqualTo(inMemory.getReportStrings(0));
            assertThat(Files.readString(spooled.getReportMediaFile(0).toPath())).isEqualTo("abc");
        } finally {
            spooled.discardMediaFiles();
        }
    }

    @Test
    void shouldDistinguishMissingReferenceFromMissingPatientRecord_whenReadingAnExport(@TempDir Path tempDir)
            throws IOException {
        for (String reference : new String[] {null, "   "}) {
            var absent = new ReadHRMFile(reference);
            assertThat(absent.isUnreadable()).isFalse();
            assertThat(absent.getReportsReceivedTotal()).isZero();
        }

        Path file = Files.writeString(tempDir.resolve("missing-record.xml"), "<OmdCds xmlns=\"cds\"/>");
        var incomplete = new ReadHRMFile(file.toString());
        assertThat(incomplete.isUnreadable()).isTrue();
        assertThat(incomplete.getReportsReceivedTotal()).isZero();
    }

    @Test
    void shouldKeepSparseReportPositionsAndPartialDates_whenOptionalElementsAreEmpty(@TempDir Path tempDir)
            throws IOException {
        Path file = Files.writeString(tempDir.resolve("sparse-report.xml"), """
                <OmdCds xmlns="cds" xmlns:cdsd="cds_dt">
                  <PatientRecord>
                    <ReportsReceived>
                      <Content/>
                      <AuthorPhysician/>
                      <OBRContent/>
                    </ReportsReceived>
                    <ReportsReceived>
                      <EventDateTime><cdsd:YearOnly>2017</cdsd:YearOnly></EventDateTime>
                      <ReceivedDateTime><cdsd:FullDate>2018-02-19</cdsd:FullDate></ReceivedDateTime>
                      <SendingFacilityReportNumber>FAKE-R2</SendingFacilityReportNumber>
                    </ReportsReceived>
                  </PatientRecord>
                </OmdCds>
                """);
        var reader = new ReadHRMFile(file.toString());

        assertThat(reader.isUnreadable()).isFalse();
        assertThat(reader.getReportsReceivedTotal()).isEqualTo(2);
        assertThat(reader.getReportAuthorPhysician(0)).isNull();
        assertThat(reader.getReportContent(0)).isNull();
        assertThat(reader.getReportDates(0)).isNull();
        assertThat(reader.getReportStrings(0)).isNull();
        assertThat(reader.getReportOBRContentTotal(0)).isEqualTo(1);
        assertThat(reader.getReportOBRStrings(0, 0)).isNull();
        assertThat(reader.getReportOBRContent(0, -1)).isNull();
        assertThat(reader.getReportOBRContent(0, 1)).isNull();

        assertThat(reader.getReportContent(1)).isNull();
        assertThat(reader.getReportStrings(1)).containsEntry("sendingfacilityreportnumber", "FAKE-R2");
        var dates = reader.getReportDates(1);
        assertThat(dates.get("eventdatetime").get(Calendar.YEAR)).isEqualTo(2017);
        assertThat(dates.get("receiveddatetime").get(Calendar.DAY_OF_MONTH)).isEqualTo(19);
        assertThat(reader.getReportOBRContentTotal(1)).isZero();
    }

    @Test
    void shouldReturnNoValuesBeyondTheRecord_whenReadingAValidSingleReport() {
        Path file = Path.of("src/test/resources/hrm/conformance/fake-hrm-optional-nodes.xml");
        var reader = new ReadHRMFile(file.toString());
        assertThat(reader.isUnreadable()).isFalse();
        assertThat(reader.getReportsReceivedTotal()).isEqualTo(1);
        assertThat(reader.getTransactionMessageUniqueID(0)).isEqualTo("FAKE-MSG-OPT-9001");

        for (int index : new int[] {-1, 1}) {
            assertThat(reader.getReportsReceived(index)).isNull();
            assertThat(reader.getReportMediaFile(index)).isNull();
            assertThat(reader.getReportAuthorPhysician(index)).isNull();
            assertThat(reader.getReportContent(index)).isNull();
            assertThat(reader.getReportDates(index)).isNull();
            assertThat(reader.getReportStrings(index)).isNull();
            assertThat(reader.getReportOBRContentTotal(index)).isZero();
            assertThat(reader.getReportOBRStrings(index, 0)).isNull();
            assertThat(reader.getReportOBRObservationDateTime(index, 0)).isNull();
            assertThat(reader.getTransactionMessageUniqueID(index)).isNull();
        }
    }

    @Test
    void shouldClassifyOntarioHealthENotifications_withoutMisclassifyingRoutineReports() {
        HrmENotificationMetadata admission = HrmENotificationClassifier.classifyFields(
                "Medical Records Report", "ADT^A01 Inpatient Admission", "CHRIS eNotification",
                "FAKE-CHRIS-001", List.of(), null, true);
        assertThat(admission.eNotification()).isTrue();
        assertThat(admission.eventType()).isEqualTo(EventType.ADMISSION);
        assertThat(admission.eventTypeLabel()).isEqualTo("Hospital Admission");
        assertThat(admission.patientLinked()).isTrue();

        HrmENotificationMetadata edVisit = HrmENotificationClassifier.classifyFields(
                "Medical Records Report", "ED Visit Notification", "", "FAKE-HOSP", List.of(), null, false);
        assertThat(edVisit.eNotification()).isTrue();
        assertThat(edVisit.eventType()).isEqualTo(EventType.ED_VISIT);
        assertThat(edVisit.patientLinked()).isFalse();

        HrmENotificationMetadata discharge = HrmENotificationClassifier.classifyFields(
                "Medical Records Report", "Discharge Notification", "eNotification", "CHRIS", List.of(), null, true);
        assertThat(discharge.eNotification()).isTrue();
        assertThat(discharge.eventType()).isEqualTo(EventType.DISCHARGE);

        HrmENotificationMetadata cancelAdt = HrmENotificationClassifier.classifyFields(
                "Medical Records Report", "ADT^A11 Cancel Admission", "CHRIS", "CHRIS", List.of(), null, true);
        assertThat(cancelAdt.eNotification()).isTrue();
        assertThat(cancelAdt.eventType()).isEqualTo(EventType.CANCELLED_EVENT);

        // Standard Discharge Summary (no eNotification/CHRIS/ADT marker) MUST NOT be misclassified
        HrmENotificationMetadata regularSummary = HrmENotificationClassifier.classifyFields(
                "Medical Records Report", "Discharge Summary", "Routine discharge summary",
                "FAKE-GEN-HOSP", List.of(), null, true);
        assertThat(regularSummary.eNotification()).isFalse();
        assertThat(regularSummary.eventType()).isEqualTo(EventType.NONE);
    }

    @Test
    void shouldClassifyResultStatusBanners_forCancelledAmendedPreliminaryAndFinal() {
        // OntarioMD HRM 4.3, data element 77: S is signed, C is cancelled (null and void).
        assertThat(HrmReportStatusBanner.classify("C").kind()).isEqualTo(StatusKind.CANCELLED);
        assertThat(HrmReportStatusBanner.classify("C").bannerRequired()).isTrue();
        assertThat(HrmReportStatusBanner.classify(" c ").kind()).isEqualTo(StatusKind.CANCELLED);
        assertThat(HrmReportStatusBanner.classify("X").kind()).isEqualTo(StatusKind.CANCELLED);
        assertThat(HrmReportStatusBanner.classify("X").bannerRequired()).isTrue();
        assertThat(HrmReportStatusBanner.classify("AMENDED").kind()).isEqualTo(StatusKind.AMENDED);
        assertThat(HrmReportStatusBanner.classify("P").kind()).isEqualTo(StatusKind.PRELIMINARY);
        assertThat(HrmReportStatusBanner.classify("F").kind()).isEqualTo(StatusKind.FINAL);
        assertThat(HrmReportStatusBanner.classify("F").bannerRequired()).isFalse();
        assertThat(HrmReportStatusBanner.classify("S").kind()).isEqualTo(StatusKind.FINAL);
        assertThat(HrmReportStatusBanner.classify("S").bannerRequired()).isFalse();
    }

    @Test
    void shouldAskToCheckWithSender_forStatusTheSpecificationDoesNotDefine() {
        HrmReportStatusBanner.Banner undefined = HrmReportStatusBanner.classify("D");
        assertThat(undefined.kind()).isEqualTo(StatusKind.UNDEFINED);
        assertThat(undefined.rawCode()).isEqualTo("D");
        assertThat(undefined.bannerRequired()).isTrue();
        assertThat(undefined.messageKey()).isEqualTo("hrm.status.banner.undefined");

        // A report that states no status at all has nothing to explain.
        assertThat(HrmReportStatusBanner.classify(null).kind()).isEqualTo(StatusKind.UNKNOWN);
        assertThat(HrmReportStatusBanner.classify(" ").bannerRequired()).isFalse();
    }

    @Test
    void shouldSupportCnoOlisAndDemographicModes_whenRoutingHrmReports() {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HrmReportSubClassAssignmentRepository subRepo = mock(HrmReportSubClassAssignmentRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicCustDao custDao = mock(DemographicCustDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(docDao.findForUpdate(90)).thenReturn(new HRMDocument());
        when(docDao.findForUpdate(91)).thenReturn(new HRMDocument());

        // OLIS identifier type matching: N + 8-digit CNO matches CNO/NPL only
        Provider npProvider = new Provider();
        npProvider.setProviderNo("999080");
        npProvider.setPractitionerNoType("CNO");
        Provider physician = new Provider();
        physician.setProviderNo("999079");
        physician.setPractitionerNoType("CPSO");
        when(providerDao.getProvidersByPractitionerNo("87654321")).thenReturn(List.of(physician, npProvider));

        // Ambiguous OHIP match across two providers must NOT route
        Provider md1 = new Provider();
        md1.setProviderNo("999081");
        Provider md2 = new Provider();
        md2.setProviderNo("999082");
        when(providerDao.getBillableProvidersByOHIPNo("123456")).thenReturn(List.of(md1, md2));

        HRMReport cnoReport = mock(HRMReport.class);
        when(cnoReport.getDeliverToUserId()).thenReturn("N87654321");
        HRMReport ambigReport = mock(HRMReport.class);
        when(ambigReport.getDeliverToUserId()).thenReturn("D123456");

        String prevOlis = CarlosProperties.getInstance().getProperty("OMD_match_using_OLIS_identifier_type");
        CarlosProperties.getInstance().setProperty("OMD_match_using_OLIS_identifier_type", "true");
        try {
            HrmRoutingService routingService = new HrmRoutingService(
                    docDao, toProvDao, subRepo, providerDao, demoDao, custDao, rulesDao, txMgr);

            assertThat(routingService.deliverToProviders(90, cnoReport)).isTrue();
            verify(toProvDao).findByHrmDocumentIdAndProviderNoList(90, "999080");

            assertThat(routingService.deliverToProviders(91, ambigReport)).isFalse();
            verify(toProvDao, never()).findByHrmDocumentIdAndProviderNoList(eq(91), any());

            // 4-way vs 2-way demographic matching
            Demographic demo = new Demographic();
            demo.setDemographicNo(404);
            demo.setYearOfBirth("1980");
            demo.setMonthOfBirth("01");
            demo.setDateOfBirth("02");
            demo.setSex("M");
            demo.setLastName("FAKE-ChartLast");
            when(demoDao.searchDemographicByHIN("1234567890")).thenReturn(List.of(demo));

            HRMReport mismatchedLastName = mock(HRMReport.class);
            when(mismatchedLastName.getHCN()).thenReturn("1234567890");
            when(mismatchedLastName.getDateOfBirthAsString()).thenReturn("1980-01-02");
            when(mismatchedLastName.getGender()).thenReturn("M");
            when(mismatchedLastName.getLegalLastName()).thenReturn("FAKE-DifferentLast");

            assertThat(routingService.matchDemographic(mismatchedLastName, "FOUR_WAY")).isNull();
            assertThat(routingService.matchDemographic(mismatchedLastName, "TWO_WAY")).isSameAs(demo);
        } finally {
            if (prevOlis == null) {
                CarlosProperties.getInstance().remove("OMD_match_using_OLIS_identifier_type");
            } else {
                CarlosProperties.getInstance().setProperty("OMD_match_using_OLIS_identifier_type", prevOlis);
            }
        }
    }

    @Test
    void shouldEnforceSingleChartManualRelinkInvariant_byDeletingPreviousLinkBeforeInsertingNewOne() {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HRMDocumentCommentDao commentDao = mock(HRMDocumentCommentDao.class);
        HRMCategoryDao catDao = mock(HRMCategoryDao.class);
        HrmReportSubClassAssignmentRepository subRepo = mock(HrmReportSubClassAssignmentRepository.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        ProviderDao provDao = mock(ProviderDao.class);
        HrmProviderRoutingService provRouting = mock(HrmProviderRoutingService.class);
        MrpRoutingService mrpRouting = mock(MrpRoutingService.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);

        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        LoggedInInfo actor = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo("999001");
        actor.setLoggedInProvider(p);

        when(sec.isAllowedAccessToPatientRecord(actor, 222)).thenReturn(true);
        when(sec.hasPrivilege(actor, "_demographic", "r", "222")).thenReturn(true);
        when(sec.hasPrivilege(actor, "_hrm", "r", "222")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(actor, 111)).thenReturn(true);
        when(sec.hasPrivilege(actor, "_demographic", "r", "111")).thenReturn(true);
        when(sec.hasPrivilege(actor, "_hrm", "r", "111")).thenReturn(true);

        Demographic target = new Demographic();
        target.setDemographicNo(222);
        when(demoDao.getDemographicById(222)).thenReturn(target);

        HRMDocument doc = new HRMDocument();
        doc.setId(501);
        when(docDao.findForUpdate(501)).thenReturn(doc);

        HRMDocumentToDemographic oldLink = new HRMDocumentToDemographic();
        oldLink.setHrmDocumentId(501);
        oldLink.setDemographicNo(111);
        when(toDemoDao.findByHrmDocumentId(501)).thenReturn(List.of(oldLink));

        HrmReportMutationService mutationService = new HrmReportMutationService(
                sec, docDao, toDemoDao, toProvDao, commentDao, catDao, subRepo, null,
                demoDao, provDao, provRouting, mrpRouting, txMgr);

        try (MockedStatic<LogAction> ignored = mockStatic(LogAction.class)) {
            HrmReportMutationOutcome outcome = mutationService.assignDemographic(actor, "501", "222");
            assertThat(outcome.success()).isTrue();
        }

        // Verify atomic replacement order: old chart links deleted BEFORE new link inserted
        InOrder order = inOrder(toDemoDao);
        order.verify(toDemoDao).deleteByHrmDocumentId(501);
        order.verify(toDemoDao).merge(any(HRMDocumentToDemographic.class));
    }
}
