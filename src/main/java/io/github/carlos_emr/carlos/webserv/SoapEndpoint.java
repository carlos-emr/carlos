/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.MimeHeaders;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.commons.io.ByteOrderMark;
import org.apache.commons.io.input.BOMInputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.HttpRequestHandler;
import org.w3c.dom.Element;

import javax.xml.namespace.QName;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Spring MVC handler for one published SOAP 1.1 contract and its WSDL. */
final class SoapEndpoint implements HttpRequestHandler {
    private final byte[] wsdl;
    private final SoapHandler policy;
    private final SoapOperations binding;
    private final String namespace;

    SoapEndpoint(String service, Class<?> type, Object bean, SoapHandler.Authentication authentication) throws Exception {
        wsdl = new ClassPathResource("wsdl/published/" + service + ".wsdl").getContentAsByteArray();
        var contract = readContract();
        namespace = contract.getAttribute("targetNamespace");
        policy = new SoapHandler(contract, authentication);
        binding = new SoapOperations(type, bean, namespace, policy.operations());
    }

    Set<String> operations() { return binding.operations(); }

    static boolean accepts(String contentType) {
        return contentType == null || contentType.equals("text/xml") || contentType.startsWith("text/xml;");
    }

    private Element readContract() throws Exception {
        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        return parser.newDocumentBuilder().parse(new ByteArrayInputStream(wsdl)).getDocumentElement();
    }

    @Override public void handleRequest(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            if ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod())) {
                metadata(request, response);
                return;
            }
            String contentType = request.getHeader("Content-Type");
            if (!accepts(contentType)) {
                response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
                return;
            }
            var headers = new MimeHeaders();
            // Preserve the SOAP 1.1 default for legacy clients that omit this header.
            headers.setHeader("Content-Type", contentType == null ? "text/xml" : contentType);
            // SAAJ fails to recognize XML declarations after a redundant byte-order mark.
            // Preflight and byte limits saw the original bytes. Generic UTF-16 needs its BOM.
            var mark = ByteOrderMark.UTF_8;
            String encoding = request.getCharacterEncoding();
            Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding, null);
            if (StandardCharsets.UTF_16LE.equals(charset)) mark = ByteOrderMark.UTF_16LE;
            if (StandardCharsets.UTF_16BE.equals(charset)) mark = ByteOrderMark.UTF_16BE;
            try (var body = BOMInputStream.builder().setInputStream(request.getInputStream())
                    .setByteOrderMarks(mark).get()) {
                var message = MessageFactory.newInstance().createMessage(headers, body);
                binding.invoke(policy.payload(message), response);
            }
        } catch (SOAPFaultException fault) {
            var detail = fault.getFault();
            int status = response.getStatus() >= 400 ? response.getStatus() : 500;
            SoapServlet.fault(response, status, detail.getFaultCodeAsQName(), detail.getFaultString(), null);
        } catch (NotAuthorisedException denied) {
            // The login contract uses an empty typed detail, with the reason only in faultstring.
            SoapServlet.fault(response, 500, SoapServlet.faultCode("Server"), denied.getMessage(),
                    new QName(namespace, "NotAuthorisedException", "ws"));
        } catch (SoapRequestRejection rejected) {
            SoapServlet.fault(response, rejected.getStatusCode(), SoapServlet.faultCode(rejected.getFaultCode()),
                    rejected.getMessage(), null);
        } catch (SOAPException malformed) {
            SoapServlet.fault(response, 500, SoapServlet.faultCode("Client"), "Problems creating SAAJ object model", null);
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            MiscUtils.getLogger().error("SOAP dispatch failed: {}", LogSafe.exceptionTrace(failure));
            if (response.isCommitted()) throw new ServletException(failure);
            response.resetBuffer();
            SoapServlet.fault(response, 500, SoapServlet.faultCode("Server"), "SOAP service failed", null);
        }
    }

    private void metadata(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String query = request.getQueryString();
        if (query != null) {
            for (String parameter : query.split("&")) {
                if (AsciiStrings.equalsIgnoreCase("wsdl", parameter) || AsciiStrings.equalsIgnoreCase("wsdl=", parameter)) {
                    // Change only soap:address on a request-local document. The container
                    // has already applied its trusted proxy and servlet mapping rules.
                    var contract = readContract();
                    var address = (Element) contract.getElementsByTagNameNS("http://schemas.xmlsoap.org/wsdl/soap/", "address").item(0);
                    address.setAttribute("location", baseAddress(request) + ContainerRequestPath.of(request));
                    response.setContentType("text/xml;charset=UTF-8");
                    XmlUtils.createSecureTransformerFactory().newTransformer()
                            .transform(new DOMSource(contract), new StreamResult(response.getOutputStream()));
                    return;
                }
            }
        }
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
    }

    private static String baseAddress(HttpServletRequest request) {
        String host = request.getServerName();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        String scheme = request.getScheme();
        int port = request.getServerPort();
        boolean defaultPort = (port == 80 && AsciiStrings.equalsIgnoreCase("http", scheme))
                || (port == 443 && AsciiStrings.equalsIgnoreCase("https", scheme));
        return scheme + "://" + host + (defaultPort ? "" : ":" + port) + request.getContextPath();
    }
}
