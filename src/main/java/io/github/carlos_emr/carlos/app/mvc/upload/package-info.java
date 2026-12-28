/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Reads the files a user sends with a form.
 *
 * <p>The page servlet reads the body of such a form once, before it looks for the controller, and
 * wraps the request in a {@link io.github.carlos_emr.carlos.app.mvc.upload.MultipartRequest}. The
 * text fields of the form are then ordinary request parameters. A controller that implements
 * {@link io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver} is given the files; every other
 * controller never hears of them. The files are temporary and are deleted when the request ends.</p>
 *
 * <p>Neither the servlet container nor Spring parses the body. Both have other limits, accept empty
 * files, and answer a refused body themselves, where the user should see a message on the page the
 * form came from.</p>
 *
 * @since 2026-12-28
 */
package io.github.carlos_emr.carlos.app.mvc.upload;
