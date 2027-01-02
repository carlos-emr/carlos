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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.DrugReasonService;
import io.github.carlos_emr.carlos.prescript.service.RxSavedDrugService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The window with the reasons why a patient takes a drug: a code of the diagnosis, a comment, and whether it is the
 * main reason. A reason is never deleted, only archived with a word why.
 *
 * <p>The audit log names a reason by its number and its drug. The code and the comment are clinical content and stay out
 * of it.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class DrugReasonController {

    private static final String WINDOW = "rx/SelectReason";
    private static final String CARLOS_RX_WINDOW = "carlosrx/SelectReason";

    private final SecurityInfoManager securityInfoManager;
    private final RxSavedDrugService savedDrugs;
    private final DrugReasonService reasons;
    private final SelectReasonViewModelAssembler reasonViewModelAssembler;

    public DrugReasonController(SecurityInfoManager securityInfoManager, RxSavedDrugService savedDrugs,
            DrugReasonService reasons, SelectReasonViewModelAssembler reasonViewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.savedDrugs = savedDrugs;
        this.reasons = reasons;
        this.reasonViewModelAssembler = reasonViewModelAssembler;
    }

    @GetMapping(value = "/rx/RxReason", params = "!method")
    @RequiresPrivilege("_rx")
    public String show(@RequestParam int drugId, LoggedInInfo user, HttpServletRequest request, Model model) {
        showReasons(drugId, requirePatientOfDrug(drugId, "r", user, request), null, request, model);
        return WINDOW;
    }

    @GetMapping(value = "/carlosrx/RxReason", params = "!method")
    @RequiresPrivilege("_rx")
    public String showInCarlosRx(@RequestParam int drugId, LoggedInInfo user, HttpServletRequest request, Model model) {
        showReasons(drugId, requirePatientOfDrug(drugId, "r", user, request), null, request, model);
        return CARLOS_RX_WINDOW;
    }

    /** Files a reason and closes the window, or shows the window again and says what is wrong with the code. */
    @PostMapping("/rx/addDrugReason")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String add(@RequestParam int drugId, @ModelAttribute DrugReasonForm form, LoggedInInfo user,
            HttpServletRequest request, Model model, PageMessages messages) {
        return addReason(drugId, form, user, request, model, messages) ? "forward:/rx/close.html" : WINDOW;
    }

    @PostMapping("/carlosrx/addDrugReason")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addInCarlosRx(@RequestParam int drugId, @ModelAttribute DrugReasonForm form, LoggedInInfo user,
            HttpServletRequest request, Model model, PageMessages messages) {
        return addReason(drugId, form, user, request, model, messages) ? "forward:/carlosrx/close.html" : CARLOS_RX_WINDOW;
    }

    @PostMapping("/rx/archiveDrugReason")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String archive(@RequestParam int reasonId, @RequestParam(required = false) String archiveReason,
            LoggedInInfo user, HttpServletRequest request, Model model, PageMessages messages) {
        archiveReason(reasonId, archiveReason, user, request, model, messages);
        return WINDOW;
    }

    @PostMapping("/carlosrx/archiveDrugReason")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String archiveInCarlosRx(@RequestParam int reasonId, @RequestParam(required = false) String archiveReason,
            LoggedInInfo user, HttpServletRequest request, Model model, PageMessages messages) {
        archiveReason(reasonId, archiveReason, user, request, model, messages);
        return CARLOS_RX_WINDOW;
    }

    /** @return whether the reason was stored; if not, the window says why */
    private boolean addReason(int drugId, DrugReasonForm form, LoggedInInfo user, HttpServletRequest request,
            Model model, PageMessages messages) {
        int demographicNo = requirePatientOfDrug(drugId, "w", user, request);
        if (form.code().isEmpty()) {
            showReasons(drugId, demographicNo, messages.text("SelectReason.error.codeEmpty"), request, model);
            return false;
        }
        if (!reasons.knowsCode(form.code())) {
            showReasons(drugId, demographicNo, messages.text("SelectReason.error.codeValid"), request, model);
            return false;
        }
        Optional<Integer> stored = reasons.add(form.toReason(demographicNo, drugId, user.getLoggedInProviderNo()));
        if (stored.isEmpty()) {
            showReasons(drugId, demographicNo, messages.text("SelectReason.error.duplicateCode"), request, model);
            return false;
        }
        audit(LogConst.ADD, stored.get(), drugId, demographicNo, user, request);
        return true;
    }

    /** The form names only the reason, so the patient and the drug are those of the stored reason. */
    private void archiveReason(int reasonId, String why, LoggedInInfo user, HttpServletRequest request, Model model,
            PageMessages messages) {
        DrugReason reason = reasons.find(reasonId).filter(found -> found.getDemographicNo() != null)
                .orElseThrow(DrugReasonController::refusal);
        int demographicNo = reason.getDemographicNo();
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_rx", "w");
        if (reasons.archive(reasonId, why)) {
            audit(LogConst.ARCHIVE, reasonId, reason.getDrugId(), demographicNo, user, request);
        }
        showReasons(reason.getDrugId(), demographicNo, messages.text("SelectReason.msg.archived"), request, model);
    }

    /** The patient whom the request names, after the right to this patient and the owner of the drug were checked. */
    private int requirePatientOfDrug(int drugId, String level, LoggedInInfo user, HttpServletRequest request) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", level);
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (!savedDrugs.patientOf(drugId).equals(Optional.of(demographicNo))) {
            throw refusal();
        }
        return demographicNo;
    }

    private static SecurityException refusal() {
        return new SecurityException("missing required sec object (_rx)");
    }

    /** @param message {@code null} for none */
    private void showReasons(Integer drugId, int demographicNo, String message, HttpServletRequest request,
            Model model) {
        model.addAttribute("message", message);
        model.addAttribute("drugId", drugId);
        model.addAttribute("demoNo", demographicNo);
        model.addAttribute("page",
                reasonViewModelAssembler.assemble(drugId, demographicNo, message, request.getContextPath()));
    }

    private static void audit(String action, int reasonId, Integer drugId, int demographicNo, LoggedInInfo user,
            HttpServletRequest request) {
        LogAction.addLog(user.getLoggedInProviderNo(), action, LogConst.CON_DRUGREASON, String.valueOf(reasonId),
                request.getRemoteAddr(), String.valueOf(demographicNo), "drugId=" + drugId);
    }
}
