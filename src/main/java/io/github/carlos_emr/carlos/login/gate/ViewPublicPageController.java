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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The pages around the sign-in and the pages that report an error. None of them shows data of a record.
 *
 * <p>{@link io.github.carlos_emr.carlos.login.RootEntryRedirectFilter} shows the login page for the root address
 * without asking this class, so a check that is added to {@code /index} belongs there as well.</p>
 *
 * @since 2026-04-15
 */
@PageController
public final class ViewPublicPageController extends PageSupport {

    @GetMapping("/index")
    @PublicPage
    @Outcome(view = "/WEB-INF/jsp/login/index.jsp")
    public String index(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }

    @GetMapping("/logoutPage")
    @PublicPage
    @Outcome(view = "/WEB-INF/jsp/login/logout.jsp")
    public String logoutPage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }

    @GetMapping("/loginfailed")
    @PublicPage
    @Outcome(view = "/WEB-INF/jsp/login/loginfailed.jsp")
    public String loginfailed(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }

    @GetMapping("/securityError")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/error/securityError.jsp")
    public String securityError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }

    @GetMapping("/errorpage")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String errorpage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }

    @GetMapping("/failure")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/error/failure.jsp")
    public String failure(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }

    @GetMapping("/closenreload")
    @RequiresSignIn("a fixed page without data")
    @Outcome(view = "/WEB-INF/jsp/common/closenreload.jsp")
    public String closenreload(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return SUCCESS;
    }
}
