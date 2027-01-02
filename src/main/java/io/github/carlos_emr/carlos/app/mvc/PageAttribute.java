/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A getter whose value the pages of this controller read, as the request attribute named after the
 * property.
 *
 * <p>The value is published just before the request is handed to a page or to another address, also
 * when the handler never ran because the posted fields were refused. An attribute the application
 * has set itself under the same name is left alone.</p>
 *
 * <p>The getter must only return a value: it runs once per hand-over, whether or not the page looks
 * at it.</p>
 *
 * @since 2026-12-28
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PageAttribute {
}
