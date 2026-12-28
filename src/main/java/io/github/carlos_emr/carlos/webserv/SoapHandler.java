/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.SoapEnvelopeOrder;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.wss4j.common.cache.MemoryReplayCache;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.handler.RequestData;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Apply CARLOS policies to a document/literal SOAP 1.1 endpoint. */
final class SoapHandler {
    private static final String WSDL = "http://schemas.xmlsoap.org/wsdl/";
    private final Schema schema;
    private final SoapLegacyInputs legacyInputs;
    private final String namespace;
    private final String portName;
    private final Set<String> operations = new HashSet<>();
    private final Authentication authentication;

    /** One application-wide audit budget, replay cache and immutable-in-use validator configuration. */
    static final class Authentication implements AutoCloseable {
        private final WSSConfig config = SoapAuthentication.buildRestrictedWssConfig(true);
        private final SoapAuthentication audit;
        private final MemoryReplayCache nonces = new MemoryReplayCache();

        Authentication(OscarUsernameTokenValidator validator) {
            this(validator, new FailureAuditBudget());
        }

        Authentication(OscarUsernameTokenValidator validator, FailureAuditBudget budget) {
            audit = new SoapAuthentication(budget);
            config.setValidator(WSConstants.USERNAME_TOKEN, java.util.Objects.requireNonNull(validator));
        }

        void check(SOAPMessage message) throws SOAPException {
            var context = SoapRequestContext.current();
            var request = context.request();
            var data = new RequestData();
            data.setMsgContext(context);
            data.setWssConfig(config);
            data.setRequiredPasswordType(WSConstants.PASSWORD_TEXT);
            data.setNonceReplayCache(nonces);
            data.setCallbackHandler(callbacks -> { });
            try {
                var engine = new WSSecurityEngine();
                engine.setWssConfig(config);
                var result = engine.processSecurityHeader(message.getSOAPPart(), data);
                if (result == null || result.getResults().size() != 1
                        || !result.getActionResults().containsKey(WSConstants.UT)) {
                    throw new WSSecurityException(WSSecurityException.ErrorCode.INVALID_SECURITY);
                }
                audit.success(request);
            } catch (WSSecurityException failure) {
                audit.failure(request.getRemoteAddr());
                context.response().setStatus(SoapAuthentication.status(failure));
                throw new SOAPFaultException(SOAPFactory.newInstance().createFault(
                        "A security error was encountered when verifying the message",
                        new QName("http://ws.apache.org/wss4j", "SecurityError", "wsse")));
            }
        }

        @Override public void close() throws IOException { nonces.close(); }
    }

    SoapHandler(Element wsdl, Authentication authentication) throws SAXException {
        this.authentication = authentication;
        namespace = wsdl.getAttribute("targetNamespace");
        var types = wsdl.getElementsByTagNameNS(XMLConstants.W3C_XML_SCHEMA_NS_URI, "schema");
        var ports = wsdl.getElementsByTagNameNS(WSDL, "portType");
        if (types.getLength() != 1 || ports.getLength() != 1) throw new IllegalArgumentException("Unexpected WSDL");
        var port = (Element) ports.item(0);
        portName = port.getAttribute("name");
        var names = port.getElementsByTagNameNS(WSDL, "operation");
        for (int i = 0; i < names.getLength(); i++) {
            if (!operations.add(((Element) names.item(i)).getAttribute("name"))) {
                throw new IllegalArgumentException("Duplicate SOAP operation on " + portName);
            }
        }
        if (operations.isEmpty()) throw new IllegalArgumentException("No operations");
        var factory = SchemaFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        legacyInputs = new SoapLegacyInputs((Element) types.item(0), operations);
        schema = factory.newSchema(new DOMSource(types.item(0)));
    }

    Set<String> operations() { return Set.copyOf(operations); }

    Element payload(SOAPMessage message) throws SOAPException, IOException {
        if (!SoapEnvelopeOrder.isValid(message.getSOAPPart().getEnvelope())) {
            throw SoapServiceFaults.client("Invalid SOAP envelope");
        }
        var header = message.getSOAPHeader();
        if (header != null) {
            var entries = header.examineAllHeaderElements();
            while (entries.hasNext()) {
                var entry = entries.next();
                String actor = entry.getActor();
                boolean targeted = actor == null || actor.isEmpty() || actor.equals(jakarta.xml.soap.SOAPConstants.URI_SOAP_ACTOR_NEXT);
                if (targeted && entry.getMustUnderstand()
                        && !(authentication != null && entry.getElementQName().equals(new QName(WSConstants.WSSE_NS, "Security")))) {
                    throw new SoapRequestRejection(500, "MustUnderstand", "Unsupported SOAP header");
                }
            }
        }
        if (authentication != null) authentication.check(message);
        Element payload = null;
        for (var node = message.getSOAPBody().getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) {
                if (payload != null) throw SoapServiceFaults.client("Expected one SOAP operation");
                payload = element;
            }
        }
        if (payload == null) throw SoapServiceFaults.client("Expected one SOAP operation");
        validate(SoapRequestContext.current().request(), payload);
        return payload;
    }

    /** The published SOAP 1.1 bindings have empty actions. Existing clients also use the default WS-A input URI. */
    private void checkAction(HttpServletRequest request, String operation) {
        String action = request.getHeader("SOAPAction");
        if (action == null) return;
        if (action.length() >= 2 && ((action.startsWith("\"") && action.endsWith("\""))
                || (action.startsWith("'") && action.endsWith("'")))) {
            action = action.substring(1, action.length() - 1);
        }
        String expected = namespace + portName + "/" + operation;
        if (action.isEmpty() || action.equals(expected) || action.equals(expected + "Request")) return;
        throw SoapServiceFaults.server("The given SOAPAction " + action + " does not match an operation.");
    }

    private void validate(HttpServletRequest request, Element input) throws IOException {
        var actual = new QName(input.getNamespaceURI(), input.getLocalName());
        var expected = new QName(namespace, actual.getLocalPart());
        if (!operations.contains(actual.getLocalPart())) {
            throw SoapServiceFaults.client("Message part " + actual
                    + " was not recognized.  (Does it exist in service WSDL?)");
        }
        if (!actual.equals(expected)) {
            throw SoapServiceFaults.client("Unexpected wrapper element " + actual + " found.   Expected " + expected + ".");
        }
        checkAction(request, actual.getLocalPart());
        try {
            XmlUtils.createSecureValidator(schema).validate(new DOMSource(input));
        } catch (SAXException invalid) {
            Element compatible = legacyInputs.forValidation(input);
            if (compatible == null) throw validationFault(invalid);
            try {
                XmlUtils.createSecureValidator(schema).validate(new DOMSource(compatible));
            } catch (SAXException malformed) {
                throw validationFault(malformed);
            }
        }
    }

    private static RuntimeException validationFault(SAXException invalid) {
        // Match the JAXB integer conversion fault without reporting arbitrary parser diagnostics.
        var error = invalid.getMessage();
        var number = java.util.regex.Pattern.compile(
                "cvc-datatype-valid\\.1\\.2\\.1: '([^'\\r\\n]{1,64})' is not a valid value for '(?:integer|int|long)'\\.")
                .matcher(error == null ? "" : error);
        if (number.matches()) return SoapServiceFaults.client("Unmarshalling Error: Not a number: " + number.group(1) + " ");
        return SoapServiceFaults.client("Invalid SOAP request");
    }
}
