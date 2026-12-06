/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

/** Read rows shaped like the OSCAR importer writes through the application's JPA mappings. */
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
class Oscar19ImportedTextMariaDbIntegrationTest extends CarlosTestBase {

    @PersistenceContext
    private EntityManager em;

    private int insert(String sql, String... values) {
        var query = em.createNativeQuery(sql);
        for (int i = 0; i < values.length; i++) {
            query.setParameter(i + 1, values[i]);
        }
        query.executeUpdate();
        return ((Number) em.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).intValue();
    }

    @Test
    void shouldReadImportedLabFields() {
        String discipline = "ORU_R01:" + "🧪".repeat(20_000) + " end";
        String labType = "EXT-" + "X".repeat(250) + " ";
        int report = insert("INSERT INTO hl7TextInfo (lab_no, report_status, final_result_count, discipline) "
                + "VALUES (731, 'F', 1, ?1)", discipline);
        int map = insert("INSERT INTO measurementMap (ident_code, loinc_code, name, lab_type) "
                + "VALUES ('IMP19', 'IMP19', 'Imported measurement', ?1)", labType);

        Hl7TextInfo info = em.find(Hl7TextInfo.class, report);
        assertThat(info.getDiscipline()).isEqualTo(discipline);
        assertThat(info.getLabelOrDiscipline()).isEqualTo(discipline);
        assertThat(em.find(MeasurementMap.class, map).getLabType()).isEqualTo(labType);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_PROVINCE", matches = "on")
    void shouldReadImportedOntarioBillingFields() {
        String hin = "00" + "1".repeat(252) + " ";
        String ohip = "00" + "2".repeat(252) + " ";
        String registration = "00" + "3".repeat(252) + " ";
        String specialty = "00" + "4".repeat(252) + " ";
        int claim = insert("INSERT INTO billing_on_cheader1 (header_id, hin) VALUES (1, ?1)", hin);
        int file = insert("INSERT INTO billing_on_filename (disk_id, providerno, providerohipno) "
                + "VALUES (1, '000001', ?1)", ohip);
        int batch = insert("INSERT INTO billing_on_header (disk_id, provider_reg_num, specialty) "
                + "VALUES (1, ?1, ?2)", registration, specialty);

        assertThat(em.find(BillingONCHeader1.class, claim).getHin()).isEqualTo(hin);
        assertThat(em.find(BillingONFilename.class, file).getProviderOhipNo()).isEqualTo(ohip);
        BillingONHeader header = em.find(BillingONHeader.class, batch);
        assertThat(header.getProviderRegNum()).isEqualTo(registration);
        assertThat(header.getSpecialty()).isEqualTo(specialty);
    }
}
