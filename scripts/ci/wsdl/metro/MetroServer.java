/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import com.sun.xml.ws.api.BindingID;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.server.Container;
import com.sun.xml.ws.api.server.Invoker;
import com.sun.xml.ws.api.server.SDDocumentSource;
import com.sun.xml.ws.api.server.WSEndpoint;
import com.sun.xml.ws.api.server.WSWebServiceContext;
import com.sun.xml.ws.developer.SchemaValidationFeature;
import com.sun.xml.ws.transport.http.servlet.ServletAdapterList;
import com.sun.xml.ws.transport.http.servlet.WSServletDelegate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.rest.StatusService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.startup.Tomcat;
import org.apache.cxf.Bus;
import org.apache.cxf.transport.servlet.CXFNonSpringServlet;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.w3c.dom.Element;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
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
    final Set<String> operations = new HashSet<>();
    final ConcurrentLinkedQueue<String> calls = new ConcurrentLinkedQueue<>();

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
            var adapters = new ServletAdapterList(context.getServletContext());
            while (endpoints.getLength() > 0) {
                var endpoint = (Element) endpoints.item(0);
                String path = "/ws" + endpoint.getAttribute("address");
                var published = publish(endpoint);
                adapters.createAdapter(endpoint.getAttribute("implementor").substring(1), path, published);
                endpoint.getParentNode().removeChild(endpoint);
            }
            Tomcat.addServlet(context, "metro", new HttpServlet() {
                private WSServletDelegate delegate;
                @Override public void init() {
                    delegate = new WSServletDelegate(adapters, getServletContext());
                }
                @Override protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException {
                    delegate.doGet(req, res, getServletContext());
                }
                @Override protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException {
                    delegate.doPost(req, res, getServletContext());
                }
                @Override public void destroy() { delegate.destroy(); }
            }).setLoadOnStartup(2);
            for (var adapter : adapters) context.addServletMapping(adapter.urlPattern, "metro");
            tomcat.start();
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

    private WSEndpoint<?> publish(Element element) throws Exception {
        String service = element.getAttribute("address").substring(1);
        String bean = element.getAttribute("implementor").substring(1);
        if (!bean.matches("[a-z][a-zA-Z]+Ws")) throw new IllegalArgumentException(bean);
        Class<?> type = Class.forName(getClass().getPackageName() + "." + Character.toUpperCase(bean.charAt(0)) + bean.substring(1));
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
                default -> null;
            };
        });
        spring.getBeanFactory().registerSingleton(bean, instance);
        Invoker invoker = new Invoker() {
            @Override public void start(WSWebServiceContext context, WSEndpoint endpoint) { }
            @Override public Object invoke(Packet packet, Method method, Object... args)
                    throws InvocationTargetException, IllegalAccessException {
                return method.invoke(spring.getBean(bean, type), args);
            }
        };
        String wsdl = element.getAttribute("wsdlLocation");
        if (!wsdl.equals("classpath:wsdl/published/" + service + ".wsdl")) throw new IllegalArgumentException(wsdl);
        var source = SDDocumentSource.create(new ClassPathResource(wsdl.substring(10)).getURL());
        var binding = BindingID.SOAP11_HTTP.createBinding(new SchemaValidationFeature(true, false));
        if (!Set.of("SystemInfoService", "LoginService").contains(service)) {
            binding.setHandlerChain(List.of(new FixtureTokenHandler()));
        }
        var endpoint = WSEndpoint.create(type, false, invoker, null, null, Container.NONE,
                binding, source, List.of(source), null, true);
        for (var method : endpoint.getSEIModel().getJavaMethods()) {
            if (!operations.add(service + "." + method.getOperationName())) throw new IllegalStateException(service);
        }
        return endpoint;
    }

    @Override public void close() throws Exception {
        try {
            spring.close();
        } finally {
            try { tomcat.stop(); } finally { tomcat.destroy(); }
        }
    }
}
