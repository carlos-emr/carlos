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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewWCBController.java and WcbFormController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.io.IOException;
import java.time.LocalDate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The physician's report to WorkSafeBC: a new one to fill in, a saved one to read. The links of the chart's forms lead here.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class WcbReportController {

    private static final String ADDRESS = "/billing/CA/BC/viewformwcb";

    private final WcbReportService reports;
    private final WcbReportLoader pages;

    public WcbReportController(WcbReportService reports, WcbReportLoader pages) {
        this.reports = reports;
        this.pages = pages;
    }

    /**
     * @param report    number of a saved one, or 0 for a new one
     * @param physician who bills the visit, for a new one
     */
    @GetMapping(ADDRESS)
    public String show(@RequestParam("demographic_no") int demographicNo, @RequestParam("formId") int report,
            @RequestParam(name = "provNo", required = false) String physician, LoggedInInfo user, Model model) {
        if (report == 0) {
            model.addAttribute("WCBForm", pages.blank(demographicNo, physician, user));
        } else {
            WCB saved = reports.ofPatient(Integer.toString(report), demographicNo)
                    .orElseThrow(() -> new SecurityException("WCB report unavailable for this patient"));
            model.addAttribute("WCBForm", pages.saved(saved));
            model.addAttribute("readonly", "true");
        }
        return "billing/CA/BC/formwcb";
    }

    /** Shows the report as it is saved. */
    @PostMapping(value = "/billing/CA/BC/formwcb", params = {"!saveAndClose", "!saveandbill"})
    public String save(@Valid @ModelAttribute WcbReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        WCB saved = add(form, user, request, response);
        return saved == null ? null
                : "redirect:" + LocalAddress.of(ADDRESS).with("demographic_no", form.demographicNo()).with("formId", saved.getId());
    }

    /** The page gives the number to the bill form that opened the window, and closes. */
    @PostMapping("/billing/CA/BC/formwcbSaveAndClose")
    public String saveAndClose(@Valid @ModelAttribute WcbReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        WCB saved = add(form, user, request, response);
        if (saved == null) {
            return null;
        }
        model.addAttribute("WCBFormId", saved.getId());
        return "billing/CA/BC/wcbClose";
    }

    /** Opens a bill for the visit with the codes and the diagnosis of the report. */
    @PostMapping("/billing/CA/BC/formwcbSaveAndBill")
    public String saveAndBill(@Valid @ModelAttribute WcbReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        WCB saved = add(form, user, request, response);
        if (saved == null) {
            return null;
        }
        WcbBillHandover.give(request, saved);
        return "forward:" + LocalAddress.of("/billing").with("newWCBClaim", 1).with("billRegion", "BC").with("billForm", "GP")
                .with("appointment_no", 0).with("appointment_date", LocalDate.now()).with("bNewForm", 1).with("status", "t")
                .with("user_no", user.getLoggedInProviderNo()).with("providerview", form.physician())
                .with("apptProvider_no", form.physician());
    }

    /** @return {@code null} if an installed form keeps the reports; the answer is written then */
    private WCB add(WcbReportForm form, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try {
            return reports.add(form, user.getLoggedInProviderNo());
        } catch (StaleFormRevisionException _) {
            RefusalNotice.send(request, response, HttpStatus.CONFLICT.value(), "error.nativeForm.staleEditor",
                    "The report was not saved");
            return null;
        }
    }
}
