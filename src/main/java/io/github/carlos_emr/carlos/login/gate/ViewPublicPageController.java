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

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The pages around the sign-in and the pages that report an error. None of them shows data of a record.
 *
 * <p>{@link io.github.carlos_emr.carlos.login.RootEntryRedirectFilter} shows the login page for the root address
 * without asking this class, so a check that is added to {@code /index} belongs there as well.</p>
 *
 * @since 2026-04-15
 */
@Controller
public class ViewPublicPageController {

    @GetMapping("/index")
    @PublicPage
    public String showSignIn() {
        return "login/index";
    }

    /** Tells the other windows of the user, then signs out with a POST to {@code /logout}. */
    @GetMapping("/logoutPage")
    @PublicPage
    public String showSignOut() {
        return "login/logout";
    }

    @GetMapping("/loginfailed")
    @PublicPage
    public String showFailedSignIn() {
        return "login/loginfailed";
    }

    @GetMapping("/securityError")
    @RequiresSignIn("a fixed page without data")
    public String showMissingRight() {
        return "error/securityError";
    }

    @GetMapping("/errorpage")
    @RequiresSignIn("a fixed page without data")
    public String showError() {
        return "error/errorpage";
    }

    @GetMapping("/failure")
    @RequiresSignIn("a fixed page without data")
    public String showFailure() {
        return "error/failure";
    }
}
