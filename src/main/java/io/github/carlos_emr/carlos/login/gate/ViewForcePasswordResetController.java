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
import io.github.carlos_emr.carlos.login.LoginCredentialCache;
import io.github.carlos_emr.carlos.login.LoginMessages;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import static io.github.carlos_emr.carlos.login.LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR;
import static io.github.carlos_emr.carlos.login.LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR;

/**
 * The page for a new password, for a user whose old one was right but has to change before the first sign-in or after a reset.
 *
 * <p>The page itself changes nothing. Its form goes to {@code /forcepasswordresetSubmit}, which asks for the old password again.
 *
 * @since 2026-04-15
 */
@Controller
public class ViewForcePasswordResetController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** Shows the page once a password was checked and as long as this is remembered; otherwise the user signs in again. */
    @GetMapping("/forcepasswordreset")
    @PublicPage
    public String show(HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        if (session == null || !LoginCredentialCache.getInstance().remembers(session)) {
            if (session != null) {
                session.removeAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR);
                session.removeAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR);
            }
            LOGGER.info("Rejected /forcepasswordreset: missing session or credential token, remote={}",
                    LogSafe.sanitize(request.getRemoteAddr()));
            return "redirect:" + LoginMessages.loginFailedAddress("provider.providerchangepassword.errorSessionExpired");
        }
        // Why the last attempt was refused. It is shown once and must not come back after a later attempt.
        if (session.getAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR) instanceof String error) {
            model.addAttribute("errormsg", error);
            session.removeAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR);
        }
        return "login/forcepasswordreset";
    }
}
