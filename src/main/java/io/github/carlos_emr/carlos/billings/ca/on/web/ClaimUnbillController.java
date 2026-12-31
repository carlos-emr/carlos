/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.ClaimUnbillService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Takes bills back that are not sent yet. The small page of the answer closes itself and refreshes the page behind it.
 *
 * @since 2026-04-08
 */
@Controller
public class ClaimUnbillController {

    private static final String REFUSED = "billing/CA/ON/billingCannotDelete";

    private final ClaimUnbillService bills;
    private final ReplacedBillRemovalService replacedBills;

    public ClaimUnbillController(ClaimUnbillService bills, ReplacedBillRemovalService replacedBills) {
        this.bills = bills;
        this.replacedBills = replacedBills;
    }

    /** "Unbill" of the billing history. The status that the page sends as well does not count, only the stored one. */
    @PostMapping("/billing/CA/ON/BillingDeleteNoAppt")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String unbill(@RequestParam("billing_no") int billingNo, LoggedInInfo user, Model model) {
        return answer(bills.unbill(billingNo, user.getLoggedInProviderNo()), "billing/CA/ON/billingDeleteNoAppt", model);
    }

    /** "-B" of the schedule and "Billing" of the chart. */
    @PostMapping("/billing/CA/ON/BillingDeleteWithoutNo")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String unbillAppointment(@RequestParam("appointment_no") int appointmentNo,
                                    @RequestParam(name = "status", required = false) String shownStatus,
                                    LoggedInInfo user, Model model) {
        return answer(bills.unbillAppointment(appointmentNo, shownStatus, user.getLoggedInProviderNo()),
                "billing/CA/ON/billingDeleteWithoutNo", model);
    }

    private static String answer(UnbillOutcome outcome, String done, Model model) {
        return switch (outcome) {
            // A second click finds the bill deleted already. The page shows what the first one did.
            case DELETED, ALREADY_DELETED -> done;
            case REFUSED_BILLED_OR_SETTLED -> refused(model);
            case NOT_FOUND -> REFUSED;
        };
    }

    private static String refused(Model model) {
        model.addAttribute("cannotDelete", true);
        return REFUSED;
    }

    /**
     * No page of CARLOS sends this. A bill that a new one replaces is deleted when the new one is saved
     * ({@link BillingEntryController}).
     */
    @PostMapping("/billing/CA/ON/BillingDeleteWithBillNo")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String removeReplaced(@RequestParam(name = "billNo_old", required = false) String billNo,
                                 @RequestParam(name = "billStatus_old", required = false) String shownStatus,
                                 @RequestParam(name = "appointment_no", required = false) String appointmentNo,
                                 LoggedInInfo user, Model model) {
        return switch (replacedBills.remove(billNo, shownStatus, appointmentNo, user.getLoggedInProviderNo())) {
            case GONE -> "billing/CA/ON/billingDeleteWithBillNo";
            case REFUSED -> refused(model);
            case FAILED -> REFUSED;
        };
    }
}
