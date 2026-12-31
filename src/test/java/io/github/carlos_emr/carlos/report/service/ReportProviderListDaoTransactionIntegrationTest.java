/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.github.carlos_emr.carlos.billings.ca.bc.service.LockWaitObserver;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService.Member;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A list is stored whole or not at all, also when two people save it at the same moment. The test has no transaction of its
 * own, so that the service begins and ends its transactions as in the application. The case with two connections needs MariaDB,
 * see {@code docs/test/hibernate-mariadb-regressions.md}: a waiting delete of H2 does not see what the other one stored.
 *
 * @since 2026-12-31
 */
@DisplayName("Transactions of the provider list of a report")
@Tag("integration")
@Tag("report")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReportProviderListDaoTransactionIntegrationTest extends CarlosTestBase {

    private static final String REPORT = "FAKE transactions";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;
    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private ReportProviderDao providers;
    private ReportProviderListService lists;

    @BeforeEach
    void storeList() {
        lists = beans.createBean(ReportProviderListService.class);
        lists.replace(REPORT, List.of(new Member("999998", "A"), new Member("999997", "A")));
    }

    @AfterEach
    void removeList() {
        lists.replace(REPORT, List.of());
    }

    @Test
    @DisplayName("should keep the old list when the new one breaks off after its first provider")
    void shouldKeepOldList_whenStoringBreaksOff() {
        List<Member> breaksOff = Arrays.asList(new Member("999996", "B"), null);

        assertThatThrownBy(() -> lists.replace(REPORT, breaksOff)).isInstanceOf(NullPointerException.class);

        assertThat(stored()).containsExactlyInAnyOrder("999998|A", "999997|A");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
    @DisplayName("should let the second of two saves wait for the first one and replace its list")
    void shouldKeepSecondListAlone_whenTheFirstIsNotYetCommitted() throws Exception {
        AtomicReference<Future<?>> second = new AtomicReference<>();
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            lists.replace(REPORT, new AbstractList<>() {
                @Override
                public Member get(int index) {
                    if (index == 1) {
                        // The first provider of this list is stored, the transaction of the service is open.
                        second.set(colleague.submit(() -> lists.replace(REPORT, List.of(new Member("999998", "C")))));
                        entities.unwrap(Session.class).doWork(first -> LockWaitObserver.awaitBlockedBy(first, second.get(), "The second save did not wait"));
                    }
                    return new Member(index == 0 ? "999996" : "999995", "B");
                }

                @Override
                public int size() {
                    return 2;
                }
            });
            second.get().get(30, TimeUnit.SECONDS);
        }

        assertThat(stored()).containsExactly("999998|C");
    }

    private List<String> stored() {
        return providers.findByAction(REPORT).stream().map(row -> row.getProviderNo() + "|" + row.getTeam()).toList();
    }
}
