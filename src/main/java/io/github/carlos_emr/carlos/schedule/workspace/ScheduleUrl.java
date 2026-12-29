/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * An application address the Schedule Workspace hands to the page: the context path, a route, and
 * query parameters encoded as UTF-8 form values. The page opens these addresses as they are; it
 * never builds one from patient data itself.
 *
 * @since 2026-12-21
 */
final class ScheduleUrl {

    private final StringBuilder url;
    private char separator = '?';

    ScheduleUrl(String contextPath, String path) {
        this.url = new StringBuilder(contextPath == null ? "" : contextPath).append(path);
    }

    /**
     * @param name  the parameter name
     * @param value the value, {@code null} for an empty value
     * @return this address
     */
    ScheduleUrl param(String name, String value) {
        url.append(separator).append(name).append('=').append(encode(value));
        separator = '&';
        return this;
    }

    /**
     * @return the address so far. Its parameters are encoded for a query string; it is not encoded for
     *         HTML, which is for whoever writes it into a page
     */
    @Override
    public String toString() {
        return url.toString();
    }

    /**
     * @param value a query value
     * @return the value encoded for a query string, empty for {@code null}
     */
    static String encode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
