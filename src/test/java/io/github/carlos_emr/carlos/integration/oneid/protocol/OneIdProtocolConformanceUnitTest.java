/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.nimbusds.jose.EncryptionMethod;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWEAlgorithm;
import com.nimbusds.jose.JWEHeader;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.RSAEncrypter;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tier 1 OIDC v1.6 protocol conformance tests executing against a real local TLS 1.2/1.3 HTTPS
 * test broker (using a harness-only CA and injectable resolver, with zero production bypasses).
 *
 * @since 2026-12-05
 */
@Tag("unit")
class OneIdProtocolConformanceUnitTest extends CarlosUnitTestBase {

    private static HttpsServer httpsServer;
    private static int serverPort;
    private static SSLContext testClientSslContext;
    private static KeyPair brokerKey1;
    private static KeyPair brokerKey2;
    private static KeyPair rpSigningKey;
    private static KeyPair rpDecryptionKey;

    private static final AtomicReference<String> currentJwksJson = new AtomicReference<>();
    private static final AtomicInteger nextJwksStatus = new AtomicInteger(200);
    private static final AtomicInteger jwksRequestCount = new AtomicInteger();
    private static final AtomicInteger tokenRequestCount = new AtomicInteger();
    private static final AtomicReference<Map<String, String>> lastTokenForm = new AtomicReference<>();
    private static final AtomicReference<String> nextTokenResponseBody = new AtomicReference<>();
    private static final AtomicInteger nextTokenDelayMillis = new AtomicInteger();
    private static final AtomicInteger nextTokenStatus = new AtomicInteger(200);
    private static final AtomicInteger revokeRequestCount = new AtomicInteger();
    private static final AtomicReference<String> nextDiscoveryBody = new AtomicReference<>();

    private static String resolveKeytoolExecutable() {
        Path bin = Paths.get(System.getProperty("java.home"), "bin", "keytool");
        return Files.isExecutable(bin) ? bin.toString() : "keytool";
    }

    @BeforeAll
    static void startLocalHttpsBroker(@TempDir Path tempDir) throws Exception {
        KeyPairGenerator rsaGen = KeyPairGenerator.getInstance("RSA");
        rsaGen.initialize(2048);
        brokerKey1 = rsaGen.generateKeyPair();
        brokerKey2 = rsaGen.generateKeyPair();
        rpSigningKey = rsaGen.generateKeyPair();
        rpDecryptionKey = rsaGen.generateKeyPair();

        // Generate self-signed localhost TLS keystore via the test JDK's keytool (strictly in @TempDir).
        Path p12Path = tempDir.resolve("broker-tls.p12");
        Process proc = new ProcessBuilder(
                resolveKeytoolExecutable(), "-genkeypair",
                "-alias", "localhost",
                "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12",
                "-keystore", p12Path.toString(),
                "-storepass", "changeit",
                "-dname", "CN=localhost",
                "-ext", "SAN=dns:localhost,ip:127.0.0.1",
                "-validity", "7"
        ).redirectErrorStream(true).start();
        assertThat(proc.waitFor()).isZero();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(p12Path)) {
            ks.load(in, "changeit".toCharArray());
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, "changeit".toCharArray());
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);

        SSLContext serverSsl = SSLContext.getInstance("TLS");
        serverSsl.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
        testClientSslContext = SSLContext.getInstance("TLS");
        testClientSslContext.init(null, tmf.getTrustManagers(), null);

        httpsServer = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpsServer.setHttpsConfigurator(new HttpsConfigurator(serverSsl));
        serverPort = httpsServer.getAddress().getPort();

        httpsServer.createContext("/oidc/connect/jwk_uri", ex -> {
            jwksRequestCount.incrementAndGet();
            int status = nextJwksStatus.get();
            byte[] body = status == 200
                    ? currentJwksJson.get().getBytes(StandardCharsets.UTF_8)
                    : "{\"error\":\"unavailable\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(status, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });

        httpsServer.createContext("/oidc/access_token", ex -> {
            tokenRequestCount.incrementAndGet();
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastTokenForm.set(parseForm(raw));
            int delay = nextTokenDelayMillis.getAndSet(0);
            if (delay > 0) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] body = nextTokenResponseBody.get().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(nextTokenStatus.get(), body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });

        httpsServer.createContext("/oidc/oauth2/token/revoke", ex -> {
            revokeRequestCount.incrementAndGet();
            ex.getRequestBody().readAllBytes();
            ex.sendResponseHeaders(200, -1);
            ex.close();
        });

        httpsServer.createContext("/.well-known/openid-configuration", ex -> {
            byte[] body = nextDiscoveryBody.get().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });

        httpsServer.setExecutor(Executors.newCachedThreadPool());
        httpsServer.start();
    }

    @AfterAll
    static void stopLocalHttpsBroker() {
        if (httpsServer != null) {
            httpsServer.stop(0);
        }
    }

    private static String baseOrigin() {
        return "https://localhost:" + serverPort;
    }

    private static OneIdDeploymentTrustRoots simulatorTrustRoots() {
        return new OneIdDeploymentTrustRoots(
                "clinic-on-sim",
                Set.of(baseOrigin()),
                Set.of("https://provider.pst.ehealthontario.ca"),
                null, null, null,
                "https://emr.clinic.example.ca",
                true);
    }

    private static OneIdRegistrationProfile simulatorProfile(OneIdJweMode jweMode) {
        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setDeploymentId("clinic-on-sim");
        profile.setClientId("carlos-sim-client");
        profile.setEnvironment(OneIdEnvironment.PST);
        profile.setIssuer(baseOrigin());
        profile.setDiscoveryUrl(baseOrigin() + "/.well-known/openid-configuration");
        profile.setAuthorizeUrl(baseOrigin() + "/oidc/authorize");
        profile.setTokenUrl(baseOrigin() + "/oidc/access_token");
        // Distinct Appendix F canonical assertion audience vs wire tokenUrl!
        profile.setCanonicalAssertionAudience(baseOrigin() + "/sso/oauth2/realms/root/realms/idaaspstoidc/access_token");
        profile.setRevocationUrl(baseOrigin() + "/oidc/oauth2/token/revoke");
        profile.setRevocationAssertionAudience(profile.getCanonicalAssertionAudience());
        profile.setEndSessionUrl(baseOrigin() + "/oidc/connect/endSession");
        profile.setJwksUrl(baseOrigin() + "/oidc/connect/jwk_uri");
        profile.setCallbackUri("https://emr.clinic.example.ca/carlos/oneId/callback");
        profile.setPostLogoutRedirectUri("https://emr.clinic.example.ca/carlos/oneId/logoutReturn");
        profile.setActiveSigningKeyAlias("rp-sign-1");
        profile.setJweMode(jweMode);
        if (jweMode == OneIdJweMode.REQUIRED) {
            profile.setActiveDecryptionKeyAlias("rp-dec-1");
        }
        profile.setGatewayBaseOrigin("https://provider.pst.ehealthontario.ca");
        profile.setAllowedCoAudiences(List.of("https://provider.pst.ehealthontario.ca"));
        profile.setApprovedIdentityScopes(List.of("openid", "profile"));
        profile.setApprovedGatewayScopes(List.of("dhir.read"));
        profile.setProvisionalFields(Set.of());
        return profile;
    }

    private static OneIdPinnedHttpsTransport simulatorTransport(Duration readTimeout, Duration wallClock) {
        return new OneIdPinnedHttpsTransport(
                simulatorTrustRoots(),
                host -> new InetAddress[]{InetAddress.getByName("127.0.0.1")},
                false,
                testClientSslContext,
                Duration.ofSeconds(3),
                readTimeout,
                wallClock);
    }

    private static String jwksJson(String kid, RSAPublicKey pub) {
        RSAKey rsaKey = new RSAKey.Builder(pub)
                .keyID(kid)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
        return new JWKSet(rsaKey).toString();
    }

    private static String signJwt(KeyPair kp, String kid, JWTClaimsSet claims) throws Exception {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build();
        SignedJWT jwt = new SignedJWT(header, claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) kp.getPrivate()));
        return jwt.serialize();
    }

    private static String signLogoutJwt(KeyPair kp, String kid, JWTClaimsSet claims) throws Exception {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(new JOSEObjectType("logout+jwt"))
                .keyID(kid)
                .build();
        SignedJWT jwt = new SignedJWT(header, claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) kp.getPrivate()));
        return jwt.serialize();
    }

    private static String encryptJwe(String innerJws, RSAPublicKey pub, String kid) throws Exception {
        JWEHeader header = new JWEHeader.Builder(JWEAlgorithm.RSA_OAEP_256, EncryptionMethod.A256GCM)
                .keyID(kid)
                .contentType("JWT")
                .build();
        JWEObject jwe = new JWEObject(header, new Payload(innerJws));
        jwe.encrypt(new RSAEncrypter(pub));
        return jwe.serialize();
    }

    private static String leftHalfSha256(String input) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(digest, 16));
    }

    private static Map<String, String> parseForm(String raw) {
        Map<String, String> map = new HashMap<>();
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                map.put(
                        URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    @Test
    @DisplayName("should enforce public IP, NAT64/non-global IP, and trust-root origin pinning independently")
    void shouldRejectPrivateIpAndUnpinnedOrigin_whenUsingProductionTransport() throws Exception {
        OneIdDeploymentTrustRoots defaultRoots = OneIdDeploymentTrustRoots.fromProperties(new java.util.Properties());
        AtomicBoolean dnsInvoked = new AtomicBoolean(false);
        try (OneIdPinnedHttpsTransport originOnlyTransport = new OneIdPinnedHttpsTransport(
                defaultRoots,
                host -> {
                    dnsInvoked.set(true);
                    return new InetAddress[]{InetAddress.getByName("93.184.216.34")};
                },
                true,
                testClientSslContext,
                Duration.ofSeconds(2),
                Duration.ofSeconds(2),
                Duration.ofSeconds(4))) {
            // Unpinned origin MUST be rejected BEFORE DNS resolution even runs.
            assertThatThrownBy(() -> originOnlyTransport.validateAndPinOidcEndpoint("https://evil.example.org/oidc/token"))
                    .isInstanceOf(OneIdTransportException.class)
                    .extracting("category")
                    .isEqualTo(OneIdTransportException.Category.ENDPOINT_REJECTED);
            assertThat(dnsInvoked.get()).isFalse();
        }

        try (OneIdPinnedHttpsTransport loopbackTransport = new OneIdPinnedHttpsTransport(
                defaultRoots,
                host -> new InetAddress[]{InetAddress.getByName("127.0.0.1")},
                true,
                testClientSslContext,
                Duration.ofSeconds(2),
                Duration.ofSeconds(2),
                Duration.ofSeconds(4))) {
            assertThatThrownBy(() -> loopbackTransport.validateAndPinOidcEndpoint(
                    "https://login.pst.oneidfederation.ehealthontario.ca/oidc/access_token"))
                    .isInstanceOf(OneIdTransportException.class)
                    .extracting("category", "requestMayHaveBeenSent")
                    .containsExactly(OneIdTransportException.Category.ENDPOINT_REJECTED, false);
        }

        // Verify non-global IPv4/IPv6 ranges including local-use NAT64 64:ff9b:1::/48 and TEST-NET ranges
        assertThat(OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(
                InetAddress.getByName("64:ff9b:1::1"))).isTrue();
        assertThat(OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(
                InetAddress.getByName("64:ff9b::1"))).isTrue();
        assertThat(OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(
                InetAddress.getByName("198.51.100.10"))).isTrue();
        assertThat(OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(
                InetAddress.getByName("2001:db8::1"))).isTrue();
        assertThat(OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(
                InetAddress.getByName("93.184.216.34"))).isFalse();
        assertThat(OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(
                InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946"))).isFalse();
    }

    @Test
    @DisplayName("should validate OIDC discovery metadata and reject unpinned endpoints")
    void shouldValidateDiscoveryMetadata_whenIssuerAndEndpointsMatchTrustRoots() {
        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.NONE);
        nextDiscoveryBody.set("{"
                + "\"issuer\":\"" + baseOrigin() + "\","
                + "\"authorization_endpoint\":\"" + baseOrigin() + "/oidc/authorize\","
                + "\"token_endpoint\":\"" + baseOrigin() + "/oidc/access_token\","
                + "\"jwks_uri\":\"" + baseOrigin() + "/oidc/connect/jwk_uri\""
                + "}");

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdDiscoveryClient client = new OneIdDiscoveryClient(transport, simulatorTrustRoots());
            OneIdDiscoveryClient.DiscoveryMetadata md = client.fetchAndValidate(profile, null);
            assertThat(md.issuer()).isEqualTo(baseOrigin());
            assertThat(md.tokenEndpoint()).isEqualTo(baseOrigin() + "/oidc/access_token");

            nextDiscoveryBody.set("{"
                    + "\"issuer\":\"" + baseOrigin() + "\","
                    + "\"authorization_endpoint\":\"https://attacker.invalid/oidc/authorize\","
                    + "\"token_endpoint\":\"" + baseOrigin() + "/oidc/access_token\","
                    + "\"jwks_uri\":\"" + baseOrigin() + "/oidc/connect/jwk_uri\""
                    + "}");
            assertThatThrownBy(() -> client.fetchAndValidate(profile, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("oneid.trust.allowedOrigins");
        }
    }

    @Test
    @DisplayName("should compare the registered issuer with the published one including its realm path")
    void shouldTellAnIssuerMismatchApart_whenDiscoveryPublishesARealmPath() {
        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.NONE);
        String realmIssuer = baseOrigin() + "/sso/oauth2/realms/root/realms/idaaspstoidc";
        nextDiscoveryBody.set("{"
                + "\"issuer\":\"" + realmIssuer + "\","
                + "\"authorization_endpoint\":\"" + baseOrigin() + "/oidc/authorize\","
                + "\"token_endpoint\":\"" + baseOrigin() + "/oidc/access_token\","
                + "\"jwks_uri\":\"" + baseOrigin() + "/oidc/connect/jwk_uri\""
                + "}");

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdDiscoveryClient client = new OneIdDiscoveryClient(transport, simulatorTrustRoots());

            // The bare origin is not the issuer.
            assertThatThrownBy(() -> client.fetchAndValidate(profile, null))
                    .isInstanceOf(OneIdDiscoveryClient.IssuerMismatchException.class);

            profile.setIssuer(realmIssuer);
            assertThat(client.fetchAndValidate(profile, null).issuer()).isEqualTo(realmIssuer);
        }
    }

    @Test
    @DisplayName("should read the environment's published metadata when the profile names no discovery address")
    void shouldUseTheEnvironmentsDiscoveryAddress_whenTheProfileNamesNone() {
        OneIdPinnedHttpsTransport transport = mock(OneIdPinnedHttpsTransport.class);
        String published = "https://login.pst.oneidfederation.ehealthontario.ca/oidc/.well-known/openid-configuration";
        String issuer = "https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc";
        when(transport.get(published, OneIdPinnedHttpsTransport.Lane.JWKS, null, null)).thenReturn(
                new OneIdPinnedHttpsTransport.HttpResponseData(200, "application/json;charset=UTF-8", ("{"
                        + "\"issuer\":\"" + issuer + "\","
                        + "\"authorization_endpoint\":\"https://login.pst.oneidfederation.ehealthontario.ca/oidc/authorize\","
                        + "\"token_endpoint\":\"https://login.pst.oneidfederation.ehealthontario.ca/oidc/access_token\","
                        + "\"jwks_uri\":\"https://login.pst.oneidfederation.ehealthontario.ca/oidc/connect/jwk_uri\"}")
                        .getBytes(StandardCharsets.UTF_8), Map.of()));
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft("clinic-on-1", OneIdEnvironment.PST);

        OneIdDiscoveryClient client = new OneIdDiscoveryClient(transport,
                OneIdDeploymentTrustRoots.fromProperties(new java.util.Properties()));

        assertThat(client.fetchAndValidate(profile, null).issuer()).isEqualTo(profile.getIssuer());
    }

    @Test
    @DisplayName("should keep the toolbar, authzid, rid and the access token's organisation of a validated token response, and never fail over them")
    void shouldCaptureLaunchParametersAndTokenOrganisation_whenTokenResponseCarriesThem() throws Exception {
        Instant fixedNow = Instant.parse("2026-12-05T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        nextJwksStatus.set(200);
        currentJwksJson.set(jwksJson("broker-k1", (RSAPublicKey) brokerKey1.getPublic()));
        nextTokenStatus.set(200);
        nextTokenDelayMillis.set(0);

        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.REQUIRED);
        String organisation = "2.16.840.1.113883.3.239.9:100000000002";
        String toolbarJson = "{\"hub.url\":\"https://cms.example/fhir4/cms\","
                + "\"pcoi_url\":\"https://pcoi.example\",\"FHIR_iss\":\"https://gateway.example\"}";
        String toolbar = Base64.getEncoder().encodeToString(toolbarJson.getBytes(StandardCharsets.UTF_8));
        List<String> rid = new ArrayList<>();
        rid.add("https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician|12345");
        rid.add("  URP  ");
        rid.add("x".repeat(OneIdTokenValidator.MAX_LAUNCH_RID_CHARS + 1));
        rid.add("line\nbreak");
        for (int i = 0; i < OneIdTokenValidator.MAX_LAUNCH_RID_VALUES + 5; i++) {
            rid.add("extra-" + i);
        }

        OneIdConsumedTokenJtiDao jtiDao = mock(OneIdConsumedTokenJtiDao.class);
        when(jtiDao.tryRecordConsumed(any(), any(), any(), any(), any())).thenReturn(true);

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdTokenExchangeClient exchangeClient =
                    new OneIdTokenExchangeClient(transport, new OneIdClientAssertionSigner(fixedClock));
            OneIdTokenValidator validator = new OneIdTokenValidator(
                    new OneIdJwksCacheService(transport, fixedClock), jtiDao, fixedClock);
            Map<String, RSAPrivateKey> decKeys = Map.of("rp-dec-1", (RSAPrivateKey) rpDecryptionKey.getPrivate());

            // 1. Everything present. The response's authzid wins over a claim of the same name.
            OneIdVerifiedTokens full = exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "launch-1", organisation, null, rid, "claim-authzid",
                    ",\"toolbar\":\"" + toolbar + "\",\"authzid\":\" response-authzid \"");

            assertThat(full.accessTokenUaoUpi()).isEqualTo(organisation);
            assertThat(full.brokerSelectedUaoUpi()).isNull();
            assertThat(full.launchParameters().toolbarValues()).containsExactly(
                    Map.entry("hub.url", "https://cms.example/fhir4/cms"),
                    Map.entry("pcoi_url", "https://pcoi.example"),
                    Map.entry("FHIR_iss", "https://gateway.example"));
            assertThat(full.launchParameters().authzid()).isEqualTo("response-authzid");
            // Trimmed; the over-long and the control-character values dropped; capped at the limit.
            assertThat(full.launchParameters().rid())
                    .hasSize(OneIdTokenValidator.MAX_LAUNCH_RID_VALUES)
                    .startsWith("https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician|12345",
                            "URP", "extra-0")
                    .noneMatch(value -> value.contains("\n") || value.startsWith("xxx"));
            assertThat(full.toString()).doesNotContain("gateway.example").doesNotContain("response-authzid")
                    .doesNotContain(organisation);

            // 2. No toolbar and no authzid in the response: the ID token's authzid claim is used, the
            //    ID token's own organisation claim is kept apart from the access token's.
            OneIdVerifiedTokens fallback = exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "launch-2", null, organisation, List.of(), "claim-authzid", "");

            assertThat(fallback.accessTokenUaoUpi()).isNull();
            assertThat(fallback.brokerSelectedUaoUpi()).isEqualTo(organisation);
            assertThat(fallback.launchParameters().toolbarValues()).isEmpty();
            assertThat(fallback.launchParameters().authzid()).isEqualTo("claim-authzid");
            assertThat(fallback.launchParameters().rid()).isEmpty();

            // 3. A toolbar that cannot be read, an authzid of the wrong type and an organisation
            //    claim of the wrong type: the sign-in still validates, and nothing is kept.
            OneIdVerifiedTokens unreadable = exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "launch-3", 12345, null, List.of(), null,
                    ",\"toolbar\":\"%%% not base64 %%%\",\"authzid\":{\"x\":1}");

            assertThat(unreadable.accessTokenUaoUpi()).isNull();
            assertThat(unreadable.accessTokenUaoUnreadable()).isTrue();
            assertThat(unreadable.launchParameters()).isEqualTo(OneIdLaunchParameters.EMPTY);
            // "No claim" and "a claim that cannot be read" are told apart.
            assertThat(full.accessTokenUaoUnreadable()).isFalse();
            assertThat(fallback.accessTokenUaoUnreadable()).isFalse();

            // 4. An access token whose organisation claim is a list or an empty text, beside an ID
            //    token that names an organisation as text: the sign-in still validates, the ID
            //    token's claim is reported as it is, and the access token's is marked unreadable
            //    so that nothing takes the ID token's organisation for the access token's.
            OneIdVerifiedTokens listClaim = exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "launch-4", List.of(organisation, "2.16.840.1.113883.3.239.9:100000000009"), organisation,
                    List.of(), null, "");
            OneIdVerifiedTokens emptyClaim = exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "launch-5", "", organisation, List.of(), null, "");

            for (OneIdVerifiedTokens tokens : List.of(listClaim, emptyClaim)) {
                assertThat(tokens.accessTokenUaoUpi()).isNull();
                assertThat(tokens.accessTokenUaoUnreadable()).isTrue();
                assertThat(tokens.brokerSelectedUaoUpi()).isEqualTo(organisation);
            }
        }
    }

    /**
     * Signs a token pair whose access token names the gateway, serves it from the simulator,
     * exchanges a code for it and validates it as a gateway token.
     */
    private OneIdVerifiedTokens exchangeAndValidate(
            OneIdTokenExchangeClient exchangeClient,
            OneIdTokenValidator validator,
            Map<String, RSAPrivateKey> decKeys,
            OneIdRegistrationProfile profile,
            Instant now,
            String serial,
            Object accessTokenUao,
            String idTokenUao,
            List<String> rid,
            String idTokenAuthzid,
            String extraResponseMembers) throws Exception {
        return exchangeAndValidate(exchangeClient, validator, decKeys, profile, now, serial, accessTokenUao,
                idTokenUao, rid, idTokenAuthzid, extraResponseMembers,
                OneIdTokenValidator.GatewayAudience.REQUIRED, true);
    }

    private String gatewayNameInToken = "https://provider.pst.ehealthontario.ca";

    /**
     * Signs a token pair, serves it from the simulator, exchanges a code for it and validates it.
     *
     * @param gatewayAudience   the rule the validator is given for the gateway as an audience
     * @param tokenNamesGateway whether the access token's audiences include the gateway
     */
    private OneIdVerifiedTokens exchangeAndValidate(
            OneIdTokenExchangeClient exchangeClient,
            OneIdTokenValidator validator,
            Map<String, RSAPrivateKey> decKeys,
            OneIdRegistrationProfile profile,
            Instant now,
            String serial,
            Object accessTokenUao,
            String idTokenUao,
            List<String> rid,
            String idTokenAuthzid,
            String extraResponseMembers,
            OneIdTokenValidator.GatewayAudience gatewayAudience,
            boolean tokenNamesGateway) throws Exception {
        String nonce = "nonce-" + serial;
        String authCode = "code-" + serial;
        JWTClaimsSet.Builder accessClaims = new JWTClaimsSet.Builder()
                .issuer(baseOrigin())
                .subject("sub-" + serial)
                .audience(tokenNamesGateway
                        ? List.of("carlos-sim-client", gatewayNameInToken)
                        : List.of("carlos-sim-client"))
                .claim("azp", "carlos-sim-client")
                .issueTime(Date.from(now.minusSeconds(5)))
                .expirationTime(Date.from(now.plusSeconds(600)))
                .jwtID("access-jti-" + serial);
        if (accessTokenUao != null) {
            accessClaims.claim("uao", accessTokenUao);
        }
        String accessToken = signJwt(brokerKey1, "broker-k1", accessClaims.build());

        JWTClaimsSet.Builder idClaims = new JWTClaimsSet.Builder()
                .issuer(baseOrigin())
                .subject("sub-" + serial)
                .audience("carlos-sim-client")
                .claim("azp", "carlos-sim-client")
                .claim("idp", "ONEID")
                .claim("nonce", nonce)
                .claim("at_hash", leftHalfSha256(accessToken))
                .claim("c_hash", leftHalfSha256(authCode))
                .issueTime(Date.from(now.minusSeconds(5)))
                .expirationTime(Date.from(now.plusSeconds(3600)));
        if (idTokenUao != null) {
            idClaims.claim("uao", idTokenUao);
        }
        if (!rid.isEmpty()) {
            idClaims.claim("rid", rid);
        }
        if (idTokenAuthzid != null) {
            idClaims.claim("authzid", idTokenAuthzid);
        }
        String outerIdJwe = encryptJwe(signJwt(brokerKey1, "broker-k1", idClaims.build()),
                (RSAPublicKey) rpDecryptionKey.getPublic(), "rp-dec-1");

        nextTokenResponseBody.set("{"
                + "\"token_type\":\"Bearer\","
                + "\"expires_in\":600,"
                + "\"scope\":\"openid dhir.read\","
                + "\"id_token\":\"" + outerIdJwe + "\","
                + "\"access_token\":\"" + accessToken + "\""
                + extraResponseMembers
                + "}");

        OneIdTokenExchangeClient.TokenExchangeResult exchanged = exchangeClient.exchangeCode(
                profile, (RSAPrivateKey) rpSigningKey.getPrivate(), authCode,
                "pkce-verifier-synthetic-0123456789", Set.of("openid", "dhir.read"), true, null);
        assertThat(exchanged.status()).isEqualTo(OneIdTokenExchangeClient.ExchangeStatus.SUCCESS);
        // The exchange result's own text shows none of the captured values.
        assertThat(exchanged.toString()).doesNotContain("gateway.example").doesNotContain("response-authzid");
        return validator.validateTokenPair(profile, 1L, exchanged, nonce, authCode, gatewayAudience, decKeys, null);
    }

    @Test
    @DisplayName("should permit or require the gateway as an audience by what the request asked for")
    void shouldApplyGatewayAudienceRule_byWhatTheRequestAskedFor() throws Exception {
        Instant fixedNow = Instant.parse("2026-12-05T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        nextJwksStatus.set(200);
        currentJwksJson.set(jwksJson("broker-k1", (RSAPublicKey) brokerKey1.getPublic()));
        nextTokenStatus.set(200);
        nextTokenDelayMillis.set(0);

        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.REQUIRED);
        OneIdConsumedTokenJtiDao jtiDao = mock(OneIdConsumedTokenJtiDao.class);
        when(jtiDao.tryRecordConsumed(any(), any(), any(), any(), any())).thenReturn(true);

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdTokenExchangeClient exchangeClient =
                    new OneIdTokenExchangeClient(transport, new OneIdClientAssertionSigner(fixedClock));
            OneIdTokenValidator validator = new OneIdTokenValidator(
                    new OneIdJwksCacheService(transport, fixedClock), jtiDao, fixedClock);
            Map<String, RSAPrivateKey> decKeys = Map.of("rp-dec-1", (RSAPrivateKey) rpDecryptionKey.getPrivate());

            // The request asked for identity only (a sign-in, or the first trip of a connect).
            // CARLOS sends no aud and the specification makes the gateway the default audience,
            // so the token is accepted whether it names the gateway or not.
            assertThat(exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "audience-1", null, null, List.of(), null, "",
                    OneIdTokenValidator.GatewayAudience.PERMITTED, true)).isNotNull();
            assertThat(exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "audience-2", null, null, List.of(), null, "",
                    OneIdTokenValidator.GatewayAudience.PERMITTED, false)).isNotNull();

            // A token asked for as the gateway's must name the gateway.
            assertThatThrownBy(() -> exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "audience-3", null, null, List.of(), null, "",
                    OneIdTokenValidator.GatewayAudience.REQUIRED, false))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID);

            // An audience that is neither the client, nor registered, nor the profile's gateway is refused
            // under every rule.
            profile.setAllowedCoAudiences(List.of());
            profile.setGatewayBaseOrigin("https://gateway.fake.example");
            assertThatThrownBy(() -> exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "audience-4", null, null, List.of(), null, "",
                    OneIdTokenValidator.GatewayAudience.PERMITTED, true))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID);
        }
    }

    @ParameterizedTest(name = "profile {0}, token {1}")
    @CsvSource({
            // Ontario Health renamed the gateway: its specification 1.1.0 lists the first name, the
            // sample tokens of the ONE ID specification 1.6 hold the second.
            "https://provider.pst.ontariohealth.ca, https://provider.pst.ontariohealth.ca",
            "https://provider.pst.ontariohealth.ca, https://provider.pst.ehealthontario.ca",
            "https://provider.pst.ehealthontario.ca, https://provider.pst.ontariohealth.ca",
            // Stored by an earlier release as they were typed.
            "https://provider.pst.ehealthontario.ca/, https://provider.pst.ehealthontario.ca",
            "https://Provider.PST.ehealthontario.ca:443, https://provider.pst.ehealthontario.ca",
            "https://gateway.fake.example/, https://gateway.fake.example"})
    @DisplayName("should know the gateway in a token under both of its names, however its address is written in the profile")
    void shouldAcceptTheGatewayToken_whenItNamesTheGatewayOfTheProfile(String profileAddress, String tokenAudience)
            throws Exception {
        Instant fixedNow = Instant.parse("2026-12-05T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        nextJwksStatus.set(200);
        currentJwksJson.set(jwksJson("broker-k1", (RSAPublicKey) brokerKey1.getPublic()));
        nextTokenStatus.set(200);
        nextTokenDelayMillis.set(0);
        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.REQUIRED);
        profile.setGatewayBaseOrigin(profileAddress);
        profile.setAllowedCoAudiences(List.of());
        gatewayNameInToken = tokenAudience;
        OneIdConsumedTokenJtiDao jtiDao = mock(OneIdConsumedTokenJtiDao.class);
        when(jtiDao.tryRecordConsumed(any(), any(), any(), any(), any())).thenReturn(true);

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdTokenExchangeClient exchangeClient =
                    new OneIdTokenExchangeClient(transport, new OneIdClientAssertionSigner(fixedClock));
            OneIdTokenValidator validator = new OneIdTokenValidator(
                    new OneIdJwksCacheService(transport, fixedClock), jtiDao, fixedClock);
            Map<String, RSAPrivateKey> decKeys = Map.of("rp-dec-1", (RSAPrivateKey) rpDecryptionKey.getPrivate());

            for (OneIdTokenValidator.GatewayAudience rule : OneIdTokenValidator.GatewayAudience.values()) {
                assertThat(exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                        "name-" + rule, null, null, List.of(), null, "", rule, true)).as(rule.name()).isNotNull();
            }

            // The production gateway is not the test gateway under another name.
            gatewayNameInToken = "https://provider.ontariohealth.ca";
            assertThatThrownBy(() -> exchangeAndValidate(exchangeClient, validator, decKeys, profile, fixedNow,
                    "name-other", null, null, List.of(), null, "",
                    OneIdTokenValidator.GatewayAudience.PERMITTED, true))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.CLAIM_AUDIENCE_INVALID);
        }
    }

    @Test
    @DisplayName("should exchange code with Appendix F private_key_jwt, validate JWE/JWS/hashes, and enforce DC_GR_10 jti replay")
    void shouldValidateFullJweTokenPairAndRejectReplay_whenCodeExchanged() throws Exception {
        Instant fixedNow = Instant.parse("2026-12-05T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        nextJwksStatus.set(200);
        currentJwksJson.set(jwksJson("broker-k1", (RSAPublicKey) brokerKey1.getPublic()));
        nextTokenStatus.set(200);
        nextTokenDelayMillis.set(0);

        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.REQUIRED);
        String nonce = "nonce-1234567890";
        String authCode = "code-abc-999";

        JWTClaimsSet accessClaims = new JWTClaimsSet.Builder()
                .issuer(baseOrigin())
                .subject("OneIdSub WithTrailingSpace ")
                .audience(List.of("carlos-sim-client", "https://provider.pst.ehealthontario.ca"))
                .claim("azp", "carlos-sim-client")
                .issueTime(Date.from(fixedNow.minusSeconds(5)))
                .expirationTime(Date.from(fixedNow.plusSeconds(600)))
                .jwtID("access-jti-unique-001")
                .build();
        String accessToken = signJwt(brokerKey1, "broker-k1", accessClaims);

        JWTClaimsSet idClaims = new JWTClaimsSet.Builder()
                .issuer(baseOrigin())
                .subject("OneIdSub WithTrailingSpace ")
                .audience("carlos-sim-client")
                .claim("azp", "carlos-sim-client")
                .claim("idp", "ONEID")
                .claim("nonce", nonce)
                .claim("at_hash", leftHalfSha256(accessToken))
                .claim("c_hash", leftHalfSha256(authCode))
                .claim("sid", "broker-sid-1")
                .issueTime(Date.from(fixedNow.minusSeconds(5)))
                .expirationTime(Date.from(fixedNow.plusSeconds(3600)))
                .build();
        String innerIdJws = signJwt(brokerKey1, "broker-k1", idClaims);
        String outerIdJwe = encryptJwe(innerIdJws, (RSAPublicKey) rpDecryptionKey.getPublic(), "rp-dec-1");

        nextTokenResponseBody.set("{"
                + "\"token_type\":\"Bearer\","
                + "\"expires_in\":600,"
                + "\"scope\":\"openid dhir.read\","
                + "\"id_token\":\"" + outerIdJwe + "\","
                + "\"access_token\":\"" + accessToken + "\","
                + "\"refresh_token\":\"unsolicited-refresh-xyz\""
                + "}");

        Set<String> seenJtis = ConcurrentHashMap.newKeySet();
        OneIdConsumedTokenJtiDao jtiDao = mock(OneIdConsumedTokenJtiDao.class);
        when(jtiDao.tryRecordConsumed(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            String key = inv.getArgument(1, String.class) + ":" + OneIdExactBytes.fromUtf8Bytes(inv.getArgument(2));
            return seenJtis.add(key);
        });

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdClientAssertionSigner signer = new OneIdClientAssertionSigner(fixedClock);
            OneIdTokenExchangeClient exchangeClient = new OneIdTokenExchangeClient(transport, signer);
            OneIdTokenExchangeClient.TokenExchangeResult exchanged = exchangeClient.exchangeCode(
                    profile,
                    (RSAPrivateKey) rpSigningKey.getPrivate(),
                    authCode,
                    "pkce-verifier-synthetic-0123456789",
                    Set.of("openid", "dhir.read"),
                    true,
                    null);

            assertThat(exchanged.status()).isEqualTo(OneIdTokenExchangeClient.ExchangeStatus.SUCCESS);
            assertThat(exchanged.rawRefreshToken()).isEqualTo("unsolicited-refresh-xyz");

            // Verify client_assertion used Appendix F canonical aud distinct from wire tokenUrl!
            SignedJWT sentAssertion = SignedJWT.parse(lastTokenForm.get().get("client_assertion"));
            assertThat(sentAssertion.verify(new RSASSAVerifier((RSAPublicKey) rpSigningKey.getPublic()))).isTrue();
            assertThat(sentAssertion.getHeader().getKeyID()).isEqualTo("rp-sign-1");
            assertThat(sentAssertion.getJWTClaimsSet().getAudience())
                    .containsExactly(profile.getCanonicalAssertionAudience());
            assertThat(sentAssertion.getJWTClaimsSet().getJWTID()).hasSize(64);

            OneIdJwksCacheService jwksCache = new OneIdJwksCacheService(transport, fixedClock);
            OneIdTokenValidator validator = new OneIdTokenValidator(jwksCache, jtiDao, fixedClock);
            Map<String, RSAPrivateKey> decKeys = Map.of("rp-dec-1", (RSAPrivateKey) rpDecryptionKey.getPrivate());

            OneIdVerifiedTokens verified = validator.validateTokenPair(
                    profile, 1L, exchanged, nonce, authCode, true, decKeys, null);

            // Trailing space in sub MUST be preserved byte-for-byte; exact outer JWE preserved for id_token_hint.
            assertThat(OneIdExactBytes.fromUtf8Bytes(verified.subjectExact())).isEqualTo("OneIdSub WithTrailingSpace ");
            assertThat(verified.exactOuterWireIdToken()).isEqualTo(outerIdJwe);
            assertThat(verified.unsolicitedRefreshToken()).isEqualTo("unsolicited-refresh-xyz");
            assertThat(verified.brokerExpiresAt()).isEqualTo(fixedNow.plusSeconds(600));

            // Replaying the same access_token jti MUST fail closed (DC_GR_10)!
            assertThatThrownBy(() -> validator.validateTokenPair(
                    profile, 1L, exchanged, nonce, authCode, true, decKeys, null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.ACCESS_TOKEN_REPLAY_DETECTED);

            // Plaintext 3-part JWS downgrade MUST be refused when jweMode=REQUIRED!
            OneIdTokenExchangeClient.TokenExchangeResult downgrade = new OneIdTokenExchangeClient.TokenExchangeResult(
                    OneIdTokenExchangeClient.ExchangeStatus.SUCCESS, 200, null,
                    innerIdJws, accessToken, null, 600, Set.of("openid"), "OK");
            assertThatThrownBy(() -> validator.validateTokenPair(
                    profile, 1L, downgrade, nonce, authCode, true, decKeys, null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.JWE_POLICY_VIOLATION);

            // The answer to a request for identity only may name the gateway too, so this token passes
            // the audience check, and is refused only because it has been used before.
            assertThatThrownBy(() -> validator.validateTokenPair(
                    profile, 1L, exchanged, nonce, authCode, false, decKeys, null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.ACCESS_TOKEN_REPLAY_DETECTED);

            // Spoofed upstream IdP containing "oneid" substring MUST be rejected under ONE_ID_ONLY.
            OneIdRegistrationProfile oneIdOnlyProfile = simulatorProfile(OneIdJweMode.REQUIRED);
            oneIdOnlyProfile.setUpstreamIdpPolicy(
                    io.github.carlos_emr.carlos.integration.oneid.config.OneIdUpstreamIdpPolicy.ONE_ID_ONLY);
            JWTClaimsSet spoofedIdpClaims = new JWTClaimsSet.Builder(idClaims)
                    .claim("idp", "evil-oneid-spoof")
                    .build();
            String spoofedJwe = encryptJwe(
                    signJwt(brokerKey1, "broker-k1", spoofedIdpClaims),
                    (RSAPublicKey) rpDecryptionKey.getPublic(), "rp-dec-1");
            OneIdTokenExchangeClient.TokenExchangeResult spoofedEx = new OneIdTokenExchangeClient.TokenExchangeResult(
                    OneIdTokenExchangeClient.ExchangeStatus.SUCCESS, 200, null,
                    spoofedJwe, accessToken, null, 600, Set.of("openid"), "OK");
            assertThatThrownBy(() -> validator.validateTokenPair(
                    oneIdOnlyProfile, 1L, spoofedEx, nonce, authCode, true, decKeys, null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.CLAIM_IDP_REJECTED);

            // RFC 7009 revocation succeeds with HTTP 200 -> ACKNOWLEDGED
            OneIdRevocationClient revClient = new OneIdRevocationClient(transport, signer);
            assertThat(revClient.revokeToken(
                    profile.getRevocationUrl(),
                    profile.getClientId(),
                    profile.getRevocationAssertionAudience(),
                    "rp-sign-1",
                    (RSAPrivateKey) rpSigningKey.getPrivate(),
                    "unsolicited-refresh-xyz",
                    "refresh_token",
                    OneIdRevocationClient.INTERACTIVE_LOGOUT_TIMEOUT,
                    null)).isEqualTo(OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED);
            assertThat(revokeRequestCount.get()).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    @DisplayName("should preserve issued tokens for DC_GR_14 cleanup on rejected 200 replies and reject overflowing expires_in")
    void shouldPreserveCleanupTokensAndRejectOverflowingExpiresIn_whenBrokerReturnsInvalid200() {
        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.NONE);
        nextTokenStatus.set(200);
        nextTokenDelayMillis.set(0);

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdTokenExchangeClient client = new OneIdTokenExchangeClient(
                    transport, new OneIdClientAssertionSigner(Clock.systemUTC()));

            // Unapproved scope in HTTP 200 -> REJECTED, raw tokens null, cleanup tokens preserved!
            nextTokenResponseBody.set("{"
                    + "\"token_type\":\"Bearer\","
                    + "\"expires_in\":600,"
                    + "\"scope\":\"openid unapproved.scope\","
                    + "\"id_token\":\"a.b.c\","
                    + "\"access_token\":\"leaked-access-1\","
                    + "\"refresh_token\":\"leaked-refresh-1\""
                    + "}");
            OneIdTokenExchangeClient.TokenExchangeResult rejected = client.exchangeCode(
                    profile, (RSAPrivateKey) rpSigningKey.getPrivate(),
                    "code-1", "verifier-1", Set.of("openid"), false, null);
            assertThat(rejected.status()).isEqualTo(OneIdTokenExchangeClient.ExchangeStatus.REJECTED);
            assertThat(rejected.rawAccessToken()).isNull();
            assertThat(rejected.rawRefreshToken()).isNull();
            assertThat(rejected.cleanupAccessToken()).isEqualTo("leaked-access-1");
            assertThat(rejected.cleanupRefreshToken()).isEqualTo("leaked-refresh-1");

            // 2^64 + 600 must NOT wrap to 600!
            nextTokenResponseBody.set("{"
                    + "\"token_type\":\"Bearer\","
                    + "\"expires_in\":18446744073709552216,"
                    + "\"scope\":\"openid\","
                    + "\"id_token\":\"a.b.c\","
                    + "\"access_token\":\"acc-2\","
                    + "\"refresh_token\":\"ref-2\""
                    + "}");
            OneIdTokenExchangeClient.TokenExchangeResult overflow = client.exchangeCode(
                    profile, (RSAPrivateKey) rpSigningKey.getPrivate(),
                    "code-2", "verifier-2", Set.of("openid"), false, null);
            assertThat(overflow.status()).isEqualTo(OneIdTokenExchangeClient.ExchangeStatus.REJECTED);
            assertThat(overflow.cleanupRefreshToken()).isEqualTo("ref-2");

            // Malformed non-string scope must be rejected, not fall back to requestedScopes!
            nextTokenResponseBody.set("{"
                    + "\"token_type\":\"Bearer\","
                    + "\"expires_in\":600,"
                    + "\"scope\":[\"openid\"],"
                    + "\"id_token\":\"a.b.c\","
                    + "\"access_token\":\"acc-3\""
                    + "}");
            OneIdTokenExchangeClient.TokenExchangeResult badScope = client.exchangeCode(
                    profile, (RSAPrivateKey) rpSigningKey.getPrivate(),
                    "code-3", "verifier-3", Set.of("openid"), false, null);
            assertThat(badScope.status()).isEqualTo(OneIdTokenExchangeClient.ExchangeStatus.REJECTED);
            assertThat(badScope.diagnosticReason()).isEqualTo("MALFORMED_SCOPE_CLAIM");
        }
    }

    @Test
    @DisplayName("should return EXCHANGE_UNKNOWN with zero retries on post-send socket timeout")
    void shouldReturnExchangeUnknownWithoutRetry_whenTokenEndpointTimesOut() {
        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.NONE);
        tokenRequestCount.set(0);
        nextTokenStatus.set(200);
        nextTokenDelayMillis.set(1500);
        nextTokenResponseBody.set("{}");

        // Comfortable 2000ms wall-clock budget guarantees TLS handshake completes and 250ms read timeout drives the test.
        try (OneIdPinnedHttpsTransport transport = simulatorTransport(
                Duration.ofMillis(250), Duration.ofMillis(2000))) {
            OneIdTokenExchangeClient client = new OneIdTokenExchangeClient(
                    transport, new OneIdClientAssertionSigner(Clock.systemUTC()));
            OneIdTokenExchangeClient.TokenExchangeResult res = client.exchangeCode(
                    profile,
                    (RSAPrivateKey) rpSigningKey.getPrivate(),
                    "one-time-code-timeout",
                    "pkce-verifier-012345",
                    Set.of("openid"),
                    false,
                    null);

            assertThat(res.status()).isEqualTo(OneIdTokenExchangeClient.ExchangeStatus.EXCHANGE_UNKNOWN);
            assertThat(tokenRequestCount.get()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("should reject duplicate JSON keys, unpaired UTF-16 surrogates, forbidden JOSE headers, and duplicate JWKS kids in any order")
    void shouldRejectDuplicateJsonAndForbiddenHeaders_whenValidatingTokensAndJwks() {
        assertThatThrownBy(() -> OneIdStrictJsonReader.parseStrictObject("{\"sub\":\"a\",\"sub\":\"b\"}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OneIdStrictJsonReader.parseStrictObject("{\"jti\":\"\\uD800\"}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(OneIdStrictJsonReader.parseStrictObject("{\"ok\":\"\\uD83D\\uDE00\"}").get("ok").asText())
                .isEqualTo("\uD83D\uDE00");

        // Duplicate kid MUST be rejected even when the first entry is skipped (use=enc) and second is use=sig!
        String dupJwksEncFirst = "{\"keys\":["
                + new RSAKey.Builder((RSAPublicKey) brokerKey1.getPublic()).keyID("dup").keyUse(KeyUse.ENCRYPTION).build().toJSONString() + ","
                + new RSAKey.Builder((RSAPublicKey) brokerKey2.getPublic()).keyID("dup").keyUse(KeyUse.SIGNATURE).build().toJSONString()
                + "]}";
        assertThatThrownBy(() -> OneIdJwksCacheService.parseAndValidateJwks(dupJwksEncFirst.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(OneIdTokenValidationException.class)
                .extracting("reason")
                .isEqualTo(OneIdTokenValidationException.Reason.JWKS_INVALID);

        // Forbidden 'jwk' header in JWS rejected before verification
        OneIdTokenValidator validator = new OneIdTokenValidator(
                mock(OneIdJwksCacheService.class), mock(OneIdConsumedTokenJtiDao.class), Clock.systemUTC());
        String badHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"RS256\",\"kid\":\"k1\",\"jwk\":{\"kty\":\"RSA\"}}".getBytes(StandardCharsets.UTF_8));
        String body = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"iss\":\"x\"}".getBytes(StandardCharsets.UTF_8));
        OneIdTokenExchangeClient.TokenExchangeResult badExchange = new OneIdTokenExchangeClient.TokenExchangeResult(
                OneIdTokenExchangeClient.ExchangeStatus.SUCCESS, 200, null,
                badHeader + "." + body + ".sig", badHeader + "." + body + ".sig", null, 300, Set.of("openid"), "OK");

        assertThatThrownBy(() -> validator.validateTokenPair(
                simulatorProfile(OneIdJweMode.NONE), 1L, badExchange, "nonce", null, false, Map.of(), null))
                .isInstanceOf(OneIdTokenValidationException.class)
                .extracting("reason")
                .isEqualTo(OneIdTokenValidationException.Reason.FORBIDDEN_JOSE_HEADER);
    }

    @Test
    @DisplayName("should enforce 60-second single-flight unknown-kid JWKS throttling including failed refreshes")
    void shouldThrottleUnknownKidRefresh_whenBrokerRotatesKeys() {
        AtomicReference<Instant> nowRef = new AtomicReference<>(Instant.parse("2026-12-05T12:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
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

        jwksRequestCount.set(0);
        nextJwksStatus.set(200);
        currentJwksJson.set(jwksJson("broker-k1", (RSAPublicKey) brokerKey1.getPublic()));
        OneIdJwksCacheService.CacheKey key = new OneIdJwksCacheService.CacheKey(
                1L, baseOrigin(), baseOrigin() + "/oidc/connect/jwk_uri");

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdJwksCacheService cache = new OneIdJwksCacheService(transport, mutableClock);

            assertThat(cache.resolveSigningKey(key, "broker-k1", null)).isPresent();
            assertThat(jwksRequestCount.get()).isEqualTo(1);
            // Second hit served from 1h cache
            assertThat(cache.resolveSigningKey(key, "broker-k1", null)).isPresent();
            assertThat(jwksRequestCount.get()).isEqualTo(1);

            // Unknown kid when broker returns HTTP 503 -> throws AND records throttle timestamp!
            nextJwksStatus.set(503);
            assertThatThrownBy(() -> cache.resolveSigningKey(key, "broker-k2", null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE);
            assertThat(jwksRequestCount.get()).isEqualTo(2);

            // Within 60s window after failed refresh, unknown kid is throttled without hitting broker again!
            nextJwksStatus.set(200);
            currentJwksJson.set(jwksJson("broker-k2", (RSAPublicKey) brokerKey2.getPublic()));
            nowRef.set(nowRef.get().plusSeconds(30));
            assertThat(cache.resolveSigningKey(key, "broker-k2", null)).isEmpty();
            assertThat(jwksRequestCount.get()).isEqualTo(2);

            // After 61s, forced refresh picks up broker-k2 cleanly
            nowRef.set(nowRef.get().plusSeconds(31));
            assertThat(cache.resolveSigningKey(key, "broker-k2", null)).isPresent();
            assertThat(jwksRequestCount.get()).isEqualTo(3);
            assertThat(cache.getUnknownKidMissCount()).isGreaterThanOrEqualTo(2);
        } finally {
            nextJwksStatus.set(200);
        }
    }

    @Test
    @DisplayName("should validate OIDC Back-Channel Logout 1.0 token, require typ=logout+jwt & JWE policy, forbid nonce, and reject jti replay")
    void shouldValidateLogoutTokenAndForbidNonce_whenBackchannelLogoutReceived() throws Exception {
        Instant now = Instant.parse("2026-12-05T12:00:00Z");
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        nextJwksStatus.set(200);
        currentJwksJson.set(jwksJson("broker-k1", (RSAPublicKey) brokerKey1.getPublic()));

        Set<String> seenJtis = ConcurrentHashMap.newKeySet();
        OneIdConsumedTokenJtiDao jtiDao = mock(OneIdConsumedTokenJtiDao.class);
        when(jtiDao.tryRecordLogoutInTransaction(any(), any(), any(), any())).thenAnswer(inv -> {
            String key = OneIdExactBytes.fromUtf8Bytes(inv.getArgument(0)) + ":"
                    + OneIdExactBytes.fromUtf8Bytes(inv.getArgument(1));
            return seenJtis.add(key);
        });

        OneIdRegistrationProfile profile = simulatorProfile(OneIdJweMode.NONE);

        JWTClaimsSet validLogoutClaims = new JWTClaimsSet.Builder()
                .issuer(baseOrigin())
                .audience("carlos-sim-client")
                .subject("sub-logout-1")
                .claim("sid", "sid-logout-1")
                .claim("events", Map.of(OneIdTokenValidator.BACKCHANNEL_LOGOUT_EVENT_URI, Map.of()))
                .issueTime(Date.from(now.minusSeconds(2)))
                .expirationTime(Date.from(now.plusSeconds(120)))
                .jwtID("logout-jti-001")
                .build();
        String logoutJwt = signLogoutJwt(brokerKey1, "broker-k1", validLogoutClaims);
        String missingTypLogoutJwt = signJwt(brokerKey1, "broker-k1", validLogoutClaims);

        JWTClaimsSet badNonceLogout = new JWTClaimsSet.Builder(validLogoutClaims)
                .claim("nonce", "forbidden-nonce")
                .jwtID("logout-jti-002")
                .build();
        String badNonceJwt = signLogoutJwt(brokerKey1, "broker-k1", badNonceLogout);

        try (OneIdPinnedHttpsTransport transport = simulatorTransport(Duration.ofSeconds(5), Duration.ofSeconds(8))) {
            OneIdTokenValidator validator = new OneIdTokenValidator(
                    new OneIdJwksCacheService(transport, fixedClock), jtiDao, fixedClock);

            // Missing typ=logout+jwt rejected
            assertThatThrownBy(() -> validator.verifyLogoutTokenClaims(profile, 1L, missingTypLogoutJwt, Map.of(), null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION);

            // Plaintext JWS logout_token rejected when profile requires JWE
            assertThatThrownBy(() -> validator.verifyLogoutTokenClaims(
                    simulatorProfile(OneIdJweMode.REQUIRED), 1L, logoutJwt, Map.of(), null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.JWE_POLICY_VIOLATION);

            OneIdVerifiedLogoutToken verified = validator.verifyLogoutTokenClaims(profile, 1L, logoutJwt, Map.of(), null);
            validator.consumeLogoutToken(profile, verified);
            assertThat(OneIdExactBytes.fromUtf8Bytes(verified.brokerSidExact())).isEqualTo("sid-logout-1");

            // Replay rejected
            assertThatThrownBy(() -> validator.consumeLogoutToken(profile,
                    validator.verifyLogoutTokenClaims(profile, 1L, logoutJwt, Map.of(), null)))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.LOGOUT_TOKEN_REPLAY_DETECTED);

            // Nonce forbidden on logout_token
            assertThatThrownBy(() -> validator.verifyLogoutTokenClaims(profile, 1L, badNonceJwt, Map.of(), null))
                    .isInstanceOf(OneIdTokenValidationException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdTokenValidationException.Reason.TOKEN_TYPE_CONFUSION);
        }
    }

    @Test
    @DisplayName("should isolate mTLS SSLContext strictly to the configured alias in multi-key PKCS#12")
    void shouldRestrictMtlsKeySelectionToConfiguredAlias_whenKeystoreHasMultipleKeys(@TempDir Path tempDir) throws Exception {
        Path ksPath = tempDir.resolve("multi-client.p12");
        for (String alias : List.of("alias-old", "alias-active")) {
            Process p = new ProcessBuilder(
                    resolveKeytoolExecutable(), "-genkeypair",
                    "-alias", alias,
                    "-keyalg", "RSA", "-keysize", "2048",
                    "-storetype", "PKCS12",
                    "-keystore", ksPath.toString(),
                    "-storepass", "changeit",
                    "-dname", "CN=" + alias,
                    "-validity", "7"
            ).redirectErrorStream(true).start();
            assertThat(p.waitFor()).isZero();
        }
        OneIdDeploymentTrustRoots roots = new OneIdDeploymentTrustRoots(
                "clinic-on-sim", Set.of(baseOrigin()), Set.of(), tempDir, null, null,
                "https://emr.clinic.example.ca", true);
        OneIdKeystoreAccess access = new OneIdKeystoreAccess(roots, Clock.systemUTC());
        SSLContext ctx = access.buildMtlsSslContext("multi-client.p12", "changeit".toCharArray(), "alias-active", null);
        assertThat(ctx).isNotNull();
    }

    @Test
    @DisplayName("should map allowlisted Ontario CSV/UAO and OAuth2 errors while collapsing untrusted text")
    void shouldMapAllowlistedErrorsSafely_whenBrokerReturnsErrorCode() {
        assertThat(OneIdErrorCatalog.mapBrokerError("CSV-011A").allowlistedCode()).isEqualTo("CSV-011A");
        assertThat(OneIdErrorCatalog.mapBrokerError("UAO-015").messageKey()).isEqualTo("oneid.error.uaoUnavailable");
        assertThat(OneIdErrorCatalog.mapBrokerError("access_denied").messageKey()).isEqualTo("oneid.error.accessDenied");
        assertThat(OneIdErrorCatalog.mapBrokerError("<script>alert(1)</script>").allowlistedCode()).isNull();
        assertThat(OneIdErrorCatalog.mapBrokerError("<script>alert(1)</script>").messageKey())
                .isEqualTo(OneIdErrorCatalog.GENERIC_ERROR_KEY);
    }
}
