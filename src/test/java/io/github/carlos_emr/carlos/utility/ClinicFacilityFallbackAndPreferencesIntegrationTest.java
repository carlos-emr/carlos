/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramReferralDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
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
 * Integration tests for {@link ClinicFacilityFallback}, migrated
 * {@link SystemPreferences.CLINIC_SETTINGS_KEYS}, {@code V1.0.59.79} idempotency,
 * and {@link ClinicalProgramReferralDao} projection/locking queries.
 *
 * @since 2026-12-13
 */
@Tag("integration")
@Tag("dao")
@Transactional
@DisplayName("ClinicFacilityFallback, migrated clinic SystemPreferences, and ClinicalProgram DAOs")
class ClinicFacilityFallbackAndPreferencesIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SystemPreferencesDao systemPreferencesDao;

    @Autowired
    private ClinicalProgramDao clinicalProgramDao;

    @Autowired
    private ClinicalProgramReferralDao clinicalProgramReferralDao;

    @Test
    @DisplayName("should return existing active Facility MIN(id), verify known local IDs, and seed default row when empty")
    void shouldResolveOrSeedDefaultFacilityId_fromDatabase() {
        ClinicFacilityFallback.resetForTesting();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer existingId = ClinicFacilityFallback.ensureAndQuery(jdbc);
        assertThat(existingId).isNotNull().isPositive();
        assertThat(ClinicFacilityFallback.isKnownLocalFacilityId(existingId)).isTrue();
        assertThat(ClinicFacilityFallback.isKnownLocalFacilityId(999999)).isFalse();
        assertThat(ClinicFacilityFallback.isKnownLocalFacilityId(0)).isFalse();
        assertThat(ClinicFacilityFallback.isKnownLocalFacilityId(-1)).isFalse();

        // Clear Facility rows inside the rolled-back test transaction to verify auto-seed path.
        jdbc.update("DELETE FROM Facility");
        Integer seededId = ClinicFacilityFallback.ensureAndQuery(jdbc);
        assertThat(seededId).isNotNull().isPositive();

        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM Facility", Integer.class);
        assertThat(count).isEqualTo(1);
        ClinicFacilityFallback.resetForTesting();
    }

    @Test
    @DisplayName("should not duplicate or overwrite pre-existing SystemPreferences rows when V1.0.59.79 HAVING COUNT(*) > 0 runs")
    void shouldPreservePreExistingPreference_whenV105979InsertRunsAgain() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM SystemPreferences WHERE name = 'enable_digital_signatures'");
        savePref(CLINIC_SETTINGS_KEYS.enable_digital_signatures, "false");
        entityManager.flush();

        jdbc.update("INSERT INTO SystemPreferences (name, value, updateDate) "
                + "SELECT 'enable_digital_signatures', "
                + "CASE WHEN COALESCE(MAX(COALESCE(f.enableDigitalSignatures, 0)), 1) <> 0 THEN 'true' ELSE 'false' END, "
                + "CURRENT_TIMESTAMP "
                + "FROM Facility f "
                + "WHERE (f.disabled = 0 OR NOT EXISTS (SELECT 1 FROM Facility active_f WHERE active_f.disabled = 0)) "
                + "AND NOT EXISTS (SELECT 1 FROM SystemPreferences WHERE name = 'enable_digital_signatures') "
                + "HAVING COUNT(*) > 0");

        Integer rowCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM SystemPreferences WHERE name = 'enable_digital_signatures'",
                Integer.class);
        assertThat(rowCount).isEqualTo(1);
        assertThat(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_digital_signatures)).isFalse();
    }

    @Test
    @DisplayName("should resolve scalar ReferralAuthProjection, lock rows, and conditionally link Tickler ID")
    void shouldQueryAuthProjectionAndLinkTickler_forClinicalProgramReferralDao() {
        Date now = new Date();
        ClinicalProgram program = new ClinicalProgram();
        program.setName("FAKE DAO Test Program");
        program.setWaitlistEnabled(true);
        program.setConfidential(true);
        program.setActive(true);
        program.setCreatedAt(now);
        program.setUpdatedAt(now);
        clinicalProgramDao.persist(program);

        ClinicalProgramReferral referral = new ClinicalProgramReferral();
        referral.setProgramId(program.getId());
        referral.setDemographicNo(101);
        referral.setReferringProviderNo("999998");
        referral.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
        referral.setPriority(ClinicalProgramReferral.PRIORITY_ROUTINE);
        referral.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);
        referral.setReferredAt(now);
        referral.setHoldTotalSeconds(0L);
        referral.setCreatedAt(now);
        referral.setUpdatedAt(now);
        clinicalProgramReferralDao.persist(referral);
        entityManager.flush();
        entityManager.clear();

        ClinicalProgramReferralDao.ReferralAuthProjection projection =
                clinicalProgramReferralDao.findAuthProjection(referral.getId());
        assertThat(projection).isNotNull();
        assertThat(projection.programId()).isEqualTo(program.getId());
        assertThat(projection.demographicNo()).isEqualTo(101);
        assertThat(projection.confidential()).isTrue();
        // Neither entity should have entered the L1 cache from the scalar projection.
        assertThat(entityManager.contains(program)).isFalse();
        assertThat(entityManager.contains(referral)).isFalse();

        assertThat(clinicalProgramDao.findForUpdate(program.getId())).isNotNull();
        assertThat(clinicalProgramReferralDao.findForUpdate(referral.getId())).isNotNull();

        assertThat(clinicalProgramReferralDao.linkTicklerIfUnset(referral.getId(), 555)).isEqualTo(1);
        assertThat(clinicalProgramReferralDao.linkTicklerIfUnset(referral.getId(), 666)).isEqualTo(0);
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
