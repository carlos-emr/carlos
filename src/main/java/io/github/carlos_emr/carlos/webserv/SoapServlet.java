/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import com.google.common.net.MediaType;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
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
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPException;
import org.codehaus.stax2.XMLInputFactory2;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.context.support.WebApplicationContextUtils;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;

/** Synchronous Spring MVC transport for the published CARLOS SOAP 1.1 contracts. */
public final class SoapServlet extends HttpServlet {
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
    private transient SoapEndpoints publisher;
    private transient DispatcherServlet dispatcher;

    /** Container entry point. Spring owns the services, validator and transactional proxies. */
    public SoapServlet() {
        services = null;
        validator = null;
        customDispatcher = null;
        guard = new SoapRequestGuardInInterceptor();
    }

    public SoapServlet(BeanFactory services, OscarUsernameTokenValidator validator) {
        this(services, validator, new SoapRequestGuardInInterceptor());
    }

    SoapServlet(BeanFactory services, OscarUsernameTokenValidator validator, SoapRequestGuardInInterceptor guard) {
        this(services, validator, guard, null);
    }

    SoapServlet(BeanFactory services, OscarUsernameTokenValidator validator,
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
        var candidate = new SoapEndpoints(beans, tokens);
        boolean initialized = false;
        try {
            dispatcher = candidate.publish(getServletConfig());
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

    /** The operations bound to the published WSDL contracts. */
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
            String path = ContainerRequestPath.of(request);
            if ("/ws/SystemInfoService".equals(path) || "/ws/SystemInfoService/".equals(path)) {
                loopback.handleMessage(request);
            }
            if (metadata) {
                dispatchEndpoint(request, response);
                return;
            }
            try (var body = SoapRequestBody.capture(guard.open(input), spillDirectory)) {
                try (var preflight = body.open()) {
                    QName root = checkEnvelope(preflight, request.getCharacterEncoding());
                    // SAAJ reports a SOAP 1.2 envelope as a generic parse error. Preserve
                    // SOAP 1.1 version negotiation without changing HTTP 415 for other media.
                    if ("Envelope".equals(root.getLocalPart())
                            && !SOAPConstants.URI_NS_SOAP_1_1_ENVELOPE.equals(root.getNamespaceURI())
                            && SoapEndpoint.accepts(soapContentType(request.getContentType()))) {
                        throw new SoapRequestRejection(500, "VersionMismatch", "Expected a SOAP 1.1 Envelope");
                    }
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
        } catch (ServletException | IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new ServletException(failure);
        }
    }

    private void dispatchEndpoint(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        if (customDispatcher != null) {
            customDispatcher.dispatch(request, response);
            return;
        }
        dispatcher.service(request, response);
    }

    /** Write profile and paging metadata before committing either a response or a fault. */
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
            if (input.attributes().get(ScheduleSyncHeaders.RESULT) instanceof ScheduleSyncHeaders.Result page) {
                response.setHeader(ScheduleSyncHeaders.MORE, Boolean.toString(page.more()));
                if (page.next() != null) response.setHeader(ScheduleSyncHeaders.NEXT, page.next());
            }
        }
    }

    private static void fault(HttpServletResponse response, int status, String code, String text)
            throws IOException, ServletException {
        fault(response, status, faultCode(code), text, null);
    }

    static QName faultCode(String code) {
        return new QName("http://schemas.xmlsoap.org/soap/envelope/", code, "soap");
    }

    static void fault(HttpServletResponse response, int status, QName code, String text, QName detail)
            throws IOException, ServletException {
        response.setStatus(status);
        response.setContentType("text/xml;charset=UTF-8");
        try {
            var soap = MessageFactory.newInstance().createMessage();
            soap.getSOAPHeader().detachNode();
            var fault = soap.getSOAPBody().addFault(code, text);
            if (detail != null) fault.addDetail().addDetailEntry(detail);
            soap.writeTo(response.getOutputStream());
        } catch (SOAPException failure) {
            throw new ServletException(failure);
        }
    }

    /** Both passes use the HTTP charset when present, otherwise the XML declaration or BOM. */
    static XMLStreamReader envelopeReader(InputStream input, String charset) throws XMLStreamException {
        var factory = BoundedXmlInputFactory.create();
        // The StAX-to-SAAJ bridge copies CHARACTERS events but drops distinct CDATA events.
        factory.setProperty(XMLInputFactory2.P_REPORT_CDATA, false);
        return charset == null ? factory.createXMLStreamReader(input)
                : factory.createXMLStreamReader(input, charset);
    }

    private static QName checkEnvelope(InputStream input, String charset) throws XMLStreamException {
        var reader = envelopeReader(input, charset);
        try {
            QName root = null;
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) throw new XMLStreamException("DTD disabled");
                if (event == XMLStreamConstants.START_ELEMENT && root == null) root = reader.getName();
            }
            if (root == null) throw new XMLStreamException("Missing document element");
            return root;
        } finally {
            reader.close();
        }
    }

    // The SOAP writer reuses the request charset for its XML writer. Use the canonical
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
            // Leave malformed parameters and unknown charsets to the SOAP reader.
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
            dispatcher = null;
            super.destroy();
        }
    }
}
