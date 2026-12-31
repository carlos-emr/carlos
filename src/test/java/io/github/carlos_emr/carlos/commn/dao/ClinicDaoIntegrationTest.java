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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link ClinicDAO} covering full method coverage
 * matching the legacy {@code ClinicDAOTest}.
 *
 * <p>Tests cover persist (create) and getClinic operations.</p>
 *
 * @since 2026-03-07
 * @see ClinicDAO
 */
@DisplayName("Clinic Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class ClinicDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ClinicDAO dao;

    @Test
    @Tag("create")
    @DisplayName("should persist entity and assign generated ID")
    void shouldPersistEntity_withGeneratedId() throws Exception {
        Clinic entity = new Clinic();
        EntityDataGenerator.generateTestDataForModelClass(entity);
        dao.persist(entity);

        assertThat(entity.getId()).isPositive();
    }

    @Test
    @Tag("read")
    @DisplayName("should return first clinic when getClinic called")
    void shouldReturnFirstClinic_whenGetClinicCalled() throws Exception {
        Clinic clinic1 = new Clinic();
        EntityDataGenerator.generateTestDataForModelClass(clinic1);
        dao.persist(clinic1);

        Clinic clinic2 = new Clinic();
        EntityDataGenerator.generateTestDataForModelClass(clinic2);
        dao.persist(clinic2);

        Clinic clinic3 = new Clinic();
        EntityDataGenerator.generateTestDataForModelClass(clinic3);
        dao.persist(clinic3);

        Clinic expectedResult = clinic1;
        Clinic result = dao.getClinic();

        assertThat(result).isEqualTo(expectedResult);
    }

    @Test
    @Tag("read")
    @DisplayName("should return the same clinic for a change as for reading")
    void shouldReturnTheSameClinic_forUpdate() throws Exception {
        assertThat(dao.getClinicForUpdate()).isNull();
        for (int i = 0; i < 2; i++) {
            Clinic clinic = new Clinic();
            EntityDataGenerator.generateTestDataForModelClass(clinic);
            dao.persist(clinic);
        }

        assertThat(dao.getClinicForUpdate().getId()).isEqualTo(dao.getClinic().getId());
    }
}
