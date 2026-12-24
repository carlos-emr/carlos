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
 */
package io.github.carlos_emr.carlos.utility;

import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.List;

/**
 * Resolves the default {@code Facility.id} required by legacy foreign-key columns (such as
 * {@code DigitalSignature.facilityId}, {@code admission.facility_id}, and {@code program.facilityId})
 * after multi-facility support was retired from CARLOS EMR.
 *
 * <p>Queries {@code SELECT MIN(id) FROM Facility WHERE disabled = 0} (falling back to
 * {@code SELECT MIN(id) FROM Facility}); if the table is empty, inserts a default row supplying
 * every {@code NOT NULL} column from {@code V1__baseline_schema.sql} and re-queries {@code MIN(id)}.
 * Executes in an isolated {@code PROPAGATION_REQUIRES_NEW} transaction when a Spring transaction
 * manager is available, and caches only verified positive database IDs so transient database errors
 * never poison the cache.</p>
 *
 * @since 2026-12-13
 */
public final class ClinicFacilityFallback {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static volatile Integer cachedDefaultFacilityId;
    private static volatile java.util.Set<Integer> cachedLocalFacilityIds;

    private ClinicFacilityFallback() {
    }

    /**
     * Returns {@code true} when {@code facilityId} matches a local {@code Facility.id} row.
     * Results are cached from a single {@code SELECT id FROM Facility} lookup to avoid N+1 queries.
     *
     * @param facilityId int candidate facility ID
     * @return boolean {@code true} if {@code facilityId} is a known local facility
     */
    public static boolean isKnownLocalFacilityId(int facilityId) {
        if (facilityId <= 0) {
            return false;
        }
        java.util.Set<Integer> existing = cachedLocalFacilityIds;
        if (existing != null && !existing.isEmpty()) {
            return existing.contains(facilityId);
        }
        synchronized (ClinicFacilityFallback.class) {
            if (cachedLocalFacilityIds != null && !cachedLocalFacilityIds.isEmpty()) {
                return cachedLocalFacilityIds.contains(facilityId);
            }
            DataSource dataSource = resolveDataSource();
            if (dataSource == null) {
                return facilityId == 1;
            }
            java.util.Set<Integer> loaded = loadLocalFacilityIds(dataSource);
            if (!loaded.isEmpty()) {
                cachedLocalFacilityIds = java.util.Collections.unmodifiableSet(loaded);
                return cachedLocalFacilityIds.contains(facilityId);
            }
            return false;
        }
    }

    /**
     * Returns the default {@code Facility.id}, creating a default row if the table is empty.
     *
     * @return Integer default facility ID (falls back to uncached {@code 1} if no DB row can be resolved)
     */
    public static Integer getDefaultFacilityId() {
        return ensureAndGetDefaultFacilityId();
    }

    /**
     * Ensures at least one {@code Facility} row exists and returns its ID.
     *
     * @return Integer default facility ID
     */
    public static Integer ensureAndGetDefaultFacilityId() {
        Integer existing = cachedDefaultFacilityId;
        if (existing != null && existing > 0) {
            return existing;
        }
        synchronized (ClinicFacilityFallback.class) {
            if (cachedDefaultFacilityId != null && cachedDefaultFacilityId > 0) {
                return cachedDefaultFacilityId;
            }
            DataSource dataSource = resolveDataSource();
            if (dataSource == null) {
                return 1;
            }
            Integer resolved = resolveInIsolatedTransaction(dataSource);
            if (resolved != null && resolved > 0) {
                cachedDefaultFacilityId = resolved;
                return resolved;
            }
            return 1;
        }
    }

    /**
     * Queries or inserts a default {@code Facility} row using the supplied {@link JdbcTemplate}.
     *
     * @param jdbcTemplate JdbcTemplate to execute against
     * @return Integer resolved facility ID (falls back to {@code 1} if unverified)
     */
    public static Integer ensureAndQuery(JdbcTemplate jdbcTemplate) {
        Integer resolved = ensureAndQueryVerified(jdbcTemplate);
        return resolved != null && resolved > 0 ? resolved : 1;
    }

    /**
     * Queries or inserts a default {@code Facility} row, returning {@code null} when no row ID
     * could be verified from the database.
     */
    private static Integer ensureAndQueryVerified(JdbcTemplate jdbcTemplate) {
        Integer id = queryMinEnabledFacilityId(jdbcTemplate);
        if (id != null && id > 0) {
            return id;
        }
        id = queryMinAnyFacilityId(jdbcTemplate);
        if (id != null && id > 0) {
            return id;
        }
        try {
            jdbcTemplate.update(
                    "INSERT INTO Facility ("
                            + "name, description, hic, disabled, orgId, sectorId, "
                            + "enableHealthNumberRegistry, enableDigitalSignatures, ocanServiceOrgNumber, "
                            + "enableOcanForms, enableCbiForm, enableAnonymous, enablePhoneEncounter, "
                            + "enableGroupNotes, lastUpdated, enableEncounterTime, "
                            + "enableEncounterTransportationTime, rxInteractionWarningLevel, displayAllVacancies"
                            + ") VALUES ("
                            + "'Default Clinic', 'Default Clinic Facility', 0, 0, 0, 0, "
                            + "0, 1, 0, "
                            + "0, 0, 0, 0, "
                            + "0, CURRENT_TIMESTAMP, 0, "
                            + "0, 0, 0)");
        } catch (Exception e) {
            LOGGER.warn("Unable to seed default Facility fallback row; re-querying existing rows", e);
        }
        id = queryMinEnabledFacilityId(jdbcTemplate);
        if (id != null && id > 0) {
            return id;
        }
        return queryMinAnyFacilityId(jdbcTemplate);
    }

    private static Integer resolveInIsolatedTransaction(DataSource dataSource) {
        PlatformTransactionManager txManager = resolveTransactionManager();
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        if (txManager == null) {
            return ensureAndQueryVerified(jdbcTemplate);
        }
        TransactionTemplate readWriteNew = new TransactionTemplate(txManager);
        readWriteNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        readWriteNew.setReadOnly(false);
        try {
            Integer resolved = readWriteNew.execute(status -> ensureAndQueryVerified(jdbcTemplate));
            if (resolved != null && resolved > 0) {
                return resolved;
            }
        } catch (RuntimeException ex) {
            LOGGER.warn("Isolated default Facility resolution failed; retrying read in fresh transaction", ex);
        }
        // Re-query in a brand-new transaction snapshot in case a concurrent startup node inserted
        // the row after our MVCC snapshot started.
        TransactionTemplate freshRead = new TransactionTemplate(txManager);
        freshRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        freshRead.setReadOnly(true);
        try {
            return freshRead.execute(status -> {
                Integer id = queryMinEnabledFacilityId(jdbcTemplate);
                return (id != null && id > 0) ? id : queryMinAnyFacilityId(jdbcTemplate);
            });
        } catch (RuntimeException ex) {
            LOGGER.debug("Fresh Facility lookup retry failed", ex);
            return null;
        }
    }

    /**
     * Clears the cached facility IDs. Intended for test teardown so transactional H2 tests do not
     * leak stale IDs across test cases.
     */
    public static void resetForTesting() {
        cachedDefaultFacilityId = null;
        cachedLocalFacilityIds = null;
    }

    private static java.util.Set<Integer> loadLocalFacilityIds(DataSource dataSource) {
        try {
            JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
            List<Integer> rows = jdbcTemplate.query("SELECT id FROM Facility", (rs, rowNum) -> {
                int val = rs.getInt(1);
                return rs.wasNull() ? null : val;
            });
            java.util.Set<Integer> ids = new java.util.HashSet<>();
            for (Integer id : rows) {
                if (id != null && id > 0) {
                    ids.add(id);
                }
            }
            return ids;
        } catch (Exception e) {
            LOGGER.debug("Facility table lookup failed when loading known local facility IDs", e);
            return java.util.Collections.emptySet();
        }
    }

    private static DataSource resolveDataSource() {
        try {
            return SpringUtils.getBean(DataSource.class);
        } catch (RuntimeException e) {
            LOGGER.debug("DataSource bean not available when resolving default facility ID", e);
            return null;
        }
    }

    private static PlatformTransactionManager resolveTransactionManager() {
        try {
            return SpringUtils.getBean(PlatformTransactionManager.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Integer queryMinEnabledFacilityId(JdbcTemplate jdbcTemplate) {
        try {
            List<Integer> rows = jdbcTemplate.query(
                    "SELECT MIN(id) FROM Facility WHERE disabled = 0",
                    (rs, rowNum) -> {
                        int val = rs.getInt(1);
                        return rs.wasNull() ? null : val;
                    });
            if (!rows.isEmpty()) {
                return rows.get(0);
            }
        } catch (Exception e) {
            LOGGER.debug("Facility table lookup failed for enabled fallback query", e);
        }
        return null;
    }

    private static Integer queryMinAnyFacilityId(JdbcTemplate jdbcTemplate) {
        try {
            List<Integer> rows = jdbcTemplate.query(
                    "SELECT MIN(id) FROM Facility",
                    (rs, rowNum) -> {
                        int val = rs.getInt(1);
                        return rs.wasNull() ? null : val;
                    });
            if (!rows.isEmpty()) {
                return rows.get(0);
            }
        } catch (Exception e) {
            LOGGER.debug("Facility table lookup failed for fallback query", e);
        }
        return null;
    }
}
