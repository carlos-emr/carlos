/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

/**
 * Stands for a failure that nobody expected, for a controller that shows a page of its own in place of the general
 * error page: a box inside a larger page, or the page from which the user came.
 *
 * <pre>
 * &#64;ExceptionHandler(PageFault.class)
 * public String failed() {
 *     return "encounter/LeftNavBarError";
 * }
 * </pre>
 *
 * <p>The failure is logged by then, and the answer has its status: 500, or 503 when every report session was in use.
 * A missing right and a request that could not be read are no faults. They get the answer they get everywhere.</p>
 *
 * <p>The handler names a page. It must not write the answer itself: what the failed handler wrote may still be in the
 * response, and the text would end up behind it.</p>
 *
 * @since 2026-12-29
 */
public final class PageFault extends Exception {

    private static final long serialVersionUID = 1L;

    /** Says nothing about the failure, which may have a patient's data in its text. */
    PageFault() {
        super("A page failed", null, false, false);
    }
}
