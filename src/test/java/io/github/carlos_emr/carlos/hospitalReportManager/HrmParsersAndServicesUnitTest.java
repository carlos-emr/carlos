/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import javax.xml.datatype.DatatypeFactory;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRulesType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.DateFullOrPartial;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for Batch 3b HRM parsers, routing services, display-name resolution,
 * chart listing, PDF rendering, and inbox results assembly.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Batch 3b Clean-Room HRM Parsers and Services Unit Tests")
class HrmParsersAndServicesUnitTest extends CarlosUnitTestBase {

    private static String sampleXml(
            String format,
            String contentXml,
            String reportClass,
            String subClass,
            String authorLast,
            String obrXml,
            String status,
            String uid,
            String deliverTo,
            String addressXml) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>FAKE-Alice</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>FAKE-Smith</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1990-03-04</cdsd:FullDate></DateOfBirth>\n"
                + "      <HealthCard>\n"
                + "        <cdsd:Number>1234567890</cdsd:Number>\n"
                + "        <cdsd:Version>CD</cdsd:Version>\n"
                + "        <cdsd:Expirydate>2029-12-31</cdsd:Expirydate>\n"
                + "        <cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode>\n"
                + "      </HealthCard>\n"
                + "      <Gender>F</Gender>\n"
                + "      <UniqueVendorIdSequence>42</UniqueVendorIdSequence>\n"
                + addressXml
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>" + format + "</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content>" + contentXml + "</Content>\n"
                + "      <Class>" + reportClass + "</Class>\n"
                + (subClass != null ? "      <SubClass>" + subClass + "</SubClass>\n" : "")
                + "      <EventDateTime><cdsd:DateTime>2025-05-01T10:00:00</cdsd:DateTime></EventDateTime>\n"
                + "      <AuthorPhysician><cdsd:FirstName>FAKE-Jane</cdsd:FirstName><cdsd:LastName>" + authorLast + "</cdsd:LastName></AuthorPhysician>\n"
                + "      <SendingFacility>FAC1</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>RPT-77</SendingFacilityReportNumber>\n"
                + obrXml
                + "      <ResultStatus>" + status + "</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>" + uid + "</MessageUniqueID>\n"
                + "      <DeliverToUserID>" + deliverTo + "</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Recip</cdsd:FirstName><cdsd:LastName>FAKE-Doctor</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";
    }

    private static HRMReport parseInline(String xml) throws Exception {
        OmdCds root = HRMReportParser.unmarshal(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return new HRMReport(root, "inline.xml", xml);
    }

    @Test
    void shouldExtractBinaryStructuredAddressAndSevenPartAuthor_fromHrmReport() throws Exception {
        byte[] payload = "FAKE-BINARY-BYTES".getBytes(StandardCharsets.UTF_8);
        String b64 = Base64.getEncoder().encodeToString(payload);
        String structuredAddr = "      <Address addressType=\"R\">\n"
                + "        <cdsd:Structured>\n"
                + "          <cdsd:Line1>100 FAKE Ave</cdsd:Line1>\n"
                + "          <cdsd:Line2>Suite 200</cdsd:Line2>\n"
                + "          <cdsd:City>Toronto</cdsd:City>\n"
                + "          <cdsd:CountrySubdivisionCode>CA-ON</cdsd:CountrySubdivisionCode>\n"
                + "          <cdsd:PostalZipCode><cdsd:PostalCode>M5V2T6</cdsd:PostalCode></cdsd:PostalZipCode>\n"
                + "        </cdsd:Structured>\n"
                + "      </Address>\n";

        HRMReport report = parseInline(sampleXml(
                "Binary",
                "<cdsd:Media>" + b64 + "</cdsd:Media>",
                "Medical Records Report",
                "DS^Discharge Summary",
                "100^FAKE-Author^A^M^unused1^unused2^MD",
                "",
                "S",
                "uid-bin-1",
                "D123456",
                structuredAddr));

        assertThat(report.isBinary()).isTrue();
        assertThat(report.getBinaryContent()).isEqualTo(payload);
        assertThat(report.getFirstReportTextContent()).isEqualTo(b64);
        assertThat(report.getAddressLine1()).isEqualTo("100 FAKE Ave");
        assertThat(report.getAddressLine2()).isEqualTo("Suite 200");
        assertThat(report.getAddressCity()).isEqualTo("Toronto");
        assertThat(report.getCountrySubDivisionCode()).isEqualTo("CA-ON");
        assertThat(report.getPostalCode()).isEqualTo("M5V2T6");
        assertThat(report.getZipCode()).isEmpty();
        assertThat(report.getHCNExpiryDate()).isNotNull();
        assertThat(report.getMediaType()).isEqualTo("Download");
        assertThat(report.getPersonStatus()).isEqualTo("A");
        assertThat(report.getUniqueVendorIdSequence()).isEqualTo("42");
        assertThat(report.getFirstReportAuthorPhysician())
                .containsExactly("100", "FAKE-Author", "A", "M", "MD");
    }

    @Test
    void shouldSelectDateFullOrPartialInPriorityOrder() throws Exception {
        DatatypeFactory factory = DatatypeFactory.newInstance();
        DateFullOrPartial dfp = new DateFullOrPartial();
        dfp.setYearOnly(factory.newXMLGregorianCalendar("2020"));
        assertThat(HrmReportDateFormatter.selectCalendar(dfp).getYear()).isEqualTo(2020);

        dfp.setYearMonth(factory.newXMLGregorianCalendar("2021-05"));
        assertThat(HrmReportDateFormatter.selectCalendar(dfp).getYear()).isEqualTo(2021);

        dfp.setFullDate(factory.newXMLGregorianCalendar("2022-06-07"));
        assertThat(HrmReportDateFormatter.selectCalendar(dfp).getYear()).isEqualTo(2022);

        dfp.setDateTime(factory.newXMLGregorianCalendar("2023-07-08T12:30:00"));
        assertThat(HrmReportDateFormatter.selectCalendar(dfp).getYear()).isEqualTo(2023);
        assertThat(HrmReportDateFormatter.selectCalendar(null)).isNull();
    }

    @Test
    void shouldRejectEscapingSymlinkAndRecordMissingFile_inParseReport(@TempDir Path tempRoot) throws Exception {
        Path docDir = Files.createDirectory(tempRoot.resolve("docs"));
        Path outside = Files.writeString(tempRoot.resolve("outside.xml"), "<OmdCds/>", StandardCharsets.UTF_8);
        Path symlink = Files.createSymbolicLink(docDir.resolve("escape.xml"), outside);

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty("DOCUMENT_DIR")).thenReturn(docDir.toString());

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

            List<Throwable> symlinkErrors = new ArrayList<>();
            assertThat(HRMReportParser.parseReport(new LoggedInInfo(), symlink.getFileName().toString(), symlinkErrors))
                    .isNull();
            assertThat(symlinkErrors).hasSize(1);
            assertThat(symlinkErrors.get(0)).isInstanceOf(SecurityException.class);

            List<Throwable> missingErrors = new ArrayList<>();
            assertThat(HRMReportParser.parseReport(new LoggedInInfo(), "does-not-exist.xml", missingErrors))
                    .isNull();
            assertThat(missingErrors).hasSize(1);
            assertThat(missingErrors.get(0)).isInstanceOf(FileNotFoundException.class);
        }
    }

    @Test
    void shouldPersistActiveFirstSubClassOnly_whenRoutingImagingReportToSubClass() throws Exception {
        HrmDocumentSubClassDao subClassDao = mock(HrmDocumentSubClassDao.class);
        registerMock(HrmDocumentSubClassDao.class, subClassDao);

        String twoObrs = "      <OBRContent>\n"
                + "        <AccompanyingSubClass>XR</AccompanyingSubClass>\n"
                + "        <AccompanyingMnemonic>CXR</AccompanyingMnemonic>\n"
                + "        <AccompanyingDescription>Chest</AccompanyingDescription>\n"
                + "        <ObservationDateTime><cdsd:DateTime>2025-05-02T11:00:00</cdsd:DateTime></ObservationDateTime>\n"
                + "      </OBRContent>\n"
                + "      <OBRContent>\n"
                + "        <AccompanyingSubClass>CT</AccompanyingSubClass>\n"
                + "        <AccompanyingMnemonic>CTH</AccompanyingMnemonic>\n"
                + "        <AccompanyingDescription>Head</AccompanyingDescription>\n"
                + "      </OBRContent>\n";
        HRMReport imaging = parseInline(sampleXml(
                "Text", "<cdsd:TextContent>FAKE</cdsd:TextContent>",
                "Diagnostic Imaging Report", "XR", "FAKE-Author", twoObrs, "S", "uid-sc", "D123456", ""));

        HRMReportParser.routeReportToSubClass(imaging, 55);

        ArgumentCaptor<HRMDocumentSubClass> captor = ArgumentCaptor.forClass(HRMDocumentSubClass.class);
        verify(subClassDao, times(2)).persist(captor.capture());
        List<HRMDocumentSubClass> saved = captor.getAllValues();
        assertThat(saved.get(0).isActive()).isTrue();
        assertThat(saved.get(0).getSubClassMnemonic()).isEqualTo("CXR");
        assertThat(saved.get(0).getSubClassDateTime()).isNotNull();
        assertThat(saved.get(1).isActive()).isFalse();
        assertThat(saved.get(1).getSubClassMnemonic()).isEqualTo("CTH");
        assertThat(saved.get(1).getSubClassDateTime()).isNull();
    }

    @Test
    void shouldPromoteMrpRowApplyQueensTaggingAndForwardHrmRules_whenRoutingToProvider() throws Exception {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        DemographicDao demographicDao = mock(DemographicDao.class);
        DemographicCustDao demographicCustDao = mock(DemographicCustDao.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);

        registerMock(HRMDocumentDao.class, docDao);
        registerMock(HRMDocumentToProviderDao.class, toProvDao);
        registerMock(ProviderDao.class, providerDao);
        registerMock(IncomingLabRulesDao.class, rulesDao);
        registerMock(DemographicDao.class, demographicDao);
        registerMock(DemographicCustDao.class, demographicCustDao);
        registerMock(PlatformTransactionManager.class, txMgr);

        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(docDao.findForUpdate(70)).thenReturn(new HRMDocument());

        Provider direct = new Provider();
        direct.setProviderNo("101");
        when(providerDao.getProviderByPractitionerNo("123456")).thenReturn(direct);

        Provider mrp = new Provider();
        mrp.setProviderNo("202");
        Demographic demo = new Demographic();
        demo.setDemographicNo(500);
        demo.setProvider(mrp);
        when(demographicDao.searchDemographicByHIN("1234567890")).thenReturn(List.of(demo));

        DemographicCust cust = new DemographicCust();
        cust.setResident("303");
        when(demographicCustDao.findAllByDemographicNumber(500)).thenReturn(List.of(cust));

        // Provider 101 already has an MRP-tagged row that should be promoted (mrpDemographicNo -> null)
        HRMDocumentToProvider mrpTaggedRow = new HRMDocumentToProvider();
        mrpTaggedRow.setHrmDocumentId(70);
        mrpTaggedRow.setProviderNo("101");
        mrpTaggedRow.setMrpDemographicNo(500);
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(70, "101")).thenReturn(List.of(mrpTaggedRow));
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(70, "202")).thenReturn(Collections.emptyList());
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(70, "303")).thenReturn(Collections.emptyList());
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(70, "404")).thenReturn(Collections.emptyList());

        IncomingLabRules hrmRule = new IncomingLabRules();
        hrmRule.setFrwdProviderNo("404");
        IncomingLabRulesType hrmType = new IncomingLabRulesType();
        hrmType.setType("HRM");
        hrmRule.setForwardTypes(new ArrayList<>(List.of(hrmType)));
        when(rulesDao.findCurrentByProviderNo("101")).thenReturn(List.of(hrmRule));
        when(rulesDao.findCurrentByProviderNo("202")).thenReturn(Collections.emptyList());
        when(rulesDao.findCurrentByProviderNo("303")).thenReturn(Collections.emptyList());

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.isPropertyActive("queens_resident_tagging")).thenReturn(true);

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

            HRMReport report = parseInline(sampleXml(
                    "Text", "<cdsd:TextContent>FAKE</cdsd:TextContent>",
                    "Medical Records Report", "DS^Note", "FAKE-Author", "", "S", "uid-route", "D123456", ""));

            assertThat(HRMReportParser.routeReportToProvider(report, 70)).isTrue();
            assertThat(mrpTaggedRow.getMrpDemographicNo()).isNull();
            verify(toProvDao).merge(mrpTaggedRow);
            verify(toProvDao).persist(any(HRMDocumentToProvider.class));
        }
    }

    @Test
    void shouldPreferActiveSubClassAndListMappingsAndHandleRenderError_inHrmUtil(@TempDir Path docDir) throws Exception {
        String obr = "      <OBRContent>\n"
                + "        <AccompanyingSubClass>XR</AccompanyingSubClass>\n"
                + "        <AccompanyingMnemonic>CXR</AccompanyingMnemonic>\n"
                + "        <AccompanyingDescription>Chest</AccompanyingDescription>\n"
                + "      </OBRContent>\n";
        String xml = sampleXml(
                "Text", "<cdsd:TextContent>FAKE imaging</cdsd:TextContent>",
                "Diagnostic Imaging Report", "XR", "FAKE-Author", obr, "C", "uid-di-1", "D123456", "");
        Files.writeString(docDir.resolve("di-1.xml"), xml, StandardCharsets.UTF_8);

        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
        HrmDocumentSubClassDao subClassDao = mock(HrmDocumentSubClassDao.class);
        HrmSubClassMappingDao mappingDao = mock(HrmSubClassMappingDao.class);
        SecurityInfoManager secMgr = mock(SecurityInfoManager.class);
        NioFileManager nioMgr = mock(NioFileManager.class);

        registerMock(HRMDocumentDao.class, docDao);
        registerMock(HRMDocumentToDemographicDao.class, toDemoDao);
        registerMock(HrmDocumentSubClassDao.class, subClassDao);
        registerMock(HrmSubClassMappingDao.class, mappingDao);
        registerMock(SecurityInfoManager.class, secMgr);
        registerMock(NioFileManager.class, nioMgr);

        when(secMgr.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class))).thenReturn(true);
        when(toDemoDao.findByHrmDocumentId(88)).thenReturn(Collections.emptyList());

        HRMDocument doc = new HRMDocument();
        ReflectionTestUtils.setField(doc, "id", 88);
        doc.setReportFile("di-1.xml");
        doc.setReportType("Diagnostic Imaging Report");
        doc.setReportStatus("C");
        when(docDao.find(88)).thenReturn(doc);
        when(docDao.findById(88)).thenReturn(List.of(doc));

        HRMDocumentSubClass inactiveFirst = new HRMDocumentSubClass();
        ReflectionTestUtils.setField(inactiveFirst, "id", 1);
        inactiveFirst.setSubClass("OLD");
        inactiveFirst.setSubClassMnemonic("OLDM");
        inactiveFirst.setSendingFacilityId("FAC1");
        inactiveFirst.setActive(false);

        HRMDocumentSubClass activeSecond = new HRMDocumentSubClass();
        ReflectionTestUtils.setField(activeSecond, "id", 2);
        activeSecond.setSubClass("MRI");
        activeSecond.setSubClassMnemonic("MRIB");
        activeSecond.setSendingFacilityId("FAC1");
        activeSecond.setActive(true);
        when(subClassDao.findByHrmDocumentId(88)).thenReturn(List.of(inactiveFirst, activeSecond));

        HRMCategory cat = new HRMCategory();
        cat.setCategoryName("Imaging");
        HrmSubClassMapping mapping = new HrmSubClassMapping();
        ReflectionTestUtils.setField(mapping, "id", 9);
        mapping.setSendingFacilityId("FAC1");
        mapping.setClassName("Diagnostic Imaging Report");
        mapping.setSubClassName("MRI");
        mapping.setSubClassMnemonic("MRIB");
        mapping.setSubClassDescription("MRI Brain Preferred");
        mapping.setHrmCategory(cat);
        when(mappingDao.findApplicable("Diagnostic Imaging Report", "MRI", "MRIB", "FAC1"))
                .thenReturn(mapping);
        when(mappingDao.findAll()).thenReturn(List.of(mapping));

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty("DOCUMENT_DIR")).thenReturn(docDir.toString());

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

            LoggedInInfo info = new LoggedInInfo();
            HRMDocument loaded = HRMUtil.getHRMDocumentById(info, 88);
            assertThat(loaded).isNotNull();
            assertThat(loaded.getDisplayName()).isEqualTo("(Cancelled) MRI Brain Preferred");

            ArrayList<HashMap<String, ? extends Object>> mappings = HRMUtil.listMappings();
            assertThat(mappings).hasSize(1);
            HashMap<String, ? extends Object> row = mappings.get(0);
            assertThat(row.get("id")).isEqualTo("FAC1");
            assertThat(row.get("sub_class")).isEqualTo("MRI");
            assertThat(row.get("class")).isEqualTo("Diagnostic Imaging Report");
            assertThat(row.get("category")).isEqualTo(cat);
            assertThat(row.get("mnemonic")).isEqualTo("MRIB");
            assertThat(row.get("description")).isEqualTo("MRI Brain Preferred");
            assertThat(row.get("mappingId")).isEqualTo(9);

            when(nioMgr.saveTempFile(anyString(), any(ByteArrayOutputStream.class)))
                    .thenThrow(new java.io.IOException("disk full"));
            assertThatThrownBy(() -> HRMUtil.renderHRM(info, 88))
                    .isInstanceOf(PDFGenerationException.class)
                    .hasMessage("Error Details: HRM [(Cancelled) MRI Brain Preferred] could not be converted into a PDF");
        }
    }

    @Test
    void shouldNormalizeProviderStatusAndEnrichUnlinkedPatientName_inHrmResultsData(@TempDir Path docDir)
            throws Exception {
        String xml = sampleXml(
                "Text", "<cdsd:TextContent>FAKE</cdsd:TextContent>",
                "Medical Records Report", "DS^Note", "FAKE-Author", "", "S", "uid-enrich", "D123456", "");
        Files.writeString(docDir.resolve("enrich.xml"), xml, StandardCharsets.UTF_8);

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

        when(toProvDao.findForInbox(eq("-1"), isNull(), any(), isNull(), isNull(), eq(2), eq(1),
                eq(false), eq(0), eq(20), isNull())).thenReturn(Collections.emptyList());

        Collection<LabResultData> empty = new HRMResultsData().populateHRMdocumentsResultsData(
                new LoggedInInfo(), "0", "FAKE", null, null, null, "A", null, null, false, 0, 20);
        assertThat(empty).isEmpty();
        verify(demoMgr).checkPrivilege(any(), eq(SecurityInfoManager.READ));

        HRMDocument doc = new HRMDocument();
        ReflectionTestUtils.setField(doc, "id", 99);
        doc.setReportFile("enrich.xml");
        when(docDao.find(99)).thenReturn(doc);

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty("DOCUMENT_DIR")).thenReturn(docDir.toString());

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

            LabResultData row = new LabResultData(LabResultData.HRM);
            row.segmentID = "99";
            row.patientName = "Not, Assigned";
            HRMResultsData.populateHrmResultWithDemographicFromReport(new LoggedInInfo(), row);
            assertThat(row.patientName).isEqualTo("FAKE-Smith, FAKE-Alice");
        }
    }

    @Test
    void shouldAuditAndReturnEmpty_whenPatientIsLockedOutInListHrmDocuments() {
        SecurityInfoManager secMgr = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, secMgr);
        when(secMgr.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class))).thenReturn(true);
        when(secMgr.isAllowedAccessToPatientRecord(any(), eq(777))).thenReturn(false);

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.isOntarioBillingRegion()).thenReturn(true);

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(mockProps);

            LoggedInInfo info = new LoggedInInfo();
            info.setLocale(Locale.CANADA);
            assertThat(HRMUtil.listHRMDocuments(info, "report_date", false, "777", false)).isEmpty();
            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                    eq(info), eq(LogConst.NORIGHT), eq(LogConst.CON_HRM), isNull(), eq("777"), isNull()));
        }
    }
}
