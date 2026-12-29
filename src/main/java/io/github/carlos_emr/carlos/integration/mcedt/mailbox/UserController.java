/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@PageController
public class UserController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static Logger logger = MiscUtils.getLogger();
    private final UserPropertyDAO userPropertyDAO;

    public UserController(UserPropertyDAO userPropertyDAO) {
        this.userPropertyDAO = userPropertyDAO;
    }

    @RequestMapping(path = "/mcedt/kaichpass", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/changepass.jsp")
    @Outcome(name = "cancel", forward = "/mcedt/kaimcedt")
    public String execute() throws Exception {
        McedtSecurity.requireRead(request);
        if ("changePassword".equals(request.getParameter("method"))) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
            return changePassword();
        }
        if ("cancel".equals(request.getParameter("method"))) {
            return cancel();
        }
        request.getSession().setAttribute("mcedtUsername", CarlosProperties.getInstance().getProperty("mcedt.service.user")); // nosemgrep: tainted-session-from-http-request -- value from application properties

        if (request.getSession().getAttribute("isPassChange") != null) {
            request.getSession().removeAttribute("isPassChange");
        }

        return SUCCESS;
    }

    public String changePassword() throws Exception {
        try {
            if (password == null || password.isBlank()) throw new IllegalArgumentException("Missing MCEDT password");
            userPropertyDAO.replaceMcedtPassword(UserProperty.MCEDT_PASSWORD_PREFIX + EncryptionUtils.encrypt(password));
            DelegateFactory.refreshDelegates();
            request.getSession().setAttribute("isPassChange", "true"); // nosemgrep: tainted-session-from-http-request -- hardcoded literal
        } catch (Exception e) {
            logger.warn("Could not update the MCEDT account ({})", e.getClass().getSimpleName());
            request.getSession().setAttribute("isPassChange", "false"); // nosemgrep: tainted-session-from-http-request -- hardcoded literal
        } finally {
            password = null;
        }

        return SUCCESS;
    }

    public String cancel() throws Exception {
        if (request.getSession().getAttribute("isPassChange") != null) {
            request.getSession().removeAttribute("isPassChange");
        }
        if (request.getSession().getAttribute("mcedtUsername") != null) {
            request.getSession().removeAttribute("mcedtUsername");
        }
        return "cancel";
    }

    @FormField
    private String username;
    @FormField
    private String password;
    @FormField
    private String pin;
    @FormField
    private String propname;

    @FormField
    private String oldPassword;
    @FormField
    private String newPassword;
    @FormField
    private String confirmPassword;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getPin() {
        return pin;
    }

    public void setPin(String pin) {
        this.pin = pin;
    }

    public String getPropname() {
        return propname;
    }

    public void setPropname(String propname) {
        this.propname = propname;
    }

    public String getOldPassword() {
        return oldPassword;
    }

    public void setOldPassword(String oldPassword) {
        this.oldPassword = oldPassword;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    public String getConfirmPassword() {
        return confirmPassword;
    }

    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }
}