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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA implementation of {@link InboxResultsDao}.
 *
 * <p>Registered as Spring bean {@code inboxResultsDao} for lookup both by name
 * ({@code LabDataController}) and by interface ({@code InboxManagerImpl},
 * {@code DmsInboxManage2Action}).</p>
 *
 * @since 2026-12-18
 */
@Repository("inboxResultsDao")
@Transactional(readOnly = true)
public class JpaInboxResultsDao implements InboxResultsDao {

    private static final Logger logger = MiscUtils.getLogger();
    private static final Pattern POSITIVE_DECIMAL_INT = Pattern.compile("[1-9][0-9]{0,9}");
    private static final DateTimeFormatter DATE_ONLY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String PREF_RECEIVED_CREATED = "receivedCreated";
    private static final String PREF_SERVICE_OBSERVATION = "serviceObservation";

    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager;

    private DocumentDao documentDao;
    private SystemPreferencesDao systemPreferencesDao;

    public JpaInboxResultsDao() {
    }

    @Autowired(required = false)
    public void setDocumentDao(DocumentDao documentDao) {
        this.documentDao = documentDao;
    }

    @Autowired(required = false)
    public void setSystemPreferencesDao(SystemPreferencesDao systemPreferencesDao) {
        this.systemPreferencesDao = systemPreferencesDao;
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    @NativeSql({"consultdocs", "patientLabRouting", "hl7TextInfo"})
    public ArrayList populateHL7ResultsData(String demographicNo, String consultationId, boolean attached) {
        ArrayList<LabResultData> results = new ArrayList<>();
        if (StringUtils.isBlank(demographicNo)) {
            return results;
        }
        try {
            Set<String> attachedRoutingIds = new HashSet<>();
            if (StringUtils.isNotBlank(consultationId)) {
                Query attachedQuery = entityManager.createNativeQuery(
                        "SELECT plr.id "
                                + "FROM consultdocs cd "
                                + "INNER JOIN patientLabRouting plr ON plr.id = cd.document_no "
                                + "WHERE cd.requestId = ?1 "
                                + "AND cd.doctype = 'L' "
                                + "AND cd.deleted IS NULL "
                                + "ORDER BY cd.document_no");
                attachedQuery.setParameter(1, parseIntegerOrString(consultationId));
                List<?> attachedRows = attachedQuery.getResultList();
                for (Object row : attachedRows) {
                    if (row != null) {
                        attachedRoutingIds.add(String.valueOf(row));
                    }
                }
            }

            Query hl7Query = entityManager.createNativeQuery(
                    "SELECT MAX(hl7.label), "
                            + "hl7.lab_no, "
                            + "MAX(hl7.obr_date), "
                            + "MAX(hl7.discipline), "
                            + "MAX(hl7.accessionNum), "
                            + "MAX(hl7.final_result_count), "
                            + "MAX(plr.id) "
                            + "FROM hl7TextInfo hl7 "
                            + "INNER JOIN patientLabRouting plr ON plr.lab_no = hl7.lab_no "
                            + "WHERE plr.lab_type = 'HL7' "
                            + "AND plr.demographic_no = ?1 "
                            + "GROUP BY hl7.lab_no "
                            + "ORDER BY MAX(hl7.obr_date) DESC, hl7.lab_no DESC");
            hl7Query.setParameter(1, parseIntegerOrString(demographicNo));

            List<Object[]> rows = hl7Query.getResultList();
            for (Object[] row : rows) {
                String routingId = asString(row[6]);
                boolean isAttached = attachedRoutingIds.contains(routingId);
                if (attached != isAttached) {
                    continue;
                }
                LabResultData data = new LabResultData(LabResultData.HL7TEXT);
                data.labType = LabResultData.HL7TEXT;
                data.label = asString(row[0]);
                data.segmentID = asString(row[1]);
                data.dateTime = asString(row[2]);
                data.discipline = asString(row[3]);
                data.accessionNumber = asString(row[4]);
                data.finalResultsCount = asInt(row[5]);
                data.setLabPatientId(routingId);
                results.add(data);
            }
        } catch (RuntimeException e) {
            logger.error("Unable to populate consultation HL7 results: {}", LogSafe.exceptionTrace(e));
            return new ArrayList<>();
        }
        return results;
    }

    @Override
    @NativeSql({"providerLabRouting"})
    public boolean isSentToProvider(String docNo, String providerNo) {
        if (docNo == null || providerNo == null) {
            return false;
        }
        int parsedDocNo;
        try {
            parsedDocNo = Integer.parseInt(docNo.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        try {
            Query query = entityManager.createNativeQuery(
                    "SELECT 1 FROM providerLabRouting "
                            + "WHERE lab_type = 'DOC' AND lab_no = ?1 AND provider_no = ?2");
            query.setParameter(1, parsedDocNo);
            query.setParameter(2, providerNo.trim());
            query.setMaxResults(1);
            return !query.getResultList().isEmpty();
        } catch (RuntimeException e) {
            logger.error("Unable to verify provider routing for document: {}", LogSafe.exceptionTrace(e));
            return false;
        }
    }

    @Override
    @SuppressWarnings("rawtypes")
    public ArrayList populateDocumentResultsData(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status) {
        return populateDocumentResultsData(
                providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber,
                status, false, null, null, false, null, null, null);
    }

    @Override
    public ArrayList<LabResultData> populateDocumentResultsData(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            boolean mixLabsAndDocs,
            Boolean isAbnormal) {
        return populateDocumentResultsData(
                providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber,
                status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, null, null);
    }

    @Override
    public ArrayList<LabResultData> populateDocumentResultsData(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            boolean mixLabsAndDocs,
            Boolean isAbnormal,
            Date startDate,
            Date endDate) {
        return readDocumentResults(
                providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber,
                status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, null)
                .requireComplete();
    }

    @Override
    public List<LabResultData> populateDocumentResultsData(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            boolean mixLabsAndDocs,
            Boolean isAbnormal,
            Date startDate,
            Date endDate,
            Date acknowledgedSince) {
        return readDocumentResults(
                providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber,
                status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, acknowledgedSince)
                .requireComplete();
    }

    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"providerLabRouting", "document", "ctl_document", "demographic"})
    public InboxDocumentResults readDocumentResults(
            String providerNo,
            String demographicNo,
            String firstName,
            String lastName,
            String healthNumber,
            String status,
            boolean paged,
            Integer page,
            Integer pageSize,
            boolean mixed,
            Boolean abnormal,
            Date start,
            Date end,
            Date acknowledgedSince) {
        String safeProviderNo = StringUtils.defaultString(providerNo);
        String safeFirstName = StringUtils.defaultString(firstName);
        String safeLastName = StringUtils.defaultString(lastName);
        String safeHealthNumber = StringUtils.defaultString(healthNumber);
        String safeStatus = StringUtils.defaultString(status);

        boolean searchProvider = !"-1".equals(safeProviderNo);
        boolean patientSearch = !safeFirstName.isEmpty() || !safeLastName.isEmpty() || !safeHealthNumber.isEmpty();
        boolean byReceivedDate = isReceivedDateMode();
        String dateColumn = byReceivedDate ? "doc.contentdatetime" : "doc.observationdate";

        try {
            QuerySpec spec = buildDocumentQuery(
                    safeProviderNo,
                    demographicNo,
                    safeFirstName,
                    safeLastName,
                    safeHealthNumber,
                    safeStatus,
                    searchProvider,
                    patientSearch,
                    mixed,
                    abnormal,
                    start,
                    end,
                    acknowledgedSince,
                    dateColumn);

            Query query = entityManager.createNativeQuery(spec.sql());
            for (Map.Entry<String, Object> entry : spec.params().entrySet()) {
                query.setParameter(entry.getKey(), entry.getValue());
            }
            if (paged) {
                int safePage = page == null || page < 0 ? 0 : page;
                int safePageSize = pageSize == null || pageSize <= 0 ? 20 : pageSize;
                long offsetLong = (long) safePage * safePageSize;
                int offset = offsetLong > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) offsetLong;
                query.setFirstResult(offset);
                query.setMaxResults(safePageSize);
            }

            List<Object[]> rows = query.getResultList();
            return mapDocumentRows(rows, demographicNo, safeProviderNo, byReceivedDate);
        } catch (PersistenceException | DataAccessException e) {
            throw new IllegalStateException("Could not read inbox documents", e);
        }
    }

    private QuerySpec buildDocumentQuery(
            String providerNo,
            String demographicNo,
            String firstName,
            String lastName,
            String healthNumber,
            String status,
            boolean searchProvider,
            boolean patientSearch,
            boolean mixed,
            Boolean abnormal,
            Date start,
            Date end,
            Date acknowledgedSince,
            String dateColumn) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder sql = new StringBuilder(512);

        sql.append("SELECT plr.lab_no, ")
                .append("MAX(plr.status), ")
                .append("MAX(d.last_name), ")
                .append("MAX(d.first_name), ")
                .append("MAX(d.hin), ")
                .append("MAX(d.sex), ")
                .append("MAX(cd.module_id), ")
                .append("MAX(doc.docdesc), ")
                .append("MAX(doc.updatedatetime), ")
                .append("MAX(").append(dateColumn).append(") ")
                .append("FROM providerLabRouting plr ")
                .append("LEFT JOIN document doc ON doc.document_no = plr.lab_no ");

        boolean unmatched = "0".equals(demographicNo);
        boolean singlePatient = !unmatched && demographicNo != null && !demographicNo.isEmpty();

        if (unmatched) {
            sql.append("INNER JOIN ctl_document cd ON cd.document_no = plr.lab_no ")
                    .append("LEFT JOIN demographic d ON 1 = 0 ");
        } else if (singlePatient) {
            sql.append("INNER JOIN ctl_document cd ON cd.document_no = plr.lab_no ")
                    .append("INNER JOIN demographic d ON d.demographic_no = cd.module_id ");
        } else if (patientSearch) {
            sql.append("INNER JOIN ctl_document cd ON cd.document_no = plr.lab_no ")
                    .append("INNER JOIN demographic d ON d.demographic_no = cd.module_id ");
        } else {
            sql.append("LEFT JOIN ctl_document cd ON cd.document_no = plr.lab_no ")
                    .append("LEFT JOIN demographic d ON d.demographic_no = cd.module_id ");
        }

        sql.append("WHERE plr.lab_type = 'DOC' ")
                .append("AND (doc.status IS NULL OR doc.status <> 'D') ");

        if (searchProvider) {
            sql.append("AND plr.provider_no = :providerNo ");
            params.put("providerNo", providerNo);
        }

        if (status.isEmpty()) {
            sql.append("AND plr.status IS NOT NULL ");
        } else {
            sql.append("AND plr.status = :status ");
            params.put("status", status);
        }

        if (acknowledgedSince != null) {
            sql.append("AND plr.timestamp >= :acknowledgedSince ");
            params.put("acknowledgedSince", new Timestamp(acknowledgedSince.getTime()));
        }

        if (Boolean.TRUE.equals(abnormal)) {
            sql.append("AND doc.abnormal = TRUE ");
        } else if (Boolean.FALSE.equals(abnormal)) {
            sql.append("AND (doc.abnormal = FALSE OR doc.abnormal IS NULL) ");
        }

        if (start != null) {
            sql.append("AND ").append(dateColumn).append(" >= :startDate ");
            params.put("startDate", new Timestamp(start.getTime()));
        }
        if (end != null) {
            sql.append("AND ").append(dateColumn).append(" <= :endDate ");
            params.put("endDate", new Timestamp(end.getTime()));
        }

        if (unmatched) {
            sql.append("AND cd.module_id = -1 ");
        } else if (singlePatient) {
            sql.append("AND cd.module_id = :demographicNo ");
            params.put("demographicNo", parseIntegerOrString(demographicNo));
        } else if (patientSearch) {
            sql.append("AND COALESCE(d.first_name, '') LIKE :patientFirstName ")
                    .append("AND COALESCE(d.last_name, '') LIKE :patientLastName ")
                    .append("AND COALESCE(d.hin, '') LIKE :patientHealthNumber ");
            params.put("patientFirstName", "%" + firstName + "%");
            params.put("patientLastName", "%" + lastName + "%");
            params.put("patientHealthNumber", "%" + healthNumber + "%");
        } else if (mixed) {
            sql.append("AND (cd.module_id = -1 OR d.demographic_no IS NOT NULL OR cd.document_no IS NULL) ");
        }

        sql.append("GROUP BY plr.lab_no ")
                .append("ORDER BY MAX(").append(dateColumn).append(") DESC, plr.lab_no DESC");

        return new QuerySpec(sql.toString(), params);
    }

    private InboxDocumentResults mapDocumentRows(
            List<Object[]> rows,
            String demographicNo,
            String providerNo,
            boolean byReceivedDate) {
        DocumentDao docDao = resolveDocumentDao();
        List<LabResultData> items = new ArrayList<>(rows.size());
        int omittedRows = 0;

        for (Object[] row : rows) {
            Integer documentNo = parsePositiveDocumentNo(row[0]);
            if (documentNo == null) {
                omittedRows++;
                continue;
            }
            Document document = docDao.find(documentNo);
            if (document == null) {
                omittedRows++;
                continue;
            }
            if (document.getStatus() == 'D') {
                continue;
            }

            LabResultData lbData = new LabResultData(LabResultData.DOCUMENT);
            lbData.labType = LabResultData.DOCUMENT;
            lbData.segmentID = String.valueOf(documentNo);

            String routingStatus = asString(row[1]);
            if (demographicNo == null && !"0".equals(providerNo)) {
                lbData.acknowledgedStatus = routingStatus;
            } else {
                lbData.acknowledgedStatus = "U";
            }

            String lastName = row[2] != null ? row[2].toString() : null;
            String firstName = row[3] != null ? row[3].toString() : null;
            String hin = row[4] != null ? row[4].toString() : null;
            String sex = row[5] != null ? row[5].toString() : null;
            String moduleId = row[6] != null ? row[6].toString() : null;
            String descriptionCol = row[7] != null ? row[7].toString() : null;
            Object updateDateCol = row[8];

            lbData.isMatchedToPatient = (lastName != null);
            if (Boolean.TRUE.equals(lbData.isMatchedToPatient)) {
                lbData.patientName = lastName + ", " + StringUtils.defaultString(firstName);
                lbData.healthNumber = hin;
                lbData.sex = sex;
                lbData.setLabPatientId(moduleId);
            } else {
                lbData.patientName = "Not, Assigned";
                lbData.healthNumber = "";
                lbData.sex = "";
            }

            lbData.accessionNumber = "";
            lbData.requestingClient = "";
            lbData.priority = "----";
            lbData.reportStatus = "F";
            lbData.finalRes = true;
            lbData.cancelledReport = false;
            lbData.finalResultsCount = 0;

            boolean abnormal = document.isAbnormal();
            lbData.resultStatus = abnormal ? "A" : "N";
            lbData.abn = abnormal;

            populateDocumentDates(lbData, document, byReceivedDate);

            lbData.discipline = StringUtils.defaultIfBlank(document.getDoctype(), null);
            String descSource = descriptionCol != null ? descriptionCol : document.getDocdesc();
            lbData.description = StringUtils.defaultIfBlank(descSource, null);
            lbData.lastUpdateDate = updateDateCol != null ? updateDateCol.toString() : "";

            items.add(lbData);
        }

        return new InboxDocumentResults(items, omittedRows);
    }

    private static void populateDocumentDates(LabResultData lbData, Document document, boolean byReceivedDate) {
        Date selectedDate = byReceivedDate ? document.getContentdatetime() : document.getObservationdate();
        if (selectedDate != null) {
            lbData.dateTime = formatDate(selectedDate, byReceivedDate);
            lbData.setDateObj(selectedDate);
        } else if (document.getUpdatedatetime() != null) {
            lbData.dateTime = formatDate(document.getUpdatedatetime(), false);
            lbData.setDateObj(document.getUpdatedatetime());
        } else if (document.getContentdatetime() != null) {
            lbData.dateTime = formatDate(document.getContentdatetime(), true);
            lbData.setDateObj(document.getContentdatetime());
        }
    }

    private static String formatDate(Date date, boolean includeTime) {
        DateTimeFormatter fmt = (includeTime ? DATE_TIME_FORMAT : DATE_ONLY_FORMAT)
                .withZone(ZoneId.systemDefault());
        return fmt.format(date.toInstant());
    }

    private boolean isReceivedDateMode() {
        SystemPreferencesDao prefDao = resolveSystemPreferencesDao();
        String mode = PREF_SERVICE_OBSERVATION;
        if (prefDao != null) {
            SystemPreferences pref = prefDao.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
            if (pref != null && StringUtils.isNotBlank(pref.getValue())) {
                mode = pref.getValue().trim();
            }
        }
        return PREF_RECEIVED_CREATED.equals(mode);
    }

    private DocumentDao resolveDocumentDao() {
        return documentDao != null ? documentDao : SpringUtils.getBean(DocumentDao.class);
    }

    private SystemPreferencesDao resolveSystemPreferencesDao() {
        if (systemPreferencesDao != null) {
            return systemPreferencesDao;
        }
        try {
            return SpringUtils.getBean(SystemPreferencesDao.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Integer parsePositiveDocumentNo(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.toString().trim();
        if (!POSITIVE_DECIMAL_INT.matcher(text).matches()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(text);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Object parseIntegerOrString(String raw) {
        String trimmed = raw.trim();
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException e) {
            return trimmed;
        }
    }

    private static String asString(Object value) {
        return value == null ? "" : value.toString();
    }

    private static int asInt(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private record QuerySpec(String sql, Map<String, Object> params) {
    }
}
