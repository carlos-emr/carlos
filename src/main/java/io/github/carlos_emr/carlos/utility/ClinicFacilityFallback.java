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
 */
package io.github.carlos_emr.carlos.utility;

import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;

/**
 * Resolves the default {@code Facility.id} required by legacy foreign-key columns (such as
 * {@code DigitalSignature.facilityId}, {@code admission.facility_id}, and {@code program.facilityId})
 * after multi-facility support was retired from CARLOS EMR.
 *
 * <p>Queries {@code SELECT MIN(id) FROM Facility WHERE disabled = 0} (falling back to
 * {@code SELECT MIN(id) FROM Facility}); if the table is empty, inserts a default row supplying
 * every {@code NOT NULL} column from {@code V1__baseline_schema.sql} and re-queries {@code MIN(id)}.</p>
 *
 * @since 2026-12-13
 */
public final class ClinicFacilityFallback {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static volatile Integer cachedDefaultFacilityId;

    private ClinicFacilityFallback() {
    }

    /**
     * Returns the default {@code Facility.id}, creating a default row if the table is empty.
     *
     * @return Integer default facility ID (falls back to {@code 1} if no DataSource is available)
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
            Integer resolved = ensureAndQuery(new JdbcTemplate(dataSource));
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
     * @return Integer resolved facility ID
     */
    public static Integer ensureAndQuery(JdbcTemplate jdbcTemplate) {
        Integer id = queryMinId(jdbcTemplate, "SELECT MIN(id) FROM Facility WHERE disabled = 0");
        if (id != null && id > 0) {
            return id;
        }
        id = queryMinId(jdbcTemplate, "SELECT MIN(id) FROM Facility");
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
                            + "0, 0, 0, "
                            + "0, 0, 0, 0, "
                            + "0, CURRENT_TIMESTAMP, 0, "
                            + "0, 0, 0)");
        } catch (Exception e) {
            LOGGER.warn("Unable to seed default Facility fallback row; re-querying existing rows", e);
        }
        id = queryMinId(jdbcTemplate, "SELECT MIN(id) FROM Facility");
        return id != null && id > 0 ? id : 1;
    }

    /**
     * Clears the cached facility ID. Intended for test teardown so transactional H2 tests do not
     * leak stale IDs across test cases.
     */
    public static void resetForTesting() {
        cachedDefaultFacilityId = null;
    }

    private static DataSource resolveDataSource() {
        try {
            return SpringUtils.getBean(DataSource.class);
        } catch (RuntimeException e) {
            LOGGER.debug("DataSource bean not available when resolving default facility ID", e);
            return null;
        }
    }

    private static Integer queryMinId(JdbcTemplate jdbcTemplate, String sql) {
        try {
            List<Integer> rows = jdbcTemplate.query(sql, (rs, rowNum) -> {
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
