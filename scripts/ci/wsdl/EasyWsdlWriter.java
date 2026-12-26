/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.ow2.easywsdl.wsdl.WSDLFactory;
import org.ow2.easywsdl.wsdl.impl.wsdl11.DescriptionImpl;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.ObjectFactory;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TBinding;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TBindingOperation;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TBindingOperationFault;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TBindingOperationMessage;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TExtensibleDocumented;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TFault;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TMessage;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TOperation;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TParam;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TPart;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TPort;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TPortType;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TService;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.TTypes;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.TStyleChoice;
import org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.UseChoice;
import org.w3c.dom.Document;

import javax.wsdl.Binding;
import javax.wsdl.BindingFault;
import javax.wsdl.BindingOperation;
import javax.wsdl.Definition;
import javax.wsdl.Fault;
import javax.wsdl.Message;
import javax.wsdl.Operation;
import javax.wsdl.Part;
import javax.wsdl.Port;
import javax.wsdl.PortType;
import javax.wsdl.Service;
import javax.wsdl.WSDLException;
import javax.wsdl.extensions.ElementExtensible;
import javax.wsdl.extensions.schema.Schema;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap.SOAPBody;
import javax.wsdl.extensions.soap.SOAPFault;
import javax.wsdl.extensions.soap.SOAPOperation;
import javax.xml.namespace.QName;
import java.io.OutputStream;
import java.io.Writer;
import java.util.Map;
import java.util.Set;

/** Convert a live CXF definition into EasyWSDL's JAXB model. No original XML is required. */
final class EasyWsdlWriter implements javax.wsdl.xml.WSDLWriter {
    private final Map<Definition, Document> templates;
    private final Set<QName> written;

    EasyWsdlWriter(Map<Definition, Document> templates, Set<QName> written) {
        this.templates = templates;
        this.written = written;
    }

    @Override
    public Document getDocument(Definition definition) throws WSDLException {
        Document model = document(definition);
        Document template = templates.get(definition);
        if (template == null) return model;
        Document result = PublishedLayout.render(template, model);
        written.add(definition.getQName());
        return result;
    }

    @Override public void setFeature(String name, boolean enabled) { throw new IllegalArgumentException(name); }
    @Override public boolean getFeature(String name) { throw new IllegalArgumentException(name); }
    @Override public void writeWSDL(Definition d, Writer out) throws WSDLException {
        throw new WSDLException(WSDLException.CONFIGURATION_ERROR, "Only DOM output is supported");
    }
    @Override public void writeWSDL(Definition d, OutputStream out) throws WSDLException {
        throw new WSDLException(WSDLException.CONFIGURATION_ERROR, "Only DOM output is supported");
    }

    private static final ObjectFactory WSDL = new ObjectFactory();
    private static final org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.ObjectFactory SOAP =
            new org.ow2.easywsdl.wsdl.org.xmlsoap.schemas.wsdl.soap.ObjectFactory();

    static Document document(Definition source) throws WSDLException {
        try {
            if (!source.getImports().isEmpty()) {
                throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported WSDL imports");
            }
            var result = new DescriptionImpl();
            result.setTargetNamespace(source.getTargetNamespace());
            result.setQName(source.getQName());
            for (Object prefix : source.getNamespaces().keySet()) {
                result.addNamespace((String) prefix, source.getNamespace((String) prefix));
            }
            var entries = result.getModel().getAnyTopLevelOptionalElement();
            var types = new TTypes();
            for (Object extension : source.getTypes().getExtensibilityElements()) {
                types.getAny().add(((Schema) extension).getElement().cloneNode(true));
            }
            entries.add(types);
            for (Object message : source.getMessages().values()) entries.add(message((Message) message));
            for (Object portType : source.getPortTypes().values()) entries.add(portType((PortType) portType));
            for (Object binding : source.getBindings().values()) entries.add(binding((Binding) binding));
            for (Object service : source.getServices().values()) entries.add(service((Service) service));
            return WSDLFactory.newInstance().newWSDLWriter().getDocument(result);
        } catch (WSDLException e) {
            throw e;
        } catch (Exception e) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Writing " + source.getQName(), e);
        }
    }

    private static TMessage message(Message source) {
        var result = new TMessage();
        result.setName(source.getQName().getLocalPart());
        for (Object value : source.getOrderedParts(null)) {
            var part = (Part) value;
            var mapped = new TPart();
            mapped.setName(part.getName());
            mapped.setElement(part.getElementName());
            mapped.setType(part.getTypeName());
            result.getPart().add(mapped);
        }
        return result;
    }

    private static TPortType portType(PortType source) {
        var result = new TPortType();
        result.setName(source.getQName().getLocalPart());
        for (Object value : source.getOperations()) {
            var operation = (Operation) value;
            var op = new TOperation();
            op.setName(operation.getName());
            var input = new TParam();
            input.setName(operation.getInput().getName());
            input.setMessage(operation.getInput().getMessage().getQName());
            op.getRest().add(WSDL.createTOperationInput(input));
            var output = new TParam();
            output.setName(operation.getOutput().getName());
            output.setMessage(operation.getOutput().getMessage().getQName());
            op.getRest().add(WSDL.createTOperationOutput(output));
            for (Object fault : operation.getFaults().values()) {
                var mapped = new TFault();
                mapped.setName(((Fault) fault).getName());
                mapped.setMessage(((Fault) fault).getMessage().getQName());
                op.getRest().add(WSDL.createTOperationFault(mapped));
            }
            result.getOperation().add(op);
        }
        return result;
    }

    private static TBinding binding(Binding source) throws WSDLException {
        var result = new TBinding();
        result.setName(source.getQName().getLocalPart());
        result.setType(source.getPortType().getQName());
        soap(source, result);
        for (Object value : source.getBindingOperations()) {
            var operation = (BindingOperation) value;
            var op = new TBindingOperation();
            op.setName(operation.getName());
            soap(operation, op);
            var input = new TBindingOperationMessage();
            input.setName(operation.getBindingInput().getName());
            soap(operation.getBindingInput(), input);
            op.setInput(input);
            var output = new TBindingOperationMessage();
            output.setName(operation.getBindingOutput().getName());
            soap(operation.getBindingOutput(), output);
            op.setOutput(output);
            for (Object part : operation.getBindingFaults().values()) {
                var fault = (BindingFault) part;
                var mapped = new TBindingOperationFault();
                mapped.setName(fault.getName());
                soap(fault, mapped);
                op.getFault().add(mapped);
            }
            result.getOperation().add(op);
        }
        return result;
    }

    private static TService service(Service source) throws WSDLException {
        var result = new TService();
        result.setName(source.getQName().getLocalPart());
        for (Object value : source.getPorts().values()) {
            var port = (Port) value;
            var mapped = new TPort();
            mapped.setName(port.getName());
            mapped.setBinding(port.getBinding().getQName());
            soap(port, mapped);
            result.getPort().add(mapped);
        }
        return result;
    }

    private static void soap(ElementExtensible source, TExtensibleDocumented destination) throws WSDLException {
        for (Object element : source.getExtensibilityElements()) {
            destination.getAny().add(switch (element) {
                case SOAPBinding binding -> {
                    var result = SOAP.createTBinding();
                    result.setTransport(binding.getTransportURI());
                    result.setStyle(TStyleChoice.fromValue(binding.getStyle()));
                    yield SOAP.createBinding(result);
                }
                case SOAPOperation operation -> {
                    var result = SOAP.createTOperation();
                    result.setSoapAction(operation.getSoapActionURI());
                    result.setStyle(TStyleChoice.fromValue(operation.getStyle()));
                    yield SOAP.createOperation(result);
                }
                case SOAPFault fault -> {
                    var result = SOAP.createTFault();
                    result.setName(fault.getName());
                    result.setUse(UseChoice.fromValue(fault.getUse()));
                    yield SOAP.createFault(result);
                }
                case SOAPBody body -> {
                    if (body.getNamespaceURI() != null || body.getParts() != null || body.getEncodingStyles() != null) {
                        throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported SOAP body attributes");
                    }
                    var result = SOAP.createTBody();
                    result.setUse(UseChoice.fromValue(body.getUse()));
                    yield SOAP.createBody(result);
                }
                case SOAPAddress address -> {
                    var result = SOAP.createTAddress();
                    result.setLocation(address.getLocationURI());
                    yield SOAP.createAddress(result);
                }
                default -> throw new WSDLException(WSDLException.INVALID_WSDL, "Unknown extension " + element.getClass());
            });
        }
    }
}
