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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ChartSpaceStoredLayout;
import jakarta.persistence.EntityManager;
import org.h2.tools.RunScript;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for {@link ChartSpaceStoredLayoutDaoImpl} (#4349) on an isolated H2 database
 * built from the real Flyway migration, so the entity is checked against the shipped DDL.
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("dao")
@DisplayName("ChartSpace stored layout persistence")
class ChartSpaceStoredLayoutDaoIntegrationTest {

    private static final Path MIGRATION = Path.of("database/mysql/migration/common/V1.0.59.77__chartspace_layout.sql");

    private SessionFactory factory;
    private String url;

    @BeforeEach
    void setUp() throws Exception {
        url = "jdbc:h2:mem:chartspace-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";
        try (var connection = DriverManager.getConnection(url); var reader = Files.newBufferedReader(MIGRATION)) {
            RunScript.execute(connection, reader);
            // The provider row lockProvider takes first; only its key matters here.
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE provider (provider_no VARCHAR(6) NOT NULL PRIMARY KEY)");
                statement.execute("INSERT INTO provider (provider_no) VALUES ('1002'), ('1003')");
            }
        }
        factory = new Configuration().addAnnotatedClass(ChartSpaceStoredLayout.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.hbm2ddl.auto", "validate")
                .setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (factory != null) {
            factory.close();
        }
        try (var connection = DriverManager.getConnection(url); var statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        }
    }

    private static ChartSpaceStoredLayoutDaoImpl dao(EntityManager em) {
        ChartSpaceStoredLayoutDaoImpl dao = new ChartSpaceStoredLayoutDaoImpl();
        dao.entityManager = em;
        return dao;
    }

    private void inTransaction(Consumer<ChartSpaceStoredLayoutDaoImpl> work) {
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            work.accept(dao(em));
            em.getTransaction().commit();
        }
    }

    private ChartSpaceStoredLayout read(java.util.function.Function<ChartSpaceStoredLayoutDaoImpl, ChartSpaceStoredLayout> find) {
        try (var em = factory.createEntityManager()) {
            return find.apply(dao(em));
        }
    }

    @Test
    @DisplayName("should keep one clinic row and one row per provider, replacing each on a second save")
    void shouldKeepOneRowPerOwner_replacingOnSave() {
        inTransaction(dao -> {
            dao.saveClinic("{\"clinic\":1}", "1001");
            dao.saveProvider("1002", "{\"provider\":1}");
            dao.saveProvider("1003", "{\"provider\":3}");
        });
        inTransaction(dao -> {
            dao.saveClinic("{\"clinic\":2}", "1004");
            dao.saveProvider("1002", "{\"provider\":2}");
        });

        ChartSpaceStoredLayout clinic = read(ChartSpaceStoredLayoutDaoImpl::findClinic);
        assertThat(clinic.getScope()).isEqualTo(ChartSpaceStoredLayout.SCOPE_CLINIC);
        assertThat(clinic.getProviderNo()).isEmpty();
        assertThat(clinic.getLayoutJson()).isEqualTo("{\"clinic\":2}");
        assertThat(clinic.getLastUpdateUser()).isEqualTo("1004");
        assertThat(clinic.getLastUpdateDate()).isNotNull();

        ChartSpaceStoredLayout own = read(dao -> dao.findProvider("1002"));
        assertThat(own.getScope()).isEqualTo(ChartSpaceStoredLayout.SCOPE_PROVIDER);
        assertThat(own.getLayoutJson()).isEqualTo("{\"provider\":2}");
        assertThat(own.getLastUpdateUser()).isEqualTo("1002");
        assertThat(read(dao -> dao.findProvider("1003")).getLayoutJson()).isEqualTo("{\"provider\":3}");

        try (var em = factory.createEntityManager()) {
            Number rows = (Number) em.createNativeQuery("SELECT COUNT(*) FROM chartspace_layout").getSingleResult();
            assertThat(rows.intValue()).isEqualTo(3);
        }
    }

    @Test
    @DisplayName("should find nothing for an owner without a layout")
    void shouldFindNothing_whenNoLayoutStored() {
        assertThat(read(ChartSpaceStoredLayoutDaoImpl::findClinic)).isNull();
        assertThat(read(dao -> dao.findProvider("1002"))).isNull();
    }

    @Test
    @DisplayName("should delete only the named owner's row, and report whether one was there")
    void shouldDelete_onlyTheNamedOwner() {
        inTransaction(dao -> {
            dao.saveClinic("{}", "1001");
            dao.saveProvider("1002", "{}");
            dao.saveProvider("1003", "{}");
        });
        boolean[] deleted = new boolean[3];
        inTransaction(dao -> {
            deleted[0] = dao.deleteProvider("1002");
            deleted[1] = dao.deleteProvider("1002");
            deleted[2] = dao.deleteClinic();
        });

        assertThat(deleted).containsExactly(true, false, true);
        assertThat(read(dao -> dao.findProvider("1002"))).isNull();
        assertThat(read(dao -> dao.findProvider("1003"))).isNotNull();
        assertThat(read(ChartSpaceStoredLayoutDaoImpl::findClinic)).isNull();
    }

    @Test
    @DisplayName("should refuse a missing, blank or over-long provider before touching the database")
    void shouldRefuse_whenProviderInvalid() {
        try (var em = factory.createEntityManager()) {
            ChartSpaceStoredLayoutDaoImpl dao = dao(em);
            assertThatThrownBy(() -> dao.findProvider(null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> dao.saveProvider(" ", "{}")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.saveClinic("{}", "1234567")).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("should let the table refuse a clinic row with a provider or a provider row without one")
    void shouldRefuseInconsistentOwner_atTheDatabase() throws Exception {
        try (var connection = DriverManager.getConnection(url); var statement = connection.createStatement()) {
            assertThatThrownBy(() -> statement.execute("INSERT INTO chartspace_layout "
                    + "(scope, provider_no, layout_json, lastUpdateUser, lastUpdateDate) "
                    + "VALUES ('clinic', '1002', '{}', '1002', CURRENT_TIMESTAMP)")).isInstanceOf(java.sql.SQLException.class);
            assertThatThrownBy(() -> statement.execute("INSERT INTO chartspace_layout "
                    + "(scope, provider_no, layout_json, lastUpdateUser, lastUpdateDate) "
                    + "VALUES ('provider', '', '{}', '1002', CURRENT_TIMESTAMP)")).isInstanceOf(java.sql.SQLException.class);
            assertThatThrownBy(() -> statement.execute("INSERT INTO chartspace_layout "
                    + "(scope, provider_no, layout_json, lastUpdateUser, lastUpdateDate) "
                    + "VALUES ('everyone', '', '{}', '1002', CURRENT_TIMESTAMP)")).isInstanceOf(java.sql.SQLException.class);
        }
    }

    @Test
    @DisplayName("should leave stored layouts intact when the migration runs again")
    void shouldKeepRows_whenMigrationReplayed() throws Exception {
        inTransaction(dao -> dao.saveProvider("1002", "{\"kept\":true}"));
        try (var connection = DriverManager.getConnection(url); var reader = Files.newBufferedReader(MIGRATION)) {
            RunScript.execute(connection, reader);
        }

        assertThat(read(dao -> dao.findProvider("1002")).getLayoutJson()).isEqualTo("{\"kept\":true}");
    }

    @Test
    @DisplayName("should return the stored document under lock, and let a read after a write in the same transaction see the write")
    void shouldLockAndRead_theCurrentDocument() {
        assertThat(lockedRead(dao -> dao.lockProvider("1002"))).as("nothing stored").isNull();
        inTransaction(dao -> {
            dao.saveClinic("{\"clinic\":1}", "1001");
            dao.saveProvider("1002", "{\"provider\":1}");
        });

        String[] seen = new String[3];
        inTransaction(dao -> {
            seen[0] = dao.lockClinic();
            seen[1] = dao.lockProvider("1002");
            dao.saveProvider("1002", "{\"provider\":2}");
            seen[2] = dao.findProvider("1002").getLayoutJson();
        });

        assertThat(seen).containsExactly("{\"clinic\":1}", "{\"provider\":1}", "{\"provider\":2}");
    }

    @Test
    @DisplayName("should refuse to create a layout where one is already stored, rather than overwrite it")
    void shouldRefuseCreate_whenALayoutIsAlreadyStored() {
        inTransaction(dao -> {
            dao.createProvider("1002", "{\"first\":true}");
            dao.createClinic("{\"first\":true}", "1001");
        });

        assertThatThrownBy(() -> inTransaction(dao -> dao.createProvider("1002", "{\"second\":true}")))
                .isInstanceOf(jakarta.persistence.PersistenceException.class);
        assertThatThrownBy(() -> inTransaction(dao -> dao.createClinic("{\"second\":true}", "1001")))
                .isInstanceOf(jakarta.persistence.PersistenceException.class);
        assertThat(read(dao -> dao.findProvider("1002")).getLayoutJson()).isEqualTo("{\"first\":true}");
        assertThat(read(ChartSpaceStoredLayoutDaoImpl::findClinic).getLayoutJson()).isEqualTo("{\"first\":true}");
    }

    @Test
    @DisplayName("should make a second writer wait for the first one's lock, then read what it stored")
    void shouldSerialiseWriters_onTheProviderLock() throws Exception {
        inTransaction(dao -> dao.saveProvider("1002", "{\"n\":0}"));
        var lockedByFirst = new java.util.concurrent.CountDownLatch(1);
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).lockProvider("1002")).isEqualTo("{\"n\":0}");
            lockedByFirst.countDown();
            var second = executor.submit(() -> {
                lockedByFirst.await();
                return lockedRead(dao -> dao.lockProvider("1002"));
            });
            // Give the second writer time to reach the lock; it must not get past it before the commit.
            Thread.sleep(300);
            assertThat(second.isDone()).as("blocked on the first writer's lock").isFalse();
            dao(em).saveProvider("1002", "{\"n\":1}");
            em.getTransaction().commit();

            assertThat(second.get(20, java.util.concurrent.TimeUnit.SECONDS))
                    .as("the second check sees the first write, so it cannot pass with the old version")
                    .isEqualTo("{\"n\":1}");
        } finally {
            executor.shutdownNow();
        }
    }

    private String lockedRead(java.util.function.Function<ChartSpaceStoredLayoutDaoImpl, String> lock) {
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            String json = lock.apply(dao(em));
            em.getTransaction().commit();
            return json;
        }
    }
}
