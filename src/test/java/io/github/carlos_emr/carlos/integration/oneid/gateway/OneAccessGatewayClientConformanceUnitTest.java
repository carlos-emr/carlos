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
package io.github.carlos_emr.carlos.integration.oneid.gateway;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneAccessGatewayTransactionLogService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdGatewayTransactionLogDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminGatewayLog2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tier 1 protocol conformance tests for {@link OneAccessGatewayClient},
 * {@link OneAccessGatewayTransactionLogService}, and {@link OneIdAdminGatewayLog2Action} against an
 * independent loopback mTLS HTTPS Provider Gateway test server ({@code needClientAuth=true},
 * harness-only CA, zero production loopback bypasses).
 *
 * @since 2026-12-05
 */
@Tag("unit")
@DisplayName("ONE Access Provider Gateway mTLS conformance and audit")
class OneAccessGatewayClientConformanceUnitTest extends CarlosUnitTestBase {

    private static final String GATEWAY_HOST = "provider.pst.ehealthontario.ca";
    private static final String DEPLOYMENT_ID = "dep-on-gw";
    private static final String CLIENT_PW = "client-store-pw";
    private static final String SERVER_PW = "server-store-pw";
    private static final String RAW_BEARER_TOKEN = "eyJhbGciOiJSUzI1NiJ9.gateway-test-bearer-token.sig";
    private static final String CLIENT_ID = "gw-client-001";
    private static final String CLIENT_SECRET = "gw-secret-confidential-001";
    private static Instant fixedNow;

    @TempDir
    static Path tempDir;

    private static HttpsServer server;
    private static java.util.concurrent.ExecutorService serverExecutor;
    private static int serverPort;
    private static Path keystoreDir;
    private static Path validClientP12;
    private static Path untrustedClientP12;
    private static TrustManagerFactory clientTrustFactory;
    private static ClinicalStartupCoordinator readyCoordinator;
    private static final AtomicInteger requestCounter = new AtomicInteger(0);
    private static final List<Map<String, String>> capturedHeaders = new CopyOnWriteArrayList<>();

    private OneIdEnvelopeCipher cipher;
    private OneIdDeploymentTrustRoots trustRoots;
    private OneIdKeystoreAccess keystoreAccess;
    private OneIdProfileConfig profileConfig;
    private OneIdRegistrationProfile profile;
    private OneIdBrowserGrant activeGrant;
    private OneIdGatewayTransactionLogDao txLogDao;
    private OneIdBrowserGrantDao grantDao;
    private OneIdTokenCleanupQueueDao cleanupQueueDao;
    private OneAccessGatewayTransactionLogService txLogService;
    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdGrantEnforcementService grantEnforcementService;
    private SecurityInfoManager securityInfoManager;
    private CdsImportMaintenanceService cdsMaintenanceService;
    private OneIdFederatedDenyLatch denyLatch;
    private List<OneIdGatewayTransactionLog> persistedLogs;

    @BeforeAll
    static void startLoopbackMtlsGatewayServer() throws Exception {
        keystoreDir = tempDir.resolve("keystores");
        Files.createDirectories(keystoreDir);

        Path serverP12 = tempDir.resolve("server.p12");
        Path serverCert = tempDir.resolve("server.crt");
        validClientP12 = keystoreDir.resolve("gateway-client.p12");
        Path validClientCert = tempDir.resolve("client.crt");
        untrustedClientP12 = keystoreDir.resolve("untrusted-client.p12");
        Path serverTrustP12 = tempDir.resolve("server-trust.p12");
        Path clientTrustP12 = tempDir.resolve("client-trust.p12");

        // Generate RSA 2048 server cert with SAN matching Ontario Health PST gateway host.
        runKeytool(
                "-genkeypair", "-alias", "gw-server", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=" + GATEWAY_HOST,
                "-ext", "SAN=dns:" + GATEWAY_HOST,
                "-validity", "365",
                "-storetype", "PKCS12", "-keystore", serverP12.toString(),
                "-storepass", SERVER_PW, "-keypass", SERVER_PW);
        runKeytool(
                "-exportcert", "-alias", "gw-server",
                "-keystore", serverP12.toString(), "-storepass", SERVER_PW,
                "-file", serverCert.toString());

        // Generate trusted RSA 2048 mTLS client certificate.
        runKeytool(
                "-genkeypair", "-alias", "gw-mtls", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=carlos-clinic-mtls",
                "-validity", "365",
                "-storetype", "PKCS12", "-keystore", validClientP12.toString(),
                "-storepass", CLIENT_PW, "-keypass", CLIENT_PW);
        runKeytool(
                "-exportcert", "-alias", "gw-mtls",
                "-keystore", validClientP12.toString(), "-storepass", CLIENT_PW,
                "-file", validClientCert.toString());

        // Generate untrusted RSA 2048 client certificate (NOT imported into server truststore).
        runKeytool(
                "-genkeypair", "-alias", "gw-untrusted", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=rogue-client",
                "-validity", "365",
                "-storetype", "PKCS12", "-keystore", untrustedClientP12.toString(),
                "-storepass", CLIENT_PW, "-keypass", CLIENT_PW);

        Files.setPosixFilePermissions(validClientP12, PosixFilePermissions.fromString("rw-------"));
        Files.setPosixFilePermissions(untrustedClientP12, PosixFilePermissions.fromString("rw-------"));

        // Server truststore trusts validClientCert; client truststore trusts serverCert.
        runKeytool(
                "-importcert", "-noprompt", "-alias", "gw-mtls",
                "-file", validClientCert.toString(),
                "-storetype", "PKCS12", "-keystore", serverTrustP12.toString(), "-storepass", SERVER_PW);
        runKeytool(
                "-importcert", "-noprompt", "-alias", "gw-server",
                "-file", serverCert.toString(),
                "-storetype", "PKCS12", "-keystore", clientTrustP12.toString(), "-storepass", CLIENT_PW);

        KeyStore serverKs = loadPkcs12(serverP12, SERVER_PW);
        KeyStore serverTs = loadPkcs12(serverTrustP12, SERVER_PW);
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(serverKs, SERVER_PW.toCharArray());
        TrustManagerFactory serverTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        serverTmf.init(serverTs);

        SSLContext serverSsl = SSLContext.getInstance("TLS");
        serverSsl.init(kmf.getKeyManagers(), serverTmf.getTrustManagers(), new SecureRandom());

        KeyStore clientKs = loadPkcs12(validClientP12, CLIENT_PW);
        X509Certificate clientCert = (X509Certificate) clientKs.getCertificate("gw-mtls");
        fixedNow = clientCert.getNotBefore().toInstant().plusSeconds(3600);

        readyCoordinator = new ClinicalStartupCoordinator(() -> false, () -> {});
        readyCoordinator.start();

        KeyStore clientTs = loadPkcs12(clientTrustP12, CLIENT_PW);
        clientTrustFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        clientTrustFactory.init(clientTs);

        server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(serverSsl) {
            @Override
            public void configure(HttpsParameters params) {
                SSLParameters sslParams = getSSLContext().getDefaultSSLParameters();
                sslParams.setNeedClientAuth(true);
                params.setSSLParameters(sslParams);
            }
        });
        serverExecutor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "gw-test-server");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(serverExecutor);

        // Endpoint: /dhir/v1/Immunization (200 with FHIR OperationOutcome)
        server.createContext("/dhir/v1/Immunization", exchange -> {
            requestCounter.incrementAndGet();
            String reqId = exchange.getRequestHeaders().getFirst("X-Request-Id");
            capturedHeaders.add(Map.of(
                    "authorization", String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")),
                    "clientId", String.valueOf(exchange.getRequestHeaders().getFirst("X-Gtwy-Client-Id")),
                    "clientSecret", String.valueOf(exchange.getRequestHeaders().getFirst("X-Gtwy-Client-Secret")),
                    "xRequestId", String.valueOf(reqId),
                    "accept", String.valueOf(exchange.getRequestHeaders().getFirst("Accept")),
                    "query", String.valueOf(exchange.getRequestURI().getRawQuery())
            ));
            exchange.getResponseHeaders().set("Content-Type", "application/fhir+json");
            exchange.getResponseHeaders().set("X-Request-Id", "gtwy-req-200");
            exchange.getResponseHeaders().set("X-Correlation-Id", reqId != null ? reqId : "");
            exchange.getResponseHeaders().set("X-GtwyTxId", "GTWY-TX-9901");
            exchange.getResponseHeaders().set("X-LobTxId", "LOB-DHIR-7741");
            byte[] body = ("{\"resourceType\":\"OperationOutcome\",\"issue\":[{"
                    + "\"severity\":\"information\",\"code\":\"informational\","
                    + "\"diagnostics\":\"SENSITIVE_UPSTREAM_DIAGNOSTICS_DO_NOT_LOG\"}]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        // Endpoint: /dhir/v1/Patient/* (200 for path-ID redaction test)
        server.createContext("/dhir/v1/Patient", exchange -> {
            requestCounter.incrementAndGet();
            byte[] body = "{\"resourceType\":\"Patient\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/fhir+json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        // Endpoint: /dhir/v1/status/* for 201, 400, 401, 404, 405, 500
        server.createContext("/dhir/v1/status", exchange -> {
            requestCounter.incrementAndGet();
            String path = exchange.getRequestURI().getPath();
            int code = Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
            String reqId = exchange.getRequestHeaders().getFirst("X-Request-Id");
            exchange.getResponseHeaders().set("Content-Type", "application/fhir+json");
            exchange.getResponseHeaders().set("X-Request-Id", "gtwy-req-" + code);
            exchange.getResponseHeaders().set("X-Correlation-Id", reqId != null ? reqId : "");
            exchange.getResponseHeaders().set("X-GtwyTxId", "GTWY-TX-" + code);
            byte[] body = ("{\"resourceType\":\"OperationOutcome\",\"issue\":[{"
                    + "\"severity\":\"error\",\"code\":\"security\","
                    + "\"diagnostics\":\"RAW_UPSTREAM_ERROR_BODY_" + code + "\"}]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        // Endpoint: /dhir/v1/401huge (HTTP 401 with oversized 1.5 MiB body exceeding 1 MiB ceiling)
        server.createContext("/dhir/v1/401huge", exchange -> {
            requestCounter.incrementAndGet();
            byte[] big = new byte[1_500_000];
            java.util.Arrays.fill(big, (byte) 'X');
            exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(401, big.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(big);
            }
        });

        // Endpoint: /dhir/v1/slow (delays 3s to trigger 1s read timeout)
        server.createContext("/dhir/v1/slow", exchange -> {
            requestCounter.incrementAndGet();
            try {
                Thread.sleep(3000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        // Endpoint: /dhir/v1/redirect (302 redirect that MUST NOT be followed)
        server.createContext("/dhir/v1/redirect", exchange -> {
            requestCounter.incrementAndGet();
            exchange.getResponseHeaders().set("Location", "https://" + GATEWAY_HOST + ":" + serverPort + "/dhir/v1/Immunization");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });

        // Endpoint: /dhir/v1/huge (returns 1.5 MiB payload exceeding 1 MiB ceiling)
        server.createContext("/dhir/v1/huge", exchange -> {
            requestCounter.incrementAndGet();
            byte[] big = new byte[1_500_000];
            java.util.Arrays.fill(big, (byte) 'A');
            exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(200, big.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(big);
            }
        });

        // Endpoint: /dhir/v1/oversize (returns 4.5 MiB, past the 4 MiB hard ceiling)
        server.createContext("/dhir/v1/oversize", exchange -> {
            requestCounter.incrementAndGet();
            byte[] big = new byte[4_718_592];
            java.util.Arrays.fill(big, (byte) 'B');
            exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(200, big.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(big);
            }
        });

        server.start();
        serverPort = server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        if (readyCoordinator != null) {
            readyCoordinator.close();
        }
        if (server != null) {
            server.stop(0);
        }
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
    }

    @BeforeEach
    void setUp() {
        requestCounter.set(0);
        capturedHeaders.clear();
        persistedLogs = new ArrayList<>();
        denyLatch = new OneIdFederatedDenyLatch();

        OneIdKeyring keyring = OneIdKeyring.generate(1, new SecureRandom());
        cipher = new OneIdEnvelopeCipher(keyring);

        String gatewayOrigin = "https://" + GATEWAY_HOST + ":" + serverPort;
        trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOYMENT_ID,
                Set.of("https://login.pst.oneid.ehealthontario.ca"),
                Set.of(gatewayOrigin),
                keystoreDir,
                keystoreDir,
                null,
                "https://emr.example.ca/carlos",
                true);
        keystoreAccess = new OneIdKeystoreAccess(trustRoots, Clock.fixed(fixedNow, ZoneOffset.UTC));

        profile = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT_ID, OneIdEnvironment.PST);
        profile.setGatewayBaseOrigin(gatewayOrigin);
        profile.setGatewayClientId(CLIENT_ID);
        profile.setGatewayMtlsKeystorePath(validClientP12.getFileName().toString());
        profile.setGatewayMtlsKeyAlias("gw-mtls");
        profile.setGatewayConnectTimeoutSeconds(3);
        profile.setGatewayReadTimeoutSeconds(5);
        profile.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.4.0.0"));

        profileConfig = new OneIdProfileConfig();
        profileConfig.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT_ID));
        profileConfig.setProfileStatus("ACTIVE");
        profileConfig.setProfileGeneration(3L);
        profileConfig.setGatewayEnabled(true);
        profileConfig.setGatewayModeGeneration(2L);
        profileConfig.setActiveProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(profile));

        OneIdProfileRuntimeLoader.ProfileSecrets secrets = new OneIdProfileRuntimeLoader.ProfileSecrets(
                null, null, null, null, null, CLIENT_PW, CLIENT_SECRET);

        String grantHandleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("grant-handle-1"));
        activeGrant = new OneIdBrowserGrant();
        activeGrant.setId(42L);
        activeGrant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT_ID));
        activeGrant.setGrantHandleSha256(grantHandleSha);
        activeGrant.setSecurityNo(202);
        activeGrant.setExpectedProviderNo("999998");
        activeGrant.setStatus("ACTIVE");
        activeGrant.setSelectedUaoUpi("2.16.840.1.113883.3.239.22.1:UAO-1");
        activeGrant.setProfileGeneration(3L);
        activeGrant.setGatewayGeneration(2L);
        activeGrant.setAccessTokenExpiresAt(fixedNow.plusSeconds(600));
        activeGrant.setEncryptedAccessToken(cipher.seal(
                new OneIdCryptoContext(
                        DEPLOYMENT_ID, "oneid_browser_grant", "encrypted_access_token",
                        grantHandleSha, "grant_access_token"),
                RAW_BEARER_TOKEN));

        txLogDao = mock(OneIdGatewayTransactionLogDao.class);
        doAnswer(inv -> {
            OneIdGatewayTransactionLog row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId((long) (persistedLogs.size() + 1));
            }
            persistedLogs.add(row);
            return null;
        }).when(txLogDao).persist(any(OneIdGatewayTransactionLog.class));
        when(txLogDao.find(any())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return persistedLogs.stream().filter(r -> id.equals(r.getId())).findFirst().orElse(null);
        });

        grantDao = mock(OneIdBrowserGrantDao.class);
        when(grantDao.find(42L)).thenReturn(activeGrant);
        when(grantDao.clearGatewayAccessTokenOn401(eq(42L), any())).thenReturn(1);
        cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        txLogService = new OneAccessGatewayTransactionLogService(txLogDao, grantDao, cleanupQueueDao);

        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdFeatureAvailability onAvailability = new OneIdFeatureAvailability(() -> "ON");
        profileLoader = new OneIdProfileRuntimeLoader(cfgDao, trustRoots, onAvailability, cipher, null);
        profileConfig.setEncryptedSecretsJson(profileLoader.encryptSecrets(DEPLOYMENT_ID, secrets));

        grantEnforcementService = mock(OneIdGrantEnforcementService.class);
        // Pre-flight and the check under the dispatch lock both ask for the decision (the grant,
        // or the reason it is refused).
        when(grantEnforcementService.resolveGatewayGrant(any())).thenReturn(verifiedDecision(activeGrant));

        securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_prevention"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null))).thenReturn(true);

        cdsMaintenanceService = mock(CdsImportMaintenanceService.class);
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(false);
    }

    private OneAccessGatewayClient createLoopbackClient(OneIdFeatureAvailability availability) {
        return new OneAccessGatewayClient(
                availability,
                profileLoader,
                grantEnforcementService,
                cipher,
                keystoreAccess,
                txLogService,
                securityInfoManager,
                cdsMaintenanceService,
                denyLatch,
                Clock.fixed(fixedNow, ZoneOffset.UTC),
                host -> new InetAddress[]{InetAddress.getLoopbackAddress()},
                false,
                clientTrustFactory.getTrustManagers());
    }

    private OneIdGrantEnforcementService.GatewayGrantDecision verifiedDecision(OneIdBrowserGrant grant) {
        return new OneIdGrantEnforcementService.GatewayGrantDecision(
                new OneIdGrantEnforcementService.VerifiedGatewayGrant(profileConfig, profile, grant), null);
    }

    private static OneIdGrantEnforcementService.GatewayGrantDecision refusedDecision(String reason) {
        return new OneIdGrantEnforcementService.GatewayGrantDecision(null, reason);
    }

    /** Replaces the server-owned gateway allowlist; the sealed profile secrets stay readable. */
    private void allowGatewayOrigins(Set<String> gatewayOrigins) {
        trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOYMENT_ID,
                Set.of("https://login.pst.oneid.ehealthontario.ca"),
                gatewayOrigins,
                keystoreDir,
                keystoreDir,
                null,
                "https://emr.example.ca/carlos",
                true);
        keystoreAccess = new OneIdKeystoreAccess(trustRoots, Clock.fixed(fixedNow, ZoneOffset.UTC));
        profileLoader = new OneIdProfileRuntimeLoader(
                mock(OneIdProfileConfigDao.class), trustRoots, new OneIdFeatureAvailability(() -> "ON"), cipher, null);
    }

    private static OneAccessGatewayRequest.Builder immunizationSearch() {
        return OneAccessGatewayRequest.builder()
                .httpMethod("GET")
                .serviceCode("DHIR")
                .operationName("Immunization.search")
                .endpointPath("/dhir/v1/Immunization")
                .requiredClinicalPrivilege("_prevention", "r");
    }

    private MockHttpServletRequest authenticatedHttpRequest() {
        MockServletContext sc = new MockServletContext();
        sc.setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, readyCoordinator);
        MockHttpServletRequest req = new MockHttpServletRequest(sc, "GET", "/carlos/prevention/dhir");
        LoggedInInfo info = new LoggedInInfo();
        Security sec = new Security();
        sec.setSecurityNo(202);
        sec.setProviderNo("999998");
        info.setLoggedInSecurity(sec);
        io.github.carlos_emr.carlos.commn.model.Provider prov = new io.github.carlos_emr.carlos.commn.model.Provider();
        prov.setProviderNo("999998");
        info.setLoggedInProvider(prov);
        req.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        return req;
    }

    @Test
    @DisplayName("should enforce mTLS, send Gateway headers, strip query from audit, and extract FHIR issue code")
    void shouldEnforceMtlsAndWireHeaders_onGateway200WithFhirOperationOutcome() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            MockHttpServletRequest httpReq = authenticatedHttpRequest();
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization?patient.identifier=1234567890&patient.birthdate=1980-01-01")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .demographicNo(777)
                    .build();

            OneAccessGatewayResponse resp = client.execute(httpReq, gwReq);

            assertThat(resp.isSuccess()).isTrue();
            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.SUCCESS);
            assertThat(resp.getHttpStatus()).isEqualTo(200);
            assertThat(resp.getXRequestIdGateway()).isEqualTo("gtwy-req-200");
            assertThat(resp.getXCorrelationId()).isEqualTo(resp.getXRequestIdSent());
            assertThat(UUID.fromString(resp.getXRequestIdSent())).isNotNull();
            assertThat(resp.getXGtwyTxId()).isEqualTo("GTWY-TX-9901");
            assertThat(resp.getXLobTxId()).isEqualTo("LOB-DHIR-7741");
            assertThat(resp.getFhirIssueCode()).isEqualTo("informational");
            assertThat(resp.isReauthRequired()).isFalse();

            // Verify wire headers sent over mTLS.
            assertThat(capturedHeaders).hasSize(1);
            Map<String, String> wire = capturedHeaders.get(0);
            assertThat(wire.get("authorization")).isEqualTo("Bearer " + RAW_BEARER_TOKEN);
            assertThat(wire.get("clientId")).isEqualTo(CLIENT_ID);
            assertThat(wire.get("clientSecret")).isEqualTo(CLIENT_SECRET);
            assertThat(wire.get("accept")).isEqualTo("application/fhir+json");
            assertThat(wire.get("query")).contains("patient.identifier=1234567890");

            // Verify HttpSession NEVER receives legacy oneid_token!
            assertThat(httpReq.getSession(false).getAttribute("oneid_token")).isNull();

            // Verify PHI-free oneid_gateway_transaction_log stripped the FHIR search query and diagnostics,
            // and preserved the client-generated X-Request-Id!
            assertThat(persistedLogs).hasSize(1);
            OneIdGatewayTransactionLog logRow = persistedLogs.get(0);
            assertThat(logRow.getEndpointPath()).isEqualTo("/dhir/v1/Immunization");
            assertThat(logRow.getEndpointPath()).doesNotContain("1234567890").doesNotContain("?");
            assertThat(logRow.getOutcomeCategory()).isEqualTo("SUCCESS");
            assertThat(logRow.getHttpStatus()).isEqualTo(200);
            assertThat(logRow.getXRequestId()).isEqualTo(resp.getXRequestIdSent());
            assertThat(logRow.getXCorrelationId()).isEqualTo(resp.getXRequestIdSent());
            assertThat(logRow.getXGtwyTxId()).isEqualTo("GTWY-TX-9901");
            assertThat(logRow.getXLobTxId()).isEqualTo("LOB-DHIR-7741");
            assertThat(logRow.getFhirIssueCode()).isEqualTo("informational");
            assertThat(logRow.getDemographicNo()).isEqualTo(777);
        }
    }

    @Test
    @DisplayName("should atomically clear encrypted_access_token and queue PENDING_REVOKE immediately on HTTP 401")
    void shouldInvalidateGrantTokenAndQueueRevocation_onGateway401Response() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/status/401")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);

            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getHttpStatus()).isEqualTo(401);
            assertThat(resp.getOutcomeCategory())
                    .isEqualTo(OneAccessGatewayResponse.OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED);
            assertThat(resp.isReauthRequired()).isTrue();
            // Non-success responses never expose raw upstream error bodies to callers.
            assertThat(resp.getBodyBytes()).isEmpty();
            assertThat(resp.getFhirIssueCode()).isEqualTo("security");

            // DC_GR_10: atomic token-only clear without overwriting concurrent revocation status.
            verify(grantDao).clearGatewayAccessTokenOn401(eq(42L), any());
            verify(grantDao, never()).merge(any());
            verify(cleanupQueueDao).transitionHeldToPendingByGrantId(eq(42L), any());
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getOutcomeCategory()).isEqualTo("UNAUTHORIZED_REAUTH_REQUIRED");
        }
    }

    @Test
    @DisplayName("should map HTTP 201, 400, 404, 405, and 500 responses into typed outcomes without leaking error bodies")
    void shouldMapGatewayStatusCodes_for400And404And405And500And201() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            Map<Integer, OneAccessGatewayResponse.OutcomeCategory> expected = Map.of(
                    201, OneAccessGatewayResponse.OutcomeCategory.SUCCESS,
                    400, OneAccessGatewayResponse.OutcomeCategory.CLIENT_ERROR,
                    404, OneAccessGatewayResponse.OutcomeCategory.NOT_FOUND,
                    405, OneAccessGatewayResponse.OutcomeCategory.METHOD_NOT_ALLOWED,
                    500, OneAccessGatewayResponse.OutcomeCategory.SERVER_ERROR);

            for (Map.Entry<Integer, OneAccessGatewayResponse.OutcomeCategory> e : expected.entrySet()) {
                OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                        .httpMethod("POST")
                        .serviceCode("DHIR")
                        .operationName("Immunization.submit")
                        .endpointPath("/dhir/v1/status/" + e.getKey())
                        .bodyUtf8("{\"resourceType\":\"Bundle\"}")
                        .requiredClinicalPrivilege("_prevention", "r")
                        .build();
                OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);
                assertThat(resp.getHttpStatus()).isEqualTo(e.getKey());
                assertThat(resp.getOutcomeCategory()).isEqualTo(e.getValue());
                if (e.getKey() >= 400) {
                    assertThat(resp.getBodyBytes()).isEmpty();
                } else {
                    assertThat(resp.getBodyUtf8()).contains("OperationOutcome");
                }
            }
        }
    }

    @Test
    @DisplayName("should return TIMEOUT with zero retries and record durable completion when gateway stalls")
    void shouldTimeoutWithoutRetryAndRecordAudit_whenGatewayStalls() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.slow")
                    .endpointPath("/dhir/v1/slow")
                    .readTimeoutOverrideSeconds(1)
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TIMEOUT);
            assertThat(resp.getHttpStatus()).isNull();
            assertThat(requestCounter.get()).isEqualTo(1);
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getOutcomeCategory()).isEqualTo("TIMEOUT");
        }
    }

    @Test
    @DisplayName("should fail mTLS handshake when client presents untrusted certificate")
    void shouldRejectMtlsHandshake_whenClientPresentsWrongCertificate() {
        profile.setGatewayMtlsKeystorePath(untrustedClientP12.getFileName().toString());
        profile.setGatewayMtlsKeyAlias("gw-untrusted");

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR);
            // A failure of the connection carries no reason of its own.
            assertThat(resp.getPreflightReasonCode()).isNull();
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getOutcomeCategory()).isEqualTo("TRANSPORT_ERROR");
        }
    }

    @Test
    @DisplayName("should refuse before opening any socket on non-ON, startup not ready, CDS hold, privilege, or origin mismatch")
    void shouldRejectBeforeSocket_whenPreflightChecksFail() {
        OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                .httpMethod("GET")
                .serviceCode("DHIR")
                .operationName("Immunization.search")
                .endpointPath("/dhir/v1/Immunization")
                .requiredClinicalPrivilege("_prevention", "r")
                .build();

        // 1. Non-Ontario billing region.
        try (OneAccessGatewayClient bcClient = createLoopbackClient(new OneIdFeatureAvailability(() -> "BC"))) {
            OneAccessGatewayResponse r = bcClient.execute(authenticatedHttpRequest(), gwReq);
            assertThat(r.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(r.getPreflightReasonCode()).isEqualTo("NON_ONTARIO_REGION");
        }

        // 2. ClinicalStartupCoordinator not ready.
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            MockHttpServletRequest req = authenticatedHttpRequest();
            try (ClinicalStartupCoordinator coord = new ClinicalStartupCoordinator(() -> true, () -> {})) {
                req.getServletContext().setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, coord);
                OneAccessGatewayResponse r = client.execute(req, gwReq);
                assertThat(r.getPreflightReasonCode()).isEqualTo("STARTUP_NOT_READY");
            }

            // 3. CDS maintenance hold active.
            when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(true);
            OneAccessGatewayResponse rCds = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(rCds.getPreflightReasonCode()).isEqualTo("CDS_MAINTENANCE_ACTIVE");
            when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(false);

            // 4. Missing clinical privilege (_prevention).
            when(securityInfoManager.hasPrivilege(any(), eq("_prevention"), eq("r"), any())).thenReturn(false);
            OneAccessGatewayResponse rPriv = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(rPriv.getPreflightReasonCode()).isEqualTo("CLINICAL_PRIVILEGE_DENIED");
            when(securityInfoManager.hasPrivilege(any(), eq("_prevention"), eq("r"), any())).thenReturn(true);

            // 5. No active gateway grant -> reauthRequired == true.
            when(grantEnforcementService.resolveGatewayGrant(any()))
                    .thenReturn(refusedDecision(OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT));
            OneAccessGatewayResponse rGrant = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(rGrant.getPreflightReasonCode()).isEqualTo("NO_ACTIVE_GATEWAY_GRANT");
            assertThat(rGrant.isReauthRequired()).isTrue();
        }

        // Zero sockets opened across all 5 pre-flight denials!
        assertThat(requestCounter.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("should refuse redirects and oversized >1 MiB responses from gateway")
    void shouldRejectOversizedResponseAndNeverFollowRedirects_fromGateway() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse redir = client.execute(authenticatedHttpRequest(),
                    OneAccessGatewayRequest.builder()
                            .httpMethod("GET")
                            .serviceCode("DHIR")
                            .operationName("Immunization.redirect")
                            .endpointPath("/dhir/v1/redirect")
                            .requiredClinicalPrivilege("_prevention", "r")
                            .build());
            assertThat(redir.isSuccess()).isFalse();
            assertThat(redir.getHttpStatus()).isEqualTo(302);
            // Redirect MUST NOT have been followed to /dhir/v1/Immunization.
            assertThat(requestCounter.get()).isEqualTo(1);

            OneAccessGatewayResponse huge = client.execute(authenticatedHttpRequest(),
                    OneAccessGatewayRequest.builder()
                            .httpMethod("GET")
                            .serviceCode("DHIR")
                            .operationName("Immunization.huge")
                            .endpointPath("/dhir/v1/huge")
                            .requiredClinicalPrivilege("_prevention", "r")
                            .build());
            assertThat(huge.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR);
            // Told apart from a failure of the connection: asking again would not help.
            assertThat(huge.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE)
                    .isEqualTo("RESPONSE_TOO_LARGE");
            assertThat(huge.isReauthRequired()).isFalse();
            assertThat(huge.getBodyBytes()).isEmpty();
        }
    }

    @Test
    @DisplayName("should enforce GET-only, Ontario-only, and _admin.oneid.audit r on /admin/oneId/gatewayLog")
    void shouldEnforceGatewayLogViewerAuthAndFilters_onAdminGatewayLogAction() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq(OneIdPrivileges.ADMIN_AUDIT), eq("r"), eq(null)))
                .thenReturn(true);
        when(txLogDao.findFiltered(any(), any(), any(), eq("DHIR"), eq("SUCCESS"), eq("GW-123"), any(), any(), eq(0), eq(50)))
                .thenReturn(List.of());
        when(txLogDao.countFiltered(any(), any(), any(), eq("DHIR"), eq("SUCCESS"), eq("GW-123"), any(), any()))
                .thenReturn(0L);

        OneIdAdminGatewayLog2Action action = new OneIdAdminGatewayLog2Action(
                new OneIdFeatureAvailability(() -> "ON"),
                securityInfoManager,
                profileLoader,
                txLogDao);

        org.apache.struts2.ActionContext.bind(org.apache.struts2.ActionContext.of(new java.util.HashMap<>()));
        // 1. POST rejected with 405.
        MockHttpServletRequest postReq = authenticatedHttpRequest();
        postReq.setMethod("POST");
        MockHttpServletResponse postResp = new MockHttpServletResponse();
        ServletActionContext.setRequest(postReq);
        ServletActionContext.setResponse(postResp);
        try {
            assertThat(action.execute()).isEqualTo("none");
            assertThat(postResp.getStatus()).isEqualTo(405);

            // 2. GET with filters returns SUCCESS and Cache-Control: no-store.
            MockHttpServletRequest getReq = authenticatedHttpRequest();
            getReq.setMethod("GET");
            getReq.setParameter("serviceCode", "DHIR");
            getReq.setParameter("outcomeCategory", "SUCCESS");
            getReq.setParameter("ref", "GW-123");
            getReq.setParameter("fromDate", "2026-12-01");
            getReq.setParameter("toDate", "2026-12-05");
            MockHttpServletResponse getResp = new MockHttpServletResponse();
            ServletActionContext.setRequest(getReq);
            ServletActionContext.setResponse(getResp);

            assertThat(action.execute()).isEqualTo("success");
            assertThat(getResp.getHeader("Cache-Control")).contains("no-store");
            assertThat(getReq.getAttribute("oneIdGatewayTotal")).isEqualTo(0L);
            verify(txLogDao).findFiltered(any(), any(), any(), eq("DHIR"), eq("SUCCESS"), eq("GW-123"), any(), any(), eq(0), anyInt());
        } finally {
            org.apache.struts2.ActionContext.clear();
        }
    }

    @Test
    @DisplayName("should release concurrency permit when recordStart throws and succeed once audit recovers")
    void shouldReleasePermit_whenRecordStartFailsRepeatedly() {
        AtomicBoolean failStart = new AtomicBoolean(true);
        doAnswer(inv -> {
            if (failStart.get()) {
                throw new IllegalStateException("audit db temporarily unavailable");
            }
            OneIdGatewayTransactionLog row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId((long) (persistedLogs.size() + 1));
            }
            persistedLogs.add(row);
            return null;
        }).when(txLogDao).persist(any(OneIdGatewayTransactionLog.class));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            // Exhaust more than the default 16 permits with failing start audits: none must leak.
            for (int i = 0; i < 20; i++) {
                OneAccessGatewayResponse failed = client.execute(authenticatedHttpRequest(), gwReq);
                assertThat(failed.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR);
            }
            assertThat(requestCounter.get()).isEqualTo(0);

            failStart.set(false);
            OneAccessGatewayResponse recovered = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(recovered.isSuccess()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("should invalidate token on 401 headers before oversized body and fail closed via denyLatch on store failure")
    void shouldInvalidateTokenOn401HeadersBeforeOversizedBodyAndFailClosed_onStoreError() {
        doThrow(new IllegalStateException("db write outage"))
                .when(grantDao).clearGatewayAccessTokenOn401(eq(42L), any());

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/401huge")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse first = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(first.getHttpStatus()).isEqualTo(401);
            assertThat(first.getOutcomeCategory())
                    .isEqualTo(OneAccessGatewayResponse.OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED);
            assertThat(first.isReauthRequired()).isTrue();
            assertThat(denyLatch.isGrantHandleDenied(activeGrant.getGrantHandleSha256())).isTrue();

            // Subsequent call with the same grant must fail closed before opening any socket.
            int callsBefore = requestCounter.get();
            OneAccessGatewayResponse second = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(second.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(second.getPreflightReasonCode()).isEqualTo("NO_ACTIVE_GATEWAY_GRANT");
            assertThat(second.isReauthRequired()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(callsBefore);
        }
    }

    @Test
    @DisplayName("should fail closed when ServletContext lacks ClinicalStartupCoordinator attribute")
    void shouldFailClosed_whenServletContextMissingStartupCoordinator() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            MockHttpServletRequest req = authenticatedHttpRequest();
            req.getServletContext().removeAttribute(ClinicalStartupCoordinator.ATTRIBUTE);

            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse resp = client.execute(req, gwReq);
            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode()).isEqualTo("STARTUP_NOT_READY");
            assertThat(requestCounter.get()).isEqualTo(0);
        }
    }

    @Test
    @DisplayName("should reject _oneid.use as clinical privilege, unsubscribed services, and embedded IDs in operationName")
    void shouldRejectInvalidPrivilegeUnsubscribedServiceAndEmbeddedIds_beforeSocket() {
        assertThatThrownBy(() -> OneAccessGatewayRequest.builder()
                .httpMethod("GET")
                .serviceCode("DHIR")
                .operationName("Immunization.search")
                .endpointPath("/dhir/v1/Immunization")
                .requiredClinicalPrivilege(OneIdPrivileges.USE, "r")
                .build())
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> OneAccessGatewayRequest.builder()
                .httpMethod("GET")
                .serviceCode("DHIR")
                .operationName("Patient.1234567890")
                .endpointPath("/dhir/v1/Immunization")
                .requiredClinicalPrivilege("_prevention", "r")
                .build())
                .isInstanceOf(IllegalArgumentException.class);

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest unsubscribed = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("UNSUBSCRIBED_SVC")
                    .operationName("Record.search")
                    .endpointPath("/dhir/v1/Immunization")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), unsubscribed);
            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode()).isEqualTo("UNSUBSCRIBED_GATEWAY_SERVICE");
            assertThat(requestCounter.get()).isEqualTo(0);
        }
    }

    @Test
    @DisplayName("should preserve caller idempotencyRequestId, redact patient path IDs, and omit demographicNo from toString")
    void shouldPreserveIdempotencyKeyAndRedactPathIdsAndToString_onGatewayCall() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Patient.read")
                    .endpointPath("/dhir/v1/Patient/1234567890")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .demographicNo(888123)
                    .idempotencyRequestId("idem-write-0001")
                    .build();

            assertThat(gwReq.toString()).doesNotContain("888123").doesNotContain("1234567890");
            assertThat(gwReq.getAuditEndpointPath()).isEqualTo("/dhir/v1/Patient/{id}");

            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(resp.isSuccess()).isTrue();
            assertThat(resp.getXRequestIdSent()).isEqualTo("idem-write-0001");
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getXRequestId()).isEqualTo("idem-write-0001");
            assertThat(persistedLogs.get(0).getEndpointPath()).isEqualTo("/dhir/v1/Patient/{id}");
        }
    }

    @Test
    @DisplayName("should block outbound dispatch when grant is revoked concurrently before token decryption")
    void shouldBlockDispatch_whenGrantRevokedBetweenPreflightAndOutboundBuild() {
        // The pre-flight decision succeeds; the check under the per-grant lock finds no grant.
        when(grantEnforcementService.resolveGatewayGrant(any()))
                .thenReturn(verifiedDecision(activeGrant))
                .thenReturn(refusedDecision(OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode()).isEqualTo("GRANT_REVOKED_BEFORE_DISPATCH");
            assertThat(resp.isReauthRequired()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(0);
        }
    }

    @Test
    @DisplayName("should refuse with the picker's own reason and no re-authentication while the authority picker is unfinished")
    void shouldRefuseWithoutReauth_whenAuthoritySelectionIsPending() {
        when(grantEnforcementService.resolveGatewayGrant(any())).thenReturn(refusedDecision(
                OneIdGrantEnforcementService.GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), immunizationSearch().build());

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_AUTHORITY_SELECTION_PENDING)
                    .isEqualTo("ONEID_AUTHORITY_SELECTION_PENDING");
            assertThat(resp.isReauthRequired()).isFalse();
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(persistedLogs).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse with the organisation's own reason and ask for re-authentication when the token did not confirm the selected organisation")
    void shouldRefuseWithReauth_whenTokenDidNotConfirmTheSelectedOrganisation() {
        when(grantEnforcementService.resolveGatewayGrant(any())).thenReturn(refusedDecision(
                OneIdGrantEnforcementService.GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), immunizationSearch().build());

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_ORGANISATION_UNCONFIRMED)
                    .isEqualTo("ONEID_ORGANISATION_UNCONFIRMED");
            // Signing in again for the selected organisation is what fixes it.
            assertThat(resp.isReauthRequired()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(persistedLogs).isEmpty();
        }
    }

    @Test
    @DisplayName("should send a call bound to the session's grant and refuse one bound to another grant before any socket")
    void shouldRefuseBoundCall_whenSessionGrantIsAnotherGrant() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse bound = client.execute(
                    authenticatedHttpRequest(), immunizationSearch().requireGrantId(42L).build());
            assertThat(bound.isSuccess()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(1);

            OneAccessGatewayResponse other = client.execute(
                    authenticatedHttpRequest(), immunizationSearch().requireGrantId(41L).build());
            assertThat(other.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(other.getPreflightReasonCode()).isEqualTo("GATEWAY_GRANT_CHANGED");
            assertThat(other.isReauthRequired()).isFalse();
            // Nothing sent and no audit row started for the refused call.
            assertThat(requestCounter.get()).isEqualTo(1);
            assertThat(persistedLogs).hasSize(1);
        }
    }

    @Test
    @DisplayName("should refuse dispatch when the grant verified under the dispatch lock is not the grant verified at pre-flight")
    void shouldRefuseDispatch_whenGrantChangesUnderDispatchLock() {
        // A second live grant for the same session (a reconnect that finished between the two checks).
        String otherHandleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("grant-handle-2"));
        OneIdBrowserGrant otherGrant = new OneIdBrowserGrant();
        otherGrant.setId(43L);
        otherGrant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT_ID));
        otherGrant.setGrantHandleSha256(otherHandleSha);
        otherGrant.setSecurityNo(202);
        otherGrant.setExpectedProviderNo("999998");
        otherGrant.setStatus("ACTIVE");
        otherGrant.setSelectedUaoUpi("2.16.840.1.113883.3.239.22.1:UAO-2");
        otherGrant.setProfileGeneration(3L);
        otherGrant.setGatewayGeneration(2L);
        otherGrant.setAccessTokenExpiresAt(fixedNow.plusSeconds(600));
        otherGrant.setEncryptedAccessToken(cipher.seal(
                new OneIdCryptoContext(
                        DEPLOYMENT_ID, "oneid_browser_grant", "encrypted_access_token",
                        otherHandleSha, "grant_access_token"),
                "other-grant-bearer-token"));
        when(grantEnforcementService.resolveGatewayGrant(any()))
                .thenReturn(verifiedDecision(activeGrant))
                .thenReturn(verifiedDecision(otherGrant));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), immunizationSearch().build());

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_GRANT_CHANGED_BEFORE_DISPATCH);
            // The session has a usable grant; asking again is the remedy, not signing in again.
            assertThat(resp.isReauthRequired()).isFalse();
            // Neither grant's token left the process.
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(capturedHeaders).isEmpty();
            // The audit row that was started names the first grant and is closed as refused.
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getGrantId()).isEqualTo(42L);
            assertThat(persistedLogs.get(0).getOutcomeCategory()).isEqualTo("PREFLIGHT_DENIED");
            assertThat(persistedLogs.get(0).getHttpStatus()).isNull();
        }
    }

    @Test
    @DisplayName("should refuse dispatch with the picker's reason and no re-authentication when the session's grant comes to wait at the picker after pre-flight")
    void shouldRefuseDispatchWithoutReauth_whenAuthoritySelectionBecomesPendingUnderDispatchLock() {
        // A reconnect in another window finished its callback between the two checks: the
        // session's step-up grant is now one that waits for the organisation choice.
        when(grantEnforcementService.resolveGatewayGrant(any()))
                .thenReturn(verifiedDecision(activeGrant))
                .thenReturn(refusedDecision(
                        OneIdGrantEnforcementService.GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), immunizationSearch().build());

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            // The same reason and the same signal as the pre-flight check gives for this state.
            assertThat(resp.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_AUTHORITY_SELECTION_PENDING);
            assertThat(resp.isReauthRequired()).isFalse();
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(capturedHeaders).isEmpty();
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getOutcomeCategory()).isEqualTo("PREFLIGHT_DENIED");
        }
    }

    @Test
    @DisplayName("should refuse dispatch with the organisation's reason and ask for re-authentication when the grant's organisation is unconfirmed under the dispatch lock")
    void shouldRefuseDispatchWithReauth_whenOrganisationIsUnconfirmedUnderDispatchLock() {
        when(grantEnforcementService.resolveGatewayGrant(any()))
                .thenReturn(verifiedDecision(activeGrant))
                .thenReturn(refusedDecision(
                        OneIdGrantEnforcementService.GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED));

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), immunizationSearch().build());

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_ORGANISATION_UNCONFIRMED);
            assertThat(resp.isReauthRequired()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(capturedHeaders).isEmpty();
        }
    }

    @Test
    @DisplayName("should send to the request's target origin when the server allowlist holds it and record that origin in the audit row")
    void shouldSendToTargetOrigin_whenOriginIsInServerAllowlist() {
        String liveOrigin = "https://" + GATEWAY_HOST + ":" + serverPort;
        String profileOrigin = "https://profile-gateway.example.test";
        allowGatewayOrigins(Set.of(liveOrigin, profileOrigin));
        // The profile now names an origin nothing listens on; only the request's origin can answer.
        profile.setGatewayBaseOrigin(profileOrigin);

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(
                    authenticatedHttpRequest(), immunizationSearch().targetOrigin(liveOrigin + "/").build());

            assertThat(resp.isSuccess()).isTrue();
            assertThat(requestCounter.get()).isEqualTo(1);
            assertThat(capturedHeaders.get(0).get("authorization")).isEqualTo("Bearer " + RAW_BEARER_TOKEN);
            assertThat(persistedLogs).hasSize(1);
            assertThat(persistedLogs.get(0).getEndpointOrigin()).isEqualTo(liveOrigin);
        }
    }

    @Test
    @DisplayName("should refuse a target origin outside the server allowlist before any socket or audit row")
    void shouldRefuseTargetOrigin_whenOriginIsOutsideServerAllowlist() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(
                    authenticatedHttpRequest(),
                    immunizationSearch().targetOrigin("https://not-listed.example.test").build());

            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED);
            assertThat(resp.getPreflightReasonCode()).isEqualTo("GATEWAY_ORIGIN_REJECTED");
            assertThat(requestCounter.get()).isEqualTo(0);
            assertThat(persistedLogs).isEmpty();
        }
    }

    @Test
    @DisplayName("should keep an error response's body only when the request asks for it and never on the success accessors")
    void shouldRetainErrorBody_onlyWhenRequestAsksForIt() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest.Builder badRequest = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.status")
                    .endpointPath("/dhir/v1/status/400")
                    .requiredClinicalPrivilege("_prevention", "r");

            OneAccessGatewayResponse byDefault = client.execute(authenticatedHttpRequest(), badRequest.build());
            assertThat(byDefault.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.CLIENT_ERROR);
            assertThat(byDefault.getErrorBodyBytes()).isEmpty();
            assertThat(byDefault.getErrorBodyUtf8()).isEmpty();
            assertThat(byDefault.getBodyBytes()).isEmpty();

            OneAccessGatewayResponse retained =
                    client.execute(authenticatedHttpRequest(), badRequest.retainErrorBody(true).build());
            assertThat(retained.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.CLIENT_ERROR);
            assertThat(retained.getErrorBodyUtf8()).contains("RAW_UPSTREAM_ERROR_BODY_400");
            // The success accessors and toString() still never expose it.
            assertThat(retained.getBodyBytes()).isEmpty();
            assertThat(retained.getBodyUtf8()).isEmpty();
            assertThat(retained.toString()).doesNotContain("RAW_UPSTREAM_ERROR_BODY");

            // A success has no error body even when one was asked for.
            OneAccessGatewayResponse success = client.execute(
                    authenticatedHttpRequest(), immunizationSearch().retainErrorBody(true).build());
            assertThat(success.isSuccess()).isTrue();
            assertThat(success.getErrorBodyBytes()).isEmpty();
            assertThat(success.getBodyUtf8()).contains("OperationOutcome");
        }
    }

    @Test
    @DisplayName("should withhold a retained error body when the completion audit could not be written")
    void shouldWithholdRetainedErrorBody_whenCompletionAuditFails() {
        doThrow(new IllegalStateException("audit commit failed")).when(txLogDao).merge(any());

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(),
                    OneAccessGatewayRequest.builder()
                            .httpMethod("GET")
                            .serviceCode("DHIR")
                            .operationName("Immunization.status")
                            .endpointPath("/dhir/v1/status/400")
                            .requiredClinicalPrivilege("_prevention", "r")
                            .retainErrorBody(true)
                            .build());

            assertThat(resp.getHttpStatus()).isEqualTo(400);
            assertThat(resp.getErrorBodyBytes()).isEmpty();
        }
    }

    @Test
    @DisplayName("should raise the response size limit for one request and never read past the hard ceiling")
    void shouldRaiseResponseLimit_withoutPassingHardCeiling() {
        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest.Builder huge = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.huge")
                    .endpointPath("/dhir/v1/huge")
                    .requiredClinicalPrivilege("_prevention", "r");

            // 1.5 MiB under a 2 MiB limit for this call.
            OneAccessGatewayResponse raised = client.execute(
                    authenticatedHttpRequest(), huge.maxResponseBytesOverride(2 * 1024 * 1024).build());
            assertThat(raised.isSuccess()).isTrue();
            assertThat(raised.getBodyBytes()).hasSize(1_500_000);

            // The same body under a limit lowered for this call.
            OneAccessGatewayResponse lowered = client.execute(
                    authenticatedHttpRequest(), huge.maxResponseBytesOverride(1024).build());
            assertThat(lowered.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR);
            assertThat(lowered.getPreflightReasonCode()).isEqualTo(OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE);
            assertThat(lowered.getBodyBytes()).isEmpty();

            // 4.5 MiB with the largest limit a request can name: capped at the 4 MiB ceiling.
            OneAccessGatewayResponse pastCeiling = client.execute(authenticatedHttpRequest(),
                    OneAccessGatewayRequest.builder()
                            .httpMethod("GET")
                            .serviceCode("DHIR")
                            .operationName("Immunization.oversize")
                            .endpointPath("/dhir/v1/oversize")
                            .requiredClinicalPrivilege("_prevention", "r")
                            .maxResponseBytesOverride(Integer.MAX_VALUE)
                            .build());
            assertThat(pastCeiling.getOutcomeCategory())
                    .isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR);
            assertThat(pastCeiling.getPreflightReasonCode())
                    .isEqualTo(OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE);
            assertThat(pastCeiling.getBodyBytes()).isEmpty();
        }
    }

    @Test
    @DisplayName("should reject malformed request options when the request is built")
    void shouldRejectMalformedOptions_whenRequestIsBuilt() {
        assertThatThrownBy(() -> immunizationSearch().targetOrigin("http://provider.example.test").build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> immunizationSearch().targetOrigin("https://user@provider.example.test").build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> immunizationSearch().targetOrigin("https://provider.example.test/fhir").build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("path, query or fragment");
        assertThatThrownBy(() -> immunizationSearch().targetOrigin("https://provider.example.test?x=1").build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> immunizationSearch().requireGrantId(0L).build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> immunizationSearch().maxResponseBytesOverride(0).build())
                .isInstanceOf(IllegalArgumentException.class);

        OneAccessGatewayRequest plain = immunizationSearch().build();
        assertThat(plain.getTargetOrigin()).isNull();
        assertThat(plain.getRequiredGrantId()).isNull();
        assertThat(plain.isRetainErrorBody()).isFalse();
        assertThat(plain.getMaxResponseBytesOverride()).isNull();

        OneAccessGatewayRequest withOrigin =
                immunizationSearch().targetOrigin(" HTTPS://Provider.Example.Test:443/ ").build();
        assertThat(withOrigin.getTargetOrigin()).isEqualTo("https://provider.example.test");
        assertThat(withOrigin.toString()).doesNotContain("provider.example.test");
    }

    @Test
    @DisplayName("should surface AUDIT_COMPLETION_FAILED when completion audit fails across retry attempts")
    void shouldSurfaceAuditFailure_whenCompletionAuditAlwaysThrows() {
        doThrow(new IllegalStateException("audit commit failed")).when(txLogDao).merge(any());

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            OneAccessGatewayResponse resp = client.execute(authenticatedHttpRequest(), gwReq);
            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getOutcomeCategory()).isEqualTo(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR);
            assertThat(resp.getPreflightReasonCode()).isEqualTo("AUDIT_COMPLETION_FAILED");
            assertThat(resp.getBodyBytes()).isEmpty();
        }
    }

    @Test
    @DisplayName("should emit zero secrets or upstream diagnostics in Log4j2 across live loopback 200 and 500 calls")
    void shouldEmitZeroSecretsOrDiagnosticsInLogs_acrossLiveMtlsRoundTrips() throws Exception {
        String prodLog4j2 = Files.readString(Path.of("src/main/resources/log4j2.xml"), StandardCharsets.UTF_8);
        assertThat(prodLog4j2)
                .contains("name=\"org.apache.hc.client5.http.wire\" level=\"warn\"")
                .contains("name=\"org.apache.hc.client5.http.headers\" level=\"warn\"");

        List<String> capturedLogs = new CopyOnWriteArrayList<>();
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        Configuration cfg = ctx.getConfiguration();
        AbstractAppender appender = new AbstractAppender(
                "GwLiveCanaryCapture", null, PatternLayout.createDefaultLayout(), true, null) {
            @Override
            public void append(LogEvent event) {
                capturedLogs.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        String carlosLoggerName = "io.github.carlos_emr.carlos";
        LoggerConfig existingCarlosConfig = cfg.getLoggers().get(carlosLoggerName);
        LoggerConfig targetConfig = existingCarlosConfig != null
                ? existingCarlosConfig
                : new LoggerConfig(carlosLoggerName, Level.DEBUG, true);
        Level prevLevel = targetConfig.getLevel();
        if (existingCarlosConfig == null) {
            cfg.addLogger(carlosLoggerName, targetConfig);
        }
        targetConfig.addAppender(appender, Level.DEBUG, null);
        targetConfig.setLevel(Level.DEBUG);
        ctx.updateLoggers();

        try (OneAccessGatewayClient client = createLoopbackClient(new OneIdFeatureAvailability(() -> "ON"))) {
            client.execute(authenticatedHttpRequest(), OneAccessGatewayRequest.builder()
                    .httpMethod("GET")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization?patient.identifier=9876543210")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build());
            client.execute(authenticatedHttpRequest(), OneAccessGatewayRequest.builder()
                    .httpMethod("POST")
                    .serviceCode("DHIR")
                    .operationName("Immunization.submit")
                    .endpointPath("/dhir/v1/status/500")
                    .bodyUtf8("{\"patient\":\"LIVE_FHIR_BODY_CANARY\"}")
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build());

            String joined = String.join("\n", capturedLogs);
            assertThat(joined)
                    .doesNotContain(RAW_BEARER_TOKEN)
                    .doesNotContain(CLIENT_SECRET)
                    .doesNotContain("9876543210")
                    .doesNotContain("LIVE_FHIR_BODY_CANARY")
                    .doesNotContain("SENSITIVE_UPSTREAM_DIAGNOSTICS_DO_NOT_LOG")
                    .doesNotContain("RAW_UPSTREAM_ERROR_BODY_500");
        } finally {
            targetConfig.removeAppender("GwLiveCanaryCapture");
            if (existingCarlosConfig == null) {
                cfg.removeLogger(carlosLoggerName);
            } else {
                targetConfig.setLevel(prevLevel);
            }
            appender.stop();
            ctx.updateLoggers();
        }
    }

    @Test
    @DisplayName("should enforce _admin.oneid.audit privilege first, bound unfiltered date ranges, and cap page overflow")
    void shouldEnforcePrivilegeFirstBoundDateRangeAndCapPageOverflow_onAdminGatewayLogAction() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq(OneIdPrivileges.ADMIN_AUDIT), eq("r"), eq(null)))
                .thenReturn(false);

        OneIdAdminGatewayLog2Action action = new OneIdAdminGatewayLog2Action(
                new OneIdFeatureAvailability(() -> "ON"),
                securityInfoManager,
                profileLoader,
                txLogDao);

        org.apache.struts2.ActionContext.bind(org.apache.struts2.ActionContext.of(new java.util.HashMap<>()));
        try {
            // Even on POST, privilege check executes FIRST and throws SecurityException.
            MockHttpServletRequest unauthorizedPost = authenticatedHttpRequest();
            unauthorizedPost.setMethod("POST");
            ServletActionContext.setRequest(unauthorizedPost);
            ServletActionContext.setResponse(new MockHttpServletResponse());
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);

            // Authorized GET with huge page & no exact-index filter caps page at 10_000 and sets bounded dates.
            when(securityInfoManager.hasPrivilege(any(), eq(OneIdPrivileges.ADMIN_AUDIT), eq("r"), eq(null)))
                    .thenReturn(true);
            when(txLogDao.findFiltered(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                    .thenReturn(List.of());
            when(txLogDao.countFiltered(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(0L);

            MockHttpServletRequest hugePageReq = authenticatedHttpRequest();
            hugePageReq.setMethod("GET");
            hugePageReq.setParameter("serviceCode", "DHIR");
            hugePageReq.setParameter("page", "99999999");
            ServletActionContext.setRequest(hugePageReq);
            ServletActionContext.setResponse(new MockHttpServletResponse());

            assertThat(action.execute()).isEqualTo("success");
            assertThat(hugePageReq.getAttribute("oneIdGatewayPage")).isEqualTo(10_000);
            assertThat((String) hugePageReq.getAttribute("oneIdFromDate")).isNotBlank();
            assertThat((String) hugePageReq.getAttribute("oneIdToDate")).isNotBlank();
            verify(txLogDao).findFiltered(
                    any(), eq(null), eq(null), eq("DHIR"), eq(null), eq(null),
                    any(Instant.class), any(Instant.class), eq((10_000 - 1) * 50), eq(50));
        } finally {
            org.apache.struts2.ActionContext.clear();
        }
    }

    private static void runKeytool(String... args) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = p.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("keytool failed (" + exit + "): " + output);
        }
    }

    private static KeyStore loadPkcs12(Path path, String password) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(path)) {
            ks.load(in, password.toCharArray());
        }
        return ks;
    }
}
