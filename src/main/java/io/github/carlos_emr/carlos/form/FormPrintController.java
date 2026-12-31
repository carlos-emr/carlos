/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmPDFServlet.
 */
package io.github.carlos_emr.carlos.form;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Answers old bookmarks, open editors and "Save and print" of a form whose printed page is not installed.
 *
 * <p>An installed form prints through the renderer of its package. This address never reads a form, a PDF of the clinic or a
 * layout.</p>
 */
@Controller
public class FormPrintController {

    private final SecurityInfoManager rights;

    public FormPrintController(SecurityInfoManager rights) {
        this.rights = rights;
    }

    @GetOrPostMapping("/form/createpdf")
    @RequiresSignIn("asks _form for the patient that is named, or else in general")
    public void refuse(@RequestParam(name = "demographic_no", required = false) String patientNo, LoggedInInfo user,
                       HttpServletRequest request, HttpServletResponse response) {
        PatientRecordAccess.requireCanonicalOrGeneral(rights, user, patientNo, "_form", SecurityInfoManager.READ);
        LegacyFormRefusal.withoutPrintedPage(request, response);
    }
}
