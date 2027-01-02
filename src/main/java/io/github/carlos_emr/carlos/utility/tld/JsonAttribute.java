/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.persistence.Entity;

import org.apache.commons.lang3.exception.ExceptionUtils;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * {@code data-settings="${carlos:forJsonAttribute(page.settings)}"}: values of the page model for a script, as JSON in
 * an attribute. The script reads them with {@code JSON.parse(element.dataset.settings)}.
 *
 * <p>The value is a record, a list, a map or a plain value of the page model. A database entity is refused: it would
 * bring every column into the page, also those that the page does not show.</p>
 *
 * @since 2026-12-31
 */
public final class JsonAttribute {

    private static final ObjectMapper JSON = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .addModule(new SimpleModule().setSerializerModifier(new WithoutEntities()))
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .defaultPropertyInclusion(JsonInclude.Value.ALL_ALWAYS)
            .build();

    private JsonAttribute() {
    }

    /**
     * @param value a value of the page model
     * @return the JSON, encoded for a quoted HTML attribute
     */
    public static String of(Object value) {
        try {
            return SafeEncode.forHtmlAttribute(JSON.writeValueAsString(value));
        } catch (JsonProcessingException | IllegalStateException failure) {
            // Jackson wraps what happens inside a value, and lets it through for the value itself.
            int entity = ExceptionUtils.indexOfType(failure, IllegalStateException.class);
            // Another message can quote the value.
            throw new IllegalArgumentException(entity < 0
                    ? "A value of the page cannot be written as JSON: " + value.getClass().getName()
                    : ExceptionUtils.getThrowableList(failure).get(entity).getMessage());
        }
    }

    private static final class WithoutEntities extends BeanSerializerModifier {
        @Override
        public JsonSerializer<?> modifySerializer(SerializationConfig config, BeanDescription type,
                                                  JsonSerializer<?> serializer) {
            for (Class<?> kind = type.getBeanClass(); kind != null; kind = kind.getSuperclass()) {
                if (kind.isAnnotationPresent(Entity.class)) {
                    throw new IllegalStateException("A database entity does not go into a page: " + kind.getName());
                }
            }
            return serializer;
        }
    }
}
