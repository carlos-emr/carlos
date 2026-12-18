/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.viewmodel.InboxIndexViewModel;
import io.github.carlos_emr.carlos.mds.viewmodel.InboxPageViewModel;
import io.github.carlos_emr.carlos.mds.viewmodel.InboxViewModelAssembler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.time.ZoneId;
import java.util.*;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DmsInboxManage2Action extends ActionSupport {
    private final transient SecurityInfoManager securityInfoManager;

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static final Logger logger = MiscUtils.getLogger();

    private final transient ProviderInboxRoutingDao providerInboxRoutingDAO;
    private final transient QueueDocumentLinkDao queueDocumentLinkDAO;
    private final transient SecObjectNameDao secObjectNameDao;
    private final transient QueueDao queueDAO;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public DmsInboxManage2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ProviderInboxRoutingDao.class),
                SpringUtils.getBean(QueueDocumentLinkDao.class),
                SpringUtils.getBean(SecObjectNameDao.class),
                SpringUtils.getBean(QueueDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param providerInboxRoutingDAO ProviderInboxRoutingDao the injected collaborator
     * @param queueDocumentLinkDAO QueueDocumentLinkDao the injected collaborator
     * @param secObjectNameDao SecObjectNameDao the injected collaborator
     * @param queueDAO QueueDao the injected collaborator
     */
    public DmsInboxManage2Action(SecurityInfoManager securityInfoManager,
            ProviderInboxRoutingDao providerInboxRoutingDAO,
            QueueDocumentLinkDao queueDocumentLinkDAO,
            SecObjectNameDao secObjectNameDao,
            QueueDao queueDAO) {
        this.securityInfoManager = securityInfoManager;
        this.providerInboxRoutingDAO = providerInboxRoutingDAO;
        this.queueDocumentLinkDAO = queueDocumentLinkDAO;
        this.secObjectNameDao = secObjectNameDao;
        this.queueDAO = queueDAO;
    }

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    private boolean redirectUnauthenticated(HttpSession session) {
        if (session.getAttribute("userrole") != null) {
            return false;
        }
        try {
            response.sendRedirect(request.getContextPath() + "/logoutPage");
        } catch (Exception e) {
            logger.error("Error", e);
        }
        return true;
    }

    public String execute() {
        // This mutation has its own write authorization and typed outcome, including for callers
        // without read permission. Dispatch it before the legacy read-only view gate.
        if ("updateDocStatusInQueue".equals(request.getParameter("method"))) return updateDocStatusInQueue();
        // addNewQueue inserts a queue and its _queue.<id> security object. It must be a POST (CSRFGuard
        // does not validate GET) and needs write access, so it also runs before the read-only gate (#4428).
        if ("addNewQueue".equals(request.getParameter("method"))) return addNewQueue();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String mtd = request.getParameter("method");
        if ("previewPatientDocLab".equals(mtd)) {
            return previewPatientDocLab();
        } else if ("prepareForIndexPage".equals(mtd)) {
            return prepareForIndexPage();
        } else if ("prepareForContentPage".equals(mtd)) {
            return prepareForContentPage();
        } else if ("isDocumentLinkedToDemographic".equals(mtd)) {
            return isDocumentLinkedToDemographic();
        } else if ("isLabLinkedToDemographic".equals(mtd)) {
            return isLabLinkedToDemographic();
        } else if ("getDocumentsInQueues".equals(mtd)) {
            return getDocumentsInQueues();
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

    public String previewPatientDocLab() {
        String demographicNo = request.getParameter("demog");
        String docs = request.getParameter("docs");
        String labs = request.getParameter("labs");
        String providerNo = request.getParameter("providerNo");
        String searchProviderNo = request.getParameter("searchProviderNo");
        String ackStatus = request.getParameter("ackStatus");
        ArrayList<EDoc> docPreview = new ArrayList<EDoc>();
        ArrayList<LabResultData> labPreview = new ArrayList<LabResultData>();

        if (docs.length() == 0) {
            // do nothing
        } else {
            String[] did = docs.split(",");
            List<String> didList = new ArrayList<String>();
            for (int i = 0; i < did.length; i++) {
                if (did[i].length() > 0) {
                    didList.add(did[i]);
                }
            }
            if (didList.size() > 0) docPreview = EDocUtil.listDocsPreviewInbox(didList);

        }

        if (labs.length() == 0) {
            // do nothing
        } else {
            String[] labids = labs.split(",");
            List<String> ls = new ArrayList<String>();
            for (int i = 0; i < labids.length; i++) {
                if (labids.length > 0) ls.add(labids[i]);
            }

            if (ls.size() > 0) labPreview = Hl7textResultsData.getNotAckLabsFromLabNos(ls);
        }

        request.setAttribute("docPreview", docPreview);
        request.setAttribute("labPreview", labPreview);
        request.setAttribute("providerNo", providerNo);
        request.setAttribute("searchProviderNo", searchProviderNo);
        request.setAttribute("ackStatus", ackStatus);
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        Demographic demographic = demographicManager.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);
        String demoName = "Not, Assigned";
        if (demographic != null) demoName = demographic.getFirstName() + "," + demographic.getLastName();
        request.setAttribute("demoName", demoName);
        return "doclabPreview";
    }

    /**
     * Builds scoped inbox counts and patient summaries for an authenticated index request.
     * @return the index view, the existing error view for invalid dates/query failures, or NONE after logout
     */
    public String prepareForIndexPage() {
        HttpSession session = request.getSession();
        if (redirectUnauthenticated(session)) {
            return NONE;
        }

        String providerNo = (String) session.getAttribute("user");
        String searchProviderNo = request.getParameter("searchProviderNo");
        boolean searchAll = request.getParameter("searchProviderAll") != null;
        String status = request.getParameter("status");
        List<String> abnormalStatusValues = Arrays.asList("all", "abnormalOnly", "normalOnly");
        String abnormalStatus = request.getParameter("abnormalStatus");
        String searchPage = request.getParameter("isSearchPage") == null ? "" : request.getParameter("isSearchPage");

        if (status == null) {
            status = "N";
        } // default to new labs only
        else if ("-1".equals(status)) {
            status = "";
        }
        if (abnormalStatus == null || !abnormalStatusValues.contains(abnormalStatus)) {
            abnormalStatus = "all";
        }
        if (providerNo == null) {
            providerNo = "";
        }

        if (searchAll) {
            searchProviderNo = request.getParameter("searchProviderAll");
        } else if (searchProviderNo == null) {
            searchProviderNo = providerNo;
        } // default to current providers

        if (searchProviderNo != null && !searchProviderNo.equals(providerNo) && !"-1".equals(searchProviderNo)) {
            try {
                LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
                if (loggedInInfo != null) {
                    LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_PROVIDER_INBOX, searchProviderNo, null,
                            "Provider " + providerNo + " accessed inbox index for provider: " + searchProviderNo);
                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Failed to audit cross-provider inbox access", e);
            }
        }

        boolean providerSearch = !"-1".equals(searchProviderNo);

        MiscUtils.getLogger().debug("SEARCH " + searchProviderNo);
        String patientFirstName = request.getParameter("fname");
        String patientLastName = request.getParameter("lname");
        String patientHealthNumber = request.getParameter("hnum");
        String startDate = request.getParameter("startDate");
        String endDate = request.getParameter("endDate");

        if (patientFirstName == null) {
            patientFirstName = "";
        }
        if (patientLastName == null) {
            patientLastName = "";
        }
        if (patientHealthNumber == null) {
            patientHealthNumber = "";
        }
        boolean patientSearch = !"".equals(patientFirstName) || !"".equals(patientLastName)
                || !"".equals(patientHealthNumber);
        try {
            CategoryData cData = new CategoryData(patientLastName, patientFirstName, patientHealthNumber,
                    patientSearch, providerSearch, searchProviderNo, status, abnormalStatus, startDate, endDate);
            // The HRM rows of the list leave out a patient the user may not open; so must the sidebar.
            // Always set: without a signed-in user the filter keeps no patient's reports.
            cData.setPatientFilter(CategoryData.visibilityFor(
                    securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request)));
            cData.setHrmPatientReadable(io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess
                    .inboxPatientFilter(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request)));
            cData.populateCountsAndPatients();
            MiscUtils.getLogger().debug("LABS " + cData.getTotalLabs());
            request.setAttribute("patientFirstName", patientFirstName);
            request.setAttribute("patientLastName", patientLastName);
            request.setAttribute("patientHealthNumber", patientHealthNumber);
            request.setAttribute("providerNo", providerNo);
            request.setAttribute("searchProviderNo", searchProviderNo);
            request.setAttribute("ackStatus", status);
            request.setAttribute("abnormalStatus", abnormalStatus);
            request.setAttribute("startDate", startDate);
            request.setAttribute("endDate", endDate);
            request.setAttribute("categoryData", cData);
            InboxIndexViewModel indexViewModel = assembleIndexViewModel(
                    providerNo, searchProviderNo, status, abnormalStatus,
                    patientFirstName, patientLastName, patientHealthNumber, startDate, endDate);
            request.setAttribute(InboxViewModelAssembler.INDEX_VIEW_MODEL_ATTRIBUTE, indexViewModel);

            return "dms_index";
        } catch (java.time.format.DateTimeParseException e) {
            response.setStatus(400);
            return "error";
        } catch (SQLException | org.springframework.dao.DataAccessException | IllegalStateException e) {
            response.setStatus(500);
            MiscUtils.getLogger().error("Could not populate inbox counts", e);
            return "error";
        }
    }

    /**
     * Loads inbox report rows using strict calendar bounds and preserves each selected HL7 review identity.
     * @return the content view, the error view for an invalid date, or NONE after logout
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision.")
    @SuppressWarnings({"unchecked", "rawtypes"})
    public String prepareForContentPage() {
        HttpSession session = request.getSession();
        if (redirectUnauthenticated(session)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // can't use userrole from session, because it changes if providers A search for providers B's documents

        // oscar.oscarMDS.data.MDSResultsData mDSData = new oscar.oscarMDS.data.MDSResultsData();
        CommonLabResultData comLab = new CommonLabResultData();
        // String providerNo = request.getParameter("providerNo");
        String providerNo = (String) session.getAttribute("user");
        String searchProviderNo = request.getParameter("searchProviderNo");
        String ackStatus = request.getParameter("status");
        String demographicNo = request.getParameter("demographicNo"); // used when searching for labs by patient instead of providers
        String scannedDocStatus = request.getParameter("scannedDocument");
        Integer page = 0;
        try {
            page = Integer.parseInt(request.getParameter("page"));
            if (page > 0) {
                page--;
            }
        } catch (NumberFormatException nfe) {
            page = 0;
        }
        Integer pageSize = 20;
        try {
            String tmp = request.getParameter("pageSize");
            pageSize = Integer.parseInt(tmp);
        } catch (NumberFormatException nfe) {
            pageSize = 20;
        }
        scannedDocStatus = "I";

        String startDateStr = request.getParameter("startDate");
        String endDateStr = request.getParameter("endDate");


        String view = request.getParameter("view");
        if (view == null || "".equals(view)) {
            view = "all";
        }

        boolean mixLabsAndDocs = "normal".equals(view) || "all".equals(view);

        Date startDate = null;
        Date endDate = null;
        try {
            var start = io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.parseDateBound(startDateStr);
            var end = io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.parseDateBound(endDateStr);
            // A local calendar day can span 23 or 25 hours at daylight-saving transitions.
            ZoneId clinicZone = ZoneId.systemDefault();
            startDate = start == null ? null : Date.from(start.atStartOfDay(clinicZone).toInstant());
            endDate = end == null ? null : Date.from(end.plusDays(1).atStartOfDay(clinicZone).toInstant().minusMillis(1));
        } catch (java.time.format.DateTimeParseException e) {
            return "error";
        }

        logger.debug("Got dates: {}-{} out of {}-{}", LogSafe.sanitizeObject(startDate), LogSafe.sanitizeObject(endDate),
                LogSafe.sanitize(startDateStr), LogSafe.sanitize(endDateStr));

        Boolean isAbnormal = null;
        if ("abnormal".equals(view)) {
            isAbnormal = true;
        } else if ("normal".equals(view)) {
            isAbnormal = false;
        }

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
                if (loggedInInfo != null) {
                    LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_PROVIDER_INBOX, searchProviderNo, null,
                            "Provider " + providerNo + " accessed inbox content for provider: " + searchProviderNo);
                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Failed to audit cross-provider inbox access", e);
            }
        }
        InboxResultsDao inboxResultsDao = (InboxResultsDao) SpringUtils.getBean(InboxResultsDao.class);
        String patientFirstName = request.getParameter("fname");
        String patientLastName = request.getParameter("lname");
        String patientHealthNumber = request.getParameter("hnum");

        ArrayList<LabResultData> labdocs = new ArrayList<LabResultData>();
        boolean documentPageOccupied = false;

        if (!"labs".equals(view)) {
            var documents = inboxResultsDao.readDocumentResults(searchProviderNo, demographicNo, patientFirstName,
                    patientLastName, patientHealthNumber, ackStatus, true, page, pageSize, mixLabsAndDocs,
                    isAbnormal, startDate, endDate, null);
            for (LabResultData document : documents.items()) {
                String id = document.getSegmentID();
                if (IncomingDocumentCapacityResponse.positiveId(id) && mayListDocument(loggedInInfo, Integer.parseInt(id))) {
                    labdocs.add(document);
                }
            }
            request.setAttribute("inboxDocumentsIncomplete", documents.omittedRows() != 0);
            documentPageOccupied = !documents.items().isEmpty() || documents.omittedRows() != 0;
        }
        if (!"documents".equals(view)) {
            labdocs.addAll(comLab.populateLabResultsData(loggedInInfo, searchProviderNo, demographicNo, patientFirstName,
                    patientLastName, patientHealthNumber, ackStatus, true, page, pageSize,
                    mixLabsAndDocs, isAbnormal, startDate, endDate));
        }

        // Find the oldest lab returned in labdocs, use that as the limit date for the HRM query
        Date oldestLab = null;
        Date newestLab = null;
        if (request.getParameter("newestDate") != null) {
            try {
                SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                newestLab = formatter.parse(request.getParameter("newestDate"));
            } catch (Exception e) {
                logger.error("Couldn't parse date: {}", LogSafe.sanitize(request.getParameter("newestDate")), e);
            }
        }

        for (LabResultData result : labdocs) {
            if (result.getDateObj() != null) {
                if (oldestLab == null || oldestLab.compareTo(result.getDateObj()) > 0)
                    oldestLab = result.getDateObj();
                if (request.getParameter("newestDate") != null && (newestLab == null || newestLab.compareTo(result.getDateObj()) < 0))
                    newestLab = result.getDateObj();
            }
        }

        if (!"labs".equals(view) && !"abnormal".equals(view)) {
            HRMResultsData hrmResult = new HRMResultsData();

            Collection<LabResultData> hrmDocuments = hrmResult.populateHRMdocumentsResultsData(loggedInInfo, searchProviderNo, patientFirstName, patientLastName, patientHealthNumber, demographicNo, ackStatus,
                    endDate, startDate, true, page, pageSize);
            if (oldestLab == null) {
                for (LabResultData hrmDocument : hrmDocuments) {
                    if (oldestLab == null || (hrmDocument.getDateObj() != null && oldestLab.compareTo(hrmDocument.getDateObj()) > 0))
                        oldestLab = hrmDocument.getDateObj();
                }
            }

            labdocs.addAll(hrmDocuments);
        }
        Collections.sort(labdocs);

        labdocs = preserveSelectedReports(labdocs);
        // Rows this user may not see still took places on this database page, so an empty result
        // is not the end of the inbox: the next offset can hold rows they may see. Page.jsp keeps
        // the infinite scroll going instead of reporting no more reports (Inbox Hub does the same).
        if (documentPageOccupied && labdocs.isEmpty()) {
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
                patientIdNames.put(labPatientId, data.patientName);
                patientIdNamesStr += ";" + labPatientId + "=" + data.patientName;
            }
            docStatus.put(data.getSegmentID(), data.getAcknowledgedStatus());
            docType.put(data.getSegmentID(), data.labType);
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
        InboxPageViewModel pageViewModel = assemblePageViewModel(
                labdocs, page, pageSize, providerNo, searchProviderNo, ackStatus);
        request.setAttribute(InboxViewModelAssembler.PAGE_VIEW_MODEL_ATTRIBUTE, pageViewModel);

        return "dms_page";
    }

    private InboxIndexViewModel assembleIndexViewModel(
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            String abnormalStatus,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String startDate,
            String endDate) {
        InboxViewModelAssembler assembler = resolveViewModelAssembler();
        InboxIndexViewModel assembled = assembler.assembleIndexViewModel(
                request, providerNo, searchProviderNo, ackStatus, abnormalStatus,
                patientFirstName, patientLastName, patientHealthNumber, startDate, endDate);
        if (assembled != null) {
            return assembled;
        }
        return new InboxViewModelAssembler().assembleIndexViewModel(
                request, providerNo, searchProviderNo, ackStatus, abnormalStatus,
                patientFirstName, patientLastName, patientHealthNumber, startDate, endDate);
    }

    private InboxPageViewModel assemblePageViewModel(
            List<LabResultData> labdocs,
            int pageNum,
            Integer pageSize,
            String providerNo,
            String searchProviderNo,
            String ackStatus) {
        InboxViewModelAssembler assembler = resolveViewModelAssembler();
        InboxPageViewModel assembled = assembler.assemblePageViewModel(
                request, labdocs, pageNum, pageSize, providerNo, searchProviderNo, ackStatus);
        if (assembled != null) {
            return assembled;
        }
        return new InboxViewModelAssembler().assemblePageViewModel(
                request, labdocs, pageNum, pageSize, providerNo, searchProviderNo, ackStatus);
    }

    private static InboxViewModelAssembler resolveViewModelAssembler() {
        try {
            InboxViewModelAssembler bean = SpringUtils.getBean(InboxViewModelAssembler.class);
            return bean != null ? bean : new InboxViewModelAssembler();
        } catch (RuntimeException ignored) {
            return new InboxViewModelAssembler();
        }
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
    public String addNewQueue() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            return writeAddNewQueueResult(HttpServletResponse.SC_METHOD_NOT_ALLOWED, false);
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        String qn = request.getParameter("newQueueName");
        String queueName = qn == null ? "" : qn.trim();
        if (queueName.isEmpty()) {
            return writeAddNewQueueResult(HttpServletResponse.SC_BAD_REQUEST, false);
        }
        boolean success = false;
        try {
            QueueDao queueDao = (QueueDao) SpringUtils.getBean(QueueDao.class);
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
            success = Boolean.TRUE.equals(transaction.execute(status -> {
                Integer queueId = queueDao.addNewQueueAndGetId(queueName);
                if (queueId == null) {
                    status.setRollbackOnly();
                    return false;
                }
                addQueueSecObjectName(queueName, queueId.toString());
                return true;
            }));
        } catch (Exception e) {
            logger.error("Error", e);
        }
        return writeAddNewQueueResult(HttpServletResponse.SC_OK, success);
    }

    /** Writes the {@code addNewQueue} JSON outcome with an explicit HTTP status and returns {@link #NONE}. */
    private String writeAddNewQueueResult(int status, boolean success) {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        HashMap<String, Boolean> hm = new HashMap<String, Boolean>();
        hm.put("addNewQueue", success);
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.getOutputStream().write(jsonObject.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException ioe) {
            logger.error("Error", ioe);
        }
        return NONE;
    }

    public String isDocumentLinkedToDemographic() {
        boolean success = false;
        String demoId = null;
        try {
            String docId = request.getParameter("docId");
            logger.debug("DocId:{}", LogSafe.sanitize(docId));
            if (docId != null) {
                docId = docId.trim();
                if (docId.length() > 0) {
                    EDoc doc = EDocUtil.getDoc(docId);
                    demoId = doc.getModuleId();

                    if (demoId != null) {
                        logger.debug("DemoId:{}", LogSafe.sanitize(demoId));
                        Integer demographicId = Integer.parseInt(demoId);
                        if (demographicId > 0) {
                            logger.debug("Success true");
                            success = true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Error", e);
        }

        HashMap<String, Object> hm = new HashMap<String, Object>();
        hm.put("isLinkedToDemographic", success);
        hm.put("demoId", demoId);
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.getOutputStream().write(jsonObject.toString().getBytes());
        } catch (java.io.IOException ioe) {
            logger.error("Error", ioe);
        }

        return null;
    }

    public String isLabLinkedToDemographic() {
        boolean success = false;
        String demoId = null;
        try {
            String qn = request.getParameter("labid");
            if (qn != null) {
                qn = qn.trim();
                if (qn.length() > 0) {
                    CommonLabResultData c = new CommonLabResultData();
                    demoId = c.getDemographicNo(qn, "HL7");
                    success = (demoId != null && !"0".equals(demoId));
                }
            }
        } catch (Exception e) {
            logger.error("Error", e);
        }

        HashMap<String, Object> hm = new HashMap<>();
        hm.put("isLinkedToDemographic", success);
        hm.put("demoId", demoId);
        ObjectNode jsonObject = objectMapper.valueToTree(hm);
        try {
            response.getOutputStream().write(jsonObject.toString().getBytes());
        } catch (java.io.IOException ioe) {
            logger.error("Error", ioe);
        }
        return null;
    }

    public String updateDocStatusInQueue() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeQueueCompletion(405, false, false, null);
            return NONE;
        }
        String[] selections = request.getParameterValues("docid");
        if (selections == null || selections.length != 1
                || !IncomingDocumentCapacityResponse.positiveId(selections[0])) {
            writeQueueCompletion(400, false, false, null);
            return NONE;
        }
        String documentId = selections[0];
        int number = Integer.parseInt(documentId);
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        int[] completion = {-1};
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, info, documentId);
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
            transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            transaction.executeWithoutResult(status -> {
                // Until afterCompletion confirms rollback, a failed commit has an unknown outcome.
                completion[0] = org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN;
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int result) { completion[0] = result; }
                        });
                if (SpringUtils.getBean(DocumentDao.class).findForPageMutation(number) == null) {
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
            logger.warn("Document queue completion was not confirmed", failure);
            writeQueueCompletion(status, false, accepted, number);
            return NONE;
        }
        // Keep response-writing errors outside the transaction catch: the commit already succeeded.
        writeQueueCompletion(200, true, true, number);
        return NONE;
    }

    private void writeQueueCompletion(int status, boolean success, boolean accepted, Integer document) {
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
            logger.error("Could not report document queue completion outcome", failure);
            if (!response.isCommitted()) response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    // return a hastable containing queue id to queue name, a hashtable of queue id and a list of document nos.
    // forward to documentInQueus.jsp
    @SuppressWarnings({"unchecked", "rawtypes"})
    public String getDocumentsInQueues() {
        HttpSession session = request.getSession();
        if (redirectUnauthenticated(session)) {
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
                MiscUtils.getLogger().error("Failed to audit cross-provider inbox access", e);
            }
        }
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (actor == null) throw new SecurityException("missing required sec object (_edoc)");

        String patientIdNamesStr = "";
        List<QueueDocumentLink> qs = queueDocumentLinkDAO.getActiveQueueDocLink();
        HashMap<Integer, List<Integer>> queueDocNos = new HashMap<Integer, List<Integer>>();
        HashMap<Integer, String> docType = new HashMap<Integer, String>();
        HashMap<Integer, List<Integer>> patientDocs = new HashMap<Integer, List<Integer>>();
        DocumentDao documentDao = (DocumentDao) SpringUtils.getBean(DocumentDao.class);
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
}
