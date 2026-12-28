/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A field of a controller that takes the value of the request parameter with the same name.
 *
 * <p>The value goes through the public setter of the field, which may clean it up. It is converted
 * to the type the setter takes: text, a yes/no value or a number, see
 * {@link io.github.carlos_emr.carlos.app.mvc.form.FormValues}.</p>
 *
 * <p>On a field that holds a form object, the parameters are named {@code field.property}, one for
 * every setter of the object that takes such a simple value. The object is created when the first
 * value for it arrives, unless the controller already has one.</p>
 *
 * <p>Where a value is stored under another name than the parameter has, the mark goes on the
 * parameter of the setter:</p>
 *
 * <pre>
 * public void setBrandName(&#64;FormField String brandName) { this.bn = brandName; }
 * </pre>
 *
 * <p>Mark only what a page really sends. Everything marked can be set by any signed-in user with a
 * hand-made request.</p>
 *
 * @since 2026-12-28
 */
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface FormField {
}
