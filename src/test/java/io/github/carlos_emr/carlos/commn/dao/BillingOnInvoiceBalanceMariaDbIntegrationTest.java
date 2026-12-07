/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("mariadb-native")
@Tag("flyway-schema")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_PROVINCE", matches = "on")
class BillingOnInvoiceBalanceMariaDbIntegrationTest extends CarlosTestBase {

    @PersistenceContext
    private EntityManager em;

    @Test
    void shouldPrintTheNetBalanceWithSeparatorsAfterCalculatingInCents() {
        em.createNativeQuery("insert into billing_on_cheader1 (header_id) values (1)").executeUpdate();
        int invoice = ((Number) em.createNativeQuery("select last_insert_id()").getSingleResult()).intValue();
        em.createNativeQuery("""
                insert into billing_on_item (ch1_id, fee, status) values
                (:invoice, 1200.75, 'O'), (:invoice, 299.50, 'O'), (:invoice, 350, 'D')
                """).setParameter("invoice", invoice).executeUpdate();
        EFormLoader.getInstance();
        DatabaseAP balance = EFormLoader.getAP("balance_owing");
        assertThat(balance).isNotNull();
        String sql = DatabaseAP.parserReplace("invoiceNo", Integer.toString(invoice), balance.getApSQL());
        assertThat(em.createNativeQuery(sql).getSingleResult()).isEqualTo("1,500.25");

        em.createNativeQuery("""
                insert into billing_on_ext (billing_no, key_val, value, status) values
                (:invoice, 'payment', '500', '1'), (:invoice, 'refund', '25', '1'),
                (:invoice, 'discount', '10.50', '1'), (:invoice, 'credit', '20.25', '1'),
                (:invoice, 'payment', '99', '0')
                """).setParameter("invoice", invoice).executeUpdate();
        // The active payment already reflects its refund. The discount reduces the amount due.
        assertThat(em.createNativeQuery(sql).getSingleResult()).isEqualTo("1,010.00");
    }
}
