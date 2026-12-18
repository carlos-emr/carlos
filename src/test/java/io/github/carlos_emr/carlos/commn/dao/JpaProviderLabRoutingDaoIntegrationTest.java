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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA integration tests for {@link JpaProviderLabRoutingDao}.
 *
 * @since 2026-12-18
 */
@DisplayName("JpaProviderLabRoutingDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class JpaProviderLabRoutingDaoIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private ProviderLabRoutingDao dao;

    @Test
    void shouldAcquireLockFindForUpdateAndTransitionNewRowsAtomically() {
        entityManager.createNativeQuery(
                        "CREATE TABLE IF NOT EXISTS providerLabRoutingLock ("
                                + "lab_no INT NOT NULL PRIMARY KEY, "
                                + "lastUpdateUser VARCHAR(100) NOT NULL DEFAULT 'system', "
                                + "lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)")
                .executeUpdate();

        dao.lockRoutingReport(7001);
        dao.lockRoutingReport(7001);

        ProviderLabRoutingModel rowN = new ProviderLabRoutingModel("999001", 7001, "N", "initial", new Date(), "HL7");
        ProviderLabRoutingModel rowA = new ProviderLabRoutingModel("999001", 7001, "A", "done", new Date(), "HL7");
        dao.persist(rowN);
        dao.persist(rowA);
        entityManager.flush();

        List<ProviderLabRoutingModel> locked = dao.findRoutingForUpdate(7001, "HL7", "999001");
        assertThat(locked).hasSize(2);

        assertThat(dao.transitionNewRoutingRows(7001, "HL7", "999001", 'N')).isZero();
        assertThat(dao.transitionNewRoutingRows(7001, "HL7", "999001", 'A')).isEqualTo(1);
        assertThat(dao.transitionNewRoutingRows(7001, "HL7", "999001", 'F')).isZero();

        entityManager.clear();
        assertThat(dao.findByStatusANDLabNoType(7001, "HL7", "A")).hasSize(2);
    }

    @Test
    void shouldExecuteRoutingFindersAndBulkStatusReset() {
        ProviderLabRoutingModel docRow = new ProviderLabRoutingModel("999002", 8001, "A", "note", new Date(), "DOC");
        ProviderLabRoutingModel hl7Row = new ProviderLabRoutingModel("999002", 8001, "N", "lab", new Date(), "HL7");
        dao.persist(docRow);
        dao.persist(hl7Row);
        entityManager.flush();

        assertThat(dao.getProviderLabRoutingDocuments(8001)).hasSize(1);
        assertThat(dao.getProviderLabRoutingForLabProviderType(8001, "999002", "DOC")).hasSize(1);
        assertThat(dao.getProviderLabRoutingForLabAndType(8001, "DOC")).isEmpty();
        assertThat(dao.getProviderLabRoutingForLabAndType(8001, "HL7")).hasSize(1);
        assertThat(dao.findAllLabRoutingByIdandType(8001, "DOC")).hasSize(1);
        assertThat(dao.findByLabNoIncludingPotentialDuplicates(8001)).hasSize(2);
        assertThat(dao.findByLabNoAndLabType(8001, "DOC")).isNotNull();
        assertThat(dao.findByProviderNo("999002", "N")).hasSize(1);
        assertThat(dao.findByLabNoTypeAndStatus(8001, "HL7", "N")).hasSize(1);
        assertThat(dao.findByLabNoAndLabTypeAndProviderNo(8001, "HL7", "999002")).hasSize(1);

        dao.updateStatus(8001, "DOC");
        entityManager.clear();
        assertThat(dao.getProviderLabRoutingForLabAndType(8001, "DOC")).hasSize(1);
    }
}
