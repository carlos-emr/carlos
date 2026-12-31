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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewSettleBG2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BgClaimSettlementService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * "Settle Paid Claims" of the Administration panel.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class BgClaimSettlementController {

    private final BgClaimSettlementService settlement;

    public BgClaimSettlementController(BgClaimSettlementService settlement) {
        this.settlement = settlement;
    }

    /** Asks before anything is settled. */
    @GetMapping(value = "/billing/CA/BC/ViewSettleBG", params = "!settled")
    public String ask() {
        return "billing/CA/BC/settleBG";
    }

    @PostMapping("/billing/CA/BC/SettleBG")
    public String settle(Model model) {
        model.addAttribute("skippedClaims", settlement.settleAll());
        return "billing/CA/BC/settleBG";
    }
}
