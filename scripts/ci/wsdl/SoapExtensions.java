/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.w3c.dom.Element;
import javax.wsdl.Binding;
import javax.wsdl.BindingFault;
import javax.wsdl.BindingInput;
import javax.wsdl.BindingOperation;
import javax.wsdl.BindingOutput;
import javax.wsdl.Port;
import javax.wsdl.Types;
import javax.wsdl.extensions.ExtensibilityElement;
import javax.wsdl.extensions.ExtensionRegistry;
import javax.wsdl.extensions.schema.Schema;
import javax.wsdl.extensions.schema.SchemaImport;
import javax.wsdl.extensions.schema.SchemaReference;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap.SOAPBody;
import javax.wsdl.extensions.soap.SOAPFault;
import javax.wsdl.extensions.soap.SOAPHeader;
import javax.wsdl.extensions.soap.SOAPHeaderFault;
import javax.wsdl.extensions.soap.SOAPOperation;
import javax.wsdl.extensions.soap12.SOAP12Address;
import javax.wsdl.extensions.soap12.SOAP12Binding;
import javax.wsdl.extensions.soap12.SOAP12Body;
import javax.wsdl.extensions.soap12.SOAP12Fault;
import javax.wsdl.extensions.soap12.SOAP12Header;
import javax.wsdl.extensions.soap12.SOAP12HeaderFault;
import javax.wsdl.extensions.soap12.SOAP12Operation;
import javax.xml.namespace.QName;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static javax.xml.XMLConstants.W3C_XML_SCHEMA_NS_URI;

/** Public extension beans for CXF's reflective SOAP adapters and the JSR 110 registry. */
@SuppressWarnings({"rawtypes", "serial"})
public final class SoapExtensions {
    private SoapExtensions() {
    }

    static ExtensionRegistry registry() {
        var registry = new ExtensionRegistry();
        register(registry, Port.class, "address", Address11.class, Address12.class);
        register(registry, Binding.class, "binding", Binding11.class, Binding12.class);
        register(registry, BindingOperation.class, "operation", Operation11.class, Operation12.class);
        register(registry, BindingFault.class, "fault", Fault11.class, Fault12.class);
        for (var parent : List.of(BindingInput.class, BindingOutput.class)) {
            register(registry, parent, "body", Body11.class, Body12.class);
            register(registry, parent, "header", Header11.class, Header12.class);
        }
        register(registry, SOAPHeader.class, "headerfault", HeaderFault11.class, HeaderFault12.class);
        register(registry, SOAP12Header.class, "headerfault", HeaderFault11.class, HeaderFault12.class);
        var schema = new QName(W3C_XML_SCHEMA_NS_URI, "schema");
        registry.mapExtensionTypes(Types.class, schema, InlineSchema.class);
        registry.registerDeserializer(Types.class, schema, (parent, tag, element, definition, extensions) -> {
            var result = (Schema) extensions.createExtension(parent, tag);
            result.setDocumentBaseURI(definition.getDocumentBaseURI());
            result.setElement(element);
            var imports = element.getElementsByTagNameNS(W3C_XML_SCHEMA_NS_URI, "import");
            for (int i = 0; i < imports.getLength(); i++) {
                var item = (Element) imports.item(i);
                var reference = result.createImport();
                reference.setNamespaceURI(item.getAttribute("namespace"));
                reference.setSchemaLocationURI(item.getAttribute("schemaLocation"));
                result.addImport(reference);
            }
            return result;
        });
        return registry;
    }

    private static void register(ExtensionRegistry registry, Class<?> parent, String local, Class<?> v11, Class<?> v12) {
        registry.mapExtensionTypes(parent, new QName("http://schemas.xmlsoap.org/wsdl/soap/", local), v11);
        registry.mapExtensionTypes(parent, new QName("http://schemas.xmlsoap.org/wsdl/soap12/", local), v12);
    }

    public abstract static class Extension implements ExtensibilityElement {
        private QName tag;
        private Boolean required;
        public QName getElementType() { return tag; }
        public void setElementType(QName value) { tag = value; }
        public Boolean getRequired() { return required; }
        public void setRequired(Boolean value) { required = value; }
    }

    public abstract static class Address extends Extension {
        private String location;
        public String getLocationURI() { return location; }
        public void setLocationURI(String value) { location = value; }
    }
    public static final class Address11 extends Address implements SOAPAddress { }
    public static final class Address12 extends Address implements SOAP12Address { }

    public abstract static class Style extends Extension {
        private String style;
        public String getStyle() { return style; }
        public void setStyle(String value) { style = value; }
    }
    public abstract static class Transport extends Style {
        private String uri;
        public String getTransportURI() { return uri; }
        public void setTransportURI(String value) { uri = value; }
    }
    public static final class Binding11 extends Transport implements SOAPBinding { }
    public static final class Binding12 extends Transport implements SOAP12Binding { }

    public abstract static class Action extends Style {
        private String uri;
        public String getSoapActionURI() { return uri; }
        public void setSoapActionURI(String value) { uri = value; }
    }
    public static final class Operation11 extends Action implements SOAPOperation { }
    public static final class Operation12 extends Action implements SOAP12Operation {
        private Boolean actionRequired;
        public Boolean getSoapActionRequired() { return actionRequired; }
        public void setSoapActionRequired(Boolean value) { actionRequired = value; }
    }

    public abstract static class Encoding extends Extension {
        private String use;
        private String namespace;
        private String style;
        private List styles;
        public String getUse() { return use; }
        public void setUse(String value) { use = value; }
        public String getNamespaceURI() { return namespace; }
        public void setNamespaceURI(String value) { namespace = value; }
        public List getEncodingStyles() { return styles; }
        public void setEncodingStyles(List value) { styles = value; }
        public String getEncodingStyle() { return style; }
        public void setEncodingStyle(String value) { style = value; }
    }

    public abstract static class Body extends Encoding {
        private List parts;
        public List getParts() { return parts; }
        public void setParts(List value) { parts = value; }
    }
    public static final class Body11 extends Body implements SOAPBody { }
    public static final class Body12 extends Body implements SOAP12Body { }
    public abstract static class Fault extends Encoding {
        private String name;
        public String getName() { return name; }
        public void setName(String value) { name = value; }
    }
    public static final class Fault11 extends Fault implements SOAPFault { }
    public static final class Fault12 extends Fault implements SOAP12Fault { }

    public abstract static class Header extends Encoding {
        private QName message;
        private String part;
        public QName getMessage() { return message; }
        public void setMessage(QName value) { message = value; }
        public String getPart() { return part; }
        public void setPart(String value) { part = value; }
    }
    public static final class HeaderFault11 extends Header implements SOAPHeaderFault { }
    public static final class HeaderFault12 extends Header implements SOAP12HeaderFault { }
    public static final class Header11 extends Header implements SOAPHeader {
        private final List<SOAPHeaderFault> faults = new ArrayList<>();
        public void addSOAPHeaderFault(SOAPHeaderFault value) { faults.add(value); }
        public List<SOAPHeaderFault> getSOAPHeaderFaults() { return faults; }
        public SOAPHeaderFault removeSOAPHeaderFault(SOAPHeaderFault value) {
            return faults.remove(value) ? value : null;
        }
    }
    public static final class Header12 extends Header implements SOAP12Header {
        private final List<SOAP12HeaderFault> faults = new ArrayList<>();
        public void addSOAP12HeaderFault(SOAP12HeaderFault value) { faults.add(value); }
        public List<SOAP12HeaderFault> getSOAP12HeaderFaults() { return faults; }
        public SOAP12HeaderFault removeSOAP12HeaderFault(SOAP12HeaderFault value) {
            return faults.remove(value) ? value : null;
        }
    }

    public static final class InlineSchema extends Extension implements Schema {
        private String base;
        private Element element;
        private final Map<String, List<SchemaImport>> imports = new HashMap<>();
        private final List<SchemaReference> includes = new ArrayList<>();
        private final List<SchemaReference> redefines = new ArrayList<>();
        public String getDocumentBaseURI() { return base; }
        public void setDocumentBaseURI(String value) { base = value; }
        public Element getElement() { return element; }
        public void setElement(Element value) { element = value; }
        public Map<String, List<SchemaImport>> getImports() { return imports; }
        public SchemaImport createImport() { return new Imported(); }
        public void addImport(SchemaImport value) {
            imports.computeIfAbsent(value.getNamespaceURI(), key -> new ArrayList<>()).add(value);
        }
        public List<SchemaReference> getIncludes() { return includes; }
        public SchemaReference createInclude() { return new Reference(); }
        public void addInclude(SchemaReference value) { includes.add(value); }
        public List<SchemaReference> getRedefines() { return redefines; }
        public SchemaReference createRedefine() { return new Reference(); }
        public void addRedefine(SchemaReference value) { redefines.add(value); }
    }

    private static class Reference implements SchemaReference {
        private String id;
        private String location;
        private Schema target;
        public void setId(String value) { id = value; }
        public String getId() { return id; }
        public void setSchemaLocationURI(String value) { location = value; }
        public String getSchemaLocationURI() { return location; }
        public void setReferencedSchema(Schema value) { target = value; }
        public Schema getReferencedSchema() { return target; }
    }
    private static final class Imported extends Reference implements SchemaImport {
        private String namespace;
        public void setNamespaceURI(String value) { namespace = value; }
        public String getNamespaceURI() { return namespace; }
    }
}
