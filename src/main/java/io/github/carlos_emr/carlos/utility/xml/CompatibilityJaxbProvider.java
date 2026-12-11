/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.utility.xml;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.RestErrorDiagnostics;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import javax.xml.stream.XMLStreamException;
import org.apache.cxf.jaxrs.provider.JAXBElementProvider;
import org.apache.cxf.staxutils.DepthExceededStaxException;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;

/**
 * Rejects explicit compatibility-value failures while retaining legacy REST XML reader behavior
 * and redacting XML/JAXB parser diagnostics from client error responses.
 */
public final class CompatibilityJaxbProvider extends JAXBElementProvider<Object> {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String MALFORMED_XML_JSON =
            "{\"code\":\"VALIDATION_ERROR\",\"message\":\"Malformed XML request payload.\"}";
    private static final String PAYLOAD_TOO_LARGE_JSON =
            "{\"code\":\"PAYLOAD_TOO_LARGE\",\"message\":\"XML request payload exceeds allowed limits.\"}";
    private static final String INTERNAL_ERROR_JSON =
            "{\"code\":\"INTERNAL_ERROR\",\"message\":\"An unexpected error occurred while processing the request.\"}";

    @Override
    protected Unmarshaller createUnmarshaller(Class<?> type, Type genericType, boolean collection) throws JAXBException {
        Unmarshaller reader = super.createUnmarshaller(type, genericType, collection);
        var original = reader.getEventHandler();
        reader.setEventHandler(event -> !isCompatibilityFailure(event.getLinkedException()) && original.handleEvent(event));
        return reader;
    }

    @Override
    protected void handleJAXBException(JAXBException e, boolean read) {
        throw buildXmlFailure(e, read);
    }

    @Override
    protected void handleXMLStreamException(XMLStreamException e, boolean read) {
        throw buildXmlFailure(e, read);
    }

    private WebApplicationException buildXmlFailure(Exception e, boolean read) {
        if (read) {
            RestErrorDiagnostics.log(logger, Level.WARN, e);
            if (isPayloadLimitExceeded(e)) {
                Response response = Response.status(Response.Status.REQUEST_ENTITY_TOO_LARGE)
                        .type(MediaType.APPLICATION_JSON)
                        .entity(PAYLOAD_TOO_LARGE_JSON)
                        .build();
                return new WebApplicationException(response);
            }
            Response response = Response.status(Response.Status.BAD_REQUEST)
                    .type(MediaType.APPLICATION_JSON)
                    .entity(MALFORMED_XML_JSON)
                    .build();
            return new BadRequestException(response);
        }
        RestErrorDiagnostics.log(logger, Level.ERROR, e);
        Response response = Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                .type(MediaType.APPLICATION_JSON)
                .entity(INTERNAL_ERROR_JSON)
                .build();
        return new InternalServerErrorException(response);
    }

    /**
     * Preserves CXF's HTTP 413 mapping when StAX element depth, element count, attribute, or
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
        if (current instanceof DepthExceededStaxException) {
            return true;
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

    @Override
    protected void marshalToWriter(jakarta.xml.bind.Marshaller marshaller, Object value,
            javax.xml.stream.XMLStreamWriter writer, java.lang.annotation.Annotation[] annotations,
            jakarta.ws.rs.core.MediaType mediaType) throws Exception {
        super.marshalToWriter(marshaller, value, compatibilityWriter(writer), annotations, mediaType);
    }

    @Override
    protected void marshalToOutputStream(jakarta.xml.bind.Marshaller marshaller, Object value,
            java.io.OutputStream stream, java.lang.annotation.Annotation[] annotations,
            jakarta.ws.rs.core.MediaType mediaType) throws Exception {
        if (XmlWireProfile.current() != XmlWireProfile.GLASSFISH_LEGACY
                && XmlWireProfile.current() != XmlWireProfile.MOXY_LEGACY) {
            super.marshalToOutputStream(marshaller, value, stream, annotations, mediaType);
            return;
        }
        String encoding = (String) marshaller.getProperty(jakarta.xml.bind.Marshaller.JAXB_ENCODING);
        javax.xml.stream.XMLStreamWriter writer = stream == null
                ? org.apache.cxf.staxutils.StaxUtils.createXMLStreamWriter(
                        (java.io.Writer) getStreamHandlerFromCurrentMessage(java.io.Writer.class))
                : org.apache.cxf.staxutils.StaxUtils.createXMLStreamWriter(stream, encoding);
        marshalToWriter(marshaller, value, writer, annotations, mediaType);
        writer.flush();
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
