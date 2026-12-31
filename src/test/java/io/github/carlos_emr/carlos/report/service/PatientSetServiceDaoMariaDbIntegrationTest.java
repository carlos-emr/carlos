/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Two users save the same patients to one set. Only InnoDB answers every reading of a transaction from its first one, so
 * the case needs MariaDB with two sessions.
 */
@Tag("integration")
@Tag("mariadb-native")
@Tag("report")
@DisplayName("Two sessions that save the same patient set")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PatientSetServiceDaoMariaDbIntegrationTest extends CarlosTestBase {

    private static final String SET = "FAKE two sessions";
    /** One more than the DAO locks at once: the second session has read members before it waits. */
    private static final List<Integer> PATIENTS = IntStream.rangeClosed(7_900_001, 7_900_501).boxed().toList();

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private DemographicSetsDao sets;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private DataSource dataSource;

    private PatientSetService service;
    private JdbcTemplate sql;

    @BeforeEach
    void storeThePatients() {
        sql = new JdbcTemplate(dataSource);
        sql.batchUpdate("INSERT INTO demographic (demographic_no, last_name, first_name) VALUES (?, 'FAKE-Set', 'FAKE')",
                PATIENTS.stream().map(number -> new Object[] {number}).toList());
        service = (PatientSetService) beans.applyBeanPostProcessorsAfterInitialization(
                new PatientSetService(sets, mock(DemographicManager.class)), "patientSetService");
    }

    @AfterEach
    void removeWhatWasStored() {
        sql.update("DELETE FROM demographicSets WHERE set_name = ?", SET);
        sql.update("DELETE FROM demographic WHERE demographic_no BETWEEN ? AND ?", PATIENTS.getFirst(), PATIENTS.getLast());
    }

    @Test
    void shouldStoreEachPatientOnce_whenTheSecondSessionWaitsForTheFirst() throws Exception {
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            Future<?> second = new TransactionTemplate(transactions).execute(status -> {
                service.add(SET, List.of(PATIENTS.getLast()));
                Future<?> waiting = colleague.submit(() -> service.add(SET, PATIENTS));
                awaitTheLock(waiting);
                return waiting;
            });
            second.get(30, TimeUnit.SECONDS);
        }

        assertThat(sql.queryForList("SELECT demographic_no FROM demographicSets WHERE set_name = ? ORDER BY demographic_no",
                Integer.class, SET)).isEqualTo(PATIENTS);
    }

    private void awaitTheLock(Future<?> second) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (sql.queryForObject("SELECT COUNT(*) FROM information_schema.innodb_lock_waits", Integer.class) == 0) {
            assertThat(second).as("the session that has to wait").isNotDone();
            assertThat(System.nanoTime()).as("time to wait for the lock").isLessThan(deadline);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(250));
        }
    }
}
