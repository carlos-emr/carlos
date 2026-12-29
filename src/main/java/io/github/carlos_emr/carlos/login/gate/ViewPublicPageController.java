/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.login.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Gate for public login/error utility pages that only need GET/HEAD
 * enforcement before forwarding to a {@code WEB-INF} JSP.
 *
 * <p>{@link io.github.carlos_emr.carlos.login.RootEntryRedirectFilter} forwards the root
 * login entry directly to the JSP before Struts, so any future public-page gate added here
 * must be mirrored there for that route.</p>
 *
 * @since 2026-04-15
 */
@PageController
public final class ViewPublicPageController extends BaseLoginPageViewController {
    @GetMapping("/index")
    @PublicPage
    @Outcome(view = "/WEB-INF/jsp/login/index.jsp")
    public String index(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/logoutPage")
    @PublicPage
    @Outcome(view = "/WEB-INF/jsp/login/logout.jsp")
    public String logoutPage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/loginfailed")
    @PublicPage
    @Outcome(view = "/WEB-INF/jsp/login/loginfailed.jsp")
    public String loginfailed(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetOrPostMapping("/securityError")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/error/securityError.jsp")
    public String securityError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/errorpage")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String errorpage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/failure")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/error/failure.jsp")
    public String failure(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/closenreload")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/common/closenreload.jsp")
    public String closenreload(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
