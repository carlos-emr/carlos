/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A named MariaDB lock survives commit unless Spring calls the owner's completion hook. */
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@Tag("integration")
@Tag("dao")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TeleplanRemittanceLocksDaoIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager manager;
    @Autowired @Qualifier("dataSource") private DataSource source;
    @Autowired private PlatformTransactionManager transactionManager;

    enum Outcome { COMMIT, ROLLBACK, FAILURE }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void shouldAllowAnotherSessionToReacquireTheFolio_afterTransactionCompletion(Outcome outcome) throws Exception {
        String folio = UUID.randomUUID().toString();
        try (Connection observer = source.getConnection()) {
            String identity = observer.getCatalog().toLowerCase(Locale.ROOT) + ":" + folio;
            String key = "carlos:c12:" + DigestUtils.sha256Hex(identity).substring(0, 32);
            assertThat(lockResult(observer, "SELECT IS_FREE_LOCK(?)", key)).isOne();

            Runnable work = () -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                TeleplanRemittanceLocks.acquire(manager, source, folio);
                assertThat(lockResult(observer, "SELECT GET_LOCK(?, 0)", key)).isZero();
                if (outcome == Outcome.ROLLBACK) status.setRollbackOnly();
                if (outcome == Outcome.FAILURE) throw new IllegalStateException("synthetic import failure");
            });
            if (outcome == Outcome.FAILURE) {
                assertThatThrownBy(work::run).isInstanceOf(IllegalStateException.class)
                        .hasMessage("synthetic import failure");
            } else {
                work.run();
            }

            assertThat(lockResult(observer, "SELECT GET_LOCK(?, 0)", key)).isOne();
            assertThat(lockResult(observer, "SELECT RELEASE_LOCK(?)", key)).isOne();
        }
    }

    private static int lockResult(Connection connection, String sql, String key) {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                int result = rows.getInt(1);
                assertThat(rows.wasNull()).isFalse();
                return result;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
