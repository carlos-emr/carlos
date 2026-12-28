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
import jakarta.xml.soap.SOAPMessage;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.codehaus.stax2.XMLInputFactory2;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.context.support.WebApplicationContextUtils;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Objects;
import java.util.Set;

/** Synchronous Spring MVC transport for the published CARLOS SOAP 1.1 contracts. */
public final class SoapServlet extends HttpServlet {
    private static final String SOAP_11_NS = SOAPConstants.URI_NS_SOAP_1_1_ENVELOPE;
    static final int MAX_PREAUTH_HEADER_BYTES = 32 * 1024;
    private static final byte[] SECURITY_FAULT_BODY = (
            "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\">"
            + "<soap:Body><soap:Fault>"
            + "<faultcode xmlns:ns1=\"http://ws.apache.org/wss4j\">ns1:SecurityError</faultcode>"
            + "<faultstring>" + SoapHandler.SECURITY_FAULT_TEXT + "</faultstring>"
            + "</soap:Fault></soap:Body></soap:Envelope>").getBytes(StandardCharsets.UTF_8);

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
                } catch (RuntimeException disposal) {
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
            if (publisher != null && !publisher.isPublished(path)) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            String serviceName = SoapEndpointSwitchInInterceptor.extractServiceNameFromPath(path);
            if (AsciiStrings.equalsIgnoreCase("SystemInfoService", serviceName)) {
                loopback.handleMessage(request);
            }
            if (metadata) {
                if (!SoapEndpoint.requestsWsdl(request.getQueryString())) {
                    response.setHeader("Allow", "POST");
                    responseHeaders(input);
                    fault(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Client",
                            "GET requests are only supported for WSDL metadata");
                    return;
                }
                dispatchEndpoint(request, response);
                return;
            }
            try (InputStream bounded = guard.open(input)) {
                dispatchPost(input, serviceName, bounded);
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

    private void dispatchPost(SoapRequestContext input, String serviceName, InputStream bounded)
            throws Exception {
        HttpServletRequest request = input.request();
        HttpServletResponse response = input.response();
        ParsedContentType contentType = parseContentType(request.getHeader("Content-Type"));
        if (contentType == null) {
            if (!response.isCommitted()) response.setHeader("Connection", "close");
            throw new SoapRequestRejection(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, "Client",
                    "Unsupported SOAP Content-Type");
        }
        byte[] prefix = new byte[0];
        InputStream remaining = bounded;
        if (publisher != null && SoapEndpoints.requiresAuthentication(serviceName)) {
            var authentication = publisher.authentication();
            prefix = bounded.readNBytes(MAX_PREAUTH_HEADER_BYTES);
            SOAPMessage headerOnly = extractHeaderOnlyMessage(prefix, contentType.charset());
            int failureStatus = headerOnly == null
                    ? authentication.rejectPreSaaj(input, WSSecurityException.ErrorCode.INVALID_SECURITY)
                    : authentication.checkPreSaaj(input, headerOnly);
            if (failureStatus != 0) {
                if (!response.isCommitted()) response.setHeader("Connection", "close");
                responseHeaders(input);
                securityFault(response, failureStatus);
                return;
            }
            // A short readNBytes already reached EOF. Don't charge authentication time
            // to the receive deadline by probing the completed request again.
            if (prefix.length < MAX_PREAUTH_HEADER_BYTES) {
                remaining = InputStream.nullInputStream();
            }
        }
        try (var fullStream = new SequenceInputStream(new ByteArrayInputStream(prefix), remaining);
             var body = SoapRequestBody.capture(fullStream, spillDirectory)) {
            try (var preflight = body.open()) {
                checkEnvelopeVersion(checkEnvelope(preflight, contentType.charset()));
            }
            responseHeaders(input);
            try (var replay = body.open()) {
                SoapRequestContext.bind(input).call(() -> {
                    dispatchEndpoint(replay(request, replay, contentType), response);
                    return null;
                });
            }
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

    private static void securityFault(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType("text/xml;charset=UTF-8");
        response.getOutputStream().write(SECURITY_FAULT_BODY);
    }

    private static void fault(HttpServletResponse response, int status, String code, String text)
            throws IOException, ServletException {
        fault(response, status, faultCode(code), text, null);
    }

    static QName faultCode(String code) {
        return new QName(SOAP_11_NS, code, "soap");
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

    record ParsedContentType(String canonical, String charset) {}

    /** Parse the HTTP charset once, before reading any WS-Security or payload XML. */
    static ParsedContentType parseContentType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String normalized = SoapMediaType.normalize(raw);
        try {
            var mime = MediaType.parse(normalized);
            if (!"text".equals(mime.type()) || !"xml".equals(mime.subtype())) return null;
            var charsets = mime.parameters().get("charset");
            if (charsets.isEmpty()) return new ParsedContentType(normalized, null);
            if (charsets.size() > 1) return null;
            String name = charsets.getFirst();
            Charset charset = Charset.forName(name);
            String canonical = AsciiStrings.equalsIgnoreCase(name, charset.name())
                    ? normalized : mime.withCharset(charset).toString();
            return new ParsedContentType(canonical, charset.name());
        } catch (IllegalArgumentException unsupported) {
            return null;
        }
    }

    /** Header, preflight and SAAJ all use the HTTP charset or fall back to the XML declaration or BOM. */
    static XMLStreamReader envelopeReader(InputStream input, String charset) throws XMLStreamException, IOException {
        var factory = BoundedXmlInputFactory.create();
        // The StAX-to-SAAJ bridge copies CHARACTERS events but drops distinct CDATA events.
        factory.setProperty(XMLInputFactory2.P_REPORT_CDATA, false);
        if (charset == null) {
            return factory.createXMLStreamReader(input);
        }
        // Woodstox assumes little-endian for an explicit generic UTF-32 charset.
        // XML starts with a BOM, '<' or XML whitespace. In UTF-32 the first byte
        // of each is zero only in big-endian order, even without a BOM.
        if (StandardCharsets.UTF_32.name().equals(charset)) {
            var buffered = new BufferedInputStream(input);
            buffered.mark(1);
            String order = buffered.read() == 0 ? "UTF-32BE" : "UTF-32LE";
            buffered.reset();
            return factory.createXMLStreamReader(buffered, order);
        }
        return factory.createXMLStreamReader(input, charset);
    }

    /**
     * Streams only {@code <soap:Envelope>} and {@code <soap:Header>} from the bounded pre-auth prefix
     * and constructs a header-only {@link SOAPMessage} with an empty {@code <soap:Body/>}. Returns
     * {@code null} when no complete SOAP header exists within {@link #MAX_PREAUTH_HEADER_BYTES}.
     */
    private static SOAPMessage extractHeaderOnlyMessage(byte[] prefix, String charset)
            throws XMLStreamException, IOException, ServletException {
        boolean truncated = prefix.length >= MAX_PREAUTH_HEADER_BYTES;
        var out = new ByteArrayOutputStream(Math.min(Math.max(prefix.length, 256), MAX_PREAUTH_HEADER_BYTES));
        XMLStreamReader reader = envelopeReader(new ByteArrayInputStream(prefix), charset);
        boolean dtdEncountered = false;
        try {
            XMLStreamWriter writer = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(out, "UTF-8");
            try {
                String envPrefix = null;
                boolean foundHeader = false;
                int depth = 0;
                while (reader.hasNext()) {
                    int event = reader.next();
                    if (event == XMLStreamConstants.DTD) {
                        dtdEncountered = true;
                        throw new XMLStreamException("DTD disabled");
                    }
                    if (event == XMLStreamConstants.START_ELEMENT) {
                        depth++;
                        if (depth == 1) {
                            checkEnvelopeVersion(reader.getName());
                            if (!"Envelope".equals(reader.getLocalName())) {
                                return null;
                            }
                            envPrefix = Objects.toString(reader.getPrefix(), "");
                            writer.writeStartDocument("UTF-8", "1.0");
                            writeStartElementWithAttributes(reader, writer);
                        } else if (depth == 2) {
                            if (!SOAP_11_NS.equals(reader.getNamespaceURI()) || !"Header".equals(reader.getLocalName())) {
                                return null;
                            }
                            foundHeader = true;
                            writeStartElementWithAttributes(reader, writer);
                        } else {
                            writeStartElementWithAttributes(reader, writer);
                        }
                    } else if (event == XMLStreamConstants.END_ELEMENT) {
                        depth--;
                        if (!foundHeader) {
                            return null;
                        }
                        writer.writeEndElement();
                        if (depth == 1) {
                            writer.writeEmptyElement(envPrefix, "Body", SOAP_11_NS);
                            writer.writeEndElement();
                            writer.writeEndDocument();
                            writer.flush();
                            return parseHeaderMessage(out.toByteArray());
                        }
                    } else if (foundHeader && (event == XMLStreamConstants.CHARACTERS
                            || event == XMLStreamConstants.CDATA || event == XMLStreamConstants.SPACE)) {
                        // hasText() also includes comments, which are not part of a token's value.
                        writer.writeCharacters(reader.getTextCharacters(), reader.getTextStart(), reader.getTextLength());
                    }
                }
                return null;
            } finally {
                writer.close();
            }
        } catch (XMLStreamException failure) {
            if (!dtdEncountered && truncated) {
                // The envelope/header did not complete within the 32 KiB pre-auth ceiling.
                return null;
            }
            throw failure;
        } finally {
            reader.close();
        }
    }

    // Preserve the same version fault whether the root is read during header authentication
    // or during the full preflight on a service without WS-Security.
    private static void checkEnvelopeVersion(QName root) {
        if ("Envelope".equals(root.getLocalPart()) && !SOAP_11_NS.equals(root.getNamespaceURI())) {
            throw new SoapRequestRejection(500, "VersionMismatch", "Expected a SOAP 1.1 Envelope");
        }
    }

    private static SOAPMessage parseHeaderMessage(byte[] bytes) throws IOException, ServletException {
        try {
            return MessageFactory.newInstance().createMessage(null, new ByteArrayInputStream(bytes));
        } catch (SOAPException failure) {
            throw new ServletException(failure);
        }
    }

    private static void writeStartElementWithAttributes(XMLStreamReader reader, XMLStreamWriter writer)
            throws XMLStreamException {
        String uri = Objects.toString(reader.getNamespaceURI(), "");
        String local = reader.getLocalName();
        if (!uri.isEmpty()) {
            writer.writeStartElement(Objects.toString(reader.getPrefix(), ""), local, uri);
        } else {
            writer.writeStartElement(local);
        }
        for (int i = 0; i < reader.getNamespaceCount(); i++) {
            String nsPrefix = Objects.toString(reader.getNamespacePrefix(i), "");
            String nsUri = Objects.toString(reader.getNamespaceURI(i), "");
            if (nsPrefix.isEmpty()) {
                writer.writeDefaultNamespace(nsUri);
            } else {
                writer.writeNamespace(nsPrefix, nsUri);
            }
        }
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            String attrUri = Objects.toString(reader.getAttributeNamespace(i), "");
            String attrLocal = reader.getAttributeLocalName(i);
            String attrVal = reader.getAttributeValue(i);
            if (!attrUri.isEmpty()) {
                writer.writeAttribute(Objects.toString(reader.getAttributePrefix(i), ""), attrUri, attrLocal, attrVal);
            } else {
                writer.writeAttribute(attrLocal, attrVal);
            }
        }
    }

    static QName checkEnvelope(InputStream input, String charset) throws XMLStreamException, IOException {
        var reader = envelopeReader(input, charset);
        int depth = 0;
        int headerCount = 0;
        QName root = null;
        try {
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) {
                    throw new XMLStreamException("DTD disabled");
                }
                if (event == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    if (depth == 1) root = reader.getName();
                    if (depth == 2 && SOAP_11_NS.equals(reader.getNamespaceURI()) && "Header".equals(reader.getLocalName())) {
                        headerCount++;
                        if (headerCount > 1) {
                            throw new SoapRequestRejection(HttpServletResponse.SC_BAD_REQUEST, "Client",
                                    "Multiple SOAP headers are not supported");
                        }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    depth--;
                }
            }
            if (root == null) throw new XMLStreamException("Missing document element");
            return root;
        } finally {
            reader.close();
        }
    }

    private static HttpServletRequest replay(HttpServletRequest request, InputStream body, ParsedContentType contentType) {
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

            @Override public String getCharacterEncoding() { return contentType.charset(); }
            @Override public String getContentType() { return contentType.canonical(); }

            @Override public String getHeader(String name) {
                return AsciiStrings.equalsIgnoreCase(name, "Content-Type") ? contentType.canonical() : super.getHeader(name);
            }

            @Override public Enumeration<String> getHeaders(String name) {
                return AsciiStrings.equalsIgnoreCase(name, "Content-Type")
                        ? Collections.enumeration(Collections.singletonList(contentType.canonical())) : super.getHeaders(name);
            }
        };
    }

    @Override public void destroy() {
        try {
            if (publisher != null) {
                try {
                    publisher.close();
                } catch (RuntimeException failure) {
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
