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
import javax.wsdl.extensions.ExtensibilityElement;
import javax.wsdl.extensions.UnknownExtensibilityElement;
import javax.wsdl.extensions.schema.Schema;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap.SOAPBody;
import javax.wsdl.extensions.soap.SOAPFault;
import javax.wsdl.extensions.soap.SOAPHeader;
import javax.wsdl.extensions.soap.SOAPOperation;
import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.OutputStream;
import java.io.Writer;

/** Convert a live CXF definition into EasyWSDL's JAXB model. No original XML is required. */
final class EasyWsdlWriter implements javax.wsdl.xml.WSDLWriter {
    @Override
    public Document getDocument(Definition definition) throws WSDLException {
        Document model = document(definition);
        if (!(definition instanceof ContractModel.Contract contract) || contract.template == null) return model;
        Document result = PublishedLayout.render(contract.template, model);
        if (definition.getQName() != null) EasyWsdlFactory.written.add(definition.getQName());
        return result;
    }

    @Override public void setFeature(String name, boolean enabled) { throw new IllegalArgumentException(name); }
    @Override public boolean getFeature(String name) { throw new IllegalArgumentException(name); }
    @Override public void writeWSDL(Definition d, Writer out) throws WSDLException {
        serialize(d, new StreamResult(out));
    }

    @Override public void writeWSDL(Definition d, OutputStream out) throws WSDLException {
        serialize(d, new StreamResult(out));
    }

    private void serialize(Definition definition, StreamResult target) throws WSDLException {
        try {
            var factory = TransformerFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            factory.newTransformer().transform(new DOMSource(getDocument(definition)), target);
        } catch (TransformerException failure) {
            throw new WSDLException(WSDLException.OTHER_ERROR, "Serializing WSDL", failure);
        }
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
            if (source.getQName() != null) result.setQName(source.getQName());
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
            var document = WSDLFactory.newInstance().newWSDLWriter().getDocument(result);
            for (Object extension : source.getExtensibilityElements()) {
                if (!(extension instanceof UnknownExtensibilityElement ext)) {
                    throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported definitions extension");
                }
                document.getDocumentElement().appendChild(document.importNode(policy(ext, "Policy"), true));
            }
            return document;
        } catch (WSDLException e) {
            throw e;
        } catch (Exception e) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Writing " + source.getQName(), e);
        }
    }

    private static org.w3c.dom.Element policy(UnknownExtensibilityElement ext, String name) throws WSDLException {
        if (!new QName("http://schemas.xmlsoap.org/ws/2004/09/policy", name).equals(ext.getElementType())) {
            throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported policy extension");
        }
        return ext.getElement();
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

    private static TPortType portType(PortType source) throws WSDLException {
        var result = new TPortType();
        result.setName(source.getQName().getLocalPart());
        for (Object value : source.getOperations()) {
            var operation = (Operation) value;
            if (operation.getParameterOrdering() != null) {
                throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported operation parameterOrder");
            }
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
            // Never let layout preservation mask live attributes omitted by the JAXB mapping.
            if (element instanceof ExtensibilityElement extension && extension.getRequired() != null) {
                throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported wsdl:required");
            }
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
                    if (fault.getNamespaceURI() != null || fault.getEncodingStyles() != null) {
                        throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported SOAP fault attributes");
                    }
                    var result = SOAP.createTFault();
                    result.setName(fault.getName());
                    result.setUse(UseChoice.fromValue(fault.getUse()));
                    yield SOAP.createFault(result);
                }
                case SOAPBody body -> {
                    if (body.getNamespaceURI() != null || body.getEncodingStyles() != null) {
                        throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported SOAP body attributes");
                    }
                    var result = SOAP.createTBody();
                    result.setUse(UseChoice.fromValue(body.getUse()));
                    if (body.getParts() != null) {
                        for (Object part : body.getParts()) result.getParts().add((String) part);
                    }
                    yield SOAP.createBody(result);
                }
                case SOAPHeader header -> {
                    if (header.getNamespaceURI() != null || header.getEncodingStyles() != null
                            || !header.getSOAPHeaderFaults().isEmpty()) {
                        throw new WSDLException(WSDLException.INVALID_WSDL, "Unsupported SOAP header attributes");
                    }
                    var result = SOAP.createTHeader();
                    result.setMessage(header.getMessage());
                    result.setPart(header.getPart());
                    result.setUse(UseChoice.fromValue(header.getUse()));
                    yield SOAP.createHeader(result);
                }
                case UnknownExtensibilityElement policy -> policy(policy, "PolicyReference").cloneNode(true);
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
