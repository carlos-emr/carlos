/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.List;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.util.StreamUtils;

/**
 * Preserves Jackson's byte-based JSON parsing on both REST surfaces. RFC 8259 defines no
 * charset parameter for JSON. Jackson detects and validates the encoding of the original
 * stream even if a client supplies a legacy charset.
 */
@SuppressWarnings("removal") // Both REST object mappers still use Jackson 2.
public final class RestJsonHttpMessageConverter extends MappingJackson2HttpMessageConverter {

    // Routes without explicit produces (notably /rxlookup/parse) previously used
    // Jackson's JSON and JavaScript aliases as well as structured JSON subtypes.
    private static final List<MediaType> JSON_TYPES = MediaType.parseMediaTypes(
            "application/json, application/*+json, text/json, text/*+json, application/x-json, text/x-json, "
                    + "application/javascript, text/javascript, application/x-javascript, text/x-javascript");

    public RestJsonHttpMessageConverter(ObjectMapper objectMapper) {
        super(objectMapper);
        setSupportedMediaTypes(JSON_TYPES);
    }

    static boolean isJsonType(MediaType type) {
        return JSON_TYPES.stream().anyMatch(candidate -> candidate.includes(type));
    }

    @Override
    protected Object readInternal(Class<?> clazz, HttpInputMessage input) throws IOException {
        return read(clazz, null, input);
    }

    @Override
    public Object read(Type type, Class<?> contextClass, HttpInputMessage input) throws IOException {
        var reader = getObjectMapper().readerFor(getJavaType(type, contextClass))
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        // The previous provider treated an empty token stream (including whitespace or a BOM)
        // as absent. Keep the endpoint's validation response, but never ignore a second value.
        try (var parser = reader.createParser(StreamUtils.nonClosing(input.getBody()))) {
            return parser.nextToken() == null ? null : reader.readValue(parser);
        } catch (InvalidDefinitionException ex) {
            throw new HttpMessageConversionException("Invalid REST JSON binding", ex);
        } catch (JsonProcessingException ex) {
            throw new HttpMessageNotReadableException("Invalid JSON request", ex, input);
        }
    }
}
