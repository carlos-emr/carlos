/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.access.prepost.PreAuthorize;

/**
 * An address that no particular right is declared for: every signed-in user gets as far as the
 * handler.
 *
 * @since 2026-12-29
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("isAuthenticated()")
public @interface RequiresSignIn {

    /**
     * Why that is enough: either the page shows nothing that needs a right, or the handler checks one
     * itself, because the patient or something else in the request decides which. In that case it
     * names the right.
     */
    String value();
}
