/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Reads the forms a user sends with files.
 *
 * <p>One parser serves everybody. The filters look at the text fields of a form before the page
 * servlet runs, to find the token and to check a patient's chart; the controller gets the same fields
 * as request parameters, from the same reading of the body. A form that breaks a rule has no fields at
 * all, and the page servlet refuses it before the handler runs.</p>
 *
 * <p>The files are stored later, when the address is known and the user has the right to use it, and
 * only for a handler that takes files: one with a
 * {@link org.springframework.web.multipart.MultipartFile} among its arguments or in its form object, or
 * a controller that implements {@link io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver}. They
 * are temporary and are deleted when the request ends.</p>
 *
 * <p>Neither the servlet container nor Spring parses the body. Both have other limits, accept empty
 * files, and answer a refused body themselves, where the user should see a message on the page the
 * form came from.</p>
 *
 * @since 2026-12-28
 */
package io.github.carlos_emr.carlos.app.mvc.upload;
