/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBElement;
import org.apache.cxf.wsdl11.WSDLManagerImpl;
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
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap.SOAPBody;
import javax.wsdl.extensions.soap.SOAPFault;
import javax.wsdl.extensions.soap.SOAPOperation;
import javax.wsdl.factory.WSDLFactory;
import javax.xml.namespace.QName;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static javax.xml.XMLConstants.W3C_XML_SCHEMA_NS_URI;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;

/**
 * Probe for the closed set of published CARLOS contracts. EasyWSDL reads the document.
 * CXF supplies the mutable Definition factory and extension registry. EasyWSDL writes the DOM.
 * Deliberately uses the existing JSR 110 API without declaring any javax.wsdl types.
 */
final class EasyWsdlManager extends WSDLManagerImpl {
    private final Map<String, String> published = new HashMap<>();
    private final Set<String> loaded = new HashSet<>();
    private final Map<Definition, Document> templates = new IdentityHashMap<>();
    private final Set<QName> written = ConcurrentHashMap.newKeySet();

    // Only the model and registry come from the existing provider. A fallback to its reader
    // or writer would invalidate the experiment.
    @Override
    public WSDLFactory getWSDLFactory() {
        WSDLFactory models = super.getWSDLFactory();
        return new WSDLFactory() {
            @Override public Definition newDefinition() { return models.newDefinition(); }
            @Override public ExtensionRegistry newPopulatedExtensionRegistry() {
                return models.newPopulatedExtensionRegistry();
            }
            @Override public javax.wsdl.xml.WSDLReader newWSDLReader() {
                throw new UnsupportedOperationException("Use the EasyWSDL manager for published contracts");
            }
            @Override public EasyWsdlWriter newWSDLWriter() {
                return new EasyWsdlWriter(templates, written);
            }
        };
    }

    Set<QName> written() {
        return Set.copyOf(written);
    }

    EasyWsdlManager() throws Exception {
        for (var endpoint : PublishedWsdlContractUnitTest.endpoints().toList()) {
            String path = (String) endpoint.get()[2];
            var resource = getClass().getResource("/" + path);
            if (resource == null) throw new IllegalStateException("Missing classpath contract " + path);
            published.put(resource.toExternalForm(), path);
            published.put("classpath:" + path, path);
        }
    }

    Set<String> loaded() {
        return Set.copyOf(loaded);
    }

    @Override
    public Definition getDefinition(Element element) throws WSDLException {
        throw new WSDLException(WSDLException.INVALID_WSDL, "Only classpath contracts are supported");
    }

    @Override
    protected Definition loadDefinition(String location) throws WSDLException {
        String path = published.get(location);
        if (path == null) throw new WSDLException(WSDLException.INVALID_WSDL, "Unrecognised contract " + location);
        var resource = getClass().getResource("/" + path);
        try (var stream = resource.openStream()) {
            var parser = XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            Document document = parser.newDocumentBuilder().parse(stream, resource.toExternalForm());
            Definition result = adapt(document);
            loaded.add(path);
            return result;
        } catch (WSDLException e) {
            throw e;
        } catch (Exception e) {
            throw new WSDLException(WSDLException.PARSER_ERROR, "Reading " + location, e);
        }
    }

    Definition adapt(Document source) throws WSDLException {
        try {
            var reader = org.ow2.easywsdl.wsdl.WSDLFactory.newInstance().newWSDLReader();
            reader.setFeature(WSDLReader.FeatureConstants.IMPORT_DOCUMENTS, false);
            if (source.getElementsByTagNameNS("*", "import").getLength() != 0
                    || source.getElementsByTagNameNS("*", "include").getLength() != 0
                    || source.getElementsByTagNameNS("*", "redefine").getLength() != 0) {
                throw new WSDLException(WSDLException.INVALID_WSDL, "Only self-contained WSDLs are supported");
            }
            var original = (Document) source.cloneNode(true);
            var description = (DescriptionImpl) reader.read(source);
            var definition = getWSDLFactory().newDefinition();
            definition.setExtensionRegistry(getExtensionRegistry());
            definition.setDocumentBaseURI(source.getDocumentURI());
            new Mapping(definition).convert(source, description.getModel());
            // JAXB can ignore unknown content. Fail before CXF sees a partial model.
            PublishedLayout.assertEquivalent(original, EasyWsdlWriter.document(definition));
            templates.put(definition, original);
            return definition;
        } catch (WSDLException e) {
            throw e;
        } catch (Exception e) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Cannot map EasyWSDL contract", e);
        }
    }

    /** Resolve dependencies in passes so that references share the same mutable model object. */
    private record Mapping(Definition target) {
        private QName name(String local) {
            return new QName(target.getTargetNamespace(), local);
        }

        void convert(Document source, TDefinitions model) throws WSDLException {
            target.setTargetNamespace(model.getTargetNamespace());
            target.setQName(name(model.getName()));
            var attributes = source.getDocumentElement().getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                var attribute = attributes.item(i);
                if (XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())) {
                    String prefix = attribute.getPrefix() == null ? "" : attribute.getLocalName();
                    target.addNamespace(prefix, attribute.getNodeValue());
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
            if (source.getAny().size() != 1 || !(source.getAny().getFirst() instanceof JAXBElement<?> element)) {
                throw unsupported(source);
            }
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
                    if (!body.getParts().isEmpty() || body.getNamespace() != null) throw unsupported(body);
                    ((SOAPBody) extension).setUse(body.getUse().value());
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
