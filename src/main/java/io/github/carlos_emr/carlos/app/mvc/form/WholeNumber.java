/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * The text of a field is a whole number, with or without a sign and without spaces, and lies within the bounds.
 *
 * <p>With the bounds as they are, {@link Integer#parseInt(String)} reads every text that keeps the rule. An empty text
 * breaks it, and {@code null} does not. The number rules of the library are for fields that are numbers: with a text
 * they calculate with all its digits, however many somebody sends, and the start refuses them there.</p>
 *
 * @since 2026-12-31
 */
@Documented
@Constraint(validatedBy = WholeNumber.Check.class)
@Repeatable(WholeNumber.List.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface WholeNumber {

    /** The smallest number that is allowed, {@code {2}} in the text. */
    long min() default Integer.MIN_VALUE;

    /** The largest number that is allowed, {@code {1}} in the text. */
    long max() default Integer.MAX_VALUE;

    /** A key of the {@code oscarResources} files. */
    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Several of them on one field, each with its own text. */
    @Documented
    @Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE})
    @Retention(RetentionPolicy.RUNTIME)
    @interface List {
        WholeNumber[] value();
    }

    /** Reads the text no further than a {@code long} can go. */
    final class Check implements ConstraintValidator<WholeNumber, String> {

        private long min;
        private long max;

        @Override
        public void initialize(WholeNumber rule) {
            min = rule.min();
            max = rule.max();
        }

        @Override
        public boolean isValid(String text, ConstraintValidatorContext context) {
            if (text == null) {
                return true;
            }
            try {
                long number = Long.parseLong(text);
                return min <= number && number <= max;
            } catch (NumberFormatException _) {
                return false;
            }
        }
    }
}
