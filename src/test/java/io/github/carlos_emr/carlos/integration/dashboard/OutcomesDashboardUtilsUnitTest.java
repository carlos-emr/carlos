/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorQueryHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link OutcomesDashboardUtils#sendProviderIndicatorData}, the helper that makes
 * the outbound HTTPS POST behind the shared outcomes dashboard refresh (issues #5335, #6659, #6820).
 *
 * <p>The destination is a loopback {@link HttpsServer} created per test, so the real TLS HTTP client
 * path runs and nothing leaves the machine.</p>
 *
 * @since 2026-11-26
 */
@Tag("unit")
@DisplayName("OutcomesDashboardUtils.sendProviderIndicatorData")
class OutcomesDashboardUtilsUnitTest extends CarlosUnitTestBase {

    private static final String SEND_URL = "shared_outcomes_dashboard_send_url";
    private static final String CLINIC_ID = "shared_outcomes_dashboard_clinic_id";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static SSLContext loopbackSslContext;

    private HttpsServer destination;
    private final List<Map<String, String>> received = new CopyOnWriteArrayList<>();
    private volatile int answerWith = 200;
    private String originalSendUrl;
    private String originalClinicId;
    private Object originalDashboardManager;
    private Object originalClinicDao;
    private Object originalUserPropertyDao;
    private Object originalHttpClientFactory;

    private LoggedInInfo login;
    private Provider provider;
    private DashboardManager dashboards;
    private ClinicDAO clinicDao;
    private UserPropertyDAO userPropertyDao;
    private IndicatorTemplate template;

    @BeforeAll
    static void generateLoopbackTlsContext(@TempDir Path tempDir) throws Exception {
        Path keystorePath = tempDir.resolve("loopback-outcomes.p12");
        char[] password = "changeit".toCharArray();
        Process proc = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "loopback",
                "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12",
                "-keystore", keystorePath.toString(),
                "-storepass", "changeit",
                "-dname", "CN=127.0.0.1",
                "-ext", "SAN=ip:127.0.0.1",
                "-validity", "1")
                .redirectErrorStream(true)
                .start();
        String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(proc.waitFor()).as("keytool output: %s", output).isZero();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystorePath)) {
            ks.load(in, password);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, password);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        loopbackSslContext = SSLContext.getInstance("TLS");
        loopbackSslContext.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
    }

    @BeforeEach
    void startDestinationAndWireTheHelper() throws Exception {
        destination = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        destination.setHttpsConfigurator(new HttpsConfigurator(loopbackSslContext));
        destination.createContext(
                "/send",
                exchange -> {
                    String body;
                    try (InputStream in = exchange.getRequestBody()) {
                        body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                    received.add(form(body));
                    byte[] reply = "synthetic destination reply".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(answerWith, reply.length);
                    exchange.getResponseBody().write(reply);
                    exchange.close();
                });
        destination.start();

        CarlosProperties props = CarlosProperties.getInstance();
        originalSendUrl = props.getProperty(SEND_URL);
        originalClinicId = props.getProperty(CLINIC_ID);
        props.setProperty(CLINIC_ID, "TEST_CLINIC_5335");

        dashboards = createAndRegisterMock(DashboardManager.class);
        // Parsing an indicator template loads the dashboard handlers, which bind this bean statically.
        createAndRegisterMock(DemographicExtDao.class);
        clinicDao = createAndRegisterMock(ClinicDAO.class);
        Clinic clinic = new Clinic();
        clinic.setClinicName("Synthetic Clinic");
        when(clinicDao.getClinic()).thenReturn(clinic);

        userPropertyDao = createAndRegisterMock(UserPropertyDAO.class);
        setSharingPreference("yes");

        // The helper binds these beans in static fields when it is first loaded; point them at
        // this test's mocks whichever test loaded it first, and put the originals back afterwards.
        originalDashboardManager = ReflectionTestUtils.getField(OutcomesDashboardUtils.class, "dashboardManager");
        originalClinicDao = ReflectionTestUtils.getField(OutcomesDashboardUtils.class, "clinicDao");
        originalUserPropertyDao = ReflectionTestUtils.getField(OutcomesDashboardUtils.class, "userPropertyDao");
        originalHttpClientFactory = ReflectionTestUtils.getField(OutcomesDashboardUtils.class, "httpClientFactory");
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "dashboardManager", dashboards);
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "clinicDao", clinicDao);
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "userPropertyDao", userPropertyDao);
        Supplier<CloseableHttpClient> testClientFactory = () -> HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setTlsSocketStrategy(ClientTlsStrategyBuilder.create()
                                .setSslContext(loopbackSslContext)
                                .buildClassic())
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(OutcomesDashboardUtils.CONNECT_TIMEOUT)
                                .setSocketTimeout(OutcomesDashboardUtils.SOCKET_TIMEOUT)
                                .build())
                        .build())
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(OutcomesDashboardUtils.CONNECTION_REQUEST_TIMEOUT)
                        .setResponseTimeout(OutcomesDashboardUtils.RESPONSE_TIMEOUT)
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .build();
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "httpClientFactory", testClientFactory);

        login = mock(LoggedInInfo.class);
        provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Synthetic");
        provider.setLastName("Provider");
        template = new IndicatorTemplate();
        template.setId(17);
        template.setName("Local indicator name");
        template.setShared(true);
        template.setActive(true);
        template.setTemplate(sharedTemplate());
    }

    @AfterEach
    void stopDestinationAndRestoreTheHelper() {
        if (destination != null) destination.stop(0);
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "dashboardManager", originalDashboardManager);
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "clinicDao", originalClinicDao);
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "userPropertyDao", originalUserPropertyDao);
        ReflectionTestUtils.setField(OutcomesDashboardUtils.class, "httpClientFactory", originalHttpClientFactory);
        restore(SEND_URL, originalSendUrl);
        restore(CLINIC_ID, originalClinicId);
    }

    private void setSharingPreference(String value) {
        if (value == null) {
            when(userPropertyDao.getProp("999998", UserProperty.DASHBOARD_SHARE)).thenReturn(null);
        } else {
            UserProperty prop = new UserProperty();
            prop.setName(UserProperty.DASHBOARD_SHARE);
            prop.setValue(value);
            when(userPropertyDao.getProp("999998", UserProperty.DASHBOARD_SHARE)).thenReturn(prop);
        }
    }

    private static void restore(String key, String value) {
        if (value == null) CarlosProperties.getInstance().remove(key);
        else CarlosProperties.getInstance().setProperty(key, value);
    }

    private void configureDestination() {
        CarlosProperties.getInstance()
                .setProperty(SEND_URL, "https://127.0.0.1:" + destination.getAddress().getPort() + "/send");
    }

    /** Builds the panel text the way the production query handler does. */
    private void producePanel(String... labelsAndValues) {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        for (int i = 0; i < labelsAndValues.length; i += 2) {
            row.put(labelsAndValues[i], Integer.valueOf(labelsAndValues[i + 1]));
        }
        IndicatorBean panel = new IndicatorBean();
        panel.setOriginalJsonPlots(IndicatorQueryHandler.createOriginalGraphPlots(List.of(row)));
        when(dashboards.getIndicatorPanelForProvider(any(), eq("999998"), anyInt())).thenReturn(panel);
    }

    /** A real indicator template with the shared-dashboard name, data id and label mapping. */
    private static String sharedTemplate() {
        try (InputStream in = OutcomesDashboardUtilsUnitTest.class
                .getResourceAsStream("/indicatorXMLTemplates/influenza_test.xml")) {
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return xml.replace(
                    "</indicatorTemplateXML>",
                    "<shared>true</shared>"
                            + "<sharedMetricSetName>Synthetic Metric Set</sharedMetricSetName>"
                            + "<sharedMetricDataId>Status</sharedMetricDataId>"
                            + "<sharedMappings><sharedMapping fromLabel=\"Local label\" toLabel=\"Shared label\"/>"
                            + "</sharedMappings></indicatorTemplateXML>");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> form(String body) {
        return Stream.of(body.split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(
                        p -> URLDecoder.decode(p[0], StandardCharsets.UTF_8),
                        p -> URLDecoder.decode(p[1], StandardCharsets.UTF_8)));
    }

    @Test
    void shouldRefuseToShareMetrics_whenClinicConfigurationIsMissing() {
        configureDestination();
        producePanel("Local label", "7");
        when(clinicDao.getClinic()).thenReturn(null);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("clinic configuration is unavailable");
        assertThat(received).isEmpty();
    }

    @Test
    @DisplayName("posts the mapped metric set over HTTPS to the configured destination and audits success")
    void shouldPostMappedMetricSet_whenDestinationAccepts() throws Exception {
        configureDestination();
        producePanel("Local label", "7", "Prévention 血圧", "3");

        try (var capture = LogCapture.forLogger(OutcomesDashboardUtils.class)) {
            assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isTrue();
            assertThat(capture.messages()).contains("Shared outcomes dashboard accepted the metric set with HTTP status 200");
            assertThat(String.join("\n", capture.messages()))
                    .doesNotContain("TEST_CLINIC_5335", "999998", "Synthetic Metric Set", "synthetic destination reply");
        }
        assertThat(received).hasSize(1);
        assertThat(received.get(0)).containsEntry("version", "1.1");
        JsonNode data = JSON.readTree(received.get(0).get("data"));
        assertThat(data.at("/clinic/identifier").asText()).isEqualTo("TEST_CLINIC_5335");
        assertThat(data.at("/metricOwner/username").asText()).isEqualTo("999998");
        assertThat(data.at("/metricSet/name").asText()).isEqualTo("Synthetic Metric Set");
        assertThat(data.at("/metricSet/date").asText()).isNotBlank();
        JsonNode points = data.at("/metricSet/metricData");
        assertThat(points).hasSize(2);
        assertThat(points.get(0).at("/name/0/identifier").asText()).isEqualTo("Status");
        assertThat(points.get(0).at("/name/0/label").asText()).isEqualTo("Shared label");
        assertThat(points.get(0).get("value").asInt()).isEqualTo(7);
        assertThat(points.get(1).at("/name/0/label").asText()).isEqualTo("Prévention 血圧");
        logActionMock.verify(() -> LogAction.addLog(
                eq(login), eq(LogConst.EXPORT), eq("shared_outcomes_dashboard"), eq("17"), eq(null),
                eq("targetProvider=999998; templateId=17; outcome=http_200")));
    }

    @Test
    @DisplayName("refuses cleartext http:// send URLs and records an audit entry")
    void shouldRefusePublication_whenSendUrlUsesCleartextHttp() throws Exception {
        CarlosProperties.getInstance()
                .setProperty(SEND_URL, "http://127.0.0.1:" + destination.getAddress().getPort() + "/send");
        producePanel("Local label", "7");

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();
        assertThat(received).isEmpty();
        verifyNoInteractions(dashboards);
        logActionMock.verify(() -> LogAction.addLog(
                eq(login), eq(LogConst.EXPORT), eq("shared_outcomes_dashboard"), eq("17"), eq(null),
                eq("targetProvider=999998; templateId=17; outcome=refused_non_https_url")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"no", "false", "0", "disabled"})
    @DisplayName("refuses publication when the target provider has not opted into dashboard sharing")
    void shouldRefusePublication_whenProviderOptedOut(String prefValue) throws Exception {
        configureDestination();
        setSharingPreference(prefValue);

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();
        assertThat(received).isEmpty();
        verifyNoInteractions(dashboards);
        logActionMock.verify(() -> LogAction.addLog(
                eq(login), eq(LogConst.EXPORT), eq("shared_outcomes_dashboard"), eq("17"), eq(null),
                eq("targetProvider=999998; templateId=17; outcome=refused_sharing_disabled")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"yes", "YES", "true", "TRUE"})
    @DisplayName("accepts provider opt-in values yes and true (case-insensitive)")
    void shouldAcceptOptInPreference_whenYesOrTrue(String prefValue) {
        setSharingPreference(prefValue);
        assertThat(OutcomesDashboardUtils.isDashboardSharingEnabled(userPropertyDao, "999998")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unshared", "inactive"})
    @DisplayName("refuses publication when indicator template is not both shared and active")
    void shouldRefusePublication_whenTemplateIsUnsharedOrInactive(String state) throws Exception {
        configureDestination();
        if ("unshared".equals(state)) {
            template.setShared(false);
        } else {
            template.setActive(false);
        }

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();
        assertThat(received).isEmpty();
        verifyNoInteractions(dashboards);
        logActionMock.verify(() -> LogAction.addLog(
                eq(login), eq(LogConst.EXPORT), eq("shared_outcomes_dashboard"), eq("17"), eq(null),
                eq("targetProvider=999998; templateId=17; outcome=refused_template_not_shared_active")));
    }

    @Test
    @DisplayName("builds default HttpClient with bounded connect, socket, connection-request, and response timeouts")
    void shouldConfigureBoundedTimeouts_onDefaultHttpClient() throws IOException {
        assertThat(OutcomesDashboardUtils.CONNECT_TIMEOUT.toSeconds()).isBetween(1L, 15L);
        assertThat(OutcomesDashboardUtils.SOCKET_TIMEOUT.toSeconds()).isBetween(1L, 30L);
        assertThat(OutcomesDashboardUtils.CONNECTION_REQUEST_TIMEOUT.toSeconds()).isBetween(1L, 15L);
        assertThat(OutcomesDashboardUtils.RESPONSE_TIMEOUT.toSeconds()).isBetween(1L, 30L);
        try (CloseableHttpClient client = OutcomesDashboardUtils.buildDefaultHttpClient()) {
            assertThat(client).isNotNull();
            Object defaultConfig = ReflectionTestUtils.getField(client, "defaultConfig");
            assertThat(defaultConfig).isInstanceOf(RequestConfig.class);
            RequestConfig rc = (RequestConfig) defaultConfig;
            assertThat(rc.getConnectionRequestTimeout()).isEqualTo(OutcomesDashboardUtils.CONNECTION_REQUEST_TIMEOUT);
            assertThat(rc.getResponseTimeout()).isEqualTo(OutcomesDashboardUtils.RESPONSE_TIMEOUT);
        }
    }

    @ParameterizedTest(name = "HTTP {0} from the destination is not reported as published")
    @ValueSource(ints = {400, 403, 500, 503})
    @DisplayName("reports failure when the destination answers outside 2xx")
    void shouldReturnFalse_whenDestinationAnswersWithAnError(int status) throws Exception {
        configureDestination();
        answerWith = status;
        producePanel("Local label", "7");

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();
        assertThat(received).hasSize(1);
        logActionMock.verify(() -> LogAction.addLog(
                eq(login), eq(LogConst.EXPORT), eq("shared_outcomes_dashboard"), eq("17"), eq(null),
                eq("targetProvider=999998; templateId=17; outcome=http_" + status)));
    }

    @Test
    @DisplayName("does not follow a redirect, so a login page answering 200 is not an accepted metric set")
    void shouldReturnFalse_whenDestinationRedirects() throws Exception {
        configureDestination();
        destination.createContext("/moved", exchange -> {
            exchange.getResponseHeaders().add("Location", "/send");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        CarlosProperties.getInstance().setProperty(SEND_URL,
                "https://127.0.0.1:" + destination.getAddress().getPort() + "/moved");
        producePanel("Local label", "7");

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();

        assertThat(received).as("the redirect target must never be requested").isEmpty();
    }

    @Test
    @DisplayName("propagates a transport failure so the caller can report it")
    void shouldThrow_whenDestinationIsUnreachable() throws IOException {
        configureDestination();
        destination.stop(0);
        producePanel("Local label", "7");

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template))
                .isInstanceOf(IOException.class);
    }

    @ParameterizedTest(name = "send url {0}")
    @ValueSource(strings = {"", "   "})
    @DisplayName("sends nothing and computes nothing when no destination is configured")
    void shouldNotSend_whenDestinationIsNotConfigured(String configured) throws Exception {
        CarlosProperties.getInstance().setProperty(SEND_URL, configured);

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();

        assertThat(received).isEmpty();
        verifyNoInteractions(dashboards);
    }

    @Test
    @DisplayName("sends nothing when the destination property is absent")
    void shouldNotSend_whenDestinationPropertyIsAbsent() throws Exception {
        CarlosProperties.getInstance().remove(SEND_URL);

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();

        verifyNoInteractions(dashboards);
    }

    @Test
    @DisplayName("sends nothing for an unknown provider")
    void shouldNotSend_whenProviderIsUnknown() throws Exception {
        configureDestination();

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, null, template)).isFalse();

        assertThat(received).isEmpty();
        verifyNoInteractions(dashboards);
    }

    @Test
    @DisplayName("sends nothing when the indicator panel is not produced (no drilldown right)")
    void shouldNotSend_whenIndicatorPanelIsNotProduced() throws Exception {
        configureDestination();
        when(dashboards.getIndicatorPanelForProvider(any(), eq("999998"), anyInt())).thenReturn(null);

        assertThat(OutcomesDashboardUtils.sendProviderIndicatorData(login, provider, template)).isFalse();

        assertThat(received).isEmpty();
    }
}
