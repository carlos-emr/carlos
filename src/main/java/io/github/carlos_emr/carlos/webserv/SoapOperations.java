/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.managers.AppointmentUpdatePages;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.utility.xml.CharacterXmlAdapter;
import io.github.carlos_emr.carlos.utility.xml.LegacyDrugOrderWriter;
import io.github.carlos_emr.carlos.utility.xml.MoxyAppointmentOrderWriter;
import io.github.carlos_emr.carlos.utility.xml.StrictXmlValidationHandler;
import io.github.carlos_emr.carlos.utility.xml.XmlCompatibilityValueException;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DayWorkScheduleTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.jws.WebParam;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.soap.SOAPConstants;
import org.glassfish.jaxb.runtime.api.JAXBRIContext;
import org.glassfish.jaxb.runtime.v2.runtime.MarshallerImpl;
import org.springframework.util.ClassUtils;
import org.w3c.dom.Element;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Binds the published document/literal SOAP wrappers to a Spring service, including its advice. */
final class SoapOperations {
    private static final QName RETURN = new QName("return");
    private final String namespace;
    private final Object bean;
    private final Map<String, Operation> bindings;
    private final JAXBContext context;

    private record Operation(Method method, List<Argument> arguments) { }

    // WSDL fields are unqualified. A repeated argument is an array, except that byte[]
    // is a single xsd:base64Binary value on both lab upload operations.
    private record Argument(String name, Class<?> type) {
        Object read(Unmarshaller reader, List<Element> fields) throws JAXBException {
            if (fields.isEmpty()) return type == boolean.class ? false : null;
            if (type == Integer[].class) {
                var ids = new Integer[fields.size()];
                for (int i = 0; i < ids.length; i++) ids[i] = readInteger(reader, fields.get(i));
                return ids;
            }
            var field = fields.getFirst();
            // Legacy login accepts a nil-marked empty string as "". Missing strings stay null.
            if (type == String.class) return field.getTextContent();
            if (type == Integer.class || type == int.class) return readInteger(reader, field);
            Object value = reader.unmarshal(field, elementType(type)).getValue();
            // Blank and capitalized primitive flags retain the legacy default.
            return type == boolean.class ? Boolean.TRUE.equals(value) : value;
        }

        private static Integer readInteger(Unmarshaller reader, Element field) throws JAXBException {
            // After schema validation an xsd:int can still carry xsi:type="xs:short" or
            // "xs:byte". JAXB honors that narrower type, but the service takes an Integer.
            Number value = reader.unmarshal(field, Integer.class).getValue();
            return value == null ? null : value.intValue();
        }
    }

    SoapOperations(Class<?> type, Object bean, String namespace, Set<String> published) throws JAXBException {
        this.bean = type.cast(Objects.requireNonNull(bean));
        this.namespace = Objects.requireNonNull(namespace);
        // Resolve only published operations at startup. Public setters and inherited
        // helpers must never be callable through a client-supplied element name.
        var methods = new HashMap<String, Operation>();
        var types = new HashSet<Class<?>>();
        for (var method : type.getDeclaredMethods()) {
            if (!published.contains(method.getName()) || !Modifier.isPublic(method.getModifiers())
                    || Modifier.isStatic(method.getModifiers()) || method.isSynthetic()) continue;
            var arguments = new ArrayList<Argument>();
            for (var parameter : method.getParameters()) {
                var param = parameter.getAnnotation(WebParam.class);
                String name = param == null || param.name().isEmpty() ? "arg" + arguments.size() : param.name();
                arguments.add(new Argument(name, parameter.getType()));
                types.add(elementType(parameter.getType()));
            }
            if (method.getReturnType() != void.class) types.add(elementType(method.getReturnType()));
            if (methods.put(method.getName(), new Operation(method, List.copyOf(arguments))) != null) {
                throw new IllegalArgumentException("Ambiguous SOAP operation " + method);
            }
        }
        if (published.isEmpty() || !published.equals(methods.keySet())) {
            throw new IllegalArgumentException("Missing SOAP implementation on " + type.getName());
        }
        bindings = Map.copyOf(methods);
        context = JAXBContext.newInstance(types.toArray(Class<?>[]::new),
                Map.of(JAXBRIContext.DEFAULT_NAMESPACE_REMAP, namespace));
    }

    private static Class<?> elementType(Class<?> type) {
        if (type.isArray() && type != byte[].class) return type.componentType();
        return ClassUtils.resolvePrimitiveIfNecessary(type);
    }

    Set<String> operations() { return bindings.keySet(); }

    /** The caller authenticates and validates the wrapper against the published schema first. */
    void invoke(Element payload, HttpServletResponse response) throws Exception {
        var operation = bindings.get(payload.getLocalName());
        if (operation == null || !namespace.equals(payload.getNamespaceURI())) {
            throw SoapServiceFaults.client("Invalid SOAP operation");
        }
        // Woodstox accepts some aliases that the JDK cannot write. Resolve the reply
        // encoding before a service can commit a change that the caller might retry.
        String requested = SoapRequestContext.current().request().getCharacterEncoding();
        Charset charset = requested == null ? StandardCharsets.UTF_8 : Charset.forName(requested, null);
        if (charset == null || !charset.canEncode()) {
            response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            return;
        }
        var arguments = readArguments(payload, operation.arguments());
        Object result;
        try {
            result = operation.method().invoke(bean, arguments);
            checkResponseCharacters(result);
        } catch (InvocationTargetException failure) {
            // Precision can be refused during date lookup or conversion of a single row.
            if (failure.getCause() instanceof PreventionDatePrecisionException invalid) {
                String reason = invalid.getMessage();
                if ("Unsupported prevention partial-date format requires review".equals(reason)
                        || "Prevention history contains a partial or unknown date; use a precision-aware representation".equals(reason)) {
                    throw SoapServiceFaults.server(reason);
                }
            }
            // Only these feed refusals have fixed, caller-visible messages.
            if (failure.getCause() instanceof AppointmentUpdatePages.InvalidFeedLimitException
                    || failure.getCause() instanceof AppointmentUpdatePages.FeedTimestampOverflowException) {
                throw SoapServiceFaults.server(failure.getCause().getMessage());
            }
            if (failure.getCause() instanceof Exception cause) throw cause;
            if (failure.getCause() instanceof Error cause) throw cause;
            throw failure;
        } finally {
            SoapServlet.responseHeaders(SoapRequestContext.current());
        }
        try {
            writeResponse(operation.method(), result, response, charset.name());
        } catch (XMLStreamException | JAXBException failure) {
            // The service has run and part of the reply may already be on the wire.
            // Let the servlet handle the failed write without appending a SOAP fault.
            throw new IOException("Unable to write SOAP response", failure);
        }
    }

    // Bind by name, since the accepted login and Gamma Dynacare requests can have reordered fields.
    private Object[] readArguments(Element payload, List<Argument> arguments) throws JAXBException {
        var fields = new HashMap<String, List<Element>>();
        for (var child = payload.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element field) {
                fields.computeIfAbsent(field.getNodeName(), key -> new ArrayList<>()).add(field);
            }
        }
        var reader = context.createUnmarshaller();
        reader.setEventHandler(new StrictXmlValidationHandler());
        Object[] values = new Object[arguments.size()];
        try {
            for (int i = 0; i < arguments.size(); i++) {
                var argument = arguments.get(i);
                values[i] = argument.read(reader, fields.getOrDefault(argument.name(), List.of()));
            }
        } catch (JAXBException invalid) {
            throw SoapServiceFaults.client("Invalid SOAP request");
        }
        return values;
    }

    private void writeResponse(Method method, Object result, HttpServletResponse response, String encoding)
            throws IOException, JAXBException, XMLStreamException {
        response.setContentType("text/xml;charset=" + encoding);
        XMLStreamWriter writer = new SoapTextWriter(response.getOutputStream(), encoding);
        writer = switch (XmlWireProfile.current()) {
            case GLASSFISH_LEGACY -> LegacyDrugOrderWriter.wrap(writer);
            case MOXY_LEGACY -> MoxyAppointmentOrderWriter.wrap(writer);
            default -> writer;
        };
        writer.writeStartDocument(encoding, "1.0");
        writer.writeStartElement("soap", "Envelope", SOAPConstants.URI_NS_SOAP_1_1_ENVELOPE);
        writer.writeNamespace("soap", SOAPConstants.URI_NS_SOAP_1_1_ENVELOPE);
        writer.writeStartElement("soap", "Body", SOAPConstants.URI_NS_SOAP_1_1_ENVELOPE);
        writer.writeStartElement("ws", method.getName() + "Response", namespace);
        writer.writeNamespace("ws", namespace);
        if (result != null) {
            var marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setEventHandler(new StrictXmlValidationHandler());
            var type = elementType(method.getReturnType());
            if (result instanceof Object[] rows) {
                for (Object row : rows) {
                    if (row != null) writeReturn(writer, marshaller, type, row);
                }
            } else {
                writeReturn(writer, marshaller, type, result);
            }
        }
        writer.writeEndElement();
        writer.writeEndElement();
        writer.writeEndElement();
        writer.writeEndDocument();
        writer.flush();
    }

    static <T> void writeReturn(XMLStreamWriter writer, Marshaller marshaller, Class<T> type, Object value)
            throws JAXBException {
        var element = new JAXBElement<>(RETURN, type, type.cast(value));
        if (value instanceof DocumentTransfer && marshaller instanceof MarshallerImpl glassfish) {
            glassfish.marshal(element, new SoapDocumentOutput(writer));
        } else {
            marshaller.marshal(element, writer);
        }
    }

    // Check character fields before committing HTTP 200. Documents and prescription
    // pages can then be streamed directly without materializing an outbound DOM.
    private static void checkResponseCharacters(Object result) {
        if (XmlWireProfile.current().numericCharacters()) return;
        var adapter = new CharacterXmlAdapter();
        try {
            switch (result) {
                case ScheduleTemplateCodeTransfer code -> adapter.marshal(code.getCode());
                case ScheduleTemplateCodeTransfer[] codes -> {
                    for (var code : codes) if (code != null) adapter.marshal(code.getCode());
                }
                case DayWorkScheduleTransfer day when day.getTimeSlots() != null -> {
                    for (var slot : day.getTimeSlots()) if (slot != null) adapter.marshal(slot.getScheduleCode());
                }
                case DocumentTransfer document -> adapter.marshal(document.getStatus());
                case DocumentTransfer[] documents -> {
                    for (var document : documents) if (document != null) adapter.marshal(document.getStatus());
                }
                case null, default -> { }
            }
        } catch (XmlCompatibilityValueException invalid) {
            throw SoapServiceFaults.server(invalid.getMessage());
        }
    }
}
