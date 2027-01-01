/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * This software was written for
 * Andromedia, to be provided as
 * part of the OSCAR McMaster
 * EMR System
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from TeleplanCorrectionWcbController.java and billingTeleplanCorrectionWCB.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.io.IOException;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * Corrects or settles a claim to WorkSafeBC. The reports of Teleplan that a clinic has stored link to the page.
 *
 * @since 2004-03-10
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class WcbCorrectionController {

    private static final String ADDRESS = "/billing/CA/BC/billingTeleplanCorrectionWCB";
    private static final String TEXTS = "oscar.billing.CA.BC.billingBC.wcb.correction.";

    private final WcbCorrectionLoader pages;
    private final WcbCorrectionService corrections;
    private final SecurityInfoManager rights;

    public WcbCorrectionController(WcbCorrectionLoader pages, WcbCorrectionService corrections, SecurityInfoManager rights) {
        this.pages = pages;
        this.corrections = corrections;
        this.rights = rights;
    }

    @GetMapping(value = ADDRESS, params = {"!id", "!billingNo", "!submit"})
    public String show(@RequestParam("billing_no") int claim, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        if (!rights.hasPrivilege(user, "_billing", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        Optional<WcbCorrectionViewModel> page = pages.find(claim, user);
        if (page.isEmpty()) {
            return refuse(HttpStatus.CONFLICT, "noForm", request, response);
        }
        model.addAttribute("correction", page.get());
        return "billing/CA/BC/billingTeleplanCorrectionWCB";
    }

    @PostMapping("/billing/CA/BC/billingTeleplanCorrectionWCBSave")
    public String save(@Valid @ModelAttribute WcbCorrectionForm form, BindingResult problems, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!problems.hasErrors()) {
            // WorkSafeBC asks for these two answers only after a Yes.
            if (form.hasRegularPhysician() && form.duration() == null) {
                return refuse(HttpStatus.BAD_REQUEST, "duration", request, response);
            }
            if (form.needsRehabilitation() && form.rehabilitationType() == null) {
                return refuse(HttpStatus.BAD_REQUEST, "rehabType", request, response);
            }
        }
        return correct(form, false, problems, user, request, response);
    }

    /** A settled claim is not sent again, so nothing has to be answered for it. */
    @PostMapping("/billing/CA/BC/billingTeleplanCorrectionWCBSettle")
    public String settle(@Valid @ModelAttribute WcbCorrectionForm form, BindingResult problems, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        return correct(form, true, problems, user, request, response);
    }

    private String correct(WcbCorrectionForm form, boolean settle, BindingResult problems, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (problems.hasErrors()) {
            return refuse(HttpStatus.BAD_REQUEST, "check", request, response);
        }
        try {
            corrections.save(form, settle, user);
        } catch (WcbCorrectionService.ReportChangedException _) {
            return refuse(HttpStatus.CONFLICT, "changed", request, response);
        }
        return "redirect:" + LocalAddress.of(ADDRESS).with("billing_no", Integer.parseInt(form.claimNumber()));
    }

    /** The error page says why. What was typed is still there when the user goes back. */
    private static String refuse(HttpStatus status, String text, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        RefusalNotice.send(request, response, status.value(), TEXTS + text, "The WorkSafeBC claim was not opened or saved");
        return null;
    }
}
