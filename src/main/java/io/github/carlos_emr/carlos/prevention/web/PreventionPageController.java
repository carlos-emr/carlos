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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The pages of the preventions of a patient. Each page asks itself for the right to its patient. */
@Controller
public class PreventionPageController {

    private final PreventionIndexViewModelAssembler indexAssembler;
    private final AddPreventionViewModelAssembler addAssembler;
    private final PreventionDisambiguateViewModelAssembler disambiguateAssembler;

    /**
     * Creates the prevention page controller with its view-model assemblers.
     *
     * @param indexAssembler        PreventionIndexViewModelAssembler builder for the prevention index page
     * @param addAssembler          AddPreventionViewModelAssembler builder for the add/edit prevention form
     * @param disambiguateAssembler PreventionDisambiguateViewModelAssembler builder for the vaccine picker popup
     */
    public PreventionPageController(
            PreventionIndexViewModelAssembler indexAssembler,
            AddPreventionViewModelAssembler addAssembler,
            PreventionDisambiguateViewModelAssembler disambiguateAssembler) {
        this.indexAssembler = indexAssembler;
        this.addAssembler = addAssembler;
        this.disambiguateAssembler = disambiguateAssembler;
    }

    /** All preventions of a patient. The answers of the REST interface link to this address with {@code demographic_no}. */
    @GetOrPostMapping("/prevention/ViewPreventionIndex")
    @RequiresPrivilege("_prevention")
    public String showPreventions(
            @RequestParam(name = "demographic_no", required = false) String demographicNo,
            LoggedInInfo user,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) throws IOException {
        if (demographicNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
            return null;
        }
        try {
            Integer.parseInt(demographicNo);
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
            return null;
        }
        model.addAttribute("page", indexAssembler.assemble(
                user,
                demographicNo,
                request.getSession(false),
                request.getContextPath(),
                false,
                false,
                LocaleUtils.resolveBundleLocale(request)));
        return "prevention/index";
    }

    /** The window for a new prevention, or for a stored one with {@code id}. */
    @GetMapping("/prevention/ViewAddPreventionData")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String showPrevention(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", addAssembler.assemble(user, request, null));
        return "prevention/AddPreventionData";
    }

    /** Lets somebody choose between the types of prevention that a vaccine can belong to. */
    @GetMapping("/prevention/ViewAddPreventionDataDisambiguate")
    @RequiresPrivilege("_prevention")
    public String choosePreventionType(
            @RequestParam(name = "prevention", required = false) String prevention,
            @RequestParam(name = "demographic_no", required = false) String demographicNo,
            @RequestParam(name = "prevResultDesc", required = false) String prevResultDesc,
            LoggedInInfo user,
            Model model) {
        model.addAttribute("page", disambiguateAssembler.assemble(user, prevention, demographicNo, prevResultDesc));
        return "prevention/AddPreventionDataDisambiguate";
    }
}
