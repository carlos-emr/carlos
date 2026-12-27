/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import com.sun.xml.ws.api.BindingID;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.server.Container;
import com.sun.xml.ws.api.server.Invoker;
import com.sun.xml.ws.api.server.SDDocumentSource;
import com.sun.xml.ws.api.server.WSEndpoint;
import com.sun.xml.ws.api.server.WSWebServiceContext;
import com.sun.xml.ws.transport.http.servlet.ServletAdapter;
import com.sun.xml.ws.transport.http.servlet.ServletAdapterList;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bind published contracts to the existing Spring services without constructing a second service instance. */
final class MetroEndpoints implements AutoCloseable {
    private final MetroSoapHandler.Authentication authentication;
    private final BeanFactory services;
    private final List<WSEndpoint<?>> published = new ArrayList<>();

    MetroEndpoints(BeanFactory services, OscarUsernameTokenValidator validator) {
        this.services = services;
        this.authentication = new MetroSoapHandler.Authentication(validator);
    }

    /** Register exact SOAP paths ahead of the REST servlet, refusing partial or ambiguous deployments. */
    Set<String> register(ServletContext context, Document definitions) throws ServletException {
        var endpoints = definitions.getElementsByTagNameNS("http://cxf.apache.org/jaxws", "endpoint");
        if (endpoints.getLength() != 13) throw new ServletException("Expected 13 CARLOS SOAP endpoints");
        var paths = new HashSet<String>();
        var operations = new HashSet<String>();
        var adapters = new ServletAdapterList(context);
        // Each list resolves WSDL port addresses independently. Both paths share one endpoint.
        var trailingSlash = new ServletAdapterList(context);
        for (int i = 0; i < endpoints.getLength(); i++) {
            var endpoint = (Element) endpoints.item(i);
            String address = endpoint.getAttribute("address");
            String implementor = endpoint.getAttribute("implementor");
            if (!address.matches("/[A-Za-z]+Service") || !implementor.matches("#[a-z][a-zA-Z]+Ws")
                    || !paths.add("/ws" + address)) throw new ServletException("Invalid SOAP endpoint " + address);
            String bean = implementor.substring(1);
            try {
                var service = publish(endpoint, serviceClass(bean));
                adapters.createAdapter(bean, "/ws" + address, service);
                paths.add("/ws" + address + "/");
                trailingSlash.createAdapter(bean, "/ws" + address + "/", service);
                for (var method : service.getSEIModel().getJavaMethods()) {
                    if (!operations.add(address.substring(1) + "." + method.getOperationName())) {
                        throw new ServletException("Duplicate SOAP operation on " + address);
                    }
                }
            } catch (Exception failure) {
                throw new ServletException("Could not publish SOAP endpoint " + address, failure);
            }
        }
        var mappings = new ArrayList<ServletAdapter>(adapters);
        mappings.addAll(trailingSlash);
        var registration = context.addServlet("metro", new MetroSoapServlet(mappings));
        if (registration == null || !registration.addMapping(paths.toArray(String[]::new)).isEmpty()) {
            throw new ServletException("Conflicting Metro servlet registration");
        }
        registration.setLoadOnStartup(2);
        registration.setAsyncSupported(false);
        return Set.copyOf(operations);
    }

    static Class<?> serviceClass(String bean) {
        return switch (bean) {
            case "systemInfoWs" -> SystemInfoWs.class;
            case "loginWs" -> LoginWs.class;
            case "scheduleWs" -> ScheduleWs.class;
            case "bookingWs" -> BookingWs.class;
            case "providerWs" -> ProviderWs.class;
            case "demographicWs" -> DemographicWs.class;
            case "programWs" -> ProgramWs.class;
            case "allergyWs" -> AllergyWs.class;
            case "preventionWs" -> PreventionWs.class;
            case "measurementWs" -> MeasurementWs.class;
            case "documentWs" -> DocumentWs.class;
            case "prescriptionWs" -> PrescriptionWs.class;
            case "labUploadWs" -> LabUploadWs.class;
            default -> throw new IllegalArgumentException("Unknown SOAP service bean");
        };
    }

    private WSEndpoint<?> publish(Element endpoint, Class<?> type) throws Exception {
        String service = endpoint.getAttribute("address").substring(1);
        String bean = endpoint.getAttribute("implementor").substring(1);
        String name = type.getSimpleName();
        if (!service.equals(name.substring(0, name.length() - 2) + "Service")) {
            throw new IllegalArgumentException("Service address does not match the configured bean");
        }
        String wsdl = endpoint.getAttribute("wsdlLocation");
        if (!wsdl.equals("classpath:wsdl/published/" + service + ".wsdl")) throw new IllegalArgumentException(wsdl);
        var resource = new ClassPathResource(wsdl.substring("classpath:".length()));
        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        boolean secured = !Set.of("SystemInfoService", "LoginService").contains(service);
        var guards = endpoint.getElementsByTagNameNS("http://www.springframework.org/schema/beans", "ref");
        var policy = new ArrayList<String>();
        for (int i = 0; i < guards.getLength(); i++) policy.add(((Element) guards.item(i)).getAttribute("bean"));
        var expected = new ArrayList<>(List.of("soapEndpointSwitchInInterceptor", "soapRequestGuardInInterceptor"));
        if (secured) expected.add("authenticationInWSS4JInterceptor");
        if ("SystemInfoService".equals(service)) expected.add("loopbackOnlyInInterceptor");
        if (!policy.equals(expected)) throw new IllegalArgumentException("Unsupported SOAP policy on " + service);
        var binding = BindingID.SOAP11_HTTP.createBinding();
        try (var stream = resource.getInputStream()) {
            var contract = parser.newDocumentBuilder().parse(stream).getDocumentElement();
            binding.setHandlerChain(List.of(new MetroSoapHandler(contract, secured ? authentication : null)));
        }
        var invoker = new Invoker() {
            @Override public void start(WSWebServiceContext context, WSEndpoint owner) {
                services.getBean(bean, type);
            }

            @Override public Object invoke(Packet packet, Method method, Object... args)
                    throws InvocationTargetException, IllegalAccessException {
                try {
                    return method.invoke(services.getBean(bean, type), args);
                } finally {
                    MetroSoapServlet.responseHeaders(SoapRequestContext.current());
                }
            }
        };
        var source = SDDocumentSource.create(resource.getURL());
        var publishedEndpoint = WSEndpoint.create(type, false, invoker, null, null, Container.NONE, binding, source, List.of(source), null, true);
        published.add(publishedEndpoint);
        return publishedEndpoint;
    }

    @Override public void close() throws java.io.IOException {
        try (authentication) {
            RuntimeException failure = null;
            for (var endpoint : published) {
                try {
                    endpoint.dispose();
                } catch (RuntimeException disposal) {
                    if (failure == null) failure = disposal;
                    else failure.addSuppressed(disposal);
                }
            }
            published.clear();
            if (failure != null) throw failure;
        }
    }
}
