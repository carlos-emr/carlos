/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A page that changes the record or the roles of a provider. Its handler asks with
 * {@code OneIdProviderChangeInterceptor.schedule} that ONE ID and SMART hear about the change, and the
 * interceptor tells them when the request of a page with this mark is complete. A page that is drawn inside it
 * does not have the mark, so they are never told before the change is written.
 *
 * <p>The mark stands on the controller, or on the one handler that it is for.</p>
 *
 * @since 2026-12-29
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ChangesProvider {
}
