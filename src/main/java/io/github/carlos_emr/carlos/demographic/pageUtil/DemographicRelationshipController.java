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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.service.DemographicRelationshipService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The relations of a patient to other patients: the page that lists them and adds one, and the two changes.
 *
 * @since 2005-10-05
 */
@Controller
@RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
public class DemographicRelationshipController {

    private final SecurityInfoManager rights;
    private final DemographicRelationshipService relationships;
    private final AddAlternateContactViewModelAssembler viewModelAssembler;

    public DemographicRelationshipController(
            SecurityInfoManager rights,
            DemographicRelationshipService relationships,
            AddAlternateContactViewModelAssembler viewModelAssembler) {
        this.rights = rights;
        this.relationships = relationships;
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * Shows the relations of a patient. The patient record names the patient in {@code demo}, the search for the other
     * person hands the patient back in {@code remarks}. Without a patient the page is an empty search.
     */
    @GetOrPostMapping(value = "/demographic/AddRelation", params = "!linkingDemo")
    public String show(
            @RequestParam(required = false) Integer origDemo,
            @RequestParam(required = false) Integer demo,
            @RequestParam(required = false) Integer remarks,
            @RequestParam(name = "search_mode", required = false) String searchMode,
            @RequestParam(name = "demographic_no", required = false) String linkingDemo,
            @RequestParam(required = false) String name,
            LoggedInInfo user,
            HttpServletRequest request,
            Model model) {
        Integer patient = origDemo != null ? origDemo : demo != null ? demo : remarks;
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        if (patient == null) {
            model.addAttribute("page",
                    viewModelAssembler.assemble(user, null, searchMode, linkingDemo, name, locale));
            return "demographic/AddAlternateContact";
        }
        PatientRecordAccess.require(rights, user, number(patient), "_demographic", "w");
        return page(patient, searchMode, linkingDemo, name, user, locale, model);
    }

    /** Stores a relation and its counterpart. Without a second patient or a kind of relation it only shows the page. */
    @PostMapping("/demographic/AddRelationSave")
    public String save(@RequestParam Integer origDemo, @RequestParam(required = false) Integer linkingDemo,
            @RequestParam(required = false) String relation, @RequestParam(required = false) String sdm,
            @RequestParam(required = false) String emergContact, @RequestParam(required = false) String notes,
            LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (linkingDemo == null || StringUtils.isBlank(relation)) {
            return show(origDemo, null, null, null, null, null, user, request, model);
        }
        number(origDemo);
        number(linkingDemo);
        var details = new DemographicRelationshipService.Details(relation, "yes".equals(sdm), "yes".equals(emergContact), notes, null);
        return answer(relationships.add(user, origDemo, linkingDemo, details), origDemo, user, model, request, response);
    }

    /** Removes a relation of the patient {@code origDemo} and its counterpart. */
    @PostMapping("/demographic/DeleteRelation")
    public String delete(@RequestParam Integer origDemo, @RequestParam Integer id, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        number(origDemo);
        number(id);
        return answer(relationships.delete(user, origDemo, id), origDemo, user, model, request, response);
    }

    private String answer(DemographicRelationshipService.Result result, Integer patient, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        return switch (result) {
            case SAVED -> page(patient, null, null, null, user, LocaleUtils.resolveBundleLocale(request), model);
            case MISSING_PATIENT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case INCOMPLETE_PAIR, CONFLICT -> {
                RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                        "error.refusal.demographicRelationshipConflict", "Reconcile the relationship entries before retrying.");
                yield null;
            }
        };
    }

    private String page(Integer patient, String searchMode, String linkingDemo, String name,
            LoggedInInfo user, Locale locale, Model model) {
        model.addAttribute("demo", patient.toString());
        model.addAttribute("page",
                viewModelAssembler.assemble(user, patient, searchMode, linkingDemo, name, locale));
        return "demographic/AddAlternateContact";
    }

    /** The numbers of patients and relations start at 1. */
    private static String number(Integer sent) {
        if (sent <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return sent.toString();
    }
}
