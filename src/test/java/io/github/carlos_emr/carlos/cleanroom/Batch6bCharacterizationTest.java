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

import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action;
import io.github.carlos_emr.carlos.inboxhub.InboxDateSearchService;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
 * {@code documentManager/inboxManage} index/content page contracts powering
 * {@code oscarMDS/Index.jsp} and {@code oscarMDS/Page.jsp}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("Batch 6b oscarMDS inbox UI characterization")
class Batch6bCharacterizationTest extends CarlosUnitTestBase {

    private static final String STRUTS_DOCUMENT_XML = "struts-document.xml";
    private static final String INBOX_MANAGE_ACTION = "documentManager/inboxManage";

    private SecurityInfoManager securityInfoManager;
    private InboxResultsDao inboxResultsDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        inboxResultsDao = mock(InboxResultsDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, mock(ProviderInboxRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecObjectNameDao.class, mock(SecObjectNameDao.class));
        registerMock(QueueDao.class, mock(QueueDao.class));
        registerMock(InboxResultsDao.class, inboxResultsDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(InboxDateSearchService.class, new InboxDateSearchService(mock(SystemPreferencesDao.class)));

        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(inv -> {
                    Class<?> type = inv.getArgument(0);
                    return mockedBeans.computeIfAbsent(type, Mockito::mock);
                });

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
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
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
}
