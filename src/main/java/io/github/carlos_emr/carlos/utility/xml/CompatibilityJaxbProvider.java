/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility.xml;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.RestErrorDiagnostics;
import io.github.carlos_emr.carlos.webserv.rest.util.DrugXmlContextResolver;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestInternalServerErrorException;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlRootElement;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.codehaus.stax2.util.StreamWriterDelegate;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.GenericHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * Rejects explicit compatibility-value failures while retaining legacy REST XML reader behavior
 * and redacting XML/JAXB parser diagnostics from client error responses.
 */
public final class CompatibilityJaxbProvider extends RequestBodyAdviceAdapter
        implements GenericHttpMessageConverter<Object> {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String MALFORMED_XML_JSON =
            "{\"code\":\"VALIDATION_ERROR\",\"message\":\"Malformed XML request payload.\"}";
    private static final String PAYLOAD_TOO_LARGE_JSON =
            "{\"code\":\"PAYLOAD_TOO_LARGE\",\"message\":\"XML request payload exceeds allowed limits.\"}";
    private static final String INTERNAL_ERROR_JSON =
            "{\"code\":\"INTERNAL_ERROR\",\"message\":\"An unexpected error occurred while processing the request.\"}";
    private static final List<MediaType> SUPPORTED_MEDIA_TYPES = List.of(
            MediaType.APPLICATION_XML,
            MediaType.TEXT_XML,
            new MediaType("application", "*+xml"));

    private final Map<Class<?>, JAXBContext> contexts = new ConcurrentHashMap<>();
    private Map<String, ?> contextProperties = Map.of();
    private Map<String, ?> marshallerProperties = Map.of();
    private boolean singleJaxbContext;
    private List<Class<?>> extraClass = List.of();
    private DrugXmlContextResolver contextResolver;

    public void setContextProperties(Map<String, ?> properties) { contextProperties = Map.copyOf(properties); }
    public void setMarshallerProperties(Map<String, ?> properties) { marshallerProperties = Map.copyOf(properties); }
    public void setSingleJaxbContext(boolean single) { singleJaxbContext = single; }
    public void setExtraClass(List<Class<?>> types) { extraClass = List.copyOf(types); }
    public void setContextResolver(DrugXmlContextResolver resolver) { contextResolver = resolver; }

    /** Build the shared session context at startup from the Spring resource method signatures. */
    public void initialize(List<Class<?>> services) {
        if (!singleJaxbContext) return;
        Set<Class<?>> roots = new LinkedHashSet<>(extraClass);
        for (var service : services) {
            for (var method : service.getMethods()) {
                collect(roots, method.getGenericReturnType());
                for (var parameter : method.getGenericParameterTypes()) collect(roots, parameter);
            }
        }
        if (roots.isEmpty()) return;
        var shared = createContext(roots.toArray(Class<?>[]::new));
        roots.forEach(type -> contexts.put(type, shared));
    }

    private static void collect(Set<Class<?>> roots, Type type) {
        if (type instanceof Class<?> candidate) {
            if (candidate.isArray()) collect(roots, candidate.getComponentType());
            else if (candidate.isAnnotationPresent(XmlRootElement.class)) roots.add(candidate);
        } else if (type instanceof ParameterizedType generic) {
            for (Type argument : generic.getActualTypeArguments()) collect(roots, argument);
        }
    }

    private JAXBContext createContext(Class<?>... types) {
        try {
            return JAXBContext.newInstance(types, contextProperties);
        } catch (JAXBException e) {
            throw new IllegalStateException("Cannot initialize the REST XML bindings", e);
        }
    }

    public JAXBContext getJAXBContext(Class<?> type) {
        if (contextResolver != null) {
            var context = contextResolver.getContext(type);
            if (context != null) return context;
        }
        return contexts.computeIfAbsent(type, this::createContext);
    }

    private static boolean supportsXml(MediaType mediaType) {
        if (mediaType == null) return true;
        String subtype = mediaType.getSubtype();
        return mediaType.isCompatibleWith(MediaType.APPLICATION_XML)
                || mediaType.isCompatibleWith(MediaType.TEXT_XML)
                || (io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase("application", mediaType.getType())
                    && subtype != null && subtype.length() >= 4
                    && io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase(
                            "+xml", subtype.substring(subtype.length() - 4)));
    }

    @Override
    public List<MediaType> getSupportedMediaTypes() {
        return SUPPORTED_MEDIA_TYPES;
    }

    @Override
    public boolean canRead(Class<?> clazz, MediaType mediaType) {
        return canRead(clazz, null, mediaType);
    }

    @Override
    public boolean canRead(Type type, Class<?> contextClass, MediaType mediaType) {
        if (!supportsXml(mediaType)) return false;
        Class<?> raw = resolveRawClass(type, contextClass);
        return raw != null && readType(raw, type).isAnnotationPresent(XmlRootElement.class);
    }

    @Override
    public boolean canWrite(Class<?> clazz, MediaType mediaType) {
        return canWrite(clazz, clazz, mediaType);
    }

    @Override
    public boolean canWrite(Type type, Class<?> clazz, MediaType mediaType) {
        if (!supportsXml(mediaType)) return false;
        Class<?> raw = clazz != null ? clazz : resolveRawClass(type, null);
        if (raw == null) return false;
        return JAXBElement.class.isAssignableFrom(raw)
                || itemType(raw, type).isAnnotationPresent(XmlRootElement.class);
    }

    private static Class<?> resolveRawClass(Type type, Class<?> contextClass) {
        if (type instanceof Class<?> clazz) return clazz;
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> raw) return raw;
        return ResolvableType.forType(type, contextClass != null ? ResolvableType.forClass(contextClass) : null).resolve();
    }

    private static Class<?> readType(Class<?> type, Type genericType) {
        return type == List.class ? itemType(type, genericType) : type;
    }

    @Override
    public Object read(Class<?> clazz, HttpInputMessage inputMessage) throws IOException {
        return read(clazz, null, inputMessage);
    }

    @Override
    public Object read(Type type, Class<?> contextClass, HttpInputMessage inputMessage) throws IOException {
        Class<?> raw = resolveRawClass(type, contextClass);
        // Spring adds the servlet's default encoding to charset-less headers. XML must
        // instead use its BOM or declaration unless the client actually supplied a charset.
        var request = RestRequestContext.current();
        String header = request == null ? null : request.getHeader(HttpHeaders.CONTENT_TYPE);
        MediaType mediaType = header == null ? inputMessage.getHeaders().getContentType()
                : MediaType.parseMediaType(header);
        return readStream(raw, type, mediaType, inputMessage.getBody());
    }

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return converterType == CompatibilityJaxbProvider.class;
    }

    /** MVC skips the selected converter for empty input, but zero bytes are not an XML document. */
    @Override
    public Object handleEmptyBody(Object body, HttpInputMessage message, MethodParameter parameter,
                                  Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        throw malformedXml();
    }

    private static String charsetName(MediaType mediaType) {
        Charset charset = mediaType == null ? null : mediaType.getCharset();
        return charset == null ? null : charset.name();
    }

    public Object readStream(Class<?> type, Type genericType, MediaType mediaType, InputStream stream) {
        try {
            Class<?> elementType = readType(type, genericType);
            Unmarshaller reader = getJAXBContext(elementType).createUnmarshaller();
            var original = reader.getEventHandler();
            reader.setEventHandler(event -> !isCompatibilityFailure(event.getLinkedException()) && original.handleEvent(event));
            String charset = charsetName(mediaType);
            var xml = openXml(stream, charset);
            try {
                while (xml.hasNext() && !xml.isStartElement()) {
                    if (xml.next() == XMLStreamConstants.DTD) throw new XMLStreamException("DTD disabled");
                }
                Object entity = elementType == type ? readElement(reader, xml, elementType)
                        : readList(reader, xml, elementType);
                while (xml.hasNext()) xml.next();
                return entity;
            } finally {
                xml.close();
            }
        } catch (JAXBException | XMLStreamException failure) {
            throw buildXmlFailure(failure, true);
        }
    }

    private static XMLStreamReader openXml(InputStream stream, String charset) throws XMLStreamException {
        var factory = BoundedXmlInputFactory.create();
        if (charset == null) return factory.createXMLStreamReader(stream);
        // Woodstox assumes little-endian for an explicit generic UTF-32 charset.
        // XML starts with a BOM, '<' or XML whitespace. In UTF-32 the first byte
        // of each is zero only in big-endian order, even without a BOM.
        if (StandardCharsets.UTF_32.equals(Charset.forName(charset, null))) {
            var input = new BufferedInputStream(stream);
            try {
                input.mark(1);
                String order = input.read() == 0 ? "UTF-32BE" : "UTF-32LE";
                input.reset();
                return factory.createXMLStreamReader(input, order);
            } catch (IOException failure) {
                throw new XMLStreamException(failure);
            }
        }
        return factory.createXMLStreamReader(stream, charset);
    }

    private static Object readElement(Unmarshaller reader, XMLStreamReader xml, Class<?> type) throws JAXBException {
        Object item = reader.unmarshal(xml);
        if (!type.isInstance(item)) throw new JAXBException("Unexpected document type");
        return item;
    }

    /** Legacy clients choose the wrapper name. The declared item type still applies to every child. */
    private static List<?> readList(Unmarshaller reader, XMLStreamReader xml, Class<?> elementType)
            throws XMLStreamException, JAXBException {
        var items = new ArrayList<>();
        xml.nextTag();
        while (!xml.isEndElement()) {
            // JAXB leaves the cursor immediately after the child, possibly on the next start tag.
            if (xml.isStartElement()) {
                // Untyped JAXB unmarshalling otherwise turns a nil child into an empty DTO.
                String nil = xml.getAttributeValue(XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, "nil");
                if (nil != null && !Set.of("false", "0").contains(nil.strip())) {
                    throw new JAXBException("Expected a non-null list item");
                }
                items.add(readElement(reader, xml, elementType));
            } else {
                if ((xml.isCharacters() || xml.getEventType() == XMLStreamConstants.CDATA) && !xml.isWhiteSpace()) {
                    throw new XMLStreamException("Unexpected text");
                }
                xml.nextTag();
            }
        }
        return items;
    }

    private static Class<?> itemType(Class<?> type, Type genericType) {
        if (type.isArray()) return type.getComponentType();
        if (Collection.class.isAssignableFrom(type) && genericType instanceof ParameterizedType generic
                && generic.getActualTypeArguments()[0] instanceof Class<?> element) return element;
        return type;
    }

    @Override
    public void write(Object value, MediaType contentType, HttpOutputMessage outputMessage) throws IOException {
        write(value, value.getClass(), contentType, outputMessage);
    }

    @Override
    public void write(Object value, Type type, MediaType contentType, HttpOutputMessage outputMessage) throws IOException {
        MediaType effective = contentType == null || contentType.isWildcardType() || contentType.isWildcardSubtype()
                ? MediaType.APPLICATION_XML : contentType;
        if (outputMessage.getHeaders().getContentType() == null) {
            outputMessage.getHeaders().setContentType(effective);
        }
        writeStream(value, value.getClass(), type != null ? type : value.getClass(), effective, outputMessage.getBody());
    }

    public void writeStream(Object value, Class<?> type, Type genericType, MediaType mediaType, OutputStream stream) {
        String paramEncoding = charsetName(mediaType);
        writeStream(value, type, genericType, paramEncoding, stream);
    }

    public void writeStream(Object value, Class<?> type, Type genericType, String paramEncoding, OutputStream stream) {
        try {
            Class<?> elementType = itemType(type, genericType);
            Class<?> contextType = value instanceof JAXBElement<?> element ? element.getDeclaredType() : elementType;
            Marshaller marshaller = getJAXBContext(contextType).createMarshaller();
            for (var p : marshallerProperties.entrySet()) marshaller.setProperty(p.getKey(), p.getValue());
            String encoding = paramEncoding != null ? paramEncoding : "UTF-8";
            marshaller.setProperty(Marshaller.JAXB_ENCODING, encoding);
            boolean utf8 = StandardCharsets.UTF_8.equals(Charset.forName(encoding, null));
            if (utf8 && elementType == type && XmlWireProfile.current() != XmlWireProfile.GLASSFISH_LEGACY
                    && XmlWireProfile.current() != XmlWireProfile.MOXY_LEGACY) {
                marshaller.marshal(value, stream);
                return;
            }

            var xml = compatibilityWriter(utf8 ? XMLOutputFactory.newFactory().createXMLStreamWriter(stream, encoding)
                    : encodedWriter(stream, encoding));
            if (elementType != type) {
                var items = type.isArray() ? java.util.Arrays.asList((Object[]) value) : (Collection<?>) value;
                String name = elementType.getAnnotation(XmlRootElement.class).name();
                if ("##default".equals(name)) name = java.beans.Introspector.decapitalize(elementType.getSimpleName());
                xml.writeStartElement(name + "s");
                marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
                for (Object item : items) marshaller.marshal(item, xml);
                xml.writeEndElement();
            } else {
                marshaller.marshal(value, xml);
            }
            xml.flush();
        } catch (JAXBException | XMLStreamException failure) {
            throw buildXmlFailure(failure, false);
        }
    }

    /**
     * JAXB and some Woodstox writers escape each surrogate separately for legacy charsets.
     * JDK StAX emits one legal reference per code point. Supply the encoding in the XML
     * declaration and escape CR explicitly so XML line-end normalization preserves it.
     */
    private static XMLStreamWriter encodedWriter(OutputStream stream, String encoding) throws XMLStreamException {
        var charset = Charset.forName(encoding, null);
        String name = charset == null ? encoding : charset.name();
        return new StreamWriterDelegate(XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(stream, name)) {
            @Override public void writeStartDocument() throws XMLStreamException {
                super.writeStartDocument(name, "1.0");
            }

            @Override public void writeCharacters(String text) throws XMLStreamException {
                int start = 0;
                for (int cr = text.indexOf('\r'); cr >= 0; cr = text.indexOf('\r', start)) {
                    super.writeCharacters(text.substring(start, cr));
                    super.writeEntityRef("#13");
                    start = cr + 1;
                }
                super.writeCharacters(text.substring(start));
            }

            @Override public void writeCharacters(char[] text, int offset, int length) throws XMLStreamException {
                writeCharacters(new String(text, offset, length));
            }
        };
    }

    private static RestBadRequestException malformedXml() {
        return new RestBadRequestException(ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_JSON).body(MALFORMED_XML_JSON));
    }

    RestHttpException buildXmlFailure(Exception e, boolean read) {
        if (read) {
            RestErrorDiagnostics.log(logger, Level.WARN, e);
            if (isPayloadLimitExceeded(e)) {
                ResponseEntity<String> response = ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(PAYLOAD_TOO_LARGE_JSON);
                return new RestHttpException(response);
            }
            return malformedXml();
        }
        RestErrorDiagnostics.log(logger, Level.ERROR, e);
        ResponseEntity<String> response = ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_JSON)
                .body(INTERNAL_ERROR_JSON);
        return new RestInternalServerErrorException(response);
    }

    /**
     * Preserves the HTTP 413 mapping when StAX element depth, element count, attribute, or
     * text/document size limits fire.
     */
    private static boolean isPayloadLimitExceeded(Throwable failure) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        return walkForPayloadLimit(failure, seen, 0);
    }

    private static boolean walkForPayloadLimit(Throwable current, Set<Throwable> seen, int depth) {
        if (current == null || depth >= 16 || !seen.add(current)) {
            return false;
        }
        if (current instanceof XMLStreamException && isStaxLimitMessage(current.getMessage())) {
            return true;
        }
        if (current instanceof JAXBException jaxb && walkForPayloadLimit(jaxb.getLinkedException(), seen, depth + 1)) {
            return true;
        }
        return walkForPayloadLimit(current.getCause(), seen, depth + 1);
    }

    private static boolean isStaxLimitMessage(String message) {
        if (message == null) {
            return false;
        }
        return message.startsWith("Maximum Number")
                || message.startsWith("Maximum Element")
                || message.startsWith("Maximum Attribute")
                || message.startsWith("Maximum Document")
                || message.startsWith("Maximum Text");
    }

    public static javax.xml.stream.XMLStreamWriter compatibilityWriter(javax.xml.stream.XMLStreamWriter writer) {
        return switch (XmlWireProfile.current()) {
            case GLASSFISH_LEGACY -> LegacyDrugOrderWriter.wrap(writer);
            case MOXY_LEGACY -> MoxyAppointmentOrderWriter.wrap(writer);
            default -> writer;
        };
    }

    private static boolean isCompatibilityFailure(Throwable failure) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int depth = 0; failure != null && depth < 16 && seen.add(failure); depth++, failure = failure.getCause()) {
            if (failure instanceof XmlCompatibilityValueException) return true;
        }
        return false;
    }
}
