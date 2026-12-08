/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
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

import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Permission;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;

/**
 * OAuth 1.0a consent and request-token exchange against a real database, with a second JDBC
 * connection playing the concurrent request (issue #6854 review).
 *
 * <p>On MariaDB 11.8 ({@code innodb_snapshot_isolation=ON}), a transaction that read the request
 * token with a plain snapshot read and then updated or deleted it after another transaction had
 * changed it failed with error 1020, which reached the client as HTTP 500. The consent and exchange
 * paths now take a row lock as their first read, so the concurrent request is waited for and its
 * outcome reported: 409 for a token another request approved, 400 (consent) or 401 (exchange) for
 * a token that is gone. The {@code dateCreated} issue time, declared {@code ON UPDATE
 * CURRENT_TIMESTAMP}, must survive consent so approval never extends the one-hour expiry.</p>
 *
 * <p>Runs on H2 by default and on physical MariaDB when {@code CARLOS_TEST_MARIADB_DAO=true}
 * (the CI MariaDB DAO lane). The table keeps the production {@code dateCreated} definition in
 * both cases.</p>
 *
 * @since 2026-12-07
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ServiceRequestTokenDaoMariaDbIntegrationTest.Config.class)
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@Tag("security")
@DisplayName("OAuth request-token consent and exchange under concurrent requests")
class ServiceRequestTokenDaoMariaDbIntegrationTest extends CarlosUnitTestBase {

    private static final String CONSUMER_KEY = "FAKE-consumer-6854";
    private static final Timestamp ISSUED = Timestamp.valueOf("2026-01-01 08:00:00");
    private static final ExecutorService REQUESTS = Executors.newFixedThreadPool(2);

    @Autowired private OscarOAuthDataProvider provider;
    @Autowired private ServiceClientDao serviceClientDao;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DataSource dataSource;

    private int clientId;

    @BeforeEach
    void seedClientAndProductionColumn() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);
            // The generated schema does not know the production column's auto-update clause.
            // Restore it so the timestamp assertions exercise the real behaviour on either schema.
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE ServiceRequestToken MODIFY dateCreated "
                        + "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP");
            }
            try (PreparedStatement find = connection.prepareStatement(
                    "SELECT id FROM ServiceClient WHERE clientKey = ?")) {
                find.setString(1, CONSUMER_KEY);
                try (ResultSet rows = find.executeQuery()) {
                    if (rows.next()) {
                        clientId = rows.getInt(1);
                        return;
                    }
                }
            }
        }
        ServiceClient client = new ServiceClient();
        client.setKey(CONSUMER_KEY);
        client.setSecret("FAKE-consumer-secret");
        client.setName("FAKE partner");
        client.setUri("https://partner.example");
        client.setLifetime(3600);
        new TransactionTemplate(transactions).executeWithoutResult(status -> serviceClientDao.persist(client));
        clientId = client.getId();
    }

    @AfterAll
    static void stopRequests() {
        REQUESTS.shutdownNow();
    }

    @Test
    @DisplayName("should keep the token issue time when consent sets the verifier")
    void shouldPreserveIssueTime_whenConsentSetsVerifier() throws Exception {
        String token = pendingToken();

        String verifier = provider.finalizeAuthorization(requestToken(token), "999998");

        assertThat(verifier).isNotBlank();
        assertThat(column(token, "verifier")).isEqualTo(verifier);
        assertThat(column(token, "providerNo")).isEqualTo("999998");
        assertThat(issuedAt(token)).isEqualTo(ISSUED);

        String anonymous = pendingToken();
        provider.finalizeAuthorization(requestToken(anonymous), null);
        assertThat(issuedAt(anonymous)).isEqualTo(ISSUED);
    }

    @Test
    @DisplayName("should answer 409 when a concurrent request approved the token first")
    void shouldRejectWith409_whenConcurrentConsentApprovedFirst() throws Exception {
        String token = pendingToken();

        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (PreparedStatement approve = other.prepareStatement(
                    "UPDATE ServiceRequestToken SET verifier = ?, dateCreated = dateCreated WHERE tokenId = ?")) {
                approve.setString(1, "FAKE-other-verifier");
                approve.setString(2, token);
                assertThat(approve.executeUpdate()).isEqualTo(1);
            }
            CompletableFuture<Integer> consent = consentStatus(token);
            assertBlockedOnRowLock(consent);
            other.commit();

            assertThat(consent.get(30, TimeUnit.SECONDS)).isEqualTo(409);
        }
        assertThat(column(token, "verifier")).isEqualTo("FAKE-other-verifier");
        assertThat(issuedAt(token)).isEqualTo(ISSUED);
    }

    @Test
    @DisplayName("should answer 400 when a concurrent request consumed or expired the token")
    void shouldRejectWith400_whenConcurrentRequestDeletedToken() throws Exception {
        String token = pendingToken();

        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (PreparedStatement delete = other.prepareStatement(
                    "DELETE FROM ServiceRequestToken WHERE tokenId = ?")) {
                delete.setString(1, token);
                assertThat(delete.executeUpdate()).isEqualTo(1);
            }
            CompletableFuture<Integer> consent = consentStatus(token);
            assertBlockedOnRowLock(consent);
            other.commit();

            assertThat(consent.get(30, TimeUnit.SECONDS)).isEqualTo(400);
        }
        assertThat(rowCount(token)).isZero();
    }

    @Test
    @DisplayName("should make a later concurrent approval wait and then find the token already approved")
    void shouldSerializeLaterApproval_behindConsentRowLock() throws Exception {
        String token = pendingToken();
        TransactionTemplate consentTransaction = new TransactionTemplate(transactions);

        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            @SuppressWarnings("unchecked")
            CompletableFuture<Integer>[] competitor = new CompletableFuture[1];
            String verifier = consentTransaction.execute(status -> {
                // finalizeAuthorization joins this transaction, so its row lock is still held here.
                String issued = provider.finalizeAuthorization(requestToken(token), "999998");
                competitor[0] = CompletableFuture.supplyAsync(() -> {
                    try (PreparedStatement approve = other.prepareStatement(
                            "UPDATE ServiceRequestToken SET verifier = ?, dateCreated = dateCreated "
                                    + "WHERE tokenId = ? AND (verifier IS NULL OR verifier = '')")) {
                        approve.setString(1, "FAKE-late-verifier");
                        approve.setString(2, token);
                        return approve.executeUpdate();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }, REQUESTS);
                assertBlockedOnRowLock(competitor[0]);
                return issued;
            });

            assertThat(competitor[0].get(30, TimeUnit.SECONDS)).isZero();
            other.commit();
            assertThat(column(token, "verifier")).isEqualTo(verifier);
        }
    }

    @Test
    @DisplayName("should answer 401 when a concurrent exchange consumed the request token first")
    void shouldRejectExchangeWith401_whenConcurrentExchangeConsumedToken() throws Exception {
        String token = pendingToken();
        provider.finalizeAuthorization(requestToken(token), "999998");

        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (PreparedStatement consume = other.prepareStatement(
                    "DELETE FROM ServiceRequestToken WHERE tokenId = ?")) {
                consume.setString(1, token);
                assertThat(consume.executeUpdate()).isEqualTo(1);
            }
            CompletableFuture<Integer> exchange = CompletableFuture.supplyAsync(() -> {
                try {
                    provider.createAccessToken(requestToken(token));
                    return 200;
                } catch (OAuth1Exception e) {
                    return e.getHttpCode();
                }
            }, REQUESTS);
            assertBlockedOnRowLock(exchange);
            other.commit();

            assertThat(exchange.get(30, TimeUnit.SECONDS)).isEqualTo(401);
        }
    }

    @Test
    @DisplayName("should exchange an approved token once and refuse the second exchange")
    void shouldExchangeOnce_whenTokenApproved() throws Exception {
        String token = pendingToken();
        provider.finalizeAuthorization(requestToken(token), "999998");

        assertThat(provider.createAccessToken(requestToken(token)).getTokenKey()).isNotBlank();
        assertThat(rowCount(token)).isZero();
        assertThatThrownBy(() -> provider.createAccessToken(requestToken(token)))
                .isInstanceOf(OAuth1Exception.class)
                .satisfies(e -> assertThat(((OAuth1Exception) e).getHttpCode()).isEqualTo(401));
    }

    /** The consent outcome as the HTTP status AuthorizeResource would return. */
    private CompletableFuture<Integer> consentStatus(String token) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                provider.finalizeAuthorization(requestToken(token), "999998");
                return 200;
            } catch (OAuth1Exception e) {
                return e.getHttpCode();
            }
        }, REQUESTS);
    }

    /** Proves the request really waited on the other connection's row lock instead of racing past it. */
    private static void assertBlockedOnRowLock(CompletableFuture<?> request) {
        try {
            Thread.sleep(750);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for the row lock", e);
        }
        assertThat(request).as("the request must wait for the concurrent transaction's row lock").isNotDone();
    }

    private String pendingToken() throws Exception {
        String token = "FAKE-rt-" + UUID.randomUUID();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement insert = connection.prepareStatement(
                     "INSERT INTO ServiceRequestToken (clientId, tokenId, tokenSecret, callback, scopes, dateCreated) "
                             + "VALUES (?, ?, ?, ?, ?, ?)")) {
            connection.setAutoCommit(true);
            insert.setInt(1, clientId);
            insert.setString(2, token);
            insert.setString(3, "FAKE-token-secret");
            insert.setString(4, "oob");
            insert.setString(5, "read");
            insert.setTimestamp(6, ISSUED);
            insert.executeUpdate();
        }
        return token;
    }

    private static RequestToken requestToken(String token) {
        RequestToken requestToken = new RequestToken(
                new Client(CONSUMER_KEY, "FAKE-consumer-secret", "FAKE partner", "https://partner.example"),
                token, "FAKE-token-secret");
        requestToken.setScopes(List.of(new OAuth1Permission("read", "read")));
        return requestToken;
    }

    private String column(String token, String column) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT " + column + " FROM ServiceRequestToken WHERE tokenId = ?")) {
            query.setString(1, token);
            try (ResultSet rows = query.executeQuery()) {
                return rows.next() ? rows.getString(1) : null;
            }
        }
    }

    private Timestamp issuedAt(String token) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT dateCreated FROM ServiceRequestToken WHERE tokenId = ?")) {
            query.setString(1, token);
            try (ResultSet rows = query.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getTimestamp(1);
            }
        }
    }

    private int rowCount(String token) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT COUNT(*) FROM ServiceRequestToken WHERE tokenId = ?")) {
            query.setString(1, token);
            try (ResultSet rows = query.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("oauth_consent");
        }

        @Bean DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(ServiceRequestToken.class.getName(),
                    ServiceClient.class.getName(), ServiceAccessToken.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean ServiceRequestTokenDao serviceRequestTokenDao() {
            return new ServiceRequestTokenDaoImpl();
        }

        @Bean ServiceClientDao serviceClientDao() {
            return new ServiceClientDaoImpl();
        }

        @Bean ServiceAccessTokenDao serviceAccessTokenDao() {
            return new ServiceAccessTokenDaoImpl();
        }

        @Bean ServiceOAuthNonceDao serviceOAuthNonceDao() {
            return Mockito.mock(ServiceOAuthNonceDao.class);
        }

        @Bean OscarOAuthDataProvider oscarOAuthDataProvider() {
            return new OscarOAuthDataProvider();
        }
    }
}
