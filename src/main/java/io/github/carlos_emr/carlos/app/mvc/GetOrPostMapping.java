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

import org.springframework.core.annotation.AliasFor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * A page that changes nothing and answers a POST in the same way as a GET.
 *
 * <p>Use it for a page that is also reached by a POST: because a form sends to it, or because a
 * handler that has saved something hands the request over with a forward. A page that is only ever
 * opened with a GET takes {@code @GetMapping}.</p>
 *
 * <p>A handler that writes takes {@code @PostMapping} and never this annotation. Only a POST has to
 * bring the token that shows that it comes from a page of CARLOS, so a link on any other site could
 * start a write that also answers a GET.</p>
 *
 * @since 2026-12-29
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@RequestMapping(method = {RequestMethod.GET, RequestMethod.POST})
public @interface GetOrPostMapping {

    /** The addresses, each one whole and with a leading slash. */
    @AliasFor(annotation = RequestMapping.class, attribute = "path")
    String[] value();

    /**
     * What the addresses no longer take: a parameter altogether, as {@code "!name"}, or one of its
     * values, as {@code "name!=value"}. A request that brings it is refused with 400. For an address
     * whose operations, once chosen by that parameter, have addresses of their own now.
     */
    @AliasFor(annotation = RequestMapping.class)
    String[] params() default {};
}
