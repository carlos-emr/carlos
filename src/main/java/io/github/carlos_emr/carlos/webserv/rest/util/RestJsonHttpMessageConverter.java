/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import com.fasterxml.jackson.databind.ObjectMapper;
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

    @Override
    protected Charset getCharset(MediaType contentType) {
        return StandardCharsets.UTF_8;
    }
}
