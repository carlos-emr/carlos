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

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA implementation of {@link InboxResultsDao} registered as Spring bean
 * {@code inboxResultsDao}.
 *
 * @since 2026-12-18
 */
@Repository("inboxResultsDao")
@Transactional(readOnly = true)
public class JpaInboxResultsDao implements InboxResultsDao {

    private static final DateTimeFormatter DATE_ONLY_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private DocumentDao documentDao;
    private SystemPreferencesDao systemPreferencesDao;

    public JpaInboxResultsDao() {
    }

    public JpaInboxResultsDao(
            EntityManager entityManager,
            DocumentDao documentDao,
            SystemPreferencesDao systemPreferencesDao) {
        this.entityManager = entityManager;
        this.documentDao = documentDao;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    public void setEntityManager(EntityManager entityManager) {
        this.entityManager = entityManager;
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

    @Override
    @NativeSql({"providerLabRouting", "document", "ctl_document", "demographic"})
    @SuppressWarnings("unchecked")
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
        String normProvider = StringUtils.defaultString(providerNo);
        String normFirst = StringUtils.defaultString(firstName);
        String normLast = StringUtils.defaultString(lastName);
        String normHin = StringUtils.defaultString(healthNumber);
        String normStatus = StringUtils.defaultString(status);
        String normDemo = StringUtils.trimToNull(demographicNo);

        boolean searchProvider = !"-1".equals(normProvider);
        boolean patientSearch = !normFirst.isEmpty() || !normLast.isEmpty() || !normHin.isEmpty();
        boolean unmatchedMode = "0".equals(normDemo);

        Integer parsedDemoNo = null;
        if (normDemo != null && !unmatchedMode) {
            parsedDemoNo = parsePositiveInt(normDemo);
            if (parsedDemoNo == null) {
                return new InboxDocumentResults(List.of(), 0);
            }
        }

        try {
            boolean byReceivedDate = resolveByReceivedDatePreference();
            String dateColumn = byReceivedDate ? "contentdatetime" : "observationdate";

            StringBuilder sql = new StringBuilder();
            sql.append("SELECT plr.lab_no, MAX(plr.status), MAX(ctl.module_id), ")
                    .append("MAX(demo.last_name), MAX(demo.first_name), MAX(demo.hin), ")
                    .append("MAX(demo.sex), MAX(doc.docdesc), MAX(doc.").append(dateColumn).append(") AS sort_date ")
                    .append("FROM providerLabRouting plr ")
                    .append("LEFT JOIN document doc ON doc.document_no = plr.lab_no ")
                    .append("LEFT JOIN ctl_document ctl ON ctl.document_no = plr.lab_no ")
                    .append("AND ctl.module = 'demographic' ")
                    .append("LEFT JOIN demographic demo ON demo.demographic_no = ctl.module_id ")
                    .append("WHERE plr.lab_type = 'DOC' ")
                    .append("AND (doc.status IS NULL OR doc.status <> 'D') ");

            if (searchProvider) {
                sql.append("AND plr.provider_no = :providerNo ");
            }
            if (normStatus.isEmpty()) {
                sql.append("AND plr.status IS NOT NULL AND plr.status <> 'X' ");
            } else {
                sql.append("AND plr.status = :status ");
            }
            if (acknowledgedSince != null) {
                sql.append("AND plr.timestamp >= :acknowledgedSince ");
            }
            if (Boolean.TRUE.equals(abnormal)) {
                sql.append("AND doc.abnormal = TRUE ");
            } else if (Boolean.FALSE.equals(abnormal)) {
                sql.append("AND (doc.abnormal = FALSE OR doc.abnormal IS NULL) ");
            }
            if (start != null) {
                sql.append("AND doc.").append(dateColumn).append(" >= :startDate ");
            }
            if (end != null) {
                sql.append("AND doc.").append(dateColumn).append(" <= :endDate ");
            }

            if (unmatchedMode) {
                sql.append("AND ctl.module_id = -1 ");
            } else if (parsedDemoNo != null) {
                sql.append("AND ctl.module_id = :demographicNo AND demo.demographic_no = :demographicNo ");
            } else if (patientSearch) {
                sql.append("AND demo.demographic_no IS NOT NULL ")
                        .append("AND COALESCE(demo.first_name, '') LIKE :firstName ")
                        .append("AND COALESCE(demo.last_name, '') LIKE :lastName ")
                        .append("AND COALESCE(demo.hin, '') LIKE :hin ");
            }

            sql.append("GROUP BY plr.lab_no ORDER BY sort_date DESC, plr.lab_no DESC");

            Query query = entityManager.createNativeQuery(sql.toString());
            if (searchProvider) {
                query.setParameter("providerNo", normProvider);
            }
            if (!normStatus.isEmpty()) {
                query.setParameter("status", normStatus);
            }
            if (acknowledgedSince != null) {
                query.setParameter("acknowledgedSince", new Timestamp(acknowledgedSince.getTime()));
            }
            if (start != null) {
                query.setParameter("startDate", new Timestamp(start.getTime()));
            }
            if (end != null) {
                query.setParameter("endDate", new Timestamp(end.getTime()));
            }
            if (parsedDemoNo != null) {
                query.setParameter("demographicNo", parsedDemoNo);
            } else if (patientSearch && !unmatchedMode) {
                query.setParameter("firstName", "%" + normFirst + "%");
                query.setParameter("lastName", "%" + normLast + "%");
                query.setParameter("hin", "%" + normHin + "%");
            }
            if (paged) {
                int safePage = (page == null || page < 0) ? 0 : page;
                int safePageSize = (pageSize == null || pageSize <= 0) ? 20 : pageSize;
                query.setFirstResult(safePage * safePageSize);
                query.setMaxResults(safePageSize);
            }

            List<Object[]> rows = query.getResultList();
            return mapRows(rows, normDemo, normProvider, byReceivedDate);
        } catch (PersistenceException | DataAccessException e) {
            throw new IllegalStateException("Could not read inbox documents", e);
        }
    }

    private InboxDocumentResults mapRows(
            List<Object[]> rows,
            String normalizedDemographicNo,
            String normalizedProviderNo,
            boolean byReceivedDate) {
        DocumentDao resolvedDocDao = resolveDocumentDao();
        List<LabResultData> items = new ArrayList<>(rows.size());
        int omittedRows = 0;

        for (Object[] row : rows) {
            Integer docNo = parsePositiveInt(row[0] == null ? null : row[0].toString());
            if (docNo == null) {
                omittedRows++;
                continue;
            }
            Document document = resolvedDocDao.find(docNo.intValue());
            if (document == null) {
                omittedRows++;
                continue;
            }
            if (document.getStatus() == 'D') {
                continue;
            }

            String routingStatus = asString(row[1]);
            String moduleId = asString(row[2]);
            String demoLastName = asString(row[3]);
            String demoFirstName = asString(row[4]);
            String demoHin = asString(row[5]);
            String demoSex = asString(row[6]);
            String descColumn = asString(row[7]);

            LabResultData lbData = new LabResultData(LabResultData.DOCUMENT);
            lbData.labType = LabResultData.DOCUMENT;
            lbData.segmentID = String.valueOf(docNo);

            if (normalizedDemographicNo == null && !"0".equals(normalizedProviderNo)) {
                lbData.acknowledgedStatus = routingStatus;
            } else {
                lbData.acknowledgedStatus = "U";
            }

            boolean matched = demoLastName != null;
            lbData.isMatchedToPatient = matched;
            if (matched) {
                lbData.patientName = demoLastName + ", " + StringUtils.defaultString(demoFirstName);
                lbData.healthNumber = StringUtils.defaultString(demoHin);
                lbData.sex = StringUtils.defaultString(demoSex);
                if (moduleId != null) {
                    lbData.setLabPatientId(moduleId);
                }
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
            lbData.resultStatus = document.isAbnormal() ? "A" : "N";
            lbData.abn = document.isAbnormal();

            populateDocumentDates(lbData, document, byReceivedDate);

            lbData.discipline = StringUtils.defaultIfBlank(document.getDoctype(), null);
            lbData.setDescription(StringUtils.defaultIfBlank(descColumn, null));
            lbData.setLastUpdateDate(formatDateOnly(document.getUpdatedatetime()));

            items.add(lbData);
        }

        return new InboxDocumentResults(items, omittedRows);
    }

    private static void populateDocumentDates(LabResultData lbData, Document document, boolean byReceivedDate) {
        Date selectedDate = byReceivedDate ? document.getContentdatetime() : document.getObservationdate();
        if (selectedDate != null) {
            lbData.dateTime = byReceivedDate ? formatDateTime(selectedDate) : formatDateOnly(selectedDate);
            lbData.setDateObj(selectedDate);
            return;
        }
        Date updated = document.getUpdatedatetime();
        if (updated != null) {
            lbData.dateTime = formatDateOnly(updated);
            lbData.setDateObj(updated);
            return;
        }
        Date content = document.getContentdatetime();
        if (content != null) {
            lbData.dateTime = formatDateTime(content);
            lbData.setDateObj(content);
        }
    }

    private boolean resolveByReceivedDatePreference() {
        SystemPreferencesDao prefDao = resolveSystemPreferencesDao();
        if (prefDao == null) {
            return false;
        }
        SystemPreferences pref = prefDao.findPreferenceByName(
                SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
        return pref != null && "receivedCreated".equals(pref.getValue());
    }

    private DocumentDao resolveDocumentDao() {
        if (documentDao != null) {
            return documentDao;
        }
        return SpringUtils.getBean(DocumentDao.class);
    }

    private SystemPreferencesDao resolveSystemPreferencesDao() {
        if (systemPreferencesDao != null) {
            return systemPreferencesDao;
        }
        return SpringUtils.getBean(SystemPreferencesDao.class);
    }

    static String formatDateOnly(Date date) {
        if (date == null) {
            return null;
        }
        LocalDate localDate = (date instanceof java.sql.Date sqlDate)
                ? sqlDate.toLocalDate()
                : Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
        return DATE_ONLY_FORMATTER.format(localDate);
    }

    static String formatDateTime(Date date) {
        if (date == null) {
            return null;
        }
        LocalDateTime localDateTime = (date instanceof java.sql.Date sqlDate)
                ? sqlDate.toLocalDate().atStartOfDay()
                : Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDateTime();
        return DATE_TIME_FORMATTER.format(localDateTime);
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || !trimmed.matches("[1-9][0-9]{0,9}")) {
            return null;
        }
        try {
            int value = Integer.parseInt(trimmed);
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }
}
