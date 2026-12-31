/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

/**
 * A failure whose message tells the user all there is to know, such as a missing setting or an incomplete receipt.
 *
 * @since 2026-12-29
 */
public final class McedtNoticeException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public McedtNoticeException(String message) {
        super(message);
    }
}
