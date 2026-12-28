/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import com.sun.xml.ws.api.BindingID;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.server.Container;
import com.sun.xml.ws.api.server.Invoker;
import com.sun.xml.ws.api.server.SDDocumentSource;
import com.sun.xml.ws.api.server.WSEndpoint;
import com.sun.xml.ws.api.server.WSWebServiceContext;
import com.sun.xml.ws.transport.http.HttpAdapter;
import com.sun.xml.ws.transport.http.HttpAdapterList;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.CharacterXmlAdapter;
import io.github.carlos_emr.carlos.utility.xml.XmlCompatibilityValueException;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DayWorkScheduleTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.servlet.ServletException;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Bind published contracts to the existing Spring services without constructing a second service instance. */
public final class MetroEndpoints implements AutoCloseable {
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

    private final MetroSoapHandler.Authentication authentication;
    private final BeanFactory beans;
    private final List<WSEndpoint<?>> published = new ArrayList<>();
    private final Set<String> operations = new HashSet<>();

    MetroEndpoints(BeanFactory beans, MetroSoapHandler.Authentication authentication) {
        this.beans = beans;
        this.authentication = java.util.Objects.requireNonNull(authentication);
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
                .filter(MetroEndpoints::requiresAuthentication)
                .anyMatch(type -> io.github.carlos_emr.carlos.utility.AsciiStrings
                        .equalsIgnoreCase(serviceName(type), serviceName));
    }

    Set<String> operations() { return Set.copyOf(operations); }

    private static final class AdapterList extends HttpAdapterList<HttpAdapter> {
        @Override protected HttpAdapter createHttpAdapter(String name, String urlPattern, WSEndpoint<?> endpoint) {
            return new HttpAdapter(endpoint, this, urlPattern) { };
        }
    }

    Map<String, HttpAdapter> publish() throws ServletException {
        var adapters = new AdapterList();
        // Each list resolves WSDL port addresses independently. Both paths share one endpoint.
        var trailingSlash = new AdapterList();
        var mappings = new HashMap<String, HttpAdapter>();
        for (var entry : SERVICES.entrySet()) {
            String bean = entry.getKey();
            String service = serviceName(entry.getValue());
            String address = "/ws/" + service;
            try {
                var endpoint = publish(bean, entry.getValue());
                mappings.put(address, adapters.createAdapter(bean, address, endpoint));
                mappings.put(address + "/", trailingSlash.createAdapter(bean, address + "/", endpoint));
                for (var method : endpoint.getSEIModel().getJavaMethods()) {
                    if (!operations.add(service + "." + method.getOperationName())) {
                        throw new ServletException("Duplicate SOAP operation on " + address);
                    }
                }
            } catch (Exception failure) {
                throw new ServletException("Could not publish SOAP endpoint " + address, failure);
            }
        }
        return Map.copyOf(mappings);
    }

    private WSEndpoint<?> publish(String bean, Class<?> type)
            throws IOException, ParserConfigurationException, SAXException {
        var resource = new ClassPathResource("wsdl/published/" + serviceName(type) + ".wsdl");
        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        var binding = BindingID.SOAP11_HTTP.createBinding();
        try (var stream = resource.getInputStream()) {
            var contract = parser.newDocumentBuilder().parse(stream).getDocumentElement();
            var handler = new MetroSoapHandler(contract, requiresAuthentication(type) ? authentication : null);
            binding.setHandlerChain(type == PrescriptionWs.class
                    ? List.of(handler, new MetroSoapHandler.PrescriptionOrder()) : List.of(handler));
        }
        var invoker = new Invoker() {
            @Override public void start(WSWebServiceContext context, WSEndpoint owner) {
                // Inject on the singleton target, while all invocations below still go through advice.
                Object service = beans.getBean(bean, type);
                Object target;
                while ((target = AopProxyUtils.getSingletonTarget(service)) != null) service = target;
                ((AbstractWs) service).context = context;
            }

            @Override public Object invoke(Packet packet, Method method, Object... args)
                    throws InvocationTargetException, IllegalAccessException {
                try {
                    Object result = method.invoke(beans.getBean(bean, type), args);
                    checkResponseCharacters(result);
                    return result;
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

    // Metro writes HTTP 200 before streaming the JAXB body. Check schedule codes and
    // document status here without buffering inline document data.
    private static void checkResponseCharacters(Object result) {
        if (XmlWireProfile.current().numericCharacters()) return;
        var adapter = new CharacterXmlAdapter();
        try {
            if (result instanceof ScheduleTemplateCodeTransfer[] codes) {
                checkScheduleCodes(codes, adapter);
            } else if (result instanceof DayWorkScheduleTransfer day) {
                checkScheduleSlots(day, adapter);
            } else if (result instanceof DocumentTransfer document) {
                adapter.marshal(document.getStatus());
            } else if (result instanceof DocumentTransfer[] documents) {
                checkDocuments(documents, adapter);
            }
        } catch (XmlCompatibilityValueException invalid) {
            throw SoapServiceFaults.server(invalid.getMessage());
        }
    }

    private static void checkScheduleCodes(ScheduleTemplateCodeTransfer[] codes, CharacterXmlAdapter adapter) {
        for (var code : codes) {
            if (code != null) adapter.marshal(code.getCode());
        }
    }

    private static void checkDocuments(DocumentTransfer[] documents, CharacterXmlAdapter adapter) {
        for (var document : documents) {
            if (document != null) adapter.marshal(document.getStatus());
        }
    }

    private static void checkScheduleSlots(DayWorkScheduleTransfer day, CharacterXmlAdapter adapter) {
        var slots = day.getTimeSlots();
        if (slots == null) return;
        for (var slot : slots) {
            if (slot != null) adapter.marshal(slot.getScheduleCode());
        }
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
