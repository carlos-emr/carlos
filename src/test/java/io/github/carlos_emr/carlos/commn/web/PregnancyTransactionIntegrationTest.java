/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.service.PregnancyEpisodeService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Actual Hibernate rows, Spring JPA transactions and database locks behind the page servlet; only authentication
 * and the network are substituted. Like FrmDataShortcutLatestIntegrationTest,
 * this intentionally uses a self-contained isolated harness instead of the full CarlosTestBase
 * application context: each database is unique and destroyed when its factory closes. The production spring_jpa.xml
 * likewise binds its JpaTransactionManager to the primary entityManagerFactory. */
@Tag("integration")
class PregnancyTransactionIntegrationTest {
    /** The browser is sent on to the list. */
    private static final int SAVED = 302;
    private static final int FAILED = 500;

    private static EntityManagerFactory factory;
    private static JpaTransactionManager transactions;
    private static PageServletFixture pages;
    private int patient;
    private int other;

    @BeforeAll static void openDatabase() {
        factory = new Configuration().addAnnotatedClass(Demographic.class).addAnnotatedClass(Episode.class)
                .addAnnotatedClass(io.github.carlos_emr.carlos.commn.model.Provider.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:pregnancy_" + UUID.randomUUID() + ";MODE=MySQL;LOCK_TIMEOUT=10000")
                .setProperty("hibernate.connection.username", "sa")
                .setProperty("hibernate.connection.password", "")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();
        transactions = new JpaTransactionManager(factory);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        pages = PageServletFixture.with(PregnancyController.class, () -> new PregnancyController(
                new PregnancyEpisodeService(mock(EpisodeDao.class), transactions, factory), security));
    }

    @AfterAll static void closeDatabase() {
        if (pages != null) pages.close();
        if (factory != null) factory.close();
    }

    @BeforeEach void seedOwnedPatients() {
        write(em -> {
            em.createNativeQuery("ALTER TABLE Episode DROP CONSTRAINT IF EXISTS pregnancy_failure").executeUpdate();
            em.createQuery("DELETE FROM Episode").executeUpdate();
            em.createNativeQuery("DELETE FROM demographic_merged").executeUpdate();
            em.createNativeQuery("DELETE FROM demographic").executeUpdate();
            // Use real mapped columns but no entity getters: gender/pronoun remain NULL,
            // detecting accidental Demographic hydration during the pregnancy row lock.
            for (String name : List.of("Synthetic A", "Synthetic B")) {
                em.createNativeQuery("INSERT INTO demographic (first_name,last_name,sex,year_of_birth,month_of_birth,date_of_birth,patient_status) "
                        + "VALUES (:name,'Pregnancy fixture','F','1980','01','02','AC')")
                        .setParameter("name", name).executeUpdate();
            }
            patient = ((Number) em.createNativeQuery("SELECT demographic_no FROM demographic WHERE first_name='Synthetic A'").getSingleResult()).intValue();
            other = ((Number) em.createNativeQuery("SELECT demographic_no FROM demographic WHERE first_name='Synthetic B'").getSingleResult()).intValue();
            return null;
        });
    }

    private static <T> T write(Function<EntityManager, T> action) {
        return new TransactionTemplate(transactions).execute(tx -> action.apply(
                EntityManagerFactoryUtils.getTransactionalEntityManager(factory)));
    }

    private int submit(String operation, int patientId, Integer episodeId, String notes) throws Exception {
        return submit(operation, patientId, episodeId, notes, new MockHttpSession(), null);
    }

    private int submit(String operation, int patientId, Integer episodeId, String notes,
                       MockHttpSession session, String token) throws Exception {
        MockHttpServletRequest request = pages.request("POST",
                "create".equals(operation) ? "/PregnancyCreate" : "/PregnancyComplete");
        PageServletFixture.signIn(session);
        request.setSession(session);
        if (token != null) request.setParameter(FormSubmissionGuard.PARAMETER, token);
        request.setParameter("demographicNo", Integer.toString(patientId));
        request.setParameter("code", "72892002");
        request.setParameter("startDate", "2026-01-02");
        request.setParameter("endDate", "2026-02-03");
        request.setParameter("notes", notes);
        if (episodeId != null) request.setParameter("episodeId", episodeId.toString());
        List<?> patientsBefore = patientRows();
        try {
            MockHttpServletResponse response = pages.send(request);
            if (response.getStatus() == SAVED) {
                assertThat(response.getRedirectedUrl())
                        .isEqualTo("/carlos/Pregnancy?demographicNo=" + patientId + "&saved=true");
            } else {
                assertThat(response.getRedirectedUrl()).isNull();
                assertThat(response.getForwardedUrl()).isIn(null, "/WEB-INF/jsp/common/formSubmissionRefused.jsp",
                        response.getStatus() == FAILED ? "/WEB-INF/jsp/error/errorpage.jsp" : null);
            }
            return response.getStatus();
        } finally {
            assertThat(patientRows()).usingRecursiveComparison().isEqualTo(patientsBefore);
        }
    }

    private static void assertRefusedByTheDatabase(Callable<Integer> save) throws Exception {
        try (LogCapture incidents = LogCapture.forLogger("io.github.carlos_emr.carlos.app.mvc.IncidentLog")) {
            assertThat(save.call()).isEqualTo(FAILED);
            assertThat(incidents.messages()).singleElement().asString()
                    .contains("org.h2.jdbc.JdbcSQLIntegrityConstraintViolationException");
        }
    }

    private static List<?> patientRows() {
        return write(em -> em.createNativeQuery("SELECT * FROM demographic ORDER BY demographic_no").getResultList());
    }

    private List<Episode> rows() {
        return write(em -> em.createQuery("SELECT e FROM Episode e ORDER BY e.id", Episode.class).getResultList());
    }

    @Test void shouldPersistLifecycle_whenRealJpaTransactionCommits() throws Exception {
        assertThat(submit("create", patient, null, "Original <literal> & ' notes")).isEqualTo(SAVED);
        Episode saved = rows().get(0);
        assertThat(saved.getDemographicNo()).isEqualTo(patient);
        assertThat(saved.getStatus()).isEqualTo("Current");
        assertThat(saved.getLastUpdateUser()).isEqualTo("999998");
        assertThat(saved.getStartDateStr()).isEqualTo("2026-01-02");
        assertThat(submit("complete", patient, saved.getId(), "Completed")).isEqualTo(SAVED);
        Episode complete = rows().get(0);
        assertThat(complete.getStatus()).isEqualTo("Complete");
        assertThat(complete.getEndDateStr()).isEqualTo("2026-02-03");
        assertThat(complete.getNotes()).isEqualTo("Completed");
        assertThat(complete.getLastUpdateTime()).isNotNull();
    }

    @Test void shouldRollBackAndPermitRetry_whenCompletionFlushFails() throws Exception {
        submit("create", patient, null, "Original");
        Episode before = rows().get(0);
        write(em -> em.createNativeQuery("ALTER TABLE Episode ADD CONSTRAINT pregnancy_failure CHECK (notes <> 'fail')").executeUpdate());
        assertRefusedByTheDatabase(() -> submit("complete", patient, before.getId(), "fail"));
        Episode after = rows().get(0);
        assertThat(after).usingRecursiveComparison().ignoringFields("formatter").isEqualTo(before);
        assertThat(submit("complete", patient, before.getId(), "Retry")).isEqualTo(SAVED);
        assertThat(rows().get(0).getNotes()).isEqualTo("Retry");
    }

    @Test void shouldLeaveNoEpisodeAndPermitRetry_whenCreateFlushFails() throws Exception {
        write(em -> em.createNativeQuery("ALTER TABLE Episode ADD CONSTRAINT pregnancy_failure CHECK (notes <> 'fail')").executeUpdate());
        assertRefusedByTheDatabase(() -> submit("create", patient, null, "fail"));
        assertThat(rows()).isEmpty();
        assertThat(submit("create", patient, null, "Retry")).isEqualTo(SAVED);
        assertThat(rows()).hasSize(1);
    }

    @Test void shouldKeepOneCurrentEpisode_whenConcurrentCreatesRace() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Integer> submit = () -> { start.await(10, TimeUnit.SECONDS); return submit("create", patient, null, "Concurrent"); };
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(submit);
            var second = executor.submit(submit);
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(SAVED, 409);
            assertThat(rows()).hasSize(1);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test void shouldPreserveOtherPatient_whenEpisodeIdIsForged() throws Exception {
        submit("create", other, null, "Other patient");
        Episode before = rows().get(0);
        assertThat(submit("complete", patient, before.getId(), "Tampered")).isEqualTo(404);
        assertThat(rows().get(0)).usingRecursiveComparison().ignoringFields("formatter").isEqualTo(before);
    }

    @Test void shouldPreserveCompletion_whenOldPostReplayed() throws Exception {
        submit("create", patient, null, "Original");
        int id = rows().get(0).getId();
        submit("complete", patient, id, "Final");
        Episode before = rows().get(0);
        assertThat(submit("complete", patient, id, "Overwrite")).isEqualTo(409);
        assertThat(rows().get(0)).usingRecursiveComparison().ignoringFields("formatter").isEqualTo(before);
    }

    @Test void shouldKeepOneEpisode_whenCreateReplayedAfterCompletion() throws Exception {
        var session = new MockHttpSession();
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PREGNANCY_CREATE, Integer.toString(patient));
        assertThat(submit("create", patient, null, "Original", session, token)).isEqualTo(SAVED);
        int id = rows().get(0).getId();
        submit("complete", patient, id, "Final");
        Episode before = rows().get(0);
        assertThat(submit("create", patient, null, "Replayed", session, token)).isEqualTo(SAVED);
        assertThat(rows()).hasSize(1);
        assertThat(rows().get(0)).usingRecursiveComparison().ignoringFields("formatter").isEqualTo(before);
        String intentional = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PREGNANCY_CREATE, Integer.toString(patient));
        assertThat(submit("create", patient, null, "Later pregnancy", session, intentional)).isEqualTo(SAVED);
        assertThat(rows()).hasSize(2);
    }

    @Test void shouldReleaseCreateToken_whenStorageTransactionRollsBack() throws Exception {
        var session = new MockHttpSession();
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PREGNANCY_CREATE, Integer.toString(patient));
        write(em -> em.createNativeQuery("ALTER TABLE Episode ADD CONSTRAINT pregnancy_failure CHECK (notes <> 'fail')").executeUpdate());
        assertRefusedByTheDatabase(() -> submit("create", patient, null, "fail", session, token));
        assertThat(rows()).isEmpty();
        assertThat(submit("create", patient, null, "Retry", session, token)).isEqualTo(SAVED);
        assertThat(rows()).hasSize(1);
    }

    @Test void shouldReturnSameHistory_whenGuardedCreatesRace() throws Exception {
        var session = new MockHttpSession();
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PREGNANCY_CREATE, Integer.toString(patient));
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Integer> create = () -> {
            start.await(10, TimeUnit.SECONDS);
            return submit("create", patient, null, "Concurrent guarded", session, token);
        };
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(create);
            var second = executor.submit(create);
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))).containsExactly(SAVED, SAVED);
            assertThat(rows()).hasSize(1);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
