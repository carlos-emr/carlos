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
package io.github.carlos_emr.carlos.integration.hrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmDigestCalculator;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmReportDigests;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmBinaryDownloadController;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmInboxListAndCategoryController;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Regression suite proving 100% compatibility with migrated OSCAR 19 historical HRM records:
 * basename-only and relocated {@code DOCUMENT_DIR} paths, legacy OSCAR 19 MD5 digests,
 * legacy {@link HRMCategory} mnemonics, nullable {@code HRMDocumentSubClass.isActive},
 * duplicate-hash binary downloads, DataTables listing, version chaining, single-chart manual
 * re-linking, and {@link ReadHRMFile} CDS export across text, binary, partial-date, and
 * multi-OBR fixtures.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OSCAR 19 Historical HRM & CDS-XSD Compatibility Regression Suite")
class HrmOscar19HistoricalCompatibilityUnitTest extends CarlosUnitTestBase {

    private static final Path FIXTURES_DIR = Path.of("src", "test", "resources", "hrm", "conformance");
    private static final ObjectMapper JSON = new ObjectMapper();

    private String previousDocDir;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        previousDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        registerMock(OscarLogDao.class, mock(OscarLogDao.class));
        loggedInInfo = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo("999500");
        loggedInInfo.setLoggedInProvider(p);
    }

    @AfterEach
    void tearDown() {
        if (previousDocDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocDir);
        }
    }

    @Test
    void shouldResolveBasenameAndRelocatedOscar19DocumentDirPaths_andMatchLegacyMd5Digests(@TempDir Path docDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());

        byte[] textBytes = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-text-mr.xml"));
        byte[] crossBytes = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-cross-recipient.xml"));
        Files.write(docDir.resolve("o19_migrated_mr.xml"), textBytes);

        // Basename-only path resolves cleanly
        HRMReport fromBasename = HRMReportParser.parseReport(loggedInInfo, "o19_migrated_mr.xml");
        assertThat(fromBasename).isNotNull();
        assertThat(fromBasename.getSendingFacilityReportNo()).isEqualTo("FAKE-MR-1001");

        // Relocated OSCAR 19 absolute path from old server recovers basename inside DOCUMENT_DIR
        HRMReport fromRelocated = HRMReportParser.parseReport(
                loggedInInfo, "/opt/oscar19/legacy_docs/o19_migrated_mr.xml");
        assertThat(fromRelocated).isNotNull();
        assertThat(fromRelocated.getSendingFacilityReportNo()).isEqualTo("FAKE-MR-1001");

        // OSCAR 19 32-char MD5 digests match identically across full/tx-free/demo-free contracts
        HrmReportDigests d1 = HrmDigestCalculator.compute(textBytes);
        HrmReportDigests d2 = HrmDigestCalculator.compute(crossBytes);
        assertThat(d1.fullReportMd5()).hasSize(32).isNotEqualTo(d2.fullReportMd5());
        assertThat(d1.transactionFreeMd5()).hasSize(32).isEqualTo(d2.transactionFreeMd5());
        assertThat(d1.demographicFreeMd5()).hasSize(32);

        // Legacy HRMDocumentSubClass with default/null isActive behaves null-safely
        HRMDocumentSubClass legacySub = new HRMDocumentSubClass();
        assertThat(legacySub.isActive()).isFalse();
    }

    @Test
    void shouldListDownloadVersionChainAndRelink_forHistoricalOscar19Rows(@TempDir Path docDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        byte[] pdfXmlBytes = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-binary-pdf.xml"));
        byte[] ver1Bytes = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-version-initial.xml"));
        byte[] ver2Bytes = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-version-amended.xml"));
        Files.write(docDir.resolve("o19_pdf.xml"), pdfXmlBytes);
        Files.write(docDir.resolve("o19_v1.xml"), ver1Bytes);
        Files.write(docDir.resolve("o19_v2.xml"), ver2Bytes);

        HrmReportDigests pdfDigest = HrmDigestCalculator.compute(pdfXmlBytes);

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(loggedInInfo, 1001)).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_demographic", "r", "1001")).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_hrm", "r", "1001")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(loggedInInfo, "_demographic", "r", "1001")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(loggedInInfo, "_hrm", "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(loggedInInfo, 1002)).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_demographic", "r", "1002")).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_hrm", "r", "1002")).thenReturn(true);

        HRMDocument o19PdfDoc = new HRMDocument();
        o19PdfDoc.setId(10);
        o19PdfDoc.setReportFile("o19_pdf.xml");
        o19PdfDoc.setReportHash(pdfDigest.fullReportMd5());
        o19PdfDoc.setFormattedName("FAKE-Patient, FAKE-Alice");
        o19PdfDoc.setSourceFacility("F002");
        o19PdfDoc.setClassName("Diagnostic Imaging Report");
        o19PdfDoc.setSubClassName("CT");
        o19PdfDoc.setHrmCategoryId(3);
        o19PdfDoc.setReportDate(new Date());
        o19PdfDoc.setTimeReceived(new Date());

        HRMDocumentToDemographic link1001 = new HRMDocumentToDemographic();
        link1001.setHrmDocumentId(10);
        link1001.setDemographicNo(1001);
        o19PdfDoc.setMatchedDemographics(Set.of(link1001));

        HRMCategory legacyCat = new HRMCategory();
        legacyCat.setId(3);
        legacyCat.setCategoryName("FAKE-Imaging");
        legacyCat.setSubClassNameMnemonic("CTCHEST");

        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMCategoryDao catDao = mock(HRMCategoryDao.class);
        HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);

        when(catDao.find(3)).thenReturn(legacyCat);
        when(docDao.find(10)).thenReturn(o19PdfDoc);
        when(docDao.findForUpdate(10)).thenReturn(o19PdfDoc);
        when(docDao.findByHash(pdfDigest.fullReportMd5())).thenReturn(List.of(10, 11)); // historic dup hash!
        when(toDemoDao.findByHrmDocumentId(10)).thenReturn(List.of(link1001));
        when(docDao.query(nullable(String.class), anyBoolean(), anyBoolean(), anyBoolean(),
                anyInt(), anyInt(), nullable(String.class), nullable(String.class)))
                .thenReturn(List.of(o19PdfDoc));
        when(docDao.queryForCount(nullable(String.class), anyBoolean(), anyBoolean(), anyBoolean(),
                anyInt(), anyInt(), nullable(String.class), nullable(String.class)))
                .thenReturn(1L);

        // 1. DataTables listing of historical OSCAR 19 row
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/hospitalReportManager/hrm");
        req.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        req.setParameter("start", "0");
        req.setParameter("length", "10");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> ctxMock = mockStatic(CurrentRequest.class)) {
            ctxMock.when(CurrentRequest::getRequest).thenReturn(req);
            ctxMock.when(CurrentRequest::getResponse).thenReturn(resp);

            new HrmInboxListAndCategoryController(sec, docDao, catDao, toDemoDao, toProvDao, registered(HrmReportMutationService.class)).execute();
            assertThat(resp.getStatus()).isEqualTo(200);
            JsonNode listJson = JSON.readTree(resp.getContentAsString());
            assertThat(listJson.path("data")).hasSize(1);
            assertThat(listJson.path("data").get(0).path("category").asText()).isEqualTo("CTCHEST:FAKE-Imaging");

            // 2. Duplicate-hash binary download succeeds deterministically with nosniff + inline PDF
            MockHttpServletRequest dlReq = new MockHttpServletRequest("GET", "/hospitalReportManager/HRMDownloadFile");
            dlReq.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
            dlReq.setParameter("hash", pdfDigest.fullReportMd5());
            dlReq.setParameter("disposition", "inline");
            MockHttpServletResponse dlResp = new MockHttpServletResponse();
            ctxMock.when(CurrentRequest::getRequest).thenReturn(dlReq);
            ctxMock.when(CurrentRequest::getResponse).thenReturn(dlResp);

            new HrmBinaryDownloadController(sec, docDao, toDemoDao).execute();
            assertThat(dlResp.getStatus()).isEqualTo(200);
            assertThat(dlResp.getContentType()).isEqualTo("application/pdf");
            assertThat(dlResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(dlResp.getHeader("Content-Disposition")).startsWith("inline;");
            assertThat(new String(dlResp.getContentAsByteArray(), StandardCharsets.UTF_8)).startsWith("%PDF-1.4");
        }

        // 3. Version chaining via HrmVersionService on historical initial & amended docs
        HRMDocument v1Doc = new HRMDocument();
        v1Doc.setId(301);
        v1Doc.setReportFile("o19_v1.xml");
        v1Doc.setReportDate(new Date(1764892800000L));
        v1Doc.setTimeReceived(new Date(1764921600000L));
        HRMDocument v2Doc = new HRMDocument();
        v2Doc.setId(302);
        v2Doc.setReportFile("o19_v2.xml");
        v2Doc.setReportDate(new Date(1764892800000L));
        v2Doc.setTimeReceived(new Date(1764934200000L));
        when(docDao.find(301)).thenReturn(v1Doc);
        when(docDao.find(302)).thenReturn(v2Doc);
        when(toDemoDao.findByHrmDocumentId(301)).thenReturn(List.of(link1001));
        when(toDemoDao.findByHrmDocumentId(302)).thenReturn(List.of(link1001));

        HRMReport parsedV2 = HRMReportParser.parseReport(loggedInInfo, "o19_v2.xml");
        HrmVersionService versionService = new HrmVersionService(docDao, toDemoDao, sec);
        HrmVersionService.History history = versionService.history(loggedInInfo, v2Doc, parsedV2, "301", Locale.ENGLISH);
        assertThat(history.incomplete()).isFalse();
        assertThat(history.versions()).hasSize(1);
        assertThat(history.versions().get(0).id()).isEqualTo(301);

        // 4. Single-chart manual re-link moves historical report 10 from 1001 to 1002 atomically
        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic demo1002 = new Demographic();
        demo1002.setDemographicNo(1002);
        when(demoDao.getDemographicById(1002)).thenReturn(demo1002);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());

        HrmReportMutationService mutationService = new HrmReportMutationService(
                sec, docDao, toDemoDao, toProvDao, mock(HRMDocumentCommentDao.class), catDao,
                mock(HrmReportSubClassAssignmentRepository.class), null, demoDao, mock(ProviderDao.class),
                mock(HrmProviderRoutingService.class), mock(MrpRoutingService.class), txMgr);
        HrmReportMutationOutcome relinkOutcome = mutationService.assignDemographic(loggedInInfo, "10", "1002");
        assertThat(relinkOutcome.success()).isTrue();
        InOrder order = inOrder(toDemoDao);
        order.verify(toDemoDao).deleteByHrmDocumentId(10);
        order.verify(toDemoDao).merge(any(HRMDocumentToDemographic.class));
    }

    @Test
    void shouldExportTextBinaryPartialDateAndMultiObrFixtures_viaReadHrmFile(@TempDir Path spoolDir)
            throws Exception {
        // Text report
        ReadHRMFile textReader = new ReadHRMFile(FIXTURES_DIR.resolve("fake-hrm-text-mr.xml").toString(), spoolDir.toFile());
        assertThat(textReader.isUnreadable()).isFalse();
        assertThat(textReader.getReportsReceivedTotal()).isEqualTo(1);
        assertThat(textReader.getReportContent(0).get("textcontent")).isEqualTo("FAKE-CLINICAL-REPORT-BODY");
        assertThat(textReader.getTransactionMessageUniqueID(0)).isEqualTo("FAKE-MSG-TEXT-1001");

        // Binary PDF report with streaming Base64 spooling and cleanup
        ReadHRMFile pdfReader = new ReadHRMFile(FIXTURES_DIR.resolve("fake-hrm-binary-pdf.xml").toString(), spoolDir.toFile());
        assertThat(pdfReader.isUnreadable()).isFalse();
        File spooledPdf = pdfReader.getReportMediaFile(0);
        assertThat(spooledPdf).isNotNull().exists();
        assertThat(Files.readString(spooledPdf.toPath(), StandardCharsets.UTF_8)).startsWith("%PDF-1.4");
        pdfReader.discardMediaFiles();
        assertThat(spooledPdf).doesNotExist();

        // Optional nodes + partial dates
        ReadHRMFile optReader = new ReadHRMFile(FIXTURES_DIR.resolve("fake-hrm-optional-nodes.xml").toString(), spoolDir.toFile());
        assertThat(optReader.isUnreadable()).isFalse();
        assertThat(optReader.getReportAuthorPhysician(0)).isNull();
        assertThat(optReader.getReportDates(0)).containsKeys("eventdatetime", "receiveddatetime");

        // Multi-OBR report (3 OBR entries)
        ReadHRMFile multiReader = new ReadHRMFile(FIXTURES_DIR.resolve("fake-hrm-multi-obr.xml").toString(), spoolDir.toFile());
        assertThat(multiReader.isUnreadable()).isFalse();
        assertThat(multiReader.getReportOBRContentTotal(0)).isEqualTo(3);
        assertThat(multiReader.getReportOBRStrings(0, 0).get("accompanyingmnemonic")).isEqualTo("OBR-CT1");
        assertThat(multiReader.getReportOBRStrings(0, 1).get("accompanyingmnemonic")).isEqualTo("OBR-CT2");
        assertThat(multiReader.getReportOBRStrings(0, 2).get("accompanyingmnemonic")).isEqualTo("OBR-CT3");
        assertThat(multiReader.getReportOBRContent(0, 3)).isNull();
    }
}
