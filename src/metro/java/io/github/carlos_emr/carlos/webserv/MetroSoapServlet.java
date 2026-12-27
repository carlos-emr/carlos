/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import com.ctc.wstx.api.WstxInputProperties;
import com.ctc.wstx.stax.WstxInputFactory;
import com.sun.xml.ws.transport.http.servlet.ServletAdapter;
import com.sun.xml.ws.transport.http.servlet.WSServletDelegate;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPException;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Synchronous Metro transport with the existing CARLOS ingress, profile and paging policies. */
final class MetroSoapServlet extends HttpServlet {
    private final List<ServletAdapter> adapters;
    private final SoapEndpointSwitchInInterceptor endpoints = new SoapEndpointSwitchInInterceptor();
    private final SoapRequestGuardInInterceptor guard = new SoapRequestGuardInInterceptor();
    private final LoopbackOnlyInInterceptor loopback = new LoopbackOnlyInInterceptor();
    private final XmlProfileInInterceptor profiles = new XmlProfileInInterceptor();
    private WSServletDelegate delegate;

    MetroSoapServlet(List<ServletAdapter> adapters) {
        this.adapters = adapters;
    }

    @Override public void init() {
        delegate = new WSServletDelegate(adapters, getServletContext());
    }

    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        dispatch(request, response, true);
    }

    @Override protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        dispatch(request, response, false);
    }

    private void dispatch(HttpServletRequest request, HttpServletResponse response, boolean metadata)
            throws ServletException, IOException {
        var input = new MessageImpl();
        new ExchangeImpl().setInMessage(input);
        input.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        input.put(AbstractHTTPDestination.HTTP_RESPONSE, response);
        var headers = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        for (var name : Collections.list(request.getHeaderNames())) {
            headers.put(name, Collections.list(request.getHeaders(name)));
        }
        input.put(Message.PROTOCOL_HEADERS, headers);
        try {
            profiles.handleMessage(input);
            endpoints.handleMessage(input);
            if ("/ws/SystemInfoService".equals(request.getServletPath())
                    || "/ws/SystemInfoService/".equals(request.getServletPath())) loopback.handleMessage(input);
            if (metadata) {
                delegate.doGet(metadataRequest(request), response, getServletContext());
                return;
            }
            input.setContent(InputStream.class, request.getInputStream());
            guard.handleMessage(input);
            // Check parser limits before Metro or WSS4J can materialize a message.
            byte[] bytes = input.getContent(InputStream.class).readAllBytes();
            checkEnvelope(bytes, request.getCharacterEncoding());
            responseHeaders(input);
            SoapRequestContext.bind(input).call(() -> {
                delegate.doPost(replay(request, bytes), response, getServletContext());
                return null;
            });
        } catch (Fault rejected) {
            responseHeaders(input);
            fault(response, rejected.getStatusCode(),
                    Fault.FAULT_CODE_CLIENT.equals(rejected.getFaultCode()) ? "Client" : "Server", rejected.getMessage());
        } catch (XMLStreamException malformed) {
            responseHeaders(input);
            fault(response, 500, "Client", "Problems creating SAAJ object model");
        }
    }

    static void responseHeaders(Message input) {
        var output = new MessageImpl();
        input.getExchange().setOutMessage(output);
        new XmlProfileOutInterceptor().handleMessage(output);
        new DocumentListProfileOutInterceptor().handleMessage(output);
        new ScheduleSyncOutInterceptor().handleMessage(output);
        var response = (HttpServletResponse) input.get(AbstractHTTPDestination.HTTP_RESPONSE);
        @SuppressWarnings("unchecked")
        var headers = (Map<String, List<String>>) output.get(Message.PROTOCOL_HEADERS);
        headers.forEach((name, values) -> response.setHeader(name, String.join(",", values)));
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

    // Metro recognizes only the literal query "wsdl" or "WSDL". CXF also reads an empty
    // case-insensitive wsdl parameter alongside unrelated query parameters.
    private static HttpServletRequest metadataRequest(HttpServletRequest request) {
        String query = request.getQueryString();
        if (query != null && !query.equals("wsdl")) {
            for (String parameter : query.split("&")) {
                if ("wsdl".equalsIgnoreCase(parameter) || "wsdl=".equalsIgnoreCase(parameter)) {
                    return new HttpServletRequestWrapper(request) {
                        @Override public String getQueryString() { return "wsdl"; }
                    };
                }
            }
        }
        return request;
    }

    private static void checkEnvelope(byte[] bytes, String charset) throws XMLStreamException {
        var factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(WstxInputProperties.P_MAX_ELEMENT_DEPTH, 100);
        factory.setProperty(WstxInputProperties.P_MAX_CHILDREN_PER_ELEMENT, 10000);
        factory.setProperty(WstxInputProperties.P_MAX_ELEMENT_COUNT, 50000);
        factory.setProperty(WstxInputProperties.P_MAX_ATTRIBUTES_PER_ELEMENT, 500);
        factory.setProperty(WstxInputProperties.P_MAX_ATTRIBUTE_SIZE, 65536);
        factory.setProperty(WstxInputProperties.P_MAX_TEXT_LENGTH, 67108864);
        factory.setProperty(WstxInputProperties.P_MAX_CHARACTERS, 67108864);
        // Use the same HTTP encoding as Metro, falling back to the XML declaration or BOM.
        var input = new ByteArrayInputStream(bytes);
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

    private static HttpServletRequest replay(HttpServletRequest request, byte[] bytes) {
        return new HttpServletRequestWrapper(request) {
            private final ServletInputStream stream = new ServletInputStream() {
                private final ByteArrayInputStream body = new ByteArrayInputStream(bytes);
                @Override public int read() { return body.read(); }
                @Override public int read(byte[] b, int off, int len) { return body.read(b, off, len); }
                @Override public boolean isFinished() { return body.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("Synchronous SOAP servlet");
                }
            };
            @Override public ServletInputStream getInputStream() { return stream; }
        };
    }

    @Override public void destroy() {
        if (delegate != null) delegate.destroy();
    }
}
