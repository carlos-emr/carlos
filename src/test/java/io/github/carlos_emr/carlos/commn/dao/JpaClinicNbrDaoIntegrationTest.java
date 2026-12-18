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
import java.util.ArrayList;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA integration tests for {@link JpaClinicNbrDao} and {@link ClinicNbr}.
 *
 * @since 2026-12-18
 */
@DisplayName("JpaClinicNbrDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class JpaClinicNbrDaoIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private ClinicNbrDao clinicNbrDao;

    @Test
    void shouldAddFindOrderedAndSoftDeleteEntries() {
        int idB = clinicNbrDao.addEntry("  20  ", "  Second Clinic  ");
        int idA1 = clinicNbrDao.addEntry("10", "First Clinic");
        int idA2 = clinicNbrDao.addEntry("10", "First Clinic Tie");
        entityManager.flush();

        assertThat(idB).isPositive();
        assertThat(idA1).isPositive();
        assertThat(idA2).isPositive();

        ArrayList<ClinicNbr> active = clinicNbrDao.findAll();
        assertThat(active)
                .extracting(ClinicNbr::getId)
                .containsSubsequence(idA1, idA2, idB);

        ClinicNbr loadedB = clinicNbrDao.find(idB);
        assertThat(loadedB.getNbrValue()).isEqualTo("20");
        assertThat(loadedB.getNbrString()).isEqualTo("Second Clinic");
        assertThat(loadedB.getNbrStatus()).isEqualTo("A");

        Integer removedId = clinicNbrDao.removeEntry(idA1);
        entityManager.flush();
        assertThat(removedId).isEqualTo(idA1);
        assertThat(clinicNbrDao.find(idA1).getNbrStatus()).isEqualTo("D");
        assertThat(clinicNbrDao.findAll())
                .extracting(ClinicNbr::getId)
                .doesNotContain(idA1)
                .contains(idA2, idB);
    }

    @Test
    void shouldReturnZero_whenRemovingMissingOrNullId() {
        assertThat(clinicNbrDao.removeEntry(null)).isEqualTo(0);
        assertThat(clinicNbrDao.removeEntry(999_999_999)).isEqualTo(0);
    }
}
