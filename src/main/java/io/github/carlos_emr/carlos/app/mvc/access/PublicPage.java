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
 * An address that is answered without a signed-in user.
 *
 * <p>The mark alone opens nothing. The central list in
 * {@link io.github.carlos_emr.carlos.sec.LoginFilter} is asked first, and a test keeps the two in
 * step: nothing is on the list without the mark, and nothing is marked without being on the list.</p>
 *
 * @since 2026-12-29
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("permitAll()")
public @interface PublicPage {
}
