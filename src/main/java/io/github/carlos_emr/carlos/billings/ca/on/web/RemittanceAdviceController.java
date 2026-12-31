/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaErrorViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The remittance advice: what OHIP paid, and settling the bills by it. Its summaries are pages of
 * {@link RemittanceAdviceSummaryController}.
 *
 * @since 2026-12-29
 */
@Controller
public class RemittanceAdviceController {

    private final OnRaViewModelAssembler advices;
    private final OnRaErrorViewModelAssembler errors;
    private final OnRaSettlementService settlement;

    public RemittanceAdviceController(OnRaViewModelAssembler advices, OnRaErrorViewModelAssembler errors,
                                      OnRaSettlementService settlement) {
        this.advices = advices;
        this.errors = errors;
        this.settlement = settlement;
    }

    /** A link opens the list, and the upload of an advice forwards here with POST. */
    @GetOrPostMapping("/billing/CA/ON/ViewOnGenRA")
    @RequiresPrivilege("_billing")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("onGenRAModel", advices.assemble(request, user));
        return "billing/CA/ON/onGenRA";
    }

    @GetMapping("/billing/CA/ON/ViewOnGenRAError")
    @RequiresPrivilege("_billing")
    public String showErrors(@RequestParam(name = "rano", required = false) String number,
                             @RequestParam(name = "proNo", required = false) String provider, Model model) {
        model.addAttribute("onGenRAErrorModel", errors.assemble(number, provider));
        return "billing/CA/ON/onGenRAError";
    }

    @PostMapping("/billing/CA/ON/ViewOnGenRAsettle")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String settle(@RequestParam(name = "rano", required = false) String number) {
        settlement.settle(number, OnRaSettlementService.Mode.STANDARD);
        return "billing/CA/ON/onGenRAsettle";
    }

    /** Settles those bills as well that OHIP answered with I2 or 35 only for Q codes. */
    @PostMapping("/billing/CA/ON/ViewOnGenRAsettle35")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String settleWithErrorCode35(@RequestParam(name = "rano", required = false) String number) {
        settlement.settle(number, OnRaSettlementService.Mode.I2_35_WITH_QCODES);
        return "billing/CA/ON/onGenRAsettle35";
    }
}
