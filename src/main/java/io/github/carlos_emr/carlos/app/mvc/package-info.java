/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * The Spring MVC front end of the CARLOS pages: every address that is not a file, a web service or
 * a servlet of its own is answered from here.
 *
 * <h2>How a request travels</h2>
 * <ol>
 *   <li>{@link io.github.carlos_emr.carlos.app.mvc.PageDispatcherServlet} receives every address
 *       that no other servlet claims, and answers 404 for the ones no controller declares.</li>
 *   <li>{@link io.github.carlos_emr.carlos.app.mvc.PageHandlerMapping} finds the one method that
 *       declares the address, and a new controller object is created for this request alone.</li>
 *   <li>The interceptors of {@link io.github.carlos_emr.carlos.app.mvc.PageServletConfiguration}
 *       refuse cross-site requests and fill in the declared form fields and files.</li>
 *   <li>The method runs. It either writes the response itself and returns {@code NONE}, or returns
 *       the name of one of its declared {@link io.github.carlos_emr.carlos.app.mvc.Outcome}s.</li>
 *   <li>The outcome hands the request to a page, another address, a redirect or a status.</li>
 *   <li>Whatever fails on the way is answered by
 *       {@link io.github.carlos_emr.carlos.app.mvc.PageExceptionResolver}.</li>
 * </ol>
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li>Everything is declared and closed. An address, a form field, an outcome or an upload that
 *       no controller declares does not exist; nothing is derived from the request.</li>
 *   <li>A returned text is only ever looked up in the table of declared outcomes. It is never a
 *       view name, a path or a redirect target, so request text cannot choose a page.</li>
 *   <li>Mistakes in a declaration stop the application at start, not a user in the middle of a
 *       visit.</li>
 *   <li>Request values are not logged here: they can be patient information.</li>
 * </ul>
 *
 * <p>Sub-packages: {@code form} turns request parameters into field values, {@code upload} reads
 * uploaded files. The contract is described in {@code docs/architecture/mvc.md}.</p>
 *
 * @since 2026-12-28
 */
package io.github.carlos_emr.carlos.app.mvc;
