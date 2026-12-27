/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.rest.StatusService;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.transport.servlet.CXFNonSpringServlet;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** One loopback-only Tomcat context. Exact SOAP mappings take precedence over CXF's REST servlet. */
final class MetroServer implements AutoCloseable {
    private final Tomcat tomcat = new Tomcat();
    private final GenericApplicationContext spring = new GenericApplicationContext();
    private final MetroEndpoints publisher = new MetroEndpoints(spring.getBeanFactory(), new FixtureTokenValidator());
    final Set<String> operations = new HashSet<>();
    final ConcurrentLinkedQueue<String> calls = new ConcurrentLinkedQueue<>();
    final CompatibilityProbe samples = new CompatibilityProbe();

    String start(Path work) throws Exception {
        tomcat.setBaseDir(work.toString());
        tomcat.setPort(0);
        if (!tomcat.getConnector().setProperty("address", "127.0.0.1")) throw new IllegalStateException("loopback");
        tomcat.getHost().setAutoDeploy(false);
        var context = tomcat.addContext("/carlos", Files.createDirectory(work.resolve("web")).toString());
        context.setParentClassLoader(getClass().getClassLoader());
        var rest = new CXFNonSpringServlet();
        Tomcat.addServlet(context, "rest", rest).setLoadOnStartup(1);
        context.addServletMapping("/ws/*", "rest");
        context.addServletContainerInitializer((classes, app) -> app.addFilter("auditStub", (request, response, chain) -> {
            try (var audit = mockStatic(LogAction.class)) {
                chain.doFilter(request, response);
            }
        }).addMappingForUrlPatterns(null, false, "/ws/*"), Set.of());

        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        var config = new ClassPathResource("spring_ws.xml");
        try (var input = config.getInputStream()) {
            var document = parser.newDocumentBuilder().parse(input);
            var endpoints = document.getElementsByTagNameNS("http://cxf.apache.org/jaxws", "endpoint");
            if (endpoints.getLength() != 13) throw new IllegalStateException("Unexpected endpoint count");
            for (int i = 0; i < endpoints.getLength(); i++) {
                registerFixture((Element) endpoints.item(i));
            }
            context.addServletContainerInitializer((classes, app) ->
                    operations.addAll(publisher.register(app, document)), Set.of());
            tomcat.start();
            if (!context.getState().isAvailable()) throw new IllegalStateException("Metro deployment failed");
            while (endpoints.getLength() > 0) {
                var endpoint = endpoints.item(0);
                endpoint.getParentNode().removeChild(endpoint);
            }
            var definitions = new DefaultListableBeanFactory();
            var reader = new XmlBeanDefinitionReader(definitions);
            reader.registerBeanDefinitions(document, config);
            reader.loadBeanDefinitions("classpath:applicationContextREST.xml");
            registerRest(definitions, rest.getBus());
        }
        spring.refresh();
        return "http://127.0.0.1:" + tomcat.getConnector().getLocalPort();
    }

    private void registerRest(DefaultListableBeanFactory definitions, Bus bus) {
        bus.setProperty("jaxb-reader-validation-event-handler", new io.github.carlos_emr.carlos.utility.xml.StrictXmlValidationHandler());
        bus.getInInterceptors().add(new XmlProfileInInterceptor());
        bus.getOutInterceptors().add(new XmlProfileOutInterceptor());
        bus.getOutInterceptors().add(new LegacyDrugOrderOutInterceptor());
        bus.getOutFaultInterceptors().add(new XmlProfileOutInterceptor());
        bus.getOutFaultInterceptors().add(new LegacyDrugOrderOutInterceptor());
        spring.getBeanFactory().registerSingleton(Bus.DEFAULT_BUS_ID, bus);
        for (var name : List.of("jaxb", "jacksonObjectMapper", "jsonProvider", "smartDateModule",
                "oauthJacksonObjectMapper", "oauthJsonProvider", "oauthJaxbProvider", "oauthRequestGuardInInterceptor")) {
            spring.registerBeanDefinition(name, definitions.getBeanDefinition(name));
        }
        for (var name : List.of("jaxrServer", "restServices", "oauthEndpoints")) {
            var server = definitions.getBeanDefinition(name);
            Object resource = name.equals("oauthEndpoints") ? new AuthorizeResource() : new StatusService();
            server.getPropertyValues().add("serviceBeans", List.of(resource));
            server.getPropertyValues().add("bus", bus);
            spring.registerBeanDefinition(name, server);
        }
    }

    private void registerFixture(Element element) throws Exception {
        String service = element.getAttribute("address").substring(1);
        String bean = element.getAttribute("implementor").substring(1);
        if (!bean.matches("[a-z][a-zA-Z]+Ws")) throw new IllegalArgumentException(bean);
        Class<?> type = MetroEndpoints.serviceClass(bean);
        // Match the frozen CXF synthetic results. No clinical method may execute.
        var instance = mock(type, call -> {
            String name = call.getMethod().getName();
            calls.add(service + "." + name);
            if ("LoginService".equals(service) && Arrays.asList(call.getArguments()).contains("declared-fault")) {
                throw new NotAuthorisedException("Invalid Username/Password");
            }
            return switch (name) {
                case "getMaxListReturnSize", "getServerTimeGmtOffset" -> 1;
                case "isAlive" -> "alive";
                default -> samples.reply(name, Arrays.asList(call.getArguments()));
            };
        });
        spring.getBeanFactory().registerSingleton(bean, instance);
    }

    @Override public void close() throws Exception {
        try (spring; publisher) {
            try { tomcat.stop(); } finally { tomcat.destroy(); }
        }
    }
}
