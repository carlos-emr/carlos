/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * Fluent HTML form builder for {@link RestTestClient}, replacing JAX-RS {@code Form}.
 *
 * @since 2026-12-27
 */
public final class RestTestForm {

    private final MultiValueMap<String, String> params = new LinkedMultiValueMap<>();

    /** Creates an empty form. */
    public RestTestForm() {
    }

    /** Creates a form initialized with a single parameter. */
    public RestTestForm(String name, String value) {
        params.add(name, value);
    }

    /** Appends a parameter value and returns {@code this}. */
    public RestTestForm param(String name, String value) {
        params.add(name, value);
        return this;
    }

    /** Returns the backing {@link MultiValueMap}. */
    public MultiValueMap<String, String> asMap() {
        return params;
    }
}
