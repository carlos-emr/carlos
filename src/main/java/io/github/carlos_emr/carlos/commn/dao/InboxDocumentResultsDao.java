/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.NativeQueryValues;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA/native-SQL implementation of {@link InboxResultsDao} registered as Spring bean
 * {@code inboxResultsDao}.
 *
 * <p>Uses a single unified {@code LEFT JOIN} query anchored on {@code providerLabRouting}
 * ({@code lab_type = 'DOC'}) so unmatched documents, single-patient queries, patient searches, and
 * clinic-wide listings share consistent deleted-document filtering, {@code inboxDateSearchType}
 * handling, {@code acknowledgedSince} bounds, and omission tracking.</p>
 *
 * @since 2026-12-19
 */
@Repository("inboxResultsDao")
@Transactional(readOnly = true)
public class InboxDocumentResultsDao implements InboxResultsDao {

    private static final DateTimeFormatter DATE_ONLY_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager;

    private DocumentDao documentDao;
    private SystemPreferencesDao systemPreferencesDao;

    /**
     * Public no-arg constructor required by Spring proxy instantiation.
     */
    public InboxDocumentResultsDao() {
    }

    /**
     * Optional Spring setter injection for {@link DocumentDao}.
     *
     * @param documentDao DocumentDao document entity repository
     */
    @Autowired(required = false)
    public void setDocumentDao(DocumentDao documentDao) {
        this.documentDao = documentDao;
    }

    /**
     * Optional Spring setter injection for {@link SystemPreferencesDao}.
     *
     * @param systemPreferencesDao SystemPreferencesDao system preferences repository
     */
    @Autowired(required = false)
    public void setSystemPreferencesDao(SystemPreferencesDao systemPreferencesDao) {
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * {@inheritDoc}
     */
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
                providerNo,
                demographicNo,
                patientFirstName,
                patientLastName,
                patientHealthNumber,
                status,
                isPaged,
                page,
                pageSize,
                mixLabsAndDocs,
                isAbnormal,
                startDate,
                endDate,
                acknowledgedSince).requireComplete();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"providerLabRouting", "document", "ctl_document", "demographic"})
    public InboxDocumentResults readDocumentResults(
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
        String normalizedProvider = coalesce(providerNo);
        String normalizedFirst = coalesce(patientFirstName);
        String normalizedLast = coalesce(patientLastName);
        String normalizedHin = coalesce(patientHealthNumber);
        String normalizedStatus = coalesce(status);

        String trimmedDemo = demographicNo == null ? null : demographicNo.trim();
        if (trimmedDemo != null && trimmedDemo.isEmpty()) {
            trimmedDemo = null;
        }

        boolean unmatchedMode = "0".equals(trimmedDemo);
        Integer singlePatientId = null;
        if (trimmedDemo != null && !unmatchedMode) {
            singlePatientId = parsePositiveInt(trimmedDemo);
            if (singlePatientId == null) {
                return new InboxDocumentResults(List.of(), 0);
            }
        }

        if (isPaged) {
            int safePage = page == null ? 0 : page;
            int safePageSize = pageSize == null ? 20 : pageSize;
            if (safePage < 0 || safePageSize < 0) {
                throw new IllegalArgumentException("Invalid inbox document pagination parameters");
            }
            if (safePageSize == 0) {
                return new InboxDocumentResults(List.of(), 0);
            }
        }

        boolean patientSearch = !normalizedFirst.isEmpty()
                || !normalizedLast.isEmpty()
                || !normalizedHin.isEmpty();

        try {
            boolean useReceivedCreated = isReceivedCreatedDateMode();
            String activeDateCol = useReceivedCreated ? "doc.contentdatetime" : "doc.observationdate";

            // A document can be linked to several patients. The patient asked for is chosen before the
            // links are reduced to one row per document; afterwards only the highest number is left.
            Map<String, Object> params = new LinkedHashMap<>();
            String linkedPatient = "";
            if (singlePatientId != null) {
                linkedPatient = "    AND link.module_id = :demographicNo ";
                params.put("demographicNo", singlePatientId);
            } else if (patientSearch && !unmatchedMode) {
                linkedPatient = "    AND LOWER(COALESCE(p.first_name, '')) LIKE :firstName "
                        + "    AND LOWER(COALESCE(p.last_name, '')) LIKE :lastName "
                        + "    AND LOWER(COALESCE(p.hin, '')) LIKE :hin ";
                params.put("firstName", "%" + normalizedFirst.toLowerCase(Locale.ROOT) + "%");
                params.put("lastName", "%" + normalizedLast.toLowerCase(Locale.ROOT) + "%");
                params.put("hin", "%" + normalizedHin.toLowerCase(Locale.ROOT) + "%");
            }
            boolean onePatientOnly = !linkedPatient.isEmpty();

            StringBuilder sql = new StringBuilder(
                    "SELECT plr.lab_no, MAX(plr.status), ctl.module_id, "
                            + "d.last_name, d.first_name, d.hin, d.sex, "
                            + "MAX(").append(activeDateCol).append("), "
                    + "doc.document_no, doc.status, doc.abnormal, doc.observationdate, "
                    + "doc.contentdatetime, doc.updatedatetime, doc.doctype, doc.docdesc "
                    + "FROM providerLabRouting plr "
                    + "LEFT JOIN document doc ON doc.document_no = plr.lab_no "
                    + "LEFT JOIN ("
                    + "    SELECT link.document_no, MAX(link.module_id) AS module_id "
                    + "    FROM ctl_document link "
                    + (onePatientOnly ? "    JOIN demographic p ON p.demographic_no = link.module_id " : "")
                    + "    WHERE link.module = 'demographic' "
                    + linkedPatient
                    + "    GROUP BY link.document_no"
                    + ") ctl ON ctl.document_no = plr.lab_no "
                    + "LEFT JOIN demographic d ON d.demographic_no = ctl.module_id "
                    + "WHERE plr.lab_type = 'DOC' "
                    + "AND (doc.status IS NULL OR doc.status <> 'D')");

            if (!"-1".equals(normalizedProvider)) {
                sql.append(" AND plr.provider_no = :providerNo");
                params.put("providerNo", normalizedProvider);
            }

            if (normalizedStatus.isEmpty()) {
                sql.append(" AND plr.status IS NOT NULL AND plr.status <> 'X'");
            } else {
                sql.append(" AND plr.status = :status");
                params.put("status", normalizedStatus);
            }

            if (unmatchedMode) {
                sql.append(" AND ctl.module_id = -1");
            } else if (onePatientOnly) {
                sql.append(" AND d.demographic_no IS NOT NULL");
            }

            if (Boolean.TRUE.equals(isAbnormal)) {
                sql.append(" AND doc.abnormal = TRUE");
            } else if (Boolean.FALSE.equals(isAbnormal)) {
                sql.append(" AND (doc.abnormal = FALSE OR doc.abnormal IS NULL)");
            }

            if (startDate != null) {
                sql.append(" AND ").append(activeDateCol).append(" >= :startDate");
                params.put("startDate", new Timestamp(startDate.getTime()));
            }
            if (endDate != null) {
                // Callers pass the last day as its midnight or as its last millisecond; both mean the whole day.
                sql.append(" AND ").append(activeDateCol).append(" < :dayAfterEnd");
                params.put("dayAfterEnd", Timestamp.valueOf(
                        Instant.ofEpochMilli(endDate.getTime()).atZone(ZoneId.systemDefault()).toLocalDate()
                                .plusDays(1).atStartOfDay()));
            }
            if (acknowledgedSince != null) {
                sql.append(" AND plr.timestamp >= :acknowledgedSince");
                params.put("acknowledgedSince", new Timestamp(acknowledgedSince.getTime()));
            }

            sql.append(" GROUP BY plr.lab_no, ctl.module_id, d.last_name, d.first_name, d.hin, d.sex, "
                    + "doc.document_no, doc.status, doc.abnormal, doc.observationdate, "
                    + "doc.contentdatetime, doc.updatedatetime, doc.doctype, doc.docdesc "
                    + "ORDER BY MAX(")
                    .append(activeDateCol)
                    .append(") DESC, plr.lab_no DESC");

            Query query = entityManager.createNativeQuery(sql.toString());
            params.forEach(query::setParameter);
            if (isPaged) {
                int safePage = page == null ? 0 : Math.max(0, page);
                int safePageSize = pageSize == null ? 20 : Math.max(1, Math.min(pageSize, 200));
                long offset = (long) safePage * (long) safePageSize;
                if (offset > Integer.MAX_VALUE) {
                    return new InboxDocumentResults(List.of(), 0);
                }
                query.setFirstResult((int) offset);
                query.setMaxResults(safePageSize);
            }

            List<Object[]> rows = query.getResultList();
            boolean unscopedPatient = (trimmedDemo == null);
            return hydrateRows(rows, unscopedPatient, normalizedProvider, useReceivedCreated);
        } catch (PersistenceException | DataAccessException e) {
            throw new IllegalStateException("Failed to read inbox document results", e);
        }
    }

    private InboxDocumentResults hydrateRows(
            List<Object[]> rows,
            boolean unscopedPatient,
            String normalizedProvider,
            boolean useReceivedCreated) {
        List<LabResultData> items = new ArrayList<>(rows.size());
        int omittedRows = 0;

        for (Object[] row : rows) {
            Integer documentNo = extractPositiveDocumentNo(row[0]);
            if (documentNo == null) {
                omittedRows++;
                continue;
            }
            // Use the joined primary key to detect missing document rows (distinct from nullable display columns).
            if (row[8] == null) {
                omittedRows++;
                continue;
            }
            String docStatus = NativeQueryValues.asString(row[9]);
            if ("D".equals(docStatus)) {
                // Concurrently soft-deleted documents are skipped without inflating omittedRows.
                continue;
            }

            String routingStatus = NativeQueryValues.asString(row[1]);
            Integer moduleId = row[2] instanceof Number num ? num.intValue() : null;
            String lastName = NativeQueryValues.asString(row[3]);
            String firstName = NativeQueryValues.asString(row[4]);
            String hin = NativeQueryValues.asString(row[5]);
            String sex = NativeQueryValues.asString(row[6]);

            boolean abnormal = asBoolean(row[10]);
            Date observationDate = asDate(row[11]);
            Date contentDateTime = asDate(row[12]);
            Date updateDateTime = asDate(row[13]);
            String docType = NativeQueryValues.asString(row[14]);
            String docDesc = NativeQueryValues.asString(row[15]);

            LabResultData item = new LabResultData(LabResultData.DOCUMENT);
            item.labType = LabResultData.DOCUMENT;
            item.segmentID = String.valueOf(documentNo);
            if (unscopedPatient && !"0".equals(normalizedProvider)) {
                item.acknowledgedStatus = routingStatus;
            } else {
                item.acknowledgedStatus = "U";
            }

            if (moduleId != null && moduleId > 0) {
                item.isMatchedToPatient = Boolean.TRUE;
                item.patientName = coalesce(lastName) + ", " + coalesce(firstName);
                item.healthNumber = coalesce(hin);
                item.sex = coalesce(sex);
                item.setLabPatientId(String.valueOf(moduleId));
            } else {
                item.isMatchedToPatient = Boolean.FALSE;
                item.patientName = "Not, Assigned";
                item.healthNumber = "";
                item.sex = "";
            }

            item.accessionNumber = "";
            item.requestingClient = "";
            item.priority = "----";
            item.reportStatus = "F";
            item.finalRes = true;
            item.cancelledReport = false;
            item.finalResultsCount = 0;
            item.abn = abnormal;
            item.resultStatus = abnormal ? "A" : "N";

            applyDocumentDates(item, observationDate, contentDateTime, updateDateTime, useReceivedCreated);
            item.discipline = blankToNull(docType);
            item.description = blankToNull(docDesc);
            item.lastUpdateDate = formatDateOnly(updateDateTime);

            items.add(item);
        }

        return new InboxDocumentResults(items, omittedRows);
    }

    private static void applyDocumentDates(
            LabResultData item,
            Date observationDate,
            Date contentDateTime,
            Date updateDateTime,
            boolean useReceivedCreated) {
        Date chosenDate = null;
        String formatted = null;
        if (useReceivedCreated) {
            if (contentDateTime != null) {
                chosenDate = contentDateTime;
                formatted = formatTimestamp(contentDateTime);
            } else if (updateDateTime != null) {
                chosenDate = updateDateTime;
                formatted = formatDateOnly(updateDateTime);
            }
        } else {
            if (observationDate != null) {
                chosenDate = observationDate;
                formatted = formatDateOnly(observationDate);
            } else if (updateDateTime != null) {
                chosenDate = updateDateTime;
                formatted = formatDateOnly(updateDateTime);
            } else if (contentDateTime != null) {
                chosenDate = contentDateTime;
                formatted = formatTimestamp(contentDateTime);
            }
        }

        if (formatted != null) {
            item.dateTime = formatted;
        }
        if (chosenDate != null) {
            item.setDateObj(chosenDate);
        }
    }

    private static boolean asBoolean(Object raw) {
        if (raw == null) {
            return false;
        }
        if (raw instanceof Boolean bool) {
            return bool.booleanValue();
        }
        if (raw instanceof Number number) {
            return number.intValue() != 0;
        }
        String text = raw.toString().trim();
        return "1".equals(text) || "true".equalsIgnoreCase(text);
    }

    private static Date asDate(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Date date) {
            return date;
        }
        if (raw instanceof java.time.LocalDate localDate) {
            return java.sql.Date.valueOf(localDate);
        }
        if (raw instanceof java.time.LocalDateTime localDateTime) {
            return Timestamp.valueOf(localDateTime);
        }
        if (raw instanceof Instant instant) {
            return Timestamp.from(instant);
        }
        return null;
    }

    private boolean isReceivedCreatedDateMode() {
        SystemPreferencesDao prefsDao = resolveSystemPreferencesDao();
        if (prefsDao == null) {
            return false;
        }
        SystemPreferences pref = prefsDao.findPreferenceByName(
                SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
        return pref != null && "receivedCreated".equals(pref.getValue());
    }

    private SystemPreferencesDao resolveSystemPreferencesDao() {
        if (systemPreferencesDao != null) {
            return systemPreferencesDao;
        }
        return SpringUtils.getBean(SystemPreferencesDao.class);
    }

    private static String formatDateOnly(Date date) {
        if (date == null) {
            return null;
        }
        if (date instanceof java.sql.Date sqlDate) {
            return DATE_ONLY_FORMATTER.format(sqlDate.toLocalDate());
        }
        return DATE_ONLY_FORMATTER.format(
                Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate());
    }

    private static String formatTimestamp(Date date) {
        if (date == null) {
            return null;
        }
        if (date instanceof java.sql.Date sqlDate) {
            return TIMESTAMP_FORMATTER.format(sqlDate.toLocalDate().atStartOfDay());
        }
        return TIMESTAMP_FORMATTER.format(
                Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDateTime());
    }

    private static Integer extractPositiveDocumentNo(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            long value = number.longValue();
            return (value > 0 && value <= Integer.MAX_VALUE) ? (int) value : null;
        }
        return parsePositiveInt(raw.toString());
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("\\d{1,10}")) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static String coalesce(String value) {
        return value == null ? "" : value;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : value;
    }
}
