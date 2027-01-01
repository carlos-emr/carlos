/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from PublishedSoapWireIntegrationTest.java.
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.rest.StatusService;
import org.apache.catalina.startup.Tomcat;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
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

/** One loopback-only Tomcat context. Deploy the production servlets with synthetic service targets. */
final class SoapServer implements AutoCloseable {
    private final Tomcat tomcat = new Tomcat();
    private final GenericWebApplicationContext spring = new GenericWebApplicationContext();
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
        context.addServletContainerInitializer((classes, app) -> app.addFilter("auditStub", (request, response, chain) -> {
            try (var audit = mockStatic(LogAction.class)) {
                chain.doFilter(request, response);
            }
        }).addMappingForUrlPatterns(null, false, "/ws/*"), Set.of());

        var definitions = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(definitions).loadBeanDefinitions("classpath:applicationContextREST.xml");
        definitions.registerSingleton("oscarOAuthDataProvider", mock(OscarOAuthDataProvider.class));
        definitions.registerSingleton("providerDao", mock(ProviderDao.class));
        definitions.registerSingleton("securityDao", mock(SecurityDao.class));
        definitions.registerSingleton("securityManager", mock(SecurityManager.class));
        // Keep the actual filter chains, exception mappers and message body providers.
        for (var name : List.of("jaxrServer", "restServices", "oauthEndpoints")) {
            var server = definitions.getBeanDefinition(name);
            Object resource = name.equals("oauthEndpoints")
                    ? definitions.getBean("oauthAuthorizeResource", AuthorizeResource.class) : new StatusService();
            server.getConstructorArgumentValues().getIndexedArgumentValues().get(0).setValue(List.of(resource));
            var application = definitions.getBean(name, RestApplication.class);
            spring.getBeanFactory().registerSingleton(name, application);
        }

        SoapEndpoints.services().forEach((bean, type) ->
                registerFixture(bean, type, SoapEndpoints.serviceName(type)));
        spring.getBeanFactory().registerSingleton("oscarUsernameTokenValidator", new FixtureTokenValidator());
        spring.refresh();
        context.addServletContainerInitializer((classes, app) ->
                app.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring), Set.of());
        var soap = deploy(context);
        tomcat.start();
        if (!context.getState().isAvailable()) throw new IllegalStateException("SOAP deployment failed");
        operations.addAll(soap.operations());
        return "http://127.0.0.1:" + tomcat.getConnector().getLocalPort();
    }

    /** Use the actual descriptor and container constructors, including the Spring lookups by servlet name. */
    private static SoapServlet deploy(org.apache.catalina.Context context) throws Exception {
        var descriptor = Path.of(System.getProperty("soap.descriptor", "src/main/webapp/WEB-INF/web.xml"));
        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        var web = parser.newDocumentBuilder().parse(descriptor.toFile());
        var soap = new SoapServlet();
        var services = Set.of("soap", "jaxrServer", "restServices", "oauthEndpoints");
        var servlets = web.getElementsByTagName("servlet");
        for (int i = 0; i < servlets.getLength(); i++) {
            var element = (Element) servlets.item(i);
            String name = element.getElementsByTagName("servlet-name").item(0).getTextContent();
            if (!services.contains(name)) continue;
            var servlet = name.equals("soap") ? soap : new RestServlet();
            if (!element.getElementsByTagName("servlet-class").item(0).getTextContent().equals(servlet.getClass().getName())) {
                throw new IllegalStateException("Unexpected service servlet " + name);
            }
            Tomcat.addServlet(context, name, servlet).setLoadOnStartup(
                    Integer.parseInt(element.getElementsByTagName("load-on-startup").item(0).getTextContent()));
        }
        var mappings = web.getElementsByTagName("servlet-mapping");
        for (int i = 0; i < mappings.getLength(); i++) {
            var element = (Element) mappings.item(i);
            String name = element.getElementsByTagName("servlet-name").item(0).getTextContent();
            if (!services.contains(name)) continue;
            var patterns = element.getElementsByTagName("url-pattern");
            for (int j = 0; j < patterns.getLength(); j++) {
                context.addServletMappingDecoded(patterns.item(j).getTextContent(), name);
            }
        }
        return soap;
    }

    private void registerFixture(String bean, Class<?> type, String service) {
        // Match the frozen CXF synthetic results. No clinical method may execute.
        var instance = mock(type, call -> {
            String name = call.getMethod().getName();
            if (SoapRequestContext.current() == null) {
                throw new AssertionError("Missing SOAP request context for " + service);
            }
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
        try (spring) {
            try { tomcat.stop(); } finally { tomcat.destroy(); }
        }
    }
}
