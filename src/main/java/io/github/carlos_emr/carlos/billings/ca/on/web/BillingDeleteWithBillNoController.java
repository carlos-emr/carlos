/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Deletes a bill whose number is known. No page of CARLOS sends this; a bill that a new one replaces is deleted when the
 * new one is saved ({@link BillingEntryController}).
 *
 * @since 2026-04-08
 */
@Controller
public class BillingDeleteWithBillNoController {

    private final ReplacedBillRemovalService bills;

    public BillingDeleteWithBillNoController(ReplacedBillRemovalService bills) {
        this.bills = bills;
    }

    @PostMapping("/billing/CA/ON/BillingDeleteWithBillNo")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(name = "billNo_old", required = false) String billNo,
                         @RequestParam(name = "billStatus_old", required = false) String shownStatus,
                         @RequestParam(name = "appointment_no", required = false) String appointmentNo, LoggedInInfo user) {
        return switch (bills.remove(billNo, shownStatus, appointmentNo, user.getLoggedInProviderNo())) {
            case GONE -> "billing/CA/ON/billingDeleteWithBillNo";
            case REFUSED, FAILED -> "billing/CA/ON/billingCannotDelete";
        };
    }
}
