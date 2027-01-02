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
package io.github.carlos_emr.carlos.provider.web;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EncounterDao;
import io.github.carlos_emr.carlos.commn.model.Encounter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * One encounter of the older charts, on the screen and for the printer, and the empty ALPHA form for the printer.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_appointment")
public class EncounterPrintController {

    private final EncounterDao encounters;
    private final SecurityInfoManager rights;
    private final EncounterPrintViewModelAssembler assembler;

    public EncounterPrintController(EncounterDao encounters, SecurityInfoManager rights,
            EncounterPrintViewModelAssembler assembler) {
        this.encounters = encounters;
        this.rights = rights;
        this.assembler = assembler;
    }

    @GetMapping("/provider/ViewProviderEncounterSingle")
    public String showEncounter(
            @RequestParam(name = "encounter_no", required = false) String encounterNo,
            @RequestParam(name = "demographic_no", required = false) String demographicNo,
            @RequestParam(name = "username", required = false) String username,
            @RequestParam(name = "template", required = false) String template,
            LoggedInInfo user,
            Model model) {
        Encounter encounter = readable(encounterNo, user);
        model.addAttribute("authorizedEncounter", encounter);
        model.addAttribute("page", assembler.assembleSingle(encounter, encounterNo, demographicNo, username, template));
        return "provider/providerencountersingle";
    }

    @GetMapping("/provider/ViewProviderEncounterPrint")
    public String printEncounter(@RequestParam(name = "encounter_no", required = false) String encounterNo, LoggedInInfo user,
            Model model) {
        Encounter encounter = readable(encounterNo, user);
        model.addAttribute("authorizedEncounter", encounter);
        model.addAttribute("page", assembler.assemblePrint(encounter));
        return "provider/providerencounterprint";
    }

    /** The chart that the user must be allowed to read is that of the stored patient, not one that the request names. */
    private Encounter readable(String encounterNo, LoggedInInfo user) {
        String number = PatientRecordAccess.canonicalizePositiveDemographicNo(encounterNo);
        if (number == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Encounter encounter = encounters.find(Integer.parseInt(number));
        if (encounter == null || encounter.getDemographicNo() <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        PatientRecordAccess.require(rights, user, String.valueOf(encounter.getDemographicNo()), "_eChart", "r");
        return encounter;
    }

    @GetMapping("/provider/ViewFormALPHAprint")
    public String printAlphaForm() {
        return "provider/formALPHAprint";
    }

    @GetMapping("/provider/ViewFormALPHAprint1")
    public String printSecondPageOfAlphaForm() {
        return "provider/formALPHAprint1";
    }
}
