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
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.Action;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Pure black-box characterization tests for Track 2 Batch 9b external contracts:
 * {@code hospitalReportManager/hrm}, {@code hospitalReportManager/HRMDownloadFile},
 * {@link ReadHRMFile}, and HRM Admin UI Struts wiring.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 9b HRM v4.3 Actions, Download, Export Reader and Admin UI Characterization")
class Batch9bCharacterizationTest extends CarlosUnitTestBase {

    private static final String STRUTS_DOCUMENT_XML = "struts-document.xml";
    private static final String STRUTS_ADMIN_XML = "struts-admin.xml";
    private static final String HRM_ACTION = "hospitalReportManager/hrm";
    private static final String HRM_DOWNLOAD_ACTION = "hospitalReportManager/HRMDownloadFile";
    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMCategoryDao hrmCategoryDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private OscarLogDao oscarLogDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmCategoryDao = mock(HRMCategoryDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        oscarLogDao = mock(OscarLogDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMCategoryDao.class, hrmCategoryDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(OscarLogDao.class, oscarLogDao);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        io.github.carlos_emr.carlos.commn.model.Provider provider =
                new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        request.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Nested
    @DisplayName("hospitalReportManager/hrm endpoint contract")
    class HrmListAndCategoryContract {

        @Test
        void shouldWireCleanRoomAction_forHrmEndpoint() throws IOException {
            Optional<String> actionClass = StrutsActionDispatchTestHarness.resolveActionClass(
                    STRUTS_DOCUMENT_XML, HRM_ACTION);
            assertThat(actionClass).isPresent();
            assertThat(actionClass.get()).doesNotContain("CleanRoomPending");
        }

        @Test
        void shouldReturn410Gone_forGetConfidentialityStatement() throws Exception {
            request.setMethod("GET");
            request.setParameter("method", "getConfidentialityStatement");
            Action action = (Action) StrutsActionDispatchTestHarness.instantiateAction(STRUTS_DOCUMENT_XML, HRM_ACTION);
            action.execute();
            assertThat(response.getStatus()).isEqualTo(410);
        }

        @Test
        void shouldReturn405OnGetAnd410OnPost_forSaveConfidentialityStatement() throws Exception {
            request.setMethod("GET");
            request.setParameter("method", "saveConfidentialityStatement");
            Action getAction = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                    STRUTS_DOCUMENT_XML, HRM_ACTION);
            getAction.execute();
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).contains("POST");

            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
            request.setMethod("POST");
            Action postAction = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                    STRUTS_DOCUMENT_XML, HRM_ACTION);
            postAction.execute();
            assertThat(response.getStatus()).isEqualTo(410);
        }

        @Test
        void shouldRejectGet_forSaveCategoryMutation() throws Exception {
            request.setMethod("GET");
            request.setParameter("method", "saveCategory");
            Action action = (Action) StrutsActionDispatchTestHarness.instantiateAction(STRUTS_DOCUMENT_XML, HRM_ACTION);
            action.execute();
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).contains("POST");
        }

        @Test
        void shouldReturnCategoriesJson_forSearchCategoryWithPrivilege() throws Exception {
            when(securityInfoManager.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class)))
                    .thenReturn(true);
            HRMCategory cat = new HRMCategory();
            cat.setId(7);
            cat.setSubClassNameMnemonic("FAKE-MN");
            cat.setCategoryName("FAKE-Discharge");
            when(hrmCategoryDao.search("FAKE")).thenReturn(List.of(cat));

            request.setMethod("GET");
            request.setParameter("method", "searchCategory");
            request.setParameter("query", "FAKE");
            Action action = (Action) StrutsActionDispatchTestHarness.instantiateAction(STRUTS_DOCUMENT_XML, HRM_ACTION);
            action.execute();

            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode root = JSON.readTree(response.getContentAsString());
            assertThat(root.path("results")).hasSize(1);
            assertThat(root.path("results").get(0).path("mnemonic").asText()).isEqualTo("FAKE-MN");
        }

        @Test
        void shouldRejectNonNumericDrawAndHandleUnmappedOrderColumn_withoutThrowing() throws Exception {
            when(securityInfoManager.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class)))
                    .thenReturn(true);

            request.setMethod("GET");
            request.setParameter("start", "0");
            request.setParameter("length", "10");
            request.setParameter("draw", "not-a-number");
            Action badDrawAction = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                    STRUTS_DOCUMENT_XML, HRM_ACTION);
            badDrawAction.execute();
            assertThat(response.getStatus()).isEqualTo(400);

            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
            request = new MockHttpServletRequest();
            request.setMethod("GET");
            request.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
            request.setParameter("start", "0");
            request.setParameter("length", "10");
            request.setParameter("draw", "2");
            request.setParameter("order[0][column]", "99");
            request.setParameter("order[0][dir]", "asc");
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);

            when(hrmDocumentDao.query(nullable(String.class), anyBoolean(), anyBoolean(), anyBoolean(),
                    anyInt(), anyInt(), nullable(String.class), nullable(String.class)))
                    .thenReturn(List.of());
            when(hrmDocumentDao.queryForCount(nullable(String.class), anyBoolean(), anyBoolean(), anyBoolean(),
                    anyInt(), anyInt(), nullable(String.class), nullable(String.class)))
                    .thenReturn(0L);

            Action unmappedOrderAction = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                    STRUTS_DOCUMENT_XML, HRM_ACTION);
            unmappedOrderAction.execute();
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode payload = JSON.readTree(response.getContentAsString());
            assertThat(payload.path("draw").asInt()).isEqualTo(2);
            assertThat(payload.path("data").isArray()).isTrue();
        }
    }

    @Nested
    @DisplayName("hospitalReportManager/HRMDownloadFile endpoint contract")
    class HrmDownloadContract {

        @Test
        void shouldWireCleanRoomAction_forDownloadEndpoint() throws IOException {
            Optional<String> actionClass = StrutsActionDispatchTestHarness.resolveActionClass(
                    STRUTS_DOCUMENT_XML, HRM_DOWNLOAD_ACTION);
            assertThat(actionClass).isPresent();
            assertThat(actionClass.get()).doesNotContain("CleanRoomPending");
        }

        @Test
        void shouldReturn400WhenMissingHashAndId_and404WhenUnknownHash() throws Exception {
            when(securityInfoManager.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class)))
                    .thenReturn(true);

            Action missingAction = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                    STRUTS_DOCUMENT_XML, HRM_DOWNLOAD_ACTION);
            missingAction.execute();
            assertThat(response.getStatus()).isEqualTo(400);

            response = new MockHttpServletResponse();
            servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
            request.setParameter("hash", "deadbeef000000000000000000000000");
            when(hrmDocumentDao.findByHash("deadbeef000000000000000000000000")).thenReturn(List.of());

            Action missingDocAction = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                    STRUTS_DOCUMENT_XML, HRM_DOWNLOAD_ACTION);
            missingDocAction.execute();
            assertThat(response.getStatus()).isEqualTo(404);
        }

        @Test
        void shouldHandleDuplicateHashAndEnforceInlineAllowlist_onBinaryDownload() throws Exception {
            when(securityInfoManager.hasPrivilege(any(), eq("_hrm"), eq("r"), nullable(String.class)))
                    .thenReturn(true);
            when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), anyString()))
                    .thenReturn(true);

            String dupHash = "0123456789abcdef0123456789abcdef";
            when(hrmDocumentDao.findByHash(dupHash)).thenReturn(List.of(101, 102));

            HRMDocumentToDemographic link = new HRMDocumentToDemographic();
            link.setDemographicNo(42);
            when(hrmDocumentToDemographicDao.findByHrmDocumentId("101")).thenReturn(List.of(link));

            HRMDocument doc = new HRMDocument();
            doc.setId(101);
            doc.setReportFile("fake-report.xml");
            doc.setReportHash(dupHash);
            when(hrmDocumentDao.find(101)).thenReturn(doc);

            HRMReport htmlReport = mock(HRMReport.class);
            when(htmlReport.isBinary()).thenReturn(true);
            when(htmlReport.getBinaryContent()).thenReturn("<html><body>FAKE</body></html>".getBytes(StandardCharsets.UTF_8));
            when(htmlReport.getFileExtension()).thenReturn(".html");
            when(htmlReport.getLegalLastName()).thenReturn("FAKE-Last");
            when(htmlReport.getLegalFirstName()).thenReturn("FAKE-First");
            when(htmlReport.getFirstReportClass()).thenReturn("Medical Records Report");

            try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
                parserMock.when(() -> HRMReportParser.parseReport(any(), eq("fake-report.xml")))
                        .thenReturn(htmlReport);

                request.setParameter("hash", dupHash);
                request.setParameter("disposition", "inline");
                Action action = (Action) StrutsActionDispatchTestHarness.instantiateAction(
                        STRUTS_DOCUMENT_XML, HRM_DOWNLOAD_ACTION);
                action.execute();

                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
                assertThat(response.getHeader("Content-Disposition"))
                        .as("HTML attachments must NEVER be served inline")
                        .startsWith("attachment");
            }
        }
    }

    @Nested
    @DisplayName("ReadHRMFile Tier B export ABI contract")
    class ReadHrmFileContract {

        @Test
        void shouldIndexMultipleObrItemsAndSpoolBinaryMedia_safely(@TempDir Path tempDir) throws IOException {
            byte[] pdfBytes = "%PDF-1.4\n%FAKE\n".getBytes(StandardCharsets.UTF_8);
            String base64Pdf = Base64.getEncoder().encodeToString(pdfBytes);
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                    + "  <PatientRecord>\n"
                    + "    <Demographics>\n"
                    + "      <Names><cdsd:LegalName namePurpose=\"L\">"
                    + "<cdsd:FirstName><cdsd:Part>FAKE-Pat</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>"
                    + "<cdsd:LastName><cdsd:Part>FAKE-Exp</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                    + "</cdsd:LegalName></Names>\n"
                    + "      <DateOfBirth><cdsd:FullDate>1980-01-02</cdsd:FullDate></DateOfBirth>\n"
                    + "      <Gender>M</Gender>\n"
                    + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                    + "      <PersonStatusCode>A</PersonStatusCode>\n"
                    + "    </Demographics>\n"
                    + "    <ReportsReceived>\n"
                    + "      <Media>Download</Media>\n"
                    + "      <Format>Binary</Format>\n"
                    + "      <FileExtensionAndVersion>.pdf</FileExtensionAndVersion>\n"
                    + "      <Content><cdsd:Media>" + base64Pdf + "</cdsd:Media></Content>\n"
                    + "      <Class>Diagnostic Imaging Report</Class>\n"
                    + "      <SubClass>CT</SubClass>\n"
                    + "      <EventDateTime><cdsd:FullDate>2026-12-01</cdsd:FullDate></EventDateTime>\n"
                    + "      <ReceivedDateTime><cdsd:FullDate>2026-12-02</cdsd:FullDate></ReceivedDateTime>\n"
                    + "      <SendingFacility>FAKE</SendingFacility>\n"
                    + "      <SendingFacilityReportNumber>FAKE-DI-1</SendingFacilityReportNumber>\n"
                    + "      <OBRContent><AccompanyingSubClass>CT1</AccompanyingSubClass><AccompanyingMnemonic>M1</AccompanyingMnemonic><AccompanyingDescription>FAKE-OBR-1</AccompanyingDescription></OBRContent>\n"
                    + "      <OBRContent><AccompanyingSubClass>CT2</AccompanyingSubClass><AccompanyingMnemonic>M2</AccompanyingMnemonic><AccompanyingDescription>FAKE-OBR-2</AccompanyingDescription></OBRContent>\n"
                    + "      <OBRContent><AccompanyingSubClass>CT3</AccompanyingSubClass><AccompanyingMnemonic>M3</AccompanyingMnemonic><AccompanyingDescription>FAKE-OBR-3</AccompanyingDescription></OBRContent>\n"
                    + "      <ResultStatus>S</ResultStatus>\n"
                    + "    </ReportsReceived>\n"
                    + "    <TransactionInformation>\n"
                    + "      <MessageUniqueID>FAKE-TX-1</MessageUniqueID>\n"
                    + "      <DeliverToUserID>N12345678</DeliverToUserID>\n"
                    + "      <Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName><cdsd:LastName>FAKE-Provider</cdsd:LastName></Provider>\n"
                    + "    </TransactionInformation>\n"
                    + "  </PatientRecord>\n"
                    + "</OmdCds>\n";

            Path hrmFile = tempDir.resolve("fake-multi-obr.xml");
            Files.writeString(hrmFile, xml, StandardCharsets.UTF_8);
            Path spoolDir = Files.createDirectories(tempDir.resolve("spool"));

            ReadHRMFile reader = new ReadHRMFile(hrmFile.toString(), spoolDir.toFile());
            assertThat(reader.isUnreadable()).isFalse();
            assertThat(reader.getReportsReceivedTotal()).isEqualTo(1);
            assertThat(reader.getReportOBRContentTotal(0)).isEqualTo(3);
            assertThat(reader.getReportOBRStrings(0, 0).get("accompanyingmnemonic")).isEqualTo("M1");
            assertThat(reader.getReportOBRStrings(0, 1).get("accompanyingmnemonic")).isEqualTo("M2");
            assertThat(reader.getReportOBRStrings(0, 2).get("accompanyingmnemonic")).isEqualTo("M3");
            assertThat(reader.getReportOBRContent(0, 3)).isNull();
            assertThat(reader.getReportOBRContent(0, -1)).isNull();

            File spooled = reader.getReportMediaFile(0);
            assertThat(spooled).isNotNull().exists();
            assertThat(Files.readAllBytes(spooled.toPath())).isEqualTo(pdfBytes);

            reader.discardMediaFiles();
            assertThat(spooled).doesNotExist();
        }
    }

    @Nested
    @DisplayName("HRM Administration Struts route wiring")
    class HrmAdminRoutesContract {

        @Test
        void shouldWireHrmAdminRoutes_inStrutsAdminOrDocumentXml() throws IOException {
            List<String> expectedRoutes = List.of(
                    "admin/ViewHrmConfig",
                    "admin/SaveHrmConfig",
                    "admin/TriggerHrmPoll",
                    "admin/AcknowledgeHrmAlert",
                    "admin/ViewHrmCategories");
            for (String route : expectedRoutes) {
                Optional<String> inAdmin = StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_ADMIN_XML, route);
                Optional<String> inDoc = StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, route);
                Optional<String> resolved = inAdmin.isPresent() ? inAdmin : inDoc;
                assertThat(resolved)
                        .as("HRM admin route %s must be mapped in struts-admin.xml or struts-document.xml", route)
                        .isPresent();
                assertThat(resolved.get()).doesNotContain("CleanRoomPending");
            }
        }
    }
}
