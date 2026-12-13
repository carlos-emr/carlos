/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.admin.service;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Tag("security")
class ClinicRoleAdministrationConcurrencyIntegrationTest extends CarlosTestBase {
    @Autowired private SecRoleDao roles;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext private EntityManager entityManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldReadTheCommittedRoleStateBeforeTheSecondAdministrativeWrite() throws Exception {
        var tx = new TransactionTemplate(transactions);
        String originalName = "clinic-" + UUID.randomUUID().toString().substring(0, 8);
        int id = tx.execute(status -> {
            SecRole role = new SecRole();
            role.setName(originalName);
            entityManager.persist(role);
            return role.getId();
        });
        var firstHasLock = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var allowCommit = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> tx.executeWithoutResult(status -> {
                roles.lockRoleAdministration();
                firstHasLock.countDown();
                await(allowCommit);
                entityManager.find(SecRole.class, id).setName(originalName + "-updated");
            }));
            await(firstHasLock);
            var second = threads.submit(() -> tx.execute(status -> {
                secondStarted.countDown();
                roles.lockRoleAdministration();
                return entityManager.find(SecRole.class, id).getName();
            }));
            try {
                await(secondStarted);
                assertThatThrownBy(() -> second.get(250, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            } finally {
                allowCommit.countDown();
            }
            first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(originalName + "-updated");
        } finally {
            allowCommit.countDown();
            tx.executeWithoutResult(status -> entityManager.remove(entityManager.find(SecRole.class, id)));
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
