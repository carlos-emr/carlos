/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.immunization.service;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister.Outcome;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two users store the schedule of one FAKE patient at the same time, each in a transaction of its own.
 *
 * <p>It shows most on MariaDB with {@code innodb_snapshot_isolation=ON}, the default of 11.8: there a locking read
 * fails with error 1020 when the row has changed since the first read of a REPEATABLE READ transaction. It runs on H2
 * unless {@code CARLOS_TEST_MARIADB_DAO=true}.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ImmunizationScheduleOverlapMariaDbIntegrationTest.Config.class)
@Tag("integration")
@Tag("prevention")
@Tag("mariadb-native")
class ImmunizationScheduleOverlapMariaDbIntegrationTest {

    private static final String SCHEDULE = "<immunizations><immunizationSet name=\"FAKE set\"><rowList>"
            + "<row name=\"FAKE vaccine\"><cell index=\"1\"/></row></rowList></immunizationSet></immunizations>";
    private static final String LOT = "tdSet0_Row0_Col1_lot";

    @Autowired
    private ImmunizationSchedulePersister persister;
    @Autowired
    private ImmunizationsDao schedules;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private DataSource dataSource;
    @PersistenceContext
    private EntityManager entityManager;
    private int patient;
    private int version;

    @BeforeEach
    void storeTheFirstVersion() {
        if (!"flyway".equals(System.getenv("CARLOS_TEST_MARIADB_SCHEMA"))) {
            // The formulas of Demographic read these tables, which are not entities.
            JdbcTemplate sql = new JdbcTemplate(dataSource);
            sql.execute("CREATE TABLE IF NOT EXISTS admission(client_id INT, admission_status VARCHAR(20), program_id INT)");
            sql.execute("CREATE TABLE IF NOT EXISTS program(id INT, type VARCHAR(20))");
            sql.execute("CREATE TABLE IF NOT EXISTS health_safety(demographic_no INT)");
            sql.execute("CREATE TABLE IF NOT EXISTS lst_gender(code VARCHAR(10), description VARCHAR(100))");
        }
        patient = new TransactionTemplate(transactions).execute(status -> {
            Demographic person = new Demographic();
            person.setFirstName("FAKE");
            person.setLastName("FAKE-Overlap");
            person.setPrefName("");
            person.setSex("F");
            entityManager.persist(person);
            return person.getDemographicNo();
        });
        assertThat(schedules.replaceCurrent(patient, "999998", SCHEDULE, 0)).isTrue();
        version = current().getId();
    }

    @Test
    void shouldKeepTheFirstOne_whenASecondUserStoresTheSameVersion() {
        Outcome second = persister.save(patient, "999997", version, name -> {
            // The second user has read the schedule and has not locked anything yet.
            if (LOT.equals(name)) {
                assertThat(inAnotherTransaction(() -> persister.save(patient, "999998", version,
                        field -> LOT.equals(field) ? "FAKE-FIRST" : null))).isEqualTo(Outcome.STORED);
                return "FAKE-SECOND";
            }
            return null;
        });

        assertThat(second).isEqualTo(Outcome.CHANGED_MEANWHILE);
        assertThat(schedules.findCurrentByDemographicNo(patient)).hasSize(1);
        assertThat(current().getImmunizations()).contains("FAKE-FIRST").doesNotContain("FAKE-SECOND");
    }

    private Immunizations current() {
        return schedules.findCurrentByDemographicNo(patient).getFirst();
    }

    private static Outcome inAnotherTransaction(Supplier<Outcome> save) {
        return CompletableFuture.supplyAsync(save).orTimeout(30, TimeUnit.SECONDS).join();
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {

        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("immunization");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(List.of(Demographic.class, DemographicMerged.class,
                    Provider.class, Immunizations.class, ConfigImmunization.class).stream().map(Class::getName)
                    .toArray(String[]::new)));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        ImmunizationsDao immunizationsDao() {
            return new ImmunizationsDaoImpl();
        }

        @Bean
        ConfigImmunizationDao configImmunizationDao() {
            return new ConfigImmunizationDaoImpl();
        }

        @Bean
        ImmunizationSchedulePersister immunizationSchedulePersister(ImmunizationsDao schedules,
                ConfigImmunizationDao sets) {
            return new ImmunizationSchedulePersister(schedules, sets);
        }
    }
}
