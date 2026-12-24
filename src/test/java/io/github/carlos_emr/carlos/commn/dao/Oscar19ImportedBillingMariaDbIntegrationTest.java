/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;


/** Read the four imported Ontario billing fields without losing identifiers or padding. */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_PROVINCE", matches = "on")
class Oscar19ImportedBillingMariaDbIntegrationTest extends CarlosTestBase {

    @PersistenceContext
    private EntityManager em;

    @Test
    void shouldReadCompleteBillingIdentifiers_whenHydratingImportedClaims() {
        String hin = "00" + "1".repeat(252) + " ";
        String ohip = "00" + "2".repeat(252) + " ";
        String registration = "00" + "3".repeat(252) + " ";
        String specialty = "00" + "4".repeat(252) + " ";
        int id = -1901;
        em.createNativeQuery("INSERT INTO billing_on_cheader1 (id, header_id, hin) VALUES (?1, 1, ?2)")
                .setParameter(1, id).setParameter(2, hin).executeUpdate();
        em.createNativeQuery("INSERT INTO billing_on_filename (id, disk_id, providerno, providerohipno) "
                        + "VALUES (?1, 1, '000001', ?2)")
                .setParameter(1, id).setParameter(2, ohip).executeUpdate();
        em.createNativeQuery("INSERT INTO billing_on_header (id, disk_id, provider_reg_num, specialty) "
                        + "VALUES (?1, 1, ?2, ?3)")
                .setParameter(1, id).setParameter(2, registration).setParameter(3, specialty).executeUpdate();

        assertThat(em.find(BillingONCHeader1.class, id).getHin()).isEqualTo(hin);
        assertThat(em.find(BillingONFilename.class, id).getProviderOhipNo()).isEqualTo(ohip);
        BillingONHeader batch = em.find(BillingONHeader.class, id);
        assertThat(batch.getProviderRegNum()).isEqualTo(registration);
        assertThat(batch.getSpecialty()).isEqualTo(specialty);
    }
}
