/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.xml.CalendarDateTimeXmlAdapter;
import io.github.carlos_emr.carlos.utility.xml.OptionalDateXmlAdapter;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Retry WSDL validation for specific legacy CXF inputs. Only a detached copy is adjusted.
 * Metro always binds the original SOAP message, including nulls and date offsets.
 */
final class MetroLegacyInputs {
    private static final Pattern DATE_ONLY = Pattern.compile("(-?[0-9]{4,}-[0-9]{2}-[0-9]{2})(Z|[+-][0-9]{2}:[0-9]{2})?");
    private static final String XSI = XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI;

    private record Argument(String name, boolean date) { }
    private final Map<String, List<Argument>> arguments = new HashMap<>();

    // Read direct arguments once from the published document/literal wrappers. Optional
    // Boolean values must retain null, unlike a missing primitive trailing flag.
    MetroLegacyInputs(Element schema, Set<String> operations) {
        String xsd = XMLConstants.W3C_XML_SCHEMA_NS_URI;
        var wrappers = schema.getElementsByTagNameNS(xsd, "complexType");
        for (int i = 0; i < wrappers.getLength(); i++) {
            var wrapper = (Element) wrappers.item(i);
            String operation = wrapper.getAttribute("name");
            if (!operations.contains(operation)) continue;
            var fields = wrapper.getElementsByTagNameNS(xsd, "element");
            for (int j = 0; j < fields.getLength(); j++) {
                var field = (Element) fields.item(j);
                String type = field.getAttribute("type");
                int colon = type.indexOf(':');
                if (!xsd.equals(field.lookupNamespaceURI(colon < 0 ? null : type.substring(0, colon)))) continue;
                String local = type.substring(colon + 1);
                boolean date = local.equals("dateTime");
                boolean flag = local.equals("boolean") && j == fields.getLength() - 1
                        && !"0".equals(field.getAttribute("minOccurs"));
                if (date || flag) arguments.computeIfAbsent(operation, key -> new ArrayList<>())
                        .add(new Argument(field.getAttribute("name"), date));
            }
        }
    }

    Element forValidation(Element input) {
        String operation = input.getLocalName();
        return switch (operation) {
            case "login", "login2" -> login(validationCopy(input));
            case "uploadGammaDynacare" -> gammaDynacare(input);
            case "getAppointment", "getAppointment2" -> directArguments(appointment(validationCopy(input)));
            case "addMeasurement", "addAppointment", "updateAppointment" -> dates(validationCopy(input));
            default -> arguments.containsKey(operation) ? directArguments(validationCopy(input)) : null;
        };
    }

    // CXF bound date-only Date and Calendar arguments as midnight in the given zone.
    // Unlike optional DTO fields, these arguments reject blank values. The WSDL
    // validator still checks the calendar date, offset and all other arguments.
    private Element directArguments(Element copy) {
        for (var argument : arguments.getOrDefault(copy.getLocalName(), List.of())) {
            if (!argument.date()) {
                primitiveFlag(copy, argument.name());
                continue;
            }
            var field = child(copy, argument.name());
            if (field == null || hasElementChildren(field)) continue;
            var date = DATE_ONLY.matcher(field.getTextContent().trim());
            if (date.matches()) field.setTextContent(date.replaceFirst("$1T00:00:00$2"));
        }
        return copy;
    }

    // QName values such as xsi:type can use prefixes declared on Body or Envelope.
    // Walk outwards so the closest declaration wins, including a default namespace reset.
    private static Element validationCopy(Element input) {
        var copy = (Element) input.cloneNode(true);
        for (var parent = input.getParentNode(); parent instanceof Element; parent = parent.getParentNode()) {
            var attributes = parent.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                var attribute = attributes.item(i);
                if (XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())
                        && !copy.hasAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, attribute.getLocalName())) {
                    copy.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, attribute.getNodeName(), attribute.getNodeValue());
                }
            }
        }
        return copy;
    }

    // Both JAXB readers bind by name and read an empty nil-marked string as "".
    private static Element login(Element copy) {
        var user = child(copy, "arg0");
        var password = child(copy, "arg1");
        if (user != null && password != null) copy.insertBefore(user, password);
        for (var field : new Element[]{user, password}) {
            if (field == null || hasElementChildren(field) || !field.getTextContent().isEmpty()) continue;
            String nil = field.getAttributeNS(XSI, "nil");
            if ("true".equals(nil) || "1".equals(nil)) {
                field.removeAttributeNS(XSI, "nil");
            }
        }
        return copy;
    }

    // The Postman example puts the provider before the contents. Retry only that sequence.
    private static Element gammaDynacare(Element input) {
        var names = new ArrayList<String>(3);
        for (var node = input.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element field) names.add(field.getNodeName());
        }
        if (!names.equals(List.of("file_name", "oscar_provider_no", "contents"))) return null;
        var copy = validationCopy(input);
        copy.insertBefore(child(copy, "contents"), child(copy, "oscar_provider_no"));
        return copy;
    }

    private static Element appointment(Element copy) {
        var id = child(copy, "arg0");
        if (id != null && !hasElementChildren(id) && id.getTextContent().trim().isEmpty()) id.setTextContent("0");
        return copy;
    }

    private static void primitiveFlag(Element copy, String name) {
        var flag = child(copy, name);
        if (flag == null) {
            flag = copy.getOwnerDocument().createElementNS(null, name);
            copy.appendChild(flag);
        }
        // CXF leaves the primitive at its default for blank and capitalized spellings.
        if (!hasElementChildren(flag)
                && Set.of("", "True", "False", "TRUE", "FALSE").contains(flag.getTextContent().trim())) {
            flag.setTextContent("false");
        }
    }

    private static Element child(Element parent, String name) {
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element field && name.equals(field.getNodeName())) return field;
        }
        return null;
    }

    private static boolean hasElementChildren(Element field) {
        return field.getElementsByTagName("*").getLength() != 0;
    }

    /**
     * CARLOS accepts blank optional dates and date-only values on these two DTOs.
     * Let their JAXB adapters validate those values, then check the entire structure
     * against the WSDL on a detached copy. Metro binds the untouched original.
     */
    private static Element dates(Element copy) {
        boolean measurement = "addMeasurement".equals(copy.getLocalName());
        var argument = child(copy, "arg0");
        if (argument == null) return null;
        var fields = measurement ? Set.of("createDate", "dateObserved")
                : Set.of("appointmentEndDateTime", "appointmentStartDateTime", "createDateTime", "updateDateTime");
        boolean changed = false;
        for (var node = argument.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element field) || !fields.contains(field.getNodeName())
                    || hasElementChildren(field)) continue;
            String value = field.getTextContent();
            try {
                if (measurement) new OptionalDateXmlAdapter().unmarshal(value);
                else new CalendarDateTimeXmlAdapter().unmarshal(value);
            } catch (IllegalArgumentException malformed) {
                if (measurement || value.matches("[a-zA-Z0-9+:. -]{1,64}")) {
                    throw SoapServiceFaults.client("Unmarshalling Error: " + malformed + " ");
                }
                throw SoapServiceFaults.client("Invalid SOAP request");
            }
            // Keep optional blank elements visible so order, cardinality and attributes are checked.
            var date = DATE_ONLY.matcher(value.trim());
            if (date.matches()) field.setTextContent(date.replaceFirst("$1T00:00:00$2"));
            else if (value.trim().isEmpty()) field.setTextContent("1970-01-01T00:00:00Z");
            else continue;
            changed = true;
        }
        return changed ? copy : null;
    }
}
