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
package io.github.carlos_emr.carlos.eform.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens an eForm: a new one for a patient, a stored one, or the plain form of the library. Installed eForms name both
 * addresses.
 *
 * @since 2026-04-15
 */
@Controller
public class EFormDisplayController {

    /** The names under which a link says for which patient it opens a stored form. */
    private static final List<String> PATIENT_PARAMETERS = List.of("demographic_no", "demographicNo", "demographicId");

    private final EFormDataDao storedForms;
    private final SecurityInfoManager security;

    public EFormDisplayController(EFormDataDao storedForms, SecurityInfoManager security) {
        this.storedForms = storedForms;
        this.security = security;
    }

    /** A new form for a patient. */
    @GetMapping("/eform/efmformadd_data")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String showNew(@RequestParam(name = "demographic_no", required = false) String patient, LoggedInInfo user) {
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(patient) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(security, user, patient, "_eform", SecurityInfoManager.WRITE);
        return "eform/efmformadd_data";
    }

    /** A stored form ({@code fdid}), or a form of the library without a patient ({@code fid}). */
    @GetMapping("/eform/efmshowform_data")
    @RequiresPrivilege("_eform")
    public String showStored(@RequestParam(required = false) String fid, @RequestParam(required = false) String fdid,
            LoggedInInfo user, HttpServletRequest request) {
        if (fid == null) {
            requireStoredForm(fdid, user, request);
        } else if (StringUtils.isNotEmpty(fdid)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return "eform/efmshowform_data";
    }

    private void requireStoredForm(String fdid, LoggedInInfo user, HttpServletRequest request) {
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(fdid) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        EFormData form = storedForms.find(Integer.valueOf(fdid));
        if (form == null || form.getDemographicId() == null || form.getDemographicId() <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String patient = form.getDemographicId().toString();
        for (String parameter : PATIENT_PARAMETERS) {
            String requested = request.getParameter(parameter);
            if (requested != null && !patient.equals(requested)) {
                throw new SecurityException("The stored form belongs to another patient");
            }
        }
        PatientRecordAccess.require(security, user, patient, "_eform", SecurityInfoManager.READ);
        String role = StringUtils.trimToNull(form.getRoleType());
        if (role != null && !"null".equals(role)
                && !security.hasPrivilege(user, "_eform." + role, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eform." + role + ")");
        }
    }
}
