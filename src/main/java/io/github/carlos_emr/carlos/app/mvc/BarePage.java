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
 * A handler that talks to a machine or streams a file, and must not be touched by the steps meant
 * for pages: no cross-site check, no page headers, no uploads, no refusal of unreadable fields.
 *
 * <p>Two groups use it. The ONE ID protocol addresses are called across sites by design, and
 * {@code /oneId/callback} reads the raw request body, so nothing may ask for a parameter before it.
 * The two invoice printers stream a PDF and answer their own errors.</p>
 *
 * <p>The handler has to defend itself: use this only where the caller cannot meet the ordinary
 * rules.</p>
 *
 * @since 2026-12-28
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface BarePage {
}
