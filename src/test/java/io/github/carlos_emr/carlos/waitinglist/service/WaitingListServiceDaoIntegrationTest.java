/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.waitinglist.service;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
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
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListNameService.Outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Waiting lists and who stands on them, with stored entries and real transactions, on H2 and on MariaDB. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = WaitingListServiceDaoIntegrationTest.Config.class)
@Tag("integration")
@Tag("dao")
@Tag("waitinglist")
@Tag("mariadb-native")
@DisplayName("Changing waiting lists")
class WaitingListServiceDaoIntegrationTest {

    private static final String GROUP = "FAKE-A";
    private static final String TOO_LONG = "N".repeat(WaitingList.NOTE_MAX_LENGTH + 1);

    @Autowired
    private WaitingListDao entries;
    @Autowired
    private WaitingListNameDao lists;
    @Autowired
    private WaitingListService service;
    @Autowired
    private WaitingListNameService names;
    @Autowired
    private PlatformTransactionManager transactions;

    private String featureBefore;
    private int list;

    @BeforeEach
    void threePatientsOnTheList() {
        featureBefore = CarlosProperties.getInstance().getProperty(WaitingListAvailabilityService.FEATURE_PROPERTY);
        CarlosProperties.getInstance().setProperty(WaitingListAvailabilityService.FEATURE_PROPERTY, "true");
        list = createList("FAKE list " + System.nanoTime());
        store(101, 1, "2026-01-05");
        store(102, 2, "2026-02-05");
        store(103, 3, "2026-03-05");
    }

    @AfterEach
    void restoreTheFeature() {
        if (featureBefore == null) {
            CarlosProperties.getInstance().remove(WaitingListAvailabilityService.FEATURE_PROPERTY);
        } else {
            CarlosProperties.getInstance().setProperty(WaitingListAvailabilityService.FEATURE_PROPERTY, featureBefore);
        }
    }

    private int createList(String name) {
        assertThat(names.create(GROUP, name, "999998")).isEqualTo(Outcome.DONE);
        return lists.findCurrentByNameAndGroup(name, GROUP).getFirst().getId();
    }

    private void store(int patient, int position, String since) {
        WaitingList entry = new WaitingList();
        entry.setListId(list);
        entry.setDemographicNo(patient);
        entry.setPosition(position);
        entry.setNote("FAKE note " + patient);
        entry.setOnListSince(Timestamp.valueOf(since + " 00:00:00"));
        entry.setHistory(false);
        entries.persist(entry);
    }

    private static ProviderPreference inGroup(String group) {
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo(group);
        return preference;
    }

    private List<WaitingList> current() {
        return entries.findByWaitingListId(list);
    }

    private void assertNothingChanged() {
        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition, WaitingList::getNote)
                .containsExactly(tuple(101, 1L, "FAKE note 101"), tuple(102, 2L, "FAKE note 102"),
                        tuple(103, 3L, "FAKE note 103"));
        assertThat(entries.findByWaitingListIdAndDemographicId(list, 102)).hasSize(1);
    }

    @Test
    void shouldPutANewPatientAtTheEnd_withoutADate() {
        Date before = new Date(System.currentTimeMillis() - 1000);

        assertThat(service.addIfOffered(inGroup(GROUP), list, 104, "FAKE new", "")).isTrue();

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition)
                .containsExactly(tuple(101, 1L), tuple(102, 2L), tuple(103, 3L), tuple(104, 4L));
        assertThat(current().getLast().getNote()).isEqualTo("FAKE new");
        assertThat(current().getLast().getOnListSince()).isAfterOrEqualTo(before);
    }

    @Test
    void shouldPutANewPatientBetweenTheOthers_byTheDateOfTheRequest() {
        service.add(list, 104, "FAKE new", " 2026-01-20 ");

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition)
                .containsExactly(tuple(101, 1L), tuple(104, 2L), tuple(102, 3L), tuple(103, 4L));
    }

    @Test
    void shouldAddNobody_whenTheListIsNotOffered() {
        assertThat(service.addIfOffered(inGroup("FAKE-B"), list, 104, "", null)).as("another group").isFalse();
        assertThat(service.addIfOffered(null, list, 104, "", null)).as("no group").isFalse();
        assertThat(service.addIfOffered(inGroup(GROUP), Integer.MAX_VALUE, 104, "", null)).as("no list").isFalse();
        CarlosProperties.getInstance().setProperty(WaitingListAvailabilityService.FEATURE_PROPERTY, "false");
        assertThat(service.addIfOffered(inGroup(GROUP), list, 104, "", null)).as("switched off").isFalse();
        assertThat(service.remove(list, 101)).as("switched off").isFalse();

        assertNothingChanged();
    }

    @Test
    void shouldAddNobody_toARetiredList() {
        int empty = createList("FAKE retired " + System.nanoTime());
        assertThat(names.remove(GROUP, empty)).isEqualTo(Outcome.DONE);

        assertThat(service.addIfOffered(inGroup(GROUP), empty, 104, "", null)).isFalse();

        assertThat(entries.findByWaitingListId(empty)).isEmpty();
    }

    @Test
    void shouldKeepTheEntryAsHistoryAndMoveTheOthersUp_whenAPatientLeaves() {
        assertThat(service.remove(list, 101)).isTrue();

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition)
                .containsExactly(tuple(102, 1L), tuple(103, 2L));
        assertThat(entries.findByWaitingListIdAndDemographicId(list, 101))
                .extracting(WaitingList::getIsHistory).containsExactly("Y");
        assertThat(service.remove(Integer.MAX_VALUE, 101)).as("a list that does not exist").isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"05/02/2026", "2026/04/02", "02-05-2026", "2026-02-31", "2026-04-02x", "FAKE"})
    void shouldChangeNothing_whenTheDateIsNotACalendarDate(String date) {
        assertThat(WaitingListService.isUsableDate(date)).isFalse();
        for (Runnable write : List.<Runnable>of(() -> service.change(list, 102, "FAKE new", date),
                () -> service.changeOrPutBack(list, 102, "FAKE new", date), () -> service.add(list, 104, "FAKE new", date),
                () -> service.addIfOffered(inGroup(GROUP), list, 104, "FAKE new", date))) {
            assertThatThrownBy(write::run).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(date);
        }

        assertNothingChanged();
    }

    @Test
    void shouldChangeNothing_whenTheNoteIsLongerThanItsColumn() {
        for (Runnable write : List.<Runnable>of(() -> service.change(list, 102, TOO_LONG, null),
                () -> service.changeOrPutBack(list, 102, TOO_LONG, null), () -> service.add(list, 104, TOO_LONG, null),
                () -> service.addIfOffered(inGroup(GROUP), list, 104, TOO_LONG, null))) {
            assertThatThrownBy(write::run).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Waiting list note exceeds maximum length of 255 characters.");
        }

        assertNothingChanged();
    }

    @Test
    void shouldStoreTheNoteWhole_whenItFillsTheColumn() {
        // Characters of two bytes each. H2 cannot store as many with two UTF-16 units: it counts those, MariaDB counts characters.
        String longest = "é".repeat(WaitingList.NOTE_MAX_LENGTH);

        service.change(list, 102, longest, null);
        service.add(list, 104, longest, null);

        assertThat(current()).filteredOn(entry -> entry.getDemographicNo() != 101 && entry.getDemographicNo() != 103)
                .extracting(WaitingList::getNote).containsExactly(longest, longest);
    }

    @ParameterizedTest
    @ValueSource(strings = {"persist", "findByWaitingListIdForUpdate"})
    void shouldKeepTheOldEntry_whenTheNewOneCannotBeCompleted(String failingStep) {
        ProxyFactory failing = new ProxyFactory(entries);
        boolean[] entryStored = {"persist".equals(failingStep)};
        failing.addAdvice((MethodInterceptor) call -> {
            if (failingStep.equals(call.getMethod().getName()) && entryStored[0]) {
                throw new IllegalStateException("FAKE database failure");
            }
            entryStored[0] |= "persist".equals(call.getMethod().getName());
            return call.proceed();
        });
        WaitingListService failingService = new WaitingListService(new WaitingListAvailabilityService(lists), lists,
                (WaitingListDao) failing.getProxy());
        TransactionTemplate transaction = new TransactionTemplate(transactions);

        assertThatThrownBy(() -> transaction.executeWithoutResult(
                status -> failingService.change(list, 102, "FAKE new", "2026-04-02"))).hasMessage("FAKE database failure");

        assertNothingChanged();
    }

    @Test
    void shouldReplaceTheEntryAndMoveThePatient_whenTheDateIsLater() {
        assertThat(service.change(list, 102, "FAKE new", " 2026-04-02 ")).isTrue();

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition, WaitingList::getNote)
                .containsExactly(tuple(101, 1L, "FAKE note 101"), tuple(103, 2L, "FAKE note 103"), tuple(102, 3L, "FAKE new"));
        assertThat(current().getLast().getOnListSince().getTime()).isEqualTo(Timestamp.valueOf("2026-04-02 00:00:00").getTime());
        assertThat(entries.findByWaitingListIdAndDemographicId(list, 102))
                .extracting(WaitingList::getIsHistory).containsExactlyInAnyOrder("Y", "N");
    }

    /** The places are numbered by this date: the one of today would move the patient to the end. */
    @ParameterizedTest
    @NullAndEmptySource
    void shouldKeepTheDateAndThePlace_whenNoDateIsGiven(String since) {
        assertThat(service.change(list, 102, "FAKE new", since)).isTrue();

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition, WaitingList::getNote)
                .containsExactly(tuple(101, 1L, "FAKE note 101"), tuple(102, 2L, "FAKE new"), tuple(103, 3L, "FAKE note 103"));
        assertThat(current().get(1).getOnListSince().getTime()).isEqualTo(Timestamp.valueOf("2026-02-05 00:00:00").getTime());
    }

    @Test
    void shouldNotPutThePatientBack_whenTheEntryWasRemovedMeanwhile() {
        assertThat(service.change(list, 102, "FAKE first", "2026-02-05")).isTrue();
        service.remove(list, 102);
        List<WaitingList> kept = entries.findByWaitingListIdAndDemographicId(list, 102);

        assertThat(service.change(list, 102, "FAKE late", "2026-02-05")).isFalse();
        assertThat(service.change(list, 104, "FAKE never", null)).as("a patient who was never on the list").isFalse();

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition)
                .containsExactly(tuple(101, 1L), tuple(103, 2L));
        assertThat(entries.findByWaitingListIdAndDemographicId(list, 102)).hasSameSizeAs(kept)
                .extracting(WaitingList::getIsHistory).containsOnly("Y");
    }

    /** The form of the patient's record: it may put the patient back, and without a date it means today. */
    @Test
    void shouldPutThePatientBackAsOfToday_fromTheRecordOfThePatient() {
        Date before = new Date(System.currentTimeMillis() - 1000);
        service.remove(list, 102);

        assertThat(service.changeOrPutBack(list, 102, "FAKE back", null)).isTrue();
        assertThat(service.changeOrPutBack(list, 101, "FAKE today", null)).isTrue();
        assertThat(service.changeOrPutBack(list, 104, "FAKE never", null)).isFalse();

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getNote)
                .containsExactly(tuple(103, "FAKE note 103"), tuple(102, "FAKE back"), tuple(101, "FAKE today"));
        assertThat(current().get(1).getOnListSince()).isAfterOrEqualTo(before);
        assertThat(current()).extracting(WaitingList::getPosition).containsExactly(1L, 2L, 3L);
    }

    @Test
    void shouldCloseGapsAndDoublePlaces_whenTheListIsPutInOrder() {
        store(104, 3, "2026-04-05");
        store(105, 9, "2026-05-05");

        service.putInOrder(list);

        assertThat(current()).extracting(WaitingList::getDemographicNo, WaitingList::getPosition).containsExactly(
                tuple(101, 1L), tuple(102, 2L), tuple(103, 3L), tuple(104, 4L), tuple(105, 5L));
    }

    @Test
    void shouldGiveEveryPatientAPlaceOfTheirOwn_whenManyUsersChangeTheListAtOnce() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var users = Executors.newFixedThreadPool(6)) {
            List<Future<?>> changes = new ArrayList<>();
            for (int patient = 201; patient <= 212; patient++) {
                int added = patient;
                changes.add(users.submit(() -> {
                    start.await();
                    service.add(list, added, "FAKE", null);
                    return null;
                }));
            }
            changes.add(users.submit(() -> {
                start.await();
                return service.remove(list, 101);
            }));
            changes.add(users.submit(() -> {
                start.await();
                return service.change(list, 102, "FAKE new", null);
            }));
            start.countDown();
            for (Future<?> change : changes) {
                change.get(60, TimeUnit.SECONDS);
            }
        }

        assertThat(current()).hasSize(14).extracting(WaitingList::getPosition)
                .containsExactlyElementsOf(LongStream.rangeClosed(1, 14).boxed().toList());
        assertThat(current()).extracting(WaitingList::getDemographicNo).doesNotHaveDuplicates().doesNotContain(101);
    }

    @Test
    void shouldRenameAndRemoveTheListsOfItsOwnGroupOnly_forEveryGroup() {
        int other = createList("FAKE other " + System.nanoTime());
        String name = lists.find(list).getName();

        assertThat(names.rename("FAKE-B", other, "FAKE taken")).isEqualTo(Outcome.NO_SUCH_LIST);
        assertThat(names.remove("FAKE-B", other)).isEqualTo(Outcome.NO_SUCH_LIST);
        assertThat(names.remove("", other)).isEqualTo(Outcome.NO_SUCH_LIST);
        assertThat(names.rename(GROUP, other, name)).isEqualTo(Outcome.NAME_EXISTS);
        assertThat(names.remove(GROUP, list)).as("patients are on it").isEqualTo(Outcome.IN_USE);
        assertThat(lists.find(other)).returns("N", WaitingListName::getIsHistory)
                .satisfies(kept -> assertThat(kept.getName()).startsWith("FAKE other"));

        String changed = "FAKE changed " + System.nanoTime();
        assertThat(names.rename(GROUP, other, changed)).isEqualTo(Outcome.DONE);
        assertThat(lists.find(other).getName()).isEqualTo(changed);
        assertThat(names.remove(GROUP, other)).isEqualTo(Outcome.DONE);
        assertThat(lists.find(other).getIsHistory()).as("kept as history").isEqualTo("Y");
        assertThat(names.rename(GROUP, other, "FAKE late")).as("removed meanwhile").isEqualTo(Outcome.NO_SUCH_LIST);
    }

    @Test
    void shouldStoreNothing_withoutAUsableNameOrGroup() {
        long before = lists.countActiveWatingListNames();
        String name = lists.find(list).getName();

        assertThat(names.create("", "FAKE", "999998")).isEqualTo(Outcome.NO_GROUP);
        assertThat(names.create(null, "FAKE", "999998")).isEqualTo(Outcome.NO_GROUP);
        assertThat(names.create(GROUP, " ", "999998")).isEqualTo(Outcome.NO_NAME);
        assertThat(names.create(GROUP, "N".repeat(81), "999998")).isEqualTo(Outcome.NAME_TOO_LONG);
        assertThat(names.create(GROUP, name, "999998")).isEqualTo(Outcome.NAME_EXISTS);
        assertThat(names.rename(GROUP, 0, "FAKE")).isEqualTo(Outcome.NO_LIST_CHOSEN);
        assertThat(names.rename(GROUP, list, "")).isEqualTo(Outcome.NO_NAME);
        assertThat(names.remove(GROUP, 0)).isEqualTo(Outcome.NO_LIST_CHOSEN);

        assertThat(lists.countActiveWatingListNames()).isEqualTo(before);
        assertThat(lists.find(list).getName()).isEqualTo(name);
        assertThat(names.create(GROUP, "𝐀".repeat(80), "999998")).as("the longest name").isEqualTo(Outcome.DONE);
        assertThat(names.create("FAKE-B", name, "999998")).as("another group").isEqualTo(Outcome.DONE);
        assertThat(lists.findCurrentByNameAndGroup(name, "FAKE-B")).singleElement()
                .returns("999998", WaitingListName::getProviderNo);
        lists.findCurrentByGroup("FAKE-B").forEach(made -> names.remove("FAKE-B", made.getId()));
        lists.findCurrentByNameAndGroup("𝐀".repeat(80), GROUP).forEach(made -> names.remove(GROUP, made.getId()));
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {

        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("waiting_list");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(WaitingList.class.getName(), WaitingListName.class.getName()));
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

        @Bean
        WaitingListNameDao waitingListNameDao() {
            return new WaitingListNameDaoImpl();
        }

        @Bean
        WaitingListService waitingListService(WaitingListNameDao lists, WaitingListDao entries) {
            return new WaitingListService(new WaitingListAvailabilityService(lists), lists, entries);
        }

        @Bean
        WaitingListNameService waitingListNameService(WaitingListNameDao lists, WaitingListDao entries) {
            return new WaitingListNameService(lists, entries);
        }
    }
}
