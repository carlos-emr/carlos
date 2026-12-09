/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2008-2012 Indivica Inc.
 * <p>
 * This software is made available under the terms of the
 * GNU General Public License, Version 2, 1991 (GPLv2).
 * License details are available via "indivica.ca/gplv2"
 * and "gnu.org/licenses/gpl-2.0.html".
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

public class InboxResultsDaoImpl implements InboxResultsDao {

    Logger logger = MiscUtils.getLogger();

    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager = null;

    /**
     * Creates a new instance of Hl7textResultsData
     */
    public InboxResultsDaoImpl() {
    }

    /**
     * Populates ArrayList with labs attached to a consultation request
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public ArrayList populateHL7ResultsData(String demographicNo, String consultationId, boolean attached) {
        String sql = "SELECT hl7.label, hl7.lab_no, hl7.obr_date, hl7.discipline, hl7.accessionNum, hl7.final_result_count, patientLabRouting.id FROM hl7TextInfo hl7, patientLabRouting WHERE patientLabRouting.lab_no = hl7.lab_no AND patientLabRouting.lab_type = 'HL7' AND patientLabRouting.demographic_no=? GROUP BY hl7.lab_no ORDER BY date(hl7.obr_date) DESC";

        String attachQuery = "SELECT consultdocs.document_no FROM consultdocs, patientLabRouting WHERE patientLabRouting.id = consultdocs.document_no AND consultdocs.requestId = ? AND consultdocs.doctype = 'L' AND consultdocs.deleted IS NULL ORDER BY consultdocs.document_no";

        ArrayList labResults = new ArrayList<LabResultData>();
        ArrayList attachedLabs = new ArrayList<LabResultData>();


        try {
            Query q = entityManager.createNativeQuery(attachQuery);
            q.setParameter(1, consultationId);

            List<Object[]> result = q.getResultList();
            for (Object[] r : result) {
                LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
                lbData.labPatientId = (String) r[0];
                attachedLabs.add(lbData);
            }

            LabResultData lbData = new LabResultData(LabResultData.HL7TEXT);
            LabResultData.CompareId c = lbData.getComparatorId();

            q = entityManager.createNativeQuery(sql);
            q.setParameter(1, demographicNo);
            result = q.getResultList();
            for (Object[] r : result) {
                lbData.segmentID = (String) r[1];
                lbData.labPatientId = (String) r[6];
                lbData.dateTime = (String) r[2];
                lbData.discipline = (String) r[3];
                lbData.accessionNumber = (String) r[4];
                lbData.finalResultsCount = (Integer) r[5];
                lbData.label = (String) r[0];

                if (attached && Collections.binarySearch(attachedLabs, lbData, c) >= 0)
                    labResults.add(lbData);
                else if (!attached && Collections.binarySearch(attachedLabs, lbData, c) < 0)
                    labResults.add(lbData);

                lbData = new LabResultData(LabResultData.HL7TEXT);
            }
        } catch (Exception e) {
            logger.error("exception in HL7Populate", e);
        }


        return labResults;
    }

    @SuppressWarnings("unchecked")
    public boolean isSentToProvider(String docNo, String providerNo) {
        if (docNo != null && providerNo != null) {
            try {
                int dn = Integer.parseInt(docNo.trim());
                providerNo = providerNo.trim();
                String sql = "select * from providerLabRouting plr where plr.lab_type='DOC' and plr.lab_no=? and plr.provider_no=?";

                Query q = entityManager.createNativeQuery(sql);
                q.setParameter(1, dn);
                q.setParameter(2, providerNo);
                List<Object[]> rs = q.getResultList();

                logger.debug(sql);
                if (!rs.isEmpty()) {
                    return true;
                } else
                    return false;
            } catch (Exception e) {
                logger.error(e.toString());
                return false;
            }
        } else {
            return false;
        }
    }

    //retrieve all documents from database

    /**
     * Wrapper function for non paged document queries.
     */
    @SuppressWarnings("rawtypes")
    public ArrayList populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName,
                                                 String patientLastName, String patientHealthNumber, String status) {
        return populateDocumentResultsData(providerNo, demographicNo, patientFirstName, patientLastName,
            patientHealthNumber, status, false, null, null, false, null);
    }

    @SuppressWarnings({"unchecked", "deprecation"})
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName,
                                                                String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                                Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal) {

        return populateDocumentResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, null, null);
    }

    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName,
                                                                String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                                Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate) {
        return populateDocumentResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, null);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Builds one of eight native queries: labs and documents mixed or not, crossed with the
     * unmatched view ({@code demographicNo} {@code "0"}), one patient, a name or health-number
     * search, or the provider's whole list. Each row carries the document's type as its
     * discipline, which the Inbox views show in their Discipline column, and its saved
     * description ({@code document.docdesc}); a blank value of either is returned as none. The
     * clinic's Inbox date preference picks the received or observation date
     * for filtering, display and order. Query failures propagate; browser callers may
     * explicitly display recoverable row omissions.</p>
     */
    @SuppressWarnings("unchecked")
    public ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName,
                                                                String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                                Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate,
                                                                Date acknowledgedSince) {
        return readDocumentResults(providerNo, demographicNo, patientFirstName, patientLastName,
                patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal,
                startDate, endDate, acknowledgedSince).requireComplete();
    }

    @SuppressWarnings("unchecked")
    public InboxDocumentResults readDocumentResults(String providerNo, String demographicNo, String patientFirstName,
                                                                String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                                Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate,
                                                                Date acknowledgedSince) {
        if (providerNo == null) {
            providerNo = "";
        }
        boolean searchProvider = !"-1".equals(providerNo);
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
        if (status == null) {
            status = "";
        }

        SystemPreferencesDao systemPreferencesDao = SpringUtils.getBean(SystemPreferencesDao.class);
        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        int omittedRows = 0;
        String sql = "";
        String dateSearchType = "serviceObservation";

        SystemPreferences systemPreferences = systemPreferencesDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
        if (systemPreferences != null) {
            if (systemPreferences.getValue() != null && !systemPreferences.getValue().isEmpty()) {
                dateSearchType = systemPreferences.getValue();
            }
        }

        // The clinic's Inbox date preference: "receivedCreated" filters, shows and orders documents
        // by the date they were received; anything else uses the observation date. Every query
        // shape selects and orders by the same column.
        boolean byReceivedDate = "receivedCreated".equals(dateSearchType);
        String selectedDateColumn = byReceivedDate ? "doc.contentdatetime" : "doc.observationdate";
        String documentOrderBy = " ORDER BY " + selectedDateColumn + " DESC, doc.document_no DESC ";

        String dateSql = "";
        SimpleDateFormat dateSqlFormatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        //Check if the startDate is null, if a date exists then creates the SQL for the startDate
        if (startDate != null) {
            if (byReceivedDate) {
                dateSql += " AND doc.contentdatetime >= :startDate";
            } else {
                dateSql += " AND doc.observationdate >= :startDate";
            }
        }

        //Check if the endDate is null, if a date exists then creates the SQL for the endDate
        if (endDate != null) {
            if (byReceivedDate) {
                dateSql += " AND doc.contentdatetime <= :endDate";
            } else {
                dateSql += " AND doc.observationdate <= :endDate";
            }
        }
        String isDocAbnormalSql = "";
        if (isAbnormal != null) {
            if (isAbnormal) {
                isDocAbnormalSql = " AND doc.abnormal = TRUE ";
            } else {
                isDocAbnormalSql = " AND (doc.abnormal = FALSE OR doc.abnormal IS NULL) ";
            }
        }
        // A deleted document keeps its routing rows so it can be restored, but it is not an inbox item. Leave it out
        // before LIMIT: a page that held only deleted documents came back empty, and the Inbox took an empty page for
        // the end of the list and never asked for the active documents after it. Every query shape below appends
        // this fragment with its document alias; a routing row with no document row (doc.status NULL) still reaches
        // the loop, which reports it as unreadable.
        isDocAbnormalSql = " AND (doc.status IS NULL OR doc.status <> 'D') " + isDocAbnormalSql;
        // Acknowledging stamps the routing row, so the acknowledgement bound sits on the routing
        // row (alias plr in every subquery that reads one), never on the document's own dates.
        String routingStatusSql = ("".equals(status) ? " IS NOT NULL " : " = :status ")
            + (acknowledgedSince == null ? "" : " AND plr.timestamp >= :acknowledgedSince ");

        int docNoLoc = -1;
        int statusLoc = -1;
        int lastNameLoc = -1;
        int firstNameLoc = -1;
        int hinLoc = -1;
        int sexLoc = -1;
        int moduleLoc = -1;
        // Every query shape below selects the document's own description (document.docdesc) at
        // descriptionLoc. Six shapes once read document.doctype there instead (every mixed
        // labs-and-documents shape, and the separate shapes for one patient or a name search).
        // The Inbox views show a document's type in their Discipline column, which the row carries
        // as its discipline, read from the loaded document below; the lab_type column the shapes
        // still select is no longer read (#5685).
        int descriptionLoc = -1;
        int updateDateLoc = -1;
        try {

            // Get documents by demographic
            //if (demographicNo != null && !"".equals(demographicNo)) {
            // Get mix from labs
            if (mixLabsAndDocs) {
                if ("0".equals(demographicNo)) {
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 4;
                    firstNameLoc = 5;
                    hinLoc = 6;
                    sexLoc = 7;
                    moduleLoc = 8;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    sql = " SELECT X.id, X.lab_no as document_no, X.status, X.lab_type as doctype, d.last_name, d.first_name, hin, sex, d.demographic_no as module_id, "
                        + selectedDateColumn + ", doc.docdesc as description, date(doc.updatedatetime) "
                        + " FROM document doc, "
                        + " (SELECT plr.id, plr.lab_type, plr.lab_no, plr.status "
                        + "  FROM patientLabRouting plr2, providerLabRouting plr, hl7TextInfo info "
                        + "  WHERE plr.lab_no = plr2.lab_no "
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + "    AND plr.status " + routingStatusSql
                        + "    AND plr.lab_type = 'HL7'   "
                        + "    AND plr2.lab_type = 'HL7' "
                        + "    AND plr2.demographic_no = '0' "
                        + "    AND info.lab_no = plr.lab_no "
                        + (isAbnormal != null && isAbnormal ? "AND info.result_status = 'A'" : isAbnormal != null
                        && !isAbnormal ? "AND (info.result_status IS NULL OR info.result_status != 'A')" : "")
                        + " UNION "
                        + " SELECT plr.id, plr.lab_type, plr.lab_no, plr.status "
                        + " FROM providerLabRouting plr, ctl_document cd  "
                        + " WHERE plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + " AND cd.document_no  = plr.lab_no "
                        + " AND cd.module_id = -1 "
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " ORDER BY id DESC "
                        + " ) AS X "
                        + " LEFT JOIN demographic d "
                        + " ON d.demographic_no = -1 "
                        + " WHERE X.lab_type = 'DOC' AND doc.document_no = X.lab_no "
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no"
                        + documentOrderBy
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");

                } else if (demographicNo != null && !"".equals(demographicNo)) {
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 3;
                    firstNameLoc = 4;
                    hinLoc = 5;
                    sexLoc = 6;
                    moduleLoc = 7;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    sql = " SELECT plr.id, doc.document_no, plr.status, d.last_name, d.first_name, hin, sex, d.demographic_no as module_id,"
                        + selectedDateColumn + ", plr.lab_type as doctype, doc.docdesc as description, date(doc.updatedatetime) "
                        + " FROM demographic d, providerLabRouting plr, document doc, "
                        + " (SELECT * FROM "
                        + " (SELECT DISTINCT plr.id, plr.lab_type FROM providerLabRouting plr, ctl_document cd "
                        + " WHERE 	" + " (cd.module_id = :demographicNo "
                        + "	AND cd.document_no = plr.lab_no"
                        + "	AND plr.lab_type = 'DOC'  	"
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo )" : " )")
                        + " ORDER BY id DESC) AS Y"
                        + " UNION"
                        + " SELECT * FROM"
                        + " (SELECT DISTINCT plr.id, plr.lab_type FROM providerLabRouting plr, patientLabRouting plr2"
                        + " WHERE"
                        + "	plr.lab_type = 'HL7' AND plr2.lab_type = 'HL7'"
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 	AND plr.lab_no = plr2.lab_no AND plr2.demographic_no = :demographicNo "
                        + " ORDER BY id DESC) AS Z"
                        + " ORDER BY id DESC "
                        + " ) AS X "
                        + " WHERE X.lab_type = 'DOC' and X.id = plr.id and doc.document_no = plr.lab_no and d.demographic_no = :demographicNo "
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no"
                        + documentOrderBy
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
                } else if (patientSearch) { // N arg
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 3;
                    firstNameLoc = 4;
                    hinLoc = 5;
                    sexLoc = 6;
                    moduleLoc = 7;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    // Patient-search columns are COALESCEd: a NULL HIN or name (uninsured, newborn,
                    // out-of-province or imported patients) never satisfies LIKE, so a blank search
                    // field ("%%") would otherwise drop those patients from every Inbox search.
                    sql = " SELECT plr.id, doc.document_no, plr.status, d.last_name, d.first_name, hin, sex, d.demographic_no as module_id, "
                        + selectedDateColumn + ", plr.lab_type as doctype, doc.docdesc as description, date(doc.updatedatetime) "
                        + " FROM demographic d, providerLabRouting plr, document doc,  "
                        + " (SELECT * FROM "
                        + "	 (SELECT * FROM  "
                        + "		(SELECT DISTINCT plr.id, plr.lab_type, d.demographic_no "
                        + "			FROM providerLabRouting plr, ctl_document cd, demographic d "
                        + "			WHERE 	 "
                        + " (COALESCE(d.first_name, '') like :patientFirstName AND COALESCE(d.last_name, '') like :patientLastName AND COALESCE(d.hin, '') like :patientHealthNumber "
                        + "		AND cd.module_id = d.demographic_no 	AND cd.document_no = plr.lab_no	AND plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + "		) ORDER BY id DESC) AS Y "
                        + " 	UNION "
                        + "	SELECT * FROM "
                        + "		(SELECT DISTINCT plr.id, plr.lab_type, d.demographic_no "
                        + "		FROM providerLabRouting plr, patientLabRouting plr2, demographic d"
                        + (isAbnormal != null ? ", hl7TextInfo info " : " ")
                        + " WHERE COALESCE(d.first_name, '') like :patientFirstName AND COALESCE(d.last_name, '') like :patientLastName AND COALESCE(d.hin, '') like :patientHealthNumber "
                        + "		AND	plr.lab_type = 'HL7' AND plr2.lab_type = 'HL7' "
                        + (isAbnormal != null ? " AND plr.lab_no = info.lab_no AND (info.result_status IS NULL OR info.result_status != 'A') "
                        : " ")
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 	AND plr.lab_no = plr2.lab_no AND plr2.demographic_no = d.demographic_no ORDER BY id DESC) AS Z "
                        + " 			ORDER BY id DESC) AS X "
                        + " 	  ) AS Z  "
                        + " WHERE Z.lab_type = 'DOC' and Z.id = plr.id and doc.document_no = plr.lab_no and d.demographic_no = Z.demographic_no "
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no"
                        + documentOrderBy
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");

                } else {
                    docNoLoc = 0;
                    statusLoc = 1;
                    lastNameLoc = 2;
                    firstNameLoc = 3;
                    hinLoc = 4;
                    sexLoc = 5;
                    moduleLoc = 6;
                    descriptionLoc = 9;
                    updateDateLoc = 10;
                    // N
                    // document_no, status, last_name, first_name, hin, sex, module_id, observationdate
                    sql = "SELECT doc.document_no, plr.status, d.last_name, d.first_name, d.hin, d.sex, cd.module_id,"
                        + selectedDateColumn + ", plr.lab_type, doc.docdesc as description, date(doc.updatedatetime) "
                        + "FROM document doc "
                        + "LEFT JOIN providerLabRouting plr ON doc.document_no = plr.lab_no "
                        + "LEFT JOIN ctl_document cd ON cd.document_no = doc.document_no "
                        + "LEFT JOIN demographic d ON cd.module_id = d.demographic_no "
                        + "WHERE plr.lab_type = 'DOC' "
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " AND plr.status " + routingStatusSql
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no "
                        + documentOrderBy
                        + (isPaged ? " LIMIT " + (page * pageSize) + "," + pageSize : "");
                }
            } else { // Don't mix labs and docs.
                if ("0".equals(demographicNo)) {
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 6;
                    firstNameLoc = 7;
                    hinLoc = 8;
                    sexLoc = 9;
                    moduleLoc = 3;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    sql = "SELECT plr.id, doc.document_no, plr.status, demographic_no as module_id,"
                        + selectedDateColumn + ", plr.lab_type as doctype, last_name, first_name, hin, sex, docdesc, date(doc.updatedatetime) as updateDateLoc"
                        + " FROM providerLabRouting plr"
                        + " LEFT JOIN document doc ON doc.document_no = plr.lab_no"
                        + " RIGHT JOIN ctl_document cd ON cd.document_no = plr.lab_no AND cd.module_id = -1"
                        + " LEFT JOIN demographic d ON d.demographic_no = -1"
                        + " WHERE plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no"
                        + documentOrderBy
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
                } else if (demographicNo != null && !"".equals(demographicNo)) {
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 3;
                    firstNameLoc = 4;
                    hinLoc = 5;
                    sexLoc = 6;
                    moduleLoc = 7;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    sql = "SELECT plr.id, doc.document_no, plr.status, last_name, first_name, hin, sex, module_id,"
                        + selectedDateColumn + ", plr.lab_type as doctype, doc.docdesc as description, date(doc.updatedatetime) "
                        + "FROM ctl_document cd, demographic d, providerLabRouting plr, document doc "
                        + "WHERE d.demographic_no = :demographicNo "
                        + "	AND cd.module_id = d.demographic_no "
                        + "	AND cd.document_no = plr.lab_no "
                        + "	AND plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + "	AND doc.document_no = cd.document_no "
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no"
                        + documentOrderBy
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
                } else if (patientSearch) {
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 3;
                    firstNameLoc = 4;
                    hinLoc = 5;
                    sexLoc = 6;
                    moduleLoc = 7;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    // Patient-search columns are COALESCEd: a NULL HIN or name (uninsured, newborn,
                    // out-of-province or imported patients) never satisfies LIKE, so a blank search
                    // field ("%%") would otherwise drop those patients from every Inbox search.
                    sql = "SELECT plr.id, doc.document_no, plr.status, last_name, first_name, hin, sex, module_id,"
                        + selectedDateColumn + ", plr.lab_type as doctype, doc.docdesc as description, date(doc.updatedatetime) "
                        + "FROM ctl_document cd, demographic d, providerLabRouting plr, document doc "
                        + "WHERE COALESCE(d.first_name, '') like :patientFirstName AND COALESCE(d.last_name, '') like :patientLastName AND COALESCE(d.hin, '') like :patientHealthNumber "
                        + "	AND cd.module_id = d.demographic_no "
                        + "	AND cd.document_no = plr.lab_no "
                        + "	AND plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + "	AND doc.document_no = cd.document_no "
                        + isDocAbnormalSql
                        + dateSql
                        + " GROUP BY doc.document_no"
                        + documentOrderBy
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
                } else {
                    docNoLoc = 1;
                    statusLoc = 2;
                    lastNameLoc = 3;
                    firstNameLoc = 4;
                    hinLoc = 5;
                    sexLoc = 6;
                    moduleLoc = 7;
                    descriptionLoc = 10;
                    updateDateLoc = 11;
                    sql = " SELECT * "
                        + " FROM (SELECT plr.id, doc.document_no, plr.status, last_name, first_name, hin, sex, module_id,"
                        + selectedDateColumn + ", plr.lab_type as doctype, docdesc, updatedatetime "
                        + " FROM ctl_document cd, demographic d, providerLabRouting plr, document doc "
                        + " WHERE (cd.module_id = d.demographic_no) "
                        + " 	AND cd.document_no = plr.lab_no "
                        + " 	AND plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + " 	AND doc.document_no = cd.document_no  "
                        + isDocAbnormalSql
                        + dateSql
                        + " UNION "
                        + " SELECT X.id, X.lab_no as document_no, X.status, last_name, first_name, hin, sex, X.module_id,"
                        + (byReceivedDate ? "X.contentdatetime" : "X.observationdate") + ", X.lab_type as doctype, docdesc, updatedatetime "
                        + " FROM (SELECT plr.id, plr.lab_no, plr.status, plr.lab_type, cd.module_id,"
                        + (byReceivedDate ? "contentdatetime" : "observationdate") + ", docdesc, updatedatetime "
                        + " FROM ctl_document cd, providerLabRouting plr, document d "
                        + " WHERE plr.lab_type = 'DOC' "
                        + " AND plr.status " + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + " AND plr.lab_no = cd.document_no " + " AND cd.module_id = -1 "
                        + " AND d.document_no = cd.document_no "
                        + isDocAbnormalSql.replaceAll("doc.", "d.")
                        + dateSql.replaceAll("doc.", "d.")
                        + " ) AS X " + " LEFT JOIN demographic d "
                        + " ON d.demographic_no = -1"
                        + ") AS X "
                        + " GROUP BY document_no"
                        + " ORDER BY " + (byReceivedDate ? "contentdatetime DESC," : "observationdate DESC,") + " document_no DESC"
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
                }
            }

            logger.debug(sql);

            Query query = entityManager.createNativeQuery(sql);

            // Bind temporal values as timestamps, not strings: DATE/TIMESTAMP columns must
            // not depend on database-specific VARCHAR coercion.
            // Set other parameters based on the presence of placeholders in the SQL string.
            if (startDate != null && sql.contains(":startDate")) query.setParameter("startDate", new java.sql.Timestamp(startDate.getTime()));
            if (endDate != null && sql.contains(":endDate")) query.setParameter("endDate", new java.sql.Timestamp(endDate.getTime()));
            if (providerNo != null && sql.contains(":providerNo")) query.setParameter("providerNo", providerNo);
            if (status != null && sql.contains(":status")) query.setParameter("status", status);
            if (acknowledgedSince != null && sql.contains(":acknowledgedSince")) query.setParameter("acknowledgedSince", new java.sql.Timestamp(acknowledgedSince.getTime()));
            if (demographicNo != null && sql.contains(":demographicNo")) query.setParameter("demographicNo", demographicNo);
            if (patientFirstName != null && sql.contains(":patientFirstName")) query.setParameter("patientFirstName", "%" + patientFirstName + "%");
            if (patientLastName != null && sql.contains(":patientLastName")) query.setParameter("patientLastName", "%" + patientLastName + "%");
            if (patientHealthNumber != null && sql.contains(":patientHealthNumber")) query.setParameter("patientHealthNumber", "%" + patientHealthNumber + "%");

            List<Object[]> result = query.getResultList();
            for (Object[] r : result) {
                String documentValue = getStringValue(r[docNoLoc]);
                Integer documentNo = parseDocumentNumber(documentValue);
                if (documentNo == null) { omittedRows++; continue; }
                DocumentDao documentDao = SpringUtils.getBean(DocumentDao.class);
                Document document = documentDao.find(documentNo.intValue());
                if (document == null) { omittedRows++; continue; }
                // A deleted document keeps its routing rows so that it can be restored. It is not
                // an inbox item, and not a row the inbox failed to read: counting it warned "results
                // are incomplete" on every load of that page. The query already leaves deleted documents
                // out; this catches one deleted between the query and this read.
                if (document.getStatus() == 'D') { continue; }
                LabResultData lbData = new LabResultData(LabResultData.DOCUMENT);
                lbData.labType = LabResultData.DOCUMENT;


                lbData.segmentID = getStringValue(r[docNoLoc]);

                if (demographicNo == null && !providerNo.equals("0")) {
                    lbData.acknowledgedStatus = getStringValue(r[statusLoc]);
                } else {
                    lbData.acknowledgedStatus = "U";
                }

                lbData.healthNumber = "";
                lbData.patientName = "Not, Assigned";
                lbData.sex = "";

                lbData.isMatchedToPatient = r[lastNameLoc] != null;

                if (lbData.isMatchedToPatient) {
                    lbData.patientName = getStringValue(r[lastNameLoc]) + ", " + getStringValue(r[firstNameLoc]);
                    lbData.healthNumber = getStringValue(r[hinLoc]);
                    lbData.sex = getStringValue(r[sexLoc]);
                    lbData.setLabPatientId(getStringValue(r[moduleLoc]));

                } else {
                    lbData.patientName = "Not, Assigned";
                }

                if (logger.isDebugEnabled()) {
                    logger.debug("DOCUMENT " + lbData.isMatchedToPatient());
                }
                lbData.accessionNumber = "";

                Date contentDateTime = document.getContentdatetime();

                // Set result status based on document abnormal flag
                // "A" for abnormal (displays in red), "N" for normal
                lbData.resultStatus = document.isAbnormal() ? "A" : "N";
                lbData.abn = document.isAbnormal();

                // Native query dates can be LocalDate/LocalDateTime in Hibernate 7.
                // The document is already loaded above: use its mapped date values rather
                // than parsing driver-dependent strings and silently dropping inbox rows.
                Date selectedDate = byReceivedDate
                        ? contentDateTime : document.getObservationdate();
                SimpleDateFormat dateOnlyFormatter = new SimpleDateFormat("yyyy-MM-dd");
                if (selectedDate != null) {
                    lbData.dateTime = byReceivedDate
                            ? dateSqlFormatter.format(selectedDate) : dateOnlyFormatter.format(selectedDate);
                    lbData.setDateObj(selectedDate);
                } else if (document.getUpdatedatetime() != null) {
                    lbData.dateTime = dateOnlyFormatter.format(document.getUpdatedatetime());
                    lbData.setDateObj(document.getUpdatedatetime());
                } else if (contentDateTime != null) {
                    lbData.dateTime = dateSqlFormatter.format(contentDateTime);
                    lbData.setDateObj(contentDateTime);
                }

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
                } else if (lbData.reportStatus != null && lbData.reportStatus.equals("X")) {
                    lbData.cancelledReport = true;
                } else {

                    lbData.finalRes = false;
                }


                // A document's discipline is its type: every Inbox view shows it in the Discipline
                // column (#5685). Null-safe, as document.doctype is nullable.
                lbData.discipline = StringUtils.defaultIfBlank(document.getDoctype(), null);

                // Null-safe: a NullPointerException here would end the loop in the catch below
                // and silently drop this row and every row after it from the Inbox page.
                lbData.description = StringUtils.defaultIfBlank(getStringValue(r[descriptionLoc]), null);

                lbData.lastUpdateDate = getStringValue(r[updateDateLoc]);

                lbData.finalResultsCount = 0;
                labResults.add(lbData);
            }

        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.DataAccessException e) {
            throw new IllegalStateException("Could not read inbox documents", e);
        }
        return new InboxDocumentResults(labResults, omittedRows);
    }

    private static Integer parseDocumentNumber(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,9}")) return null;
        try { return Integer.valueOf(value); }
        catch (NumberFormatException invalid) { return null; }
    }

    private String getStringValue(Object value) {
        return value != null ? value.toString() : null;
    }
}
