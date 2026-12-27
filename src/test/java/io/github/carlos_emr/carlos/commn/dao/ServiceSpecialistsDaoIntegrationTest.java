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

import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ServiceSpecialistsDao} covering persist,
 * findByServiceId, and findSpecialists.
 *
 * <p>Note: {@code findSpecialists} joins with ProfessionalSpecialist, so
 * it requires ProfessionalSpecialist records. These tests verify the
 * findByServiceId method which does not require cross-entity joins.</p>
 *
 * <p>Migrated from legacy {@code ServiceSpecialistsDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ServiceSpecialistsDao
 */
@DisplayName("ServiceSpecialists Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class ServiceSpecialistsDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ServiceSpecialistsDao dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * Creates a ProfessionalSpecialist record with the given ID to satisfy FK constraints.
     */
    private void ensureSpecialistExists(int specId) {
        String sql = "INSERT INTO professionalSpecialists (specId, fName, lName, deleted, hideFromView) "
                + "VALUES (?, 'Test', 'Specialist', false, false) ON DUPLICATE KEY UPDATE "
                + "fName=VALUES(fName), lName=VALUES(lName), deleted=VALUES(deleted), hideFromView=VALUES(hideFromView)";
        entityManager.createNativeQuery(sql)
                .setParameter(1, specId)
                .executeUpdate();
        entityManager.flush();
    }

    /**
     * Creates a ConsultationServices record with the given ID to satisfy FK constraints
     * from serviceSpecialists.serviceId to consultationServices.serviceId.
     */
    private void ensureConsultationServiceExists(int serviceId) {
        String sql = "INSERT INTO consultationServices (serviceId, serviceDesc, active) VALUES (?, 'Test Service', '1') "
                + "ON DUPLICATE KEY UPDATE serviceDesc=VALUES(serviceDesc), active=VALUES(active)";
        entityManager.createNativeQuery(sql)
                .setParameter(1, serviceId)
                .executeUpdate();
        entityManager.flush();
    }

    private ServiceSpecialists createServiceSpecialist(int serviceId, int specId) {
        ensureConsultationServiceExists(serviceId);
        ensureSpecialistExists(specId);
        ServiceSpecialists entity = new ServiceSpecialists();
        entity.setId(new ServiceSpecialistsPK(serviceId, specId));
        dao.persist(entity);
        return entity;
    }

    @Test
    @DisplayName("should match literal percent, underscore and escape characters in fax searches")
    void shouldMatchLiteralMetacharacters_whenSearchingFaxRecipients() {
        createServiceSpecialist(3618, 36181);
        createServiceSpecialist(3618, 36182);
        ProfessionalSpecialist exact = entityManager.find(ProfessionalSpecialist.class, 36181);
        exact.setLastName("Review!_% Clinic");
        exact.setFaxNumber("6135550100");
        ProfessionalSpecialist other = entityManager.find(ProfessionalSpecialist.class, 36182);
        other.setLastName("Review!ABC Clinic");
        other.setFaxNumber("6135550101");
        entityManager.flush();
        assertThat(dao.searchSpecialistsWithService("Review!_%", 20))
                .extracting(row -> ((ProfessionalSpecialist) row[0]).getId()).containsExactly(36181);
    }

    @Test
    void shouldExcludeDeletedSpecialists_fromConsultationPickers() {
        createServiceSpecialist(3336, 33361);
        createServiceSpecialist(3336, 33362);
        entityManager.find(ProfessionalSpecialist.class, 33362).setDeleted(true);
        entityManager.flush();
        assertThat(dao.findSpecialists(3336))
                .extracting(row -> ((ProfessionalSpecialist) row[1]).getId()).containsExactly(33361);
        assertThat(dao.findAllSpecialistsWithService(null))
                .extracting(row -> ((ProfessionalSpecialist) row[1]).getId()).contains(33361).doesNotContain(33362);
    }

    @Test
    void shouldExcludeSpecialistsHiddenFromSearch_fromConsultationPickers() {
        createServiceSpecialist(3337, 33371);
        createServiceSpecialist(3337, 33372);
        entityManager.find(ProfessionalSpecialist.class, 33372).setHideFromView(true);
        entityManager.flush();
        assertThat(dao.findSpecialists(3337))
                .extracting(row -> ((ProfessionalSpecialist) row[1]).getId()).containsExactly(33371);
        assertThat(dao.findAllSpecialistsWithService(null))
                .extracting(row -> ((ProfessionalSpecialist) row[1]).getId()).contains(33371).doesNotContain(33372);
    }

    @Test
    void shouldLeaveOutRetiredServices_whenListingAllSpecialists() {
        createServiceSpecialist(3338, 33381);
        createServiceSpecialist(3339, 33381);
        createServiceSpecialist(3339, 33391);
        entityManager.find(ConsultationServices.class, 3339).setActive("02");
        entityManager.flush();
        assertThat(dao.findAllSpecialistsWithService(null))
                .filteredOn(row -> List.of(33381, 33391).contains(((ProfessionalSpecialist) row[1]).getId()))
                .extracting(row -> ((ConsultationServices) row[2]).getServiceId()).containsExactly(3338);
    }

    @Test
    void shouldKeepTheRetiredService_ofASavedRequest() {
        createServiceSpecialist(3338, 33381);
        createServiceSpecialist(3339, 33391);
        createServiceSpecialist(3339, 33392);
        createServiceSpecialist(3340, 33401);
        entityManager.find(ProfessionalSpecialist.class, 33392).setDeleted(true);
        entityManager.find(ConsultationServices.class, 3339).setActive("02");
        entityManager.find(ConsultationServices.class, 3340).setActive("02");
        entityManager.flush();
        assertThat(dao.findAllSpecialistsWithService(3339))
                .extracting(row -> ((ProfessionalSpecialist) row[1]).getId())
                .contains(33381, 33391).doesNotContain(33392, 33401);
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist service specialists with composite key")
        void shouldPersistServiceSpecialists_whenCompositeKeyProvided() {
            ServiceSpecialists entity = createServiceSpecialist(1, 100);

            assertThat(entity.getId()).isNotNull();
            assertThat(entity.getId().getServiceId()).isEqualTo(1);
            assertThat(entity.getId().getSpecId()).isEqualTo(100);
        }

        @Test
        @Tag("read")
        @DisplayName("should find service specialists by composite key")
        void shouldFindServiceSpecialists_whenCompositeKeyProvided() {
            ServiceSpecialistsPK key = new ServiceSpecialistsPK(2, 200);
            createServiceSpecialist(2, 200);

            ServiceSpecialists found = dao.find(key);

            assertThat(found).isNotNull();
            assertThat(found.getId().getServiceId()).isEqualTo(2);
            assertThat(found.getId().getSpecId()).isEqualTo(200);
        }
    }

    @Nested
    @DisplayName("findByServiceId")
    class FindByServiceId {

        @Test
        @Tag("query")
        @DisplayName("should return all specialists for matching service ID")
        void shouldReturnAllSpecialists_whenServiceIdMatches() {
            createServiceSpecialist(10, 301);
            createServiceSpecialist(10, 302);
            createServiceSpecialist(10, 303);
            createServiceSpecialist(20, 304);

            List<ServiceSpecialists> results = dao.findByServiceId(10);

            assertThat(results).hasSize(3);
            assertThat(results).allMatch(s -> s.getId().getServiceId().equals(10));
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no specialists for service ID")
        void shouldReturnEmptyList_whenNoSpecialistsForServiceId() {
            List<ServiceSpecialists> results = dao.findByServiceId(99999);

            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findSpecialists")
    class FindSpecialists {

        @Test
        @Tag("query")
        @DisplayName("should return specialists joined with service specialist mappings")
        void shouldReturnSpecialists_whenServiceSpecialistMappingsExist() {
            // Create service specialist mappings with corresponding ProfessionalSpecialist records
            // (parent records required by FK constraints)
            createServiceSpecialist(30, 901);
            createServiceSpecialist(30, 902);

            List<Object[]> results = dao.findSpecialists(30);

            // Join with ProfessionalSpecialist should return the mapped specialists
            assertThat(results).hasSize(2);
            for (Object[] row : results) {
                assertThat(row[0]).isInstanceOf(ServiceSpecialists.class);
                assertThat(row[1]).isInstanceOf(ProfessionalSpecialist.class);
            }
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list for non-existent service ID")
        void shouldReturnEmptyList_forNonExistentServiceId() {
            List<Object[]> results = dao.findSpecialists(99999);

            assertThat(results).isEmpty();
        }
    }
}
