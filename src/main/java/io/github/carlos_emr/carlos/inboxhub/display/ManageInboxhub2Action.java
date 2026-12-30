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
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;

import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.LabDataController;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;

/**
 * Struts2 action for managing the Inbox Hub interface in the OpenO EMR system.
 * <p>
 * The Inbox Hub provides healthcare providers with a centralized interface to view and manage
 * incoming medical results including laboratory reports, clinical documents, and Hospital Report
 * Manager (HRM) data. This action handles three primary display modes: form view (summary counts),
 * list view (paginated results), and detailed view (expanded results display).
 * </p>
 * <p>
 * This action follows the 2Action naming convention, indicating it is part of the Struts 1.x to
 * Struts 2.x migration pattern. It uses method-based routing where the "method" request parameter
 * determines which display mode to invoke.
 * </p>
 * <p>
 * <strong>Security:</strong> All methods enforce read-level access to the "_appointment.doctorLink" security object
 * using {@link SecurityInfoManager}. Unauthorized access returns the "unauthorized" result.
 * </p>
 * <p>
 * <strong>Healthcare Context:</strong> The inbox hub is critical for clinical workflow, allowing
 * providers to review lab results, diagnostic reports, and hospital communications. Results can
 * be filtered by provider, patient demographics, and result type (lab/doc/HRM). The action supports
 * both claimed results (assigned to specific providers) and unclaimed results (available to all).
 * </p>
 *
 * @see io.github.carlos_emr.carlos.inboxhub.inboxdata.LabDataController
 * @see io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery
 * @see io.github.carlos_emr.carlos.lab.ca.on.LabResultData
 * @see io.github.carlos_emr.carlos.managers.SecurityInfoManager
 * @since 2026-01-24
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
public class ManageInboxhub2Action extends ActionSupport {
    private static final int PATIENT_PAGE_SIZE = 25;

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();
    
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private InboxhubQuery query = new InboxhubQuery();

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Main Struts2 action execution method with method-based routing.
     * <p>
     * Routes requests to the appropriate display method based on the "method" request parameter.
     * Supported methods include:
     * </p>
     * <ul>
     *   <li><code>displayInboxForm</code> - Shows summary view with result counts</li>
     *   <li><code>displayInboxPatients</code> - Shows one sidebar page of visible patients</li>
     *   <li><code>displayInboxList</code> - Shows paginated list of results</li>
     *   <li><code>displayInboxView</code> - Shows detailed view of results</li>
     * </ul>
     * <p>
     * If no method parameter is provided or the method is unrecognized, defaults to
     * {@link #displayInboxForm()}.
     * </p>
     *
     * @return String Struts2 result name ("success", "displayPatients", "displayList", "displayView", or "unauthorized")
     * @throws Exception if an error occurs during method execution
     */
    public String execute() throws Exception {
        String method = request.getParameter("method");
        if ("displayInboxForm".equals(method)) {
            return displayInboxForm();
        } else if ("displayInboxPatients".equals(method)) {
            return displayCategories(true);
        } else if ("displayInboxList".equals(method)) {
            return displayInboxList();
        } else if ("displayInboxView".equals(method)) {
            return displayInboxView();
        }
        return displayInboxForm();
    }

    /**
     * Displays the inbox form summary view with aggregate result counts.
     * <p>
     * This is typically the initial view when opening the inbox hub interface. It retrieves
     * and displays summary statistics for all result types (documents, labs, HRM) based on
     * the current query filters. The method supports filtering by unclaimed results when the
     * "unclaimed" request parameter is set.
     * </p>
     * <p>
     * The method performs the following operations:
     * </p>
     * <ol>
     *   <li>Validates user has read access to lab results via SecurityInfoManager</li>
     *   <li>Initializes query with unclaimed filter if requested</li>
     *   <li>Sanitizes query parameters based on user context and permissions</li>
     *   <li>Retrieves category data and aggregate counts for each result type</li>
     *   <li>Sets request attributes for JSP rendering</li>
     * </ol>
     * <p>
     * <strong>Security:</strong> Requires "_appointment.doctorLink" read privilege. Returns "unauthorized" if access denied.
     * </p>
     *
     * @return String "success" if authorized and data retrieved successfully, "unauthorized" if access denied
     */
    public String displayInboxForm() {
        return displayCategories(false);
    }

    private String displayCategories(boolean patientPage) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment.doctorLink", SecurityInfoManager.READ, null)) {
            return "unauthorized";
        }

        LabDataController labDataController = new LabDataController();
        String unclaimed = (String) request.getParameter("unclaimed");

        labDataController.setInboxFormQueryUnclaimed(query, unclaimed);

        labDataController.sanitizeInboxFormQuery(loggedInInfo, query, null, null);
        CategoryData categoryData = patientPage && !query.getUnmatched()
                ? labDataController.getCategoryData(loggedInInfo, query)
                : labDataController.getCategoryTotals(loggedInInfo, query);
        request.setAttribute("categoryData", categoryData);
        if (patientPage) {
            setPatientPage(categoryData);
            return "displayPatients";
        }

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
    private void setPatientPage(CategoryData categories) {
        int page = Math.max(1, NumberUtils.toInt(request.getParameter("patientPage"), 1));
        boolean all = !query.getDoc() && !query.getLab() && !query.getHrm();
        List<PatientInfo> results = query.getUnmatched() ? List.of() : categories.getPatientList().stream()
                .filter(patient -> all || (query.getDoc() && patient.getDocCount() > patient.getHrmCount())
                        || (query.getLab() && patient.getLabCount() > 0)
                        || (query.getHrm() && patient.getHrmCount() > 0))
                .skip((long) (page - 1) * PATIENT_PAGE_SIZE)
                .limit(PATIENT_PAGE_SIZE + 1)
                .toList();
        request.setAttribute("patientPage", page);
        request.setAttribute("morePatients", results.size() > PATIENT_PAGE_SIZE);
        request.setAttribute("patientRows", results.subList(0, Math.min(results.size(), PATIENT_PAGE_SIZE)));
    }

    /**
     * Displays the inbox results in a paginated list format.
     * <p>
     * This method retrieves and displays laboratory results, documents, and HRM data in a
     * list view with pagination support. It delegates to {@link #fetchLabData(HttpServletRequest)}
     * to retrieve the actual result data based on current query parameters including page number,
     * page size, demographic filters, and type filters.
     * </p>
     * <p>
     * <strong>Security:</strong> Requires "_appointment.doctorLink" read privilege. Returns "unauthorized" if access denied.
     * </p>
     *
     * @return String "displayList" if authorized and data retrieved successfully, "unauthorized" if access denied
     */
    public String displayInboxList() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment.doctorLink", SecurityInfoManager.READ, null)) {
            return "unauthorized";
        }

        // A toolbar status change keeps the existing form. Supply its counts
        // on that first page only, before applying a patient drill-down.
        if ("1".equals(request.getParameter("page")) && "true".equals(request.getParameter("refreshTotals"))) {
            LabDataController controller = new LabDataController();
            controller.sanitizeInboxFormQuery(loggedInInfo, query, null, null);
            int[] counts = controller.getTotalResultsCountBasedOnQuery(query, controller.getCategoryTotals(loggedInInfo, query));
            request.setAttribute("inboxListTotals", counts[0] + "," + counts[1] + "," + counts[2] + "," + counts[3]);
        }
        var items = fetchLabData(request);
        InboxViewModelAssembler.preloadListFlags(items);
        String providerNo = java.util.Objects.toString(request.getSession().getAttribute("user"), null);
        request.setAttribute("unreadMarkers", InboxViewModelAssembler.unreadMarkers(items, providerNo));
        return "displayList";
    }

    /**
     * Displays the inbox results in a detailed view format.
     * <p>
     * This method retrieves and displays laboratory results, documents, and HRM data in a
     * more detailed view with enhanced result information. Like {@link #displayInboxList()},
     * it delegates to {@link #fetchLabData(HttpServletRequest)} to retrieve result data based
     * on current query parameters.
     * </p>
     * <p>
     * <strong>Security:</strong> Requires "_appointment.doctorLink" read privilege. Returns "unauthorized" if access denied.
     * </p>
     *
     * @return String "displayView" if authorized and data retrieved successfully, "unauthorized" if access denied
     */
    public String displayInboxView() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment.doctorLink", SecurityInfoManager.READ, null)) {
            return "unauthorized";
        }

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
        ArrayList<LabResultData> labDocs = labDataController.getLabData(loggedInInfo, query);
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

    /**
     * Retrieves the current inbox hub query object.
     * <p>
     * This getter is used by the Struts2 framework for accessing the query object,
     * which contains all filter and pagination settings for the inbox hub.
     * </p>
     *
     * @return InboxhubQuery the current query object containing filter and pagination settings
     */
    @StrutsParameter(depth = 1)
    public InboxhubQuery getQuery() {
        return query;
    }

    /**
     * Sets the inbox hub query object.
     * <p>
     * This setter is used by the Struts2 framework for dependency injection and
     * parameter binding. It allows external configuration of the query object.
     * </p>
     *
     * @param query InboxhubQuery the query object to set with filter and pagination settings
     */
    @StrutsParameter
    public void setQuery(InboxhubQuery query) {
        this.query = query;
    }
}
