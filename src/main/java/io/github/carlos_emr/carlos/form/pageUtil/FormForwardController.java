/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.gate.FormShortcutRouteResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

/** Opens a form of a patient by the name that the form has in the list of forms of the clinic. */
@Controller
public class FormForwardController {

    private static final Logger LOG = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final RemovedForms removedForms;

    public FormForwardController(SecurityInfoManager rights, RemovedForms removedForms) {
        this.rights = rights;
        this.removedForms = removedForms;
    }

    /** The charts and their lists link to it, and so do eForms that a clinic has installed. */
    @GetMapping("/form/forwardshortcutname")
    @RequiresSignIn("checks _form for the patient")
    public String open(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute FormShortcutForm form) throws SQLException, ServletException, IOException {
        if (!rights.hasPrivilege(user, "_form", SecurityInfoManager.READ, form.demographic_no())) {
            throw new SecurityException("missing required sec object (_form)");
        }
        try {
            // Some menus and old bookmarks encode the name twice.
            String name = URLDecoder.decode(StringUtils.defaultString(form.formname()), StandardCharsets.UTF_8);
            return "redirect:" + FormShortcutRouteResolver.resolve(form.demographic_no(), name, form.formId(),
                    form.appointmentNo(), form.provNo());
        } catch (IllegalArgumentException _) {
            LOG.warn("Invalid form shortcut path requested");
            // A name that the site still knows gets an explanation: its records are kept although nothing opens them.
            if (!removedForms.explainName(request, response, form.formname())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form path");
            }
            return null;
        }
    }
}
