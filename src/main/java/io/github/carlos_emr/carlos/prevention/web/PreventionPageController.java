/*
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
package io.github.carlos_emr.carlos.prevention.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The pages of the preventions of a patient. Each page asks itself for the right to its patient. */
@Controller
public class PreventionPageController {

    /** All preventions of a patient. The answers of the REST interface link to this address with {@code demographic_no}. */
    @GetOrPostMapping("/prevention/ViewPreventionIndex")
    @RequiresPrivilege("_prevention")
    public String showPreventions() {
        return "prevention/index";
    }

    /** The window for a new prevention, or for a stored one with {@code id}. */
    @GetMapping("/prevention/ViewAddPreventionData")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String showPrevention() {
        return "prevention/AddPreventionData";
    }

    /** Lets somebody choose between the types of prevention that a vaccine can belong to. */
    @GetMapping("/prevention/ViewAddPreventionDataDisambiguate")
    @RequiresPrivilege("_prevention")
    public String choosePreventionType() {
        return "prevention/AddPreventionDataDisambiguate";
    }
}
