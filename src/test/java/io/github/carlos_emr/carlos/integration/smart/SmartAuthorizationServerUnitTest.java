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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.web.FhirProcessMessageDispatcher;
import io.github.carlos_emr.carlos.integration.fhir.r4.CanadianIdentifierSystems;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestEndpointDispatcher;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunch2Action;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.integration.smart.service.SmartExpiryService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import jakarta.servlet.FilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartDiscoveryDocumentBuilder;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartPkceValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for Track 2 Batch 11a SMART-on-FHIR v2.0 Authorization Server protocol, cryptography,
 * scope enforcement, replay safety, Direct ONE ID live verification, common platform gating,
 * and V1.0.59.90 strict-mode schema invariants. Uses synthetic FAKE-* data exclusively.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11a — SMART-on-FHIR v2.0 Authorization Server")
class SmartAuthorizationServerUnitTest {

    private static final String BASE_FHIR_URL = "https://emr.example.test/carlos/fhir/r4";
    private static final String TOKEN_URL = BASE_FHIR_URL + "/smart/token";
    private static final String REDIRECT_URI = "https://partner.example.test/smart/callback";
    private static final String CLIENT_ID = "FAKE-smart-client-01";
    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    private SmartPlatformConfigDao configDao;
    private DemographicDao patients;
    private DemographicMergedDao mergedPatients;
    private Demographic demo;
    private SmartClientDao clientDao;
    private SmartLaunchContextDao launchContextDao;
    private SmartAuthorizationDao authorizationDao;
    private SmartJtiReplayDao jtiReplayDao;
    private SmartSigningKeyDao signingKeyDao;
    private SmartDirectOneIdVerifier directOneIdVerifier;
    private SecurityInfoManager securityInfoManager;
    private SmartKeyEnvelopeService envelopeService;
    private SmartAuthorizationService authService;
    private SmartEhrLaunchService launchService;
    private SmartSigningKey serverKey;
    private ECKey clientEcKey;
    private Clock fixedClock;

    private final Map<String, SmartLaunchContext> launchesByHash = new ConcurrentHashMap<>();
    private final Map<Long, SmartLaunchContext> launchesById = new ConcurrentHashMap<>();
    private final Map<Long, SmartAuthorization> authsById = new ConcurrentHashMap<>();
    private final SmartAuditService auditService = mock(SmartAuditService.class);
    private final Set<String> usedJtis = ConcurrentHashMap.newKeySet();
    private final AtomicLong seq = new AtomicLong(100L);

    @BeforeEach
    void setUp() throws Exception {
        fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        configDao = mock(SmartPlatformConfigDao.class);
        clientDao = mock(SmartClientDao.class);
        launchContextDao = mock(SmartLaunchContextDao.class);
        authorizationDao = mock(SmartAuthorizationDao.class);
        jtiReplayDao = mock(SmartJtiReplayDao.class);
        signingKeyDao = mock(SmartSigningKeyDao.class);
        directOneIdVerifier = mock(SmartDirectOneIdVerifier.class);
        securityInfoManager = mock(SecurityInfoManager.class);

        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey testAesKey = kg.generateKey();
        envelopeService = new SmartKeyEnvelopeService(testAesKey);
        serverKey = envelopeService.generateSigningKey("ES384", "999998", NOW);
        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.of(serverKey));
        when(signingKeyDao.findActiveKeys()).thenReturn(List.of(serverKey));

        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setId(1);
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        cfg.setAccessTokenTtlSeconds(900);
        cfg.setRefreshTokenTtlSeconds(28800);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForReadLock()).thenReturn(Optional.of(cfg));

        clientEcKey = new ECKeyGenerator(Curve.P_384).keyID("fake-client-kid-1").generate();
        SmartClient client = new SmartClient();
        client.setId(1L);
        client.setClientId(CLIENT_ID);
        client.setDisplayName("FAKE eReferral App");
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksJson(new JWKSet(clientEcKey.toPublicJWK()).toString());
        client.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        client.setAllowedScopes("openid fhirUser launch offline_access patient/Patient.rs patient/ServiceRequest.rs user/ServiceRequest.cruds");
        client.setEnabled(true);
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(client));
        when(clientDao.findAllOrdered()).thenReturn(List.of(client));
        when(clientDao.findEnabledRedirectUrisJson()).thenReturn(List.of(client.getRedirectUrisJson()));

        // In-memory DAO stubs for realistic transactional state transitions.
        when(jtiReplayDao.recordIfFresh(anyString(), anyString(), any(), any())).thenAnswer(inv -> {
            String key = inv.getArgument(0) + ":" + inv.getArgument(1);
            return usedJtis.add(key);
        });
        when(launchContextDao.findByLaunchTokenHash(anyString())).thenAnswer(inv ->
                Optional.ofNullable(launchesByHash.get(inv.getArgument(0))));
        when(launchContextDao.consumeAtomically(any(), any())).thenAnswer(inv -> {
            SmartLaunchContext ctx = launchesById.get(inv.getArgument(0));
            if (ctx == null || ctx.getConsumedAt() != null) {
                return 0;
            }
            ctx.setConsumedAt(inv.getArgument(1));
            return 1;
        });
        org.mockito.Mockito.doAnswer(inv -> {
            SmartLaunchContext ctx = inv.getArgument(0);
            ctx.setId(seq.incrementAndGet());
            launchesByHash.put(ctx.getLaunchTokenHash(), ctx);
            launchesById.put(ctx.getId(), ctx);
            return null;
        }).when(launchContextDao).persist(any(SmartLaunchContext.class));

        org.mockito.Mockito.doAnswer(inv -> {
            SmartAuthorization a = inv.getArgument(0);
            if (a.getId() == null) {
                a.setId(seq.incrementAndGet());
            }
            authsById.put(a.getId(), a);
            return null;
        }).when(authorizationDao).persist(any(SmartAuthorization.class));
        org.mockito.Mockito.doAnswer(inv -> {
            SmartAuthorization a = inv.getArgument(0);
            authsById.put(a.getId(), a);
            return null;
        }).when(authorizationDao).merge(any(SmartAuthorization.class));
        when(authorizationDao.findByCodeHash(anyString())).thenAnswer(inv -> authsById.values().stream()
                .filter(a -> inv.getArgument(0).equals(a.getCodeHash())).findFirst());
        when(authorizationDao.findByGrantId(anyString())).thenAnswer(inv -> authsById.values().stream()
                .filter(a -> inv.getArgument(0).equals(a.getGrantId())).findFirst());
        when(authorizationDao.findByAccessTokenHash(anyString())).thenAnswer(inv -> authsById.values().stream()
                .filter(a -> inv.getArgument(0).equals(a.getAccessTokenHash())).findFirst());
        when(authorizationDao.findByRefreshTokenHash(anyString())).thenAnswer(inv -> authsById.values().stream()
                .filter(a -> inv.getArgument(0).equals(a.getRefreshTokenHash())).findFirst());
        when(authorizationDao.consumeCodeAtomically(any(), any())).thenAnswer(inv -> {
            SmartAuthorization a = authsById.get(inv.getArgument(0));
            if (a == null || a.getCodeConsumedAt() != null) {
                return 0;
            }
            a.setCodeConsumedAt(inv.getArgument(1));
            return 1;
        });
        when(authorizationDao.activateConsumedCodeAtomically(any(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    SmartAuthorization a = authsById.get(inv.getArgument(0));
                    if (a == null || !SmartAuthorization.STATUS_CODE_ISSUED.equals(a.getStatus())
                            || a.getCodeConsumedAt() == null) {
                        return 0;
                    }
                    a.setAccessTokenHash(inv.getArgument(1));
                    a.setAccessExpiresAt(inv.getArgument(2));
                    a.setRefreshTokenHash(inv.getArgument(3));
                    a.setRefreshFamilyId(inv.getArgument(4));
                    a.setExpiresAt(inv.getArgument(5));
                    a.setLastUpdateDate(inv.getArgument(6));
                    a.setStatus(SmartAuthorization.STATUS_ACTIVE);
                    return 1;
                });
        when(authorizationDao.consumeRefreshAtomically(any(), any())).thenAnswer(inv -> {
            SmartAuthorization a = authsById.get(inv.getArgument(0));
            if (a == null || a.getRefreshConsumedAt() != null || !SmartAuthorization.STATUS_ACTIVE.equals(a.getStatus())) {
                return 0;
            }
            a.setRefreshConsumedAt(inv.getArgument(1));
            a.setStatus(SmartAuthorization.STATUS_ROTATED);
            return 1;
        });
        when(authorizationDao.confirmRotatedNotRevokedAtomically(any(), any())).thenAnswer(inv -> {
            SmartAuthorization a = authsById.get(inv.getArgument(0));
            if (a == null || !SmartAuthorization.STATUS_ROTATED.equals(a.getStatus())) {
                return 0;
            }
            a.setLastUpdateDate(inv.getArgument(1));
            return 1;
        });
        when(authorizationDao.revokeByGrantId(anyString(), anyString(), any())).thenAnswer(inv -> {
            int count = 0;
            for (SmartAuthorization a : authsById.values()) {
                if (inv.getArgument(0).equals(a.getGrantId())) {
                    a.setStatus(SmartAuthorization.STATUS_REVOKED);
                    a.setRevocationReason(inv.getArgument(1));
                    count++;
                }
            }
            return count;
        });
        when(authorizationDao.revokeByRefreshFamilyId(anyString(), anyString(), any())).thenAnswer(inv -> {
            int count = 0;
            for (SmartAuthorization a : authsById.values()) {
                if (inv.getArgument(0).equals(a.getRefreshFamilyId())) {
                    a.setStatus(SmartAuthorization.STATUS_REVOKED);
                    a.setRevocationReason(inv.getArgument(1));
                    count++;
                }
            }
            return count;
        });

        patients = mock(DemographicDao.class);
        mergedPatients = mock(DemographicMergedDao.class);
        demo = new Demographic();
        demo.setDemographicNo(1001);
        when(patients.getDemographicById(1001)).thenReturn(demo);
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq((String) null)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(1001)))
                .thenReturn(true);

        SmartJwtAssertionVerifier jwtVerifier = new SmartJwtAssertionVerifier(jtiReplayDao, fixedClock);
        SmartIdTokenIssuer idTokenIssuer = new SmartIdTokenIssuer(signingKeyDao, envelopeService);
        authService = new SmartAuthorizationService(
                configDao, clientDao, launchContextDao, authorizationDao,
                jwtVerifier, idTokenIssuer, directOneIdVerifier, new SmartOriginValidator(),
                securityInfoManager, auditService, fixedClock);
        authService.setDemographicDao(patients);
        authService.setDemographicMergedDao(mergedPatients);
        launchService = new SmartEhrLaunchService(
                configDao, launchContextDao, securityInfoManager, null, fixedClock);
        launchService.setDemographicDao(patients);
        launchService.setDemographicMergedDao(mergedPatients);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldBuildCompliantSmartDiscoveryAndCapabilityStatement_withoutLaunchStandalone() throws Exception {
        Map<String, Object> discovery = SmartDiscoveryDocumentBuilder.buildSmartConfiguration(BASE_FHIR_URL, "RS256");
        assertThat(discovery.get("issuer")).isEqualTo(BASE_FHIR_URL);
        assertThat(discovery.get("jwks_uri")).isEqualTo(BASE_FHIR_URL + "/smart/jwks");
        assertThat(discovery.get("authorization_endpoint")).isEqualTo(BASE_FHIR_URL + "/smart/authorize");
        assertThat(discovery.get("token_endpoint")).isEqualTo(TOKEN_URL);
        assertThat((List<String>) discovery.get("code_challenge_methods_supported")).containsExactly("S256");
        assertThat(discovery.get("authorization_response_iss_parameter_supported")).isEqualTo(Boolean.TRUE);
        assertThat((List<String>) discovery.get("token_endpoint_auth_methods_supported"))
                .containsExactly("private_key_jwt", "client_secret_basic");
        assertThat((List<String>) discovery.get("token_endpoint_auth_signing_alg_values_supported"))
                .containsExactly("RS384", "ES384");
        assertThat((List<String>) discovery.get("id_token_signing_alg_values_supported")).containsExactly("RS256");
        assertThat((List<String>) discovery.get("capabilities"))
                .contains("launch-ehr", "permission-v2", "permission-v1", "sso-openid-connect", "authorize-post")
                .doesNotContain("launch-standalone");

        Map<String, Object> oidc = SmartDiscoveryDocumentBuilder.buildOpenIdConfiguration(
                BASE_FHIR_URL, List.of("ES384", "RS256"));
        assertThat(oidc.get("authorization_response_iss_parameter_supported")).isEqualTo(Boolean.TRUE);
        assertThat((List<String>) oidc.get("token_endpoint_auth_methods_supported"))
                .containsExactly("private_key_jwt", "client_secret_basic");
        assertThat((List<String>) oidc.get("token_endpoint_auth_signing_alg_values_supported"))
                .containsExactly("RS384", "ES384");
        assertThat((List<String>) oidc.get("id_token_signing_alg_values_supported"))
                .containsExactly("ES384", "RS256");

        String capJson = SmartDiscoveryDocumentBuilder.buildCapabilityStatementJson(BASE_FHIR_URL, false, false);
        var capTree = new com.fasterxml.jackson.databind.ObjectMapper().readTree(capJson);
        assertThat(capTree.path("resourceType").asText()).isEqualTo("CapabilityStatement");
        assertThat(capTree.path("fhirVersion").asText()).isEqualTo("4.0.1");
        assertThat(capTree.path("kind").asText()).isEqualTo("instance");
        assertThat(capTree.path("status").asText()).isEqualTo("active");
        assertThat(capJson)
                .contains("SMART-on-FHIR")
                .contains(SmartDiscoveryDocumentBuilder.OAUTH_URIS_EXTENSION_URL)
                .contains(BASE_FHIR_URL + "/smart/authorize")
                .contains(TOKEN_URL);
    }

    @Test
    void shouldParseAndEnforceSmartV2CrudsAndV1Scopes_andRejectUnsupportedQueryFiltersFailClosed() {
        String raw = "openid fhirUser launch patient/ServiceRequest.rs user/Patient.read";
        var scopes = SmartScopeParser.parse(raw);
        assertThat(scopes).hasSize(5);
        assertThat(scopes.stream().anyMatch(s -> "patient".equals(s.context()) && s.allows("ServiceRequest", 'r'))).isTrue();
        assertThat(scopes.stream().anyMatch(s -> "patient".equals(s.context()) && s.allows("ServiceRequest", 's'))).isTrue();
        assertThat(scopes.stream().anyMatch(s -> "patient".equals(s.context()) && s.allows("ServiceRequest", 'c'))).isFalse();
        assertThat(scopes.stream().anyMatch(s -> "user".equals(s.context()) && s.allows("Patient", 'r'))).isTrue();
        assertThat(scopes.stream().anyMatch(s -> "user".equals(s.context()) && s.allows("Patient", 's'))).isTrue();
        assertThat(scopes.stream().anyMatch(s -> "user".equals(s.context()) && s.allows("Patient", 'u'))).isFalse();

        // Phase C M6: unsupported SMART v2 queryFilter scopes must fail closed so access never widens
        assertThatThrownBy(() -> SmartScopeParser.parse("patient/ServiceRequest.rs?category=referral"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getErrorCode()).isEqualTo("invalid_scope"));

        assertThatThrownBy(() -> SmartScopeParser.parse("patient/UnknownResource.rs"))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> SmartScopeParser.validateAgainstAllowlist(
                "patient/Patient.rs user/DocumentReference.c", "patient/Patient.rs"))
                .isInstanceOf(SmartProtocolException.class);
    }

    @Test
    void shouldRejectNonHttpsPrivateOrFragmentRedirectUris() {
        SmartOriginValidator validator = new SmartOriginValidator();
        assertThat(validator.canonicalOrigin(validator.validateHttpsUri(REDIRECT_URI, "redirect_uri")))
                .isEqualTo("https://partner.example.test");
        for (String bad : List.of(
                "http://partner.example.test/cb",
                "https://partner.example.test/cb#frag",
                "https://user:pass@partner.example.test/cb",
                "https://127.0.0.1/cb",
                "https://10.0.0.5/cb",
                "https://*.example.test/cb")) {
            assertThatThrownBy(() -> validator.validateHttpsUri(bad, "redirect_uri"))
                    .isInstanceOf(SmartProtocolException.class);
        }
    }

    @Test
    void shouldAdvertiseEncounterOnly_whenOntarioContextualLaunchIsEnabled() throws Exception {
        var config = new io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig();
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        var referralDao = mock(EReferralConfigDao.class);
        when(referralDao.findSingleton()).thenReturn(Optional.of(config));
        var policy = new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "ON"), referralDao);
        var filter = new FhirSmartProtocolFilter(authService, mock(SmartAdminService.class), List.of(), policy, fixedClock);
        filter.setMaintenanceFilter(mock(CdsImportMaintenanceFilter.class));
        String discovery = "/.well-known/smart-configuration";
        config.setContextualLaunchEnabled(false);
        assertThat(get(filter, discovery, null).getContentAsString())
                .contains("user/*.write").doesNotContain("context-ehr-encounter");
        config.setDirectMessagingEnabled(false);
        config.setContextualLaunchEnabled(true);
        assertThat(get(filter, discovery, null).getContentAsString())
                .contains("context-ehr-encounter").doesNotContain("user/*.write");
        config.setEnabled(false);
        assertThat(get(filter, discovery, null).getContentAsString())
                .contains("context-ehr-patient").doesNotContain("context-ehr-encounter");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldPreserveOtherDeviceGrant_whenOtherSessionIsLocalOrRemote(boolean local) throws Exception {
        var sessions = new io.github.carlos_emr.carlos.managers.UserSessionManagerImpl();
        var first = fakeClinician(42, "999998");
        var second = fakeClinician(42, "999998");
        var departing = new org.springframework.mock.web.MockHttpSession() {
            @Override
            public void invalidate() {
                new io.github.carlos_emr.carlos.web.OscarSessionListener().sessionDestroyed(
                        new jakarta.servlet.http.HttpSessionEvent(this));
                super.invalidate();
            }
        };
        first.setSession(departing);
        departing.setAttribute(first.LOGGED_IN_INFO_KEY, first);
        var request = new MockHttpServletRequest("POST", "/logout");
        request.setSession(departing);
        var revoker = mock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var factory = mock(org.springframework.beans.factory.BeanFactory.class);
        when(factory.containsBean("smartGrantRevocationCollaborator")).thenReturn(true);
        try (var spring = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            spring.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(factory);
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.managers.UserSessionManager.class)).thenReturn(sessions);
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class))
                    .thenReturn(revoker);
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService.class))
                    .thenReturn(mock(io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService.class));
            sessions.registerUserSession(42, departing);
            if (local) {
                sessions.registerUserSession(42, second.getSession());
            }
            String firstToken = issueSessionToken(first, "first");
            var firstGrant = authService.authenticateBearerToken(firstToken, "first-active").grantId();
            var firstLaunchHashes = List.copyOf(launchesByHash.keySet());
            String secondToken = issueSessionToken(second, "second");
            org.apache.struts2.ActionContext.of().bind();
            org.apache.struts2.ServletActionContext.setRequest(request);
            org.apache.struts2.ServletActionContext.setResponse(new MockHttpServletResponse());
            new io.github.carlos_emr.carlos.login.Logout2Action().logout();

            assertThat(departing.isInvalid()).isTrue();
            assertThat(sessions.getRegisteredSession(42)).isSameAs(local ? second.getSession() : null);
            verify(revoker).revokeSessionOnLogout(List.of(firstGrant), firstLaunchHashes);
            org.mockito.Mockito.verifyNoMoreInteractions(revoker);
            assertThatThrownBy(() -> authService.authenticateBearerToken(firstToken, "first-ended"))
                    .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(401));
            assertThat(authService.authenticateBearerToken(secondToken, "second-active").securityNo()).isEqualTo(42);
        } finally {
            org.apache.struts2.ActionContext.clear();
            if (!departing.isInvalid()) {
                sessions.unregisterUserSession(42, departing);
            }
            if (local) {
                sessions.unregisterUserSession(42, second.getSession());
            }
            second.getSession().invalidate();
        }
    }

    private String issueSessionToken(LoggedInInfo staff, String device) throws Exception {
        String verifier = "FAKE-pkce-verifier-value-with-sufficient-entropy-0123456789";
        var launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "launch-" + device);
        var staged = authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "launch patient/Patient.rs", "state-" + device, BASE_FHIR_URL, launch.launchToken(),
                s256Challenge(verifier), "S256", BASE_FHIR_URL, device);
        var approved = authService.decideConsent(staged.handle(), staff, true, device);
        var token = authService.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "authorization_code", approved.authorizationCode(), REDIRECT_URI, verifier, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion("fake-" + device),
                null, BASE_FHIR_URL), device);
        return (String) token.get("access_token");
    }

    @Test
    void shouldLaunchAndReadPatientInBc_withoutOntarioQueries() throws Exception {
        var region = new SmartFeatureAvailability(() -> "BC");
        var referralConfig = mock(EReferralConfigDao.class);
        var referrals = mock(EReferralRequestDao.class);
        var messaging = mock(EReferralDirectMessagingService.class);
        var oneId = mock(OneIdGrantEnforcementService.class);
        assertThat(new SmartDirectOneIdVerifier(region, oneId).verify(77L).valid()).isFalse();
        var policy = new FhirR4ResourcePolicy(region, referralConfig);
        demo.setHcType("CA-BC");
        demo.setHin("9991112222");
        demo.setLastName("FAKE-Patient");
        var rest = new FhirR4RestService(policy, patients, null, null, referrals, null, null,
                securityInfoManager, null);
        rest.setDemographicMergedDao(mergedPatients);
        var admin = new SmartAdminService(configDao, clientDao, signingKeyDao, envelopeService,
                new SmartOriginValidator(), securityInfoManager, null, fixedClock);
        var filter = new FhirSmartProtocolFilter(authService, admin, List.of(
                new FhirR4RestEndpointDispatcher(rest), new FhirProcessMessageDispatcher(messaging)), policy, fixedClock);
        filter.setMaintenanceFilter(mock(CdsImportMaintenanceFilter.class));

        var staff = fakeClinician(42, "999998");
        var config = configDao.findSingleton().orElseThrow();
        config.setSmartEnabled(false);
        assertThat(get(filter, "/metadata", null).getStatus()).isEqualTo(404);
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(config));
        assertThatThrownBy(() -> admin.savePlatformConfig(staff, true, BASE_FHIR_URL))
                .isInstanceOf(SmartProtocolException.class);
        when(securityInfoManager.hasPrivilege(staff, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        assertThatThrownBy(() -> admin.savePlatformConfig(staff, true, BASE_FHIR_URL + "?q=x"))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(config.isSmartEnabled()).isFalse();
        admin.savePlatformConfig(staff, true, BASE_FHIR_URL + "/");
        assertThat(get(filter, "/metadata", null).getContentAsString())
                .contains("Patient", "Practitioner").doesNotContain("ServiceRequest", "process-message", "Ontario");
        assertThat(get(filter, "/.well-known/smart-configuration", null).getContentAsString())
                .contains(TOKEN_URL, "context-ehr-patient").doesNotContain("context-ehr-encounter");
        assertThat(get(filter, "/smart/jwks", null).getContentAsString()).contains("keys", serverKey.getKid());

        var request = new MockHttpServletRequest("POST", "/carlos/smart/launch");
        request.setSecure(true);
        staff.setSession(request.getSession());
        request.getSession().setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        var action = new CreateSmartLaunch2Action(securityInfoManager, launchService);
        action.setDemographicNo(1001);
        String handle;
        try {
            org.apache.struts2.ActionContext.of().bind();
            org.apache.struts2.ServletActionContext.setRequest(request);
            var denied = new MockHttpServletResponse();
            org.apache.struts2.ServletActionContext.setResponse(denied);
            action.execute();
            assertThat(denied.getStatus()).isEqualTo(403);
            verify(securityInfoManager).hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", (String) null);
            assertThat(launchesByHash).isEmpty();
            request.getSession().setAttribute(
                    io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin", 42);
            var response = new MockHttpServletResponse();
            org.apache.struts2.ServletActionContext.setResponse(response);
            action.execute();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            var launch = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
            assertThat(launch.size()).isEqualTo(2);
            assertThat(launch.path("iss").asText()).isEqualTo(BASE_FHIR_URL);
            handle = launch.path("launch").asText();
        } finally {
            org.apache.struts2.ActionContext.clear();
        }
        String verifier = "FAKE-pkce-verifier-value-with-sufficient-entropy-0123456789";
        var staged = authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "launch patient/Patient.rs", "fake-state-123", BASE_FHIR_URL, handle,
                s256Challenge(verifier), "S256", BASE_FHIR_URL, "corr-bc");
        var consent = authService.decideConsent(staged.handle(), staff, true, "corr-bc");
        var token = authService.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "authorization_code", consent.authorizationCode(), REDIRECT_URI, verifier, null,
                CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signClientAssertion("fake-bc-jti"), null, BASE_FHIR_URL), "corr-bc");
        String bearer = (String) token.get("access_token");
        var patient = get(filter, "/Patient/1001", bearer);
        assertThat(patient.getStatus()).isEqualTo(200);
        String root = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-";
        String bcSystem = root + "bc-patient-healthcare-id";
        assertThat(patient.getContentAsString()).contains(bcSystem, "FAKE-Patient");
        var match = get(filter, "/Patient", bearer, bcSystem + "|9991112222");
        assertThat(match.getStatus()).isEqualTo(200);
        assertThat(match.getContentAsString()).contains("FAKE-Patient");
        var trimmedMatch = get(filter, "/Patient", bearer, "  " + bcSystem + "|9991112222");
        assertThat(trimmedMatch.getStatus()).isEqualTo(200);
        assertThat(trimmedMatch.getContentAsString()).contains("FAKE-Patient");
        var systemOnlyMatch = get(filter, "/Patient", bearer, bcSystem + "|");
        assertThat(systemOnlyMatch.getStatus()).isEqualTo(200);
        assertThat(systemOnlyMatch.getContentAsString()).contains("FAKE-Patient");
        for (String masked : List.of("***-***-****", bcSystem + "|***-***-****")) {
            assertThat(get(filter, "/Patient", bearer, masked).getStatus()).isEqualTo(400);
        }
        demo.setHin("   ");
        assertThat(get(filter, "/Patient", bearer, "***-***-****").getStatus()).isEqualTo(400);
        var blankHinSystemOnly = get(filter, "/Patient", bearer, bcSystem + "|");
        assertThat(blankHinSystemOnly.getStatus()).isEqualTo(200);
        assertThat(blankHinSystemOnly.getContentAsString()).doesNotContain("FAKE-Patient");
        demo.setHin("9991112222");
        var mismatch = get(filter, "/Patient", bearer, root + "on-patient-hcn|9991112222");
        assertThat(mismatch.getStatus()).isEqualTo(200);
        assertThat(mismatch.getContentAsString()).doesNotContain("FAKE-Patient");
        var userScoped = new SmartAuthorizationService.SmartPrincipal(
                "FAKE-user-grant", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        verify(patients, never()).searchByNormalizedHealthCard(any());
        demo.setHin("999-111 2222");
        when(patients.searchByNormalizedHealthCard("9991112222")).thenReturn(List.of(demo));
        when(securityInfoManager.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001")))
                .thenReturn(true);
        assertThat(rest.searchResources(userScoped, "Patient", Map.of("identifier", bcSystem + "|9991112222"),
                BASE_FHIR_URL, "corr-bc-formatted", false).getEntry()).hasSize(1);
        assertThat(rest.searchResources(userScoped, "Patient",
                Map.of("identifier", root + "on-patient-hcn|999-111 2222"),
                BASE_FHIR_URL, "corr-bc-other-issuer", false).getEntry()).isEmpty();
        String onSystem = root + "on-patient-hcn";
        for (String issuer : List.of("CA-ON", " Ontario ")) {
            demo.setHcType(issuer);
            assertThat(get(filter, "/Patient/1001", bearer).getContentAsString()).contains(onSystem).doesNotContain(bcSystem);
            assertThat(rest.searchResources(userScoped, "Patient", Map.of("identifier", onSystem + "|9991112222"),
                    BASE_FHIR_URL, "corr-on-formatted", false).getEntry()).hasSize(1);
            assertThat(rest.searchResources(userScoped, "Patient", Map.of("identifier", bcSystem + "|9991112222"),
                    BASE_FHIR_URL, "corr-on-other-issuer", false).getEntry()).isEmpty();
        }
        assertThat(get(filter, "/Patient/1002", bearer).getStatus()).isEqualTo(403);
        assertThat(get(filter, "/Task/123", bearer).getStatus()).isEqualTo(404);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(false);
        assertThat(get(filter, "/Patient/1001", bearer).getStatus()).isEqualTo(404);
        // Simulate logout during a cleanup outage: the database still returns an active grant.
        staff.getSession().invalidate();
        assertThatThrownBy(() -> authService.authenticateBearerToken(bearer, "corr-ended"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(401));
        org.mockito.Mockito.verifyNoInteractions(referralConfig, referrals, messaging, oneId);
    }

    @Test
    void shouldFilterUserPatientSearchByIdentifierSystemOnlyWhenBounded() {
        var policy = new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC"), mock(EReferralConfigDao.class));
        var rest = new FhirR4RestService(policy, patients, null, null, null, null, securityInfoManager, null);
        rest.setDemographicMergedDao(mergedPatients);
        var userScoped = new SmartAuthorizationService.SmartPrincipal(
                "FAKE-user-grant", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        String root = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-";
        String bcToken = root + "bc-patient-healthcare-id|";
        demo.setHcType("CA-BC");
        demo.setHin("9991112222");
        demo.setLastName("FAKE-Patient");
        when(patients.findNumbersByIdentity(any())).thenReturn(List.of(1001));
        when(patients.getDemographics(List.of(1001))).thenReturn(List.of(demo));
        when(securityInfoManager.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001")))
                .thenReturn(true);

        assertThatThrownBy(() -> rest.searchResources(userScoped, "Patient", Map.of("identifier", bcToken),
                BASE_FHIR_URL, "corr-unbounded", false))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(400);
                    assertThat(ex.getErrorCode()).isEqualTo("invalid_request");
                });
        assertThat(rest.searchResources(userScoped, "Patient", Map.of("_id", "1001", "identifier", bcToken),
                BASE_FHIR_URL, "corr-id", false).getEntry()).hasSize(1);
        assertThat(rest.searchResources(userScoped, "Patient", Map.of("family", "FAKE", "identifier", bcToken),
                BASE_FHIR_URL, "corr-family", false).getEntry()).hasSize(1);
        assertThat(rest.searchResources(userScoped, "Patient",
                Map.of("family", "FAKE", "identifier", root + "on-patient-hcn|"),
                BASE_FHIR_URL, "corr-other-issuer", false).getEntry()).isEmpty();
        assertThatThrownBy(() -> rest.searchResources(userScoped, "Patient",
                Map.of("family", "FAKE", "identifier", bcToken + "***-***-****"),
                BASE_FHIR_URL, "corr-invalid", false))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(400));
        for (String invalid : List.of("999-111,,2222", bcToken + "999-111,2222,", bcToken + "999111|2222", "|")) {
            for (Map<String, String> filters : List.of(Map.of("identifier", invalid),
                    Map.of("_id", "1001", "identifier", invalid))) {
                assertThatThrownBy(() -> rest.searchResources(userScoped, "Patient", filters,
                        BASE_FHIR_URL, "invalid-token", false))
                        .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(400));
            }
        }
        verify(patients, never()).searchByNormalizedHealthCard(any());
    }

    private static MockHttpServletResponse get(FhirSmartProtocolFilter filter, String path, String bearer)
            throws Exception {
        return get(filter, path, bearer, null);
    }

    private static MockHttpServletResponse get(
            FhirSmartProtocolFilter filter, String path, String bearer, String identifier) throws Exception {
        var request = new MockHttpServletRequest("GET", "/carlos/fhir/r4" + path);
        if (identifier != null) {
            request.addParameter("identifier", identifier);
        }
        request.setSecure(true);
        request.setContextPath("/carlos");
        request.setServletPath("/fhir/r4" + path);
        if (bearer != null) {
            request.addHeader("Authorization", "Bearer " + bearer);
        }
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, mock(FilterChain.class));
        return response;
    }

    @Test
    void shouldPurgeExpiredSmartRowsIndependentlyOfReferralRetries_andDeferDuringMaintenance() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        var expiry = new SmartExpiryService(jtiReplayDao, launchContextDao, authorizationDao, maintenance, fixedClock);
        when(maintenance.isClinicalAccessBlocked()).thenReturn(true, false);
        expiry.removeExpired();
        verify(jtiReplayDao, never()).deleteExpiredBeforeBatch(any(), org.mockito.ArgumentMatchers.anyInt());
        verify(launchContextDao, never()).deleteExpiredBeforeBatch(any(), org.mockito.ArgumentMatchers.anyInt());
        verify(authorizationDao, never()).deleteExpiredBeforeBatch(any(), org.mockito.ArgumentMatchers.anyInt());
        expiry.removeExpired();
        verify(jtiReplayDao).deleteExpiredBeforeBatch(NOW, 500);
        verify(launchContextDao).deleteExpiredBeforeBatch(NOW.minusSeconds(3600), 500);
        verify(authorizationDao).deleteExpiredBeforeBatch(NOW.minusSeconds(7 * 86400L), 500);
    }

    @Test
    void shouldResolveCanadianIssuers_withoutDefaultingUnknownCardsToOntario() {
        assertThat(CanadianIdentifierSystems.forHealthCardType("ON"))
                .contains("https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn");
        assertThat(CanadianIdentifierSystems.forHealthCardType(" ca-on "))
                .isEqualTo(CanadianIdentifierSystems.forHealthCardType("ON"));
        for (String code : List.of("ab", "bc", "mb", "nb", "nl", "ns", "nt", "nu", "pe", "qc", "sk", "yt")) {
            assertThat(CanadianIdentifierSystems.forHealthCardType(code))
                    .contains("https://fhir.infoway-inforoute.ca/NamingSystem/ca-" + code + "-patient-healthcare-id");
            assertThat(CanadianIdentifierSystems.forHealthCardType("CA-" + code))
                    .isEqualTo(CanadianIdentifierSystems.forHealthCardType(code));
        }
        assertThat(CanadianIdentifierSystems.forHealthCardType(null)).isEmpty();
        for (String unknown : List.of("XX", "CA-XX", "US-ON", "CA-CA-ON", "CA-Ontario", "CA-")) {
            assertThat(CanadianIdentifierSystems.forHealthCardType(unknown)).isEmpty();
        }
        assertThat(CanadianIdentifierSystems.forPractitionerType(" MD ", false)).isEmpty();
        assertThat(CanadianIdentifierSystems.forPractitionerType("CPSBC", false))
                .contains("https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-license-physician");
    }

    @Test
    void shouldRefuseDisplacedConsent_whenLaunchIndexEvictsBeforeHandleCache() throws Exception {
        var staff = fakeClinician(42, "999998");
        var launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-evict");
        String challenge = s256Challenge("FAKE-pkce-verifier-value-with-sufficient-entropy-0123456789");
        var index = (com.github.benmanes.caffeine.cache.Cache<?, ?>)
                org.springframework.test.util.ReflectionTestUtils.getField(authService, "activeHandleByLaunchId");
        var staged = new ArrayList<SmartAuthorizationService.PendingConsent>();
        for (int i = 0; i < 3; i++) {
            index.invalidateAll();
            staged.add(authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                    "launch patient/Patient.rs", "state-" + i, BASE_FHIR_URL, launch.launchToken(),
                    challenge, "S256", BASE_FHIR_URL, "corr-evict-" + i));
        }
        assertThat(authService.getPendingConsent(staged.getFirst().handle())).isEmpty();
        assertThatThrownBy(() -> authService.decideConsent(staged.get(1).handle(), staff, true, "corr-stale"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(400));
        assertThat(authService.getPendingConsent(staged.getLast().handle())).contains(staged.getLast());
        assertThat(authService.abandonPendingConsent(staged.getLast().handle())).contains(staged.getLast());
    }

    @Test
    void shouldKeepOnlyOnePendingConsent_whenRequestsStageTheSameLaunchConcurrently() throws Exception {
        var staff = fakeClinician(42, "999998");
        var launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-launch");
        String challenge = s256Challenge("FAKE-pkce-verifier-value-with-sufficient-entropy-0123456789");
        int requests = 8;
        var ready = new CyclicBarrier(requests);
        var results = new ArrayList<Future<SmartAuthorizationService.PendingConsent>>();
        try (var pool = Executors.newFixedThreadPool(requests)) {
            for (int i = 0; i < requests; i++) {
                String state = "state-" + i;
                results.add(pool.submit(() -> {
                    ready.await(10, TimeUnit.SECONDS);
                    return authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                            "launch patient/Patient.rs", state, BASE_FHIR_URL, launch.launchToken(),
                            challenge, "S256", BASE_FHIR_URL, "corr-" + state);
                }));
            }
            var staged = new ArrayList<SmartAuthorizationService.PendingConsent>();
            for (var result : results) {
                staged.add(result.get(15, TimeUnit.SECONDS));
            }
            assertThat(staged).filteredOn(c -> authService.getPendingConsent(c.handle()).isPresent())
                    .singleElement().satisfies(active -> {
                        assertThat(authService.abandonPendingConsent(active.handle())).contains(active);
                        assertThat(authService.abandonPendingConsent(active.handle())).isEmpty();
                    });
            assertThat(staged).noneMatch(c -> authService.getPendingConsent(c.handle()).isPresent());
        }
    }

    @Test
    void shouldCompleteEndToEndNativeMfaEhrLaunch_andDetectCodeJtiAndRefreshReplay() throws Exception {
        LoggedInInfo staff = fakeClinician(42, "999998");
        var issuedLaunch = launchService.createEhrLaunch(staff, 1001, "enc-7", "sr-9", null, "corr-1");

        String verifier = "FAKE-pkce-verifier-value-with-sufficient-entropy-0123456789";
        String challenge = s256Challenge(verifier);

        var staged = authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch offline_access patient/ServiceRequest.rs", "fake-state-123", BASE_FHIR_URL,
                issuedLaunch.launchToken(), challenge, "S256", BASE_FHIR_URL, "corr-1");

        var consent = authService.decideConsent(staged.handle(), staff, true, "corr-1");
        assertThat(consent.authorizationCode()).isNotBlank();

        String assertion1 = signClientAssertion("fake-jti-1");
        Map<String, Object> tokenResp = authService.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code",
                consent.authorizationCode(), REDIRECT_URI, verifier, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, assertion1, null, BASE_FHIR_URL), "corr-1");

        assertThat(tokenResp.get("token_type")).isEqualTo("Bearer");
        assertThat(tokenResp.get("patient")).isEqualTo("1001");
        assertThat(tokenResp.get("encounter")).isEqualTo("enc-7");
        assertThat(tokenResp.get("serviceRequest")).isEqualTo("sr-9");
        assertThat(tokenResp.get("refresh_token")).isNotNull();

        // Verify signed OIDC id_token with server public JWKS (private key never exposed).
        String idTokenStr = (String) tokenResp.get("id_token");
        SignedJWT parsedIdToken = SignedJWT.parse(idTokenStr);
        Map<String, Object> jwksMap = envelopeService.exportPublicJwks(List.of(serverKey));
        assertThat(jwksMap.toString()).doesNotContain("\"d\"");
        JWKSet publicSet = JWKSet.parse(jwksMap);
        ECKey pubServerKey = (ECKey) publicSet.getKeyByKeyId(serverKey.getKid());
        assertThat(parsedIdToken.verify(new ECDSAVerifier(pubServerKey))).isTrue();
        assertThat(parsedIdToken.getJWTClaimsSet().getStringClaim("fhirUser"))
                .isEqualTo(BASE_FHIR_URL + "/Practitioner/999998");

        // The explicitly consented offline family remains valid after the session ends.
        staff.getSession().invalidate();
        String accessToken = (String) tokenResp.get("access_token");
        var principal = authService.authenticateBearerToken(accessToken, "corr-2");
        assertThat(principal.demographicNo()).isEqualTo(1001);

        // Replaying the same jti MUST fail with invalid_client.
        assertThatThrownBy(() -> authService.exchangeToken(new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null,
                (String) tokenResp.get("refresh_token"), CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, assertion1, null, BASE_FHIR_URL), "corr-3"))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessageContaining("replay");

        // Rotating refresh token succeeds once, then reusing prior refresh token revokes the whole family.
        String refresh1 = (String) tokenResp.get("refresh_token");
        Map<String, Object> rotated = authService.exchangeToken(new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null,
                refresh1, CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signClientAssertion("fake-jti-2"), null, BASE_FHIR_URL), "corr-4");
        String access2 = (String) rotated.get("access_token");
        assertThat(authService.authenticateBearerToken(access2, "corr-5").demographicNo()).isEqualTo(1001);

        assertThatThrownBy(() -> authService.exchangeToken(new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null,
                refresh1, CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signClientAssertion("fake-jti-3"), null, BASE_FHIR_URL), "corr-6"))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> authService.authenticateBearerToken(access2, "corr-7"))
                .isInstanceOf(SmartProtocolException.class);

        // Replaying consumed authorization code revokes grant immediately.
        assertThatThrownBy(() -> authService.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code",
                consent.authorizationCode(), REDIRECT_URI, verifier, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion("fake-jti-4"), null,
                BASE_FHIR_URL), "corr-8"))
                .isInstanceOf(SmartProtocolException.class);
    }

    @Test
    void shouldEnforceDirectOneIdOfflineAccessProhibitionTtlCapAndLivePredicate() throws Exception {
        LoggedInInfo staff = fakeClinician(42, "999998");
        Instant oneIdCap = NOW.plusSeconds(180);
        when(directOneIdVerifier.verify(777L)).thenReturn(SmartDirectOneIdVerifier.VerificationResult.allowed(oneIdCap));

        var issuedLaunch = launchService.createEhrLaunch(staff, 1001, null, null, 777L, "corr-oid");
        String verifier = "FAKE-direct-oneid-pkce-verifier-0123456789abcdef";
        String challenge = s256Challenge(verifier);

        // offline_access MUST be rejected on Direct ONE ID launches.
        assertThatThrownBy(() -> authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch offline_access patient/Patient.rs", "st-1", BASE_FHIR_URL,
                issuedLaunch.launchToken(), challenge, "S256", BASE_FHIR_URL, "corr-oid"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getErrorCode()).isEqualTo("invalid_scope"));

        // Valid scope without offline_access succeeds and caps expires_in to 180s (below configured 900s).
        var staged = authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch patient/Patient.rs", "st-2", BASE_FHIR_URL, issuedLaunch.launchToken(),
                challenge, "S256", BASE_FHIR_URL, "corr-oid");
        var consent = authService.decideConsent(staged.handle(), staff, true, "corr-oid");
        Map<String, Object> tokenResp = authService.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code",
                consent.authorizationCode(), REDIRECT_URI, verifier, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion("fake-jti-oid"), null,
                BASE_FHIR_URL), "corr-oid");

        assertThat((Long) tokenResp.get("expires_in")).isLessThanOrEqualTo(180L);
        assertThat(tokenResp).doesNotContainKey("refresh_token");

        // Live Direct ONE ID predicate runs on bearer access: once ONE ID grant revokes, bearer fails closed!
        String bearer = (String) tokenResp.get("access_token");
        assertThat(authService.authenticateBearerToken(bearer, "corr-oid-2").oneIdBrowserGrantId()).isEqualTo(777L);

        when(directOneIdVerifier.verify(777L))
                .thenReturn(SmartDirectOneIdVerifier.VerificationResult.denied("GRANT_STATUS_REVOKED"));
        assertThatThrownBy(() -> authService.authenticateBearerToken(bearer, "corr-oid-3"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(401));
    }

    @Test
    void shouldSupportClientSecretBasicAndRejectInvalidAud() {
        SmartClient basicClient = new SmartClient();
        basicClient.setId(2L);
        basicClient.setClientId("FAKE-basic-client");
        basicClient.setDisplayName("FAKE Symmetric Client");
        basicClient.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        basicClient.setClientSecretHash(SmartSecretHasher.hashClientSecret("FAKE-super-secret-value-123456"));
        basicClient.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        basicClient.setAllowedScopes("launch patient/Patient.rs");
        basicClient.setEnabled(true);
        when(clientDao.findByClientId("FAKE-basic-client")).thenReturn(Optional.of(basicClient));

        LoggedInInfo staff = fakeClinician(42, "999998");
        var issuedLaunch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-basic");
        String verifier = "FAKE-basic-pkce-verifier-0123456789abcdefghijk";
        String challenge = s256Challenge(verifier);

        // Wrong aud MUST fail closed.
        assertThatThrownBy(() -> authService.stageAuthorizeRequest("FAKE-basic-client", REDIRECT_URI, "code",
                "launch patient/Patient.rs", "st-b", "https://evil.example.test/fhir/r4", issuedLaunch.launchToken(),
                challenge, "S256", BASE_FHIR_URL, "corr-basic"))
                .isInstanceOf(SmartProtocolException.class);

        var staged = authService.stageAuthorizeRequest("FAKE-basic-client", REDIRECT_URI, "code", "launch patient/Patient.rs",
                "st-b", BASE_FHIR_URL, issuedLaunch.launchToken(), challenge, "S256", BASE_FHIR_URL, "corr-basic");
        var consent = authService.decideConsent(staged.handle(), staff, true, "corr-basic");
        String basicHeader = "Basic " + Base64.getEncoder().encodeToString(
                "FAKE-basic-client:FAKE-super-secret-value-123456".getBytes(StandardCharsets.UTF_8));
        Map<String, Object> tokenResp = authService.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code",
                consent.authorizationCode(), REDIRECT_URI, verifier, null, null, null, null, basicHeader, BASE_FHIR_URL), "corr-basic");
        assertThat(tokenResp.get("access_token")).isNotNull();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "  "})
    @DisplayName("should not take its own address from the request when none is configured")
    void shouldAnswerUnavailable_withoutConfiguredBaseUrl(String configured) throws Exception {
        String launch = launchService.createEhrLaunch(
                fakeClinician(42, "999998"), 1001, null, null, null, "corr-host").launchToken();
        SmartPlatformConfig config = configDao.findSingleton().orElseThrow();
        config.setFhirBaseUrl(configured);

        assertThatThrownBy(() -> stage(launch, "launch patient/Patient.rs")).satisfies(this::isUnavailable);
        assertThatThrownBy(() -> authService.exchangeToken(codeRequest("FAKE-code", "fake-jti-host"), "corr-host"))
                .as("a client assertion that was addressed to another server")
                .satisfies(this::isUnavailable);
        assertThat(usedJtis).isEmpty();
    }

    private void isUnavailable(Throwable refused) {
        assertThat(refused).isInstanceOfSatisfying(SmartProtocolException.class, answer -> {
            assertThat(answer.getHttpStatus()).isEqualTo(503);
            assertThat(answer.getErrorCode()).isEqualTo("temporarily_unavailable");
        });
    }

    @Test
    void shouldRequireEnabledSmartConfig_andKeepSecObjectDescriptionsWithin60Chars() throws Exception {
        when(configDao.findSingleton()).thenReturn(Optional.of(new SmartPlatformConfig()));
        assertThat(authService.loadEnabledSmartConfig()).isEmpty();
        when(configDao.findSingleton()).thenReturn(Optional.empty());
        assertThat(authService.loadEnabledSmartConfig()).isEmpty();

        String sql = Files.readString(Path.of(
                "database/mysql/migration/on/V1.0.59.90__smart_ereferral_econsult_foundation.sql"),
                StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile(
                "INSERT INTO secObjectName[^;]*?SELECT\\s+'([^']+)'\\s*,\\s*'([^']+)'",
                Pattern.DOTALL).matcher(sql);
        int count = 0;
        while (matcher.find()) {
            count++;
            assertThat(matcher.group(2).length())
                    .as("secObjectName.description for %s must be <= 60 chars", matcher.group(1))
                    .isLessThanOrEqualTo(60);
        }
        assertThat(count).isGreaterThanOrEqualTo(3);
    }

    @Test
    void shouldOmitSensitiveTokensFromToString() {
        SmartPkceValidator.validateChallenge(s256Challenge("FAKE-verifier-012345678901234567890123456789012345"), "S256");
        SmartAuthorizationService.TokenRequest req = new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-SECRET-CODE",
                REDIRECT_URI, "FAKE-VERIFIER", "FAKE-REFRESH", CLIENT_ID, "jwt", "FAKE-ASSERTION", "Basic FAKE-CREDS",
                BASE_FHIR_URL);
        assertThat(req.toString())
                .doesNotContain("FAKE-SECRET-CODE")
                .doesNotContain("FAKE-VERIFIER")
                .doesNotContain("FAKE-REFRESH")
                .doesNotContain("FAKE-ASSERTION")
                .doesNotContain("FAKE-CREDS");
    }

    @Test
    void shouldDelegateReplayRevocationsAndJtiRecordingToRequiresNewService() throws Exception {
        // Phase C B1 & NEW-BLOCKER-1: verify SmartReplayProtectionService carries Propagation.REQUIRES_NEW on all 3 methods
        var cls = io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService.class;
        var revokeMethod = cls.getMethod("revokeGrantAndFamily", String.class, String.class, String.class, Instant.class);
        var jtiMethod = cls.getMethod("recordJtiIfFresh", String.class, String.class, Instant.class, Instant.class);
        var consumeCodeMethod = cls.getMethod("consumeCodeAtomically", Long.class, Instant.class);
        for (var m : List.of(revokeMethod, jtiMethod, consumeCodeMethod)) {
            assertThat(m.getAnnotation(org.springframework.transaction.annotation.Transactional.class).propagation())
                    .as("%s must run in REQUIRES_NEW", m.getName())
                    .isEqualTo(org.springframework.transaction.annotation.Propagation.REQUIRES_NEW);
        }

        var replaySvc = org.mockito.Mockito.spy(
                new io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService(
                        authorizationDao, jtiReplayDao));
        SmartJwtAssertionVerifier jwtVerifier = new SmartJwtAssertionVerifier(replaySvc, fixedClock);
        SmartAuthorizationService svc = new SmartAuthorizationService(
                configDao, clientDao, launchContextDao, authorizationDao,
                replaySvc, jwtVerifier, new SmartIdTokenIssuer(signingKeyDao, envelopeService),
                directOneIdVerifier, new SmartOriginValidator(), securityInfoManager, null, fixedClock);
        svc.setDemographicDao(patients);
        svc.setDemographicMergedDao(mergedPatients);

        LoggedInInfo staff = fakeClinician(42, "999998");
        var issuedLaunch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-b1");
        String verifier = "FAKE-b1-pkce-verifier-value-with-sufficient-entropy-0123456";
        String challenge = s256Challenge(verifier);
        var staged = svc.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "launch offline_access patient/Patient.rs", "st-b1", BASE_FHIR_URL, issuedLaunch.launchToken(),
                challenge, "S256", BASE_FHIR_URL, "corr-b1");
        var consent = svc.decideConsent(staged.handle(), staff, true, "corr-b1");

        // Failed PKCE check throws SmartProtocolException, but jti MUST already be recorded via REQUIRES_NEW!
        String badPkceAssertion = signClientAssertion("fake-jti-b1-bad-pkce");
        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code", consent.authorizationCode(),
                REDIRECT_URI, "WRONG-PKCE-VERIFIER-VALUE-12345678901234567890", null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, badPkceAssertion, null, BASE_FHIR_URL), "corr-b1"))
                .isInstanceOf(SmartProtocolException.class);
        verify(replaySvc).recordJtiIfFresh(eq(CLIENT_ID), anyString(), any(), eq(NOW));

        // Legitimate exchange consumes the authorization code via REQUIRES_NEW
        Map<String, Object> issued = svc.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code",
                consent.authorizationCode(), REDIRECT_URI, verifier, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion("fake-jti-b1-ok"), null,
                BASE_FHIR_URL), "corr-b1-ok");
        assertThat(issued.get("access_token")).isNotNull();
        verify(replaySvc).consumeCodeAtomically(any(), eq(NOW));

        // Refresh rotation uses up the prior refresh token in the transaction that saves the renewed grant,
        // and before it: a separate transaction would let a revocation pass between the two.
        String refreshToken = (String) issued.get("refresh_token");
        Map<String, Object> rotated = svc.exchangeToken(new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null,
                refreshToken, CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signClientAssertion("fake-jti-b1-rot"), null, BASE_FHIR_URL), "corr-b1-rot");
        assertThat(rotated.get("access_token")).isNotNull();
        var rotation = org.mockito.Mockito.inOrder(authorizationDao);
        rotation.verify(authorizationDao).consumeRefreshAtomically(any(), eq(NOW));
        rotation.verify(authorizationDao).persist(any(SmartAuthorization.class));

        // Replaying the consumed authorization code delegates revocation through REQUIRES_NEW even as SmartProtocolException is thrown
        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code", consent.authorizationCode(),
                REDIRECT_URI, verifier, null, CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signClientAssertion("fake-jti-b1-replay"), null, BASE_FHIR_URL), "corr-b1-replay"))
                .isInstanceOf(SmartProtocolException.class);
        verify(replaySvc).revokeGrantAndFamily(anyString(), any(), eq("AUTH_CODE_REPLAY"), eq(NOW));

        // NEW-BLOCKER-1: revoked Direct ONE ID grant MUST trigger REQUIRES_NEW revocation BEFORE consumeCodeAtomically!
        org.mockito.Mockito.reset(replaySvc);
        when(directOneIdVerifier.verify(888L)).thenReturn(
                SmartDirectOneIdVerifier.VerificationResult.allowed(NOW.plusSeconds(300)));
        var oidLaunch = launchService.createEhrLaunch(staff, 1001, null, null, 888L, "corr-b1-oid");
        var oidStaged = svc.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code", "launch patient/Patient.rs",
                "st-b1-oid", BASE_FHIR_URL, oidLaunch.launchToken(), challenge, "S256", BASE_FHIR_URL, "corr-b1-oid");
        var oidConsent = svc.decideConsent(oidStaged.handle(), staff, true, "corr-b1-oid");
        when(directOneIdVerifier.verify(888L)).thenReturn(
                SmartDirectOneIdVerifier.VerificationResult.denied("GRANT_STATUS_REVOKED"));
        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code",
                oidConsent.authorizationCode(), REDIRECT_URI, verifier, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion("fake-jti-b1-oid-rev"),
                null, BASE_FHIR_URL), "corr-b1-oid-rev"))
                .isInstanceOf(SmartProtocolException.class);
        verify(replaySvc).revokeGrantAndFamily(anyString(), any(), eq("GRANT_STATUS_REVOKED"), eq(NOW));
        verify(replaySvc, never()).consumeCodeAtomically(any(), any());
    }

    @Test
    void shouldFailClosedOnDirectOneIdNullGrantId_andRejectMultiAudOrDualClientAuth() throws Exception {
        // Phase C B4: AUTH_METHOD_ONEID_DIRECT with null oneIdBrowserGrantId MUST fail closed on bearer auth
        SmartAuthorization badAuth = new SmartAuthorization();
        badAuth.setId(999L);
        badAuth.setGrantId("grant-bad-oid");
        badAuth.setClientId(CLIENT_ID);
        badAuth.setProviderNo("999998");
        badAuth.setSecurityNo(42);
        badAuth.setDemographicNo(1001);
        badAuth.setGrantedScopes("patient/Patient.rs");
        badAuth.setAuthMethod(SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT);
        badAuth.setOneIdBrowserGrantId(null);
        badAuth.setStatus(SmartAuthorization.STATUS_ACTIVE);
        badAuth.setAccessTokenHash(SmartSecretHasher.sha256Hex("FAKE-corrupt-direct-token"));
        badAuth.setAccessExpiresAt(NOW.plusSeconds(300));
        badAuth.setExpiresAt(NOW.plusSeconds(300));
        authsById.put(999L, badAuth);

        assertThatThrownBy(() -> authService.authenticateBearerToken("FAKE-corrupt-direct-token", "corr-b4"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(401));
        verify(directOneIdVerifier, never()).verify(any());

        // Phase C Minor 16a: multi-element aud array MUST be rejected
        JWTClaimsSet multiAudClaims = new JWTClaimsSet.Builder()
                .issuer(CLIENT_ID)
                .subject(CLIENT_ID)
                .audience(List.of(TOKEN_URL, "https://other.example.test/token"))
                .jwtID("fake-jti-multi-aud")
                .issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plusSeconds(120)))
                .build();
        SignedJWT multiAudJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(clientEcKey.getKeyID()).build(),
                multiAudClaims);
        multiAudJwt.sign(new ECDSASigner(clientEcKey));

        assertThatThrownBy(() -> authService.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code",
                REDIRECT_URI, "FAKE-verifier-12345678901234567890123456789012345", null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, multiAudJwt.serialize(), null,
                BASE_FHIR_URL), "corr-m16a"))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessageContaining("aud");

        // Phase C Minor 16b: supplying BOTH client_assertion AND Authorization: Basic MUST be rejected (400 invalid_request)
        String basicHeader = "Basic " + Base64.getEncoder().encodeToString(
                (CLIENT_ID + ":FAKE-secret").getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> authService.exchangeToken(new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code",
                REDIRECT_URI, "FAKE-verifier-12345678901234567890123456789012345", null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion("fake-jti-dual-auth"),
                basicHeader, BASE_FHIR_URL), "corr-m16b"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> {
                    SmartProtocolException spe = (SmartProtocolException) ex;
                    assertThat(spe.getHttpStatus()).isEqualTo(400);
                    assertThat(spe.getErrorCode()).isEqualTo("invalid_request");
                });
    }

    @Test
    @DisplayName("should refuse the launch when the identity token it asks for cannot be signed")
    void shouldRefuseLaunch_whenSigningKeyIsMissing() {
        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.empty());
        LoggedInInfo staff = fakeClinician(42, "999998");
        String launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-key").launchToken();

        assertThatThrownBy(() -> stage(launch, "openid fhirUser launch patient/Patient.rs"))
                .isInstanceOfSatisfying(SmartProtocolException.class, refused -> {
                    assertThat(refused.getHttpStatus()).isEqualTo(503);
                    assertThat(refused.getErrorCode()).isEqualTo("temporarily_unavailable");
                });
        assertThatThrownBy(() -> stage(launch, "openid launch patient/Patient.rs"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refused -> assertThat(refused.getHttpStatus()).isEqualTo(503));
        assertThat(stage(launch, "launch patient/Patient.rs").handle())
                .as("an application that wants no identity token").isNotBlank();
    }

    @Test
    @DisplayName("should keep the code and the refresh token usable when the identity token cannot be signed")
    void shouldUseUpNothing_whenSigningKeyIsMissing() throws Exception {
        var audit = mock(io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService.class);
        SmartAuthorizationService audited = new SmartAuthorizationService(configDao, clientDao, launchContextDao,
                authorizationDao, new SmartJwtAssertionVerifier(jtiReplayDao, fixedClock),
                new SmartIdTokenIssuer(signingKeyDao, envelopeService), directOneIdVerifier, new SmartOriginValidator(),
                securityInfoManager, audit, fixedClock);
        audited.setDemographicDao(patients);
        audited.setDemographicMergedDao(mergedPatients);
        LoggedInInfo staff = fakeClinician(42, "999998");
        String launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-key").launchToken();
        var staged = audited.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch offline_access patient/Patient.rs", "FAKE-state", BASE_FHIR_URL, launch,
                s256Challenge(FAKE_VERIFIER), "S256", BASE_FHIR_URL, "corr-key");
        String code = audited.decideConsent(staged.handle(), staff, true, "corr-key").authorizationCode();

        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> audited.exchangeToken(codeRequest(code, "fake-jti-key-1"), "corr-key"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refused -> assertThat(refused.getHttpStatus()).isEqualTo(503));
        verify(audit, never()).record(any(), any(), eq("SMART_TOKEN_ISSUED"), any(), any(), any(), any(), any());

        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.of(serverKey));
        Map<String, Object> issued = audited.exchangeToken(codeRequest(code, "fake-jti-key-2"), "corr-key");
        assertThat(issued.get("id_token")).isNotNull();
        String refreshToken = (String) issued.get("refresh_token");

        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> audited.exchangeToken(refreshRequest(refreshToken, "fake-jti-key-3"), "corr-key"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refused -> assertThat(refused.getHttpStatus()).isEqualTo(503));

        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.of(serverKey));
        assertThat(audited.exchangeToken(refreshRequest(refreshToken, "fake-jti-key-4"), "corr-key").get("id_token"))
                .isNotNull();
    }

    @ParameterizedTest
    @MethodSource("nonces")
    @DisplayName("should return the nonce only for the initial exchange in the bound clinician session")
    void shouldReturnNonce_inIdTokenOfLaunch(String nonce) throws Exception {
        LoggedInInfo staff = fakeClinician(42, "999998");
        String launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-nonce").launchToken();
        var staged = authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch offline_access patient/Patient.rs", "FAKE-state", BASE_FHIR_URL, launch,
                s256Challenge(FAKE_VERIFIER), "S256", BASE_FHIR_URL, "corr-nonce", null, null, nonce);
        String code = authService.decideConsent(staged.handle(), staff, true, "corr-nonce").authorizationCode();

        Map<String, Object> issued = authService.exchangeToken(codeRequest(code, "fake-jti-nonce-1"), "corr-nonce");

        assertThat(claims(issued).getClaim("nonce")).isEqualTo(nonce);
        assertThat(code).matches("[A-Za-z0-9._-]{43,3000}");
        assertThat(claims(authService.exchangeToken(
                refreshRequest((String) issued.get("refresh_token"), "fake-jti-nonce-2"), "corr-nonce")).getClaims())
                .as("the token of a refresh (OpenID Connect Core 12.2)").doesNotContainKey("nonce");
    }

    static List<String> nonces() {
        return List.of("FAKE-n-0S6_WzA2Mj", " FAKE nonce.+/=&%?#\"\u00e9\uD83D\uDE00 ", "\u4e2d".repeat(512));
    }

    @Test
    @DisplayName("should add no nonce to the identity token when the application sent none")
    void shouldAddNoNonce_whenNoneWasSent() throws Exception {
        LoggedInInfo staff = fakeClinician(42, "999998");
        String launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-nonce").launchToken();
        String handle = stage(launch, "openid fhirUser launch patient/Patient.rs").handle();
        String code = authService.decideConsent(handle, staff, true, "corr-nonce").authorizationCode();

        assertThat(code).doesNotContain(".");
        assertThat(claims(authService.exchangeToken(codeRequest(code, "fake-jti-nonce-3"), "corr-nonce")).getClaims())
                .containsKey("fhirUser").doesNotContainKey("nonce");
    }

    @Test
    @DisplayName("should refuse a nonce that is too long and a code whose nonce was exchanged")
    void shouldRefuseNonce_whenTooLongOrChanged() throws Exception {
        LoggedInInfo staff = fakeClinician(42, "999998");
        String launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-nonce").launchToken();
        assertThatThrownBy(() -> authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch patient/Patient.rs", "FAKE-state", BASE_FHIR_URL, launch,
                s256Challenge(FAKE_VERIFIER), "S256", BASE_FHIR_URL, "corr-nonce", null, null, "n".repeat(513)))
                .isInstanceOfSatisfying(SmartProtocolException.class, refused -> {
                    assertThat(refused.getHttpStatus()).isEqualTo(400);
                    assertThat(refused.getErrorCode()).isEqualTo("invalid_request");
                });

        String handle = authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code",
                "openid fhirUser launch patient/Patient.rs", "FAKE-state", BASE_FHIR_URL, launch,
                s256Challenge(FAKE_VERIFIER), "S256", BASE_FHIR_URL, "corr-nonce", null, null, "FAKE-nonce").handle();
        String code = authService.decideConsent(handle, staff, true, "corr-nonce").authorizationCode();
        String changed = code.split("\\.")[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString("FAKE-other".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> authService.exchangeToken(codeRequest(changed, "fake-jti-nonce-4"), "corr-nonce"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refused -> assertThat(refused.getErrorCode()).isEqualTo("invalid_grant"));
    }

    @Test
    @DisplayName("should narrow the access token only, so that a later refresh gets the approved scopes back")
    void shouldKeepApprovedScopes_whenRefreshAsksForFewer() throws Exception {
        String approved = "openid fhirUser launch offline_access patient/Patient.rs patient/ServiceRequest.rs";
        Map<String, Object> issued = authService.exchangeToken(
                codeRequest(approvedCode(approved), "fake-jti-narrow-1"), "corr-narrow");

        Map<String, Object> narrowed = refresh(issued, "patient/Patient.rs", "fake-jti-narrow-2");
        assertThat(narrowed.get("scope")).isEqualTo("patient/Patient.rs");
        assertThat(narrowed).doesNotContainKey("id_token");
        assertThat(scopesOf(narrowed)).isEqualTo("patient/Patient.rs");

        Map<String, Object> whole = refresh(narrowed, null, "fake-jti-narrow-3");
        assertThat(whole.get("scope")).isEqualTo(approved);
        assertThat(whole).containsKey("id_token");
        assertThat(scopesOf(whole)).isEqualTo(approved);

        Map<String, Object> other = refresh(whole, "patient/ServiceRequest.rs", "fake-jti-narrow-4");
        assertThat(scopesOf(refresh(other, "patient/Patient.r", "fake-jti-narrow-5"))).isEqualTo("patient/Patient.r");
    }

    @Test
    @DisplayName("should name the approved scopes, not the client's list, when a refresh asks for more")
    void shouldNameApprovedScopes_whenRefreshAsksForMore() throws Exception {
        String approved = "launch offline_access patient/Patient.rs";
        Map<String, Object> issued = authService.exchangeToken(
                codeRequest(approvedCode(approved), "fake-jti-more-1"), "corr-more");

        assertThatThrownBy(() -> refresh(issued, "patient/Patient.rs user/ServiceRequest.cruds", "fake-jti-more-2"))
                .as("a scope that the client's list has and the clinician did not approve")
                .isInstanceOfSatisfying(SmartProtocolException.class, refused -> {
                    assertThat(refused.getHttpStatus()).isEqualTo(400);
                    assertThat(refused.getErrorCode()).isEqualTo("invalid_scope");
                    assertThat(refused.getMessage()).contains("approved").doesNotContain("allowlist");
                });
        assertThat(scopesOf(refresh(issued, null, "fake-jti-more-3"))).isEqualTo(approved);
    }

    @Test
    @DisplayName("should refuse a narrowed access token whose scopes were changed or cut off")
    void shouldRefuseAccessToken_whenItsScopesWereChanged() throws Exception {
        String approved = "launch offline_access patient/Patient.rs patient/ServiceRequest.rs";
        Map<String, Object> issued = authService.exchangeToken(
                codeRequest(approvedCode(approved), "fake-jti-forge-1"), "corr-forge");
        String token = (String) refresh(issued, "patient/Patient.rs", "fake-jti-forge-2").get("access_token");
        String random = token.split("\\.")[0];

        for (String forged : List.of(random, random + ".", random + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(approved.getBytes(StandardCharsets.UTF_8)))) {
            assertThatThrownBy(() -> authService.authenticateBearerToken(forged, "corr-forge"))
                    .isInstanceOfSatisfying(SmartProtocolException.class,
                            refused -> assertThat(refused.getHttpStatus()).isEqualTo(401));
        }
        assertThat(token).matches("[A-Za-z0-9._-]+");
    }

    @Test
    @DisplayName("should accept the narrowed access token of the longest scope list")
    void shouldAcceptAccessToken_withLongestNarrowedScopes() throws Exception {
        String everyRecord = java.util.stream.Stream.of("AllergyIntolerance", "MedicationStatement", "DiagnosticReport",
                        "QuestionnaireResponse", "DocumentReference", "HealthcareService", "PractitionerRole")
                .flatMap(type -> java.util.stream.Stream.of("c", "r", "u", "d", "s").map(may -> "user/" + type + "." + may))
                .collect(java.util.stream.Collectors.joining(" "));
        assertThat(everyRecord.length()).isBetween(800, 1024);
        clientDao.findByClientId(CLIENT_ID).orElseThrow().setAllowedScopes("launch offline_access user/*.cruds");
        Map<String, Object> issued = authService.exchangeToken(
                codeRequest(approvedCode("launch offline_access user/*.cruds"), "fake-jti-long-1"), "corr-long");

        assertThat(scopesOf(refresh(issued, everyRecord, "fake-jti-long-2"))).isEqualTo(everyRecord);
    }

    @ParameterizedTest(name = "{0}={1} -> {2}")
    @CsvSource({
        "scope,                 launch user/*.cruds,        invalid_scope",
        "scope,                 patient/Patient.rs,         invalid_scope",
        "response_type,         token,                      unsupported_response_type",
        "code_challenge_method, plain,                      invalid_request",
        "aud,                   https://other.example.test, invalid_request",
        "launch,                FAKE-launch-of-yesterday,   invalid_request",
        "launch,                ,                           invalid_request",
        "nonce,                 two values,                 invalid_request",
    })
    @DisplayName("should send the browser back to the application with the reason when its request is refused")
    void shouldReturnToApplication_whenRequestIsRefused(String parameter, String value, String error) throws Exception {
        MockHttpServletRequest request = authorizeRequest(42);
        if ("two values".equals(value)) {
            request.setParameter(parameter, "FAKE-1", "FAKE-2");
        } else {
            request.setParameter(parameter, value == null ? "" : value);
        }

        MockHttpServletResponse response = authorize(request);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getContentAsString()).isEmpty();
        Map<String, String> answer = answerTo(REDIRECT_URI, response);
        assertThat(answer).containsEntry("error", error).containsEntry("state", "FAKE state&x=1")
                .containsEntry("iss", BASE_FHIR_URL).containsOnlyKeys("error", "error_description", "state", "iss");
        assertThat(answer.get("error_description")).matches("[\\x20-\\x21\\x23-\\x5B\\x5D-\\x7E]+");
    }

    @Test
    @DisplayName("should send the browser back when the launch was made for another user or its state is missing")
    void shouldReturnToApplication_whenUserOrStateIsWrong() throws Exception {
        assertThat(answerTo(REDIRECT_URI, authorize(authorizeRequest(43))))
                .containsEntry("error", "access_denied").containsEntry("state", "FAKE state&x=1");
        verify(auditService).record(eq("999998"), eq(1001), eq("SMART_AUTHORIZE_STAGE"), any(), eq(CLIENT_ID),
                eq("DENIED"), any(), eq("LAUNCH_OWNER_MISMATCH"));

        MockHttpServletRequest withoutState = authorizeRequest(42);
        withoutState.removeParameter("state");
        assertThat(answerTo(REDIRECT_URI, authorize(withoutState)))
                .containsEntry("error", "invalid_request").doesNotContainKey("state");

        MockHttpServletRequest longState = authorizeRequest(42);
        longState.setParameter("state", "s".repeat(513));
        assertThat(answerTo(REDIRECT_URI, authorize(longState)))
                .containsEntry("error", "invalid_request").doesNotContainKey("state");

        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.empty());
        assertThat(answerTo(REDIRECT_URI, filter(authorizeRequest(42))))
                .containsEntry("error", "temporarily_unavailable");
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
        "client_id,    FAKE-unknown-client,                      unauthorized_client",
        "client_id,    ,                                         unauthorized_client",
        "redirect_uri, https://partner.example.test/smart/other, invalid_request",
        "redirect_uri, ,                                         invalid_request",
    })
    @DisplayName("should never send the browser to an address that is not registered for the application")
    void shouldAnswerHere_whenCallbackIsNotRegistered(String parameter, String value, String error) throws Exception {
        MockHttpServletRequest request = authorizeRequest(42);
        request.setParameter(parameter, value == null ? "" : value);
        request.setParameter("response_type", "token");
        request.setParameter("state", "FAKE-1", "FAKE-2");

        MockHttpServletResponse response = authorize(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Location")).isNull();
        assertThat(response.getContentAsString()).contains("\"" + error + "\"");
    }

    @Test
    @DisplayName("should ask for the kind of sign-in that the application tried at the token endpoint")
    void shouldChallengeWithBasic_whenBasicSignInFails() throws Exception {
        MockHttpServletRequest basic = tokenRequest();
        basic.addHeader("Authorization", "Basic " + Base64.getEncoder().encodeToString(
                "FAKE-client:FAKE-wrong".getBytes(StandardCharsets.UTF_8)));
        MockHttpServletResponse refused = filter(basic);
        assertThat(refused.getStatus()).isEqualTo(401);
        assertThat(refused.getContentAsString()).contains("\"invalid_client\"");
        assertThat(refused.getHeaders("WWW-Authenticate")).containsExactly("Basic realm=\"CARLOS SMART\"");

        MockHttpServletRequest assertion = tokenRequest();
        assertion.setParameter("client_assertion", "FAKE");
        assertThat(filter(assertion).getHeader("WWW-Authenticate")).isEqualTo("Bearer error=\"invalid_client\"");
    }

    private static MockHttpServletRequest tokenRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/token");
        request.setContextPath("/carlos");
        request.setServletPath("/fhir/r4/smart/token");
        request.setSecure(true);
        request.setContentType("application/x-www-form-urlencoded");
        request.setContent(new byte[1]);
        request.setParameter("grant_type", "authorization_code");
        return request;
    }

    /** A correct request for a launch of login 42, sent in the session of the given login. */
    private MockHttpServletRequest authorizeRequest(int sessionLogin) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/fhir/r4/smart/authorize");
        request.setContextPath("/carlos");
        request.setServletPath("/fhir/r4/smart/authorize");
        request.setSecure(true);
        Security security = new Security();
        security.setSecurityNo(sessionLogin);
        security.setProviderNo("999998");
        request.getSession(true).setAttribute(SessionConstants.LOGGED_IN_SECURITY, security);
        String launch = launchService.createEhrLaunch(
                fakeClinician(42, "999998"), 1001, null, null, null, "corr-callback").launchToken();
        request.setParameters(Map.of("client_id", CLIENT_ID, "redirect_uri", REDIRECT_URI, "response_type", "code",
                "scope", "openid launch patient/Patient.rs", "state", "FAKE state&x=1", "aud", BASE_FHIR_URL,
                "launch", launch, "code_challenge", s256Challenge(FAKE_VERIFIER), "code_challenge_method", "S256"));
        return request;
    }

    private MockHttpServletResponse authorize(MockHttpServletRequest request) throws Exception {
        assertThat(filter(authorizeRequest(42)).getHeader("Location"))
                .as("the correct request").startsWith("/carlos/smart/consent?request=");
        return filter(request);
    }

    private MockHttpServletResponse filter(MockHttpServletRequest request) throws Exception {
        FhirSmartProtocolFilter filter =
                new FhirSmartProtocolFilter(authService, mock(SmartAdminService.class), List.of(),
                        new io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy(new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability(() -> "ON")),
                        fixedClock);
        filter.setMaintenanceFilter(mock(CdsImportMaintenanceFilter.class));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, mock(FilterChain.class));
        return response;
    }

    private static Map<String, String> answerTo(String callback, MockHttpServletResponse response) {
        assertThat(response.getHeader("Location")).startsWith(callback + "?");
        return java.util.Arrays.stream(java.net.URI.create(response.getHeader("Location")).getRawQuery().split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(java.util.stream.Collectors.toMap(pair -> pair[0],
                        pair -> java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
    }

    @ParameterizedTest
    @CsvSource({
        "openid fhirUser launch offline_access patient/Patient.rs, " + REDIRECT_URI,
        "openid fhirUser launch offline_access patient/Patient.rs patient/ServiceRequest.rs, https://partner.example.test/new"})
    @DisplayName("should end a grant that goes beyond what is registered for the application now")
    void shouldRefuseRefresh_whenApplicationMayDoLess(String allowedNow, String addressNow) throws Exception {
        Map<String, Object> tokens = authService.exchangeToken(codeRequest(approvedCode(
                "openid fhirUser launch offline_access patient/Patient.rs patient/ServiceRequest.rs"), "jti-less-1"), "corr");
        registerNow(allowedNow, addressNow);

        assertThatThrownBy(() -> authService.exchangeToken(
                refreshRequest((String) tokens.get("refresh_token"), "jti-less-2"), "corr"))
                .isInstanceOfSatisfying(SmartProtocolException.class, refused -> {
                    assertThat(refused.getHttpStatus()).isEqualTo(400);
                    assertThat(refused.getErrorCode()).isEqualTo("invalid_grant");
                });

        assertThat(authsById.values()).extracting(SmartAuthorization::getStatus, SmartAuthorization::getRevocationReason)
                .containsOnly(org.assertj.core.groups.Tuple.tuple(SmartAuthorization.STATUS_REVOKED, "CLIENT_CONFIG_CHANGED"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectRefresh_whenClientSettingsChangeAfterClaim(boolean redirectChanged) throws Exception {
        Map<String, Object> tokens = authService.exchangeToken(codeRequest(approvedCode(
                "openid fhirUser launch offline_access patient/Patient.rs"), "jti-first"), "corr");
        SmartClient current = clientDao.findByClientId(CLIENT_ID).orElseThrow();
        SmartClient changed = new SmartClient();
        org.springframework.beans.BeanUtils.copyProperties(current, changed);
        if (redirectChanged) {
            changed.setRedirectUrisJson("[]");
        } else {
            changed.setAllowedScopes("launch");
        }
        when(clientDao.findByClientIdWithLock(CLIENT_ID, jakarta.persistence.LockModeType.PESSIMISTIC_READ))
                .thenReturn(Optional.of(changed));

        assertThatThrownBy(() -> refresh(tokens, null, "jti-second"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refused -> assertThat(refused.getErrorCode()).isEqualTo("invalid_client"));
        assertThat(authsById.values()).singleElement()
                .extracting(SmartAuthorization::getStatus).isEqualTo(SmartAuthorization.STATUS_REVOKED);
    }

    @Test
    @DisplayName("should not connect an application whose scopes were reduced while the clinician was asked")
    void shouldRefuseCode_whenApplicationMayDoLess() throws Exception {
        String code = approvedCode("launch patient/Patient.rs patient/ServiceRequest.rs");
        registerNow("launch patient/Patient.rs", REDIRECT_URI);

        assertThatThrownBy(() -> authService.exchangeToken(codeRequest(code, "jti-less-3"), "corr"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refused -> assertThat(refused.getErrorCode()).isEqualTo("invalid_grant"));
        assertThat(authsById.values()).singleElement()
                .extracting(SmartAuthorization::getStatus).isEqualTo(SmartAuthorization.STATUS_REVOKED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should send no answer to an address that was taken away while the clinician was asked")
    void shouldAnswerNobody_whenAddressIsNoLongerRegistered(boolean approved) {
        String launchToken = launchService.createEhrLaunch(
                fakeClinician(501, "999998"), 1001, null, null, null, "corr").launchToken();
        String handle = stage(launchToken, "launch patient/Patient.rs").handle();
        registerNow("launch patient/Patient.rs", "https://partner.example.test/new");

        assertThatThrownBy(() -> authService.decideConsent(handle, fakeClinician(501, "999998"), approved, "corr"))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(authsById).isEmpty();
    }

    @Test
    @DisplayName("should consume the EHR launch handle on clinician denial and terminal refusal so it cannot be replayed")
    void shouldConsumeLaunchContext_whenConsentDeniedOrRefused() {
        LoggedInInfo staff = fakeClinician(42, "999998");

        // DB-stored redirect_uri is returned by requireRegisteredCallback rather than raw caller input.
        String callerRedirectUri = new StringBuilder(REDIRECT_URI).toString();
        String registeredCallback = authService.requireRegisteredCallback(CLIENT_ID, callerRedirectUri);
        assertThat(registeredCallback).isEqualTo(REDIRECT_URI).isNotSameAs(callerRedirectUri);

        // Clinician denial consumes the launch handle and prevents replay.
        String deniedLaunch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-deny").launchToken();
        var deniedStaged = stage(deniedLaunch, "launch patient/Patient.rs");
        var deniedOutcome = authService.decideConsent(deniedStaged.handle(), staff, false, "corr-deny");
        assertThat(deniedOutcome.authorizationCode()).isNull();
        assertThat(deniedOutcome.errorCode()).isEqualTo("access_denied");
        assertThat(deniedOutcome.redirectUri()).isEqualTo(REDIRECT_URI);
        verify(launchContextDao).consumeAtomically(eq(deniedStaged.launchContextId()), eq(NOW));
        assertThatThrownBy(() -> stage(deniedLaunch, "launch patient/Patient.rs"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(400);
                    assertThat(ex.getErrorCode()).isEqualTo("invalid_request");
                });

        // Terminal refusal on the consent page also consumes the launch handle and prevents replay.
        String refusedLaunch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-refuse").launchToken();
        var refusedStaged = stage(refusedLaunch, "launch patient/Patient.rs");
        authService.denyPendingConsentOnGet(refusedStaged.handle(), staff, true, "CHART_ACCESS_DENIED", "corr-refuse");
        verify(launchContextDao).consumeAtomically(eq(refusedStaged.launchContextId()), eq(NOW));
        assertThatThrownBy(() -> stage(refusedLaunch, "launch patient/Patient.rs"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(400);
                    assertThat(ex.getErrorCode()).isEqualTo("invalid_request");
                });
    }

    private void registerNow(String allowedScopes, String redirectUri) {
        SmartClient client = clientDao.findByClientId(CLIENT_ID).orElseThrow();
        client.setAllowedScopes(allowedScopes);
        client.setRedirectUrisJson("[\"" + redirectUri + "\"]");
    }

    private String approvedCode(String scopes) {
        LoggedInInfo staff = fakeClinician(42, "999998");
        String launch = launchService.createEhrLaunch(staff, 1001, null, null, null, "corr-code").launchToken();
        return authService.decideConsent(stage(launch, scopes).handle(), staff, true, "corr-code").authorizationCode();
    }

    private Map<String, Object> refresh(Map<String, Object> tokens, String scope, String jti) throws Exception {
        return authService.exchangeToken(new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null,
                (String) tokens.get("refresh_token"), CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion(jti), null,
                BASE_FHIR_URL, scope), "corr-refresh");
    }

    private String scopesOf(Map<String, Object> tokens) {
        return authService.authenticateBearerToken((String) tokens.get("access_token"), "corr-bearer").grantedScopes();
    }

    @Test
    @DisplayName("should issue the identity token for openid alone and name the FHIR user only for fhirUser")
    void shouldIssueIdToken_withOpenidAlone() throws Exception {
        Map<String, Object> issued = authService.exchangeToken(
                codeRequest(approvedCode("openid launch offline_access patient/Patient.rs"), "fake-jti-openid-1"), "corr-openid");

        assertThat(issued).containsKey("id_token");
        assertThat(claims(issued).getSubject()).isEqualTo("practitioner:999998");
        assertThat(claims(issued).getClaims()).doesNotContainKey("fhirUser");

        Map<String, Object> renewed = refresh(issued, null, "fake-jti-openid-2");
        assertThat(claims(renewed).getSubject()).as("OpenID Connect Core 12.2").isEqualTo("practitioner:999998");
        assertThat(claims(renewed).getClaims()).doesNotContainKey("fhirUser");
    }

    @Test
    @DisplayName("should issue no identity token without openid")
    void shouldIssueNoIdToken_withoutOpenid() throws Exception {
        assertThat(authService.exchangeToken(
                codeRequest(approvedCode("fhirUser launch patient/Patient.rs"), "fake-jti-openid-3"), "corr-openid"))
                .doesNotContainKey("id_token");
    }

    private static JWTClaimsSet claims(Map<String, Object> tokenResponse) throws Exception {
        return SignedJWT.parse((String) tokenResponse.get("id_token")).getJWTClaimsSet();
    }

    private static final String FAKE_VERIFIER = "FAKE-verifier-012345678901234567890123456789012345";

    private SmartAuthorizationService.PendingConsent stage(String launchToken, String scope) {
        return authService.stageAuthorizeRequest(CLIENT_ID, REDIRECT_URI, "code", scope, "FAKE-state", BASE_FHIR_URL,
                launchToken, s256Challenge(FAKE_VERIFIER), "S256", BASE_FHIR_URL, "corr-stage");
    }

    private SmartAuthorizationService.TokenRequest codeRequest(String code, String jti) throws Exception {
        return new SmartAuthorizationService.TokenRequest("authorization_code", code, REDIRECT_URI, FAKE_VERIFIER, null, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion(jti), null,
                BASE_FHIR_URL);
    }

    private SmartAuthorizationService.TokenRequest refreshRequest(String refreshToken, String jti) throws Exception {
        return new SmartAuthorizationService.TokenRequest("refresh_token", null, null, null, refreshToken, CLIENT_ID,
                SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signClientAssertion(jti), null,
                BASE_FHIR_URL);
    }

    private String signClientAssertion(String jti) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(CLIENT_ID)
                .subject(CLIENT_ID)
                .audience(TOKEN_URL)
                .jwtID(jti)
                .issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plusSeconds(120)))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(clientEcKey.getKeyID()).build(),
                claims);
        jwt.sign(new ECDSASigner(clientEcKey));
        return jwt.serialize();
    }

    private static String s256Challenge(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static LoggedInInfo fakeClinician(int securityNo, String providerNo) {
        Security sec = new Security();
        sec.setSecurityNo(securityNo);
        sec.setProviderNo(providerNo);
        Provider prov = new Provider();
        prov.setProviderNo(providerNo);
        prov.setFirstName("FAKE-Alex");
        prov.setLastName("FAKE-Clinician");
        LoggedInInfo info = new LoggedInInfo();
        info.setSession(new org.springframework.mock.web.MockHttpSession());
        info.setLoggedInSecurity(sec);
        info.setLoggedInProvider(prov);
        return info;
    }
}
