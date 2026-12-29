/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import javax.xml.stream.XMLStreamException;

/**
 * Distinguishes a request limit from malformed XML without inspecting client-provided text.
 *
 * @since 2026-12-28
 */
public final class XmlLimitException extends XMLStreamException {
    private static final long serialVersionUID = 1L;

    XmlLimitException(String message) {
        super(message);
    }

    XmlLimitException(String message, Throwable cause) {
        super(message, cause);
    }
}
