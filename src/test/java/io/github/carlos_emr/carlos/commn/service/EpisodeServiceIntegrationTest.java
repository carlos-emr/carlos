/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.commn.dao.EpisodeDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;

/**
 * An episode that is saved on its own page, while a colleague writes the notes of the same pregnancy.
 *
 * @since 2026-12-31
 */
@DisplayName("Saving an episode that a pregnancy uses as well")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = EpisodeServiceIntegrationTest.Config.class)
@Tag("integration")
class EpisodeServiceIntegrationTest {

    private static final int PATIENT = 8850;
    private static final EpisodeService.Entry NEW = new EpisodeService.Entry("FAKE pregnancy", "72892002", "SnomedCore",
            "Current", LocalDate.of(2026, 1, 2), null);
    private static final EpisodeService.Entry COMPLETE = new EpisodeService.Entry("FAKE pregnancy", "72892002",
            "SnomedCore", "Complete", LocalDate.of(2026, 1, 2), LocalDate.of(2026, 2, 3));

    @Autowired private EpisodeService service;
    @Autowired private InterruptedEpisodes episodes;
    @Autowired private JdbcTemplate jdbc;

    private int storedPregnancy() {
        service.save(PATIENT, null, NEW, "999998");
        int id = jdbc.queryForObject("SELECT MAX(id) FROM Episode", Integer.class);
        jdbc.update("UPDATE Episode SET notes = 'FAKE notes' WHERE id = ?", id);
        return id;
    }

    private void assertStored(int id, String notes) {
        assertThat(jdbc.queryForMap("SELECT * FROM Episode WHERE id = ?", id)).containsEntry("status", "Complete")
                .containsEntry("notes", notes).containsEntry("lastUpdateUser", "999997");
    }

    @Test
    void shouldKeepTheNotes_whenTheEpisodeIsSaved() {
        int id = storedPregnancy();

        service.save(PATIENT, id, COMPLETE, "999997");

        assertStored(id, "FAKE notes");
    }

    @Test
    void shouldKeepTheNotesOfAColleague_whenBothSaveAtTheSameTime() throws Exception {
        int id = storedPregnancy();
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<Integer>> writing = new AtomicReference<>();
            episodes.beforeWriting(() -> {
                writing.set(colleague.submit(() ->
                        jdbc.update("UPDATE Episode SET notes = 'FAKE later notes' WHERE id = ?", id)));
                try {
                    writing.get().get(1, TimeUnit.SECONDS);
                } catch (TimeoutException _) {
                    // The colleague waits until the episode is saved.
                } catch (InterruptedException | ExecutionException failure) {
                    throw new IllegalStateException(failure);
                }
            });

            service.save(PATIENT, id, COMPLETE, "999997");
            assertThat(writing.get().get(20, TimeUnit.SECONDS)).isOne();
        } finally {
            episodes.beforeWriting(() -> { });
        }

        assertStored(id, "FAKE later notes");
    }

    /** Lets something happen after an episode was read and before it is written. */
    static class InterruptedEpisodes extends EpisodeDaoImpl {
        private Runnable beforeWriting = () -> { };

        public void beforeWriting(Runnable action) {
            beforeWriting = action;
        }

        @Override
        public void merge(AbstractModel<?> episode) {
            beforeWriting.run();
            super.merge(episode);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("episodes");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Episode.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        InterruptedEpisodes episodeDao() {
            return new InterruptedEpisodes();
        }

        @Bean
        EpisodeService episodeService(InterruptedEpisodes episodes) {
            return new EpisodeService(episodes);
        }
    }
}
