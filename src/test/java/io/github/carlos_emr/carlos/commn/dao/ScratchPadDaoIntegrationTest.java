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

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ScratchPadDao} covering create, isScratchFilled, and findByProviderNo.
 *
 * <p>Migrated from legacy {@code ScratchPadDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ScratchPadDao
 */
@DisplayName("ScratchPad Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("admin")
@Transactional
public class ScratchPadDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ScratchPadDao dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Nested
    @DisplayName("saveIfCurrent")
    class SaveIfCurrent {
        private static final String PROVIDER_NO = "976151";

        @Test
        @Tag("create")
        @DisplayName("should save the first revision when the provider has no scratchpad")
        void shouldSaveFirstRevision_whenNoRevisionExists() {
            entityManager.persist(new Provider(PROVIDER_NO, "Test", "doctor", "F", "GP", "Owner"));
            entityManager.flush();

            assertThat(dao.findByProviderNo(PROVIDER_NO)).isNull();
            ScratchPadDao.SaveResult saved = dao.saveIfCurrent(PROVIDER_NO, 0, "First");

            assertThat(saved.conflict()).isFalse();
            assertThat(saved.version().getId()).isPositive();
            assertThat(dao.findByProviderNo(PROVIDER_NO).getText()).isEqualTo("First");
        }

        @Test
        @Tag("update")
        @DisplayName("should lock the latest active revision and reject a stale revision")
        void shouldLockLatestActiveRevision_whenExpectedIdIsStale() {
            entityManager.persist(new Provider(PROVIDER_NO, "Test", "doctor", "F", "GP", "Owner"));
            entityManager.flush();
            ScratchPad first = dao.saveIfCurrent(PROVIDER_NO, 0, "First").version();
            ScratchPad latest = dao.saveIfCurrent(PROVIDER_NO, first.getId(), "Second").version();
            ScratchPad inactive = dao.saveIfCurrent(PROVIDER_NO, latest.getId(), "Inactive").version();
            inactive.setStatus(false);
            entityManager.flush();
            entityManager.clear();

            ScratchPadDao.SaveResult stale = dao.saveIfCurrent(PROVIDER_NO, first.getId(), "Stale");

            assertThat(stale.conflict()).isTrue();
            assertThat(stale.version().getId()).isEqualTo(latest.getId());
            assertThat(entityManager.getLockMode(stale.version())).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
            assertThat(dao.findByProviderNo(PROVIDER_NO).getText()).isEqualTo("Second");
        }
    }

    @Nested
    @DisplayName("Create operations")
    class CreateOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist scratch pad with generated ID")
        void shouldPersistScratchPad_whenValidDataProvided() throws Exception {
            ScratchPad entity = new ScratchPad();
            EntityDataGenerator.generateTestDataForModelClass(entity);
            dao.persist(entity);

            assertThat(entity.getId()).isPositive();
        }
    }

    @Nested
    @DisplayName("isScratchFilled")
    class IsScratchFilled {

        @Test
        @Tag("read")
        @DisplayName("should return true when provider has scratch pad entry")
        void shouldReturnTrue_whenProviderHasScratchPad() throws Exception {
            String providerNo1 = "111";
            String providerNo2 = "222";

            ScratchPad sp1 = new ScratchPad();
            EntityDataGenerator.generateTestDataForModelClass(sp1);
            sp1.setProviderNo(providerNo1);
            dao.persist(sp1);

            ScratchPad sp2 = new ScratchPad();
            EntityDataGenerator.generateTestDataForModelClass(sp2);
            sp2.setProviderNo(providerNo2);
            dao.persist(sp2);

            boolean result = dao.isScratchFilled(providerNo1);

            assertThat(result).isTrue();
        }
    }

    @Nested
    @DisplayName("findByProviderNo")
    class FindByProviderNo {

        @Test
        @Tag("read")
        @DisplayName("should return scratch pad for the given provider")
        void shouldReturnScratchPad_whenProviderNoMatches() throws Exception {
            String providerNo1 = "111";
            String providerNo2 = "222";

            ScratchPad sp1 = new ScratchPad();
            EntityDataGenerator.generateTestDataForModelClass(sp1);
            sp1.setProviderNo(providerNo1);
            dao.persist(sp1);

            ScratchPad sp2 = new ScratchPad();
            EntityDataGenerator.generateTestDataForModelClass(sp2);
            sp2.setProviderNo(providerNo2);
            dao.persist(sp2);

            ScratchPad result = dao.findByProviderNo(providerNo1);

            assertThat(result).isEqualTo(sp1);
        }
    }
}
