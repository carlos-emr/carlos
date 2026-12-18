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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import jakarta.persistence.Query;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * Spring JPA repository for {@link HRMDocumentToProvider} records.
 *
 * <p>Implements deterministic inbox ordering and canonical {@code "%"} ({@code ANY_PROVIDER})
 * deduplication (Spec-Authorized Fix {@code #6928} / {@code W2B-D10-07}), plus Hibernate 7 safe
 * bulk JPQL deletes.</p>
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentToProviderDao extends AbstractDaoImpl<HRMDocumentToProvider> {

    private static final String ANY_PROVIDER = "%";
    private static final String SYSTEM_USER_PROVIDER = "-1";
    private static final String PREF_RECEIVED_CREATED = "receivedCreated";

    /**
     * Normalized patient search criteria for HRM inbox filtering.
     *
     * @param firstName stripped patient first name / alias substring or {@code null}
     * @param lastName stripped patient last name substring or {@code null}
     * @param hin stripped patient health card number substring or {@code null}
     */
    public record PatientSearch(String firstName, String lastName, String hin) {

        /**
         * Normalizes raw patient search fields, returning {@code null} when all three are blank.
         *
         * @param firstName raw first name
         * @param lastName raw last name
         * @param hin raw health card number
         * @return normalized {@link PatientSearch} or {@code null}
         */
        public static PatientSearch from(String firstName, String lastName, String hin) {
            String given = StringUtils.trimToNull(firstName);
            String surname = StringUtils.trimToNull(lastName);
            String healthNumber = StringUtils.trimToNull(hin);
            if (given == null && surname == null && healthNumber == null) {
                return null;
            }
            return new PatientSearch(given, surname, healthNumber);
        }
    }

    public HRMDocumentToProviderDao() {
        super(HRMDocumentToProvider.class);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToProvider> findByProviderNo(String providerNo, Integer page, Integer pageSize) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToProvider x WHERE x.providerNo = ?1 ORDER BY x.id ASC");
        query.setParameter(1, providerNo);
        if (page != null && pageSize != null && page >= 0 && pageSize > 0) {
            query.setFirstResult(page * pageSize);
            query.setMaxResults(pageSize);
        }
        return query.getResultList();
    }

    public List<HRMDocumentToProvider> findByProviderNoLimit(
            String providerNo,
            List<Integer> demographicNumbers,
            boolean patientSearch,
            Date newestDate,
            Date oldestDate,
            Integer viewed,
            Integer signedOff,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        return findByProviderNoLimit(
                providerNo, demographicNumbers, patientSearch, newestDate, oldestDate,
                viewed, signedOff, isPaged, page, pageSize, null);
    }

    public List<HRMDocumentToProvider> findByProviderNoLimit(
            String providerNo,
            List<Integer> demographicNumbers,
            boolean patientSearch,
            Date newestDate,
            Date oldestDate,
            Integer viewed,
            Integer signedOff,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            Date signedOffSince) {
        if (patientSearch && (demographicNumbers == null || demographicNumbers.isEmpty())) {
            return Collections.emptyList();
        }
        return findForInbox(
                providerNo, demographicNumbers, null, newestDate, oldestDate,
                viewed, signedOff, isPaged, page, pageSize, signedOffSince);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToProvider> findForInbox(
            String providerNo,
            List<Integer> demographicNumbers,
            PatientSearch patient,
            Date newestDate,
            Date oldestDate,
            Integer viewed,
            Integer signedOff,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            Date signedOffSince) {
        boolean byReceivedDate = isReceivedDateMode();
        String dateColumn = byReceivedDate ? "h.timeReceived" : "h.reportDate";

        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder jpql = new StringBuilder(512);
        jpql.append("SELECT x FROM HRMDocumentToProvider x, HRMDocument h ")
                .append("WHERE x.hrmDocumentId = h.id ")
                .append("AND x.providerNo LIKE :providerNo ");
        params.put("providerNo", providerNo);

        if (demographicNumbers != null && !demographicNumbers.isEmpty()) {
            if (demographicNumbers.size() == 1 && Integer.valueOf(0).equals(demographicNumbers.get(0))) {
                jpql.append("AND NOT EXISTS (SELECT 1 FROM HRMDocumentToDemographic d WHERE d.hrmDocumentId = h.id) ");
            } else {
                jpql.append("AND EXISTS (SELECT 1 FROM HRMDocumentToDemographic d "
                        + "WHERE d.hrmDocumentId = h.id AND d.demographicNo IN (:demographicNumbers)) ");
                params.put("demographicNumbers", demographicNumbers);
            }
        }

        if (patient != null) {
            jpql.append("AND EXISTS (SELECT 1 FROM HRMDocumentToDemographic link, Demographic pt "
                    + "WHERE pt.demographicNo = link.demographicNo AND link.hrmDocumentId = h.id");
            if (patient.firstName() != null) {
                jpql.append(" AND (LOWER(pt.firstName) LIKE :ptFirstName OR LOWER(pt.alias) LIKE :ptFirstName)");
                params.put("ptFirstName", "%" + patient.firstName().toLowerCase(Locale.ROOT) + "%");
            }
            if (patient.lastName() != null) {
                jpql.append(" AND LOWER(pt.lastName) LIKE :ptLastName");
                params.put("ptLastName", "%" + patient.lastName().toLowerCase(Locale.ROOT) + "%");
            }
            if (patient.hin() != null) {
                jpql.append(" AND pt.hin LIKE :ptHin");
                params.put("ptHin", "%" + patient.hin() + "%");
            }
            jpql.append(") ");
        }

        if (newestDate != null) {
            jpql.append("AND ").append(dateColumn).append(" <= :newestDate ");
            params.put("newestDate", newestDate);
        }
        if (oldestDate != null) {
            jpql.append("AND ").append(dateColumn).append(" >= :oldestDate ");
            params.put("oldestDate", oldestDate);
        }

        boolean filterViewed = viewed != null && viewed != 2;
        boolean filterSignedOff = signedOff != null && signedOff != 2;
        if (filterViewed) {
            jpql.append("AND x.viewed = :viewed ");
            params.put("viewed", viewed);
        }
        if (filterSignedOff) {
            jpql.append("AND x.signedOff = :signedOff ");
            params.put("signedOff", signedOff);
        }
        if (signedOffSince != null) {
            jpql.append("AND x.signedOffTimestamp >= :signedOffSince ");
            params.put("signedOffSince", signedOffSince);
        }

        if (ANY_PROVIDER.equals(providerNo)) {
            jpql.append("AND x.id = (SELECT MAX(x2.id) FROM HRMDocumentToProvider x2 "
                    + "WHERE x2.hrmDocumentId = x.hrmDocumentId");
            if (filterViewed) {
                jpql.append(" AND x2.viewed = :viewed");
            }
            if (filterSignedOff) {
                jpql.append(" AND x2.signedOff = :signedOff");
            }
            if (signedOffSince != null) {
                jpql.append(" AND x2.signedOffTimestamp >= :signedOffSince");
            }
            jpql.append(") ");
        }

        jpql.append("ORDER BY ").append(dateColumn).append(" DESC, h.id DESC, x.id DESC");

        Query query = entityManager.createQuery(jpql.toString());
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            query.setParameter(entry.getKey(), entry.getValue());
        }
        if (isPaged && page != null && pageSize != null && page >= 0 && pageSize > 0) {
            query.setFirstResult(page * pageSize);
            query.setMaxResults(pageSize);
        }
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToProvider x WHERE x.hrmDocumentId = ?1 ORDER BY x.id ASC");
        query.setParameter(1, hrmDocumentId);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToProvider> findByHrmDocumentIdNoSystemUser(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToProvider x "
                        + "WHERE x.hrmDocumentId = ?1 AND x.providerNo <> ?2 ORDER BY x.id ASC");
        query.setParameter(1, hrmDocumentId);
        query.setParameter(2, SYSTEM_USER_PROVIDER);
        return query.getResultList();
    }

    public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        List<HRMDocumentToProvider> results = findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo);
        if (results.isEmpty()) {
            return null;
        }
        return results.get(results.size() - 1);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToProvider x "
                        + "WHERE x.hrmDocumentId = ?1 AND x.providerNo = ?2 ORDER BY x.id ASC");
        query.setParameter(1, hrmDocumentId);
        query.setParameter(2, providerNo);
        return query.getResultList();
    }

    public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToProvider x WHERE x.hrmDocumentId = ?1 AND x.providerNo = ?2");
        query.setParameter(1, hrmDocumentId);
        query.setParameter(2, providerNo);
        return query.executeUpdate();
    }

    public int deleteAutomaticRouting(Integer routingId) {
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToProvider x WHERE x.id = :id AND x.mrpDemographicNo IS NOT NULL");
        query.setParameter("id", routingId);
        return query.executeUpdate();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToProvider x "
                        + "WHERE x.hrmDocumentId = ?1 AND x.signedOff = 1 ORDER BY x.id ASC");
        query.setParameter(1, hrmDocumentId);
        return query.getResultList();
    }

    public Integer getCountByProviderNo(String providerNo) {
        Query query = entityManager.createQuery(
                "SELECT COUNT(x) FROM HRMDocumentToProvider x WHERE x.providerNo = ?1 AND x.signedOff = 0");
        query.setParameter(1, providerNo);
        Object count = query.getSingleResult();
        return count instanceof Number number ? number.intValue() : 0;
    }

    private static boolean isReceivedDateMode() {
        try {
            SystemPreferencesDao prefDao = SpringUtils.getBean(SystemPreferencesDao.class);
            if (prefDao == null) {
                return false;
            }
            SystemPreferences pref = prefDao.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
            return pref != null && PREF_RECEIVED_CREATED.equals(StringUtils.trimToNull(pref.getValue()));
        } catch (RuntimeException e) {
            return false;
        }
    }
}
