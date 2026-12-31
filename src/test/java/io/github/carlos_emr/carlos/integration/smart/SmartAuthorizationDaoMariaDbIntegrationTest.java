/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart;

import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartJtiReplay;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.IsolationLevelDataSourceAdapter;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The SMART token endpoint with its real DAOs, services and transactions, on a database whose
 * default isolation is REPEATABLE READ, as on the packaged MariaDB.
 *
 * <p>The exchange uses up the code in a transaction of its own and activates the same row in the
 * surrounding one. When the surrounding transaction works on a repeatable snapshot, MariaDB 11.8
 * ({@code innodb_snapshot_isolation=ON}) refuses the second write with error 1020, and H2 does not
 * find the used code. Runs on H2 by default and on physical MariaDB when
 * {@code CARLOS_TEST_MARIADB_DAO=true} (the CI MariaDB DAO lane).</p>
 *
 * @since 2026-12-24
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = SmartAuthorizationDaoMariaDbIntegrationTest.Config.class)
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@Tag("security")
@DisplayName("SMART token exchange on a real database")
class SmartAuthorizationDaoMariaDbIntegrationTest {

    private static final String CLIENT_ID = "FAKE-partner-app";
    private static final String KEY_CLIENT_ID = "FAKE-partner-app-with-keys";
    private static final String CLIENT_SECRET = "FAKE-partner-secret";
    private static final String REDIRECT_URI = "https://partner.example.test/callback";
    private static final String BASE_URL = "https://emr.example.test/carlos/fhir/r4";
    private static final String VERIFIER = "FAKE-pkce-verifier-value-with-sufficient-entropy-0123456789";
    private static final int PATIENT = 1001;
    private static final int LOGIN = 128;
    private static final boolean ON_MARIADB = "true".equals(System.getenv("CARLOS_TEST_MARIADB_DAO"));

    @Autowired private SmartAuthorizationService service;
    @Autowired private SmartEhrLaunchService launchService;
    @Autowired private SmartLaunchContextDao launchContextDao;
    @Autowired private RevocableAuthorizationDao authorizationDao;
    @Autowired private SmartClientDao clientDao;
    @Autowired private SmartPlatformConfigDao configDao;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private PartnerKeyServer partnerKeyServer;
    @Autowired private EntityManagerFactory entityManagers;
    @Autowired private SmartAuditLogDao auditLogDao;
    @Autowired private SmartAuditService audit;

    @BeforeEach
    void seedPlatformAndClient() {
        if (clientDao.findByClientId(CLIENT_ID).isPresent()) {
            return;
        }
        Instant now = Instant.now();
        // The Ontario migration already seeds this single row; the generated schema has none.
        SmartPlatformConfig config = configDao.findSingleton().orElseGet(SmartPlatformConfig::new);
        config.setId(1);
        config.setSmartEnabled(true);
        config.setFhirBaseUrl(BASE_URL);
        config.setLastUpdateUser("999998");
        config.setLastUpdateDate(now);
        configDao.merge(config);
        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setDisplayName("FAKE partner application");
        client.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        client.setClientSecretHash(SmartSecretHasher.hashClientSecret(CLIENT_SECRET));
        client.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        client.setAllowedScopes("launch offline_access user/ServiceRequest.cruds");
        client.setCreatedAt(now);
        client.setLastUpdateUser("999998");
        client.setLastUpdateDate(now);
        clientDao.persist(client);
    }

    @AfterEach
    void clearHook() {
        authorizationDao.setBeforeActivation(null);
        authorizationDao.setAfterRotation(null);
        authorizationDao.setBeforeRenewedGrant(null);
        service.setAccountLivenessResolver(null);
    }

    /** The column ignores case on MariaDB; client ids are case-sensitive (RFC 6749). */
    @Test
    void shouldRefuseReplacementWhenClientRevokesAfterRotationCommit() throws Exception {
        String code = issueCode("launch offline_access user/ServiceRequest.cruds");
        Map<String, Object> token = exchange(code);
        authorizationDao.setAfterRotation(() -> CompletableFuture.runAsync(() -> {
            TransactionTemplate tx = new TransactionTemplate(transactions);
            tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            tx.executeWithoutResult(status -> authorizationDao.revokeByClientId(CLIENT_ID, "ADMIN", Instant.now()));
        }).orTimeout(20, TimeUnit.SECONDS).join());

        assertThatThrownBy(() -> refresh((String) token.get("refresh_token"), null))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("Refresh grant was concurrently revoked");
        assertFamilyRevoked(code, 1);
    }

    @Test
    @DisplayName("should not take a client id in other letters for the registered one")
    void shouldFindClient_onlyByItsExactId() {
        assertThat(clientDao.findByClientId(CLIENT_ID)).isPresent();
        assertThat(clientDao.findByClientId("fake-PARTNER-app")).isEmpty();
    }

    @Test
    @DisplayName("should issue a working token for a code once and revoke it when the code comes back")
    void shouldIssueTokenOnce_whenCodeIsExchanged() throws Exception {
        String code = issueCode("launch user/ServiceRequest.cruds");

        Map<String, Object> token = exchange(code);

        String accessToken = (String) token.get("access_token");
        assertThat(accessToken).isNotBlank();
        assertThat(stored(code).getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        assertThat(service.authenticateBearerToken(accessToken, "corr-bearer").demographicNo()).isEqualTo(PATIENT);

        assertThatThrownBy(() -> exchange(code))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("Authorization code replay detected");
        assertThat(stored(code).getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
        assertThatThrownBy(() -> service.authenticateBearerToken(accessToken, "corr-after"))
                .isInstanceOf(SmartProtocolException.class);
    }

    @Test
    @DisplayName("should list the audit of one patient newest first and turn its pages without a gap")
    void shouldPageThroughTheAudit_ofOnePatient() {
        int patient = 990001;
        audit.recordForEachPatient("999998", List.of(patient, 990002), "FAKE_1", null, null, "SUCCESS", "FAKE-corr", null);
        audit.recordForEachPatient("999998", List.of(patient, patient, patient), "FAKE_2", null, null, "SUCCESS", null, null);
        audit.recordForEachPatient("999998", List.of(990002, patient), "FAKE_3", null, null, "DENIED", null, "FAKE");

        List<SmartAuditLog> all = auditLogDao.findNewestFirst(patient, null, 10);
        assertThat(all).extracting(SmartAuditLog::getOperation)
                .containsExactly("FAKE_3", "FAKE_2", "FAKE_2", "FAKE_2", "FAKE_1");
        assertThat(all).extracting(SmartAuditLog::getDemographicNo).containsOnly(patient);
        assertThat(all.subList(1, 4)).extracting(SmartAuditLog::getCorrelationId).doesNotContainNull().containsOnly(
                all.get(1).getCorrelationId());

        List<Long> turned = new ArrayList<>();
        for (Long last = null; turned.size() < 20;) {
            List<SmartAuditLog> page = auditLogDao.findNewestFirst(patient, last, 2);
            if (page.isEmpty()) {
                break;
            }
            page.forEach(row -> turned.add(row.getId()));
            last = page.getLast().getId();
        }
        assertThat(turned).isEqualTo(all.stream().map(SmartAuditLog::getId).toList());
        assertThat(auditLogDao.findNewestFirst(null, null, 2)).extracting(SmartAuditLog::getDemographicNo)
                .containsExactly(patient, 990002);
    }

    @Test
    @DisplayName("should renew the access of an application that may stay connected")
    void shouldRotateRefreshToken_whenOfflineAccessWasGranted() throws Exception {
        Map<String, Object> token = exchange(issueCode("launch offline_access user/ServiceRequest.cruds"));

        Map<String, Object> renewed = refresh((String) token.get("refresh_token"), null);

        assertThat((String) renewed.get("access_token")).isNotBlank().isNotEqualTo(token.get("access_token"));
        assertThat(service.authenticateBearerToken((String) renewed.get("access_token"), "corr-renewed")
                .demographicNo()).isEqualTo(PATIENT);
    }

    /** A password change or a changed application between using up the refresh token and saving the new grant. */
    @ParameterizedTest
    @ValueSource(strings = {"login", "application"})
    @DisplayName("should leave no working token when the grants of the login or application end while one is renewed")
    void shouldRefuseRenewedToken_whenGrantsEndDuringRefresh(String whose) throws Exception {
        Map<String, Object> token = exchange(issueCode("launch offline_access user/ServiceRequest.cruds"));
        AtomicReference<CompletableFuture<Integer>> revocation = new AtomicReference<>();
        AtomicBoolean passedInBetween = new AtomicBoolean();
        var revoker = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "ON"), authorizationDao, launchContextDao, Clock.systemUTC());
        revoker.setClientDao(clientDao);
        TransactionTemplate savedEntry = new TransactionTemplate(transactions);
        savedEntry.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        authorizationDao.setBeforeRenewedGrant(() -> {
            revocation.set(CompletableFuture.supplyAsync("login".equals(whose)
                    ? () -> new TransactionTemplate(transactions).execute(status ->
                            revoker.revokeBySecurityNo(LOGIN, "FAKE_PASSWORD_CHANGE"))
                    : () -> savedEntry.execute(status -> revoker.revokeByClientId(CLIENT_ID, "FAKE"))));
            try {
                revocation.get().get(1, TimeUnit.SECONDS);
                passedInBetween.set(true);
            } catch (TimeoutException waitsForTheRefresh) {
                // As it must: it goes on when the refresh has ended and then finds the renewed grant too.
            } catch (InterruptedException | ExecutionException e) {
                throw new IllegalStateException(e);
            }
        });

        if ("login".equals(whose)) {
            // A login revocation can commit first. The refresh must roll back at the
            // final check of the parent grant and issue no replacement.
            assertThatThrownBy(() -> refresh((String) token.get("refresh_token"), null))
                    .isInstanceOf(SmartProtocolException.class)
                    .hasMessage("Refresh grant was concurrently revoked");
            assertThat(revocation.get().get(20, TimeUnit.SECONDS)).isPositive();
            assertThatThrownBy(() -> service.authenticateBearerToken((String) token.get("access_token"), "corr-old"))
                    .isInstanceOf(SmartProtocolException.class);
            return;
        }

        // Client-wide revocation takes the write lock on the same client as issuance.
        Map<String, Object> renewed = refresh((String) token.get("refresh_token"), null);
        assertThat(passedInBetween).isFalse();
        if (!ON_MARIADB) {
            // H2 ends a transaction that had to wait for a changed row; InnoDB goes on with the newest rows.
            revocation.get().exceptionally(refusedByH2 -> 0).get(20, TimeUnit.SECONDS);
            return;
        }
        assertThat(revocation.get().get(20, TimeUnit.SECONDS)).isPositive();
        assertThatThrownBy(() -> service.authenticateBearerToken((String) renewed.get("access_token"), "corr-late"))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> refresh((String) renewed.get("refresh_token"), null))
                .isInstanceOf(SmartProtocolException.class);
    }

    @Test
    @DisplayName("should answer a renewal at once when the login is switched off meanwhile")
    void shouldNotWaitForItself_whenLoginEndsDuringRefresh() throws Exception {
        Map<String, Object> token = exchange(issueCode("launch offline_access user/ServiceRequest.cruds"));
        AccountLivenessResolver liveness = Mockito.mock(AccountLivenessResolver.class);
        AtomicBoolean live = new AtomicBoolean(true);
        Mockito.when(liveness.isLoginLive(LOGIN)).thenAnswer(call -> live.get());
        Mockito.when(liveness.isProviderLive("999998")).thenAnswer(call -> live.get());
        service.setAccountLivenessResolver(liveness);
        authorizationDao.setBeforeRenewedGrant(() -> live.set(false));

        assertThatThrownBy(() -> refresh((String) token.get("refresh_token"), null))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("Refresh grant was concurrently revoked");
        assertThatThrownBy(() -> service.authenticateBearerToken((String) token.get("access_token"), "corr-off"))
                .isInstanceOf(SmartProtocolException.class);
    }

    /** Two requests with the same refresh token: the second to arrive ends the grant of the first. */
    @Test
    @DisplayName("should end the whole family when two requests bring the same refresh token")
    void shouldRevokeFamily_whenRefreshTokenIsUsedTwiceAtOnce() throws Exception {
        String code = issueCode("launch offline_access user/ServiceRequest.cruds");
        Map<String, Object> token = exchange(code);
        String refreshToken = (String) token.get("refresh_token");
        authorizationDao.setBeforeRenewedGrant(() -> {
            authorizationDao.setBeforeRenewedGrant(null);
            // Complete the replay while the first request is between claiming the token
            // and persisting its replacement. Revocation must win the final grant check.
            var second = CompletableFuture.supplyAsync(() -> refresh(refreshToken, null));
            assertThatThrownBy(() -> second.get(20, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause().isInstanceOf(SmartProtocolException.class)
                    .hasMessage("Refresh token reuse detected; family revoked");
        });

        assertThatThrownBy(() -> refresh(refreshToken, null))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("Refresh grant was concurrently revoked");
        assertFamilyRevoked(code, 1);
        String accessToken = (String) token.get("access_token");
        assertThat(accessToken).isNotBlank();
        assertThatThrownBy(() -> service.authenticateBearerToken(accessToken, "corr-twice"))
                .isInstanceOf(SmartProtocolException.class);
    }

    @Test
    @DisplayName("should revoke a committed replacement when the original refresh token is reused")
    void shouldRevokeReplacement_whenReplayFollowsRenewal() throws Exception {
        String code = issueCode("launch offline_access user/ServiceRequest.cruds");
        Map<String, Object> token = exchange(code);
        String refreshToken = (String) token.get("refresh_token");
        Map<String, Object> renewed = refresh(refreshToken, null);

        assertThatThrownBy(() -> refresh(refreshToken, null))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("Refresh token reuse detected; family revoked");
        assertFamilyRevoked(code, 2);
        String renewedAccess = (String) renewed.get("access_token");
        String renewedRefresh = (String) renewed.get("refresh_token");
        assertThat(renewedAccess).isNotBlank();
        assertThat(renewedRefresh).isNotBlank();
        assertThatThrownBy(() -> service.authenticateBearerToken(renewedAccess, "corr-twice"))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> refresh(renewedRefresh, null))
                .isInstanceOf(SmartProtocolException.class);
    }

    private void assertFamilyRevoked(String code, int grantCount) {
        try (var reader = entityManagers.createEntityManager()) {
            assertThat(reader.createQuery(
                    "SELECT a.status FROM SmartAuthorization a WHERE a.refreshFamilyId = :family", String.class)
                    .setParameter("family", stored(code).getRefreshFamilyId()).getResultList())
                    .hasSize(grantCount)
                    .containsOnly(SmartAuthorization.STATUS_REVOKED);
        }
    }

    @Test
    @DisplayName("should issue no token when the grant is revoked while its code is exchanged")
    void shouldRefuseToken_whenGrantIsRevokedDuringExchange() throws Exception {
        String code = issueCode("launch user/ServiceRequest.cruds");
        String grantId = stored(code).getGrantId();
        TransactionTemplate other = new TransactionTemplate(transactions);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        authorizationDao.setBeforeActivation(() -> other.executeWithoutResult(status ->
                authorizationDao.revokeByGrantId(grantId, "FAKE_LOGOUT", Instant.now())));

        assertThatThrownBy(() -> exchange(code))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("Authorization grant was concurrently revoked");

        assertThat(stored(code).getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
        assertThat(stored(code).getAccessTokenHash()).isNull();
    }

    @Test
    @DisplayName("should hold no database connection while the partner's key server is asked")
    void shouldAskKeyServer_withoutOpenTransaction() throws Exception {
        ECKey partnerKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-kid").generate();
        AtomicReference<Boolean> transactionOpen = new AtomicReference<>();
        partnerKeyServer.answer = () -> {
            transactionOpen.set(TransactionSynchronizationManager.isActualTransactionActive()
                    || TransactionSynchronizationManager.hasResource(entityManagers));
            return new JWKSet(partnerKey.toPublicJWK()).toString();
        };
        if (clientDao.findByClientId(KEY_CLIENT_ID).isEmpty()) {
            Instant now = Instant.now();
            SmartClient client = new SmartClient();
            client.setClientId(KEY_CLIENT_ID);
            client.setDisplayName("FAKE partner application with a key address");
            client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
            client.setJwksUri("https://partner.example.test/jwks");
            client.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
            client.setAllowedScopes("launch user/ServiceRequest.cruds");
            client.setCreatedAt(now);
            client.setLastUpdateUser("999998");
            client.setLastUpdateDate(now);
            clientDao.persist(client);
        }
        String code = issueCode(KEY_CLIENT_ID, "launch user/ServiceRequest.cruds");
        SignedJWT assertion = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID("FAKE-kid").build(),
                new JWTClaimsSet.Builder().issuer(KEY_CLIENT_ID).subject(KEY_CLIENT_ID)
                        .audience(BASE_URL + "/smart/token").jwtID(UUID.randomUUID().toString())
                        .expirationTime(Date.from(Instant.now().plusSeconds(120))).build());
        assertion.sign(new ECDSASigner(partnerKey));

        Map<String, Object> token = service.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code", code, REDIRECT_URI,
                VERIFIER, null, null, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, assertion.serialize(),
                null, BASE_URL), "corr-keys");

        assertThat(token.get("access_token")).isNotNull();
        assertThat(stored(code).getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        assertThat(transactionOpen.get()).isFalse();
    }

    private String issueCode(String scopes) throws Exception {
        return issueCode(CLIENT_ID, scopes);
    }

    private String issueCode(String clientId, String scopes) throws Exception {
        // Bind the code to the clinician's session through the production consent flow.
        Security login = new Security();
        login.setSecurityNo(LOGIN);
        login.setProviderNo("999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo staff = new LoggedInInfo();
        staff.setSession(new org.springframework.mock.web.MockHttpSession());
        staff.setLoggedInSecurity(login);
        staff.setLoggedInProvider(provider);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII)));
        var launch = launchService.createEhrLaunch(staff, PATIENT, null, null, null, "corr-launch");
        var staged = service.stageAuthorizeRequest(clientId, REDIRECT_URI, "code", scopes, "FAKE-state",
                BASE_URL, launch.launchToken(), challenge, "S256", BASE_URL, "corr-stage");
        return service.decideConsent(staged.handle(), staff, true, "corr-consent").authorizationCode();
    }

    private Map<String, Object> exchange(String code) {
        return service.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code", code, REDIRECT_URI, VERIFIER, null, null,
                null, null, basicCredentials(), BASE_URL), "corr-exchange");
    }

    private Map<String, Object> refresh(String refreshToken, String scope) {
        return service.exchangeToken(new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null, refreshToken, null, null,
                null, basicCredentials(), BASE_URL, scope), "corr-refresh");
    }

    private static String basicCredentials() {
        return "Basic " + Base64.getEncoder().encodeToString(
                (CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));
    }

    private SmartAuthorization stored(String code) {
        return authorizationDao.findByCodeHash(SmartSecretHasher.sha256Hex(code)).orElseThrow();
    }

    /**
     * The real DAO, with a moment for another request between using up a code and activating it, and
     * between using up a refresh token and saving the renewed grant.
     */
    public static class RevocableAuthorizationDao extends SmartAuthorizationDao {
        private volatile Runnable afterRotation;

        public void setAfterRotation(Runnable hook) {
            afterRotation = hook;
        }

        @Override
        public int consumeRefreshAtomically(Long id, Instant now) {
            int result = super.consumeRefreshAtomically(id, now);
            Runnable hook = afterRotation;
            if (hook != null && result == 1) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                hook.run();
                            }
                        });
            }
            return result;
        }

        private volatile Runnable beforeActivation;
        private volatile Runnable beforeRenewedGrant;

        public void setBeforeRenewedGrant(Runnable beforeRenewedGrant) {
            this.beforeRenewedGrant = beforeRenewedGrant;
        }

        @Override
        public void persist(AbstractModel<?> grant) {
            if (beforeRenewedGrant != null
                    && SmartAuthorization.STATUS_ACTIVE.equals(((SmartAuthorization) grant).getStatus())) {
                beforeRenewedGrant.run();
            }
            super.persist(grant);
        }

        public void setBeforeActivation(Runnable beforeActivation) {
            this.beforeActivation = beforeActivation;
        }

        @Override
        public int activateConsumedCodeAtomically(Long id, String accessTokenHash, Instant accessExpiresAt,
                String refreshTokenHash, String refreshFamilyId, Instant grantExpiresAt, Instant now) {
            if (beforeActivation != null) {
                beforeActivation.run();
            }
            return super.activateConsumedCodeAtomically(id, accessTokenHash, accessExpiresAt,
                    refreshTokenHash, refreshFamilyId, grantExpiresAt, now);
        }
    }

    /** Stands in for the address at which a partner publishes its keys. */
    static class PartnerKeyServer {
        private volatile Supplier<String> answer = () -> null;
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("smart_token");
        }

        /** MariaDB opens every session at REPEATABLE READ; H2 must be told to. */
        @Bean DataSource dataSource(IsolatedJpaTestDatabase database) {
            var adapter = new IsolationLevelDataSourceAdapter();
            adapter.setTargetDataSource(database.dataSource());
            adapter.setIsolationLevelName("ISOLATION_REPEATABLE_READ");
            return adapter;
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
                IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(SmartAuthorization.class.getName(),
                    SmartClient.class.getName(), SmartPlatformConfig.class.getName(),
                    SmartLaunchContext.class.getName(), SmartJtiReplay.class.getName(),
                    SmartAuditLog.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean RevocableAuthorizationDao authorizationDao() {
            return new RevocableAuthorizationDao();
        }

        @Bean SmartClientDao clientDao() {
            return new SmartClientDao();
        }

        @Bean SmartPlatformConfigDao configDao() {
            return new SmartPlatformConfigDao();
        }

        @Bean SmartLaunchContextDao launchContextDao() {
            return new SmartLaunchContextDao();
        }

        @Bean SmartJtiReplayDao jtiReplayDao() {
            return new SmartJtiReplayDao();
        }

        @Bean SmartAuditLogDao auditLogDao() {
            return new SmartAuditLogDao();
        }

        @Bean SmartAuditService auditService(SmartAuditLogDao auditLogDao) {
            return new SmartAuditService(auditLogDao, Clock.systemUTC());
        }

        @Bean SmartReplayProtectionService replayProtectionService(
                SmartAuthorizationDao authorizationDao, SmartJtiReplayDao jtiReplayDao) {
            return new SmartReplayProtectionService(authorizationDao, jtiReplayDao);
        }

        @Bean PartnerKeyServer partnerKeyServer() {
            return new PartnerKeyServer();
        }

        @Bean SecurityInfoManager security() {
            SecurityInfoManager security = Mockito.mock(SecurityInfoManager.class);
            Mockito.when(security.hasPrivilege(Mockito.any(), Mockito.eq(SmartPrivileges.DEMOGRAPHIC),
                    Mockito.eq("r"), Mockito.eq((String) null))).thenReturn(true);
            Mockito.when(security.hasPrivilege(Mockito.any(), Mockito.eq(SmartPrivileges.DEMOGRAPHIC),
                    Mockito.eq("r"), Mockito.eq(String.valueOf(PATIENT)))).thenReturn(true);
            Mockito.when(security.isAllowedAccessToPatientRecord(Mockito.any(), Mockito.eq(PATIENT))).thenReturn(true);
            return security;
        }

        @Bean DemographicDao patients() {
            var patients = Mockito.mock(DemographicDao.class);
            var chart = new Demographic();
            chart.setDemographicNo(PATIENT);
            Mockito.when(patients.getDemographicById(PATIENT)).thenReturn(chart);
            return patients;
        }

        @Bean DemographicMergedDao mergedPatients() {
            return Mockito.mock(DemographicMergedDao.class);
        }

        @Bean SmartEhrLaunchService launchService(SmartPlatformConfigDao configDao,
                SmartLaunchContextDao launchContextDao, SmartAuditService auditService) {
            var launch = new SmartEhrLaunchService(configDao, launchContextDao, security(), auditService, Clock.systemUTC());
            launch.setDemographicDao(patients());
            launch.setDemographicMergedDao(mergedPatients());
            return launch;
        }

        @Bean SmartAuthorizationService authorizationService(SmartPlatformConfigDao configDao,
                SmartClientDao clientDao, SmartLaunchContextDao launchContextDao,
                SmartAuthorizationDao authorizationDao, SmartReplayProtectionService replayProtectionService,
                SmartAuditService auditService, PartnerKeyServer partnerKeyServer,
                PlatformTransactionManager transactionManager) {
            var service = new SmartAuthorizationService(configDao, clientDao, launchContextDao, authorizationDao,
                    replayProtectionService,
                    new SmartJwtAssertionVerifier(replayProtectionService,
                            uri -> partnerKeyServer.answer.get(), Clock.systemUTC()),
                    Mockito.mock(SmartIdTokenIssuer.class), Mockito.mock(SmartDirectOneIdVerifier.class),
                    new SmartOriginValidator(), security(), auditService,
                    Clock.systemUTC());
            service.setDemographicDao(patients());
            service.setDemographicMergedDao(mergedPatients());
            service.setTransactionManager(transactionManager);
            return service;
        }
    }
}
