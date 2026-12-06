/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Vector;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities;
import io.github.carlos_emr.carlos.commn.dao.DocumentResultsDao;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.inbox.InboxManagerResponse;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Service
public class InboxManagerImpl implements InboxManager {

    private Logger logger = MiscUtils.getLogger();

    @Autowired
    private QueueDocumentLinkDao queueDocumentLinkDAO;
    @Autowired
    private SecUserRoleDao secUserRoleDao;


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public InboxManagerResponse getInboxResults(LoggedInInfo loggedInInfo, InboxManagerQuery query) {
        CommonLabResultData comLab = new CommonLabResultData();
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String searchProviderNo = query.getSearchProviderNo();
        String ackStatus = query.getStatus();
        String demographicNo = query.getDemographicNo() != null ? query.getDemographicNo().toString() : null;
        String scannedDocStatus = query.getScannedDocStatus();
        Integer page = 0;
        page = query.getPage();
        //why it does this, I have no idea.
        if (page > 0) {
            page--;
        }
        Integer pageSize = query.getPageSize();

        scannedDocStatus = query.getScannedDocStatus();


        String view = query.getView();
        if (view == null || "".equals(view)) {
            view = ALL;
        }

        boolean mixLabsAndDocs = NORMAL.equals(view) || ALL.equals(view);

        Date startDate = query.getStartDate();
        Date endDate = query.getEndDate();


        //logger.info("Got dates: " + startDate + "-" + endDate + " out of " + startDateStr + "-" + endDateStr);

        Boolean isAbnormal = null;
        if (ABNORMAL.equals(view))
            isAbnormal = true;
        if (NORMAL.equals(view))
            isAbnormal = false;

        if (ackStatus == null) {
            ackStatus = "N";

        } // default to new labs only
        if (providerNo == null) {
            providerNo = "";
        }
        if (searchProviderNo == null) {
            searchProviderNo = providerNo;
        }
        List<String> activeRoleNames = new ArrayList<>();
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(searchProviderNo);
        for (SecUserRole r : roles) {
            if (r.getRoleName() != null) {
                activeRoleNames.add(r.getRoleName());
            }
        }

        List<QueueDocumentLink> qd = queueDocumentLinkDAO.getQueueDocLinks();
        HashMap<String, String> docQueue = new HashMap<String, String>();
        for (QueueDocumentLink qdl : qd) {
            Integer i = qdl.getDocId();
            Integer n = qdl.getQueueId();
            docQueue.put(i.toString(), n.toString());
        }

        InboxResultsDao inboxResultsDao = (InboxResultsDao) SpringUtils.getBean(InboxResultsDao.class);
        String patientFirstName = query.getPatientFirstName();
        String patientLastName = query.getPatientLastName();
        String patientHealthNumber = query.getPatientHIN();

        ArrayList<LabResultData> labdocs = new ArrayList<LabResultData>();
        int omittedDocumentRows = 0;

        if (!LABS.equals(view) && !ABNORMAL.equals(view)) {
            InboxDocumentResults documents = inboxResultsDao.readDocumentResults(searchProviderNo, demographicNo,
                    patientFirstName, patientLastName, patientHealthNumber, ackStatus, true, page, pageSize,
                    mixLabsAndDocs, isAbnormal, null, null, null);
            labdocs.addAll(documents.items());
            omittedDocumentRows = documents.omittedRows();
        }
        if (!DOCUMENTS.equals(view)) {
            labdocs.addAll(comLab.populateLabResultsData(loggedInInfo, searchProviderNo, demographicNo, patientFirstName,
                    patientLastName, patientHealthNumber, ackStatus, scannedDocStatus, true, page, pageSize,
                    mixLabsAndDocs, isAbnormal));
        }

        ArrayList<LabResultData> validlabdocs = new ArrayList<LabResultData>();

        DocumentResultsDao documentResultsDao = (DocumentResultsDao) SpringUtils.getBean(DocumentResultsDao.class);
        final String effectiveProviderNo = searchProviderNo;
        HashMap<String, Boolean> queueReadCache = new HashMap<>();
        // check privilege for documents only
        for (LabResultData data : labdocs) {
            if (data.isDocument()) {
                String docid = data.getSegmentID();

                String queueid = docQueue.get(docid);
                if (queueid != null) {
                    queueid = queueid.trim();

                    int queueIdInt = Integer.parseInt(queueid);

                    // if doc sent to default queue and no valid providers, do NOT include it
                    if (queueIdInt == Queue.DEFAULT_QUEUE_ID && !documentResultsDao.isSentToValidProvider(docid) && isSegmentIDUnique(validlabdocs, data)) {
                        // validlabdocs.add(data);
                    }
                    // if doc sent to default queue && valid providers, check if it's sent to this providers, if yes include it
                    else if (queueIdInt == Queue.DEFAULT_QUEUE_ID && documentResultsDao.isSentToValidProvider(docid) && documentResultsDao.isSentToProvider(docid, searchProviderNo) && isSegmentIDUnique(validlabdocs, data)) {
                        validlabdocs.add(data);
                    }
                    // if doc sent to non-default queue and valid providers, check if provider is in the queue or equal to the providers
                    else if (queueIdInt != Queue.DEFAULT_QUEUE_ID && documentResultsDao.isSentToValidProvider(docid)) {
                        String queueObject = "_queue." + queueid;
                        boolean queueAllowed = queueReadCache.computeIfAbsent(queueObject, key -> {
                            Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp(key);
                            return OscarRoleObjectPrivilege.evaluateRows(
                                    OscarRoleObjectPrivilege.extractRows(vec, key), key,
                                    effectiveProviderNo, activeRoleNames, false, SecurityInfoManager.READ);
                        });
                        if (queueAllowed || documentResultsDao.isSentToProvider(docid, searchProviderNo)) {
                            // labs is in providers's queue, do nothing
                            if (isSegmentIDUnique(validlabdocs, data)) {
                                validlabdocs.add(data);
                            }
                        }
                    }
                    // if doc sent to non default queue and no valid providers (isSentToValidProvider already checked above), check if provider is in the non default queue
                    else if (queueIdInt != Queue.DEFAULT_QUEUE_ID) {
                        String queueObject = "_queue." + queueid;
                        boolean queueAllowed = queueReadCache.computeIfAbsent(queueObject, key -> {
                            Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp(key);
                            return OscarRoleObjectPrivilege.evaluateRows(
                                    OscarRoleObjectPrivilege.extractRows(vec, key), key,
                                    effectiveProviderNo, activeRoleNames, false, SecurityInfoManager.READ);
                        });
                        if (queueAllowed) {
                            // labs is in providers's queue, do nothing
                            if (isSegmentIDUnique(validlabdocs, data)) {
                                validlabdocs.add(data);
                            }

                        }
                    }
                } else if (documentResultsDao.isSentToProvider(docid, searchProviderNo)
                        && isSegmentIDUnique(validlabdocs, data)) {
                    // Preserve directly-routed documents that have no QueueDocumentLink row
                    // (e.g., faxed, imported, or DocumentManagerImpl.createDocument reports).
                    validlabdocs.add(data);
                }
            } else {// add lab
                if (isSegmentIDUnique(validlabdocs, data)) {
                    validlabdocs.add(data);
                }
            }
        }
        labdocs = validlabdocs;

        // Find the oldest lab returned in labdocs, use that as the limit date for the HRM query
        Date oldestLab = null;
        Date newestLab = query.getNewestDate();

        for (LabResultData result : labdocs) {
            if (result.getDateObj() != null) {
                if (oldestLab == null || oldestLab.compareTo(result.getDateObj()) > 0)
                    oldestLab = result.getDateObj();
                if (query.getNewestDate() != null && (newestLab == null || newestLab.compareTo(result.getDateObj()) < 0))
                    newestLab = result.getDateObj();
            }
        }

        HRMResultsData hrmResult = new HRMResultsData();

        Collection<LabResultData> hrmDocuments = hrmResult.populateHRMdocumentsResultsData(loggedInInfo, searchProviderNo, ackStatus, newestLab, oldestLab, true, page, pageSize);
        if (oldestLab == null) {
            for (LabResultData hrmDocument : hrmDocuments) {
                if (oldestLab == null || (hrmDocument.getDateObj() != null && oldestLab.compareTo(hrmDocument.getDateObj()) > 0))
                    oldestLab = hrmDocument.getDateObj();
            }
        }

        labdocs.addAll(hrmDocuments);
        Collections.sort(labdocs);

        HashMap<String, LabResultData> labMap = new HashMap<String, LabResultData>();
        LinkedHashMap<String, ArrayList<String>> accessionMap = new LinkedHashMap<String, ArrayList<String>>();

        int accessionNumCount = 0;
        for (LabResultData result : labdocs) {
            if (startDate != null && startDate.after(result.getDateObj())) {
                continue;
            }

            if (endDate != null && endDate.before(result.getDateObj())) {
                continue;
            }

            String segmentId = result.getSegmentID();
            if (result.isDocument())
                segmentId += "d";
            else if (result.isHRM())
                segmentId += "h";

            labMap.put(segmentId, result);
            ArrayList<String> labNums = new ArrayList<String>();

            if (result.accessionNumber == null || result.accessionNumber.equals("")) {
                labNums.add(segmentId);
                accessionNumCount++;
                accessionMap.put("noAccessionNum" + accessionNumCount + result.labType, labNums);
            } else if (!accessionMap.containsKey(result.accessionNumber + result.labType)) {
                labNums.add(segmentId);
                accessionMap.put(result.accessionNumber + result.labType, labNums);

                // Different MDS Labs may have the same accession Number if they are seperated
                // by two years. So accession numbers are limited to matching only if their
                // labs are within one year of eachother
            } else {
                labNums = accessionMap.get(result.accessionNumber + result.labType);
                boolean matchFlag = false;
                for (int j = 0; j < labNums.size(); j++) {
                    LabResultData matchingResult = labMap.get(labNums.get(j));

                    Date dateA = result.getDateObj();
                    Date dateB = matchingResult.getDateObj();
                    int monthsBetween = 0;
                    if (dateA == null || dateB == null) {
                        monthsBetween = 5;
                    } else if (dateA.before(dateB)) {
                        monthsBetween = UtilDateUtilities.getNumMonths(dateA, dateB);
                    } else {
                        monthsBetween = UtilDateUtilities.getNumMonths(dateB, dateA);
                    }

                    if (monthsBetween < 4) {
                        matchFlag = true;
                        break;
                    }
                }
                if (!matchFlag) {
                    labNums.add(segmentId);
                    accessionMap.put(result.accessionNumber + result.labType, labNums);
                }
            }
        }

        labdocs.clear();

        for (ArrayList<String> labNums : accessionMap.values()) {
            // must sort through in reverse to keep the labs in the correct order
            for (int j = labNums.size() - 1; j >= 0; j--) {
                labdocs.add(labMap.get(labNums.get(j)));
            }
        }
        logger.debug("labdocs.size()=" + labdocs.size());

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
                List<String> abns = ab_NormalDoc.get(ABNORMAL);
                if (abns == null) {
                    abns = new ArrayList<String>();
                    abns.add(data.getSegmentID());
                } else {
                    abns.add(data.getSegmentID());
                }
                ab_NormalDoc.put(ABNORMAL, abns);
            } else {
                List<String> ns = ab_NormalDoc.get(NORMAL);
                if (ns == null) {
                    ns = new ArrayList<String>();
                    ns.add(data.getSegmentID());
                } else {
                    ns.add(data.getSegmentID());
                }
                ab_NormalDoc.put(NORMAL, ns);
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

        List<String> normals = ab_NormalDoc.get(NORMAL);
        List<String> abnormals = ab_NormalDoc.get(ABNORMAL);

        logger.debug("labdocs.size()=" + labdocs.size());

        InboxManagerResponse response = new InboxManagerResponse();
        response.setOmittedDocumentRows(omittedDocumentRows);
        response.setPageNum(page);
        response.setDocType(docType);
        response.setPatientDocs(patientDocs);
        response.setProviderNo(providerNo);
        response.setSearchProviderNo(searchProviderNo);
        response.setPatientIdNames(patientIdNames);
        response.setDocStatus(docStatus);
        response.setPatientIdStr(patientIdStr);
        response.setTypeDocLab(typeDocLab);
        response.setDemographicNo(demographicNo != null ? Integer.parseInt(demographicNo) : null);
        response.setAckStatus(ackStatus);
        response.setLabdocs(labdocs);
        response.setPatientNumDoc(patientNumDoc);
        response.setTotalDocs(totalDocs);
        response.setTotalHl7(totalHL7);
        response.setNormals(normals);
        response.setAbnormals(abnormals);
        response.setTotalNumDocs(totalNumDocs);
        response.setPatientIdNamesStr(patientIdNamesStr);
        response.setOldestLab(oldestLab);

        return response;
    }

    private boolean isSegmentIDUnique(ArrayList<LabResultData> doclabs, LabResultData data) {
        boolean unique = true;
        String sID = (data.segmentID).trim();
        for (int i = 0; i < doclabs.size(); i++) {
            LabResultData lrd = doclabs.get(i);
            if (sID.equals((lrd.segmentID).trim()) && data.isDocument() == lrd.isDocument()) {
                unique = false;
                break;
            }
        }
        return unique;
    }
}


