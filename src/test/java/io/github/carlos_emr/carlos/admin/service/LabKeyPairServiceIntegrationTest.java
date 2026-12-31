/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeyStatus;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeys;
import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.OscarKeyDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDaoImpl;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

/**
 * Refusing a program because the key pair of CARLOS is missing or damaged leaves no {@code publicKeys} row, so that a
 * retry with the same name succeeds (#6009).
 *
 * <p>This uses an isolated harness instead of the full {@code CarlosTestBase} context, whose persistence unit does not
 * map {@link OscarKey}: a unique H2 database (MySQL mode), the production classes behind real Spring transaction
 * proxies, and real commits.</p>
 *
 * <p>The two tables are the {@code CREATE TABLE} statements of the Flyway baseline, as in
 * {@code FrmRecordCheckboxRoundTripIntegrationTest}, not a schema Hibernate generates from the
 * entities: the entities declare no column lengths, so a generated {@code oscarKeys.privKey}
 * would be {@code VARCHAR(255)} and refuse the RSA-2048 key the shipped {@code TEXT} column
 * holds. The database is destroyed when the class closes its last connection.</p>
 *
 * @since 2026-11-09
 */
@Tag("integration")
@Tag("lab")
@DisplayName("Key pairs of the programs that upload labs, against a real database")
class LabKeyPairServiceIntegrationTest {

    private static final String SERVICE = "fake-lab.integration";
    private static final LoggedInInfo USER = new LoggedInInfo();
    private static final Path BASELINE = Path.of("database/mysql/migration/common/V1__baseline_schema.sql");

    /** Held open for the whole class: the in-memory database lives until it closes. */
    private static Connection keeper;
    private static EntityManagerFactory factory;
    private static AnnotationConfigApplicationContext context;

    private LabKeyPairService keys;
    private MockedStatic<LogAction> audit;

    /** Turns on the {@code @Transactional} proxies the DAO classes rely on in production. */
    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TransactionConfig {
    }

    @BeforeAll
    static void openDatabase() throws SQLException, IOException {
        String url = "jdbc:h2:mem:keypairgen_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false";
        keeper = DriverManager.getConnection(url, "sa", "");
        createBaselineTables("oscarKeys", "publicKeys");

        factory = new org.hibernate.cfg.Configuration()
                .addAnnotatedClass(OscarKey.class)
                .addAnnotatedClass(PublicKey.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "sa")
                .setProperty("hibernate.connection.password", "")
                .setProperty("hibernate.hbm2ddl.auto", "none")
                .setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();

        context = new AnnotationConfigApplicationContext();
        // The DAOs inject @PersistenceContext(unitName = "entityManagerFactory"), resolved by bean name.
        context.getBeanFactory().registerSingleton("entityManagerFactory", factory);
        context.registerBean("transactionManager", JpaTransactionManager.class, () -> new JpaTransactionManager(factory));
        context.register(TransactionConfig.class);
        context.registerBean(PublicKeyDaoImpl.class);
        context.registerBean(OscarKeyDaoImpl.class);
        context.registerBean(LabKeyPairService.class);
        context.refresh();
    }

    @AfterAll
    static void closeDatabase() throws SQLException {
        if (context != null) {
            context.close();
        }
        if (factory != null) {
            factory.close();
        }
        if (keeper != null) {
            keeper.close();
        }
    }

    /**
     * Creates each named table from its {@code CREATE TABLE} statement in the baseline schema. A
     * statement runs from its opening line to the first line that starts with the closing
     * parenthesis; the trailing {@code ENGINE=...} options are MySQL-only and are dropped.
     */
    private static void createBaselineTables(String... tables) throws IOException, SQLException {
        String baseline = Files.readString(BASELINE, StandardCharsets.UTF_8);
        try (Statement statement = keeper.createStatement()) {
            for (String table : tables) {
                int start = baseline.indexOf("CREATE TABLE `" + table + "` (");
                assertThat(start).as("CREATE TABLE of " + table + " in the baseline schema").isGreaterThanOrEqualTo(0);
                int end = baseline.indexOf("\n)", start);
                assertThat(end).as("end of the CREATE TABLE of " + table).isGreaterThan(start);
                statement.execute(baseline.substring(start, end + 2));
            }
        }
    }

    @BeforeEach
    void findTheService() {
        keys = context.getBean(LabKeyPairService.class);
        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void clearKeys() {
        audit.close();
        var em = factory.createEntityManager();
        try {
            em.getTransaction().begin();
            em.createQuery("DELETE FROM PublicKey").executeUpdate();
            em.createQuery("DELETE FROM OscarKey").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private static long clientKeyRows() {
        var em = factory.createEntityManager();
        try {
            return em.createQuery("SELECT COUNT(k) FROM PublicKey k WHERE k.service = :service", Long.class)
                    .setParameter("service", SERVICE).getSingleResult();
        } finally {
            em.close();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "FAKE not a key")
    void shouldPreserveClientName_whenTheStoredServerPrivateKeyIsNoKey(String privateKey) {
        verifyDamageRefusesClientKey(key -> key.setPrivateKey(privateKey));
    }

    @Test
    void shouldPreserveClientName_whenTheStoredServerPublicKeyIsTruncated() {
        verifyDamageRefusesClientKey(key -> key.setPublicKey(key.getPublicKey().substring(0, 16)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?", "\r\n"})
    void shouldReturnCanonicalServerPublicKey_whenStoredTextContainsExtraCharacters(String separator) {
        assertThat(keys.createCarlosKeys(USER)).isTrue();
        String canonicalPublicKey = context.getBean(OscarKeyDao.class).find("oscar").getPublicKey();
        var em = factory.createEntityManager();
        try {
            em.getTransaction().begin();
            em.find(OscarKey.class, "oscar").setPublicKey(
                    canonicalPublicKey.substring(0, 16) + separator + canonicalPublicKey.substring(16));
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        ClientKeys result = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CREATED);
        assertThat(result.carlosPublicKey()).isEqualTo(canonicalPublicKey);
        assertThat(clientKeyRows()).isOne();
    }

    private void verifyDamageRefusesClientKey(Consumer<OscarKey> damage) {
        assertThat(keys.createCarlosKeys(USER)).isTrue();
        var em = factory.createEntityManager();
        try {
            em.getTransaction().begin();
            damage.accept(em.find(OscarKey.class, "oscar"));
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        ClientKeys result = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(result.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_UNUSABLE);
        assertThat(result.clientPrivateKey()).isNull();
        assertThat(result.carlosPublicKey()).isNull();
        assertThat(clientKeyRows()).isZero();
    }

    @Test
    @DisplayName("should leave no client key row and allow a retry once the CARLOS key exists")
    void shouldAllowRetry_whenFirstAttemptFoundNoCarlosKey() {
        ClientKeys refused = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(refused.status()).isEqualTo(ClientKeyStatus.CARLOS_KEY_MISSING);
        assertThat(clientKeyRows()).isZero();

        assertThat(keys.createCarlosKeys(USER)).isTrue();
        ClientKeys retried = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(retried.status()).isEqualTo(ClientKeyStatus.CREATED);
        assertThat(clientKeyRows()).isOne();

        var em = factory.createEntityManager();
        try {
            PublicKey stored = em.find(PublicKey.class, SERVICE);
            OscarKey carlos = em.find(OscarKey.class, "oscar");
            assertThat(retried.clientPrivateKey()).isEqualTo(stored.getBase64EncodedPrivateKey());
            assertThat(retried.carlosPublicKey()).isNotBlank().isEqualTo(carlos.getPublicKey());
            assertThat(stored.getType()).isEqualTo("CML");
        } finally {
            em.close();
        }
    }

    @Test
    @DisplayName("should refuse the name and keep the first key when the service name is already stored")
    void shouldKeepTheFirstKey_whenServiceNameAlreadyStored() {
        assertThat(keys.createCarlosKeys(USER)).isTrue();
        ClientKeys first = keys.createClientKeys(USER, SERVICE, "CML");

        ClientKeys second = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(first.status()).isEqualTo(ClientKeyStatus.CREATED);
        assertThat(second.status()).isEqualTo(ClientKeyStatus.NAME_TAKEN);
        assertThat(clientKeyRows()).isOne();
        var em = factory.createEntityManager();
        try {
            assertThat(em.find(PublicKey.class, SERVICE).getBase64EncodedPrivateKey()).isEqualTo(first.clientPrivateKey());
        } finally {
            em.close();
        }
    }

    @Test
    void shouldStoreNoPair_withoutItsRowInTheAuditLog() {
        assertThat(keys.createCarlosKeys(USER)).isTrue();
        IllegalStateException failure = new IllegalStateException("FAKE audit failure");
        audit.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), any(), any(), any(), any(), any())).thenThrow(failure);

        assertThatThrownBy(() -> keys.createClientKeys(USER, SERVICE, "CML")).isSameAs(failure);

        assertThat(clientKeyRows()).isZero();
    }

    @Test
    void shouldGiveTheSamePairAgain_forARepeatedForm() {
        keys.createCarlosKeys(USER);
        ClientKeys first = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(keys.storedClientKeys(SERVICE)).contains(first);
        assertThat(clientKeyRows()).isOne();
    }

    @Test
    void shouldKeepTheKeysOfTheProgram_whenItsSpecialistChanges() {
        assertThat(keys.createCarlosKeys(USER)).isTrue();
        ClientKeys created = keys.createClientKeys(USER, SERVICE, "CML");

        assertThat(keys.matchSpecialist(SERVICE, 7)).isTrue();
        assertThat(keys.findClientKeys(SERVICE).getMatchingProfessionalSpecialistId()).isEqualTo(7);
        assertThat(keys.matchSpecialist(SERVICE, null)).isTrue();

        PublicKey stored = keys.findClientKeys(SERVICE);
        assertThat(stored.getMatchingProfessionalSpecialistId()).isNull();
        assertThat(stored.getType()).isEqualTo("CML");
        assertThat(stored.getBase64EncodedPrivateKey()).isEqualTo(created.clientPrivateKey());
    }
}
