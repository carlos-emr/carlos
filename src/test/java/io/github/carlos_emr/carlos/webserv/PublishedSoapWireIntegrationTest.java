/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.utility.xml.StrictXmlValidationHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.jaxws.JaxWsServerFactoryBean;
import org.apache.cxf.message.FaultMode;
import org.apache.cxf.message.MessageContentsList;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.cxf.transport.servlet.CXFNonSpringServlet;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.token.UsernameToken;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/**
 * Exercise the published contracts through Tomcat and CXF without a database. The invoker
 * records dispatch and returns an empty synthetic result. No clinical methods run. Compare
 * HTTP payloads after replacing only the server's ephemeral authority in WSDL addresses.
 */
@Tag("integration")
@Tag("xml")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PublishedSoapWireIntegrationTest {
    private static final String NS = "http://ws.oscarehr.org/";
    private static final String VALID = "fixture-only";
    private final Tomcat tomcat = new Tomcat();
    private final List<Server> servers = new ArrayList<>();
    private final ConcurrentLinkedQueue<String> invocations = new ConcurrentLinkedQueue<>();
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final Map<String, String> observations = new TreeMap<>();
    private String authority;

    @BeforeAll
    void start(@TempDir Path work) throws Exception {
        tomcat.setBaseDir(work.toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);
        Context context = tomcat.addContext("/carlos", Files.createDirectory(work.resolve("web")).toString());
        context.setParentClassLoader(getClass().getClassLoader());
        var servlet = new CXFNonSpringServlet();
        Tomcat.addServlet(context, "cxf", servlet).setLoadOnStartup(1);
        context.addServletMappingDecoded("/ws/*", "cxf");
        tomcat.start();
        int port = tomcat.getConnector().getLocalPort();
        assertThat(port).isPositive();
        authority = "http://127.0.0.1:" + port;
        configureBus(servlet.getBus());

        var authentication = authentication();
        for (var endpoint : PublishedWsdlContractUnitTest.endpoints().toList()) {
            Object[] args = endpoint.get();
            String service = (String) args[0];
            var factory = new JaxWsServerFactoryBean();
            factory.setBus(servlet.getBus());
            factory.setAddress("/" + service);
            factory.setServiceClass((Class<?>) args[1]);
            factory.setWsdlURL("classpath:" + args[2]);
            factory.getInInterceptors().add(new SoapRequestGuardInInterceptor());
            if (secured(service)) factory.getInInterceptors().add(authentication);
            factory.setInvoker((exchange, input) -> {
                String name = exchange.getBindingOperationInfo().getName().getLocalPart();
                invocations.add(service + "." + name);
                if (service.equals("LoginService") && ((List<?>) input).contains("declared-fault")) {
                    exchange.getInMessage().put(FaultMode.class, FaultMode.CHECKED_APPLICATION_FAULT);
                    throw new Fault(new NotAuthorisedException("Invalid Username/Password"));
                }
                Object value = switch (name) {
                    case "getMaxListReturnSize", "getServerTimeGmtOffset" -> 1;
                    case "isAlive" -> "alive";
                    default -> null;
                };
                return new MessageContentsList(value);
            });
            servers.add(factory.create());
        }
        assertThat(servers).hasSize(13);
    }

    void configureBus(Bus bus) throws Exception {
        bus.setProperty("jaxb-reader-validation-event-handler", new StrictXmlValidationHandler());
        bus.getInInterceptors().add(new XmlProfileInInterceptor());
        bus.getOutInterceptors().add(new XmlProfileOutInterceptor());
        bus.getOutInterceptors().add(new LegacyDrugOrderOutInterceptor());
        bus.getOutFaultInterceptors().add(new XmlProfileOutInterceptor());
        bus.getOutFaultInterceptors().add(new LegacyDrugOrderOutInterceptor());
    }

    private static boolean secured(String service) {
        return !service.equals("LoginService") && !service.equals("SystemInfoService");
    }

    // Keep CARLOS's interceptor and WS-Security processing. Stub only the account lookup and audit sink.
    private static AuthenticationInWSS4JInterceptor authentication() {
        var interceptor = new AuthenticationInWSS4JInterceptor() {
            @Override
            public void handleMessage(SoapMessage message) {
                try (var audit = mockStatic(LogAction.class)) {
                    super.handleMessage(message);
                }
            }
        };
        var validator = new OscarUsernameTokenValidator() {
            @Override
            protected void verifyPlaintextPassword(UsernameToken token, RequestData data) throws WSSecurityException {
                if (!"42".equals(token.getName()) || !VALID.equals(token.getPassword())) {
                    throw new WSSecurityException(WSSecurityException.ErrorCode.FAILED_AUTHENTICATION);
                }
                var message = (SoapMessage) data.getMsgContext();
                var request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
                LoggedInInfo.setLoggedInInfoIntoRequest(request, new LoggedInInfo());
            }
        };
        ReflectionTestUtils.setField(interceptor, "oscarUsernameTokenValidator", validator);
        interceptor.initialize();
        return interceptor;
    }

    @AfterAll
    void stop() throws Exception {
        client.close();
        servers.forEach(Server::destroy);
        try {
            tomcat.stop();
        } finally {
            tomcat.destroy();
        }
    }

    @Test
    void shouldPreservePublishedContractsAndDispatch_whenUsingTheConfiguredWsdlProvider() throws Exception {
        Properties requests = fixture("requests");
        assertThat(requests).hasSize(76);
        for (var endpoint : PublishedWsdlContractUnitTest.endpoints().toList()) {
            String service = (String) endpoint.get()[0];
            var response = send(service + "?wsdl", null);
            assertThat(response.statusCode()).as(service).isEqualTo(200);
            assertThat(response.body()).contains(authority + "/carlos/ws/" + service);
            String served = response.body().replace(authority, "http://localhost");
            Path dir = Files.createDirectories(Path.of("target", "soap-wire"));
            Files.writeString(dir.resolve(service + ".wsdl"), served);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(served.getBytes(UTF_8));
            observations.put(service, HexFormat.of().formatHex(hash));
        }
        for (String key : requests.stringPropertyNames().stream().sorted().toList()) {
            String[] pair = key.split("\\.");
            String body = operation(pair[1], requests.getProperty(key));
            var response = send(pair[0], envelope(body, secured(pair[0]) ? VALID : null));
            assertThat(response.statusCode()).as("%s returned %s", key, response.body()).isEqualTo(200);
            assertThat(invocations.poll()).isEqualTo(key);
            assertThat(invocations).isEmpty();
            observations.put(key, response.body());
        }
        String appointment = operation("getAppointment", "");
        rejected("missingToken", appointment, null, 400);
        rejected("wrongPassword", appointment, "wrong", 401);
        rejected("badNumber", operation("getAppointment", "<arg0>two</arg0>"), VALID, 500);
        rejected("wrongNamespace", appointment.replace(NS, "urn:wrong"), VALID, 500);
        rejected("unknownOperation", operation("unknown", ""), VALID, 500);
        rejected("malformed", "<unterminated>", VALID, 500);
        for (String method : List.of("login", "login2")) {
            var response = send("LoginService", envelope(operation(method, "<arg0>declared-fault</arg0>"), null));
            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.body()).contains("NotAuthorisedException");
            assertThat(invocations.poll()).isEqualTo("LoginService." + method);
            observations.put(method + ".fault", response.body());
        }
        Properties expected = fixture("responses");
        assertThat(observations.keySet()).containsExactlyInAnyOrderElementsOf(expected.stringPropertyNames());
        observations.forEach((key, value) -> assertThat(value).as(key).isEqualTo(expected.getProperty(key)));
    }

    private void rejected(String name, String body, String password, int expectedStatus) throws Exception {
        var response = send("ScheduleService", envelope(body, password));
        assertThat(response.statusCode()).as(name).isEqualTo(expectedStatus);
        assertThat(response.body()).contains("Fault");
        assertThat(invocations).as(name).isEmpty();
        observations.put(name, response.body());
    }

    private HttpResponse<String> send(String path, String xml) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(authority + "/carlos/ws/" + path))
                .timeout(Duration.ofSeconds(30));
        if (xml != null) {
            request.header("Content-Type", "text/xml; charset=UTF-8").header("SOAPAction", "\"\"")
                    .POST(HttpRequest.BodyPublishers.ofString(xml));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString(UTF_8));
    }

    private static String operation(String method, String args) {
        return "<c:" + method + " xmlns:c=\"" + NS + "\">" + args + "</c:" + method + ">";
    }

    private static String envelope(String body, String password) {
        String header = password == null ? "" : "<s:Header><w:Security xmlns:w=\"" + WSS4JConstants.WSSE_NS + "\">"
                + "<w:UsernameToken><w:Username>42</w:Username><w:Password Type=\"" + WSS4JConstants.PASSWORD_TEXT + "\">" + password
                + "</w:Password></w:UsernameToken></w:Security></s:Header>";
        return "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">" + header
                + "<s:Body>" + body + "</s:Body></s:Envelope>";
    }

    private static Properties fixture(String name) throws IOException {
        Properties properties = new Properties();
        try (var stream = PublishedSoapWireIntegrationTest.class.getResourceAsStream("/wsdl/" + name + ".properties")) {
            properties.load(stream);
        }
        return properties;
    }
}
