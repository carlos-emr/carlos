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
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link ConsultRequestDao} covering referral
 * creation, demographic-based queries, status filtering, and specialist lookups.
 *
 * <p>Migrated from legacy {@code ConsultationRequestDaoTest} and
 * {@code ConsultRequestDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ConsultRequestDao
 */
@DisplayName("ConsultationRequest Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("consultation")
@Transactional
public class ConsultationRequestDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ConsultRequestDao consultRequestDao;

    @Autowired
    private ProfessionalSpecialistDao professionalSpecialistDao;

    @Autowired
    private ConsultationRequestDao consultationRequestDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final int DEMO_1 = 60001;
    private static final int DEMO_2 = 60002;

    private ProfessionalSpecialist createSpecialist(String firstName, String lastName) {
        ProfessionalSpecialist spec = new ProfessionalSpecialist();
        spec.setFirstName(firstName);
        spec.setLastName(lastName);
        spec.setSpecialtyType("Cardiology");
        spec.setReferralNo("REF-" + System.nanoTime());
        professionalSpecialistDao.persist(spec);
        return spec;
    }

    private ConsultationRequest createConsultRequest(int demographicNo, String status,
                                                      ProfessionalSpecialist specialist) {
        ConsultationRequest req = new ConsultationRequest();
        req.setDemographicId(demographicNo);
        req.setStatus(status);
        req.setReferralDate(new Date());
        req.setProviderNo("999998");
        req.setReasonForReferral("Test referral");
        req.setLastUpdateDate(new Date());
        if (specialist != null) {
            req.setProfessionalSpecialist(specialist);
        }
        consultRequestDao.persist(req);
        return req;
    }

    @Test
    void editLockReloadsThePersistedStatusEvenWhenTheFirstLevelCacheContainsTheOldRequest() {
        ConsultationRequest opened = createConsultRequest(DEMO_1, "1", null);
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE consultationRequests SET status='4' WHERE requestId=:id")
                .setParameter("id", opened.getId()).executeUpdate();
        assertThat(opened.getStatus()).isEqualTo("1");
        assertThat(consultationRequestDao.lockForEdit(opened.getId()).getStatus()).isEqualTo("4");
        assertThat(consultationRequestDao.lockForEdit(null)).isNull();
        assertThat(consultationRequestDao.lockForAttachmentSync(null)).isNull();
    }

    @Test
    @DisplayName("should store an edit that is still unwritten when the attachments of the same save lock the request")
    void shouldStoreUnwrittenEdit_whenAttachmentSyncLocksTheRequest() {
        Integer id = createConsultRequest(DEMO_1, "1", createSpecialist("FAKE-Edit", "FAKE-Specialist")).getId();
        entityManager.flush();
        entityManager.clear();
        Date followUp = java.sql.Date.valueOf("2027-01-09");

        // The order of an Update: lock and change the request, then lock it again for each attachment type.
        ConsultationRequest edited = consultationRequestDao.lockForEdit(id);
        edited.setFollowUpDate(followUp);
        edited.setReasonForReferral("FAKE changed reason");
        consultationRequestDao.merge(edited);
        ConsultationRequest first = consultationRequestDao.lockForAttachmentSync(id);
        assertThat(first.getReasonForReferral()).isEqualTo("FAKE changed reason");
        assertThat(first).isSameAs(edited);
        // What the save still changes after an attachment lock belongs to it as well.
        edited.setStatus("2");
        assertThat(consultationRequestDao.lockForAttachmentSync(id)).isSameAs(edited);

        entityManager.flush();
        entityManager.clear();
        ConsultationRequest stored = entityManager.find(ConsultationRequest.class, id);
        assertThat(stored.getFollowUpDate()).isEqualTo(followUp);
        assertThat(stored.getReasonForReferral()).isEqualTo("FAKE changed reason");
        assertThat(stored.getStatus()).isEqualTo("2");
    }

    @Test
    @DisplayName("should lock only consultationRequests without joining specialist or contact tables")
    void shouldLockOnlyConsultationRequestRow_whenLockingForEditOrAttachmentSync() {
        List<String> statements = new ArrayList<>();
        StatementInspector inspector = sql -> {
            statements.add(sql);
            return sql;
        };
        try (Session session = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).withOptions()
                .statementInspector(inspector).openSession()) {
            ConsultationRequestDaoImpl dao = new ConsultationRequestDaoImpl();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            session.beginTransaction();

            ProfessionalSpecialist specialist = new ProfessionalSpecialist();
            specialist.setFirstName("FAKE-Lock");
            specialist.setLastName("FAKE-Specialist");
            specialist.setSpecialtyType("Cardiology");
            specialist.setReferralNo("REF-" + System.nanoTime());
            session.persist(specialist);

            // Preload a request in the same transaction's L1 cache and verify both lock methods emit root-only FOR UPDATE.
            ConsultationRequest seeded = new ConsultationRequest();
            seeded.setDemographicId(DEMO_1);
            seeded.setStatus("1");
            seeded.setReferralDate(new Date());
            seeded.setProviderNo("999998");
            seeded.setReasonForReferral("FAKE lock SQL test");
            seeded.setLastUpdateDate(new Date());
            seeded.setProfessionalSpecialist(specialist);
            session.persist(seeded);
            session.flush();
            session.createNativeMutationQuery("UPDATE consultationRequests SET status='4' WHERE requestId=:id")
                    .setParameter("id", seeded.getId()).executeUpdate();

            statements.clear();
            ConsultationRequest edited = dao.lockForEdit(seeded.getId());
            assertThat(edited).isNotNull();
            assertThat(edited.getStatus()).isEqualTo("4");
            assertOnlyRootTableLocked(statements);

            statements.clear();
            ConsultationRequest synced = dao.lockForAttachmentSync(seeded.getId());
            assertThat(synced).isNotNull();
            assertThat(synced.getStatus()).isEqualTo("4");
            assertOnlyRootTableLocked(statements);

            session.getTransaction().rollback();
        }
    }

    private static void assertOnlyRootTableLocked(List<String> statements) {
        List<String> lockingReads = statements.stream()
                .map(sql -> sql.toLowerCase(Locale.ROOT))
                .filter(sql -> sql.contains("for update"))
                .toList();
        assertThat(lockingReads).hasSize(1);
        String sql = lockingReads.get(0);
        int fromIndex = sql.indexOf("from ");
        assertThat(fromIndex).isPositive();
        String fromClause = sql.substring(fromIndex);
        assertThat(fromClause)
                .contains("from consultationrequests")
                .doesNotContain("join")
                .doesNotContain("professionalspecialists")
                .doesNotContain("demographiccontact");
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @DisplayName("should open a legacy request with a nullable booking flag without rewriting it")
        void shouldReadLegacyBookingFlag_whenDatabaseValueIsNull() {
            ConsultationRequest saved = createConsultRequest(DEMO_1, "1", null);
            entityManager.flush();
            entityManager.createNativeQuery("UPDATE consultationRequests SET patientWillBook=NULL WHERE requestId=:id")
                    .setParameter("id", saved.getId()).executeUpdate();
            entityManager.clear();

            ConsultationRequest found = consultRequestDao.find(saved.getId());
            assertThat(found.isPatientWillBook()).isFalse();
            entityManager.flush();
            assertThat(entityManager.createNativeQuery("SELECT patientWillBook FROM consultationRequests WHERE requestId=:id")
                    .setParameter("id", saved.getId()).getSingleResult()).isNull();

            found.setPatientWillBook(true);
            entityManager.flush();
            entityManager.clear();
            assertThat(consultRequestDao.find(saved.getId()).isPatientWillBook()).isTrue();
        }

        @Test
        @Tag("create")
        @DisplayName("should persist consultation request with generated ID")
        void shouldPersistConsultRequest_whenValidDataProvided() {
            ConsultationRequest req = createConsultRequest(DEMO_1, "1", null);
            assertThat(req.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find consultation request by ID")
        void shouldFindConsultRequest_whenValidIdProvided() {
            ConsultationRequest saved = createConsultRequest(DEMO_1, "1", null);
            ConsultationRequest found = consultRequestDao.find(saved.getId());
            assertThat(found).isNotNull();
            assertThat(found.getDemographicId()).isEqualTo(DEMO_1);
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        private ProfessionalSpecialist specialist;

        @BeforeEach
        void setUp() {
            specialist = createSpecialist("Dr. Heart", "Specialist");
            createConsultRequest(DEMO_1, "1", specialist);
            createConsultRequest(DEMO_1, "2", specialist);
            createConsultRequest(DEMO_2, "1", null);
        }

        @Test
        @Tag("query")
        @DisplayName("should count all consultation requests")
        void shouldCountAllRequests() {
            long count = consultRequestDao.getCountAll();
            assertThat(count).isGreaterThanOrEqualTo(3);
        }

        @Test
        @Tag("query")
        @DisplayName("should find all requests with pagination")
        void shouldFindAllRequests_withPagination() {
            List<ConsultationRequest> results = consultRequestDao.findAll(0, 2);
            assertThat(results).hasSize(2);
        }
    }

    @Nested
    @DisplayName("Overdue referral counts")
    class OverdueReferralCounts {

        private static final String TEAM = "OverdueCountTeam";

        private void createReferral(String status, String sendTo) {
            ConsultationRequest req = createConsultRequest(DEMO_1, status, null);
            req.setSendTo(sendTo);
            req.setReferralDate(new Date(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000));
            consultRequestDao.merge(req);
        }

        @Test
        @Tag("query")
        @DisplayName("should count referrals with no status as not completed")
        void shouldCountNullStatusReferrals_asNotCompleted() {
            Date cutoff = new Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000);
            int before = consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(cutoff);

            createReferral(null, TEAM);
            createReferral("1", TEAM);
            createReferral("4", TEAM);
            createReferral(null, "OtherTeam");
            entityManager.flush();

            assertThat(consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(cutoff))
                    .isEqualTo(before + 3);
            assertThat(consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(cutoff, TEAM))
                    .isEqualTo(2);
        }
    }
}
