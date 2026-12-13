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

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ClinicFacilityFallback} and the migrated
 * {@link SystemPreferences.CLINIC_SETTINGS_KEYS} clinic-wide settings.
 *
 * @since 2026-12-13
 */
@Tag("integration")
@Tag("dao")
@Transactional
@DisplayName("ClinicFacilityFallback and migrated clinic SystemPreferences")
class ClinicFacilityFallbackAndPreferencesIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SystemPreferencesDao systemPreferencesDao;

    @Test
    @DisplayName("should return existing active Facility MIN(id) and seed default row when table is empty")
    void shouldResolveOrSeedDefaultFacilityId_fromDatabase() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer existingId = ClinicFacilityFallback.ensureAndQuery(jdbc);
        assertThat(existingId).isNotNull().isPositive();

        // Clear Facility rows inside the rolled-back test transaction to verify auto-seed path.
        jdbc.update("DELETE FROM Facility");
        Integer seededId = ClinicFacilityFallback.ensureAndQuery(jdbc);
        assertThat(seededId).isNotNull().isPositive();

        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM Facility", Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("should persist and read all four migrated CLINIC_SETTINGS_KEYS preferences with clamping")
    void shouldPersistAndReadMigratedClinicSettings_viaSystemPreferencesDao() {
        savePref(CLINIC_SETTINGS_KEYS.enable_digital_signatures, "true");
        savePref(CLINIC_SETTINGS_KEYS.enable_group_notes, "true");
        savePref(CLINIC_SETTINGS_KEYS.enable_encounter_time, "false");
        savePref(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, "3");
        entityManager.flush();

        assertThat(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_digital_signatures)).isTrue();
        assertThat(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_group_notes)).isTrue();
        assertThat(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_encounter_time)).isFalse();
        assertThat(systemPreferencesDao.getReadIntPreference(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, 0, 0, 4))
                .isEqualTo(3);

        // Out-of-range value clamps to defaultValue
        savePref(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, "99");
        entityManager.flush();
        assertThat(systemPreferencesDao.getReadIntPreference(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, 0, 0, 4))
                .isEqualTo(0);
    }

    private void savePref(CLINIC_SETTINGS_KEYS key, String value) {
        SystemPreferences pref = systemPreferencesDao.findPreferenceByName(key);
        if (pref == null) {
            pref = new SystemPreferences(key.name(), value);
            pref.setUpdateDate(new Date());
            systemPreferencesDao.persist(pref);
        } else {
            pref.setValue(value);
            pref.setUpdateDate(new Date());
            systemPreferencesDao.merge(pref);
        }
    }
}
