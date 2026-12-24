/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * H2 integration tests for {@link ClinicNbr} and {@link ClinicNbrJpaDao}.
 *
 * @since 2026-12-19
 */
@DisplayName("ClinicNbrJpaDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
class ClinicNbrJpaDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ClinicNbrDao clinicNbrDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    void shouldAddFindOrderedActiveAndNullStatusAndSoftDelete_whenClinicNbrLifecycleExecuted() {
        assertThat(clinicNbrDao).isInstanceOf(ClinicNbrJpaDao.class);

        int idB = clinicNbrDao.addEntry("  2000  ", "  Clinic Beta  ");
        int idA2 = clinicNbrDao.addEntry("1000", "Clinic Alpha Second");
        int idA1 = clinicNbrDao.addEntry("1000", "   ");

        assertThat(idB).isPositive();
        assertThat(idA2).isPositive();
        assertThat(idA1).isPositive();

        // Persist a row with NULL nbr_status to verify NULL status rows remain included.
        ClinicNbr nullStatusRow = new ClinicNbr("1500", "Legacy Null Status");
        nullStatusRow.setNbrStatus(null);
        entityManager.persist(nullStatusRow);
        entityManager.flush();

        // Soft-delete idB and ensure it is excluded from findAll().
        Integer removed = clinicNbrDao.removeEntry(idB);
        assertThat(removed).isEqualTo(idB);
        assertThat(clinicNbrDao.removeEntry(999_999)).isEqualTo(0);
        assertThat(clinicNbrDao.addEntry("   ", "Blank value")).isZero();

        entityManager.clear();

        ArrayList<ClinicNbr> active = clinicNbrDao.findAll();
        assertThat(active)
                .extracting(ClinicNbr::getId)
                .doesNotContain(idB)
                .containsSubsequence(idA2, idA1, nullStatusRow.getId());

        ClinicNbr reloadedA1 = entityManager.find(ClinicNbr.class, idA1);
        assertThat(reloadedA1.getNbrValue()).isEqualTo("1000");
        assertThat(reloadedA1.getNbrString()).isNull();
        assertThat(reloadedA1.getNbrStatus()).isEqualTo(ClinicNbr.STATUS_ACTIVE);

        ClinicNbr reloadedB = entityManager.find(ClinicNbr.class, idB);
        assertThat(reloadedB.getNbrStatus()).isEqualTo(ClinicNbr.STATUS_DELETED);
    }
}
