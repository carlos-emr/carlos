/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Runs before Jersey touches the entity, negotiates media types or selects a resource. */
@FunctionalInterface
public interface RestRequestFilter {
    /** Return the request to dispatch, possibly with a bounded replayable entity. */
    HttpServletRequest filter(HttpServletRequest request, HttpServletResponse response);
}
