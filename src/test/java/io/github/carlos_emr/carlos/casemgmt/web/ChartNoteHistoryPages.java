/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/** Sends the request of a test to one of the history windows of the chart, through the page servlet. */
final class ChartNoteHistoryPages {
    static final String NOTE_HISTORY = "/CaseManagementEntryNoteHistory";
    static final String CLASSIC_HISTORY = "/CaseManagementEntryHistory";
    static final String ISSUE_HISTORY = "/CaseManagementEntryIssueHistory";

    static final String VERSIONS_PAGE = "/WEB-INF/jsp/casemgmt/showHistory.jsp";
    static final String CLASSIC_PAGE = "/WEB-INF/jsp/casemgmt/historyview.jsp";
    static final String ERROR_PAGE = "/WEB-INF/jsp/error/errorpage.jsp";
    static final String REFUSAL_PAGE = "/WEB-INF/jsp/error/securityError.jsp";

    private ChartNoteHistoryPages() {
    }

    /** The role of the user may read demographics, as the address itself demands; the patient is up to the test. */
    static void allowTheAddress(SecurityInfoManager security) {
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
    }

    static MockHttpServletResponse open(String address, MockHttpServletRequest request, SecurityInfoManager security,
            ChartNoteHistoryController controller) throws Exception {
        request.setMethod("GET");
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath(address);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        try (PageServletFixture pages = PageServletFixture.with(security, ChartNoteHistoryController.class, () -> controller)) {
            return pages.send(request);
        }
    }
}
