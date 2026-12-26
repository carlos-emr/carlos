/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.waitinglist.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDaoImpl;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** A changed waiting-list entry replaces the old one, or the old one stays: the patient never drops off the list. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = WaitingListEntryUpdateIntegrationTest.Config.class)
@Tag("integration")
@Tag("waitinglist")
@DisplayName("Changing a waiting-list entry")
class WaitingListEntryUpdateIntegrationTest extends CarlosUnitTestBase {
    private static final AtomicInteger NEXT_LIST = new AtomicInteger(8800);

    @Autowired private WaitingListDao dao;
    @Autowired private PlatformTransactionManager transactions;
    private int list;

    @BeforeEach
    void threePatientsOnTheList() {
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(WaitingListDao.class, dao);
        list = NEXT_LIST.incrementAndGet();
        add(101, 1, "2026-01-05");
        add(102, 2, "2026-02-05");
        add(103, 3, "2026-03-05");
    }

    private void add(int patient, int position, String since) {
        WaitingList entry = new WaitingList();
        entry.setListId(list);
        entry.setDemographicNo(patient);
        entry.setPosition(position);
        entry.setNote("FAKE note " + patient);
        entry.setOnListSince(Timestamp.valueOf(since + " 00:00:00"));
        entry.setHistory(false);
        dao.persist(entry);
    }

    private void assertNothingChanged() {
        assertThat(dao.findByWaitingListId(list))
                .extracting(WaitingList::getDemographicNo, WaitingList::getPosition, WaitingList::getNote)
                .containsExactly(tuple(101, 1L, "FAKE note 101"), tuple(102, 2L, "FAKE note 102"),
                        tuple(103, 3L, "FAKE note 103"));
        assertThat(dao.findByWaitingListIdAndDemographicId(list, 102)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"05/02/2026", "2026/04/02", "02-05-2026", "2026-02-31", "2026-04-02x", "FAKE"})
    void shouldRefuseTheUpdateAndChangeNothing_whenTheDateIsNotACalendarDate(String date) {
        String id = Integer.toString(list);
        assertThatThrownBy(() -> WLWaitingListUtil.updateWaitingListRecord(id, "FAKE new", "102", date))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(date);
        assertThatThrownBy(() -> WLWaitingListUtil.updateCurrentWaitingListRecord(id, "FAKE new", "102", date))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WLWaitingListUtil.add2WaitingList(id, "FAKE new", "104", date))
                .isInstanceOf(IllegalArgumentException.class);

        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveEntity", "findByWaitingListId"})
    void shouldKeepTheOldEntry_whenTheNewOneCannotBeCompleted(String failingStep) {
        ProxyFactory failing = new ProxyFactory(dao);
        failing.addAdvice((MethodInterceptor) call -> {
            if (failingStep.equals(call.getMethod().getName())) {
                throw new IllegalStateException("FAKE database failure");
            }
            return call.proceed();
        });
        registerMock(WaitingListDao.class, (WaitingListDao) failing.getProxy());

        assertThatThrownBy(() -> WLWaitingListUtil.updateWaitingListRecord(Integer.toString(list), "FAKE new", "102", "2026-04-02"))
                .hasMessage("FAKE database failure");

        assertNothingChanged();
    }

    @Test
    void shouldReplaceTheEntryAndMoveThePatient_whenTheDateIsLater() {
        WLWaitingListUtil.updateWaitingListRecord(Integer.toString(list), "FAKE new", "102", " 2026-04-02 ");

        List<WaitingList> current = dao.findByWaitingListId(list);
        assertThat(current).extracting(WaitingList::getDemographicNo, WaitingList::getPosition, WaitingList::getNote)
                .containsExactly(tuple(101, 1L, "FAKE note 101"), tuple(103, 2L, "FAKE note 103"), tuple(102, 3L, "FAKE new"));
        assertThat(current.getLast().getOnListSince().getTime()).isEqualTo(Timestamp.valueOf("2026-04-02 00:00:00").getTime());
        assertThat(dao.findByWaitingListIdAndDemographicId(list, 102))
                .extracting(WaitingList::getIsHistory).containsExactlyInAnyOrder("Y", "N");
    }

    @Test
    void shouldNotPutThePatientBack_whenTheEntryWasRemovedMeanwhile() {
        String id = Integer.toString(list);
        assertThat(WLWaitingListUtil.updateCurrentWaitingListRecord(id, "FAKE first", "102", "2026-02-05")).isTrue();
        WLWaitingListUtil.removeFromWaitingList(id, "102");
        List<WaitingList> kept = dao.findByWaitingListIdAndDemographicId(list, 102);

        assertThat(WLWaitingListUtil.updateCurrentWaitingListRecord(id, "FAKE late", "102", "2026-02-05")).isFalse();

        assertThat(dao.findByWaitingListId(list)).extracting(WaitingList::getDemographicNo, WaitingList::getPosition)
                .containsExactly(tuple(101, 1L), tuple(103, 2L));
        assertThat(dao.findByWaitingListIdAndDemographicId(list, 102)).hasSameSizeAs(kept)
                .extracting(WaitingList::getIsHistory).containsOnly("Y");
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("waiting_list_entry");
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
            factory.setManagedTypes(PersistenceManagedTypes.of(WaitingList.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        WaitingListDao waitingListDao() {
            return new WaitingListDaoImpl();
        }
    }
}
