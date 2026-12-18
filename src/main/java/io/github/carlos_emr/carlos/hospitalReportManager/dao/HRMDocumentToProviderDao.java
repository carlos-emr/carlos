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

import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Spring JPA repository for {@link HRMDocumentToProvider}.
 *
 * <p>Implements deterministic paged inbox queries with canonical {@code ANY_PROVIDER} ({@code "%"})
 * deduplication (Spec-Authorized Fix #6928 / W2B-D10-07), strict {@code signedOff = 0} parity,
 * and Hibernate 7-safe bulk JPQL deletion.</p>
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentToProviderDao extends AbstractDaoImpl<HRMDocumentToProvider> {

    private static final String ANY_PROVIDER = "%";
    private static final String RECEIVED_DATE_MODE = "receivedCreated";

    @Autowired(required = false)
    private SystemPreferencesDao systemPreferencesDao;

    /**
     * Normalized patient search filter criteria for inbox queries.
     *
     * @param firstName trimmed patient first name/alias filter or {@code null}
     * @param lastName  trimmed patient last name filter or {@code null}
     * @param hin       trimmed health insurance number filter or {@code null}
     */
    public record PatientSearch(String firstName, String lastName, String hin) {

        public static PatientSearch from(String firstName, String lastName, String hin) {
            String given = normalize(firstName);
            String surname = normalize(lastName);
            String healthNumber = normalize(hin);
            if (given == null && surname == null && healthNumber == null) {
                return null;
            }
            return new PatientSearch(given, surname, healthNumber);
        }

        private static String normalize(String value) {
            if (value == null) {
                return null;
            }
            String trimmed = value.trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
    }

    public HRMDocumentToProviderDao() {
        super(HRMDocumentToProvider.class);
    }

    public int deleteAutomaticRouting(Integer routingId) {
        if (routingId == null) {
            return 0;
        }
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToProvider p WHERE p.id = :id AND p.mrpDemographicNo IS NOT NULL");
        query.setParameter("id", routingId);
        return query.executeUpdate();
    }

    public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        if (hrmDocumentId == null || providerNo == null) {
            return 0;
        }
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToProvider p "
                        + "WHERE p.hrmDocumentId = :docId AND p.providerNo = :providerNo");
        query.setParameter("docId", hrmDocumentId);
        query.setParameter("providerNo", providerNo);
        return query.executeUpdate();
    }

    /**
     * Hibernate 7-safe single-row deletion by primary key via bulk JPQL {@code DELETE}.
     *
     * @param routingId routing row primary key
     * @return number of deleted rows (0 or 1)
     */
    public int deleteById(Integer routingId) {
        if (routingId == null) {
            return 0;
        }
        Query query = entityManager.createQuery("DELETE FROM HRMDocumentToProvider p WHERE p.id = :id");
        query.setParameter("id", routingId);
        return query.executeUpdate();
    }

    public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToProvider> query = entityManager.createQuery(
                "SELECT p FROM HRMDocumentToProvider p WHERE p.hrmDocumentId = :docId ORDER BY p.id ASC",
                HRMDocumentToProvider.class);
        query.setParameter("docId", hrmDocumentId);
        return query.getResultList();
    }

    public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        List<HRMDocumentToProvider> results = findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo);
        return results.isEmpty() ? null : results.get(results.size() - 1);
    }

    public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(
            Integer hrmDocumentId, String providerNo) {
        if (hrmDocumentId == null || providerNo == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToProvider> query = entityManager.createQuery(
                "SELECT p FROM HRMDocumentToProvider p "
                        + "WHERE p.hrmDocumentId = :docId AND p.providerNo = :providerNo "
                        + "ORDER BY p.id ASC",
                HRMDocumentToProvider.class);
        query.setParameter("docId", hrmDocumentId);
        query.setParameter("providerNo", providerNo);
        return query.getResultList();
    }

    public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToProvider> query = entityManager.createQuery(
                "SELECT p FROM HRMDocumentToProvider p "
                        + "WHERE p.hrmDocumentId = :docId AND p.signedOff = 1 ORDER BY p.id ASC",
                HRMDocumentToProvider.class);
        query.setParameter("docId", hrmDocumentId);
        return query.getResultList();
    }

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

        boolean useReceivedDate = resolveUseReceivedDate();
        String dateProperty = useReceivedDate ? "d.timeReceived" : "d.reportDate";
        boolean anyProvider = ANY_PROVIDER.equals(providerNo);
        boolean filterViewed = viewed != null && viewed.intValue() != 2;
        boolean filterSignedOff = signedOff != null && signedOff.intValue() != 2;
        boolean filterUnmatchedDemo = demographicNumbers != null
                && demographicNumbers.size() == 1
                && Integer.valueOf(0).equals(demographicNumbers.get(0));
        boolean filterSpecificDemos = demographicNumbers != null
                && !demographicNumbers.isEmpty()
                && !filterUnmatchedDemo;

        StringBuilder jpql = new StringBuilder(
                "SELECT p FROM HRMDocumentToProvider p, HRMDocument d "
                        + "WHERE p.hrmDocumentId = d.id AND p.providerNo LIKE :providerNo");

        if (filterViewed) {
            jpql.append(" AND p.viewed = :viewed");
        }
        if (filterSignedOff) {
            jpql.append(" AND p.signedOff = :signedOff");
        }
        if (signedOffSince != null) {
            jpql.append(" AND p.signedOffTimestamp >= :signedOffSince");
        }
        if (anyProvider) {
            jpql.append(" AND p.id = (SELECT MAX(p2.id) FROM HRMDocumentToProvider p2 "
                    + "WHERE p2.hrmDocumentId = p.hrmDocumentId");
            if (filterViewed) {
                jpql.append(" AND p2.viewed = :viewed");
            }
            if (filterSignedOff) {
                jpql.append(" AND p2.signedOff = :signedOff");
            }
            if (signedOffSince != null) {
                jpql.append(" AND p2.signedOffTimestamp >= :signedOffSince");
            }
            jpql.append(')');
        }

        if (filterUnmatchedDemo) {
            jpql.append(" AND NOT EXISTS (SELECT 1 FROM HRMDocumentToDemographic dm "
                    + "WHERE dm.hrmDocumentId = d.id)");
        } else if (filterSpecificDemos) {
            jpql.append(" AND EXISTS (SELECT 1 FROM HRMDocumentToDemographic dm "
                    + "WHERE dm.hrmDocumentId = d.id AND dm.demographicNo IN (:demographicNumbers))");
        }

        if (patient != null) {
            jpql.append(" AND EXISTS (SELECT 1 FROM HRMDocumentToDemographic dms, Demographic dem "
                    + "WHERE dms.hrmDocumentId = d.id AND dms.demographicNo = dem.demographicNo");
            if (patient.firstName() != null) {
                jpql.append(" AND (LOWER(dem.firstName) LIKE LOWER(:patientFirstName) "
                        + "OR LOWER(dem.alias) LIKE LOWER(:patientFirstName))");
            }
            if (patient.lastName() != null) {
                jpql.append(" AND LOWER(dem.lastName) LIKE LOWER(:patientLastName)");
            }
            if (patient.hin() != null) {
                jpql.append(" AND dem.hin LIKE :patientHin");
            }
            jpql.append(')');
        }

        if (newestDate != null) {
            jpql.append(" AND ").append(dateProperty).append(" <= :newestDate");
        }
        if (oldestDate != null) {
            jpql.append(" AND ").append(dateProperty).append(" >= :oldestDate");
        }

        jpql.append(" ORDER BY ").append(dateProperty).append(" DESC, d.id DESC, p.id DESC");

        TypedQuery<HRMDocumentToProvider> query =
                entityManager.createQuery(jpql.toString(), HRMDocumentToProvider.class);
        query.setParameter("providerNo", providerNo == null ? ANY_PROVIDER : providerNo);

        if (filterViewed) {
            query.setParameter("viewed", viewed);
        }
        if (filterSignedOff) {
            query.setParameter("signedOff", signedOff);
        }
        if (signedOffSince != null) {
            query.setParameter("signedOffSince", signedOffSince);
        }
        if (filterSpecificDemos) {
            query.setParameter("demographicNumbers", demographicNumbers);
        }
        if (patient != null) {
            if (patient.firstName() != null) {
                query.setParameter("patientFirstName", "%" + patient.firstName() + "%");
            }
            if (patient.lastName() != null) {
                query.setParameter("patientLastName", "%" + patient.lastName() + "%");
            }
            if (patient.hin() != null) {
                query.setParameter("patientHin", "%" + patient.hin() + "%");
            }
        }
        if (newestDate != null) {
            query.setParameter("newestDate", newestDate);
        }
        if (oldestDate != null) {
            query.setParameter("oldestDate", oldestDate);
        }
        if (isPaged && page != null && pageSize != null && pageSize > 0) {
            query.setFirstResult(Math.max(0, page) * pageSize);
            query.setMaxResults(pageSize);
        }
        return query.getResultList();
    }

    private boolean resolveUseReceivedDate() {
        SystemPreferencesDao prefsDao = systemPreferencesDao;
        if (prefsDao == null) {
            prefsDao = SpringUtils.getBean(SystemPreferencesDao.class);
        }
        if (prefsDao == null) {
            return false;
        }
        SystemPreferences pref = prefsDao.findPreferenceByName(
                SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
        return pref != null && RECEIVED_DATE_MODE.equals(pref.getValue());
    }
}
