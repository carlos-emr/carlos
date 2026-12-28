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

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;

/**
 * Marks a class whose methods answer page addresses, declared with {@code @RequestMapping},
 * {@code @GetMapping} or {@code @PostMapping}.
 *
 * <p>A new object is created for every dispatch. These classes keep the values of one request in
 * their fields, so an object shared between two requests would show one patient's data to the
 * other user.</p>
 *
 * <p>This is not a {@code @Component}, on purpose. The application's own context scans the whole
 * code base for components; a controller belongs to the page context alone, which finds it by this
 * annotation. For the same reason a controller cannot be injected or looked up anywhere else:
 * logic that two controllers share goes into a service.</p>
 *
 * @since 2026-12-28
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public @interface PageController {
}
