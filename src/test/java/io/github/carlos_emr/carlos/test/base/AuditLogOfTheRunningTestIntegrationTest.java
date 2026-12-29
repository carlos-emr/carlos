/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogActionTestHooks;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link LogAction} looks its DAO up once and keeps it for the life of the JVM. A test class that ran
 * earlier in the same JVM may have left a mock there, and audit rows would then vanish without an error.
 *
 * @since 2026-12-26
 */
@Tag("integration")
@Tag("dao")
@DisplayName("Audit rows of a test that uses the Spring context")
class AuditLogOfTheRunningTestIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "984590";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @BeforeAll
    static void leaveTheDaoOfAnotherTestClass() {
        LogActionTestHooks.useOscarLogDao(mock(OscarLogDao.class));
    }

    @Test
    @DisplayName("should reach the database of the running test after another class left its own audit DAO")
    void shouldReachTheDatabase_afterAnotherClassLeftItsOwnAuditDao() {
        LogAction.addLogStrict(PROVIDER, "read", "FAKE", "1", "127.0.0.1", null, null);
        entityManager.flush();

        assertThat(entityManager.createQuery("SELECT l FROM OscarLog l WHERE l.providerNo = :provider", OscarLog.class)
                .setParameter("provider", PROVIDER).getResultList()).hasSize(1);
    }
}
