/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Who may use an address. Every handler of a page controller has exactly one of these marks, on the
 * method or on its class; the application does not start with a handler that has none.
 *
 * <ul>
 *   <li>{@link io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege}: a right that an
 *       administrator grants</li>
 *   <li>{@link io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn}: any signed-in user, with
 *       the reason</li>
 *   <li>{@link io.github.carlos_emr.carlos.app.mvc.access.PublicPage}: everybody</li>
 * </ul>
 *
 * <p>They are Spring Security's {@code @PreAuthorize} under a readable name.
 * {@link io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor} has Spring Security evaluate
 * them before the handler is called and before its arguments and its form object are made, which a
 * proxy around the controller could not do. The filters have read the text fields of an upload by
 * then, but its files are stored only afterwards.</p>
 *
 * <p>{@link io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince} stands beside them on the classes
 * whose addresses exist in one province only.</p>
 */
package io.github.carlos_emr.carlos.app.mvc.access;
