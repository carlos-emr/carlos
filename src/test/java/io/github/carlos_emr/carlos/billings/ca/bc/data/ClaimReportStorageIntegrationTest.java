/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.entities.WCB;
import java.sql.Date;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** A claim report that a form appends in its own transaction. */
@Tag("integration")
@Tag("dao")
@Tag("create")
@DisplayName("Storage of claim reports")
class ClaimReportStorageIntegrationTest {
    @Test
    void shouldStoreReportOnce_withBothDatesAndTheTransactionOfItsCaller() {
        var config = new Configuration().addAnnotatedClass(WCB.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:claimReportStorage;MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (var factory = config.buildSessionFactory(); var session = factory.openSession()) {
            var dao = new BillingmasterDAO();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            var transaction = session.beginTransaction();

            var report = new WCB();
            report.setDemographic_no(42);
            report.setW_empname("FAKE Employer");
            assertThatThrownBy(() -> dao.appendReport(report)).isInstanceOf(IllegalArgumentException.class);
            report.setW_servicedate(Date.valueOf("2024-03-01"));
            assertThatThrownBy(() -> dao.appendReport(report)).isInstanceOf(IllegalArgumentException.class);
            assertThat(report.getW_doi()).as("no date is invented").isNull();

            report.setW_doi(Date.valueOf("2024-02-29"));
            int id = dao.appendReport(report);
            assertThat(id).isPositive();
            assertThatThrownBy(() -> dao.appendReport(report)).as("a stored report").isInstanceOf(IllegalArgumentException.class);
            session.flush();
            session.clear();
            var stored = session.find(WCB.class, id);
            assertThat(stored.getW_empname()).isEqualTo("FAKE Employer");
            assertThat(new Date(stored.getW_doi().getTime())).hasToString("2024-02-29");
            assertThat(new Date(stored.getW_servicedate().getTime())).hasToString("2024-03-01");

            transaction.rollback();
            session.clear();
            assertThat(session.find(WCB.class, id)).isNull();
        }
    }
}
