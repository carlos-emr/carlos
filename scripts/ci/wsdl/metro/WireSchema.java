/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Standalone JDK source-file launcher. No CARLOS or provider classes are on this path.

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validate document/literal payloads against the control WSDL, independently of either SOAP engine. */
public final class WireSchema {
    private static final String WSDL = "http://schemas.xmlsoap.org/wsdl/";
    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final Set<String> INVALID = Set.of("badNumber", "wrongNamespace", "unknownOperation", "malformed");
    private final DocumentBuilder parser;
    private final SchemaFactory schemas = SchemaFactory.newDefaultInstance();
    private final Map<String, Operation> operations = new HashMap<>();

    private record Operation(Schema schema, QName input, QName output, QName fault) { }

    private WireSchema() throws Exception {
        var factory = DocumentBuilderFactory.newDefaultNSInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        parser = factory.newDocumentBuilder();
        parser.setErrorHandler(new DefaultHandler());
        schemas.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        schemas.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        schemas.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    }

    private Element read(Path file) throws SAXException, IOException {
        try (var stream = Files.newInputStream(file)) {
            return parser.parse(stream).getDocumentElement();
        }
    }

    private static List<Element> children(Element element) {
        List<Element> elements = new ArrayList<>();
        for (Node item = element.getFirstChild(); item != null; item = item.getNextSibling()) {
            if (item instanceof Element child) elements.add(child);
        }
        return elements;
    }

    private static Element one(Element parent, String namespace, String name) throws SAXException {
        var matches = children(parent).stream().filter(e -> name.equals(e.getLocalName())
                && java.util.Objects.equals(namespace, e.getNamespaceURI())).toList();
        if (matches.size() != 1) throw new SAXException("Expected one " + name);
        return matches.get(0);
    }

    private static QName reference(Element element, String attribute) throws SAXException {
        String value = element.getAttribute(attribute);
        int colon = value.indexOf(':');
        String namespace = element.lookupNamespaceURI(colon < 0 ? null : value.substring(0, colon));
        if (namespace == null || value.isEmpty()) throw new SAXException("Unresolved " + value);
        return new QName(namespace, value.substring(colon + 1));
    }

    // Resolve portType -> message -> part -> global schema element. A payload for another
    // operation on the same service may be valid XSD but must still fail this check.
    private void contract(Path directory, String service) throws IOException, SAXException {
        Element wsdl = read(directory.resolve(service + ".body"));
        Element types = one(wsdl, WSDL, "types");
        var schema = schemas.newSchema(new DOMSource(one(types, XMLConstants.W3C_XML_SCHEMA_NS_URI, "schema")));
        Map<QName, QName> messages = new HashMap<>();
        var definitions = wsdl.getElementsByTagNameNS(WSDL, "message");
        for (int i = 0; i < definitions.getLength(); i++) {
            Element message = (Element) definitions.item(i);
            var name = new QName(wsdl.getAttribute("targetNamespace"), message.getAttribute("name"));
            messages.put(name, reference(one(message, WSDL, "part"), "element"));
        }
        for (Element op : children(one(wsdl, WSDL, "portType"))) {
            var key = service + "." + op.getAttribute("name");
            var input = messages.get(reference(one(op, WSDL, "input"), "message"));
            var output = messages.get(reference(one(op, WSDL, "output"), "message"));
            boolean declared = op.getElementsByTagNameNS(WSDL, "fault").getLength() != 0;
            var fault = declared ? messages.get(reference(one(op, WSDL, "fault"), "message")) : null;
            if (input == null || output == null || (declared && fault == null)
                    || operations.put(key, new Operation(schema, input, output, fault)) != null) {
                throw new SAXException("Invalid operation " + key);
            }
        }
    }

    private static Element payload(Element envelope) throws SAXException {
        checkName(envelope, new QName(SOAP, "Envelope"));
        var body = children(one(envelope, SOAP, "Body"));
        if (body.size() != 1) throw new SAXException("Expected one SOAP payload");
        return body.get(0);
    }

    private static void checkName(Element part, QName expected) throws SAXException {
        QName actual = new QName(part.getNamespaceURI(), part.getLocalName());
        if (!actual.equals(expected)) throw new SAXException("Expected " + expected + ", received " + actual);
    }

    private void validate(Path directory, String key, String group) throws IOException, SAXException {
        String operation = switch (group) {
            case "call" -> key;
            case "profile" -> "SystemInfoService.isAlive";
            case "fault" -> key.endsWith(".fault") ? "LoginService." + key.substring(0, key.indexOf('.'))
                    : "ScheduleService.getAppointment";
            default -> throw new IllegalArgumentException(group);
        };
        Operation op = operations.get(operation);
        if (op == null) throw new SAXException("Operation missing from WSDL " + operation);
        try {
            Element request = payload(read(directory.resolve(key + ".request")));
            checkName(request, op.input());
            op.schema().newValidator().validate(new DOMSource(request));
            if (INVALID.contains(key)) throw new IllegalStateException("Accepted negative fixture " + key);
        } catch (SAXException exception) {
            if (!INVALID.contains(key)) throw exception;
        }
        Element response = payload(read(directory.resolve(key + ".body")));
        if (group.equals("fault") || key.equals("unknown")) {
            checkName(response, new QName(SOAP, "Fault"));
            // Fault codes and text are compared separately, including the namespace of faultcode.
            if (op.fault() == null) return;
            var details = children(one(response, null, "detail"));
            if (details.size() != 1) throw new SAXException("Expected one declared fault detail");
            response = details.get(0);
            checkName(response, op.fault());
        } else {
            checkName(response, op.output());
        }
        op.schema().newValidator().validate(new DOMSource(response));
    }

    /** @param args comparison directory produced by the HTTP replay */
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var oracle = new WireSchema();
        var rows = Files.readAllLines(root.resolve("control/cases.tsv")).stream().skip(1)
                .map(line -> line.split("\t", 3)).toList();
        for (String[] row : rows) {
            if (row[1].equals("wsdl")) oracle.contract(root.resolve("control"), row[0]);
        }
        for (String[] row : rows) {
            String key = row[0], group = row[1];
            if (group.equals("rest") || group.equals("wsdl")) continue;
            for (String provider : List.of("control", "easy", "trial")) {
                boolean valid = true;
                try {
                    oracle.validate(root.resolve(provider), key, group);
                } catch (SAXException mismatch) {
                    valid = false;
                    System.err.println(provider + " " + key + ": " + mismatch.getMessage());
                }
                System.out.println(provider + "\t" + key + "\t" + valid);
            }
        }
    }
}
