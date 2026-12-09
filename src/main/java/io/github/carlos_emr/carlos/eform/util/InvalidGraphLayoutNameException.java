/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.carlos.utility.FileValidationException;

/**
 * A growth graph layout name ({@code __cfgGraphicFile*}) that leaves no usable file name once
 * cleaned ({@code "../"}, {@code "***"}): a bad request about the graph's layout, not its PDF
 * template.
 *
 * <p>It is still a {@link FileValidationException}, so a caller that only knows that type refuses
 * it the same way. {@code EFormPDFServlet} catches it first, so the clinician and the log are told
 * the layout was refused instead of being sent to look at the PDF template. The message never
 * carries the requested name.</p>
 *
 * @since 2026-12-09
 */
public class InvalidGraphLayoutNameException extends FileValidationException {

    private static final long serialVersionUID = 1L;

    public InvalidGraphLayoutNameException() {
        super("Invalid graph layout name.");
    }
}
