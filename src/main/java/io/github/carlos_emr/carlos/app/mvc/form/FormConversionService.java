/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.TypeDescriptor;

/**
 * Reads the texts of one request for Spring's form binding, by the rules of {@link FormValues}:
 * numbers as they are written in the user's language, and nothing is guessed.
 * Beyond the types listed there, a constant of an enum is read by its name, and a {@link List} has
 * one value for each text.
 *
 * <p>Spring's own service would take a value apart at its commas, read "on", "yes" and "1" as true,
 * and build an object of any class that has a constructor for a text. What this service does not take
 * goes to older converters of Spring, which load a class or open a file with that name. So it takes
 * every text, whatever is to be made of it, and refuses what {@link FormClass} does not allow.</p>
 *
 * @since 2026-12-29
 */
final class FormConversionService implements ConversionService {

    private final Locale language;
    private final boolean firstTextOnly;

    private FormConversionService(Locale language, boolean firstTextOnly) {
        this.language = language;
        this.firstTextOnly = firstTextOnly;
    }

    /** For the fields of a form: every text counts when a field was sent more than once. */
    static FormConversionService forForm(Locale language) {
        return new FormConversionService(language, false);
    }

    /**
     * For a single argument of a handler: the first text counts, as with
     * {@link jakarta.servlet.ServletRequest#getParameter}.
     */
    static FormConversionService forArgument(Locale language) {
        return new FormConversionService(language, true);
    }

    @Override
    public boolean canConvert(Class<?> source, Class<?> target) {
        return source == String.class || source == String[].class;
    }

    /** Without a source, Spring asks for the value of a field that was not sent: a box that is not ticked. */
    @Override
    public boolean canConvert(TypeDescriptor source, TypeDescriptor target) {
        return source == null ? target.getType() == boolean.class : canConvert(source.getType(), target.getType());
    }

    @Override
    public <T> T convert(Object source, Class<T> target) {
        @SuppressWarnings("unchecked") // read() gives a value of the type it is asked for.
        T value = (T) convert(source, TypeDescriptor.forObject(source), TypeDescriptor.valueOf(target));
        return value;
    }

    /**
     * Spring takes an {@link IllegalArgumentException} as the answer that the text is not such a
     * value. After any exception of its own it would go on to try older and more lenient converters.
     */
    @Override
    public Object convert(Object source, TypeDescriptor sourceType, TypeDescriptor target) {
        if (source == null) {
            return target.getType() == boolean.class ? false : null;
        }
        try {
            return read(target, texts(source, target.getType()));
        } catch (IllegalArgumentException | ArithmeticException unreadable) {
            // Not its message, which can repeat what the user typed.
            throw new IllegalArgumentException("The text is not a value of this type");
        }
    }

    private String[] texts(Object source, Class<?> type) {
        String[] all = source instanceof String[] several ? several : new String[] {(String) source};
        return firstTextOnly && !type.isArray() && type != List.class ? new String[] {all[0]} : all;
    }

    private Object read(TypeDescriptor target, String[] texts) {
        Class<?> type = target.getType();
        if (type == List.class) {
            return list(target.getElementTypeDescriptor(), texts);
        }
        if (type.isEnum()) {
            return constant(type, FormValues.single(texts).trim());
        }
        if (!FormValues.supports(type)) {
            throw new IllegalArgumentException("No text is read as this type");
        }
        Object value = FormValues.read(type, texts, language);
        return value == FormValues.UNCHANGED ? null : value;
    }

    /** An empty number stays as {@code null}: the texts of two fields may belong together by their places. */
    private List<Object> list(TypeDescriptor element, String[] texts) {
        if (element == null) {
            throw new IllegalArgumentException("Nothing says what the list is made of");
        }
        List<Object> values = new ArrayList<>(texts.length);
        for (String text : texts) {
            values.add(read(element, new String[] {text}));
        }
        return values;
    }

    private static Object constant(Class<?> type, String name) {
        if (name.isEmpty()) {
            return null;
        }
        return Arrays.stream(type.getEnumConstants()).filter(constant -> ((Enum<?>) constant).name().equals(name))
                .findAny().orElseThrow(() -> new IllegalArgumentException("Not one of the constants"));
    }
}
