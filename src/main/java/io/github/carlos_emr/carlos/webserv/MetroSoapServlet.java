/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import com.google.common.net.MediaType;
import com.sun.xml.ws.transport.http.HttpAdapter;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import io.github.carlos_emr.carlos.utility.xml.SoapMediaType;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.web.context.support.WebApplicationContextUtils;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Synchronous Metro transport for the published CARLOS SOAP 1.1 contracts. */
public final class MetroSoapServlet extends HttpServlet {
    @FunctionalInterface
    interface EndpointDispatcher {
        void dispatch(HttpServletRequest request, HttpServletResponse response) throws IOException;
    }

    private final transient SoapEndpointSwitchInInterceptor endpoints = new SoapEndpointSwitchInInterceptor();
    private final transient LoopbackOnlyInInterceptor loopback = new LoopbackOnlyInInterceptor();
    private final transient SoapRequestGuardInInterceptor guard;
    private final transient BeanFactory services;
    private final transient OscarUsernameTokenValidator validator;
    private final transient EndpointDispatcher customDispatcher;
    private transient Path spillDirectory;
    private transient MetroEndpoints publisher;
    private transient Map<String, HttpAdapter> adapters;

    /** Container entry point. Spring owns the services, validator and transactional proxies. */
    public MetroSoapServlet() {
        services = null;
        validator = null;
        customDispatcher = null;
        guard = new SoapRequestGuardInInterceptor();
    }

    public MetroSoapServlet(BeanFactory services, OscarUsernameTokenValidator validator) {
        this(services, validator, new SoapRequestGuardInInterceptor());
    }

    MetroSoapServlet(BeanFactory services, OscarUsernameTokenValidator validator, SoapRequestGuardInInterceptor guard) {
        this(services, validator, guard, null);
    }

    MetroSoapServlet(BeanFactory services, OscarUsernameTokenValidator validator,
                     SoapRequestGuardInInterceptor guard, EndpointDispatcher customDispatcher) {
        this.services = Objects.requireNonNull(services);
        this.validator = Objects.requireNonNull(validator);
        this.guard = Objects.requireNonNull(guard);
        this.customDispatcher = customDispatcher;
    }

    @Override public void init() throws ServletException {
        var context = getServletContext();
        BeanFactory beans = services == null
                ? WebApplicationContextUtils.getRequiredWebApplicationContext(context) : services;
        var tokens = validator == null ? beans.getBean("oscarUsernameTokenValidator", OscarUsernameTokenValidator.class) : validator;
        spillDirectory = SoapAttachmentSpillDirectory.resolveOrCreate().toPath();
        var candidate = new MetroEndpoints(beans, tokens);
        boolean initialized = false;
        try {
            adapters = candidate.publish();
            publisher = candidate;
            initialized = true;
        } finally {
            if (!initialized) {
                try {
                    candidate.close();
                } catch (IOException | RuntimeException disposal) {
                    log("Could not dispose CARLOS SOAP endpoints after startup failure", disposal);
                }
            }
        }
    }

    /** The operations reported by Metro after publishing the actual service endpoint interfaces. */
    public Set<String> operations() { return publisher.operations(); }

    // The outer ResponseSanitizationFilter handles servlet failures, including client aborts.
    // Propagate to it so it can discard a partial response and issue one correlation ID.
    @SuppressWarnings("java:S1989")
    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        dispatch(request, response, true);
    }

    // PublishedSoapWireIntegrationTest verifies failed reads reach ResponseSanitizationFilter.
    @SuppressWarnings("java:S1989")
    @Override protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        dispatch(request, response, false);
    }

    private void dispatch(HttpServletRequest request, HttpServletResponse response, boolean metadata)
            throws ServletException, IOException {
        var input = new SoapRequestContext(request, response);
        try {
            input.selectProfile();
            endpoints.handleMessage(request);
            if ("/ws/SystemInfoService".equals(request.getServletPath())
                    || "/ws/SystemInfoService/".equals(request.getServletPath())) loopback.handleMessage(request);
            if (metadata) {
                dispatchEndpoint(metadataRequest(request), response);
                return;
            }
            try (var body = SoapRequestBody.capture(guard.open(input), spillDirectory)) {
                try (var preflight = body.open()) {
                    checkEnvelope(preflight, request.getCharacterEncoding());
                }
                responseHeaders(input);
                try (var replay = body.open()) {
                    SoapRequestContext.bind(input).call(() -> {
                        dispatchEndpoint(replay(request, replay), response);
                        return null;
                    });
                }
            }
        } catch (SoapRequestRejection rejected) {
            responseHeaders(input);
            fault(response, rejected.getStatusCode(), rejected.getFaultCode(), rejected.getMessage());
        } catch (XMLStreamException _) {
            responseHeaders(input);
            fault(response, 500, "Client", "Problems creating SAAJ object model");
        }
    }

    private void dispatchEndpoint(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (customDispatcher != null) {
            customDispatcher.dispatch(request, response);
            return;
        }
        String uri = Objects.requireNonNullElse(request.getRequestURI(), "");
        String contextPath = Objects.requireNonNullElse(request.getContextPath(), "");
        HttpAdapter adapter = uri.startsWith(contextPath)
                ? adapters.get(uri.substring(contextPath.length())) : null;
        if (adapter == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        adapter.handle(new MetroServletConnection(adapter, getServletContext(), request, response));
    }

    /** Write profile and paging metadata before Metro commits either a response or a fault. */
    public static void responseHeaders(SoapRequestContext input) {
        var response = input.response();
        response.setHeader(XmlWireProfile.HEADER, input.profile().wireName());
        boolean varies = response.getHeaders("Vary").stream().flatMap(value -> Arrays.stream(value.split(",")))
                .anyMatch(value -> AsciiStrings.equalsIgnoreCase(value.trim(), XmlWireProfile.HEADER) || value.trim().equals("*"));
        if (!varies) response.addHeader("Vary", XmlWireProfile.HEADER);

        DocumentListProfile profile = DocumentListProfile.selected(input);
        if (profile != null) {
            if (profile.wireName() != null) response.setHeader(DocumentListProfile.HEADER, profile.wireName());
            response.setHeader("Cache-Control", "no-store");
        }
        if (input.attributes().get(ScheduleSyncHeaders.KEY) instanceof ScheduleSyncHeaders.Selection selection) {
            response.setHeader(ScheduleSyncHeaders.PROFILE, selection.wireName());
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Carlos-Schedule-Reconciliation", "required");
            if (input.attributes().get(ScheduleSyncHeaders.RESULT)
                    instanceof ScheduleSyncHeaders.Result(boolean more, String next)) {
                response.setHeader(ScheduleSyncHeaders.MORE, Boolean.toString(more));
                if (next != null) response.setHeader(ScheduleSyncHeaders.NEXT, next);
            }
        }
    }

    private static void fault(HttpServletResponse response, int status, String code, String text)
            throws IOException, ServletException {
        response.setStatus(status);
        response.setContentType("text/xml;charset=UTF-8");
        try {
            var soap = MessageFactory.newInstance().createMessage();
            soap.getSOAPHeader().detachNode();
            soap.getSOAPBody().addFault(new QName("http://schemas.xmlsoap.org/soap/envelope/", code, "soap"), text);
            soap.writeTo(response.getOutputStream());
        } catch (SOAPException failure) {
            throw new ServletException(failure);
        }
    }

    private static HttpServletRequest metadataRequest(HttpServletRequest request) {
        String query = metadataQuery(request.getQueryString());
        return new HttpServletRequestWrapper(request) {
            @Override public String getQueryString() { return query; }
        };
    }

    // Metro recognizes only the literal query "wsdl" or "WSDL". Existing clients also send an empty
    // case-insensitive wsdl parameter alongside unrelated query parameters.
    private static String metadataQuery(String query) {
        if (query != null && !query.equals("wsdl")) {
            for (String parameter : query.split("&")) {
                if (AsciiStrings.equalsIgnoreCase("wsdl", parameter) || AsciiStrings.equalsIgnoreCase("wsdl=", parameter)) {
                    return "wsdl";
                }
            }
        }
        return query;
    }

    static void checkEnvelope(InputStream input, String charset) throws XMLStreamException {
        var factory = BoundedXmlInputFactory.create();
        // Use the same HTTP encoding as Metro, falling back to the XML declaration or BOM.
        var reader = charset == null ? factory.createXMLStreamReader(input)
                : factory.createXMLStreamReader(input, charset);
        try {
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.DTD) throw new XMLStreamException("DTD disabled");
            }
        } finally {
            reader.close();
        }
    }

    // Metro reuses the request charset for its XML writer. Use the canonical
    // name so it escapes unrepresentable characters and declares a valid encoding.
    static String soapContentType(String value) {
        String normalized = SoapMediaType.normalize(value);
        if (normalized == null || !normalized.startsWith("text/xml;")) return normalized;
        try {
            var mime = MediaType.parse(normalized);
            var charsets = mime.parameters().get("charset");
            if (charsets.size() == 1) {
                String name = charsets.getFirst();
                Charset charset = Charset.forName(name);
                if (!AsciiStrings.equalsIgnoreCase(name, charset.name())) return mime.withCharset(charset).toString();
            }
        } catch (IllegalArgumentException _) {
            // Leave malformed parameters and unknown charsets to Metro.
        }
        return normalized;
    }

    private static HttpServletRequest replay(HttpServletRequest request, InputStream body) {
        return new HttpServletRequestWrapper(request) {
            private final ServletInputStream stream = new ServletInputStream() {
                private boolean finished;
                @Override public int read() throws IOException {
                    int result = body.read();
                    if (result == -1) finished = true;
                    return result;
                }
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    int count = body.read(b, off, len);
                    if (count == -1) finished = true;
                    return count;
                }
                @Override public boolean isFinished() { return finished; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("Synchronous SOAP servlet");
                }
            };
            @Override public ServletInputStream getInputStream() { return stream; }

            @Override public String getHeader(String name) {
                String value = super.getHeader(name);
                if (value == null || !AsciiStrings.equalsIgnoreCase(name, "Content-Type")) return value;
                return soapContentType(value);
            }
        };
    }

    @Override public void destroy() {
        try {
            if (publisher != null) {
                try {
                    publisher.close();
                } catch (IOException | RuntimeException failure) {
                    log("Could not dispose CARLOS SOAP endpoints", failure);
                }
            }
        } finally {
            publisher = null;
            adapters = null;
            super.destroy();
        }
    }
}
