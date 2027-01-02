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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository for {@link HRMDocumentToProvider} inbox routing rows.
 *
 * <p>Implements deterministic inbox ordering and canonical {@code ANY_PROVIDER} ({@code "%"})
 * deduplication prior to pagination (#6928 / W2B-D10-07), strict {@code signedOff = 0}
 * matching, and Hibernate 7-safe bulk deletes.</p>
 *
 * @since 2026-12-19
 */
@Repository
public class HRMDocumentToProviderDao extends AbstractDaoImpl<HRMDocumentToProvider> {

    private static final String ANY_PROVIDER_PATTERN = "%";
    private static final String DATE_SEARCH_RECEIVED = "receivedCreated";

    @SuppressFBWarnings(
            value = "MF_CLASS_MASKS_FIELD",
            justification = "Preserves directly assigned test EntityManager across Spring autowireBean while falling back to @PersistenceContext super.entityManager in Spring")
    protected EntityManager entityManager;

    @Autowired(required = false)
    private SystemPreferencesDao systemPreferencesDao;

    /**
     * Immutable optional patient filter criteria for {@link #findForInbox}.
     */
    public static final class PatientSearch {

        private final String firstName;
        private final String lastName;
        private final String hin;

        private PatientSearch(String firstName, String lastName, String hin) {
            this.firstName = trimToNull(firstName);
            this.lastName = trimToNull(lastName);
            this.hin = trimToNull(hin);
        }

        /**
         * Creates a {@link PatientSearch} filter value, or returns {@code null} if all criteria are blank.
         *
         * @param firstName String optional first-name / alias substring
         * @param lastName  String optional last-name substring
         * @param hin       String optional health insurance number substring
         * @return PatientSearch immutable filter, or {@code null} when no criterion is provided
         */
        public static PatientSearch of(String firstName, String lastName, String hin) {
            PatientSearch candidate = new PatientSearch(firstName, lastName, hin);
            return candidate.hasCriteria() ? candidate : null;
        }

        public String getFirstName() {
            return firstName;
        }

        public String getLastName() {
            return lastName;
        }

        public String getHin() {
            return hin;
        }

        public boolean hasCriteria() {
            return firstName != null || lastName != null || hin != null;
        }

        private static String trimToNull(String value) {
            if (value == null) {
                return null;
            }
            String trimmed = value.trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
    }

    /**
     * Constructs the repository bound to {@link HRMDocumentToProvider}.
     */
    public HRMDocumentToProviderDao() {
        super(HRMDocumentToProvider.class);
    }

    /**
     * Bulk-deletes a provider routing row by ID ONLY when its automatic-MRP demographic
     * column ({@code mrpDemographicNo}) is non-null, preserving manual assignments.
     *
     * @param routingId Integer primary key of the routing row
     * @return int number of deleted rows (0 or 1)
     */
    public int deleteAutomaticRouting(Integer routingId) {
        if (routingId == null) {
            return 0;
        }
        Query query = resolveEntityManager().createQuery(
                "DELETE FROM HRMDocumentToProvider p "
                        + "WHERE p.id = :routingId AND p.mrpDemographicNo IS NOT NULL");
        query.setParameter("routingId", routingId);
        return query.executeUpdate();
    }

    /**
     * Bulk-deletes provider routing rows matching {@code hrmDocumentId} and {@code providerNo}
     * without invoking {@code entityManager.remove(...)}.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @param providerNo    String provider number (including unclaimed sentinel {@code "-1"})
     * @return int number of deleted routing rows
     */
    public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        if (hrmDocumentId == null || providerNo == null) {
            return 0;
        }
        Query query = resolveEntityManager().createQuery(
                "DELETE FROM HRMDocumentToProvider p "
                        + "WHERE p.hrmDocumentId = :hrmDocumentId AND p.providerNo = :providerNo");
        query.setParameter("hrmDocumentId", hrmDocumentId);
        query.setParameter("providerNo", providerNo);
        return query.executeUpdate();
    }

    /**
     * Bulk-deletes a single provider routing row by primary key safely under a document lock.
     *
     * @param routingId Integer routing row ID
     * @return int number of deleted rows
     */
    public int deleteByRoutingId(Integer routingId) {
        if (routingId == null) {
            return 0;
        }
        Query query = resolveEntityManager().createQuery(
                "DELETE FROM HRMDocumentToProvider p WHERE p.id = :routingId");
        query.setParameter("routingId", routingId);
        return query.executeUpdate();
    }

    /**
     * Returns all routing rows for {@code hrmDocumentId}, ordered by primary key ascending.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @return List of {@link HRMDocumentToProvider} rows
     */
    public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToProvider> query = resolveEntityManager().createQuery(
                "SELECT p FROM HRMDocumentToProvider p WHERE p.hrmDocumentId = :hrmDocumentId ORDER BY p.id ASC",
                HRMDocumentToProvider.class);
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Finds the last (highest-ID) routing row matching {@code hrmDocumentId} and {@code providerNo},
     * or {@code null} when no row exists.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @param providerNo    String provider number
     * @return HRMDocumentToProvider last matching row ordered by {@code id ASC}, or {@code null}
     */
    public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        List<HRMDocumentToProvider> matches = findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo);
        return matches.isEmpty() ? null : matches.get(matches.size() - 1);
    }

    /**
     * Finds all routing rows matching {@code hrmDocumentId} and {@code providerNo}, ordered by {@code id ASC}.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @param providerNo    String provider number
     * @return List of matching {@link HRMDocumentToProvider} rows
     */
    public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(
            Integer hrmDocumentId, String providerNo) {
        if (hrmDocumentId == null || providerNo == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToProvider> query = resolveEntityManager().createQuery(
                "SELECT p FROM HRMDocumentToProvider p "
                        + "WHERE p.hrmDocumentId = :hrmDocumentId AND p.providerNo = :providerNo "
                        + "ORDER BY p.id ASC",
                HRMDocumentToProvider.class);
        query.setParameter("hrmDocumentId", hrmDocumentId);
        query.setParameter("providerNo", providerNo);
        return query.getResultList();
    }

    /**
     * Finds all signed-off ({@code signedOff = 1}) routing rows for {@code hrmDocumentId}.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @return List of signed-off {@link HRMDocumentToProvider} rows ordered by {@code id ASC}
     */
    public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToProvider> query = resolveEntityManager().createQuery(
                "SELECT p FROM HRMDocumentToProvider p "
                        + "WHERE p.hrmDocumentId = :hrmDocumentId AND p.signedOff = 1 "
                        + "ORDER BY p.id ASC",
                HRMDocumentToProvider.class);
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Batch-counts signed-off ({@code signedOff = 1}) routing rows grouped by {@code hrmDocumentId}.
     *
     * @param hrmDocumentIds java.util.Collection of HRM document IDs
     * @return java.util.Map mapping each HRM document ID with signed rows to its signed count
     */
    public java.util.Map<Integer, Integer> countSignedByHrmDocumentIds(java.util.Collection<Integer> hrmDocumentIds) {
        if (hrmDocumentIds == null || hrmDocumentIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Integer> distinctIds = hrmDocumentIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        final int batchSize = 500;
        for (int start = 0; start < distinctIds.size(); start += batchSize) {
            List<Integer> batch = distinctIds.subList(start, Math.min(start + batchSize, distinctIds.size()));
            List<Object[]> rows = resolveEntityManager().createQuery(
                            "SELECT p.hrmDocumentId, COUNT(p.id) FROM HRMDocumentToProvider p "
                                    + "WHERE p.hrmDocumentId IN :ids AND p.signedOff = 1 "
                                    + "GROUP BY p.hrmDocumentId",
                            Object[].class)
                    .setParameter("ids", batch)
                    .getResultList();
            for (Object[] row : rows) {
                Integer docId = (Integer) row[0];
                Number count = (Number) row[1];
                if (docId != null && count != null) {
                    // MariaDB can group the text IDs "012" and "12" separately for the same report.
                    counts.merge(docId, count.intValue(), Integer::sum);
                }
            }
        }
        return counts;
    }

    /**
     * Queries HRM provider routing rows for the clinical inbox with deterministic ordering
     * ({@code <dateColumn> DESC, d.id DESC, p.id DESC}) and canonical single-row-per-document
     * deduplication when {@code providerNo} is {@code "%"} (any-provider search).
     *
     * @param providerNo         String exact provider ID, {@code "-1"} unclaimed, or {@code "%"} any provider
     * @param demographicNumbers List of patient demographic IDs (singleton {@code [0]} matches unlinked reports)
     * @param patient            PatientSearch optional patient name/HIN filter; a report filed to no patient
     *                           matches by the name and health number it carries
     * @param newestDate         Date optional inclusive upper date bound
     * @param oldestDate         Date optional inclusive lower date bound
     * @param viewed             Integer {@code 0}, {@code 1}, or {@code 2} (ignore viewed filter)
     * @param signedOff          Integer {@code 0}, {@code 1}, or {@code 2} (ignore sign-off filter)
     * @param isPaged            boolean whether to apply {@code page} and {@code pageSize}
     * @param page               Integer zero-based page number when paged
     * @param pageSize           Integer page size when paged
     * @param signedOffSince     Date optional inclusive lower bound on {@code signedOffTimestamp}
     * @param supersededDocumentIds Collection optional report versions to leave out before paging, because the
     *                           same view offers a newer one ({@code HrmVersionService.inboxVersions})
     * @return List of matching {@link HRMDocumentToProvider} rows
     */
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
            Date signedOffSince,
            Collection<Integer> supersededDocumentIds) {
        return findForInbox(providerNo, demographicNumbers, patient, newestDate, oldestDate, viewed,
                signedOff, isPaged, page, pageSize, signedOffSince, supersededDocumentIds, null);
    }

    /** Restrict unlinked documents before provider deduplication and pagination. */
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
            Date signedOffSince,
            Collection<Integer> supersededDocumentIds, Collection<String> unmatchedProviders) {
        String dateColumn = resolveInboxDateColumn();
        boolean filterViewed = viewed != null && viewed.intValue() != 2;
        boolean filterSignedOff = signedOff != null && signedOff.intValue() != 2;
        boolean anyProvider = providerNo == null || ANY_PROVIDER_PATTERN.equals(providerNo);
        boolean hideSuperseded = supersededDocumentIds != null && !supersededDocumentIds.isEmpty();

        StringBuilder jpql = new StringBuilder(
                "SELECT p FROM HRMDocumentToProvider p, HRMDocument d "
                        + "WHERE p.hrmDocumentId = d.id");
        if (!anyProvider) {
            jpql.append(" AND p.providerNo = :providerNo");
        }

        if (unmatchedProviders != null) {
            jpql.append(" AND (EXISTS (SELECT 1 FROM HRMDocumentToDemographic link WHERE link.hrmDocumentId = d.id)");
            if (!unmatchedProviders.isEmpty()) {
                jpql.append(" OR p.providerNo IN :unmatchedProviders");
            }
            jpql.append(')');
        }

        boolean unmatchedDemographic = demographicNumbers != null
                && demographicNumbers.size() == 1
                && Integer.valueOf(0).equals(demographicNumbers.get(0));
        boolean filterDemographics = demographicNumbers != null
                && !demographicNumbers.isEmpty()
                && !unmatchedDemographic;

        // The links are compared with the route's document ID, not d.id: both columns are text and indexed.
        // Comparing text with the number scans all links once per report, minutes in a large inbox.
        if (unmatchedDemographic) {
            jpql.append(" AND NOT EXISTS (SELECT dd.id FROM HRMDocumentToDemographic dd "
                    + "WHERE dd.hrmDocumentId = p.hrmDocumentId)");
        } else if (filterDemographics) {
            jpql.append(" AND EXISTS (SELECT dd.id FROM HRMDocumentToDemographic dd "
                    + "WHERE dd.hrmDocumentId = d.id AND dd.demographicNo IN :demographicNumbers)");
        }

        boolean hasPatientFilter = patient != null && patient.hasCriteria();
        if (hasPatientFilter) {
            jpql.append(" AND (EXISTS (SELECT dd.id FROM HRMDocumentToDemographic dd, Demographic dm "
                    + "WHERE dd.hrmDocumentId = p.hrmDocumentId AND dd.demographicNo = dm.demographicNo");
            if (patient.getFirstName() != null) {
                jpql.append(" AND (LOWER(dm.firstName) LIKE :patientFirstName OR LOWER(dm.alias) LIKE :patientFirstName)");
            }
            if (patient.getLastName() != null) {
                jpql.append(" AND LOWER(dm.lastName) LIKE :patientLastName");
            }
            if (patient.getHin() != null) {
                jpql.append(" AND dm.hin LIKE :patientHin");
            }
            // A report without a chart is searched by the name and number it carries, which are also what its
            // row shows. The name is stored as "last, first", or as one part when the report has only one.
            jpql.append(") OR (NOT EXISTS (SELECT dd.id FROM HRMDocumentToDemographic dd "
                    + "WHERE dd.hrmDocumentId = p.hrmDocumentId)");
            if (patient.getFirstName() != null) {
                jpql.append(" AND (LOWER(d.formattedName) LIKE CONCAT('%,', :patientFirstName) OR "
                        + "(d.formattedName NOT LIKE '%,%' AND LOWER(d.formattedName) LIKE :patientFirstName))");
            }
            if (patient.getLastName() != null) {
                jpql.append(" AND (LOWER(d.formattedName) LIKE CONCAT(:patientLastName, ',%') OR "
                        + "(d.formattedName NOT LIKE '%,%' AND LOWER(d.formattedName) LIKE :patientLastName))");
            }
            if (patient.getHin() != null) {
                jpql.append(" AND d.hcn LIKE :patientHin");
            }
            jpql.append("))");
        }

        if (newestDate != null) {
            jpql.append(" AND ").append(dateColumn).append(" <= :newestDate");
        }
        if (oldestDate != null) {
            jpql.append(" AND ").append(dateColumn).append(" >= :oldestDate");
        }
        if (filterViewed) {
            jpql.append(" AND p.viewed = :viewed");
        }
        if (filterSignedOff) {
            jpql.append(" AND p.signedOff = :signedOff");
        }
        if (signedOffSince != null) {
            jpql.append(" AND p.signedOffTimestamp >= :signedOffSince");
        }
        if (hideSuperseded) {
            jpql.append(" AND d.id NOT IN :supersededDocumentIds");
        }

        if (anyProvider) {
            jpql.append(" AND p.id = (SELECT MAX(p2.id) FROM HRMDocumentToProvider p2 "
                    + "WHERE p2.hrmDocumentId = p.hrmDocumentId");
            // Pick the newest eligible route, including for reports without a chart.
            if (unmatchedProviders != null && !unmatchedProviders.isEmpty()) {
                jpql.append(" AND (p2.providerNo IN :unmatchedProviders OR EXISTS"
                        + " (SELECT 1 FROM HRMDocumentToDemographic linked WHERE linked.hrmDocumentId = p2.hrmDocumentId))");
            }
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

        jpql.append(" ORDER BY ").append(dateColumn).append(" DESC, d.id DESC, p.id DESC");

        TypedQuery<HRMDocumentToProvider> query =
                resolveEntityManager().createQuery(jpql.toString(), HRMDocumentToProvider.class);
        if (unmatchedProviders != null && !unmatchedProviders.isEmpty()) {
            query.setParameter("unmatchedProviders", unmatchedProviders);
        }
        if (!anyProvider) {
            query.setParameter("providerNo", providerNo);
        }

        if (filterDemographics) {
            query.setParameter("demographicNumbers", demographicNumbers);
        }
        if (hasPatientFilter) {
            if (patient.getFirstName() != null) {
                query.setParameter("patientFirstName",
                        "%" + patient.getFirstName().toLowerCase(Locale.ROOT) + "%");
            }
            if (patient.getLastName() != null) {
                query.setParameter("patientLastName",
                        "%" + patient.getLastName().toLowerCase(Locale.ROOT) + "%");
            }
            if (patient.getHin() != null) {
                query.setParameter("patientHin", "%" + patient.getHin() + "%");
            }
        }
        if (newestDate != null) {
            query.setParameter("newestDate", newestDate);
        }
        if (oldestDate != null) {
            query.setParameter("oldestDate", oldestDate);
        }
        if (filterViewed) {
            query.setParameter("viewed", viewed);
        }
        if (filterSignedOff) {
            query.setParameter("signedOff", signedOff);
        }
        if (signedOffSince != null) {
            query.setParameter("signedOffSince", signedOffSince);
        }
        if (hideSuperseded) {
            query.setParameter("supersededDocumentIds", supersededDocumentIds);
        }

        if (isPaged) {
            int safePage = (page == null || page.intValue() < 0) ? 0 : page.intValue();
            int safeSize = (pageSize == null || pageSize.intValue() <= 0)
                    ? 20
                    : Math.min(pageSize.intValue(), 200);
            long offset = (long) safePage * safeSize;
            if (offset > Integer.MAX_VALUE) {
                return Collections.emptyList();
            }
            query.setFirstResult((int) offset);
            query.setMaxResults(safeSize);
        }

        return query.getResultList();
    }

    private String resolveInboxDateColumn() {
        SystemPreferencesDao prefsDao = resolveSystemPreferencesDao();
        if (prefsDao != null) {
            SystemPreferences preference = prefsDao.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
            if (preference != null && DATE_SEARCH_RECEIVED.equals(preference.getValue())) {
                return "d.timeReceived";
            }
        }
        return "d.reportDate";
    }

    private EntityManager resolveEntityManager() {
        return this.entityManager != null ? this.entityManager : super.entityManager;
    }

    private SystemPreferencesDao resolveSystemPreferencesDao() {
        if (systemPreferencesDao != null) {
            return systemPreferencesDao;
        }
        try {
            return SpringUtils.getBean(SystemPreferencesDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
