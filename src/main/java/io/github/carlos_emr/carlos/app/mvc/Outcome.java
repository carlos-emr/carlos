/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * What the user gets when a handler method returns a certain name.
 *
 * <p>A handler lists every name it can return. Exactly one of {@link #view()}, {@link #forward()},
 * {@link #redirect()}, {@link #status()} and {@link #error()} is given; a missing or doubled target
 * stops the application at start. Returning a name that is not listed is a programming error and
 * is answered with 500.</p>
 *
 * <pre>
 * &#64;PostMapping("/tickler/addTickler")
 * &#64;Outcome(view = "/WEB-INF/jsp/tickler/added.jsp")
 * &#64;Outcome(name = "refused", error = 409)
 * public String addTickler() { ... }
 * </pre>
 *
 * <p>A handler that has written the response itself returns {@code NONE} or {@code null} and needs
 * no outcome for that. One that sends the browser to an address computed from the request returns
 * {@code REDIRECT} and a {@link LocalAddress}.</p>
 *
 * @since 2026-12-28
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Repeatable(Outcomes.class)
public @interface Outcome {

    /** The name for the ordinary, successful end of a handler. */
    String SUCCESS = "success";

    /** The name used when the posted fields or files were refused before the handler ran. */
    String INPUT = "input";

    /** The name the handler returns. */
    String name() default SUCCESS;

    /** The page to draw: a file below {@code /WEB-INF/jsp}, or a static file. */
    String view() default "";

    /** Another address of this application, which takes over the same request. */
    String forward() default "";

    /** A fixed address of this application, without the context path, the browser is sent to (302). */
    String redirect() default "";

    /** Only a status and an empty body. */
    int status() default 0;

    /** An error status, answered with the application's error page. */
    int error() default 0;

    /**
     * Whether this outcome also answers an unexpected failure of the handler or of its page, with
     * status 500, in place of the general error page. For a panel inside a larger page, which
     * should show its own small message.
     */
    boolean onFailure() default false;
}
