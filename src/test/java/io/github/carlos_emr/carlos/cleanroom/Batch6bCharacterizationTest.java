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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action;
import io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Pure black-box characterization tests for Track 1 Batch 6b external contracts:
 * {@code documentManager/inboxManage} index/content page contracts and rendered
 * {@code oscarMDS/Index.jsp} and {@code oscarMDS/Page.jsp} HTML invariants.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 6b oscarMDS inbox UI characterization")
class Batch6bCharacterizationTest extends CarlosUnitTestBase {

    private static final String STRUTS_DOCUMENT_XML = "struts-document.xml";
    private static final String INBOX_MANAGE_ACTION = "documentManager/inboxManage";
    private static final String INDEX_JSP = "/WEB-INF/jsp/oscarMDS/Index.jsp";
    private static final String PAGE_JSP = "/WEB-INF/jsp/oscarMDS/Page.jsp";

    private SecurityInfoManager securityInfoManager;
    private InboxResultsDao inboxResultsDao;
    private InboxCategoryDao inboxCategoryDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() throws Exception {
        securityInfoManager = mock(SecurityInfoManager.class);
        inboxResultsDao = mock(InboxResultsDao.class);
        inboxCategoryDao = mock(InboxCategoryDao.class);
        SystemPreferencesDao systemPreferencesDao = mock(SystemPreferencesDao.class);

        when(inboxCategoryDao.count(any(), any(), nullable(String.class)))
                .thenReturn(new InboxCategoryDao.Counts(0, List.of()));
        when(inboxCategoryDao.count(any(), any(), nullable(String.class), any()))
                .thenReturn(new InboxCategoryDao.Counts(0, List.of()));

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, mock(ProviderInboxRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecObjectNameDao.class, mock(SecObjectNameDao.class));
        registerMock(QueueDao.class, mock(QueueDao.class));
        registerMock(InboxResultsDao.class, inboxResultsDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(InboxDateSearchService.class, new InboxDateSearchService(systemPreferencesDao));
        registerMock(InboxDateSearchTypeResolver.class, new InboxDateSearchTypeResolver(systemPreferencesDao));
        registerMock(InboxCategoryDao.class, inboxCategoryDao);
        registerMock(DocumentDao.class, mock(DocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(OscarLogDao.class, mock(OscarLogDao.class));
        registerMock(SystemPreferencesDao.class, systemPreferencesDao);
        registerMock(DemographicManager.class, mock(DemographicManager.class));

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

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

    @Test
    void shouldDeclareInboxManageRoute_inStrutsDocumentXml() throws Exception {
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(STRUTS_DOCUMENT_XML, INBOX_MANAGE_ACTION))
                .isPresent();
    }

    @Test
    void shouldThrowSecurityException_whenMissingEdocReadForInboxViews() {
        request.setParameter("method", "prepareForIndexPage");
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> new DmsInboxManage2Action().execute())
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldRedirectToLogoutPage_whenPrepareForIndexPageSessionUnauthenticated() {
        String result = new DmsInboxManage2Action().prepareForIndexPage();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
    }

    @Test
    void shouldRedirectToLogoutPage_whenPrepareForContentPageSessionUnauthenticated() {
        String result = new DmsInboxManage2Action().prepareForContentPage();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
    }

    @Test
    void shouldReturnError_whenPrepareForContentPageHasMalformedStartDate() {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("startDate", "not-a-date");

        String result = new DmsInboxManage2Action().prepareForContentPage();

        assertThat(result).isEqualTo("error");
    }

    @Test
    void shouldFlagInboxPageFiltered_whenAllDocumentsOnPageAreLockedOut() {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("view", "documents");
        request.setParameter("isListView", "true");

        LabResultData hiddenDoc = new LabResultData(LabResultData.DOCUMENT);
        hiddenDoc.setSegmentID("77");
        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(hiddenDoc), 0));

        try (var hrm = mockConstruction(HRMResultsData.class);
             var access = mockStatic(IncomingDocumentCapacityResponse.class, CALLS_REAL_METHODS)) {
            access.when(() -> IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(any(), any(), eq(77)))
                    .thenThrow(new SecurityException("locked patient"));

            String result = new DmsInboxManage2Action().prepareForContentPage();

            assertThat(result).isEqualTo("dms_page");
            assertThat((List<?>) request.getAttribute("labdocs")).isEmpty();
            assertThat(request.getAttribute("inboxPageFiltered")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("inboxDocumentsIncomplete")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    void shouldFlagInboxDocumentsIncomplete_whenReadDocumentResultsOmitsRows() {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("view", "documents");
        request.setParameter("isListView", "true");

        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(), 2));

        try (var hrm = mockConstruction(HRMResultsData.class)) {
            String result = new DmsInboxManage2Action().prepareForContentPage();

            assertThat(result).isEqualTo("dms_page");
            assertThat(request.getAttribute("inboxDocumentsIncomplete")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("inboxPageFiltered")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    void shouldRenderIndexShellWithCsrfFetchAndNoNestedForms_whenPreparingIndexPage(@TempDir Path tempDir)
            throws Exception {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");

        String result = new DmsInboxManage2Action().prepareForIndexPage();
        assertThat(result).isEqualTo("dms_index");
        Map<String, Object> attrs = snapshotAttributes(request);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(INDEX_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(INDEX_JSP, tomcatReq -> {
                tomcatReq.getSession().setAttribute("userrole", "doctor");
                tomcatReq.getSession().setAttribute("user", "999998");
                attrs.forEach(tomcatReq::setAttribute);
            }).assertOk().document();

            assertThat(html.selectFirst("html").attr("lang")).isNotBlank();
            assertThat(html.getElementById("inbox_wrapper")).isNotNull();
            assertThat(html.getElementById("docViews")).isNotNull();
            assertThat(html.getElementById("dialog")).isNotNull();
            assertThat(html.getElementById("categoryList")).isNotNull();
            assertThat(html.select("head script[src*=csrfTokenFetch.js]")).isNotEmpty();
            assertThat(html.select("form form")).isEmpty();
        }
    }

    @Test
    void shouldRenderPagePaginationAndReaderModeHrmIncludeWithCatchIsolation_whenPreparingContentPage(
            @TempDir Path tempDir) throws Exception {
        AtomicBoolean failHrmInclude = new AtomicBoolean(false);
        HttpServlet hrmDisplayStub = new HttpServlet() {
            @Override
            protected void doGet(HttpServletRequest req, HttpServletResponse resp)
                    throws ServletException, IOException {
                if (failHrmInclude.get()) {
                    throw new ServletException("simulated HRM include error");
                }
                resp.getWriter().write("<div data-hrm-display-stub=\"ok\">HRM</div>");
            }
        };

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(PAGE_JSP)
                .grantRole("doctor", "x")
                .servlet("/hospitalReportManager/Display", hrmDisplayStub)
                .start()) {
            // 1. Locked-out empty page suppresses NoMoreItems and renders incomplete banner when flagged
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setParameter("view", "documents");
            request.setParameter("isListView", "true");
            when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                    nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                    eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                    .thenReturn(new InboxDocumentResults(List.of(), 2));
            Map<String, Object> filteredAttrs;
            try (var hrm = mockConstruction(HRMResultsData.class)) {
                assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
                filteredAttrs = snapshotAttributes(request);
            }
            Document filteredHtml = server.request(PAGE_JSP)
                    .parameter("isListView", "true")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        filteredAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk().document();
            assertThat(filteredHtml.select("input[name=NoMoreItems]")).isEmpty();
            assertThat(filteredHtml.select("div[data-inbox-incomplete=true][role=alert]")).isNotEmpty();

            // 2. Truly empty page emits NoMoreItems=true
            request = new MockHttpServletRequest();
            request.setContextPath("/carlos");
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setParameter("view", "documents");
            request.setParameter("isListView", "true");
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
            when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                    nullable(String.class), nullable(String.class), anyString(), eq(true), eq(0), eq(20),
                    eq(false), isNull(), nullable(Date.class), isNull(), isNull()))
                    .thenReturn(new InboxDocumentResults(List.of(), 0));
            Map<String, Object> emptyAttrs;
            try (var hrm = mockConstruction(HRMResultsData.class)) {
                assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
                emptyAttrs = snapshotAttributes(request);
            }
            Document emptyHtml = server.request(PAGE_JSP)
                    .parameter("isListView", "true")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        emptyAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk().document();
            assertThat(emptyHtml.select("input[name=NoMoreItems][value=true]")).isNotEmpty();

            // 3. Reader mode includes /hospitalReportManager/Display directly and isolates item failures via c:catch
            request = new MockHttpServletRequest();
            request.setContextPath("/carlos");
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setParameter("view", "documents");
            request.setParameter("isListView", "false");
            servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);

            LabResultData hrmRow = new LabResultData(LabResultData.HRM);
            hrmRow.setSegmentID("55");
            hrmRow.patientName = "FAKE-Pat, FAKE-Sample";
            Map<String, Object> readerAttrs;
            try (var hrm = mockConstruction(HRMResultsData.class, (mock, ctx) ->
                    when(mock.populateHRMdocumentsResultsData(any(), anyString(), nullable(String.class),
                            nullable(String.class), nullable(String.class), nullable(String.class),
                            anyString(), nullable(Date.class), nullable(Date.class), anyBoolean(),
                            any(), any()))
                            .thenReturn(List.of(hrmRow)))) {
                assertThat(new DmsInboxManage2Action().prepareForContentPage()).isEqualTo("dms_page");
                readerAttrs = snapshotAttributes(request);
            }

            failHrmInclude.set(false);
            Document readerHtml = server.request(PAGE_JSP)
                    .parameter("isListView", "false")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        readerAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk().document();
            assertThat(readerHtml.select("[data-hrm-display-stub=ok]")).hasSize(1);

            failHrmInclude.set(true);
            server.request(PAGE_JSP)
                    .parameter("isListView", "false")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        readerAttrs.forEach(tomcatReq::setAttribute);
                    }).assertOk();
        }
    }

    private static Map<String, Object> snapshotAttributes(MockHttpServletRequest req) {
        Map<String, Object> attrs = new LinkedHashMap<>();
        Enumeration<String> names = req.getAttributeNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            attrs.put(name, req.getAttribute(name));
        }
        return attrs;
    }
}
