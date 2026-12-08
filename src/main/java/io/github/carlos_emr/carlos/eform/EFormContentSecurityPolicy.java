/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

/**
 * Browser policies for eForm documents. See docs/eform-library-privilege.md for
 * how these policies complement the library write privilege.
 *
 * @since 2026-12-04
 */
public final class EFormContentSecurityPolicy {

    public static final String STORED_EDITOR_DOCUMENT =
            "default-src 'none'; script-src 'none'; style-src 'self' 'unsafe-inline'; "
            + "img-src 'self' data:; font-src 'self' data:; base-uri 'none'; form-action 'none'; "
            + "frame-ancestors 'self'";

    // Inline scripts and styles are part of existing templates. Blob frames display attachment PDFs.
    public static final String RENDERED_FORM =
            "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
            + "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; "
            + "frame-src 'self' blob:; base-uri 'none'; form-action 'self'; frame-ancestors 'self'";

    private EFormContentSecurityPolicy() {
    }
}
