/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * An address of this application with query parameters, for a redirect that depends on the request:
 *
 * <pre>
 * return REDIRECT + LocalAddress.of("/rx/showAllergy").with("demographicNo", patient);
 * </pre>
 *
 * <p>The values are encoded, so posted text can neither add a parameter nor change the address.</p>
 *
 * @since 2026-12-28
 */
public final class LocalAddress {

    private final StringBuilder text;
    private char separator;

    private LocalAddress(String path) {
        text = new StringBuilder(path);
        separator = path.indexOf('?') < 0 ? '?' : '&';
    }

    /** @param path starts with a single slash, without the context path */
    public static LocalAddress of(String path) {
        return new LocalAddress(path);
    }

    /** Adds a parameter; a missing value is sent as an empty one. */
    public LocalAddress with(String name, Object value) {
        text.append(separator).append(name).append('=');
        if (value != null) {
            text.append(URLEncoder.encode(value.toString(), StandardCharsets.UTF_8));
        }
        separator = '&';
        return this;
    }

    /** Adds a parameter unless its value is missing or empty. */
    public LocalAddress withOptional(String name, Object value) {
        return value == null || value.toString().isEmpty() ? this : with(name, value);
    }

    /** The address, ready to be sent. */
    @Override
    public String toString() {
        return text.toString();
    }
}
