/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.wsdl.Binding;
import javax.wsdl.BindingFault;
import javax.wsdl.BindingInput;
import javax.wsdl.BindingOperation;
import javax.wsdl.BindingOutput;
import javax.wsdl.Definition;
import javax.wsdl.Fault;
import javax.wsdl.Import;
import javax.wsdl.Input;
import javax.wsdl.Message;
import javax.wsdl.Operation;
import javax.wsdl.OperationType;
import javax.wsdl.Output;
import javax.wsdl.Part;
import javax.wsdl.Port;
import javax.wsdl.PortType;
import javax.wsdl.Service;
import javax.wsdl.Types;
import javax.wsdl.WSDLElement;
import javax.wsdl.extensions.ExtensibilityElement;
import javax.wsdl.extensions.ExtensionRegistry;
import javax.xml.namespace.QName;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Mutable view shared by the EasyWSDL translation and CXF's Java-first builder.
 * Model objects are linked by identity. XML declaration order matters for operation
 * lists and message parts. The frozen fixtures pin QName map iteration separately.
 */
@SuppressWarnings({"rawtypes", "serial"})
final class ContractModel {
    private ContractModel() {
    }

    private abstract static class Node implements WSDLElement {
        private final List<ExtensibilityElement> extensions = new ArrayList<>();
        private final Map<QName, Object> attributes = new HashMap<>();
        private Element documentation;
        public void setDocumentationElement(Element value) { documentation = value; }
        public Element getDocumentationElement() { return documentation; }
        public void addExtensibilityElement(ExtensibilityElement value) { extensions.add(value); }
        public ExtensibilityElement removeExtensibilityElement(ExtensibilityElement value) {
            return extensions.remove(value) ? value : null;
        }
        public List<ExtensibilityElement> getExtensibilityElements() { return extensions; }
        public Object getExtensionAttribute(QName key) { return attributes.get(key); }
        public void setExtensionAttribute(QName key, Object value) {
            if (value == null) attributes.remove(key);
            else attributes.put(key, value);
        }
        public Map<QName, Object> getExtensionAttributes() { return attributes; }
        public List<String> getNativeAttributeNames() { return List.of(); }
    }

    private abstract static class Name extends Node {
        private String name;
        public void setName(String value) { name = value; }
        public String getName() { return name; }
    }

    private abstract static class Qualified extends Node {
        private QName name;
        private boolean undefined = true;
        public QName getQName() { return name; }
        public void setQName(QName value) { name = value; }
        public boolean isUndefined() { return undefined; }
        public void setUndefined(boolean value) { undefined = value; }
    }

    static final class Contract extends Qualified implements Definition {
        private final Map<QName, Message> messages = new HashMap<>();
        private final Map<QName, Binding> bindings = new HashMap<>();
        private final Map<QName, PortType> portTypes = new HashMap<>();
        private final Map<QName, Service> services = new HashMap<>();
        private final Map<String, String> namespaces = new HashMap<>();
        private final Map<String, List<Import>> imports = new HashMap<>();
        Document template;
        private ExtensionRegistry registry;
        private String base;
        private String namespace;
        private Types types;

        Contract(ExtensionRegistry registry) { this.registry = registry; }

        public ExtensionRegistry getExtensionRegistry() { return registry; }
        public void setExtensionRegistry(ExtensionRegistry value) { registry = value; }
        public String getDocumentBaseURI() { return base; }
        public void setDocumentBaseURI(String value) { base = value; }
        public String getTargetNamespace() { return namespace; }
        public void setTargetNamespace(String value) { namespace = value; }
        public void addNamespace(String prefix, String uri) { namespaces.put(prefix, uri); }
        public String getNamespace(String prefix) { return namespaces.get(prefix); }
        public String removeNamespace(String prefix) { return namespaces.remove(prefix); }
        public String getPrefix(String uri) {
            for (var entry : namespaces.entrySet()) {
                if (Objects.equals(uri, entry.getValue())) return entry.getKey();
            }
            return null;
        }
        public Map<String, String> getNamespaces() { return namespaces; }
        public void setTypes(Types value) { types = value; }
        public Types getTypes() { return types; }

        public void addImport(Import value) {
            imports.computeIfAbsent(value.getNamespaceURI(), key -> new ArrayList<>()).add(value);
        }
        public Import removeImport(Import value) {
            var group = imports.get(value.getNamespaceURI());
            if (group == null || !group.remove(value)) return null;
            if (group.isEmpty()) imports.remove(value.getNamespaceURI());
            return value;
        }
        public Map<String, List<Import>> getImports() { return imports; }
        public List<Import> getImports(String uri) { return imports.get(uri); }

        public void addMessage(Message value) { messages.put(value.getQName(), value); }
        public Message getMessage(QName key) { return messages.get(key); }
        public Message removeMessage(QName key) { return messages.remove(key); }
        public Map<QName, Message> getMessages() { return messages; }
        public void addBinding(Binding value) { bindings.put(value.getQName(), value); }
        public Binding getBinding(QName key) { return bindings.get(key); }
        public Binding removeBinding(QName key) { return bindings.remove(key); }
        public Map<QName, Binding> getBindings() { return bindings; }
        public Map<QName, Binding> getAllBindings() { return bindings; }
        public void addPortType(PortType value) { portTypes.put(value.getQName(), value); }
        public PortType getPortType(QName key) { return portTypes.get(key); }
        public PortType removePortType(QName key) { return portTypes.remove(key); }
        public Map<QName, PortType> getPortTypes() { return portTypes; }
        public Map<QName, PortType> getAllPortTypes() { return portTypes; }
        public void addService(Service value) { services.put(value.getQName(), value); }
        public Service getService(QName key) { return services.get(key); }
        public Service removeService(QName key) { return services.remove(key); }
        public Map<QName, Service> getServices() { return services; }
        public Map<QName, Service> getAllServices() { return services; }

        public Binding createBinding() { return new BoundInterface(); }
        public BindingFault createBindingFault() { return new BoundFault(); }
        public BindingInput createBindingInput() { return new BoundInput(); }
        public BindingOperation createBindingOperation() { return new BoundOperation(); }
        public BindingOutput createBindingOutput() { return new BoundOutput(); }
        public Fault createFault() { return new Failure(); }
        public Import createImport() { return new External(); }
        public Input createInput() { return new Request(); }
        public Message createMessage() { return new Payload(); }
        public Operation createOperation() { return new Method(); }
        public Output createOutput() { return new Response(); }
        public Part createPart() { return new Field(); }
        public Port createPort() { return new Address(); }
        public PortType createPortType() { return new Interface(); }
        public Service createService() { return new Endpoints(); }
        public Types createTypes() { return new Schemas(); }
    }

    private static final class External extends Node implements Import {
        private String namespace;
        private String location;
        private Definition definition;
        public String getNamespaceURI() { return namespace; }
        public void setNamespaceURI(String value) { namespace = value; }
        public String getLocationURI() { return location; }
        public void setLocationURI(String value) { location = value; }
        public Definition getDefinition() { return definition; }
        public void setDefinition(Definition value) { definition = value; }
    }

    private static final class Schemas extends Node implements Types { }
    private static final class BoundInput extends Name implements BindingInput { }
    private static final class BoundOutput extends Name implements BindingOutput { }
    private static final class BoundFault extends Name implements BindingFault { }
    private static final class Request extends Parameter implements Input { }
    private static final class Response extends Parameter implements Output { }
    private static final class Failure extends Parameter implements Fault { }

    private abstract static class Parameter extends Name {
        private Message message;
        public Message getMessage() { return message; }
        public void setMessage(Message value) { message = value; }
    }

    private static final class Payload extends Qualified implements Message {
        private final Map<String, Part> parts = new LinkedHashMap<>();
        public void addPart(Part value) { parts.put(value.getName(), value); }
        public Part getPart(String key) { return parts.get(key); }
        public Part removePart(String key) { return parts.remove(key); }
        public Map<String, Part> getParts() { return parts; }
        public List<Part> getOrderedParts(List order) {
            if (order == null) return new ArrayList<>(parts.values());
            var result = new ArrayList<Part>();
            for (Object key : order) result.add(parts.get(key));
            return result;
        }
    }

    private static final class Field extends Name implements Part {
        private QName element;
        private QName type;
        public QName getElementName() { return element; }
        public void setElementName(QName value) { element = value; }
        public QName getTypeName() { return type; }
        public void setTypeName(QName value) { type = value; }
    }

    private static final class Method extends Name implements Operation {
        private final Map<String, Fault> faults = new HashMap<>();
        private Input input;
        private Output output;
        private OperationType style;
        private List order;
        private boolean undefined = true;
        public void setInput(Input value) { input = value; }
        public Input getInput() { return input; }
        public void setOutput(Output value) { output = value; }
        public Output getOutput() { return output; }
        public void addFault(Fault value) { faults.put(value.getName(), value); }
        public Fault getFault(String key) { return faults.get(key); }
        public Fault removeFault(String key) { return faults.remove(key); }
        public Map<String, Fault> getFaults() { return faults; }
        public void setStyle(OperationType value) { style = value; }
        public OperationType getStyle() { return style; }
        public void setParameterOrdering(List value) { order = value; }
        public List getParameterOrdering() { return order; }
        public boolean isUndefined() { return undefined; }
        public void setUndefined(boolean value) { undefined = value; }
    }

    private static final class BoundOperation extends Name implements BindingOperation {
        private final Map<String, BindingFault> faults = new HashMap<>();
        private BindingInput input;
        private BindingOutput output;
        private Operation operation;
        public void setBindingInput(BindingInput value) { input = value; }
        public BindingInput getBindingInput() { return input; }
        public void setBindingOutput(BindingOutput value) { output = value; }
        public BindingOutput getBindingOutput() { return output; }
        public void addBindingFault(BindingFault value) { faults.put(value.getName(), value); }
        public BindingFault getBindingFault(String key) { return faults.get(key); }
        public BindingFault removeBindingFault(String key) { return faults.remove(key); }
        public Map<String, BindingFault> getBindingFaults() { return faults; }
        public Operation getOperation() { return operation; }
        public void setOperation(Operation value) { operation = value; }
    }

    private static final class Interface extends Qualified implements PortType {
        private final List<Operation> operations = new ArrayList<>();
        public void addOperation(Operation value) { operations.add(value); }
        public List<Operation> getOperations() { return operations; }
        public Operation getOperation(String name, String input, String output) {
            for (var op : operations) {
                if (Objects.equals(name, op.getName())
                        && (input == null || op.getInput() != null && input.equals(op.getInput().getName()))
                        && (output == null || op.getOutput() != null && output.equals(op.getOutput().getName()))) return op;
            }
            return null;
        }
        public Operation removeOperation(String name, String input, String output) {
            var operation = getOperation(name, input, output);
            return operations.remove(operation) ? operation : null;
        }
    }

    private static final class BoundInterface extends Qualified implements Binding {
        private final List<BindingOperation> operations = new ArrayList<>();
        private PortType portType;
        public PortType getPortType() { return portType; }
        public void setPortType(PortType value) { portType = value; }
        public void addBindingOperation(BindingOperation value) { operations.add(value); }
        public List<BindingOperation> getBindingOperations() { return operations; }
        public BindingOperation getBindingOperation(String name, String input, String output) {
            for (var op : operations) {
                var in = op.getBindingInput();
                var out = op.getBindingOutput();
                if (Objects.equals(name, op.getName())
                        && (input == null || in != null && input.equals(in.getName()))
                        && (output == null || out != null && output.equals(out.getName()))) return op;
            }
            return null;
        }
        public BindingOperation removeBindingOperation(String name, String input, String output) {
            var operation = getBindingOperation(name, input, output);
            return operations.remove(operation) ? operation : null;
        }
    }

    private static final class Endpoints extends Qualified implements Service {
        private final Map<String, Port> ports = new HashMap<>();
        public void addPort(Port value) { ports.put(value.getName(), value); }
        public Port getPort(String name) { return ports.get(name); }
        public Port removePort(String name) { return ports.remove(name); }
        public Map<String, Port> getPorts() { return ports; }
    }

    private static final class Address extends Name implements Port {
        private Binding binding;
        public void setBinding(Binding value) { binding = value; }
        public Binding getBinding() { return binding; }
    }
}
