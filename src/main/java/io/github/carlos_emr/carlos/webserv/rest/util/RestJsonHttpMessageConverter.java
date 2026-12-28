/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

/**
 * Preserves Jackson's byte-based JSON parsing on both REST surfaces. RFC 8259 defines no
 * charset parameter for JSON. Selecting Spring's UTF-8 path passes the original stream to
 * Jackson for encoding detection and validation, even if a client supplies a legacy charset.
 */
@SuppressWarnings("removal") // Both REST object mappers still use Jackson 2.
public final class RestJsonHttpMessageConverter extends MappingJackson2HttpMessageConverter {

    public RestJsonHttpMessageConverter(ObjectMapper objectMapper) {
        super(objectMapper);
    }

    // Require one complete JSON document before dispatching a write, as the previous provider did.
    @Override
    protected ObjectReader customizeReader(ObjectReader reader, JavaType javaType) {
        return reader.with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    @Override
    protected Charset getCharset(MediaType contentType) {
        return StandardCharsets.UTF_8;
    }
}
