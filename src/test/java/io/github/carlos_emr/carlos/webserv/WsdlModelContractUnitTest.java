/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.hcv.HCValidation;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.jaxws.support.JaxWsServiceFactoryBean;
import org.apache.cxf.wsdl.WSDLManager;
import org.apache.cxf.wsdl11.ServiceWSDLBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.wsdl.Binding;
import javax.wsdl.BindingOperation;
import javax.wsdl.Definition;
import javax.wsdl.Message;
import javax.wsdl.Operation;
import javax.wsdl.OperationType;
import javax.wsdl.Part;
import javax.wsdl.Port;
import javax.wsdl.PortType;
import javax.wsdl.Service;
import javax.wsdl.extensions.ElementExtensible;
import javax.wsdl.extensions.ExtensibilityElement;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap.SOAPBody;
import javax.wsdl.extensions.soap.SOAPFault;
import javax.wsdl.extensions.soap.SOAPHeader;
import javax.wsdl.extensions.soap.SOAPOperation;
import javax.wsdl.WSDLException;
import javax.xml.namespace.QName;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

import static java.nio.charset.StandardCharsets.UTF_8;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;
import static org.assertj.core.api.Assertions.assertThat;

/** Freeze the model CXF actually sees and the ordered writer output separately. */
@Tag("unit")
class WsdlModelContractUnitTest {
    private static final Set<String> QNAMES = Set.of("type", "element", "binding", "message",
            "base", "ref", "itemType", "substitutionGroup");
    @FunctionalInterface
    interface Writer {
        Document write(Definition model) throws WSDLException;
    }

    private final Map<String, String> results = new TreeMap<>();

    @Test
    void shouldMatchFrozenModelAndWriter_whenLoadingAndGeneratingContracts() throws Exception {
        var bus = new ExtensionManagerBus();
        try {
            WSDLManager manager = bus.getExtension(WSDLManager.class);
            compare(bus, manager, manager.getWSDLFactory().newWSDLWriter()::getDocument);
        } finally {
            bus.shutdown(true);
        }
    }

    void compare(ExtensionManagerBus bus, WSDLManager manager, Writer writer) throws Exception {
        for (var endpoint : PublishedWsdlContractUnitTest.endpoints().toList()) {
            var args = endpoint.get();
            check(writer, "published." + args[0], manager.getDefinition("classpath:" + args[2]));
            generated(bus, writer, (Class<?>) args[1]);
        }
        generated(bus, writer, EDTDelegate.class);
        generated(bus, writer, HCValidation.class);
        for (String snapshot : new String[]{"edt/EDTService", "hcv/HCValidationService"}) {
            Path file = Path.of("archive/config/MCEDT-WSDL-SNAPSHOT/" + snapshot + "_2021-11-05.wsdl");
            check(writer, "ministry." + snapshot, manager.getDefinition(file.toUri().toString()));
        }
        assertThat(results).hasSize(60);
        var expected = new Properties();
        try (var stream = getClass().getResourceAsStream("/wsdl/models.properties")) {
            expected.load(stream);
        }
        assertThat(results.keySet()).containsExactlyInAnyOrderElementsOf(expected.stringPropertyNames());
        results.forEach((name, digest) -> assertThat(digest).as(name).isEqualTo(expected.getProperty(name)));
    }

    private void generated(ExtensionManagerBus bus, Writer writer, Class<?> service) throws Exception {
        var factory = new JaxWsServiceFactoryBean();
        factory.setBus(bus);
        factory.setServiceClass(service);
        var info = factory.create().getServiceInfos().getFirst();
        check(writer, "generated." + service.getSimpleName(), new ServiceWSDLBuilder(bus, info).build());
    }

    private void check(Writer writer, String name, Definition definition) throws Exception {
        var model = new StringBuilder();
        record(model, definition.getQName(), definition.getTargetNamespace());
        extensions(model, definition);
        extensions(model, definition.getTypes());
        for (Object entry : definition.getMessages().values()) {
            Message message = (Message) entry;
            record(model, "message", message.getQName(), message.isUndefined());
            for (Object value : message.getOrderedParts(null)) {
                Part part = (Part) value;
                record(model, part.getName(), part.getTypeName(), part.getElementName());
            }
        }
        for (Object entry : definition.getPortTypes().values()) {
            PortType portType = (PortType) entry;
            record(model, "portType", portType.getQName(), portType.isUndefined());
            for (Object value : portType.getOperations()) {
                Operation op = (Operation) value;
                if (name.startsWith("generated.")) {
                    assertThat(op.getStyle()).isNull();
                } else {
                    assertThat(op.getStyle()).isSameAs(OperationType.REQUEST_RESPONSE);
                }
                record(model, op.getName(), op.getInput().getName(), op.getInput().getMessage().getQName(),
                        op.getOutput().getName(), op.getOutput().getMessage().getQName(), op.isUndefined());
                for (Object fault : op.getFaults().keySet()) {
                    record(model, "fault", fault, op.getFault((String) fault).getMessage().getQName());
                }
            }
        }
        for (Object entry : definition.getBindings().values()) {
            Binding binding = (Binding) entry;
            record(model, "binding", binding.getQName(), binding.getPortType().getQName(), binding.isUndefined());
            extensions(model, binding);
            for (Object value : binding.getBindingOperations()) {
                BindingOperation op = (BindingOperation) value;
                record(model, op.getName(), op.getOperation().getName(),
                        op.getBindingInput().getName(), op.getBindingOutput().getName());
                extensions(model, op);
                extensions(model, op.getBindingInput());
                extensions(model, op.getBindingOutput());
                for (Object fault : op.getBindingFaults().values()) extensions(model, (ElementExtensible) fault);
            }
        }
        for (Object entry : definition.getServices().values()) {
            Service service = (Service) entry;
            record(model, "service", service.getQName());
            for (Object value : service.getPorts().values()) {
                Port port = (Port) value;
                record(model, port.getName(), port.getBinding().getQName());
                extensions(model, port);
            }
        }
        results.put(name + ".model", hash(model));
        Document document = writer.write(definition);
        var xml = new StringBuilder();
        append(xml, document.getDocumentElement());
        results.put(name + ".xml", hash(xml));
    }

    private static void extensions(StringBuilder model, ElementExtensible parent) {
        for (Object extension : parent.getExtensibilityElements()) {
            var ext = (ExtensibilityElement) extension;
            record(model, ext.getElementType(), ext.getRequired());
            switch (extension) {
                case SOAPAddress address -> record(model, address.getLocationURI());
                case SOAPBinding binding -> record(model, binding.getStyle(), binding.getTransportURI());
                case SOAPOperation op -> record(model, op.getStyle(), op.getSoapActionURI());
                case SOAPBody body -> record(model, body.getUse(), body.getParts(), body.getNamespaceURI());
                case SOAPFault fault -> record(model, fault.getName(), fault.getUse());
                case SOAPHeader header -> record(model, header.getMessage(), header.getPart(), header.getUse());
                default -> { /* The writer comparison covers schema and policy subtrees. */ }
            }
        }
    }

    private static void append(StringBuilder xml, Element element) {
        var attributes = new TreeMap<String, String>();
        for (int i = 0; i < element.getAttributes().getLength(); i++) {
            Node attribute = element.getAttributes().item(i);
            if (XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())) continue;
            String value = attribute.getNodeValue();
            if (QNAMES.contains(attribute.getNodeName())) {
                int index = value.indexOf(':');
                String uri = element.lookupNamespaceURI(index < 0 ? null : value.substring(0, index));
                if (index >= 0) assertThat(uri).as("namespace of %s", value).isNotNull();
                value = new QName(uri, value.substring(index + 1)).toString();
            }
            attributes.put(new QName(attribute.getNamespaceURI(), attribute.getLocalName()).toString(), value);
        }
        record(xml, "start", element.getNamespaceURI(), element.getLocalName(), attributes);
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element nested) append(xml, nested);
            else if (child.getNodeType() == Node.TEXT_NODE && !child.getNodeValue().isBlank()) record(xml, child.getNodeValue());
        }
        record(xml, "end");
    }

    private static void record(StringBuilder buffer, Object... fields) {
        for (Object field : fields) {
            String value = String.valueOf(field);
            buffer.append(value.length()).append(':').append(value);
        }
        buffer.append('\n');
    }

    private static String hash(StringBuilder text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(UTF_8)));
    }
}
