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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultForm;
import io.github.carlos_emr.carlos.integration.ereferral.analytics.CwmAnalyticsContributorService;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCredentialVaultEntry;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownloadController;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownloadForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacketController;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacketForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestController;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueForm;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestEndpointDispatcher;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsController;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsForm;
import io.github.carlos_emr.carlos.integration.smart.web.ViewSmartClientsController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint;
import jakarta.persistence.LockModeType;
import jakarta.servlet.FilterChain;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Narrative;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Task;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Dedicated regression tests for all verified security findings remediated on PR #7562
 * ({@code CRIT-1}, {@code HIGH-1}..{@code HIGH-10}, {@code MED-1}..{@code MED-14},
 * {@code LOW-1}..{@code LOW-6}). Uses strictly synthetic {@code FAKE-*} test data.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@DisplayName("PR #7562 Multi-Agent Security Review Remediation Regression Suite")
class Pr7562SecurityRemediationUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String BASE_FHIR_URL = "https://clinic.example.org/carlos/fhir/r4";
    private static final String CLIENT_ID = "FAKE-pr7562-client";

    @Test
    void shouldResolveNumericHostAndBlockSpecialUseAddresses_onEndpointAndOriginValidation() throws Exception {
        // CRIT-1: null allowlistProperty must never NPE during remote HTTPS endpoint validation.
        ValidatedHttpEndpoint resolved = ValidatedHttpEndpoint.resolve("https://93.184.216.34/jwks.json", null);
        assertThat(resolved.uri().getHost()).isEqualTo("93.184.216.34");
        assertThat(resolved.isHttps()).isTrue();
        assertThat(resolved.isLoopbackOnly()).isFalse();

        // MED-10: Special-use IPv4/IPv6 transition/discard/reserved ranges rejected fail-closed.
        List<String> forbiddenUrls = List.of(
                "https://[::127.0.0.1]/jwks.json",
                "https://[::ffff:0:127.0.0.1]/jwks.json",
                "https://[64:ff9b:1::1]/jwks.json",
                "https://[2002:7f00:0001::1]/jwks.json",
                "https://[2001:0000::1]/jwks.json",
                "https://[100::1]/jwks.json",
                "https://240.0.0.1/jwks.json",
                "https://192.0.0.1/jwks.json",
                "https://198.18.0.1/jwks.json",
                "https://100.64.0.1/jwks.json");
        for (String url : forbiddenUrls) {
            assertThatThrownBy(() -> ValidatedHttpEndpoint.resolve(url, null))
                    .as("ValidatedHttpEndpoint must reject %s", url)
                    .isInstanceOf(ValidatedHttpEndpoint.ValidationException.class);
        }

        // MED-10: SmartOriginValidator.isForbiddenAddress also rejects RFC 5737 TEST-NETs and special-use IPv6.
        for (String literal : List.of(
                "::127.0.0.1",
                "::ffff:0:127.0.0.1",
                "64:ff9b:1::1",
                "2002:7f00:1::1",
                "2001:0::1",
                "100::1",
                "192.0.2.1",
                "198.51.100.1",
                "203.0.113.1")) {
            assertThat(SmartOriginValidator.isForbiddenAddress(InetAddress.getByName(literal)))
                    .as("SmartOriginValidator must forbid %s", literal)
                    .isTrue();
        }
        assertThat(SmartOriginValidator.isForbiddenAddress(InetAddress.getByName("93.184.216.34"))).isFalse();
        assertThat(SmartOriginValidator.isForbiddenAddress(
                InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946"))).isFalse();
    }

    @Test
    void shouldRetryTransientLockFailureAndRevokeClientLaunchCache_onSmartGrantRevocation() {
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        SmartClientDao clientDao = mock(SmartClientDao.class);
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartJwtAssertionVerifier jwtVerifier = mock(SmartJwtAssertionVerifier.class);
        org.springframework.transaction.PlatformTransactionManager txMgr =
                mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenAnswer(inv -> new org.springframework.transaction.support.SimpleTransactionStatus());

        SmartGrantRevocationCollaborator collab = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "ON"), authDao, launchDao, FIXED_CLOCK);
        collab.setClientDao(clientDao);
        collab.setAuthorizationService(authSvc);
        collab.setJwtAssertionVerifier(jwtVerifier);
        collab.setTransactionManager(txMgr);

        // HIGH-2: Transient lock contention retries up to 3x and succeeds on retry.
        AtomicInteger attempts = new AtomicInteger();
        when(authDao.revokeByProviderNo(eq("999998"), anyString(), eq(NOW))).thenAnswer(inv -> {
            if (attempts.incrementAndGet() < 3) {
                throw new CannotAcquireLockException("simulated lock wait");
            }
            return 2;
        });
        assertThat(collab.revokeByProviderNo("999998", "TEST_RETRY")).isEqualTo(2);
        assertThat(attempts.get()).isEqualTo(3);

        // MED-1 + MED-2: Client revocation locks SmartClient row, invalidates launch contexts,
        // revokes grants, evicts pending consent, and evicts remote JWKS cache.
        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        when(clientDao.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(client));
        when(authDao.revokeByClientId(CLIENT_ID, "ADMIN_SMART_CLIENT_REVOKE", NOW)).thenReturn(1);
        assertThat(collab.revokeByClientId(CLIENT_ID, "ADMIN_SMART_CLIENT_REVOKE")).isEqualTo(1);
        verify(clientDao).findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE);
        verify(launchDao).invalidateByClientId(CLIENT_ID, NOW);
        verify(authDao).revokeByClientId(CLIENT_ID, "ADMIN_SMART_CLIENT_REVOKE", NOW);
        verify(authSvc, org.mockito.Mockito.atLeastOnce()).invalidatePendingConsentsByClientId(CLIENT_ID);
        verify(jwtVerifier).invalidateClientJwks(CLIENT_ID);
    }

    @Test
    void shouldRequireAtLeastOneUsableAssertionKey_whenReplacingInlineJwks() throws Exception {
        LoggedInInfo admin = fakeClinician(10, "999998");
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        SmartClientDao clientDao = mock(SmartClientDao.class);
        SmartGrantRevocationCollaborator revocation = mock(SmartGrantRevocationCollaborator.class);
        SmartAdminService service = new SmartAdminService(
                mock(SmartPlatformConfigDao.class), clientDao, mock(SmartSigningKeyDao.class),
                new SmartKeyEnvelopeService(generateAes256Key()), new SmartOriginValidator(), sec, null, FIXED_CLOCK);
        service.setRevocationCollaborator(revocation);

        ECKey signingKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-signing")
                .algorithm(JWSAlgorithm.ES384).keyUse(KeyUse.SIGNATURE).generate();
        JWK wrongAlgorithm = new RSAKeyGenerator(2048).keyID("FAKE-rs256")
                .algorithm(JWSAlgorithm.RS256).generate().toPublicJWK();
        JWK encryptionOnly = new ECKeyGenerator(Curve.P_384).keyID("FAKE-encryption")
                .keyUse(KeyUse.ENCRYPTION).generate().toPublicJWK();
        JWK noVerification = new ECKeyGenerator(Curve.P_384).keyID("FAKE-no-verify")
                .keyOperations(java.util.Set.of(com.nimbusds.jose.jwk.KeyOperation.ENCRYPT)).generate().toPublicJWK();
        String original = new JWKSet(signingKey.toPublicJWK()).toString();
        SmartClient existing = new SmartClient();
        existing.setId(5L);
        existing.setClientId(CLIENT_ID);
        existing.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        existing.setJwksJson(original);
        when(clientDao.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(existing));
        List<String> redirects = List.of("https://app.example.org/cb");

        for (JWK key : List.of(wrongAlgorithm, encryptionOnly, noVerification)) {
            assertThatThrownBy(() -> service.registerClient(
                    admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT,
                    null, null, new JWKSet(key).toString(), redirects, "patient/Patient.rs", true))
                    .isInstanceOfSatisfying(SmartProtocolException.class,
                            ex -> assertThat(ex.getHttpStatus()).isEqualTo(400));
        }
        assertThat(existing.getJwksJson()).isEqualTo(original);
        verify(clientDao, never()).merge(any());
        verifyNoInteractions(revocation);

        String mixed = new JWKSet(List.of(wrongAlgorithm, encryptionOnly, signingKey.toPublicJWK())).toString();
        SmartClient updated = service.registerClient(
                admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, null, mixed, redirects, "patient/Patient.rs", true);
        assertThat(updated.getJwksJson()).isEqualTo(mixed);
        SmartJtiReplayDao replay = mock(SmartJtiReplayDao.class);
        when(replay.recordIfFresh(anyString(), anyString(), any(), any())).thenReturn(true);
        String endpoint = BASE_FHIR_URL + "/smart/token";
        new SmartJwtAssertionVerifier(replay, FIXED_CLOCK).verify(
                updated, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(signingKey, CLIENT_ID, endpoint, "FAKE-mixed-jti"), endpoint);
    }

    @Test
    void shouldHardenClientRegistrationKeyRotationAndIdTokenIssuance_forSmartAdmin() throws Exception {
        SmartPlatformConfigDao configDao = mock(SmartPlatformConfigDao.class);
        SmartClientDao clientDao = mock(SmartClientDao.class);
        SmartSigningKeyDao keyDao = mock(SmartSigningKeyDao.class);
        SecretKey aesKey = generateAes256Key();
        SmartKeyEnvelopeService envelope = new SmartKeyEnvelopeService(aesKey);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        SmartAuditService audit = mock(SmartAuditService.class);
        SmartGrantRevocationCollaborator revocation = mock(SmartGrantRevocationCollaborator.class);
        SmartJwtAssertionVerifier jwtVerifier = mock(SmartJwtAssertionVerifier.class);

        LoggedInInfo admin = fakeClinician(10, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "r", null)).thenReturn(true);

        SmartAdminService adminService = new SmartAdminService(
                configDao, clientDao, keyDao, envelope, new SmartOriginValidator(), sec, audit, FIXED_CLOCK);
        adminService.setRevocationCollaborator(revocation);
        adminService.setJwtAssertionVerifier(jwtVerifier);

        ECKey ecKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-ec-kid").generate();
        String publicJwks = new JWKSet(ecKey.toPublicJWK()).toString();
        String privateJwks = new JWKSet(ecKey).toString(false);
        List<String> redirects = List.of("https://app.example.org/cb");

        // MED-10: jwks_uri with query string rejected.
        assertThatThrownBy(() -> adminService.registerClient(
                admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, "https://app.example.org/jwks.json?token=secret", null,
                redirects, "patient/Patient.rs", true))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // LOW-1: supplying BOTH jwksUri and jwksJson rejected.
        assertThatThrownBy(() -> adminService.registerClient(
                admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, "https://app.example.org/jwks.json", publicJwks,
                redirects, "patient/Patient.rs", true))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // LOW-1: inline private JWK rejected.
        assertThatThrownBy(() -> adminService.registerClient(
                admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, null, privateJwks,
                redirects, "patient/Patient.rs", true))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // LOW-1 + MED-2: switching existing private_key_jwt client to client_secret_basic clears stale JWKS and evicts cache.
        SmartClient existing = new SmartClient();
        existing.setId(5L);
        existing.setClientId(CLIENT_ID);
        existing.setDisplayName("FAKE App");
        existing.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        existing.setJwksUri("https://app.example.org/jwks.json");
        existing.setJwksJson(publicJwks);
        when(clientDao.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(existing));

        SmartClient updated = adminService.registerClient(
                admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                "FAKE-strong-secret-0123456789abcdef", null, null,
                redirects, "patient/Patient.rs", true);
        assertThat(updated.getJwksUri()).isNull();
        assertThat(updated.getJwksJson()).isNull();
        verify(jwtVerifier).invalidateClientJwks(CLIENT_ID);

        // HIGH-9: rotateSigningKey serializes on configDao.findSingletonForUpdate().
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setId(1);
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        when(keyDao.findPrimaryActiveKey()).thenReturn(Optional.empty());
        SmartSigningKey rotated = adminService.rotateSigningKey(admin, "ES384");
        assertThat(rotated.getAlgorithm()).isEqualTo("ES384");
        verify(configDao).findSingletonForUpdate();

        // MED-13: Disabling SMART platform revokes all active grants immediately.
        adminService.savePlatformConfig(admin, false, BASE_FHIR_URL);
        verify(revocation).revokeAll("SMART_PLATFORM_DISABLED");

        // HIGH-9: SmartIdTokenIssuer refuses to sign with a retired key even if DAO returned one.
        SmartSigningKey retiredKey = envelope.generateSigningKey("ES384", "999998", NOW);
        retiredKey.setRetiredAt(NOW.minusSeconds(10));
        when(keyDao.findPrimaryActiveKey()).thenReturn(Optional.of(retiredKey));
        SmartIdTokenIssuer issuer = new SmartIdTokenIssuer(keyDao, envelope);
        assertThatThrownBy(() -> issuer.issueIdToken(BASE_FHIR_URL, CLIENT_ID, "999998", false, null, NOW,
                NOW.plusSeconds(300)))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        // LOW-4: ViewSmartClientsController maps SmartProtocolException cleanly instead of throwing 500.
        SmartAdminService failingAdmin = mock(SmartAdminService.class);
        when(failingAdmin.listClients(admin)).thenThrow(new SmartProtocolException(503, "server_error", "unavailable"));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/admin/smart/viewClients");
        req.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        ViewSmartClientsController action = new ViewSmartClientsController(sec, providerOf(failingAdmin));
        assertThat(action.execute(req, resp)).isEqualTo("none");
        assertThat(resp.getStatus()).isEqualTo(503);
    }

    @Test
    void shouldIsolateEnvelopeAadProtectJwksCacheAndRejectHeaderInjection_inCryptoAndTransport() throws Exception {
        // MED-8: V3 AAD domain separation rejects cross-domain and cross-key ciphertext swaps.
        SmartKeyEnvelopeService envelope = new SmartKeyEnvelopeService(generateAes256Key());
        String kid1Aad = SmartKeyEnvelopeService.signingKeyAad("FAKE-kid-1");
        String kid2Aad = SmartKeyEnvelopeService.signingKeyAad("FAKE-kid-2");
        String vaultAad = SmartKeyEnvelopeService.ereferralVaultAad("FAKE-kid-1");
        String cipher = envelope.encrypt("FAKE-secret-payload", kid1Aad);
        assertThat(cipher).startsWith("SMART_ENV_V3:");
        assertThat(envelope.decrypt(cipher, kid1Aad)).isEqualTo("FAKE-secret-payload");
        assertThatThrownBy(() -> envelope.decrypt(cipher, kid2Aad))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> envelope.decrypt(cipher, vaultAad))
                .isInstanceOf(IllegalStateException.class);

        // MED-9: SmartJwtAssertionVerifier preserves valid unexpired cached JWKSet on transient unknown-kid refresh failure.
        ECKey validKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-good-kid").generate();
        ECKey unknownKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-unknown-kid").generate();
        String goodJwksJson = new JWKSet(validKey.toPublicJWK()).toString();
        AtomicBoolean failRemote = new AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicInteger fetchCount = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicReference<Instant> nowRef = new java.util.concurrent.atomic.AtomicReference<>(NOW);
        Clock mutableClock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return nowRef.get();
            }
        };
        SmartJtiReplayDao jtiDao = mock(SmartJtiReplayDao.class);
        when(jtiDao.recordIfFresh(anyString(), anyString(), any(), any())).thenReturn(true);

        SmartJwtAssertionVerifier verifier = new SmartJwtAssertionVerifier(
                jtiDao,
                uri -> {
                    fetchCount.incrementAndGet();
                    if (failRemote.get()) {
                        throw new IllegalStateException("simulated remote JWKS outage");
                    }
                    return goodJwksJson;
                },
                mutableClock);

        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksUri("https://app.example.org/jwks.json");
        String tokenEndpoint = BASE_FHIR_URL + "/smart/token";
        String jwtType = SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER;

        // Warm cache with valid assertion.
        verifier.verify(client, jwtType, signAssertion(validKey, CLIENT_ID, tokenEndpoint, "FAKE-jti-1"), tokenEndpoint);
        assertThat(fetchCount.get()).isEqualTo(1);

        // Expire the cached copy before simulating a failed refresh.
        nowRef.set(NOW.plusSeconds(601));
        failRemote.set(true);
        assertThatThrownBy(() -> verifier.verify(
                client, jwtType, signAssertion(unknownKey, CLIENT_ID, tokenEndpoint, "FAKE-jti-2", nowRef.get()), tokenEndpoint))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(fetchCount.get()).isEqualTo(2);

        // Subsequent valid assertion with goodKey MUST still succeed from preserved cache without another fetch!
        verifier.verify(client, jwtType, signAssertion(validKey, CLIENT_ID, tokenEndpoint, "FAKE-jti-3", nowRef.get()), tokenEndpoint);
        assertThat(fetchCount.get()).isEqualTo(2);

        // MED-8: EReferralOutboundTransport rejects bearer secrets containing CRLF, whitespace, or brace characters.
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralCredentialVaultDao vaultDao = mock(EReferralCredentialVaultDao.class);
        EReferralCredentialVaultEntry badCred = new EReferralCredentialVaultEntry();
        badCred.setCredentialKey("direct_partner_bearer");
        badCred.setActive(true);
        badCred.setEncryptedValue(envelope.encrypt("FAKE-tok\r\nX-Evil: 1",
                SmartKeyEnvelopeService.ereferralVaultAad("direct_partner_bearer")));
        when(vaultDao.findByCredentialKey("direct_partner_bearer")).thenReturn(Optional.of(badCred));

        EReferralMessageLogDao logDao = mock(EReferralMessageLogDao.class);
        EReferralOutboundTransport transport = new EReferralOutboundTransport(
                new SmartFeatureAvailability(() -> "ON"),
                cfgDao, vaultDao, envelope, logDao, null, FIXED_CLOCK);
        transport.setPartnerHttpExecutor((endpoint, bodyBytes, bearer, connSec, readSec) -> {
            throw new AssertionError("HTTP executor must not be called for malformed bearer secret");
        });

        ServiceRequest sr = new ServiceRequest();
        sr.setId("FAKE-sr-hdr");
        sr.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        Bundle msgBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "FAKE-mh-hdr",
                BASE_FHIR_URL, "https://93.184.216.34/fhir/r4/$process-message", sr, null, null);

        EReferralOutboundTransport.DeliveryResult badResult = transport.redeliverViaDirectPartnerWithoutLogging(
                "https://93.184.216.34/fhir/r4/$process-message",
                "direct_partner_bearer",
                msgBundle,
                "corr-bad-hdr");
        assertThat(badResult.delivered()).isFalse();
        assertThat(badResult.errorCategory()).isEqualTo("PARTNER_CREDENTIAL_UNAVAILABLE");
    }

    @Test
    void shouldEnforceHttpsQueryAndDisabledOptionsRules_onSmartProtocolFilterAndAdminAudit() throws Exception {
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.empty());
        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(
                authSvc, mock(SmartAdminService.class), List.of(),
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "ON")), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        filter.setMaintenanceFilter(maintOff);

        // LOW-5: OPTIONS preflight when SMART is disabled returns 404 (not 204).
        MockHttpServletRequest optReq = new MockHttpServletRequest("OPTIONS", "/carlos/fhir/r4/Patient");
        optReq.setSecure(true);
        optReq.setContextPath("/carlos");
        optReq.setServletPath("/fhir/r4/Patient");
        optReq.addHeader("Origin", "https://app.example.org");
        MockHttpServletResponse optResp = new MockHttpServletResponse();
        filter.doFilter(optReq, optResp, mock(FilterChain.class));
        assertThat(optResp.getStatus()).isEqualTo(404);

        // MED-11: POST /smart/token with non-empty query string rejected with 400.
        SmartPlatformConfig enabledCfg = new SmartPlatformConfig();
        enabledCfg.setSmartEnabled(true);
        enabledCfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(enabledCfg));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn(BASE_FHIR_URL);

        MockHttpServletRequest qsTokenReq = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/token");
        qsTokenReq.setSecure(true);
        qsTokenReq.setContextPath("/carlos");
        qsTokenReq.setServletPath("/fhir/r4/smart/token");
        qsTokenReq.setQueryString("grant_type=authorization_code&client_secret=leaked");
        MockHttpServletResponse qsTokenResp = new MockHttpServletResponse();
        filter.doFilter(qsTokenReq, qsTokenResp, mock(FilterChain.class));
        assertThat(qsTokenResp.getStatus()).isEqualTo(400);

        // MED-7: RevokeSmartGrantsController records PHIPA audit event on administrative revocation.
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(10, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        SmartGrantRevocationCollaborator revCollab = mock(SmartGrantRevocationCollaborator.class);
        SmartAuditService audit = mock(SmartAuditService.class);

        MockHttpServletRequest revokeReq = new MockHttpServletRequest("POST", "/carlos/admin/smart/revokeGrants");
        revokeReq.setContextPath("/carlos");
        revokeReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse revokeResp = new MockHttpServletResponse();
        SmartAdminService service = new SmartAdminService(mock(SmartPlatformConfigDao.class),
                mock(SmartClientDao.class), mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                null, sec, audit, FIXED_CLOCK);
        service.setRevocationCollaborator(revCollab);
        RevokeSmartGrantsController action = new RevokeSmartGrantsController(sec, providerOf(service));
        RevokeSmartGrantsForm form = new RevokeSmartGrantsForm();
        form.setScope("client");
        form.setTargetClientId(CLIENT_ID);
        action.execute(revokeReq, revokeResp, form);
        assertThat(revokeResp.getStatus()).isEqualTo(303);
        verify(audit).recordSuccess("999998", null, "ADMIN_SMART_CLIENT_REVOKE", "ADMIN", CLIENT_ID, null, null);
    }

    @Test
    void shouldPreventReDoSAndEnforceSizeBounds_onSdcQuestionnaireExtraction() {
        SdcQuestionnaireService sdc = new SdcQuestionnaireService();

        // HIGH-7: 60k consecutive '<' characters must NOT trigger catastrophic regex backtracking (< 500ms).
        QuestionnaireResponse linearQr = new QuestionnaireResponse();
        linearQr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        linearQr.addItem().setLinkId("q1").addAnswer().setValue(new StringType("<".repeat(60_000)));
        long startNanos = System.nanoTime();
        List<SdcQuestionnaireService.ExtractedAnswer> extracted = sdc.extractAnswers(linearQr);
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        assertThat(extracted).hasSize(1);
        assertThat(elapsedMs).isLessThan(500L);

        // HIGH-7: Oversized single answer (> 65,536 chars) rejected fail-closed.
        QuestionnaireResponse hugeAnswerQr = new QuestionnaireResponse();
        hugeAnswerQr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        hugeAnswerQr.addItem().setLinkId("q-big").addAnswer().setValue(new StringType("A".repeat(70_000)));
        assertThatThrownBy(() -> sdc.extractAnswers(hugeAnswerQr))
                .isInstanceOf(EReferralMessageValidationException.class);

        QuestionnaireResponse groups = new QuestionnaireResponse();
        for (int i = 0; i < 498; i++) {
            groups.addItem().setLinkId("group-" + i);
        }
        var group = groups.addItem().setLinkId("parent");
        group.addItem().setLinkId("nested");
        assertThat(sdc.extractAnswers(groups)).isEmpty();
        group.addAnswer().addItem().setLinkId("nested-in-answer");
        assertThatThrownBy(() -> sdc.extractAnswers(groups)).isInstanceOf(EReferralMessageValidationException.class);

        // HIGH-7: Excessive total item count (> 500 items) rejected fail-closed.
        QuestionnaireResponse manyItemsQr = new QuestionnaireResponse();
        manyItemsQr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        for (int i = 0; i < 505; i++) {
            manyItemsQr.addItem().setLinkId("q-" + i).addAnswer().setValue(new StringType("ok"));
        }
        assertThatThrownBy(() -> sdc.extractAnswers(manyItemsQr))
                .isInstanceOf(EReferralMessageValidationException.class);
    }

    @Test
    void shouldValidateTheSameDepthLimit_forNarrativeAndExtractedAnswers() {
        var sdc = new SdcQuestionnaireService();
        var response = new QuestionnaireResponse();
        var item = response.addItem().setLinkId("root");
        for (int i = 1; i <= 16; i++) {
            item = item.addItem().setLinkId("level-" + i);
        }
        var answer = item.addAnswer().setValue(new StringType("visible"));
        assertThat(sdc.extractAnswers(response)).hasSize(1);
        assertThat(sdc.renderSafeNarrative(response, null, java.util.Locale.CANADA)).contains("visible");
        answer.addItem().setLinkId("nested").addAnswer().setValue(new StringType("nested"));
        assertThatThrownBy(() -> sdc.extractAnswers(response))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error ->
                        assertThat(error.getErrorCategory()).isEqualTo("SDC_DEPTH_LIMIT_EXCEEDED"));
        assertThatThrownBy(() -> sdc.renderSafeNarrative(response, null, java.util.Locale.CANADA))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error ->
                        assertThat(error.getErrorCategory()).isEqualTo("SDC_DEPTH_LIMIT_EXCEEDED"));
    }

    @Test
    void shouldRejectInvalidHcnOraclesAndStateRegressions_onEReferralProcessMessage() {
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralMessageLogDao logDao = mock(EReferralMessageLogDao.class);
        EReferralCommunicationDao commDao = mock(EReferralCommunicationDao.class);
        EReferralQuestionnaireResponseDao qrDao = mock(EReferralQuestionnaireResponseDao.class);
        EReferralRevocationService revSvc = mock(EReferralRevocationService.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicMergedDao mergedDao = mock(DemographicMergedDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        SmartAuditService audit = mock(SmartAuditService.class);

        EReferralDirectMessagingService svc = new EReferralDirectMessagingService(
                new SmartFeatureAvailability(() -> "ON"),
                cfgDao, reqDao, logDao, commDao, qrDao, revSvc,
                new SdcQuestionnaireService(), mock(CwmAnalyticsContributorService.class),
                mock(ConsultationRequestDao.class), mock(ConsultationRequestExtDao.class),
                sec, audit, FIXED_CLOCK);
        svc.setDemographicDao(demoDao);
        svc.setDemographicMergedDao(mergedDao);

        SmartAuthorizationService.SmartPrincipal userPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-1", CLIENT_ID, "999998", 42, null, null, null,
                "user/ServiceRequest.cud user/Task.cu user/Communication.c", null,
                SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // HIGH-4: Pre-auth oracle blocked — user/* WITHOUT _demographic r gets 403 BEFORE demographicDao is touched!
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL_CLINICAL), eq("w"), isNull())).thenReturn(true);
        String addWithHcnJson = buildServiceRequestJson(EReferralEventCode.ADD_SERVICE_REQUEST,
                "FAKE-sr-oracle", ServiceRequest.ServiceRequestStatus.ACTIVE, "1001", "9991112222");
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001"))).thenReturn(false);
        assertThatThrownBy(() -> svc.processInboundMessage(addWithHcnJson, userPrincipal, "corr-oracle"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));
        verifyNoInteractions(demoDao);

        // Grant clinician permissions for subsequent validation & state-transition checks.
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL_CLINICAL), eq("w"), eq("1001"))).thenReturn(true);

        Demographic patient1001 = buildDemo(1001, "FAKE-Pat", "9991112222", "ON", "AC");
        when(demoDao.getDemographicById(1001)).thenReturn(patient1001);
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of());

        // HIGH-4: Non-10-digit HCN ("---") rejected with 422.
        String badHcnJson = buildServiceRequestJson(EReferralEventCode.ADD_SERVICE_REQUEST,
                "FAKE-sr-badhcn", ServiceRequest.ServiceRequestStatus.ACTIVE, null, "---");
        assertThatThrownBy(() -> svc.processInboundMessage(badHcnJson, CLIENT_ID, "999998", 1001, "corr-badhcn"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(422));

        // HIGH-4: defaultDemographicNo fallback verified against stored patient HCN (mismatch -> 422).
        String wrongHcnJson = buildServiceRequestJson(EReferralEventCode.ADD_SERVICE_REQUEST,
                "FAKE-sr-hcnmis", ServiceRequest.ServiceRequestStatus.ACTIVE, null, "8887776666");
        when(demoDao.findOntarioHealthCardCandidates("8887776666")).thenReturn(List.of());
        assertThatThrownBy(() -> svc.processInboundMessage(wrongHcnJson, CLIENT_ID, "999998", 1001, "corr-hcnmis"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(422));

        // HIGH-8: add-service-request with status=revoked rejected with 422.
        String revokedAddJson = buildServiceRequestJson(EReferralEventCode.ADD_SERVICE_REQUEST,
                "FAKE-sr-revadd", ServiceRequest.ServiceRequestStatus.REVOKED, "1001", "9991112222");
        assertThatThrownBy(() -> svc.processInboundMessage(revokedAddJson, userPrincipal, "corr-revadd"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(422));

        // HIGH-8: update on terminal 'completed' referral cannot reopen to 'active' (409).
        EReferralRequest completedReq = new EReferralRequest();
        completedReq.setId(77L);
        completedReq.setFhirServiceRequestId("FAKE-sr-done");
        completedReq.setDemographicNo(1001);
        completedReq.setStatus("completed");
        completedReq.setRevoked(false);
        when(reqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-done")).thenReturn(Optional.of(completedReq));
        String reopenJson = buildServiceRequestJson(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST,
                "FAKE-sr-done", ServiceRequest.ServiceRequestStatus.ACTIVE, "1001", "9991112222");
        assertThatThrownBy(() -> svc.processInboundMessage(reopenJson, userPrincipal, "corr-reopen"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(409));

        // HIGH-4: update carrying mismatched Patient HCN rejected with 422.
        EReferralRequest activeReq = new EReferralRequest();
        activeReq.setId(78L);
        activeReq.setFhirServiceRequestId("FAKE-sr-active");
        activeReq.setDemographicNo(1001);
        activeReq.setStatus("active");
        activeReq.setRevoked(false);
        when(reqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-active")).thenReturn(Optional.of(activeReq));
        String mismatchUpdateJson = buildServiceRequestJson(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST,
                "FAKE-sr-active", ServiceRequest.ServiceRequestStatus.ACTIVE, "1001", "7776665555");
        assertThatThrownBy(() -> svc.processInboundMessage(mismatchUpdateJson, userPrincipal, "corr-upd-hcn"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(422));

        // HIGH-8: Task.status = cancelled updates taskStatus without marking ServiceRequest revoked!
        Bundle cancelTaskBundle = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "FAKE-mh-task-cancel", null,
                "https://hub.example.org/fhir/r4", BASE_FHIR_URL, "FAKE-sr-active",
                Task.TaskStatus.CANCELLED, "EREFERRAL", null, false);
        svc.processInboundMessage(EReferralMessageBundleBuilder.encode(cancelTaskBundle),
                userPrincipal, "corr-task-cancel");
        assertThat(activeReq.isRevoked()).isFalse();
        assertThat(activeReq.getTaskStatus()).isEqualTo("cancelled");

        // HIGH-8: Repeat revoke-service-request on a tombstone rechecks child erasure.
        EReferralRequest alreadyRevoked = new EReferralRequest();
        alreadyRevoked.setId(79L);
        alreadyRevoked.setFhirServiceRequestId("FAKE-sr-tomb");
        alreadyRevoked.setDemographicNo(1001);
        alreadyRevoked.setStatus("revoked");
        alreadyRevoked.setRevoked(true);
        when(reqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-tomb")).thenReturn(Optional.of(alreadyRevoked));
        String repeatRevokeJson = buildServiceRequestJson(EReferralEventCode.REVOKE_SERVICE_REQUEST,
                "FAKE-sr-tomb", ServiceRequest.ServiceRequestStatus.REVOKED, "1001", "9991112222");
        svc.processInboundMessage(repeatRevokeJson, userPrincipal, "corr-reprev");
        verify(revSvc).revokeAndErasePhi("FAKE-sr-tomb", "999998", CLIENT_ID, "corr-reprev");

        // HIGH-8: Inbound Communication.c cannot overwrite an existing clinician OUTBOUND communication (409).
        EReferralCommunication existingOutbound = new EReferralCommunication();
        existingOutbound.setId(500L);
        existingOutbound.setFhirCommunicationId("FAKE-comm-out-1");
        existingOutbound.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        when(commDao.findByFhirCommunicationId("FAKE-comm-out-1")).thenReturn(Optional.of(existingOutbound));
        Communication inboundComm = new Communication();
        inboundComm.setId("FAKE-comm-out-1");
        inboundComm.setStatus(Communication.CommunicationStatus.COMPLETED);
        inboundComm.addBasedOn(new Reference("ServiceRequest/FAKE-sr-active"));
        inboundComm.addPayload().setContent(new StringType("FAKE partner note"));
        Bundle commBundle = EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER, "FAKE-mh-comm-ow",
                "https://hub.example.org/fhir/r4", BASE_FHIR_URL, "FAKE-sr-active", inboundComm, null);
        assertThatThrownBy(() -> svc.processInboundMessage(
                EReferralMessageBundleBuilder.encode(commBundle), userPrincipal, "corr-comm-ow"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(409));
    }

    @Test
    void shouldEnforcePerPatientCaisiAndRevocationOrder_onClinicianEReferralActions() throws Exception {
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        CaseManagementManager cmMgr = mock(CaseManagementManager.class);
        LoggedInInfo staff = fakeClinician(42, "999998");

        when(sec.hasPrivilege(staff, SmartPrivileges.EREFERRAL_CLINICAL, "r", (String) null)).thenReturn(true);
        when(sec.hasPrivilege(staff, SmartPrivileges.EREFERRAL_CLINICAL, "w", (String) null)).thenReturn(true);

        // MED-12: ViewEReferralWorkqueueController rejects invalid/non-positive demographicNo with 400.
        for (String badDemo : List.of("0", "-5", "abc")) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/ereferral/workqueue");
            req.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            {
                ViewEReferralWorkqueueController action = new ViewEReferralWorkqueueController(sec, onAvail, providerOf(reqDao),
                        providerOf(org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao.class)),
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class), registered(CaseManagementManager.class));
                ViewEReferralWorkqueueForm form = new ViewEReferralWorkqueueForm();
                form.setDemographicNo(badDemo);
                action.execute(req, resp, form);
            }
            assertThat(resp.getStatus()).as("bad demographicNo '%s' must return 400", badDemo).isEqualTo(400);
        }

        // HIGH-5 + MED-4: Clinic-wide workqueue uses read-only privilege checks and filters CAISI out-of-domain rows.
        EReferralRequest r1 = buildReferral("FAKE-sr-1", 1001, false);
        EReferralRequest r2 = buildReferral("FAKE-sr-2", 1002, false);
        when(reqDao.findForWorkqueue(any(), eq(false), any(), any(), anyInt())).thenReturn(List.of(r1, r2));
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnlyOrThrow(any(), any(), any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1002")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(staff, 1002)).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(staff, SmartPrivileges.EREFERRAL_CLINICAL, "r", "1001")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(staff, SmartPrivileges.EREFERRAL_CLINICAL, "r", "1002")).thenReturn(true);
        when(cmMgr.isClientInProgramDomain("999998", "1001")).thenReturn(true);
        when(cmMgr.isClientInProgramDomain("999998", "1002")).thenReturn(false);

        withCaisiEnforced(() -> {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/ereferral/workqueue");
            req.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            {
                ViewEReferralWorkqueueController action = new ViewEReferralWorkqueueController(sec, onAvail, providerOf(reqDao),
                        providerOf(org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao.class)),
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class), cmMgr);
                action.execute(req, resp, new ViewEReferralWorkqueueForm());
            }
            @SuppressWarnings("unchecked")
            List<EReferralRequest> visible = (List<EReferralRequest>) req.getAttribute("ereferralRequests");
            assertThat(visible).extracting(EReferralRequest::getFhirServiceRequestId).containsExactly("FAKE-sr-1");
        });

        // HIGH-6: PDF download & Print packet honor _con r (even without _ereferral r) and enforce CAISI.
        SecurityInfoManager conOnlySec = mock(SecurityInfoManager.class);
        when(conOnlySec.hasPrivilege(staff, SmartPrivileges.CON, "r", (String) null)).thenReturn(true);
        when(conOnlySec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1002")).thenReturn(true);
        when(conOnlySec.isAllowedAccessToPatientRecord(staff, 1002)).thenReturn(true);
        when(conOnlySec.hasPrivilege(staff, SmartPrivileges.CON, "r", "1002")).thenReturn(true);
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-2")).thenReturn(Optional.of(r2));

        withCaisiEnforced(() -> {
            MockHttpServletRequest pdfReq = new MockHttpServletRequest("GET", "/carlos/ereferral/pdf");
            pdfReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse pdfResp = new MockHttpServletResponse();
            assertThatThrownBy(() -> {
                EReferralPdfDownloadController pdfAction = newController(EReferralPdfDownloadController.class,
                        onAvail, reqDao, mock(EReferralQuestionnaireResponseDao.class),
                        new SdcQuestionnaireService(), mock(EReferralPdfComposer.class), conOnlySec, cmMgr);
                EReferralPdfDownloadForm pdfActionForm = new EReferralPdfDownloadForm();
                pdfActionForm.setServiceRequestId("FAKE-sr-2");
                pdfAction.execute(pdfReq, pdfResp, pdfActionForm);
            }).isInstanceOf(SecurityException.class);

            MockHttpServletRequest printReq = new MockHttpServletRequest("GET", "/carlos/ereferral/print");
            printReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse printResp = new MockHttpServletResponse();
            assertThatThrownBy(() -> {
                PrintEReferralPacketController printAction = newController(PrintEReferralPacketController.class,
                        conOnlySec, onAvail, reqDao, mock(EReferralQuestionnaireResponseDao.class),
                        new SdcQuestionnaireService(), mock(EReferralPdfComposer.class), cmMgr);
                PrintEReferralPacketForm printActionForm = new PrintEReferralPacketForm();
                printActionForm.setServiceRequestId("FAKE-sr-2");
                printAction.execute(printReq, printResp, printActionForm);
            }).isInstanceOf(SecurityException.class);
        });

        // HIGH-5 + HIGH-6 + HIGH-8: Mutator actions check per-patient auth BEFORE isRevoked() (SecurityException when unauthorized),
        // and RevokeEReferralRequestController returns 409 on already-revoked tombstone when authorized!
        EReferralRequest revokedRef = buildReferral("FAKE-sr-rev", 1002, true);
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-rev")).thenReturn(Optional.of(revokedRef));
        when(sec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1002")).thenReturn(false);

        List<Runnable> mutatorChecks = List.of(
                () -> {
                    MockHttpServletRequest req = postReq(staff, "/carlos/ereferral/revoke");
                    MockHttpServletResponse resp = new MockHttpServletResponse();
                    assertThatThrownBy(() -> {
                        RevokeEReferralRequestController a = new RevokeEReferralRequestController(
                                sec, onAvail, providerOf(reqDao), providerOf(mock(EReferralRevocationService.class)), registered(CaseManagementManager.class));
                        RevokeEReferralRequestForm aForm = new RevokeEReferralRequestForm();
                        aForm.setServiceRequestId("FAKE-sr-rev");
                        a.execute(req, resp, aForm);
                    }).isInstanceOf(SecurityException.class);
                },
                () -> {
                    MockHttpServletRequest req = postReq(staff, "/carlos/ereferral/sendMessage");
                    MockHttpServletResponse resp = new MockHttpServletResponse();
                    assertThatThrownBy(() -> {
                        SendEReferralMessageController a = newController(SendEReferralMessageController.class,
                                sec, onAvail, mock(EReferralConfigDao.class), reqDao,
                                mock(EReferralCommunicationDao.class), mock(EReferralMessageLogDao.class), FIXED_CLOCK);
                        SendEReferralMessageForm aForm2 = new SendEReferralMessageForm();
                        aForm2.setServiceRequestId("FAKE-sr-rev");
                        aForm2.setMessageText("FAKE follow-up");
                        a.execute(req, resp, aForm2);
                    }).isInstanceOf(SecurityException.class);
                },
                () -> {
                    MockHttpServletRequest req = postReq(staff, "/carlos/ereferral/reconcile");
                    MockHttpServletResponse resp = new MockHttpServletResponse();
                    assertThatThrownBy(() -> {
                        ReconcileEReferralCorrectionController a = new ReconcileEReferralCorrectionController(sec, onAvail,
                                providerOf(reqDao),
                                providerOf(org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class)),
                                providerOf(mock(SmartAuditService.class)), providerOf(mock(EReferralWorkflowService.class)), registered(CaseManagementManager.class));
                        ReconcileEReferralCorrectionForm aForm22 = new ReconcileEReferralCorrectionForm();
                        aForm22.setServiceRequestId("FAKE-sr-rev");
                        a.execute(req, resp, aForm22);
                    }).isInstanceOf(SecurityException.class);
                },
                () -> {
                    MockHttpServletRequest req = postReq(staff, "/carlos/ereferral/convert");
                    MockHttpServletResponse resp = new MockHttpServletResponse();
                    assertThatThrownBy(() -> {
                        ConvertEConsultToReferralController a = new ConvertEConsultToReferralController(
                                sec, onAvail, providerOf(reqDao), providerOf(mock(EReferralWorkflowService.class)), registered(CaseManagementManager.class));
                        ConvertEConsultToReferralForm aForm222 = new ConvertEConsultToReferralForm();
                        aForm222.setServiceRequestId("FAKE-sr-rev");
                        a.execute(req, resp, aForm222);
                    }).isInstanceOf(SecurityException.class);
                });
        for (Runnable mutatorCheck : mutatorChecks) {
            mutatorCheck.run();
        }

        // A second authorized tab sees the existing revocation without submitting it again.
        when(sec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1002")).thenReturn(true);
        when(sec.hasPrivilege(staff, SmartPrivileges.EREFERRAL_CLINICAL, "w", "1002")).thenReturn(true);
        EReferralRevocationService revSvc = mock(EReferralRevocationService.class);
        CaseManagementManager everyPatient = mock(CaseManagementManager.class);
        when(everyPatient.isClientInProgramDomain("999998", "1002")).thenReturn(true);
        MockHttpServletRequest revConflictReq = postReq(staff, "/carlos/ereferral/revoke");
        MockHttpServletResponse revConflictResp = new MockHttpServletResponse();
        {
            RevokeEReferralRequestController a = new RevokeEReferralRequestController(
                    sec, onAvail, providerOf(reqDao), providerOf(revSvc), everyPatient);
            RevokeEReferralRequestForm aForm2222 = new RevokeEReferralRequestForm();
            aForm2222.setServiceRequestId("FAKE-sr-rev");
            a.execute(revConflictReq, revConflictResp, aForm2222);
        }
        assertThat(revConflictResp.getStatus()).isEqualTo(303);
        assertThat(revConflictResp.getHeader("Location")).endsWith("/ereferral/viewDetail?serviceRequestId=FAKE-sr-rev");
        verifyNoInteractions(revSvc);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldHardenFhirR4RestOraclesAuditingRebindingAndFailClosedGuards_forRestEndpoints() throws Exception {
        EReferralConfigDao refCfgDao = mock(EReferralConfigDao.class);
        EReferralConfig refCfg = new EReferralConfig();
        refCfg.setEnabled(true);
        when(refCfgDao.findSingleton()).thenReturn(Optional.of(refCfg));
        FhirR4ResourcePolicy onPolicy = new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "ON"), refCfgDao);
        DemographicDao demoDao = mock(DemographicDao.class);
        ProviderDao provDao = mock(ProviderDao.class);
        DocumentDao docDao = mock(DocumentDao.class);
        CtlDocumentDao ctlDocDao = mock(CtlDocumentDao.class);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        ObjectProvider<EReferralRequestDao> reqDaoProvider = mock(ObjectProvider.class);
        when(reqDaoProvider.getIfAvailable()).thenReturn(reqDao);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        SmartAuditService audit = mock(SmartAuditService.class);

        FhirR4RestService rest = new FhirR4RestService(
                onPolicy, demoDao, provDao, docDao, ctlDocDao, mock(ClinicDAO.class), sec, audit);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        when(demoDao.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Pat", "9991112222", "ON", "AC"));
        rest.setRequestDaoProvider(reqDaoProvider);

        SmartAuthorizationService.SmartPrincipal userPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-rest", CLIENT_ID, "999998", 42, null, null, null,
                "user/Patient.rs user/DocumentReference.rs user/ServiceRequest.rs user/Practitioner.rs",
                null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // MED-4: Malformed ?patient=abc or ?patient=0 returns 400.
        for (String badPatient : List.of("abc", "0", "-7")) {
            assertThatThrownBy(() -> rest.searchResources(
                    userPrincipal, "DocumentReference", Map.of("patient", badPatient), BASE_FHIR_URL, "corr-bad-pat"))
                    .isInstanceOf(SmartProtocolException.class)
                    .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));
        }

        // MED-4 + MED-7: Denied per-patient search returns empty 200 bundle with DENIED audit and NO trailing SUCCESS.
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.EDOC), eq("r"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001"))).thenReturn(false);
        Bundle deniedBundle = rest.searchResources(
                userPrincipal, "DocumentReference", Map.of("patient", "Patient/1001"), BASE_FHIR_URL, "corr-deny-srch");
        assertThat(deniedBundle.getEntry()).isEmpty();
        verify(audit).record(eq("999998"), eq(1001), eq("FHIR_SEARCH:DocumentReference"),
                any(), eq(CLIENT_ID), eq("DENIED"), eq("corr-deny-srch"), anyString());
        verify(audit, never()).record(any(), any(), eq("FHIR_SEARCH:DocumentReference"),
                any(), any(), eq("SUCCESS"), eq("corr-deny-srch"), any());

        // MED-7: 410 Gone on revoked ServiceRequest emits PHIPA audit row.
        EReferralRequest revokedSr = buildReferral("FAKE-sr-gone", 1001, true);
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-gone")).thenReturn(Optional.of(revokedSr));
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL_CLINICAL), eq("r"), eq("1001"))).thenReturn(true);
        assertThatThrownBy(() -> rest.readResource(userPrincipal, "ServiceRequest", "FAKE-sr-gone", "corr-gone"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(410));
        verify(audit).record(eq("999998"), eq(1001), eq("FHIR_READ:ServiceRequest"),
                any(), eq(CLIENT_ID), eq("GONE"), eq("corr-gone"), anyString());

        // MED-7: A conflicting form keeps its local id but is never attributed to another patient.
        QuestionnaireResponse rawQr = new QuestionnaireResponse();
        rawQr.setId("FAKE-spoofed-id");
        rawQr.setSubject(new Reference("Patient/9999"));
        Narrative n = new Narrative();
        n.setDivAsString("<div xmlns=\"http://www.w3.org/1999/xhtml\">untrusted html</div>");
        rawQr.setText(n);
        Patient containedPat = new Patient();
        containedPat.setId("c1");
        rawQr.addContained(containedPat);

        EReferralQuestionnaireResponse qrRow = new EReferralQuestionnaireResponse();
        qrRow.setFhirQrId("FAKE-authoritative-qr");
        qrRow.setResponseJson(EReferralMessageBundleBuilder.FHIR_R4.newJsonParser().encodeResourceToString(rawQr));
        EReferralRequest parent = buildReferral("FAKE-sr-parent", 1001, false);

        QuestionnaireResponse sanitized = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(qrRow, parent);
        assertThat(sanitized.getIdElement().getIdPart()).isEqualTo("FAKE-authoritative-qr");
        assertThat(sanitized.hasSubject()).isFalse();
        assertThat(sanitized.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(sanitized.hasText()).isFalse();
        assertThat(sanitized.getContained()).isEmpty();

        // LOW-6: FhirR4RestEndpointDispatcher rejects duplicate search parameters with 400.
        FhirR4RestEndpointDispatcher dispatcher = new FhirR4RestEndpointDispatcher(rest);
        MockHttpServletRequest dupReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient");
        dupReq.setAttribute(FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR, BASE_FHIR_URL);
        dupReq.addParameter("family", "FAKE-One");
        dupReq.addParameter("family", "FAKE-Two");
        MockHttpServletResponse dupResp = new MockHttpServletResponse();
        assertThatThrownBy(() -> dispatcher.handle(dupReq, dupResp, userPrincipal, "/Patient", "corr-dup"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // LOW-2: Null Provider.status fails closed even for self-provider (999998), and each null document DAO fails closed independently.
        Provider nullStatusSelf = new Provider();
        nullStatusSelf.setProviderNo("999998");
        nullStatusSelf.setStatus(null);
        when(provDao.getProvider("999998")).thenReturn(nullStatusSelf);
        SmartAuthorizationService.SmartPrincipal patScope = new SmartAuthorizationService.SmartPrincipal(
                "g-pat", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Practitioner.rs patient/DocumentReference.rs", null,
                SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        assertThatThrownBy(() -> rest.readResource(patScope, "Practitioner", "999998", "corr-null-prov"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        Document doc = new Document();
        doc.setDocumentNo(55);
        doc.setStatus('A');
        doc.setPublic1(0);
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 1001, 55));
        link.setStatus("A");
        when(docDao.getDocument("55")).thenReturn(doc);
        when(ctlDocDao.findByDocumentNoAndModule(55, "demographic")).thenReturn(List.of(link));
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.EDOC), eq("r"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.EDOC), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        // Missing PatientLabRoutingDao alone (QueueDocumentLinkDao wired) -> fails closed 404.
        FhirR4RestService missingPlrRest = new FhirR4RestService(
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                demoDao, provDao, docDao, ctlDocDao, mock(ClinicDAO.class), sec, audit);
        missingPlrRest.setQueueDocumentLinkDao(
                mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
        assertThatThrownBy(() -> missingPlrRest.readResource(patScope, "DocumentReference", "55", "corr-null-plr"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // Missing QueueDocumentLinkDao alone (PatientLabRoutingDao wired) -> fails closed 404.
        FhirR4RestService missingQueueRest = new FhirR4RestService(
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                demoDao, provDao, docDao, ctlDocDao, mock(ClinicDAO.class), sec, audit);
        missingQueueRest.setPatientLabRoutingDao(
                mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        assertThatThrownBy(() -> missingQueueRest.readResource(patScope, "DocumentReference", "55", "corr-null-queue"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
    }

    @Test
    void shouldRespectCasCancellationAndBlockRevokedRequeue_onEReferralRetryWorker() {
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setMaxRetryAttempts(1);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralMessageLogDao logDao = mock(EReferralMessageLogDao.class);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        SmartAuditService audit = mock(SmartAuditService.class);

        EReferralRetryWorkerService worker = new EReferralRetryWorkerService(
                new SmartFeatureAvailability(() -> "ON"), cfgDao, logDao, audit,
                Clock.fixed(NOW.plusNanos(123_456_789), ZoneOffset.UTC));
        worker.setRequestDao(reqDao);

        // MED-14: When completeInFlightAttempt CAS returns 0 (row cancelled concurrently), worker skips dead-lettering/audit.
        EReferralMessageLog inFlight = new EReferralMessageLog();
        inFlight.setId(901L);
        inFlight.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        inFlight.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        inFlight.setRetryCount(0);
        inFlight.setCorrelationId("corr-cas-cancel");
        when(logDao.findDueRetries(any(LocalDateTime.class), anyInt())).thenReturn(List.of(inFlight));
        when(logDao.claimForDelivery(eq(901L), any(), any())).thenReturn(1);
        when(logDao.completeInFlightAttempt(eq(901L), any(), anyInt(), anyInt(), anyString(),
                anyBoolean(), any(), any(), any())).thenReturn(0);
        worker.setRetryDeliveryHandler(entry -> new EReferralRetryWorkerService.RetryAttemptOutcome(false, 502, "UPSTREAM_502"));

        EReferralRetryWorkerService.RetrySweepSummary summary = worker.processDueRetries();
        LocalDateTime lease = LocalDateTime.ofInstant(NOW.plusSeconds(300).plusMillis(123), ZoneOffset.UTC);
        verify(logDao).claimForDelivery(eq(901L), any(), eq(lease));
        verify(logDao).completeInFlightAttempt(eq(901L), eq(lease), anyInt(), anyInt(), anyString(),
                anyBoolean(), any(), any(), any());
        assertThat(summary.processed()).isEqualTo(1);
        assertThat(summary.deadLettered()).isZero();
        assertThat(summary.rescheduled()).isZero();
        verifyNoInteractions(audit);

        // MED-14: requeueDeadLetterMessage rejects INBOUND rows.
        EReferralMessageLog inboundDl = new EReferralMessageLog();
        inboundDl.setId(902L);
        inboundDl.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
        inboundDl.setDeadLettered(true);
        when(logDao.find(902L)).thenReturn(inboundDl);
        assertThat(worker.requeueDeadLetterMessage(902L, "999998", "corr-req-in")).isFalse();

        // MED-14: requeueDeadLetterMessage rejects outbound non-revocation messages whose parent referral is revoked.
        EReferralMessageLog revokedChildDl = new EReferralMessageLog();
        revokedChildDl.setId(903L);
        revokedChildDl.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        revokedChildDl.setEventCode("notify-add-communication");
        revokedChildDl.setServiceRequestRef("FAKE-sr-revoked");
        revokedChildDl.setDeadLettered(true);
        when(logDao.find(903L)).thenReturn(revokedChildDl);
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-revoked"))
                .thenReturn(Optional.of(buildReferral("FAKE-sr-revoked", 1001, true)));
        assertThat(worker.requeueDeadLetterMessage(903L, "999998", "corr-req-rev")).isFalse();
        verify(logDao, never()).merge(revokedChildDl);
    }

    @Test
    void shouldCoverSmartAuditBatchExpiryRevocationPrivilegesAndCryptoBranches_onEdgePaths() throws Exception {
        // 1. SmartAuditService.recordBatch (null, empty, mixed null+valid entry, null clock default).
        var auditDao = mock(io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao.class);
        SmartAuditService auditSvc = new SmartAuditService(auditDao, null);
        auditSvc.recordBatch(null);
        auditSvc.recordBatch(List.of());
        java.util.ArrayList<SmartAuditService.AuditEntry> mixed = new java.util.ArrayList<>();
        mixed.add(null);
        mixed.add(new SmartAuditService.AuditEntry("999998", 1001, "FHIR_READ:Patient",
                "CLINICIAN", CLIENT_ID, "SUCCESS", "corr-batch-1", null));
        auditSvc.recordBatch(mixed);
        verify(auditDao, org.mockito.Mockito.times(1)).persist(any());

        // 2. SmartExpiryService (null clock, null signingKeyDao, startup not ready, maintenance toggled mid-sweep, full batch loop, TX manager).
        SmartJtiReplayDao jtiDao = mock(SmartJtiReplayDao.class);
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartSigningKeyDao keyDao = mock(SmartSigningKeyDao.class);
        var maint = mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService.class);
        var txMgr = mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenAnswer(inv -> new org.springframework.transaction.support.SimpleTransactionStatus());

        var expiry = new io.github.carlos_emr.carlos.integration.smart.service.SmartExpiryService(
                jtiDao, launchDao, authDao, maint, null);
        MockServletContext sc = new MockServletContext();
        var notReadyCoord = mock(io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator.class);
        when(notReadyCoord.isReady()).thenReturn(false);
        sc.setAttribute(io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator.ATTRIBUTE, notReadyCoord);
        expiry.setServletContext(sc);
        expiry.removeExpired();
        verifyNoInteractions(jtiDao);

        when(notReadyCoord.isReady()).thenReturn(true);
        // Non-coordinator servlet attribute branch + maintenance active mid-drain.
        sc.setAttribute(io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator.ATTRIBUTE, "not-a-coord");
        AtomicInteger maintCalls = new AtomicInteger();
        when(maint.isClinicalAccessBlocked()).thenAnswer(inv -> maintCalls.incrementAndGet() >= 4);
        expiry.setTransactionManager(txMgr);
        when(jtiDao.deleteExpiredBeforeBatch(any(), anyInt())).thenReturn(500);
        expiry.removeExpired();

        // Maintenance stays false across full MAX_BATCHES_PER_RUN loop (no signingKeyDao, then with signingKeyDao).
        when(maint.isClinicalAccessBlocked()).thenReturn(false);
        when(jtiDao.deleteExpiredBeforeBatch(any(), anyInt())).thenReturn(500);
        when(launchDao.deleteExpiredBeforeBatch(any(), anyInt())).thenReturn(0);
        when(authDao.deleteExpiredBeforeBatch(any(), anyInt())).thenReturn(0);
        expiry.removeExpired();
        expiry.setSigningKeyDao(keyDao);
        when(jtiDao.deleteExpiredBeforeBatch(any(), anyInt())).thenReturn(0);
        expiry.removeExpired();
        verify(keyDao).deactivateRetiredBefore(any(), any());

        // 3. SmartGrantRevocationCollaborator edge guards, revokeByDemographicNo, revokeAll, retry exhaustion.
        SmartAuthorizationService authSvcMock = mock(SmartAuthorizationService.class);
        SmartGrantRevocationCollaborator collab = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "ON"), authDao, launchDao, null);
        collab.setAuthorizationService(authSvcMock);
        collab.setTransactionManager(txMgr);
        assertThat(collab.revokeByClientId(null, "R")).isZero();
        assertThat(collab.revokeByDemographicNo(null, "R")).isZero();
        assertThat(collab.revokeByDemographicNo(0, "R")).isZero();
        assertThat(collab.revokeSessionOnLogout(List.of(), List.of())).isZero();
        when(authDao.revokeByDemographicNo(eq(1001), eq("PATIENT_LOCKOUT_CHANGED"), any())).thenReturn(1);
        assertThat(collab.revokeByDemographicNo(1001, "PATIENT_LOCKOUT_CHANGED")).isEqualTo(1);
        verify(launchDao).invalidateByDemographicNo(eq(1001), any());
        verify(authSvcMock, org.mockito.Mockito.atLeastOnce()).invalidatePendingConsentsByDemographicNo(1001);
        when(authDao.revokeAll(eq("SMART_PLATFORM_DISABLED"), any())).thenReturn(3);
        assertThat(collab.revokeAll("SMART_PLATFORM_DISABLED")).isEqualTo(3);
        verify(authSvcMock, org.mockito.Mockito.atLeastOnce()).invalidateAllPendingConsents();
        when(authDao.revokeByProviderNo(eq("999998"), anyString(), any()))
                .thenThrow(new CannotAcquireLockException("exhausted"));
        assertThatThrownBy(() -> collab.revokeByProviderNo("999998", "EXHAUST"))
                .isInstanceOf(CannotAcquireLockException.class);

        // 4. SmartPrivileges helpers & edge guards.
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo staff = fakeClinician(42, "999998");
        assertThat(SmartPrivileges.hasPatientChartAccessReadOnly(null, staff, 1001)).isFalse();
        assertThat(SmartPrivileges.hasPatientChartAccessReadOnly(sec, staff, 0)).isFalse();
        assertThat(SmartPrivileges.hasDocumentReadAccess(null, staff, 1001)).isFalse();
        assertThat(SmartPrivileges.hasDocumentReadAccess(sec, staff, 0)).isFalse();
        when(sec.hasPrivilege(staff, SmartPrivileges.EDOC, "r", (String) null)).thenReturn(true);
        when(sec.hasPrivilege(staff, SmartPrivileges.EDOC, "r", "1001")).thenReturn(true);
        assertThat(SmartPrivileges.hasDocumentReadAccess(sec, staff, 1001)).isTrue();
        assertThat(SmartPrivileges.hasEReferralReadAccess(null, staff, 1001)).isFalse();
        assertThat(SmartPrivileges.hasEReferralReadAccessReadOnly(null, staff, 1001)).isFalse();
        assertThat(SmartPrivileges.hasEReferralWriteAccess(null, staff, 1001)).isFalse();
        when(sec.hasPrivilege(staff, SmartPrivileges.CON, "r", "1001")).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(staff, SmartPrivileges.CON, "r", "1001")).thenReturn(true);
        when(sec.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        assertThat(SmartPrivileges.hasEReferralReadAccess(sec, staff, 1001)).isTrue();
        assertThat(SmartPrivileges.hasEReferralReadAccessReadOnly(sec, staff, 1001)).isTrue();
        assertThat(SmartPrivileges.hasEReferralWriteAccess(sec, staff, 1001)).isTrue();
        assertThat(SmartPrivileges.isMergedChart(null, (Demographic) null)).isFalse();
        assertThat(SmartPrivileges.isMergedChart(null, buildDemo(1001, "FAKE-M", "9991112222", "ON", "MERGED"))).isTrue();
        assertThat(SmartPrivileges.isMergedChart(null, 1001)).isFalse();
        CaseManagementManager cm = mock(CaseManagementManager.class);
        assertThat(SmartPrivileges.isInProgramDomain(cm, " ", 1001)).isFalse();
        assertThat(SmartPrivileges.isInProgramDomain(cm, "999998", 0)).isFalse();
        CarlosProperties props = CarlosProperties.getInstance();
        String prevShow = props.getProperty("program_domain.show_echart");
        try {
            props.setProperty("program_domain.show_echart", "true");
            assertThat(SmartPrivileges.isInProgramDomain(cm, "999998", 1001)).isTrue();
        } finally {
            if (prevShow == null) {
                props.remove("program_domain.show_echart");
            } else {
                props.setProperty("program_domain.show_echart", prevShow);
            }
        }

        // 5. SmartKeyEnvelopeService legacy V2 / null-AAD paths + SmartJtiReplayDao guards + SmartJwtAssertionVerifier guards.
        SmartKeyEnvelopeService env = new SmartKeyEnvelopeService(generateAes256Key());
        assertThatThrownBy(() -> SmartKeyEnvelopeService.signingKeyAad(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SmartKeyEnvelopeService.ereferralVaultAad(null))
                .isInstanceOf(IllegalArgumentException.class);
        String legacyV2 = env.encrypt("FAKE-legacy");
        assertThat(env.decrypt(legacyV2)).isEqualTo("FAKE-legacy");
        assertThat(env.decrypt(legacyV2, SmartKeyEnvelopeService.signingKeyAad("FAKE-k"))).isEqualTo("FAKE-legacy");
        assertThat(env.encrypt("FAKE-null-aad", null)).isNotBlank();

        SmartJtiReplayDao realJtiDao = new SmartJtiReplayDao();
        jakarta.persistence.EntityManager em = mock(jakarta.persistence.EntityManager.class);
        jakarta.persistence.Query delQ = mock(jakarta.persistence.Query.class);
        when(em.createQuery(anyString())).thenReturn(delQ);
        when(delQ.setParameter(anyString(), any())).thenReturn(delQ);
        when(delQ.executeUpdate()).thenReturn(2);
        org.springframework.test.util.ReflectionTestUtils.setField(realJtiDao, "entityManager", em);
        assertThatThrownBy(() -> realJtiDao.recordIfFresh(" ", "hash", NOW.plusSeconds(60), NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(realJtiDao.deleteExpiredBefore(NOW)).isEqualTo(2);
        assertThat(realJtiDao.deleteExpiredBeforeBatch(NOW, 0)).isZero();

        SmartJwtAssertionVerifier jwtVerifier = new SmartJwtAssertionVerifier(jtiDao, FIXED_CLOCK);
        jwtVerifier.invalidateClientJwks(null);
        jwtVerifier.invalidateClientJwks("  ");
        SmartClient dummyClient = new SmartClient();
        dummyClient.setClientId(CLIENT_ID);
        assertThatThrownBy(() -> jwtVerifier.verify(dummyClient, "bad-type", "tok", BASE_FHIR_URL))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> jwtVerifier.verify(
                dummyClient, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, " ", BASE_FHIR_URL))
                .isInstanceOf(SmartProtocolException.class);
    }

    @Test
    void shouldCoverSmartLaunchDispatcherMapperAndEReferralEdgePaths_forCoverageParity() throws Exception {
        // 1. SmartEhrLaunchService merged-chart & CAISI checks.
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(cfg));
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo staff = fakeClinician(42, "999998");
        when(sec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        DemographicDao charts = mock(DemographicDao.class);
        when(charts.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Smith", "9991112222", "BC", "AC"));
        DemographicMergedDao mergedDao = mock(DemographicMergedDao.class);
        var mergeRow = new io.github.carlos_emr.carlos.commn.model.DemographicMerged();
        mergeRow.setDemographicNo(1001);
        mergeRow.setMergedTo(2001);
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of(mergeRow));
        var launchSvc = new io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService(
                cfgDao, mock(SmartLaunchContextDao.class), sec, null, FIXED_CLOCK);
        launchSvc.setDemographicDao(charts);
        launchSvc.setDemographicMergedDao(mergedDao);
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(staff, 1001, null, null, null, "corr-m"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(403));
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of());
        CaseManagementManager cm = mock(CaseManagementManager.class);
        when(cm.isClientInProgramDomain("999998", "1001")).thenReturn(false);
        launchSvc.setCaseManagementManager(cm);
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(staff, 1001, null, null, null, "corr-caisi"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(403));

        // 2. FhirR4RestResourceMapper & FhirR4RestEndpointDispatcher & EReferralRevocationService edge branches.
        EReferralRequest reqRow = buildReferral("FAKE-sr-map", 1001, false);
        reqRow.setTaskStatus("received");
        assertThat(FhirR4RestResourceMapper.toFhirTask(reqRow).getStatus()).isEqualTo(Task.TaskStatus.RECEIVED);
        assertThat(FhirR4RestResourceMapper.toFhirAppointment(
                new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments.Entry("appointment", "cancelled", null, null, null, null, null, null, null),
                reqRow)).isNotNull();
        EReferralQuestionnaireResponse emptyQrRow = new EReferralQuestionnaireResponse();
        emptyQrRow.setFhirQrId("FAKE-qr-empty");
        emptyQrRow.setQuestionnaireUrl("https://example.org/q");
        QuestionnaireResponse emptyQr = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(emptyQrRow, null);
        assertThat(emptyQr.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(emptyQr.hasSubject()).isFalse();

        FhirR4RestService restMock = mock(FhirR4RestService.class);
        when(restMock.supports("Patient")).thenReturn(true);
        FhirR4RestEndpointDispatcher dispatcher = new FhirR4RestEndpointDispatcher(restMock);
        assertThat(dispatcher.handles(null, "GET")).isFalse();
        assertThat(dispatcher.handles("/Patient", "DELETE")).isFalse();
        assertThat(dispatcher.handles("/Patient/_search", "POST")).isTrue();

        EReferralRequestDao refReqDao = mock(EReferralRequestDao.class);
        EReferralRequest tomb = buildReferral("FAKE-sr-tomb-2", 1001, true);
        tomb.setRevokedAt(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        when(refReqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-tomb-2")).thenReturn(Optional.of(tomb));
        EReferralMessageLogDao msgLogDao = mock(EReferralMessageLogDao.class);
        EReferralCommunicationDao lateComms = mock(EReferralCommunicationDao.class);
        EReferralQuestionnaireResponseDao lateResponses = mock(EReferralQuestionnaireResponseDao.class);
        when(lateComms.eraseMessageTextByRequestId(eq(tomb.getId()), any(), eq("999998"))).thenReturn(1);
        when(lateResponses.erasePhiByRequestId(eq(tomb.getId()), any(), eq("999998"))).thenReturn(2);
        EReferralRevocationService revSvc = new EReferralRevocationService(
                refReqDao, lateComms, lateResponses, mock(SmartAuditService.class), FIXED_CLOCK);
        revSvc.setMessageLogDao(msgLogDao);
        revSvc.setConsultationRequestDao(mock(ConsultationRequestDao.class));
        var missing = revSvc.revokeAndErasePhi("FAKE-absent", "999998", CLIENT_ID, "corr-missing", true);
        assertThat(missing.found()).isFalse();
        verify(refReqDao, never()).findByFhirServiceRequestId("FAKE-absent");
        verifyNoInteractions(lateComms, lateResponses, msgLogDao);
        var receipt = revSvc.revokeAndErasePhi("FAKE-sr-tomb-2", "999998", CLIENT_ID, "corr-idemp", true);
        assertThat(receipt.found()).isTrue();
        assertThat(receipt.communicationsErased()).isOne();
        assertThat(receipt.questionnaireResponsesErased()).isEqualTo(2);
        assertThat(receipt.revokedAt()).isEqualTo(tomb.getRevokedAt());
        verify(msgLogDao).cancelPendingByServiceRequestRef(eq("FAKE-sr-tomb-2"), eq("999998"), any());
        verify(msgLogDao, never()).persist(any());

        // 3. ViewEReferralDetailController & EConsultController & SendEReferralMessageController edge branches.
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        SecurityInfoManager detailSec = mock(SecurityInfoManager.class);
        when(detailSec.hasPrivilege(staff, SmartPrivileges.CON, "r", (String) null)).thenReturn(true);
        when(detailSec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(detailSec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        when(detailSec.hasPrivilege(staff, SmartPrivileges.CON, "r", "1001")).thenReturn(true);
        when(detailSec.hasPrivilegeReadOnly(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(detailSec.hasPrivilegeReadOnly(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        when(refReqDao.findByFhirServiceRequestId("FAKE-sr-map")).thenReturn(Optional.of(reqRow));

        MockHttpServletRequest detReq = new MockHttpServletRequest("GET", "/carlos/ereferral/detail");
        detReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        MockHttpServletResponse detResp = new MockHttpServletResponse();
        {
            var detAction = newController(io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailController.class, detailSec, onAvail, refReqDao,
                    mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao.class),
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                    mock(EReferralConfigDao.class),
                    new io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService(), cm);
            ViewEReferralDetailForm form = new ViewEReferralDetailForm();
            when(cm.isClientInProgramDomain("999998", "1001")).thenReturn(true);
            form.setServiceRequestId("FAKE-sr-map");
            assertThat(form.getServiceRequestId()).isEqualTo("FAKE-sr-map");
            assertThat(detAction.execute(detReq, detResp, form)).isEqualTo("success");
        }
        assertThat(detReq.getAttribute("ereferralCanWrite")).isEqualTo(Boolean.TRUE);

        // ViewEReferralDetailController CAISI denial throws SecurityException.
        when(cm.isClientInProgramDomain("999998", "1001")).thenReturn(false);
        assertThatThrownBy(() -> {
            var detAction = newController(io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailController.class, detailSec, onAvail, refReqDao,
                    mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao.class),
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                    mock(EReferralConfigDao.class),
                    new io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService(), cm);
            ViewEReferralDetailForm detActionForm = new ViewEReferralDetailForm();
            detActionForm.setServiceRequestId("FAKE-sr-map");
            detAction.execute(detReq, new MockHttpServletResponse(), detActionForm);
        }).isInstanceOf(SecurityException.class);

        // EConsultController CAISI denial and non-positive demographicNo 400.
        var launchServiceMock = mock(io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService.class);
        MockHttpServletRequest ecReq = new MockHttpServletRequest("POST", "/carlos/econsult");
        ecReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        MockHttpServletResponse ecBadResp = new MockHttpServletResponse();
        {
            var ecAction = newController(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController.class,
                    detailSec, launchServiceMock, cm, onAvail);
            EConsultForm ecActionForm = new EConsultForm();
            ecActionForm.setDemographicNo("0");
            ecAction.execute(ecReq, ecBadResp, ecActionForm);
        }
        assertThat(ecBadResp.getStatus()).isEqualTo(400);
        assertThatThrownBy(() -> {
            var ecAction = newController(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController.class,
                    detailSec, launchServiceMock, cm, onAvail);
            EConsultForm ecActionForm2 = new EConsultForm();
            ecActionForm2.setDemographicNo("1001");
            ecAction.execute(ecReq, new MockHttpServletResponse(), ecActionForm2);
        }).isInstanceOf(SecurityException.class);

        // SendEReferralMessageController with entered-in-error returns 409 and honors setTransactionManager/setCaseManagementManager.
        EReferralRequest errReq = buildReferral("FAKE-sr-err", 1001, false);
        errReq.setStatus("entered-in-error");
        when(refReqDao.findByFhirServiceRequestId("FAKE-sr-err")).thenReturn(Optional.of(errReq));
        when(detailSec.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(detailSec.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        when(cm.isClientInProgramDomain("999998", "1001")).thenReturn(true);
        MockHttpServletRequest sendErrReq = postReq(staff, "/carlos/ereferral/sendMessage");
        MockHttpServletResponse sendErrResp = new MockHttpServletResponse();
        var sendAction = newController(SendEReferralMessageController.class,
                detailSec, onAvail, mock(EReferralConfigDao.class), refReqDao,
                mock(EReferralCommunicationDao.class), mock(EReferralMessageLogDao.class), FIXED_CLOCK, mock(PlatformTransactionManager.class), cm);
        SendEReferralMessageForm sendActionForm = new SendEReferralMessageForm();
        sendActionForm.setServiceRequestId("FAKE-sr-err");
        sendActionForm.setMessageText("FAKE note");
        sendAction.execute(sendErrReq, sendErrResp, sendActionForm);
        assertThat(sendErrResp.getStatus()).isEqualTo(409);

        // 4. SmartAuthorizationService pending-consent invalidation helpers (populated + empty) & optional setters.
        SmartAuthorizationService realAuthSvc = new SmartAuthorizationService(
                cfgDao, mock(SmartClientDao.class), mock(SmartLaunchContextDao.class),
                mock(SmartAuthorizationDao.class), mock(SmartJwtAssertionVerifier.class),
                mock(SmartIdTokenIssuer.class),
                mock(io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier.class),
                new SmartOriginValidator(), detailSec, mock(SmartAuditService.class), FIXED_CLOCK);
        realAuthSvc.setCaseManagementManager(cm);
        realAuthSvc.setDemographicMergedDao(mergedDao);
        // Populate pendingConsents directly with matching and non-matching entries to cover eviction loops.
        java.lang.reflect.Field pcField = SmartAuthorizationService.class.getDeclaredField("pendingConsents");
        pcField.setAccessible(true);
        @SuppressWarnings("unchecked")
        com.github.benmanes.caffeine.cache.Cache<String, SmartAuthorizationService.PendingConsent> pcCache =
                (com.github.benmanes.caffeine.cache.Cache<String, SmartAuthorizationService.PendingConsent>)
                        pcField.get(realAuthSvc);
        java.lang.reflect.Field ahField = SmartAuthorizationService.class.getDeclaredField("activeHandleByLaunchId");
        ahField.setAccessible(true);
        @SuppressWarnings("unchecked")
        com.github.benmanes.caffeine.cache.Cache<Long, String> ahCache =
                (com.github.benmanes.caffeine.cache.Cache<Long, String>) ahField.get(realAuthSvc);
        SmartAuthorizationService.PendingConsent matchClient = new SmartAuthorizationService.PendingConsent("FAKE-h1", CLIENT_ID, "FAKE App",
                "https://app.example.org/cb", "launch", List.of("launch"), "st1", null, "cc1", 501L, "999998", 42, 1001,
                null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW, NOW.plusSeconds(300));
        SmartAuthorizationService.PendingConsent matchDemo = new SmartAuthorizationService.PendingConsent("FAKE-h2", "FAKE-other-client",
                "FAKE App 2", "https://app.example.org/cb", "launch", List.of("launch"), "st2", null, "cc2", 502L,
                "999998", 42, 1001, null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW,
                NOW.plusSeconds(300));
        SmartAuthorizationService.PendingConsent otherEntry = new SmartAuthorizationService.PendingConsent("FAKE-h3", "FAKE-other-client",
                "FAKE App 2", "https://app.example.org/cb", "launch", List.of("launch"), "st3", null, "cc3", null,
                "999998", 42, 2002, null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW,
                NOW.plusSeconds(300));
        pcCache.put("FAKE-h1", matchClient);
        ahCache.put(501L, "FAKE-h1");
        pcCache.put("FAKE-h2", matchDemo);
        ahCache.put(502L, "FAKE-h2");
        pcCache.put("FAKE-h3", otherEntry);
        realAuthSvc.invalidatePendingConsentsByClientId(null);
        realAuthSvc.invalidatePendingConsentsByClientId(CLIENT_ID);
        assertThat(pcCache.getIfPresent("FAKE-h1")).isNull();
        assertThat(pcCache.getIfPresent("FAKE-h2")).isNotNull();
        realAuthSvc.invalidatePendingConsentsByDemographicNo(null);
        realAuthSvc.invalidatePendingConsentsByDemographicNo(0);
        realAuthSvc.invalidatePendingConsentsByDemographicNo(1001);
        assertThat(pcCache.getIfPresent("FAKE-h2")).isNull();
        assertThat(pcCache.getIfPresent("FAKE-h3")).isNotNull();
        realAuthSvc.invalidateAllPendingConsents();
        assertThat(pcCache.getIfPresent("FAKE-h3")).isNull();

        // 5. SmartGrantRevocationCollaborator.revokeSessionOnLogout + TransactionSynchronization path.
        SmartAuthorizationDao revAuthDao = mock(SmartAuthorizationDao.class);
        SmartLaunchContextDao revLaunchDao = mock(SmartLaunchContextDao.class);
        when(revAuthDao.revokeNonOfflineByGrantIds(eq(List.of("FAKE-grant")), eq("CLINICIAN_LOGOUT"), any())).thenReturn(1);
        SmartGrantRevocationCollaborator revCollab = new SmartGrantRevocationCollaborator(
                onAvail, revAuthDao, revLaunchDao, FIXED_CLOCK);
        revCollab.setAuthorizationService(realAuthSvc);
        assertThat(revCollab.revokeSessionOnLogout(List.of("FAKE-grant"), List.of())).isEqualTo(1);
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            revCollab.revokeByClientId(CLIENT_ID, "SYNC_TEST");
            for (var sync : org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }

        // 6. SmartExpiryService maintenance-blocked right before signingKeyDao deactivation.
        var maintToggle = mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService.class);
        AtomicInteger calls = new AtomicInteger();
        when(maintToggle.isClinicalAccessBlocked()).thenAnswer(inv -> calls.incrementAndGet() >= 8);
        SmartJtiReplayDao expJti = mock(SmartJtiReplayDao.class);
        SmartSigningKeyDao expKey = mock(SmartSigningKeyDao.class);
        var expSvc = new io.github.carlos_emr.carlos.integration.smart.service.SmartExpiryService(
                expJti, revLaunchDao, revAuthDao, maintToggle, FIXED_CLOCK);
        expSvc.setSigningKeyDao(expKey);
        expSvc.removeExpired();
        verifyNoInteractions(expKey);

        // 7. SmartJtiReplayDao remaining parameter branches, SmartJwtAssertionVerifier parse failure,
        //    SmartKeyEnvelopeService empty/null/default-EncryptionUtils AAD paths.
        SmartJtiReplayDao paramJtiDao = new SmartJtiReplayDao();
        assertThatThrownBy(() -> paramJtiDao.recordIfFresh(CLIENT_ID, " ", NOW.plusSeconds(60), NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> paramJtiDao.recordIfFresh(CLIENT_ID, "hash", null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> paramJtiDao.recordIfFresh(CLIENT_ID, "hash", NOW.plusSeconds(60), null))
                .isInstanceOf(IllegalArgumentException.class);

        SmartJwtAssertionVerifier parseVerifier = new SmartJwtAssertionVerifier(expJti, FIXED_CLOCK);
        SmartClient jClient = new SmartClient();
        jClient.setClientId(CLIENT_ID);
        assertThatThrownBy(() -> parseVerifier.verify(
                jClient, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, "not-a-jwt", BASE_FHIR_URL))
                .isInstanceOf(SmartProtocolException.class);

        SmartKeyEnvelopeService envSvc = new SmartKeyEnvelopeService(generateAes256Key());
        assertThatThrownBy(() -> envSvc.encrypt("", "aad"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> envSvc.encrypt(null, "aad"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> envSvc.decrypt(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> envSvc.decrypt(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SmartKeyEnvelopeService.signingKeyAad(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SmartKeyEnvelopeService.ereferralVaultAad(" "))
                .isInstanceOf(IllegalArgumentException.class);

        java.lang.reflect.Field keySpecField =
                io.github.carlos_emr.carlos.utility.EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        keySpecField.setAccessible(true);
        Object previousKeySpec = keySpecField.get(null);
        try {
            SecretKey testAes = generateAes256Key();
            keySpecField.set(null, new javax.crypto.spec.SecretKeySpec(testAes.getEncoded(), "AES"));
            SmartKeyEnvelopeService defaultEnv = new SmartKeyEnvelopeService();
            String v3Cipher = defaultEnv.encrypt("FAKE-default-secret", SmartKeyEnvelopeService.signingKeyAad("kid-1"));
            assertThat(defaultEnv.decrypt(v3Cipher, SmartKeyEnvelopeService.signingKeyAad("kid-1")))
                    .isEqualTo("FAKE-default-secret");
            assertThatThrownBy(() -> defaultEnv.decrypt(v3Cipher, SmartKeyEnvelopeService.signingKeyAad("kid-other")))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> defaultEnv.decrypt("SMART_ENV_V3:" + java.util.Base64.getEncoder().encodeToString(new byte[8]),
                    SmartKeyEnvelopeService.signingKeyAad("kid-1")))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            keySpecField.set(null, previousKeySpec);
        }

        // 8. FhirSmartProtocolFilter OPTIONS preflight + POST query-string / content-type rejections.
        SmartAuthorizationService enabledAuth = mock(SmartAuthorizationService.class);
        when(enabledAuth.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(enabledAuth.resolveFhirBaseUrl(any(), any())).thenReturn(BASE_FHIR_URL);
        when(enabledAuth.resolveRegisteredCorsOrigins()).thenReturn(java.util.Set.of("https://app.example.org"));
        FhirSmartProtocolFilter optFilter = new FhirSmartProtocolFilter(
                enabledAuth, mock(SmartAdminService.class), List.of(),
                new FhirR4ResourcePolicy(onAvail), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        optFilter.setMaintenanceFilter(maintOff);
        MockHttpServletRequest allowOpt = new MockHttpServletRequest("OPTIONS", "/carlos/fhir/r4/Patient");
        allowOpt.setSecure(true);
        allowOpt.setContextPath("/carlos");
        allowOpt.setServletPath("/fhir/r4/Patient");
        allowOpt.addHeader("Origin", "https://app.example.org");
        MockHttpServletResponse allowOptResp = new MockHttpServletResponse();
        optFilter.doFilter(allowOpt, allowOptResp, mock(FilterChain.class));
        assertThat(allowOptResp.getStatus()).isEqualTo(204);

        byte[] formBody = "grant_type=authorization_code".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        MockHttpServletRequest tokQs = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/token");
        tokQs.setSecure(true);
        tokQs.setContextPath("/carlos");
        tokQs.setServletPath("/fhir/r4/smart/token");
        tokQs.setQueryString("grant_type=authorization_code");
        tokQs.setContentType("application/x-www-form-urlencoded");
        tokQs.setContent(formBody);
        MockHttpServletResponse tokQsResp = new MockHttpServletResponse();
        optFilter.doFilter(tokQs, tokQsResp, mock(FilterChain.class));
        assertThat(tokQsResp.getStatus()).isEqualTo(400);

        MockHttpServletRequest tokCt = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/token");
        tokCt.setSecure(true);
        tokCt.setContextPath("/carlos");
        tokCt.setServletPath("/fhir/r4/smart/token");
        tokCt.setContentType("application/json");
        tokCt.setContent(formBody);
        MockHttpServletResponse tokCtResp = new MockHttpServletResponse();
        optFilter.doFilter(tokCt, tokCtResp, mock(FilterChain.class));
        assertThat(tokCtResp.getStatus()).isEqualTo(400);

        when(enabledAuth.exchangeToken(any(), anyString())).thenReturn(java.util.Map.of("access_token", "FAKE-tok"));
        MockHttpServletRequest tokOk = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/token");
        tokOk.setSecure(true);
        tokOk.setContextPath("/carlos");
        tokOk.setServletPath("/fhir/r4/smart/token");
        tokOk.setContentType("application/x-www-form-urlencoded; charset=UTF-8");
        tokOk.setContent(formBody);
        tokOk.setParameter("grant_type", "authorization_code");
        tokOk.setParameter("code", "FAKE-code");
        MockHttpServletResponse tokOkResp = new MockHttpServletResponse();
        optFilter.doFilter(tokOk, tokOkResp, mock(FilterChain.class));
        assertThat(tokOkResp.getStatus()).isEqualTo(200);

        MockHttpServletRequest authQs = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/authorize");
        authQs.setSecure(true);
        authQs.setContextPath("/carlos");
        authQs.setServletPath("/fhir/r4/smart/authorize");
        authQs.setQueryString("client_id=FAKE-app");
        authQs.setContentType("application/x-www-form-urlencoded");
        authQs.setContent(formBody);
        MockHttpServletResponse authQsResp = new MockHttpServletResponse();
        optFilter.doFilter(authQs, authQsResp, mock(FilterChain.class));
        assertThat(authQsResp.getStatus()).isEqualTo(400);

        MockHttpServletRequest authCt = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/authorize");
        authCt.setSecure(true);
        authCt.setContextPath("/carlos");
        authCt.setServletPath("/fhir/r4/smart/authorize");
        authCt.setContentType("application/json");
        authCt.setContent(formBody);
        MockHttpServletResponse authCtResp = new MockHttpServletResponse();
        optFilter.doFilter(authCt, authCtResp, mock(FilterChain.class));
        assertThat(authCtResp.getStatus()).isEqualTo(400);

        when(enabledAuth.stageAuthorizeRequest(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(matchClient);
        MockHttpServletRequest authGetOk = new MockHttpServletRequest("GET", "/carlos/fhir/r4/smart/authorize");
        authGetOk.setSecure(true);
        authGetOk.setContextPath("/carlos");
        authGetOk.setServletPath("/fhir/r4/smart/authorize");
        authGetOk.getSession(true).setAttribute(
                io.github.carlos_emr.carlos.utility.SessionConstants.LOGGED_IN_SECURITY,
                staff.getLoggedInSecurity());
        authGetOk.setParameter("client_id", CLIENT_ID);
        authGetOk.setParameter("response_type", "code");
        authGetOk.setParameter("ignored_extra", "x");
        authGetOk.setParameter("state", "");
        MockHttpServletResponse authGetResp = new MockHttpServletResponse();
        optFilter.doFilter(authGetOk, authGetResp, mock(FilterChain.class));
        assertThat(authGetResp.getStatus()).isEqualTo(303);

        // EConsultController GET edge paths (non-numeric, zero, blank, null, AUTHORITY_PENDING, STEP_UP_REQUIRED).
        SecurityInfoManager erefOnlySec = mock(SecurityInfoManager.class);
        when(erefOnlySec.hasPrivilege(staff, SmartPrivileges.EREFERRAL_CLINICAL, "r", (String) null)).thenReturn(true);
        when(erefOnlySec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)).thenReturn(true);
        when(erefOnlySec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(erefOnlySec.hasPrivilege(staff, SmartPrivileges.EREFERRAL_CLINICAL, "r", "1001")).thenReturn(true);
        when(erefOnlySec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        for (String badDemo : new String[] { "abc", "0", " ", null }) {
            MockHttpServletRequest ecGetReq = new MockHttpServletRequest("GET", "/carlos/econsult");
            ecGetReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse ecNanResp = new MockHttpServletResponse();
            {
                var ecAction = newController(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController.class,
                        erefOnlySec, launchServiceMock, onAvail);
                EConsultForm ecActionForm22 = new EConsultForm();
                ecActionForm22.setDemographicNo(badDemo);
                ecAction.execute(ecGetReq, ecNanResp, ecActionForm22);
            }
            assertThat(ecNanResp.getStatus()).isEqualTo(400);
        }
        when(launchServiceMock.prepareLaunch(any(), eq(staff), any())).thenReturn(
                io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult.authorityPending(
                        "UAO_REQUIRED"));
        MockHttpServletRequest ecRootReq = new MockHttpServletRequest("GET", "/econsult");
        ecRootReq.setContextPath("/");
        ecRootReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        MockHttpServletResponse ecRootResp = new MockHttpServletResponse();
        {
            var ecAction = newController(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController.class,
                    erefOnlySec, launchServiceMock, cm, onAvail, mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));
            EConsultForm ecActionForm222 = new EConsultForm();
            ecActionForm222.setDemographicNo("1001");
            assertThat(ecAction.execute(ecRootReq, ecRootResp, ecActionForm222)).isEqualTo("chooseOrganisation");
        }
        assertThat(ecRootResp.getRedirectedUrl()).isNull();
        when(launchServiceMock.prepareLaunch(any(), eq(staff), any())).thenReturn(
                io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult.stepUpRequired(
                        null, "STEP_UP"));
        MockHttpServletRequest ecSuReq = new MockHttpServletRequest("GET", "/carlos/econsult");
        ecSuReq.setContextPath("/carlos");
        ecSuReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        {
            var ecAction = newController(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController.class,
                    erefOnlySec, launchServiceMock, cm, onAvail, mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));
            EConsultForm ecActionForm2222 = new EConsultForm();
            ecActionForm2222.setDemographicNo("1001");
            assertThat(ecAction.execute(ecSuReq, new MockHttpServletResponse(), ecActionForm2222)).isEqualTo("stepUp");
        }

        // Successful launch audit shares the launch transaction. Denials are written separately.
        SmartAuditService launchAudit = mock(SmartAuditService.class);
        var launchSvcWithAudit = new io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService(
                cfgDao, mock(SmartLaunchContextDao.class), sec, launchAudit, FIXED_CLOCK);
        launchSvcWithAudit.setDemographicDao(charts);
        launchSvcWithAudit.setDemographicMergedDao(mergedDao);
        launchSvcWithAudit.setCaseManagementManager(cm);
        SmartClientDao launchClientDao = mock(SmartClientDao.class);
        SmartClient enabledClient = new SmartClient();
        enabledClient.setClientId(CLIENT_ID);
        enabledClient.setEnabled(true);
        when(launchClientDao.findByClientIdWithLock(CLIENT_ID, LockModeType.PESSIMISTIC_READ))
                .thenReturn(Optional.of(enabledClient));
        when(launchClientDao.findByClientIdWithLock("FAKE-unknown", LockModeType.PESSIMISTIC_READ))
                .thenReturn(Optional.empty());
        launchSvcWithAudit.setClientDao(launchClientDao);
        assertThatThrownBy(() -> launchSvcWithAudit.createEhrLaunch(null, 1001, null, null, null, "corr-null"))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> launchSvcWithAudit.createEhrLaunch(staff, 0, null, null, null, "corr-zero"))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> launchSvcWithAudit.createEhrLaunch(
                staff, 1001, null, null, null, "corr-unk", "FAKE-unknown"))
                .isInstanceOf(SmartProtocolException.class);
        verify(launchClientDao, never()).findByClientId("FAKE-unknown");
        var issued = launchSvcWithAudit.createEhrLaunch(staff, 1001, "enc-1", "sr-1", null, "corr-tx", CLIENT_ID);
        assertThat(issued.toString()).doesNotContain(issued.launchToken());
        verify(launchAudit).recordSuccess("999998", 1001, "SMART_LAUNCH_CREATE", "CLINICIAN", CLIENT_ID, "corr-tx", null);
        when(sec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(false);
        assertThatThrownBy(() -> launchSvcWithAudit.createEhrLaunch(staff, 1001, null, null, null, "corr-denied"))
                .isInstanceOf(SmartProtocolException.class);
        verify(launchAudit).record("999998", 1001, "SMART_LAUNCH_CREATE", "CLINICIAN", null,
                "DENIED", "corr-denied", "CHART_ACCESS_DENIED");
        when(sec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        cfg.setSmartEnabled(false);
        assertThatThrownBy(launchSvcWithAudit::requireConfiguredIssuer)
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(404));
        cfg.setSmartEnabled(true);

        // EReferralDirectMessagingService setters + inbound replay conflict & missing-target denial.
        EReferralConfigDao dmCfgDao = mock(EReferralConfigDao.class);
        EReferralConfig dmCfg = new EReferralConfig();
        dmCfg.setEnabled(true);
        dmCfg.setDirectMessagingEnabled(true);
        dmCfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(dmCfgDao.findSingleton()).thenReturn(Optional.of(dmCfg));
        EReferralDirectMessagingService dmSvc = new EReferralDirectMessagingService(
                onAvail, dmCfgDao, refReqDao, msgLogDao,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                revSvc, new SdcQuestionnaireService(), mock(CwmAnalyticsContributorService.class),
                mock(ConsultationRequestDao.class), mock(ConsultationRequestExtDao.class),
                detailSec, mock(SmartAuditService.class), FIXED_CLOCK);
        dmSvc.setCaseManagementManager(cm);
        dmSvc.setDemographicMergedDao(mergedDao);
        dmSvc.setMaxPayloadBytes(512 * 1024);
        assertThat(dmSvc.getMaxPayloadBytes()).isEqualTo(512 * 1024);
        EReferralMessageLog outboundConflict = new EReferralMessageLog();
        outboundConflict.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        outboundConflict.setEventCode(EReferralEventCode.ADD_SERVICE_REQUEST.getCode());
        String conflictBundle = buildServiceRequestJson(
                EReferralEventCode.ADD_SERVICE_REQUEST, "FAKE-sr-conf",
                ServiceRequest.ServiceRequestStatus.ACTIVE, "1001", null);
        when(msgLogDao.findOutbound(anyString())).thenReturn(Optional.of(outboundConflict));
        assertThatThrownBy(() -> dmSvc.processInboundMessage(conflictBundle, CLIENT_ID, "999998", 1001, "corr-conf"))
                .isInstanceOf(EReferralMessageValidationException.class);
        EReferralMessageLog missingSrLog = new EReferralMessageLog();
        missingSrLog.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
        missingSrLog.setEventCode(EReferralEventCode.ADD_SERVICE_REQUEST.getCode());
        missingSrLog.setServiceRequestRef(" ");
        when(msgLogDao.findOutbound(anyString())).thenReturn(Optional.of(missingSrLog));
        SmartAuthorizationService.SmartPrincipal dmPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "FAKE-grant-dm", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/ServiceRequest.write user/ServiceRequest.c user/ServiceRequest.u user/ServiceRequest.r", null,
                SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        assertThatThrownBy(() -> dmSvc.processInboundMessage(conflictBundle, dmPrincipal, "corr-miss"))
                .isInstanceOf(EReferralMessageValidationException.class);
    }

    private static SecretKey generateAes256Key() throws Exception {
        KeyGenerator gen = KeyGenerator.getInstance("AES");
        gen.init(256);
        return gen.generateKey();
    }

    private static String signAssertion(ECKey key, String clientId, String aud, String jti) throws Exception {
        return signAssertion(key, clientId, aud, jti, NOW);
    }

    private static String signAssertion(ECKey key, String clientId, String aud, String jti, Instant time) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(clientId)
                .subject(clientId)
                .audience(aud)
                .jwtID(jti)
                .issueTime(Date.from(time))
                .expirationTime(Date.from(time.plusSeconds(120)))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    private static LoggedInInfo fakeClinician(int securityNo, String providerNo) {
        Security sec = new Security();
        sec.setSecurityNo(securityNo);
        sec.setProviderNo(providerNo);
        Provider prov = new Provider();
        prov.setProviderNo(providerNo);
        prov.setStatus("1");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInSecurity(sec);
        info.setLoggedInProvider(prov);
        info.setSession(new org.springframework.mock.web.MockHttpSession());
        return info;
    }

    private static Demographic buildDemo(int id, String lastName, String hin, String hcType, String status) {
        Demographic d = new Demographic();
        d.setDemographicNo(id);
        d.setLastName(lastName);
        d.setFirstName("FAKE-Test");
        d.setHin(hin);
        d.setHcType(hcType);
        d.setPatientStatus(status);
        return d;
    }

    private static EReferralRequest buildReferral(String srId, int demoNo, boolean revoked) {
        EReferralRequest req = new EReferralRequest();
        req.setId((long) demoNo);
        req.setFhirServiceRequestId(srId);
        req.setDemographicNo(demoNo);
        req.setStatus(revoked ? "revoked" : "active");
        req.setRevoked(revoked);
        return req;
    }

    private static MockHttpServletRequest postReq(LoggedInInfo staff, String uri) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        req.setContextPath("/carlos");
        req.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        return req;
    }

    private static String buildServiceRequestJson(
            EReferralEventCode event,
            String srId,
            ServiceRequest.ServiceRequestStatus srStatus,
            String patientId,
            String hcn) {
        ServiceRequest sr = new ServiceRequest();
        sr.setId(srId);
        sr.setStatus(srStatus);
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        if (patientId != null) {
            sr.setSubject(new Reference("Patient/" + patientId));
        }

        Patient pat = new Patient();
        pat.setId(patientId != null ? patientId : "FAKE-ext-pat");
        if (hcn != null) {
            pat.addIdentifier()
                    .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM)
                    .setValue(hcn);
        }

        Bundle bundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                event,
                "FAKE-mh-" + UUID.randomUUID(),
                "https://hub.example.org/fhir/r4",
                BASE_FHIR_URL,
                sr,
                pat,
                null);
        return EReferralMessageBundleBuilder.encode(bundle);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void unchecked(
            MockHttpServletRequest req, MockHttpServletResponse resp, ThrowingRunnable body) {
        try {
            body.run();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private static void withCaisiEnforced(ThrowingRunnable body) throws Exception {
        CarlosProperties props = CarlosProperties.getInstance();
        String prevProgram = props.getProperty("program");
        String prevShow = props.getProperty("program_domain.show_echart");
        try {
            props.setProperty("program", "true");
            props.setProperty("program_domain.show_echart", "false");
            body.run();
        } finally {
            if (prevProgram == null) {
                props.remove("program");
            } else {
                props.setProperty("program", prevProgram);
            }
            if (prevShow == null) {
                props.remove("program_domain.show_echart");
            } else {
                props.setProperty("program_domain.show_echart", prevShow);
            }
        }
    }
}
