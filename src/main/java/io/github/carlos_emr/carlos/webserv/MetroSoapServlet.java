/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import com.google.common.net.MediaType;
import com.sun.xml.ws.transport.http.servlet.WSServletDelegate;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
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
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Synchronous Metro transport for the published CARLOS SOAP 1.1 contracts. */
public final class MetroSoapServlet extends HttpServlet {
    private static final Pattern XML_ENCODING_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9._-]*");
    private final SoapEndpointSwitchInInterceptor endpoints = new SoapEndpointSwitchInInterceptor();
    private final LoopbackOnlyInInterceptor loopback = new LoopbackOnlyInInterceptor();
    private final SoapRequestGuardInInterceptor guard;
    private final transient BeanFactory services;
    private final transient OscarUsernameTokenValidator validator;
    private transient Path spillDirectory;
    private transient MetroEndpoints publisher;
    private transient WSServletDelegate delegate;

    /** Container entry point. Spring owns the services, validator and transactional proxies. */
    public MetroSoapServlet() {
        services = null;
        validator = null;
        guard = new SoapRequestGuardInInterceptor();
    }

    public MetroSoapServlet(BeanFactory services, OscarUsernameTokenValidator validator) {
        this(services, validator, new SoapRequestGuardInInterceptor());
    }

    MetroSoapServlet(BeanFactory services, OscarUsernameTokenValidator validator, SoapRequestGuardInInterceptor guard) {
        this.services = Objects.requireNonNull(services);
        this.validator = Objects.requireNonNull(validator);
        this.guard = Objects.requireNonNull(guard);
    }

    @Override public void init() throws ServletException {
        var context = getServletContext();
        BeanFactory beans = services == null
                ? WebApplicationContextUtils.getRequiredWebApplicationContext(context) : services;
        var tokens = validator == null ? beans.getBean("oscarUsernameTokenValidator", OscarUsernameTokenValidator.class) : validator;
        spillDirectory = SoapAttachmentSpillDirectory.resolveOrCreate().toPath();
        var candidate = new MetroEndpoints(beans, tokens);
        try {
            delegate = new WSServletDelegate(candidate.publish(context), context);
            publisher = candidate;
        } catch (ServletException | RuntimeException | Error failure) {
            try {
                candidate.close();
            } catch (Exception disposal) {
                failure.addSuppressed(disposal);
            }
            throw failure;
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
                delegate.doGet(metadataRequest(request), response, getServletContext());
                return;
            }
            try (var body = SoapRequestBody.capture(guard.open(input), spillDirectory)) {
                try (var preflight = body.open()) {
                    checkEnvelope(preflight, request.getCharacterEncoding());
                }
                responseHeaders(input);
                try (var replay = body.open()) {
                    SoapRequestContext.bind(input).call(() -> {
                        delegate.doPost(replay(request, replay), response, getServletContext());
                        return null;
                    });
                }
            }
        } catch (SoapRequestRejection rejected) {
            responseHeaders(input);
            fault(response, rejected.getStatusCode(), rejected.getFaultCode(), rejected.getMessage());
        } catch (XMLStreamException malformed) {
            responseHeaders(input);
            fault(response, 500, "Client", "Problems creating SAAJ object model");
        }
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
            if (input.attributes().get(ScheduleSyncHeaders.RESULT) instanceof ScheduleSyncHeaders.Result page) {
                response.setHeader(ScheduleSyncHeaders.MORE, Boolean.toString(page.more()));
                if (page.next() != null) response.setHeader(ScheduleSyncHeaders.NEXT, page.next());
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

    // Metro prefers forwarded headers and ignores the separate port sent by nginx.
    // Use the public origin already resolved by Tomcat's RemoteIpValve for WSDL addresses.
    private static HttpServletRequest metadataRequest(HttpServletRequest request) {
        String query = metadataQuery(request.getQueryString());
        String host = request.getServerName();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        int port = request.getServerPort();
        boolean defaultPort = (port == 80 && "http".equalsIgnoreCase(request.getScheme()))
                || (port == 443 && "https".equalsIgnoreCase(request.getScheme()));
        String authority = defaultPort ? host : host + ":" + port;
        return new HttpServletRequestWrapper(request) {
            @Override public String getQueryString() { return query; }
            @Override public String getHeader(String name) {
                if (AsciiStrings.equalsIgnoreCase(name, "X-Forwarded-Host")
                        || AsciiStrings.equalsIgnoreCase(name, "X-Forwarded-Proto")) return null;
                if (AsciiStrings.equalsIgnoreCase(name, "Host")) return authority;
                return super.getHeader(name);
            }
        };
    }

    // Metro recognizes only the literal query "wsdl" or "WSDL". Existing clients also send an empty
    // case-insensitive wsdl parameter alongside unrelated query parameters.
    private static String metadataQuery(String query) {
        if (query != null && !query.equals("wsdl")) {
            for (String parameter : query.split("&")) {
                if ("wsdl".equalsIgnoreCase(parameter) || "wsdl=".equalsIgnoreCase(parameter)) return "wsdl";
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

    // Metro matches text/xml case-sensitively and uses the HTTP charset in the reply's
    // XML declaration. Some HTTP aliases, such as 819, violate the XML 1.0 EncName grammar.
    static String soapContentType(String value) {
        int separator = value.indexOf(';');
        String type = separator < 0 ? value : value.substring(0, separator);
        if (!AsciiStrings.equalsIgnoreCase(type.trim(), "text/xml")) return value;
        String normalized = "text/xml" + value.substring(type.length());
        try {
            var mime = MediaType.parse(normalized);
            var charsets = mime.parameters().get("charset");
            if (charsets.size() == 1 && !XML_ENCODING_NAME.matcher(charsets.getFirst()).matches()) {
                return mime.withCharset(Charset.forName(charsets.getFirst())).toString();
            }
        } catch (IllegalArgumentException unsupported) {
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
            if (delegate != null) delegate.destroy();
        } finally {
            if (publisher != null) {
                try {
                    publisher.close();
                } catch (IOException | RuntimeException failure) {
                    log("Could not dispose CARLOS SOAP endpoints", failure);
                }
            }
            publisher = null;
            delegate = null;
            super.destroy();
        }
    }
}
