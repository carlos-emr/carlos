/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;

/**
 * Explicit request body with media type for {@link RestTestClient}, replacing JAX-RS {@code Entity}.
 *
 * @param <T> the entity payload type
 * @param entity the payload object (raw JSON/XML string, DTO, byte array, or form map)
 * @param mediaType the Content-Type media type to send
 * @since 2026-12-27
 */
public record RestTestEntity<T>(T entity, MediaType mediaType) {

    public RestTestEntity {
        Objects.requireNonNull(mediaType, "mediaType");
    }

    /** Wraps an entity with {@code application/json}. */
    public static <T> RestTestEntity<T> json(T entity) {
        return new RestTestEntity<>(entity, MediaType.APPLICATION_JSON);
    }

    /** Wraps an entity with {@code application/xml}. */
    public static <T> RestTestEntity<T> xml(T entity) {
        return new RestTestEntity<>(entity, MediaType.APPLICATION_XML);
    }

    /** Wraps an entity with {@code text/plain}. */
    public static <T> RestTestEntity<T> text(T entity) {
        return new RestTestEntity<>(entity, MediaType.TEXT_PLAIN);
    }

    /** Wraps a {@link RestTestForm} with {@code application/x-www-form-urlencoded}. */
    public static RestTestEntity<MultiValueMap<String, String>> form(RestTestForm form) {
        return new RestTestEntity<>(form.asMap(), MediaType.APPLICATION_FORM_URLENCODED);
    }

    /** Wraps a {@link MultiValueMap} with {@code application/x-www-form-urlencoded}. */
    public static RestTestEntity<MultiValueMap<String, String>> form(MultiValueMap<String, String> form) {
        return new RestTestEntity<>(form, MediaType.APPLICATION_FORM_URLENCODED);
    }

    /** Wraps an entity with an explicit media type string. */
    public static <T> RestTestEntity<T> entity(T entity, String mediaType) {
        return new RestTestEntity<>(entity, MediaType.parseMediaType(mediaType));
    }

    /** Wraps an entity with an explicit {@link MediaType}. */
    public static <T> RestTestEntity<T> entity(T entity, MediaType mediaType) {
        return new RestTestEntity<>(entity, mediaType);
    }
}
