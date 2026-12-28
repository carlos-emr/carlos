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
package io.github.carlos_emr.carlos.integration.oneid.audit;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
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
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;

import java.io.InputStream;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tier 5 synthetic canary redaction scan covering all 10 mandatory ONE ID &amp; ONE Access Gateway
 * canaries ({@code CANARY_CODE}, {@code CANARY_ACCESS}, {@code CANARY_ID_HINT}, {@code CANARY_SUB},
 * {@code CANARY_NONCE}, {@code CANARY_VERIFIER}, {@code CANARY_JSESSIONID},
 * {@code CANARY_GTWY_SECRET}, {@code CANARY_PATIENT_HIN_QUERY}, {@code CANARY_FHIR_BODY}), paired
 * with a positive-control detector test proving the scanner detects any simulated leak.
 *
 * @since 2026-12-05
 */
@Isolated
@Tag("unit")
@DisplayName("Tier 5 synthetic canary redaction scan and edge telemetry contracts")
class OneIdCanaryLogRedactionUnitTest extends CarlosUnitTestBase {

    private static final List<String> ALL_CANARIES = List.of(
            "CANARY_CODE_9a8b7c",
            "CANARY_ACCESS_1d2e3f",
            "CANARY_ID_HINT_4g5h6i",
            "CANARY_SUB_7j8k9l",
            "CANARY_NONCE_0m1n2o",
            "CANARY_VERIFIER_3p4q5r",
            "CANARY_JSESSIONID_6s7t8u",
            "CANARY_GTWY_SECRET_9v0w1x",
            "CANARY_PATIENT_HIN_QUERY_2y3z4a",
            "CANARY_FHIR_BODY_5b6c7d");

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("should detect any canary leak in the positive-control canary scanner test")
    void shouldDetectCanaryInPositiveControl_whenLeakSimulated() {
        List<String> leaked = scanForCanaries(List.of(
                "clean log entry",
                "simulated accidental leak: patient=" + ALL_CANARIES.get(8)));
        assertThat(leaked).containsExactly(ALL_CANARIES.get(8));
    }

    @Test
    @DisplayName("should contain zero canaries across real OneAccessGatewayClient.execute(), audit rows, session logs, and Log4j2")
    void shouldContainZeroCanaries_acrossGatewayAuditRequestResponseConfigAndLogs() throws Exception {
        Path ksDir = tempDir.resolve("ks");
        Files.createDirectories(ksDir);
        Path clientP12 = ksDir.resolve("canary-gw.p12");
        String ksUnlock = ALL_CANARIES.get(5);
        runKeytoolWithEnv(
                Map.of("ONEID_CANARY_STORE", ksUnlock),
                "-genkeypair", "-alias", "gw-mtls", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=canary-clinic-mtls",
                "-validity", "365",
                "-storetype", "PKCS12", "-keystore", clientP12.toString(),
                "-storepass:env", "ONEID_CANARY_STORE", "-keypass:env", "ONEID_CANARY_STORE");
        Files.setPosixFilePermissions(clientP12, PosixFilePermissions.fromString("rw-------"));

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(clientP12)) {
            ks.load(in, ksUnlock.toCharArray());
        }
        X509Certificate cert = (X509Certificate) ks.getCertificate("gw-mtls");
        Instant now = cert.getNotBefore().toInstant().plusSeconds(3600);
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);

        List<String> capturedLogMessages = new CopyOnWriteArrayList<>();
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        Configuration cfg = ctx.getConfiguration();
        AbstractAppender appender = new AbstractAppender(
                "OneIdCanaryCapture", null, PatternLayout.createDefaultLayout(), true, null) {
            @Override
            public void append(LogEvent event) {
                capturedLogMessages.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        LoggerConfig rootConfig = cfg.getRootLogger();
        Level previousLevel = rootConfig.getLevel();
        rootConfig.addAppender(appender, Level.DEBUG, null);
        rootConfig.setLevel(Level.DEBUG);
        ctx.updateLoggers();

        try (ClinicalStartupCoordinator coordinator = new ClinicalStartupCoordinator(() -> false, () -> {})) {
            coordinator.start();

            String deploymentId = "dep-on";
            String gatewayOrigin = "https://provider.pst.ehealthontario.ca";
            OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, new SecureRandom()));
            OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                    deploymentId,
                    Set.of("https://login.pst.oneid.ehealthontario.ca"),
                    Set.of(gatewayOrigin),
                    ksDir,
                    ksDir,
                    null,
                    "https://emr.example.ca/carlos",
                    true);
            OneIdKeystoreAccess keystoreAccess = new OneIdKeystoreAccess(trustRoots, fixedClock);

            OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(deploymentId, OneIdEnvironment.PST);
            profile.setGatewayBaseOrigin(gatewayOrigin);
            profile.setGatewayClientId("gw-client-canary");
            profile.setGatewayMtlsKeystorePath(clientP12.getFileName().toString());
            profile.setGatewayMtlsKeyAlias("gw-mtls");
            profile.setGatewayConnectTimeoutSeconds(1);
            profile.setGatewayReadTimeoutSeconds(1);
            profile.setGatewaySubscribedProductVersions(Map.of("DHIR", "1.0.0.0"));

            OneIdProfileConfig profileConfig = new OneIdProfileConfig();
            profileConfig.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
            profileConfig.setProfileStatus("ACTIVE");
            profileConfig.setProfileGeneration(1L);
            profileConfig.setGatewayEnabled(true);
            profileConfig.setGatewayModeGeneration(1L);
            profileConfig.setActiveProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(profile));

            OneIdProfileRuntimeLoader.ProfileSecrets secrets = new OneIdProfileRuntimeLoader.ProfileSecrets(
                    null, null, null, null, null, ksUnlock, ALL_CANARIES.get(7));
            OneIdFeatureAvailability onAvailability = new OneIdFeatureAvailability(() -> "ON");
            OneIdProfileRuntimeLoader profileLoader = new OneIdProfileRuntimeLoader(
                    mock(OneIdProfileConfigDao.class), trustRoots, onAvailability, cipher, null);
            profileConfig.setEncryptedSecretsJson(profileLoader.encryptSecrets(deploymentId, secrets));

            String grantHandleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("canary-grant-handle"));
            OneIdBrowserGrant activeGrant = new OneIdBrowserGrant();
            activeGrant.setId(99L);
            activeGrant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
            activeGrant.setGrantHandleSha256(grantHandleSha);
            activeGrant.setSecurityNo(10);
            activeGrant.setExpectedProviderNo("999998");
            activeGrant.setStatus("ACTIVE");
            activeGrant.setSelectedUaoUpi("UAO:1");
            activeGrant.setProfileGeneration(1L);
            activeGrant.setGatewayGeneration(1L);
            activeGrant.setAccessTokenExpiresAt(now.plusSeconds(300));
            activeGrant.setEncryptedAccessToken(cipher.seal(
                    new OneIdCryptoContext(
                            deploymentId, "oneid_browser_grant", "encrypted_access_token",
                            grantHandleSha, "grant_access_token"),
                    ALL_CANARIES.get(1))); // CANARY_ACCESS

            OneIdGrantEnforcementService grantEnforcement = mock(OneIdGrantEnforcementService.class);
            when(grantEnforcement.resolveGatewayGrant(any()))
                    .thenReturn(new OneIdGrantEnforcementService.GatewayGrantDecision(
                            new OneIdGrantEnforcementService.VerifiedGatewayGrant(profileConfig, profile, activeGrant),
                            null));

            SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
            when(securityInfoManager.hasPrivilege(any(), eq("_prevention"), eq("r"), any())).thenReturn(true);
            when(securityInfoManager.hasPrivilege(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null))).thenReturn(true);

            CdsImportMaintenanceService cdsMaintenance = mock(CdsImportMaintenanceService.class);
            when(cdsMaintenance.isClinicalAccessBlocked()).thenReturn(false);

            List<OneIdGatewayTransactionLog> persisted = new ArrayList<>();
            OneIdGatewayTransactionLogDao txDao = mock(OneIdGatewayTransactionLogDao.class);
            doAnswer(inv -> {
                OneIdGatewayTransactionLog row = inv.getArgument(0);
                if (row.getId() == null) {
                    row.setId((long) (persisted.size() + 1));
                }
                persisted.add(row);
                return null;
            }).when(txDao).persist(any(OneIdGatewayTransactionLog.class));
            when(txDao.find(any())).thenAnswer(inv -> {
                Long id = inv.getArgument(0);
                return persisted.stream().filter(r -> id.equals(r.getId())).findFirst().orElse(null);
            });

            OneAccessGatewayTransactionLogService txSvc = new OneAccessGatewayTransactionLogService(
                    txDao, mock(OneIdBrowserGrantDao.class), mock(OneIdTokenCleanupQueueDao.class));

            OneAccessGatewayConfig gwConfig = OneAccessGatewayConfig.fromActiveProfile(profile, secrets, trustRoots);

            OneAccessGatewayRequest gwReq = OneAccessGatewayRequest.builder()
                    .httpMethod("POST")
                    .serviceCode("DHIR")
                    .operationName("Immunization.search")
                    .endpointPath("/dhir/v1/Immunization/" + ALL_CANARIES.get(8)
                            + "?patient.identifier=" + ALL_CANARIES.get(8)
                            + "&code=" + ALL_CANARIES.get(0)
                            + "&id_token_hint=" + ALL_CANARIES.get(2))
                    .bodyUtf8("{\"patient\":\"" + ALL_CANARIES.get(9) + "\"}")
                    .productApiKeyOverride("gw-client-canary", ALL_CANARIES.get(7))
                    .requiredClinicalPrivilege("_prevention", "r")
                    .build();

            MockServletContext sc = new MockServletContext();
            sc.setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, coordinator);
            MockHttpServletRequest httpReq = new MockHttpServletRequest(sc, "POST", "/carlos/prevention/dhir");
            LoggedInInfo loggedInInfo = new LoggedInInfo();
            Security sec = new Security();
            sec.setSecurityNo(10);
            sec.setProviderNo("999998");
            loggedInInfo.setLoggedInSecurity(sec);
            Provider prov = new Provider();
            prov.setProviderNo("999998");
            loggedInInfo.setLoggedInProvider(prov);
            httpReq.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);

            // Execute the REAL OneAccessGatewayClient.execute() path (preflight -> recordStart ->
            // mTLS keystore -> grant lock + CANARY_ACCESS decryption -> wire request with
            // CANARY_GTWY_SECRET, CANARY_PATIENT_HIN_QUERY, CANARY_FHIR_BODY -> executePinnedMtls
            // -> warning log + recordCompletion).
            OneAccessGatewayResponse executedResp;
            try (OneAccessGatewayClient gwClient = new OneAccessGatewayClient(
                    onAvailability, profileLoader, grantEnforcement, cipher, keystoreAccess,
                    txSvc, securityInfoManager, cdsMaintenance, new OneIdFederatedDenyLatch(), fixedClock)) {
                executedResp = gwClient.execute(httpReq, gwReq);
            }
            assertThat(persisted).hasSize(1);
            OneIdGatewayTransactionLog executedRow = persisted.get(0);
            assertThat(executedRow.getCompletedAt()).isNotNull();
            assertThat(executedRow.getEndpointPath()).isEqualTo("/dhir/v1/Immunization/{id}");

            byte[] fhirPayload = ("{\"resourceType\":\"OperationOutcome\",\"issue\":[{"
                    + "\"severity\":\"error\",\"code\":\"forbidden\","
                    + "\"diagnostics\":\"" + ALL_CANARIES.get(9) + "\"}]}")
                    .getBytes(StandardCharsets.UTF_8);
            String issueCode = OneAccessGatewayClient.extractStructuralFhirOperationOutcomeCode(
                    fhirPayload, "application/fhir+json");
            assertThat(issueCode).isEqualTo("forbidden");

            org.springframework.mock.web.MockHttpSession canarySession =
                    new org.springframework.mock.web.MockHttpSession(null, ALL_CANARIES.get(6));
            UserSessionManagerImpl sessionManager = new UserSessionManagerImpl();
            sessionManager.registerUserSession(9910, canarySession);
            sessionManager.unregisterUserSession(9910, canarySession);

            List<String> inspectedCorpus = new ArrayList<>();
            inspectedCorpus.add(gwConfig.toString());
            inspectedCorpus.add(gwReq.toString());
            inspectedCorpus.add(gwReq.getAuditEndpointPath());
            inspectedCorpus.add(executedResp.toString());
            inspectedCorpus.add(executedResp.getBodyUtf8());
            inspectedCorpus.add(executedRow.getEndpointPath());
            inspectedCorpus.add(String.valueOf(executedRow.getFhirIssueCode()));
            inspectedCorpus.add(String.valueOf(executedRow.getOperationName()));
            inspectedCorpus.add(String.valueOf(executedRow.getSupportRef()));
            inspectedCorpus.add(String.valueOf(executedRow.getXRequestId()));
            inspectedCorpus.add(issueCode);
            inspectedCorpus.addAll(capturedLogMessages);

            assertThat(scanForCanaries(inspectedCorpus)).isEmpty();
        } finally {
            rootConfig.removeAppender("OneIdCanaryCapture");
            rootConfig.setLevel(previousLevel);
            appender.stop();
            ctx.updateLoggers();
        }
    }

    @Test
    @DisplayName("should enforce edge and telemetry redaction contracts across Tomcat, nginx, ModSecurity, and web.xml")
    void shouldEnforceZeroCanaryTelemetryRedaction_inEdgeAndWebConfigs() throws Exception {
        String tomcatXml = Files.readString(
                Path.of(".devcontainer/development/config/tomcat/conf/server.xml"), StandardCharsets.UTF_8);
        assertThat(tomcatXml).contains("%m %U %H").doesNotContain("&quot;%r&quot;");

        // carlos-emr-limits.conf and carlos-emr-site-http.conf are conffiles releases have shipped,
        // so the ONE ID declarations the site needs (this log format among them) live in
        // carlos-emr-oneid-http.conf.
        String nginxLimits = Files.readString(
                Path.of("debian/assets/nginx/conf.d/carlos-emr-oneid-http.conf"), StandardCharsets.UTF_8);
        String activeNginxLimits = nginxLimits.lines()
                .filter(l -> !l.trim().startsWith("#"))
                .collect(Collectors.joining("\n"));
        assertThat(activeNginxLimits)
                .contains("log_format carlos_query_free")
                .contains("$request_method $uri $server_protocol")
                .doesNotContain("$http_referer");

        String nginxSite = Files.readString(
                Path.of("debian/assets/nginx/carlos-emr.conf"), StandardCharsets.UTF_8);
        assertThat(nginxSite)
                .contains("large_client_header_buffers 4 16k;")
                .contains("carlos_query_free;");

        String modsecBefore = Files.readString(
                Path.of("debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"),
                StandardCharsets.UTF_8);
        // Match each complete rule. Other endpoints have their own, unrelated audit policies.
        List<String> rules = modsecBefore.replace("\\\r\n", "").replace("\\\n", "").lines()
                .map(String::strip).filter(line -> line.startsWith("SecRule ")).toList();
        assertThat(rules).filteredOn(line -> line.contains("\"id:1091,")).singleElement().asString()
                .contains("/oneId", "ctl:auditEngine=Off").doesNotContain("ctl:auditLogParts=");
        assertThat(rules).filteredOn(line -> line.contains("\"id:1092,")).singleElement().asString()
                .contains("/oneId/callback");
        assertThat(rules).filteredOn(line -> line.contains("\"id:1093,")).singleElement().asString()
                .contains("/oneId/backchannelLogout");
        assertThat(rules).filteredOn(line -> line.contains("\"id:1094,")).singleElement().asString()
                .contains("/logout", "ctl:auditEngine=Off").doesNotContain("ctl:auditLogParts=");

        String webXml = Files.readString(
                Path.of("src/main/webapp/WEB-INF/web.xml"), StandardCharsets.UTF_8);
        assertThat(webXml)
                .contains("<param-name>url-exclude-pattern</param-name>")
                .contains("<param-value>/oneId/.*|/fhir/r4/.*</param-value>");
    }

    private static void runKeytoolWithEnv(Map<String, String> envVars, String... args) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
        cmd.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        pb.environment().putAll(envVars);
        Process p = pb.start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = p.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("keytool failed (" + exit + "): " + output);
        }
    }

    private static List<String> scanForCanaries(List<String> outputs) {
        List<String> hits = new ArrayList<>();
        for (String canary : ALL_CANARIES) {
            for (String text : outputs) {
                if (text != null && text.contains(canary)) {
                    hits.add(canary);
                    break;
                }
            }
        }
        return hits;
    }
}
