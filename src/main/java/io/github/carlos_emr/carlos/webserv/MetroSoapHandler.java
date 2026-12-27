/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.sun.xml.ws.api.handler.MessageHandler;
import com.sun.xml.ws.api.handler.MessageHandlerContext;
import com.sun.xml.ws.api.message.FilterMessageImpl;
import com.sun.xml.ws.api.message.Message;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.LegacyDrugOrderWriter;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.ProtocolException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.apache.wss4j.common.cache.ReplayCache;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.handler.RequestData;
import org.codehaus.stax2.util.StreamWriterDelegate;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/** Apply CARLOS policies to a document/literal SOAP 1.1 endpoint. */
final class MetroSoapHandler implements SOAPHandler<SOAPMessageContext> {
    private static final String WSDL = "http://schemas.xmlsoap.org/wsdl/";
    static final String SECURITY_FAULT_TEXT = "A security error was encountered when verifying the message";
    private final Schema schema;
    private final MetroLegacyInputs legacyInputs;
    private final String namespace;
    private final String portName;
    private final Set<String> operations = new HashSet<>();
    private final Authentication authentication;

    /** Bounded, SHA-256 keyed nonce replay cache preventing memory exhaustion under spoofed nonces. */
    static final class BoundedReplayCache implements ReplayCache {
        static final int MAX_ENTRIES = 50_000;
        static final Duration MAX_TTL = Duration.ofMinutes(5);

        private final Clock clock;
        private final Cache<String, Instant> entries;

        BoundedReplayCache() {
            this(Clock.systemUTC(), MAX_ENTRIES, MAX_TTL);
        }

        BoundedReplayCache(Clock clock, int maxEntries, Duration maxTtl) {
            this.clock = java.util.Objects.requireNonNull(clock);
            this.entries = Caffeine.newBuilder()
                    .maximumSize(maxEntries)
                    .expireAfterWrite(maxTtl)
                    .build();
        }

        @Override
        public void add(String identifier) {
            add(identifier, clock.instant().plus(MAX_TTL));
        }

        @Override
        public void add(String identifier, Instant expires) {
            if (identifier == null || identifier.isEmpty()) {
                return;
            }
            Instant now = clock.instant();
            Instant maxExpiry = now.plus(MAX_TTL);
            Instant effectiveExpiry = (expires == null || expires.isAfter(maxExpiry)) ? maxExpiry : expires;
            if (!effectiveExpiry.isAfter(now)) {
                return;
            }
            entries.put(digestKey(identifier), effectiveExpiry);
        }

        @Override
        public boolean contains(String identifier) {
            if (identifier == null || identifier.isEmpty()) {
                return false;
            }
            String key = digestKey(identifier);
            Instant expiry = entries.getIfPresent(key);
            if (expiry == null) {
                return false;
            }
            if (!expiry.isAfter(clock.instant())) {
                entries.invalidate(key);
                return false;
            }
            return true;
        }

        @Override
        public void close() {
            entries.invalidateAll();
            entries.cleanUp();
        }

        private static String digestKey(String identifier) {
            return com.google.common.hash.Hashing.sha256()
                    .hashString(identifier, StandardCharsets.UTF_8)
                    .toString();
        }
    }

    /** One application-wide audit budget, replay cache and immutable-in-use validator configuration. */
    static final class Authentication implements AutoCloseable {
        private final WSSConfig config = SoapAuthentication.buildRestrictedWssConfig(true);
        private final SoapAuthentication audit;
        private final BoundedReplayCache nonces = new BoundedReplayCache();

        Authentication(OscarUsernameTokenValidator validator) {
            this(validator, new FailureAuditBudget());
        }

        Authentication(OscarUsernameTokenValidator validator, FailureAuditBudget budget) {
            audit = new SoapAuthentication(budget);
            config.setValidator(WSConstants.USERNAME_TOKEN, java.util.Objects.requireNonNull(validator));
        }

        void check(SOAPMessageContext context) throws SOAPException {
            var request = (HttpServletRequest) context.get(MessageContext.SERVLET_REQUEST);
            try {
                verifyMessage(SoapRequestContext.current(), request, context.getMessage());
            } catch (WSSecurityException failure) {
                audit.failure(request.getRemoteAddr());
                context.put(MessageContext.HTTP_RESPONSE_CODE, SoapAuthentication.status(failure));
                throw new SOAPFaultException(SOAPFactory.newInstance().createFault(
                        SECURITY_FAULT_TEXT,
                        new QName("http://ws.apache.org/wss4j", "SecurityError", "wsse")));
            }
        }

        /**
         * Verifies the WS-Security header extracted before full SAAJ parsing. Returns {@code 0} on
         * success (and marks {@code input} authenticated), or the HTTP fault status ({@code 400}/{@code 401})
         * after recording the budgeted {@code WS_LOGIN_FAILURE} audit entry.
         */
        int checkPreSaaj(SoapRequestContext input, SOAPMessage headerOnlyMessage) {
            HttpServletRequest request = input.request();
            try {
                ScopedValue.CallableOp<Void, WSSecurityException> verify = () -> {
                    verifyMessage(input, request, headerOnlyMessage);
                    return null;
                };
                SoapRequestContext.bind(input).call(verify);
                input.markAuthenticated();
                return 0;
            } catch (WSSecurityException failure) {
                audit.failure(request.getRemoteAddr());
                return SoapAuthentication.status(failure);
            }
        }

        /** Records a budgeted pre-SAAJ structural security rejection (e.g. missing/oversized header). */
        int rejectPreSaaj(SoapRequestContext input, WSSecurityException.ErrorCode code) {
            audit.failure(input.request().getRemoteAddr());
            return SoapAuthentication.status(new WSSecurityException(code));
        }

        private void verifyMessage(SoapRequestContext current, HttpServletRequest request, SOAPMessage message)
                throws WSSecurityException {
            var data = new RequestData();
            data.setMsgContext(current);
            data.setWssConfig(config);
            data.setRequiredPasswordType(WSConstants.PASSWORD_TEXT);
            data.setNonceReplayCache(nonces);
            data.setCallbackHandler(callbacks -> { });
            var engine = new WSSecurityEngine();
            engine.setWssConfig(config);
            var result = engine.processSecurityHeader(message.getSOAPPart(), data);
            if (result == null || result.getResults().size() != 1
                    || !result.getActionResults().containsKey(WSConstants.UT)) {
                throw new WSSecurityException(WSSecurityException.ErrorCode.INVALID_SECURITY);
            }
            audit.success(request);
        }

        @Override public void close() { nonces.close(); }
    }

    MetroSoapHandler(Element wsdl, Authentication authentication) throws SAXException {
        this.authentication = authentication;
        namespace = wsdl.getAttribute("targetNamespace");
        var types = wsdl.getElementsByTagNameNS(XMLConstants.W3C_XML_SCHEMA_NS_URI, "schema");
        var ports = wsdl.getElementsByTagNameNS(WSDL, "portType");
        if (types.getLength() != 1 || ports.getLength() != 1) throw new IllegalArgumentException("Unexpected WSDL");
        var port = (Element) ports.item(0);
        portName = port.getAttribute("name");
        var names = port.getElementsByTagNameNS(WSDL, "operation");
        for (int i = 0; i < names.getLength(); i++) operations.add(((Element) names.item(i)).getAttribute("name"));
        if (operations.isEmpty()) throw new IllegalArgumentException("No operations");
        var factory = SchemaFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        legacyInputs = new MetroLegacyInputs((Element) types.item(0), operations);
        schema = factory.newSchema(new DOMSource(types.item(0)));
    }

    @Override public Set<QName> getHeaders() {
        return authentication == null ? Set.of() : Set.of(new QName(WSConstants.WSSE_NS, "Security"));
    }

    @Override public boolean handleMessage(SOAPMessageContext context) {
        try {
            if (!Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))) {
                SoapRequestContext current = SoapRequestContext.current();
                if (authentication != null && (current == null || !current.isAuthenticated())) {
                    authentication.check(context);
                }
                var body = context.getMessage().getSOAPBody();
                var payload = firstElement(body);
                if (payload == null || hasSibling(payload)) throw SoapServiceFaults.client("Expected one SOAP operation");
                validate(context, payload);
            }
            return true;
        } catch (SOAPException | IOException failure) {
            throw new ProtocolException(failure);
        }
    }

    // SAAJ adds an empty Header when a handler accesses the outgoing message.
    private static void removeEmptyHeader(SOAPMessageContext context) throws SOAPException {
        var header = context.getMessage().getSOAPHeader();
        if (header != null && !header.hasChildNodes() && !header.hasAttributes()) header.detachNode();
    }

    /** The published SOAP 1.1 bindings have empty actions. Existing clients also use the default WS-A input URI. */
    private void checkAction(SOAPMessageContext context, String operation) {
        var request = (HttpServletRequest) context.get(MessageContext.SERVLET_REQUEST);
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

    private void validate(SOAPMessageContext context, Element input) throws IOException {
        var actual = new QName(input.getNamespaceURI(), input.getLocalName());
        var expected = new QName(namespace, actual.getLocalPart());
        if (!operations.contains(actual.getLocalPart())) {
            throw SoapServiceFaults.client("Message part " + actual
                    + " was not recognized.  (Does it exist in service WSDL?)");
        }
        if (!actual.equals(expected)) {
            throw SoapServiceFaults.client("Unexpected wrapper element " + actual + " found.   Expected " + expected + ".");
        }
        checkAction(context, actual.getLocalPart());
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

    /** Metro's message handler can decorate lazy JAXB output without converting a page to SAAJ. */
    static final class PrescriptionOrder implements MessageHandler<MessageHandlerContext> {
        @Override public boolean handleMessage(MessageHandlerContext context) {
            if (Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))
                    && XmlWireProfile.current() == XmlWireProfile.GLASSFISH_LEGACY) {
                context.setMessage(new PrescriptionMessage(context.getMessage()));
            }
            return true;
        }

        @Override public Set<QName> getHeaders() { return Set.of(); }
        @Override public boolean handleFault(MessageHandlerContext context) { return true; }
        @Override public void close(MessageContext context) { }
    }

    static final class PrescriptionMessage extends FilterMessageImpl {
        PrescriptionMessage(Message message) { super(message); }

        @Override public Message copy() { return new PrescriptionMessage(super.copy()); }

        @Override public void writeTo(XMLStreamWriter target) throws XMLStreamException {
            super.writeTo(new StreamWriterDelegate(LegacyDrugOrderWriter.wrap(target)) {
                @Override public Object getProperty(String name) {
                    // Keep Metro's direct OutputStream optimization from bypassing the StAX writer.
                    if ("com.ctc.wstx.outputUnderlyingStream".equals(name)
                            || "http://java.sun.com/xml/stream/properties/outputstream".equals(name)) return null;
                    return super.getProperty(name);
                }
            });
        }
    }

    private static Element firstElement(Element parent) {
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) return element;
        }
        return null;
    }

    private static boolean hasSibling(Element element) {
        for (var node = element.getNextSibling(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element) return true;
        }
        return false;
    }

    @Override public boolean handleFault(SOAPMessageContext context) {
        if (authentication != null || !Boolean.TRUE.equals(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY))) return true;
        try {
            removeEmptyHeader(context);
            var fault = context.getMessage().getSOAPBody().getFault();
            if (fault != null && fault.hasDetail()) {
                var entries = fault.getDetail().getDetailEntries();
                while (entries.hasNext()) {
                    var entry = entries.next();
                    if (entry.getElementQName().equals(new QName(namespace, "NotAuthorisedException"))) {
                        // CARLOS exposes the login failure in faultstring only.
                        entry.removeContents();
                    }
                }
            }
            return true;
        } catch (SOAPException failure) {
            throw new ProtocolException(failure);
        }
    }

    @Override public void close(MessageContext context) { }
}
