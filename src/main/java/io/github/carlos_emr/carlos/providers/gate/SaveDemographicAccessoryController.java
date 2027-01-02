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
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.service.DemographicAccessoryService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** Saves the encounter window's fields and returns them to the chart that opened it. */
@Controller
public final class SaveDemographicAccessoryController {
    private final SecurityInfoManager security;
    private final DemographicAccessoryService accessories;

    public SaveDemographicAccessoryController(SecurityInfoManager security, DemographicAccessoryService accessories) {
        this.security = security;
        this.accessories = accessories;
    }

    @PostMapping("/provider/SaveDemographicAccessory")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String saveDemographicAccessory(HttpServletRequest request, LoggedInInfo actor,
            @RequestParam(name = "demographic_no", required = false) String patientNumber,
            @Valid @ModelAttribute DemographicAccessoryForm form, BindingResult problems) {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(patientNumber);
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(security, actor, patient, "_demographic", "w");
        if (problems.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        // In addition to the four callback fields, retain any other xml_ fields posted by this form.
        accessories.save(Integer.parseInt(patient), SxmlMisc.createXmlDataString(request, "xml_"));
        return "provider/providersavedemographicaccessory";
    }
}
