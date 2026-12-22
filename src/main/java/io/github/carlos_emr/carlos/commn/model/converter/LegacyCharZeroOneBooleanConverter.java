/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.commn.model.converter;

import com.google.common.base.Ascii;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Maps legacy nullable {@code char(1)} flag columns storing {@code '0'} / {@code '1'}
 * to {@link Boolean} values so {@code NULL} database rows do not fail primitive unboxing
 * and writes persist the canonical {@code "0"} / {@code "1"} single-character tokens.
 *
 * @since 2026-12-13
 */
@Converter(autoApply = false)
public class LegacyCharZeroOneBooleanConverter implements AttributeConverter<Boolean, String> {

    /**
     * Converts a boolean flag to its single-character database representation.
     *
     * @param value Boolean the entity attribute value (may be {@code null})
     * @return String {@code "1"} when {@code Boolean.TRUE}, {@code "0"} otherwise
     */
    @Override
    public String convertToDatabaseColumn(Boolean value) {
        return Boolean.TRUE.equals(value) ? "1" : "0";
    }

    /**
     * Converts a legacy {@code char(1)} database column value to a {@link Boolean}.
     *
     * @param dbData String the database column value (may be {@code null})
     * @return Boolean {@code Boolean.TRUE} when {@code "1"} (or {@code "true"} ignoring ASCII case),
     *         {@code Boolean.FALSE} otherwise
     */
    @Override
    public Boolean convertToEntityAttribute(String dbData) {
        if (dbData == null) {
            return Boolean.FALSE;
        }
        String trimmed = dbData.trim();
        return "1".equals(trimmed) || Ascii.equalsIgnoreCase("true", trimmed);
    }
}
