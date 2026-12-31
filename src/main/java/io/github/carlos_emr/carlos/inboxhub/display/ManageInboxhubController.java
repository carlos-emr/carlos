/*
 *Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.
 *
 *This software is published under the GPL GNU General Public License.
 *
 *This program is free software; you can redistribute it and/or
 *modify it under the terms of the GNU General Public License
 *as published by the Free Software Foundation; either version 3
 *of the License, or (at your option) any later version.
 *This program is distributed in the hope that it will be useful,
 *but WITHOUT ANY WARRANTY; without even the implied warranty of
 *MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *GNU General Public License for more details.
 *
 *You should have received a copy of the GNU General Public License
 *along with this program; if not, write to the Free Software
 *Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA
 */
package io.github.carlos_emr.carlos.inboxhub.display;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.LabDataController;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;

/**
 * Shows inbox totals, a page of patients, or the results as a list or detailed reports.
 * The same filter applies to all four views.
 *
 * @since 2026-01-24
 */
@PageController
public class ManageInboxhubController extends PageSupport {
    private static final int PATIENT_PAGE_SIZE = 25;
    private final SecurityInfoManager securityInfoManager;

    @FormField
    private InboxhubQuery query = new InboxhubQuery();

    private static final Logger logger = MiscUtils.getLogger();

    public ManageInboxhubController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /** The form is also the default for callers that send no display mode. */
    @GetOrPostMapping("/web/inboxhub/Inboxhub")
    @RequiresPrivilege("_appointment.doctorLink")
    @Outcome(view = "/WEB-INF/jsp/web/inboxhub/Inboxhub.jsp")
    @Outcome(name = "displayPatients", view = "/WEB-INF/jsp/web/inboxhub/InboxhubPatients.jsp")
    @Outcome(name = "displayList", view = "/WEB-INF/jsp/web/inboxhub/InboxhubListMode.jsp")
    @Outcome(name = "displayView", view = "/WEB-INF/jsp/web/inboxhub/InboxhubViewMode.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        String method = request.getParameter("method");
        if ("displayInboxForm".equals(method)) {
            return displayInboxForm(request);
        } else if ("displayInboxPatients".equals(method)) {
            return displayInboxPatients(request);
        } else if ("displayInboxList".equals(method)) {
            return displayInboxList(request);
        } else if ("displayInboxView".equals(method)) {
            return displayInboxView(request);
        }
        return displayInboxForm(request);
    }

    private LabDataController prepareCategories(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        LabDataController data = new LabDataController();
        data.setInboxFormQueryUnclaimed(query, request.getParameter("unclaimed"));
        data.sanitizeInboxFormQuery(loggedInInfo, query, null, null);
        return data;
    }

    /** The initial page needs counts only. Patient names are loaded when the sidebar opens. */
    public String displayInboxForm(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        LabDataController labDataController = prepareCategories(request, loggedInInfo);
        CategoryData categoryData = labDataController.getCategoryTotals(loggedInInfo, query);
        request.setAttribute("categoryData", categoryData);
        int[] totalCounts = labDataController.getTotalResultsCountBasedOnQuery(query, categoryData);

        request.setAttribute("totalDocsCount", totalCounts[0]);
        request.setAttribute("totalLabsCount", totalCounts[1]);
        request.setAttribute("totalHRMCount", totalCounts[2]);
        request.setAttribute("totalResultsCount", totalCounts[3]);
        HrmPageNoticeLoader hrm = new HrmPageNoticeLoader(securityInfoManager);
        hrm.loadOpenAlerts(request, loggedInInfo);
        hrm.loadFetchLink(request, loggedInInfo);
        return "success";
    }

    /**
     * Page after report visibility and HRM version filtering and after merging the sources.
     * Limiting any single source first could omit patients or split their counts across pages.
     */
    private String displayInboxPatients(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        LabDataController data = prepareCategories(request, loggedInInfo);
        CategoryData categories = query.getUnmatched()
                ? data.getCategoryTotals(loggedInInfo, query)
                : data.getCategoryData(loggedInInfo, query);
        request.setAttribute("categoryData", categories);

        int page = Math.max(1, NumberUtils.toInt(request.getParameter("patientPage"), 1));
        boolean all = !query.getDoc() && !query.getLab() && !query.getHrm();
        List<PatientInfo> results = query.getUnmatched() ? List.of() : categories.getPatientList().stream()
                .filter(patient -> all || (query.getDoc() && patient.getDocCount() > patient.getHrmCount())
                        || (query.getLab() && patient.getLabCount() > 0)
                        || (query.getHrm() && patient.getHrmCount() > 0))
                .skip((long) (page - 1) * PATIENT_PAGE_SIZE)
                .limit(PATIENT_PAGE_SIZE + 1L)
                .toList();
        request.setAttribute("patientPage", page);
        request.setAttribute("morePatients", results.size() > PATIENT_PAGE_SIZE);
        request.setAttribute("patientRows", results.subList(0, Math.min(results.size(), PATIENT_PAGE_SIZE)));
        return "displayPatients";
    }

    /** Loads one list page with unread markers for the signed-in provider. */
    public String displayInboxList(HttpServletRequest request) {
        // A toolbar status change keeps the existing form. Supply its counts
        // on that first page only, before applying a patient drill-down.
        if ("1".equals(request.getParameter("page")) && "true".equals(request.getParameter("refreshTotals"))) {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            LabDataController controller = new LabDataController();
            controller.sanitizeInboxFormQuery(loggedInInfo, query, null, null);
            CategoryData totals = controller.getCategoryTotals(loggedInInfo, query);
            int[] counts = controller.getTotalResultsCountBasedOnQuery(query, totals);
            request.setAttribute("inboxListTotals", counts[0] + "," + counts[1] + "," + counts[2] + "," + counts[3]);
        }
        var items = fetchLabData(request);
        InboxViewModelAssembler.preloadListFlags(items);
        String providerNo = java.util.Objects.toString(request.getSession().getAttribute("user"), null);
        request.setAttribute("unreadMarkers", InboxViewModelAssembler.unreadMarkers(items, providerNo));
        return "displayList";
    }

    /** Loads one page of detailed reports. */
    public String displayInboxView(HttpServletRequest request) {
        fetchLabData(request);
        return "displayView";
    }

    /**
     * Retrieves laboratory and medical result data for display in the inbox hub interface.
     * <p>
     * This private helper method performs the following operations:
     * </p>
     * <ol>
     *   <li>Extracts and validates pagination parameters (page, pageSize) from the request</li>
     *   <li>Extracts filter parameters (demographicFilter, typeFilter) from the request</li>
     *   <li>Sanitizes the inbox query based on user context and filters</li>
     *   <li>Retrieves lab result data matching the query criteria</li>
     *   <li>Generates navigation links for each lab result</li>
     *   <li>Sets request attributes for JSP rendering</li>
     * </ol>
     * <p>
     * <strong>Error Handling:</strong> Invalid pagination parameters default to page 1 and page size 20.
     * NumberFormatException errors are logged but do not halt execution.
     * </p>
     * <p>
     * <strong>Request Attributes Set:</strong>
     * </p>
     * <ul>
     *   <li><code>page</code> - String current page number</li>
     *   <li><code>pageSize</code> - String number of results per page</li>
     *   <li><code>labDocs</code> - ArrayList&lt;LabResultData&gt; the result data</li>
     *   <li><code>labLinks</code> - ArrayList&lt;String&gt; navigation links for results (if results exist)</li>
     *   <li><code>hasMoreData</code> - Boolean whether more results are available</li>
     *   <li><code>searchProviderNo</code> - String provider number from query</li>
     * </ul>
     *
     * @param request HttpServletRequest the servlet request containing query parameters and session data
     * @return the filtered results stored on the request, in display order
     */
    private ArrayList<LabResultData> fetchLabData(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String page = request.getParameter("page");
        String pageSize = request.getParameter("pageSize");
        String demographicFilter = request.getParameter("demographicFilter");
        String typeFilter = request.getParameter("typeFilter");

        int defaultPage = 1;
        int defaultPageSize = 20;
        int pageNum;
        int pageSizeNum;  
        
        try {
            pageNum = Integer.parseInt(page);
        } catch (NumberFormatException e) {
            logger.error("Setting default page number of: " + defaultPage + " due to an error parsing page parameter:", e);
            pageNum = defaultPage;
        }
        try {
            pageSizeNum = Integer.parseInt(pageSize);
        } catch (NumberFormatException e) {
            logger.error("Setting default page size of: " + defaultPageSize + " due to an error parsing pageSize parameter:", e);
            pageSizeNum = defaultPageSize;
        }

        query.setPage(pageNum);
        query.setPageSize(pageSizeNum);

        LabDataController labDataController = new LabDataController();
        labDataController.sanitizeInboxFormQuery(loggedInInfo, query, demographicFilter, typeFilter);
        ArrayList<LabResultData> labDocs = labDataController.getLabData(request, loggedInInfo, query);
        if (labDocs.size() > 0) {
            String providerNo = request.getSession().getAttribute("user").toString();
            ArrayList<String> labLinks = labDataController.getLabLink(labDocs, query, request.getContextPath(), providerNo);
            request.setAttribute("labLinks", labLinks);
        }

        request.setAttribute("page", page);
        request.setAttribute("pageSize", pageSize);
        request.setAttribute("labDocs", labDocs);
        // An omitted document occupied a position in this database page. Even if
        // none of its rows can be displayed, the next offset can hold valid results.
        request.setAttribute("hasMoreData", !labDocs.isEmpty()
                || Boolean.TRUE.equals(request.getAttribute("inboxPageFiltered"))
                || Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete")));
        request.setAttribute("searchProviderNo", query.getSearchProviderNo());
        return labDocs;
    }

    @PageAttribute
    public InboxhubQuery getQuery() {
        return query;
    }

    public void setQuery(InboxhubQuery query) {
        this.query = query;
    }
}
