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
package io.github.carlos_emr.carlos.integration.oneid.service;

import com.github.benmanes.caffeine.cache.Ticker;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdJwksCacheService;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdPinnedHttpsTransport;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenExchangeClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidationException;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.net.ssl.SSLContext;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for Ontario ONE ID security hardening: stateless launch nonces, IPv6 /64 rate-limit
 * normalization and audit coalescing, pre-keystore logout token structure validation, JWKS cold
 * failure backoff, PKCS#12 material caching, pending-UAO dual-proof verification, deny-latch
 * enforcement, username masking, and MFA-enrollment local password proof requirements.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("security")
@DisplayName("Ontario ONE ID security hardening")
class OneIdSecurityHardeningUnitTest {

    private static final String DEPLOY = "fake-deploy-hardening";
    private static final Instant NOW = Instant.parse("2026-12-27T19:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static OneIdKeyring sampleKeyring() {
        byte[] k1 = new byte[32];
        byte[] k2 = new byte[32];
        for (int i = 0; i < 32; i++) {
            k1[i] = (byte) (i + 1);
            k2[i] = (byte) (i + 51);
        }
        return new OneIdKeyring(2, Map.of(1, k1, 2, k2));
    }

    private static String b64Url(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static OneIdProfileConfig activeConfig() {
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY);
        cfg.setProfileStatus("ACTIVE");
        cfg.setProfileGeneration(3L);
        cfg.setDirectLoginEnabled(true);
        cfg.setDirectModeGeneration(2L);
        cfg.setStepUpEnabled(true);
        cfg.setStepUpModeGeneration(4L);
        return cfg;
    }

    // ---- OneIdKeyring launch nonces ----

    @Test
    @DisplayName("should mint and verify cluster-shared HMAC launch nonces across retained keys and reject tampered or expired tokens")
    void shouldVerifyLaunchNonce_withRotatedKeyAndRejectInvalidTokens() {
        OneIdKeyring ring = sampleKeyring();
        String token = ring.mintLaunchNonce(DEPLOY, NOW);
        assertThat(ring.verifyLaunchNonce(DEPLOY, token, NOW.plusSeconds(30), Duration.ofMinutes(15))).isTrue();

        // Retained key id 1 remains verifiable after rotating current key to 2.
        OneIdKeyring oldRing = new OneIdKeyring(1, Map.of(1, new byte[]{
                1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
                17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32}));
        String oldToken = oldRing.mintLaunchNonce(DEPLOY, NOW);
        assertThat(ring.verifyLaunchNonce(DEPLOY, oldToken, NOW, Duration.ofMinutes(15))).isTrue();

        // Reject wrong deployment, expired, future skew, unknown key, tampered MAC, and malformed tokens
        assertThat(ring.verifyLaunchNonce("other-deploy", token, NOW, Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, token, NOW.plus(Duration.ofMinutes(16)), Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, token, NOW.minusSeconds(120), Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, token.substring(0, token.length() - 1) + (token.endsWith("0") ? "1" : "0"),
                NOW, Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, "99." + NOW.getEpochSecond() + "." + "a".repeat(24) + "." + "b".repeat(64),
                NOW, Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, "bad.notnum." + "a".repeat(24) + "." + "b".repeat(64),
                NOW, Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, "short", NOW, Duration.ofMinutes(15))).isFalse();
        assertThat(ring.verifyLaunchNonce(DEPLOY, null, NOW, Duration.ofMinutes(15))).isFalse();
        assertThatThrownBy(() -> ring.mintLaunchNonce(" ", NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- OneIdRateLimiter IPv6 /64 normalization, fallback bucket, and audit coalescing ----

    @Test
    @DisplayName("should collapse IPv6 /64 peers into one rate-limit key, never fail open on blank keys, and coalesce audit slots")
    void shouldNormalizeIpv6AndCoalesceAudits_inRateLimiter() {
        String ipv6A = OneIdRateLimiter.hashRateLimitIp("2001:db8:abcd:1234::1");
        String ipv6B = OneIdRateLimiter.hashRateLimitIp("[2001:db8:abcd:1234:ffff:eeee:dddd:cccc]");
        String ipv6OtherPrefix = OneIdRateLimiter.hashRateLimitIp("2001:db8:abcd:5678::1");
        String ipv6Scoped = OneIdRateLimiter.hashRateLimitIp("fe80::1%eth0");
        String ipv4 = OneIdRateLimiter.hashRateLimitIp("198.51.100.10");
        String unknownNull = OneIdRateLimiter.hashRateLimitIp(null);
        String unknownGarbage = OneIdRateLimiter.hashRateLimitIp("not-an-ip");

        assertThat(ipv6A).isEqualTo(ipv6B);
        assertThat(ipv6A).isNotEqualTo(ipv6OtherPrefix);
        assertThat(ipv6Scoped).isEqualTo(OneIdRateLimiter.hashRateLimitIp("fe80::9999"));
        assertThat(ipv4).isNotEqualTo(OneIdRateLimiter.hashRateLimitIp("198.51.100.11"));
        assertThat(unknownNull).isEqualTo(unknownGarbage);

        AtomicLong nanos = new AtomicLong(0L);
        Ticker ticker = nanos::get;
        OneIdRateLimiter limiter = new OneIdRateLimiter(ticker);

        // Blank IP key uses shared fallback bucket instead of failing open
        for (int i = 0; i < OneIdRateLimiter.LAUNCH_PER_IP_PER_MINUTE; i++) {
            assertThat(limiter.tryAcquireLaunch("", null)).isTrue();
        }
        assertThat(limiter.tryAcquireLaunch(null, null)).isFalse();

        // Generic per-minute bucket respects limit and blank fallback
        assertThat(limiter.tryAcquirePerMinute("jwks", " ", 1)).isTrue();
        assertThat(limiter.tryAcquirePerMinute("jwks", "", 1)).isFalse();

        // Audit slot coalesces repeats within 1 minute, then opens after window elapses
        assertThat(limiter.tryAcquireAuditLogSlot("cb_reject", ipv4)).isTrue();
        assertThat(limiter.tryAcquireAuditLogSlot("cb_reject", ipv4)).isFalse();
        nanos.addAndGet(Duration.ofSeconds(61).toNanos());
        assertThat(limiter.tryAcquireAuditLogSlot("cb_reject", ipv4)).isTrue();
    }

    // ---- OneIdTokenValidator.preValidateLogoutTokenStructure ----

    @Test
    @DisplayName("should reject malformed, downgraded, forbidden-header, and wrong-typ logout tokens before keystore access")
    void shouldPreValidateLogoutTokenStructure_beforeKeystoreLoading() {
        OneIdRegistrationProfile jwsProfile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        jwsProfile.setJweMode(OneIdJweMode.NONE);

        // Valid 3-part JWS passes
        String validJws = b64Url("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"logout+jwt\"}") + ".e30.c2ln";
        OneIdTokenValidator.preValidateLogoutTokenStructure(jwsProfile, validJws);

        // Blank / wrong dot count / empty segment / forbidden JOSE header / bad alg / missing kid / wrong typ fail
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(jwsProfile, " "))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(jwsProfile, "a.b.c.d.e"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(jwsProfile, "a..c"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jwsProfile, b64Url("{\"alg\":\"RS256\",\"kid\":\"k1\",\"jku\":\"https://evil\"}") + ".e30.c2ln"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jwsProfile, b64Url("{\"alg\":\"HS256\",\"kid\":\"k1\"}") + ".e30.c2ln"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jwsProfile, b64Url("{\"alg\":\"RS256\"}") + ".e30.c2ln"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jwsProfile, b64Url("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"JWT\"}") + ".e30.c2ln"))
                .isInstanceOf(OneIdTokenValidationException.class);

        // JWE REQUIRED profile rejects 3-part JWS downgrade, bad alg/enc, missing cty=JWT, and accepts valid 5-part JWE
        OneIdRegistrationProfile jweProfile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        jweProfile.setJweMode(OneIdJweMode.REQUIRED);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(jweProfile, validJws))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(jweProfile, "a..c.d.e"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jweProfile, b64Url("{\"alg\":\"dir\",\"enc\":\"A256GCM\",\"cty\":\"JWT\"}") + ".k.iv.ct.tag"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jweProfile, b64Url("{\"alg\":\"RSA-OAEP-256\",\"enc\":\"A128CBC\",\"cty\":\"JWT\"}") + ".k.iv.ct.tag"))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> OneIdTokenValidator.preValidateLogoutTokenStructure(
                jweProfile, b64Url("{\"alg\":\"RSA-OAEP-256\",\"enc\":\"A256GCM\"}") + ".k.iv.ct.tag"))
                .isInstanceOf(OneIdTokenValidationException.class);
        String validJwe = b64Url("{\"alg\":\"RSA-OAEP-256\",\"enc\":\"A256GCM\",\"cty\":\"JWT\"}") + ".k.iv.ct.tag";
        OneIdTokenValidator.preValidateLogoutTokenStructure(jweProfile, validJwe);
    }

    // ---- OneIdJwksCacheService cold-failure backoff ----

    @Test
    @DisplayName("should negative-cache cold JWKS fetch failures for 15 seconds and clear backoff on invalidateAll")
    void shouldBackoffColdJwksFailure_andClearOnInvalidate() {
        OneIdPinnedHttpsTransport transport = mock(OneIdPinnedHttpsTransport.class);
        when(transport.get(anyString(), eq(OneIdPinnedHttpsTransport.Lane.JWKS), any(), any()))
                .thenThrow(new OneIdTokenValidationException(
                        OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE, "connection refused"));

        OneIdJwksCacheService jwksCache = new OneIdJwksCacheService(transport, FIXED_CLOCK);
        OneIdJwksCacheService.CacheKey key = new OneIdJwksCacheService.CacheKey(
                1L, "https://issuer.example.invalid", "https://issuer.example.invalid/jwks");

        assertThatThrownBy(() -> jwksCache.resolveSigningKey(key, "kid-1", null))
                .isInstanceOf(OneIdTokenValidationException.class);
        assertThatThrownBy(() -> jwksCache.resolveSigningKey(key, "kid-1", null))
                .isInstanceOf(OneIdTokenValidationException.class)
                .hasMessageContaining("connection refused");
        verify(transport, times(1)).get(anyString(), eq(OneIdPinnedHttpsTransport.Lane.JWKS), any(), any());

        // invalidateAll clears cold failure backoff
        jwksCache.invalidateAll();
        assertThatThrownBy(() -> jwksCache.resolveSigningKey(key, "kid-1", null))
                .isInstanceOf(OneIdTokenValidationException.class);
        verify(transport, times(2)).get(anyString(), eq(OneIdPinnedHttpsTransport.Lane.JWKS), any(), any());
    }

    // ---- OneIdKeystoreAccess caching & invalidation ----

    private static OneIdKeystoreAccess testKeystoreAccess(Path tempDir) throws Exception {
        Path p12 = tempDir.resolve("oneid-test.p12");
        Process proc = new ProcessBuilder(
                "keytool", "-genkeypair", "-alias", "k1",
                "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=FakeOneIdTest,O=CARLOS",
                "-validity", "365",
                "-storetype", "PKCS12",
                "-keystore", p12.toString(),
                "-storepass", "changeit-test",
                "-keypass", "changeit-test")
                .redirectErrorStream(true)
                .start();
        assertThat(proc.waitFor()).isZero();

        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.resolveValidatedKeystoreFile("oneid-test.p12")).thenReturn(p12.toFile());
        return new OneIdKeystoreAccess(roots, Clock.systemUTC());
    }

    @Test
    @DisplayName("should discard an in-flight JWKS snapshot when the administrator stops publication")
    void shouldReloadPublishedJwks_whenPublicationChangesDuringLoad(@TempDir Path tempDir) throws Exception {
        OneIdKeystoreAccess ksAccess = testKeystoreAccess(tempDir);
        OneIdProfileConfig cfg = activeConfig();
        OneIdRegistrationProfile active = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        active.setPublishClientJwks(true);
        active.setSigningKeystorePath("oneid-test.p12");
        active.setActiveSigningKeyAlias("k1");
        OneIdRegistrationProfile updated = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        updated.setPublishClientJwks(false);

        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, active)))
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, updated)));
        when(loader.decryptSecrets(cfg)).thenAnswer(invocation -> {
            // Simulate the admin commit after reading the old profile but before caching its JWKS.
            ksAccess.invalidateCachedMaterials();
            return new OneIdProfileRuntimeLoader.ProfileSecrets("changeit-test", null, null, null, null, null, null);
        });

        assertThat(ksAccess.getOrLoadPublishedJwksJson(loader)).isPresent();
        assertThat(ksAccess.getOrLoadPublishedJwksJson(loader)).isEmpty();
        assertThat(ksAccess.getOrLoadPublishedJwksJson(loader)).isEmpty();
        verify(loader, times(2)).loadActiveProfile();
    }

    @Test
    @DisplayName("should cache public JWKS, decryption keys, and mTLS SSLContext and reload after invalidation")
    void shouldCacheKeystoreMaterials_andReloadAfterInvalidation(@TempDir Path tempDir) throws Exception {
        OneIdKeystoreAccess ksAccess = testKeystoreAccess(tempDir);
        OneIdProfileConfig cfg = activeConfig();
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        profile.setPublishClientJwks(true);
        profile.setSigningKeystorePath("oneid-test.p12");
        profile.setActiveSigningKeyAlias("k1");
        profile.setJweMode(OneIdJweMode.REQUIRED);
        profile.setDecryptionKeystorePath("oneid-test.p12");
        profile.setActiveDecryptionKeyAlias("k1");
        profile.setOidcMtlsEnabled(true);
        profile.setOidcMtlsKeystorePath("oneid-test.p12");
        profile.setOidcMtlsKeyAlias("k1");

        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        OneIdProfileRuntimeLoader.ProfileSecrets secrets = new OneIdProfileRuntimeLoader.ProfileSecrets(
                "changeit-test", "changeit-test", "changeit-test", "changeit-test", "changeit-test", null, null);
        when(loader.decryptSecrets(cfg)).thenReturn(secrets);

        Optional<String> jwks1 = ksAccess.getOrLoadPublishedJwksJson(loader);
        Optional<String> jwks2 = ksAccess.getOrLoadPublishedJwksJson(loader);
        assertThat(jwks1).isPresent();
        assertThat(jwks1.get()).contains("\"kid\":\"k1\"").doesNotContain("\"d\"");
        assertThat(jwks2).isEqualTo(jwks1);
        verify(loader, times(1)).loadActiveProfile();

        AtomicInteger decryptSupplyCount = new AtomicInteger();
        Map<String, RSAPrivateKey> dec1 = ksAccess.loadCachedDecryptionKeys(DEPLOY, 3L, profile, () -> {
            decryptSupplyCount.incrementAndGet();
            return secrets;
        });
        Map<String, RSAPrivateKey> dec2 = ksAccess.loadCachedDecryptionKeys(DEPLOY, 3L, profile, () -> {
            decryptSupplyCount.incrementAndGet();
            return secrets;
        });
        assertThat(dec1).containsKey("k1");
        assertThat(dec2).isSameAs(dec1);
        assertThat(decryptSupplyCount.get()).isEqualTo(1);

        AtomicInteger mtlsSupplyCount = new AtomicInteger();
        SSLContext ssl1 = ksAccess.loadCachedOidcMtls(DEPLOY, 3L, profile, () -> {
            mtlsSupplyCount.incrementAndGet();
            return secrets;
        });
        SSLContext ssl2 = ksAccess.loadCachedOidcMtls(DEPLOY, 3L, profile, () -> {
            mtlsSupplyCount.incrementAndGet();
            return secrets;
        });
        assertThat(ssl1).isNotNull();
        assertThat(ssl2).isSameAs(ssl1);
        assertThat(mtlsSupplyCount.get()).isEqualTo(1);

        // Explicit invalidation forces reload
        ksAccess.invalidateCachedMaterials();
        ksAccess.getOrLoadPublishedJwksJson(loader);
        verify(loader, times(2)).loadActiveProfile();
    }

    // ---- OneIdLogoutService rate limit, short TransactionTemplate, and coalesced rejection audits ----

    @Test
    @DisplayName("should rate-limit backchannel logout before DB, coalesce rejected-token audits, and run revocation inside TransactionTemplate")
    void shouldRateLimitAndCoalesceAudits_onBackchannelLogout() {
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdTokenCleanupQueueDao cleanupDao = mock(OneIdTokenCleanupQueueDao.class);
        OneIdTokenCleanupService cleanupSvc = mock(OneIdTokenCleanupService.class);
        OneIdAccountLinkService linkSvc = mock(OneIdAccountLinkService.class);
        OneIdTokenValidator validator = mock(OneIdTokenValidator.class);
        OneIdKeystoreAccess ksAccess = mock(OneIdKeystoreAccess.class);
        OneIdFederatedDenyLatch denyLatch = new OneIdFederatedDenyLatch();
        OneIdSecurityAuditService auditSvc = mock(OneIdSecurityAuditService.class);
        SecurityDao securityDao = mock(SecurityDao.class);
        SecurityManager securityManager = mock(SecurityManager.class);
        OneIdRateLimiter limiter = new OneIdRateLimiter();
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenAnswer(inv -> new SimpleTransactionStatus());

        OneIdLogoutService svc = new OneIdLogoutService(
                loader, grantDao, cleanupDao, cleanupSvc, linkSvc, validator, ksAccess, denyLatch,
                auditSvc, securityDao, securityManager, null, null, limiter, txManager, FIXED_CLOCK);

        OneIdProfileConfig cfg = activeConfig();
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        profile.setInboundBackchannelLogoutEnabled(true);
        when(loader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        when(ksAccess.loadCachedDecryptionKeys(anyString(), eq(3L), eq(profile), any())).thenReturn(Map.of());
        when(ksAccess.loadCachedOidcMtls(anyString(), eq(3L), eq(profile), any())).thenReturn(null);

        // Repeated malformed logout tokens from the same IP coalesce audit rows to 1 per minute.
        assertThat(svc.handleBackchannelLogout("bad", "198.51.100.20").httpStatus()).isEqualTo(400);
        assertThat(svc.handleBackchannelLogout("bad", "198.51.100.20").httpStatus()).isEqualTo(400);
        verify(auditSvc, times(1)).record(eq(DEPLOY), eq("ONEID_BACKCHANNEL_LOGOUT_REJECTED"), eq("DENIED"),
                anyString(), any(), any(), any(), eq("198.51.100.20"), any(), anyString());
        verifyNoInteractions(txManager); // Only the audit service needs a transaction for a rejection.

        // Valid token runs revocation inside short TransactionTemplate
        String validJws = b64Url("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"logout+jwt\"}") + ".e30.c2ln";
        byte[] sid = OneIdExactBytes.toUtf8Bytes("sid-tx-1");
        when(validator.verifyLogoutTokenClaims(eq(profile), eq(3L), eq(validJws), any(), any()))
                .thenReturn(new OneIdVerifiedLogoutToken(
                        OneIdExactBytes.toUtf8Bytes(profile.getIssuer()), null, sid, "jti-1", NOW, NOW.plusSeconds(300)));
        when(grantDao.findActiveByBrokerSid(cfg.getDeploymentId(), sid)).thenReturn(List.of());
        assertThat(svc.handleBackchannelLogout(validJws, "198.51.100.21").httpStatus()).isEqualTo(200);
        verify(txManager).commit(any(TransactionStatus.class));

        // Exhaust per-IP backchannel logout quota (60/min) -> 429 before calling loadActiveProfile
        OneIdRateLimiter tightLimiter = mock(OneIdRateLimiter.class);
        when(tightLimiter.tryAcquirePerMinute(eq("bcl"), anyString(),
                eq(OneIdRateLimiter.BACKCHANNEL_LOGOUT_PER_IP_PER_MINUTE))).thenReturn(false);
        OneIdProfileRuntimeLoader freshLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdLogoutService throttledSvc = new OneIdLogoutService(
                freshLoader, grantDao, cleanupDao, cleanupSvc, linkSvc, validator, ksAccess, denyLatch,
                auditSvc, securityDao, securityManager, null, null, tightLimiter, txManager, FIXED_CLOCK);
        OneIdLogoutService.BackchannelLogoutOutcome out429 = throttledSvc.handleBackchannelLogout(validJws, "198.51.100.22");
        assertThat(out429.httpStatus()).isEqualTo(429);
        assertThat(out429.errorCode()).isEqualTo("rate_limited");
        verifyNoInteractions(freshLoader);
    }

    // ---- OneIdStepUpService.verifyPendingUaoGrant & deny-latch ----

    @Test
    @DisplayName("should verify PENDING_UAO step-up grant with dual proof cookie, live link/epoch, and deny-latch")
    void shouldVerifyPendingUaoStepUpGrant_andEnforceDenyLatch() {
        OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
        OneIdSecurityEpochDao epochDao = mock(OneIdSecurityEpochDao.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdTokenCleanupQueueDao cleanupDao = mock(OneIdTokenCleanupQueueDao.class);
        OneIdTokenCleanupService cleanupSvc = mock(OneIdTokenCleanupService.class);
        OneIdUaoService uaoSvc = mock(OneIdUaoService.class);
        OneIdSecurityAuditService auditSvc = mock(OneIdSecurityAuditService.class);
        SecurityInfoManager secInfo = mock(SecurityInfoManager.class);
        OneIdFederatedDenyLatch denyLatch = new OneIdFederatedDenyLatch();

        OneIdStepUpService stepUp = new OneIdStepUpService(
                linkDao, epochDao, grantDao, cleanupDao, cleanupSvc, uaoSvc, null, auditSvc, secInfo, denyLatch, FIXED_CLOCK);

        OneIdProfileConfig cfg = activeConfig();
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        String rawHandle = "a".repeat(64);
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        String cookieVal = "b".repeat(64);
        String cookieSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(cookieVal));

        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(55L);
        grant.setDeploymentId(cfg.getDeploymentId());
        grant.setGrantHandleSha256(handleSha);
        grant.setAssuranceCookieSha256(cookieSha);
        grant.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        grant.setFlowMode(OneIdStepUpService.FLOW_MODE_STEP_UP);
        grant.setModeGeneration(cfg.getStepUpModeGeneration());
        grant.setProfileGeneration(cfg.getProfileGeneration());
        grant.setSecurityNo(42);
        grant.setExpectedProviderNo("999998");
        grant.setLinkGeneration(5L);
        grant.setAccountGeneration(7L);
        grant.setIdleExpiresAt(NOW.plusSeconds(600));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        grant.setBrokerExpiresAt(NOW.plusSeconds(3600));
        when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(grant));

        OneIdAccountLink link = new OneIdAccountLink();
        link.setExpectedProviderNo("999998");
        link.setLinkGeneration(5L);
        when(linkDao.findByDeploymentAndSecurityNo(cfg.getDeploymentId(), 42)).thenReturn(Optional.of(link));
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setAccountGeneration(7L);
        when(epochDao.findBySecurityNo(42)).thenReturn(Optional.of(epoch));

        Security sec = new Security();
        sec.setSecurityNo(42);
        sec.setProviderNo("999998");
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        req.getSession(true).setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, rawHandle);
        req.getSession(false).setAttribute(SessionConstants.LOGGED_IN_SECURITY, sec);
        req.getSession(false).setAttribute("user", "999998");
        req.setCookies(new Cookie(OneIdAssuranceCookie.cookieName(DEPLOY), cookieVal));

        // Valid PENDING_UAO grant with matching cookie and live generations passes
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).contains(grant);

        // Null args / missing session / missing handle / missing grant fail closed
        assertThat(stepUp.verifyPendingUaoGrant(null, cfg, profile)).isEmpty();
        assertThat(stepUp.verifyPendingUaoGrant(req, null, profile)).isEmpty();
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, null)).isEmpty();
        assertThat(stepUp.verifyPendingUaoGrant(new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect"), cfg, profile))
                .isEmpty();
        MockHttpServletRequest blankHandleReq = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        blankHandleReq.getSession(true).setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, " ");
        assertThat(stepUp.verifyPendingUaoGrant(blankHandleReq, cfg, profile)).isEmpty();
        MockHttpServletRequest missingGrantReq = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        missingGrantReq.getSession(true).setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, "z".repeat(64));
        assertThat(stepUp.verifyPendingUaoGrant(missingGrantReq, cfg, profile)).isEmpty();

        // Missing cookie and wrong assurance cookie fail
        MockHttpServletRequest noCookieReq = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        noCookieReq.setSession(req.getSession(false));
        assertThat(stepUp.verifyPendingUaoGrant(noCookieReq, cfg, profile)).isEmpty();

        MockHttpServletRequest badCookieReq = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        badCookieReq.setSession(req.getSession(false));
        badCookieReq.setCookies(new Cookie(OneIdAssuranceCookie.cookieName(DEPLOY), "c".repeat(64)));
        assertThat(stepUp.verifyPendingUaoGrant(badCookieReq, cfg, profile)).isEmpty();

        // Wrong status, flowMode, deployment, disabled stepUp, stale mode/profile gen, expired, mismatched user, stale link/epoch
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        grant.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);

        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        grant.setFlowMode(OneIdStepUpService.FLOW_MODE_STEP_UP);

        cfg.setStepUpEnabled(false);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        cfg.setStepUpEnabled(true);

        grant.setModeGeneration(999L);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        grant.setModeGeneration(cfg.getStepUpModeGeneration());

        grant.setIdleExpiresAt(NOW.minusSeconds(1));
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        grant.setIdleExpiresAt(NOW.plusSeconds(600));

        req.getSession(false).setAttribute("user", "different-provider");
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        req.getSession(false).setAttribute("user", "999998");

        link.setLinkGeneration(99L);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        link.setLinkGeneration(5L);

        epoch.setAccountGeneration(99L);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
        epoch.setAccountGeneration(7L);

        // Security-level deny latch fails
        denyLatch.denySecurityNo(42, false);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();

        // Grant-handle deny latch fails immediately
        denyLatch.denyGrantHandle(handleSha, false);
        assertThat(stepUp.verifyPendingUaoGrant(req, cfg, profile)).isEmpty();
    }

    @Test
    @DisplayName("should invalidate local keystore and bootstrap caches when updating ONE ID mode switches")
    void shouldInvalidateLocalCaches_whenUpdatingModeSwitches() {
        io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao cfgDao =
                mock(io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdTokenCleanupQueueDao cleanupDao = mock(OneIdTokenCleanupQueueDao.class);
        OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator validator =
                mock(io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator.class);
        io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier schemaVerifier =
                mock(io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier.class);
        OneIdKeystoreAccess ksAccess = mock(OneIdKeystoreAccess.class);
        OneIdSecurityAuditService auditSvc = mock(OneIdSecurityAuditService.class);
        OneIdProfileConfigService.StrictAuditWriter strictAudit = mock(OneIdProfileConfigService.StrictAuditWriter.class);

        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOY);
        when(loader.getTrustRoots()).thenReturn(roots);
        when(loader.isOntarioRuntimeUnblocked()).thenReturn(true);

        OneIdProfileConfig cfg = activeConfig();
        cfg.setGatewayEnabled(true);
        cfg.setGatewayModeGeneration(1L);
        cfg.setConfigVersion(5L);
        when(cfgDao.findByDeploymentIdForUpdate(cfg.getDeploymentId())).thenReturn(Optional.of(cfg));
        when(auditSvc.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn("ONEID-REF");

        OneIdProfileConfigService service = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupDao, linkDao, loader, validator, schemaVerifier, ksAccess,
                auditSvc, strictAudit, FIXED_CLOCK);

        // Disabling direct, stepUp, and gateway revokes grants, clears access tokens, queues cleanup, and invalidates caches
        TransactionSynchronizationManager.initSynchronization();
        try {
            var outcome = service.updateModeSwitches(false, false, false, 42, "999998", "127.0.0.1");
            assertThat(outcome.success()).isTrue();
            verify(ksAccess, never()).invalidateCachedMaterials();
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertThat(cfg.isDirectLoginEnabled()).isFalse();
        assertThat(cfg.isStepUpEnabled()).isFalse();
        assertThat(cfg.isGatewayEnabled()).isFalse();
        verify(grantDao).revokeAllNonRevokedByDeployment(cfg.getDeploymentId(), NOW);
        verify(grantDao).clearAccessTokensByDeployment(cfg.getDeploymentId(), NOW);
        verify(cleanupDao).transitionHeldToPendingByDeployment(cfg.getDeploymentId(), NOW);
        verify(ksAccess).invalidateCachedMaterials();
    }

    // ---- OneIdDirectLoginService: verifyPendingUaoGrant, maskUserName, mfaEnrollment localPassword ----

    @Test
    @DisplayName("should mask usernames, verify PENDING_UAO direct grant, and require local password during MFA enrollment")
    void shouldMaskUserNameVerifyPendingDirectGrant_andRequireLocalPasswordOnMfaEnrollment() throws Exception {
        assertThat(OneIdDirectLoginService.maskUserName(null)).isEmpty();
        assertThat(OneIdDirectLoginService.maskUserName("ab")).isEqualTo("**");
        assertThat(OneIdDirectLoginService.maskUserName("jdoe")).isEqualTo("j***e");

        OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
        OneIdSecurityEpochDao epochDao = mock(OneIdSecurityEpochDao.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdTokenCleanupQueueDao cleanupDao = mock(OneIdTokenCleanupQueueDao.class);
        OneIdTokenCleanupService cleanupSvc = mock(OneIdTokenCleanupService.class);
        OneIdUaoService uaoSvc = mock(OneIdUaoService.class);
        OneIdRateLimiter limiter = new OneIdRateLimiter();
        OneIdSecurityAuditService auditSvc = mock(OneIdSecurityAuditService.class);
        SecurityDao securityDao = mock(SecurityDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        SecUserRoleDao roleDao = mock(SecUserRoleDao.class);
        SecurityManager securityManager = mock(SecurityManager.class);
        SecurityInfoManager secInfo = mock(SecurityInfoManager.class);
        MfaManager mfaManager = mock(MfaManager.class);
        PrimarySessionCompletionService completionSvc = mock(PrimarySessionCompletionService.class);
        AccountAccessRevocationService revocationSvc = mock(AccountAccessRevocationService.class);

        OneIdDirectLoginService directSvc = new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupDao, cleanupSvc, uaoSvc, limiter, auditSvc,
                securityDao, providerDao, roleDao, securityManager, secInfo, mfaManager,
                completionSvc, revocationSvc, mock(OneIdDirectLoginService.StrictAuditWriter.class),
                () -> false, FIXED_CLOCK);

        OneIdProfileConfig cfg = activeConfig();
        String rawHandle = "d".repeat(64);
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));

        OneIdBrowserGrant pendingUao = new OneIdBrowserGrant();
        pendingUao.setId(88L);
        pendingUao.setDeploymentId(cfg.getDeploymentId());
        pendingUao.setGrantHandleSha256(handleSha);
        pendingUao.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        pendingUao.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_UAO);
        pendingUao.setProfileGeneration(cfg.getProfileGeneration());
        pendingUao.setModeGeneration(cfg.getDirectModeGeneration());
        pendingUao.setSecurityNo(99);
        pendingUao.setExpectedProviderNo("999901");
        pendingUao.setLinkGeneration(2L);
        pendingUao.setAccountGeneration(3L);
        pendingUao.setIdleExpiresAt(NOW.plusSeconds(600));
        pendingUao.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        pendingUao.setBrokerExpiresAt(NOW.plusSeconds(3600));
        when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(pendingUao));

        OneIdAccountLink link = new OneIdAccountLink();
        link.setExpectedProviderNo("999901");
        link.setLinkGeneration(2L);
        when(linkDao.findByDeploymentAndSecurityNo(cfg.getDeploymentId(), 99)).thenReturn(Optional.of(link));
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setAccountGeneration(3L);
        when(epochDao.findBySecurityNo(99)).thenReturn(Optional.of(epoch));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/uaoSelect");
        req.getSession(true).setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, rawHandle);

        assertThat(directSvc.verifyPendingUaoGrant(req, cfg)).contains(pendingUao);

        // Stale account generation rejected
        epoch.setAccountGeneration(4L);
        assertThat(directSvc.verifyPendingUaoGrant(req, cfg)).isEmpty();
        epoch.setAccountGeneration(3L);

        // inspectPendingChallenge masks username and requires localPassword when MFA enrollment is needed (no forced reset)
        pendingUao.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
        Security sec = new Security();
        sec.setSecurityNo(99);
        sec.setUserName("clinician1");
        sec.setProviderNo("999901");
        sec.setUsingMfa(Boolean.TRUE);
        sec.setForcePasswordReset(Boolean.FALSE);
        when(securityDao.find(99)).thenReturn(sec);
        when(mfaManager.getMfaSecret(sec)).thenReturn(null);
        when(mfaManager.getQRCodeImageData(eq(99), anyString())).thenReturn("data:image/png;base64,abc");

        try (MockedStatic<MfaManager> mfaStatic = mockStatic(MfaManager.class)) {
            mfaStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            OneIdDirectLoginService.ChallengeViewState view = directSvc.inspectPendingChallenge(
                    req, cfg, OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST), "127.0.0.1");
            assertThat(view.valid()).isTrue();
            assertThat(view.maskedUserName()).isEqualTo("c***1");
            assertThat(view.requiresMfaEnrollment()).isTrue();
            assertThat(view.requiresLocalPassword()).isTrue();
        }
    }

    // ---- OneIdUaoService.bindSelectedUao status guard ----

    @Test
    @DisplayName("should reject invalid grant statuses in OneIdUaoService.bindSelectedUao")
    void shouldRejectInvalidGrantStatus_inBindSelectedUao() {
        OneIdUaoAuthorityDao uaoDao = mock(OneIdUaoAuthorityDao.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdSecurityAuditService auditSvc = mock(OneIdSecurityAuditService.class);
        OneIdUaoService uaoService = new OneIdUaoService(uaoDao, grantDao, null, auditSvc, FIXED_CLOCK);

        OneIdProfileConfig cfg = activeConfig();
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        profile.setAuthorityMode(OneIdAuthorityMode.LOCAL_AUTHORIZATION);

        OneIdBrowserGrant revoked = new OneIdBrowserGrant();
        revoked.setStatus("REVOKED");
        assertThatThrownBy(() -> uaoService.bindSelectedUao(revoked, profile, cfg, "org-1", "999998", false, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class);

        OneIdBrowserGrant active = new OneIdBrowserGrant();
        active.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        assertThatThrownBy(() -> uaoService.bindSelectedUao(active, profile, cfg, "org-1", "999998", false, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class);

        OneIdBrowserGrant pending = new OneIdBrowserGrant();
        pending.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        assertThatThrownBy(() -> uaoService.bindSelectedUao(pending, profile, cfg, "org-1", "999998", true, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class);
    }

    // ---- OneIdAuthorizationFlowService non-Ontario short-circuit and audit coalescing ----

    @Test
    @DisplayName("should short-circuit non-Ontario requests before rate limiting and coalesce callback rejection audit rows")
    void shouldShortCircuitNonOntarioAndCoalesceRejections_inAuthorizationFlowService() {
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        OneIdAuthAttemptDao attemptDao = mock(OneIdAuthAttemptDao.class);
        OneIdRateLimiter limiter = new OneIdRateLimiter();
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(sampleKeyring());
        OneIdKeystoreAccess ksAccess = mock(OneIdKeystoreAccess.class);
        OneIdTokenExchangeClient exchangeClient = mock(OneIdTokenExchangeClient.class);
        OneIdTokenValidator tokenValidator = mock(OneIdTokenValidator.class);
        OneIdTokenCleanupService cleanupSvc = mock(OneIdTokenCleanupService.class);
        OneIdDirectLoginService directSvc = mock(OneIdDirectLoginService.class);
        OneIdStepUpService stepUpSvc = mock(OneIdStepUpService.class);
        OneIdSecurityAuditService auditSvc = mock(OneIdSecurityAuditService.class);

        OneIdAuthorizationFlowService flowSvc = new OneIdAuthorizationFlowService(
                loader, attemptDao, limiter, cipher, ksAccess, exchangeClient, tokenValidator,
                cleanupSvc, directSvc, stepUpSvc, auditSvc, FIXED_CLOCK);

        // Non-Ontario short-circuits launch, callback, and continuation without hitting loadActiveProfile
        when(loader.getAvailability()).thenReturn(new OneIdFeatureAvailability(() -> "BC"));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/oneId/callback");
        req.setContextPath("/carlos");
        assertThat(flowSvc.launchAuthorization(
                req, new MockHttpServletResponse(), OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN,
                null, null, OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, "198.51.100.30").reasonCode())
                .isEqualTo("ONEID_UNAVAILABLE");
        var unavailable = flowSvc.handleCallback(req, new MockHttpServletResponse(), "198.51.100.30");
        assertThat(unavailable.reasonCode()).isEqualTo("ONEID_UNAVAILABLE");
        assertThat(unavailable.supportRef()).isNull();
        assertThat(unavailable.redirectPath()).doesNotContain("ref=");
        assertThat(flowSvc.handleFormPostContinuation(req, new MockHttpServletResponse(), "a".repeat(64), "198.51.100.30").reasonCode())
                .isEqualTo("ONEID_UNAVAILABLE");
        verify(loader, never()).loadActiveProfile();

        // Repeated unauthenticated continuation rejections from same IP coalesce audit writes to 1/min
        when(loader.getAvailability()).thenReturn(new OneIdFeatureAvailability(() -> "ON"));
        OneIdProfileConfig cfg = activeConfig();
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY, OneIdEnvironment.PST);
        when(loader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        when(auditSvc.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-0123456789ABCDEF");

        var recorded = flowSvc.handleFormPostContinuation(req, new MockHttpServletResponse(), "bad", "198.51.100.31");
        assertThat(recorded.reasonCode()).isEqualTo("INVALID_CONTINUATION_TOKEN");
        assertThat(recorded.supportRef()).isEqualTo("ONEID-0123456789ABCDEF");
        assertThat(recorded.redirectPath()).contains("&ref=" + recorded.supportRef());
        var coalesced = flowSvc.handleFormPostContinuation(req, new MockHttpServletResponse(), "bad", "198.51.100.31");
        assertThat(coalesced.reasonCode()).isEqualTo("INVALID_CONTINUATION_TOKEN");
        assertThat(coalesced.supportRef()).isNull();
        assertThat(coalesced.redirectPath()).doesNotContain("ref=");
        verify(auditSvc, times(1)).record(eq(DEPLOY), eq("ONEID_CALLBACK_REJECTED"), eq("DENIED"),
                eq("INVALID_CONTINUATION_TOKEN"), any(), any(), any(), eq("198.51.100.31"), any(), anyString());

        // A follow-up launch also reports a reference only for the first recorded refusal.
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOY);
        when(loader.getTrustRoots()).thenReturn(roots);
        String ip = "198.51.100.32";
        String rateKey = OneIdRateLimiter.hashRateLimitIp(ip);
        for (int i = 0; i < OneIdRateLimiter.LAUNCH_PER_IP_PER_MINUTE; i++) {
            assertThat(limiter.tryAcquireLaunch(rateKey, null)).isTrue();
        }
        var first = flowSvc.launchAuthorization(req, new MockHttpServletResponse(),
                OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN, null, null,
                OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, ip);
        var repeated = flowSvc.launchAuthorization(req, new MockHttpServletResponse(),
                OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN, null, null,
                OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, ip);
        assertThat(first.reasonCode()).isEqualTo("RATE_LIMITED");
        assertThat(first.supportRef()).isEqualTo("ONEID-0123456789ABCDEF");
        assertThat(repeated.reasonCode()).isEqualTo("RATE_LIMITED");
        assertThat(repeated.supportRef()).isNull();
    }
}
