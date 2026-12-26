/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBElement;
import org.xml.sax.InputSource;
import org.ow2.easywsdl.wsdl.api.WSDLReader;
import org.ow2.easywsdl.wsdl.impl.wsdl11.DescriptionImpl;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TBinding;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TDefinitions;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TExtensibleDocumented;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TFault;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TMessage;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TParam;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TPortType;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TService;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TTypes;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.wsdl.Binding;
import javax.wsdl.BindingFault;
import javax.wsdl.BindingInput;
import javax.wsdl.BindingOperation;
import javax.wsdl.BindingOutput;
import javax.wsdl.Definition;
import javax.wsdl.OperationType;
import javax.wsdl.Port;
import javax.wsdl.Types;
import javax.wsdl.WSDLException;
import javax.wsdl.extensions.ElementExtensible;
import javax.wsdl.extensions.ExtensionRegistry;
import javax.wsdl.extensions.UnknownExtensibilityElement;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap.SOAPBody;
import javax.wsdl.extensions.soap.SOAPFault;
import javax.wsdl.extensions.soap.SOAPHeader;
import javax.wsdl.extensions.soap.SOAPOperation;
import javax.wsdl.xml.WSDLLocator;
import javax.xml.namespace.QName;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;

import static javax.xml.XMLConstants.W3C_XML_SCHEMA_NS_URI;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;

/** Read CARLOS WSDL 1.1 contracts through CXF's locator, stream, or DOM entry points. */
final class EasyWsdlReader implements javax.wsdl.xml.WSDLReader {
    private static final String POLICY = "http://schemas.xmlsoap.org/ws/2004/09/policy";
    private static final String WSDL = "http://schemas.xmlsoap.org/wsdl/";
    private final Map<String, Boolean> features = new HashMap<>(Map.of(
            "javax.wsdl.verbose", false, "javax.wsdl.importDocuments", false));
    private ExtensionRegistry registry = SoapExtensions.registry();

    @Override public ExtensionRegistry getExtensionRegistry() { return registry; }
    @Override public void setExtensionRegistry(ExtensionRegistry value) { registry = value; }
    @Override public String getFactoryImplName() { return EasyWsdlFactory.class.getName(); }
    @Override public void setFactoryImplName(String value) {
        if (!getFactoryImplName().equals(value)) throw new UnsupportedOperationException(value);
    }

    @Override public boolean getFeature(String name) {
        if (!features.containsKey(name)) throw new IllegalArgumentException(name);
        return features.get(name);
    }
    @Override public void setFeature(String name, boolean enabled) {
        if (!features.containsKey(name)) throw new IllegalArgumentException(name);
        features.put(name, enabled);
    }

    @Override public Definition readWSDL(String location) throws WSDLException {
        return readWSDL(null, location);
    }

    @Override public Definition readWSDL(String base, String location) throws WSDLException {
        try {
            String path = base == null ? location : URI.create(base).resolve(location).toString();
            if (path.startsWith("classpath:wsdl/published/") && path.matches("classpath:wsdl/published/[A-Za-z]+[.]wsdl")) {
                var resource = getClass().getResource("/" + path.substring("classpath:".length()));
                if (resource == null) throw new WSDLException(WSDLException.INVALID_WSDL, "Missing " + path);
                try (var stream = resource.openStream()) {
                    return readWSDL(resource.toExternalForm(), new InputSource(stream));
                }
            }
            var snapshot = snapshot(path);
            if (snapshot == null) throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported WSDL location");
            try (var stream = Files.newInputStream(snapshot)) {
                return readWSDL(path, new InputSource(stream));
            }
        } catch (WSDLException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new WSDLException(WSDLException.PARSER_ERROR, "Reading local WSDL", failure);
        }
    }

    private static Path snapshot(String location) {
        if (location != null && location.startsWith("file:")) {
            for (String name : List.of("edt/EDTService", "hcv/HCValidationService")) {
                Path file = Path.of("archive/config/MCEDT-WSDL-SNAPSHOT/" + name + "_2021-11-05.wsdl");
                if (file.toUri().equals(URI.create(location))) return file;
            }
        }
        return null;
    }

    @Override public Definition readWSDL(String base, InputSource input) throws WSDLException {
        if (input == null || input.getByteStream() == null && input.getCharacterStream() == null) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "A resolved stream is required");
        }
        try {
            var parser = XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            return readWSDL(base, parser.newDocumentBuilder().parse(input));
        } catch (WSDLException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new WSDLException(WSDLException.PARSER_ERROR, "Reading WSDL stream", failure);
        }
    }

    @Override public Definition readWSDL(WSDLLocator locator) throws WSDLException {
        try {
            var input = locator.getBaseInputSource();
            return readWSDL(locator.getBaseURI(), input);
        } finally {
            locator.close();
        }
    }

    @Override public Definition readWSDL(WSDLLocator locator, Element element) throws WSDLException {
        try {
            return readWSDL(locator.getBaseURI(), element);
        } finally {
            locator.close();
        }
    }

    @Override public Definition readWSDL(String base, Element root) throws WSDLException {
        if (root.getOwnerDocument().getDocumentElement() != root) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Expected the WSDL document root");
        }
        return readWSDL(base, root.getOwnerDocument());
    }

    @Override public Definition readWSDL(String base, Document document) throws WSDLException {
        if (document.getDoctype() != null || document.getDocumentElement() == null
                || !"definitions".equals(document.getDocumentElement().getLocalName())
                || !WSDL.equals(document.getDocumentElement().getNamespaceURI())) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Expected a WSDL 1.1 document");
        }
        if (base != null) document.setDocumentURI(base);
        return adapt(document, snapshot(base));
    }

    private Definition adapt(Document source, Path snapshot) throws WSDLException {
        try {
            var reader = org.ow2.easywsdl.wsdl.WSDLFactory.newInstance().newWSDLReader();
            reader.setFeature(WSDLReader.FeatureConstants.IMPORT_DOCUMENTS, false);
            checkImports(source, snapshot);
            var original = (Document) source.cloneNode(true);
            var description = (DescriptionImpl) reader.read(source);
            var definition = new ContractModel.Contract(registry);
            definition.setDocumentBaseURI(source.getDocumentURI());
            new Mapping(definition).convert(source, description.getModel());
            // JAXB can ignore unknown content. Fail before CXF sees a partial model.
            var written = EasyWsdlWriter.document(definition);
            if (snapshot == null) {
                PublishedLayout.assertEquivalent(original, written);
                definition.template = original;
                if (definition.getQName() != null) EasyWsdlFactory.loaded.add(definition.getQName());
            } else {
                PublishedLayout.assertSnapshot(original, written);
            }
            return definition;
        } catch (WSDLException e) {
            throw e;
        } catch (Exception e) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Cannot map EasyWSDL contract", e);
        }
    }

    // EasyWSDL never fetches imports. Only the two archived contracts may refer to
    // sibling schemas, which the CXF schema extension can resolve against the base URI.
    private static void checkImports(Document source, Path snapshot) throws WSDLException {
        if (source.getElementsByTagNameNS("*", "include").getLength() != 0
                || source.getElementsByTagNameNS("*", "redefine").getLength() != 0) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported schema composition");
        }
        var imports = source.getElementsByTagNameNS("*", "import");
        for (int i = 0; i < imports.getLength(); i++) {
            var node = (Element) imports.item(i);
            String file = node.getAttribute("schemaLocation");
            if (snapshot == null || !W3C_XML_SCHEMA_NS_URI.equals(node.getNamespaceURI())
                    || !file.matches("[A-Za-z0-9_-]+[.]xsd[0-9]+[.]xsd")
                    || !Files.isRegularFile(snapshot.resolveSibling(file), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported import");
            }
        }
    }

    /** Resolve dependencies in passes so that references share the same mutable model object. */
    private record Mapping(Definition target) {
        private QName name(String local) {
            return new QName(target.getTargetNamespace(), local);
        }

        void convert(Document source, TDefinitions model) throws WSDLException {
            target.setTargetNamespace(model.getTargetNamespace());
            if (model.getName() != null) target.setQName(name(model.getName()));
            for (Object extension : model.getAny()) policy(target, extension, "Policy");
            var attributes = source.getDocumentElement().getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                var attribute = attributes.item(i);
                if (XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())) {
                    String prefix = attribute.getPrefix() == null ? "" : attribute.getLocalName();
                    target.addNamespace(prefix, attribute.getNodeValue());
                }
            }

            // The Ministry snapshots bind the same prefix locally to several message
            // namespaces. Register distinct aliases so a JSR 110 writer can resolve each QName.
            var parts = source.getElementsByTagNameNS(WSDL, "part");
            for (int i = 0; i < parts.getLength(); i++) {
                var part = (Element) parts.item(i);
                var attrs = part.getAttributes();
                for (int n = 0; n < attrs.getLength(); n++) {
                    var attr = attrs.item(n);
                    if (!XMLNS_ATTRIBUTE_NS_URI.equals(attr.getNamespaceURI())) continue;
                    var uri = attr.getNodeValue();
                    if (target.getPrefix(uri) != null) continue;
                    String prefix = attr.getLocalName();
                    while (target.getNamespace(prefix) != null) prefix += "_";
                    target.addNamespace(prefix, uri);
                }
            }

            var entries = model.getAnyTopLevelOptionalElement();
            for (var entry : entries) {
                switch (entry) {
                    case TTypes types -> schema(source, types);
                    case TMessage message -> message(message);
                    case TPortType ignored -> { }
                    case TBinding ignored -> { }
                    case TService ignored -> { }
                    default -> throw unsupported(entry);
                }
            }
            for (var entry : entries) if (entry instanceof TPortType type) portType(type);
            for (var entry : entries) if (entry instanceof TBinding binding) binding(binding);
            for (var entry : entries) if (entry instanceof TService service) service(service);
        }

        private void schema(Document source, TTypes types) throws WSDLException {
            // Use the schema deserializer in the CXF registry. Keep the original schema subtree and its in-scope prefixes.
            var schemas = source.getElementsByTagNameNS(W3C_XML_SCHEMA_NS_URI, "schema");
            if (types.getAny().size() != 1 || schemas.getLength() != 1) throw unsupported(types);
            var element = (Element) schemas.item(0);
            var registry = target.getExtensionRegistry();
            var tag = new QName(W3C_XML_SCHEMA_NS_URI, "schema");
            var ext = registry.queryDeserializer(Types.class, tag).unmarshall(Types.class, tag, element, target, registry);
            var result = target.createTypes();
            result.addExtensibilityElement(ext);
            target.setTypes(result);
        }

        private void message(TMessage source) {
            var message = target.createMessage();
            message.setQName(name(source.getName()));
            message.setUndefined(false);
            for (var part : source.getPart()) {
                var result = target.createPart();
                result.setName(part.getName());
                result.setElementName(part.getElement());
                result.setTypeName(part.getType());
                message.addPart(result);
            }
            target.addMessage(message);
        }

        private void portType(TPortType source) throws WSDLException {
            var type = target.createPortType();
            type.setQName(name(source.getName()));
            type.setUndefined(false);
            for (var operation : source.getOperation()) {
                var result = target.createOperation();
                result.setName(operation.getName());
                result.setUndefined(false);
                result.setStyle(OperationType.REQUEST_RESPONSE);
                for (var child : operation.getRest()) {
                    switch (child.getName().getLocalPart()) {
                        case "input" -> {
                            var parameter = (TParam) child.getValue();
                            var input = target.createInput();
                            input.setName(parameter.getName());
                            input.setMessage(resolve(target.getMessage(parameter.getMessage()), parameter.getMessage()));
                            result.setInput(input);
                        }
                        case "output" -> {
                            var parameter = (TParam) child.getValue();
                            var output = target.createOutput();
                            output.setName(parameter.getName());
                            output.setMessage(resolve(target.getMessage(parameter.getMessage()), parameter.getMessage()));
                            result.setOutput(output);
                        }
                        case "fault" -> {
                            var parameter = (TFault) child.getValue();
                            var fault = target.createFault();
                            fault.setName(parameter.getName());
                            fault.setMessage(resolve(target.getMessage(parameter.getMessage()), parameter.getMessage()));
                            result.addFault(fault);
                        }
                        default -> throw unsupported(child);
                    }
                }
                if (result.getInput() == null || result.getOutput() == null) throw unsupported(operation);
                type.addOperation(result);
            }
            target.addPortType(type);
        }

        private void binding(TBinding source) throws WSDLException {
            var result = target.createBinding();
            result.setQName(name(source.getName()));
            result.setUndefined(false);
            var portType = resolve(target.getPortType(source.getType()), source.getType());
            result.setPortType(portType);
            soap(Binding.class, result, source);
            for (var operation : source.getOperation()) {
                var op = target.createBindingOperation();
                op.setName(operation.getName());
                if (operation.getInput() == null || operation.getOutput() == null) throw unsupported(operation);
                var input = target.createBindingInput();
                input.setName(operation.getInput().getName());
                soap(BindingInput.class, input, operation.getInput());
                op.setBindingInput(input);
                var output = target.createBindingOutput();
                output.setName(operation.getOutput().getName());
                soap(BindingOutput.class, output, operation.getOutput());
                op.setBindingOutput(output);
                op.setOperation(resolve(portType.getOperation(op.getName(), input.getName(), output.getName()), op.getName()));
                soap(BindingOperation.class, op, operation);
                for (var fault : operation.getFault()) {
                    var mapped = target.createBindingFault();
                    mapped.setName(fault.getName());
                    soap(BindingFault.class, mapped, fault);
                    op.addBindingFault(mapped);
                }
                result.addBindingOperation(op);
            }
            target.addBinding(result);
        }

        private void service(TService source) throws WSDLException {
            var result = target.createService();
            result.setQName(name(source.getName()));
            for (var port : source.getPort()) {
                var mapped = target.createPort();
                mapped.setName(port.getName());
                mapped.setBinding(resolve(target.getBinding(port.getBinding()), port.getBinding()));
                soap(Port.class, mapped, port);
                result.addPort(mapped);
            }
            target.addService(result);
        }

        private void soap(Class<?> parent, ElementExtensible destination, TExtensibleDocumented source) throws WSDLException {
            if (source.getAny().isEmpty()) throw unsupported(source);
            for (Object child : source.getAny()) {
                if (child instanceof JAXBElement<?> element) {
                    soapElement(parent, destination, element);
                } else if (parent == BindingInput.class) {
                    policy(destination, child, "PolicyReference");
                } else {
                    throw unsupported(child);
                }
            }
        }

        private static void policy(ElementExtensible destination, Object extension, String local) throws WSDLException {
            if (!(extension instanceof Element xml) || !POLICY.equals(xml.getNamespaceURI())
                    || !local.equals(xml.getLocalName())) throw unsupported(extension);
            var result = new UnknownExtensibilityElement();
            result.setElementType(new QName(POLICY, local));
            result.setElement(xml);
            destination.addExtensibilityElement(result);
        }

        private void soapElement(Class<?> parent, ElementExtensible destination, JAXBElement<?> element) throws WSDLException {
            if (!(WSDL + "soap/").equals(element.getName().getNamespaceURI())) throw unsupported(element);
            var extension = target.getExtensionRegistry().createExtension(parent, element.getName());
            switch (element.getValue()) {
                case org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.TBinding binding -> {
                    var result = (SOAPBinding) extension;
                    result.setTransportURI(binding.getTransport());
                    result.setStyle(binding.getStyle().value());
                }
                case org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.TOperation operation -> {
                    var result = (SOAPOperation) extension;
                    result.setSoapActionURI(operation.getSoapAction());
                    result.setStyle(operation.getStyle().value());
                }
                case org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.TFault fault -> {
                    var result = (SOAPFault) extension;
                    result.setName(fault.getName());
                    result.setUse(fault.getUse().value());
                }
                case org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.TBody body -> {
                    if (!body.getEncodingStyle().isEmpty() || body.getNamespace() != null) throw unsupported(body);
                    var result = (SOAPBody) extension;
                    result.setUse(body.getUse().value());
                    if (!body.getParts().isEmpty()) result.setParts(List.copyOf(body.getParts()));
                }
                case org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.THeader header -> {
                    if (!header.getHeaderfault().isEmpty() || !header.getEncodingStyle().isEmpty()
                            || header.getNamespace() != null) throw unsupported(header);
                    var message = resolve(target.getMessage(header.getMessage()), header.getMessage());
                    resolve(message.getPart(header.getPart()), header.getPart());
                    var result = (SOAPHeader) extension;
                    result.setMessage(header.getMessage());
                    result.setPart(header.getPart());
                    result.setUse(header.getUse().value());
                }
                case org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.TAddress address ->
                        ((SOAPAddress) extension).setLocationURI(address.getLocation());
                default -> throw unsupported(element);
            }
            destination.addExtensibilityElement(extension);
        }

        private static <T> T resolve(T value, Object name) throws WSDLException {
            if (value == null) throw new WSDLException(WSDLException.INVALID_WSDL, "Unresolved " + name);
            return value;
        }

        private static WSDLException unsupported(Object element) {
            return new WSDLException(WSDLException.INVALID_WSDL, "Outside published profile: " + element.getClass().getName());
        }
    }
}
