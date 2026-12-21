/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;


/** Read imported lab rows through the production persistence mappings in both provinces. */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
class Oscar19ImportedTextMariaDbIntegrationTest extends CarlosTestBase {

    @PersistenceContext
    private EntityManager em;

    @Test
    void shouldReadCompleteLabFields_whenHydratingImportedRows() {
        String discipline = "ORU_R01:" + "🧪".repeat(20_000) + " end";
        String labType = "EXT-" + "X".repeat(250) + " ";
        int id = -1901;
        em.createNativeQuery("INSERT INTO hl7TextInfo (id, lab_no, report_status, final_result_count, discipline) "
                        + "VALUES (?1, 731, 'F', 1, ?2)")
                .setParameter(1, id).setParameter(2, discipline).executeUpdate();
        em.createNativeQuery("INSERT INTO measurementMap (id, ident_code, loinc_code, name, lab_type) "
                        + "VALUES (?1, 'IMP19', 'IMP19', 'Imported measurement', ?2)")
                .setParameter(1, id).setParameter(2, labType).executeUpdate();

        Hl7TextInfo info = em.find(Hl7TextInfo.class, id);
        assertThat(info.getDiscipline()).isEqualTo(discipline);
        assertThat(info.getLabelOrDiscipline()).isEqualTo(discipline);
        assertThat(em.find(MeasurementMap.class, id).getLabType()).isEqualTo(labType);
    }
}
