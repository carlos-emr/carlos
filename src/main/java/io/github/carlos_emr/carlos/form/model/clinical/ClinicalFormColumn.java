/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model.clinical;

import java.util.Date;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.apache.commons.lang3.StringUtils;

/**
 * One answer column of a single-table clinical form, bound directly to its entity field.
 *
 * <p>The kind decides how the legacy Properties contract converts the column: a {@link Checkbox}
 * holds a {@code tinyint(1)} tick, a {@link Text} holds every string or numeric answer as text,
 * and a {@link Day} holds a calendar {@code date}. Generated entities declare a static list of
 * these records so the mapper reads and writes fields without reflection.</p>
 *
 * @param <E> the clinical form entity that owns the column
 * @since 2026-12-26
 */
public sealed interface ClinicalFormColumn<E extends ClinicalFormEntity>
        permits ClinicalFormColumn.Checkbox, ClinicalFormColumn.Text, ClinicalFormColumn.Day {

    /** @return the physical column name, which is also the form field name */
    String name();

    /**
     * A {@code tinyint(1)} checkbox answer: {@code 1} is ticked, any other stored value is not.
     *
     * @param name the column and form field name
     * @param reader reads the stored value
     * @param writer stores a value
     * @param <E> the owning entity
     */
    record Checkbox<E extends ClinicalFormEntity>(String name, Function<E, Byte> reader,
            BiConsumer<E, Byte> writer) implements ClinicalFormColumn<E> { }

    /**
     * A {@code varchar}, {@code char}, {@code text}, {@code mediumtext}, {@code longtext},
     * or numeric column read and written as text.
     *
     * @param name the column and form field name
     * @param reader reads the stored value
     * @param writer stores a value
     * @param <E> the owning entity
     */
    record Text<E extends ClinicalFormEntity>(String name, Function<E, String> reader,
            BiConsumer<E, String> writer) implements ClinicalFormColumn<E> {

        /** Blank answers to nullable numeric columns represent SQL {@code NULL}. */
        public static <E extends ClinicalFormEntity> Text<E> forNumericColumn(String name,
                Function<E, String> reader, BiConsumer<E, String> writer) {
            return new Text<>(name, reader,
                    (form, value) -> writer.accept(form, StringUtils.defaultIfBlank(value, null)));
        }
    }

    /**
     * A {@code date} answer.
     *
     * @param name the column and form field name
     * @param reader reads the stored value
     * @param writer stores a value
     * @param <E> the owning entity
     */
    record Day<E extends ClinicalFormEntity>(String name, Function<E, Date> reader,
            BiConsumer<E, Date> writer) implements ClinicalFormColumn<E> { }
}
