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
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * One saved drug in a window of its own: what is stored about it, and its form (tablet, cream, ...), which can be
 * changed there.
 *
 * <p>The request names only the drug. The right is asked for the patient who has it, before anything about it is
 * shown (#3908).</p>
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_rx")
public class DrugRecordController {

    private static final int LONGEST_FORM = 50;

    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugs;
    private final RxSourceVersionValidator versions;
    private final RxRecordDetailsViewModelAssembler recordDetails;

    public DrugRecordController(SecurityInfoManager securityInfoManager, DrugDao drugs,
            RxSourceVersionValidator versions, RxRecordDetailsViewModelAssembler recordDetails) {
        this.securityInfoManager = securityInfoManager;
        this.drugs = drugs;
        this.versions = versions;
        this.recordDetails = recordDetails;
    }

    @GetMapping("/rx/ViewDisplayRxRecord")
    public String showRecord(LoggedInInfo user, HttpServletRequest request, Model model) {
        readRecord(user, request, "/rx", model);
        return "rx/DisplayRxRecord";
    }

    @GetMapping("/carlosrx/ViewDisplayRxRecord")
    public String showRecordInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        readRecord(user, request, "/carlosrx", model);
        return "carlosrx/DisplayRxRecord";
    }

    private void readRecord(LoggedInInfo user, HttpServletRequest request, String basePath, Model model) {
        String[] ids = request.getParameterValues("id");
        String value = ids != null && ids.length == 1 ? ids[0] : "";
        // The number of a row can have ten digits, more than fit into an int.
        long id = value.matches("[0-9]{1,10}") ? Long.parseLong(value) : 0;
        if (id < 1 || id > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Drug drug = requireDrug(user, (int) id, "r");
        model.addAttribute("reviewedDrug", drug);
        model.addAttribute("rxRecordDetails", recordDetails.assemble(user, drug));
        String updateUrl = request.getContextPath() + LocalAddress.of(basePath + "/ViewUpdateForm")
                .with("id", drug.getId());
        model.addAttribute("page", new DisplayRxRecordViewModel(drug.getId(), updateUrl, String.valueOf(drug.getId())));
    }

    @GetMapping(value = "/rx/ViewUpdateForm", params = "action!=update")
    public String showForm(@RequestParam(required = false) String id, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        readForm(id, user, request, "/rx", model);
        return "rx/updateForm";
    }

    @GetMapping(value = "/carlosrx/ViewUpdateForm", params = "action!=update")
    public String showFormInCarlosRx(@RequestParam(required = false) String id, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        readForm(id, user, request, "/carlosrx", model);
        return "carlosrx/updateForm";
    }

    private void readForm(String id, LoggedInInfo user, HttpServletRequest request, String basePath, Model model) {
        Drug drug = requireDrug(user, requireNumber(id), "r");
        addForm(model, request, basePath, drug.getId(), drug.getDrugForm(), drug.getRowVersion(), false, false, null);
    }

    /** Stores the form. The page closes itself then, or shows the stored one beside the refused one. */
    @PostMapping("/rx/updateDrugForm")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String saveForm(@RequestParam(required = false) String id, @RequestParam(required = false) String drugForm,
            @RequestParam(required = false) String originalVersion, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        storeForm(id, drugForm, originalVersion, user, request, "/rx", response, model);
        return "rx/updateForm";
    }

    @PostMapping("/carlosrx/updateDrugForm")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String saveFormInCarlosRx(@RequestParam(required = false) String id,
            @RequestParam(required = false) String drugForm, @RequestParam(required = false) String originalVersion,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        storeForm(id, drugForm, originalVersion, user, request, "/carlosrx", response, model);
        return "carlosrx/updateForm";
    }

    private void storeForm(String id, String form, String originalVersion, LoggedInInfo user,
            HttpServletRequest request, String basePath, HttpServletResponse response, Model model) {
        Drug drug = requireDrug(user, requireNumber(id), "w");
        // Without the version that the user has read there is no telling whether somebody else has changed the drug.
        if (originalVersion == null || form == null || form.length() > LONGEST_FORM) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            long version = versions.updateForm(user.getLoggedInProviderNo(), drug.getDemographicId(), drug.getId(),
                    RxSourceVersionValidator.originalVersion(originalVersion), form);
            addForm(model, request, basePath, drug.getId(), form, version, true, false, null);
            model.addAttribute("drugFormUpdated", Boolean.TRUE);
        } catch (RxSourceVersionValidator.Conflict _) {
            var stored = versions.currentForm(drug.getDemographicId(), drug.getId());
            if (stored == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            addForm(model, request, basePath, drug.getId(), stored.form(), stored.version(), false, true, form);
            model.addAttribute("drugFormConflict", Boolean.TRUE);
            model.addAttribute("rejectedDrugForm", form);
        } catch (IllegalArgumentException _) {
            // The version is no number.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static void addForm(Model model, HttpServletRequest request, String basePath, Integer drugId, String form,
            Long version, boolean updated, boolean conflict, String rejectedForm) {
        String idText = drugId == null ? "" : String.valueOf(drugId);
        String versionText = version == null ? "" : String.valueOf(version);
        String contextPath = request.getContextPath();
        String formAction = contextPath + basePath + "/updateDrugForm";
        String reloadUrl = contextPath + LocalAddress.of(basePath + "/ViewUpdateForm").with("id", idText);
        model.addAttribute("drugId", drugId);
        model.addAttribute("drugForm", form);
        model.addAttribute("drugFormVersion", version);
        model.addAttribute("page", new DrugFormUpdateViewModel(
                idText, form, versionText, updated, conflict, rejectedForm, formAction, reloadUrl,
                DrugFormUpdateViewModel.DEFAULT_OPTIONS));
    }

    private static int requireNumber(String id) {
        if (id == null || !id.matches("\\d{1,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return Integer.parseInt(id);
    }

    private Drug requireDrug(LoggedInInfo user, int id, String level) {
        Drug drug = drugs.find(id);
        if (drug == null || drug.getDemographicId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        // For the patient who has the drug, never for one that the request names.
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, drug.getDemographicId(), "_rx", level);
        return drug;
    }
}
