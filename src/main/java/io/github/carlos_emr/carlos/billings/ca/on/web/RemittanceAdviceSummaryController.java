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

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaDescriptionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSummaryTotalsService;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaHeaderTotalsPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaSummaryViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaSummaryViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The messages and the summaries of a remittance advice. They need the right to write, because they save the totals that
 * they find with the advice.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class RemittanceAdviceSummaryController {

    private final GenerateRaDescriptionViewModelAssembler messages;
    private final GenerateRaSummaryViewModelAssembler summaries;
    private final OnRaSummaryViewModelAssembler providerSummaries;
    private final RaHeaderTotalsPersister totals;
    private final OnRaSummaryTotalsService providerTotals;

    public RemittanceAdviceSummaryController(GenerateRaDescriptionViewModelAssembler messages,
                                             GenerateRaSummaryViewModelAssembler summaries,
                                             OnRaSummaryViewModelAssembler providerSummaries,
                                             RaHeaderTotalsPersister totals, OnRaSummaryTotalsService providerTotals) {
        this.messages = messages;
        this.summaries = summaries;
        this.providerSummaries = providerSummaries;
        this.totals = totals;
        this.providerTotals = providerTotals;
    }

    /** What OHIP writes in the file of the advice, with the premiums that it pays. */
    @PostMapping("/billing/CA/ON/ViewGenRADesc")
    public String showMessages(@RequestParam(name = "rano", required = false) String number, HttpServletRequest request,
                               LoggedInInfo user, Locale locale, Model model) {
        totals.refreshDescriptionHeaderAndPremiums(user, NumberUtils.toInt(number), locale);
        model.addAttribute("raDescModel", messages.assemble(request, user));
        return "billing/CA/ON/genRADesc";
    }

    @PostMapping("/billing/CA/ON/ViewOnGenRASummary")
    public String showSummaryOfProvider(@RequestParam(name = "rano", required = false) String number,
                                        @RequestParam(name = "proNo", required = false) String provider, Model model) {
        OnRaSummaryViewModel summary = providerSummaries.assemble(number, provider);
        // The page opens without a provider, and one that was chosen from an old list can have no bill in this advice. The
        // summary has only its last row then, and the zeros in it must not replace the totals of the advice (#7019).
        if (!StringUtils.isBlank(provider) && !"all".equals(provider.trim()) && summary.getSummaryRows().size() > 1) {
            providerTotals.mergeTotals(summary);
        }
        model.addAttribute("model", summary);
        return "billing/CA/ON/onGenRASummary";
    }

    @PostMapping("/billing/CA/ON/ViewGenRASummary")
    public String showSummary(HttpServletRequest request, LoggedInInfo user, Model model) {
        addSummary(request, user, model);
        return "billing/CA/ON/genRASummary";
    }

    @PostMapping("/billing/CA/ON/ViewGenRASummaryDetail")
    public String showSummaryInDetail(HttpServletRequest request, LoggedInInfo user, Model model) {
        addSummary(request, user, model);
        return "billing/CA/ON/genRASummaryDetail";
    }

    private void addSummary(HttpServletRequest request, LoggedInInfo user, Model model) {
        GenerateRaSummaryViewModel summary = summaries.assemble(request, user);
        totals.mergeSummaryTotals(summary);
        model.addAttribute("raSummaryModel", summary);
    }
}
