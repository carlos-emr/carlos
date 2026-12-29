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


package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.google.common.collect.Lists;

import jakarta.persistence.Query;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DocumentResultsDaoImpl extends AbstractDaoImpl<Document> implements DocumentResultsDao {

    Logger logger = MiscUtils.getLogger();

    public DocumentResultsDaoImpl() {
        super(Document.class);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isSentToValidProvider(String docNo) {//check if document attached to any existing providers
        if (docNo != null) {
            try {
                int dn = Integer.parseInt(docNo.trim());
                String sql = "select p from ProviderInboxItem p where p.labType='DOC' and p.labNo=:labNo";
                Query query = entityManager.createQuery(sql);
                query.setParameter("labNo", dn);
                @SuppressWarnings("unchecked")
                List<ProviderInboxItem> r = query.getResultList();
                if (r != null && r.size() > 0) {
                    ProviderInboxItem pii = r.get(r.size() - 1);
                    String pns = pii.getProviderNo();
                    if (pns.equals("000000"))//takes care of case when a providers number is 000000
                        return true;
                    else if (pns.equalsIgnoreCase("null"))
                        return false;
                    else {
                        int pn = Integer.parseInt(pns);
                        if (pn > 0) {
                            return true;
                        } else
                            return false;
                    }
                } else return false;
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
                return false;
            }
        } else return false;
    }

    @Override
    public Set<Integer> findSentToProvider(Collection<Integer> documentNos, String providerNo) {
        if (documentNos.isEmpty() || providerNo == null || providerNo.isBlank()) return Set.of();
        var delivered = new HashSet<Integer>();
        for (var ids : Lists.partition(List.copyOf(documentNos), 500)) {
            delivered.addAll(entityManager.createQuery("""
                    select distinct p.labNo from ProviderInboxItem p
                    where p.labType = 'DOC' and p.labNo in :ids and p.providerNo = :provider
                    """, Integer.class)
                    .setParameter("ids", ids).setParameter("provider", providerNo.trim()).getResultList());
        }
        return delivered;
    }

    @Override
    public List<InboxDocument> findInboxAccess(Collection<Integer> documentNos) {
        // Counting a provider's entire backlog must never materialize the document XML.
        var documents = new ArrayList<InboxDocument>();
        for (var ids : Lists.partition(List.copyOf(documentNos), 500)) {
            documents.addAll(entityManager.createQuery("""
                    select d.documentNo, d.programId, d.restrictToProgram
                    from Document d where d.documentNo in :ids and (d.status is null or d.status <> 'D')
                    """, InboxDocument.class).setParameter("ids", ids).getResultList());
        }
        return documents;
    }

    public boolean isSentToProvider(String docNo, String providerNo) {
        if (docNo != null && providerNo != null) {
            try {
                int dn = Integer.parseInt(docNo.trim());
                providerNo = providerNo.trim();
                String sql = "select p from ProviderInboxItem p where p.labType='DOC' and p.labNo=:labNo and p.providerNo=:providerNo";
                Query query = entityManager.createQuery(sql);
                query.setParameter("labNo", dn);
                query.setParameter("providerNo", providerNo);
                @SuppressWarnings("unchecked")
                List<ProviderInboxItem> r = query.getResultList();
                if (r != null && r.size() > 0) {
                    return true;
                } else
                    return false;
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
                return false;
            }
        } else {
            return false;
        }
    }

    /**
     * Lists routed documents whose routing status contains {@code status}, whoever they are routed
     * to, one row per matching routing row, newest document first.
     *
     * <p>No live Inbox view calls this builder: the Inbox Hub, the legacy Inbox page and the REST
     * inbox list documents through {@link InboxResultsDao}. Each row carries the document's type
     * as its discipline and its saved description, each none when blank. A failure is logged and
     * the rows built so far are returned.</p>
     *
     * @param providerNo provider viewing the list; {@code "0"} sets every row's acknowledged status to {@code "U"}
     * @param demographicNo must be null: a patient-scoped call returns an empty list
     * @param status routing status to match (substring); null or blank matches any
     * @return the matching document rows, never null
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public ArrayList<LabResultData> populateDocumentResultsDataOfAllProviders(String providerNo, String demographicNo,
                                                                              String status) {

        if (providerNo == null) {
            providerNo = "";
        }
        if (status == null) {
            status = "";
        }


        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        String sql = "";
        try {
            if (demographicNo == null) {
                sql = "select d from Document d, ProviderInboxItem p where d.documentNo=p.labNo and "
                        + statusPredicate(status) + " and p.labType='DOC' order by d.documentNo DESC";
            } else {
                return labResults;
            }

            logger.debug(sql);
            Query query = entityManager.createQuery(sql);
            bindStatusParameter(query, status);
            @SuppressWarnings("unchecked")
            List<Document> result = query.getResultList();
            java.util.Map<Integer, Demographic> demographicsByDocNo = loadDemographicsByDocumentNos(result);
            for (Document d : result) {
                LabResultData lbData = new LabResultData(LabResultData.DOCUMENT);
                lbData.labType = LabResultData.DOCUMENT;
                lbData.segmentID = d.getDocumentNo().toString();


                if (demographicNo == null && !providerNo.equals("0")) {
                    lbData.acknowledgedStatus = Character.toString(d.getStatus());
                } else {
                    lbData.acknowledgedStatus = "U";
                }

                lbData.healthNumber = "";
                lbData.patientName = "Not, Assigned"; //change to use internationalization
                lbData.sex = "";

                Demographic demo = demographicsByDocNo.get(d.getDocumentNo());

                lbData.isMatchedToPatient = false;
                if (demo != null) {
                    lbData.patientName = demo.getLastName() + ", " + demo.getFirstName();
                    lbData.healthNumber = demo.getHin();
                    lbData.sex = demo.getSex();
                    lbData.isMatchedToPatient = true;
                    lbData.setLabPatientId(Integer.toString(demo.getDemographicNo()));
                }
                if (lbData.getPatientName().equalsIgnoreCase("Not, Assigned"))
                    lbData.setLabPatientId("-1");
                logger.debug("DOCU<ENT " + lbData.isMatchedToPatient());
                lbData.accessionNumber = "";

                lbData.resultStatus = "N";

                lbData.dateTime = d.getObservationdate().toString();
                lbData.setDateObj(d.getObservationdate());

                //priority
                String priority = "";

                if (priority != null && !priority.equals("")) {
                    switch (priority.charAt(0)) {
                        case 'C':
                            lbData.priority = "Critical";
                            break;
                        case 'S':
                            lbData.priority = "Stat/Urgent";
                            break;
                        case 'U':
                            lbData.priority = "Unclaimed";
                            break;
                        case 'A':
                            lbData.priority = "ASAP";
                            break;
                        case 'L':
                            lbData.priority = "Alert";
                            break;
                        default:
                            lbData.priority = "Routine";
                            break;
                    }
                } else {
                    lbData.priority = "----";
                }

                lbData.requestingClient = "";
                lbData.reportStatus = "F";

                // the "C" is for corrected excelleris labs
                if (lbData.reportStatus != null && (lbData.reportStatus.equals("F") || lbData.reportStatus.equals("C"))) {
                    lbData.finalRes = true;
                } else {
                    lbData.finalRes = false;
                }

                // Null-safe: document.doctype is nullable, and a NullPointerException here
                // ended the loop in the catch below, dropping this row and every later one.
                lbData.discipline = StringUtils.defaultIfBlank(d.getDoctype(), null);

                // The saved description (#5685); the inbox views show the type, carried as discipline.
                lbData.description = StringUtils.defaultIfBlank(d.getDocdesc(), null);
                lbData.finalResultsCount = 0;
                labResults.add(lbData);
            }

        } catch (Exception e) {
            logger.error("exception in DOCPopulate:", e);
        }
        return labResults;
    }

    /**
     * Lists the documents routed to {@code providerNo} whose routing status contains
     * {@code status}, newest document first.
     *
     * <p>No live Inbox view calls this builder: the Inbox Hub, the legacy Inbox page and the REST
     * inbox list documents through {@link InboxResultsDao}. Each row carries the document's type
     * as its discipline and its saved description, each none when blank. A failure is logged and
     * the rows built so far are returned.</p>
     *
     * @param providerNo provider the documents are routed to
     * @param demographicNo when both it and {@code providerNo} are given, an empty list is returned
     * @param status routing status to match (substring); null or blank matches any
     * @return the matching document rows, never null
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public ArrayList<LabResultData> populateDocumentResultsDataLinkToProvider(String providerNo, String demographicNo,
                                                                              String status) {

        if (status == null) {
            status = "";
        }


        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        String sql = "";
        try {
            if (demographicNo == null || providerNo == null) {
                sql = "select d from Document d, ProviderInboxItem p where d.documentNo=p.labNo and "
                        + statusPredicate(status) + " and p.providerNo = :providerNo and p.labType='DOC' order by d.documentNo DESC";
            } else {
                return labResults;
            }

            logger.debug(sql);
            Query query = entityManager.createQuery(sql);
            bindStatusParameter(query, status);
            query.setParameter("providerNo", providerNo);
            @SuppressWarnings("unchecked")
            List<Document> result = query.getResultList();
            java.util.Map<Integer, Demographic> demographicsByDocNo = loadDemographicsByDocumentNos(result);
            for (Document d : result) {
                LabResultData lbData = new LabResultData(LabResultData.DOCUMENT);
                lbData.labType = LabResultData.DOCUMENT;
                lbData.segmentID = d.getDocumentNo().toString();

                if (demographicNo == null && !providerNo.equals("0")) {
                    lbData.acknowledgedStatus = Character.toString(d.getStatus());
                } else {
                    lbData.acknowledgedStatus = "U";
                }

                lbData.patientName = "Not, Assigned"; //change to use internationalization

                Demographic demo = demographicsByDocNo.get(d.getDocumentNo());

                lbData.isMatchedToPatient = false;
                if (demo != null) {
                    lbData.patientName = demo.getLastName() + ", " + demo.getFirstName();
                    lbData.healthNumber = demo.getHin();
                    lbData.sex = demo.getSex();
                    lbData.isMatchedToPatient = true;
                    lbData.setLabPatientId(Integer.toString(demo.getDemographicNo()));
                }
                if (lbData.getPatientName().equalsIgnoreCase("Not, Assigned"))
                    lbData.setLabPatientId("-1");
                logger.debug("DOCUMENT " + lbData.isMatchedToPatient());

                lbData.resultStatus = "N";

                lbData.dateTime = d.getObservationdate().toString();
                lbData.setDateObj(d.getObservationdate());

                //priority
                // Wow the following couple of lines of code will never work from what I can tell (but hey it's been a long day so maybe it does some how) it's always (true && false) which equals (false), who knows what jackson was thinking, I can't be bothered to fix it right now because I don't know what it was suppose to do.
                String priority = "";
                if (priority != null && !priority.equals("")) {
                    switch (priority.charAt(0)) {
                        case 'C':
                            lbData.priority = "Critical";
                            break;
                        case 'S':
                            lbData.priority = "Stat/Urgent";
                            break;
                        case 'U':
                            lbData.priority = "Unclaimed";
                            break;
                        case 'A':
                            lbData.priority = "ASAP";
                            break;
                        case 'L':
                            lbData.priority = "Alert";
                            break;
                        default:
                            lbData.priority = "Routine";
                            break;
                    }
                } else {
                    lbData.priority = "----";
                }

                lbData.reportStatus = "F";

                // the "C" is for corrected excelleris labs
                if (lbData.reportStatus != null && (lbData.reportStatus.equals("F") || lbData.reportStatus.equals("C"))) {
                    lbData.finalRes = true;
                } else {
                    lbData.finalRes = false;
                }

                lbData.discipline = StringUtils.trimToNull(d.getDoctype());

                // The saved description (#5685); the inbox views show the type, carried as discipline.
                lbData.description = StringUtils.defaultIfBlank(d.getDocdesc(), null);
                lbData.finalResultsCount = 0;
                labResults.add(lbData);
            }

        } catch (Exception e) {
            logger.error("exception in DOCPopulate:", e);
        }
        return labResults;


    }

    /**
     * Lists the documents routed to {@code providerNo} (any provider when blank) or left unassigned,
     * whose routing status contains {@code status}, newest document first.
     *
     * <p>No live Inbox view calls this builder: the Inbox Hub, the legacy Inbox page and the REST
     * inbox list documents through {@link InboxResultsDao}. Each row carries the document's type
     * as its discipline and its saved description, each none when blank. A failure is logged and
     * the rows built so far are returned.</p>
     *
     * @param providerNo provider the documents are routed to; null or blank matches any provider
     * @param demographicNo must be null: a patient-scoped call returns an empty list
     * @param status routing status to match (substring); null or blank matches any
     * @return the matching document rows, never null
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String status) {

        if (providerNo == null) {
            providerNo = "";
        }
        if (status == null) {
            status = "";
        }


        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        String sql = "";
        try {

            boolean exactProvider = !providerNo.isEmpty()
                    && providerNo.indexOf('%') < 0
                    && providerNo.indexOf('_') < 0
                    && providerNo.indexOf('\\') < 0
                    && !providerNo.endsWith(" ");
            String providerClause = providerNo.isEmpty()
                    ? "p.providerNo is not null"
                    : (exactProvider ? "(p.providerNo = :providerNo or p.providerNo=:unassigned)"
                    : "(p.providerNo like :providerNo or p.providerNo=:unassigned)");
            if (demographicNo == null) {
                sql = "select d from Document d, ProviderInboxItem p where d.documentNo=p.labNo and "
                        + statusPredicate(status) + " and " + providerClause + " and p.labType='DOC' order by d.documentNo DESC";
            } else {
                return labResults;
            }

            logger.debug(sql);
            Query query = entityManager.createQuery(sql);
            bindStatusParameter(query, status);
            if (!providerNo.isEmpty()) {
                query.setParameter("providerNo", providerNo);
                query.setParameter("unassigned", CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO);
            }
            @SuppressWarnings("unchecked")
            List<Document> result = query.getResultList();
            java.util.Map<Integer, Demographic> demographicsByDocNo = loadDemographicsByDocumentNos(result);
            for (Document d : result) {
                LabResultData lbData = new LabResultData(LabResultData.DOCUMENT);
                lbData.labType = LabResultData.DOCUMENT;
                lbData.segmentID = d.getDocumentNo().toString();


                if (demographicNo == null && !providerNo.equals("0")) {
                    lbData.acknowledgedStatus = Character.toString(d.getStatus());
                } else {
                    lbData.acknowledgedStatus = "U";
                }

                lbData.healthNumber = "";
                lbData.patientName = "Not, Assigned"; //change to use internationalization
                lbData.sex = "";

                Demographic demo = demographicsByDocNo.get(d.getDocumentNo());

                lbData.isMatchedToPatient = false;
                if (demo != null) {
                    lbData.patientName = demo.getLastName() + ", " + demo.getFirstName();
                    lbData.healthNumber = demo.getHin();
                    lbData.sex = demo.getSex();
                    lbData.isMatchedToPatient = true;
                    lbData.setLabPatientId(Integer.toString(demo.getDemographicNo()));
                }
                if (lbData.getPatientName().equalsIgnoreCase("Not, Assigned"))
                    lbData.setLabPatientId("-1");
                logger.debug("DOCU<ENT " + lbData.isMatchedToPatient());
                lbData.accessionNumber = "";

                lbData.resultStatus = "N";

                lbData.dateTime = d.getObservationdate().toString();
                lbData.setDateObj(d.getObservationdate());

                //priority
                String priority = "";

                if (priority != null && !priority.equals("")) {
                    switch (priority.charAt(0)) {
                        case 'C':
                            lbData.priority = "Critical";
                            break;
                        case 'S':
                            lbData.priority = "Stat/Urgent";
                            break;
                        case 'U':
                            lbData.priority = "Unclaimed";
                            break;
                        case 'A':
                            lbData.priority = "ASAP";
                            break;
                        case 'L':
                            lbData.priority = "Alert";
                            break;
                        default:
                            lbData.priority = "Routine";
                            break;
                    }
                } else {
                    lbData.priority = "----";
                }

                lbData.requestingClient = "";
                lbData.reportStatus = "F";

                // the "C" is for corrected excelleris labs
                if (lbData.reportStatus != null && (lbData.reportStatus.equals("F") || lbData.reportStatus.equals("C"))) {
                    lbData.finalRes = true;
                } else {
                    lbData.finalRes = false;
                }

                // Null-safe: document.doctype is nullable, and a NullPointerException here
                // ended the loop in the catch below, dropping this row and every later one.
                lbData.discipline = StringUtils.defaultIfBlank(d.getDoctype(), null);

                // The saved description (#5685); the inbox views show the type, carried as discipline.
                lbData.description = StringUtils.defaultIfBlank(d.getDocdesc(), null);
                lbData.finalResultsCount = 0;
                labResults.add(lbData);
            }

        } catch (Exception e) {
            logger.error("exception in DOCPopulate:", e);
        }
        return labResults;
    }

    private static boolean isExactSingleCharStatus(String status) {
        if (status.length() != 1) {
            return false;
        }
        char c = status.charAt(0);
        return c != '%' && c != '_' && c != '\\' && c != ' ';
    }

    private static String statusPredicate(String status) {
        if (status.isEmpty()) {
            return "p.status is not null";
        }
        if (isExactSingleCharStatus(status)) {
            return "p.status = :status";
        }
        return "p.status like :status";
    }

    private static void bindStatusParameter(Query query, String status) {
        if (status.isEmpty()) {
            return;
        }
        if (isExactSingleCharStatus(status)) {
            query.setParameter("status", status);
        } else {
            query.setParameter("status", "%" + status + "%");
        }
    }

    private java.util.Map<Integer, Demographic> loadDemographicsByDocumentNos(List<Document> documents) {
        java.util.Map<Integer, Demographic> byDocNo = new java.util.HashMap<>();
        if (documents.isEmpty()) {
            return byDocNo;
        }
        java.util.Set<Integer> uniqueDocNos = new java.util.LinkedHashSet<>(documents.size() * 2);
        for (Document doc : documents) {
            uniqueDocNos.add(doc.getDocumentNo());
        }
        java.util.List<Integer> docNos = new java.util.ArrayList<>(uniqueDocNos);
        final int batchSize = 500;
        for (int start = 0; start < docNos.size(); start += batchSize) {
            List<Integer> batch = docNos.subList(start, Math.min(start + batchSize, docNos.size()));
            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager.createQuery(
                            "select c.id.documentNo, d from Demographic d, CtlDocument c"
                                    + " where c.id.module = 'demographic' and c.id.moduleId != -1"
                                    + " and c.id.moduleId = d.demographicNo and c.id.documentNo in (:docNos)")
                    .setParameter("docNos", batch)
                    .getResultList();
            for (Object[] row : rows) {
                byDocNo.putIfAbsent((Integer) row[0], (Demographic) row[1]);
            }
        }
        return byDocNo;
    }

    public List<Document> getPhotosByAppointmentNo(int appointmentNo) {
        Query query = this.entityManager.createNamedQuery("Document.findPhotosByAppointmentNo");
        query.setParameter("appointmentNo", appointmentNo);

        @SuppressWarnings("unchecked")
        List<Document> results = query.getResultList();

        return results;
    }
}
