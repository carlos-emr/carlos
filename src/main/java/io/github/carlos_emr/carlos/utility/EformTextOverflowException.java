/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

/**
 * A visible multiline field exceeds its print box. Unlike an unavailable resource, a clipped
 * clinical entry must be corrected before rendering. There is no approval or capacity retry.
 */
public final class EformTextOverflowException extends PDFGenerationException {
    public EformTextOverflowException() {
        super("An eForm text field exceeds its printable area.");
    }
}
