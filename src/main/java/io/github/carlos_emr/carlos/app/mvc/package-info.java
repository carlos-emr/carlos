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
 *       declares the address. A {@code @Controller} is one object for all requests. A
 *       {@link io.github.carlos_emr.carlos.app.mvc.PageController} is made for this request alone.</li>
 *   <li>The interceptors of {@link io.github.carlos_emr.carlos.app.mvc.PageServletConfiguration}
 *       decide whether the request may be made: by the province, by the web site it comes from and by
 *       the declared right. Only then are its form fields and files read.</li>
 *   <li>The method runs. It writes the response itself, or returns the name of a page, an address to
 *       hand over to or a redirect. A {@code PageController} returns the name of one of its declared
 *       {@link io.github.carlos_emr.carlos.app.mvc.Outcome}s, which leads there.</li>
 *   <li>Whatever fails on the way is answered by
 *       {@link io.github.carlos_emr.carlos.app.mvc.PageExceptionResolver}.</li>
 * </ol>
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li>Everything is declared and closed. An address, a form field or an upload that no controller
 *       declares does not exist.</li>
 *   <li>The names of pages and the targets of redirects are written in the code. Text of a request
 *       never becomes one.</li>
 *   <li>Mistakes in a declaration stop the application at start, not a user in the middle of a
 *       visit.</li>
 *   <li>Request values are not logged here: they can be patient information.</li>
 * </ul>
 *
 * <p>Sub-packages: {@code access} says who may use an address, {@code form} turns request parameters
 * into field values, {@code upload} reads uploaded files. The contract is described in
 * {@code docs/web-pages.md}.</p>
 *
 * @since 2026-12-28
 */
package io.github.carlos_emr.carlos.app.mvc;
