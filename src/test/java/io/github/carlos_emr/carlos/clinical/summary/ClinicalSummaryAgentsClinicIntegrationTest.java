/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static io.github.carlos_emr.carlos.clinical.summary.ClinicAiTransportIntegrationTest.current;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicAiTransportIntegrationTest.ecKeys;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicAiTransportIntegrationTest.pin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code agent=clinic} from configuration to an answer (design v2, L2): the factory opens the pinned mutual-TLS link, the
 * machine's health is read before the first send, the pre-screen proof is required, and real documents are allowed only with
 * {@code real_documents=local-only} and this adapter. FAKE per-run keys; 127.0.0.1 stands in for the machine.
 */
@Tag("integration")
@Tag("unit")
class ClinicalSummaryAgentsClinicIntegrationTest {
    private static final String PASSWORD = "FAKE-keystore-password";
    private static final String DIGEST = "ab".repeat(32);
    private static final String CODE = "cd".repeat(32);
    private static final String PREFIX = "clinical.ai_summary_generation.";

    @TempDir Path temp;
    private final List<String> served = new CopyOnWriteArrayList<>();
    private HttpsServer server;
    private KeyPair serverKeys;
    private Path keystore;
    private X509Certificate clientCertificate;
    private volatile boolean realTextPermitted = true;
    private volatile String reportedCode = CODE;
    private volatile boolean reportedFence = false;

    @BeforeEach
    void setUp() throws Exception {
        serverKeys = ecKeys();
        KeyPair client = ecKeys();
        clientCertificate = current(client, "FAKE CARLOS client", null);
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry("carlos", client.getPrivate(), PASSWORD.toCharArray(), new Certificate[] {clientCertificate});
        keystore = temp.resolve("carlos-client.p12");
        try (OutputStream output = Files.newOutputStream(keystore)) {
            store.store(output, PASSWORD.toCharArray());
        }
        server = start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpsServer start() throws Exception {
        KeyStore serverStore = KeyStore.getInstance("PKCS12");
        serverStore.load(null, null);
        serverStore.setKeyEntry("ai", serverKeys.getPrivate(), PASSWORD.toCharArray(),
                new Certificate[] {current(serverKeys, "FAKE AI machine", "127.0.0.1")});
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(serverStore, PASSWORD.toCharArray());
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("carlos", clientCertificate);
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        SSLContext context = SSLContext.getInstance("TLSv1.3");
        context.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
        HttpsServer https = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        https.setHttpsConfigurator(new HttpsConfigurator(context) {
            @Override
            public void configure(HttpsParameters parameters) {
                var ssl = context.getDefaultSSLParameters();
                ssl.setNeedClientAuth(true);
                ssl.setProtocols(new String[] {"TLSv1.3"});
                parameters.setSSLParameters(ssl);
            }
        });
        https.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            served.add(exchange.getRequestMethod() + " " + path);
            byte[] request = exchange.getRequestBody().readAllBytes();
            ObjectNode answer = ClinicalSummaryAgentProtocol.JSON.createObjectNode();
            if ("/health".equals(path)) {
                answer.put("service", "carlos-clinic-ai-gateway").put("mode", "local").put("upstream", "ollama-local")
                        .put("model", "qwen3.5:35b").put("digest", DIGEST).put("prescreen", true)
                        .put("prescreen_fence", reportedFence)
                        .put("real_text_permitted", realTextPermitted).put("code_sha256", reportedCode);
            } else {
                JsonNode asked = ClinicalSummaryAgentProtocol.JSON.readTree(request);
                answer.set("contract_version", asked.get("contract_version"));
                answer.set("request_id", asked.get("request_id"));
                answer.put("status", "completed");
                answer.putObject("output").put("overview", "FAKE overview");
                answer.putObject("prescreen").put("sentences", 3).put("calls", 1).put("flagged", 0).put("wrapped", 0);
            }
            byte[] body = ClinicalSummaryAgentProtocol.JSON.writeValueAsBytes(answer);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        https.start();
        return https;
    }

    private Properties clinic() throws Exception {
        Properties properties = new Properties();
        properties.setProperty(PREFIX + "agent", "clinic");
        properties.setProperty(PREFIX + "clinic.address", "127.0.0.1");
        properties.setProperty(PREFIX + "clinic.port", Integer.toString(server.getAddress().getPort()));
        properties.setProperty(PREFIX + "clinic.server_key_sha256", pin(serverKeys));
        properties.setProperty(PREFIX + "clinic.client_keystore", keystore.toString());
        properties.setProperty(PREFIX + "clinic.client_keystore_password", PASSWORD);
        properties.setProperty(PREFIX + "clinic.model_digest", DIGEST);
        properties.setProperty(PREFIX + "clinic.gateway_code_sha256", CODE);
        properties.setProperty(PREFIX + "clinic.prescreen_fence", "false");
        properties.setProperty(PREFIX + "clinic.timeoutSeconds", "10");
        return properties;
    }

    private static ObjectNode documentRequest() {
        ObjectNode request = ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        request.put("contract_version", 1).put("request_id", "FAKE-request-1")
                .put(HttpClinicalSummaryAgent.PRESCREEN_FIELD, HttpClinicalSummaryAgent.PRESCREEN_REQUIRED);
        return request;
    }

    @Test
    void shouldSummariseThroughTheClinicMachine_afterReadingItsHealthOnce() throws Exception {
        ClinicalSummaryAgent agent = ClinicalSummaryAgents.configuredDocument(clinic());
        assertThat(agent.screensDocuments()).isTrue();
        assertThat(agent.displayName()).startsWith("Clinic AI machine (qwen3.5:35b@" + DIGEST.substring(0, 12) + ")");
        assertThat(agent.generate(documentRequest()).path("overview").asText()).isEqualTo("FAKE overview");
        assertThat(ClinicalSummaryAgents.configuredDocument(clinic()).generate(documentRequest())).isNotNull();
        assertThat(served).containsExactly("GET /health", "POST /v1/document-summary", "POST /v1/document-summary");
        assertThat(ClinicalSummaryAgents.clinicAuditIdentity()).isEqualTo("upstream=clinic-ai,model=qwen3.5:35b@"
                + DIGEST.substring(0, 12) + ",server_key=" + pin(serverKeys).substring(0, 12) + ",code=" + CODE.substring(0, 12)
                + ",fence=off");
    }

    @Test
    void shouldSendNoDocument_whenTheMachineRunsTheOtherFenceSetting() throws Exception {
        reportedFence = true;   // the gateway was restarted with the fence on; the freeze measured it off
        ClinicalSummaryAgent agent = ClinicalSummaryAgents.configuredDocument(clinic());
        assertThatThrownBy(() -> agent.generate(documentRequest())).isInstanceOf(IOException.class)
                .hasMessage(ClinicAiExchange.UNAVAILABLE);
        assertThat(served).containsExactly("GET /health");
    }

    @Test
    void shouldSendNoDocument_whenTheMachineRunsAnotherGatewayCode() throws Exception {
        reportedCode = "ef".repeat(32);   // the gateway on the machine changed after the freeze
        ClinicalSummaryAgent agent = ClinicalSummaryAgents.configuredDocument(clinic());
        assertThatThrownBy(() -> agent.generate(documentRequest())).isInstanceOf(IOException.class)
                .hasMessage(ClinicAiExchange.UNAVAILABLE);
        assertThat(served).containsExactly("GET /health");
    }

    @Test
    void shouldSendNoDocument_whenTheMachineDoesNotPermitRealText() throws Exception {
        realTextPermitted = false;
        ClinicalSummaryAgent agent = ClinicalSummaryAgents.configuredDocument(clinic());
        assertThatThrownBy(() -> agent.generate(documentRequest())).isInstanceOf(IOException.class)
                .hasMessage(ClinicAiExchange.UNAVAILABLE);
        assertThat(served).containsExactly("GET /health");
    }

    @Test
    void shouldAlwaysRequireThePrescreen_withTheClinicAdapter() throws Exception {
        Properties properties = clinic();
        properties.setProperty(ClinicalSummaryAgents.REQUIRE_PRESCREEN, "false");
        assertThat(ClinicalSummaryAgents.requirePrescreen(properties)).isTrue();
        properties.setProperty(PREFIX + "agent", "http");
        assertThat(ClinicalSummaryAgents.requirePrescreen(properties)).isFalse();
    }

    @Test
    void shouldPermitRealDocuments_onlyWithLocalOnlyAndTheClinicAdapter() throws Exception {
        // "clinic " (a trailing space, which java.util.Properties keeps) is the clinic adapter, as the freeze-day check reads it.
        for (String agent : List.of("clinic", "clinic ", "http", "ollama", "Clinic", "")) {
            for (String mode : new String[] {null, "local-only", " local-only ", "LOCAL-ONLY", "true", "local"}) {
                Properties properties = new Properties();
                if (!agent.isEmpty()) properties.setProperty(PREFIX + "agent", agent);
                if (mode != null) properties.setProperty(ClinicalSummaryAgents.REAL_DOCUMENTS, mode);
                boolean expected = "clinic".equals(agent.trim()) && mode != null && "local-only".equals(mode.trim());
                assertThat(ClinicalSummaryAgents.realDocumentsPermitted(properties)).as(agent + "/" + mode).isEqualTo(expected);
            }
        }
    }

    @Test
    void shouldRefuseAnUnsafeClinicConfiguration_withFixedMessages() throws Exception {
        record Case(String key, String value) { }
        for (Case bad : List.of(new Case("clinic.address", "8.8.8.8"), new Case("clinic.address", "ai.clinic.lan"),
                new Case("clinic.server_key_sha256", "short"), new Case("clinic.client_keystore", "relative.p12"),
                new Case("clinic.client_keystore_password", "wrong-FAKE-password"), new Case("clinic.model_digest", ""),
                new Case("clinic.gateway_code_sha256", ""), new Case("clinic.gateway_code_sha256", "CD".repeat(32)),
                new Case("clinic.prescreen_fence", ""), new Case("clinic.prescreen_fence", "TRUE"),
                new Case("clinic.prescreen_fence", "off"),
                new Case("clinic.port", "eleven"), new Case("clinic.port", "70000"))) {
            Properties properties = clinic();
            properties.setProperty(PREFIX + bad.key(), bad.value());
            assertThatThrownBy(() -> ClinicalSummaryAgents.configuredDocument(properties)).as(bad.toString())
                    .isInstanceOf(IllegalArgumentException.class)
                    .satisfies(error -> assertThat(error.getMessage()).doesNotContain(PASSWORD)
                            .doesNotContain("wrong-FAKE-password").doesNotContain(temp.toString()));
        }
        assertThat(served).isEmpty();
    }

    @Test
    void shouldUseTheClinicMachineForTheChartRoute_too() throws Exception {
        assertThat(ClinicalSummaryAgents.configured(clinic()).displayName()).startsWith("Clinic AI machine");
    }
}
