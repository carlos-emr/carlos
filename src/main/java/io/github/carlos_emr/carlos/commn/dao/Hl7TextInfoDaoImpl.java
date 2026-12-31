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

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.List;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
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
    public List<Hl7TextInfo> findByObrDateAndLastName(String obrDate, String lastName) {
        return entityManager.createQuery(
                        "select x from Hl7TextInfo x where x.obrDate = ?1 and x.lastName = ?2", Hl7TextInfo.class)
                .setParameter(1, obrDate).setParameter(2, lastName).getResultList();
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

    /**
     * Finds all non-ExcellerisON labs sharing a non-empty accession number with the lab whose stored
     * Base64-encoded HL7 payload matches {@code hl7msg}.
     *
     * @param hl7msg String raw HL7 message payload to match; {@code null} returns an empty list
     * @return List of {@link Hl7TextMessageInfo} rows ordered ascending by observation date and lab number
     * @since 2026-12-19
     */
    @NativeSql({"hl7TextInfo", "hl7TextMessage"})
    @SuppressWarnings("unchecked")
    @Override
    public List<Hl7TextMessageInfo> getMatchingLabs(String hl7msg) {
        if (hl7msg == null) {
            return List.of();
        }
        String encodedMessage = Base64.getEncoder().encodeToString(hl7msg.getBytes(StandardCharsets.UTF_8));
        String sql = """
                SELECT matched.lab_no AS id,
                       matched.obr_date AS labDate_A,
                       anchor.obr_date AS labDate_B,
                       matched.lab_no AS lab_no_A,
                       anchor.lab_no AS lab_no_B,
                       matched_msg.message AS message
                FROM hl7TextInfo matched
                INNER JOIN hl7TextMessage matched_msg ON matched.lab_no = matched_msg.lab_id
                INNER JOIN hl7TextInfo anchor ON matched.accessionNum = anchor.accessionNum
                INNER JOIN hl7TextMessage anchor_msg ON anchor.lab_no = anchor_msg.lab_id
                WHERE anchor_msg.message = :encodedMessage
                  AND matched.accessionNum IS NOT NULL
                  AND matched.accessionNum <> ''
                  AND COALESCE(matched_msg.type, '') <> 'ExcellerisON'
                ORDER BY matched.obr_date, matched.lab_no
                """;
        Query query = entityManager.createNativeQuery(sql, Hl7TextMessageInfo.class);
        query.setParameter("encodedMessage", encodedMessage);
        return query.getResultList();
    }

    /**
     * Finds all non-ExcellerisON labs with the given accession number.
     *
     * @param accession String accession number to look up; {@code null} returns {@code null}
     * @return List of {@link Hl7TextMessageInfo2} rows ordered ascending by observation date and lab number,
     *         or {@code null} when {@code accession} is {@code null}
     * @since 2026-12-19
     */
    @NativeSql({"hl7TextInfo", "hl7TextMessage"})
    @SuppressWarnings("unchecked")
    @Override
    public List<Hl7TextMessageInfo2> getMatchingLabsByAccessionNo(String accession) {
        if (accession == null) {
            return null;
        }
        String sql = """
                SELECT info.lab_no AS id,
                       info.obr_date AS labDate_A,
                       info.lab_no AS lab_no_A,
                       msg.message AS message
                FROM hl7TextInfo info
                INNER JOIN hl7TextMessage msg ON info.lab_no = msg.lab_id
                WHERE info.accessionNum = :accession
                  AND COALESCE(msg.type, '') <> 'ExcellerisON'
                ORDER BY info.obr_date, info.lab_no
                """;
        Query query = entityManager.createNativeQuery(sql, Hl7TextMessageInfo2.class);
        query.setParameter("accession", accession);
        return query.getResultList();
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
        return entityManager.createQuery("SELECT h FROM Hl7TextInfo h", Hl7TextInfo.class)
                .getResultList();
    }

    @Override
    public void updateResultStatusByLabId(String resultStatus, int labNumber) {
        entityManager.createQuery(
                "UPDATE Hl7TextInfo h SET h.resultStatus = :resultStatus WHERE h.labNumber = :labNumber")
                .setParameter("resultStatus", resultStatus)
                .setParameter("labNumber", labNumber)
                .executeUpdate();
    }

    /**
     * Updates the clinician-assigned label for every {@link Hl7TextInfo} row matching the given lab number.
     *
     * @param label String label text to store
     * @param labNumber int lab number identifying target records
     * @since 2026-12-19
     */
    @Override
    public void createUpdateLabelByLabNumber(String label, int labNumber) {
        entityManager.createQuery(
                "UPDATE Hl7TextInfo h SET h.label = :label WHERE h.labNumber = :labNumber")
                .setParameter("label", label)
                .setParameter("labNumber", labNumber)
                .executeUpdate();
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
                       (ma.type = 'OLIS_HL7' and mb.type = 'OLIS_HL7') or
                       (coalesce(ma.type, '') = coalesce(mb.type, '') and
                        coalesce(mb.type, '') not in ('ExcellerisON', 'GDML', 'OLIS_HL7')) or
                       (mb.type = 'CML' and ma.id is null) or
                       (ma.type = mb.type and ma.type in ('ExcellerisON', 'GDML') and
                        a.sendingFacility <> '' and a.sendingFacility = b.sendingFacility))
                order by a.finalResultCount, a.obrDate, a.labNumber
                """;
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, labNo);
        return q.getResultList();
    }

    @Override
    public List<String> findEarlierBioTestMessages(int selected, List<Integer> versionIds) {
        if (versionIds.isEmpty()) return List.of();
        return entityManager.createQuery("""
                select m.base64EncodedeMessage from Hl7TextInfo a
                join Hl7TextMessage m on m.id = a.labNumber
                join Hl7TextInfo b on b.labNumber = :selected and a.accessionNumber = b.accessionNumber
                where m.type = 'BIOTEST' and a.labNumber in :versionIds and a.labNumber <> :selected
                  and (a.obrDate < b.obrDate or (a.obrDate = b.obrDate and a.labNumber < b.labNumber))
                order by a.obrDate, a.labNumber
                """, String.class).setParameter("selected", selected).setParameter("versionIds", versionIds)
                .getResultList();
    }

    @Override
    public List<VersionCandidate> findVersionCandidatesByLabIds(Collection<Integer> labNos) {
        if (labNos.isEmpty()) return List.of();
        // An accession can have many visible revisions. A self-join of every selected
        // report against all its siblings would return N squared pairs. The semi-join
        // keeps one row per candidate. The window groups equal accessions in SQL.
        return entityManager.createQuery("""
                select a.labNumber, a.obrDate, cast(min(a.id) over (partition by a.accessionNumber, ma.type) as Long),
                       a.healthNumber, a.sendingFacility
                  from Hl7TextInfo a left join Hl7TextMessage ma on ma.id = a.labNumber
                 where coalesce(ma.type, '') not in ('ExcellerisON', 'GDML', 'OLIS_HL7')
                   and a.accessionNumber in (
                       select b.accessionNumber from Hl7TextInfo b
                       where b.labNumber in :labNos and b.accessionNumber <> ''
                   )
                 order by a.finalResultCount, a.obrDate, a.labNumber
                """, VersionCandidate.class).setParameter("labNos", labNos).getResultList();
    }

    @Override
    public List<ChartVersion> findChartVersions(Collection<Integer> visibleIds) {
        if (visibleIds.isEmpty()) return List.of();
        // Blank accessions cannot form a chain. GDML and ExcellerisON also require a
        // nonempty facility. Partitioning avoids a quadratic join on long histories.
        return entityManager.createQuery("""
                select a,
                       case when a.accessionNumber <> '' and a.sendingFacility <> ''
                            then cast(min(a.id) over (partition by a.accessionNumber, m.type, a.sendingFacility) as Long)
                            else cast(a.id as Long) end,
                       case when a.accessionNumber <> '' then count(*) over (partition by a.accessionNumber) else 1L end,
                       case when a.fillerOrderNum <> '' then count(*) over (partition by a.fillerOrderNum) else 1L end
                  from Hl7TextInfo a left join Hl7TextMessage m on m.id = a.labNumber
                 where a.labNumber in :visibleIds
                 order by a.finalResultCount, a.obrDate, a.labNumber
                """, ChartVersion.class).setParameter("visibleIds", visibleIds).getResultList();
    }

    @Override
    public List<Integer> findLabIdsWithMultipleVersionRows(Collection<Integer> labNos) {
        if (labNos.isEmpty()) return List.of();
        return entityManager.createQuery("""
                select h.labNumber from Hl7TextInfo h
                 where h.labNumber in :labNos and h.accessionNumber <> ''
                 group by h.labNumber having count(h.id) > 1
                """, Integer.class).setParameter("labNos", labNos).getResultList();
    }

    @Override
    public List<Integer> findLabIdsWithRelatedRows(Collection<Integer> labNos) {
        if (labNos.isEmpty()) return List.of();
        return entityManager.createQuery("""
                select distinct b.labNumber from Hl7TextInfo b
                 where b.labNumber in :labNos
                   and (exists (select 1 from Hl7TextInfo a
                                 where a.accessionNumber = b.accessionNumber and b.accessionNumber <> '' and a.id <> b.id)
                        or exists (select 1 from Hl7TextInfo c where c.labNumber = b.labNumber and c.id <> b.id))
                """, Integer.class).setParameter("labNos", labNos).getResultList();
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

    @Override
    public List<Hl7TextInfo> findByLabIdList(List<Integer> labIds) {
        if (labIds == null || labIds.isEmpty()) {
            return Collections.emptyList();
        }

        return entityManager.createQuery("""
                SELECT h FROM Hl7TextInfo h
                WHERE h.labNumber IN :labIds
                ORDER BY h.labNumber DESC
                """, Hl7TextInfo.class)
                .setParameter("labIds", labIds)
                .getResultList();
    }

    @Override
    public List<Object[]> findLabsViaMagic(String status, String providerNo, String patientFirstName, String patientLastName, String patientHealthNumber) {
        String hql = """
                SELECT info, p FROM Hl7TextInfo info, ProviderLabRoutingModel p
                WHERE info.labNumber = p.labNo AND p.labType = 'HL7'
                  AND p.status IS NOT NULL AND (:status = '' OR p.status = :status)
                  AND (:provider = '' OR p.providerNo = :provider)
                  AND COALESCE(info.firstName, '') LIKE :firstName
                  AND COALESCE(info.lastName, '') LIKE :lastName
                """;
        if (patientHealthNumber != null) {
            hql += " AND info.healthNumber LIKE :healthNumber";
        }
        hql += CarlosProperties.getInstance().isPropertyActive("abnormal_labs_first")
                ? " ORDER BY CASE WHEN info.resultStatus = 'A' THEN 0 ELSE 1 END, info.obrDate DESC, info.labNumber DESC"
                : " ORDER BY info.labNumber DESC";

        var query = entityManager.createQuery(hql, Object[].class)
                .setParameter("status", "U".equals(status) ? "" : status)
                .setParameter("provider", "-1".equals(providerNo) ? "" : providerNo)
                .setParameter("firstName", patientFirstName + "%")
                .setParameter("lastName", patientLastName + "%");
        if (patientHealthNumber != null) {
            query.setParameter("healthNumber", "%" + patientHealthNumber + "%");
        }
        return query.getResultList();
    }

    @Override
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch) {
        return findLabAndDocsViaMagic(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, searchProvider, patientSearch, null, null);
    }

    @Override
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch, Date startDate, Date endDate) {
        return findLabAndDocsViaMagic(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, searchProvider, patientSearch, startDate, endDate, null);
    }

    @SuppressWarnings({"unchecked", "java:S3776"})
    @NativeSql({"hl7TextInfo", "providerLabRouting", "ctl_document", "demographic"})
    @Override
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch, Date startDate, Date endDate, Date acknowledgedSince) {
        SystemPreferencesDao prefsDao = SpringUtils.getBean(SystemPreferencesDao.class);
        SystemPreferences datePref = prefsDao != null
                ? prefsDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType)
                : null;
        boolean useReceivedCreated = datePref != null && "receivedCreated".equals(datePref.getValue());
        String activeDateCol = useReceivedCreated ? "msg.created" : "info.obr_date";

        String trimmedDemo = demographicNo == null ? null : demographicNo.trim();
        if (trimmedDemo != null && trimmedDemo.isEmpty()) {
            trimmedDemo = null;
        }
        boolean unmatchedMode = "0".equals(trimmedDemo);
        Integer singlePatientId = null;
        if (trimmedDemo != null && !unmatchedMode) {
            singlePatientId = parsePositiveDemographicId(trimmedDemo);
            if (singlePatientId == null) {
                return Collections.emptyList();
            }
        }

        if (isPaged) {
            int safePage = page == null ? 0 : page;
            int safePageSize = pageSize == null ? 20 : pageSize;
            if (safePage < 0 || safePageSize < 0) {
                throw new IllegalArgumentException("Invalid pagination parameters");
            }
            if (safePageSize == 0) {
                return Collections.emptyList();
            }
        }

        StringBuilder sql = new StringBuilder(
                "SELECT MAX(info.label), info.lab_no, MAX(info.sex), MAX(info.health_no), "
                        + "MAX(info.result_status), MAX(").append(activeDateCol).append("), "
                + "MAX(info.priority), MAX(info.requesting_client), MAX(info.discipline), "
                + "MAX(info.last_name), MAX(info.first_name), MAX(info.report_status), "
                + "MAX(info.accessionNum), MAX(info.final_result_count), MAX(plr.status) "
                + "FROM hl7TextInfo info "
                + "JOIN providerLabRouting plr ON plr.lab_no = info.lab_no AND plr.lab_type = 'HL7' ");

        if (useReceivedCreated) {
            sql.append("JOIN hl7TextMessage msg ON msg.lab_id = info.lab_no ");
        }

        Map<String, Object> params = new LinkedHashMap<>();

        if (unmatchedMode) {
            sql.append("LEFT JOIN patientLabRouting pat ON pat.lab_no = info.lab_no AND pat.lab_type = 'HL7' ");
        } else if (singlePatientId != null) {
            sql.append("JOIN patientLabRouting pat ON pat.lab_no = info.lab_no AND pat.lab_type = 'HL7' ");
        } else if (patientSearch) {
            sql.append("LEFT JOIN patientLabRouting pat "
                    + "ON pat.lab_no = info.lab_no AND pat.lab_type = 'HL7' AND pat.demographic_no <> 0 "
                    + "LEFT JOIN demographic d ON d.demographic_no = pat.demographic_no ");
        }

        sql.append("WHERE 1 = 1");

        if (searchProvider) {
            sql.append(" AND plr.provider_no = :providerNo");
            params.put("providerNo", providerNo == null ? "" : providerNo);
        }

        if (status != null && !status.isEmpty()) {
            sql.append(" AND plr.status = :status");
            params.put("status", status);
        } else {
            sql.append(" AND plr.status IS NOT NULL");
        }

        sql.append(abnormalFilterSql(isAbnormal));

        if (unmatchedMode) {
            sql.append(" AND (pat.demographic_no IS NULL OR pat.demographic_no = 0)");
        } else if (singlePatientId != null) {
            sql.append(" AND pat.demographic_no = :demographicNo");
            params.put("demographicNo", singlePatientId);
        } else if (patientSearch) {
            String firstPattern = "%" + (patientFirstName == null ? "" : patientFirstName.toLowerCase(Locale.ROOT)) + "%";
            String lastPattern = "%" + (patientLastName == null ? "" : patientLastName.toLowerCase(Locale.ROOT)) + "%";
            String hinPattern = "%" + (patientHealthNumber == null ? "" : patientHealthNumber.toLowerCase(Locale.ROOT)) + "%";
            sql.append(" AND ("
                    + "(d.demographic_no IS NOT NULL "
                    + "AND LOWER(COALESCE(d.first_name, '')) LIKE :patientFirstName "
                    + "AND LOWER(COALESCE(d.last_name, '')) LIKE :patientLastName "
                    + "AND LOWER(COALESCE(d.hin, '')) LIKE :patientHealthNumber) "
                    + "OR "
                    + "(pat.demographic_no IS NULL "
                    + "AND LOWER(COALESCE(info.first_name, '')) LIKE :patientFirstName "
                    + "AND LOWER(COALESCE(info.last_name, '')) LIKE :patientLastName "
                    + "AND LOWER(COALESCE(info.health_no, '')) LIKE :patientHealthNumber)"
                    + ")");
            params.put("patientFirstName", firstPattern);
            params.put("patientLastName", lastPattern);
            params.put("patientHealthNumber", hinPattern);
        }

        if (startDate != null) {
            LocalDate startLocal = inboxCalendarDate(startDate);
            sql.append(" AND ").append(activeDateCol).append(" >= :startDate");
            params.put("startDate", useReceivedCreated
                    ? Timestamp.valueOf(startLocal.atStartOfDay())
                    : startLocal.toString());
        }
        if (endDate != null) {
            LocalDate endExclusiveLocal = inboxCalendarDate(endDate).plusDays(1);
            sql.append(" AND ").append(activeDateCol).append(" < :endDate");
            params.put("endDate", useReceivedCreated
                    ? Timestamp.valueOf(endExclusiveLocal.atStartOfDay())
                    : endExclusiveLocal.toString());
        }
        if (acknowledgedSince != null) {
            sql.append(" AND plr.timestamp >= :acknowledgedSince");
            params.put("acknowledgedSince", new Timestamp(acknowledgedSince.getTime()));
        }

        sql.append(" GROUP BY info.lab_no ORDER BY MAX(")
                .append(activeDateCol)
                .append(") DESC, info.lab_no DESC");

        Query query = entityManager.createNativeQuery(sql.toString());
        params.forEach(query::setParameter);
        if (isPaged) {
            int safePage = page == null ? 0 : page;
            int safePageSize = pageSize == null ? 20 : pageSize;
            query.setFirstResult(safePage * safePageSize);
            query.setMaxResults(safePageSize);
        }
        return query.getResultList();
    }

    private static Integer parsePositiveDemographicId(String raw) {
        if (raw == null || !raw.matches("\\d{1,10}")) {
            return null;
        }
        try {
            int value = Integer.parseInt(raw);
            return value > 0 ? value : null;
        } catch (NumberFormatException _) {
            return null;
        }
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
