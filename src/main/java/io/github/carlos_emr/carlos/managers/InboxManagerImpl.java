/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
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
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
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


    @Override
    public int countUnsignedHospitalReports(LoggedInInfo loggedInInfo) {
        return HRMResultsData.countUnsigned(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
    }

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
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(providerNo);
        for (SecUserRole r : roles) {
            if (r.getActive() && r.getRoleName() != null) {
                activeRoleNames.add(r.getRoleName());
            }
        }

        InboxResultsDao inboxResultsDao = (InboxResultsDao) SpringUtils.getBean(InboxResultsDao.class);
        String patientFirstName = query.getPatientFirstName();
        String patientLastName = query.getPatientLastName();
        String patientHealthNumber = query.getPatientHIN();

        ArrayList<LabResultData> labdocs = new ArrayList<LabResultData>();
        int omittedDocumentRows = 0;

        if (!LABS.equals(view) && !ABNORMAL.equals(view)) {
            String providerFilter = searchProviderNo;
            String effectiveProviderNo = providerNo;
            String statusFilter = ackStatus;
            Boolean abnormalFilter = isAbnormal;
            DocumentResultsDao documentResultsDao = SpringUtils.getBean(DocumentResultsDao.class);
            HashMap<String, String> docQueue = new HashMap<String, String>();
            java.util.Set<Integer> loadedQueueDocIds = new java.util.HashSet<>();
            HashMap<String, Boolean> queueReadCache = new HashMap<>();
            InboxDocumentResults documents = visibleDocuments(page, pageSize, offset -> {
                InboxDocumentResults batch = inboxResultsDao.readDocumentResults(providerFilter, demographicNo,
                        patientFirstName, patientLastName, patientHealthNumber, statusFilter, true, offset, pageSize,
                        mixLabsAndDocs, abnormalFilter, null, null, null);
                java.util.LinkedHashSet<Integer> batchDocIds = new java.util.LinkedHashSet<>();
                for (LabResultData row : batch.items()) {
                    if (row == null) {
                        continue;
                    }
                    String segId = row.getSegmentID();
                    if (segId != null && IncomingDocumentCapacityResponse.positiveId(segId)) {
                        Integer parsedDocId = Integer.valueOf(segId.trim());
                        if (loadedQueueDocIds.add(parsedDocId)) {
                            batchDocIds.add(parsedDocId);
                        }
                    }
                }
                if (!batchDocIds.isEmpty()) {
                    List<QueueDocumentLink> links = queueDocumentLinkDAO.findQueueLinksByDocumentIds(batchDocIds);
                    if (links != null) {
                        for (QueueDocumentLink qdl : links) {
                            if (qdl != null) {
                                docQueue.put(Integer.toString(qdl.getDocId()), Integer.toString(qdl.getQueueId()));
                            }
                        }
                    }
                }
                return batch;
            }, data -> {
                String docId = data.getSegmentID();
                String queueId = docQueue.get(docId);
                boolean allowed = documentResultsDao.isSentToProvider(docId, effectiveProviderNo);
                if (!allowed && queueId != null && Integer.parseInt(queueId.trim()) != Queue.DEFAULT_QUEUE_ID) {
                    allowed = queueReadCache.computeIfAbsent("_queue." + queueId.trim(), key -> {
                        Vector<Object> rows = OscarRoleObjectPrivilege.getPrivilegeProp(key);
                        return OscarRoleObjectPrivilege.evaluateRows(
                                OscarRoleObjectPrivilege.extractRows(rows, key), key,
                                effectiveProviderNo, activeRoleNames, false, SecurityInfoManager.READ);
                    });
                }
                if (!allowed || !IncomingDocumentCapacityResponse.positiveId(docId)) {
                    return false;
                }
                try {
                    IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(
                            SpringUtils.getBean(SecurityInfoManager.class), loggedInInfo, Integer.parseInt(docId));
                } catch (SecurityException denied) {
                    return false;
                }
                return true;
            });
            labdocs.addAll(documents.items());
            omittedDocumentRows = documents.omittedRows();
        }
        if (!DOCUMENTS.equals(view)) {
            labdocs.addAll(comLab.populateLabResultsData(loggedInInfo, searchProviderNo, demographicNo, patientFirstName,
                    patientLastName, patientHealthNumber, ackStatus, scannedDocStatus, true, page, pageSize,
                    mixLabsAndDocs, isAbnormal));
        }

        ArrayList<LabResultData> validlabdocs = new ArrayList<LabResultData>();

        for (LabResultData data : labdocs) {
            if (isSegmentIDUnique(validlabdocs, data)) {
                validlabdocs.add(data);
            }
        }
        labdocs = validlabdocs;

        // Hospital reports keep the dates of the search on every page. A range taken from the labs of one
        // page would leave older reports out of it, and the offset of the next page would skip them.
        HRMResultsData hrmResult = new HRMResultsData();
        labdocs.addAll(hrmResult.populateHRMdocumentsResultsData(loggedInInfo, searchProviderNo, ackStatus,
                query.getNewestDate(), startDate, true, page, pageSize));
        Date oldestLab = labdocs.stream().map(LabResultData::getDateObj)
                .filter(Objects::nonNull).min(Date::compareTo).orElse(null);
        Collections.sort(labdocs);

        HashMap<String, LabResultData> labMap = new HashMap<String, LabResultData>();
        LinkedHashMap<String, ArrayList<String>> accessionMap = new LinkedHashMap<String, ArrayList<String>>();

        for (LabResultData result : labdocs) {
            // A report without a readable date stays in the list: it may well belong to these dates.
            Date reportDate = result.getDateObj();
            if (startDate != null && reportDate != null && startDate.after(reportDate)) {
                continue;
            }

            if (endDate != null && reportDate != null && endDate.before(reportDate)) {
                continue;
            }

            // Every type numbers its own reports, so a number alone does not name one.
            String segmentId = result.getSegmentID() + result.labType;

            labMap.put(segmentId, result);
            ArrayList<String> labNums = new ArrayList<String>();

            if ("HL7".equals(result.labType) || result.accessionNumber == null
                    || result.accessionNumber.equals("") || "null".equals(result.accessionNumber)) {
                // An HL7 version is an independently reviewed report (matching DmsInboxManage2Action.preserveSelectedReports).
                // Missing accessions also carry no evidence of a shared family, whatever their source.
                String uniqueKey = "seg:" + segmentId;
                if (!accessionMap.containsKey(uniqueKey)) {
                    labNums.add(segmentId);
                    accessionMap.put(uniqueKey, labNums);
                }
            } else if (!accessionMap.containsKey("acc:" + result.accessionNumber + result.labType)) {
                labNums.add(segmentId);
                accessionMap.put("acc:" + result.accessionNumber + result.labType, labNums);

                // Different MDS Labs may have the same accession Number if they are seperated
                // by two years. So accession numbers are limited to matching only if their
                // labs are within one year of eachother
            } else {
                String accessionKey = "acc:" + result.accessionNumber + result.labType;
                labNums = accessionMap.get(accessionKey);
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
                    accessionMap.put(accessionKey, labNums);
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
        // Count the retained rows, not the docType map: a document and a lab result may share a
        // segment ID (isSegmentIDUnique keeps both), and the ID-keyed map holds one of them.
        for (LabResultData data : labdocs) {
            String keyDocLabId = data.getSegmentID();
            // Never null here: the docType.put above (a Hashtable) already refused a row without a type.
            String valType = data.labType;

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
        response.setHospitalReportPageOccupied(hrmResult.isPageOccupied());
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
            if (sID.equals((lrd.segmentID).trim()) && Objects.equals(data.labType, lrd.labType)) {
                unique = false;
                break;
            }
        }
        return unique;
    }

    /** Apply the page offset to authorized rows, preserving the DAO's stable date and ID order. */
    static InboxDocumentResults visibleDocuments(int page, int size,
            java.util.function.IntFunction<InboxDocumentResults> read,
            java.util.function.Predicate<LabResultData> authorized) {
        if (page < 0 || size <= 0) throw new IllegalArgumentException("Invalid inbox page");
        long skip = (long) page * size;
        int omitted = 0;
        var visible = new ArrayList<LabResultData>();
        var seen = new java.util.HashSet<String>();
        for (int sourcePage = 0; ; sourcePage++) {
            var batch = read.apply(sourcePage);
            omitted = Math.addExact(omitted, batch.omittedRows());
            for (LabResultData row : batch.items()) {
                if (!seen.add(row.getSegmentID()) || !authorized.test(row)) continue;
                if (skip > 0) {
                    skip--;
                } else {
                    visible.add(row);
                    if (visible.size() == size) return new InboxDocumentResults(visible, omitted);
                }
            }
            if (batch.items().size() + batch.omittedRows() < size) return new InboxDocumentResults(visible, omitted);
        }
    }
}
