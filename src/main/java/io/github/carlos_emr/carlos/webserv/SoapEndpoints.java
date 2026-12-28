/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.web.HttpRequestHandler;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.HttpRequestHandlerAdapter;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Bind published contracts to the existing Spring services without constructing a second service instance. */
public final class SoapEndpoints implements AutoCloseable {
    private static final Map<String, Class<?>> SERVICES = Map.ofEntries(
            Map.entry("systemInfoWs", SystemInfoWs.class),
            Map.entry("loginWs", LoginWs.class),
            Map.entry("scheduleWs", ScheduleWs.class),
            Map.entry("bookingWs", BookingWs.class),
            Map.entry("providerWs", ProviderWs.class),
            Map.entry("demographicWs", DemographicWs.class),
            Map.entry("programWs", ProgramWs.class),
            Map.entry("allergyWs", AllergyWs.class),
            Map.entry("preventionWs", PreventionWs.class),
            Map.entry("measurementWs", MeasurementWs.class),
            Map.entry("documentWs", DocumentWs.class),
            Map.entry("prescriptionWs", PrescriptionWs.class),
            Map.entry("labUploadWs", LabUploadWs.class));

    private final SoapHandler.Authentication authentication;
    private final BeanFactory beans;
    private final StaticWebApplicationContext mvc = new StaticWebApplicationContext();
    private final DispatcherServlet dispatcher = new DispatcherServlet(mvc);
    private final Map<String, HttpRequestHandler> routes = new HashMap<>();
    private final Set<String> operations = new HashSet<>();

    SoapEndpoints(BeanFactory beans, OscarUsernameTokenValidator validator) {
        this.beans = beans;
        this.authentication = new SoapHandler.Authentication(validator);
    }

    /** The Spring bean id and endpoint type of each published service. */
    public static Map<String, Class<?>> services() { return SERVICES; }

    public static String serviceName(Class<?> type) {
        if (!SERVICES.containsValue(type)) throw new IllegalArgumentException("Unknown SOAP service");
        String name = type.getSimpleName();
        return name.substring(0, name.length() - 2) + "Service";
    }

    /** Login issues tokens. SystemInfo is separately restricted to loopback. */
    public static boolean requiresAuthentication(Class<?> type) {
        return type != LoginWs.class && type != SystemInfoWs.class;
    }

    static boolean requiresAuthentication(String serviceName) {
        return serviceName != null && SERVICES.values().stream()
                .filter(SoapEndpoints::requiresAuthentication)
                .anyMatch(type -> AsciiStrings.equalsIgnoreCase(serviceName(type), serviceName));
    }

    boolean isPublished(String path) { return routes.containsKey(path); }

    SoapHandler.Authentication authentication() { return authentication; }

    Set<String> operations() { return Set.copyOf(operations); }

    DispatcherServlet publish(ServletConfig config) throws ServletException {
        for (var entry : SERVICES.entrySet()) {
            var type = entry.getValue();
            String service = serviceName(type);
            String address = "/ws/" + service;
            try {
                var endpoint = new SoapEndpoint(service, type, beans.getBean(entry.getKey(), type),
                        requiresAuthentication(type) ? authentication : null);
                routes.put(address, endpoint);
                routes.put(address + "/", endpoint);
                for (String name : endpoint.operations()) operations.add(service + "." + name);
            } catch (Exception failure) {
                throw new ServletException("Could not publish SOAP endpoint " + address, failure);
            }
        }

        // Use the same decoded container path as the guard. A parentless context keeps
        // other MVC mappings, multipart resolvers and exception advice out of SOAP.
        HandlerMapping mapping = request -> {
            var endpoint = routes.get(ContainerRequestPath.of(request));
            return endpoint == null ? null : new HandlerExecutionChain(endpoint);
        };
        mvc.setServletContext(config.getServletContext());
        mvc.setServletConfig(config);
        mvc.getBeanFactory().registerSingleton("soapMapping", mapping);
        mvc.getBeanFactory().registerSingleton("soapAdapter", new HttpRequestHandlerAdapter());
        mvc.refresh();
        dispatcher.setPublishContext(false);
        dispatcher.init(config);
        return dispatcher;
    }

    @Override public void close() {
        try (authentication; mvc) {
            if (dispatcher.getServletConfig() != null) dispatcher.destroy();
        }
    }
}
