/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

/**
 * Outcome returned by drug-profile view-model assemblers when rendering may either proceed with a
 * prepared view model, redirect to a fixed local path, or fail with an HTTP status code.
 *
 * @param <T> view-model type
 * @since 2027-01-01
 */
public sealed interface DrugProfileOutcome<T> {

    /**
     * View assembly succeeded and the page may render.
     *
     * @param model T immutable page view model
     * @param <T> view-model type
     */
    record Ready<T>(T model) implements DrugProfileOutcome<T> {
    }

    /**
     * Redirect the request to an application-relative destination (without context path).
     *
     * @param target String fixed redirect destination beginning with {@code /}
     * @param <T> view-model type
     */
    record Redirect<T>(String target) implements DrugProfileOutcome<T> {
    }

    /**
     * Abort rendering with the specified HTTP status code.
     *
     * @param status int HTTP status code such as 400, 403, or 404
     * @param <T> view-model type
     */
    record Error<T>(int status) implements DrugProfileOutcome<T> {
    }
}
