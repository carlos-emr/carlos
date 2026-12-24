/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.FrmLabReqPreSet;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@Tag("integration")
@Tag("form")
class FrmLabReqPreSetDaoIntegrationTest {
    @Test
    void shouldReadOnlyActiveRowsInIdOrder_andPreserveLegacyPropertiesContract() throws Exception {
        String url = "jdbc:h2:mem:presets-" + UUID.randomUUID() + ";MODE=MySQL";
        try (var connection = DriverManager.getConnection(url);
             var sql = connection.createStatement()) {
            sql.execute("""
                    CREATE TABLE frm_labreq_preset (
                        preset_id INTEGER PRIMARY KEY AUTO_INCREMENT,
                        lab_type VARCHAR(50) NOT NULL, prop_name VARCHAR(50) NOT NULL,
                        prop_value VARCHAR(255) NOT NULL, status INTEGER NOT NULL)
                    """);
            sql.execute("""
                    INSERT INTO frm_labreq_preset VALUES
                        (7, 'Local', 'o_otherTests1', 'second', 1),
                        (6, 'Local', 'o_otherTests1', 'first', 1),
                        (8, 'Local', 'o_otherTests1', 'retired', 0),
                        (9, 'Different', 'b_glucose', 'checked', 1),
                        (2, 'Local', 'h_cbc', 'checked', 1)
                    """);
            try (var factory = new Configuration().addAnnotatedClass(FrmLabReqPreSet.class)
                    .setProperty("hibernate.connection.url", url)
                    .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                    .setProperty("hibernate.hbm2ddl.auto", "validate")
                    .buildSessionFactory();
                 var em = factory.createEntityManager()) {
                var dao = new FrmLabReqPreSetDaoImpl();
                dao.entityManager = em;
                assertThat(dao.findActiveByLabType("Local"))
                        .extracting(FrmLabReqPreSet::getId, FrmLabReqPreSet::getPropertyValue)
                        .containsExactly(tuple(2, "checked"), tuple(6, "first"), tuple(7, "second"));
                assertThat(dao.findActiveByLabType("Missing")).isEmpty();
                var initial = new Properties();
                initial.setProperty("aci", "  Note  ");
                assertThat(dao.fillPropertiesByLabType("Local", initial)).isSameAs(initial)
                        .hasSize(3).containsEntry("aci", "  Note  ").containsEntry("h_cbc", "checked")
                        .containsEntry("o_otherTests1", "second");
                assertThat(dao.findActiveByLabType("Local")).hasSize(3);
            }
        }
    }
}
