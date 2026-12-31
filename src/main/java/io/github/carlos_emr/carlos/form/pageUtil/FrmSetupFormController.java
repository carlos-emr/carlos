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

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Opens a form that writes to the measurements, a new one or a stored one.
 *
 * <p>Such a form consists of the page {@code form<name>.jsp}, the measurements in {@code form/<name>.xml}, the table
 * {@code form<name>} with a column for each field of the page, and its row in {@code encounterForm}. The Vascular
 * Tracker ({@code VTForm}) is an example.</p>
 */
@Controller
public class FrmSetupFormController {

    private final SecurityInfoManager security;
    private final SetupFormNameResolver names;
    private final SetupFormPageService pages;

    public FrmSetupFormController(SecurityInfoManager security, SetupFormNameResolver names,
            SetupFormPageService pages) {
        this.security = security;
        this.names = names;
        this.pages = pages;
    }

    /** @param formName the name of the form in its registered address */
    @GetOrPostMapping("/form/SetupForm")
    @RequiresSignIn("asks for write access to _demographic and read access to _form for the patient")
    public String show(@RequestParam(required = false) String formName, LoggedInInfo user,
            HttpServletRequest request) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        String formId = formId(request);
        PatientRecordAccess.require(security, user, patient, "_demographic", SecurityInfoManager.WRITE);
        if (!security.hasPrivilege(user, "_form", SecurityInfoManager.READ, patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        String registered = names.registeredName(formName)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        return pages.show(request, user, patient, formId, registered, null);
    }

    private static String formId(HttpServletRequest request) {
        try {
            return SetupFormNameResolver.requireFormId(request);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
