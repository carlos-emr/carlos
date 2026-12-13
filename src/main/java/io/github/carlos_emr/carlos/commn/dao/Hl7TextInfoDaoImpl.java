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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See thes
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
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.commn.dao;

import java.io.UnsupportedEncodingException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.List;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.persistence.Query;

import java.util.Base64;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.stereotype.Repository;
import io.github.carlos_emr.CarlosProperties;


@Repository
public class Hl7TextInfoDaoImpl extends AbstractDaoImpl<Hl7TextInfo> implements Hl7TextInfoDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.LABORATORY_INFORMATION);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_INFORMATION);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_INFORMATION, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_INFORMATION, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_INFORMATION, patient, rowId, column, offset, length);
    }


    public Hl7TextInfoDaoImpl() {
        super(Hl7TextInfo.class);
    }

    @Override
    public List<LabStatus> findRecentLabStatuses(int limit) {
        if (limit <= 0) return Collections.emptyList();
        List<?> rows = entityManager.createQuery(
                "SELECT x.labNumber, x.resultStatus FROM Hl7TextInfo x ORDER BY x.labNumber DESC, x.id DESC")
                .setMaxResults(limit).getResultList();
        return rows.stream().map(value -> {
            Object[] row = (Object[]) value;
            return new LabStatus(((Number) row[0]).intValue(), row[1] == null ? "" : row[1].toString().trim());
        }).toList();
    }

    @Override
    public void updateResultStatusLowPriority(int labNumber, String status) {
        entityManager.createNativeQuery("UPDATE LOW_PRIORITY hl7TextInfo SET result_status=?1 WHERE lab_no=?2")
                .setParameter(1, status).setParameter(2, labNumber).executeUpdate();
    }

    @SuppressWarnings("unchecked")
    @Deprecated
    @Override
    public List<Hl7TextInfo> findAll() {
        Query query = createQuery("x", null);
        return query.getResultList();
    }

    /**
     * LabId is also refereed to as Lab_no, and segmentId.
     */
    @Override
    public Hl7TextInfo findLabId(int labId) {

        String sqlCommand = "select x from Hl7TextInfo x where x.labNumber=?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, labId);

        return (getSingleResultOrNull(query));
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Hl7TextInfo> findByHealthCardNo(String hin) {
        String sql = "select hl7 from Hl7TextInfo hl7 where hl7.healthNumber = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, hin);
        List<Hl7TextInfo> list = query.getResultList();
        return list;
    }

    @Override
    public List<Hl7TextInfo> searchByAccessionNumber(String acc) {

        String sqlCommand = "select x from Hl7TextInfo x where x.accessionNumber = ?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, acc);

        @SuppressWarnings("unchecked")
        List<Hl7TextInfo> results = query.getResultList();

        return results;
    }

    @Override
    public List<Hl7TextInfo> searchByAccessionNumber(String acc1, String acc2) {

        String sqlCommand = "select x from Hl7TextInfo x where x.accessionNumber = ?1 OR x.accessionNumber = ?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, acc1);
        query.setParameter(2, acc2);

        @SuppressWarnings("unchecked")
        List<Hl7TextInfo> results = query.getResultList();

        return results;
    }

    @Override
    public List<Hl7TextInfo> searchByAccessionNumberOrderByObrDate(String accessionNumber) {
        String queryString = "SELECT h from Hl7TextInfo h where h.accessionNumber = ?1 ORDER BY h.obrDate DESC";
        Query query = entityManager.createQuery(queryString);
        query.setParameter(1, accessionNumber);
        return query.getResultList();
    }

    @Override
    public List<Hl7TextInfo> findLabelHistory(String accession, String feed, String facility, String healthNumber) {
        if (accession == null || accession.isBlank()) return List.of();
        boolean ontario = "ExcellerisON".equals(feed);
        String health = LabRoutingLookupDao.hl7HealthNumber(healthNumber);
        if (ontario && (facility == null || facility.isBlank() || health == null || health.isBlank())) return List.of();
        List<Hl7TextInfo> history = entityManager.createQuery("""
                select h from Hl7TextInfo h left join Hl7TextMessage m on m.id = h.labNumber
                where h.accessionNumber = :accession and
                  ((:ontario = false and coalesce(m.type, '') <> 'ExcellerisON') or
                   (:ontario = true and m.type = 'ExcellerisON' and h.sendingFacility = :facility))
                order by h.obrDate desc
                """, Hl7TextInfo.class).setParameter("accession", accession).setParameter("ontario", ontario)
                .setParameter("facility", facility).getResultList();
        return ontario ? history.stream().filter(h -> facility.equals(h.getSendingFacility())
                && health.equals(LabRoutingLookupDao.hl7HealthNumber(h.getHealthNumber()))).toList() : history;
    }

    // Calgary labs are associated by Accession number usually. Glucose labs are not, but can be
    // found by filler number
    @Override
    public Hl7TextInfo findLatestVersionByAccessionNumberOrFillerNumber(
            String acc, String fillerNumber) {

            String sqlCommand = "select x from Hl7TextInfo x where x.accessionNumber = ?1 " +
                "OR x.fillerOrderNum = ?2 order by lab_no DESC";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, acc);
        query.setParameter(2, fillerNumber);

        return (getSingleResultOrNull(query));
    }

    @Override
    public List<Hl7TextMessageInfo> getMatchingLabs(String hl7msg) {
        String sql = "SELECT a.lab_no as id, m2.message, a.lab_no AS lab_no_A, b.lab_no AS lab_no_B, a.obr_date as labDate_A, b.obr_date as labDate_B FROM hl7TextInfo a, hl7TextInfo b, hl7TextMessage m2 WHERE m2.lab_id = a.lab_no AND COALESCE(m2.type,'') <> 'ExcellerisON' AND a.accessionNum !='' AND a.accessionNum=b.accessionNum AND b.lab_no IN ( SELECT lab_id FROM hl7TextMessage WHERE message=?1 ) ORDER BY a.obr_date, a.lab_no";
        Query query = entityManager.createNativeQuery(sql, Hl7TextMessageInfo.class);
        try {
            query.setParameter(1, (new String(Base64.getEncoder().encode(hl7msg.getBytes(MiscUtils.DEFAULT_UTF8_ENCODING)), MiscUtils.DEFAULT_UTF8_ENCODING)));
        } catch (UnsupportedEncodingException e) {

            MiscUtils.getLogger().error("Error setting query parameter hl7msg ", e);
        }

        @SuppressWarnings("unchecked")
        List<Hl7TextMessageInfo> labs = query.getResultList();
        return labs;

    }

    @Override
    public List<Hl7TextMessageInfo2> getMatchingLabsByAccessionNo(String accession) {
        if (accession != null) {
            String sql = "SELECT a.lab_no as id,  m2.message,  a.lab_no AS lab_no_A,  a.obr_date as labDate_A  FROM hl7TextInfo a, hl7TextMessage m2  WHERE m2.lab_id = a.lab_no AND COALESCE(m2.type,'') <> 'ExcellerisON' AND a.accessionNum = ?1 ORDER BY a.obr_date, a.lab_no";
            Query query = entityManager.createNativeQuery(sql, Hl7TextMessageInfo2.class);

            query.setParameter(1, accession);

            @SuppressWarnings("unchecked")
            List<Hl7TextMessageInfo2> labs = query.getResultList();
            return labs;
        }
        return null;
    }

    @Override
    public List<GdmlDelivery> findGdmlHistory(String accession, String facility, String healthNumber, Integer selectedLab) {
        String health = LabRoutingLookupDao.hl7HealthNumber(healthNumber);
        if (accession == null || accession.isBlank() || facility == null || facility.isBlank()
                || selectedLab == null && (health == null || health.isBlank())) return List.of();
        var query = entityManager.createQuery("""
                select h, m.base64EncodedeMessage, p.demographicNo from Hl7TextInfo h join Hl7TextMessage m on m.id = h.labNumber
                left join PatientLabRouting p on p.labNo = h.labNumber and p.labType = 'HL7'
                where m.type = 'GDML' and h.accessionNumber = :accession and h.sendingFacility = :facility
                """ + (selectedLab == null ? "" : " and h.labNumber <= :selected") + " order by h.labNumber", Object[].class)
                .setParameter("accession", accession).setParameter("facility", facility);
        if (selectedLab != null) query.setParameter("selected", selectedLab);
        var parts = new LinkedHashMap<Integer, GdmlDelivery>();
        var charts = new HashMap<Integer, Set<Integer>>();
        for (Object[] row : query.getResultList()) {
            Hl7TextInfo info = (Hl7TextInfo) row[0];
            String otherHealth = LabRoutingLookupDao.hl7HealthNumber(info.getHealthNumber());
            boolean compatibleHealth = selectedLab == null ? health.equals(otherHealth)
                    : org.apache.commons.lang3.StringUtils.isBlank(health) || org.apache.commons.lang3.StringUtils.isBlank(otherHealth)
                    || health.equals(otherHealth);
            if (accession.equals(info.getAccessionNumber()) && facility.equals(info.getSendingFacility())
                    && compatibleHealth) {
                int lab = info.getLabNumber();
                parts.put(lab, new GdmlDelivery((String) row[1], info.getObrDate()));
                charts.computeIfAbsent(lab, ignored -> new HashSet<>()).add((Integer) row[2]);
            }
        }
        // Stored rows must belong unambiguously to the selected chart. Before routing, conflicting
        // charts for this same source identity cannot supply any history to the incoming message.
        var owners = selectedLab == null ? charts.values().stream().flatMap(Set::stream)
                .filter(id -> id != null && id > 0).collect(Collectors.toSet())
                : charts.getOrDefault(selectedLab, Set.of());
        if (owners.size() != 1) return List.of();
        Integer owner = owners.iterator().next();
        if (owner == null || owner <= 0) return List.of();
        return parts.entrySet().stream().filter(part -> owners.equals(charts.get(part.getKey())))
                .map(Map.Entry::getValue).toList();
    }

    @Override
    public List<Hl7TextInfo> getAllLabsByLabNumberResultStatus() {
        String sql = "SELECT x FROM Hl7TextInfo x";
        Query query = entityManager.createQuery(sql);

        @SuppressWarnings("unchecked")
        List<Hl7TextInfo> labs = query.getResultList();

        return labs;
    }

    @Override
    public void updateResultStatusByLabId(String resultStatus, int labNumber) {
        Query query = entityManager.createQuery("update " + modelClass.getName() + " x set x.resultStatus = ?1 where x.labNumber = ?2");
        query.setParameter(1, resultStatus);
        query.setParameter(2, labNumber);
        query.executeUpdate();
    }

    @Override
    public void createUpdateLabelByLabNumber(String label, int lab_no) {
        String sql = "update Hl7TextInfo x set x.label=?1 where x.labNumber=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, label);
        query.setParameter(2, lab_no);
        query.executeUpdate();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Hl7TextInfo> findByLabId(Integer labNo) {
        Query query = createQuery("h", "h.labNumber = ?1 ORDER BY h.obrDate DESC");
        query.setParameter(1, labNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findByLabIdViaMagic(Integer labNo) {
        String sql = """
                select a, b from Hl7TextInfo b left join Hl7TextMessage mb on mb.id = b.labNumber
                join Hl7TextInfo a on a.accessionNumber = b.accessionNumber
                left join Hl7TextMessage ma on ma.id = a.labNumber
                where b.labNumber = ?1 and a.accessionNumber <> '' and
                      (a.labNumber = b.labNumber or
                       (coalesce(ma.type, '') not in ('ExcellerisON', 'GDML') and coalesce(mb.type, '') not in ('ExcellerisON', 'GDML')) or
                       (ma.type = mb.type and ma.type in ('ExcellerisON', 'GDML') and
                        a.sendingFacility <> '' and a.sendingFacility = b.sendingFacility))
                order by a.finalResultCount, a.obrDate, a.labNumber
                """;
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, labNo);
        return q.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findByDemographicId(Integer demographicNo) {
        String sql =
                "SELECT hl7, p FROM Hl7TextInfo hl7, PatientLabRouting p " +
                        "WHERE p.labNo = hl7.labNumber " +
                        "AND p.labType = 'HL7' " +
                        "AND p.demographicNo = ?1 " +
                        "GROUP BY hl7.labNumber ";
        if (CarlosProperties.getInstance().isPropertyActive("abnormal_labs_first")) {
            sql += "ORDER BY hl7.resultStatus DESC, hl7.obrDate DESC";
        } else {
            sql += "ORDER BY hl7.labNumber DESC";
        }
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, demographicNo);
        return q.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Hl7TextInfo> findByLabIdList(List<Integer> labIds) {

        StringBuilder stringBuilder = new StringBuilder();
        for (Integer labId : labIds) {
            stringBuilder.append("'" + labId + "'");
        }

        String sql = "SELECT x FROM " + modelClass.getName() + " x WHERE x.labNumber IN (" + stringBuilder.toString() + ") ORDER BY x.labNumber DESC";
        Query query = entityManager.createQuery(sql);
        List<Hl7TextInfo> resultList = query.getResultList();
        if (resultList == null) {
            resultList = Collections.emptyList();
        }
        return resultList;
    }

    @Override
    public List<Object[]> findLabsViaMagic(String status, String providerNo, String patientFirstName, String patientLastName, String patientHealthNumber) {
        String sql = "SELECT info, p FROM Hl7TextInfo info, ProviderLabRoutingModel p WHERE info.labNumber = p.labNo AND p.status like ?1 AND p.providerNo like ?2 AND p.labType = 'HL7' AND info.firstName like ?3 AND info.lastName like ?4";
        if (patientHealthNumber != null) {
            sql = sql + " AND info.healthNumber like ?5 ";
        }
        if (CarlosProperties.getInstance().isPropertyActive("abnormal_labs_first")) {
            sql += "ORDER BY hl7.resultStatus DESC, hl7.obrDate DESC";
        } else {
            sql += "ORDER BY info.labNumber DESC";
        }

        Query q = entityManager.createQuery(sql);
        q.setParameter(1, "%" + status + "%");
        q.setParameter(2, providerNo.equals("") ? "%" : providerNo);
        q.setParameter(3, patientFirstName + "%");
        q.setParameter(4, patientLastName + "%");
        if (patientHealthNumber != null) {
            q.setParameter(5, "%" + patientHealthNumber + "%");
        }
        return null;
    }

    @Override
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch) {
        return findLabAndDocsViaMagic(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, searchProvider, patientSearch, null, null);
    }

    @Override
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch, Date startDate, Date endDate) {
        return findLabAndDocsViaMagic(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, searchProvider, patientSearch, startDate, endDate, null);
    }

    // S3776: this query body is unchanged from release/2026.08 b4c0dfc94e6, apart from the
    // Normal/Abnormal predicate, which every shape now takes from abnormalFilterSql (#6926; the
    // fragments it replaced built the same conditions inline).
    // #5483 changes only encoding elsewhere in this file; restructuring this
    // permission-sensitive SQL builder needs its own behavior-preservation review.
    @SuppressWarnings({"unchecked", "java:S3776"})
    @NativeSql({"hl7TextInfo", "providerLabRouting", "ctl_document", "demographic"})
    @Override
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch, Date startDate, Date endDate, Date acknowledgedSince) {
        String sql;

        SystemPreferencesDao systemPreferencesDao = SpringUtils.getBean(SystemPreferencesDao.class);
        String dateSearchType = "serviceObservation";

        SystemPreferences systemPreferences = systemPreferencesDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
        if (systemPreferences != null) {
            if (systemPreferences.getValue() != null && !systemPreferences.getValue().isEmpty()) {
                dateSearchType = systemPreferences.getValue();
            }
        }

        String dateSql = "";

        //Checks if the startDate is null, if it isn't then creates the dateSQL for the startDate
        if (startDate != null) {
            if (dateSearchType.equals("receivedCreated")) {
                dateSql += " AND message.created >= :startDate";
            } else {
                dateSql += " AND info.obr_date >= :startDate";
            }
        }

        //Checks if the endDate is null, if it isn't then creates the dateSQL for the endDate
        if (endDate != null) {
            if (dateSearchType.equals("receivedCreated")) {
                dateSql += " AND message.created < :endDate";
            } else {
                dateSql += " AND info.obr_date < :endDate";
            }
        }

        // Acknowledging stamps the routing row, so the acknowledgement bound sits on the routing
        // row (alias plr in every subquery that reads one), never on the lab's own dates: a lab
        // acknowledged today stays listed however old its result is.
        String acknowledgedSinceSql = acknowledgedSince == null ? "" : " AND plr.timestamp >= :acknowledgedSince ";
        String routingStatusSql = ("".equals(status) ? " IS NOT NULL " : " = :status ") + acknowledgedSinceSql;
        String andRoutingStatusSql = " AND plr.status " + routingStatusSql;
        // A lab has one routing row per provider it is routed to (a forwarding rule adds one), and
        // only the provider filter narrows that to one row per lab. So every shape groups by lab:
        // otherwise an Any provider search lists the lab once per routing row (#5016). With Any
        // provider and All statuses, the routing status shown is then one of the lab's rows.
        String oneRowPerLabSql = " GROUP BY info.lab_no ";
        // The Normal/Abnormal choice, one fragment for every shape. The two shapes that list one
        // patient's labs once applied none, so a provider filtering a patient's inbox to Abnormal
        // saw every lab (#6926).
        String abnormalSql = abnormalFilterSql(isAbnormal);

        if (mixLabsAndDocs) {
            if ("0".equals(demographicNo)) {
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status, "
                        + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + ", info.priority, info.requesting_client, info.discipline, info.last_name, " +
                        " info.first_name, info.report_status,  info.accessionNum, info.final_result_count, plr.status "
                        + " FROM patientLabRouting plr2"
                        + " RIGHT JOIN providerLabRouting plr ON plr.lab_no = plr2.lab_no AND plr2.lab_type = 'HL7'"
                        + " RIGHT JOIN hl7TextInfo info ON plr.lab_no = info.lab_no "
                        + (dateSearchType.equals("receivedCreated") ? " RIGHT JOIN hl7TextMessage message ON plr.lab_no = message.lab_id" : "")
                        + " WHERE plr.lab_type = 'HL7'"
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + " AND plr.status" + routingStatusSql
                        + abnormalSql
                        + dateSql
                        + " AND (plr2.demographic_no IS NULL OR plr2.demographic_no = '0')"
                        + oneRowPerLabSql
                        + " ORDER BY plr.id DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            } else if (demographicNo != null && !"".equals(demographicNo)) {
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status,"
                        + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date") + ", info.priority, info.requesting_client, info.discipline, info.last_name, "
                        + " info.first_name, info.report_status,  info.accessionNum, info.final_result_count, X.status "
                        + " FROM hl7TextInfo info, " + (dateSearchType.equals("receivedCreated") ? " hl7TextMessage message, " : "")
                        + " (SELECT * FROM "
                        + " (SELECT DISTINCT plr.id, plr.lab_type, plr.lab_no, plr.status FROM providerLabRouting plr, ctl_document cd "
                        + " WHERE 	"
                        + " (cd.module_id = :demographicNo "
                        + "	AND cd.document_no = plr.lab_no"
                        + "	AND plr.lab_type = 'DOC'  	"
                        + " AND plr.status" + routingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo )" : " )")
                        + " ORDER BY id DESC) AS Y"
                        + " UNION"
                        + " SELECT * FROM"
                        + " (SELECT DISTINCT plr.id, plr.lab_type, plr.lab_no, plr.status  FROM providerLabRouting plr, patientLabRouting plr2"
                        + " WHERE"
                        + "	plr.lab_type = 'HL7' AND plr2.lab_type = 'HL7'"
                        + andRoutingStatusSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 	AND plr.lab_no = plr2.lab_no AND plr2.demographic_no = :demographicNo "
                        + " ORDER BY id DESC) AS Z"
                        + " ORDER BY id DESC"
                        + " ) AS X "
                        + " WHERE X.lab_type = 'HL7' and X.lab_no = info.lab_no " + (dateSearchType.equals("receivedCreated") ? " AND message.lab_id = info.lab_no " : "")
                        + dateSql
                        + abnormalSql
                        + oneRowPerLabSql
                        + " ORDER BY " + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + " DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            } else if (patientSearch) { // N
                // Patient-search columns are COALESCEd: a NULL HIN or name (uninsured, newborn,
                // out-of-province or imported patients) never satisfies LIKE, so a blank search
                // field ("%%") would otherwise drop those patients from every Inbox search.
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status," + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date")
                        + ", info.priority, info.requesting_client, info.discipline, info.last_name, info.first_name, info.report_status, info.accessionNum, info.final_result_count, Z.status "
                        + " FROM hl7TextInfo info, " + (dateSearchType.equals("receivedCreated") ? " hl7TextMessage message, " : "")
                        + " 	(SELECT * FROM "
                        + "			(SELECT DISTINCT plr.id, plr.lab_type, plr.lab_no, plr.status, d.demographic_no "
                        + "				FROM providerLabRouting plr, ctl_document cd, demographic d "
                        + "				WHERE "
                        + " COALESCE(d.first_name, '') like :patientFirstName AND COALESCE(d.last_name, '') like :patientLastName AND COALESCE(d.hin, '') like :patientHealthNumber "
                        + "					AND cd.module_id = d.demographic_no 	AND cd.document_no = plr.lab_no	AND plr.lab_type = 'DOC' "
                        + andRoutingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 		) AS X "
                        + " 		UNION "
                        + "			(SELECT DISTINCT plr.id, plr.lab_type, plr.lab_no, plr.status, d.demographic_no "
                        + "				FROM providerLabRouting plr, patientLabRouting plr2, demographic d" + (isAbnormal != null ? ", hl7TextInfo info " : " ")
                        + "				WHERE COALESCE(d.first_name, '') like :patientFirstName AND COALESCE(d.last_name, '') like :patientLastName AND COALESCE(d.hin, '') like :patientHealthNumber "
                        + "					AND	plr.lab_type = 'HL7' AND plr2.lab_type = 'HL7' "
                        + (isAbnormal != null ? " AND plr.lab_no = info.lab_no" + abnormalSql : " ")
                        + andRoutingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 				AND plr.lab_no = plr2.lab_no AND plr2.demographic_no = d.demographic_no "
                        + " 		) "
                        + " 		UNION "
                        + " 		(SELECT DISTINCT plr.id, plr.lab_type, plr.lab_no, plr.status, NULL AS demographic_no "
                        + " 			FROM providerLabRouting plr, hl7TextInfo info "
                        + " WHERE COALESCE(info.first_name, '') like :patientFirstName AND COALESCE(info.last_name, '') like :patientLastName AND COALESCE(info.health_no, '') like :patientHealthNumber "
                        + " 				AND plr.lab_type = 'HL7' AND plr.lab_no = info.lab_no "
                        + abnormalSql
                        + andRoutingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 				AND plr.lab_no NOT IN (SELECT DISTINCT lab_no FROM patientLabRouting WHERE lab_type = 'HL7' AND demographic_no != 0) "
                        + " 		) "
                        + " 		ORDER BY id DESC "
                        + " 	) AS Z "
                        + " WHERE Z.lab_type = 'HL7' and Z.lab_no = info.lab_no " + (dateSearchType.equals("receivedCreated") ? " and message.lab_id = info.lab_no " : "")
                        + dateSql
                        + oneRowPerLabSql
                        + " ORDER BY " + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + " DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            } else { // N
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status," + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date") + ", info.priority, " +
                        "info.requesting_client, info.discipline, info.last_name, info.first_name, info.report_status,  info.accessionNum, info.final_result_count, plr.status "
                        + " FROM hl7TextInfo info "
                        + " LEFT JOIN providerLabRouting plr ON plr.lab_no = info.lab_no "
                        + (dateSearchType.equals("receivedCreated") ? " LEFT JOIN hl7TextMessage message ON message.lab_id = info.lab_no" : "")
                        + (!status.equals("") ? " WHERE plr.status = :status AND plr.lab_type = 'HL7' " : " WHERE plr.lab_type = 'HL7'")
                        + acknowledgedSinceSql
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "") + " AND plr.lab_no = info.lab_no "
                        + abnormalSql
                        + dateSql
                        + oneRowPerLabSql
                        + " ORDER BY plr.id DESC, " + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + " DESC"
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            }
        } else {
            if ("0".equals(demographicNo)) { // Unmatched labs
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status," + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date") + ", info.priority, " +
                        "info.requesting_client, info.discipline, info.last_name, info.first_name, info.report_status,  info.accessionNum, info.final_result_count, plr.status "
                        + " FROM patientLabRouting plr2"
                        + " RIGHT JOIN providerLabRouting plr ON plr.lab_no = plr2.lab_no AND plr2.lab_type = 'HL7'"
                        + " RIGHT JOIN hl7TextInfo info ON plr.lab_no = info.lab_no"
                        + (dateSearchType.equals("receivedCreated") ? " RIGHT JOIN hl7TextMessage message ON plr.lab_no = message.lab_id" : "")
                        + " WHERE plr.lab_type = 'HL7'"
                        + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + andRoutingStatusSql
                        + abnormalSql
                        + dateSql
                        + " AND (plr2.demographic_no IS NULL OR plr2.demographic_no = '0')"
                        + oneRowPerLabSql
                        + " ORDER BY plr.id DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            } else if (demographicNo != null && !"".equals(demographicNo)) {
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status," + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date") + ", info.priority, " +
                        "info.requesting_client, info.discipline, info.last_name, info.first_name, info.report_status,  info.accessionNum, info.final_result_count, X.status "
                        + " FROM hl7TextInfo info, " + (dateSearchType.equals("receivedCreated") ? " hl7TextMessage message, " : "")
                        + " (SELECT DISTINCT plr.id,plr.lab_no, plr.lab_type,  plr.status, d.demographic_no "
                        + " FROM providerLabRouting plr, patientLabRouting plr2, demographic d "
                        + " WHERE 	(d.demographic_no = :demographicNo "
                        + " 		AND plr.lab_no = plr2.lab_no AND plr2.demographic_no = d.demographic_no "
                        + " 		AND plr.lab_type = 'HL7' AND plr2.lab_type = 'HL7' "
                        + andRoutingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + " 		) "
                        + " ORDER BY plr.id DESC "
                        + " ) AS X "
                        + " WHERE X.lab_type = 'HL7' and X.lab_no = info.lab_no " + (dateSearchType.equals("receivedCreated") ? " AND message.lab_id = info.lab_no " : "")
                        + dateSql
                        + abnormalSql
                        + oneRowPerLabSql
                        + " ORDER BY " + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + " DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            } else if (patientSearch) { // A
                // Patient-search columns are COALESCEd: a NULL HIN or name (uninsured, newborn,
                // out-of-province or imported patients) never satisfies LIKE, so a blank search
                // field ("%%") would otherwise drop those patients from every Inbox search.
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status," + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date") + ", info.priority, " +
                        "info.requesting_client, info.discipline, info.last_name, info.first_name, info.report_status, info.accessionNum, info.final_result_count, Z.status "
                        + " FROM hl7TextInfo info, " + (dateSearchType.equals("receivedCreated") ? " hl7TextMessage message, " : "")
                        + " 	(SELECT * FROM "
                        + " 		(SELECT DISTINCT plr.id, plr.lab_type, plr.status, plr.lab_no, d.demographic_no "
                        + " 			FROM providerLabRouting plr, patientLabRouting plr2, demographic d "
                        + " WHERE COALESCE(d.first_name, '') like :patientFirstName AND COALESCE(d.last_name, '') like :patientLastName AND COALESCE(d.hin, '') like :patientHealthNumber "
                        + " 				AND plr.lab_no = plr2.lab_no AND plr2.demographic_no = d.demographic_no "
                        + " 				AND plr.lab_type = 'HL7' AND plr2.lab_type = 'HL7' "
                        + andRoutingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + " 		) AS X "
                        + " 		UNION "
                        + " 		(SELECT DISTINCT plr.id, plr.lab_type, plr.status, plr.lab_no, NULL AS demographic_no "
                        + " 			FROM providerLabRouting plr, hl7TextInfo info "
                        + " WHERE COALESCE(info.first_name, '') like :patientFirstName AND COALESCE(info.last_name, '') like :patientLastName AND COALESCE(info.health_no, '') like :patientHealthNumber "
                        + " 				AND plr.lab_type = 'HL7' AND plr.lab_no = info.lab_no "
                        + andRoutingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : " ")
                        + " 				AND plr.lab_no NOT IN (SELECT DISTINCT lab_no FROM patientLabRouting WHERE lab_type = 'HL7' AND demographic_no != 0) "
                        + " 		) "
                        + " 		ORDER BY id DESC "
                        + " 	) AS Z "
                        + " WHERE Z.lab_type = 'HL7' and Z.lab_no = info.lab_no " + (dateSearchType.equals("receivedCreated") ? " AND message.lab_id = info.lab_no " : "")
                        + dateSql
                        + abnormalSql
                        + oneRowPerLabSql
                        + " ORDER BY " + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + " DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            } else { // A
                sql = " SELECT info.label, info.lab_no, info.sex, info.health_no, info.result_status," + (dateSearchType.equals("receivedCreated") ? " message.created" : "info.obr_date") + ", info.priority, " +
                        "info.requesting_client, info.discipline, info.last_name, info.first_name, info.report_status,  info.accessionNum, info.final_result_count, plr.status "
                        + " FROM providerLabRouting plr, hl7TextInfo info " + (dateSearchType.equals("receivedCreated") ? ", hl7TextMessage message " : "")
                        + " WHERE plr.status " + routingStatusSql + (searchProvider ? " AND plr.provider_no = :providerNo " : "")
                        + "   AND lab_type = 'HL7' and info.lab_no = plr.lab_no " + (dateSearchType.equals("receivedCreated") ? " AND message.lab_id = info.lab_no " : "")
                        + dateSql
                        + abnormalSql
                        + oneRowPerLabSql
                        + " ORDER BY " + (dateSearchType.equals("receivedCreated") ? "message.created" : "info.obr_date") + " DESC "
                        + (isPaged ? "	LIMIT " + (page * pageSize) + "," + pageSize : "");
            }
        }

        Query query = entityManager.createNativeQuery(sql);

        // Inbox bounds are calendar dates. Date-only ISO bounds also match legacy date-only
        // obr_date values; an exclusive next-day bound includes every time on the end day.
        // Calendar arithmetic avoids assuming every local day lasts 24 hours.
        // Setting parameters for the query based on the presence of placeholders in the SQL string
        if (startDate != null && sql.contains(":startDate")) query.setParameter("startDate", inboxCalendarDate(startDate).toString());
        if (endDate != null && sql.contains(":endDate")) query.setParameter("endDate", inboxCalendarDate(endDate).plusDays(1).toString());
        if (providerNo != null && sql.contains(":providerNo")) query.setParameter("providerNo", providerNo);
        if (status != null && sql.contains(":status")) query.setParameter("status", status);
        // A timestamp, not a string: the routing column is a TIMESTAMP and the bound is an instant.
        if (acknowledgedSince != null && sql.contains(":acknowledgedSince")) query.setParameter("acknowledgedSince", new java.sql.Timestamp(acknowledgedSince.getTime()));
        if (demographicNo != null && sql.contains(":demographicNo")) query.setParameter("demographicNo", demographicNo);
        if (patientFirstName != null && sql.contains(":patientFirstName")) query.setParameter("patientFirstName", "%" + patientFirstName + "%");
        if (patientLastName != null && sql.contains(":patientLastName")) query.setParameter("patientLastName", "%" + patientLastName + "%");
        if (patientHealthNumber != null && sql.contains(":patientHealthNumber")) query.setParameter("patientHealthNumber", "%" + patientHealthNumber + "%");

        return query.getResultList();
    }

    /**
     * The Normal/Abnormal filter of every inbox query shape.
     *
     * @param isAbnormal {@code true} for abnormal labs only, {@code false} for normal ones only (a
     *                   lab with no result status counts as normal), {@code null} for both
     * @return a fixed SQL fragment, empty when both are wanted
     */
    private static String abnormalFilterSql(Boolean isAbnormal) {
        if (isAbnormal == null) {
            return "";
        }
        return isAbnormal ? " AND info.result_status = 'A' "
                : " AND (info.result_status IS NULL OR info.result_status != 'A') ";
    }

    @Override
    public List<Object> findDisciplines(Integer labid) {
        String sql = "SELECT DISTINCT i.discipline FROM " + modelClass.getName() + " i WHERE i.discipline <> '' AND i.labNumber = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, labid);
        return query.getResultList();

    }

    @Override
    public List<Hl7TextInfo> findByFillerOrderNumber(String fillerOrderNum) {
        String sql = "SELECT h FROM " + modelClass.getName() + " h WHERE h.fillerOrderNum = ?1 AND NOT EXISTS (SELECT m.id FROM Hl7TextMessage m WHERE m.id = h.labNumber AND m.type = 'ExcellerisON') ORDER BY h.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, fillerOrderNum);
        return query.getResultList();

    }

    /** Converts legacy Date (including java.sql.Date) to the clinic's local calendar date. */
    private static LocalDate inboxCalendarDate(Date date) {
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

}
