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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Date;
import java.util.Properties;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PharmacyManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * The service with its real transactions, on H2 or, with {@code CARLOS_TEST_MARIADB_DAO=true}, on MariaDB. Only MariaDB
 * shows a transaction that answers from the moment of its first read. The MariaDB job selects {@code *Dao*IntegrationTest}.
 */
@DisplayName("The pharmacies of the patients in the database")
@Tag("integration")
@Tag("dao")
@Tag("prescription")
@Tag("mariadb-native")
@SpringJUnitConfig(RxPharmacyDaoTransactionIntegrationTest.Config.class)
class RxPharmacyDaoTransactionIntegrationTest {

    /** How long a test gives another user to finish, before it takes them for waiting. */
    private static final long WAIT_MILLIS = 1_000;

    /** After this time a user who should not have to wait has failed. */
    private static final long WAIT_SECONDS = 30;

    @Autowired private DemographicPharmacyDao links;
    @Autowired private PharmacyInfoDao pharmacies;
    @Autowired private DemographicDao patients;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private IsolatedJpaTestDatabase database;
    @Autowired private ObservedLinks observedLinks;
    @PersistenceContext private EntityManager entityManager;

    private final LoggedInInfo user = mock(LoggedInInfo.class);

    private int first;
    private int second;
    private int third;
    private int patient;
    private int laterPatient;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(database.dataSource());
        jdbc.update("DELETE FROM demographicPharmacy");
        jdbc.update("DELETE FROM pharmacyInfo");
        jdbc.update("DELETE FROM demographic");
        observedLinks.beforeInsert(() -> { });
        first = pharmacy("FAKE Pharmacy 1");
        second = pharmacy("FAKE Pharmacy 2");
        third = pharmacy("FAKE Pharmacy 3");
        patient = patient();
        laterPatient = patient();
    }

    @Test
    void shouldGoOn_whenADeletionThatFailedIsRepeated() {
        choose(patient, first, second);
        choose(laterPatient, first, second);
        DemographicPharmacyDao failing = mock(DemographicPharmacyDao.class, delegatesTo(links));
        doThrow(new DataAccessResourceFailureException("Unavailable")).when(failing).unlinkPharmacy(first, laterPatient);

        assertThatThrownBy(() -> service(failing).deletePharmacy(first))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertOrder(patient, second);
        assertOrder(laterPatient, first, second);
        assertThat(statusOfTheFirst()).isEqualTo(PharmacyInfo.ACTIVE);

        service().deletePharmacy(first);

        assertOrder(patient, second);
        assertOrder(laterPatient, second);
        assertThat(statusOfTheFirst()).isEqualTo(PharmacyInfo.DELETED);
    }

    /** The pharmacy is marked as deleted before the last patients lose it: a failure there takes the mark back. */
    @Test
    void shouldKeepThePharmacy_whenItCannotBeTakenFromAPatientWhoHasJustChosenIt() {
        int newPatient = patient();
        choose(patient, first);
        DemographicPharmacyDao failing = mock(DemographicPharmacyDao.class, delegatesTo(links));
        doAnswer(call -> {
            links.unlinkPharmacy(first, patient);
            CompletableFuture.runAsync(() -> choose(newPatient, first)).get(WAIT_SECONDS, TimeUnit.SECONDS);
            return null;
        }).when(failing).unlinkPharmacy(first, patient);
        doThrow(new DataAccessResourceFailureException("Unavailable")).when(failing).unlinkPharmacy(first, newPatient);

        assertThatThrownBy(() -> service(failing).deletePharmacy(first))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertOrder(patient);
        assertOrder(newPatient, first);
        assertThat(statusOfTheFirst()).isEqualTo(PharmacyInfo.ACTIVE);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldLetAnotherUserWork_whileADeletionIsInTheMiddle(String snapshotIsolation) {
        useSnapshotIsolation(snapshotIsolation);
        choose(patient, first, second, third);
        choose(laterPatient, first, second, third);
        JdbcTemplate records = new JdbcTemplate(database.dataSource());
        DemographicDao observed = mock(DemographicDao.class, delegatesTo(patients));
        doAnswer(call -> {
            CompletableFuture.runAsync(() -> {
                for (int demographicNo : new int[]{patient, laterPatient}) {
                    records.update("UPDATE demographic SET first_name = 'Changed' WHERE demographic_no = ?", demographicNo);
                    service().setPreferredPharmacy(third, demographicNo, 1);
                }
            }).get(WAIT_SECONDS, TimeUnit.SECONDS);
            return patients.lockForMerge(laterPatient);
        }).when(observed).lockForMerge(laterPatient);

        service(pharmacies, links, observed).deletePharmacy(first);

        for (int demographicNo : new int[]{patient, laterPatient}) {
            assertOrder(demographicNo, third, second);
            assertThat(records.queryForObject("SELECT first_name FROM demographic WHERE demographic_no = ?",
                    String.class, demographicNo)).isEqualTo("Changed");
        }
        assertThat(statusOfTheFirst()).isEqualTo(PharmacyInfo.DELETED);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldTakeThePharmacyAwayAgain_whenAnotherUserChoosesItBeforeItIsDeleted(String snapshotIsolation) {
        int newPatient = patient();
        AtomicReference<PharmacyInfo> chosen = new AtomicReference<>();
        CompletableFuture<Void> other = deleteTheFirstBefore(snapshotIsolation, () -> {
            service().setPreferredPharmacy(second, newPatient, 1);
            chosen.set(service().setPreferredPharmacy(first, newPatient, 1));
        });

        assertThat(other).succeedsWithin(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(chosen.get()).isNotNull();
        assertOrder(newPatient, second);
        assertThat(statusOfTheFirst()).isEqualTo(PharmacyInfo.DELETED);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldKeepAPharmacyRemoved_whenAnotherUserRemovesItDuringADeletion(String snapshotIsolation) {
        deleteTheFirst(snapshotIsolation, () -> service().unlinkPharmacy(third, laterPatient));

        assertOrder(patient, second, third);
        assertOrder(laterPatient, second);
    }

    /** The other user leaves the pharmacy that is deleted at the end, so that its own place counts as well. */
    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldKeepTheNewOrder_whenAnotherUserChangesItDuringADeletion(String snapshotIsolation) {
        deleteTheFirst(snapshotIsolation, () -> {
            service().setPreferredPharmacy(third, laterPatient, 1);
            service().setPreferredPharmacy(second, laterPatient, 2);
            assertOrder(laterPatient, third, second, first);
        });

        assertOrder(patient, second, third);
        assertOrder(laterPatient, third, second);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldNotBringThePharmacyBack_whenAnotherUserMovesOneOfAFinishedPatient(String snapshotIsolation) {
        CompletableFuture<Void> other = deleteTheFirstBefore(snapshotIsolation,
                () -> service().setPreferredPharmacy(third, patient, 1));

        assertThat(other).succeedsWithin(WAIT_SECONDS, TimeUnit.SECONDS);
        assertOrder(patient, third, second);
        assertOrder(laterPatient, second, third);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldLeaveNoGap_whenAnotherUserRemovesOneOfAFinishedPatient(String snapshotIsolation) {
        CompletableFuture<Void> other = deleteTheFirstBefore(snapshotIsolation,
                () -> service().unlinkPharmacy(second, patient));

        assertThat(other).succeedsWithin(WAIT_SECONDS, TimeUnit.SECONDS);
        assertOrder(patient, third);
        assertOrder(laterPatient, second, third);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldRefuseThePharmacy_whenAnotherUserChoosesItAfterItIsMarkedAsDeleted(String snapshotIsolation) {
        useSnapshotIsolation(snapshotIsolation);
        choose(patient, first, second);
        int newPatient = patient();
        AtomicReference<PharmacyInfo> chosen = new AtomicReference<>();
        AtomicReference<CompletableFuture<Void>> other = new AtomicReference<>();
        PharmacyInfoDao observed = mock(PharmacyInfoDao.class, delegatesTo(pharmacies));
        doAnswer(call -> {
            pharmacies.deletePharmacy(first);
            other.set(finishedOrWaiting(() -> chosen.set(service().setPreferredPharmacy(first, newPatient, 1))));
            return null;
        }).when(observed).deletePharmacy(first);

        service(observed, links, patients).deletePharmacy(first);

        assertThat(other.get()).succeedsWithin(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(chosen.get()).isNull();
        assertOrder(newPatient);
        assertOrder(patient, second);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldStoreOneLink_whenTwoUsersAddTheSamePharmacy(String snapshotIsolation) {
        useSnapshotIsolation(snapshotIsolation);
        CyclicBarrier both = new CyclicBarrier(2);
        observedLinks.beforeInsert(() -> {
            try {
                both.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException | BrokenBarrierException alone) {
                // The other user has not come as far as this.
            } catch (InterruptedException interrupted) {
                throw new IllegalStateException(interrupted);
            }
        });
        Runnable add = () -> service().setPreferredPharmacy(first, patient, 1);

        assertThat(CompletableFuture.allOf(CompletableFuture.runAsync(add), CompletableFuture.runAsync(add)))
                .succeedsWithin(WAIT_SECONDS, TimeUnit.SECONDS);

        assertOrder(patient, first);
    }

    @ParameterizedTest(name = "innodb_snapshot_isolation={0}")
    @ValueSource(strings = {"OFF", "ON"})
    void shouldKeepAPharmacyRemoved_whenAnotherUserAddsOneInFrontOfIt(String snapshotIsolation) {
        useSnapshotIsolation(snapshotIsolation);
        choose(patient, first, second, third);
        int fourth = pharmacy("FAKE Pharmacy 4");
        AtomicReference<CompletableFuture<Void>> other = new AtomicReference<>();
        observedLinks.beforeInsert(() -> other.set(finishedOrWaiting(() -> service().unlinkPharmacy(third, patient))));

        service().setPreferredPharmacy(fourth, patient, 1);

        assertThat(other.get()).succeedsWithin(WAIT_SECONDS, TimeUnit.SECONDS);
        assertOrder(patient, fourth, first, second);
    }

    /** Lists that were stored before the patient was locked can have a pharmacy twice. */
    @ParameterizedTest(name = "for all patients: {0}")
    @ValueSource(booleans = {true, false})
    void shouldRemoveAPharmacy_thatAPatientHasTwice(boolean forAllPatients) {
        store(patient, first, second, first, third);

        if (forAllPatients) {
            service().deletePharmacy(first);
        } else {
            service().unlinkPharmacy(first, patient);
        }

        assertOrder(patient, second, third);
    }

    @Test
    void shouldOnlyRemovePharmacies_forAPatientWithoutARecord() {
        int unknown = laterPatient + 1;
        store(unknown, first, second);

        assertThat(service().setPreferredPharmacy(third, unknown, 1)).isNull();
        assertOrder(unknown, first, second);

        service().deletePharmacy(first);
        assertOrder(unknown, second);
    }

    @Test
    void shouldLogNoError_whenAPatientHadStoppedUsingTheDeletedPharmacy() {
        choose(patient, first);
        service().unlinkPharmacy(first, patient);
        choose(patient, first, second);

        try (LogCapture log = LogCapture.forLogger(DemographicPharmacyDaoImpl.class)) {
            service().deletePharmacy(first);

            assertThat(log.messages()).isEmpty();
        }
        assertOrder(patient, second);
    }

    @Test
    void shouldStoreTheOrder_afterAddingMovingAndRemoving() {
        choose(patient, first, second, third);
        assertOrder(patient, first, second, third);

        service().setPreferredPharmacy(third, patient, 1);
        assertOrder(patient, third, first, second);

        // The page moves a pharmacy down with two requests.
        service().setPreferredPharmacy(third, patient, 2);
        service().setPreferredPharmacy(first, patient, 1);
        assertOrder(patient, first, third, second);

        service().unlinkPharmacy(third, patient);
        assertOrder(patient, first, second);

        service().setPreferredPharmacy(third, patient, 3);
        assertOrder(patient, first, second, third);
    }

    @Test
    void shouldRefuseADeletedPharmacy_forAPatientWhoDoesNotUseIt() {
        choose(patient, first);
        service().deletePharmacy(second);

        assertThat(service().setPreferredPharmacy(second, patient, 1)).isNull();

        assertOrder(patient, first);
    }

    @Test
    void shouldMoveAndRemoveADeletedPharmacy_forAPatientWhoStillUsesIt() {
        choose(patient, first, second);
        pharmacies.deletePharmacy(second);

        assertThat(service().setPreferredPharmacy(second, patient, 1)).isNotNull();
        assertOrder(patient, second, first);

        service().unlinkPharmacy(second, patient);
        assertOrder(patient, first);

        assertThat(service().setPreferredPharmacy(second, patient, 1)).isNull();
        assertOrder(patient, first);
    }

    @Test
    void shouldDeleteThePharmacy_whenTheTransactionOfTheCallerIsRolledBack() {
        choose(patient, first, second);
        TransactionTemplate caller = new TransactionTemplate(transactions);
        caller.executeWithoutResult(status -> {
            assertOrder(patient, first, second);
            service().savePharmacy(newPharmacy("FAKE Pharmacy that is rolled back"));
            service().deletePharmacy(first);
            status.setRollbackOnly();
        });

        assertOrder(patient, second);
        assertThat(statusOfTheFirst()).isEqualTo(PharmacyInfo.DELETED);
        assertThat(pharmacies.getAllPharmacies()).extracting(PharmacyInfo::getId).containsExactlyInAnyOrder(second, third);
    }

    @Test
    void shouldAddOnlyAnActivePharmacy_throughTheManager() {
        PharmacyManager manager = manager();
        pharmacies.deletePharmacy(second);
        choose(patient, first);

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            assertThat(manager.addPharmacy(user, patient, third, 1).getPreferredOrder()).isEqualTo(1);
            log.verify(() -> LogAction.addLogSynchronous(user, "PharmacyManager.addPharmacy",
                    "demographicNo=" + patient + ",pharmacyId=" + third));
            log.clearInvocations();
            for (int refused : new int[]{second, third + 1000}) {
                assertThatThrownBy(() -> manager.addPharmacy(user, patient, refused, 1))
                        .isInstanceOf(IllegalArgumentException.class);
            }
            assertThatThrownBy(() -> manager.addPharmacy(user, laterPatient + 1000, third, 1))
                    .isInstanceOf(IllegalArgumentException.class);
            log.verifyNoInteractions();
        }

        assertOrder(patient, third, first);
    }

    /** Both patients use the three pharmacies. The change is made after the first patient has lost the pharmacy. */
    private void deleteTheFirst(String snapshotIsolation, Runnable changeOfAnotherUser) {
        useSnapshotIsolation(snapshotIsolation);
        choose(patient, first, second, third);
        choose(laterPatient, first, second, third);
        DemographicPharmacyDao observed = mock(DemographicPharmacyDao.class, delegatesTo(links));
        doAnswer(call -> {
            links.unlinkPharmacy(first, patient);
            CompletableFuture.runAsync(changeOfAnotherUser).get(WAIT_SECONDS, TimeUnit.SECONDS);
            return null;
        }).when(observed).unlinkPharmacy(first, patient);

        service(observed).deletePharmacy(first);
    }

    /** The same, but the other user begins when the first patient is finished, and may have to wait. */
    private CompletableFuture<Void> deleteTheFirstBefore(String snapshotIsolation, Runnable changeOfAnotherUser) {
        useSnapshotIsolation(snapshotIsolation);
        choose(patient, first, second, third);
        choose(laterPatient, first, second, third);
        AtomicReference<CompletableFuture<Void>> other = new AtomicReference<>();
        DemographicPharmacyDao observed = mock(DemographicPharmacyDao.class, delegatesTo(links));
        doAnswer(call -> {
            other.set(finishedOrWaiting(changeOfAnotherUser));
            links.unlinkPharmacy(first, laterPatient);
            return null;
        }).when(observed).unlinkPharmacy(first, laterPatient);

        service(observed).deletePharmacy(first);
        return other.get();
    }

    private static CompletableFuture<Void> finishedOrWaiting(Runnable changeOfAnotherUser) {
        CompletableFuture<Void> change = CompletableFuture.runAsync(changeOfAnotherUser);
        try {
            change.get(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException waitingOrFailed) {
            // The test looks at the end of it.
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
        return change;
    }

    /** MariaDB before 11.6.2 has it off by default. */
    private void useSnapshotIsolation(String value) {
        Properties session = database.dataSource().getConnectionProperties();
        if (session == null) {
            return; // H2
        }
        session.setProperty("sessionVariables", "sql_mode='',innodb_strict_mode=0,innodb_snapshot_isolation=" + value);
        assertThat(new JdbcTemplate(database.dataSource())
                .queryForObject("SELECT @@innodb_snapshot_isolation", Boolean.class)).isEqualTo("ON".equals(value));
    }

    private void choose(int demographicNo, int... chosen) {
        for (int i = 0; i < chosen.length; i++) {
            service().setPreferredPharmacy(chosen[i], demographicNo, i + 1);
        }
    }

    /** Stores the links as they are named. */
    private void store(int demographicNo, int... pharmacyIds) {
        for (int i = 0; i < pharmacyIds.length; i++) {
            DemographicPharmacy link = new DemographicPharmacy();
            link.setPharmacyId(pharmacyIds[i]);
            link.setDemographicNo(demographicNo);
            link.setPreferredOrder(i + 1);
            link.setStatus(DemographicPharmacy.ACTIVE);
            link.setAddDate(new Date());
            links.persist(link);
        }
    }

    private void assertOrder(int demographicNo, int... expected) {
        assertThat(links.findByDemographicId(demographicNo))
                .extracting(DemographicPharmacy::getPharmacyId, DemographicPharmacy::getPreferredOrder)
                .containsExactly(IntStream.range(0, expected.length)
                        .mapToObj(i -> tuple(expected[i], i + 1)).toArray(Tuple[]::new));
    }

    private Character statusOfTheFirst() {
        return pharmacies.getPharmacy(first).getStatus();
    }

    private int pharmacy(String name) {
        PharmacyInfo pharmacy = newPharmacy(name);
        service().savePharmacy(pharmacy);
        return pharmacy.getId();
    }

    private static PharmacyInfo newPharmacy(String name) {
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setName(name);
        return pharmacy;
    }

    private int patient() {
        Demographic patient = new Demographic();
        patient.setLastName("FAKE");
        patient.setFirstName("Patient");
        patient.setPrefName("");
        patient.setSex("F");
        new TransactionTemplate(transactions).executeWithoutResult(status -> entityManager.persist(patient));
        return patient.getDemographicNo();
    }

    private RxPharmacyService service() {
        return service(links);
    }

    private RxPharmacyService service(DemographicPharmacyDao demographicPharmacyDao) {
        return service(pharmacies, demographicPharmacyDao, patients);
    }

    private RxPharmacyService service(PharmacyInfoDao pharmacyInfoDao, DemographicPharmacyDao demographicPharmacyDao,
            DemographicDao demographicDao) {
        return inTransactions(new RxPharmacyService(pharmacyInfoDao, demographicPharmacyDao, demographicDao,
                mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class), transactions));
    }

    private PharmacyManager manager() {
        PharmacyManager manager = new PharmacyManager();
        ReflectionTestUtils.setField(manager, "demographicPharmacyDao", links);
        ReflectionTestUtils.setField(manager, "pharmacyInfoDao", pharmacies);
        ReflectionTestUtils.setField(manager, "demographicDao", patients);
        ReflectionTestUtils.setField(manager, "rxPharmacyService", service());
        return inTransactions(manager);
    }

    @SuppressWarnings("unchecked") // the proxy extends the class of its target
    private <T> T inTransactions(T target) {
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) factory.getProxy();
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {

        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("rx_pharmacy");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(DemographicPharmacy.class.getName(), PharmacyInfo.class.getName(),
                    Demographic.class.getName(), DemographicMerged.class.getName(), Provider.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        ObservedLinks demographicPharmacyDao() {
            return new ObservedLinks();
        }

        @Bean
        DemographicDao demographicDao() {
            return new DemographicDaoImpl();
        }

        @Bean
        PharmacyInfoDao pharmacyInfoDao() {
            return new PharmacyInfoDaoImpl();
        }
    }

    /** Lets a test act between the reading of a list and the insertion of a link. */
    static class ObservedLinks extends DemographicPharmacyDaoImpl {

        private volatile Runnable beforeInsert = () -> { };

        public void beforeInsert(Runnable action) {
            beforeInsert = action;
        }

        @Override
        public void persist(AbstractModel<?> link) {
            beforeInsert.run();
            super.persist(link);
        }
    }
}
