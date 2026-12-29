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
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * BDD unit tests for {@link HrmInboxListAndCategoryController} covering retired confidentiality
 * statements (405/410), category search/save with patient lockout, strict DataTables validation,
 * provider scoping, non-leaking locked-patient counts, and v4.3 eNotification metadata.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("HrmInboxListAndCategoryController BDD unit tests")
class HrmInboxListAndCategoryControllerUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMCategoryDao hrmCategoryDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private OscarLogDao oscarLogDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletCtxMock;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmCategoryDao = mock(HRMCategoryDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        oscarLogDao = mock(OscarLogDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMCategoryDao.class, hrmCategoryDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(HRMDocumentToProviderDao.class, hrmDocumentToProviderDao);
        registerMock(OscarLogDao.class, oscarLogDao);
        registerMock(PlatformTransactionManager.class, mock(PlatformTransactionManager.class));

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo("999001");
        loggedInInfo.setLoggedInProvider(p);
        request.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);

        servletCtxMock = mockStatic(CurrentRequest.class);
        servletCtxMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletCtxMock != null) {
            servletCtxMock.close();
        }
    }

    private HrmInboxListAndCategoryController newAction() {
        return new HrmInboxListAndCategoryController(
                securityInfoManager, hrmDocumentDao, hrmCategoryDao,
                hrmDocumentToDemographicDao, hrmDocumentToProviderDao, registered(HrmReportMutationService.class));
    }

    @Test
    void shouldReturn410ForGetAndPostGetConfidentialityStatement_and405Get410PostForSave() throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "getConfidentialityStatement");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(410);

        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setMethod("GET");
        request.setParameter("method", "saveConfidentialityStatement");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setMethod("POST");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(410);
    }

    @Test
    void shouldEnforcePostOnlyAndPatientLockoutAndNonIntegerSafety_onSaveCategory() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "saveCategory");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        // Non-integer IDs return {} without throwing NumberFormatException or mutating
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setMethod("POST");
        request.setParameter("hrmDocumentId", "not-an-int");
        request.setParameter("categoryId", "abc");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        verify(hrmDocumentDao, never()).merge(any());

        // Locked patient chart refuses category update with uniform 200 {} (no existence oracle)
        HRMDocumentToDemographic lockedLink = new HRMDocumentToDemographic();
        lockedLink.setDemographicNo(500);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(77))).thenReturn(List.of(lockedLink));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 500)).thenReturn(false);

        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("hrmDocumentId", "77");
        request.setParameter("categoryId", "5");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        verify(hrmDocumentDao, never()).merge(any());

        // Authorized update mutates category and returns mnemonic:name
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 500)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "500")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "500")).thenReturn(true);
        HRMDocument doc = new HRMDocument();
        doc.setId(77);
        HRMCategory cat = new HRMCategory();
        cat.setId(5);
        cat.setSubClassNameMnemonic("FAKE-DIS");
        cat.setCategoryName("FAKE-Discharge");
        when(hrmDocumentDao.find(77)).thenReturn(doc);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(doc);
        when(hrmCategoryDao.find(5)).thenReturn(cat);

        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.path("value").asText()).isEqualTo("FAKE-DIS:FAKE-Discharge");
        assertThat(doc.getHrmCategoryId()).isEqualTo(5);
        verify(hrmDocumentDao).merge(doc);
    }

    @Test
    void shouldOmitLockedPatientRowsAndNotLeakCountsAndEmitENotificationMetadata_onDataTablesList() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "r", null)).thenReturn(false);

        // Patient 100 is locked; Patient 200 is readable
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 100)).thenReturn(false);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 200)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_demographic", "r", "200")).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_hrm", "r", "200")).thenReturn(true);

        HRMDocument lockedDoc = new HRMDocument();
        lockedDoc.setId(10);
        lockedDoc.setFormattedName("FAKE-Locked, Patient");
        HRMDocumentToDemographic lockedLink = new HRMDocumentToDemographic();
        lockedLink.setDemographicNo(100);
        lockedDoc.setMatchedDemographics(Set.of(lockedLink));

        HRMDocument visibleENotif = new HRMDocument();
        visibleENotif.setId(20);
        visibleENotif.setFormattedName("FAKE-Open, Patient");
        visibleENotif.setDob("1985-05-06");
        visibleENotif.setHcn("1112223334");
        visibleENotif.setGender("F");
        visibleENotif.setSourceFacility("CHRIS-FAKE-HOSP");
        visibleENotif.setClassName("Medical Records Report");
        visibleENotif.setSubClassName("ADT^A01 Hospital Admission eNotification");
        visibleENotif.setReportStatus("F");
        visibleENotif.setReportDate(new Date());
        visibleENotif.setTimeReceived(new Date());
        visibleENotif.setRecipientProviderNo("999001");
        HRMDocumentToDemographic openLink = new HRMDocumentToDemographic();
        openLink.setDemographicNo(200);
        visibleENotif.setMatchedDemographics(Set.of(openLink));

        // Non-admin asking for providerNo=ALL must be forced to own providerNo ("999001")
        request.setMethod("GET");
        request.setParameter("providerNo", "ALL");
        request.setParameter("start", "0");
        request.setParameter("length", "10");
        request.setParameter("draw", "3");
        request.setParameter("order[0][column]", "0");
        request.setParameter("columns[0][data]", "report_date");
        request.setParameter("order[0][dir]", "desc");

        when(hrmDocumentDao.query(eq("999001"), eq(false), eq(false), eq(false),
                eq(0), eq(10), eq("reportDate"), eq("DESC")))
                .thenReturn(List.of(lockedDoc, visibleENotif));
        when(hrmDocumentDao.queryForCount(eq("999001"), eq(false), eq(false), eq(false),
                eq(0), eq(10), eq("reportDate"), eq("DESC")))
                .thenReturn(2L);

        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode root = JSON.readTree(response.getContentAsString());
        assertThat(root.path("draw").asInt()).isEqualTo(3);
        assertThat(root.path("recordsTotal").asLong()).isEqualTo(1L);
        assertThat(root.path("recordsFiltered").asLong()).isEqualTo(1L);
        assertThat(root.path("data")).hasSize(1);
        JsonNode row = root.path("data").get(0);
        assertThat(row.path("id").asInt()).isEqualTo(20);
        assertThat(row.path("is_enotification").asBoolean()).isTrue();
        assertThat(row.path("enotification_event_type").asText()).isEqualTo("Hospital Admission");
        assertThat(row.path("report_status").asText()).isEqualTo("F");
        assertThat(row.path("unmatched_reason").asText()).isEmpty();
    }

    @Test
    void shouldAllowAdminAllProvidersScope_andRejectInvalidNumericPagingOrUnauthenticatedSession() throws Exception {
        // Admin with providerNo=ALL queries providerNo=null
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);
        when(hrmDocumentDao.query(isNull(), eq(false), eq(false), eq(true),
                eq(0), eq(500), nullable(String.class), eq("DESC")))
                .thenReturn(List.of());
        when(hrmDocumentDao.queryForCount(isNull(), eq(false), eq(false), eq(true),
                eq(0), eq(500), nullable(String.class), eq("DESC")))
                .thenReturn(0L);

        request.setMethod("GET");
        request.setParameter("providerNo", "ALL");
        request.setParameter("demographicUnmatched", "true");
        request.setParameter("start", "0");
        request.setParameter("length", "99999");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(200);
        verify(hrmDocumentDao).query(isNull(), eq(false), eq(false), eq(true),
                eq(0), eq(500), nullable(String.class), eq("DESC"));

        // Negative start -> 400
        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("start", "-5");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(400);

        // Non-numeric order column -> 400
        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("start", "0");
        request.setParameter("order[0][column]", "bad");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(400);

        // Unauthenticated session -> 401
        request.getSession(false).invalidate();
        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void shouldThrowSecurityException_whenCallerLacksHrmReadPrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(false);
        request.setMethod("GET");
        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("(_hrm)");
    }

    @Test
    void shouldFailClosedWith403_whenNonAdminSessionHasNoProviderNumber() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "r", null)).thenReturn(false);
        loggedInInfo.setLoggedInProvider(new Provider());

        request.setMethod("GET");
        request.setParameter("draw", "1");
        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(403);
        verify(hrmDocumentDao, never()).query(
                nullable(String.class), anyBoolean(), anyBoolean(), anyBoolean(),
                anyInt(), anyInt(), nullable(String.class), nullable(String.class));
    }

    /** The list falls back on a stored date for sorting; the reader must not take it for the hospital's. */
    @ParameterizedTest(name = "the hospital wrote {0}")
    @CsvSource({"2018, 2018", "'', ''"})
    void shouldListTheDateTheHospitalGave_whenItIsPartialOrMissing(String written, String shown) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);
        HRMDocument document = new HRMDocument();
        document.setId(1);
        document.setReportFile("1.xml");
        document.setReportDate(java.sql.Timestamp.valueOf("2018-01-01 00:00:00"));
        when(hrmDocumentDao.query(isNull(), eq(false), eq(false), eq(false), anyInt(), anyInt(),
                nullable(String.class), eq("DESC"))).thenReturn(List.of(document));
        HRMReport report = mock(HRMReport.class);
        when(report.getStatedDate()).thenReturn(written.isEmpty() ? null
                : new HRMReport.StatedDate(java.util.Calendar.getInstance(), written));
        request.setMethod("GET");
        request.setParameter("providerNo", "ALL");
        request.setParameter("draw", "1");

        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(any(), eq("1.xml"))).thenReturn(report);
            newAction().execute();
        }

        assertThat(JSON.readTree(response.getContentAsString()).path("data").get(0).path("report_date").asText())
                .isEqualTo(shown);
    }

    @Test
    void shouldReachMatchingRowsBeyondFirstPage_whenReportClassOrENotificationFilterIsActive() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);

        HRMDocument doc1 = new HRMDocument();
        doc1.setId(1);
        doc1.setClassName("Medical Records Report");
        doc1.setSubClassName("Routine Note");
        doc1.setSourceFacility("FAKE");

        HRMDocument doc2 = new HRMDocument();
        doc2.setId(2);
        doc2.setClassName("Medical Records Report");
        doc2.setSubClassName("Discharge Summary");
        doc2.setSourceFacility("FAKE");

        HRMDocument doc3 = new HRMDocument();
        doc3.setId(3);
        doc3.setClassName("Diagnostic Imaging Report");
        doc3.setSubClassName("ADT^A01 eNotification");
        doc3.setSourceFacility("CHRIS");

        HRMDocument doc4 = new HRMDocument();
        doc4.setId(4);
        doc4.setClassName("Diagnostic Imaging Report");
        doc4.setSubClassName("ADT^A03 eNotification");
        doc4.setSourceFacility("CHRIS");

        // Total DB rows = 4; page size = 1; matching rows sit at DB indices 2 and 3 (beyond page 1!)
        when(hrmDocumentDao.queryForCount(isNull(), eq(false), eq(false), eq(false),
                eq(0), eq(1), nullable(String.class), eq("DESC")))
                .thenReturn(4L);
        when(hrmDocumentDao.query(isNull(), eq(false), eq(false), eq(false),
                eq(0), eq(4), nullable(String.class), eq("DESC")))
                .thenReturn(List.of(doc1, doc2, doc3, doc4));

        // Page 1 (start=0, length=1) reaches doc3
        request.setMethod("GET");
        request.setParameter("providerNo", "ALL");
        request.setParameter("start", "0");
        request.setParameter("length", "1");
        request.setParameter("draw", "5");
        request.setParameter("reportClass", "Diagnostic Imaging Report");
        request.setParameter("eNotificationOnly", "true");
        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode page1 = JSON.readTree(response.getContentAsString());
        assertThat(page1.path("recordsFiltered").asLong()).isEqualTo(2L);
        assertThat(page1.path("data")).hasSize(1);
        assertThat(page1.path("data").get(0).path("id").asInt()).isEqualTo(3);

        // Page 2 (start=1, length=1) reaches doc4
        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("start", "1");
        request.setParameter("draw", "6");
        newAction().execute();

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode page2 = JSON.readTree(response.getContentAsString());
        assertThat(page2.path("recordsFiltered").asLong()).isEqualTo(2L);
        assertThat(page2.path("data")).hasSize(1);
        assertThat(page2.path("data").get(0).path("id").asInt()).isEqualTo(4);
    }
}
