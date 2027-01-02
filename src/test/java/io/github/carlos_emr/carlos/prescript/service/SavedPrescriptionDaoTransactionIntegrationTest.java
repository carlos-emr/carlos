/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Date;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManagerImpl;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;

/**
 * Reprints, signature and notes stand in the same row, and several windows can store them at the same moment. With real
 * transactions, on H2 or, with {@code CARLOS_TEST_MARIADB_DAO=true}, on MariaDB. The MariaDB job selects
 * {@code *Dao*IntegrationTest}.
 */
@DisplayName("Reprints, signature and notes of a prescription in the database")
@Tag("integration")
@Tag("dao")
@Tag("prescription")
@Tag("mariadb-native")
@SpringJUnitConfig(SavedPrescriptionDaoTransactionIntegrationTest.Config.class)
class SavedPrescriptionDaoTransactionIntegrationTest {

    private static final String PRESCRIBER = "999998";
    private static final int PATIENT = 1001;
    /** How long a test gives another window to finish, before it takes it for waiting. */
    private static final long WAIT_MILLIS = 1_000;
    /** After this time a window that should not have to wait has failed. */
    private static final long WAIT_SECONDS = 30;

    @Autowired private PrescriptionDao prescriptions;
    @Autowired private PrescriptionReprintService reprints;
    @Autowired private RxSourceVersionValidator versions;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext private EntityManager entityManager;

    private int script;

    @BeforeEach
    void prescribe() {
        script = new TransactionTemplate(transactions).execute(status -> {
            Prescription prescription = new Prescription();
            prescription.setDemographicId(PATIENT);
            prescription.setProviderNo(PRESCRIBER);
            prescription.setDatePrescribed(new Date());
            prescription.setComments("FAKE notes");
            entityManager.persist(prescription);
            return prescription.getId();
        });
    }

    @Test
    void shouldAddEachReprint_withItsTimeAndProvider() {
        reprints.recordReprint(script, PRESCRIBER);
        reprints.recordReprint(script, "111111");

        String time = "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}";
        assertThat(stored().getDatesReprinted()).matches(time + ";999998," + time + ";111111");
        assertThat(stored().getReprintCount()).isEqualTo(2);
        assertThat(stored().getComments()).isEqualTo("FAKE notes");
    }

    @Test
    void shouldSaySo_whenThePrescriptionIsGone() {
        int gone = script + 1;

        assertThatThrownBy(() -> reprints.recordReprint(gone, PRESCRIBER)).isInstanceOf(IllegalStateException.class);
        assertThat(signatures().setPrescriptionSignature(mock(LoggedInInfo.class), gone, 77)).isFalse();
    }

    @Test
    void shouldKeepTheRow_whenTheTransactionFails() {
        TransactionTemplate failing = new TransactionTemplate(transactions);

        assertThatThrownBy(() -> failing.executeWithoutResult(status -> {
            reprints.recordReprint(script, PRESCRIBER);
            signatures().setPrescriptionSignature(mock(LoggedInInfo.class), script, 77);
            entityManager.flush();
            throw new IllegalStateException("FAKE failure after the update");
        })).hasMessage("FAKE failure after the update");

        assertThat(stored().getDatesReprinted()).isNull();
        assertThat(stored().getDigitalSignatureId()).isNull();
    }

    @Test
    void shouldKeepBothReprints_whenTwoWindowsPrintTogether() throws Exception {
        inTwoWindows(() -> reprints.recordReprint(script, PRESCRIBER), () -> reprints.recordReprint(script, "111111"));

        assertThat(stored().getDatesReprinted().split(",")).hasSize(2)
                .satisfiesExactly(first -> assertThat(first).endsWith(";999998"), second -> assertThat(second).endsWith(";111111"));
    }

    @Test
    void shouldKeepTheReprint_whenThePrescriptionIsSignedMeanwhile() throws Exception {
        inTwoWindows(() -> reprints.recordReprint(script, PRESCRIBER),
                () -> signatures().setPrescriptionSignature(mock(LoggedInInfo.class), script, 77));

        assertThat(stored().getReprintCount()).isEqualTo(1);
        assertThat(stored().getDigitalSignatureId()).isEqualTo(77);
    }

    @Test
    void shouldKeepTheNewNotes_whenThePrescriptionIsSignedMeanwhile() throws Exception {
        try (MockedStatic<LogAction> _ = mockStatic(LogAction.class)) {
            inTwoWindows(() -> versions.updateComment(PRESCRIBER, PATIENT, script,
                            RxSourceVersionValidator.commentDigest("FAKE notes"), "FAKE new notes"),
                    () -> signatures().setPrescriptionSignature(mock(LoggedInInfo.class), script, 77));
        }

        assertThat(stored().getComments()).isEqualTo("FAKE new notes");
        assertThat(stored().getDigitalSignatureId()).isEqualTo(77);
    }

    /** The second window starts when the first one has written, but has not committed yet. */
    private void inTwoWindows(Runnable first, Runnable second) throws Exception {
        CompletableFuture<Void> waiting = new TransactionTemplate(transactions).execute(status -> {
            first.run();
            entityManager.flush();
            CompletableFuture<Void> started = CompletableFuture.runAsync(second);
            assertThatThrownBy(() -> started.get(WAIT_MILLIS, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return started;
        });
        waiting.get(WAIT_SECONDS, TimeUnit.SECONDS);
    }

    private Prescription stored() {
        return new TransactionTemplate(transactions).execute(status -> entityManager.find(Prescription.class, script));
    }

    /** The manager with its transactions, but without the parts that it does not need for a signature. */
    private PrescriptionManager signatures() {
        PrescriptionManagerImpl manager = new PrescriptionManagerImpl();
        ReflectionTestUtils.setField(manager, "prescriptionDao", prescriptions);
        ProxyFactory proxy = new ProxyFactory(manager);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (PrescriptionManager) proxy.getProxy();
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {

        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("rx_saved");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(Prescription.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        PrescriptionDao prescriptionDao() {
            return new PrescriptionDaoImpl();
        }

        @Bean
        PrescriptionReprintService prescriptionReprintService(PrescriptionDao prescriptions) {
            return new PrescriptionReprintService(prescriptions);
        }

        @Bean
        RxSourceVersionValidator rxSourceVersionValidator(DataSource dataSource) {
            return new RxSourceVersionValidator(dataSource);
        }
    }
}
