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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingDeleteNoAppt2Action.java and
 * BillingDeleteWithoutNo2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Takes bills back that were neither sent nor paid. The small page of the answer closes itself and refreshes the page
 * behind it.
 *
 * <p>The flu report also sends the status that it showed, as {@code billCode}. It does not count: a page that is no
 * longer up to date could delete a claim that was sent in the meantime (#6880).</p>
 *
 * @since 2026-04-09
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class BcClaimUnbillController {

    private static final String NOT_DELETED = "billing/CA/BC/billingCannotDelete";

    private final BcClaimUnbillService bills;

    public BcClaimUnbillController(BcClaimUnbillService bills) {
        this.bills = bills;
    }

    /** "-B" of the flu report. */
    @PostMapping("/billing/CA/BC/BillingDeleteNoAppt")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String unbill(@RequestParam("billing_no") int invoice, Model model) {
        return answer(bills.unbillInvoice(invoice), "billing/CA/BC/billingDeleteNoAppt", model);
    }

    /** "-B" of the schedule and of the day sheet. */
    @PostMapping("/billing/CA/BC/BillingDeleteWithoutNo")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String unbillAppointment(@RequestParam("appointment_no") int appointment,
            @RequestParam(name = "status", required = false) String shownStatus, LoggedInInfo user, Model model) {
        return answer(bills.unbillAppointment(appointment, shownStatus, user.getLoggedInProviderNo()),
                "billing/CA/BC/billingDeleteWithoutNo", model);
    }

    private static String answer(BcClaimUnbillService.Outcome outcome, String done, Model model) {
        return switch (outcome) {
            case DELETED -> done;
            case REFUSED_SUBMITTED_OR_SETTLED -> refused(model);
            case REFUSED_PAYMENT_RECORDED -> {
                model.addAttribute("paymentRecorded", true);
                yield refused(model);
            }
            case NOT_FOUND -> NOT_DELETED;
        };
    }

    private static String refused(Model model) {
        model.addAttribute("cannotDelete", true);
        return NOT_DELETED;
    }
}
