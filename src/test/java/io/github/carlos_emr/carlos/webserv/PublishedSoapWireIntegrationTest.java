/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.utility.xml.StrictXmlValidationHandler;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.rest.StatusService;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.jaxws.EndpointImpl;
import org.apache.cxf.service.invoker.Invoker;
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
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.RuntimeBeanReference;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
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
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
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
    private final GenericApplicationContext services = new GenericApplicationContext();
    private final Tomcat tomcat = new Tomcat();
    private final Set<String> operations = new HashSet<>();
    private final ConcurrentLinkedQueue<String> invocations = new ConcurrentLinkedQueue<>();
    // Optional synthetic responses for the independent HTTP comparison. Installed before Tomcat starts.
    java.util.function.BiFunction<String, List<?>, Object> sample = (operation, arguments) -> null;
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
        context.addServletMapping("/ws/*", "cxf");
        // LogAction uses a database. Stub it on the container thread for both SOAP and REST.
        context.addServletContainerInitializer((classes, app) -> app.addFilter("auditStub", (request, response, chain) -> {
            try (var audit = mockStatic(LogAction.class)) {
                chain.doFilter(request, response);
            }
        }).addMappingForUrlPatterns(null, false, "/ws/*"), Set.of());
        tomcat.start();
        int port = tomcat.getConnector().getLocalPort();
        assertThat(port).isPositive();
        authority = "http://127.0.0.1:" + port;
        configureBus(servlet.getBus());

        startServices(servlet.getBus());
    }

    private Invoker invoker(String service) {
        return (exchange, input) -> {
            String name = exchange.getBindingOperationInfo().getName().getLocalPart();
            invocations.add(service + "." + name);
            if (service.equals("LoginService") && ((List<?>) input).contains("declared-fault")) {
                exchange.getInMessage().put(FaultMode.class, FaultMode.CHECKED_APPLICATION_FAULT);
                throw new Fault(new NotAuthorisedException("Invalid Username/Password"));
            }
            Object value = switch (name) {
                case "getMaxListReturnSize", "getServerTimeGmtOffset" -> 1;
                case "isAlive" -> "alive";
                default -> sample.apply(name, (List<?>) input);
            };
            return new MessageContentsList(value);
        };
    }

    /**
     * Start the SOAP and REST server definitions from the deployed Spring configuration.
     * Only the transport layer is needed. Keep clinical beans and account lookups out of the test.
     */
    private void startServices(Bus bus) throws Exception {
        var source = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(source).loadBeanDefinitions("classpath:spring_ws.xml", "classpath:applicationContextREST.xml");
        var beans = services.getBeanFactory();
        beans.registerSingleton(Bus.DEFAULT_BUS_ID, bus);
        beans.registerSingleton("authenticationInWSS4JInterceptor", authentication());
        for (String name : List.of("soapEndpointSwitchInInterceptor", "soapRequestGuardInInterceptor",
                "loopbackOnlyInInterceptor", "labUploadHttpServerPolicy", "jaxb", "jacksonObjectMapper", "jsonProvider",
                "smartDateModule", "oauthJacksonObjectMapper", "oauthJsonProvider", "oauthJaxbProvider",
                "oauthRequestGuardInInterceptor")) {
            services.registerBeanDefinition(name, source.getBeanDefinition(name));
        }

        Map<String, Class<?>> contracts = new TreeMap<>();
        for (var endpoint : PublishedWsdlContractUnitTest.endpoints().toList()) {
            Object[] args = endpoint.get();
            contracts.put("/" + args[0], (Class<?>) args[1]);
        }
        for (String name : source.getBeanDefinitionNames()) {
            var endpoint = source.getBeanDefinition(name);
            var properties = endpoint.getPropertyValues();
            if (!properties.contains("wsdlLocation")) continue;
            String address = (String) properties.get("address");
            var implementor = contracts.remove(address);
            assertThat(implementor).as(address).isNotNull();
            var reference = (RuntimeBeanReference) endpoint.getConstructorArgumentValues()
                    .getIndexedArgumentValues().get(0).getValue();
            beans.registerSingleton(reference.getBeanName(), mock(implementor));
            properties.add("bus", bus);
            properties.add("implementorClass", implementor);
            properties.add("invoker", invoker(address.substring(1)));
            services.registerBeanDefinition(name, endpoint);
        }
        assertThat(contracts).as("unpublished Spring endpoints").isEmpty();
        for (String name : List.of("jaxrServer", "restServices", "oauthEndpoints")) {
            var server = source.getBeanDefinition(name);
            Object resource = name.equals("oauthEndpoints") ? new AuthorizeResource() : new StatusService();
            server.getPropertyValues().add("serviceBeans", List.of(resource));
            server.getPropertyValues().add("bus", bus);
            services.registerBeanDefinition(name, server);
        }
        services.refresh();
        var endpoints = services.getBeansOfType(EndpointImpl.class);
        assertThat(endpoints).hasSize(13);
        for (var endpoint : endpoints.values()) {
            assertThat(endpoint.isPublished()).as(endpoint.getAddress()).isTrue();
            assertThat(endpoint.getBus()).isSameAs(bus);
            var binding = endpoint.getServer().getEndpoint().getBinding().getBindingInfo();
            for (var operation : binding.getOperations()) {
                operations.add(endpoint.getAddress().substring(1) + "." + operation.getName().getLocalPart());
            }
        }
    }

    private void configureBus(Bus bus) {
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
        var interceptor = new AuthenticationInWSS4JInterceptor();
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
        services.close();
        try {
            tomcat.stop();
        } finally {
            tomcat.destroy();
        }
    }

    @Test
    void shouldPreservePublishedContractsAndDispatch_whenUsingTheConfiguredWsdlProvider() throws Exception {
        checkRestAccess();
        checkWsdlAndOperations();
        checkFaults();
        assertThat(invocations).isEmpty();
        Properties expected = fixture("responses");
        assertThat(observations.keySet()).containsExactlyInAnyOrderElementsOf(expected.stringPropertyNames());
        observations.forEach((key, value) -> assertThat(value).as(key).isEqualTo(expected.getProperty(key)));
    }

    @Test
    void shouldFailSpringStartup_whenAnEndpointHasAnInvalidContract(@TempDir Path directory) throws Exception {
        var invalid = Files.writeString(directory.resolve("Invalid.wsdl"), "<unexpected/>");
        var source = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(source).loadBeanDefinitions("classpath:spring_ws.xml");
        try (var broken = new GenericApplicationContext()) {
            var bus = services.getBean(Bus.DEFAULT_BUS_ID, Bus.class);
            broken.getBeanFactory().registerSingleton(Bus.DEFAULT_BUS_ID, bus);
            broken.getBeanFactory().registerSingleton("loginWs", mock(LoginWs.class));
            for (String name : List.of("soapEndpointSwitchInInterceptor", "soapRequestGuardInInterceptor")) {
                broken.registerBeanDefinition(name, source.getBeanDefinition(name));
            }
            for (String name : source.getBeanDefinitionNames()) {
                var endpoint = source.getBeanDefinition(name);
                var properties = endpoint.getPropertyValues();
                if (!"/LoginService".equals(properties.get("address"))) continue;
                // Use a fresh address to rule out a collision with the live LoginService.
                properties.add("address", "/BrokenLoginService");
                properties.add("bus", bus);
                properties.add("implementorClass", LoginWs.class);
                properties.add("wsdlLocation", invalid.toUri().toString());
                broken.registerBeanDefinition("brokenEndpoint", endpoint);
            }
            assertThat(broken.containsBeanDefinition("brokenEndpoint")).isTrue();
            assertThatThrownBy(broken::refresh).isInstanceOf(BeanCreationException.class)
                    .hasMessageContaining("brokenEndpoint").hasStackTraceContaining("WSDLException");
            assertThat(broken.isActive()).isFalse();
        }
    }

    private void checkRestAccess() throws Exception {
        for (String path : List.of("rs/status/checkIfAuthed", "services/status/checkIfAuthed", "oauth/authorize")) {
            var request = HttpRequest.newBuilder(URI.create(authority + "/carlos/ws/" + path))
                    .timeout(Duration.ofSeconds(30));
            if ("oauth/authorize".equals(path)) {
                request.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.noBody());
            }
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString(UTF_8));
            assertThat(response.statusCode()).as("%s returned %s", path, response.body()).isEqualTo(401);
            observations.put(path, response.body());
        }
    }

    private void checkWsdlAndOperations() throws Exception {
        Properties requests = fixture("requests");
        assertThat(operations).hasSize(76);
        assertThat(requests.stringPropertyNames()).containsExactlyInAnyOrderElementsOf(operations);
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
    }

    private void checkFaults() throws Exception {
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
