/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/**
 * Pure black-box characterization and Spec-Authorized Fix tests for Track 1 Batch 3b
 * (HRM Parsers &amp; Services: {@link HRMReport}, {@link HRMReportParser}, {@link HRMUtil},
 * and {@link HRMResultsData}).
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 3b HRM Parsers and Services Black-Box Characterization Tests")
class Batch3bCharacterizationTest extends CarlosUnitTestBase {

    private static String buildValidHrmXml(
            String healthCardBlock,
            String addressBlock,
            String reportClass,
            String subClass,
            String textContent,
            String obrBlock,
            String resultStatus,
            String messageUniqueId,
            String deliverToUserId) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName>\n"
                + "            <cdsd:Part>FAKE-Pat</cdsd:Part>\n"
                + "            <cdsd:PartType>GIV</cdsd:PartType>\n"
                + "          </cdsd:FirstName>\n"
                + "          <cdsd:LastName>\n"
                + "            <cdsd:Part>FAKE-Sample</cdsd:Part>\n"
                + "            <cdsd:PartType>FAMC</cdsd:PartType>\n"
                + "          </cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1985-06-15</cdsd:FullDate></DateOfBirth>\n"
                + healthCardBlock
                + "      <Gender>F</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + addressBlock
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Text</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>" + textContent + "</cdsd:TextContent></Content>\n"
                + "      <Class>" + reportClass + "</Class>\n"
                + (subClass != null ? "      <SubClass>" + subClass + "</SubClass>\n" : "")
                + "      <EventDateTime><cdsd:DateTime>2025-02-10T09:30:00</cdsd:DateTime></EventDateTime>\n"
                + "      <AuthorPhysician><cdsd:FirstName>FAKE-Dr</cdsd:FirstName><cdsd:LastName>FAKE-Author</cdsd:LastName></AuthorPhysician>\n"
                + "      <SendingFacility>DEMO</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-RPT-100</SendingFacilityReportNumber>\n"
                + obrBlock
                + "      <ResultStatus>" + resultStatus + "</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>" + messageUniqueId + "</MessageUniqueID>\n"
                + "      <DeliverToUserID>" + deliverToUserId + "</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Recip</cdsd:FirstName><cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";
    }

    private static String defaultHealthCardXml() {
        return "      <HealthCard>\n"
                + "        <cdsd:Number>0000000001</cdsd:Number>\n"
                + "        <cdsd:Version>AB</cdsd:Version>\n"
                + "        <cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode>\n"
                + "      </HealthCard>\n";
    }

    private static String defaultObrXml() {
        return "      <OBRContent>\n"
                + "        <AccompanyingSubClass>X-Ray</AccompanyingSubClass>\n"
                + "        <AccompanyingMnemonic>CXR</AccompanyingMnemonic>\n"
                + "        <AccompanyingDescription>FAKE Chest X-Ray</AccompanyingDescription>\n"
                + "        <ObservationDateTime><cdsd:DateTime>2025-02-11T14:00:00</cdsd:DateTime></ObservationDateTime>\n"
                + "      </OBRContent>\n";
    }

    private static CarlosProperties mockDocumentDirProperties(Path docDir) {
        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty("DOCUMENT_DIR")).thenReturn(docDir.toString());
        when(mockProps.getDocumentDirectory()).thenReturn(docDir.toString());
        return mockProps;
    }

    private static HRMReport parseReportFromXml(Path docDir, String filename, String xml) throws IOException {
        Files.writeString(docDir.resolve(filename), xml, StandardCharsets.UTF_8);
        CarlosProperties mockProps = mockDocumentDirProperties(docDir);
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);
            return HRMReportParser.parseReport(new LoggedInInfo(), filename);
        }
    }

    @Nested
    @DisplayName("HRMReportParser XSD 1.1.2, XXE, and DOCUMENT_DIR Containment Contracts")
    class ParserContractTests {

        @Test
        void shouldValidateAndUnmarshalWithoutClosingStream_whenXmlConformsToOntarioMd112(@TempDir Path docDir)
                throws Exception {
            HRMReportParser.requireMessageModel();
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Diagnostic Imaging Report",
                    "X-Ray", "FAKE clinical text", defaultObrXml(), "S", "uid-1", "D123456");

            AtomicBoolean closed = new AtomicBoolean(false);
            InputStream trackingStream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)) {
                @Override
                public void close() throws IOException {
                    closed.set(true);
                    super.close();
                }
            };

            OmdCds root = HRMReportParser.unmarshal(trackingStream);
            assertThat(root).isNotNull();
            assertThat(closed.get()).isFalse();

            HRMReport report = parseReportFromXml(docDir, "valid-omd.xml", xml);
            assertThat(report).isNotNull();
            assertThat(report.getLegalName()).isEqualTo("FAKE-Sample, FAKE-Pat");
            assertThat(report.getLegalFirstName()).isEqualTo("FAKE-Pat");
            assertThat(report.getLegalLastName()).isEqualTo("FAKE-Sample");
            assertThat(report.getDateOfBirthAsString()).isEqualTo("1985-06-15");
            assertThat(report.getGender()).isEqualTo("F");
            assertThat(report.getHCN()).isEqualTo("0000000001");
            assertThat(report.getHCNVersion()).isEqualTo("AB");
            assertThat(report.getFirstReportClass()).isEqualTo("Diagnostic Imaging Report");
            assertThat(report.getFirstReportTextContent()).isEqualTo("FAKE clinical text");
            assertThat(report.getFileExtension()).isEqualTo(".txt");
            assertThat(report.isBinary()).isFalse();
            assertThat(report.getBinaryContent()).isNull();
            assertThat(report.getResultStatus()).isEqualTo("S");
            assertThat(report.getSendingAuthor()).isEqualTo("FAKE-Dr FAKE-Author");
            assertThat(report.getSendingFacilityId()).isEqualTo("DEMO");
            assertThat(report.getSendingFacilityReportNo()).isEqualTo("FAKE-RPT-100");
            assertThat(report.getMessageUniqueId()).isEqualTo("uid-1");
            assertThat(report.getDeliverToUserId()).isEqualTo("D123456");
            assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).isNotBlank();
        }

        @Test
        void shouldRejectDoctypeAndXxePayload_whenUnmarshalling() {
            String xxe = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<!DOCTYPE OmdCds [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>\n"
                    + "<OmdCds xmlns=\"cds\"><PatientRecord/></OmdCds>";

            assertThatThrownBy(() -> HRMReportParser.unmarshal(
                    new ByteArrayInputStream(xxe.getBytes(StandardCharsets.UTF_8))))
                    .isInstanceOf(Exception.class);
        }

        @Test
        void shouldLoadBasenameReportAndRejectPathTraversal_whenDocumentDirConfigured(@TempDir Path docDir)
                throws Exception {
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Medical Records Report",
                    "DS^Discharge Summary", "FAKE discharge text", "", "S", "uid-base", "D123456");
            Files.writeString(docDir.resolve("o19-basename.xml"), xml, StandardCharsets.UTF_8);

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);

            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                LoggedInInfo info = new LoggedInInfo();
                HRMReport parsed = HRMReportParser.parseReport(info, "o19-basename.xml");
                assertThat(parsed).isNotNull();
                assertThat(parsed.getLegalLastName()).isEqualTo("FAKE-Sample");

                assertThat(HRMReportParser.parseReport(info, "../outside.xml")).isNull();
                assertThat(HRMReportParser.parseReport(info, null)).isNull();
                assertThat(HRMReportParser.parseReport(info, "   ")).isNull();
            }
        }

        @Test
        void shouldFallbackToEventDate_whenImagingReportHasNoDatedObservation(@TempDir Path docDir) throws Exception {
            String obrWithoutDate = "      <OBRContent>\n"
                    + "        <AccompanyingSubClass>X-Ray</AccompanyingSubClass>\n"
                    + "        <AccompanyingMnemonic>CXR</AccompanyingMnemonic>\n"
                    + "        <AccompanyingDescription>FAKE Chest X-Ray</AccompanyingDescription>\n"
                    + "      </OBRContent>\n";
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Diagnostic Imaging Report",
                    "X-Ray", "FAKE imaging text", obrWithoutDate, "S", "uid-nodate", "D123456");
            HRMReport report = parseReportFromXml(docDir, "imaging-nodate.xml", xml);

            assertThat(report).isNotNull();
            assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).contains("2025");
        }
    }

    @Nested
    @DisplayName("HRMResultsData Deduplication, Access Filter, and Recency Contracts")
    class ResultsDataContractTests {

        @Test
        void shouldCollapseVersionsByRecencyAndKeepAccessionNull_whenPopulatingInboxResults(@TempDir Path docDir)
                throws Exception {
            String olderXml = buildValidHrmXml(defaultHealthCardXml(), "",
                    "Diagnostic Imaging Report", "X-Ray", "v1", defaultObrXml(), "S",
                    "20250210^ACC^DEMO^DI^R1^202502101000^P^1^S^V1", "D123456");
            String newerXml = buildValidHrmXml(defaultHealthCardXml(), "",
                    "Diagnostic Imaging Report", "X-Ray", "v2", defaultObrXml(), "S",
                    "20250210^ACC^DEMO^DI^R1^202502101500^P^1^S^V1", "D123456");
            Files.writeString(docDir.resolve("version-old.xml"), olderXml, StandardCharsets.UTF_8);
            Files.writeString(docDir.resolve("version-new.xml"), newerXml, StandardCharsets.UTF_8);

            HRMDocumentDao docDao = mock(HRMDocumentDao.class);
            HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
            HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
            DemographicManager demoMgr = mock(DemographicManager.class);
            SecurityInfoManager secMgr = mock(SecurityInfoManager.class);

            registerMock(HRMDocumentDao.class, docDao);
            registerMock(HRMDocumentToProviderDao.class, toProvDao);
            registerMock(HRMDocumentToDemographicDao.class, toDemoDao);
            registerMock(DemographicManager.class, demoMgr);
            registerMock(SecurityInfoManager.class, secMgr);
            registerMock(HrmVersionService.class, new HrmVersionService(docDao, toDemoDao, secMgr));
            registerMock(InboxDateSearchTypeResolver.class,
                    new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class)));

            HRMDocumentToProvider olderRoute = new HRMDocumentToProvider();
            olderRoute.setHrmDocumentId(200);
            HRMDocumentToProvider newerRoute = new HRMDocumentToProvider();
            newerRoute.setHrmDocumentId(100);

            when(toProvDao.findForInbox(anyString(), any(), any(), any(), any(), anyInt(), anyInt(),
                    anyBoolean(), any(), any(), any(), any()))
                    .thenReturn(List.of(olderRoute, newerRoute));

            HRMDocumentToDemographic oldLink = new HRMDocumentToDemographic();
            oldLink.setDemographicNo(888);
            oldLink.setHrmDocumentId(200);
            HRMDocumentToDemographic newLink = new HRMDocumentToDemographic();
            newLink.setDemographicNo(888);
            newLink.setHrmDocumentId(100);
            when(toDemoDao.findByHrmDocumentIds(any())).thenReturn(List.of(oldLink, newLink));

            when(secMgr.isAllowedAccessToPatientRecord(any(), eq(888))).thenReturn(true);
            when(secMgr.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("888"))).thenReturn(true);

            HRMDocument oldDoc = new HRMDocument() {
                @Override
                public Integer getId() {
                    return 200;
                }
            };
            oldDoc.setReportFile("version-old.xml");
            oldDoc.setReportDate(new Date());
            oldDoc.setTimeReceived(new Date());

            HRMDocument newDoc = new HRMDocument() {
                @Override
                public Integer getId() {
                    return 100;
                }
            };
            newDoc.setReportFile("version-new.xml");
            newDoc.setReportDate(new Date());
            newDoc.setTimeReceived(new Date());

            when(docDao.findByIds(any())).thenReturn(List.of(oldDoc, newDoc));

            Demographic demo = new Demographic();
            demo.setDemographicNo(888);
            demo.setFirstName("FAKE-Pat");
            demo.setLastName("FAKE-Sample");
            demo.setSex("F");
            demo.setHin("0000000001");
            when(demoMgr.getDemographic(any(), eq(Integer.valueOf(888)))).thenReturn(demo);

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);

            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                Collection<LabResultData> results = new HRMResultsData(new HRMResultsData.Collaborators(
                        demoMgr, toProvDao, toDemoDao, docDao, secMgr,
                        new HrmVersionService(docDao, toDemoDao, secMgr),
                        new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class))))
                        .populateHRMdocumentsResultsData(new LoggedInInfo(), "100", "N", null, null, false, 0, 20);

                assertThat(results).hasSize(1);
                LabResultData winner = results.iterator().next();
                assertThat(winner.segmentID).isEqualTo("100");
                assertThat(winner.isMatchedToPatient()).isTrue();
                assertThat(winner.getLabPatientId()).isEqualTo("888");
                verify(demoMgr).getDemographic(any(), eq(Integer.valueOf(888)));
                assertThat(winner.accessionNumber).isNull();
                assertThat(winner.finalRes).isTrue();
                assertThat(winner.cancelledReport).isFalse();
            }
        }

        @Test
        void shouldFilterLockedPatientAndTolerateNullHin_whenPopulatingInboxResults(@TempDir Path docDir)
                throws Exception {
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Medical Records Report",
                    "DS^Discharge", "FAKE report", "", "S", "uid-inbox-1", "D123456");
            Files.writeString(docDir.resolve("inbox-1.xml"), xml, StandardCharsets.UTF_8);

            HRMDocumentDao docDao = mock(HRMDocumentDao.class);
            HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
            HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
            DemographicManager demoMgr = mock(DemographicManager.class);
            SecurityInfoManager secMgr = mock(SecurityInfoManager.class);

            registerMock(HRMDocumentDao.class, docDao);
            registerMock(HRMDocumentToProviderDao.class, toProvDao);
            registerMock(HRMDocumentToDemographicDao.class, toDemoDao);
            registerMock(DemographicManager.class, demoMgr);
            registerMock(SecurityInfoManager.class, secMgr);
            registerMock(HrmVersionService.class, new HrmVersionService(docDao, toDemoDao, secMgr));
            registerMock(InboxDateSearchTypeResolver.class,
                    new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class)));

            HRMDocumentToProvider lockedRoute = new HRMDocumentToProvider();
            lockedRoute.setHrmDocumentId(10);
            HRMDocumentToProvider allowedRoute1 = new HRMDocumentToProvider();
            allowedRoute1.setHrmDocumentId(20);
            HRMDocumentToProvider allowedRoute2 = new HRMDocumentToProvider();
            allowedRoute2.setHrmDocumentId(20);

            when(toProvDao.findForInbox(anyString(), any(), any(), any(), any(), anyInt(), anyInt(),
                    anyBoolean(), any(), any(), any(), any()))
                    .thenReturn(List.of(lockedRoute, allowedRoute1, allowedRoute2));

            HRMDocumentToDemographic lockedLink = new HRMDocumentToDemographic();
            lockedLink.setDemographicNo(777);
            lockedLink.setHrmDocumentId(10);
            HRMDocumentToDemographic allowedLink = new HRMDocumentToDemographic();
            allowedLink.setDemographicNo(888);
            allowedLink.setHrmDocumentId(20);

            when(toDemoDao.findByHrmDocumentIds(any())).thenReturn(List.of(lockedLink, allowedLink));

            when(secMgr.isAllowedAccessToPatientRecord(any(), eq(777))).thenReturn(false);
            when(secMgr.isAllowedAccessToPatientRecord(any(), eq(888))).thenReturn(true);
            when(secMgr.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
            when(secMgr.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("888"))).thenReturn(true);

            HRMDocument doc20 = new HRMDocument() {
                @Override
                public Integer getId() {
                    return 20;
                }
            };
            doc20.setReportFile("inbox-1.xml");
            doc20.setReportDate(new Date());
            doc20.setTimeReceived(new Date());
            when(docDao.findByIds(eq(List.of(20)))).thenReturn(List.of(doc20));

            Demographic nullHinDemo = new Demographic();
            nullHinDemo.setDemographicNo(888);
            nullHinDemo.setFirstName("FAKE-Baby");
            nullHinDemo.setLastName("FAKE-NoHin");
            nullHinDemo.setSex("F");
            nullHinDemo.setHin(null);
            when(demoMgr.getDemographics(any(), eq(List.of(Integer.valueOf(888))))).thenReturn(List.of(nullHinDemo));

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);

            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                LoggedInInfo info = new LoggedInInfo();
                Collection<LabResultData> results = new HRMResultsData(new HRMResultsData.Collaborators(
                        demoMgr, toProvDao, toDemoDao, docDao, secMgr,
                        new HrmVersionService(docDao, toDemoDao, secMgr),
                        new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class))))
                        .populateHRMdocumentsResultsData(info, "100", "N", null, null, false, 0, 20);

                assertThat(results).hasSize(1);
                LabResultData row = results.iterator().next();
                assertThat(row.segmentID).isEqualTo("20");
                assertThat(row.accessionNumber).isNull();
                assertThat(row.healthNumber).isNull();
                assertThat(row.cancelledReport).isFalse();
                verify(demoMgr, never()).getDemographic(any(), eq(Integer.valueOf(777)));
                verify(demoMgr).getDemographics(any(), eq(List.of(Integer.valueOf(888))));
            }
        }

        @Test
        void shouldPopulatePatientNameFromReport_whenPopulatingUnmatchedHrmResult(@TempDir Path docDir)
                throws Exception {
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Medical Records Report",
                    "DS^Discharge", "FAKE unmatched text", "", "S", "uid-unmatched-1", "D123456");
            Files.writeString(docDir.resolve("unmatched-1.xml"), xml, StandardCharsets.UTF_8);

            HRMDocumentDao docDao = mock(HRMDocumentDao.class);
            registerMock(HRMDocumentDao.class, docDao);

            HRMDocument doc45 = new HRMDocument() {
                @Override
                public Integer getId() {
                    return 45;
                }
            };
            doc45.setReportFile("unmatched-1.xml");
            when(docDao.find(45)).thenReturn(doc45);
            when(docDao.findById(45)).thenReturn(List.of(doc45));

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);

            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                LabResultData data = new LabResultData(LabResultData.HRM);
                data.segmentID = "45";

                LabResultData populated = HRMResultsData.populateHrmResultWithDemographicFromReport(
                        new LoggedInInfo(), data, docDao);
                assertThat(populated).isNotNull();
                assertThat(populated.patientName).isEqualTo("FAKE-Sample, FAKE-Pat");
            }
        }
    }

    @Nested
    @DisplayName("HRMUtil Lazy Resolution and Security Contracts")
    class HrmUtilContractTests {

        @Test
        void shouldRequireReadPrivilegeWithoutStaticConstants_whenCallingHrmUtil() {
            assertThat(HRMUtil.class.getFields()).isEmpty();

            SecurityInfoManager secMgr = mock(SecurityInfoManager.class);
            when(secMgr.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class))).thenReturn(false);
            registerMock(SecurityInfoManager.class, secMgr);

            LoggedInInfo info = new LoggedInInfo();
            assertThatThrownBy(() -> HRMUtil.getHRMDocumentById(info, 1))
                    .isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> HRMUtil.renderHRM(info, 1))
                    .isInstanceOf(SecurityException.class);
        }

        @Test
        void shouldNameTheReportByItsNumberOnly_whenItCannotBeRendered(@TempDir Path docDir) throws Exception {
            Files.copy(Path.of("src/test/resources/hrm/conformance/fake-hrm-binary-rtf.xml"), docDir.resolve("fake.xml"));
            SecurityInfoManager secMgr = mock(SecurityInfoManager.class);
            when(secMgr.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class))).thenReturn(true);
            HRMDocument report = new HRMDocument();
            report.setId(4711);
            report.setReportFile("fake.xml");
            report.setDescription("FAKE Jane, FAKE diagnosis");
            HRMDocumentDao reports = mock(HRMDocumentDao.class);
            when(reports.find(4711)).thenReturn(report);
            when(reports.findById(4711)).thenReturn(List.of(report));
            registerMock(SecurityInfoManager.class, secMgr);
            registerMock(HRMDocumentDao.class, reports);
            registerMock(HRMDocumentToDemographicDao.class, mock(HRMDocumentToDemographicDao.class));
            registerMock(NioFileManager.class, mock(NioFileManager.class));
            registerMock(io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService.class,
                    mock(io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService.class));

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);
            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                assertThatThrownBy(() -> HRMUtil.renderHRM(new LoggedInInfo(), 4711))
                        .isInstanceOf(PDFGenerationException.class)
                        .hasMessage("Unable to render HRM report 4711 to PDF");
            }
        }
    }

    @Nested
    @Tag("spec-fix")
    @DisplayName("Spec-Authorized Behavioral Fixes (#7307 P1, #6928, #6494)")
    class SpecAuthorizedFixTests {

        @Test
        void shouldSetCancelledReportTrue_whenHrmReportResultStatusIsCancelled(@TempDir Path docDir) throws Exception {
            String cancelledXml = buildValidHrmXml(defaultHealthCardXml(), "", "Medical Records Report",
                    "DS^Discharge", "FAKE cancelled text", "", "C", "uid-cancel-1", "D123456");
            Files.writeString(docDir.resolve("cancelled.xml"), cancelledXml, StandardCharsets.UTF_8);

            HRMDocumentDao docDao = mock(HRMDocumentDao.class);
            HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
            HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
            DemographicManager demoMgr = mock(DemographicManager.class);
            SecurityInfoManager secMgr = mock(SecurityInfoManager.class);

            registerMock(HRMDocumentDao.class, docDao);
            registerMock(HRMDocumentToProviderDao.class, toProvDao);
            registerMock(HRMDocumentToDemographicDao.class, toDemoDao);
            registerMock(DemographicManager.class, demoMgr);
            registerMock(SecurityInfoManager.class, secMgr);
            registerMock(HrmVersionService.class, new HrmVersionService(docDao, toDemoDao, secMgr));
            registerMock(InboxDateSearchTypeResolver.class,
                    new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class)));

            HRMDocumentToProvider route = new HRMDocumentToProvider();
            route.setHrmDocumentId(31);
            when(toProvDao.findForInbox(anyString(), any(), any(), any(), any(), anyInt(), anyInt(),
                    anyBoolean(), any(), any(), any(), any())).thenReturn(List.of(route));
            when(toDemoDao.findByHrmDocumentIds(any())).thenReturn(Collections.emptyList());

            HRMDocument doc31 = new HRMDocument() {
                @Override
                public Integer getId() {
                    return 31;
                }
            };
            doc31.setReportFile("cancelled.xml");
            doc31.setReportDate(new Date());
            doc31.setTimeReceived(new Date());
            when(docDao.findByIds(any())).thenReturn(List.of(doc31));

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);

            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                Collection<LabResultData> results = new HRMResultsData(new HRMResultsData.Collaborators(
                        demoMgr, toProvDao, toDemoDao, docDao, secMgr,
                        new HrmVersionService(docDao, toDemoDao, secMgr),
                        new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class))))
                        .populateHRMdocumentsResultsData(new LoggedInInfo(), "100", "N", null, null, false, 0, 20);

                assertThat(results).hasSize(1);
                LabResultData row = results.iterator().next();
                assertThat(row.reportStatus).isEqualTo("C");
                assertThat(row.finalRes).isFalse();
                assertThat(row.cancelledReport)
                        .as("Spec-Authorized Fix #7307 P1: cancelled HRM report must set cancelledReport=true")
                        .isTrue();
            }
        }

        @Test
        void shouldHandleOptionalHealthCardAndFormattedAddressNullSafely_whenExtractingFromHrmReport(
                @TempDir Path docDir) throws Exception {
            String formattedAddress = "      <Address addressType=\"R\">\n"
                    + "        <cdsd:Formatted>123 FAKE Street, Toronto ON</cdsd:Formatted>\n"
                    + "      </Address>\n";
            String xml = buildValidHrmXml("", formattedAddress, "Medical Records Report",
                    "Discharge Summary", "FAKE text without health card", "", "S", "uid-opt-1", "N12345678");

            HRMReport report = parseReportFromXml(docDir, "optional-fields.xml", xml);
            assertThat(report).isNotNull();

            // Spec-Authorized Fix #6928 (BUG-D10-05): optional <HealthCard> must not throw NPE
            assertThatCode(report::getHCN).doesNotThrowAnyException();
            assertThatCode(report::getHCNVersion).doesNotThrowAnyException();
            assertThat(report.getHCN()).isEmpty();
            assertThat(report.getHCNVersion()).isEmpty();

            // Spec-Authorized Fix #6928 (BUG-D10-05): empty OBRContent and formatted address handled safely
            assertThat(HRMReportParser.getAppropriateDateStringFromReport(report)).contains("2025");

            // Spec-Authorized Fix #6928: 8-digit CNO DeliverToUserID (length 9) preserved verbatim
            assertThat(report.getDeliverToUserId()).isEqualTo("N12345678");
        }

        @Test
        void shouldUnmarshalOver100kPredefinedXmlEntities_whenEnforcingJdk25LimitsAndBlockingXxe(
                @TempDir Path docDir) throws Exception {
            // Spec-Authorized Fix #6494: >100,000 predefined &amp; entity references in narrative text
            String largeNarrative = "&amp;".repeat(105_000);
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Medical Records Report",
                    "Discharge Summary", largeNarrative, "", "S", "uid-6494", "D123456");

            OmdCds root = HRMReportParser.unmarshal(
                    new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            assertThat(root).isNotNull();

            HRMReport report = parseReportFromXml(docDir, "large-entities.xml", xml);
            assertThat(report).isNotNull();
            assertThat(report.getFirstReportTextContent()).hasSize(105_000);
        }

        @Test
        void shouldSurviveDeletedCategoryAndDelimiterLessSubClass_whenListingHrmDocuments(@TempDir Path docDir)
                throws Exception {
            String xml = buildValidHrmXml(defaultHealthCardXml(), "", "Medical Records Report",
                    "Discharge Summary", "FAKE discharge summary", "", "S", "uid-util-1", "D123456");
            Files.writeString(docDir.resolve("util-1.xml"), xml, StandardCharsets.UTF_8);

            HRMDocumentDao docDao = mock(HRMDocumentDao.class);
            HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
            HRMCategoryDao catDao = mock(HRMCategoryDao.class);
            SecurityInfoManager secMgr = mock(SecurityInfoManager.class);

            registerMock(HRMDocumentDao.class, docDao);
            registerMock(HRMDocumentToDemographicDao.class, toDemoDao);
            registerMock(HRMCategoryDao.class, catDao);
            registerMock(SecurityInfoManager.class, secMgr);

            when(secMgr.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class))).thenReturn(true);
            when(secMgr.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("500"))).thenReturn(true);
            when(secMgr.hasPrivilegeReadOnly(any(), eq("_hrm"), eq("r"), eq("500"))).thenReturn(true);
            when(secMgr.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("500"))).thenReturn(true);
            when(secMgr.isAllowedAccessToPatientRecord(any(), eq(500))).thenReturn(true);

            HRMDocumentToDemographic link = new HRMDocumentToDemographic();
            link.setDemographicNo(500);
            link.setHrmDocumentId(60);
            when(toDemoDao.findByDemographicNo("500")).thenReturn(List.of(link));
            when(toDemoDao.findByHrmDocumentIds(any())).thenReturn(List.of(link));

            HRMDocument doc60 = new HRMDocument() {
                @Override
                public Integer getId() {
                    return 60;
                }
            };
            doc60.setReportFile("util-1.xml");
            doc60.setHrmCategoryId(9999);
            when(docDao.findByIds(any())).thenReturn(List.of(doc60));
            // Referenced category was deleted
            when(catDao.findByIds(any())).thenReturn(List.of());

            CarlosProperties mockProps = mockDocumentDirProperties(docDir);
            when(mockProps.isOntarioBillingRegion()).thenReturn(true);

            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

                LoggedInInfo info = new LoggedInInfo();
                info.setLocale(Locale.CANADA);
                ArrayList<HashMap<String, ? extends Object>> rows =
                        HRMUtil.listHRMDocuments(info, "report_date", false, "500", false);

                assertThat(rows).hasSize(1);
                // Spec-Authorized Fix #6928 (BUG-D10-05): deleted category yields empty string, not NPE
                assertThat(rows.get(0).get("category")).isEqualTo("");
                // Spec-Authorized Fix #6928 (W3B-D10-07): delimiter-less Medical Records subclass preserved
                assertThat(rows.get(0).get("class_subclass")).isEqualTo("Discharge Summary");
                assertThat(rows.get(0).get("name")).isEqualTo("Discharge Summary");
            }
        }
    }
}
