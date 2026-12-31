/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.model.security.Secobjectname;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxIndexViewModel;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageViewModel;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxViewModelAssembler;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.*;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class DmsInboxManageController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;

    private static final Logger logger = MiscUtils.getLogger();

    private final transient ProviderInboxRoutingDao providerInboxRoutingDAO;
    private final transient QueueDocumentLinkDao queueDocumentLinkDAO;
    private final transient SecObjectNameDao secObjectNameDao;
    private final transient QueueDao queueDAO;
    private final PatientLabRoutingDao routingDao;
    private final DemographicManager demographicManager;
    private final HrmVersionService hrmVersionService;
    private final InboxResultsDao inboxResultsDao;
    private final PlatformTransactionManager platformTransactionManager;
    private final DocumentDao documentDao;
    private final InboxViewModelAssembler inboxViewModelAssembler;
    private final OlisFeatureAvailability olisFeatureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;

    public DmsInboxManageController(SecurityInfoManager securityInfoManager,
            ProviderInboxRoutingDao providerInboxRoutingDAO,
            QueueDocumentLinkDao queueDocumentLinkDAO,
            SecObjectNameDao secObjectNameDao,
            QueueDao queueDAO,
            PatientLabRoutingDao routingDao,
            DemographicManager demographicManager,
            HrmVersionService hrmVersionService,
            InboxResultsDao inboxResultsDao,
            PlatformTransactionManager platformTransactionManager,
            @Qualifier("documentDao") DocumentDao documentDao,
            InboxViewModelAssembler inboxViewModelAssembler,
            OlisFeatureAvailability olisFeatureAvailability,
            ObjectProvider<OlisConfigDao> configDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerInboxRoutingDAO = providerInboxRoutingDAO;
        this.queueDocumentLinkDAO = queueDocumentLinkDAO;
        this.secObjectNameDao = secObjectNameDao;
        this.queueDAO = queueDAO;
        this.routingDao = routingDao;
        this.demographicManager = demographicManager;
        this.hrmVersionService = hrmVersionService;
        this.inboxResultsDao = inboxResultsDao;
        this.platformTransactionManager = platformTransactionManager;
        this.documentDao = documentDao;
        this.inboxViewModelAssembler = inboxViewModelAssembler;
        this.olisFeatureAvailability = olisFeatureAvailability;
        this.configDao = configDao;
    }

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    private boolean redirectUnauthenticated(HttpServletRequest request, HttpServletResponse response,
            HttpSession session) {
        if (session.getAttribute("userrole") != null) {
            return false;
        }
        try {
            response.sendRedirect(request.getContextPath() + "/logoutPage");
        } catch (Exception e) {
            logger.error("Error: {}", LogSafe.exceptionTrace(e));
        }
        return true;
    }

    @GetOrPostMapping("/documentManager/inboxManage")
    @RequiresSignIn("which right it needs depends on the request: _edoc or _lab")
    @Outcome(name = "dms_index", view = "/WEB-INF/jsp/oscarMDS/Index.jsp")
    @Outcome(name = "dms_page", view = "/WEB-INF/jsp/oscarMDS/Page.jsp")
    @Outcome(name = "document_in_queues", view = "/WEB-INF/jsp/oscarMDS/documentsInQueues.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        // This mutation has its own write authorization and typed outcome, including for callers
        // without read permission. Dispatch it before the legacy read-only view gate.
        if ("updateDocStatusInQueue".equals(request.getParameter("method"))) {
            updateDocStatusInQueue(request, response);
            return NONE;
        }
        // addNewQueue inserts a queue and its _queue.<id> security object. It must be a POST (CSRFGuard
        // does not validate GET) and needs write access, so it also runs before the read-only gate (#4428).
        if ("addNewQueue".equals(request.getParameter("method"))) return addNewQueue(request, response);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String mtd = request.getParameter("method");
        if ("previewPatientDocLab".equals(mtd)) {
            return previewPatientDocLab(request);
        } else if ("prepareForIndexPage".equals(mtd)) {
            return prepareForIndexPage(request, response);
        } else if ("prepareForContentPage".equals(mtd)) {
            return prepareForContentPage(request, response);
        } else if ("isDocumentLinkedToDemographic".equals(mtd)) {
            return isDocumentLinkedToDemographic(request, response);
        } else if ("isLabLinkedToDemographic".equals(mtd)) {
            return isLabLinkedToDemographic(request, response);
        } else if ("getDocumentsInQueues".equals(mtd)) {
            return getDocumentsInQueues(request, response);
        }
        return null;
    }


    private void addQueueSecObjectName(String queuename, String queueid) {
        String q = "_queue.";
        if (queuename != null && queueid != null) {
            q += queueid;
            Secobjectname sbn = new Secobjectname();
            sbn.setObjectname(q);
            sbn.setDescription(queuename);
            sbn.setOrgapplicable(0);
            secObjectNameDao.saveOrUpdate(sbn);
        }
    }

//	private boolean isSegmentIDUnique(ArrayList<LabResultData> doclabs, LabResultData data) {
//		boolean unique = true;
//		String sID = (data.segmentID).trim();
//		for (int i = 0; i < doclabs.size(); i++) {
//			LabResultData lrd = doclabs.get(i);
//			if (sID.equals((lrd.segmentID).trim())) {
//				unique = false;
//				break;
//			}
//		}
//		return unique;
//	}

    public String previewPatientDocLab(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing authenticated session");
        }
        String demographicNo = request.getParameter("demog");
        Integer requestedDemo = LabPatientAccess.positiveIdentity(demographicNo);
        if (requestedDemo != null) {
            LabPatientAccess.requirePatient(securityInfoManager, loggedInInfo, requestedDemo);
        }

        String docs = request.getParameter("docs");
        String labs = request.getParameter("labs");
        String providerNo = request.getParameter("providerNo");
        String searchProviderNo = request.getParameter("searchProviderNo");
        String ackStatus = request.getParameter("ackStatus");
        ArrayList<EDoc> docPreview = new ArrayList<EDoc>();
        ArrayList<LabResultData> labPreview = new ArrayList<LabResultData>();

        if (docs != null && !docs.isBlank()
                && securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_edoc", "r", null)) {
            String[] did = docs.split(",");
            List<String> didList = new ArrayList<String>();
            for (String rawId : did) {
                if (rawId != null && !rawId.isBlank()) {
                    didList.add(rawId.trim());
                }
            }
            if (!didList.isEmpty()) {
                ArrayList<EDoc> readable = DocumentListAccess.readableDocuments(
                        loggedInInfo, securityInfoManager, EDocUtil.listDocsPreviewInbox(didList));
                if (requestedDemo != null) {
                    String expectedDemo = String.valueOf(requestedDemo);
                    for (EDoc doc : readable) {
                        if (expectedDemo.equals(doc.getModuleId())) {
                            docPreview.add(doc);
                        }
                    }
                } else {
                    docPreview = readable;
                }
            }
        }

        if (labs != null && !labs.isBlank()
                && securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_lab", "r", null)) {
            String[] labids = labs.split(",");
            List<String> ls = new ArrayList<String>();
            for (String rawLabId : labids) {
                if (rawLabId != null && !rawLabId.isBlank()) {
                    ls.add(rawLabId.trim());
                }
            }
            if (!ls.isEmpty()) {
                ArrayList<LabResultData> visibleLabs = LabPatientAccess.visibleResults(
                        Hl7textResultsData.getNotAckLabsFromLabNos(ls),
                        securityInfoManager, routingDao, loggedInInfo);
                if (requestedDemo != null) {
                    for (LabResultData lab : visibleLabs) {
                        Integer labNo = LabPatientAccess.positiveIdentity(lab.segmentID);
                        if (labNo == null) {
                            continue;
                        }
                        List<io.github.carlos_emr.carlos.commn.model.PatientLabRouting> routes =
                                routingDao.findByLabNoAndLabType(labNo, lab.labType != null ? lab.labType : "HL7");
                        boolean linkedToRequested = routes != null && routes.stream()
                                .anyMatch(r -> r != null && requestedDemo.equals(r.getDemographicNo()));
                        if (linkedToRequested) {
                            labPreview.add(lab);
                        }
                    }
                } else {
                    labPreview = visibleLabs;
                }
            }
        }

        request.setAttribute("docPreview", docPreview);
        request.setAttribute("labPreview", labPreview);
        request.setAttribute("providerNo", providerNo);
        request.setAttribute("searchProviderNo", searchProviderNo);
        request.setAttribute("ackStatus", ackStatus);
        Demographic demographic = requestedDemo != null
                ? demographicManager.getDemographic(loggedInInfo, demographicNo)
                : null;
        String demoName = "Not, Assigned";
        if (demographic != null) {
            demoName = demographic.getFirstName() + "," + demographic.getLastName();
        }
        request.setAttribute("demoName", demoName);
        return "doclabPreview";
    }

    /**
     * Builds scoped inbox counts and patient summaries for an authenticated index request.
     * @return the index view, the existing error view for invalid dates/query failures, or NONE after logout
     */
    public String prepareForIndexPage(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        if (redirectUnauthenticated(request, response, session)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String providerNo = (String) session.getAttribute("user");
        if (providerNo == null) {
            providerNo = "";
        }

        String searchProviderNo = request.getParameter("searchProviderNo");
        String searchProviderAll = request.getParameter("searchProviderAll");
        if (searchProviderAll != null) {
            searchProviderNo = searchProviderAll;
        } else if (searchProviderNo == null) {
            searchProviderNo = providerNo;
        }

        String status = request.getParameter("status");
        if (status == null) {
            status = "N";
        } else if ("-1".equals(status)) {
            status = "";
        }

        String abnormalStatus = request.getParameter("abnormalStatus");
        if (!"abnormalOnly".equals(abnormalStatus) && !"normalOnly".equals(abnormalStatus)
                && !"all".equals(abnormalStatus)) {
            abnormalStatus = "all";
        }

        if (searchProviderNo != null && !searchProviderNo.equals(providerNo) && !"-1".equals(searchProviderNo)) {
            try {
                if (loggedInInfo != null) {
                    LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_PROVIDER_INBOX, searchProviderNo, null,
                            "Provider " + providerNo + " accessed inbox for provider: " + searchProviderNo);
                }
            } catch (Exception e) {
                logger.error("Failed to audit cross-provider inbox access: {}", LogSafe.exceptionTrace(e));
            }
        }

        String startDate = request.getParameter("startDate");
        String endDate = request.getParameter("endDate");
        try {
            InboxCategoryDao.parseDateBound(startDate);
            InboxCategoryDao.parseDateBound(endDate);
        } catch (DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "error";
        }

        String patientFirstName = coalesce(request.getParameter("fname"));
        String patientLastName = coalesce(request.getParameter("lname"));
        String patientHealthNumber = coalesce(request.getParameter("hnum"));

        boolean providerSearch = !"-1".equals(searchProviderNo);
        boolean patientSearch = !patientFirstName.isEmpty()
                || !patientLastName.isEmpty()
                || !patientHealthNumber.isEmpty();

        CategoryData categoryData = new CategoryData(
                patientLastName,
                patientFirstName,
                patientHealthNumber,
                patientSearch,
                providerSearch,
                searchProviderNo,
                status,
                abnormalStatus,
                startDate,
                endDate);
        categoryData.setPatientFilter(CategoryData.visibilityFor(securityInfoManager, loggedInInfo));
        categoryData.setHrmPatientReadable(HRMReportAccess.inboxPatientFilter(securityInfoManager, loggedInInfo));
        categoryData.setHrmVersions(hrmVersionService);

        try {
            categoryData.populateCountsAndPatients();
        } catch (SQLException | DataAccessException | IllegalStateException e) {
            logger.error("Failed to populate inbox category counts: {}", LogSafe.exceptionTrace(e));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return "error";
        }

        request.setAttribute("patientFirstName", patientFirstName);
        request.setAttribute("patientLastName", patientLastName);
        request.setAttribute("patientHealthNumber", patientHealthNumber);
        request.setAttribute("providerNo", providerNo);
        request.setAttribute("searchProviderNo", searchProviderNo);
        request.setAttribute("ackStatus", status);
        request.setAttribute("abnormalStatus", abnormalStatus);
        request.setAttribute("startDate", startDate);
        request.setAttribute("olisSearchEnabled", isOlisConfiguredAndEnabled());
        request.setAttribute("endDate", endDate);
        request.setAttribute("categoryData", categoryData);

        InboxIndexViewModel indexViewModel = inboxViewModelAssembler.buildIndexViewModel(
                request,
                categoryData,
                providerNo,
                searchProviderNo,
                status,
                abnormalStatus,
                patientFirstName,
                patientLastName,
                patientHealthNumber,
                startDate,
                endDate);
        request.setAttribute("inboxIndexViewModel", indexViewModel);
        return "dms_index";
    }

    /**
     * Loads inbox report rows using strict calendar bounds and preserves each selected HL7 review identity.
     * @return the content view, the error view for an invalid date, or NONE after logout
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision.")
    @SuppressWarnings({"unchecked", "rawtypes"})
    public String prepareForContentPage(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        if (redirectUnauthenticated(request, response, session)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String providerNo = (String) session.getAttribute("user");
        if (providerNo == null) {
            providerNo = "";
        }

        String searchProviderNo = request.getParameter("searchProviderNo");
        if (searchProviderNo == null) {
            searchProviderNo = providerNo;
        }

        String ackStatus = request.getParameter("status");
        if (ackStatus == null) {
            ackStatus = "N";
        } else if ("-1".equals(ackStatus)) {
            ackStatus = "";
        }

        String demographicNo = request.getParameter("demographicNo");
        String patientFirstName = request.getParameter("fname");
        String patientLastName = request.getParameter("lname");
        String patientHealthNumber = request.getParameter("hnum");

        Integer page = 0;
        String pageParam = request.getParameter("page");
        if (pageParam != null && !pageParam.isBlank()) {
            try {
                int parsedPage = Integer.parseInt(pageParam.trim());
                if (parsedPage > 0) {
                    page = parsedPage - 1;
                }
            } catch (NumberFormatException ignored) {
                page = 0;
            }
        }

        Integer pageSize = 20;
        String pageSizeParam = request.getParameter("pageSize");
        if (pageSizeParam != null && !pageSizeParam.isBlank()) {
            try {
                int parsedSize = Integer.parseInt(pageSizeParam.trim());
                if (parsedSize > 0) {
                    pageSize = Math.min(parsedSize, 200);
                }
            } catch (NumberFormatException ignored) {
                pageSize = 20;
            }
        }

        String view = request.getParameter("view");
        if (view == null || view.isEmpty()) {
            view = "all";
        }
        boolean mixLabsAndDocs = "normal".equals(view) || "all".equals(view);

        Date startDate = null;
        Date endDate = null;
        ZoneId clinicZone = ZoneId.systemDefault();
        try {
            LocalDate parsedStart = InboxCategoryDao.parseDateBound(request.getParameter("startDate"));
            LocalDate parsedEnd = InboxCategoryDao.parseDateBound(request.getParameter("endDate"));
            if (parsedStart != null) {
                startDate = Date.from(parsedStart.atStartOfDay(clinicZone).toInstant());
            }
            if (parsedEnd != null) {
                endDate = Date.from(parsedEnd.plusDays(1).atStartOfDay(clinicZone).toInstant().minusMillis(1));
            }
        } catch (DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "error";
        }

        Boolean isAbnormal = null;
        if ("abnormal".equals(view)) {
            isAbnormal = Boolean.TRUE;
        } else if ("normal".equals(view)) {
            isAbnormal = Boolean.FALSE;
        }

        if (searchProviderNo != null && !searchProviderNo.equals(providerNo) && !"-1".equals(searchProviderNo)) {
            try {
                if (loggedInInfo != null) {
                    LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_PROVIDER_INBOX, searchProviderNo, null,
                            "Provider " + providerNo + " accessed inbox content for provider: " + searchProviderNo);
                }
            } catch (Exception e) {
                logger.error("Failed to audit cross-provider inbox access: {}", LogSafe.exceptionTrace(e));
            }
        }

        ArrayList<LabResultData> labdocs = new ArrayList<>();
        boolean documentPageOccupied = false;
        boolean labPageOccupied = false;
        boolean hospitalReportPageOccupied = false;
        boolean inboxDocumentsIncomplete = false;
        Date oldestLab = null;

        if (!"labs".equals(view) && !"hrms".equals(view)) {
            InboxDocumentResults docResults = inboxResultsDao.readDocumentResults(
                    searchProviderNo,
                    demographicNo,
                    patientFirstName,
                    patientLastName,
                    patientHealthNumber,
                    ackStatus,
                    true,
                    page,
                    pageSize,
                    mixLabsAndDocs,
                    isAbnormal,
                    startDate,
                    endDate,
                    null);
            if (docResults != null) {
                inboxDocumentsIncomplete = docResults.omittedRows() != 0;
                List<LabResultData> docItems = docResults.items() == null ? List.of() : docResults.items();
                documentPageOccupied = !docItems.isEmpty() || inboxDocumentsIncomplete;
                for (LabResultData doc : docItems) {
                    if (doc == null) {
                        continue;
                    }
                    String segId = doc.getSegmentID();
                    if (IncomingDocumentCapacityResponse.positiveId(segId)
                            && mayListDocument(loggedInInfo, Integer.parseInt(segId))) {
                        labdocs.add(doc);
                    }
                }
            }
        }
        request.setAttribute("inboxDocumentsIncomplete", inboxDocumentsIncomplete);

        // The page itself asks for _edoc. Laboratory reports have their own right, as in the counts of this inbox.
        if (!"documents".equals(view) && !"hrms".equals(view)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            CommonLabResultData commonLabResultData = new CommonLabResultData();
            ArrayList<LabResultData> labs = commonLabResultData.populateLabResultsData(
                    loggedInInfo,
                    searchProviderNo,
                    demographicNo,
                    patientFirstName,
                    patientLastName,
                    patientHealthNumber,
                    ackStatus,
                    true,
                    page,
                    pageSize,
                    mixLabsAndDocs,
                    isAbnormal,
                    startDate,
                    endDate);
            if (labs != null) {
                labPageOccupied = !labs.isEmpty();
                for (LabResultData lab : labs) {
                    if (lab == null) {
                        continue;
                    }
                    if (lab.getDateObj() != null
                            && (oldestLab == null || oldestLab.compareTo(lab.getDateObj()) > 0)) {
                        oldestLab = lab.getDateObj();
                    }
                    labdocs.add(lab);
                }
            }
        }

        if (!"labs".equals(view) && !"abnormal".equals(view)) {
            HRMResultsData hrmResult = new HRMResultsData();
            Collection<LabResultData> hrmDocuments = hrmResult.populateHRMdocumentsResultsData(
                    loggedInInfo,
                    // "-1" searches every inbox here, but names the unclaimed reports in the HRM routes.
                    "-1".equals(searchProviderNo) ? "" : searchProviderNo,
                    patientFirstName,
                    patientLastName,
                    patientHealthNumber,
                    demographicNo,
                    ackStatus,
                    endDate,
                    startDate,
                    true,
                    page,
                    pageSize);
            hospitalReportPageOccupied = hrmResult.isPageOccupied();
            if (hrmDocuments != null) {
                if (oldestLab == null) {
                    for (LabResultData hrmDocument : hrmDocuments) {
                        if (hrmDocument != null && hrmDocument.getDateObj() != null
                                && (oldestLab == null || oldestLab.compareTo(hrmDocument.getDateObj()) > 0)) {
                            oldestLab = hrmDocument.getDateObj();
                        }
                    }
                }
                labdocs.addAll(hrmDocuments);
            }
        }

        Collections.sort(labdocs);

        labdocs = preserveSelectedReports(labdocs);
        // Rows this user may not see still took places on this database page, so an empty result
        // is not the end of the inbox: the next offset can hold rows they may see. Page.jsp keeps
        // the infinite scroll going instead of reporting no more reports (Inbox Hub does the same).
        if ((documentPageOccupied || labPageOccupied || hospitalReportPageOccupied) && labdocs.isEmpty()) {
            request.setAttribute("inboxPageFiltered", true);
        }
        // An int count cannot carry CR/LF; the taint rule cannot model that.
        logger.debug("labdocs.size()={}", labdocs.size()); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        /* find all data for the index.jsp page */
        Hashtable patientDocs = new Hashtable();
        Hashtable patientIdNames = new Hashtable();
        String patientIdNamesStr = "";
        Hashtable docStatus = new Hashtable();
        Hashtable docType = new Hashtable();
        Hashtable<String, List<String>> ab_NormalDoc = new Hashtable();

        for (int i = 0; i < labdocs.size(); i++) {
            LabResultData data = labdocs.get(i);

            List<String> segIDs = new ArrayList<String>();
            String labPatientId = data.getLabPatientId();
            if (labPatientId == null || labPatientId.equals("-1")) labPatientId = "-1";

            if (data.isAbnormal()) {
                List<String> abns = ab_NormalDoc.get("abnormal");
                if (abns == null) {
                    abns = new ArrayList<String>();
                    abns.add(data.getSegmentID());
                } else {
                    abns.add(data.getSegmentID());
                }
                ab_NormalDoc.put("abnormal", abns);
            } else {
                List<String> ns = ab_NormalDoc.get("normal");
                if (ns == null) {
                    ns = new ArrayList<String>();
                    ns.add(data.getSegmentID());
                } else {
                    ns.add(data.getSegmentID());
                }
                ab_NormalDoc.put("normal", ns);
            }
            if (patientDocs.containsKey(labPatientId)) {

                segIDs = (List) patientDocs.get(labPatientId);
                segIDs.add(data.getSegmentID());
                patientDocs.put(labPatientId, segIDs);
            } else {
                segIDs.add(data.getSegmentID());
                patientDocs.put(labPatientId, segIDs);
                patientIdNames.put(labPatientId, coalesce(data.patientName));
                patientIdNamesStr += ";" + labPatientId + "=" + coalesce(data.patientName);
            }
            docStatus.put(data.getSegmentID(), coalesce(data.getAcknowledgedStatus()));
            docType.put(data.getSegmentID(), coalesce(data.labType));
        }

        Integer totalDocs = 0;
        Integer totalHL7 = 0;
        Hashtable<String, List<String>> typeDocLab = new Hashtable();
        Enumeration keys = docType.keys();
        while (keys.hasMoreElements()) {
            String keyDocLabId = ((String) keys.nextElement());
            String valType = (String) docType.get(keyDocLabId);

            if (valType.equalsIgnoreCase("DOC")) {
                if (typeDocLab.containsKey("DOC")) {
                    List<String> docids = typeDocLab.get("DOC");
                    docids.add(keyDocLabId); // add doc id to list
                    typeDocLab.put("DOC", docids);
                } else {
                    List<String> docids = new ArrayList<String>();
                    docids.add(keyDocLabId);
                    typeDocLab.put("DOC", docids);
                }
                totalDocs++;
            } else if (valType.equalsIgnoreCase("HL7")) {
                if (typeDocLab.containsKey("HL7")) {
                    List<String> hl7ids = typeDocLab.get("HL7");
                    hl7ids.add(keyDocLabId);
                    typeDocLab.put("HL7", hl7ids);
                } else {
                    List<String> hl7ids = new ArrayList<String>();
                    hl7ids.add(keyDocLabId);
                    typeDocLab.put("HL7", hl7ids);
                }
                totalHL7++;
            }
        }

        Hashtable patientNumDoc = new Hashtable();
        Enumeration patientIds = patientDocs.keys();
        String patientIdStr = "";
        Integer totalNumDocs = 0;
        while (patientIds.hasMoreElements()) {
            String key = (String) patientIds.nextElement();
            patientIdStr += key;
            patientIdStr += ",";
            List<String> val = (List<String>) patientDocs.get(key);
            Integer numDoc = val.size();
            patientNumDoc.put(key, numDoc);
            totalNumDocs += numDoc;
        }

        List<String> normals = ab_NormalDoc.get("normal");
        List<String> abnormals = ab_NormalDoc.get("abnormal");

        // An int count cannot carry CR/LF; the taint rule cannot model that.
        logger.debug("labdocs.size()={}", labdocs.size()); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        // set attributes
        request.setAttribute("pageNum", page);
        request.setAttribute("docType", docType);
        request.setAttribute("patientDocs", patientDocs);
        request.setAttribute("providerNo", providerNo);
        request.setAttribute("searchProviderNo", searchProviderNo);
        request.setAttribute("patientIdNames", patientIdNames);
        request.setAttribute("docStatus", docStatus);
        request.setAttribute("patientIdStr", patientIdStr);
        request.setAttribute("typeDocLab", typeDocLab);
        request.setAttribute("demographicNo", demographicNo);
        request.setAttribute("ackStatus", ackStatus);
        request.setAttribute("labdocs", labdocs);
        request.setAttribute("patientNumDoc", patientNumDoc);
        request.setAttribute("totalDocs", totalDocs);
        request.setAttribute("totalHL7", totalHL7);
        request.setAttribute("normals", normals);
        request.setAttribute("abnormals", abnormals);
        request.setAttribute("totalNumDocs", totalNumDocs);
        request.setAttribute("patientIdNamesStr", patientIdNamesStr);
        request.setAttribute("oldestLab", oldestLab != null ? new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(oldestLab) : null);

        boolean pageFiltered = Boolean.TRUE.equals(request.getAttribute("inboxPageFiltered"));
        InboxPageViewModel pageViewModel = inboxViewModelAssembler.buildPageViewModel(
                request,
                labdocs,
                page,
                pageSize,
                providerNo,
                searchProviderNo,
                ackStatus,
                inboxDocumentsIncomplete,
                pageFiltered);
        request.setAttribute("inboxPageViewModel", pageViewModel);

        return "dms_page";
    }

    /**
     * Creates a document queue and its {@code _queue.<id>} security object (Administration &gt; Add New Queue).
     *
     * <p>Order matters: the HTTP method is rejected first (405, {@code Allow: POST}) so no privilege lookup or
     * write happens for GET/HEAD, then {@code _edoc} write is required, then the name is validated (400 when
     * missing or blank). The queue and its security object are committed in the same transaction.
     *
     * @return {@link #NONE}; the JSON body {@code {"addNewQueue":true|false}} is written directly. A missing
     *         write privilege throws {@link SecurityException}
     */
    public String addNewQueue(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            return writeAddNewQueueResult(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, false);
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        String qn = request.getParameter("newQueueName");
        String queueName = qn == null ? "" : qn.trim();
        if (queueName.isEmpty()) {
            return writeAddNewQueueResult(response, HttpServletResponse.SC_BAD_REQUEST, false);
        }
        boolean success = false;
        try {
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    platformTransactionManager);
            success = Boolean.TRUE.equals(transaction.execute(status -> {
                Integer queueId = queueDAO.addNewQueueAndGetId(queueName);
                if (queueId == null) {
                    status.setRollbackOnly();
                    return false;
                }
                addQueueSecObjectName(queueName, queueId.toString());
                return true;
            }));
        } catch (Exception e) {
            logger.error("Error: {}", LogSafe.exceptionTrace(e));
        }
        return writeAddNewQueueResult(response, HttpServletResponse.SC_OK, success);
    }

    /** Writes the {@code addNewQueue} JSON outcome with an explicit HTTP status and returns {@link #NONE}. */
    private String writeAddNewQueueResult(HttpServletResponse response, int status, boolean success) {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        HashMap<String, Boolean> hm = new HashMap<String, Boolean>();
        hm.put("addNewQueue", success);
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.getOutputStream().write(jsonObject.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException ioe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(ioe));
        }
        return NONE;
    }

    public String isDocumentLinkedToDemographic(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        boolean success = false;
        String demoId = null;
        String docId = request.getParameter("docId");
        logger.debug("DocId:{}", LogSafe.sanitize(docId));
        Integer docNo = docId == null ? null : LabPatientAccess.positiveIdentity(docId.trim());
        if (docNo != null) {
            if (!DocumentListAccess.mayReadDocument(loggedInInfo, securityInfoManager, docNo)) {
                throw new SecurityException("access to patient record is restricted");
            }
            try {
                EDoc doc = EDocUtil.getDoc(docNo.toString());
                demoId = doc != null ? doc.getModuleId() : null;
                if (demoId != null) {
                    logger.debug("DemoId:{}", LogSafe.sanitize(demoId));
                    Integer demographicId = LabPatientAccess.positiveIdentity(demoId.trim());
                    if (demographicId != null) {
                        LabPatientAccess.requirePatient(securityInfoManager, loggedInInfo, demographicId);
                        logger.debug("Success true");
                        success = true;
                    }
                }
            } catch (SecurityException se) {
                throw se;
            } catch (Exception e) {
                logger.error("Error: {}", LogSafe.exceptionTrace(e));
            }
        }

        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        HashMap<String, Object> hm = new HashMap<String, Object>();
        hm.put("isLinkedToDemographic", success);
        hm.put("demoId", demoId);
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException ioe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(ioe));
        }

        return null;
    }

    public String isLabLinkedToDemographic(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        boolean success = false;
        String demoId = null;
        String qn = request.getParameter("labid");
        Integer labNo = qn == null ? null : LabPatientAccess.positiveIdentity(qn.trim());
        if (labNo != null) {
            LabPatientAccess.requireLab(securityInfoManager, routingDao, loggedInInfo, labNo, "HL7");
            try {
                CommonLabResultData c = new CommonLabResultData();
                demoId = c.getDemographicNo(labNo.toString(), "HL7");
                Integer demographicId = demoId == null ? null : LabPatientAccess.positiveIdentity(demoId.trim());
                if (demographicId != null) {
                    LabPatientAccess.requirePatient(securityInfoManager, loggedInInfo, demographicId);
                    success = true;
                }
            } catch (SecurityException se) {
                throw se;
            } catch (Exception e) {
                logger.error("Error: {}", LogSafe.exceptionTrace(e));
            }
        }

        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        HashMap<String, Object> hm = new HashMap<>();
        hm.put("isLinkedToDemographic", success);
        hm.put("demoId", demoId);
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException ioe) {
            logger.error("Error: {}", LogSafe.exceptionTrace(ioe));
        }
        return null;
    }

    public void updateDocStatusInQueue(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeQueueCompletion(response, 405, false, false, null);
            return;
        }
        String[] selections = request.getParameterValues("docid");
        if (selections == null || selections.length != 1
                || !IncomingDocumentCapacityResponse.positiveId(selections[0])) {
            writeQueueCompletion(response, 400, false, false, null);
            return;
        }
        String documentId = selections[0];
        int number = Integer.parseInt(documentId);
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        int[] completion = {-1};
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, documentId);
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    platformTransactionManager);
            transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            transaction.executeWithoutResult(status -> {
                // Until afterCompletion confirms rollback, a failed commit has an unknown outcome.
                completion[0] = org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN;
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int result) { completion[0] = result; }
                        });
                if (documentDao.findForPageMutation(number) == null) {
                    throw new SecurityException("Document is not available");
                }
                // Other sessions wait on the document row; recheck actual ownership after waiting.
                IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, documentId);
                List<QueueDocumentLink> affected = queueDocumentLinkDAO.getQueueFromDocument(number).stream()
                        .filter(link -> link.getStatus() != null && !"I".equals(link.getStatus())).toList();
                // Completion removes the document from every queue. Visibility in just one queue
                // cannot authorize changing a second, inaccessible queue. Check all before writing.
                for (QueueDocumentLink link : affected) {
                    IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, info, String.valueOf(link.getQueueId()));
                }
                for (QueueDocumentLink link : affected) {
                    link.setStatus("I");
                    queueDocumentLinkDAO.merge(link);
                }
            });
        } catch (RuntimeException failure) {
            boolean accepted = completion[0] != -1
                    && completion[0] != org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK;
            int status = accepted ? 500 : failure instanceof SecurityException ? 403 : 500;
            logger.warn("Document queue completion was not confirmed: {}", LogSafe.exceptionTrace(failure));
            writeQueueCompletion(response, status, false, accepted, number);
            return;
        }
        // Keep response-writing errors outside the transaction catch: the commit already succeeded.
        writeQueueCompletion(response, 200, true, true, number);
    }

    private void writeQueueCompletion(HttpServletResponse response,
            int status, boolean success, boolean accepted, Integer document) {
        ObjectNode result = objectMapper.createObjectNode().put("success", success).put("accepted", accepted)
                .put("retryable", false);
        if (document != null) result.put("document", document);
        if (!success) result.put("error", accepted
                ? "Queue completion outcome is unconfirmed; do not submit again" : "Queue completion was refused");
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        try {
            response.getOutputStream().write(result.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            logger.error("Could not report document queue completion outcome: {}", LogSafe.exceptionTrace(failure));
            if (!response.isCommitted()) response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    // return a hastable containing queue id to queue name, a hashtable of queue id and a list of document nos.
    // forward to documentInQueus.jsp
    @SuppressWarnings({"unchecked", "rawtypes"})
    public String getDocumentsInQueues(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        if (redirectUnauthenticated(request, response, session)) {
            return NONE;
        }
        String providerNo = (String) session.getAttribute("user");
        String searchProviderNo = request.getParameter("searchProviderNo");
        String ackStatus = request.getParameter("status");

        if (ackStatus == null) {
            ackStatus = "N";
        } // default to new labs only
        if (providerNo == null) {
            providerNo = "";
        }
        if (searchProviderNo == null) {
            searchProviderNo = providerNo;
        }

        if (searchProviderNo != null && !searchProviderNo.equals(providerNo) && !"-1".equals(searchProviderNo)) {
            try {
                LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
                if (loggedInInfo != null) {
                    LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_PROVIDER_INBOX, searchProviderNo, null,
                            "Provider " + providerNo + " accessed document queues for provider: " + searchProviderNo);
                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Failed to audit cross-provider inbox access: {}", LogSafe.exceptionTrace(e));
            }
        }
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (actor == null) throw new SecurityException("missing required sec object (_edoc)");

        String patientIdNamesStr = "";
        List<QueueDocumentLink> qs = queueDocumentLinkDAO.getActiveQueueDocLink();
        HashMap<Integer, List<Integer>> queueDocNos = new HashMap<Integer, List<Integer>>();
        HashMap<Integer, String> docType = new HashMap<Integer, String>();
        HashMap<Integer, List<Integer>> patientDocs = new HashMap<Integer, List<Integer>>();
        Demographic demo = new Demographic();
        List<Integer> docsWithPatient = new ArrayList<Integer>();
        HashMap<Integer, String> patientIdNames = new HashMap<Integer, String>(); // lbData.patientName = demo.getLastName()+ ", "+demo.getFirstName();
        List<Integer> patientIds = new ArrayList<Integer>();
        Integer demoNo;
        HashMap<Integer, String> docStatus = new HashMap<Integer, String>();
        String patientIdStr = "";
        StringBuilder patientIdBud = new StringBuilder();
        HashMap<String, List<Integer>> typeDocLab = new HashMap<String, List<Integer>>();
        List<Integer> ListDocIds = new ArrayList<Integer>();
        for (QueueDocumentLink q : qs) {
            int qid = q.getQueueId();
            String queueObject = "_queue." + qid;
            if (qid != Queue.DEFAULT_QUEUE_ID && !securityInfoManager.hasPrivilege(actor, queueObject, "r", (String) null)) {
                continue;
            }
            int docid = q.getDocId();
            if (!mayListDocument(actor, docid)) continue;
            demo = documentDao.getDemoFromDocNo(Integer.toString(docid));
            demoNo = demo == null ? -1 : demo.getDemographicNo();
            if (demoNo > 0 && !securityInfoManager.isAllowedAccessToPatientRecord(actor, demoNo)) {
                continue;
            }
            ListDocIds.add(docid);
            docType.put(docid, "DOC");
            if (!patientIds.contains(demoNo)) patientIds.add(demoNo);
            if (!patientIdNames.containsKey(demoNo)) {
                if (demoNo == -1) {
                    patientIdNames.put(demoNo, "Not, Assigned");
                    patientIdNamesStr += ";" + demoNo + "=" + "Not, Assigned";
                } else {
                    patientIdNames.put(demoNo, demo.getLastName() + ", " + demo.getFirstName());
                    patientIdNamesStr += ";" + demoNo + "=" + demo.getLastName() + ", " + demo.getFirstName();
                }

            }
            List<ProviderInboxItem> providers = providerInboxRoutingDAO.getProvidersWithRoutingForDocument("DOC", docid);
            if (providers.size() > 0) {
                ProviderInboxItem pii = providers.get(0);
                docStatus.put(docid, pii.getStatus());
            }
            if (patientDocs.containsKey(demoNo)) {
                docsWithPatient = patientDocs.get(demoNo);
                docsWithPatient.add(docid);
                patientDocs.put(demoNo, docsWithPatient);
            } else {
                docsWithPatient = new ArrayList<Integer>();
                docsWithPatient.add(docid);
                patientDocs.put(demoNo, docsWithPatient);
            }
            if (queueDocNos.containsKey(qid)) {

                List<Integer> ds = queueDocNos.get(qid);
                ds.add(docid);
                queueDocNos.put(qid, ds);

            } else {
                List<Integer> ds = new ArrayList<Integer>();
                ds.add(docid);
                queueDocNos.put(qid, ds);
            }
        }
        Integer dn = 0;
        for (int i = 0; i < patientIds.size(); i++) {
            dn = patientIds.get(i);
            patientIdBud.append(dn);
            if (i != patientIds.size() - 1) patientIdBud.append(",");
        }
        patientIdStr = patientIdBud.toString();
        typeDocLab.put("DOC", ListDocIds);
        List<Integer> normals = ListDocIds; // assume all documents are normal
        List<Integer> abnormals = new ArrayList<Integer>();
        request.setAttribute("typeDocLab", typeDocLab);
        request.setAttribute("docStatus", docStatus);
        request.setAttribute("patientDocs", patientDocs);
        request.setAttribute("patientIdNames", patientIdNames);
        request.setAttribute("docType", docType);
        request.setAttribute("patientIds", patientIds);
        request.setAttribute("patientIdStr", patientIdStr);
        request.setAttribute("normals", normals);
        request.setAttribute("abnormals", abnormals);
        request.setAttribute("queueDocNos", queueDocNos);
        request.setAttribute("patientIdNamesStr", patientIdNamesStr);
        request.setAttribute("queueIdNames", queueDAO.getHashMapOfQueues());
        request.setAttribute("providerNo", providerNo);
        request.setAttribute("searchProviderNo", searchProviderNo);
        return "document_in_queues";

    }
    private record ReportIdentity(String source, String id) { }
    private record AccessionIdentity(String source, String accession) { }

    /** Keeps HL7 review identities separate and preserves the other legacy source grouping. */
    static ArrayList<LabResultData> preserveSelectedReports(List<LabResultData> selected) {
        Map<ReportIdentity, LabResultData> reports = new LinkedHashMap<>();
        for (LabResultData result : selected) {
            reports.put(new ReportIdentity(result.labType, result.getSegmentID()), result);
        }
        Map<Object, List<LabResultData>> groups = new LinkedHashMap<>();
        for (var entry : reports.entrySet()) {
            LabResultData result = entry.getValue();
            String accession = result.accessionNumber;
            // An HL7 version is an independently reviewed report. Missing accessions
            // also carry no evidence of a shared family, whatever their source.
            Object key = "HL7".equals(result.labType) || accession == null
                    || accession.isEmpty() || "null".equals(accession)
                    ? entry.getKey() : new AccessionIdentity(result.labType, accession);
            List<LabResultData> group = groups.computeIfAbsent(key, ignored -> new ArrayList<>());
            if (group.stream().noneMatch(previous -> sameLegacyReportPeriod(previous, result))) {
                group.add(result);
            }
        }
        ArrayList<LabResultData> retained = new ArrayList<>();
        for (List<LabResultData> group : groups.values()) {
            retained.addAll(group.reversed());
        }
        return retained;
    }

    /** Legacy non-HL7 sources group a shared accession only within four calendar months; unknown dates stay separate. */
    private static boolean sameLegacyReportPeriod(LabResultData first, LabResultData second) {
        Date firstDate = first.getDateObj();
        Date secondDate = second.getDateObj();
        if (firstDate == null || secondDate == null) return false;
        return (firstDate.before(secondDate) ? UtilDateUtilities.getNumMonths(firstDate, secondDate)
                : UtilDateUtilities.getNumMonths(secondDate, firstDate)) < 4;
    }

    private boolean mayListDocument(LoggedInInfo actor, int document) {
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(securityInfoManager, actor, document);
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }

    private static String coalesce(String value) {
        return value == null ? "" : value;
    }

    private boolean isOlisConfiguredAndEnabled() {
        try {
            if (!olisFeatureAvailability.isAvailable()) {
                return false;
            }
            io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao configDao = this.configDao.getObject();
            return configDao.findSingleton()
                    .map(io.github.carlos_emr.carlos.integration.olis.model.OlisConfig::isEnabled)
                    .orElse(false);
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
