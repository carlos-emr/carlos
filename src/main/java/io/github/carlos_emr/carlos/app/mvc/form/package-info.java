/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Turns request parameters into the field values of a controller.
 *
 * <p>A controller marks what may be filled in with
 * {@link io.github.carlos_emr.carlos.app.mvc.form.FormField}. From these marks a closed list of
 * parameter names is built once per class; a name that is not on the list does nothing. There is no
 * expression language, no index and no path into an object graph, so a request cannot reach a
 * value nobody meant to offer.</p>
 *
 * <p>Spring's own data binder is not used for this. It accepts headers, path values and names such
 * as {@code _field} and {@code field[]}, splits text at commas, and logs refused values.</p>
 *
 * <p>A handler that takes a form object has it filled in by
 * {@link io.github.carlos_emr.carlos.app.mvc.form.FormDataBinderFactory}, which keeps Spring's binder to the same
 * closed list and the same values. The rules on its fields are checked by
 * {@link io.github.carlos_emr.carlos.app.mvc.form.FormValidator}, and
 * {@link io.github.carlos_emr.carlos.app.mvc.form.FormRules} finds the mistakes in them at the start.</p>
 *
 * @since 2026-12-28
 */
package io.github.carlos_emr.carlos.app.mvc.form;
